import Foundation

// MARK: - Shared Sanitization Helpers

private enum CollabTextSanitizer {
    static func clean(_ raw: String?, maxLength: Int) -> String {
        guard let raw else { return "" }
        let stripped = String(raw.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !stripped.isEmpty else { return "" }
        if stripped.count <= maxLength { return stripped }
        return String(stripped.prefix(maxLength))
    }

    static func cleanOptional(_ raw: String?, maxLength: Int) -> String? {
        let value = clean(raw, maxLength: maxLength)
        return value.isEmpty ? nil : value
    }

    static func nextRank(in items: [String: CollabItem]) -> String {
        let maxRank = items.values.filter { !$0.deleted }.map(\.rank).max()
        return FractionalIndex.between(maxRank, nil)
    }
}

// MARK: - 1. Trip / Itinerary Planner (`kind = "trip"`)

public enum TripStopCategory: String, Codable, CaseIterable, Equatable, Hashable, Sendable, Identifiable {
    case transit
    case stay
    case food
    case activity
    case pin

    public var id: String { rawValue }

    public var displayName: String {
        switch self {
        case .transit: return "Transit"
        case .stay: return "Stay"
        case .food: return "Food"
        case .activity: return "Activity"
        case .pin: return "Pin"
        }
    }

    public var symbolName: String {
        switch self {
        case .transit: return "tram.fill"
        case .stay: return "bed.double.fill"
        case .food: return "fork.knife"
        case .activity: return "figure.walk"
        case .pin: return "mappin.and.ellipse"
        }
    }
}

public struct TripStopInput: Equatable, Hashable, Sendable {
    public let id: String
    public let day: Int
    public let category: TripStopCategory
    public let title: String
    public let time: String?
    public let url: String?
    public let notes: String?

    public init(
        id: String = UUID().uuidString.lowercased(),
        day: Int,
        category: TripStopCategory = .pin,
        title: String,
        time: String? = nil,
        url: String? = nil,
        notes: String? = nil
    ) {
        self.id = id.lowercased()
        self.day = max(1, min(day, 99))
        self.category = category
        self.title = title
        self.time = time
        self.url = url
        self.notes = notes
    }
}

public struct TripStop: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let rank: String
    public let day: Int
    public let category: TripStopCategory
    public let title: String
    public let time: String?
    public let url: String?
    public let notes: String?
    public let upvoteActors: [String]

    public var upvoteCount: Int { upvoteActors.count }

    public func isUpvoted(by actorID: String) -> Bool {
        upvoteActors.contains(actorID.lowercased())
    }
}

public struct TripViewModel: Identifiable, Equatable, Hashable, Sendable {
    public var id: String { tripID }
    public let tripID: String
    public let title: String
    public let destination: String
    public let startDate: String
    public let endDate: String
    public let timeZoneID: String?
    public let stops: [TripStop]
    public let dayCount: Int
    public let updatedAtMs: Int64

    public func stops(forDay day: Int) -> [TripStop] {
        stops.filter { $0.day == day }
    }

    public func dateLabel(forDay day: Int, locale: Locale = Locale(identifier: "en_US_POSIX")) -> String? {
        guard day >= 1, let baseDate = TripCollabCodec.parseISODate(startDate) else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        guard let target = calendar.date(byAdding: .day, value: day - 1, to: baseDate) else { return nil }
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.locale = locale
        formatter.setLocalizedDateFormatFromTemplate("MMMd")
        return formatter.string(from: target)
    }

    public var dateRangeText: String {
        if !startDate.isEmpty && !endDate.isEmpty {
            if startDate == endDate { return startDate }
            return "\(startDate) – \(endDate)"
        }
        return !startDate.isEmpty ? startDate : endDate
    }

    public var summaryLine: String {
        let stopLabel = stops.count == 1 ? "1 stop" : "\(stops.count) stops"
        let dayLabel = dayCount == 1 ? "1 day" : "\(dayCount) days"
        if !destination.isEmpty {
            return "\(destination) · \(dayLabel) · \(stopLabel)"
        }
        return "\(dayLabel) · \(stopLabel)"
    }
}

/// Zero-network local extraction suggestion for appending a `Places & Plans` link to an active Trip.
public struct TripPlaceSuggestion: Equatable, Hashable, Sendable, Identifiable {
    public var id: String { url }
    public let url: String
    public let title: String
    public let serviceLabel: String
    public let suggestedCategory: TripStopCategory

    public init(url: String, title: String, serviceLabel: String, suggestedCategory: TripStopCategory) {
        self.url = url
        self.title = title
        self.serviceLabel = serviceLabel
        self.suggestedCategory = suggestedCategory
    }

    /// Detects a `Places & Plans` link purely from local message metadata/text with zero HTTP fetches.
    public static func detect(
        previewURL: String?,
        previewTitle: String?,
        messageText: String? = nil
    ) -> TripPlaceSuggestion? {
        if let previewURL,
            let classified = SmartLinkClassifier.classify(url: previewURL, snapshotTitle: previewTitle),
            classified.bucket == .places,
            TripCollabCodec.validatedPublicURL(classified.url) != nil
        {
            return makeSuggestion(from: classified)
        }
        if let messageText {
            for candidate in SmartLinkClassifier.extractPublicURLs(from: messageText) {
                if let classified = SmartLinkClassifier.classify(url: candidate, snapshotTitle: nil),
                    classified.bucket == .places,
                    TripCollabCodec.validatedPublicURL(classified.url) != nil
                {
                    return makeSuggestion(from: classified)
                }
            }
        }
        return nil
    }

    private static func makeSuggestion(from classified: SmartLinkClassification) -> TripPlaceSuggestion {
        let category: TripStopCategory
        switch classified.serviceLabel {
        case "Yelp", "OpenTable", "Resy":
            category = .food
        case "Airbnb":
            category = classified.subtype == "Experience" ? .activity : .stay
        case "Eventbrite", "Luma":
            category = .activity
        default:
            category = .pin
        }
        let cleanTitle =
            CollabTextSanitizer.cleanOptional(classified.title, maxLength: 140)
            ?? classified.subtype
            ?? classified.serviceLabel
        return TripPlaceSuggestion(
            url: classified.url,
            title: cleanTitle,
            serviceLabel: classified.serviceLabel,
            suggestedCategory: category
        )
    }
}

public enum TripCollabCodec: Sendable {
    public static let maxTitleLength = 140
    public static let maxNotesLength = 400
    public static let maxDays = 60
    private static let activeTripGraceMs: Int64 = 24 * 60 * 60 * 1000

    /// Validates a public HTTPS URL strictly through `ImmersionBrowserUrlPolicy`.
    public static func validatedPublicURL(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            !trimmed.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) || $0 == " " }),
            ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(trimmed)
        else { return nil }
        return trimmed
    }

    public static func normalizedISODate(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = trimmed.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 3,
            parts[0].count == 4, parts[1].count == 2, parts[2].count == 2,
            let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2]),
            (1970...2100).contains(year), (1...12).contains(month), (1...31).contains(day)
        else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = day
        guard let date = calendar.date(from: comps) else { return nil }
        let roundTrip = calendar.dateComponents([.year, .month, .day], from: date)
        guard roundTrip.year == year, roundTrip.month == month, roundTrip.day == day else { return nil }
        return String(format: "%04d-%02d-%02d", year, month, day)
    }

    public static func parseISODate(_ raw: String) -> Date? {
        guard let normalized = normalizedISODate(raw) else { return nil }
        let parts = normalized.split(separator: "-")
        guard parts.count == 3,
            let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2])
        else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = day
        return calendar.date(from: comps)
    }

    public static func formatISODate(_ date: Date, timeZone: TimeZone = .current) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        let comps = calendar.dateComponents([.year, .month, .day], from: date)
        return String(
            format: "%04d-%02d-%02d",
            comps.year ?? 2026,
            comps.month ?? 1,
            comps.day ?? 1
        )
    }

    public static func inclusiveDayCount(startDate: String, endDate: String) -> Int {
        guard let start = parseISODate(startDate), let end = parseISODate(endDate), end >= start else {
            return 1
        }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let diff = calendar.dateComponents([.day], from: start, to: end).day ?? 0
        return max(1, min(diff + 1, maxDays))
    }

    /// Normalizes `"H:mm"` / `"HH:mm"` to `"HH:mm"` when valid; otherwise preserves a short sanitized time string.
    public static func normalizedTime(_ raw: String?) -> String? {
        guard let cleaned = CollabTextSanitizer.cleanOptional(raw, maxLength: 16) else { return nil }
        let parts = cleaned.split(separator: ":", omittingEmptySubsequences: false)
        if parts.count == 2,
            let hour = Int(parts[0]), let minute = Int(parts[1]),
            (0...23).contains(hour), (0...59).contains(minute)
        {
            return String(format: "%02d:%02d", hour, minute)
        }
        return cleaned
    }

    private static func timeSortBucket(_ time: String?) -> (Int, Int, String) {
        guard let time, !time.isEmpty else {
            return (2, Int.max, "")
        }
        let parts = time.split(separator: ":", omittingEmptySubsequences: false)
        if parts.count == 2,
            let hour = Int(parts[0]), let minute = Int(parts[1]),
            (0...23).contains(hour), (0...59).contains(minute)
        {
            return (0, hour * 60 + minute, time)
        }
        return (1, Int.max, time)
    }

    private static func sanitizedTimeZone(_ raw: String?) -> String? {
        guard let cleaned = CollabTextSanitizer.cleanOptional(raw, maxLength: 64),
            TimeZone(identifier: cleaned) != nil
        else { return nil }
        return cleaned
    }

    public static func makeCreatePayload(
        tripID: UUID = UUID(),
        title: String,
        destination: String,
        startDate: String,
        endDate: String,
        timeZoneID: String? = nil,
        stops: [TripStopInput] = [],
        actorID: UUID,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: actorKey).rawValue
        let cleanDest = CollabTextSanitizer.clean(destination, maxLength: 120)
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let finalTitle = cleanTitle.isEmpty ? (cleanDest.isEmpty ? "Trip plan" : cleanDest) : cleanTitle
        let cleanStart = normalizedISODate(startDate) ?? ""
        let cleanEnd = normalizedISODate(endDate) ?? cleanStart

        var fields: [String: CollabRegister] = [
            "destination": CollabRegister(v: .string(cleanDest), hlc: hlc),
            "start_date": CollabRegister(v: .string(cleanStart), hlc: hlc),
            "end_date": CollabRegister(v: .string(cleanEnd), hlc: hlc)
        ]
        if let tz = sanitizedTimeZone(timeZoneID) {
            fields["tz"] = CollabRegister(v: .string(tz), hlc: hlc)
        }

        var items: [String: CollabItem] = [:]
        var prevRank: String?
        for stop in stops {
            let stopTitle = CollabTextSanitizer.clean(stop.title, maxLength: maxTitleLength)
            guard !stopTitle.isEmpty else { continue }
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            items[stop.id] = CollabItem(
                rank: rank,
                deleted: false,
                hlc: hlc,
                data: encodeStopData(stop, cleanTitle: stopTitle)
            )
        }

        return VipiCollabReducer.makePayload(
            id: tripID.uuidString.lowercased(),
            kind: .trip,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: items,
            actorState: [:]
        )
    }

    public static func makeUpsertStopPatch(
        tripID: String,
        stop: TripStopInput,
        existingRank: String?,
        existingItems: [String: CollabItem],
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
        let stopTitle = CollabTextSanitizer.clean(stop.title, maxLength: maxTitleLength)
        let safeTitle = stopTitle.isEmpty ? "Stop" : stopTitle
        let rank: String
        if let existingRank, FractionalIndex.isValid(existingRank) {
            rank = existingRank
        } else {
            rank = CollabTextSanitizer.nextRank(in: existingItems)
        }
        let item = CollabItem(
            rank: rank,
            deleted: false,
            hlc: hlc,
            data: encodeStopData(stop, cleanTitle: safeTitle)
        )
        return VipiCollabReducer.makePayload(
            id: tripID.lowercased(),
            kind: .trip,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [stop.id: item],
            actorState: [:]
        )
    }

    public static func makeDeleteStopPatch(
        tripID: String,
        stopID: String,
        existingItem: CollabItem,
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
        let tombstoned = CollabItem(
            rank: existingItem.rank,
            deleted: true,
            hlc: hlc,
            data: existingItem.data
        )
        return VipiCollabReducer.makePayload(
            id: tripID.lowercased(),
            kind: .trip,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [stopID: tombstoned],
            actorState: [:]
        )
    }

    public static func makeToggleVotePatch(
        tripID: String,
        stopID: String,
        upvote: Bool,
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
        let voteKey = "vote:\(stopID)"
        let value: CollabJsonValue = upvote ? .string("up") : .null
        return VipiCollabReducer.makePayload(
            id: tripID.lowercased(),
            kind: .trip,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [:],
            actorState: [actorKey: [voteKey: CollabRegister(v: value, hlc: hlc)]]
        )
    }

    public static func parseState(from object: VipiCollabObject) -> TripViewModel? {
        guard object.kind == .trip else { return nil }
        let destination = CollabTextSanitizer.clean(object.fields["destination"]?.v.stringValue, maxLength: 120)
        let startDate = normalizedISODate(object.fields["start_date"]?.v.stringValue) ?? ""
        let rawEnd = normalizedISODate(object.fields["end_date"]?.v.stringValue) ?? startDate
        let endDate = rawEnd
        let timeZoneID = sanitizedTimeZone(object.fields["tz"]?.v.stringValue)
        let cleanTitle = CollabTextSanitizer.clean(object.title, maxLength: maxTitleLength)
        let title = cleanTitle.isEmpty ? (destination.isEmpty ? "Trip plan" : destination) : cleanTitle

        var parsedStops: [TripStop] = []
        for (stopID, item) in object.orderedActiveItems() {
            let stopTitle = CollabTextSanitizer.clean(item.data["title"]?.stringValue, maxLength: maxTitleLength)
            guard !stopTitle.isEmpty else { continue }
            let day = max(1, min(Int(item.data["day"]?.intValue ?? 1), maxDays))
            let category =
                item.data["category"]?.stringValue.flatMap(TripStopCategory.init(rawValue:)) ?? .pin
            let time = normalizedTime(item.data["time"]?.stringValue)
            let url = validatedPublicURL(item.data["url"]?.stringValue)
            let notes = CollabTextSanitizer.cleanOptional(item.data["notes"]?.stringValue, maxLength: maxNotesLength)

            let voteKey = "vote:\(stopID)"
            var voters: [String] = []
            for (actorID, entries) in object.actorState {
                if entries[voteKey]?.v.stringValue == "up" {
                    voters.append(actorID.lowercased())
                }
            }
            voters.sort()

            parsedStops.append(
                TripStop(
                    id: stopID,
                    rank: item.rank,
                    day: day,
                    category: category,
                    title: stopTitle,
                    time: time,
                    url: url,
                    notes: notes,
                    upvoteActors: voters
                )
            )
        }

        parsedStops.sort { lhs, rhs in
            if lhs.day != rhs.day { return lhs.day < rhs.day }
            let leftTime = timeSortBucket(lhs.time)
            let rightTime = timeSortBucket(rhs.time)
            if leftTime != rightTime { return leftTime < rightTime }
            if lhs.rank != rhs.rank { return lhs.rank < rhs.rank }
            return lhs.id < rhs.id
        }

        let spanDays = inclusiveDayCount(startDate: startDate, endDate: endDate)
        let maxStopDay = parsedStops.map(\.day).max() ?? 1
        let dayCount = max(1, min(max(spanDays, maxStopDay), maxDays))

        return TripViewModel(
            tripID: object.id,
            title: title,
            destination: destination,
            startDate: startDate,
            endDate: endDate,
            timeZoneID: timeZoneID,
            stops: parsedStops,
            dayCount: dayCount,
            updatedAtMs: object.updatedAtMs
        )
    }

    public static func isActive(_ object: VipiCollabObject, nowMs: Int64) -> Bool {
        guard object.kind == .trip else { return false }
        if object.fields["archived"]?.v.boolValue == true { return false }
        guard let endDateStr = normalizedISODate(object.fields["end_date"]?.v.stringValue),
            let endStartUtc = parseISODate(endDateStr)
        else { return true }
        let endOfDayMs = Int64(endStartUtc.timeIntervalSince1970 * 1000) + 24 * 60 * 60 * 1000
        return endOfDayMs + activeTripGraceMs >= nowMs
    }

    public static func activeTrips(from objects: [VipiCollabObject], nowMs: Int64) -> [TripViewModel] {
        objects
            .filter { isActive($0, nowMs: nowMs) }
            .compactMap(parseState(from:))
            .sorted { ($0.updatedAtMs, $0.tripID) > ($1.updatedAtMs, $1.tripID) }
    }

    public static func fallbackCreateText(
        title: String,
        destination: String,
        startDate: String,
        endDate: String,
        stopCount: Int
    ) -> String {
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let cleanDest = CollabTextSanitizer.clean(destination, maxLength: 120)
        var parts = ["Trip: \(cleanTitle.isEmpty ? (cleanDest.isEmpty ? "Trip plan" : cleanDest) : cleanTitle)"]
        if !cleanDest.isEmpty && cleanDest.lowercased() != cleanTitle.lowercased() {
            parts.append(cleanDest)
        }
        if !startDate.isEmpty {
            parts.append(endDate.isEmpty || endDate == startDate ? startDate : "\(startDate)–\(endDate)")
        }
        if stopCount > 0 {
            parts.append(stopCount == 1 ? "1 stop" : "\(stopCount) stops")
        }
        return parts.joined(separator: " · ")
    }

    private static func encodeStopData(_ stop: TripStopInput, cleanTitle: String) -> [String: CollabJsonValue] {
        var data: [String: CollabJsonValue] = [
            "day": .int(Int64(max(1, min(stop.day, maxDays)))),
            "category": .string(stop.category.rawValue),
            "title": .string(cleanTitle)
        ]
        if let time = normalizedTime(stop.time) {
            data["time"] = .string(time)
        }
        if let url = validatedPublicURL(stop.url) {
            data["url"] = .string(url)
        }
        if let notes = CollabTextSanitizer.cleanOptional(stop.notes, maxLength: maxNotesLength) {
            data["notes"] = .string(notes)
        }
        return data
    }
}

// MARK: - 2. Shared Checklists & Claim Lists (`kind = "checklist"`)

public struct ChecklistItem: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let rank: String
    public let text: String
    public let done: Bool
    public let claimedBy: [String]

    public var isClaimed: Bool { !claimedBy.isEmpty }

    public func isClaimed(by actorID: String) -> Bool {
        claimedBy.contains(actorID.lowercased())
    }
}

public struct ChecklistViewModel: Identifiable, Equatable, Hashable, Sendable {
    public var id: String { checklistID }
    public let checklistID: String
    public let title: String
    public let claimable: Bool
    public let items: [ChecklistItem]
    public let updatedAtMs: Int64

    public var totalCount: Int { items.count }
    public var doneCount: Int { items.filter(\.done).count }
    public var claimedCount: Int { items.filter(\.isClaimed).count }

    public var progressFraction: Double {
        guard totalCount > 0 else { return 0 }
        return Double(claimable ? claimedCount : doneCount) / Double(totalCount)
    }

    public var progressSummary: String {
        if claimable {
            return "\(claimedCount) of \(totalCount) claimed"
        }
        return "\(doneCount) of \(totalCount) done"
    }
}

public enum ChecklistCollabCodec: Sendable {
    public static let maxTitleLength = 140
    public static let maxItemTextLength = 200

    public static func makeCreatePayload(
        checklistID: UUID = UUID(),
        title: String,
        claimable: Bool,
        items rawItems: [String],
        actorID: UUID,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: actorKey).rawValue
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let finalTitle = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle

        let fields: [String: CollabRegister] = [
            "claimable": CollabRegister(v: .bool(claimable), hlc: hlc)
        ]

        var items: [String: CollabItem] = [:]
        var prevRank: String?
        for rawText in rawItems {
            let text = CollabTextSanitizer.clean(rawText, maxLength: maxItemTextLength)
            guard !text.isEmpty else { continue }
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            let itemID = UUID().uuidString.lowercased()
            items[itemID] = CollabItem(
                rank: rank,
                deleted: false,
                hlc: hlc,
                data: [
                    "text": .string(text),
                    "done": .bool(false)
                ]
            )
        }

        return VipiCollabReducer.makePayload(
            id: checklistID.uuidString.lowercased(),
            kind: .checklist,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: items,
            actorState: [:]
        )
    }

    public static func makeAddItemPatch(
        checklistID: String,
        itemID: String = UUID().uuidString.lowercased(),
        text rawText: String,
        existingItems: [String: CollabItem],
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
        let cleanText = CollabTextSanitizer.clean(rawText, maxLength: maxItemTextLength)
        let finalText = cleanText.isEmpty ? "Item" : cleanText
        let rank = CollabTextSanitizer.nextRank(in: existingItems)
        let item = CollabItem(
            rank: rank,
            deleted: false,
            hlc: hlc,
            data: [
                "text": .string(finalText),
                "done": .bool(false)
            ]
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID.lowercased(): item],
            actorState: [:]
        )
    }

    public static func makeToggleDonePatch(
        checklistID: String,
        itemID: String,
        existingItem: CollabItem,
        done: Bool,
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
        var updatedData = existingItem.data
        updatedData["done"] = .bool(done)
        let updatedItem = CollabItem(
            rank: existingItem.rank,
            deleted: false,
            hlc: hlc,
            data: updatedData
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID: updatedItem],
            actorState: [:]
        )
    }

    public static func makeDeleteItemPatch(
        checklistID: String,
        itemID: String,
        existingItem: CollabItem,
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
        let tombstoned = CollabItem(
            rank: existingItem.rank,
            deleted: true,
            hlc: hlc,
            data: existingItem.data
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID: tombstoned],
            actorState: [:]
        )
    }

    public static func makeToggleClaimPatch(
        checklistID: String,
        itemID: String,
        claimed: Bool,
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
        let claimKey = "claim:\(itemID)"
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [:],
            actorState: [actorKey: [claimKey: CollabRegister(v: .bool(claimed), hlc: hlc)]]
        )
    }

    public static func parseState(from object: VipiCollabObject) -> ChecklistViewModel? {
        guard object.kind == .checklist else { return nil }
        let claimable = object.fields["claimable"]?.v.boolValue ?? false
        let cleanTitle = CollabTextSanitizer.clean(object.title, maxLength: maxTitleLength)
        let title = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle

        var parsedItems: [ChecklistItem] = []
        for (itemID, item) in object.orderedActiveItems() {
            let text = CollabTextSanitizer.clean(item.data["text"]?.stringValue, maxLength: maxItemTextLength)
            guard !text.isEmpty else { continue }
            let done = item.data["done"]?.boolValue ?? false
            let claimKey = "claim:\(itemID)"
            var claimers: [String] = []
            for (actorID, entries) in object.actorState {
                if entries[claimKey]?.v.boolValue == true {
                    claimers.append(actorID.lowercased())
                }
            }
            claimers.sort()
            parsedItems.append(
                ChecklistItem(
                    id: itemID,
                    rank: item.rank,
                    text: text,
                    done: done,
                    claimedBy: claimers
                )
            )
        }

        return ChecklistViewModel(
            checklistID: object.id,
            title: title,
            claimable: claimable,
            items: parsedItems,
            updatedAtMs: object.updatedAtMs
        )
    }

    public static func fallbackCreateText(title: String, claimable: Bool, itemCount: Int) -> String {
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let label = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle
        let progress = claimable ? "0 of \(itemCount) claimed" : "0 of \(itemCount) done"
        return "\(claimable ? "Claim list" : "Checklist"): \(label) · \(progress)"
    }
}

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

    /// Live best-slot winner: most `yes`, tie-break fewest `no`, then most `maybe`, then earliest `start_ms`.
    public var bestSlotID: String? {
        let candidates = slots.filter { $0.yesCount > 0 || $0.maybeCount > 0 }
        guard !candidates.isEmpty else { return nil }
        let sorted = candidates.sorted { lhs, rhs in
            if lhs.yesCount != rhs.yesCount { return lhs.yesCount > rhs.yesCount }
            if lhs.noCount != rhs.noCount { return lhs.noCount < rhs.noCount }
            if lhs.maybeCount != rhs.maybeCount { return lhs.maybeCount > rhs.maybeCount }
            if lhs.startMs != rhs.startMs { return lhs.startMs < rhs.startMs }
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
            return eventDateMs + DecisionCollabCodec.expiryGraceMs >= nowMs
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
        if let eventDateMs, eventDateMs > 0 {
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
        let eventDateMs = object.fields["event_date_ms"]?.v.intValue.flatMap { $0 > 0 ? $0 : nil }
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

// MARK: - 5. Unified `"Plans"` Drawer Projection

public struct CollabPlanDrawerItem: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let kind: VipiCollabKind
    public let title: String
    public let subtitle: String
    public let badge: String
    public let updatedAtMs: Int64
    public let searchableText: String

    public var kindLabel: String {
        switch kind {
        case .trip: return "Trip"
        case .checklist: return "List"
        case .availability: return "Find a time"
        case .decision: return "Decision"
        case .tabSplit: return "Tab split"
        }
    }

    public var symbolName: String {
        switch kind {
        case .trip: return "map.fill"
        case .checklist: return "checklist"
        case .availability: return "calendar.badge.clock"
        case .decision: return "checkmark.seal.fill"
        case .tabSplit: return "divide.circle.fill"
        }
    }
}

public enum CollabPlansDrawerProjector: Sendable {
    public static func project(
        objects: [VipiCollabObject],
        nowMs: Int64,
        timeZone: TimeZone = .current,
        locale: Locale = .current
    ) -> [CollabPlanDrawerItem] {
        var items: [CollabPlanDrawerItem] = []
        for object in objects {
            switch object.kind {
            case .decision:
                guard let vm = DecisionCollabCodec.parseState(from: object), vm.isActive(nowMs: nowMs) else {
                    continue
                }
                let subtitle: String
                if let dateMs = vm.eventDateMs {
                    subtitle = AvailabilityTimeFormatter.projectedSlotText(
                        startMs: dateMs, timeZone: timeZone, locale: locale)
                } else {
                    subtitle = "Pinned decision"
                }
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.decisionID,
                        kind: .decision,
                        title: vm.summary,
                        subtitle: subtitle,
                        badge: "Pinned",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.summary) \(subtitle)"
                    )
                )

            case .trip:
                guard let vm = TripCollabCodec.parseState(from: object) else { continue }
                if object.fields["archived"]?.v.boolValue == true { continue }
                let stopTitles = vm.stops.map(\.title).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.tripID,
                        kind: .trip,
                        title: vm.title,
                        subtitle: vm.summaryLine,
                        badge: vm.dateRangeText.isEmpty ? "\(vm.dayCount)d" : vm.dateRangeText,
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.destination) \(stopTitles)"
                    )
                )

            case .checklist:
                guard let vm = ChecklistCollabCodec.parseState(from: object) else { continue }
                let itemTexts = vm.items.map(\.text).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.checklistID,
                        kind: .checklist,
                        title: vm.title,
                        subtitle: vm.progressSummary,
                        badge: vm.claimable ? "Claims" : "Checklist",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(itemTexts)"
                    )
                )

            case .availability:
                guard let vm = AvailabilityCollabCodec.parseState(from: object) else { continue }
                let labels = vm.slots.map(\.label).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.availabilityID,
                        kind: .availability,
                        title: vm.title,
                        subtitle: vm.summaryLine(timeZone: timeZone, locale: locale),
                        badge: vm.lockedSlotID != nil ? "Locked" : "Open",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.note ?? "") \(labels)"
                    )
                )

            case .tabSplit:
                guard let vm = TabSplitCollabCodec.parseState(from: object) else { continue }
                let amount = TabSplitCurrency.format(minor: vm.totalMinor, currency: vm.currency)
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.splitID,
                        kind: .tabSplit,
                        title: vm.title,
                        subtitle: "\(amount) · \(vm.progressSummary)",
                        badge: vm.settledDebtorCount == vm.totalDebtorCount && vm.totalDebtorCount > 0
                            ? "Settled" : "Split",
                        updatedAtMs: object.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.currency) \(amount)"
                    )
                )
            }
        }
        return items.sorted { ($0.updatedAtMs, $0.id) > ($1.updatedAtMs, $1.id) }
    }

    public static func filter(_ items: [CollabPlanDrawerItem], query: String) -> [CollabPlanDrawerItem] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return items }
        return items.filter { item in
            BilingualSearchMatcher.matches(
                query: trimmed,
                original: "\(item.title) \(item.subtitle) \(item.kindLabel) \(item.searchableText)",
                translated: nil
            )
        }
    }
}
