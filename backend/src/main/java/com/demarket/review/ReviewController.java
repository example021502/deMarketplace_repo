package com.demarket.review;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.review.ReviewService.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Reviews")
public class ReviewController {

    private final ReviewService service;

    public ReviewController(ReviewService service) {
        this.service = service;
    }

    @PostMapping("/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewDto create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateReviewRequest request) {
        return service.create(user.getUserId(), request);
    }

    /** Whether the caller may review a user (for an optional listing) - lets the app show or hide the "Rate" button. */
    @GetMapping("/reviews/eligibility")
    public EligibilityDto eligibility(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID revieweeId,
                                      @RequestParam(required = false) UUID listingId) {
        return service.eligibility(user.getUserId(), revieweeId, listingId);
    }

    /** Public: a seller's reviews. */
    @GetMapping("/users/{id}/reviews")
    public PageResponse<ReviewDto> forUser(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return service.forUser(id, page, size);
    }
}
