package com.demarket.admin;

import com.demarket.auth.RefreshTokenService;
import com.demarket.business.Business;
import com.demarket.business.BusinessRepositories.BusinessRepository;
import com.demarket.business.BusinessRepositories.SellerVerificationRepository;
import com.demarket.business.SellerVerification;
import com.demarket.common.audit.AuditLog;
import com.demarket.common.audit.AuditLogRepository;
import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.storage.FileStorageService;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.Listing.ListingStatus;
import com.demarket.listing.ListingMapper;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.listing.ListingService;
import com.demarket.moderation.ModerationAction;
import com.demarket.moderation.ModerationRepositories.ModerationActionRepository;
import com.demarket.moderation.ModerationRepositories.ReportRepository;
import com.demarket.moderation.Report;
import com.demarket.notification.NotificationService;
import com.demarket.order.Order;
import com.demarket.order.OrderRepository;
import com.demarket.payment.Payment;
import com.demarket.payment.PaymentRepositories.PaymentRepository;
import com.demarket.promotion.Promotion;
import com.demarket.promotion.PromotionRepositories.PromotionRepository;
import com.demarket.subscription.Subscription;
import com.demarket.subscription.SubscriptionRepositories.SubscriptionRepository;
import com.demarket.user.Role;
import com.demarket.user.User;
import com.demarket.user.UserProfile;
import com.demarket.user.UserRepositories.RoleRepository;
import com.demarket.user.UserRepositories.UserProfileRepository;
import com.demarket.user.UserRepositories.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Back-office operations. Every mutation is written to the audit log (and to {@code moderation_actions} where it affects
 * content). Authorisation is enforced twice: the URL space {@code /admin/**} requires staff, and each endpoint declares the
 * role it needs; this service additionally protects administrators from being locked out or suspended by moderators.
 */
@Service
@Transactional
public class AdminService {

    public record DashboardDto(long totalUsers, long activeUsers, long suspendedUsers, long newUsers7d, long activeUsers7d,
                               Map<String, Long> listingsByStatus, long newListings7d, long openReports, long reportsUnderReview,
                               long pendingVerifications, long pendingOrders, long activePromotions, long activeSubscriptions,
                               long pendingPayments) {}

    public record RevenueLine(String currency, String purpose, long payments, BigDecimal gross, BigDecimal commission, BigDecimal refunded) {}

    public record AdminUserDto(UUID id, String email, String phoneNumber, String displayName, String accountType, String accountStatus,
                               Set<String> roles, boolean emailVerified, boolean phoneVerified, Instant createdAt, Instant lastLoginAt) {}

    public record SuspendRequest(@NotNull @Size(min = 3, max = 300, message = "Give a reason of 3-300 characters") String reason) {}

    public record RolesRequest(@NotEmpty(message = "Choose at least one role") Set<String> roles) {}

    public record ModerateListingRequest(@NotNull ListingStatus status, @Size(max = 500) String reason) {}

    public record AdminVerificationDto(UUID id, UUID userId, String userName, UUID businessId, String businessName, String type, String status,
                                       String reviewNote, UUID reviewedBy, Instant reviewedAt, Instant createdAt) {}

    public record ReviewVerificationRequest(boolean approved, @Size(max = 500) String note) {}

    public record AuditDto(Long id, UUID actorId, String action, String entityType, String entityId, String metadata, String ipAddress, Instant occurredAt) {}

    private static final Set<ListingStatus> MODERATOR_TARGETS = EnumSet.of(ListingStatus.ACTIVE, ListingStatus.REJECTED, ListingStatus.SUSPENDED, ListingStatus.DELETED);
    private static final Set<String> ASSIGNABLE_ROLES = Set.of("USER", "MODERATOR", "ADMIN");

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RoleRepository roles;
    private final ListingRepository listings;
    private final ListingService listingService;
    private final ListingMapper listingMapper;
    private final ReportRepository reports;
    private final ModerationActionRepository moderationActions;
    private final BusinessRepository businesses;
    private final SellerVerificationRepository verifications;
    private final OrderRepository orders;
    private final PaymentRepository payments;
    private final SubscriptionRepository subscriptions;
    private final PromotionRepository promotions;
    private final AuditLogRepository auditLogs;
    private final AuditService audit;
    private final RefreshTokenService refreshTokens;
    private final NotificationService notifications;
    private final FileStorageService storage;
    private final JdbcTemplate jdbc;

    public AdminService(UserRepository users, UserProfileRepository profiles, RoleRepository roles, ListingRepository listings,
                        ListingService listingService, ListingMapper listingMapper, ReportRepository reports,
                        ModerationActionRepository moderationActions, BusinessRepository businesses,
                        SellerVerificationRepository verifications, OrderRepository orders, PaymentRepository payments,
                        SubscriptionRepository subscriptions, PromotionRepository promotions, AuditLogRepository auditLogs,
                        AuditService audit, RefreshTokenService refreshTokens, NotificationService notifications,
                        FileStorageService storage, JdbcTemplate jdbc) {
        this.users = users;
        this.profiles = profiles;
        this.roles = roles;
        this.listings = listings;
        this.listingService = listingService;
        this.listingMapper = listingMapper;
        this.reports = reports;
        this.moderationActions = moderationActions;
        this.businesses = businesses;
        this.verifications = verifications;
        this.orders = orders;
        this.payments = payments;
        this.subscriptions = subscriptions;
        this.promotions = promotions;
        this.auditLogs = auditLogs;
        this.audit = audit;
        this.refreshTokens = refreshTokens;
        this.notifications = notifications;
        this.storage = storage;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ dashboard & revenue

    @Transactional(readOnly = true)
    public DashboardDto dashboard() {
        Instant week = Instant.now().minus(7, ChronoUnit.DAYS);
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (ListingStatus s : ListingStatus.values()) byStatus.put(s.name(), listings.countByListingStatus(s));
        return new DashboardDto(users.count(), users.countByAccountStatus(User.AccountStatus.ACTIVE),
                users.countByAccountStatus(User.AccountStatus.SUSPENDED), users.countCreatedSince(week), users.countActiveSince(week),
                byStatus, listings.countCreatedSince(week), reports.countByReportStatus(Report.Status.OPEN),
                reports.countByReportStatus(Report.Status.UNDER_REVIEW), businesses.countByVerificationStatus(Business.VerificationStatus.PENDING),
                orders.countByOrderStatus(Order.Status.PENDING), promotions.countByPromotionStatus(Promotion.Status.ACTIVE),
                subscriptions.countBySubscriptionStatus(Subscription.Status.ACTIVE), payments.countByPaymentStatus(Payment.Status.PENDING));
    }

    /** Totals per currency and purpose. Currencies are never added together. */
    @Transactional(readOnly = true)
    public List<RevenueLine> revenue(Instant from, Instant to) {
        Instant end = to == null ? Instant.now() : to;
        Instant start = from == null ? end.minus(30, ChronoUnit.DAYS) : from;
        return jdbc.query("select c.currency_code, p.purpose, count(*) n, sum(p.amount) gross, sum(p.commission_amount) commission, " +
                        "sum(p.refunded_amount) refunded from payments p join currencies c on c.id = p.currency_id " +
                        "where p.payment_status in ('SUCCESSFUL', 'REFUNDED', 'PARTIALLY_REFUNDED') and p.paid_at >= ? and p.paid_at < ? " +
                        "group by c.currency_code, p.purpose order by c.currency_code, p.purpose",
                (rs, i) -> new RevenueLine(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)),
                java.sql.Timestamp.from(start), java.sql.Timestamp.from(end));
    }

    // ------------------------------------------------------------------ users

    @Transactional(readOnly = true)
    public PageResponse<AdminUserDto> searchUsers(String q, User.AccountStatus status, int page, int size) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) p.add(cb.equal(root.get("accountStatus"), status));
            if (q != null && !q.isBlank()) {
                String like = "%" + escapeLike(q.trim().toLowerCase()) + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("email")), like, '\\'), cb.like(root.get("phoneNumber"), like, '\\')));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        Page<User> result = users.findAll(spec, Paging.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        Map<UUID, UserProfile> prof = profiles.findByUserIdIn(result.getContent().stream().map(User::getId).toList()).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        return PageResponse.of(result, u -> toDto(u, prof.get(u.getId())));
    }

    @Transactional(readOnly = true)
    public AdminUserDto getUser(UUID id) {
        User u = requireUser(id);
        return toDto(u, profiles.findByUserId(id).orElse(null));
    }

    public AdminUserDto suspend(UUID actorId, boolean actorIsAdmin, UUID id, String reason) {
        User u = requireUser(id);
        if (u.getId().equals(actorId)) throw ApiException.badRequest("SELF_ACTION", "You cannot suspend your own account.");
        if (!actorIsAdmin && (u.roleNames().contains("ADMIN") || u.roleNames().contains("MODERATOR"))) {
            throw ApiException.forbidden("NOT_ALLOWED", "Only an administrator can suspend staff accounts.");
        }
        if (u.getAccountStatus() == User.AccountStatus.DEACTIVATED) throw ApiException.conflict("ACCOUNT_DEACTIVATED", "This account was deactivated by its owner.");
        u.setAccountStatus(User.AccountStatus.SUSPENDED);
        refreshTokens.revokeAll(id);                                   // no new access tokens; existing ones expire within minutes
        int hidden = listings.suspendAllBySeller(id, Instant.now());
        recordAction(actorId, "USER", id.toString(), "SUSPEND", reason);
        audit.log(actorId, "USER_SUSPENDED", "User", id, Map.of("reason", reason, "listingsSuspended", hidden));
        notifications.notify(id, NotificationService.Type.ACCOUNT, "Account suspended", "Your account was suspended: " + reason, "USER", id);
        return toDto(u, profiles.findByUserId(id).orElse(null));
    }

    public AdminUserDto restore(UUID actorId, UUID id, String reason) {
        User u = requireUser(id);
        if (u.getAccountStatus() != User.AccountStatus.SUSPENDED) throw ApiException.conflict("NOT_SUSPENDED", "This account is not suspended.");
        u.setAccountStatus(User.AccountStatus.ACTIVE);
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        recordAction(actorId, "USER", id.toString(), "RESTORE", reason);
        audit.log(actorId, "USER_RESTORED", "User", id);
        notifications.notify(id, NotificationService.Type.ACCOUNT, "Account restored",
                "Your account is active again. Your suspended listings can be reviewed by our moderators.", "USER", id);
        return toDto(u, profiles.findByUserId(id).orElse(null));
    }

    public AdminUserDto setRoles(UUID actorId, UUID id, Set<String> requested) {
        Set<String> names = requested.stream().map(r -> r.trim().toUpperCase()).collect(Collectors.toSet());
        if (!ASSIGNABLE_ROLES.containsAll(names)) throw ApiException.badRequest("INVALID_ROLE", "Roles must be among " + ASSIGNABLE_ROLES);
        names.add("USER");
        User u = requireUser(id);
        if (id.equals(actorId) && !names.contains("ADMIN")) {
            throw ApiException.badRequest("SELF_ACTION", "You cannot remove your own administrator role.");
        }
        Set<Role> resolved = new HashSet<>();
        for (String n : names) resolved.add(roles.findByName(n).orElseThrow(() -> ApiException.badRequest("INVALID_ROLE", "Unknown role " + n)));
        Set<String> before = u.roleNames();
        u.getRoles().clear();
        u.getRoles().addAll(resolved);
        refreshTokens.revokeAll(id);                                   // roles are embedded in access tokens - force a fresh sign-in
        audit.log(actorId, "USER_ROLES_CHANGED", "User", id, Map.of("before", before.toString(), "after", names.toString()));
        return toDto(u, profiles.findByUserId(id).orElse(null));
    }

    // ------------------------------------------------------------------ listings

    @Transactional(readOnly = true)
    public PageResponse<ListingSummaryDto> listings(ListingStatus status, int page, int size) {
        ListingStatus effective = status == null ? ListingStatus.PENDING_MODERATION : status;
        // oldest first so the moderation queue is worked in order
        Page<Listing> result = listings.findAll((root, q, cb) -> cb.equal(root.get("listingStatus"), effective),
                Paging.of(page, size, Sort.by(Sort.Direction.ASC, "createdAt")));
        return new PageResponse<>(listingMapper.toSummaries(result.getContent(), null, null), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    public void moderateListing(UUID actorId, UUID listingId, ListingStatus status, String reason) {
        if (!MODERATOR_TARGETS.contains(status)) throw ApiException.badRequest("INVALID_STATUS", "Moderators can approve, reject, suspend or remove.");
        if ((status == ListingStatus.REJECTED || status == ListingStatus.SUSPENDED || status == ListingStatus.DELETED)
                && (reason == null || reason.isBlank())) {
            throw ApiException.badRequest("REASON_REQUIRED", "Give the seller a reason.");
        }
        listingService.applyModeration(listingId, status, reason);
        recordAction(actorId, "LISTING", listingId.toString(), status.name(), reason);
        audit.log(actorId, "LISTING_MODERATED_" + status, "Listing", listingId);
    }

    // ------------------------------------------------------------------ seller verification

    @Transactional(readOnly = true)
    public PageResponse<AdminVerificationDto> verifications(SellerVerification.Status status, int page, int size) {
        Page<SellerVerification> result = status == null
                ? verifications.findAllByOrderByCreatedAtDesc(Paging.of(page, size))
                : verifications.findByVerificationStatusOrderByCreatedAtAsc(status, Paging.of(page, size));
        Map<UUID, Business> biz = businesses.findAllById(result.getContent().stream().map(SellerVerification::getBusinessId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Business::getId, Function.identity()));
        Map<UUID, UserProfile> prof = profiles.findByUserIdIn(result.getContent().stream().map(SellerVerification::getUserId).toList()).stream()
                .collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        return PageResponse.of(result, v -> new AdminVerificationDto(v.getId(), v.getUserId(),
                prof.containsKey(v.getUserId()) ? prof.get(v.getUserId()).getDisplayName() : null, v.getBusinessId(),
                biz.containsKey(v.getBusinessId()) ? biz.get(v.getBusinessId()).getBusinessName() : null, v.getVerificationType(),
                v.getVerificationStatus().name(), v.getReviewNote(), v.getReviewedBy(), v.getReviewedAt(), v.getCreatedAt()));
    }

    public void reviewVerification(UUID actorId, UUID id, boolean approved, String note) {
        SellerVerification v = verifications.findById(id).orElseThrow(() -> ApiException.notFound("Verification not found."));
        if (v.getVerificationStatus() != SellerVerification.Status.PENDING) throw ApiException.conflict("ALREADY_REVIEWED", "This submission was already reviewed.");
        if (!approved && (note == null || note.isBlank())) throw ApiException.badRequest("REASON_REQUIRED", "Tell the seller why it was rejected.");
        v.setVerificationStatus(approved ? SellerVerification.Status.APPROVED : SellerVerification.Status.REJECTED);
        v.setReviewNote(note);
        v.setReviewedBy(actorId);
        v.setReviewedAt(Instant.now());
        Business b = businesses.findById(v.getBusinessId()).orElseThrow();
        b.setVerificationStatus(approved ? Business.VerificationStatus.VERIFIED : Business.VerificationStatus.REJECTED);
        audit.log(actorId, approved ? "VERIFICATION_APPROVED" : "VERIFICATION_REJECTED", "SellerVerification", id);
        notifications.notify(v.getUserId(), NotificationService.Type.VERIFICATION, approved ? "You are verified" : "Verification not approved",
                approved ? "Your business now shows the verified badge." : "We could not verify your documents: " + note, "BUSINESS", v.getBusinessId());
    }

    /** Opens a private identity document. Every access is recorded. */
    public FileStorageService.StoredDocument openDocument(UUID actorId, UUID verificationId) {
        SellerVerification v = verifications.findById(verificationId).orElseThrow(() -> ApiException.notFound("Verification not found."));
        audit.log(actorId, "VERIFICATION_DOCUMENT_VIEWED", "SellerVerification", verificationId);
        return storage.loadPrivateDocument(v.getDocumentReference());
    }

    // ------------------------------------------------------------------ audit & moderation history

    @Transactional(readOnly = true)
    public PageResponse<AuditDto> auditLogs(UUID actor, int page, int size) {
        Page<AuditLog> result = actor == null ? auditLogs.findAllByOrderByOccurredAtDesc(Paging.of(page, size))
                : auditLogs.findByActorIdOrderByOccurredAtDesc(actor, Paging.of(page, size));
        return PageResponse.of(result, a -> new AuditDto(a.getId(), a.getActorId(), a.getAction(), a.getEntityType(), a.getEntityId(),
                a.getMetadata(), a.getIpAddress(), a.getOccurredAt()));
    }

    // ------------------------------------------------------------------ helpers

    private void recordAction(UUID moderator, String targetType, String targetId, String action, String reason) {
        ModerationAction m = new ModerationAction();
        m.setModeratorId(moderator);
        m.setTargetType(targetType);
        m.setTargetId(targetId);
        m.setActionType(action);
        m.setReason(reason);
        moderationActions.save(m);
    }

    private User requireUser(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User not found."));
    }

    private static AdminUserDto toDto(User u, UserProfile p) {
        return new AdminUserDto(u.getId(), u.getEmail(), u.getPhoneNumber(), p == null ? null : p.getDisplayName(), u.getAccountType().name(),
                u.getAccountStatus().name(), u.roleNames(), u.isEmailVerified(), u.isPhoneVerified(), u.getCreatedAt(), u.getLastLoginAt());
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
