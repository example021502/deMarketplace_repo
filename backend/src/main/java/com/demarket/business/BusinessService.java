package com.demarket.business;

import com.demarket.business.BusinessDtos.*;
import com.demarket.business.BusinessRepositories.BusinessRepository;
import com.demarket.business.BusinessRepositories.SellerVerificationRepository;
import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.storage.FileStorageService;
import com.demarket.user.User;
import com.demarket.user.UserRepositories.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class BusinessService {

    private static final Set<String> VERIFICATION_TYPES = Set.of("BUSINESS_REGISTRATION", "TAX_CLEARANCE", "NATIONAL_ID", "PROOF_OF_ADDRESS");

    private final BusinessRepository businesses;
    private final SellerVerificationRepository verifications;
    private final UserRepository users;
    private final FileStorageService storage;
    private final AuditService audit;

    public BusinessService(BusinessRepository businesses, SellerVerificationRepository verifications, UserRepository users,
                           FileStorageService storage, AuditService audit) {
        this.businesses = businesses;
        this.verifications = verifications;
        this.users = users;
        this.storage = storage;
        this.audit = audit;
    }

    public BusinessDto create(UUID userId, BusinessRequest req) {
        if (businesses.findByOwnerUserId(userId).isPresent()) {
            throw ApiException.conflict("BUSINESS_EXISTS", "You already have a business profile.");
        }
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User not found."));
        Business b = new Business();
        b.setOwnerUserId(userId);
        apply(b, req, userId);
        businesses.save(b);
        user.setAccountType(User.AccountType.BUSINESS);
        return toDto(b, true);
    }

    @Transactional(readOnly = true)
    public BusinessDto getMine(UUID userId) {
        return toDto(businesses.findByOwnerUserId(userId).orElseThrow(() -> ApiException.notFound("You have no business profile yet.")), true);
    }

    @Transactional(readOnly = true)
    public BusinessDto get(UUID id, AuthenticatedUser viewer) {
        Business b = businesses.findById(id).orElseThrow(() -> ApiException.notFound("Business not found."));
        boolean privileged = viewer != null && (viewer.getUserId().equals(b.getOwnerUserId()) || viewer.isModerator());
        return toDto(b, privileged);
    }

    public BusinessDto update(UUID id, UUID userId, BusinessRequest req) {
        Business b = owned(id, userId);
        apply(b, req, userId);
        return toDto(b, true);
    }

    public VerificationDto submitVerification(UUID id, UUID userId, String type, MultipartFile file) {
        Business b = owned(id, userId);
        if (!VERIFICATION_TYPES.contains(type)) {
            throw ApiException.badRequest("INVALID_VERIFICATION_TYPE", "Verification type must be one of " + VERIFICATION_TYPES);
        }
        if (b.getVerificationStatus() == Business.VerificationStatus.VERIFIED) {
            throw ApiException.conflict("ALREADY_VERIFIED", "This business is already verified.");
        }
        String key = storage.storePrivateDocument(userId, file);   // private, never publicly reachable
        SellerVerification v = new SellerVerification();
        v.setUserId(userId);
        v.setBusinessId(b.getId());
        v.setVerificationType(type);
        v.setDocumentReference(key);
        verifications.save(v);
        b.setVerificationStatus(Business.VerificationStatus.PENDING);
        audit.log(userId, "VERIFICATION_SUBMITTED", "Business", b.getId(), java.util.Map.of("type", type));
        return toVerificationDto(v);
    }

    @Transactional(readOnly = true)
    public List<VerificationDto> listVerifications(UUID id, UUID userId) {
        Business b = owned(id, userId);
        return verifications.findByBusinessIdOrderByCreatedAtDesc(b.getId()).stream()
                .map(BusinessService::toVerificationDto).toList();
    }

    public static VerificationDto toVerificationDto(SellerVerification v) {
        return new VerificationDto(v.getId(), v.getBusinessId(), v.getVerificationType(), v.getVerificationStatus().name(),
                v.getReviewNote(), v.getCreatedAt(), v.getReviewedAt());
    }

    public static BusinessDto toDto(Business b, boolean includePrivate) {
        return new BusinessDto(b.getId(), b.getOwnerUserId(), b.getBusinessName(), b.getDescription(), b.getLogoUrl(),
                includePrivate ? b.getRegistrationNumber() : null, b.getAddress(), b.getContactPhone(), b.getContactEmail(),
                b.getVerificationStatus().name(), b.getCreatedAt());
    }

    private Business owned(UUID id, UUID userId) {
        Business b = businesses.findById(id).orElseThrow(() -> ApiException.notFound("Business not found."));
        if (!b.getOwnerUserId().equals(userId)) {
            throw ApiException.forbidden("You can only manage your own business.");
        }
        return b;
    }

    private void apply(Business b, BusinessRequest req, UUID userId) {
        if (req.logoUrl() != null && !req.logoUrl().isBlank()
                && !storage.isOwnedImage(req.logoUrl(), userId, FileStorageService.Folder.BUSINESS)) {
            throw ApiException.badRequest("INVALID_IMAGE_URL", "Upload the logo through the media endpoint first.");
        }
        b.setBusinessName(req.businessName().trim());
        b.setDescription(req.description());
        b.setLogoUrl(req.logoUrl() == null || req.logoUrl().isBlank() ? b.getLogoUrl() : req.logoUrl());
        b.setRegistrationNumber(req.registrationNumber());
        b.setAddress(req.address());
        b.setContactPhone(req.contactPhone());
        b.setContactEmail(req.contactEmail());
    }
}
