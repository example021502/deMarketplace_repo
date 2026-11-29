package com.demarket.delivery;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "delivery_orders")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryOrder {

    public enum Status {
        REQUESTED, QUOTED, CONFIRMED, AWAITING_COLLECTION, COLLECTED, IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, FAILED, CANCELLED, DISPUTED;

        private static final Map<Status, Set<Status>> NEXT = Map.of(
                REQUESTED, Set.of(QUOTED, CONFIRMED, CANCELLED),
                QUOTED, Set.of(CONFIRMED, CANCELLED),
                CONFIRMED, Set.of(AWAITING_COLLECTION, CANCELLED),
                AWAITING_COLLECTION, Set.of(COLLECTED, CANCELLED, FAILED),
                COLLECTED, Set.of(IN_TRANSIT, OUT_FOR_DELIVERY, FAILED),
                IN_TRANSIT, Set.of(OUT_FOR_DELIVERY, DELIVERED, FAILED),
                OUT_FOR_DELIVERY, Set.of(DELIVERED, FAILED),
                DELIVERED, Set.of(DISPUTED),
                FAILED, Set.of(DISPUTED, CANCELLED));

        public boolean canMoveTo(Status next) {
            return NEXT.getOrDefault(this, Set.of()).contains(next);
        }

        public boolean isTerminal() {
            return this == CANCELLED || this == DISPUTED;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID orderId;
    private Long partnerId;
    private String collectionAddress;
    private String destinationAddress;
    private Double destinationLat;
    private Double destinationLng;

    @Column(precision = 10, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    private Long currencyId;

    @Enumerated(EnumType.STRING)
    private Status deliveryStatus = Status.REQUESTED;

    private String trackingReference;
    private String cancelReason;
    private Instant createdAt;
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
