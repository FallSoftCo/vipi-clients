package co.fallsoft.vipi.immersion

import java.io.File
import java.util.Locale
import org.json.JSONObject

/** Offline German (`de`) grammar analyzer backed by `vipi-grammar-db-2`. */
internal class DeGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("de", dbFile))

    override val lang = "de"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    override fun close() = support.close()

    private fun queryLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ? ORDER BY freq_rank ASC LIMIT 8""",
            arrayOf(norm),
            "de:$norm",
        )

    private fun deFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cs = mutableListOf<String>()
        if ("NFIN" in parts)
            return Triple(mapOf("form" to "inf"), listOf("de:form:NFIN"), "infinitive")
        if ("V.PTCP" in parts)
            return Triple(mapOf("form" to "ptcp"), listOf("de:form:PTCP"), "participle")
        for (c in listOf("NOM", "ACC", "DAT", "GEN")) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cs += "de:case:$c"
                break
            }
        }
        if ("SBJV" in parts) {
            f["mood"] = "subj"
            cs += "de:mood:SBJV"
        }
        if ("PST" in parts) {
            f["tense"] = "past"
            cs += "de:tense:PST"
        } else if ("PRS" in parts) {
            f["tense"] = "pres"
            cs += "de:tense:PRS"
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
                    f["mood"],
                )
                .joinToString(" ")
        return Triple(f, cs, lbl)
    }

    private fun deSplitCompound(norm: String): List<Pair<String, GrammarLexRow>>? {
        val n = norm.length
        if (n < 7 || n > 34) return null
        val dpScore = DoubleArray(n + 1) { -1e9 }
        val dpPrev = IntArray(n + 1) { -1 }
        val dpSub = arrayOfNulls<String>(n + 1)
        val dpRow = arrayOfNulls<GrammarLexRow>(n + 1)
        dpScore[0] = 0.0
        for (i in 0 until n) {
            if (dpScore[i] <= -1e8) continue
            for (len in minOf(16, n - i) downTo 3) {
                val sub = norm.substring(i, i + len)
                val top =
                    queryLex(sub).firstOrNull {
                        it.pos in setOf("noun", "adj", "verb") && it.freqRank < 90_000
                    } ?: continue
                val sc = len * len * 1.4 + (if (top.pos == "noun") 1.5 else 0.0)
                if (dpScore[i] + sc > dpScore[i + len]) {
                    dpScore[i + len] = dpScore[i] + sc
                    dpPrev[i + len] = i
                    dpSub[i + len] = sub
                    dpRow[i + len] = top
                }
                for (lk in listOf("en", "es", "s", "n")) {
                    val end = i + len + lk.length
                    if (
                        end < n &&
                            norm.substring(i + len, end) == lk &&
                            dpScore[i] + sc - 0.5 > dpScore[end]
                    ) {
                        dpScore[end] = dpScore[i] + sc - 0.5
                        dpPrev[end] = i
                        dpSub[end] = sub
                        dpRow[end] = top
                    }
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
        return if (out.size in 2..5) out else null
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
                        val norm = v.lowercase(Locale.ROOT)
                        val rm = support.regMarkers[norm.replace("’", "")]
                        if (rm != null) flags += rm.copy(surface = v)
                        val prevNS = tokens.lastOrNull { it.kind != "other" }
                        val sentStart =
                            prevNS == null ||
                                (prevNS.kind == "punct" &&
                                    prevNS.raw in setOf(".", "!", "?", "„", "\""))
                        val entry = analyzeDeWord(v, norm, sentStart)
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
        val joined =
            " ${wt.joinToString(" ") { it.raw.lowercase(Locale.ROOT).replace("ü", "u").replace("ä", "a").replace("ö", "o").replace("’", "'") }} "
        val phrs =
            support.phrases
                .filter { " ${it.pattern} " in joined }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val cs = detectDeConstructions(tokens)
        return UniversalMessage(
            "de",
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

    private fun detectDeConstructions(tokens: List<UniversalToken>): List<ClauseBracket> {
        val clauses = mutableListOf(mutableListOf<UniversalToken>())
        for (t in tokens) {
            if (t.kind == "punct" && t.raw in setOf(".", "!", "?", ";")) {
                if (clauses.last().isNotEmpty()) clauses.add(mutableListOf())
            } else if (t.kind == "word") {
                clauses.last().add(t)
            }
        }
        val cs = mutableListOf<ClauseBracket>()
        val tokIndexByObj = tokens.withIndex().associate { it.value to it.index }
        for (clToks in clauses) {
            if (clToks.size < 2) continue
            val tail = clToks.last().raw.lowercase(Locale.ROOT)
            if (tail in support.sepPrefixes) {
                clToks
                    .dropLast(1)
                    .firstOrNull {
                        val prim = it.primary
                        prim?.pos == "verb" &&
                            queryLex(tail + prim.lemma.lowercase(Locale.ROOT)).isNotEmpty()
                    }
                    ?.let { t ->
                        val base = t.primary!!.lemma
                        cs +=
                            ClauseBracket(
                                "separable_verb",
                                "$tail…",
                                "Separable verb ($tail$base)",
                                "${t.raw} … ${clToks.last().raw}",
                                "“$tail” jumped to the end from $tail$base.",
                                tokIndexByObj[t] ?: -1,
                                tokIndexByObj[clToks.last()] ?: -1,
                            )
                    }
            }
            val aux = clToks.dropLast(1).firstOrNull { it.primary?.lemma in setOf("haben", "sein") }
            val lastLow = clToks.last().raw.lowercase(Locale.ROOT)
            val lastPtcp =
                clToks.last().primary?.features?.get("form") == "ptcp" ||
                    (lastLow.length >= 5 &&
                        lastLow.startsWith("ge") &&
                        (lastLow.endsWith("en") || lastLow.endsWith("t")))
            val ptcp = clToks.last().takeIf { lastPtcp }
            if (aux != null && ptcp != null) {
                cs +=
                    ClauseBracket(
                        "perfekt",
                        "Perfekt",
                        "Spoken past (Perfekt)",
                        "${aux.raw} … ${ptcp.raw}",
                        "haben/sein in slot 2 + participle at clause end.",
                        tokIndexByObj[aux] ?: -1,
                        tokIndexByObj[ptcp] ?: -1,
                    )
            }
        }
        return cs
    }

    private fun analyzeDeWord(raw: String, norm: String, isSentStart: Boolean): UniversalEntry? {
        FUNC_OVERRIDE[norm]?.let { (op, olem, ogl, osub) ->
            if (!(norm == "sein" && raw.length > 1 && raw[0].isUpperCase() && !isSentStart)) {
                val exc = if (op in setOf("det", "pron")) listOf("de:four_cases") else emptyList()
                val fd =
                    if (osub == "ptcp") mapOf("form" to "ptcp")
                    else if (osub.isNotEmpty()) mapOf("role" to osub) else emptyMap()
                return UniversalEntry(
                    raw,
                    "",
                    ogl,
                    listOf("$ogl ($olem)"),
                    olem,
                    op,
                    osub,
                    listOf(MorphemePiece(raw, ogl, op)),
                    fd,
                    emptyMap(),
                    emptyList(),
                    "",
                    emptyList(),
                    support.collectConcepts(if (op == "aux") "verb" else op, emptyList(), exc),
                )
            }
        }
        CONTRACTIONS[norm]?.let { (p, art, meta) ->
            val (gl, cid) = meta
            val cl = listOfNotNull(support.cards[cid])
            return UniversalEntry(
                raw,
                "",
                gl.substringBefore(" ("),
                listOf("contraction of $p + $art ($gl)"),
                "$p + $art",
                "contraction",
                "",
                listOf(MorphemePiece(p, p, "prep"), MorphemePiece(art, "the", "det")),
                mapOf("case" to if (art in setOf("dem", "der")) "dat" else "acc"),
                emptyMap(),
                emptyList(),
                "$p + $art",
                cl,
                support.collectConcepts("prep", cl, listOf("core:clitic", "de:four_cases")),
            )
        }
        ARTICLES[norm]?.let { (gl, role) ->
            val cid =
                when (norm) {
                    "der",
                    "die",
                    "das" -> "de:case:NOM"
                    "den",
                    "einen" -> "de:case:ACC"
                    "dem",
                    "einem" -> "de:case:DAT"
                    "des",
                    "eines" -> "de:case:GEN"
                    else -> ""
                }
            val cl = listOfNotNull(support.cards[cid])
            return UniversalEntry(
                raw,
                "",
                gl,
                listOf("$gl — $role"),
                if (norm.startsWith("d")) "der" else "ein",
                "det",
                role,
                listOf(MorphemePiece(raw, "$gl ($role)", "det")),
                mapOf("role" to role),
                emptyMap(),
                emptyList(),
                "German article shifts by gender, number, and case.",
                cl,
                support.collectConcepts("det", cl, listOf("de:four_cases")),
            )
        }
        return lookupDeLexOrInfl(raw, norm, isSentStart)
    }

    private fun lookupDeLexOrInfl(
        raw: String,
        norm: String,
        isSentStart: Boolean,
    ): UniversalEntry? {
        val capNoun = raw.length > 1 && raw[0].isUpperCase() && !isSentStart
        val lex =
            queryLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.pos == "pron" && norm in CORE_PRONS) 0 else 1 },
                        {
                            if ((capNoun && it.pos == "noun") || (!capNoun && it.pos != "noun")) 0
                            else 1
                        },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val infl =
            support
                .getInflByNorm(norm)
                .sortedWith(
                    compareBy(
                        { if ((it.pos == "noun") == capNoun) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        { if ("IND" in it.features || "NFIN" in it.features) 0 else 1 },
                    )
                )
                .firstOrNull()
        val preferInfl =
            infl != null && (lex == null || (infl.pos == "verb" && lex.pos !in CLOSED_OR_VERB_POS))
        if (preferInfl) return buildDeInflEntry(raw, infl)
        if (lex != null) return buildDeLexEntry(raw, norm, lex, infl)
        return buildDeCompoundEntry(raw, norm, capNoun) ?: suffixFallback(raw, norm, isSentStart)
    }

    private fun buildDeInflEntry(raw: String, infl: GrammarInflRow): UniversalEntry {
        val base =
            queryLex(infl.lemma.lowercase(Locale.ROOT)).firstOrNull { it.pos == infl.pos }
                ?: queryLex(infl.lemma.lowercase(Locale.ROOT)).firstOrNull()
        val (fd, fcs, flbl) = deFeats(infl.features)
        val cl = fcs.mapNotNull { support.cards[it] }
        val g = base?.shortGloss ?: infl.lemma
        return UniversalEntry(
            raw,
            "",
            g,
            base?.senses?.split(" | ")?.take(3) ?: listOf(infl.lemma),
            infl.lemma,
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
                if ("case" in fd) listOf("de:four_cases") else emptyList(),
            ),
            wiktUsageNotes = base?.usageNotes.orEmpty(),
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun buildDeLexEntry(
        raw: String,
        norm: String,
        lex: GrammarLexRow,
        infl: GrammarInflRow?,
    ): UniversalEntry {
        var lbl = lex.subpos
        var cl = emptyList<UniversalCard>()
        var fOut: Map<String, String> =
            if (lex.subpos in setOf("m", "f", "n")) mapOf("gen" to lex.subpos) else emptyMap()
        if (lex.pos == "verb" && infl?.pos == "verb") {
            val (d, fcs, fl) = deFeats(infl.features)
            fOut = d
            lbl = fl
            cl = fcs.mapNotNull { support.cards[it] }
        }
        val pl =
            if (lex.extraJson.startsWith("{")) JSONObject(lex.extraJson).optString("pl") else ""
        val cleanShort = GLOSS_FIX[norm] ?: lex.shortGloss.replace(PRON_SUFFIX_RE, "").trim()
        val fullSub =
            listOfNotNull(
                    lbl.takeIf { it.isNotEmpty() },
                    pl.takeIf { it.isNotEmpty() }?.let { "pl. $it" },
                )
                .joinToString(" ")
        return UniversalEntry(
            raw,
            "",
            cleanShort,
            lex.senses.split(" | ").take(3),
            lex.lemma,
            lex.pos,
            fullSub,
            listOf(MorphemePiece(raw, cleanShort, lex.pos)),
            fOut,
            emptyMap(),
            emptyList(),
            lex.preferredNote,
            cl,
            support.collectConcepts(
                lex.pos,
                cl,
                if (lex.pos == "noun" && lex.subpos.isNotEmpty()) listOf("de:four_cases")
                else emptyList(),
            ),
            wiktUsageNotes = lex.usageNotes,
            wiktEtymology = lex.etymo,
        )
    }

    private fun buildDeCompoundEntry(raw: String, norm: String, capNoun: Boolean): UniversalEntry? {
        val pieces = deSplitCompound(norm) ?: return null
        val head = pieces.last().second
        val morphs = pieces.mapIndexed { i, (s, r) ->
            MorphemePiece(
                if (i == 0 && capNoun) s.replaceFirstChar { it.uppercase(Locale.ROOT) } else s,
                r.shortGloss,
                r.pos,
            )
        }
        return UniversalEntry(
            raw,
            "",
            "${pieces.first().second.shortGloss} ${head.shortGloss}".take(18),
            pieces.map { (s, r) -> "$s: ${r.shortGloss}" },
            raw,
            "noun",
            if (head.subpos.isNotEmpty()) "compound (${head.subpos})" else "compound",
            morphs,
            buildMap {
                put("compound", "yes")
                if (head.subpos in setOf("m", "f", "n")) put("gen", head.subpos)
            },
            emptyMap(),
            emptyList(),
            "Compound: ${pieces.joinToString(" + ") { it.first }}",
            emptyList(),
            support.collectConcepts("noun", emptyList(), listOf("de:compound_noun")),
        )
    }

    private fun suffixFallback(raw: String, norm: String, isSentStart: Boolean): UniversalEntry? {
        if (norm.length < 5) return null
        for ((suf, want) in SUFFIX_FALLBACKS) {
            if (!norm.endsWith(suf) || norm.length - suf.length < 3) continue
            val st = norm.dropLast(suf.length)
            val b = queryLex(st).firstOrNull { it.pos in want && it.freqRank < 90_000 } ?: continue
            if (b.pos == "noun" && raw[0].isLowerCase() && !isSentStart) continue
            return UniversalEntry(
                raw,
                "",
                b.shortGloss,
                b.senses.split(" | ").take(3),
                b.lemma,
                b.pos,
                "-$suf",
                listOf(
                    MorphemePiece(st, b.shortGloss, b.pos),
                    MorphemePiece(suf, "infl.", "suffix"),
                ),
                if (b.subpos in setOf("m", "f", "n")) mapOf("gen" to b.subpos) else emptyMap(),
                emptyMap(),
                emptyList(),
                "Inflected form of ${b.lemma} (-$suf).",
                emptyList(),
                support.collectConcepts(b.pos, emptyList(), listOf("de:four_cases")),
            )
        }
        return null
    }

    private companion object {
        val TOKEN_RE = Regex("""[A-Za-zÄÖÜäöüß'’]+|[.,!?;:()\[\]"“”„‚—–\-…]+|\s+|.""")
        val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”„‚—–\-…]+$""")
        val WORD_RE = Regex("""^[A-Za-zÄÖÜäöüß'’]+$""")
        val PRON_SUFFIX_RE = Regex("""\s+pronoun\)$""")
        val CLOSED_OR_VERB_POS = setOf("prep", "conj", "det", "pron", "adv", "intj", "verb")
        val CORE_PRONS =
            setOf(
                "ich",
                "du",
                "er",
                "sie",
                "es",
                "wir",
                "ihr",
                "man",
                "mir",
                "mich",
                "dir",
                "dich",
                "ihm",
                "ihn",
                "uns",
                "euch",
                "ihnen",
            )
        val GLOSS_FIX =
            mapOf(
                "ich" to "I",
                "du" to "you",
                "dich" to "you (acc.)",
                "dir" to "to you",
                "mich" to "me (acc.)",
                "mir" to "to me",
            )
        val SUFFIX_FALLBACKS =
            listOf(
                "en" to setOf("noun", "adj", "verb"),
                "er" to setOf("adj", "noun"),
                "es" to setOf("adj", "noun"),
                "em" to setOf("adj"),
                "e" to setOf("noun", "adj"),
                "n" to setOf("noun"),
                "s" to setOf("noun"),
            )
        val CONTRACTIONS =
            mapOf(
                "im" to Triple("in", "dem", "in the (dat.)" to "de:contr:im"),
                "am" to Triple("an", "dem", "at/on the (dat.)" to "de:contr:am"),
                "zum" to Triple("zu", "dem", "to the (dat. m/n)" to "de:contr:zum"),
                "zur" to Triple("zu", "der", "to the (dat. f)" to "de:contr:zur"),
                "ins" to Triple("in", "das", "into the (acc. n)" to "de:contr:ins"),
                "vom" to Triple("von", "dem", "from the (dat.)" to "de:contr:vom"),
                "beim" to Triple("bei", "dem", "at/while (dat.)" to "de:contr:beim"),
                "ans" to Triple("an", "das", "to the (acc. n)" to ""),
                "aufs" to Triple("auf", "das", "onto the (acc. n)" to ""),
                "fürs" to Triple("für", "das", "for the (acc. n)" to ""),
            )
        val ARTICLES =
            mapOf(
                "der" to ("the" to "m.nom / f.dat / f.gen"),
                "die" to ("the" to "f.nom/acc / pl"),
                "das" to ("the" to "n.nom/acc"),
                "den" to ("the" to "m.acc / pl.dat"),
                "dem" to ("the" to "m/n.dat"),
                "des" to ("of the" to "m/n.gen"),
                "ein" to ("a/an" to "m/n.nom"),
                "eine" to ("a/an" to "f.nom/acc"),
                "einen" to ("a/an" to "m.acc"),
                "einem" to ("a/an" to "m/n.dat"),
                "einer" to ("a/an" to "f.dat/gen"),
                "eines" to ("of a" to "m/n.gen"),
            )
        val FUNC_OVERRIDE =
            mapOf(
                "ich" to listOf("pron", "ich", "I", ""),
                "mich" to listOf("pron", "ich", "me (acc.)", "acc"),
                "mir" to listOf("pron", "ich", "to me", "dat"),
                "du" to listOf("pron", "du", "you", ""),
                "dich" to listOf("pron", "du", "you (acc.)", "acc"),
                "dir" to listOf("pron", "du", "to you", "dat"),
                "er" to listOf("pron", "er", "he", "m"),
                "ihn" to listOf("pron", "er", "him (acc.)", "m.acc"),
                "ihm" to listOf("pron", "er", "to him", "m/n.dat"),
                "sie" to listOf("pron", "sie", "she / they", ""),
                "es" to listOf("pron", "es", "it", "n"),
                "wir" to listOf("pron", "wir", "we", ""),
                "uns" to listOf("pron", "wir", "us", "acc/dat"),
                "ihr" to listOf("pron", "ihr", "you all / her", ""),
                "euch" to listOf("pron", "ihr", "you all", "acc/dat"),
                "ihnen" to listOf("pron", "sie", "to them", "dat"),
                "mein" to listOf("det", "mein", "my", ""),
                "meine" to listOf("det", "mein", "my", "f/pl"),
                "meinen" to listOf("det", "mein", "my", "m.acc/pl.dat"),
                "meiner" to listOf("det", "mein", "my", "f.dat/gen"),
                "meinem" to listOf("det", "mein", "my", "m/n.dat"),
                "dein" to listOf("det", "dein", "your", ""),
                "deine" to listOf("det", "dein", "your", "f/pl"),
                "deinen" to listOf("det", "dein", "your", "m.acc/pl.dat"),
                "sein" to listOf("det", "sein", "his / be", ""),
                "seine" to listOf("det", "sein", "his", "f/pl"),
                "seinen" to listOf("det", "sein", "his", "m.acc/pl.dat"),
                "seiner" to listOf("det", "sein", "his", "f.dat/gen"),
                "seinem" to listOf("det", "sein", "his", "m/n.dat"),
                "seines" to listOf("det", "sein", "his", "m/n.gen"),
                "ihre" to listOf("det", "ihr", "her / their", "f/pl"),
                "ihren" to listOf("det", "ihr", "her / their", "m.acc/pl.dat"),
                "ihrer" to listOf("det", "ihr", "her / their", "f.dat/gen"),
                "ihrem" to listOf("det", "ihr", "her / their", "m/n.dat"),
                "ihres" to listOf("det", "ihr", "her / their", "m/n.gen"),
                "unser" to listOf("det", "unser", "our", ""),
                "unsere" to listOf("det", "unser", "our", "f/pl"),
                "unseren" to listOf("det", "unser", "our", "m.acc/pl.dat"),
                "unserer" to listOf("det", "unser", "our", "f.dat/gen"),
                "kein" to listOf("det", "kein", "no / none", ""),
                "keine" to listOf("det", "kein", "no / none", "f/pl"),
                "keinen" to listOf("det", "kein", "no / none", "m.acc/pl.dat"),
                "keiner" to listOf("det", "kein", "no / none", "f.dat/gen"),
                "keinem" to listOf("det", "kein", "no / none", "m/n.dat"),
                "dieser" to listOf("det", "dieser", "this", "m.nom"),
                "diese" to listOf("det", "dieser", "this / these", "f/pl"),
                "dieses" to listOf("det", "dieser", "this", "n/gen"),
                "diesen" to listOf("det", "dieser", "this / these", "m.acc/pl.dat"),
                "diesem" to listOf("det", "dieser", "this", "m/n.dat"),
                "jeder" to listOf("det", "jeder", "every", "m.nom"),
                "jede" to listOf("det", "jeder", "every", "f/pl"),
                "jedes" to listOf("det", "jeder", "every", "n"),
                "jeden" to listOf("det", "jeder", "every", "m.acc"),
                "jedem" to listOf("det", "jeder", "every", "m/n.dat"),
                "alle" to listOf("det", "all", "all", "pl"),
                "allen" to listOf("det", "all", "all", "pl.dat"),
                "aller" to listOf("det", "all", "of all", "gen"),
                "alles" to listOf("pron", "all", "everything", "n"),
                "viel" to listOf("det", "viel", "much / a lot", ""),
                "viele" to listOf("det", "viel", "many", "pl"),
                "vielen" to listOf("det", "viel", "many", "pl.dat"),
                "vieler" to listOf("det", "viel", "many", "gen"),
                "andere" to listOf("adj", "ander", "other", "f/pl"),
                "anderen" to listOf("adj", "ander", "other", "dat/pl"),
                "anderer" to listOf("adj", "ander", "other", "m/gen"),
                "einige" to listOf("det", "einig", "some", "pl"),
                "einigen" to listOf("det", "einig", "some", "pl.dat"),
                "letzte" to listOf("adj", "letzt", "last / final", "f/pl"),
                "letzten" to listOf("adj", "letzt", "last / final", "m.acc/dat/pl"),
                "letzter" to listOf("adj", "letzt", "last", "m.nom"),
                "letztes" to listOf("adj", "letzt", "last", "n"),
                "letztem" to listOf("adj", "letzt", "last", "dat"),
                "ist" to listOf("aux", "sein", "is", "3s pres"),
                "bin" to listOf("aux", "sein", "am", "1s pres"),
                "bist" to listOf("aux", "sein", "are", "2s pres"),
                "sind" to listOf("aux", "sein", "are", "pl pres"),
                "seid" to listOf("aux", "sein", "are", "2p pres"),
                "war" to listOf("aux", "sein", "was", "1/3s past"),
                "waren" to listOf("aux", "sein", "were", "pl past"),
                "warst" to listOf("aux", "sein", "were", "2s past"),
                "gewesen" to listOf("aux", "sein", "been", "ptcp"),
                "hat" to listOf("aux", "haben", "has", "3s pres"),
                "habe" to listOf("aux", "haben", "have", "1s pres"),
                "hast" to listOf("aux", "haben", "have", "2s pres"),
                "haben" to listOf("aux", "haben", "have", "inf/pl"),
                "hatte" to listOf("aux", "haben", "had", "1/3s past"),
                "hatten" to listOf("aux", "haben", "had", "pl past"),
                "gehabt" to listOf("aux", "haben", "had", "ptcp"),
                "wird" to listOf("aux", "werden", "will / becomes", "3s pres"),
                "werden" to listOf("aux", "werden", "will / become", "inf/pl"),
                "wurde" to listOf("aux", "werden", "became / was", "1/3s past"),
                "wurden" to listOf("aux", "werden", "were", "pl past"),
                "worden" to listOf("aux", "werden", "been (pass.)", "ptcp"),
                "geworden" to listOf("aux", "werden", "become", "ptcp"),
                "kann" to listOf("aux", "können", "can", "1/3s pres"),
                "können" to listOf("aux", "können", "can", "inf/pl"),
                "konnte" to listOf("aux", "können", "could", "1/3s past"),
                "konnten" to listOf("aux", "können", "could", "pl past"),
                "muss" to listOf("aux", "müssen", "must", "1/3s pres"),
                "müssen" to listOf("aux", "müssen", "must", "inf/pl"),
                "musste" to listOf("aux", "müssen", "had to", "1/3s past"),
                "will" to listOf("aux", "wollen", "wants", "1/3s pres"),
                "wollen" to listOf("aux", "wollen", "want", "inf/pl"),
                "wollte" to listOf("aux", "wollen", "wanted", "1/3s past"),
                "soll" to listOf("aux", "sollen", "should", "1/3s pres"),
                "sollen" to listOf("aux", "sollen", "should", "inf/pl"),
                "sollte" to listOf("aux", "sollen", "should", "1/3s subj"),
                "oder" to listOf("conj", "oder", "or", ""),
                "und" to listOf("conj", "und", "and", ""),
                "aber" to listOf("conj", "aber", "but", ""),
                "nicht" to listOf("part", "nicht", "not", ""),
                "zu" to listOf("prep", "zu", "to / at", ""),
                "wie" to listOf("conj_sub", "wie", "how / as / like", ""),
                "dass" to listOf("conj_sub", "dass", "that", ""),
                "als" to listOf("conj_sub", "als", "when / as / than", ""),
                "indem" to listOf("conj_sub", "indem", "by ~ing", ""),
                "nachdem" to listOf("conj_sub", "nachdem", "after", ""),
                "wenn" to listOf("conj_sub", "wenn", "if / when", ""),
                "weil" to listOf("conj_sub", "weil", "because", ""),
                "obwohl" to listOf("conj_sub", "obwohl", "although", ""),
                "bevor" to listOf("conj_sub", "bevor", "before", ""),
                "ob" to listOf("conj_sub", "ob", "whether", ""),
                "gesehen" to listOf("verb", "sehen", "seen", "ptcp"),
                "usa" to listOf("propn", "USA", "USA", "abbr."),
                "ungefähr" to listOf("adv", "ungefähr", "approximately", ""),
                "wahrscheinlich" to listOf("adv", "wahrscheinlich", "probably", ""),
                "natürlich" to listOf("adv", "natürlich", "of course", ""),
                "angeblich" to listOf("adv", "angeblich", "allegedly", ""),
            )
    }
}
