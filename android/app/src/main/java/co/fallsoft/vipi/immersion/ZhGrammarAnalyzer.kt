package co.fallsoft.vipi.immersion

import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.max
import org.json.JSONObject

/** Offline Mandarin Chinese (`zh`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class ZhGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("zh", dbFile))

    override val lang = "zh"
    override val isRtl = false
    override val attribution =
        "CC-CEDICT (CC BY-SA 4.0) · Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun zhLex(surf: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf = ?
               ORDER BY CASE WHEN extra_json LIKE '%"card_id"%' THEN 0 WHEN pos IN ('part','classifier') THEN 0 ELSE 1 END,
                 CASE WHEN short_gloss = '' OR short_gloss LIKE 'abbr.%' OR short_gloss LIKE 'surname %' OR short_gloss LIKE 'used in %' OR short_gloss LIKE 'unofficial %' OR (reading GLOB '[A-Z]*' AND pos != 'propn') THEN 1 ELSE 0 END,
                 freq_rank ASC LIMIT 6""",
            arrayOf(surf),
            "zh:$surf",
        )

    override fun explain(text: String): UniversalMessage {
        val tokens = mutableListOf<UniversalToken>()
        val flags = mutableListOf<UniversalRegisterFlag>()
        for ((isProt, seg, basePos) in GrammarDbSupport.splitProtected(text)) {
            if (isProt) {
                tokens += UniversalToken("protected", seg, basePos, basePos + seg.length)
                continue
            }
            tokenizeZhSegment(seg, basePos, tokens, flags)
        }
        val phrs =
            support.phrases
                .filter { it.pattern in text }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val constrs = detectZhConstructions(tokens)
        return UniversalMessage(
            "zh",
            false,
            text,
            if (flags.isNotEmpty()) "chat_slang_detected" else "standard",
            flags,
            phrs,
            constrs,
            GrammarDbSupport.buildOcc(tokens),
            tokens,
        )
    }

    private fun tokenizeZhSegment(
        seg: String,
        basePos: Int,
        tokens: MutableList<UniversalToken>,
        flags: MutableList<UniversalRegisterFlag>,
    ) {
        for (m in TOKEN_RE.findAll(seg)) {
            val v = m.value
            val pos = basePos + m.range.first
            if (v.isBlank()) continue
            when {
                PUNCT_RE.matches(v) -> tokens += UniversalToken("punct", v, pos, pos + v.length)
                ALNUM_RE.matches(v) -> {
                    val rm = support.regMarkers[v.lowercase(Locale.ROOT)] ?: support.regMarkers[v]
                    if (rm != null) flags += rm.copy(surface = v)
                    tokens +=
                        UniversalToken(
                            if (rm != null) "word" else "other",
                            v,
                            pos,
                            pos + v.length,
                            resolved = rm != null,
                            chatNotes = rm?.let { listOf(it.note) }.orEmpty(),
                            primary =
                                rm?.let {
                                    UniversalEntry(
                                        v,
                                        "",
                                        it.stdEquiv,
                                        listOf(it.note),
                                        it.stdEquiv,
                                        "slang",
                                        "net",
                                        listOf(MorphemePiece(v, it.stdEquiv, "slang")),
                                        emptyMap(),
                                        emptyMap(),
                                        emptyList(),
                                        it.note,
                                        emptyList(),
                                        listOf("core:register"),
                                    )
                                },
                        )
                }
                v.any { it in '\u4E00'..'\u9FFF' } -> segmentHanSpan(v, pos, tokens, flags)
                else -> tokens += UniversalToken("other", v, pos, pos + v.length)
            }
        }
    }

    private fun segmentHanSpan(
        v: String,
        pos: Int,
        tokens: MutableList<UniversalToken>,
        flags: MutableList<UniversalRegisterFlag>,
    ) {
        val dpScore = DoubleArray(v.length + 1) { -1e18 }
        val dpPrev = IntArray(v.length + 1) { -1 }
        val dpEntry = arrayOfNulls<UniversalEntry>(v.length + 1)
        dpScore[0] = 0.0
        for (i in v.indices) {
            if (dpScore[i] <= -1e17) continue
            for (len in minOf(5, v.length - i) downTo 1) {
                val sub = v.substring(i, i + len)
                zhLex(sub).firstOrNull()?.let { top ->
                    evaluateZhCandidate(sub, len, i, top, dpScore, dpPrev, dpEntry)
                }
            }
            if (dpScore[i] - 8.0 > dpScore[i + 1]) {
                dpScore[i + 1] = dpScore[i] - 8.0
                dpPrev[i + 1] = i
                dpEntry[i + 1] = null
            }
        }
        val segs = mutableListOf<Triple<String, UniversalEntry?, Int>>()
        var cur = v.length
        while (cur > 0) {
            val p = dpPrev[cur].takeIf { it >= 0 } ?: (cur - 1)
            segs += Triple(v.substring(p, cur), dpEntry[cur], pos + p)
            cur = p
        }
        segs.reverse()
        for ((s, e, st) in segs) {
            val rm = support.regMarkers[s]
            if (rm != null) flags += rm.copy(surface = s)
            tokens +=
                UniversalToken(
                    "word",
                    s,
                    st,
                    st + s.length,
                    resolved = e != null,
                    chatNotes = rm?.let { listOf(it.note) }.orEmpty(),
                    primary = e,
                )
        }
    }

    private fun evaluateZhCandidate(
        sub: String,
        len: Int,
        start: Int,
        top: GrammarLexRow,
        dpScore: DoubleArray,
        dpPrev: IntArray,
        dpEntry: Array<UniversalEntry?>,
    ) {
        var sc = (len * len * 2.3) - log10(max(top.freqRank, 1) + 5.0) * 1.65
        if (len == 1 && (top.pos in setOf("part", "classifier") || sub in ASPECT_MARKERS)) {
            sc += 2.6
        } else if (len == 1 && sub in setOf("把", "被")) {
            sc += 6.2
        } else if (top.freqRank >= 900_000 && len >= 2) {
            sc -= 2.5
        }
        if (dpScore[start] + sc <= dpScore[start + len]) return
        val posEff = top.pos.ifEmpty { if (len == 1) SINGLE_POS[sub].orEmpty() else "" }
        val extra = if (top.extraJson.startsWith("{")) JSONObject(top.extraJson) else JSONObject()
        val cl = listOfNotNull(support.cards[extra.optString("card_id")])
        val exc = buildList {
            add("zh:tone_system")
            add("core:logogram")
            if (posEff == "classifier") add("zh:measure_word")
            when (sub) {
                "的",
                "地",
                "得" -> add("zh:three_des")
                "了",
                "过",
                "過",
                "着",
                "著" -> add("zh:aspect_le_guo_zhe")
                "吗",
                "嗎",
                "呢",
                "吧",
                "啊" -> add("zh:modal_particle")
                "把" -> add("zh:ba_construction")
                "被" -> add("zh:bei_passive")
            }
        }
        val clsNote =
            extra
                .optJSONArray("cl")
                ?.let { arr ->
                    (0 until arr.length()).joinToString(", ") { arr.getString(it) }
                }
                .orEmpty()
        val cleanShort =
            top.shortGloss.replace(ADMIN_SUFFIX_RE, "").trim().ifEmpty { top.shortGloss }
        dpScore[start + len] = dpScore[start] + sc
        dpPrev[start + len] = start
        dpEntry[start + len] =
            UniversalEntry(
                sub,
                top.reading,
                cleanShort,
                top.senses.split(" | ").take(3),
                top.lemma,
                posEff.ifEmpty { "word" },
                top.subpos,
                listOf(MorphemePiece(sub, cleanShort, posEff.ifEmpty { "word" })),
                emptyMap(),
                emptyMap(),
                sub.filter { it in '\u4E00'..'\u9FFF' }
                    .mapNotNull { support.getChar(it.toString()) },
                if (top.usageNotes.isNotEmpty()) top.usageNotes
                else if (clsNote.isNotEmpty()) "Common classifier: $clsNote"
                else top.etymo.take(120),
                cl,
                support.collectConcepts(posEff, cl, exc),
                wiktUsageNotes = top.usageNotes,
                wiktExample = top.example,
                wiktEtymology = top.etymo,
            )
    }

    private fun detectZhConstructions(tokens: List<UniversalToken>): List<ClauseBracket> {
        val constrs = mutableListOf<ClauseBracket>()
        val wt = tokens.filter { it.kind == "word" }
        val wtIdx = tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
        for (i in 0 until wt.size - 2) {
            if (
                wt[i].raw.length == 1 &&
                    wt[i].raw[0] in NUM_CHARS &&
                    wt[i + 1].primary?.pos == "classifier"
            ) {
                constrs +=
                    ClauseBracket(
                        "classifier_phrase",
                        "CL",
                        "Number/this + classifier",
                        "${wt[i].raw}${wt[i + 1].raw}${wt[i + 2].raw}",
                        "“${wt[i + 1].raw}” is the required measure word.",
                        wtIdx[i],
                        wtIdx[i + 2],
                    )
            }
            if (wt[i].raw == wt[i + 2].raw && wt[i + 1].raw in setOf("不", "没")) {
                constrs +=
                    ClauseBracket(
                        "a_not_a_q",
                        "A不A",
                        "A-not-A question",
                        "${wt[i].raw}${wt[i + 1].raw}${wt[i + 2].raw}",
                        "Yes/no question formed by repeating the word with 不/没.",
                        wtIdx[i],
                        wtIdx[i + 2],
                    )
            }
        }
        wtIdx
            .firstOrNull { tokens[it].raw == "把" }
            ?.let { bi ->
                val vIdx =
                    wtIdx.firstOrNull {
                        it > bi && (tokens[it].primary?.pos == "verb" || it == wtIdx.last())
                    } ?: -1
                constrs +=
                    ClauseBracket(
                        "ba_disposal",
                        "把",
                        "把 disposal pattern",
                        if (vIdx > bi) "把 … ${tokens[vIdx].raw}" else "把",
                        "Moves object before verb to focus on result.",
                        bi,
                        vIdx,
                    )
            }
        wtIdx
            .firstOrNull { tokens[it].raw == "被" }
            ?.let { bi ->
                val vIdx = wtIdx.firstOrNull { it > bi && tokens[it].primary?.pos == "verb" } ?: -1
                constrs +=
                    ClauseBracket(
                        "bei_passive",
                        "被",
                        "被 passive",
                        if (vIdx > bi) "被 … ${tokens[vIdx].raw}" else "被",
                        "Marks passive voice (receiver + 被 + doer + verb).",
                        bi,
                        vIdx,
                    )
            }
        return constrs
    }

    private companion object {
        val TOKEN_RE =
            Regex("""[\u4E00-\u9FFF]+|[。，！？；：、“”‘’（）《》【】—…,.!?;:()\[\]"'\-]+|\s+|[A-Za-z0-9]+|.""")
        val PUNCT_RE = Regex("""^[。，！？；：、“”‘’（）《》【】—…,.!?;:()\[\]"'\-]+$""")
        val ALNUM_RE = Regex("""^[A-Za-z0-9]+$""")
        val ADMIN_SUFFIX_RE =
            Regex("""\s+(municipali\w*|province|autonomous\w*)$""", RegexOption.IGNORE_CASE)
        val ASPECT_MARKERS = setOf("了", "过", "過", "着", "著")
        val NUM_CHARS = "一二两三四五六七八九十零百千万半几这那哪每".toSet()
        val SINGLE_POS = buildMap {
            "一二两兩三四五六七八九十零百千万萬亿億半几幾".forEach { put(it.toString(), "num") }
            "我你您他她它谁誰".forEach { put(it.toString(), "pron") }
            "这這那哪每该該某各本".forEach { put(it.toString(), "det") }
            "不没沒也都很就才又再还還最更只并並而却卻已正曾常总總太真挺别別".forEach { put(it.toString(), "adv") }
            "和与與及或但而若因".forEach { put(it.toString(), "conj") }
            "在把对對从從于於为為向给給比自至往由按据據".forEach { put(it.toString(), "prep") }
            "是会會能要应應须須被将將了过過着著".forEach { put(it.toString(), "aux") }
            "的地得吗嗎呢吧啊呀哦嗯啦".forEach { put(it.toString(), "part") }
            "有说說去来來做看想要买買卖賣吃喝走跑写寫读讀听聽见見用知叫开開关關让讓使受成到起出进進回拿放找带帶问問答打站坐住学學爱愛"
                .forEach { put(it.toString(), "verb") }
            "好大新小多少高长長老重低远遠近快慢早晚冷热熱美真假错錯忙累贵貴".forEach { put(it.toString(), "adj") }
            "人年日天月时時分秒点點家国國市省校车車书書话話事水火风風路门門钱錢手头頭心名声聲字网網".forEach { put(it.toString(), "noun") }
        }
    }
}
