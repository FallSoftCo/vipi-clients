import Foundation

/// Deterministic canonical JSON encoder/decoder for `QuotaPersistentState`, matching Kotlin `:core`
/// `CollabJsonValue.toCanonicalJson()` key ordering and strict integer/boolean typing byte-for-byte.
enum QuotaPersistentCodec {
    private static let hexDigits: [Character] = Array("0123456789abcdef")

    static func encode(_ state: QuotaPersistentState) -> String {
        let aggsJson = state.dailyAggregates.map(encodeAggregate).joined(separator: ",")
        let ringJson = encodeRingState(state.ringState)
        let backoffJson = encodeBackoff(state.trendBackoff)
        return "{\"dailyAggregates\":[\(aggsJson)],\"ringState\":\(ringJson),"
            + "\"trendBackoff\":\(backoffJson),\"version\":\(state.version)}"
    }

    static func decode(_ rawJson: String) -> QuotaPersistentStateDecodeResult {
        guard let data = rawJson.data(using: .utf8),
            let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else {
            return QuotaPersistentStateDecodeResult(state: nil, errorReason: "malformed_json")
        }
        guard let ver = jsonInt64(root["version"]) else {
            return QuotaPersistentStateDecodeResult(state: nil, errorReason: "missing_version")
        }
        if ver != Int64(ImmersionQuotaPolicy.schemaVersion) {
            return QuotaPersistentStateDecodeResult(state: nil, errorReason: "unsupported_version")
        }
        guard let ringObj = root["ringState"] as? [String: Any] else {
            return QuotaPersistentStateDecodeResult(state: nil, errorReason: "missing_ring_state")
        }
        guard let aggsArr = root["dailyAggregates"] as? [Any] else {
            return QuotaPersistentStateDecodeResult(
                state: nil,
                errorReason: "missing_daily_aggregates"
            )
        }
        guard let backoffObj = root["trendBackoff"] as? [String: Any] else {
            return QuotaPersistentStateDecodeResult(
                state: nil,
                errorReason: "missing_trend_backoff"
            )
        }
        guard let ringState = decodeRingState(ringObj) else {
            return QuotaPersistentStateDecodeResult(state: nil, errorReason: "invalid_ring_state")
        }
        guard let aggs = decodeAggregates(aggsArr) else {
            return QuotaPersistentStateDecodeResult(
                state: nil,
                errorReason: "invalid_daily_aggregates"
            )
        }
        guard let backoff = decodeBackoff(backoffObj) else {
            return QuotaPersistentStateDecodeResult(
                state: nil,
                errorReason: "invalid_trend_backoff"
            )
        }
        let decoded = QuotaPersistentState(
            version: Int(ver),
            ringState: ringState,
            dailyAggregates: aggs,
            trendBackoff: backoff
        )
        return QuotaPersistentStateDecodeResult(state: decoded, errorReason: nil)
    }

    private static func encodeRingState(_ r: QuotaRingBufferState) -> String {
        let entriesJson = r.entries.map { e in
            "{\"immersedAtMs\":\(e.immersedAtMs),\"itemId\":\(escapeJson(e.itemId)),"
                + "\"surface\":\(escapeJson(e.surface.rawValue))}"
        }.joined(separator: ",")
        let tappedJson = r.lastTappedPausedItemId.map(escapeJson) ?? "null"
        let backlogJson = r.pausedBacklogItemIds.map(escapeJson).joined(separator: ",")
        let dismissed = r.checkoutDismissedInPauseWave ? "true" : "false"
        return "{\"checkoutDismissedInPauseWave\":\(dismissed),\"entries\":[\(entriesJson)],"
            + "\"lastObservedServerMs\":\(r.lastObservedServerMs),"
            + "\"lastTappedPausedItemId\":\(tappedJson),"
            + "\"pausedBacklogItemIds\":[\(backlogJson)]}"
    }

    private static func encodeAggregate(_ d: DailyImmersionAggregate) -> String {
        "{\"audioTapCount\":\(d.audioTapCount),\"dayIndex\":\(d.dayIndex),"
            + "\"distinctSurfaceCount\":\(d.distinctSurfaceCount),"
            + "\"holdRevealCount\":\(d.holdRevealCount),"
            + "\"immersedCount\":\(d.immersedCount),"
            + "\"ocrOrBrowserCount\":\(d.ocrOrBrowserCount),"
            + "\"scriptOrDepthToggleCount\":\(d.scriptOrDepthToggleCount)}"
    }

    private static func encodeBackoff(_ b: TrendBackoffState) -> String {
        let cooldown = b.cooldownUntilMs.map(String.init) ?? "null"
        let lastAt = b.lastPromptShownAtMs.map(String.init) ?? "null"
        let lastSess = b.lastPromptShownSessionId.map(escapeJson) ?? "null"
        let perm = b.permanentlySilenced ? "true" : "false"
        return "{\"cooldownUntilMs\":\(cooldown),\"dismissalCount\":\(b.dismissalCount),"
            + "\"lastPromptShownAtMs\":\(lastAt),\"lastPromptShownSessionId\":\(lastSess),"
            + "\"permanentlySilenced\":\(perm),\"stage\":\(escapeJson(b.stage.rawValue))}"
    }

    private static func decodeRingState(_ dict: [String: Any]) -> QuotaRingBufferState? {
        guard let rawEntries = dict["entries"] as? [Any],
            let serverMs = jsonInt64(dict["lastObservedServerMs"]),
            let rawBacklog = dict["pausedBacklogItemIds"] as? [Any],
            let dismissed = jsonBool(dict["checkoutDismissedInPauseWave"])
        else { return nil }
        var entries: [QuotaRingEntry] = []
        entries.reserveCapacity(rawEntries.count)
        for item in rawEntries {
            guard let m = item as? [String: Any],
                let id = m["itemId"] as? String,
                let surfRaw = m["surface"] as? String,
                let surf = ImmersionCountableSurface.fromWireName(surfRaw),
                let atMs = jsonInt64(m["immersedAtMs"])
            else { return nil }
            entries.append(QuotaRingEntry(itemId: id, surface: surf, immersedAtMs: atMs))
        }
        var backlog: [String] = []
        backlog.reserveCapacity(rawBacklog.count)
        for rawId in rawBacklog {
            guard let s = rawId as? String else { return nil }
            backlog.append(s)
        }
        let tapped: String?
        if dict["lastTappedPausedItemId"] == nil || dict["lastTappedPausedItemId"] is NSNull {
            tapped = nil
        } else if let s = dict["lastTappedPausedItemId"] as? String {
            tapped = s
        } else {
            return nil
        }
        return QuotaRingBufferState(
            entries: entries,
            lastObservedServerMs: serverMs,
            pausedBacklogItemIds: backlog,
            lastTappedPausedItemId: tapped,
            checkoutDismissedInPauseWave: dismissed
        )
    }

    private static func decodeAggregates(_ items: [Any]) -> [DailyImmersionAggregate]? {
        var out: [DailyImmersionAggregate] = []
        out.reserveCapacity(items.count)
        for raw in items {
            guard let m = raw as? [String: Any],
                let day = jsonInt64(m["dayIndex"]),
                let imm = jsonInt64(m["immersedCount"]),
                let aud = jsonInt64(m["audioTapCount"]),
                let hold = jsonInt64(m["holdRevealCount"]),
                let scr = jsonInt64(m["scriptOrDepthToggleCount"]),
                let ocr = jsonInt64(m["ocrOrBrowserCount"]),
                let dist = jsonInt64(m["distinctSurfaceCount"])
            else { return nil }
            out.append(
                DailyImmersionAggregate(
                    dayIndex: day,
                    immersedCount: Int(imm),
                    audioTapCount: Int(aud),
                    holdRevealCount: Int(hold),
                    scriptOrDepthToggleCount: Int(scr),
                    ocrOrBrowserCount: Int(ocr),
                    distinctSurfaceCount: Int(dist)
                )
            )
        }
        return out
    }

    private static func decodeBackoff(_ dict: [String: Any]) -> TrendBackoffState? {
        guard let stageRaw = dict["stage"] as? String,
            let stage = TrendBackoffStage.fromWireName(stageRaw),
            let count = jsonInt64(dict["dismissalCount"]),
            let perm = jsonBool(dict["permanentlySilenced"]),
            let cooldown = optInt64Field(dict, "cooldownUntilMs"),
            let lastAt = optInt64Field(dict, "lastPromptShownAtMs")
        else { return nil }
        let lastSess: String?
        if dict["lastPromptShownSessionId"] == nil || dict["lastPromptShownSessionId"] is NSNull {
            lastSess = nil
        } else if let s = dict["lastPromptShownSessionId"] as? String {
            lastSess = s
        } else {
            return nil
        }
        return TrendBackoffState(
            stage: stage,
            dismissalCount: Int(count),
            cooldownUntilMs: cooldown.value,
            permanentlySilenced: perm,
            lastPromptShownAtMs: lastAt.value,
            lastPromptShownSessionId: lastSess
        )
    }

    private struct BoxedOptInt64 {
        let value: Int64?
    }

    private static func optInt64Field(_ dict: [String: Any], _ key: String) -> BoxedOptInt64? {
        guard let raw = dict[key], !(raw is NSNull) else { return BoxedOptInt64(value: nil) }
        guard let parsed = jsonInt64(raw) else { return nil }
        return BoxedOptInt64(value: parsed)
    }

    private static func escapeJson(_ text: String) -> String {
        var out = "\""
        out.reserveCapacity(text.count + 2)
        for scalar in text.unicodeScalars {
            switch scalar.value {
            case 0x22: out.append("\\\"")
            case 0x5C: out.append("\\\\")
            case 0x08: out.append("\\b")
            case 0x0C: out.append("\\f")
            case 0x0A: out.append("\\n")
            case 0x0D: out.append("\\r")
            case 0x09: out.append("\\t")
            case 0x00...0x1F:
                let v = Int(scalar.value)
                out.append("\\u00")
                out.append(hexDigits[(v >> 4) & 0x0F])
                out.append(hexDigits[v & 0x0F])
            default:
                out.unicodeScalars.append(scalar)
            }
        }
        out.append("\"")
        return out
    }

    private static func jsonBool(_ raw: Any?) -> Bool? {
        guard let num = raw as? NSNumber, type(of: num) == type(of: NSNumber(value: true)) else {
            return nil
        }
        return num.boolValue
    }

    private static func jsonInt64(_ raw: Any?) -> Int64? {
        guard let num = raw as? NSNumber, type(of: num) != type(of: NSNumber(value: true)) else {
            return nil
        }
        let d = num.doubleValue
        guard d.isFinite, d.rounded(.towardZero) == d,
            d >= Double(Int64.min), d < Double(Int64.max)
        else { return nil }
        return num.int64Value
    }
}
