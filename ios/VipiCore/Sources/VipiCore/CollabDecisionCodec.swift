import Foundation

// MARK: - 4. Group / Chat Decision Pin (`kind = "decision"`)

public struct DecisionViewModel: Identifiable, Equatable, Hashable, Sendable {
    public var id: String { decisionID }
    public let decisionID: String
    public let title: String
    public let summary: String
    public let eventDateMs: Int64?
    public let sourceMsgID: String?
    public let archived: Bool
    public let updatedAtMs: Int64

    /// Auto-hides once `event_date_ms + 6h < now` or `archived == true`.
    public func isActive(nowMs: Int64) -> Bool {
        if archived { return false }
        if let eventDateMs {
            let (deadline, overflow) = eventDateMs.addingReportingOverflow(DecisionCollabCodec.expiryGraceMs)
            if overflow { return true }
            return deadline >= nowMs
        }
        return true
    }

    public func bannerText(timeZone: TimeZone = .current, locale: Locale = .current) -> String {
        if let eventDateMs {
            let formatted = AvailabilityTimeFormatter.projectedCompact(
                startMs: eventDateMs, timeZone: timeZone, locale: locale)
            return "\(summary) · \(formatted)"
        }
        return summary
    }
}

public enum DecisionCollabCodec: Sendable {
    public static let expiryGraceMs: Int64 = 6 * 60 * 60 * 1000
    /// Upper sanity bound on decision event timestamps (`2100-01-01T00:00:00Z`).
    public static let maxEventDateMs: Int64 = 4_102_444_800_000
    public static let maxSummaryLength = 180

    public static func makeCreatePayload(
        decisionID: UUID = UUID(),
        title: String? = nil,
        summary: String,
        eventDateMs: Int64? = nil,
        sourceMsgID: String? = nil,
        actorID: UUID,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: actorKey).rawValue
        let cleanSummary = CollabTextSanitizer.clean(summary, maxLength: maxSummaryLength)
        let finalSummary = cleanSummary.isEmpty ? "Decision" : cleanSummary
        let cleanTitle = CollabTextSanitizer.clean(title ?? finalSummary, maxLength: 120)
        let finalTitle = cleanTitle.isEmpty ? finalSummary : cleanTitle

        var fields: [String: CollabRegister] = [
            "summary": CollabRegister(v: .string(finalSummary), hlc: hlc),
            "archived": CollabRegister(v: .bool(false), hlc: hlc)
        ]
        if let eventDateMs, eventDateMs > 0, eventDateMs <= maxEventDateMs {
            fields["event_date_ms"] = CollabRegister(v: .int(eventDateMs), hlc: hlc)
        }
        if let sourceMsgID = CollabTextSanitizer.cleanOptional(sourceMsgID, maxLength: 64) {
            fields["source_msg_id"] = CollabRegister(v: .string(sourceMsgID.lowercased()), hlc: hlc)
        }

        return VipiCollabReducer.makePayload(
            id: decisionID.uuidString.lowercased(),
            kind: .decision,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: [:],
            actorState: [:]
        )
    }

    public static func makeArchivePatch(
        decisionID: String,
        archived: Bool = true,
        actorID: UUID,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: actorKey
        ).rawValue
        return VipiCollabReducer.makePayload(
            id: decisionID.lowercased(),
            kind: .decision,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: ["archived": CollabRegister(v: .bool(archived), hlc: hlc)],
            items: [:],
            actorState: [:]
        )
    }

    public static func parseState(from object: VipiCollabObject) -> DecisionViewModel? {
        guard object.kind == .decision else { return nil }
        let rawSummary = object.fields["summary"]?.v.stringValue ?? object.title ?? ""
        let summary = CollabTextSanitizer.clean(rawSummary, maxLength: maxSummaryLength)
        guard !summary.isEmpty else { return nil }
        let cleanTitle = CollabTextSanitizer.clean(object.title, maxLength: 120)
        let title = cleanTitle.isEmpty ? summary : cleanTitle
        let eventDateMs = object.fields["event_date_ms"]?.v.intValue.flatMap {
            ($0 > 0 && $0 <= Self.maxEventDateMs) ? $0 : nil
        }
        let sourceMsgID = CollabTextSanitizer.cleanOptional(
            object.fields["source_msg_id"]?.v.stringValue, maxLength: 64)
        let archived = object.fields["archived"]?.v.boolValue ?? false

        return DecisionViewModel(
            decisionID: object.id,
            title: title,
            summary: summary,
            eventDateMs: eventDateMs,
            sourceMsgID: sourceMsgID,
            archived: archived,
            updatedAtMs: object.updatedAtMs
        )
    }

    public static func activeDecisions(from objects: [VipiCollabObject], nowMs: Int64) -> [DecisionViewModel] {
        objects
            .compactMap(parseState(from:))
            .filter { $0.isActive(nowMs: nowMs) }
            .sorted { lhs, rhs in
                switch (lhs.eventDateMs, rhs.eventDateMs) {
                case (let l?, let r?):
                    if l != r { return l < r }
                    return lhs.updatedAtMs > rhs.updatedAtMs
                case (.some, .none):
                    return true
                case (.none, .some):
                    return false
                case (.none, .none):
                    if lhs.updatedAtMs != rhs.updatedAtMs { return lhs.updatedAtMs > rhs.updatedAtMs }
                    return lhs.decisionID < rhs.decisionID
                }
            }
    }

    public static func fallbackCreateText(
        summary: String,
        eventDateMs: Int64? = nil,
        timeZone: TimeZone = .current,
        locale: Locale = .current
    ) -> String {
        let clean = CollabTextSanitizer.clean(summary, maxLength: maxSummaryLength)
        let base = clean.isEmpty ? "Decision" : clean
        if let eventDateMs, eventDateMs > 0 {
            let formatted = AvailabilityTimeFormatter.projectedSlotText(
                startMs: eventDateMs, timeZone: timeZone, locale: locale)
            return "Decision: \(base) · \(formatted)"
        }
        return "Decision: \(base)"
    }
}
