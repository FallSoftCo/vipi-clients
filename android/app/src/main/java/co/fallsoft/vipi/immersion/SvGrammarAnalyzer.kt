package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SvGrammarRules.CLOSED_EXACT_SV
import co.fallsoft.vipi.immersion.SvGrammarRules.DEPONENT_VERBS_SV
import co.fallsoft.vipi.immersion.SvGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.SvGrammarRules.MODAL_PARTICLES_SV
import co.fallsoft.vipi.immersion.SvGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SvGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.SvGrammarRules.SUFFIX_FALLBACKS_SV
import co.fallsoft.vipi.immersion.SvGrammarRules.VARA_HA_AUX_SV
import co.fallsoft.vipi.immersion.SvGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SvGrammarRules.foldSv
import co.fallsoft.vipi.immersion.SvGrammarRules.foldSvAscii
import co.fallsoft.vipi.immersion.SvGrammarRules.humanSvFeats
import java.io.File
import java.util.Locale

/** Offline Swedish (`sv`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class SvGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("sv", dbFile))

    private fun svLex(norm: String): List<GrammarLexRow> = queryLexWave4(norm, closedFreqCap = 700)

    private fun svInfl(norm: String): List<GrammarInflRow> = queryInflByFreq(norm, limit = 18)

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
        val wordIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToWordOrd = HashMap<Int, Int>(wordIdxs.size)
        for ((ord, pi) in wordIdxs.withIndex()) pieceToWordOrd[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "sv:pos:propn_num")
                else -> {
                    val wo = pieceToWordOrd[pi] ?: 0
                    val prevRaw = if (wo > 0) rawPieces[wordIdxs[wo - 1]].raw else ""
                    val nextRaw =
                        if (wo + 1 < wordIdxs.size) rawPieces[wordIdxs[wo + 1]].raw else ""
                    val rm = support.regMarkers[foldSvAscii(piece.raw)]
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
        val joined = wToks.joinToString(" ") { foldSvAscii(it.raw) }
        val phrases = matchPhrases(joined)
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun looksLikeInfVerb(nextRaw: String): Boolean {
        val nn = foldSv(nextRaw)
        if (nn.isEmpty()) return false
        if (nn in COMMON_INF_VERBS) return true
        return svInfl(nn).any { it.pos == "verb" && "NFIN" in it.features }
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        norm: String,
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
            norm in MODAL_PARTICLES_SV && (pos == "part" || pos == "adv") ->
                push("sv:part:modal", front = true)
            norm == "inte" || pos == "part_neg" -> push("sv:neg:biff", front = true)
            norm in DEPONENT_VERBS_SV -> push("sv:voice:PASS", front = true)
        }
        if (out.isNotEmpty()) return out
        when {
            pos == "det" -> push("sv:det:double_def")
            pos == "pron" -> push("sv:pron:core")
            pos == "prep" -> push("sv:prep:core")
            pos == "conj_sub" -> push("sv:conj:sub")
            pos == "conj" -> push("sv:conj:coord")
            pos == "adj" -> push("sv:pos:adj")
            pos in setOf("adv", "part", "intj") ->
                push(if (norm == "att" && pos == "part") "sv:form:NFIN" else "sv:pos:adv")
            pos in setOf("propn", "num") -> push("sv:pos:propn_num")
            pos in setOf("verb", "aux") ->
                push(
                    if (pos == "aux") "sv:aux:core"
                    else if (norm.endsWith("a")) "sv:form:NFIN" else "sv:tense:PRS"
                )
            else -> push("sv:noun:indef")
        }
        return out
    }

    private fun decomposeDefMorphemes(
        raw: String,
        lem: String,
        short: String,
        fDict: Map<String, String>,
    ): List<MorphemePiece> {
        val low = foldSv(raw)
        val ln = foldSv(lem)
        val hasGen = fDict["case"] == "gen" && low.endsWith("s")
        val work = if (hasGen) raw.dropLast(1) else raw
        val wlow = if (hasGen) low.dropLast(1) else low
        val morphs = mutableListOf<MorphemePiece>()
        if (fDict["def"] == "def" && wlow.length > ln.length && wlow.startsWith(ln)) {
            morphs += MorphemePiece(work.substring(0, ln.length), short, "noun")
            morphs +=
                MorphemePiece(
                    work.substring(ln.length),
                    if (fDict["num"] == "pl") "the (pl.)" else "the",
                    "suffix",
                )
        } else if (fDict["def"] == "def") {
            for (ds in listOf("erna", "orna", "arna", "na", "en", "et")) {
                if (wlow.endsWith(ds) && wlow.length - ds.length >= 2) {
                    morphs += MorphemePiece(work.dropLast(ds.length), short, "noun")
                    morphs += MorphemePiece(work.takeLast(ds.length), "the", "suffix")
                    break
                }
            }
        }
        if (morphs.isEmpty()) morphs += MorphemePiece(work, short, "noun")
        if (hasGen) morphs += MorphemePiece("s", "’s (gen.)", "suffix")
        return morphs
    }

    private fun splitCompound(norm: String): Pair<List<Pair<String, GrammarLexRow>>, String>? {
        if (norm.length !in 7..34) return null
        val candidates = mutableListOf(norm to "")
        for (ds in listOf("ens", "ets", "arnas", "ernas", "ornas", "en", "et", "na", "s")) {
            if (norm.endsWith(ds) && norm.length - ds.length >= 6) {
                candidates += norm.dropLast(ds.length) to ds
            }
        }
        for ((core, tailSuf) in candidates) {
            val pieces = runCompoundDp(core)
            if (pieces != null) return pieces to tailSuf
        }
        return null
    }

    private fun runCompoundDp(core: String): List<Pair<String, GrammarLexRow>>? {
        val m = core.length
        val scores = DoubleArray(m + 1) { -1e9 }
        val prevIdx = IntArray(m + 1) { -1 }
        val pieceSub = arrayOfNulls<String>(m + 1)
        val pieceRow = arrayOfNulls<GrammarLexRow>(m + 1)
        scores[0] = 0.0
        for (i in 0 until m) {
            if (scores[i] <= -1e8) continue
            val maxL = minOf(16, m - i)
            for (len in maxL downTo 3) {
                val sub = core.substring(i, i + len)
                val top =
                    svLex(sub).firstOrNull {
                        it.pos in setOf("noun", "adj", "verb") && it.freqRank < 85000
                    } ?: continue
                if (i + len == m && top.pos != "noun") continue
                val sc = len * len * 1.4 + if (top.pos == "noun") 1.8 else 0.0
                if (scores[i] + sc > scores[i + len]) {
                    scores[i + len] = scores[i] + sc
                    prevIdx[i + len] = i
                    pieceSub[i + len] = sub
                    pieceRow[i + len] = top
                }
                val end = i + len + 1
                if (
                    end < m - 2 &&
                        core[i + len] in setOf('s', 'e', 'u') &&
                        scores[i] + sc - 0.5 > scores[end]
                ) {
                    scores[end] = scores[i] + sc - 0.5
                    prevIdx[end] = i
                    pieceSub[end] = sub
                    pieceRow[end] = top
                }
            }
        }
        if (scores[m] <= -1e8) return null
        val out = mutableListOf<Pair<String, GrammarLexRow>>()
        var cur = m
        while (cur > 0) {
            val prev = prevIdx[cur]
            val sub = pieceSub[cur]
            val row = pieceRow[cur]
            if (prev < 0 || sub == null || row == null) return null
            out += sub to row
            cur = prev
        }
        if (out.size !in 2..4) return null
        out.reverse()
        return out
    }

    private fun analyzeWord(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        depth: Int,
    ): UniversalEntry? {
        val norm = foldSv(raw)
        val prevN = foldSv(prevRaw)
        val nextN = foldSv(nextRaw)
        analyzeContextFunc(raw, norm, prevN, nextRaw, nextN)?.let {
            return it
        }
        analyzeAuxOrClosed(raw, norm)?.let {
            return it
        }
        if (norm == "går" && prevN != "i") {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "gå",
                    pos = "verb",
                    shortGloss = "go / goes / works",
                    senses = listOf("present tense of gå (‘go / walk / work out’)"),
                    cards = cardsForIds("sv:tense:PRS"),
                    subpos = "pres",
                    morphemes = listOf(MorphemePiece(raw, "goes", "verb")),
                    features = mapOf("tense" to "pres"),
                )
            )
        }
        analyzeLexOrInfl(raw, norm, prevN, nextN)?.let {
            return it
        }
        tryCompound(raw, norm)?.let {
            return it
        }
        trySuffixOrProper(raw, norm, depth)?.let {
            return it
        }
        return null
    }

    private fun analyzeContextFunc(
        raw: String,
        norm: String,
        prevN: String,
        nextRaw: String,
        nextN: String,
    ): UniversalEntry? =
        when (norm) {
            "att" -> analyzeAtt(raw, prevN, nextRaw)
            "om" -> analyzeOm(raw, nextN)
            "den",
            "det",
            "de" -> analyzeDenDetDe(raw, norm, nextN)
            else -> null
        }

    private fun analyzeAtt(raw: String, prevN: String, nextRaw: String): UniversalEntry {
        val isInf = looksLikeInfVerb(nextRaw) || prevN in ATT_INF_PREVS
        val ap = if (isInf) "part" else "conj_sub"
        val unote = firstUsageNote(svLex("att"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "att",
                pos = ap,
                shortGloss = if (isInf) "to (inf.)" else "that",
                senses =
                    listOf(
                        if (isInf) "infinitive marker (‘to’ before base verb)"
                        else "subordinating conjunction (‘that’, triggers BIFF word order)"
                    ),
                cards = cardsForIds(if (isInf) "sv:form:NFIN" else "sv:conj:sub"),
                reading = if (isInf) "/ɔ/" else "/atː/",
                subpos = if (isInf) "inf_marker" else "bisats",
                morphemes = listOf(MorphemePiece(raw, if (isInf) "to" else "that", ap)),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = if (isInf) emptyList() else listOf("sv:v2_and_biff_inte"),
                    ),
            )
        )
    }

    private fun analyzeOm(raw: String, nextN: String): UniversalEntry {
        val nextIsSubj = nextN in OM_SUBJ_PRONS
        val op = if (nextIsSubj) "conj_sub" else "prep"
        val unote = firstUsageNote(svLex("om"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "om",
                pos = op,
                shortGloss = if (nextIsSubj) "if / whether" else "about / in [time]",
                senses =
                    listOf(
                        if (nextIsSubj) "conditional/interrogative subordinator (‘if / whether’)"
                        else "preposition (‘about / around / in [future delay]’)"
                    ),
                cards = enrichCards(emptyList(), "om", op),
                subpos = if (nextIsSubj) "bisats" else "",
                morphemes = listOf(MorphemePiece(raw, if (nextIsSubj) "if" else "about/in", op)),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            if (nextIsSubj) listOf("sv:v2_and_biff_inte") else emptyList(),
                    ),
            )
        )
    }

    private fun analyzeDenDetDe(raw: String, norm: String, nextN: String): UniversalEntry {
        val nextIsNom =
            svLex(nextN).any { it.pos == "adj" || it.pos == "noun" } ||
                svInfl(nextN).any { it.pos == "adj" || it.pos == "noun" }
        val dp = if (nextIsNom) "det" else "pron"
        val gTag = if (norm == "det") "n" else if (norm == "de") "pl" else "c"
        val gl =
            if (nextIsNom) "the"
            else if (norm == "det") "it (ett)" else if (norm == "de") "they" else "it (en)"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = norm,
                pos = dp,
                shortGloss = gl,
                senses =
                    listOf(
                        if (nextIsNom)
                            "front definite article (triggers double definiteness with adjective + suffixed noun!)"
                        else "3rd-person pronoun ($gl)"
                    ),
                cards = cardsForIds(if (nextIsNom) "sv:det:double_def" else "sv:pron:core"),
                reading = if (norm == "de" && !nextIsNom) "/dɔm/" else "",
                subpos = gTag,
                morphemes = listOf(MorphemePiece(raw, gl, dp)),
                features =
                    if (gTag == "c" || gTag == "n") mapOf("gen" to gTag) else mapOf("num" to "pl"),
                meta =
                    V2NotesConcepts(
                        extraConcepts =
                            if (nextIsNom) listOf("sv:suffixed_definite", "sv:en_vs_ett")
                            else listOf("sv:en_vs_ett")
                    ),
            )
        )
    }

    private fun analyzeAuxOrClosed(raw: String, norm: String): UniversalEntry? {
        VARA_HA_AUX_SV[norm]?.let { aux ->
            val tCid =
                when {
                    aux.features["form"] == "sup" -> "sv:form:SUP"
                    aux.features["form"] == "inf" -> "sv:form:NFIN"
                    aux.features["tense"] == "past" -> "sv:tense:PST"
                    else -> "sv:tense:PRS"
                }
            val unote = firstUsageNote(svLex(aux.lemma))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = aux.lemma,
                    pos = aux.pos,
                    shortGloss = aux.gloss,
                    senses = listOf("${aux.lemma} — ${aux.gloss}"),
                    cards = cardsForIds("sv:aux:core", tCid),
                    subpos = aux.features.values.firstOrNull().orEmpty(),
                    morphemes = listOf(MorphemePiece(raw, aux.gloss, aux.pos)),
                    features = aux.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = "verb",
                            extraConcepts =
                                if (aux.features["form"] == "sup") listOf("sv:supine_vs_participle")
                                else emptyList(),
                        ),
                )
            )
        }
        CLOSED_EXACT_SV[norm]?.let { cl ->
            val unote = firstUsageNote(svLex(cl.lemma)).ifEmpty { firstUsageNote(svLex(norm)) }
            val extraC =
                when {
                    cl.subpos == "modal" -> listOf("sv:modal_particles")
                    norm == "inte" -> listOf("sv:v2_and_biff_inte")
                    cl.subpos in setOf("c", "n", "refl c", "refl n") -> listOf("sv:en_vs_ett")
                    else -> emptyList()
                }
            val subTokens = cl.subpos.split(' ')
            val feats =
                when {
                    "c" in subTokens -> mapOf("gen" to "c")
                    "n" in subTokens -> mapOf("gen" to "n")
                    else -> emptyMap()
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = cl.lemma,
                    pos = cl.pos,
                    shortGloss = cl.gloss,
                    senses = listOf("${cl.gloss} (${cl.lemma})"),
                    cards = enrichCards(emptyList(), norm, cl.pos),
                    subpos = cl.subpos,
                    morphemes = listOf(MorphemePiece(raw, cl.gloss, cl.pos)),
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
        return null
    }

    private fun analyzeLexOrInfl(
        raw: String,
        norm: String,
        prevN: String,
        nextN: String,
    ): UniversalEntry? {
        val afterHar = prevN in setOf("har", "hade", "ha")
        val afterInfTrig = prevN in INF_TRIGS
        val afterDet = prevN in DET_PREVS
        val beforeNeutNoun =
            prevN == "ett" ||
                (nextN.isNotEmpty() && svLex(nextN).any { it.pos == "noun" && it.subpos == "n" })
        val bestLex = pickBestSvLex(norm, afterInfTrig, afterDet)
        val bestInfl = pickBestSvInfl(norm, afterHar, afterInfTrig, afterDet, beforeNeutNoun)
        if (
            bestInfl != null &&
                shouldUseSvInfl(
                    norm,
                    bestLex,
                    bestInfl,
                    afterHar,
                    afterInfTrig,
                    afterDet,
                    beforeNeutNoun,
                )
        ) {
            return buildInflEntry(raw, norm, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, norm, bestLex, bestInfl)
        return null
    }

    private fun pickBestSvLex(
        norm: String,
        afterInfTrig: Boolean,
        afterDet: Boolean,
    ): GrammarLexRow? =
        svLex(norm)
            .sortedWith(
                compareBy(
                    {
                        if (afterInfTrig && it.pos == "verb") 0
                        else if (afterDet && (it.pos == "noun" || it.pos == "adj")) 0 else 1
                    },
                    { it.freqRank },
                )
            )
            .firstOrNull()

    private fun pickBestSvInfl(
        norm: String,
        afterHar: Boolean,
        afterInfTrig: Boolean,
        afterDet: Boolean,
        beforeNeutNoun: Boolean,
    ): GrammarInflRow? =
        svInfl(norm)
            .sortedWith(
                compareBy(
                    { if (afterHar && "V.CVB" in it.features) 0 else 1 },
                    { if (afterInfTrig && it.pos == "verb" && "NFIN" in it.features) 0 else 1 },
                    { if (beforeNeutNoun && it.pos == "adj" && "NEUT" in it.features) 0 else 1 },
                    { if (afterDet && (it.pos == "noun" || it.pos == "adj")) 0 else 1 },
                    { if ("DEF" in it.features && it.pos == "noun") 0 else 1 },
                    { if (it.pos == "verb" && !afterDet) 0 else 1 },
                    { if ("IMP" !in it.features) 0 else 1 },
                )
            )
            .firstOrNull()

    private fun shouldUseSvInfl(
        norm: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterHar: Boolean,
        afterInfTrig: Boolean,
        afterDet: Boolean,
        beforeNeutNoun: Boolean,
    ): Boolean {
        val diffLemma = foldSv(bestInfl.lemma) != norm
        if (
            bestInfl.pos == "noun" &&
                diffLemma &&
                ("DEF" in bestInfl.features ||
                    "PL" in bestInfl.features ||
                    "GEN" in bestInfl.features)
        )
            return true
        if (beforeNeutNoun && bestInfl.pos == "adj" && diffLemma) return true
        if ((afterHar && "V.CVB" in bestInfl.features) || (afterInfTrig && bestInfl.pos == "verb"))
            return true
        if (bestLex == null) return true
        if (bestInfl.pos == "verb" && !afterDet && bestLex.pos !in NON_VERB_OVERRIDE_POS)
            return true
        return bestInfl.pos == "adj" && diffLemma && bestLex.pos !in setOf("adv", "prep", "conj")
    }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = svLex(foldSv(row.lemma))
        val base =
            lemLex.firstOrNull { it.pos == row.pos || it.pos == "propn" } ?: lemLex.firstOrNull()
        val isPropn =
            (base != null && base.pos == "propn") ||
                (row.lemma.isNotEmpty() && row.lemma[0].isUpperCase())
        val pos = if (isPropn) "propn" else row.pos
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val fr = humanSvFeats(row.features, norm)
        val fDict = LinkedHashMap(fr.features)
        if (
            pos == "noun" &&
                base != null &&
                (base.subpos == "c" || base.subpos == "n") &&
                "gen" !in fDict
        ) {
            fDict["gen"] = base.subpos
        }
        val morphs =
            if (pos == "noun" && (fDict["def"] == "def" || fDict["case"] == "gen")) {
                decomposeDefMorphemes(raw, row.lemma, short, fDict)
            } else {
                listOf(
                    MorphemePiece(
                        raw,
                        if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                        pos,
                    )
                )
            }
        val reading =
            if (base != null && row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT))
                base.reading
            else ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = enrichCards(cardsForIds(fr.cardIds), norm, pos),
                reading = reading,
                subpos = fr.label,
                morphemes = morphs,
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = svInflExtraConcepts(fDict),
                    ),
            )
        )
    }

    private fun svInflExtraConcepts(fDict: Map<String, String>): List<String> {
        val extraC = mutableListOf<String>()
        when {
            fDict["def"] == "def" -> extraC += "sv:suffixed_definite"
            fDict["form"] == "sup" || fDict["form"] == "ptcp" -> extraC += "sv:supine_vs_participle"
            fDict["voice"] != null -> extraC += "sv:s_passive_and_deponents"
        }
        if (fDict["gen"] == "c" || fDict["gen"] == "n") extraC += "sv:en_vs_ett"
        return extraC
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val isGendered = row.subpos == "c" || row.subpos == "n"
        var fDict: Map<String, String> =
            if (isGendered)
                mapOf("gen" to row.subpos, "article" to if (row.subpos == "n") "ett" else "en")
            else emptyMap()
        var cards = emptyList<UniversalCard>()
        var fLbl = if (isGendered) "${if (row.subpos == "n") "ett" else "en"}-ord" else row.subpos
        if (row.pos == "verb" && bestInfl != null && bestInfl.pos == "verb") {
            val fr = humanSvFeats(bestInfl.features, norm)
            fDict = fr.features
            cards = cardsForIds(fr.cardIds)
            fLbl = fr.label
        }
        val extraC = if (row.pos == "noun" && isGendered) listOf("sv:en_vs_ett") else emptyList()
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enrichCards(cards, norm, row.pos),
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

    private fun tryCompound(raw: String, norm: String): UniversalEntry? {
        val (pieces, tailSuf) = splitCompound(norm) ?: return null
        val head = pieces.last().second
        val hGen = if (head.subpos == "c" || head.subpos == "n") head.subpos else "c"
        val art = if (hGen == "n") "ett" else "en"
        val morphs = pieces.map { (s, r) -> MorphemePiece(s, r.shortGloss, r.pos) }.toMutableList()
        val cids = mutableListOf("sv:pos:compound")
        val fd = LinkedHashMap<String, String>()
        fd["compound"] = "yes"
        fd["gen"] = hGen
        if (tailSuf in setOf("en", "et", "na", "ens", "ets", "arnas", "ernas", "ornas")) {
            fd["def"] = "def"
            cids.add(0, "sv:noun:def")
            val defForm =
                if (tailSuf.endsWith("s") && tailSuf.length > 1) tailSuf.trimEnd('s') else tailSuf
            morphs += MorphemePiece(defForm, "the", "suffix")
        }
        if (tailSuf.endsWith("s")) {
            fd["case"] = "gen"
            cids += "sv:noun:gen"
            morphs += MorphemePiece("s", "’s (gen.)", "suffix")
        }
        val lemC = if (tailSuf.isNotEmpty()) norm.dropLast(tailSuf.length) else norm
        val extraC = mutableListOf("sv:compound_nouns", "sv:en_vs_ett")
        if (fd["def"] == "def") extraC += "sv:suffixed_definite"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = lemC,
                pos = "noun",
                shortGloss = "${pieces.first().second.shortGloss} ${head.shortGloss}".take(18),
                senses = pieces.map { (s, r) -> "$s: ${r.shortGloss}" },
                cards = cardsForIds(cids),
                subpos = "compound ($art)${if (tailSuf.isNotEmpty()) " + -$tailSuf" else ""}",
                morphemes = morphs,
                features = fd,
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Swedish compound: ${pieces.joinToString(" + ") { it.first }} ($art-word from head ${head.lemma}).",
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun trySuffixOrProper(raw: String, norm: String, depth: Int): UniversalEntry? {
        if (depth < 2 && '-' in norm) {
            val headNum = norm.substringBefore('-')
            if (isAsciiDigits(headNum)) {
                val rhsHit = analyzeWord(raw.substringAfter('-'), "", "", depth = depth + 1)
                if (rhsHit != null) {
                    return rhsHit.copy(
                        surface = raw,
                        lemma = "${raw.substringBefore('-')}-${rhsHit.lemma}",
                    )
                }
            }
        }
        for (rule in SUFFIX_FALLBACKS_SV) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 3) continue
            val st = norm.dropLast(rule.suffix.length)
            val adds = if (rule.suffix == "orna") listOf("", "a") else listOf("")
            for (add in adds) {
                val b = svLex(st + add).firstOrNull { it.pos in rule.wantPos } ?: continue
                val sufGloss =
                    if ("def" in rule.features) "the"
                    else if ("case" in rule.features) "’s" else "agr."
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = b.pos,
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds(rule.cardId),
                        subpos = "-${rule.suffix}",
                        morphemes =
                            listOf(
                                MorphemePiece(
                                    raw.dropLast(rule.suffix.length),
                                    b.shortGloss,
                                    b.pos,
                                ),
                                MorphemePiece(rule.suffix, sufGloss, "suffix"),
                            ),
                        features = rule.features,
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Inflected Swedish form (-${rule.suffix}) of ${b.lemma}.",
                                extraConcepts =
                                    if ("def" in rule.features) listOf("sv:suffixed_definite")
                                    else emptyList(),
                            ),
                    )
                )
            }
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            val isGen = raw.endsWith("s") && raw.length >= 4 && !raw.endsWith("ss")
            val baseName = if (isGen) raw.dropLast(1) else raw
            val cids =
                if (isGen) listOf("sv:pos:propn_num", "sv:noun:gen") else listOf("sv:pos:propn_num")
            val morphs =
                if (isGen)
                    listOf(
                        MorphemePiece(baseName, baseName, "propn"),
                        MorphemePiece("s", "’s", "suffix"),
                    )
                else listOf(MorphemePiece(raw, raw.take(18), "propn"))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = baseName,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses =
                        listOf("proper name ($baseName)" + if (isGen) " + possessive -s" else ""),
                    cards = cardsForIds(cids),
                    subpos = if (isGen) "gen" else "name",
                    morphemes = morphs,
                    features = if (isGen) mapOf("case" to "gen") else emptyMap(),
                )
            )
        }
        return null
    }

    companion object {
        private val COMMON_INF_VERBS =
            setOf(
                "vara",
                "ha",
                "bli",
                "kunna",
                "gå",
                "komma",
                "se",
                "få",
                "göra",
                "ta",
                "säga",
                "bo",
                "må",
                "ses",
                "höras",
                "hinna",
                "förstå",
            )
        private val ATT_INF_PREVS =
            setOf("för", "utan", "genom", "kommer", "håller", "kul", "bra", "svårt", "lätt")
        private val OM_SUBJ_PRONS =
            setOf("jag", "du", "han", "hon", "hen", "den", "det", "vi", "ni", "de", "dom", "man")
        private val INF_TRIGS =
            setOf(
                "ska",
                "skall",
                "skulle",
                "kan",
                "kunde",
                "vill",
                "ville",
                "måste",
                "bör",
                "borde",
                "att",
            )
        private val DET_PREVS =
            setOf(
                "en",
                "ett",
                "den",
                "det",
                "de",
                "min",
                "mitt",
                "mina",
                "din",
                "ditt",
                "dina",
                "sin",
                "sitt",
                "sina",
                "vår",
                "vårt",
                "våra",
                "ingen",
                "inget",
                "inga",
                "varje",
                "denna",
                "detta",
                "dessa",
            )
        private val NON_VERB_OVERRIDE_POS =
            setOf("prep", "conj", "det", "pron", "adv", "intj", "noun")
    }
}
