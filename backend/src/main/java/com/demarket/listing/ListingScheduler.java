package com.demarket.listing;

import com.demarket.advertising.AdService;
import com.demarket.listing.Listing.ListingStatus;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.notification.NotificationService;
import com.demarket.notification.NotificationService.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Housekeeping jobs. Run on a single instance only - if the API is scaled out, move these behind a scheduler lock
 * (e.g. ShedLock) so notifications are not sent twice.
 */
@Component
public class ListingScheduler {

    private static final Logger log = LoggerFactory.getLogger(ListingScheduler.class);

    private final ListingRepository listings;
    private final NotificationService notifications;
    private final AdService ads;

    public ListingScheduler(ListingRepository listings, NotificationService notifications, AdService ads) {
        this.listings = listings;
        this.notifications = notifications;
        this.ads = ads;
    }

    /** Active listings past their expiry date leave the marketplace; the seller may renew them. */
    @Scheduled(cron = "0 20 * * * *")
    @Transactional
    public void expireListings() {
        List<Listing> expired = listings.findByListingStatusAndExpiresAtBefore(ListingStatus.ACTIVE, Instant.now());
        for (Listing l : expired) {
            l.setListingStatus(ListingStatus.EXPIRED);
            notifications.notify(l.getSellerId(), Type.LISTING_EXPIRED, "Listing expired",
                    "\"" + l.getTitle() + "\" has expired. Renew it to make it visible again.", "LISTING", l.getId());
        }
        int endedAds = ads.endExpiredCampaigns();
        if (!expired.isEmpty() || endedAds > 0) log.info("Expired {} listings and ended {} ad campaigns", expired.size(), endedAds);
    }

    /**
     * Runs once a day, so a listing falls into the 2-3 day window exactly once and is reminded exactly once.
     */
    @Scheduled(cron = "0 0 9 * * *")
    @Transactional
    public void remindExpiringSoon() {
        Instant now = Instant.now();
        List<Listing> soon = listings.findByListingStatusAndExpiresAtBetween(ListingStatus.ACTIVE, now.plus(Duration.ofDays(2)), now.plus(Duration.ofDays(3)));
        for (Listing l : soon) {
            notifications.notify(l.getSellerId(), Type.LISTING_EXPIRING, "Listing expiring soon",
                    "\"" + l.getTitle() + "\" expires in about 3 days.", "LISTING", l.getId());
        }
        if (!soon.isEmpty()) log.info("Sent {} expiry reminders", soon.size());
    }
}
