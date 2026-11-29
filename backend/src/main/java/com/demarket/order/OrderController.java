package com.demarket.order;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.PageResponse;
import com.demarket.order.OrderDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Orders record an agreed deal between a buyer and a seller (payment and delivery attach to an order). */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto create(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateOrderRequest request) {
        return service.create(user.getUserId(), request);
    }

    /** role = buyer | seller (omit for both). */
    @GetMapping
    public PageResponse<OrderDto> list(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam(required = false) String role,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user.getUserId(), role, page, size);
    }

    @GetMapping("/{id}")
    public OrderDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PatchMapping("/{id}/status")
    public OrderDto updateStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                 @Valid @RequestBody UpdateOrderStatusRequest request) {
        return service.updateStatus(user.getUserId(), id, request.status());
    }

    @PostMapping("/{id}/dispute")
    public OrderDto dispute(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                            @Valid @RequestBody DisputeRequest request) {
        return service.dispute(user.getUserId(), id, request.reason());
    }
}
