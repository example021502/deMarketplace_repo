package com.demarket.moderation;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.moderation.ReportService.CreateReportRequest;
import com.demarket.moderation.ReportService.ReportDto;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** User-facing reporting: suspicious listings, users, conversations and complaints. */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportDto create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateReportRequest request) {
        return service.create(user.getUserId(), request);
    }

    @GetMapping("/mine")
    public PageResponse<ReportDto> mine(@AuthenticationPrincipal AuthenticatedUser user,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return service.mine(user.getUserId(), page, size);
    }
}
