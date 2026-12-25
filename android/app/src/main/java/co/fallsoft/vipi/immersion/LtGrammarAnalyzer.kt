package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.LtGrammarRules.CLOSED_LT
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_ASPECT_PREFIXES
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_DIMINUTIVES
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_NEG_CLOSED
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_NOUN_ENDINGS
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_REFL_TAIL_RULES
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_VERBAL_PREFIXES
import co.fallsoft.vipi.immersion.LtGrammarRules.LT_VERB_ENDINGS
import co.fallsoft.vipi.immersion.LtGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.LtGrammarRules.SENT_END_PUNCTS
import co.fallsoft.vipi.immersion.LtGrammarRules.TOKEN_RE_LT
import co.fallsoft.vipi.immersion.LtGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.LtGrammarRules.foldLt
import co.fallsoft.vipi.immersion.LtGrammarRules.humanLtFeats
import java.io.File

/**
 * Offline Lithuanian (`lt`) 7-case, participle, `ne-/nebe-` negation, and mobile reflexive `-s(i)-`
 * grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
 */
internal class LtGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("lt", dbFile))

    private fun ltLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun ltInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_LT) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
                        v.any(Char::isLetter) -> "word"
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "lt:pos:adj_adv_num")
                else -> {
                    val norm = foldLt(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val sentStart = isSentenceStart(tokens, SENT_END_PUNCTS)
                    val prevWn =
                        tokens.lastOrNull { it.kind == "word" }?.raw?.let(::foldLt).orEmpty()
                    val prim = analyzeWord(piece.raw, prevNorm = prevWn, isSentStart = sentStart)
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

        val folded = foldLt(text)
        val phrases =
            support.phrases
                .filter { it.pattern.isNotEmpty() && it.pattern in folded }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = POS_FALLBACK_CARDS[pos] ?: "lt:pos:noun_dim"
        return support.cards[cid]?.let(::listOf) ?: support.cards.values.take(1)
    }

    private fun prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cardIds: List<String>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val cleanSenses = senses.filter(String::isNotEmpty).take(3).ifEmpty { listOf(shortGloss) }
        val cards = enrichCards(cardsForIds(cardIds), pos)
        val paradigm = if (pos == "verb" || pos == "aux") mapOf("dict" to lemma) else emptyMap()
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = cleanSenses,
                cards = cards,
                reading = reading,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = paradigm,
                meta = meta.copy(extraNote = meta.extraNote.ifEmpty { meta.usageNotes }),
            )
        )
    }

    private fun lookupCoreLt(
        raw: String,
        norm: String,
        prevNorm: String = "",
        isSentStart: Boolean = false,
    ): UniversalEntry? {
        if (norm == "ar" && !isSentStart) {
            return prim(
                surface = raw,
                lemma = "ar",
                pos = "conj",
                shortGloss = "or / whether",
                senses = listOf("choice conjunction 'or / whether'"),
                cardIds = listOf("lt:pos:conj_q"),
                meta = V2NotesConcepts(usageNotes = firstUsageNote(ltLex("ar"))),
            )
        }
        CLOSED_LT[norm]?.let { cl ->
            val un = firstUsageNote(ltLex(cl.lemma)).ifEmpty { firstUsageNote(ltLex(norm)) }
            val fd = if (norm in LT_NEG_CLOSED) mapOf("neg" to "yes") else emptyMap()
            return prim(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.gloss,
                senses = listOf(cl.gloss),
                cardIds = listOf(cl.cardId),
                features = fd,
                meta = V2NotesConcepts(usageNotes = un),
            )
        }
        val lex = ltLex(norm)
        val infl = ltInfl(norm)
        if (lex.isNotEmpty() && (infl.isEmpty() || lex[0].freqRank <= 12000)) {
            val b = lex[0]
            val cids =
                if (b.pos == "verb" && (norm.endsWith("tis") || "si" in norm.take(5)))
                    listOf("lt:v:refl_si")
                else emptyList()
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = cids,
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        if (infl.isNotEmpty()) return buildInflEntry(raw, norm, prevNorm, infl)
        if (lex.isNotEmpty()) {
            val b = lex[0]
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        return null
    }

    private fun buildInflEntry(
        raw: String,
        norm: String,
        prevNorm: String,
        infl: List<GrammarInflRow>,
    ): UniversalEntry {
        val allFeats = infl.joinToString(" ") { it.features }
        val hasVocOrLoc = "VOC" in allFeats || "LOC" in allFeats
        val best =
            infl.minWith(
                compareBy(
                    { r ->
                        if (prevNorm == "su") 0
                        else if ("INS" in r.features && hasVocOrLoc) 2 else 0
                    },
                    { r -> if (r.pos == "verb") 0 else 1 },
                    { r -> ltLex(foldLt(r.lemma)).minOfOrNull { it.freqRank } ?: 999999 },
                    { r -> r.lemma.length },
                )
            )
        val lemRows = ltLex(foldLt(best.lemma))
        val base = lemRows.firstOrNull { it.pos == best.pos } ?: lemRows.firstOrNull()
        val fr = humanLtFeats(best.features)
        val fd = LinkedHashMap(fr.features)
        val fcids = fr.cardIds.toMutableList()
        if (
            best.pos == "verb" && (best.lemma.endsWith("tis") || "si" in foldLt(best.lemma).take(5))
        ) {
            fd["refl"] = "yes"
            fcids += "lt:v:refl_si"
        }
        val short = base?.shortGloss ?: best.lemma
        val senses = base?.let { splitSenses(it.senses) } ?: listOf(best.lemma)
        val reading = if (base != null && foldLt(base.surf) == norm) base.reading else ""
        val morphGloss = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        return prim(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = senses,
            cardIds = fcids,
            reading = reading,
            subpos = fr.label,
            morphemes = listOf(MorphemePiece(raw, morphGloss, best.pos)),
            features = fd,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts = if ("case" in fd) listOf("lt:cases_7") else emptyList(),
                ),
        )
    }

    private fun peelMobileReflAndNegLt(raw: String, norm: String): UniversalEntry? =
        peelNegReflLt(raw, norm)
            ?: peelNegLt(raw, norm)
            ?: peelPrefixedReflLt(raw, norm)
            ?: peelTailReflLt(raw, norm)

    private fun peelNegReflLt(raw: String, norm: String): UniversalEntry? {
        for (negP in NEG_REFL_PREFIXES) {
            if (!norm.startsWith(negP) || norm.length <= negP.length + 2) continue
            val stemBody = norm.substring(negP.length)
            val bhit =
                lookupCoreLt(stemBody, stemBody)
                    ?: peelVerbLt(stemBody, stemBody)
                    ?: peelAspectPrefixLt(stemBody, stemBody)
            if (bhit == null || (bhit.pos != "verb" && bhit.pos != "aux")) continue
            val vlem = bhit.lemma
            val reflLem =
                if (vlem.endsWith("ti") && ltLex(vlem + "s").isNotEmpty()) vlem + "s" else vlem
            val negPart = if (negP == "nebesi") "nebe" else "ne"
            val negGl = if (negPart == "nebe") "no longer" else "not"
            val morphs =
                listOf(
                    MorphemePiece(negPart, negGl, "prefix"),
                    MorphemePiece("si", "oneself (refl.)", "refl"),
                ) + bhit.morphemes
            val cids = listOf("lt:v:neg_ne", "lt:v:refl_si") + bhit.cards.map { it.cardId }
            return prim(
                surface = raw,
                lemma = reflLem,
                pos = "verb",
                shortGloss = "not ${bhit.shortGloss}".take(22),
                senses = bhit.senses,
                cardIds = cids,
                subpos = "neg refl. ${bhit.subpos}".trim(),
                morphemes = morphs,
                features = bhit.features + mapOf("neg" to "yes", "refl" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote = "$negPart- + mobile reflexive -si- + $reflLem",
                        extraConcepts = listOf("lt:prefix_negation_ne", "lt:reflexive_si"),
                    ),
            )
        }
        return null
    }

    private fun peelNegLt(raw: String, norm: String): UniversalEntry? {
        for ((negP, negGl) in NEG_PREFIXES) {
            if (!norm.startsWith(negP) || norm.length <= negP.length + 2) continue
            val rest = norm.substring(negP.length)
            val bhit =
                lookupCoreLt(rest, rest)
                    ?: peelVerbLt(rest, rest)
                    ?: peelAspectPrefixLt(rest, rest)
                    ?: peelNominalLt(rest, rest)
            if (bhit == null || bhit.pos !in NEGABLE_POS) continue
            val morphs = listOf(MorphemePiece(negP, negGl, "prefix")) + bhit.morphemes
            val cids = listOf("lt:v:neg_ne") + bhit.cards.map { it.cardId }
            return prim(
                surface = raw,
                lemma = bhit.lemma,
                pos = bhit.pos,
                shortGloss = "$negGl ${bhit.shortGloss}".take(22),
                senses = bhit.senses,
                cardIds = cids,
                subpos = "neg ${bhit.subpos}".trim(),
                morphemes = morphs,
                features = bhit.features + ("neg" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Attached $negP- negation on ${bhit.lemma} (shifts direct objects to genitive!).",
                        extraConcepts = listOf("lt:prefix_negation_ne", "core:negation"),
                    ),
            )
        }
        return null
    }

    private fun peelPrefixedReflLt(raw: String, norm: String): UniversalEntry? {
        for (pfx in LT_VERBAL_PREFIXES) {
            val tag = pfx + "si"
            if (!norm.startsWith(tag) || norm.length <= tag.length + 2) continue
            val nonReflForm = pfx + norm.substring(tag.length)
            val bhit =
                lookupCoreLt(nonReflForm, nonReflForm)
                    ?: peelVerbLt(nonReflForm, nonReflForm)
                    ?: peelAspectPrefixLt(nonReflForm, nonReflForm)
            if (bhit == null || bhit.pos != "verb" || !bhit.lemma.startsWith(pfx)) continue
            val reflLem = pfx + "si" + bhit.lemma.substring(pfx.length)
            val rlRows = ltLex(foldLt(reflLem))
            val short = rlRows.firstOrNull()?.shortGloss ?: bhit.shortGloss
            val senses = rlRows.firstOrNull()?.let { splitSenses(it.senses) } ?: bhit.senses
            val morphs =
                listOf(
                    MorphemePiece(pfx, "prefix", "prefix"),
                    MorphemePiece("si", "refl.", "refl"),
                    MorphemePiece(norm.substring(tag.length), short, "stem"),
                )
            val cids = listOf("lt:v:refl_si") + bhit.cards.map { it.cardId }
            return prim(
                surface = raw,
                lemma = reflLem,
                pos = "verb",
                shortGloss = short,
                senses = senses,
                cardIds = cids,
                subpos = "refl. ${bhit.subpos}".trim(),
                morphemes = morphs,
                features = bhit.features + ("refl" to "yes"),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Mobile reflexive -si- slotted between prefix $pfx- and root ($reflLem).",
                        extraConcepts = listOf("lt:reflexive_si"),
                    ),
            )
        }
        return null
    }

    private fun peelTailReflLt(raw: String, norm: String): UniversalEntry? {
        for (rule in LT_REFL_TAIL_RULES) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val rstem = norm.dropLast(rule.suffix.length)
            for (dend in rule.directEnds) {
                val rb = ltLex(rstem + dend).firstOrNull { it.pos == "verb" } ?: continue
                return prim(
                    surface = raw,
                    lemma = rb.lemma,
                    pos = "verb",
                    shortGloss = rb.shortGloss,
                    senses = splitSenses(rb.senses),
                    cardIds = listOf("lt:v:refl_si", "lt:v:pres_past"),
                    subpos = "refl.",
                    morphemes =
                        listOf(
                            MorphemePiece(rstem, rb.shortGloss, "stem"),
                            MorphemePiece(rule.suffix, "refl.", "refl"),
                        ),
                    features = mapOf("refl" to "yes"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = rb.usageNotes,
                            extraNote = "Word-final reflexive on unprefixed verb (${rb.lemma}).",
                            extraConcepts = listOf("lt:reflexive_si"),
                        ),
                )
            }
            val nonRefl = rstem + rule.restoreV
            val bhit = lookupCoreLt(nonRefl, nonRefl) ?: peelVerbLt(nonRefl, nonRefl)
            if (bhit != null && bhit.pos == "verb") {
                val reflLem = if (bhit.lemma.endsWith("ti")) bhit.lemma + "s" else bhit.lemma
                val rlRows = ltLex(foldLt(reflLem))
                val short = rlRows.firstOrNull()?.shortGloss ?: bhit.shortGloss
                val senses = rlRows.firstOrNull()?.let { splitSenses(it.senses) } ?: bhit.senses
                val cids = listOf("lt:v:refl_si") + bhit.cards.map { it.cardId }
                return prim(
                    surface = raw,
                    lemma = reflLem,
                    pos = "verb",
                    shortGloss = short,
                    senses = senses,
                    cardIds = cids,
                    subpos = "refl. ${bhit.subpos}".trim(),
                    morphemes =
                        listOf(
                            MorphemePiece(nonRefl, short, "verb"),
                            MorphemePiece("si", "refl.", "refl"),
                        ),
                    features = bhit.features + ("refl" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Word-final reflexive on unprefixed verb ($reflLem).",
                            extraConcepts = listOf("lt:reflexive_si"),
                        ),
                )
            }
        }
        return null
    }

    private fun peelVerbLt(raw: String, norm: String): UniversalEntry? {
        for (rule in LT_VERB_ENDINGS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            val stCands = buildPalatalStemCandidates(st, rule.suffix)
            for (sc in stCands) {
                for (rEnd in rule.restores) {
                    val b = ltLex(sc + rEnd).firstOrNull { it.pos == "verb" } ?: continue
                    return prim(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cardIds = listOf(rule.cardId),
                        reading = b.reading,
                        subpos = rule.gloss,
                        morphemes =
                            listOf(
                                MorphemePiece(st, b.shortGloss, "stem"),
                                MorphemePiece(rule.suffix, rule.gloss, "suffix"),
                            ),
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote = "${b.lemma} (${rule.gloss})",
                                extraConcepts =
                                    if ("ptcp" in rule.cardId) listOf("lt:participles_evidential")
                                    else emptyList(),
                            ),
                    )
                }
            }
        }
        return null
    }

    private fun buildPalatalStemCandidates(st: String, vsuf: String): List<String> {
        val out = mutableListOf(st)
        if (vsuf in PALATAL_VERB_SUFFIXES) {
            if (st.endsWith("č")) {
                out += st.dropLast(1) + "t"
            } else if (st.endsWith("dž")) {
                out += st.dropLast(2) + "d"
                out += st.dropLast(2) + "s"
            }
        }
        return out
    }

    private fun peelAspectPrefixLt(raw: String, norm: String): UniversalEntry? {
        for (pfx in LT_ASPECT_PREFIXES) {
            if (!norm.startsWith(pfx) || norm.length - pfx.length < 4) continue
            val rest = norm.substring(pfx.length)
            val bhit = lookupCoreLt(rest, rest) ?: peelVerbLt(rest, rest)
            if (bhit == null || bhit.pos != "verb" || bhit.lemma.startsWith(pfx)) continue
            val fullLem = pfx + bhit.lemma
            val flRows = ltLex(foldLt(fullLem))
            val short = flRows.firstOrNull()?.shortGloss ?: bhit.shortGloss
            val senses = flRows.firstOrNull()?.let { splitSenses(it.senses) } ?: bhit.senses
            return prim(
                surface = raw,
                lemma = fullLem,
                pos = "verb",
                shortGloss = short,
                senses = senses,
                cardIds = bhit.cards.map { it.cardId },
                subpos = bhit.subpos,
                morphemes = listOf(MorphemePiece(pfx, "pfv. prefix", "prefix")) + bhit.morphemes,
                features = bhit.features,
                meta =
                    V2NotesConcepts(extraNote = "Prefixed verb $pfx- + ${bhit.lemma} → $fullLem."),
            )
        }
        return null
    }

    private fun peelNominalLt(raw: String, norm: String): UniversalEntry? {
        for (rule in LT_NOUN_ENDINGS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            for (rEnd in rule.restores) {
                val b = ltLex(st + rEnd).firstOrNull { it.pos in NOMINAL_POS } ?: continue
                return prim(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cardIds = listOf(rule.cardId),
                    reading = b.reading,
                    subpos = rule.caseCode,
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, b.pos),
                            MorphemePiece(rule.suffix, rule.gloss, "case"),
                        ),
                    features = mapOf("case" to rule.caseCode.substringBefore('_')),
                    meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = "${b.lemma} + -${rule.suffix} (${rule.gloss})",
                            extraConcepts = listOf("lt:cases_7"),
                        ),
                )
            }
        }
        return peelDiminutiveLt(raw, norm)
    }

    private fun peelDiminutiveLt(raw: String, norm: String): UniversalEntry? {
        for ((dim, baseEnds) in LT_DIMINUTIVES) {
            if (!norm.endsWith(dim) || norm.length - dim.length < 3) continue
            val st = norm.dropLast(dim.length)
            for (be in baseEnds) {
                val b = ltLex(st + be).firstOrNull { it.pos == "noun" } ?: continue
                val dimNom =
                    when {
                        dim.endsWith("ę") -> dim.dropLast(1) + "ė"
                        dim.endsWith("į") -> dim.dropLast(1) + "is"
                        else -> dim
                    }
                return prim(
                    surface = raw,
                    lemma = st + dimNom,
                    pos = "noun",
                    shortGloss = "dear/little ${b.shortGloss}".take(22),
                    senses = listOf("diminutive of ${b.lemma} (${b.shortGloss})"),
                    cardIds = listOf("lt:pos:noun_dim"),
                    subpos = "diminutive",
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, "noun"),
                            MorphemePiece(dim, "diminutive", "suffix"),
                        ),
                )
            }
        }
        return null
    }

    private fun analyzeWord(
        raw: String,
        prevNorm: String = "",
        isSentStart: Boolean = false,
    ): UniversalEntry? {
        val norm = foldLt(raw)
        lookupCoreLt(raw, norm, prevNorm = prevNorm, isSentStart = isSentStart)?.let {
            return it
        }
        peelMobileReflAndNegLt(raw, norm)?.let {
            return it
        }
        peelNominalLt(raw, norm)?.let {
            return it
        }
        (peelVerbLt(raw, norm) ?: peelAspectPrefixLt(raw, norm))?.let {
            return it
        }
        if (
            (norm.endsWith("iausiai") || norm.endsWith("ai") || norm.endsWith("iai")) &&
                norm.length >= 5
        ) {
            val st = if (norm.endsWith("ai")) norm.dropLast(2) else norm.dropLast(3)
            for (adjEnd in ADJ_BASE_ENDINGS) {
                val b = ltLex(st + adjEnd).firstOrNull { it.pos == "adj" } ?: continue
                return prim(
                    surface = raw,
                    lemma = norm,
                    pos = "adv",
                    shortGloss = "${b.shortGloss} (-ly)".take(22),
                    senses = listOf("adverb from ${b.lemma}"),
                    cardIds = listOf("lt:pos:adj_adv_num"),
                    subpos = "-ai",
                )
            }
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                surface = raw,
                lemma = raw,
                pos = "num",
                shortGloss = raw,
                senses = listOf("number $raw"),
                cardIds = listOf("lt:pos:adj_adv_num"),
                subpos = "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw,
                senses = listOf("proper noun ($raw)"),
                cardIds = listOf("lt:pos:noun_dim"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val POS_FALLBACK_CARDS: Map<String, String> =
            mapOf(
                "noun" to "lt:pos:noun_dim",
                "propn" to "lt:pos:noun_dim",
                "adj" to "lt:pos:adj_adv_num",
                "num" to "lt:pos:adj_adv_num",
                "verb" to "lt:v:pres_past",
                "aux" to "lt:v:pres_past",
                "pron" to "lt:pos:pron_det",
                "det" to "lt:pos:pron_det",
                "prep" to "lt:pos:prep",
                "conj" to "lt:pos:conj_q",
                "conj_sub" to "lt:pos:conj_q",
                "adv" to "lt:pos:adj_adv_num",
                "part" to "lt:pos:conj_q",
                "intj" to "lt:pos:conj_q",
            )
        private val NEG_REFL_PREFIXES = listOf("nebesi", "nesi")
        private val NEG_PREFIXES = listOf("nebe" to "no longer", "ne" to "not")
        private val NEGABLE_POS = setOf("verb", "aux", "adj", "adv")
        private val PALATAL_VERB_SUFFIXES = setOf("iau", "iu", "ia", "ė")
        private val NOMINAL_POS = setOf("noun", "propn", "adj", "pron", "num")
        private val ADJ_BASE_ENDINGS = listOf("as", "us", "is")
    }
}
