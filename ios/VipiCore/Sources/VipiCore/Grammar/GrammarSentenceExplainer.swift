import Foundation

/// Natural-language grammar explanation synthesized offline from a parsed `UniversalMessage`.
public struct GrammarSentenceExplanation: Equatable, Sendable {
    public let summary: String
    public let paragraph: String

    public init(summary: String, paragraph: String) {
        self.summary = summary
        self.paragraph = paragraph
    }
}

/// Pure offline sentence- and paragraph-level grammar tutor backed by `UniversalMessage` signals.
/// Produces cohesive prose about constructions, word order, mood, tense, agreement, register,
/// and particles rather than reciting part-of-speech tag lists.
public enum GrammarSentenceExplainer {
    private struct Insight {
        let priority: Int
        let topic: String
        let summary: String
        let paragraph: String
    }

    private struct NormalizedFeatures {
        let raw: [String: String]

        init(_ source: [String: String]) {
            var map: [String: String] = [:]
            for (k, v) in source {
                let key = k.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                let val = v.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                if !key.isEmpty && !val.isEmpty { map[key] = val }
            }
            raw = map
        }

        var mood: String { raw["mood"] ?? "" }
        var tense: String { raw["tense"] ?? "" }
        var person: String { raw["person"] ?? raw["per"] ?? "" }
        var number: String { normalizeNumber(raw["number"] ?? raw["num"] ?? "") }
        var gender: String { normalizeGender(raw["gender"] ?? raw["gen"] ?? "") }
        var caseVal: String { raw["case"] ?? "" }
        var polarity: String { raw["polarity"] ?? "" }
        var polite: String { raw["polite"] ?? "" }
        var voice: String { raw["voice"] ?? "" }

        var isSubjunctive: Bool { mood == "sub" || mood == "subj" || mood == "sbjv" || mood == "subjunctive" }
        var isConditional: Bool { mood == "cnd" || mood == "cond" || mood == "conditional" }
        var isImperative: Bool { mood == "imp" || mood == "imperative" }
        var isNegative: Bool { polarity == "neg" || raw["neg"] == "yes" || raw["neg"] == "true" }
        var isPolite: Bool { polite == "form" || polite == "polite" || polite == "hon" }
        var isPassive: Bool { voice == "pass" || voice == "passive" }
        var isPresent: Bool { tense == "pres" || tense == "prs" || tense == "present" }
        var isFuture: Bool { tense == "fut" || tense == "future" }
        var isImperfect: Bool { tense == "imp" || tense == "impf" || tense == "ipfv" || tense == "imperfect" }
        var isPreteriteOrPast: Bool {
            tense == "past" || tense == "pst" || tense == "pret" || tense == "pfv" || tense == "preterite"
        }

        private func normalizeGender(_ value: String) -> String {
            switch value {
            case "f", "fem", "feminine": "feminine"
            case "m", "masc", "masculine": "masculine"
            case "n", "neut", "neuter": "neuter"
            default: ""
            }
        }

        private func normalizeNumber(_ value: String) -> String {
            switch value {
            case "sg", "sing", "singular": "singular"
            case "pl", "plur", "plural": "plural"
            case "du", "dual": "dual"
            default: ""
            }
        }
    }

    private struct WordToken {
        let tokenIndex: Int
        let raw: String
        let lower: String
        let lemma: String
        let pos: String
        let subpos: String
        let gloss: String
        let registerTag: String
        let features: NormalizedFeatures
        let conceptIds: [String]
    }

    private static let conceptMarkupRegex = try! NSRegularExpression(
        pattern: #"\[\[[a-z0-9_]+:[a-z0-9_:.\-]+\|([^\]]+)\]\]"#,
        options: [.caseInsensitive]
    )
    private static let romanceLangs: Set<String> = ["es", "fr", "pt", "it", "ca", "ro", "gl"]
    private static let objectCliticsByLang: [String: Set<String>] = [
        "es": ["me", "te", "se", "le", "lo", "la", "nos", "os", "les", "los", "las"],
        "fr": ["me", "m'", "m’", "te", "t'", "t’", "se", "s'", "s’", "le", "la", "l'", "l’", "les", "lui", "leur"],
        "pt": ["me", "te", "se", "lhe", "lhes", "nos", "vos", "o", "a", "os", "as"],
        "it": ["mi", "ti", "si", "ci", "vi", "gli", "le", "lo", "la", "li", "ne"],
        "ca": ["em", "et", "es", "ens", "us", "el", "la", "els", "les", "li", "hi"],
        "ro": ["mă", "te", "se", "ne", "vă", "îl", "o", "îi", "le"],
        "gl": ["me", "te", "che", "se", "nos", "vos", "lle", "lles", "o", "a", "os", "as"]
    ]
    private static let futureSubjTriggers: Set<String> = [
        "cuando", "quand", "quando", "mientras", "en cuanto", "tan pronto", "antes", "hasta"
    ]
    private static let spanishIrregularPresentSubj: Set<String> = [
        "vaya", "vayas", "vayamos", "vayan", "sea", "seas", "seamos", "sean",
        "esté", "estés", "estemos", "estén", "dé", "des", "demos", "den",
        "sepa", "sepas", "sepamos", "sepan", "haya", "hayas", "hayamos", "hayan",
        "tenga", "tengas", "tengamos", "tengan", "venga", "vengas", "vengamos", "vengan",
        "salga", "salgas", "salgamos", "salgan", "haga", "hagas", "hagamos", "hagan",
        "diga", "digas", "digamos", "digan", "pueda", "puedas", "podamos", "puedan",
        "ponga", "pongas", "pongamos", "pongan", "traiga", "traigas", "traigamos", "traigan",
        "oiga", "oigas", "oigamos", "oigan", "caiga", "caigas", "caigamos", "caigan",
        "valga", "valgas", "valgamos", "valgan", "llegue", "llegues", "lleguemos", "lleguen",
        "busque", "busques", "busquemos", "busquen", "empiece", "empieces", "empecemos", "empiecen",
        "pague", "pagues", "paguemos", "paguen", "toque", "toques", "toquemos", "toquen",
        "siga", "sigas", "sigamos", "sigan", "duerma", "duermas", "durmamos", "duerman",
        "pida", "pidas", "pidamos", "pidan", "sienta", "sientas", "sintamos", "sientan",
        "vuelva", "vuelvas", "volvamos", "vuelvan", "conozca", "conozcas", "conozcamos", "conozcan"
    ]
    private static let jaKoParticleRoles: [String: String] = [
        "に": "the destination, time, or target",
        "は": "the topic of the sentence",
        "が": "the grammatical subject",
        "を": "the direct object",
        "で": "the location of action or means",
        "へ": "the direction of movement",
        "から": "the starting point or reason",
        "まで": "the endpoint or limit",
        "の": "possession or a link between nouns",
        "と": "accompaniment or quotation",
        "은": "the topic of the sentence",
        "는": "the topic of the sentence",
        "이": "the grammatical subject",
        "가": "the grammatical subject",
        "을": "the direct object",
        "를": "the direct object",
        "에": "the destination or time",
        "에서": "the location of action or starting point",
        "로": "the direction or means",
        "으로": "the direction or means"
    ]

    public static func explain(
        _ message: UniversalMessage,
        concepts: [String: ConceptNode] = [:]
    ) -> GrammarSentenceExplanation {
        let lang = GrammarLanguage.resolve(message.lang)?.rawValue ?? message.lang.lowercased()
        let words = extractWords(from: message)
        guard !words.isEmpty else {
            let trimmed = message.input.trimmingCharacters(in: .whitespacesAndNewlines)
            let fallback =
                trimmed.isEmpty
                ? "Add a short phrase to explore how its words fit together."
                : "“\(trimmed)” is a short standalone expression with no extra clause markers."
            return GrammarSentenceExplanation(summary: fallback, paragraph: fallback)
        }

        var insights: [Insight] = []
        insights.append(contentsOf: collectConstructAndPhraseInsights(message, words: words, lang: lang))
        if let clitic = detectPreverbalClitic(words: words, lang: lang) {
            insights.append(clitic)
        } else if let imminent = detectSpanishYaPresent(words: words, lang: lang) {
            insights.append(imminent)
        }
        if let verbMood = detectSubordinateOrMood(words: words, lang: lang) {
            insights.append(verbMood)
        }
        if let register = detectRegisterAndPoliteness(message, words: words) {
            insights.append(register)
        }
        if let particle = detectParticle(words: words, lang: lang) {
            insights.append(particle)
        }
        if let agreement = detectPrepArticleOrAgreement(words: words, lang: lang) {
            insights.append(agreement)
        }
        if let negation = detectNegation(words: words, lang: lang) {
            insights.append(negation)
        }
        if let punctuation = detectQuestionOrExclamation(message, lang: lang) {
            insights.append(punctuation)
        }
        if let concept = detectConceptFallback(words: words, concepts: concepts, existingCount: insights.count) {
            insights.append(concept)
        }
        if let enclosed = detectFrenchEnclosedVerbDetail(words: words, lang: lang, existing: insights) {
            insights.append(enclosed)
        }
        if insights.isEmpty || insights.allSatisfy({ $0.topic == "punctuation" }) {
            insights.append(buildFallbackInsight(input: message.input, words: words))
        }

        let deduped = deduplicate(insights)
        let summaryParts = Array(deduped.prefix(2)).map { ensureSentence($0.summary) }
        var paragraphParts = Array(deduped.prefix(4)).map { ensureSentence($0.paragraph) }
        if paragraphParts.count == 1,
            let detail = buildSecondSentenceDetail(words: words, primaryTopic: deduped[0].topic)
        {
            paragraphParts.append(ensureSentence(detail))
        }
        return GrammarSentenceExplanation(
            summary: summaryParts.joined(separator: " "),
            paragraph: paragraphParts.joined(separator: " ")
        )
    }

    // MARK: - Token Extraction

    private static func extractWords(from message: UniversalMessage) -> [WordToken] {
        message.tokens.enumerated().compactMap { idx, token in
            guard token.kind == "word" else { return nil }
            let raw = token.raw.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !raw.isEmpty else { return nil }
            let entry = token.primary
            return WordToken(
                tokenIndex: idx,
                raw: raw,
                lower: raw.lowercased(),
                lemma: (entry?.lemma ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                pos: (entry?.pos ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                subpos: (entry?.subpos ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                gloss: cleanGloss(entry?.shortGloss ?? ""),
                registerTag: (entry?.registerTag ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                features: NormalizedFeatures(entry?.features ?? [:]),
                conceptIds: entry?.conceptIds ?? []
            )
        }
    }

    // MARK: - Signal Detectors

    private static func collectConstructAndPhraseInsights(
        _ message: UniversalMessage,
        words: [WordToken],
        lang: String
    ) -> [Insight] {
        var out: [Insight] = []
        for construction in message.constructions {
            let text = sanitizeProse(construction.explanation)
            guard !text.isEmpty else { continue }
            let topic = inferTopic(from: "\(construction.type) \(text)")
            out.append(Insight(priority: 95, topic: topic, summary: text, paragraph: text))
        }
        for phrase in message.phrases {
            let text = sanitizeProse(phrase.explanation)
            guard !text.isEmpty else { continue }
            let topic = inferTopic(from: "\(phrase.phraseId) \(phrase.displayForm) \(text)")
            let priority = topic == "negation" ? 96 : 90
            out.append(Insight(priority: priority, topic: topic, summary: text, paragraph: text))
        }
        if lang == "fr", out.contains(where: { $0.topic == "negation" }) {
            let hasNe = words.contains { $0.lower == "ne" || $0.lower == "n'" || $0.lower == "n’" }
            let hasPas = words.contains { $0.lower == "pas" }
            if hasNe && hasPas {
                return out
            }
        }
        return out
    }

    private static func detectPreverbalClitic(words: [WordToken], lang: String) -> Insight? {
        guard words.count >= 2 else { return nil }
        for idx in 0..<(words.count - 1) {
            let pron = words[idx]
            let verb = words[idx + 1]
            let isVerb = verb.pos == "verb" || verb.pos == "aux"
            guard isVerb else { continue }
            let isKnownClitic = objectCliticsByLang[lang]?.contains(pron.lower) ?? false
            let hasObjectCase = pron.features.caseVal == "acc" || pron.features.caseVal == "dat"
            let looksPronoun = pron.pos == "pron" || pron.subpos.contains("clitic")
            guard looksPronoun && (isKnownClitic || hasObjectCase) else { continue }
            guard pron.lower != "se" || !verb.lower.hasPrefix("es") else { continue }

            let span = "\(pron.raw) \(verb.raw)"
            let hasYaBefore = lang == "es" && idx > 0 && words[idx - 1].lower == "ya"
            let verbIsPresent = verb.features.isPresent || (hasYaBefore && verb.features.tense.isEmpty)
            let langLabel = langName(lang)
            if hasYaBefore && verbIsPresent {
                let summary =
                    "\(langLabel) places the object pronoun before the verb in “\(span)”, "
                    + "pairing “ya” with the present tense for something about to happen."
                let paragraph =
                    "\(langLabel) pairs “\(words[idx - 1].lower)” with the present tense and places the object pronoun "
                    + "“\(pron.raw)” directly before the conjugated verb in “\(span)” "
                    + "(instead of after it as in English) to signal an action about to happen."
                return Insight(priority: 92, topic: "clitic", summary: summary, paragraph: paragraph)
            }
            let summary = "\(langLabel) puts the object pronoun before the verb in “\(span)”."
            let paragraph =
                "\(langLabel) places the object pronoun “\(pron.raw)” directly before the conjugated verb "
                + "in “\(span)”, rather than after it as in English."
            return Insight(priority: 88, topic: "clitic", summary: summary, paragraph: paragraph)
        }
        return nil
    }

    private static func detectSpanishYaPresent(words: [WordToken], lang: String) -> Insight? {
        guard lang == "es", words.count >= 2 else { return nil }
        for idx in 0..<(words.count - 1) where words[idx].lower == "ya" {
            let next = words[idx + 1]
            guard next.pos == "verb", next.features.isPresent else { continue }
            let span = "\(words[idx].raw) \(next.raw)"
            let summary = "“\(span)” uses the present tense with “ya” for an action about to happen."
            let paragraph =
                "Spanish uses “ya” with the present tense in “\(span)” to express an immediate, "
                + "about-to-happen action where English typically uses “I’ll” or “I’m about to”."
            return Insight(priority: 76, topic: "imminent", summary: summary, paragraph: paragraph)
        }
        return nil
    }

    private static func detectSubordinateOrMood(words: [WordToken], lang: String) -> Insight? {
        if let sub = detectSubjunctiveClause(words: words, lang: lang) {
            return sub
        }
        if let cond = words.first(where: { $0.pos == "verb" && $0.features.isConditional }) {
            let glossNote = cond.gloss.isEmpty ? "" : " (“\(cond.gloss)”)"
            let summary =
                lang == "ja"
                ? "“\(cond.raw)” expresses a conditional “when/if” clause."
                : "“\(cond.raw)” uses the conditional mood for a hypothetical or polite action."
            let lemmaNote =
                !cond.lemma.isEmpty && cond.lemma.caseInsensitiveCompare(cond.raw) != .orderedSame
                ? " (from “\(cond.lemma)”)"
                : ""
            let paragraph =
                lang == "ja"
                ? "“\(cond.raw)”\(lemmaNote) sets up a conditional clause\(glossNote) before the main action."
                : "The verb “\(cond.raw)”\(lemmaNote) uses the conditional mood\(glossNote) to soften "
                    + "the statement or describe what would happen."
            return Insight(priority: 82, topic: "mood", summary: summary, paragraph: paragraph)
        }
        if let imp = words.first(where: { $0.pos == "verb" && $0.features.isImperative }) {
            let text = "“\(imp.raw)” is in the imperative mood, giving a direct request or command."
            return Insight(priority: 78, topic: "mood", summary: text, paragraph: text)
        }
        if let pass = words.first(where: { $0.pos == "verb" && $0.features.isPassive }) {
            let text = "“\(pass.raw)” uses the passive voice, focusing on the receiver of the action."
            return Insight(priority: 75, topic: "voice", summary: text, paragraph: text)
        }
        return detectNotableTense(words: words)
    }

    private static func detectSubjunctiveClause(words: [WordToken], lang: String) -> Insight? {
        for idx in words.indices {
            let trigger = words[idx]
            guard futureSubjTriggers.contains(trigger.lower) else { continue }
            let upper = min(words.count, idx + 5)
            for vIdx in (idx + 1)..<upper {
                let verb = words[vIdx]
                let taggedSubj = verb.features.isSubjunctive
                let inferredEsSubj =
                    lang == "es" && trigger.lower == "cuando" && isLikelySpanishPresentSubjunctive(verb)
                guard taggedSubj || inferredEsSubj else { continue }
                let span = "\(trigger.raw) \(verb.raw)"
                let lemmaNote =
                    !verb.lemma.isEmpty && verb.lemma.caseInsensitiveCompare(verb.raw) != .orderedSame
                    ? " (from “\(verb.lemma)”)"
                    : ""
                if trigger.lower == "cuando" || trigger.lower == "quand" || trigger.lower == "quando" {
                    let summary = "The clause “\(span)” shifts to the present subjunctive for a future event."
                    let paragraph =
                        "After “\(trigger.raw)”, the verb shifts into the present subjunctive in "
                        + "“\(span)”\(lemmaNote) because the future event hasn’t happened yet."
                    return Insight(priority: 91, topic: "subjunctive", summary: summary, paragraph: paragraph)
                }
                let summary = "“\(span)” uses the subjunctive mood."
                let paragraph =
                    "The clause “\(span)”\(lemmaNote) triggers the subjunctive mood to express uncertainty, "
                    + "timing, or something not yet realized."
                return Insight(priority: 89, topic: "subjunctive", summary: summary, paragraph: paragraph)
            }
        }
        if let verb = words.first(where: { $0.features.isSubjunctive }) {
            let lemmaNote =
                !verb.lemma.isEmpty && verb.lemma.caseInsensitiveCompare(verb.raw) != .orderedSame
                ? " (from “\(verb.lemma)”)"
                : ""
            let summary = "“\(verb.raw)” uses the subjunctive mood."
            let paragraph =
                "The verb “\(verb.raw)”\(lemmaNote) is in the subjunctive mood, signaling nuance, "
                + "wish, or an event not yet completed."
            return Insight(priority: 84, topic: "subjunctive", summary: summary, paragraph: paragraph)
        }
        return nil
    }

    private static func isLikelySpanishPresentSubjunctive(_ verb: WordToken) -> Bool {
        if verb.features.isSubjunctive { return true }
        if !verb.features.mood.isEmpty && verb.features.mood != "sub" && verb.features.mood != "subj" {
            return false
        }
        guard
            verb.pos == "verb" || verb.lemma.hasSuffix("ar") || verb.lemma.hasSuffix("er")
                || verb.lemma.hasSuffix("ir")
        else { return false }
        let surface = verb.lower
        if spanishIrregularPresentSubj.contains(surface) { return true }
        let lemma = verb.lemma.lowercased()
        guard !lemma.isEmpty, lemma != surface else { return false }
        if lemma.hasSuffix("ar") {
            return ["e", "es", "emos", "en"].contains { surface.hasSuffix($0) }
                && !surface.hasSuffix("é")
        }
        if lemma.hasSuffix("er") || lemma.hasSuffix("ir") {
            return ["a", "as", "amos", "an"].contains { surface.hasSuffix($0) }
                && !surface.hasSuffix("ía")
        }
        return false
    }

    private static func detectNotableTense(words: [WordToken]) -> Insight? {
        if let verb = words.first(where: { $0.pos == "verb" && $0.features.isFuture }) {
            let text = "“\(verb.raw)” is conjugated in the future tense."
            return Insight(priority: 52, topic: "tense", summary: text, paragraph: text)
        }
        if let verb = words.first(where: { $0.pos == "verb" && $0.features.isImperfect }) {
            let text = "“\(verb.raw)” uses the imperfect past for an ongoing or habitual action."
            return Insight(priority: 54, topic: "tense", summary: text, paragraph: text)
        }
        if let verb = words.first(where: { $0.pos == "verb" && $0.features.isPreteriteOrPast }) {
            let text = "“\(verb.raw)” uses the past tense for a completed action."
            return Insight(priority: 50, topic: "tense", summary: text, paragraph: text)
        }
        return nil
    }

    private static func detectRegisterAndPoliteness(
        _ message: UniversalMessage,
        words: [WordToken]
    ) -> Insight? {
        let status = message.registerStatus.lowercased()
        let politeWord = words.first {
            $0.features.isPolite || $0.registerTag.contains("polite") || $0.registerTag.contains("formal")
        }
        let isPoliteStatus =
            status.contains("polite") || status.contains("formal")
            || status.contains("honorific") || status.contains("keigo")
        if isPoliteStatus || politeWord != nil {
            if let word = politeWord {
                let glossNote = word.gloss.isEmpty ? "" : " (“\(word.gloss)”)"
                let summary = "This message uses a polite register, marked by “\(word.raw)”."
                let paragraph =
                    "The message uses a polite register, anchored by the polite form “\(word.raw)”\(glossNote)."
                return Insight(priority: 90, topic: "register", summary: summary, paragraph: paragraph)
            }
            let text = "This message uses a polite, respectful register."
            return Insight(priority: 86, topic: "register", summary: text, paragraph: text)
        }
        if let flag = message.registerFlags.first {
            let summary = "“\(flag.surface)” is informal/regional here (standard: “\(flag.stdEquiv)”)."
            let paragraph =
                flag.note.isEmpty
                ? "“\(flag.surface)” reflects a casual or \(flag.variety) form; "
                    + "the standard equivalent is “\(flag.stdEquiv)”."
                : "“\(flag.surface)” reflects a casual or \(flag.variety) form "
                    + "(standard: “\(flag.stdEquiv)”). \(sanitizeProse(flag.note))"
            return Insight(priority: 83, topic: "register", summary: summary, paragraph: paragraph)
        }
        return nil
    }

    private static func detectParticle(words: [WordToken], lang: String) -> Insight? {
        guard lang == "ja" || lang == "ko", words.count >= 2 else { return nil }
        for idx in 1..<words.count {
            let tok = words[idx]
            guard tok.pos == "part" || tok.pos == "particle", let role = jaKoParticleRoles[tok.raw] else {
                continue
            }
            let host = words[idx - 1].raw
            let summary = "The particle “\(tok.raw)” attaches to “\(host)” to mark \(role)."
            return Insight(priority: 80, topic: "particle", summary: summary, paragraph: summary)
        }
        return nil
    }

    private static func detectPrepArticleOrAgreement(words: [WordToken], lang: String) -> Insight? {
        if words.count >= 3 {
            for idx in 0..<(words.count - 2) {
                let prep = words[idx]
                let det = words[idx + 1]
                let noun = words[idx + 2]
                guard prep.pos == "prep" || prep.pos == "adp",
                    det.pos == "det" || det.pos == "art",
                    noun.pos == "noun" || noun.pos == "propn"
                else { continue }
                let span = "\(prep.raw) \(det.raw) \(noun.raw)"
                let lead = idx + 2 == words.count - 1 ? "At the end, " : "Here, "
                let agreement = describeAgreement(first: det, noun: noun)
                if !agreement.isEmpty {
                    let paragraph =
                        "\(lead)“\(span)” pairs the \(agreement) article “\(det.raw)” "
                        + "to agree with the noun “\(noun.raw)”."
                    let summary = "“\(span)” matches the \(agreement) article with “\(noun.raw)”."
                    return Insight(priority: 72, topic: "agreement", summary: summary, paragraph: paragraph)
                }
                let text = "“\(span)” links preposition “\(prep.raw)” with the noun phrase “\(det.raw) \(noun.raw)”."
                return Insight(priority: 62, topic: "agreement", summary: text, paragraph: text)
            }
        }
        if let contr = words.first(where: { $0.pos == "contraction" && $0.lemma.contains("+") }) {
            let text = "“\(contr.raw)” contracts “\(contr.lemma)” into a single word."
            return Insight(priority: 70, topic: "contraction", summary: text, paragraph: text)
        }
        guard words.count >= 2 else { return nil }
        for idx in 0..<(words.count - 1) {
            let first = words[idx]
            let noun = words[idx + 1]
            let isModifier = first.pos == "det" || first.pos == "adj" || first.pos == "art"
            guard isModifier, noun.pos == "noun" else { continue }
            let agreement = describeAgreement(first: first, noun: noun)
            guard !agreement.isEmpty else { continue }
            let span = "\(first.raw) \(noun.raw)"
            let lemmaNote =
                !first.lemma.isEmpty && first.lemma.caseInsensitiveCompare(first.raw) != .orderedSame
                ? " (from “\(first.lemma)”)"
                : ""
            let summary = "“\(span)” matches \(agreement) form across both words."
            let paragraph =
                "“\(span)” pairs the \(agreement) form “\(first.raw)”\(lemmaNote) "
                + "to agree with the \(agreement) noun “\(noun.raw)”."
            return Insight(priority: 68, topic: "agreement", summary: summary, paragraph: paragraph)
        }
        _ = lang
        return nil
    }

    private static func describeAgreement(first: WordToken, noun: WordToken) -> String {
        let gender =
            (!first.features.gender.isEmpty && first.features.gender == noun.features.gender)
            ? first.features.gender
            : (first.features.gender.isEmpty ? noun.features.gender : first.features.gender)
        let number =
            (!first.features.number.isEmpty && first.features.number == noun.features.number)
            ? first.features.number
            : (first.features.number.isEmpty ? noun.features.number : first.features.number)
        return [gender, number].filter { !$0.isEmpty }.joined(separator: " ")
    }

    private static func detectNegation(words: [WordToken], lang: String) -> Insight? {
        if lang == "fr",
            let neTok = words.first(where: { $0.lower == "ne" || $0.lower == "n'" || $0.lower == "n’" }),
            let second = words.first(where: { ["pas", "jamais", "plus", "rien"].contains($0.lower) })
        {
            let summary = "French frames negation around the verb with “\(neTok.raw) … \(second.raw)”."
            let paragraph =
                "French wraps the conjugated verb between “\(neTok.raw)” and “\(second.raw)” to form negation."
            return Insight(priority: 85, topic: "negation", summary: summary, paragraph: paragraph)
        }
        if let neg = words.first(where: { $0.features.isNegative }) {
            let text = "“\(neg.raw)” marks negation in this sentence."
            return Insight(priority: 74, topic: "negation", summary: text, paragraph: text)
        }
        return nil
    }

    private static func detectQuestionOrExclamation(_ message: UniversalMessage, lang: String) -> Insight? {
        let text = message.input.trimmingCharacters(in: .whitespacesAndNewlines)
        if lang == "es", text.contains("¡") {
            let prose = "The opening “¡” marks the entire phrase as an exclamation from the start."
            return Insight(priority: 40, topic: "punctuation", summary: prose, paragraph: prose)
        }
        if lang == "es", text.contains("¿") {
            let prose = "Spanish opens questions with “¿” so you recognize the question tone right away."
            return Insight(priority: 42, topic: "punctuation", summary: prose, paragraph: prose)
        }
        if text.hasSuffix("?") || text.hasSuffix("？") {
            let prose = "The closing question mark turns the statement into a direct question."
            return Insight(priority: 30, topic: "punctuation", summary: prose, paragraph: prose)
        }
        return nil
    }

    private static func detectConceptFallback(
        words: [WordToken],
        concepts: [String: ConceptNode],
        existingCount: Int
    ) -> Insight? {
        guard existingCount < 2, !concepts.isEmpty else { return nil }
        for word in words {
            for cid in word.conceptIds {
                guard let node = concepts[cid] else { continue }
                let def = sanitizeProse(node.plainDef)
                guard !def.isEmpty, def.count <= 160 else { continue }
                return Insight(priority: 35, topic: "concept:\(cid)", summary: def, paragraph: def)
            }
        }
        return nil
    }

    private static func detectFrenchEnclosedVerbDetail(
        words: [WordToken],
        lang: String,
        existing: [Insight]
    ) -> Insight? {
        guard lang == "fr", existing.contains(where: { $0.topic == "negation" }),
            let neIdx = words.firstIndex(where: { $0.lower == "ne" || $0.lower == "n'" || $0.lower == "n’" }),
            let pasIdx = words.firstIndex(where: { $0.lower == "pas" && $0.tokenIndex > words[neIdx].tokenIndex }),
            let verb = words[(neIdx + 1)..<pasIdx].first(where: { $0.pos == "verb" || $0.pos == "aux" })
        else { return nil }
        let tenseLabel = verb.features.isPresent ? "present-tense " : ""
        let lemmaNote =
            !verb.lemma.isEmpty && verb.lemma.caseInsensitiveCompare(verb.raw) != .orderedSame
            ? " (from “\(verb.lemma)”)"
            : ""
        let tail =
            pasIdx + 1 < words.count && words[pasIdx + 1].pos == "adv"
            ? ", followed by “\(words[pasIdx + 1].raw)”"
                + (words[pasIdx + 1].gloss.isEmpty ? "" : " (“\(words[pasIdx + 1].gloss)”)")
            : ""
        let detail =
            "Here, the \(tenseLabel)verb “\(verb.raw)”\(lemmaNote) sits inside that negative frame\(tail)."
        return Insight(priority: 65, topic: "verb_frame", summary: detail, paragraph: detail)
    }

    private static func buildFallbackInsight(input: String, words: [WordToken]) -> Insight {
        let cleaned = input.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "¡!¿?."))
        let phrase = cleaned.isEmpty ? words.map(\.raw).joined(separator: " ") : cleaned
        let glosses = words.map(\.gloss).filter { !$0.isEmpty }
        let summary: String
        let paragraph: String
        if words.count == 1, let firstGloss = glosses.first {
            summary = "“\(phrase)” is a standalone expression meaning “\(firstGloss)”."
            paragraph =
                "“\(phrase)” works on its own as a compact everyday expression meaning “\(firstGloss)”, "
                + "with no extra clause markers needed."
        } else if !glosses.isEmpty {
            let joinedGloss = glosses.prefix(3).joined(separator: " + ")
            summary = "“\(phrase)” is a compact everyday phrase (\(joinedGloss))."
            paragraph =
                "“\(phrase)” pairs \(words.count) words directly as a compact everyday phrase "
                + "(\(joinedGloss)), with no complex clause shifts."
        } else {
            summary = "“\(phrase)” is a concise everyday phrase."
            paragraph = "“\(phrase)” is a concise standalone phrase with straightforward word order."
        }
        return Insight(priority: 45, topic: "fallback", summary: summary, paragraph: paragraph)
    }

    private static func buildSecondSentenceDetail(words: [WordToken], primaryTopic: String) -> String? {
        if primaryTopic != "tense", let verb = words.first(where: { $0.pos == "verb" && $0.features.isPresent }) {
            let lemmaNote =
                !verb.lemma.isEmpty && verb.lemma.caseInsensitiveCompare(verb.raw) != .orderedSame
                ? " (from “\(verb.lemma)”)"
                : ""
            return "The main verb “\(verb.raw)”\(lemmaNote) is in the present tense."
        }
        return nil
    }

    // MARK: - Formatting & Hygiene

    private static func deduplicate(_ insights: [Insight]) -> [Insight] {
        var bestByTopic: [String: Insight] = [:]
        for insight in insights {
            if let existing = bestByTopic[insight.topic], existing.priority >= insight.priority {
                continue
            }
            bestByTopic[insight.topic] = insight
        }
        return bestByTopic.values.sorted {
            if $0.priority != $1.priority { return $0.priority > $1.priority }
            return $0.topic < $1.topic
        }
    }

    private static func inferTopic(from text: String) -> String {
        let lower = text.lowercased()
        if lower.contains("negat") || lower.contains("ne … pas") || lower.contains("ne...") {
            return "negation"
        }
        if lower.contains("subjunct") || lower.contains("sbjv") {
            return "subjunctive"
        }
        if lower.contains("clitic") {
            return "clitic"
        }
        return "expr:\(lower.prefix(24))"
    }

    private static func sanitizeProse(_ raw: String) -> String {
        let ns = raw as NSString
        let stripped = conceptMarkupRegex.stringByReplacingMatches(
            in: raw,
            range: NSRange(location: 0, length: ns.length),
            withTemplate: "$1"
        )
        return
            stripped
            .replacingOccurrences(of: "Part of speech:", with: "", options: .caseInsensitive)
            .replacingOccurrences(of: "POS:", with: "", options: .caseInsensitive)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func cleanGloss(_ gloss: String) -> String {
        gloss.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private static func ensureSentence(_ text: String) -> String {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        let last = trimmed.last
        if last == "." || last == "!" || last == "?" || last == "。" {
            return trimmed
        }
        return "\(trimmed)."
    }

    private static func langName(_ code: String) -> String {
        switch code {
        case "es": "Spanish"
        case "fr": "French"
        case "pt": "Portuguese"
        case "it": "Italian"
        case "ca": "Catalan"
        case "ro": "Romanian"
        case "gl": "Galician"
        case "ja": "Japanese"
        case "ko": "Korean"
        case "de": "German"
        default: "This language"
        }
    }
}
