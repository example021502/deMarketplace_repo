package com.demarket.promotion;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "promotion_packages")
@Getter
@Setter
@NoArgsConstructor
public class PromotionPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String packageName;
    private String promotionType = "FEATURED";
    private String description;

    @Column(precision = 14, scale = 2)
    private BigDecimal price;

    private Long currencyId;
    private Long countryId;
    private int durationDays;

    @Column(name = "is_active")
    private boolean active = true;
}
