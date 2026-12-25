package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.TlGrammarRules.CHAT_COLLOQ_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.CLOSED_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.CORE_ROOTS_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.ENCLITICS_SET_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.PHRASE_PUNCT_RE
import co.fallsoft.vipi.immersion.TlGrammarRules.POS_FALLBACK_CARDS_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.PUNCT_RE_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.TOKEN_RE_TL
import co.fallsoft.vipi.immersion.TlGrammarRules.analyzeTagalogMorphology
import co.fallsoft.vipi.immersion.TlGrammarRules.detectConstructionsTl
import co.fallsoft.vipi.immersion.TlGrammarRules.foldTl
import java.io.File

/**
 * Dedicated offline Tagalog / Filipino (`tl`) Philippine voice/focus, `-um-/-in-` infix,
 * CV-reduplication & enclitic grammar analyzer backed by `tagalog-grammar-v1.sqlite`.
 */
internal class TlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = DEFAULT_UNIMORPH_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("tl", dbFile))

    private val knownRoots: Set<String> =
        loadSingleWordKnownRoots(includeInflectionLemmas = true).apply { addAll(CORE_ROOTS_TL) }

    private fun hasRoot(cand: String): Boolean = cand.length >= 3 && cand in knownRoots

    private fun tlLex(norm: String): List<GrammarLexRow> = queryLexSea(norm)

    private fun tlInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 8)

    override fun explain(text: String): UniversalMessage {
        val rawItems =
            scanStandardChunks(text, TOKEN_RE_TL) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE_TL.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isLetterOrDigit() -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val wIdxs = rawItems.indices.filter { rawItems[it].kind == "word" }
        val prevMap = HashMap<Int, String>(wIdxs.size)
        val nextMap = HashMap<Int, String>(wIdxs.size)
        for ((k, wi) in wIdxs.withIndex()) {
            prevMap[wi] = if (k > 0) foldTl(rawItems[wIdxs[k - 1]].raw) else ""
            nextMap[wi] = if (k + 1 < wIdxs.size) foldTl(rawItems[wIdxs[k + 1]].raw) else ""
        }

        val tokens = ArrayList<UniversalToken>(rawItems.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((idx, item) in rawItems.withIndex()) {
            if (item.kind != "word") {
                tokens += UniversalToken(item.kind, item.raw, item.startUtf16, item.endUtf16)
                continue
            }
            val sn = foldTl(item.raw)
            val rm = support.regMarkers[sn]
            if (rm != null) regFlags += rm.copy(surface = item.raw)
            val (prim, cnotes) =
                analyzeWord(item.raw, prevMap[idx].orEmpty(), nextMap[idx].orEmpty())
            if (rm != null && rm.note !in cnotes) cnotes += rm.note
            tokens +=
                UniversalToken(
                    kind = "word",
                    raw = item.raw,
                    startUtf16 = item.startUtf16,
                    endUtf16 = item.endUtf16,
                    resolved = prim != null,
                    chatNotes = cnotes,
                    primary = prim,
                )
        }

        val normMsg = collapseWhitespace(PHRASE_PUNCT_RE.replace(foldTl(text), " "))
        val phrases = matchPhrases(tokJoined = normMsg)
        val wToks = tokens.filter { it.kind == "word" }
        val norms = wToks.map { foldTl(it.raw) }
        val hasCasualSlang = regFlags.any { it.variety in CASUAL_VARIETIES && it.localForm != "oo" }
        val hasPolite = norms.any { it in POLITE_MARKERS }
        val regStatus =
            when {
                hasCasualSlang -> "chat_slang_detected"
                hasPolite -> "polite"
                else -> "standard"
            }
        return assembleMessage(
            text,
            regStatus,
            regFlags,
            phrases,
            detectConstructionsTl(wToks),
            tokens,
        )
    }

    private fun cardsForTl(cidsIn: List<String>, sn: String, pos: String): List<UniversalCard> {
        val cids = cidsIn.toMutableList()
        CLOSED_TL[sn]?.cardId?.let { if (it !in cids) cids.add(0, it) }
        if (cids.isEmpty()) cids += POS_FALLBACK_CARDS_TL[pos] ?: "tl:pos:noun"
        return cardsForIds(cids)
    }

    private fun analyzeWord(
        raw: String,
        prevN: String,
        nextN: String,
    ): Pair<UniversalEntry?, MutableList<String>> {
        val sn = foldTl(raw)
        val cnotes = mutableListOf<String>()

        if (sn == "na") return analyzeNaToken(raw, prevN, nextN) to cnotes

        if (sn == "kita" && nextN in KITA_RECIP_NEXTS) {
            val unote = firstUsageNote(tlLex("kita"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "kita",
                    pos = "verb",
                    shortGloss = "see / meet up",
                    senses =
                        listOf(
                            "colloquial short imperative of magkita (‘meet up / see each other’)"
                        ),
                    cards = cardsForTl(listOf("tl:voice:mag_nag"), sn, "verb"),
                    subpos = "reciprocal",
                    morphemes = listOf(MorphemePiece(raw, "meet", "verb")),
                    meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
                )
            ) to cnotes
        }

        CHAT_COLLOQ_TL[sn]?.let { c ->
            cnotes += c.note
            val unote = firstUsageNote(tlLex(sn)).ifEmpty { firstUsageNote(tlLex(c.stdLemma)) }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = c.stdLemma,
                    pos = c.pos,
                    shortGloss = c.shortGloss,
                    senses = listOf(c.note),
                    cards = cardsForTl(listOf(c.cardId), sn, c.pos),
                    subpos = "colloq_tl",
                    morphemes = listOf(MorphemePiece(raw, c.shortGloss, c.pos)),
                    features = mapOf("register" to "colloq"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote.ifEmpty { c.note },
                            extraConcepts = listOf("core:register"),
                        ),
                )
            ) to cnotes
        }

        CLOSED_TL[sn]?.let { cl ->
            return buildClosedEntry(raw, sn, cl) to cnotes
        }

        return analyzeMorphLexAndFallback(raw, sn) to cnotes
    }

    private fun analyzeNaToken(raw: String, prevN: String, nextN: String): UniversalEntry {
        val prevRows = if (prevN.isNotEmpty()) tlLex(prevN) else emptyList()
        val nextRows = if (nextN.isNotEmpty()) tlLex(nextN) else emptyList()
        val prevLast = prevN.lastOrNull()
        val endsVowelOrN = prevLast != null && prevLast in NA_LINKER_BLOCK_ENDS
        val prevIsMod = prevRows.firstOrNull()?.pos in NA_LINKER_PREV_POS
        val nextIsNoun = nextRows.firstOrNull()?.pos == "noun" && prevN !in NA_LINKER_BLOCK_VERBS
        val isLinker =
            prevN.isNotEmpty() &&
                nextN.isNotEmpty() &&
                !endsVowelOrN &&
                prevN !in NA_LINKER_BLOCK_PREVS &&
                (prevIsMod || nextIsNoun)
        val unote = firstUsageNote(tlLex("na"))
        if (isLinker) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "na",
                    pos = "part",
                    shortGloss = "linker (pang-angkop)",
                    senses =
                        listOf("modifier linker ‘na’ bridging consonant-final modifier and noun"),
                    cards = cardsForTl(listOf("tl:syntax:linker"), "na", "part"),
                    subpos = "linker",
                    morphemes = listOf(MorphemePiece(raw, "linker", "part")),
                    features = mapOf("linker" to "na"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("tl:na_ng_linker"),
                        ),
                )
            )
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "na",
                pos = "adv",
                shortGloss = "already / now",
                senses = listOf("second-position aspect enclitic ‘already / now’"),
                cards = cardsForTl(listOf("tl:clitic:aspect_attitude"), "na", "adv"),
                subpos = "enclitic",
                morphemes = listOf(MorphemePiece(raw, "already / now", "adv")),
                features = mapOf("enclitic" to "aspect"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("tl:second_position_enclitics"),
                    ),
            )
        )
    }

    private fun buildClosedEntry(raw: String, sn: String, cl: TlClosedSpec): UniversalEntry {
        val unote = firstUsageNote(tlLex(sn)).ifEmpty { firstUsageNote(tlLex(cl.lemma)) }
        val extraC = mutableListOf<String>()
        if (sn in CASE_MARKER_SET) extraC += "tl:ang_ng_sa_markers"
        if (sn in ENCLITICS_SET_TL) extraC += "tl:second_position_enclitics"
        val feats =
            when (sn) {
                "tayo",
                "natin",
                "atin" -> mapOf("clusivity" to "incl")
                "kami",
                "namin",
                "amin" -> mapOf("clusivity" to "excl")
                else -> emptyMap()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.shortGloss,
                senses = listOf(cl.shortGloss),
                cards = cardsForTl(listOf(cl.cardId), sn, cl.pos),
                subpos = cl.subpos,
                morphemes = listOf(MorphemePiece(raw, cl.shortGloss, cl.pos)),
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun analyzeMorphLexAndFallback(raw: String, sn: String): UniversalEntry? {
        val lexRows = tlLex(sn)
        val inflRows = tlInfl(sn)

        analyzeTagalogMorphology(sn, ::hasRoot)?.let { morph ->
            return buildMorphEntry(raw, sn, morph, lexRows)
        }

        lexRows.firstOrNull()?.let { top ->
            val lemOut =
                if (top.pos != "propn") foldTl(top.lemma)
                else if (raw.firstOrNull()?.isUpperCase() == true) raw else top.lemma
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = lemOut,
                    pos = top.pos,
                    shortGloss = top.shortGloss,
                    senses = splitSenses(top.senses),
                    cards = cardsForTl(emptyList(), sn, top.pos),
                    subpos = top.subpos,
                    morphemes = listOf(MorphemePiece(raw, top.shortGloss, top.pos)),
                    meta =
                        V2NotesConcepts(usageNotes = top.usageNotes, extraNote = top.preferredNote),
                )
            )
        }

        inflRows.firstOrNull()?.let { inf ->
            return buildInflEntry(raw, sn, inf)
        }
        return buildTaglishOrFallback(raw, sn)
    }

    private fun buildInflEntry(raw: String, sn: String, inf: GrammarInflRow): UniversalEntry {
        val rRows = tlLex(foldTl(inf.lemma))
        val short = rRows.firstOrNull()?.shortGloss ?: inf.lemma
        val vcid =
            when {
                sn.endsWith("an") -> "tl:voice:an_lf"
                "PFOC" in inf.features -> "tl:voice:in_pf"
                else -> "tl:voice:um"
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = foldTl(inf.lemma),
                pos = inf.pos,
                shortGloss = short,
                senses = listOf("${inf.features} form of ${inf.lemma} ($short)"),
                cards = cardsForTl(listOf(vcid), sn, inf.pos),
                subpos = inf.features,
                morphemes = listOf(MorphemePiece(raw, short, inf.pos)),
                features = mapOf("unimorph" to inf.features),
                paradigm = mapOf("ugat" to inf.lemma),
                meta =
                    V2NotesConcepts(
                        usageNotes = rRows.firstOrNull()?.usageNotes.orEmpty(),
                        extraConcepts = listOf("tl:austronesian_focus_voice"),
                    ),
            )
        )
    }

    private fun buildTaglishOrFallback(raw: String, sn: String): UniversalEntry? {
        val hyph = sn.indexOf('-')
        if (hyph > 0) {
            val lp = sn.substring(0, hyph)
            val rp = sn.substring(hyph + 1)
            if ((lp == "nag" || lp == "mag" || lp == "pag") && rp.length >= 3) {
                val cid = if (lp == "pag") "tl:adj:ma_pag" else "tl:voice:mag_nag"
                val posH = if (lp == "pag") "noun" else "verb"
                val rGl = tlLex(rp).firstOrNull()?.shortGloss ?: rp
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = rp,
                        pos = posH,
                        shortGloss = rGl,
                        senses = listOf("$lp- + $rp ($rGl)"),
                        cards = cardsForTl(listOf(cid), sn, posH),
                        subpos = "${lp}_hyphen",
                        morphemes =
                            listOf(
                                MorphemePiece("$lp-", "actor focus", "prefix"),
                                MorphemePiece(rp, rGl, "root"),
                            ),
                        features = mapOf("prefix" to lp),
                        paradigm = mapOf("ugat" to rp),
                        meta =
                            V2NotesConcepts(extraConcepts = listOf("tl:austronesian_focus_voice")),
                    )
                )
            }
        }
        if (isAsciiDigits(raw)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "num",
                    shortGloss = raw,
                    senses = listOf("number $raw"),
                    cards = cardsForTl(emptyList(), sn, "num"),
                    subpos = "digit",
                    morphemes = listOf(MorphemePiece(raw, raw, "num")),
                )
            )
        }
        if (raw.firstOrNull()?.isUpperCase() == true && raw.any(Char::isLetter)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw,
                    senses = listOf("proper name $raw"),
                    cards = cardsForTl(emptyList(), sn, "propn"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw, "propn")),
                )
            )
        }
        return null
    }

    private fun buildMorphEntry(
        raw: String,
        sn: String,
        morph: TlMorphResult,
        lexRows: List<GrammarLexRow>,
    ): UniversalEntry {
        val root = morph.root
        val rTop = tlLex(root).firstOrNull()
        val dTop = lexRows.firstOrNull()
        val pos = morph.pos.ifEmpty { dTop?.pos ?: rTop?.pos ?: "verb" }
        val short = dTop?.shortGloss ?: rTop?.shortGloss ?: root
        val rGl = rTop?.shortGloss ?: root
        val morphsOut =
            morph.morphemes.map { m ->
                if (m.role == "root" && m.gloss == root) m.copy(gloss = rGl) else m
            }
        val senses =
            if (dTop != null) splitSenses(dTop.senses)
            else listOf("${morph.subpos} form of root ‘$root’ ($rGl)")
        val unote = dTop?.usageNotes?.ifEmpty { null } ?: rTop?.usageNotes.orEmpty()
        val extraC = mutableListOf("tl:austronesian_focus_voice")
        if (morph.features["infix"] != null) extraC += "tl:infixes_um_in"
        if (morph.features["redup"] == "CV") extraC += "tl:cv_reduplication_aspect"
        if (morph.features["linker"] != null) extraC += "tl:na_ng_linker"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = root,
                pos = pos,
                shortGloss = short,
                senses = senses,
                cards = cardsForTl(morph.cards, sn, pos),
                subpos = morph.subpos,
                morphemes = morphsOut,
                features = morph.features,
                paradigm = mapOf("ugat" to root),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { "Salitang-ugat (root): $root ($rGl)." },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    companion object {
        private val CASUAL_VARIETIES = setOf("CHAT", "SLANG", "COLL")
        private val POLITE_MARKERS = setOf("po", "ho", "opo")
        private val KITA_RECIP_NEXTS = setOf("tayo", "kami", "sila")
        private val CASE_MARKER_SET =
            setOf("ang", "si", "sina", "ng", "ni", "nina", "sa", "kay", "kina")
        private val NA_LINKER_BLOCK_ENDS = setOf('a', 'e', 'i', 'o', 'u', 'n')
        private val NA_LINKER_PREV_POS = setOf("adj", "num", "det")
        private val NA_LINKER_BLOCK_PREVS =
            setOf("ang", "ng", "sa", "si", "ni", "kay", "mga", "hindi", "huwag")
        private val NA_LINKER_BLOCK_VERBS =
            setOf("kumain", "dumating", "tapos", "tara", "pasensiya", "sandali")
    }
}
