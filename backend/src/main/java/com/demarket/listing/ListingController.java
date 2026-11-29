package com.demarket.listing;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import com.demarket.common.web.PageResponse;
import com.demarket.listing.ListingDtos.*;
import com.demarket.search.SearchRequest;
import com.demarket.search.SearchService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Listings")
public class ListingController {

    private final ListingService service;
    private final SearchService search;

    public ListingController(ListingService service, SearchService search) {
        this.service = service;
        this.search = search;
    }

    @PostMapping("/listings")
    @ResponseStatus(HttpStatus.CREATED)
    public ListingDetailDto create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ListingRequest request) {
        return service.create(user.getUserId(), request);
    }

    /** Public browse feed (same filters as /search). */
    @GetMapping("/listings")
    public PageResponse<ListingSummaryDto> browse(@AuthenticationPrincipal AuthenticatedUser user, SearchRequest request) {
        return search.search(request, user == null ? null : user.getUserId());
    }

    @GetMapping("/listings/{id}")
    public ListingDetailDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(id, user);
    }

    @PutMapping("/listings/{id}")
    public ListingDetailDto update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                   @Valid @RequestBody ListingRequest request) {
        return service.update(id, user.getUserId(), request);
    }

    @DeleteMapping("/listings/{id}")
    public MessageResponse delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        service.delete(id, user);
        return MessageResponse.of("Listing deleted.");
    }

    /** Publish, deactivate, renew, relist or mark as sold. */
    @PatchMapping("/listings/{id}/status")
    public ListingDetailDto changeStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                         @Valid @RequestBody StatusRequest request) {
        return service.changeStatus(id, user.getUserId(), request);
    }

    @GetMapping("/users/me/listings")
    public PageResponse<ListingSummaryDto> mine(@AuthenticationPrincipal AuthenticatedUser user,
                                                @RequestParam(required = false) Listing.ListingStatus status,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.mine(user.getUserId(), status, page, size);
    }
}
