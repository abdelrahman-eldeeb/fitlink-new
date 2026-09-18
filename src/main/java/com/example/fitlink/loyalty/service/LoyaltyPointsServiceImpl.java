package com.example.fitlink.loyalty.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.common.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-48 — the point values engagement is worth live here, in one place,
 *  so tuning them never touches the booking/schedule packages that report
 *  completions. */
@Service
@RequiredArgsConstructor
public class LoyaltyPointsServiceImpl implements LoyaltyPointsService {

    private static final int POINTS_PER_COMPLETED_BOOKING = 5;
    private static final int POINTS_PER_ATTENDED_CLASS = 5;
    private static final int POINTS_PER_PACKAGE_PURCHASE = 10;
    /** A membership is the bigger, longer commitment of the two, so it earns
     *  more than a package rather than the same flat purchase award. */
    private static final int POINTS_PER_MEMBERSHIP_PURCHASE = 25;

    /** Per scanned gym entry. Deliberately double a session's five: a
     *  membership's whole value is the habit of coming in, so the points follow
     *  the visit rather than the purchase. */
    private static final int POINTS_PER_GYM_ENTRY = 10;

    private final ClientProfileRepository clientProfileRepository;
    private final NotificationService notificationService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Override
    @Transactional
    public void awardForCompletedBooking(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_COMPLETED_BOOKING, "completing a session");
    }

    @Override
    @Transactional
    public void awardForAttendedClass(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_ATTENDED_CLASS, "attending a class");
    }

    @Override
    @Transactional
    public void awardForPackagePurchase(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_PACKAGE_PURCHASE, "buying a package");
    }

    @Override
    @Transactional
    public void awardForMembershipPurchase(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_MEMBERSHIP_PURCHASE, "buying a membership");
    }

    @Override
    @Transactional
    public void awardForGymEntry(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_GYM_ENTRY, "visiting the gym");
    }

    /**
     * §0.2a 4. This was a read-modify-write on the points column, so two awards
     * landing together lost one of them. The addition now happens in the
     * database; the refresh afterwards is what lets the notification below quote
     * a total that is actually true, and stops a later flush writing the stale
     * count back over the update.
     *
     * <p>{@code awardForGymEntry} was also the only one of the five entry points
     * without {@code @Transactional}. Its single caller runs inside a
     * transaction, so it was latent rather than broken — but {@code award} reads
     * {@code client.getUser()}, a lazy association, so the first caller to reach
     * it outside one would have got a LazyInitializationException.
     */
    private void award(Long clientProfileId, int points, String reason) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        // A suspended client earns nothing (owner rule 2026-09-18). Every award
        // above comes through here, so this one line covers scans of sessions,
        // classes, packages, memberships and gym entries alike. The scan itself
        // still stands; only the reward is withheld, and not paid later.
        if (com.example.fitlink.common.util.SuspensionGate.isSuspended(client.getUser())) return;
        clientProfileRepository.addToLoyaltyPoints(clientProfileId, points);
        entityManager.refresh(client);

        notificationService.notify(client.getUser().getId(), "Loyalty points earned",
                "You earned " + points + " loyalty points for " + reason + " — you now have "
                        + client.getLoyaltyPoints() + ". Spend them under Referrals → Redeem Perks.",
                "loyalty.earned", java.util.Map.of("points", String.valueOf(points), "reason", String.valueOf(reason), "total", String.valueOf(client.getLoyaltyPoints())));
    }
}
