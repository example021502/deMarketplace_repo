package com.demarket.messaging;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class MessagingRepositories {
    private MessagingRepositories() {}

    public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
        Optional<Conversation> findByListingIdAndBuyerIdAndSellerId(UUID listingId, UUID buyerId, UUID sellerId);

        @Query("select c from Conversation c where c.buyerId = :uid or c.sellerId = :uid order by c.updatedAt desc")
        Page<Conversation> findForUser(@Param("uid") UUID userId, Pageable pageable);

        @Query("select count(c) > 0 from Conversation c where c.listingId = :listingId and ((c.buyerId = :a and c.sellerId = :b) or (c.buyerId = :b and c.sellerId = :a))")
        boolean existsAbout(@Param("listingId") UUID listingId, @Param("a") UUID a, @Param("b") UUID b);

        @Query("select count(c) > 0 from Conversation c where (c.buyerId = :a and c.sellerId = :b) or (c.buyerId = :b and c.sellerId = :a)")
        boolean existsBetween(@Param("a") UUID a, @Param("b") UUID b);

        @Query("select count(c) from Conversation c where c.listingId = :listingId")
        long countByListing(@Param("listingId") UUID listingId);

        @Query("select c from Conversation c where (c.buyerId = :a and c.sellerId = :b) or (c.buyerId = :b and c.sellerId = :a)")
        List<Conversation> findBetween(@Param("a") UUID a, @Param("b") UUID b);

        @Query("select c from Conversation c where c.listingId = :listingId and ((c.buyerId = :a and c.sellerId = :b) or (c.buyerId = :b and c.sellerId = :a))")
        List<Conversation> findAbout(@Param("listingId") UUID listingId, @Param("a") UUID a, @Param("b") UUID b);

        @Query("select count(c) from Conversation c")
        long countAll();
    }

    public interface ParticipantRepository extends JpaRepository<ConversationParticipant, UUID> {
        Optional<ConversationParticipant> findByConversationIdAndUserId(UUID conversationId, UUID userId);
    }

    public interface MessageRepository extends JpaRepository<Message, UUID> {
        Page<Message> findByConversationIdOrderByCreatedAtDesc(UUID conversationId, Pageable pageable);

        @Query("select count(m) from Message m where m.conversationId = :cid and m.senderId = :uid")
        long countSentBy(@Param("cid") UUID conversationId, @Param("uid") UUID userId);

        @Query("select m.conversationId, count(m) from Message m where m.conversationId in :ids and m.senderId <> :uid and m.readAt is null group by m.conversationId")
        List<Object[]> unreadCounts(@Param("ids") Collection<UUID> conversationIds, @Param("uid") UUID userId);

        @Query("select count(m) from Message m, Conversation c where m.conversationId = c.id and (c.buyerId = :uid or c.sellerId = :uid) and m.senderId <> :uid and m.readAt is null")
        long totalUnread(@Param("uid") UUID userId);

        @Modifying
        @Query("update Message m set m.readAt = :now where m.conversationId = :cid and m.senderId <> :uid and m.readAt is null")
        int markRead(@Param("cid") UUID conversationId, @Param("uid") UUID userId, @Param("now") Instant now);
    }
}
