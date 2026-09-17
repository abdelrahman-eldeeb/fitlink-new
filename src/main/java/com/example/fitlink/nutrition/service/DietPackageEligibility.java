package com.example.fitlink.nutrition.service;

import com.example.fitlink.certification.service.NutritionEligibility;
import com.example.fitlink.common.exception.ConflictException;
import com.example.fitlink.common.model.PaymentConfirmationStatus;
import com.example.fitlink.pkg.model.ClientPackage;
import com.example.fitlink.pkg.model.PackageType;
import com.example.fitlink.pkg.repository.ClientPackageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/**
 * Which package, if any, lets this client ask their coach for a diet plan or a
 * grocery list on a given day — and when none does, the reason worth showing
 * them.
 *
 * <p>One component for both because it is one entitlement: a grocery list is
 * the shopping half of a diet plan, sold by the same {@code includesDietPlan}
 * package and gated by the same nutrition certificate. Only the wording of two
 * messages differs, which is what {@link Ask} carries.
 *
 * <p>The filters run as a cascade rather than one predicate so the failure can
 * be named. "You have no package that includes a diet plan", "your coach hasn't
 * confirmed your cash yet" and "your package has run out" are three different
 * situations with three different things for the client to do about them, and
 * collapsing them into a greyed-out button tells them none of that.
 */
@Component
@RequiredArgsConstructor
public class DietPackageEligibility {

    private final ClientPackageRepository clientPackageRepository;
    private final NutritionEligibility nutritionEligibility;

    /**
     * Which of the two nutrition deliverables is being asked for. Affects
     * nothing but the wording: the client who has no package needs to be told
     * what they can still do on their own, and "log your own food" is no use
     * to someone looking at a shopping list.
     */
    public enum Ask {
        DIET_PLAN("a plan", "You can still log your own food for any day."),
        GROCERY_LIST("a grocery list", "You can still write your own grocery list for any day.");

        private final String noun;
        private final String selfServeHint;

        Ask(String noun, String selfServeHint) {
            this.noun = noun;
            this.selfServeHint = selfServeHint;
        }
    }

    /**
     * Why asking isn't on offer, as a code a client screen translates. The
     * English {@code reason} travels alongside it: the write paths throw it, and
     * a screen that doesn't know a code shows it instead.
     */
    public enum Blocked {
        PAST_DAY, NOT_YOURS, NO_DIET_PACKAGE, PACKAGE_WITHOUT_DIET, CLIENT_WITHOUT_YOUR_PACKAGE,
        PAYMENT_PENDING, COACH_BEING_ASSIGNED, RUN_OUT, COACH_NOT_CLEARED,
        /** Day-level, set by the day screens rather than here: the day already has one. */
        ALREADY_HAS_ONE,
        /** Day-level: a request for the day is already outstanding. */
        ALREADY_ASKED
    }

    /** @param pkg the package to draw on, or null — in which case {@code blocked}
     *             and {@code reason} say why the client can't ask for it that day. */
    public record Result(ClientPackage pkg, Blocked blocked, String reason) {
        public boolean eligible() {
            return pkg != null;
        }
    }

    @Transactional(readOnly = true)
    public Result evaluate(Long clientProfileId, LocalDate planDate) {
        return evaluate(clientProfileId, planDate, null, Ask.DIET_PLAN);
    }

    /**
     * @param coachProfileId when set, only packages sold by that coach count.
     *                       The coach's own write path needs this: a client
     *                       holding diet-plan packages with two coaches must
     *                       not let one of them write against the other's.
     */
    @Transactional(readOnly = true)
    public Result evaluate(Long clientProfileId, LocalDate planDate, Long coachProfileId) {
        return evaluate(clientProfileId, planDate, coachProfileId, Ask.DIET_PLAN);
    }

    /** @param ask which deliverable the client is after — see {@link Ask}. */
    @Transactional(readOnly = true)
    public Result evaluate(Long clientProfileId, LocalDate planDate, Long coachProfileId, Ask ask) {
        return evaluate(clientProfileId, planDate, coachProfileId, null, ask);
    }

    /**
     * @param clientPackageId when set, only this exact purchase counts.
     *
     * <p>This is what lets the client ask from a named package rather than
     * whichever one the server would have picked. It matters because packages
     * are sold by different coaches: a client holding diet-plan packages with
     * two of them, tapping "request" on the second card, means the second
     * coach — and the longest-lived-first default would quietly route it to
     * the first.
     */
    @Transactional(readOnly = true)
    public Result evaluate(Long clientProfileId, LocalDate planDate, Long coachProfileId,
                           Long clientPackageId, Ask ask) {
        // Asking for a day that has already gone is asking for nothing: there
        // is no eating — or shopping — left to do on it.
        if (planDate.isBefore(LocalDate.now())) {
            return new Result(null, Blocked.PAST_DAY, "You can only ask for " + ask.noun
                    + " for today or a day still to come.");
        }

        List<ClientPackage> owned = clientPackageRepository.findByClientId(clientProfileId).stream()
                .filter(p -> clientPackageId == null || p.getId().equals(clientPackageId))
                .toList();
        // Named a package that isn't theirs. Said separately from "doesn't
        // include a diet plan" because the client is looking at a card that
        // shouldn't have offered them the button at all.
        if (clientPackageId != null && owned.isEmpty()) {
            return new Result(null, Blocked.NOT_YOURS, "That package isn't one of yours.");
        }

        List<ClientPackage> withDietPlan = owned.stream()
                .filter(p -> Boolean.TRUE.equals(p.getCoachPackage().getIncludesDietPlan()))
                .filter(p -> coachProfileId == null || p.getCoach().getId().equals(coachProfileId))
                .toList();
        if (withDietPlan.isEmpty()) {
            if (coachProfileId != null) {
                return new Result(null, Blocked.CLIENT_WITHOUT_YOUR_PACKAGE,
                        "This client doesn't hold a package from you that includes a diet plan.");
            }
            return clientPackageId != null
                    ? new Result(null, Blocked.PACKAGE_WITHOUT_DIET, "That package doesn't include a diet plan.")
                    : new Result(null, Blocked.NO_DIET_PACKAGE,
                            "None of your packages include a diet plan. " + ask.selfServeHint);
        }

        List<ClientPackage> paid = withDietPlan.stream()
                .filter(p -> p.getPaymentConfirmationStatus() == PaymentConfirmationStatus.CONFIRMED)
                .toList();
        if (paid.isEmpty()) {
            return new Result(null, Blocked.PAYMENT_PENDING, "Your diet-plan package is waiting on payment confirmation.");
        }

        List<ClientPackage> assigned = paid.stream()
                .filter(p -> !Boolean.TRUE.equals(p.getCoachAssignmentPending()))
                .toList();
        if (assigned.isEmpty()) {
            return new Result(null, Blocked.COACH_BEING_ASSIGNED, "Your gym is still assigning your coach for this package.");
        }

        // Longest-lived first, so a client holding two eligible packages spends
        // the one that would otherwise be hardest to use up.
        List<ClientPackage> alive = assigned.stream()
                .filter(p -> coversDay(p, planDate))
                .sorted(Comparator.comparing(
                        (ClientPackage p) -> p.getExpiresAt() == null ? LocalDateTime.MAX : p.getExpiresAt())
                        .reversed())
                .toList();
        if (alive.isEmpty()) {
            return new Result(null, Blocked.RUN_OUT, "Your diet-plan package has run out.");
        }

        ClientPackage pkg = alive.get(0);
        // Re-checked here and not only at package-creation time: a certificate
        // can be revoked while a package is still live, and a coach who is no
        // longer cleared must not be handed a request they can't answer.
        if (!nutritionEligibility.canApplyDietPlans(pkg.getCoach().getId())) {
            return new Result(null, Blocked.COACH_NOT_CLEARED, "Your coach isn't cleared to write diet plans at the moment.");
        }
        return new Result(pkg, null, null);
    }

    /** Throws the reason rather than returning it — for the write paths, where
     *  there is nothing to render and the client just needs to be told. */
    @Transactional(readOnly = true)
    public ClientPackage require(Long clientProfileId, LocalDate planDate) {
        return require(clientProfileId, planDate, null, Ask.DIET_PLAN);
    }

    @Transactional(readOnly = true)
    public ClientPackage require(Long clientProfileId, LocalDate planDate, Long coachProfileId) {
        return require(clientProfileId, planDate, coachProfileId, Ask.DIET_PLAN);
    }

    @Transactional(readOnly = true)
    public ClientPackage require(Long clientProfileId, LocalDate planDate, Long coachProfileId, Ask ask) {
        return require(clientProfileId, planDate, coachProfileId, null, ask);
    }

    @Transactional(readOnly = true)
    public ClientPackage require(Long clientProfileId, LocalDate planDate, Long coachProfileId,
                                 Long clientPackageId, Ask ask) {
        Result result = evaluate(clientProfileId, planDate, coachProfileId, clientPackageId, ask);
        if (!result.eligible()) throw new ConflictException(result.reason());
        return result.pkg();
    }

    /**
     * Whether the package still stretches to that day.
     *
     * <p>A session package is bounded by credits and not by the calendar, so
     * any future day is fair game while credits remain. A time-based one is the
     * opposite: the day itself has to fall inside the window.
     *
     * <p>Note that a diet plan spends neither — it rides along with the package
     * rather than costing a session, which is what "per day until the package
     * runs out" means. The count only decides whether the package is still alive.
     */
    private boolean coversDay(ClientPackage p, LocalDate planDate) {
        if (p.getCoachPackage().getPackageType() == PackageType.SESSION_COUNT) {
            return p.getSessionsRemaining() != null && p.getSessionsRemaining() > 0;
        }
        return p.getExpiresAt() != null && !planDate.isAfter(p.getExpiresAt().toLocalDate());
    }
}
