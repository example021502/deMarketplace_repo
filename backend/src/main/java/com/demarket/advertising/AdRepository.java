package com.demarket.advertising;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AdRepository extends JpaRepository<Advertisement, UUID> {

    @Query("select a from Advertisement a where a.campaignStatus = com.demarket.advertising.Advertisement.Status.ACTIVE " +
            "and a.placement = :placement and a.startDate <= :now and a.endDate > :now " +
            "and (a.countryId is null or a.countryId = :countryId) order by a.impressions asc")
    List<Advertisement> findServable(@Param("placement") Advertisement.Placement placement, @Param("countryId") Long countryId,
                                     @Param("now") Instant now, Pageable pageable);

    @Modifying
    @Query("update Advertisement a set a.impressions = a.impressions + 1 where a.id in :ids")
    void incrementImpressions(@Param("ids") Collection<UUID> ids);

    @Modifying
    @Query("update Advertisement a set a.clicks = a.clicks + 1 where a.id = :id and a.campaignStatus = com.demarket.advertising.Advertisement.Status.ACTIVE")
    int incrementClicks(@Param("id") UUID id);

    Page<Advertisement> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<Advertisement> findByCampaignStatusAndEndDateBefore(Advertisement.Status status, Instant before);
}
