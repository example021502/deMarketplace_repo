package com.demarket.messaging;

import com.demarket.listing.ListingDtos.ListingSummaryDto;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class MessagingDtos {
    private MessagingDtos() {}

    public record ParticipantDto(UUID id, String displayName, String profileImageUrl, boolean verified, boolean blockedByMe) {}

    public record MessageDto(UUID id, UUID conversationId, UUID senderId, String type, String content, String attachmentUrl,
                             BigDecimal offerAmount, Instant createdAt, Instant readAt) {}

    public record ConversationDto(UUID id, ListingSummaryDto listing, ParticipantDto otherUser, String lastMessage,
                                  UUID lastMessageSenderId, Instant lastMessageAt, long unreadCount, Instant createdAt) {}

    public record StartConversationRequest(
            @NotNull(message = "Listing is required") UUID listingId,
            @NotBlank(message = "Write a message") @Size(max = 2000) String message,
            @DecimalMin(value = "0.01", message = "Offer must be positive") @Digits(integer = 12, fraction = 2) BigDecimal offerAmount) {}

    public record SendMessageRequest(
            @NotNull(message = "Message type is required") Message.Type type,
            @Size(max = 2000) String content,
            @Size(max = 500) String attachmentUrl,
            @DecimalMin(value = "0.01", message = "Offer must be positive") @Digits(integer = 12, fraction = 2) BigDecimal offerAmount) {}

    public record ReportConversationRequest(
            @NotBlank(message = "Choose a reason") @Size(max = 30) String reason,
            @Size(max = 1000) String description) {}
}
