package co.fallsoft.vipi.immersion

internal data class MsClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class MsChatSpec(
    val stdLemma: String,
    val pos: String,
    val shortGloss: String,
    val cardId: String,
    val note: String,
)

/**
 * Bahasa Melayu (`ms`) vocabulary, imbuhan affixation, penjodoh bilangan classifiers, kata ganda
 * separa, and Malaysian/Singaporean chat rules.
 */
internal object MsGrammarRules {
    val TOKEN_RE_MS: Regex = IdGrammarRules.TOKEN_RE_ID
    val PUNCT_RE_MS: Regex = IdGrammarRules.PUNCT_RE_ID
    val PHRASE_PUNCT_RE: Regex = IdGrammarRules.PHRASE_PUNCT_RE

    val PROTECTED_ROOTS_MS: Set<String> =
        (IdGrammarRules.PROTECTED_ROOTS_ID - "karena") +
            setOf(
                "kerana",
                "sahaja",
                "seronok",
                "baharu",
                "khabar",
                "pejabat",
                "percuma",
                "perkara",
                "jemput",
                "risau",
                "sedap",
                "kedai",
                "hantar",
                "pandu",
                "cakap",
                "balik",
                "lapang",
                "mesyuarat",
                "majlis",
                "syarikat",
                "tandas",
                "basikal",
                "kereta",
                "sekarang",
                "kelmarin",
                "semalam",
                "petang",
                "ramai",
                "encik",
                "puan",
                "awak",
                "boleh",
                "kena",
                "daripada",
            )

    val CLOSED_MS: Map<String, MsClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                saya|pron|saya|I / me / my (polite)|1sg_form|ms:pron:core
                awak|pron|awak|you (polite everyday Malay)|2sg_peer|ms:pron:core
                kamu|pron|kamu|you (familiar)|2sg_fam|ms:pron:core
                anda|pron|anda|you (formal/media)|2_form|ms:pron:core
                aku|pron|aku|I / me (close peer)|1sg_fam|ms:pron:core
                kau|pron|engkau|you (close peer)|2sg_fam|ms:pron:core
                engkau|pron|engkau|you (familiar/literary)|2sg|ms:pron:core
                encik|pron|Encik|Mr. / sir / you (polite m.)|title_m|ms:pron:core
                puan|pron|Puan|Mrs.·Madam / you (polite f.)|title_f|ms:pron:core
                cik|pron|Cik|Ms. / Miss / you (polite)|title_f|ms:pron:core
                dia|pron|dia|he / she|3sg|ms:pron:core
                beliau|pron|beliau|he / she (respected)|3sg_hon|ms:pron:core
                mereka|pron|mereka|they / them|3pl|ms:pron:core
                kita|pron|kita|we / us (inclusive!)|1pl_incl|ms:pron:core
                kami|pron|kami|we / us (exclusive!)|1pl_excl|ms:pron:core
                yang|pron_rel|yang|who / which / the ~ one|rel|ms:syntax:yang_ialah
                ialah|aux|ialah|is / are (before nouns!)|cop_noun|ms:syntax:yang_ialah
                adalah|aux|adalah|is (before adj/prep!)|cop_eval|ms:syntax:yang_ialah
                ada|verb|ada|have / there is / be at|exist|ms:pos:verb
                adakah|part_interrog|adakah|yes/no Q opener (formal)|q_open|ms:q:adakah_macam_mana
                apa|pron|apa|what?|interrog|ms:q:adakah_macam_mana
                siapa|pron|siapa|who?|interrog|ms:q:adakah_macam_mana
                bila|adv|bila|when? (Malay)|interrog|ms:q:adakah_macam_mana
                mana|pron|mana|where / which?|interrog|ms:q:adakah_macam_mana
                kenapa|adv|kenapa|why?|interrog|ms:q:adakah_macam_mana
                mengapa|adv|mengapa|why? (formal)|interrog|ms:q:adakah_macam_mana
                bagaimana|adv|bagaimana|how? (formal)|interrog|ms:q:adakah_macam_mana
                berapa|det|berapa|how much / how many?|interrog|ms:q:adakah_macam_mana
                tidak|part_neg|tidak|not / no (verbs & adj)|neg_v|ms:neg:tak_bukan_belum
                tak|part_neg|tidak|not / no (spoken Malay)|neg_v|ms:neg:tak_bukan_belum
                bukan|part_neg|bukan|is not (nouns!)|neg_n|ms:neg:tak_bukan_belum
                belum|part_neg|belum|not yet|neg_pfv|ms:neg:tak_bukan_belum
                jangan|part_neg|jangan|don’t! (prohibitive)|prohib|ms:neg:tak_bukan_belum
                sudah|aux|sudah|already / have ~ed|pfv|ms:aux:aspect_modal
                telah|aux|telah|already (formal)|pfv|ms:aux:aspect_modal
                dah|aux|sudah|already (spoken Malay)|pfv|ms:aux:aspect_modal
                sedang|aux|sedang|currently ~ing|prog|ms:aux:aspect_modal
                akan|aux|akan|will|fut|ms:aux:aspect_modal
                pernah|adv|pernah|have ever|exp|ms:aux:aspect_modal
                hendak|aux|hendak|want to / intend to|desire|ms:aux:aspect_modal
                mahu|aux|mahu|want to|desire|ms:aux:aspect_modal
                nak|aux|hendak|want to / about to (spoken)|desire|ms:aux:aspect_modal
                boleh|aux|boleh|can / may / able to|modal|ms:aux:aspect_modal
                dapat|aux|dapat|manage to / obtain|modal|ms:aux:aspect_modal
                perlu|aux|perlu|need to / must|modal|ms:aux:aspect_modal
                mesti|aux|mesti|must / definitely|modal|ms:aux:aspect_modal
                kena|aux|kena|got ~ed (passive) / have to|pass_modal|ms:affix:di_kena
                di|prep|di|at / in / on (static)|loc|ms:prep:dari_daripada
                ke|prep|ke|to / toward|dir|ms:prep:dari_daripada
                dari|prep|dari|from (place / time / dir)|abl_space|ms:prep:dari_daripada
                daripada|prep|daripada|from (person/source) · than|abl_comp|ms:prep:dari_daripada
                kepada|prep|kepada|to (person / recipient)|dat|ms:prep:dari_daripada
                pada|prep|pada|at / on (time / abstract)|loc|ms:prep:dari_daripada
                untuk|prep|untuk|for / in order to|ben|ms:prep:dari_daripada
                dengan|prep|dengan|with / by / -ly|com|ms:prep:dari_daripada
                oleh|prep|oleh|by (passive agent)|agent|ms:prep:dari_daripada
                dalam|prep|dalam|in / inside|loc|ms:prep:dari_daripada
                tentang|prep|tentang|about|topic|ms:prep:dari_daripada
                ini|det|ini|this (post-nominal)|dem_prox|ms:det:ini_itu
                itu|det|itu|that / the (post-nominal)|dem_dist|ms:det:ini_itu
                semua|det|semua|all|quant|ms:det:ini_itu
                ramai|det|ramai|many (people!)|quant_hum|ms:det:ini_itu
                banyak|det|banyak|many / much (things)|quant|ms:det:ini_itu
                beberapa|det|beberapa|several|quant|ms:det:ini_itu
                setiap|det|setiap|every / each|quant|ms:det:ini_itu
                dan|conj|dan|and|coord|ms:conj:core
                tetapi|conj|tetapi|but|coord|ms:conj:core
                tapi|conj|tetapi|but (spoken)|coord|ms:conj:core
                atau|conj|atau|or|coord|ms:conj:core
                kerana|conj_sub|kerana|because (standard Malay)|cause|ms:conj:core
                sebab|conj_sub|sebab|because (everyday Malay)|cause|ms:conj:core
                kalau|conj_sub|kalau|if / when|cond|ms:conj:core
                jika|conj_sub|jika|if (formal)|cond|ms:conj:core
                walaupun|conj_sub|walaupun|although|conc|ms:conj:core
                supaya|conj_sub|supaya|so that|purp|ms:conj:core
                agar|conj_sub|agar|so that (formal)|purp|ms:conj:core
                sangat|adv|sangat|very|deg|ms:pos:adj
                amat|adv|amat|very / exceedingly|deg|ms:pos:adj
                sekali|adv|sekali|very (post-adj) / once|deg|ms:pos:adj
                lebih|adv|lebih|more / -er|comp|ms:pos:adj
                paling|adv|paling|most / -est|super|ms:pos:adj
                sekarang|adv|sekarang|now|temp|ms:pos:adv_num
                sahaja|adv|sahaja|only / just (post-phrase)|limit|ms:pos:adv_num
                saja|adv|sahaja|only / just|limit|ms:pos:adv_num
                juga|adv|juga|also / too|scope|ms:pos:adv_num
                masih|adv|masih|still|aspect|ms:pos:adv_num
                pula|adv|pula|on the other hand / too|contrast|ms:pos:adv_num
                lagi|adv|lagi|again / more / still|adv|ms:pos:adv_num
                sila|part|sila|please (polite invitation)|polite|ms:pos:adv_num
                jemput|verb|jemput|please welcome / invite|polite|ms:pos:verb
                """
            )
            .associate { it[0] to MsClosedSpec(it[1], it[2], it[3], it[4], it[5]) }

    val PENJODOH_BILANGAN_MS: Map<String, String> =
        mapOf(
            "orang" to "humans classifier (seorang kawan)",
            "buah" to "large/general objects classifier (sebuah kereta/buku)",
            "ekor" to "animals classifier (seekor kucing)",
            "biji" to "round fruits/eggs/cups classifier (sebiji epal)",
            "helai" to "thin sheets/clothes classifier (sehelai baju)",
            "keping" to "flat cards/slices classifier (sekeping roti)",
            "batang" to "long rod/river/tree classifier (sebatang pen)",
            "pucuk" to "letters/firearms classifier (sepucuk surat)",
        )

    val NUMERALS_MS: Set<String> =
        setOf(
            "satu",
            "dua",
            "tiga",
            "empat",
            "lima",
            "enam",
            "tujuh",
            "lapan",
            "sembilan",
            "sepuluh",
            "sebelas",
            "puluh",
            "ratus",
            "ribu",
            "juta",
            "beberapa",
        )

    val CHAT_COLLOQ_MS: Map<String, MsChatSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                jom|mari|intj|let’s! / come on!|ms:pos:adv_num|Iconic Malaysian Malay invitation ‘jom’ (‘let’s go!’).
                takpe|tidak mengapa|intj|no worries! / it’s fine|ms:neg:tak_bukan_belum|Contracted ‘tak apa’ (‘no problem / never mind’).
                je|sahaja|adv|just / only (spoken)|ms:pos:adv_num|Everyday Malaysian clipping ‘je’ = ‘sahaja’ (‘just / simply’).
                jer|sahaja|adv|just / only (chat)|ms:pos:adv_num|Chat spelling ‘jer’ = ‘sahaja’ (‘just’).
                lah|lah|part|warm emphasis / softener|ms:clitic:lah_kah_tah|Standalone chat spelling of Malay particle ‘-lah’.
                la|lah|part|warm softener (chat)|ms:clitic:lah_kah_tah|Fast chat spelling ‘la’ for ‘-lah’.
                weh|hai|intj|hey bro / friend!|ms:pron:core|Casual Malaysian peer vocative ‘weh!’.
                wei|hai|intj|hey friend!|ms:pron:core|Casual Malaysian peer attention-getter ‘wei!’.
                kot|mungkin|part|maybe / I guess|ms:clitic:lah_kah_tah|Clause-final Malaysian hedge ‘kot’ (‘probably / I guess’).
                kut|mungkin|part|maybe / probably|ms:clitic:lah_kah_tah|Standard DBP spelling ‘kut’ for colloquial ‘kot’.
                kat|di|prep|at / in (spoken Malay)|ms:prep:dari_daripada|Clipped ‘dekat’ used across spoken Malay for ‘di’ (‘at/in’).
                camne|macam mana|adv|how? (chat)|ms:q:adakah_macam_mana|Chat contraction ‘camne’ = ‘macam mana’ (‘how?’).
                alamak|alamak|intj|oh my gosh / oops!|ms:pos:adv_num|Classic Malaysian/SG exclamation ‘alamak!’.
                lepak|lepak|verb|hang out / chill|ms:pos:verb|Malaysian social verb ‘lepak’ (‘hang out with friends’).
                ni|ini|det|this (spoken)|ms:det:ini_itu|Spoken/chat ‘ni’ = ‘ini’ (‘this’).
                tu|itu|det|that / the (spoken)|ms:det:ini_itu|Spoken/chat ‘tu’ = ‘itu’ (‘that / the’).
                ok|baik|intj|okay|ms:pos:adv_num|Everyday chat ‘ok’ (‘okay / fine’).
                """
            )
            .associate { it[0] to MsChatSpec(it[1], it[2], it[3], it[4], it[5]) }

    val POS_FALLBACK_CARDS_MS: Map<String, String> =
        mapOf(
            "pron" to "ms:pron:core",
            "pron_rel" to "ms:syntax:yang_ialah",
            "part_neg" to "ms:neg:tak_bukan_belum",
            "part_interrog" to "ms:q:adakah_macam_mana",
            "part" to "ms:clitic:lah_kah_tah",
            "classifier" to "ms:cl:penjodoh",
            "aux" to "ms:aux:aspect_modal",
            "prep" to "ms:prep:dari_daripada",
            "det" to "ms:det:ini_itu",
            "conj" to "ms:conj:core",
            "conj_sub" to "ms:conj:core",
            "adj" to "ms:pos:adj",
            "adv" to "ms:pos:adv_num",
            "num" to "ms:pos:adv_num",
            "intj" to "ms:pos:adv_num",
            "verb" to "ms:pos:verb",
            "propn" to "ms:pos:noun",
            "noun" to "ms:pos:noun",
        )

    fun normMs(s: String): String = IdGrammarRules.normId(s)

    fun foldMs(s: String): String = IdGrammarRules.foldId(s)

    fun detectConstructionsMs(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary
            val sn = foldMs(t.raw)
            val sub = p?.subpos.orEmpty()
            val feats = p?.features.orEmpty()
            val lem = p?.lemma.orEmpty()
            if (sn == "kena" && i + 1 < wToks.size) {
                val nextRaw = wToks[i + 1].raw
                out +=
                    ClauseBracket(
                        type = "kena_passive_or_modal",
                        shortLabel = "kena",
                        label = "Colloquial Malay ‘kena’ (${t.raw} $nextRaw)",
                        surface = "${t.raw} $nextRaw",
                        explanation =
                            "Before a verb root, ‘kena’ marks colloquial adversative passive (‘got ~ed’) or obligation (‘have to’).",
                    )
            }
            if (p?.pos == "classifier" && i + 1 < wToks.size) {
                val nextRaw = wToks[i + 1].raw
                out +=
                    ClauseBracket(
                        type = "penjodoh_bilangan",
                        shortLabel = "penjodoh",
                        label = "Penjodoh bilangan classifier (${t.raw} $nextRaw)",
                        surface = "${t.raw} $nextRaw",
                        explanation = "Malay numeral classifier ‘${t.raw}’ classifies ‘$nextRaw’.",
                    )
            }
            if (sub == "kata_ganda_separa") {
                out +=
                    ClauseBracket(
                        type = "kata_ganda_separa",
                        shortLabel = "ganda separa",
                        label = "Kata ganda separa CV-schwa reduplication (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation = "Copies first consonant of ‘$lem’ with schwa ‘e’ (${t.raw}).",
                    )
            } else if (sub == "reduplication") {
                out +=
                    ClauseBracket(
                        type = "kata_ganda_penuh",
                        shortLabel = "kata ganda",
                        label = "Kata ganda reduplication (${t.raw})",
                        surface = t.raw,
                        explanation = "Reduplicates root ‘$lem’.",
                    )
            }
            val cf = feats["clitic_focus"]
            if (cf == "lah" || cf == "kah" || cf == "tah") {
                out +=
                    ClauseBracket(
                        type = "clitic_lah_kah_tah",
                        shortLabel = "-$cf",
                        label = "Malay focus/interrogative enclitic -$cf (${t.raw})",
                        surface = t.raw,
                        explanation = "Enclitic ‘-$cf’ spotlights or softens ‘$lem’.",
                    )
            }
            if (sub == "meN_verb") {
                val assim = feats["assimilation"] ?: "meN-"
                out +=
                    ClauseBracket(
                        type = "imbuhan_meN",
                        shortLabel = "meN-",
                        label = "Active imbuhan meN- (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation = "Kata dasar ‘$lem’ with active prefix ($assim).",
                    )
            }
        }
        return out
    }
}
