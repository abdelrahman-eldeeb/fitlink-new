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

    /**
     * The values, configurable (brief §36: "a configurable mechanism rather than
     * a permanent value"). Defaults are the values the app has always used:
     * 5 per session or class, 10 on a package's first scan, 25 on a
     * membership's first entry, 10 per membership entry — a membership's value
     * is the habit of coming in, so the points follow the visit.
     */
    @org.springframework.beans.factory.annotation.Value("${fitlink.loyalty.points.session:5}")
    private int pointsPerSession = 5;
    @org.springframework.beans.factory.annotation.Value("${fitlink.loyalty.points.class:5}")
    private int pointsPerClass = 5;
    @org.springframework.beans.factory.annotation.Value("${fitlink.loyalty.points.package-purchase:10}")
    private int pointsPerPackagePurchase = 10;
    @org.springframework.beans.factory.annotation.Value("${fitlink.loyalty.points.membership-purchase:25}")
    private int pointsPerMembershipPurchase = 25;
    @org.springframework.beans.factory.annotation.Value("${fitlink.loyalty.points.gym-entry:10}")
    private int pointsPerGymEntry = 10;

    private final ClientProfileRepository clientProfileRepository;
    private final NotificationService notificationService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Override
    @Transactional
    public int awardForCompletedBooking(Long clientProfileId) {
        return award(clientProfileId, pointsPerSession, "completing a session");
    }

    @Override
    @Transactional
    public int awardForAttendedClass(Long clientProfileId) {
        return award(clientProfileId, pointsPerClass, "attending a class");
    }

    @Override
    @Transactional
    public int awardForPackagePurchase(Long clientProfileId) {
        return award(clientProfileId, pointsPerPackagePurchase, "buying a package");
    }

    @Override
    @Transactional
    public int awardForMembershipPurchase(Long clientProfileId) {
        return award(clientProfileId, pointsPerMembershipPurchase, "buying a membership");
    }

    @Override
    @Transactional
    public int awardForGymEntry(Long clientProfileId) {
        return award(clientProfileId, pointsPerGymEntry, "visiting the gym");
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
    private int award(Long clientProfileId, int points, String reason) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        // A suspended client earns nothing (owner rule 2026-09-18). Every award
        // above comes through here, so this one line covers scans of sessions,
        // classes, packages, memberships and gym entries alike. The scan itself
        // still stands; only the reward is withheld, and not paid later.
        if (points <= 0 || com.example.fitlink.common.util.SuspensionGate.isSuspended(client.getUser())) return 0;
        clientProfileRepository.addToLoyaltyPoints(clientProfileId, points);
        entityManager.refresh(client);

        notificationService.notify(client.getUser().getId(), "Loyalty points earned",
                "You earned " + points + " loyalty points for " + reason + " — you now have "
                        + client.getLoyaltyPoints() + ". Spend them under Referrals → Redeem Perks.",
                "loyalty.earned", java.util.Map.of("points", String.valueOf(points), "reason", String.valueOf(reason), "total", String.valueOf(client.getLoyaltyPoints())));
        return points;
    }
}
