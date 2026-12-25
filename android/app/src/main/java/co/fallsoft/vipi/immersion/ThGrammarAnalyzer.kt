package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ThGrammarRules.CLASSIFIERS_TH
import co.fallsoft.vipi.immersion.ThGrammarRules.CLOSED_TH
import co.fallsoft.vipi.immersion.ThGrammarRules.NUMERALS_TH
import co.fallsoft.vipi.immersion.ThGrammarRules.TH_ATTRIBUTION
import co.fallsoft.vipi.immersion.ThGrammarRules.TH_PUNCT_RE
import co.fallsoft.vipi.immersion.ThGrammarRules.TH_SCRIPT_CHUNK_RE
import co.fallsoft.vipi.immersion.ThGrammarRules.foldTh
import co.fallsoft.vipi.immersion.ThGrammarRules.isThaiOrAsciiDigits
import co.fallsoft.vipi.immersion.ThGrammarRules.romanizeThRtgs
import co.fallsoft.vipi.immersion.ThGrammarRules.tccBoundaries
import co.fallsoft.vipi.immersion.ThGrammarRules.translateThaiDigits
import java.io.File
import java.util.Locale
import kotlin.math.log10

/**
 * Offline Thai (`th`, unspaced abugida Viterbi segmenter + RTGS romanizer) grammar & concept-graph
 * analyzer backed by `vipi-grammar-db-2`.
 */
internal class ThGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = TH_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("th", dbFile))

    private val wordRanks: Map<String, Int>
    private val maxWordLen: Int

    init {
        val ranks = loadSurfMinFreqRanks()
        for (w in CLOSED_TH.keys) ranks.putIfAbsent(w, 40)
        for (w in CLASSIFIERS_TH.keys) ranks.putIfAbsent(w, 120)
        wordRanks = ranks
        maxWordLen = minOf(ranks.keys.maxOfOrNull { it.length } ?: 16, 24)
    }

    override fun explain(text: String): UniversalMessage {
        val rawItems = tokenizeThai(text)
        val wordIdxs = rawItems.indices.filter { rawItems[it].kind in WORD_OR_ASCII }
        val prevMap = HashMap<Int, String>(wordIdxs.size)
        val nextMap = HashMap<Int, String>(wordIdxs.size)
        for ((k, wi) in wordIdxs.withIndex()) {
            if (k > 0) prevMap[wi] = rawItems[wordIdxs[k - 1]].raw
            if (k + 1 < wordIdxs.size) nextMap[wi] = rawItems[wordIdxs[k + 1]].raw
        }

        val tokens = ArrayList<UniversalToken>(rawItems.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        var lastReading = ""
        for ((idx, item) in rawItems.withIndex()) {
            lastReading =
                processRawItem(
                    item = item,
                    prevW = prevMap[idx].orEmpty(),
                    nextW = nextMap[idx].orEmpty(),
                    lastReading = lastReading,
                    tokens = tokens,
                    regFlags = regFlags,
                )
        }

        val compactText = foldTh(text)
        val phrases =
            matchPhrases(tokJoined = "", rawJoined = compactText, rawSubstringMatch = true)
        val wToks = tokens.filter { it.kind == "word" }
        val surfs = wToks.map { it.raw }
        val poses = wToks.map { it.primary?.pos.orEmpty() }
        val constructions = detectConstructions(surfs, poses)
        val hasPolite = surfs.any { it in POLITE_STATUS_WORDS }
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasPolite -> "polite"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun tokenizeThai(text: String): List<V2RawPiece> =
        scanStandardChunks(text, TH_SCRIPT_CHUNK_RE) { v, st, en ->
            when {
                TH_PUNCT_RE.matches(v) -> listOf(V2RawPiece("punct", v, st, en))
                v == "ๆ" || v == "ฯลฯ" -> listOf(V2RawPiece("word", v, st, en))
                v[0] in '\u0E01'..'\u0E4E' -> {
                    val segs = segmentThaiChunk(v)
                    val out = ArrayList<V2RawPiece>(segs.size)
                    var cur = st
                    for (seg in segs) {
                        val endCur = cur + seg.length
                        out += V2RawPiece("word", seg, cur, endCur)
                        cur = endCur
                    }
                    out
                }
                v[0].isLetterOrDigit() -> listOf(V2RawPiece("ascii", v, st, en))
                else -> listOf(V2RawPiece("other", v, st, en))
            }
        }

    private fun wordScore(sub: String, rk: Int): Double {
        val len = sub.length
        var score = (len * 3.15) - log10((maxOf(rk, 1) + 8).toDouble()) * 1.45 - 2.35
        if (sub in CLOSED_TH || sub in CLASSIFIERS_TH) score += 1.45
        if (len == 1 && rk > 3000) score -= 3.5
        return score
    }

    private fun segmentThaiChunk(chunk: String): List<String> {
        val n = chunk.length
        if (n == 0) return emptyList()
        if (n <= 4 && chunk in CLOSED_TH && chunk in wordRanks) return listOf(chunk)

        val valid = tccBoundaries(chunk)
        val dpScore = DoubleArray(n + 1) { -1e18 }
        val dpPrev = IntArray(n + 1) { -1 }
        val dpKnown = BooleanArray(n + 1)
        dpScore[0] = 0.0

        for (i in 0 until n) {
            if (!valid[i] || dpScore[i] <= -1e17) continue
            val baseS = dpScore[i]
            val lim = minOf(n, i + maxWordLen)
            for (j in (i + 1)..lim) {
                if (!valid[j]) continue
                val sub = chunk.substring(i, j)
                val rk = wordRanks[sub] ?: continue
                val sc = baseS + wordScore(sub, rk)
                if (sc > dpScore[j]) {
                    dpScore[j] = sc
                    dpPrev[j] = i
                    dpKnown[j] = true
                }
            }
            var nxt = i + 1
            while (nxt < n && !valid[nxt]) nxt += 1
            val unkSc = baseS - 6.5 - (0.3 * (nxt - i))
            if (unkSc > dpScore[nxt]) {
                dpScore[nxt] = unkSc
                dpPrev[nxt] = i
                dpKnown[nxt] = false
            }
        }
        return backtrackSegments(chunk, dpPrev, dpKnown)
    }

    private fun backtrackSegments(
        chunk: String,
        dpPrev: IntArray,
        dpKnown: BooleanArray,
    ): List<String> {
        val rawSegs = mutableListOf<Pair<String, Boolean>>()
        var cur = chunk.length
        while (cur > 0) {
            val prv = maxOf(dpPrev[cur], 0)
            rawSegs += chunk.substring(prv, cur) to dpKnown[cur]
            cur = prv
        }
        rawSegs.reverse()
        val merged = ArrayList<String>(rawSegs.size)
        val buf = StringBuilder()
        for ((seg, known) in rawSegs) {
            if (known) {
                if (buf.isNotEmpty()) {
                    merged += buf.toString()
                    buf.clear()
                }
                merged += seg
            } else {
                buf.append(seg)
            }
        }
        if (buf.isNotEmpty()) merged += buf.toString()
        return merged
    }

    private fun processRawItem(
        item: V2RawPiece,
        prevW: String,
        nextW: String,
        lastReading: String,
        tokens: MutableList<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): String {
        if (item.kind == "ascii") return processAsciiItem(item, lastReading, tokens, regFlags)
        if (item.kind != "word") {
            tokens += UniversalToken(item.kind, item.raw, item.startUtf16, item.endUtf16)
            return lastReading
        }
        val rm = support.regMarkers[item.raw]
        if (rm != null) regFlags += rm.copy(surface = item.raw)
        val prim = analyzeThaiWord(item.raw, prevW, nextW, lastReading)
        tokens +=
            UniversalToken(
                kind = "word",
                raw = item.raw,
                startUtf16 = item.startUtf16,
                endUtf16 = item.endUtf16,
                resolved = true,
                chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
                primary = prim,
            )
        return prim.reading.ifEmpty { lastReading }
    }

    private fun processAsciiItem(
        item: V2RawPiece,
        lastReading: String,
        tokens: MutableList<UniversalToken>,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): String {
        val valRaw = item.raw
        val low = valRaw.lowercase(Locale.ROOT).trimEnd('+')
        val isLaugh = "555" in low && low.all { it == '5' }
        val rm = support.regMarkers[low] ?: if (isLaugh) support.regMarkers["555"] else null
        if (rm != null) {
            regFlags += rm.copy(surface = valRaw)
            val cards = cardsForTh(valRaw, "intj", "", "")
            val rtgs = if ("555" in low) "ha".repeat(minOf(low.length, 5)) else low
            val gloss = if ("555" in low) "hahaha (Thai 5=ห้า)" else rm.stdEquiv
            val prim =
                buildEntry(
                    V2EntrySpec(
                        surface = valRaw,
                        lemma = rm.stdEquiv,
                        pos = "intj",
                        shortGloss = gloss,
                        senses = listOf(rm.note),
                        cards = cards,
                        reading = rtgs,
                        subpos = "chat",
                        morphemes = listOf(MorphemePiece(valRaw, rm.stdEquiv, "intj")),
                        features = mapOf("register" to "chat"),
                        meta =
                            V2NotesConcepts(
                                extraNote = rm.note,
                                extraConcepts = listOf("core:register"),
                            ),
                    )
                )
            tokens +=
                UniversalToken(
                    kind = "word",
                    raw = valRaw,
                    startUtf16 = item.startUtf16,
                    endUtf16 = item.endUtf16,
                    resolved = true,
                    chatNotes = listOf(rm.note),
                    primary = prim,
                )
            return rtgs
        }
        if (isThaiOrAsciiDigits(valRaw)) {
            val cards = cardsForTh(valRaw, "num", "", "")
            val prim =
                buildEntry(
                    V2EntrySpec(
                        surface = valRaw,
                        lemma = valRaw,
                        pos = "num",
                        shortGloss = valRaw,
                        senses = listOf("number $valRaw"),
                        cards = cards,
                        reading = valRaw,
                        subpos = "digit",
                        morphemes = listOf(MorphemePiece(valRaw, valRaw, "num")),
                    )
                )
            tokens +=
                UniversalToken(
                    kind = "word",
                    raw = valRaw,
                    startUtf16 = item.startUtf16,
                    endUtf16 = item.endUtf16,
                    resolved = true,
                    primary = prim,
                )
            return valRaw
        }
        tokens += UniversalToken("other", valRaw, item.startUtf16, item.endUtf16)
        return lastReading
    }

    private fun cardsForTh(
        surf: String,
        pos: String,
        prevW: String,
        nextW: String,
    ): List<UniversalCard> {
        val cids = mutableListOf<String>()
        CLOSED_TH[surf]?.let { cids += it.cardId }
        val isClCtx = prevW in NUMERALS_TH || nextW in CL_FOLLOW_WORDS || isThaiOrAsciiDigits(prevW)
        if (surf in CLASSIFIERS_TH && isClCtx) cids.add(0, "th:cl:core")
        if (
            (surf.startsWith("การ") || surf.startsWith("ความ")) &&
                surf.length >= 5 &&
                surf !in DERIV_SKIP_WORDS &&
                "th:deriv:kan_khwam" !in cids
        ) {
            cids += "th:deriv:kan_khwam"
        }
        if (cids.isEmpty()) cids += FALLBACK_CARDS[pos] ?: "th:pos:noun"
        return cardsForIds(cids)
    }

    private fun analyzeThaiWord(
        surf: String,
        prevW: String,
        nextW: String,
        prevReading: String,
    ): UniversalEntry {
        if (surf == "ๆ") return buildYamokEntry(surf, prevW, prevReading)
        analyzeClassifierTh(surf, prevW, nextW)?.let {
            return it
        }
        analyzeClosedTh(surf, prevW, nextW)?.let {
            return it
        }
        analyzeLexiconTh(surf, prevW, nextW)?.let {
            return it
        }
        analyzeNominalizedTh(surf, prevW, nextW)?.let {
            return it
        }
        return analyzeDigitsOrOovTh(surf, prevW, nextW)
    }

    private fun buildYamokEntry(surf: String, prevW: String, prevReading: String): UniversalEntry {
        val rd = prevReading.ifEmpty { "mai yamok" }
        val gl = if (prevW.isNotEmpty()) "×2 ($prevW)" else "repeat word (2×)"
        return buildEntry(
            V2EntrySpec(
                surface = surf,
                lemma = "ๆ",
                pos = "part",
                shortGloss = gl.take(20),
                senses =
                    listOf("ไม้ยมก (mai yamok): repeats preceding word ‘$prevW’ ($prevW$prevW)"),
                cards = cardsForIds("th:part:yamok"),
                reading = rd,
                subpos = "redup",
                morphemes = listOf(MorphemePiece("ๆ", "repeat ×2", "redup")),
                features = mapOf("redup" to "mai_yamok"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Pronounce ‘$prevW’ twice ($rd $rd).",
                        extraConcepts = listOf("th:passive_thuk_don_yamok"),
                    ),
            )
        )
    }

    private fun analyzeClassifierTh(surf: String, prevW: String, nextW: String): UniversalEntry? {
        val spec = CLASSIFIERS_TH[surf] ?: return null
        val isClCtx = prevW in NUMERALS_TH || isThaiOrAsciiDigits(prevW) || nextW in CL_FOLLOW_WORDS
        if (!isClCtx && surf !in ALWAYS_CLASSIFIERS) return null
        val unote = firstUsageNote(queryLexThai(surf))
        val cards = cardsForTh(surf, "classifier", prevW, nextW)
        return buildEntry(
            V2EntrySpec(
                surface = surf,
                lemma = surf,
                pos = "classifier",
                shortGloss = spec.desc.substringBefore(" / ").take(20),
                senses = listOf(spec.desc),
                cards = cards,
                reading = spec.rtgs,
                subpos = "ลักษณนาม",
                morphemes =
                    listOf(MorphemePiece(surf, spec.desc.substringBefore(' '), "classifier")),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts =
                            listOf("th:classifiers_postnominal", "th:unspaced_abugida_tones"),
                    ),
            )
        )
    }

    private fun analyzeClosedTh(surf: String, prevW: String, nextW: String): UniversalEntry? {
        val spec = CLOSED_TH[surf] ?: return null
        var cpos = spec.pos
        var cgl = spec.gloss
        if ((surf == "ไป" || surf == "มา") && (prevW.isEmpty() || prevW in MAIN_VERB_DIR_PREV)) {
            cpos = "verb"
            cgl = if (surf == "ไป") "go" else "come"
        }
        val unote = firstUsageNote(queryLexThai(surf))
        val cards = cardsForTh(surf, cpos, prevW, nextW)
        return buildEntry(
            V2EntrySpec(
                surface = surf,
                lemma = surf,
                pos = cpos,
                shortGloss = cgl,
                senses = listOf(cgl),
                cards = cards,
                reading = spec.rtgs,
                subpos = spec.subpos,
                morphemes = listOf(MorphemePiece(surf, cgl, cpos)),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("th:unspaced_abugida_tones"),
                    ),
            )
        )
    }

    private fun analyzeLexiconTh(surf: String, prevW: String, nextW: String): UniversalEntry? {
        val top = queryLexThai(surf).firstOrNull() ?: return null
        val rtgs = top.reading.ifEmpty { romanizeThRtgs(surf) }
        val short = top.shortGloss.ifEmpty { rtgs }
        val pos = top.pos.ifEmpty { "noun" }
        var morphs = listOf(MorphemePiece(surf, top.shortGloss, top.pos))
        if ((surf.startsWith("การ") || surf.startsWith("ความ")) && surf.length >= 5) {
            val pref = if (surf.startsWith("การ")) "การ" else "ความ"
            val base = surf.substring(pref.length)
            val bTop = queryLexThai(base).firstOrNull()
            if (bTop != null) {
                morphs =
                    listOf(
                        MorphemePiece(
                            pref,
                            if (pref == "การ") "action noun" else "abstract -ness",
                            "prefix",
                        ),
                        MorphemePiece(base, bTop.shortGloss, bTop.pos),
                    )
            }
        }
        val cards = cardsForTh(surf, top.pos, prevW, nextW)
        val senses = splitSenses(top.senses, 3).ifEmpty { listOf(short) }
        return buildEntry(
            V2EntrySpec(
                surface = surf,
                lemma = top.lemma.ifEmpty { surf },
                pos = pos,
                shortGloss = short,
                senses = senses,
                cards = cards,
                reading = rtgs,
                subpos = top.subpos,
                morphemes = morphs,
                meta =
                    V2NotesConcepts(
                        usageNotes = top.usageNotes,
                        extraNote = top.preferredNote,
                        conceptPos = top.pos,
                        extraConcepts = listOf("th:unspaced_abugida_tones"),
                    ),
            )
        )
    }

    private fun analyzeNominalizedTh(surf: String, prevW: String, nextW: String): UniversalEntry? {
        for ((pref, prtgs, pgl) in NOMINALIZER_PREFIXES) {
            if (!surf.startsWith(pref) || surf.length <= pref.length + 1) continue
            val base = surf.substring(pref.length)
            val b = queryLexThai(base).firstOrNull() ?: continue
            val brtgs = b.reading.ifEmpty { romanizeThRtgs(base) }
            val cards = cardsForTh(surf, "noun", prevW, nextW)
            return buildEntry(
                V2EntrySpec(
                    surface = surf,
                    lemma = surf,
                    pos = if (pref == "การ") "verb" else "noun",
                    shortGloss = "${b.shortGloss} (noun)".take(20),
                    senses = listOf("nominalized form of $base (${b.shortGloss})"),
                    cards = cards,
                    reading = prtgs + brtgs,
                    subpos = "nominalized",
                    morphemes =
                        listOf(
                            MorphemePiece(pref, pgl, "prefix"),
                            MorphemePiece(base, b.shortGloss, b.pos),
                        ),
                    features = mapOf("deriv" to pref),
                    meta =
                        V2NotesConcepts(
                            extraNote = "$pref + $base (${b.shortGloss}).",
                            conceptPos = "noun",
                            extraConcepts = listOf("th:unspaced_abugida_tones"),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeDigitsOrOovTh(surf: String, prevW: String, nextW: String): UniversalEntry {
        val asciiNum = translateThaiDigits(surf)
        if (isAsciiDigits(asciiNum)) {
            return buildEntry(
                V2EntrySpec(
                    surface = surf,
                    lemma = surf,
                    pos = "num",
                    shortGloss = asciiNum,
                    senses = listOf("Thai numeral $asciiNum"),
                    cards = cardsForTh(surf, "num", prevW, nextW),
                    reading = asciiNum,
                    subpos = "digit",
                    morphemes = listOf(MorphemePiece(surf, asciiNum, "num")),
                )
            )
        }
        val rtgsOov = romanizeThRtgs(surf)
        return buildEntry(
            V2EntrySpec(
                surface = surf,
                lemma = surf,
                pos = "propn",
                shortGloss = rtgsOov,
                senses = listOf("Thai name / loanword ($rtgsOov)"),
                cards = cardsForTh(surf, "propn", prevW, nextW),
                reading = rtgsOov,
                subpos = "oov",
                morphemes = listOf(MorphemePiece(surf, rtgsOov, "propn")),
                meta = V2NotesConcepts(extraConcepts = listOf("th:unspaced_abugida_tones")),
            )
        )
    }

    private fun detectConstructions(surfs: List<String>, poses: List<String>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val n = surfs.size
        for (i in 0 until n) {
            appendSingleTokenConstructions(surfs, i, n, out)
            appendPhraseConstructions(surfs, poses, i, n, out)
        }
        return out
    }

    private fun appendSingleTokenConstructions(
        surfs: List<String>,
        i: Int,
        n: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val s = surfs[i]
        if (s in POLITE_PARTICLES) {
            val gender =
                when {
                    "ครับ" in s -> "male"
                    s == "ค่ะ" -> "female statement"
                    else -> "female question/softener"
                }
            out +=
                ClauseBracket(
                    "politeness_particle",
                    s,
                    "Gendered politeness particle $s ($gender)",
                    s,
                    "‘$s’ marks speaker politeness ($gender).",
                )
        }
        if (s in PRE_ASPECT_MARKERS && i + 1 < n) {
            val nxt = surfs[i + 1]
            out +=
                ClauseBracket(
                    "aspect_marker",
                    s,
                    "Pre-verbal aspect/irrealis marker ‘$s’",
                    "$s$nxt",
                    "Frames invariant verb ‘$nxt’ for aspect/time.",
                )
        }
        if (s == "แล้ว" && i > 0) {
            out +=
                ClauseBracket(
                    "completion_laeo",
                    "แล้ว",
                    "Post-verbal completion / new-state ‘แล้ว’",
                    "${surfs[i - 1]}แล้ว",
                    "Signals completed action or a new current situation (‘already / now’).",
                )
        }
        if ((s == "ถูก" || s == "โดน") && i + 1 < n) {
            val nxt = surfs[i + 1]
            out +=
                ClauseBracket(
                    "passive_thuk_don",
                    "$s pass.",
                    "Adversative passive construction ($s)",
                    "$s$nxt",
                    "‘$s’ marks passive voice (typically an unwanted or impactful experience).",
                )
        }
        if (s == "ๆ" && i > 0) {
            val prv = surfs[i - 1]
            out +=
                ClauseBracket(
                    "mai_yamok_reduplication",
                    "ๆ (2×)",
                    "ไม้ยมก (mai yamok) reduplication ($prv ๆ)",
                    "${prv}ๆ",
                    "Symbol ‘ๆ’ doubles ‘$prv’ to modify manner or intensity.",
                )
        }
    }

    private fun appendPhraseConstructions(
        surfs: List<String>,
        poses: List<String>,
        i: Int,
        n: Int,
        out: MutableList<ClauseBracket>,
    ) {
        val s = surfs[i]
        val prevIsNum = i > 0 && (surfs[i - 1] in NUMERALS_TH || isThaiOrAsciiDigits(surfs[i - 1]))
        val nextIsDem = i + 1 < n && surfs[i + 1] in DEM_WORDS
        if (s in CLASSIFIERS_TH && (prevIsNum || nextIsDem)) {
            val spanS = if (prevIsNum) "${surfs[i - 1]}$s" else "$s${surfs[i + 1]}"
            out +=
                ClauseBracket(
                    "classifier_phrase",
                    "CL $s",
                    "Post-nominal Thai classifier phrase ($s)",
                    spanS,
                    "Thai puts the head noun first, followed by numeral/demonstrative + classifier ‘$s’.",
                )
        }
        if (
            i + 2 < n &&
                poses[i] == "verb" &&
                (surfs[i + 1] == "ไป" || surfs[i + 1] == "มา") &&
                (poses[i + 2] == "verb" || surfs[i + 2] == "ให้")
        ) {
            val span = "${surfs[i]}${surfs[i + 1]}${surfs[i + 2]}"
            out +=
                ClauseBracket(
                    "serial_verb_construction",
                    "SVC",
                    "Serial verb construction ($span)",
                    span,
                    "Chains action ‘${surfs[i]}’ + directional ‘${surfs[i + 1]}’ + purpose/action ‘${surfs[i + 2]}’ in one seamless event.",
                )
        }
    }

    companion object {
        private val WORD_OR_ASCII = setOf("word", "ascii")
        private val CL_FOLLOW_WORDS = setOf("นี้", "นั้น", "โน้น", "หนึ่ง", "ไหน")
        private val DEM_WORDS = setOf("นี้", "นั้น", "โน้น")
        private val ALWAYS_CLASSIFIERS = setOf("เล่ม", "อัน", "คัน", "แห่ง")
        private val DERIV_SKIP_WORDS = setOf("การบ้าน", "การเมือง", "ความจริง")
        private val POLITE_PARTICLES = setOf("ครับ", "ค่ะ", "คะ", "นะครับ", "นะคะ")
        private val POLITE_STATUS_WORDS = setOf("ครับ", "ค่ะ", "คะ", "นะครับ", "นะคะ", "กรุณา")
        private val PRE_ASPECT_MARKERS = setOf("กำลัง", "จะ", "เคย", "เพิ่ง")
        private val MAIN_VERB_DIR_PREV =
            setOf(
                "ฉัน",
                "ผม",
                "คุณ",
                "เรา",
                "เขา",
                "จะ",
                "อยาก",
                "ต้อง",
                "เคย",
                "ไม่ได้",
                "ไม่",
                "กำลัง",
                "ก็",
            )
        private val NOMINALIZER_PREFIXES =
            listOf(
                Triple("การ", "kan", "nominalizer (-ing/-tion)"),
                Triple("ความ", "khwam", "abstract (-ness)"),
            )
        private val FALLBACK_CARDS =
            mapOf(
                "part" to "th:sfp:na_cha_loei",
                "aux" to "th:modal:dai_tong",
                "classifier" to "th:cl:core",
                "pron" to "th:pron:register",
                "det" to "th:syntax:thi_khong",
                "prep" to "th:prep:core",
                "conj" to "th:conj:ko_lae",
                "conj_sub" to "th:conj:ko_lae",
                "adj" to "th:pos:adj",
                "adv" to "th:pos:adv_num",
                "num" to "th:pos:adv_num",
                "intj" to "th:sfp:na_cha_loei",
                "verb" to "th:pos:verb",
                "propn" to "th:pos:noun",
                "noun" to "th:pos:noun",
            )
    }
}
