package com.demarket.admin;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "marketplace_settings")
@Getter
@Setter
@NoArgsConstructor
public class MarketplaceSetting {

    @Id
    @Column(name = "setting_key")
    private String key;

    @Column(name = "setting_value")
    private String value;

    private UUID updatedBy;
    private Instant updatedAt = Instant.now();
}
