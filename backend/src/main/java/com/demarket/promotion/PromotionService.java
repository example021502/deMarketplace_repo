package com.demarket.promotion;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.location.LocationService;
import com.demarket.location.LocationService.CurrencyDto;
import com.demarket.notification.NotificationService;
import com.demarket.payment.PayableResolver;
import com.demarket.payment.Payment;
import com.demarket.payment.PaymentSucceededEvent;
import com.demarket.promotion.PromotionRepositories.PackageRepository;
import com.demarket.promotion.PromotionRepositories.PromotionRepository;
import com.demarket.user.UserService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Paid "featured listing" promotions (spec 7.1). */
@Service
@Transactional
public class PromotionService implements PayableResolver {

    public record PackageDto(Long id, String name, String type, String description, BigDecimal price, CurrencyDto currency, int durationDays) {}

    public record PromotionDto(UUID id, UUID listingId, String listingTitle, PackageDto promotionPackage, String status,
                               Instant startDate, Instant endDate, Instant createdAt) {}

    public record PromoteRequest(@NotNull(message = "Choose a listing") UUID listingId, @NotNull(message = "Choose a package") Long packageId) {}

    public record PromotionAnalytics(UUID promotionId, long views, long favorites, long conversations, Instant from, Instant to) {}

    public record PackageRequest(@NotBlank String name, String description, @NotNull @jakarta.validation.constraints.DecimalMin("0.00") BigDecimal price,
                                 @NotNull Long currencyId, Long countryId, @NotNull @jakarta.validation.constraints.Min(1) Integer durationDays, boolean active) {}

    private final PackageRepository packages;
    private final PromotionRepository promotions;
    private final ListingRepository listings;
    private final UserService users;
    private final LocationService locations;
    private final NotificationService notifications;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public PromotionService(PackageRepository packages, PromotionRepository promotions, ListingRepository listings, UserService users,
                            LocationService locations, NotificationService notifications, AuditService audit, JdbcTemplate jdbc) {
        this.packages = packages;
        this.promotions = promotions;
        this.listings = listings;
        this.users = users;
        this.locations = locations;
        this.notifications = notifications;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<PackageDto> packages(Long countryId) {
        return packages.findByActiveTrueOrderByPriceAsc().stream()
                .filter(p -> p.getCountryId() == null || countryId == null || p.getCountryId().equals(countryId))
                .map(this::toDto).toList();
    }

    /** Creates a promotion awaiting payment (pay with POST /payments/initialize, purpose PROMOTION). */
    public PromotionDto promote(UUID userId, PromoteRequest req) {
        users.requireActive(userId);
        Listing l = listings.findById(req.listingId()).filter(x -> x.getSellerId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Listing not found."));
        if (l.getListingStatus() != Listing.ListingStatus.ACTIVE) {
            throw ApiException.badRequest("LISTING_NOT_ACTIVE", "Only active listings can be promoted.");
        }
        PromotionPackage pkg = packages.findById(req.packageId()).filter(PromotionPackage::isActive)
                .orElseThrow(() -> ApiException.notFound("Package not found."));
        for (Promotion existing : promotions.findByOwnerIdOrderByCreatedAtDesc(userId)) {
            if (existing.getListingId().equals(l.getId()) && existing.getPromotionStatus() == Promotion.Status.PENDING_PAYMENT) {
                if (existing.getPackageId().equals(pkg.getId())) return toDto(existing);
                existing.setPromotionStatus(Promotion.Status.CANCELLED);
            }
        }
        Promotion p = new Promotion();
        p.setListingId(l.getId());
        p.setOwnerId(userId);
        p.setPackageId(pkg.getId());
        p.setPromotionType(pkg.getPromotionType());
        promotions.save(p);
        return toDto(p);
    }

    @Transactional(readOnly = true)
    public List<PromotionDto> mine(UUID userId) {
        return promotions.findByOwnerIdOrderByCreatedAtDesc(userId).stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public PromotionAnalytics analytics(UUID userId, UUID promotionId) {
        Promotion p = promotions.findById(promotionId).filter(x -> x.getOwnerId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Promotion not found."));
        if (p.getStartDate() == null) return new PromotionAnalytics(p.getId(), 0, 0, 0, null, null);
        Instant to = p.getEndDate().isBefore(Instant.now()) ? p.getEndDate() : Instant.now();
        java.sql.Timestamp from = java.sql.Timestamp.from(p.getStartDate());
        java.sql.Timestamp until = java.sql.Timestamp.from(to);
        Long views = jdbc.queryForObject("select count(*) from listing_views where listing_id = ? and viewed_at between ? and ?", Long.class, p.getListingId(), from, until);
        Long favs = jdbc.queryForObject("select count(*) from favorites where listing_id = ? and created_at between ? and ?", Long.class, p.getListingId(), from, until);
        Long convs = jdbc.queryForObject("select count(*) from conversations where listing_id = ? and created_at between ? and ?", Long.class, p.getListingId(), from, until);
        return new PromotionAnalytics(p.getId(), views == null ? 0 : views, favs == null ? 0 : favs, convs == null ? 0 : convs, p.getStartDate(), to);
    }

    // ------------------------------------------------------------------ payment integration

    @Override
    public Payment.Purpose purpose() {
        return Payment.Purpose.PROMOTION;
    }

    @Override
    @Transactional(readOnly = true)
    public Payable resolve(UUID promotionId, UUID payerId) {
        Promotion p = promotions.findById(promotionId).filter(x -> x.getOwnerId().equals(payerId))
                .orElseThrow(() -> ApiException.notFound("Promotion not found."));
        if (p.getPromotionStatus() != Promotion.Status.PENDING_PAYMENT) {
            throw ApiException.conflict("NOT_PAYABLE", "This promotion is not awaiting payment.");
        }
        PromotionPackage pkg = packages.findById(p.getPackageId()).orElseThrow();
        Long countryId = listings.findById(p.getListingId()).map(Listing::getCountryId).orElse(pkg.getCountryId());
        return new Payable(pkg.getPrice(), pkg.getCurrencyId(), countryId, "deMarket " + pkg.getPackageName(), null);
    }

    @EventListener
    public void onPaymentSucceeded(PaymentSucceededEvent e) {
        if (e.purpose() != Payment.Purpose.PROMOTION) return;
        promotions.findById(e.subjectId()).ifPresent(p -> {
            if (p.getPromotionStatus() != Promotion.Status.PENDING_PAYMENT) return;
            PromotionPackage pkg = packages.findById(p.getPackageId()).orElseThrow();
            Instant start = Instant.now();
            Instant end = start.plus(Duration.ofDays(pkg.getDurationDays()));
            p.setPromotionStatus(Promotion.Status.ACTIVE);
            p.setStartDate(start);
            p.setEndDate(end);
            listings.findById(p.getListingId()).ifPresent(l -> {
                if (l.getFeaturedUntil() == null || l.getFeaturedUntil().isBefore(end)) l.setFeaturedUntil(end);
            });
            notifications.notify(p.getOwnerId(), NotificationService.Type.PROMOTION, "Listing promoted",
                    "Your listing is featured until " + end.toString().substring(0, 10) + ".", "LISTING", p.getListingId());
        });
    }

    @Scheduled(cron = "0 10 * * * *")
    public void expirePromotions() {
        for (Promotion p : promotions.findByPromotionStatusAndEndDateBefore(Promotion.Status.ACTIVE, Instant.now())) {
            p.setPromotionStatus(Promotion.Status.EXPIRED);
        }
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public List<PackageDto> adminPackages() {
        return packages.findAllByOrderByCountryIdAscPriceAsc().stream().map(this::toDto).toList();
    }

    public PackageDto savePackage(UUID actor, Long id, PackageRequest r) {
        locations.currency(r.currencyId());
        PromotionPackage p = id == null ? new PromotionPackage() : packages.findById(id).orElseThrow(() -> ApiException.notFound("Package not found."));
        p.setPackageName(r.name());
        p.setDescription(r.description());
        p.setPrice(r.price());
        p.setCurrencyId(r.currencyId());
        p.setCountryId(r.countryId());
        p.setDurationDays(r.durationDays());
        p.setActive(r.active());
        packages.save(p);
        audit.log(actor, id == null ? "PROMO_PACKAGE_CREATED" : "PROMO_PACKAGE_UPDATED", "PromotionPackage", p.getId(), Map.of("price", r.price().toPlainString()));
        return toDto(p);
    }

    private PackageDto toDto(PromotionPackage p) {
        return new PackageDto(p.getId(), p.getPackageName(), p.getPromotionType(), p.getDescription(), p.getPrice(),
                locations.currencyMap().get(p.getCurrencyId()), p.getDurationDays());
    }

    private PromotionDto toDto(Promotion p) {
        String title = listings.findById(p.getListingId()).map(Listing::getTitle).orElse(null);
        return new PromotionDto(p.getId(), p.getListingId(), title, packages.findById(p.getPackageId()).map(this::toDto).orElse(null),
                p.getPromotionStatus().name(), p.getStartDate(), p.getEndDate(), p.getCreatedAt());
    }
}
