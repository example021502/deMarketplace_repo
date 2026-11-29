package com.demarket.business;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A verification submission. {@code documentReference} is a private storage key, never a public URL. */
@Entity
@Table(name = "seller_verifications")
@Getter
@Setter
@NoArgsConstructor
public class SellerVerification {

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID userId;
    private UUID businessId;
    private String verificationType;
    private String documentReference;

    @Enumerated(EnumType.STRING)
    private Status verificationStatus = Status.PENDING;

    private String reviewNote;
    private UUID reviewedBy;
    private Instant reviewedAt;
    private Instant createdAt = Instant.now();
}
