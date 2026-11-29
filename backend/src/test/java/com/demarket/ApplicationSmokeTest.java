package com.demarket;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationSmokeTest extends AbstractIntegrationTest {

    @Autowired
    TestRestTemplate rest;

    @Test
    void contextStartsAndPublicReferenceDataIsServed() {
        ResponseEntity<String> categories = rest.getForEntity("/api/v1/categories", String.class);
        assertThat(categories.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(categories.getBody()).contains("Electronics");
    }

    @Test
    void protectedEndpointsRejectGuests() {
        assertThat(rest.getForEntity("/api/v1/users/me", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rest.getForEntity("/api/v1/admin/dashboard", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
