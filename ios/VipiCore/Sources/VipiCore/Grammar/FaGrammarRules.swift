import Foundation

/// Static Persian/Farsi (`fa`) orthographic normalization, ZWNJ handling, verb stems, and Tehrani rules.
enum FaGrammarRules {
    struct FaVerbEnding: Sendable {
        let ending: String
        let per: String
        let num: String
        let label: String
        let isColloq: Bool
        let rom: String
    }

    struct FaEncliticPron: Sendable {
        let suffix: String
        let gloss: String
        let per: String
        let num: String
        let isColloq: Bool
        let rom: String
    }

    struct FaCoreVerb: Sendable {
        let lemma: String
        let pastStem: String
        let litPresStems: [String]
        let colPresStems: [String]
        let gloss: String
    }

    struct FaSpokenPrepClitic: Sendable {
        let prepLem: String
        let prepGloss: String
        let sufGloss: String
        let reading: String
        let per: String
        let num: String
    }

    struct FaClosedSpec: Sendable {
        let pos: String
        let lemma: String
        let gloss: String
        let reading: String
        let subpos: String
        let cardId: String
    }

    static let zwnjChar: Character = "\u{200C}"
    static let zwnj = "\u{200C}"
    private static let faLetter =
        #"[\u0621-\u065F\u0670-\u06D3\u06D5-\u06EF\u06FA-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"#

    static let tokenRegex = try! NSRegularExpression(
        pattern: #"[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]++|[0-9۰-۹٠-٩]++(?:[.,٫][0-9۰-۹٠-٩]++)*+|"#
            + faLetter + #"++(?:\u200c"# + faLetter + #"++)*+|[A-Za-z0-9]++|\s++|."#,
        options: [.dotMatchesLineSeparators]
    )
    static let punctRegex = try! NSRegularExpression(pattern: #"^[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]+$"#)
    static let numRegex = try! NSRegularExpression(pattern: #"^[0-9۰-۹٠-٩]+(?:[.,٫][0-9۰-۹٠-٩]+)*$"#)
    static let faCharRegex = try! NSRegularExpression(pattern: #"[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"#)
    private static let harakatRegex = try! NSRegularExpression(
        pattern: #"[\u0610-\u061A\u064B-\u0653\u0655-\u065F\u0670\u06D6-\u06ED]"#
    )
    private static let multiZwnjRegex = try! NSRegularExpression(pattern: #"\u200c+"#)

    static let presEndings: [FaVerbEnding] = [
        FaVerbEnding(ending: "یم", per: "1", num: "pl", label: "1pl", isColloq: false, rom: "im"),
        FaVerbEnding(ending: "ید", per: "2", num: "pl", label: "2pl", isColloq: false, rom: "id"),
        FaVerbEnding(ending: "ین", per: "2", num: "pl", label: "2pl (spoken)", isColloq: true, rom: "in"),
        FaVerbEnding(ending: "ند", per: "3", num: "pl", label: "3pl", isColloq: false, rom: "and"),
        FaVerbEnding(ending: "م", per: "1", num: "sg", label: "1sg", isColloq: false, rom: "am"),
        FaVerbEnding(ending: "ی", per: "2", num: "sg", label: "2sg", isColloq: false, rom: "i"),
        FaVerbEnding(ending: "د", per: "3", num: "sg", label: "3sg", isColloq: false, rom: "ad"),
        FaVerbEnding(ending: "ه", per: "3", num: "sg", label: "3sg (spoken)", isColloq: true, rom: "e"),
        FaVerbEnding(ending: "ن", per: "3", num: "pl", label: "3pl (spoken)", isColloq: true, rom: "an")
    ]

    static let pastEndings: [FaVerbEnding] = [
        FaVerbEnding(ending: "یم", per: "1", num: "pl", label: "1pl", isColloq: false, rom: "im"),
        FaVerbEnding(ending: "ید", per: "2", num: "pl", label: "2pl", isColloq: false, rom: "id"),
        FaVerbEnding(ending: "ین", per: "2", num: "pl", label: "2pl (spoken)", isColloq: true, rom: "in"),
        FaVerbEnding(ending: "ند", per: "3", num: "pl", label: "3pl", isColloq: false, rom: "and"),
        FaVerbEnding(ending: "م", per: "1", num: "sg", label: "1sg", isColloq: false, rom: "am"),
        FaVerbEnding(ending: "ی", per: "2", num: "sg", label: "2sg", isColloq: false, rom: "i"),
        FaVerbEnding(ending: "ن", per: "3", num: "pl", label: "3pl (spoken)", isColloq: true, rom: "an"),
        FaVerbEnding(ending: "", per: "3", num: "sg", label: "3sg", isColloq: false, rom: "")
    ]

    static let perfCopulas: [(cop: String, per: String, num: String, label: String)] = [
        ("ام", "1", "sg", "1sg perf."), ("ای", "2", "sg", "2sg perf."), ("است", "3", "sg", "3sg perf."),
        ("ایم", "1", "pl", "1pl perf."), ("اید", "2", "pl", "2pl perf."), ("اند", "3", "pl", "3pl perf.")
    ]
    static let perfCopulaMap: [String: (per: String, num: String, label: String)] = Dictionary(
        uniqueKeysWithValues: perfCopulas.map { ($0.cop, ($0.per, $0.num, $0.label)) }
    )

    static let encliticPron: [FaEncliticPron] = [
        FaEncliticPron(suffix: "مان", gloss: "our / us", per: "1", num: "pl", isColloq: false, rom: "emân"),
        FaEncliticPron(suffix: "مون", gloss: "our / us (spoken)", per: "1", num: "pl", isColloq: true, rom: "emun"),
        FaEncliticPron(suffix: "تان", gloss: "your / you", per: "2", num: "pl", isColloq: false, rom: "etân"),
        FaEncliticPron(suffix: "تون", gloss: "your / you (spoken)", per: "2", num: "pl", isColloq: true, rom: "etun"),
        FaEncliticPron(suffix: "شان", gloss: "their / them", per: "3", num: "pl", isColloq: false, rom: "eshân"),
        FaEncliticPron(
            suffix: "شون", gloss: "their / them (spoken)", per: "3", num: "pl", isColloq: true, rom: "eshun"),
        FaEncliticPron(suffix: "ام", gloss: "my / me", per: "1", num: "sg", isColloq: false, rom: "am"),
        FaEncliticPron(suffix: "ات", gloss: "your / you", per: "2", num: "sg", isColloq: false, rom: "at"),
        FaEncliticPron(suffix: "اش", gloss: "his / her / its", per: "3", num: "sg", isColloq: false, rom: "ash"),
        FaEncliticPron(suffix: "م", gloss: "my / me", per: "1", num: "sg", isColloq: false, rom: "am"),
        FaEncliticPron(suffix: "ت", gloss: "your / you", per: "2", num: "sg", isColloq: false, rom: "at"),
        FaEncliticPron(suffix: "ش", gloss: "his / her / its", per: "3", num: "sg", isColloq: false, rom: "ash")
    ]

    static let coreVerbsList: [FaCoreVerb] = {
        let raw = """
            کردن|کرد|کن|کن|do / make
            شدن|شد|شو|ش|become
            بودن|بود|باش;هست|باش;هست|be
            داشتن|داشت|دار|دار|have
            خواستن|خواست|خواه|خوا|want
            رفتن|رفت|رو|ر|go
            آمدن|آمد|آی;آ|آ;یا|come
            اومدن|اومد|آ|آ|come (spoken)
            گفتن|گفت|گوی;گو|گ|say / tell
            دیدن|دید|بین|بین|see
            دادن|داد|ده|د|give
            گرفتن|گرفت|گیر|گیر|take / get
            زدن|زد|زن|زن|hit / speak / play
            خوردن|خورد|خور|خور|eat / drink
            خواندن|خواند|خوان|خون|read / study / sing
            دانستن|دانست|دان|دون|know
            توانستن|توانست|توان|تون|can / be able
            نوشتن|نوشت|نویس|نویس|write
            آوردن|آورد|آور|آر|bring
            بردن|برد|بر|بر|take / carry / win
            خریدن|خرید|خر|خر|buy
            فروختن|فروخت|فروش|فروش|sell
            نشستن|نشست|نشین|شین|sit
            گذاشتن|گذاشت|گذار|ذار|put / allow
            رسیدن|رسید|رس|رس|arrive / reach
            شناختن|شناخت|شناس|شناس|know / recognize
            ساختن|ساخت|ساز|ساز|build / make
            پختن|پخت|پز|پز|cook
            بستن|بست|بند|بند|close / tie
            باز کردن|باز کرد|باز کن|باز کن|open
            شنیدن|شنید|شنو|شنو|hear
            پرسیدن|پرسید|پرس|پرس|ask
            فرستادن|فرستاد|فرست|فرست|send
            ماندن|ماند|مان|مون|stay / remain
            برگشتن|برگشت|برگرد|برگرد|return
            ایستادن|ایستاد|ایست|وایس|stand / stop
            فهمیدن|فهمید|فهم|فهم|understand
            خوابیدن|خوابید|خواب|خواب|sleep
            ترسیدن|ترسید|ترس|ترس|fear
            عاشق شدن|عاشق شد|عاشق شو|عاشق ش|fall in love
            """
        return V2GrammarPackHelper.parseTableRows(raw).compactMap { c in
            guard c.count == 5 else { return nil }
            return FaCoreVerb(
                lemma: c[0], pastStem: c[1],
                litPresStems: c[2].components(separatedBy: ";"),
                colPresStems: c[3].components(separatedBy: ";"),
                gloss: c[4]
            )
        }
    }()

    static let coreVerbs: [String: FaCoreVerb] = Dictionary(uniqueKeysWithValues: coreVerbsList.map { ($0.lemma, $0) })

    static let lightVerbsFa: [String: String] = [
        "کردن": "fa:verb:light_kardan", "شدن": "fa:verb:light_shodan", "زدن": "fa:verb:light_other",
        "دادن": "fa:verb:light_other", "گرفتن": "fa:verb:light_other", "داشتن": "fa:verb:light_other",
        "کشیدن": "fa:verb:light_other", "خوردن": "fa:verb:light_other", "آوردن": "fa:verb:light_other",
        "بردن": "fa:verb:light_other"
    ]

    static let spokenPrepCliticsFa: [String: FaSpokenPrepClitic] = {
        let raw = """
            برام|برای|for|1sg (me)|barâm|1|sg
            برات|برای|for|2sg (you)|barât|2|sg
            براش|برای|for|3sg (him/her)|barâsh|3|sg
            برامون|برای|for|1pl (us)|barâmun|1|pl
            براتون|برای|for|2pl (you)|barâtun|2|pl
            براشون|برای|for|3pl (them)|barâshun|3|pl
            برایم|برای|for|1sg (me)|barâyam|1|sg
            برایت|برای|for|2sg (you)|barâyat|2|sg
            برایش|برای|for|3sg (him/her)|barâyash|3|sg
            بهم|به|to|1sg (me)|behem|1|sg
            بهت|به|to|2sg (you)|behet|2|sg
            بهش|به|to|3sg (him/her)|behesh|3|sg
            بهمون|به|to|1pl (us)|behemun|1|pl
            بهتون|به|to|2pl (you)|behetun|2|pl
            بهشون|به|to|3pl (them)|beheshun|3|pl
            ازم|از|from|1sg (me)|azam|1|sg
            ازت|از|from|2sg (you)|azat|2|sg
            ازش|از|from|3sg (him/her)|azash|3|sg
            ازمون|از|from|1pl (us)|azemun|1|pl
            ازتون|از|from|2pl (you)|azetun|2|pl
            ازشون|از|from|3pl (them)|azeshun|3|pl
            باهام|با|with|1sg (me)|bâhâm|1|sg
            باهات|با|with|2sg (you)|bâhât|2|sg
            باهاش|با|with|3sg (him/her)|bâhâsh|3|sg
            باهامون|با|with|1pl (us)|bâhâmun|1|pl
            توش|توی|inside|3sg (it)|tush|3|sg
            منو|من|me|spoken را (DO)|mano|1|sg
            توئه|تو|you|is (spoken)|to-e|2|sg
            """
        var out: [String: FaSpokenPrepClitic] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = FaSpokenPrepClitic(
                prepLem: c[1], prepGloss: c[2], sufGloss: c[3], reading: c[4], per: c[5], num: c[6])
        }
        return out
    }()

    static let closedFa: [String: FaClosedSpec] = {
        let raw = """
            من|pron|من|I / me|man|1sg|fa:pron:core
            تو|pron|تو|you (informal)|to|2sg|fa:pron:core
            او|pron|او|he / she|u|3sg|fa:pron:core
            وی|pron|وی|he / she (formal)|vey|3sg formal|fa:pron:core
            ما|pron|ما|we / us|mâ|1pl|fa:pron:core
            شما|pron|شما|you (polite / pl.)|shomâ|2pl|fa:pron:core
            آنها|pron|آن|they / those|ânhâ|3pl|fa:pron:core
            اونها|pron|آن|they / those (spoken)|unhâ|3pl spoken|fa:reg:tehrani
            اونا|pron|آن|they (spoken)|unâ|3pl spoken|fa:reg:tehrani
            ایشان|pron|ایشان|they / he-she (hon.)|ishân|3pl hon.|fa:pron:core
            خود|pron|خود|self / one’s own|khod|refl|fa:pron:core
            خودم|pron|خود|myself / my own|khodam|1sg refl|fa:pron:core
            خودت|pron|خود|yourself / your own|khodat|2sg refl|fa:pron:core
            خودش|pron|خود|himself / herself|khodash|3sg refl|fa:pron:core
            این|det|این|this|in|dem|fa:pron:core
            آن|det|آن|that|ân|dem|fa:pron:core
            اون|pron|آن|that / he / she (spoken)|un|spoken|fa:reg:tehrani
            هر|det|هر|every / each|har||fa:pron:core
            همه|pron|همه|all / everyone|hame||fa:pron:core
            هیچ|det|هیچ|no / any (neg.)|hich|neg|fa:verb:na_neg
            چند|det|چند|several / how many|chand||fa:pos:propn_num
            چه|pron|چه|what|che|q|fa:pron:core
            چی|pron|چه|what (spoken)|chi|q spoken|fa:reg:tehrani
            کی|pron|کی|who / when|ki / key|q|fa:pron:core
            کجا|adv|کجا|where|kojâ|q|fa:pos:adv
            کجاست|adv|کجا|where is…?|kojâst|q+copula|fa:clitic:copula
            چرا|adv|چرا|why / yes-indeed!|cherâ|q|fa:pos:adv
            چطور|adv|چطور|how|chetor|q|fa:pos:adv
            چطوری|adv|چطور|how are you? (2sg)|chetori|چطور+ی|fa:clitic:copula
            چطورید|adv|چطور|how are you? (polite)|chetorid|چطور+ید|fa:clitic:copula
            کجایی|adv|کجا|where are you? (2sg)|kojâyi|کجا+یی|fa:clitic:copula
            آیا|part|آیا|whether / yes-no Q|âyâ|q formal|fa:pos:adv
            را|part|را|DO (specific)|râ|obj marker|fa:postp:ra
            در|prep|در|in / at / door|dar||fa:prep:core
            به|prep|به|to / at|be||fa:prep:core
            از|prep|از|from / of / than|az||fa:prep:core
            با|prep|با|with|bâ||fa:prep:core
            برای|prep|برای|for|barâ-ye||fa:prep:core
            تا|prep|تا|until / up to / counter|tâ||fa:prep:core
            بر|prep|بر|on / upon|bar||fa:prep:core
            بی|prep|بی|without|bi||fa:prep:core
            بدون|prep|بدون|without|bedun-e||fa:prep:core
            روی|prep|روی|on / on top of|ru-ye|ezafe prep|fa:prep:core
            زیر|prep|زیر|under|zir-e|ezafe prep|fa:prep:core
            کنار|prep|کنار|next to / beside|kenâr-e|ezafe prep|fa:prep:core
            نزدیک|prep|نزدیک|near|nazdik-e|ezafe prep|fa:prep:core
            توی|prep|توی|in / inside (spoken)|tu-ye|spoken prep|fa:reg:tehrani
            و|conj|و|and|va / -o-||fa:conj:core
            که|conj_sub|که|that / who / which|ke||fa:conj:core
            اما|conj|اما|but / however|ammâ||fa:conj:core
            ولی|conj|ولی|but|vali||fa:conj:core
            یا|conj|یا|or|yâ||fa:conj:core
            اگر|conj_sub|اگر|if|agar||fa:conj:core
            اگه|conj_sub|اگر|if (spoken)|age|spoken|fa:reg:tehrani
            چون|conj_sub|چون|because / as|chon||fa:conj:core
            وقتی|conj_sub|وقتی|when|vaqti||fa:conj:core
            است|aux|بودن|is|ast|3sg copula|fa:clitic:copula
            هست|aux|بودن|is / there is|hast|3sg exist.|fa:clitic:copula
            هستم|aux|بودن|I am|hastam|1sg pres|fa:clitic:copula
            هستی|aux|بودن|you are|hasti|2sg pres|fa:clitic:copula
            هستیم|aux|بودن|we are|hastim|1pl pres|fa:clitic:copula
            هستید|aux|بودن|you are (polite/pl)|hastid|2pl pres|fa:clitic:copula
            هستند|aux|بودن|they are|hastand|3pl pres|fa:clitic:copula
            نیست|aux|بودن|is not / isn’t there|nist|3sg neg|fa:clitic:copula
            نیستم|aux|بودن|I am not|nistam|1sg neg|fa:clitic:copula
            بود|aux|بودن|was|bud|3sg past|fa:tense:PST
            بودم|aux|بودن|I was|budam|1sg past|fa:tense:PST
            بودیم|aux|بودن|we were|budim|1pl past|fa:tense:PST
            بودند|aux|بودن|they were|budand|3pl past|fa:tense:PST
            باش|aux|بودن|be! (imp.)|bâsh|2sg imp|fa:verb:be_prefix
            باشم|aux|بودن|be (1sg subj.)|bâsham|1sg subj|fa:verb:be_prefix
            باشی|aux|بودن|be (2sg subj.)|bâshi|2sg subj|fa:verb:be_prefix
            باشد|aux|بودن|be (3sg subj.)|bâshad|3sg subj|fa:verb:be_prefix
            باشید|aux|بودن|be (2pl subj./imp.)|bâshid|2pl subj|fa:verb:be_prefix
            دارم|verb|داشتن|I have / am ~ing|dâram|1sg pres|fa:verb:light_other
            داری|verb|داشتن|you have / are ~ing|dâri|2sg pres|fa:verb:light_other
            دارد|verb|داشتن|has / is ~ing|dârad|3sg pres|fa:verb:light_other
            داره|verb|داشتن|has / is ~ing (spoken)|dâre|3sg spoken|fa:reg:tehrani
            داریم|verb|داشتن|we have|dârim|1pl pres|fa:verb:light_other
            دارید|verb|داشتن|you have (pl/polite)|dârid|2pl pres|fa:verb:light_other
            دارند|verb|داشتن|they have|dârand|3pl pres|fa:verb:light_other
            ندارم|verb|داشتن|I don’t have|nadâram|1sg neg|fa:verb:na_neg
            ندارد|verb|داشتن|doesn’t have|nadârad|3sg neg|fa:verb:na_neg
            نداره|verb|داشتن|doesn’t have (spoken)|nadâre|3sg neg spoken|fa:reg:tehrani
            خواهم|aux|خواستن|I will (formal fut.)|khâham|1sg fut aux|fa:tense:FUT
            خواهی|aux|خواستن|you will (formal fut.)|khâhi|2sg fut aux|fa:tense:FUT
            خواهد|aux|خواستن|will (3sg formal fut.)|khâhad|3sg fut aux|fa:tense:FUT
            خواهیم|aux|خواستن|we will (formal fut.)|khâhim|1pl fut aux|fa:tense:FUT
            خواهید|aux|خواستن|you will (2pl fut.)|khâhid|2pl fut aux|fa:tense:FUT
            خواهند|aux|خواستن|they will (formal fut.)|khâhand|3pl fut aux|fa:tense:FUT
            نخواهم|aux|خواستن|I will not (formal fut.)|nakhâham|1sg neg fut|fa:tense:FUT
            نخواهد|aux|خواستن|will not (3sg fut.)|nakhâhad|3sg neg fut|fa:tense:FUT
            نخواهند|aux|خواستن|they will not (fut.)|nakhâhand|3pl neg fut|fa:tense:FUT
            باید|aux|بایستن|must / should|bâyad|modal (+ subj.)|fa:verb:be_prefix
            شاید|adv|شاید|maybe / perhaps|shâyad|(+ subj.)|fa:verb:be_prefix
            نه|adv|نه|no / not (or nine)|na / noh|neg|fa:verb:na_neg
            بله|intj|بله|yes (polite)|bale||fa:pos:adv
            خیلی|adv|خیلی|very / a lot|kheyli||fa:pos:adv
            بسیار|adv|بسیار|very / many|besyâr||fa:pos:adv
            هم|adv|هم|also / too / each other|ham||fa:pos:adv
            هنوز|adv|هنوز|still / yet|hanuz||fa:pos:adv
            همیشه|adv|همیشه|always|hamishe||fa:pos:adv
            امروز|adv|امروز|today|emruz||fa:pos:adv
            فردا|adv|فردا|tomorrow|fardâ||fa:pos:adv
            دیروز|adv|دیروز|yesterday|diruz||fa:pos:adv
            الان|adv|الان|right now|alân||fa:pos:adv
            بهزودی|adv|به‌زودی|soon / shortly|be-zudi|به+زودی|fa:pos:adv
            بهخوبی|adv|به‌خوبی|well|be-khubi|به+خوبی|fa:pos:adv
            بهویژه|adv|به‌ویژه|especially|be-vizhe|به+ویژه|fa:pos:adv
            بهطور|adv|به‌طور|in a manner|be-tor-e|به+طور|fa:pos:adv
            بهعنوان|prep|به‌عنوان|as / in capacity of|be-onvân-e|ezafe prep|fa:prep:core
            گذشته|adj|گذشته|past / last|gozashte||fa:pos:adj
            اینجا|adv|این‌جا|here|injâ||fa:pos:adv
            آنجا|adv|آن‌جا|there|ânjâ||fa:pos:adv
            یک|num|یک|one / a|yek||fa:pos:propn_num
            دو|num|دو|two|do||fa:pos:propn_num
            سه|num|سه|three|se||fa:pos:propn_num
            می|part|می|imperfective prefix می‌|mi-|spaced prefix|fa:verb:mi_prefix
            نمی|part|نمی|neg. imperfective نمی‌|nemi-|spaced prefix|fa:verb:na_neg
            """
        var out: [String: FaClosedSpec] = [:]
        for c in V2GrammarPackHelper.parseTableRows(raw) where c.count == 7 {
            out[c[0]] = FaClosedSpec(pos: c[1], lemma: c[2], gloss: c[3], reading: c[4], subpos: c[5], cardId: c[6])
        }
        return out
    }()

    static let tehraniLexMap: [String: (stdLemma: String, gloss: String)] = [
        "خونه": ("خانه", "house / home (spoken Tehrani خونه)"),
        "نون": ("نان", "bread (spoken Tehrani نون)"),
        "تهرون": ("تهران", "Tehran (colloquial تهرون)"),
        "ایرانیا": ("ایرانی", "Iranians (spoken)"),
        "بچهها": ("بچه", "kids / guys")
    ]

    static func translatePersoArabicDigits(_ raw: String) -> String {
        var out = ""
        out.reserveCapacity(raw.count)
        for sc in raw.unicodeScalars {
            if sc.value >= 0x06F0 && sc.value <= 0x06F9 {
                out.unicodeScalars.append(UnicodeScalar(0x30 + (sc.value - 0x06F0))!)
            } else if sc.value >= 0x0660 && sc.value <= 0x0669 {
                out.unicodeScalars.append(UnicodeScalar(0x30 + (sc.value - 0x0660))!)
            } else {
                out.unicodeScalars.append(sc)
            }
        }
        return out
    }

    static func hasExplicitEzafe(_ raw: String) -> Bool {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return !s.isEmpty
            && (V2GrammarPackHelper.scalarHasSuffix(s, "هٔ")
                || V2GrammarPackHelper.scalarHasSuffix(s, "ۀ")
                || V2GrammarPackHelper.scalarHasSuffix(s, "\u{0650}"))
    }

    static func normFa(_ text: String) -> String {
        guard !text.isEmpty else { return "" }
        var mapped = ""
        mapped.reserveCapacity(text.count)
        for sc in text.unicodeScalars {
            switch sc {
            case "ي", "ى": mapped.append("ی")
            case "ك": mapped.append("ک")
            case "ة", "ۀ": mapped.append("ه")
            case "ؤ": mapped.append("و")
            case "\u{0640}", "ٔ": break
            default: mapped.unicodeScalars.append(sc)
            }
        }
        let stripped = V2GrammarPackHelper.replaceAll(mapped, regex: harakatRegex, with: "")
        let collapsed = V2GrammarPackHelper.replaceAll(stripped, regex: multiZwnjRegex, with: zwnj)
        var trimSet = CharacterSet.whitespacesAndNewlines
        trimSet.insert(charactersIn: zwnj)
        return collapsed.trimmingCharacters(in: trimSet)
    }

    static func foldFa(_ text: String) -> String {
        let normed = normFa(text)
        var out = String.UnicodeScalarView()
        out.reserveCapacity(normed.unicodeScalars.count)
        for sc in normed.unicodeScalars where sc != "\u{200C}" && sc != "ء" {
            out.append(sc)
        }
        return V2GrammarPackHelper.collapseWhitespace(String(out))
    }

    static func humanFaFeats(_ feats: String) -> (features: [String: String], cards: [String], label: String) {
        let parts = Set(feats.split(separator: ";").map(String.init))
        var f: [String: String] = [:]
        var cards: [String] = []
        if parts.contains("NEG") {
            f["neg"] = "yes"
            cards.append("fa:verb:na_neg")
        }
        if parts.contains("COL") {
            f["register"] = "colloquial"
            cards.append("fa:reg:tehrani")
        }
        if parts.contains("NFIN") {
            cards.append("fa:form:NFIN")
            f["form"] = "inf"
            return (f, cards, "infinitive")
        }
        decodeFaMoodTense(parts: parts, f: &f, cards: &cards)
        for p in ["1", "2", "3"] where parts.contains(p) { f["per"] = p }
        if parts.contains("SG") { f["num"] = "sg" } else if parts.contains("PL") { f["num"] = "pl" }
        if f["per"] != nil { cards.append("fa:verb:endings") }
        return (f, cards, formatFaLabel(f))
    }

    private static func decodeFaMoodTense(parts: Set<String>, f: inout [String: String], cards: inout [String]) {
        if parts.contains("IMP") {
            f["mood"] = "imp"
            cards.append("fa:verb:be_prefix")
        } else if parts.contains("SBJV") {
            f["mood"] = "subj"
            cards.append("fa:verb:be_prefix")
        }
        if parts.contains("PRF") {
            f["aspect"] = "perf"
            cards.append("fa:tense:PRF")
        } else if parts.contains("PST") && (parts.contains("IPFV") || parts.contains("PROG")) {
            f["tense"] = "past_impf"
            cards.append(contentsOf: ["fa:verb:mi_prefix", "fa:tense:PST_IPFV"])
        } else if parts.contains("PST") {
            f["tense"] = "past"
            cards.append("fa:tense:PST")
        } else if parts.contains("FUT") {
            f["tense"] = "fut"
            cards.append("fa:tense:FUT")
        } else if parts.contains("PRS") && !Set(["subj", "imp"]).contains(f["mood"] ?? "") {
            f["tense"] = "pres"
            cards.append(contentsOf: ["fa:verb:mi_prefix", "fa:tense:PRS"])
        }
    }

    private static func formatFaLabel(_ f: [String: String]) -> String {
        let perNum = f["per"].map { "\($0)\(f["num"] ?? "")" } ?? (f["num"] ?? "")
        let tam = f["tense"] ?? f["aspect"] ?? ""
        return [
            perNum,
            tam,
            f["mood"] ?? "",
            f["neg"] == "yes" ? "neg" : "",
            f["register"] == "colloquial" ? "spoken" : ""
        ].filter { !$0.isEmpty }.joined(separator: " ")
    }
}
