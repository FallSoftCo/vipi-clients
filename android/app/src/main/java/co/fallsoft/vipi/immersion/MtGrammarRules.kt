package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class MtFusedPrepBase(val prefix: String, val basePrep: String, val gloss: String)

internal data class MtAposProclitic(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class MtNegPredicate(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class MtEncliticPron(val suffix: String, val gloss: String, val tag: String)

internal data class MtClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

/**
 * Static Maltese (`mt`) sun-letter assimilating definite articles (`il-`/`ix-`/`id-`), `ma … -x`
 * circumfix negation, live Semitic dual `-ejn`, enclitic pronouns, and construction detectors.
 */
internal object MtGrammarRules {
    const val MT_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Maltese-MUDT (CC BY-SA 4.0)"

    val TOKEN_RE_MT =
        Regex(
            """(?iu)(?:(?<![A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż])(?:għall|għal|għa[ċdnrstxżz]|mill|mi[ċdnrstxżz]|bħall|bħa[lċdnrstxżz]|lill|li[lċdnrstxżz]|tal|ta[ċdnrstxżz]|fil|fl|fi[ċdnrstxżz]|bil|bl|bi[ċdnrstxżz]|mal|ma[ċdnrstxżz]|sal|sa[ċdnrstxżz]|tul|dal|da[ċdnrstxżz]|il|i[ċdnrstxżz]|[lċdnrstxżz])-(?=[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż0-9]))|(?:(?<![A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż])[bfmstxlġBFMSTXLĠ]['’](?=[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]))|[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]++(?:['’][A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]++)*+['’]?|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zĊĠĦŻÀÈÉÌÒÙàèéìòùċġħż]""")
    val LOWER_LETTER_RE = Regex("""[a-zċġħżàèéìòù]""")
    val BROKEN_PL_RE = Regex(""""broken_pl"\s*:\s*true""")

    val MT_SUN_LETTERS: Set<Char> = setOf('ċ', 'd', 'n', 'r', 's', 't', 'x', 'ż', 'z')

    val MT_DEF_ARTICLES: Map<String, String> =
        mapOf(
            "il-" to "moon-letter definite article il-",
            "l-" to "elided definite article l- (adjacent to vowel)",
            "iċ-" to "sun-letter assimilated article (il- + ċ → iċ-)",
            "ċ-" to "sun-letter assimilated article (l- + ċ → ċ-)",
            "id-" to "sun-letter assimilated article (il- + d → id-)",
            "d-" to "sun-letter assimilated article (l- + d → d-)",
            "in-" to "sun-letter assimilated article (il- + n → in-)",
            "n-" to "sun-letter assimilated article (l- + n → n-)",
            "ir-" to "sun-letter assimilated article (il- + r → ir-)",
            "r-" to "sun-letter assimilated article (l- + r → r-)",
            "is-" to "sun-letter assimilated article (il- + s → is-)",
            "s-" to "sun-letter assimilated article (l- + s → s-)",
            "it-" to "sun-letter assimilated article (il- + t → it-)",
            "t-" to "sun-letter assimilated article (l- + t → t-)",
            "ix-" to "sun-letter assimilated article (il- + x → ix-)",
            "x-" to "sun-letter assimilated article (l- + x → x-)",
            "iż-" to "sun-letter assimilated article (il- + ż → iż-)",
            "ż-" to "sun-letter assimilated article (l- + ż → ż-)",
            "iz-" to "sun-letter assimilated article (il- + z → iz-)",
            "z-" to "sun-letter assimilated article (l- + z → z-)",
        )

    val MT_FUSED_PREP_BASES: List<MtFusedPrepBase> =
        listOf(
            MtFusedPrepBase("għa", "għal", "for the"),
            MtFusedPrepBase("bħa", "bħal", "like the"),
            MtFusedPrepBase("mi", "minn", "from the"),
            MtFusedPrepBase("li", "lil", "to the (DOM)"),
            MtFusedPrepBase("ta", "ta'", "of the"),
            MtFusedPrepBase("fi", "fi", "in the"),
            MtFusedPrepBase("fl", "fi", "in the (fl-)"),
            MtFusedPrepBase("bi", "bi", "with/by the"),
            MtFusedPrepBase("bl", "bi", "with/by the (bl-)"),
            MtFusedPrepBase("ma", "ma'", "with the"),
            MtFusedPrepBase("sa", "sa", "until/to the"),
            MtFusedPrepBase("tu", "tul", "along the"),
        )

    val MT_APOS_PROCLITICS: Map<String, MtAposProclitic> =
        mapOf(
            "f'" to MtAposProclitic("prep", "fi", "in (f’)", emptyMap(), "mt:prep:proclitic"),
            "b'" to
                MtAposProclitic("prep", "bi", "with / by (b’)", emptyMap(), "mt:prep:proclitic"),
            "m'" to
                MtAposProclitic(
                    "part_neg",
                    "ma",
                    "not (m’ … -x!)",
                    mapOf("polarity" to "neg"),
                    "mt:neg:ma_x",
                ),
            "x'" to MtAposProclitic("pron", "xi", "what? (x’)", mapOf("q" to "wh"), "mt:q:wh"),
            "t'" to MtAposProclitic("prep", "ta'", "of (t’)", emptyMap(), "mt:prep:lil_ta"),
            "s'" to MtAposProclitic("prep", "sa", "until (s’)", emptyMap(), "mt:prep:proclitic"),
            "l'" to MtAposProclitic("prep", "lil", "to (l’)", emptyMap(), "mt:prep:lil_ta"),
        )

    val MT_DUAL_NOUNS: Map<String, Pair<String, String>> =
        mapOf(
            "jumejn" to ("jum" to "two days (dual)"),
            "sentejn" to ("sena" to "two years (dual)"),
            "darbtejn" to ("darba" to "twice / two times (dual)"),
            "ġimgħatejn" to ("ġimgħa" to "two weeks (dual)"),
            "sagħtejn" to ("siegħa" to "two hours / 2 o’clock (dual)"),
            "xahrejn" to ("xahar" to "two months (dual)"),
            "idejn" to ("id" to "hands (dual)"),
            "għajnejn" to ("għajn" to "eyes (dual)"),
            "saqajn" to ("sieq" to "feet / legs (dual)"),
            "widnejn" to ("widna" to "ears (dual)"),
            "mitejn" to ("mija" to "two hundred (dual)"),
            "elfejn" to ("elf" to "two thousand (dual)"),
        )

    val MT_NEG_PREDICATES: Map<String, MtNegPredicate> =
        V2GrammarPackEngine.parseTableRows(
                """
                iniex|aux|jien|am not (-x)|per=1,num=sg,polarity=neg
                intix|aux|int|are not (2sg -x)|per=2,num=sg,polarity=neg
                huwiex|aux|hu|is not (3sg.m -x)|per=3,num=sg,gen=m,polarity=neg
                hijiex|aux|hi|is not (3sg.f -x)|per=3,num=sg,gen=f,polarity=neg
                aħniex|aux|aħna|are not (1pl -x)|per=1,num=pl,polarity=neg
                humiex|aux|huma|are not (3pl -x)|per=3,num=pl,polarity=neg
                mhux|aux|mhux|is not / not (m’huwiex)|polarity=neg
                mhix|aux|mhux|is not (f. m’hijiex)|polarity=neg,gen=f
                mhumiex|aux|mhux|are not (pl.)|polarity=neg,num=pl
                għandix|verb|għandi|don’t have (-x)|per=1,num=sg,polarity=neg
                għandekx|verb|għandi|don’t have (2sg -x)|per=2,num=sg,polarity=neg
                għandux|verb|għandi|doesn’t have (3m -x)|per=3,num=sg,polarity=neg
                kellix|verb|kelli|didn’t have (-x)|tense=past,polarity=neg
                hemmx|adv|hemm|there isn’t (-x)|polarity=neg
                """
            )
            .associate {
                it[0] to
                    MtNegPredicate(it[1], it[2], it[3], V2GrammarPackEngine.parseFeatMap(it[4]))
            }

    val MT_ENCLITIC_PRONOUNS: List<MtEncliticPron> =
        V2GrammarPackEngine.parseTableRows(
                """
                homlu|them to him|3pl.acc+3m.dat
                hieli|her/it to me|3f.acc+1sg.dat
                hulek|it to you|3m.acc+2sg.dat
                hom|them / their|3pl
                kom|you (pl.) / your|2pl
                lek|to you|2sg.dat
                lha|to her|3f.dat
                lhom|to them|3pl.dat
                lna|to us|1pl.dat
                ni|me|1sg.acc
                li|to me|1sg.dat
                lu|to him|3m.dat
                ha|her / it (f.)|3sg.f
                na|us / our|1pl
                ek|you / your|2sg
                ok|you / your|2sg
                u|him / it (m.)|3sg.m
                """
            )
            .map { MtEncliticPron(it[0], it[1], it[2]) }

    val CLOSED_EXACT_MT: Map<String, MtClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ma|part_neg|ma|not (ma … -x!)|polarity=neg|mt:neg:ma_x
                qed|aux|qed|progressive (right now!)|aspect=prog|mt:asp:qed_se
                qiegħed|aux|qiegħed|progressive (m.sg.)|aspect=prog,gen=m|mt:asp:qed_se
                qiegħda|aux|qiegħed|progressive (f.sg.)|aspect=prog,gen=f|mt:asp:qed_se
                qegħdin|aux|qiegħed|progressive (pl.)|aspect=prog,num=pl|mt:asp:qed_se
                se|aux|se|will (future)|tense=fut|mt:asp:qed_se
                ser|aux|se|will (future)|tense=fut|mt:asp:qed_se
                ħa|aux|ħa|gonna / let’s (fut.)|tense=fut|mt:asp:qed_se
                kont|aux|kien|I/you was/were|tense=past,num=sg|mt:tense:kien_aux
                kien|aux|kien|was (3sg.m)|tense=past,per=3,num=sg,gen=m|mt:tense:kien_aux
                kienet|aux|kien|was (3sg.f)|tense=past,per=3,num=sg,gen=f|mt:tense:kien_aux
                konna|aux|kien|we were|tense=past,per=1,num=pl|mt:tense:kien_aux
                kienu|aux|kien|they were|tense=past,per=3,num=pl|mt:tense:kien_aux
                ikun|aux|kien|will be (3sg.m)|tense=fut,per=3,num=sg|mt:tense:kien_aux
                għandi|verb|għandi|I have|per=1,num=sg|mt:verb:pseudo_ghand
                għandek|verb|għandi|you have|per=2,num=sg|mt:verb:pseudo_ghand
                għandu|verb|għandi|he has|per=3,num=sg,gen=m|mt:verb:pseudo_ghand
                għandha|verb|għandi|she has|per=3,num=sg,gen=f|mt:verb:pseudo_ghand
                għandna|verb|għandi|we have|per=1,num=pl|mt:verb:pseudo_ghand
                għandhom|verb|għandi|they have|per=3,num=pl|mt:verb:pseudo_ghand
                kelli|verb|kelli|I had|per=1,num=sg,tense=past|mt:verb:pseudo_ghand
                kellu|verb|kelli|he had|per=3,num=sg,tense=past|mt:verb:pseudo_ghand
                naf|verb|naf|I know|per=1,num=sg,tense=impf|mt:tense:IMPF
                taf|verb|naf|you/she know(s)|num=sg,tense=impf|mt:tense:IMPF
                jaf|verb|naf|he knows|per=3,num=sg,tense=impf|mt:tense:IMPF
                mort|verb|mar|I/you went (m-r-r)|num=sg,tense=pfv,root=m-r-r|mt:tense:PFV
                mar|verb|mar|he went (m-r-r)|per=3,num=sg,tense=pfv,root=m-r-r|mt:tense:PFV
                immur|verb|mar|I go|per=1,num=sg,tense=impf,root=m-r-r|mt:tense:IMPF
                tmur|verb|mar|you/she go(es)|num=sg,tense=impf,root=m-r-r|mt:tense:IMPF
                niġi|verb|ġie|I come|per=1,num=sg,tense=impf|mt:tense:IMPF
                ġie|verb|ġie|he came / passive aux.|per=3,num=sg,tense=pfv|mt:tense:PFV
                ġej|verb|ġie|coming (act. ptcp.)|form=ptcp|mt:tense:IMPF
                qal|verb|qal|he said|per=3,num=sg,tense=pfv|mt:tense:PFV
                qalli|verb|qal|he told me (qal + -li)|per=3,num=sg,tense=pfv,obj=1sg.dat|mt:tense:PFV,mt:clitic:enclitic_pron
                rajt|verb|ra|I/you saw|num=sg,tense=pfv|mt:tense:PFV
                rajtu|verb|ra|I saw him/it (rajt + -u)|per=1,num=sg,tense=pfv,obj=3sg.m|mt:tense:PFV,mt:clitic:enclitic_pron
                tajt|verb|ta|I/you gave|num=sg,tense=pfv|mt:tense:PFV
                ktibt|verb|kiteb|I/you wrote (k-t-b)|num=sg,tense=pfv,root=k-t-b|mt:tense:PFV,mt:morph:root_pattern
                kiteb|verb|kiteb|he wrote (k-t-b)|per=3,num=sg,tense=pfv,root=k-t-b|mt:tense:PFV,mt:morph:root_pattern
                nikteb|verb|kiteb|I write (k-t-b)|per=1,num=sg,tense=impf,root=k-t-b|mt:tense:IMPF,mt:morph:root_pattern
                naħdem|verb|ħadem|I work (ħ-d-m)|per=1,num=sg,tense=impf,root=ħ-d-m|mt:tense:IMPF,mt:morph:root_pattern
                jaqra|verb|qara|he reads (q-r-j)|per=3,num=sg,tense=impf,root=q-r-j|mt:tense:IMPF,mt:morph:root_pattern
                qrajt|verb|qara|I/you read (q-r-j)|num=sg,tense=pfv,root=q-r-j|mt:tense:PFV,mt:morph:root_pattern
                qraw|verb|qara|they read (q-r-j)|per=3,num=pl,tense=pfv,root=q-r-j|mt:tense:PFV,mt:morph:root_pattern
                tgħallem|verb|tgħallem|learned (Form V għ-l-m)|per=3,num=sg,tense=pfv,root=għ-l-m|mt:morph:root_pattern
                ejja|verb|ġie|come! (2sg imp.)|mood=imp,num=sg|mt:mood:IMP_PROHIB
                jogħġbok|verb|għoġob|it pleases you (-ok)|per=3,num=sg,obj=2sg,root=għ-ġ-b|mt:clitic:enclitic_pron,mt:morph:root_pattern
                tinkwetax|verb|inkwieta|don’t worry! (prohib. -x)|mood=imp,polarity=neg|mt:mood:IMP_PROHIB,mt:neg:ma_x
                jien|pron|jien|I|per=1,num=sg|mt:pron:core
                jiena|pron|jien|I|per=1,num=sg|mt:pron:core
                int|pron|int|you (sg.)|per=2,num=sg|mt:pron:core
                inti|pron|int|you (sg.)|per=2,num=sg|mt:pron:core
                hu|pron|hu|he / it (m.) / is|per=3,num=sg,gen=m|mt:pron:core
                huwa|pron|hu|he / it (m.) / is|per=3,num=sg,gen=m|mt:pron:core
                hi|pron|hi|she / it (f.) / is|per=3,num=sg,gen=f|mt:pron:core
                hija|pron|hi|she / it (f.) / is|per=3,num=sg,gen=f|mt:pron:core
                aħna|pron|aħna|we|per=1,num=pl|mt:pron:core
                intom|pron|intom|you (pl.)|per=2,num=pl|mt:pron:core
                huma|pron|huma|they / are|per=3,num=pl|mt:pron:core
                dan|pron|dan|this (m.)|gen=m,num=sg|mt:pron:core
                din|pron|din|this (f.)|gen=f,num=sg|mt:pron:core
                dawn|pron|dawn|these|num=pl|mt:pron:core
                dak|pron|dak|that (m.)|gen=m,num=sg|mt:pron:core
                dik|pron|dik|that (f.)|gen=f,num=sg|mt:pron:core
                kollox|pron|kollox|everything||mt:pron:core
                xejn|pron|xejn|nothing / anything · welcome!|polarity=neg|mt:neg:ma_x
                tiegħi|pron|tiegħi|my / mine|poss=1sg|mt:prep:lil_ta
                tiegħek|pron|tiegħek|your / yours|poss=2sg|mt:prep:lil_ta
                tiegħu|pron|tiegħu|his / its|poss=3sg.m|mt:prep:lil_ta
                tagħha|pron|tagħha|her / hers|poss=3sg.f|mt:prep:lil_ta
                miegħek|prep|ma'|with you (ma’ + -ek)|obj=2sg|mt:clitic:enclitic_pron
                miegħi|prep|ma'|with me (ma’ + -i)|obj=1sg|mt:clitic:enclitic_pron
                ta'|prep|ta'|of||mt:prep:lil_ta
                ma'|prep|ma'|with||mt:prep:proclitic
                lil|prep|lil|to / [animate object]||mt:prep:lil_ta
                minn|prep|minn|from / than||mt:prep:proclitic
                fuq|prep|fuq|on / above||mt:prep:proclitic
                għal|prep|għal|for / toward||mt:prep:proclitic
                dwar|prep|dwar|about / concerning||mt:prep:proclitic
                wara|prep|wara|after / behind||mt:prep:proclitic
                qabel|prep|qabel|before||mt:prep:proclitic
                bi|prep|bi|with / by||mt:prep:proclitic
                fi|prep|fi|in||mt:prep:proclitic
                u|conj|u|and||mt:conj:core
                imma|conj|imma|but||mt:conj:core
                iżda|conj|iżda|however / but||mt:conj:core
                jew|conj|jew|or||mt:conj:core
                li|conj_sub|li|that / who / which||mt:conj:core
                għax|conj_sub|għax|because||mt:conj:core
                biex|conj_sub|biex|in order to / so that||mt:conj:core
                jekk|conj_sub|jekk|if||mt:conj:core
                kieku|conj_sub|kieku|if (counterfactual)||mt:conj:core
                meta|conj_sub|meta|when||mt:conj:core
                kif|adv|kif|how?|q=wh|mt:q:wh
                fejn|adv|fejn|where?|q=wh|mt:q:wh
                min|pron|min|who?|q=wh|mt:q:wh
                xi|det|xi|what? / some|q=wh|mt:q:wh
                għaliex|adv|għaliex|why?|q=wh|mt:q:wh
                kemm|adv|kemm|how much/many?|q=wh|mt:q:wh
                aħjar|adj|aħjar|better (elative of tajjeb)|deg=comp|mt:comp:aktar_iktar
                ikbar|adj|ikbar|bigger (elative of kbir)|deg=comp|mt:comp:aktar_iktar
                iktar|adv|iktar|more / most|deg=comp|mt:comp:aktar_iktar
                aktar|adv|aktar|more / most|deg=comp|mt:comp:aktar_iktar
                ħafna|adv|ħafna|very / many / a lot||mt:pos:adv
                tajjeb|adj|tajjeb|good / well / fine||mt:pos:adj
                issa|adv|issa|now||mt:pos:adv
                illum|adv|illum|today||mt:pos:adv
                għada|adv|għada|tomorrow||mt:pos:adv
                ilbieraħ|adv|ilbieraħ|yesterday||mt:pos:adv
                kmieni|adv|kmieni|early||mt:pos:adv
                biss|adv|biss|only / just||mt:pos:adv
                ukoll|adv|ukoll|also / too||mt:pos:adv
                hawn|adv|hawn|here||mt:pos:adv
                hemm|verb|hemm|there is / there||mt:pos:adv
                mela|intj|mela|well then / of course!||mt:pos:adv
                bonġu|intj|bonġu|good morning / hello!||mt:pos:adv
                bonswa|intj|bonswa|good evening!||mt:pos:adv
                grazzi|intj|grazzi|thank you!||mt:pos:adv
                iva|intj|iva|yes||mt:pos:adv
                le|intj|le|no|polarity=neg|mt:neg:ma_x
                ċaw|intj|ċaw|bye / hi!||mt:pos:adv
                saħħa|intj|saħħa|bye / health / cheers!||mt:pos:adv
                """
            )
            .associate {
                it[0] to
                    MtClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    private val PROG_PARTICLES = setOf("qed", "qiegħed", "qiegħda", "qegħdin")
    private val FUT_PARTICLES = setOf("se", "ser", "ħa")

    fun foldMt(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun asciiFoldMt(s: String): String =
        V2GrammarPackEngine.stripNonSpacingMarks(foldMt(s).replace("ħ", "h"))

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val norm = foldMt(raw)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            addPairConstructions(tokens, wordIdxs, k, wi, raw, norm, feats, out)
            addUnaryConstructions(wi, raw, p, feats, out)
            addAspectConstructions(tokens, wordIdxs, k, wi, raw, norm, out)
        }
        return out
    }

    private fun addPairConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        norm: String,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val sun = feats["sun_letter"]
        if (!sun.isNullOrEmpty() && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val r2 = tokens[wj].raw
            out +=
                ClauseBracket(
                    type = "sun_letter_assimilation_mt",
                    shortLabel = "sun letter $raw",
                    label = "Maltese sun-letter assimilation ($raw$r2)",
                    surface = "$raw$r2",
                    explanation =
                        "Definite article il- assimilates to coronal sun letter “$sun” → “$raw$r2”.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if ((norm == "ma" || norm == "m'") && k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val r2 = tokens[wj].raw
            val nextNeg =
                tokens[wj].primary?.features?.get("polarity") == "neg" ||
                    r2.lowercase(Locale.ROOT).endsWith("x")
            if (nextNeg) {
                val sep = if (norm == "m'") "" else " "
                out +=
                    ClauseBracket(
                        type = "circumfix_negation_ma_x_mt",
                        shortLabel = "ma … -x",
                        label = "Circumfix negation ($raw$sep$r2)",
                        surface = "$raw$sep$r2",
                        explanation =
                            "Maltese two-part circumfix negation wraps the predicate in ma/m’ … -x!",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
    }

    private fun addUnaryConstructions(
        wi: Int,
        raw: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val lem = p?.lemma.orEmpty()
        if (feats["num"] == "du") {
            out +=
                ClauseBracket(
                    type = "dual_number_mt",
                    shortLabel = "dual -ejn",
                    label = "Live Semitic dual number ($raw)",
                    surface = raw,
                    explanation = p?.extraNote.orEmpty().ifEmpty { "Dual number on $lem." },
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        val obj = feats["obj"]
        if (!obj.isNullOrEmpty()) {
            out +=
                ClauseBracket(
                    type = "enclitic_pronoun_mt",
                    shortLabel = "enclitic pron.",
                    label = "Suffixed pronoun ($raw)",
                    surface = raw,
                    explanation = "Pronoun suffix ($obj) attached directly onto $lem.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private fun addAspectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        raw: String,
        norm: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (k + 1 >= wordIdxs.size) return
        val wj = wordIdxs[k + 1]
        val r2 = tokens[wj].raw
        if (norm in PROG_PARTICLES) {
            out +=
                ClauseBracket(
                    type = "progressive_qed_mt",
                    shortLabel = "qed + impf.",
                    label = "Live progressive ($raw $r2)",
                    surface = "$raw $r2",
                    explanation =
                        "Progressive particle qed + imperfective verb marks an action underway right now.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
        if (norm in FUT_PARTICLES) {
            out +=
                ClauseBracket(
                    type = "future_se_mt",
                    shortLabel = "$norm + impf.",
                    label = "Maltese future ($raw $r2)",
                    surface = "$raw $r2",
                    explanation = "Future particle $raw + imperfective verb.",
                    startIdx = wi,
                    endIdx = wj,
                )
        }
    }
}
