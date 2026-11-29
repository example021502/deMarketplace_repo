package com.demarket.payment;

import com.demarket.location.LocationService.CurrencyDto;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}

    public record InitializePaymentRequest(
            @NotNull(message = "Purpose is required") Payment.Purpose purpose,
            @NotNull(message = "Nothing to pay for") UUID subjectId,
            @NotBlank(message = "Choose a payment method") @Size(max = 30) String providerCode,
            @Size(max = 30) String paymentMethod,
            @Pattern(regexp = "^\\+?[0-9]{7,15}$", message = "Enter a valid phone number") String phone) {}

    public record RefundPaymentRequest(
            @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotBlank(message = "A reason is required") @Size(max = 300) String reason) {}

    public record PaymentDto(UUID id, String reference, String purpose, UUID subjectId, UUID orderId, BigDecimal amount,
                             CurrencyDto currency, String status, String providerCode, String providerName, String paymentMethod,
                             String authorizationUrl, String failureReason, BigDecimal refundedAmount, Instant createdAt, Instant paidAt) {}

    public record ProviderDto(String code, String name, boolean online) {}
}
