package com.demarket.payment.gateway;

import com.demarket.common.exception.ApiException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Looks up the adapter for a provider code. */
@Component
public class PaymentGatewayRegistry {

    private final Map<String, PaymentGateway> byCode;

    public PaymentGatewayRegistry(List<PaymentGateway> gateways) {
        this.byCode = gateways.stream().collect(Collectors.toMap(PaymentGateway::code, Function.identity()));
    }

    public Optional<PaymentGateway> find(String code) {
        return Optional.ofNullable(byCode.get(code == null ? "" : code.toLowerCase()));
    }

    public PaymentGateway require(String code) {
        return find(code).orElseThrow(() -> ApiException.notFound("Unknown payment provider."));
    }
}
