package com.demarket.promotion;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PromotionRepositories {
    private PromotionRepositories() {}

    public interface PackageRepository extends JpaRepository<PromotionPackage, Long> {
        List<PromotionPackage> findByActiveTrueOrderByPriceAsc();

        List<PromotionPackage> findAllByOrderByCountryIdAscPriceAsc();
    }

    public interface PromotionRepository extends JpaRepository<Promotion, UUID> {
        List<Promotion> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

        List<Promotion> findByListingIdAndPromotionStatus(UUID listingId, Promotion.Status status);

        List<Promotion> findByPromotionStatusAndEndDateBefore(Promotion.Status status, Instant before);

        long countByPromotionStatus(Promotion.Status status);
    }
}
