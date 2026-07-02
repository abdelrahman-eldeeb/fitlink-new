# FitLink Frontend

React + TypeScript + Vite + Tailwind, talking to the real `fitlink` Spring
Boot backend. Four separate role-based route trees (client / coach / gym
manager / admin), one codebase, shared auth.

## Setup

```bash
npm install
cp .env.example .env   # adjust VITE_API_BASE_URL if your backend isn't on :8080
npm run dev
```

Your Spring Boot app must already be running (`FitlinkApplication`) and
connected to `deeebb` before any page will load real data.

## Project shape

```
src/
├── api/        one file per backend domain - every function maps 1:1 to a controller endpoint
├── types/      TypeScript interfaces mirroring every backend DTO exactly
├── context/    AuthContext - session state + role-specific profile id resolution
├── components/ shared UI (Button, Card, Badge, BottomNav, form fields...)
├── layouts/    one per role - wraps pages with that role's bottom nav
├── pages/      one folder per role (+ auth/)
└── router/     all routes, grouped by role, each behind ProtectedRoute
```

## Login

`Welcome.tsx` has an explicit "Already have an account? Log in" link to
`/login`, which offers both:

1. **Continue with Google** - simulated OAuth (see below for why).
2. **Email + password** - a real password, BCrypt-hashed on the backend,
   never stored in plaintext, never returned in any API response.

Registration (`Register*.tsx`) lets the user pick either method too, via a
toggle at the bottom of each form. Whichever they pick is the only way
they'll be able to log back in - an account registered Google-only has no
password to fall back on, and vice versa.

### The Google half is still simulated, the password half is real

There's no real Google OAuth client configured yet (needs an actual Google
Cloud project, outside this build's scope). `AuthContext` simulates the
*one piece the backend actually cares about*: a stable `googleId` per
device, stored in `localStorage`. On load, it calls `POST /api/auth/login`
- if that `googleId` matches an existing account, the user is signed in;
if not (404), they see the role-selection / registration screens.
Swapping in real Google Sign-In later only touches `getOrCreateGoogleId()`
in `AuthContext.tsx` - nothing else changes, since the backend only ever
sees a `googleId` string either way.

The password half has no such caveat - `POST /api/auth/login/password`
checks a real BCrypt hash against a real `password_hash` column. That part
is production-ready as-is.

Backend additions across two deliveries made this honest end to end:
`POST /api/auth/login`, `GET /api/coaches/by-user/{userId}`,
`GET /api/gyms/by-manager/{managerId}` (Google flow), plus
`User.passwordHash`, `POST /api/auth/login/password`, and
`SecurityConfig`'s `PasswordEncoder` bean (password flow).

## What was deliberately adapted from your mockup

The mockup shows several things that don't exist in the actual database
yet. Rather than fake them with hardcoded UI, they were either left out or
adapted to what the API genuinely returns:

| Mockup shows | Reality | What this build does |
|---|---|---|
| Star ratings, review count | No ratings/reviews table exists | Not shown anywhere |
| Tiered packages (1/4/8/12 sessions with % off) | Booking has a single `price` field, no package/discount system | Single-session booking; price is a manual input confirmed at booking time, not a fixed catalog |
| Saved card "•••• 4242" | No saved payment methods - just a `paymobTransactionId` string per payment | Payment screen shows a total + one "Pay" button; no card selection UI |
| "Add to Calendar" as a standing action | `googleCalendarEventId` exists as a field but nothing calls the real Calendar API | Calendar linking only happens via the backend's `attachCalendarEvent` endpoint, not surfaced as a button yet |
| 360 virtual gym tour | Never built past the planning stage | Not shown |

## Known gap this build does NOT fix

**Coach session pricing isn't stored anywhere** (`US-53a`, a later story
batch, was never implemented). `ConfirmBooking.tsx` has the client type in
a price manually - clearly labeled in the UI as "confirm the price agreed
with your coach," not a real catalog price. This is the most visible
seam between what the mockup implies and what the backend can currently
support.

## BMR, not BMI

The health/progress page logs weight + height (mandatory) plus optional
goal/activity level/medical info. BMR (Mifflin-St Jeor) is computed
**server-side** - it needs the client's date of birth and gender, which
must be set on the Profile page first, or `logMetric` will 409 with a
message telling you exactly which field is missing.
