package com.demarket.order;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingImageRepository;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.location.LocationService;
import com.demarket.moderation.Report;
import com.demarket.moderation.ReportService;
import com.demarket.notification.NotificationService;
import com.demarket.order.OrderDtos.*;
import com.demarket.payment.PaymentRepositories.PaymentRepository;
import com.demarket.payment.Payment;
import com.demarket.user.UserDtos.SellerSummary;
import com.demarket.user.UserRepositories.UserBlockRepository;
import com.demarket.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class OrderService {

    private final OrderRepository orders;
    private final ListingRepository listings;
    private final ListingImageRepository images;
    private final PaymentRepository payments;
    private final UserService users;
    private final UserBlockRepository blocks;
    private final LocationService locations;
    private final NotificationService notifications;
    private final ReportService reportService;
    private final AuditService audit;

    public OrderService(OrderRepository orders, ListingRepository listings, ListingImageRepository images, PaymentRepository payments,
                        UserService users, UserBlockRepository blocks, LocationService locations,
                        NotificationService notifications, ReportService reportService, AuditService audit) {
        this.orders = orders;
        this.listings = listings;
        this.images = images;
        this.payments = payments;
        this.users = users;
        this.blocks = blocks;
        this.locations = locations;
        this.notifications = notifications;
        this.reportService = reportService;
        this.audit = audit;
    }

    public OrderDto create(UUID buyerId, CreateOrderRequest req) {
        users.requireActive(buyerId);
        Listing l = listings.findById(req.listingId()).orElseThrow(() -> ApiException.notFound("Listing not found."));
        if (l.getListingStatus() != Listing.ListingStatus.ACTIVE) {
            throw ApiException.badRequest("LISTING_UNAVAILABLE", "This listing is no longer available.");
        }
        if (l.getSellerId().equals(buyerId)) throw ApiException.badRequest("OWN_LISTING", "You cannot buy your own listing.");
        if (blocks.existsBetween(buyerId, l.getSellerId())) throw ApiException.forbidden("USER_BLOCKED", "You cannot trade with this user.");
        if (orders.existsByBuyerIdAndListingIdAndOrderStatusIn(buyerId, l.getId(), EnumSet.of(Order.Status.PENDING, Order.Status.CONFIRMED))) {
            throw ApiException.conflict("ORDER_EXISTS", "You already have an open order for this item.");
        }
        var price = req.agreedPrice() == null ? l.getPrice() : req.agreedPrice();
        if (!l.isNegotiable() && price.compareTo(l.getPrice()) != 0) {
            throw ApiException.badRequest("PRICE_NOT_NEGOTIABLE", "The seller does not accept offers on this item.");
        }
        Order o = new Order();
        o.setBuyerId(buyerId);
        o.setSellerId(l.getSellerId());
        o.setListingId(l.getId());
        o.setAgreedPrice(price);
        o.setCurrencyId(l.getCurrencyId());
        o.setDeliveryMethod(req.deliveryMethod());
        o.setNotes(req.notes());
        orders.save(o);
        notifications.notify(l.getSellerId(), NotificationService.Type.ORDER, "New order request",
                users.displayName(buyerId) + " wants to buy \"" + l.getTitle() + "\".", "ORDER", o.getId());
        return toDtos(List.of(o), buyerId).get(0);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> list(UUID userId, String role, int page, int size) {
        var pageable = Paging.of(page, size);
        Page<Order> result = switch (role == null ? "" : role.toLowerCase()) {
            case "buyer" -> orders.findByBuyerIdOrderByCreatedAtDesc(userId, pageable);
            case "seller" -> orders.findBySellerIdOrderByCreatedAtDesc(userId, pageable);
            default -> orders.findByBuyerIdOrSellerIdOrderByCreatedAtDesc(userId, userId, pageable);
        };
        return new PageResponse<>(toDtos(result.getContent(), userId), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    @Transactional(readOnly = true)
    public OrderDto get(AuthenticatedUser viewer, UUID id) {
        Order o = require(id);
        if (!o.involves(viewer.getUserId()) && !viewer.isModerator()) throw ApiException.notFound("Order not found.");
        return toDtos(List.of(o), viewer.getUserId()).get(0);
    }

    public OrderDto updateStatus(UUID userId, UUID id, Order.Status target) {
        Order o = require(id);
        if (!o.involves(userId)) throw ApiException.notFound("Order not found.");
        boolean seller = o.getSellerId().equals(userId);
        Order.Status from = o.getOrderStatus();

        switch (target) {
            case CONFIRMED -> {
                if (!seller || from != Order.Status.PENDING) throw invalid(from, target);
            }
            case CANCELLED -> {
                if (from != Order.Status.PENDING && from != Order.Status.CONFIRMED) throw invalid(from, target);
                if (payments.existsByOrderIdAndPaymentStatus(o.getId(), Payment.Status.SUCCESSFUL)) {
                    throw ApiException.conflict("PAYMENT_EXISTS", "This order is already paid. Raise a dispute to request a refund.");
                }
            }
            case COMPLETED -> {
                if (from != Order.Status.CONFIRMED) throw invalid(from, target);
                if (o.getDeliveryMethod() == Order.DeliveryMethod.PLATFORM_DELIVERY) {
                    throw ApiException.conflict("DELIVERY_PENDING", "This order completes automatically once the courier delivery is confirmed.");
                }
            }
            default -> throw invalid(from, target);
        }
        apply(o, target);
        audit.log(userId, "ORDER_" + target, "Order", id);
        return toDtos(List.of(o), userId).get(0);
    }

    /** Called by the delivery module once a platform delivery is confirmed delivered. */
    public void completeFromDelivery(UUID orderId) {
        Order o = require(orderId);
        if (o.getOrderStatus() == Order.Status.CONFIRMED) apply(o, Order.Status.COMPLETED);
    }

    public OrderDto dispute(UUID userId, UUID id, String reason) {
        Order o = require(id);
        if (!o.involves(userId)) throw ApiException.notFound("Order not found.");
        if (o.getOrderStatus() != Order.Status.CONFIRMED && o.getOrderStatus() != Order.Status.COMPLETED) {
            throw invalid(o.getOrderStatus(), Order.Status.DISPUTED);
        }
        o.setOrderStatus(Order.Status.DISPUTED);
        UUID other = o.getBuyerId().equals(userId) ? o.getSellerId() : o.getBuyerId();
        reportService.create(userId, new ReportService.CreateReportRequest(Report.Type.SELLER_COMPLAINT, o.getListingId(), other, null, "ORDER_DISPUTE", reason));
        notifications.notify(other, NotificationService.Type.ORDER, "Order disputed", "A dispute was opened on your order. Our team will review it.", "ORDER", id);
        audit.log(userId, "ORDER_DISPUTED", "Order", id);
        return toDtos(List.of(o), userId).get(0);
    }

    // ------------------------------------------------------------------ internals

    public Order require(UUID id) {
        return orders.findById(id).orElseThrow(() -> ApiException.notFound("Order not found."));
    }

    private void apply(Order o, Order.Status target) {
        o.setOrderStatus(target);
        if (target == Order.Status.COMPLETED) {
            o.setCompletedAt(Instant.now());
            listings.findById(o.getListingId()).ifPresent(l -> {
                if (l.getListingStatus() == Listing.ListingStatus.ACTIVE) {
                    l.setListingStatus(Listing.ListingStatus.SOLD);
                    l.setSoldAt(Instant.now());
                    l.setSoldToUserId(o.getBuyerId());
                }
            });
        }
        String msg = switch (target) {
            case CONFIRMED -> "Your order was accepted by the seller.";
            case CANCELLED -> "An order was cancelled.";
            case COMPLETED -> "The order is complete. You can now rate each other.";
            default -> "Order updated.";
        };
        notifications.notify(o.getBuyerId(), NotificationService.Type.ORDER, "Order update", msg, "ORDER", o.getId());
        notifications.notify(o.getSellerId(), NotificationService.Type.ORDER, "Order update", msg, "ORDER", o.getId());
    }

    private static ApiException invalid(Order.Status from, Order.Status to) {
        return ApiException.conflict("INVALID_TRANSITION", "An order that is " + from + " cannot be changed to " + to + ".");
    }

    private List<OrderDto> toDtos(List<Order> list, UUID viewerId) {
        if (list.isEmpty()) return List.of();
        Map<UUID, Listing> ls = listings.findAllById(list.stream().map(Order::getListingId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Listing::getId, Function.identity()));
        Map<UUID, String> thumbs = new HashMap<>();
        images.findByListingIdInOrderByDisplayOrderAsc(ls.keySet()).forEach(i -> thumbs.putIfAbsent(i.getListingId(), i.getImageUrl()));
        Set<UUID> people = new HashSet<>();
        list.forEach(o -> { people.add(o.getBuyerId()); people.add(o.getSellerId()); });
        Map<UUID, SellerSummary> names = users.sellerSummaries(people);
        var currencies = locations.currencyMap();
        return list.stream().map(o -> {
            Listing l = ls.get(o.getListingId());
            boolean paid = payments.existsByOrderIdAndPaymentStatus(o.getId(), Payment.Status.SUCCESSFUL);
            return new OrderDto(o.getId(), o.getListingId(), l == null ? null : l.getTitle(), thumbs.get(o.getListingId()),
                    o.getBuyerId(), name(names, o.getBuyerId()), o.getSellerId(), name(names, o.getSellerId()), o.getAgreedPrice(),
                    currencies.get(o.getCurrencyId()), o.getOrderStatus().name(), o.getDeliveryMethod().name(), o.getNotes(), paid,
                    o.getCreatedAt(), o.getUpdatedAt(), o.getCompletedAt());
        }).toList();
    }

    private static String name(Map<UUID, SellerSummary> m, UUID id) {
        SellerSummary s = m.get(id);
        return s == null ? "User" : s.displayName();
    }
}
