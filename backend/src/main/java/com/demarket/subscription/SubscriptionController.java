package com.demarket.subscription;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.subscription.SubscriptionService.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Subscriptions")
public class SubscriptionController {

    private final SubscriptionService service;

    public SubscriptionController(SubscriptionService service) {
        this.service = service;
    }

    /** Plans with prices for a country (public). */
    @GetMapping("/plans")
    public List<PlanDto> plans(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) Long countryId) {
        return service.plans(countryId);
    }

    @GetMapping("/me")
    public List<SubscriptionDto> mine(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.mine(user.getUserId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionDto subscribe(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody SubscribeRequest request) {
        return service.subscribe(user.getUserId(), request.planId());
    }

    @PostMapping("/{id}/cancel")
    public SubscriptionDto cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.cancel(user.getUserId(), id);
    }
}
