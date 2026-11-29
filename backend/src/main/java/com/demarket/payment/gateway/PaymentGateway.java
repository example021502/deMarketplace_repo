package com.demarket.payment.gateway;

import com.demarket.payment.Payment;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Payment Provider Interface (spec 5.3). Every provider (Paystack, Flutterwave, mobile money, bank transfer...)
 * has its own adapter; the payment service only talks to this interface.
 */
public interface PaymentGateway {

    record InitRequest(String internalReference, BigDecimal amount, String currencyCode, int decimalPlaces, String customerEmail,
                       String customerPhone, String description, String returnUrl, String method) {}

    record InitResult(String providerReference, String authorizationUrl, Payment.Status status) {}

    record VerifyResult(Payment.Status status, BigDecimal amount, String currencyCode, String providerReference, String failureReason) {}

    record WebhookEvent(String eventId, String eventType, String reference) {}

    record RefundRequest(String providerReference, String internalReference, BigDecimal amount, String currencyCode, int decimalPlaces, String reason) {}

    /** Stable lower-case identifier, matches {@code payment_providers.provider_code}. */
    String code();

    /** False when credentials are missing; such providers are never offered to users. */
    boolean isConfigured();

    /** True when the provider can be queried / called back (false for offline methods). */
    boolean supportsOnlineVerification();

    InitResult initialize(InitRequest request);

    /** Authoritative status straight from the provider's API. Never derived from client input. */
    VerifyResult verify(String providerReference);

    boolean verifyWebhookSignature(Map<String, String> lowerCaseHeaders, String rawBody);

    WebhookEvent parseWebhook(String rawBody);

    /** Returns the provider's refund reference. */
    String refund(RefundRequest request);
}
