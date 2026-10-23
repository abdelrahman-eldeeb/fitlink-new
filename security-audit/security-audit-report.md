# FitLink — security audit report

**Dates:** 2026-10-22 / 23 · **Auditor:** Claude (Claude Code), for the FitLink owner · **Authorisation:** owner's request, local isolated environment only

| | |
|---|---|
| Backend | `abdelrahman-eldeeb/fitlink` `backend` @ `54d71bd` → worktree `fitlink-secaudit`, branch `security-audit-2026-10-22` (uncommitted) |
| Frontend | `frontend` @ `8bd3914` → worktree `fitlink--frontend-secaudit`, branch `security-audit-2026-10-22-frontend` (uncommitted) |
| Companion files | `security-findings.md` · `attack-surface-inventory.md` · `remediation-log.md` · `verification-report.md` · `remaining-risks.md` · `findings.json` · `findings.sarif` · `baseline/` (frozen pre-fix evidence) · `post-fix/` |

## 1. Summary

FitLink had already been through an eight-phase security programme
(SECURITY_REVIEW.md), and it shows: authentication, deny-by-default role
rules, path-variable ownership, money-path locking, QR, OAuth state and file
storage are all well built. This audit concentrated on what that programme
could not see — ids that arrive in a request **body** — and on everything
added since September.

| Severity | Found | Fixed in code | Verified at runtime |
|---|---|---|---|
| Critical | 1 (known B2) | fail-closed gate; gateway integration still open | unit-tested |
| High | 2 | 2 | 1 (SA-04); SA-10 by rescan + full suite |
| Medium | 6 | 6 (SA-11 as a release guard) | 4 (SA-01/02/03/06); SA-08 partly |
| Low | 6 | 5 (SA-12 needs a manual password change) | 2 (SA-05, SA-07) |
| Info | 2 | — (recommendations) | — |

The most serious *new* issue, **SA-04**, let a gym manager hand any client's
package to any coach in the system, which gave that coach read and write
access to the client's health records. It and three siblings (SA-02, SA-03,
SA-05) share one root cause: a write endpoint taking a coach, package or
position id from the body and checking it against nothing. Each was
reproduced over real HTTP, fixed, and is now held by a regression probe.

## 2. Strix

| | |
|---|---|
| Installed | **Yes.** CLI `strix 1.7.0` via `uv tool install strix-agent` (PyPI package of the official repo; `~/.local/bin/strix`). Not the `curl | bash` installer. |
| Skills | **9 installed** globally for Claude Code with the official `npx skills add usestrix/strix -g -a claude-code -s '*' --copy` into `~/.claude/skills/`: penetration-testing-with-strix, find-security-vulnerabilities-in-code, fix-security-vulnerabilities-with-strix, ci-security-scanning-with-strix, managed-pentesting-with-strix, application-security-testing, web-app-penetration-testing, api-security-testing, owasp-top-10-testing |
| Scans run | **None.** |
| Blockers | (1) **Docker is not installed** — the local CLI runs its agents in a Docker sandbox. (2) **No LLM API key** — Strix bills model calls to your provider; each run costs money and needs your OK. The managed cloud (`strix cloud`) needs neither but **uploads source to app.strix.ai and spends credits** — not authorised, so not used. |

### What you need to do to run it

```bash
brew install --cask docker          # then open Docker.app once and wait until it says "running"
docker info                          # must print server details
export STRIX_LLM="anthropic/claude-sonnet-4-6"   # or any LiteLLM model id you have access to
export LLM_API_KEY="<your key>"      # never commit it
strix --version                      # 1.7.0
```

Then, from a **clean checkout** (Strix mounts a local target writable — use
the audit worktree or a fresh clone, never a tree with uncommitted work):

```bash
cd /Users/deeebb/IdeaProjects/fitlink-secaudit
strix -n -t ./ --scan-mode standard --max-budget 15 \
  --instruction-file security-audit/strix-instructions.md
```

(`-n` headless; `--scan-mode standard` ≈ 30 min; `--max-budget` hard USD cap
on LLM spend; exit 0 clean / 1 error / 2 findings; artifacts in
`strix_runs/<run>/`: `penetration_test_report.md`, `vulnerabilities.json`,
`findings.sarif`, `run.json` — check `run.json` status and cost before calling
a run complete.) For a grey-box run against the app, start the backend
locally and add `-t http://host.docker.internal:8080` with test credentials in
the instruction file. Tell me when Docker and a key are in place and I will
run the baseline and post-fix Strix passes and compare them with this report.

## 3. Method

1. **Recon:** both repos, all prior security docs, HANDOFF, git history.
2. **Inventory:** mechanical extraction of every controller mapping (`baseline/endpoints.json`), cross-checked against `RolePolicy`, `OwnershipGuard` and `SessionOwnership`; every unrecognised path variable and every body/query id traced to its check (`attack-surface-inventory.md`).
3. **Manual review** of auth, sessions, reset, Google, role/ownership, bookings, purchases, Tokens, loyalty, promo, disputes/penalties, QR, messaging, file storage (R2), Strava/WHOOP OAuth and webhooks, payment webhook, SSE, idempotency, national-ID handling, entity exposure, SQL construction, request limits, CORS/headers/prod profile, frontend client, XSS sinks, redirects, Capacitor/iOS config.
4. **Complementary tools** (local only; only package names/versions left the machine, to osv.dev and the npm registry): gitleaks 8.30.1, osv-scanner 2.7.0, npm audit, semgrep 1.182.1 (`--metrics=off`).
5. **Runtime PoCs** over real HTTP against an embedded server and the throwaway `fitlink_it` database (its guard refuses any other catalogue), synthetic accounts only; one in-browser probe for SA-08 on a local static page.
6. **Fix, regression-test, re-run** everything; rescan dependencies.

Tool details and raw outputs: `baseline/BASELINE-SUMMARY.md`.

## 4. Findings

Full write-ups with reproduction and fixes: `security-findings.md`.

| ID | Sev | Finding | Status |
|---|---|---|---|
| SA-09 | Critical | Card sales recorded as paid with no charge; penalty pay-off accepts any reference (known B2) | Fail-closed gate; **Paymob still needed** |
| SA-04 | High | Gym hands a client's package (and health-record access) to any coach | Fixed · verified |
| SA-10 | High | Spring Boot 3.4.1 stack with published advisories | Upgraded to 3.5.16 + patch pins · 2 Spring 6.2 advisories need Boot 4 |
| SA-02 | Medium | Gym creates a class under any coach's name; coach reads registrants | Fixed · verified |
| SA-03 | Medium | Gym moves a booking onto any coach | Fixed · verified |
| SA-01 | Medium | Five anonymous reset requests lock anyone out of sign-in | Fixed · verified |
| SA-06 | Medium | Chunked bodies skip the 10 MB cap on public endpoints | Fixed · verified |
| SA-08 | Medium | Unvalidated gym map link rendered as `href` (admin, coach, client screens) | Fixed both layers · partly verified |
| SA-11 | Medium | iOS project synced to load all code from a dev host | Release guard · manual step |
| SA-05 | Low | Invitation with another gym's position | Fixed · verified |
| SA-13 | Low | Admin creation without password policy | Fixed |
| SA-14 | Low | Reset tokens stored in plaintext | Fixed · unit-tested |
| SA-15 | Low | Login timing enumeration | Fixed |
| SA-12 | Low | Dev DB password in history still in use | Manual rotation |
| SA-07 | Low | Google sign-in could not finish (functional) | Fixed · verified |
| SA-16 | Info | Token in localStorage | Recommendation |
| SA-17 | Info | Lockout / proxy-address limiter notes | Recommendation |

## 5. Remediation order used

SA-04 → SA-02 → SA-03 → SA-05 (one root cause) → SA-01 → SA-14 → SA-15 →
SA-13 → SA-06 → SA-08 → SA-09 → SA-07 → SA-11 → SA-10 → frontend patch
updates. Details and compatibility notes: `remediation-log.md`.

## 6. Verification

See `verification-report.md`.

## 7. Required manual actions

1. Install Docker + set an LLM key, then ask for the Strix passes (§2).
2. Review, then commit/merge the two audit branches (nothing was committed or pushed).
3. Rotate the local Postgres password (SA-12).
4. Before any App Store archive: `npm run ios:release` (SA-11).
5. Paymob integration before card sales can be enabled (SA-09).
6. Deployment settings in `remaining-risks.md` (proxy limits, trusted proxies, shared rate-limit store).

**This report does not claim FitLink is free of vulnerabilities.** It records
what was examined, what was found and fixed, and — in `remaining-risks.md` —
what was not tested.
