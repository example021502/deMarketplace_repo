package com.demarket.listing;

import com.demarket.admin.SettingsService;
import com.demarket.category.CategoryService;
import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.storage.FileStorageService;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing.ListingStatus;
import com.demarket.listing.ListingDtos.*;
import com.demarket.listing.ListingRepositories.FavoriteRepository;
import com.demarket.listing.ListingRepositories.ListingImageRepository;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.location.Area;
import com.demarket.location.City;
import com.demarket.location.Country;
import com.demarket.location.LocationService;
import com.demarket.notification.NotificationService;
import com.demarket.notification.NotificationService.Type;
import com.demarket.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class ListingService {

    private static final Set<ListingStatus> EDITABLE = EnumSet.of(ListingStatus.DRAFT, ListingStatus.ACTIVE,
            ListingStatus.PENDING_MODERATION, ListingStatus.REJECTED, ListingStatus.EXPIRED);
    private static final Set<ListingStatus> COUNTS_TOWARDS_QUOTA = EnumSet.of(ListingStatus.ACTIVE, ListingStatus.PENDING_MODERATION);

    private final ListingRepository listings;
    private final ListingImageRepository images;
    private final FavoriteRepository favorites;
    private final LocationService locations;
    private final CategoryService categories;
    private final UserService users;
    private final FileStorageService storage;
    private final SettingsService settings;
    private final ListingQuotaService quota;
    private final ListingMapper mapper;
    private final NotificationService notifications;
    private final AuditService audit;
    private final AppProperties props;
    private final JdbcTemplate jdbc;

    public ListingService(ListingRepository listings, ListingImageRepository images, FavoriteRepository favorites,
                          LocationService locations, CategoryService categories, UserService users, FileStorageService storage,
                          SettingsService settings, ListingQuotaService quota, ListingMapper mapper,
                          NotificationService notifications, AuditService audit, AppProperties props, JdbcTemplate jdbc) {
        this.listings = listings;
        this.images = images;
        this.favorites = favorites;
        this.locations = locations;
        this.categories = categories;
        this.users = users;
        this.storage = storage;
        this.settings = settings;
        this.quota = quota;
        this.mapper = mapper;
        this.notifications = notifications;
        this.audit = audit;
        this.props = props;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ create / edit

    public ListingDetailDto create(UUID userId, ListingRequest req) {
        users.requireActive(userId);
        Listing l = new Listing();
        l.setSellerId(userId);
        List<String> imageUrls = apply(l, req, userId);
        if (req.saveAsDraft()) {
            l.setListingStatus(ListingStatus.DRAFT);
        } else {
            requireImages(imageUrls);
            ensureQuota(userId);
            l.setListingStatus(settings.requireModeration() ? ListingStatus.PENDING_MODERATION : ListingStatus.ACTIVE);
        }
        l.setExpiresAt(Instant.now().plus(Duration.ofDays(settings.expiryDays())));
        listings.save(l);
        saveImages(l.getId(), imageUrls);
        return mapper.toDetail(l, userId, false);
    }

    public ListingDetailDto update(UUID id, UUID userId, ListingRequest req) {
        users.requireActive(userId);
        Listing l = owned(id, userId);
        if (!EDITABLE.contains(l.getListingStatus())) {
            throw ApiException.conflict("NOT_EDITABLE", "This listing can no longer be edited (" + l.getListingStatus() + ").");
        }
        BigDecimal oldPrice = l.getPrice();
        Long oldCurrency = l.getCurrencyId();
        List<String> oldUrls = images.findByListingIdOrderByDisplayOrderAsc(id).stream().map(ListingImage::getImageUrl).toList();
        List<String> newUrls = apply(l, req, userId);

        ListingStatus status = l.getListingStatus();
        boolean publishing = status == ListingStatus.DRAFT && !req.saveAsDraft();
        if (publishing) {
            requireImages(newUrls);
            ensureQuota(userId);
            status = settings.requireModeration() ? ListingStatus.PENDING_MODERATION : ListingStatus.ACTIVE;
        } else if (status == ListingStatus.REJECTED || (status == ListingStatus.ACTIVE && settings.requireModeration())) {
            requireImages(newUrls);
            status = settings.requireModeration() ? ListingStatus.PENDING_MODERATION : ListingStatus.ACTIVE;
        } else if (status != ListingStatus.DRAFT) {
            requireImages(newUrls);
        }
        l.setListingStatus(status);
        l.setModerationNote(status == ListingStatus.REJECTED ? l.getModerationNote() : null);

        images.deleteByListingId(id);
        images.flush();
        saveImages(id, newUrls);
        oldUrls.stream().filter(u -> !newUrls.contains(u)).forEach(storage::deletePublic);

        if (status == ListingStatus.ACTIVE && oldCurrency.equals(l.getCurrencyId()) && l.getPrice().compareTo(oldPrice) < 0) {
            notifyFavoriters(l, Type.FAVORITE_PRICE_DROP, "Price drop",
                    "\"" + l.getTitle() + "\" is now cheaper.", userId);
        }
        return mapper.toDetail(l, userId, false);
    }

    // ------------------------------------------------------------------ status changes

    public ListingDetailDto changeStatus(UUID id, UUID userId, StatusRequest req) {
        users.requireActive(userId);
        Listing l = owned(id, userId);
        ListingStatus from = l.getListingStatus();
        ListingStatus to = req.status();
        switch (to) {
            case DRAFT -> {
                require(from == ListingStatus.ACTIVE || from == ListingStatus.PENDING_MODERATION, from, to);
                l.setListingStatus(ListingStatus.DRAFT);
            }
            case ACTIVE -> {
                require(from == ListingStatus.DRAFT || from == ListingStatus.EXPIRED || from == ListingStatus.SOLD, from, to);
                requireImages(images.findByListingIdOrderByDisplayOrderAsc(id).stream().map(ListingImage::getImageUrl).toList());
                ensureQuota(userId);
                l.setListingStatus(from == ListingStatus.DRAFT && settings.requireModeration() ? ListingStatus.PENDING_MODERATION : ListingStatus.ACTIVE);
                l.setExpiresAt(Instant.now().plus(Duration.ofDays(settings.expiryDays())));
                l.setSoldAt(null);
                l.setSoldToUserId(null);
            }
            case SOLD -> {
                require(from == ListingStatus.ACTIVE, from, to);
                if (req.soldToUserId() != null) {
                    if (req.soldToUserId().equals(userId)) throw ApiException.badRequest("You cannot sell to yourself.");
                    users.requireUser(req.soldToUserId());
                }
                l.setListingStatus(ListingStatus.SOLD);
                l.setSoldAt(Instant.now());
                l.setSoldToUserId(req.soldToUserId());
                notifyFavoriters(l, Type.FAVORITE_SOLD, "Item sold", "\"" + l.getTitle() + "\" has been sold.", userId);
            }
            case DELETED -> {
                require(from != ListingStatus.DELETED, from, to);
                l.setListingStatus(ListingStatus.DELETED);
            }
            default -> throw ApiException.badRequest("INVALID_STATUS", "You cannot set a listing to " + to + ".");
        }
        audit.log(userId, "LISTING_STATUS_" + l.getListingStatus(), "Listing", id);
        return mapper.toDetail(l, userId, false);
    }

    public void delete(UUID id, AuthenticatedUser actor) {
        Listing l = listings.findById(id).orElseThrow(() -> ApiException.notFound("Listing not found."));
        if (!l.getSellerId().equals(actor.getUserId()) && !actor.isModerator()) {
            throw ApiException.forbidden("You can only delete your own listings.");
        }
        l.setListingStatus(ListingStatus.DELETED);
        audit.log(actor.getUserId(), "LISTING_DELETED", "Listing", id);
    }

    /** Applied by moderators / admins / the report threshold. Notifies the seller. */
    public Listing applyModeration(UUID listingId, ListingStatus status, String note) {
        Listing l = listings.findById(listingId).orElseThrow(() -> ApiException.notFound("Listing not found."));
        l.setListingStatus(status);
        l.setModerationNote(note);
        if (status == ListingStatus.ACTIVE && l.getExpiresAt().isBefore(Instant.now())) {
            l.setExpiresAt(Instant.now().plus(Duration.ofDays(settings.expiryDays())));
        }
        switch (status) {
            case ACTIVE -> notifications.notify(l.getSellerId(), Type.LISTING_APPROVED, "Listing approved",
                    "\"" + l.getTitle() + "\" is now live.", "LISTING", l.getId());
            case REJECTED -> notifications.notify(l.getSellerId(), Type.LISTING_REJECTED, "Listing rejected",
                    "\"" + l.getTitle() + "\" was rejected" + (note == null ? "." : ": " + note), "LISTING", l.getId());
            case SUSPENDED, DELETED -> notifications.notify(l.getSellerId(), Type.LISTING_SUSPENDED, "Listing removed",
                    "\"" + l.getTitle() + "\" was removed by moderators" + (note == null ? "." : ": " + note), "LISTING", l.getId());
            default -> { }
        }
        return l;
    }

    // ------------------------------------------------------------------ reads

    public ListingDetailDto get(UUID id, AuthenticatedUser viewer) {
        Listing l = listings.findById(id).orElseThrow(() -> ApiException.notFound("Listing not found."));
        UUID viewerId = viewer == null ? null : viewer.getUserId();
        boolean owner = viewerId != null && viewerId.equals(l.getSellerId());
        boolean staff = viewer != null && viewer.isModerator();
        boolean publicVisible = l.getListingStatus() == ListingStatus.SOLD
                || (l.getListingStatus() == ListingStatus.ACTIVE && l.getExpiresAt().isAfter(Instant.now()));
        if (!owner && !staff && !publicVisible) throw ApiException.notFound("Listing not found.");
        if (!owner) {
            listings.incrementViews(id);
            jdbc.update("insert into listing_views (listing_id, viewer_id) values (?, ?)", id, viewerId);
        }
        return mapper.toDetail(l, viewerId, staff);
    }

    @Transactional(readOnly = true)
    public PageResponse<ListingSummaryDto> mine(UUID userId, ListingStatus status, int page, int size) {
        var pageable = Paging.of(page, size);
        Page<Listing> result = status == null
                ? listings.findBySellerIdAndListingStatusNotOrderByCreatedAtDesc(userId, ListingStatus.DELETED, pageable)
                : listings.findBySellerIdAndListingStatusOrderByCreatedAtDesc(userId, status, pageable);
        return new PageResponse<>(mapper.toSummaries(result.getContent(), userId, null), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    // ------------------------------------------------------------------ helpers

    public Listing requireListing(UUID id) {
        return listings.findById(id).orElseThrow(() -> ApiException.notFound("Listing not found."));
    }

    private Listing owned(UUID id, UUID userId) {
        Listing l = requireListing(id);
        if (!l.getSellerId().equals(userId)) throw ApiException.forbidden("You can only manage your own listings.");
        return l;
    }

    private void ensureQuota(UUID userId) {
        long live = listings.countBySellerIdAndListingStatusIn(userId, COUNTS_TOWARDS_QUOTA);
        int limit = quota.limitFor(userId);
        if (live >= limit) {
            throw ApiException.forbidden("LISTING_LIMIT_REACHED",
                    "You have reached your limit of " + limit + " active listings. Remove one or upgrade your plan.");
        }
    }

    private static void requireImages(List<String> urls) {
        if (urls.isEmpty()) throw ApiException.badRequest("IMAGES_REQUIRED", "Add at least one product image.");
    }

    private static void require(boolean ok, ListingStatus from, ListingStatus to) {
        if (!ok) throw ApiException.conflict("INVALID_TRANSITION", "A " + from + " listing cannot be changed to " + to + ".");
    }

    private void saveImages(UUID listingId, List<String> urls) {
        List<ListingImage> rows = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) rows.add(new ListingImage(listingId, urls.get(i), i));
        images.saveAll(rows);
    }

    private void notifyFavoriters(Listing l, String type, String title, String message, UUID except) {
        for (UUID uid : favorites.findUserIdsByListingId(l.getId())) {
            if (!uid.equals(except)) notifications.notify(uid, type, title, message, "LISTING", l.getId());
        }
    }

    /** Validates the request against reference data and copies it onto the entity; returns the validated image URLs. */
    private List<String> apply(Listing l, ListingRequest req, UUID userId) {
        Country country = locations.requireActiveCountry(req.countryId());
        City city = locations.requireCityInCountry(req.cityId(), country.getId());
        Area area = req.locationId() == null ? null : locations.requireAreaInCity(req.locationId(), city.getId());
        categories.requireUsable(req.categoryId(), country.getId());
        Long currencyId = req.currencyId() != null ? locations.currency(req.currencyId()).id() : country.getDefaultCurrencyId();

        if ((req.latitude() == null) != (req.longitude() == null)) {
            throw ApiException.badRequest("INVALID_COORDINATES", "Provide both latitude and longitude, or neither.");
        }
        Double lat = req.latitude();
        Double lng = req.longitude();
        if (lat == null && area != null) { lat = area.getLatitude(); lng = area.getLongitude(); }
        if (lat == null) { lat = city.getLatitude(); lng = city.getLongitude(); }

        List<String> urls = req.imageUrls() == null ? List.of() : req.imageUrls().stream().distinct().toList();
        if (urls.size() > props.getListings().getMaxImages()) {
            throw ApiException.badRequest("TOO_MANY_IMAGES", "You can upload up to " + props.getListings().getMaxImages() + " images.");
        }
        for (String url : urls) {
            if (!storage.isOwnedImage(url, userId, FileStorageService.Folder.LISTINGS)) {
                throw ApiException.badRequest("INVALID_IMAGE_URL", "Images must be uploaded through deMarket first.");
            }
        }

        l.setTitle(req.title().trim());
        l.setDescription(req.description().trim());
        l.setCategoryId(req.categoryId());
        l.setPrice(req.price());
        l.setCurrencyId(currencyId);
        l.setProductCondition(req.condition());
        l.setNegotiable(req.negotiable());
        l.setCountryId(country.getId());
        l.setCityId(city.getId());
        l.setLocationId(area == null ? null : area.getId());
        l.setLatitude(lat);
        l.setLongitude(lng);
        return urls;
    }
}
