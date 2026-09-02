# FitLink — Payment Integration Readiness

Written 2026-09-02, at the end of Phase 8. **No payment provider is
integrated.** This describes what a real one plugs into, what is already
decided, and the two decisions somebody has to make deliberately rather than
discover.

Read alongside [SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md) §money and
HANDOFF §6i, §6q, §6r.

---

## 1. The state, in one paragraph

Money moves correctly inside this application and does not move at all outside
it. Every purchase writes a `payments` row with the coach/gym split already
computed, credits the platform's escrow, and releases to the earner only on a
QR scan — and Phase 4 verified those invariants under concurrency, with the
integration suite (§6m) verifying the database primitives underneath them.
What does not exist is a gateway: nothing charges a card. `Payment.status` is
set to COMPLETED by the application because the application decided it was, and
`paymob_transaction_id` was, until Phase 8, never written by anything.

**So the internal ledger is trustworthy and the claim that money arrived is
not.** That is the gap a provider closes, and it is the only one.

---

## 2. What is ready

| Piece | Where | State |
|---|---|---|
| `PaymentProvider` interface | `provider/payment` | Four methods: create, verify, refund, parse-webhook |
| Mock implementation | `MockPaymentProvider` | Signs webhooks with a real HMAC; charges nothing |
| Webhook endpoint | `POST /api/payments/webhook` | Public, signature-verified, replay-protected |
| Webhook handling | `PaymentWebhookService` | All four of brief §21, each with a test that fails if removed |
| Event store | `provider_events` (phase_ao) | Unique on `(provider, event_id)` — the replay guard |
| Idempotency | `common/idempotency` (§6q) | `Idempotency-Key` on the five purchase endpoints, frontend sending |
| Escrow and split | `PaymentServiceImpl`, `EarningsCreditService` | Verified Phase 4, unchanged by Phase 8 |

The seam is enforced, not just documented: `ProviderSeamTest` fails if any
class outside `com.example.fitlink.provider` names a concrete provider, and
fails on a vendor SDK import the moment one is on the classpath.

---

## 3. What integrating Paymob actually involves

**One new class.** `PaymobPaymentProvider implements PaymentProvider`, in
`provider/payment`, registered as a bean. `ProviderDefaults` stands the mock
down automatically — it is `@ConditionalOnMissingBean` inside an
`@AutoConfiguration`, so no existing file changes.

Within it:

1. **`createPayment`** — Paymob's order/payment-key dance, returning its
   reference and the hosted checkout URL.
2. **`verifyPayment`** — the server-to-server status call. Needed for the
   payment whose webhook never arrives, which will happen.
3. **`refundPayment`** — Paymob's refund call. Note it takes an amount: the
   domain has already decided how much, from rules a gateway knows nothing
   about.
4. **`parseWebhook`** — HMAC over the **raw bytes**, Paymob's `hmac` field and
   its documented concatenation order, then read the payload. The interface
   takes `byte[]` for this reason and must keep doing so.

**Configuration** goes in `application-local.properties` and, in production, in
environment variables: API key, integration id, iframe id, HMAC secret. Add the
HMAC secret to `ConfigPresenceCheck.REQUIRED` so a deployment without it fails
at boot rather than at the first callback.

**What must not change:** `Payment`, the split, `settleOrHold`,
`claimForRelease`, the refund row locks, `EarningsCreditService`,
`PlatformAccount`. If a Paymob integration needs to touch those, something has
gone wrong in the adapter.

---

## 4. Two decisions to make deliberately

### 4a. Does a purchase become gateway-first?

Today a purchase writes its `Payment` immediately and the webhook confirms it
afterwards. The alternative — no `Payment` until the gateway says the money
arrived — is more truthful and a much larger change: every purchase path would
need a pending state, an expiry sweep for abandoned checkouts, and a seat/slot
reservation that survives the round trip to the gateway and releases if it
fails.

`PaymentWebhookService` deliberately **does not** create payments, so the
current shape is not being quietly entrenched. Whoever wires Paymob picks one:

- **Keep confirm-after.** Cheapest. The exposure is a `Payment` row for a
  charge that never completed; the webhook's `REJECTED_NO_MATCH` /
  `IGNORED_NOT_PAID` outcomes make those visible, and a reconciliation sweep
  using `verifyPayment` can close them.
- **Go gateway-first.** Correct, and a project of its own. It also interacts
  with §6m's slot lock: a seat held across an external call is held for
  seconds, not milliseconds.

### 4b. What happens to a seat when the charge fails?

Today the escrow credit is in the same transaction as the booking, so a failure
rolls both back and no seat is taken (`CardMoneyBeforeSeatIT` asserts it). **A
real gateway breaks that**: taking money is an external call a rollback cannot
undo. A charge that succeeds at Paymob while the local transaction fails leaves
money taken and nothing booked.

That needs a compensating action — a refund, or a reconciliation job that
finishes what the transaction started. It is not optional and it is not
something the current tests cover, because the property they assert stops being
free the moment the call leaves the process.

---

## 5. Before going live

- [ ] `fitlink.security.role-guard=report` on staging first (§0.1), then
      `enforce`. Two wrong policy entries were found this way (§6p).
- [ ] Webhook URL registered with Paymob, over HTTPS, and
      `fitlink.security.require-https=true`.
- [ ] HMAC secret in the environment, and in `ConfigPresenceCheck`.
- [ ] Decide 4a and 4b, and write down which.
- [ ] A reconciliation job using `verifyPayment` for payments with no webhook.
- [ ] A sweep for `idempotency_keys` (§6q) and a retention policy for
      `provider_events`.
- [ ] Alerts on `provider_events.outcome <> 'PROCESSED'` — a rejected callback
      is the first sign of a misconfiguration or an attack, and nothing watches
      that table today.

---

## 6. What this document does not claim

Phase 8 built a seam and proved the webhook pipeline around a mock. **It did
not integrate a payment provider, and no money has ever moved through this
system.** The first real charge will find things this could not: Paymob's
actual payload shape, its retry behaviour, its refund semantics, and whatever
its sandbox does differently from its production. Treat the first integration
as discovery, not as configuration.
