package com.example.fitlink.it;

import com.example.fitlink.auth.repository.AccessLinkRepository;
import com.example.fitlink.inquiry.model.CoachInquiry;
import com.example.fitlink.inquiry.model.InquiryStatus;
import com.example.fitlink.inquiry.repository.CoachInquiryRepository;
import com.example.fitlink.it.support.Fixtures;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.user.repository.ClientProfileRepository;
import com.example.fitlink.user.repository.CoachProfileRepository;
import com.example.fitlink.gym.repository.GymRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The ownership relationships, in front of Postgres.
 *
 * <h2>Why a database test and not a mock</h2>
 * {@link com.example.fitlink.auth.web.OwnershipGuardAffiliatedGymTest} proves
 * the guard asks the right question on the right routes — with the answer
 * stubbed. That is the whole of what a mock can say here, and it is the wrong
 * half to be confident about: these rules <em>are</em> their queries. A join
 * that silently returns zero for every affiliated pair would leave that test
 * green, the six screens still dead, and nothing in the build any the wiser.
 *
 * <p>So each query below is asked about a real row, and asked twice: once
 * about the party it must admit, once about a party it must not. The negative
 * is the half that matters — a rule that admits everybody also passes every
 * positive assertion.
 */
class OwnershipRelationshipIT extends IntegrationTestBase {

    @Autowired private AccessLinkRepository accessLinks;
    @Autowired private CoachInquiryRepository inquiries;
    @Autowired private GymRepository gyms;
    @Autowired private CoachProfileRepository coaches;
    @Autowired private ClientProfileRepository clients;
    @Autowired private Fixtures fixtures;

    private Long managerUserOf(Long gymId) {
        return inTransaction(() -> gyms.findById(gymId).orElseThrow().getManager().getId());
    }

    private Long coachUserOf(Long coachProfileId) {
        return inTransaction(() -> coaches.findById(coachProfileId).orElseThrow().getUser().getId());
    }

    private Long clientUserOf(Long clientProfileId) {
        return inTransaction(() -> clients.findById(clientProfileId).orElseThrow().getUser().getId());
    }

    @Test
    @DisplayName("a coach is affiliated with the gym that employs them, and with no other")
    void affiliationIsSpecific() {
        Long gymId = fixtures.gym();
        Long otherGymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);

        assertThat(accessLinks.coachAffiliatedWithManager(coachId, managerUserOf(gymId)))
                .as("the employing gym's manager").isPositive();
        assertThat(accessLinks.coachAffiliatedWithManager(coachId, managerUserOf(otherGymId)))
                .as("a different gym's manager").isZero();
        assertThat(accessLinks.coachAffiliatedWithManager(coachId, coachUserOf(coachId)))
                .as("the coach themselves — ownsCoachProfile answers that, not this")
                .isZero();
    }

    @Test
    @DisplayName("an independent coach belongs to no gym at all")
    void independentCoachHasNoGym() {
        Long gymId = fixtures.gym();
        Long coachId = fixtures.coach();   // never affiliated

        assertThat(accessLinks.coachAffiliatedWithManager(coachId, managerUserOf(gymId))).isZero();
    }

    @Test
    @DisplayName("a slot belongs to its coach and to the gym that runs their timetable")
    void slotReachesBothParties() {
        Long gymId = fixtures.gym();
        Long otherGymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        Long slotId = fixtures.slot(coachId, 1);

        assertThat(accessLinks.availabilitySlotOwnedBy(slotId, coachUserOf(coachId))).isPositive();
        assertThat(accessLinks.availabilitySlotOwnedBy(slotId, managerUserOf(gymId))).isPositive();
        assertThat(accessLinks.availabilitySlotOwnedBy(slotId, managerUserOf(otherGymId))).isZero();
    }

    @Test
    @DisplayName("an independent coach's slot is theirs alone")
    void independentCoachSlotIsPrivate() {
        Long gymId = fixtures.gym();
        Long coachId = fixtures.coach();
        Long slotId = fixtures.slot(coachId, 1);

        assertThat(accessLinks.availabilitySlotOwnedBy(slotId, coachUserOf(coachId))).isPositive();
        assertThat(accessLinks.availabilitySlotOwnedBy(slotId, managerUserOf(gymId))).isZero();
    }

    @Test
    @DisplayName("a package belongs to its coach and to the gym that sells on their behalf")
    void packageReachesBothParties() {
        Long gymId = fixtures.gym();
        Long otherGymId = fixtures.gym();
        Long coachId = fixtures.coach();
        fixtures.affiliate(coachId, gymId);
        Long packageId = fixtures.coachPackage(coachId, new BigDecimal("500.00"));

        assertThat(accessLinks.coachPackageOwnedBy(packageId, coachUserOf(coachId))).isPositive();
        assertThat(accessLinks.coachPackageOwnedBy(packageId, managerUserOf(gymId))).isPositive();
        assertThat(accessLinks.coachPackageOwnedBy(packageId, managerUserOf(otherGymId))).isZero();
    }

    @Test
    @DisplayName("an inquiry is answered by the client it was sent to, not the coach who sent it")
    void inquiryIsAnsweredByItsRecipient() {
        Long coachId = fixtures.coach();
        Long clientId = fixtures.client();
        Long inquiryId = inTransaction(() -> inquiries.save(CoachInquiry.builder()
                .coach(coaches.findById(coachId).orElseThrow())
                .client(clients.findById(clientId).orElseThrow())
                .message("Would you like to train with me?")
                .status(InquiryStatus.PENDING)
                .build()).getId());

        assertThat(accessLinks.inquiryAnswerableBy(inquiryId, clientUserOf(clientId)))
                .as("the client it was sent to").isPositive();
        assertThat(accessLinks.inquiryAnswerableBy(inquiryId, coachUserOf(coachId)))
                .as("the coach who sent it — answering their own message")
                .isZero();
    }
}
