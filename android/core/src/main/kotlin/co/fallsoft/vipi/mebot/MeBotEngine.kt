package co.fallsoft.vipi.mebot

/**
 * Deterministic zero-LLM adaptive `MeBotEngine` (`VipiCore` / `:core`).
 *
 * Orchestrates the 5-stage classic NLP pipeline: Stage 1 normalizer + noisy-channel typo table +
 * dual-locale lexicon + Narrative-vs-Command Guard, Stage 2 alias/frame/grammar/bounded-residual
 * scorer, Stage 3 confidence/margin/entity-collision gate, Stage 4 typed slots, and Stage 5 FSM +
 * 15-step Undo ring buffer (with alias/residual weight decay) + ~1/week notable reflection gate.
 */
class MeBotEngine(
    var knownLanguage: String = "en",
    var targetLanguage: String = "es",
    initialContacts: List<MeBotContact> = emptyList(),
    initialVault: MeBotVaultState = MeBotVaultState(),
) {
    companion object {
        const val TAU_LOW_BP = 5_500
        const val TAU_DIRECT_BP = 7_800
        const val MARGIN_DELTA_BP = 900
        const val MAX_ALIASES = 200
        const val MAX_FRAMES = 100
        const val MAX_TYPOS = 100
        const val MAX_UNDO_STEPS = 15
        const val ALIAS_IMPLICIT_1_BP = 6_200
        const val ALIAS_PROMOTED_BP = 9_200
        const val ALIAS_UNDO_DECAY_BP = 3_000
        const val ALIAS_EVICT_BELOW_BP = 3_500
        const val FRAME_INDUCED_BP = 8_900
        const val RESIDUAL_STEP_BP = 350
        const val RESIDUAL_FEATURE_CAP_BP = 1_500
        const val RESIDUAL_TOTAL_CAP_BP = 2_200
        const val REFLECTION_COOLDOWN_MS = 7L * 24L * 60L * 60L * 1_000L
        const val REFLECTION_MIN_OCCURRENCES = 3
    }

    var contacts: List<MeBotContact> = initialContacts
    var vault: MeBotVaultState = initialVault
        private set

    var dialogueState: MeBotDialogueState = MeBotDialogueState.IDLE
        private set

    private val aliases = LinkedHashMap<String, LearnedAlias>()
    private val entityAliases = LinkedHashMap<String, String>()
    private val frames = ArrayList<InducedFrame>()
    private val typos = LinkedHashMap<String, LearnedTypoEntry>()
    private val residualWeights = HashMap<MeBotIntent, HashMap<String, Int>>()
    private val undoBuffer = ArrayDeque<MeBotUndoEntry>()
    private var nextUndoStepId = 1

    private var pendingUtterance: NormalizedUtterance? = null
    private var pendingIntent: MeBotIntent? = null
    private var pendingSlots: MeBotSlots? = null
    private var pendingCandidates: List<MeBotIntent> = emptyList()

    fun learnedAliasesSnapshot(): List<LearnedAlias> = aliases.values.toList()

    fun inducedFramesSnapshot(): List<InducedFrame> = frames.toList()

    fun learnedTyposSnapshot(): Map<String, LearnedTypoEntry> = typos.toMap()

    fun undoDepth(): Int = undoBuffer.size

    fun learnTypo(typo: String, canonical: String, nowMs: Long, explicit: Boolean = false) {
        val cleanTypo = MeBotNormalizer.foldText(typo)
        val cleanCanon = MeBotNormalizer.foldText(canonical)
        if (cleanTypo.length < 2 || cleanCanon.isEmpty() || cleanTypo == cleanCanon) return
        val existing = typos[cleanTypo]
        typos[cleanTypo] =
            LearnedTypoEntry(
                typo = cleanTypo,
                canonical = cleanCanon,
                count = (existing?.count ?: 0) + 1,
                explicit = explicit || (existing?.explicit == true),
                lastUsedMs = nowMs,
            )
        trimLruMap(typos, MAX_TYPOS) { it.lastUsedMs }
    }

    fun learnEntityNickname(nickname: String, contactId: String) {
        val folded = MeBotNormalizer.foldText(nickname)
        if (folded.isNotEmpty() && contacts.any { it.id == contactId }) {
            entityAliases[folded] = contactId
        }
    }

    fun forgetAlias(phrase: String): Boolean =
        aliases.remove(MeBotNormalizer.foldText(phrase)) != null

    fun clearForSignOutOrErasure() {
        aliases.clear()
        entityAliases.clear()
        frames.clear()
        typos.clear()
        residualWeights.clear()
        undoBuffer.clear()
        clearPendingTurn()
        vault = MeBotVaultState()
        dialogueState = MeBotDialogueState.IDLE
    }

    fun exportBackupReflectionSummary(
        includeJournalAndReflection: Boolean = true
    ): Map<String, Int> {
        if (!includeJournalAndReflection) {
            return mapOf("aliases" to 0, "frames" to 0, "journal" to 0, "undo" to 0)
        }
        return mapOf(
            "aliases" to aliases.size,
            "frames" to frames.size,
            "journal" to vault.journalEntries.size,
            "undo" to 0,
        )
    }

    fun handleStructuredChip(
        intent: MeBotIntent,
        slotPatch: MeBotSlots = MeBotSlots(),
        nowMs: Long = 0L,
    ): MeBotTurnResult {
        if (intent == MeBotIntent.UNDO_LAST) return executeUndo()
        val prevUtterance = pendingUtterance
        val mergedSlots = MeBotAdaptation.mergeSlots(pendingSlots ?: MeBotSlots(), slotPatch)
        if (dialogueState == MeBotDialogueState.AWAITING_DISAMBIGUATION && prevUtterance != null) {
            recordDisambiguationLearning(
                prevUtterance,
                intent,
                mergedSlots,
                pendingCandidates,
                nowMs,
            )
        } else if (
            (dialogueState == MeBotDialogueState.AWAITING_CONFIRM ||
                dialogueState == MeBotDialogueState.AWAITING_SLOT) && prevUtterance != null
        ) {
            recordConfirmedTurnLearning(prevUtterance, intent, mergedSlots, nowMs)
        }
        clearPendingTurn()
        return finalizeIntent(
            intent = intent,
            confidenceBp = 10_000,
            marginBp = 10_000,
            slots = mergedSlots,
            utterance = prevUtterance,
            triggeredAlias = prevUtterance?.foldedText?.takeIf { aliases.containsKey(it) },
            nowMs = nowMs,
            allowDirectConfirm = true,
        )
    }

    fun processInput(
        rawText: String,
        nowMs: Long = 0L,
        isHoldingToReveal: Boolean = false,
    ): MeBotTurnResult {
        val utterance =
            MeBotNormalizer.normalize(rawText, knownLanguage, targetLanguage, typos, contacts)
        if (utterance.foldedText == "undo" || utterance.canonicalTokens == listOf("undo")) {
            clearPendingTurn()
            return executeUndo(utterance)
        }
        val explicitTeach = tryHandleExplicitTeach(utterance, nowMs)
        if (explicitTeach != null) return explicitTeach

        val narrative =
            MeBotClassifier.evaluateNarrativeGuard(
                utterance,
                contacts,
                knownLanguage,
                targetLanguage,
                isHoldingToReveal,
            )
        if (narrative.forceJournalCapture) {
            clearPendingTurn()
            return captureJournalTurn(utterance, narrative.cueChips, narrativeCaptured = true)
        }
        return classifyCommandTurn(utterance, nowMs, isHoldingToReveal)
    }

    private fun classifyCommandTurn(
        utterance: NormalizedUtterance,
        nowMs: Long,
        isHoldingToReveal: Boolean,
    ): MeBotTurnResult {
        val scored = scoreAllIntents(utterance)
        val top = scored[0]
        val second = scored[1]
        val marginBp = top.second - second.second

        if (top.first == MeBotIntent.HELP_OVERVIEW && top.second >= TAU_LOW_BP) {
            clearPendingTurn()
            dialogueState = MeBotDialogueState.IDLE
            return MeBotTurnResult(
                intent = MeBotIntent.HELP_OVERVIEW,
                confidenceBp = top.second,
                marginBp = marginBp,
                dialogueState = MeBotDialogueState.IDLE,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots = MeBotSlots(),
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance.canonicalTokens,
                correctedTypos = utterance.correctedTypos,
            )
        }

        if (top.second < TAU_LOW_BP) {
            clearPendingTurn()
            val chips =
                MeBotClassifier.extractCueChips(
                    utterance,
                    contacts,
                    knownLanguage,
                    targetLanguage,
                    isHoldingToReveal,
                )
            return captureJournalTurn(utterance, chips, narrativeCaptured = false)
        }

        if (marginBp < MARGIN_DELTA_BP) {
            val options = scored.filter { it.second >= TAU_LOW_BP - 400 }.take(3).map { it.first }
            val extracted =
                MeBotClassifier.extractSlots(top.first, utterance, contacts, entityAliases)
            pendingUtterance = utterance
            pendingCandidates = options
            pendingSlots = extracted
            dialogueState = MeBotDialogueState.AWAITING_DISAMBIGUATION
            return MeBotTurnResult(
                intent = top.first,
                confidenceBp = top.second,
                marginBp = marginBp,
                dialogueState = MeBotDialogueState.AWAITING_DISAMBIGUATION,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots = extracted,
                disambiguationOptions = options,
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance.canonicalTokens,
                correctedTypos = utterance.correctedTypos,
            )
        }

        val frameMatch =
            MeBotAdaptation.matchInducedFrame(frames, utterance, contacts, entityAliases)
        val slots =
            frameMatch?.second
                ?: mergeAliasDefaults(
                    utterance.foldedText,
                    MeBotClassifier.extractSlots(top.first, utterance, contacts, entityAliases),
                )
        val triggeredAlias = utterance.foldedText.takeIf { aliases.containsKey(it) }
        return finalizeIntent(
            intent = top.first,
            confidenceBp = top.second,
            marginBp = marginBp,
            slots = slots,
            utterance = utterance,
            triggeredAlias = triggeredAlias,
            nowMs = nowMs,
            allowDirectConfirm = top.second >= TAU_DIRECT_BP,
        )
    }

    fun evaluateNotableReflection(signals: ReflectionSignals): ReflectionSuggestion? {
        if (!signals.isColdReEntry || signals.isInDowntime || signals.isGuestAccount) return null
        val lastShown = signals.lastReflectionShownAtMs
        if (lastShown != null && signals.nowMs - lastShown < REFLECTION_COOLDOWN_MS) return null

        if (signals.fridayLatePauseCount21d >= REFLECTION_MIN_OCCURRENCES) {
            return ReflectionSuggestion(
                kind = "weekend_routine_split",
                suggestedIntent = MeBotIntent.SET_ROUTINE_WINDOW,
            )
        }
        val topPeer =
            signals.lateDeferCountByPeer21d.entries
                .filter { it.value >= REFLECTION_MIN_OCCURRENCES }
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
                )
                .firstOrNull()
        if (topPeer != null) {
            return ReflectionSuggestion(
                kind = "peer_default_quiet_etiquette",
                targetPeerId = topPeer.key,
                suggestedIntent = MeBotIntent.SET_CONTACT_ETIQUETTE,
            )
        }
        return null
    }

    private fun tryHandleExplicitTeach(
        utterance: NormalizedUtterance,
        nowMs: Long,
    ): MeBotTurnResult? {
        val match =
            Regex(
                    "^when\\s+i\\s+(?:say|type)\\s+[\"']?(.+?)[\"']?\\s*,?\\s*(?:mean|do)\\s+[\"']?(.+?)[\"']?$",
                    RegexOption.IGNORE_CASE,
                )
                .find(utterance.rawText.trim()) ?: return null
        val triggerRaw = match.groupValues[1].trim()
        val targetRaw = match.groupValues[2].trim()
        val targetUtterance =
            MeBotNormalizer.normalize(targetRaw, knownLanguage, targetLanguage, typos, contacts)
        val targetTop = scoreAllIntents(targetUtterance).first()
        val targetSlots =
            MeBotClassifier.extractSlots(targetTop.first, targetUtterance, contacts, entityAliases)

        if (targetTop.first.destructive || targetTop.second < TAU_LOW_BP) {
            dialogueState = MeBotDialogueState.IDLE
            return MeBotTurnResult(
                intent = MeBotIntent.TEACH_ALIAS,
                confidenceBp = 10_000,
                marginBp = 10_000,
                dialogueState = MeBotDialogueState.IDLE,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots =
                    MeBotSlots(
                        taughtPhrase = triggerRaw,
                        taughtTargetPhrase = targetRaw,
                        enabled = false,
                    ),
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance.canonicalTokens,
            )
        }

        val triggerUtterance =
            MeBotNormalizer.normalize(triggerRaw, knownLanguage, targetLanguage, typos, contacts)
        val induced =
            MeBotAdaptation.tryInduceFrame(
                frames,
                MAX_FRAMES,
                triggerUtterance,
                targetTop.first,
                targetSlots,
                nowMs,
            )
        if (!induced) {
            val key = triggerUtterance.foldedText
            aliases[key] =
                LearnedAlias(
                    phrase = key,
                    intent = targetTop.first,
                    slots = targetSlots,
                    weightBp = ALIAS_PROMOTED_BP,
                    confirmCount = 2,
                    explicit = true,
                    lastUsedMs = nowMs,
                )
            trimLruMap(aliases, MAX_ALIASES) { it.lastUsedMs }
        }
        dialogueState = MeBotDialogueState.EXECUTED
        return MeBotTurnResult(
            intent = MeBotIntent.TEACH_ALIAS,
            confidenceBp = 10_000,
            marginBp = 10_000,
            dialogueState = MeBotDialogueState.EXECUTED,
            tier = MeBotPresentationTier.TIER_1_INLINE,
            slots =
                MeBotSlots(
                    taughtPhrase = triggerRaw,
                    taughtTargetPhrase = targetRaw,
                    enabled = true,
                ),
            undoDepth = undoBuffer.size,
            normalizedTokens = utterance.canonicalTokens,
        )
    }

    private fun finalizeIntent(
        intent: MeBotIntent,
        confidenceBp: Int,
        marginBp: Int,
        slots: MeBotSlots,
        utterance: NormalizedUtterance?,
        triggeredAlias: String?,
        nowMs: Long,
        allowDirectConfirm: Boolean,
    ): MeBotTurnResult {
        if (intent == MeBotIntent.OPEN_DELETE_ACCOUNT_SHEET) {
            dialogueState = MeBotDialogueState.IDLE
            return MeBotTurnResult(
                intent = intent,
                confidenceBp = confidenceBp,
                marginBp = marginBp,
                dialogueState = MeBotDialogueState.IDLE,
                tier = MeBotPresentationTier.TIER_2_SHEET,
                slots = slots,
                sheetId = "delete_account",
                requiresExplicitAuth = true,
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance?.canonicalTokens.orEmpty(),
                correctedTypos = utterance?.correctedTypos.orEmpty(),
            )
        }

        val missingOrAmbiguous = detectAmbiguousOrMissingSlot(intent, slots)
        if (missingOrAmbiguous != null) {
            pendingUtterance = utterance
            pendingIntent = intent
            pendingSlots = slots
            dialogueState = MeBotDialogueState.AWAITING_SLOT
            return MeBotTurnResult(
                intent = intent,
                confidenceBp = confidenceBp,
                marginBp = marginBp,
                dialogueState = MeBotDialogueState.AWAITING_SLOT,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots = slots,
                ambiguousSlotName = missingOrAmbiguous,
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance?.canonicalTokens.orEmpty(),
                correctedTypos = utterance?.correctedTypos.orEmpty(),
            )
        }

        if (!allowDirectConfirm) {
            pendingUtterance = utterance
            pendingIntent = intent
            pendingSlots = slots
            dialogueState = MeBotDialogueState.AWAITING_CONFIRM
            return MeBotTurnResult(
                intent = intent,
                confidenceBp = confidenceBp,
                marginBp = marginBp,
                dialogueState = MeBotDialogueState.AWAITING_CONFIRM,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots = slots,
                undoDepth = undoBuffer.size,
                normalizedTokens = utterance?.canonicalTokens.orEmpty(),
                correctedTypos = utterance?.correctedTypos.orEmpty(),
            )
        }

        val (tier, sheetId, mutated) =
            applyIntentToVault(intent, slots, utterance, triggeredAlias, nowMs)
        dialogueState = MeBotDialogueState.EXECUTED
        return MeBotTurnResult(
            intent = intent,
            confidenceBp = confidenceBp,
            marginBp = marginBp,
            dialogueState = MeBotDialogueState.EXECUTED,
            tier = tier,
            slots = slots,
            sheetId = sheetId,
            mutatedVault = mutated,
            undoDepth = undoBuffer.size,
            normalizedTokens = utterance?.canonicalTokens.orEmpty(),
            correctedTypos = utterance?.correctedTypos.orEmpty(),
        )
    }

    private fun detectAmbiguousOrMissingSlot(intent: MeBotIntent, slots: MeBotSlots): String? =
        when {
            slots.ambiguousContactIds.size > 1 -> "contact"
            slots.ambiguousTimeOptions.isNotEmpty() -> "time_meridiem"
            intent == MeBotIntent.MUTE_CONTACT && slots.contactId == null -> "contact"
            intent == MeBotIntent.SET_CONTACT_ETIQUETTE && slots.contactId == null -> "contact"
            intent == MeBotIntent.SET_ROUTINE_WINDOW &&
                (slots.startMin == null || slots.endMin == null) -> "time_range"
            intent == MeBotIntent.SWITCH_PRACTICE_LANGUAGE && slots.languageCode == null ->
                "language"
            else -> null
        }

    private fun applyIntentToVault(
        intent: MeBotIntent,
        slots: MeBotSlots,
        utterance: NormalizedUtterance?,
        triggeredAlias: String?,
        nowMs: Long,
    ): Triple<MeBotPresentationTier, String?, Boolean> {
        if (intent == MeBotIntent.MANAGE_CUSTOM_SOUND && slots.soundAction == "record") {
            return Triple(MeBotPresentationTier.TIER_2_SHEET, "custom_sound_recorder", false)
        }
        if (intent == MeBotIntent.EXPORT_BACKUP) {
            return Triple(MeBotPresentationTier.TIER_2_SHEET, "history_backup_export", false)
        }
        val readOnly =
            setOf(
                MeBotIntent.SHOW_PROFILE_CARD,
                MeBotIntent.SHARE_INVITE_LINK,
                MeBotIntent.PRACTICE_SANDBOX,
                MeBotIntent.LANGUAGE_LOOKUP,
                MeBotIntent.FILTER_JOURNAL,
                MeBotIntent.INSPECT_LEARNED_MEMORY,
            )
        if (intent in readOnly) return Triple(MeBotPresentationTier.TIER_1_INLINE, null, false)
        if (intent == MeBotIntent.MANAGE_CUSTOM_SOUND && slots.soundAction != "reset_default") {
            return Triple(MeBotPresentationTier.TIER_1_INLINE, null, false)
        }

        val prev = vault
        val next = MeBotAdaptation.computeMutatedVault(vault, intent, slots, nowMs)
        if (next == prev) return Triple(MeBotPresentationTier.TIER_1_INLINE, null, false)

        pushUndo(
            MeBotUndoEntry(
                stepId = nextUndoStepId++,
                summaryKey = intent.wire,
                previousVault = prev,
                triggeredAliasPhrase = triggeredAlias,
                residualIntent = intent,
                residualFeatures =
                    utterance?.let(MeBotClassifier::extractResidualFeatures).orEmpty(),
            )
        )
        vault = next
        return Triple(MeBotPresentationTier.TIER_1_INLINE, null, true)
    }

    private fun pushUndo(entry: MeBotUndoEntry) {
        if (undoBuffer.size >= MAX_UNDO_STEPS) undoBuffer.removeFirst()
        undoBuffer.addLast(entry)
    }

    private fun executeUndo(utterance: NormalizedUtterance? = null): MeBotTurnResult {
        val last = undoBuffer.removeLastOrNull()
        if (last == null) {
            dialogueState = MeBotDialogueState.IDLE
            return MeBotTurnResult(
                intent = MeBotIntent.UNDO_LAST,
                confidenceBp = 10_000,
                marginBp = 10_000,
                dialogueState = MeBotDialogueState.IDLE,
                tier = MeBotPresentationTier.TIER_1_INLINE,
                slots = MeBotSlots(),
                undoDepth = 0,
                normalizedTokens = utterance?.canonicalTokens.orEmpty(),
            )
        }
        vault = last.previousVault
        val aliasKey = last.triggeredAliasPhrase
        if (aliasKey != null) {
            val existing = aliases[aliasKey]
            if (existing != null) {
                val decayed = existing.weightBp - ALIAS_UNDO_DECAY_BP
                val nextConfirms = (existing.confirmCount - 1).coerceAtLeast(0)
                if (decayed < ALIAS_EVICT_BELOW_BP || (nextConfirms == 0 && !existing.explicit)) {
                    aliases.remove(aliasKey)
                } else {
                    aliases[aliasKey] =
                        existing.copy(weightBp = decayed, confirmCount = nextConfirms)
                }
            }
        }
        if (last.residualIntent != null && last.residualFeatures.isNotEmpty()) {
            adjustResidualWeights(last.residualIntent, last.residualFeatures, -RESIDUAL_STEP_BP)
        }
        dialogueState = MeBotDialogueState.EXECUTED
        return MeBotTurnResult(
            intent = MeBotIntent.UNDO_LAST,
            confidenceBp = 10_000,
            marginBp = 10_000,
            dialogueState = MeBotDialogueState.EXECUTED,
            tier = MeBotPresentationTier.TIER_1_INLINE,
            slots = MeBotSlots(),
            mutatedVault = true,
            undoDepth = undoBuffer.size,
            normalizedTokens = utterance?.canonicalTokens.orEmpty(),
        )
    }

    private fun captureJournalTurn(
        utterance: NormalizedUtterance,
        chips: List<MeBotCueChip>,
        narrativeCaptured: Boolean,
    ): MeBotTurnResult {
        vault = vault.copy(journalEntries = vault.journalEntries + utterance.rawText)
        dialogueState = MeBotDialogueState.IDLE
        return MeBotTurnResult(
            intent = MeBotIntent.JOURNAL_CAPTURE,
            confidenceBp = 10_000,
            marginBp = 10_000,
            dialogueState = MeBotDialogueState.IDLE,
            tier = MeBotPresentationTier.TIER_1_INLINE,
            slots = MeBotSlots(),
            cueChips = chips,
            mutatedVault = true,
            undoDepth = undoBuffer.size,
            narrativeCaptured = narrativeCaptured,
            normalizedTokens = utterance.canonicalTokens,
            correctedTypos = utterance.correctedTypos,
        )
    }

    private fun recordDisambiguationLearning(
        utterance: NormalizedUtterance,
        chosen: MeBotIntent,
        slots: MeBotSlots,
        candidates: List<MeBotIntent>,
        nowMs: Long,
    ) {
        if (chosen.destructive) return
        val key = utterance.foldedText
        val existing = aliases[key]
        val nextCount = if (existing?.intent == chosen) existing.confirmCount + 1 else 1
        val nextWeight = if (nextCount >= 2) ALIAS_PROMOTED_BP else ALIAS_IMPLICIT_1_BP
        aliases[key] =
            LearnedAlias(
                phrase = key,
                intent = chosen,
                slots = slots,
                weightBp = nextWeight,
                confirmCount = nextCount,
                explicit = false,
                lastUsedMs = nowMs,
            )
        trimLruMap(aliases, MAX_ALIASES) { it.lastUsedMs }
        val feats = MeBotClassifier.extractResidualFeatures(utterance)
        adjustResidualWeights(chosen, feats, +RESIDUAL_STEP_BP)
        for (other in candidates) {
            if (other != chosen) adjustResidualWeights(other, feats, -RESIDUAL_STEP_BP)
        }
    }

    private fun recordConfirmedTurnLearning(
        utterance: NormalizedUtterance,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Long,
    ) {
        if (intent.destructive) return
        for ((typo, canon) in utterance.correctedTypos) {
            learnTypo(typo, canon, nowMs, explicit = false)
        }
        val key = utterance.foldedText
        val existing = aliases[key]
        if (existing != null && existing.intent == intent) {
            val nextCount = existing.confirmCount + 1
            aliases[key] =
                existing.copy(
                    weightBp = if (nextCount >= 2) ALIAS_PROMOTED_BP else existing.weightBp,
                    confirmCount = nextCount,
                    lastUsedMs = nowMs,
                )
        }
        MeBotAdaptation.tryInduceFrame(frames, MAX_FRAMES, utterance, intent, slots, nowMs)
        adjustResidualWeights(
            intent,
            MeBotClassifier.extractResidualFeatures(utterance),
            +RESIDUAL_STEP_BP,
        )
    }

    private fun scoreAllIntents(utterance: NormalizedUtterance): List<Pair<MeBotIntent, Int>> {
        val aliasHit = aliases[utterance.foldedText]
        val frameHit = MeBotAdaptation.matchInducedFrame(frames, utterance, contacts, entityAliases)
        val features = MeBotClassifier.extractResidualFeatures(utterance)
        val scores = ArrayList<Pair<MeBotIntent, Int>>(MeBotIntent.entries.size)

        for (intent in MeBotIntent.entries) {
            if (intent == MeBotIntent.JOURNAL_CAPTURE || intent == MeBotIntent.TEACH_ALIAS) {
                continue
            }
            var base =
                MeBotClassifier.baseGrammarAndLexicalScoreBp(
                    intent,
                    utterance,
                    contacts,
                    entityAliases,
                )
            if (aliasHit != null && aliasHit.intent == intent) {
                base = maxOf(base, aliasHit.weightBp)
            }
            if (frameHit != null && frameHit.first == intent) {
                base = maxOf(base, FRAME_INDUCED_BP)
            }
            val residual =
                if (!intent.destructive && base >= 2_500) computeResidualBp(intent, features) else 0
            val total = (base + residual).coerceIn(0, 10_000)
            scores += intent to total
        }
        return scores.sortedWith(
            compareByDescending<Pair<MeBotIntent, Int>> { it.second }.thenBy { it.first.ordinal }
        )
    }

    private fun computeResidualBp(intent: MeBotIntent, features: List<String>): Int {
        val map = residualWeights[intent] ?: return 0
        var sum = 0
        for (f in features) sum += map[f] ?: 0
        return sum.coerceIn(-RESIDUAL_TOTAL_CAP_BP, RESIDUAL_TOTAL_CAP_BP)
    }

    private fun adjustResidualWeights(intent: MeBotIntent, features: List<String>, deltaBp: Int) {
        val map = residualWeights.getOrPut(intent) { HashMap() }
        for (f in features) {
            val next =
                ((map[f] ?: 0) + deltaBp).coerceIn(
                    -RESIDUAL_FEATURE_CAP_BP,
                    RESIDUAL_FEATURE_CAP_BP,
                )
            if (next == 0) map.remove(f) else map[f] = next
        }
    }

    private fun mergeAliasDefaults(foldedPhrase: String, extracted: MeBotSlots): MeBotSlots {
        val alias = aliases[foldedPhrase] ?: return extracted
        return MeBotAdaptation.mergeSlots(alias.slots, extracted)
    }

    private fun clearPendingTurn() {
        pendingUtterance = null
        pendingIntent = null
        pendingSlots = null
        pendingCandidates = emptyList()
    }

    private fun <K, V> trimLruMap(
        map: LinkedHashMap<K, V>,
        maxEntries: Int,
        timestampOf: (V) -> Long,
    ) {
        while (map.size > maxEntries) {
            val oldestKey = map.entries.minByOrNull { timestampOf(it.value) }?.key ?: break
            map.remove(oldestKey)
        }
    }
}
