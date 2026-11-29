package com.demarket.search;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Public discovery endpoints (guests allowed; a signed-in caller additionally gets favourite flags). */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Search")
public class SearchController {

    private final SearchService service;

    public SearchController(SearchService service) {
        this.service = service;
    }

    @GetMapping("/search")
    public PageResponse<ListingSummaryDto> search(@AuthenticationPrincipal AuthenticatedUser user, SearchRequest request) {
        return service.search(request, id(user));
    }

    @GetMapping("/search/nearby")
    public PageResponse<ListingSummaryDto> nearby(@AuthenticationPrincipal AuthenticatedUser user, SearchRequest request) {
        return service.nearby(request, id(user));
    }

    @GetMapping("/search/suggestions")
    public List<String> suggestions(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam String q) {
        return service.suggestions(q);
    }

    @GetMapping("/categories/{categoryId}/listings")
    public PageResponse<ListingSummaryDto> categoryListings(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @PathVariable Long categoryId, SearchRequest request) {
        return service.search(request.withCategory(categoryId), id(user));
    }

    private static UUID id(AuthenticatedUser user) {
        return user == null ? null : user.getUserId();
    }
}
