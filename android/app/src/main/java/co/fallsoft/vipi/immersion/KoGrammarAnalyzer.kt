package co.fallsoft.vipi.immersion

import java.io.File
import org.json.JSONObject

/** Offline Korean (`ko`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class KoGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("ko", dbFile))

    override val lang = "ko"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun romHangul(text: String): String {
        val syls =
            text
                .map { c ->
                    val cd = c.code - 0xAC00
                    if (cd in 0..11171) intArrayOf(cd / 588, (cd % 588) / 28, cd % 28) else null
                }
                .toMutableList()
        return buildString {
            for (i in text.indices) {
                val s =
                    syls[i]
                        ?: run {
                            append(text[i])
                            continue
                        }
                val onset = if (s[0] <= -100) LIAISON[-s[0] - 100].orEmpty() else CHO[s[0]]
                val nx = syls.getOrNull(i + 1)
                if (s[2] != 0 && nx != null && nx[0] == 11 && s[2] in LIAISON) {
                    append(onset).append(JUNG[s[1]])
                    syls[i + 1] = intArrayOf(-100 - s[2], nx[1], nx[2])
                } else {
                    append(onset).append(JUNG[s[1]]).append(JONG[s[2]])
                }
            }
        }
    }

    private fun koLex(surf: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf = ?
               ORDER BY CASE WHEN pos = 'pron' THEN 0 WHEN pos IN ('noun','verb','adj') THEN 1 ELSE 2 END, freq_rank ASC LIMIT 6""",
            arrayOf(surf),
            "ko:$surf",
        )

    private fun decompSyl(c: Char): IntArray? {
        val cd = c.code - 0xAC00
        return if (cd in 0..11171) intArrayOf(cd / 588, (cd % 588) / 28, cd % 28) else null
    }

    private fun compSyl(cho: Int, jung: Int, jong: Int): Char =
        (0xAC00 + (cho * 21 + jung) * 28 + jong).toChar()

    private fun koSoundNote(w: String): String {
        val syls = w.map(::decompSyl)
        for (i in 0 until syls.size - 1) {
            val a = syls[i] ?: continue
            val b = syls[i + 1] ?: continue
            val ja = a[2]
            val cb = b[0]
            val vb = b[1]
            if (ja in NASAL_JONG && cb in setOf(2, 6)) {
                return "Nasal assimilation before ㄴ/ㅁ (-ㅂ니-→[mn], -ㅆ는-→[nn])."
            }
            if (
                (ja in setOf(6, 15, 27) && cb in setOf(0, 3, 12)) ||
                    (ja in setOf(1, 7, 17, 22) && cb == 18)
            ) {
                return "ㅎ-aspiration merges consonant + ㅎ into ㅋ/ㅌ/ㅊ/ㅍ."
            }
            if (ja in setOf(7, 25) && cb == 11 && vb == 20) {
                return "Palatalization: final ㄷ/ㅌ before 이 softens to [ji]/[chi]."
            }
            if ((ja == 4 && cb == 5) || (ja == 8 && cb == 2)) {
                return "Lateralization: ㄴ and ㄹ assimilate to [l-l]."
            }
        }
        return ""
    }

    private fun koParadigm(lem: String): Map<String, String> {
        if (!lem.endsWith("다")) return emptyMap()
        val out = linkedMapOf("dict" to lem)
        support.backend
            .rawQuery(
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos IN ('verb','adj') LIMIT 180",
                arrayOf(lem),
            )
            .use { c ->
                while (c.moveToNext()) {
                    val sf = c.getString(0)
                    val ps = c.getString(1).split(';').toSet()
                    when {
                        "polite" !in out &&
                            "INFM" in ps &&
                            "POL" in ps &&
                            "PRS" in ps &&
                            "DECL" in ps -> out["polite"] = sf
                        "formal" !in out &&
                            "FORM" in ps &&
                            "POL" in ps &&
                            "PRS" in ps &&
                            "DECL" in ps -> out["formal"] = sf
                        "past" !in out &&
                            "INFM" in ps &&
                            "POL" in ps &&
                            "PST" in ps &&
                            "DECL" in ps -> out["past"] = sf
                        "casual" !in out &&
                            "INFM" in ps &&
                            "POL" !in ps &&
                            "PRS" in ps &&
                            "DECL" in ps -> out["casual"] = sf
                    }
                }
            }
        return out
    }

    private fun koHanja(extraJson: String?): List<CharBreakdown> {
        if (extraJson.isNullOrEmpty() || extraJson == "{}") return emptyList()
        val h = JSONObject(extraJson).optString("hanja")
        return h.filter { it in '\u4E00'..'\u9FFF' }.mapNotNull { support.getChar(it.toString()) }
    }

    private fun koSplitCompound(body: String): List<Pair<String, GrammarLexRow>>? {
        val n = body.length
        if (n < 4 || n > 14) return null
        val dpScore = DoubleArray(n + 1) { -1e9 }
        val dpPrev = IntArray(n + 1) { -1 }
        val dpSub = arrayOfNulls<String>(n + 1)
        val dpRow = arrayOfNulls<GrammarLexRow>(n + 1)
        dpScore[0] = 0.0
        for (i in 0 until n) {
            if (dpScore[i] <= -1e8) continue
            for (len in minOf(6, n - i) downTo 2) {
                val sub = body.substring(i, i + len)
                val top =
                    koLex(sub).firstOrNull {
                        it.pos in COMPOUND_POS && !it.shortGloss.contains("marked form", true)
                    } ?: continue
                val sc = len * len * 2.0 - (if (top.freqRank < 30_000) 0.5 else 2.0)
                if (dpScore[i] + sc > dpScore[i + len]) {
                    dpScore[i + len] = dpScore[i] + sc
                    dpPrev[i + len] = i
                    dpSub[i + len] = sub
                    dpRow[i + len] = top
                }
            }
        }
        if (dpScore[n] <= -1e8) return null
        val out = mutableListOf<Pair<String, GrammarLexRow>>()
        var cur = n
        while (cur > 0) {
            val p = dpPrev[cur]
            val s = dpSub[cur]
            val r = dpRow[cur]
            if (p < 0 || s == null || r == null) return null
            out += s to r
            cur = p
        }
        out.reverse()
        return if (out.size in 2..4) out else null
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
                val st = basePos + m.range.first
                val en = st + v.length
                if (v.isBlank()) continue
                when {
                    PUNCT_RE.matches(v) -> tokens += UniversalToken("punct", v, st, en)
                    JAMO_RE.matches(v) -> {
                        val key =
                            if (v.take(2) in support.regMarkers) v.take(2) else "${v[0]}${v[0]}"
                        val rm = support.regMarkers[key]
                        if (rm != null) flags += rm.copy(surface = v)
                        tokens +=
                            UniversalToken(
                                "word",
                                v,
                                st,
                                en,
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
                                            "chat",
                                            "jamo",
                                            listOf(MorphemePiece(v, it.stdEquiv, "slang")),
                                            mapOf("register" to "chat"),
                                            emptyMap(),
                                            emptyList(),
                                            it.note,
                                            emptyList(),
                                            listOf("core:register"),
                                        )
                                    },
                            )
                    }
                    HANGUL_RE.matches(v) -> {
                        val entry = analyzeKoWord(v)
                        tokens +=
                            UniversalToken(
                                "word",
                                v,
                                st,
                                en,
                                resolved = entry != null,
                                primary = entry,
                            )
                    }
                    else -> tokens += UniversalToken("other", v, st, en)
                }
            }
        }
        val phrs =
            support.phrases
                .filter { it.pattern in text }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val levels =
            tokens
                .mapNotNull { it.primary?.features?.get("speech") }
                .filter { it in setOf("formal", "polite", "casual") }
                .toSet()
        val cs =
            when {
                "formal" in levels ->
                    listOf(
                        ClauseBracket(
                            "speech_level",
                            "formal",
                            "Formal polite (하십시오체)",
                            "습니다/ㅂ니다",
                            "Highest everyday Korean politeness level.",
                        )
                    )
                "polite" in levels ->
                    listOf(
                        ClauseBracket(
                            "speech_level",
                            "polite",
                            "Friendly polite (해요체)",
                            "아요/어요/해요",
                            "Standard everyday polite register.",
                        )
                    )
                else -> emptyList()
            }
        return UniversalMessage(
            "ko",
            false,
            text,
            if (flags.isNotEmpty()) "chat_slang_detected"
            else levels.sorted().firstOrNull() ?: "neutral",
            flags,
            phrs,
            cs,
            GrammarDbSupport.buildOcc(tokens),
            tokens,
        )
    }

    private fun analyzeKoWord(raw: String): UniversalEntry? {
        STANDALONE_PARTS[raw]?.let { (pG, pNote, cid) ->
            val stPos = if (raw == "이") "det" else "part"
            val sh = if (raw == "이") "this" else pG
            val cl = if (stPos == "part") listOfNotNull(support.cards[cid]) else emptyList()
            return UniversalEntry(
                raw,
                romHangul(raw),
                sh,
                listOf(pNote),
                raw,
                stPos,
                if (stPos == "det") "det" else "particle",
                listOf(MorphemePiece(raw, sh, stPos)),
                if (stPos == "part") mapOf("particle" to raw) else emptyMap(),
                emptyMap(),
                emptyList(),
                pNote,
                cl,
                support.collectConcepts(
                    stPos,
                    cl,
                    if (stPos == "part") listOf("core:postposition", "ko:batchim_allomorph")
                    else emptyList(),
                ),
            )
        }
        HOMOGRAPHS[raw]?.let { h ->
            val cl = listOfNotNull(support.cards[h[5]])
            return UniversalEntry(
                raw,
                romHangul(raw),
                h[1],
                listOf("${h[1]} + -${h[3]} (${h[4]})"),
                h[0],
                h[2],
                "+${h[3]} (${h[4]})",
                listOf(MorphemePiece(h[0], h[1], h[2]), MorphemePiece(h[3], h[4], "particle")),
                mapOf("particle" to h[3]),
                emptyMap(),
                emptyList(),
                "${h[0]} + -${h[3]} (${h[4]}).",
                cl,
                support.collectConcepts(
                    h[2],
                    cl,
                    listOf("core:postposition", "ko:batchim_allomorph"),
                ),
            )
        }
        CURATED_POS[raw]?.let { (kp, kg, kl) ->
            return UniversalEntry(
                raw,
                romHangul(raw),
                kg,
                listOf(kg),
                kl,
                kp,
                "",
                listOf(MorphemePiece(raw, kg, kp)),
                emptyMap(),
                emptyMap(),
                emptyList(),
                koSoundNote(raw),
                emptyList(),
                support.collectConcepts(kp, emptyList()),
            )
        }
        matchInflection(raw)?.let {
            return it
        }
        koLex(raw)
            .firstOrNull()
            ?.takeIf {
                !it.shortGloss.contains("-marked form", ignoreCase = true)
            }
            ?.let { lex ->
                return UniversalEntry(
                    raw,
                    lex.reading.ifEmpty { romHangul(raw) },
                    lex.shortGloss,
                    lex.senses.split(" | ").take(3),
                    lex.lemma,
                    lex.pos,
                    "",
                    listOf(MorphemePiece(raw, lex.shortGloss, lex.pos)),
                    emptyMap(),
                    emptyMap(),
                    koHanja(lex.extraJson),
                    lex.preferredNote,
                    emptyList(),
                    support.collectConcepts(lex.pos, emptyList()),
                    wiktUsageNotes = lex.usageNotes,
                    wiktEtymology = lex.etymo,
                )
            }
        return matchEnding(raw) ?: matchModifierOrParticle(raw) ?: matchCompound(raw)
    }

    private fun matchInflection(raw: String): UniversalEntry? {
        val infl =
            support
                .getInflByNorm(raw)
                .sortedWith(
                    compareBy(
                        { if ("POL" in it.features) 0 else 1 },
                        { if (it.pos in setOf("verb", "adj")) 0 else 1 },
                    )
                )
                .firstOrNull() ?: return null
        val posOut =
            when {
                infl.features.startsWith("V.") || infl.features.startsWith("V;") -> "verb"
                infl.features.startsWith("ADJ.") || infl.features.startsWith("ADJ;") -> "adj"
                else -> infl.pos
            }
        val base = koLex(infl.lemma).firstOrNull()
        val parts = infl.features.split(';').toSet()
        val fd = LinkedHashMap<String, String>()
        val cl = mutableListOf<UniversalCard>()
        when {
            "FORM" in parts && "POL" in parts -> {
                fd["speech"] = "formal"
                support.cards["ko:e:hapsyo"]?.let(cl::add)
            }
            "INFM" in parts && "POL" in parts -> {
                fd["speech"] = "polite"
                support.cards["ko:e:haeyo"]?.let(cl::add)
            }
            "INFM" in parts -> {
                fd["speech"] = "casual"
                support.cards["ko:e:banmal"]?.let(cl::add)
            }
        }
        when {
            "PST" in parts -> {
                fd["tense"] = "past"
                support.cards["ko:e:past"]?.let(cl::add)
            }
            "FUT" in parts -> {
                fd["tense"] = "future"
                support.cards["ko:e:fut"]?.let(cl::add)
            }
            "PRS" in parts -> fd["tense"] = "present"
        }
        val lbl = listOfNotNull(fd["speech"], fd["tense"]).joinToString(" · ")
        val g = base?.shortGloss ?: infl.lemma
        val note =
            listOf(koSoundNote(raw), base?.preferredNote.orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" · ")
        return UniversalEntry(
            raw,
            romHangul(raw),
            g,
            base?.senses?.split(" | ")?.take(3) ?: listOf(infl.lemma),
            infl.lemma,
            posOut,
            lbl,
            listOf(MorphemePiece(raw, if (lbl.isNotEmpty()) "$g ($lbl)" else g, posOut)),
            fd,
            if (posOut in setOf("verb", "adj")) koParadigm(infl.lemma)
            else mapOf("dict" to infl.lemma),
            koHanja(base?.extraJson),
            note,
            cl,
            support.collectConcepts(posOut, cl, listOf("ko:eomi_ending", "ko:speech_levels")),
            wiktUsageNotes = base?.usageNotes.orEmpty(),
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun matchEnding(raw: String): UniversalEntry? {
        for ((suf, gloss, meta) in ENDINGS) {
            if (!raw.endsWith(suf) || raw.length <= suf.length) continue
            val stem = raw.dropLast(suf.length)
            val (cIds, speech) = meta
            val cands = endingStemCandidates(stem, suf)
            for (lem in cands) {
                val base = koLex(lem).firstOrNull() ?: continue
                val cl = cIds.mapNotNull { support.cards[it] }
                val exc = buildList {
                    add("ko:eomi_ending")
                    if (speech in setOf("polite", "formal")) add("ko:speech_levels")
                }
                return UniversalEntry(
                    raw,
                    romHangul(raw),
                    base.shortGloss,
                    base.senses.split(" | ").take(3),
                    lem,
                    base.pos,
                    gloss,
                    listOf(
                        MorphemePiece(stem, base.shortGloss, "stem"),
                        MorphemePiece(suf, gloss, "ending"),
                    ),
                    mapOf("ending" to gloss, "speech" to speech),
                    mapOf("dict" to lem),
                    koHanja(base.extraJson),
                    "$lem + -$suf",
                    cl,
                    support.collectConcepts(base.pos, cl, exc),
                )
            }
        }
        return null
    }

    private fun endingStemCandidates(stem: String, suf: String): List<String> =
        when {
            suf.startsWith("했") ||
                suf.startsWith("해요") ||
                suf.startsWith("해서") ||
                suf.startsWith("하는") ||
                suf.startsWith("한다") ||
                suf == "한" ||
                suf == "할" -> listOf("${stem}하다", stem)
            suf.startsWith("되었") ||
                suf.startsWith("된다") ||
                suf.startsWith("되는") ||
                suf == "된" ||
                suf == "될" -> listOf("${stem}되다", "${stem}하다", stem)
            suf in setOf("이다", "인", "이라고") -> listOf(stem)
            suf in setOf("라고", "다고") -> listOf(stem, "${stem}다")
            else ->
                buildList {
                    add("${stem}다")
                    val last = stem.lastOrNull()?.let(::decompSyl)
                    if (last != null) {
                        if (last[2] == 8) add(stem.dropLast(1) + compSyl(last[0], last[1], 7) + "다")
                        if (last[2] == 17)
                            add(stem.dropLast(1) + compSyl(last[0], last[1], 0) + "다")
                        if (last[1] in setOf(0, 4) && last[2] == 0) {
                            add(stem.dropLast(1) + compSyl(last[0], 18, 0) + "다")
                        }
                    }
                    if (stem.endsWith("해") || stem.endsWith("하") || stem.endsWith("했")) {
                        add("${stem.dropLast(1)}하다")
                    }
                }
        }

    private fun matchModifierOrParticle(raw: String): UniversalEntry? {
        raw.lastOrNull()
            ?.let(::decompSyl)
            ?.takeIf { it[2] == 4 || it[2] == 8 }
            ?.let { ls ->
                val baseStem = raw.dropLast(1) + compSyl(ls[0], ls[1], 0)
                val isFut = ls[2] == 8
                for (lem in listOf("${baseStem}다", "${baseStem}르다")) {
                    val base =
                        koLex(lem).firstOrNull()?.takeIf { it.pos in setOf("verb", "adj") }
                            ?: continue
                    val modSuf = if (isFut) "ㄹ" else "ㄴ"
                    val modGloss = if (isFut) "fut. mod. (-ㄹ)" else "mod. (-ㄴ)"
                    val cl = if (isFut) listOfNotNull(support.cards["ko:e:fut"]) else emptyList()
                    return UniversalEntry(
                        raw,
                        romHangul(raw),
                        base.shortGloss,
                        base.senses.split(" | ").take(3),
                        lem,
                        base.pos,
                        modGloss,
                        listOf(
                            MorphemePiece(baseStem, base.shortGloss, "stem"),
                            MorphemePiece(modSuf, modGloss, "ending"),
                        ),
                        mapOf("ending" to modGloss, "speech" to "mod"),
                        mapOf("dict" to lem),
                        koHanja(base.extraJson),
                        "$lem + -$modSuf ($modGloss)",
                        cl,
                        support.collectConcepts(
                            base.pos,
                            cl,
                            listOf("ko:eomi_ending", "ko:batchim_allomorph"),
                        ),
                    )
                }
            }
        if (raw.length == 2 && raw[0] == '저' && raw[1] in "는를도만의랑") {
            val ps = raw[1].toString()
            val pi = support.koParticles.firstOrNull { it.first == ps }
            val cl = listOfNotNull(pi?.third?.let { support.cards[it] })
            return UniversalEntry(
                raw,
                romHangul(raw),
                "I (humble)",
                listOf("I, me (humble/polite 1st-person pronoun)"),
                "저",
                "pron",
                "+$ps (${pi?.second ?: ps})",
                listOf(
                    MorphemePiece("저", "I (humble)", "pron"),
                    MorphemePiece(ps, pi?.second ?: ps, "particle"),
                ),
                mapOf("particle" to ps),
                emptyMap(),
                emptyList(),
                "Humble 1st-person pronoun used in polite/formal Korean.",
                cl,
                support.collectConcepts(
                    "pron",
                    cl,
                    listOf("core:postposition", "ko:batchim_allomorph"),
                ),
            )
        }
        for ((pSurf, pGloss, cid) in support.koParticles) {
            if (!raw.endsWith(pSurf) || raw.length <= pSurf.length) continue
            val stem = raw.dropLast(pSurf.length)
            val base = koLex(stem).firstOrNull() ?: continue
            val cl = listOfNotNull(support.cards[cid])
            return UniversalEntry(
                raw,
                romHangul(raw),
                base.shortGloss,
                base.senses.split(" | ").take(3),
                stem,
                base.pos,
                "+$pSurf ($pGloss)",
                listOf(
                    MorphemePiece(stem, base.shortGloss, base.pos),
                    MorphemePiece(pSurf, pGloss, "particle"),
                ),
                mapOf("particle" to pSurf),
                emptyMap(),
                koHanja(base.extraJson),
                base.preferredNote,
                cl,
                support.collectConcepts(
                    base.pos,
                    cl,
                    listOf("core:postposition", "ko:batchim_allomorph"),
                ),
                wiktUsageNotes = base.usageNotes,
                wiktEtymology = base.etymo,
            )
        }
        return null
    }

    private fun matchCompound(raw: String): UniversalEntry? {
        val compCands = buildList {
            add(Triple(raw, "", "" to ""))
            for ((pSurf, pGloss, cid) in support.koParticles) {
                if (raw.endsWith(pSurf) && raw.length - pSurf.length >= 4) {
                    add(Triple(raw.dropLast(pSurf.length), pSurf, pGloss to cid))
                }
            }
        }
        for ((body, pSurf, meta) in compCands) {
            val pieces = koSplitCompound(body) ?: continue
            val morphs =
                pieces.map { (s, r) -> MorphemePiece(s, r.shortGloss, r.pos) } +
                    if (pSurf.isNotEmpty()) listOf(MorphemePiece(pSurf, meta.first, "particle"))
                    else emptyList()
            val cl =
                listOfNotNull(if (meta.second.isNotEmpty()) support.cards[meta.second] else null)
            val short =
                if (pieces.size == 2)
                    "${pieces[0].second.shortGloss} + ${pieces[1].second.shortGloss}"
                else pieces.last().second.shortGloss
            return UniversalEntry(
                raw,
                romHangul(raw),
                short.take(18),
                pieces.map { (s, r) -> "$s: ${r.shortGloss}" },
                body,
                "noun",
                "compound" + if (pSurf.isNotEmpty()) " +$pSurf" else "",
                morphs,
                buildMap {
                    put("compound", "yes")
                    if (pSurf.isNotEmpty()) put("particle", pSurf)
                },
                emptyMap(),
                pieces.flatMap { koHanja(it.second.extraJson) }.take(6),
                "Compound: ${pieces.joinToString(" + ") { it.first }}",
                cl,
                support.collectConcepts(
                    "noun",
                    cl,
                    if (pSurf.isNotEmpty()) listOf("core:postposition") else emptyList(),
                ),
            )
        }
        return null
    }

    private companion object {
        val TOKEN_RE =
            Regex(
                """[\uAC00-\uD7A3]+|[ㄱ-ㅎㅏ-ㅣ]+|[.,!?;:()\[\]"“”‘’—–\-…]+|\s+|[^\s\uAC00-\uD7A3ㄱ-ㅎㅏ-ㅣ.,!?;:()\[\]"“”‘’—–\-…]+"""
            )
        val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’—–\-…]+$""")
        val JAMO_RE = Regex("""^[ㄱ-ㅎㅏ-ㅣ]{2,}$""")
        val HANGUL_RE = Regex("""^[\uAC00-\uD7A3]+$""")
        val COMPOUND_POS = setOf("noun", "propn", "adj", "counter")
        val NASAL_JONG = setOf(1, 2, 24, 7, 19, 20, 22, 23, 25, 27, 17, 26)
        val CHO =
            arrayOf(
                "g",
                "kk",
                "n",
                "d",
                "tt",
                "r",
                "m",
                "b",
                "pp",
                "s",
                "ss",
                "",
                "j",
                "jj",
                "ch",
                "k",
                "t",
                "p",
                "h",
            )
        val JUNG =
            arrayOf(
                "a",
                "ae",
                "ya",
                "yae",
                "eo",
                "e",
                "yeo",
                "ye",
                "o",
                "wa",
                "wae",
                "oe",
                "yo",
                "u",
                "wo",
                "we",
                "wi",
                "yu",
                "eu",
                "ui",
                "i",
            )
        val JONG =
            arrayOf(
                "",
                "k",
                "k",
                "k",
                "n",
                "n",
                "n",
                "t",
                "l",
                "k",
                "m",
                "l",
                "l",
                "l",
                "p",
                "l",
                "m",
                "p",
                "p",
                "t",
                "t",
                "ng",
                "t",
                "t",
                "k",
                "t",
                "p",
                "t",
            )
        val LIAISON =
            mapOf(
                1 to "g",
                2 to "kk",
                4 to "n",
                7 to "d",
                8 to "r",
                16 to "m",
                17 to "b",
                19 to "s",
                20 to "ss",
                21 to "ng",
                22 to "j",
                23 to "ch",
                24 to "k",
                25 to "t",
                26 to "p",
                27 to "h",
            )
        val STANDALONE_PARTS =
            mapOf(
                "라고" to Triple("that (quote)", "Quotative particle after vowels", ""),
                "이라고" to Triple("that it is (quote)", "Quotative particle after consonants", ""),
                "거라고" to
                    Triple(
                        "that (future/fact)",
                        "Contraction of 것이라고 (quoted fact/plan)",
                        "ko:e:fut",
                    ),
                "을" to Triple("obj.", "Object particle after consonants", "ko:p:obj"),
                "를" to Triple("obj.", "Object particle after vowels", "ko:p:obj"),
                "은" to Triple("topic", "Topic particle after consonants", "ko:p:topic"),
                "는" to Triple("topic", "Topic particle after vowels", "ko:p:topic"),
                "이" to Triple("subj.", "Subject particle after consonants", "ko:p:subj"),
                "가" to Triple("subj.", "Subject particle after vowels", "ko:p:subj"),
                "에" to Triple("at / to", "Location/time/destination particle", "ko:p:e"),
                "에서" to Triple("at / from", "Action-location or origin particle", "ko:p:eseo"),
                "의" to Triple("of / 's", "Possessive particle", "ko:p:ui"),
                "로" to Triple("by / to", "Direction/instrument particle", "ko:p:ro"),
                "으로" to Triple("by / to", "Direction/instrument particle", "ko:p:ro"),
                "도" to Triple("also / even", "Additive particle", ""),
                "만" to Triple("only", "Limiter particle", ""),
            )
        val ENDINGS =
            listOf(
                Triple("고 있어요", "is ~ing (polite)", listOf("ko:e:prog", "ko:e:haeyo") to "polite"),
                Triple("하고있다", "is doing", listOf("ko:e:prog") to "plain"),
                Triple("고있다", "is ~ing", listOf("ko:e:prog") to "plain"),
                Triple("었다고", "said (past)", listOf("ko:e:past") to "plain"),
                Triple("았다고", "said (past)", listOf("ko:e:past") to "plain"),
                Triple("했다고", "said did", listOf("ko:e:past") to "plain"),
                Triple("하다고", "said that", emptyList<String>() to "plain"),
                Triple("된다고", "said becomes", emptyList<String>() to "plain"),
                Triple("한다고", "said does", emptyList<String>() to "plain"),
                Triple("있다고", "said exists", emptyList<String>() to "plain"),
                Triple("없다고", "said lacks", emptyList<String>() to "plain"),
                Triple("다고", "that (quote)", emptyList<String>() to "conn"),
                Triple("라고", "that (quote)", emptyList<String>() to "conn"),
                Triple("이라고", "that it is", emptyList<String>() to "conn"),
                Triple("다던", "heard that (mod.)", emptyList<String>() to "mod"),
                Triple("도록", "so that", emptyList<String>() to "conn"),
                Triple("었습니다", "past formal", listOf("ko:e:past", "ko:e:hapsyo") to "formal"),
                Triple("았습니다", "past formal", listOf("ko:e:past", "ko:e:hapsyo") to "formal"),
                Triple("했습니다", "did (formal)", listOf("ko:e:past", "ko:e:hapsyo") to "formal"),
                Triple("었어요", "past (polite)", listOf("ko:e:past", "ko:e:haeyo") to "polite"),
                Triple("았어요", "past (polite)", listOf("ko:e:past", "ko:e:haeyo") to "polite"),
                Triple("했어요", "did (polite)", listOf("ko:e:past", "ko:e:haeyo") to "polite"),
                Triple("습니다", "formal polite", listOf("ko:e:hapsyo") to "formal"),
                Triple("해요", "polite", listOf("ko:e:haeyo") to "polite"),
                Triple("어요", "polite", listOf("ko:e:haeyo") to "polite"),
                Triple("아요", "polite", listOf("ko:e:haeyo") to "polite"),
                Triple("었다", "past (plain)", listOf("ko:e:past") to "plain"),
                Triple("았다", "past (plain)", listOf("ko:e:past") to "plain"),
                Triple("했다", "did (plain)", listOf("ko:e:past") to "plain"),
                Triple("한다", "does (plain)", emptyList<String>() to "plain"),
                Triple("된다", "becomes (plain)", emptyList<String>() to "plain"),
                Triple("지만", "but", listOf("ko:e:but") to "conn"),
                Triple("어서", "because/then", listOf("ko:e:reason") to "conn"),
                Triple("아서", "because/then", listOf("ko:e:reason") to "conn"),
                Triple("해서", "because/then", listOf("ko:e:reason") to "conn"),
                Triple("으면", "if", listOf("ko:e:cond") to "conn"),
                Triple("면", "if", listOf("ko:e:cond") to "conn"),
                Triple("하는", "doing (mod.)", emptyList<String>() to "mod"),
                Triple("되는", "becoming (mod.)", emptyList<String>() to "mod"),
                Triple("한", "done (mod.)", emptyList<String>() to "mod"),
                Triple("된", "become (mod.)", emptyList<String>() to "mod"),
                Triple("할", "to do (fut. mod.)", listOf("ko:e:fut") to "mod"),
                Triple("될", "to become (fut.)", listOf("ko:e:fut") to "mod"),
                Triple("인", "that is (mod.)", emptyList<String>() to "mod"),
                Triple("게", "-ly (adv.)", emptyList<String>() to "adv"),
                Triple("는", "~ing (mod.)", emptyList<String>() to "mod"),
                Triple("은", "mod.", emptyList<String>() to "mod"),
                Triple("을", "fut. mod.", listOf("ko:e:fut") to "mod"),
                Triple("던", "used to (mod.)", emptyList<String>() to "mod"),
                Triple("고", "and / quote", emptyList<String>() to "conn"),
                Triple("며", "and / while", emptyList<String>() to "conn"),
                Triple("거나", "or", emptyList<String>() to "conn"),
            )
        val CURATED_POS =
            mapOf(
                "가장" to Triple("adv", "most", "가장"),
                "현재" to Triple("adv", "currently / now", "현재"),
                "직접" to Triple("adv", "directly", "직접"),
                "매우" to Triple("adv", "very", "매우"),
                "아주" to Triple("adv", "very", "아주"),
                "너무" to Triple("adv", "too / very", "너무"),
                "항상" to Triple("adv", "always", "항상"),
                "이미" to Triple("adv", "already", "이미"),
                "아직" to Triple("adv", "still / not yet", "아직"),
                "다시" to Triple("adv", "again", "다시"),
                "함께" to Triple("adv", "together", "함께"),
                "같이" to Triple("adv", "together / like", "같이"),
                "바로" to Triple("adv", "right / directly", "바로"),
                "거의" to Triple("adv", "almost", "거의"),
                "특히" to Triple("adv", "especially", "특히"),
                "계속" to Triple("adv", "continuously", "계속"),
                "및" to Triple("conj", "and / as well as", "및"),
                "그러나" to Triple("conj", "however / but", "그러나"),
                "그리고" to Triple("conj", "and", "그리고"),
                "또는" to Triple("conj", "or", "또는"),
                "하지만" to Triple("conj", "but", "하지만"),
                "이" to Triple("det", "this", "이"),
                "그" to Triple("det", "that / the", "그"),
                "한" to Triple("det", "one / a", "한"),
                "두" to Triple("det", "two", "두"),
                "다른" to Triple("det", "other / different", "다르다"),
                "약" to Triple("det", "approx. / about", "약"),
                "각" to Triple("det", "each", "각"),
                "이런" to Triple("det", "this kind of", "이렇다"),
                "이러한" to Triple("det", "such / these", "이러하다"),
                "그런" to Triple("det", "that kind of", "그렇다"),
                "모든" to Triple("det", "all / every", "모든"),
                "어떤" to Triple("det", "which / some", "어떤"),
                "일" to Triple("noun", "work / day", "일"),
                "된다" to Triple("verb", "becomes", "되다"),
                "된다고" to Triple("verb", "said becomes", "되다"),
                "있으며" to Triple("adj", "exists and", "있다"),
                "까지" to Triple("part", "until / up to", "까지"),
                "년간" to Triple("noun", "years (span)", "년간"),
            )
        val HOMOGRAPHS =
            mapOf(
                "나는" to listOf("나", "I (casual)", "pron", "는", "topic", "ko:p:topic"),
                "내가" to listOf("나", "I (casual)", "pron", "가", "subj.", "ko:p:subj"),
                "나를" to listOf("나", "I (casual)", "pron", "를", "obj.", "ko:p:obj"),
                "너는" to listOf("너", "you", "pron", "는", "topic", "ko:p:topic"),
                "네가" to listOf("너", "you", "pron", "가", "subj.", "ko:p:subj"),
                "그는" to listOf("그", "he / that", "pron", "는", "topic", "ko:p:topic"),
                "그가" to listOf("그", "he / that", "pron", "가", "subj.", "ko:p:subj"),
                "그들은" to listOf("그들", "they", "pron", "은", "topic", "ko:p:topic"),
                "그들이" to listOf("그들", "they", "pron", "이", "subj.", "ko:p:subj"),
                "그들의" to listOf("그들", "they", "pron", "의", "of / ’s", "ko:p:ui"),
                "일을" to listOf("일", "work / matter", "noun", "을", "obj.", "ko:p:obj"),
                "일이" to listOf("일", "work / matter", "noun", "이", "subj.", "ko:p:subj"),
                "이것은" to listOf("이것", "this thing", "pron", "은", "topic", "ko:p:topic"),
                "그것은" to listOf("그것", "that thing", "pron", "은", "topic", "ko:p:topic"),
                "사람들이" to listOf("사람들", "people", "noun", "이", "subj.", "ko:p:subj"),
                "사람들은" to listOf("사람들", "people", "noun", "은", "topic", "ko:p:topic"),
            )
    }
}
