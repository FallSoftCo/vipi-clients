package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

internal data class TlClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class TlChatSpec(
    val stdLemma: String,
    val pos: String,
    val shortGloss: String,
    val cardId: String,
    val note: String,
)

internal data class TlSyncopatedSpec(
    val root: String,
    val affix: String,
    val focusTag: String,
    val cardId: String,
)

internal data class TlPrefixRule(
    val prefix: String,
    val pos: String,
    val gloss: String,
    val aspect: String,
    val cardId: String,
)

internal data class TlMorphResult(
    val root: String,
    val pos: String,
    val subpos: String,
    val morphemes: List<MorphemePiece>,
    val cards: List<String>,
    val features: Map<String, String>,
)

/**
 * Tagalog / Filipino (`tl`) Philippine-type voice/focus, root-internal infixes (`-um-`/`-in-`),
 * CV-reduplication, `pang-angkop` linker (`-ng/-g/na`), and Wackernagel enclitic rules.
 */
internal object TlGrammarRules {
    val TOKEN_RE_TL =
        Regex(
            """[A-Za-zÀ-ÿ]++(?:-[A-Za-zÀ-ÿ]++)*+|[0-9]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_TL = Regex("""^[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++$""")
    val PHRASE_PUNCT_RE = Regex("""[.,!?;:()"'“”]++""")

    private val VOWELS_TL: Set<Char> = setOf('a', 'e', 'i', 'o', 'u')
    private val CLUSTERS_TL: List<String> =
        listOf(
            "tr",
            "pr",
            "br",
            "kr",
            "gr",
            "dr",
            "fr",
            "pl",
            "bl",
            "kl",
            "gl",
            "fl",
            "ts",
            "sw",
            "kw",
        )

    val CLOSED_TL: Map<String, TlClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ang|prep|ang|pivot / topic marker (‘the’)|ang_pivot|tl:marker:ang_si
                si|prep|si|personal name pivot marker|ang_person|tl:marker:ang_si
                sina|prep|sina|plural personal pivot (‘X & co.’)|ang_person_pl|tl:marker:ang_si
                ng|prep|ng|genitive / non-pivot doer / indef. obj|ng_gen|tl:marker:ng_ni
                ni|prep|ni|personal genitive / non-pivot doer|ng_person|tl:marker:ng_ni
                nina|prep|nina|plural personal genitive / doer|ng_person_pl|tl:marker:ng_ni
                sa|prep|sa|to / at / in / on / for (oblique)|sa_obl|tl:marker:sa_kay
                kay|prep|kay|to / for / at [person]|sa_person|tl:marker:sa_kay
                kina|prep|kina|to / at [person & family]|sa_person_pl|tl:marker:sa_kay
                nasa|prep|nasa|is located at / in / on|loc_pred|tl:marker:sa_kay
                para|prep|para|for / in order to|ben|tl:marker:sa_kay
                tungkol|prep|tungkol|about / regarding (+ sa)|topic|tl:marker:sa_kay
                hanggang|prep|hanggang|until / up to|term|tl:marker:sa_kay
                mula|prep|mula|from (+ sa)|abl|tl:marker:sa_kay
                kaysa|prep|kaysa|than (comparative)|comp|tl:pos:adj
                ako|pron|ako|I (ANG pivot)|1sg_ang|tl:pron:three_sets
                ko|pron|ako|my / by-me (NG enclitic)|1sg_ng|tl:pron:three_sets
                akin|pron|ako|mine / to-me (SA oblique)|1sg_sa|tl:pron:three_sets
                ikaw|pron|ikaw|you (ANG fronted/standalone)|2sg_ang|tl:pron:three_sets
                ka|pron|ikaw|you (ANG 2nd-pos enclitic)|2sg_ang_clitic|tl:pron:three_sets
                mo|pron|ikaw|your / by-you (NG enclitic)|2sg_ng|tl:pron:three_sets
                iyo|pron|ikaw|yours / to-you (SA oblique)|2sg_sa|tl:pron:three_sets
                siya|pron|siya|he / she (ANG pivot)|3sg_ang|tl:pron:three_sets
                niya|pron|siya|his/her / by-him·her (NG)|3sg_ng|tl:pron:three_sets
                kaniya|pron|siya|his/hers / to-him·her (SA)|3sg_sa|tl:pron:three_sets
                kanya|pron|siya|his/hers / to-him·her (SA)|3sg_sa|tl:pron:three_sets
                kami|pron|kami|we (ANG exclusive!)|1pl_excl_ang|tl:pron:three_sets
                namin|pron|kami|our / by-us (NG exclusive)|1pl_excl_ng|tl:pron:three_sets
                amin|pron|kami|ours / to-us (SA exclusive)|1pl_excl_sa|tl:pron:three_sets
                tayo|pron|tayo|we / let’s (ANG inclusive!)|1pl_incl_ang|tl:pron:three_sets
                natin|pron|tayo|our / by-us (NG inclusive)|1pl_incl_ng|tl:pron:three_sets
                atin|pron|tayo|ours / to-us (SA inclusive)|1pl_incl_sa|tl:pron:three_sets
                kayo|pron|kayo|you pl. / polite sg. (ANG)|2pl_ang|tl:pron:three_sets
                ninyo|pron|kayo|your / by-you pl.·polite (NG)|2pl_ng|tl:pron:three_sets
                nyo|pron|kayo|your / by-you (chat ninyo)|2pl_ng|tl:pron:three_sets
                inyo|pron|kayo|yours / to-you pl.·polite (SA)|2pl_sa|tl:pron:three_sets
                sila|pron|sila|they (ANG pivot)|3pl_ang|tl:pron:three_sets
                nila|pron|sila|their / by-them (NG)|3pl_ng|tl:pron:three_sets
                kanila|pron|sila|theirs / to-them (SA)|3pl_sa|tl:pron:three_sets
                kita|pron|kita|I → you (fused 1sg+2sg!)|1sg_to_2sg|tl:pron:three_sets
                ito|pron|ito|this (near me, ANG)|dem_prox|tl:det:ito_iyan_iyon
                nito|pron|ito|of this / by this (NG)|dem_prox_ng|tl:det:ito_iyan_iyon
                dito|adv|dito|here (near me, SA)|dem_prox_sa|tl:det:ito_iyan_iyon
                rito|adv|dito|here (after vowel)|dem_prox_sa|tl:det:ito_iyan_iyon
                iyan|pron|iyan|that (near you, ANG)|dem_med|tl:det:ito_iyan_iyon
                niyan|pron|iyan|of that (near you, NG)|dem_med_ng|tl:det:ito_iyan_iyon
                diyan|adv|diyan|there (near you, SA)|dem_med_sa|tl:det:ito_iyan_iyon
                iyon|pron|iyon|that over there (ANG)|dem_dist|tl:det:ito_iyan_iyon
                niyon|pron|iyon|of that over there (NG)|dem_dist_ng|tl:det:ito_iyan_iyon
                doon|adv|doon|over there (SA)|dem_dist_sa|tl:det:ito_iyan_iyon
                roon|adv|roon|over there (after vowel)|dem_dist_sa|tl:det:ito_iyan_iyon
                po|part|po|respect/politeness enclitic|polite_clitic|tl:clitic:po_ba
                ho|part|ho|casual-polite respect enclitic|polite_clitic|tl:clitic:po_ba
                opo|part|opo|yes (polite respect)|polite_yes|tl:clitic:po_ba
                ba|part|ba|yes/no question enclitic|q_clitic|tl:clitic:po_ba
                na|adv|na|already / now · linker|enclitic_or_linker|tl:clitic:aspect_attitude
                pa|adv|pa|still / yet / more|enclitic|tl:clitic:aspect_attitude
                lang|adv|lang|just / only (enclitic)|enclitic|tl:clitic:aspect_attitude
                lamang|adv|lamang|only / merely (formal)|enclitic|tl:clitic:aspect_attitude
                naman|part|naman|contrast / gentle turn / please|enclitic|tl:clitic:aspect_attitude
                daw|part|daw|reportedly / they say|evid_clitic|tl:clitic:aspect_attitude
                raw|part|daw|reportedly (after vowel)|evid_clitic|tl:clitic:aspect_attitude
                din|adv|din|also / too|enclitic|tl:clitic:aspect_attitude
                rin|adv|din|also / too (after vowel)|enclitic|tl:clitic:aspect_attitude
                pala|part|pala|oh! / turns out (mirative)|enclitic|tl:clitic:aspect_attitude
                sana|part|sana|hopefully / I wish|opt_clitic|tl:clitic:aspect_attitude
                muna|adv|muna|first / for now|enclitic|tl:clitic:aspect_attitude
                yata|part|yata|maybe / it seems|enclitic|tl:clitic:aspect_attitude
                kaya|part|kaya|perhaps / I wonder / so|enclitic|tl:clitic:aspect_attitude
                man|adv|man|even / too|enclitic|tl:clitic:aspect_attitude
                hindi|part_neg|hindi|not / no|neg|tl:neg:hindi_wala_huwag
                wala|verb|wala|there isn’t / don’t have|neg_exist|tl:neg:hindi_wala_huwag
                huwag|part_neg|huwag|don’t! (prohibitive)|prohib|tl:neg:hindi_wala_huwag
                may|verb|may|there is / have|exist|tl:pred:may_mayroon
                mayroon|verb|mayroon|there is / have (hosts clitics)|exist|tl:pred:may_mayroon
                gusto|aux|gusto|want / like|pseudo_v|tl:modal:pseudo_verbs
                ayaw|aux|ayaw|don’t want / dislike|pseudo_v|tl:modal:pseudo_verbs
                kailangan|aux|kailangan|need / must|pseudo_v|tl:modal:pseudo_verbs
                dapat|aux|dapat|should / ought to|pseudo_v|tl:modal:pseudo_verbs
                puwede|aux|puwede|can / allowed / possible|pseudo_v|tl:modal:pseudo_verbs
                pwede|aux|puwede|can / okay (chat)|pseudo_v|tl:modal:pseudo_verbs
                maaari|aux|maaari|may / can (formal)|pseudo_v|tl:modal:pseudo_verbs
                mga|det|mga|plural noun marker [mangá]|plural|tl:syntax:ay_plural_mga
                lahat|det|lahat|all / everyone|quant|tl:syntax:ay_plural_mga
                ay|part|ay|fronted-topic inversion linker|inversion|tl:syntax:ay_plural_mga
                mas|adv|mas|more / -er (comparative)|comp|tl:pos:adj
                ano|part|ano|what?|interrog|tl:q:interrogatives
                sino|pron|sino|who?|interrog|tl:q:interrogatives
                saan|adv|saan|where? (action/direction)|interrog|tl:q:interrogatives
                nasaan|adv|nasaan|where is [located]?|interrog|tl:q:interrogatives
                kailan|adv|kailan|when?|interrog|tl:q:interrogatives
                bakit|adv|bakit|why?|interrog|tl:q:interrogatives
                paano|adv|paano|how?|interrog|tl:q:interrogatives
                ilan|pron|ilan|how many?|interrog|tl:q:interrogatives
                magkano|adv|magkano|how much (price)?|interrog|tl:q:interrogatives
                at|conj|at|and|coord|tl:conj:nang_kung
                pero|conj|pero|but|coord|tl:conj:nang_kung
                ngunit|conj|ngunit|but / however (formal)|coord|tl:conj:nang_kung
                o|conj|o|or|coord|tl:conj:nang_kung
                dahil|conj_sub|dahil|because|cause|tl:conj:nang_kung
                kasi|conj_sub|kasi|because (conversational)|cause|tl:conj:nang_kung
                kung|conj_sub|kung|if / whether|cond|tl:conj:nang_kung
                kapag|conj_sub|kapag|when / whenever|temp|tl:conj:nang_kung
                nang|conj_sub|nang|when (past) · adverb linker|temp_adv|tl:conj:nang_kung
                noong|conj_sub|nang|when / back in (past)|temp|tl:conj:nang_kung
                pagkatapos|prep|pagkatapos|after (+ ng)|temp|tl:conj:nang_kung
                """
            )
            .associate { it[0] to TlClosedSpec(it[1], it[2], it[3], it[4], it[5]) }

    val ENCLITICS_SET_TL: Set<String> =
        setOf(
            "po",
            "ho",
            "ba",
            "na",
            "pa",
            "lang",
            "lamang",
            "naman",
            "daw",
            "raw",
            "din",
            "rin",
            "pala",
            "sana",
            "muna",
            "yata",
            "kaya",
            "man",
            "kasi",
            "ka",
            "ko",
            "mo",
        )

    val CHAT_COLLOQ_TL: Map<String, TlChatSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                musta|kumusta|intj|how are you? (chat)|tl:q:interrogatives|Clipped chat greeting ‘musta’ = ‘kumusta’.
                kumusta|kumusta|intj|how are you?|tl:q:interrogatives|Warm Filipino greeting (from Spanish ¿cómo está?).
                salamat|salamat|intj|thank you|tl:clitic:po_ba|Everyday Filipino ‘thank you’ (+ po for elders).
                oo|oo|part|yes|tl:clitic:po_ba|Everyday ‘yes’ (polite elder form: ‘opo’).
                grabe|grabe|intj|wow / intense / extreme!|tl:pos:adj|Expressive colloquial intensifier ‘grabe!’.
                charot|charot|intj|just kidding! (slang)|tl:clitic:aspect_attitude|Playful Filipino chat tag ‘charot’ (‘just kidding!’).
                char|charot|intj|jk! (clipped charot)|tl:clitic:aspect_attitude|Clipped ‘charot’ (‘just kidding!’).
                tara|tara|intj|come on, let’s go!|tl:clitic:aspect_attitude|Upbeat Filipino invitation ‘tara!’ (‘let’s go!’).
                sige|sige|intj|okay / go ahead / sure|tl:clitic:aspect_attitude|Everyday green-light ‘sige’ (‘okay / go ahead’).
                meron|mayroon|verb|there is / have (spoken)|tl:pred:may_mayroon|Spoken & chat ‘meron’ = ‘mayroon’.
                di|hindi|part_neg|not / no (clipped hindi)|tl:neg:hindi_wala_huwag|Spoken & chat ‘di’ = ‘hindi’ (‘di ba?’ = right?).
                teka|hintay|intj|wait a sec! (hintay ka)|tl:clitic:aspect_attitude|Fused ‘hintay ka’ (‘wait a moment!’).
                lodi|idolo|noun|idol / legend (binaliktad)|tl:pos:noun|Syllable-reversed slang ‘lodi’ ← ‘idol’.
                petmalu|malupit|adj|awesome / fierce (slang)|tl:pos:adj|Syllable-reversed slang ‘petmalu’ ← ‘malupit’.
                anyare|nangyari|intj|what happened?! (chat)|tl:q:interrogatives|Fused ‘ano ang nangyari?’ (‘what happened?!’).
                chika|chika|noun|chat / gossip / news|tl:pos:noun|Colloquial catch-up talk / news (‘chika’).
                """
            )
            .associate { it[0] to TlChatSpec(it[1], it[2], it[3], it[4], it[5]) }

    val SYNCOPATED_TL: Map<String, TlSyncopatedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                buksan|bukas|-an|loc|tl:voice:an_lf
                binuksan|bukas|-in-…-an|loc_pfv|tl:voice:an_lf
                binubuksan|bukas|-in-+CV-…-an|loc_ipfv|tl:voice:an_lf
                bubuksan|bukas|CV-…-an|loc_cont|tl:voice:an_lf
                bigyan|bigay|-an|loc|tl:voice:an_lf
                binigyan|bigay|-in-…-an|loc_pfv|tl:voice:an_lf
                binibigyan|bigay|-in-+CV-…-an|loc_ipfv|tl:voice:an_lf
                bibigyan|bigay|CV-…-an|loc_cont|tl:voice:an_lf
                binigay|bigay|-in-|pat_pfv|tl:voice:in_pf
                dalhin|dala|-hin|pat|tl:voice:in_pf
                dinala|dala|-in-|pat_pfv|tl:voice:in_pf
                dinadala|dala|-in-+CV-|pat_ipfv|tl:voice:in_pf
                dadalhin|dala|CV-…-hin|pat_cont|tl:voice:in_pf
                kunin|kuha|-nin|pat|tl:voice:in_pf
                kinuha|kuha|-in-|pat_pfv|tl:voice:in_pf
                kinukuha|kuha|-in-+CV-|pat_ipfv|tl:voice:in_pf
                kukunin|kuha|CV-…-nin|pat_cont|tl:voice:in_pf
                gawin|gawa|-in|pat|tl:voice:in_pf
                ginawa|gawa|-in-|pat_pfv|tl:voice:in_pf
                ginagawa|gawa|-in-+CV-|pat_ipfv|tl:voice:in_pf
                gagawin|gawa|CV-…-in|pat_cont|tl:voice:in_pf
                """
            )
            .associate { it[0] to TlSyncopatedSpec(it[1], it[2], it[3], it[4]) }

    val CORE_ROOTS_TL: Set<String> =
        setOf(
            "kain",
            "inom",
            "basa",
            "sulat",
            "luto",
            "bili",
            "bigay",
            "tulong",
            "bukas",
            "punta",
            "dating",
            "gising",
            "tulog",
            "kita",
            "gawa",
            "kuha",
            "dala",
            "tawag",
            "usap",
            "kausap",
            "hintay",
            "tanong",
            "sagot",
            "alis",
            "ayos",
            "alala",
            "ingat",
            "salita",
            "aral",
            "turo",
            "lagay",
            "tira",
            "yari",
            "ganda",
            "buti",
            "sarap",
            "bait",
            "tamis",
            "lamig",
            "init",
            "saya",
            "bago",
            "mahal",
            "mura",
            "laki",
            "liit",
            "bilis",
            "dali",
            "hirap",
        )

    val POS_FALLBACK_CARDS_TL: Map<String, String> =
        mapOf(
            "prep" to "tl:marker:sa_kay",
            "pron" to "tl:pron:three_sets",
            "part_neg" to "tl:neg:hindi_wala_huwag",
            "part" to "tl:clitic:aspect_attitude",
            "aux" to "tl:modal:pseudo_verbs",
            "det" to "tl:syntax:ay_plural_mga",
            "conj" to "tl:conj:nang_kung",
            "conj_sub" to "tl:conj:nang_kung",
            "adj" to "tl:pos:adj",
            "adv" to "tl:pos:adv_num",
            "num" to "tl:pos:adv_num",
            "intj" to "tl:clitic:po_ba",
            "verb" to "tl:voice:um",
            "propn" to "tl:pos:noun",
            "noun" to "tl:pos:noun",
        )

    private val TRUE_NG_ROOTS_TL: Set<String> =
        setOf(
            "tulong",
            "dating",
            "gising",
            "tanong",
            "saging",
            "bilang",
            "gulang",
            "tapang",
            "kinang",
            "kulang",
            "utang",
            "parang",
            "lamang",
            "lang",
            "hanggang",
            "tungkol",
            "mangingisda",
            "pulong",
            "payong",
            "salubong",
            "bulong",
            "kulong",
        )
    private val SKIP_I_ROOTS: Set<String> = setOf("kaw", "to", "yan", "yon", "ba", "sa", "lan")
    private val PROTECTED_MANA_WORDS: Set<String> =
        setOf(
            "manila",
            "maynila",
            "manok",
            "mata",
            "mahal",
            "mali",
            "mana",
            "nanay",
            "nayon",
            "ngayon",
            "namin",
            "natin",
            "niya",
            "nila",
            "nito",
        )
    private val MA_VERB_ROOTS: Set<String> =
        setOf("tulog", "kita", "kinig", "ligo", "kuha", "gawa", "tapos")
    private val NON_CV_NOUNS_TL: Set<String> =
        setOf(
            "babae",
            "lalaki",
            "totoo",
            "bibig",
            "nanay",
            "tatay",
            "mamaya",
            "lolo",
            "lola",
            "tito",
            "tita",
        )
    private val CASE_MARKERS_TL: Set<String> =
        setOf("ang", "si", "sina", "ng", "ni", "nina", "sa", "kay", "kina")
    private val POLITE_MARKERS_TL: Set<String> = setOf("po", "ho", "opo")

    private val PREFIX_RULES_TL: List<TlPrefixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                pinakama|adj|superlative (‘most ~’)|super|tl:pos:adj
                pinaka|adj|superlative (‘most ~’)|super|tl:pos:adj
                napaka|adj|intensive (‘so very ~!’)|intens|tl:pos:adj
                nakapag|verb|abilitative AF completed|completed|tl:voice:ma_na
                makapag|verb|abilitative AF inf/will|infinitive|tl:voice:ma_na
                naka|verb|abilitative/stative completed|completed|tl:voice:ma_na
                maka|verb|abilitative AF inf/will|infinitive|tl:voice:ma_na
                nag-|verb|actor focus completed|completed|tl:voice:mag_nag
                mag-|verb|actor focus infinitive|infinitive|tl:voice:mag_nag
                nag|verb|actor focus|completed|tl:voice:mag_nag
                mag|verb|actor focus|infinitive|tl:voice:mag_nag
                pag|noun|verbal noun / gerund|gerund|tl:adj:ma_pag
                na|verb|potentive/stative started|completed|tl:voice:ma_na
                ma||ma- stative adj / verb|infinitive|tl:adj:ma_pag
                """
            )
            .map { TlPrefixRule(it[0], it[1], it[2], it[3], it[4]) }

    private val SUFFIX_RULES_TL: List<Triple<String, String, String>> =
        listOf(
            Triple("hin", "patient", "tl:voice:in_pf"),
            Triple("han", "locative", "tl:voice:an_lf"),
            Triple("in", "patient", "tl:voice:in_pf"),
            Triple("an", "locative", "tl:voice:an_lf"),
        )

    fun normTl(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFC)

    fun foldTl(s: String): String {
        val t = normTl(s).lowercase(Locale.ROOT)
        if (t == "ñ") return "ñ"
        return V2GrammarPackEngine.collapseWhitespace(V2GrammarPackEngine.stripNonSpacingMarks(t))
    }

    private fun rootVariantsTl(cand: String, hasRoot: (String) -> Boolean): String? {
        if (cand.length < 3) return null
        if (hasRoot(cand)) return cand
        val idxU = cand.lastIndexOf('u')
        if (idxU >= 1) {
            val vO = cand.substring(0, idxU) + "o" + cand.substring(idxU + 1)
            if (hasRoot(vO)) return vO
        }
        if (cand.startsWith("r")) {
            val vD0 = "d" + cand.substring(1)
            if (hasRoot(vD0)) return vD0
        }
        if (cand.endsWith("r")) {
            val vDe = cand.dropLast(1) + "d"
            if (hasRoot(vDe)) return vDe
        }
        return null
    }

    private fun splitOnsetTl(s: String): Pair<String, String> {
        for (cl in CLUSTERS_TL) {
            if (s.startsWith(cl) && s.length > cl.length && s[cl.length] in VOWELS_TL) {
                return cl to s.substring(cl.length)
            }
        }
        if (s.length > 1 && s[0] !in VOWELS_TL && s[1] in VOWELS_TL) {
            return s.substring(0, 1) to s.substring(1)
        }
        return "" to s
    }

    private fun stripCvRedupTl(s: String, hasRoot: (String) -> Boolean): Pair<String, String>? {
        if (s.length < 4) return null
        if (s[0] in VOWELS_TL && s[0] == s[1]) {
            rootVariantsTl(s.substring(1), hasRoot)?.let {
                return s.substring(0, 1) to it
            }
        }
        if (s.length >= 5 && s[0] !in VOWELS_TL && s[1] in VOWELS_TL) {
            val cv = s.substring(0, 2)
            val after = s.substring(2)
            val (aOn, aVr) = splitOnsetTl(after)
            if (
                aOn.isNotEmpty() &&
                    aVr.isNotEmpty() &&
                    (aOn[0] == cv[0] || (cv[0] == 'd' && aOn[0] == 'r')) &&
                    aVr[0] == cv[1]
            ) {
                val probe = if (cv[0] == 'd' && aOn[0] == 'r') "d" + after.substring(1) else after
                rootVariantsTl(probe, hasRoot)?.let {
                    return cv to it
                }
            }
        }
        return null
    }

    fun analyzeTagalogMorphology(
        norm: String,
        hasRoot: (String) -> Boolean,
        allowLinker: Boolean = true,
    ): TlMorphResult? {
        if (norm.length < 3 || norm in CLOSED_TL) return null
        if (
            allowLinker &&
                norm.endsWith("ng") &&
                norm.length >= 5 &&
                norm.dropLast(2) !in CLOSED_TL &&
                !hasRoot(norm.dropLast(2)) &&
                !hasRoot(norm.dropLast(1))
        ) {
            analyzeTagalogMorphology(norm, hasRoot, allowLinker = false)?.let {
                return it
            }
        }

        val (w, linkerMorph, linkerCards) = peelLinkerTl(norm, hasRoot, allowLinker)
        if (linkerMorph.isNotEmpty() && (w in CLOSED_TL || hasRoot(w))) {
            return resolveLinkedHostTl(w, hasRoot, linkerMorph, linkerCards)
        }

        SYNCOPATED_TL[w]?.let { s ->
            return TlMorphResult(
                root = s.root,
                pos = "verb",
                subpos = s.focusTag,
                morphemes =
                    listOf(
                        MorphemePiece(s.affix, s.focusTag, "affix"),
                        MorphemePiece(s.root, s.root, "root"),
                    ) + linkerMorph,
                cards = listOf(s.cardId) + linkerCards,
                features = mapOf("focus_aspect" to s.focusTag),
            )
        }

        return peelConveyanceITl(w, hasRoot, linkerMorph, linkerCards)
            ?: peelInfixesTl(w, hasRoot, linkerMorph, linkerCards)
            ?: peelPrefixesTl(w, hasRoot, linkerMorph, linkerCards)
            ?: peelSuffixesAndCvTl(w, hasRoot, linkerMorph, linkerCards)
    }

    private fun peelLinkerTl(
        norm: String,
        hasRoot: (String) -> Boolean,
        allowLinker: Boolean,
    ): Triple<String, List<MorphemePiece>, List<String>> {
        if (!allowLinker || !norm.endsWith("ng") || norm.length < 4 || norm in TRUE_NG_ROOTS_TL) {
            return Triple(norm, emptyList(), emptyList())
        }
        if (norm[norm.length - 3] in VOWELS_TL) {
            val candV = norm.dropLast(2)
            if (
                candV in CLOSED_TL ||
                    hasRoot(candV) ||
                    analyzeTagalogMorphology(candV, hasRoot, allowLinker = false) != null
            ) {
                return Triple(
                    candV,
                    listOf(MorphemePiece("-ng", "linker (pang-angkop)", "clitic")),
                    listOf("tl:syntax:linker"),
                )
            }
        }
        if (!hasRoot(norm)) {
            val candN = norm.dropLast(1)
            if (candN in CLOSED_TL || hasRoot(candN)) {
                return Triple(
                    candN,
                    listOf(MorphemePiece("-g", "linker after -n", "clitic")),
                    listOf("tl:syntax:linker"),
                )
            }
        }
        return Triple(norm, emptyList(), emptyList())
    }

    private fun resolveLinkedHostTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult {
        CLOSED_TL[w]?.let { cl ->
            return TlMorphResult(
                root = cl.lemma,
                pos = cl.pos,
                subpos = "${cl.subpos}+linker",
                morphemes = listOf(MorphemePiece(w, cl.shortGloss, cl.pos)) + linkerMorph,
                cards = listOf(cl.cardId) + linkerCards,
                features = mapOf("linker" to "ng"),
            )
        }
        analyzeTagalogMorphology(w, hasRoot)?.let { inner ->
            val mergedCards = inner.cards + linkerCards.filter { it !in inner.cards }
            return inner.copy(
                morphemes = inner.morphemes + linkerMorph,
                cards = mergedCards,
                features = inner.features + ("linker" to "ng"),
            )
        }
        return TlMorphResult(
            root = w,
            pos = "",
            subpos = "linked",
            morphemes = listOf(MorphemePiece(w, w, "root")) + linkerMorph,
            cards = linkerCards,
            features = mapOf("linker" to "ng"),
        )
    }

    private fun peelConveyanceITl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        if (!w.startsWith("i") || w.length < 5) return null
        val restI = w.substring(1)
        val (onsetI, vrestI) = splitOnsetTl(restI)
        if (onsetI.isNotEmpty() && vrestI.startsWith("in") && vrestI.length >= 4) {
            val afterIn = onsetI + vrestI.substring(2)
            stripCvRedupTl(afterIn, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("i-", "conveyance/benefactive focus", "prefix"),
                        MorphemePiece("-in-", "started", "infix"),
                        MorphemePiece("$cv-", "CV-redup (ongoing)", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "bf_ongoing",
                    m,
                    listOf("tl:voice:i_bf") + linkerCards,
                    mapOf("focus" to "benefactive_theme", "aspect" to "ongoing"),
                )
            }
            rootVariantsTl(afterIn, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece("i-", "conveyance/benefactive focus", "prefix"),
                        MorphemePiece("-in-", "completed", "infix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "bf_completed",
                    m,
                    listOf("tl:voice:i_bf") + linkerCards,
                    mapOf("focus" to "benefactive_theme", "aspect" to "completed"),
                )
            }
        }
        if (w.startsWith("ini") && w.length >= 6) {
            val afterIni = w.substring(3)
            stripCvRedupTl(afterIni, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("ini-", "i- + ni-", "prefix"),
                        MorphemePiece("$cv-", "CV-redup", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "bf_ongoing",
                    m,
                    listOf("tl:voice:i_bf") + linkerCards,
                    mapOf("focus" to "benefactive_theme", "aspect" to "ongoing"),
                )
            }
            rootVariantsTl(afterIni, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece("ini-", "i- + ni- (completed)", "prefix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "bf_completed",
                    m,
                    listOf("tl:voice:i_bf") + linkerCards,
                    mapOf("focus" to "benefactive_theme", "aspect" to "completed"),
                )
            }
        }
        stripCvRedupTl(restI, hasRoot)?.let { (cv, rt) ->
            val m =
                listOf(
                    MorphemePiece("i-", "conveyance/benefactive", "prefix"),
                    MorphemePiece("$cv-", "CV-redup (will)", "redup"),
                    MorphemePiece(rt, rt, "root"),
                ) + linkerMorph
            return TlMorphResult(
                rt,
                "verb",
                "bf_contemplated",
                m,
                listOf("tl:voice:i_bf") + linkerCards,
                mapOf("focus" to "benefactive_theme", "aspect" to "contemplated"),
            )
        }
        if (restI.isNotEmpty() && !hasRoot(w)) {
            rootVariantsTl(restI, hasRoot)?.let { rt ->
                if (rt !in SKIP_I_ROOTS) {
                    val m =
                        listOf(
                            MorphemePiece("i-", "conveyance/benefactive", "prefix"),
                            MorphemePiece(rt, rt, "root"),
                        ) + linkerMorph
                    return TlMorphResult(
                        rt,
                        "verb",
                        "bf_infinitive",
                        m,
                        listOf("tl:voice:i_bf") + linkerCards,
                        mapOf("focus" to "benefactive_theme", "aspect" to "infinitive"),
                    )
                }
            }
        }
        return null
    }

    private fun peelInfixesTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        val (onset, vrest) = splitOnsetTl(w)
        if (
            onset.isNotEmpty() &&
                (vrest.startsWith("um") || vrest.startsWith("in")) &&
                vrest.length >= 4 &&
                vrest[2] in VOWELS_TL
        ) {
            val inf = vrest.substring(0, 2)
            val rejoined = onset + vrest.substring(2)
            peelConsonantInfixTl(onset, inf, rejoined, hasRoot, linkerMorph, linkerCards)?.let {
                return it
            }
        }
        return peelVowelAndNiInfixTl(w, hasRoot, linkerMorph, linkerCards)
    }

    private fun peelConsonantInfixTl(
        onset: String,
        inf: String,
        rejoined: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        if (inf == "um") {
            stripCvRedupTl(rejoined, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece(onset, "root onset", "onset"),
                        MorphemePiece("-um-", "actor-focus infix", "infix"),
                        MorphemePiece("$cv-", "CV-redup (ongoing)", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "af_ongoing",
                    m,
                    listOf("tl:voice:um") + linkerCards,
                    mapOf(
                        "focus" to "actor",
                        "aspect" to "ongoing",
                        "infix" to "-um-",
                        "redup" to "CV",
                    ),
                )
            }
            rootVariantsTl(rejoined, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece(onset, "root onset", "onset"),
                        MorphemePiece("-um-", "actor-focus infix", "infix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "af_completed",
                    m,
                    listOf("tl:voice:um") + linkerCards,
                    mapOf("focus" to "actor", "aspect" to "completed", "infix" to "-um-"),
                )
            }
            return null
        }

        val anTrials = mutableListOf(rejoined to "")
        if (rejoined.endsWith("han") && rejoined.length >= 6) {
            anTrials.add(0, rejoined.dropLast(3) to "-han")
        }
        if (rejoined.endsWith("an") && rejoined.length >= 5) {
            anTrials.add(0, rejoined.dropLast(2) to "-an")
        }
        for ((coreS, anSuf) in anTrials) {
            if (coreS.isEmpty()) continue
            val vcid = if (anSuf.isNotEmpty()) "tl:voice:an_lf" else "tl:voice:in_pf"
            val foc = if (anSuf.isNotEmpty()) "locative" else "patient"
            val anM =
                if (anSuf.isNotEmpty())
                    listOf(MorphemePiece(anSuf, "locative/recipient focus", "suffix"))
                else emptyList()
            stripCvRedupTl(coreS, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece(onset, "root onset", "onset"),
                        MorphemePiece("-in-", "$foc-focus infix", "infix"),
                        MorphemePiece("$cv-", "CV-redup (ongoing)", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + anM + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "${foc.take(3)}_ongoing",
                    m,
                    listOf(vcid) + linkerCards,
                    mapOf(
                        "focus" to foc,
                        "aspect" to "ongoing",
                        "infix" to "-in-",
                        "redup" to "CV",
                    ),
                )
            }
            rootVariantsTl(coreS, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece(onset, "root onset", "onset"),
                        MorphemePiece("-in-", "$foc-focus infix", "infix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + anM + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "${foc.take(3)}_completed",
                    m,
                    listOf(vcid) + linkerCards,
                    mapOf("focus" to foc, "aspect" to "completed", "infix" to "-in-"),
                )
            }
        }
        return null
    }

    private fun peelVowelAndNiInfixTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        if (w.startsWith("um") && w.length >= 5 && w[2] in VOWELS_TL) {
            val restU = w.substring(2)
            stripCvRedupTl(restU, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("um-", "actor focus", "prefix"),
                        MorphemePiece("$cv-", "CV-redup", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "af_ongoing",
                    m,
                    listOf("tl:voice:um") + linkerCards,
                    mapOf("focus" to "actor", "aspect" to "ongoing"),
                )
            }
            rootVariantsTl(restU, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece("um-", "actor focus", "prefix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "af_completed",
                    m,
                    listOf("tl:voice:um") + linkerCards,
                    mapOf("focus" to "actor", "aspect" to "completed"),
                )
            }
        }
        peelNiMetathesisTl(w, hasRoot, linkerMorph, linkerCards)?.let {
            return it
        }
        if (w.startsWith("in") && w.length >= 5 && w[2] in VOWELS_TL && !hasRoot(w)) {
            val restIn = w.substring(2)
            stripCvRedupTl(restIn, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("in-", "patient focus", "prefix"),
                        MorphemePiece("$cv-", "CV-redup", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "pf_ongoing",
                    m,
                    listOf("tl:voice:in_pf") + linkerCards,
                    mapOf("focus" to "patient", "aspect" to "ongoing"),
                )
            }
            rootVariantsTl(restIn, hasRoot)?.let { rt ->
                val m =
                    listOf(
                        MorphemePiece("in-", "patient focus", "prefix"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "pf_completed",
                    m,
                    listOf("tl:voice:in_pf") + linkerCards,
                    mapOf("focus" to "patient", "aspect" to "completed"),
                )
            }
        }
        return null
    }

    private fun peelNiMetathesisTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        if (!w.startsWith("ni") || w.length < 5 || w[2] !in "lwyh") return null
        val restNi = w.substring(2)
        val hasAn = restNi.endsWith("an") && !hasRoot(restNi)
        val coreNi = if (hasAn) restNi.dropLast(2) else restNi
        val vcid = if (hasAn) "tl:voice:an_lf" else "tl:voice:in_pf"
        val foc = if (hasAn) "locative" else "patient"
        val anM =
            if (hasAn) listOf(MorphemePiece("-an", "locative focus", "suffix")) else emptyList()
        stripCvRedupTl(coreNi, hasRoot)?.let { (cv, rt) ->
            val m =
                listOf(
                    MorphemePiece("ni-", "-in- metathesis", "prefix"),
                    MorphemePiece("$cv-", "CV-redup", "redup"),
                    MorphemePiece(rt, rt, "root"),
                ) + anM + linkerMorph
            return TlMorphResult(
                rt,
                "verb",
                "pf_ongoing",
                m,
                listOf(vcid) + linkerCards,
                mapOf("focus" to foc, "aspect" to "ongoing"),
            )
        }
        return rootVariantsTl(coreNi, hasRoot)?.let { rt ->
            val m =
                listOf(
                    MorphemePiece("ni-", "-in- metathesis", "prefix"),
                    MorphemePiece(rt, rt, "root"),
                ) + anM + linkerMorph
            TlMorphResult(
                rt,
                "verb",
                "pf_completed",
                m,
                listOf(vcid) + linkerCards,
                mapOf("focus" to foc, "aspect" to "completed"),
            )
        }
    }

    private val PREFIX_ALWAYS_STRIP_TL =
        setOf(
            "nag",
            "mag",
            "nag-",
            "mag-",
            "naka",
            "maka",
            "na",
            "ma",
            "pinaka",
            "pinakama",
            "napaka",
        )

    private fun peelPrefixesTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        if (w == "pagkain") return null
        for (rule in PREFIX_RULES_TL) {
            if (!w.startsWith(rule.prefix) || w.length <= rule.prefix.length + 2) continue
            matchPrefixRuleTl(w, rule, hasRoot, linkerMorph, linkerCards)?.let {
                return it
            }
        }
        return null
    }

    private fun matchPrefixRuleTl(
        w: String,
        rule: TlPrefixRule,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        val pref = rule.prefix
        val body = w.substring(pref.length).trimStart('-')
        val cleanPref = pref.trimEnd('-')
        stripCvRedupTl(body, hasRoot)?.let { (cv, rt) ->
            val realAsp =
                when {
                    pref.startsWith("n") -> "ongoing"
                    pref.startsWith("m") -> "contemplated"
                    else -> rule.aspect
                }
            val posOut = rule.pos.ifEmpty { if (pref == "ma" || pref == "na") "verb" else "adj" }
            val cidOut = if (pref == "ma" && posOut == "verb") "tl:voice:ma_na" else rule.cardId
            val m =
                listOf(
                    MorphemePiece("$cleanPref-", rule.gloss, "prefix"),
                    MorphemePiece("$cv-", "CV-redup ($realAsp)", "redup"),
                    MorphemePiece(rt, rt, "root"),
                ) + linkerMorph
            return TlMorphResult(
                rt,
                posOut,
                "${cleanPref}_$realAsp",
                m,
                listOf(cidOut) + linkerCards,
                mapOf("prefix" to cleanPref, "aspect" to realAsp, "redup" to "CV"),
            )
        }
        if (hasRoot(w) && pref !in PREFIX_ALWAYS_STRIP_TL) return null
        if ((pref == "ma" || pref == "na") && w in PROTECTED_MANA_WORDS) return null
        return rootVariantsTl(body, hasRoot)?.let { rt ->
            val posOut =
                if (pref == "ma") (if (rt in MA_VERB_ROOTS) "verb" else "adj") else rule.pos
            val cidOut =
                if (pref == "ma") (if (posOut == "verb") "tl:voice:ma_na" else "tl:adj:ma_pag")
                else rule.cardId
            val m =
                listOf(
                    MorphemePiece("$cleanPref-", rule.gloss, "prefix"),
                    MorphemePiece(rt, rt, "root"),
                ) + linkerMorph
            TlMorphResult(
                rt,
                posOut,
                "${cleanPref}_${rule.aspect}",
                m,
                listOf(cidOut) + linkerCards,
                mapOf("prefix" to cleanPref, "aspect" to rule.aspect),
            )
        }
    }

    private fun peelSuffixesAndCvTl(
        w: String,
        hasRoot: (String) -> Boolean,
        linkerMorph: List<MorphemePiece>,
        linkerCards: List<String>,
    ): TlMorphResult? {
        for ((suf, foc, vcid) in SUFFIX_RULES_TL) {
            if (!w.endsWith(suf) || w.length < suf.length + 3) continue
            val stem = w.dropLast(suf.length)
            stripCvRedupTl(stem, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("$cv-", "CV-redup (will)", "redup"),
                        MorphemePiece(rt, rt, "root"),
                        MorphemePiece("-$suf", "$foc focus", "suffix"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "${foc.take(3)}_contemplated",
                    m,
                    listOf(vcid) + linkerCards,
                    mapOf("focus" to foc, "aspect" to "contemplated", "redup" to "CV"),
                )
            }
            if (!hasRoot(w)) {
                rootVariantsTl(stem, hasRoot)?.let { rt ->
                    val m =
                        listOf(
                            MorphemePiece(rt, rt, "root"),
                            MorphemePiece("-$suf", "$foc focus", "suffix"),
                        ) + linkerMorph
                    return TlMorphResult(
                        rt,
                        "verb",
                        "${foc.take(3)}_infinitive",
                        m,
                        listOf(vcid) + linkerCards,
                        mapOf("focus" to foc, "aspect" to "infinitive"),
                    )
                }
            }
        }
        if (w !in NON_CV_NOUNS_TL) {
            stripCvRedupTl(w, hasRoot)?.let { (cv, rt) ->
                val m =
                    listOf(
                        MorphemePiece("$cv-", "CV-redup (contemplated ‘will’)", "redup"),
                        MorphemePiece(rt, rt, "root"),
                    ) + linkerMorph
                return TlMorphResult(
                    rt,
                    "verb",
                    "af_contemplated",
                    m,
                    listOf("tl:voice:um") + linkerCards,
                    mapOf("focus" to "actor", "aspect" to "contemplated", "redup" to "CV"),
                )
            }
        }
        return null
    }

    fun detectConstructionsTl(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        val norms = wToks.map { foldTl(it.raw) }
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary
            val feats = p?.features.orEmpty()
            val sn = norms[i]
            val lem = p?.lemma.orEmpty()
            val inf = feats["infix"]
            if (inf == "-um-" || inf == "-in-") {
                out +=
                    ClauseBracket(
                        type = "infix_verb",
                        shortLabel = inf,
                        label = "Root-internal infix $inf (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation =
                            "Infix $inf slots after the opening consonant of root ‘$lem’ (${feats["focus"]} focus, ${feats["aspect"]}).",
                    )
            }
            if (feats["redup"] == "CV") {
                val asp = feats["aspect"] ?: "imperfective/contemplated"
                out +=
                    ClauseBracket(
                        type = "cv_reduplication",
                        shortLabel = "CV-redup",
                        label = "CV-reduplication aspect (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation =
                            "First-syllable CV-reduplication marks $asp aspect on ‘$lem’.",
                    )
            }
            if (feats["linker"] != null && i + 1 < wToks.size) {
                val nxtRaw = wToks[i + 1].raw
                out +=
                    ClauseBracket(
                        type = "linker_phrase",
                        shortLabel = "-ng/na",
                        label = "Pang-angkop linker phrase (${t.raw} $nxtRaw)",
                        surface = "${t.raw} $nxtRaw",
                        explanation =
                            "Tagalog links modifiers, numbers, and clauses to nouns via -ng / -g / na.",
                    )
            }
            if (sn in CASE_MARKERS_TL && i + 1 < wToks.size) {
                val cl = CLOSED_TL[sn]
                val roleKind = cl?.subpos?.substringBefore('_').orEmpty()
                val nxtRaw = wToks[i + 1].raw
                out +=
                    ClauseBracket(
                        type = "case_marker_$roleKind",
                        shortLabel = sn,
                        label = "Tagalog role marker ‘$sn’ (${t.raw} $nxtRaw)",
                        surface = "${t.raw} $nxtRaw",
                        explanation =
                            "Marker ‘$sn’ introduces ‘$nxtRaw’ (${cl?.shortGloss.orEmpty()}).",
                    )
            }
            if (sn in POLITE_MARKERS_TL) {
                out +=
                    ClauseBracket(
                        type = "politeness_po",
                        shortLabel = sn,
                        label = "Second-position Filipino respect marker ‘$sn’",
                        surface = t.raw,
                        explanation =
                            "Signals courteous respect toward elders, parents, teachers, or strangers.",
                    )
            }
        }
        if (wToks.size >= 3) {
            val clRun = mutableListOf<String>()
            var j = 1
            while (j < wToks.size && norms[j] in ENCLITICS_SET_TL) {
                clRun += wToks[j].raw
                j += 1
            }
            if (clRun.size >= 2) {
                val joined = clRun.joinToString(" ")
                out +=
                    ClauseBracket(
                        type = "second_position_enclitic_cluster",
                        shortLabel = "2nd-pos clitics",
                        label = "Wackernagel second-position enclitic cluster ($joined)",
                        surface = "${wToks[0].raw} $joined",
                        explanation =
                            "Tagalog stacks monosyllabic pronouns, po, ba, and aspect/attitude particles immediately after the first word.",
                    )
            }
        }
        return out
    }
}
