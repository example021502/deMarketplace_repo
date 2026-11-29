package com.demarket.business;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class BusinessRepositories {
    private BusinessRepositories() {}

    public interface BusinessRepository extends JpaRepository<Business, UUID> {
        Optional<Business> findByOwnerUserId(UUID ownerUserId);

        List<Business> findByOwnerUserIdIn(Collection<UUID> ownerIds);

        long countByVerificationStatus(Business.VerificationStatus status);
    }

    public interface SellerVerificationRepository extends JpaRepository<SellerVerification, UUID> {
        List<SellerVerification> findByBusinessIdOrderByCreatedAtDesc(UUID businessId);

        boolean existsByUserIdAndVerificationStatus(UUID userId, SellerVerification.Status status);

        boolean existsByBusinessIdAndVerificationStatus(UUID businessId, SellerVerification.Status status);

        Page<SellerVerification> findByVerificationStatusOrderByCreatedAtAsc(SellerVerification.Status status, Pageable pageable);

        Page<SellerVerification> findAllByOrderByCreatedAtDesc(Pageable pageable);

        long countByUserIdAndVerificationStatus(UUID userId, SellerVerification.Status status);

        @Query("select distinct v.userId from SellerVerification v where v.verificationStatus = com.demarket.business.SellerVerification.Status.APPROVED and v.userId in :ids")
        List<UUID> findApprovedUserIds(@Param("ids") Collection<UUID> ids);
    }
}
