package com.demarket.notification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID userId;
    private String notificationType;
    private String title;
    private String message;
    private String referenceType;
    private String referenceId;

    @Column(name = "is_read")
    private boolean read;

    private Instant createdAt = Instant.now();
}
