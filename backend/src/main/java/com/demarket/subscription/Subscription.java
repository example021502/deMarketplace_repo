package com.demarket.subscription;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@NoArgsConstructor
public class Subscription {

    public enum Status { PENDING_PAYMENT, ACTIVE, EXPIRED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID sellerId;
    private Long planId;

    @Enumerated(EnumType.STRING)
    private Status subscriptionStatus;

    private Instant startedAt;
    private Instant expiresAt;
    private Instant createdAt = Instant.now();
}
