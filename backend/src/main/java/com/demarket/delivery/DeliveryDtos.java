package com.demarket.delivery;

import com.demarket.location.LocationService.CurrencyDto;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class DeliveryDtos {
    private DeliveryDtos() {}

    public record QuoteDto(Long partnerId, String partnerCode, String partnerName, BigDecimal fee, CurrencyDto currency,
                           int estimatedDays, Double distanceKm, boolean negotiated) {}

    public record BookDeliveryRequest(
            @NotNull(message = "Order is required") UUID orderId,
            @NotNull(message = "Choose a delivery option") Long partnerId,
            @NotBlank(message = "Enter the delivery address") @Size(max = 300) String destinationAddress,
            @DecimalMin("-90") @DecimalMax("90") Double destinationLat,
            @DecimalMin("-180") @DecimalMax("180") Double destinationLng) {}

    public record DeliveryDto(UUID id, UUID orderId, Long partnerId, String partnerName, String collectionAddress,
                              String destinationAddress, BigDecimal deliveryFee, CurrencyDto currency, String status,
                              String trackingReference, String cancelReason, boolean sellerArranged, Instant createdAt, Instant updatedAt) {}

    public record TrackingDto(String status, String locationDescription, String source, Instant timestamp) {}

    public record UpdateStatusRequest(@NotNull(message = "Status is required") DeliveryOrder.Status status,
                                      @Size(max = 300) String locationDescription) {}

    public record ReasonRequest(@NotBlank(message = "A reason is required") @Size(max = 300) String reason) {}

    public record CollectionAddressRequest(@NotBlank @Size(max = 300) String address) {}

    /** Generic courier callback payload (adapters for specific couriers translate into this shape). */
    public record CourierEvent(@NotBlank String eventId, @NotBlank String trackingReference,
                               @NotNull DeliveryOrder.Status status, String location) {}
}
