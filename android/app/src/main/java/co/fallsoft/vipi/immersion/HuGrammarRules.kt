package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class HuCaseRule(
    val suffix: String,
    val code: String,
    val gloss: String,
    val cardId: String,
)

internal data class HuPossRule(val suffix: String, val gloss: String, val cardId: String)

internal data class HuVerbEndingRule(
    val suffix: String,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class HuClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val cardId: String,
)

internal data class HuAssimHit(
    val stem: String,
    val surfSuf: String,
    val gloss: String,
    val cardId: String,
)

internal data class HuFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object HuGrammarRules {
    val TOKEN_RE_HU =
        Regex(
            """[A-Za-zÁÉÍÓÖŐÚÜŰáéíóöőúüű]++(?:-[A-Za-zÁÉÍÓÖŐÚÜŰáéíóöőúüű]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]++$""")

    val HU_BACK_V: Set<Char> = setOf('a', 'á', 'o', 'ó', 'u', 'ú')
    val HU_FRONT_UNROUND_V: Set<Char> = setOf('e', 'é', 'i', 'í')
    val HU_FRONT_ROUND_V: Set<Char> = setOf('ö', 'ő', 'ü', 'ű')
    val HU_VOWELS: Set<Char> = HU_BACK_V + HU_FRONT_UNROUND_V + HU_FRONT_ROUND_V
    private val HU_SHORTEN_END: Map<Char, Char> = mapOf('á' to 'a', 'é' to 'e')
    private val HU_LENGTHEN_V: Map<Char, Char> =
        mapOf('a' to 'á', 'e' to 'é', 'i' to 'í', 'u' to 'ú', 'o' to 'ó')
    private val HU_BACK_I_MONOSYLLABLES: Set<String> =
        setOf("híd", "víz", "cél", "nyíl", "íj", "sí", "zsír", "kín", "díj", "férfi", "fiú")
    private val HARMONY_INVARIANT_SUFS: Set<String> = setOf("ig", "kor", "ként", "ért")

    val HU_COVERBS: List<String> =
        listOf(
            "vissza",
            "össze",
            "hozzá",
            "körül",
            "külön",
            "tovább",
            "szét",
            "meg",
            "fel",
            "föl",
            "oda",
            "ide",
            "bele",
            "neki",
            "hátra",
            "előre",
            "újra",
            "el",
            "ki",
            "be",
            "le",
            "át",
            "rá",
        )
    val HU_COVERB_SET: Set<String> = HU_COVERBS.toSet()

    private val HU_DIGRAPH_ASSIM: List<Pair<String, String>> =
        listOf(
            "ssz" to "sz",
            "ggy" to "gy",
            "nny" to "ny",
            "tty" to "ty",
            "ccs" to "cs",
            "zzs" to "zs",
            "ddz" to "dz",
        )

    val HU_CASE_SUFS: List<HuCaseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ban|ine|in / inside|hu:c:ine_ill_ela
                ben|ine|in / inside|hu:c:ine_ill_ela
                ból|ela|out of / from|hu:c:ine_ill_ela
                ből|ela|out of / from|hu:c:ine_ill_ela
                ba|ill|into|hu:c:ine_ill_ela
                be|ill|into|hu:c:ine_ill_ela
                ról|del|off / about|hu:c:sup_sub_del
                ről|del|off / about|hu:c:sup_sub_del
                ra|sub|onto / for|hu:c:sup_sub_del
                re|sub|onto / for|hu:c:sup_sub_del
                on|sup|on / in (HU)|hu:c:sup_sub_del
                en|sup|on / in (HU)|hu:c:sup_sub_del
                ön|sup|on / in (HU)|hu:c:sup_sub_del
                nál|ade|at / by / than|hu:c:ade_all_abl
                nél|ade|at / by / than|hu:c:ade_all_abl
                hoz|all|to (proximity)|hu:c:ade_all_abl
                hez|all|to (proximity)|hu:c:ade_all_abl
                höz|all|to (proximity)|hu:c:ade_all_abl
                tól|abl|from|hu:c:ade_all_abl
                től|abl|from|hu:c:ade_all_abl
                nak|dat|to / for / ’s|hu:c:dat_gen
                nek|dat|to / for / ’s|hu:c:dat_gen
                val|ins|with / by|hu:c:ins_tra
                vel|ins|with / by|hu:c:ins_tra
                vá|tra|turning into|hu:c:ins_tra
                vé|tra|turning into|hu:c:ins_tra
                ként|for|as / in role of|hu:c:ter_cau_ess_for
                ért|cau|for (cause/goal)|hu:c:ter_cau_ess_for
                kor|tem|at [time]|hu:c:ter_cau_ess_for
                ig|ter|until / up to|hu:c:ter_cau_ess_for
                ul|ess|in [language] / as|hu:c:ter_cau_ess_for
                ül|ess|in [language] / as|hu:c:ter_cau_ess_for
                ot|acc|direct obj.|hu:c:nom_acc
                et|acc|direct obj.|hu:c:nom_acc
                öt|acc|direct obj.|hu:c:nom_acc
                at|acc|direct obj.|hu:c:nom_acc
                t|acc|direct obj.|hu:c:nom_acc
                n|sup|on|hu:c:sup_sub_del
                """
            )
            .map { HuCaseRule(it[0], it[1], it[2], it[3]) }

    val HU_POSS_PL_SUFS: List<HuPossRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                jaink|our ~s|hu:s:poss_pl
                jeink|our ~s|hu:s:poss_pl
                jaitok|your (pl.) ~s|hu:s:poss_pl
                jeitek|your (pl.) ~s|hu:s:poss_pl
                aink|our ~s|hu:s:poss_pl
                eink|our ~s|hu:s:poss_pl
                aitok|your (pl.) ~s|hu:s:poss_pl
                eitek|your (pl.) ~s|hu:s:poss_pl
                jaim|my ~s|hu:s:poss_pl
                jeim|my ~s|hu:s:poss_pl
                jaid|your ~s|hu:s:poss_pl
                jeid|your ~s|hu:s:poss_pl
                jaik|their ~s|hu:s:poss_pl
                jeik|their ~s|hu:s:poss_pl
                aim|my ~s|hu:s:poss_pl
                eim|my ~s|hu:s:poss_pl
                aid|your ~s|hu:s:poss_pl
                eid|your ~s|hu:s:poss_pl
                aik|their ~s|hu:s:poss_pl
                eik|their ~s|hu:s:poss_pl
                jai|his/her ~s|hu:s:poss_pl
                jei|his/her ~s|hu:s:poss_pl
                ai|his/her ~s|hu:s:poss_pl
                ei|his/her ~s|hu:s:poss_pl
                otok|your (pl.)|hu:s:poss_pl
                etek|your (pl.)|hu:s:poss_pl
                ötök|your (pl.)|hu:s:poss_pl
                atok|your (pl.)|hu:s:poss_pl
                tok|your (pl.)|hu:s:poss_pl
                tek|your (pl.)|hu:s:poss_pl
                tök|your (pl.)|hu:s:poss_pl
                unk|our|hu:s:poss_pl
                ünk|our|hu:s:poss_pl
                nk|our|hu:s:poss_pl
                juk|their|hu:s:poss_pl
                jük|their|hu:s:poss_pl
                uk|their|hu:s:poss_pl
                ük|their|hu:s:poss_pl
                om|my|hu:s:poss_pl
                em|my|hu:s:poss_pl
                öm|my|hu:s:poss_pl
                am|my|hu:s:poss_pl
                m|my|hu:s:poss_pl
                od|your|hu:s:poss_pl
                ed|your|hu:s:poss_pl
                öd|your|hu:s:poss_pl
                ad|your|hu:s:poss_pl
                d|your|hu:s:poss_pl
                ja|his/her/its|hu:s:poss_pl
                je|his/her/its|hu:s:poss_pl
                ok|plural|hu:s:poss_pl
                ek|plural|hu:s:poss_pl
                ök|plural|hu:s:poss_pl
                ak|plural|hu:s:poss_pl
                k|plural|hu:s:poss_pl
                a|his/her/its|hu:s:poss_pl
                e|his/her/its|hu:s:poss_pl
                """
            )
            .map { HuPossRule(it[0], it[1], it[2]) }

    val HU_VERB_ENDINGS: List<HuVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                lak|1sg→2 (I…you)|hu:v:indef_vs_def|per=1,num=sg,conj=2obj,tense=pres
                lek|1sg→2 (I…you)|hu:v:indef_vs_def|per=1,num=sg,conj=2obj,tense=pres
                nék|1sg cond. (would)|hu:v:cond_imp_pot|per=1,num=sg,mood=cond
                hatok|can (1sg)|hu:v:cond_imp_pot|per=1,num=sg,mood=pot
                hetek|can (1sg)|hu:v:cond_imp_pot|per=1,num=sg,mood=pot
                hat|can / may (3sg)|hu:v:cond_imp_pot|per=3,num=sg,mood=pot
                het|can / may (3sg)|hu:v:cond_imp_pot|per=3,num=sg,mood=pot
                tam|1sg past|hu:v:past_fut|per=1,num=sg,tense=past
                tem|1sg past|hu:v:past_fut|per=1,num=sg,tense=past
                tad|2sg def. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=def
                ted|2sg def. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=def
                tál|2sg indef. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=indef
                tél|2sg indef. past|hu:v:past_fut|per=2,num=sg,tense=past,conj=indef
                tunk|1pl indef. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=indef
                tünk|1pl indef. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=indef
                tuk|1pl def. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=def
                tük|1pl def. past|hu:v:past_fut|per=1,num=pl,tense=past,conj=def
                tak|3pl indef. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=indef
                tek|3pl indef. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=indef
                ták|3pl def. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=def
                ték|3pl def. past|hu:v:past_fut|per=3,num=pl,tense=past,conj=def
                ott|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
                ett|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
                ött|3sg past|hu:v:past_fut|per=3,num=sg,tense=past
                om|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
                em|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
                öm|1sg def. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=def
                ok|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
                ek|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
                ök|1sg indef. pres.|hu:v:indef_vs_def|per=1,num=sg,tense=pres,conj=indef
                od|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
                ed|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
                öd|2sg def. pres.|hu:v:indef_vs_def|per=2,num=sg,tense=pres,conj=def
                ja|3sg def. pres.|hu:v:indef_vs_def|per=3,num=sg,tense=pres,conj=def
                i|3sg def. pres.|hu:v:indef_vs_def|per=3,num=sg,tense=pres,conj=def
                unk|1pl indef. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=indef
                ünk|1pl indef. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=indef
                juk|1pl def. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=def
                jük|1pl def. pres.|hu:v:indef_vs_def|per=1,num=pl,tense=pres,conj=def
                nak|3pl indef. pres.|hu:v:indef_vs_def|per=3,num=pl,tense=pres,conj=indef
                nek|3pl indef. pres.|hu:v:indef_vs_def|per=3,num=pl,tense=pres,conj=indef
                ni|infinitive|hu:v:inf_van|form=inf
                """
            )
            .map {
                HuVerbEndingRule(it[0], it[1], it[2], V2GrammarPackEngine.parseFeatMap(it[3]))
            }

    val CLOSED_HU: Map<String, HuClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                a|det|a|the|hu:pos:det_pron
                az|det|az|the / that|hu:pos:det_pron
                egy|det|egy|a / one|hu:pos:det_pron
                ez|pron|ez|this|hu:pos:det_pron
                ezt|pron|ez|this (acc.)|hu:c:nom_acc
                azt|pron|az|that (acc.)|hu:c:nom_acc
                ebben|pron|ez|in this|hu:pos:det_pron
                abban|pron|az|in that|hu:pos:det_pron
                ezzel|pron|ez|with this|hu:c:ins_tra
                azzal|pron|az|with that|hu:c:ins_tra
                van|verb|van|is / exists / has|hu:v:inf_van
                vagyok|verb|van|I am|hu:v:inf_van
                vagy|verb|van|you are / or|hu:v:inf_van
                vagyunk|verb|van|we are|hu:v:inf_van
                vagytok|verb|van|you (pl.) are|hu:v:inf_van
                vannak|verb|van|they are / exist|hu:v:inf_van
                volt|verb|van|was|hu:v:past_fut
                voltam|verb|van|I was|hu:v:past_fut
                lesz|verb|lesz|will be|hu:v:past_fut
                nincs|verb|nincs|is not / has no|hu:v:inf_van
                nincsenek|verb|nincs|are not / have no|hu:v:inf_van
                kell|verb|kell|must / is needed|hu:v:inf_van
                fog|aux|fog|will (fut. aux)|hu:v:past_fut
                fogok|aux|fog|I will|hu:v:past_fut
                nem|part|nem|not / no|hu:v:coverb
                ne|part|ne|don’t! (prohibitive)|hu:v:cond_imp_pot
                sem|part|sem|neither / not even|hu:pos:conj_adv
                se|part|se|neither / nor|hu:pos:conj_adv
                is|part|is|also / too / even|hu:pos:conj_adv
                és|conj|és|and|hu:pos:conj_adv
                de|conj|de|but / how…!|hu:pos:conj_adv
                hanem|conj|hanem|but rather|hu:pos:conj_adv
                mert|conj_sub|mert|because|hu:pos:conj_adv
                hogy|conj_sub|hogy|that / how|hu:pos:conj_adv
                ha|conj_sub|ha|if|hu:pos:conj_adv
                amikor|conj_sub|amikor|when|hu:pos:conj_adv
                mint|conj_sub|mint|than / like / as|hu:pos:conj_adv
                után|prep|után|after (postp.)|hu:pos:postp
                előtt|prep|előtt|in front of / before|hu:pos:postp
                mellett|prep|mellett|next to|hu:pos:postp
                mögött|prep|mögött|behind|hu:pos:postp
                alatt|prep|alatt|under / during|hu:pos:postp
                fölött|prep|fölött|above|hu:pos:postp
                között|prep|között|between / among|hu:pos:postp
                nélkül|prep|nélkül|without|hu:pos:postp
                szerint|prep|szerint|according to|hu:pos:postp
                miatt|prep|miatt|because of|hu:pos:postp
                helyett|prep|helyett|instead of|hu:pos:postp
                felé|prep|felé|toward|hu:pos:postp
                én|pron|én|I|hu:pos:det_pron
                engem|pron|én|me (acc.)|hu:c:nom_acc
                nekem|pron|én|to me / I (have)|hu:c:dat_gen
                velem|pron|én|with me|hu:c:ins_tra
                rám|pron|én|onto/for me|hu:c:sup_sub_del
                te|pron|te|you (sg.)|hu:pos:det_pron
                téged|pron|te|you (acc.)|hu:c:nom_acc
                neked|pron|te|to you / you (have)|hu:c:dat_gen
                veled|pron|te|with you|hu:c:ins_tra
                ő|pron|ő|he / she|hu:pos:det_pron
                őt|pron|ő|him / her (acc.)|hu:c:nom_acc
                neki|pron|ő|to him/her|hu:c:dat_gen
                mi|pron|mi|we / what|hu:pos:det_pron
                ti|pron|ti|you (pl.)|hu:pos:det_pron
                ők|pron|ő|they|hu:pos:det_pron
                ön|pron|ön|you (formal 3sg)|hu:pos:det_pron
                aki|pron|aki|who (rel.)|hu:pos:det_pron
                ami|pron|ami|which / that (rel.)|hu:pos:det_pron
                majd|adv|majd|soon / will (fut.)|hu:v:past_fut
                most|adv|most|now|hu:pos:conj_adv
                már|adv|már|already|hu:pos:conj_adv
                még|adv|még|still / yet|hu:pos:conj_adv
                nagyon|adv|nagyon|very / very much|hu:pos:conj_adv
                itt|adv|itt|here|hu:pos:conj_adv
                ott|adv|ott|there|hu:pos:conj_adv
                holnap|adv|holnap|tomorrow|hu:pos:conj_adv
                tegnap|adv|tegnap|yesterday|hu:pos:conj_adv
                ma|adv|ma|today|hu:pos:conj_adv
                mindig|adv|mindig|always|hu:pos:conj_adv
                aztán|adv|aztán|then / afterwards|hu:pos:conj_adv
                szia|intj|szia|hi! / bye! (1p)|hu:pos:conj_adv
                sziasztok|intj|sziasztok|hi! / bye! (group)|hu:pos:conj_adv
                köszi|intj|köszi|thanks! (casual)|hu:pos:conj_adv
                oké|intj|oké|okay!|hu:pos:conj_adv
                persze|adv|persze|of course!|hu:pos:conj_adv
                amúgy|adv|amúgy|by the way / anyway|hu:pos:conj_adv
                hát|intj|hát|well… / why!|hu:pos:conj_adv
                na|intj|na|well then! / hey!|hu:pos:conj_adv
                tök|adv|tök|totally / super (slang)|hu:pos:adj_num
                """
            )
            .associate { it[0] to HuClosedSpec(it[1], it[2], it[3], it[4]) }

    private val CASE_TAG_MAP: List<Triple<String, String, String>> =
        V2GrammarPackEngine.parseTableRows(
                """
                IN+ESS|ine|hu:c:ine_ill_ela
                INE|ine|hu:c:ine_ill_ela
                IN+ALL|ill|hu:c:ine_ill_ela
                ILL|ill|hu:c:ine_ill_ela
                IN+ABL|ela|hu:c:ine_ill_ela
                ELA|ela|hu:c:ine_ill_ela
                ON+ESS|sup|hu:c:sup_sub_del
                SUP|sup|hu:c:sup_sub_del
                ON+ALL|sub|hu:c:sup_sub_del
                SUB|sub|hu:c:sup_sub_del
                ON+ABL|del|hu:c:sup_sub_del
                DEL|del|hu:c:sup_sub_del
                AT+ESS|ade|hu:c:ade_all_abl
                ADE|ade|hu:c:ade_all_abl
                AT+ALL|all|hu:c:ade_all_abl
                ALL|all|hu:c:ade_all_abl
                AT+ABL|abl|hu:c:ade_all_abl
                ABL|abl|hu:c:ade_all_abl
                DAT|dat|hu:c:dat_gen
                INS|ins|hu:c:ins_tra
                INST|ins|hu:c:ins_tra
                TRANS|tra|hu:c:ins_tra
                TRA|tra|hu:c:ins_tra
                TERM|ter|hu:c:ter_cau_ess_for
                TER|ter|hu:c:ter_cau_ess_for
                PRP|cau|hu:c:ter_cau_ess_for
                CAU|cau|hu:c:ter_cau_ess_for
                FRML|for|hu:c:ter_cau_ess_for
                ESS|ess|hu:c:ter_cau_ess_for
                ACC|acc|hu:c:nom_acc
                NOM|nom|hu:c:nom_acc
                """
            )
            .map { Triple(it[0], it[1], it[2]) }

    private val ASSIM_ENDS =
        listOf(
            Triple("al", "val", "with / by"),
            Triple("el", "vel", "with / by"),
            Triple("á", "vá", "turning into"),
            Triple("é", "vé", "turning into"),
        )
    private val DAT_POSS_PRONS = setOf("nekem", "neked", "neki")
    private val VAN_FORMS = setOf("van", "vannak", "nincs", "nincsenek")

    fun foldHu(s: String): String = s.lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun harmonyHu(stem: String): String {
        val part = stem.substringAfterLast('-')
        if (part in HU_BACK_I_MONOSYLLABLES) return "back"
        val vs = part.filter { it in HU_VOWELS }
        if (vs.isEmpty()) return "front_unround"
        if (vs.any { it in HU_BACK_V }) {
            return if (vs.last() in HU_FRONT_ROUND_V) "front_round" else "back"
        }
        for (i in vs.length - 1 downTo 0) {
            if (vs[i] in HU_FRONT_ROUND_V) return "front_round"
            if (vs[i] in HU_FRONT_UNROUND_V) return "front_unround"
        }
        return "front_unround"
    }

    fun vowelHarmonyOkHu(stem: String, suf: String): Boolean {
        if (suf in HARMONY_INVARIANT_SUFS) return true
        val hasB = suf.any { it in HU_BACK_V }
        val hasFr = suf.any { it in HU_FRONT_ROUND_V }
        val hasFu = suf.any { it in HU_FRONT_UNROUND_V }
        if (!(hasB || hasFr || hasFu)) return true
        return when (harmonyHu(stem)) {
            "back" -> hasB || (!hasB && !hasFr && stem.length >= 6)
            "front_round" -> !hasB
            else -> !hasB && !hasFr
        }
    }

    fun stemVariantsHu(stem: String): List<String> {
        val cands = mutableListOf(stem)
        if (stem.isNotEmpty()) {
            HU_SHORTEN_END[stem.last()]?.let { cands += stem.dropLast(1) + it }
        }
        if (stem.length >= 3) {
            for (idx in stem.length - 1 downTo 0) {
                val lv = HU_LENGTHEN_V[stem[idx]]
                if (lv != null) {
                    cands += stem.substring(0, idx) + lv + stem.substring(idx + 1)
                    break
                }
            }
        }
        return cands.distinct()
    }

    fun peelAssimilatedValVaHu(norm: String): HuAssimHit? {
        for ((endV, baseSuf, gloss) in ASSIM_ENDS) {
            if (!norm.endsWith(endV) || norm.length < endV.length + 3) continue
            val body = norm.dropLast(endV.length)
            for ((dbl, sgl) in HU_DIGRAPH_ASSIM) {
                if (body.endsWith(dbl) && body.length > dbl.length + 1) {
                    val st = body.dropLast(dbl.length) + sgl
                    if (vowelHarmonyOkHu(st, baseSuf)) {
                        return HuAssimHit(
                            st,
                            body.takeLast(sgl.length) + endV,
                            gloss,
                            "hu:c:ins_tra",
                        )
                    }
                }
            }
            if (
                body.length >= 3 &&
                    body[body.length - 1] == body[body.length - 2] &&
                    body.last() !in HU_VOWELS
            ) {
                val st = body.dropLast(1)
                if (vowelHarmonyOkHu(st, baseSuf)) {
                    return HuAssimHit(st, "${body.last()}$endV", gloss, "hu:c:ins_tra")
                }
            }
        }
        return null
    }

    fun humanHuFeats(feats: String): HuFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        for ((tag, code, cid) in CASE_TAG_MAP) {
            if (tag in parts) {
                f["case"] = code
                cards += cid
                break
            }
        }
        applyVerbAndPossFeats(parts, f, cards)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["conj"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["tense"].orEmpty(),
                    perNum,
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return HuFeatResult(f, cards, lbl)
    }

    private fun applyVerbAndPossFeats(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if (parts.any { it.startsWith("PSS") }) {
            f["poss"] = "yes"
            cards += "hu:s:poss_pl"
        }
        if ("DEF" in parts) {
            f["conj"] = "def"
            cards += "hu:v:indef_vs_def"
        } else if ("INDF" in parts) {
            f["conj"] = "indef"
            cards += "hu:v:indef_vs_def"
        }
        when {
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "hu:v:cond_imp_pot"
            }
            "IMP" in parts || "SBJV" in parts -> {
                f["mood"] = "imp/subj"
                cards += "hu:v:cond_imp_pot"
            }
            "POT" in parts -> {
                f["mood"] = "pot"
                cards += "hu:v:cond_imp_pot"
            }
        }
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "hu:v:past_fut"
            }
            "PRS" in parts && "V" in parts -> {
                f["tense"] = "pres"
                if ("hu:v:indef_vs_def" !in cards) cards += "hu:v:indef_vs_def"
            }
            "NFIN" in parts -> {
                f["form"] = "inf"
                cards += "hu:v:inf_van"
            }
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) {
            f["num"] = "sg"
        } else if ("PL" in parts) {
            f["num"] = "pl"
            if ("N" in parts && "hu:s:poss_pl" !in cards) cards += "hu:s:poss_pl"
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary ?: continue
            val fn = foldHu(t.raw)
            if (
                p.pos == "verb" && i + 1 < wToks.size && foldHu(wToks[i + 1].raw) in HU_COVERB_SET
            ) {
                val cvRaw = wToks[i + 1].raw
                out +=
                    ClauseBracket(
                        type = "separable_coverb",
                        shortLabel = "… + ${foldHu(cvRaw)}",
                        label = "Inverted separable coverb (igekötő after focused/negated verb)",
                        surface = "${t.raw} $cvRaw",
                        explanation =
                            "Focus or negation ahead of ${t.raw} kicks coverb $cvRaw- behind the finite verb.",
                    )
            }
            if (
                p.features["conj"] == "2obj" ||
                    (p.pos == "verb" && (fn.endsWith("lak") || fn.endsWith("lek")))
            ) {
                out +=
                    ClauseBracket(
                        type = "second_person_object_lak",
                        shortLabel = "-lak/-lek",
                        label = "1sg → 2nd-person object conjugation (-lak/-lek)",
                        surface = t.raw,
                        explanation =
                            "Dedicated Hungarian verb ending encoding both 'I' (subject) and 'you' (direct object) in one suffix.",
                    )
            } else if (p.features["conj"] == "def") {
                out +=
                    ClauseBracket(
                        type = "definite_conjugation",
                        shortLabel = "tárgyas",
                        label = "Definite object conjugation (határozott ragozás)",
                        surface = t.raw,
                        explanation =
                            "Triggered by a specific direct object (a/az, proper name, 3rd-person pronoun, or hogy-clause).",
                    )
            }
            val lo = maxOf(0, i - 1)
            val hi = minOf(wToks.size, i + 3)
            if (
                (p.features["case"] == "dat" || fn in DAT_POSS_PRONS) &&
                    wToks.subList(lo, hi).any { foldHu(it.raw) in VAN_FORMS }
            ) {
                out +=
                    ClauseBracket(
                        type = "dative_possession",
                        shortLabel = "-nak + van",
                        label = "Hungarian possession (dative + van/nincs + possessed noun)",
                        surface = t.raw,
                        explanation =
                            "Hungarian expresses 'to have' with a dative possessor + van/nincs + possessive suffix on the item.",
                    )
            }
        }
        return out
    }
}
