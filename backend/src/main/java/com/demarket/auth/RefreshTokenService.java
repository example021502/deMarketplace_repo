package com.demarket.auth;

import com.demarket.auth.AuthRepositories.RefreshTokenRepository;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Issues, rotates and revokes opaque refresh tokens. */
@Service
public class RefreshTokenService {

    private final RefreshTokenRepository repository;
    private final AppProperties props;

    public RefreshTokenService(RefreshTokenRepository repository, AppProperties props) {
        this.repository = repository;
        this.props = props;
    }

    /** Creates a new token and returns the raw value (the only time it is visible). */
    @Transactional
    public String issue(UUID userId, String deviceInfo) {
        String raw = TokenHasher.randomToken();
        RefreshToken t = new RefreshToken();
        t.setUserId(userId);
        t.setTokenHash(TokenHasher.sha256Hex(raw));
        t.setDeviceInfo(deviceInfo == null ? null : deviceInfo.substring(0, Math.min(200, deviceInfo.length())));
        t.setExpiresAt(Instant.now().plus(props.getJwt().getRefreshTtl()));
        repository.save(t);
        return raw;
    }

    /**
     * Validates and consumes a refresh token (rotation). Re-use of an already revoked token is treated as theft
     * and revokes every session of that user.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public UUID consume(String raw) {
        RefreshToken t = repository.findByTokenHash(TokenHasher.sha256Hex(raw))
                .orElseThrow(() -> ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Your session has expired. Please sign in again."));
        if (t.getRevokedAt() != null) {
            repository.revokeAllForUser(t.getUserId(), Instant.now());
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Your session has expired. Please sign in again.");
        }
        if (t.getExpiresAt().isBefore(Instant.now())) {
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Your session has expired. Please sign in again.");
        }
        t.setRevokedAt(Instant.now());
        return t.getUserId();
    }

    @Transactional
    public void revoke(String raw) {
        repository.findByTokenHash(TokenHasher.sha256Hex(raw)).ifPresent(t -> {
            if (t.getRevokedAt() == null) t.setRevokedAt(Instant.now());
        });
    }

    @Transactional
    public void revokeAll(UUID userId) {
        repository.revokeAllForUser(userId, Instant.now());
    }

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void purgeExpired() {
        repository.deleteExpiredBefore(Instant.now().minus(7, ChronoUnit.DAYS));
    }
}
