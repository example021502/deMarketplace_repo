package com.demarket.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class NotificationRepositories {
    private NotificationRepositories() {}

    public interface NotificationRepository extends JpaRepository<Notification, UUID> {
        Page<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

        long countByUserIdAndReadFalse(UUID userId);

        Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

        @Modifying
        @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
        int markAllRead(@Param("userId") UUID userId);
    }

    public interface DeviceTokenRepository extends JpaRepository<DeviceToken, UUID> {
        List<DeviceToken> findByUserId(UUID userId);

        Optional<DeviceToken> findByToken(String token);

        @Modifying
        void deleteByToken(String token);

        @Modifying
        void deleteByTokenIn(Collection<String> tokens);
    }
}
