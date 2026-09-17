import Foundation
import Capacitor

/// Capacitor bridge for `HealthStepStore`. Registered to JavaScript as
/// "FitLinkHealth" — the name `src/lib/health/nativeBridge.ts` looks up.
///
/// Not compiled yet: FitLink has no iOS project until Capacitor is added.
/// Written against Capacitor 6/7's `CAPBridgedPlugin` API. See
/// `native/health/README.md` for where it goes.
@objc(FitLinkHealthPlugin)
public class FitLinkHealthPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "FitLinkHealthPlugin"
    public let jsName = "FitLinkHealth"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "getAvailability", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "getAuthorization", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "requestAuthorization", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readDailySteps", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "revokeAuthorization", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "openHealthSettings", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "openStoreListing", returnType: CAPPluginReturnPromise),
    ]

    private let steps = HealthStepStore()

    @objc func getAvailability(_ call: CAPPluginCall) {
        call.resolve(["availability": steps.availability()])
    }

    @objc func getAuthorization(_ call: CAPPluginCall) {
        steps.authorization { self.resolveAuthorization(call, $0) }
    }

    @objc func requestAuthorization(_ call: CAPPluginCall) {
        guard steps.availability() == "available" else {
            return call.reject("Health data is not available on this device", "UNAVAILABLE")
        }
        steps.requestAuthorization { self.resolveAuthorization(call, $0) }
    }

    @objc func readDailySteps(_ call: CAPPluginCall) {
        guard let start = call.getString("start"),
              let end = call.getString("end"),
              let timeZone = call.getString("timeZone")
        else { return call.reject("start, end and timeZone are required", "BAD_ARGUMENTS") }

        steps.dailySteps(start: start, end: end, timeZone: timeZone) { result in
            switch result {
            case .success(let days):
                call.resolve(["days": days.map { day -> [String: Any] in
                    ["date": day.date, "steps": day.steps.map { $0 as Any } ?? NSNull()]
                }])
            case .failure(let failure):
                call.reject(Self.message(failure), Self.code(failure))
            }
        }
    }

    /// HealthKit gives apps no way to withdraw their own access.
    @objc func revokeAuthorization(_ call: CAPPluginCall) {
        call.resolve(["revoked": false])
    }

    /// There is no supported URL into Health → Sharing → Apps → FitLink, and
    /// FitLink's page in Settings does not list Health access. The screen shows
    /// the path in words instead.
    @objc func openHealthSettings(_ call: CAPPluginCall) {
        call.resolve(["opened": false])
    }

    /// Health ships with iOS; there is nothing to install.
    @objc func openStoreListing(_ call: CAPPluginCall) {
        call.resolve(["opened": false])
    }

    // MARK: -

    private func resolveAuthorization(_ call: CAPPluginCall, _ result: Result<String, HealthStepStore.Failure>) {
        switch result {
        case .success(let value): call.resolve(["authorization": value])
        case .failure(let failure): call.reject(Self.message(failure), Self.code(failure))
        }
    }

    /// Error text only — never a step value — and it is not logged.
    private static func message(_ failure: HealthStepStore.Failure) -> String {
        switch failure {
        case .queryFailed(let m), .badArguments(let m): return m
        }
    }

    private static func code(_ failure: HealthStepStore.Failure) -> String {
        switch failure {
        case .queryFailed: return "QUERY_FAILED"
        case .badArguments: return "BAD_ARGUMENTS"
        }
    }
}
