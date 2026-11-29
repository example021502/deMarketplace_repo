package com.demarket.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    public enum Status { PENDING, PROCESSING, SUCCESSFUL, FAILED, CANCELLED, REFUNDED, PARTIALLY_REFUNDED }

    public enum Purpose { ORDER, SUBSCRIPTION, PROMOTION }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String internalReference;

    @Enumerated(EnumType.STRING)
    private Purpose purpose;

    private UUID subjectId;
    private UUID orderId;
    private UUID payerId;
    private Long providerId;
    private String providerReference;
    private String idempotencyKey;

    @Column(precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(precision = 14, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(precision = 14, scale = 2)
    private BigDecimal commissionAmount = BigDecimal.ZERO;

    private Long currencyId;
    private Long countryId;

    @Enumerated(EnumType.STRING)
    private Status paymentStatus = Status.PENDING;

    private String paymentMethod;
    private String authorizationUrl;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant paidAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isOpen() {
        return paymentStatus == Status.PENDING || paymentStatus == Status.PROCESSING;
    }
}
