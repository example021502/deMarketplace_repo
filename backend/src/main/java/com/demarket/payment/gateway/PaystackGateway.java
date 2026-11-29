package com.demarket.payment.gateway;

import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.payment.Payment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/** Paystack adapter. Our internal reference doubles as the Paystack transaction reference. */
@Component
public class PaystackGateway implements PaymentGateway {

    private final AppProperties props;
    private final ObjectMapper mapper;
    private final RestClient http = GatewayHttp.client("https://api.paystack.co");

    public PaystackGateway(AppProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return "paystack";
    }

    @Override
    public boolean isConfigured() {
        String key = props.getPayments().getPaystack().getSecretKey();
        return key != null && !key.isBlank();
    }

    @Override
    public boolean supportsOnlineVerification() {
        return true;
    }

    @Override
    public InitResult initialize(InitRequest r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", r.customerEmail());
        body.put("amount", GatewayHttp.toMinorUnits(r.amount(), r.decimalPlaces()));
        body.put("currency", r.currencyCode());
        body.put("reference", r.internalReference());
        body.put("callback_url", r.returnUrl());
        JsonNode res = call(() -> http.post().uri("/transaction/initialize").header("Authorization", "Bearer " + secret())
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class));
        if (!res.path("status").asBoolean(false)) throw providerError(res.path("message").asText("Initialization failed"));
        return new InitResult(r.internalReference(), res.path("data").path("authorization_url").asText(null), Payment.Status.PROCESSING);
    }

    @Override
    public VerifyResult verify(String reference) {
        JsonNode res = call(() -> http.get().uri("/transaction/verify/{ref}", reference).header("Authorization", "Bearer " + secret())
                .retrieve().body(JsonNode.class));
        JsonNode d = res.path("data");
        String status = d.path("status").asText("");
        Payment.Status mapped = switch (status) {
            case "success" -> Payment.Status.SUCCESSFUL;
            case "failed" -> Payment.Status.FAILED;
            case "abandoned", "reversed" -> Payment.Status.CANCELLED;
            default -> Payment.Status.PROCESSING;
        };
        BigDecimal amount = d.has("amount") ? BigDecimal.valueOf(d.path("amount").asLong(), 2) : null;
        return new VerifyResult(mapped, amount, d.path("currency").asText(null), reference, d.path("gateway_response").asText(null));
    }

    @Override
    public boolean verifyWebhookSignature(Map<String, String> headers, String rawBody) {
        if (!isConfigured()) return false;
        return GatewayHttp.safeEquals(headers.get("x-paystack-signature"), GatewayHttp.hmacSha512Hex(secret(), rawBody));
    }

    @Override
    public WebhookEvent parseWebhook(String rawBody) {
        try {
            JsonNode n = mapper.readTree(rawBody);
            String type = n.path("event").asText("");
            JsonNode d = n.path("data");
            String ref = d.path("reference").asText(null);
            if (ref == null || type.isBlank()) throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
            return new WebhookEvent(type + ":" + d.path("id").asText(ref), type, ref);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
        }
    }

    @Override
    public String refund(RefundRequest r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transaction", r.providerReference());
        body.put("amount", GatewayHttp.toMinorUnits(r.amount(), r.decimalPlaces()));
        body.put("merchant_note", r.reason());
        JsonNode res = call(() -> http.post().uri("/refund").header("Authorization", "Bearer " + secret())
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class));
        if (!res.path("status").asBoolean(false)) throw providerError(res.path("message").asText("Refund failed"));
        return res.path("data").path("id").asText(r.internalReference());
    }

    private String secret() {
        return props.getPayments().getPaystack().getSecretKey();
    }

    private static JsonNode call(java.util.function.Supplier<JsonNode> request) {
        try {
            JsonNode n = request.get();
            if (n == null) throw providerError("Empty response from provider");
            return n;
        } catch (RestClientException e) {
            throw providerError("The payment provider is not reachable right now");
        }
    }

    static ApiException providerError(String message) {
        return new ApiException(org.springframework.http.HttpStatus.BAD_GATEWAY, "PROVIDER_ERROR", message);
    }
}
