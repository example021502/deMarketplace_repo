package com.demarket.analytics;

import com.demarket.analytics.AnalyticsService.SellerAnalytics;
import com.demarket.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics")
@Tag(name = "Analytics")
public class AnalyticsController {

    private final AnalyticsService service;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    /** The caller's own performance. The level of detail depends on their subscription plan. */
    @GetMapping("/seller")
    public SellerAnalytics seller(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(defaultValue = "30") int days) {
        return service.seller(user.getUserId(), days);
    }
}
