package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ElGrammarRules.ART_DEF_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.CLOSED_ACCENT_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.CONTR_SE_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.EIMAI_ECHO_FORMS_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.ELIDED_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.GREEK_LETTER_RE
import co.fallsoft.vipi.immersion.ElGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.ElGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.ElGrammarRules.WEAK_CLITIC_OBJ_EL
import co.fallsoft.vipi.immersion.ElGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.ElGrammarRules.foldEl
import co.fallsoft.vipi.immersion.ElGrammarRules.humanElFeats
import co.fallsoft.vipi.immersion.ElGrammarRules.translitEl
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Offline Modern Greek (`el`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class ElGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("el", dbFile))

    private fun elLex(norm: String): List<GrammarLexRow> = queryLexWave4(norm, closedFreqCap = 700)

    private fun elInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        isAsciiDigits(v) -> "num_tok"
                        GREEK_LETTER_RE.containsMatchIn(v) -> "word"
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
                "num_tok" ->
                    tokens +=
                        buildNumberToken(
                            piece,
                            piece.raw,
                            "el:pos:propn_num",
                            includeReading = true,
                        )
                else -> {
                    val wo = p2w[pi] ?: 0
                    val prevRaw = if (wo > 0) rawPieces[wordIdxs[wo - 1]].raw else ""
                    val nextRaw =
                        if (wo + 1 < wordIdxs.size) rawPieces[wordIdxs[wo + 1]].raw else ""
                    val rm = support.regMarkers[foldEl(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw, prevRaw, nextRaw, depth = 0)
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
        val joined = wToks.joinToString(" ") { foldEl(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(tokens, wToks)
        val lemsSeen = wToks.mapNotNull { it.primary?.lemma }.toSet()
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                "εσείς" in lemsSeen -> "formal_eseis"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun looksLikeVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val low = wordRaw.lowercase(Locale.ROOT).replace('’', '\'')
        if (low in EIMAI_ECHO_FORMS_EL || low in SHORT_VERB_HINTS) return true
        val wn = foldEl(low)
        if (elInfl(wn).any { it.pos == "verb" }) {
            val allLex = elLex(wn)
            val lex = allLex.filter { it.surf.lowercase(Locale.ROOT) == low }.ifEmpty { allLex }
            if (lex.isEmpty() || lex.take(2).any { it.pos == "verb" }) return true
        }
        return false
    }

    private fun enrichCards(base: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (base.isNotEmpty()) return base
        val cid =
            when {
                pos == "det" -> "el:art:def"
                pos == "pron" -> "el:pron:strong"
                pos == "prep" -> "el:prep:core"
                pos in setOf("conj", "conj_sub") -> "el:conj:core"
                pos == "adj" -> "el:pos:adj"
                pos in setOf("adv", "part", "intj") -> "el:pos:adv"
                pos in setOf("propn", "num") -> "el:pos:propn_num"
                pos == "aux" -> "el:aux:core"
                pos == "verb" -> "el:asp:IPFV"
                else -> ""
            }
        if (cid.isNotEmpty()) return cardsForIds(cid)
        return cardsForIds("el:pos:noun", "el:case:NOM")
    }

    private fun analyzeWord(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        depth: Int,
    ): UniversalEntry? {
        val low =
            raw.lowercase(Locale.ROOT).replace('’', '\'').replace('ʼ', '\'').replace('᾿', '\'')
        val norm = foldEl(raw)
        val prevLow = prevRaw.lowercase(Locale.ROOT).replace('’', '\'')
        val nextLow = nextRaw.lowercase(Locale.ROOT).replace('’', '\'')
        val nextIsVerb = looksLikeVerb(nextRaw)
        val afterVPart = prevLow in VERB_PARTICLES

        analyzeContrOrElided(raw, low, norm, nextIsVerb)?.let {
            return it
        }
        analyzeCliticOrArticle(raw, low, prevRaw, prevLow, nextRaw, nextIsVerb, afterVPart)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, low, nextLow)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm, prevLow, afterVPart)?.let {
            return it
        }
        tryEncliticDoubleAccent(raw, prevRaw, nextRaw, depth)?.let {
            return it
        }

        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            val tr = translitEl(raw)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = tr.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("el:pos:propn_num"),
                    reading = tr,
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, tr.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeContrOrElided(
        raw: String,
        low: String,
        norm: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        CONTR_SE_EL[norm]?.let { c ->
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "σε + ${c.art}",
                    pos = "contraction",
                    shortGloss = c.gloss.substringBefore(" ("),
                    senses = listOf("mandatory contraction of σε + ${c.art} (${c.gloss})"),
                    cards = cardsForIds("el:contr:se"),
                    reading = translitEl(raw),
                    subpos = "acc.${c.features["gen"]}.${c.features["num"]}",
                    morphemes =
                        listOf(
                            MorphemePiece("σε", "in/at/to", "prep"),
                            MorphemePiece(c.art, "the", "det"),
                        ),
                    features = c.features,
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Fused Modern Greek preposition σε + definite article ${c.art}.",
                            conceptPos = "prep",
                            extraConcepts = listOf("el:four_cases_articles", "core:clitic"),
                        ),
                )
            )
        }
        ELIDED_EL[low]?.let { orig ->
            val e =
                when {
                    low == "σ'" && !nextIsVerb ->
                        ElElidedSpec("prep", "σε", "in / to (elided σε)", "el:prep:core")
                    low == "μ'" && !nextIsVerb ->
                        ElElidedSpec("prep", "με", "with (elided με)", "el:prep:core")
                    else -> orig
                }
            val short = e.gloss.substringBefore(" (")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = e.lemma,
                    pos = e.pos,
                    shortGloss = short,
                    senses = listOf(e.gloss),
                    cards = cardsForIds(e.cardId),
                    reading = translitEl(raw),
                    subpos = "elided",
                    morphemes = listOf(MorphemePiece(raw, short, e.pos)),
                    features = mapOf("elided" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote = e.gloss,
                            extraConcepts =
                                if (e.pos == "pron") listOf("el:weak_clitics") else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeCliticOrArticle(
        raw: String,
        low: String,
        prevRaw: String,
        prevLow: String,
        nextRaw: String,
        nextIsVerb: Boolean,
        afterVPart: Boolean,
    ): UniversalEntry? {
        if (low == "με" || low == "σε") {
            val isPron =
                afterVPart || (nextIsVerb && prevLow !in setOf("από", "για", "χωρίς", "μέχρι"))
            val unote = firstUsageNote(elLex(low))
            if (isPron) {
                val wc = WEAK_CLITIC_OBJ_EL[low]!!
                val short = if (low == "με") "me" else "you"
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = wc.lemma,
                        pos = "pron",
                        shortGloss = short,
                        senses =
                            listOf("weak pre-verbal direct-object clitic pronoun (${wc.gloss})"),
                        cards = cardsForIds("el:clitic:weak"),
                        reading = translitEl(raw),
                        subpos = "obj.clitic",
                        morphemes = listOf(MorphemePiece(raw, short, "clitic")),
                        features = wc.features,
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                extraConcepts = listOf("el:weak_clitics"),
                            ),
                    )
                )
            }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = low,
                    pos = "prep",
                    shortGloss = if (low == "με") "with" else "in / at / to",
                    senses = listOf("preposition governing Accusative"),
                    cards = cardsForIds("el:prep:core"),
                    reading = translitEl(raw),
                    subpos = "+acc",
                    morphemes =
                        listOf(MorphemePiece(raw, if (low == "με") "with" else "in/at/to", "prep")),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("el:four_cases_articles"),
                        ),
                )
            )
        }
        if (low in setOf("μου", "σου", "μας", "σας")) {
            val wc = WEAK_CLITIC_OBJ_EL[low]!!
            val isPreverb = afterVPart || nextIsVerb
            val roleLbl = if (isPreverb) "ind.obj clitic" else "poss. enclitic"
            val short =
                when (low) {
                    "μου" -> if (isPreverb) "to me" else "my"
                    "σου" -> if (isPreverb) "to you" else "your"
                    "μας" -> if (isPreverb) "to us / us" else "our"
                    else -> if (isPreverb) "to you / you" else "your (pl.)"
                }
            val unote = firstUsageNote(elLex(low))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = wc.lemma,
                    pos = "pron",
                    shortGloss = short,
                    senses = listOf("weak Greek clitic pronoun ($roleLbl: ${wc.gloss})"),
                    cards = cardsForIds("el:clitic:weak"),
                    reading = translitEl(raw),
                    subpos = roleLbl,
                    morphemes = listOf(MorphemePiece(raw, short, "clitic")),
                    features = wc.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("el:weak_clitics"),
                        ),
                )
            )
        }
        return analyzeDefArtOr3pClitic(raw, low, prevRaw, prevLow, nextRaw, nextIsVerb, afterVPart)
    }

    private fun analyzeDefArtOr3pClitic(
        raw: String,
        low: String,
        prevRaw: String,
        prevLow: String,
        nextRaw: String,
        nextIsVerb: Boolean,
        afterVPart: Boolean,
    ): UniversalEntry? {
        val art = ART_DEF_EL[low] ?: return null
        var isObjClitic =
            low in WEAK_CLITIC_OBJ_EL &&
                low !in setOf("ο", "η", "οι", "των") &&
                (afterVPart ||
                    prevLow in setOf("μου", "σου", "μας", "σας") ||
                    (nextIsVerb && prevLow !in setOf("από", "για", "με", "σε", "χωρίς", "μέχρι")))
        if (!isObjClitic && low in setOf("του", "της", "τους") && prevRaw.isNotEmpty()) {
            val prevLex = elLex(foldEl(prevRaw))
            val nextInfl = if (nextRaw.isNotEmpty()) elInfl(foldEl(nextRaw)) else emptyList()
            val nextIsGenNom = nextInfl.any {
                it.pos in setOf("noun", "adj", "propn") && "GEN" in it.features
            }
            if (prevLex.isNotEmpty() && prevLex[0].pos == "noun" && !nextIsGenNom)
                isObjClitic = true
        }
        if (isObjClitic) {
            val wc = WEAK_CLITIC_OBJ_EL[low]!!
            val short = wc.gloss.substringBefore(" (")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = wc.lemma,
                    pos = "pron",
                    shortGloss = short,
                    senses = listOf("3rd-person weak clitic pronoun (${wc.gloss})"),
                    cards = cardsForIds("el:clitic:weak"),
                    reading = translitEl(raw),
                    subpos = "3p clitic",
                    morphemes = listOf(MorphemePiece(raw, short, "clitic")),
                    features = wc.features,
                    meta = V2NotesConcepts(extraConcepts = listOf("el:weak_clitics")),
                )
            )
        }
        val cids = mutableListOf("el:art:def")
        val caseVal = art.features["case"]
        if (caseVal in setOf("nom", "gen", "acc"))
            cids += "el:case:${caseVal!!.uppercase(Locale.ROOT)}"
        val sub =
            "${art.features["gen"].orEmpty()}.${art.features["case"].orEmpty()}.${art.features["num"].orEmpty()}"
                .trim('.')
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "ο",
                pos = "det",
                shortGloss = if ("of" in art.gloss) "of the" else "the",
                senses = listOf("definite article — ${art.gloss}"),
                cards = cardsForIds(cids),
                reading = translitEl(raw),
                subpos = sub,
                morphemes = listOf(MorphemePiece(raw, "the", "det")),
                features = art.features,
                meta = V2NotesConcepts(extraConcepts = listOf("el:four_cases_articles")),
            )
        )
    }

    private fun analyzeAuxOrClosed(raw: String, low: String, nextLow: String): UniversalEntry? {
        EIMAI_ECHO_FORMS_EL[low]?.let { aux ->
            val unote = firstUsageNote(elLex(foldEl(aux.lemma)))
            val sub =
                "${aux.features["per"].orEmpty()}${aux.features["num"].orEmpty()} ${aux.features["tense"].orEmpty()}"
                    .trim()
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = aux.lemma,
                    pos = aux.pos,
                    shortGloss = aux.gloss,
                    senses = listOf("${aux.lemma} — ${aux.gloss}"),
                    cards = cardsForIds("el:aux:core"),
                    reading = translitEl(raw),
                    subpos = sub,
                    morphemes = listOf(MorphemePiece(raw, aux.gloss, aux.pos)),
                    features = aux.features,
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        CLOSED_ACCENT_EL[low]?.let { cl ->
            val pos = if (cl.lemma == "αυτός" && nextLow in ART_DEF_EL) "det" else cl.pos
            val cards = cardsForIds(cl.cardId).ifEmpty { enrichCards(emptyList(), pos) }
            val lemRows = elLex(foldEl(cl.lemma))
            val unote =
                lemRows
                    .firstOrNull {
                        it.surf.lowercase(Locale.ROOT) == cl.lemma && it.usageNotes.isNotEmpty()
                    }
                    ?.usageNotes ?: firstUsageNote(lemRows)
            val extraC = mutableListOf<String>()
            if (low in setOf("να", "θα", "ας")) extraC += "el:na_subjunctive_tha_future"
            if (low in setOf("ή", "πού", "πώς", "πότε", "ποτέ")) extraC += "el:monotonic_and_sigma"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = cl.lemma,
                    pos = pos,
                    shortGloss = cl.gloss,
                    senses = listOf("${cl.gloss} (${cl.lemma})"),
                    cards = cards,
                    reading = translitEl(raw),
                    subpos = cl.subpos,
                    morphemes = listOf(MorphemePiece(raw, cl.gloss, pos)),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = extraC,
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevLow: String,
        afterVPart: Boolean,
    ): UniversalEntry? {
        val afterArt = prevLow in ART_DEF_EL || prevLow in ART_LIKE_PREVS
        val bestLex =
            elLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val bestInfl = pickBestElInfl(low, norm, afterVPart, afterArt)
        if (bestInfl != null && shouldUseElInfl(low, bestLex, bestInfl, afterVPart, afterArt)) {
            return buildInflEntry(raw, low, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, bestLex)
        return null
    }

    private fun pickBestElInfl(
        low: String,
        norm: String,
        afterVPart: Boolean,
        afterArt: Boolean,
    ): GrammarInflRow? =
        elInfl(norm)
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    {
                        if (afterVPart && it.pos == "verb") 0
                        else if (afterArt && (it.pos == "noun" || it.pos == "adj")) 0 else 1
                    },
                    { if (it.pos == "verb" && !afterArt) 0 else 1 },
                    { if ("PFV" in it.features && afterVPart) 0 else 1 },
                )
            )
            .firstOrNull()

    private fun shouldUseElInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterVPart: Boolean,
        afterArt: Boolean,
    ): Boolean {
        val lexExact = bestLex != null && bestLex.surf.lowercase(Locale.ROOT) == low
        val inflExact = bestInfl.surf.lowercase(Locale.ROOT) == low
        if (!inflExact && lexExact) return false
        if (lexExact) {
            val isCanon =
                bestLex.lemma.lowercase(Locale.ROOT) == low &&
                    bestLex.pos in setOf("noun", "adj", "adv", "prep", "conj", "part") &&
                    !(afterVPart && bestInfl.pos == "verb")
            if (isCanon) return false
            if (bestLex.pos in setOf("adv", "prep", "conj", "part") && !afterVPart) return false
            if (
                afterArt &&
                    (bestLex.pos == "noun" || bestLex.pos == "adj") &&
                    bestInfl.pos == "verb"
            )
                return false
        }
        return true
    }

    private fun buildInflEntry(raw: String, low: String, row: GrammarInflRow): UniversalEntry {
        val allLem = elLex(foldEl(row.lemma))
        val lemRows = allLem.filter { it.pos == row.pos || it.pos == "propn" }.ifEmpty { allLem }
        val base =
            lemRows
                .sortedWith(
                    compareBy(
                        {
                            if (it.surf.lowercase(Locale.ROOT) == row.lemma.lowercase(Locale.ROOT))
                                0
                            else 1
                        },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val pos =
            if (
                (base != null && base.pos == "propn") ||
                    (row.lemma.isNotEmpty() && row.lemma[0].isUpperCase())
            )
                "propn"
            else row.pos
        val fr = humanElFeats(row.features, low)
        val fDict = LinkedHashMap(fr.features)
        if (
            pos == "noun" && base != null && base.subpos in setOf("m", "f", "n") && "gen" !in fDict
        ) {
            fDict["gen"] = base.subpos
        }
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val rom =
            if (
                base != null &&
                    base.reading.isNotEmpty() &&
                    row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT)
            ) {
                base.reading
            } else {
                translitEl(raw)
            }
        val extraC = mutableListOf<String>()
        if (fDict["asp"] != null) extraC += "el:aspect_stems"
        else if (fDict["case"] != null) extraC += "el:four_cases_articles"
        if (fDict["voice"] == "mpass") extraC += "el:mediopassive_voice"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), pos),
                reading = rom,
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            pos,
                        )
                    ),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildLexEntry(raw: String, low: String, row: GrammarLexRow): UniversalEntry {
        val fDict = LinkedHashMap<String, String>()
        if (row.subpos in setOf("m", "f", "n")) fDict["gen"] = row.subpos
        val cids = mutableListOf<String>()
        if (row.pos == "verb") {
            if (low.endsWith("ομαι") || low.endsWith("άμαι") || low.endsWith("ούμαι")) {
                fDict["voice"] = "mpass"
                cids += "el:voice:MPASS"
            }
            fDict["asp"] = "impf"
            cids += "el:asp:IPFV"
        }
        val rom =
            if (row.reading.isNotEmpty() && row.surf.lowercase(Locale.ROOT) == low) row.reading
            else translitEl(raw)
        val extraC =
            when (row.pos) {
                "noun" -> listOf("el:four_cases_articles")
                "verb" -> listOf("el:aspect_stems")
                else -> emptyList()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCards(cardsForIds(cids), row.pos),
                reading = rom,
                subpos = row.subpos,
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

    private fun tryEncliticDoubleAccent(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        depth: Int,
    ): UniversalEntry? {
        if (depth >= 2) return null
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val lowNfc = nfc.lowercase(Locale.ROOT)
        val accentIdxs = lowNfc.indices.filter { lowNfc[it] in ACCENTED_GREEK }
        if (accentIdxs.size < 2) return null
        val lastI = accentIdxs.last()
        val unacc = foldEl(nfc.substring(lastI, lastI + 1))
        val rebuilt = nfc.substring(0, lastI) + unacc + nfc.substring(lastI + 1)
        val retry = analyzeWord(rebuilt, prevRaw, nextRaw, depth = depth + 1) ?: return null
        return retry.copy(
            surface = raw,
            reading = translitEl(raw),
            extraNote =
                "Carries a second acute accent triggered by the following weak enclitic pronoun (3-syllable stress law!).",
        )
    }

    companion object {
        private const val ACCENTED_GREEK = "άέήίόύώΐΰ"
        private val SHORT_VERB_HINTS =
            setOf("δω", "δεις", "δει", "πούμε", "πω", "πεις", "πει", "φάω", "πάω", "πάμε")
        private val VERB_PARTICLES = setOf("θα", "να", "ας", "δεν", "δε", "μην", "μη", "θ'", "ν'")
        private val ART_LIKE_PREVS =
            setOf(
                "ένας",
                "έναν",
                "μία",
                "μια",
                "ένα",
                "στο",
                "στη",
                "στην",
                "στον",
                "στους",
                "στις",
                "στα",
            )
    }
}
