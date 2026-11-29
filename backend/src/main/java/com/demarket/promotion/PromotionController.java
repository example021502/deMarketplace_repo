package com.demarket.promotion;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.promotion.PromotionService.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/promotions")
@Tag(name = "Promotions")
public class PromotionController {

    private final PromotionService service;

    public PromotionController(PromotionService service) {
        this.service = service;
    }

    @GetMapping("/packages")
    public List<PackageDto> packages(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) Long countryId) {
        return service.packages(countryId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PromotionDto promote(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody PromoteRequest request) {
        return service.promote(user.getUserId(), request);
    }

    @GetMapping("/me")
    public List<PromotionDto> mine(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.mine(user.getUserId());
    }

    @GetMapping("/{id}/analytics")
    public PromotionAnalytics analytics(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.analytics(user.getUserId(), id);
    }
}
