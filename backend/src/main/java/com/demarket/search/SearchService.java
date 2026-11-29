package com.demarket.search;

import com.demarket.category.CategoryService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import com.demarket.listing.ListingMapper;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.search.ListingSearchRepository.Hit;
import com.demarket.search.ListingSearchRepository.Result;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class SearchService {

    private static final double DEFAULT_RADIUS_KM = 25;
    private static final double MAX_RADIUS_KM = 500;

    private final ListingSearchRepository repository;
    private final ListingRepository listings;
    private final ListingMapper mapper;
    private final CategoryService categories;
    private final JdbcTemplate jdbc;

    public SearchService(ListingSearchRepository repository, ListingRepository listings, ListingMapper mapper,
                         CategoryService categories, JdbcTemplate jdbc) {
        this.repository = repository;
        this.listings = listings;
        this.mapper = mapper;
        this.categories = categories;
        this.jdbc = jdbc;
    }

    /** Keyword + filter search (also used for browsing when no keyword is given). */
    public PageResponse<ListingSummaryDto> search(SearchRequest req, UUID viewerId) {
        validate(req);
        return run(req, viewerId, req.sort());
    }

    /** Distance-ordered discovery around a point. */
    public PageResponse<ListingSummaryDto> nearby(SearchRequest req, UUID viewerId) {
        if (!req.hasCoordinates()) {
            throw ApiException.badRequest("COORDINATES_REQUIRED", "Provide lat and lng for nearby search.");
        }
        validate(req);
        double radius = req.radiusKm() == null ? DEFAULT_RADIUS_KM : Math.min(Math.max(req.radiusKm(), 0.5), MAX_RADIUS_KM);
        SearchRequest withRadius = new SearchRequest(req.q(), req.categoryId(), req.minPrice(), req.maxPrice(), req.currencyId(),
                req.condition(), req.countryId(), req.regionId(), req.cityId(), req.locationId(), req.sellerId(), req.negotiable(),
                req.lat(), req.lng(), radius, req.sort() == null ? "distance" : req.sort(), req.page(), req.size());
        return run(withRadius, viewerId, withRadius.sort());
    }

    public List<String> suggestions(String q) {
        if (q == null || q.trim().length() < 2) return List.of();
        return repository.suggestions(q, 8);
    }

    private PageResponse<ListingSummaryDto> run(SearchRequest req, UUID viewerId, String sort) {
        int page = Paging.page(req.page() == null ? 0 : req.page());
        int size = Paging.size(req.size() == null ? 20 : req.size());
        Set<Long> cats = req.categoryId() == null ? null : categories.branchIds(req.categoryId());

        Result result = repository.search(req, cats, sort, page, size);

        if (req.q() != null && !req.q().isBlank() && page == 0) {
            jdbc.update("insert into search_queries (user_id, query_text, result_count) values (?, ?, ?)",
                    viewerId, req.q().trim().substring(0, Math.min(200, req.q().trim().length())), (int) Math.min(result.total(), Integer.MAX_VALUE));
        }

        List<UUID> ids = result.hits().stream().map(Hit::id).toList();
        Map<UUID, Listing> byId = listings.findAllById(ids).stream().collect(Collectors.toMap(Listing::getId, Function.identity()));
        List<Listing> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        Map<UUID, Double> distances = new HashMap<>();
        result.hits().forEach(h -> { if (h.distanceKm() != null) distances.put(h.id(), h.distanceKm()); });

        return PageResponse.of(mapper.toSummaries(ordered, viewerId, distances), page, size, result.total());
    }

    private static void validate(SearchRequest req) {
        if (req.minPrice() != null && req.maxPrice() != null && req.minPrice().compareTo(req.maxPrice()) > 0) {
            throw ApiException.badRequest("INVALID_PRICE_RANGE", "Minimum price cannot be higher than maximum price.");
        }
        if (req.lat() != null && (req.lat() < -90 || req.lat() > 90)) throw ApiException.badRequest("INVALID_COORDINATES", "Invalid latitude.");
        if (req.lng() != null && (req.lng() < -180 || req.lng() > 180)) throw ApiException.badRequest("INVALID_COORDINATES", "Invalid longitude.");
        if ((req.lat() == null) != (req.lng() == null)) throw ApiException.badRequest("INVALID_COORDINATES", "Provide both lat and lng.");
        if (req.q() != null && req.q().length() > 100) throw ApiException.badRequest("QUERY_TOO_LONG", "Search text is too long.");
    }
}
