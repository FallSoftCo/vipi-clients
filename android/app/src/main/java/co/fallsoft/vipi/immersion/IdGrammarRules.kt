package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

internal data class IdClosedSpec(
    val pos: String,
    val lemma: String,
    val shortGloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class IdChatSpec(
    val stdLemma: String,
    val pos: String,
    val shortGloss: String,
    val cardId: String,
    val note: String,
)

internal data class IdMenPenCandidate(
    val prefixLabel: String,
    val root: String,
    val note: String,
)

internal data class IdDeaffixResult(
    val root: String,
    val pos: String,
    val lead: List<MorphemePiece>,
    val trail: List<MorphemePiece>,
    val cards: List<String>,
    val features: Map<String, String>,
    val kind: String,
)

/**
 * Indonesian (`id`) Austronesian affixation (`meN-` nasal assimilation, circumfixes, clitics,
 * reduplication) & Bahasa Gaul rules. Also exposes [deaffixAustronesian] for Malay (`ms`).
 */
internal object IdGrammarRules {
    val TOKEN_RE_ID =
        Regex(
            """[A-Za-zÀ-ÿ]++(?:(?:-[A-Za-zÀ-ÿ]++)++|2)?+|[0-9]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_ID = Regex("""^[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++$""")
    val PHRASE_PUNCT_RE = Regex("""[.,!?;:()"'“”]++""")

    val PROTECTED_ROOTS_ID: Set<String> =
        setOf(
            "terima",
            "percaya",
            "mengerti",
            "sekarang",
            "selalu",
            "karena",
            "tetapi",
            "bagaimana",
            "kepada",
            "kemarin",
            "keluarga",
            "sekolah",
            "kereta",
            "seperti",
            "sendiri",
            "sedikit",
            "sebentar",
            "selamat",
            "sejuk",
            "segar",
            "senang",
            "sering",
            "selesai",
            "semua",
            "setiap",
            "selatan",
            "sejarah",
            "demikian",
            "dengan",
            "depan",
            "dekat",
            "delapan",
            "dengar",
            "beli",
            "belum",
            "benar",
            "besar",
            "besok",
            "beda",
            "bebas",
            "berapa",
            "beras",
            "berat",
            "beri",
            "bersih",
            "berangkat",
            "teman",
            "tempat",
            "temu",
            "tenang",
            "tentang",
            "tentu",
            "tepat",
            "terang",
            "terus",
            "terbang",
            "pergi",
            "perlu",
            "pernah",
            "pertama",
            "penting",
            "penuh",
            "pekan",
            "pesan",
            "pesta",
            "perempuan",
            "pulang",
            "punya",
            "kecil",
            "kemudian",
            "kenapa",
            "kepala",
            "kerja",
            "kertas",
            "keras",
            "ketika",
            "kirim",
            "keluar",
            "meja",
            "memang",
            "merah",
            "mereka",
            "meski",
            "meskipun",
            "minum",
            "minta",
            "makan",
            "malam",
            "malas",
            "mampu",
            "mana",
            "mandi",
            "manis",
            "masih",
            "masuk",
            "masalah",
            "masyarakat",
            "matahari",
            "dinding",
            "diri",
            "dokter",
            "duduk",
            "dulu",
            "dunia",
            "hanya",
            "tanya",
            "bukan",
            "jangan",
            "kapan",
            "tangan",
            "hujan",
            "bulan",
            "tahun",
            "jalan",
            "dalam",
            "kawan",
            "hewan",
            "taman",
            "zaman",
            "badan",
            "bahan",
            "bahkan",
            "pohon",
            "hari",
            "pagi",
            "tadi",
            "lagi",
            "kami",
            "dari",
            "mari",
            "cari",
            "kiri",
            "kopi",
            "roti",
            "topi",
            "kursi",
            "kunci",
            "janji",
            "henti",
            "arti",
            "hati",
            "mati",
            "nanti",
            "pasti",
            "bukti",
            "ganti",
            "asli",
            "suami",
            "istri",
            "negeri",
            "menteri",
            "polisi",
            "stasiun",
            "perang",
            "kali",
            "bagi",
            "mulai",
            "orang",
            "waktu",
            "masa",
            "baru",
            "sama",
            "lama",
        )

    val CLOSED_ID: Map<String, IdClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                saya|pron|saya|I / me / my (polite)|1sg_form|id:pron:register
                aku|pron|aku|I / me (familiar)|1sg_fam|id:pron:register
                anda|pron|Anda|you (formal)|2_form|id:pron:register
                kamu|pron|kamu|you (familiar)|2sg_fam|id:pron:register
                kalian|pron|kalian|you all (plural)|2pl|id:pron:register
                dia|pron|dia|he / she|3sg|id:pron:register
                ia|pron|ia|he / she (subj.)|3sg|id:pron:register
                beliau|pron|beliau|he / she (honorific)|3sg_hon|id:pron:register
                mereka|pron|mereka|they / them|3pl|id:pron:register
                kita|pron|kita|we / us (inclusive!)|1pl_incl|id:pron:register
                kami|pron|kami|we / us (exclusive!)|1pl_excl|id:pron:register
                yang|pron_rel|yang|who / which / the ~ one|rel|id:syntax:yang
                apa|pron|apa|what?|interrog|id:clitic:lah_kah
                siapa|pron|siapa|who?|interrog|id:clitic:lah_kah
                mana|pron|mana|which / where?|interrog|id:clitic:lah_kah
                kapan|adv|kapan|when?|interrog|id:pos:adv_num
                mengapa|adv|mengapa|why? (formal)|interrog|id:pos:adv_num
                kenapa|adv|kenapa|why?|interrog|id:pos:adv_num
                bagaimana|adv|bagaimana|how?|interrog|id:pos:adv_num
                berapa|det|berapa|how much / how many?|interrog|id:det:ini_itu
                tidak|part_neg|tidak|not / no (verbs & adj)|neg_v|id:neg:tidak_bukan_belum
                bukan|part_neg|bukan|is not (nouns!) / right?|neg_n|id:neg:tidak_bukan_belum
                belum|part_neg|belum|not yet|neg_pfv|id:neg:tidak_bukan_belum
                jangan|part_neg|jangan|don’t! (prohibitive)|prohib|id:neg:tidak_bukan_belum
                sudah|aux|sudah|already / have ~ed|pfv|id:aux:aspect_modal
                telah|aux|telah|already (formal)|pfv|id:aux:aspect_modal
                sedang|aux|sedang|currently ~ing|prog|id:aux:aspect_modal
                akan|aux|akan|will / going to|fut|id:aux:aspect_modal
                pernah|adv|pernah|ever (experiential)|exp|id:aux:aspect_modal
                bisa|aux|bisa|can / able to|modal|id:aux:aspect_modal
                dapat|aux|dapat|can / obtain|modal|id:aux:aspect_modal
                harus|aux|harus|must / have to|modal|id:aux:aspect_modal
                mau|aux|mau|want to / going to|desire|id:aux:aspect_modal
                ingin|aux|ingin|wish / want to|desire|id:aux:aspect_modal
                boleh|aux|boleh|may / allowed to|perm|id:aux:aspect_modal
                adalah|aux|adalah|is / are (formal noun)|copula|id:pos:noun
                ialah|aux|ialah|is (definitional)|copula|id:pos:noun
                ada|verb|ada|there is / be at / have|exist|id:pos:verb
                di|prep|di|in / at / on (static)|loc|id:prep:di_ke_dari
                ke|prep|ke|to / toward|dir|id:prep:di_ke_dari
                dari|prep|dari|from|abl|id:prep:di_ke_dari
                daripada|prep|daripada|than / rather than|comp|id:prep:di_ke_dari
                kepada|prep|kepada|to (person/recipient)|dat|id:prep:di_ke_dari
                pada|prep|pada|at / on (time/person)|loc|id:prep:di_ke_dari
                untuk|prep|untuk|for / in order to|ben|id:prep:di_ke_dari
                dengan|prep|dengan|with / by / -ly|com|id:prep:di_ke_dari
                oleh|prep|oleh|by (passive agent)|agent|id:prep:di_ke_dari
                dalam|prep|dalam|in / inside / deep|loc|id:prep:di_ke_dari
                tentang|prep|tentang|about / regarding|topic|id:prep:di_ke_dari
                seperti|prep|seperti|like / such as|sim|id:prep:di_ke_dari
                sampai|prep|sampai|until / arrive|term|id:prep:di_ke_dari
                hingga|prep|hingga|until / up to|term|id:prep:di_ke_dari
                secara|prep|cara|in a ~ manner / by|manner|id:affix:se
                para|det|para|plural collective (people)|plural_hum|id:det:ini_itu
                ini|det|ini|this (post-nominal)|dem_prox|id:det:ini_itu
                itu|det|itu|that / the (post-nominal)|dem_dist|id:det:ini_itu
                semua|det|semua|all|quant|id:det:ini_itu
                banyak|det|banyak|many / much|quant|id:det:ini_itu
                beberapa|det|beberapa|several / some|quant|id:det:ini_itu
                setiap|det|setiap|every / each|quant|id:det:ini_itu
                dan|conj|dan|and|coord|id:conj:core
                tetapi|conj|tetapi|but / however|coord|id:conj:core
                tapi|conj|tetapi|but (spoken)|coord|id:conj:core
                atau|conj|atau|or|coord|id:conj:core
                karena|conj_sub|karena|because|cause|id:conj:core
                kalau|conj_sub|kalau|if / when / as for|cond|id:conj:core
                jika|conj_sub|jika|if (formal)|cond|id:conj:core
                meski|conj_sub|meski|although / even though|conc|id:conj:core
                walaupun|conj_sub|walaupun|although|conc|id:conj:core
                supaya|conj_sub|supaya|so that / in order that|purp|id:conj:core
                agar|conj_sub|agar|so that (formal)|purp|id:conj:core
                setelah|conj_sub|setelah|after|temp|id:conj:core
                sangat|adv|sangat|very (pre-adj)|deg|id:pos:adj
                sekali|adv|sekali|very (post-adj) / once|deg|id:pos:adj
                lebih|adv|lebih|more / -er|comp|id:pos:adj
                paling|adv|paling|most / -est|super|id:pos:adj
                juga|adv|juga|also / too|scope|id:pos:adv_num
                masih|adv|masih|still|aspect|id:pos:adv_num
                saja|adv|saja|just / only (post-phrase)|limit|id:pos:adv_num
                hanya|adv|hanya|only (pre-phrase)|limit|id:pos:adv_num
                lagi|adv|lagi|again / more · ~ing (chat)|adv|id:pos:adv_num
                """
            )
            .associate { it[0] to IdClosedSpec(it[1], it[2], it[3], it[4], it[5]) }

    val CHAT_GAUL_ID: Map<String, IdChatSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                gak|tidak|part_neg|not / no (Gaul)|id:neg:tidak_bukan_belum|Colloquial ‘gak’ = ‘tidak’ (‘not / no’).
                nggak|tidak|part_neg|not / no (Gaul)|id:neg:tidak_bukan_belum|Spoken ‘nggak’ = ‘tidak’ (‘not / no’).
                ga|tidak|part_neg|not / no (chat)|id:neg:tidak_bukan_belum|Fast chat ‘ga’ = ‘tidak’.
                kagak|tidak|part_neg|nope / not (Jakarta)|id:neg:tidak_bukan_belum|Betawi/Jakarta emphatic ‘kagak’ = ‘tidak’.
                udah|sudah|aux|already (spoken)|id:aux:aspect_modal|Everyday spoken ‘udah’ = ‘sudah’ (‘already’).
                belom|belum|part_neg|not yet (spoken)|id:neg:tidak_bukan_belum|Spoken ‘belom’ = ‘belum’ (‘not yet’).
                gimana|bagaimana|adv|how? (spoken)|id:pos:adv_num|Everyday spoken ‘gimana’ = ‘bagaimana’ (‘how?’).
                banget|sangat|adv|super / very (post-adj)|id:pos:adj|Colloquial post-adjective intensifier ‘banget’ (‘so / super ~!’).
                makasih|terima kasih|intj|thanks!|id:pos:adv_num|Warm clipped ‘makasih’ = ‘terima kasih’.
                wkwk|haha|intj|hahaha (ID chat laugh)|id:pos:adv_num|Iconic Indonesian chat laughter ‘wkwk’.
                wkwkwk|haha|intj|hahaha (ID chat laugh)|id:pos:adv_num|Iconic Indonesian chat laughter ‘wkwkwk’.
                dong|dong|part|obviously / come on!|id:clitic:lah_kah|Bahasa Gaul final particle ‘dong’ (shared certainty or friendly plea).
                sih|sih|part|though / on earth (Gaul)|id:clitic:lah_kah|Softens contrast (‘enak sih’) or sharpens questions (‘siapa sih?’).
                kok|kok|part|how come?! / really!|id:clitic:lah_kah|Initial ‘kok’ = ‘how come?!’; final ‘kok’ = reassuring ‘really!’.
                deh|deh|part|alright then / go ahead|id:clitic:lah_kah|Friendly agreement/decision particle ‘deh’.
                nih|ini|part|here / this right here|id:det:ini_itu|Spoken emphatic ‘nih’ (from ‘ini’).
                tuh|itu|part|there / see that!|id:det:ini_itu|Spoken emphatic ‘tuh’ (from ‘itu’).
                aja|saja|adv|just / only (spoken)|id:pos:adv_num|Spoken & chat ‘aja’ = ‘saja’ (‘just / only’).
                gue|aku|pron|I / me (Jakarta Gaul)|id:pron:register|Jakarta peer pronoun ‘gue’ (‘I / me’).
                gw|aku|pron|I / me (Jakarta chat)|id:pron:register|Texting shorthand ‘gw’ = ‘gue’ (‘I / me’).
                gua|aku|pron|I / me (Jakarta)|id:pron:register|Spoken Jakarta ‘gua’ = ‘gue’ (‘I / me’).
                lu|kamu|pron|you (Jakarta Gaul)|id:pron:register|Jakarta peer pronoun ‘lu’ (‘you’).
                lo|kamu|pron|you (Jakarta Gaul)|id:pron:register|Jakarta peer pronoun ‘lo’ (‘you’).
                bikin|buat|verb|make / cause (spoken)|id:pos:verb|Everyday spoken ‘bikin’ = ‘membuat’ (‘make’).
                ngapain|apa|verb|doing what?! (Jakarta)|id:affix:meN_i|Jakarta nasal ‘ng-’ + ‘apa’ + ‘-in’ (‘doing what?!’).
                papa|apa-apa|pron|anything (in gak papa)|id:redup:full|Clipped ‘apa-apa’ in ‘gak papa’ (‘no worries’).
                """
            )
            .associate { it[0] to IdChatSpec(it[1], it[2], it[3], it[4], it[5]) }

    val POS_FALLBACK_CARDS_ID: Map<String, String> =
        mapOf(
            "pron" to "id:pron:register",
            "pron_rel" to "id:syntax:yang",
            "part_neg" to "id:neg:tidak_bukan_belum",
            "part" to "id:clitic:lah_kah",
            "aux" to "id:aux:aspect_modal",
            "prep" to "id:prep:di_ke_dari",
            "det" to "id:det:ini_itu",
            "conj" to "id:conj:core",
            "conj_sub" to "id:conj:core",
            "adj" to "id:pos:adj",
            "adv" to "id:pos:adv_num",
            "num" to "id:pos:adv_num",
            "intj" to "id:pos:adv_num",
            "verb" to "id:pos:verb",
            "propn" to "id:pos:noun",
            "noun" to "id:pos:noun",
        )

    private val NO_KUMU_ROOTS: Set<String> =
        setOf(
            "buku",
            "tamu",
            "tetamu",
            "ilmu",
            "kamu",
            "aku",
            "pintu",
            "suku",
            "kuku",
            "jamu",
            "beku",
            "ragu",
            "malu",
            "lalu",
            "baru",
            "biru",
            "guru",
            "susu",
            "batu",
            "satu",
            "waktu",
            "bantu",
            "hantu",
            "kartu",
            "sepatu",
            "temu",
            "ramu",
            "palsu",
        )
    private val NO_NYA_ROOTS: Set<String> = setOf("hanya", "tanya", "punya", "makanya", "pokoknya")
    private val ORDINALS_KE: Set<String> =
        setOf(
            "kedua",
            "ketiga",
            "keempat",
            "kelima",
            "keenam",
            "ketujuh",
            "kedelapan",
            "kesembilan",
            "kesepuluh",
        )
    private val AFFIX_STARTS: List<String> = listOf("me", "pe", "ber", "ter", "di", "ke", "se")
    private val POSS_CLITIC_STARTS: List<String> =
        listOf("se", "me", "di", "ke", "pe", "ber", "ter")
    private val AFFIX_ENDS: List<String> = listOf("an", "kan", "i")
    private val FOCUS_CLITICS: List<Pair<String, String>> =
        listOf(
            "lah" to "focus / polite softener",
            "kah" to "interrogative focus",
            "tah" to "wonder / rhetorical Q",
        )
    private val POSS_CLITICS: List<Triple<String, String, String>> =
        listOf(
            Triple("nya", "his/her/its · ‘the’", "3"),
            Triple("ku", "my / me (1sg)", "1sg"),
            Triple("mu", "your / you (2sg)", "2sg"),
        )

    fun normId(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFC)

    fun foldId(s: String): String {
        val lowered = normId(s).lowercase(Locale.ROOT)
        return V2GrammarPackEngine.collapseWhitespace(
            V2GrammarPackEngine.stripNonSpacingMarks(lowered)
        )
    }

    fun stripMenPenCandidates(stem: String, isPen: Boolean = false): List<IdMenPenCandidate> {
        val p = if (isPen) "pe" else "me"
        val out = mutableListOf<IdMenPenCandidate>()
        if (stem.startsWith("${p}nge") && stem.length >= 6) {
            val r = stem.substring(5)
            out += IdMenPenCandidate("${p}nge-", r, "1-syllable menge-/penge- allomorph")
            out += IdMenPenCandidate("${p}ng-", "ke$r", "dropped voiceless k-")
        }
        if (stem.startsWith("${p}ny") && stem.length >= 6) {
            val r = stem.substring(4)
            out += IdMenPenCandidate("${p}ny-", "s$r", "s → ny nasal assimilation")
            out += IdMenPenCandidate("$p-", "ny$r", "ny- sonorant root")
        }
        if (stem.startsWith("${p}ng") && stem.length >= 6) {
            val r = stem.substring(4)
            out += IdMenPenCandidate("${p}ng-", "k$r", "k → ng nasal assimilation")
            out += IdMenPenCandidate("${p}ng-", r, "meng-/peng- before vowel/g/h")
        }
        if (stem.startsWith("${p}mper") && stem.length >= 8) {
            out += IdMenPenCandidate("${p}mper-", stem.substring(6), "causative memper-")
        }
        appendMenMAndNCandidates(stem, p, isPen, out)
        return out
    }

    private fun appendMenMAndNCandidates(
        stem: String,
        p: String,
        isPen: Boolean,
        out: MutableList<IdMenPenCandidate>,
    ) {
        appendMenMCandidates(stem, p, out)
        appendMenNCandidates(stem, p, out)
        if (stem.startsWith(p) && stem.length >= 4 && stem[2] in "lrwmn") {
            out += IdMenPenCandidate("$p-", stem.substring(2), "me-/pe- before sonorant l/r/w/m/n")
        }
        if (isPen && stem == "pelajar") {
            out.add(0, IdMenPenCandidate("pel-", "ajar", "irregular pel- on ajar (‘student’)"))
        }
    }

    private fun appendMenMCandidates(
        stem: String,
        p: String,
        out: MutableList<IdMenPenCandidate>,
    ) {
        if (!stem.startsWith("${p}m") || stem.length < 5) return
        val r = stem.substring(3)
        if (r.isNotEmpty() && r[0] in "aiueoylr") {
            out += IdMenPenCandidate("${p}m-", "p$r", "p → m nasal assimilation")
        }
        if (r.isNotEmpty() && r[0] in "bfvp") {
            out += IdMenPenCandidate("${p}m-", r, "mem-/pem- before labial b/f/v/p")
        }
        out += IdMenPenCandidate("$p-", "m$r", "me-/pe- before m- root")
    }

    private fun appendMenNCandidates(
        stem: String,
        p: String,
        out: MutableList<IdMenPenCandidate>,
    ) {
        if (
            !stem.startsWith("${p}n") ||
                stem.length < 5 ||
                stem.startsWith("${p}ng") ||
                stem.startsWith("${p}ny")
        )
            return
        val r = stem.substring(3)
        if (r.isNotEmpty() && r[0] in "aiueor") {
            out += IdMenPenCandidate("${p}n-", "t$r", "t → n nasal assimilation")
        }
        if (r.isNotEmpty() && r[0] in "dcjzst") {
            out += IdMenPenCandidate("${p}n-", r, "men-/pen- before alveolar/palatal d/c/j/z")
        }
        out += IdMenPenCandidate("$p-", "n$r", "me-/pe- before n- root")
    }

    fun deaffixAustronesian(
        norm: String,
        hasRoot: (String) -> Boolean,
        protectedRoots: Set<String>,
        lang: String = "id",
    ): IdDeaffixResult? {
        if (norm.length < 3 || norm in protectedRoots || norm in CLOSED_ID) return null
        val trail = mutableListOf<MorphemePiece>()
        val lead = mutableListOf<MorphemePiece>()
        val cards = mutableListOf<String>()
        val feats = LinkedHashMap<String, String>()
        var w = peelFocusClitic(norm, hasRoot, lang, trail, cards, feats)

        // Malay partial CV-schwa reduplication (kata ganda separa) BEFORE -ku/-mu
        if (
            lang == "ms" &&
                w.length >= 5 &&
                w[1] == 'e' &&
                w[0] == w[2] &&
                w[0] !in "aiueo" &&
                '-' !in w
        ) {
            val candR = w.substring(2)
            if (hasRoot(candR)) {
                cards += "ms:redup:ganda"
                feats["redup"] = "separa_cv"
                val rMorph =
                    MorphemePiece("${w.substring(0, 2)}-", "kata ganda separa (CV→Ce-)", "redup")
                return IdDeaffixResult(
                    candR,
                    "noun",
                    lead + rMorph,
                    trail,
                    cards,
                    feats,
                    "kata_ganda_separa",
                )
            }
        }

        w = peelPossClitic(w, hasRoot, protectedRoots, lang, trail, cards, feats)

        if (isCleanCliticHost(w, trail, lead, hasRoot, protectedRoots)) {
            val pos = CLOSED_ID[w]?.pos.orEmpty()
            return IdDeaffixResult(w, pos, lead, trail, cards, feats, "clitic_host")
        }

        return deaffixReduplication(w, hasRoot, lang, lead, trail, cards, feats)
            ?: deaffixCircumfix(w, hasRoot, lang, lead, trail, cards, feats)
            ?: deaffixVerbal(w, hasRoot, lang, lead, trail, cards, feats)
            ?: deaffixNominalAndProclitic(
                w,
                hasRoot,
                protectedRoots,
                lang,
                lead,
                trail,
                cards,
                feats,
            )
    }

    private fun peelFocusClitic(
        wIn: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        trail: MutableList<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): String {
        for ((pc, pgl) in FOCUS_CLITICS) {
            if (pc == "tah" && lang != "ms") continue
            if (wIn.endsWith(pc) && wIn.length >= pc.length + 3) {
                val cand = wIn.dropLast(pc.length)
                if (hasRoot(cand) || cand in CLOSED_ID || cand.length >= 4) {
                    trail.add(0, MorphemePiece("-$pc", pgl, "clitic"))
                    cards += if (lang == "ms") "ms:clitic:lah_kah_tah" else "id:clitic:lah_kah"
                    feats["clitic_focus"] = pc
                    return cand
                }
            }
        }
        return wIn
    }

    private fun peelPossClitic(
        wIn: String,
        hasRoot: (String) -> Boolean,
        protectedRoots: Set<String>,
        lang: String,
        trail: MutableList<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): String {
        if (wIn in NO_NYA_ROOTS || wIn in NO_KUMU_ROOTS) return wIn
        if (wIn in protectedRoots && trail.isEmpty()) return wIn
        for ((ec, egl, ep) in POSS_CLITICS) {
            if (!wIn.endsWith(ec) || wIn.length < ec.length + 3) continue
            val cand = wIn.dropLast(ec.length)
            val validHyph =
                if ('-' in cand) {
                    val idx = cand.indexOf('-')
                    val left = cand.substring(0, idx)
                    val right = cand.substring(idx + 1)
                    left == right || right == "${left}an"
                } else false
            val rootOk =
                hasRoot(cand) && !((ec == "ku" || ec == "mu") && hasRoot(wIn) && '-' !in wIn)
            if (rootOk || validHyph || POSS_CLITIC_STARTS.any { cand.startsWith(it) }) {
                trail.add(0, MorphemePiece("-$ec", egl, "clitic"))
                cards += if (lang == "ms") "ms:clitic:nya_poss" else "id:clitic:poss"
                feats["poss_clitic"] = ep
                return cand
            }
        }
        return wIn
    }

    private fun isCleanCliticHost(
        w: String,
        trail: List<MorphemePiece>,
        lead: List<MorphemePiece>,
        hasRoot: (String) -> Boolean,
        protectedRoots: Set<String>,
    ): Boolean {
        if (trail.isEmpty() && lead.isEmpty()) return false
        if (w in protectedRoots || w in CLOSED_ID) return true
        return hasRoot(w) &&
            AFFIX_STARTS.none { w.startsWith(it) } &&
            AFFIX_ENDS.none { w.endsWith(it) } &&
            '-' !in w &&
            !w.endsWith("2")
    }

    private fun deaffixReduplication(
        w: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        val rcid = if (lang == "ms") "ms:redup:ganda" else "id:redup:full"
        if (w.endsWith("2") && w.length >= 4) {
            val base = w.dropLast(1)
            if (hasRoot(base)) {
                cards += rcid
                feats["redup"] = "chat_2"
                val t = listOf(MorphemePiece("2 (×2)", "reduplication", "redup")) + trail
                return IdDeaffixResult(base, "", lead, t, cards, feats, "reduplication")
            }
        }
        val hyph = w.indexOf('-')
        if (hyph <= 0) return null
        val left = w.substring(0, hyph)
        val right = w.substring(hyph + 1)
        if (left == right && hasRoot(left)) {
            cards += rcid
            feats["redup"] = "full"
            val t =
                listOf(MorphemePiece("-$right", "reduplication (variety/leisure)", "redup")) + trail
            return IdDeaffixResult(left, "", lead, t, cards, feats, "reduplication")
        }
        if (right == "${left}an" && hasRoot(left)) {
            cards += rcid
            cards += if (lang == "ms") "ms:affix:ke_peN_an" else "id:affix:peN_an"
            feats["redup"] = "suffixed_an"
            val t =
                listOf(
                    MorphemePiece("-$left", "redup", "redup"),
                    MorphemePiece("-an", "variety / wish", "suffix"),
                ) + trail
            return IdDeaffixResult(left, "", lead, t, cards, feats, "reduplication")
        }
        return deaffixPrefixedRedup(left, right, hasRoot, lang, rcid, lead, trail, cards, feats)
    }

    private fun deaffixPrefixedRedup(
        left: String,
        right: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        rcid: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        val prefRules =
            listOf(
                Triple("ber", "intransitive", "$lang:affix:ber"),
                Triple("se", "each / as", if (lang == "id") "id:affix:se" else "ms:cl:penjodoh"),
                Triple("ter", "accidental/stative", "$lang:affix:ter"),
            )
        for ((pref, pgl, pcid) in prefRules) {
            if (left == pref + right && (hasRoot(right) || hasRoot(left))) {
                cards += pcid
                cards += rcid
                feats["redup"] = "prefixed"
                val l = lead + MorphemePiece("$pref-", pgl, "prefix")
                val t = listOf(MorphemePiece("-$right", "reduplication", "redup")) + trail
                return IdDeaffixResult(
                    right,
                    if (pref == "ber") "verb" else "",
                    l,
                    t,
                    cards,
                    feats,
                    "reduplication",
                )
            }
        }
        for (cand in stripMenPenCandidates(left, isPen = false)) {
            if (cand.root == right && hasRoot(right)) {
                cards += "$lang:affix:meN"
                cards += rcid
                feats["redup"] = "men_redup"
                val l = lead + MorphemePiece(cand.prefixLabel, "active", "prefix")
                val t = listOf(MorphemePiece("-$right", "repetitive/casual", "redup")) + trail
                return IdDeaffixResult(right, "verb", l, t, cards, feats, "reduplication")
            }
        }
        return null
    }

    private fun deaffixCircumfix(
        w: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        if (!w.endsWith("an") || w.length < 6) return null
        val coreAn = w.dropLast(2)
        if (w.startsWith("ke") && coreAn.length >= 3) {
            val rKe = coreAn.substring(2)
            if (hasRoot(rKe)) {
                cards += if (lang == "ms") "ms:affix:ke_peN_an" else "id:affix:ke_an"
                feats["circumfix"] = "ke-...-an"
                val l = lead + MorphemePiece("ke-", "abstract / state", "circumfix")
                val t = listOf(MorphemePiece("-an", "nominalizer", "circumfix")) + trail
                return IdDeaffixResult(rKe, "noun", l, t, cards, feats, "circumfix")
            }
        }
        if (w.startsWith("pe")) {
            val penCid = if (lang == "ms") "ms:affix:ke_peN_an" else "id:affix:peN_an"
            if (w.startsWith("per") && coreAn.length >= 4 && hasRoot(coreAn.substring(3))) {
                cards += penCid
                feats["circumfix"] = "per-...-an"
                val l = lead + MorphemePiece("per-", "affair / place", "circumfix")
                val t = listOf(MorphemePiece("-an", "nominalizer", "circumfix")) + trail
                return IdDeaffixResult(coreAn.substring(3), "noun", l, t, cards, feats, "circumfix")
            }
            if (w == "pelajaran" && hasRoot("ajar")) {
                cards += penCid
                val l = lead + MorphemePiece("pel-", "study", "circumfix")
                val t = listOf(MorphemePiece("-an", "lesson", "circumfix")) + trail
                return IdDeaffixResult(
                    "ajar",
                    "noun",
                    l,
                    t,
                    cards,
                    mapOf("circumfix" to "pel-...-an"),
                    "circumfix",
                )
            }
            for (cand in stripMenPenCandidates(coreAn, isPen = true)) {
                if (hasRoot(cand.root)) {
                    cards += penCid
                    feats["circumfix"] = "peN-...-an"
                    val l =
                        lead +
                            MorphemePiece(cand.prefixLabel, "process (${cand.note})", "circumfix")
                    val t = listOf(MorphemePiece("-an", "nominalizer", "circumfix")) + trail
                    return IdDeaffixResult(cand.root, "noun", l, t, cards, feats, "circumfix")
                }
            }
        }
        return null
    }

    private fun deaffixVerbal(
        w: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        val sufTrials = mutableListOf(Triple("", "", ""))
        when {
            w.endsWith("kan") && w.length >= 6 ->
                sufTrials.add(0, Triple("kan", "causative / benefactive", "kan"))
            lang == "id" && w.endsWith("in") && w.length >= 5 ->
                sufTrials.add(0, Triple("in", "colloquial causative/applicative (-kan/-i)", "kan"))
            w.endsWith("i") &&
                w.length >= 5 &&
                !w.endsWith("ai") &&
                !w.endsWith("oi") &&
                !w.endsWith("ui") -> sufTrials.add(0, Triple("i", "locative / applicative", "i"))
        }
        for ((suf, sgl, skind) in sufTrials) {
            val stem = if (suf.isNotEmpty()) w.dropLast(suf.length) else w
            val sMorph =
                if (suf.isNotEmpty()) listOf(MorphemePiece("-$suf", sgl, "suffix")) else emptyList()
            matchVerbalStem(stem, suf, skind, sMorph, hasRoot, lang, lead, trail, cards, feats)
                ?.let {
                    return it
                }
        }
        return null
    }

    private fun matchVerbalStem(
        stem: String,
        suf: String,
        skind: String,
        sMorph: List<MorphemePiece>,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? =
        matchMeNDiStem(stem, skind, sMorph, hasRoot, lang, lead, trail, cards, feats)
            ?: matchBerTerStem(stem, suf, sMorph, hasRoot, lang, lead, trail, cards, feats)

    private fun matchMeNDiStem(
        stem: String,
        skind: String,
        sMorph: List<MorphemePiece>,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        if (stem.startsWith("me") && stem.length >= 4) {
            for (cand in stripMenPenCandidates(stem, isPen = false)) {
                if (!hasRoot(cand.root)) continue
                val vcid =
                    when (skind) {
                        "kan" -> "$lang:affix:meN_kan"
                        "i" -> "$lang:affix:meN_i"
                        else -> "$lang:affix:meN"
                    }
                cards += vcid
                if (skind.isNotEmpty() && "$lang:affix:meN" !in cards) cards += "$lang:affix:meN"
                feats["voice"] = "act"
                feats["assimilation"] = cand.note
                val l = lead + MorphemePiece(cand.prefixLabel, "active (${cand.note})", "prefix")
                return IdDeaffixResult(
                    cand.root,
                    "verb",
                    l,
                    sMorph + trail,
                    cards,
                    feats,
                    "meN_verb",
                )
            }
        }
        val dcid = if (lang == "ms") "ms:affix:di_kena" else "id:affix:di"
        if (stem.startsWith("diper") && stem.length >= 7 && hasRoot(stem.substring(5))) {
            cards += dcid
            feats["voice"] = "pass"
            val l = lead + MorphemePiece("diper-", "passive causative", "prefix")
            return IdDeaffixResult(
                stem.substring(5),
                "verb",
                l,
                sMorph + trail,
                cards,
                feats,
                "di_passive",
            )
        }
        if (stem.startsWith("di") && stem.length >= 4) {
            val rawDi = stem.substring(2)
            val rDi = if (rawDi == "ketahu" && skind == "i") "tahu" else rawDi
            if (hasRoot(rDi)) {
                cards += dcid
                feats["voice"] = "pass"
                val l = lead + MorphemePiece("di-", "3rd-person passive", "prefix")
                return IdDeaffixResult(rDi, "verb", l, sMorph + trail, cards, feats, "di_passive")
            }
        }
        return null
    }

    private fun matchBerTerStem(
        stem: String,
        suf: String,
        sMorph: List<MorphemePiece>,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        if (stem.startsWith("be") && stem.length >= 5) {
            val bCands = mutableListOf<Pair<String, String>>()
            if (stem == "belajar") bCands += "bel-" to "ajar"
            if (stem.startsWith("ber")) bCands += "ber-" to stem.substring(3)
            if (
                !stem.startsWith("ber") &&
                    (stem[2] == 'r' || "er" in stem.substring(2, minOf(6, stem.length)))
            ) {
                bCands += "be-" to stem.substring(2)
            }
            for ((blbl, rB) in bCands) {
                if (!hasRoot(rB)) continue
                cards += "$lang:affix:ber"
                feats["voice"] = "mid_intr"
                val l = lead + MorphemePiece(blbl, "intransitive / having", "prefix")
                return IdDeaffixResult(rB, "verb", l, sMorph + trail, cards, feats, "ber_verb")
            }
        }
        if (stem.startsWith("ter") && stem.length >= 5 && hasRoot(stem.substring(3))) {
            cards += "$lang:affix:ter"
            feats["prefix"] = "ter-"
            val l = lead + MorphemePiece("ter-", "accidental / stative / -est", "prefix")
            val pos = if (suf.isNotEmpty()) "verb" else ""
            return IdDeaffixResult(
                stem.substring(3),
                pos,
                l,
                sMorph + trail,
                cards,
                feats,
                "ter_form",
            )
        }
        return null
    }

    private fun deaffixNominalAndProclitic(
        w: String,
        hasRoot: (String) -> Boolean,
        protectedRoots: Set<String>,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? =
        deaffixAgentAndProclitic(w, hasRoot, lang, lead, trail, cards, feats)
            ?: deaffixBareSuffix(w, hasRoot, protectedRoots, lang, lead, trail, cards, feats)

    private fun deaffixAgentAndProclitic(
        w: String,
        hasRoot: (String) -> Boolean,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        if (w.startsWith("pe") && w.length >= 5) {
            for (cand in stripMenPenCandidates(w, isPen = true)) {
                if (!hasRoot(cand.root)) continue
                cards += "$lang:affix:peN"
                feats["deriv"] = "agent_peN"
                val l =
                    lead + MorphemePiece(cand.prefixLabel, "doer / tool (${cand.note})", "prefix")
                return IdDeaffixResult(cand.root, "noun", l, trail, cards, feats, "peN_noun")
            }
        }
        if (w in ORDINALS_KE) {
            cards += if (lang == "ms") "ms:affix:ke_peN_an" else "id:affix:ke_an"
            val l = lead + MorphemePiece("ke-", "ordinal (-th)", "prefix")
            return IdDeaffixResult(
                w.substring(2),
                "num",
                l,
                trail,
                cards,
                mapOf("num_type" to "ord"),
                "proclitic",
            )
        }
        if (w == "beberapa") {
            cards += if (lang == "ms") "ms:det:ini_itu" else "id:det:ini_itu"
            val l = lead + MorphemePiece("be-", "redup (‘several’)", "redup")
            return IdDeaffixResult(
                "berapa",
                "det",
                l,
                trail,
                cards,
                mapOf("redup" to "partial"),
                "proclitic",
            )
        }
        val possCid = if (lang == "ms") "ms:clitic:nya_poss" else "id:clitic:poss"
        val proclitics =
            listOf(
                listOf(
                    "se",
                    "one / a / as",
                    if (lang == "ms") "ms:cl:penjodoh" else "id:affix:se",
                    "",
                ),
                listOf("ku", "I (1sg proclitic)", possCid, "verb"),
                listOf("kau", "you (2sg proclitic)", possCid, "verb"),
            )
        for (rule in proclitics) {
            val pcl = rule[0]
            if (w.startsWith(pcl) && w.length >= pcl.length + 3) {
                val rP = w.substring(pcl.length)
                if (hasRoot(rP) || rP in CLOSED_ID) {
                    cards += rule[2]
                    val l = lead + MorphemePiece("$pcl-", rule[1], "prefix")
                    return IdDeaffixResult(rP, rule[3], l, trail, cards, feats, "proclitic")
                }
            }
        }
        return null
    }

    private fun deaffixBareSuffix(
        w: String,
        hasRoot: (String) -> Boolean,
        protectedRoots: Set<String>,
        lang: String,
        lead: List<MorphemePiece>,
        trail: List<MorphemePiece>,
        cards: MutableList<String>,
        feats: MutableMap<String, String>,
    ): IdDeaffixResult? {
        val bareSufs =
            listOf(
                listOf("kan", "causative / benefactive", "$lang:affix:meN_kan", "verb"),
                listOf("in", "Jakarta causative/applicative", "id:affix:meN_kan", "verb"),
                listOf(
                    "an",
                    "nominalizer (result/object)",
                    if (lang == "ms") "ms:affix:ke_peN_an" else "id:affix:peN_an",
                    "noun",
                ),
                listOf("i", "locative / applicative", "$lang:affix:meN_i", "verb"),
            )
        for (rule in bareSufs) {
            val suf = rule[0]
            if (suf == "in" && lang != "id") continue
            if (w.endsWith(suf) && w.length >= suf.length + 3) {
                val rawStem = w.dropLast(suf.length)
                val rS =
                    if (rawStem == "posting" && !hasRoot(rawStem) && hasRoot("pos")) "pos"
                    else rawStem
                if (hasRoot(rS) && w !in protectedRoots) {
                    cards += rule[2]
                    val t = listOf(MorphemePiece("-$suf", rule[1], "suffix")) + trail
                    return IdDeaffixResult(rS, rule[3], lead, t, cards, feats, "suffixed")
                }
            }
        }
        return null
    }

    fun detectConstructionsId(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary
            val sn = foldId(t.raw)
            val sub = p?.subpos.orEmpty()
            val feats = p?.features.orEmpty()
            val lem = p?.lemma.orEmpty()
            if (sn == "yang" && i + 1 < wToks.size) {
                val surfY =
                    if (i > 0) "${wToks[i - 1].raw} yang ${wToks[i + 1].raw}"
                    else "yang ${wToks[i + 1].raw}"
                out +=
                    ClauseBracket(
                        type = "yang_relative_clause",
                        shortLabel = "yang",
                        label = "Relativizer / spotlight clause (yang)",
                        surface = surfY,
                        explanation =
                            "‘yang’ links a relative clause or contrastive modifier to the head noun (or forms ‘the ~ one’).",
                    )
            }
            if (sub == "meN_verb") {
                val assim = feats["assimilation"] ?: "meN-"
                out +=
                    ClauseBracket(
                        type = "men_nasal_assimilation",
                        shortLabel = "meN-",
                        label = "Active meN- verb (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation = "Root ‘$lem’ takes active prefix ($assim).",
                    )
            }
            if (sub == "di_passive") {
                out +=
                    ClauseBracket(
                        type = "passive_di",
                        shortLabel = "di- pass.",
                        label = "3rd-person passive di- (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation = "Attached ‘di-’ puts root ‘$lem’ into passive voice.",
                    )
            }
            if (sub == "circumfix") {
                val cfx = feats["circumfix"] ?: "circumfix"
                out +=
                    ClauseBracket(
                        type = "circumfix_derivation",
                        shortLabel = cfx,
                        label = "Circumfix nominalization (${t.raw} ← $lem)",
                        surface = t.raw,
                        explanation = "Circumfix $cfx derives ‘${t.raw}’ from root ‘$lem’.",
                    )
            }
            if (sub == "reduplication" || feats["redup"] != null) {
                out +=
                    ClauseBracket(
                        type = "reduplication",
                        shortLabel = "kata ulang",
                        label = "Indonesian reduplication (${t.raw})",
                        surface = t.raw,
                        explanation =
                            "Reduplicates root ‘$lem’ for plurality/variety, leisure, or adverbial manner.",
                    )
            }
        }
        return out
    }
}
