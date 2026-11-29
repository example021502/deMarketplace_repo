package com.demarket.user;

import com.demarket.auth.RefreshTokenService;
import com.demarket.business.Business;
import com.demarket.business.BusinessRepositories.BusinessRepository;
import com.demarket.business.BusinessRepositories.SellerVerificationRepository;
import com.demarket.business.BusinessService;
import com.demarket.common.audit.AuditService;
import com.demarket.common.exception.ApiException;
import com.demarket.common.storage.FileStorageService;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.location.LocationService;
import com.demarket.user.UserDtos.*;
import com.demarket.user.UserRepositories.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class UserService {

    private final UserRepository users;
    private final UserProfileRepository profiles;
    private final UserBlockRepository blocks;
    private final BusinessRepository businesses;
    private final SellerVerificationRepository verifications;
    private final ListingRepository listings;
    private final LocationService locations;
    private final FileStorageService storage;
    private final RefreshTokenService refreshTokens;
    private final AuditService audit;

    public UserService(UserRepository users, UserProfileRepository profiles, UserBlockRepository blocks,
                       BusinessRepository businesses, SellerVerificationRepository verifications, ListingRepository listings,
                       LocationService locations, FileStorageService storage, RefreshTokenService refreshTokens, AuditService audit) {
        this.users = users;
        this.profiles = profiles;
        this.blocks = blocks;
        this.businesses = businesses;
        this.verifications = verifications;
        this.listings = listings;
        this.locations = locations;
        this.storage = storage;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public UserDto getMe(UUID userId) {
        return toDto(requireUser(userId));
    }

    public UserDto toDto(User u) {
        UserProfile p = profiles.findByUserId(u.getId()).orElseThrow(() -> ApiException.notFound("Profile not found."));
        Business b = businesses.findByOwnerUserId(u.getId()).orElse(null);
        return new UserDto(u.getId(), u.getEmail(), u.getPhoneNumber(), u.isEmailVerified(), u.isPhoneVerified(),
                u.getAccountType().name(), u.getAccountStatus().name(), u.roleNames(), toProfileDto(p),
                b == null ? null : BusinessService.toDto(b, true), u.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public PublicUserDto getPublic(UUID id) {
        User u = users.findById(id).orElseThrow(() -> ApiException.notFound("User not found."));
        if (u.getAccountStatus() != User.AccountStatus.ACTIVE) throw ApiException.notFound("User not found.");
        UserProfile p = profiles.findByUserId(id).orElseThrow(() -> ApiException.notFound("User not found."));
        Business b = businesses.findByOwnerUserId(id).orElse(null);
        SellerSummary s = sellerSummaries(List.of(id)).get(id);
        String country = p.getCountryId() == null ? null : locations.countryNames(List.of(p.getCountryId())).get(p.getCountryId());
        String city = p.getCityId() == null ? null : locations.cityNames(List.of(p.getCityId())).get(p.getCityId());
        return new PublicUserDto(id, p.getDisplayName(), p.getProfileImageUrl(), p.getBio(), country, city, u.getCreatedAt(),
                u.getAccountType().name(), s != null && s.verified(), p.getRatingAverage(), p.getRatingCount(),
                listings.countBySellerIdAndListingStatus(id, Listing.ListingStatus.ACTIVE),
                b == null ? null : BusinessService.toDto(b, false));
    }

    /** Batch loader used by listings, conversations and reviews. */
    @Transactional(readOnly = true)
    public Map<UUID, SellerSummary> sellerSummaries(Collection<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<UUID, User> byId = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        Map<UUID, UserProfile> prof = profiles.findByUserIdIn(ids).stream().collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        Map<UUID, Business> biz = businesses.findByOwnerUserIdIn(ids).stream().collect(Collectors.toMap(Business::getOwnerUserId, Function.identity()));
        Set<UUID> approved = new HashSet<>(verifications.findApprovedUserIds(ids));
        Map<UUID, SellerSummary> out = new HashMap<>();
        for (UUID id : ids) {
            User u = byId.get(id);
            UserProfile p = prof.get(id);
            if (u == null || p == null) continue;
            Business b = biz.get(id);
            boolean verified = approved.contains(id) || (b != null && b.getVerificationStatus() == Business.VerificationStatus.VERIFIED);
            out.put(id, new SellerSummary(id, p.getDisplayName(), p.getProfileImageUrl(), p.getRatingAverage(), p.getRatingCount(),
                    verified, u.getAccountType().name(), u.getCreatedAt(), b == null ? null : b.getBusinessName()));
        }
        return out;
    }

    // ------------------------------------------------------------------ writes

    public UserDto updateMe(UUID userId, UpdateProfileRequest req) {
        User u = requireUser(userId);
        UserProfile p = profiles.findByUserId(userId).orElseThrow();
        if (req.firstName() != null) p.setFirstName(req.firstName().trim());
        if (req.lastName() != null) p.setLastName(req.lastName().trim());
        if (req.displayName() != null) p.setDisplayName(req.displayName().trim());
        if (req.bio() != null) p.setBio(req.bio().trim());
        Long countryId = req.countryId() != null ? req.countryId() : p.getCountryId();
        if (req.countryId() != null) {
            locations.requireActiveCountry(req.countryId());
            p.setCountryId(req.countryId());
            if (req.cityId() == null) p.setCityId(null);
        }
        if (req.cityId() != null) {
            if (countryId == null) throw ApiException.badRequest("COUNTRY_REQUIRED", "Select a country before a city.");
            locations.requireCityInCountry(req.cityId(), countryId);
            p.setCityId(req.cityId());
        }
        return toDto(u);
    }

    public UserDto updateAvatar(UUID userId, MultipartFile file) {
        User u = requireUser(userId);
        UserProfile p = profiles.findByUserId(userId).orElseThrow();
        String old = p.getProfileImageUrl();
        p.setProfileImageUrl(storage.storePublicImage(userId, FileStorageService.Folder.AVATARS, file));
        if (old != null) storage.deletePublic(old);
        return toDto(u);
    }

    /** FR-AUTH-007: account deactivation. Sessions are revoked and listings are taken down. */
    public void deactivate(UUID userId) {
        User u = requireUser(userId);
        u.setAccountStatus(User.AccountStatus.DEACTIVATED);
        u.setDeletedAt(Instant.now());
        listings.softDeleteAllBySeller(userId, Instant.now());
        refreshTokens.revokeAll(userId);
        audit.log(userId, "ACCOUNT_DEACTIVATED", "User", userId);
    }

    // ------------------------------------------------------------------ blocking

    public void block(UUID blockerId, UUID blockedId) {
        if (blockerId.equals(blockedId)) throw ApiException.badRequest("You cannot block yourself.");
        users.findById(blockedId).orElseThrow(() -> ApiException.notFound("User not found."));
        if (!blocks.existsByBlockerIdAndBlockedId(blockerId, blockedId)) {
            UserBlock b = new UserBlock();
            b.setBlockerId(blockerId);
            b.setBlockedId(blockedId);
            blocks.save(b);
        }
    }

    public void unblock(UUID blockerId, UUID blockedId) {
        blocks.deleteByBlockerIdAndBlockedId(blockerId, blockedId);
    }

    @Transactional(readOnly = true)
    public List<BlockedUserDto> listBlocked(UUID blockerId) {
        List<UserBlock> list = blocks.findByBlockerIdOrderByCreatedAtDesc(blockerId);
        Map<UUID, UserProfile> prof = profiles.findByUserIdIn(list.stream().map(UserBlock::getBlockedId).toList())
                .stream().collect(Collectors.toMap(UserProfile::getUserId, Function.identity()));
        return list.stream().map(b -> {
            UserProfile p = prof.get(b.getBlockedId());
            return new BlockedUserDto(b.getBlockedId(), p == null ? "User" : p.getDisplayName(),
                    p == null ? null : p.getProfileImageUrl(), b.getCreatedAt());
        }).toList();
    }

    // ------------------------------------------------------------------ helpers

    public User requireUser(UUID id) {
        return users.findById(id).orElseThrow(() -> ApiException.notFound("User not found."));
    }

    /** Write operations require a live account (access tokens outlive a suspension by up to their TTL). */
    @Transactional(readOnly = true)
    public User requireActive(UUID id) {
        User u = requireUser(id);
        if (u.getAccountStatus() != User.AccountStatus.ACTIVE) {
            throw ApiException.forbidden("ACCOUNT_NOT_ACTIVE", "Your account is not active.");
        }
        return u;
    }

    private ProfileDto toProfileDto(UserProfile p) {
        String country = p.getCountryId() == null ? null : locations.countryNames(List.of(p.getCountryId())).get(p.getCountryId());
        String city = p.getCityId() == null ? null : locations.cityNames(List.of(p.getCityId())).get(p.getCityId());
        return new ProfileDto(p.getFirstName(), p.getLastName(), p.getDisplayName(), p.getProfileImageUrl(), p.getBio(),
                p.getCountryId(), country, p.getCityId(), city);
    }

    /** Used by services that only need the display name. */
    @Transactional(readOnly = true)
    public String displayName(UUID userId) {
        return profiles.findByUserId(userId).map(UserProfile::getDisplayName).orElse("A user");
    }

    public static BigDecimal zeroIfNull(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
