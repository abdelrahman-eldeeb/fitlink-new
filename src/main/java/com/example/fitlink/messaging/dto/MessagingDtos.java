package com.example.fitlink.messaging.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public final class MessagingDtos {

    private MessagingDtos() {}

    /** Only the text. Who sends it, and to whom, is the server's to decide:
     *  any senderId / clientId / coachId / packageId in the body is ignored. */
    public record SendMessageRequest(@NotNull(message = "Write a message first.") String content) {}

    /**
     * One conversation, as the caller sees it.
     *
     * @param myRole        "CLIENT" | "COACH" — which side the caller is on.
     * @param canSend       whether a message may be sent now; history stays
     *                      readable either way.
     * @param closedReason  why not, when canSend is false: PAYMENT_NOT_CONFIRMED,
     *                      COACH_BEING_ASSIGNED, COACH_CHANGED, ENDED (expired
     *                      or refunded in full), USED_UP, COACH_UNAVAILABLE,
     *                      CLIENT_UNAVAILABLE. The app translates it.
     * @param unreadCount   the other side's messages the caller has not read.
     */
    public record ConversationResponse(
            Long id,
            Long clientPackageId,
            String packageName,
            Long coachProfileId,
            String coachName,
            Long clientProfileId,
            String clientName,
            String myRole,
            Boolean canSend,
            String closedReason,
            LocalDateTime createdAt,
            LocalDateTime lastMessageAt,
            String lastMessagePreview,
            Boolean lastMessageMine,
            Long unreadCount) {}

    /** @param mine whether the caller wrote it — the only sender detail a
     *              two-person thread needs, so no user id leaves the server. */
    public record MessageResponse(
            Long id,
            Long conversationId,
            String senderRole,
            Boolean mine,
            String messageType,
            String content,
            LocalDateTime createdAt) {}
}
