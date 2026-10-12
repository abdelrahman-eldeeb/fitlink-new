package com.example.fitlink.it;

import com.example.fitlink.booking.dto.BookingDtos.BookingResponse;
import com.example.fitlink.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.fitlink.booking.service.BookingService;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.it.support.IntegrationTestBase;
import com.example.fitlink.pkg.dto.PackageDtos.ClientPackageResponse;
import com.example.fitlink.pkg.dto.PackageDtos.CreateCoachPackageRequest;
import com.example.fitlink.pkg.dto.PackageDtos.PurchasePackageRequest;
import com.example.fitlink.pkg.model.PackageDelivery;
import com.example.fitlink.pkg.service.ClientPackageService;
import com.example.fitlink.pkg.service.CoachPackageService;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a package covers, and who may sell one that covers both.
 *
 * <p>A package used to be online or in person, never both, and a client may
 * hold only one active package per coach. Those two rules together meant
 * somebody who wanted to train in the gym some weeks and over video others
 * simply could not — the second purchase is refused, and rightly so.
 *
 * <p>{@link PackageDelivery#BOTH} is the way out, and it is deliberately
 * limited to independent coaches. For a gym-affiliated coach the in-person half
 * is the gym's business, sold by the gym on the gym's revenue share, and the
 * online half is the coach's own; one package spanning both has no answer to
 * who sold it. The two nested classes below are those two halves — the rule
 * that stays, and the option that is new.
 */
class PackageDeliveryIT extends IntegrationTestBase {

    private static final BigDecimal PRICE = new BigDecimal("900.00");

    @Autowired private CoachPackageService coachPackageService;
    @Autowired private ClientPackageService clientPackageService;
    @Autowired private BookingService bookingService;

    /** The rule as it stands for a coach who belongs to a gym. */
    @Nested
    class GymAffiliatedCoach {

        @Test
        @DisplayName("holding the gym's in-person package blocks buying that coach's online one")
        void inPersonPackageBlocksTheOnlineOne() {
            Long gymId = fixtures.gym();
            Long coachId = fixtures.coach();
            fixtures.affiliate(coachId, gymId);
            Long clientId = fixtures.client();

            // The gym places the in-person package; the coach places their own
            // online one. Both exist and both are on sale.
            Long gymPlaced = inTransaction(() -> coachPackageService.createForGymCoach(
                    gymId, coachId, request("Gym floor", null)).id());
            Long coachPlaced = inTransaction(() -> coachPackageService.create(
                    coachId, request("Over video", "ONLINE")).id());

            inTransaction(() -> clientPackageService.purchase(
                    new PurchasePackageRequest(clientId, gymPlaced, null, false, "VISA")));

            assertThatThrownBy(() -> inTransaction(() -> clientPackageService.purchase(
                    new PurchasePackageRequest(clientId, coachPlaced, null, false, "VISA"))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("already have an active package with this coach");
        }

        @Test
        @DisplayName("and the coach cannot place a both-formats package to get around it")
        void cannotSellABothPackage() {
            Long gymId = fixtures.gym();
            Long coachId = fixtures.coach();
            fixtures.affiliate(coachId, gymId);

            assertThatThrownBy(() -> inTransaction(() -> coachPackageService.create(
                    coachId, request("Everything", "BOTH"))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("only available to independent coaches");
        }
    }

    /** The new option, and the thing it is for. */
    @Nested
    class IndependentCoach {

        @Test
        @DisplayName("a both-formats package pays for an in-person session and an online one")
        void oneCreditPoolCoversEitherFormat() {
            Long coachId = fixtures.coach();
            Long clientId = fixtures.client();
            Long packageId = inTransaction(() -> coachPackageService.create(
                    coachId, request("Train anywhere", "BOTH")).id());

            ClientPackageResponse bought = inTransaction(() -> clientPackageService.purchase(
                    new PurchasePackageRequest(clientId, packageId, null, false, "VISA")));
            assertThat(bought.deliveryMode()).isEqualTo("BOTH");

            Long gymFloor = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));
            Long overVideo = fixtures.slot(coachId, 1, DeliveryMode.ONLINE, LocalTime.of(18, 0));

            BookingResponse inPerson = inTransaction(() -> bookingService.createBooking(
                    bookingOn(clientId, gymFloor, "INDIVIDUAL", bought.id())));
            BookingResponse online = inTransaction(() -> bookingService.createBooking(
                    bookingOn(clientId, overVideo, "ONLINE", bought.id())));

            assertThat(inPerson.clientPackageId()).isEqualTo(bought.id());
            assertThat(online.clientPackageId())
                    .as("the same purchase, spent the other way round")
                    .isEqualTo(bought.id());
            assertThat(inPerson.price()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(online.price()).isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("an online-only package still refuses an in-person session")
        void narrowPackagesAreStillNarrow() {
            Long coachId = fixtures.coach();
            Long clientId = fixtures.client();
            Long packageId = fixtures.coachPackage(coachId, PRICE, PackageDelivery.ONLINE);
            ClientPackageResponse bought = inTransaction(() -> clientPackageService.purchase(
                    new PurchasePackageRequest(clientId, packageId, null, false, "VISA")));

            Long gymFloor = fixtures.slot(coachId, 1, DeliveryMode.IN_PERSON, LocalTime.of(9, 0));

            assertThatThrownBy(() -> inTransaction(() -> bookingService.createBooking(
                    bookingOn(clientId, gymFloor, "INDIVIDUAL", bought.id()))))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("only valid for online sessions");
        }
    }

    /** A time-based package, so nothing here turns on a session tally. 60 days,
     *  so it outlives the fixture slots (day 30) — no package credit on or after
     *  the expiry date. */
    private static CreateCoachPackageRequest request(String name, String deliveryMode) {
        return new CreateCoachPackageRequest(name, "TIME_BASED", null, 60, PRICE,
                deliveryMode, null, false);
    }

    private static CreateBookingRequest bookingOn(Long clientId, Long slotId,
                                                  String sessionType, Long clientPackageId) {
        return new CreateBookingRequest(clientId, slotId, sessionType, BigDecimal.ZERO,
                clientPackageId, null, null, false, false, null);
    }
}
