package com.demarket.search;

import com.demarket.listing.Listing;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Query parameters shared by GET /listings, /search, /search/nearby and /categories/{id}/listings.
 * {@code sort}: newest (default) | price_asc | price_desc | distance | relevance.
 */
public record SearchRequest(
        String q,
        Long categoryId,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Long currencyId,
        List<Listing.ProductCondition> condition,
        Long countryId,
        Long regionId,
        Long cityId,
        Long locationId,
        UUID sellerId,
        Boolean negotiable,
        Double lat,
        Double lng,
        Double radiusKm,
        String sort,
        Integer page,
        Integer size) {

    public SearchRequest withCategory(Long id) {
        return new SearchRequest(q, id, minPrice, maxPrice, currencyId, condition, countryId, regionId, cityId, locationId,
                sellerId, negotiable, lat, lng, radiusKm, sort, page, size);
    }

    public SearchRequest withSort(String newSort) {
        return new SearchRequest(q, categoryId, minPrice, maxPrice, currencyId, condition, countryId, regionId, cityId,
                locationId, sellerId, negotiable, lat, lng, radiusKm, newSort, page, size);
    }

    public boolean hasCoordinates() {
        return lat != null && lng != null;
    }
}
