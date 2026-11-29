package com.demarket.delivery;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_tracking")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryTracking {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID deliveryOrderId;
    private String status;
    private String locationDescription;
    private String source;
    private String eventReference;
    private Instant eventTimestamp = Instant.now();
}
