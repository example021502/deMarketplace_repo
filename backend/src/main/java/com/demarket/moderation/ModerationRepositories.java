package com.demarket.moderation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.UUID;

public final class ModerationRepositories {
    private ModerationRepositories() {}

    public interface ReportRepository extends JpaRepository<Report, UUID>, JpaSpecificationExecutor<Report> {
        Page<Report> findByReporterIdOrderByCreatedAtDesc(UUID reporterId, Pageable pageable);

        boolean existsByReporterIdAndListingIdAndReportTypeAndReportStatusIn(UUID reporterId, UUID listingId, Report.Type type, Collection<Report.Status> statuses);

        boolean existsByReporterIdAndReportedUserIdAndReportTypeAndReportStatusIn(UUID reporterId, UUID reportedUserId, Report.Type type, Collection<Report.Status> statuses);

        boolean existsByReporterIdAndConversationIdAndReportStatusIn(UUID reporterId, UUID conversationId, Collection<Report.Status> statuses);

        @Query("select count(r) from Report r where r.listingId = :listingId and r.reportType = com.demarket.moderation.Report.Type.LISTING and r.reportStatus in (com.demarket.moderation.Report.Status.OPEN, com.demarket.moderation.Report.Status.UNDER_REVIEW)")
        long countOpenForListing(@Param("listingId") UUID listingId);

        long countByReportStatus(Report.Status status);
    }

    public interface ModerationActionRepository extends JpaRepository<ModerationAction, UUID> {
        Page<ModerationAction> findAllByOrderByCreatedAtDesc(Pageable pageable);
    }
}
