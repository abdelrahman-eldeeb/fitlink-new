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

CHECK: `role` ∈ CLIENT/COACH/GYM_MANAGER/ADMIN · `status` ∈ ACTIVE/SUSPENDED · `gender` ∈ male/female.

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

CHECK: `status` ∈ OPEN/CLOSED · `required_count >= 1`.

A position closes explicitly (gym action) or automatically once `required_count`
applications are ACCEPTED. Closed rows are retained but no longer listed to the gym.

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

UNIQUE (`gym_id`, `coach_profile_id`, `position_id`) via `uq_gym_invitation` ·
CHECK: `status` ∈ PENDING/ACCEPTED/DECLINED.

### coach_applications
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| gym_position_id | bigint | NO | | FK -> gym_positions.id |
| coach_profile_id | bigint | NO | | FK -> coach_profiles.id |
| status | varchar(20) | NO | 'PENDING' | |
| applied_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

CHECK: `status` ∈ PENDING/ACCEPTED/REJECTED.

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

CHECK: `payment_method` NULL or ∈ VISA/CASH · `payment_confirmation_status` ∈
PENDING/CONFIRMED/REJECTED.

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

CHECK: `end_time > start_time` · `total_slots > 0` · `available_slots >= 0` and
`<= total_slots` · `coach_assignment_status` ∈ PENDING/ACCEPTED · assignment pairing —
`coach_profile_id` and `coach_assignment_status` are both NULL or both set.

### class_registrations
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| class_schedule_id | bigint | NO | | FK -> class_schedules.id, UNIQUE (schedule, client) |
| client_profile_id | bigint | NO | | FK -> client_profiles.id, UNIQUE (schedule, client) |
| status | varchar(20) | NO | 'REGISTERED' | |
| registered_at | timestamp | NO | now() | |

CHECK: `status` ∈ REGISTERED/CANCELLED/ATTENDED/FULL.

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

### payments
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| booking_id | bigint | NO | | FK -> bookings.id, UNIQUE |
| client_profile_id | bigint | NO | | FK -> client_profiles.id |
| amount | numeric(10,2) | NO | | |
| gym_payout_amount | numeric(10,2) | YES | | |
| paymob_transaction_id | varchar(100) | YES | | |
| status | varchar(20) | NO | 'PENDING' | |
| paid_at | timestamp | YES | | |
| created_at | timestamp | NO | now() | |
| coach_payout_amount | numeric(10,2) | NO | | |

CHECK: all amounts `>= 0` · `status` ∈ PENDING/COMPLETED/FAILED/REFUNDED.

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

CHECK: `discount_type` ∈ PERCENTAGE/FIXED_AMOUNT · `scope` ∈ PLATFORM/COACH/GYM/CLIENT,
with exactly the matching owner column set and the others NULL
(`chk_promo_codes_scope_fields`).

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

CHECK: `context_type` ∈ BOOKING/CLASS/MEMBERSHIP/PACKAGE.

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
General account/decision appeals (broader than penalties).
| Column | Type | Null | Default | Key |
|---|---|---|---|---|
| id | bigint | NO | serial | PK |
| user_id | bigint | NO | | FK -> users.id |
| reason | varchar(1000) | NO | | |
| status | varchar(10) | NO | 'PENDING' | |
| admin_notes | varchar(500) | YES | | |
| submitted_at | timestamp | NO | now() | |
| responded_at | timestamp | YES | | |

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

CHECK: `status` ∈ OPEN/RESOLVED/REJECTED · at least one of `booking_id` /
`class_registration_id` is set (`disputes_target_check`).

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

## Regenerating this document

There is no schema-doc generator in the repo. This file was produced by querying
`pg_catalog` directly (columns from `pg_attribute` + `pg_attrdef`, keys from
`pg_constraint`, partial indexes from `pg_indexes`). The database is the only source of
truth: the schema is hand-run SQL under `ddl-auto=validate`, so a clean application boot
also proves the JPA entities match what is documented here.
