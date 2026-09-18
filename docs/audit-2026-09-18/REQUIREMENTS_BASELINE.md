# FitLink product requirements baseline (owner-supplied, 2026-09-18)

Source: the owner's "FitLink for Clients / Coaches / Gyms" briefs, as restated in the audit prompt.
These are the REQUIREMENTS BASELINE. They are NOT proof the code implements them. Where the brief and
the code (or earlier recorded owner decisions in HANDOFF.md) disagree, FLAG the discrepancy for Product
Owner review; do not silently pick one. Do not invent requirements beyond these.

Service area: Alexandria only. Currency EGP. Languages en + ar (RTL). Light + dark mode.

## CLIENT
Journey: SIGN UP → DISCOVER → BOOK AND PAY → SCAN IN WITH QR → TRAIN AND TRACK → RATE AND EARN POINTS

Discovery: nearby gyms & coaches; map showing gyms and independent coaches; search; filters; gym
profiles; coach profiles; ratings; 360° gym tours; Google Maps links; classes across gyms; recommended
coaches; recommendations by city and fitness goals; open-slot discovery.

Profile: personal details; city; fitness goals; language (ar/en, RTL); light/dark; privacy preference
for coach introductions; referral; view signed-in devices; sign out other devices.

Booking — client can buy: single coach sessions; gym classes; coach packages; gym memberships.
Single session: PICK COACH → PICK OPEN SLOT → PICK SESSION TYPE → CHOOSE PAYMENT METHOD → BOOKED → QR READY.
Session types: in-person 1:1; online; in-person first assessment; online first assessment.
In-person slot must not expose online-only types and vice versa. Price visible before payment.
Packages: session bundles; time-based; in-person; online; some include diet plans; ONE active package per coach.
Membership: time-based; gives gym access; some tiers include classes; membership-covered coach sessions
subject to one-session-per-day.
Gym assignment: client may book with a gym and let the gym choose the coach; booking created immediately,
gym then confirms the assigned coach.
Limits: one session with same coach per day; one membership-covered coach session per day; one active
package per coach.

Payments: Card (paid at booking, FitLink holds, released to gym/coach after visit confirmed by QR scan);
In-app credit (uses balance, refunds credited to it, same visit-confirmation behaviour as card);
Cash (paid in person, gym/coach confirms in app, cash package/membership becomes active after confirmation).
Promo codes from FitLink, gyms, coaches.

Welcome/referral: personal referral link; referrer earns points when friend signs up; referred friend gets a
one-time 15% welcome discount valid 30 days.

QR: MY PASSES — QR can be gym membership entry, class place, booked session, walk-in session from a package.
Flow: client opens My Passes → shows QR → gym/coach scans IN FITLINK → visit confirmed → points added.
QR must NOT be redeemable by phone camera, external scanner, website, or any non-FitLink mechanism.
Package & membership QR refresh every 30 s and work only on the signed-in device. Package session consumed by
the successful scan. Must test: expired, replayed, screenshot, other account's QR, wrong gym, wrong session,
used twice, outside valid time, unauthorized scanner, manipulated payload, concurrent scans.

Cancellations: >2h before start free; within 2h = 50% of price; unpaid late-cancel fee blocks new bookings
until paid. Package session cancel within 4h: coach decides consumed or returned.
Rescheduling: coach accepts/declines; max 2 reschedules per booking.
Waitlists: full class or taken slot → join waitlist; when it opens next client gets offer; 30 min to accept;
else passes to next. Gym/coach cancels → client full refund + notified. Reminders 4 h before session.

Progress: workout plans; workout history; diet plans; grocery lists; weight; height; health notes; Strava
runs; daily steps; Apple Health; Health Connect. Workout plans: coach creates, client follows, client logs
actual (pre-fillable from plan). Diet: one plan per day, coach-created for eligible packages, client may create
own, client marks completion. Grocery: one list per day, coach- or client-created, items checkable.
Health notes: injuries/how they feel; appropriate coaches can read. Strava: runs, rides, walks. Health data
is privacy-sensitive.

Ratings: represent real completed paid visits; rate session, class, package, membership; only after
completed AND paid. One written review per coach/gym; later visits add stars without review flooding.
Top coach badge at ≥ 4.8.
Problem reports: rating ≤ 3 stars can report; FitLink team reviews; client follows in My Reports.
Refunds: approved refunds credited as in-app credit. Penalty appeals: client can appeal penalties.

Loyalty points: gym membership 25; coach package 10; gym check-in 10; complete session 5; attend class 5;
refer friend who signs up 50. Spend on perks (FitLink/gym/coach funded; limited quantity).

Client rules: late cancel <2h = 50%; no new bookings until unpaid fee paid; package cancel <4h coach decides;
max 2 reschedules; waitlist offer 30 min; one session same coach per day; one membership-covered session per
day; one active package per coach; cash package/membership starts after confirmation; problem reporting for
ratings ≤3; refunds as in-app credit; account reported 5 times is suspended until FitLink review; Alexandria.

## COACH
Types: independent; gym-affiliated.
Profile: bio; specialties; years experience; certifications; approved certificates; before/after portfolio;
client-consented transformation photos; ratings; pricing; open slots; packages.
Independent coaches appear on client map at their entered location. Recommended by client city + goals.
Availability: set working hours; generate bookable slots; up to 4 weeks ahead; in-person and online; pricing.
Introductions: coach browses clients who allow introductions; sends an introduction.
Packages: session bundles; time-based; in-person; online. Diet plans in a package ONLY if coach has an
approved nutrition certificate.
Classes: gym-affiliated coaches teach gym classes; get agreed share of class revenue.
Coaching tools: workout plans; reusable workout templates; diet plans; grocery lists; reusable templates.
Sees: clients holding their packages; progress; health notes; private session notes.
Private session notes: add/edit within one day of the session.
Gym employment: browse positions; apply; receive invitations; accept; control whether gyms can invite them.
Revenue: independent keeps full price; gym-affiliated split per gym-defined rate for sessions/packages;
class revenue split per agreed share.
Earnings dashboard: session, package, class earnings; money waiting to be paid out; PDF export. Must reflect
money actually received, not pending.
QR: coach scans client QR in FitLink.
Payments: card/credit: client pays → FitLink holds → client arrives → QR scanned → FitLink releases share.
Cash: coach confirms; session/class cash auto-confirms 1 h after session end if no action; package/membership
cash must be confirmed within 5 days. Refused cash: booking cancelled; client gets penalty; penalty credited
per rules.
Coach cancellation: confirmed coach cancel costs flat EGP 100; client refunded fully; each cancel = strike;
3 strikes flags coach for review.
Slot changes: published slots changeable/withdrawable up to 6 h before start.
Approval: cannot open slots or sell packages until FitLink approval. Certificates must be approved.
Portfolio: before/after photos need explicit client consent.
Coach rules: approval before selling; cancel = EGP 100; 3 strikes = review; slot change ≥ 6 h; package cancel
<4h coach decides; unpaid penalties come from in-app balance; diet plans only for approved nutrition-certified
coaches; one active package per client/coach; private notes editable within one day; portfolio consent;
client late cancel 50%; max 2 reschedules; Alexandria.

## GYM
Public presence: venue page; map pin; cover photo; description; Google Maps link; membership tiers; class
timetable; coaches; ratings; 360° tour.
Discovery: client map; search; best-reviewed nearby gyms; weekly class discovery.
Sells: memberships; classes; PT sessions; coach packages.
Memberships: time-based tiers; price; length; class inclusion. A tier that has sold may be switched off,
must NOT be deleted; existing members keep access.
Classes: capacity, price, coach, timetable. Fill to capacity; full → waitlist. Cancel up to 6 h before start;
registered clients full refund + notified.
Promo codes / welcome discounts where implemented.
Coach management: post positions; review applications; browse coaches; search by name, city, specialty;
invite; set revenue share; manage coach schedules; assign coaches. Client may let gym choose coach; gym
assigns. Classes may be assigned to a named coach who may accept/decline; auto-assign where implemented.
Oversight: in-person sessions at gym; attendance; class turnout; membership renewals; revenue; money waiting
to be paid out.
Revenue: memberships, classes, share of coach sessions and packages. Dashboard distinguishes received,
pending payout, not yet received. PDF export if implemented.
Cash: confirm cash; track unpaid cash. Session/class auto-confirm 1 h after end; package/membership within
5 days; refused cash cancels booking and charges client penalty.
Revenue share: gym defines coach share for sessions and packages; class share per agreed terms.
QR: gym scans in FitLink; confirms membership entry, class attendance, PT session.
Approval: gym must be approved before scheduling classes and selling memberships. Approval status controls
marketplace visibility.
Penalties: unpaid penalties come from gym in-app balance; while owing, scheduling new classes paused.
Gym rules: approval before selling; class cancel cutoff 6 h; slot change/withdraw cutoff 6 h; late client
cancel 50%; sold tiers cannot be deleted; members keep access; Alexandria.

## HIGH-RISK DOMAINS (deeper testing than CRUD)
Authentication; authorization; roles; booking; availability; scheduling; double-booking; package
consumption; membership entitlement; class capacity; waitlists; QR redemption; payments; hold/release;
cash; refunds; in-app credit; penalties; revenue sharing; payouts; loyalty points; referrals; promo codes;
coach approval; gym approval; certificate approval; reviews; problem reports; suspensions; health data;
health notes; portfolio consent; private coach notes; device/session management.

## FINDING FORMAT (shared backlog)
ID · Agent · Category · Title · Description · Evidence (file:line, test output, or reproduction) ·
Affected Files · Affected Feature · Severity (CRITICAL/HIGH/MEDIUM/LOW/INFO) · Priority ·
Launch Criticality (BLOCKER/PRE-LAUNCH/POST-LAUNCH/OPTIONAL) · Confidence · Recommended Fix · Status ·
Assigned Agent · Verification · Regression Risk.
Do not inflate severity. Cosmetic issues are never blockers. Never print secrets — redact.
