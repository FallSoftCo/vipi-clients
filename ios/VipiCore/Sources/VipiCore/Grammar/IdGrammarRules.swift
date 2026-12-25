import Foundation

/// Indonesian (`id`) Austronesian affixation (`meN-` nasal assimilation, circumfixes, clitics,
/// reduplication) & Bahasa Gaul rules. Also exposes `deaffixAustronesian` for Malay (`ms`).
enum IdGrammarRules {
    struct ClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let shortGloss: String
        let subpos: String
        let cardId: String
    }

    struct ChatSpec: Sendable {
        let stdLemma: String
        let pos: String
        let shortGloss: String
        let cardId: String
        let note: String
    }

    struct MenPenCandidate: Sendable {
        let prefixLabel: String
        let root: String
        let note: String
    }

    struct DeaffixResult: Sendable {
        let root: String
        let pos: String
        let lead: [MorphemePiece]
        let trail: [MorphemePiece]
        let cards: [String]
        let features: [String: String]
        let kind: String
    }

    static let tokenRegexId = try! NSRegularExpression(
        pattern:
            #"[A-Za-zÀ-ÿ]++(?:(?:-[A-Za-zÀ-ÿ]++)++|2)?+|[0-9]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegexId = try! NSRegularExpression(pattern: #"^[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++$"#)
    static let phrasePunctRegex = try! NSRegularExpression(pattern: #"[.,!?;:()"'“”]++"#)

    static let protectedRootsId: Set<String> = [
        "terima", "percaya", "mengerti", "sekarang", "selalu", "karena", "tetapi", "bagaimana",
        "kepada", "kemarin", "keluarga", "sekolah", "kereta", "seperti", "sendiri", "sedikit",
        "sebentar", "selamat", "sejuk", "segar", "senang", "sering", "selesai", "semua",
        "setiap", "selatan", "sejarah", "demikian", "dengan", "depan",
        "dekat", "delapan", "dengar", "beli", "belum", "benar", "besar", "besok", "beda", "bebas",
        "berapa", "beras", "berat", "beri", "bersih", "berangkat", "teman", "tempat", "temu",
        "tenang", "tentang", "tentu", "tepat", "terang", "terus", "terbang", "pergi", "perlu",
        "pernah", "pertama", "penting", "penuh", "pekan", "pesan", "pesta", "perempuan", "pulang",
        "punya", "kecil", "kemudian", "kenapa", "kepala", "kerja", "kertas", "keras", "ketika",
        "kirim", "keluar", "meja", "memang", "merah", "mereka", "meski", "meskipun", "minum",
        "minta", "makan", "malam", "malas", "mampu", "mana", "mandi", "manis", "masih", "masuk",
        "masalah", "masyarakat", "matahari", "dinding", "diri", "dokter", "duduk", "dulu", "dunia",
        "hanya", "tanya", "bukan", "jangan", "kapan", "tangan", "hujan", "bulan", "tahun", "jalan",
        "dalam", "kawan", "hewan", "taman", "zaman", "badan", "bahan", "bahkan", "pohon", "hari",
        "pagi", "tadi", "lagi", "kami", "dari", "mari", "cari", "kiri", "kopi", "roti", "topi",
        "kursi", "kunci", "janji", "henti", "arti", "hati", "mati", "nanti", "pasti", "bukti",
        "ganti", "asli", "suami", "istri", "negeri", "menteri", "polisi", "stasiun",
        "perang", "kali", "bagi", "mulai", "orang", "waktu", "masa", "baru", "sama", "lama"
    ]

    static let closedId: [String: ClosedSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], ClosedSpec(pos: $0[1], lemma: $0[2], shortGloss: $0[3], subpos: $0[4], cardId: $0[5])) }
    )

    static let chatGaulId: [String: ChatSpec] = Dictionary(
        uniqueKeysWithValues: V2GrammarPackHelper.parseTableRows(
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
        ).map { ($0[0], ChatSpec(stdLemma: $0[1], pos: $0[2], shortGloss: $0[3], cardId: $0[4], note: $0[5])) }
    )

    static let posFallbackCardsId: [String: String] = [
        "pron": "id:pron:register", "pron_rel": "id:syntax:yang", "part_neg": "id:neg:tidak_bukan_belum",
        "part": "id:clitic:lah_kah", "aux": "id:aux:aspect_modal", "prep": "id:prep:di_ke_dari",
        "det": "id:det:ini_itu", "conj": "id:conj:core", "conj_sub": "id:conj:core",
        "adj": "id:pos:adj", "adv": "id:pos:adv_num", "num": "id:pos:adv_num",
        "intj": "id:pos:adv_num", "verb": "id:pos:verb", "propn": "id:pos:noun", "noun": "id:pos:noun"
    ]

    private static let noKumuRoots: Set<String> = [
        "buku", "tamu", "tetamu", "ilmu", "kamu", "aku", "pintu", "suku", "kuku", "jamu",
        "beku", "ragu", "malu", "lalu", "baru", "biru", "guru", "susu", "batu", "satu",
        "waktu", "bantu", "hantu", "kartu", "sepatu", "temu", "ramu", "palsu"
    ]
    private static let noNyaRoots: Set<String> = ["hanya", "tanya", "punya", "makanya", "pokoknya"]
    private static let ordinalsKe: Set<String> = [
        "kedua", "ketiga", "keempat", "kelima", "keenam", "ketujuh", "kedelapan", "kesembilan", "kesepuluh"
    ]
    private static let affixStarts = ["me", "pe", "ber", "ter", "di", "ke", "se"]
    private static let possCliticStarts = ["se", "me", "di", "ke", "pe", "ber", "ter"]
    private static let affixEnds = ["an", "kan", "i"]
    private static let vowels: Set<Character> = Set("aiueo")
    private static let memPChars: Set<Character> = Set("aiueoylr")
    private static let memBChars: Set<Character> = Set("bfvp")
    private static let menTChars: Set<Character> = Set("aiueor")
    private static let menDChars: Set<Character> = Set("dcjzst")
    private static let sonorantChars: Set<Character> = Set("lrwmn")
    private static let focusClitics: [(String, String)] = [
        ("lah", "focus / polite softener"),
        ("kah", "interrogative focus"),
        ("tah", "wonder / rhetorical Q")
    ]
    private static let possClitics: [(String, String, String)] = [
        ("nya", "his/her/its · ‘the’", "3"),
        ("ku", "my / me (1sg)", "1sg"),
        ("mu", "your / you (2sg)", "2sg")
    ]

    static func normId(_ s: String) -> String {
        s.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
    }

    static func foldId(_ s: String) -> String {
        let lowered = normId(s).lowercased()
        return V2GrammarPackHelper.collapseWhitespace(V2GrammarPackHelper.stripNonSpacingMarks(lowered))
    }

    static func stripMenPenCandidates(_ stem: String, isPen: Bool = false) -> [MenPenCandidate] {
        let p = isPen ? "pe" : "me"
        var out: [MenPenCandidate] = []
        if stem.hasPrefix("\(p)nge") && stem.count >= 6 {
            let r = String(stem.dropFirst(5))
            out.append(MenPenCandidate(prefixLabel: "\(p)nge-", root: r, note: "1-syllable menge-/penge- allomorph"))
            out.append(MenPenCandidate(prefixLabel: "\(p)ng-", root: "ke\(r)", note: "dropped voiceless k-"))
        }
        if stem.hasPrefix("\(p)ny") && stem.count >= 6 {
            let r = String(stem.dropFirst(4))
            out.append(MenPenCandidate(prefixLabel: "\(p)ny-", root: "s\(r)", note: "s → ny nasal assimilation"))
            out.append(MenPenCandidate(prefixLabel: "\(p)-", root: "ny\(r)", note: "ny- sonorant root"))
        }
        if stem.hasPrefix("\(p)ng") && stem.count >= 6 {
            let r = String(stem.dropFirst(4))
            out.append(MenPenCandidate(prefixLabel: "\(p)ng-", root: "k\(r)", note: "k → ng nasal assimilation"))
            out.append(MenPenCandidate(prefixLabel: "\(p)ng-", root: r, note: "meng-/peng- before vowel/g/h"))
        }
        if stem.hasPrefix("\(p)mper") && stem.count >= 8 {
            let r = String(stem.dropFirst(6))
            out.append(MenPenCandidate(prefixLabel: "\(p)mper-", root: r, note: "causative memper-"))
        }
        appendMenMAndNCandidates(stem, p: p, isPen: isPen, out: &out)
        return out
    }

    private static func appendMenMAndNCandidates(
        _ stem: String, p: String, isPen: Bool, out: inout [MenPenCandidate]
    ) {
        if stem.hasPrefix("\(p)m") && stem.count >= 5 {
            let r = String(stem.dropFirst(3))
            if let f = r.first, memPChars.contains(f) {
                out.append(MenPenCandidate(prefixLabel: "\(p)m-", root: "p\(r)", note: "p → m nasal assimilation"))
            }
            if let f = r.first, memBChars.contains(f) {
                out.append(
                    MenPenCandidate(prefixLabel: "\(p)m-", root: r, note: "mem-/pem- before labial b/f/v/p")
                )
            }
            out.append(MenPenCandidate(prefixLabel: "\(p)-", root: "m\(r)", note: "me-/pe- before m- root"))
        }
        if stem.hasPrefix("\(p)n") && stem.count >= 5 && !stem.hasPrefix("\(p)ng") && !stem.hasPrefix("\(p)ny") {
            let r = String(stem.dropFirst(3))
            if let f = r.first, menTChars.contains(f) {
                out.append(MenPenCandidate(prefixLabel: "\(p)n-", root: "t\(r)", note: "t → n nasal assimilation"))
            }
            if let f = r.first, menDChars.contains(f) {
                out.append(
                    MenPenCandidate(
                        prefixLabel: "\(p)n-", root: r, note: "men-/pen- before alveolar/palatal d/c/j/z"
                    )
                )
            }
            out.append(MenPenCandidate(prefixLabel: "\(p)-", root: "n\(r)", note: "me-/pe- before n- root"))
        }
        if stem.hasPrefix(p) && stem.count >= 4 {
            let third = stem[stem.index(stem.startIndex, offsetBy: 2)]
            if sonorantChars.contains(third) {
                out.append(
                    MenPenCandidate(
                        prefixLabel: "\(p)-", root: String(stem.dropFirst(2)),
                        note: "me-/pe- before sonorant l/r/w/m/n"
                    )
                )
            }
        }
        if isPen && stem == "pelajar" {
            out.insert(
                MenPenCandidate(prefixLabel: "pel-", root: "ajar", note: "irregular pel- on ajar (‘student’)"), at: 0
            )
        }
    }

    static func deaffixAustronesian(
        _ norm: String,
        hasRoot: (String) -> Bool,
        protectedRoots: Set<String>,
        lang: String = "id"
    ) -> DeaffixResult? {
        guard norm.count >= 3 && !protectedRoots.contains(norm) && closedId[norm] == nil else { return nil }
        var trail: [MorphemePiece] = []
        let lead: [MorphemePiece] = []
        var cards: [String] = []
        var feats: [String: String] = [:]
        var w = peelFocusClitic(norm, hasRoot: hasRoot, lang: lang, trail: &trail, cards: &cards, feats: &feats)

        // Malay partial CV-schwa reduplication (kata ganda separa) BEFORE -ku/-mu
        let chars = Array(w)
        if lang == "ms" && chars.count >= 5 && chars[1] == "e" && chars[0] == chars[2]
            && !vowels.contains(chars[0]) && !w.contains("-")
        {
            let candR = String(chars.dropFirst(2))
            if hasRoot(candR) {
                cards.append("ms:redup:ganda")
                feats["redup"] = "separa_cv"
                let form = "\(String(chars.prefix(2)))-"
                let rm = MorphemePiece(form: form, gloss: "kata ganda separa (CV→Ce-)", role: "redup")
                return DeaffixResult(
                    root: candR, pos: "noun", lead: lead + [rm], trail: trail,
                    cards: cards, features: feats, kind: "kata_ganda_separa"
                )
            }
        }

        w = peelPossClitic(
            w, hasRoot: hasRoot, protectedRoots: protectedRoots, lang: lang,
            trail: &trail, cards: &cards, feats: &feats
        )

        if isCleanCliticHost(w, trail: trail, lead: lead, hasRoot: hasRoot, protectedRoots: protectedRoots) {
            return DeaffixResult(
                root: w, pos: closedId[w]?.pos ?? "", lead: lead, trail: trail,
                cards: cards, features: feats, kind: "clitic_host"
            )
        }

        return deaffixReduplication(
            w, hasRoot: hasRoot, lang: lang, lead: lead, trail: trail, cards: &cards, feats: &feats
        )
            ?? deaffixCircumfix(
                w, hasRoot: hasRoot, lang: lang, lead: lead, trail: trail, cards: &cards, feats: &feats
            )
            ?? deaffixVerbal(
                w, hasRoot: hasRoot, lang: lang, lead: lead, trail: trail, cards: &cards, feats: &feats
            )
            ?? deaffixNominalAndProclitic(
                w, hasRoot: hasRoot, protectedRoots: protectedRoots, lang: lang,
                lead: lead, trail: trail, cards: &cards, feats: &feats
            )
    }

    private static func peelFocusClitic(
        _ wIn: String, hasRoot: (String) -> Bool, lang: String,
        trail: inout [MorphemePiece], cards: inout [String], feats: inout [String: String]
    ) -> String {
        for (pc, pgl) in focusClitics {
            if pc == "tah" && lang != "ms" { continue }
            if wIn.hasSuffix(pc) && wIn.count >= pc.count + 3 {
                let cand = String(wIn.dropLast(pc.count))
                if hasRoot(cand) || closedId[cand] != nil || cand.count >= 4 {
                    trail.insert(MorphemePiece(form: "-\(pc)", gloss: pgl, role: "clitic"), at: 0)
                    cards.append(lang == "ms" ? "ms:clitic:lah_kah_tah" : "id:clitic:lah_kah")
                    feats["clitic_focus"] = pc
                    return cand
                }
            }
        }
        return wIn
    }

    private static func peelPossClitic(
        _ wIn: String, hasRoot: (String) -> Bool, protectedRoots: Set<String>, lang: String,
        trail: inout [MorphemePiece], cards: inout [String], feats: inout [String: String]
    ) -> String {
        if noNyaRoots.contains(wIn) || noKumuRoots.contains(wIn) { return wIn }
        if protectedRoots.contains(wIn) && trail.isEmpty { return wIn }
        for (ec, egl, ep) in possClitics {
            guard wIn.hasSuffix(ec) && wIn.count >= ec.count + 3 else { continue }
            let cand = String(wIn.dropLast(ec.count))
            let validHyph: Bool
            if let hyph = cand.firstIndex(of: "-") {
                let left = String(cand[..<hyph])
                let right = String(cand[cand.index(after: hyph)...])
                validHyph = left == right || right == "\(left)an"
            } else {
                validHyph = false
            }
            let rootOk = hasRoot(cand) && !((ec == "ku" || ec == "mu") && hasRoot(wIn) && !wIn.contains("-"))
            if rootOk || validHyph || possCliticStarts.contains(where: { cand.hasPrefix($0) }) {
                trail.insert(MorphemePiece(form: "-\(ec)", gloss: egl, role: "clitic"), at: 0)
                cards.append(lang == "ms" ? "ms:clitic:nya_poss" : "id:clitic:poss")
                feats["poss_clitic"] = ep
                return cand
            }
        }
        return wIn
    }

    private static func isCleanCliticHost(
        _ w: String, trail: [MorphemePiece], lead: [MorphemePiece],
        hasRoot: (String) -> Bool, protectedRoots: Set<String>
    ) -> Bool {
        if trail.isEmpty && lead.isEmpty { return false }
        if protectedRoots.contains(w) || closedId[w] != nil { return true }
        return hasRoot(w)
            && !affixStarts.contains(where: { w.hasPrefix($0) })
            && !affixEnds.contains(where: { w.hasSuffix($0) })
            && !w.contains("-")
            && !w.hasSuffix("2")
    }

    private static func deaffixReduplication(
        _ w: String, hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        let rcid = lang == "ms" ? "ms:redup:ganda" : "id:redup:full"
        if w.hasSuffix("2") && w.count >= 4 {
            let base = String(w.dropLast())
            if hasRoot(base) {
                cards.append(rcid)
                feats["redup"] = "chat_2"
                let t = [MorphemePiece(form: "2 (×2)", gloss: "reduplication", role: "redup")] + trail
                return DeaffixResult(
                    root: base, pos: "", lead: lead, trail: t, cards: cards, features: feats, kind: "reduplication"
                )
            }
        }
        guard let hyph = w.firstIndex(of: "-"), hyph > w.startIndex else { return nil }
        let left = String(w[..<hyph])
        let right = String(w[w.index(after: hyph)...])
        if left == right && hasRoot(left) {
            cards.append(rcid)
            feats["redup"] = "full"
            let t = [MorphemePiece(form: "-\(right)", gloss: "reduplication (variety/leisure)", role: "redup")] + trail
            return DeaffixResult(
                root: left, pos: "", lead: lead, trail: t, cards: cards, features: feats, kind: "reduplication"
            )
        }
        if right == "\(left)an" && hasRoot(left) {
            cards.append(contentsOf: [rcid, lang == "ms" ? "ms:affix:ke_peN_an" : "id:affix:peN_an"])
            feats["redup"] = "suffixed_an"
            let t =
                [
                    MorphemePiece(form: "-\(left)", gloss: "redup", role: "redup"),
                    MorphemePiece(form: "-an", gloss: "variety / wish", role: "suffix")
                ] + trail
            return DeaffixResult(
                root: left, pos: "", lead: lead, trail: t, cards: cards, features: feats, kind: "reduplication"
            )
        }
        let prefRules: [(String, String, String)] = [
            ("ber", "intransitive", "\(lang):affix:ber"),
            ("se", "each / as", lang == "id" ? "id:affix:se" : "ms:cl:penjodoh"),
            ("ter", "accidental/stative", "\(lang):affix:ter")
        ]
        for (pref, pgl, pcid) in prefRules where left == pref + right && (hasRoot(right) || hasRoot(left)) {
            cards.append(contentsOf: [pcid, rcid])
            feats["redup"] = "prefixed"
            let l = lead + [MorphemePiece(form: "\(pref)-", gloss: pgl, role: "prefix")]
            let t = [MorphemePiece(form: "-\(right)", gloss: "reduplication", role: "redup")] + trail
            return DeaffixResult(
                root: right, pos: pref == "ber" ? "verb" : "", lead: l, trail: t,
                cards: cards, features: feats, kind: "reduplication"
            )
        }
        for cand in stripMenPenCandidates(left, isPen: false) where cand.root == right && hasRoot(right) {
            cards.append(contentsOf: ["\(lang):affix:meN", rcid])
            feats["redup"] = "men_redup"
            let l = lead + [MorphemePiece(form: cand.prefixLabel, gloss: "active", role: "prefix")]
            let t = [MorphemePiece(form: "-\(right)", gloss: "repetitive/casual", role: "redup")] + trail
            return DeaffixResult(
                root: right, pos: "verb", lead: l, trail: t, cards: cards, features: feats, kind: "reduplication"
            )
        }
        return nil
    }

    private static func deaffixCircumfix(
        _ w: String, hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        guard w.hasSuffix("an") && w.count >= 6 else { return nil }
        let coreAn = String(w.dropLast(2))
        if w.hasPrefix("ke") && coreAn.count >= 3 {
            let rKe = String(coreAn.dropFirst(2))
            if hasRoot(rKe) {
                cards.append(lang == "ms" ? "ms:affix:ke_peN_an" : "id:affix:ke_an")
                feats["circumfix"] = "ke-...-an"
                let l = lead + [MorphemePiece(form: "ke-", gloss: "abstract / state", role: "circumfix")]
                let t = [MorphemePiece(form: "-an", gloss: "nominalizer", role: "circumfix")] + trail
                return DeaffixResult(
                    root: rKe, pos: "noun", lead: l, trail: t, cards: cards, features: feats, kind: "circumfix"
                )
            }
        }
        if w.hasPrefix("pe") {
            let penCid = lang == "ms" ? "ms:affix:ke_peN_an" : "id:affix:peN_an"
            if w.hasPrefix("per") && coreAn.count >= 4 {
                let rPer = String(coreAn.dropFirst(3))
                if hasRoot(rPer) {
                    cards.append(penCid)
                    feats["circumfix"] = "per-...-an"
                    let l = lead + [MorphemePiece(form: "per-", gloss: "affair / place", role: "circumfix")]
                    let t = [MorphemePiece(form: "-an", gloss: "nominalizer", role: "circumfix")] + trail
                    return DeaffixResult(
                        root: rPer, pos: "noun", lead: l, trail: t, cards: cards, features: feats, kind: "circumfix"
                    )
                }
            }
            if w == "pelajaran" && hasRoot("ajar") {
                cards.append(penCid)
                let l = lead + [MorphemePiece(form: "pel-", gloss: "study", role: "circumfix")]
                let t = [MorphemePiece(form: "-an", gloss: "lesson", role: "circumfix")] + trail
                return DeaffixResult(
                    root: "ajar", pos: "noun", lead: l, trail: t,
                    cards: cards, features: ["circumfix": "pel-...-an"], kind: "circumfix"
                )
            }
            for cand in stripMenPenCandidates(coreAn, isPen: true) where hasRoot(cand.root) {
                cards.append(penCid)
                feats["circumfix"] = "peN-...-an"
                let piece = MorphemePiece(
                    form: cand.prefixLabel, gloss: "process (\(cand.note))", role: "circumfix"
                )
                let l = lead + [piece]
                let t = [MorphemePiece(form: "-an", gloss: "nominalizer", role: "circumfix")] + trail
                return DeaffixResult(
                    root: cand.root, pos: "noun", lead: l, trail: t, cards: cards, features: feats, kind: "circumfix"
                )
            }
        }
        return nil
    }

    private static func deaffixVerbal(
        _ w: String, hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        var sufTrials: [(String, String, String)] = [("", "", "")]
        if w.hasSuffix("kan") && w.count >= 6 {
            sufTrials.insert(("kan", "causative / benefactive", "kan"), at: 0)
        } else if lang == "id" && w.hasSuffix("in") && w.count >= 5 {
            sufTrials.insert(("in", "colloquial causative/applicative (-kan/-i)", "kan"), at: 0)
        } else if w.hasSuffix("i") && w.count >= 5 && !w.hasSuffix("ai") && !w.hasSuffix("oi") && !w.hasSuffix("ui") {
            sufTrials.insert(("i", "locative / applicative", "i"), at: 0)
        }
        for (suf, sgl, skind) in sufTrials {
            let stem = suf.isEmpty ? w : String(w.dropLast(suf.count))
            let sMorph = suf.isEmpty ? [] : [MorphemePiece(form: "-\(suf)", gloss: sgl, role: "suffix")]
            if let hit = matchMeNDiStem(
                stem, skind: skind, sMorph: sMorph, hasRoot: hasRoot, lang: lang,
                lead: lead, trail: trail, cards: &cards, feats: &feats
            ) {
                return hit
            }
            if let hit = matchBerTerStem(
                stem, suf: suf, sMorph: sMorph, hasRoot: hasRoot, lang: lang,
                lead: lead, trail: trail, cards: &cards, feats: &feats
            ) {
                return hit
            }
        }
        return nil
    }

    private static func matchMeNDiStem(
        _ stem: String, skind: String, sMorph: [MorphemePiece],
        hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        if stem.hasPrefix("me") && stem.count >= 4 {
            for cand in stripMenPenCandidates(stem, isPen: false) where hasRoot(cand.root) {
                let vcid: String
                if skind == "kan" {
                    vcid = "\(lang):affix:meN_kan"
                } else if skind == "i" {
                    vcid = "\(lang):affix:meN_i"
                } else {
                    vcid = "\(lang):affix:meN"
                }
                cards.append(vcid)
                if !skind.isEmpty && !cards.contains("\(lang):affix:meN") { cards.append("\(lang):affix:meN") }
                feats["voice"] = "act"
                feats["assimilation"] = cand.note
                let l = lead + [MorphemePiece(form: cand.prefixLabel, gloss: "active (\(cand.note))", role: "prefix")]
                return DeaffixResult(
                    root: cand.root, pos: "verb", lead: l, trail: sMorph + trail,
                    cards: cards, features: feats, kind: "meN_verb"
                )
            }
        }
        let dcid = lang == "ms" ? "ms:affix:di_kena" : "id:affix:di"
        if stem.hasPrefix("diper") && stem.count >= 7 && hasRoot(String(stem.dropFirst(5))) {
            cards.append(dcid)
            feats["voice"] = "pass"
            let l = lead + [MorphemePiece(form: "diper-", gloss: "passive causative", role: "prefix")]
            return DeaffixResult(
                root: String(stem.dropFirst(5)), pos: "verb", lead: l, trail: sMorph + trail,
                cards: cards, features: feats, kind: "di_passive"
            )
        }
        if stem.hasPrefix("di") && stem.count >= 4 {
            let rawDi = String(stem.dropFirst(2))
            let rDi = (rawDi == "ketahu" && skind == "i") ? "tahu" : rawDi
            if hasRoot(rDi) {
                cards.append(dcid)
                feats["voice"] = "pass"
                let l = lead + [MorphemePiece(form: "di-", gloss: "3rd-person passive", role: "prefix")]
                return DeaffixResult(
                    root: rDi, pos: "verb", lead: l, trail: sMorph + trail,
                    cards: cards, features: feats, kind: "di_passive"
                )
            }
        }
        return nil
    }

    private static func matchBerTerStem(
        _ stem: String, suf: String, sMorph: [MorphemePiece],
        hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        if stem.hasPrefix("be") && stem.count >= 5 {
            var bCands: [(String, String)] = []
            if stem == "belajar" { bCands.append(("bel-", "ajar")) }
            if stem.hasPrefix("ber") { bCands.append(("ber-", String(stem.dropFirst(3)))) }
            if !stem.hasPrefix("ber") {
                let tail = String(stem.dropFirst(2))
                if tail.hasPrefix("r") || String(tail.prefix(4)).contains("er") {
                    bCands.append(("be-", tail))
                }
            }
            for (blbl, rB) in bCands where hasRoot(rB) {
                cards.append("\(lang):affix:ber")
                feats["voice"] = "mid_intr"
                let l = lead + [MorphemePiece(form: blbl, gloss: "intransitive / having", role: "prefix")]
                return DeaffixResult(
                    root: rB, pos: "verb", lead: l, trail: sMorph + trail,
                    cards: cards, features: feats, kind: "ber_verb"
                )
            }
        }
        if stem.hasPrefix("ter") && stem.count >= 5 && hasRoot(String(stem.dropFirst(3))) {
            cards.append("\(lang):affix:ter")
            feats["prefix"] = "ter-"
            let l = lead + [MorphemePiece(form: "ter-", gloss: "accidental / stative / -est", role: "prefix")]
            return DeaffixResult(
                root: String(stem.dropFirst(3)), pos: suf.isEmpty ? "" : "verb", lead: l, trail: sMorph + trail,
                cards: cards, features: feats, kind: "ter_form"
            )
        }
        return nil
    }

    private static func deaffixNominalAndProclitic(
        _ w: String, hasRoot: (String) -> Bool, protectedRoots: Set<String>, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        if let hit = deaffixAgentAndProclitic(
            w, hasRoot: hasRoot, lang: lang, lead: lead, trail: trail, cards: &cards, feats: &feats
        ) {
            return hit
        }
        return deaffixBareSuffix(
            w, hasRoot: hasRoot, protectedRoots: protectedRoots, lang: lang,
            lead: lead, trail: trail, cards: &cards, feats: &feats
        )
    }

    private static func deaffixAgentAndProclitic(
        _ w: String, hasRoot: (String) -> Bool, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        if w.hasPrefix("pe") && w.count >= 5 {
            for cand in stripMenPenCandidates(w, isPen: true) where hasRoot(cand.root) {
                cards.append("\(lang):affix:peN")
                feats["deriv"] = "agent_peN"
                let piece = MorphemePiece(
                    form: cand.prefixLabel, gloss: "doer / tool (\(cand.note))", role: "prefix"
                )
                let l = lead + [piece]
                return DeaffixResult(
                    root: cand.root, pos: "noun", lead: l, trail: trail, cards: cards, features: feats, kind: "peN_noun"
                )
            }
        }
        if ordinalsKe.contains(w) {
            cards.append(lang == "ms" ? "ms:affix:ke_peN_an" : "id:affix:ke_an")
            let l = lead + [MorphemePiece(form: "ke-", gloss: "ordinal (-th)", role: "prefix")]
            return DeaffixResult(
                root: String(w.dropFirst(2)), pos: "num", lead: l, trail: trail,
                cards: cards, features: ["num_type": "ord"], kind: "proclitic"
            )
        }
        if w == "beberapa" {
            cards.append(lang == "ms" ? "ms:det:ini_itu" : "id:det:ini_itu")
            let l = lead + [MorphemePiece(form: "be-", gloss: "redup (‘several’)", role: "redup")]
            return DeaffixResult(
                root: "berapa", pos: "det", lead: l, trail: trail,
                cards: cards, features: ["redup": "partial"], kind: "proclitic"
            )
        }
        let possCid = lang == "ms" ? "ms:clitic:nya_poss" : "id:clitic:poss"
        let proclitics: [(String, String, String, String)] = [
            ("se", "one / a / as", lang == "ms" ? "ms:cl:penjodoh" : "id:affix:se", ""),
            ("ku", "I (1sg proclitic)", possCid, "verb"),
            ("kau", "you (2sg proclitic)", possCid, "verb")
        ]
        for (pcl, pgl, pcid, ppos) in proclitics where w.hasPrefix(pcl) && w.count >= pcl.count + 3 {
            let rP = String(w.dropFirst(pcl.count))
            if hasRoot(rP) || closedId[rP] != nil {
                cards.append(pcid)
                let l = lead + [MorphemePiece(form: "\(pcl)-", gloss: pgl, role: "prefix")]
                return DeaffixResult(
                    root: rP, pos: ppos, lead: l, trail: trail, cards: cards, features: feats, kind: "proclitic"
                )
            }
        }
        return nil
    }

    private static func deaffixBareSuffix(
        _ w: String, hasRoot: (String) -> Bool, protectedRoots: Set<String>, lang: String,
        lead: [MorphemePiece], trail: [MorphemePiece],
        cards: inout [String], feats: inout [String: String]
    ) -> DeaffixResult? {
        let anCid = lang == "ms" ? "ms:affix:ke_peN_an" : "id:affix:peN_an"
        let bareSufs: [(String, String, String, String)] = [
            ("kan", "causative / benefactive", "\(lang):affix:meN_kan", "verb"),
            ("in", "Jakarta causative/applicative", "id:affix:meN_kan", "verb"),
            ("an", "nominalizer (result/object)", anCid, "noun"),
            ("i", "locative / applicative", "\(lang):affix:meN_i", "verb")
        ]
        for (suf, sgl, scid, spos) in bareSufs {
            if suf == "in" && lang != "id" { continue }
            guard w.hasSuffix(suf) && w.count >= suf.count + 3 else { continue }
            let rawStem = String(w.dropLast(suf.count))
            let rS = (rawStem == "posting" && !hasRoot(rawStem) && hasRoot("pos")) ? "pos" : rawStem
            if hasRoot(rS) && !protectedRoots.contains(w) {
                cards.append(scid)
                let t = [MorphemePiece(form: "-\(suf)", gloss: sgl, role: "suffix")] + trail
                return DeaffixResult(
                    root: rS, pos: spos, lead: lead, trail: t, cards: cards, features: feats, kind: "suffixed"
                )
            }
        }
        return nil
    }

    static func detectConstructionsId(_ wToks: [UniversalToken]) -> [ClauseBracket] {
        var out: [ClauseBracket] = []
        for (i, t) in wToks.enumerated() {
            let p = t.primary
            let sn = foldId(t.raw)
            let sub = p?.subpos ?? ""
            let feats = p?.features ?? [:]
            let lem = p?.lemma ?? ""
            if sn == "yang" && i + 1 < wToks.count {
                let surfY = i > 0 ? "\(wToks[i - 1].raw) yang \(wToks[i + 1].raw)" : "yang \(wToks[i + 1].raw)"
                let yangExpl =
                    "‘yang’ links a relative clause or contrastive modifier to the head noun (or forms ‘the ~ one’)."
                out.append(
                    ClauseBracket(
                        type: "yang_relative_clause", shortLabel: "yang",
                        label: "Relativizer / spotlight clause (yang)", surface: surfY,
                        explanation: yangExpl
                    )
                )
            }
            if sub == "meN_verb" {
                let assim = feats["assimilation"] ?? "meN-"
                out.append(
                    ClauseBracket(
                        type: "men_nasal_assimilation", shortLabel: "meN-",
                        label: "Active meN- verb (\(t.raw) ← \(lem))", surface: t.raw,
                        explanation: "Root ‘\(lem)’ takes active prefix (\(assim))."
                    )
                )
            }
            if sub == "di_passive" {
                out.append(
                    ClauseBracket(
                        type: "passive_di", shortLabel: "di- pass.",
                        label: "3rd-person passive di- (\(t.raw) ← \(lem))", surface: t.raw,
                        explanation: "Attached ‘di-’ puts root ‘\(lem)’ into passive voice."
                    )
                )
            }
            if sub == "circumfix" {
                let cfx = feats["circumfix"] ?? "circumfix"
                out.append(
                    ClauseBracket(
                        type: "circumfix_derivation", shortLabel: cfx,
                        label: "Circumfix nominalization (\(t.raw) ← \(lem))", surface: t.raw,
                        explanation: "Circumfix \(cfx) derives ‘\(t.raw)’ from root ‘\(lem)’."
                    )
                )
            }
            if sub == "reduplication" || feats["redup"] != nil {
                out.append(
                    ClauseBracket(
                        type: "reduplication", shortLabel: "kata ulang",
                        label: "Indonesian reduplication (\(t.raw))", surface: t.raw,
                        explanation: "Reduplicates root ‘\(lem)’ for plurality/variety, leisure, or adverbial manner."
                    )
                )
            }
        }
        return out
    }
}
