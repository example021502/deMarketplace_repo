package com.demarket.order;

import com.demarket.location.LocationService.CurrencyDto;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class OrderDtos {
    private OrderDtos() {}

    public record CreateOrderRequest(
            @NotNull(message = "Listing is required") UUID listingId,
            @DecimalMin(value = "0.00") @Digits(integer = 12, fraction = 2) BigDecimal agreedPrice,
            @NotNull(message = "Choose how you will receive the item") Order.DeliveryMethod deliveryMethod,
            @Size(max = 500) String notes) {}

    public record UpdateOrderStatusRequest(@NotNull Order.Status status) {}

    public record DisputeRequest(@NotBlank(message = "Describe the problem") @Size(max = 1000) String reason) {}

    public record OrderDto(UUID id, UUID listingId, String listingTitle, String listingImageUrl, UUID buyerId, String buyerName,
                           UUID sellerId, String sellerName, BigDecimal agreedPrice, CurrencyDto currency, String status,
                           String deliveryMethod, String notes, boolean paid, Instant createdAt, Instant updatedAt,
                           Instant completedAt) {}
}
