# FitLink — Marketing Gap Analysis (Agent 1)

Date: 2026-09-18 · Author: Agent 1 (Marketing Gap Analysis Researcher) · Status: INPUT for Lead Agent / Product Owner — none of this is a requirement until they accept it.

Method: web research on comparables and on the Egyptian market/legal context (sources at the end and inline), plus read-only greps of `fitlink--frontend/src` and `fitlink/src/main/java` to confirm what exists. No code was changed. Nothing here recommends copying a competitor for its own sake; each item states the user problem it solves in Alexandria.

Classification legend: **MUST-HAVE BEFORE LAUNCH** (launch would realistically fail or be non-compliant without it) · **STRONGLY RECOMMENDED** · **POST-LAUNCH** · **FUTURE OPPORTUNITY** · **NICE-TO-HAVE**. Items tagged **[COMPLIANCE]** are legal/store-policy, kept separate from marketing items. "Store launch" = App Store / Google Play submission (not yet started — no Capacitor); "web launch" = the current mobile web app.

---

## 1. What the code actually has today (verified by grep, 2026-09-18)

| Area | Finding | Evidence |
|---|---|---|
| Card payments | **Only a mock provider exists.** `MockPaymentProvider` is the sole `PaymentProvider`; `PaymentMethod` enum is `VISA, CASH` (+ in-app credit elsewhere). No Paymob, wallet, Meeza, Fawry or InstaPay integration. | `fitlink/src/main/java/com/example/fitlink/provider/payment/`, `common/model/PaymentMethod.java:9-11` |
| Email / SMS | Both are `Unconfigured*Provider`. Forgot-password depends on `EmailProvider` → **password reset cannot deliver a link in production** until one is wired. | `provider/email/UnconfiguredEmailProvider.java`, `provider/sms/UnconfiguredSmsProvider.java`, `user/reset/PasswordReset.java:121-125` |
| Notifications | In-app bell only (`NotificationsContext`, `NotificationBell`). No service worker, no Web Push, no web manifest, no SMS/WhatsApp. | `src/context/NotificationsContext.tsx`; `index.html` has only an apple-touch-icon |
| Privacy policy / Terms | **None.** No page, link, or signup consent. | grep for "privacy policy / terms" in `src` → 0 hits |
| Account deletion | **None** in any role. | grep "delete account" → 0 hits |
| Social login | Google Sign-In exists; **no Sign in with Apple**. | `components/GoogleSignInButton.tsx`, `pages/auth/Login.tsx:14-69` |
| Map / nearby | **No map and no geolocation-based discovery** (no map library in `package.json`; Explore has tabs + rating/specialty/package filters, no distance). Baseline requires "map showing gyms and independent coaches". | `package.json`, `pages/client/Explore.tsx` |
| Public profiles / share links | All client routes sit under `/client` (signed-in). Referral page offers copy only (no `navigator.share`). A coach cannot send a public link to their FitLink profile. | `src/router/index.tsx:34-88`, `pages/client/Referrals.tsx` |
| Online sessions | Online session types can be sold, but **no meeting link / join mechanism** exists anywhere (no meeting/join/video field). | grep `meeting|join|video` → 0 relevant hits |
| Coach gender filter | Client discovery has no gender / women-only filter (gender exists only in coach/gym client browsing). | `api/clients.ts:8-11`; `Explore.tsx` |
| Receipts | Client has no receipt/invoice; only gym Revenue mentions receipts. | grep receipt/invoice in `pages` |
| Age gate | Registration refuses under-16s — already above PDPL's under-15 guardian-consent threshold. | `user/service/RegistrationValidator.java:66` |
| Health data | Strava (with consent copy), device-local steps, health notes, weight/height/BMR, before/after photos with consent. Native HealthKit/Health Connect plugin prepared, never run; README already lists store prerequisites incl. "a published privacy policy URL … There is none yet." | `native/health/README.md:109-133` |

Incidental (not marketing, passed to Lead for the functional agents): English copy says a **package session** cancel "within 2 hours" lets the coach decide (`locales/en/translation.json:1440`) while the baseline says **4 h**; gym class deactivation copy says "within 2 hours … EGP 100" (`:2095`) while the baseline says the class cancel cutoff is **6 h**. Either copy or code or baseline is wrong — flag for PO.

---

## 2. Market context — Egypt / Alexandria

- **Payments are plural, and cash still matters.** Financial inclusion reached 77.6% of adults in 2025, but that counts bank, postal, *mobile-wallet* and prepaid accounts ([Arab Finance / CBE](https://www.arabfinance.com/en/news/newdetails/cbe-says-egypt-financial-inclusion-rate-rises-end-2025)). 46M+ active telco wallets ran 718M transactions in Q2 2025; Vodafone Cash handles ~62.7% of wallet transactions; InstaPay has 16M+ users; cash-on-delivery is still ~⅓ of e-commerce value ([Mordor Intelligence](https://www.mordorintelligence.com/industry-reports/egypt-mobile-payment-market)). A checkout guide for Egypt calls COD "still the default for large segments" and warns single-method checkouts lose money ([Mrfqy](https://www.mrfqy.com/blog/fawry-cod-instapay-egypt)). Paymob (FitLink's chosen PSP) accepts cards, wallets, kiosk/Fawry-style payments, Apple Pay, ValU/Souhoola/Aman/Forsa instalments; InstaPay listed "coming soon" ([Paymob docs](https://developers.paymob.com/egypt/frequently-asked-questions-faqs-copy-2), [Paymob online payments](https://paymob.com/en/online-payment)). Paymob also sells a marketplace split-payout product ([Paymob Marketplace](https://paymob.com/en/marketplace)).
- **WhatsApp is the default channel.** ~56M Egyptian users, ~72% of internet users ([Rasayel](https://learn.rasayel.io/en/blog/whatsapp-user-statistics/), [Statista](https://www.statista.com/statistics/291540/mobile-internet-user-whatsapp/)). Egyptian online coaches sell "WhatsApp follow-up" as part of the package ([search summary of Egyptian coaching offers](https://dietitianyassin.com/)).
- **Women-only training is standard, including in Alexandria** (dedicated women's gyms in Smouha, Roushdy, Stanley; ladies-only hours) ([Cairo 360](https://www.cairo360.com/article/health-fitness/5-fitness-centres-with-ladies-only-options/), [FitZone Ladies Alexandria](https://www.top-rated.online/cities/Alexandria/place/p/8689970/FitZone+GYM+for+Ladies+%D9%81%D9%90%D9%8A%D8%AA+%D8%B2%D9%88%D9%86+%D8%AC%D9%8A%D9%85+%D9%84%D9%84%D8%B3%D9%8A%D8%AF%D8%A7%D8%AA), [ptpeople Alexandria](https://ptpeople.com/africa-gyms/egypt-gyms/alexandria-gyms/)). Alexandria memberships ≈ EGP 300–2,500/month (same ptpeople source; treat as indicative).
- **Local competitors.** *GymTag* — credit-based multi-venue class booking, EN/AR, "launching in Cairo and Alexandria", waitlist stage ([gymtag.app](https://www.gymtag.app/)): the closest direct threat, ClassPass-style. *Gymmawy* — gym SaaS + member app with workout/diet plans ([gymmawy.com](https://gymmawy.com/en), [Play](https://play.google.com/store/apps/details?id=com.gymmawy&hl=en)). *Gold's Gym Egypt* — single-chain booking app ([Play](https://play.google.com/store/apps/details?id=com.redgits.goldsZagazig&hl=en_US)). *Train Track* — Egyptian coach-client programming app ([Cairo Gyms](https://cairogyms.com/train-track-revolutionizing-fitness-coaching-with-egypts-first-100-homegrown-training-app/)). *TrainAway* — gym day passes ([trainaway.fit](https://www.trainaway.fit/gyms-in-egypt)). MyFitnessPal leads Egypt's health & fitness revenue chart ([Sensor Tower Q4 2025](https://sensortower.com/blog/2025-q4-android-top-5-health-and-fitness-revenue-eg-600af518241bc16eb8dce802)).
- **International reference points.** ClassPass: credits, 12 h free-cancel, late-cancel/no-show fees, waitlists ([ClassPass help](https://help.classpass.com/hc/en-us/articles/207942743-What-is-the-reservation-cancellation-policy)). Urban Sports Club: app is the membership card, QR check-in, one check-in per partner per day, corporate plans ([USC help](https://urbansports.zendesk.com/hc/en-us/articles/360013774819-How-to-check-in-at-a-partner-venue), [USC](https://urbansportsclub.com/en/)). Mindbody: consumer marketplace + Reserve with Google ([Mindbody press](https://www.mindbodyonline.com/company/press/mindbody-partners-with-google-to-pilot-new-fitness-booking-integration)). Trainerize / TrueCoach: in-app messaging, habits, wearables, video, payments ([Trainerize features](https://www.trainerize.com/features/), [TrueCoach features](https://truecoach.co/features/)).

---

## 3. Competitive positioning — where FitLink stands

| Capability | FitLink | ClassPass / USC / GymTag | Mindbody / Glofox / Gymmawy | Trainerize / TrueCoach / Train Track |
|---|---|---|---|---|
| Multi-sided (client + coach + gym + admin) in one app | **Yes** | Client + venue | Venue-centric | Coach-centric |
| Independent **and** gym-affiliated coaches, gym hires coaches | **Yes** (jobs, invitations, revenue share) | No | Staff only | No |
| Escrow released only after in-app QR-verified visit | **Yes** (distinctive) | Check-in, no escrow | No | No |
| Cash with in-app confirmation + auto-confirm | **Yes** (fits Egypt) | No | POS | No |
| Coaching tools (workout/diet/grocery plans, notes) | **Yes** | No | Partial (Gymmawy) | **Yes** |
| Reviews only from completed, paid visits | **Yes** | Partly | Partly | n/a |
| Arabic-first + RTL, EGP | **Yes** | GymTag yes | Gymmawy yes | Train Track likely |
| Map / nearby discovery | **No** | Yes | Yes | n/a |
| Local wallets / Fawry / instalments | **No** (mock card + cash) | varies | varies | Stripe |
| Push / WhatsApp reminders | **No** | Yes | Yes | Yes |
| Coach-client messaging | **No (owner decision)** | n/a | Partial | **Yes** |
| Multi-venue credit pass | No | **Yes** | No | No |

**Differentiation worth leading with:** (1) one place to find a gym *or* a coach and train with both; (2) "pay safely — your money is only released after you show up" (QR-verified escrow + refunds as credit); (3) honest reviews — only real, paid, completed visits can rate; (4) Arabic-first, cash-friendly, Alexandria-local. Nobody surveyed combines all four.

**Positioning weaknesses:** discovery is list-only (no map/nearby) in a marketplace whose core promise is "find near you"; nothing reaches users outside the app (reminders, waitlist offers, cancellations); card checkout is not yet real; profiles cannot be shared or found from outside the app (no SEO, no WhatsApp/Instagram link), which removes the coaches' main acquisition channel; and "online sessions" can be sold without any way to hold them.

---

## 4. Recommendations

Format per item: User Problem · Rationale · Expected Benefit · Complexity · Dependencies · Launch Criticality · Class.

### 4A. COMPLIANCE (legal / store policy)

#### MKT-001 [COMPLIANCE] Privacy Policy and Terms of Service (Arabic + English), public URL, linked in-app and accepted at sign-up
- **User Problem:** Users hand over health, payment and location data with no statement of what FitLink does with it, and book paid services with no written terms (cancellation, penalty, refund-as-credit, escrow, suspension after 5 reports).
- **Rationale:** Required by Apple 5.1.1(i) (link in App Store Connect *and* in-app) ([Apple](https://developer.apple.com/app-store/review/guidelines/)); Google Play requires an in-app and store-listing policy on a public, non-PDF URL, and the same URL is shown by Health Connect ([Play Console](https://support.google.com/googleplay/android-developer/answer/14738291?hl=en), [Android Health Connect publish](https://developer.android.com/health-and-fitness/health-connect/publish)); Consumer Protection Law 181/2018 arts. 5–6 require Arabic in consumer contracts/e-documents and art. 36 requires pre-contract disclosure of the business, service and terms ([Andersen](https://eg.andersen.com/legal-alert-101/)); PDPL 151/2020 requires notice for lawful processing ([RecordingLaw summary](https://www.recordinglaw.com/world-laws/world-data-privacy-laws/egypt-data-privacy-laws/)). `native/health/README.md:109-133` already says the store build is blocked on this URL.
- **Expected Benefit:** Unblocks both stores and Health Connect; gives FitLink an enforceable basis for penalties, 50% late-cancel fees, suspensions and refund-as-credit — without terms these are contestable.
- **Complexity:** LOW (engineering: two static pages + checkbox + versioned acceptance record) / MEDIUM overall (legal drafting by Egyptian counsel).
- **Dependencies:** Legal counsel; MKT-002/003 content; decision on hosting location (cross-border).
- **Launch Criticality:** BLOCKER for store; PRE-LAUNCH for web (penalty/fee terms need a contract basis).
- **Class:** **MUST-HAVE BEFORE LAUNCH**

#### MKT-002 [COMPLIANCE] Explicit, separable consent for health data, and a way to withdraw it
- **User Problem:** Health notes (injuries, how they feel), weight/height/BMR, steps, Strava runs, transformation photos are shared with coaches; users cannot see or control that as a distinct choice.
- **Rationale:** PDPL classifies physical/mental health data as **sensitive**; processing needs a PDPC licence **and written, explicit consent** (electronic acceptable), and data subjects have rights to withdraw consent, access, correct/erase and object, answered within 6 working days ([RecordingLaw](https://www.recordinglaw.com/world-laws/world-data-privacy-laws/egypt-data-privacy-laws/)). Apple 5.1.2/5.1.3 forbid repurposing and any marketing use of health data ([Apple](https://developer.apple.com/app-store/review/guidelines/)). Strava already has consent copy (`MyRuns.tsx:79`); health notes, weight and coach visibility do not.
- **Expected Benefit:** Legal basis for the core coaching feature; trust signal for a privacy-sensitive audience (women, injury disclosures).
- **Complexity:** MEDIUM (consent records with timestamp/version, per-category toggle "let my coaches see my health notes/weight/steps", withdrawal that actually hides data from coaches).
- **Dependencies:** MKT-001; OwnershipGuard rules for coach reads of health data.
- **Launch Criticality:** PRE-LAUNCH (PDPL enforcement begins 1 Nov 2026 — ~6 weeks from today).
- **Class:** **MUST-HAVE BEFORE LAUNCH**

#### MKT-003 [COMPLIANCE] PDPL organisational obligations: PDPC licence, DPO, breach-notification and data-request procedures, cross-border decision
- **User Problem:** Invisible to users until something goes wrong (breach, request for their data).
- **Rationale:** Executive Regulations (PM Decree 816 of 2025, issued 1 Nov 2025) set a compliance deadline of **1 Nov 2026**; after it, processing without the required licence is a criminal offence. Controllers need PDPC licences (fee tiers; exempt ≤100,000 records per the summary), a registered DPO, breach report to PDPC within **72 h** and to affected users within 3 working days; sensitive-data and cross-border transfers need their own licence/consent; penalties up to EGP 5M and imprisonment for sensitive data ([RecordingLaw](https://www.recordinglaw.com/world-laws/world-data-privacy-laws/egypt-data-privacy-laws/), [Baker McKenzie](https://www.bakermckenzie.com/en/insight/publications/2026/01/egypt-important-data-protection-update), [Kennedys](https://www.kennedyslaw.com/en/thought-leadership/article/2026/egypt-s-personal-data-protection-law-the-compliance-countdown-has-begun/)). Hosting on a foreign cloud (and R2 for the planned 360 tours) is a cross-border transfer. *Figures are from secondary legal summaries; counsel must confirm against the Decree text.*
- **Expected Benefit:** Avoids criminal exposure from day one of operation.
- **Complexity:** MEDIUM (mostly legal/process; engineering: an admin "export my data" / "erase" path, breach runbook, audit log).
- **Dependencies:** Legal counsel; hosting choice; MKT-004.
- **Launch Criticality:** BLOCKER if launch is on/after 1 Nov 2026 with real users; PRE-LAUNCH otherwise.
- **Class:** **MUST-HAVE BEFORE LAUNCH** (organisational, not code)

#### MKT-004 [COMPLIANCE] In-app account deletion + public web deletion-request URL
- **User Problem:** A user who leaves cannot remove their account or health data.
- **Rationale:** Apple 5.1.1(v): apps with account creation must offer deletion in-app ([Apple](https://developer.apple.com/app-store/review/guidelines/)); Google Play requires in-app deletion *and* a web link in the Data safety form, deleting associated data, enforced since Apr 2024 ([Play Console](https://support.google.com/googleplay/android-developer/answer/13327111?hl=en)); PDPL erasure right. Nothing exists today. Must handle: open bookings, held escrow, positive credit balance (it is real money per the credit model), unpaid penalties, and financial records that must be retained (anonymise, not hard-delete, ledger rows).
- **Expected Benefit:** Store approval; PDPL compliance.
- **Complexity:** MEDIUM (money-state preconditions make this non-trivial for coaches/gyms).
- **Dependencies:** Credit/escrow rules; admin refund of residual credit; MKT-001 retention clause.
- **Launch Criticality:** BLOCKER for store; PRE-LAUNCH for web (PDPL).
- **Class:** **MUST-HAVE BEFORE LAUNCH** (store) 

#### MKT-005 [COMPLIANCE] Sign in with Apple (or an Apple-4.8-compliant equivalent) on iOS
- **User Problem:** None for users; a review blocker.
- **Rationale:** FitLink offers Google Sign-In; Apple 4.8 then requires an equivalent option that limits data to name/email, allows email hiding and no ad tracking without consent ([Apple](https://developer.apple.com/app-store/review/guidelines/)). Alternative: hide Google Sign-In in the iOS build.
- **Complexity:** MEDIUM. **Dependencies:** Capacitor build; backend OAuth account linking (`oauth_accounts` exists).
- **Launch Criticality:** BLOCKER for App Store only.
- **Class:** **MUST-HAVE BEFORE LAUNCH** (App Store submission)

#### MKT-006 [COMPLIANCE] HealthKit / Health Connect store declarations and data-use rules
- **User Problem:** None directly; the steps feature cannot ship without them.
- **Rationale:** Google Play: Health apps declaration form, per-data-type justification (READ_STEPS only — minimum access), Data safety section, privacy policy identical to the one Health Connect shows ([Android](https://developer.android.com/health-and-fitness/health-connect/publish), [Play health permissions](https://support.google.com/googleplay/android-developer/answer/12991134?hl=en)). Apple: App Privacy details, HealthKit data never used for marketing/ads/data mining, never stored in iCloud (5.1.3) ([Apple](https://developer.apple.com/app-store/review/guidelines/), [App Privacy Details](https://developer.apple.com/app-store/app-privacy-details/)). Steps staying device-local is a strength — say so in both forms. If the owner later sends steps to coaches (README:160), both forms and the consent in MKT-002 must change.
- **Complexity:** LOW (forms) once MKT-001 exists. **Dependencies:** MKT-001, Capacitor build.
- **Launch Criticality:** BLOCKER for store *if* Health & Steps ships in v1; otherwise ship without the plugin.
- **Class:** **MUST-HAVE BEFORE LAUNCH** (store, if health steps in v1)

#### MKT-007 [COMPLIANCE] Apple in-app-purchase classification review before submission
- **User Problem:** Risk of rejection or forced 15–30% commission.
- **Rationale:** In-person gym/coach services are "services consumed outside the app" → must *not* use IAP (3.1.3(e)); real-time **one-to-one** online coaching may use non-IAP (3.1.3(d)); but **one-to-few / one-to-many real-time services must use IAP**, and unlocking digital content/features requires IAP (3.1.1) ([Apple](https://developer.apple.com/app-store/review/guidelines/)). Watch-points: any online *group* class, any package that is only a diet plan / programme (digital content), and in-app credit top-ups spent on anything digital. Also 4.2 minimum functionality — a thin web wrapper is rejected; FitLink's native QR scanner and HealthKit help.
- **Complexity:** LOW (analysis) → potentially HIGH if a product must move to IAP. **Dependencies:** Product catalogue decision.
- **Launch Criticality:** PRE-LAUNCH for App Store.
- **Class:** **STRONGLY RECOMMENDED**

#### MKT-008 [COMPLIANCE] Arabic pre-payment disclosure and a client receipt for every payment
- **User Problem:** Clients pay (card/credit/cash) and get no receipt; the cancellation/penalty rule is shown in places (e.g. `penaltyWarning`) but not as a complete pre-contract summary (who the provider is, what is included, cancel/refund-as-credit policy).
- **Rationale:** Consumer Protection Law 181/2018: Arabic for invoices/receipts/contracts incl. e-documents; pre-contract information for remote contracts; right to amend/withdraw in distance contracts (scope for services to be confirmed by counsel) ([Andersen](https://eg.andersen.com/legal-alert-101/), [Consortio translation](https://consortiolawfirm.com/egyptian-consumer-protection-law-181-2018-english-translation/)). ETA's B2C e-receipt mandate is rolling out in waves to named taxpayers ([Sovos](https://sovos.com/regulatory-updates/global-vat/egypt-tax-authority-extends-e-receipt-obligations-for-b2c-transactions/), [KPMG](https://kpmg.com/us/en/taxnewsflash/news/2025/01/tnf-egypt-taxpayers-required-comply-mandate-electronic-receipts-b2c-transactions.html)) — whether it reaches FitLink (and who is the seller of record: FitLink or the gym/coach) is a tax-counsel question.
- **Complexity:** LOW–MEDIUM (receipt screen/PDF — a PDF exporter already exists for earnings).
- **Dependencies:** MKT-001; seller-of-record decision; tax registration.
- **Launch Criticality:** PRE-LAUNCH.
- **Class:** **STRONGLY RECOMMENDED** (upgrade to MUST if counsel says receipts are mandatory for FitLink)

### 4B. Market / product — MUST-HAVE BEFORE LAUNCH

#### MKT-009 A real card gateway (Paymob) live — today it is a mock
- **User Problem:** "Card" and credit top-up cannot take real money; every card path is simulated.
- **Rationale:** `MockPaymentProvider` is the only provider. Card-paid escrow is FitLink's core trust promise. Owner already chose Paymob. Paymob's card acceptance covers Visa/Mastercard/**Meeza** ([Paymob docs](https://developers.paymob.com/egypt/frequently-asked-questions-faqs-copy-2) — confirm Meeza in merchant contract).
- **Expected Benefit:** Revenue; the escrow value proposition becomes real.
- **Complexity:** MEDIUM (webhook/HMAC scaffolding and idempotency already exist). **Dependencies:** Paymob merchant account, KYC, settlement bank; decide whether FitLink holds funds itself (current design: admin credit) vs Paymob Marketplace split — CBE expects client-fund segregation by the PSP ([PayAtlas CBE](https://payatlas.com/regulator/cbe-4620)); confirm with Paymob/counsel that holding client money in FitLink's own balance before paying coaches is permitted.
- **Launch Criticality:** BLOCKER (unless launch is cash-only by decision).
- **Class:** **MUST-HAVE BEFORE LAUNCH**

#### MKT-010 At least one out-of-app notification channel (Web Push now / native push later, or WhatsApp/SMS)
- **User Problem:** A client whose class is cancelled by the gym, whose waitlist spot opens (30-minute offer), or whose session is in 4 hours learns nothing unless the app is open. A coach/gym misses cash-confirmation deadlines (1 h auto-confirm, 5-day package window).
- **Rationale:** The baseline promises "notified", "reminders 4 h before", and a 30-minute waitlist window — all time-critical; an in-app bell cannot deliver them. SMS/email providers are unconfigured; no service worker exists. Every comparable pushes (ClassPass/USC/Mindbody). WhatsApp reaches ~72% of Egyptian internet users ([Rasayel](https://learn.rasayel.io/en/blog/whatsapp-user-statistics/)). iOS Web Push only works for Home-Screen web apps (needs MKT-018 manifest).
- **Expected Benefit:** Fewer no-shows and wasted waitlist offers; fewer disputes ("I was never told").
- **Complexity:** MEDIUM (Web Push + VAPID; or WhatsApp Business API templates in Arabic, which cost per conversation). **Dependencies:** MKT-018; phone-number quality (field exists on `User`); consent for marketing vs transactional messages.
- **Launch Criticality:** PRE-LAUNCH — without it the waitlist and cancellation promises fail in practice.
- **Class:** **MUST-HAVE BEFORE LAUNCH**

#### MKT-011 Working password reset (wire an email — or SMS — provider)
- **User Problem:** A user who forgets their password is locked out permanently; only support can help, and there is no support channel (MKT-014).
- **Rationale:** `PasswordReset` defers to `EmailProvider`, which is unconfigured. This is *not* the email-verification feature the owner excluded; it is the delivery of an existing feature.
- **Complexity:** LOW (transactional email service; Arabic + English templates). **Dependencies:** Sender domain (SPF/DKIM).
- **Launch Criticality:** BLOCKER.
- **Class:** **MUST-HAVE BEFORE LAUNCH**

#### MKT-012 Online sessions: a way to actually hold them — or don't sell them at launch
- **User Problem:** A client can buy an "online" session or "online first assessment" but nothing tells either side how/where to meet; with in-app messaging excluded, there is no in-product path to exchange a link.
- **Rationale:** Online types exist in coach Availability/Packages; no meeting-link field anywhere. Minimum: coach adds a video link (Meet/Zoom/WhatsApp video) to the online slot/booking, visible to the booked client only after payment. Alternative: hide online types for v1.
- **Complexity:** LOW. **Dependencies:** PO decision (conflicts with nothing already decided; it is not messaging).
- **Launch Criticality:** PRE-LAUNCH — selling a service that cannot be delivered generates refunds and disputes.
- **Class:** **MUST-HAVE BEFORE LAUNCH** (either option)

#### MKT-013 Supply seeding in Alexandria before consumer launch (go-to-market, not code)
- **User Problem:** A client opens Explore and finds three gyms and five coaches → never returns.
- **Rationale:** Two-sided cold start; GymTag is targeting Alexandria simultaneously ([gymtag.app](https://www.gymtag.app/)). Alexandria has 400+ gyms concentrated along the Corniche and in Smouha ([search summary; ptpeople](https://ptpeople.com/africa-gyms/egypt-gyms/alexandria-gyms/)). Recommend launching district-by-district (e.g. Smouha, Sidi Gaber, Stanley/Roushdy) with enough approved gyms + coaches + open slots per district, including women-only venues. Admin approval capacity (coach/gym/certificate queues) must keep pace.
- **Complexity:** MEDIUM (sales/ops). **Dependencies:** Admin approval throughput; gym onboarding help.
- **Launch Criticality:** PRE-LAUNCH (commercial).
- **Class:** **MUST-HAVE BEFORE LAUNCH** (commercial readiness; not an engineering item)

### 4C. STRONGLY RECOMMENDED

#### MKT-014 Visible support contact (WhatsApp Business number / help page / FAQ in Arabic)
- **Problem:** The only route to FitLink staff is a problem report after a ≤3-star rating, or a penalty appeal. Payment failures, lockouts, "coach didn't show" before rating — nowhere to go.
- **Rationale:** WhatsApp is the expected support channel in Egypt ([Statista](https://www.statista.com/statistics/291540/mobile-internet-user-whatsapp/)). Not the excluded user-to-user messaging — a link out to FitLink's own support.
- **Benefit:** Trust for first purchases; fewer chargebacks. **Complexity:** LOW. **Deps:** Ops staffing. **Criticality:** PRE-LAUNCH.

#### MKT-015 Map / "near me" discovery — or an Alexandria district filter as a cheaper first step
- **Problem:** Clients choose gyms by distance and traffic; Explore has no location dimension. The baseline requires a map; it is not built → **discrepancy for PO**.
- **Rationale:** ClassPass/USC/Mindbody all lead with maps. Alexandria is a long, linear coastal city where district matters more than raw km — a district/area filter + "sort by nearest" (browser geolocation, straight-line) delivers most of the value; a full map (Leaflet + OSM tiles, or Google Maps) can follow. Independent coaches' entered locations need privacy rounding.
- **Benefit:** Discovery conversion. **Complexity:** LOW (district filter) / MEDIUM (map). **Deps:** gym/coach coordinates — the gym type has `latitude/longitude` fields but `RegisterGym.tsx:85` sends `null`, so coordinates must actually be captured (pin-drop or parsed from the Google Maps link) and backfilled. **Criticality:** PRE-LAUNCH (baseline).

#### MKT-016 Shareable public profile links for coaches and gyms (+ native share sheet)
- **Problem:** Egyptian coaches acquire clients on Instagram/WhatsApp; they cannot send a FitLink link, and a recipient without an account sees nothing. Referral page is copy-only.
- **Rationale:** Makes every coach a distribution channel for FitLink; enables SEO ("personal trainer Alexandria" / "مدرب شخصي اسكندرية") — the SPA is invisible to search today. `navigator.share` puts WhatsApp one tap away.
- **Benefit:** Organic acquisition at near-zero CAC. **Complexity:** MEDIUM (read-only public endpoint that respects deny-by-default; deep link to sign-up then back to the profile; OG preview tags). **Deps:** Auth allowlist change; privacy of coach location. **Criticality:** PRE-LAUNCH (growth).

#### MKT-017 Local wallets (Vodafone Cash & co.) via Paymob
- **Problem:** Many clients hold a wallet but no card, and "cash" means an awkward handover and a confirmation step.
- **Rationale:** 46M+ wallets, Vodafone Cash ~62.7% of wallet volume ([Mordor](https://www.mordorintelligence.com/industry-reports/egypt-mobile-payment-market)); Paymob supports wallets ([Paymob](https://paymob.com/en/online-payment)). Not MUST because cash + card cover everyone at launch.
- **Benefit:** More prepaid (escrowed) bookings, fewer cash disputes. **Complexity:** LOW–MEDIUM once MKT-009 exists (new `PaymentMethod`, refund path per method). **Deps:** MKT-009. **Criticality:** PRE-LAUNCH desirable.

#### MKT-018 Installable web app (manifest, icons, standalone display) until the store build
- **Problem:** Users must find FitLink in a browser tab each time; iOS web push (MKT-010) requires a Home-Screen app.
- **Complexity:** LOW. **Deps:** none. **Criticality:** PRE-LAUNCH for web launch.

#### MKT-019 Women-only venues and coach-gender preference in discovery
- **Problem:** Many women in Alexandria only train in women-only gyms/hours or with female coaches; they have to open each profile to find out.
- **Rationale:** Women-only gyms and hours are standard in Egypt incl. Alexandria ([Cairo 360](https://www.cairo360.com/article/health-fitness/5-fitness-centres-with-ladies-only-options/), [ptpeople](https://ptpeople.com/africa-gyms/egypt-gyms/alexandria-gyms/)). Gender already exists on profiles (used in coach/gym client browsing); discovery simply doesn't use it. Female inclusion in the financial system rose to 71.4% ([Arab Finance](https://www.arabfinance.com/en/news/newdetails/cbe-says-egypt-financial-inclusion-rate-rises-end-2025)) — a large, reachable segment. Also women-only class flag.
- **Benefit:** Real local differentiation that global players ignore. **Complexity:** LOW. **Deps:** gym "women-only / ladies hours" attribute. **Criticality:** PRE-LAUNCH desirable.

#### MKT-020 Trust messaging built on what FitLink already does
- **Problem:** Users do not know that their card money is held until the visit is scanned, that refunds come back as credit, or that reviews come only from real visits.
- **Rationale:** These are the strongest differentiators (Section 3) and are currently invisible in the client journey (Welcome, ConfirmBooking, profile ratings). Label "verified visit" on reviews; a one-line "Paid safely — released only after your visit" at checkout.
- **Complexity:** LOW (copy, en + ar). **Deps:** MKT-009 (don't claim escrow for a mock gateway). **Criticality:** PRE-LAUNCH desirable.

### 4D. POST-LAUNCH

#### MKT-021 Fawry reference payments and InstaPay
- **Problem:** Card-averse clients who prefer to pay at a kiosk/bank app before the visit. **Rationale:** Fawry is "the payment method" for a large slice; abandoned when references are lost ([Mrfqy](https://www.mrfqy.com/blog/fawry-cod-instapay-egypt)); InstaPay via Paymob "coming soon" ([Paymob docs](https://developers.paymob.com/egypt/frequently-asked-questions-faqs-copy-2)). Deferred references clash with slot holds (a slot held for an unpaid reference). **Complexity:** MEDIUM. **Deps:** MKT-009, hold-expiry rules. **Class:** POST-LAUNCH.

#### MKT-022 Instalments / BNPL (ValU, Souhoola, Aman) for memberships and big packages
- **Problem:** Annual memberships and 12-session packages are a large lump sum. **Rationale:** Supported by Paymob ([Paymob](https://paymob.com/en/online-payment)); common in Egyptian checkout. Refund-as-credit interaction with a BNPL loan needs legal review. **Complexity:** MEDIUM. **Class:** POST-LAUNCH.

#### MKT-023 Membership freeze / pause
- **Problem:** Travel, illness, Ramadan — members want to pause rather than lose paid days. **Rationale:** Standard in gym management software (Glofox/Mindbody/Gymmawy-class tools); **unverified** as an Alexandria norm in this research — validate with partner gyms. **Complexity:** MEDIUM (entitlement dates, QR validity, revenue recognition). **Class:** POST-LAUNCH.

#### MKT-024 Coach–client communication (market expectation) — **CONFLICTS WITH OWNER DECISION**
- **Problem:** Coaching apps (Trainerize, TrueCoach) centre on messaging ([Trainerize](https://www.trainerize.com/features/), [TrueCoach](https://truecoach.co/features/)), and Egyptian coaches sell "WhatsApp follow-up" as part of a package. Clients and coaches will move the relationship to WhatsApp — and with it, re-bookings (disintermediation risk for a commission marketplace).
- **Rationale:** Owner decided in-app messaging is **not** to be built (HANDOFF §0.0). Recorded here as a market expectation only. Lower-cost options for the PO to consider: structured check-ins on plans (comments on a workout/diet day), or opt-in reveal of a coach's WhatsApp after a paid booking. **Complexity:** HIGH (real messaging) / LOW (opt-in contact reveal). **Class:** POST-LAUNCH — **PO decision required; do not build without it.**

#### MKT-025 Arabic App Store Optimisation and Alexandria-local landing pages
- **Problem:** Discoverability in stores and search. **Rationale:** Store listings in Arabic + English, screenshots in RTL, Arabic keywords; landing pages per district/specialty fed by MKT-016. **Complexity:** LOW–MEDIUM. **Class:** POST-LAUNCH (at store launch).

#### MKT-026 Product analytics and funnel measurement (privacy-respecting)
- **Problem:** No way to know where users drop (Explore → slot → payment → scan). **Rationale:** Needed to steer everything above; must be declared in privacy policy / Data safety / App Privacy and must never ingest HealthKit data (Apple 5.1.3). **Complexity:** LOW–MEDIUM. **Deps:** MKT-001/002. **Class:** POST-LAUNCH (instrument early).

### 4E. FUTURE OPPORTUNITY

#### MKT-027 Multi-venue credit pass (ClassPass / GymTag model) on top of the existing credit ledger
- **Problem:** Clients who want variety without committing to one gym. **Rationale:** GymTag is betting on exactly this in Alexandria ([gymtag.app](https://www.gymtag.app/)); FitLink already has in-app credit, QR check-in with "one check-in per partner per day"-style limits, and gym classes — a pass is a pricing layer, not a new platform. Watch Apple 3.1.3(e): still physical services, so no IAP. **Complexity:** HIGH (pricing, venue payouts). **Class:** FUTURE OPPORTUNITY.

#### MKT-028 Corporate wellness (B2B) plans
- **Problem:** Employers in Alexandria (port, industrial zones, banks) buying fitness benefits. **Rationale:** Urban Sports Club's core channel ([USC](https://urbansportsclub.com/en/)); FitLink's multi-gym + coach + QR attendance reporting fits. **Complexity:** HIGH. **Class:** FUTURE OPPORTUNITY.

#### MKT-029 Reserve with Google / Google Business Profile booking links for partner gyms
- **Problem:** People search Google Maps for "gym near me". **Rationale:** Mindbody's Google booking integration ([Mindbody](https://www.mindbodyonline.com/company/press/mindbody-partners-with-google-to-pilot-new-fitness-booking-integration)); simplest form is gyms linking their Google profile to FitLink public pages (MKT-016). **Complexity:** LOW (links) / HIGH (Reserve with Google partner). **Class:** FUTURE OPPORTUNITY.

#### MKT-030 Gym SaaS wedge (door access, member management) for gyms without software
- **Problem:** Small Alexandria gyms run on paper/Excel. **Rationale:** Gymmawy sells this in Egypt ([gymmawy.com](https://gymmawy.com/en)); FitLink's gym side (memberships, classes, attendance, revenue, QR) is most of it already — a free "gym console" can be the supply-acquisition hook. **Complexity:** HIGH. **Class:** FUTURE OPPORTUNITY.

#### MKT-031 More wearables (Garmin, Fitbit, Huawei Health)
- **Rationale:** TrueCoach-style wearable breadth ([TrueCoach](https://truecoach.co/features/wearables/)); baseline has Strava + steps; integrations scaffold (`fitness_connections`) exists. Huawei phones are common in Egypt (not verified in this research). **Complexity:** MEDIUM each. **Class:** FUTURE OPPORTUNITY.

### 4F. NICE-TO-HAVE

#### MKT-032 Habits and streaks tied to loyalty points
- **Rationale:** Trainerize habit streaks/badges ([Trainerize](https://www.trainerize.com/features/)); FitLink already awards points for visits — streak bonuses would reuse the ledger. **Complexity:** LOW–MEDIUM. **Class:** NICE-TO-HAVE.

#### MKT-033 Ramadan mode (late-night timetable view, Suhoor/Iftar-aware reminders)
- **Rationale:** Egyptian gyms shift to late-night hours during Ramadan (common knowledge; not sourced here — validate with partner gyms). Mostly content + a timetable filter. **Complexity:** LOW. **Class:** NICE-TO-HAVE (seasonal marketing hook).

#### MKT-034 Egyptian-Arabic voice review of the `ar` locale
- **Rationale:** Formal MSA reads stiff in consumer apps; a copy pass by a native Egyptian writer on the client journey (Welcome, Explore, checkout, passes). **Complexity:** LOW. **Class:** NICE-TO-HAVE.

---

## 5. Items that conflict with owner decisions (recorded, not recommended for build)

| Market expectation | Owner decision (HANDOFF §0.0) | Note |
|---|---|---|
| In-app coach–client messaging (Trainerize, TrueCoach) | Not to be built | MKT-024 — options for PO only |
| Email verification at sign-up | Not to be built | Not re-raised. MKT-011 is password-reset *delivery*, a different thing |
| Guided onboarding | Not to be built | Not re-raised; role choice on Welcome stands |
| Coaches see client steps | Steps device-local (owner may revisit) | If revisited, MKT-002 and MKT-006 change |

## 6. Summary tables

**MUST-HAVE BEFORE LAUNCH:** MKT-001, 002, 003, 004 (store), 005 (App Store), 006 (store, if steps in v1) — all [COMPLIANCE]; MKT-009, 010, 011, 012, 013 — market/operational.
**STRONGLY RECOMMENDED:** MKT-007 [C], 008 [C], 014, 015, 016, 017, 018, 019, 020.
**POST-LAUNCH:** MKT-021–026. **FUTURE OPPORTUNITY:** MKT-027–031. **NICE-TO-HAVE:** MKT-032–034.

## 7. Positioning summary (5 lines)

1. FitLink is Alexandria's one app to find, book and pay **both** gyms and personal coaches — independent or gym-based — in Arabic, in EGP, with cash accepted.
2. Its unique promise is trust: money is held until an in-app QR scan proves the visit happened, refunds return as credit, and only real, paid visits can leave reviews.
3. Against GymTag/ClassPass (venue passes) it adds coaching; against Trainerize/Train Track (coaching tools) it adds discovery, gyms and escrow; against Gymmawy (gym SaaS) it adds a marketplace.
4. Its biggest gaps are not features but launch plumbing — no real card gateway, no out-of-app notifications, no working password reset, no privacy policy/terms/deletion — plus no map and no shareable profiles for discovery.
5. Lead with safety, local fit (Arabic, cash, wallets, women-only options) and "gym + coach together"; seed supply district by district before the consumer push.

## 8. Sources

Legal / policy: [Apple App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/) · [Apple App Privacy Details](https://developer.apple.com/app-store/app-privacy-details/) · [Google Play account deletion](https://support.google.com/googleplay/android-developer/answer/13327111?hl=en) · [Play Health apps declaration](https://support.google.com/googleplay/android-developer/answer/14738291?hl=en) · [Play health permissions FAQ](https://support.google.com/googleplay/android-developer/answer/12991134?hl=en) · [Android: publish Health Connect app](https://developer.android.com/health-and-fitness/health-connect/publish) · [Egypt PDPL summary (RecordingLaw)](https://www.recordinglaw.com/world-laws/world-data-privacy-laws/egypt-data-privacy-laws/) · [Baker McKenzie PDPL update](https://www.bakermckenzie.com/en/insight/publications/2026/01/egypt-important-data-protection-update) · [Kennedys PDPL countdown](https://www.kennedyslaw.com/en/thought-leadership/article/2026/egypt-s-personal-data-protection-law-the-compliance-countdown-has-begun/) · [Shalakany on Executive Regulations](https://shalakany.com/wp-content/uploads/2025/12/New-Executive-Regulations-for-Egypts-Personal-Data-Protection-Law-.pdf) · [Andersen: Consumer Protection Law 181/2018](https://eg.andersen.com/legal-alert-101/) · [Consortio translation of 181/2018](https://consortiolawfirm.com/egyptian-consumer-protection-law-181-2018-english-translation/) · [Sovos: ETA B2C e-receipt](https://sovos.com/regulatory-updates/global-vat/egypt-tax-authority-extends-e-receipt-obligations-for-b2c-transactions/) · [KPMG: e-receipt mandate](https://kpmg.com/us/en/taxnewsflash/news/2025/01/tnf-egypt-taxpayers-required-comply-mandate-electronic-receipts-b2c-transactions.html) · [PayAtlas: CBE](https://payatlas.com/regulator/cbe-4620)

Payments / market: [Mordor Intelligence: Egypt mobile payments](https://www.mordorintelligence.com/industry-reports/egypt-mobile-payment-market) · [Mrfqy: Fawry, COD, InstaPay](https://www.mrfqy.com/blog/fawry-cod-instapay-egypt) · [Paymob docs FAQ](https://developers.paymob.com/egypt/frequently-asked-questions-faqs-copy-2) · [Paymob online payments](https://paymob.com/en/online-payment) · [Paymob Marketplace](https://paymob.com/en/marketplace) · [Arab Finance: CBE inclusion 77.6%](https://www.arabfinance.com/en/news/newdetails/cbe-says-egypt-financial-inclusion-rate-rises-end-2025) · [Rasayel WhatsApp stats](https://learn.rasayel.io/en/blog/whatsapp-user-statistics/) · [Statista WhatsApp by country](https://www.statista.com/statistics/291540/mobile-internet-user-whatsapp/) · [Sensor Tower Egypt Q4 2025](https://sensortower.com/blog/2025-q4-android-top-5-health-and-fitness-revenue-eg-600af518241bc16eb8dce802)

Competitors / comparables: [GymTag](https://www.gymtag.app/) · [Gymmawy](https://gymmawy.com/en) · [Gymmawy on Play](https://play.google.com/store/apps/details?id=com.gymmawy&hl=en) · [Gold's Gym Egypt on Play](https://play.google.com/store/apps/details?id=com.redgits.goldsZagazig&hl=en_US) · [Train Track (Cairo Gyms)](https://cairogyms.com/train-track-revolutionizing-fitness-coaching-with-egypts-first-100-homegrown-training-app/) · [TrainAway Egypt](https://www.trainaway.fit/gyms-in-egypt) · [ClassPass cancellation policy](https://help.classpass.com/hc/en-us/articles/207942743-What-is-the-reservation-cancellation-policy) · [Urban Sports Club check-in](https://urbansports.zendesk.com/hc/en-us/articles/360013774819-How-to-check-in-at-a-partner-venue) · [Urban Sports Club](https://urbansportsclub.com/en/) · [Mindbody × Google](https://www.mindbodyonline.com/company/press/mindbody-partners-with-google-to-pilot-new-fitness-booking-integration) · [Trainerize features](https://www.trainerize.com/features/) · [TrueCoach features](https://truecoach.co/features/) · [TrueCoach wearables](https://truecoach.co/features/wearables/)

Local context: [Cairo 360: ladies-only fitness](https://www.cairo360.com/article/health-fitness/5-fitness-centres-with-ladies-only-options/) · [ptpeople: Alexandria gyms](https://ptpeople.com/africa-gyms/egypt-gyms/alexandria-gyms/) · [FitZone Ladies Alexandria](https://www.top-rated.online/cities/Alexandria/place/p/8689970/FitZone+GYM+for+Ladies+%D9%81%D9%90%D9%8A%D8%AA+%D8%B2%D9%88%D9%86+%D8%AC%D9%8A%D9%85+%D9%84%D9%84%D8%B3%D9%8A%D8%AF%D8%A7%D8%AA)

Caveats: some figures come from search-engine summaries of secondary sources (market-research teasers, law-firm digests); two law-firm pages (Kennedys, Baker McKenzie) could not be fetched in full. PDPL figures (fees, penalties, 72 h, 1 Nov 2026) should be confirmed by Egyptian counsel against Decree 816/2025 before being relied on.
