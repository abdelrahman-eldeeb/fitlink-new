# FitLink — Product Requirements Matrix (Agent 3, Product Owner)

Date 2026-09-18. Read-only audit of backend `/Users/deeebb/IdeaProjects/fitlink` (branch `backend`, 8e8af1b) and frontend `/Users/deeebb/fitlink--frontend` (a6972fa). No tests run, no DB touched. Evidence is file:line from reading the code. Paths are short: `BE/` = `src/main/java/com/example/fitlink/`, `FE/` = `fitlink--frontend/src/`, `IT/` = `src/test/java/com/example/fitlink/it/`.

Baseline: `REQUIREMENTS_BASELINE.md`. Recorded owner decisions come from HANDOFF.md §0.00/§0.0/§6n/§6o and the memory notes (`project_fitlink_decisions`, `_qr_settlement`, `_earnings_credited`, `_escrow_refunds`, `_health_steps`).

Status key: IMPLEMENTED / PARTIAL / MISSING / DIFFERENT (code follows a recorded owner decision that differs from the brief) / UNCLEAR.
Lead-verified items I cite without re-deriving are marked **[Lead-verified]**.

---

## Business-rule numbers, checked in code

| Rule (brief) | Code | Value in code | Verdict |
|---|---|---|---|
| Free cancel >2h, 50% fee inside 2h | `BE/common/util/CancellationWindow.java:13` PENALTY_WINDOW_HOURS=2; `BE/penalty/service/PenaltyServiceImpl.java:47` PENALTY_RATE=0.50 | 2h / 50% | Numbers right. **Flow broken:** a client cancel never refunds the prepaid VISA/CREDIT price (`BookingServiceImpl.java:427-459`) [Lead-verified]. A client class cancel reverses escrow and **never credits the client** (`ClassRegistrationServiceImpl.java:237-258`, no `moveClient`) (PO-002) |
| Unpaid fee blocks new bookings | `BookingServiceImpl.java:88`, `ClassRegistrationServiceImpl.java:77` `hasUnpaidBalance` | balance<0 | IMPLEMENTED for sessions and classes. Package/membership purchases **not** gated (grep: no `hasUnpaidBalance` in `ClientPackageServiceImpl`/`ClientMembershipServiceImpl`) |
| Package cancel <4h, coach decides | `CancellationWindow.java:23` PACKAGE_WINDOW_HOURS=4; `PackageCancellationServiceImpl.java:34` | 4h | IMPLEMENTED. en copy says "within 2 hours" (`FE/locales/en/translation.json:1440`): wrong text (PO-014) |
| Max 2 reschedules | `BE/reschedule/service/RescheduleServiceImpl.java:65,81` MAX_RESCHEDULES=2 (only APPROVED count) | 2 | IMPLEMENTED; not tested. Proposals are also refused inside 2h (`:72`), which the brief does not state |
| Waitlist offer 30 min, then next client | `BE/waitlist/service/WaitlistServiceImpl.java:44,50-62` | 30 min | **PARTIAL, different shape:** every waiting client is offered at once and the first to confirm wins; expiry (`WaitlistExpiryScheduler.java:27-40`) marks all EXPIRED and **never re-offers**. No owner decision recorded (PO-008) |
| Reminder 4h before | `BE/booking/service/BookingReminderScheduler.java:29,44` | 4h | PARTIAL: 1:1 sessions only (no class reminder), in-app row only (no push/SMS/email) |
| One session same coach per day | `BookingServiceImpl.java:125-137` | 1/day | PARTIAL: package- and membership-paid bookings are **exempt** (`:129`) |
| One membership-covered session per day | none. `Booking.java:105-107` comment says "capped at one such booking per day", but the code exempts it | **no cap** | MISSING/contradictory (PO-004) |
| One active package per coach | `ClientPackageServiceImpl.java:69,356`; `IT/DuplicatePurchaseConcurrencyIT.onePackagePerCoach` | 1 | IMPLEMENTED + tested. There is also an extra rule, one package-or-membership per gym (`:77,366`), which the brief does not have (§6o treats it as a product rule) |
| 15% welcome discount, 30 days | `BE/referral/service/ReferralServiceImpl.java:32-33,70-78` | 15% / 30d, single-use, CLIENT scope | IMPLEMENTED; not tested |
| Referral points 50 | `ReferralServiceImpl.java:31,62` | 50 on signup | IMPLEMENTED; not tested. No email verification, so the points can be farmed with self-referrals |
| Points 25/10/10/5/5/50 | `BE/loyalty/service/LoyaltyPointsServiceImpl.java:18-28`; call sites `BE/qr/service/QrSettlementService.java:164,183,228-230,269-271` | 25/10/10/5/5 (+50 referral) | DIFFERENT timing: all points are paid on the QR scan, not on purchase (owner decision 2026-08-24). Values match |
| Top coach ≥4.8 | `BE/rating/service/RatingAggregateService.java:35`; `RatingAggregateServiceTest.boundaryIsInclusive` | 4.8 inclusive | IMPLEMENTED + tested |
| Report only if rating ≤3 | `BE/rating/model/RatingRules.java:19`; `BE/admin/service/DisputeServiceImpl.java:209-216` | ≤3 | PARTIAL: an **unrated** item can also be reported (`stars == null` passes) |
| 5 reports → suspension | `DisputeServiceImpl.java:45,221-235` | 5 | IMPLEMENTED for coach/gym accounts. **Abusable:** `POST /api/disputes` takes `bookingId` and `raisedByUserId` from the body with no ownership or completed check (PO-005) |
| Coach cancel EGP 100 | `PenaltyServiceImpl.java:50,288-304` | 100 | IMPLEMENTED |
| 3 strikes → review | `BookingServiceImpl.java:47,495-501` | 3 | IMPLEMENTED; not tested |
| Slot change/withdraw ≥6h | `BE/booking/service/AvailabilityServiceImpl.java:36,142-151` | 6h | IMPLEMENTED (cancel + retime) |
| Class cancel ≥6h (gym) | `BE/schedule/service/ClassScheduleServiceImpl.java:236-244` | 6h, hard refusal | IMPLEMENTED. Clients get a full credit refund (`:252-268`). en copy says "within 2 hours … EGP 100 penalty" (`translation.json:2095`), but the penalty is never charged (`:277-280`) (PO-014) |
| Cash auto-confirm 1h after end | `BE/payment/service/CashPaymentService.java:65,219-248` | 1h | IMPLEMENTED (sessions + classes); not tested |
| Package/membership cash 5 days | `BE/pkg/service/StaleCashPurchaseSweeper.java:26` | 5 days → auto-REJECT | IMPLEMENTED. Rejecting charges the client **no penalty** (`ClientPackageServiceImpl.java:309-321`, `ClientMembershipServiceImpl.java:153-166`) (PO-012) |
| 4-week horizon | `BE/workinghours/service/WorkingHoursService.java:45` GENERATION_HORIZON_DAYS=28 | 28d | PARTIAL: manual `createSlot` (`AvailabilityServiceImpl.java:155-201`) has no horizon, no past-date check and no end>start check |
| Private notes editable ≤1 day | `BookingServiceImpl.java:611` `scheduledEnd.plusDays(1)` | 1 day after end | IMPLEMENTED; not tested |
| QR 30s refresh | `BE/qr/service/QrCredentialService.java:70` `fitlink.qr.ttl-seconds.pass:30` | 30s | IMPLEMENTED + tested (`QrDevicePassTest`) |
| Diet packages need a nutrition cert | `BE/pkg/service/CoachPackageServiceImpl.java:100-104`; `DietPackageEligibilityCodeTest` | cert required | IMPLEMENTED |
| Sold tiers not deletable | `BE/membership/service/MembershipTierServiceImpl.java:81-93` | count>0 → 409 | IMPLEMENTED. But "members keep access" is **broken**: see PO-003 |
| Coach approval gates slots + packages | `WorkingHoursService.java:60`, `CoachPackageServiceImpl.java:97` | APPROVED | PARTIAL: **manual `createSlot` has no ApprovalGate** (`AvailabilityServiceImpl.java:155-201`; UI `FE/pages/coach/Availability.tsx:159`) (PO-006). `createBooking` does not check coach approval either |
| Gym approval gates classes + memberships | `ClassScheduleServiceImpl.java:61`, `MembershipTierServiceImpl.java:32` | APPROVED | IMPLEMENTED |
| Gym debt pauses class scheduling | `ClassScheduleServiceImpl.java:65-68` | balance<0 | IMPLEMENTED |
| Refunds as in-app credit | `BookingServiceImpl.java:560-581` (coach cancel), `ClassScheduleServiceImpl.java:264`, disputes | credit | PARTIAL: coach/gym cancel and disputes credit the client; a **client's own cancel never does** (PO-001/PO-002) |
| Slot type filtering | BE `BookingServiceImpl.java:258-263`; FE `FE/pages/client/CoachDetail.tsx:403-406` | enforced both sides | IMPLEMENTED |
| Alexandria only | not enforced anywhere; `FE/pages/auth/RegisterGym.tsx:18` lists all governorates; no city check in BE | none | MISSING (owner question Q1) |

---

## CLIENT

| # | Feature | Requirement | Current implementation | Tested | Status | Gap / class | Pri | Launch |
|---|---|---|---|---|---|---|---|---|
| C1 | Discovery | Nearby gyms & coaches | City text filter only (`FE/pages/client/Explore.tsx:265,404`); Gym has lat/long (`BE/gym/model/Gym.java:79-80`) but nothing reads them. No geolocation | untested | MISSING | missing feature: no distance or "near me" | P2 | POST-LAUNCH |
| C2 | Discovery | Map of gyms + independent coaches | No maps library, no map screen [Lead-verified]. Coaches have no location fields (`CoachProfile.java`) | — | MISSING | missing feature | P2 | POST-LAUNCH |
| C3 | Discovery | Search | `GET /api/coaches/search` (`BE/user/controller/CoachController.java:38-42`), `/api/gyms/search` (`GymController.java:63`) | untested | IMPLEMENTED | — | — | — |
| C4 | Discovery | Filters | Explore: rating, specialty, package type, duration, session count, class type (`Explore.tsx:272-431`) | untested | IMPLEMENTED | — | — | — |
| C5 | Discovery | Gym profiles | `FE/pages/client/GymDetail.tsx` | `PublicCatalogueIT` (reads) | IMPLEMENTED | — | — | — |
| C6 | Discovery | Coach profiles | `FE/pages/client/CoachDetail.tsx` | `CoachCatalogueIT` (partial) | IMPLEMENTED | — | — | — |
| C7 | Discovery | Ratings shown | Coach/gym averageRating, rating lists | `RatingAggregateServiceTest` | IMPLEMENTED | — | — | — |
| C8 | Discovery | 360° gym tours | `GymArea.panoramaImage` (`BE/gym/model/GymArea.java:33`), `FE/pages/client/GymTour.tsx`, `PanoramaViewer.tsx`. HANDOFF §0.2c: blocked on file storage (R2). Client `GET /api/gyms/{id}/areas` returns 404 (§0.2 item 1, owner deferred) | untested | PARTIAL | external dependency (storage) + broken client read | P2 | POST-LAUNCH |
| C9 | Discovery | Google Maps links | `Gym.googleMapsUrl`, `GymDetail.tsx:390-393` | untested | IMPLEMENTED | — | — | — |
| C10 | Discovery | Classes across gyms | `ClassScheduleServiceImpl.listUpcomingAcrossGyms`; approved gyms only (`ClassScheduleRepository.java:58`) | untested | IMPLEMENTED | — | — | — |
| C11 | Discovery | Recommended coaches | `CoachServiceImpl.recommend` (`:200-260`), `/api/coaches/recommended` | untested | IMPLEMENTED | — | — | — |
| C12 | Discovery | Recommendations by city + goals | Goal overlap filter + same-city scoring (`CoachServiceImpl.java:207-235,297-301`) | untested | IMPLEMENTED | — | — | — |
| C13 | Discovery | Open-slot discovery | `AvailabilityService.listOpenSlots`, `FE/pages/client/BookSlot.tsx` | untested | IMPLEMENTED | — | — | — |
| C14 | Profile | Personal details | `FE/pages/client/EditProfile.tsx`, `UserServiceImpl.java:~100` | untested | IMPLEMENTED | — | — | — |
| C15 | Profile | City | `ClientProfile.city` | untested | IMPLEMENTED | — | — | — |
| C16 | Profile | Fitness goals | `ClientProfile.fitnessGoals` (`:71`) | untested | IMPLEMENTED | — | — | — |
| C17 | Profile | Language ar/en RTL | react-i18next, `FE/locales/{en,ar}` | untested | IMPLEMENTED | — | — | — |
| C18 | Profile | Light/dark | `ThemeToggle.tsx` | — | IMPLEMENTED | — | — | — |
| C19 | Profile | Privacy preference for coach introductions | `ClientProfile.blockCoachInquiries` (`:61`), enforced when a coach sends (`BE/inquiry/service/CoachInquiryService.java:41-43`) | untested | PARTIAL | incorrect permission: the coach/gym browse list `GET /api/clients/search` (`UserServiceImpl.java:124-140`) **ignores the opt-out** and returns every client's phone number and date of birth (PO-010) | P1 | PRE-LAUNCH |
| C20 | Profile | Referral | `FE/pages/client/Referrals.tsx`, `?ref=` in `RegisterClient.tsx:22` | untested | IMPLEMENTED | — | — | — |
| C21 | Profile | View signed-in devices | `components/ActiveSessions.tsx` | `SessionOwnershipTest` | IMPLEMENTED | — | — | — |
| C22 | Profile | Sign out other devices | same | `SessionOwnershipTest`, `SessionLifetimeTest` | IMPLEMENTED | — | — | — |
| C23 | Booking | Buy single coach session | `BookingServiceImpl.createBooking` | `BookingPriceIT`, `BookingSlotConcurrencyIT` | PARTIAL | the VISA path is simulated; no gateway [Lead-verified]. `POST /api/payments` lets a client mark any unpaid booking paid [Lead-verified] | P0 | BLOCKER |
| C24 | Booking | Buy gym class | `ClassRegistrationServiceImpl.register` (`:61-170`) | untested | PARTIAL | missing edge cases: no check that the class is active or in the future, and no row lock on capacity (`findById` then `availableSlots-1`, `:63,113-114`; no `@Version`/`ForUpdate` in `ClassSchedule*`) (PO-009) | P1 | PRE-LAUNCH |
| C25 | Booking | Buy coach package | `ClientPackageServiceImpl.purchase`, `PackagePay.tsx` | `DuplicatePurchaseConcurrencyIT`, `PackageDeliveryIT` | IMPLEMENTED (card simulated) | — | — | — |
| C26 | Booking | Buy gym membership | `ClientMembershipServiceImpl.purchase` | `DuplicatePurchaseConcurrencyIT.oneMembershipPerGym` | IMPLEMENTED (card simulated) | — | — | — |
| C27 | Booking | Pick coach → slot → type → pay → booked → QR | `CoachDetail.tsx` → `ConfirmBooking.tsx` → `BookingConfirmed.tsx`; QR issued at `BookingServiceImpl.java:329-330` | `QrInAppRedemptionIT.clientShowsTheirCode` | IMPLEMENTED | `BookSlot.tsx:92-97` path offers no assessment types (the CoachDetail path does) | P3 | OPTIONAL |
| C28 | Booking | 4 session types | `SessionType`; assessment only for first-timers (`BookingServiceImpl.java:145-152`) | untested | IMPLEMENTED | — | — | — |
| C29 | Booking | In-person slot hides online types and vice versa | BE `:258-263`, FE `CoachDetail.tsx:403-406` | untested | IMPLEMENTED | — | — | — |
| C30 | Booking | Price visible before payment | `ConfirmBooking.tsx`; server price is authoritative (`BookingServiceImpl.java:155-195`) | `BookingPriceIT` | IMPLEMENTED | — | — | — |
| C31 | Packages | Bundles / time-based / in-person / online / diet | `PackageType`, `PackageDelivery{IN_PERSON,ONLINE,BOTH}`, `includesDietPlan` | `PackageDeliveryIT` | IMPLEMENTED | — | — | — |
| C32 | Packages | One active package per coach | `ClientPackageServiceImpl.java:69` | `DuplicatePurchaseConcurrencyIT.onePackagePerCoach` | IMPLEMENTED | also one per gym across packages + memberships (Q6) | — | — |
| C33 | Membership | Time-based, gym access, class-inclusive tiers | `MembershipTier.durationDays/includesClasses`; entry pass `QrHolderController` | `QrDevicePassTest.membershipPassIsBound` | IMPLEMENTED | — | — | — |
| C34 | Membership | Covered coach sessions one per day | exempt (`BookingServiceImpl.java:126-129`) | untested | MISSING | wrong business rule / contradictory comment (PO-004) | P1 | PRE-LAUNCH |
| C35 | Gym assignment | Book with gym, gym picks coach; booking immediate, gym confirms | `randomCoach` → `coachAssignmentPending` (`BookingServiceImpl.java:284`); `confirmAssignment`/`reassignCoach` (`:393-423`); `FE/pages/gym/PendingAssignments.tsx` | untested | IMPLEMENTED | matches owner decision ("random assignment never creates a coach-less booking") | — | — |
| C36 | Limits | One session with same coach per day | `:125-137`, prepaid exempt | untested | PARTIAL | wrong business rule? package/membership exempt (Q4) | P2 | PRE-LAUNCH |
| C37 | Payments | Card: pay at booking, FitLink holds, release after QR | HELD in `platform_account`; scan makes it sendable; **admin presses Send money** (`QrPayoutService`, `/api/admin/payouts`) | `QrPayoutIT`, `EscrowReleaseTest`, `EscrowReleaseConcurrencyIT` | DIFFERENT | owner decision 2026-09-16 (manual payout). No real gateway: external dependency | P0 (gateway) | BLOCKER |
| C38 | Payments | In-app credit: pay, refunds credited, same QR behaviour | Credit only on single sessions (`BookingServiceImpl.java:198-208`). Packages/memberships: `PaymentMethod{VISA,CASH}` (`BE/common/model/PaymentMethod.java:9-11`); classes: `ClassPaymentMethod{VISA,CASH,MEMBERSHIP}` | `BookingPriceIT.creditCannotBeSpentTwice` | PARTIAL | incomplete: credit can't buy classes, packages or memberships (PO-011) | P2 | PRE-LAUNCH |
| C39 | Payments | Cash: pay in person, provider confirms, package/membership active after confirm | `CashPaymentService`, `confirmPayment`; the scan also confirms (`QrSettlementService.java:~255`); `requireValidCredit` refuses PENDING (`ClientPackageServiceImpl.java:166`) | `QrDevicePassTest.pendingCashPackageDrawsConfirmCash` | IMPLEMENTED | — | — | — |
| C40 | Payments | Promo codes from FitLink, gyms, coaches | `PromoScope{PLATFORM,COACH,GYM,CLIENT}`; creation is **admin-only** (`BE/promo/controller/PromoCodeController.java:15`, `/api/admin/promo-codes`) | `PromoRedemptionConcurrencyIT`, `PromoPercentCapTest` | PARTIAL | gyms/coaches can't issue their own codes (Q7) | P3 | POST-LAUNCH |
| C41 | Referral | Personal referral link | `referralCode`, `RegisterClient.tsx:22` | untested | IMPLEMENTED | — | — | — |
| C42 | Referral | Referrer earns points on friend signup | 50 (`ReferralServiceImpl.java:62`) | untested | IMPLEMENTED | edge case: no email verification, so self-referral farming works | P3 | POST-LAUNCH |
| C43 | Referral | Friend gets one-time 15% for 30 days | `ReferralServiceImpl.java:70-78` | untested | IMPLEMENTED | — | — | — |
| C44 | QR | My Passes: membership entry, class place, booked session, package walk-in | `FE/pages/client/MyPasses.tsx`, `QrPassCard.tsx`; `issueForBooking/ForClass`, `/packages/{cp}/pass`, membership entry | `QrDevicePassTest`, `QrInAppRedemptionIT` | IMPLEMENTED | — | — | — |
| C45 | QR | Scan in FitLink → visit confirmed → points | `POST /api/qr/verify` (COACH/GYM_MANAGER only), `QrSettlementService` | `QrInAppRedemptionIT.coachRedeems/affiliatedGymRedeems` | IMPLEMENTED | — | — | — |
| C46 | QR | Not redeemable by phone camera / external / web | payload `FITLINK:REDEEM:v1:` text, `/qr/:token` page deleted | `QrInAppRedemptionIT.externalCameraSeesNothingToOpen`, `externalReaderCannotRedeem`, `bareTokenIsRefused` | IMPLEMENTED | — | — | — |
| C47 | QR | Package/membership 30s refresh, signed-in device only | `QrCredentialService.java:70`; bound to `auth_session_id` | `QrDevicePassTest.packagePassIsShortLivedAndBound`, `signingOutKillsThePass`, `unboundPassIsRefused` | IMPLEMENTED | — | — | — |
| C48 | QR | Package session consumed by scan | `QrSettlementService.java:225` `consumeSessionIfApplicable` | `QrPackageSettlementTest.everyScanTakesOneSession` | IMPLEMENTED | — | — | — |
| C49 | QR | Negative cases: expired, replay, screenshot, other account, wrong gym/session, twice, **outside valid time**, unauthorized, manipulated, concurrent | expired/revoked/used/holder/stranger (`QrVerificationRulesTest`), replay/throttle/concurrency (`QrInAppRedemptionIT`, `QrRedemptionConcurrencyIT`, `QrConcurrentRedemptionTest`), manipulated (`QrTokenServiceTest`, `QrPayloadTest`) | as listed | PARTIAL | missing edge case: **no not-before window.** A session/class code can be scanned any time before the session ends, e.g. days early, which confirms a "visit" and makes the money sendable (grep: no notBefore/validFrom in `BE/qr/`) (PO-013) | P2 | PRE-LAUNCH |
| C50 | Cancellation | >2h free | no refund of the prepaid price [Lead-verified] (`BookingServiceImpl.java:427-459`); class: escrow reversed, client not credited (`ClassRegistrationServiceImpl.java:249-258`) | `PenaltyLedgerTest.outsideWindowIsFree` (fee only, not refund) | PARTIAL / broken flow | client loses 100% of a card/credit payment (PO-001, PO-002) | P0 | BLOCKER |
| C51 | Cancellation | Within 2h = 50% | fee charged to balance, credited to coach/gym (`PenaltyServiceImpl.java:70-128`) **on top of** the unrefunded full price | `PenaltyLedgerTest.clientLossEqualsCoachGain` | PARTIAL | client pays 150% (PO-001) | P0 | BLOCKER |
| C52 | Cancellation | Unpaid fee blocks bookings until paid | `:88`, `ClassRegistrationServiceImpl.java:77`; payoff `PenaltyServiceImpl.payOff` (simulated) | `PenaltyLedgerTest.payOffClearsDebt` | IMPLEMENTED (sessions/classes) | packages/memberships not blocked | P3 | POST-LAUNCH |
| C53 | Cancellation | Package cancel <4h coach decides | `PackageCancellationServiceImpl.java:34`; returns a scanned session first | `PackageSessionReservationIT` (7 tests) | IMPLEMENTED | en copy says 2h (PO-014) | P3 | PRE-LAUNCH |
| C54 | Reschedule | Coach accepts/declines, max 2 | `RescheduleServiceImpl` (`:65-140,340-372`); either side proposes, the other approves | untested | IMPLEMENTED | also refused inside 2h (not in the brief) | P3 | — |
| C55 | Waitlist | Join when full/taken; next client offered; 30 min; passes on | broadcast-to-all, first wins; expiry never re-offers (`WaitlistServiceImpl.java:44-62`, `WaitlistExpiryScheduler.java:27-40`) | `WaitlistOfferOwnershipTest` (ownership only) | PARTIAL (differs from brief; no owner decision recorded) | dead-end state: after every offer lapses the freed seat is offered to nobody (PO-008) | P2 | PRE-LAUNCH |
| C56 | Provider cancels | Full refund + notified | coach: credit refund for VISA/CREDIT (`BookingServiceImpl.java:560-581`), but the client is **not notified** when nothing was refunded (cash/package/membership): `coachCancelBooking` (`:470-492`) has no client notification. Gym class cancel: refund + notify (`ClassScheduleServiceImpl.java:252-272`) | `EscrowRefundTest` (money only) | PARTIAL | missing edge case (PO-015); notification is in-app only | P2 | PRE-LAUNCH |
| C57 | Reminders | 4h before session | `BookingReminderScheduler.java:29-62` | untested | PARTIAL | no class reminders; in-app only (no push/SMS/email provider) | P2 | PRE-LAUNCH |
| C58 | Progress | Workout plans (coach creates, client follows, logs actual, pre-fill) | `BE/workout/*` (WorkoutPlan, WorkoutLog, LoggedExercise), `FE/pages/coach/BookingWorkoutPlan.tsx` | `CoachCatalogueIT` (templates only) | IMPLEMENTED | pre-fill not verified | — | — |
| C59 | Progress | Workout history | `WorkoutLogService` | untested | IMPLEMENTED | — | — | — |
| C60 | Progress | Diet: one plan/day, coach for eligible packages, client own, mark done | unique (client, planDate) (`BE/nutrition/model/DietPlan.java:20`), `DietPackageEligibility`, `ClientDietPlanService`, `DietPlanBucket` done flag | `DietPackageEligibilityCodeTest` | IMPLEMENTED | — | — | — |
| C61 | Progress | Grocery: one list/day, coach or client, items checkable | unique (client, listDate) (`GroceryList.java:20`); coach grocery lists need a nutrition cert (`CoachGroceryListServiceImpl.java:80`) | untested | IMPLEMENTED | the nutrition gate on coach grocery lists is stricter than the brief (Q10) | — | — |
| C62 | Progress | Weight, height | `HealthMetric`, once per day (`HealthMetricServiceImpl.java:52`) | untested | IMPLEMENTED | — | — | — |
| C63 | Progress | Health notes readable by appropriate coaches | `HealthNote`; access by `OwnershipGuard.mayReachClient` (`:453-466`): any coach with any booking/package, **and any gym** where the client has a membership, class or booking | untested (`OwnershipRelationshipIT` for rules generally) | UNCLEAR | "appropriate" is undefined. Gyms read health notes; a past or cancelled booking still grants access (Q9) | P2 | PRE-LAUNCH |
| C64 | Progress | Strava runs, rides, walks | `BE/fitness/provider/StravaProvider.java` (all `sport_type`), `FE/components/MyRuns.tsx` | `StravaProviderTest`, `MyRunsActivityTest` | IMPLEMENTED | needs production Strava OAuth app/keys | P3 | POST-LAUNCH |
| C65 | Progress | Daily steps / Apple Health / Health Connect | `FE/lib/health/*`, `native/health/*`: never run, no Capacitor (memory `project_fitlink_health_steps`) | frontend `npm test` (logic only) | PARTIAL | external dependency: needs a native app | P3 | POST-LAUNCH |
| C66 | Ratings | Only completed AND paid visits | session: COMPLETED + CONFIRMED (`CoachRatingServiceImpl.java:49-59`); class: attended + paid (`GymRatingServiceImpl.java:51-60`); membership: ended + CONFIRMED (`:144-154`); **package: ended only, no payment check** (`PackageRatingServiceImpl.java:38-46,85-92`) | untested | PARTIAL | a REJECTED/PENDING cash package can be rated (PO-016) | P2 | PRE-LAUNCH |
| C67 | Ratings | Rate session, class, package, membership | all four services exist | untested | IMPLEMENTED | — | — | — |
| C68 | Ratings | One written review per coach/gym, stars only after | sessions + classes enforce `hasWrittenReview` (`CoachRatingServiceImpl.java:79`, `GymRatingServiceImpl.java:82,102`); **package and membership ratings save `reviewText` unconditionally** (`PackageRatingServiceImpl.java:55-63`, `GymRatingServiceImpl.java:164-172`) | untested | PARTIAL | review flooding possible (PO-016) | P3 | PRE-LAUNCH |
| C69 | Ratings | Top coach ≥4.8 | `RatingAggregateService.java:35` | `RatingAggregateServiceTest` | IMPLEMENTED | — | — | — |
| C70 | Reports | ≤3 stars can report; FitLink reviews; My Reports | `DisputeServiceImpl`, `FE/pages/client/Reports.tsx`, `FE/pages/admin/Disputes.tsx` | untested | PARTIAL | unrated items can be reported; booking disputes not ownership-checked (PO-005) | P1 | PRE-LAUNCH |
| C71 | Refunds | Approved refunds → in-app credit | dispute resolve + `PATCH /api/disputes/{id}/redeem` (memory `credit_balance_model`) | `RefundConcurrencyIT`, `MoneyConservationTest` | IMPLEMENTED | — | — | — |
| C72 | Appeals | Client can appeal penalties | `BE/appeal/*`, `POST /api/penalty-charges/*/appeals` | untested | IMPLEMENTED | — | — | — |
| C73 | Loyalty | 25/10/10/5/5/50 | see numbers table | untested (awards); `LoyaltyPerkRedemptionIT` (spend) | DIFFERENT (timing: on scan) | owner decision 2026-08-24 | — | — |
| C74 | Loyalty | Spend on perks, funded by FitLink/gym/coach, limited qty | `LoyaltyPerk.scope/coach/gym/redemptionLimit` (`BE/loyalty/model/LoyaltyPerk.java:33-49`) | `LoyaltyPerkRedemptionIT.redemptionLimitHolds` | IMPLEMENTED | perks are admin-created only | — | — |
| C75 | Rules | Cash package/membership starts after confirmation | `requireValidCredit` `:166`, `BookingServiceImpl.java:227-232` | `QrDevicePassTest` | IMPLEMENTED | — | — | — |
| C76 | Rules | Account reported 5 times suspended until review | only coach/gym accounts collect reports (`DisputeServiceImpl.java:~90,116,145,172`); clients can't be reported | — | UNCLEAR | the brief lists this under client rules (Q8) | P3 | — |
| C77 | Rules | Alexandria only | not enforced | — | MISSING | Q1 | P2 | PRE-LAUNCH |
| C78 | Account | Password reset | `BE/user/reset/PasswordReset.java`; `UnconfiguredEmailProvider` → can't complete | `PasswordResetExposureTest` | PARTIAL | external dependency (email) | P1 | BLOCKER (a user who forgets a password is locked out) |


---

## COACH

| # | Feature | Requirement | Current implementation | Tested | Status | Gap / class | Pri | Launch |
|---|---|---|---|---|---|---|---|---|
| K1 | Types | Independent and gym-affiliated | `CoachProfile.isIndependent/affiliatedGym` | `OwnershipGuardAffiliatedGymTest` | IMPLEMENTED | — | — | — |
| K2 | Profile | Bio, specialties, years, certifications, approved certs | `CoachProfile.bio/specialties/experienceYears`; `BE/certification/*`; admin `FE/pages/admin/Documents.tsx` | `StoredDocumentPolicyTest` | IMPLEMENTED | certificate files are inline data URLs; no object storage or malware scan (HANDOFF §0.2 item 3) | P2 | PRE-LAUNCH |
| K3 | Profile | Before/after portfolio with client-consented photos | `BE/portfolio/service/CoachPortfolioServiceImpl.java:33-40`: the **coach ticks** `consentConfirmed`; the client is never asked or linked | untested | PARTIAL | missing feature: consent is the coach's self-attestation, not the client's (Q11) | P2 | PRE-LAUNCH |
| K4 | Profile | Ratings, pricing, open slots, packages | CoachDetail; `SessionPricingResolver` | `SessionPricingResolverTest` | IMPLEMENTED | — | — | — |
| K5 | Map | Independent coaches on map at entered location | no location fields on `CoachProfile`, no map | — | MISSING | missing feature | P2 | POST-LAUNCH |
| K6 | Discovery | Recommended by client city + goals | `CoachServiceImpl.recommend` | untested | IMPLEMENTED | — | — | — |
| K7 | Availability | Working hours → bookable slots | `WorkingHoursService.java:55-110`, `SlotGenerationScheduler` | untested | IMPLEMENTED | — | — | — |
| K8 | Availability | Up to 4 weeks ahead | 28 days for generated slots; manual `createSlot` unbounded | untested | PARTIAL | missing edge case: manual slots have no horizon, no past-date check, no end>start check (`AvailabilityServiceImpl.java:155-201`) | P3 | PRE-LAUNCH |
| K9 | Availability | In-person and online, priced | `DeliveryMode`, `isPricedFor` (`:174-178`); affiliated coaches add online only (`:115-131`) | `SessionPricingResolverTest` | IMPLEMENTED | — | — | — |
| K10 | Introductions | Browse clients who allow introductions; send one | `FE/pages/coach/BrowseClients.tsx` → `GET /api/clients/search` (**does not filter `blockCoachInquiries`**, exposes phone + DOB, `UserServiceImpl.java:124-140`); send refuses opted-out (`CoachInquiryService.java:41`) | untested | PARTIAL | incorrect permission / privacy (PO-010). Owner kept the endpoint (§0.0 decision 3) but the opt-out filter is a separate gap | P1 | PRE-LAUNCH |
| K11 | Packages | Bundles, time-based, in-person, online | `CoachPackageServiceImpl.save` (`:93-128`) | `PackageDeliveryIT` | IMPLEMENTED | — | — | — |
| K12 | Packages | Diet plans only with approved nutrition cert | `CoachPackageServiceImpl.java:100-104`; diet writes `CoachDietPlanServiceImpl.java:77-78` | `DietPackageEligibilityCodeTest.coachNotCleared` | IMPLEMENTED | — | — | — |
| K13 | Classes | Affiliated coaches teach classes; agreed class share | `ClassSchedule.coachProfile`; coach share = `100 − gymRevenueSharePercentage` (`PaymentServiceImpl.computeCoachShareOfClass`) | `QrPayoutIT` (class pays class's gym) | PARTIAL | incomplete: no separate per-class/"agreed" class share; the session split is reused (Q12) | P3 | POST-LAUNCH |
| K14 | Classes | Assigned coach may accept/decline | `createClass` sets PENDING and the notification says "Accept or decline it in My Classes" (`ClassScheduleServiceImpl.java:89,105`), but **no accept/decline endpoint exists** (controller `:163` "there is no accept or…"); `assignCoach` sets ACCEPTED directly (`:159`) | untested | PARTIAL | dead-end state: PENDING never leaves PENDING; the notification promises an action that doesn't exist (PO-017) | P2 | PRE-LAUNCH |
| K15 | Tools | Workout plans + reusable templates | `BE/workout/*`, `FE/pages/coach/Templates.tsx` | `CoachCatalogueIT` (template ownership) | IMPLEMENTED | — | — | — |
| K16 | Tools | Diet plans, grocery lists, templates | `BE/nutrition/*` (Diet/Grocery templates) | `DietPackageEligibilityCodeTest` | IMPLEMENTED | — | — | — |
| K17 | Sees | Clients holding packages; progress; health notes; private notes | `PackageClientsList.tsx`, `FE/pages/coach/ClientDetail.tsx`, `mayReachClient` | `OwnershipRelationshipIT` | IMPLEMENTED | — | — | — |
| K18 | Notes | Private session notes add/edit within 1 day | `BookingServiceImpl.java:600-625` (COMPLETED + ≤ end+1 day) | untested | IMPLEMENTED | — | — | — |
| K19 | Employment | Browse positions, apply, invitations, accept, control invites | `FE/pages/coach/JobBoard.tsx`, `Invitations.tsx`; `BE/gym/service/CoachApplicationServiceImpl`; `blockJobOffers` enforced (`BE/invitation/service/GymInvitationService.java:43`) | untested | IMPLEMENTED | — | — | — |
| K20 | Revenue | Independent keeps full price; affiliated split per gym rate | `PaymentServiceImpl.computeGymPayout` (`:510-517`: null gym cut when independent) | `MoneyConservationTest.wholeRefundFromCoach`, `GymCatalogueIT.gymSetsItsCoachsShare` | IMPLEMENTED | memory: the platform takes no commission (subscription model) | — | — |
| K21 | Earnings | Session/package/class earnings; waiting payout; PDF; only money received | `FE/pages/coach/Earnings.tsx:80-123`, `WaitingPayouts`, `/api/coaches/{id}/earnings/export` (`CoachReportingController.java:46`); HELD excluded (owner decision 2026-09-17) | `QrPayoutIT` (4 earnings tests) | IMPLEMENTED | "received" means credited to the in-app balance; bank payout (`redeemCoachCredit`) is simulated | P1 (payout rail) | BLOCKER (with gateway) |
| K22 | QR | Coach scans in FitLink | `FE/pages/qr/ScanClientQr.tsx`, `/coach/scan` | `QrInAppRedemptionIT.coachRedeems` | IMPLEMENTED | camera needs https/localhost; store build pending | — | — |
| K23 | Payments | Card/credit held → scan → FitLink releases share | scan makes it sendable; admin **Send money** | `QrPayoutIT` | DIFFERENT | owner decision 2026-09-16 | — | — |
| K24 | Cash | Coach confirms; session/class auto-confirm 1h after end | `CashPaymentService.confirmSession`, `autoConfirmExpired` (`:219-248`); affiliated coaches' cash settled by the gym | untested | IMPLEMENTED | — | — | — |
| K25 | Cash | Package/membership cash confirm within 5 days | `StaleCashPurchaseSweeper.java:26` → auto-REJECT | untested | IMPLEMENTED | — | — | — |
| K26 | Cash | Refused cash: booking cancelled, client penalty, penalty credited | session: cancel + full-amount penalty credited to coach (`CashPaymentService.java:~100-115`, `PenaltyServiceImpl.chargeForUnpaidCashSession:170`); **package/membership reject: no penalty** | untested | PARTIAL | Q13 / PO-012 | P3 | PRE-LAUNCH |
| K27 | Cancel | Coach cancel EGP 100, client full refund, strike, 3 → review | `BookingServiceImpl.java:470-501`, `PenaltyServiceImpl.java:288-304`; admin `FlaggedCoaches.tsx` | `EscrowRefundTest` (refund), `PenaltyLedgerTest.coachCanOwe`; strikes untested | IMPLEMENTED | client not notified for non-refunded methods (PO-015) | P2 | PRE-LAUNCH |
| K28 | Slots | Change/withdraw up to 6h | `AvailabilityServiceImpl.java:40-151` | untested | IMPLEMENTED | — | — | — |
| K29 | Approval | No slots/packages before approval | packages + working hours gated; **manual slot creation not gated** | untested | PARTIAL | incorrect permission (PO-006) | P1 | PRE-LAUNCH |
| K30 | Approval | Certificates must be approved | `BE/certification/*`, `NutritionEligibility.requireApproved` | `DietPackageEligibilityCodeTest` | IMPLEMENTED | — | — | — |
| K31 | Penalties | Unpaid penalties come from in-app balance; debt blocks slots | signed `creditBalance`; `coachHasUnpaidBalance` (`AvailabilityServiceImpl.java:163`, `WorkingHoursService.java:64`) | `PenaltyLedgerTest.positiveBalanceAbsorbsIt/coachCanOwe` | IMPLEMENTED | — | — | — |
| K32 | Rules | One active package per client/coach; late cancel 50%; max 2 reschedules; Alexandria | see client rows C32, C50-51, C54, C77 | — | see those rows | — | — | — |


---

## GYM

| # | Feature | Requirement | Current implementation | Tested | Status | Gap / class | Pri | Launch |
|---|---|---|---|---|---|---|---|---|
| G1 | Public | Venue page, cover photo, description, Maps link, tiers, timetable, coaches, ratings | `FE/pages/client/GymDetail.tsx`; `Gym.coverImage/bio/googleMapsUrl` | `PublicCatalogueIT`, `GymCatalogueIT` | IMPLEMENTED | images are stored inline in the DB (no object storage) | P3 | POST-LAUNCH |
| G2 | Public | Map pin | lat/long columns exist, never set (`RegisterGym.tsx:85` sends null), no map [Lead-verified] | — | MISSING | missing feature | P2 | POST-LAUNCH |
| G3 | Public | 360° tour | `FE/pages/gym/Tour.tsx`, admin `GymTours.tsx`; blocked on storage (HANDOFF §0.2c) | untested | PARTIAL | external dependency | P2 | POST-LAUNCH |
| G4 | Discovery | Client map; search; best-reviewed nearby; weekly class discovery | search + rating filter + upcoming classes; no map, no "nearby" | untested | PARTIAL | see C1/C2 | P2 | POST-LAUNCH |
| G5 | Sells | Memberships, classes, PT sessions, coach packages | tiers; classes; gym-generated in-person slots for affiliated coaches (`AvailabilityServiceImpl.java:106-131`); gym-placed packages (`CoachPackageServiceImpl` "the ones their gym places") | `PackageDeliveryIT.GymAffiliatedCoach` | IMPLEMENTED | — | — | — |
| G6 | Memberships | Time-based tiers, price, length, class inclusion | `MembershipTier` (`:37-57`); price must be >1 | `GymCatalogueIT.tierMustCostMoreThanOne/tierNeedsNameAndDuration` | IMPLEMENTED | — | — | — |
| G7 | Memberships | A sold tier can be switched off, not deleted; members keep access | delete refused when sold (`MembershipTierServiceImpl.java:81-93`); **switching off blocks existing members' entry pass**: `QrHolderController.java:87-89` refuses "This membership tier is no longer available" | untested | PARTIAL | broken flow / contradictory: the delete message itself promises "their memberships keep running" (PO-003) | P1 | PRE-LAUNCH |
| G8 | Classes | Capacity, price, coach, timetable; fill; full → waitlist | `ClassScheduleServiceImpl.createClass`, `register` (`FULL` row + 409), class waitlist | untested | PARTIAL | capacity is not race-safe (PO-009); waitlist shape (PO-008) | P1 | PRE-LAUNCH |
| G9 | Classes | Cancel up to 6h; registered clients full refund + notified | `ClassScheduleServiceImpl.java:225-272` | `EscrowRefundTest` (class held refund) | IMPLEMENTED | en copy wrong (PO-014) | P3 | PRE-LAUNCH |
| G10 | Promo | Promo codes / welcome discounts where implemented | admin-created codes may be GYM-scoped | `PromoRedemptionConcurrencyIT` | PARTIAL | the gym can't create its own (Q7) | P3 | POST-LAUNCH |
| G11 | Coaches | Post positions, review applications | `BE/gym/service/GymPositionServiceImpl`, `CoachApplicationServiceImpl`; `FE/pages/gym/Positions.tsx` (redirect to Hiring) | untested | IMPLEMENTED | — | — | — |
| G12 | Coaches | Browse coaches; search by name, city, specialty | `CoachController.java:38-42` (search/city/specialtyId); `FE/pages/gym/BrowseCoaches.tsx` | untested | IMPLEMENTED | — | — | — |
| G13 | Coaches | Invite; set revenue share | `GymInvitationService`; `GymCatalogueIT.gymSetsItsCoachsShare` | `GymCatalogueIT` | IMPLEMENTED | — | — | — |
| G14 | Coaches | Manage coach schedules; assign coaches; client lets gym choose | working hours for affiliated coaches; `PendingAssignments.tsx`, `reassignCoach` | untested | IMPLEMENTED | — | — | — |
| G15 | Classes | Assign named coach who may accept/decline; auto-assign | auto-assign random affiliated coach (`ClassScheduleServiceImpl.java:75-79`); accept/decline missing | untested | PARTIAL | dead-end (PO-017) | P2 | PRE-LAUNCH |
| G16 | Oversight | In-person sessions, attendance, class turnout, renewals, revenue, waiting payout | `FE/pages/gym/Attendance.tsx`, `CoachBookings.tsx`, `GymAttendanceChurnService` (renewed/churn `:59-80`), `Revenue.tsx` + `WaitingPayouts` | `QrPayoutIT` (payout) | IMPLEMENTED | — | — | — |
| G17 | Revenue | Memberships, classes, share of coach sessions/packages; received / pending payout / not yet received; PDF | `GymRevenueService`, `/api/gyms/{id}/revenue/export` (`GymReportingController.java:46`); held excluded; pending cash list (`Revenue.tsx:82-85`) | `QrPayoutIT` | IMPLEMENTED | — | — | — |
| G18 | Cash | Confirm cash, track unpaid; 1h auto; 5-day; refused → cancel + penalty | `CashPaymentService` (gym settles classes and affiliated coaches' sessions), `StaleCashPurchaseSweeper` | untested | PARTIAL | package/membership refusal: no penalty (PO-012) | P3 | PRE-LAUNCH |
| G19 | Revenue share | Gym sets coach share for sessions/packages; class share per terms | `gymRevenueSharePercentage` single value | `GymCatalogueIT` | PARTIAL | no separate class share (Q12) | P3 | POST-LAUNCH |
| G20 | QR | Gym scans: membership entry, class attendance, PT session | `/gym/scan`; affiliated gym may redeem | `QrInAppRedemptionIT.affiliatedGymRedeems`, `QrVerificationRulesTest.affiliatedGymMayRedeem` | IMPLEMENTED | — | — | — |
| G21 | Approval | Approved before classes + memberships; approval controls visibility | `ApprovalGate` (`ClassScheduleServiceImpl.java:61`, `MembershipTierServiceImpl.java:32`); `GymRepository.java:25`, `ClassScheduleRepository.java:58` filter APPROVED | `PublicCatalogueIT` | IMPLEMENTED | client class registration does not re-check gym approval/active class (PO-009) | P2 | PRE-LAUNCH |
| G22 | Penalties | Unpaid penalties from gym balance; class scheduling paused while owing | `gymHasUnpaidBalance` (`ClassScheduleServiceImpl.java:65-68`); UI `schedulingPaused` | `PenaltyLedgerTest.gymCanOwe` | IMPLEMENTED | — | — | — |
| G23 | Rules | Class cutoff 6h; slot cutoff 6h; late client cancel 50%; sold tiers; members keep access; Alexandria | see G9, K28, C50-51, G7, C77 | — | see rows | — | — | — |


---

## Summary counts

133 requirement rows (Client 78, Coach 32, Gym 23; 2 rows are cross-references only).

| Status | Client | Coach | Gym | Total |
|---|---|---|---|---|
| IMPLEMENTED | 52 | 22 | 13 | **87** |
| PARTIAL | 18 | 7 | 8 | **33** |
| MISSING | 4 | 1 | 1 | **6** |
| DIFFERENT (owner decision) | 2 | 1 | 0 | **3** |
| UNCLEAR | 2 | 0 | 0 | **2** |
| cross-ref | 0 | 1 | 1 | 2 |

Test coverage: 74 backend test files. The following business rules have **no test**: one-session-per-day, reschedule cap, waitlist 30-min offer, 4h reminder, 3 strikes, cash 1h auto-confirm, 5-day cash sweep, referral 50 and welcome 15%, private-note 1-day window, slot 6h cutoff, class 6h cutoff, client-cancel refund, rating eligibility. The frontend has 28 `npm test` cases (health + navigation only).

---

## External dependencies that make requirements impossible in production today

| Dependency | State | Requirements blocked |
|---|---|---|
| Payment gateway (Paymob) | `MockPaymentProvider` only; `PaymentProvider` is never called by any purchase path (grep: no `paymentProvider.`/`createPayment` outside `BE/provider/payment`). PAYMENT_INTEGRATION_READINESS.md §1: "no money has ever moved" [Lead-verified] | C23, C25, C26, C37, K21, K23, G17: every card purchase, penalty payoff and payout (`redeem*Credit`) |
| Email | `UnconfiguredEmailProvider` | C78 password reset (can't complete); no email verification (referral farming, account squatting) |
| SMS / push | `UnconfiguredSmsProvider` throws; no push. Notifications are DB rows only (HANDOFF §6 table item 5) | C55 waitlist offers (expire unseen), C57 reminders, C56 cancellation notices |
| File storage (R2) | `InMemoryStorageProvider`; certificates, photos and panoramas are inline data/URL strings | C8/G3 360 tours (blocked, HANDOFF §0.2c), K2 certificate review, K3 portfolio, G1 photos |
| Maps | no maps library, coach has no location, gym lat/long never set | C1, C2, K5, G2, G4 |
| Native app (Capacitor) | not installed; `native/health` never run | C65 Apple Health / Health Connect; camera scanning only on https |
| Strava production app | OAuth keys needed in the environment | C64 |
| Legal | no privacy policy, terms, or account deletion [Lead-verified]; health data is sensitive | the whole client launch (store listing requires them) |

---

## Findings

Format: ID · Agent · Category · Title · Description · Evidence · Affected Files · Affected Feature · Severity · Priority · Launch Criticality · Confidence · Recommended Fix · Status · Assigned Agent · Verification · Regression Risk.

### PO-001 · Agent 3 · broken flow / wrong business rule · A client cancelling a prepaid session gets no refund, and a late cancel is charged 50% on top
- **Description:** `cancelBooking` calls only `chargeForLateBookingCancellation` (non-package) and never `refundSessionPayment`/`moveClient`. A VISA/CREDIT booking stays COMPLETED/HELD in escrow; the QR is dead (`subjectCancelled`), so admin can never send it. Outside 2h the client loses 100% (the brief says "free"). Inside 2h they lose 100% plus a 50% penalty on their balance.
- **Evidence:** `BE/booking/service/BookingServiceImpl.java:427-459` (compare the coach path `:560-581`, which does refund) [Lead-verified]. The UI promises only a "50% penalty fee" (`FE/locales/en/translation.json` `client.myBookings.penaltyWarning`).
- **Affected:** BookingServiceImpl, PaymentServiceImpl, MyBookings.tsx · Cancellations / refunds / in-app credit
- **Severity** CRITICAL · **Priority** P0 · **Launch** BLOCKER · **Confidence** High
- **Fix:** For VISA/CREDIT, compute refund% = 100 outside the window or 50 inside it, and call `refundPortionOfSessionPayment` + `moveClient` (credit). Charge no separate penalty for prepaid bookings (the fee is the withheld 50%); keep the penalty charge only for CASH. Add IT: early cancel → +100% credit; late cancel → +50% credit, coach +50%.
- **Status** Open · **Assigned** Backend · **Verification** new IT in `fitlink_it` · **Regression risk** Medium (money paths; `reverseSplit` shared)

### PO-002 · Agent 3 · broken flow · A client cancelling a class place loses the whole payment: escrow is debited and the client is never credited
- **Description:** `ClassRegistrationServiceImpl.cancel` calls `refundClassPayment`, which flips the payment to REFUNDED and debits the platform escrow (HELD) or gym/coach (RELEASED). The client is never credited: the method has no `moveClient`. The money leaves the platform account and goes nowhere, which breaks conservation. A late cancel adds a 50% penalty.
- **Evidence:** `BE/schedule/service/ClassRegistrationServiceImpl.java:237-258`; `BE/payment/service/PaymentServiceImpl.java:240-257,425-470` (the HELD branch calls `debitPlatform(clientRefund)`). Contrast gym deactivation, which credits: `ClassScheduleServiceImpl.java:262-266`.
- **Affected:** ClassRegistrationServiceImpl · classes / refunds / escrow
- **Severity** CRITICAL · **Priority** P0 · **Launch** BLOCKER · **Confidence** High (code read; no IT covers it)
- **Fix:** Same rule as PO-001: portion = 100% or 50%, then `moveClient(client, refunded)`; for CASH-pending places refund nothing. Add IT asserting platform + client + gym sums are conserved.
- **Status** Open · **Assigned** Backend · **Verification** IT · **Regression risk** Medium

### PO-003 · Agent 3 · contradictory / broken flow · Switching off a sold membership tier locks existing members out of the gym
- **Description:** The brief and the delete error ("Deactivate it instead … their memberships keep running") promise that members keep access. But drawing the entry pass refuses when the tier is inactive, so every existing member of a switched-off tier loses gym entry.
- **Evidence:** `BE/qr/controller/QrHolderController.java:87-89`; `BE/membership/service/MembershipTierServiceImpl.java:86-92`
- **Severity** HIGH · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Remove the tier-active check from the entry pass (keep it only on purchase, `ClientMembershipServiceImpl.java:59`). Add a test: deactivate the tier, then the existing member still draws a pass.
- **Regression risk** Low

### PO-004 · Agent 3 · wrong business rule / contradictory · No one-per-day cap on membership-covered sessions, and prepaid bookings skip the one-session-per-coach-per-day rule
- **Description:** The brief has two limits: one session with the same coach per day, and one membership-covered coach session per day. The code exempts every package- and membership-paid booking from the first and never implements the second. The `Booking.clientMembership` Javadoc still claims "capped at one such booking per day".
- **Evidence:** `BE/booking/service/BookingServiceImpl.java:125-137` (`!prepaid &&`), `BE/booking/model/Booking.java:105-107`. Added in a93c07e (2026-08-01) with no owner decision recorded.
- **Severity** MEDIUM · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Owner confirms (Q4). Then add `existsMembershipBookingOnDay(client, day)` for membership bookings, and decide whether package bookings stay exempt from the same-coach rule. Fix the Javadoc either way.

### PO-005 · Agent 3 · incorrect permission · Any client can file a dispute against any booking, which counts toward a coach's 5-report auto-suspension
- **Description:** `POST /api/disputes` takes `bookingId` and `raisedByUserId` from the body. OwnershipGuard does not read bodies (`OwnershipGuard.java:73`). `raise()` checks neither that the caller is the booking's client nor that the booking is completed or paid. Five disputes on five of a coach's bookings (by guessed id) auto-suspend the coach and run the suspension cascade, which cancels and refunds all their bookings. The dispute is also attributed to a spoofable user id.
- **Evidence:** `BE/admin/controller/DisputeController.java:25-28`; `BE/admin/service/DisputeServiceImpl.java:70-92,221-235`; `BE/admin/dto/AdminDtos.java:15-21`
- **Severity** HIGH · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High (read); Security agent should probe
- **Fix:** Take the raiser from `@AuthenticationPrincipal`. Require `booking.client.user == me` and status COMPLETED + CONFIRMED. Count distinct reporters toward the threshold.

### PO-006 · Agent 3 · incorrect permission · An unapproved coach can publish slots by hand, and bookings don't check coach approval
- **Evidence:** `BE/booking/service/AvailabilityServiceImpl.java:155-201` (no `ApprovalGate`; compare `WorkingHoursService.java:60`); UI `FE/pages/coach/Availability.tsx:159`; `BookingServiceImpl.createBooking` has no approval or suspension check on `slot.getCoach()`. Discovery hides unapproved coaches (`CoachProfileRepository.java:37`), but the booking API does not.
- **Severity** MEDIUM · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** `ApprovalGate.requireApproved(coach, "publish availability")` in `createSlot`, plus an approval check in `createBooking`. Also add the 28-day horizon, a past-date check and end>start to `createSlot`.

### PO-007 · Agent 3 · missing feature (external) · Payments are simulated end to end
- **Description:** No gateway; VISA is trusted [Lead-verified]. `POST /api/payments` lets a client mark an unpaid booking paid [Lead-verified]. Payouts (`redeem*Credit`) and penalty payoff are simulated. See the dependency table.
- **Severity** CRITICAL · **Priority** P0 · **Launch** BLOCKER · **Confidence** High
- **Fix:** Paymob adapter per PAYMENT_INTEGRATION_READINESS.md §3; decide §4a/§4b. Remove or lock down `POST /api/payments`.

### PO-008 · Agent 3 · incomplete / dead-end state · The waitlist offers everyone at once and never passes the seat on
- **Description:** The brief says the next client gets the offer, has 30 minutes, then it passes to the next. The code offers all waiting clients simultaneously and the first to confirm wins. When the 30 minutes lapse, the sweeper marks every offer EXPIRED and nothing re-offers the seat. Users are only told in-app (no push), so offers lapse unseen.
- **Evidence:** `BE/waitlist/service/WaitlistServiceImpl.java:44-62`; `BE/waitlist/service/WaitlistExpiryScheduler.java:27-40`
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Owner decides (Q5). If sequential: offer to the head of the queue, and on expiry offer to the next WAITING entry.

### PO-009 · Agent 3 · missing edge case · Class registration is not race-safe and doesn't check the class is live
- **Description:** `register` loads the class with `findById` (no lock, no `@Version`) and does `availableSlots - 1`, so two concurrent buyers can oversell the last seat. It also doesn't check `isActive`, whether the class has already started or ended, or gym approval. A deactivated or past class can be bought through the API.
- **Evidence:** `BE/schedule/service/ClassRegistrationServiceImpl.java:61-170` (`:63`, `:98`, `:113-114`); grep: no `@Version`/`ForUpdate` in `schedule/model/ClassSchedule.java` or `ClassScheduleRepository.java`. No test.
- **Severity** HIGH · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** Medium-High (race needs an IT to prove)
- **Fix:** `findByIdForUpdate` + `isActive` + future-start + gym approved; add a concurrency IT like `BookingSlotConcurrencyIT`.

### PO-010 · Agent 3 · incorrect permission / privacy · Browse clients ignores the introductions opt-out and shows every client's phone and DOB to all coaches and gyms
- **Evidence:** `BE/user/service/UserServiceImpl.java:124-140` (no `blockCoachInquiries` filter; the response carries `phoneNumber`, `dateOfBirth`); `RolePolicy.java:107` COACH_OR_GYM. Opt-out is enforced only at send (`CoachInquiryService.java:41`).
- **Severity** HIGH · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Filter out `blockCoachInquiries = true`; drop phone and DOB from the browse DTO. The owner kept the endpoint (§0.0 decision 3), so confirm the field set (Q3).

### PO-011 · Agent 3 · incomplete · In-app credit only pays for single sessions
- **Evidence:** `BE/common/model/PaymentMethod.java:9-11` (VISA, CASH) for packages and memberships; `BE/schedule/model/ClassPaymentMethod.java:7-11` (no CREDIT). The brief lists credit as a general payment method, and refunds land as credit.
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Add CREDIT to package, membership and class purchases using the locked `moveClient` debit.

### PO-012 · Agent 3 · missing edge case / UNCLEAR rule · Refusing or expiring cash for a package or membership charges no penalty
- **Evidence:** `BE/pkg/service/ClientPackageServiceImpl.java:309-340`, `BE/membership/service/ClientMembershipServiceImpl.java:153-181` (no `penaltyService` call). Sessions and classes do charge (`CashPaymentService`, `PenaltyServiceImpl.java:170,265`).
- **Severity** LOW · **Priority** P3 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Owner decides (Q13). A penalty on an unstarted purchase may be unintended.

### PO-013 · Agent 3 · missing edge case · Session and class QR codes have no "not before" time
- **Description:** A code is valid from booking until the session ends. The booked coach can scan it days early; that confirms a visit, awards points, and makes held money sendable by admin without a visit happening. The brief's "outside valid time" test case covers only expiry.
- **Evidence:** grep: no notBefore/validFrom/too-early check in `BE/qr/`; expiry = `scheduledEnd` (memory `project_fitlink_qr_settlement`). The owner decision 2026-09-14 notes early scans already happen ("A code scanned early already took this session").
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Refuse scans earlier than start − N minutes (owner picks N, Q14).

### PO-014 · Agent 3 · contradictory (copy) · The en copy states 2h where the code enforces 4h and 6h
- **Evidence:** `FE/locales/en/translation.json:1440` ("within 2 hours" for the package decision; code uses 4h, `CancellationWindow.java:23`). `:2095` ("Deactivating … within 2 hours … EGP 100 penalty"; code refuses inside 6h and never charges, `ClassScheduleServiceImpl.java:236-244,277-280`). Check the ar strings too.
- **Severity** LOW · **Priority** P3 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Read the numbers from constants or correct the copy in en and ar.

### PO-015 · Agent 3 · missing edge case · When a coach cancels, the client is only told if money was refunded
- **Evidence:** `BE/booking/service/BookingServiceImpl.java:470-492`. The only client-facing message is `creditNotifier.credited` inside `refundForCoachCancellation` (`:576-577`), which returns early for CASH, package and membership bookings (`:561-570`).
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Always notify the client "Your coach cancelled …".

### PO-016 · Agent 3 · missing edge case · Package and membership ratings skip the paid check (package) and the one-written-review cap (both)
- **Evidence:** `BE/rating/service/PackageRatingServiceImpl.java:38-63,85-92` (no `PaymentConfirmationStatus` check; `reviewText` always saved); `GymRatingServiceImpl.java:164-172` (membership `reviewText` always saved). Contrast `CoachRatingServiceImpl.java:55-79`.
- **Severity** LOW · **Priority** P3 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Require CONFIRMED on packages; apply `hasWrittenReview` to the package→coach and membership→gym reviews.

### PO-017 · Agent 3 · dead-end state · A class assigned to a coach waits for an accept/decline that can't be given
- **Evidence:** `BE/schedule/service/ClassScheduleServiceImpl.java:89,105` (PENDING plus "Accept or decline it in My Classes"); no endpoint (`ClassScheduleController.java:163` comment); `assignCoach` sets ACCEPTED directly (`:159`).
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Add the coach accept/decline endpoints (decline clears the coach, per the `CoachAssignmentStatus` Javadoc), or drop PENDING and the notification text.

### PO-018 · Agent 3 · missing edge case · A session in the past can be booked through the API
- **Evidence:** `BookingServiceImpl.java:114-123`: the start-time check exists only when the coach set `minNoticeHours`. `listOpenSlots` hides past slots, but `createBooking` doesn't refuse them.
- **Severity** MEDIUM · **Priority** P2 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Refuse `slotStart <= now` always.

### PO-019 · Agent 3 · missing feature · Service area is not enforced (Alexandria only)
- **Evidence:** grep: no city or governorate restriction in BE; `FE/pages/auth/RegisterGym.tsx:18` offers every governorate. Owner decision "Alexandria only" is a go-to-market choice (memory `project_fitlink_decisions`).
- **Severity** LOW · **Priority** P3 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** Owner decides (Q1): restrict gym and coach registration to Alexandria, or show a notice.

### PO-020 · Agent 3 · incomplete · Reminders cover sessions only and never leave the app
- **Evidence:** `BE/booking/service/BookingReminderScheduler.java:36-62` (bookings only; the `NotificationService` row is the only channel). No class reminder anywhere in `BE/schedule/`.
- **Severity** LOW · **Priority** P2 · **Launch** PRE-LAUNCH (push needed for a phone app) · **Confidence** High

### PO-021 · Agent 3 · test gap · Most brief business rules have no automated test
- **Description:** See Summary. Money and QR paths are well tested at service level. The client-facing rules (reschedule cap, waitlist, strikes, cash auto-confirm, referral, notes, cutoffs, client-cancel refund) are untested, which is how PO-001 and PO-002 went unnoticed.
- **Severity** MEDIUM · **Priority** P1 · **Launch** PRE-LAUNCH · **Confidence** High
- **Fix:** One IT per rule in the numbers table, starting with PO-001 and PO-002.

---

## Needs Product Owner confirmation

Where the code follows a recorded owner decision, the row is marked DIFFERENT and is not a bug:
- **D1. Admin sends the money, not the scan** (owner 2026-09-16). The brief says FitLink releases on scan. Is manual payout the launch model? Is a "send all ready" button or auto-release wanted later?
- **D2. Points are paid on the scan, not on purchase** (owner 2026-08-24). Membership 25 comes on the first entry (+10 = 35), package 10 on the first scanned session (+5 = 15). Confirm.
- **D3. Earnings count only money that reached credit, dated by release** (owner 2026-09-17). Confirm this is what "money actually received" means, given that bank payout is still simulated.

Questions where the brief and code disagree and no decision is recorded:
- **Q1.** Alexandria only: enforce at registration (gyms, coaches, client city) or only in marketing? (PO-019)
- **Q2.** Late cancel of a prepaid session: should the 50% fee be the withheld half of the payment (refund 50%) rather than a separate penalty? (PO-001/PO-002)
- **Q3.** Browse clients: hide opted-out clients and drop phone and DOB? (PO-010)
- **Q4.** Should package- and membership-paid bookings be exempt from "one session with the same coach per day"? Should membership sessions be capped at one per day, as the brief says? (PO-004)
- **Q5.** Waitlist: sequential offers (brief) or broadcast, first to confirm wins (code)? (PO-008)
- **Q6.** One active package-or-membership **per gym** (§6o, not in the brief). Keep it? It stops a gym member from also buying a coach package at that gym.
- **Q7.** Should gyms and coaches create their own promo codes and perks, or is admin-created with scope enough?
- **Q8.** Can clients be reported and auto-suspended at 5 reports (brief, client rules), or only coaches and gyms (code)?
- **Q9.** Who may read health notes: any gym where the client has a membership or class, and any coach with any past or cancelled booking (code)? Or only coaches with an active relationship?
- **Q10.** Should coach grocery lists require a nutrition certificate (code), or is only the diet-plan gate intended?
- **Q11.** Portfolio consent: is the coach's checkbox enough, or must the client consent in-app?
- **Q12.** Class revenue: a separate agreed per-class share, or reuse the coach's session split (code)?
- **Q13.** Should refused or expired cash on a package or membership penalise the client, as it does for sessions and classes? (PO-012)
- **Q14.** Should session and class QR codes open only N minutes before start? (PO-013)
- **Q15.** Should an unrated item be reportable as a problem (code), or only ratings ≤3 (brief)?
- **Q16.** Reschedule proposals are refused inside 2h of start. Confirm (not in the brief).
