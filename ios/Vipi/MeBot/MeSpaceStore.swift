import Foundation
import Observation
import SwiftUI
import VipiCore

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
/// palettes, 5-beat First-Run Setup & Horizon Rhythm, iCloud backup exclusion, and zero-residue
/// wipe on account deletion.
@MainActor
@Observable
final class MeSpaceStore {
    static let directoryName = "MeSpace"
    static let stateFileName = "me-space-state-v1.json"
    static let activeThemeDefaultsKey = "me_space.active_theme_v1"
    static let wallpaperOverrideDefaultsKey = "me_space.wallpaper_override_v1"
    static let wizardCompletedDefaultsKey = "me_space.wizard_completed_v1"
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
    private(set) var wallpaperOverride: ConversationWallpaper?

    var activeThemeId: VipiThemeId {
        activeTheme.themeId
    }

    var activeWallpaper: ConversationWallpaper {
        MamboWallpaperPolicy.resolveEffectiveWallpaper(
            themeId: activeTheme.themeId,
            wallpaperOverride: wallpaperOverride
        )
    }
    private(set) var composerMode: MeComposerMode = .note
    private(set) var timeline: [MeTimelineEntry] = []
    private(set) var vaultState: MeBotVaultState
    private(set) var dialogueState: MeBotDialogueState
    private(set) var undoDepth = 0
    private(set) var isHoldingToReveal = false
    private(set) var activeSheetId: String?
    private(set) var isDirectoryOpen = false
    private(set) var isThemePickerOpen = false
    private(set) var hasCompletedFirstRunWizard = false
    private(set) var isSetupWizardOpen = false
    private(set) var wizardStep: MeWizardStep = .justYours
    private(set) var horizonRhythm = MeHorizonRhythmConfig()
    private(set) var activeDailyOverride: MeDailyOverride?
    private(set) var lastTurnResult: MeBotTurnResult?

    var shouldPresentSetupWizard: Bool {
        !hasCompletedFirstRunWizard || isSetupWizardOpen
    }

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

    func setComposerMode(_ mode: MeComposerMode) { composerMode = mode }
    func setHoldingToReveal(_ holding: Bool) { isHoldingToReveal = holding }
    func openDirectory() { isDirectoryOpen = true }
    func dismissDirectory() { isDirectoryOpen = false }
    func openThemePicker() { isThemePickerOpen = true }
    func dismissThemePicker() { isThemePickerOpen = false }
    func dismissActiveSheet() { activeSheetId = nil }

    func openSetupWizard(initialStep: MeWizardStep = .justYours) {
        wizardStep = initialStep
        isSetupWizardOpen = true
    }

    func setWizardStep(_ step: MeWizardStep) {
        wizardStep = step
    }

    func advanceWizardStep() {
        if wizardStep == .yourFeel {
            completeFirstRunWizard()
        } else {
            wizardStep = wizardStep.next()
        }
    }

    func stepBackWizard() {
        wizardStep = wizardStep.previous()
    }

    func skipFirstRunWizard() {
        hasCompletedFirstRunWizard = true
        isSetupWizardOpen = false
        wizardStep = .justYours
        defaults.set(true, forKey: Self.wizardCompletedDefaultsKey)
        persistToDisk()
    }

    func completeFirstRunWizard() {
        hasCompletedFirstRunWizard = true
        isSetupWizardOpen = false
        wizardStep = .justYours
        defaults.set(true, forKey: Self.wizardCompletedDefaultsKey)
        persistToDisk()
    }

    func updateHorizonRhythm(_ config: MeHorizonRhythmConfig) {
        horizonRhythm = config
        persistToDisk()
    }

    func clearDailyOverride() {
        activeDailyOverride = nil
        persistToDisk()
    }

    func effectiveHorizonPlaceId(nowMs: Int64? = nil) -> String {
        let timestamp = nowMs ?? clockMs()
        if let ov = activeDailyOverride, ov.isActive(at: timestamp),
            let overridePlace = ov.placeIdOverride
        {
            return overridePlace
        }
        return horizonRhythm.primaryPlaceId ?? MeZeroLlmOverrideParser.defaultPreviewPlaceId
    }

    func effectiveHorizonPlaceDisplayName(nowMs: Int64? = nil) -> String {
        MeZeroLlmOverrideParser.placeName(forId: effectiveHorizonPlaceId(nowMs: nowMs))
            ?? "Williamsburg"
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
        wallpaperOverride = nil
        defaults.set(theme.rawValue, forKey: Self.activeThemeDefaultsKey)
        defaults.removeObject(forKey: Self.wallpaperOverrideDefaultsKey)
        syncGlobalPaletteIfPrimary()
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

    func selectThemeId(_ themeId: VipiThemeId, nowMs: Int64? = nil, appendReceipt: Bool = true) {
        selectTheme(MeSpaceAppTheme.fromThemeId(themeId), nowMs: nowMs, appendReceipt: appendReceipt)
    }

    func selectWallpaper(_ wallpaper: ConversationWallpaper) {
        if wallpaper == activeTheme.defaultWallpaper {
            wallpaperOverride = nil
            defaults.removeObject(forKey: Self.wallpaperOverrideDefaultsKey)
        } else {
            wallpaperOverride = wallpaper
            defaults.set(wallpaper.wireId, forKey: Self.wallpaperOverrideDefaultsKey)
        }
        persistToDisk()
    }

    private func syncGlobalPaletteIfPrimary() {
        if defaults === UserDefaults.standard {
            VipiPalette.setActiveTheme(activeTheme.themeId)
        }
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

        if let chatOverride = MeZeroLlmOverrideParser.parse(
            rawText: trimmed,
            nowMs: timestamp
        ) {
            activeDailyOverride = chatOverride
            if horizonRhythm.primaryPlaceId == nil, let placeId = chatOverride.placeIdOverride {
                var updated = horizonRhythm
                updated.primaryPlaceId = placeId
                horizonRhythm = updated
            }
            appendEntry(
                MeTimelineEntry(
                    id: nextEntryId(timestamp),
                    timestampMs: timestamp,
                    kind: .commandReceipt,
                    text: chatOverride.summaryLabel,
                    intentWire: "horizon_rhythm_override"
                )
            )
            persistToDisk()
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
        else { return }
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
            if !chip.payload.isEmpty { onOpenPeerChat(chip.payload) }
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
            if let restored = timelineUndoSnapshots.popLast() { timeline = restored }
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
        if timeline.count >= Self.maxTimelineEntries { timeline.removeFirst() }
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
        wallpaperOverride = nil
        syncGlobalPaletteIfPrimary()
        composerMode = .note
        timeline = []
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = 0
        isHoldingToReveal = false
        activeSheetId = nil
        isDirectoryOpen = false
        isThemePickerOpen = false
        hasCompletedFirstRunWizard = false
        isSetupWizardOpen = false
        wizardStep = .justYours
        horizonRhythm = MeHorizonRhythmConfig()
        activeDailyOverride = nil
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
        if let storedTheme = defaults.string(forKey: Self.activeThemeDefaultsKey) {
            activeTheme = MeSpaceAppTheme.fromWire(storedTheme)
        }
        if let storedWallpaper = defaults.string(forKey: Self.wallpaperOverrideDefaultsKey) {
            wallpaperOverride = ConversationWallpaper.fromWire(storedWallpaper)
        }
        if defaults.bool(forKey: Self.wizardCompletedDefaultsKey) {
            hasCompletedFirstRunWizard = true
        }
        let fileURL = stateFileURL
        guard FileManager.default.fileExists(atPath: fileURL.path) else {
            syncGlobalPaletteIfPrimary()
            return
        }
        let decoded: PersistedMeSpaceState
        do {
            let data = try Data(contentsOf: fileURL)
            decoded = try JSONDecoder().decode(PersistedMeSpaceState.self, from: data)
        } catch {
            syncGlobalPaletteIfPrimary()
            return
        }
        guard decoded.version == Self.schemaVersion else {
            syncGlobalPaletteIfPrimary()
            return
        }
        if defaults.string(forKey: Self.activeThemeDefaultsKey) == nil {
            activeTheme = MeSpaceAppTheme.fromWire(decoded.activeTheme)
        }
        if defaults.object(forKey: Self.wallpaperOverrideDefaultsKey) == nil {
            wallpaperOverride = ConversationWallpaper.fromWire(decoded.wallpaperOverride)
        }
        syncGlobalPaletteIfPrimary()
        hasCompletedFirstRunWizard =
            hasCompletedFirstRunWizard || (decoded.hasCompletedFirstRunWizard ?? false)
        if let rhythm = decoded.horizonRhythm {
            horizonRhythm = rhythm
        }
        activeDailyOverride = decoded.activeDailyOverride
        nextEntrySeq = max(1, decoded.nextEntrySeq)
        timeline = PersistedMeTimelineRecord.decodeTimeline(decoded.timeline)
        let restoredVault = decoded.vault.toVaultState()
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
        PersistedMeSpaceState(
            version: Self.schemaVersion,
            activeTheme: activeTheme.rawValue,
            wallpaperOverride: wallpaperOverride?.wireId,
            nextEntrySeq: nextEntrySeq,
            hasCompletedFirstRunWizard: hasCompletedFirstRunWizard,
            horizonRhythm: horizonRhythm,
            activeDailyOverride: activeDailyOverride,
            vault: PersistedMeVaultRecord.encodeVault(engine.vault),
            timeline: PersistedMeTimelineRecord.encodeTimeline(timeline)
        )
    }

    private static func registerInstance(_ store: MeSpaceStore) {
        liveStores.removeAll { $0.store == nil }
        liveStores.append(WeakMeSpaceStoreBox(store))
    }

    static func activeInstanceOrNull() -> MeSpaceStore? {
        liveStores.removeAll { $0.store == nil }
        return liveStores.last?.store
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
        defaults.removeObject(forKey: wallpaperOverrideDefaultsKey)
        defaults.removeObject(forKey: wizardCompletedDefaultsKey)
        VipiPalette.setActiveTheme(.mambo)
        let dir = baseDirectory.appendingPathComponent(directoryName, isDirectory: true)
        if FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.removeItem(at: dir)
        }
    }
}
