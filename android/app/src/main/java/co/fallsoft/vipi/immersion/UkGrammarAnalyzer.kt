package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.UkGrammarRules.CASE_SUFFIXES_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.CLOSED_EXACT_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.UkGrammarRules.NOUN_FALLBACK_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.PREP_CASES_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.UkGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.UkGrammarRules.SYNTH_FUT_ENDINGS_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.VERB_FALLBACK_UK
import co.fallsoft.vipi.immersion.UkGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.UkGrammarRules.foldUk
import co.fallsoft.vipi.immersion.UkGrammarRules.humanUkFeats
import co.fallsoft.vipi.immersion.UkGrammarRules.translitUk
import java.io.File
import java.util.Locale

/** Offline Ukrainian (`uk`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class UkGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("uk", dbFile))

    private fun ukLex(norm: String): List<GrammarLexRow> = queryLexWave4(norm, closedFreqCap = 700)

    private fun ukInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        isAsciiDigits(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()

        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" ->
                    tokens +=
                        buildNumberToken(
                            piece,
                            piece.raw,
                            "uk:pos:propn_num",
                            includeReading = true,
                        )
                else -> {
                    val norm = foldUk(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val sentStart = isSentenceStart(tokens, END_PUNCTS)
                    val prim = analyzeWord(piece.raw, sentStart, depth = 0)
                    tokens +=
                        UniversalToken(
                            kind = "word",
                            raw = piece.raw,
                            startUtf16 = piece.startUtf16,
                            endUtf16 = piece.endUtf16,
                            resolved = prim != null,
                            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
                            primary = prim,
                        )
                }
            }
        }

        val wToks = tokens.filter { it.kind == "word" }
        val joined = wToks.joinToString(" ") { foldUk(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(wToks)
        val hasPoliteVy = wToks.any { it.primary?.features?.get("politeness") == "polite_vy" }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasPoliteVy -> "formal_vy"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if ('\'' in norm && norm.length >= 3) push("uk:orth:apostrophe")
        if (norm.length >= 5 && (norm.endsWith("ся") || norm.endsWith("сь")) && pos == "verb")
            push("uk:refl:sya")
        if (norm in setOf("є", "немає", "нема")) push("uk:exist:ye_nemaye")
        if (out.isNotEmpty() && !(out.size == 1 && out[0].cardId == "uk:orth:apostrophe"))
            return out
        when {
            pos == "prep" -> push("uk:prep:euphony")
            pos in setOf("conj", "conj_sub") -> push("uk:conj:core")
            pos == "part" || norm in setOf("би", "б") -> push("uk:part:core")
            pos in setOf("pron", "det") -> push("uk:pron:core")
            pos == "adj" -> push("uk:pos:adj")
            pos in setOf("adv", "intj") -> push("uk:pos:adv")
            pos in setOf("propn", "num") -> push("uk:pos:propn_num")
            pos in setOf("verb", "aux") ->
                push(if (norm.endsWith("ти")) "uk:form:NFIN" else "uk:tense:PRS")
            else -> {
                push("uk:pos:noun")
                push("uk:case:NOM")
            }
        }
        return out
    }

    private fun analyzeWord(raw: String, isSentStart: Boolean, depth: Int): UniversalEntry? {
        val norm = foldUk(raw)
        analyzeClosedExact(raw, norm, isSentStart)?.let {
            return it
        }
        trySyntheticFuture(raw, norm)?.let {
            return it
        }
        val lex = ukLex(norm)
        tryImpersonalNoTo(raw, norm, lex)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, lex)?.let {
            return it
        }
        tryMorphFallbacks(raw, norm, depth)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            val tr = translitUk(raw)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = tr.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("uk:pos:propn_num"),
                    reading = tr,
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, tr.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeClosedExact(
        raw: String,
        norm: String,
        isSentStart: Boolean,
    ): UniversalEntry? {
        val spec = CLOSED_EXACT_UK[norm] ?: return null
        val cids =
            when {
                "past" in spec.subpos -> listOf("uk:tense:PST")
                "fut" in spec.subpos -> listOf("uk:tense:FUT")
                else -> emptyList()
            }
        val unote =
            firstUsageNote(ukLex(foldUk(spec.lemma))).ifEmpty { firstUsageNote(ukLex(norm)) }
        val extraC = mutableListOf<String>()
        if (norm in setOf("є", "немає", "нема")) extraC += "uk:ye_vs_nemaye"
        if (norm in EUPHONY_WORDS || '\'' in norm) extraC += "uk:alphabet_apostrophe"
        val isPoliteVy =
            norm in setOf("ви", "вас", "вам", "вами") &&
                raw.isNotEmpty() &&
                raw[0].isUpperCase() &&
                !isSentStart
        val prepGov = PREP_CASES_UK[norm]
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.lemma,
                pos = spec.pos,
                shortGloss = spec.gloss,
                senses =
                    listOf(
                        "${spec.gloss} (${spec.lemma})" +
                            if (prepGov != null) " — governs $prepGov" else ""
                    ),
                cards = enrichCards(cardsForIds(cids), norm, spec.pos),
                reading = translitUk(raw),
                subpos =
                    when {
                        isPoliteVy -> "polite 2sg"
                        prepGov != null -> "+${prepGov.substringBefore(' ')}"
                        else -> spec.subpos
                    },
                morphemes = listOf(MorphemePiece(raw, spec.gloss, spec.pos)),
                features = if (isPoliteVy) mapOf("politeness" to "polite_vy") else emptyMap(),
                meta =
                    V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = extraC),
            )
        )
    }

    private fun trySyntheticFuture(raw: String, norm: String): UniversalEntry? {
        for (rule in SYNTH_FUT_ENDINGS_UK) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val isRefl = rule.features["refl"] != null
            val stem = norm.dropLast(rule.suffix.length)
            val infBase = stem + "ти" + if (isRefl) "ся" else ""
            var lr = ukLex(infBase).filter { it.pos == "verb" }
            if (lr.isEmpty() && isRefl) lr = ukLex(stem + "ти").filter { it.pos == "verb" }
            val b = lr.firstOrNull() ?: continue
            val cids =
                if (isRefl) listOf("uk:tense:FUT", "uk:asp:IPFV", "uk:refl:sya")
                else listOf("uk:tense:FUT", "uk:asp:IPFV")
            val mSuf = rule.suffix.substring(2)
            val perNum = "${rule.features["per"].orEmpty()}${rule.features["num"].orEmpty()}"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cards = enrichCards(cardsForIds(cids), norm, "verb"),
                    reading = translitUk(raw),
                    subpos = "$perNum synth.fut",
                    morphemes =
                        listOf(
                            MorphemePiece(stem + "ти", b.shortGloss, "verb"),
                            MorphemePiece(mSuf, "will ($perNum)", "suffix"),
                        ),
                    features = rule.features + ("synthetic_future" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Ukrainian synthetic imperfective future (${b.lemma} + -$mSuf, equivalent to буду ${b.lemma}).",
                            extraConcepts = listOf("uk:aspect_and_synthetic_future"),
                        ),
                )
            )
        }
        return null
    }

    private fun tryImpersonalNoTo(
        raw: String,
        norm: String,
        lex: List<GrammarLexRow>,
    ): UniversalEntry? {
        val hasAdvLex = lex.any { it.pos in setOf("adv", "part", "intj") && it.freqRank < 60000 }
        if (norm.length < 5 || (!norm.endsWith("но") && !norm.endsWith("то")) || hasAdvLex)
            return null
        val inflNt =
            ukInfl(norm).firstOrNull {
                it.pos == "verb" && ("IMPERS" in it.features || "V.PTCP" in it.features)
            }
        var lemNt = inflNt?.lemma.orEmpty()
        if (lemNt.isEmpty()) {
            val stNt = norm.dropLast(2)
            for (addInf in listOf("ти", "ити", "ати")) {
                val candInf =
                    if (addInf == "ити" && stNt.endsWith("е")) stNt.dropLast(1) + "ити"
                    else stNt + addInf
                val hit = ukLex(candInf).firstOrNull { it.pos == "verb" }
                if (hit != null) {
                    lemNt = hit.lemma
                    break
                }
            }
        }
        if (lemNt.isEmpty()) return null
        val lemLex = ukLex(foldUk(lemNt))
        val b = lemLex.firstOrNull { it.pos == "verb" } ?: lemLex.firstOrNull()
        val short = b?.shortGloss ?: lemNt
        val end2 = norm.takeLast(2)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lemNt,
                pos = "verb",
                shortGloss = short,
                senses = if (b != null) b.senses.split(" | ").take(3) else listOf(lemNt),
                cards = enrichCards(cardsForIds("uk:form:NO_TO"), norm, "verb"),
                reading = translitUk(raw),
                subpos = "impers. -но/-то",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(2), short, "verb"),
                        MorphemePiece(end2, "done (pass.)", "suffix"),
                    ),
                features = mapOf("form" to "no_to", "voice" to "pass"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Ukrainian impersonal passive result predicate (-$end2) of $lemNt (keeps direct Accusative object!).",
                        extraConcepts = listOf("uk:impersonal_no_to"),
                    ),
            )
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        norm: String,
        lex: List<GrammarLexRow>,
    ): UniversalEntry? {
        val infl = ukInfl(norm)
        val bestLex = lex.firstOrNull()
        val anyCoreCase = infl.any {
            "NOM" in it.features || "ACC" in it.features || "GEN" in it.features
        }
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        { if ("VOC" in it.features && bestLex == null && !anyCoreCase) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        { casePriority(it.features) },
                    )
                )
                .firstOrNull()

        val useInfl =
            bestInfl != null &&
                (bestLex == null ||
                    (bestInfl.pos == "verb" &&
                        bestLex.pos !in setOf("prep", "conj", "pron", "part", "intj", "verb")))

        if (useInfl) return buildInflEntry(raw, norm, bestInfl)
        if (bestLex != null) return buildLexEntry(raw, norm, bestLex, bestInfl)
        return null
    }

    private fun casePriority(feats: String): Int =
        when {
            "NOM" in feats -> 0
            "ACC" in feats -> 1
            "GEN" in feats || "DAT" in feats || "INS" in feats || "ESS" in feats -> 2
            "VOC" in feats -> 3
            else -> 1
        }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = ukLex(foldUk(row.lemma))
        val base =
            lemLex.firstOrNull { it.pos == row.pos || it.pos == "propn" } ?: lemLex.firstOrNull()
        val pos =
            if (
                (base != null && base.pos == "propn") ||
                    (row.lemma.isNotEmpty() && row.lemma[0].isUpperCase())
            )
                "propn"
            else row.pos
        val asp = if (base != null) extractJsonField(base.extraJson, "asp") else ""
        val fr = humanUkFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC = mutableListOf<String>()
        if (fr.features["case"] != null) extraC += "uk:seven_cases_vocative"
        else if (asp.isNotEmpty()) extraC += "uk:aspect_and_synthetic_future"
        if ('\'' in norm) extraC += "uk:alphabet_apostrophe"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), norm, pos),
                reading = translitUk(raw),
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            pos,
                        )
                    ),
                features = fr.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val gen = extractJsonField(row.extraJson, "gen")
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        var cards = mutableListOf<UniversalCard>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            support.cards[if (asp == "pfv") "uk:asp:PFV" else "uk:asp:IPFV"]?.let { cards += it }
        }
        if (row.pos == "verb" && bestInfl != null) {
            val fr = humanUkFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            cards = cardsForIds(fr.cardIds).toMutableList()
            fLbl = fr.label
        }
        val extraC = mutableListOf<String>()
        if (row.pos == "noun") extraC += "uk:seven_cases_vocative"
        else if (asp.isNotEmpty()) extraC += "uk:aspect_and_synthetic_future"
        if ('\'' in norm) extraC += "uk:alphabet_apostrophe"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCards(cards, norm, row.pos),
                reading = row.reading.ifEmpty { translitUk(raw) },
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun tryMorphFallbacks(raw: String, norm: String, depth: Int): UniversalEntry? {
        if (depth < 2 && '-' in norm && norm.length >= 6) {
            val parts = raw.split('-')
            val rhsHit = analyzeWord(parts.last(), isSentStart = false, depth = depth + 1)
            if (rhsHit != null && rhsHit.pos in setOf("adj", "noun")) {
                val prefixPart = parts.dropLast(1).joinToString("-")
                return rhsHit.copy(
                    surface = raw,
                    reading = translitUk(raw),
                    lemma = "${prefixPart.lowercase(Locale.ROOT)}-${rhsHit.lemma}",
                )
            }
        }
        tryReflOrAdvOrSup(raw, norm, depth)?.let {
            return it
        }
        if (norm.length >= 5) return trySuffixFallbacks(raw, norm)
        return null
    }

    private fun tryReflOrAdvOrSup(raw: String, norm: String, depth: Int): UniversalEntry? {
        if (norm.length >= 5 && (norm.endsWith("ся") || norm.endsWith("сь"))) {
            val baseCands = mutableListOf(norm.dropLast(2))
            if (norm.endsWith("ться") && norm.length >= 6) {
                baseCands += norm.dropLast(4)
                baseCands += norm.dropLast(4) + "ти"
            }
            var bLem = ""
            for (bc in baseCands) {
                bLem =
                    ukInfl(bc).firstOrNull { it.pos == "verb" }?.lemma
                        ?: ukLex(bc).firstOrNull { it.pos == "verb" }?.lemma
                        ?: ""
                if (bLem.isNotEmpty()) break
            }
            if (bLem.isNotEmpty()) {
                val b = ukLex(foldUk(bLem)).firstOrNull()
                val short = b?.shortGloss ?: bLem
                val lemOut = if (bLem.endsWith("ся") || bLem.endsWith("сь")) bLem else bLem + "ся"
                val end2 = norm.takeLast(2)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = lemOut,
                        pos = "verb",
                        shortGloss = short,
                        senses = if (b != null) b.senses.split(" | ").take(3) else listOf(bLem),
                        cards = enrichCards(cardsForIds("uk:refl:sya"), norm, "verb"),
                        reading = translitUk(raw),
                        subpos = "refl.",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(2), short, "verb"),
                                MorphemePiece(end2, "self/recip.", "suffix"),
                            ),
                        features = mapOf("refl" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Reflexive/reciprocal Ukrainian verb (-$end2).",
                                extraConcepts = listOf("uk:reflexive_sya_s"),
                            ),
                    )
                )
            }
        }
        if (norm.length >= 5 && norm.endsWith("о")) {
            for (adjEnd in listOf("ий", "ій")) {
                val b = ukLex(norm.dropLast(1) + adjEnd).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = norm,
                        pos = "adv",
                        shortGloss = b.shortGloss,
                        senses = listOf("manner/state adverb from ${b.lemma} (${b.shortGloss})"),
                        cards = enrichCards(cardsForIds("uk:pos:adv"), norm, "adv"),
                        reading = translitUk(raw),
                        subpos = "-о adv",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(1), b.shortGloss, "adj"),
                                MorphemePiece("о", "adv.", "suffix"),
                            ),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Derived Ukrainian adverb (-о) from adjective ${b.lemma}."
                            ),
                    )
                )
            }
        }
        if (depth < 2 && norm.startsWith("най") && norm.length >= 6) {
            val subHit = analyzeWord(raw.substring(3), isSentStart = false, depth = depth + 1)
            if (subHit != null && subHit.pos in setOf("adj", "adv")) {
                return subHit.copy(
                    surface = raw,
                    shortGloss = ("most " + subHit.shortGloss).take(18),
                    morphemes =
                        listOf(MorphemePiece("най", "most (sup.)", "prefix")) + subHit.morphemes,
                )
            }
        }
        return null
    }

    private fun trySuffixFallbacks(raw: String, norm: String): UniversalEntry? {
        for ((aend, cidA, lbl) in CASE_SUFFIXES_UK) {
            if (!norm.endsWith(aend) || norm.length - aend.length < 2) continue
            val st = norm.dropLast(aend.length)
            for (nomEnd in listOf("ий", "ій", "а", "я", "о", "")) {
                val b =
                    ukLex(st + nomEnd).firstOrNull { it.pos in setOf("adj", "noun", "propn") }
                        ?: continue
                return buildCaseFallback(
                    raw,
                    norm,
                    b,
                    cidA,
                    lbl,
                    "Declined form ($lbl) of ${b.lemma}.",
                )
            }
        }
        for (row in VERB_FALLBACK_UK) {
            val vend = row[0]
            if (!norm.endsWith(vend) || norm.length - vend.length < 2) continue
            val b =
                ukLex(norm.dropLast(vend.length) + row[1]).firstOrNull { it.pos == "verb" }
                    ?: continue
            val vlbl = row[3]
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cards = enrichCards(cardsForIds(row[2]), norm, "verb"),
                    reading = translitUk(raw),
                    subpos = vlbl,
                    morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} ($vlbl)", "verb")),
                    features = mapOf("tense" to if ("past" in vlbl) "past" else "pres"),
                    meta = V2NotesConcepts(extraNote = "Conjugated form ($vlbl) of ${b.lemma}."),
                )
            )
        }
        for ((nend, nreps, cidLbl) in NOUN_FALLBACK_UK) {
            if (!norm.endsWith(nend)) continue
            for (rep in nreps) {
                val b =
                    ukLex(norm.dropLast(1) + rep).firstOrNull { it.pos in setOf("noun", "propn") }
                        ?: continue
                return buildCaseFallback(
                    raw,
                    norm,
                    b,
                    cidLbl.first,
                    cidLbl.second,
                    "Case form (${cidLbl.second}) of ${b.lemma}.",
                )
            }
        }
        return null
    }

    private fun buildCaseFallback(
        raw: String,
        norm: String,
        b: GrammarLexRow,
        cid: String,
        lbl: String,
        note: String,
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCards(cardsForIds(cid), norm, b.pos),
                reading = translitUk(raw),
                subpos = lbl,
                morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} ($lbl)", b.pos)),
                features = mapOf("case" to cid.substringAfterLast(':').lowercase(Locale.ROOT)),
                meta =
                    V2NotesConcepts(
                        extraNote = note,
                        extraConcepts = listOf("uk:seven_cases_vocative"),
                    ),
            )
        )

    companion object {
        private val END_PUNCTS = setOf(".", "!", "?", "«", "\"")
        private val EUPHONY_WORDS = setOf("у", "в", "і", "й", "та", "з", "із", "зі")
    }
}
