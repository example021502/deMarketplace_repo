package com.demarket.auth;

import com.demarket.auth.AuthDtos.*;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Public authentication endpoints (rate limited). {@code user} is only set for change-password. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody RegisterRequest request) {
        return service.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody LoginRequest request) {
        return service.login(request);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody RefreshRequest request) {
        return service.refresh(request);
    }

    @PostMapping("/logout")
    public MessageResponse logout(@AuthenticationPrincipal AuthenticatedUser user, @RequestBody(required = false) LogoutRequest request) {
        return service.logout(request);
    }

    @PostMapping("/verify-phone")
    public AuthResponse verifyPhone(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody VerifyContactRequest request) {
        return service.verifyPhone(request);
    }

    @PostMapping("/verify-email")
    public AuthResponse verifyEmail(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody VerifyContactRequest request) {
        return service.verifyEmail(request);
    }

    @PostMapping("/resend-code")
    public MessageResponse resendCode(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ResendCodeRequest request) {
        return service.resendCode(request);
    }

    @PostMapping("/forgot-password")
    public MessageResponse forgotPassword(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ForgotPasswordRequest request) {
        return service.forgotPassword(request);
    }

    @PostMapping("/reset-password")
    public MessageResponse resetPassword(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ResetPasswordRequest request) {
        return service.resetPassword(request);
    }

    /** Requires a valid access token. Returns a fresh session; every other session is revoked. */
    @PostMapping("/change-password")
    public AuthResponse changePassword(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ChangePasswordRequest request) {
        return service.changePassword(user.getUserId(), request);
    }
}
