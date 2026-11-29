package com.demarket.messaging;

import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.web.MessageResponse;
import com.demarket.common.web.PageResponse;
import com.demarket.messaging.MessagingDtos.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/conversations")
@Tag(name = "Messaging")
public class ConversationController {

    private final MessagingService service;

    public ConversationController(MessagingService service) {
        this.service = service;
    }

    /** Starts (or continues) a conversation with the seller of a listing. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationDto start(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody StartConversationRequest request) {
        return service.start(user.getUserId(), request);
    }

    @GetMapping
    public PageResponse<ConversationDto> list(@AuthenticationPrincipal AuthenticatedUser user,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.list(user.getUserId(), page, size);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("count", service.totalUnread(user.getUserId()));
    }

    @GetMapping("/{id}")
    public ConversationDto get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user.getUserId(), id);
    }

    @GetMapping("/{id}/messages")
    public PageResponse<MessageDto> messages(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "30") int size) {
        return service.history(user.getUserId(), id, page, size);
    }

    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageDto send(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                           @Valid @RequestBody SendMessageRequest request) {
        return service.send(user.getUserId(), id, request);
    }

    @PostMapping("/{id}/read")
    public MessageResponse markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        service.markRead(user.getUserId(), id);
        return MessageResponse.of("Conversation marked as read.");
    }

    @PostMapping("/{id}/report")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageResponse report(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
                                  @Valid @RequestBody ReportConversationRequest request) {
        service.report(user.getUserId(), id, request);
        return MessageResponse.of("Thank you. Our moderators will review this conversation.");
    }
}
