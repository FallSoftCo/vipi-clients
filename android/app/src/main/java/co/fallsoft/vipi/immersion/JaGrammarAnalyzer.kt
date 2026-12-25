package co.fallsoft.vipi.immersion

import java.io.File
import kotlin.math.log10
import kotlin.math.max
import org.json.JSONObject

/** Offline Japanese (`ja`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class JaGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("ja", dbFile))

    override val lang = "ja"
    override val isRtl = false
    override val attribution =
        "JMdict & KANJIDIC2 (EDRDG, CC BY-SA 4.0) · Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun kataToHira(s: String): String =
        buildString(s.length) {
            for (c in s) append(if (c in '\u30A1'..'\u30F6') (c.code - 0x60).toChar() else c)
        }

    private fun kanaToRomaji(kana: String, isPart: Boolean = false): String {
        if (isPart) {
            when (kana) {
                "は" -> return "wa"
                "へ" -> return "e"
                "を" -> return "o"
            }
        }
        val h = kataToHira(kana)
        val sb = StringBuilder()
        var i = 0
        while (i < h.length) {
            if (h[i] == 'っ' && i + 1 < h.length) {
                val nx = kanaToRomaji(h.substring(i + 1, i + 2))
                if (nx.isNotEmpty()) sb.append(nx[0])
                i++
                continue
            }
            if (i + 1 < h.length) {
                val pair = h.substring(i, i + 2)
                DI_ROMAJI[pair]?.let {
                    sb.append(it)
                    i += 2
                    continue
                }
            }
            sb.append(MONO_ROMAJI[h[i]] ?: h[i])
            i++
        }
        return sb.toString()
    }

    private fun jaLex(surf: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf = ? OR surf_norm = ?
               ORDER BY CASE WHEN surf = ? THEN 0 ELSE 1 END,
                 CASE WHEN surf = 'ない' AND pos = 'aux' THEN 0 WHEN surf = 'ない' AND pos IN ('other','noun') THEN 2
                      WHEN surf = 'その' AND pos IN ('det','pron','other','adj') THEN 0 WHEN surf = 'その' AND short_gloss LIKE '%garden%' THEN 3
                      WHEN surf = 'し' AND pos IN ('verb','aux') THEN 0 WHEN surf = 'し' AND short_gloss LIKE '%death%' THEN 3
                      WHEN surf = 'こと' AND lemma = 'こと' THEN 0 WHEN surf = 'あり' AND pos = 'verb' THEN 0
                      WHEN surf = 'な' AND pos IN ('part','aux') THEN 0 WHEN surf = 'で' AND pos IN ('part','aux') THEN 0 ELSE 1 END,
                 freq_rank ASC LIMIT 6""",
            arrayOf(surf, kataToHira(surf), surf),
            "ja:$surf",
        )

    private fun isKanji(c: Char): Boolean = c in '\u4E00'..'\u9FFF'

    private fun jaChars(word: String): List<CharBreakdown> =
        word.filter(::isKanji).toSet().mapNotNull { support.getChar(it.toString()) }

    private fun jaDeconj(surface: String): Pair<UniversalEntry, Pair<Double, Int>>? {
        if (surface.length < 2) return null
        for ((suf, stype, gp) in DECONJ_RULES) {
            if (!surface.endsWith(suf) || surface.length <= suf.length) continue
            val stem = surface.dropLast(suf.length)
            val cands = deconjCandidates(stem, stype)
            matchDeconjCandidate(surface, suf, stem, gp, cands)?.let {
                return it
            }
        }
        return null
    }

    private fun deconjCandidates(stem: String, stype: String): List<Pair<String, String>> =
        buildList {
            when (stype) {
                "adj_i" -> add("${stem}い" to "adj-i")
                "v1_a" -> add("${stem}る" to "v1")
                "i_stem" -> {
                    add("${stem}る" to "v1")
                    stem
                        .lastOrNull()
                        ?.let { GODAN_I[it] }
                        ?.let { add(stem.dropLast(1) + it to "v5") }
                    if (stem.endsWith("し")) add("${stem.dropLast(1)}する" to "vs")
                }
                "a_stem" -> {
                    add("${stem}る" to "v1")
                    stem
                        .lastOrNull()
                        ?.let { GODAN_A[it] }
                        ?.let { add(stem.dropLast(1) + it to "v5") }
                }
                "te",
                "ta_stem" -> {
                    when {
                        stem.endsWith("っ") -> {
                            val b = stem.dropLast(1)
                            listOf("る", "う", "つ").forEach { add("$b$it" to "v5") }
                            if (b.endsWith("行")) add("${b}く" to "v5")
                        }
                        stem.endsWith("い") -> add("${stem.dropLast(1)}く" to "v5")
                        stem.endsWith("し") -> {
                            add("${stem.dropLast(1)}す" to "v5")
                            add("${stem.dropLast(1)}する" to "vs")
                        }
                    }
                    add("${stem}る" to "v1")
                }
            }
        }

    private fun matchDeconjCandidate(
        surface: String,
        suf: String,
        stem: String,
        gp: Pair<String, String>,
        cands: List<Pair<String, String>>,
    ): Pair<UniversalEntry, Pair<Double, Int>>? {
        for ((lem, cls) in cands) {
            val r =
                jaLex(lem).firstOrNull {
                    (cls == "adj-i" && it.subpos == "adj-i") ||
                        (cls == "v1" && it.subpos == "v1") ||
                        (cls == "v5" && it.subpos.startsWith("v5")) ||
                        (cls == "vs" && it.pos == "verb")
                } ?: continue
            val readConj =
                when {
                    r.reading.endsWith("る") && cls == "v1" -> r.reading.dropLast(1) + suf
                    stem.any(::isKanji) && r.reading.length >= 2 ->
                        r.reading.dropLast(1) +
                            (if (stem.last() !in 'ぁ'..'ゖ') stem.last().toString() else "") +
                            suf
                    else -> "$stem$suf"
                }
            val cl = mutableListOf<UniversalCard>()
            support.cards[gp.second]?.let(cl::add)
            val morphs =
                if (suf == "させられなかった") {
                    listOf("ja:s:passive", "ja:s:nai").forEach { support.cards[it]?.let(cl::add) }
                    listOf(
                        MorphemePiece(stem, r.shortGloss, "stem"),
                        MorphemePiece("させ", "caus.", "suffix"),
                        MorphemePiece("られ", "pass.", "suffix"),
                        MorphemePiece("なかった", "not (past)", "suffix"),
                    )
                } else {
                    listOf(
                        MorphemePiece(stem, r.shortGloss, "stem"),
                        MorphemePiece(suf, gp.first, "suffix"),
                    )
                }
            val ex = buildList {
                add("ja:conjugation_chain")
                add("core:agglutination")
                if (r.subpos.startsWith("v")) add("ja:godan_ichidan")
                if ("mas" in gp.second) add("ja:masu_polite")
            }
            val entry =
                UniversalEntry(
                    surface,
                    "$readConj (${kanaToRomaji(readConj)})",
                    r.shortGloss,
                    r.senses.split(" | ").take(3),
                    r.lemma,
                    r.pos,
                    r.subpos,
                    morphs,
                    mapOf("conj" to gp.first),
                    mapOf("dict" to r.lemma, "read" to r.reading),
                    jaChars(surface),
                    "${r.lemma} (${r.subpos}) + $suf (${gp.first})",
                    cl,
                    support.collectConcepts(r.pos, cl, ex),
                )
            return entry to ((if (r.freqRank < 30_000) 2.5 else 0.5) to r.freqRank)
        }
        return null
    }

    override fun explain(text: String): UniversalMessage {
        val tokens = mutableListOf<UniversalToken>()
        val flags = mutableListOf<UniversalRegisterFlag>()
        for ((isProt, seg, basePos) in GrammarDbSupport.splitProtected(text)) {
            if (isProt) {
                tokens += UniversalToken("protected", seg, basePos, basePos + seg.length)
                continue
            }
            for (m in TOKEN_RE.findAll(seg)) {
                val v = m.value
                val pos = basePos + m.range.first
                if (v.isBlank()) continue
                when {
                    PUNCT_RE.matches(v) -> tokens += UniversalToken("punct", v, pos, pos + v.length)
                    ALNUM_RE.matches(v) || v.none(::isJapaneseScriptChar) ->
                        tokens += UniversalToken("other", v, pos, pos + v.length)
                    else -> segmentJapaneseSpan(v, pos, tokens, flags)
                }
            }
        }
        val hira = kataToHira(text)
        val phrs =
            support.phrases
                .filter { it.pattern in hira || it.displayForm in text }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val polite = tokens.any { t ->
            t.primary?.cards?.any { it.cardId in POLITE_CARDS } == true
        }
        val cs =
            if (polite) {
                listOf(
                    ClauseBracket(
                        "polite_register",
                        "polite",
                        "Polite register (です・ます)",
                        "です・ます",
                        "Friendly polite speech level.",
                    )
                )
            } else emptyList()
        return UniversalMessage(
            "ja",
            false,
            text,
            when {
                flags.isNotEmpty() -> "chat_slang_detected"
                polite -> "polite"
                else -> "plain"
            },
            flags,
            phrs,
            cs,
            GrammarDbSupport.buildOcc(tokens),
            tokens,
        )
    }

    private fun segmentJapaneseSpan(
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
            for (len in minOf(12, v.length - i) downTo 1) {
                evaluateJaCandidate(v.substring(i, i + len), len, i, dpScore, dpPrev, dpEntry)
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
        emitMergedKatakana(segs, tokens, flags)
    }

    private fun evaluateJaCandidate(
        sub: String,
        len: Int,
        start: Int,
        dpScore: DoubleArray,
        dpPrev: IntArray,
        dpEntry: Array<UniversalEntry?>,
    ) {
        val rawRow = jaLex(sub).firstOrNull()
        val ov = FUNC_OVERRIDE[sub]
        val top =
            rawRow
                ?: ov?.let {
                    GrammarLexRow(
                        sub,
                        it[0],
                        it[1],
                        it[1],
                        it[2],
                        it[3],
                        it[3],
                        "",
                        "",
                        "",
                        if (it[4].isNotEmpty()) """{"card_id":"${it[4]}"}""" else "",
                        20,
                    )
                }
        if (top != null) {
            val ovCard = ov?.get(4).orEmpty()
            val rd = ov?.get(0) ?: top.reading
            val ps = ov?.get(1) ?: top.pos
            val lm = ov?.get(2) ?: top.lemma
            val sh = ov?.get(3) ?: top.shortGloss
            val isP = (ps == "part" || sub in CASE_ADP) && sub in support.jaParticles
            var sc = (len * len * 2.2) - log10(max(top.freqRank, 1) + 5.0) * 1.4
            if (isP && len == 1) sc += 2.6
            if (ps == "aux" && sub in setOf("です", "ます", "た", "だ")) {
                sc += if (sub == "です") 4.5 else 2.2
            }
            if (dpScore[start] + sc > dpScore[start + len]) {
                dpScore[start + len] = dpScore[start] + sc
                dpPrev[start + len] = start
                dpEntry[start + len] = buildJaLexEntry(sub, top, rd, ps, lm, sh, isP, ovCard)
            }
        }
        if (len >= 2) {
            jaDeconj(sub)?.let { (en, br) ->
                val sc = (len * len * 2.45) - log10(max(br.second, 1) + 5.0) * 1.3 + br.first
                if (dpScore[start] + sc > dpScore[start + len]) {
                    dpScore[start + len] = dpScore[start] + sc
                    dpPrev[start + len] = start
                    dpEntry[start + len] = en
                }
            }
        }
    }

    private fun buildJaLexEntry(
        sub: String,
        top: GrammarLexRow,
        rd: String,
        ps: String,
        lm: String,
        sh: String,
        isP: Boolean,
        ovCard: String,
    ): UniversalEntry {
        val extra = if (top.extraJson.startsWith("{")) JSONObject(top.extraJson) else JSONObject()
        val cid =
            extra.optString("card_id").ifEmpty {
                ovCard.ifEmpty {
                    when {
                        isP -> "ja:p:${kanaToRomaji(sub, true)}"
                        sub == "です" -> "ja:s:desu"
                        else -> ""
                    }
                }
            }
        val cl = listOfNotNull(support.cards[cid])
        val rom = extra.optString("rom").ifEmpty { kanaToRomaji(rd, isP) }
        val exc = buildList {
            if (sub.any(::isKanji)) add("ja:kanji_reading")
            if (isP) add("core:postposition")
        }
        return UniversalEntry(
            sub,
            if (rd != sub) "$rd ($rom)" else rom,
            sh,
            top.senses.split(" | ").take(3),
            lm,
            ps,
            top.subpos,
            listOf(MorphemePiece(sub, sh, ps)),
            emptyMap(),
            emptyMap(),
            jaChars(sub),
            if (top.usageNotes.isNotEmpty()) top.usageNotes else top.etymo.take(120),
            cl,
            support.collectConcepts(ps, cl, exc),
            wiktUsageNotes = top.usageNotes,
            wiktExample = top.example,
            wiktEtymology = top.etymo,
        )
    }

    private fun emitMergedKatakana(
        segs: List<Triple<String, UniversalEntry?, Int>>,
        tokens: MutableList<UniversalToken>,
        flags: MutableList<UniversalRegisterFlag>,
    ) {
        val merged = mutableListOf<Triple<String, UniversalEntry?, Int>>()
        for (item in segs) {
            val isKataChar =
                item.second == null && item.first.length == 1 && isKatakanaOrLong(item.first[0])
            if (
                isKataChar &&
                    merged.isNotEmpty() &&
                    merged.last().second == null &&
                    merged.last().first.all(::isKatakanaOrLong)
            ) {
                val prev = merged.removeAt(merged.lastIndex)
                merged += Triple(prev.first + item.first, null, prev.third)
            } else {
                merged += item
            }
        }
        for ((s, e0, st) in merged) {
            val e =
                if (e0 == null && s.length >= 2 && s.all(::isKatakanaOrLong)) {
                    val rom = kanaToRomaji(s)
                    UniversalEntry(
                        s,
                        "$s ($rom)",
                        rom,
                        listOf("katakana loanword / name ($rom)"),
                        s,
                        "propn",
                        "katakana",
                        listOf(MorphemePiece(s, rom, "propn")),
                        mapOf("script" to "katakana"),
                        emptyMap(),
                        emptyList(),
                        "Unknown katakana loanword or name grouped intact.",
                        emptyList(),
                        listOf("core:noun"),
                    )
                } else e0
            if (e == null && (s == "ー" || s == "・" || s == "々")) {
                tokens += UniversalToken("punct", s, st, st + s.length)
                continue
            }
            val rm = support.regMarkers[s]
            if (rm != null) flags += rm.copy(surface = s)
            val entry =
                if (rm != null && (s == "りょ" || e == null)) {
                    UniversalEntry(
                        s,
                        kanaToRomaji(s),
                        rm.stdEquiv,
                        listOf(rm.note),
                        rm.stdEquiv,
                        "slang",
                        "chat",
                        listOf(MorphemePiece(s, rm.stdEquiv, "slang")),
                        mapOf("register" to "chat"),
                        emptyMap(),
                        emptyList(),
                        rm.note,
                        emptyList(),
                        listOf("core:register"),
                    )
                } else e
            tokens +=
                UniversalToken(
                    "word",
                    s,
                    st,
                    st + s.length,
                    resolved = entry != null,
                    chatNotes = rm?.let { listOf(it.note) }.orEmpty(),
                    primary = entry,
                )
        }
    }

    private fun isJapaneseScriptChar(ch: Char): Boolean =
        ch in '\u3040'..'\u30FF' || ch in '\u3400'..'\u9FFF' || ch in "々〆〤"

    private fun isKatakanaOrLong(ch: Char): Boolean = ch in '\u30A0'..'\u30FF' || ch == 'ー'

    private companion object {
        val TOKEN_RE =
            Regex(
                """[。、！？「」『』（）【】《》：；・…,.!?;:()\[\]"'\-]+|\s+|[A-Za-z0-9]+|[\u3040-\u30FF\u3400-\u9FFF々〆〤]+|[\uD800-\uDBFF][\uDC00-\uDFFF]|."""
            )
        val PUNCT_RE = Regex("""^[。、！？「」『』（）【】《》：；・…,.!?;:()\[\]"'\-]+$""")
        val ALNUM_RE = Regex("""^[A-Za-z0-9]+$""")
        val POLITE_CARDS =
            setOf("ja:s:masu", "ja:s:mashita", "ja:s:masen", "ja:s:masendeshita", "ja:s:desu")
        val CASE_ADP = setOf("の", "は", "に", "を", "が", "と", "で", "も", "へ", "から", "まで", "より", "や")
        val GODAN_I =
            mapOf(
                'い' to 'う',
                'き' to 'く',
                'ぎ' to 'ぐ',
                'し' to 'す',
                'ち' to 'つ',
                'に' to 'ぬ',
                'び' to 'ぶ',
                'み' to 'む',
                'り' to 'る',
            )
        val GODAN_A =
            mapOf(
                'わ' to 'う',
                'か' to 'く',
                'が' to 'ぐ',
                'さ' to 'す',
                'た' to 'つ',
                'な' to 'ぬ',
                'ば' to 'ぶ',
                'ま' to 'む',
                'ら' to 'る',
            )
        val DI_ROMAJI =
            mapOf(
                "きゃ" to "kya",
                "きゅ" to "kyu",
                "きょ" to "kyo",
                "しゃ" to "sha",
                "しゅ" to "shu",
                "しょ" to "sho",
                "ちゃ" to "cha",
                "ちゅ" to "chu",
                "ちょ" to "cho",
                "にゃ" to "nya",
                "にゅ" to "nyu",
                "にょ" to "nyo",
                "りゃ" to "rya",
                "りゅ" to "ryu",
                "りょ" to "ryo",
                "じゃ" to "ja",
                "じゅ" to "ju",
                "じょ" to "jo",
                "ぎゃ" to "gya",
                "ぎゅ" to "gyu",
                "ぎょ" to "gyo",
                "びゃ" to "bya",
                "びゅ" to "byu",
                "びょ" to "byo",
                "ぴゃ" to "pya",
                "ぴゅ" to "pyu",
                "ぴょ" to "pyo",
            )
        val MONO_ROMAJI =
            mapOf(
                'あ' to "a",
                'い' to "i",
                'う' to "u",
                'え' to "e",
                'お' to "o",
                'か' to "ka",
                'き' to "ki",
                'く' to "ku",
                'け' to "ke",
                'こ' to "ko",
                'さ' to "sa",
                'し' to "shi",
                'す' to "su",
                'せ' to "se",
                'そ' to "so",
                'た' to "ta",
                'ち' to "chi",
                'つ' to "tsu",
                'て' to "te",
                'と' to "to",
                'な' to "na",
                'に' to "ni",
                'ぬ' to "nu",
                'ね' to "ne",
                'の' to "no",
                'は' to "ha",
                'ひ' to "hi",
                'ふ' to "fu",
                'へ' to "he",
                'ほ' to "ho",
                'ま' to "ma",
                'み' to "mi",
                'む' to "mu",
                'め' to "me",
                'も' to "mo",
                'や' to "ya",
                'ゆ' to "yu",
                'よ' to "yo",
                'ら' to "ra",
                'り' to "ri",
                'る' to "ru",
                'れ' to "re",
                'ろ' to "ro",
                'わ' to "wa",
                'を' to "o",
                'ん' to "n",
                'が' to "ga",
                'ぎ' to "gi",
                'ぐ' to "gu",
                'げ' to "ge",
                'ご' to "go",
                'ざ' to "za",
                'じ' to "ji",
                'ず' to "zu",
                'ぜ' to "ze",
                'ぞ' to "zo",
                'だ' to "da",
                'ぢ' to "ji",
                'づ' to "zu",
                'で' to "de",
                'ど' to "do",
                'ば' to "ba",
                'び' to "bi",
                'ぶ' to "bu",
                'べ' to "be",
                'ぼ' to "bo",
                'ぱ' to "pa",
                'ぴ' to "pi",
                'ぷ' to "pu",
                'ぺ' to "pe",
                'ぽ' to "po",
                'ー' to "-",
            )
        val FUNC_OVERRIDE =
            mapOf(
                "し" to listOf("し", "aux", "する", "do (stem)", "ja:s:suru"),
                "さ" to listOf("さ", "aux", "する", "do (pass./caus.)", "ja:s:suru"),
                "する" to listOf("する", "aux", "する", "do", "ja:s:suru"),
                "れ" to listOf("れ", "aux", "れる", "pass./pot.", "ja:s:passive"),
                "られ" to listOf("られ", "aux", "られる", "pass./pot.", "ja:s:passive"),
                "れる" to listOf("れる", "aux", "れる", "pass./pot.", "ja:s:passive"),
                "られる" to listOf("られる", "aux", "られる", "pass./pot.", "ja:s:passive"),
                "た" to listOf("た", "aux", "た", "past", "ja:s:ta"),
                "だ" to listOf("だ", "aux", "だ", "is / copula", "ja:s:da"),
                "な" to listOf("な", "aux", "だ", "na-adj / is", "ja:s:da"),
                "ます" to listOf("ます", "aux", "ます", "polite", "ja:s:masu"),
                "まし" to listOf("まし", "aux", "ます", "polite (past)", "ja:s:mashita"),
                "ません" to listOf("ません", "aux", "ます", "not (polite)", "ja:s:masen"),
                "です" to listOf("です", "aux", "です", "is (polite)", "ja:s:desu"),
                "ない" to listOf("ない", "aux", "ない", "not", "ja:s:nai"),
                "あり" to listOf("あり", "verb", "ある", "exist / have", "ja:s:aru"),
                "ある" to listOf("ある", "verb", "ある", "exist / have", "ja:s:aru"),
                "おり" to listOf("おり", "verb", "おる", "be (humble)", ""),
                "その" to listOf("その", "det", "その", "that", ""),
                "この" to listOf("この", "det", "この", "this", ""),
                "あの" to listOf("あの", "det", "あの", "that (over there)", ""),
                "どの" to listOf("どの", "det", "どの", "which", ""),
                "こと" to listOf("こと", "noun", "こと", "thing / fact", ""),
                "人" to listOf("じん", "noun", "人", "person / -ian", ""),
                "達" to listOf("たち", "noun", "達", "plural (-tachi)", ""),
                "氏" to listOf("し", "noun", "氏", "Mr. / Ms.", ""),
                "だろう" to listOf("だろう", "aux", "だろう", "probably / will", "ja:s:da"),
                "また" to listOf("また", "conj", "また", "also / again", ""),
                "的" to listOf("てき", "part", "的", "-ic / -al", "ja:s:teki"),
            )
        val DECONJ_RULES =
            listOf(
                Triple("ませんでした", "i_stem", "didn’t (polite)" to "ja:s:masendeshita"),
                Triple("させられなかった", "v1_a", "wasn’t made to" to "ja:s:causative"),
                Triple("させられた", "v1_a", "was made to" to "ja:s:causative"),
                Triple("ています", "te", "is ~ing (polite)" to "ja:s:teiru"),
                Triple("てください", "te", "please ~" to "ja:s:kudasai"),
                Triple("ている", "te", "is ~ing" to "ja:s:teiru"),
                Triple("ました", "i_stem", "past (polite)" to "ja:s:mashita"),
                Triple("ません", "i_stem", "not (polite)" to "ja:s:masen"),
                Triple("ます", "i_stem", "polite" to "ja:s:masu"),
                Triple("たい", "i_stem", "want to" to "ja:s:tai"),
                Triple("なかった", "a_stem", "didn’t" to "ja:s:nai"),
                Triple("ない", "a_stem", "not" to "ja:s:nai"),
                Triple("させる", "v1_a", "make/let" to "ja:s:causative"),
                Triple("られる", "v1_a", "passive/can" to "ja:s:passive"),
                Triple("られた", "v1_a", "was ~ed" to "ja:s:passive"),
                Triple("くない", "adj_i", "not" to "ja:s:kunai"),
                Triple("かった", "adj_i", "was" to "ja:s:katta"),
                Triple("て", "te", "and/linking" to "ja:s:te"),
                Triple("た", "ta_stem", "past" to "ja:s:ta"),
            )
    }
}
