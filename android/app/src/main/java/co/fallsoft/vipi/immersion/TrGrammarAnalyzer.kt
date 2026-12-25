package co.fallsoft.vipi.immersion

import java.io.File
import java.util.Locale

/** Offline Turkish (`tr`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class TrGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("tr", dbFile))

    override val lang = "tr"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun foldTr(s: String): String =
        s.replace('İ', 'i').replace('I', 'ı').lowercase(Locale.ROOT).trim()

    private fun trHarmony(stem: String): String {
        val v = stem.lastOrNull { it in "aeıioöuü" } ?: return ""
        return if (v in "aıou") "back vowels" else "front vowels"
    }

    private fun trHarmonyOk(stem: String, suf: String): Boolean {
        if (suf == "ki" || suf == "ken") return true
        val sv = stem.lastOrNull { it in "aeıioöuü" } ?: return true
        val fv = suf.firstOrNull { it in "aeıioöuü" } ?: return true
        return (sv in "aıou") == (fv in "aıou")
    }

    private fun queryLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ? ORDER BY freq_rank ASC LIMIT 8""",
            arrayOf(norm),
            "tr:$norm",
        )

    private fun trStemCands(stem: String): List<Pair<String, Boolean>> = buildList {
        add(stem to false)
        stem.lastOrNull()?.let { SOFT_REV[it] }?.let { add((stem.dropLast(1) + it) to true) }
        if (
            stem.length >= 3 && stem.last() !in "aeıioöuü" && stem[stem.length - 2] !in "aeıioöuü"
        ) {
            val pv = stem.dropLast(2).lastOrNull { it in "aeıioöuü" }
            val ins =
                when (pv) {
                    'a',
                    'ı' -> 'ı'
                    'o',
                    'u' -> 'u'
                    'ö',
                    'ü' -> 'ü'
                    else -> 'i'
                }
            add((stem.dropLast(1) + ins + stem.last()) to false)
        }
        if (
            stem.length >= 3 && stem.last() == stem[stem.length - 2] && stem.last() !in "aeıioöuü"
        ) {
            add(stem.dropLast(1) to false)
        }
        if (stem.isNotEmpty()) {
            val lv = stem.lastOrNull { it in "aeıioöuü" }
            add((stem + if (lv != null && lv in "aıou") "a" else "e") to false)
        }
    }

    override fun explain(text: String): UniversalMessage {
        val tokens = mutableListOf<UniversalToken>()
        val flags = mutableListOf<UniversalRegisterFlag>()
        for ((prot, seg, base) in GrammarDbSupport.splitProtected(text)) {
            if (prot) {
                tokens += UniversalToken("protected", seg, base, base + seg.length)
                continue
            }
            for (m in TOKEN_RE.findAll(seg)) {
                val v = m.value
                val st = base + m.range.first
                val en = st + v.length
                if (v.isBlank()) continue
                when {
                    PUNCT_RE.matches(v) -> tokens += UniversalToken("punct", v, st, en)
                    WORD_RE.matches(v) -> {
                        val norm = foldTr(v)
                        val rm = support.regMarkers[norm]
                        if (rm != null) flags += rm.copy(surface = v)
                        val entry = analyzeTrWord(v, norm)
                        tokens +=
                            UniversalToken(
                                "word",
                                v,
                                st,
                                en,
                                resolved = entry != null,
                                chatNotes = rm?.let { listOf(it.note) }.orEmpty(),
                                primary = entry,
                            )
                    }
                    else -> tokens += UniversalToken("other", v, st, en)
                }
            }
        }
        val folded = foldTr(text)
        val phrs =
            support.phrases
                .filter { it.pattern in folded }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val cs = mutableListOf<ClauseBracket>()
        val evIdx = tokens.indexOfFirst { t ->
            t.primary?.cards?.any { it.cardId == "tr:s:evid" } == true
        }
        if (evIdx >= 0) {
            cs +=
                ClauseBracket(
                    "evidential",
                    "-miş",
                    "Evidential past (-miş)",
                    tokens[evIdx].raw,
                    "Reported, inferred, or newly realized event.",
                    evIdx,
                    evIdx,
                )
        }
        val qIdx = tokens.indexOfFirst { it.primary?.pos == "part" && it.primary?.lemma == "mi" }
        if (qIdx >= 0) {
            cs +=
                ClauseBracket(
                    "question_clitic",
                    "mı/mi",
                    "Vowel-harmonized question clitic",
                    tokens[qIdx].raw,
                    "Written separately and harmonizes with the word before it.",
                    (qIdx - 1).coerceAtLeast(0),
                    qIdx,
                )
        }
        return UniversalMessage(
            "tr",
            false,
            text,
            if (flags.isNotEmpty()) "chat_slang_detected" else "standard",
            flags,
            phrs,
            cs,
            GrammarDbSupport.buildOcc(tokens),
            tokens,
        )
    }

    private fun analyzeTrWord(raw: String, norm: String): UniversalEntry? {
        if (Q_RE.matches(norm)) {
            val cl = listOfNotNull(support.cards["tr:q:mi"])
            return UniversalEntry(
                raw,
                "",
                "Q?",
                listOf("4-way vowel-harmonized yes/no question clitic"),
                "mi",
                "part",
                "question clitic",
                listOf(MorphemePiece(raw, "Q?", "particle")),
                mapOf("q" to "yes"),
                emptyMap(),
                emptyList(),
                "Harmonizes with the preceding word’s last vowel.",
                cl,
                support.collectConcepts("part", cl, listOf("tr:vowel_harmony", "core:question")),
            )
        }
        if ("'" in raw || "’" in raw) return parseApostropheWord(raw)
        CLOSED_FIX[norm]?.let { (cp, cg, clm) ->
            return UniversalEntry(
                raw,
                "",
                cg,
                listOf(cg),
                clm,
                cp,
                "",
                listOf(MorphemePiece(raw, cg, cp)),
                emptyMap(),
                emptyMap(),
                emptyList(),
                "",
                emptyList(),
                support.collectConcepts(cp, emptyList()),
            )
        }
        queryLex(norm)
            .firstOrNull()
            ?.takeIf { it.pos in CLOSED_POS && it.freqRank <= 1_000 }
            ?.let {
                return buildSimpleLex(raw, it)
            }
        matchTrInflection(raw, norm)?.let {
            return it
        }
        queryLex(norm).firstOrNull()?.let {
            return buildSimpleLex(raw, it)
        }
        return matchVerbSuffix(raw, norm) ?: peelTrChain(raw, norm) ?: matchNounSuffix(raw, norm)
    }

    private fun parseApostropheWord(raw: String): UniversalEntry? {
        val ps = raw.split(APOS_RE, limit = 2)
        if (ps.size != 2 || ps[1].isEmpty()) return null
        val suf = foldTr(ps[1])
        val ms = NOUN_SUFS.firstOrNull { it.first == suf }
        if (ps[0].isEmpty()) {
            val cl = listOfNotNull(ms?.third?.let { support.cards[it] })
            return UniversalEntry(
                raw,
                "",
                ms?.second ?: "-$suf",
                listOf("attached suffix -$suf"),
                "'$suf",
                "part",
                "apostrophe suffix",
                listOf(MorphemePiece(raw, ms?.second ?: suf, "suffix")),
                emptyMap(),
                emptyMap(),
                emptyList(),
                "Proper-noun apostrophe suffix (-$suf).",
                cl,
                support.collectConcepts("part", cl, listOf("tr:vowel_harmony")),
            )
        }
        val cl = mutableListOf<UniversalCard>()
        val morphs = mutableListOf(MorphemePiece(ps[0], ps[0], "propn"))
        if (suf.endsWith("ki") && suf.length > 2) {
            val bs = suf.dropLast(2)
            val ms2 = NOUN_SUFS.firstOrNull { it.first == bs }
            ms2?.third?.let { support.cards[it]?.let(cl::add) }
            support.cards["tr:p:ki"]?.let(cl::add)
            morphs += MorphemePiece(bs, ms2?.second ?: bs, "suffix")
            morphs += MorphemePiece("ki", "the one in/at", "suffix")
        } else {
            ms?.third?.let { support.cards[it]?.let(cl::add) }
            morphs += MorphemePiece(suf, ms?.second ?: suf, "suffix")
        }
        return UniversalEntry(
            raw,
            "",
            ps[0],
            listOf("${ps[0]} + -$suf (${ms?.second ?: "case"})"),
            ps[0],
            "propn",
            "-$suf",
            morphs,
            mapOf("harmony" to trHarmony(foldTr(ps[0]))),
            emptyMap(),
            emptyList(),
            "Proper noun + apostrophe suffix (-$suf).",
            cl,
            support.collectConcepts("propn", cl, listOf("tr:vowel_harmony", "core:agglutination")),
        )
    }

    private fun buildSimpleLex(raw: String, l: GrammarLexRow): UniversalEntry =
        UniversalEntry(
            raw,
            "",
            l.shortGloss,
            l.senses.split(" | ").take(3),
            l.lemma,
            l.pos,
            l.subpos,
            listOf(MorphemePiece(raw, l.shortGloss, l.pos)),
            emptyMap(),
            emptyMap(),
            emptyList(),
            l.preferredNote,
            emptyList(),
            support.collectConcepts(l.pos, emptyList()),
            wiktUsageNotes = l.usageNotes,
            wiktEtymology = l.etymo,
        )

    private fun matchTrInflection(raw: String, norm: String): UniversalEntry? {
        val inf =
            support
                .getInflByNorm(norm)
                .sortedWith(
                    compareBy(
                        {
                            if (
                                "PROG" in it.features ||
                                    "RPRT" in it.features ||
                                    "PST" in it.features
                            )
                                0
                            else 1
                        },
                        { if (it.pos == "verb") 0 else 1 },
                    )
                )
                .firstOrNull() ?: return null
        val base =
            queryLex(foldTr(inf.lemma)).firstOrNull { it.pos == inf.pos }
                ?: queryLex(foldTr(inf.lemma)).firstOrNull()
        val ps = inf.features.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cids = mutableListOf<String>()
        if ("NEG" in ps) {
            f["neg"] = "yes"
            cids += "tr:s:neg"
        }
        when {
            "FH" in ps || "RPRT" in ps || "INFR" in ps -> {
                f["tense"] = "evid. past"
                cids += "tr:s:evid"
            }
            "PST" in ps -> {
                f["tense"] = "past"
                cids += "tr:s:past"
            }
            "PROG" in ps -> {
                f["tense"] = "prog"
                cids += "tr:s:prog"
            }
            "FUT" in ps -> {
                f["tense"] = "fut"
                cids += "tr:s:fut"
            }
            "HAB" in ps -> {
                f["tense"] = "habitual"
                cids += "tr:s:aor"
            }
        }
        CASE_MAP.firstOrNull { it.first in ps }
            ?.let {
                f["case"] = it.first.lowercase(Locale.ROOT)
                cids += it.second
            }
        if ("PL" in ps && listOf("1", "2", "3").none { it in ps }) {
            f["num"] = "pl"
            cids += "tr:s:pl"
        }
        val lbl =
            listOfNotNull(f["case"], f["tense"], if (f["neg"] == "yes") "neg" else null)
                .joinToString(" ")
        val cl = cids.mapNotNull { support.cards[it] }
        val g = base?.shortGloss ?: inf.lemma
        val exc =
            listOf("tr:vowel_harmony", "core:agglutination") +
                if ("tr:s:evid" in cids) listOf("tr:evidentiality") else emptyList()
        return UniversalEntry(
            raw,
            "",
            g,
            base?.senses?.split(" | ")?.take(3) ?: listOf(inf.lemma),
            inf.lemma,
            inf.pos,
            lbl,
            listOf(MorphemePiece(raw, if (lbl.isNotEmpty()) "$g ($lbl)" else g, inf.pos)),
            f,
            mapOf("dict" to inf.lemma),
            emptyList(),
            base?.preferredNote.orEmpty(),
            cl,
            support.collectConcepts(inf.pos, cl, exc),
            wiktUsageNotes = base?.usageNotes.orEmpty(),
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun matchVerbSuffix(raw: String, norm: String): UniversalEntry? {
        for ((suf, gl, cids) in VERB_SUFS) {
            if (!norm.endsWith(suf) || norm.length <= suf.length + 1) continue
            val stem = norm.dropLast(suf.length)
            val cands =
                listOf(stem to false) +
                    (stem
                        .lastOrNull()
                        ?.let { SOFT_REV[it] }
                        ?.let {
                            listOf((stem.dropLast(1) + it) to true)
                        }
                        .orEmpty())
            for ((sb, soft) in cands) {
                for (inf in listOf("mek", "mak")) {
                    val b = queryLex(sb + inf).firstOrNull { it.pos == "verb" } ?: continue
                    val cl = cids.mapNotNull { support.cards[it] }
                    val exc =
                        listOf("tr:vowel_harmony", "core:agglutination") +
                            (if (soft) listOf("tr:consonant_softening") else emptyList()) +
                            (if ("tr:s:evid" in cids) listOf("tr:evidentiality") else emptyList())
                    return UniversalEntry(
                        raw,
                        "",
                        b.shortGloss,
                        b.senses.split(" | ").take(3),
                        b.lemma,
                        "verb",
                        gl,
                        listOf(
                            MorphemePiece(stem, b.shortGloss, "stem"),
                            MorphemePiece(suf, gl, "suffix"),
                        ),
                        mapOf("harmony" to trHarmony(sb)),
                        mapOf("dict" to b.lemma),
                        emptyList(),
                        "${b.lemma} + -$suf" + if (soft) " (softened)" else "",
                        cl,
                        support.collectConcepts("verb", cl, exc),
                    )
                }
            }
        }
        return null
    }

    private fun matchNounSuffix(raw: String, norm: String): UniversalEntry? {
        for ((suf, gl, cid) in NOUN_SUFS) {
            if (!norm.endsWith(suf) || norm.length <= suf.length + 1) continue
            val stem = norm.dropLast(suf.length)
            val cands =
                listOf(stem to false) +
                    (stem
                        .lastOrNull()
                        ?.let { SOFT_REV[it] }
                        ?.let {
                            listOf((stem.dropLast(1) + it) to true)
                        }
                        .orEmpty())
            for ((sb, soft) in cands) {
                val b =
                    queryLex(sb).firstOrNull {
                        it.pos in setOf("noun", "propn", "adj", "pron")
                    } ?: continue
                val cl = listOfNotNull(support.cards[cid])
                val trShort = GLOSS_FIX[sb] ?: b.shortGloss
                return UniversalEntry(
                    raw,
                    "",
                    trShort,
                    b.senses.split(" | ").take(3),
                    b.lemma,
                    b.pos,
                    "-$suf ($gl)",
                    listOf(
                        MorphemePiece(stem, trShort, b.pos),
                        MorphemePiece(suf, gl, "suffix"),
                    ),
                    mapOf("harmony" to trHarmony(sb)),
                    emptyMap(),
                    emptyList(),
                    "${b.lemma} + -$suf (${trHarmony(sb)})" + if (soft) " · softened" else "",
                    cl,
                    support.collectConcepts(
                        b.pos,
                        cl,
                        listOf("tr:vowel_harmony", "core:agglutination") +
                            if (soft) listOf("tr:consonant_softening") else emptyList(),
                    ),
                )
            }
        }
        return null
    }

    private data class ChainStep(val suf: String, val gl: String, val cid: String, val isV: Boolean)

    private class ChainSearchState {
        var bestScore = Int.MIN_VALUE
        var bestRow: GrammarLexRow? = null
        var bestSoft = false
        var bestSteps: List<ChainStep> = emptyList()
    }

    private fun peelTrChain(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        val state = ChainSearchState()
        searchChain(norm, 0, emptyList(), state)
        val b = state.bestRow ?: return null
        val peeled = state.bestSteps.reversed()
        val stemSurf = norm.dropLast(peeled.sumOf { it.suf.length })
        val sh = GLOSS_FIX[b.lemma] ?: b.shortGloss
        val morphs =
            listOf(MorphemePiece(stemSurf, sh, b.pos)) +
                peeled.map { MorphemePiece(it.suf, it.gl, "suffix") }
        val cids = peeled.mapNotNull { it.cid.takeIf(String::isNotEmpty) }.distinct()
        val cl = cids.mapNotNull { support.cards[it] }
        val exc =
            listOf("tr:vowel_harmony", "core:agglutination") +
                (if (state.bestSoft) listOf("tr:consonant_softening") else emptyList()) +
                (if ("tr:s:evid" in cids) listOf("tr:evidentiality") else emptyList())
        return UniversalEntry(
            raw,
            "",
            sh,
            b.senses.split(" | ").take(3),
            b.lemma,
            b.pos,
            "-${peeled.joinToString("-") { it.suf }}",
            morphs,
            mapOf("harmony" to trHarmony(b.lemma), "layers" to peeled.size.toString()),
            if (b.pos == "verb") mapOf("dict" to b.lemma) else emptyMap(),
            emptyList(),
            "${b.lemma} + ${peeled.joinToString(" + ") { "-${it.suf}" }} (${trHarmony(b.lemma)})" +
                if (state.bestSoft) " · softened" else "",
            cl,
            support.collectConcepts(b.pos, cl, exc),
        )
    }

    private fun searchChain(
        rem: String,
        slotMin: Int,
        peeled: List<ChainStep>,
        state: ChainSearchState,
    ) {
        if (peeled.isNotEmpty()) tryCommitChain(rem, peeled, state)
        if (peeled.size >= 6 || rem.length < 3) return
        if (rem.endsWith("ki") && rem.length >= 4 && peeled.lastOrNull()?.suf != "ki") {
            searchChain(
                rem.dropLast(2),
                1,
                peeled + ChainStep("ki", "the one in/at", "tr:p:ki", false),
                state,
            )
        }
        if (slotMin <= 0) stepCop(rem, peeled, state)
        if (slotMin <= 1) stepList(rem, 2, peeled, CHAIN_CASE, state)
        if (slotMin <= 2) stepList(rem, 3, peeled, CHAIN_POSS, state)
        if (slotMin <= 3) stepPlural(rem, peeled, state)
        if (slotMin <= 4) stepDeriv(rem, peeled, state)
    }

    private fun tryCommitChain(rem: String, peeled: List<ChainStep>, state: ChainSearchState) {
        val wantV = peeled.last().isV
        for ((sb, soft) in trStemCands(rem)) {
            if (sb.length < 2) continue
            val hit =
                if (wantV) {
                    listOf("mek", "mak").firstNotNullOfOrNull { inf ->
                        queryLex(sb + inf)
                            .firstOrNull { it.pos == "verb" }
                            ?.let { it to (sb + inf) }
                    }
                } else {
                    (queryLex(sb).firstOrNull { it.pos in setOf("noun", "adj", "pron", "num") }
                            ?: queryLex(sb).firstOrNull { it.pos == "propn" })
                        ?.let { it to sb }
                }
            if (hit != null) {
                val (row, lem) = hit
                val sc =
                    lem.length * 10 -
                        peeled.size -
                        (if (soft) 2 else 0) -
                        (if (row.pos == "propn") 22 else 0)
                if (sc > state.bestScore) {
                    state.bestScore = sc
                    state.bestRow = row
                    state.bestSoft = soft
                    state.bestSteps = peeled
                }
                break
            }
        }
    }

    private fun stepCop(rem: String, peeled: List<ChainStep>, state: ChainSearchState) {
        for ((s, g) in CHAIN_COP) {
            if (
                rem.endsWith(s) &&
                    rem.length - s.length >= 2 &&
                    trHarmonyOk(rem.dropLast(s.length), s)
            ) {
                searchChain(rem.dropLast(s.length), 1, peeled + ChainStep(s, g, "", false), state)
            }
        }
    }

    private fun stepList(
        rem: String,
        nextSlot: Int,
        peeled: List<ChainStep>,
        items: List<Triple<String, String, String>>,
        state: ChainSearchState,
    ) {
        for ((s, g, c) in items) {
            if (
                rem.endsWith(s) &&
                    rem.length - s.length >= 2 &&
                    trHarmonyOk(rem.dropLast(s.length), s)
            ) {
                searchChain(
                    rem.dropLast(s.length),
                    nextSlot,
                    peeled + ChainStep(s, g, c, false),
                    state,
                )
            }
        }
    }

    private fun stepPlural(rem: String, peeled: List<ChainStep>, state: ChainSearchState) {
        for (s in listOf("lar", "ler")) {
            if (
                rem.endsWith(s) &&
                    rem.length - s.length >= 2 &&
                    trHarmonyOk(rem.dropLast(s.length), s)
            ) {
                searchChain(
                    rem.dropLast(s.length),
                    4,
                    peeled + ChainStep(s, "plural", "tr:s:pl", false),
                    state,
                )
            }
        }
    }

    private fun stepDeriv(rem: String, peeled: List<ChainStep>, state: ChainSearchState) {
        for ((s, g, isV) in CHAIN_DERIV) {
            if (
                rem.endsWith(s) &&
                    rem.length - s.length >= 2 &&
                    trHarmonyOk(rem.dropLast(s.length), s)
            ) {
                val cid = if (s in setOf("mış", "miş", "muş", "müş")) "tr:s:evid" else ""
                searchChain(rem.dropLast(s.length), 5, peeled + ChainStep(s, g, cid, isV), state)
            }
        }
    }

    private companion object {
        val TOKEN_RE = Regex("""[A-Za-zÇĞİÖŞÜçğıöşü'’]+|[.,!?;:()\[\]"“”‘’—–\-…]+|\s+|.""")
        val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’—–\-…]+$""")
        val WORD_RE = Regex("""^[A-Za-zÇĞİÖŞÜçğıöşü'’]+$""")
        val APOS_RE = Regex("['’]")
        val Q_RE =
            Regex(
                """^(mı|mi|mu|mü)(yım|yim|yum|yüm|sın|sin|sun|sün|yız|yiz|yuz|yüz|sınız|siniz|sunuz|sünüz|lar|ler)?$"""
            )
        val CLOSED_POS = setOf("part", "prep", "conj", "pron", "det", "adv")
        val SOFT_REV = mapOf('b' to 'p', 'c' to 'ç', 'd' to 't', 'ğ' to 'k')
        val CASE_MAP =
            listOf(
                "LOC" to "tr:c:loc",
                "ABL" to "tr:c:abl",
                "DAT" to "tr:c:dat",
                "ACC" to "tr:c:acc",
                "GEN" to "tr:c:gen",
                "INS" to "tr:c:ins",
            )
        val GLOSS_FIX =
            mapOf(
                "ev" to "house / home",
                "iş" to "work",
                "yol" to "road",
                "su" to "water",
                "gün" to "day",
                "yıl" to "year",
                "hak" to "right",
            )
        val CLOSED_FIX =
            mapOf(
                "ve" to Triple("conj", "and", "ve"),
                "veya" to Triple("conj", "or", "veya"),
                "ya" to Triple("conj", "or", "ya"),
                "ama" to Triple("conj", "but", "ama"),
                "ancak" to Triple("adv", "however / only", "ancak"),
                "fakat" to Triple("conj", "but", "fakat"),
                "çünkü" to Triple("conj", "because", "çünkü"),
                "hem" to Triple("conj", "both", "hem"),
                "abd" to Triple("propn", "USA", "ABD"),
                "yer" to Triple("noun", "place", "yer"),
                "sahip" to Triple("adj", "having / owner", "sahip"),
                "arasında" to Triple("noun", "between / among", "ara"),
                "bir" to Triple("det", "a / one", "bir"),
                "bu" to Triple("det", "this", "bu"),
                "şu" to Triple("det", "that", "şu"),
                "her" to Triple("det", "every / each", "her"),
                "diğer" to Triple("det", "other", "diğer"),
                "tüm" to Triple("det", "all", "tüm"),
                "bütün" to Triple("det", "whole / all", "bütün"),
                "bazı" to Triple("det", "some", "bazı"),
                "o" to Triple("pron", "he/she/it/that", "o"),
                "var" to Triple("adj", "there is / exists", "var"),
                "yok" to Triple("adj", "there is no", "yok"),
                "değil" to Triple("aux", "is not", "değil"),
                "ise" to Triple("aux", "as for / if", "ise"),
                "olarak" to Triple("aux", "as / being", "olmak"),
                "olan" to Triple("aux", "being / which is", "olmak"),
                "oldu" to Triple("aux", "became / was", "olmak"),
                "için" to Triple("prep", "for", "için"),
                "ile" to Triple("prep", "with", "ile"),
                "gibi" to Triple("prep", "like / as", "gibi"),
                "kadar" to Triple("prep", "until / as much", "kadar"),
                "göre" to Triple("prep", "according to", "göre"),
                "karşı" to Triple("prep", "against", "karşı"),
                "sonra" to Triple("prep", "after", "sonra"),
                "önce" to Triple("prep", "before", "önce"),
                "birlikte" to Triple("prep", "together with", "birlikte"),
                "ardından" to Triple("prep", "after / following", "ardından"),
                "tarafından" to Triple("prep", "by (agent)", "tarafından"),
                "rağmen" to Triple("prep", "despite", "rağmen"),
                "boyunca" to Triple("prep", "throughout", "boyunca"),
                "üzere" to Triple("prep", "in order to", "üzere"),
                "de" to Triple("adv", "also / too", "de"),
                "da" to Triple("adv", "also / too", "de"),
                "ki" to Triple("prep", "that (rel.)", "ki"),
                "çok" to Triple("adv", "very / much", "çok"),
                "daha" to Triple("adv", "more", "daha"),
                "en" to Triple("adv", "most", "en"),
                "sadece" to Triple("adv", "only", "sadece"),
            )
        val NOUN_SUFS =
            listOf(
                Triple("dekilerden", "from those in", "tr:p:ki"),
                Triple("dakilerden", "from those in", "tr:p:ki"),
                Triple("lerinizde", "in your ~s", "tr:c:loc"),
                Triple("larınızda", "in your ~s", "tr:c:loc"),
                Triple("lerde", "in ~s", "tr:c:loc"),
                Triple("larda", "in ~s", "tr:c:loc"),
                Triple("lerden", "from ~s", "tr:c:abl"),
                Triple("lardan", "from ~s", "tr:c:abl"),
                Triple("ler", "plural", "tr:s:pl"),
                Triple("lar", "plural", "tr:s:pl"),
                Triple("deki", "the one in", "tr:p:ki"),
                Triple("daki", "the one in", "tr:p:ki"),
                Triple("den", "from / than", "tr:c:abl"),
                Triple("dan", "from / than", "tr:c:abl"),
                Triple("ten", "from / than", "tr:c:abl"),
                Triple("tan", "from / than", "tr:c:abl"),
                Triple("de", "in / at / on", "tr:c:loc"),
                Triple("da", "in / at / on", "tr:c:loc"),
                Triple("te", "in / at / on", "tr:c:loc"),
                Triple("ta", "in / at / on", "tr:c:loc"),
                Triple("nin", "of / ’s", "tr:c:gen"),
                Triple("nın", "of / ’s", "tr:c:gen"),
                Triple("ye", "to / for", "tr:c:dat"),
                Triple("ya", "to / for", "tr:c:dat"),
                Triple("e", "to / for", "tr:c:dat"),
                Triple("a", "to / for", "tr:c:dat"),
                Triple("yi", "the (acc.)", "tr:c:acc"),
                Triple("yı", "the (acc.)", "tr:c:acc"),
                Triple("i", "the / its", "tr:c:acc"),
                Triple("ı", "the / its", "tr:c:acc"),
                Triple("u", "the / its", "tr:c:acc"),
                Triple("ü", "the / its", "tr:c:acc"),
            )
        val VERB_SUFS =
            listOf(
                Triple("miyorum", "not ~ing (1s)", listOf("tr:s:neg", "tr:s:prog")),
                Triple("mıyorum", "not ~ing (1s)", listOf("tr:s:neg", "tr:s:prog")),
                Triple("iyorum", "~ing (1s)", listOf("tr:s:prog")),
                Triple("ıyorum", "~ing (1s)", listOf("tr:s:prog")),
                Triple("eceğim", "will (1s)", listOf("tr:s:fut")),
                Triple("acağım", "will (1s)", listOf("tr:s:fut")),
                Triple("miş", "apparently (evid.)", listOf("tr:s:evid")),
                Triple("mış", "apparently (evid.)", listOf("tr:s:evid")),
                Triple("muş", "apparently (evid.)", listOf("tr:s:evid")),
                Triple("müş", "apparently (evid.)", listOf("tr:s:evid")),
                Triple("dik", "past (1p, seen)", listOf("tr:s:past")),
                Triple("dık", "past (1p, seen)", listOf("tr:s:past")),
                Triple("dim", "past (1s, seen)", listOf("tr:s:past")),
                Triple("dım", "past (1s, seen)", listOf("tr:s:past")),
                Triple("di", "past (seen)", listOf("tr:s:past")),
                Triple("dı", "past (seen)", listOf("tr:s:past")),
            )
        val CHAIN_COP =
            listOf(
                "dır" to "is",
                "dir" to "is",
                "dur" to "is",
                "dür" to "is",
                "tır" to "is",
                "tir" to "is",
                "tur" to "is",
                "tür" to "is",
                "ken" to "while",
                "sınız" to "you (pl.)",
                "siniz" to "you (pl.)",
                "sunuz" to "you (pl.)",
                "sünüz" to "you (pl.)",
                "sın" to "you",
                "sin" to "you",
                "sun" to "you",
                "sün" to "you",
                "yım" to "I am",
                "yim" to "I am",
                "yum" to "I am",
                "yüm" to "I am",
                "yız" to "we are",
                "yiz" to "we are",
                "yuz" to "we are",
                "yüz" to "we are",
            )
        val CHAIN_CASE =
            listOf(
                Triple("ndan", "from (its)", "tr:c:abl"),
                Triple("nden", "from (its)", "tr:c:abl"),
                Triple("nda", "in (its)", "tr:c:loc"),
                Triple("nde", "in (its)", "tr:c:loc"),
                Triple("dan", "from", "tr:c:abl"),
                Triple("den", "from", "tr:c:abl"),
                Triple("tan", "from", "tr:c:abl"),
                Triple("ten", "from", "tr:c:abl"),
                Triple("da", "in / at", "tr:c:loc"),
                Triple("de", "in / at", "tr:c:loc"),
                Triple("ta", "in / at", "tr:c:loc"),
                Triple("te", "in / at", "tr:c:loc"),
                Triple("nın", "of", "tr:c:gen"),
                Triple("nin", "of", "tr:c:gen"),
                Triple("nun", "of", "tr:c:gen"),
                Triple("nün", "of", "tr:c:gen"),
                Triple("ın", "of", "tr:c:gen"),
                Triple("in", "of", "tr:c:gen"),
                Triple("un", "of", "tr:c:gen"),
                Triple("ün", "of", "tr:c:gen"),
                Triple("yla", "with", "tr:c:ins"),
                Triple("yle", "with", "tr:c:ins"),
                Triple("la", "with", "tr:c:ins"),
                Triple("le", "with", "tr:c:ins"),
                Triple("ya", "to", "tr:c:dat"),
                Triple("ye", "to", "tr:c:dat"),
                Triple("na", "to (its)", "tr:c:dat"),
                Triple("ne", "to (its)", "tr:c:dat"),
                Triple("a", "to", "tr:c:dat"),
                Triple("e", "to", "tr:c:dat"),
                Triple("yı", "acc.", "tr:c:acc"),
                Triple("yi", "acc.", "tr:c:acc"),
                Triple("yu", "acc.", "tr:c:acc"),
                Triple("yü", "acc.", "tr:c:acc"),
                Triple("nı", "its (acc.)", "tr:c:acc"),
                Triple("ni", "its (acc.)", "tr:c:acc"),
                Triple("ı", "the / its", "tr:c:acc"),
                Triple("i", "the / its", "tr:c:acc"),
                Triple("u", "the / its", "tr:c:acc"),
                Triple("ü", "the / its", "tr:c:acc"),
            )
        val CHAIN_POSS =
            listOf(
                Triple("ımız", "our", ""),
                Triple("imiz", "our", ""),
                Triple("umuz", "our", ""),
                Triple("ümüz", "our", ""),
                Triple("ınız", "your (pl.)", ""),
                Triple("iniz", "your (pl.)", ""),
                Triple("unuz", "your (pl.)", ""),
                Triple("ünüz", "your (pl.)", ""),
                Triple("sı", "its", "tr:c:gen"),
                Triple("si", "its", "tr:c:gen"),
                Triple("su", "its", "tr:c:gen"),
                Triple("sü", "its", "tr:c:gen"),
                Triple("mız", "our", ""),
                Triple("miz", "our", ""),
                Triple("ım", "my", ""),
                Triple("im", "my", ""),
                Triple("um", "my", ""),
                Triple("üm", "my", ""),
                Triple("ı", "its", "tr:c:gen"),
                Triple("i", "its", "tr:c:gen"),
                Triple("u", "its", "tr:c:gen"),
                Triple("ü", "its", "tr:c:gen"),
            )
        val CHAIN_DERIV =
            listOf(
                Triple("dığ", "that (did)", true),
                Triple("diğ", "that (did)", true),
                Triple("duğ", "that (did)", true),
                Triple("düğ", "that (did)", true),
                Triple("tığ", "that (did)", true),
                Triple("tiğ", "that (did)", true),
                Triple("acağ", "will", true),
                Triple("eceğ", "will", true),
                Triple("ma", "-ing / noun", true),
                Triple("me", "-ing / noun", true),
                Triple("mış", "evid.", true),
                Triple("miş", "evid.", true),
                Triple("muş", "evid.", true),
                Triple("müş", "evid.", true),
                Triple("lık", "-ness", false),
                Triple("lik", "-ness", false),
                Triple("luk", "-ness", false),
                Triple("lük", "-ness", false),
                Triple("sız", "without", false),
                Triple("siz", "without", false),
                Triple("lı", "with/from", false),
                Triple("li", "with/from", false),
            )
    }
}
