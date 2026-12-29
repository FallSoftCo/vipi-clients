import Foundation

/// Shareable coarse 30-min routine window kind (zero custom labels).
public enum RoutineWindowKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case downtime = "downtime"
    case focus = "focus"
    case lunch = "lunch"
    case afterWork = "after_work"

    public var holdsAlerts: Bool {
        switch self {
        case .downtime, .focus:
            return true
        case .lunch, .afterWork:
            return false
        }
    }
}

/// Unified VipiTown / The Room abstract context zones driven by `LocalRoutineEngine`.
public enum VipiTownZone: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case home = "home"
    case work = "work"
    case cafe = "cafe"
    case market = "market"
    case park = "park"
    case gym = "gym"
    case transit = "transit"
    case travel = "travel"
    case study = "study"
    case sleeping = "sleeping"
}

/// Unified VipiTown availability vibe enum.
public enum VipiTownVibe: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case around = "around"
    case openDoor = "open_door"
    case relaxed = "relaxed"
    case focus = "focus"
    case quiet = "quiet"
}

/// ISO-8601 Monday-first 7-bit weekday bitmask (`1..127`).
public enum WeekdayMask: Sendable {
    public static let monday = 1
    public static let tuesday = 2
    public static let wednesday = 4
    public static let thursday = 8
    public static let friday = 16
    public static let saturday = 32
    public static let sunday = 64
    public static let weekdays = 31
    public static let weekends = 96
    public static let allDays = 127

    public static func isValid(_ mask: Int) -> Bool {
        (1...allDays).contains(mask)
    }

    public static func bit(forIsoDay isoDayOfWeek: Int) -> Int {
        precondition((1...7).contains(isoDayOfWeek), "isoDayOfWeek must be in 1...7")
        return 1 << (isoDayOfWeek - 1)
    }

    public static func contains(mask: Int, isoDayOfWeek: Int) -> Bool {
        (mask & bit(forIsoDay: isoDayOfWeek)) != 0
    }
}

/// 1-tap local override kind (highest priority in `LocalRoutineEngine`).
public enum LocalRoutineExceptionKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case pauseRoutine = "pause_routine"
    case aloneTime = "alone_time"
    case zoneOverride = "zone_override"
}

/// Temporary 1-tap exception with mandatory auto-expiry.
public struct LocalRoutineException: Codable, Equatable, Hashable, Sendable {
    public let kind: LocalRoutineExceptionKind
    public let zone: VipiTownZone
    public let vibe: VipiTownVibe
    public let expiresAtMs: Int64

    public init(
        kind: LocalRoutineExceptionKind,
        zone: VipiTownZone,
        vibe: VipiTownVibe,
        expiresAtMs: Int64
    ) {
        self.kind = kind
        self.zone = zone
        self.vibe = vibe
        self.expiresAtMs = expiresAtMs
    }
}

/// Full-precision local routine block stored only in encrypted `MessageVault` (`routine-local`).
public struct LocalRoutineBlock: Codable, Equatable, Hashable, Sendable {
    public let id: String
    public let kind: RoutineWindowKind?
    public let zone: VipiTownZone
    public let vibe: VipiTownVibe
    public let days: Int
    public let startMin: Int
    public let endMin: Int

    public init(
        id: String,
        kind: RoutineWindowKind?,
        zone: VipiTownZone,
        vibe: VipiTownVibe,
        days: Int,
        startMin: Int,
        endMin: Int
    ) {
        self.id = id
        self.kind = kind
        self.zone = zone
        self.vibe = vibe
        self.days = days
        self.startMin = startMin
        self.endMin = endMin
    }

    public var isValidLocal: Bool {
        !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && WeekdayMask.isValid(days)
            && (0...1440).contains(startMin)
            && (0...1440).contains(endMin)
            && startMin != endMin
    }
}

/// Single unified local routine schedule powering Etiquette, VipiTown, and Alone Time.
public struct LocalRoutineSchedule: Codable, Equatable, Hashable, Sendable {
    public let tz: String
    public let blocks: [LocalRoutineBlock]
    public let shareRoutineHint: Bool
    public let serverQuietWindowEnabled: Bool
    public let exception: LocalRoutineException?

    public init(
        tz: String,
        blocks: [LocalRoutineBlock],
        shareRoutineHint: Bool = true,
        serverQuietWindowEnabled: Bool = false,
        exception: LocalRoutineException? = nil
    ) {
        self.tz = tz
        self.blocks = blocks
        self.shareRoutineHint = shareRoutineHint
        self.serverQuietWindowEnabled = serverQuietWindowEnabled
        self.exception = exception
    }
}

/// Resolved on-device routine & VipiTown state at a specific timestamp.
public struct LocalRoutineEvaluation: Equatable, Hashable, Sendable {
    public let isAlertHolding: Bool
    public let activeKind: RoutineWindowKind?
    public let zone: VipiTownZone
    public let vibe: VipiTownVibe
    public let holdEndsAtMs: Int64?

    public init(
        isAlertHolding: Bool,
        activeKind: RoutineWindowKind?,
        zone: VipiTownZone,
        vibe: VipiTownVibe,
        holdEndsAtMs: Int64?
    ) {
        self.isAlertHolding = isAlertHolding
        self.activeKind = activeKind
        self.zone = zone
        self.vibe = vibe
        self.holdEndsAtMs = holdEndsAtMs
    }
}

/// 60-minute quantized UTC quiet block optionally declared to `vipi-backend`.
public struct ServerQuietUtcBlock: Codable, Equatable, Hashable, Sendable {
    public let startUtcMin: Int
    public let endUtcMin: Int

    public init(startUtcMin: Int, endUtcMin: Int) {
        self.startUtcMin = startUtcMin
        self.endUtcMin = endUtcMin
    }
}

/// Recipient-declared coarse server quiet window (opt-in, default OFF, 60-min UTC blocks).
public struct ServerQuietWindow: Codable, Equatable, Hashable, Sendable {
    public let enabled: Bool
    public let blocksUtc: [ServerQuietUtcBlock]

    public init(enabled: Bool, blocksUtc: [ServerQuietUtcBlock]) {
        self.enabled = enabled
        self.blocksUtc = blocksUtc
    }
}

/// Result of evaluating device timezone travel on `LocalRoutineSchedule`.
public struct TimezoneTravelResult: Equatable, Hashable, Sendable {
    public let updatedSchedule: LocalRoutineSchedule
    public let tzChanged: Bool
    public let revision: Int64
    public let serverQuietWindow: ServerQuietWindow

    public init(
        updatedSchedule: LocalRoutineSchedule,
        tzChanged: Bool,
        revision: Int64,
        serverQuietWindow: ServerQuietWindow
    ) {
        self.updatedSchedule = updatedSchedule
        self.tzChanged = tzChanged
        self.revision = revision
        self.serverQuietWindow = serverQuietWindow
    }
}

/// Proleptic Gregorian civil date (`Sendable`, calendar-locale-independent).
public struct EtiquetteCivilDate: Equatable, Hashable, Sendable {
    public let year: Int
    public let month: Int
    public let day: Int

    public init(year: Int, month: Int, day: Int) {
        self.year = year
        self.month = month
        self.day = day
    }

    public var epochDays: Int {
        let y = year - (month <= 2 ? 1 : 0)
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let mPrime = month + (month > 2 ? -3 : 9)
        let doy = (153 * mPrime + 2) / 5 + day - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    public var isoDayOfWeek: Int {
        let rem = (epochDays + 3) % 7
        return (rem < 0 ? rem + 7 : rem) + 1
    }

    public func plusDays(_ delta: Int) -> EtiquetteCivilDate {
        Self.fromEpochDays(epochDays + delta)
    }

    public static func fromEpochDays(_ rawDays: Int) -> EtiquetteCivilDate {
        let z = rawDays + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        let y = yoe + era * 400
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp + (mp < 10 ? 3 : -9)
        return EtiquetteCivilDate(year: y + (m <= 2 ? 1 : 0), month: m, day: d)
    }
}

/// Pure deterministic engine for local routines, DST transitions, and coarse wire projections.
public enum LocalRoutineEngine: Sendable {
    public static let routineQuantumMin = 30
    public static let serverQuietQuantumMin = 60
    private static let minutesPerDay = 1440

    public static func roundTo30Min(_ rawMinute: Int) -> Int {
        let clamped = min(max(rawMinute, 0), minutesPerDay)
        let rounded = ((clamped + 15) / routineQuantumMin) * routineQuantumMin
        return min(max(rounded, 0), minutesPerDay)
    }

    public static func roundWindowTo30Min(startMin: Int, endMin: Int) -> (Int, Int)? {
        let rStart = roundTo30Min(startMin)
        let rEnd = roundTo30Min(endMin)
        let normStart = (rStart == minutesPerDay && rEnd < minutesPerDay) ? 0 : rStart
        if normStart == rEnd || (normStart == 0 && rEnd == 0) {
            return nil
        }
        if normStart == minutesPerDay && rEnd == minutesPerDay {
            return nil
        }
        return (normStart, rEnd)
    }

    public static func localCivilDateAndClock(
        atMs: Int64,
        timeZone: TimeZone
    ) -> (date: EtiquetteCivilDate, hour: Int, minute: Int) {
        let epochSec = floorDiv(atMs, 1000)
        let offsetSec = Int64(timeZone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(epochSec))))
        let localSec = epochSec + offsetSec
        let localDays = floorDiv(localSec, 86_400)
        let secOfDay = Int(localSec - localDays * 86_400)
        return (
            date: EtiquetteCivilDate.fromEpochDays(Int(localDays)),
            hour: secOfDay / 3600,
            minute: (secOfDay % 3600) / 60
        )
    }

    /// Resolves local civil date + minute-of-day (`0..1440`) in `timeZone`, matching Java `ZoneRules`
    /// identically across DST spring-forward gaps (snaps to gap-end) and fall-back overlaps (first offset).
    public static func resolveLocalDateMinuteMs(
        date: EtiquetteCivilDate,
        minuteOfDay: Int,
        timeZone: TimeZone
    ) -> Int64 {
        let targetDate = minuteOfDay == minutesPerDay ? date.plusDays(1) : date
        let cleanMin = minuteOfDay == minutesPerDay ? 0 : min(max(minuteOfDay, 0), 1439)
        let utcWallSec = Int64(targetDate.epochDays) * 86_400 + Int64(cleanMin) * 60
        let off0 = Int64(timeZone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(utcWallSec))))
        let baseGuess = utcWallSec - off0

        var seenOffsets: [Int64] = []
        for delta: Int64 in [-7200, -3600, 0, 3600, 7200] {
            let probe = Date(timeIntervalSince1970: TimeInterval(baseGuess + delta))
            let off = Int64(timeZone.secondsFromGMT(for: probe))
            if !seenOffsets.contains(off) {
                seenOffsets.append(off)
            }
        }

        var validInstants: [Int64] = []
        for off in seenOffsets {
            let candidateSec = utcWallSec - off
            let actualOff = Int64(
                timeZone.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(candidateSec)))
            )
            if actualOff == off {
                validInstants.append(candidateSec)
            }
        }
        if let earliest = validInstants.min() {
            return earliest * 1000
        }
        let searchStart = Date(timeIntervalSince1970: TimeInterval(baseGuess - 10_800))
        if let transition = timeZone.nextDaylightSavingTimeTransition(after: searchStart) {
            return Int64((transition.timeIntervalSince1970 * 1000.0).rounded())
        }
        return baseGuess * 1000
    }

    private struct ActiveInterval {
        let block: LocalRoutineBlock
        let startMs: Int64
        let endMs: Int64
    }

    private static func activeIntervals(
        blocks: [LocalRoutineBlock],
        timeZone: TimeZone,
        atMs: Int64
    ) -> [ActiveInterval] {
        let today = localCivilDateAndClock(atMs: atMs, timeZone: timeZone).date
        var results: [ActiveInterval] = []
        for dayOffset in -1...1 {
            let startDate = today.plusDays(dayOffset)
            let isoDay = startDate.isoDayOfWeek
            for block in blocks {
                guard block.isValidLocal, WeekdayMask.contains(mask: block.days, isoDayOfWeek: isoDay) else {
                    continue
                }
                let startMs = resolveLocalDateMinuteMs(date: startDate, minuteOfDay: block.startMin, timeZone: timeZone)
                let endMs: Int64
                if block.startMin < block.endMin {
                    endMs = resolveLocalDateMinuteMs(date: startDate, minuteOfDay: block.endMin, timeZone: timeZone)
                } else {
                    endMs = resolveLocalDateMinuteMs(
                        date: startDate.plusDays(1),
                        minuteOfDay: block.endMin,
                        timeZone: timeZone
                    )
                }
                if atMs >= startMs && atMs < endMs {
                    results.append(ActiveInterval(block: block, startMs: startMs, endMs: endMs))
                }
            }
        }
        return results
    }

    private static func resolveChainedHoldEndMs(
        blocks: [LocalRoutineBlock],
        timeZone: TimeZone,
        initialEndMs: Int64
    ) -> Int64 {
        var cursorMs = initialEndMs
        for _ in 0..<8 {
            let nextHolding = activeIntervals(blocks: blocks, timeZone: timeZone, atMs: cursorMs)
                .filter { $0.block.kind?.holdsAlerts == true }
            guard let maxEnd = nextHolding.map(\.endMs).max(), maxEnd > cursorMs else {
                return cursorMs
            }
            cursorMs = maxEnd
        }
        return cursorMs
    }

    public static func evaluate(schedule: LocalRoutineSchedule, nowMs: Int64) -> LocalRoutineEvaluation {
        let cleanTz = PeerTimezoneHint.normalizeTimezoneID(schedule.tz) ?? "UTC"
        let timeZone = TimeZone(identifier: cleanTz) ?? TimeZone(secondsFromGMT: 0)!
        if let ex = schedule.exception, nowMs < ex.expiresAtMs {
            switch ex.kind {
            case .pauseRoutine:
                return LocalRoutineEvaluation(
                    isAlertHolding: false,
                    activeKind: nil,
                    zone: ex.zone,
                    vibe: ex.vibe,
                    holdEndsAtMs: nil
                )
            case .aloneTime:
                let chained = resolveChainedHoldEndMs(
                    blocks: schedule.blocks,
                    timeZone: timeZone,
                    initialEndMs: ex.expiresAtMs
                )
                return LocalRoutineEvaluation(
                    isAlertHolding: true,
                    activeKind: .focus,
                    zone: ex.zone,
                    vibe: ex.vibe,
                    holdEndsAtMs: max(ex.expiresAtMs, chained)
                )
            case .zoneOverride:
                let base = evaluateBlocksOnly(blocks: schedule.blocks, timeZone: timeZone, nowMs: nowMs)
                return LocalRoutineEvaluation(
                    isAlertHolding: base.isAlertHolding,
                    activeKind: base.activeKind,
                    zone: ex.zone,
                    vibe: ex.vibe,
                    holdEndsAtMs: base.holdEndsAtMs
                )
            }
        }
        return evaluateBlocksOnly(blocks: schedule.blocks, timeZone: timeZone, nowMs: nowMs)
    }

    private static func evaluateBlocksOnly(
        blocks: [LocalRoutineBlock],
        timeZone: TimeZone,
        nowMs: Int64
    ) -> LocalRoutineEvaluation {
        let active = activeIntervals(blocks: blocks, timeZone: timeZone, atMs: nowMs)
        let holding = active.filter { $0.block.kind?.holdsAlerts == true }
        if let firstHolding = holding.first {
            let primary = holding.first { $0.block.kind == .downtime } ?? firstHolding
            let maxInitial = holding.map(\.endMs).max() ?? primary.endMs
            let holdEnd = resolveChainedHoldEndMs(blocks: blocks, timeZone: timeZone, initialEndMs: maxInitial)
            return LocalRoutineEvaluation(
                isAlertHolding: true,
                activeKind: primary.block.kind,
                zone: primary.block.zone,
                vibe: primary.block.vibe,
                holdEndsAtMs: holdEnd
            )
        }
        if let ambient = active.first {
            return LocalRoutineEvaluation(
                isAlertHolding: false,
                activeKind: ambient.block.kind,
                zone: ambient.block.zone,
                vibe: ambient.block.vibe,
                holdEndsAtMs: nil
            )
        }
        return LocalRoutineEvaluation(
            isAlertHolding: false,
            activeKind: nil,
            zone: .home,
            vibe: .relaxed,
            holdEndsAtMs: nil
        )
    }

    public static func nextOpenAtOrAfter(schedule: LocalRoutineSchedule, atMs: Int64) -> Int64 {
        let state = evaluate(schedule: schedule, nowMs: atMs)
        if state.isAlertHolding, let holdEnd = state.holdEndsAtMs {
            return max(atMs, holdEnd)
        }
        return atMs
    }

    public static func deriveRoutineHint(
        schedule: LocalRoutineSchedule,
        revision: Int64,
        trust: EtiquetteTrustContext
    ) -> PeerRoutineHint? {
        guard trust.canShareOrAcceptProfileHints, revision > 0 else { return nil }
        if !schedule.shareRoutineHint {
            return PeerRoutineHint.tombstone(revision: revision)
        }
        guard let cleanTz = PeerTimezoneHint.normalizeTimezoneID(schedule.tz) else { return nil }
        var windows: [RoutineHintWindow] = []
        for block in schedule.blocks {
            guard let kind = block.kind,
                block.isValidLocal,
                let (rStart, rEnd) = roundWindowTo30Min(startMin: block.startMin, endMin: block.endMin)
            else {
                continue
            }
            let candidate = RoutineHintWindow(kind: kind, days: block.days, startMin: rStart, endMin: rEnd)
            if candidate.isValidWire && !windows.contains(candidate) {
                windows.append(candidate)
                if windows.count == PeerRoutineHint.maxWindows {
                    break
                }
            }
        }
        return PeerRoutineHint(
            version: PeerRoutineHint.currentVersion,
            revision: revision,
            enabled: true,
            tz: cleanTz,
            windows: windows
        )
    }

    public static func deriveServerQuietWindow(
        schedule: LocalRoutineSchedule,
        nowMs: Int64
    ) -> ServerQuietWindow {
        guard schedule.serverQuietWindowEnabled,
            let cleanTz = PeerTimezoneHint.normalizeTimezoneID(schedule.tz),
            let timeZone = TimeZone(identifier: cleanTz)
        else {
            return ServerQuietWindow(enabled: false, blocksUtc: [])
        }
        let nowDate = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1000.0)
        let offsetMinutes = timeZone.secondsFromGMT(for: nowDate) / 60
        var blocks: [ServerQuietUtcBlock] = []
        for block in schedule.blocks {
            guard block.kind == .downtime, block.isValidLocal else { continue }
            let rawStartUtc = modDay(block.startMin - offsetMinutes)
            let rawEndUtc = modDay(block.endMin - offsetMinutes)
            let qStart = (rawStartUtc / serverQuietQuantumMin) * serverQuietQuantumMin
            let qEndRaw = ((rawEndUtc + serverQuietQuantumMin - 1) / serverQuietQuantumMin) * serverQuietQuantumMin
            let qEnd = modDay(qEndRaw)
            if qStart != qEnd {
                let entry = ServerQuietUtcBlock(startUtcMin: qStart, endUtcMin: qEnd)
                if !blocks.contains(entry) {
                    blocks.append(entry)
                }
            }
        }
        return ServerQuietWindow(enabled: !blocks.isEmpty, blocksUtc: blocks)
    }

    public static func applyTimezoneTravel(
        schedule: LocalRoutineSchedule,
        newTz: String,
        nowMs: Int64,
        previousRevision: Int64
    ) -> TimezoneTravelResult {
        let cleanNewTz = PeerTimezoneHint.normalizeTimezoneID(newTz) ?? schedule.tz
        let changed = cleanNewTz != schedule.tz
        let updated =
            changed
            ? LocalRoutineSchedule(
                tz: cleanNewTz,
                blocks: schedule.blocks,
                shareRoutineHint: schedule.shareRoutineHint,
                serverQuietWindowEnabled: schedule.serverQuietWindowEnabled,
                exception: schedule.exception
            )
            : schedule
        let nextRevision = changed ? max(nowMs, previousRevision + 1) : previousRevision
        let quietWindow = deriveServerQuietWindow(schedule: updated, nowMs: nowMs)
        return TimezoneTravelResult(
            updatedSchedule: updated,
            tzChanged: changed,
            revision: nextRevision,
            serverQuietWindow: quietWindow
        )
    }

    private static func modDay(_ minutes: Int) -> Int {
        let m = minutes % minutesPerDay
        return m < 0 ? m + minutesPerDay : m
    }

    private static func floorDiv(_ a: Int64, _ b: Int64) -> Int64 {
        let q = a / b
        let r = a % b
        return (r != 0 && ((r < 0) != (b < 0))) ? (q - 1) : q
    }
}
