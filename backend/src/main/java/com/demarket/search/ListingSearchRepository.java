package com.demarket.search;

import com.demarket.listing.Listing;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Index-friendly dynamic search over {@code listings}. All values are bound parameters (no string concatenation of
 * user input), so SQL injection is not possible; sort keys come from a whitelist.
 */
@Repository
public class ListingSearchRepository {

    public record Hit(UUID id, Double distanceKm) {}

    public record Result(List<Hit> hits, long total) {}

    private static final double EARTH_RADIUS_KM = 6371.0;

    private final NamedParameterJdbcTemplate jdbc;

    public ListingSearchRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Result search(SearchRequest r, Collection<Long> categoryIds, String sort, int page, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        boolean geo = r.hasCoordinates();
        boolean hasQuery = r.q() != null && !r.q().isBlank();
        double radius = r.radiusKm() == null ? 0 : r.radiusKm();

        StringBuilder where = new StringBuilder("l.listing_status = 'ACTIVE' AND l.expires_at > now()");
        if (hasQuery) {
            String q = r.q().trim().toLowerCase();
            p.addValue("like", "%" + escapeLike(q) + "%");
            p.addValue("q", q);
            where.append(" AND (lower(l.title) LIKE :like ESCAPE '!' OR lower(l.description) LIKE :like ESCAPE '!')");
        }
        if (categoryIds != null && !categoryIds.isEmpty()) {
            p.addValue("cats", categoryIds);
            where.append(" AND l.category_id IN (:cats)");
        }
        if (r.minPrice() != null) {
            p.addValue("minPrice", r.minPrice());
            where.append(" AND l.price >= :minPrice");
        }
        if (r.maxPrice() != null) {
            p.addValue("maxPrice", r.maxPrice());
            where.append(" AND l.price <= :maxPrice");
        }
        if (r.currencyId() != null) {
            p.addValue("currencyId", r.currencyId());
            where.append(" AND l.currency_id = :currencyId");
        }
        if (r.condition() != null && !r.condition().isEmpty()) {
            p.addValue("conds", r.condition().stream().map(Listing.ProductCondition::name).toList());
            where.append(" AND l.product_condition IN (:conds)");
        }
        if (r.countryId() != null) {
            p.addValue("countryId", r.countryId());
            where.append(" AND l.country_id = :countryId");
        }
        if (r.regionId() != null) {
            p.addValue("regionId", r.regionId());
            where.append(" AND l.city_id IN (SELECT c.id FROM cities c WHERE c.region_id = :regionId)");
        }
        if (r.cityId() != null) {
            p.addValue("cityId", r.cityId());
            where.append(" AND l.city_id = :cityId");
        }
        if (r.locationId() != null) {
            p.addValue("locationId", r.locationId());
            where.append(" AND l.location_id = :locationId");
        }
        if (r.sellerId() != null) {
            p.addValue("sellerId", r.sellerId());
            where.append(" AND l.seller_id = :sellerId");
        }
        if (r.negotiable() != null) {
            p.addValue("negotiable", r.negotiable());
            where.append(" AND l.negotiable = :negotiable");
        }

        String dist = "NULL::double precision";
        if (geo) {
            p.addValue("lat", r.lat());
            p.addValue("lng", r.lng());
            dist = "(" + EARTH_RADIUS_KM + " * acos(least(1.0, cos(radians(:lat)) * cos(radians(l.latitude)) * cos(radians(l.longitude) - radians(:lng))"
                    + " + sin(radians(:lat)) * sin(radians(l.latitude))))) ";
            where.append(" AND l.latitude IS NOT NULL AND l.longitude IS NOT NULL");
            if (radius > 0) {
                // bounding box first so the (latitude, longitude) index prunes rows before the trig is evaluated
                double dLat = radius / 111.0;
                double dLng = radius / (111.0 * Math.max(0.01, Math.cos(Math.toRadians(r.lat()))));
                p.addValue("latMin", r.lat() - dLat).addValue("latMax", r.lat() + dLat)
                        .addValue("lngMin", r.lng() - dLng).addValue("lngMax", r.lng() + dLng);
                where.append(" AND l.latitude BETWEEN :latMin AND :latMax AND l.longitude BETWEEN :lngMin AND :lngMax");
            }
        }
        String rel = hasQuery ? "similarity(lower(l.title), :q)" : "0::real";

        String inner = "SELECT l.id, l.created_at, l.price, l.featured_until, " + dist + " AS dist, " + rel + " AS rel FROM listings l WHERE " + where;
        String outerFilter = geo && radius > 0 ? " WHERE t.dist <= :radius" : "";
        if (!outerFilter.isEmpty()) p.addValue("radius", radius);

        long total = jdbc.queryForObject("SELECT count(*) FROM (" + inner + ") t" + outerFilter, p, Long.class);
        if (total == 0) return new Result(List.of(), 0);

        p.addValue("limit", size).addValue("offset", (long) page * size);
        String sql = "SELECT t.id, t.dist FROM (" + inner + ") t" + outerFilter + " ORDER BY " + orderBy(sort, geo, hasQuery) + " LIMIT :limit OFFSET :offset";
        List<Hit> hits = new ArrayList<>(jdbc.query(sql, p, (rs, i) -> {
            double d = rs.getDouble("dist");
            return new Hit(rs.getObject("id", UUID.class), rs.wasNull() ? null : d);
        }));
        return new Result(hits, total);
    }

    public List<String> suggestions(String prefix, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("prefix", escapeLike(prefix.trim().toLowerCase()) + "%").addValue("limit", limit);
        return jdbc.queryForList("SELECT DISTINCT title FROM listings WHERE listing_status = 'ACTIVE' AND expires_at > now() "
                + "AND lower(title) LIKE :prefix ESCAPE '!' ORDER BY title LIMIT :limit", p, String.class);
    }

    private static String orderBy(String sort, boolean geo, boolean hasQuery) {
        String featured = "(t.featured_until IS NOT NULL AND t.featured_until > now()) DESC";
        String s = sort == null ? "" : sort.toLowerCase();
        return switch (s) {
            case "price_asc" -> "t.price ASC, t.created_at DESC";
            case "price_desc" -> "t.price DESC, t.created_at DESC";
            case "distance" -> geo ? "t.dist ASC, t.created_at DESC" : featured + ", t.created_at DESC";
            case "relevance" -> hasQuery ? featured + ", t.rel DESC, t.created_at DESC" : featured + ", t.created_at DESC";
            default -> featured + ", t.created_at DESC";
        };
    }

    private static String escapeLike(String s) {
        return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
