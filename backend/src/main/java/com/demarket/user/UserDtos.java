package com.demarket.user;

import com.demarket.business.BusinessDtos.BusinessDto;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Request / response shapes of the User module. */
public final class UserDtos {
    private UserDtos() {}

    public record ProfileDto(String firstName, String lastName, String displayName, String profileImageUrl, String bio,
                             Long countryId, String countryName, Long cityId, String cityName) {}

    /** The caller's own account (private data included). */
    public record UserDto(UUID id, String email, String phoneNumber, boolean emailVerified, boolean phoneVerified,
                          String accountType, String accountStatus, Set<String> roles, ProfileDto profile,
                          BusinessDto business, Instant createdAt) {}

    /** What other people may see about a user. */
    public record PublicUserDto(UUID id, String displayName, String profileImageUrl, String bio, String countryName,
                                String cityName, Instant memberSince, String accountType, boolean verified,
                                BigDecimal ratingAverage, int ratingCount, long activeListings, BusinessDto business) {}

    /** Compact seller card embedded in listings, conversations and reviews. */
    public record SellerSummary(UUID id, String displayName, String profileImageUrl, BigDecimal ratingAverage,
                                int ratingCount, boolean verified, String accountType, Instant memberSince,
                                String businessName) {}

    public record UpdateProfileRequest(
            @Size(min = 1, max = 80, message = "First name must be 1-80 characters") String firstName,
            @Size(min = 1, max = 80, message = "Last name must be 1-80 characters") String lastName,
            @Size(min = 2, max = 100, message = "Display name must be 2-100 characters") String displayName,
            @Size(max = 500, message = "Bio can be at most 500 characters") String bio,
            Long countryId,
            Long cityId) {}

    public record BlockedUserDto(UUID userId, String displayName, String profileImageUrl, Instant blockedAt) {}
}
