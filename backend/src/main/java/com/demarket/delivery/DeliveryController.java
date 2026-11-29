package com.demarket.delivery;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.delivery.DeliveryDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/delivery")
@Tag(name = "Delivery")
public class DeliveryController {

    private final DeliveryService service;

    public DeliveryController(DeliveryService service) {
        this.service = service;
    }

    @GetMapping("/quotes")
    public List<QuoteDto> quotes(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID orderId,
                                 @RequestParam(required = false) Double destinationLat, @RequestParam(required = false) Double destinationLng) {
        return service.quotes(user.getUserId(), orderId, destinationLat, destinationLng);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public DeliveryDto book(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody BookDeliveryRequest request) {
        return service.book(user.getUserId(), request);
    }

    @GetMapping("/order/{orderId}")
    public List<DeliveryDto> forOrder(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID orderId) {
        return service.forOrder(user, orderId);
    }

    @GetMapping("/{id}")
    public DeliveryDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @GetMapping("/{id}/tracking")
    public List<TrackingDto> tracking(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.tracking(user, id);
    }

    @PostMapping("/{id}/cancel")
    public DeliveryDto cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return service.cancel(user, id, request.reason());
    }

    /** Seller (seller-arranged / hand-over steps) or staff. */
    @PostMapping("/{id}/status")
    public DeliveryDto updateStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                    @Valid @RequestBody UpdateStatusRequest request) {
        return service.updateStatus(user, id, request.status(), request.locationDescription());
    }

    @PostMapping("/{id}/confirm")
    public DeliveryDto confirm(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.confirmReceipt(user.getUserId(), id);
    }

    @PostMapping("/{id}/dispute")
    public DeliveryDto dispute(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return service.dispute(user.getUserId(), id, request.reason());
    }

    @PutMapping("/{id}/collection-address")
    public DeliveryDto collectionAddress(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                         @Valid @RequestBody CollectionAddressRequest request) {
        return service.updateCollectionAddress(user.getUserId(), id, request.address());
    }

    /** Courier callback - authenticated by HMAC signature, hence {@code user} is null. */
    @PostMapping("/webhooks/{partner}")
    public ResponseEntity<Void> webhook(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String partner,
                                        @RequestHeader HttpHeaders headers, @RequestBody String rawBody) {
        Map<String, String> lower = new HashMap<>();
        headers.forEach((k, v) -> lower.put(k.toLowerCase(), v.isEmpty() ? "" : v.get(0)));
        service.handleCourierWebhook(partner, lower, rawBody);
        return ResponseEntity.ok().build();
    }
}
