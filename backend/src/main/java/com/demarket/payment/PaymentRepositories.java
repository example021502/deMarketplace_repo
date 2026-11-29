package com.demarket.payment;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class PaymentRepositories {
    private PaymentRepositories() {}

    public interface PaymentRepository extends JpaRepository<Payment, UUID> {
        Optional<Payment> findByPayerIdAndIdempotencyKey(UUID payerId, String idempotencyKey);

        Optional<Payment> findByInternalReference(String internalReference);

        Optional<Payment> findByProviderIdAndProviderReference(Long providerId, String providerReference);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from Payment p where p.id = :id")
        Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

        List<Payment> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

        Page<Payment> findByPayerIdOrderByCreatedAtDesc(UUID payerId, Pageable pageable);

        boolean existsByOrderIdAndPaymentStatus(UUID orderId, Payment.Status status);

        boolean existsBySubjectIdAndPurposeAndPaymentStatus(UUID subjectId, Payment.Purpose purpose, Payment.Status status);

        List<Payment> findBySubjectIdAndPurposeAndPaymentStatusIn(UUID subjectId, Payment.Purpose purpose, Collection<Payment.Status> statuses);

        long countByPaymentStatus(Payment.Status status);

        List<Payment> findTop50ByPaymentStatusAndUpdatedAtBeforeAndCreatedAtAfter(Payment.Status status, java.time.Instant updatedBefore, java.time.Instant createdAfter);
    }

    public interface PaymentProviderConfigRepository extends JpaRepository<PaymentProviderConfig, Long> {
        List<PaymentProviderConfig> findByProviderCodeAndActiveTrue(String providerCode);

        @Query("select p from PaymentProviderConfig p where p.active = true and (p.countryId is null or p.countryId = :countryId) order by p.providerName")
        List<PaymentProviderConfig> findActiveForCountry(@Param("countryId") Long countryId);
    }

    public interface PaymentEventRepository extends JpaRepository<PaymentEvent, UUID> {
        boolean existsByProviderCodeAndEventReference(String providerCode, String eventReference);
    }
}
