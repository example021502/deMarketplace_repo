package com.demarket.subscription;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SubscriptionRepositories {
    private SubscriptionRepositories() {}

    public interface PlanRepository extends JpaRepository<SubscriptionPlan, Long> {
        List<SubscriptionPlan> findByActiveTrueOrderByPriceAsc();

        List<SubscriptionPlan> findAllByOrderByCountryIdAscPriceAsc();
    }

    public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {
        List<Subscription> findBySellerIdOrderByCreatedAtDesc(UUID sellerId);

        List<Subscription> findBySellerIdAndSubscriptionStatusAndExpiresAtAfter(UUID sellerId, Subscription.Status status, Instant after);

        List<Subscription> findBySubscriptionStatusAndExpiresAtBefore(Subscription.Status status, Instant before);

        long countBySubscriptionStatus(Subscription.Status status);
    }
}
