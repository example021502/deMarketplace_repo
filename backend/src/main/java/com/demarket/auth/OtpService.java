package com.demarket.auth;

import com.demarket.auth.AuthRepositories.VerificationCodeRepository;
import com.demarket.auth.VerificationCode.Channel;
import com.demarket.auth.VerificationCode.Purpose;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Creates and validates short-lived one-time codes (OTP) for contact verification and password reset. */
@Service
public class OtpService {

    private final VerificationCodeRepository repository;
    private final ContactMessenger messenger;
    private final AppProperties props;

    public OtpService(VerificationCodeRepository repository, ContactMessenger messenger, AppProperties props) {
        this.repository = repository;
        this.messenger = messenger;
        this.props = props;
    }

    /** Generates a code, stores its hash and dispatches it. Enforces a resend cool-down. */
    @Transactional
    public void issue(UUID userId, Channel channel, Purpose purpose, String destination) {
        var latest = repository.findFirstByUserIdAndChannelAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(userId, channel, purpose);
        Duration cooldown = props.getOtp().getResendCooldown();
        if (latest.isPresent() && latest.get().getCreatedAt().plus(cooldown).isAfter(Instant.now())) {
            throw ApiException.tooManyRequests("Please wait a minute before requesting another code.");
        }
        repository.invalidateOpen(userId, channel, purpose, Instant.now());

        String code = TokenHasher.randomNumericCode(props.getOtp().getLength());
        VerificationCode vc = new VerificationCode();
        vc.setUserId(userId);
        vc.setChannel(channel);
        vc.setPurpose(purpose);
        vc.setCodeHash(hash(userId, channel, purpose, code));
        vc.setExpiresAt(Instant.now().plus(props.getOtp().getTtl()));
        repository.save(vc);
        messenger.sendCode(channel, destination, code, purpose);
    }

    /**
     * Validates the code. Wrong guesses are counted and the code is burnt after too many attempts.
     * {@code noRollbackFor} keeps the attempt counter even though an exception is thrown.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void consume(UUID userId, Channel channel, Purpose purpose, String code) {
        VerificationCode vc = repository
                .findFirstByUserIdAndChannelAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(userId, channel, purpose)
                .orElseThrow(OtpService::invalid);
        if (vc.getExpiresAt().isBefore(Instant.now()) || vc.getAttempts() >= props.getOtp().getMaxAttempts()) {
            throw invalid();
        }
        if (!TokenHasher.constantTimeEquals(vc.getCodeHash(), hash(userId, channel, purpose, code == null ? "" : code.trim()))) {
            vc.setAttempts(vc.getAttempts() + 1);
            throw invalid();
        }
        vc.setConsumedAt(Instant.now());
    }

    private String hash(UUID userId, Channel channel, Purpose purpose, String code) {
        return TokenHasher.hmacSha256Hex(props.getJwt().getSecret(), userId + "|" + channel + "|" + purpose + "|" + code);
    }

    private static ApiException invalid() {
        return ApiException.badRequest("INVALID_CODE", "The code is incorrect or has expired.");
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void purgeExpired() {
        repository.deleteExpiredBefore(Instant.now().minus(Duration.ofDays(1)));
    }
}
