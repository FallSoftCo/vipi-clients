package co.fallsoft.vipi.immersion

import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Offline Spanish (`es`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class EsGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("es", dbFile))

    override val lang = "es"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun foldEs(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase(Locale.ROOT).trim()) {
            if (ch == 'ñ') {
                sb.append('ñ')
                continue
            }
            val d = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
            for (c in d) if (Character.getType(c) != Character.NON_SPACING_MARK.toInt())
                sb.append(c)
        }
        return sb.toString()
    }

    private fun esLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%'
                        OR lower(short_gloss) LIKE 'obsolete%'
                        OR lower(short_gloss) LIKE 'archaic%'
                        OR lower(short_gloss) LIKE 'dated%'
                        OR lower(short_gloss) LIKE 'rare%'
                      THEN 3 ELSE 0 END,
                 CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 500 THEN 0 ELSE 1 END,
                 is_colloquial ASC, freq_rank ASC LIMIT 6""",
            arrayOf(norm),
            "es:$norm",
        )

    private fun esParadigm(lemma: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val targets =
            listOf(
                "1s pres" to "V;IND;PRS;1;SG",
                "2s pres" to "V;IND;PRS;2;SG",
                "1s pret" to "V;IND;PST;PFV;1;SG",
                "1s impf" to "V;IND;PST;IPFV;1;SG",
                "1s sbjv" to "V;SBJV;PRS;1;SG",
                "gerund" to "V;V.CVB;PRS",
                "part." to "V;V.PTCP;PST;MASC;SG",
            )
        support.backend
            .rawQuery(
                "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
                arrayOf(lemma),
            )
            .use { c ->
                while (c.moveToNext()) {
                    val s = c.getString(0)
                    val f = c.getString(1)
                    for ((k, want) in targets) if (k !in out && f == want) out[k] = s
                }
            }
        return out
    }

    private fun esHumanFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cs = mutableListOf<String>()
        if ("NFIN" in parts)
            return Triple(mapOf("form" to "inf"), listOf("es:form:NFIN"), "infinitive")
        if ("V.CVB" in parts)
            return Triple(mapOf("form" to "gerund"), listOf("es:form:CVB"), "gerund")
        if ("V.PTCP" in parts) return Triple(f, listOf("es:form:PTCP"), "participle")
        when {
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cs += "es:mood:SBJV"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cs += "es:mood:IMP"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cs += "es:mood:COND"
            }
            "IND" in parts -> {
                f["mood"] = "ind"
                cs += "es:mood:IND"
            }
        }
        when {
            "PST" in parts && "PFV" in parts -> {
                f["tense"] = "pret"
                cs += "es:tense:PST_PFV"
            }
            "PST" in parts && "IPFV" in parts -> {
                f["tense"] = "impf"
                cs += "es:tense:PST_IPFV"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cs += "es:tense:PRS"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cs += "es:tense:FUT"
            }
        }
        for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
        val lbl =
            listOfNotNull(f["per"]?.let { "$it${f["num"].orEmpty()}" }, f["tense"], f["mood"])
                .joinToString(" ")
        return Triple(f, cs, lbl)
    }

    override fun explain(text: String): UniversalMessage {
        val tokens = mutableListOf<UniversalToken>()
        val flags = mutableListOf<UniversalRegisterFlag>()
        var prevWord = ""
        var prevPos = ""
        for ((isProt, seg, basePos) in GrammarDbSupport.splitProtected(text)) {
            if (isProt) {
                tokens += UniversalToken("protected", seg, basePos, basePos + seg.length)
                continue
            }
            val nextPrev = tokenizeEsSegment(seg, basePos, prevWord, prevPos, tokens, flags)
            prevWord = nextPrev.first
            prevPos = nextPrev.second
        }
        val words = tokens.filter { it.kind == "word" }
        val wordTokIdxs = tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
        val joined = " ${words.joinToString(" ") { foldEs(it.raw) }} "
        val phrs =
            support.phrases
                .filter { " ${it.pattern} " in joined }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val constrs = detectEsConstructions(tokens, words, wordTokIdxs, joined)
        return UniversalMessage(
            "es",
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

    private fun tokenizeEsSegment(
        seg: String,
        basePos: Int,
        initialPrevWord: String,
        initialPrevPos: String,
        tokens: MutableList<UniversalToken>,
        flags: MutableList<UniversalRegisterFlag>,
    ): Pair<String, String> {
        var prevWord = initialPrevWord
        var prevPos = initialPrevPos
        for (m in TOKEN_RE.findAll(seg)) {
            val v = m.value
            val st = basePos + m.range.first
            val en = st + v.length
            if (v.isBlank()) continue
            when {
                PUNCT_RE.matches(v) -> {
                    tokens += UniversalToken("punct", v, st, en)
                    if (v.any { it in SENTENCE_BOUNDARY_CHARS }) {
                        prevWord = ""
                        prevPos = ""
                    }
                }
                WORD_RE.matches(v) -> {
                    val norm = foldEs(v)
                    val rm = support.regMarkers[norm]
                    if (rm != null) flags += rm.copy(surface = v)
                    val entry = analyzeEsWord(v, norm, prevWord, prevPos)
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
                    prevWord = norm
                    prevPos = entry?.pos.orEmpty()
                }
                else -> tokens += UniversalToken("other", v, st, en)
            }
        }
        return prevWord to prevPos
    }

    private fun detectEsConstructions(
        tokens: List<UniversalToken>,
        words: List<UniversalToken>,
        wordTokIdxs: List<Int>,
        joined: String,
    ): List<ClauseBracket> {
        val constrs = mutableListOf<ClauseBracket>()
        support.subjTriggers
            .firstOrNull { " $it " in joined }
            ?.let { trig ->
                val tFirst = trig.split(' ').first()
                val sIdx = wordTokIdxs.firstOrNull { foldEs(tokens[it].raw) == tFirst } ?: -1
                val subjIdx =
                    wordTokIdxs.firstOrNull {
                        it > sIdx && tokens[it].primary?.features?.get("mood") == "subj"
                    } ?: -1
                val surf = if (subjIdx >= 0) "$trig … ${tokens[subjIdx].raw}" else trig
                constrs +=
                    ClauseBracket(
                        "subjunctive_trigger",
                        "subj",
                        "Subjunctive trigger ($trig)",
                        surf,
                        "“$trig” pushes the following verb into the subjunctive mood.",
                        sIdx,
                        subjIdx,
                    )
            }
        for (i in 0 until words.size - 1) {
            val p1 = words[i].primary ?: continue
            val p2 = words[i + 1].primary ?: continue
            val ti1 = wordTokIdxs[i]
            val ti2 = wordTokIdxs[i + 1]
            if (p1.lemma == "estar" && p2.subpos == "gerund") {
                constrs +=
                    ClauseBracket(
                        "progressive",
                        "prog",
                        "Ongoing action",
                        "${words[i].raw} ${words[i + 1].raw}",
                        "estar + gerund marks an ongoing action right now.",
                        ti1,
                        ti2,
                    )
            } else if (foldEs(words[i].raw) == "a" && p2.pos == "propn") {
                constrs +=
                    ClauseBracket(
                        "personal_a",
                        "pers. a",
                        "Personal a",
                        "${words[i].raw} ${words[i + 1].raw}",
                        "Required before a specific person who is the direct object.",
                        ti1,
                        ti2,
                    )
            }
        }
        return constrs
    }

    private fun analyzeEsWord(
        raw: String,
        norm: String,
        prevNorm: String,
        prevPos: String,
    ): UniversalEntry? {
        if (norm == "al" || norm == "del") return buildContraction(raw, norm)
        buildFunctionWordOverride(raw, norm)?.let {
            return it
        }
        val lex = pickContextualEsLex(esLex(norm), norm, prevPos)
        val infl = pickEsInflection(raw, norm, prevNorm)
        val hasPro = infl != null && ";PRO;" in infl.features
        if ((lex == null && infl == null) || hasPro) {
            buildCliticEntry(raw, norm)?.let {
                return it
            }
        }
        if (
            infl != null &&
                shouldPreferEsInflection(
                    raw = raw,
                    lex = lex,
                    infl = infl,
                    prevNorm = prevNorm,
                    prevPos = prevPos,
                )
        ) {
            return buildInflEntry(raw, infl)
        }
        return lex?.let { buildLexEntry(raw, norm, it, infl) }
    }

    private fun shouldPreferEsInflection(
        raw: String,
        lex: GrammarLexRow?,
        infl: GrammarInflRow,
        prevNorm: String,
        prevPos: String,
    ): Boolean {
        if (lex == null) return true
        val inflIsNonFinite = "NFIN" in infl.features || "V.CVB" in infl.features
        val preferNoun =
            (prevNorm in DET_PREV && lex.pos in setOf("noun", "adj")) ||
                (prevPos == "prep" && lex.pos == "noun" && !inflIsNonFinite) ||
                (prevPos == "verb" && lex.pos == "noun" && !inflIsNonFinite) ||
                (prevPos == "noun" && lex.pos == "adj" && !inflIsNonFinite)
        if (preferNoun) return false
        val rawLower = raw.lowercase(Locale.ROOT)
        val lexAccentMiss = foldEs(raw) != rawLower && lex.surf.lowercase(Locale.ROOT) != rawLower
        if (lexAccentMiss) return true
        val accentMiss = infl.surf.lowercase(Locale.ROOT) != rawLower
        return lex.pos !in CLOSED_POS && !accentMiss && infl.pos == "verb"
    }

    private fun pickContextualEsLex(
        rows: List<GrammarLexRow>,
        norm: String,
        prevPos: String,
    ): GrammarLexRow? {
        val modernRows = rows.filterNot {
            V2GrammarPackEngine.isArchaicOrObsoleteGloss(it.shortGloss)
        }
        val pool = if (modernRows.isNotEmpty()) modernRows else rows
        val first = pool.firstOrNull() ?: return null
        // Post-nominal modifier: e.g. "camisa café" -> "brown" (adj), "camisa rosa" -> "pink".
        if (prevPos == "noun") {
            return pool.firstOrNull { it.pos == "adj" && it.freqRank == first.freqRank } ?: first
        }
        // Only noun-default substance/color words (e.g. "¿Café mañana?", "un café", "quiero café")
        // flip same-freqRank adj -> noun; adjectives like "parece malo", "un fuerte abrazo",
        // "queda claro", and "de seguro" stay adj.
        if (first.pos == "adj" && norm in SUBSTANCE_NOUN_DEFAULTS) {
            return pool.firstOrNull { it.pos == "noun" && it.freqRank == first.freqRank } ?: first
        }
        return first
    }

    private fun buildFunctionWordOverride(raw: String, norm: String): UniversalEntry? {
        val rawLower = raw.lowercase(Locale.ROOT)
        val spec = FUNCTION_WORD_OVERRIDES[rawLower] ?: return null
        val cl = mutableListOf<UniversalCard>()
        if (rawLower in setOf("por", "para")) support.cards["es:$rawLower"]?.let { cl.add(0, it) }
        if (rawLower in CLITIC_GLOSS) support.cards["es:clitic:$rawLower"]?.let { cl.add(0, it) }
        val ex = if (rawLower in setOf("por", "para")) listOf("es:por_vs_para") else emptyList()
        val extraRow =
            esLex(norm).firstOrNull { it.pos == spec.pos || it.lemma == spec.lemma }
                ?: esLex(norm).firstOrNull()
        return UniversalEntry(
            surface = raw,
            reading = "",
            shortGloss = spec.shortGloss,
            senses = listOf(spec.sense),
            lemma = spec.lemma,
            pos = spec.pos,
            subpos = "",
            morphemes = listOf(MorphemePiece(raw, spec.shortGloss, spec.pos)),
            features = emptyMap(),
            paradigm = emptyMap(),
            chars = emptyList(),
            extraNote = extraRow?.preferredNote.orEmpty(),
            cards = cl,
            conceptIds = support.collectConcepts(spec.pos, cl, ex),
            wiktUsageNotes = extraRow?.usageNotes.orEmpty(),
            wiktEtymology = extraRow?.etymo.orEmpty(),
        )
    }

    private fun pickEsInflection(raw: String, norm: String, prevNorm: String): GrammarInflRow? {
        val rawLower = raw.lowercase(Locale.ROOT)
        val rawInfl =
            support
                .getInflByNorm(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == rawLower) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        {
                            if (
                                "IND" in it.features ||
                                    "NFIN" in it.features ||
                                    "V.CVB" in it.features
                            )
                                0
                            else 1
                        },
                    )
                )
        val first = rawInfl.firstOrNull() ?: return null
        if ("V.PTCP" in first.features && prevNorm !in PTCP_AUXES) {
            return rawInfl.firstOrNull {
                "V.PTCP" !in it.features && it.pos in setOf("noun", "adj")
            } ?: first
        }
        return first
    }

    private fun buildContraction(raw: String, norm: String): UniversalEntry {
        val prep = if (norm == "al") "a" else "de"
        val cs = listOfNotNull(support.cards["es:contraction:$norm"])
        return UniversalEntry(
            raw,
            "",
            if (norm == "al") "to the" else "of the",
            listOf("contraction of $prep + el"),
            "$prep + el",
            "contraction",
            "",
            listOf(
                MorphemePiece(prep, if (norm == "al") "to" else "of", "prep"),
                MorphemePiece("el", "the (m.)", "det"),
            ),
            mapOf("gen" to "m", "num" to "sg"),
            emptyMap(),
            emptyList(),
            "",
            cs,
            support.collectConcepts("prep", cs, listOf("core:clitic")),
        )
    }

    private fun buildCliticEntry(raw: String, norm: String): UniversalEntry? {
        val (stem, cls, inf) = splitEsClitics(norm) ?: return null
        val base = esLex(foldEs(inf.lemma)).firstOrNull()
        val (fd, fcs, flbl) = esHumanFeats(inf.features)
        val cl = buildList {
            fcs.forEach { support.cards[it]?.let(this::add) }
            cls.forEach { support.cards["es:clitic:$it"]?.let(this::add) }
            if (inf.lemma in setOf("ser", "estar"))
                support.cards["es:${inf.lemma}"]?.let { add(0, it) }
        }
        val morphs =
            listOf(MorphemePiece(stem, base?.shortGloss ?: inf.lemma, "verb")) +
                cls.map { MorphemePiece(it, CLITIC_GLOSS[it] ?: it, "clitic") }
        return UniversalEntry(
            raw,
            "",
            base?.shortGloss ?: inf.lemma,
            base?.senses?.split(" | ")?.take(3) ?: listOf(inf.lemma),
            inf.lemma,
            "verb",
            flbl,
            morphs,
            fd,
            esParadigm(inf.lemma),
            emptyList(),
            "Clitic split: $stem + ${cls.joinToString(" + ")}",
            cl,
            support.collectConcepts("verb", cl, listOf("es:clitic_enclitic", "core:clitic")),
        )
    }

    private fun buildInflEntry(raw: String, infl: GrammarInflRow): UniversalEntry {
        val base =
            esLex(foldEs(infl.lemma)).firstOrNull { it.pos == infl.pos }
                ?: esLex(foldEs(infl.lemma)).firstOrNull()
        val (fd, fcs, flbl) = esHumanFeats(infl.features)
        val cl = buildList {
            if (infl.lemma in setOf("ser", "estar"))
                support.cards["es:${infl.lemma}"]?.let(this::add)
            fcs.forEach { support.cards[it]?.let(this::add) }
        }
        val ex =
            if (infl.lemma in setOf("ser", "estar")) listOf("es:ser_vs_estar")
            else if (infl.pos == "verb") listOf("core:verb_conjugation") else emptyList()
        val outPos =
            if (infl.pos == "verb" && infl.lemma in setOf("ser", "estar", "haber")) "aux"
            else infl.pos
        val g =
            V2GrammarPackEngine.cleanPrimaryGloss(
                base?.shortGloss ?: infl.lemma,
                base?.senses.orEmpty(),
            )
        return UniversalEntry(
            raw,
            "",
            g,
            base?.senses?.split(" | ")?.take(3) ?: listOf(infl.lemma),
            infl.lemma,
            outPos,
            flbl,
            listOf(MorphemePiece(raw, if (flbl.isNotEmpty()) "$g ($flbl)" else g, outPos)),
            fd,
            if (infl.pos == "verb") esParadigm(infl.lemma) else emptyMap(),
            emptyList(),
            base?.preferredNote.orEmpty(),
            cl,
            support.collectConcepts(infl.pos, cl, ex),
            wiktUsageNotes = base?.usageNotes.orEmpty(),
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        lex: GrammarLexRow,
        infl: GrammarInflRow?,
    ): UniversalEntry {
        val cl = mutableListOf<UniversalCard>()
        var fd: Map<String, String> =
            if (lex.subpos in setOf("m", "f")) mapOf("gen" to lex.subpos) else emptyMap()
        var lbl = lex.subpos
        if (lex.pos == "verb" && infl != null) {
            val (d, fcs, fl) = esHumanFeats(infl.features)
            fd = d
            lbl = fl
            fcs.forEach { support.cards[it]?.let(cl::add) }
        }
        if (norm in setOf("ser", "estar", "por", "para"))
            support.cards["es:$norm"]?.let { cl.add(0, it) }
        if (norm in CLITIC_GLOSS) support.cards["es:clitic:$norm"]?.let { cl.add(0, it) }
        val lemOut =
            when (norm) {
                "la",
                "las",
                "los",
                "lo",
                "el" -> "el"
                "una",
                "un" -> "uno"
                else -> lex.lemma
            }
        val shortOut =
            if (norm == "lo") "it / him"
            else V2GrammarPackEngine.cleanPrimaryGloss(lex.shortGloss, lex.senses)
        val posOut =
            when {
                lemOut in setOf("ser", "estar", "haber") && lex.pos == "verb" -> "aux"
                norm in setOf("que", "como", "si", "mientras", "aunque", "porque") &&
                    lex.pos == "conj" -> "conj_sub"
                else -> lex.pos
            }
        val ex =
            when (norm) {
                "ser",
                "estar" -> listOf("es:ser_vs_estar")
                "por",
                "para" -> listOf("es:por_vs_para")
                else -> emptyList()
            }
        return UniversalEntry(
            raw,
            "",
            shortOut,
            lex.senses.split(" | ").filter { it.isNotEmpty() }.take(3),
            lemOut,
            posOut,
            lbl,
            listOf(MorphemePiece(raw, shortOut, posOut)),
            fd,
            if (lex.pos == "verb") esParadigm(lemOut) else emptyMap(),
            emptyList(),
            lex.preferredNote,
            cl,
            support.collectConcepts(lex.pos, cl, ex),
            wiktUsageNotes = lex.usageNotes,
            wiktEtymology = lex.etymo,
            registerTag = lex.register,
            wiktExample = lex.example,
        )
    }

    private fun splitEsClitics(norm: String): Triple<String, List<String>, GrammarInflRow>? {
        for (cl in CLITIC_SEQUENCES) {
            val tail = cl.joinToString("")
            if (!norm.endsWith(tail) || norm.length - tail.length < 2) continue
            val stem = norm.dropLast(tail.length)
            val cands =
                if (cl.first() == "nos" && stem.endsWith("mo")) listOf(stem, "${stem}s")
                else listOf(stem)
            for (st in cands) {
                val row =
                    support.getInflByNorm(st).firstOrNull {
                        it.pos == "verb" &&
                            ("NFIN" in it.features ||
                                "V.CVB" in it.features ||
                                "IMP" in it.features)
                    }
                        ?: if (cl.first() == "nos" && st == "vamos") {
                            GrammarInflRow("vamos", "ir", "verb", "V;IMP;1;PL")
                        } else null
                if (row != null) return Triple(st, cl, row)
            }
        }
        return null
    }

    private data class EsFunctionWord(
        val lemma: String,
        val pos: String,
        val shortGloss: String,
        val sense: String,
    )

    private companion object {
        val FUNCTION_WORD_OVERRIDES: Map<String, EsFunctionWord> =
            mapOf(
                "a" to
                    EsFunctionWord(
                        "a",
                        "prep",
                        "to / at",
                        "to, at, toward (direction, recipient, or personal a)",
                    ),
                "ya" to
                    EsFunctionWord(
                        "ya",
                        "adv",
                        "already / now",
                        "already, now, right now; yet (in questions)",
                    ),
                "te" to
                    EsFunctionWord(
                        "te",
                        "pron",
                        "you (object)",
                        "to you, for you, you (object or reflexive pronoun of tú)",
                    ),
                "me" to
                    EsFunctionWord(
                        "yo",
                        "pron",
                        "me (object)",
                        "me, to me, myself (object or reflexive pronoun of yo)",
                    ),
                "se" to
                    EsFunctionWord(
                        "se",
                        "pron",
                        "self / oneself",
                        "reflexive, reciprocal, passive, or indirect-object pronoun",
                    ),
                "le" to
                    EsFunctionWord(
                        "él",
                        "pron",
                        "to him / her",
                        "to him, to her, to you (formal indirect-object pronoun)",
                    ),
                "lo" to
                    EsFunctionWord(
                        "él",
                        "pron",
                        "it / him",
                        "it, him, you (formal m. direct-object pronoun)",
                    ),
                "la" to
                    EsFunctionWord(
                        "el",
                        "det",
                        "the (f.)",
                        "the (feminine singular definite article; also her/it object pronoun)",
                    ),
                "las" to
                    EsFunctionWord(
                        "el",
                        "det",
                        "the (f. pl.)",
                        "the (feminine plural definite article)",
                    ),
                "los" to
                    EsFunctionWord(
                        "el",
                        "det",
                        "the (m. pl.)",
                        "the (masculine plural definite article)",
                    ),
                "nos" to
                    EsFunctionWord(
                        "nosotros",
                        "pron",
                        "us (object)",
                        "us, to us, ourselves (object or reflexive pronoun of nosotros)",
                    ),
                "os" to
                    EsFunctionWord(
                        "vosotros",
                        "pron",
                        "you all (obj.)",
                        "you all, to you all (object pronoun of vosotros)",
                    ),
                "de" to
                    EsFunctionWord(
                        "de",
                        "prep",
                        "of / from",
                        "of, from, about (possession, origin, material)",
                    ),
                "en" to
                    EsFunctionWord("en", "prep", "in / on / at", "in, on, at (location or time)"),
                "con" to
                    EsFunctionWord("con", "prep", "with", "with (accompaniment or instrument)"),
                "por" to
                    EsFunctionWord(
                        "por",
                        "prep",
                        "for / by",
                        "by, through, for (cause, exchange, or route)",
                    ),
                "para" to
                    EsFunctionWord(
                        "para",
                        "prep",
                        "for / to",
                        "for, in order to (purpose, recipient, or deadline)",
                    ),
                "que" to
                    EsFunctionWord(
                        "que",
                        "conj_sub",
                        "that / which",
                        "that, who, which, than (conjunction or relative pronoun)",
                    ),
                "el" to
                    EsFunctionWord(
                        "el",
                        "det",
                        "the (m.)",
                        "the (masculine singular definite article)",
                    ),
                "él" to
                    EsFunctionWord(
                        "él",
                        "pron",
                        "he / him",
                        "he, him (third-person singular masculine pronoun)",
                    ),
                "un" to
                    EsFunctionWord(
                        "uno",
                        "det",
                        "a / an (m.)",
                        "a, an, one (masculine singular indefinite article)",
                    ),
                "una" to
                    EsFunctionWord(
                        "uno",
                        "det",
                        "a / an (f.)",
                        "a, an, one (feminine singular indefinite article)",
                    ),
                "y" to EsFunctionWord("y", "conj", "and", "and (coordinating conjunction)"),
                "o" to EsFunctionWord("o", "conj", "or", "or (coordinating conjunction)"),
                "no" to EsFunctionWord("no", "adv", "no / not", "no, not (negation)"),
                "si" to
                    EsFunctionWord("si", "conj_sub", "if", "if, whether (conditional conjunction)"),
                "sí" to EsFunctionWord("sí", "adv", "yes", "yes, indeed (affirmation)"),
            )
        val TOKEN_RE = Regex("""[A-Za-zÁÉÍÓÚÜÑáéíóúüñ'’]+|[¿¡.,!?;:()\[\]"“”«»—–\-…]+|\s+|.""")
        val PUNCT_RE = Regex("""^[¿¡.,!?;:()\[\]"“”«»—–\-…]+$""")
        val WORD_RE = Regex("""^[A-Za-zÁÉÍÓÚÜÑáéíóúüñ'’]+$""")
        val PTCP_AUXES =
            setOf(
                "he",
                "has",
                "ha",
                "hemos",
                "han",
                "habia",
                "habian",
                "fue",
                "fueron",
                "es",
                "son",
                "esta",
                "estan",
                "ser",
                "sido",
            )
        val DET_PREV =
            setOf(
                "el",
                "la",
                "los",
                "las",
                "un",
                "una",
                "unos",
                "unas",
                "al",
                "del",
                "mi",
                "tu",
                "su",
                "este",
                "esta",
                "ese",
                "esa",
            )
        val CLOSED_POS = setOf("prep", "conj", "det", "pron", "adv", "verb", "intj", "part")
        val SUBSTANCE_NOUN_DEFAULTS = setOf("cafe", "plata", "naranja", "violeta")
        const val SENTENCE_BOUNDARY_CHARS = ".?!¿¡;:"
        val CLITIC_GLOSS =
            mapOf(
                "me" to "me/to me",
                "te" to "you/to you",
                "se" to "self/to him",
                "lo" to "it/him",
                "la" to "it/her",
                "le" to "to him/her",
                "nos" to "us/to us",
                "os" to "you all",
                "los" to "them (m.)",
                "las" to "them (f.)",
                "les" to "to them",
            )
        val CLITIC_SINGLES =
            listOf("nos", "los", "las", "les", "me", "te", "se", "lo", "la", "le", "os")
        val CLITIC_PAIRS =
            listOf("me", "te", "se", "nos", "os").flatMap { a ->
                listOf("lo", "la", "los", "las").map { b -> listOf(a, b) }
            }
        val CLITIC_SEQUENCES = CLITIC_PAIRS + CLITIC_SINGLES.map { listOf(it) }
    }
}
