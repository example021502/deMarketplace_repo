package com.demarket.analytics;

import com.demarket.listing.Listing.ListingStatus;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.subscription.Subscription;
import com.demarket.subscription.SubscriptionPlan;
import com.demarket.subscription.SubscriptionPlan.AnalyticsLevel;
import com.demarket.subscription.SubscriptionRepositories.PlanRepository;
import com.demarket.subscription.SubscriptionRepositories.SubscriptionRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Seller analytics. Everyone gets basic listing counts; views / favourites / enquiries need a plan with BASIC analytics,
 * and the time series, conversion and per-listing breakdown need ADVANCED. Only the caller's own data is ever queried.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    public record DailyViews(LocalDate date, long views) {}

    public record ListingPerformance(UUID listingId, String title, long views, long favorites, long conversations) {}

    public record SellerAnalytics(String level, int days, long activeListings, long soldListings, Long totalViews, Long totalFavorites,
                                  Long totalConversations, Long completedOrders, BigDecimal revenue, Double conversionRate,
                                  List<DailyViews> viewsByDay, List<ListingPerformance> topListings) {}

    private final JdbcTemplate jdbc;
    private final ListingRepository listings;
    private final SubscriptionRepository subscriptions;
    private final PlanRepository plans;

    public AnalyticsService(JdbcTemplate jdbc, ListingRepository listings, SubscriptionRepository subscriptions, PlanRepository plans) {
        this.jdbc = jdbc;
        this.listings = listings;
        this.subscriptions = subscriptions;
        this.plans = plans;
    }

    public AnalyticsLevel levelFor(UUID sellerId) {
        AnalyticsLevel best = AnalyticsLevel.NONE;
        for (Subscription s : subscriptions.findBySellerIdAndSubscriptionStatusAndExpiresAtAfter(sellerId, Subscription.Status.ACTIVE, Instant.now())) {
            AnalyticsLevel level = plans.findById(s.getPlanId()).map(SubscriptionPlan::getAnalyticsLevel).orElse(AnalyticsLevel.NONE);
            if (level.ordinal() > best.ordinal()) best = level;
        }
        return best;
    }

    public SellerAnalytics seller(UUID sellerId, int days) {
        int window = Math.max(1, Math.min(days, 90));
        Instant since = Instant.now().minus(window, ChronoUnit.DAYS);
        AnalyticsLevel level = levelFor(sellerId);
        long active = listings.countBySellerIdAndListingStatus(sellerId, ListingStatus.ACTIVE);
        long sold = listings.countBySellerIdAndListingStatus(sellerId, ListingStatus.SOLD);
        if (level == AnalyticsLevel.NONE) {
            return new SellerAnalytics(level.name(), window, active, sold, null, null, null, null, null, null, null, null);
        }

        long views = count("select count(*) from listing_views v join listings l on l.id = v.listing_id " +
                "where l.seller_id = ? and v.viewed_at >= ?", sellerId, since);
        long favorites = count("select count(*) from favorites f join listings l on l.id = f.listing_id " +
                "where l.seller_id = ? and f.created_at >= ?", sellerId, since);
        long conversations = count("select count(*) from conversations c where c.seller_id = ? and c.created_at >= ?", sellerId, since);
        if (level == AnalyticsLevel.BASIC) {
            return new SellerAnalytics(level.name(), window, active, sold, views, favorites, conversations, null, null, null, null, null);
        }

        long completed = count("select count(*) from orders o where o.seller_id = ? and o.order_status = 'COMPLETED' and o.completed_at >= ?", sellerId, since);
        BigDecimal revenue = jdbc.queryForObject("select coalesce(sum(agreed_price), 0) from orders where seller_id = ? and order_status = 'COMPLETED' and completed_at >= ?",
                BigDecimal.class, sellerId, java.sql.Timestamp.from(since));
        double conversion = conversations == 0 ? 0 : Math.round(completed * 1000.0 / conversations) / 10.0;

        List<DailyViews> byDay = jdbc.query("select date_trunc('day', v.viewed_at)::date as d, count(*) as n from listing_views v " +
                        "join listings l on l.id = v.listing_id where l.seller_id = ? and v.viewed_at >= ? group by d order by d",
                (rs, i) -> new DailyViews(rs.getObject("d", Date.class).toLocalDate(), rs.getLong("n")), sellerId, java.sql.Timestamp.from(since));

        List<ListingPerformance> top = jdbc.query("select l.id, l.title, " +
                        "(select count(*) from listing_views v where v.listing_id = l.id and v.viewed_at >= ?) as views, " +
                        "(select count(*) from favorites f where f.listing_id = l.id and f.created_at >= ?) as favs, " +
                        "(select count(*) from conversations c where c.listing_id = l.id and c.created_at >= ?) as convs " +
                        "from listings l where l.seller_id = ? and l.listing_status <> 'DELETED' order by views desc limit 10",
                (rs, i) -> new ListingPerformance(rs.getObject("id", UUID.class), rs.getString("title"), rs.getLong("views"),
                        rs.getLong("favs"), rs.getLong("convs")),
                java.sql.Timestamp.from(since), java.sql.Timestamp.from(since), java.sql.Timestamp.from(since), sellerId);

        return new SellerAnalytics(level.name(), window, active, sold, views, favorites, conversations, completed, revenue, conversion, byDay, top);
    }

    private long count(String sql, UUID sellerId, Instant since) {
        Long n = jdbc.queryForObject(sql, Long.class, sellerId, java.sql.Timestamp.from(since));
        return n == null ? 0 : n;
    }
}
