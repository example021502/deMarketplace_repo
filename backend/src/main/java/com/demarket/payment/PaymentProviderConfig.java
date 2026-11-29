package com.demarket.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Row of {@code payment_providers}: which gateway is enabled where. Secrets are never stored here. */
@Entity
@Table(name = "payment_providers")
@Getter
@Setter
@NoArgsConstructor
public class PaymentProviderConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String providerCode;
    private String providerName;
    private Long countryId;

    @Column(name = "is_active")
    private boolean active;

    private String configurationReference;
}
