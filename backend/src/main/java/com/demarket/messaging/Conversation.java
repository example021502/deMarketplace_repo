package com.demarket.messaging;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "conversations")
@Getter
@Setter
@NoArgsConstructor
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID listingId;
    private UUID buyerId;
    private UUID sellerId;
    private String lastMessagePreview;
    private UUID lastMessageSenderId;
    private Instant lastMessageAt;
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

    public boolean hasParticipant(UUID userId) {
        return buyerId.equals(userId) || sellerId.equals(userId);
    }

    public UUID otherParticipant(UUID userId) {
        return buyerId.equals(userId) ? sellerId : buyerId;
    }
}
