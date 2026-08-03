# FitLink — Handoff

Written 2026-08-02. Purpose: let a fresh session get productive without re-deriving the codebase.

---

## 1. The setup

| | |
|---|---|
| **Backend** | `/Users/deeebb/IdeaProjects/fitlink`, branch `backend` — Spring Boot 3.4.1, Java 21, Maven |
| **Frontend** | `/Users/deeebb/fitlink--frontend`, branch `frontend` — React 18 + TS + Vite (port 5173), Tailwind |
| **DB** | Postgres on **port 5434**, db `deeebb`, user `postgres` |
| **Schema** | `ddl-auto=validate` — **hand-run SQL only**, no Flyway/Liquibase. Files in `src/main/resources/db/`. Column-level reference: [SCHEMA.md](SCHEMA.md) |
| **Product** | Fitness marketplace (clients / coaches / gyms / admin), Alexandria-only, EGP |

**Build the backend** — the default JDK on PATH is 24 and Lombok dies on it:
```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw -o compile
```
A `TypeTag :: UNKNOWN` error means wrong JDK, not broken code.

**Frontend**: `npx tsc --noEmit` to typecheck. Dev server usually already running on 5173.

---

## 2. Where things stand

**Backend** — phases G–M committed in `a93c07e` (2026-08-01). **18 modified + 8 new files uncommitted** (the 2026-08-02 batch, including this doc).

**Frontend** — committed in `84d3801`. **9 files uncommitted** (same batch).

### Migrations

**All applied, G through O.** Backend boots clean — verified 2026-08-02:
`Started FitlinkApplication in 5.8 seconds` under `ddl-auto=validate`, which also
confirms every entity matches the live schema.

Nothing is pending. If you add a new entity field, write the SQL by hand into
`src/main/resources/db/` and apply it before restarting.

| Phase | What it added |
|---|---|
| G | `coach_ratings.class_registration_id` — class ratings credit the coach |
| H | `class_schedules.coach_assignment_status` — coach accept/reject |
| I | `membership_tiers.coach_profile_id` — coach-specific tiers |
| J | `payment_method` on packages + memberships |
| K | `client_packages.payment_confirmation_status` — cash needs confirming |
| L | same for `client_memberships` |
| M | `notifications` table + `bookings.reminder_sent_at` |
| N | `bookings.payment_method` — decides what a cancellation refunds |
| O | `client_previous_trainers` + `client_training_gyms`; **dropped** the four singular training-background columns from `client_profiles` |

Also on disk: `backfill_late_cancellation_compensation.sql` — **already applied**, credited coaches EGP 350 + 175 for fees charged but never paid out.

---

## 3. Test coverage: effectively zero

- **Backend**: 1 file, `FitlinkApplicationTests.java`, containing a single empty `placeholder()` test that exists so Surefire doesn't fail the build. No Spring context, no DB, no assertions.
- **Frontend**: no test files, no test script in `package.json`.

**Everything has been verified by compiling, typechecking, booting the app against the real dev DB, and driving the UI in a browser — not by tests.** If you want a safety net, this is the single biggest gap. Highest-value first targets: `BookingServiceImpl.createBooking` (7+ interacting rules), `ClientPackageServiceImpl.purchase` (per-coach + per-gym + cash-confirmation), and the refund/penalty paths.

---

## 4. Known bugs and rough edges

**Housekeeping — do this first**
1. **Delete the commented `DROP COLUMN` block at the top of `phase_o_training_background.sql`.** It is already applied, and leaving a destructive statement inside a runnable script is how it got executed ahead of the backfill in the first place (see §7).

**Real defects**
2. **Client-initiated cancellation ignores the payment-method refund rules.** Only `coachCancelBooking` honours VISA→credit / CASH→nothing / PACKAGE→auto-free. `cancelBooking` (client side) runs the older penalty + package-decision path and refunds nothing. If the rule is meant to apply both ways, that's a fix.
3. **Bottom-nav overlap fixed for the client layout only.** Coach, gym and admin detail pages still render under a fixed `z-50` nav, and several suppress their back button — same trap the client layout had. Each layout needs its own `showBack` audit.
4. **No notification inbox outside the client.** Coaches, gyms and admins receive notifications (class assignments, cash payments, penalties) with no bell to read them. Inbox is keyed by `userId`, so `NotificationBell` drops into their layouts unchanged.

**Data / behaviour worth knowing**
5. **Existing data violates one-purchase-per-gym** — client 3 holds two packages *and* a membership at Golds Gym. The rule guards new purchases only; it does not retroactively clean up.
6. **Loyalty balances aren't rescaled.** Points were 20/session and 15/class, now 5/5/10. Anyone who trained earlier keeps the higher total.
7. **`EXTRA_ACTIVE` is unselectable.** Still in the backend enum and accepted by the API, but absent from the BMR multiplier table, so it can't be picked. No rows use it.
8. **7 of 8 classes have no coach assigned**, so the class→coach rating (phase G) is mostly dormant until gyms assign coaches.
9. **Training background is now list-only.** The four singular columns (`previous_coach_profile_id`, `previous_trainer_other`, `trains_at_gym_id`, `trains_at_gym_other`) are **dropped**, and the entity/DTOs/frontend no longer reference them. `client_previous_trainers` and `client_training_gyms` are the sole source. Currently 2 rows each, manually restored — see §7.
10. **A pending cash purchase blocks other purchases at that gym** until confirmed, rejected, or swept after 5 days. By design, but it surprises people.

**Pre-existing, out of scope so far**
11. **No auth middleware at all.** Every endpoint is open; the frontend just stores the user in localStorage and reads `user.id` / `user.role`. This is the biggest pre-launch gap.
12. Paymob and Google Calendar are simulated — no real SDK calls.

---

## 5. Gotchas that will cost you time

- **Unmapped URLs return 500, not 404.** `GlobalExceptionHandler` has a catch-all `@ExceptionHandler(Exception.class)` that swallows Spring's no-handler exception. A 500 on a new endpoint usually just means the running app hasn't reloaded — confirm by curling a deliberately bogus path and seeing the same 500. There is **no devtools**, so the app does not hot-reload; restart it after backend changes.
- **`Booking`'s slot field is `availabilitySlot`** — Lombok builder `.availabilitySlot(...)`, getter `getAvailabilitySlot()`. (Earlier revisions of this doc claimed it was `slot`; that was wrong. Verified 2026-08-03 against `Booking.java:37`.)
- **Hibernate 6**: derived Spring Data methods that traverse a `@ManyToOne` fail. Use explicit `@Query` JPQL. Direct field comparisons work fine.
- **`bookings.availability_slot_id` is uniquely indexed, but only *partially*** — `uq_bookings_slot … WHERE status <> 'CANCELLED'`. A slot holds at most one live booking; cancelling releases it for re-booking. (An earlier version of this doc said the constraint was permanent and that even a cancelled booking poisoned the slot forever — verified false on 2026-08-03.) The `unique = true` on the entity's `@JoinColumn` is only a mapping hint; the DB index is what applies.
- **`coach_ratings` rows have two sources** since phase G: a `booking_id` or a `class_registration_id`, never both (`ck_coach_ratings_one_source`). **Always null-check `getBooking()`.**
- **`CoachProfile.gymRevenueSharePercentage` stores the GYM's cut.** The gym-facing UI edits the *coach's* share and `setSessionShare` inverts it. Don't confuse the directions.
- **Migration ordering matters.** Phases H, K, L and O all backfill *before* adding a NOT NULL / CHECK constraint. Reordering them breaks the migration.
- **Verifying live**: boot a second instance rather than disturbing the user's — `./mvnw -o spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`. A clean boot also proves every entity matches the applied schema.
- The MCP Postgres tool is **read-only**; it cannot apply migrations or clean up test rows.

---

## 6. What was built in this session

Backend + frontend, all compile-clean:

- **Ratings** — class ratings credit the class's coach; one written review per client per coach and per gym (stars stay per-session); review-eligibility endpoint so the UI hides the box instead of silently dropping text.
- **Coach ↔ class** — gyms assign coaches, coaches accept/decline from a new "My Classes" page; declining unassigns and returns the class to the gym.
- **Money** — Visa/Cash on package and membership purchase; cash purchases sit PENDING until the coach/gym confirms, with a 5-day auto-reject sweep; one live purchase per gym; coach-specific membership tiers; per-coach revenue split UI; penalties exempted for prepaid sessions; late-cancellation fees now actually transfer to the coach/gym (and reverse correctly on appeal).
- **Notifications** — real persisted domain replacing a log-only stub, with a bell + unread dot on client Home. Fires for waitlist offers, loyalty points, reschedule responses, 4-hour session reminders, package/membership added, dispute resolutions, and every credit movement.
- **Loyalty** — 5/session, 5/class, 10/purchase, awarded when a purchase becomes usable.
- **Client UX** — BMR reworked with activity multipliers (shared between client and coach views), workouts move from Upcoming to Completed on logging, collapsed-by-default sections app-wide, nav hidden on nested pages with back buttons restored.
- **Coach UX** — slot cancellation (6h notice), sets/reps on templates, browse excludes committed clients, job board searches by specialty and filters by city + gym rating.
- **Training background** — clients can now name multiple past trainers and multiple gyms; shown under About on the coach's view.

Confirmed already supported, no work needed: **multiple certifications and multiple portfolio photos** per coach.

---

## 7. Incident: training-background data loss (2026-08-02)

Recorded because the DB contains a **hand-restored** state that would otherwise look inexplicable.

`phase_o_training_background.sql` shipped with a commented-out
`ALTER TABLE client_profiles DROP COLUMN ...` block at the top, meant as a
"do this later once you're happy" note. During application the **drop ran while
the backfill INSERTs did not**. Net effect: the four singular columns were
destroyed and the two new tables were left empty, so clients 1 and 3 lost their
training background entirely.

The values had been read earlier that day and were restored by hand:

```sql
INSERT INTO client_previous_trainers (client_profile_id, coach_profile_id, other_name) VALUES
  (1, 2, NULL), (3, NULL, 'Ali Kassem');
INSERT INTO client_training_gyms (client_profile_id, gym_id, other_name) VALUES
  (1, 1, NULL), (3, 1, NULL);
```

Current state is correct: 2 rows in each table, old columns gone, backend boots,
and the entity/DTO/frontend layers were updated to stop referencing the dropped
columns. **If any client entered training background between the drop and the
restore, it is unrecoverable** — only those two clients had any at the time.

Lesson for future migrations: never put a destructive statement inside a file
that is meant to be executed as a script, even commented out. Ship it separately.
