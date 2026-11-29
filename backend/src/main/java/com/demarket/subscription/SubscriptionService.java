package com.demarket.subscription;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.location.LocationService;
import com.demarket.location.LocationService.CurrencyDto;
import com.demarket.notification.NotificationService;
import com.demarket.payment.PayableResolver;
import com.demarket.payment.Payment;
import com.demarket.payment.PaymentSucceededEvent;
import com.demarket.subscription.SubscriptionRepositories.PlanRepository;
import com.demarket.subscription.SubscriptionRepositories.SubscriptionRepository;
import com.demarket.user.User;
import com.demarket.user.UserService;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class SubscriptionService implements PayableResolver {

    public record PlanDto(Long id, String name, String tier, String description, BigDecimal price, CurrencyDto currency,
                          int durationDays, int listingLimit, String analyticsLevel) {}

    public record SubscriptionDto(UUID id, PlanDto plan, String status, Instant startedAt, Instant expiresAt, Instant createdAt) {}

    public record SubscribeRequest(@NotNull(message = "Choose a plan") Long planId) {}

    private final PlanRepository plans;
    private final SubscriptionRepository subscriptions;
    private final UserService users;
    private final LocationService locations;
    private final NotificationService notifications;
    private final AuditService audit;

    public SubscriptionService(PlanRepository plans, SubscriptionRepository subscriptions, UserService users,
                               LocationService locations, NotificationService notifications, AuditService audit) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.users = users;
        this.locations = locations;
        this.notifications = notifications;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<PlanDto> plans(Long countryId) {
        return plans.findByActiveTrueOrderByPriceAsc().stream()
                .filter(p -> p.getCountryId() == null || countryId == null || p.getCountryId().equals(countryId))
                .map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<SubscriptionDto> mine(UUID userId) {
        return subscriptions.findBySellerIdOrderByCreatedAtDesc(userId).stream().map(this::toDto).toList();
    }

    /** Creates a subscription awaiting payment; the user then pays via POST /payments/initialize (purpose SUBSCRIPTION). */
    public SubscriptionDto subscribe(UUID userId, Long planId) {
        User u = users.requireActive(userId);
        if (u.getAccountType() != User.AccountType.BUSINESS) {
            throw ApiException.forbidden("BUSINESS_ONLY", "Subscriptions are available to business accounts.");
        }
        SubscriptionPlan plan = plans.findById(planId).filter(SubscriptionPlan::isActive)
                .orElseThrow(() -> ApiException.notFound("Plan not found."));
        if (plan.getTier() == SubscriptionPlan.Tier.FREE || plan.getPrice().signum() == 0) {
            throw ApiException.badRequest("FREE_PLAN", "The free plan is already included with your account.");
        }
        for (Subscription s : subscriptions.findBySellerIdOrderByCreatedAtDesc(userId)) {
            if (s.getSubscriptionStatus() == Subscription.Status.PENDING_PAYMENT) {
                if (s.getPlanId().equals(planId)) return toDto(s);
                s.setSubscriptionStatus(Subscription.Status.CANCELLED);     // replaced by the new choice
            }
        }
        Subscription s = new Subscription();
        s.setSellerId(userId);
        s.setPlanId(planId);
        s.setSubscriptionStatus(Subscription.Status.PENDING_PAYMENT);
        subscriptions.save(s);
        return toDto(s);
    }

    public SubscriptionDto cancel(UUID userId, UUID id) {
        Subscription s = subscriptions.findById(id).filter(x -> x.getSellerId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Subscription not found."));
        if (s.getSubscriptionStatus() == Subscription.Status.EXPIRED || s.getSubscriptionStatus() == Subscription.Status.CANCELLED) {
            throw ApiException.conflict("INVALID_STATE", "This subscription is already finished.");
        }
        s.setSubscriptionStatus(Subscription.Status.CANCELLED);
        audit.log(userId, "SUBSCRIPTION_CANCELLED", "Subscription", id);
        return toDto(s);
    }

    // ------------------------------------------------------------------ payment integration

    @Override
    public Payment.Purpose purpose() {
        return Payment.Purpose.SUBSCRIPTION;
    }

    @Override
    @Transactional(readOnly = true)
    public Payable resolve(UUID subscriptionId, UUID payerId) {
        Subscription s = subscriptions.findById(subscriptionId).filter(x -> x.getSellerId().equals(payerId))
                .orElseThrow(() -> ApiException.notFound("Subscription not found."));
        if (s.getSubscriptionStatus() != Subscription.Status.PENDING_PAYMENT) {
            throw ApiException.conflict("NOT_PAYABLE", "This subscription is not awaiting payment.");
        }
        SubscriptionPlan plan = plans.findById(s.getPlanId()).orElseThrow();
        return new Payable(plan.getPrice(), plan.getCurrencyId(), plan.getCountryId(), "deMarket " + plan.getPlanName(), null);
    }

    @EventListener
    public void onPaymentSucceeded(PaymentSucceededEvent e) {
        if (e.purpose() != Payment.Purpose.SUBSCRIPTION) return;
        subscriptions.findById(e.subjectId()).ifPresent(s -> {
            if (s.getSubscriptionStatus() != Subscription.Status.PENDING_PAYMENT) return;
            SubscriptionPlan plan = plans.findById(s.getPlanId()).orElseThrow();
            s.setSubscriptionStatus(Subscription.Status.ACTIVE);
            s.setStartedAt(Instant.now());
            s.setExpiresAt(Instant.now().plus(Duration.ofDays(plan.getDurationDays())));
            notifications.notify(s.getSellerId(), NotificationService.Type.SUBSCRIPTION, "Subscription active",
                    "Your " + plan.getPlanName() + " plan is now active.", "SUBSCRIPTION", s.getId());
        });
    }

    @Scheduled(cron = "0 5 * * * *")
    public void expireSubscriptions() {
        for (Subscription s : subscriptions.findBySubscriptionStatusAndExpiresAtBefore(Subscription.Status.ACTIVE, Instant.now())) {
            s.setSubscriptionStatus(Subscription.Status.EXPIRED);
            notifications.notify(s.getSellerId(), NotificationService.Type.SUBSCRIPTION, "Subscription expired",
                    "Your plan has expired. Renew to keep your higher listing limit.", "SUBSCRIPTION", s.getId());
        }
    }

    // ------------------------------------------------------------------ admin helpers

    public record PlanRequest(@jakarta.validation.constraints.NotBlank String name, @NotNull SubscriptionPlan.Tier tier,
                              String description, @NotNull @jakarta.validation.constraints.DecimalMin("0.00") BigDecimal price,
                              @NotNull Long currencyId, Long countryId,
                              @NotNull @jakarta.validation.constraints.Min(1) Integer durationDays,
                              @NotNull @jakarta.validation.constraints.Min(1) Integer listingLimit,
                              @NotNull SubscriptionPlan.AnalyticsLevel analyticsLevel, boolean active) {}

    @Transactional(readOnly = true)
    public List<PlanDto> adminPlans() {
        return plans.findAllByOrderByCountryIdAscPriceAsc().stream().map(this::toDto).toList();
    }

    public PlanDto savePlan(UUID actor, Long id, PlanRequest r) {
        locations.currency(r.currencyId());
        SubscriptionPlan p = id == null ? new SubscriptionPlan() : plans.findById(id).orElseThrow(() -> ApiException.notFound("Plan not found."));
        p.setPlanName(r.name());
        p.setTier(r.tier());
        p.setDescription(r.description());
        p.setPrice(r.price());
        p.setCurrencyId(r.currencyId());
        p.setCountryId(r.countryId());
        p.setDurationDays(r.durationDays());
        p.setListingLimit(r.listingLimit());
        p.setAnalyticsLevel(r.analyticsLevel());
        p.setActive(r.active());
        plans.save(p);
        audit.log(actor, id == null ? "PLAN_CREATED" : "PLAN_UPDATED", "SubscriptionPlan", p.getId(), Map.of("price", r.price().toPlainString()));
        return toDto(p);
    }

    private PlanDto toDto(SubscriptionPlan p) {
        return new PlanDto(p.getId(), p.getPlanName(), p.getTier().name(), p.getDescription(), p.getPrice(),
                locations.currencyMap().get(p.getCurrencyId()), p.getDurationDays(), p.getListingLimit(), p.getAnalyticsLevel().name());
    }

    private SubscriptionDto toDto(Subscription s) {
        return new SubscriptionDto(s.getId(), plans.findById(s.getPlanId()).map(this::toDto).orElse(null),
                s.getSubscriptionStatus().name(), s.getStartedAt(), s.getExpiresAt(), s.getCreatedAt());
    }
}
