package com.example.fitlink.admin.service;

import com.example.fitlink.admin.dto.AdminDtos.*;
import com.example.fitlink.admin.model.Dispute;
import com.example.fitlink.admin.model.DisputeStatus;
import com.example.fitlink.admin.repository.DisputeRepository;
import com.example.fitlink.booking.repository.BookingRepository;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.common.notification.CreditNotifier;
import com.example.fitlink.common.notification.NotificationService;
import com.example.fitlink.membership.model.ClientMembership;
import com.example.fitlink.membership.repository.ClientMembershipRepository;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.rating.model.RatingRules;
import com.example.fitlink.rating.repository.CoachRatingRepository;
import com.example.fitlink.rating.repository.GymRatingRepository;
import com.example.fitlink.rating.repository.PackageRatingRepository;
import com.example.fitlink.schedule.model.ClassRegistration;
import com.example.fitlink.schedule.repository.ClassRegistrationRepository;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.model.User;
import com.example.fitlink.user.model.UserStatus;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.UserRepository;
import com.example.fitlink.user.service.SuspensionCascadeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DisputeServiceImpl implements DisputeService {

    /** US-33b — accumulating this many reports auto-suspends the account pending admin review. */
    private static final int AUTO_SUSPEND_THRESHOLD = 5;

    private final DisputeRepository           disputeRepository;
    private final BookingRepository           bookingRepository;
    private final UserRepository              userRepository;
    private final ClientProfileRepository     clientProfileRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final ClientPackageRepository     clientPackageRepository;
    private final ClientMembershipRepository  clientMembershipRepository;
    private final CoachRatingRepository       coachRatingRepository;
    private final GymRatingRepository         gymRatingRepository;
    private final PackageRatingRepository     packageRatingRepository;
    private final SuspensionCascadeService     suspensionCascadeService;
    private final CreditNotifier              creditNotifier;
    private final NotificationService         notificationService;

    @Override
    @Transactional
    public DisputeResponse raise(RaiseDisputeRequest request) {
        var booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found: " + request.bookingId()));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        requireNoExistingDispute(
                disputeRepository.findByBookingId(booking.getId()), "session");
        requireNotWellRated(coachRatingRepository.findByBookingId(booking.getId())
                .map(r -> r.getStars().intValue()).orElse(null), "session");

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(booking)
                .classRegistration(null)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(booking.getCoach().getUser());

        return toResponse(d);
    }

    @Override
    @Transactional
    public DisputeResponse raiseForClass(Long classRegistrationId, RaiseDisputeRequest request) {
        ClassRegistration reg = classRegistrationRepository.findById(classRegistrationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Class registration not found: " + classRegistrationId));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        requireNoExistingDispute(
                disputeRepository.findByClassRegistrationId(classRegistrationId), "class");
        requireNotWellRated(gymRatingRepository.findByClassRegistrationId(classRegistrationId)
                .map(r -> r.getStars().intValue()).orElse(null), "class");

        Dispute d = disputeRepository.save(Dispute.builder()
                .booking(null)
                .classRegistration(reg)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(reg.getClassSchedule().getGym().getManager());

        return toResponse(d);
    }

    /**
     * A package dispute is a session dispute in every respect that matters.
     *
     * The package was sold by a coach, so the report counts against that
     * coach's account on the same threshold, and the refund — if the admin
     * grants one — is the price the client actually paid for it.
     */
    @Override
    @Transactional
    public DisputeResponse raiseForPackage(Long clientPackageId, RaiseDisputeRequest request) {
        ClientPackage cp = clientPackageRepository.findById(clientPackageId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client package not found: " + clientPackageId));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        requireNoExistingDispute(
                disputeRepository.findByClientPackageId(clientPackageId), "package");
        requireNotWellRated(packageRatingRepository.findByClientPackageId(clientPackageId)
                .map(r -> r.getStars().intValue()).orElse(null), "package");

        Dispute d = disputeRepository.save(Dispute.builder()
                .clientPackage(cp)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(cp.getCoach().getUser());

        return toResponse(d);
    }

    /** The membership counterpart — a gym product, so it counts against the
     *  gym's manager exactly as a class dispute does. */
    @Override
    @Transactional
    public DisputeResponse raiseForMembership(Long clientMembershipId, RaiseDisputeRequest request) {
        ClientMembership cm = clientMembershipRepository.findById(clientMembershipId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Membership not found: " + clientMembershipId));
        var user = userRepository.findById(request.raisedByUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        requireNoExistingDispute(
                disputeRepository.findByClientMembershipId(clientMembershipId), "membership");
        requireNotWellRated(gymRatingRepository.findByClientMembershipId(clientMembershipId)
                .map(r -> r.getStars().intValue()).orElse(null), "membership");

        Dispute d = disputeRepository.save(Dispute.builder()
                .clientMembership(cm)
                .raisedBy(user)
                .reason(request.reason())
                .status(DisputeStatus.OPEN)
                .build());

        incrementReportsAndMaybeAutoSuspend(cm.getGym().getManager());

        return toResponse(d);
    }

    /**
     * One report per thing — checked before every raise.
     *
     * This was always the rule, it just wasn't stated anywhere: each
     * findBy*Id returns an Optional, so a second dispute on the same booking
     * would make that lookup throw for good and take the client's card with
     * it. The package and membership columns are uniquely indexed, which
     * turned the same mistake into a 500 from the driver. Both now surface as
     * an ordinary conflict instead.
     */
    private void requireNoExistingDispute(java.util.Optional<Dispute> existing, String noun) {
        if (existing.isPresent()) {
            throw new ConflictException("A problem has already been reported for this " + noun + ".");
        }
    }

    /**
     * A problem report only makes sense on something that went badly.
     *
     * The client may report before rating at all, or alongside a low rating —
     * but not on something they rated well, which is a contradiction the data
     * should never hold. This lived only in the frontend, where it decided
     * whether to show the button; nothing stopped a direct call from filing a
     * report against a five-star package, so the rule is enforced here now.
     *
     * `stars` is the client's own rating for this thing, or null if unrated.
     */
    private void requireNotWellRated(Integer stars, String noun) {
        if (stars != null && !RatingRules.isLow(stars)) {
            throw new ConflictException(
                    "You rated this " + noun + " " + stars + " stars, so it can't also be reported"
                    + " as a problem. Reports are for ratings of "
                    + RatingRules.LOW_RATING_THRESHOLD + " stars or fewer.");
        }
    }

    /** US-33b — every dispute raised against a coach's booking or a gym's
     *  class counts as one report against that provider's account. Once
     *  already suspended, further reports don't re-trigger anything. */
    private void incrementReportsAndMaybeAutoSuspend(User target) {
        if (target.getStatus() == UserStatus.SUSPENDED) return;
        target.setReportCount(target.getReportCount() + 1);
        if (target.getReportCount() >= AUTO_SUSPEND_THRESHOLD) {
            target.setStatus(UserStatus.SUSPENDED);
            target.setAutoSuspended(true);
            target.setSuspensionReason("Automatically suspended pending admin review after accumulating "
                    + AUTO_SUSPEND_THRESHOLD + " reports.");
            target.setSuspendedUntil(null);
        }
        User saved = userRepository.save(target);
        if (saved.getStatus() == UserStatus.SUSPENDED && Boolean.TRUE.equals(saved.getAutoSuspended())) {
            suspensionCascadeService.cascadeForUser(saved);
        }
    }

    @Override
    @Transactional
    public DisputeResponse resolve(Long disputeId, ResolveDisputeRequest request) {
        Dispute d = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));
        d.setResolutionNotes(request.resolutionNotes());
        d.setRefundIssued(request.refundIssued());
        d.setStatus(DisputeStatus.RESOLVED);
        d.setResolvedAt(LocalDateTime.now());

        notificationService.notify(disputeClientUserId(d), "Dispute resolved",
                "An admin reviewed your report and resolved it."
                        + (Boolean.TRUE.equals(request.refundIssued())
                                ? " A refund was approved — claim it from My Credit." : "")
                        + (request.resolutionNotes() != null && !request.resolutionNotes().isBlank()
                                ? " Notes: " + request.resolutionNotes() : ""));

        return toResponse(disputeRepository.save(d));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisputeResponse> listOpen() {
        return disputeRepository.findByStatus(DisputeStatus.OPEN)
                .stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DisputeResponse getByBookingId(Long bookingId) {
        return disputeRepository.findByBookingId(bookingId)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No dispute found for booking: " + bookingId));
    }

    @Override
    @Transactional
    public DisputeResponse redeem(Long disputeId) {
        Dispute d = disputeRepository.findById(disputeId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispute not found: " + disputeId));

        if (!Boolean.TRUE.equals(d.getRefundIssued())) {
            throw new ConflictException("This dispute has no refund to redeem.");
        }
        if (Boolean.TRUE.equals(d.getRedeemed())) {
            throw new ConflictException("This refund has already been redeemed.");
        }

        // The refund is whatever the client paid for the thing being disputed —
        // the booking's price, the class's, or the price actually paid for the
        // package or membership (which is the promo-adjusted figure, not the
        // list price on the coach package or tier).
        ClientProfile client;
        BigDecimal amount;
        if (d.getBooking() != null) {
            client = d.getBooking().getClient();
            amount = d.getBooking().getPrice();
        } else if (d.getClassRegistration() != null) {
            client = d.getClassRegistration().getClient();
            amount = d.getClassRegistration().getClassSchedule().getPriceEgp();
        } else if (d.getClientPackage() != null) {
            client = d.getClientPackage().getClient();
            amount = d.getClientPackage().getPricePaid();
        } else {
            client = d.getClientMembership().getClient();
            amount = d.getClientMembership().getPricePaid();
        }
        if (amount == null) amount = BigDecimal.ZERO;

        client.setCreditBalance(client.getCreditBalance().add(amount));
        clientProfileRepository.save(client);
        creditNotifier.credited(client.getUser().getId(), amount,
                "your dispute was resolved in your favour");

        d.setRedeemed(true);
        return toResponse(disputeRepository.save(d));
    }

    /** A dispute hangs off exactly one of the four sources. */
    private Long disputeClientUserId(Dispute d) {
        ClientProfile client =
                d.getBooking() != null           ? d.getBooking().getClient()
              : d.getClassRegistration() != null ? d.getClassRegistration().getClient()
              : d.getClientPackage() != null     ? d.getClientPackage().getClient()
              :                                    d.getClientMembership().getClient();
        return client.getUser().getId();
    }

    // ── helper ────────────────────────────────────────────────────────────────

    public DisputeResponse toResponse(Dispute d) {
        return DisputeMapper.toResponse(d);
    }
}
