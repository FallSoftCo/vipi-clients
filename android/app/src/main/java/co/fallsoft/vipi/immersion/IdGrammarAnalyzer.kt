package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.IdGrammarRules.CHAT_GAUL_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.CLOSED_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.PHRASE_PUNCT_RE
import co.fallsoft.vipi.immersion.IdGrammarRules.POS_FALLBACK_CARDS_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.PROTECTED_ROOTS_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.PUNCT_RE_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.TOKEN_RE_ID
import co.fallsoft.vipi.immersion.IdGrammarRules.deaffixAustronesian
import co.fallsoft.vipi.immersion.IdGrammarRules.detectConstructionsId
import co.fallsoft.vipi.immersion.IdGrammarRules.foldId
import java.io.File
import java.util.Locale

/**
 * Dedicated offline Indonesian (`id`) Austronesian affixation, circumfix, reduplication & Bahasa
 * Gaul grammar analyzer backed by `indonesian-grammar-v1.sqlite`.
 */
internal class IdGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = DEFAULT_UNIMORPH_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("id", dbFile))

    private val knownRoots: Set<String> =
        loadSingleWordKnownRoots(includeInflectionLemmas = true).apply {
            addAll(PROTECTED_ROOTS_ID)
            addAll(CLOSED_ID.keys)
        }

    private fun hasRoot(cand: String): Boolean = cand.length >= 3 && cand in knownRoots

    private fun idLex(norm: String): List<GrammarLexRow> = queryLexSea(norm)

    private fun idInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 8)

    override fun explain(text: String): UniversalMessage {
        val rawItems =
            scanStandardChunks(text, TOKEN_RE_ID) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE_ID.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isLetterOrDigit() -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val wIdxs = rawItems.indices.filter { rawItems[it].kind == "word" }
        val prevMap = HashMap<Int, String>(wIdxs.size)
        val nextMap = HashMap<Int, String>(wIdxs.size)
        for ((k, wi) in wIdxs.withIndex()) {
            prevMap[wi] = if (k > 0) foldId(rawItems[wIdxs[k - 1]].raw) else ""
            nextMap[wi] = if (k + 1 < wIdxs.size) foldId(rawItems[wIdxs[k + 1]].raw) else ""
        }

        val tokens = ArrayList<UniversalToken>(rawItems.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((idx, item) in rawItems.withIndex()) {
            if (item.kind != "word") {
                tokens += UniversalToken(item.kind, item.raw, item.startUtf16, item.endUtf16)
                continue
            }
            val sn = foldId(item.raw)
            val rm = lookupIdRegMarker(sn)
            if (rm != null) regFlags += rm.copy(surface = item.raw)
            val (prim0, cnotes) =
                analyzeWord(item.raw, prevMap[idx].orEmpty(), nextMap[idx].orEmpty())
            if (rm != null && rm.note !in cnotes) cnotes += rm.note
            val prim = prim0 ?: rm?.let { buildRegFallbackEntry(item.raw, sn, it) }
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

        val normMsg = collapseWhitespace(PHRASE_PUNCT_RE.replace(foldId(text), " "))
        val phrases = matchPhrases(tokJoined = normMsg)
        val wToks = tokens.filter { it.kind == "word" }
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(
            text,
            regStatus,
            regFlags,
            phrases,
            detectConstructionsId(wToks),
            tokens,
        )
    }

    private fun lookupIdRegMarker(sn: String): UniversalRegisterFlag? =
        support.regMarkers[sn]
            ?: if ("wkwk" in sn && sn.all { it == 'w' || it == 'k' }) {
                support.regMarkers["wkwk"]
            } else null

    private fun cardsForId(cidsIn: List<String>, sn: String, pos: String): List<UniversalCard> {
        val cids = cidsIn.toMutableList()
        CLOSED_ID[sn]?.cardId?.let { if (it !in cids) cids.add(0, it) }
        if (cids.isEmpty()) {
            cids += POS_FALLBACK_CARDS_ID[pos] ?: "id:pos:noun"
        }
        return cardsForIds(cids)
    }

    private fun buildRegFallbackEntry(
        raw: String,
        sn: String,
        rm: UniversalRegisterFlag,
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "intj",
                shortGloss = rm.stdEquiv,
                senses = listOf(rm.note),
                cards = cardsForId(emptyList(), sn, "intj"),
                subpos = rm.variety.lowercase(Locale.ROOT),
                morphemes = listOf(MorphemePiece(raw, rm.stdEquiv, "intj")),
                features = mapOf("register" to rm.variety),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register"),
                    ),
            )
        )

    private fun analyzeWord(
        raw: String,
        prevN: String,
        nextN: String,
    ): Pair<UniversalEntry?, MutableList<String>> {
        val sn = foldId(raw)
        val cnotes = mutableListOf<String>()

        CHAT_GAUL_ID[sn]?.let { g ->
            cnotes += g.note
            val unote = firstUsageNote(idLex(g.stdLemma))
            val cards = cardsForId(listOf(g.cardId), sn, g.pos)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = g.stdLemma,
                    pos = g.pos,
                    shortGloss = g.shortGloss,
                    senses = listOf(g.note),
                    cards = cards,
                    subpos = "gaul",
                    morphemes =
                        listOf(MorphemePiece(raw, "= ${g.stdLemma} (${g.shortGloss})", g.pos)),
                    features = mapOf("register" to "gaul"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote.ifEmpty { g.note },
                            extraConcepts = listOf("core:register"),
                        ),
                )
            ) to cnotes
        }

        CLOSED_ID[sn]?.let { cl ->
            return buildClosedEntry(raw, sn, cl, prevN, nextN) to cnotes
        }

        val lexRows = idLex(sn)
        val inflRows = idInfl(sn)
        deaffixAustronesian(sn, ::hasRoot, PROTECTED_ROOTS_ID, lang = "id")?.let { deaff ->
            return buildDeaffixedEntry(raw, sn, deaff, lexRows) to cnotes
        }

        if (inflRows.isNotEmpty() && lexRows.isEmpty()) {
            return buildInflFallbackEntry(raw, sn, inflRows[0]) to cnotes
        }

        if (lexRows.isNotEmpty()) {
            return buildSimplexLexEntry(raw, sn, lexRows[0], inflRows) to cnotes
        }

        if (isAsciiDigits(raw)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "num",
                    shortGloss = raw,
                    senses = listOf("number $raw"),
                    cards = cardsForId(emptyList(), sn, "num"),
                    subpos = "digit",
                    morphemes = listOf(MorphemePiece(raw, raw, "num")),
                )
            ) to cnotes
        }

        if (raw.isNotEmpty() && raw[0].isUpperCase() && raw.any(Char::isLetter)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw,
                    senses = listOf("proper noun $raw"),
                    cards = cardsForId(emptyList(), sn, "propn"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw, "propn")),
                )
            ) to cnotes
        }

        return null to cnotes
    }

    private fun buildClosedEntry(
        raw: String,
        sn: String,
        cl: IdClosedSpec,
        prevN: String,
        nextN: String,
    ): UniversalEntry {
        var cpos = cl.pos
        var cgl = cl.shortGloss
        var cid = cl.cardId
        if (sn == "lagi" && nextN.isNotEmpty() && nextN !in LAGI_PARTICLE_NEXTS) {
            if (prevN.isEmpty() || prevN in LAGI_PROG_PREVS) {
                cpos = "aux"
                cgl = "currently ~ing (spoken sedang)"
                cid = "id:aux:aspect_modal"
            }
        }
        val unote = firstUsageNote(idLex(sn))
        val feats =
            when (sn) {
                "kita" -> mapOf("clusivity" to "incl")
                "kami" -> mapOf("clusivity" to "excl")
                else -> emptyMap()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = cl.lemma,
                pos = cpos,
                shortGloss = cgl,
                senses = listOf(cgl),
                cards = cardsForId(listOf(cid), sn, cpos),
                subpos = cl.subpos,
                morphemes = listOf(MorphemePiece(raw, cgl, cpos)),
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun buildDeaffixedEntry(
        raw: String,
        sn: String,
        deaff: IdDeaffixResult,
        lexRows: List<GrammarLexRow>,
    ): UniversalEntry {
        val root = deaff.root
        val rTop = idLex(root).firstOrNull()
        val dTop = lexRows.firstOrNull()
        val pos = resolveDeaffixedPos(sn, deaff, dTop, rTop)
        val short = dTop?.shortGloss ?: rTop?.shortGloss ?: root
        val rGl = rTop?.shortGloss ?: root
        val senses =
            when {
                dTop != null -> splitSenses(dTop.senses)
                rTop != null -> listOf("derived from root ‘$root’ (${rTop.shortGloss})")
                else -> listOf(root)
            }
        val morphs = deaff.lead + MorphemePiece(root, rGl, "root") + deaff.trail
        val unote = dTop?.usageNotes?.ifEmpty { null } ?: rTop?.usageNotes.orEmpty()
        val extraC = extraConceptsForDeaffixed(deaff.kind)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = root,
                pos = pos,
                shortGloss = short,
                senses = senses,
                cards = cardsForId(deaff.cards, sn, pos),
                subpos = deaff.kind,
                morphemes = morphs,
                features = deaff.features,
                paradigm = mapOf("root" to root),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { "Kata dasar (root): $root ($rGl)." },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun resolveDeaffixedPos(
        sn: String,
        deaff: IdDeaffixResult,
        dTop: GrammarLexRow?,
        rTop: GrammarLexRow?,
    ): String {
        var pos = deaff.pos.ifEmpty { dTop?.pos ?: rTop?.pos ?: "verb" }
        if (deaff.kind == "ter_form" && rTop?.pos == "adj" && deaff.trail.isEmpty()) pos = "adj"
        return when (sn) {
            "sebuah",
            "seorang" -> "det"
            "sebagai" -> "prep"
            "sebelumnya",
            "sesungguhnya" -> "adv"
            else -> pos
        }
    }

    private fun extraConceptsForDeaffixed(kind: String): List<String> =
        when (kind) {
            "meN_verb" -> listOf("id:men_nasal_assimilation")
            "di_passive",
            "ter_form" -> listOf("id:passive_di_ter")
            "reduplication" -> listOf("id:reduplication_types")
            "circumfix" -> listOf("id:circumfixes_kan_i")
            else -> emptyList()
        }

    private fun buildInflFallbackEntry(
        raw: String,
        sn: String,
        inf: GrammarInflRow,
    ): UniversalEntry {
        val rRows = idLex(foldId(inf.lemma))
        val short = rRows.firstOrNull()?.shortGloss ?: inf.lemma
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = foldId(inf.lemma),
                pos = inf.pos,
                shortGloss = short,
                senses = listOf("${inf.features} form of ${inf.lemma} ($short)"),
                cards = cardsForId(emptyList(), sn, inf.pos),
                subpos = inf.features,
                morphemes = listOf(MorphemePiece(raw, short, inf.pos)),
                features = mapOf("unimorph" to inf.features),
                paradigm = mapOf("root" to inf.lemma),
                meta = V2NotesConcepts(usageNotes = rRows.firstOrNull()?.usageNotes.orEmpty()),
            )
        )
    }

    private fun buildSimplexLexEntry(
        raw: String,
        sn: String,
        top: GrammarLexRow,
        inflRows: List<GrammarInflRow>,
    ): UniversalEntry {
        var lemOut = if (top.pos != "propn") foldId(top.lemma) else top.lemma
        if (
            inflRows.isNotEmpty() &&
                foldId(inflRows[0].lemma) != sn &&
                (top.pos == "verb" || top.pos == "noun")
        ) {
            lemOut = foldId(inflRows[0].lemma)
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase() && top.pos == "propn") lemOut = raw
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lemOut,
                pos = top.pos,
                shortGloss = top.shortGloss,
                senses = splitSenses(top.senses),
                cards = cardsForId(emptyList(), sn, top.pos),
                subpos = top.subpos,
                morphemes = listOf(MorphemePiece(raw, top.shortGloss, top.pos)),
                meta = V2NotesConcepts(usageNotes = top.usageNotes, extraNote = top.preferredNote),
            )
        )
    }

    companion object {
        private val LAGI_PARTICLE_NEXTS = setOf("ya", "dong", "sih", "kok", "deh")
        private val LAGI_PROG_PREVS =
            setOf(
                "saya",
                "aku",
                "gue",
                "gw",
                "kamu",
                "lu",
                "dia",
                "kita",
                "kami",
                "mereka",
                "sedang",
                "masih",
            )
    }
}
