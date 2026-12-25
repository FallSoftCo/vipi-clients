import Foundation

/// Deterministic zero-LLM adaptive `MeBotEngine` (`VipiCore` Swift 6 value-semantic `Sendable` twin
/// of `MeBotEngine.kt`).
public struct MeBotEngine: Sendable {
    public static let tauLowBp = 5_500
    public static let tauDirectBp = 7_800
    public static let marginDeltaBp = 900
    public static let maxAliases = 200
    public static let maxFrames = 100
    public static let maxTypos = 100
    public static let maxUndoSteps = 15
    public static let aliasImplicit1Bp = 6_200
    public static let aliasPromotedBp = 9_200
    public static let aliasUndoDecayBp = 3_000
    public static let aliasEvictBelowBp = 3_500
    public static let frameInducedBp = 8_900
    public static let residualStepBp = 350
    public static let residualFeatureCapBp = 1_500
    public static let residualTotalCapBp = 2_200
    public static let reflectionCooldownMs: Int64 = 7 * 24 * 60 * 60 * 1_000
    public static let reflectionMinOccurrences = 3

    public var knownLanguage: String
    public var targetLanguage: String
    public var contacts: [MeBotContact]
    public private(set) var vault: MeBotVaultState
    public private(set) var dialogueState: MeBotDialogueState = .idle

    private var aliases: [String: LearnedAlias] = [:]
    private var entityAliases: [String: String] = [:]
    private var frames: [InducedFrame] = []
    private var typos: [String: LearnedTypoEntry] = [:]
    private var residualWeights: [MeBotIntent: [String: Int]] = [:]
    private var undoBuffer: [MeBotUndoEntry] = []
    private var nextUndoStepId = 1

    private var pendingUtterance: NormalizedUtterance?
    private var pendingIntent: MeBotIntent?
    private var pendingSlots: MeBotSlots?
    private var pendingCandidates: [MeBotIntent] = []

    public init(
        knownLanguage: String = "en",
        targetLanguage: String = "es",
        initialContacts: [MeBotContact] = [],
        initialVault: MeBotVaultState = MeBotVaultState()
    ) {
        self.knownLanguage = knownLanguage
        self.targetLanguage = targetLanguage
        self.contacts = initialContacts
        self.vault = initialVault
    }

    public func learnedAliasesSnapshot() -> [LearnedAlias] {
        aliases.values.sorted { ($0.lastUsedMs, $0.phrase) < ($1.lastUsedMs, $1.phrase) }
    }

    public func inducedFramesSnapshot() -> [InducedFrame] { frames }

    public func learnedTyposSnapshot() -> [String: LearnedTypoEntry] { typos }

    public var undoDepth: Int { undoBuffer.count }

    public mutating func learnTypo(
        typo: String,
        canonical: String,
        nowMs: Int64,
        explicit: Bool = false
    ) {
        let cleanTypo = MeBotNormalizer.foldText(typo)
        let cleanCanon = MeBotNormalizer.foldText(canonical)
        guard cleanTypo.count >= 2, !cleanCanon.isEmpty, cleanTypo != cleanCanon else { return }
        let existing = typos[cleanTypo]
        typos[cleanTypo] = LearnedTypoEntry(
            typo: cleanTypo,
            canonical: cleanCanon,
            count: (existing?.count ?? 0) + 1,
            explicit: explicit || (existing?.explicit == true),
            lastUsedMs: nowMs
        )
        trimTypoMap()
    }

    public mutating func learnEntityNickname(nickname: String, contactId: String) {
        let folded = MeBotNormalizer.foldText(nickname)
        if !folded.isEmpty && contacts.contains(where: { $0.id == contactId }) {
            entityAliases[folded] = contactId
        }
    }

    @discardableResult
    public mutating func forgetAlias(phrase: String) -> Bool {
        aliases.removeValue(forKey: MeBotNormalizer.foldText(phrase)) != nil
    }

    public mutating func clearForSignOutOrErasure() {
        aliases.removeAll()
        entityAliases.removeAll()
        frames.removeAll()
        typos.removeAll()
        residualWeights.removeAll()
        undoBuffer.removeAll()
        clearPendingTurn()
        vault = MeBotVaultState()
        dialogueState = .idle
    }

    public func exportBackupReflectionSummary(includeJournalAndReflection: Bool = true) -> [String: Int] {
        guard includeJournalAndReflection else {
            return ["aliases": 0, "frames": 0, "journal": 0, "undo": 0]
        }
        return [
            "aliases": aliases.count,
            "frames": frames.count,
            "journal": vault.journalEntries.count,
            "undo": 0
        ]
    }

    public mutating func handleStructuredChip(
        intent: MeBotIntent,
        slotPatch: MeBotSlots = MeBotSlots(),
        nowMs: Int64 = 0
    ) -> MeBotTurnResult {
        if intent == .undoLast { return executeUndo(utterance: nil) }
        let prevUtterance = pendingUtterance
        let mergedSlots = MeBotAdaptation.mergeSlots(base: pendingSlots ?? MeBotSlots(), patch: slotPatch)
        if dialogueState == .awaitingDisambiguation, let prevUtterance {
            recordDisambiguationLearning(
                utterance: prevUtterance,
                chosen: intent,
                slots: mergedSlots,
                candidates: pendingCandidates,
                nowMs: nowMs
            )
        } else if (dialogueState == .awaitingConfirm || dialogueState == .awaitingSlot),
            let prevUtterance
        {
            recordConfirmedTurnLearning(
                utterance: prevUtterance,
                intent: intent,
                slots: mergedSlots,
                nowMs: nowMs
            )
        }
        clearPendingTurn()
        let activeAlias = prevUtterance.flatMap { aliases[$0.foldedText] != nil ? $0.foldedText : nil }
        return finalizeIntent(
            intent: intent,
            confidenceBp: 10_000,
            marginBp: 10_000,
            slots: mergedSlots,
            utterance: prevUtterance,
            triggeredAlias: activeAlias,
            nowMs: nowMs,
            allowDirectConfirm: true
        )
    }

    public mutating func processInput(
        _ rawText: String,
        nowMs: Int64 = 0,
        isHoldingToReveal: Bool = false
    ) -> MeBotTurnResult {
        let utterance = MeBotNormalizer.normalize(
            rawText: rawText,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            learnedTypos: typos,
            contacts: contacts
        )
        if utterance.foldedText == "undo" || utterance.canonicalTokens == ["undo"] {
            clearPendingTurn()
            return executeUndo(utterance: utterance)
        }
        if let explicitTeach = tryHandleExplicitTeach(utterance: utterance, nowMs: nowMs) {
            return explicitTeach
        }
        let narrative = MeBotClassifier.evaluateNarrativeGuard(
            utterance: utterance,
            contacts: contacts,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            isHoldingToReveal: isHoldingToReveal
        )
        if narrative.forceJournalCapture {
            clearPendingTurn()
            return captureJournalTurn(
                utterance: utterance,
                chips: narrative.cueChips,
                narrativeCaptured: true
            )
        }
        return classifyCommandTurn(
            utterance: utterance,
            nowMs: nowMs,
            isHoldingToReveal: isHoldingToReveal
        )
    }

    private mutating func classifyCommandTurn(
        utterance: NormalizedUtterance,
        nowMs: Int64,
        isHoldingToReveal: Bool
    ) -> MeBotTurnResult {
        let scored = scoreAllIntents(utterance)
        let top = scored[0]
        let second = scored[1]
        let marginBp = top.1 - second.1

        if top.0 == .helpOverview && top.1 >= Self.tauLowBp {
            clearPendingTurn()
            dialogueState = .idle
            return buildTurnResult(
                intent: .helpOverview,
                confidenceBp: top.1,
                marginBp: marginBp,
                state: .idle,
                tier: .tier1Inline,
                slots: MeBotSlots(),
                utterance: utterance
            )
        }
        if top.1 < Self.tauLowBp {
            clearPendingTurn()
            let chips = MeBotClassifier.extractCueChips(
                utterance: utterance,
                contacts: contacts,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                isHoldingToReveal: isHoldingToReveal
            )
            return captureJournalTurn(utterance: utterance, chips: chips, narrativeCaptured: false)
        }
        if marginBp < Self.marginDeltaBp {
            let options = scored.filter { $0.1 >= Self.tauLowBp - 400 }.prefix(3).map(\.0)
            let extracted = MeBotClassifier.extractSlots(
                intent: top.0,
                utterance: utterance,
                contacts: contacts,
                entityAliases: entityAliases
            )
            pendingUtterance = utterance
            pendingCandidates = options
            pendingSlots = extracted
            dialogueState = .awaitingDisambiguation
            return buildTurnResult(
                intent: top.0,
                confidenceBp: top.1,
                marginBp: marginBp,
                state: .awaitingDisambiguation,
                tier: .tier1Inline,
                slots: extracted,
                disambiguationOptions: options,
                utterance: utterance
            )
        }

        let frameMatch = MeBotAdaptation.matchInducedFrame(
            frames: frames,
            utterance: utterance,
            contacts: contacts,
            entityAliases: entityAliases
        )
        let slots =
            frameMatch?.1
            ?? mergeAliasDefaults(
                foldedPhrase: utterance.foldedText,
                extracted: MeBotClassifier.extractSlots(
                    intent: top.0,
                    utterance: utterance,
                    contacts: contacts,
                    entityAliases: entityAliases
                )
            )
        let triggeredAlias = aliases[utterance.foldedText] != nil ? utterance.foldedText : nil
        return finalizeIntent(
            intent: top.0,
            confidenceBp: top.1,
            marginBp: marginBp,
            slots: slots,
            utterance: utterance,
            triggeredAlias: triggeredAlias,
            nowMs: nowMs,
            allowDirectConfirm: top.1 >= Self.tauDirectBp
        )
    }

    public func evaluateNotableReflection(_ signals: ReflectionSignals) -> ReflectionSuggestion? {
        guard signals.isColdReEntry, !signals.isInDowntime, !signals.isGuestAccount else {
            return nil
        }
        if let lastShown = signals.lastReflectionShownAtMs,
            signals.nowMs - lastShown < Self.reflectionCooldownMs
        {
            return nil
        }
        if signals.fridayLatePauseCount21d >= Self.reflectionMinOccurrences {
            return ReflectionSuggestion(
                kind: "weekend_routine_split",
                targetPeerId: nil,
                suggestedIntent: .setRoutineWindow
            )
        }
        let eligiblePeers = signals.lateDeferCountByPeer21d
            .filter { $0.value >= Self.reflectionMinOccurrences }
            .sorted { lhs, rhs in
                if lhs.value != rhs.value { return lhs.value > rhs.value }
                return lhs.key < rhs.key
            }
        if let topPeer = eligiblePeers.first {
            return ReflectionSuggestion(
                kind: "peer_default_quiet_etiquette",
                targetPeerId: topPeer.key,
                suggestedIntent: .setContactEtiquette
            )
        }
        return nil
    }

    private mutating func tryHandleExplicitTeach(
        utterance: NormalizedUtterance,
        nowMs: Int64
    ) -> MeBotTurnResult? {
        let pattern =
            #"^when\s+i\s+(?:say|type)\s+["']?(.+?)["']?\s*,?\s*(?:mean|do)\s+["']?(.+?)["']?$"#
        let trimmed = utterance.rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard
            let groups = MeBotAdaptation.regexGroups(
                pattern: pattern,
                in: trimmed,
                caseInsensitive: true
            )
        else {
            return nil
        }
        let triggerRaw = groups[1].trimmingCharacters(in: .whitespaces)
        let targetRaw = groups[2].trimmingCharacters(in: .whitespaces)
        let targetUtterance = MeBotNormalizer.normalize(
            rawText: targetRaw,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            learnedTypos: typos,
            contacts: contacts
        )
        let targetTop = scoreAllIntents(targetUtterance)[0]
        let targetSlots = MeBotClassifier.extractSlots(
            intent: targetTop.0,
            utterance: targetUtterance,
            contacts: contacts,
            entityAliases: entityAliases
        )
        if targetTop.0.isDestructive || targetTop.1 < Self.tauLowBp {
            dialogueState = .idle
            let slots = MeBotSlots(
                enabled: false,
                taughtPhrase: triggerRaw,
                taughtTargetPhrase: targetRaw
            )
            return buildTurnResult(
                intent: .teachAlias,
                confidenceBp: 10_000,
                marginBp: 10_000,
                state: .idle,
                tier: .tier1Inline,
                slots: slots,
                utterance: utterance
            )
        }

        let triggerUtterance = MeBotNormalizer.normalize(
            rawText: triggerRaw,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            learnedTypos: typos,
            contacts: contacts
        )
        let induced = MeBotAdaptation.tryInduceFrame(
            frames: &frames,
            maxFrames: Self.maxFrames,
            utterance: triggerUtterance,
            intent: targetTop.0,
            slots: targetSlots,
            nowMs: nowMs
        )
        if !induced {
            let key = triggerUtterance.foldedText
            aliases[key] = LearnedAlias(
                phrase: key,
                intent: targetTop.0,
                slots: targetSlots,
                weightBp: Self.aliasPromotedBp,
                confirmCount: 2,
                explicit: true,
                lastUsedMs: nowMs
            )
            trimAliasMap()
        }
        dialogueState = .executed
        let slots = MeBotSlots(
            enabled: true,
            taughtPhrase: triggerRaw,
            taughtTargetPhrase: targetRaw
        )
        return buildTurnResult(
            intent: .teachAlias,
            confidenceBp: 10_000,
            marginBp: 10_000,
            state: .executed,
            tier: .tier1Inline,
            slots: slots,
            utterance: utterance
        )
    }

    private mutating func finalizeIntent(
        intent: MeBotIntent,
        confidenceBp: Int,
        marginBp: Int,
        slots: MeBotSlots,
        utterance: NormalizedUtterance?,
        triggeredAlias: String?,
        nowMs: Int64,
        allowDirectConfirm: Bool
    ) -> MeBotTurnResult {
        if intent == .openDeleteAccountSheet {
            dialogueState = .idle
            return buildTurnResult(
                intent: intent,
                confidenceBp: confidenceBp,
                marginBp: marginBp,
                state: .idle,
                tier: .tier2Sheet,
                slots: slots,
                sheetId: "delete_account",
                requiresExplicitAuth: true,
                utterance: utterance
            )
        }
        if let missingSlot = detectAmbiguousOrMissingSlot(intent: intent, slots: slots) {
            pendingUtterance = utterance
            pendingIntent = intent
            pendingSlots = slots
            dialogueState = .awaitingSlot
            return buildTurnResult(
                intent: intent,
                confidenceBp: confidenceBp,
                marginBp: marginBp,
                state: .awaitingSlot,
                tier: .tier1Inline,
                slots: slots,
                ambiguousSlotName: missingSlot,
                utterance: utterance
            )
        }
        if !allowDirectConfirm {
            pendingUtterance = utterance
            pendingIntent = intent
            pendingSlots = slots
            dialogueState = .awaitingConfirm
            return buildTurnResult(
                intent: intent,
                confidenceBp: confidenceBp,
                marginBp: marginBp,
                state: .awaitingConfirm,
                tier: .tier1Inline,
                slots: slots,
                utterance: utterance
            )
        }
        let (tier, sheetId, mutated) = applyIntentToVault(
            intent: intent,
            slots: slots,
            utterance: utterance,
            triggeredAlias: triggeredAlias,
            nowMs: nowMs
        )
        dialogueState = .executed
        return buildTurnResult(
            intent: intent,
            confidenceBp: confidenceBp,
            marginBp: marginBp,
            state: .executed,
            tier: tier,
            slots: slots,
            sheetId: sheetId,
            mutatedVault: mutated,
            utterance: utterance
        )
    }

    private func detectAmbiguousOrMissingSlot(intent: MeBotIntent, slots: MeBotSlots) -> String? {
        if slots.ambiguousContactIds.count > 1 { return "contact" }
        if !slots.ambiguousTimeOptions.isEmpty { return "time_meridiem" }
        if (intent == .muteContact || intent == .setContactEtiquette) && slots.contactId == nil {
            return "contact"
        }
        if intent == .setRoutineWindow && (slots.startMin == nil || slots.endMin == nil) {
            return "time_range"
        }
        if intent == .switchPracticeLanguage && slots.languageCode == nil {
            return "language"
        }
        return nil
    }

    private mutating func applyIntentToVault(
        intent: MeBotIntent,
        slots: MeBotSlots,
        utterance: NormalizedUtterance?,
        triggeredAlias: String?,
        nowMs: Int64
    ) -> (MeBotPresentationTier, String?, Bool) {
        if intent == .manageCustomSound && slots.soundAction == "record" {
            return (.tier2Sheet, "custom_sound_recorder", false)
        }
        if intent == .exportBackup {
            return (.tier2Sheet, "history_backup_export", false)
        }
        let readOnlyIntents: Set<MeBotIntent> = [
            .showProfileCard, .shareInviteLink, .practiceSandbox,
            .languageLookup, .filterJournal, .inspectLearnedMemory
        ]
        if readOnlyIntents.contains(intent) { return (.tier1Inline, nil, false) }
        if intent == .manageCustomSound && slots.soundAction != "reset_default" {
            return (.tier1Inline, nil, false)
        }

        let prev = vault
        let next = MeBotAdaptation.computeMutatedVault(
            vault: vault,
            intent: intent,
            slots: slots,
            nowMs: nowMs
        )
        if next == prev { return (.tier1Inline, nil, false) }

        let feats = utterance.map(MeBotClassifier.extractResidualFeatures) ?? []
        if undoBuffer.count >= Self.maxUndoSteps { undoBuffer.removeFirst() }
        undoBuffer.append(
            MeBotUndoEntry(
                stepId: nextUndoStepId,
                summaryKey: intent.rawValue,
                previousVault: prev,
                triggeredAliasPhrase: triggeredAlias,
                residualIntent: intent,
                residualFeatures: feats
            )
        )
        nextUndoStepId += 1
        vault = next
        return (.tier1Inline, nil, true)
    }

    private mutating func executeUndo(utterance: NormalizedUtterance?) -> MeBotTurnResult {
        guard let last = undoBuffer.popLast() else {
            dialogueState = .idle
            return buildTurnResult(
                intent: .undoLast,
                confidenceBp: 10_000,
                marginBp: 10_000,
                state: .idle,
                tier: .tier1Inline,
                slots: MeBotSlots(),
                utterance: utterance
            )
        }
        vault = last.previousVault
        if let aliasKey = last.triggeredAliasPhrase, var existing = aliases[aliasKey] {
            let decayed = existing.weightBp - Self.aliasUndoDecayBp
            let nextConfirms = max(0, existing.confirmCount - 1)
            if decayed < Self.aliasEvictBelowBp || (nextConfirms == 0 && !existing.explicit) {
                aliases.removeValue(forKey: aliasKey)
            } else {
                existing.weightBp = decayed
                existing.confirmCount = nextConfirms
                aliases[aliasKey] = existing
            }
        }
        if let resIntent = last.residualIntent, !last.residualFeatures.isEmpty {
            adjustResidualWeights(
                intent: resIntent,
                features: last.residualFeatures,
                deltaBp: -Self.residualStepBp
            )
        }
        dialogueState = .executed
        return buildTurnResult(
            intent: .undoLast,
            confidenceBp: 10_000,
            marginBp: 10_000,
            state: .executed,
            tier: .tier1Inline,
            slots: MeBotSlots(),
            mutatedVault: true,
            utterance: utterance
        )
    }

    private mutating func captureJournalTurn(
        utterance: NormalizedUtterance,
        chips: [MeBotCueChip],
        narrativeCaptured: Bool
    ) -> MeBotTurnResult {
        vault.journalEntries.append(utterance.rawText)
        dialogueState = .idle
        return buildTurnResult(
            intent: .journalCapture,
            confidenceBp: 10_000,
            marginBp: 10_000,
            state: .idle,
            tier: .tier1Inline,
            slots: MeBotSlots(),
            cueChips: chips,
            mutatedVault: true,
            narrativeCaptured: narrativeCaptured,
            utterance: utterance
        )
    }

    private mutating func recordDisambiguationLearning(
        utterance: NormalizedUtterance,
        chosen: MeBotIntent,
        slots: MeBotSlots,
        candidates: [MeBotIntent],
        nowMs: Int64
    ) {
        guard !chosen.isDestructive else { return }
        let key = utterance.foldedText
        let existing = aliases[key]
        let nextCount = existing?.intent == chosen ? (existing?.confirmCount ?? 0) + 1 : 1
        let nextWeight = nextCount >= 2 ? Self.aliasPromotedBp : Self.aliasImplicit1Bp
        aliases[key] = LearnedAlias(
            phrase: key,
            intent: chosen,
            slots: slots,
            weightBp: nextWeight,
            confirmCount: nextCount,
            explicit: false,
            lastUsedMs: nowMs
        )
        trimAliasMap()
        let feats = MeBotClassifier.extractResidualFeatures(utterance)
        adjustResidualWeights(intent: chosen, features: feats, deltaBp: Self.residualStepBp)
        for other in candidates where other != chosen {
            adjustResidualWeights(intent: other, features: feats, deltaBp: -Self.residualStepBp)
        }
    }

    private mutating func recordConfirmedTurnLearning(
        utterance: NormalizedUtterance,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Int64
    ) {
        guard !intent.isDestructive else { return }
        for (typo, canon) in utterance.correctedTypos {
            learnTypo(typo: typo, canonical: canon, nowMs: nowMs, explicit: false)
        }
        let key = utterance.foldedText
        if var existing = aliases[key], existing.intent == intent {
            existing.confirmCount += 1
            if existing.confirmCount >= 2 { existing.weightBp = Self.aliasPromotedBp }
            existing.lastUsedMs = nowMs
            aliases[key] = existing
        }
        _ = MeBotAdaptation.tryInduceFrame(
            frames: &frames,
            maxFrames: Self.maxFrames,
            utterance: utterance,
            intent: intent,
            slots: slots,
            nowMs: nowMs
        )
        adjustResidualWeights(
            intent: intent,
            features: MeBotClassifier.extractResidualFeatures(utterance),
            deltaBp: Self.residualStepBp
        )
    }

    private func scoreAllIntents(_ utterance: NormalizedUtterance) -> [(MeBotIntent, Int)] {
        let aliasHit = aliases[utterance.foldedText]
        let frameHit = MeBotAdaptation.matchInducedFrame(
            frames: frames,
            utterance: utterance,
            contacts: contacts,
            entityAliases: entityAliases
        )
        let features = MeBotClassifier.extractResidualFeatures(utterance)
        var scores: [(MeBotIntent, Int)] = []

        for intent in MeBotIntent.allCases where intent != .journalCapture && intent != .teachAlias {
            var base = MeBotClassifier.baseGrammarAndLexicalScoreBp(
                intent: intent,
                utterance: utterance,
                contacts: contacts,
                entityAliases: entityAliases
            )
            if let aliasHit, aliasHit.intent == intent { base = max(base, aliasHit.weightBp) }
            if let frameHit, frameHit.0 == intent { base = max(base, Self.frameInducedBp) }
            let residual =
                (!intent.isDestructive && base >= 2_500)
                ? computeResidualBp(intent: intent, features: features) : 0
            scores.append((intent, min(max(base + residual, 0), 10_000)))
        }
        return scores.sorted { lhs, rhs in
            if lhs.1 != rhs.1 { return lhs.1 > rhs.1 }
            return lhs.0.ordinalIndex < rhs.0.ordinalIndex
        }
    }

    private func computeResidualBp(intent: MeBotIntent, features: [String]) -> Int {
        guard let map = residualWeights[intent] else { return 0 }
        var sum = 0
        for f in features { sum += map[f] ?? 0 }
        return min(max(sum, -Self.residualTotalCapBp), Self.residualTotalCapBp)
    }

    private mutating func adjustResidualWeights(
        intent: MeBotIntent,
        features: [String],
        deltaBp: Int
    ) {
        var map = residualWeights[intent] ?? [:]
        for f in features {
            let raw = (map[f] ?? 0) + deltaBp
            let next = min(max(raw, -Self.residualFeatureCapBp), Self.residualFeatureCapBp)
            if next == 0 { map.removeValue(forKey: f) } else { map[f] = next }
        }
        residualWeights[intent] = map
    }

    private func mergeAliasDefaults(foldedPhrase: String, extracted: MeBotSlots) -> MeBotSlots {
        guard let alias = aliases[foldedPhrase] else { return extracted }
        return MeBotAdaptation.mergeSlots(base: alias.slots, patch: extracted)
    }

    private func buildTurnResult(
        intent: MeBotIntent,
        confidenceBp: Int,
        marginBp: Int,
        state: MeBotDialogueState,
        tier: MeBotPresentationTier,
        slots: MeBotSlots,
        cueChips: [MeBotCueChip] = [],
        disambiguationOptions: [MeBotIntent] = [],
        ambiguousSlotName: String? = nil,
        sheetId: String? = nil,
        requiresExplicitAuth: Bool = false,
        mutatedVault: Bool = false,
        narrativeCaptured: Bool = false,
        utterance: NormalizedUtterance?
    ) -> MeBotTurnResult {
        MeBotTurnResult(
            intent: intent,
            confidenceBp: confidenceBp,
            marginBp: marginBp,
            dialogueState: state,
            tier: tier,
            slots: slots,
            cueChips: cueChips,
            disambiguationOptions: disambiguationOptions,
            ambiguousSlotName: ambiguousSlotName,
            sheetId: sheetId,
            requiresExplicitAuth: requiresExplicitAuth,
            mutatedVault: mutatedVault,
            undoDepth: undoBuffer.count,
            narrativeCaptured: narrativeCaptured,
            normalizedTokens: utterance?.canonicalTokens ?? [],
            correctedTypos: utterance?.correctedTypos ?? [:]
        )
    }

    private mutating func clearPendingTurn() {
        pendingUtterance = nil
        pendingIntent = nil
        pendingSlots = nil
        pendingCandidates = []
    }

    private mutating func trimAliasMap() {
        while aliases.count > Self.maxAliases {
            guard
                let oldest = aliases.min(by: {
                    ($0.value.lastUsedMs, $0.key) < ($1.value.lastUsedMs, $1.key)
                })
            else { break }
            aliases.removeValue(forKey: oldest.key)
        }
    }

    private mutating func trimTypoMap() {
        while typos.count > Self.maxTypos {
            guard
                let oldest = typos.min(by: {
                    ($0.value.lastUsedMs, $0.key) < ($1.value.lastUsedMs, $1.key)
                })
            else { break }
            typos.removeValue(forKey: oldest.key)
        }
    }
}
