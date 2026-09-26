package com.example.fitlink.messaging.controller;

import com.example.fitlink.auth.service.SessionOwnership;
import com.example.fitlink.messaging.dto.MessagingDtos.ConversationResponse;
import com.example.fitlink.messaging.dto.MessagingDtos.MessageResponse;
import com.example.fitlink.messaging.dto.MessagingDtos.SendMessageRequest;
import com.example.fitlink.messaging.service.PackageMessagingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Feature 6 — package conversations. No path or body carries who the caller
 * is: every endpoint reads it from the session, and the service decides which
 * side of the conversation that makes them (or refuses with 404).
 */
@RestController
@RequiredArgsConstructor
public class PackageConversationController {

    private final PackageMessagingService messagingService;
    private final SessionOwnership sessionOwnership;

    /** Open (or re-open) the conversation about this package with its coach. */
    @PostMapping("/api/client-packages/{clientPackageId}/conversation")
    public ResponseEntity<ConversationResponse> open(@PathVariable Long clientPackageId) {
        return ResponseEntity.ok(messagingService.open(clientPackageId, sessionOwnership.current()));
    }

    /** The caller's conversations, most recent first. */
    @GetMapping("/api/conversations")
    public ResponseEntity<List<ConversationResponse>> inbox(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(messagingService.inbox(sessionOwnership.current(), page, size));
    }

    @GetMapping("/api/conversations/{conversationId}")
    public ResponseEntity<ConversationResponse> get(@PathVariable Long conversationId) {
        return ResponseEntity.ok(messagingService.get(conversationId, sessionOwnership.current()));
    }

    /** Newest first; pass the oldest id held as {@code before} for older ones. */
    @GetMapping("/api/conversations/{conversationId}/messages")
    public ResponseEntity<List<MessageResponse>> messages(
            @PathVariable Long conversationId,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(messagingService.messages(conversationId, before, size, sessionOwnership.current()));
    }

    @PostMapping("/api/conversations/{conversationId}/messages")
    public ResponseEntity<MessageResponse> send(@PathVariable Long conversationId,
                                                @Valid @RequestBody SendMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(messagingService.send(conversationId, request.content(), sessionOwnership.current()));
    }

    @PatchMapping("/api/conversations/{conversationId}/read")
    public ResponseEntity<Void> markRead(@PathVariable Long conversationId) {
        messagingService.markRead(conversationId, sessionOwnership.current());
        return ResponseEntity.noContent().build();
    }
}
