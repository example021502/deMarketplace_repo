package com.demarket.review;

import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.messaging.Conversation;
import com.demarket.messaging.MessagingRepositories.ConversationRepository;
import com.demarket.messaging.MessagingRepositories.MessageRepository;
import com.demarket.notification.NotificationService;
import com.demarket.user.User;
import com.demarket.user.UserDtos.SellerSummary;
import com.demarket.user.UserProfile;
import com.demarket.user.UserRepositories.UserProfileRepository;
import com.demarket.user.UserService;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class ReviewService {

    public record CreateReviewRequest(
            @NotNull(message = "Select the person you are reviewing") UUID revieweeId,
            UUID listingId,
            @NotNull(message = "Give an overall rating") @Min(1) @Max(5) Integer overallRating,
            @Min(1) @Max(5) Integer communicationRating,
            @Min(1) @Max(5) Integer accuracyRating,
            @Min(1) @Max(5) Integer reliabilityRating,
            @Size(max = 1000) String comment) {}

    public record ReviewDto(UUID id, UUID reviewerId, String reviewerName, String reviewerImageUrl, UUID listingId,
                            int overallRating, Integer communicationRating, Integer accuracyRating, Integer reliabilityRating,
                            String comment, Instant createdAt) {}

    public record EligibilityDto(boolean eligible, boolean alreadyReviewed, String reason) {}

    private final ReviewRepository reviews;
    private final ListingRepository listings;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final UserProfileRepository profiles;
    private final UserService users;
    private final NotificationService notifications;
    private final AuditService audit;

    public ReviewService(ReviewRepository reviews, ListingRepository listings, ConversationRepository conversations,
                         MessageRepository messages, UserProfileRepository profiles, UserService users,
                         NotificationService notifications, AuditService audit) {
        this.reviews = reviews;
        this.listings = listings;
        this.conversations = conversations;
        this.messages = messages;
        this.profiles = profiles;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    public ReviewDto create(UUID reviewerId, CreateReviewRequest req) {
        users.requireActive(reviewerId);
        if (reviewerId.equals(req.revieweeId())) throw ApiException.badRequest("SELF_REVIEW", "You cannot review yourself.");
        User reviewee = users.requireUser(req.revieweeId());
        if (reviewee.getAccountStatus() != User.AccountStatus.ACTIVE) throw ApiException.notFound("User not found.");

        EligibilityDto e = eligibility(reviewerId, req.revieweeId(), req.listingId());
        if (e.alreadyReviewed()) throw ApiException.conflict("ALREADY_REVIEWED", "You have already reviewed this person for this item.");
        if (!e.eligible()) throw ApiException.forbidden("NOT_ELIGIBLE", e.reason());

        Review r = new Review();
        r.setReviewerId(reviewerId);
        r.setRevieweeId(req.revieweeId());
        r.setListingId(req.listingId());
        r.setOverallRating(req.overallRating());
        r.setCommunicationRating(req.communicationRating());
        r.setAccuracyRating(req.accuracyRating());
        r.setReliabilityRating(req.reliabilityRating());
        r.setComment(req.comment() == null ? null : req.comment().trim());
        reviews.save(r);
        recalculate(req.revieweeId());
        notifications.notify(req.revieweeId(), NotificationService.Type.NEW_REVIEW, "New review",
                users.displayName(reviewerId) + " rated you " + req.overallRating() + "/5.", "USER", req.revieweeId());
        return toDtos(List.of(r)).get(0);
    }

    @Transactional(readOnly = true)
    public EligibilityDto eligibility(UUID reviewerId, UUID revieweeId, UUID listingId) {
        boolean already = listingId == null
                ? reviews.existsByReviewerIdAndRevieweeIdAndListingIdIsNull(reviewerId, revieweeId)
                : reviews.existsByReviewerIdAndRevieweeIdAndListingId(reviewerId, revieweeId, listingId);
        if (already) return new EligibilityDto(false, true, "Already reviewed.");

        boolean interaction = false;
        if (listingId != null) {
            Listing l = listings.findById(listingId).orElse(null);
            if (l == null || !(l.getSellerId().equals(revieweeId) || l.getSellerId().equals(reviewerId))) {
                return new EligibilityDto(false, false, "This listing does not involve both of you.");
            }
            // recorded sale to this buyer counts as a verified transaction
            if (l.getListingStatus() == Listing.ListingStatus.SOLD && l.getSoldToUserId() != null
                    && (l.getSoldToUserId().equals(reviewerId) && l.getSellerId().equals(revieweeId)
                    || l.getSoldToUserId().equals(revieweeId) && l.getSellerId().equals(reviewerId))) {
                interaction = true;
            } else {
                interaction = bothSpoke(conversations.findAbout(listingId, reviewerId, revieweeId), reviewerId, revieweeId);
            }
        } else {
            interaction = bothSpoke(conversations.findBetween(reviewerId, revieweeId), reviewerId, revieweeId);
        }
        return interaction ? new EligibilityDto(true, false, null)
                : new EligibilityDto(false, false, "You can review someone after you have exchanged messages or completed a deal with them.");
    }

    @Transactional(readOnly = true)
    public PageResponse<ReviewDto> forUser(UUID userId, int page, int size) {
        Page<Review> result = reviews.findByRevieweeIdAndStatusOrderByCreatedAtDesc(userId, Review.Status.VISIBLE, Paging.of(page, size));
        return new PageResponse<>(toDtos(result.getContent()), result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages(), result.hasNext());
    }

    /** Administrators hide abusive reviews (or restore them). */
    public void moderate(UUID actor, UUID reviewId, Review.Status status, String reason) {
        Review r = reviews.findById(reviewId).orElseThrow(() -> ApiException.notFound("Review not found."));
        r.setStatus(status);
        recalculate(r.getRevieweeId());
        audit.log(actor, "REVIEW_" + status, "Review", reviewId, Map.of("reason", reason == null ? "" : reason));
    }

    private void recalculate(UUID userId) {
        reviews.flush();
        Object[] row = reviews.aggregate(userId).get(0);
        double avg = row[0] == null ? 0 : ((Number) row[0]).doubleValue();
        long count = row[1] == null ? 0 : ((Number) row[1]).longValue();
        UserProfile p = profiles.findByUserId(userId).orElseThrow();
        p.setRatingAverage(BigDecimal.valueOf(avg).setScale(2, RoundingMode.HALF_UP));
        p.setRatingCount((int) count);
    }

    private boolean bothSpoke(List<Conversation> convs, UUID a, UUID b) {
        return convs.stream().anyMatch(c -> messages.countSentBy(c.getId(), a) > 0 && messages.countSentBy(c.getId(), b) > 0);
    }

    private List<ReviewDto> toDtos(List<Review> list) {
        Map<UUID, SellerSummary> reviewers = users.sellerSummaries(list.stream().map(Review::getReviewerId).collect(Collectors.toSet()));
        return list.stream().map(r -> {
            SellerSummary s = reviewers.get(r.getReviewerId());
            return new ReviewDto(r.getId(), r.getReviewerId(), s == null ? "User" : s.displayName(), s == null ? null : s.profileImageUrl(),
                    r.getListingId(), r.getOverallRating(), r.getCommunicationRating(), r.getAccuracyRating(), r.getReliabilityRating(),
                    r.getComment(), r.getCreatedAt());
        }).toList();
    }
}
