package com.demarket.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Spring Data repositories of the User module. */
public final class UserRepositories {
    private UserRepositories() {}

    public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
        Optional<User> findByEmailIgnoreCase(String email);

        Optional<User> findByPhoneNumber(String phoneNumber);

        boolean existsByEmailIgnoreCase(String email);

        boolean existsByPhoneNumber(String phoneNumber);

        long countByAccountStatus(User.AccountStatus status);

        @Query("select count(u) from User u where u.createdAt >= :since")
        long countCreatedSince(@Param("since") java.time.Instant since);

        @Query("select count(u) from User u where u.lastLoginAt >= :since")
        long countActiveSince(@Param("since") java.time.Instant since);
    }

    public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
        Optional<UserProfile> findByUserId(UUID userId);

        List<UserProfile> findByUserIdIn(Collection<UUID> userIds);
    }

    public interface RoleRepository extends JpaRepository<Role, Long> {
        Optional<Role> findByName(String name);
    }

    public interface UserBlockRepository extends JpaRepository<UserBlock, UUID> {
        boolean existsByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

        Optional<UserBlock> findByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

        List<UserBlock> findByBlockerIdOrderByCreatedAtDesc(UUID blockerId);

        @Query("select (count(b) > 0) from UserBlock b where (b.blockerId = :a and b.blockedId = :b) or (b.blockerId = :b and b.blockedId = :a)")
        boolean existsBetween(@Param("a") UUID a, @Param("b") UUID b);

        @Modifying
        void deleteByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);
    }
}
