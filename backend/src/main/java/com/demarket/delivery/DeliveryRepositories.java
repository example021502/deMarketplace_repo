package com.demarket.delivery;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class DeliveryRepositories {
    private DeliveryRepositories() {}

    public interface PartnerRepository extends JpaRepository<DeliveryPartner, Long> {
        Optional<DeliveryPartner> findByPartnerCode(String partnerCode);

        @Query("select p from DeliveryPartner p where p.active = true and (p.countryId is null or p.countryId = :countryId) order by p.partnerName")
        List<DeliveryPartner> findActiveForCountry(@Param("countryId") Long countryId);
    }

    public interface DeliveryOrderRepository extends JpaRepository<DeliveryOrder, UUID> {
        List<DeliveryOrder> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

        boolean existsByOrderIdAndDeliveryStatusNotIn(UUID orderId, Collection<DeliveryOrder.Status> statuses);

        Optional<DeliveryOrder> findByPartnerIdAndTrackingReference(Long partnerId, String trackingReference);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select d from DeliveryOrder d where d.id = :id")
        Optional<DeliveryOrder> findByIdForUpdate(@Param("id") UUID id);

        long countByDeliveryStatus(DeliveryOrder.Status status);
    }

    public interface TrackingRepository extends JpaRepository<DeliveryTracking, UUID> {
        List<DeliveryTracking> findByDeliveryOrderIdOrderByEventTimestampAsc(UUID deliveryOrderId);

        boolean existsByDeliveryOrderIdAndEventReference(UUID deliveryOrderId, String eventReference);
    }
}
