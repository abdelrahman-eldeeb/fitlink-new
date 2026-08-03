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
    private static final int POINTS_PER_PURCHASE = 10;

    private final ClientProfileRepository clientProfileRepository;
    private final NotificationService notificationService;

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
        award(clientProfileId, POINTS_PER_PURCHASE, "buying a package");
    }

    @Override
    @Transactional
    public void awardForMembershipPurchase(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_PURCHASE, "buying a membership");
    }

    private void award(Long clientProfileId, int points, String reason) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        client.setLoyaltyPoints(client.getLoyaltyPoints() + points);
        clientProfileRepository.save(client);

        notificationService.notify(client.getUser().getId(), "Loyalty points earned",
                "You earned " + points + " loyalty points for " + reason + " — you now have "
                        + client.getLoyaltyPoints() + ". Spend them under Referrals → Redeem Perks.");
    }
}
