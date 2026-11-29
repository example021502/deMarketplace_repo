package com.demarket.listing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class ListingRepositories {
    private ListingRepositories() {}

    public interface ListingRepository extends JpaRepository<Listing, UUID>, JpaSpecificationExecutor<Listing> {

        Page<Listing> findBySellerIdAndListingStatusNotOrderByCreatedAtDesc(UUID sellerId, Listing.ListingStatus excluded, Pageable pageable);

        Page<Listing> findBySellerIdAndListingStatusOrderByCreatedAtDesc(UUID sellerId, Listing.ListingStatus status, Pageable pageable);

        List<Listing> findBySellerIdAndListingStatusIn(UUID sellerId, Collection<Listing.ListingStatus> statuses);

        long countBySellerIdAndListingStatusIn(UUID sellerId, Collection<Listing.ListingStatus> statuses);

        long countByListingStatus(Listing.ListingStatus status);

        long countBySellerIdAndListingStatus(UUID sellerId, Listing.ListingStatus status);

        List<Listing> findByListingStatusAndExpiresAtBefore(Listing.ListingStatus status, Instant before);

        List<Listing> findByListingStatusAndExpiresAtBetween(Listing.ListingStatus status, Instant from, Instant to);

        @Modifying
        @Query("update Listing l set l.viewCount = l.viewCount + 1 where l.id = :id")
        void incrementViews(@Param("id") UUID id);

        @Query("select l.id from Listing l where l.sellerId = :sellerId and l.listingStatus <> com.demarket.listing.Listing.ListingStatus.DELETED")
        List<UUID> findLiveIdsBySeller(@Param("sellerId") UUID sellerId);

        @Query("select count(l) from Listing l where l.createdAt >= :since")
        long countCreatedSince(@Param("since") Instant since);

        /** Soft-deletes every non-deleted listing of a seller (account deactivation). */
        @Modifying
        @Query("update Listing l set l.listingStatus = com.demarket.listing.Listing.ListingStatus.DELETED, l.updatedAt = :now " +
                "where l.sellerId = :sellerId and l.listingStatus <> com.demarket.listing.Listing.ListingStatus.DELETED")
        int softDeleteAllBySeller(@Param("sellerId") UUID sellerId, @Param("now") Instant now);

        /** Takes a seller's live listings off the marketplace while the account is suspended. */
        @Modifying
        @Query("update Listing l set l.listingStatus = com.demarket.listing.Listing.ListingStatus.SUSPENDED, l.updatedAt = :now " +
                "where l.sellerId = :sellerId and l.listingStatus in (com.demarket.listing.Listing.ListingStatus.ACTIVE, com.demarket.listing.Listing.ListingStatus.PENDING_MODERATION)")
        int suspendAllBySeller(@Param("sellerId") UUID sellerId, @Param("now") Instant now);
    }

    public interface ListingImageRepository extends JpaRepository<ListingImage, UUID> {
        List<ListingImage> findByListingIdOrderByDisplayOrderAsc(UUID listingId);

        List<ListingImage> findByListingIdInOrderByDisplayOrderAsc(Collection<UUID> listingIds);

        @Modifying
        void deleteByListingId(UUID listingId);
    }

    public interface FavoriteRepository extends JpaRepository<Favorite, UUID> {
        boolean existsByUserIdAndListingId(UUID userId, UUID listingId);

        @Modifying
        long deleteByUserIdAndListingId(UUID userId, UUID listingId);

        Page<Favorite> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

        long countByListingId(UUID listingId);

        @Query("select f.listingId from Favorite f where f.userId = :userId and f.listingId in :ids")
        List<UUID> findFavoritedIds(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);

        @Query("select f.listingId, count(f) from Favorite f where f.listingId in :ids group by f.listingId")
        List<Object[]> countByListingIds(@Param("ids") Collection<UUID> ids);

        @Query("select f.userId from Favorite f where f.listingId = :listingId")
        List<UUID> findUserIdsByListingId(@Param("listingId") UUID listingId);
    }
}
