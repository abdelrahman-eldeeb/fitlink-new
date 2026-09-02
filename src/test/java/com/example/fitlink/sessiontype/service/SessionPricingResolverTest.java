package com.example.fitlink.sessiontype.service;

import com.example.fitlink.gym.model.Gym;
import com.example.fitlink.sessiontype.model.CoachSessionPricing;
import com.example.fitlink.sessiontype.model.GymSessionPricing;
import com.example.fitlink.sessiontype.model.SessionCategory;
import com.example.fitlink.sessiontype.model.SessionType;
import com.example.fitlink.sessiontype.repository.CoachSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.GymSessionPricingRepository;
import com.example.fitlink.sessiontype.repository.SessionTypeRepository;
import com.example.fitlink.user.model.CoachProfile;
import com.example.fitlink.workinghours.model.DeliveryMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a coach charges, and the fallback nobody had tested.
 *
 * <p>HANDOFF §0.2a 10. This class had no tests, which mattered more after §6u
 * than before it: the price of a booking used to arrive in the request body and
 * now comes from here. Every session anybody books is priced by
 * {@link SessionPricingResolver#resolve}, and a wrong answer is money — too low
 * and the coach is underpaid, null and the booking is refused outright.
 *
 * <p>The fallback is the part worth pinning. A gym-affiliated coach does not set
 * their own individual price; the gym sets a blanket one. Without the fallback
 * such a coach looks unpriced and cannot be booked at all, which is a coach with
 * an empty calendar and no explanation anywhere in the UI.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SessionPricingResolverTest {

    private static final long TYPE_ID = 7L;

    @Mock private SessionTypeRepository sessionTypeRepository;
    @Mock private CoachSessionPricingRepository coachSessionPricingRepository;
    @Mock private GymSessionPricingRepository gymSessionPricingRepository;
    @InjectMocks private SessionPricingResolver resolver;

    private Gym gym(long id) {
        return Gym.builder().id(id).build();
    }

    private CoachProfile coach(long id, Gym affiliatedGym) {
        return CoachProfile.builder().id(id).affiliatedGym(affiliatedGym).build();
    }

    private void coachCharges(long coachId, String price) {
        when(coachSessionPricingRepository.findByCoachIdAndSessionTypeId(coachId, TYPE_ID))
                .thenReturn(Optional.of(CoachSessionPricing.builder()
                        .priceEgp(new BigDecimal(price)).build()));
    }

    private void gymCharges(long gymId, String price) {
        when(gymSessionPricingRepository.findByGymIdAndSessionTypeId(gymId, TYPE_ID))
                .thenReturn(Optional.of(GymSessionPricing.builder()
                        .priceEgp(new BigDecimal(price)).build()));
    }

    @Nested
    @DisplayName("resolving a price")
    class Resolving {

        @Test
        @DisplayName("a coach's own price wins")
        void ownPriceWins() {
            CoachProfile coach = coach(1L, null);
            coachCharges(1L, "500.00");

            assertThat(resolver.resolve(coach, TYPE_ID)).isEqualByComparingTo("500.00");
        }

        @Test
        @DisplayName("an affiliated coach with no price of their own falls back to the gym's")
        void gymFallbackApplies() {
            CoachProfile coach = coach(1L, gym(9L));
            when(coachSessionPricingRepository.findByCoachIdAndSessionTypeId(1L, TYPE_ID))
                    .thenReturn(Optional.empty());
            gymCharges(9L, "350.00");

            assertThat(resolver.resolve(coach, TYPE_ID))
                    .as("without this the coach is unbookable and nothing in the UI says why")
                    .isEqualByComparingTo("350.00");
        }

        @Test
        @DisplayName("the coach's own price beats the gym's, and the gym is not even consulted")
        void ownPriceShortCircuitsTheGym() {
            CoachProfile coach = coach(1L, gym(9L));
            coachCharges(1L, "500.00");
            gymCharges(9L, "350.00");

            assertThat(resolver.resolve(coach, TYPE_ID)).isEqualByComparingTo("500.00");
            verify(gymSessionPricingRepository, never()).findByGymIdAndSessionTypeId(9L, TYPE_ID);
        }

        @Test
        @DisplayName("an independent coach with no price has none — there is no gym to fall back to")
        void independentUnpricedIsNull() {
            CoachProfile coach = coach(1L, null);
            when(coachSessionPricingRepository.findByCoachIdAndSessionTypeId(1L, TYPE_ID))
                    .thenReturn(Optional.empty());

            assertThat(resolver.resolve(coach, TYPE_ID))
                    .as("null, and BookingServiceImpl turns that into a refusal rather than a free session")
                    .isNull();
        }

        @Test
        @DisplayName("an affiliated coach is unpriced when neither they nor their gym has set one")
        void neitherSideHasAPrice() {
            CoachProfile coach = coach(1L, gym(9L));
            when(coachSessionPricingRepository.findByCoachIdAndSessionTypeId(1L, TYPE_ID))
                    .thenReturn(Optional.empty());
            when(gymSessionPricingRepository.findByGymIdAndSessionTypeId(9L, TYPE_ID))
                    .thenReturn(Optional.empty());

            assertThat(resolver.resolve(coach, TYPE_ID)).isNull();
        }

        /**
         * The guard that stops a missing SessionType catalogue row turning into a
         * repository call with a null id. It matters because
         * {@code sessionTypeIdFor} returns null when the row is absent, and its
         * result is fed straight back in here.
         */
        @Test
        @DisplayName("a null session type resolves to no price rather than exploding")
        void nullSessionTypeIsNoPrice() {
            assertThat(resolver.resolve(coach(1L, gym(9L)), null)).isNull();
            verify(coachSessionPricingRepository, never()).findByCoachIdAndSessionTypeId(1L, null);
        }
    }

    @Nested
    @DisplayName("finding the session type for a delivery mode")
    class TypeLookup {

        private void catalogueHas(String namePart, Long id) {
            when(sessionTypeRepository.findFirstByCategoryAndNameContainingIgnoreCase(
                    SessionCategory.COACH, namePart))
                    .thenReturn(Optional.of(SessionType.builder().id(id).build()));
        }

        @Test
        @DisplayName("in-person and online are separately priced products")
        void modesAreDistinctTypes() {
            catalogueHas("individual", 1L);
            catalogueHas("online", 2L);

            assertThat(resolver.sessionTypeIdFor(DeliveryMode.IN_PERSON)).isEqualTo(1L);
            assertThat(resolver.sessionTypeIdFor(DeliveryMode.ONLINE)).isEqualTo(2L);
        }

        @Test
        @DisplayName("a missing catalogue row is null, not an exception")
        void missingTypeIsNull() {
            when(sessionTypeRepository.findFirstByCategoryAndNameContainingIgnoreCase(
                    SessionCategory.COACH, "individual")).thenReturn(Optional.empty());

            assertThat(resolver.sessionTypeIdFor(DeliveryMode.IN_PERSON)).isNull();
        }
    }

    @Nested
    @DisplayName("isPricedFor")
    class Priced {

        @Test
        @DisplayName("true only when a price actually resolves")
        void reflectsResolution() {
            when(sessionTypeRepository.findFirstByCategoryAndNameContainingIgnoreCase(
                    SessionCategory.COACH, "individual"))
                    .thenReturn(Optional.of(SessionType.builder().id(TYPE_ID).build()));

            CoachProfile priced = coach(1L, null);
            coachCharges(1L, "500.00");
            assertThat(resolver.isPricedFor(priced, DeliveryMode.IN_PERSON)).isTrue();

            CoachProfile unpriced = coach(2L, null);
            when(coachSessionPricingRepository.findByCoachIdAndSessionTypeId(2L, TYPE_ID))
                    .thenReturn(Optional.empty());
            assertThat(resolver.isPricedFor(unpriced, DeliveryMode.IN_PERSON)).isFalse();
        }
    }
}
