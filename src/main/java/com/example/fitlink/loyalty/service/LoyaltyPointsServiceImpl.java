package com.example.fitlink.loyalty.service;

import com.example.fitlink.common.exception.ResourceNotFoundException;
import com.example.fitlink.user.model.ClientProfile;
import com.example.fitlink.user.repository.ClientProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** US-48 — the point values engagement is worth live here, in one place,
 *  so tuning them never touches the booking/schedule packages that report
 *  completions. */
@Service
@RequiredArgsConstructor
public class LoyaltyPointsServiceImpl implements LoyaltyPointsService {

    private static final int POINTS_PER_COMPLETED_BOOKING = 20;
    private static final int POINTS_PER_ATTENDED_CLASS = 15;

    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public void awardForCompletedBooking(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_COMPLETED_BOOKING);
    }

    @Override
    @Transactional
    public void awardForAttendedClass(Long clientProfileId) {
        award(clientProfileId, POINTS_PER_ATTENDED_CLASS);
    }

    private void award(Long clientProfileId, int points) {
        ClientProfile client = clientProfileRepository.findById(clientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Client not found: " + clientProfileId));
        client.setLoyaltyPoints(client.getLoyaltyPoints() + points);
        clientProfileRepository.save(client);
    }
}
