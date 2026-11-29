package com.demarket.advertising;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "advertisements")
@Getter
@Setter
@NoArgsConstructor
public class Advertisement {

    public enum Placement { HOME_BANNER, SEARCH_BANNER, LISTING_DETAIL }

    public enum Status { DRAFT, ACTIVE, PAUSED, ENDED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID advertiserId;
    private String campaignName;
    private String imageUrl;
    private String targetUrl;

    @Enumerated(EnumType.STRING)
    private Placement placement;

    private Long countryId;
    private Instant startDate;
    private Instant endDate;

    @Enumerated(EnumType.STRING)
    private Status campaignStatus = Status.DRAFT;

    private BigDecimal amountPaid = BigDecimal.ZERO;
    private Long currencyId;
    private long impressions;
    private long clicks;
    private Instant createdAt = Instant.now();
}
