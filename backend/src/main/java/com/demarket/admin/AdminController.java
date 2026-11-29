package com.demarket.admin;

import com.demarket.admin.AdminService.*;
import com.demarket.advertising.AdService;
import com.demarket.advertising.AdService.AdRequest;
import com.demarket.advertising.AdService.AdminAdDto;
import com.demarket.advertising.Advertisement;
import com.demarket.business.SellerVerification;
import com.demarket.category.CategoryService;
import com.demarket.category.CategoryService.CategoryDto;
import com.demarket.category.CategoryService.CategoryRequest;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.storage.FileStorageService;
import com.demarket.common.web.MessageResponse;
import com.demarket.common.web.PageResponse;
import com.demarket.listing.Listing.ListingStatus;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import com.demarket.moderation.Report;
import com.demarket.moderation.ReportService;
import com.demarket.moderation.ReportService.ReportDto;
import com.demarket.moderation.ReportService.UpdateReportRequest;
import com.demarket.promotion.PromotionService;
import com.demarket.promotion.PromotionService.PackageDto;
import com.demarket.promotion.PromotionService.PackageRequest;
import com.demarket.review.Review;
import com.demarket.review.ReviewService;
import com.demarket.subscription.SubscriptionService;
import com.demarket.subscription.SubscriptionService.PlanDto;
import com.demarket.subscription.SubscriptionService.PlanRequest;
import com.demarket.user.User;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Back-office API. {@code /admin/**} is already limited to staff by the security filter chain; the method-level
 * annotations narrow it: moderators handle reports and listings, everything else is administrator-only.
 */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin")
public class AdminController {

    private final AdminService admin;
    private final ReportService reportService;
    private final CategoryService categories;
    private final SubscriptionService subscriptions;
    private final PromotionService promotions;
    private final SettingsService settings;
    private final ReviewService reviews;
    private final AdService ads;

    public AdminController(AdminService admin, ReportService reportService, CategoryService categories, SubscriptionService subscriptions,
                           PromotionService promotions, SettingsService settings, ReviewService reviews, AdService ads) {
        this.admin = admin;
        this.reportService = reportService;
        this.categories = categories;
        this.subscriptions = subscriptions;
        this.promotions = promotions;
        this.settings = settings;
        this.reviews = reviews;
        this.ads = ads;
    }

    // ---------------------------------------------------------------- dashboard (staff)

    @GetMapping("/dashboard")
    public DashboardDto dashboard(@AuthenticationPrincipal AuthenticatedUser user) {
        return admin.dashboard();
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasRole('ADMIN')")
    public List<RevenueLine> revenue(@AuthenticationPrincipal AuthenticatedUser user,
                                     @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
        return admin.revenue(from, to);
    }

    // ---------------------------------------------------------------- users

    @GetMapping("/users")
    public PageResponse<AdminUserDto> users(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) String q,
                                            @RequestParam(required = false) User.AccountStatus status,
                                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.searchUsers(q, status, page, size);
    }

    @GetMapping("/users/{id}")
    public AdminUserDto user(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return admin.getUser(id);
    }

    @PostMapping("/users/{id}/suspend")
    public AdminUserDto suspend(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody SuspendRequest request) {
        return admin.suspend(user.getUserId(), user.isAdmin(), id, request.reason());
    }

    @PostMapping("/users/{id}/restore")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminUserDto restore(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody SuspendRequest request) {
        return admin.restore(user.getUserId(), id, request.reason());
    }

    @PutMapping("/users/{id}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminUserDto roles(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody RolesRequest request) {
        return admin.setRoles(user.getUserId(), id, request.roles());
    }

    // ---------------------------------------------------------------- listings & reports (staff)

    @GetMapping("/listings")
    public PageResponse<ListingSummaryDto> listings(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) ListingStatus status,
                                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.listings(status, page, size);
    }

    @PostMapping("/listings/{id}/moderate")
    public MessageResponse moderate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                    @Valid @RequestBody ModerateListingRequest request) {
        admin.moderateListing(user.getUserId(), id, request.status(), request.reason());
        return MessageResponse.of("Listing updated.");
    }

    @GetMapping("/reports")
    public PageResponse<ReportDto> reports(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) Report.Status status,
                                           @RequestParam(required = false) Report.Type type,
                                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reportService.search(status, type, page, size);
    }

    @GetMapping("/reports/{id}")
    public ReportDto report(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return reportService.get(id);
    }

    @PutMapping("/reports/{id}")
    public ReportDto updateReport(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody UpdateReportRequest request) {
        return reportService.update(user.getUserId(), id, request);
    }

    // ---------------------------------------------------------------- seller verification (administrators only: identity documents)

    @GetMapping("/verifications")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AdminVerificationDto> verifications(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @RequestParam(required = false) SellerVerification.Status status,
                                                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return admin.verifications(status, page, size);
    }

    @PostMapping("/verifications/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse review(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody ReviewVerificationRequest request) {
        admin.reviewVerification(user.getUserId(), id, request.approved(), request.note());
        return MessageResponse.of(request.approved() ? "Seller verified." : "Verification rejected.");
    }

    @GetMapping("/verifications/{id}/document")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> document(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        FileStorageService.StoredDocument doc = admin.openDocument(user.getUserId(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("document").build().toString())
                .body(doc.data());
    }

    // ---------------------------------------------------------------- catalogue (administrators only)

    @GetMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    public List<CategoryDto> categories(@AuthenticationPrincipal AuthenticatedUser user) {
        return categories.adminTree();
    }

    @PostMapping("/categories")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDto createCategory(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CategoryRequest request) {
        return categories.create(user.getUserId(), request);
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public CategoryDto updateCategory(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return categories.update(user.getUserId(), id, request);
    }

    @PutMapping("/categories/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse setCategoryActive(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id, @RequestParam boolean active) {
        categories.setActive(user.getUserId(), id, active);
        return MessageResponse.of(active ? "Category enabled." : "Category disabled.");
    }

    @PutMapping("/categories/order")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse reorderCategories(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody List<Long> orderedIds) {
        categories.reorder(user.getUserId(), orderedIds);
        return MessageResponse.of("Order saved.");
    }

    @GetMapping("/subscription-plans")
    @PreAuthorize("hasRole('ADMIN')")
    public List<PlanDto> plans(@AuthenticationPrincipal AuthenticatedUser user) {
        return subscriptions.adminPlans();
    }

    @PostMapping("/subscription-plans")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanDto createPlan(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody PlanRequest request) {
        return subscriptions.savePlan(user.getUserId(), null, request);
    }

    @PutMapping("/subscription-plans/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public PlanDto updatePlan(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id, @Valid @RequestBody PlanRequest request) {
        return subscriptions.savePlan(user.getUserId(), id, request);
    }

    @GetMapping("/promotion-packages")
    @PreAuthorize("hasRole('ADMIN')")
    public List<PackageDto> packages(@AuthenticationPrincipal AuthenticatedUser user) {
        return promotions.adminPackages();
    }

    @PostMapping("/promotion-packages")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public PackageDto createPackage(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody PackageRequest request) {
        return promotions.savePackage(user.getUserId(), null, request);
    }

    @PutMapping("/promotion-packages/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public PackageDto updatePackage(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long id, @Valid @RequestBody PackageRequest request) {
        return promotions.savePackage(user.getUserId(), id, request);
    }

    // ---------------------------------------------------------------- settings, reviews, ads, audit (administrators only)

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, String> settings(@AuthenticationPrincipal AuthenticatedUser user) {
        return settings.all();
    }

    @PutMapping("/settings/{key}")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse setSetting(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String key, @RequestBody Map<String, String> body) {
        settings.set(user.getUserId(), key, body.get("value"));
        return MessageResponse.of("Setting saved.");
    }

    @PutMapping("/reviews/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse reviewStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                        @RequestParam Review.Status status, @RequestParam(required = false) String reason) {
        reviews.moderate(user.getUserId(), id, status, reason);
        return MessageResponse.of("Review " + status.name().toLowerCase() + ".");
    }

    @GetMapping("/ads")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AdminAdDto> adList(@AuthenticationPrincipal AuthenticatedUser user,
                                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ads.adminList(page, size);
    }

    @PostMapping("/ads")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminAdDto createAd(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody AdRequest request) {
        return ads.save(user.getUserId(), null, request);
    }

    @PutMapping("/ads/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminAdDto updateAd(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody AdRequest request) {
        return ads.save(user.getUserId(), id, request);
    }

    @PutMapping("/ads/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageResponse adStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @RequestParam Advertisement.Status status) {
        ads.setStatus(user.getUserId(), id, status);
        return MessageResponse.of("Campaign " + status.name().toLowerCase() + ".");
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AuditDto> audit(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) UUID actor,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return admin.auditLogs(actor, page, size);
    }
}
