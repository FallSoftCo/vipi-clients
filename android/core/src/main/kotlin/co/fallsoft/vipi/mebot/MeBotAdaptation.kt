package co.fallsoft.vipi.mebot

import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.RoutineWindowKind

/**
 * Pure value-masked Slot-Generalized Frame Induction (`<TIME_RANGE> bed`, reversed-role `until
 * <TIME> from <TIME> hush`, `<CONTACT> hush <DURATION>`), deterministic slot merging, and pure
 * `MeBotVaultState` transitions for `MeBotEngine`.
 */
internal object MeBotAdaptation {
    fun tryInduceFrame(
        frames: MutableList<InducedFrame>,
        maxFrames: Int,
        utterance: NormalizedUtterance,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Long,
    ): Boolean {
        if (intent != MeBotIntent.SET_ROUTINE_WINDOW && intent != MeBotIntent.MUTE_CONTACT) {
            return false
        }
        val pattern = ArrayList<String>()
        val roles = ArrayList<FrameSlotRole>()
        val folded = utterance.foldedText
        val untilFrom =
            Regex("^until\\s+\\S+(?:\\s*(?:am|pm))?\\s+from\\s+\\S+(?:\\s*(?:am|pm))?\\s+(.+)$")
                .find(folded)
        if (untilFrom != null && intent == MeBotIntent.SET_ROUTINE_WINDOW) {
            val tailTokens = untilFrom.groupValues[1].trim().split(' ').filter { it.isNotEmpty() }
            pattern += listOf("until", "<TIME>", "from", "<TIME>") + tailTokens
            roles += listOf(FrameSlotRole.TIME_END, FrameSlotRole.TIME_START)
        } else {
            val rangePrefix =
                Regex(
                        "^(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?\\s*(?:to|-)\\s*\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)\\s+(.+)$"
                    )
                    .find(folded)
            if (rangePrefix != null && intent == MeBotIntent.SET_ROUTINE_WINDOW) {
                val tailTokens =
                    rangePrefix.groupValues[2].trim().split(' ').filter { it.isNotEmpty() }
                pattern += listOf("<TIME_RANGE>") + tailTokens
                roles += listOf(FrameSlotRole.TIME_START, FrameSlotRole.TIME_END)
            } else if (intent == MeBotIntent.MUTE_CONTACT) {
                val rawToks = utterance.rawTokens
                if (rawToks.size == 3 && Regex("^\\d+[hm]$").matches(rawToks[2])) {
                    pattern += listOf("<CONTACT>", rawToks[1], "<DURATION>")
                    roles += listOf(FrameSlotRole.CONTACT, FrameSlotRole.DURATION)
                }
            }
        }
        if (pattern.isEmpty()) return false
        frames.removeAll { it.patternTokens == pattern }
        frames +=
            InducedFrame(
                patternTokens = pattern,
                roles = roles,
                intent = intent,
                defaultWindowKind = slots.windowKind ?: RoutineWindowKind.DOWNTIME,
                confirmCount = 2,
                lastUsedMs = nowMs,
            )
        while (frames.size > maxFrames) {
            val oldest = frames.minByOrNull { it.lastUsedMs } ?: break
            frames.remove(oldest)
        }
        return true
    }

    fun matchInducedFrame(
        frames: List<InducedFrame>,
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Pair<MeBotIntent, MeBotSlots>? {
        val folded = utterance.foldedText
        for (frame in frames) {
            if (
                frame.patternTokens.size >= 5 &&
                    frame.patternTokens.take(4) == listOf("until", "<TIME>", "from", "<TIME>")
            ) {
                val tail = frame.patternTokens.drop(4).joinToString(" ")
                if (folded.startsWith("until ") && folded.endsWith(" $tail")) {
                    val tr = MeBotClassifier.extractTimeRange(folded, frame.defaultWindowKind)
                    if (tr.startMin != null && tr.endMin != null) {
                        return frame.intent to
                            MeBotSlots(
                                windowKind = frame.defaultWindowKind,
                                startMin = tr.startMin,
                                endMin = tr.endMin,
                                daysMask = RoutineWindowSpec.ALL_DAYS_MASK,
                            )
                    }
                }
            } else if (frame.patternTokens.firstOrNull() == "<TIME_RANGE>") {
                val tail = frame.patternTokens.drop(1).joinToString(" ")
                if (folded.endsWith(" $tail")) {
                    val prefix = folded.removeSuffix(" $tail").trim()
                    val tr = MeBotClassifier.extractTimeRange(prefix, frame.defaultWindowKind)
                    if (tr.startMin != null && tr.endMin != null) {
                        return frame.intent to
                            MeBotSlots(
                                windowKind = frame.defaultWindowKind,
                                startMin = tr.startMin,
                                endMin = tr.endMin,
                                daysMask = RoutineWindowSpec.ALL_DAYS_MASK,
                            )
                    }
                }
            } else if (
                frame.patternTokens.size == 3 &&
                    frame.patternTokens[0] == "<CONTACT>" &&
                    frame.patternTokens[2] == "<DURATION>"
            ) {
                val toks = utterance.rawTokens
                if (
                    toks.size == 3 &&
                        toks[1] == frame.patternTokens[1] &&
                        Regex("^\\d+[hm]$").matches(toks[2])
                ) {
                    val slots =
                        MeBotClassifier.extractSlots(
                            frame.intent,
                            utterance,
                            contacts,
                            entityAliases,
                        )
                    if (slots.contactId != null || slots.ambiguousContactIds.isNotEmpty()) {
                        return frame.intent to slots
                    }
                }
            }
        }
        return null
    }

    fun computeMutatedVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Long,
    ): MeBotVaultState {
        val routineMutated = mutateRoutineAndAlertsVault(vault, intent, slots, nowMs)
        if (routineMutated != null) return routineMutated
        return mutateProfileAndNotesVault(vault, intent, slots)
    }

    private fun mutateRoutineAndAlertsVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Long,
    ): MeBotVaultState? {
        if (intent == MeBotIntent.SET_ROUTINE_WINDOW) {
            val kind = slots.windowKind ?: RoutineWindowKind.DOWNTIME
            val spec =
                RoutineWindowSpec(
                    kind = kind,
                    startMin = slots.startMin ?: 1380,
                    endMin = slots.endMin ?: 420,
                    daysMask = slots.daysMask ?: RoutineWindowSpec.ALL_DAYS_MASK,
                )
            return vault.copy(routineWindows = vault.routineWindows + (kind to spec))
        }
        if (intent == MeBotIntent.PAUSE_ROUTINE) {
            val durMin = slots.durationMin ?: 480
            return vault.copy(routinePausedUntilMs = nowMs + durMin.toLong() * 60_000L)
        }
        if (intent == MeBotIntent.SET_CONTACT_ETIQUETTE) {
            val cid = slots.contactId ?: return vault
            val ov = slots.etiquetteOverride ?: ContactEtiquetteOverride.VIP
            return vault.copy(contactEtiquette = vault.contactEtiquette + (cid to ov))
        }
        if (intent == MeBotIntent.TOGGLE_ROUTINE_SHARING) {
            val nextEnabled = slots.enabled ?: !vault.routineSharingEnabled
            return vault.copy(routineSharingEnabled = nextEnabled)
        }
        if (intent == MeBotIntent.MUTE_CONTACT) {
            return applyMuteContactVault(vault, slots, nowMs)
        }
        if (intent == MeBotIntent.TOGGLE_MESSAGE_PREVIEWS) {
            return vault.copy(messagePreviewsEnabled = slots.enabled ?: false)
        }
        if (intent == MeBotIntent.MANAGE_CUSTOM_SOUND) {
            return vault.copy(customSoundMode = "default")
        }
        return null
    }

    private fun applyMuteContactVault(
        vault: MeBotVaultState,
        slots: MeBotSlots,
        nowMs: Long,
    ): MeBotVaultState {
        val cid = slots.contactId ?: return vault
        if (slots.enabled == false) {
            return vault.copy(mutedContactsUntilMs = vault.mutedContactsUntilMs - cid)
        }
        val durMs = (slots.durationMin ?: 120).toLong() * 60_000L
        return vault.copy(
            mutedContactsUntilMs = vault.mutedContactsUntilMs + (cid to (nowMs + durMs))
        )
    }

    private fun mutateProfileAndNotesVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots,
    ): MeBotVaultState {
        if (intent == MeBotIntent.SWITCH_PRACTICE_LANGUAGE) {
            return vault.copy(practiceLanguage = slots.languageCode ?: vault.practiceLanguage)
        }
        if (intent == MeBotIntent.MANAGE_PAYMENT_HANDLE) {
            val rail = slots.paymentRail ?: return vault
            val h = slots.paymentHandle ?: return vault
            return vault.copy(paymentHandles = vault.paymentHandles + (rail to h))
        }
        if (intent == MeBotIntent.CREATE_CHECKLIST) {
            if (slots.checklistItems.isEmpty()) return vault
            return vault.copy(checklists = vault.checklists + listOf(slots.checklistItems))
        }
        if (intent == MeBotIntent.SET_REMINDER) {
            val text = slots.reminderText ?: return vault
            val bucket = slots.reminderWhenBucket ?: "tomorrow"
            return vault.copy(reminders = vault.reminders + (text to bucket))
        }
        return vault
    }

    fun mergeSlots(base: MeBotSlots, patch: MeBotSlots): MeBotSlots {
        val core = mergeRoutineAndContactSlots(base, patch)
        return mergeFeatureSlots(core, patch)
    }

    private fun mergeRoutineAndContactSlots(base: MeBotSlots, patch: MeBotSlots): MeBotSlots {
        val ambContacts =
            if (patch.contactId != null) emptyList()
            else patch.ambiguousContactIds.ifEmpty { base.ambiguousContactIds }
        val ambTimes =
            if (patch.startMin != null && patch.endMin != null) emptyList()
            else patch.ambiguousTimeOptions.ifEmpty { base.ambiguousTimeOptions }
        return base.copy(
            windowKind = patch.windowKind ?: base.windowKind,
            startMin = patch.startMin ?: base.startMin,
            endMin = patch.endMin ?: base.endMin,
            daysMask = patch.daysMask ?: base.daysMask,
            durationMin = patch.durationMin ?: base.durationMin,
            contactId = patch.contactId ?: base.contactId,
            ambiguousContactIds = ambContacts,
            ambiguousTimeOptions = ambTimes,
            etiquetteOverride = patch.etiquetteOverride ?: base.etiquetteOverride,
            enabled = patch.enabled ?: base.enabled,
        )
    }

    private fun mergeFeatureSlots(base: MeBotSlots, patch: MeBotSlots): MeBotSlots {
        val sound =
            if (patch.soundAction != null && patch.soundAction != "overview") patch.soundAction
            else base.soundAction ?: patch.soundAction
        return base.copy(
            soundAction = sound,
            languageCode = patch.languageCode ?: base.languageCode,
            lookupQuery = patch.lookupQuery ?: base.lookupQuery,
            checklistItems = patch.checklistItems.ifEmpty { base.checklistItems },
            reminderText = patch.reminderText ?: base.reminderText,
            reminderWhenBucket = patch.reminderWhenBucket ?: base.reminderWhenBucket,
            filterTag = patch.filterTag ?: base.filterTag,
            filterFacet = patch.filterFacet ?: base.filterFacet,
            sandboxMode = patch.sandboxMode ?: base.sandboxMode,
            paymentRail = patch.paymentRail ?: base.paymentRail,
            paymentHandle = patch.paymentHandle ?: base.paymentHandle,
        )
    }
}
