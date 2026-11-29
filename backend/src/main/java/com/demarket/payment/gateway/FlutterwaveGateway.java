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
import java.util.function.Supplier;

/** Flutterwave (v3) adapter. {@code tx_ref} is our internal reference. */
@Component
public class FlutterwaveGateway implements PaymentGateway {

    private final AppProperties props;
    private final ObjectMapper mapper;
    private final RestClient http = GatewayHttp.client("https://api.flutterwave.com/v3");

    public FlutterwaveGateway(AppProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    @Override
    public String code() {
        return "flutterwave";
    }

    @Override
    public boolean isConfigured() {
        var cfg = props.getPayments().getFlutterwave();
        return cfg.getSecretKey() != null && !cfg.getSecretKey().isBlank() && cfg.getWebhookHash() != null && !cfg.getWebhookHash().isBlank();
    }

    @Override
    public boolean supportsOnlineVerification() {
        return true;
    }

    @Override
    public InitResult initialize(InitRequest r) {
        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("email", r.customerEmail());
        if (r.customerPhone() != null) customer.put("phonenumber", r.customerPhone());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tx_ref", r.internalReference());
        body.put("amount", r.amount());
        body.put("currency", r.currencyCode());
        body.put("redirect_url", r.returnUrl());
        body.put("customer", customer);
        body.put("customizations", Map.of("title", "deMarket", "description", r.description()));
        JsonNode res = call(() -> http.post().uri("/payments").header("Authorization", "Bearer " + secret())
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class));
        if (!"success".equals(res.path("status").asText())) throw PaystackGateway.providerError(res.path("message").asText("Initialization failed"));
        return new InitResult(r.internalReference(), res.path("data").path("link").asText(null), Payment.Status.PROCESSING);
    }

    @Override
    public VerifyResult verify(String reference) {
        JsonNode res = call(() -> http.get().uri("/transactions/verify_by_reference?tx_ref={ref}", reference)
                .header("Authorization", "Bearer " + secret()).retrieve().body(JsonNode.class));
        JsonNode d = res.path("data");
        if (d.isMissingNode() || d.isNull()) return new VerifyResult(Payment.Status.PROCESSING, null, null, reference, null);
        Payment.Status mapped = switch (d.path("status").asText("")) {
            case "successful" -> Payment.Status.SUCCESSFUL;
            case "failed" -> Payment.Status.FAILED;
            case "cancelled" -> Payment.Status.CANCELLED;
            default -> Payment.Status.PROCESSING;
        };
        BigDecimal amount = d.has("amount") ? d.path("amount").decimalValue() : null;
        return new VerifyResult(mapped, amount, d.path("currency").asText(null), reference, d.path("processor_response").asText(null));
    }

    @Override
    public boolean verifyWebhookSignature(Map<String, String> headers, String rawBody) {
        return isConfigured() && GatewayHttp.safeEquals(headers.get("verif-hash"), props.getPayments().getFlutterwave().getWebhookHash());
    }

    @Override
    public WebhookEvent parseWebhook(String rawBody) {
        try {
            JsonNode n = mapper.readTree(rawBody);
            JsonNode d = n.path("data");
            String ref = d.path("tx_ref").asText(null);
            String type = n.path("event").asText(n.path("event.type").asText(""));
            if (ref == null) throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
            return new WebhookEvent(d.path("id").asText(ref) + ":" + d.path("status").asText(""), type, ref);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw ApiException.badRequest("INVALID_WEBHOOK", "Malformed webhook.");
        }
    }

    @Override
    public String refund(RefundRequest r) {
        JsonNode lookup = call(() -> http.get().uri("/transactions/verify_by_reference?tx_ref={ref}", r.providerReference())
                .header("Authorization", "Bearer " + secret()).retrieve().body(JsonNode.class));
        String txId = lookup.path("data").path("id").asText(null);
        if (txId == null) throw PaystackGateway.providerError("Transaction not found at the provider");
        JsonNode res = call(() -> http.post().uri("/transactions/{id}/refund", txId).header("Authorization", "Bearer " + secret())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("amount", r.amount())).retrieve().body(JsonNode.class));
        if (!"success".equals(res.path("status").asText())) throw PaystackGateway.providerError(res.path("message").asText("Refund failed"));
        return res.path("data").path("id").asText(r.internalReference());
    }

    private String secret() {
        return props.getPayments().getFlutterwave().getSecretKey();
    }

    private static JsonNode call(Supplier<JsonNode> request) {
        try {
            JsonNode n = request.get();
            if (n == null) throw PaystackGateway.providerError("Empty response from provider");
            return n;
        } catch (RestClientException e) {
            throw PaystackGateway.providerError("The payment provider is not reachable right now");
        }
    }
}
