package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.IdGrammarRules.deaffixAustronesian
import co.fallsoft.vipi.immersion.MsGrammarRules.CHAT_COLLOQ_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.CLOSED_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.NUMERALS_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.PENJODOH_BILANGAN_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.PHRASE_PUNCT_RE
import co.fallsoft.vipi.immersion.MsGrammarRules.POS_FALLBACK_CARDS_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.PROTECTED_ROOTS_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.PUNCT_RE_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.TOKEN_RE_MS
import co.fallsoft.vipi.immersion.MsGrammarRules.detectConstructionsMs
import co.fallsoft.vipi.immersion.MsGrammarRules.foldMs
import java.io.File
import java.util.Locale

/**
 * Dedicated offline Bahasa Melayu (`ms`) grammar & morphology analyzer backed by
 * `malay-grammar-v1.sqlite`.
 */
internal class MsGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = MS_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ms", dbFile))

    private val knownRoots: Set<String> =
        loadSingleWordKnownRoots(includeInflectionLemmas = false).apply {
            addAll(PROTECTED_ROOTS_MS)
            addAll(CLOSED_MS.keys)
            addAll(PENJODOH_BILANGAN_MS.keys)
        }

    private fun hasRoot(cand: String): Boolean = cand.length >= 3 && cand in knownRoots

    private fun msLex(norm: String): List<GrammarLexRow> = queryLexSea(norm)

    override fun explain(text: String): UniversalMessage {
        val rawItems =
            scanStandardChunks(text, TOKEN_RE_MS) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE_MS.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isLetterOrDigit() -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val wIdxs = rawItems.indices.filter { rawItems[it].kind == "word" }
        val prevMap = HashMap<Int, String>(wIdxs.size)
        val nextMap = HashMap<Int, String>(wIdxs.size)
        for ((k, wi) in wIdxs.withIndex()) {
            prevMap[wi] = if (k > 0) foldMs(rawItems[wIdxs[k - 1]].raw) else ""
            nextMap[wi] = if (k + 1 < wIdxs.size) foldMs(rawItems[wIdxs[k + 1]].raw) else ""
        }

        val tokens = ArrayList<UniversalToken>(rawItems.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((idx, item) in rawItems.withIndex()) {
            if (item.kind != "word") {
                tokens += UniversalToken(item.kind, item.raw, item.startUtf16, item.endUtf16)
                continue
            }
            val sn = foldMs(item.raw)
            val nxt = nextMap[idx].orEmpty()
            val rm = lookupMsRegMarker(sn, nxt)
            if (rm != null) regFlags += rm.copy(surface = item.raw)
            val (prim, cnotes) = analyzeWord(item.raw, prevMap[idx].orEmpty(), nxt)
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

        val normMsg = collapseWhitespace(PHRASE_PUNCT_RE.replace(foldMs(text), " "))
        val phrases = matchPhrases(tokJoined = normMsg)
        val wToks = tokens.filter { it.kind == "word" }
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(
            text,
            regStatus,
            regFlags,
            phrases,
            detectConstructionsMs(wToks),
            tokens,
        )
    }

    private fun lookupMsRegMarker(sn: String, nxt: String): UniversalRegisterFlag? {
        if (sn == "ke" && nxt.isNotEmpty()) return null
        if (sn == "tengah" && (nxt.isEmpty() || nxt in TENGAH_NOUN_NEXTS)) return null
        return support.regMarkers[sn]
    }

    private fun cardsForMs(cidsIn: List<String>, sn: String, pos: String): List<UniversalCard> {
        val cids = cidsIn.toMutableList()
        CLOSED_MS[sn]?.cardId?.let { if (it !in cids) cids.add(0, it) }
        if (cids.isEmpty()) {
            cids += POS_FALLBACK_CARDS_MS[pos] ?: "ms:pos:noun"
        }
        return cardsForIds(cids)
    }

    private fun analyzeWord(
        raw: String,
        prevN: String,
        nextN: String,
    ): Pair<UniversalEntry?, MutableList<String>> {
        val sn = foldMs(raw)
        val cnotes = mutableListOf<String>()

        buildContextSensitiveMsEntry(raw, sn, prevN, nextN, cnotes)?.let {
            return it to cnotes
        }

        CHAT_COLLOQ_MS[sn]?.let { c ->
            cnotes += c.note
            val unote = firstUsageNote(msLex(c.stdLemma))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = c.stdLemma,
                    pos = c.pos,
                    shortGloss = c.shortGloss,
                    senses = listOf(c.note),
                    cards = cardsForMs(listOf(c.cardId), sn, c.pos),
                    subpos = "colloq_ms",
                    morphemes =
                        listOf(MorphemePiece(raw, "= ${c.stdLemma} (${c.shortGloss})", c.pos)),
                    features = mapOf("register" to "colloq_ms"),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote.ifEmpty { c.note },
                            extraConcepts = listOf("core:register"),
                        ),
                )
            ) to cnotes
        }

        PENJODOH_BILANGAN_MS[sn]?.let { clDesc ->
            if (prevN in NUMERALS_MS || isAsciiDigits(prevN)) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = sn,
                        pos = "classifier",
                        shortGloss = clDesc.substringBefore(" (").take(22),
                        senses = listOf(clDesc),
                        cards = cardsForMs(listOf("ms:cl:penjodoh"), sn, "classifier"),
                        subpos = "penjodoh_bilangan",
                        morphemes = listOf(MorphemePiece(raw, "classifier", "classifier")),
                        meta =
                            V2NotesConcepts(
                                extraNote = clDesc,
                                extraConcepts = listOf("ms:penjodoh_bilangan"),
                            ),
                    )
                ) to cnotes
            }
        }

        CLOSED_MS[sn]?.let { cl ->
            return buildClosedEntry(raw, sn, cl) to cnotes
        }

        return analyzeLexOrDeaffix(raw, sn) to cnotes
    }

    private fun buildContextSensitiveMsEntry(
        raw: String,
        sn: String,
        prevN: String,
        nextN: String,
        cnotes: MutableList<String>,
    ): UniversalEntry? {
        if (sn == "ke" && nextN.isEmpty() && prevN.isNotEmpty()) {
            val note = "Clause-final spoken Malay ‘… ke?’ = interrogative ‘-kah / adakah’."
            cnotes += note
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "kah",
                    pos = "part_interrog",
                    shortGloss = "yes/no Q? (spoken -kah)",
                    senses = listOf(note),
                    cards = cardsForMs(listOf("ms:q:adakah_macam_mana"), sn, "part_interrog"),
                    subpos = "colloq_q",
                    morphemes = listOf(MorphemePiece(raw, "Q? (-kah)", "part")),
                    features = mapOf("q" to "yes", "register" to "colloq"),
                    meta =
                        V2NotesConcepts(
                            extraNote = note,
                            conceptPos = "part",
                            extraConcepts = listOf("core:question", "core:register"),
                        ),
                )
            )
        }
        if (sn == "tengah" && nextN.isNotEmpty() && nextN !in TENGAH_NOUN_NEXTS) {
            if (msLex(nextN).firstOrNull()?.pos == "verb") {
                val note =
                    "Before a verb in spoken Malay, ‘tengah’ means ‘currently ~ing’ (= sedang)."
                cnotes += note
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = "sedang",
                        pos = "aux",
                        shortGloss = "currently ~ing (spoken)",
                        senses = listOf(note),
                        cards = cardsForMs(listOf("ms:aux:aspect_modal"), sn, "aux"),
                        subpos = "prog_colloq",
                        morphemes = listOf(MorphemePiece(raw, "currently ~ing", "aux")),
                        features = mapOf("aspect" to "prog", "register" to "colloq"),
                        meta =
                            V2NotesConcepts(
                                extraNote = note,
                                extraConcepts = listOf("core:progressive"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun buildClosedEntry(raw: String, sn: String, cl: MsClosedSpec): UniversalEntry {
        val unote =
            firstUsageNote(msLex(sn)).ifEmpty {
                firstUsageNote(msLex(cl.lemma.lowercase(Locale.ROOT)))
            }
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
                pos = cl.pos,
                shortGloss = cl.shortGloss,
                senses = listOf(cl.shortGloss),
                cards = cardsForMs(listOf(cl.cardId), sn, cl.pos),
                subpos = cl.subpos,
                morphemes = listOf(MorphemePiece(raw, cl.shortGloss, cl.pos)),
                features = feats,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        )
    }

    private fun analyzeLexOrDeaffix(raw: String, sn: String): UniversalEntry? {
        val lexRows = msLex(sn)
        deaffixAustronesian(sn, ::hasRoot, PROTECTED_ROOTS_MS, lang = "ms")?.let { deaff ->
            return buildDeaffixedEntry(raw, sn, deaff, lexRows)
        }

        lexRows.firstOrNull()?.let { top ->
            val lemOut =
                if (top.pos != "propn") foldMs(top.lemma)
                else if (raw.isNotEmpty() && raw[0].isUpperCase()) raw else top.lemma
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = lemOut,
                    pos = top.pos,
                    shortGloss = top.shortGloss,
                    senses = splitSenses(top.senses),
                    cards = cardsForMs(emptyList(), sn, top.pos),
                    subpos = top.subpos,
                    morphemes = listOf(MorphemePiece(raw, top.shortGloss, top.pos)),
                    meta =
                        V2NotesConcepts(usageNotes = top.usageNotes, extraNote = top.preferredNote),
                )
            )
        }

        if (isAsciiDigits(raw)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "num",
                    shortGloss = raw,
                    senses = listOf("number $raw"),
                    cards = cardsForMs(emptyList(), sn, "num"),
                    subpos = "digit",
                    morphemes = listOf(MorphemePiece(raw, raw, "num")),
                )
            )
        }

        if (raw.isNotEmpty() && raw[0].isUpperCase() && raw.any(Char::isLetter)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw,
                    senses = listOf("proper noun $raw"),
                    cards = cardsForMs(emptyList(), sn, "propn"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw, "propn")),
                )
            )
        }

        return null
    }

    private fun buildDeaffixedEntry(
        raw: String,
        sn: String,
        deaff: IdDeaffixResult,
        lexRows: List<GrammarLexRow>,
    ): UniversalEntry {
        val root = deaff.root
        val rTop = msLex(root).firstOrNull()
        val dTop = lexRows.firstOrNull()
        var pos = deaff.pos.ifEmpty { dTop?.pos ?: rTop?.pos ?: "verb" }
        if (deaff.kind == "ter_form" && rTop?.pos == "adj" && deaff.trail.isEmpty()) pos = "adj"
        if (deaff.kind == "proclitic" && root in PENJODOH_BILANGAN_MS) pos = "classifier"
        val short = dTop?.shortGloss ?: rTop?.shortGloss ?: root
        val rGl = rTop?.shortGloss ?: root
        val senses =
            if (dTop != null) splitSenses(dTop.senses)
            else if (rTop != null) listOf("imbuhan form of kata dasar ‘$root’ (${rTop.shortGloss})")
            else listOf(root)
        val morphs = deaff.lead + MorphemePiece(root, rGl, "root") + deaff.trail
        val unote = dTop?.usageNotes?.ifEmpty { null } ?: rTop?.usageNotes.orEmpty()
        val extraC = mutableListOf("ms:imbuhan_men_pen")
        when {
            deaff.kind == "kata_ganda_separa" || deaff.kind == "reduplication" ->
                extraC += "ms:gandaan_reduplication"
            deaff.kind == "di_passive" -> extraC += "ms:passive_di_kena"
            pos == "classifier" -> extraC += "ms:penjodoh_bilangan"
        }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = root,
                pos = pos,
                shortGloss = short,
                senses = senses,
                cards = cardsForMs(deaff.cards, sn, pos),
                subpos = deaff.kind,
                morphemes = morphs,
                features = deaff.features,
                paradigm = mapOf("kata_dasar" to root),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { "Kata dasar: $root ($rGl)." },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    companion object {
        private const val MS_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        private val TENGAH_NOUN_NEXTS = setOf("hari", "malam", "jalan")
    }
}
