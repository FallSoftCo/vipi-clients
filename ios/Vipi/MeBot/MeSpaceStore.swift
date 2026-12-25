import Foundation
import Observation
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
        case .guavaCream:
            return String(localized: "Guava Cream")
        case .warmEspresso:
            return String(localized: "Warm Espresso")
        case .cedarDusk:
            return String(localized: "Cedar Dusk")
        case .mistPaper:
            return String(localized: "Mist Paper")
        }
    }

    var isDark: Bool {
        switch self {
        case .guavaCream, .mistPaper:
            return false
        case .warmEspresso, .cedarDusk:
            return true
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
        if narrative.forceJournalCapture {
            return nil
        }
        let tokens = utterance.canonicalTokens
        if tokens.isEmpty || tokens.count > 6 {
            return nil
        }
        if !tokens.contains(where: { commandVerbs.contains($0) }) {
            return nil
        }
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

private struct PersistedRoutineWindowRecord: Codable {
    let kind: String
    let startMin: Int
    let endMin: Int
    let daysMask: Int
}

private struct PersistedReminderRecord: Codable {
    let text: String
    let bucket: String
}

private struct PersistedMeVaultRecord: Codable {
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

private struct PersistedMeTimelineRecord: Codable {
    let id: String
    let timestampMs: Int64
    let kind: String
    let text: String
    let checklistItems: [MeChecklistEntryItem]
    let intentWire: String?
    let narrativeCaptured: Bool
}

private struct PersistedMeSpaceState: Codable {
    let version: Int
    let activeTheme: String
    let nextEntrySeq: Int
    let vault: PersistedMeVaultRecord
    let timeline: [PersistedMeTimelineRecord]
}

@MainActor
private final class WeakMeSpaceStoreBox {
    weak var store: MeSpaceStore?
    init(_ store: MeSpaceStore) {
        self.store = store
    }
}

/// Local offline-only state & persistence store for Floor `-1` `"Me"`.
///
/// Backed directly by `VipiCore.MeBotEngine` (`100%` offline, zero LLM, zero network) with 15-step
/// Undo, capture-first Journal & Checklist, free App Themes paired with Horizon watercolor
/// palettes, iCloud backup exclusion, and zero-residue wipe on account deletion.
@MainActor
@Observable
final class MeSpaceStore {
    static let directoryName = "MeSpace"
    static let stateFileName = "me-space-state-v1.json"
    static let activeThemeDefaultsKey = "me_space.active_theme_v1"
    private static let schemaVersion = 1
    private static let maxTimelineEntries = 250
    private static var liveStores: [WeakMeSpaceStoreBox] = []

    private let baseDirectory: URL
    private let defaults: UserDefaults
    private let clockMs: () -> Int64
    private var nextEntrySeq = 1
    private var timelineUndoSnapshots: [[MeTimelineEntry]] = []

    private(set) var engine: MeBotEngine
    private(set) var activeTheme: MeSpaceAppTheme = .guavaCream
    private(set) var composerMode: MeComposerMode = .note
    private(set) var timeline: [MeTimelineEntry] = []
    private(set) var vaultState: MeBotVaultState
    private(set) var dialogueState: MeBotDialogueState
    private(set) var undoDepth = 0
    private(set) var isHoldingToReveal = false
    private(set) var activeSheetId: String?
    private(set) var isDirectoryOpen = false
    private(set) var isThemePickerOpen = false
    private(set) var lastTurnResult: MeBotTurnResult?

    var stateDirectoryURL: URL {
        baseDirectory.appendingPathComponent(Self.directoryName, isDirectory: true)
    }

    var stateFileURL: URL {
        stateDirectoryURL.appendingPathComponent(Self.stateFileName, isDirectory: false)
    }

    init(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        knownLanguage: String = "en",
        targetLanguage: String = "es",
        initialContacts: [MeBotContact] = [],
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) }
    ) {
        self.baseDirectory = baseDirectory
        self.defaults = defaults
        self.clockMs = clockMs
        let initialEngine = MeBotEngine(
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            initialContacts: initialContacts
        )
        self.engine = initialEngine
        self.vaultState = initialEngine.vault
        self.dialogueState = initialEngine.dialogueState
        Self.registerInstance(self)
        loadFromDisk()
    }

    func setComposerMode(_ mode: MeComposerMode) {
        composerMode = mode
    }

    func setHoldingToReveal(_ holding: Bool) {
        isHoldingToReveal = holding
    }

    func openDirectory() {
        isDirectoryOpen = true
    }

    func dismissDirectory() {
        isDirectoryOpen = false
    }

    func openThemePicker() {
        isThemePickerOpen = true
    }

    func dismissThemePicker() {
        isThemePickerOpen = false
    }

    func dismissActiveSheet() {
        activeSheetId = nil
    }

    func resolveChrome(_ key: String, literalArg: String? = nil) -> String {
        MeBotImmersionRenderer.resolveChromeString(
            key: key,
            knownLanguage: engine.knownLanguage,
            targetLanguage: engine.targetLanguage,
            isHoldingToReveal: isHoldingToReveal,
            literalArg: literalArg
        )
    }

    func selectTheme(_ theme: MeSpaceAppTheme, nowMs: Int64? = nil, appendReceipt: Bool = true) {
        let timestamp = nowMs ?? clockMs()
        let changed = activeTheme != theme
        activeTheme = theme
        defaults.set(theme.rawValue, forKey: Self.activeThemeDefaultsKey)
        if changed && appendReceipt {
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(timestamp),
                    timestampMs: timestamp,
                    kind: .commandReceipt,
                    text: theme.rawValue,
                    intentWire: "app_theme_switch"
                )
            )
        }
        persistToDisk()
    }

    @discardableResult
    func processTurn(_ rawText: String, nowMs: Int64? = nil) -> MeBotTurnResult? {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let timestamp = nowMs ?? clockMs()

        if let inlineTheme = MeThemeCommandParser.detectInlineThemeSwitch(
            rawText: trimmed,
            knownLanguage: engine.knownLanguage,
            targetLanguage: engine.targetLanguage,
            contacts: engine.contacts
        ) {
            selectTheme(inlineTheme, nowMs: timestamp, appendReceipt: true)
            return nil
        }

        let preTimeline = timeline
        let preUndoDepth = engine.undoDepth
        let result = engine.processInput(
            trimmed,
            nowMs: timestamp,
            isHoldingToReveal: isHoldingToReveal
        )
        applyEngineTurnResult(
            rawText: trimmed,
            result: result,
            preTimeline: preTimeline,
            preUndoDepth: preUndoDepth,
            nowMs: timestamp
        )
        return result
    }

    @discardableResult
    func submitChecklist(_ rawItems: [String], nowMs: Int64? = nil) -> MeBotTurnResult? {
        let cleaned =
            rawItems
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        guard !cleaned.isEmpty else { return nil }
        let timestamp = nowMs ?? clockMs()
        let preTimeline = timeline
        let preUndoDepth = engine.undoDepth
        let result = engine.handleStructuredChip(
            intent: .createChecklist,
            slotPatch: MeBotSlots(checklistItems: cleaned),
            nowMs: timestamp
        )
        recordUndoTimelineIfPushed(
            preTimeline: preTimeline,
            preUndoDepth: preUndoDepth,
            postUndoDepth: result.undoDepth
        )
        appendEntry(
            MeTimelineEntry(
                id: nextEntryId(timestamp),
                timestampMs: timestamp,
                kind: .checklist,
                text: cleaned.joined(separator: ", "),
                checklistItems: cleaned.map { MeChecklistEntryItem(text: $0, checked: false) },
                intentWire: MeBotIntent.createChecklist.rawValue
            )
        )
        syncFromEngine(result)
        persistToDisk()
        return result
    }

    func toggleChecklistItem(entryId: String, itemIndex: Int) {
        guard let rowIdx = timeline.firstIndex(where: { $0.id == entryId }),
            timeline[rowIdx].checklistItems.indices.contains(itemIndex)
        else {
            return
        }
        timeline[rowIdx].checklistItems[itemIndex].checked.toggle()
        persistToDisk()
    }

    @discardableResult
    func confirmStructuredIntent(
        _ intent: MeBotIntent,
        slotPatch: MeBotSlots = MeBotSlots(),
        nowMs: Int64? = nil
    ) -> MeBotTurnResult {
        let timestamp = nowMs ?? clockMs()
        let preTimeline = timeline
        let preUndoDepth = engine.undoDepth
        let result = engine.handleStructuredChip(
            intent: intent,
            slotPatch: slotPatch,
            nowMs: timestamp
        )
        applyEngineTurnResult(
            rawText: intent.rawValue,
            result: result,
            preTimeline: preTimeline,
            preUndoDepth: preUndoDepth,
            nowMs: timestamp
        )
        return result
    }

    func keepPromptAsJournalNote(promptEntryId: String, originalText: String, nowMs: Int64? = nil) {
        timeline.removeAll { $0.id == promptEntryId }
        _ = processTurn("note: \(originalText)", nowMs: nowMs)
    }

    func activateCueChip(
        entry: MeTimelineEntry,
        chip: MeBotCueChip,
        nowMs: Int64? = nil,
        onOpenPeerChat: (String) -> Void = { _ in }
    ) {
        let timestamp = nowMs ?? clockMs()
        switch chip.kind {
        case .makeChecklist:
            let parts = entry.text
                .components(separatedBy: CharacterSet(charactersIn: ",;\n"))
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
            _ = submitChecklist(parts.isEmpty ? [entry.text] : parts, nowMs: timestamp)
        case .remindMe:
            _ = confirmStructuredIntent(
                .setReminder,
                slotPatch: MeBotSlots(reminderText: entry.text, reminderWhenBucket: "tonight"),
                nowMs: timestamp
            )
        case .openChat:
            if !chip.payload.isEmpty {
                onOpenPeerChat(chip.payload)
            }
        case .languageLookup:
            _ = confirmStructuredIntent(
                .languageLookup,
                slotPatch: MeBotSlots(lookupQuery: entry.text),
                nowMs: timestamp
            )
        }
    }

    @discardableResult
    func undoLast(nowMs: Int64? = nil) -> MeBotTurnResult {
        let timestamp = nowMs ?? clockMs()
        let hadUndo = engine.undoDepth > 0
        let result = engine.handleStructuredChip(intent: .undoLast, nowMs: timestamp)
        if hadUndo {
            if let restored = timelineUndoSnapshots.popLast() {
                timeline = restored
            }
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(timestamp),
                    timestampMs: timestamp,
                    kind: .commandReceipt,
                    text: MeBotIntent.undoLast.rawValue,
                    intentWire: MeBotIntent.undoLast.rawValue
                )
            )
        }
        syncFromEngine(result)
        persistToDisk()
        return result
    }

    private func applyEngineTurnResult(
        rawText: String,
        result: MeBotTurnResult,
        preTimeline: [MeTimelineEntry],
        preUndoDepth: Int,
        nowMs: Int64
    ) {
        if result.intent == .undoLast {
            if preUndoDepth > 0, let restored = timelineUndoSnapshots.popLast() {
                timeline = restored
            }
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(nowMs),
                    timestampMs: nowMs,
                    kind: .commandReceipt,
                    text: MeBotIntent.undoLast.rawValue,
                    intentWire: MeBotIntent.undoLast.rawValue
                )
            )
            syncFromEngine(result)
            persistToDisk()
            return
        }

        recordUndoTimelineIfPushed(
            preTimeline: preTimeline,
            preUndoDepth: preUndoDepth,
            postUndoDepth: result.undoDepth
        )

        if result.intent == .journalCapture {
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(nowMs),
                    timestampMs: nowMs,
                    kind: .journalNote,
                    text: rawText,
                    protectedLiterals: MeBotImmersionRenderer.extractProtectedLiterals(rawText),
                    cueChips: Array(result.cueChips.prefix(2)),
                    intentWire: result.intent.rawValue,
                    narrativeCaptured: result.narrativeCaptured
                )
            )
        } else if result.intent == .createChecklist && result.dialogueState == .executed {
            let items = result.slots.checklistItems.isEmpty ? [rawText] : result.slots.checklistItems
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(nowMs),
                    timestampMs: nowMs,
                    kind: .checklist,
                    text: items.joined(separator: ", "),
                    checklistItems: items.map { MeChecklistEntryItem(text: $0, checked: false) },
                    intentWire: result.intent.rawValue
                )
            )
        } else if result.dialogueState == .awaitingDisambiguation
            || result.dialogueState == .awaitingConfirm
            || result.dialogueState == .awaitingSlot
        {
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(nowMs),
                    timestampMs: nowMs,
                    kind: .promptCard,
                    text: rawText,
                    disambiguationOptions: result.disambiguationOptions,
                    pendingConfirmIntent: result.intent,
                    pendingConfirmSlots: result.slots,
                    intentWire: result.intent.rawValue
                )
            )
        } else {
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(nowMs),
                    timestampMs: nowMs,
                    kind: .commandReceipt,
                    text: formatReceiptSummary(result),
                    intentWire: result.intent.rawValue
                )
            )
        }

        if result.tier == .tier2Sheet, let sheetId = result.sheetId {
            activeSheetId = sheetId
        }
        syncFromEngine(result)
        persistToDisk()
    }

    private func recordUndoTimelineIfPushed(
        preTimeline: [MeTimelineEntry],
        preUndoDepth: Int,
        postUndoDepth: Int
    ) {
        let wrappedAtCap =
            preUndoDepth == MeBotEngine.maxUndoSteps && postUndoDepth == MeBotEngine.maxUndoSteps
        if postUndoDepth > preUndoDepth || wrappedAtCap {
            if timelineUndoSnapshots.count >= MeBotEngine.maxUndoSteps {
                timelineUndoSnapshots.removeFirst()
            }
            timelineUndoSnapshots.append(preTimeline)
        }
    }

    private func formatReceiptSummary(_ result: MeBotTurnResult) -> String {
        if result.intent == .setRoutineWindow,
            let start = result.slots.startMin,
            let end = result.slots.endMin
        {
            let range = "\(formatMinuteClock(start))–\(formatMinuteClock(end))"
            return resolveChrome("downtime_saved", literalArg: range)
        }
        return result.intent.rawValue.replacingOccurrences(of: "_", with: " ")
    }

    private func formatMinuteClock(_ totalMinutes: Int) -> String {
        let norm = ((totalMinutes % 1_440) + 1_440) % 1_440
        return String(format: "%02d:%02d", norm / 60, norm % 60)
    }

    private func syncFromEngine(_ result: MeBotTurnResult) {
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = engine.undoDepth
        lastTurnResult = result
    }

    private func appendEntry(_ entry: MeTimelineEntry) {
        if timeline.count >= Self.maxTimelineEntries {
            timeline.removeFirst()
        }
        timeline.append(entry)
    }

    private func nextEntryId(_ nowMs: Int64) -> String {
        defer { nextEntrySeq += 1 }
        return "me-\(nowMs)-\(nextEntrySeq)"
    }

    fileprivate func resetInMemoryForErasure() {
        engine.clearForSignOutOrErasure()
        timelineUndoSnapshots.removeAll()
        activeTheme = .guavaCream
        composerMode = .note
        timeline = []
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = 0
        isHoldingToReveal = false
        activeSheetId = nil
        isDirectoryOpen = false
        isThemePickerOpen = false
        lastTurnResult = nil
        nextEntrySeq = 1
    }

    private func persistToDisk() {
        let fm = FileManager.default
        var dirURL = stateDirectoryURL
        do {
            if !fm.fileExists(atPath: dirURL.path) {
                try fm.createDirectory(
                    at: dirURL,
                    withIntermediateDirectories: true,
                    attributes: [.posixPermissions: 0o700]
                )
            }
            var dirValues = URLResourceValues()
            dirValues.isExcludedFromBackup = true
            try dirURL.setResourceValues(dirValues)

            let payload = buildPersistedState()
            let encoded = try JSONEncoder().encode(payload)
            var fileURL = stateFileURL
            try encoded.write(
                to: fileURL,
                options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
            )
            var fileValues = URLResourceValues()
            fileValues.isExcludedFromBackup = true
            try fileURL.setResourceValues(fileValues)
        } catch {
            return
        }
    }

    private func loadFromDisk() {
        let storedTheme = defaults.string(forKey: Self.activeThemeDefaultsKey)
        if let storedTheme {
            activeTheme = MeSpaceAppTheme.fromWire(storedTheme)
        }
        let fileURL = stateFileURL
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return }
        let decoded: PersistedMeSpaceState
        do {
            let data = try Data(contentsOf: fileURL)
            decoded = try JSONDecoder().decode(PersistedMeSpaceState.self, from: data)
        } catch {
            return
        }
        guard decoded.version == Self.schemaVersion else { return }
        if storedTheme == nil {
            activeTheme = MeSpaceAppTheme.fromWire(decoded.activeTheme)
        }
        nextEntrySeq = max(1, decoded.nextEntrySeq)
        timeline = decoded.timeline.map { rec in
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
        let restoredVault = decodeVaultRecord(decoded.vault)
        engine = MeBotEngine(
            knownLanguage: engine.knownLanguage,
            targetLanguage: engine.targetLanguage,
            initialContacts: engine.contacts,
            initialVault: restoredVault
        )
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = engine.undoDepth
    }

    private func buildPersistedState() -> PersistedMeSpaceState {
        let v = engine.vault
        let winRecords = v.routineWindows.values.map { spec in
            PersistedRoutineWindowRecord(
                kind: spec.kind.rawValue,
                startMin: spec.startMin,
                endMin: spec.endMin,
                daysMask: spec.daysMask
            )
        }
        var etiquetteRaw: [String: String] = [:]
        for (peerId, ov) in v.contactEtiquette {
            etiquetteRaw[peerId] = ov.rawValue
        }
        let remRecords = v.reminders.map {
            PersistedReminderRecord(text: $0.text, bucket: $0.bucket)
        }
        let vaultRec = PersistedMeVaultRecord(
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
        let tlRecords = timeline.map { item in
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
        return PersistedMeSpaceState(
            version: Self.schemaVersion,
            activeTheme: activeTheme.rawValue,
            nextEntrySeq: nextEntrySeq,
            vault: vaultRec,
            timeline: tlRecords
        )
    }

    private func decodeVaultRecord(_ rec: PersistedMeVaultRecord) -> MeBotVaultState {
        var windows: [RoutineWindowKind: RoutineWindowSpec] = [:]
        for w in rec.routineWindows {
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
        for (peerId, raw) in rec.contactEtiquette {
            if let ov = ContactEtiquetteOverride(rawValue: raw) {
                etiquette[peerId] = ov
            }
        }
        let reminders = rec.reminders.map {
            MeBotReminderEntry(text: $0.text, bucket: $0.bucket)
        }
        return MeBotVaultState(
            routineWindows: windows,
            routinePausedUntilMs: rec.routinePausedUntilMs,
            routineSharingEnabled: rec.routineSharingEnabled,
            messagePreviewsEnabled: rec.messagePreviewsEnabled,
            practiceLanguage: rec.practiceLanguage,
            customSoundMode: rec.customSoundMode,
            contactEtiquette: etiquette,
            mutedContactsUntilMs: rec.mutedContactsUntilMs,
            journalEntries: rec.journalEntries,
            checklists: rec.checklists,
            reminders: reminders
        )
    }

    private static func registerInstance(_ store: MeSpaceStore) {
        liveStores.removeAll { $0.store == nil }
        liveStores.append(WeakMeSpaceStoreBox(store))
    }

    static func wipeAllLocalData(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard
    ) {
        liveStores.removeAll { $0.store == nil }
        for box in liveStores where box.store?.baseDirectory == baseDirectory {
            box.store?.resetInMemoryForErasure()
        }
        defaults.removeObject(forKey: activeThemeDefaultsKey)
        let dir = baseDirectory.appendingPathComponent(directoryName, isDirectory: true)
        if FileManager.default.fileExists(atPath: dir.path) {
            do {
                try FileManager.default.removeItem(at: dir)
            } catch {
                return
            }
        }
    }
}
