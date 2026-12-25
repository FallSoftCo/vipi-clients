package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class HtTmaSpec(
    val lemma: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class HtFusedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val morphemes: List<MorphemePiece>,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class HtPronSpec(
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
)

internal data class HtClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

/**
 * Static Haitian Creole (`ht`) preverbal TMA markers, postposed determiner allomorphs
 * (`la/a/an/lan/nan` + `yo`), clitics, contractions, and construction detectors.
 */
internal object HtGrammarRules {
    const val HT_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Haitian_Creole-Adolphe (CC BY-SA 4.0)"

    val TOKEN_RE_HT =
        Regex(
            """[A-Za-zÀÈÉÒÙàèéòù]++(?:['’-][A-Za-zÀÈÉÒÙàèéòù]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zÀÈÉÒÙàèéòù]""")

    val HT_TMA_MARKERS: Map<String, HtTmaSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ap|ap|PROG / FUT|tma=ap,aspect=prog|ht:tma:ap
                te|te|PAST / ANT|tma=te,tense=past|ht:tma:te
                t|te|PAST / ANT (t)|tma=te,tense=past|ht:tma:te
                pral|pral|NEAR FUT (going to)|tma=pral,tense=fut|ht:tma:pral
                ta|ta|COND (would)|tma=ta,mood=cond|ht:tma:ta
                fèk|fèk|RECENT (just did)|tma=fek,aspect=rec|ht:tma:fek_fin
                fek|fèk|RECENT (just did)|tma=fek,aspect=rec|ht:tma:fek_fin
                fin|fin|COMPL (finished)|tma=fin,aspect=pfv|ht:tma:fek_fin
                konn|konn|HAB (usually / know)|tma=konn,aspect=hab|ht:tma:fek_fin
                va|va|FUT (will)|tma=va,tense=fut|ht:tma:ap
                """
            )
            .associate {
                it[0] to
                    HtTmaSpec(
                        lemma = it[1],
                        label = it[2],
                        features = V2GrammarPackEngine.parseFeatMap(it[3]),
                        cardId = it[4],
                    )
            }

    val HT_FUSED_CHAT: Map<String, HtFusedSpec> =
        mapOf(
            "map" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "I am / will (m ap)",
                    listOf(
                        MorphemePiece("m", "I (mwen)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "1", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "m'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "I am / will (m ap)",
                    listOf(
                        MorphemePiece("m'", "I (mwen)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "1", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "wap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "you are / will (w ap)",
                    listOf(
                        MorphemePiece("w", "you (ou)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "2", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "w'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "you are / will (w ap)",
                    listOf(
                        MorphemePiece("w'", "you (ou)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "2", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "lap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "s/he is / will (l ap)",
                    listOf(
                        MorphemePiece("l", "s/he/it (li)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "3", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "l'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "s/he is / will (l ap)",
                    listOf(
                        MorphemePiece("l'", "s/he/it (li)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "3", "num" to "sg"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "nap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "we/you are (n ap)",
                    listOf(
                        MorphemePiece("n", "we/you (nou)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "num" to "pl"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "n'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "we/you are (n ap)",
                    listOf(
                        MorphemePiece("n'", "we/you (nou)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "num" to "pl"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "yap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "they are / will (y ap)",
                    listOf(
                        MorphemePiece("y", "they (yo)", "pron"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "per" to "3", "num" to "pl"),
                    listOf("ht:tma:ap", "ht:pron:five"),
                ),
            "pat" to
                HtFusedSpec(
                    "aux",
                    "te",
                    "didn’t / wasn’t (pa t)",
                    listOf(
                        MorphemePiece("pa", "not", "neg"),
                        MorphemePiece("t", "PAST (te)", "tma"),
                    ),
                    mapOf("tma" to "te", "tense" to "past", "polarity" to "neg"),
                    listOf("ht:neg:pa", "ht:tma:te"),
                ),
            "pap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "isn’t / won’t (p ap)",
                    listOf(
                        MorphemePiece("p", "not (pa)", "neg"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "polarity" to "neg"),
                    listOf("ht:neg:pa", "ht:tma:ap"),
                ),
            "p'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "isn’t / won’t (p ap)",
                    listOf(
                        MorphemePiece("p'", "not (pa)", "neg"),
                        MorphemePiece("ap", "PROG/FUT", "tma"),
                    ),
                    mapOf("tma" to "ap", "polarity" to "neg"),
                    listOf("ht:neg:pa", "ht:tma:ap"),
                ),
            "tap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "was ~ing (t ap)",
                    listOf(
                        MorphemePiece("t", "PAST (te)", "tma"),
                        MorphemePiece("ap", "PROG", "tma"),
                    ),
                    mapOf("tma" to "t_ap", "tense" to "past", "aspect" to "prog"),
                    listOf("ht:tma:t_ap"),
                ),
            "t'ap" to
                HtFusedSpec(
                    "aux",
                    "ap",
                    "was ~ing (t ap)",
                    listOf(
                        MorphemePiece("t'", "PAST (te)", "tma"),
                        MorphemePiece("ap", "PROG", "tma"),
                    ),
                    mapOf("tma" to "t_ap", "tense" to "past", "aspect" to "prog"),
                    listOf("ht:tma:t_ap"),
                ),
            "sak" to
                HtFusedSpec(
                    "pron",
                    "sa",
                    "what / that which (sa k)",
                    listOf(
                        MorphemePiece("sa", "that/what", "pron"),
                        MorphemePiece("k", "which (ki)", "pron"),
                    ),
                    mapOf("q" to "wh"),
                    listOf("ht:q:wh_eske"),
                ),
        )

    val HT_PRONOUNS: Map<String, HtPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                mwen|mwen|I / me / my|per=1,num=sg
                m|mwen|I / me / my (clitic)|per=1,num=sg,clitic=yes
                ou|ou|you / your (sg.)|per=2,num=sg
                w|ou|you / your (clitic)|per=2,num=sg,clitic=yes
                li|li|he / she / it / his / her|per=3,num=sg
                l|li|him / her / it / his (clitic)|per=3,num=sg,clitic=yes
                nou|nou|we / us / our · you all (2pl)|num=pl
                n|nou|we / you all (clitic)|num=pl,clitic=yes
                y|yo|they / them (clitic)|per=3,num=pl,clitic=yes
                """
            )
            .associate {
                it[0] to HtPronSpec(it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3]))
            }

    val CLOSED_EXACT_HT: Map<String, HtClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                pa|part_neg|pa|not / don’t|polarity=neg|ht:neg:pa
                p|part_neg|pa|not (before ap!)|polarity=neg,clitic=yes|ht:neg:pa
                poko|adv|poko|not yet|polarity=neg|ht:neg:pa
                anyen|pron|anyen|nothing / anything|polarity=neg|ht:neg:pa
                pèsonn|pron|pèsonn|nobody / anybody|polarity=neg|ht:neg:pa
                okenn|det|okenn|no / not any|polarity=neg|ht:neg:pa
                jamè|adv|jamè|never|polarity=neg|ht:neg:pa
                se|aux|se|is / it is (copula & cleft)|copula=se|ht:cop:se_ye
                ye|aux|ye|is / are (clause-final copula!)|copula=ye|ht:cop:se_ye
                gen|verb|gen|have · there is/are||ht:verb:gen_fok
                genyen|verb|genyen|have · there is/are||ht:verb:gen_fok
                fòk|aux|fòk|must / have to|mood=nec|ht:verb:gen_fok
                dwe|aux|dwe|must / owe|mood=nec|ht:verb:gen_fok
                kapab|aux|kapab|can / able to|mood=pot|ht:verb:bare_serial
                ka|aux|kapab|can / may|mood=pot|ht:verb:bare_serial
                yon|det|yon|a / an (preposed indef.)|def=indef,num=sg|ht:det:yon_dem
                sa|det|sa|this / that|dem=yes|ht:det:yon_dem
                tout|det|tout|all / every / whole||ht:det:yon_dem
                chak|det|chak|each / every||ht:det:yon_dem
                lòt|adj|lòt|other / another||ht:pos:adj
                ak|prep|ak|with · and (nouns)||ht:prep:core
                avèk|prep|avèk|with||ht:prep:core
                avè|prep|avèk|with (before pron.)||ht:prep:core
                pou|prep|pou|for / in order to||ht:prep:core
                sou|prep|sou|on / about||ht:prep:core
                anba|prep|anba|under / below||ht:prep:core
                devan|prep|devan|in front of||ht:prep:core
                dèyè|prep|dèyè|behind / after||ht:prep:core
                ant|prep|ant|between||ht:prep:core
                san|prep|san|without||ht:prep:core
                apre|prep|apre|after||ht:prep:core
                anvan|prep|anvan|before||ht:prep:core
                depi|adv|depi|since / from||ht:prep:core
                kòm|prep|kòm|as / like||ht:prep:core
                epi|conj|epi|and / then (clauses)||ht:conj:core
                e|conj|e|and||ht:conj:core
                men|conj|men|but||ht:conj:core
                oswa|conj|oswa|or||ht:conj:core
                oubyen|conj|oubyen|or||ht:conj:core
                paske|conj_sub|paske|because||ht:conj:core
                lè|conj_sub|lè|when||ht:conj:core
                si|conj_sub|si|if||ht:conj:core
                ke|conj_sub|ke|that||ht:conj:core
                ki|pron|ki|who / which (rel./Q)|rel=yes|ht:conj:core
                pase|prep|pase|than (comparison)||ht:comp:pli_pase
                èske|part|èske|yes/no Q?|q=yes|ht:q:wh_eske
                kisa|pron|kisa|what?|q=wh|ht:q:wh_eske
                kimoun|pron|kimoun|who?|q=wh|ht:q:wh_eske
                kote|adv|kote|where?|q=wh|ht:q:wh_eske
                kilè|adv|kilè|when?|q=wh|ht:q:wh_eske
                kouman|adv|kouman|how?|q=wh|ht:q:wh_eske
                kijan|adv|kijan|how?|q=wh|ht:q:wh_eske
                poukisa|adv|poukisa|why?|q=wh|ht:q:wh_eske
                konbyen|adv|konbyen|how much/many?|q=wh|ht:q:wh_eske
                pi|adv|pi|more / most (-er/-est)|deg=comp|ht:comp:pli_pase
                pli|adv|pli|more (-er)|deg=comp|ht:comp:pli_pase
                byen|adv|byen|well / good / fine||ht:pos:adv
                anpil|adv|anpil|very / a lot / many||ht:pos:adv
                trè|adv|trè|very||ht:pos:adv
                kounye|adv|kounye|now (kounye a)||ht:pos:adv
                jodi|adv|jodi|today (jodi a)||ht:pos:adv
                demen|adv|demen|tomorrow||ht:pos:adv
                yè|adv|yè|yesterday||ht:pos:adv
                pita|adv|pita|later||ht:pos:adv
                isit|adv|isit|here (isit la)||ht:pos:adv
                ansanm|adv|ansanm|together||ht:pos:adv
                tou|adv|tou|also / too||ht:pos:adv
                deja|adv|deja|already||ht:pos:adv
                vrèman|adv|vrèman|really / truly||ht:pos:adv
                bon|adj|bon|good||ht:pos:adj
                bèl|adj|bèl|beautiful / nice||ht:pos:adj
                gwo|adj|gwo|big / large||ht:pos:adj
                ti|adj|ti|little / small||ht:pos:adj
                piti|adj|piti|small / young||ht:pos:adj
                nouvo|adj|nouvo|new||ht:pos:adj
                kontan|adj|kontan|happy / glad||ht:pos:adj
                pare|adj|pare|ready||ht:pos:adj
                reta|noun|reta|late / delay||ht:pos:noun
                wi|intj|wi|yes||ht:pos:adv
                non|intj|non|no|polarity=neg|ht:neg:pa
                mèsi|intj|mèsi|thank you!||ht:pos:adv
                bonjou|intj|bonjou|good morning / hello!||ht:pos:adv
                bonswa|intj|bonswa|good afternoon / evening!||ht:pos:adv
                orevwa|intj|orevwa|goodbye!||ht:pos:adv
                babay|intj|babay|bye-bye!||ht:pos:adv
                tanpri|intj|tanpri|please||ht:pos:adv
                souple|intj|souple|please||ht:pos:adv
                ann|aux|annou|let’s!|mood=hort|ht:tma:ap
                annou|aux|annou|let’s!|mood=hort|ht:tma:ap
                """
            )
            .associate {
                it[0] to
                    HtClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    fun foldHt(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun asciiFoldHt(s: String): String = V2GrammarPackEngine.stripNonSpacingMarks(foldHt(s))

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val usedTma = HashSet<Int>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val norm = foldHt(raw)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            detectTmaChain(tokens, wordIdxs, k, wi, p, feats, usedTma, out)
            if (feats["def"] == "def" && k > 0) {
                val wp = wordIdxs[k - 1]
                val prevRaw = tokens[wp].raw
                val allo = feats["allomorph"].orEmpty().ifEmpty { "yo" }
                val expl =
                    p?.extraNote.orEmpty().ifEmpty {
                        "Postposed definite determiner “$raw” follows “$prevRaw”."
                    }
                out +=
                    ClauseBracket(
                        type = "postposed_determiner_ht",
                        shortLabel = "postposed $allo",
                        label = "Postposed definite determiner ($prevRaw $raw)",
                        surface = "$prevRaw $raw",
                        explanation = expl,
                        startIdx = wp,
                        endIdx = wi,
                    )
            }
            detectPredicateCleft(tokens, wordIdxs, k, wi, norm, out)
            if (norm == "ye" && feats["copula"] == "ye") {
                out +=
                    ClauseBracket(
                        type = "clause_final_ye_ht",
                        shortLabel = "final copula ye",
                        label = "Stranded clause-final copula ($raw)",
                        surface = raw,
                        explanation =
                            "Copula “ye” surfaces at the end of the clause when a wh-word or focused predicate is fronted!",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        return out
    }

    private fun detectTmaChain(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        p: UniversalEntry?,
        feats: Map<String, String>,
        usedTma: MutableSet<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        if (k in usedTma) return
        val hasTma = !feats["tma"].isNullOrEmpty()
        if (!hasTma && p?.pos != "part_neg") return
        var endK = k
        while (endK + 1 < wordIdxs.size) {
            val nextTma = tokens[wordIdxs[endK + 1]].primary?.features?.get("tma")
            if (!nextTma.isNullOrEmpty()) endK += 1 else break
        }
        if (!hasTma && endK == k) return
        for (kk in k..endK) usedTma += kk
        val wj = wordIdxs[endK]
        val surf = (k..endK).joinToString(" ") { tokens[wordIdxs[it]].raw }
        out +=
            ClauseBracket(
                type = "tma_chain_ht",
                shortLabel = "TMA: $surf",
                label = "Haitian Creole preverbal TMA chain ($surf)",
                surface = surf,
                explanation =
                    "Preverbal Tense-Mood-Aspect marker chain “$surf” modifies the invariant verb without inflection.",
                startIdx = wi,
                endIdx = wj,
            )
    }

    private fun detectPredicateCleft(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        norm: String,
        out: MutableList<ClauseBracket>,
    ) {
        if (norm != "se" || k + 2 >= wordIdxs.size) return
        val v1Idx = wordIdxs[k + 1]
        val v1Raw = tokens[v1Idx].raw
        val v1Norm = foldHt(v1Raw)
        val limit = minOf(k + 7, wordIdxs.size)
        for (m in (k + 2) until limit) {
            val vmIdx = wordIdxs[m]
            val vmRaw = tokens[vmIdx].raw
            if (foldHt(vmRaw) == v1Norm) {
                val surf = (k..m).joinToString(" ") { tokens[wordIdxs[it]].raw }
                out +=
                    ClauseBracket(
                        type = "predicate_cleft_ht",
                        shortLabel = "predicate cleft",
                        label = "Creole predicate clefting ($surf)",
                        surface = surf,
                        explanation =
                            "Haitian Creole fronts “Se $v1Raw” while doubling “$vmRaw” in situ for strong verbal focus!",
                        startIdx = wi,
                        endIdx = vmIdx,
                    )
                break
            }
        }
    }
}
