import Foundation
import SwiftUI
import VipiCore

/// Paired `+0.5` Living Horizon watercolor sky gradient stops for each free App Theme.
struct HorizonWatercolorPalette: Equatable, Hashable, Sendable {
    let skyTopHex: UInt32
    let skyMidHex: UInt32
    let skyHorizonHex: UInt32
    let sunOrbHex: UInt32

    var skyTop: Color { MeSpaceColorMath.color(fromHex: skyTopHex) }
    var skyMid: Color { MeSpaceColorMath.color(fromHex: skyMidHex) }
    var skyHorizon: Color { MeSpaceColorMath.color(fromHex: skyHorizonHex) }
    var sunOrb: Color { MeSpaceColorMath.color(fromHex: sunOrbHex) }
}

/// Resolved semantic colors for Floor `-1` surfaces, with optional Sanctuary Mode desaturation.
struct MeThemeResolvedColors: Sendable {
    let canvas: Color
    let surface: Color
    let accentSwatch: Color
    let actionFill: Color
    let onAction: Color
    let ink: Color
    let secondaryInk: Color
    let botCardFill: Color
    let noteBubbleFill: Color
    let separator: Color
    let horizonSky: HorizonWatercolorPalette
    let isDark: Bool
}

enum MeSpaceColorMath: Sendable {
    static func color(fromHex hex: UInt32) -> Color {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        return Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
    }

    static func blendHex(_ a: UInt32, _ b: UInt32, t: Double) -> Color {
        let clamped = min(max(t, 0.0), 1.0)
        let ar = Double((a >> 16) & 0xFF) / 255.0
        let ag = Double((a >> 8) & 0xFF) / 255.0
        let ab = Double(a & 0xFF) / 255.0
        let br = Double((b >> 16) & 0xFF) / 255.0
        let bg = Double((b >> 8) & 0xFF) / 255.0
        let bb = Double(b & 0xFF) / 255.0
        return Color(
            .sRGB,
            red: ar + (br - ar) * clamped,
            green: ag + (bg - ag) * clamped,
            blue: ab + (bb - ab) * clamped,
            opacity: 1.0
        )
    }
}

/// Free-for-everyone App Themes living inside Floor `-1` `"Me"`, paired 1:1 with `+0.5` Living
/// Horizon watercolor sky palettes.
enum MeSpaceAppTheme: String, CaseIterable, Codable, Equatable, Hashable, Identifiable, Sendable {
    case guavaCream = "guava_cream"
    case warmEspresso = "warm_espresso"
    case cedarDusk = "cedar_dusk"
    case mistPaper = "mist_paper"

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .guavaCream: return String(localized: "Guava Cream")
        case .warmEspresso: return String(localized: "Warm Espresso")
        case .cedarDusk: return String(localized: "Cedar Dusk")
        case .mistPaper: return String(localized: "Mist Paper")
        }
    }

    var isDark: Bool {
        switch self {
        case .guavaCream, .mistPaper: return false
        case .warmEspresso, .cedarDusk: return true
        }
    }

    var canvasHex: UInt32 {
        switch self {
        case .guavaCream: return 0xFAF7F2
        case .warmEspresso: return 0x1E1916
        case .cedarDusk: return 0x231F24
        case .mistPaper: return 0xF3F5F4
        }
    }

    var surfaceHex: UInt32 {
        switch self {
        case .guavaCream: return 0xFFFDF9
        case .warmEspresso: return 0x2A231F
        case .cedarDusk: return 0x2F2931
        case .mistPaper: return 0xFCFDFC
        }
    }

    var accentSwatchHex: UInt32 {
        switch self {
        case .guavaCream: return 0xD95B5B
        case .warmEspresso: return 0xE8847C
        case .cedarDusk: return 0xE59882
        case .mistPaper: return 0xB85252
        }
    }

    var actionFillHex: UInt32 {
        switch self {
        case .guavaCream: return 0xC24141
        case .warmEspresso: return 0xE8847C
        case .cedarDusk: return 0xE59882
        case .mistPaper: return 0xB85252
        }
    }

    var onActionHex: UInt32 {
        switch self {
        case .guavaCream: return 0xFAF7F2
        case .warmEspresso: return 0x1E1916
        case .cedarDusk: return 0x231F24
        case .mistPaper: return 0xFCFDFC
        }
    }

    var inkHex: UInt32 {
        switch self {
        case .guavaCream: return 0x1C1917
        case .warmEspresso: return 0xF7F1EA
        case .cedarDusk: return 0xF6EFEA
        case .mistPaper: return 0x1B201E
        }
    }

    var secondaryInkHex: UInt32 {
        switch self {
        case .guavaCream: return 0x57534E
        case .warmEspresso: return 0xC8BBB0
        case .cedarDusk: return 0xC9BDC6
        case .mistPaper: return 0x4D5753
        }
    }

    var botCardHex: UInt32 {
        switch self {
        case .guavaCream: return 0xF1EBE3
        case .warmEspresso: return 0x332A25
        case .cedarDusk: return 0x39313B
        case .mistPaper: return 0xE5EAE8
        }
    }

    var noteBubbleHex: UInt32 {
        switch self {
        case .guavaCream: return 0xF9E2DC
        case .warmEspresso: return 0x4A2E2B
        case .cedarDusk: return 0x4D3538
        case .mistPaper: return 0xEFE1DF
        }
    }

    var separatorHex: UInt32 {
        switch self {
        case .guavaCream: return 0xE2D9CE
        case .warmEspresso: return 0x473C35
        case .cedarDusk: return 0x4C424F
        case .mistPaper: return 0xD3DBD8
        }
    }

    var horizonSky: HorizonWatercolorPalette {
        switch self {
        case .guavaCream:
            return HorizonWatercolorPalette(
                skyTopHex: 0xF5C6B8,
                skyMidHex: 0xF9DFD1,
                skyHorizonHex: 0xFAF7F2,
                sunOrbHex: 0xD95B5B
            )
        case .warmEspresso:
            return HorizonWatercolorPalette(
                skyTopHex: 0x231E29,
                skyMidHex: 0x3B2B2D,
                skyHorizonHex: 0x1E1916,
                sunOrbHex: 0xF2B880
            )
        case .cedarDusk:
            return HorizonWatercolorPalette(
                skyTopHex: 0x2D2638,
                skyMidHex: 0x4A333B,
                skyHorizonHex: 0x231F24,
                sunOrbHex: 0xE59882
            )
        case .mistPaper:
            return HorizonWatercolorPalette(
                skyTopHex: 0xD8E3DF,
                skyMidHex: 0xEDE3DC,
                skyHorizonHex: 0xF3F5F4,
                sunOrbHex: 0xD95B5B
            )
        }
    }

    func resolveColors(sanctuaryDesaturated: Bool = false) -> MeThemeResolvedColors {
        if !sanctuaryDesaturated {
            return MeThemeResolvedColors(
                canvas: MeSpaceColorMath.color(fromHex: canvasHex),
                surface: MeSpaceColorMath.color(fromHex: surfaceHex),
                accentSwatch: MeSpaceColorMath.color(fromHex: accentSwatchHex),
                actionFill: MeSpaceColorMath.color(fromHex: actionFillHex),
                onAction: MeSpaceColorMath.color(fromHex: onActionHex),
                ink: MeSpaceColorMath.color(fromHex: inkHex),
                secondaryInk: MeSpaceColorMath.color(fromHex: secondaryInkHex),
                botCardFill: MeSpaceColorMath.color(fromHex: botCardHex),
                noteBubbleFill: MeSpaceColorMath.color(fromHex: noteBubbleHex),
                separator: MeSpaceColorMath.color(fromHex: separatorHex),
                horizonSky: horizonSky,
                isDark: isDark
            )
        }
        let anchorHex: UInt32 = isDark ? 0x24201D : 0xF4EFE8
        let accentAnchorHex: UInt32 = isDark ? 0xB59E8D : 0x8C6E5D
        return MeThemeResolvedColors(
            canvas: MeSpaceColorMath.blendHex(canvasHex, anchorHex, t: 0.45),
            surface: MeSpaceColorMath.blendHex(surfaceHex, anchorHex, t: 0.30),
            accentSwatch: MeSpaceColorMath.blendHex(accentSwatchHex, accentAnchorHex, t: 0.40),
            actionFill: MeSpaceColorMath.blendHex(actionFillHex, accentAnchorHex, t: 0.35),
            onAction: MeSpaceColorMath.color(fromHex: onActionHex),
            ink: MeSpaceColorMath.color(fromHex: inkHex),
            secondaryInk: MeSpaceColorMath.color(fromHex: secondaryInkHex),
            botCardFill: MeSpaceColorMath.blendHex(botCardHex, anchorHex, t: 0.35),
            noteBubbleFill: MeSpaceColorMath.blendHex(noteBubbleHex, anchorHex, t: 0.40),
            separator: MeSpaceColorMath.color(fromHex: separatorHex),
            horizonSky: HorizonWatercolorPalette(
                skyTopHex: 0xDCCFC2,
                skyMidHex: 0xEAE1D7,
                skyHorizonHex: anchorHex,
                sunOrbHex: 0xC59B7B
            ),
            isDark: isDark
        )
    }

    func resolvedForAppearance(
        darkMode: Bool,
        sanctuaryDesaturated: Bool = false
    ) -> MeThemeResolvedColors {
        let base = resolveColors(sanctuaryDesaturated: sanctuaryDesaturated)
        guard darkMode && !isDark else { return base }
        return MeThemeResolvedColors(
            canvas: VipiDesign.canvas,
            surface: VipiDesign.surface,
            accentSwatch: VipiDesign.accent,
            actionFill: VipiDesign.highlight,
            onAction: VipiDesign.onHighlight,
            ink: VipiDesign.ink,
            secondaryInk: VipiDesign.secondary,
            botCardFill: VipiDesign.subdued,
            noteBubbleFill: VipiDesign.outgoing,
            separator: VipiDesign.separator,
            horizonSky: MeSpaceAppTheme.cedarDusk.horizonSky,
            isDark: true
        )
    }

    static func fromWire(_ raw: String?) -> MeSpaceAppTheme {
        guard let raw else { return .guavaCream }
        return MeSpaceAppTheme(rawValue: raw) ?? .guavaCream
    }
}

enum MeComposerMode: String, Codable, Equatable, Sendable {
    case note
    case checklist
}

enum MeTimelineEntryKind: String, Codable, Equatable, Sendable {
    case journalNote = "journal_note"
    case checklist = "checklist"
    case commandReceipt = "command_receipt"
    case promptCard = "prompt_card"
}

struct MeChecklistEntryItem: Codable, Equatable, Hashable, Sendable {
    var text: String
    var checked: Bool
}

struct MeTimelineEntry: Identifiable, Equatable, Sendable {
    let id: String
    let timestampMs: Int64
    let kind: MeTimelineEntryKind
    let text: String
    var checklistItems: [MeChecklistEntryItem]
    let protectedLiterals: [String]
    let cueChips: [MeBotCueChip]
    let disambiguationOptions: [MeBotIntent]
    let pendingConfirmIntent: MeBotIntent?
    let pendingConfirmSlots: MeBotSlots?
    let intentWire: String?
    let narrativeCaptured: Bool

    init(
        id: String,
        timestampMs: Int64,
        kind: MeTimelineEntryKind,
        text: String,
        checklistItems: [MeChecklistEntryItem] = [],
        protectedLiterals: [String] = [],
        cueChips: [MeBotCueChip] = [],
        disambiguationOptions: [MeBotIntent] = [],
        pendingConfirmIntent: MeBotIntent? = nil,
        pendingConfirmSlots: MeBotSlots? = nil,
        intentWire: String? = nil,
        narrativeCaptured: Bool = false
    ) {
        self.id = id
        self.timestampMs = timestampMs
        self.kind = kind
        self.text = text
        self.checklistItems = checklistItems
        self.protectedLiterals = protectedLiterals
        self.cueChips = cueChips
        self.disambiguationOptions = disambiguationOptions
        self.pendingConfirmIntent = pendingConfirmIntent
        self.pendingConfirmSlots = pendingConfirmSlots
        self.intentWire = intentWire
        self.narrativeCaptured = narrativeCaptured
    }
}

enum MeDirectoryDestination: String, CaseIterable, Equatable, Identifiable, Sendable {
    case setupWizard = "setup_wizard"
    case appThemes = "app_themes"
    case mirror = "mirror"
    case aloneTime = "alone_time"
    case routineAndEtiquette = "routine_and_etiquette"
    case customSounds = "custom_sounds"
    case learnedPhrases = "learned_phrases"
    case historyBackup = "history_backup"
    case deleteAccount = "delete_account"

    var id: String { rawValue }
}

enum MeThemeCommandParser: Sendable {
    private static let commandVerbs: Set<String> = [
        "theme", "switch", "set", "use", "palette", "apply"
    ]

    static func detectInlineThemeSwitch(
        rawText: String,
        knownLanguage: String,
        targetLanguage: String,
        contacts: [MeBotContact]
    ) -> MeSpaceAppTheme? {
        let utterance = MeBotNormalizer.normalize(
            rawText: rawText,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            learnedTypos: [:],
            contacts: contacts
        )
        let narrative = MeBotClassifier.evaluateNarrativeGuard(
            utterance: utterance,
            contacts: contacts,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            isHoldingToReveal: false
        )
        if narrative.forceJournalCapture { return nil }
        let tokens = utterance.canonicalTokens
        if tokens.isEmpty || tokens.count > 6 { return nil }
        if !tokens.contains(where: { commandVerbs.contains($0) }) { return nil }
        let joined = utterance.foldedText
        if joined.contains("guava cream") || (tokens.contains("guava") && tokens.contains("theme")) {
            return .guavaCream
        }
        if joined.contains("warm espresso") || tokens.contains("espresso") {
            return .warmEspresso
        }
        if joined.contains("cedar dusk") || tokens.contains("cedar") {
            return .cedarDusk
        }
        if joined.contains("mist paper") || tokens.contains("mist") {
            return .mistPaper
        }
        return nil
    }
}

struct PersistedRoutineWindowRecord: Codable {
    let kind: String
    let startMin: Int
    let endMin: Int
    let daysMask: Int
}

struct PersistedReminderRecord: Codable {
    let text: String
    let bucket: String
}

struct PersistedMeVaultRecord: Codable {
    let routineWindows: [PersistedRoutineWindowRecord]
    let routinePausedUntilMs: Int64?
    let routineSharingEnabled: Bool
    let messagePreviewsEnabled: Bool
    let practiceLanguage: String
    let customSoundMode: String
    let contactEtiquette: [String: String]
    let mutedContactsUntilMs: [String: Int64]
    let journalEntries: [String]
    let checklists: [[String]]
    let reminders: [PersistedReminderRecord]
}

struct PersistedMeTimelineRecord: Codable {
    let id: String
    let timestampMs: Int64
    let kind: String
    let text: String
    let checklistItems: [MeChecklistEntryItem]
    let intentWire: String?
    let narrativeCaptured: Bool
}

struct PersistedMeSpaceState: Codable {
    let version: Int
    let activeTheme: String
    let nextEntrySeq: Int
    var hasCompletedFirstRunWizard: Bool?
    var horizonRhythm: MeHorizonRhythmConfig?
    var activeDailyOverride: MeDailyOverride?
    let vault: PersistedMeVaultRecord
    let timeline: [PersistedMeTimelineRecord]
}

extension PersistedMeVaultRecord {
    static func encodeVault(_ v: MeBotVaultState) -> PersistedMeVaultRecord {
        let winRecords = v.routineWindows.values.map { spec in
            PersistedRoutineWindowRecord(
                kind: spec.kind.rawValue,
                startMin: spec.startMin,
                endMin: spec.endMin,
                daysMask: spec.daysMask
            )
        }
        var etiquetteRaw: [String: String] = [:]
        for (peerId, ov) in v.contactEtiquette { etiquetteRaw[peerId] = ov.rawValue }
        let remRecords = v.reminders.map {
            PersistedReminderRecord(text: $0.text, bucket: $0.bucket)
        }
        return PersistedMeVaultRecord(
            routineWindows: winRecords,
            routinePausedUntilMs: v.routinePausedUntilMs,
            routineSharingEnabled: v.routineSharingEnabled,
            messagePreviewsEnabled: v.messagePreviewsEnabled,
            practiceLanguage: v.practiceLanguage,
            customSoundMode: v.customSoundMode,
            contactEtiquette: etiquetteRaw,
            mutedContactsUntilMs: v.mutedContactsUntilMs,
            journalEntries: v.journalEntries,
            checklists: v.checklists,
            reminders: remRecords
        )
    }

    func toVaultState() -> MeBotVaultState {
        var windows: [RoutineWindowKind: RoutineWindowSpec] = [:]
        for w in routineWindows {
            if let kind = RoutineWindowKind(rawValue: w.kind) {
                windows[kind] = RoutineWindowSpec(
                    kind: kind,
                    startMin: w.startMin,
                    endMin: w.endMin,
                    daysMask: w.daysMask
                )
            }
        }
        var etiquette: [String: ContactEtiquetteOverride] = [:]
        for (peerId, raw) in contactEtiquette {
            if let ov = ContactEtiquetteOverride(rawValue: raw) { etiquette[peerId] = ov }
        }
        let mappedReminders = reminders.map {
            MeBotReminderEntry(text: $0.text, bucket: $0.bucket)
        }
        return MeBotVaultState(
            routineWindows: windows,
            routinePausedUntilMs: routinePausedUntilMs,
            routineSharingEnabled: routineSharingEnabled,
            messagePreviewsEnabled: messagePreviewsEnabled,
            practiceLanguage: practiceLanguage,
            customSoundMode: customSoundMode,
            contactEtiquette: etiquette,
            mutedContactsUntilMs: mutedContactsUntilMs,
            journalEntries: journalEntries,
            checklists: checklists,
            reminders: mappedReminders
        )
    }
}

extension PersistedMeTimelineRecord {
    static func encodeTimeline(_ timeline: [MeTimelineEntry]) -> [PersistedMeTimelineRecord] {
        timeline.map { item in
            PersistedMeTimelineRecord(
                id: item.id,
                timestampMs: item.timestampMs,
                kind: item.kind.rawValue,
                text: item.text,
                checklistItems: item.checklistItems,
                intentWire: item.intentWire,
                narrativeCaptured: item.narrativeCaptured
            )
        }
    }

    static func decodeTimeline(_ records: [PersistedMeTimelineRecord]) -> [MeTimelineEntry] {
        records.map { rec in
            MeTimelineEntry(
                id: rec.id,
                timestampMs: rec.timestampMs,
                kind: MeTimelineEntryKind(rawValue: rec.kind) ?? .journalNote,
                text: rec.text,
                checklistItems: rec.checklistItems,
                protectedLiterals: MeBotImmersionRenderer.extractProtectedLiterals(rec.text),
                intentWire: rec.intentWire,
                narrativeCaptured: rec.narrativeCaptured
            )
        }
    }
}
