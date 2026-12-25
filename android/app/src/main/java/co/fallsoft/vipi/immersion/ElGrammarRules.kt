package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class ElContrSpec(
    val art: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class ElElidedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val cardId: String,
)

internal data class ElArtSpec(
    val gloss: String,
    val features: Map<String, String>,
)

internal data class ElCliticSpec(
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class ElAuxSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class ElClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class ElFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object ElGrammarRules {
    val GREEK_LETTER_RE = Regex("""[Α-Ωα-ωΆΈΉΊΌΎΏΪΫάέήίόύώϊϋΐΰ]""")
    val RAW_CHUNK_RE =
        Regex(
            """ό,τι|Ό,τι|[Α-Ωα-ωΆΈΉΊΌΎΏΪΫάέήίόύώϊϋΐΰ]++['’ʼ᾿]?|[0-9]++|[.,!?;;·:()\[\]"“”«»—–…\-]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;;·:()\[\]"“”«»—–…\-]+$""")

    val CONTR_SE_EL: Map<String, ElContrSpec> =
        mapOf(
            "στον" to
                ElContrSpec(
                    "τον",
                    "in/at/to the (m.acc.sg)",
                    mapOf("case" to "acc", "gen" to "m", "num" to "sg"),
                ),
            "στην" to
                ElContrSpec(
                    "την",
                    "in/at/to the (f.acc.sg)",
                    mapOf("case" to "acc", "gen" to "f", "num" to "sg"),
                ),
            "στη" to
                ElContrSpec(
                    "τη",
                    "in/at/to the (f.acc.sg)",
                    mapOf("case" to "acc", "gen" to "f", "num" to "sg"),
                ),
            "στο" to
                ElContrSpec(
                    "το",
                    "in/at/to the (n.acc.sg)",
                    mapOf("case" to "acc", "gen" to "n", "num" to "sg"),
                ),
            "στους" to
                ElContrSpec(
                    "τους",
                    "in/at/to the (m.acc.pl)",
                    mapOf("case" to "acc", "gen" to "m", "num" to "pl"),
                ),
            "στις" to
                ElContrSpec(
                    "τις",
                    "in/at/to the (f.acc.pl)",
                    mapOf("case" to "acc", "gen" to "f", "num" to "pl"),
                ),
            "στα" to
                ElContrSpec(
                    "τα",
                    "in/at/to the (n.acc.pl)",
                    mapOf("case" to "acc", "gen" to "n", "num" to "pl"),
                ),
        )

    val ELIDED_EL: Map<String, ElElidedSpec> =
        mapOf(
            "σ'" to ElElidedSpec("pron", "εσύ", "you (elided σε)", "el:clitic:weak"),
            "μ'" to ElElidedSpec("pron", "εγώ", "me (elided με)", "el:clitic:weak"),
            "τ'" to ElElidedSpec("det", "ο", "the / it (elided το/τα)", "el:art:def"),
            "θ'" to ElElidedSpec("part", "θα", "will (elided θα)", "el:part:tha"),
            "ν'" to ElElidedSpec("part", "να", "to (elided να)", "el:part:na"),
            "κ'" to ElElidedSpec("conj", "και", "and (elided και)", "el:conj:core"),
            "κι" to ElElidedSpec("conj", "και", "and (before vowel)", "el:conj:core"),
            "απ'" to ElElidedSpec("prep", "από", "from (elided από)", "el:prep:core"),
            "γι'" to ElElidedSpec("prep", "για", "for (elided για)", "el:prep:core"),
        )

    val ART_DEF_EL: Map<String, ElArtSpec> =
        mapOf(
            "ο" to ElArtSpec("the (m.nom.sg)", mapOf("case" to "nom", "gen" to "m", "num" to "sg")),
            "η" to ElArtSpec("the (f.nom.sg)", mapOf("case" to "nom", "gen" to "f", "num" to "sg")),
            "το" to
                ElArtSpec("the (n.sg)", mapOf("case" to "nom/acc", "gen" to "n", "num" to "sg")),
            "του" to ElArtSpec("of the (m/n.gen.sg)", mapOf("case" to "gen", "num" to "sg")),
            "της" to
                ElArtSpec("of the (f.gen.sg)", mapOf("case" to "gen", "gen" to "f", "num" to "sg")),
            "τον" to
                ElArtSpec("the (m.acc.sg)", mapOf("case" to "acc", "gen" to "m", "num" to "sg")),
            "την" to
                ElArtSpec("the (f.acc.sg)", mapOf("case" to "acc", "gen" to "f", "num" to "sg")),
            "τη" to
                ElArtSpec("the (f.acc.sg)", mapOf("case" to "acc", "gen" to "f", "num" to "sg")),
            "οι" to ElArtSpec("the (m/f.nom.pl)", mapOf("case" to "nom", "num" to "pl")),
            "τα" to
                ElArtSpec("the (n.pl)", mapOf("case" to "nom/acc", "gen" to "n", "num" to "pl")),
            "των" to ElArtSpec("of the (gen.pl)", mapOf("case" to "gen", "num" to "pl")),
            "τους" to
                ElArtSpec("the (m.acc.pl)", mapOf("case" to "acc", "gen" to "m", "num" to "pl")),
            "τις" to
                ElArtSpec("the (f.acc.pl)", mapOf("case" to "acc", "gen" to "f", "num" to "pl")),
        )

    val WEAK_CLITIC_OBJ_EL: Map<String, ElCliticSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                μου|εγώ|my / to me (1sg.gen)|per=1,num=sg,case=gen
                σου|εσύ|your / to you (2sg.gen)|per=2,num=sg,case=gen
                μας|εμείς|our / us / to us (1pl)|per=1,num=pl
                σας|εσείς|your / you / to you (2pl)|per=2,num=pl
                με|εγώ|me (1sg.acc)|per=1,num=sg,case=acc
                σε|εσύ|you (2sg.acc)|per=2,num=sg,case=acc
                το|αυτός|it (3sg.n.acc)|per=3,num=sg,gen=n,case=acc
                τον|αυτός|him / it (3sg.m.acc)|per=3,num=sg,gen=m,case=acc
                την|αυτός|her / it (3sg.f.acc)|per=3,num=sg,gen=f,case=acc
                τη|αυτός|her / it (3sg.f.acc)|per=3,num=sg,gen=f,case=acc
                τα|αυτός|them (3pl.n.acc)|per=3,num=pl,gen=n,case=acc
                τους|αυτός|them / their / to them|per=3,num=pl
                τις|αυτός|them (3pl.f.acc)|per=3,num=pl,gen=f,case=acc
                του|αυτός|his / its / to him|per=3,num=sg,case=gen
                της|αυτός|her / to her|per=3,num=sg,gen=f,case=gen
                """
            )
            .associate { p ->
                p[0] to ElCliticSpec(p[1], p[2], V2GrammarPackEngine.parseFeatMap(p[3]))
            }

    val EIMAI_ECHO_FORMS_EL: Map<String, ElAuxSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                είμαι|aux|είμαι|I am|per=1,num=sg,tense=pres
                είσαι|aux|είμαι|you are|per=2,num=sg,tense=pres
                είναι|aux|είμαι|is / are (3sg/3pl)|per=3,tense=pres
                είμαστε|aux|είμαι|we are|per=1,num=pl,tense=pres
                είστε|aux|είμαι|you are (pl./polite)|per=2,num=pl,tense=pres
                ήμουν|aux|είμαι|I was|per=1,num=sg,tense=past
                ήσουν|aux|είμαι|you were|per=2,num=sg,tense=past
                ήταν|aux|είμαι|was / were|per=3,tense=past
                έχω|verb|έχω|I have|per=1,num=sg,tense=pres
                έχεις|verb|έχω|you have|per=2,num=sg,tense=pres
                έχει|verb|έχω|has / there is|per=3,num=sg,tense=pres
                έχουμε|verb|έχω|we have|per=1,num=pl,tense=pres
                έχετε|verb|έχω|you have (pl./polite)|per=2,num=pl,tense=pres
                έχουν|verb|έχω|they have|per=3,num=pl,tense=pres
                είχα|verb|έχω|I had|per=1,num=sg,tense=past
                είχε|verb|έχω|had / there was|per=3,num=sg,tense=past
                πρέπει|aux|πρέπει|must / have to|tense=pres,impers=yes
                έπρεπε|aux|πρέπει|had to / should have|tense=past,impers=yes
                """
            )
            .associate { p ->
                p[0] to ElAuxSpec(p[1], p[2], p[3], V2GrammarPackEngine.parseFeatMap(p[4]))
            }

    val CLOSED_ACCENT_EL: Map<String, ElClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                να|part|να|to (subjunctive)|subj|el:part:na
                θα|part_fut|θα|will / would|fut|el:part:tha
                ας|part|ας|let’s / may|subj|el:part:na
                δεν|part|δεν|not (indicative)|neg|el:part:neg
                δε|part|δεν|not (indicative)|neg|el:part:neg
                μην|part|μην|not / don’t (subj.)|neg|el:part:neg
                μη|part|μην|not / don’t (subj.)|neg|el:part:neg
                όχι|part|όχι|no / not|neg|el:part:neg
                ναι|part|ναι|yes||el:pos:adv
                ή|conj|ή|or|coord|el:conj:core
                και|conj|και|and / also|coord|el:conj:core
                αλλά|conj|αλλά|but|coord|el:conj:core
                όμως|conj|όμως|however / though|coord|el:conj:core
                ότι|conj_sub|ότι|that (factual)|comp|el:conj:core
                ό,τι|pron|ό,τι|whatever / anything|rel|el:pron:strong
                πως|conj_sub|πως|that|comp|el:conj:core
                πώς|adv|πώς|how?|interrog|el:pos:adv
                που|pron|που|who / which / that|rel|el:pron:strong
                πού|adv|πού|where?|interrog|el:pos:adv
                πότε|adv|πότε|when?|interrog|el:pos:adv
                ποτέ|adv|ποτέ|never / ever|time|el:pos:adv
                όταν|conj_sub|όταν|when|temp|el:conj:core
                αν|conj_sub|αν|if / whether|cond|el:conj:core
                επειδή|conj_sub|επειδή|because / since|caus|el:conj:core
                γιατί|conj_sub|γιατί|why? / because|caus/q|el:conj:core
                ώστε|conj_sub|ώστε|so that|res|el:conj:core
                πριν|conj_sub|πριν|before|temp|el:conj:core
                ένας|det|ένας|a / one (m.nom)|m|el:art:indef
                έναν|det|ένας|a / one (m.acc)|m.acc|el:art:indef
                μία|det|ένας|a / one (f.)|f|el:art:indef
                μια|det|ένας|a / one (f.)|f|el:art:indef
                μιας|det|ένας|of a (f.gen)|f.gen|el:art:indef
                ένα|det|ένας|a / one (n.)|n|el:art:indef
                από|prep|από|from / by / than|+acc|el:prep:core
                για|prep|για|for / about|+acc|el:prep:core
                χωρίς|prep|χωρίς|without|+acc|el:prep:core
                μέχρι|prep|μέχρι|until / up to|+acc|el:prep:core
                μετά|adv|μετά|after / afterward||el:prep:core
                μαζί|adv|μαζί|together / with||el:prep:core
                κοντά|adv|κοντά|near / close||el:pos:adv
                εγώ|pron|εγώ|I (emphatic)|1sg|el:pron:strong
                εμένα|pron|εγώ|me (emphatic)|1sg.obl|el:pron:strong
                εσύ|pron|εσύ|you (emphatic)|2sg|el:pron:strong
                εσένα|pron|εσύ|you (emphatic)|2sg.obl|el:pron:strong
                εμείς|pron|εμείς|we|1pl|el:pron:strong
                εσείς|pron|εσείς|you (pl./polite)|2pl|el:pron:strong
                αυτός|pron|αυτός|this / he|m|el:pron:strong
                αυτή|pron|αυτός|this / she|f|el:pron:strong
                αυτό|pron|αυτός|this / it|n|el:pron:strong
                αυτοί|pron|αυτός|these / they (m.)|m.pl|el:pron:strong
                αυτές|pron|αυτός|these / they (f.)|f.pl|el:pron:strong
                αυτά|pron|αυτός|these / they (n.)|n.pl|el:pron:strong
                τι|pron|τι|what?|interrog|el:pron:strong
                ποιος|pron|ποιος|who? / which?|m|el:pron:strong
                τίποτα|pron|τίποτα|nothing / you’re welcome|indef|el:pron:strong
                όλα|pron|όλος|all / everything|n.pl|el:pron:strong
                κάθε|det|κάθε|every / each|inv|el:art:indef
                κανένα|det|κανένας|no / any (n.)|n|el:art:indef
                πολύ|adv|πολύ|very / much||el:pos:adv
                πιο|adv|πιο|more (comp.)|cmp|el:pos:adj
                τώρα|adv|τώρα|now||el:pos:adv
                σήμερα|adv|σήμερα|today||el:pos:adv
                αύριο|adv|αύριο|tomorrow||el:pos:adv
                χθες|adv|χθες|yesterday||el:pos:adv
                εδώ|adv|εδώ|here||el:pos:adv
                εκεί|adv|εκεί|there||el:pos:adv
                ήδη|adv|ήδη|already||el:pos:adv
                ακόμα|adv|ακόμα|still / yet||el:pos:adv
                ρε|part|ρε|hey / dude (colloq.)|voc|el:case:VOC
                """
            )
            .associate { p -> p[0] to ElClosedSpec(p[1], p[2], p[3], p[4], p[5]) }

    private val EL_SINGLE_LAT: Map<Char, String> =
        mapOf(
            'α' to "a",
            'ά' to "á",
            'β' to "v",
            'γ' to "g",
            'δ' to "d",
            'ε' to "e",
            'έ' to "é",
            'ζ' to "z",
            'η' to "i",
            'ή' to "í",
            'θ' to "th",
            'ι' to "i",
            'ί' to "í",
            'ϊ' to "ï",
            'ΐ' to "ḯ",
            'κ' to "k",
            'λ' to "l",
            'μ' to "m",
            'ν' to "n",
            'ξ' to "ks",
            'ο' to "o",
            'ό' to "ó",
            'π' to "p",
            'ρ' to "r",
            'σ' to "s",
            'ς' to "s",
            'τ' to "t",
            'υ' to "y",
            'ύ' to "ý",
            'ϋ' to "ÿ",
            'ΰ' to "ÿ́",
            'φ' to "f",
            'χ' to "ch",
            'ψ' to "ps",
            'ω' to "o",
            'ώ' to "ó",
        )
    private const val VOICELESS_EL = "κπτχφθσςξψ"
    private val MPASS_ENDINGS =
        listOf(
            "ομαι",
            "εσαι",
            "εται",
            "όμαστε",
            "εστε",
            "ονται",
            "άμαι",
            "άσαι",
            "άται",
            "θηκα",
            "τηκα",
            "θηκε",
            "τηκε",
            "θώ",
            "τώ",
        )

    fun foldEl(s: String): String {
        val t =
            s.lowercase(Locale.ROOT).trim().replace('’', '\'').replace('ʼ', '\'').replace('᾿', '\'')
        val out = V2GrammarPackEngine.stripNonSpacingMarks(t)
        return if (out.length >= 2 && out.endsWith("σ")) out.dropLast(1) + "ς" else out
    }

    fun translitEl(s: String): String {
        val src = s.replace('’', '\'').replace('᾿', '\'')
        val low = src.lowercase(Locale.ROOT)
        val n = src.length
        val out = StringBuilder(n + 8)
        var i = 0
        while (i < n) {
            val isCap = src[i].isUpperCase()
            val pair = if (i + 1 < n) low.substring(i, i + 2) else ""
            val piece = if (pair.length == 2) matchDigraph(pair, i, n, low) else null
            if (piece != null) {
                out.append(if (isCap) V2GrammarPackEngine.capitalizeFirst(piece) else piece)
                i += 2
            } else {
                val ch = EL_SINGLE_LAT[low[i]] ?: src[i].toString()
                out.append(if (isCap) V2GrammarPackEngine.capitalizeFirst(ch) else ch)
                i += 1
            }
        }
        return out.toString()
    }

    private val FIXED_DIGRAPHS: Map<String, String> =
        mapOf(
            "ου" to "ou",
            "ού" to "oú",
            "αι" to "ai",
            "αί" to "aí",
            "ει" to "ei",
            "εί" to "eí",
            "οι" to "oi",
            "οί" to "oí",
            "γγ" to "ng",
            "τσ" to "ts",
            "τζ" to "tz",
        )

    private fun matchDigraph(pair: String, idx: Int, n: Int, low: String): String? {
        FIXED_DIGRAPHS[pair]?.let {
            return it
        }
        return when (pair) {
            "αυ",
            "αύ",
            "ευ",
            "εύ" -> decodeAvEvDigraph(pair, idx, n, low)
            "μπ" -> if (idx == 0) "b" else "mp"
            "ντ" -> if (idx == 0) "d" else "nt"
            "γκ" -> if (idx == 0) "g" else "gk"
            else -> null
        }
    }

    private fun decodeAvEvDigraph(pair: String, idx: Int, n: Int, low: String): String {
        val isAlpha = pair[0] == 'α' || pair[0] == 'ά'
        val accented = 'ά' in pair || 'έ' in pair || 'ύ' in pair
        val v = if (isAlpha) (if (accented) "á" else "a") else (if (accented) "é" else "e")
        val nxt = if (idx + 2 < n) foldEl(low.substring(idx + 2, idx + 3)) else ""
        val cons = if (idx + 2 == n || (nxt.isNotEmpty() && nxt[0] in VOICELESS_EL)) "f" else "v"
        return v + cons
    }

    fun humanElFeats(feats: String, surfLow: String = ""): ElFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        for (c in listOf("NOM", "GEN", "ACC", "VOC")) {
            if (c in parts) {
                f["case"] = c.lowercase(Locale.ROOT)
                cards += "el:case:$c"
                break
            }
        }
        if ("PASS" in parts || ("V" in parts && MPASS_ENDINGS.any { surfLow.endsWith(it) })) {
            f["voice"] = "mpass"
            cards += "el:voice:MPASS"
        }
        if ("PFV" in parts) {
            f["asp"] = "pfv"
            cards += "el:asp:PFV"
        } else if ("IPFV" in parts) {
            f["asp"] = "impf"
            cards += "el:asp:IPFV"
        }
        applyMoodTensePerson(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    f["tense"].orEmpty(),
                    f["asp"].orEmpty(),
                    f["voice"].orEmpty(),
                    f["mood"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return ElFeatResult(f, cards, lbl)
    }

    private fun applyMoodTensePerson(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "el:mood:IMP"
        } else if ("SBJV" in parts) {
            f["mood"] = "subj"
        }
        when {
            "PST" in parts -> f["tense"] = "past"
            "FUT" in parts -> f["tense"] = "fut"
            "PRS" in parts -> f["tense"] = if ("PFV" in parts) "dep.nonpast" else "pres"
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wToks: List<UniversalToken>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        detectNaSubjunctive(wToks)?.let { out += it }
        detectThaFuture(wToks)?.let { out += it }
        if (tokens.any { it.kind == "punct" && (it.raw == ";" || it.raw == ";") }) {
            out +=
                ClauseBracket(
                    type = "greek_question_mark",
                    shortLabel = "; = ?",
                    label = "Greek question mark (;)",
                    surface = ";",
                    explanation =
                        "In Modern Greek typography, “;” (ερωτηματικό) is the standard question mark (while raised dot “·” acts as semicolon).",
                )
        }
        for (i in 0 until wToks.size - 1) {
            if (
                wToks[i].primary?.pos == "noun" && wToks[i + 1].primary?.subpos == "poss. enclitic"
            ) {
                out +=
                    ClauseBracket(
                        type = "postnominal_possessive",
                        shortLabel = "N+μου",
                        label = "Post-nominal possessive (${wToks[i].raw} ${wToks[i + 1].raw})",
                        surface = "${wToks[i].raw} ${wToks[i + 1].raw}",
                        explanation =
                            "Unstressed genitive clitic “${wToks[i + 1].raw}” stands AFTER the definite noun “${wToks[i].raw}” to express possession.",
                    )
                break
            }
        }
        return out
    }

    private fun detectNaSubjunctive(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in wToks.indices) {
            val nf = foldEl(wToks[i].raw)
            if (nf != "να" && nf != "ν'") continue
            val endIdx = minOf(i + 5, wToks.size)
            val vIdx =
                (i + 1 until endIdx).firstOrNull { idx ->
                    val p = wToks[idx].primary?.pos
                    p == "verb" || p == "aux"
                } ?: continue
            val vT = wToks[vIdx]
            val asp = vT.primary?.features?.get("asp").orEmpty()
            val aspNote =
                if (asp == "pfv") "perfective stem (single bounded action)"
                else "imperfective stem (ongoing/habitual action)"
            val surf =
                if (vIdx != i + 1) "${wToks[i].raw} … ${vT.raw}" else "${wToks[i].raw} ${vT.raw}"
            return ClauseBracket(
                type = "na_subjunctive",
                shortLabel = "να+${asp.ifEmpty { "subj" }}",
                label = "Subjunctive να + ${vT.raw} (${aspNote.substringBefore(' ')})",
                surface = surf,
                explanation =
                    "Replaces English infinitive (“to…”): pairs “να” with inflected “${vT.raw}” using the $aspNote.",
            )
        }
        return null
    }

    private fun detectThaFuture(wToks: List<UniversalToken>): ClauseBracket? {
        for (i in wToks.indices) {
            val nf = foldEl(wToks[i].raw)
            if (nf != "θα" && nf != "θ'") continue
            val endIdx = minOf(i + 5, wToks.size)
            val vIdx =
                (i + 1 until endIdx).firstOrNull { idx ->
                    val p = wToks[idx].primary?.pos
                    p == "verb" || p == "aux"
                } ?: continue
            val vT = wToks[vIdx]
            val vf = vT.primary?.features.orEmpty()
            val isCond = vf["tense"] == "past"
            val isPfv = vf["asp"] == "pfv"
            val kindLbl =
                when {
                    isCond -> "Conditional (“would”)"
                    isPfv -> "Bounded future (θα + PFV)"
                    else -> "Continuous future (θα + IPFV)"
                }
            val surf =
                if (vIdx != i + 1) "${wToks[i].raw} … ${vT.raw}" else "${wToks[i].raw} ${vT.raw}"
            val meaning =
                when {
                    isCond -> "hypothetical/polite “would”"
                    isPfv -> "a single completed future event"
                    else -> "an ongoing or repeated future action"
                }
            return ClauseBracket(
                type = if (isCond) "tha_conditional" else "tha_future",
                shortLabel = if (isCond) "θα+cond" else if (isPfv) "θα+pfv" else "θα+impf",
                label = "$kindLbl: ${wToks[i].raw} ${vT.raw}",
                surface = surf,
                explanation = "Particle “θα” + “${vT.raw}” expresses $meaning.",
            )
        }
        return null
    }
}
