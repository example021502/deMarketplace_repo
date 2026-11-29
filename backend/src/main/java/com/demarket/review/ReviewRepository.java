package com.demarket.review;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID> {

    Page<Review> findByRevieweeIdAndStatusOrderByCreatedAtDesc(UUID revieweeId, Review.Status status, Pageable pageable);

    boolean existsByReviewerIdAndRevieweeIdAndListingId(UUID reviewerId, UUID revieweeId, UUID listingId);

    boolean existsByReviewerIdAndRevieweeIdAndListingIdIsNull(UUID reviewerId, UUID revieweeId);

    @Query("select avg(r.overallRating), count(r) from Review r where r.revieweeId = :uid and r.status = com.demarket.review.Review.Status.VISIBLE")
    List<Object[]> aggregate(@Param("uid") UUID userId);
}
