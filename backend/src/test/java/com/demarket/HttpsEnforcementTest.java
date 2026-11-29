package com.demarket;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** With HTTPS enforcement on, a plain-http request is refused before it reaches any controller. */
@TestPropertySource(properties = "demarket.security.require-https=true")
class HttpsEnforcementTest extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Test
    void plainHttpIsRefused() {
        ResponseEntity<String> res = rest.getForEntity("/api/v1/categories", String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(res.getBody()).contains("HTTPS_REQUIRED");
    }

    @Test
    void forwardedHttpsIsAcceptedBehindATrustedProxy() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Forwarded-Proto", "https");
        ResponseEntity<String> res = rest.exchange("/api/v1/categories", HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
