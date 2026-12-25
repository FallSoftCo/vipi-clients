package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class EoClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class EoCorrSpec(
    val pos: String,
    val gloss: String,
    val prefixPart: String,
    val endingPart: String,
)

internal data class EoAffixRule(val form: String, val gloss: String, val cardId: String)

internal data class EoParticipleRule(
    val tag: String,
    val tense: String,
    val voice: String,
    val label: String,
)

/**
 * Deterministic Esperanto (`eo`) 45-cell correlatives matrix (`tabelvortoj`), POS endings, 6
 * participles, derivational affixes, x-system normalization, and construction detectors.
 */
internal object EoGrammarRules {
    const val EO_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_EO =
        Regex(
            """[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]++(?:-[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]++$""")
    val NUM_RE = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val LETTER_RE = Regex("""[A-Za-zĈĜĤĴŜŬĉĝĥĵŝŭ]""")

    val EO_CORR_PREFIXES: Map<String, Pair<String, String>> =
        mapOf(
            "ki" to ("interrog./rel." to "what/which"),
            "ti" to ("demonstrative" to "that"),
            "i" to ("indefinite" to "some"),
            "ĉi" to ("universal" to "every/all"),
            "neni" to ("negative" to "no/none"),
        )

    val EO_CORR_ENDINGS: Map<String, Pair<String, String>> =
        mapOf(
            "u" to ("det" to "person / individual"),
            "o" to ("pron" to "thing"),
            "a" to ("adj" to "kind / quality"),
            "e" to ("adv" to "place"),
            "el" to ("adv" to "manner / way"),
            "al" to ("adv" to "reason"),
            "am" to ("adv" to "time"),
            "om" to ("adv" to "quantity"),
            "es" to ("pron" to "possessor"),
        )

    val EO_CORRELATIVES: Map<String, EoCorrSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                kiu|pron|who / which|ki|u
                tiu|det|that (one)|ti|u
                iu|pron|someone / some|i|u
                ĉiu|det|every / everyone|ĉi|u
                neniu|pron|no one / no|neni|u
                kio|pron|what (thing)|ki|o
                tio|pron|that (thing)|ti|o
                io|pron|something|i|o
                ĉio|pron|everything|ĉi|o
                nenio|pron|nothing|neni|o
                kia|adj|what kind of|ki|a
                tia|adj|such / that kind|ti|a
                ia|adj|some kind of|i|a
                ĉia|adj|every kind of|ĉi|a
                nenia|adj|no kind of|neni|a
                kie|adv|where|ki|e
                tie|adv|there|ti|e
                ie|adv|somewhere|i|e
                ĉie|adv|everywhere|ĉi|e
                nenie|adv|nowhere|neni|e
                kiel|adv|how / as / like|ki|el
                tiel|adv|thus / so|ti|el
                iel|adv|somehow|i|el
                ĉiel|adv|in every way|ĉi|el
                neniel|adv|in no way|neni|el
                kial|adv|why|ki|al
                tial|adv|therefore|ti|al
                ial|adv|for some reason|i|al
                ĉial|adv|for every reason|ĉi|al
                nenial|adv|for no reason|neni|al
                kiam|adv|when|ki|am
                tiam|adv|then|ti|am
                iam|adv|sometime / ever|i|am
                ĉiam|adv|always|ĉi|am
                neniam|adv|never|neni|am
                kiom|adv|how much/many|ki|om
                tiom|adv|so much/many|ti|om
                iom|adv|some / a bit|i|om
                ĉiom|adv|all of it|ĉi|om
                neniom|adv|none at all|neni|om
                kies|pron|whose|ki|es
                ties|pron|that one’s|ti|es
                ies|pron|someone’s|i|es
                ĉies|pron|everyone’s|ĉi|es
                nenies|pron|no one’s|neni|es
                """
            )
            .associate { it[0] to EoCorrSpec(it[1], it[2], it[3], it[4]) }

    val EO_PRONOUNS: Map<String, Pair<String, String>> =
        mapOf(
            "mi" to ("I" to "1sg"),
            "vi" to ("you (sg./pl.)" to "2"),
            "li" to ("he" to "3sg.m"),
            "ŝi" to ("she" to "3sg.f"),
            "ĝi" to ("it" to "3sg.n"),
            "ni" to ("we" to "1pl"),
            "ili" to ("they" to "3pl"),
            "oni" to ("one / people" to "indef"),
            "si" to ("oneself (refl.)" to "3.refl"),
            "ri" to ("they (sg. neutral)" to "3sg"),
        )

    val EO_PREFIXES: List<EoAffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                mal|opposite|eo:affix:mal_re_ek
                eks|former / ex-|eo:affix:mal_re_ek
                mis|wrongly / mis-|eo:affix:mal_re_ek
                dis|apart / scatter|eo:affix:mal_re_ek
                pra|primordial / great-|eo:affix:mal_re_ek
                kun|together / co-|eo:affix:mal_re_ek
                sen|without / -less|eo:affix:mal_re_ek
                re|again / back|eo:affix:mal_re_ek
                ek|begin / sudden|eo:affix:mal_re_ek
                ge|both sexes|eo:affix:mal_re_ek
                bo|in-law|eo:affix:mal_re_ek
                ne|non- / un-|eo:part:cxu_ne
                en|in / into|eo:prep:core
                el|out of|eo:prep:core
                """
            )
            .map { EoAffixRule(it[0], it[1], it[2]) }

    val EO_SUFFIXES: List<EoAffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                iĝ|become (intr.)|eo:affix:ig_igx
                ig|make / cause (tr.)|eo:affix:ig_igx
                ist|professional / -ist|eo:affix:deriv
                ebl|-able / possible|eo:affix:deriv
                ind|worthy of|eo:affix:deriv
                aĵ|concrete thing|eo:affix:deriv
                ec|-ness / quality|eo:affix:deriv
                ej|place / venue|eo:affix:deriv
                eg|augmentative (huge)|eo:affix:deriv
                et|diminutive (small)|eo:affix:deriv
                ul|person with trait|eo:affix:deriv
                in|female|eo:affix:deriv
                ar|collection / group|eo:affix:deriv
                an|member / inhabitant|eo:affix:deriv
                il|tool / instrument|eo:affix:deriv
                ad|ongoing action|eo:affix:deriv
                em|inclined to|eo:affix:deriv
                op|at a time / group|eo:affix:deriv
                """
            )
            .map { EoAffixRule(it[0], it[1], it[2]) }

    val EO_PARTICIPLES: List<EoParticipleRule> =
        listOf(
            EoParticipleRule("ant", "pres", "act", "active pres. (-ing)"),
            EoParticipleRule("int", "past", "act", "active past (having ~ed)"),
            EoParticipleRule("ont", "fut", "act", "active fut. (about to ~)"),
            EoParticipleRule("at", "pres", "pass", "passive pres. (being ~ed)"),
            EoParticipleRule("it", "past", "pass", "passive past (~ed)"),
            EoParticipleRule("ot", "fut", "pass", "passive fut. (to be ~ed)"),
        )

    val CLOSED_EXACT_EO: Map<String, EoClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                la|det|la|the (invariant)|def=def|eo:det:la
                ĉu|part|ĉu|yes/no Q? · whether|q=yes|eo:part:cxu_ne
                ne|part|ne|no / not|polarity=neg|eo:part:cxu_ne
                jes|intj|jes|yes||eo:part:cxu_ne
                ĉi|part|ĉi|this / here (proximity)|prox=near|eo:part:cxu_ne,eo:corr:tabelvortoj
                en|prep|en|in (+Acc: into)||eo:prep:core
                sur|prep|sur|on (+Acc: onto)||eo:prep:core
                sub|prep|sub|under||eo:prep:core
                al|prep|al|to / toward||eo:prep:core
                de|prep|de|of / from / by||eo:prep:core
                da|prep|da|of (after quantity!)||eo:prep:core
                el|prep|el|out of / from among||eo:prep:core
                kun|prep|kun|with (together)||eo:prep:core
                sen|prep|sen|without||eo:prep:core
                por|prep|por|for / in order to||eo:prep:core
                pro|prep|pro|because of||eo:prep:core
                pri|prep|pri|about / concerning||eo:prep:core
                per|prep|per|by means of / with||eo:prep:core
                post|prep|post|after / behind||eo:prep:core
                antaŭ|prep|antaŭ|before / in front of||eo:prep:core
                apud|prep|apud|next to / beside||eo:prep:core
                ĉe|prep|ĉe|at / at the home of||eo:prep:core
                inter|prep|inter|between / among||eo:prep:core
                kontraŭ|prep|kontraŭ|against / opposite||eo:prep:core
                krom|prep|krom|besides / except||eo:prep:core
                laŭ|prep|laŭ|according to / along||eo:prep:core
                malgraŭ|prep|malgraŭ|despite||eo:prep:core
                super|prep|super|above / over||eo:prep:core
                tra|prep|tra|through||eo:prep:core
                trans|prep|trans|across / beyond||eo:prep:core
                ĝis|prep|ĝis|until / up to / bye!||eo:prep:core
                anstataŭ|prep|anstataŭ|instead of||eo:prep:core
                ekster|prep|ekster|outside||eo:prep:core
                ĉirkaŭ|prep|ĉirkaŭ|around / about||eo:prep:core
                preter|prep|preter|past / beyond||eo:prep:core
                je|prep|je|at / on (wildcard prep.!)||eo:prep:core
                ol|prep|ol|than (comparison)||eo:comp:pli_plej
                kaj|conj|kaj|and||eo:conj:core
                aŭ|conj|aŭ|or||eo:conj:core
                sed|conj|sed|but||eo:conj:core
                nek|conj|nek|neither / nor|polarity=neg|eo:conj:core
                ke|conj_sub|ke|that (subordinator)||eo:conj:core
                ĉar|conj_sub|ĉar|because||eo:conj:core
                se|conj_sub|se|if||eo:conj:core
                kvankam|conj_sub|kvankam|although||eo:conj:core
                dum|conj_sub|dum|while / during||eo:conj:core
                kvazaŭ|conj_sub|kvazaŭ|as if||eo:conj:core
                do|conj|do|so / therefore||eo:conj:core
                nu|intj|nu|well / now then||eo:pos:adv_e
                pli|adv|pli|more (-er)|deg=comp|eo:comp:pli_plej
                plej|adv|plej|most (-est)|deg=sup|eo:comp:pli_plej
                plu|adv|plu|further / still||eo:pos:adv_e
                tre|adv|tre|very||eo:pos:adv_e
                tro|adv|tro|too (much)||eo:pos:adv_e
                nun|adv|nun|now||eo:pos:adv_e
                jam|adv|jam|already||eo:pos:adv_e
                ankoraŭ|adv|ankoraŭ|still / yet||eo:pos:adv_e
                ankaŭ|adv|ankaŭ|also / too||eo:pos:adv_e
                nur|adv|nur|only / just||eo:pos:adv_e
                tuj|adv|tuj|immediately||eo:pos:adv_e
                hodiaŭ|adv|hodiaŭ|today||eo:pos:adv_e
                morgaŭ|adv|morgaŭ|tomorrow||eo:pos:adv_e
                hieraŭ|adv|hieraŭ|yesterday||eo:pos:adv_e
                baldaŭ|adv|baldaŭ|soon||eo:pos:adv_e
                almenaŭ|adv|almenaŭ|at least||eo:pos:adv_e
                preskaŭ|adv|preskaŭ|almost||eo:pos:adv_e
                apenaŭ|adv|apenaŭ|hardly / barely||eo:pos:adv_e
                eĉ|adv|eĉ|even||eo:pos:adv_e
                ja|part|ja|indeed / after all||eo:pos:adv_e
                jen|part|jen|behold / here is||eo:pos:adv_e
                for|adv|for|away||eo:pos:adv_e
                mem|pron|mem|-self (emphatic)||eo:pron:core
                ambaŭ|num|ambaŭ|both||eo:pos:noun_o
                unu|num|unu|one (1)||eo:pos:noun_o
                du|num|du|two (2)||eo:pos:noun_o
                tri|num|tri|three (3)||eo:pos:noun_o
                kvar|num|kvar|four (4)||eo:pos:noun_o
                kvin|num|kvin|five (5)||eo:pos:noun_o
                ses|num|ses|six (6)||eo:pos:noun_o
                sep|num|sep|seven (7)||eo:pos:noun_o
                ok|num|ok|eight (8)||eo:pos:noun_o
                naŭ|num|naŭ|nine (9)||eo:pos:noun_o
                dek|num|dek|ten (10)||eo:pos:noun_o
                cent|num|cent|hundred (100)||eo:pos:noun_o
                mil|num|mil|thousand (1000)||eo:pos:noun_o
                bonvolu|verb|bonvoli|please! (volitive -u)|mood=vol|eo:mood:VOL_U
                """
            )
            .associate {
                it[0] to
                    EoClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    private val X_PAIRS =
        listOf(
            "cx" to "ĉ",
            "gx" to "ĝ",
            "hx" to "ĥ",
            "jx" to "ĵ",
            "sx" to "ŝ",
            "ux" to "ŭ",
        )

    private val DERIV_AFFIX_SET =
        setOf(
            "mal",
            "re",
            "ek",
            "ge",
            "et",
            "eg",
            "ej",
            "ist",
            "ul",
            "ig",
            "iĝ",
            "ebl",
            "ind",
            "aĵ",
            "ec",
        )

    fun xToHatEo(s: String): String {
        var t = s.lowercase(Locale.ROOT).trim()
        for ((x, h) in X_PAIRS) {
            if (x in t) t = t.replace(x, h)
        }
        return t
    }

    fun foldEo(s: String): String = xToHatEo(s)

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val raw = tokens[wi].raw
            val norm = foldEo(raw)
            val p = tokens[wi].primary
            val feats = p?.features.orEmpty()
            addUnaryConstructions(wi, raw, norm, p, feats, out)
            if (norm == "ĉi" && k + 1 < wordIdxs.size) {
                val wj = wordIdxs[k + 1]
                val nextCorr = tokens[wj].primary?.features?.get("correlative").orEmpty()
                if (nextCorr.startsWith("ti")) {
                    val r2 = tokens[wj].raw
                    out +=
                        ClauseBracket(
                            type = "proximity_cxi_eo",
                            shortLabel = "ĉi $r2",
                            label = "Proximity correlative ($raw $r2)",
                            surface = "$raw $r2",
                            explanation =
                                "Particle ĉi shifts demonstrative “$r2” from distant (‘that/there’) to proximate (‘this/here’).",
                            startIdx = wi,
                            endIdx = wj,
                        )
                }
            }
        }
        return out
    }

    private fun addUnaryConstructions(
        wi: Int,
        raw: String,
        norm: String,
        p: UniversalEntry?,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        if (!feats["correlative"].isNullOrEmpty()) {
            out +=
                ClauseBracket(
                    type = "correlative_tabelvorto_eo",
                    shortLabel = "tabelvorto",
                    label = "Esperanto correlative ($raw)",
                    surface = raw,
                    explanation = p?.extraNote.orEmpty().ifEmpty { "Correlative $raw." },
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["case"] == "acc") {
            val isMotion = feats["dir"] == "motion"
            val lbl = if (isMotion) "Directional accusative -n" else "Accusative -n"
            val roleDesc =
                if (isMotion) "motion toward a destination" else "direct object / agreement"
            out +=
                ClauseBracket(
                    type = "accusative_n_eo",
                    shortLabel = "-n acc.",
                    label = "$lbl ($raw)",
                    surface = raw,
                    explanation = "Ending -n on “$raw” marks $roleDesc.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        val morphs = p?.morphemes.orEmpty()
        val hasDeriv = morphs.any { m ->
            (m.role == "prefix" || m.role == "suffix") && m.form.trim('-') in DERIV_AFFIX_SET
        }
        if (hasDeriv) {
            out +=
                ClauseBracket(
                    type = "derivational_affix_eo",
                    shortLabel = "affix build",
                    label = "Transparent Esperanto derivation ($raw)",
                    surface = raw,
                    explanation = morphs.joinToString(" + ") { "${it.form} (${it.gloss})" },
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (norm == "ĉu") {
            out +=
                ClauseBracket(
                    type = "cxu_question_eo",
                    shortLabel = "ĉu question",
                    label = "Yes/no question particle ($raw)",
                    surface = raw,
                    explanation =
                        "Particle ĉu turns a statement into a yes/no question with zero word-order change.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }
}
