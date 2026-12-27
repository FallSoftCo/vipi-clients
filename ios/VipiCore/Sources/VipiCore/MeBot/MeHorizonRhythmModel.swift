import Foundation

public enum MeWizardStep: String, CaseIterable, Codable, Equatable, Sendable {
    case justYours = "just_yours"
    case yourLook = "your_look"
    case placeHorizon = "place_horizon"
    case yourRhythm = "your_rhythm"
    case yourFeel = "your_feel"

    public var stepIndex: Int {
        switch self {
        case .justYours: return 0
        case .yourLook: return 1
        case .placeHorizon: return 2
        case .yourRhythm: return 3
        case .yourFeel: return 4
        }
    }

    public func next() -> MeWizardStep {
        let all = Self.allCases
        return all[min(all.count - 1, stepIndex + 1)]
    }

    public func previous() -> MeWizardStep {
        let all = Self.allCases
        return all[max(0, stepIndex - 1)]
    }
}

public enum MeMorningVibe: String, CaseIterable, Codable, Equatable, Sendable {
    case home = "home"
    case coffeeRun = "coffee_run"
    case morningWalk = "morning_walk"
}

public enum MeCommuteMode: String, CaseIterable, Codable, Equatable, Sendable {
    case none = "none"
    case walk = "walk"
    case bike = "bike"
    case trainSubway = "train_subway"
    case drive = "drive"
}

public enum MeDaytimeAnchor: String, CaseIterable, Codable, Equatable, Sendable {
    case workFromHome = "work_from_home"
    case office = "office"
    case schoolCampus = "school_campus"
    case studioWorkshop = "studio_workshop"
    case cafe = "cafe"
    case clinicShift = "clinic_shift"
    case outdoors = "outdoors"
}

public enum MeEveningAnchor: String, CaseIterable, Codable, Equatable, Hashable, Sendable {
    case gymRun = "gym_run"
    case cookingDinner = "cooking_dinner"
    case parkWalk = "park_walk"
    case readingWindDown = "reading_wind_down"
    case lateStudio = "late_studio"
}

public enum MeRoutineSlotKind: String, CaseIterable, Codable, Equatable, Sendable {
    case morningStart = "morning_start"
    case commuteOut = "commute_out"
    case daytimeAnchor = "daytime_anchor"
    case eveningAnchor = "evening_anchor"
    case sleepQuiet = "sleep_quiet"
}

public enum MeDayScrubStop: Int, CaseIterable, Equatable, Sendable {
    case morning0800 = 480
    case midday1300 = 780
    case evening1830 = 1110
    case night2300 = 1380

    public var minuteOfDay: Int { rawValue }

    public var clockLabel: String {
        switch self {
        case .morning0800: return "08:00"
        case .midday1300: return "13:00"
        case .evening1830: return "18:30"
        case .night2300: return "23:00"
        }
    }
}

public struct MeHorizonRhythmConfig: Codable, Equatable, Sendable {
    public var primaryPlaceId: String?
    public var gpsAutoUpdateOptIn: Bool
    public var wakeMinuteOfDay: Int
    public var morningVibe: MeMorningVibe
    public var commuteMode: MeCommuteMode
    public var daytimeAnchor: MeDaytimeAnchor
    public var daytimeStartMinute: Int
    public var daytimeEndMinute: Int
    public var secondaryDaytimePlaceId: String?
    public var eveningAnchors: [MeEveningAnchor]
    public var slowerWeekends: Bool
    public var sleepStartMinute: Int
    public var gentleFriendChimes: Bool
    public var homeBuildingId: String

    private enum CodingKeys: String, CodingKey {
        case primaryPlaceId
        case gpsAutoUpdateOptIn
        case wakeMinuteOfDay
        case morningVibe
        case commuteMode
        case daytimeAnchor
        case daytimeStartMinute
        case daytimeEndMinute
        case secondaryDaytimePlaceId
        case eveningAnchors
        case slowerWeekends
        case sleepStartMinute
        case gentleFriendChimes
        case homeBuildingId
    }

    public init(
        primaryPlaceId: String? = nil,
        gpsAutoUpdateOptIn: Bool = false,
        wakeMinuteOfDay: Int = 450,
        morningVibe: MeMorningVibe = .coffeeRun,
        commuteMode: MeCommuteMode = .walk,
        daytimeAnchor: MeDaytimeAnchor = .studioWorkshop,
        daytimeStartMinute: Int = 570,
        daytimeEndMinute: Int = 1050,
        secondaryDaytimePlaceId: String? = nil,
        eveningAnchors: [MeEveningAnchor] = [.cookingDinner, .readingWindDown],
        slowerWeekends: Bool = true,
        sleepStartMinute: Int = 1350,
        gentleFriendChimes: Bool = true,
        homeBuildingId: String = ""
    ) {
        self.primaryPlaceId = primaryPlaceId
        self.gpsAutoUpdateOptIn = gpsAutoUpdateOptIn
        self.wakeMinuteOfDay = wakeMinuteOfDay
        self.morningVibe = morningVibe
        self.commuteMode = commuteMode
        self.daytimeAnchor = daytimeAnchor
        self.daytimeStartMinute = daytimeStartMinute
        self.daytimeEndMinute = daytimeEndMinute
        self.secondaryDaytimePlaceId = secondaryDaytimePlaceId
        self.eveningAnchors = eveningAnchors
        self.slowerWeekends = slowerWeekends
        self.sleepStartMinute = sleepStartMinute
        self.gentleFriendChimes = gentleFriendChimes
        self.homeBuildingId = homeBuildingId
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.primaryPlaceId = try c.decodeIfPresent(String.self, forKey: .primaryPlaceId)
        self.gpsAutoUpdateOptIn = try c.decodeIfPresent(Bool.self, forKey: .gpsAutoUpdateOptIn) ?? false
        self.wakeMinuteOfDay = try c.decodeIfPresent(Int.self, forKey: .wakeMinuteOfDay) ?? 450
        self.morningVibe = try c.decodeIfPresent(MeMorningVibe.self, forKey: .morningVibe) ?? .coffeeRun
        self.commuteMode = try c.decodeIfPresent(MeCommuteMode.self, forKey: .commuteMode) ?? .walk
        self.daytimeAnchor = try c.decodeIfPresent(MeDaytimeAnchor.self, forKey: .daytimeAnchor) ?? .studioWorkshop
        self.daytimeStartMinute = try c.decodeIfPresent(Int.self, forKey: .daytimeStartMinute) ?? 570
        self.daytimeEndMinute = try c.decodeIfPresent(Int.self, forKey: .daytimeEndMinute) ?? 1050
        self.secondaryDaytimePlaceId = try c.decodeIfPresent(String.self, forKey: .secondaryDaytimePlaceId)
        self.eveningAnchors =
            try c.decodeIfPresent([MeEveningAnchor].self, forKey: .eveningAnchors)
            ?? [.cookingDinner, .readingWindDown]
        self.slowerWeekends = try c.decodeIfPresent(Bool.self, forKey: .slowerWeekends) ?? true
        self.sleepStartMinute = try c.decodeIfPresent(Int.self, forKey: .sleepStartMinute) ?? 1350
        self.gentleFriendChimes = try c.decodeIfPresent(Bool.self, forKey: .gentleFriendChimes) ?? true
        self.homeBuildingId = try c.decodeIfPresent(String.self, forKey: .homeBuildingId) ?? ""
    }

    public func toggleEveningAnchor(_ anchor: MeEveningAnchor) -> MeHorizonRhythmConfig {
        var copy = self
        if copy.eveningAnchors.contains(anchor) {
            if copy.eveningAnchors.count > 1 {
                copy.eveningAnchors.removeAll { $0 == anchor }
            }
        } else {
            copy.eveningAnchors.append(anchor)
        }
        return copy
    }
}

public struct MeDailyOverride: Codable, Equatable, Sendable {
    public let placeIdOverride: String?
    public let daytimeAnchorOverride: MeDaytimeAnchor?
    public let eveningAnchorOverride: MeEveningAnchor?
    public let summaryLabel: String
    public let expiresAtMs: Int64

    public init(
        placeIdOverride: String? = nil,
        daytimeAnchorOverride: MeDaytimeAnchor? = nil,
        eveningAnchorOverride: MeEveningAnchor? = nil,
        summaryLabel: String = "",
        expiresAtMs: Int64 = 0
    ) {
        self.placeIdOverride = placeIdOverride
        self.daytimeAnchorOverride = daytimeAnchorOverride
        self.eveningAnchorOverride = eveningAnchorOverride
        self.summaryLabel = summaryLabel
        self.expiresAtMs = expiresAtMs
    }

    public func isActive(at nowMs: Int64) -> Bool {
        nowMs < expiresAtMs
    }
}

/// Zero-LLM, zero-folder-back-edge natural language place & rhythm override parser for `"Me"`.
public enum MeZeroLlmOverrideParser: Sendable {
    public static let defaultPreviewPlaceId = "us/nyc/brooklyn/williamsburg"
    public static let dailyOverrideTtlMs: Int64 = 16 * 3_600_000

    public struct PlaceEntry: Equatable, Sendable {
        public let id: String
        public let name: String
        public let foldedName: String
        public let tier: Int

        public init(id: String, name: String, foldedName: String, tier: Int) {
            self.id = id
            self.name = name
            self.foldedName = foldedName
            self.tier = tier
        }
    }

    private static let narrativePastMarkers: Set<String> = [
        "yesterday", "last", "remember", "dreamed", "couldnt", "missed", "ago", "when", "used"
    ]

    private static let prefixCues: [String] = [
        "im in ", "i am in ", "staying in ", "visiting "
    ]

    private static let substringCues: [String] = [
        "working from ", "wfh today", "at a cafe", "at the cafe",
        "at the studio", "at the office", "park walk tonight", "at the gym",
        "late studio tonight"
    ]

    private static let defaultPlaceEntries: [PlaceEntry] = [
        PlaceEntry(
            id: "ch/bernese_oberland/lauterbrunnen", name: "Lauterbrunnen", foldedName: "lauterbrunnen", tier: 3),
        PlaceEntry(id: "us/nyc/brooklyn/williamsburg", name: "Williamsburg", foldedName: "williamsburg", tier: 3),
        PlaceEntry(id: "us/nyc/brooklyn/park_slope", name: "Park Slope", foldedName: "park slope", tier: 3),
        PlaceEntry(id: "mx/cdmx/roma_norte", name: "Roma Norte", foldedName: "roma norte", tier: 3),
        PlaceEntry(id: "ma/marrakech/medina/jemaa", name: "Marrakech", foldedName: "marrakech", tier: 1),
        PlaceEntry(id: "ca/vancouver/kitsilano", name: "Kitsilano", foldedName: "kitsilano", tier: 3),
        PlaceEntry(id: "ca/montreal/mile_end", name: "Mile End", foldedName: "mile end", tier: 3),
        PlaceEntry(id: "us/nyc/manhattan/midtown", name: "Midtown", foldedName: "midtown", tier: 3),
        PlaceEntry(id: "ca/vancouver/gastown", name: "Gastown", foldedName: "gastown", tier: 3),
        PlaceEntry(id: "pt/lisbon/alfama", name: "Alfama", foldedName: "alfama", tier: 3),
        PlaceEntry(id: "pt/lisbon", name: "Lisbon", foldedName: "lisbon", tier: 1),
        PlaceEntry(id: "mx/oaxaca", name: "Oaxaca", foldedName: "oaxaca", tier: 1),
        PlaceEntry(id: "jp/kyoto/higashiyama/gion", name: "Gion", foldedName: "gion", tier: 3),
        PlaceEntry(id: "jp/kyoto", name: "Kyoto", foldedName: "kyoto", tier: 1),
        PlaceEntry(id: "id/bali/ubud", name: "Ubud", foldedName: "ubud", tier: 3),
        PlaceEntry(id: "us/vermont/stowe", name: "Stowe", foldedName: "stowe", tier: 3)
    ]

    public static func placeName(forId placeId: String?) -> String? {
        guard let placeId else { return nil }
        return defaultPlaceEntries.first { $0.id == placeId }?.name
            ?? placeId.split(separator: "/").last.map {
                $0.replacingOccurrences(of: "_", with: " ").capitalized
            }
    }

    public static func parse(
        rawText: String,
        nowMs: Int64,
        customPlaces: [PlaceEntry]? = nil
    ) -> MeDailyOverride? {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed.count > 96 || isProtectedNote(trimmed) { return nil }
        let folded = foldToken(trimmed)
        let words = folded.split(separator: " ").map(String.init)
        if words.count < 2 || words.count > 10 { return nil }
        if words.contains(where: { narrativePastMarkers.contains($0) }) { return nil }
        guard hasExplicitOverrideCue(folded) else { return nil }

        let dayAnchor = matchDayAnchorPhrase(folded)
        let eveAnchor = matchEveningAnchorPhrase(folded)
        let place = matchPlaceInUtterance(folded, entries: customPlaces ?? defaultPlaceEntries)
        if place == nil && dayAnchor == nil && eveAnchor == nil { return nil }

        var parts: [String] = []
        if let place { parts.append(place.name) }
        if let dayAnchor { parts.append(dayAnchorShortLabel(dayAnchor)) }
        if let eveAnchor { parts.append(eveningAnchorShortLabel(eveAnchor)) }
        return MeDailyOverride(
            placeIdOverride: place?.id,
            daytimeAnchorOverride: dayAnchor,
            eveningAnchorOverride: eveAnchor,
            summaryLabel: parts.joined(separator: " · "),
            expiresAtMs: nowMs + dailyOverrideTtlMs
        )
    }

    private static func isProtectedNote(_ trimmed: String) -> Bool {
        trimmed.lowercased().hasPrefix("note:") || trimmed.contains("#") || trimmed.contains("@")
    }

    private static func hasExplicitOverrideCue(_ folded: String) -> Bool {
        if prefixCues.contains(where: { folded.hasPrefix($0) }) { return true }
        if folded.hasPrefix("in ") && (folded.contains(" today") || folded.contains(" tonight")) {
            return true
        }
        return substringCues.contains { folded.contains($0) }
    }

    private static func matchDayAnchorPhrase(_ folded: String) -> MeDaytimeAnchor? {
        if folded.contains("cafe") || folded.contains("coffee shop") { return .cafe }
        if folded.contains("work from home") || folded.contains("working from home")
            || folded.contains("wfh")
        {
            return .workFromHome
        }
        if !folded.contains("late studio")
            && (folded.contains("studio") || folded.contains("workshop"))
        {
            return .studioWorkshop
        }
        if folded.contains("office") { return .office }
        if folded.contains("campus") || folded.contains("library") { return .schoolCampus }
        if folded.contains("clinic") || folded.contains("hospital") { return .clinicShift }
        if folded.contains("outdoors") { return .outdoors }
        return nil
    }

    private static func matchEveningAnchorPhrase(_ folded: String) -> MeEveningAnchor? {
        if folded.contains("late studio") { return .lateStudio }
        if folded.contains("park walk") { return .parkWalk }
        if folded.contains("at the gym") || folded.contains("gym tonight") { return .gymRun }
        return nil
    }

    private static func matchPlaceInUtterance(
        _ foldedUtterance: String,
        entries: [PlaceEntry]
    ) -> PlaceEntry? {
        let padded = " \(foldedUtterance) "
        return entries.first { padded.contains(" \($0.foldedName) ") }
    }

    private static func dayAnchorShortLabel(_ anchor: MeDaytimeAnchor) -> String {
        switch anchor {
        case .workFromHome: return "Work from Home"
        case .office: return "Office"
        case .schoolCampus: return "Campus"
        case .studioWorkshop: return "Studio"
        case .cafe: return "Cafe"
        case .clinicShift: return "Clinic"
        case .outdoors: return "Outdoors"
        }
    }

    private static func eveningAnchorShortLabel(_ anchor: MeEveningAnchor) -> String {
        switch anchor {
        case .gymRun: return "Gym"
        case .cookingDinner: return "Dinner"
        case .parkWalk: return "Park Walk"
        case .readingWindDown: return "Reading"
        case .lateStudio: return "Late Studio"
        }
    }

    public static func foldToken(_ raw: String) -> String {
        let decomposed = raw.lowercased().folding(options: .diacriticInsensitive, locale: .current)
            .replacingOccurrences(of: "’", with: "")
            .replacingOccurrences(of: "'", with: "")
        var chars: [Character] = []
        var lastWasSpace = true
        for ch in decomposed {
            if ch.isASCII && (ch.isLetter || ch.isNumber) {
                chars.append(ch)
                lastWasSpace = false
            } else if !lastWasSpace {
                chars.append(" ")
                lastWasSpace = true
            }
        }
        return String(chars).trimmingCharacters(in: .whitespaces)
    }
}
