package com.demarket.common;

import com.demarket.common.config.AppProperties;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-1234";

    private static JwtService service(String secret, Duration ttl) {
        AppProperties props = new AppProperties();
        props.getJwt().setSecret(secret);
        props.getJwt().setAccessTtl(ttl);
        return new JwtService(props);
    }

    @Test
    void roundTripExposesTheUserIdFromTheToken() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(5));
        UUID id = UUID.randomUUID();
        String token = jwt.createAccessToken(id, "a@b.co", "BUSINESS", List.of("USER", "ADMIN"));

        AuthenticatedUser user = jwt.parse(token).orElseThrow();
        assertThat(user.getUserId()).isEqualTo(id);
        assertThat(user.getEmail()).isEqualTo("a@b.co");
        assertThat(user.isAdmin()).isTrue();
        assertThat(user.isModerator()).isTrue();      // admins can moderate
    }

    @Test
    void ordinaryUsersAreNotStaff() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(5));
        AuthenticatedUser user = jwt.parse(jwt.createAccessToken(UUID.randomUUID(), null, "INDIVIDUAL", List.of("USER"))).orElseThrow();
        assertThat(user.isAdmin()).isFalse();
        assertThat(user.isModerator()).isFalse();
    }

    @Test
    void expiredTokensAreRejected() {
        JwtService jwt = service(SECRET, Duration.ofSeconds(-10));
        assertThat(jwt.parse(jwt.createAccessToken(UUID.randomUUID(), null, "INDIVIDUAL", List.of("USER")))).isEmpty();
    }

    @Test
    void tokensSignedWithAnotherKeyAreRejected() {
        String forged = service("another-secret-another-secret-another-1", Duration.ofMinutes(5))
                .createAccessToken(UUID.randomUUID(), null, "INDIVIDUAL", List.of("ADMIN"));
        assertThat(service(SECRET, Duration.ofMinutes(5)).parse(forged)).isEmpty();
    }

    @Test
    void unsignedAndGarbageTokensAreRejected() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(5));
        String unsigned = Jwts.builder().subject(UUID.randomUUID().toString()).issuer("demarket")
                .expiration(new Date(System.currentTimeMillis() + 60_000)).compact();
        assertThat(jwt.parse(unsigned)).isEmpty();
        assertThat(jwt.parse("not-a-jwt")).isEmpty();
        assertThat(jwt.parse("")).isEmpty();
    }

    @Test
    void tokensThatAreNotAccessTokensAreRejected() {
        JwtService jwt = service(SECRET, Duration.ofMinutes(5));
        String other = Jwts.builder().subject(UUID.randomUUID().toString()).issuer("demarket").claim("typ", "refresh")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(jwt.parse(other)).isEmpty();
    }

    @Test
    void shortSecretsAreRefusedAtStartup() {
        assertThatThrownBy(() -> service("too-short", Duration.ofMinutes(5))).isInstanceOf(IllegalStateException.class);
    }
}
