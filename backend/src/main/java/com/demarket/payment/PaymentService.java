package com.demarket.payment;

import com.demarket.admin.SettingsService;
import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.location.LocationService;
import com.demarket.location.LocationService.CurrencyDto;
import com.demarket.notification.NotificationService;
import com.demarket.order.Order;
import com.demarket.order.OrderRepository;
import com.demarket.payment.PayableResolver.Payable;
import com.demarket.payment.PaymentDtos.*;
import com.demarket.payment.PaymentRepositories.*;
import com.demarket.payment.gateway.PaymentGateway;
import com.demarket.payment.gateway.PaymentGateway.*;
import com.demarket.payment.gateway.PaymentGatewayRegistry;
import com.demarket.user.User;
import com.demarket.user.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Payment orchestration. Security rules (spec 5.5): amounts come from the server, status only changes after the
 * provider's API/webhook confirms it, webhooks are signature-checked and de-duplicated, every action is audited.
 */
@Service
@Transactional
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final PaymentProviderConfigRepository providers;
    private final PaymentEventRepository events;
    private final OrderRepository orders;
    private final PaymentGatewayRegistry gateways;
    private final Map<Payment.Purpose, PayableResolver> resolvers;
    private final LocationService locations;
    private final UserService users;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final ApplicationEventPublisher publisher;
    private final AuditService audit;
    private final AppProperties props;

    public PaymentService(PaymentRepository payments, PaymentProviderConfigRepository providers, PaymentEventRepository events,
                          OrderRepository orders, PaymentGatewayRegistry gateways, List<PayableResolver> resolvers,
                          LocationService locations, UserService users, NotificationService notifications, SettingsService settings,
                          ApplicationEventPublisher publisher, AuditService audit, AppProperties props) {
        this.payments = payments;
        this.providers = providers;
        this.events = events;
        this.orders = orders;
        this.gateways = gateways;
        this.resolvers = resolvers.stream().collect(Collectors.toMap(PayableResolver::purpose, Function.identity()));
        this.locations = locations;
        this.users = users;
        this.notifications = notifications;
        this.settings = settings;
        this.publisher = publisher;
        this.audit = audit;
        this.props = props;
    }

    // ------------------------------------------------------------------ initialisation

    public PaymentDto initialize(UUID payerId, InitializePaymentRequest req, String idempotencyKey) {
        User payer = users.requireActive(payerId);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            var existing = payments.findByPayerIdAndIdempotencyKey(payerId, idempotencyKey);
            if (existing.isPresent()) return toDto(existing.get());
        }
        PayableResolver resolver = resolvers.get(req.purpose());
        if (resolver == null) throw ApiException.badRequest("UNSUPPORTED_PURPOSE", "This kind of payment is not supported.");
        Payable payable = resolver.resolve(req.subjectId(), payerId);

        if (payments.existsBySubjectIdAndPurposeAndPaymentStatus(req.subjectId(), req.purpose(), Payment.Status.SUCCESSFUL)) {
            throw ApiException.conflict("ALREADY_PAID", "This has already been paid for.");
        }
        PaymentProviderConfig cfg = activeProvider(req.providerCode(), payable.countryId());
        PaymentGateway gateway = gateways.require(cfg.getProviderCode());
        if (!gateway.isConfigured()) throw ApiException.badRequest("PROVIDER_UNAVAILABLE", "This payment method is currently unavailable.");

        // one open attempt per subject: reuse it instead of creating duplicates
        for (Payment open : payments.findBySubjectIdAndPurposeAndPaymentStatusIn(req.subjectId(), req.purpose(),
                List.of(Payment.Status.PENDING, Payment.Status.PROCESSING))) {
            if (open.getProviderId().equals(cfg.getId()) && open.getPayerId().equals(payerId)) return toDto(open);
            open.setPaymentStatus(Payment.Status.CANCELLED);
            open.setFailureReason("Superseded by a new payment attempt");
        }

        CurrencyDto currency = locations.currency(payable.currencyId());
        Payment p = new Payment();
        p.setInternalReference("DM-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        p.setPurpose(req.purpose());
        p.setSubjectId(req.subjectId());
        p.setOrderId(payable.orderId());
        p.setPayerId(payerId);
        p.setProviderId(cfg.getId());
        p.setIdempotencyKey(blankToNull(idempotencyKey));
        p.setAmount(payable.amount());
        p.setCurrencyId(payable.currencyId());
        p.setCountryId(payable.countryId());
        p.setPaymentMethod(req.paymentMethod());
        if (req.purpose() == Payment.Purpose.ORDER) {
            p.setCommissionAmount(payable.amount().multiply(settings.commissionRate()).setScale(2, RoundingMode.HALF_UP));
        }
        payments.saveAndFlush(p);

        try {
            InitResult result = gateway.initialize(new InitRequest(p.getInternalReference(), p.getAmount(), currency.code(),
                    currency.decimalPlaces(), payer.getEmail() != null ? payer.getEmail() : "user-" + payer.getId() + "@users.demarket.africa",
                    req.phone() != null ? req.phone() : payer.getPhoneNumber(), payable.description(),
                    props.getPayments().getReturnUrl() + "?ref=" + p.getInternalReference(), req.paymentMethod()));
            p.setProviderReference(result.providerReference());
            p.setAuthorizationUrl(result.authorizationUrl());
            p.setPaymentStatus(result.status());
        } catch (ApiException e) {
            p.setPaymentStatus(Payment.Status.FAILED);
            p.setFailureReason(e.getMessage());
            audit.log(payerId, "PAYMENT_INIT_FAILED", "Payment", p.getId(), Map.of("provider", cfg.getProviderCode()));
            throw new ApiException(e.getStatus(), e.getCode(), e.getMessage());
        }
        audit.log(payerId, "PAYMENT_INITIALIZED", "Payment", p.getId(),
                Map.of("provider", cfg.getProviderCode(), "amount", p.getAmount().toPlainString(), "purpose", p.getPurpose().name()));
        return toDto(p);
    }

    @Transactional(readOnly = true)
    public List<ProviderDto> availableProviders(Long countryId) {
        return providers.findActiveForCountry(countryId == null ? -1L : countryId).stream()
                .filter(c -> gateways.find(c.getProviderCode()).map(PaymentGateway::isConfigured).orElse(false))
                .map(c -> new ProviderDto(c.getProviderCode(), c.getProviderName(),
                        gateways.require(c.getProviderCode()).supportsOnlineVerification()))
                .toList();
    }

    // ------------------------------------------------------------------ reads

    public PaymentDto get(AuthenticatedUser viewer, UUID id) {
        Payment p = require(id);
        requireAccess(viewer, p);
        refreshIfStale(p);
        return toDto(p);
    }

    @Transactional(readOnly = true)
    public List<PaymentDto> forOrder(AuthenticatedUser viewer, UUID orderId) {
        Order o = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order not found."));
        if (!o.involves(viewer.getUserId()) && !viewer.isModerator()) throw ApiException.notFound("Order not found.");
        return payments.findByOrderIdOrderByCreatedAtDesc(orderId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentDto> mine(UUID userId, int page, int size) {
        Page<Payment> result = payments.findByPayerIdOrderByCreatedAtDesc(userId, Paging.of(page, size));
        return new PageResponse<>(result.getContent().stream().map(this::toDto).toList(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    // ------------------------------------------------------------------ offline (manual) payments

    /** Buyer tells us they have paid the seller directly. Not a confirmation - the seller still has to confirm. */
    public PaymentDto manualMarkPaid(UUID userId, UUID id) {
        Payment p = requireManual(id);
        if (!p.getPayerId().equals(userId)) throw ApiException.notFound("Payment not found.");
        if (p.getPaymentStatus() != Payment.Status.PENDING) throw ApiException.conflict("INVALID_STATE", "This payment can no longer be updated.");
        p.setPaymentStatus(Payment.Status.PROCESSING);
        if (p.getOrderId() != null) {
            orders.findById(p.getOrderId()).ifPresent(o -> notifications.notify(o.getSellerId(), NotificationService.Type.PAYMENT,
                    "Buyer says they paid", "Please confirm once you have received the money.", "PAYMENT", p.getId()));
        }
        return toDto(p);
    }

    /** Only the seller of the order can confirm that an offline payment was received. */
    public PaymentDto manualConfirm(UUID userId, UUID id) {
        Payment p = requireManual(id);
        Order o = p.getOrderId() == null ? null : orders.findById(p.getOrderId()).orElse(null);
        if (o == null || !o.getSellerId().equals(userId)) throw ApiException.notFound("Payment not found.");
        if (!p.isOpen()) throw ApiException.conflict("INVALID_STATE", "This payment can no longer be updated.");
        markSuccessful(p);
        audit.log(userId, "PAYMENT_MANUAL_CONFIRMED", "Payment", p.getId());
        return toDto(p);
    }

    public PaymentDto cancel(UUID userId, UUID id) {
        Payment p = require(id);
        if (!p.getPayerId().equals(userId)) throw ApiException.notFound("Payment not found.");
        if (!p.isOpen()) throw ApiException.conflict("INVALID_STATE", "Only unfinished payments can be cancelled.");
        p.setPaymentStatus(Payment.Status.CANCELLED);
        audit.log(userId, "PAYMENT_CANCELLED", "Payment", id);
        return toDto(p);
    }

    // ------------------------------------------------------------------ webhooks

    /**
     * Provider callback. Signature is verified, the event de-duplicated, and the payment status is re-confirmed with the
     * provider's own API before it changes - the webhook body alone is never trusted.
     */
    public void handleWebhook(String providerCode, Map<String, String> lowerCaseHeaders, String rawBody) {
        PaymentGateway gateway = gateways.find(providerCode).orElseThrow(() -> ApiException.notFound("Unknown provider."));
        if (!gateway.verifyWebhookSignature(lowerCaseHeaders, rawBody)) {
            log.warn("Rejected {} webhook with invalid signature", providerCode);
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Invalid signature.");
        }
        WebhookEvent event = gateway.parseWebhook(rawBody);
        if (events.existsByProviderCodeAndEventReference(providerCode, event.eventId())) return;   // duplicate delivery

        Payment found = payments.findByInternalReference(event.reference()).orElse(null);
        Payment p = found == null ? null : payments.findByIdForUpdate(found.getId()).orElse(null);   // serialise concurrent deliveries
        if (p != null) {
            if (events.existsByProviderCodeAndEventReference(providerCode, event.eventId())) return;
            VerifyResult verified = gateway.verify(p.getProviderReference() != null ? p.getProviderReference() : p.getInternalReference());
            applyVerification(p, verified);
        } else {
            log.warn("Webhook for unknown payment reference {}", event.reference());
        }
        PaymentEvent e = new PaymentEvent();
        e.setPaymentId(p == null ? null : p.getId());
        e.setProviderCode(providerCode);
        e.setEventReference(event.eventId());
        e.setEventType(event.eventType());
        e.setEventStatus(p == null ? "UNMATCHED" : p.getPaymentStatus().name());
        e.setPayload(rawBody.length() > 20_000 ? rawBody.substring(0, 20_000) : rawBody);
        events.save(e);
    }

    /** Recovers payments whose webhook was delayed or lost. */
    @Scheduled(fixedDelay = 120_000, initialDelay = 60_000)
    public void reconcileStalePayments() {
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(2));
        payments.findTop50ByPaymentStatusAndUpdatedAtBeforeAndCreatedAtAfter(Payment.Status.PROCESSING, cutoff,
                Instant.now().minus(Duration.ofDays(2))).forEach(this::refreshQuietly);
    }

    // ------------------------------------------------------------------ refunds

    public PaymentDto refund(UUID actorId, UUID id, RefundPaymentRequest req) {
        Payment p = payments.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Payment not found."));
        if (p.getPaymentStatus() != Payment.Status.SUCCESSFUL && p.getPaymentStatus() != Payment.Status.PARTIALLY_REFUNDED) {
            throw ApiException.conflict("NOT_REFUNDABLE", "Only successful payments can be refunded.");
        }
        BigDecimal remaining = p.getAmount().subtract(p.getRefundedAmount());
        BigDecimal amount = req.amount() == null ? remaining : req.amount();
        if (amount.compareTo(remaining) > 0) throw ApiException.badRequest("REFUND_TOO_LARGE", "Only " + remaining + " can still be refunded.");

        PaymentProviderConfig cfg = providers.findById(p.getProviderId()).orElseThrow();
        PaymentGateway gateway = gateways.require(cfg.getProviderCode());
        CurrencyDto currency = locations.currency(p.getCurrencyId());
        String ref = gateway.refund(new RefundRequest(p.getProviderReference(), p.getInternalReference(), amount,
                currency.code(), currency.decimalPlaces(), req.reason()));

        p.setRefundedAmount(p.getRefundedAmount().add(amount));
        p.setPaymentStatus(p.getRefundedAmount().compareTo(p.getAmount()) >= 0 ? Payment.Status.REFUNDED : Payment.Status.PARTIALLY_REFUNDED);
        audit.log(actorId, "PAYMENT_REFUNDED", "Payment", id, Map.of("amount", amount.toPlainString(), "reason", req.reason(), "providerRef", ref));
        notifications.notify(p.getPayerId(), NotificationService.Type.PAYMENT, "Refund issued",
                "A refund of " + amount.toPlainString() + " " + currency.code() + " was issued.", "PAYMENT", id);
        return toDto(p);
    }

    // ------------------------------------------------------------------ internals

    private void refreshIfStale(Payment p) {
        if (p.getPaymentStatus() == Payment.Status.PROCESSING && p.getUpdatedAt().isBefore(Instant.now().minusSeconds(5))) {
            refreshQuietly(p);
        }
    }

    private void refreshQuietly(Payment p) {
        try {
            PaymentProviderConfig cfg = providers.findById(p.getProviderId()).orElse(null);
            if (cfg == null) return;
            PaymentGateway gateway = gateways.require(cfg.getProviderCode());
            if (!gateway.supportsOnlineVerification() || !gateway.isConfigured()) return;
            applyVerification(p, gateway.verify(p.getProviderReference() != null ? p.getProviderReference() : p.getInternalReference()));
        } catch (RuntimeException e) {
            log.warn("Could not refresh payment {}: {}", p.getId(), e.getMessage());   // provider timeout - try again later
        }
    }

    private void applyVerification(Payment p, VerifyResult v) {
        if (!p.isOpen()) return;                       // finished payments never move backwards
        switch (v.status()) {
            case SUCCESSFUL -> {
                boolean amountOk = v.amount() == null || v.amount().compareTo(p.getAmount()) == 0;
                String expectedCurrency = locations.currency(p.getCurrencyId()).code();
                boolean currencyOk = v.currencyCode() == null || v.currencyCode().equalsIgnoreCase(expectedCurrency);
                if (!amountOk || !currencyOk) {
                    p.setPaymentStatus(Payment.Status.FAILED);
                    p.setFailureReason("Amount or currency mismatch");
                    audit.log(null, "PAYMENT_MISMATCH", "Payment", p.getId(), Map.of("expected", p.getAmount().toPlainString()));
                } else {
                    markSuccessful(p);
                }
            }
            case FAILED, CANCELLED -> {
                p.setPaymentStatus(v.status());
                p.setFailureReason(v.failureReason());
                notifications.notify(p.getPayerId(), NotificationService.Type.PAYMENT, "Payment not completed",
                        "Your payment was not successful.", "PAYMENT", p.getId());
            }
            default -> p.setPaymentStatus(Payment.Status.PROCESSING);
        }
    }

    private void markSuccessful(Payment p) {
        p.setPaymentStatus(Payment.Status.SUCCESSFUL);
        p.setPaidAt(Instant.now());
        p.setFailureReason(null);
        notifications.notify(p.getPayerId(), NotificationService.Type.PAYMENT, "Payment received", "Your payment was successful.", "PAYMENT", p.getId());
        if (p.getOrderId() != null) {
            orders.findById(p.getOrderId()).ifPresent(o -> notifications.notify(o.getSellerId(), NotificationService.Type.PAYMENT,
                    "Payment received", "The buyer's payment for your item was confirmed.", "ORDER", o.getId()));
        }
        publisher.publishEvent(new PaymentSucceededEvent(p.getId(), p.getPurpose(), p.getSubjectId(), p.getPayerId()));
    }

    private PaymentProviderConfig activeProvider(String code, Long countryId) {
        return providers.findByProviderCodeAndActiveTrue(code.toLowerCase()).stream()
                .filter(c -> c.getCountryId() == null || c.getCountryId().equals(countryId))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("PROVIDER_UNAVAILABLE", "This payment method is not available in your country."));
    }

    private Payment require(UUID id) {
        return payments.findById(id).orElseThrow(() -> ApiException.notFound("Payment not found."));
    }

    private Payment requireManual(UUID id) {
        Payment p = require(id);
        PaymentProviderConfig cfg = providers.findById(p.getProviderId()).orElseThrow();
        if (!"manual".equals(cfg.getProviderCode())) throw ApiException.badRequest("NOT_MANUAL", "This is not a direct payment.");
        return p;
    }

    private void requireAccess(AuthenticatedUser viewer, Payment p) {
        if (viewer.isModerator() || p.getPayerId().equals(viewer.getUserId())) return;
        if (p.getOrderId() != null && orders.findById(p.getOrderId()).map(o -> o.getSellerId().equals(viewer.getUserId())).orElse(false)) return;
        throw ApiException.notFound("Payment not found.");
    }

    private PaymentDto toDto(Payment p) {
        PaymentProviderConfig cfg = providers.findById(p.getProviderId()).orElse(null);
        return new PaymentDto(p.getId(), p.getInternalReference(), p.getPurpose().name(), p.getSubjectId(), p.getOrderId(), p.getAmount(),
                locations.currencyMap().get(p.getCurrencyId()), p.getPaymentStatus().name(), cfg == null ? null : cfg.getProviderCode(),
                cfg == null ? null : cfg.getProviderName(), p.getPaymentMethod(), p.getAuthorizationUrl(), p.getFailureReason(),
                p.getRefundedAmount(), p.getCreatedAt(), p.getPaidAt());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
