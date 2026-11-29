package com.demarket.business;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class BusinessDtos {
    private BusinessDtos() {}

    /** {@code registrationNumber} is only populated for the owner and staff. */
    public record BusinessDto(UUID id, UUID ownerUserId, String businessName, String description, String logoUrl,
                              String registrationNumber, String address, String contactPhone, String contactEmail,
                              String verificationStatus, Instant createdAt) {}

    public record BusinessRequest(
            @NotBlank(message = "Business name is required") @Size(max = 150) String businessName,
            @Size(max = 1000) String description,
            @Size(max = 500) String logoUrl,
            @Size(max = 80) String registrationNumber,
            @Size(max = 300) String address,
            @Pattern(regexp = "^\\+?[0-9 ()\\-]{7,20}$", message = "Enter a valid contact phone") String contactPhone,
            @Email String contactEmail) {}

    public record VerificationDto(UUID id, UUID businessId, String verificationType, String status, String reviewNote,
                                  Instant createdAt, Instant reviewedAt) {}
}
