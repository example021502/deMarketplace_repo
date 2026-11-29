package com.demarket.moderation;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reports")
@Getter
@Setter
@NoArgsConstructor
public class Report {

    public enum Type { LISTING, USER, CONVERSATION, SELLER_COMPLAINT, DELIVERY, PAYMENT, REVIEW }

    public enum Status { OPEN, UNDER_REVIEW, RESOLVED, DISMISSED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID reporterId;
    private UUID reportedUserId;
    private UUID listingId;
    private UUID conversationId;

    @Enumerated(EnumType.STRING)
    private Type reportType;

    private String reason;
    private String description;

    @Enumerated(EnumType.STRING)
    private Status reportStatus = Status.OPEN;

    private String resolutionNote;
    private UUID assignedTo;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant resolvedAt;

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
