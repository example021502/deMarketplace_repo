package com.demarket.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public final class AuthRepositories {
    private AuthRepositories() {}

    public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
        Optional<RefreshToken> findByTokenHash(String tokenHash);

        @Modifying
        @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
        int revokeAllForUser(@Param("userId") UUID userId, @Param("now") Instant now);

        @Modifying
        @Query("delete from RefreshToken t where t.expiresAt < :cutoff")
        int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
    }

    public interface VerificationCodeRepository extends JpaRepository<VerificationCode, UUID> {
        Optional<VerificationCode> findFirstByUserIdAndChannelAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
                UUID userId, VerificationCode.Channel channel, VerificationCode.Purpose purpose);

        @Modifying
        @Query("update VerificationCode c set c.consumedAt = :now where c.userId = :userId and c.channel = :channel " +
                "and c.purpose = :purpose and c.consumedAt is null")
        int invalidateOpen(@Param("userId") UUID userId, @Param("channel") VerificationCode.Channel channel,
                           @Param("purpose") VerificationCode.Purpose purpose, @Param("now") Instant now);

        @Modifying
        @Query("delete from VerificationCode c where c.expiresAt < :cutoff")
        int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
    }
}
