import Foundation

/// Wire mode under `ChatPayload.etiquette.mode`.
public enum EtiquetteMode: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case standard = "standard"
    case silent = "silent"
    case `defer` = "defer"
    case urgentKnock = "urgent_knock"
    case holdBurst = "hold_burst"
    case digest = "digest"
}

/// Named receiver-local bucket under `ChatPayload.etiquette.bucket`.
public enum EtiquetteBucket: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case nextOpen = "next_open"
    case midMorning = "mid_morning"
    case lunch = "lunch"
    case afterWork = "after_work"
    case evening = "evening"
    case tomorrowMorning = "tomorrow_morning"
    case custom = "custom"

    public var fixedDefaultMin: Int? {
        switch self {
        case .nextOpen, .custom:
            return nil
        case .midMorning:
            return 570
        case .lunch:
            return 750
        case .afterWork:
            return 1080
        case .evening:
            return 1200
        case .tomorrowMorning:
            return 540
        }
    }
}

/// Fault-tolerant decode result pairing validated `payload` with `effectiveMode`.
public struct DecodedEtiquetteResult: Equatable, Hashable, Sendable {
    public let payload: EtiquettePayload?
    public let effectiveMode: EtiquetteMode

    public init(payload: EtiquettePayload?, effectiveMode: EtiquetteMode) {
        self.payload = payload
        self.effectiveMode = effectiveMode
    }
}

/// Validated E2EE `ChatPayload.etiquette` model (`required_chat_features_version == 0` always).
public struct EtiquettePayload: Codable, Equatable, Hashable, Sendable {
    public static let fieldName = "etiquette"
    public static let currentVersion = 1
    public static let requiredChatFeaturesVersionValue = 0
    public static let minCustomLeadMs: Int64 = 300_000
    public static let maxDeferHorizonMs: Int64 = 172_800_000
    public static let minBurstHoldSec = 90
    public static let maxBurstHoldSec = 180
    public static let defaultBurstHoldSec = 90
    public static let maxBurstCapMs: Int64 = 180_000

    public let version: Int
    public let mode: EtiquetteMode
    public let bucket: EtiquetteBucket?
    public let deliverAlertAtMs: Int64?
    public let targetTz: String?
    public let burstGroupId: String?
    public let burstHoldSec: Int?
    public let note: String?

    public var requiredChatFeaturesVersion: Int {
        Self.requiredChatFeaturesVersionValue
    }

    public init(
        version: Int = EtiquettePayload.currentVersion,
        mode: EtiquetteMode,
        bucket: EtiquetteBucket? = nil,
        deliverAlertAtMs: Int64? = nil,
        targetTz: String? = nil,
        burstGroupId: String? = nil,
        burstHoldSec: Int? = nil,
        note: String? = nil
    ) {
        self.version = version
        self.mode = mode
        self.bucket = bucket
        self.deliverAlertAtMs = deliverAlertAtMs
        self.targetTz = targetTz
        self.burstGroupId = burstGroupId
        self.burstHoldSec = burstHoldSec
        self.note = note
    }

    private enum CodingKeys: String, CodingKey {
        case version
        case mode
        case bucket
        case deliverAlertAtMs = "deliver_alert_at_ms"
        case targetTz = "target_tz"
        case burstGroupId = "burst_group_id"
        case burstHoldSec = "burst_hold_sec"
        case note
    }

    public func clamped(createdAtMs: Int64) -> EtiquettePayload {
        let clampedDeliver = deliverAlertAtMs.map {
            min(max($0, createdAtMs), createdAtMs + Self.maxDeferHorizonMs)
        }
        let cleanTz = PeerTimezoneHint.normalizeTimezoneID(targetTz)
        let cleanBurst = Self.canonicalUuidString(burstGroupId)
        let clampedBurstSec = burstHoldSec.map {
            min(max($0, Self.minBurstHoldSec), Self.maxBurstHoldSec)
        }
        return EtiquettePayload(
            version: version,
            mode: mode,
            bucket: bucket,
            deliverAlertAtMs: clampedDeliver,
            targetTz: cleanTz,
            burstGroupId: cleanBurst,
            burstHoldSec: clampedBurstSec,
            note: nil
        )
    }

    public var canonicalJSONString: String {
        CollabJsonValue.object([
            "version": .int(Int64(version)),
            "mode": .string(mode.rawValue),
            "bucket": bucket.map { .string($0.rawValue) } ?? .null,
            "deliver_alert_at_ms": deliverAlertAtMs.map(CollabJsonValue.int) ?? .null,
            "target_tz": targetTz.map(CollabJsonValue.string) ?? .null,
            "burst_group_id": burstGroupId.map(CollabJsonValue.string) ?? .null,
            "burst_hold_sec": burstHoldSec.map { .int(Int64($0)) } ?? .null,
            "note": .null
        ]).canonicalJSONString
    }

    public static func fallbackMode(transportSilent: Bool) -> EtiquetteMode {
        transportSilent ? .silent : .standard
    }

    private static func canonicalUuidString(_ raw: String?) -> String? {
        guard let raw, raw.count == 36, let parsed = UUID(uuidString: raw) else {
            return nil
        }
        let lower = parsed.uuidString.lowercased()
        return raw.lowercased() == lower ? lower : nil
    }

    public static func decodeWire(
        json: String,
        createdAtMs: Int64,
        transportSilent: Bool
    ) -> DecodedEtiquetteResult {
        let fallback = fallbackMode(transportSilent: transportSilent)
        guard let root = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(json.utf8)),
            let obj = root.objectValue,
            let version = obj["version"]?.intValue,
            version == Int64(currentVersion),
            let rawMode = obj["mode"]?.stringValue
        else {
            return DecodedEtiquetteResult(payload: nil, effectiveMode: fallback)
        }

        let mode = EtiquetteMode(rawValue: rawMode) ?? fallback
        guard let bucket = decodeOptionalBucket(obj["bucket"]),
            let rawDeliver = decodeOptionalInt64(obj["deliver_alert_at_ms"]),
            let rawTz = decodeOptionalString(obj["target_tz"]),
            let rawBurstId = decodeOptionalBurstUuid(obj["burst_group_id"]),
            let rawBurstSec = decodeOptionalBurstSec(obj["burst_hold_sec"])
        else {
            return DecodedEtiquetteResult(payload: nil, effectiveMode: fallback)
        }

        if mode == .defer && rawDeliver == nil && bucket == nil {
            return DecodedEtiquetteResult(payload: nil, effectiveMode: fallback)
        }
        if mode == .holdBurst && (rawBurstId == nil || rawBurstSec == nil) {
            return DecodedEtiquetteResult(payload: nil, effectiveMode: fallback)
        }

        let normalized = EtiquettePayload(
            version: currentVersion,
            mode: mode,
            bucket: bucket,
            deliverAlertAtMs: rawDeliver,
            targetTz: rawTz,
            burstGroupId: rawBurstId,
            burstHoldSec: rawBurstSec,
            note: nil
        ).clamped(createdAtMs: createdAtMs)
        return DecodedEtiquetteResult(payload: normalized, effectiveMode: normalized.mode)
    }

    private static func decodeOptionalBucket(_ val: CollabJsonValue?) -> EtiquetteBucket?? {
        guard let val, val != .null else { return .some(nil) }
        guard let str = val.stringValue else { return nil }
        return .some(EtiquetteBucket(rawValue: str))
    }

    private static func decodeOptionalInt64(_ val: CollabJsonValue?) -> Int64?? {
        guard let val, val != .null else { return .some(nil) }
        guard let num = val.intValue else { return nil }
        return .some(num)
    }

    private static func decodeOptionalString(_ val: CollabJsonValue?) -> String?? {
        guard let val, val != .null else { return .some(nil) }
        guard let str = val.stringValue else { return nil }
        return .some(str)
    }

    private static func decodeOptionalBurstUuid(_ val: CollabJsonValue?) -> String?? {
        guard let val, val != .null else { return .some(nil) }
        guard let str = val.stringValue, let clean = canonicalUuidString(str) else { return nil }
        return .some(clean)
    }

    private static func decodeOptionalBurstSec(_ val: CollabJsonValue?) -> Int?? {
        guard let val, val != .null else { return .some(nil) }
        guard let num = val.intValue,
            (minBurstHoldSec...maxBurstHoldSec).contains(Int(num))
        else {
            return nil
        }
        return .some(Int(num))
    }
}

/// Validation result for `"Pick a time…"` (`[+5m, +48h]`).
public struct CustomPickTimeValidation: Equatable, Hashable, Sendable {
    public let isValid: Bool
    public let clampedMs: Int64?
    public let errorCode: String?

    public init(isValid: Bool, clampedMs: Int64?, errorCode: String?) {
        self.isValid = isValid
        self.clampedMs = clampedMs
        self.errorCode = errorCode
    }
}

/// Row kind inside the 5-row long-press Send Etiquette sheet.
public enum EtiquetteSheetRowKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case silentNow = "silent_now"
    case nextOpen = "next_open"
    case midMorning = "mid_morning"
    case lunch = "lunch"
    case afterWork = "after_work"
    case evening = "evening"
    case tomorrowMorning = "tomorrow_morning"
    case pickATime = "pick_a_time"
}

/// Single row descriptor for the 5-row Etiquette sheet.
public struct EtiquetteSheetRow: Equatable, Hashable, Sendable {
    public let kind: EtiquetteSheetRowKind
    public let deliverAlertAtMs: Int64?
    public let targetTz: String?

    public init(kind: EtiquetteSheetRowKind, deliverAlertAtMs: Int64?, targetTz: String?) {
        self.kind = kind
        self.deliverAlertAtMs = deliverAlertAtMs
        self.targetTz = targetTz
    }
}

/// Resolved bucket timestamp + target IANA timezone.
public struct ResolvedEtiquetteSlot: Equatable, Hashable, Sendable {
    public let bucket: EtiquetteBucket
    public let deliverAlertAtMs: Int64
    public let targetTz: String

    public init(bucket: EtiquetteBucket, deliverAlertAtMs: Int64, targetTz: String) {
        self.bucket = bucket
        self.deliverAlertAtMs = deliverAlertAtMs
        self.targetTz = targetTz
    }
}

/// Group member input for Groups v2 per-member local-TZ bucket resolution.
public struct GroupEtiquetteMemberInput: Equatable, Hashable, Sendable {
    public let memberId: String
    public let tz: String
    public let routineHint: PeerRoutineHint?

    public init(memberId: String, tz: String, routineHint: PeerRoutineHint? = nil) {
        self.memberId = memberId
        self.tz = tz
        self.routineHint = routineHint
    }
}

/// Per-member resolved delivery & coarse 30-min UTC wake bucket for Groups v2.
public struct GroupEtiquetteMemberResolution: Equatable, Hashable, Sendable {
    public let memberId: String
    public let deliverAlertAtMs: Int64
    public let wakeBucketUtcMs: Int64

    public init(memberId: String, deliverAlertAtMs: Int64, wakeBucketUtcMs: Int64) {
        self.memberId = memberId
        self.deliverAlertAtMs = deliverAlertAtMs
        self.wakeBucketUtcMs = wakeBucketUtcMs
    }
}

/// Evolved composer Whisper Pill state (1:1 trusted peer in routine hold or `>= 2h` quiet hours).
public struct WhisperPillEvaluation: Equatable, Hashable, Sendable {
    public let isVisible: Bool
    public let reason: String?
    public let holdUntilMs: Int64?
    public let localizedClockLabel: String?

    public init(
        isVisible: Bool,
        reason: String?,
        holdUntilMs: Int64?,
        localizedClockLabel: String?
    ) {
        self.isVisible = isVisible
        self.reason = reason
        self.holdUntilMs = holdUntilMs
        self.localizedClockLabel = localizedClockLabel
    }
}

/// Resolves named buckets, 5-row composer menus, Whisper Pill state, and Groups v2 slots.
public enum EtiquetteSlotResolver: Sendable {
    private static let defaultMorningOpenMin = 540
    private static let timezoneQuietEndMin = 420

    public static func validateCustomPickTime(nowMs: Int64, pickedMs: Int64) -> CustomPickTimeValidation {
        if pickedMs < nowMs + EtiquettePayload.minCustomLeadMs {
            return CustomPickTimeValidation(isValid: false, clampedMs: nil, errorCode: "too_soon")
        }
        if pickedMs > nowMs + EtiquettePayload.maxDeferHorizonMs {
            return CustomPickTimeValidation(isValid: false, clampedMs: nil, errorCode: "exceeds_max_horizon")
        }
        return CustomPickTimeValidation(isValid: true, clampedMs: pickedMs, errorCode: nil)
    }

    public static func resolveBucket(
        bucket: EtiquetteBucket,
        nowMs: Int64,
        senderTz: String,
        peerRoutineHint: PeerRoutineHint? = nil,
        peerTimezoneId: String? = nil
    ) -> ResolvedEtiquetteSlot {
        precondition(bucket != .custom, "Use validateCustomPickTime for .custom bucket")
        let activeHint: PeerRoutineHint? = {
            guard let valid = peerRoutineHint?.validated(), valid.enabled, valid.tz != nil else {
                return nil
            }
            return valid
        }()
        let cleanPeerTz = PeerTimezoneHint.normalizeTimezoneID(peerTimezoneId)
        let cleanSenderTz = PeerTimezoneHint.normalizeTimezoneID(senderTz) ?? "UTC"
        let effectiveTz = activeHint?.tz ?? cleanPeerTz ?? cleanSenderTz
        let timeZone = TimeZone(identifier: effectiveTz) ?? TimeZone(secondsFromGMT: 0)!

        let resolvedMs: Int64
        switch bucket {
        case .nextOpen:
            resolvedMs = resolveNextOpenMs(
                nowMs: nowMs,
                timeZone: timeZone,
                activeHint: activeHint,
                hasPeerTz: cleanPeerTz != nil
            )
        case .tomorrowMorning:
            resolvedMs = resolveTomorrowMorningMs(nowMs: nowMs, timeZone: timeZone)
        case .midMorning, .lunch, .afterWork, .evening:
            resolvedMs = resolveNamedDailyBucketMs(
                bucket: bucket,
                nowMs: nowMs,
                timeZone: timeZone,
                activeHint: activeHint
            )
        case .custom:
            resolvedMs = nowMs + EtiquettePayload.minCustomLeadMs
        }
        let clamped = min(max(resolvedMs, nowMs), nowMs + EtiquettePayload.maxDeferHorizonMs)
        return ResolvedEtiquetteSlot(bucket: bucket, deliverAlertAtMs: clamped, targetTz: effectiveTz)
    }

    private static func hintToSchedule(_ hint: PeerRoutineHint, tz: String) -> LocalRoutineSchedule {
        let blocks = hint.windows.enumerated().map { idx, w in
            LocalRoutineBlock(
                id: "hint-\(idx)",
                kind: w.kind,
                zone: w.kind == .downtime ? .sleeping : .work,
                vibe: .quiet,
                days: w.days,
                startMin: w.startMin,
                endMin: w.endMin
            )
        }
        return LocalRoutineSchedule(tz: tz, blocks: blocks)
    }

    private static func resolveNextOpenMs(
        nowMs: Int64,
        timeZone: TimeZone,
        activeHint: PeerRoutineHint?,
        hasPeerTz: Bool
    ) -> Int64 {
        if let activeHint, let hintTz = activeHint.tz {
            let schedule = hintToSchedule(activeHint, tz: hintTz)
            let eval = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
            if eval.isAlertHolding, let holdEnd = eval.holdEndsAtMs, holdEnd > nowMs {
                return holdEnd
            }
            let hasDowntime = activeHint.windows.contains { $0.kind == .downtime }
            let localHour = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).hour
            if !hasDowntime && PeerLocalTimePolicy.isQuietHour(localHour) {
                return nextOccurrenceAfter(nowMs: nowMs, timeZone: timeZone, minuteOfDay: timezoneQuietEndMin)
            }
            return nextOccurrenceAfter(nowMs: nowMs, timeZone: timeZone, minuteOfDay: defaultMorningOpenMin)
        }
        if hasPeerTz {
            let localHour = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).hour
            if PeerLocalTimePolicy.isQuietHour(localHour) {
                return nextOccurrenceAfter(nowMs: nowMs, timeZone: timeZone, minuteOfDay: timezoneQuietEndMin)
            }
        }
        return nextOccurrenceAfter(nowMs: nowMs, timeZone: timeZone, minuteOfDay: defaultMorningOpenMin)
    }

    private static func resolveTomorrowMorningMs(nowMs: Int64, timeZone: TimeZone) -> Int64 {
        let tomorrow = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).date.plusDays(1)
        let candidate = LocalRoutineEngine.resolveLocalDateMinuteMs(
            date: tomorrow,
            minuteOfDay: defaultMorningOpenMin,
            timeZone: timeZone
        )
        if candidate > nowMs {
            return candidate
        }
        return LocalRoutineEngine.resolveLocalDateMinuteMs(
            date: tomorrow.plusDays(1),
            minuteOfDay: defaultMorningOpenMin,
            timeZone: timeZone
        )
    }

    private static func minuteForBucketOnDay(
        bucket: EtiquetteBucket,
        isoDay: Int,
        activeHint: PeerRoutineHint?
    ) -> Int {
        let matchKind: RoutineWindowKind? = {
            switch bucket {
            case .lunch: return .lunch
            case .afterWork: return .afterWork
            default: return nil
            }
        }()
        if let matchKind, let activeHint {
            if let win = activeHint.windows.first(where: {
                $0.kind == matchKind && WeekdayMask.contains(mask: $0.days, isoDayOfWeek: isoDay)
            }) {
                return min(max(win.startMin, 0), 1439)
            }
        }
        return bucket.fixedDefaultMin ?? defaultMorningOpenMin
    }

    private static func resolveNamedDailyBucketMs(
        bucket: EtiquetteBucket,
        nowMs: Int64,
        timeZone: TimeZone,
        activeHint: PeerRoutineHint?
    ) -> Int64 {
        let today = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).date
        for offset in 0...2 {
            let date = today.plusDays(offset)
            let minute = minuteForBucketOnDay(bucket: bucket, isoDay: date.isoDayOfWeek, activeHint: activeHint)
            let candidate = LocalRoutineEngine.resolveLocalDateMinuteMs(
                date: date,
                minuteOfDay: minute,
                timeZone: timeZone
            )
            if candidate > nowMs {
                return candidate
            }
        }
        return nowMs + EtiquettePayload.minCustomLeadMs
    }

    private static func nextOccurrenceAfter(
        nowMs: Int64,
        timeZone: TimeZone,
        minuteOfDay: Int
    ) -> Int64 {
        let today = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).date
        for offset in 0...2 {
            let candidate = LocalRoutineEngine.resolveLocalDateMinuteMs(
                date: today.plusDays(offset),
                minuteOfDay: minuteOfDay,
                timeZone: timeZone
            )
            if candidate > nowMs {
                return candidate
            }
        }
        return nowMs + EtiquettePayload.minCustomLeadMs
    }

    public static func buildComposerSheetRows(
        nowMs: Int64,
        senderTz: String,
        peerRoutineHint: PeerRoutineHint? = nil,
        peerTimezoneId: String? = nil
    ) -> [EtiquetteSheetRow] {
        let nextOpen = resolveBucket(
            bucket: .nextOpen,
            nowMs: nowMs,
            senderTz: senderTz,
            peerRoutineHint: peerRoutineHint,
            peerTimezoneId: peerTimezoneId
        )
        let targetTz = nextOpen.targetTz
        let timeZone = TimeZone(identifier: targetTz) ?? TimeZone(secondsFromGMT: 0)!
        let activeHint: PeerRoutineHint? = {
            guard let valid = peerRoutineHint?.validated(), valid.enabled, valid.tz != nil else {
                return nil
            }
            return valid
        }()
        let today = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: timeZone).date
        let tomorrow = today.plusDays(1)
        let minEligible = nowMs + EtiquettePayload.minCustomLeadMs
        let maxEligible = nowMs + EtiquettePayload.maxDeferHorizonMs

        let candidates = buildNamedCandidates(
            today: today,
            tomorrow: tomorrow,
            timeZone: timeZone,
            activeHint: activeHint
        )

        var picked: [EtiquetteSheetRow] = []
        var usedTimestamps: Set<Int64> = [nextOpen.deliverAlertAtMs]
        for (kind, ts) in candidates {
            if ts >= minEligible && ts <= maxEligible && usedTimestamps.insert(ts).inserted {
                picked.append(EtiquetteSheetRow(kind: kind, deliverAlertAtMs: ts, targetTz: targetTz))
                if picked.count == 2 {
                    break
                }
            }
        }

        var rows: [EtiquetteSheetRow] = [
            EtiquetteSheetRow(kind: .silentNow, deliverAlertAtMs: nil, targetTz: nil),
            EtiquetteSheetRow(kind: .nextOpen, deliverAlertAtMs: nextOpen.deliverAlertAtMs, targetTz: targetTz)
        ]
        rows.append(contentsOf: picked)
        rows.append(EtiquetteSheetRow(kind: .pickATime, deliverAlertAtMs: nil, targetTz: targetTz))
        return rows
    }

    private static func buildNamedCandidates(
        today: EtiquetteCivilDate,
        tomorrow: EtiquetteCivilDate,
        timeZone: TimeZone,
        activeHint: PeerRoutineHint?
    ) -> [(EtiquetteSheetRowKind, Int64)] {
        func slot(_ date: EtiquetteCivilDate, _ bucket: EtiquetteBucket) -> Int64 {
            let minOfDay = minuteForBucketOnDay(bucket: bucket, isoDay: date.isoDayOfWeek, activeHint: activeHint)
            return LocalRoutineEngine.resolveLocalDateMinuteMs(date: date, minuteOfDay: minOfDay, timeZone: timeZone)
        }
        let tomorrow9am = LocalRoutineEngine.resolveLocalDateMinuteMs(
            date: tomorrow,
            minuteOfDay: defaultMorningOpenMin,
            timeZone: timeZone
        )
        return [
            (.midMorning, slot(today, .midMorning)),
            (.lunch, slot(today, .lunch)),
            (.afterWork, slot(today, .afterWork)),
            (.evening, slot(today, .evening)),
            (.tomorrowMorning, tomorrow9am),
            (.midMorning, slot(tomorrow, .midMorning)),
            (.lunch, slot(tomorrow, .lunch)),
            (.afterWork, slot(tomorrow, .afterWork))
        ]
    }

    public static func resolveGroupV2Members(
        bucket: EtiquetteBucket,
        createdAtMs: Int64,
        members: [GroupEtiquetteMemberInput]
    ) -> [GroupEtiquetteMemberResolution] {
        members.map { member in
            let cleanTz = PeerTimezoneHint.normalizeTimezoneID(member.tz) ?? "UTC"
            let slot = resolveBucket(
                bucket: bucket,
                nowMs: createdAtMs,
                senderTz: cleanTz,
                peerRoutineHint: member.routineHint,
                peerTimezoneId: cleanTz
            )
            let wakeBucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(
                targetMs: slot.deliverAlertAtMs,
                createdAtMs: createdAtMs
            )
            return GroupEtiquetteMemberResolution(
                memberId: member.memberId,
                deliverAlertAtMs: slot.deliverAlertAtMs,
                wakeBucketUtcMs: wakeBucket
            )
        }
    }

    public static func evaluateWhisperPill(
        nowMs: Int64,
        senderTz: String,
        peerName: String,
        localeIdentifier: String,
        peerRoutineHint: PeerRoutineHint?,
        peerTimezoneId: String?,
        trust: EtiquetteTrustContext
    ) -> WhisperPillEvaluation {
        guard trust.canShareOrAcceptProfileHints else {
            return WhisperPillEvaluation(isVisible: false, reason: nil, holdUntilMs: nil, localizedClockLabel: nil)
        }
        let cleanSenderTz = PeerTimezoneHint.normalizeTimezoneID(senderTz) ?? "UTC"
        let senderZone = TimeZone(identifier: cleanSenderTz) ?? TimeZone(secondsFromGMT: 0)!

        if let valid = peerRoutineHint?.validated(),
            valid.enabled,
            let hintTz = valid.tz,
            let peerZone = TimeZone(identifier: hintTz)
        {
            let eval = LocalRoutineEngine.evaluate(
                schedule: hintToSchedule(valid, tz: hintTz),
                nowMs: nowMs
            )
            if eval.isAlertHolding, let holdEnd = eval.holdEndsAtMs, holdEnd > nowMs {
                let clockParts = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: peerZone)
                let clock = String(format: "%02d:%02d", clockParts.hour, clockParts.minute)
                let label = PeerLocalTimeSnapshot.formatWhisperLabel(
                    formattedClock: clock,
                    peerName: peerName,
                    localeIdentifier: localeIdentifier
                )
                let reason = eval.activeKind == .downtime ? "peer_routine_downtime" : "peer_routine_focus"
                return WhisperPillEvaluation(
                    isVisible: true,
                    reason: reason,
                    holdUntilMs: holdEnd,
                    localizedClockLabel: label
                )
            }
        }

        if let cleanPeerTz = PeerTimezoneHint.normalizeTimezoneID(peerTimezoneId) {
            let nowDate = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1000.0)
            let locale = Locale(identifier: localeIdentifier.replacingOccurrences(of: "_", with: "-"))
            if let snapshot = PeerLocalTimePolicy.evaluate(
                peerTimeZoneID: cleanPeerTz,
                localTimeZone: senderZone,
                now: nowDate,
                locale: locale
            ),
                snapshot.isQuietHours
            {
                let holdUntil = resolveBucket(
                    bucket: .nextOpen,
                    nowMs: nowMs,
                    senderTz: cleanSenderTz,
                    peerRoutineHint: nil,
                    peerTimezoneId: cleanPeerTz
                ).deliverAlertAtMs
                return WhisperPillEvaluation(
                    isVisible: true,
                    reason: "peer_timezone_quiet_hours",
                    holdUntilMs: holdUntil,
                    localizedClockLabel: snapshot.whisperLabel(peerName: peerName)
                )
            }
        }

        return WhisperPillEvaluation(isVisible: false, reason: nil, holdUntilMs: nil, localizedClockLabel: nil)
    }
}
