package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.CsGrammarRules.ADJ_SUFFIXES_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.BYT_FORMS_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.CLOSED_EXACT_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.CsGrammarRules.NOUN_CASE_FALLBACKS_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.OBECNA_MAP_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.CsGrammarRules.TOKEN_RE_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.VOCATIVE_HINTS_CS
import co.fallsoft.vipi.immersion.CsGrammarRules.WACKERNAGEL_SLOT
import co.fallsoft.vipi.immersion.CsGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.CsGrammarRules.foldCs
import co.fallsoft.vipi.immersion.CsGrammarRules.humanCsFeats
import java.io.File
import java.util.Locale

/** Offline Czech (`cs`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class CsGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("cs", dbFile))

    private fun csLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 600, useColloquialOrder = true)

    private fun csInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_CS) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        isAsciiDigits(v) -> "num_tok"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val wordIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2w = HashMap<Int, Int>(wordIdxs.size)
        for ((ord, pi) in wordIdxs.withIndex()) p2w[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "cs:pos:propn_num")
                else -> {
                    val wi = p2w[pi] ?: 0
                    val nextRaw =
                        if (wi + 1 < wordIdxs.size) rawPieces[wordIdxs[wi + 1]].raw else ""
                    val rm = support.regMarkers[foldCs(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw, nextRaw, depth = 0)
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
        val joined = wToks.joinToString(" ") { foldCs(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(wToks)
        val hasFormalVy = wToks.any { it.raw.lowercase(Locale.ROOT) in FORMAL_VY_FORMS }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasFormalVy -> "formal_vy"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        low: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (!seen.add(cid)) return
            if (front) out.add(0, card) else out += card
        }
        when {
            low in WACK_FRONT_CLITICS -> push("cs:clitic:wackernagel", front = true)
            (low == "se" || low == "si") && pos == "pron" -> push("cs:clitic:se_si", front = true)
            low in setOf("ty", "vy", "vás", "vám", "vámi") -> push("cs:reg:ty_vy")
            low in NEG_FRONT_FORMS -> push("cs:neg:ne_prefix", front = true)
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "prep" -> push("cs:prep:case")
            pos in setOf("conj", "conj_sub") -> push("cs:conj:core")
            pos == "pron" -> push("cs:pron:core")
            pos == "det" -> push("cs:det:core")
            pos == "adj" -> push("cs:pos:adj")
            pos in setOf("adv", "part", "intj") -> push("cs:pos:adv")
            pos in setOf("propn", "num") -> push("cs:pos:propn_num")
            pos in setOf("verb", "aux") ->
                push(
                    if (low.endsWith("t") || low.endsWith("ct")) "cs:form:NFIN" else "cs:tense:PRS"
                )
            else -> {
                push("cs:pos:noun")
                push("cs:case:NOM")
            }
        }
        return out
    }

    private fun tryNeNegation(raw: String, low: String, norm: String): UniversalEntry? {
        if (!low.startsWith("ne") || low.length < 5) return null
        val stemLow = low.substring(2)
        val stemNorm = norm.substring(2)
        if (stemLow in JIT_NEG_STEMS) {
            val fut = stemLow.startsWith("p")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "jít",
                    pos = "verb",
                    shortGloss = "not go",
                    senses = listOf("negated form of jít (‘to go’) — ne- + $stemLow"),
                    cards =
                        cardsForIds(
                            "cs:neg:ne_prefix",
                            if (fut) "cs:tense:FUT" else "cs:tense:PRS",
                        ),
                    subpos = if (fut) "fut neg" else "pres neg",
                    morphemes =
                        listOf(
                            MorphemePiece("ne", "not", "prefix"),
                            MorphemePiece(raw.substring(2), "go", "verb"),
                        ),
                    features = mapOf("neg" to "yes", "tense" to if (fut) "fut" else "pres"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Prefixed verb negation ne- + $stemLow (from jít).",
                            extraConcepts = listOf("cs:ne_negation"),
                        ),
                )
            )
        }
        val infl = csInfl(stemNorm).filter { it.pos == "verb" }
        val exactInfl =
            infl.firstOrNull { it.surf.lowercase(Locale.ROOT) == stemLow } ?: infl.firstOrNull()
        if (exactInfl != null) {
            val lemLex = csLex(foldCs(exactInfl.lemma))
            val base = lemLex.firstOrNull { it.pos == "verb" } ?: lemLex.firstOrNull()
            val asp = if (base != null) extractJsonField(base.extraJson, "asp") else ""
            val fr = humanCsFeats(exactInfl.features, asp)
            val fDict = LinkedHashMap(fr.features)
            fDict["neg"] = "yes"
            val cids = listOf("cs:neg:ne_prefix") + fr.cardIds.filter { it != "cs:neg:ne_prefix" }
            val glossBase = base?.shortGloss ?: exactInfl.lemma
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = exactInfl.lemma,
                    pos = "verb",
                    shortGloss = "not $glossBase".take(18),
                    senses =
                        listOf(
                            "negated ${exactInfl.lemma} ($glossBase) — prefix ne- + ${exactInfl.surf}"
                        ),
                    cards = cardsForIds(cids),
                    subpos = "${fr.label} neg".trim(),
                    morphemes =
                        listOf(
                            MorphemePiece(raw.take(2), "not", "prefix"),
                            MorphemePiece(raw.substring(2), glossBase, "verb"),
                        ),
                    features = fDict,
                    meta =
                        V2NotesConcepts(
                            usageNotes = base?.usageNotes.orEmpty(),
                            extraNote =
                                "Czech verb negation prefix ne- attached to ${exactInfl.lemma}.",
                            extraConcepts = listOf("cs:ne_negation"),
                        ),
                )
            )
        }
        val b = csLex(stemNorm).firstOrNull { it.pos == "verb" } ?: return null
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = "not ${b.shortGloss}".take(18),
                senses = listOf("negated ${b.lemma} (${b.shortGloss}) — prefix ne-"),
                cards = cardsForIds("cs:neg:ne_prefix"),
                subpos = "neg",
                morphemes =
                    listOf(
                        MorphemePiece(raw.take(2), "not", "prefix"),
                        MorphemePiece(raw.substring(2), b.shortGloss, "verb"),
                    ),
                features = mapOf("neg" to "yes"),
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "Czech verb negation prefix ne- attached to ${b.lemma}.",
                        extraConcepts = listOf("cs:ne_negation"),
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, nextRaw: String, depth: Int): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldCs(raw)
        val nextLow = nextRaw.lowercase(Locale.ROOT)

        analyzeClosedAndSpecial(raw, low, nextLow)?.let {
            return it
        }
        if (low.startsWith("ne") && low.length >= 5 && low !in NE_NON_VERB_EXCEPTIONS) {
            if (low in NEMIT_FORMS) {
                tryNeNegation(raw, low, norm)?.let {
                    return it
                }
            } else if (
                csLex(norm).none {
                    it.pos in NON_VERB_POS &&
                        it.surf.lowercase(Locale.ROOT) == low &&
                        it.freqRank < 15000
                }
            ) {
                tryNeNegation(raw, low, norm)?.let {
                    return it
                }
            }
        }
        analyzeLexOrInfl(raw, low, norm)?.let {
            return it
        }
        tryNeNegation(raw, low, norm)?.let {
            return it
        }
        tryPrefixAndFallback(raw, low, norm, depth)?.let {
            return it
        }

        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("cs:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeClosedAndSpecial(
        raw: String,
        low: String,
        nextLow: String,
    ): UniversalEntry? {
        if (low == "se") return analyzeSe(raw, nextLow)
        BYT_FORMS_CS[low]?.let { b ->
            val cids = mutableListOf<String>()
            if (b.features["neg"] != null) cids += "cs:neg:ne_prefix"
            cids +=
                when {
                    b.features["mood"] == "cond" -> "cs:mood:COND"
                    b.features["tense"] == "past" -> "cs:tense:PST"
                    b.features["tense"] == "fut" -> "cs:tense:FUT"
                    b.features["form"] == "inf" -> "cs:form:NFIN"
                    else -> "cs:tense:PRS"
                }
            val unote = firstUsageNote(csLex("byt"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "být",
                    pos = b.pos,
                    shortGloss = b.gloss,
                    senses = listOf("být (‘to be’) — ${b.subpos}"),
                    cards = enrichCards(cardsForIds(cids), low, b.pos),
                    subpos = b.subpos,
                    morphemes = listOf(MorphemePiece(raw, b.gloss, b.pos)),
                    features = b.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = "verb",
                            extraConcepts =
                                if (low in WACKERNAGEL_SLOT) listOf("cs:wackernagel_clitics")
                                else emptyList(),
                        ),
                )
            )
        }
        OBECNA_MAP_CS[low]?.let { (stdLem, onote) ->
            val base = csLex(foldCs(stdLem)).firstOrNull()
            val posO = base?.pos ?: "adj"
            val short = base?.shortGloss ?: stdLem
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = stdLem,
                    pos = posO,
                    shortGloss = short,
                    senses =
                        listOf(
                            "colloquial obecná čeština form of $stdLem (${base?.shortGloss.orEmpty()})"
                        ),
                    cards = enrichCards(cardsForIds("cs:reg:obecna"), low, posO),
                    subpos = "obecná čeština",
                    morphemes = listOf(MorphemePiece(raw, short, posO)),
                    features = mapOf("register" to "colloquial"),
                    meta =
                        V2NotesConcepts(
                            extraNote = onote,
                            extraConcepts = listOf("cs:obecna_cestina_ty_vy"),
                        ),
                )
            )
        }
        VOCATIVE_HINTS_CS[low]?.let { (vlem, vgl) ->
            val vpos = if (vlem.isNotEmpty() && vlem[0].isUpperCase()) "propn" else "noun"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = vlem,
                    pos = vpos,
                    shortGloss = "$vgl (voc.)",
                    senses = listOf("vocative (5th case — direct address) of $vlem ($vgl)"),
                    cards = cardsForIds("cs:case:VOC"),
                    subpos = "voc sg",
                    morphemes = listOf(MorphemePiece(raw, "$vgl (voc.)", vpos)),
                    features = mapOf("case" to "voc", "num" to "sg"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Vocative direct-address form of $vlem.",
                            extraConcepts = listOf("cs:seven_cases_vocative", "core:vocative"),
                        ),
                )
            )
        }
        CLOSED_EXACT_CS[low]?.let { cl ->
            val unote = firstUsageNote(csLex(foldCs(cl.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = cl.lemma,
                    pos = cl.pos,
                    shortGloss = cl.gloss,
                    senses = listOf("${cl.gloss} (${cl.lemma})"),
                    cards = enrichCards(emptyList(), low, cl.pos),
                    subpos = cl.subpos,
                    morphemes = listOf(MorphemePiece(raw, cl.gloss, cl.pos)),
                    features =
                        if (cl.subpos.isNotEmpty()) mapOf("role" to cl.subpos) else emptyMap(),
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            )
        }
        return null
    }

    private fun analyzeSe(raw: String, nextLow: String): UniversalEntry {
        val isPrep =
            nextLow in setOf("mnou", "sebou", "všemi", "svým", "svou", "svými") ||
                (nextLow.isNotEmpty() &&
                    nextLow[0] in "szšž" &&
                    listOf("em", "ou", "mi", "ím", "ým").any { nextLow.endsWith(it) })
        if (isPrep) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "s",
                    pos = "prep",
                    shortGloss = "with (+ins)",
                    senses =
                        listOf(
                            "vocalized form of preposition s (‘with’) before s/z/š/ž or consonant clusters"
                        ),
                    cards = cardsForIds("cs:prep:case"),
                    subpos = "+ins",
                    morphemes = listOf(MorphemePiece(raw, "with", "prep")),
                    features = mapOf("case" to "ins"),
                    meta = V2NotesConcepts(extraConcepts = listOf("cs:seven_cases_vocative")),
                )
            )
        }
        val unote = firstUsageNote(csLex("se"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "se",
                pos = "pron",
                shortGloss = "self (refl.)",
                senses =
                    listOf("accusative reflexive / impersonal clitic locked in Wackernagel slot 2"),
                cards = cardsForIds("cs:clitic:se_si"),
                subpos = "refl clitic",
                morphemes = listOf(MorphemePiece(raw, "self", "clitic")),
                features = mapOf("refl" to "yes"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("cs:wackernagel_clitics"),
                    ),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, low: String, norm: String): UniversalEntry? {
        val isVn = low.endsWith("ní") || low.endsWith("tí")
        val bestLex =
            csLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if (isVn && it.pos == "noun") 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val bestInfl = pickBestCsInfl(low, norm, isVn)
        if (bestInfl != null && shouldUseCsInfl(low, norm, isVn, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (
            bestLex != null && (bestLex.surf.lowercase(Locale.ROOT) == low || !low.startsWith("ne"))
        ) {
            return buildLexEntry(raw, low, bestLex, bestInfl)
        }
        return null
    }

    private fun pickBestCsInfl(low: String, norm: String, isVn: Boolean): GrammarInflRow? =
        csInfl(norm)
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    { if (isVn && it.pos == "noun") 0 else 1 },
                    { if (it.pos == "verb") 0 else 1 },
                    {
                        if (
                            "NOM" in it.features ||
                                "ACC" in it.features ||
                                "PRS" in it.features ||
                                "PST" in it.features ||
                                "NFIN" in it.features
                        )
                            0
                        else 1
                    },
                )
            )
            .firstOrNull()

    private fun shouldUseCsInfl(
        low: String,
        norm: String,
        isVn: Boolean,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        if (bestInfl.surf.lowercase(Locale.ROOT) != low && norm != low) return false
        if (bestLex == null) return true
        val lexSurfLow = bestLex.surf.lowercase(Locale.ROOT)
        if (bestLex.pos == "noun" && isVn && lexSurfLow == low) return false
        if (norm != low && lexSurfLow != low) return true
        if (
            bestInfl.pos == "verb" &&
                bestLex.pos !in setOf("prep", "conj", "det", "pron", "adv", "part", "intj")
        )
            return true
        return bestInfl.surf.lowercase(Locale.ROOT) != bestInfl.lemma.lowercase(Locale.ROOT) &&
            bestLex.pos !in setOf("prep", "conj", "det", "pron", "adv", "part")
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = csLex(foldCs(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val asp = if (base != null) extractJsonField(base.extraJson, "asp") else ""
        val fr = humanCsFeats(row.features, asp)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC =
            if (fr.features["case"] != null) listOf("cs:seven_cases_vocative")
            else if (asp.isNotEmpty()) listOf("cs:aspect_pairs") else emptyList()
        val reading =
            if (base != null && row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT))
                base.reading
            else ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), low, row.pos),
                reading = reading,
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            row.pos,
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
        low: String,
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
            support.cards[if (asp == "pfv") "cs:asp:PFV" else "cs:asp:IPFV"]?.let { cards += it }
        }
        if (row.pos == "verb" && bestInfl != null && bestInfl.surf.lowercase(Locale.ROOT) == low) {
            val fr = humanCsFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            cards = cardsForIds(fr.cardIds).toMutableList()
            fLbl = fr.label
        }
        val extraC =
            if (row.pos == "noun") listOf("cs:seven_cases_vocative")
            else if (asp.isNotEmpty()) listOf("cs:aspect_pairs") else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCards(cards, low, row.pos),
                reading = row.reading,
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

    private fun tryPrefixAndFallback(
        raw: String,
        low: String,
        norm: String,
        depth: Int,
    ): UniversalEntry? {
        if (depth < 2 && low.startsWith("nej") && low.length >= 6) {
            val sub = analyzeWord(raw.substring(3), "", depth = depth + 1)
            if (sub != null && (sub.pos == "adj" || sub.pos == "adv")) {
                return sub.copy(
                    surface = raw,
                    subpos = "superlative (${sub.subpos})".trim(),
                    morphemes =
                        listOf(MorphemePiece(raw.take(3), "most (sprl.)", "prefix")) +
                            sub.morphemes,
                    features = sub.features + ("deg" to "sprl"),
                    extraNote = "Czech superlative prefix nej- on ${sub.lemma}.",
                )
            }
        }
        if (low.length >= 6 && VN_ENDINGS.any { low.endsWith(it) }) {
            val stVn = foldCs(VN_STRIP_RE.replace(low, ""))
            for (vend in listOf("at", "ovat", "it", "et")) {
                val b = csLex(stVn + vend).firstOrNull { it.pos == "verb" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = VN_CASE_TAIL_RE.replace(low, ""),
                        pos = "noun",
                        shortGloss = "${b.shortGloss} (-ing)".take(18),
                        senses = listOf("verbal noun from ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("cs:pos:noun"),
                        subpos = "verbal noun (n.)",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(3), b.shortGloss, "verb"),
                                MorphemePiece(raw.takeLast(3), "-ing (n.)", "suffix"),
                            ),
                        features = mapOf("gen" to "n"),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Neuter verbal noun derived from ${b.lemma}.",
                                extraConcepts = listOf("cs:seven_cases_vocative"),
                            ),
                    )
                )
            }
        }
        if (norm.length >= 4) return tryProductiveSuffixes(raw, low)
        return null
    }

    private fun tryProductiveSuffixes(raw: String, low: String): UniversalEntry? {
        for ((aend, lbl, caseC) in ADJ_SUFFIXES_CS) {
            if (!low.endsWith(aend) || low.length - aend.length < 3) continue
            val ast = foldCs(low.dropLast(aend.length))
            for (nomE in listOf("y", "i")) {
                val b = csLex(ast + nomE).firstOrNull { it.pos == "adj" } ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "adj",
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = enrichCards(cardsForIds(caseC), low, "adj"),
                        subpos = lbl,
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(aend.length), b.shortGloss, "adj"),
                                MorphemePiece(raw.takeLast(aend.length), lbl, "suffix"),
                            ),
                        features = mapOf("role" to lbl),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Inflected adjective form of ${b.lemma} ($lbl).",
                                extraConcepts = listOf("cs:seven_cases_vocative"),
                            ),
                    )
                )
            }
        }
        for (oend in listOf("ujou", "ujeme", "ujete", "uješ", "uju", "uje")) {
            if (!low.endsWith(oend) || low.length - oend.length < 2) continue
            val b =
                csLex(foldCs(low.dropLast(oend.length)) + "ovat").firstOrNull { it.pos == "verb" }
                    ?: continue
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cards = cardsForIds("cs:tense:PRS"),
                    subpos = "pres",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(oend.length), b.shortGloss, "verb"),
                            MorphemePiece(raw.takeLast(oend.length), "pres.", "suffix"),
                        ),
                    features = mapOf("tense" to "pres"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Present tense of ${b.lemma} (-ovat class).",
                            extraConcepts = listOf("cs:aspect_pairs"),
                        ),
                )
            )
        }
        for (rule in NOUN_CASE_FALLBACKS_CS) {
            if (!low.endsWith(rule.suffix) || low.length - rule.suffix.length < 2) continue
            val st = foldCs(low.dropLast(rule.suffix.length))
            for (rep in rule.reps) {
                val b =
                    csLex(st + rep).firstOrNull { it.pos == "noun" || it.pos == "propn" }
                        ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds(rule.cardId),
                        subpos = rule.label,
                        morphemes =
                            listOf(MorphemePiece(raw, "${b.shortGloss} (${rule.label})", b.pos)),
                        features = mapOf("case" to rule.label),
                        meta =
                            V2NotesConcepts(
                                extraNote = "Case form of ${b.lemma} (${rule.label}).",
                                extraConcepts = listOf("cs:seven_cases_vocative"),
                            ),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val VN_ENDINGS = listOf("ání", "ení", "ění", "áním", "ením", "áních", "eních")
        private val VN_STRIP_RE = Regex("""(áních|eních|áním|ením|ání|ení|ění)$""")
        private val VN_CASE_TAIL_RE = Regex("""(m|ch)$""")
        private val WACK_FRONT_CLITICS =
            setOf("jsem", "jsi", "jsme", "jste", "bych", "bys", "by", "bychom", "byste")
        private val NEG_FRONT_FORMS =
            setOf(
                "ne",
                "není",
                "nejsem",
                "nejsi",
                "nejsme",
                "nejste",
                "nejsou",
                "nebyl",
                "nebyla",
                "nebylo",
                "nebyli",
                "nebudu",
                "nebude",
            )
        private val JIT_NEG_STEMS =
            setOf(
                "jdu",
                "jdeš",
                "jde",
                "jdeme",
                "jdete",
                "jdou",
                "půjdu",
                "půjde",
                "půjdeš",
                "půjdeme",
            )
        private val NE_NON_VERB_EXCEPTIONS =
            setOf(
                "nebo",
                "než",
                "něco",
                "někdo",
                "nejlépe",
                "nejvíc",
                "nejvíce",
                "největší",
                "největším",
                "nejlepší",
                "nejlepších",
                "neděle",
                "nemoc",
                "nemocnice",
                "německý",
                "německo",
            )
        private val NEMIT_FORMS =
            setOf(
                "nemám",
                "nemáš",
                "nemá",
                "nemáme",
                "nemáte",
                "nemají",
                "neměl",
                "neměla",
                "nemělo",
                "neměli",
            )
        private val NON_VERB_POS = setOf("noun", "adj", "adv", "prep", "conj", "pron", "det")
        private val FORMAL_VY_FORMS = setOf("vy", "vás", "vám", "vámi", "jste", "máte", "byste")
    }
}
