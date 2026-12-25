package co.fallsoft.vipi.mebot

import co.fallsoft.vipi.etiquette.RoutineWindowKind

/**
 * Stage 1.5 Capture-First Narrative-vs-Command Guard, Stage 2 Multi-Layer Deterministic Scorer, and
 * Stage 4 Typed Slot Extractors.
 */
object MeBotClassifier {
    private val pastReflectivePhrases: List<String> =
        listOf(
            "last night",
            "yesterday",
            "earlier today",
            "couldn't",
            "couldnt",
            "didn't",
            "didnt",
            "long flight",
            "today was",
            "woke up",
            "felt like",
            "thinking about",
            "wonder if",
            "hard to",
            "i wish",
            "sat by",
            "finally feeling",
        )

    private val pastReflectiveTokens: Set<String> =
        setOf(
            "was",
            "were",
            "felt",
            "exhausted",
            "grateful",
            "dreamed",
            "slept",
            "yesterday",
            "couldnt",
            "didnt",
        )

    private val explicitCommandPrefixes: List<String> =
        listOf(
            "when i say ",
            "when i type ",
            "remind me ",
            "checklist:",
            "todo:",
            "how do i say ",
            "translate ",
            "grammar:",
            "set downtime",
            "set focus",
            "set quiet",
            "mute ",
            "unmute ",
            "switch practice language",
            "switch language",
        )

    private val languageAliases: Map<String, String> =
        mapOf(
            "japanese" to "ja",
            "ja" to "ja",
            "spanish" to "es",
            "espanol" to "es",
            "es" to "es",
            "french" to "fr",
            "francais" to "fr",
            "fr" to "fr",
            "german" to "de",
            "deutsch" to "de",
            "de" to "de",
            "italian" to "it",
            "italiano" to "it",
            "it" to "it",
            "portuguese" to "pt",
            "portugues" to "pt",
            "pt" to "pt",
            "korean" to "ko",
            "ko" to "ko",
            "chinese" to "zh",
            "mandarin" to "zh",
            "zh" to "zh",
            "arabic" to "ar",
            "ar" to "ar",
            "hindi" to "hi",
            "hi" to "hi",
            "russian" to "ru",
            "ru" to "ru",
            "turkish" to "tr",
            "tr" to "tr",
            "swahili" to "sw",
            "kiswahili" to "sw",
            "sw" to "sw",
            "hebrew" to "he",
            "he" to "he",
            "english" to "en",
            "en" to "en",
        )

    fun evaluateNarrativeGuard(
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Boolean,
    ): NarrativeCheckResult {
        val folded = utterance.foldedText
        if (explicitCommandPrefixes.any { folded.startsWith(it) }) {
            return NarrativeCheckResult(false, "explicit_command_prefix", emptyList())
        }
        val hasReflectivePhrase = pastReflectivePhrases.any { folded.contains(it) }
        val hasReflectiveToken = utterance.rawTokens.any { it in pastReflectiveTokens }
        val multiSentenceOrLong =
            utterance.rawTokens.size > 12 ||
                utterance.rawText.contains('\n') ||
                utterance.rawText.count { it == '.' || it == ';' } >= 2

        if (!hasReflectivePhrase && !hasReflectiveToken && !multiSentenceOrLong) {
            return NarrativeCheckResult(false, "concise_non_narrative", emptyList())
        }
        val reason =
            when {
                hasReflectivePhrase || hasReflectiveToken -> "past_or_reflective_narrative"
                else -> "long_braindump_capture"
            }
        val chips =
            extractCueChips(utterance, contacts, knownLanguage, targetLanguage, isHoldingToReveal)
        return NarrativeCheckResult(true, reason, chips)
    }

    fun extractCueChips(
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Boolean,
    ): List<MeBotCueChip> {
        val chips = ArrayList<MeBotCueChip>(2)
        val checklistItems = extractImplicitListItems(utterance.rawText)
        if (checklistItems.size >= 2) {
            chips +=
                MeBotCueChip(
                    kind = MeBotCueChipKind.MAKE_CHECKLIST,
                    label =
                        MeBotImmersionRenderer.resolveChromeString(
                            "make_checklist",
                            knownLanguage,
                            targetLanguage,
                            isHoldingToReveal,
                        ),
                    payload = checklistItems.joinToString("|"),
                )
        }
        val futureBucket = extractFutureReminderBucket(utterance)
        if (futureBucket != null && chips.size < 2) {
            chips +=
                MeBotCueChip(
                    kind = MeBotCueChipKind.REMIND_ME,
                    label =
                        MeBotImmersionRenderer.resolveChromeString(
                            "remind_me",
                            knownLanguage,
                            targetLanguage,
                            isHoldingToReveal,
                        ),
                    payload = futureBucket,
                )
        }
        if (chips.size < 2) {
            val mentioned = findSingleTrustedContactMention(utterance, contacts)
            if (mentioned != null) {
                val baseLabel =
                    MeBotImmersionRenderer.resolveChromeString(
                        "open_chat",
                        knownLanguage,
                        targetLanguage,
                        isHoldingToReveal,
                    )
                chips +=
                    MeBotCueChip(
                        kind = MeBotCueChipKind.OPEN_CHAT,
                        label = "$baseLabel: ${mentioned.displayName}",
                        payload = mentioned.id,
                    )
            }
        }
        return chips.take(2)
    }

    private fun extractImplicitListItems(rawText: String): List<String> {
        val bulletLines =
            rawText
                .lines()
                .map { it.trim() }
                .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                .map { it.drop(2).trim() }
                .filter { it.isNotEmpty() }
        if (bulletLines.size >= 2) return bulletLines

        val buyOrPackMatch =
            Regex(
                    "\\b(?:buy|pack|grab|bring|pick up|need)\\s+([^.;!?\\n]+)",
                    RegexOption.IGNORE_CASE,
                )
                .find(rawText)
        val clause = buyOrPackMatch?.groupValues?.get(1) ?: return emptyList()
        if (!clause.contains(',')) return emptyList()
        val cleanedClause =
            clause
                .replace(
                    Regex("\\s+and\\s+(?:ask|call|text|email|tell)\\b.*$", RegexOption.IGNORE_CASE),
                    "",
                )
                .replace(Regex("\\s+(?:tomorrow|tonight|today)\\b.*$", RegexOption.IGNORE_CASE), "")
        return cleanedClause
            .split(Regex(",|\\band\\b", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= 48 }
    }

    private fun extractFutureReminderBucket(utterance: NormalizedUtterance): String? {
        val folded = utterance.foldedText
        if (folded.contains("last night") || folded.contains("yesterday")) {
            if (
                !utterance.canonicalTokens.contains("tomorrow") &&
                    !utterance.canonicalTokens.contains("friday")
            ) {
                return null
            }
        }
        return when {
            "tomorrow" in utterance.canonicalTokens -> "tomorrow"
            "tonight" in utterance.canonicalTokens -> "tonight"
            "friday" in utterance.canonicalTokens -> "friday"
            folded.contains("next week") -> "next_week"
            else -> null
        }
    }

    private fun findSingleTrustedContactMention(
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
    ): MeBotContact? {
        val trusted = contacts.filter { it.trusted }
        val matches = trusted.filter { c ->
            val handleFolded = "@" + MeBotNormalizer.foldText(c.handle)
            val firstName = MeBotNormalizer.foldText(c.displayName).substringBefore(' ')
            handleFolded in utterance.handles ||
                (firstName.length >= 3 && firstName in utterance.rawTokens)
        }
        return matches.singleOrNull()
    }

    fun extractSlots(
        intent: MeBotIntent,
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): MeBotSlots {
        val tokens = utterance.canonicalTokens
        val windowKind = detectWindowKind(tokens)
        val timeParse = extractTimeRange(utterance.foldedText, windowKind)
        val duration = extractDurationMinutes(utterance.foldedText, tokens)
        val (contactId, ambiguousContacts) = resolveContact(utterance, contacts, entityAliases)
        val langCode = tokens.firstNotNullOfOrNull { languageAliases[it] }
        val enabledFlag = resolveBooleanToggle(intent, utterance)
        val daysMask =
            extractDaysMask(tokens)
                ?: if (intent == MeBotIntent.SET_ROUTINE_WINDOW) RoutineWindowSpec.ALL_DAYS_MASK
                else null
        val checklistItems = extractCommandChecklistItems(utterance.rawText)
        val reminderBucket = extractFutureReminderBucket(utterance) ?: "tomorrow"
        val reminderText = extractReminderBody(utterance.rawText)
        val lookupQuery = extractLanguageLookupQuery(utterance.rawText)
        val filterTag = utterance.hashtags.firstOrNull()
        val (rail, payHandle) = extractPaymentSlot(utterance)
        return MeBotSlots(
            windowKind = windowKind,
            startMin = timeParse.startMin,
            endMin = timeParse.endMin,
            daysMask = daysMask,
            durationMin = duration,
            contactId = contactId,
            ambiguousContactIds = ambiguousContacts,
            ambiguousTimeOptions = timeParse.ambiguousOptions,
            etiquetteOverride = MeBotSlots.detectEtiquetteOverride(tokens),
            enabled = enabledFlag,
            soundAction = MeBotSlots.detectSoundAction(tokens),
            languageCode = langCode,
            lookupQuery = lookupQuery,
            checklistItems = checklistItems,
            reminderText = reminderText,
            reminderWhenBucket = if (intent == MeBotIntent.SET_REMINDER) reminderBucket else null,
            filterTag = filterTag,
            filterFacet = MeBotSlots.detectFilterFacet(tokens),
            sandboxMode =
                if (intent == MeBotIntent.PRACTICE_SANDBOX) MeBotSlots.detectSandboxMode(tokens)
                else null,
            paymentRail = rail,
            paymentHandle = payHandle,
        )
    }

    private fun detectWindowKind(tokens: List<String>): RoutineWindowKind? =
        when {
            tokens.any { it in setOf("downtime", "sleep", "bed", "bedtime", "quiet") } ->
                RoutineWindowKind.DOWNTIME
            "focus" in tokens -> RoutineWindowKind.FOCUS
            "lunch" in tokens -> RoutineWindowKind.LUNCH
            tokens.containsAll(listOf("after", "work")) -> RoutineWindowKind.AFTER_WORK
            else -> null
        }

    data class TimeRangeParse(
        val startMin: Int? = null,
        val endMin: Int? = null,
        val ambiguousOptions: List<String> = emptyList(),
        val reversedOrder: Boolean = false,
    )

    fun extractTimeRange(folded: String, windowKind: RoutineWindowKind?): TimeRangeParse {
        val untilFrom =
            Regex(
                    "\\buntil\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s+from\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b"
                )
                .find(folded)
        if (untilFrom != null) {
            val end =
                resolveClockMinutes(
                    untilFrom.groupValues[1].toInt(),
                    untilFrom.groupValues[2].toIntOrNull() ?: 0,
                    untilFrom.groupValues[3],
                    isStart = false,
                    windowKind = windowKind,
                )
            val start =
                resolveClockMinutes(
                    untilFrom.groupValues[4].toInt(),
                    untilFrom.groupValues[5].toIntOrNull() ?: 0,
                    untilFrom.groupValues[6],
                    isStart = true,
                    windowKind = windowKind,
                )
            return TimeRangeParse(startMin = start, endMin = end, reversedOrder = true)
        }

        val rangeMatch =
            Regex(
                    "\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s*(?:to|-)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b"
                )
                .find(folded)
        if (rangeMatch != null) {
            return parseForwardTimeRange(rangeMatch.groupValues, folded, windowKind)
        }

        val aroundSingle =
            Regex("\\baround\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b").find(folded)
        if (aroundSingle != null && windowKind == RoutineWindowKind.LUNCH) {
            return parseLunchAroundSingle(aroundSingle.groupValues)
        }
        return TimeRangeParse()
    }

    private fun parseForwardTimeRange(
        groups: List<String>,
        folded: String,
        windowKind: RoutineWindowKind?,
    ): TimeRangeParse {
        val h1 = groups[1].toInt()
        val m1 = groups[2].toIntOrNull() ?: 0
        val ap1 = groups[3]
        val h2 = groups[4].toInt()
        val m2 = groups[5].toIntOrNull() ?: 0
        val ap2 = groups[6]
        val hasDayAnchor =
            folded.contains("weekdays") ||
                folded.contains("morning") ||
                folded.contains("evening") ||
                folded.contains("night")
        if (
            ap1.isEmpty() &&
                ap2.isEmpty() &&
                h1 in 1..11 &&
                h2 in 1..11 &&
                h1 < h2 &&
                windowKind == RoutineWindowKind.FOCUS &&
                !hasDayAnchor
        ) {
            val amOpt = "%02d:%02d-%02d:%02d".format(h1, m1, h2, m2)
            val pmOpt = "%02d:%02d-%02d:%02d".format(h1 + 12, m1, h2 + 12, m2)
            return TimeRangeParse(ambiguousOptions = listOf(amOpt, pmOpt))
        }
        val start = resolveClockMinutes(h1, m1, ap1, isStart = true, windowKind = windowKind)
        val end = resolveClockMinutes(h2, m2, ap2, isStart = false, windowKind = windowKind)
        return TimeRangeParse(startMin = start, endMin = end)
    }

    private fun parseLunchAroundSingle(groups: List<String>): TimeRangeParse {
        val h = groups[1].toInt()
        val m = groups[2].toIntOrNull() ?: 0
        val ap = groups[3]
        val start =
            when {
                ap == "pm" && h < 12 -> (h + 12) * 60 + m
                ap == "am" && h == 12 -> m
                h in 1..6 -> (h + 12) * 60 + m
                else -> h * 60 + m
            }
        return TimeRangeParse(startMin = start, endMin = (start + 60) % 1440)
    }

    private fun resolveClockMinutes(
        hour: Int,
        minute: Int,
        meridiem: String,
        isStart: Boolean,
        windowKind: RoutineWindowKind?,
    ): Int {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        if (meridiem == "am") return (if (h == 12) 0 else h) * 60 + m
        if (meridiem == "pm") return (if (h < 12) h + 12 else h) * 60 + m
        if (h >= 13 || h == 0) return h * 60 + m
        if (windowKind == RoutineWindowKind.DOWNTIME) {
            return if (isStart) {
                (if (h == 12) 0 else if (h >= 7) h + 12 else h) * 60 + m
            } else {
                (if (h == 12) 12 else h) * 60 + m
            }
        }
        if (!isStart && h in 1..6) return (h + 12) * 60 + m
        return h * 60 + m
    }

    private fun extractDaysMask(tokens: List<String>): Int? {
        if ("weekdays" in tokens) return RoutineWindowSpec.WEEKDAYS_MASK
        if ("weekends" in tokens) return RoutineWindowSpec.WEEKENDS_MASK
        var mask = 0
        val dayBits =
            mapOf(
                "monday" to 1,
                "mon" to 1,
                "tuesday" to 2,
                "tue" to 2,
                "wednesday" to 4,
                "wed" to 4,
                "thursday" to 8,
                "thu" to 8,
                "friday" to 16,
                "fri" to 16,
                "saturday" to 32,
                "sat" to 32,
                "sunday" to 64,
                "sun" to 64,
            )
        for (tok in tokens) {
            val bit = dayBits[tok]
            if (bit != null) mask = mask or bit
        }
        return if (mask != 0) mask else null
    }

    private fun extractDurationMinutes(folded: String, tokens: List<String>): Int? {
        val hm =
            Regex("\\b(\\d{1,2})\\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes)\\b")
                .find(folded)
        if (hm != null) {
            val amount = hm.groupValues[1].toInt()
            val unit = hm.groupValues[2]
            return if (unit.startsWith('h')) amount * 60 else amount
        }
        if ("tonight" in tokens) return 480
        if ("forever" in tokens || "always" in tokens) return -1
        return null
    }

    private fun resolveContact(
        utterance: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Pair<String?, List<String>> {
        for (handle in utterance.handles) {
            val clean = handle.removePrefix("@")
            val exact = contacts.firstOrNull { MeBotNormalizer.foldText(it.handle) == clean }
            if (exact != null) return exact.id to emptyList()
        }
        for (tok in utterance.rawTokens) {
            val aliasedId = entityAliases[tok]
            if (aliasedId != null && contacts.any { it.id == aliasedId }) {
                return aliasedId to emptyList()
            }
        }
        val nameMatches = contacts.filter { c ->
            val full = MeBotNormalizer.foldText(c.displayName)
            val first = full.substringBefore(' ')
            val handle = MeBotNormalizer.foldText(c.handle)
            utterance.foldedText.contains(full) ||
                first in utterance.rawTokens ||
                handle in utterance.rawTokens
        }
        return when {
            nameMatches.size == 1 -> nameMatches[0].id to emptyList()
            nameMatches.size > 1 -> null to nameMatches.map { it.id }.sorted()
            else -> null to emptyList()
        }
    }

    private fun resolveBooleanToggle(
        intent: MeBotIntent,
        utterance: NormalizedUtterance,
    ): Boolean? {
        val neg = utterance.negatedTokens
        return when (intent) {
            MeBotIntent.TOGGLE_ROUTINE_SHARING ->
                !("share" in neg || "sharing" in neg || "quiet" in neg || "timezone" in neg)
            MeBotIntent.TOGGLE_MESSAGE_PREVIEWS ->
                !("previews" in neg || "preview" in neg || "off" in utterance.canonicalTokens)
            MeBotIntent.MUTE_CONTACT -> !("mute" in neg)
            else -> null
        }
    }

    private fun extractCommandChecklistItems(rawText: String): List<String> {
        val trimmed = rawText.trim()
        val colonIdx = trimmed.indexOf(':')
        val firstComma = trimmed.indexOf(',').let { if (it < 0) Int.MAX_VALUE else it }
        val body =
            if (colonIdx in 1..24 && colonIdx < firstComma) {
                trimmed.substring(colonIdx + 1).trim()
            } else {
                trimmed
                    .replace(
                        Regex(
                            "^(?:make\\s+)?(?:a\\s+)?(?:checklist|todo)\\s*:?\\s*",
                            RegexOption.IGNORE_CASE,
                        ),
                        "",
                    )
                    .trim()
            }
        if (body.isEmpty()) return emptyList()
        return body
            .split(Regex(",|\\n|\\band\\b", RegexOption.IGNORE_CASE))
            .map { it.trim().trimStart('-', '*', '•').trim() }
            .filter { it.isNotEmpty() }
    }

    private fun extractReminderBody(rawText: String): String? {
        val cleaned =
            rawText
                .replace(
                    Regex(
                        "^(?:please\\s+)?(?:remind(?:\\s+me)?|reminder|remidner)(?:\\s+(?:tomorrow|tmrw|tmr|tonight|friday))?(?:\\s+to)?\\s*:?\\s*",
                        RegexOption.IGNORE_CASE,
                    ),
                    "",
                )
                .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun extractLanguageLookupQuery(rawText: String): String? {
        val howSay =
            Regex(
                    "how\\s+do\\s+i\\s+say\\s+(.+?)(?:\\s+in\\s+[A-Za-z]+)?\\??$",
                    RegexOption.IGNORE_CASE,
                )
                .find(rawText.trim())
        if (howSay != null) return howSay.groupValues[1].trim('"', '\'', ' ')
        val prefixed =
            Regex("^(?:translate|grammar\\s*:|meaning\\s+of)\\s+(.+)$", RegexOption.IGNORE_CASE)
                .find(rawText.trim())
        return prefixed?.groupValues?.get(1)?.trim('"', '\'', ' ')
    }

    private fun extractPaymentSlot(utterance: NormalizedUtterance): Pair<String?, String?> {
        val rails = setOf("venmo", "cashapp", "paypal", "wise", "revolut")
        val rail = utterance.canonicalTokens.firstOrNull { it in rails }
        val handle = utterance.handles.firstOrNull()
        return if (rail != null) rail to handle else null to null
    }

    fun extractResidualFeatures(u: NormalizedUtterance): List<String> {
        val feats = ArrayList<String>(u.canonicalTokens.size * 2)
        for (tok in u.canonicalTokens) {
            feats += if (tok in u.negatedTokens) "NEG_$tok" else "TOK_$tok"
        }
        for (i in 0 until u.canonicalTokens.size - 1) {
            feats += "BI_${u.canonicalTokens[i]}_${u.canonicalTokens[i + 1]}"
        }
        return feats
    }

    fun baseGrammarAndLexicalScoreBp(
        intent: MeBotIntent,
        u: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Int {
        val routineOrAlert = scoreRoutineAndAlertIntentsBp(intent, u, contacts, entityAliases)
        if (routineOrAlert >= 0) return routineOrAlert
        val profile = scoreProfileIntentsBp(intent, u)
        if (profile >= 0) return profile
        val practice = scorePracticeIntentsBp(intent, u)
        if (practice >= 0) return practice
        val tasks = scoreTaskAndJournalIntentsBp(intent, u)
        if (tasks >= 0) return tasks
        return scoreSystemUtilityIntentsBp(intent, u)
    }

    private fun scoreRoutineAndAlertIntentsBp(
        intent: MeBotIntent,
        u: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Int {
        val toks = u.canonicalTokens
        val neg = u.negatedTokens
        if (intent == MeBotIntent.SET_ROUTINE_WINDOW) {
            val wk = detectWindowKind(toks) ?: RoutineWindowKind.DOWNTIME
            val tr = extractTimeRange(u.foldedText, wk)
            val hasTime = tr.startMin != null || tr.ambiguousOptions.isNotEmpty()
            return scoreRoutineWindow(toks, neg, hasTime)
        }
        if (intent == MeBotIntent.PAUSE_ROUTINE) return scorePauseRoutine(toks, neg)
        if (intent == MeBotIntent.SET_CONTACT_ETIQUETTE) {
            return scoreContactEtiquette(toks, u, contacts, entityAliases)
        }
        if (intent == MeBotIntent.TOGGLE_ROUTINE_SHARING) return scoreRoutineSharing(toks)
        if (intent == MeBotIntent.MANAGE_CUSTOM_SOUND) return scoreCustomSound(toks, neg)
        if (intent == MeBotIntent.MUTE_CONTACT) {
            return scoreMuteContact(toks, neg, u, contacts, entityAliases)
        }
        if (intent == MeBotIntent.TOGGLE_MESSAGE_PREVIEWS) {
            return if ("previews" in toks || "preview" in toks) 8_800 else 0
        }
        return -1
    }

    private fun scoreProfileIntentsBp(intent: MeBotIntent, u: NormalizedUtterance): Int {
        val toks = u.canonicalTokens
        val f = u.foldedText
        if (intent == MeBotIntent.SHOW_PROFILE_CARD) {
            val phrases = listOf("my card", "what i share", "privacy mirror")
            return if ("profile" in toks || phrases.any { f.contains(it) }) 9_000 else 0
        }
        if (intent == MeBotIntent.SHARE_INVITE_LINK) {
            return if ("invite" in toks || f.contains("my qr")) 8_900 else 0
        }
        if (intent == MeBotIntent.SWITCH_PRACTICE_LANGUAGE) {
            val verbs = setOf("switch", "change", "practice")
            return if ("language" in toks && toks.any { it in verbs }) 9_100 else 0
        }
        if (intent == MeBotIntent.MANAGE_PAYMENT_HANDLE) {
            val rails = setOf("venmo", "cashapp", "paypal", "wise", "revolut")
            return if (toks.any { it in rails }) 8_800 else 0
        }
        return -1
    }

    private fun scorePracticeIntentsBp(intent: MeBotIntent, u: NormalizedUtterance): Int {
        val toks = u.canonicalTokens
        val f = u.foldedText
        if (intent == MeBotIntent.PRACTICE_SANDBOX) {
            val verbs = setOf("practice", "try", "sandbox")
            val targets = setOf("gestures", "shallow", "deep", "sandbox", "ocr")
            return if (toks.any { it in verbs } && toks.any { it in targets }) 9_000 else 0
        }
        if (intent == MeBotIntent.LANGUAGE_LOOKUP) {
            val prefixes = listOf("how do i say ", "translate ", "grammar:")
            val hit = prefixes.any { f.startsWith(it) } || ("grammar" in toks && "meaning" in toks)
            return if (hit) 9_200 else 0
        }
        return -1
    }

    private fun scoreTaskAndJournalIntentsBp(intent: MeBotIntent, u: NormalizedUtterance): Int {
        val toks = u.canonicalTokens
        val f = u.foldedText
        if (intent == MeBotIntent.CREATE_CHECKLIST) {
            val leadHit =
                toks.firstOrNull() == "checklist" ||
                    toks.take(2) == listOf("make", "checklist") ||
                    f.startsWith("todo:")
            return if (leadHit) 9_200 else 0
        }
        if (intent == MeBotIntent.SET_REMINDER) {
            return if ("remind" in toks || "reminder" in toks) 9_000 else 0
        }
        if (intent == MeBotIntent.FILTER_JOURNAL) {
            val leads = setOf("show", "find", "my")
            val facets = setOf("voice", "checklists", "saved")
            val hasFacet = u.hashtags.isNotEmpty() || toks.any { it in facets }
            return if (toks.any { it in leads } && hasFacet) 8_700 else 0
        }
        return -1
    }

    private fun scoreSystemUtilityIntentsBp(intent: MeBotIntent, u: NormalizedUtterance): Int {
        val toks = u.canonicalTokens
        val f = u.foldedText
        if (intent == MeBotIntent.INSPECT_LEARNED_MEMORY) {
            val hit =
                "taught" in toks ||
                    toks.containsAll(listOf("my", "shortcuts")) ||
                    toks.containsAll(listOf("forget", "alias"))
            return if (hit) 9_100 else 0
        }
        if (intent == MeBotIntent.EXPORT_BACKUP) {
            return if ("backup" in toks || f.contains("vipihistory")) 8_900 else 0
        }
        if (intent == MeBotIntent.HELP_OVERVIEW) {
            return if (f in setOf("?", "help") || f.contains("what can you do")) 9_400 else 0
        }
        if (intent == MeBotIntent.OPEN_DELETE_ACCOUNT_SHEET) {
            val hit = toks.containsAll(listOf("delete", "my", "account")) && toks.size <= 5
            return if (hit) 9_500 else 0
        }
        if (intent == MeBotIntent.UNDO_LAST) return if (f == "undo") 10_000 else 0
        return 0
    }

    private fun scoreRoutineWindow(toks: List<String>, neg: Set<String>, hasTime: Boolean): Int {
        if ("quiet" in neg || "downtime" in neg || "routine" in neg) return 1_200
        val kws = setOf("downtime", "sleep", "bed", "bedtime", "quiet", "focus", "lunch")
        val hasKw = toks.any { it in kws }
        if (hasKw && hasTime) return 9_300
        if (hasKw && ("hours" in toks || "set" in toks)) return 7_200
        val wakeGuard =
            ("wake" in toks || "buzz" in toks) &&
                ("asleep" in toks || "before" in toks || "night" in toks)
        if (wakeGuard) return 8_400
        return if (hasKw && toks.size <= 2) 6_000 else 0
    }

    private fun scorePauseRoutine(toks: List<String>, neg: Set<String>): Int {
        if ("pause" in toks && ("routine" in toks || "quiet" in toks || "downtime" in toks)) {
            return 9_200
        }
        if (("quiet" in neg || "downtime" in neg) && "tonight" in toks) return 8_900
        if ("pause" in toks && "tonight" in toks) return 8_600
        return 0
    }

    private fun hasKnownContactCue(
        u: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Boolean {
        if (u.handles.isNotEmpty()) return true
        if (u.rawTokens.any { entityAliases.containsKey(it) }) return true
        return contacts.any {
            MeBotNormalizer.foldText(it.displayName).substringBefore(' ') in u.rawTokens
        }
    }

    private fun scoreContactEtiquette(
        toks: List<String>,
        u: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Int {
        if (!hasKnownContactCue(u, contacts, entityAliases)) return 0
        if (("allow" in toks || "vip" in toks) && ("downtime" in toks || "quiet" in toks)) {
            return 9_100
        }
        if ("always" in toks && "quiet" in toks) return 8_800
        return if ("quiet" in toks && toks.size <= 3) 6_300 else 0
    }

    private fun scoreRoutineSharing(toks: List<String>): Int {
        val targets = setOf("quiet", "hours", "routine", "timezone")
        val hit = ("share" in toks || "sharing" in toks) && toks.any { it in targets }
        return if (hit) 9_000 else 0
    }

    private fun scoreCustomSound(toks: List<String>, neg: Set<String>): Int {
        if ("sound" in neg || "off" in toks) return 2_600
        val actions = setOf("record", "play", "change", "my", "custom", "presets")
        if (("sound" in toks || "chime" in toks) && toks.any { it in actions }) return 9_000
        return if (toks == listOf("sound") || toks == listOf("chime")) 6_400 else 0
    }

    private fun scoreMuteContact(
        toks: List<String>,
        neg: Set<String>,
        u: NormalizedUtterance,
        contacts: List<MeBotContact>,
        entityAliases: Map<String, String>,
    ): Int {
        val hasContact = hasKnownContactCue(u, contacts, entityAliases)
        if (("mute" in toks || "unmute" in toks) && hasContact) return 9_200
        if ("sound" in neg && toks.size <= 3) return 6_500
        if ("quiet" in toks && hasContact && toks.size <= 3) return 6_200
        return if (toks == listOf("sound")) 5_900 else 0
    }
}
