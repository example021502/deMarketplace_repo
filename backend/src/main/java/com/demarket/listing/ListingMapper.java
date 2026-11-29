package com.demarket.listing;

import com.demarket.category.CategoryService;
import com.demarket.listing.ListingDtos.*;
import com.demarket.listing.ListingRepositories.FavoriteRepository;
import com.demarket.listing.ListingRepositories.ListingImageRepository;
import com.demarket.location.LocationService;
import com.demarket.location.LocationService.CurrencyDto;
import com.demarket.user.UserDtos.SellerSummary;
import com.demarket.user.UserService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/** Assembles listing DTOs with batched look-ups (no N+1 queries). */
@Component
@Transactional(readOnly = true)
public class ListingMapper {

    private final ListingImageRepository images;
    private final FavoriteRepository favorites;
    private final LocationService locations;
    private final CategoryService categories;
    private final UserService users;

    public ListingMapper(ListingImageRepository images, FavoriteRepository favorites, LocationService locations,
                         CategoryService categories, UserService users) {
        this.images = images;
        this.favorites = favorites;
        this.locations = locations;
        this.categories = categories;
        this.users = users;
    }

    public List<ListingSummaryDto> toSummaries(List<Listing> listings, UUID viewerId, Map<UUID, Double> distances) {
        if (listings.isEmpty()) return List.of();
        List<UUID> ids = listings.stream().map(Listing::getId).toList();

        Map<UUID, String> thumbs = new HashMap<>();
        images.findByListingIdInOrderByDisplayOrderAsc(ids).forEach(i -> thumbs.putIfAbsent(i.getListingId(), i.getImageUrl()));
        Map<UUID, Long> favCounts = new HashMap<>();
        favorites.countByListingIds(ids).forEach(row -> favCounts.put((UUID) row[0], (Long) row[1]));
        Set<UUID> myFavs = viewerId == null ? Set.of() : new HashSet<>(favorites.findFavoritedIds(viewerId, ids));

        Map<Long, CurrencyDto> currencies = locations.currencyMap();
        Map<Long, String> cityNames = locations.cityNames(listings.stream().map(Listing::getCityId).collect(Collectors.toSet()));
        Map<Long, String> areaNames = locations.areaNames(listings.stream().map(Listing::getLocationId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<Long, String> categoryNames = categories.names(listings.stream().map(Listing::getCategoryId).collect(Collectors.toSet()));
        Map<UUID, SellerSummary> sellers = users.sellerSummaries(listings.stream().map(Listing::getSellerId).collect(Collectors.toSet()));

        List<ListingSummaryDto> out = new ArrayList<>(listings.size());
        for (Listing l : listings) {
            SellerSummary s = sellers.get(l.getSellerId());
            Double dist = distances == null ? null : distances.get(l.getId());
            out.add(new ListingSummaryDto(l.getId(), l.getTitle(), l.getPrice(), currencies.get(l.getCurrencyId()),
                    l.getProductCondition().name(), l.isNegotiable(), thumbs.get(l.getId()), l.getCategoryId(),
                    categoryNames.get(l.getCategoryId()), cityNames.get(l.getCityId()),
                    l.getLocationId() == null ? null : areaNames.get(l.getLocationId()), l.getListingStatus().name(),
                    l.isFeatured(), myFavs.contains(l.getId()), dist == null ? null : Math.round(dist * 10.0) / 10.0,
                    l.getViewCount(), favCounts.getOrDefault(l.getId(), 0L), l.getSellerId(),
                    s == null ? "Seller" : s.displayName(), s != null && s.verified(), l.getCreatedAt(), l.getExpiresAt()));
        }
        return out;
    }

    public ListingDetailDto toDetail(Listing l, UUID viewerId, boolean privileged) {
        boolean owner = viewerId != null && viewerId.equals(l.getSellerId());
        List<ImageDto> imgs = images.findByListingIdOrderByDisplayOrderAsc(l.getId()).stream()
                .map(i -> new ImageDto(i.getId(), i.getImageUrl(), i.getDisplayOrder())).toList();
        Map<Long, String> cityNames = locations.cityNames(List.of(l.getCityId()));
        Map<Long, String> areaNames = l.getLocationId() == null ? Map.of() : locations.areaNames(List.of(l.getLocationId()));
        Map<Long, String> countryNames = locations.countryNames(List.of(l.getCountryId()));
        Map<Long, String> categoryNames = categories.names(List.of(l.getCategoryId()));
        boolean fav = viewerId != null && favorites.existsByUserIdAndListingId(viewerId, l.getId());
        SellerSummary seller = users.sellerSummaries(List.of(l.getSellerId())).get(l.getSellerId());
        boolean exact = owner || privileged;
        return new ListingDetailDto(l.getId(), l.getTitle(), l.getDescription(), l.getPrice(), locations.currencyMap().get(l.getCurrencyId()),
                l.getProductCondition().name(), l.isNegotiable(),
                new NamedRef(l.getCategoryId(), categoryNames.get(l.getCategoryId())),
                new NamedRef(l.getCountryId(), countryNames.get(l.getCountryId())),
                new NamedRef(l.getCityId(), cityNames.get(l.getCityId())),
                l.getLocationId() == null ? null : new NamedRef(l.getLocationId(), areaNames.get(l.getLocationId())),
                exact ? l.getLatitude() : approximate(l.getLatitude()), exact ? l.getLongitude() : approximate(l.getLongitude()),
                l.getListingStatus().name(), exact ? l.getModerationNote() : null, l.getViewCount(),
                favorites.countByListingId(l.getId()), fav, l.isFeatured(), imgs, seller, owner,
                l.getCreatedAt(), l.getUpdatedAt(), l.getExpiresAt());
    }

    /** Rounds to ~1 km so the precise pick-up spot is never exposed publicly. */
    private static Double approximate(Double v) {
        return v == null ? null : BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
