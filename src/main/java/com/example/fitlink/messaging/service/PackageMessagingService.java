package com.example.fitlink.messaging.service;

import com.example.fitlink.auth.model.AuthenticatedUser;
import com.example.fitlink.common.exception.BadRequestException;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.exception.TooManyRequestsException;
import com.example.fitlink.common.exception.UnavailableAccountException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.common.notification.NotificationRepository;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.common.util.SuspensionGate;
import com.example.fitlink.common.web.PageParams;
import com.example.fitlink.messaging.dto.MessagingDtos.ConversationResponse;
import com.example.fitlink.messaging.dto.MessagingDtos.MessageResponse;
import com.example.fitlink.messaging.model.PackageConversation;
import com.example.fitlink.messaging.model.PackageMessage;
import com.example.fitlink.messaging.model.SenderRole;
import com.example.fitlink.messaging.repository.PackageConversationRepository;
import com.example.fitlink.messaging.repository.PackageMessageRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.user.model.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Feature 6 — coach ↔ client messaging about one package purchase.
 *
 * <h2>Who is in a conversation</h2>
 * Its client and its coach, decided from the signed-in account on every call
 * and never from the request. Anyone else — another client, another coach, the
 * coach's gym, an admin — gets the same 404 as for an id that does not exist.
 * OwnershipGuard already refuses a stranger's {@code conversationId} before this
 * runs; the checks here stand on their own regardless.
 *
 * <h2>When it can be written to</h2>
 * Derived from the package each time, as every other package entitlement is —
 * see {@link #closedReason}. A conversation is only ever <em>created</em> while
 * it could be written to; once one exists its history stays readable to both
 * people for good, whatever later happens to the package.
 *
 * <h2>Notifications</h2>
 * Each message notifies the other person through the ordinary
 * {@link NotificationService}, in the same transaction as the message, so there
 * is never a message without its notification or the reverse. The notification
 * points at the conversation (ref CONVERSATION + id), which is how the bell
 * opens the right one — never just "Messages" — and how opening the
 * conversation marks its notifications read.
 */
@Service
@RequiredArgsConstructor
public class PackageMessagingService {

    public static final String REF_CONVERSATION = "CONVERSATION";

    static final int DEFAULT_PAGE = 30;
    static final int MAX_PAGE = 100;
    private static final int PREVIEW = 120;

    private final PackageConversationRepository conversationRepository;
    private final PackageMessageRepository messageRepository;
    private final ClientPackageRepository clientPackageRepository;
    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final MessageRateLimiter rateLimiter;
    private final com.example.fitlink.common.realtime.LiveEventHub liveEventHub;

    // ── opening ───────────────────────────────────────────────────────────

    /**
     * The conversation for this package with its current coach, created on
     * first use. Safe to call any number of times, and at once: the insert is
     * ON CONFLICT DO NOTHING against the (package, coach) unique key.
     */
    @Transactional
    public ConversationResponse open(Long clientPackageId, AuthenticatedUser me) {
        ClientPackage pkg = clientPackageRepository.findById(clientPackageId).orElseThrow(this::notFound);
        CoachProfile coach = pkg.getCoach();
        boolean isClient = pkg.getClient() != null && Objects.equals(pkg.getClient().getUser().getId(), me.userId());
        boolean isCoach = coach != null && Objects.equals(coach.getUser().getId(), me.userId());
        if (!isClient && !isCoach) throw notFound();

        var existing = conversationRepository.findForPackageAndCoach(pkg.getId(), coach.getId());
        if (existing.isPresent()) return toResponse(existing.get(), me, null);

        String closed = closedReason(pkg, coach);
        if (closed != null) refuse(closed);

        conversationRepository.insertIfAbsent(pkg.getId(), coach.getId(), pkg.getClient().getId());
        return toResponse(conversationRepository.findForPackageAndCoach(pkg.getId(), coach.getId())
                .orElseThrow(this::notFound), me, null);
    }

    // ── reading ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ConversationResponse> inbox(AuthenticatedUser me, Integer page, Integer size) {
        List<PackageConversation> list = conversationRepository.findInboxOf(
                me.userId(), PageParams.of(page, size).toPageable());
        if (list.isEmpty()) return List.of();

        List<Long> ids = list.stream().map(PackageConversation::getId).toList();
        Map<Long, Long> unread = conversationRepository.unreadCounts(ids, me.userId()).stream()
                .collect(Collectors.toMap(r -> (Long) r[0], r -> (Long) r[1]));
        Map<Long, PackageMessage> last = messageRepository.findAllById(list.stream()
                        .map(PackageConversation::getLastMessageId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(PackageMessage::getId, Function.identity()));

        return list.stream().map(c -> toResponse(c, me,
                        new Summary(unread.getOrDefault(c.getId(), 0L), last.get(c.getLastMessageId()))))
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationResponse get(Long conversationId, AuthenticatedUser me) {
        PackageConversation c = participantView(conversationId, me);
        return toResponse(c, me, null);
    }

    /** Newest first; {@code before} is the oldest message id the caller already
     *  holds, to fetch the page before it. */
    @Transactional(readOnly = true)
    public List<MessageResponse> messages(Long conversationId, Long before, Integer size, AuthenticatedUser me) {
        PackageConversation c = participantView(conversationId, me);
        int n = size == null ? DEFAULT_PAGE : size;
        if (n < 1 || n > MAX_PAGE) throw new BadRequestException("size must be between 1 and " + MAX_PAGE + ".");
        long cursor = before == null ? Long.MAX_VALUE : before;
        return messageRepository.findPage(c.getId(), cursor, PageRequest.of(0, n)).stream()
                .map(m -> toResponse(m, me)).toList();
    }

    // ── writing ───────────────────────────────────────────────────────────

    @Transactional
    public MessageResponse send(Long conversationId, String content, AuthenticatedUser me) {
        if (rateLimiter.isLimited(me.userId())) {
            throw new TooManyRequestsException("You're sending messages too quickly. Wait a moment and try again.");
        }
        PackageConversation c = participantView(conversationId, me);
        SenderRole role = roleOf(c, me);
        String text = normalise(content);

        String closed = closedReason(c.getClientPackage(), c.getCoach());
        if (closed != null) refuse(closed);

        PackageMessage message = messageRepository.saveAndFlush(PackageMessage.builder()
                .conversationId(c.getId())
                .senderUserId(me.userId())
                .senderRole(role)
                .content(text)
                .build());
        conversationRepository.advanceLastMessage(c.getId(), message.getId(), message.getCreatedAt());
        // Replying is reading: everything up to one's own message is seen.
        markReadUpTo(c, role, message.getId(), me);

        boolean fromClient = role == SenderRole.CLIENT;
        Long recipient = fromClient ? c.getCoach().getUser().getId() : c.getClient().getUser().getId();
        String sender = fromClient ? c.getClient().getUser().getFullName() : c.getCoach().getUser().getFullName();
        String packageName = c.getClientPackage().getCoachPackage().getName();
        String preview = preview(text);
        notificationService.notify(recipient,
                "New message from " + sender,
                packageName + ": " + preview,
                "message.received",
                Map.of("sender", String.valueOf(sender), "package", String.valueOf(packageName), "preview", preview),
                REF_CONVERSATION, c.getId());

        // Live push, after commit: the recipient's copy to the recipient, and the
        // sender's own copy to the sender's other devices. Each is the same
        // MessageResponse the history endpoint would give that person.
        liveEventHub.publishAfterCommit(recipient, "message", toResponse(message, recipient));
        MessageResponse mine = toResponse(message, me);
        liveEventHub.publishAfterCommit(me.userId(), "message", mine);
        return mine;
    }

    /** Everything in the conversation up to now is read by the caller, and so
     *  are the caller's notifications about it. */
    @Transactional
    public void markRead(Long conversationId, AuthenticatedUser me) {
        PackageConversation c = participantView(conversationId, me);
        markReadUpTo(c, roleOf(c, me), c.getLastMessageId(), me);
    }

    // ── rules ─────────────────────────────────────────────────────────────

    /**
     * Why this package conversation cannot be written to now, or null when it
     * can. Mirrors the package's own rules rather than adding any:
     * <ul>
     *   <li>the purchase must be paid (only historical cash sales are not);</li>
     *   <li>a "Random" gym package has no real coach until the gym assigns one;</li>
     *   <li>{@code coach} must still be the package's coach — a reassigned
     *       package leaves the old coach's thread read-only;</li>
     *   <li>it must not have ended: expired, or refunded in full (which ends it
     *       by setting expiresAt — RefundClosureService.closePackage), or every
     *       session taken;</li>
     *   <li>and nobody interacts with a suspended account (owner rule
     *       2026-09-19), in either direction.</li>
     * </ul>
     */
    String closedReason(ClientPackage pkg, CoachProfile coach) {
        if (pkg.getPaymentConfirmationStatus() != PaymentConfirmationStatus.CONFIRMED) return "PAYMENT_NOT_CONFIRMED";
        if (Boolean.TRUE.equals(pkg.getCoachAssignmentPending())) return "COACH_BEING_ASSIGNED";
        if (!Objects.equals(pkg.getCoach().getId(), coach.getId())) return "COACH_CHANGED";
        if (pkg.getExpiresAt() != null && !pkg.getExpiresAt().isAfter(LocalDateTime.now())) return "ENDED";
        if (pkg.getSessionsRemaining() != null && pkg.getSessionsRemaining() <= 0) return "USED_UP";
        if (SuspensionGate.isSuspended(coach)) return "COACH_UNAVAILABLE";
        if (SuspensionGate.isSuspended(pkg.getClient().getUser())) return "CLIENT_UNAVAILABLE";
        return null;
    }

    private void refuse(String reason) {
        switch (reason) {
            case "COACH_UNAVAILABLE" -> throw UnavailableAccountException.of(UserRole.COACH);
            case "CLIENT_UNAVAILABLE" -> throw UnavailableAccountException.of(UserRole.CLIENT);
            case "PAYMENT_NOT_CONFIRMED" -> throw new ConflictException(
                    "Messages open once this package's payment is confirmed.");
            case "COACH_BEING_ASSIGNED" -> throw new ConflictException(
                    "Messages open once the gym assigns a coach to this package.");
            case "COACH_CHANGED" -> throw new ConflictException(
                    "This package has a new coach, so this conversation is closed.");
            case "USED_UP" -> throw new ConflictException(
                    "Every session on this package has been used, so this conversation is closed.");
            default -> throw new ConflictException("This package has ended, so this conversation is closed.");
        }
    }

    /** Control characters other than line breaks and tabs (NUL among them,
     *  which Postgres refuses in text — a 500 otherwise), and the bidi
     *  override / isolate marks that can make a message display as something
     *  it doesn't say. */
    private static final java.util.regex.Pattern INVISIBLE =
            java.util.regex.Pattern.compile("[\\p{Cc}&&[^\\n\\t]]|[\\u202A-\\u202E\\u2066-\\u2069]");

    /** Stripped of {@link #INVISIBLE}, trimmed, non-empty and within the column.
     *  Stored as plain text; the app renders it as text, never as HTML. */
    static String normalise(String content) {
        String text = content == null ? "" : INVISIBLE.matcher(content).replaceAll("").strip();
        if (text.isEmpty()) throw new BadRequestException("Write a message first.");
        if (text.length() > PackageMessage.MAX_LENGTH) {
            throw new BadRequestException("A message can be at most " + PackageMessage.MAX_LENGTH + " characters.");
        }
        return text;
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private PackageConversation participantView(Long conversationId, AuthenticatedUser me) {
        PackageConversation c = conversationRepository.findWithParties(conversationId).orElseThrow(this::notFound);
        roleOf(c, me);
        return c;
    }

    /** The caller's side of the conversation; 404 when they are on neither. */
    private SenderRole roleOf(PackageConversation c, AuthenticatedUser me) {
        if (Objects.equals(c.getClient().getUser().getId(), me.userId())) return SenderRole.CLIENT;
        if (Objects.equals(c.getCoach().getUser().getId(), me.userId())) return SenderRole.COACH;
        throw notFound();
    }

    private void markReadUpTo(PackageConversation c, SenderRole role, Long messageId, AuthenticatedUser me) {
        if (messageId != null) {
            if (role == SenderRole.CLIENT) conversationRepository.markReadByClient(c.getId(), messageId);
            else conversationRepository.markReadByCoach(c.getId(), messageId);
        }
        notificationRepository.markReadForRef(me.userId(), REF_CONVERSATION, c.getId());
    }

    private ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Not found.");
    }

    /** One line, cut on a character boundary so an emoji is never halved. */
    static String preview(String text) {
        String flat = text.replaceAll("\\s+", " ");
        if (flat.codePointCount(0, flat.length()) <= PREVIEW) return flat;
        return flat.substring(0, flat.offsetByCodePoints(0, PREVIEW - 1)) + "…";
    }

    /** What the inbox adds to a conversation; null for a single fetch, which
     *  looks both up itself. */
    private record Summary(long unread, PackageMessage last) {}

    private ConversationResponse toResponse(PackageConversation c, AuthenticatedUser me, Summary summary) {
        if (summary == null) {
            long unread = conversationRepository.unreadCounts(List.of(c.getId()), me.userId()).stream()
                    .mapToLong(r -> (Long) r[1]).sum();
            PackageMessage last = c.getLastMessageId() == null ? null
                    : messageRepository.findById(c.getLastMessageId()).orElse(null);
            summary = new Summary(unread, last);
        }
        SenderRole role = roleOf(c, me);
        String closed = closedReason(c.getClientPackage(), c.getCoach());
        PackageMessage last = summary.last();
        return new ConversationResponse(
                c.getId(),
                c.getClientPackage().getId(),
                c.getClientPackage().getCoachPackage().getName(),
                c.getCoach().getId(),
                c.getCoach().getUser().getFullName(),
                c.getClient().getId(),
                c.getClient().getUser().getFullName(),
                role.name(),
                closed == null,
                closed,
                c.getCreatedAt(),
                c.getLastMessageAt(),
                last == null ? null : preview(last.getContent()),
                last == null ? null : Objects.equals(last.getSenderUserId(), me.userId()),
                summary.unread());
    }

    private MessageResponse toResponse(PackageMessage m, AuthenticatedUser me) {
        return toResponse(m, me.userId());
    }

    private MessageResponse toResponse(PackageMessage m, Long viewerUserId) {
        return new MessageResponse(m.getId(), m.getConversationId(), m.getSenderRole().name(),
                Objects.equals(m.getSenderUserId(), viewerUserId), m.getMessageType().name(),
                m.getContent(), m.getCreatedAt());
    }
}
