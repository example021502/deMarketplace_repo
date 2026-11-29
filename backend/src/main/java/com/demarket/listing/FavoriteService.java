package com.demarket.listing;

import com.demarket.common.exception.ApiException;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import com.demarket.listing.ListingRepositories.FavoriteRepository;
import com.demarket.listing.ListingRepositories.ListingRepository;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class FavoriteService {

    private final FavoriteRepository favorites;
    private final ListingRepository listings;
    private final ListingMapper mapper;

    public FavoriteService(FavoriteRepository favorites, ListingRepository listings, ListingMapper mapper) {
        this.favorites = favorites;
        this.listings = listings;
        this.mapper = mapper;
    }

    public void add(UUID userId, UUID listingId) {
        Listing l = listings.findById(listingId).orElseThrow(() -> ApiException.notFound("Listing not found."));
        if (l.getListingStatus() != Listing.ListingStatus.ACTIVE && l.getListingStatus() != Listing.ListingStatus.SOLD) {
            throw ApiException.notFound("Listing not found.");
        }
        if (!favorites.existsByUserIdAndListingId(userId, listingId)) {
            favorites.save(new Favorite(userId, listingId));
        }
    }

    public void remove(UUID userId, UUID listingId) {
        favorites.deleteByUserIdAndListingId(userId, listingId);
    }

    @Transactional(readOnly = true)
    public PageResponse<ListingSummaryDto> list(UUID userId, int page, int size) {
        Page<Favorite> result = favorites.findByUserIdOrderByCreatedAtDesc(userId, Paging.of(page, size));
        List<UUID> ids = result.getContent().stream().map(Favorite::getListingId).toList();
        Map<UUID, Listing> byId = listings.findAllById(ids).stream().collect(Collectors.toMap(Listing::getId, Function.identity()));
        List<Listing> ordered = ids.stream().map(byId::get)
                .filter(l -> l != null && l.getListingStatus() != Listing.ListingStatus.DELETED).toList();
        return new PageResponse<>(mapper.toSummaries(ordered, userId, null), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }
}
