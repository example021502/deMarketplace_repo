package com.demarket.messaging;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
@Getter
@Setter
@NoArgsConstructor
public class Message {

    public enum Type { TEXT, IMAGE, OFFER }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID conversationId;
    private UUID senderId;

    @Enumerated(EnumType.STRING)
    private Type messageType;

    private String messageContent;
    private String attachmentUrl;

    @Column(precision = 14, scale = 2)
    private BigDecimal offerAmount;

    private Instant createdAt = Instant.now();
    private Instant readAt;
}
