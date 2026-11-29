package com.demarket.subscription;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "subscription_plans")
@Getter
@Setter
@NoArgsConstructor
public class SubscriptionPlan {

    public enum Tier { FREE, STANDARD, PREMIUM }

    public enum AnalyticsLevel { NONE, BASIC, ADVANCED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String planName;

    @Enumerated(EnumType.STRING)
    private Tier tier;

    private String description;

    @Column(precision = 14, scale = 2)
    private BigDecimal price;

    private Long currencyId;
    private Long countryId;
    private int durationDays;
    private int listingLimit;

    @Enumerated(EnumType.STRING)
    private AnalyticsLevel analyticsLevel = AnalyticsLevel.NONE;

    @Column(name = "is_active")
    private boolean active = true;
}
