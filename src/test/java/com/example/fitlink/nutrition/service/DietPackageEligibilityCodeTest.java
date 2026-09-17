package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.CoachPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import com.example.fitlink.user.model.CoachProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Every refusal names itself as a code, so a client screen can say it in Arabic.
 *
 * <p>Found in the browser on 2026-09-14: the Diet and Grocery screens showed
 * "None of your packages include a diet plan." to an Arabic-mode client, because
 * the only thing the day response carried was this class's English sentence.
 * The code is what the screen translates now; the sentence stays alongside it,
 * unchanged, as the fallback and as what the write paths throw.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DietPackageEligibilityCodeTest {

    private static final Long CLIENT = 2L;

    @Mock private ClientPackageRepository clientPackageRepository;
    @Mock private NutritionEligibility nutritionEligibility;
    @InjectMocks private DietPackageEligibility eligibility;

    @BeforeEach
    void coachIsCleared() {
        when(nutritionEligibility.canApplyDietPlans(any())).thenReturn(true);
    }

    private static ClientPackage sessionPackage(boolean includesDietPlan, int sessionsLeft) {
        return ClientPackage.builder().id(5L)
                .coach(CoachProfile.builder().id(1L).build())
                .coachPackage(CoachPackage.builder()
                        .packageType(PackageType.SESSION_COUNT)
                        .includesDietPlan(includesDietPlan).build())
                .sessionsRemaining(sessionsLeft)
                .paymentConfirmationStatus(PaymentConfirmationStatus.CONFIRMED)
                .coachAssignmentPending(false)
                .build();
    }

    private void holds(ClientPackage... packages) {
        when(clientPackageRepository.findByClientId(CLIENT)).thenReturn(List.of(packages));
    }

    @Test
    @DisplayName("a day already gone is PAST_DAY")
    void pastDay() {
        holds(sessionPackage(true, 3));

        var result = eligibility.evaluate(CLIENT, LocalDate.now().minusDays(1), null,
                DietPackageEligibility.Ask.GROCERY_LIST);

        assertThat(result.blocked()).isEqualTo(DietPackageEligibility.Blocked.PAST_DAY);
        assertThat(result.reason()).contains("a grocery list");
    }

    @Test
    @DisplayName("no package with a diet plan is NO_DIET_PACKAGE, and the English still carries the self-serve hint")
    void noDietPackage() {
        holds(sessionPackage(false, 3));

        var result = eligibility.evaluate(CLIENT, LocalDate.now());

        assertThat(result.blocked()).isEqualTo(DietPackageEligibility.Blocked.NO_DIET_PACKAGE);
        assertThat(result.reason()).startsWith("None of your packages include a diet plan.")
                .contains("log your own food");
    }

    @Test
    @DisplayName("a diet-plan package with no sessions left is RUN_OUT")
    void runOut() {
        holds(sessionPackage(true, 0));

        assertThat(eligibility.evaluate(CLIENT, LocalDate.now()).blocked())
                .isEqualTo(DietPackageEligibility.Blocked.RUN_OUT);
    }

    @Test
    @DisplayName("a coach no longer cleared for nutrition is COACH_NOT_CLEARED")
    void coachNotCleared() {
        holds(sessionPackage(true, 3));
        when(nutritionEligibility.canApplyDietPlans(1L)).thenReturn(false);

        assertThat(eligibility.evaluate(CLIENT, LocalDate.now()).blocked())
                .isEqualTo(DietPackageEligibility.Blocked.COACH_NOT_CLEARED);
    }

    @Test
    @DisplayName("an eligible day carries no code, and the write path still throws the English sentence")
    void eligibleHasNoCodeAndWritesStillThrowEnglish() {
        holds(sessionPackage(true, 3));
        var result = eligibility.evaluate(CLIENT, LocalDate.now());
        assertThat(result.eligible()).isTrue();
        assertThat(result.blocked()).isNull();

        holds(sessionPackage(false, 3));
        assertThatThrownBy(() -> eligibility.require(CLIENT, LocalDate.now()))
                .isInstanceOf(ConflictException.class)
                .hasMessageStartingWith("None of your packages include a diet plan.");
    }
}
