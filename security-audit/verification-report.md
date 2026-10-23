# FitLink — verification report (after remediation)

Run on 2026-10-23 in the audit worktrees, JDK 21 (Temurin 21.0.3), Postgres
5434 throwaway database `fitlink_it`, Node 24.15.

## Test suites

| Suite | Baseline (before) | After fixes, Boot 3.4.1 | Final (Boot 3.5.16 + pins) |
|---|---|---|---|
| Backend unit (`./mvnw test`) | 539 run, 0 fail, 1 skip | 564 / 0 / 1 | **564 / 0 / 1** |
| Backend integration (`./mvnw -Pit verify`, real HTTP + Postgres) | 682 run, 0 fail, 2 skip | 689 / 0 / 1 | **689 / 0 / 1** |
| Audit probes `SecurityAudit20261022ProbeIT` | **7 / 7 fail** (= reproduced) | 7 pass | **7 pass** |
| Frontend `npm test` | 147 pass | — | **149 pass** |
| Frontend `tsc --noEmit`, `vite build` | ok | — | **ok** |

Skips are pre-existing and deliberate: `LoyaltyFarmingProbeIT` (FL-20, accepted
by the owner) and `R2StorageProviderLiveTest` (needs real R2 credentials).

## Per finding

| ID | Before | After | Result |
|---|---|---|---|
| SA-01 | correct password → **429** after 6 stranger resets | **200** | Fixed and verified (runtime + `ResetRequestThrottleTest`) |
| SA-02 | foreign coach class **201**; registrant readable **200** | **409**; own coach 201 | Fixed and verified |
| SA-03 | reassign to foreign coach **200** | **409**; own coach 200 | Fixed and verified |
| SA-04 | assign to foreign coach **200**; health notes readable **200** | **409**, own 200, re-assign 409, notes **404** | Fixed and verified |
| SA-05 | foreign position **200** | **404**; own 200 | Fixed and verified |
| SA-06 | 11 MB chunked body parsed → 409 | **413** | Fixed and verified (runtime + `RequestSizeLimitFilterTest`) |
| SA-07 | `/google/session`, `/google/link` → **401** | **409** (bad token reaches verification) | Fixed and verified |
| SA-08 | `javascript:` href executed same-tab (browser probe) | backend refuses non-https-Google links (`MapsLinkPolicyTest`, 16 cases); frontend renders only https (`safeUrl.test.ts`) | Fixed in source; runtime re-probe in a browser not repeated |
| SA-09 | card sale saved as paid with no gateway | refused (503) unless gateway configured or dev simulation | Fixed in source, unit-verified (`CardPaymentGateTest`); prod-profile runtime check not run. **Gateway integration still open** |
| SA-10 | ≈90 advisories across the Spring/Tomcat/Jackson/pgjdbc/logback stack | resolved runtime set of 135 artifacts: **only spring-webmvc 6.2.19** (2 advisories, fix only in Spring 7) | Largely fixed; remainder in remaining-risks #2 |
| SA-11 | synced iOS config had `server.url` (dev host) | `ios:release` builds without it; guard exits 1 on dev config, 0 on release | Guard verified; manual step |
| SA-13 | admin created with any password | signup password rule | Fixed in source (suite green) |
| SA-14 | raw token in DB | SHA-256 stored, raw token still resets, stored value does not | Fixed, unit-verified |
| SA-15 | no BCrypt on unknown email | decoy compare | Fixed in source; timing not measured |
| SA-12 | dev DB password = history | unchanged | **Open — manual** |
| SA-16, SA-17 | info | — | Recommendations |

No finding was downgraded or rejected after re-testing.

## Rescans

| Tool | Baseline | Final |
|---|---|---|
| osv-scanner, backend (`pom.xml`, transitive) | ~90 advisories, 19 packages | `post-fix/osv-backend.json` (pom-level, ignores property pins) + **resolved-classpath query** `post-fix/osv-backend-runtime-resolved.json`: 1 package (spring-webmvc, 2) |
| osv-scanner / npm audit, frontend | 20 (10 high, 10 moderate) | 14 (6 high, 8 moderate) — build tooling + react-router 6 (not reachable) |
| semgrep | 0 / 0 | 0 / 0 |
| gitleaks over changed trees | false positives only | same false positives; the gitignored local secrets file copied into the worktree is not tracked; a Spring per-boot generated password was removed from the saved test log |

Resolved versions after the upgrade: tomcat-embed-core 10.1.61, jackson
2.21.7, postgresql 42.7.12, log4j-api 2.25.5, logback-core 1.5.34,
spring-security 6.5.11, spring-webmvc 6.2.19.

## Not re-verified / gaps

- No Strix run (no Docker, no LLM key) — see report §2.
- SA-08 not re-run in a browser after the fix (both layers are unit-tested).
- SA-09 not exercised with the `prod` profile end-to-end.
- No deployed environment exists to verify TLS, proxy limits or edge headers.

## Reproduce

```bash
cd /Users/deeebb/IdeaProjects/fitlink-secaudit
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
./mvnw -Pit verify                                   # everything
./mvnw -Pit verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false \
       -Dit.test=SecurityAudit20261022ProbeIT        # just the probes
osv-scanner scan source -r pom.xml
gitleaks git --redact .
cd /Users/deeebb/fitlink--frontend-secaudit && npm test && npx tsc --noEmit && npm audit
npm run ios:check-release
```
