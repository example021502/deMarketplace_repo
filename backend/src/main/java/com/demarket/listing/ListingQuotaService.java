package com.demarket.listing;

import com.demarket.admin.SettingsService;
import com.demarket.subscription.Subscription;
import com.demarket.subscription.SubscriptionPlan;
import com.demarket.subscription.SubscriptionRepositories.PlanRepository;
import com.demarket.subscription.SubscriptionRepositories.SubscriptionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** How many live listings a seller may have: the best active subscription plan, otherwise the free limit. */
@Service
@Transactional(readOnly = true)
public class ListingQuotaService {

    private final SubscriptionRepository subscriptions;
    private final PlanRepository plans;
    private final SettingsService settings;

    public ListingQuotaService(SubscriptionRepository subscriptions, PlanRepository plans, SettingsService settings) {
        this.subscriptions = subscriptions;
        this.plans = plans;
        this.settings = settings;
    }

    public int limitFor(UUID sellerId) {
        int best = settings.freeListingLimit();
        for (Subscription s : subscriptions.findBySellerIdAndSubscriptionStatusAndExpiresAtAfter(sellerId, Subscription.Status.ACTIVE, Instant.now())) {
            best = Math.max(best, plans.findById(s.getPlanId()).map(SubscriptionPlan::getListingLimit).orElse(best));
        }
        return best;
    }
}
