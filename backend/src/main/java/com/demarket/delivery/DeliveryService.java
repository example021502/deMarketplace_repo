package com.demarket.delivery;

import com.demarket.auth.TokenHasher;
import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.util.GeoUtils;
import com.demarket.delivery.DeliveryDtos.*;
import com.demarket.delivery.DeliveryOrder.Status;
import com.demarket.delivery.DeliveryRepositories.*;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.location.LocationService;
import com.demarket.moderation.Report;
import com.demarket.moderation.ReportService;
import com.demarket.notification.NotificationService;
import com.demarket.order.Order;
import com.demarket.order.OrderService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Delivery coordination. Delivery status can only advance along the {@link Status} state machine, every change is
 * written to the tracking log, courier callbacks must be HMAC-signed, and receipt is never accepted from the buyer alone
 * for courier deliveries.
 */
@Service
@Transactional
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    /** What the seller may set for seller-arranged delivery (the buyer confirms the final DELIVERED step). */
    private static final Set<Status> SELLER_MANUAL = EnumSet.of(Status.CONFIRMED, Status.AWAITING_COLLECTION, Status.COLLECTED,
            Status.IN_TRANSIT, Status.OUT_FOR_DELIVERY, Status.FAILED);
    /** What the seller may set when a courier does the transport. */
    private static final Set<Status> SELLER_WITH_COURIER = EnumSet.of(Status.CONFIRMED, Status.AWAITING_COLLECTION);

    private final DeliveryOrderRepository deliveries;
    private final PartnerRepository partners;
    private final TrackingRepository tracking;
    private final OrderService orderService;
    private final ListingRepository listings;
    private final LocationService locations;
    private final Map<String, CourierGateway> gateways;
    private final NotificationService notifications;
    private final ReportService reports;
    private final AuditService audit;
    private final AppProperties props;
    private final ObjectMapper mapper;

    public DeliveryService(DeliveryOrderRepository deliveries, PartnerRepository partners, TrackingRepository tracking,
                           OrderService orderService, ListingRepository listings, LocationService locations,
                           List<CourierGateway> gateways, NotificationService notifications, ReportService reports,
                           AuditService audit, AppProperties props, ObjectMapper mapper) {
        this.deliveries = deliveries;
        this.partners = partners;
        this.tracking = tracking;
        this.orderService = orderService;
        this.listings = listings;
        this.locations = locations;
        this.gateways = gateways.stream().collect(Collectors.toMap(CourierGateway::code, Function.identity()));
        this.notifications = notifications;
        this.reports = reports;
        this.audit = audit;
        this.props = props;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ quotes & booking

    @Transactional(readOnly = true)
    public List<QuoteDto> quotes(UUID userId, UUID orderId, Double lat, Double lng) {
        Order order = orderService.require(orderId);
        if (!order.involves(userId)) throw ApiException.notFound("Order not found.");
        requireDeliverable(order);
        Listing l = listings.findById(order.getListingId()).orElseThrow();
        double distance = (lat != null && lng != null && l.getLatitude() != null && l.getLongitude() != null)
                ? GeoUtils.haversineKm(l.getLatitude(), l.getLongitude(), lat, lng) : 0;
        var currencies = locations.currencyMap();
        return partners.findActiveForCountry(l.getCountryId()).stream()
                .filter(p -> order.getDeliveryMethod() == Order.DeliveryMethod.SELLER_DELIVERY ? p.isSellerArranged() : !p.isSellerArranged())
                .map(p -> {
                    CourierGateway.Quote q = gateway(p).quote(p, distance);
                    return new QuoteDto(p.getId(), p.getPartnerCode(), p.getPartnerName(), q.fee(), currencies.get(p.getCurrencyId()),
                            q.estimatedDays(), lat == null ? null : Math.round(distance * 10.0) / 10.0, q.negotiated());
                }).toList();
    }

    public DeliveryDto book(UUID buyerId, BookDeliveryRequest req) {
        Order order = orderService.require(req.orderId());
        if (!order.getBuyerId().equals(buyerId)) throw ApiException.notFound("Order not found.");
        requireDeliverable(order);
        if (deliveries.existsByOrderIdAndDeliveryStatusNotIn(order.getId(), List.of(Status.CANCELLED, Status.FAILED))) {
            throw ApiException.conflict("DELIVERY_EXISTS", "A delivery is already booked for this order.");
        }
        Listing l = listings.findById(order.getListingId()).orElseThrow();
        DeliveryPartner partner = partners.findById(req.partnerId()).filter(DeliveryPartner::isActive)
                .filter(p -> p.getCountryId() == null || p.getCountryId().equals(l.getCountryId()))
                .orElseThrow(() -> ApiException.badRequest("PARTNER_UNAVAILABLE", "This delivery option is not available."));
        boolean sellerDelivery = order.getDeliveryMethod() == Order.DeliveryMethod.SELLER_DELIVERY;
        if (sellerDelivery != partner.isSellerArranged()) {
            throw ApiException.badRequest("PARTNER_MISMATCH", "This delivery option does not match the delivery method of the order.");
        }
        double distance = (req.destinationLat() != null && req.destinationLng() != null && l.getLatitude() != null)
                ? GeoUtils.haversineKm(l.getLatitude(), l.getLongitude(), req.destinationLat(), req.destinationLng()) : 0;

        DeliveryOrder d = new DeliveryOrder();
        d.setOrderId(order.getId());
        d.setPartnerId(partner.getId());
        d.setCollectionAddress(approximateCollectionAddress(l));
        d.setDestinationAddress(req.destinationAddress().trim());
        d.setDestinationLat(req.destinationLat());
        d.setDestinationLng(req.destinationLng());
        d.setDeliveryFee(gateway(partner).quote(partner, distance).fee());
        d.setCurrencyId(partner.getCurrencyId());
        deliveries.save(d);
        d.setTrackingReference(gateway(partner).book(partner, d));
        addTracking(d, Status.REQUESTED, "Delivery requested", "BUYER", null);
        d.setDeliveryStatus(Status.QUOTED);
        addTracking(d, Status.QUOTED, "Fee quoted", "SYSTEM", null);

        notifications.notify(order.getSellerId(), NotificationService.Type.DELIVERY, "Delivery requested",
                "The buyer asked for delivery. Please confirm.", "DELIVERY", d.getId());
        audit.log(buyerId, "DELIVERY_BOOKED", "DeliveryOrder", d.getId());
        return toDto(d);
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public DeliveryDto get(AuthenticatedUser viewer, UUID id) {
        return toDto(requireAccess(viewer, deliveries.findById(id).orElseThrow(() -> ApiException.notFound("Delivery not found."))));
    }

    @Transactional(readOnly = true)
    public List<DeliveryDto> forOrder(AuthenticatedUser viewer, UUID orderId) {
        Order o = orderService.require(orderId);
        if (!o.involves(viewer.getUserId()) && !viewer.isModerator()) throw ApiException.notFound("Order not found.");
        return deliveries.findByOrderIdOrderByCreatedAtDesc(orderId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<TrackingDto> tracking(AuthenticatedUser viewer, UUID id) {
        requireAccess(viewer, deliveries.findById(id).orElseThrow(() -> ApiException.notFound("Delivery not found.")));
        return tracking.findByDeliveryOrderIdOrderByEventTimestampAsc(id).stream()
                .map(t -> new TrackingDto(t.getStatus(), t.getLocationDescription(), t.getSource(), t.getEventTimestamp())).toList();
    }

    // ------------------------------------------------------------------ status changes

    public DeliveryDto updateStatus(AuthenticatedUser actor, UUID id, Status target, String location) {
        DeliveryOrder d = lock(id);
        Order order = orderService.require(d.getOrderId());
        DeliveryPartner partner = partners.findById(d.getPartnerId()).orElseThrow();
        String source;
        if (actor.isAdmin()) {
            source = "ADMIN";
        } else if (order.getSellerId().equals(actor.getUserId())) {
            Set<Status> allowed = partner.isSellerArranged() ? SELLER_MANUAL : SELLER_WITH_COURIER;
            if (!allowed.contains(target)) throw ApiException.forbidden("NOT_ALLOWED", "You cannot set the delivery to " + target + ".");
            source = "SELLER";
        } else {
            throw ApiException.forbidden("NOT_ALLOWED", "Only the seller or staff can update the delivery status.");
        }
        transition(d, order, target, location, source, null);
        audit.log(actor.getUserId(), "DELIVERY_" + target, "DeliveryOrder", id);
        return toDto(d);
    }

    /** The buyer confirms receipt - only for seller-arranged delivery; courier deliveries are confirmed by the courier. */
    public DeliveryDto confirmReceipt(UUID buyerId, UUID id) {
        DeliveryOrder d = lock(id);
        Order order = orderService.require(d.getOrderId());
        if (!order.getBuyerId().equals(buyerId)) throw ApiException.notFound("Delivery not found.");
        DeliveryPartner partner = partners.findById(d.getPartnerId()).orElseThrow();
        if (!partner.isSellerArranged()) {
            throw ApiException.conflict("COURIER_CONFIRMATION_REQUIRED", "This delivery is confirmed by the courier.");
        }
        transition(d, order, Status.DELIVERED, "Receipt confirmed by buyer", "BUYER", null);
        audit.log(buyerId, "DELIVERY_RECEIPT_CONFIRMED", "DeliveryOrder", id);
        return toDto(d);
    }

    public DeliveryDto cancel(AuthenticatedUser actor, UUID id, String reason) {
        DeliveryOrder d = lock(id);
        Order order = orderService.require(d.getOrderId());
        if (!order.involves(actor.getUserId()) && !actor.isAdmin()) throw ApiException.notFound("Delivery not found.");
        if (!d.getDeliveryStatus().canMoveTo(Status.CANCELLED)) {
            throw ApiException.conflict("CANNOT_CANCEL", "A delivery that is " + d.getDeliveryStatus() + " can no longer be cancelled.");
        }
        DeliveryPartner partner = partners.findById(d.getPartnerId()).orElseThrow();
        gateway(partner).cancel(partner, d);
        d.setCancelReason(reason);
        transition(d, order, Status.CANCELLED, reason, order.getBuyerId().equals(actor.getUserId()) ? "BUYER" : actor.isAdmin() ? "ADMIN" : "SELLER", null);
        audit.log(actor.getUserId(), "DELIVERY_CANCELLED", "DeliveryOrder", id);
        return toDto(d);
    }

    public DeliveryDto dispute(UUID userId, UUID id, String reason) {
        DeliveryOrder d = lock(id);
        Order order = orderService.require(d.getOrderId());
        if (!order.involves(userId)) throw ApiException.notFound("Delivery not found.");
        UUID other = order.getBuyerId().equals(userId) ? order.getSellerId() : order.getBuyerId();
        transition(d, order, Status.DISPUTED, reason, order.getBuyerId().equals(userId) ? "BUYER" : "SELLER", null);
        reports.create(userId, new ReportService.CreateReportRequest(Report.Type.DELIVERY, order.getListingId(), other, null, "DELIVERY_DISPUTE", reason));
        return toDto(d);
    }

    public DeliveryDto updateCollectionAddress(UUID sellerId, UUID id, String address) {
        DeliveryOrder d = lock(id);
        Order order = orderService.require(d.getOrderId());
        if (!order.getSellerId().equals(sellerId)) throw ApiException.notFound("Delivery not found.");
        if (d.getDeliveryStatus().ordinal() >= Status.COLLECTED.ordinal()) throw ApiException.conflict("TOO_LATE", "The item has already been collected.");
        d.setCollectionAddress(address.trim());
        return toDto(d);
    }

    // ------------------------------------------------------------------ courier callbacks

    /** Courier status callback, authenticated with an HMAC-SHA256 signature in {@code X-Signature}. */
    public void handleCourierWebhook(String partnerCode, Map<String, String> lowerCaseHeaders, String rawBody) {
        DeliveryPartner partner = partners.findByPartnerCode(partnerCode)
                .filter(p -> p.getIntegrationType() == DeliveryPartner.IntegrationType.API)
                .orElseThrow(() -> ApiException.notFound("Unknown courier."));
        String secret = props.getDelivery().getWebhookSecrets().get(partnerCode);
        String signature = lowerCaseHeaders.get("x-signature");
        if (secret == null || secret.isBlank() || signature == null
                || !TokenHasher.constantTimeEquals(signature.toLowerCase(), TokenHasher.hmacSha256Hex(secret, rawBody))) {
            log.warn("Rejected courier webhook for {}: bad signature", partnerCode);
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Invalid signature.");
        }
        CourierEvent event;
        try {
            event = mapper.readValue(rawBody, CourierEvent.class);
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
        }
        if (event.eventId() == null || event.trackingReference() == null || event.status() == null) {
            throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
        }
        DeliveryOrder found = deliveries.findByPartnerIdAndTrackingReference(partner.getId(), event.trackingReference())
                .orElseThrow(() -> ApiException.notFound("Unknown tracking reference."));
        DeliveryOrder d = lock(found.getId());
        if (tracking.existsByDeliveryOrderIdAndEventReference(d.getId(), event.eventId())) return;   // duplicate delivery
        transition(d, orderService.require(d.getOrderId()), event.status(), event.location(), "COURIER", event.eventId());
    }

    // ------------------------------------------------------------------ internals

    private void transition(DeliveryOrder d, Order order, Status target, String location, String source, String eventRef) {
        if (!d.getDeliveryStatus().canMoveTo(target)) {
            throw ApiException.conflict("INVALID_TRANSITION", "A delivery that is " + d.getDeliveryStatus() + " cannot become " + target + ".");
        }
        d.setDeliveryStatus(target);
        addTracking(d, target, location, source, eventRef);
        String msg = "Delivery status: " + target.name().replace('_', ' ').toLowerCase() + ".";
        notifications.notify(order.getBuyerId(), NotificationService.Type.DELIVERY, "Delivery update", msg, "DELIVERY", d.getId());
        notifications.notify(order.getSellerId(), NotificationService.Type.DELIVERY, "Delivery update", msg, "DELIVERY", d.getId());
        if (target == Status.DELIVERED) orderService.completeFromDelivery(order.getId());
    }

    private void addTracking(DeliveryOrder d, Status status, String location, String source, String eventRef) {
        DeliveryTracking t = new DeliveryTracking();
        t.setDeliveryOrderId(d.getId());
        t.setStatus(status.name());
        t.setLocationDescription(location);
        t.setSource(source);
        t.setEventReference(eventRef);
        tracking.save(t);
    }

    private DeliveryOrder lock(UUID id) {
        return deliveries.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Delivery not found."));
    }

    private DeliveryOrder requireAccess(AuthenticatedUser viewer, DeliveryOrder d) {
        Order o = orderService.require(d.getOrderId());
        if (!o.involves(viewer.getUserId()) && !viewer.isModerator()) throw ApiException.notFound("Delivery not found.");
        return d;
    }

    private void requireDeliverable(Order order) {
        if (order.getDeliveryMethod() == Order.DeliveryMethod.COLLECTION) {
            throw ApiException.badRequest("NO_DELIVERY", "This order is for collection - no delivery is needed.");
        }
        if (order.getOrderStatus() != Order.Status.CONFIRMED) {
            throw ApiException.conflict("ORDER_NOT_CONFIRMED", "The seller must accept the order first.");
        }
    }

    private CourierGateway gateway(DeliveryPartner p) {
        return gateways.getOrDefault(p.getPartnerCode(), gateways.get("manual"));
    }

    /** Only area + city is stored by default: the exact pick-up address is added by the seller and shown to the parties only. */
    private String approximateCollectionAddress(Listing l) {
        String city = locations.cityNames(List.of(l.getCityId())).get(l.getCityId());
        String area = l.getLocationId() == null ? null : locations.areaNames(List.of(l.getLocationId())).get(l.getLocationId());
        return area == null ? city : area + ", " + city;
    }

    private DeliveryDto toDto(DeliveryOrder d) {
        DeliveryPartner p = partners.findById(d.getPartnerId()).orElse(null);
        return new DeliveryDto(d.getId(), d.getOrderId(), d.getPartnerId(), p == null ? null : p.getPartnerName(), d.getCollectionAddress(),
                d.getDestinationAddress(), d.getDeliveryFee(), locations.currencyMap().get(d.getCurrencyId()), d.getDeliveryStatus().name(),
                d.getTrackingReference(), d.getCancelReason(), p != null && p.isSellerArranged(), d.getCreatedAt(), d.getUpdatedAt());
    }
}
