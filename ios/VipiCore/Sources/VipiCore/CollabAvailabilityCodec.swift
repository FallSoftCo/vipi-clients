import Foundation

// MARK: - 3. Timezone-Projected Availability / Date Finder (`kind = "availability"`)

public enum AvailabilityRSVP: String, Codable, CaseIterable, Equatable, Hashable, Sendable, Identifiable {
    case yes
    case maybe
    case no

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .yes: return "Yes"
        case .maybe: return "Maybe"
        case .no: return "No"
        }
    }
}

public struct AvailabilitySlotInput: Equatable, Hashable, Sendable {
    public let id: String
    public let startMs: Int64
    public let endMs: Int64?
    public let label: String

    public init(
        id: String = UUID().uuidString.lowercased(),
        startMs: Int64,
        endMs: Int64? = nil,
        label: String
    ) {
        self.id = id.lowercased()
        self.startMs = max(0, startMs)
        self.endMs = endMs.flatMap { $0 > startMs ? $0 : nil }
        self.label = label
    }
}

public struct AvailabilitySlot: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let rank: String
    public let startMs: Int64
    public let endMs: Int64?
    public let label: String
    public let yesActors: [String]
    public let maybeActors: [String]
    public let noActors: [String]

    public var yesCount: Int { yesActors.count }
    public var maybeCount: Int { maybeActors.count }
    public var noCount: Int { noActors.count }
    public var totalResponses: Int { yesCount + maybeCount + noCount }

    public func rsvp(for actorID: String) -> AvailabilityRSVP? {
        let key = actorID.lowercased()
        if yesActors.contains(key) { return .yes }
        if maybeActors.contains(key) { return .maybe }
        if noActors.contains(key) { return .no }
        return nil
    }
}

public struct AvailabilityViewModel: Identifiable, Equatable, Hashable, Sendable {
    public var id: String { availabilityID }
    public let availabilityID: String
    public let title: String
    public let note: String?
    public let lockedSlotID: String?
    public let slots: [AvailabilitySlot]
    public let updatedAtMs: Int64

    public var lockedSlot: AvailabilitySlot? {
        guard let lockedSlotID else { return nil }
        return slots.first { $0.id == lockedSlotID }
    }

    /// Live best-slot winner: most `yes`, tie-break fewest `no`, then most `maybe`, then earliest `start_ms`,
    /// then ascending `rank`, then ascending `id`.
    public var bestSlotID: String? {
        let candidates = slots.filter { $0.yesCount > 0 || $0.maybeCount > 0 }
        guard !candidates.isEmpty else { return nil }
        let sorted = candidates.sorted { lhs, rhs in
            if lhs.yesCount != rhs.yesCount { return lhs.yesCount > rhs.yesCount }
            if lhs.noCount != rhs.noCount { return lhs.noCount < rhs.noCount }
            if lhs.maybeCount != rhs.maybeCount { return lhs.maybeCount > rhs.maybeCount }
            if lhs.startMs != rhs.startMs { return lhs.startMs < rhs.startMs }
            if lhs.rank != rhs.rank { return lhs.rank < rhs.rank }
            return lhs.id < rhs.id
        }
        return sorted.first?.id
    }

    public var bestSlot: AvailabilitySlot? {
        guard let bestSlotID else { return nil }
        return slots.first { $0.id == bestSlotID }
    }

    public func summaryLine(timeZone: TimeZone = .current, locale: Locale = .current) -> String {
        if let locked = lockedSlot {
            let when = AvailabilityTimeFormatter.projectedCompact(
                startMs: locked.startMs, timeZone: timeZone, locale: locale)
            return locked.label.isEmpty ? "Locked · \(when)" : "Locked · \(locked.label) (\(when))"
        }
        if let best = bestSlot {
            let votes = best.yesCount > 0 ? "\(best.yesCount) yes" : "\(best.maybeCount) maybe"
            let name =
                best.label.isEmpty
                ? AvailabilityTimeFormatter.projectedCompact(startMs: best.startMs, timeZone: timeZone, locale: locale)
                : best.label
            return "\(slots.count) options · Best: \(name) (\(votes))"
        }
        return slots.count == 1 ? "1 time option" : "\(slots.count) time options"
    }
}

public enum AvailabilityTimeFormatter: Sendable {
    /// Projects `start_ms` (and optional `end_ms`) into `timeZone` with day, time, and zone abbreviation.
    public static func projectedSlotText(
        startMs: Int64,
        endMs: Int64? = nil,
        timeZone: TimeZone = .current,
        locale: Locale = .current
    ) -> String {
        let startDate = Date(timeIntervalSince1970: Double(startMs) / 1000.0)
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone

        let dayFormatter = DateFormatter()
        dayFormatter.calendar = calendar
        dayFormatter.timeZone = timeZone
        dayFormatter.locale = locale
        dayFormatter.setLocalizedDateFormatFromTemplate("EEE MMM d")

        let timeFormatter = DateFormatter()
        timeFormatter.calendar = calendar
        timeFormatter.timeZone = timeZone
        timeFormatter.locale = locale
        timeFormatter.dateStyle = .none
        timeFormatter.timeStyle = .short

        let dayPart = dayFormatter.string(from: startDate)
        let startPart = timeFormatter.string(from: startDate)
        let tzAbbrev = timeZone.abbreviation(for: startDate) ?? timeZone.identifier

        if let endMs, endMs > startMs {
            let endDate = Date(timeIntervalSince1970: Double(endMs) / 1000.0)
            let endPart = timeFormatter.string(from: endDate)
            return "\(dayPart) · \(startPart)–\(endPart) \(tzAbbrev)"
        }
        return "\(dayPart) · \(startPart) \(tzAbbrev)"
    }

    public static func projectedCompact(
        startMs: Int64,
        timeZone: TimeZone = .current,
        locale: Locale = .current
    ) -> String {
        let date = Date(timeIntervalSince1970: Double(startMs) / 1000.0)
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = timeZone
        formatter.locale = locale
        formatter.setLocalizedDateFormatFromTemplate("EEE j:mm")
        return formatter.string(from: date)
    }
}

public enum AvailabilityCollabCodec: Sendable {
    public static let maxTitleLength = 140
    public static let maxNoteLength = 280
    public static let maxLabelLength = 80
    public static let minSlotsForComposer = 2
    public static let maxSlotsForComposer = 5

    public static func makeCreatePayload(
        availabilityID: UUID = UUID(),
        title: String,
        note: String? = nil,
        slots: [AvailabilitySlotInput],
        actorID: UUID,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: actorKey).rawValue
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let finalTitle = cleanTitle.isEmpty ? "Find a time" : cleanTitle

        var fields: [String: CollabRegister] = [:]
        if let cleanNote = CollabTextSanitizer.cleanOptional(note, maxLength: maxNoteLength) {
            fields["note"] = CollabRegister(v: .string(cleanNote), hlc: hlc)
        }

        var items: [String: CollabItem] = [:]
        var prevRank: String?
        for slot in slots.prefix(10) {
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            var data: [String: CollabJsonValue] = [
                "start_ms": .int(slot.startMs),
                "label": .string(CollabTextSanitizer.clean(slot.label, maxLength: maxLabelLength))
            ]
            if let endMs = slot.endMs, endMs > slot.startMs {
                data["end_ms"] = .int(endMs)
            }
            items[slot.id] = CollabItem(rank: rank, deleted: false, hlc: hlc, data: data)
        }

        return VipiCollabReducer.makePayload(
            id: availabilityID.uuidString.lowercased(),
            kind: .availability,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: items,
            actorState: [:]
        )
    }

    public static func makeRSVPPatch(
        availabilityID: String,
        slotID: String,
        rsvp: AvailabilityRSVP?,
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
        let rsvpKey = "rsvp:\(slotID)"
        let value: CollabJsonValue = rsvp.map { .string($0.rawValue) } ?? .null
        return VipiCollabReducer.makePayload(
            id: availabilityID.lowercased(),
            kind: .availability,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [:],
            actorState: [actorKey: [rsvpKey: CollabRegister(v: value, hlc: hlc)]]
        )
    }

    public static func makeLockSlotPatch(
        availabilityID: String,
        slotID: String,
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
            id: availabilityID.lowercased(),
            kind: .availability,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: ["locked_slot_id": CollabRegister(v: .string(slotID), hlc: hlc)],
            items: [:],
            actorState: [:]
        )
    }

    public static func parseState(from object: VipiCollabObject) -> AvailabilityViewModel? {
        guard object.kind == .availability else { return nil }
        let cleanTitle = CollabTextSanitizer.clean(object.title, maxLength: maxTitleLength)
        let title = cleanTitle.isEmpty ? "Find a time" : cleanTitle
        let note = CollabTextSanitizer.cleanOptional(object.fields["note"]?.v.stringValue, maxLength: maxNoteLength)
        let lockedSlotID = CollabTextSanitizer.cleanOptional(
            object.fields["locked_slot_id"]?.v.stringValue, maxLength: 64)

        var parsedSlots: [AvailabilitySlot] = []
        for (slotID, item) in object.orderedActiveItems() {
            guard let startMs = item.data["start_ms"]?.intValue, startMs > 0 else { continue }
            let rawEnd = item.data["end_ms"]?.intValue
            let endMs = (rawEnd != nil && rawEnd! > startMs) ? rawEnd : nil
            let label = CollabTextSanitizer.clean(item.data["label"]?.stringValue, maxLength: maxLabelLength)

            let rsvpKey = "rsvp:\(slotID)"
            var yesActors: [String] = []
            var maybeActors: [String] = []
            var noActors: [String] = []
            for (actorID, entries) in object.actorState {
                guard let rawRSVP = entries[rsvpKey]?.v.stringValue,
                    let rsvp = AvailabilityRSVP(rawValue: rawRSVP)
                else { continue }
                let normalized = actorID.lowercased()
                switch rsvp {
                case .yes: yesActors.append(normalized)
                case .maybe: maybeActors.append(normalized)
                case .no: noActors.append(normalized)
                }
            }
            yesActors.sort()
            maybeActors.sort()
            noActors.sort()

            parsedSlots.append(
                AvailabilitySlot(
                    id: slotID,
                    rank: item.rank,
                    startMs: startMs,
                    endMs: endMs,
                    label: label,
                    yesActors: yesActors,
                    maybeActors: maybeActors,
                    noActors: noActors
                )
            )
        }

        parsedSlots.sort { lhs, rhs in
            if lhs.startMs != rhs.startMs { return lhs.startMs < rhs.startMs }
            if lhs.rank != rhs.rank { return lhs.rank < rhs.rank }
            return lhs.id < rhs.id
        }

        return AvailabilityViewModel(
            availabilityID: object.id,
            title: title,
            note: note,
            lockedSlotID: lockedSlotID,
            slots: parsedSlots,
            updatedAtMs: object.updatedAtMs
        )
    }

    public static func fallbackCreateText(title: String, slotCount: Int) -> String {
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let label = cleanTitle.isEmpty ? "Find a time" : cleanTitle
        let options = slotCount == 1 ? "1 option" : "\(slotCount) options"
        return "Availability: \(label) · \(options)"
    }
}
