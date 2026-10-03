# Health & Steps — native side

FitLink reads the user's **daily step count** from the phone's own health store:
**Apple Health (HealthKit)** on iPhone, **Health Connect** on Android. Nothing
else is read, nothing is written, and step counts are not sent to FitLink's
server.

**Status (2026-10-02): iOS is wired in and has run in the simulator.** The
Swift files now live in the app (`ios/App/App/HealthStepStore.swift`,
`FitLinkHealthPlugin.swift`), registered by `FitLinkBridgeViewController`
(created in `SceneDelegate.swift` — the storyboard is not what builds the web
view controller), with `App.entitlements` (HealthKit, read only) and
`NSHealthShareUsageDescription` in `Info.plist`. Simulator probe, ad-hoc
signed: availability `available` → authorization `not_determined` → Apple's
sheet (Steps, read) → `requested` → `readDailySteps` returns one entry per day.
Two bugs only a real run could show were fixed: the scene delegate bypassed the
storyboard, and a natively registered plugin is not on `Capacitor.Plugins`
until JS calls `registerPlugin` (`src/lib/health/nativeBridge.ts`).
**Still owed:** a real iPhone with step data; the App ID's HealthKit capability
(Xcode's automatic signing adds it for the team); **Android / Health Connect
is not set up at all** — there is no Android app (iOS-only decision,
2026-09-22), the Kotlin below has never compiled.

Original status (2026-09-17), kept for the record: the web app, the health
layer and the screen are built and tested; the native plugin was prepared but
not run.

| What | Verified how |
|---|---|
| `src/lib/health/**` state, dates, normalisation, adapters | `npm test` — 23 tests, against a stand-in plugin, in 4 time zones |
| `ios/App/App/HealthStepStore.swift` (HealthKit logic) | builds in the app; run in the simulator 2026-10-02 |
| `ios/App/App/FitLinkHealthPlugin.swift` (Capacitor bridge) | builds in the app; every call answered in the simulator 2026-10-02 |
| `android/*.kt` | not compiled — no Android SDK on this machine |
| Apple Health / Health Connect on a device | **not tested** |

## How the pieces fit

```
HealthSteps.tsx  (My Progress screen)
   └─ useHealthSteps()          refresh on open / foreground / tap / midnight
        └─ getHealthService()   src/lib/health/index.ts — the only platform switch
             ├─ web             → always "unavailable: web", no data
             ├─ iOS             → appleHealthService  ┐
             └─ Android         → healthConnectService ┘→ nativeHealthService
                                                           └─ window.Capacitor.Plugins.FitLinkHealth
                                                                ├─ ios/FitLinkHealthPlugin.swift → HealthStepStore → HealthKit
                                                                └─ android/FitLinkHealthPlugin.kt → Health Connect
```

The JS↔native contract is `src/lib/health/nativeBridge.ts` (`FitLinkHealthPlugin`).
Both native plugins implement exactly those seven methods and return only the
string values listed there.

## Decisions baked in

- **Steps only.** iOS asks for `HKQuantityTypeIdentifierStepCount` read access;
  Android declares `android.permission.health.READ_STEPS`. No write access, no
  background delivery, no history permission.
- **Platform aggregation, never raw sums.** iOS uses
  `HKStatisticsCollectionQuery` + `.cumulativeSum`; Android uses
  `aggregateGroupByPeriod` + `StepsRecord.COUNT_TOTAL`. Both de-duplicate phone
  + watch overlap by the user's source priority.
- **Local calendar days.** JS derives day keys from the device clock and passes
  keys plus the IANA zone; iOS cuts days with a Gregorian calendar in that zone;
  Android slices LocalDateTime ranges by `Period.ofDays(1)`.
- **Connection state lives on the device** (`localStorage`, per source). A
  health permission belongs to one phone; a server-side flag would be wrong on
  the user's other devices.
- **HealthKit hides read denial.** On iPhone a connection is "asked", never
  "allowed"; an empty day is shown as "nothing recorded" with the path to
  Health → Sharing → Apps → FitLink. `denied`/`revoked` only occur on Android.
- **Disconnect ≠ revoke.** Disconnect always stops FitLink reading. On Android
  the dialog offers a separate checkbox to also revoke the Health Connect
  permission (`revokeAllPermissions`). On iOS it says the permission stays until
  changed in the Health app — apps cannot revoke it.

## When Capacitor is added

> **2026-09-22:** iOS is done — Capacitor 8, `ios/`, bundle ID
> `com.fitlink.app` (see `docs/IOS.md`). The plugin below is **not** in it yet,
> by decision: no health permission is requested until this is wired and
> tested on a device. Android is not set up.

1. `npm i @capacitor/core @capacitor/cli @capacitor/ios @capacitor/android`,
   `npx cap init` (app name, **real** bundle ID / applicationId — decided by the
   owner, not invented here), `npx cap add ios`, `npx cap add android`.
2. Optional but cleaner: in `src/lib/health/nativeBridge.ts`, replace
   `getNativeHealthPlugin` with `registerPlugin<FitLinkHealthPlugin>(PLUGIN_NAME)`
   from `@capacitor/core`, and platform detection with `Capacitor.getPlatform()`.
   The window-global path works without the import; keep one of the two.

### iOS

1. Copy `ios/HealthStepStore.swift` and `ios/FitLinkHealthPlugin.swift` into
   `ios/App/App/`, add both to the App target.
2. Register the plugin. Capacitor 6/7 local plugins: subclass
   `CAPBridgeViewController` and in `capacitorDidLoad()` call
   `bridge?.registerPluginInstance(FitLinkHealthPlugin())`; set that class on
   the storyboard's view controller.
3. Xcode → target → Signing & Capabilities → **+ HealthKit** (leave Clinical
   Health Records and Background Delivery off). Result must match
   `ios/App.entitlements.health.xml`.
4. Merge `ios/Info.plist.health.xml` into `Info.plist`; add the Arabic string
   from its comment to `ar.lproj/InfoPlist.strings`.
5. Apple Developer → Identifiers → the App ID → enable **HealthKit**; regenerate
   the provisioning profile.
6. Minimum iOS: 15 (`getRequestStatusForAuthorization` is iOS 12+; Capacitor 7
   itself needs 14+).

### Android

1. Copy `android/*.kt` into
   `android/app/src/main/java/<applicationId path>/health/` and replace
   `REPLACE_WITH_APP_PACKAGE` in both `package` lines.
2. `android/app/build.gradle`:
   ```gradle
   android { defaultConfig { minSdkVersion 26 } ; compileSdk 35 }
   dependencies {
     implementation "androidx.health.connect:connect-client:1.1.0"   // check for the current stable
     implementation "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1"
   }
   ```
   plus the Kotlin Android plugin if the Capacitor template lacks it.
3. Register the plugin in `MainActivity`:
   `registerPlugin(FitLinkHealthPlugin::class.java)` **before** `super.onCreate`.
4. Merge `android/AndroidManifest.health.xml` into the app manifest (fix the
   `.health.` activity names if the package differs).
5. `res/values/strings.xml`:
   `<string name="fitlink_health_privacy_policy_url">https://…</string>` — the
   real, published policy URL. There is none yet.

## Store requirements that only the owner can meet

### App Store (Apple)
- A published **privacy policy URL** in App Store Connect, covering health data.
- **App Privacy** questionnaire: "Health & Fitness" data, collected — linked to
  the user: no (steps stay on the device) — used for App Functionality only,
  not tracking. Re-answer if steps are ever sent to the server.
- The app's UI must make clear it uses Apple Health (the connect screen does);
  "Apple Health" naming follows Apple's guidelines. The "Works with Apple
  Health" badge is optional and needs Apple's artwork.
- Review guideline 5.1.3: no health data for advertising or data mining, none
  in iCloud. FitLink does neither.
- Review notes: explain where Health & Steps is (Client → Profile → My Progress).

### Google Play
- **Health apps declaration** (Play Console → App content → Health apps) and
  the **Health Connect permissions declaration** for READ_STEPS, with the
  in-app justification. Google reviews this before release.
- **Data safety** form: Health & fitness → "Fitness info" collected? Steps are
  processed on the device and not sent off it — answer accordingly, and update
  if that changes.
- Published privacy policy URL (also used by the rationale activity above).
- Target SDK per Play's current requirement.

## Testing that still has to happen on devices

- iPhone with Health data (and an Apple Watch pairing, to confirm no
  double-count): connect, today's total vs. the Health app's Steps total,
  7-day totals, lock the phone mid-read (expect the retry message), turn Steps
  off in Health → Sharing (expect "nothing recorded" + hint), disconnect.
- iPad (expect "unavailable on this device").
- Android 14+ and Android 13 with Health Connect missing / outdated / installed:
  install flow, grant, deny twice (sheet stops appearing → settings button),
  revoke in Health Connect (expect "revoked"), disconnect with and without the
  revoke checkbox, totals vs. Health Connect's own Steps screen.
- Midnight rollover with the screen open; changing the phone's time zone; a DST
  change day (Egypt's spring change skips 00:00–01:00).

## Extending

- **Another metric** (e.g. active energy): add it to `HealthMetric`, a read to
  `HealthService` and the contract, one query per native store, and its
  permission in both manifests. Status, connection record and hook are unchanged.
- **Background updates**: iOS `HKObserverQuery` + `enableBackgroundDelivery`
  (needs the background-delivery entitlement); Android changes tokens / WorkManager
  (needs READ_HEALTH_DATA_IN_BACKGROUND). Either emits a plugin event that calls
  `useHealthSteps().refresh`.
- **Coach visibility / server sync**: not built. It would move steps off the
  phone — a product and privacy decision, and a change to both store forms.
