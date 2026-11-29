package com.demarket.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Every webhook delivery is recorded once; the unique (provider, event reference) key prevents duplicate processing. */
@Entity
@Table(name = "payment_events")
@Getter
@Setter
@NoArgsConstructor
public class PaymentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID paymentId;
    private String providerCode;
    private String eventReference;
    private String eventType;
    private String eventStatus;

    @Column(columnDefinition = "text")
    private String payload;

    private Instant receivedAt = Instant.now();
}
