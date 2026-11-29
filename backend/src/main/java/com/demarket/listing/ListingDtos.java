package com.demarket.listing;

import com.demarket.location.LocationService.CurrencyDto;
import com.demarket.user.UserDtos.SellerSummary;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ListingDtos {
    private ListingDtos() {}

    public record ImageDto(UUID id, String url, int order) {}

    public record NamedRef(Long id, String name) {}

    /** Card shown in lists, search results and favourites. */
    public record ListingSummaryDto(UUID id, String title, BigDecimal price, CurrencyDto currency, String condition,
                                    boolean negotiable, String thumbnailUrl, Long categoryId, String categoryName,
                                    String cityName, String areaName, String status, boolean featured, boolean favorite,
                                    Double distanceKm, long viewCount, long favoriteCount, UUID sellerId,
                                    String sellerName, boolean sellerVerified, Instant createdAt, Instant expiresAt) {}

    /** Full product page. Coordinates are rounded for everyone except the owner (privacy). */
    public record ListingDetailDto(UUID id, String title, String description, BigDecimal price, CurrencyDto currency,
                                   String condition, boolean negotiable, NamedRef category, NamedRef country,
                                   NamedRef city, NamedRef area, Double latitude, Double longitude, String status,
                                   String moderationNote, long viewCount, long favoriteCount, boolean favorite,
                                   boolean featured, List<ImageDto> images, SellerSummary seller, boolean owner,
                                   Instant createdAt, Instant updatedAt, Instant expiresAt) {}

    public record ListingRequest(
            @NotBlank(message = "Title is required") @Size(min = 5, max = 200, message = "Title must be 5-200 characters") String title,
            @NotBlank(message = "Description is required") @Size(min = 10, max = 5000, message = "Description must be 10-5000 characters") String description,
            @NotNull(message = "Select a category") Long categoryId,
            @NotNull(message = "Price is required") @DecimalMin(value = "0.00", message = "Price cannot be negative")
            @Digits(integer = 12, fraction = 2, message = "Invalid price") BigDecimal price,
            Long currencyId,
            @NotNull(message = "Select the product condition") Listing.ProductCondition condition,
            boolean negotiable,
            @NotNull(message = "Select a country") Long countryId,
            @NotNull(message = "Select a city") Long cityId,
            Long locationId,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @Size(max = 12, message = "Too many images") List<@Size(max = 500) String> imageUrls,
            boolean saveAsDraft) {}

    public record StatusRequest(@NotNull(message = "Status is required") Listing.ListingStatus status,
                                UUID soldToUserId,
                                @Size(max = 300) String reason) {}
}
