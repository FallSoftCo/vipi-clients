import Foundation

/// Stage 1.5 Capture-First Narrative-vs-Command Guard and Stage 4 Typed Slot Extractors.
public enum MeBotClassifier: Sendable {
    public struct TimeRangeParse: Equatable, Sendable {
        public let startMin: Int?
        public let endMin: Int?
        public let ambiguousOptions: [String]
        public let reversedOrder: Bool

        public init(
            startMin: Int? = nil,
            endMin: Int? = nil,
            ambiguousOptions: [String] = [],
            reversedOrder: Bool = false
        ) {
            self.startMin = startMin
            self.endMin = endMin
            self.ambiguousOptions = ambiguousOptions
            self.reversedOrder = reversedOrder
        }
    }

    private static let pastReflectivePhrases: [String] = [
        "last night", "yesterday", "earlier today", "couldn't", "couldnt", "didn't", "didnt",
        "long flight", "today was", "woke up", "felt like", "thinking about", "wonder if",
        "hard to", "i wish", "sat by", "finally feeling"
    ]

    private static let pastReflectiveTokens: Set<String> = [
        "was", "were", "felt", "exhausted", "grateful", "dreamed", "slept", "yesterday",
        "couldnt", "didnt"
    ]

    private static let explicitCommandPrefixes: [String] = [
        "when i say ", "when i type ", "remind me ", "checklist:", "todo:", "how do i say ",
        "translate ", "grammar:", "set downtime", "set focus", "set quiet", "mute ", "unmute ",
        "switch practice language", "switch language"
    ]

    private static let languageAliases: [String: String] = [
        "japanese": "ja", "ja": "ja", "spanish": "es", "espanol": "es", "es": "es",
        "french": "fr", "francais": "fr", "fr": "fr", "german": "de", "deutsch": "de", "de": "de",
        "italian": "it", "italiano": "it", "it": "it", "portuguese": "pt", "portugues": "pt",
        "pt": "pt", "korean": "ko", "ko": "ko", "chinese": "zh", "mandarin": "zh", "zh": "zh",
        "arabic": "ar", "ar": "ar", "hindi": "hi", "hi": "hi", "russian": "ru", "ru": "ru",
        "turkish": "tr", "tr": "tr", "swahili": "sw", "kiswahili": "sw", "sw": "sw",
        "hebrew": "he", "he": "he", "english": "en", "en": "en"
    ]

    public static func evaluateNarrativeGuard(
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Bool
    ) -> NarrativeCheckResult {
        let folded = utterance.foldedText
        if explicitCommandPrefixes.contains(where: { folded.hasPrefix($0) }) {
            return NarrativeCheckResult(
                forceJournalCapture: false,
                reason: "explicit_command_prefix",
                cueChips: []
            )
        }
        let hasReflectivePhrase = pastReflectivePhrases.contains { folded.contains($0) }
        let hasReflectiveToken = utterance.rawTokens.contains { pastReflectiveTokens.contains($0) }
        let stopCount = utterance.rawText.filter { $0 == "." || $0 == ";" }.count
        let multiSentenceOrLong =
            utterance.rawTokens.count > 12 || utterance.rawText.contains("\n") || stopCount >= 2

        if !hasReflectivePhrase && !hasReflectiveToken && !multiSentenceOrLong {
            return NarrativeCheckResult(
                forceJournalCapture: false,
                reason: "concise_non_narrative",
                cueChips: []
            )
        }
        let reason =
            (hasReflectivePhrase || hasReflectiveToken)
            ? "past_or_reflective_narrative" : "long_braindump_capture"
        let chips = extractCueChips(
            utterance: utterance,
            contacts: contacts,
            knownLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            isHoldingToReveal: isHoldingToReveal
        )
        return NarrativeCheckResult(forceJournalCapture: true, reason: reason, cueChips: chips)
    }

    public static func extractCueChips(
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Bool
    ) -> [MeBotCueChip] {
        var chips: [MeBotCueChip] = []
        let checklistItems = extractImplicitListItems(utterance.rawText)
        if checklistItems.count >= 2 {
            let label = MeBotImmersionRenderer.resolveChromeString(
                key: "make_checklist",
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                isHoldingToReveal: isHoldingToReveal
            )
            chips.append(
                MeBotCueChip(
                    kind: .makeChecklist,
                    label: label,
                    payload: checklistItems.joined(separator: "|")
                )
            )
        }
        if chips.count < 2, let futureBucket = extractFutureReminderBucket(utterance) {
            let label = MeBotImmersionRenderer.resolveChromeString(
                key: "remind_me",
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                isHoldingToReveal: isHoldingToReveal
            )
            chips.append(MeBotCueChip(kind: .remindMe, label: label, payload: futureBucket))
        }
        if chips.count < 2, let mentioned = findSingleTrustedContactMention(utterance, contacts: contacts) {
            let base = MeBotImmersionRenderer.resolveChromeString(
                key: "open_chat",
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                isHoldingToReveal: isHoldingToReveal
            )
            chips.append(
                MeBotCueChip(
                    kind: .openChat,
                    label: "\(base): \(mentioned.displayName)",
                    payload: mentioned.id
                )
            )
        }
        return Array(chips.prefix(2))
    }

    private static func extractImplicitListItems(_ rawText: String) -> [String] {
        let bulletLines =
            rawText
            .components(separatedBy: .newlines)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { $0.hasPrefix("- ") || $0.hasPrefix("* ") || $0.hasPrefix("• ") }
            .map { String($0.dropFirst(2)).trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
        if bulletLines.count >= 2 { return bulletLines }

        guard
            let group = firstCapture(
                pattern: #"\b(?:buy|pack|grab|bring|pick up|need)\s+([^.;!?\n]+)"#,
                in: rawText,
                caseInsensitive: true
            ), group.contains(",")
        else {
            return []
        }
        let withoutAsk = replaceRegex(
            pattern: #"\s+and\s+(?:ask|call|text|email|tell)\b.*$"#,
            in: group,
            with: ""
        )
        let cleaned = replaceRegex(
            pattern: #"\s+(?:tomorrow|tonight|today)\b.*$"#,
            in: withoutAsk,
            with: ""
        )
        return splitByRegex(pattern: #",|\band\b"#, in: cleaned)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty && $0.count <= 48 }
    }

    public static func extractFutureReminderBucket(_ utterance: NormalizedUtterance) -> String? {
        let folded = utterance.foldedText
        if folded.contains("last night") || folded.contains("yesterday") {
            let hasFuture =
                utterance.canonicalTokens.contains("tomorrow")
                || utterance.canonicalTokens.contains("friday")
            if !hasFuture { return nil }
        }
        if utterance.canonicalTokens.contains("tomorrow") { return "tomorrow" }
        if utterance.canonicalTokens.contains("tonight") { return "tonight" }
        if utterance.canonicalTokens.contains("friday") { return "friday" }
        if folded.contains("next week") { return "next_week" }
        return nil
    }

    private static func findSingleTrustedContactMention(
        _ utterance: NormalizedUtterance,
        contacts: [MeBotContact]
    ) -> MeBotContact? {
        let matches = contacts.filter { contact in
            guard contact.trusted else { return false }
            let handleFolded = "@" + MeBotNormalizer.foldText(contact.handle)
            let first =
                MeBotNormalizer.foldText(contact.displayName)
                .split(separator: " ").first.map(String.init) ?? ""
            return utterance.handles.contains(handleFolded)
                || (first.count >= 3 && utterance.rawTokens.contains(first))
        }
        return matches.count == 1 ? matches[0] : nil
    }

    public static func extractSlots(
        intent: MeBotIntent,
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> MeBotSlots {
        let tokens = utterance.canonicalTokens
        let windowKind = detectWindowKind(tokens)
        let timeParse = extractTimeRange(folded: utterance.foldedText, windowKind: windowKind)
        let (contactId, ambiguousContacts) = resolveContact(
            utterance: utterance,
            contacts: contacts,
            entityAliases: entityAliases
        )
        let langCode = tokens.compactMap { languageAliases[$0] }.first
        let (rail, payHandle) = extractPaymentSlot(utterance)
        let remBucket = extractFutureReminderBucket(utterance) ?? "tomorrow"
        let rawDays = extractDaysMask(tokens)
        let daysMask = rawDays ?? (intent == .setRoutineWindow ? RoutineWindowSpec.allDaysMask : nil)
        return MeBotSlots(
            windowKind: windowKind,
            startMin: timeParse.startMin,
            endMin: timeParse.endMin,
            daysMask: daysMask,
            durationMin: extractDurationMinutes(folded: utterance.foldedText, tokens: tokens),
            contactId: contactId,
            ambiguousContactIds: ambiguousContacts,
            ambiguousTimeOptions: timeParse.ambiguousOptions,
            etiquetteOverride: detectEtiquetteOverride(tokens),
            enabled: resolveBooleanToggle(intent: intent, utterance: utterance),
            soundAction: detectSoundAction(tokens),
            languageCode: langCode,
            lookupQuery: extractLanguageLookupQuery(utterance.rawText),
            checklistItems: extractCommandChecklistItems(utterance.rawText),
            reminderText: extractReminderBody(utterance.rawText),
            reminderWhenBucket: intent == .setReminder ? remBucket : nil,
            filterTag: utterance.hashtags.first,
            filterFacet: detectFilterFacet(tokens),
            sandboxMode: intent == .practiceSandbox ? detectSandboxMode(tokens) : nil,
            paymentRail: rail,
            paymentHandle: payHandle
        )
    }

    private static func detectWindowKind(_ tokens: [String]) -> RoutineWindowKind? {
        let downtimeWords: Set<String> = ["downtime", "sleep", "bed", "bedtime", "quiet"]
        if tokens.contains(where: { downtimeWords.contains($0) }) { return .downtime }
        if tokens.contains("focus") { return .focus }
        if tokens.contains("lunch") { return .lunch }
        if tokens.contains("after") && tokens.contains("work") { return .afterWork }
        return nil
    }

    private static func detectEtiquetteOverride(_ tokens: [String]) -> ContactEtiquetteOverride? {
        if tokens.contains("vip") || tokens.contains("allow") { return .vip }
        if tokens.contains("quiet") || tokens.contains("silent") { return .quiet }
        if tokens.contains("default") { return .default }
        return nil
    }

    private static func detectSoundAction(_ tokens: [String]) -> String {
        if tokens.contains("record") { return "record" }
        if tokens.contains("play") || tokens.contains("preview") { return "play" }
        if tokens.contains("presets") || tokens.contains("preset") { return "presets" }
        if tokens.contains("default") || tokens.contains("reset") { return "reset_default" }
        return "overview"
    }

    private static func detectSandboxMode(_ tokens: [String]) -> String {
        if tokens.contains("shallow") { return "shallow" }
        if tokens.contains("deep") { return "deep" }
        if tokens.contains("quiet") { return "quiet_send" }
        if tokens.contains("photo") || tokens.contains("ocr") { return "photo_ocr" }
        return "gestures"
    }

    private static func detectFilterFacet(_ tokens: [String]) -> String? {
        if tokens.contains("voice") { return "voice" }
        if tokens.contains("checklist") || tokens.contains("checklists") { return "checklists" }
        if tokens.contains("saved") { return "saved" }
        if tokens.contains("week") { return "this_week" }
        return nil
    }

    public static func extractTimeRange(folded: String, windowKind: RoutineWindowKind?) -> TimeRangeParse {
        let untilPattern =
            #"\buntil\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\s+from\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b"#
        if let groups = MeBotAdaptation.regexGroups(pattern: untilPattern, in: folded) {
            let end = resolveClockMinutes(
                hour: Int(groups[1]) ?? 0,
                minute: Int(groups[2]) ?? 0,
                meridiem: groups[3],
                isStart: false,
                windowKind: windowKind
            )
            let start = resolveClockMinutes(
                hour: Int(groups[4]) ?? 0,
                minute: Int(groups[5]) ?? 0,
                meridiem: groups[6],
                isStart: true,
                windowKind: windowKind
            )
            return TimeRangeParse(startMin: start, endMin: end, reversedOrder: true)
        }

        let rangePattern =
            #"\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\s*(?:to|-)\s*(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b"#
        if let groups = MeBotAdaptation.regexGroups(pattern: rangePattern, in: folded) {
            return parseForwardTimeRange(groups: groups, folded: folded, windowKind: windowKind)
        }

        if windowKind == .lunch,
            let groups = MeBotAdaptation.regexGroups(
                pattern: #"\baround\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b"#,
                in: folded
            )
        {
            let h = Int(groups[1]) ?? 12
            let m = Int(groups[2]) ?? 0
            let ap = groups[3]
            let start: Int
            if ap == "pm" && h < 12 {
                start = (h + 12) * 60 + m
            } else if ap == "am" && h == 12 {
                start = m
            } else if h >= 1 && h <= 6 {
                start = (h + 12) * 60 + m
            } else {
                start = h * 60 + m
            }
            return TimeRangeParse(startMin: start, endMin: (start + 60) % 1440)
        }
        return TimeRangeParse()
    }

    private static func parseForwardTimeRange(
        groups: [String],
        folded: String,
        windowKind: RoutineWindowKind?
    ) -> TimeRangeParse {
        let h1 = Int(groups[1]) ?? 0
        let m1 = Int(groups[2]) ?? 0
        let ap1 = groups[3]
        let h2 = Int(groups[4]) ?? 0
        let m2 = Int(groups[5]) ?? 0
        let ap2 = groups[6]
        let hasDaytimeAnchor =
            folded.contains("weekdays") || folded.contains("morning")
            || folded.contains("evening") || folded.contains("night")
        if ap1.isEmpty && ap2.isEmpty && (1...11).contains(h1) && (1...11).contains(h2)
            && h1 < h2 && windowKind == .focus && !hasDaytimeAnchor
        {
            let amOpt = String(format: "%02d:%02d-%02d:%02d", h1, m1, h2, m2)
            let pmOpt = String(format: "%02d:%02d-%02d:%02d", h1 + 12, m1, h2 + 12, m2)
            return TimeRangeParse(ambiguousOptions: [amOpt, pmOpt])
        }
        let start = resolveClockMinutes(
            hour: h1,
            minute: m1,
            meridiem: ap1,
            isStart: true,
            windowKind: windowKind
        )
        let end = resolveClockMinutes(
            hour: h2,
            minute: m2,
            meridiem: ap2,
            isStart: false,
            windowKind: windowKind
        )
        return TimeRangeParse(startMin: start, endMin: end)
    }

    private static func resolveClockMinutes(
        hour: Int,
        minute: Int,
        meridiem: String,
        isStart: Bool,
        windowKind: RoutineWindowKind?
    ) -> Int {
        let h = min(max(hour, 0), 23)
        let m = min(max(minute, 0), 59)
        if meridiem == "am" { return (h == 12 ? 0 : h) * 60 + m }
        if meridiem == "pm" { return (h < 12 ? h + 12 : h) * 60 + m }
        if h >= 13 || h == 0 { return h * 60 + m }
        if windowKind == .downtime {
            if isStart {
                let adj = h == 12 ? 0 : (h >= 7 ? h + 12 : h)
                return adj * 60 + m
            }
            return h * 60 + m
        }
        if !isStart && (1...6).contains(h) { return (h + 12) * 60 + m }
        return h * 60 + m
    }

    private static func extractDaysMask(_ tokens: [String]) -> Int? {
        if tokens.contains("weekdays") { return RoutineWindowSpec.weekdaysMask }
        if tokens.contains("weekends") { return RoutineWindowSpec.weekendsMask }
        let dayBits: [String: Int] = [
            "monday": 1, "mon": 1, "tuesday": 2, "tue": 2, "wednesday": 4, "wed": 4,
            "thursday": 8, "thu": 8, "friday": 16, "fri": 16, "saturday": 32, "sat": 32,
            "sunday": 64, "sun": 64
        ]
        var mask = 0
        for tok in tokens {
            if let bit = dayBits[tok] { mask |= bit }
        }
        return mask != 0 ? mask : nil
    }

    private static func extractDurationMinutes(folded: String, tokens: [String]) -> Int? {
        let pattern = #"\b(\d{1,2})\s*(h|hr|hrs|hour|hours|m|min|mins|minute|minutes)\b"#
        if let groups = MeBotAdaptation.regexGroups(pattern: pattern, in: folded) {
            let amount = Int(groups[1]) ?? 0
            return groups[2].hasPrefix("h") ? amount * 60 : amount
        }
        if tokens.contains("tonight") { return 480 }
        if tokens.contains("forever") || tokens.contains("always") { return -1 }
        return nil
    }

    private static func resolveContact(
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> (String?, [String]) {
        for handle in utterance.handles {
            let clean = String(handle.dropFirst())
            if let exact = contacts.first(where: { MeBotNormalizer.foldText($0.handle) == clean }) {
                return (exact.id, [])
            }
        }
        for tok in utterance.rawTokens {
            if let aliasedId = entityAliases[tok], contacts.contains(where: { $0.id == aliasedId }) {
                return (aliasedId, [])
            }
        }
        let matches = contacts.filter { c in
            let full = MeBotNormalizer.foldText(c.displayName)
            let first = full.split(separator: " ").first.map(String.init) ?? ""
            let handle = MeBotNormalizer.foldText(c.handle)
            return utterance.foldedText.contains(full)
                || utterance.rawTokens.contains(first)
                || utterance.rawTokens.contains(handle)
        }
        if matches.count == 1 { return (matches[0].id, []) }
        if matches.count > 1 { return (nil, matches.map(\.id).sorted()) }
        return (nil, [])
    }

    private static func resolveBooleanToggle(intent: MeBotIntent, utterance: NormalizedUtterance) -> Bool? {
        let neg = utterance.negatedTokens
        switch intent {
        case .toggleRoutineSharing:
            return
                !(neg.contains("share") || neg.contains("sharing")
                || neg.contains("quiet") || neg.contains("timezone"))
        case .toggleMessagePreviews:
            return
                !(neg.contains("previews") || neg.contains("preview")
                || utterance.canonicalTokens.contains("off"))
        case .muteContact:
            return !neg.contains("mute")
        default:
            return nil
        }
    }

    private static func extractCommandChecklistItems(_ rawText: String) -> [String] {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        let body: String
        if let colonRange = trimmed.range(of: ":") {
            let prefixLen = trimmed.distance(from: trimmed.startIndex, to: colonRange.lowerBound)
            let commaDist =
                trimmed.range(of: ",").map {
                    trimmed.distance(from: trimmed.startIndex, to: $0.lowerBound)
                } ?? Int.max
            if prefixLen >= 1 && prefixLen <= 24 && prefixLen < commaDist {
                body = String(trimmed[colonRange.upperBound...])
                    .trimmingCharacters(in: .whitespacesAndNewlines)
            } else {
                body = stripChecklistKeywordPrefix(trimmed)
            }
        } else {
            body = stripChecklistKeywordPrefix(trimmed)
        }
        guard !body.isEmpty else { return [] }
        let bulletChars = CharacterSet(charactersIn: "-*• ")
        return splitByRegex(pattern: #",|\n|\band\b"#, in: body)
            .map { $0.trimmingCharacters(in: bulletChars) }
            .filter { !$0.isEmpty }
    }

    private static func stripChecklistKeywordPrefix(_ text: String) -> String {
        replaceRegex(
            pattern: #"^(?:make\s+)?(?:a\s+)?(?:checklist|todo)\s*:?\s*"#,
            in: text,
            with: ""
        ).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func extractReminderBody(_ rawText: String) -> String? {
        let pattern =
            #"^(?:please\s+)?(?:remind(?:\s+me)?|reminder|remidner)"#
            + #"(?:\s+(?:tomorrow|tmrw|tmr|tonight|friday))?(?:\s+to)?\s*:?\s*"#
        let cleaned = replaceRegex(
            pattern: pattern,
            in: rawText,
            with: ""
        ).trimmingCharacters(in: .whitespacesAndNewlines)
        return cleaned.isEmpty ? nil : cleaned
    }

    private static func extractLanguageLookupQuery(_ rawText: String) -> String? {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        let quotes = CharacterSet(charactersIn: "\"' ")
        if let hit = firstCapture(
            pattern: #"how\s+do\s+i\s+say\s+(.+?)(?:\s+in\s+[A-Za-z]+)?\??$"#,
            in: trimmed,
            caseInsensitive: true
        ) {
            return hit.trimmingCharacters(in: quotes)
        }
        if let hit = firstCapture(
            pattern: #"^(?:translate|grammar\s*:|meaning\s+of)\s+(.+)$"#,
            in: trimmed,
            caseInsensitive: true
        ) {
            return hit.trimmingCharacters(in: quotes)
        }
        return nil
    }

    private static func extractPaymentSlot(_ utterance: NormalizedUtterance) -> (String?, String?) {
        let rails: Set<String> = ["venmo", "cashapp", "paypal", "wise", "revolut"]
        guard let rail = utterance.canonicalTokens.first(where: { rails.contains($0) }) else {
            return (nil, nil)
        }
        return (rail, utterance.handles.first)
    }

    public static func extractResidualFeatures(_ u: NormalizedUtterance) -> [String] {
        var feats: [String] = []
        for tok in u.canonicalTokens {
            feats.append(u.negatedTokens.contains(tok) ? "NEG_\(tok)" : "TOK_\(tok)")
        }
        if u.canonicalTokens.count >= 2 {
            for idx in 0..<(u.canonicalTokens.count - 1) {
                feats.append("BI_\(u.canonicalTokens[idx])_\(u.canonicalTokens[idx + 1])")
            }
        }
        return feats
    }

    public static func baseGrammarAndLexicalScoreBp(
        intent: MeBotIntent,
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> Int {
        let rScore = scoreRoutineAndAlertIntentsBp(
            intent: intent,
            utterance: utterance,
            contacts: contacts,
            entityAliases: entityAliases
        )
        if rScore >= 0 { return rScore }
        let profScore = scoreProfileIntentsBp(intent: intent, utterance: utterance)
        if profScore >= 0 { return profScore }
        let pracScore = scorePracticeIntentsBp(intent: intent, utterance: utterance)
        if pracScore >= 0 { return pracScore }
        let taskScore = scoreTaskAndJournalIntentsBp(intent: intent, utterance: utterance)
        if taskScore >= 0 { return taskScore }
        return scoreSystemUtilityIntentsBp(intent: intent, utterance: utterance)
    }

    private static func scoreRoutineAndAlertIntentsBp(
        intent: MeBotIntent,
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> Int {
        let toks = utterance.canonicalTokens
        let neg = utterance.negatedTokens
        if intent == .setRoutineWindow {
            let wk = detectWindowKind(toks) ?? .downtime
            let tr = extractTimeRange(folded: utterance.foldedText, windowKind: wk)
            let hasTime = tr.startMin != nil || !tr.ambiguousOptions.isEmpty
            return scoreRoutineWindow(toks: toks, neg: neg, hasTime: hasTime)
        }
        if intent == .pauseRoutine { return scorePauseRoutine(toks: toks, neg: neg) }
        if intent == .setContactEtiquette {
            return scoreContactEtiquette(
                toks: toks,
                utterance: utterance,
                contacts: contacts,
                entityAliases: entityAliases
            )
        }
        if intent == .toggleRoutineSharing { return scoreRoutineSharing(toks: toks) }
        if intent == .manageCustomSound { return scoreCustomSound(toks: toks, neg: neg) }
        if intent == .muteContact {
            return scoreMuteContact(
                toks: toks,
                neg: neg,
                utterance: utterance,
                contacts: contacts,
                entityAliases: entityAliases
            )
        }
        if intent == .toggleMessagePreviews {
            let keys: Set<String> = ["previews", "preview"]
            return toks.contains(where: { keys.contains($0) }) ? 8_800 : 0
        }
        return -1
    }

    private static func scoreProfileIntentsBp(intent: MeBotIntent, utterance: NormalizedUtterance) -> Int {
        let toks = utterance.canonicalTokens
        let f = utterance.foldedText
        if intent == .showProfileCard {
            let phrases = ["my card", "what i share", "privacy mirror"]
            return (toks.contains("profile") || phrases.contains(where: { f.contains($0) })) ? 9_000 : 0
        }
        if intent == .shareInviteLink {
            return (toks.contains("invite") || f.contains("my qr")) ? 8_900 : 0
        }
        if intent == .switchPracticeLanguage {
            let verbs: Set<String> = ["switch", "change", "practice"]
            return (toks.contains("language") && toks.contains(where: { verbs.contains($0) })) ? 9_100 : 0
        }
        if intent == .managePaymentHandle {
            let rails: Set<String> = ["venmo", "cashapp", "paypal", "wise", "revolut"]
            return toks.contains(where: { rails.contains($0) }) ? 8_800 : 0
        }
        return -1
    }

    private static func scorePracticeIntentsBp(intent: MeBotIntent, utterance: NormalizedUtterance) -> Int {
        let toks = utterance.canonicalTokens
        let f = utterance.foldedText
        if intent == .practiceSandbox {
            let verbs: Set<String> = ["practice", "try", "sandbox"]
            let targets: Set<String> = ["gestures", "shallow", "deep", "sandbox", "ocr"]
            let hit =
                toks.contains(where: { verbs.contains($0) })
                && toks.contains(where: { targets.contains($0) })
            return hit ? 9_000 : 0
        }
        if intent == .languageLookup {
            let prefixes = ["how do i say ", "translate ", "grammar:"]
            let hit =
                prefixes.contains(where: { f.hasPrefix($0) })
                || (toks.contains("grammar") && toks.contains("meaning"))
            return hit ? 9_200 : 0
        }
        return -1
    }

    private static func scoreTaskAndJournalIntentsBp(
        intent: MeBotIntent,
        utterance: NormalizedUtterance
    ) -> Int {
        let toks = utterance.canonicalTokens
        let f = utterance.foldedText
        if intent == .createChecklist {
            let leadHit =
                toks.first == "checklist"
                || Array(toks.prefix(2)) == ["make", "checklist"]
                || f.hasPrefix("todo:")
            return leadHit ? 9_200 : 0
        }
        if intent == .setReminder {
            return (toks.contains("remind") || toks.contains("reminder")) ? 9_000 : 0
        }
        if intent == .filterJournal {
            let leads: Set<String> = ["show", "find", "my"]
            let facets: Set<String> = ["voice", "checklists", "saved"]
            let hasFacet = !utterance.hashtags.isEmpty || toks.contains(where: { facets.contains($0) })
            return (toks.contains(where: { leads.contains($0) }) && hasFacet) ? 8_700 : 0
        }
        return -1
    }

    private static func scoreSystemUtilityIntentsBp(
        intent: MeBotIntent,
        utterance: NormalizedUtterance
    ) -> Int {
        let toks = Set(utterance.canonicalTokens)
        let f = utterance.foldedText
        if intent == .inspectLearnedMemory {
            let hit =
                toks.contains("taught")
                || toks.isSuperset(of: ["my", "shortcuts"])
                || toks.isSuperset(of: ["forget", "alias"])
            return hit ? 9_100 : 0
        }
        if intent == .exportBackup {
            return (toks.contains("backup") || f.contains("vipihistory")) ? 8_900 : 0
        }
        if intent == .helpOverview {
            let exact: Set<String> = ["?", "help"]
            return (exact.contains(f) || f.contains("what can you do")) ? 9_400 : 0
        }
        if intent == .openDeleteAccountSheet {
            let hit =
                toks.isSuperset(of: ["delete", "my", "account"])
                && utterance.canonicalTokens.count <= 5
            return hit ? 9_500 : 0
        }
        if intent == .undoLast { return f == "undo" ? 10_000 : 0 }
        return 0
    }

    private static func scoreRoutineWindow(toks: [String], neg: Set<String>, hasTime: Bool) -> Int {
        let negBlock: Set<String> = ["quiet", "downtime", "routine"]
        if !neg.isDisjoint(with: negBlock) { return 1_200 }
        let kws: Set<String> = ["downtime", "sleep", "bed", "bedtime", "quiet", "focus", "lunch"]
        let hasKw = toks.contains { kws.contains($0) }
        if hasKw && hasTime { return 9_300 }
        if hasKw && (toks.contains("hours") || toks.contains("set")) { return 7_200 }
        let wakeSet: Set<String> = ["wake", "buzz"]
        let nightSet: Set<String> = ["asleep", "before", "night"]
        if toks.contains(where: { wakeSet.contains($0) })
            && toks.contains(where: { nightSet.contains($0) })
        {
            return 8_400
        }
        return (hasKw && toks.count <= 2) ? 6_000 : 0
    }

    private static func scorePauseRoutine(toks: [String], neg: Set<String>) -> Int {
        let targets: Set<String> = ["routine", "quiet", "downtime"]
        if toks.contains("pause") && toks.contains(where: { targets.contains($0) }) { return 9_200 }
        if (neg.contains("quiet") || neg.contains("downtime")) && toks.contains("tonight") {
            return 8_900
        }
        return (toks.contains("pause") && toks.contains("tonight")) ? 8_600 : 0
    }

    private static func hasKnownContactCue(
        _ u: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> Bool {
        if !u.handles.isEmpty { return true }
        if u.rawTokens.contains(where: { entityAliases[$0] != nil }) { return true }
        return contacts.contains { contact in
            let first =
                MeBotNormalizer.foldText(contact.displayName)
                .split(separator: " ").first.map(String.init) ?? ""
            return u.rawTokens.contains(first)
        }
    }

    private static func scoreContactEtiquette(
        toks: [String],
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> Int {
        guard hasKnownContactCue(utterance, contacts: contacts, entityAliases: entityAliases) else {
            return 0
        }
        let allowSet: Set<String> = ["allow", "vip"]
        let quietSet: Set<String> = ["downtime", "quiet"]
        if toks.contains(where: { allowSet.contains($0) })
            && toks.contains(where: { quietSet.contains($0) })
        {
            return 9_100
        }
        if toks.contains("always") && toks.contains("quiet") { return 8_800 }
        return (toks.contains("quiet") && toks.count <= 3) ? 6_300 : 0
    }

    private static func scoreRoutineSharing(toks: [String]) -> Int {
        let verbs: Set<String> = ["share", "sharing"]
        let targets: Set<String> = ["quiet", "hours", "routine", "timezone"]
        let hit =
            toks.contains(where: { verbs.contains($0) })
            && toks.contains(where: { targets.contains($0) })
        return hit ? 9_000 : 0
    }

    private static func scoreCustomSound(toks: [String], neg: Set<String>) -> Int {
        if neg.contains("sound") || toks.contains("off") { return 2_600 }
        let nouns: Set<String> = ["sound", "chime"]
        let actions: Set<String> = ["record", "play", "change", "my", "custom", "presets"]
        if toks.contains(where: { nouns.contains($0) })
            && toks.contains(where: { actions.contains($0) })
        {
            return 9_000
        }
        return (toks == ["sound"] || toks == ["chime"]) ? 6_400 : 0
    }

    private static func scoreMuteContact(
        toks: [String],
        neg: Set<String>,
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> Int {
        let hasContact = hasKnownContactCue(utterance, contacts: contacts, entityAliases: entityAliases)
        if (toks.contains("mute") || toks.contains("unmute")) && hasContact { return 9_200 }
        if neg.contains("sound") && toks.count <= 3 { return 6_500 }
        if toks.contains("quiet") && hasContact && toks.count <= 3 { return 6_200 }
        return toks == ["sound"] ? 5_900 : 0
    }

    private static func firstCapture(
        pattern: String,
        in text: String,
        caseInsensitive: Bool
    ) -> String? {
        guard
            let groups = MeBotAdaptation.regexGroups(
                pattern: pattern,
                in: text,
                caseInsensitive: caseInsensitive
            ), groups.count > 1
        else {
            return nil
        }
        return groups[1]
    }

    private static func replaceRegex(pattern: String, in text: String, with template: String) -> String {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else {
            return text
        }
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        return regex.stringByReplacingMatches(in: text, range: nsRange, withTemplate: template)
    }

    private static func splitByRegex(pattern: String, in text: String) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else {
            return [text]
        }
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        let sep = "\u{001F}"
        let replaced = regex.stringByReplacingMatches(in: text, range: nsRange, withTemplate: sep)
        return replaced.components(separatedBy: sep)
    }
}
