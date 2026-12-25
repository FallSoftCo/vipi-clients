package co.fallsoft.vipi.immersion

import java.io.File
import java.util.Locale
import org.json.JSONObject

/** Offline Russian (`ru`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class RuGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("ru", dbFile))

    override val lang = "ru"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun foldRu(s: String): String =
        s.replace("\u0301", "").replace('ё', 'е').replace('Ё', 'Е').lowercase(Locale.ROOT).trim()

    private fun translitRu(s: String): String = buildString {
        for (c in s.replace("\u0301", "")) append(RU_LAT[c.lowercaseChar()] ?: c)
    }

    private fun queryLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY CASE WHEN short_gloss LIKE 'The name of%' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('pron','prep','conj','part','det') AND freq_rank <= 500 THEN 0 ELSE 1 END,
                 freq_rank ASC LIMIT 8""",
            arrayOf(norm),
            "ru:$norm",
        )

    private fun ruFeats(
        feats: String,
        aspect: String,
    ): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cs = mutableListOf<String>()
        if ("NFIN" in parts) {
            cs += "ru:form:NFIN"
            if (aspect == "pfv") cs += "ru:asp:PFV" else if (aspect == "impf") cs += "ru:asp:IPFV"
            return Triple(
                buildMap {
                    put("form", "inf")
                    if (aspect.isNotEmpty()) put("asp", aspect)
                },
                cs,
                "inf. $aspect".trim(),
            )
        }
        for (c in listOf("NOM", "GEN", "DAT", "ACC", "INS", "ESS")) {
            if (c in parts) {
                f["case"] = if (c == "ESS") "prep" else c.lowercase(Locale.ROOT)
                cs += "ru:case:$c"
                break
            }
        }
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cs += "ru:mood:IMP"
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cs += "ru:tense:PST"
            }
            "FUT" in parts || ("PRS" in parts && aspect == "pfv") -> {
                f["tense"] = "fut"
                cs += "ru:tense:FUT"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cs += "ru:tense:PRS"
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            cs += "ru:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            cs += "ru:asp:IPFV"
        }
        for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
        val lbl =
            listOfNotNull(
                    f["case"],
                    f["gen"],
                    f["per"]?.let { "$it${f["num"].orEmpty()}" } ?: f["num"],
                    f["tense"],
                    f["asp"],
                )
                .joinToString(" ")
        return Triple(f, cs, lbl)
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
                        val norm = foldRu(v)
                        val rm = support.regMarkers[norm]
                        if (rm != null) flags += rm.copy(surface = v)
                        val entry = analyzeRuWord(v, norm)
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
        val wt = tokens.filter { it.kind == "word" }
        val joined = " ${wt.joinToString(" ") { foldRu(it.raw) }} "
        val phrs =
            support.phrases
                .filter { " ${it.pattern} " in joined }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val cs = mutableListOf<ClauseBracket>()
        val wtIdx = tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
        for (i in 0 until wt.size - 1) {
            val cName = PREP_CASES[foldRu(wt[i].raw)] ?: continue
            cs +=
                ClauseBracket(
                    "prep_case",
                    "+${cName.take(4)}",
                    "Preposition ${wt[i].raw} + $cName",
                    "${wt[i].raw} ${wt[i + 1].raw}",
                    "“${wt[i].raw}” governs $cName case.",
                    wtIdx[i],
                    wtIdx[i + 1],
                )
            break
        }
        return UniversalMessage(
            "ru",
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

    private fun analyzeRuWord(raw: String, norm: String): UniversalEntry? {
        FUNC_OVERRIDE[norm]?.let { (rp, rlem, rgl, rsub) ->
            val cl =
                when {
                    "past" in rsub -> listOfNotNull(support.cards["ru:tense:PST"])
                    "fut" in rsub -> listOfNotNull(support.cards["ru:tense:FUT"])
                    else -> emptyList()
                }
            return UniversalEntry(
                raw,
                translitRu(raw),
                rgl,
                listOf("$rgl ($rlem)"),
                rlem,
                rp,
                rsub,
                listOf(MorphemePiece(raw, rgl, rp)),
                if (rsub.isNotEmpty()) mapOf("role" to rsub) else emptyMap(),
                emptyMap(),
                emptyList(),
                "",
                cl,
                support.collectConcepts(if (rp == "aux") "verb" else rp, cl),
            )
        }
        val lex = queryLex(norm).firstOrNull()
        val infl =
            support
                .getInflByNorm(norm)
                .sortedWith(
                    compareBy(
                        { if (it.pos == "verb") 0 else 1 },
                        { if ("NOM" in it.features || "ACC" in it.features) 0 else 1 },
                    )
                )
                .firstOrNull()
        if (
            infl != null &&
                (lex == null ||
                    (infl.pos == "verb" &&
                        lex.pos !in setOf("prep", "conj", "pron", "part", "intj", "verb")))
        ) {
            val base =
                queryLex(foldRu(infl.lemma)).firstOrNull { it.pos == infl.pos }
                    ?: queryLex(foldRu(infl.lemma)).firstOrNull()
            val ex =
                if (base?.extraJson?.startsWith("{") == true) JSONObject(base.extraJson)
                else JSONObject()
            val asp = ex.optString("asp")
            val (fd, fcs, flbl) = ruFeats(infl.features, asp)
            val cl = fcs.mapNotNull { support.cards[it] }
            val g = base?.shortGloss ?: infl.lemma
            return UniversalEntry(
                raw,
                translitRu(raw),
                g,
                base?.senses?.split(" | ")?.take(3) ?: listOf(infl.lemma),
                ex.optString("stress").ifEmpty { infl.lemma },
                infl.pos,
                flbl,
                listOf(MorphemePiece(raw, if (flbl.isNotEmpty()) "$g ($flbl)" else g, infl.pos)),
                fd,
                emptyMap(),
                emptyList(),
                base?.preferredNote.orEmpty(),
                cl,
                support.collectConcepts(
                    infl.pos,
                    cl,
                    if ("case" in fd) listOf("ru:six_cases")
                    else if (asp.isNotEmpty()) listOf("ru:aspect_pairs") else emptyList(),
                ),
                wiktUsageNotes = base?.usageNotes.orEmpty(),
                wiktEtymology = base?.etymo.orEmpty(),
            )
        }
        if (lex != null) return buildRuLexEntry(raw, norm, lex, infl)
        return ruSuffixFallback(raw, norm)
    }

    private fun buildRuLexEntry(
        raw: String,
        norm: String,
        lex: GrammarLexRow,
        infl: GrammarInflRow?,
    ): UniversalEntry {
        val ex = if (lex.extraJson.startsWith("{")) JSONObject(lex.extraJson) else JSONObject()
        var fd = buildMap {
            ex.optString("gen").takeIf { it.isNotEmpty() }?.let { put("gen", it) }
            ex.optString("asp").takeIf { it.isNotEmpty() }?.let { put("asp", it) }
        }
        var cl =
            listOfNotNull(
                ex.optString("asp")
                    .takeIf { it.isNotEmpty() }
                    ?.let {
                        support.cards[if (it == "pfv") "ru:asp:PFV" else "ru:asp:IPFV"]
                    }
            )
        var lbl = lex.subpos
        if (lex.pos == "verb" && infl != null) {
            val (d, fcs, fl) = ruFeats(infl.features, ex.optString("asp"))
            fd = d
            lbl = fl
            cl = fcs.mapNotNull { support.cards[it] }
        } else {
            PREP_CASES[norm]?.let { lbl = "+$it" }
        }
        val cleanRu =
            GLOSS_FIX[norm]
                ?: lex.shortGloss.let {
                    if (it.startsWith("[")) it.trimStart('[').substringBefore(']').take(14) else it
                }
        return UniversalEntry(
            raw,
            lex.reading.ifEmpty { translitRu(raw) },
            cleanRu,
            lex.senses.split(" | ").take(3),
            ex.optString("stress").ifEmpty { lex.lemma },
            lex.pos,
            lbl,
            listOf(MorphemePiece(raw, cleanRu, lex.pos)),
            fd,
            emptyMap(),
            emptyList(),
            lex.preferredNote,
            cl,
            support.collectConcepts(
                lex.pos,
                cl,
                if (lex.pos == "noun") listOf("ru:six_cases")
                else if (ex.optString("asp").isNotEmpty()) listOf("ru:aspect_pairs")
                else emptyList(),
            ),
            wiktUsageNotes = lex.usageNotes,
            wiktEtymology = lex.etymo,
        )
    }

    private fun ruSuffixFallback(raw: String, norm: String): UniversalEntry? {
        if (norm.length >= 5 && (norm.endsWith("ся") || norm.endsWith("сь"))) {
            val baseR = norm.dropLast(2)
            val rInfl = support.getInflByNorm(baseR).firstOrNull { it.pos == "verb" }
            if (rInfl != null) {
                val b = queryLex(foldRu(rInfl.lemma)).firstOrNull()
                val g = b?.shortGloss ?: rInfl.lemma
                return UniversalEntry(
                    raw,
                    translitRu(raw),
                    g,
                    b?.senses?.split(" | ")?.take(3) ?: listOf(rInfl.lemma),
                    "${rInfl.lemma}ся",
                    "verb",
                    "refl.",
                    listOf(
                        MorphemePiece(baseR, g, "verb"),
                        MorphemePiece(norm.takeLast(2), "self/pass.", "suffix"),
                    ),
                    mapOf("refl" to "yes"),
                    emptyMap(),
                    emptyList(),
                    "Reflexive/passive verb (-${norm.takeLast(2)}).",
                    emptyList(),
                    support.collectConcepts("verb", emptyList(), listOf("core:reflexive")),
                )
            }
            queryLex(baseR)
                .firstOrNull { it.pos == "verb" }
                ?.let { b ->
                    return UniversalEntry(
                        raw,
                        translitRu(raw),
                        b.shortGloss,
                        b.senses.split(" | ").take(3),
                        "${b.lemma}ся",
                        "verb",
                        "refl.",
                        listOf(
                            MorphemePiece(baseR, b.shortGloss, "verb"),
                            MorphemePiece(norm.takeLast(2), "self/pass.", "suffix"),
                        ),
                        mapOf("refl" to "yes"),
                        emptyMap(),
                        emptyList(),
                        "Reflexive/passive verb (-${norm.takeLast(2)}).",
                        emptyList(),
                        support.collectConcepts("verb", emptyList(), listOf("core:reflexive")),
                    )
                }
        }
        if (norm.length >= 5) {
            for ((aend, lbl) in ADJ_ENDINGS) {
                if (!norm.endsWith(aend)) continue
                val astem = norm.dropLast(aend.length)
                for (nom in listOf("ый", "ий", "ой")) {
                    val b = queryLex(astem + nom).firstOrNull { it.pos == "adj" } ?: continue
                    return UniversalEntry(
                        raw,
                        translitRu(raw),
                        b.shortGloss,
                        b.senses.split(" | ").take(3),
                        b.lemma,
                        "adj",
                        lbl,
                        listOf(
                            MorphemePiece(astem, b.shortGloss, "adj"),
                            MorphemePiece(aend, lbl, "suffix"),
                        ),
                        mapOf("case" to lbl),
                        emptyMap(),
                        emptyList(),
                        "Adjective form of ${b.lemma} ($lbl).",
                        emptyList(),
                        support.collectConcepts("adj", emptyList(), listOf("ru:six_cases")),
                    )
                }
            }
        }
        if (norm.length >= 4 && norm.last() in "еиуюыая") {
            val end = norm.last()
            for (rep in NOUN_END_MAP[end].orEmpty()) {
                val stem =
                    if (end == 'и' && rep == "ия" && norm.endsWith("ии")) norm.dropLast(1) + "я"
                    else norm.dropLast(1) + rep
                val b = queryLex(stem).firstOrNull { it.pos in setOf("noun", "propn") } ?: continue
                val cLbl =
                    when (end) {
                        'е' -> "prep/dat"
                        'и' -> "gen/prep"
                        'у',
                        'ю' -> "dat"
                        else -> "gen/pl"
                    }
                val cl =
                    listOfNotNull(support.cards[if (end == 'е') "ru:case:ESS" else "ru:case:GEN"])
                return UniversalEntry(
                    raw,
                    translitRu(raw),
                    b.shortGloss,
                    b.senses.split(" | ").take(3),
                    b.lemma,
                    b.pos,
                    cLbl,
                    listOf(MorphemePiece(raw, "${b.shortGloss} ($cLbl)", b.pos)),
                    mapOf("case" to cLbl),
                    emptyMap(),
                    emptyList(),
                    "Case form of ${b.lemma} ($cLbl).",
                    cl,
                    support.collectConcepts(b.pos, cl, listOf("ru:six_cases")),
                )
            }
        }
        return null
    }

    private companion object {
        val TOKEN_RE = Regex("""[А-Яа-яЁё\u0301]+|[.,!?;:()\[\]"“”«»—–\-…]+|\s+|.""")
        val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]+$""")
        val WORD_RE = Regex("""^[А-Яа-яЁё\u0301]+$""")
        val RU_LAT =
            mapOf(
                'а' to "a",
                'б' to "b",
                'в' to "v",
                'г' to "g",
                'д' to "d",
                'е' to "e",
                'ё' to "yo",
                'ж' to "zh",
                'з' to "z",
                'и' to "i",
                'й' to "y",
                'к' to "k",
                'л' to "l",
                'м' to "m",
                'н' to "n",
                'о' to "o",
                'п' to "p",
                'р' to "r",
                'с' to "s",
                'т' to "t",
                'у' to "u",
                'ф' to "f",
                'х' to "kh",
                'ц' to "ts",
                'ч' to "ch",
                'ш' to "sh",
                'щ' to "shch",
                'ъ' to "",
                'ы' to "y",
                'ь' to "'",
                'э' to "e",
                'ю' to "yu",
                'я' to "ya",
            )
        val GLOSS_FIX =
            mapOf(
                "в" to "in / into",
                "во" to "in / into",
                "на" to "on / to",
                "с" to "with / from",
                "со" to "with / from",
                "у" to "by / at",
                "из" to "from",
                "от" to "from",
                "до" to "until",
                "без" to "without",
                "для" to "for",
                "к" to "to",
                "по" to "by / along",
                "о" to "about",
                "об" to "about",
                "я" to "I",
            )
        val PREP_CASES =
            mapOf(
                "у" to "genitive",
                "из" to "genitive",
                "от" to "genitive",
                "до" to "genitive",
                "без" to "genitive",
                "для" to "genitive",
                "к" to "dative",
                "по" to "dative",
                "с" to "instrumental",
                "о" to "prepositional",
                "об" to "prepositional",
                "в" to "prep (loc.) / acc (dir.)",
                "на" to "prep (loc.) / acc (dir.)",
            )
        val ADJ_ENDINGS =
            listOf(
                "ого" to "gen/acc m/n",
                "его" to "gen/acc m/n",
                "ому" to "dat m/n",
                "ему" to "dat m/n",
                "ыми" to "ins pl",
                "ими" to "ins pl",
                "ую" to "acc f",
                "юю" to "acc f",
                "ой" to "gen/dat/ins/prep f",
                "ей" to "gen/dat/ins/prep f",
                "ых" to "gen/prep pl",
                "их" to "gen/prep pl",
                "ым" to "ins/dat",
                "им" to "ins/dat",
                "ые" to "pl",
                "ие" to "pl",
                "ое" to "n",
                "ее" to "n",
                "ая" to "f",
                "яя" to "f",
            )
        val NOUN_END_MAP =
            mapOf(
                'е' to listOf("а", "я", "ь", "й", ""),
                'и' to listOf("ия", "ь", "а", "я", "й"),
                'у' to listOf("", "о", "а"),
                'ю' to listOf("ь", "я", "й"),
                'ы' to listOf("а", ""),
                'а' to listOf("", "о"),
                'я' to listOf("ь", "й"),
            )
        val FUNC_OVERRIDE =
            mapOf(
                "сша" to listOf("propn", "США", "United States", "abbr."),
                "его" to listOf("det", "он", "his / him", "gen/acc"),
                "ее" to listOf("det", "она", "her / hers", "gen/acc"),
                "их" to listOf("det", "они", "their / them", "gen/acc"),
                "людей" to listOf("noun", "человек", "people (gen/acc pl)", "gen/acc pl"),
                "людям" to listOf("noun", "человек", "to people (dat pl)", "dat pl"),
                "людьми" to listOf("noun", "человек", "by people (ins pl)", "ins pl"),
                "людях" to listOf("noun", "человек", "people (prep pl)", "prep pl"),
                "больше" to listOf("adv", "много", "more / bigger", "comp"),
                "меньше" to listOf("adv", "мало", "less / smaller", "comp"),
                "это" to listOf("pron", "этот", "this / it", "n"),
                "этой" to listOf("det", "этот", "this (f.)", "f.gen/dat/ins/prep"),
                "этого" to listOf("det", "этот", "this (m/n.)", "m/n.gen/acc"),
                "эту" to listOf("det", "этот", "this (f.acc)", "f.acc"),
                "эти" to listOf("det", "этот", "these", "pl"),
                "этих" to listOf("det", "этот", "these (gen/prep)", "pl.gen/prep"),
                "этим" to listOf("det", "этот", "this/these", "ins/dat"),
                "который" to listOf("det", "который", "which / who", "m"),
                "которая" to listOf("det", "который", "which / who (f.)", "f"),
                "которое" to listOf("det", "который", "which (n.)", "n"),
                "которые" to listOf("det", "который", "which / who (pl.)", "pl"),
                "которого" to listOf("det", "который", "which (gen/acc)", "m/n.gen/acc"),
                "которой" to listOf("det", "который", "which (f.)", "f.gen/dat/ins/prep"),
                "которую" to listOf("det", "который", "which (f.acc)", "f.acc"),
                "которых" to listOf("det", "который", "which (pl.gen/prep)", "pl.gen/prep"),
                "которым" to listOf("det", "который", "which (ins/dat)", "ins/dat"),
                "был" to listOf("aux", "быть", "was (m.)", "m past"),
                "была" to listOf("aux", "быть", "was (f.)", "f past"),
                "было" to listOf("aux", "быть", "was (n.)", "n past"),
                "были" to listOf("aux", "быть", "were (pl.)", "pl past"),
                "быть" to listOf("aux", "быть", "to be", "inf"),
                "будет" to listOf("aux", "быть", "will be", "3s fut"),
                "будут" to listOf("aux", "быть", "will be (pl.)", "3p fut"),
                "что" to listOf("conj_sub", "что", "that / what", ""),
                "как" to listOf("conj_sub", "как", "how / as / like", ""),
                "чтобы" to listOf("conj_sub", "чтобы", "in order to", ""),
                "чем" to listOf("conj_sub", "чем", "than / what", ""),
                "когда" to listOf("conj_sub", "когда", "when", ""),
                "если" to listOf("conj_sub", "если", "if", ""),
                "хотя" to listOf("conj_sub", "хотя", "although", ""),
                "только" to listOf("part", "только", "only", "part"),
                "однако" to listOf("conj", "однако", "however", ""),
                "где" to listOf("adv", "где", "where", ""),
                "уже" to listOf("adv", "уже", "already", ""),
                "так" to listOf("adv", "так", "so / thus", ""),
                "свои" to listOf("det", "свой", "one’s own (pl.)", "pl"),
                "своих" to listOf("det", "свой", "one’s own", "pl.gen/prep"),
                "свою" to listOf("det", "свой", "one’s own (f.acc)", "f.acc"),
                "своей" to listOf("det", "свой", "one’s own (f.)", "f.gen/dat/ins/prep"),
                "своего" to listOf("det", "свой", "one’s own (m/n)", "m/n.gen/acc"),
                "г" to listOf("noun", "год", "year (abbr.)", "abbr."),
                "гг" to listOf("noun", "год", "years (abbr.)", "abbr."),
                "м" to listOf("noun", "метр", "meter (abbr.)", "abbr."),
                "удалось" to listOf("verb", "удаться", "succeeded (refl.)", "past n"),
                "совпадают" to listOf("verb", "совпадать", "match / coincide", "3p pres"),
                "же" to listOf("part", "же", "(emphasis)", "part"),
                "ни" to listOf("part", "ни", "neither / not even", "part"),
                "ли" to listOf("part", "ли", "whether / Q", "part"),
                "бы" to listOf("aux", "бы", "would (cond.)", "aux"),
            )
    }
}
