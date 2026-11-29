package com.demarket.promotion;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "promotions")
@Getter
@Setter
@NoArgsConstructor
public class Promotion {

    public enum Status { PENDING_PAYMENT, ACTIVE, EXPIRED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID listingId;
    private UUID ownerId;
    private Long packageId;
    private String promotionType = "FEATURED";
    private Instant startDate;
    private Instant endDate;

    @Enumerated(EnumType.STRING)
    private Status promotionStatus = Status.PENDING_PAYMENT;

    private Instant createdAt = Instant.now();
}
