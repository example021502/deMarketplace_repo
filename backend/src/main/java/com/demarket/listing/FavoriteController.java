package com.demarket.listing;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import com.demarket.common.web.PageResponse;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/favorites")
@Tag(name = "Favorites")
public class FavoriteController {

    private final FavoriteService service;

    public FavoriteController(FavoriteService service) {
        this.service = service;
    }

    @PostMapping("/{listingId}")
    public MessageResponse add(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID listingId) {
        service.add(user.getUserId(), listingId);
        return MessageResponse.of("Saved to favorites.");
    }

    @DeleteMapping("/{listingId}")
    public MessageResponse remove(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID listingId) {
        service.remove(user.getUserId(), listingId);
        return MessageResponse.of("Removed from favorites.");
    }

    @GetMapping
    public PageResponse<ListingSummaryDto> list(@AuthenticationPrincipal AuthenticatedUser user,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        return service.list(user.getUserId(), page, size);
    }
}
