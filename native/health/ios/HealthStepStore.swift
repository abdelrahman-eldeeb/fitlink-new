import Foundation
import HealthKit

/// FitLink's HealthKit access: step count, read only, nothing else.
///
/// Kept free of Capacitor so it can be type-checked (and unit-tested) on its
/// own; `FitLinkHealthPlugin.swift` is the thin bridge that calls it. Every
/// string it returns is one of the values in `src/lib/health/nativeBridge.ts`.
public final class HealthStepStore {

    public enum Failure: Error {
        /// HealthKit refused or failed the query. On a locked iPhone this is
        /// `errorDatabaseInaccessible`: health data is encrypted at rest.
        case queryFailed(String)
        case badArguments(String)
    }

    public struct Day {
        public let date: String
        /// nil when HealthKit holds no step samples for the day — which is
        /// also exactly what an app denied read access sees.
        public let steps: Double?
    }

    private let store = HKHealthStore()
    private let stepType = HKQuantityType.quantityType(forIdentifier: .stepCount)!

    public init() {}

    // MARK: availability & authorization

    /// "available" or "unsupported_device" (e.g. an iPad without Health).
    public func availability() -> String {
        HKHealthStore.isHealthDataAvailable() ? "available" : "unsupported_device"
    }

    /// "not_determined" until the sheet has been shown, then "requested".
    ///
    /// Never "granted" or "denied": HealthKit deliberately does not reveal
    /// whether an app may *read* a type. `authorizationStatus(for:)` answers
    /// for sharing (writing) only, so it is not used here.
    public func authorization(_ done: @escaping (Result<String, Failure>) -> Void) {
        store.getRequestStatusForAuthorization(toShare: [], read: [stepType]) { status, error in
            if let error = error { return done(.failure(.queryFailed(error.localizedDescription))) }
            switch status {
            case .unnecessary: done(.success("requested"))
            case .shouldRequest, .unknown: done(.success("not_determined"))
            @unknown default: done(.success("not_determined"))
            }
        }
    }

    /// Shows the Health permission sheet for reading Steps. `toShare` is nil:
    /// FitLink writes nothing, so it needs no NSHealthUpdateUsageDescription.
    public func requestAuthorization(_ done: @escaping (Result<String, Failure>) -> Void) {
        store.requestAuthorization(toShare: nil, read: [stepType]) { _, error in
            if let error = error { return done(.failure(.queryFailed(error.localizedDescription))) }
            // `success` only means the sheet was handled, not that access was
            // allowed — see authorization(_:).
            self.authorization(done)
        }
    }

    // MARK: steps

    /// One entry per local calendar day, `start` through `end` inclusive.
    ///
    /// Totals are an `HKStatisticsCollectionQuery` with `.cumulativeSum`. That
    /// merges overlapping samples from several sources — an iPhone and an Apple
    /// Watch both counting the same walk — using the user's source priority in
    /// the Health app. Summing `HKQuantitySample`s instead would count the walk
    /// twice.
    ///
    /// Days are cut with a Gregorian calendar in `timeZone` (the device zone,
    /// sent by the JS side) and a one-*day* interval component, so a 23- or
    /// 25-hour DST day is still one bucket. The anchor is local midnight of
    /// `start`.
    public func dailySteps(start: String, end: String, timeZone: String,
                           _ done: @escaping (Result<[Day], Failure>) -> Void) {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: timeZone) ?? .current

        guard let first = Self.startOfDay(start, calendar),
              let last = Self.startOfDay(end, calendar),
              first <= last,
              let endExclusive = calendar.date(byAdding: .day, value: 1, to: last)
        else { return done(.failure(.badArguments("bad date range"))) }

        let predicate = HKQuery.predicateForSamples(withStart: first, end: endExclusive, options: [])
        let query = HKStatisticsCollectionQuery(
            quantityType: stepType,
            quantitySamplePredicate: predicate,
            options: .cumulativeSum,
            anchorDate: first,
            intervalComponents: DateComponents(day: 1))

        query.initialResultsHandler = { _, collection, error in
            if let error = error { return done(.failure(.queryFailed(error.localizedDescription))) }
            guard let collection = collection else { return done(.failure(.queryFailed("no results"))) }

            let formatter = Self.keyFormatter(calendar)
            var days: [Day] = []
            // One second before the range ends lands inside the last day's
            // bucket whichever way HealthKit treats the `to` boundary, and
            // cannot reach a bucket starting at `endExclusive`.
            let lastInstant = endExclusive.addingTimeInterval(-1)
            // Visits every interval in the range, including ones with no
            // samples — those come back with a nil sum.
            collection.enumerateStatistics(from: first, to: lastInstant) { stats, _ in
                let key = formatter.string(from: stats.startDate)
                guard key >= start, key <= end else { return }
                days.append(Day(date: key, steps: stats.sumQuantity()?.doubleValue(for: .count())))
            }
            // The JS side also rejects a missing or extra day, so a boundary
            // surprise shows as an error, never as a wrong total.
            done(.success(days))
        }
        store.execute(query)
    }

    // MARK: helpers

    static func startOfDay(_ key: String, _ calendar: Calendar) -> Date? {
        let parts = key.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        var comps = DateComponents()
        comps.year = parts[0]; comps.month = parts[1]; comps.day = parts[2]
        guard let date = calendar.date(from: comps) else { return nil }
        // Rejects 2026-02-30, which Calendar would roll into March.
        let back = calendar.dateComponents([.year, .month, .day], from: date)
        guard back.year == parts[0], back.month == parts[1], back.day == parts[2] else { return nil }
        return calendar.startOfDay(for: date)
    }

    static func keyFormatter(_ calendar: Calendar) -> DateFormatter {
        let f = DateFormatter()
        f.calendar = calendar
        f.timeZone = calendar.timeZone
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }
}
