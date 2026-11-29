package com.demarket.delivery;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "delivery_partners")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryPartner {

    public enum IntegrationType { MANUAL, API }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String partnerCode;
    private String partnerName;
    private Long countryId;

    @Enumerated(EnumType.STRING)
    private IntegrationType integrationType = IntegrationType.MANUAL;

    @Column(precision = 10, scale = 2)
    private BigDecimal baseFee = BigDecimal.ZERO;

    @Column(precision = 10, scale = 2)
    private BigDecimal perKmFee = BigDecimal.ZERO;

    private Long currencyId;

    @Column(name = "is_active")
    private boolean active;

    /** The pseudo-partner used for seller-arranged delivery (fee negotiated between the parties). */
    public boolean isSellerArranged() {
        return "seller".equals(partnerCode);
    }
}
