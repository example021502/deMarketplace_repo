package com.demarket.payment.gateway;

import com.demarket.common.exception.ApiException;
import com.demarket.payment.Payment;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Direct buyer-seller payment (cash, mobile money, bank transfer arranged between the two parties).
 * deMarket does not hold funds: the buyer records the payment and the seller confirms receipt.
 */
@Component
public class ManualPaymentGateway implements PaymentGateway {

    public static final String CODE = "manual";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public boolean supportsOnlineVerification() {
        return false;
    }

    @Override
    public InitResult initialize(InitRequest request) {
        return new InitResult(request.internalReference(), null, Payment.Status.PENDING);
    }

    @Override
    public VerifyResult verify(String providerReference) {
        throw ApiException.badRequest("NOT_SUPPORTED", "Manual payments are confirmed by the seller.");
    }

    @Override
    public boolean verifyWebhookSignature(Map<String, String> headers, String rawBody) {
        return false;
    }

    @Override
    public WebhookEvent parseWebhook(String rawBody) {
        throw ApiException.badRequest("NOT_SUPPORTED", "No webhooks for manual payments.");
    }

    @Override
    public String refund(RefundRequest request) {
        return "manual-refund-" + request.internalReference();   // settled offline between the parties
    }
}
