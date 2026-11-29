package com.demarket.advertising;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.storage.FileStorageService;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.location.LocationService;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Serves paid advertisements (public) and manages campaigns (administrators). */
@Service
@Transactional
public class AdService {

    /** What the public app receives - no spend or counters. */
    public record AdDto(UUID id, String imageUrl, String targetUrl, String placement) {}

    public record AdminAdDto(UUID id, UUID advertiserId, String campaignName, String imageUrl, String targetUrl, String placement,
                             Long countryId, Instant startDate, Instant endDate, String status, BigDecimal amountPaid, Long currencyId,
                             long impressions, long clicks, Instant createdAt) {}

    public record AdRequest(
            @NotBlank @Size(max = 150) String campaignName,
            @NotBlank @Size(max = 500) String imageUrl,
            @NotBlank @Size(max = 500) String targetUrl,
            @NotNull Advertisement.Placement placement,
            Long countryId,
            @NotNull Instant startDate,
            @NotNull Instant endDate,
            @NotNull Advertisement.Status status,
            @NotNull @DecimalMin("0.00") BigDecimal amountPaid,
            Long currencyId) {}

    private final AdRepository ads;
    private final FileStorageService storage;
    private final LocationService locations;
    private final AuditService audit;

    public AdService(AdRepository ads, FileStorageService storage, LocationService locations, AuditService audit) {
        this.ads = ads;
        this.storage = storage;
        this.locations = locations;
        this.audit = audit;
    }

    /** Up to {@code limit} live ads for a placement; least-shown first so campaigns rotate fairly. */
    public List<AdDto> serve(Advertisement.Placement placement, Long countryId, int limit) {
        List<Advertisement> live = ads.findServable(placement, countryId, Instant.now(), PageRequest.of(0, Math.max(1, Math.min(limit, 5))));
        if (!live.isEmpty()) ads.incrementImpressions(live.stream().map(Advertisement::getId).toList());
        return live.stream().map(a -> new AdDto(a.getId(), a.getImageUrl(), a.getTargetUrl(), a.getPlacement().name())).toList();
    }

    public void click(UUID id) {
        ads.incrementClicks(id);   // silently ignores unknown / inactive campaigns - nothing to reveal to a guest
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public PageResponse<AdminAdDto> adminList(int page, int size) {
        return PageResponse.of(ads.findAllByOrderByCreatedAtDesc(Paging.of(page, size)), AdService::toAdminDto);
    }

    public AdminAdDto save(UUID actor, UUID id, AdRequest r) {
        if (!r.endDate().isAfter(r.startDate())) throw ApiException.badRequest("INVALID_DATES", "The end date must be after the start date.");
        requireHttps(r.targetUrl(), "Target URL");
        requireHttps(r.imageUrl(), "Image URL");
        if (r.currencyId() != null) locations.currency(r.currencyId());
        Advertisement a = id == null ? new Advertisement() : ads.findById(id).orElseThrow(() -> ApiException.notFound("Advertisement not found."));
        if (id == null) a.setAdvertiserId(actor);
        a.setCampaignName(r.campaignName().trim());
        a.setImageUrl(r.imageUrl());
        a.setTargetUrl(r.targetUrl());
        a.setPlacement(r.placement());
        a.setCountryId(r.countryId());
        a.setStartDate(r.startDate());
        a.setEndDate(r.endDate());
        a.setCampaignStatus(r.status());
        a.setAmountPaid(r.amountPaid());
        a.setCurrencyId(r.currencyId());
        ads.save(a);
        audit.log(actor, id == null ? "AD_CREATED" : "AD_UPDATED", "Advertisement", a.getId(), Map.of("status", r.status().name()));
        return toAdminDto(a);
    }

    public void setStatus(UUID actor, UUID id, Advertisement.Status status) {
        Advertisement a = ads.findById(id).orElseThrow(() -> ApiException.notFound("Advertisement not found."));
        a.setCampaignStatus(status);
        audit.log(actor, "AD_" + status, "Advertisement", id);
    }

    public int endExpiredCampaigns() {
        List<Advertisement> expired = ads.findByCampaignStatusAndEndDateBefore(Advertisement.Status.ACTIVE, Instant.now());
        expired.forEach(a -> a.setCampaignStatus(Advertisement.Status.ENDED));
        return expired.size();
    }

    /** Ads link outwards and render inside the app, so both URLs must be https. */
    private void requireHttps(String url, String label) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw ApiException.badRequest("INVALID_URL", label + " must be an https:// address.");
            }
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_URL", label + " is not a valid address.");
        }
    }

    private static AdminAdDto toAdminDto(Advertisement a) {
        return new AdminAdDto(a.getId(), a.getAdvertiserId(), a.getCampaignName(), a.getImageUrl(), a.getTargetUrl(), a.getPlacement().name(),
                a.getCountryId(), a.getStartDate(), a.getEndDate(), a.getCampaignStatus().name(), a.getAmountPaid(), a.getCurrencyId(),
                a.getImpressions(), a.getClicks(), a.getCreatedAt());
    }
}
