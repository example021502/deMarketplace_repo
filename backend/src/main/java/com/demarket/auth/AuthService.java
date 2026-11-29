package com.demarket.auth;

import com.demarket.auth.AuthDtos.*;
import com.demarket.auth.VerificationCode.Channel;
import com.demarket.auth.VerificationCode.Purpose;
import com.demarket.business.Business;
import com.demarket.business.BusinessRepositories.BusinessRepository;
import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.JwtService;
import com.demarket.common.web.MessageResponse;
import com.demarket.location.Country;
import com.demarket.location.LocationService;
import com.demarket.user.*;
import com.demarket.user.UserRepositories.*;
import jakarta.annotation.PostConstruct;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Registration, login, session management and password recovery.
 * {@code noRollbackFor} keeps counters (failed attempts, OTP attempts, token revocation) when a request is rejected.
 */
@Service
@Transactional(noRollbackFor = ApiException.class)
public class AuthService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final RoleRepository roles;
    private final BusinessRepository businesses;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RefreshTokenService refreshTokens;
    private final OtpService otp;
    private final LocationService locations;
    private final UserService userService;
    private final AuditService audit;
    private final AppProperties props;
    private String dummyHash;

    public AuthService(UserRepository users, UserProfileRepository profiles, RoleRepository roles, BusinessRepository businesses,
                       PasswordEncoder encoder, JwtService jwt, RefreshTokenService refreshTokens, OtpService otp,
                       LocationService locations, UserService userService, AuditService audit, AppProperties props) {
        this.users = users;
        this.profiles = profiles;
        this.roles = roles;
        this.businesses = businesses;
        this.encoder = encoder;
        this.jwt = jwt;
        this.refreshTokens = refreshTokens;
        this.otp = otp;
        this.locations = locations;
        this.userService = userService;
        this.audit = audit;
        this.props = props;
    }

    @PostConstruct
    void init() {
        // Used to burn the same CPU time for unknown accounts, so response time does not reveal which accounts exist.
        dummyHash = encoder.encode("timing-equaliser-" + UUID.randomUUID());
    }

    // ------------------------------------------------------------------ registration

    public RegisterResponse register(RegisterRequest req) {
        boolean hasEmail = req.email() != null && !req.email().isBlank();
        boolean hasPhone = req.phoneNumber() != null && !req.phoneNumber().isBlank();
        if (!hasEmail && !hasPhone) {
            throw ApiException.badRequest("CONTACT_REQUIRED", "Provide an e-mail address or a phone number.");
        }
        User.AccountType type;
        try {
            type = User.AccountType.valueOf(req.accountType().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_ACCOUNT_TYPE", "Account type must be INDIVIDUAL or BUSINESS.");
        }
        if (type == User.AccountType.BUSINESS && (req.businessName() == null || req.businessName().isBlank())) {
            throw ApiException.badRequest("BUSINESS_NAME_REQUIRED", "Business accounts need a business name.");
        }
        Country country = locations.requireActiveCountry(req.countryId());
        if (req.cityId() != null) locations.requireCityInCountry(req.cityId(), country.getId());

        String email = hasEmail ? req.email().trim().toLowerCase() : null;
        String phone = hasPhone ? PhoneNumbers.normalize(req.phoneNumber(), country.getPhoneCountryCode()) : null;
        if (email != null && users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "An account with this e-mail already exists.");
        }
        if (phone != null && users.existsByPhoneNumber(phone)) {
            throw ApiException.conflict("PHONE_TAKEN", "An account with this phone number already exists.");
        }

        User u = new User();
        u.setEmail(email);
        u.setPhoneNumber(phone);
        u.setPasswordHash(encoder.encode(req.password()));
        u.setAccountType(type);
        u.setAccountStatus(User.AccountStatus.PENDING_VERIFICATION);
        u.getRoles().add(roles.findByName("USER").orElseThrow());
        users.save(u);

        UserProfile p = new UserProfile();
        p.setUserId(u.getId());
        p.setFirstName(req.firstName().trim());
        p.setLastName(req.lastName().trim());
        p.setDisplayName(req.displayName() != null && !req.displayName().isBlank() ? req.displayName().trim()
                : type == User.AccountType.BUSINESS ? req.businessName().trim()
                : req.firstName().trim() + " " + req.lastName().trim().charAt(0) + ".");
        p.setCountryId(country.getId());
        p.setCityId(req.cityId());
        profiles.save(p);

        if (type == User.AccountType.BUSINESS) {
            Business b = new Business();
            b.setOwnerUserId(u.getId());
            b.setBusinessName(req.businessName().trim());
            b.setContactEmail(email);
            b.setContactPhone(phone);
            businesses.save(b);
        }

        List<String> channels = new ArrayList<>();
        if (email != null) {
            otp.issue(u.getId(), Channel.EMAIL, Purpose.VERIFY, email);
            channels.add("EMAIL");
        }
        if (phone != null) {
            otp.issue(u.getId(), Channel.PHONE, Purpose.VERIFY, phone);
            channels.add("PHONE");
        }
        audit.log(u.getId(), "USER_REGISTERED", "User", u.getId(), Map.of("accountType", type.name()));
        return new RegisterResponse(u.getId(), channels, "Account created. Enter the code we sent you to verify your contact.");
    }

    // ------------------------------------------------------------------ login & sessions

    public AuthResponse login(LoginRequest req) {
        User u = findByIdentifier(req.identifier()).orElse(null);
        if (u == null) {
            encoder.matches(req.password(), dummyHash);
            throw invalidCredentials();
        }
        if (u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now())) {
            throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED",
                    "Too many failed attempts. Try again in a few minutes or reset your password.");
        }
        if (!encoder.matches(req.password(), u.getPasswordHash())) {
            int attempts = u.getFailedLoginAttempts() + 1;
            if (attempts >= MAX_FAILED_LOGINS) {
                u.setLockedUntil(Instant.now().plus(LOCK_DURATION));
                u.setFailedLoginAttempts(0);
                audit.log(u.getId(), "ACCOUNT_LOCKED", "User", u.getId());
            } else {
                u.setFailedLoginAttempts(attempts);
            }
            throw invalidCredentials();
        }
        switch (u.getAccountStatus()) {
            case PENDING_VERIFICATION -> throw ApiException.forbidden("ACCOUNT_NOT_VERIFIED", "Verify your e-mail or phone number to continue.");
            case SUSPENDED -> throw ApiException.forbidden("ACCOUNT_SUSPENDED", "Your account has been suspended. Contact support.");
            case DEACTIVATED -> throw invalidCredentials();
            default -> { }
        }
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        u.setLastLoginAt(Instant.now());
        return session(u, req.deviceInfo());
    }

    public AuthResponse refresh(RefreshRequest req) {
        UUID userId = refreshTokens.consume(req.refreshToken());
        User u = users.findById(userId).orElseThrow(() -> ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please sign in again."));
        if (u.getAccountStatus() != User.AccountStatus.ACTIVE) {
            refreshTokens.revokeAll(userId);
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Please sign in again.");
        }
        return session(u, null);
    }

    public MessageResponse logout(LogoutRequest req) {
        if (req != null && req.refreshToken() != null && !req.refreshToken().isBlank()) {
            refreshTokens.revoke(req.refreshToken());
        }
        return MessageResponse.of("Signed out.");
    }

    // ------------------------------------------------------------------ contact verification

    public AuthResponse verifyPhone(VerifyContactRequest req) {
        return verify(req, Channel.PHONE);
    }

    public AuthResponse verifyEmail(VerifyContactRequest req) {
        return verify(req, Channel.EMAIL);
    }

    private AuthResponse verify(VerifyContactRequest req, Channel channel) {
        boolean emailId = PhoneNumbers.looksLikeEmail(req.identifier());
        if (emailId != (channel == Channel.EMAIL)) {
            throw ApiException.badRequest("WRONG_CHANNEL", channel == Channel.EMAIL ? "Use the e-mail verification with an e-mail address." : "Use the phone verification with a phone number.");
        }
        User u = findByIdentifier(req.identifier()).orElseThrow(() -> ApiException.badRequest("INVALID_CODE", "The code is incorrect or has expired."));
        if (u.getAccountStatus() == User.AccountStatus.SUSPENDED || u.getAccountStatus() == User.AccountStatus.DEACTIVATED) {
            throw ApiException.forbidden("ACCOUNT_UNAVAILABLE", "This account cannot be verified.");
        }
        otp.consume(u.getId(), channel, Purpose.VERIFY, req.code());
        if (channel == Channel.EMAIL) u.setEmailVerified(true); else u.setPhoneVerified(true);
        if (u.getAccountStatus() == User.AccountStatus.PENDING_VERIFICATION) {
            u.setAccountStatus(User.AccountStatus.ACTIVE);
        }
        u.setLastLoginAt(Instant.now());
        audit.log(u.getId(), "CONTACT_VERIFIED", "User", u.getId(), Map.of("channel", channel.name()));
        return session(u, null);
    }

    public MessageResponse resendCode(ResendCodeRequest req) {
        findByIdentifier(req.identifier()).ifPresent(u -> {
            boolean email = PhoneNumbers.looksLikeEmail(req.identifier());
            boolean alreadyVerified = email ? u.isEmailVerified() : u.isPhoneVerified();
            if (!alreadyVerified && u.getAccountStatus() != User.AccountStatus.SUSPENDED && u.getAccountStatus() != User.AccountStatus.DEACTIVATED) {
                otp.issue(u.getId(), email ? Channel.EMAIL : Channel.PHONE, Purpose.VERIFY, email ? u.getEmail() : u.getPhoneNumber());
            }
        });
        return MessageResponse.of("If the account exists, a new code has been sent.");
    }

    // ------------------------------------------------------------------ password recovery

    public MessageResponse forgotPassword(ForgotPasswordRequest req) {
        findByIdentifier(req.identifier()).ifPresent(u -> {
            if (u.getAccountStatus() == User.AccountStatus.DEACTIVATED) return;
            boolean email = PhoneNumbers.looksLikeEmail(req.identifier());
            try {
                otp.issue(u.getId(), email ? Channel.EMAIL : Channel.PHONE, Purpose.PASSWORD_RESET, email ? u.getEmail() : u.getPhoneNumber());
            } catch (ApiException ignored) {
                // cool-down: stay silent so the endpoint cannot be used to probe accounts
            }
        });
        return MessageResponse.of("If the account exists, a reset code has been sent.");
    }

    public MessageResponse resetPassword(ResetPasswordRequest req) {
        User u = findByIdentifier(req.identifier()).orElseThrow(() -> ApiException.badRequest("INVALID_CODE", "The code is incorrect or has expired."));
        boolean email = PhoneNumbers.looksLikeEmail(req.identifier());
        Channel channel = email ? Channel.EMAIL : Channel.PHONE;
        otp.consume(u.getId(), channel, Purpose.PASSWORD_RESET, req.code());
        u.setPasswordHash(encoder.encode(req.newPassword()));
        u.setFailedLoginAttempts(0);
        u.setLockedUntil(null);
        if (channel == Channel.EMAIL) u.setEmailVerified(true); else u.setPhoneVerified(true);   // proved ownership
        if (u.getAccountStatus() == User.AccountStatus.PENDING_VERIFICATION) u.setAccountStatus(User.AccountStatus.ACTIVE);
        refreshTokens.revokeAll(u.getId());
        audit.log(u.getId(), "PASSWORD_RESET", "User", u.getId());
        return MessageResponse.of("Password updated. Please sign in with your new password.");
    }

    public AuthResponse changePassword(UUID userId, ChangePasswordRequest req) {
        User u = userService.requireUser(userId);
        if (!encoder.matches(req.currentPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("WRONG_PASSWORD", "Your current password is incorrect.");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
        refreshTokens.revokeAll(userId);
        audit.log(userId, "PASSWORD_CHANGED", "User", userId);
        return session(u, null);
    }

    // ------------------------------------------------------------------ helpers

    private AuthResponse session(User u, String deviceInfo) {
        String access = jwt.createAccessToken(u.getId(), u.getEmail(), u.getAccountType().name(), u.roleNames());
        String refresh = refreshTokens.issue(u.getId(), deviceInfo);
        return new AuthResponse(access, refresh, "Bearer", jwt.accessTtlSeconds(), userService.toDto(u));
    }

    private Optional<User> findByIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) return Optional.empty();
        String id = identifier.trim();
        if (PhoneNumbers.looksLikeEmail(id)) {
            return users.findByEmailIgnoreCase(id);
        }
        try {
            return users.findByPhoneNumber(PhoneNumbers.normalize(id, props.getDefaultPhoneCountryCode()));
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    private static ApiException invalidCredentials() {
        return ApiException.unauthorized("INVALID_CREDENTIALS", "Incorrect e-mail/phone or password.");
    }
}
