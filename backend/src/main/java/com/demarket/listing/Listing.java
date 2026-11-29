package com.demarket.listing;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "listings")
@Getter
@Setter
@NoArgsConstructor
public class Listing {

    public enum ListingStatus { DRAFT, PENDING_MODERATION, ACTIVE, SOLD, EXPIRED, REJECTED, SUSPENDED, DELETED }

    public enum ProductCondition { BRAND_NEW, LIKE_NEW, EXCELLENT, GOOD, FAIR, FOR_PARTS_OR_REPAIR }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID sellerId;
    private Long categoryId;
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(precision = 14, scale = 2)
    private BigDecimal price;

    private Long currencyId;

    @Enumerated(EnumType.STRING)
    private ProductCondition productCondition;

    private boolean negotiable;
    private Long countryId;
    private Long cityId;
    private Long locationId;
    private Double latitude;
    private Double longitude;

    @Enumerated(EnumType.STRING)
    private ListingStatus listingStatus;

    private String moderationNote;
    private long viewCount;
    private Instant featuredUntil;
    private UUID soldToUserId;
    private Instant soldAt;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant expiresAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean isFeatured() {
        return featuredUntil != null && featuredUntil.isAfter(Instant.now());
    }
}
