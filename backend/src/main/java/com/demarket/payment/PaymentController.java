package com.demarket.payment;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.payment.PaymentDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    /** Payment methods available for a country (public so the app can show them before sign-in). */
    @GetMapping("/providers")
    public List<ProviderDto> providers(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) Long countryId) {
        return service.availableProviders(countryId);
    }

    /** The price is read from the order / plan / promotion on the server, never from this request. */
    @PostMapping("/initialize")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentDto initialize(@AuthenticationPrincipal AuthenticatedUser user,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                 @Valid @RequestBody InitializePaymentRequest request) {
        return service.initialize(user.getUserId(), request, idempotencyKey);
    }

    @GetMapping("/mine")
    public PageResponse<PaymentDto> mine(@AuthenticationPrincipal AuthenticatedUser user,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.mine(user.getUserId(), page, size);
    }

    @GetMapping("/order/{orderId}")
    public List<PaymentDto> forOrder(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID orderId) {
        return service.forOrder(user, orderId);
    }

    @GetMapping("/{id}")
    public PaymentDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping("/{id}/cancel")
    public PaymentDto cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.cancel(user.getUserId(), id);
    }

    @PostMapping("/{id}/manual/paid")
    public PaymentDto manualPaid(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.manualMarkPaid(user.getUserId(), id);
    }

    @PostMapping("/{id}/manual/confirm")
    public PaymentDto manualConfirm(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.manualConfirm(user.getUserId(), id);
    }

    @PostMapping("/{id}/refund")
    @PreAuthorize("hasRole('ADMIN')")
    public PaymentDto refund(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                             @Valid @RequestBody RefundPaymentRequest request) {
        return service.refund(user.getUserId(), id, request);
    }

    /**
     * Provider callback. Authenticated by signature (not by JWT), so {@code user} is always null here.
     * Replies 200 for duplicates so providers stop retrying.
     */
    @PostMapping("/webhooks/{provider}")
    public ResponseEntity<Void> webhook(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String provider,
                                        @RequestHeader HttpHeaders headers, @RequestBody String rawBody) {
        Map<String, String> lower = new HashMap<>();
        headers.forEach((k, v) -> lower.put(k.toLowerCase(), v.isEmpty() ? "" : v.get(0)));
        service.handleWebhook(provider.toLowerCase(), lower, rawBody);
        return ResponseEntity.ok().build();
    }
}
