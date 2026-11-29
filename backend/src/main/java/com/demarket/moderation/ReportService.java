package com.demarket.moderation;

import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.listing.ListingService;
import com.demarket.messaging.MessagingRepositories.ConversationRepository;
import com.demarket.moderation.ModerationRepositories.ReportRepository;
import com.demarket.notification.NotificationService;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class ReportService {

    private static final Set<Report.Status> OPEN = Set.of(Report.Status.OPEN, Report.Status.UNDER_REVIEW);

    public record CreateReportRequest(
            @NotNull(message = "Report type is required") Report.Type type,
            UUID listingId,
            UUID reportedUserId,
            UUID conversationId,
            @NotBlank(message = "Choose a reason") @Size(max = 30) String reason,
            @Size(max = 1000) String description) {}

    public record ReportDto(UUID id, String type, UUID reporterId, UUID reportedUserId, UUID listingId, UUID conversationId,
                            String reason, String description, String status, String resolutionNote, UUID assignedTo,
                            Instant createdAt, Instant resolvedAt) {}

    public record UpdateReportRequest(@NotNull Report.Status status, @Size(max = 1000) String resolutionNote, UUID assignedTo) {}

    private final ReportRepository reports;
    private final ListingRepository listings;
    private final ListingService listingService;
    private final ConversationRepository conversations;
    private final NotificationService notifications;
    private final AuditService audit;
    private final AppProperties props;

    public ReportService(ReportRepository reports, ListingRepository listings, ListingService listingService,
                         ConversationRepository conversations, NotificationService notifications, AuditService audit, AppProperties props) {
        this.reports = reports;
        this.listings = listings;
        this.listingService = listingService;
        this.conversations = conversations;
        this.notifications = notifications;
        this.audit = audit;
        this.props = props;
    }

    public ReportDto create(UUID reporterId, CreateReportRequest req) {
        Report r = new Report();
        r.setReporterId(reporterId);
        r.setReportType(req.type());
        r.setReason(req.reason().trim().toUpperCase());
        r.setDescription(req.description());

        switch (req.type()) {
            case LISTING -> {
                Listing l = listings.findById(require(req.listingId(), "listingId")).orElseThrow(() -> ApiException.notFound("Listing not found."));
                if (l.getSellerId().equals(reporterId)) throw ApiException.badRequest("You cannot report your own listing.");
                if (reports.existsByReporterIdAndListingIdAndReportTypeAndReportStatusIn(reporterId, l.getId(), Report.Type.LISTING, OPEN)) {
                    throw ApiException.conflict("ALREADY_REPORTED", "You have already reported this listing.");
                }
                r.setListingId(l.getId());
                r.setReportedUserId(l.getSellerId());
            }
            case USER, SELLER_COMPLAINT -> {
                UUID target = require(req.reportedUserId(), "reportedUserId");
                if (target.equals(reporterId)) throw ApiException.badRequest("You cannot report yourself.");
                if (reports.existsByReporterIdAndReportedUserIdAndReportTypeAndReportStatusIn(reporterId, target, req.type(), OPEN)) {
                    throw ApiException.conflict("ALREADY_REPORTED", "You have already reported this user.");
                }
                r.setReportedUserId(target);
                r.setListingId(req.listingId());
            }
            case CONVERSATION -> {
                var c = conversations.findById(require(req.conversationId(), "conversationId"))
                        .filter(x -> x.hasParticipant(reporterId)).orElseThrow(() -> ApiException.notFound("Conversation not found."));
                if (reports.existsByReporterIdAndConversationIdAndReportStatusIn(reporterId, c.getId(), OPEN)) {
                    throw ApiException.conflict("ALREADY_REPORTED", "You have already reported this conversation.");
                }
                r.setConversationId(c.getId());
                r.setReportedUserId(c.otherParticipant(reporterId));
                r.setListingId(c.getListingId());
            }
            default -> {
                // DELIVERY / PAYMENT complaints and review reports carry free text and optional references
                r.setReportedUserId(req.reportedUserId());
                r.setListingId(req.listingId());
                r.setConversationId(req.conversationId());
            }
        }
        reports.save(r);

        // Many independent reports automatically pull the listing back for moderator review.
        if (r.getReportType() == Report.Type.LISTING) {
            long open = reports.countOpenForListing(r.getListingId());
            Listing l = listings.findById(r.getListingId()).orElseThrow();
            if (open >= props.getListings().getReportFlagThreshold() && l.getListingStatus() == Listing.ListingStatus.ACTIVE) {
                listingService.applyModeration(l.getId(), Listing.ListingStatus.PENDING_MODERATION, "Held for review after multiple reports");
            }
        }
        return toDto(r);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReportDto> mine(UUID userId, int page, int size) {
        return PageResponse.of(reports.findByReporterIdOrderByCreatedAtDesc(userId, Paging.of(page, size)), ReportService::toDto);
    }

    // ------------------------------------------------------------------ staff

    @Transactional(readOnly = true)
    public PageResponse<ReportDto> search(Report.Status status, Report.Type type, int page, int size) {
        Specification<Report> spec = (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) p.add(cb.equal(root.get("reportStatus"), status));
            if (type != null) p.add(cb.equal(root.get("reportType"), type));
            return cb.and(p.toArray(new Predicate[0]));
        };
        return PageResponse.of(reports.findAll(spec, Paging.of(page, size, org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt"))), ReportService::toDto);
    }

    @Transactional(readOnly = true)
    public ReportDto get(UUID id) {
        return toDto(reports.findById(id).orElseThrow(() -> ApiException.notFound("Report not found.")));
    }

    public ReportDto update(UUID actor, UUID id, UpdateReportRequest req) {
        Report r = reports.findById(id).orElseThrow(() -> ApiException.notFound("Report not found."));
        r.setReportStatus(req.status());
        if (req.resolutionNote() != null) r.setResolutionNote(req.resolutionNote());
        if (req.assignedTo() != null) r.setAssignedTo(req.assignedTo());
        else if (r.getAssignedTo() == null) r.setAssignedTo(actor);
        if (req.status() == Report.Status.RESOLVED || req.status() == Report.Status.DISMISSED) {
            r.setResolvedAt(Instant.now());
            notifications.notify(r.getReporterId(), NotificationService.Type.REPORT, "Your report was reviewed",
                    req.status() == Report.Status.RESOLVED ? "Thank you - we took action on your report." : "We reviewed your report and found no violation.",
                    "REPORT", r.getId());
        }
        audit.log(actor, "REPORT_" + req.status(), "Report", id, Map.of("note", req.resolutionNote() == null ? "" : req.resolutionNote()));
        return toDto(r);
    }

    static ReportDto toDto(Report r) {
        return new ReportDto(r.getId(), r.getReportType().name(), r.getReporterId(), r.getReportedUserId(), r.getListingId(),
                r.getConversationId(), r.getReason(), r.getDescription(), r.getReportStatus().name(), r.getResolutionNote(),
                r.getAssignedTo(), r.getCreatedAt(), r.getResolvedAt());
    }

    private static UUID require(UUID v, String field) {
        if (v == null) throw ApiException.badRequest("MISSING_" + field.toUpperCase(), field + " is required for this report type.");
        return v;
    }
}
