package com.demarket.listing;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "listing_images")
@Getter
@Setter
@NoArgsConstructor
public class ListingImage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID listingId;
    private String imageUrl;
    private int displayOrder;
    private Instant createdAt = Instant.now();

    public ListingImage(UUID listingId, String imageUrl, int displayOrder) {
        this.listingId = listingId;
        this.imageUrl = imageUrl;
        this.displayOrder = displayOrder;
    }
}
