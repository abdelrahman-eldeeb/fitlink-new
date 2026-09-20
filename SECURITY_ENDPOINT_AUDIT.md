# FitLink — Endpoint Authorization Audit

Generated from the compiled controller surface on **2026-08-30**. Every endpoint
the application exposes under `/api/**`, with the authorization that applies to
it.

**The code is the authority, not this file.** The role column is read out of
[`RolePolicy.java`](src/main/java/com/example/fitlink/auth/web/RolePolicy.java);
the ownership column describes what
[`OwnershipGuard`](src/main/java/com/example/fitlink/auth/web/OwnershipGuard.java)
pins for the ids in that path. `RolePolicyCoverageTest` fails the build if any
endpoint loses its rule, so the two cannot silently diverge — but this table is
a snapshot and should be regenerated when the surface changes.

## How to read it

Authorization is two independent layers, and an endpoint needs both:

| Layer | Question | On failure |
|---|---|---|
| `RoleGuard` → `RolePolicy` | May an account of this *kind* call this at all? | **403** — says nothing about any record's existence |
| `OwnershipGuard` | Is this particular record *yours*, or related to you? | **404** — refuses to confirm an id is real |

Administrators short-circuit both, and the administrative surface is pinned by
route in `SecurityConfig` before either runs.

`— (role only)` in the ownership column means the path names no id for
`OwnershipGuard` to pin. Those endpoints depend entirely on the role rule and on
whatever the service checks, and are the ones worth re-reading first.


**320 endpoints** across 32 path families.


## `/api/admin`  (49)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/admin/appeals` | ADMIN only | — (role only) | [AppealController.java:43](src/main/java/com/example/fitlink/appeal/controller/AppealController.java:43) |
| PATCH | `/api/admin/appeals/{appealId}/respond` | ADMIN only | — (role only) | [AppealController.java:48](src/main/java/com/example/fitlink/appeal/controller/AppealController.java:48) |
| GET | `/api/admin/class-issues/open` | ADMIN only | — (role only) | [ClassIssueReportController.java:30](src/main/java/com/example/fitlink/classissue/controller/ClassIssueReportController.java:30) |
| PATCH | `/api/admin/class-issues/{issueId}/resolve` | ADMIN only | — (role only) | [ClassIssueReportController.java:35](src/main/java/com/example/fitlink/classissue/controller/ClassIssueReportController.java:35) |
| GET | `/api/admin/coaches/flagged` | ADMIN only | — (role only) | [CoachCancellationStatusServiceImpl.java:67](src/main/java/com/example/fitlink/user/service/CoachCancellationStatusServiceImpl.java:67) |
| GET | `/api/admin/coaches/pending` | ADMIN only | — (role only) | [AdminApprovalController.java:51](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:51) |
| PATCH | `/api/admin/coaches/{coachProfileId}/approve` | ADMIN only | coach (public reads allowlisted) | [AdminApprovalController.java:56](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:56) |
| PATCH | `/api/admin/coaches/{coachProfileId}/gym-revenue-share` | ADMIN only | coach (public reads allowlisted) | [AdminApprovalController.java:68](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:68) |
| PATCH | `/api/admin/coaches/{coachProfileId}/reject` | ADMIN only | coach (public reads allowlisted) | [AdminApprovalController.java:61](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:61) |
| GET | `/api/admin/credit` | ADMIN only | — (role only) | [PlatformAccountController.java:40](src/main/java/com/example/fitlink/platform/controller/PlatformAccountController.java:40) |
| GET | `/api/admin/documents` | ADMIN only | — (role only) | [AdminDocumentReview.java:180](src/main/java/com/example/fitlink/admin/document/AdminDocumentReview.java:180) |
| GET | `/api/admin/documents/certification/{certId}` | ADMIN only | `certId` (route-keyed) | [AdminDocumentReview.java:186](src/main/java/com/example/fitlink/admin/document/AdminDocumentReview.java:186) |
| PATCH | `/api/admin/documents/certification/{certId}/review` | ADMIN only | `certId` (route-keyed) | [AdminDocumentReview.java:196](src/main/java/com/example/fitlink/admin/document/AdminDocumentReview.java:196) |
| GET | `/api/admin/documents/health-note/{noteId}` | ADMIN only | — (role only) | [AdminDocumentReview.java:191](src/main/java/com/example/fitlink/admin/document/AdminDocumentReview.java:191) |
| PATCH | `/api/admin/documents/health-note/{noteId}/review` | ADMIN only | — (role only) | [AdminDocumentReview.java:203](src/main/java/com/example/fitlink/admin/document/AdminDocumentReview.java:203) |
| GET | `/api/admin/gyms/pending` | ADMIN only | — (role only) | [AdminApprovalController.java:75](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:75) |
| PATCH | `/api/admin/gyms/{gymId}/approve` | ADMIN only | gym manager (public reads allowlisted) | [AdminApprovalController.java:80](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:80) |
| PATCH | `/api/admin/gyms/{gymId}/reject` | ADMIN only | gym manager (public reads allowlisted) | [AdminApprovalController.java:85](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:85) |
| GET | `/api/admin/loyalty-perks` | ADMIN only | session-pinned id | [LoyaltyPerkServiceImpl.java:203](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:203) |
| POST | `/api/admin/loyalty-perks` | ADMIN only | session-pinned id | [LoyaltyPerkServiceImpl.java:198](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:198) |
| PATCH | `/api/admin/loyalty-perks/{perkId}/toggle` | ADMIN only | `perkId` (route-keyed); session-pinned id | [LoyaltyPerkServiceImpl.java:208](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:208) |
| GET | `/api/admin/metrics` | ADMIN only | — (role only) | [AdminReportingController.java:19](src/main/java/com/example/fitlink/reporting/controller/AdminReportingController.java:19) |
| GET | `/api/admin/penalty-appeals` | ADMIN only | — (role only) | [PenaltyAppealServiceImpl.java:244](src/main/java/com/example/fitlink/penalty/service/PenaltyAppealServiceImpl.java:244) |
| PATCH | `/api/admin/penalty-appeals/{appealId}/respond` | ADMIN only | — (role only) | [PenaltyAppealServiceImpl.java:249](src/main/java/com/example/fitlink/penalty/service/PenaltyAppealServiceImpl.java:249) |
| GET | `/api/admin/promo-codes` | ADMIN only | — (role only) | [PromoCodeController.java:25](src/main/java/com/example/fitlink/promo/controller/PromoCodeController.java:25) |
| POST | `/api/admin/promo-codes` | ADMIN only | — (role only) | [PromoCodeController.java:20](src/main/java/com/example/fitlink/promo/controller/PromoCodeController.java:20) |
| GET | `/api/admin/promo-codes/usage` | ADMIN only | session-pinned id | [PromoRedemptionController.java:42](src/main/java/com/example/fitlink/promo/controller/PromoRedemptionController.java:42) |
| PATCH | `/api/admin/promo-codes/{promoCodeId}/toggle` | ADMIN only | — (role only) | [PromoCodeController.java:30](src/main/java/com/example/fitlink/promo/controller/PromoCodeController.java:30) |
| GET | `/api/admin/promo-codes/{promoCodeId}/usage` | ADMIN only | session-pinned id | [PromoRedemptionController.java:37](src/main/java/com/example/fitlink/promo/controller/PromoRedemptionController.java:37) |
| GET | `/api/admin/qr` | ADMIN only | — (role only) | [QrAdminController.java:70](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:70) |
| GET | `/api/admin/qr/alerts` | ADMIN only | — (role only) | [QrAdminController.java:96](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:96) |
| GET | `/api/admin/qr/stats` | ADMIN only | — (role only) | [QrAdminController.java:53](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:53) |
| GET | `/api/admin/qr/{publicId}` | ADMIN only | — (role only) | [QrAdminController.java:83](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:83) |
| POST | `/api/admin/qr/{publicId}/regenerate` | ADMIN only | — (role only) | [QrAdminController.java:117](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:117) |
| POST | `/api/admin/qr/{publicId}/revoke` | ADMIN only | — (role only) | [QrAdminController.java:107](src/main/java/com/example/fitlink/qr/controller/QrAdminController.java:107) |
| GET | `/api/admin/reviews/pending` | ADMIN only | — (role only) | [ReviewModerationController.java:19](src/main/java/com/example/fitlink/rating/controller/ReviewModerationController.java:19) |
| PATCH | `/api/admin/reviews/{reviewType}/{id}/approve` | ADMIN only | — (role only) | [ReviewModerationController.java:24](src/main/java/com/example/fitlink/rating/controller/ReviewModerationController.java:24) |
| PATCH | `/api/admin/reviews/{reviewType}/{id}/reject` | ADMIN only | — (role only) | [ReviewModerationController.java:30](src/main/java/com/example/fitlink/rating/controller/ReviewModerationController.java:30) |
| GET | `/api/admin/session-count-options` | ADMIN only | — (role only) | [SessionCountOptionServiceImpl.java:79](src/main/java/com/example/fitlink/pkg/service/SessionCountOptionServiceImpl.java:79) |
| POST | `/api/admin/session-count-options` | ADMIN only | — (role only) | [SessionCountOptionServiceImpl.java:84](src/main/java/com/example/fitlink/pkg/service/SessionCountOptionServiceImpl.java:84) |
| PATCH | `/api/admin/session-count-options/{id}` | ADMIN only | — (role only) | [SessionCountOptionServiceImpl.java:89](src/main/java/com/example/fitlink/pkg/service/SessionCountOptionServiceImpl.java:89) |
| POST | `/api/admin/session-types` | ADMIN only | — (role only) | [SessionTypeController.java:22](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:22) |
| GET | `/api/admin/specialties` | ADMIN only | — (role only) | [SpecialtyController.java:25](src/main/java/com/example/fitlink/specialty/controller/SpecialtyController.java:25) |
| POST | `/api/admin/specialties` | ADMIN only | — (role only) | [SpecialtyController.java:30](src/main/java/com/example/fitlink/specialty/controller/SpecialtyController.java:30) |
| PATCH | `/api/admin/specialties/{specialtyId}` | ADMIN only | — (role only) | [SpecialtyController.java:35](src/main/java/com/example/fitlink/specialty/controller/SpecialtyController.java:35) |
| GET | `/api/admin/top-performers` | ADMIN only | — (role only) | [AdminReportingController.java:26](src/main/java/com/example/fitlink/reporting/controller/AdminReportingController.java:26) |
| GET | `/api/admin/users` | ADMIN only | — (role only) | [AdminApprovalController.java:25](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:25) |
| PATCH | `/api/admin/users/{userId}/status` | ADMIN only | session user | [AdminApprovalController.java:33](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:33) |
| PATCH | `/api/admin/users/{userId}/suspend` | ADMIN only | session user | [AdminApprovalController.java:43](src/main/java/com/example/fitlink/admin/controller/AdminApprovalController.java:43) |

## `/api/applications`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| PATCH | `/api/applications/{applicationId}/review` | GYM | `applicationId` (route-keyed); session-pinned id | [CoachApplicationController.java:39](src/main/java/com/example/fitlink/gym/controller/CoachApplicationController.java:39) |

## `/api/auth`  (13)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/auth/admin/admins` | ADMIN only | — (role only) | [AuthController.java:156](src/main/java/com/example/fitlink/user/controller/AuthController.java:156) |
| POST | `/api/auth/forgot-password` | CLIENT + COACH + GYM | — (role only) | [PasswordReset.java:298](src/main/java/com/example/fitlink/user/reset/PasswordReset.java:298) |
| POST | `/api/auth/google` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:72](src/main/java/com/example/fitlink/user/controller/AuthController.java:72) |
| POST | `/api/auth/google/link` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:104](src/main/java/com/example/fitlink/user/controller/AuthController.java:104) |
| POST | `/api/auth/google/session` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:86](src/main/java/com/example/fitlink/user/controller/AuthController.java:86) |
| POST | `/api/auth/login/password` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:118](src/main/java/com/example/fitlink/user/controller/AuthController.java:118) |
| POST | `/api/auth/logout` | CLIENT + COACH + GYM | — (role only) | [SessionController.java:50](src/main/java/com/example/fitlink/auth/web/SessionController.java:50) |
| POST | `/api/auth/logout-all` | CLIENT + COACH + GYM | — (role only) | [SessionController.java:63](src/main/java/com/example/fitlink/auth/web/SessionController.java:63) |
| GET | `/api/auth/me` | CLIENT + COACH + GYM | — (role only) | [SessionController.java:42](src/main/java/com/example/fitlink/auth/web/SessionController.java:42) |
| POST | `/api/auth/register/client` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:42](src/main/java/com/example/fitlink/user/controller/AuthController.java:42) |
| POST | `/api/auth/register/coach` | CLIENT + COACH + GYM | — (role only) | [AuthController.java:54](src/main/java/com/example/fitlink/user/controller/AuthController.java:54) |
| POST | `/api/auth/reset-password` | CLIENT + COACH + GYM | — (role only) | [PasswordReset.java:313](src/main/java/com/example/fitlink/user/reset/PasswordReset.java:313) |
| GET | `/api/auth/sessions` | CLIENT + COACH + GYM | — (role only) | [SessionController.java:72](src/main/java/com/example/fitlink/auth/web/SessionController.java:72) |

## `/api/bookings`  (20)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/bookings` | CLIENT | session-pinned id | [BookingController.java:36](src/main/java/com/example/fitlink/booking/controller/BookingController.java:36) |
| GET | `/api/bookings/client/{clientProfileId}` | CLIENT + COACH | client (or provider by relationship); session-pinned id | [BookingController.java:59](src/main/java/com/example/fitlink/booking/controller/BookingController.java:59) |
| GET | `/api/bookings/coach/{coachProfileId}` | COACH | coach (public reads allowlisted); session-pinned id | [BookingController.java:64](src/main/java/com/example/fitlink/booking/controller/BookingController.java:64) |
| GET | `/api/bookings/gym/{gymId}/pending-assignments` | GYM | gym manager (public reads allowlisted); session-pinned id | [BookingController.java:140](src/main/java/com/example/fitlink/booking/controller/BookingController.java:140) |
| GET | `/api/bookings/{bookingId}` | CLIENT + COACH + GYM | booking party; session-pinned id | [BookingController.java:54](src/main/java/com/example/fitlink/booking/controller/BookingController.java:54) |
| PATCH | `/api/bookings/{bookingId}/calendar-event` | CLIENT + COACH | booking party; session-pinned id | [BookingController.java:47](src/main/java/com/example/fitlink/booking/controller/BookingController.java:47) |
| PATCH | `/api/bookings/{bookingId}/cancel` | CLIENT | booking party; session-pinned id | [BookingController.java:69](src/main/java/com/example/fitlink/booking/controller/BookingController.java:69) |
| PATCH | `/api/bookings/{bookingId}/coach-cancel` | COACH | booking party; session-pinned id | [BookingController.java:84](src/main/java/com/example/fitlink/booking/controller/BookingController.java:84) |
| PATCH | `/api/bookings/{bookingId}/complete` | COACH | booking party; session-pinned id | [BookingController.java:103](src/main/java/com/example/fitlink/booking/controller/BookingController.java:103) |
| PATCH | `/api/bookings/{bookingId}/confirm-assignment` | COACH | booking party; session-pinned id | [BookingController.java:145](src/main/java/com/example/fitlink/booking/controller/BookingController.java:145) |
| PATCH | `/api/bookings/{bookingId}/payment/confirm` | COACH + GYM | booking party | [CashPaymentController.java:44](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:44) |
| PATCH | `/api/bookings/{bookingId}/payment/reject` | COACH + GYM | booking party | [CashPaymentController.java:49](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:49) |
| POST | `/api/bookings/{bookingId}/rating` | CLIENT | booking party; session-pinned id | [CoachRatingController.java:30](src/main/java/com/example/fitlink/rating/controller/CoachRatingController.java:30) |
| PATCH | `/api/bookings/{bookingId}/reassign-coach` | GYM | booking party; session-pinned id | [BookingController.java:150](src/main/java/com/example/fitlink/booking/controller/BookingController.java:150) |
| GET | `/api/bookings/{bookingId}/reschedule-requests` | CLIENT + COACH | booking party; session-pinned id | [RescheduleServiceImpl.java:419](src/main/java/com/example/fitlink/reschedule/service/RescheduleServiceImpl.java:419) |
| POST | `/api/bookings/{bookingId}/reschedule-requests` | CLIENT | booking party; session-pinned id | [RescheduleServiceImpl.java:407](src/main/java/com/example/fitlink/reschedule/service/RescheduleServiceImpl.java:407) |
| GET | `/api/bookings/{bookingId}/session-note` | COACH | booking party; session-pinned id | [BookingController.java:131](src/main/java/com/example/fitlink/booking/controller/BookingController.java:131) |
| PUT | `/api/bookings/{bookingId}/session-note` | COACH | booking party; session-pinned id | [BookingController.java:122](src/main/java/com/example/fitlink/booking/controller/BookingController.java:122) |
| GET | `/api/bookings/{bookingId}/workout-log` | CLIENT + COACH | booking party | [WorkoutLogServiceImpl.java:134](src/main/java/com/example/fitlink/workout/service/WorkoutLogServiceImpl.java:134) |
| GET | `/api/bookings/{bookingId}/workout-plan` | CLIENT + COACH | booking party | [WorkoutPlanController.java:26](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanController.java:26) |

## `/api/class-registrations`  (5)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/class-registrations/{classRegId}/dispute` | CLIENT | registration party | [DisputeController.java:78](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:78) |
| POST | `/api/class-registrations/{classRegId}/dispute` | CLIENT | registration party | [DisputeController.java:70](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:70) |
| POST | `/api/class-registrations/{classRegistrationId}/rating` | CLIENT | registration party; session-pinned id | [GymRatingController.java:29](src/main/java/com/example/fitlink/rating/controller/GymRatingController.java:29) |
| PATCH | `/api/class-registrations/{registrationId}/payment/confirm` | COACH + GYM | registration party | [CashPaymentController.java:54](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:54) |
| PATCH | `/api/class-registrations/{registrationId}/payment/reject` | COACH + GYM | registration party | [CashPaymentController.java:59](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:59) |

## `/api/classes`  (7)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/classes` | CLIENT + COACH + GYM | session-pinned id | [ClassScheduleController.java:51](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:51) |
| GET | `/api/classes/{classScheduleId}` | CLIENT + COACH + GYM | `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:60](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:60) |
| GET | `/api/classes/{classScheduleId}/registrations` | COACH + GYM | `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:140](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:140) |
| POST | `/api/classes/{classScheduleId}/registrations` | CLIENT | `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:74](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:74) |
| DELETE | `/api/classes/{classScheduleId}/registrations/{clientProfileId}` | CLIENT | `classScheduleId` (route-keyed); client (or provider by relationship); session-pinned id | [ClassScheduleController.java:84](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:84) |
| PATCH | `/api/classes/{classScheduleId}/registrations/{clientProfileId}/attend` | COACH + GYM | `classScheduleId` (route-keyed); client (or provider by relationship); session-pinned id | [ClassScheduleController.java:93](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:93) |
| PATCH | `/api/classes/{classScheduleId}/slots` | COACH + GYM | `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:101](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:101) |

## `/api/client-memberships`  (6)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/client-memberships/purchase` | CLIENT | session-pinned id | [ClientMembershipController.java:26](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:26) |
| GET | `/api/client-memberships/{clientMembershipId}/dispute` | CLIENT | membership party | [DisputeController.java:114](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:114) |
| POST | `/api/client-memberships/{clientMembershipId}/dispute` | CLIENT | membership party | [DisputeController.java:106](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:106) |
| PATCH | `/api/client-memberships/{clientMembershipId}/payment/confirm` | COACH + GYM | membership party; session-pinned id | [ClientMembershipController.java:41](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:41) |
| PATCH | `/api/client-memberships/{clientMembershipId}/payment/reject` | COACH + GYM | membership party; session-pinned id | [ClientMembershipController.java:46](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:46) |
| POST | `/api/client-memberships/{clientMembershipId}/rating` | CLIENT | membership party; session-pinned id | [GymRatingController.java:39](src/main/java/com/example/fitlink/rating/controller/GymRatingController.java:39) |

## `/api/client-packages`  (7)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/client-packages/purchase` | CLIENT | session-pinned id | [ClientPackageController.java:25](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:25) |
| PATCH | `/api/client-packages/{clientPackageId}/assign-coach` | GYM | package party; session-pinned id | [ClientPackageController.java:71](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:71) |
| GET | `/api/client-packages/{clientPackageId}/dispute` | CLIENT | package party | [DisputeController.java:98](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:98) |
| POST | `/api/client-packages/{clientPackageId}/dispute` | CLIENT | package party | [DisputeController.java:90](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:90) |
| PATCH | `/api/client-packages/{clientPackageId}/payment/confirm` | COACH + GYM | package party; session-pinned id | [ClientPackageController.java:61](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:61) |
| PATCH | `/api/client-packages/{clientPackageId}/payment/reject` | COACH + GYM | package party; session-pinned id | [ClientPackageController.java:66](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:66) |
| POST | `/api/client-packages/{clientPackageId}/rating` | CLIENT | package party; session-pinned id | [PackageRatingController.java:22](src/main/java/com/example/fitlink/rating/controller/PackageRatingController.java:22) |

## `/api/clients`  (35)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/clients/search` | COACH + GYM | — (role only) | [ClientController.java:30](src/main/java/com/example/fitlink/user/controller/ClientController.java:30) |
| GET | `/api/clients/{clientProfileId}` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientController.java:23](src/main/java/com/example/fitlink/user/controller/ClientController.java:23) |
| PUT | `/api/clients/{clientProfileId}/bookings/{bookingId}/workout-log` | CLIENT | client (or provider by relationship); booking party | [WorkoutLogServiceImpl.java:125](src/main/java/com/example/fitlink/workout/service/WorkoutLogServiceImpl.java:125) |
| GET | `/api/clients/{clientProfileId}/class-registrations` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [ClassScheduleController.java:169](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:169) |
| GET | `/api/clients/{clientProfileId}/diet/days/{planDate}` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientDietPlanController.java:34](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:34) |
| GET | `/api/clients/{clientProfileId}/diet/plans` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientDietPlanController.java:28](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:28) |
| PATCH | `/api/clients/{clientProfileId}/diet/plans/{planId}/complete` | CLIENT | client (or provider by relationship); `planId` (route-keyed) | [ClientDietPlanController.java:53](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:53) |
| GET | `/api/clients/{clientProfileId}/diet/requests` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientDietPlanController.java:59](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:59) |
| POST | `/api/clients/{clientProfileId}/diet/requests` | CLIENT | client (or provider by relationship) | [ClientDietPlanController.java:64](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:64) |
| DELETE | `/api/clients/{clientProfileId}/diet/requests/{requestId}` | CLIENT | client (or provider by relationship); `requestId` (route-keyed) | [ClientDietPlanController.java:72](src/main/java/com/example/fitlink/nutrition/controller/ClientDietPlanController.java:72) |
| GET | `/api/clients/{clientProfileId}/grocery/days/{listDate}` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientGroceryListController.java:35](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:35) |
| GET | `/api/clients/{clientProfileId}/grocery/lists` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientGroceryListController.java:29](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:29) |
| PATCH | `/api/clients/{clientProfileId}/grocery/lists/{listId}/complete` | CLIENT | client (or provider by relationship); `listId` (route-keyed) | [ClientGroceryListController.java:58](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:58) |
| PATCH | `/api/clients/{clientProfileId}/grocery/lists/{listId}/items/{itemId}/purchased` | CLIENT | client (or provider by relationship); `listId` (route-keyed); `itemId` (route-keyed) | [ClientGroceryListController.java:50](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:50) |
| GET | `/api/clients/{clientProfileId}/grocery/requests` | CLIENT + COACH + GYM | client (or provider by relationship) | [ClientGroceryListController.java:64](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:64) |
| POST | `/api/clients/{clientProfileId}/grocery/requests` | CLIENT | client (or provider by relationship) | [ClientGroceryListController.java:70](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:70) |
| DELETE | `/api/clients/{clientProfileId}/grocery/requests/{requestId}` | CLIENT | client (or provider by relationship); `requestId` (route-keyed) | [ClientGroceryListController.java:78](src/main/java/com/example/fitlink/nutrition/controller/ClientGroceryListController.java:78) |
| GET | `/api/clients/{clientProfileId}/health/metrics` | CLIENT + COACH + GYM | client (or provider by relationship) | [HealthController.java:31](src/main/java/com/example/fitlink/health/controller/HealthController.java:31) |
| POST | `/api/clients/{clientProfileId}/health/metrics` | CLIENT | client (or provider by relationship) | [HealthController.java:22](src/main/java/com/example/fitlink/health/controller/HealthController.java:22) |
| GET | `/api/clients/{clientProfileId}/health/notes` | CLIENT + COACH + GYM | client (or provider by relationship) | [HealthController.java:45](src/main/java/com/example/fitlink/health/controller/HealthController.java:45) |
| POST | `/api/clients/{clientProfileId}/health/notes` | CLIENT | client (or provider by relationship) | [HealthController.java:37](src/main/java/com/example/fitlink/health/controller/HealthController.java:37) |
| GET | `/api/clients/{clientProfileId}/inquiries` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [CoachInquiryController.java:36](src/main/java/com/example/fitlink/inquiry/controller/CoachInquiryController.java:36) |
| GET | `/api/clients/{clientProfileId}/loyalty-redemptions` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [LoyaltyPerkServiceImpl.java:248](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:248) |
| GET | `/api/clients/{clientProfileId}/memberships` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [ClientMembershipController.java:51](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:51) |
| GET | `/api/clients/{clientProfileId}/my-ratings` | CLIENT + COACH + GYM | client (or provider by relationship) | [MyRatingsController.java:19](src/main/java/com/example/fitlink/rating/controller/MyRatingsController.java:19) |
| GET | `/api/clients/{clientProfileId}/packages` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [ClientPackageController.java:33](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:33) |
| GET | `/api/clients/{clientProfileId}/penalty/charges` | CLIENT + COACH + GYM | client (or provider by relationship) | [PenaltyController.java:19](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:19) |
| POST | `/api/clients/{clientProfileId}/penalty/pay` | CLIENT | client (or provider by relationship) | [PenaltyController.java:25](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:25) |
| POST | `/api/clients/{clientProfileId}/penalty/redeem` | CLIENT | client (or provider by relationship) | [PenaltyController.java:34](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:34) |
| GET | `/api/clients/{clientProfileId}/referral-summary` | CLIENT + COACH + GYM | client (or provider by relationship) | [ReferralServiceImpl.java:111](src/main/java/com/example/fitlink/referral/service/ReferralServiceImpl.java:111) |
| GET | `/api/clients/{clientProfileId}/review-eligibility` | CLIENT + COACH + GYM | client (or provider by relationship); session-pinned id | [CoachRatingController.java:46](src/main/java/com/example/fitlink/rating/controller/CoachRatingController.java:46) |
| GET | `/api/clients/{clientProfileId}/workout-plan-requests` | CLIENT + COACH + GYM | client (or provider by relationship) | [WorkoutPlanRequestController.java:28](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanRequestController.java:28) |
| POST | `/api/clients/{clientProfileId}/workout-plan-requests/bookings/{bookingId}` | CLIENT | client (or provider by relationship); booking party | [WorkoutPlanRequestController.java:34](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanRequestController.java:34) |
| GET | `/api/clients/{clientProfileId}/workout-plan-requests/sessions` | CLIENT + COACH + GYM | client (or provider by relationship) | [WorkoutPlanRequestController.java:22](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanRequestController.java:22) |
| DELETE | `/api/clients/{clientProfileId}/workout-plan-requests/{requestId}` | CLIENT | client (or provider by relationship); `requestId` (route-keyed) | [WorkoutPlanRequestController.java:42](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanRequestController.java:42) |

## `/api/coaches`  (67)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/coaches/recommended` | CLIENT | session-pinned id | [CoachController.java:54](src/main/java/com/example/fitlink/user/controller/CoachController.java:54) |
| GET | `/api/coaches/search` | CLIENT + COACH + GYM | session-pinned id | [CoachController.java:37](src/main/java/com/example/fitlink/user/controller/CoachController.java:37) |
| GET | `/api/coaches/user/{userId}` | CLIENT + COACH + GYM | session user; session-pinned id | [CoachController.java:27](src/main/java/com/example/fitlink/user/controller/CoachController.java:27) |
| GET | `/api/coaches/{coachProfileId}` | CLIENT + COACH + GYM | coach (public reads allowlisted); session-pinned id | [CoachController.java:22](src/main/java/com/example/fitlink/user/controller/CoachController.java:22) |
| PATCH | `/api/coaches/{coachProfileId}/acknowledge-rejection` | COACH | coach (public reads allowlisted); session-pinned id | [CoachController.java:88](src/main/java/com/example/fitlink/user/controller/CoachController.java:88) |
| GET | `/api/coaches/{coachProfileId}/applications` | COACH | coach (public reads allowlisted); session-pinned id | [CoachApplicationController.java:51](src/main/java/com/example/fitlink/gym/controller/CoachApplicationController.java:51) |
| GET | `/api/coaches/{coachProfileId}/availability` | CLIENT + COACH + GYM | coach (public reads allowlisted) | [AvailabilityController.java:33](src/main/java/com/example/fitlink/booking/controller/AvailabilityController.java:33) |
| POST | `/api/coaches/{coachProfileId}/availability` | COACH | coach (public reads allowlisted) | [AvailabilityController.java:24](src/main/java/com/example/fitlink/booking/controller/AvailabilityController.java:24) |
| GET | `/api/coaches/{coachProfileId}/availability/all` | COACH | coach (public reads allowlisted) | [AvailabilityController.java:42](src/main/java/com/example/fitlink/booking/controller/AvailabilityController.java:42) |
| DELETE | `/api/coaches/{coachProfileId}/availability/{slotId}` | COACH | coach (public reads allowlisted); `slotId` (route-keyed) | [AvailabilityController.java:59](src/main/java/com/example/fitlink/booking/controller/AvailabilityController.java:59) |
| PATCH | `/api/coaches/{coachProfileId}/availability/{slotId}` | COACH | coach (public reads allowlisted); `slotId` (route-keyed) | [AvailabilityController.java:51](src/main/java/com/example/fitlink/booking/controller/AvailabilityController.java:51) |
| PUT | `/api/coaches/{coachProfileId}/bookings/{bookingId}/workout-plan` | COACH | coach (public reads allowlisted); booking party | [WorkoutPlanController.java:17](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanController.java:17) |
| POST | `/api/coaches/{coachProfileId}/bookings/{bookingId}/workout-plan/apply-template` | COACH | coach (public reads allowlisted); booking party; the body's `templateId` is checked in the service (since 2026-09-15) | [WorkoutTemplateController.java:45](src/main/java/com/example/fitlink/workout/controller/WorkoutTemplateController.java:45) |
| GET | `/api/coaches/{coachProfileId}/cancellation-status` | COACH | coach (public reads allowlisted) | [CoachCancellationStatusServiceImpl.java:62](src/main/java/com/example/fitlink/user/service/CoachCancellationStatusServiceImpl.java:62) |
| GET | `/api/coaches/{coachProfileId}/certifications` | CLIENT + COACH + GYM | coach (public reads allowlisted) | [CoachCertificationService.java:79](src/main/java/com/example/fitlink/certification/service/CoachCertificationService.java:79) |
| POST | `/api/coaches/{coachProfileId}/certifications` | COACH | coach (public reads allowlisted) | [CoachCertificationService.java:87](src/main/java/com/example/fitlink/certification/service/CoachCertificationService.java:87) |
| DELETE | `/api/coaches/{coachProfileId}/certifications/{certId}` | COACH | coach (public reads allowlisted); `certId` (route-keyed) | [CoachCertificationService.java:97](src/main/java/com/example/fitlink/certification/service/CoachCertificationService.java:97) |
| GET | `/api/coaches/{coachProfileId}/classes` | CLIENT + COACH + GYM | coach (public reads allowlisted); session-pinned id | [ClassScheduleController.java:164](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:164) |
| GET | `/api/coaches/{coachProfileId}/diet-templates` | COACH | coach (public reads allowlisted) | [DietTemplateController.java:20](src/main/java/com/example/fitlink/nutrition/controller/DietTemplateController.java:20) |
| POST | `/api/coaches/{coachProfileId}/diet-templates` | COACH | coach (public reads allowlisted) | [DietTemplateController.java:25](src/main/java/com/example/fitlink/nutrition/controller/DietTemplateController.java:25) |
| DELETE | `/api/coaches/{coachProfileId}/diet-templates/{templateId}` | COACH | coach (public reads allowlisted); `templateId` (route-keyed) | [DietTemplateController.java:40](src/main/java/com/example/fitlink/nutrition/controller/DietTemplateController.java:40) |
| PUT | `/api/coaches/{coachProfileId}/diet-templates/{templateId}` | COACH | coach (public reads allowlisted); `templateId` (route-keyed) | [DietTemplateController.java:33](src/main/java/com/example/fitlink/nutrition/controller/DietTemplateController.java:33) |
| GET | `/api/coaches/{coachProfileId}/diet/plans` | COACH | coach (public reads allowlisted) | [CoachDietPlanController.java:29](src/main/java/com/example/fitlink/nutrition/controller/CoachDietPlanController.java:29) |
| PUT | `/api/coaches/{coachProfileId}/diet/plans` | COACH | coach (public reads allowlisted) | [CoachDietPlanController.java:37](src/main/java/com/example/fitlink/nutrition/controller/CoachDietPlanController.java:37) |
| GET | `/api/coaches/{coachProfileId}/diet/requests` | COACH | coach (public reads allowlisted) | [CoachDietPlanController.java:21](src/main/java/com/example/fitlink/nutrition/controller/CoachDietPlanController.java:21) |
| PATCH | `/api/coaches/{coachProfileId}/diet/requests/{requestId}/decline` | COACH | coach (public reads allowlisted); `requestId` (route-keyed) | [CoachDietPlanController.java:44](src/main/java/com/example/fitlink/nutrition/controller/CoachDietPlanController.java:44) |
| GET | `/api/coaches/{coachProfileId}/earnings` | COACH | coach (public reads allowlisted) | [CoachReportingController.java:30](src/main/java/com/example/fitlink/reporting/controller/CoachReportingController.java:30) |
| GET | `/api/coaches/{coachProfileId}/earnings/export` | COACH | coach (public reads allowlisted) | [CoachReportingController.java:46](src/main/java/com/example/fitlink/reporting/controller/CoachReportingController.java:46) |
| GET | `/api/coaches/{coachProfileId}/grocery-templates` | COACH | coach (public reads allowlisted) | [GroceryTemplateController.java:20](src/main/java/com/example/fitlink/nutrition/controller/GroceryTemplateController.java:20) |
| POST | `/api/coaches/{coachProfileId}/grocery-templates` | COACH | coach (public reads allowlisted) | [GroceryTemplateController.java:25](src/main/java/com/example/fitlink/nutrition/controller/GroceryTemplateController.java:25) |
| DELETE | `/api/coaches/{coachProfileId}/grocery-templates/{templateId}` | COACH | coach (public reads allowlisted); `templateId` (route-keyed) | [GroceryTemplateController.java:40](src/main/java/com/example/fitlink/nutrition/controller/GroceryTemplateController.java:40) |
| PUT | `/api/coaches/{coachProfileId}/grocery-templates/{templateId}` | COACH | coach (public reads allowlisted); `templateId` (route-keyed) | [GroceryTemplateController.java:33](src/main/java/com/example/fitlink/nutrition/controller/GroceryTemplateController.java:33) |
| GET | `/api/coaches/{coachProfileId}/grocery/lists` | COACH | coach (public reads allowlisted) | [CoachGroceryListController.java:29](src/main/java/com/example/fitlink/nutrition/controller/CoachGroceryListController.java:29) |
| PUT | `/api/coaches/{coachProfileId}/grocery/lists` | COACH | coach (public reads allowlisted) | [CoachGroceryListController.java:37](src/main/java/com/example/fitlink/nutrition/controller/CoachGroceryListController.java:37) |
| GET | `/api/coaches/{coachProfileId}/grocery/requests` | COACH | coach (public reads allowlisted) | [CoachGroceryListController.java:21](src/main/java/com/example/fitlink/nutrition/controller/CoachGroceryListController.java:21) |
| PATCH | `/api/coaches/{coachProfileId}/grocery/requests/{requestId}/decline` | COACH | coach (public reads allowlisted); `requestId` (route-keyed) | [CoachGroceryListController.java:44](src/main/java/com/example/fitlink/nutrition/controller/CoachGroceryListController.java:44) |
| GET | `/api/coaches/{coachProfileId}/inquiries` | COACH | coach (public reads allowlisted); session-pinned id | [CoachInquiryController.java:31](src/main/java/com/example/fitlink/inquiry/controller/CoachInquiryController.java:31) |
| POST | `/api/coaches/{coachProfileId}/inquiries` | CLIENT | coach (public reads allowlisted); session-pinned id | [CoachInquiryController.java:23](src/main/java/com/example/fitlink/inquiry/controller/CoachInquiryController.java:23) |
| GET | `/api/coaches/{coachProfileId}/invitations` | COACH | coach (public reads allowlisted) | [GymInvitationController.java:27](src/main/java/com/example/fitlink/invitation/controller/GymInvitationController.java:27) |
| GET | `/api/coaches/{coachProfileId}/loyalty-perks/analytics` | COACH | coach (public reads allowlisted); session-pinned id | [LoyaltyPerkServiceImpl.java:261](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:261) |
| GET | `/api/coaches/{coachProfileId}/nutrition-eligibility` | COACH | coach (public reads allowlisted) | [NutritionEligibility.java:99](src/main/java/com/example/fitlink/certification/service/NutritionEligibility.java:99) |
| GET | `/api/coaches/{coachProfileId}/operational-stats` | COACH | coach (public reads allowlisted) | [CoachReportingController.java:38](src/main/java/com/example/fitlink/reporting/controller/CoachReportingController.java:38) |
| GET | `/api/coaches/{coachProfileId}/package-cancellations/pending` | COACH | coach (public reads allowlisted) | [PackageCancellationController.java:19](src/main/java/com/example/fitlink/pkg/controller/PackageCancellationController.java:19) |
| GET | `/api/coaches/{coachProfileId}/package-clients` | COACH | coach (public reads allowlisted); session-pinned id | [ClientPackageController.java:38](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:38) |
| GET | `/api/coaches/{coachProfileId}/package-payments/pending` | COACH | coach (public reads allowlisted); session-pinned id | [ClientPackageController.java:49](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:49) |
| GET | `/api/coaches/{coachProfileId}/package-ratings` | CLIENT + COACH + GYM | coach (public reads allowlisted); session-pinned id | [PackageRatingController.java:31](src/main/java/com/example/fitlink/rating/controller/PackageRatingController.java:31) |
| GET | `/api/coaches/{coachProfileId}/packages` | CLIENT + COACH + GYM | coach (public reads allowlisted) | [CoachPackageController.java:27](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:27) |
| POST | `/api/coaches/{coachProfileId}/packages` | COACH | coach (public reads allowlisted) | [CoachPackageController.java:20](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:20) |
| GET | `/api/coaches/{coachProfileId}/penalty/balance` | COACH | coach (public reads allowlisted) | [PenaltyController.java:92](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:92) |
| GET | `/api/coaches/{coachProfileId}/penalty/charges` | COACH | coach (public reads allowlisted) | [PenaltyController.java:87](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:87) |
| GET | `/api/coaches/{coachProfileId}/penalty/compensation` | COACH | coach (public reads allowlisted) | [PenaltyController.java:98](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:98) |
| POST | `/api/coaches/{coachProfileId}/penalty/pay` | COACH | coach (public reads allowlisted) | [PenaltyController.java:105](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:105) |
| POST | `/api/coaches/{coachProfileId}/penalty/redeem` | COACH | coach (public reads allowlisted) | [PenaltyController.java:112](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:112) |
| GET | `/api/coaches/{coachProfileId}/portfolio` | COACH | coach (public reads allowlisted) | [CoachPortfolioServiceImpl.java:67](src/main/java/com/example/fitlink/portfolio/service/CoachPortfolioServiceImpl.java:67) |
| POST | `/api/coaches/{coachProfileId}/portfolio` | COACH | coach (public reads allowlisted) | [CoachPortfolioServiceImpl.java:72](src/main/java/com/example/fitlink/portfolio/service/CoachPortfolioServiceImpl.java:72) |
| DELETE | `/api/coaches/{coachProfileId}/portfolio/{photoId}` | COACH | coach (public reads allowlisted); `photoId` (route-keyed) | [CoachPortfolioServiceImpl.java:78](src/main/java/com/example/fitlink/portfolio/service/CoachPortfolioServiceImpl.java:78) |
| GET | `/api/coaches/{coachProfileId}/pricing` | CLIENT + COACH + GYM | coach (public reads allowlisted) | [SessionTypeController.java:27](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:27) |
| PUT | `/api/coaches/{coachProfileId}/pricing` | COACH | coach (public reads allowlisted) | [SessionTypeController.java:32](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:32) |
| PUT | `/api/coaches/{coachProfileId}/profile` | COACH | coach (public reads allowlisted); session-pinned id | [CoachController.java:81](src/main/java/com/example/fitlink/user/controller/CoachController.java:81) |
| GET | `/api/coaches/{coachProfileId}/ratings` | CLIENT + COACH + GYM | coach (public reads allowlisted); session-pinned id | [CoachRatingController.java:39](src/main/java/com/example/fitlink/rating/controller/CoachRatingController.java:39) |
| GET | `/api/coaches/{coachProfileId}/session-payments/pending` | COACH | coach (public reads allowlisted) | [CashPaymentController.java:24](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:24) |
| PUT | `/api/coaches/{coachProfileId}/specialties` | COACH | coach (public reads allowlisted); session-pinned id | [CoachController.java:74](src/main/java/com/example/fitlink/user/controller/CoachController.java:74) |
| GET | `/api/coaches/{coachProfileId}/working-hours` | CLIENT + COACH + GYM | coach (public reads allowlisted) | [WorkingHoursController.java:17](src/main/java/com/example/fitlink/workinghours/controller/WorkingHoursController.java:17) |
| PUT | `/api/coaches/{coachProfileId}/working-hours` | COACH | coach (public reads allowlisted) | [WorkingHoursController.java:24](src/main/java/com/example/fitlink/workinghours/controller/WorkingHoursController.java:24) |
| GET | `/api/coaches/{coachProfileId}/workout-plan-requests` | COACH | coach (public reads allowlisted) | [WorkoutPlanRequestController.java:50](src/main/java/com/example/fitlink/workout/controller/WorkoutPlanRequestController.java:50) |
| GET | `/api/coaches/{coachProfileId}/workout-templates` | COACH | coach (public reads allowlisted) | [WorkoutTemplateController.java:30](src/main/java/com/example/fitlink/workout/controller/WorkoutTemplateController.java:30) |
| POST | `/api/coaches/{coachProfileId}/workout-templates` | COACH | coach (public reads allowlisted) | [WorkoutTemplateController.java:22](src/main/java/com/example/fitlink/workout/controller/WorkoutTemplateController.java:22) |
| DELETE | `/api/coaches/{coachProfileId}/workout-templates/{templateId}` | COACH | coach (public reads allowlisted); `templateId` (route-keyed, added 2026-09-15) | [WorkoutTemplateController.java:36](src/main/java/com/example/fitlink/workout/controller/WorkoutTemplateController.java:36) |

## `/api/disputes`  (5)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/disputes` | CLIENT | — (role only) | [DisputeController.java:24](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:24) |
| GET | `/api/disputes/booking/{bookingId}` | CLIENT + COACH + GYM | booking party | [DisputeController.java:55](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:55) |
| GET | `/api/disputes/open` | ADMIN only | — (role only) | [DisputeController.java:35](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:35) |
| PATCH | `/api/disputes/{disputeId}/redeem` | CLIENT | dispute party | [DisputeController.java:63](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:63) |
| PATCH | `/api/disputes/{disputeId}/resolve` | ADMIN only | dispute party | [DisputeController.java:29](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:29) |

## `/api/fitness`  (4)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/fitness/connections` | CLIENT | session-pinned id | [FitnessConnectionController.java:114](src/main/java/com/example/fitlink/fitness/controller/FitnessConnectionController.java:114) |
| DELETE | `/api/fitness/{provider}` | CLIENT | session-pinned id | [FitnessConnectionController.java:124](src/main/java/com/example/fitlink/fitness/controller/FitnessConnectionController.java:124) |
| GET | `/api/fitness/{provider}/callback` | CLIENT | session-pinned id | [FitnessConnectionController.java:80](src/main/java/com/example/fitlink/fitness/controller/FitnessConnectionController.java:80) |
| POST | `/api/fitness/{provider}/connect` | CLIENT | session-pinned id | [FitnessConnectionController.java:54](src/main/java/com/example/fitlink/fitness/controller/FitnessConnectionController.java:54) |

## `/api/gyms`  (48)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/gyms/manager/{userId}` | GYM | session user | [GymController.java:52](src/main/java/com/example/fitlink/gym/controller/GymController.java:52) |
| POST | `/api/gyms/register` | GYM | — (role only) | [GymController.java:42](src/main/java/com/example/fitlink/gym/controller/GymController.java:42) |
| GET | `/api/gyms/search` | CLIENT + COACH + GYM | — (role only) | [GymController.java:62](src/main/java/com/example/fitlink/gym/controller/GymController.java:62) |
| GET | `/api/gyms/directory` | **PUBLIC** (no session, GET only — `SecurityConfig.PUBLIC_READS`, 2026-09-12) + CLIENT + COACH + GYM; approved gyms as id, name, city | — (role only) | [GymController.java](src/main/java/com/example/fitlink/gym/controller/GymController.java) |
| GET | `/api/gyms/{gymId}` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [GymController.java:47](src/main/java/com/example/fitlink/gym/controller/GymController.java:47) |
| PATCH | `/api/gyms/{gymId}` | GYM | gym manager (public reads allowlisted) | [GymController.java:70](src/main/java/com/example/fitlink/gym/controller/GymController.java:70) |
| PATCH | `/api/gyms/{gymId}/acknowledge-rejection` | GYM | gym manager (public reads allowlisted) | [GymController.java:77](src/main/java/com/example/fitlink/gym/controller/GymController.java:77) |
| GET | `/api/gyms/{gymId}/areas` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [GymAreaServiceImpl.java:115](src/main/java/com/example/fitlink/gym/service/GymAreaServiceImpl.java:115) |
| POST | `/api/gyms/{gymId}/areas` | GYM | gym manager (public reads allowlisted) | [GymAreaServiceImpl.java:120](src/main/java/com/example/fitlink/gym/service/GymAreaServiceImpl.java:120) |
| DELETE | `/api/gyms/{gymId}/areas/{areaId}` | GYM | gym manager (public reads allowlisted); `areaId` (route-keyed) | [GymAreaServiceImpl.java:126](src/main/java/com/example/fitlink/gym/service/GymAreaServiceImpl.java:126) |
| POST | `/api/gyms/{gymId}/areas/{areaId}/links` | GYM | gym manager (public reads allowlisted); `areaId` (route-keyed) | [GymAreaServiceImpl.java:132](src/main/java/com/example/fitlink/gym/service/GymAreaServiceImpl.java:132) |
| DELETE | `/api/gyms/{gymId}/areas/{areaId}/links/{linkId}` | GYM | gym manager (public reads allowlisted); `areaId` (route-keyed); `linkId` (route-keyed) | [GymAreaServiceImpl.java:138](src/main/java/com/example/fitlink/gym/service/GymAreaServiceImpl.java:138) |
| GET | `/api/gyms/{gymId}/attendance-churn` | GYM | gym manager (public reads allowlisted) | [GymReportingController.java:38](src/main/java/com/example/fitlink/reporting/controller/GymReportingController.java:38) |
| GET | `/api/gyms/{gymId}/class-issues` | GYM | gym manager (public reads allowlisted) | [ClassIssueReportController.java:25](src/main/java/com/example/fitlink/classissue/controller/ClassIssueReportController.java:25) |
| GET | `/api/gyms/{gymId}/class-payments/pending` | GYM | gym manager (public reads allowlisted) | [CashPaymentController.java:38](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:38) |
| GET | `/api/gyms/{gymId}/classes` | CLIENT + COACH + GYM | gym manager (public reads allowlisted); session-pinned id | [ClassScheduleController.java:35](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:35) |
| POST | `/api/gyms/{gymId}/classes` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClassScheduleController.java:27](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:27) |
| GET | `/api/gyms/{gymId}/classes/completed` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClassScheduleController.java:110](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:110) |
| PATCH | `/api/gyms/{gymId}/classes/{classScheduleId}/assign-coach` | GYM | gym manager (public reads allowlisted); `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:116](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:116) |
| PATCH | `/api/gyms/{gymId}/classes/{classScheduleId}/complete` | GYM | gym manager (public reads allowlisted); `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:132](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:132) |
| PATCH | `/api/gyms/{gymId}/classes/{classScheduleId}/deactivate` | GYM | gym manager (public reads allowlisted); `classScheduleId` (route-keyed); session-pinned id | [ClassScheduleController.java:124](src/main/java/com/example/fitlink/schedule/controller/ClassScheduleController.java:124) |
| POST | `/api/gyms/{gymId}/classes/{classScheduleId}/issues` | GYM | gym manager (public reads allowlisted); `classScheduleId` (route-keyed) | [ClassIssueReportController.java:18](src/main/java/com/example/fitlink/classissue/controller/ClassIssueReportController.java:18) |
| GET | `/api/gyms/{gymId}/coach-packages` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [CoachPackageController.java:60](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:60) |
| GET | `/api/gyms/{gymId}/coaches` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [GymController.java:23](src/main/java/com/example/fitlink/gym/controller/GymController.java:23) |
| POST | `/api/gyms/{gymId}/coaches/{coachProfileId}/packages` | GYM | gym manager (public reads allowlisted); coach (public reads allowlisted) | [CoachPackageController.java:49](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:49) |
| PATCH | `/api/gyms/{gymId}/coaches/{coachProfileId}/remove` | GYM | gym manager (public reads allowlisted); coach — the employing gym only (`AFFILIATED_GYM_COACH_ROUTES`, since 2026-09-16; refused to every gym before) | [GymController.java:28](src/main/java/com/example/fitlink/gym/controller/GymController.java:28) |
| PATCH | `/api/gyms/{gymId}/coaches/{coachProfileId}/session-share` | GYM | gym manager (public reads allowlisted); coach — the employing gym only (`AFFILIATED_GYM_COACH_ROUTES`, since 2026-09-16; refused to every gym before) | [GymController.java:35](src/main/java/com/example/fitlink/gym/controller/GymController.java:35) |
| GET | `/api/gyms/{gymId}/invitations` | GYM | gym manager (public reads allowlisted) | [GymInvitationController.java:22](src/main/java/com/example/fitlink/invitation/controller/GymInvitationController.java:22) |
| POST | `/api/gyms/{gymId}/invitations` | GYM | gym manager (public reads allowlisted) | [GymInvitationController.java:16](src/main/java/com/example/fitlink/invitation/controller/GymInvitationController.java:16) |
| GET | `/api/gyms/{gymId}/loyalty-perks/analytics` | GYM | gym manager (public reads allowlisted); session-pinned id | [LoyaltyPerkServiceImpl.java:266](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:266) |
| GET | `/api/gyms/{gymId}/membership-payments/pending` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClientMembershipController.java:35](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:35) |
| GET | `/api/gyms/{gymId}/membership-purchases` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClientMembershipController.java:56](src/main/java/com/example/fitlink/membership/controller/ClientMembershipController.java:56) |
| GET | `/api/gyms/{gymId}/membership-tiers` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [MembershipTierController.java:25](src/main/java/com/example/fitlink/membership/controller/MembershipTierController.java:25) |
| POST | `/api/gyms/{gymId}/membership-tiers` | GYM | gym manager (public reads allowlisted) | [MembershipTierController.java:19](src/main/java/com/example/fitlink/membership/controller/MembershipTierController.java:19) |
| GET | `/api/gyms/{gymId}/package-assignments/pending` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClientPackageController.java:43](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:43) |
| GET | `/api/gyms/{gymId}/package-payments/pending` | GYM | gym manager (public reads allowlisted); session-pinned id | [ClientPackageController.java:56](src/main/java/com/example/fitlink/pkg/controller/ClientPackageController.java:56) |
| GET | `/api/gyms/{gymId}/penalty/balance` | GYM | gym manager (public reads allowlisted) | [PenaltyController.java:53](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:53) |
| GET | `/api/gyms/{gymId}/penalty/charges` | GYM | gym manager (public reads allowlisted) | [PenaltyController.java:48](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:48) |
| GET | `/api/gyms/{gymId}/penalty/compensation` | GYM | gym manager (public reads allowlisted) | [PenaltyController.java:59](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:59) |
| POST | `/api/gyms/{gymId}/penalty/pay` | GYM | gym manager (public reads allowlisted) | [PenaltyController.java:66](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:66) |
| POST | `/api/gyms/{gymId}/penalty/redeem` | GYM | gym manager (public reads allowlisted) | [PenaltyController.java:73](src/main/java/com/example/fitlink/penalty/controller/PenaltyController.java:73) |
| GET | `/api/gyms/{gymId}/positions` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [GymPositionController.java:27](src/main/java/com/example/fitlink/gym/controller/GymPositionController.java:27) |
| POST | `/api/gyms/{gymId}/positions` | GYM | gym manager (public reads allowlisted) | [GymPositionController.java:20](src/main/java/com/example/fitlink/gym/controller/GymPositionController.java:20) |
| GET | `/api/gyms/{gymId}/pricing` | CLIENT + COACH + GYM | gym manager (public reads allowlisted) | [SessionTypeController.java:38](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:38) |
| PUT | `/api/gyms/{gymId}/pricing` | GYM | gym manager (public reads allowlisted) | [SessionTypeController.java:43](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:43) |
| GET | `/api/gyms/{gymId}/ratings` | CLIENT + COACH + GYM | gym manager (public reads allowlisted); session-pinned id | [GymRatingController.java:49](src/main/java/com/example/fitlink/rating/controller/GymRatingController.java:49) |
| GET | `/api/gyms/{gymId}/revenue` | GYM | gym manager (public reads allowlisted) | [GymReportingController.java:30](src/main/java/com/example/fitlink/reporting/controller/GymReportingController.java:30) |
| GET | `/api/gyms/{gymId}/revenue/export` | GYM | gym manager (public reads allowlisted) | [GymReportingController.java:46](src/main/java/com/example/fitlink/reporting/controller/GymReportingController.java:46) |
| GET | `/api/gyms/{gymId}/session-payments/pending` | GYM | gym manager (public reads allowlisted) | [CashPaymentController.java:31](src/main/java/com/example/fitlink/payment/controller/CashPaymentController.java:31) |

## `/api/health-metrics`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/health-metrics/{healthMetricId}/annotations` | CLIENT | `healthMetricId` (route-keyed); session-pinned id | [HealthMetricAnnotationServiceImpl.java:100](src/main/java/com/example/fitlink/health/service/HealthMetricAnnotationServiceImpl.java:100) |
| POST | `/api/health-metrics/{healthMetricId}/annotations` | CLIENT | `healthMetricId` (route-keyed); session-pinned id | [HealthMetricAnnotationServiceImpl.java:91](src/main/java/com/example/fitlink/health/service/HealthMetricAnnotationServiceImpl.java:91) |

## `/api/hero-slides`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/hero-slides` | **PUBLIC** (no session, GET only — `SecurityConfig.PUBLIC_READS`, 2026-09-12) + CLIENT + COACH + GYM | — (role only) | [HeroSlideController.java:33](src/main/java/com/example/fitlink/common/hero/HeroSlideController.java:33) |
| PUT | `/api/hero-slides/{slot}` | ADMIN only (was GYM until 2026-09-12) | — (role only) | [HeroSlideController.java:46](src/main/java/com/example/fitlink/common/hero/HeroSlideController.java:46) |

## `/api/inquiries`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| PATCH | `/api/inquiries/{inquiryId}/respond` | COACH | `inquiryId` (route-keyed); session-pinned id | [CoachInquiryController.java:41](src/main/java/com/example/fitlink/inquiry/controller/CoachInquiryController.java:41) |

## `/api/invitations`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| PATCH | `/api/invitations/{invitationId}/respond` | COACH | `invitationId` (route-keyed) | [GymInvitationController.java:32](src/main/java/com/example/fitlink/invitation/controller/GymInvitationController.java:32) |

## `/api/loyalty-perks`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/loyalty-perks` | CLIENT | session-pinned id | [LoyaltyPerkServiceImpl.java:221](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:221) |
| POST | `/api/loyalty-perks/{perkId}/redeem` | CLIENT | `perkId` (route-keyed); session-pinned id | [LoyaltyPerkServiceImpl.java:240](src/main/java/com/example/fitlink/loyalty/service/LoyaltyPerkServiceImpl.java:240) |

## `/api/membership-tiers`  (3)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| DELETE | `/api/membership-tiers/{membershipTierId}` | GYM | `membershipTierId` (route-keyed) | [MembershipTierController.java:35](src/main/java/com/example/fitlink/membership/controller/MembershipTierController.java:35) |
| PATCH | `/api/membership-tiers/{membershipTierId}/activate` | GYM | `membershipTierId` (route-keyed) | [MembershipTierController.java:41](src/main/java/com/example/fitlink/membership/controller/MembershipTierController.java:41) |
| PATCH | `/api/membership-tiers/{membershipTierId}/deactivate` | GYM | `membershipTierId` (route-keyed) | [MembershipTierController.java:30](src/main/java/com/example/fitlink/membership/controller/MembershipTierController.java:30) |

## `/api/package-cancellations`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| PATCH | `/api/package-cancellations/{decisionId}/decide` | COACH + GYM | `decisionId` (route-keyed) | [PackageCancellationController.java:24](src/main/java/com/example/fitlink/pkg/controller/PackageCancellationController.java:24) |

## `/api/packages`  (3)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| DELETE | `/api/packages/{packageId}` | COACH | `packageId` (route-keyed) | [CoachPackageController.java:37](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:37) |
| PATCH | `/api/packages/{packageId}/deactivate` | COACH | `packageId` (route-keyed) | [CoachPackageController.java:32](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:32) |
| PATCH | `/api/packages/{packageId}/reactivate` | COACH | `packageId` (route-keyed) | [CoachPackageController.java:43](src/main/java/com/example/fitlink/pkg/controller/CoachPackageController.java:43) |

## `/api/payments`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/payments` | CLIENT | — (role only) | [PaymentController.java:19](src/main/java/com/example/fitlink/payment/controller/PaymentController.java:19) |
| GET | `/api/payments/booking/{bookingId}` | CLIENT + COACH + GYM | booking party | [PaymentController.java:24](src/main/java/com/example/fitlink/payment/controller/PaymentController.java:24) |

## `/api/penalty-charges`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/penalty-charges/{chargeId}/appeals` | CLIENT + COACH + GYM | `chargeId` (route-keyed) | [PenaltyAppealServiceImpl.java:239](src/main/java/com/example/fitlink/penalty/service/PenaltyAppealServiceImpl.java:239) |
| POST | `/api/penalty-charges/{chargeId}/appeals` | CLIENT + COACH + GYM | `chargeId` (route-keyed) | [PenaltyAppealServiceImpl.java:233](src/main/java/com/example/fitlink/penalty/service/PenaltyAppealServiceImpl.java:233) |

## `/api/positions`  (4)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/positions/open` | COACH | — (role only) | [GymPositionController.java:36](src/main/java/com/example/fitlink/gym/controller/GymPositionController.java:36) |
| GET | `/api/positions/{positionId}/applications` | GYM | `positionId` (route-keyed); session-pinned id | [CoachApplicationController.java:46](src/main/java/com/example/fitlink/gym/controller/CoachApplicationController.java:46) |
| POST | `/api/positions/{positionId}/applications` | COACH | `positionId` (route-keyed); session-pinned id | [CoachApplicationController.java:29](src/main/java/com/example/fitlink/gym/controller/CoachApplicationController.java:29) |
| PATCH | `/api/positions/{positionId}/close` | GYM | `positionId` (route-keyed) | [GymPositionController.java:45](src/main/java/com/example/fitlink/gym/controller/GymPositionController.java:45) |

## `/api/promo-codes`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/promo-codes/validate` | CLIENT | session-pinned id | [PromoRedemptionController.java:29](src/main/java/com/example/fitlink/promo/controller/PromoRedemptionController.java:29) |

## `/api/qr`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/qr/verify` | COACH + GYM | — (role only) | [QrVerificationController.java:47](src/main/java/com/example/fitlink/qr/controller/QrVerificationController.java:47) |

## `/api/reschedule-requests`  (2)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| PATCH | `/api/reschedule-requests/{requestId}/approve` | COACH | `requestId` (route-keyed); session-pinned id | [RescheduleServiceImpl.java:424](src/main/java/com/example/fitlink/reschedule/service/RescheduleServiceImpl.java:424) |
| PATCH | `/api/reschedule-requests/{requestId}/reject` | COACH | `requestId` (route-keyed); session-pinned id | [RescheduleServiceImpl.java:436](src/main/java/com/example/fitlink/reschedule/service/RescheduleServiceImpl.java:436) |

## `/api/session-count-options`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/session-count-options` | CLIENT + COACH + GYM | — (role only) | [SessionCountOptionServiceImpl.java:74](src/main/java/com/example/fitlink/pkg/service/SessionCountOptionServiceImpl.java:74) |

## `/api/session-types`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/session-types` | CLIENT + COACH + GYM | — (role only) | [SessionTypeController.java:17](src/main/java/com/example/fitlink/sessiontype/controller/SessionTypeController.java:17) |

## `/api/specialties`  (1)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/specialties` | **PUBLIC** (no session, GET only — `SecurityConfig.PUBLIC_READS`, 2026-09-12) + CLIENT + COACH + GYM | — (role only) | [SpecialtyController.java:19](src/main/java/com/example/fitlink/specialty/controller/SpecialtyController.java:19) |

## `/api/users`  (16)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| GET | `/api/users/{userId}` | CLIENT + COACH + GYM | session user | [UserController.java:21](src/main/java/com/example/fitlink/user/controller/UserController.java:21) |
| POST | `/api/auth/suspension-appeals` | CLIENT + COACH + GYM (incl. suspended) | session user (no id) | [AppealController.java:31](src/main/java/com/example/fitlink/appeal/controller/AppealController.java:31) |
| GET | `/api/auth/suspension-appeals` | CLIENT + COACH + GYM (incl. suspended) | session user (no id) | [AppealController.java:38](src/main/java/com/example/fitlink/appeal/controller/AppealController.java:38) |
| GET | `/api/users/{userId}/client-profile` | CLIENT + COACH + GYM | session user | [UserController.java:29](src/main/java/com/example/fitlink/user/controller/UserController.java:29) |
| PATCH | `/api/users/{userId}/client-profile` | CLIENT + COACH + GYM | session user | [UserController.java:47](src/main/java/com/example/fitlink/user/controller/UserController.java:47) |
| PUT | `/api/users/{userId}/client-profile/fitness-goals` | CLIENT | session user | [UserController.java:56](src/main/java/com/example/fitlink/user/controller/UserController.java:56) |
| GET | `/api/users/{userId}/disputes` | CLIENT + COACH + GYM | session user | [DisputeController.java:47](src/main/java/com/example/fitlink/admin/controller/DisputeController.java:47) |
| POST | `/api/users/{userId}/memberships/{membershipId}/entry-pass` | CLIENT | session user; membership party; bound to the caller's auth session | [QrHolderController.java:70](src/main/java/com/example/fitlink/qr/controller/QrHolderController.java:70) |
| DELETE | `/api/users/{userId}/notifications` | CLIENT + COACH + GYM | session user | [NotificationController.java:89](src/main/java/com/example/fitlink/common/notification/NotificationController.java:89) |
| GET | `/api/users/{userId}/notifications` | CLIENT + COACH + GYM | session user | [NotificationController.java:36](src/main/java/com/example/fitlink/common/notification/NotificationController.java:36) |
| PATCH | `/api/users/{userId}/notifications/read` | CLIENT + COACH + GYM | session user | [NotificationController.java:62](src/main/java/com/example/fitlink/common/notification/NotificationController.java:62) |
| GET | `/api/users/{userId}/notifications/unread-count` | CLIENT + COACH + GYM | session user | [NotificationController.java:57](src/main/java/com/example/fitlink/common/notification/NotificationController.java:57) |
| DELETE | `/api/users/{userId}/notifications/{notificationId}` | CLIENT + COACH + GYM | session user; `notificationId` (route-keyed) | [NotificationController.java:80](src/main/java/com/example/fitlink/common/notification/NotificationController.java:80) |
| POST | `/api/users/{userId}/packages/{clientPackageId}/pass` | CLIENT | session user; `clientPackageId` party, then package holder in the handler; bound to the caller's auth session | [QrHolderController.java:103](src/main/java/com/example/fitlink/qr/controller/QrHolderController.java:103) |
| PATCH | `/api/users/{userId}/profile` | CLIENT + COACH + GYM | session user | [UserController.java:36](src/main/java/com/example/fitlink/user/controller/UserController.java:36) |
| GET | `/api/users/{userId}/qr` | CLIENT | session user | [QrHolderController.java:47](src/main/java/com/example/fitlink/qr/controller/QrHolderController.java:47) |
| GET | `/api/users/{userId}/qr/{publicId}/image` | CLIENT | session user; a package or membership pass only to the auth session that minted it | [QrHolderController.java:142](src/main/java/com/example/fitlink/qr/controller/QrHolderController.java:142) |

## `/api/waitlist`  (6)

| Method | Path | Roles | Ownership | Source |
|---|---|---|---|---|
| POST | `/api/waitlist/classes/{classScheduleId}` | CLIENT | `classScheduleId` (route-keyed); session-pinned id | [WaitlistServiceImpl.java:287](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:287) |
| GET | `/api/waitlist/clients/{clientProfileId}` | CLIENT | client (or provider by relationship); session-pinned id | [WaitlistServiceImpl.java:307](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:307) |
| POST | `/api/waitlist/slots/{slotId}` | CLIENT | `slotId` (route-keyed); session-pinned id | [WaitlistServiceImpl.java:280](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:280) |
| DELETE | `/api/waitlist/{entryId}` | CLIENT | `entryId` (route-keyed); session-pinned id | [WaitlistServiceImpl.java:300](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:300) |
| POST | `/api/waitlist/{entryId}/confirm-class` | CLIENT | `entryId` (route-keyed); session-pinned id | [WaitlistServiceImpl.java:322](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:322) |
| POST | `/api/waitlist/{entryId}/confirm-slot` | CLIENT | `entryId` (route-keyed); session-pinned id | [WaitlistServiceImpl.java:314](src/main/java/com/example/fitlink/waitlist/service/WaitlistServiceImpl.java:314) |
