package com.demarket.listing;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "favorites")
@Getter
@Setter
@NoArgsConstructor
public class Favorite {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID userId;
    private UUID listingId;
    private Instant createdAt = Instant.now();

    public Favorite(UUID userId, UUID listingId) {
        this.userId = userId;
        this.listingId = listingId;
    }
}
