package com.demarket.payment.gateway;

import com.demarket.auth.TokenHasher;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;

/** Shared helpers for HTTP-based gateway adapters (timeouts, minor units, HMAC). */
final class GatewayHttp {

    private GatewayHttp() {}

    static RestClient client(String baseUrl) {
        if (!baseUrl.startsWith("https://")) throw new IllegalArgumentException("Gateway URLs must use HTTPS");
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    static long toMinorUnits(BigDecimal amount, int decimalPlaces) {
        return amount.setScale(decimalPlaces, RoundingMode.HALF_UP).movePointRight(decimalPlaces).longValueExact();
    }

    static BigDecimal fromMinorUnits(long minor, int decimalPlaces) {
        return BigDecimal.valueOf(minor, decimalPlaces);
    }

    static String hmacSha512Hex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean safeEquals(String a, String b) {
        return a != null && b != null && TokenHasher.constantTimeEquals(a, b);
    }
}
