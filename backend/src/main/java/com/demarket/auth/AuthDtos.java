package com.demarket.auth;

import com.demarket.user.UserDtos.UserDto;
import jakarta.validation.constraints.*;

import java.util.List;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public static final String PASSWORD_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";
    public static final String PASSWORD_MESSAGE = "Password must be 8-72 characters and contain a letter and a number";

    public record RegisterRequest(
            @Email(message = "Enter a valid e-mail address") @Size(max = 255) String email,
            @Size(max = 20, message = "Phone number is too long") String phoneNumber,
            @NotBlank(message = "Password is required") @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String password,
            @NotBlank(message = "First name is required") @Size(max = 80) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 80) String lastName,
            @Size(min = 2, max = 100) String displayName,
            @NotNull(message = "Select an account type") String accountType,
            @NotNull(message = "Select your country") Long countryId,
            Long cityId,
            @Size(max = 150) String businessName) {}

    public record RegisterResponse(UUID userId, List<String> verificationChannels, String message) {}

    public record LoginRequest(
            @NotBlank(message = "Enter your e-mail or phone number") String identifier,
            @NotBlank(message = "Enter your password") String password,
            @Size(max = 200) String deviceInfo) {}

    public record AuthResponse(String accessToken, String refreshToken, String tokenType, long expiresIn, UserDto user) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record LogoutRequest(String refreshToken) {}

    public record VerifyContactRequest(
            @NotBlank(message = "Identifier is required") String identifier,
            @NotBlank(message = "Enter the code") @Size(min = 4, max = 10) String code) {}

    public record ResendCodeRequest(@NotBlank String identifier) {}

    public record ForgotPasswordRequest(@NotBlank(message = "Enter your e-mail or phone number") String identifier) {}

    public record ResetPasswordRequest(
            @NotBlank String identifier,
            @NotBlank @Size(min = 4, max = 10) String code,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String newPassword) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String newPassword) {}
}
