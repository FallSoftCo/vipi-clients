package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

/**
 * Natural-language sentence/paragraph grammar explanation synthesized purely offline from a
 * [UniversalMessage] and optional concept-graph definitions.
 *
 * - [summary]: concise 1–2 sentence takeaway for `1×` in-bubble zoom.
 * - [paragraph]: calm, tutor-grade 2–4 sentence editorial paragraph for `2×` full-screen zoom.
 */
data class GrammarSentenceExplanation(
    val summary: String,
    val paragraph: String,
)

/**
 * Pure JVM cross-platform explainer turning analyzed tokens, morphological features, multi-word
 * phrases, constructions, and register markers into natural tutor-grade prose rather than raw POS
 * tag lists. Zero Android or third-party dependencies.
 */
object GrammarSentenceExplainer {
    private const val MAX_SUMMARY_CHARS = 190
    private const val MAX_PARAGRAPH_CHARS = 520

    private data class WordCtx(
        val tokenIndex: Int,
        val token: UniversalToken,
        val entry: UniversalEntry,
    )

    private data class Insight(
        val key: String,
        val summaryText: String,
        val paragraphText: String,
        val coveredIndices: Set<Int> = emptySet(),
    )

    private data class PrepArticleMatch(
        val phrase: String,
        val sentence: String,
        val coveredIndices: Set<Int>,
    )

    fun explain(
        message: UniversalMessage,
        concepts: Map<String, ConceptNode> = emptyMap(),
    ): GrammarSentenceExplanation {
        val lang = GrammarCatalog.canonicalGrammarLanguage(message.lang)
        val words =
            message.tokens.mapIndexedNotNull { idx, tok ->
                if (tok.kind == "word" && tok.primary != null) WordCtx(idx, tok, tok.primary)
                else null
            }
        if (words.isEmpty()) {
            val fallback = fallbackForEmpty(message.input)
            return GrammarSentenceExplanation(summary = fallback, paragraph = fallback)
        }

        val insights = mutableListOf<Insight>()
        val usedKeys = mutableSetOf<String>()
        val covered = mutableSetOf<Int>()

        fun addInsight(insight: Insight) {
            if (insight.key in usedKeys || insight.paragraphText.isBlank()) return
            usedKeys.add(insight.key)
            insights.add(insight)
            covered.addAll(insight.coveredIndices)
        }

        collectPolitenessInsights(lang, message, words).forEach(::addInsight)
        collectPhraseAndConstructionInsights(message).forEach(::addInsight)
        collectCliticVerbInsights(lang, words).forEach(::addInsight)
        collectSubjunctiveAndMoodInsights(lang, words, usedKeys).forEach(::addInsight)
        collectParticleInsights(lang, words).forEach(::addInsight)
        collectPrepArticleAndContractionInsights(lang, words).forEach(::addInsight)
        collectNegationAndQuestionInsights(lang, message, words, usedKeys).forEach(::addInsight)
        collectRegisterFlagInsights(message).forEach(::addInsight)

        if (insights.none { it.key != "question-mark" && it.key != "exclamation-mark" }) {
            collectAgreementFallback(lang, words)?.let { agreement ->
                if (agreement.key !in usedKeys) {
                    usedKeys.add(agreement.key)
                    insights.add(0, agreement)
                    covered.addAll(agreement.coveredIndices)
                }
            }
        }
        if (insights.size < 2 && concepts.isNotEmpty()) {
            collectConceptInsight(message, concepts)?.let(::addInsight)
        }
        if (insights.size == 1) {
            buildSupportingSentence(message, words, covered, usedKeys)?.let(::addInsight)
        }
        if (insights.isEmpty()) {
            buildPlainMeaningFallback(message, words).forEach(::addInsight)
        }

        val summary = composeSummary(insights)
        val paragraph = composeParagraph(insights, message, words)
        return GrammarSentenceExplanation(summary = summary, paragraph = paragraph)
    }

    private fun fallbackForEmpty(input: String): String {
        val clean = input.trim()
        return if (clean.isEmpty()) {
            "No words are available to explain in this message."
        } else {
            "“$clean” does not contain inflected words to break down."
        }
    }

    private fun collectPolitenessInsights(
        lang: String,
        message: UniversalMessage,
        words: List<WordCtx>,
    ): List<Insight> {
        val status = message.registerStatus.trim().lowercase(Locale.ROOT)
        val politeWord =
            words.lastOrNull { isPoliteFeature(it.entry) }
                ?: if (status in POLITE_STATUSES) {
                    words.lastOrNull { isVerb(it.entry) } ?: words.lastOrNull()
                } else null
        val isPolite = status in POLITE_STATUSES || politeWord != null
        if (!isPolite || politeWord == null) return emptyList()

        val gloss = cleanGloss(politeWord.entry)
        val glossClause = if (gloss.isNotEmpty()) " (“$gloss”)" else ""
        val langLabel = displayLangAdjective(lang)
        val cndWord = if (lang == "ja") words.firstOrNull { isConditional(it.entry) } else null
        val summary =
            if (cndWord != null) {
                "Polite $langLabel sentence: “${cndWord.token.raw}” sets the condition, and “${politeWord.token.raw}” closes politely."
            } else {
                "Polite $langLabel sentence ending with “${politeWord.token.raw}”$glossClause."
            }
        val paragraph =
            "The sentence uses polite speech, ending with “${politeWord.token.raw}”$glossClause."
        return listOf(
            Insight(
                key = "politeness",
                summaryText = summary,
                paragraphText = paragraph,
                coveredIndices = setOf(politeWord.tokenIndex),
            )
        )
    }

    private fun collectPhraseAndConstructionInsights(message: UniversalMessage): List<Insight> {
        val out = mutableListOf<Insight>()
        for (phrase in message.phrases.take(2)) {
            val expl = ensureSentence(phrase.explanation.trim())
            if (expl.isEmpty()) continue
            val lower = expl.lowercase(Locale.ROOT)
            val key =
                when {
                    "negat" in lower ||
                        "ne" in phrase.displayForm.lowercase(Locale.ROOT) &&
                            "pas" in phrase.displayForm.lowercase(Locale.ROOT) -> "negation"
                    "subjunct" in lower -> "subjunctive"
                    else -> "phrase:${phrase.phraseId.ifBlank { phrase.displayForm }}"
                }
            val shortSummary = shortenPhraseSummary(phrase.displayForm, phrase.meaning, expl)
            out.add(Insight(key = key, summaryText = shortSummary, paragraphText = expl))
        }
        for (con in message.constructions.take(2)) {
            val expl = ensureSentence(con.explanation.trim())
            if (expl.isEmpty()) continue
            val key =
                when {
                    con.type.contains("subj", ignoreCase = true) -> "subjunctive"
                    con.type.contains("neg", ignoreCase = true) -> "negation"
                    else -> "constr:${con.type}:${con.surface}"
                }
            val summary =
                if (con.surface.isNotBlank() && con.label.isNotBlank()) {
                    "“${con.surface}” illustrates ${con.label.lowercase(Locale.ROOT)}."
                } else {
                    expl
                }
            val covered = buildSet {
                if (con.startIdx >= 0) add(con.startIdx)
                if (con.endIdx >= 0) add(con.endIdx)
            }
            out.add(
                Insight(
                    key = key,
                    summaryText = summary,
                    paragraphText = expl,
                    coveredIndices = covered,
                )
            )
        }
        return out
    }

    private fun collectCliticVerbInsights(lang: String, words: List<WordCtx>): List<Insight> {
        if (lang !in ROMANCE_LANGS) return emptyList()
        val cliticSet = CLITICS_BY_LANG[lang].orEmpty()
        val subjectOnly = SUBJECT_ONLY_PRONOUNS[lang].orEmpty()
        val out = mutableListOf<Insight>()
        for (i in 0 until words.size - 1) {
            val curr = words[i]
            val next = words[i + 1]
            if (!isVerb(next.entry)) continue
            val currFold = foldLatin(curr.token.raw)
            val isElidedFrench =
                lang == "fr" &&
                    (currFold.startsWith("m'") ||
                        currFold.startsWith("t'") ||
                        currFold.startsWith("s'") ||
                        currFold.startsWith("l'"))
            val isCliticToken =
                currFold !in subjectOnly &&
                    ((isPronoun(curr.entry) && currFold in cliticSet) ||
                        (currFold in cliticSet && currFold !in AMBIGUOUS_ARTICLE_CLITICS) ||
                        isElidedFrench)
            if (!isCliticToken) continue

            val pair = "${curr.token.raw} ${next.token.raw}"
            val hasSpanishYa =
                lang == "es" &&
                    i > 0 &&
                    foldLatin(words[i - 1].token.raw) == "ya" &&
                    isPresentLikeSpanish(next.token.raw, next.entry)
            val langName = displayLangName(lang)
            val covered = buildSet {
                if (hasSpanishYa) add(words[i - 1].tokenIndex)
                add(curr.tokenIndex)
                add(next.tokenIndex)
            }
            val summary =
                if (hasSpanishYa) {
                    "In “$pair”, the object pronoun precedes the verb (with “ya” for an imminent action)"
                } else {
                    "In “$pair”, the object pronoun sits before the conjugated verb"
                }
            val paragraph =
                if (hasSpanishYa) {
                    "$langName places the object pronoun right before the conjugated verb in “$pair” rather than after it like English, and pairs “ya” with the present tense for an action about to happen."
                } else {
                    "$langName places the object pronoun right before the conjugated verb in “$pair” rather than after it as in English."
                }
            out.add(
                Insight(
                    key = "clitic:$pair",
                    summaryText = summary,
                    paragraphText = paragraph,
                    coveredIndices = covered,
                )
            )
            break
        }
        return out
    }

    private fun collectSubjunctiveAndMoodInsights(
        lang: String,
        words: List<WordCtx>,
        usedKeys: Set<String>,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        if ("subjunctive" !in usedKeys) {
            findSubjunctiveClause(lang, words)?.let(out::add)
        }
        if (out.isEmpty() && "subjunctive" !in usedKeys) {
            words
                .firstOrNull { isSubjunctive(it.entry) }
                ?.let { subj ->
                    val lemmaNote = formatFromLemma(subj.token.raw, subj.entry.lemma)
                    out.add(
                        Insight(
                            key = "subjunctive",
                            summaryText = "“${subj.token.raw}” uses the subjunctive mood.",
                            paragraphText =
                                "“${subj.token.raw}” is in the subjunctive mood$lemmaNote, signaling uncertainty, intention, or a dependent clause.",
                            coveredIndices = setOf(subj.tokenIndex),
                        )
                    )
                }
        }
        findNotableMoodOrTense(lang, words)?.let(out::add)
        return out
    }

    private fun findSubjunctiveClause(lang: String, words: List<WordCtx>): Insight? {
        val triggers = SUBJUNCTIVE_TRIGGERS_BY_LANG[lang].orEmpty()
        if (triggers.isEmpty()) return null
        for (i in 0 until words.size - 1) {
            val trig = words[i]
            val trigFold = foldLatin(trig.token.raw)
            if (trigFold !in triggers) continue
            val verbOffset =
                (i + 1..minOf(words.size - 1, i + 2)).firstOrNull { idx ->
                    val cand = words[idx]
                    isVerb(cand.entry) ||
                        (lang == "es" &&
                            isSpanishPresentSubjunctiveForm(cand.token.raw, cand.entry.lemma))
                } ?: continue
            val verb = words[verbOffset]
            val isExplicitSubj = isSubjunctive(verb.entry)
            val isInferredEsSubj =
                lang == "es" &&
                    trigFold in SPANISH_FUTURE_SUBJ_TRIGGERS &&
                    isSpanishPresentSubjunctiveForm(verb.token.raw, verb.entry.lemma)
            if (!isExplicitSubj && !isInferredEsSubj) continue

            val spanWords = words.subList(i, verbOffset + 1).joinToString(" ") { it.token.raw }
            val lemmaNote = formatFromLemma(verb.token.raw, verb.entry.lemma)
            val reason =
                if (trigFold in TEMPORAL_TRIGGERS) {
                    "because it refers to a future event that has not happened yet"
                } else {
                    "because “${trig.token.raw}” triggers a dependent clause"
                }
            return Insight(
                key = "subjunctive",
                summaryText = "“$spanWords” uses the present subjunctive.",
                paragraphText =
                    "In “$spanWords”, the verb shifts to the present subjunctive$lemmaNote $reason.",
                coveredIndices = words.subList(i, verbOffset + 1).map { it.tokenIndex }.toSet(),
            )
        }
        return null
    }

    private fun findNotableMoodOrTense(lang: String, words: List<WordCtx>): Insight? {
        val cnd = words.firstOrNull { isConditional(it.entry) }
        if (cnd != null) {
            val gloss = cleanGloss(cnd.entry)
            val glossNote = if (gloss.isNotEmpty()) " (“$gloss”)" else ""
            val paragraph =
                if (lang == "ja") {
                    "“${cnd.token.raw}” sets up the condition$glossNote before the main action that follows."
                } else {
                    "“${cnd.token.raw}” uses the conditional mood${formatFromLemma(cnd.token.raw, cnd.entry.lemma)} for a hypothetical or polite expression."
                }
            return Insight(
                key = "mood:cnd:${cnd.token.raw}",
                summaryText =
                    if (lang == "ja") "“${cnd.token.raw}” marks a conditional clause."
                    else "“${cnd.token.raw}” uses the conditional mood.",
                paragraphText = paragraph,
                coveredIndices = setOf(cnd.tokenIndex),
            )
        }
        val imp = words.firstOrNull { isImperative(it.entry) }
        if (imp != null) {
            return Insight(
                key = "mood:imp:${imp.token.raw}",
                summaryText = "“${imp.token.raw}” is a direct command (imperative).",
                paragraphText =
                    "“${imp.token.raw}” takes the imperative form${formatFromLemma(imp.token.raw, imp.entry.lemma)} to make a direct request or command.",
                coveredIndices = setOf(imp.tokenIndex),
            )
        }
        val passive = words.firstOrNull { isPassive(it.entry) }
        if (passive != null) {
            return Insight(
                key = "voice:pass:${passive.token.raw}",
                summaryText = "“${passive.token.raw}” uses the passive voice.",
                paragraphText =
                    "“${passive.token.raw}” is in the passive voice${formatFromLemma(passive.token.raw, passive.entry.lemma)}, keeping the focus on who or what receives the action.",
                coveredIndices = setOf(passive.tokenIndex),
            )
        }
        return null
    }

    private fun collectParticleInsights(lang: String, words: List<WordCtx>): List<Insight> {
        if (lang != "ja" && lang != "ko") return emptyList()
        val roles = if (lang == "ja") JA_PARTICLE_ROLES else KO_PARTICLE_ROLES
        for (i in 1 until words.size) {
            val part = words[i]
            val roleDesc = roles[part.token.raw] ?: continue
            val host = words[i - 1]
            val hostGloss = cleanGloss(host.entry)
            val hostNote =
                if (hostGloss.isNotEmpty()) " (“${host.token.raw}”, “$hostGloss”)"
                else " (“${host.token.raw}”)"
            return listOf(
                Insight(
                    key = "particle:${part.token.raw}",
                    summaryText =
                        "“${part.token.raw}” marks the $roleDesc after “${host.token.raw}”.",
                    paragraphText =
                        "The particle “${part.token.raw}” marks the $roleDesc$hostNote.",
                    coveredIndices = setOf(host.tokenIndex, part.tokenIndex),
                )
            )
        }
        return emptyList()
    }

    private fun collectPrepArticleAndContractionInsights(
        lang: String,
        words: List<WordCtx>,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        findPrepArticleAgreement(lang, words)?.let { match ->
            out.add(
                Insight(
                    key = "prep-art:${match.phrase}",
                    summaryText = "“${match.phrase}” shows article–noun agreement.",
                    paragraphText = match.sentence,
                    coveredIndices = match.coveredIndices,
                )
            )
        }
        val contraction = words.firstOrNull {
            val p = posToken(it.entry.pos)
            p == "contraction" || (it.entry.lemma.contains(" + ") && it.entry.morphemes.size >= 2)
        }
        if (contraction != null) {
            val parts =
                contraction.entry.lemma.split("+").map { it.trim() }.filter { it.isNotEmpty() }
            val expansion =
                if (parts.size >= 2) "“${parts[0]}” + “${parts[1]}”"
                else contraction.entry.shortGloss
            out.add(
                Insight(
                    key = "contraction:${contraction.token.raw}",
                    summaryText = "“${contraction.token.raw}” contracts $expansion.",
                    paragraphText =
                        "“${contraction.token.raw}” merges $expansion into a single smooth word.",
                    coveredIndices = setOf(contraction.tokenIndex),
                )
            )
        }
        return out
    }

    private fun findPrepArticleAgreement(lang: String, words: List<WordCtx>): PrepArticleMatch? {
        for (i in 0 until words.size - 2) {
            val prep = words[i]
            val det = words[i + 1]
            val noun = words[i + 2]
            if (!isPrep(prep.entry) || !isDet(det.entry) || !isNoun(noun.entry)) continue
            val phrase = "${prep.token.raw} ${det.token.raw} ${noun.token.raw}"
            val gender = resolveGender(lang, det.token.raw, det.entry, noun.entry)
            val number = resolveNumber(det.token.raw, det.entry, noun.entry)
            val agreementDesc =
                listOfNotNull(gender, number.takeIf { gender != null || it == "plural" })
                    .joinToString(" ")
            val sentence =
                if (agreementDesc.isNotEmpty()) {
                    "“$phrase” pairs the $agreementDesc article “${det.token.raw}” with “${noun.token.raw}” so gender and number agree."
                } else {
                    "“$phrase” links the preposition “${prep.token.raw}” with the noun phrase “${det.token.raw} ${noun.token.raw}”."
                }
            return PrepArticleMatch(
                phrase = phrase,
                sentence = sentence,
                coveredIndices = setOf(prep.tokenIndex, det.tokenIndex, noun.tokenIndex),
            )
        }
        return null
    }

    private fun collectNegationAndQuestionInsights(
        lang: String,
        message: UniversalMessage,
        words: List<WordCtx>,
        usedKeys: Set<String>,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        if ("negation" !in usedKeys) {
            val negWords = words.filter { isNegative(it.entry) }
            if (
                lang == "fr" &&
                    negWords.any { foldLatin(it.token.raw) == "ne" } &&
                    negWords.any { foldLatin(it.token.raw) == "pas" }
            ) {
                out.add(
                    Insight(
                        key = "negation",
                        summaryText = "“ne … pas” wraps the verb to form a negation.",
                        paragraphText =
                            "Standard French wraps the conjugated verb between “ne” and “pas” to form a negation.",
                        coveredIndices = negWords.map { it.tokenIndex }.toSet(),
                    )
                )
            } else if (negWords.isNotEmpty()) {
                val neg = negWords.first()
                out.add(
                    Insight(
                        key = "negation",
                        summaryText = "“${neg.token.raw}” turns the clause negative.",
                        paragraphText = "“${neg.token.raw}” marks negation in this clause.",
                        coveredIndices = setOf(neg.tokenIndex),
                    )
                )
            }
        }
        val trimmed = message.input.trim()
        if (trimmed.startsWith("¿")) {
            out.add(
                Insight(
                    key = "question-mark",
                    summaryText = "Opening “¿” signals a question from the start.",
                    paragraphText =
                        "The opening “¿” marks the sentence as a question from the very first word.",
                )
            )
        } else if (trimmed.startsWith("¡")) {
            out.add(
                Insight(
                    key = "exclamation-mark",
                    summaryText = "Opening “¡” signals the exclamatory tone.",
                    paragraphText =
                        "The opening “¡” signals the exclamatory tone from the very first word.",
                )
            )
        }
        return out
    }

    private fun collectRegisterFlagInsights(message: UniversalMessage): List<Insight> {
        val flag = message.registerFlags.firstOrNull() ?: return emptyList()
        val std = flag.stdEquiv.substringBefore('/').trim()
        val stdNote = if (std.isNotEmpty()) " (standard equivalent: “$std”)" else ""
        return listOf(
            Insight(
                key = "register:${flag.surface}",
                summaryText = "“${flag.surface}” reflects ${flag.variety} usage$stdNote.",
                paragraphText = "“${flag.surface}” reflects ${flag.variety} usage$stdNote.",
            )
        )
    }

    private fun collectAgreementFallback(lang: String, words: List<WordCtx>): Insight? {
        for (i in 0 until words.size - 1) {
            val first = words[i]
            val second = words[i + 1]
            val firstCanAgree = isDet(first.entry) || isAdj(first.entry)
            if (!firstCanAgree || !isNoun(second.entry)) continue
            val pair = "${first.token.raw} ${second.token.raw}"
            val gender = resolveGender(lang, first.token.raw, first.entry, second.entry)
            val number = resolveNumber(first.token.raw, first.entry, second.entry)
            val agreement = listOfNotNull(gender, number).joinToString(" ")
            val summary =
                if (agreement.isNotEmpty()) {
                    "“$pair” shows $agreement agreement between “${first.token.raw}” and “${second.token.raw}”."
                } else {
                    "“$pair” pairs “${first.token.raw}” directly with “${second.token.raw}”."
                }
            val paragraph =
                if (agreement.isNotEmpty()) {
                    "“$pair” pairs the $agreement “${first.token.raw}” with the noun “${second.token.raw}” so both words agree in gender and number."
                } else {
                    "“$pair” pairs the modifier “${first.token.raw}” directly with the noun “${second.token.raw}”."
                }
            return Insight(
                key = "agreement:$pair",
                summaryText = summary,
                paragraphText = paragraph,
                coveredIndices = setOf(first.tokenIndex, second.tokenIndex),
            )
        }
        return null
    }

    private fun collectConceptInsight(
        message: UniversalMessage,
        concepts: Map<String, ConceptNode>,
    ): Insight? {
        val candidateIds =
            message.conceptOccurrences.keys +
                message.tokens.flatMap { it.primary?.conceptIds.orEmpty() }
        for (cid in candidateIds) {
            val node = concepts[cid] ?: continue
            val def = node.plainDef.trim()
            if (def.length < 18) continue
            val cleaned = ensureSentence(def)
            return Insight(
                key = "concept:$cid",
                summaryText = "${node.title} is the key pattern here.",
                paragraphText = cleaned,
            )
        }
        return null
    }

    private fun buildSupportingSentence(
        message: UniversalMessage,
        words: List<WordCtx>,
        covered: Set<Int>,
        usedKeys: Set<String>,
    ): Insight? {
        val trimmed = message.input.trim()
        if (trimmed.startsWith("¡") && "exclamation-mark" !in usedKeys) {
            return Insight(
                key = "exclamation-mark",
                summaryText = "",
                paragraphText =
                    "The opening “¡” signals the exclamatory tone from the very first word.",
            )
        }
        val extra =
            words.lastOrNull {
                it.tokenIndex !in covered &&
                    cleanGloss(it.entry).isNotEmpty() &&
                    !isNegative(it.entry)
            } ?: return null
        val gloss = cleanGloss(extra.entry)
        return Insight(
            key = "support:${extra.token.raw}",
            summaryText = "",
            paragraphText = "“${extra.token.raw}” adds “$gloss” to complete the meaning.",
            coveredIndices = setOf(extra.tokenIndex),
        )
    }

    private fun buildPlainMeaningFallback(
        message: UniversalMessage,
        words: List<WordCtx>,
    ): List<Insight> {
        val cleanInput = message.input.trim().trim('¡', '!', '¿', '?', '.', '。')
        val display =
            if (cleanInput.isNotEmpty()) cleanInput else words.joinToString(" ") { it.token.raw }
        val head = words.first()
        val gloss = cleanGloss(head.entry)
        val firstSentence =
            if (gloss.isNotEmpty()) {
                "“$display” centers on “${head.token.raw}” (“$gloss”)."
            } else {
                "“$display” uses a compact conversational phrasing."
            }
        val second =
            words
                .drop(1)
                .firstOrNull { cleanGloss(it.entry).isNotEmpty() }
                ?.let { w ->
                    "“${w.token.raw}” adds “${cleanGloss(w.entry)}” to fill out the phrase."
                }
        return buildList {
            add(
                Insight(
                    key = "fallback-1",
                    summaryText = firstSentence,
                    paragraphText = firstSentence,
                )
            )
            if (second != null) {
                add(Insight(key = "fallback-2", summaryText = "", paragraphText = second))
            }
        }
    }

    private fun composeSummary(insights: List<Insight>): String {
        val nonEmpty = insights.map { it.summaryText.trim() }.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return "This message uses natural conversational phrasing."
        val first = ensureSentence(nonEmpty[0])
        if (nonEmpty.size == 1) return clampLength(first, MAX_SUMMARY_CHARS)
        val second = ensureSentence(nonEmpty[1])
        val joinedSemis = "${nonEmpty[0].trimEnd('.', ';')} ; $second".replace(" ; ", "; ")
        if (joinedSemis.length <= MAX_SUMMARY_CHARS) return ensureSentence(joinedSemis)
        val joined = "$first $second"
        return if (joined.length <= MAX_SUMMARY_CHARS) joined
        else clampLength(first, MAX_SUMMARY_CHARS)
    }

    private fun composeParagraph(
        insights: List<Insight>,
        message: UniversalMessage,
        words: List<WordCtx>,
    ): String {
        val sentences =
            insights
                .map { ensureSentence(it.paragraphText.trim()) }
                .filter { it.isNotEmpty() }
                .distinct()
                .toMutableList()
        if (sentences.size == 1) {
            val extra = buildSupportingSentence(message, words, emptySet(), emptySet())
            if (extra != null) {
                val s = ensureSentence(extra.paragraphText)
                if (s !in sentences) sentences.add(s)
            }
        }
        val chosen = mutableListOf<String>()
        var totalLen = 0
        for (sentence in sentences.take(4)) {
            val nextLen = if (chosen.isEmpty()) sentence.length else totalLen + 1 + sentence.length
            if (chosen.isNotEmpty() && nextLen > MAX_PARAGRAPH_CHARS) break
            chosen.add(sentence)
            totalLen = nextLen
        }
        return if (chosen.isNotEmpty()) chosen.joinToString(" ")
        else "This message uses natural conversational phrasing."
    }

    private fun shortenPhraseSummary(
        displayForm: String,
        meaning: String,
        explanation: String,
    ): String {
        val cleanForm = displayForm.trim()
        val cleanMeaning = meaning.trim()
        if (cleanForm.isNotEmpty() && cleanMeaning.isNotEmpty() && explanation.length > 110) {
            return "“$cleanForm” forms the expression “$cleanMeaning”."
        }
        return explanation
    }

    private fun clampLength(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cut = text.substring(0, maxChars - 1).substringBeforeLast(' ').trimEnd(',', ';', ':')
        return "$cut…"
    }

    private fun ensureSentence(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val last = t.last()
        return if (last == '.' || last == '!' || last == '?' || last == '。') t else "$t."
    }

    private fun cleanGloss(entry: UniversalEntry): String {
        val raw = entry.shortGloss.trim().substringBefore(" (").substringBefore(';').trim()
        if (raw.equals("?", ignoreCase = true)) return ""
        return raw.take(40)
    }

    private fun formatFromLemma(raw: String, lemma: String): String {
        val cleanLemma = lemma.trim()
        if (cleanLemma.isEmpty() || cleanLemma.equals(raw.trim(), ignoreCase = true)) return ""
        return " (from $cleanLemma)"
    }

    private fun feat(entry: UniversalEntry, vararg keys: String): String {
        val wanted = keys.map { it.lowercase(Locale.ROOT) }.toSet()
        for ((k, v) in entry.features) {
            if (k.lowercase(Locale.ROOT) in wanted) return v.trim().lowercase(Locale.ROOT)
        }
        return ""
    }

    private fun posToken(pos: String?): String =
        pos?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
            .substringBefore(' ')
            .substringBefore('-')
            .substringBefore('_')

    private fun isVerb(entry: UniversalEntry): Boolean = posToken(entry.pos) in VERB_POS

    private fun isPronoun(entry: UniversalEntry): Boolean = posToken(entry.pos) in PRON_POS

    private fun isNoun(entry: UniversalEntry): Boolean = posToken(entry.pos) in NOUN_POS

    private fun isDet(entry: UniversalEntry): Boolean = posToken(entry.pos) in DET_POS

    private fun isPrep(entry: UniversalEntry): Boolean = posToken(entry.pos) in PREP_POS

    private fun isAdj(entry: UniversalEntry): Boolean = posToken(entry.pos) in ADJ_POS

    private fun isSubjunctive(entry: UniversalEntry): Boolean {
        val m = feat(entry, "mood", "mod")
        return m.startsWith("sub") || m == "s"
    }

    private fun isConditional(entry: UniversalEntry): Boolean {
        val m = feat(entry, "mood", "mod")
        return m == "cnd" || m.startsWith("cond")
    }

    private fun isImperative(entry: UniversalEntry): Boolean {
        val m = feat(entry, "mood", "mod")
        return m == "imp" || m.startsWith("imper")
    }

    private fun isPassive(entry: UniversalEntry): Boolean {
        val v = feat(entry, "voice", "vox")
        return v == "p" || v.startsWith("pass")
    }

    private fun isNegative(entry: UniversalEntry): Boolean =
        feat(entry, "polarity").startsWith("neg")

    private fun isPoliteFeature(entry: UniversalEntry): Boolean {
        val p = feat(entry, "polite", "politeness")
        val reg = entry.registerTag.trim().lowercase(Locale.ROOT)
        return p.startsWith("form") ||
            p.startsWith("pol") ||
            p.startsWith("hon") ||
            reg in POLITE_STATUSES
    }

    private fun isPresentLikeSpanish(raw: String, entry: UniversalEntry): Boolean {
        val t = feat(entry, "tense", "asp")
        if (t == "pres" || t == "prs" || t == "present") return true
        if (t.isNotEmpty()) return false
        val fold = foldLatin(raw)
        return fold.endsWith("o") ||
            fold.endsWith("as") ||
            fold.endsWith("es") ||
            fold.endsWith("a") ||
            fold.endsWith("e")
    }

    /**
     * Detects Spanish present-subjunctive verb forms from `(raw, lemma)` even when an offline
     * Wiktionary/SQLite entry omits explicit `Mood=Sub` tags (e.g. `llegue` from `llegar`).
     */
    internal fun isSpanishPresentSubjunctiveForm(raw: String, lemma: String): Boolean {
        val lowerRaw = raw.trim().lowercase(Locale.ROOT)
        if (lowerRaw.endsWith("é") || lowerRaw.endsWith("ó") || lowerRaw.endsWith("á")) return false
        val word = foldLatin(lowerRaw)
        val lem = foldLatin(lemma)
        if (word.isEmpty() || lem.length < 3 || word == lem) return false
        if (IRREGULAR_ES_SUBJUNCTIVE[lem]?.contains(word) == true) return true
        return when {
            lem.endsWith("ar") -> {
                val base = lem.dropLast(2)
                val stems = spanishStemCandidates(base, ::spanishArSubjunctiveStem)
                stems.any { st -> AR_SUBJ_ENDINGS.any { word == st + it } }
            }
            lem.endsWith("er") || lem.endsWith("ir") -> {
                val base = lem.dropLast(2)
                val stems = spanishStemCandidates(base, ::spanishErIrSubjunctiveStem)
                stems.any { st -> ER_IR_SUBJ_ENDINGS.any { word == st + it } }
            }
            else -> false
        }
    }

    private fun spanishStemCandidates(
        base: String,
        orthoTransform: (String) -> String,
    ): Set<String> {
        val out = linkedSetOf(base, orthoTransform(base))
        val lastVowelIdx = base.indexOfLast { it == 'e' || it == 'o' }
        if (lastVowelIdx >= 0) {
            val ch = base[lastVowelIdx]
            val replacements = if (ch == 'e') listOf("ie", "i") else listOf("ue")
            for (rep in replacements) {
                val alt = base.substring(0, lastVowelIdx) + rep + base.substring(lastVowelIdx + 1)
                out.add(alt)
                out.add(orthoTransform(alt))
            }
        }
        return out
    }

    private fun spanishArSubjunctiveStem(base: String): String =
        when {
            base.endsWith("c") -> base.dropLast(1) + "qu"
            base.endsWith("g") -> base + "u"
            base.endsWith("z") -> base.dropLast(1) + "c"
            else -> base
        }

    private fun spanishErIrSubjunctiveStem(base: String): String =
        when {
            base.endsWith("g") -> base.dropLast(1) + "j"
            base.endsWith("z") -> base.dropLast(1) + "c"
            base.endsWith("gu") -> base.dropLast(1)
            else -> base
        }

    private fun resolveGender(
        lang: String,
        detRaw: String,
        det: UniversalEntry,
        noun: UniversalEntry,
    ): String? {
        val featVal = feat(noun, "gender", "gen").ifEmpty { feat(det, "gender", "gen") }
        when {
            featVal == "f" || featVal.startsWith("fem") -> return "feminine"
            featVal == "m" || featVal.startsWith("masc") -> return "masculine"
            featVal == "n" || featVal.startsWith("neut") -> return "neuter"
        }
        val detFold = foldLatin(detRaw)
        return when (lang) {
            "es" ->
                when (detFold) {
                    "la",
                    "las",
                    "una",
                    "unas" -> "feminine"
                    "el",
                    "los",
                    "un",
                    "unos" -> "masculine"
                    else -> null
                }
            "fr" ->
                when (detFold) {
                    "la",
                    "une" -> "feminine"
                    "le",
                    "un" -> "masculine"
                    else -> null
                }
            "it" ->
                when (detFold) {
                    "la",
                    "le",
                    "una" -> "feminine"
                    "il",
                    "lo",
                    "gli",
                    "un",
                    "uno" -> "masculine"
                    else -> null
                }
            "pt" ->
                when (detFold) {
                    "a",
                    "as",
                    "uma",
                    "umas" -> "feminine"
                    "o",
                    "os",
                    "um",
                    "uns" -> "masculine"
                    else -> null
                }
            else -> null
        }
    }

    private fun resolveNumber(detRaw: String, det: UniversalEntry, noun: UniversalEntry): String? {
        val featVal = feat(noun, "number", "num").ifEmpty { feat(det, "number", "num") }
        when {
            featVal == "pl" || featVal == "p" || featVal.startsWith("plur") -> return "plural"
            featVal == "sg" || featVal == "s" || featVal.startsWith("sing") -> return "singular"
            featVal == "du" || featVal == "d" || featVal.startsWith("dual") -> return "dual"
        }
        return when (foldLatin(detRaw)) {
            "las",
            "los",
            "unas",
            "unos",
            "les",
            "des" -> "plural"
            "la",
            "el",
            "una",
            "un",
            "le",
            "il",
            "lo" -> "singular"
            else -> null
        }
    }

    private fun foldLatin(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw.lowercase(Locale.ROOT).trim()) {
            if (ch == 'ñ') {
                sb.append('ñ')
                continue
            }
            val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (c in decomposed) {
                if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun displayLangName(lang: String): String =
        when (lang) {
            "es" -> "Spanish"
            "fr" -> "French"
            "pt" -> "Portuguese"
            "it" -> "Italian"
            "ca" -> "Catalan"
            "gl" -> "Galician"
            "ro" -> "Romanian"
            "ja" -> "Japanese"
            "ko" -> "Korean"
            "de" -> "German"
            "ar" -> "Arabic"
            else -> "This language"
        }

    private fun displayLangAdjective(lang: String): String =
        when (lang) {
            "ja" -> "Japanese"
            "ko" -> "Korean"
            "es" -> "Spanish"
            "fr" -> "French"
            else -> ""
        }

    private val VERB_POS = setOf("verb", "vb", "v", "aux", "auxiliary", "cop", "copula")
    private val PRON_POS = setOf("pron", "pronoun")
    private val NOUN_POS = setOf("noun", "nn", "n", "propn", "proper")
    private val DET_POS = setOf("det", "determiner", "art", "article")
    private val PREP_POS = setOf("prep", "preposition", "adp")
    private val ADJ_POS = setOf("adj", "adjective", "jj")
    private val POLITE_STATUSES = setOf("polite", "formal", "honorific")
    private val ROMANCE_LANGS = setOf("es", "pt", "fr", "it", "ca", "gl", "ro")
    private val AMBIGUOUS_ARTICLE_CLITICS =
        setOf("la", "le", "les", "lo", "el", "o", "a", "os", "as")
    private val TEMPORAL_TRIGGERS = setOf("cuando", "quand", "quando")
    private val SPANISH_FUTURE_SUBJ_TRIGGERS = setOf("cuando", "ojala", "ojalá")
    private val AR_SUBJ_ENDINGS = listOf("e", "es", "emos", "eis", "en")
    private val ER_IR_SUBJ_ENDINGS = listOf("a", "as", "amos", "ais", "an")

    private val SUBJUNCTIVE_TRIGGERS_BY_LANG =
        mapOf(
            "es" to setOf("cuando", "ojala", "ojalá", "aunque"),
            "fr" to setOf("quand"),
            "it" to setOf("quando"),
            "pt" to setOf("quando"),
        )

    private val CLITICS_BY_LANG =
        mapOf(
            "es" to setOf("me", "te", "se", "lo", "la", "le", "nos", "os", "los", "las", "les"),
            "pt" to setOf("me", "te", "se", "o", "a", "lhe", "nos", "vos", "os", "as", "lhes"),
            "fr" to setOf("me", "te", "se", "le", "la", "les", "lui", "leur", "nous", "vous"),
            "it" to setOf("mi", "ti", "si", "lo", "la", "gli", "le", "ci", "vi", "li", "ne"),
            "ca" to
                setOf("em", "et", "es", "el", "la", "li", "ens", "us", "els", "les", "hi", "en"),
            "gl" to
                setOf("me", "te", "che", "se", "o", "a", "lle", "nos", "vos", "os", "as", "lles"),
            "ro" to setOf("ma", "te", "se", "il", "o", "ii", "le", "ne", "va", "imi", "iti", "isi"),
        )

    private val SUBJECT_ONLY_PRONOUNS =
        mapOf(
            "es" to setOf("yo", "tu", "el", "ella", "nosotros", "vosotros", "ellos", "ellas"),
            "fr" to setOf("je", "tu", "il", "elle", "on", "ils", "elles"),
            "it" to setOf("io", "tu", "lui", "lei", "noi", "voi", "loro"),
            "pt" to setOf("eu", "tu", "ele", "ela", "eles", "elas"),
        )

    private val IRREGULAR_ES_SUBJUNCTIVE =
        mapOf(
            "ir" to setOf("vaya", "vayas", "vayamos", "vayais", "vayan"),
            "ser" to setOf("sea", "seas", "seamos", "seais", "sean"),
            "estar" to setOf("este", "estes", "estemos", "esteis", "esten"),
            "dar" to setOf("de", "des", "demos", "deis", "den"),
            "saber" to setOf("sepa", "sepas", "sepamos", "sepais", "sepan"),
            "haber" to setOf("haya", "hayas", "hayamos", "hayais", "hayan"),
            "tener" to setOf("tenga", "tengas", "tengamos", "tengais", "tengan"),
            "venir" to setOf("venga", "vengas", "vengamos", "vengais", "vengan"),
            "salir" to setOf("salga", "salgas", "salgamos", "salgais", "salgan"),
            "hacer" to setOf("haga", "hagas", "hagamos", "hagais", "hagan"),
            "poner" to setOf("ponga", "pongas", "pongamos", "pongais", "pongan"),
            "decir" to setOf("diga", "digas", "digamos", "digais", "digan"),
            "poder" to setOf("pueda", "puedas", "podamos", "podais", "puedan"),
            "ver" to setOf("vea", "veas", "veamos", "veais", "vean"),
        )

    private val JA_PARTICLE_ROLES =
        mapOf(
            "に" to "destination or target",
            "は" to "topic",
            "が" to "subject",
            "を" to "direct object",
            "で" to "location or means",
            "へ" to "direction",
            "と" to "companion or quote",
            "から" to "starting point",
            "まで" to "endpoint",
            "も" to "inclusive topic (“also”)",
        )

    private val KO_PARTICLE_ROLES =
        mapOf(
            "은" to "topic",
            "는" to "topic",
            "이" to "subject",
            "가" to "subject",
            "을" to "direct object",
            "를" to "direct object",
            "에" to "destination or time",
            "에서" to "location of action",
        )
}
