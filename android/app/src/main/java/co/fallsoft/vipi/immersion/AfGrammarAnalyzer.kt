package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.AfGrammarRules.AF_ATTRIBUTION
import co.fallsoft.vipi.immersion.AfGrammarRules.AF_CONTR_SPLIT
import co.fallsoft.vipi.immersion.AfGrammarRules.AF_INSEP_PREFIXES
import co.fallsoft.vipi.immersion.AfGrammarRules.AF_IRREG_PAST_LEMMAS
import co.fallsoft.vipi.immersion.AfGrammarRules.AF_NEG_OPENERS
import co.fallsoft.vipi.immersion.AfGrammarRules.AF_SEP_PREFIXES
import co.fallsoft.vipi.immersion.AfGrammarRules.CLOSED_EXACT_AF
import co.fallsoft.vipi.immersion.AfGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.AfGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.AfGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.AfGrammarRules.TOKEN_RE_AF
import co.fallsoft.vipi.immersion.AfGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.AfGrammarRules.foldAf
import co.fallsoft.vipi.immersion.AfGrammarRules.humanAfFeats
import java.io.File
import java.util.Locale

/** Offline Afrikaans (`af`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class AfGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = AF_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("af", dbFile))

    private fun afLex(norm: String): List<GrammarLexRow> =
        queryLexWave4(norm, closedFreqCap = 800, useColloquialOrder = true)

    private fun afInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 15)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_AF) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val wIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2ord = HashMap<Int, Int>(wIdxs.size)
        for ((ord, pi) in wIdxs.withIndex()) p2ord[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "af:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevN = if (wo > 0) foldAf(rawPieces[wIdxs[wo - 1]].raw) else ""
                    val nextN =
                        if (wo + 1 < wIdxs.size) foldAf(rawPieces[wIdxs[wo + 1]].raw) else ""
                    val norm = foldAf(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim =
                        analyzeWord(piece.raw, prevN, nextN)
                            ?: rm?.let { buildRegFallback(piece.raw, it) }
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

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawJoined = foldAf(collapseWhitespace(text)).replace("'", "")
        val paddedTok =
            " ${wordIdxs.joinToString(" ") { foldAf(tokens[it].raw).replace("'", "") }} "
        val phrases =
            support.phrases
                .filter { rule ->
                    val pat = rule.pattern.replace("'", "")
                    pat in rawJoined || " $pat " in paddedTok
                }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCardsAf(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = FALLBACK_CARDS[pos] ?: "af:pos:noun"
        return support.cards[cid]?.let(::listOf) ?: emptyList()
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "intj",
                shortGloss = rm.stdEquiv.take(18),
                senses = listOf(rm.note),
                cards = cardsForIds("af:pos:adv"),
                subpos = vLow,
                features = mapOf("register" to vLow),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register"),
                    ),
            )
        )
    }

    private fun analyzeWord(raw: String, prevNorm: String, nextNorm: String): UniversalEntry? {
        val low = raw.replace('’', '\'').lowercase(Locale.ROOT)
        val norm = foldAf(raw)

        AF_CONTR_SPLIT[low]?.let { spec ->
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = spec.lemma,
                    pos = "pron",
                    shortGloss = spec.gloss,
                    senses = listOf("contraction of ${spec.expansion} (${spec.gloss})"),
                    cards = cardsForIds("af:pron:core", "af:tense:PRS"),
                    subpos = "contr.",
                    morphemes = spec.morphemes,
                    features = mapOf("contr" to "yes"),
                    meta = V2NotesConcepts(extraConcepts = listOf("af:v2_sa_register")),
                )
            )
        }

        CLOSED_EXACT_AF[norm]?.let {
            return buildClosedEntry(raw, norm, prevNorm, nextNorm, it)
        }

        if (
            low in AF_IRREG_PAST_LEMMAS ||
                (norm.startsWith("ge") && norm.length >= 5 && afLex(norm).isEmpty())
        ) {
            tryGePastPtcp(raw, low, norm)?.let {
                return it
            }
        }

        lookupLexOrInfl(raw, norm, prevNorm)?.let {
            return it
        }

        tryGePastPtcp(raw, raw.lowercase(Locale.ROOT), norm)?.let {
            return it
        }
        tryDiminutiveAf(raw, norm)?.let {
            return it
        }
        tryPluralOrAdjAf(raw, norm)?.let {
            return it
        }
        tryCompoundAf(raw, norm)?.let {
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
                    cards = cardsForIds("af:pos:noun"),
                    subpos = "name",
                )
            )
        }
        return null
    }

    private fun buildClosedEntry(
        raw: String,
        norm: String,
        prevNorm: String,
        nextNorm: String,
        spec: AfClosedSpec,
    ): UniversalEntry {
        var rp = spec.pos
        var rgl = spec.gloss
        if (norm == "sy" && nextNorm in SY_SHE_NEXT) {
            rgl = "she"
        } else if (norm == "sy" && prevNorm in SY_HIS_PREV) {
            rp = "det"
            rgl = "his"
        }
        val cards = enrichCardsAf(cardsForIds(spec.cardIds), rp)
        val unote = afLex(foldAf(spec.lemma)).firstOrNull()?.usageNotes.orEmpty()
        val exC =
            when {
                norm in AF_NEG_OPENERS -> listOf("af:double_negation")
                norm in ZERO_CONJ_WORDS -> listOf("af:zero_conjugation")
                else -> emptyList()
            }
        val sub = spec.features["tense"] ?: spec.features["def"] ?: ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.lemma,
                pos = rp,
                shortGloss = rgl,
                senses = listOf("$rgl (${spec.lemma})"),
                cards = cards,
                subpos = sub,
                features = spec.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = if (rp == "aux") "verb" else rp,
                        extraConcepts = exC,
                    ),
            )
        )
    }

    private fun lookupLexOrInfl(raw: String, norm: String, prevNorm: String): UniversalEntry? {
        val lex = afLex(norm)
        val infl = afInfl(norm)
        val bestLex = lex.firstOrNull()
        val bestInfl = infl.firstOrNull()

        if (
            bestInfl != null &&
                (bestLex == null ||
                    (foldAf(bestInfl.surf) != foldAf(bestInfl.lemma) &&
                        bestLex.pos !in CLOSED_SKIP_POS &&
                        INFL_PREF_TAGS.any { it in bestInfl.features }))
        ) {
            val lemRows =
                afLex(foldAf(bestInfl.lemma))
                    .filter { it.pos == bestInfl.pos }
                    .ifEmpty {
                        afLex(foldAf(bestInfl.lemma))
                    }
            val base = lemRows.firstOrNull()
            val fr = humanAfFeats(bestInfl.features)
            val cards = enrichCardsAf(cardsForIds(fr.cardIds), bestInfl.pos)
            val short = base?.shortGloss ?: bestInfl.lemma
            val senses = base?.let { splitSenses(it.senses) } ?: listOf(bestInfl.lemma)
            val unote = base?.usageNotes.orEmpty()
            val morphs =
                if (
                    bestInfl.pos == "verb" &&
                        norm.startsWith("ge") &&
                        !foldAf(bestInfl.lemma).startsWith("ge")
                ) {
                    listOf(
                        MorphemePiece(raw.take(2), "past ptcp.", "prefix"),
                        MorphemePiece(raw.drop(2), short, "verb"),
                    )
                } else null
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = bestInfl.lemma,
                    pos = bestInfl.pos,
                    shortGloss = short,
                    senses = senses,
                    cards = cards,
                    subpos = fr.label,
                    morphemes = morphs,
                    features = fr.features,
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            )
        }
        if (bestLex != null) {
            return buildLexEntry(raw, norm, prevNorm, bestLex, bestInfl)
        }
        return null
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        prevNorm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val fDict = LinkedHashMap<String, String>()
        val fCards = mutableListOf<String>()
        var subpos = row.subpos
        if (bestInfl != null && bestInfl.pos == row.pos) {
            val fr = humanAfFeats(bestInfl.features)
            fDict.putAll(fr.features)
            fCards += fr.cardIds
            subpos = fr.label
        }
        if (
            row.pos == "verb" && AF_INSEP_PREFIXES.any { norm.startsWith(it) } && prevNorm == "het"
        ) {
            fDict["tense"] = "past"
            fCards += "af:tense:PST"
        }
        val cards = enrichCardsAf(cardsForIds(fCards), row.pos)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = cards,
                reading = row.reading,
                subpos = subpos,
                features = fDict,
                meta = V2NotesConcepts(usageNotes = row.usageNotes, extraNote = row.preferredNote),
            )
        )
    }

    private fun tryGePastPtcp(raw: String, low: String, norm: String): UniversalEntry? {
        AF_IRREG_PAST_LEMMAS[low]?.let { (lem, gl) ->
            return buildIrregPastEntry(raw, low, lem, gl)
        }
        for (pref in AF_SEP_PREFIXES) {
            if (!norm.startsWith(pref + "ge") || norm.length < pref.length + 5) continue
            val stem = norm.substring(pref.length + 2)
            val b =
                afLex(pref + stem).firstOrNull { it.pos == "verb" }
                    ?: afLex(stem).firstOrNull { it.pos == "verb" }
                    ?: continue
            val lem = if (b.lemma == stem) pref + stem else b.lemma
            val pLen = minOf(pref.length, raw.length)
            val gEnd = minOf(pref.length + 2, raw.length)
            val morphs =
                listOf(
                    MorphemePiece(raw.substring(0, pLen), pref, "prefix"),
                    MorphemePiece(raw.substring(pLen, gEnd), "past ptcp.", "prefix"),
                    MorphemePiece(raw.substring(gEnd), b.shortGloss, "verb"),
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = lem,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = listOf("separable past participle of $lem (${b.shortGloss})"),
                    cards = cardsForIds("af:verb:sep", "af:tense:PST"),
                    subpos = "sep. ptcp.",
                    morphemes = morphs,
                    features = mapOf("tense" to "past", "form" to "ptcp"),
                    meta = V2NotesConcepts(extraConcepts = listOf("af:het_ge_past")),
                )
            )
        }
        if (norm.startsWith("ge") && norm.length >= 5) {
            val b = afLex(norm.substring(2)).firstOrNull { it.pos == "verb" } ?: return null
            val morphs =
                listOf(
                    MorphemePiece(raw.take(2), "past ptcp.", "prefix"),
                    MorphemePiece(raw.drop(2), b.shortGloss, "verb"),
                )
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = "verb",
                    shortGloss = b.shortGloss,
                    senses = listOf("past participle of ${b.lemma} (${b.shortGloss})"),
                    cards = cardsForIds("af:tense:PST"),
                    subpos = "past ptcp.",
                    morphemes = morphs,
                    features = mapOf("tense" to "past", "form" to "ptcp"),
                    meta = V2NotesConcepts(extraConcepts = listOf("af:het_ge_past")),
                )
            )
        }
        return null
    }

    private fun buildIrregPastEntry(
        raw: String,
        low: String,
        lem: String,
        gl: String,
    ): UniversalEntry {
        val sepPref = AF_SEP_PREFIXES.firstOrNull { low.startsWith(it + "ge") }
        val morphs: List<MorphemePiece>
        val cids: List<String>
        if (sepPref != null) {
            val pLen = minOf(sepPref.length, raw.length)
            val sStart = minOf(sepPref.length + 2, raw.length)
            morphs =
                listOf(
                    MorphemePiece(raw.substring(0, pLen), sepPref, "prefix"),
                    MorphemePiece("ge-", "past ptcp.", "prefix"),
                    MorphemePiece(raw.substring(sStart), gl, "verb"),
                )
            cids = listOf("af:verb:sep", "af:tense:PST")
        } else if (low.startsWith("ge")) {
            morphs =
                listOf(
                    MorphemePiece(raw.take(2), "past ptcp.", "prefix"),
                    MorphemePiece(raw.drop(2), gl, "verb"),
                )
            cids = listOf("af:tense:PST")
        } else {
            morphs = listOf(MorphemePiece(raw, gl, "verb"))
            cids = listOf("af:tense:PST_IRREG")
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lem,
                pos = "verb",
                shortGloss = gl.take(20),
                senses = listOf("past participle of $lem ($gl)"),
                cards = cardsForIds(cids),
                subpos = "past ptcp.",
                morphemes = morphs,
                features = mapOf("tense" to "past", "form" to "ptcp"),
                meta = V2NotesConcepts(extraConcepts = listOf("af:het_ge_past")),
            )
        )
    }

    private fun tryDiminutiveAf(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 5) return null
        for ((suf, adds) in DIM_SUFFIXES) {
            if (!norm.endsWith(suf) || norm.length <= suf.length + 2) continue
            val st = norm.dropLast(suf.length)
            val cands = adds.map { st + it }.toMutableList()
            if (st.length >= 3 && st[st.length - 1] == st[st.length - 2]) {
                cands += st.dropLast(1)
            }
            for (c in cands) {
                val b = afLex(c).firstOrNull { it.pos == "noun" } ?: continue
                val cut = maxOf(0, raw.length - suf.length)
                val morphs =
                    listOf(
                        MorphemePiece(raw.substring(0, cut), b.shortGloss, "noun"),
                        MorphemePiece(raw.substring(cut), "dim.", "suffix"),
                    )
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "noun",
                        shortGloss = "little ${b.shortGloss}".take(20),
                        senses = listOf("diminutive of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("af:morph:dim", "af:pos:noun"),
                        subpos = "dim.",
                        morphemes = morphs,
                        features = mapOf("dim" to "yes", "num" to "sg"),
                        meta = V2NotesConcepts(extraConcepts = listOf("af:diminutives_compounds")),
                    )
                )
            }
        }
        return null
    }

    private fun tryPluralOrAdjAf(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        if (norm.endsWith("s")) {
            val b = afLex(norm.dropLast(1)).firstOrNull { it.pos == "noun" }
            if (b != null) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "noun",
                        shortGloss = b.shortGloss,
                        senses = listOf("plural of ${b.lemma} (${b.shortGloss})"),
                        cards = cardsForIds("af:noun:pl", "af:pos:noun"),
                        subpos = "pl",
                        features = mapOf("num" to "pl"),
                    )
                )
            }
        }
        if (norm.endsWith("e")) {
            val st = norm.dropLast(1)
            val cands = mutableListOf(st)
            if (st.length >= 3 && st[st.length - 1] == st[st.length - 2]) cands += st.dropLast(1)
            if (st.length >= 3 && st[st.length - 2] in ASCII_VOWELS) {
                cands += st.dropLast(1) + st[st.length - 2] + st[st.length - 1]
            }
            for (c in cands) {
                val b = afLex(c).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
                return if (b.pos == "noun") {
                    buildEntry(
                        V2EntrySpec(
                            surface = raw,
                            lemma = b.lemma,
                            pos = "noun",
                            shortGloss = b.shortGloss,
                            senses = listOf("plural of ${b.lemma} (${b.shortGloss})"),
                            cards = cardsForIds("af:noun:pl", "af:pos:noun"),
                            subpos = "pl",
                            features = mapOf("num" to "pl"),
                        )
                    )
                } else {
                    buildEntry(
                        V2EntrySpec(
                            surface = raw,
                            lemma = b.lemma,
                            pos = "adj",
                            shortGloss = b.shortGloss,
                            senses = listOf("attributive form of ${b.lemma} (${b.shortGloss})"),
                            cards = cardsForIds("af:pos:adj"),
                            subpos = "attr.",
                            features = mapOf("attr" to "yes"),
                        )
                    )
                }
            }
        }
        return null
    }

    private fun tryCompoundAf(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 8 || norm.length > 48 || '-' in norm) return null
        for (split in 3 until (norm.length - 3)) {
            val left = norm.substring(0, split)
            val right = norm.substring(split)
            for (link in COMPOUND_LINKS) {
                if (link.isNotEmpty() && !right.startsWith(link)) continue
                val rPart = right.substring(link.length)
                if (rPart.length < 3) continue
                val b1 = afLex(left).firstOrNull { it.pos in COMPOUND_LEFT_POS } ?: continue
                val b2 = afLex(rPart).firstOrNull { it.pos == "noun" } ?: continue
                val s1 = minOf(split, raw.length)
                val s2 = minOf(split + link.length, raw.length)
                val morphs =
                    mutableListOf(MorphemePiece(raw.substring(0, s1), b1.shortGloss, b1.pos))
                if (link.isNotEmpty()) morphs += MorphemePiece(link, "linker", "part")
                morphs += MorphemePiece(raw.substring(s2), b2.shortGloss, "noun")
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = raw.lowercase(Locale.ROOT),
                        pos = "noun",
                        shortGloss = "${b1.shortGloss} ${b2.shortGloss}".take(20),
                        senses =
                            listOf(
                                "compound: ${b1.lemma} (${b1.shortGloss}) + ${b2.lemma} (${b2.shortGloss})"
                            ),
                        cards = cardsForIds("af:morph:compound", "af:pos:noun"),
                        subpos = "compound",
                        morphemes = morphs,
                        features = mapOf("comp" to "yes"),
                        meta = V2NotesConcepts(extraConcepts = listOf("af:diminutives_compounds")),
                    )
                )
            }
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "prep" to "af:prep:core",
                "conj" to "af:conj:core",
                "conj_sub" to "af:conj:core",
                "pron" to "af:pron:core",
                "det" to "af:det:articles",
                "adj" to "af:pos:adj",
                "adv" to "af:pos:adv",
                "part" to "af:pos:adv",
                "intj" to "af:pos:adv",
                "verb" to "af:tense:PRS",
                "aux" to "af:tense:PRS",
                "noun" to "af:pos:noun",
                "propn" to "af:pos:noun",
                "num" to "af:pos:noun",
            )
        private val SY_SHE_NEXT =
            setOf(
                "is",
                "het",
                "was",
                "sal",
                "kan",
                "wil",
                "moet",
                "kom",
                "gaan",
                "praat",
                "werk",
                "bel",
                "verstaan",
            )
        private val SY_HIS_PREV = setOf("in", "op", "met", "vir", "by", "van", "na")
        private val ZERO_CONJ_WORDS = setOf("sal", "is", "het")
        private val CLOSED_SKIP_POS = setOf("prep", "conj", "pron", "det", "part", "adv", "intj")
        private val INFL_PREF_TAGS = listOf("PST", "V.PTCP", "PL", "DIM")
        private val DIM_SUFFIXES =
            listOf(
                "tjie" to listOf("", "e"),
                "pie" to listOf(""),
                "kie" to listOf("", "ng"),
                "jie" to listOf("", "d", "t"),
                "ie" to listOf("", "e"),
            )
        private val ASCII_VOWELS = setOf('a', 'e', 'i', 'o', 'u')
        private val COMPOUND_LINKS = listOf("", "s", "e")
        private val COMPOUND_LEFT_POS = setOf("noun", "verb", "adj")
    }
}
