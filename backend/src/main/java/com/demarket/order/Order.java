package com.demarket.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Order {

    public enum Status { PENDING, CONFIRMED, COMPLETED, CANCELLED, DISPUTED }

    public enum DeliveryMethod { COLLECTION, SELLER_DELIVERY, PLATFORM_DELIVERY }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID buyerId;
    private UUID sellerId;
    private UUID listingId;

    @Column(precision = 14, scale = 2)
    private BigDecimal agreedPrice;

    private Long currencyId;

    @Enumerated(EnumType.STRING)
    private Status orderStatus = Status.PENDING;

    @Enumerated(EnumType.STRING)
    private DeliveryMethod deliveryMethod;

    private String notes;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant completedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean involves(UUID userId) {
        return buyerId.equals(userId) || sellerId.equals(userId);
    }
}
