package com.demarket.common.security;

import com.demarket.common.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Issues and verifies short-lived JWT access tokens (HS256). */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String CLAIM_ROLES = "roles";
    private static final String CLAIM_TYPE = "acc";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_KIND = "typ";
    private static final String KIND_ACCESS = "access";

    private final SecretKey key;
    private final AppProperties props;

    public JwtService(AppProperties props) {
        this.props = props;
        byte[] secret = props.getJwt().getSecret() == null ? new byte[0] : props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("demarket.jwt.secret must be at least 32 characters long");
        }
        this.key = Keys.hmacShaKeyFor(secret);
    }

    public String createAccessToken(UUID userId, String email, String accountType, Collection<String> roles) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(props.getJwt().getIssuer())
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(props.getJwt().getAccessTtl())))
                .claim(CLAIM_KIND, KIND_ACCESS)
                .claim(CLAIM_TYPE, accountType)
                .claim(CLAIM_ROLES, List.copyOf(roles));
        if (email != null) {
            builder.claim(CLAIM_EMAIL, email);
        }
        return builder.signWith(key, Jwts.SIG.HS256).compact();
    }

    public long accessTtlSeconds() {
        return props.getJwt().getAccessTtl().toSeconds();
    }

    /** Verifies signature, issuer and expiry. Returns empty for anything invalid. */
    public Optional<AuthenticatedUser> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(props.getJwt().getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!KIND_ACCESS.equals(claims.get(CLAIM_KIND, String.class))) {
                return Optional.empty();
            }
            @SuppressWarnings("unchecked")
            List<String> roles = claims.get(CLAIM_ROLES, List.class);
            return Optional.of(new AuthenticatedUser(
                    UUID.fromString(claims.getSubject()),
                    claims.get(CLAIM_EMAIL, String.class),
                    claims.get(CLAIM_TYPE, String.class),
                    roles == null ? List.of() : roles));
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Rejected JWT: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
