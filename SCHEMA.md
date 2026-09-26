# FitLink Database Schema

Data dictionary for the FitLink Postgres database (`deeebb`, port 5434), **58 tables**
in `public`. Pulled live from `pg_catalog` on **2026-08-03**.

Types are shown as written in the DDL (`varchar`, `timestamp` = `timestamp without
time zone`, `time` = `time without time zone`). "Key" lists primary keys, single-column
unique constraints, and foreign keys **that are actually enforced by the database** —
nothing here is inferred from naming.

---

## Corrections to the previous dictionary

The prior hand-maintained version was stale in several places. What it got wrong:

| Claim | Reality |
|---|---|
| "57 tables" | 58 — the table inventory itself was right, the count was off |
| `bookings` "unchanged from the prior pull" | Missing 6 columns: `completed_by`, `client_package_id`, `coach_assignment_pending`, `client_membership_id`, `reminder_sent_at`, `payment_method` |
| `bookings.availability_slot_id` is `UNIQUE` | It is a **partial** unique index, and on `(availability_slot_id, client_profile_id)` since Phase P (`uq_bookings_slot_client … WHERE status <> 'CANCELLED'`). A slot seats `max_clients` different people; a cancelled booking releases that client's seat — see the note under `bookings` |
| `client_profiles` "unchanged" | Missing 5 columns: `credit_balance`, `block_coach_inquiries`, `city`, `referral_code`, `loyalty_points` |
| `coach_profiles` | Missing 10 columns, from `affiliated_gym_name` through `allow_client_workout_logging` |
| `gyms` | Missing `average_rating`, `rating_count`, `bio`, `auto_assign_coaches`, `credit_balance` |
| `class_schedules` | Missing `price_egp`, `is_active`, `coach_assignment_status` |
| `disputes.booking_id` NOT NULL | Nullable — a dispute now targets a booking **or** a `class_registration_id`. Also gained `redeemed` |
| `coach_ratings.booking_id` NOT NULL | Nullable, and both sources are individually UNIQUE |
| `workout_plans.is_active` | No such column. The table gained `booking_id` (NOT NULL, UNIQUE) instead |
| Many FKs marked "(inferred)" | All of them are real, enforced FK constraints. There are no inferred relationships in this document |

Everything below was generated from the live catalog, so it supersedes any older copy.

---

## Identity & Profiles

### users
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| google_id | varchar(128) | YES | | UNIQUE |
| email | varchar(255) | NO | | UNIQUE |
| full_name | varchar(150) | NO | | |
| phone_number | varchar(20) | YES | | |
| profile_image_url | varchar(500) | YES | | |
| date_of_birth | date | YES | | |
| role | varchar(20) | NO | | |
| status | varchar(20) | NO | 'ACTIVE' | |
| created_at | timestamp | NO | now() | |
| updated_at | timestamp | NO | now() | |
| password_hash | varchar(255) | YES | | |
| gender | varchar(10) | YES | | |
| suspension_reason | varchar(500) | YES | | |
| suspended_until | timestamp | YES | | |
| auto_suspended | boolean | NO | false | |
| report_count | integer | NO | 0 | |
| suspended_at | timestamp | YES | | |

CHECK: `role` ∈ CLIENT/COACH/GYM_MANAGER/ADMIN · `status` ∈ ACTIVE/SUSPENDED · `gender` ∈ male/female.

Every suspension carries a `suspension_reason` (owner decision 2026-09-20): the
admin's suspend action requires one, the automatic suspension after too many
reports writes its own, and the plain status toggle can no longer suspend.
`suspended_at` (phase_bn) is when the current suspension began — "suspended
since" on the appeal screen; null while ACTIVE and on older suspensions. All
three suspension columns are cleared on reinstatement.

### client_profiles
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id, UNIQUE |
| gender | varchar(10) | YES | | |
| created_at | timestamp | NO | now() | |
| credit_balance | numeric(10,2) | NO | 0 | |
| block_coach_inquiries | boolean | NO | false | |
| city | varchar(100) | YES | | |
| referral_code | varchar(20) | YES | | UNIQUE |
| loyalty_points | integer | NO | 0 | |

### coach_profiles
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id, UNIQUE |
| bio | varchar(2000) | YES | | |
| is_independent | boolean | NO | true | |
| offers_online | boolean | NO | false | |
| city | varchar(100) | YES | | |
| affiliated_gym_id | bigint | YES | | FK -> gyms.id |
| gym_revenue_share_percentage | numeric(5,2) | YES | | |
| approval_status | varchar(20) | NO | 'PENDING' | |
| rejection_reason | varchar(500) | YES | | |
| created_at | timestamp | NO | now() | |
| experience_years | integer | YES | | |
| experience_description | varchar(500) | YES | | |
| rejection_seen | boolean | NO | false | |
| affiliated_gym_name | varchar(200) | YES | | |
| average_rating | numeric(3,2) | YES | | |
| rating_count | integer | NO | 0 | |
| is_verified_top_coach | boolean | NO | false | |
| block_job_offers | boolean | NO | false | |
| min_notice_hours | integer | YES | | |
| credit_balance | numeric(10,2) | NO | 0 | |
| cancellation_strikes | integer | NO | 0 | |
| flagged_for_review | boolean | NO | false | |
| allow_client_workout_logging | boolean | NO | false | |

CHECK: `approval_status` ∈ PENDING/APPROVED/REJECTED · `experience_years >= 0` ·
`gym_revenue_share_percentage` between 0 and 100.

`gym_revenue_share_percentage` stores the **gym's** cut, not the coach's. `affiliated_gym_id`
is the platform gym; `affiliated_gym_name` is free text for a gym that isn't on the platform.

### coach_certifications
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| title | varchar(200) | NO | 'Certification' | |
| pdf_data | text | NO | | |
| status | varchar(10) | NO | 'PENDING' | |
| rejection_reason | varchar(300) | YES | | |
| uploaded_at | timestamp | NO | now() | |

CHECK: `status` ∈ PENDING/APPROVED/REJECTED.

### coach_portfolio_photos
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| image_data | text | NO | | |
| caption | varchar(300) | YES | | |
| consent_confirmed | boolean | NO | | |
| created_at | timestamp | NO | now() | |

### password_reset_tokens
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id |
| token | varchar(64) | NO | | UNIQUE |
| expires_at | timestamp | NO | | |
| used | boolean | NO | false | |
| created_at | timestamp | NO | now() | |

### notifications
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id |
| title | varchar(150) | NO | | |
| body | varchar(1000) | NO | | |
| is_read | boolean | NO | false | |
| created_at | timestamp | NO | now() | |
| message_key | varchar(100) | YES | | |
| params_json | text | YES | | |
| ref_type | varchar(30) | YES | | (phase_bv) what it is about, e.g. CONVERSATION |
| ref_id | bigint | YES | | (phase_bv) that thing's id |

Index `idx_notifications_user_ref_unread (user_id, ref_type, ref_id) WHERE is_read = false` —
opening a conversation marks its notifications read in one statement.

### client_previous_trainers
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| other_name | varchar(150) | YES | | |

CHECK `ck_client_previous_trainers_one_source`: exactly one of `coach_profile_id` /
`other_name` is set.

### client_training_gyms
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| gym_id | bigint | YES | | FK -> gyms.id |
| other_name | varchar(150) | YES | | |

CHECK `ck_client_training_gyms_one_source`: exactly one of `gym_id` / `other_name` is set.

---

## Gyms & Staffing

### gyms
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| manager_user_id | bigint | NO | | FK -> users.id |
| business_name | varchar(200) | NO | | |
| registration_number | varchar(100) | NO | | |
| address | varchar(255) | NO | | |
| city | varchar(100) | NO | | |
| latitude | double precision | YES | | |
| longitude | double precision | YES | | |
| approval_status | varchar(20) | NO | 'PENDING' | |
| rejection_reason | varchar(500) | YES | | |
| created_at | timestamp | NO | now() | |
| building_number | varchar(50) | YES | | |
| street_name | varchar(200) | YES | | |
| area | varchar(200) | YES | | |
| governorate | varchar(100) | YES | | |
| google_maps_url | varchar(500) | YES | | |
| rejection_seen | boolean | NO | false | |
| average_rating | numeric(3,2) | YES | | |
| rating_count | integer | NO | 0 | |
| bio | varchar(2000) | YES | | |
| auto_assign_coaches | boolean | NO | true | |
| credit_balance | numeric(10,2) | NO | 0 | |

CHECK: `approval_status` ∈ PENDING/APPROVED/REJECTED.

`address` is the legacy single-line address; `building_number`/`street_name`/`area`/
`governorate` are the structured replacement and are what the profile screens edit.

### gym_areas
Virtual-tour panorama areas (the 360° tour).
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_id | bigint | NO | | FK -> gyms.id |
| area_name | varchar(200) | NO | | |
| panorama_image | text | NO | | |
| order_index | integer | NO | 0 | |
| created_at | timestamp | NO | now() | |

### gym_area_links
Navigation hotspots from one panorama to another.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| from_area_id | bigint | NO | | FK -> gym_areas.id |
| to_area_id | bigint | NO | | FK -> gym_areas.id |
| direction | varchar(20) | NO | | |
| created_at | timestamp | YES | now() | |

UNIQUE (`from_area_id`, `direction`) · CHECK: `direction` ∈ FORWARD/RIGHT/BACK/LEFT ·
CHECK: no self-link.

### gym_positions
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_id | bigint | NO | | FK -> gyms.id |
| title | varchar(150) | NO | | |
| specialty_id | bigint | YES | | FK -> specialties.id |
| description | varchar(1000) | YES | | |
| status | varchar(20) | NO | 'OPEN' | |
| created_at | timestamp | NO | now() | |
| required_count | integer | NO | 1 | |
| closed_by_suspension | boolean | NO | false | phase_bm |

CHECK: `status` ∈ OPEN/CLOSED · `required_count >= 1`.

A position closes explicitly (gym action) or automatically once `required_count`
applications are ACCEPTED. Closed rows are retained but no longer listed to the gym.

`closed_by_suspension` (phase_bm, owner decision 2026-09-20): an OPEN position its
gym's suspension closed. Reinstating the gym reopens it and clears the flag; a
position the gym closed itself is never flagged and stays closed.

### gym_invitations
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_id | bigint | NO | | FK -> gyms.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| position_id | bigint | YES | | FK -> gym_positions.id |
| message | varchar(500) | YES | | |
| contact_email | varchar(255) | YES | | |
| contact_phone | varchar(20) | YES | | |
| status | varchar(10) | NO | 'PENDING' | |
| sent_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |
| withdrawn_by_suspension | boolean | NO | false | phase_bm |

UNIQUE (`gym_id`, `coach_profile_id`, `position_id`) WHERE `status` <> WITHDRAWN,
via the partial unique index `uq_gym_invitation` (phase_bm; a plain constraint
before) · CHECK: `status` ∈ PENDING/ACCEPTED/DECLINED/WITHDRAWN.

WITHDRAWN (phase_bj, owner decision 2026-09-19): a PENDING invitation of a gym
that was suspended — nobody answered, the gym left. It cannot be answered while
it is WITHDRAWN, and it does not stop the gym inviting the coach again.

`withdrawn_by_suspension` (phase_bm, owner decision 2026-09-20): set with
WITHDRAWN by the suspension. Reinstating the gym makes the invitation PENDING
again (coach told) unless the coach has since joined a gym or blocked job
offers, its position is not open, or a live invitation for that position
exists; the flag is cleared either way.

### coach_applications
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_position_id | bigint | NO | | FK -> gym_positions.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| status | varchar(20) | NO | 'PENDING' | |
| applied_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |
| withdrawn_by_suspension | boolean | NO | false | phase_bm |

CHECK: `status` ∈ PENDING/ACCEPTED/REJECTED/WITHDRAWN.

WITHDRAWN (phase_bj): a PENDING application to a position of a gym that was
suspended; the position itself is CLOSED at the same moment. It cannot be
reviewed while WITHDRAWN. `withdrawn_by_suspension` (phase_bm) marks it;
reinstating the gym makes it PENDING again (coach told) when its position is
open again and the coach has not joined a gym, and clears the flag either way. (A REJECTED application is deleted, not kept — see
CoachApplicationServiceImpl.)

### coach_inquiries
Client-initiated messages to a coach before booking.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| message | varchar(500) | YES | | |
| status | varchar(10) | NO | 'PENDING' | |
| sent_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

---

## Catalog (Specialties & Session Types)

### specialties
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| name | varchar(100) | NO | | UNIQUE |
| is_active | boolean | NO | true | |

### coach_specialties (join table)
| Column | Type | Null | Key |
|---|---|---|---|
| coach_profile_id | bigint | NO | PK, FK -> coach_profiles.id |
| specialty_id | bigint | NO | PK, FK -> specialties.id |

### client_fitness_goals (join table)
| Column | Type | Null | Key |
|---|---|---|---|
| client_profile_id | bigint | NO | PK, FK -> client_profiles.id |
| specialty_id | bigint | NO | PK, FK -> specialties.id |

### session_types
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| name | varchar(100) | NO | | UNIQUE (name, category) |
| category | varchar(10) | NO | | UNIQUE (name, category) |
| is_active | boolean | NO | true | |

CHECK: `category` ∈ COACH/GYM.

### session_count_options
Selectable session counts offered when building a package.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| session_count | integer | NO | | UNIQUE |
| is_active | boolean | NO | true | |

### coach_session_pricing (join table)
| Column | Type | Null | Key |
|---|---|---|---|
| coach_profile_id | bigint | NO | PK, FK -> coach_profiles.id |
| session_type_id | bigint | NO | PK, FK -> session_types.id |
| price_egp | numeric(10,2) | NO | CHECK >= 0 |

### gym_session_pricing (join table)
| Column | Type | Null | Key |
|---|---|---|---|
| gym_id | bigint | NO | PK, FK -> gyms.id |
| session_type_id | bigint | NO | PK, FK -> session_types.id |
| price_egp | numeric(10,2) | NO | CHECK >= 0 |

---

## Memberships & Packages

### membership_tiers
Gym membership plans.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_id | bigint | NO | | FK -> gyms.id |
| name | varchar(150) | NO | | |
| price | numeric(10,2) | NO | | |
| duration_days | integer | NO | | |
| description | varchar(1000) | YES | | |
| is_active | boolean | NO | true | |
| created_at | timestamp | NO | | |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |

`coach_profile_id` is **legacy**. Coach-specific tiers were removed on 2026-08-03 — the
API no longer accepts a coach and every live row is NULL. The column and the booking-time
guard remain so any historical coach-bound tier would still behave correctly.

### client_memberships
A client's purchased instance of a tier.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| membership_tier_id | bigint | NO | | FK -> membership_tiers.id |
| gym_id | bigint | NO | | FK -> gyms.id |
| starts_at | timestamp | NO | | |
| expires_at | timestamp | NO | | |
| price_paid | numeric(10,2) | NO | | |
| purchased_at | timestamp | NO | | |
| payment_method | varchar(10) | YES | | |
| payment_confirmation_status | varchar(10) | NO | | |
| settlement_status | varchar(12) | NO | 'RELEASED' | HELD / RELEASED |
| released_at | timestamp | YES | | |
| payout_held_at | timestamp | YES | | phase_bt |
| payout_held_by | bigint | YES | | phase_bt (user id, no FK) |
| payout_hold_reason | varchar(500) | YES | | phase_bt |
| admin_refunded_amount | numeric(10,2) | NO | 0 | phase_bt |

CHECK: `payment_method` NULL or ∈ VISA/CASH · `payment_confirmation_status` ∈
PENDING/CONFIRMED/REJECTED.

`payout_held_*` (phase_bt): admin put the gym's fee on hold; Send refuses it
(`claimForRelease` requires `payout_held_at IS NULL`) until released.
`admin_refunded_amount`: what admin's "Send to client" returned out of the held
fee; the gym is sent `price_paid − dispute refund − admin_refunded_amount`, and a
later dispute refunds a percentage of `price_paid − admin_refunded_amount`.

### coach_packages
Bundled-session offers a coach sells.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| name | varchar(150) | NO | | |
| package_type | varchar(20) | NO | | |
| session_count | integer | YES | | |
| duration_days | integer | YES | | |
| price | numeric(10,2) | NO | | |
| is_active | boolean | NO | true | |
| created_at | timestamp | NO | | |
| is_online | boolean | NO | false | |

CHECK: `package_type` ∈ SESSION_COUNT/TIME_BASED, and the matching field is set while the
other is NULL (`chk_coach_packages_type_fields`).

### client_packages
A client's purchased instance of a coach package.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_package_id | bigint | NO | | FK -> coach_packages.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| sessions_remaining | integer | YES | | |
| expires_at | timestamp | YES | | |
| purchased_at | timestamp | NO | | |
| price_paid | numeric(10,2) | NO | | |
| coach_assignment_pending | boolean | NO | false | |
| payment_method | varchar(10) | YES | | |
| payment_confirmation_status | varchar(10) | NO | | |

CHECK: same payment-method / confirmation-status rules as `client_memberships`.

### package_cancellation_decisions
Coach's return-or-consume decision when a client cancels a package-covered booking.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id, UNIQUE |
| client_package_id | bigint | NO | | FK -> client_packages.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| decision | varchar(10) | YES | | |
| decided_at | timestamp | YES | | |
| created_at | timestamp | NO | | |

CHECK: `decision` ∈ RETURN/CONSUME.

---

## Scheduling & Availability

### working_hours
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id, UNIQUE (coach, day) |
| day_of_week | varchar(10) | NO | | UNIQUE (coach, day) |
| start_time | time | NO | | |
| end_time | time | NO | | |
| slots_per_hour | integer | NO | 1 | |
| max_clients_per_slot | integer | NO | 1 | |

CHECK: `end_time > start_time` · `day_of_week` ∈ MONDAY…SUNDAY · `slots_per_hour` 1–4 ·
`max_clients_per_slot >= 1`.

One row per coach per weekday — no split morning/evening shifts.

### availability_slots
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| slot_date | date | NO | | |
| start_time | time | NO | | |
| end_time | time | NO | | |
| is_booked | boolean | NO | false | |
| created_at | timestamp | NO | now() | |
| max_clients | integer | NO | 1 | |

CHECK: `end_time > start_time`.

`max_clients` is the slot's seat count (Phase P). A seat is taken by a live booking or a
pending reschedule proposal; `is_booked` is the derived "no seats left" flag, kept in step
by `SlotCapacityService`, not a record of whether anyone booked.

### class_schedules
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_id | bigint | NO | | FK -> gyms.id |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| class_name | varchar(150) | NO | | |
| class_date | date | NO | | |
| start_time | time | NO | | |
| end_time | time | NO | | |
| total_slots | integer | NO | | |
| available_slots | integer | NO | | |
| created_at | timestamp | NO | now() | |
| session_type_id | bigint | YES | | FK -> session_types.id |
| price_egp | numeric(10,2) | NO | 0 | |
| is_active | boolean | NO | true | |
| coach_assignment_status | varchar(10) | YES | | |
| needs_new_coach | boolean | NO | false | phase_be |
| unassigned_suspended_coach_id | bigint | YES | | FK -> coach_profiles.id (SET NULL), phase_bm |
| cancelled_no_coach_at | timestamp | YES | | phase_bl |

CHECK: `end_time > start_time` · `total_slots > 0` · `available_slots >= 0` and
`<= total_slots` · `coach_assignment_status` ∈ PENDING/ACCEPTED · assignment pairing —
`coach_profile_id` and `coach_assignment_status` are both NULL or both set ·
`needs_new_coach` only with `coach_profile_id` NULL · `cancelled_no_coach_at` only
with `is_active` false and `needs_new_coach` true (phase_bl).

`needs_new_coach` (phase_be, owner decision 2026-09-19): set when the class's coach
is suspended and the cascade takes the upcoming class off them. Such a class takes
no registrations — only waitlist sign-ups — until the gym assigns a coach, which
clears it. Since 2026-09-20 (owner decision) it stays in the client feed and the
gym's public timetable, marked "coach being replaced". A class the gym scheduled
with no coach is not flagged and stays on sale.

`cancelled_no_coach_at` (phase_bl, owner decision 2026-09-20): still flagged at
start − 2h, the class is cancelled by `ClassNoCoachCancellationScheduler` (every
5 min; flagged later than that, on the next run; not once it has ended). Places
cancelled, waitlist closed, no money moved — held payments wait in admin's
"Classes cancelled for no coach" for a refund. Set once; the CHECK keeps the row
inactive and flagged, so it can never take a coach again. Partial index
`ix_class_schedules_awaiting_coach` (class_date, start_time) WHERE needs_new_coach
AND is_active serves the job.

`unassigned_suspended_coach_id` (phase_bm, owner decision 2026-09-20): the coach whose
suspension set `needs_new_coach`. Reinstating that coach hands the class back
(coach set, ACCEPTED, flag cleared; clients, gym and coach told) while it still
waits for a coach, is active, has not started, and the coach is still affiliated
with its gym. The column is cleared either way. A class the gym reassigned has
`needs_new_coach` false and is not handed back.

### class_registrations
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| class_schedule_id | bigint | NO | | FK -> class_schedules.id, UNIQUE (schedule, client) WHERE status <> 'CANCELLED' |
| client_profile_id | bigint | NO | | FK -> client_profiles.id, UNIQUE (schedule, client) WHERE status <> 'CANCELLED' |
| status | varchar(20) | NO | 'REGISTERED' | |
| registered_at | timestamp | NO | now() | |
| no_coach_refunded_at | timestamp | YES | | phase_bl |

CHECK: `status` ∈ REGISTERED/CANCELLED/ATTENDED/FULL.

`no_coach_refunded_at` (phase_bl): admin refunded this place from "Classes
cancelled for no coach". Tells a place refunded there from one refunded some
other way, which that queue leaves out.

`uq_class_registrations_schedule_client_live` (phase_ba) is a partial unique
index: at most one place per client per class that is not CANCELLED. A
cancelled place is history — it keeps its payment, QR code and promo
redemption — and taking the class again is a **new row**, like a booking
(`uq_bookings_slot_client`). It replaced the plain UNIQUE constraint
`uq_class_registrations_schedule_client`, under which a re-registration reused
the cancelled row and recorded no payment for the new place (fixed 2026-09-19).

### class_issue_reports
Gym-reported problems with a scheduled class.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| class_schedule_id | bigint | NO | | FK -> class_schedules.id |
| gym_id | bigint | NO | | FK -> gyms.id |
| reason | varchar(1000) | NO | | |
| status | varchar(20) | NO | 'OPEN' | |
| resolution_notes | varchar(1000) | YES | | |
| created_at | timestamp | YES | now() | |
| resolved_at | timestamp | YES | | |

CHECK: `status` ∈ OPEN/RESOLVED.

### waitlist_entries
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| target_type | varchar(20) | NO | | |
| availability_slot_id | bigint | YES | | FK -> availability_slots.id |
| class_schedule_id | bigint | YES | | FK -> class_schedules.id |
| status | varchar(10) | NO | 'WAITING' | |
| offer_expires_at | timestamp | YES | | |
| created_at | timestamp | NO | now() | |

### reschedule_requests
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id |
| proposed_slot_id | bigint | NO | | FK -> availability_slots.id |
| requested_by | varchar(10) | NO | | |
| status | varchar(10) | NO | 'PENDING' | |
| created_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

CHECK: `requested_by` ∈ CLIENT/COACH · `status` ∈ PENDING/APPROVED/REJECTED.

---

## Bookings, Payments, Penalties & Disputes

### bookings
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| availability_slot_id | bigint | NO | | FK -> availability_slots.id, partial UNIQUE |
| session_type | varchar(20) | NO | | |
| status | varchar(20) | NO | 'CONFIRMED' | |
| scheduled_start | timestamp | NO | | |
| scheduled_end | timestamp | NO | | |
| price | numeric(10,2) | NO | | |
| google_calendar_event_id | varchar(255) | YES | | |
| created_at | timestamp | NO | now() | |
| session_type_id | bigint | YES | | FK -> session_types.id |
| completed_by | varchar(10) | YES | | |
| client_package_id | bigint | YES | | FK -> client_packages.id |
| coach_assignment_pending | boolean | NO | false | |
| client_membership_id | bigint | YES | | FK -> client_memberships.id |
| reminder_sent_at | timestamp | YES | | |
| payment_method | varchar(12) | YES | | |

**Slot uniqueness is partial, and per client since Phase P**:
`CREATE UNIQUE INDEX uq_bookings_slot_client ON bookings (availability_slot_id,
client_profile_id) WHERE status <> 'CANCELLED'`.
So one client may hold at most one live (CONFIRMED or COMPLETED) booking on a slot, and
cancelling frees their seat for re-booking. How many *different* clients a slot takes is
`availability_slots.max_clients`, enforced in `SlotCapacityService`, not by an index. The
JPA mapping declares `unique = true` on the join column, which is only a stale mapping
hint — the database is the partial index above.

Before Phase P this index was `uq_bookings_slot ON bookings (availability_slot_id)`, which
capped every slot at one live booking whatever `max_clients` said.

CHECK: `scheduled_end > scheduled_start` · `price >= 0` · `status` ∈
CONFIRMED/CANCELLED/COMPLETED · `completed_by` ∈ COACH/CLIENT/SYSTEM · `session_type` ∈
IN_PERSON/ONLINE/INDIVIDUAL/ASSESSMENT_IN_PERSON/ASSESSMENT_ONLINE · `payment_method`
NULL or ∈ VISA/CASH/CREDIT/PACKAGE/MEMBERSHIP.

### payout_events
Append-only history of admin payout actions (phase_bt). A trigger refuses
UPDATE and DELETE. No foreign keys, on purpose: it records what happened and
must not block or be rewritten by the deletion of what it names.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| action | varchar(20) | NO | | HOLD / RELEASE_HOLD / SEND_TO_COACH / SEND_TO_GYM / SEND_TO_CLIENT |
| override_payout | boolean | NO | false | coach/gym send before the source was COMPLETED |
| source_type | varchar(12) | NO | | BOOKING / CLASS / PACKAGE / MEMBERSHIP |
| source_id | bigint | YES | | booking, class registration, client package or membership |
| payment_id | bigint | YES | | |
| client_membership_id | bigint | YES | | |
| recipient_type | varchar(10) | NO | | CLIENT / COACH / GYM |
| client_profile_id, coach_profile_id, gym_id | bigint | YES | | |
| amount | numeric(10,2) | NO | | >= 0 |
| previous_state, new_state | varchar(20) | YES | | READY / ON_HOLD / PAYEE_SUSPENDED / PROCESSING / SENT / FAILED / REFUNDED / PARTLY_REFUNDED |
| source_status | varchar(20) | YES | | lifecycle or ACTIVE/EXPIRED at the time |
| reason | varchar(500) | YES | | required for SEND_TO_CLIENT |
| failure_reason | varchar(500) | YES | | why a send FAILED (nothing moved) |
| admin_user_id | bigint | YES | | from the security context |
| payment_reference | varchar(100) | YES | | provider reference |
| payout_reference | varchar(40) | YES | | the ledger row's PO-/RF- reference |
| created_at | timestamp | NO | now() | |

A send is an attempt: a PROCESSING row committed on its own before money
moves, then SENT (in the money's transaction) or FAILED (committed on its own
after the rollback, with `failure_reason`). A PROCESSING with no outcome after
2 minutes is read as FAILED (interrupted; nothing moved). A share's current
PROCESSING / FAILED is its latest attempt row.

A send or Send to client is also a `financial_transactions` row (the money
movement); a hold moves no money and is only here. Refunds made elsewhere
(cancellations, disputes, Admin → Bookings) are in the ledger, not here.

### payments
Regenerated from `pg_catalog` 2026-08-14 (phase_s and phase_y landed after the
2026-08-03 pass over the rest of this file).
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | YES | | FK -> bookings.id, UNIQUE |
| client_profile_id | bigint | YES | | FK -> client_profiles.id |
| amount | numeric(10,2) | NO | | |
| gym_payout_amount | numeric(10,2) | YES | | |
| paymob_transaction_id | varchar(100) | YES | | |
| status | varchar(20) | NO | 'PENDING' | |
| paid_at | timestamp | YES | | |
| created_at | timestamp | NO | now() | |
| coach_payout_amount | numeric(10,2) | NO | | |
| payer_type | varchar(10) | NO | 'CLIENT' | |
| purpose | varchar(20) | NO | 'BOOKING' | |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| gym_id | bigint | YES | | FK -> gyms.id |
| client_package_id | bigint | YES | | FK -> client_packages.id, UNIQUE (partial) |
| class_registration_id | bigint | YES | | FK -> class_registrations.id, UNIQUE (partial) |
| settlement_status | varchar(12) | NO | 'RELEASED' | HELD / RELEASED |
| released_at | timestamp | YES | | |
| coach_released_at | timestamp | YES | | phase_ba |
| gym_released_at | timestamp | YES | | phase_ba |
| coach_payout_held_at | timestamp | YES | | phase_bt |
| coach_payout_held_by | bigint | YES | | phase_bt (user id, no FK) |
| coach_payout_hold_reason | varchar(500) | YES | | phase_bt |
| gym_payout_held_at | timestamp | YES | | phase_bt |
| gym_payout_held_by | bigint | YES | | phase_bt (user id, no FK) |
| gym_payout_hold_reason | varchar(500) | YES | | phase_bt |

`<side>_payout_held_*` (phase_bt, owner brief 2026-09-25): admin put that share
ON HOLD — still eligible, still listed, but the share claims
(`claimForRelease`, `claim<Side>ShareForRelease`) refuse it until admin releases
the hold. Only the current hold lives here; the history is `payout_events`.

`coach_released_at` / `gym_released_at` (phase_ba, owner decision 2026-09-19):
one side's share of a HELD payment was sent on its own because the other side's
payee is suspended. Each is claimed by a conditional UPDATE (`… IS NULL`), so a
share is sent exactly once; the claim that takes the last share with money in
it also sets `settlement_status = 'RELEASED'` and `released_at`. A payment sent
whole leaves both NULL. Earnings/revenue count a side's share once it is
credited — RELEASED or that side's column set — dated
`COALESCE(<side>_released_at, released_at, paid_at)`.

CHECK: all amounts `>= 0` · `status` ∈ PENDING/COMPLETED/FAILED/REFUNDED ·
`payer_type` ∈ CLIENT/COACH/GYM · `purpose` ∈ BOOKING/PENALTY/PACKAGE/CLASS.

`chk_payments_shape` ties the four purposes to the columns each one needs: a
BOOKING has its booking and client, a PACKAGE has its client_package and client,
a CLASS has its class_registration and client, a PENALTY has whichever of
client/coach/gym owed it. `booking_id` and `client_profile_id` are nullable only
so the other shapes can exist — a booking payment still requires both.

**Every stream splits on the same number**, `coach_profiles
.gym_revenue_share_percentage` (stored as the GYM's cut), but not in the same
direction:

- BOOKING and PACKAGE are the coach's to sell. The gym takes its cut and the
  coach keeps the remainder; an independent coach keeps 100% and
  `gym_payout_amount` is null.
- CLASS is the gym's — its room, its schedule, its client, with the coach
  staffed on. The coach receives their agreed share and the **gym** keeps the
  remainder; a class with no coach assigned is 100% the gym's and
  `coach_payout_amount` is 0.

`uq_payments_client_package_id` and `uq_payments_class_registration_id` are
partial unique indexes (`WHERE … IS NOT NULL`), which is what makes recording a
split idempotent across the coach, gym, and auto-confirm sweeper paths. A CLASS
row is flipped to REFUNDED when the place is cancelled, since revenue queries
only count COMPLETED.

### FitLink Tokens (phase_bu)

An internal currency, bought by card and spent on sessions, class places,
packages and memberships. Whole Tokens; never expire; never cashed out. A
product's Token cost is its EGP price (after any promo) converted and rounded
**up**; the value of a Token is **locked when it is bought** (per lot), and
spending takes the oldest lots first until the Tokens taken are worth at least
the price. Owner decisions 2026-09-25.

| Table | What it holds |
|---|---|
| `token_settings` | One row (`id = 1`): `token_value_egp` — the value new Tokens lock in; `updated_by`. A missing row reads as `fitlink.tokens.default-value-egp` (100). |
| `token_packages` | The Token store: `tokens`, `price_egp`, `is_active`, `sort_order`. A price below `tokens × value` is a discount FitLink absorbs. |
| `token_purchases` | A card checkout: `tokens`, `price_egp`, `unit_value_egp` (copied at start), `status` PENDING → PAID / FAILED, `provider`, `provider_reference` (unique per provider). PAID only via the conditional claim after the server confirmed the charge (webhook or verify). |
| `token_wallets` | `client_profile_id` PK, `balance` (CHECK ≥ 0). Locked FOR UPDATE by every movement; moved only by conditional UPDATE. |
| `token_lots` | Tokens at one locked value: `source` PURCHASE / ADMIN_CREDIT, `token_purchase_id` (unique), `units_total`, `units_remaining` (0..total), `unit_value_egp`. |
| `token_transactions` | The append-only ledger (trigger refuses UPDATE/DELETE): `type` PURCHASE / PAYMENT / REFUND / ADMIN_CREDIT / ADMIN_DEBIT / ADJUSTMENT, signed `amount`, `balance_before`/`after` (CHECK after = before + amount), `egp_amount`, `reference_type` + `reference_id` (BOOKING / CLASS_REGISTRATION / CLIENT_PACKAGE / CLIENT_MEMBERSHIP / TOKEN_PURCHASE), `payment_id`, `client_membership_id`, `token_purchase_id`, `description`, `created_by` (required for admin rows). `uq_tt_payment_once` = one PAYMENT per thing bought; `uq_tt_purchase_once` = one PURCHASE credit per card purchase. |
| `token_lot_movements` | Append-only: which lots each ledger row took from (−) or gave back to (+), so refunds restore the very Tokens spent. |

Refunds of a Token purchase come back as Tokens (ClientRefunds decides from
the ledger, never from a method column), worked out by value: FitLink keeps the
fewest spent Tokens still worth the EGP it keeps. `financial_transactions`
gained `token_purchase_id`, type `TOKEN_PURCHASE` and source `TOKENS` for card
sales of Tokens. `payment_method` CHECKs on bookings / class_registrations /
client_packages / client_memberships accept `TOKENS`; `CASH` (and bookings'
`CREDIT`) remain readable on historical rows only — the application refuses
both for anything new.

### promo_codes
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| code | varchar(50) | NO | | UNIQUE |
| discount_type | varchar(15) | NO | | |
| discount_value | numeric(10,2) | NO | | |
| scope | varchar(15) | NO | | |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| gym_id | bigint | YES | | FK -> gyms.id |
| expires_at | timestamp | YES | | |
| is_active | boolean | NO | true | |
| created_at | timestamp | NO | | |
| owner_client_profile_id | bigint | YES | | FK -> client_profiles.id |
| single_use | boolean | NO | false | |

CHECK: `discount_type` ∈ PERCENTAGE/FIXED_AMOUNT · `scope` ∈ PLATFORM/COACH/GYM/CLIENT/CLIENT_LIST,
with exactly the matching owner column set and the others NULL
(`chk_promo_codes_scope_fields`; PLATFORM and CLIENT_LIST set none). `max_per_client`
NULL = no limit per client.

### promo_code_clients
phase_ay — the clients a `CLIENT_LIST` code is for.

| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| promo_code_id | bigint | NO | | PK, FK -> promo_codes.id (ON DELETE CASCADE) |
| client_profile_id | bigint | NO | | PK, FK -> client_profiles.id (ON DELETE CASCADE) |

### promo_code_redemptions
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| promo_code_id | bigint | NO | | FK -> promo_codes.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| context_type | varchar(20) | NO | | |
| context_id | bigint | NO | | polymorphic, no FK |
| discount_amount | numeric(10,2) | NO | | |
| redeemed_at | timestamp | NO | | |
| cancelled_at | timestamp | YES | | phase_av — what it paid for was cancelled |
| use_returned | boolean | NO | false | phase_av — that cancellation gave the use back |

CHECK: `context_type` ∈ BOOKING/CLASS/MEMBERSHIP/PACKAGE · `use_returned` only with
`cancelled_at` set (`ck_promo_redemptions_returned_when_cancelled`). Every promo limit
counts only rows with `use_returned = false`.

### loyalty_perks
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| name | varchar(150) | NO | | |
| description | varchar(500) | YES | | |
| point_cost | integer | NO | | |
| redemption_limit | integer | YES | | |
| scope | varchar(15) | NO | | |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| gym_id | bigint | YES | | FK -> gyms.id |
| is_active | boolean | NO | true | |
| created_at | timestamp | NO | now() | |

CHECK: `scope` ∈ PLATFORM/COACH/GYM with exactly the matching owner column set.

### loyalty_perk_redemptions
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| loyalty_perk_id | bigint | NO | | FK -> loyalty_perks.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| points_spent | integer | NO | | |
| redeemed_at | timestamp | NO | now() | |

### penalty_charges
No-show / late-cancellation charges, and the compensation side of them.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | YES | | FK -> client_profiles.id |
| booking_id | bigint | YES | | FK -> bookings.id |
| class_registration_id | bigint | YES | | FK -> class_registrations.id |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| gym_id | bigint | YES | | FK -> gyms.id |
| amount | numeric(10,2) | NO | | |
| paid | boolean | NO | false | |
| created_at | timestamp | NO | | |
| paid_at | timestamp | YES | | |
| payer_type | varchar(10) | NO | 'CLIENT' | |
| class_schedule_id | bigint | YES | | FK -> class_schedules.id |
| reversed_amount | numeric(10,2) | NO | 0 | |

CHECK `chk_penalty_charges_one_source`: exactly one of `booking_id` /
`class_registration_id` / `class_schedule_id` is set.

### penalty_appeals
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| penalty_charge_id | bigint | NO | | FK -> penalty_charges.id |
| submitted_by_user_id | bigint | NO | | FK -> users.id |
| reason | varchar(1000) | NO | | |
| evidence | text | YES | | |
| status | varchar(10) | NO | 'PENDING' | |
| admin_notes | varchar(500) | YES | | |
| reversed_amount | numeric(10,2) | YES | | |
| submitted_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

CHECK: `status` ∈ PENDING/APPROVED/REJECTED.

### appeals
Suspension appeals (US-36; owner decision 2026-09-20): a suspended client, coach
or gym appeals the reason it was suspended, and an admin reinstates or rejects.
Not penalty appeals — `penalty_appeals` above contest one penalty charge and
move money; the two tables and queues are separate.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id |
| reason | varchar(1000) | NO | | |
| status | varchar(10) | NO | 'PENDING' | |
| admin_notes | varchar(500) | YES | | |
| submitted_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |
| suspension_reason | varchar(500) | YES | | |

CHECK: `status` ∈ PENDING/APPROVED/REJECTED/CLOSED (phase_bn). UNIQUE
`uq_appeals_one_pending_per_user` (user_id) WHERE status = 'PENDING' — one open
appeal per account. `reason` is the appeal's text (the API calls it `text`);
`suspension_reason` is the account's suspension reason copied at submission, so
the history still says what each appeal was against. APPROVED reinstates through
the ordinary reinstatement path; REJECTED carries the admin's reply in
`admin_notes`, and the account may appeal again; CLOSED means the suspension
ended some other way (lifted from the user list, or timed out) while it was open.

### disputes
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | YES | | FK -> bookings.id |
| raised_by_user_id | bigint | NO | | FK -> users.id |
| reason | varchar(1000) | NO | | |
| status | varchar(20) | NO | 'OPEN' | |
| resolution_notes | varchar(1000) | YES | | |
| refund_issued | boolean | NO | false | |
| created_at | timestamp | NO | now() | |
| resolved_at | timestamp | YES | | |
| class_registration_id | bigint | YES | | FK -> class_registrations.id |
| redeemed | boolean | NO | false | |
| client_package_id | bigint | YES | | FK -> client_packages.id, UNIQUE (partial) |
| client_membership_id | bigint | YES | | FK -> client_memberships.id, UNIQUE (partial) |
| paid_amount | numeric(10,2) | YES | | |
| refund_percentage | numeric(5,2) | YES | | |
| refund_amount | numeric(10,2) | YES | | |

CHECK: `status` ∈ OPEN/RESOLVED/REJECTED · exactly one of the four target ids is
set (`ck_disputes_one_source`) · `ck_disputes_refund_percentage` keeps the
percentage in (0, 100] · `ck_disputes_refund_amounts` keeps both money columns
non-negative.

The three refund columns are the record of an admin's ruling and are all null
until one is made. `refund_percentage` is what the admin granted — partial
refunds exist so a half-valid complaint can be settled at 40% rather than all or
nothing. `paid_amount` is what the client had actually handed over, snapshotted
because a fully refunded payment stops being countable afterwards.
`refund_amount` is the EGP that resolved to, and is authoritative: it is both
what the client is credited at redemption and what was taken back off the coach
and gym, so the two sides are the same number rather than two roundings of one
sum. Disputes resolved before these columns existed keep nulls and fall back to
refunding the whole paid amount.

---

## Ratings & Reviews

### coach_ratings
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | YES | | FK -> bookings.id, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| stars | smallint | NO | | |
| review_text | varchar(1000) | YES | | |
| created_at | timestamp | NO | | |
| moderation_status | varchar(10) | NO | 'VISIBLE' | |
| class_registration_id | bigint | YES | | FK -> class_registrations.id, UNIQUE |

CHECK `ck_coach_ratings_one_source`: exactly one of `booking_id` /
`class_registration_id` · `stars` 1–5.

**Always null-check `getBooking()`** — a class rating has no booking.

### gym_ratings
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| class_registration_id | bigint | NO | | FK -> class_registrations.id, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| gym_id | bigint | NO | | FK -> gyms.id |
| stars | smallint | NO | | |
| review_text | varchar(1000) | YES | | |
| created_at | timestamp | NO | | |
| moderation_status | varchar(10) | NO | 'VISIBLE' | |

CHECK: `stars` 1–5.

### package_ratings
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_package_id | bigint | NO | | FK -> client_packages.id, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| stars | smallint | NO | | |
| review_text | varchar(1000) | YES | | |
| created_at | timestamp | NO | | |
| moderation_status | varchar(10) | NO | 'VISIBLE' | |

CHECK: `stars` 1–5.

---

## Health Tracking

### health_metrics
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| weight_kg | double precision | NO | | |
| bmr | integer | NO | | |
| recorded_at | timestamp | NO | now() | |
| height_cm | double precision | NO | | |
| fitness_goal | varchar(200) | YES | | |
| activity_level | varchar(30) | YES | | |
| medical_info | varchar(1000) | YES | | |

CHECK: `activity_level` ∈ SEDENTARY/LIGHTLY_ACTIVE/MODERATELY_ACTIVE/VERY_ACTIVE/EXTRA_ACTIVE.
`EXTRA_ACTIVE` is accepted by the DB and the API but is absent from the BMR multiplier
table in the UI, so it can't currently be picked.

### health_metric_annotations
Coach notes on a client's logged metric.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| health_metric_id | bigint | NO | | FK -> health_metrics.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| text | varchar(1000) | NO | | |
| created_at | timestamp | NO | now() | |

### health_notes
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| note_type | varchar(20) | NO | | |
| description | varchar(1000) | NO | | |
| recorded_at | timestamp | NO | now() | |
| pdf_attachment | text | YES | | |
| pdf_status | varchar(10) | NO | 'PENDING' | |
| pdf_rejection | varchar(300) | YES | | |

CHECK: `note_type` ∈ INJURY/MEDICAL · `pdf_status` ∈ PENDING/APPROVED/REJECTED.

---

## Workouts

### workout_templates
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| name | varchar(150) | NO | | |
| created_at | timestamp | NO | now() | |

### template_exercises
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| workout_template_id | bigint | NO | | FK -> workout_templates.id |
| name | varchar(150) | NO | | |
| sets | integer | YES | | |
| reps | integer | YES | | |
| rest_seconds | integer | YES | | |
| notes | varchar(500) | YES | | |
| order_index | integer | NO | | |

### workout_plans
The plan a coach assigns for one specific booking.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| name | varchar(150) | NO | | |
| notes | varchar(2000) | YES | | |
| created_at | timestamp | NO | now() | |
| booking_id | bigint | NO | | FK -> bookings.id, UNIQUE |

There is no `is_active` column — a plan is scoped to its booking, one plan per booking.

### exercises
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| workout_plan_id | bigint | NO | | FK -> workout_plans.id |
| name | varchar(150) | NO | | |
| sets | integer | YES | | |
| reps | integer | YES | | |
| rest_seconds | integer | YES | | |
| notes | varchar(500) | YES | | |
| order_index | integer | NO | | |

### workout_logs
What was actually done in a session (vs. the assigned plan).
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| created_at | timestamp | NO | now() | |
| updated_at | timestamp | YES | | |

### logged_exercises
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| workout_log_id | bigint | NO | | FK -> workout_logs.id |
| name | varchar(150) | NO | | |
| sets | integer | YES | | |
| reps | integer | YES | | |
| weight | numeric(6,2) | YES | | |
| notes | varchar(500) | YES | | |
| order_index | integer | NO | | |

### session_notes
Coach's private notes on a booking.
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id, UNIQUE |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| note_text | varchar(2000) | NO | | |
| created_at | timestamp | NO | | |
| updated_at | timestamp | YES | | |

---

## Nutrition — grocery lists

Transcribed from `src/main/resources/db/phase_ad_grocery_lists.sql` rather than
pulled from `pg_catalog`: the migration has not been run against the live
database yet, so there is nothing to query. Re-verify against the catalog after
applying it. The diet-plan tables from phase_aa/phase_ab (`diet_plans`,
`diet_food_items`, `diet_plan_requests`, `diet_templates`,
`diet_template_items`) are also still missing from this dictionary.

### grocery_lists
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | YES | | FK -> coach_profiles.id |
| client_package_id | bigint | YES | | FK -> client_packages.id |
| list_date | date | NO | | |
| source | varchar(10) | NO | | |
| title | varchar(150) | NO | | |
| notes | varchar(2000) | YES | | |
| completed_at | timestamp | YES | | |
| created_at | timestamp | NO | now() | |
| updated_at | timestamp | YES | | |

CHECK: `source` ∈ COACH/CLIENT · `chk_grocery_lists_coach_shape` ties the two
together — a COACH list has an author, a CLIENT list has none.

UNIQUE: `uq_grocery_lists_client_date` on `(client_profile_id, list_date)` — one
list per client per day, whoever wrote it. Separate from the diet plan's index on
its own table, so a client can hold a plan **and** a list for the same day.

### grocery_items
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| grocery_list_id | bigint | NO | | FK -> grocery_lists.id ON DELETE CASCADE |
| category | varchar(16) | NO | | |
| name | varchar(150) | NO | | |
| brand | varchar(120) | YES | | |
| quantity | numeric(8,2) | YES | | |
| unit | varchar(10) | YES | | |
| notes | varchar(500) | YES | | |
| purchased | boolean | NO | false | |
| order_index | integer | NO | 0 | |

CHECK: `category` ∈ PRODUCE/DAIRY/PROTEIN/BAKERY/GRAINS/PANTRY/FROZEN/BEVERAGES/
SUPPLEMENTS/OTHER · `unit` NULL or ∈ GRAM/ML/PIECE/SERVING/CUP/TBSP/TSP/OZ (the
same set `diet_food_items.portion_unit` uses).

`purchased` is the only column here with no diet-plan counterpart, and the only
field a client may change on a list their coach wrote.

### grocery_list_requests
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| client_package_id | bigint | NO | | FK -> client_packages.id |
| list_date | date | NO | | |
| status | varchar(10) | NO | 'PENDING' | |
| note | varchar(500) | YES | | |
| decline_reason | varchar(300) | YES | | |
| created_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

CHECK: `status` ∈ PENDING/FULFILLED/DECLINED.

UNIQUE (partial): `uq_grocery_list_requests_client_date` on
`(client_profile_id, list_date) WHERE status <> 'DECLINED'` — one live request
per day, and a declined day can be asked for again.

### grocery_templates
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id ON DELETE CASCADE |
| name | varchar(150) | NO | | |
| notes | varchar(2000) | YES | | |
| created_at | timestamp | NO | now() | |

### grocery_template_items
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| grocery_template_id | bigint | NO | | FK -> grocery_templates.id ON DELETE CASCADE |
| category | varchar(16) | NO | | |
| name | varchar(150) | NO | | |
| brand | varchar(120) | YES | | |
| quantity | numeric(8,2) | YES | | |
| unit | varchar(10) | YES | | |
| notes | varchar(500) | YES | | |
| order_index | integer | NO | 0 | |

CHECK: same two closed sets `grocery_items` constrains. No `purchased` column — a
template has never been shopped.

### workout_plan_requests
From `src/main/resources/db/phase_ae_workout_plan_requests.sql`, same caveat as
the grocery tables above.

| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id ON DELETE CASCADE, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| status | varchar(10) | NO | 'PENDING' | |
| note | varchar(500) | YES | | |
| created_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

CHECK: `status` ∈ PENDING/FULFILLED — two values, not the three the diet and
grocery requests carry. There is no DECLINED because a coach who doesn't want
to write a plan simply doesn't, and the session goes ahead regardless; nothing
is held open that a refusal would need to release.

UNIQUE: `uq_workout_plan_requests_booking` on `(booking_id)` — total, not
partial, for the same reason.

Unlike the other two request tables this one consults no package: the client
already paid for the session, however they paid. What gates it is the session
being **online**, checked in the service against the slot's `delivery_mode`
(falling back to `bookings.session_type`) rather than by a constraint here —
a booking can be moved between modes, and a CHECK on a column this table
doesn't own could not follow it.

---

## Package messaging (phase_bv, 2026-09-26)

Coach ↔ client conversations, each about one package purchase. Not user-to-user
chat: nothing can be created without a `client_packages` row both people are on.
Whether a conversation may still be written to is derived from the package on
every request (paid, coach assigned, not expired / refunded / used up, still
this coach, neither side suspended) — deliberately not stored.

### package_conversations
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| client_package_id | bigint | NO | | FK -> client_packages.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| created_at | timestamp | NO | now() | |
| updated_at | timestamp | NO | now() | |
| last_message_id | bigint | YES | | FK -> package_messages.id |
| last_message_at | timestamp | YES | | |
| client_last_read_message_id | bigint | YES | | read watermark |
| coach_last_read_message_id | bigint | YES | | read watermark |

UNIQUE `uq_pkg_conv_package_coach (client_package_id, coach_profile_id)` — one per
purchase and coach; the coach is stored because a gym can reassign a package's
coach, which starts a new conversation and leaves the old one read-only.
Indexes `(coach_profile_id, last_message_at DESC)`, `(client_profile_id, last_message_at DESC)`.

### package_messages
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| conversation_id | bigint | NO | | FK -> package_conversations.id |
| sender_user_id | bigint | NO | | FK -> users.id (always the session) |
| sender_role | varchar(10) | NO | | CHECK CLIENT / COACH |
| message_type | varchar(10) | NO | 'TEXT' | CHECK TEXT (widen for attachments) |
| content | varchar(2000) | NO | | CHECK not blank |
| created_at | timestamp | NO | now() | |

Append-only. Indexes `(conversation_id, id DESC)` (history pages, unread counts),
`(sender_user_id)`.

---

## QR scan log (outcome values)

The QR tables (`qr_credentials`, `qr_scan_events`, created by phase_ai) are
described in SECURITY-QR.md rather than here. One constraint is worth naming:

- `qr_scan_events.outcome` — CHECK `ck_qr_scan_outcome`: VALID, EXPIRED,
  ALREADY_USED, REVOKED, INVALID, NOT_AUTHORIZED, RATE_LIMITED, and (phase_bb)
  CLIENT_IN_DEBT — a real code presented to the right coach or gym, refused
  because the client holding it owes FitLink money. The code stays live.
  (phase_bh) SCANNER_SUSPENDED — the scanner's own account is suspended, and a
  suspended coach or gym may redeem only an existing package (coach) or
  membership (gym) pass, and nothing while they have none. The code stays live.

## Relationship Summary

- `users` is the root identity; `client_profiles` and `coach_profiles` each 1:1 extend a
  user. `password_reset_tokens`, `notifications`, `appeals` and raised `disputes` hang off
  `users` directly.
- A client records training history through `client_previous_trainers` and
  `client_training_gyms` — each row points at a platform coach/gym **or** carries a
  free-text `other_name`, never both.
- Hiring: `gym_positions` receive `coach_applications`, or a gym sends `gym_invitations`.
  Accepting an application is the only thing that sets `coach_profiles.affiliated_gym_id`.
  Clients can message a coach pre-booking via `coach_inquiries`.
- Commerce: `membership_tiers` → `client_memberships` (gym-wide access) and
  `coach_packages` → `client_packages` (bundled sessions). Both carry a payment method and
  a confirmation status, because a cash purchase stays PENDING until confirmed.
- Scheduling: `working_hours` → `availability_slots` → `bookings`, supplemented by
  `waitlist_entries` and `reschedule_requests`. Group classes are
  `class_schedules` → `class_registrations`, with `class_issue_reports` for gym-side problems.
- A booking has at most one `payment`, one `workout_plan`, one `workout_log`, one
  `session_note`, one `coach_rating`, and one `package_cancellation_decision` — each
  enforced by a UNIQUE on `booking_id`.
- Money adjustments live in `promo_code_redemptions`, `loyalty_perk_redemptions` and
  `penalty_charges` (appealed through `penalty_appeals`). `credit_balance` exists on
  `client_profiles`, `coach_profiles` and `gyms`.
- Ratings feed one aggregate per party: `coach_ratings` (from a booking **or** a class
  registration), `gym_ratings` (class only), `package_ratings` (per purchased package).
- Nutrition: a client-day holds at most one `diet_plan` and at most one
  `grocery_list`, each written by the client or by a coach they hold a
  `coach_packages.includes_diet_plan` package with. Both are asked for through
  their own request table (`diet_plan_requests`, `grocery_list_requests`) and
  both can be seeded from a coach-owned template (`diet_templates`,
  `grocery_templates`), which is copied rather than linked.
- The third request completes the set: `workout_plan_requests` hangs off a
  `booking` (one per session, UNIQUE) rather than off a package, because the
  session is already paid for. Writing the `workout_plan` for that booking is
  what fulfils it — there is no separate accept step.

## Regenerating this document

There is no schema-doc generator in the repo. This file was produced by querying
`pg_catalog` directly (columns from `pg_attribute` + `pg_attrdef`, keys from
`pg_constraint`, partial indexes from `pg_indexes`). The database is the only source of
truth: the schema is hand-run SQL under `ddl-auto=validate`, so a clean application boot
also proves the JPA entities match what is documented here.
