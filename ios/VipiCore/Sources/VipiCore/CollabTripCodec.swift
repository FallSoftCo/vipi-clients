import Foundation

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
