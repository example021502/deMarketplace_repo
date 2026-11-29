package com.demarket.messaging;

import com.demarket.common.exception.ApiException;
import com.demarket.common.storage.FileStorageService;
import com.demarket.common.web.PageResponse;
import com.demarket.common.web.Paging;
import com.demarket.listing.Listing;
import com.demarket.listing.ListingDtos.ListingSummaryDto;
import com.demarket.listing.ListingMapper;
import com.demarket.listing.ListingRepositories.ListingRepository;
import com.demarket.messaging.MessagingDtos.*;
import com.demarket.messaging.MessagingRepositories.*;
import com.demarket.moderation.Report;
import com.demarket.moderation.ReportService;
import com.demarket.notification.NotificationService;
import com.demarket.user.UserDtos.SellerSummary;
import com.demarket.user.UserRepositories.UserBlockRepository;
import com.demarket.user.UserService;
import org.springframework.data.domain.Page;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class MessagingService {

    private final ConversationRepository conversations;
    private final ParticipantRepository participants;
    private final MessageRepository messages;
    private final ListingRepository listings;
    private final ListingMapper listingMapper;
    private final UserService users;
    private final UserBlockRepository blocks;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final ReportService reportService;
    private final SimpMessagingTemplate websocket;

    public MessagingService(ConversationRepository conversations, ParticipantRepository participants, MessageRepository messages,
                            ListingRepository listings, ListingMapper listingMapper, UserService users, UserBlockRepository blocks,
                            FileStorageService storage, NotificationService notifications, ReportService reportService,
                            SimpMessagingTemplate websocket) {
        this.conversations = conversations;
        this.participants = participants;
        this.messages = messages;
        this.listings = listings;
        this.listingMapper = listingMapper;
        this.users = users;
        this.blocks = blocks;
        this.storage = storage;
        this.notifications = notifications;
        this.reportService = reportService;
        this.websocket = websocket;
    }

    /** Buyer contacts the seller of a listing (re-uses an existing conversation about the same listing). */
    public ConversationDto start(UUID buyerId, StartConversationRequest req) {
        users.requireActive(buyerId);
        Listing l = listings.findById(req.listingId()).orElseThrow(() -> ApiException.notFound("Listing not found."));
        if (l.getListingStatus() != Listing.ListingStatus.ACTIVE) {
            throw ApiException.badRequest("LISTING_UNAVAILABLE", "This listing is no longer available.");
        }
        UUID sellerId = l.getSellerId();
        if (sellerId.equals(buyerId)) throw ApiException.badRequest("OWN_LISTING", "You cannot message yourself about your own listing.");
        ensureNotBlocked(buyerId, sellerId);

        Conversation c = conversations.findByListingIdAndBuyerIdAndSellerId(l.getId(), buyerId, sellerId).orElseGet(() -> {
            Conversation n = new Conversation();
            n.setListingId(l.getId());
            n.setBuyerId(buyerId);
            n.setSellerId(sellerId);
            conversations.save(n);
            participants.save(new ConversationParticipant(n.getId(), buyerId));
            participants.save(new ConversationParticipant(n.getId(), sellerId));
            return n;
        });
        boolean offer = req.offerAmount() != null;
        persistAndDeliver(c, buyerId, offer ? Message.Type.OFFER : Message.Type.TEXT, req.message().trim(), null, req.offerAmount());
        return toDto(List.of(c), buyerId).get(0);
    }

    @Transactional(readOnly = true)
    public PageResponse<ConversationDto> list(UUID userId, int page, int size) {
        Page<Conversation> result = conversations.findForUser(userId, Paging.of(page, size));
        return new PageResponse<>(toDto(result.getContent(), userId), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    @Transactional(readOnly = true)
    public ConversationDto get(UUID userId, UUID id) {
        return toDto(List.of(requireParticipant(userId, id)), userId).get(0);
    }

    /** Newest first. Opening the first page marks the other person's messages as read. */
    public PageResponse<MessageDto> history(UUID userId, UUID conversationId, int page, int size) {
        Conversation c = requireParticipant(userId, conversationId);
        Page<Message> result = messages.findByConversationIdOrderByCreatedAtDesc(c.getId(), Paging.of(page, size));
        if (page == 0) markRead(userId, c);
        return new PageResponse<>(result.getContent().stream().map(MessagingService::toDto).toList(), result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages(), result.hasNext());
    }

    public void markRead(UUID userId, UUID conversationId) {
        markRead(userId, requireParticipant(userId, conversationId));
    }

    public MessageDto send(UUID userId, UUID conversationId, SendMessageRequest req) {
        users.requireActive(userId);
        Conversation c = requireParticipant(userId, conversationId);
        ensureNotBlocked(userId, c.otherParticipant(userId));

        String content = req.content() == null ? null : req.content().trim();
        switch (req.type()) {
            case TEXT -> {
                if (content == null || content.isEmpty()) throw ApiException.badRequest("EMPTY_MESSAGE", "Write a message first.");
            }
            case IMAGE -> {
                if (!storage.isOwnedImage(req.attachmentUrl(), userId, FileStorageService.Folder.CHAT)) {
                    throw ApiException.badRequest("INVALID_IMAGE_URL", "Upload the image through deMarket first.");
                }
            }
            case OFFER -> {
                if (req.offerAmount() == null) throw ApiException.badRequest("OFFER_REQUIRED", "Enter your offer amount.");
            }
        }
        return persistAndDeliver(c, userId, req.type(), content, req.type() == Message.Type.IMAGE ? req.attachmentUrl() : null,
                req.type() == Message.Type.OFFER ? req.offerAmount() : null);
    }

    @Transactional(readOnly = true)
    public long totalUnread(UUID userId) {
        return messages.totalUnread(userId);
    }

    public void report(UUID userId, UUID conversationId, ReportConversationRequest req) {
        reportService.create(userId, new ReportService.CreateReportRequest(Report.Type.CONVERSATION, null, null,
                conversationId, req.reason(), req.description()));
    }

    // ------------------------------------------------------------------ internals

    private MessageDto persistAndDeliver(Conversation c, UUID senderId, Message.Type type, String content, String attachment, java.math.BigDecimal offer) {
        Message m = new Message();
        m.setConversationId(c.getId());
        m.setSenderId(senderId);
        m.setMessageType(type);
        m.setMessageContent(content);
        m.setAttachmentUrl(attachment);
        m.setOfferAmount(offer);
        messages.save(m);

        String preview = switch (type) {
            case IMAGE -> "📷 Photo";
            case OFFER -> "Offer: " + offer.stripTrailingZeros().toPlainString() + (content == null || content.isBlank() ? "" : " - " + content);
            default -> content;
        };
        c.setLastMessagePreview(preview == null ? null : preview.substring(0, Math.min(200, preview.length())));
        c.setLastMessageSenderId(senderId);
        c.setLastMessageAt(m.getCreatedAt());
        participants.findByConversationIdAndUserId(c.getId(), senderId).ifPresent(p -> p.setLastReadAt(Instant.now()));

        MessageDto dto = toDto(m);
        UUID recipient = c.otherParticipant(senderId);
        // real-time delivery to the open app (STOMP) + push notification for background devices
        websocket.convertAndSendToUser(recipient.toString(), "/queue/messages", dto);
        notifications.pushOnly(recipient, users.displayName(senderId), preview == null ? "New message" : preview,
                Map.of("type", "NEW_MESSAGE", "conversationId", c.getId().toString()));
        return dto;
    }

    private void markRead(UUID userId, Conversation c) {
        messages.markRead(c.getId(), userId, Instant.now());
        participants.findByConversationIdAndUserId(c.getId(), userId).ifPresent(p -> p.setLastReadAt(Instant.now()));
    }

    private Conversation requireParticipant(UUID userId, UUID conversationId) {
        return conversations.findById(conversationId).filter(c -> c.hasParticipant(userId))
                .orElseThrow(() -> ApiException.notFound("Conversation not found."));
    }

    private void ensureNotBlocked(UUID a, UUID b) {
        if (blocks.existsBetween(a, b)) {
            throw ApiException.forbidden("USER_BLOCKED", "You cannot message this user.");
        }
    }

    private List<ConversationDto> toDto(List<Conversation> list, UUID viewerId) {
        if (list.isEmpty()) return List.of();
        List<UUID> ids = list.stream().map(Conversation::getId).toList();
        Map<UUID, Long> unread = new HashMap<>();
        messages.unreadCounts(ids, viewerId).forEach(row -> unread.put((UUID) row[0], (Long) row[1]));

        Set<UUID> listingIds = list.stream().map(Conversation::getListingId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, ListingSummaryDto> listingDtos = listingMapper
                .toSummaries(new ArrayList<>(listings.findAllById(listingIds)), viewerId, null)
                .stream().collect(Collectors.toMap(ListingSummaryDto::id, Function.identity()));

        Set<UUID> otherIds = list.stream().map(c -> c.otherParticipant(viewerId)).collect(Collectors.toSet());
        Map<UUID, SellerSummary> others = users.sellerSummaries(otherIds);
        Set<UUID> blockedByMe = otherIds.stream().filter(o -> blocks.existsByBlockerIdAndBlockedId(viewerId, o)).collect(Collectors.toSet());

        return list.stream().map(c -> {
            UUID other = c.otherParticipant(viewerId);
            SellerSummary s = others.get(other);
            ParticipantDto p = new ParticipantDto(other, s == null ? "User" : s.displayName(), s == null ? null : s.profileImageUrl(),
                    s != null && s.verified(), blockedByMe.contains(other));
            return new ConversationDto(c.getId(), c.getListingId() == null ? null : listingDtos.get(c.getListingId()), p,
                    c.getLastMessagePreview(), c.getLastMessageSenderId(), c.getLastMessageAt(), unread.getOrDefault(c.getId(), 0L), c.getCreatedAt());
        }).toList();
    }

    static MessageDto toDto(Message m) {
        return new MessageDto(m.getId(), m.getConversationId(), m.getSenderId(), m.getMessageType().name(), m.getMessageContent(),
                m.getAttachmentUrl(), m.getOfferAmount(), m.getCreatedAt(), m.getReadAt());
    }
}
