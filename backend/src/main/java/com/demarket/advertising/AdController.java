package com.demarket.advertising;

import com.demarket.advertising.AdService.AdDto;
import com.demarket.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Public ad serving. {@code user} is null for guests - ads are shown to everyone and never personalised. */
@RestController
@RequestMapping("/api/v1/ads")
@Tag(name = "Advertising")
public class AdController {

    private final AdService service;

    public AdController(AdService service) {
        this.service = service;
    }

    @GetMapping
    public List<AdDto> ads(@AuthenticationPrincipal AuthenticatedUser user,
                           @RequestParam Advertisement.Placement placement,
                           @RequestParam(required = false) Long countryId,
                           @RequestParam(defaultValue = "1") int limit) {
        return service.serve(placement, countryId, limit);
    }

    @PostMapping("/{id}/click")
    public ResponseEntity<Void> click(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        service.click(id);
        return ResponseEntity.noContent().build();
    }
}
