# FitLink — Authorization Matrix

What each kind of account may do to each resource, and under what condition.

Companion to [SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md), which
lists every endpoint individually. This file is the intent; that file is the
surface. Where they disagree, the code wins and both are wrong.

## Notation

| | |
|---|---|
| **ALLOW** | Permitted for any account of this role |
| **DENY** | Refused by role alone, before any record is loaded — `RoleGuard`, 403 |
| **COND** | Role permits it; a further condition decides. The condition is stated. |
| — | No such operation on this resource |

ADMIN is omitted from the per-resource tables: administrators short-circuit both
guards, and the administrative surface is pinned by route in `SecurityConfig`.
Read every ADMIN cell as ALLOW. That is a deliberate design decision, not an
oversight — see *Where this model is weak* at the end.

## The two layers

A request must pass both, in this order:

1. **Role** — `RolePolicy` says which kinds of account may ever reach the
   endpoint. Failure is **403**: it reveals nothing about whether a record
   exists, because the answer is the same for every id.
2. **Ownership / relationship** — `OwnershipGuard` says whether this record is
   yours, or belongs to someone you serve. Failure is **404**: "it exists but
   is not yours" confirms the id is real, which is exactly what an attacker
   walking through numbers wants.

Session identity is never taken from the request. Where an endpoint accepts
`clientProfileId`, `coachProfileId` or `userId`, `SessionOwnership` treats it as
a claim to verify against the session, never as an instruction — an admin
excepted.

**Both failures look identical from a screen**, which is worth knowing before
debugging one: a 403 is the role rule, a 404 is ownership, and widening one
without the other only changes which. Seven endpoints were dead because each
layer refused a different role and nothing added the two refusals together
(§6t).

### The coach's employing gym

A gym is a third party to its affiliated coaches' data — neither the owner nor a
stranger. It runs the timetable they work to, settles the cash their clients
hand over at its desk, and sells packages on their behalf, so
`OwnershipGuard.AFFILIATED_GYM_COACH_ROUTES` admits it on exactly those routes
and no others:

| The gym operates | The coach keeps |
|---|---|
| `availability`, `working-hours` | earnings, pricing |
| `session-payments`, `package-clients`, `packages` | templates, plans, certifications, portfolio, profile |
| `GET /api/bookings/coach/*` | everything else under `/api/coaches/{id}` |

Scoped twice: the route must be on that list **and** the coach must be on that
gym's books. A path carrying a `coachProfileId` is subject to this wherever it
appears — including `/api/gyms/{gymId}/coaches/{coachProfileId}/packages`, which
does not begin `/api/coaches`.

---

## Booking

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| CREATE | **COND** — own profile; slot has capacity; no unpaid penalty | DENY | DENY |
| READ | **COND** — is the booking's client | **COND** — is the booking's coach | **COND** — booking is at this gym |
| CANCEL | **COND** — own booking; late cancellation incurs a penalty | DENY (uses coach-cancel) | DENY |
| COACH-CANCEL | DENY | **COND** — is the booking's coach | DENY |
| COMPLETE | DENY | **COND** — is the booking's coach | DENY |
| SESSION NOTE (read/write) | DENY | **COND** — is the booking's coach | DENY |
| WORKOUT LOG | **COND** — is the booking's client | **COND** — is the booking's coach | DENY |
| RESCHEDULE (request) | **COND** — own booking | DENY | DENY |
| RESCHEDULE (approve/reject) | DENY | **COND** — is the booking's coach | DENY |
| CONFIRM ASSIGNMENT | DENY | **COND** — is the assigned coach | DENY |
| REASSIGN COACH | DENY | DENY | **COND** — booking is at this gym |
| CASH CONFIRM / REJECT | DENY | **COND** — received the cash | **COND** — received the cash |
| RATE | **COND** — own, completed booking | DENY | DENY |

The client cannot complete or coach-cancel *even for their own booking* — the
actor's role is derived from the session, never from `completedBy` or a supplied
`coachProfileId`. That is the fix recorded in `BookingActionOwnershipTest`.

## Waitlist

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| JOIN | **COND** — own profile | DENY | DENY |
| READ own entries | **COND** — own profile | DENY | DENY |
| LEAVE | **COND** — own entry, session-derived | DENY | DENY |
| CONFIRM OFFER (slot/class) | **COND** — own entry, session-derived; offer live and unexpired | DENY | DENY |

Confirming charges, so it is pinned to the session. Supplying a matched
`entryId` + `clientProfileId` belonging to someone else no longer suffices —
that was a real defect, closed with `WaitlistOfferOwnershipTest`.

## Class / class registration

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ schedule | ALLOW | ALLOW | ALLOW |
| REGISTER | **COND** — own profile; seat available | DENY | DENY |
| CANCEL registration | **COND** — own registration | DENY | DENY |
| READ roster | DENY | **COND** — assigned coach | **COND** — owns the class |
| MARK ATTENDANCE | DENY | **COND** — assigned coach | **COND** — owns the class |
| CREATE / DEACTIVATE class | DENY | DENY | **COND** — owns the gym |
| ASSIGN COACH | DENY | DENY | **COND** — owns the gym |
| ADJUST CAPACITY | DENY | **COND** — assigned coach | **COND** — owns the class |
| CASH CONFIRM / REJECT | DENY | **COND** — received the cash | **COND** — received the cash |
| RAISE ISSUE | DENY | DENY | **COND** — owns the gym |
| RATE | **COND** — attended | DENY | DENY |

## Package (coach product) and client package

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ catalogue | ALLOW | ALLOW | ALLOW |
| CREATE / DEACTIVATE / REACTIVATE | DENY | **COND** — own catalogue | **COND** — the coach is affiliated |
| PURCHASE | **COND** — own profile | DENY | DENY |
| READ purchased | **COND** — is the buyer | **COND** — is the serving coach | **COND** — sold at this gym |
| ASSIGN COACH | DENY | DENY | **COND** — package sold at this gym |
| CANCEL (request) | **COND** — own package | DENY | DENY |
| CANCEL (decide) | DENY | **COND** — is the serving coach | **COND** — sold at this gym |
| CASH CONFIRM / REJECT | DENY | **COND** — received the cash | **COND** — received the cash |
| DISPUTE (raise) | **COND** — is the buyer | DENY | DENY |
| DISPUTE (resolve) | DENY | DENY | DENY — **ADMIN only** |
| RATE | **COND** — is the buyer, package ended | DENY | DENY |
| READ who holds one | DENY | **COND** — own catalogue | **COND** — the coach is affiliated |

A gym sells packages on an affiliated coach's behalf
(`POST /api/gyms/{gymId}/coaches/{coachProfileId}/packages`), so it administers
their lifecycle too. Raising a dispute stays the buyer's: a dispute counts
against whoever provided the session, so a provider raising one reports
themselves.

## Membership and membership tier

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ tiers | ALLOW | ALLOW | ALLOW |
| CREATE / ACTIVATE / DEACTIVATE tier | DENY | DENY | **COND** — owns the gym |
| PURCHASE | **COND** — own profile | DENY | DENY |
| READ purchased | **COND** — is the holder | **COND** — coach-specific variant is theirs | **COND** — sold at this gym |
| CASH CONFIRM / REJECT | DENY | **COND** — received the cash | **COND** — received the cash |
| ENTRY PASS (QR) | **COND** — is the holder; membership active | DENY | DENY |
| DISPUTE (raise) | **COND** — is the holder | DENY | DENY |
| RATE | **COND** — is the holder | DENY | DENY |

## Money — penalties, appeals, credit, escrow

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ own balance / charges | **COND** — own | **COND** — own | **COND** — own |
| PAY OFF penalty | **COND** — own | **COND** — own | **COND** — own |
| REDEEM credit against penalty | **COND** — own | **COND** — own | **COND** — own |
| APPEAL a penalty | **COND** — own charge | **COND** — own charge | **COND** — own charge |
| DECIDE an appeal | DENY | DENY | DENY — **ADMIN only** |
| RELEASE ESCROW | — | — | — |
| REFUND | — | — | — |

Escrow release and refunds have **no direct endpoint by design**. They are
consequences of other transitions — QR settlement, cancellation, dispute
resolution — and are reachable only through those. This is the single most
important row in this document: money movement is not an operation any role can
request, so there is no authorization rule to get wrong.

## QR credential

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| GENERATE / VIEW own | **COND** — is the holder | DENY | DENY |
| SCAN / VERIFY | DENY | **COND** — scan authorised by relationship | **COND** — scan authorised by relationship |
| REVOKE / REGENERATE | DENY | DENY | DENY — **ADMIN only** |

The scanner's identity comes from the session. The `scannerUserId` the request
body once carried is ignored entirely — it was the largest hole in the QR
design, since anyone could claim to be the gym manager and settle a credential
they had photographed. See [SECURITY-QR.md](SECURITY-QR.md).

## Hiring

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ open positions | DENY | ALLOW | **COND** — own postings |
| CREATE / CLOSE position | DENY | DENY | **COND** — owns the gym |
| APPLY | DENY | **COND** — own profile | DENY |
| READ applications | DENY | **COND** — own applications | **COND** — for own postings |
| REVIEW application | DENY | DENY | **COND** — for own postings |
| INVITE a coach | DENY | DENY | **COND** — owns the gym |
| RESPOND to invitation | DENY | **COND** — is the invited coach | DENY |
| INQUIRE to a client | DENY | **COND** — own profile | DENY |
| RESPOND to inquiry | **COND** — is the addressed client | DENY | DENY |

A coach cannot review applications, including their own — that is the gym's
operation. A gym cannot apply to its own posting.

An inquiry runs **coach → client**, the mirror of a gym's invitation to a coach:
the coach sends it to a prospective client, and the client accepts or declines.
Both rows above used to name the other party, which made the endpoint reachable
by nobody — the client the role rule admitted was then refused by ownership
(§6t).

## Nutrition, workouts and health

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| REQUEST a plan / list | **COND** — own profile | DENY | DENY |
| WRITE a plan / list | DENY | **COND** — serves this client | DENY |
| DECLINE a request | DENY | **COND** — request is addressed to them | DENY |
| READ plans | **COND** — own | **COND** — serves this client | DENY |
| MARK complete / purchased | **COND** — own | DENY | DENY |
| TEMPLATES (own library) | DENY | **COND** — own library | DENY |
| HEALTH METRICS / NOTES | **COND** — own | **COND** — serves this client (read) | DENY |

Nutrition authoring is coach-only, and it is reached through
`/api/coaches/**` — never through `/api/clients/**`. That separation is what
lets client writes be flatly CLIENT-only.

## Profiles and directory

| Operation | CLIENT | COACH | GYM |
|---|---|---|---|
| READ own account / profile | ALLOW | ALLOW | ALLOW |
| UPDATE own profile | ALLOW | ALLOW | ALLOW |
| BROWSE coaches | ALLOW | ALLOW | ALLOW |
| BROWSE gyms | ALLOW | ALLOW | ALLOW |
| **BROWSE clients** | **DENY** | ALLOW | ALLOW |
| READ another's private sub-resource | DENY | **COND** — relationship | **COND** — relationship |
| NOTIFICATIONS (own) | ALLOW | ALLOW | ALLOW |
| FITNESS CONNECTIONS | **COND** — own account | DENY | DENY |
| LOYALTY perks / redemption | **COND** — own points | DENY | DENY |

The bolded row was a live leak: `GET /api/clients/search` browses every client
by name and gender, has no id in the path for `OwnershipGuard` to pin, and was
therefore readable by any signed-in account — including other clients. Only a
role rule closes it. `RoleGuardTest` pins it.

---

## Where this model is weak

Stated plainly, because a matrix that only lists its strengths is not much use.

1. **ADMIN is unconditional.** Every ADMIN cell is ALLOW, with no second factor,
   no scoping and no four-eyes rule on money. Resolving a dispute moves funds
   out of a coach's balance on one administrator's say-so. That is a deliberate
   trade for a small operator, and it is also the largest single blast radius
   in the system: one compromised admin account is total compromise.

2. **Relationship is coarse for coaches and gyms.** "Serves this client" is any
   live booking or package. A coach who trained someone once retains read access
   to that client's plans and metrics for as long as the record exists. There is
   no time-boxing and no revocation on relationship end.

3. **Role is derived from the account, not the context.** An account is a coach
   everywhere or nowhere. A gym manager who is also a client of another gym
   needs a second account, and the model has no concept of acting *as* one role
   while holding another.

4. **The matrix is prose; the policy is code.** Nothing mechanically proves this
   document matches `RolePolicy`. `RolePolicyCoverageTest` proves every endpoint
   *has* a rule, and `RoleGuardTest` pins the specific escalations above, but a
   rule that is wrong in a way nobody wrote a test for stays wrong. The
   per-endpoint table in
   [SECURITY_ENDPOINT_AUDIT.md](SECURITY_ENDPOINT_AUDIT.md) is generated from
   the code and is the better place to check a specific claim.

5. **Several COND conditions live in service code, not in either guard.** The
   guards answer role and ownership; "slot has capacity", "no unpaid penalty",
   "offer not expired", "package ended" are business rules enforced further in.
   They are correct today, but they are not centralised, and nothing structurally
   prevents a new endpoint from skipping one.
