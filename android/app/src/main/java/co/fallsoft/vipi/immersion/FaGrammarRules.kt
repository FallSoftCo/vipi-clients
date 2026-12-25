package co.fallsoft.vipi.immersion

/**
 * Static Persian/Farsi (`fa`) orthographic normalization, ZWNJ handling, verb stems, and Tehrani
 * rules.
 */
internal object FaGrammarRules {
    data class FaVerbEnding(
        val ending: String,
        val per: String,
        val num: String,
        val label: String,
        val isColloq: Boolean,
        val rom: String,
    )

    data class FaEncliticPron(
        val suffix: String,
        val gloss: String,
        val per: String,
        val num: String,
        val isColloq: Boolean,
        val rom: String,
    )

    data class FaCoreVerb(
        val pastStem: String,
        val litPresStems: List<String>,
        val colPresStems: List<String>,
        val gloss: String,
    )

    data class FaSpokenPrepClitic(
        val prepLem: String,
        val prepGloss: String,
        val sufGloss: String,
        val reading: String,
        val per: String,
        val num: String,
    )

    data class FaClosedSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val reading: String,
        val subpos: String,
        val cardId: String,
    )

    const val FA_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Persian Reading Lexicon (CC0-1.0 / MIT / Apache-2.0)"

    const val ZWNJ_CHAR = '\u200c'
    const val ZWNJ = "\u200c"

    private const val FA_LETTER =
        """[\u0621-\u065F\u0670-\u06D3\u06D5-\u06EF\u06FA-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"""

    val TOKEN_RE_FA =
        Regex(
            """[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]++|[0-9۰-۹٠-٩]++(?:[.,٫][0-9۰-۹٠-٩]++)*+|$FA_LETTER++(?:\u200c$FA_LETTER++)*+|[A-Za-z0-9]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_FA = Regex("""^[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]+$""")
    val NUM_RE_FA = Regex("""^[0-9۰-۹٠-٩]+(?:[.,٫][0-9۰-۹٠-٩]+)*$""")
    val FA_CHAR_RE = Regex("""[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]""")
    private val HARAKAT_FA_RE =
        Regex("""[\u0610-\u061A\u064B-\u0653\u0655-\u065F\u0670\u06D6-\u06ED]""")
    private val MULTI_ZWNJ_RE = Regex("""\u200c+""")
    private val WS_RE = Regex("""\s+""")

    val FA_PRES_ENDINGS: List<FaVerbEnding> =
        listOf(
            FaVerbEnding("یم", "1", "pl", "1pl", false, "im"),
            FaVerbEnding("ید", "2", "pl", "2pl", false, "id"),
            FaVerbEnding("ین", "2", "pl", "2pl (spoken)", true, "in"),
            FaVerbEnding("ند", "3", "pl", "3pl", false, "and"),
            FaVerbEnding("م", "1", "sg", "1sg", false, "am"),
            FaVerbEnding("ی", "2", "sg", "2sg", false, "i"),
            FaVerbEnding("د", "3", "sg", "3sg", false, "ad"),
            FaVerbEnding("ه", "3", "sg", "3sg (spoken)", true, "e"),
            FaVerbEnding("ن", "3", "pl", "3pl (spoken)", true, "an"),
        )

    val FA_PAST_ENDINGS: List<FaVerbEnding> =
        listOf(
            FaVerbEnding("یم", "1", "pl", "1pl", false, "im"),
            FaVerbEnding("ید", "2", "pl", "2pl", false, "id"),
            FaVerbEnding("ین", "2", "pl", "2pl (spoken)", true, "in"),
            FaVerbEnding("ند", "3", "pl", "3pl", false, "and"),
            FaVerbEnding("م", "1", "sg", "1sg", false, "am"),
            FaVerbEnding("ی", "2", "sg", "2sg", false, "i"),
            FaVerbEnding("ن", "3", "pl", "3pl (spoken)", true, "an"),
            FaVerbEnding("", "3", "sg", "3sg", false, ""),
        )

    val FA_PERF_COPULAS: Map<String, Triple<String, String, String>> =
        linkedMapOf(
            "ام" to Triple("1", "sg", "1sg perf."),
            "ای" to Triple("2", "sg", "2sg perf."),
            "است" to Triple("3", "sg", "3sg perf."),
            "ایم" to Triple("1", "pl", "1pl perf."),
            "اید" to Triple("2", "pl", "2pl perf."),
            "اند" to Triple("3", "pl", "3pl perf."),
        )

    val FA_ENCLITIC_PRON: List<FaEncliticPron> =
        listOf(
            FaEncliticPron("مان", "our / us", "1", "pl", false, "emân"),
            FaEncliticPron("مون", "our / us (spoken)", "1", "pl", true, "emun"),
            FaEncliticPron("تان", "your / you", "2", "pl", false, "etân"),
            FaEncliticPron("تون", "your / you (spoken)", "2", "pl", true, "etun"),
            FaEncliticPron("شان", "their / them", "3", "pl", false, "eshân"),
            FaEncliticPron("شون", "their / them (spoken)", "3", "pl", true, "eshun"),
            FaEncliticPron("ام", "my / me", "1", "sg", false, "am"),
            FaEncliticPron("ات", "your / you", "2", "sg", false, "at"),
            FaEncliticPron("اش", "his / her / its", "3", "sg", false, "ash"),
            FaEncliticPron("م", "my / me", "1", "sg", false, "am"),
            FaEncliticPron("ت", "your / you", "2", "sg", false, "at"),
            FaEncliticPron("ش", "his / her / its", "3", "sg", false, "ash"),
        )

    val FA_CORE_VERBS: Map<String, FaCoreVerb> =
        linkedMapOf(
            "کردن" to FaCoreVerb("کرد", listOf("کن"), listOf("کن"), "do / make"),
            "شدن" to FaCoreVerb("شد", listOf("شو"), listOf("ش"), "become"),
            "بودن" to FaCoreVerb("بود", listOf("باش", "هست"), listOf("باش", "هست"), "be"),
            "داشتن" to FaCoreVerb("داشت", listOf("دار"), listOf("دار"), "have"),
            "خواستن" to FaCoreVerb("خواست", listOf("خواه"), listOf("خوا"), "want"),
            "رفتن" to FaCoreVerb("رفت", listOf("رو"), listOf("ر"), "go"),
            "آمدن" to FaCoreVerb("آمد", listOf("آی", "آ"), listOf("آ", "یا"), "come"),
            "اومدن" to FaCoreVerb("اومد", listOf("آ"), listOf("آ"), "come (spoken)"),
            "گفتن" to FaCoreVerb("گفت", listOf("گوی", "گو"), listOf("گ"), "say / tell"),
            "دیدن" to FaCoreVerb("دید", listOf("بین"), listOf("بین"), "see"),
            "دادن" to FaCoreVerb("داد", listOf("ده"), listOf("د"), "give"),
            "گرفتن" to FaCoreVerb("گرفت", listOf("گیر"), listOf("گیر"), "take / get"),
            "زدن" to FaCoreVerb("زد", listOf("زن"), listOf("زن"), "hit / speak / play"),
            "خوردن" to FaCoreVerb("خورد", listOf("خور"), listOf("خور"), "eat / drink"),
            "خواندن" to FaCoreVerb("خواند", listOf("خوان"), listOf("خون"), "read / study / sing"),
            "دانستن" to FaCoreVerb("دانست", listOf("دان"), listOf("دون"), "know"),
            "توانستن" to FaCoreVerb("توانست", listOf("توان"), listOf("تون"), "can / be able"),
            "نوشتن" to FaCoreVerb("نوشت", listOf("نویس"), listOf("نویس"), "write"),
            "آوردن" to FaCoreVerb("آورد", listOf("آور"), listOf("آر"), "bring"),
            "بردن" to FaCoreVerb("برد", listOf("بر"), listOf("بر"), "take / carry / win"),
            "خریدن" to FaCoreVerb("خرید", listOf("خر"), listOf("خر"), "buy"),
            "فروختن" to FaCoreVerb("فروخت", listOf("فروش"), listOf("فروش"), "sell"),
            "نشستن" to FaCoreVerb("نشست", listOf("نشین"), listOf("شین"), "sit"),
            "گذاشتن" to FaCoreVerb("گذاشت", listOf("گذار"), listOf("ذار"), "put / allow"),
            "رسیدن" to FaCoreVerb("رسید", listOf("رس"), listOf("رس"), "arrive / reach"),
            "شناختن" to FaCoreVerb("شناخت", listOf("شناس"), listOf("شناس"), "know / recognize"),
            "ساختن" to FaCoreVerb("ساخت", listOf("ساز"), listOf("ساز"), "build / make"),
            "پختن" to FaCoreVerb("پخت", listOf("پز"), listOf("پز"), "cook"),
            "بستن" to FaCoreVerb("بست", listOf("بند"), listOf("بند"), "close / tie"),
            "باز کردن" to FaCoreVerb("باز کرد", listOf("باز کن"), listOf("باز کن"), "open"),
            "شنیدن" to FaCoreVerb("شنید", listOf("شنو"), listOf("شنو"), "hear"),
            "پرسیدن" to FaCoreVerb("پرسید", listOf("پرس"), listOf("پرس"), "ask"),
            "فرستادن" to FaCoreVerb("فرستاد", listOf("فرست"), listOf("فرست"), "send"),
            "ماندن" to FaCoreVerb("ماند", listOf("مان"), listOf("مون"), "stay / remain"),
            "برگشتن" to FaCoreVerb("برگشت", listOf("برگرد"), listOf("برگرد"), "return"),
            "ایستادن" to FaCoreVerb("ایستاد", listOf("ایست"), listOf("وایس"), "stand / stop"),
            "فهمیدن" to FaCoreVerb("فهمید", listOf("فهم"), listOf("فهم"), "understand"),
            "خوابیدن" to FaCoreVerb("خوابید", listOf("خواب"), listOf("خواب"), "sleep"),
            "ترسیدن" to FaCoreVerb("ترسید", listOf("ترس"), listOf("ترس"), "fear"),
            "عاشق شدن" to
                FaCoreVerb("عاشق شد", listOf("عاشق شو"), listOf("عاشق ش"), "fall in love"),
        )

    val LIGHT_VERBS_FA: Map<String, String> =
        mapOf(
            "کردن" to "fa:verb:light_kardan",
            "شدن" to "fa:verb:light_shodan",
            "زدن" to "fa:verb:light_other",
            "دادن" to "fa:verb:light_other",
            "گرفتن" to "fa:verb:light_other",
            "داشتن" to "fa:verb:light_other",
            "کشیدن" to "fa:verb:light_other",
            "خوردن" to "fa:verb:light_other",
            "آوردن" to "fa:verb:light_other",
            "بردن" to "fa:verb:light_other",
        )

    val SPOKEN_PREP_CLITICS_FA: Map<String, FaSpokenPrepClitic> =
        mapOf(
            "برام" to FaSpokenPrepClitic("برای", "for", "1sg (me)", "barâm", "1", "sg"),
            "برات" to FaSpokenPrepClitic("برای", "for", "2sg (you)", "barât", "2", "sg"),
            "براش" to FaSpokenPrepClitic("برای", "for", "3sg (him/her)", "barâsh", "3", "sg"),
            "برامون" to FaSpokenPrepClitic("برای", "for", "1pl (us)", "barâmun", "1", "pl"),
            "براتون" to FaSpokenPrepClitic("برای", "for", "2pl (you)", "barâtun", "2", "pl"),
            "براشون" to FaSpokenPrepClitic("برای", "for", "3pl (them)", "barâshun", "3", "pl"),
            "برایم" to FaSpokenPrepClitic("برای", "for", "1sg (me)", "barâyam", "1", "sg"),
            "برایت" to FaSpokenPrepClitic("برای", "for", "2sg (you)", "barâyat", "2", "sg"),
            "برایش" to FaSpokenPrepClitic("برای", "for", "3sg (him/her)", "barâyash", "3", "sg"),
            "بهم" to FaSpokenPrepClitic("به", "to", "1sg (me)", "behem", "1", "sg"),
            "بهت" to FaSpokenPrepClitic("به", "to", "2sg (you)", "behet", "2", "sg"),
            "بهش" to FaSpokenPrepClitic("به", "to", "3sg (him/her)", "behesh", "3", "sg"),
            "بهمون" to FaSpokenPrepClitic("به", "to", "1pl (us)", "behemun", "1", "pl"),
            "بهتون" to FaSpokenPrepClitic("به", "to", "2pl (you)", "behetun", "2", "pl"),
            "بهشون" to FaSpokenPrepClitic("به", "to", "3pl (them)", "beheshun", "3", "pl"),
            "ازم" to FaSpokenPrepClitic("از", "from", "1sg (me)", "azam", "1", "sg"),
            "ازت" to FaSpokenPrepClitic("از", "from", "2sg (you)", "azat", "2", "sg"),
            "ازش" to FaSpokenPrepClitic("از", "from", "3sg (him/her)", "azash", "3", "sg"),
            "ازمون" to FaSpokenPrepClitic("از", "from", "1pl (us)", "azemun", "1", "pl"),
            "ازتون" to FaSpokenPrepClitic("از", "from", "2pl (you)", "azetun", "2", "pl"),
            "ازشون" to FaSpokenPrepClitic("از", "from", "3pl (them)", "azeshun", "3", "pl"),
            "باهام" to FaSpokenPrepClitic("با", "with", "1sg (me)", "bâhâm", "1", "sg"),
            "باهات" to FaSpokenPrepClitic("با", "with", "2sg (you)", "bâhât", "2", "sg"),
            "باهاش" to FaSpokenPrepClitic("با", "with", "3sg (him/her)", "bâhâsh", "3", "sg"),
            "باهامون" to FaSpokenPrepClitic("با", "with", "1pl (us)", "bâhâmun", "1", "pl"),
            "توش" to FaSpokenPrepClitic("توی", "inside", "3sg (it)", "tush", "3", "sg"),
            "منو" to FaSpokenPrepClitic("من", "me", "spoken را (DO)", "mano", "1", "sg"),
            "توئه" to FaSpokenPrepClitic("تو", "you", "is (spoken)", "to-e", "2", "sg"),
        )

    val CLOSED_FA: Map<String, FaClosedSpec> =
        mapOf(
            "من" to FaClosedSpec("pron", "من", "I / me", "man", "1sg", "fa:pron:core"),
            "تو" to FaClosedSpec("pron", "تو", "you (informal)", "to", "2sg", "fa:pron:core"),
            "او" to FaClosedSpec("pron", "او", "he / she", "u", "3sg", "fa:pron:core"),
            "وی" to
                FaClosedSpec(
                    "pron",
                    "وی",
                    "he / she (formal)",
                    "vey",
                    "3sg formal",
                    "fa:pron:core",
                ),
            "ما" to FaClosedSpec("pron", "ما", "we / us", "mâ", "1pl", "fa:pron:core"),
            "شما" to
                FaClosedSpec("pron", "شما", "you (polite / pl.)", "shomâ", "2pl", "fa:pron:core"),
            "آنها" to FaClosedSpec("pron", "آن", "they / those", "ânhâ", "3pl", "fa:pron:core"),
            "اونها" to
                FaClosedSpec(
                    "pron",
                    "آن",
                    "they / those (spoken)",
                    "unhâ",
                    "3pl spoken",
                    "fa:reg:tehrani",
                ),
            "اونا" to
                FaClosedSpec("pron", "آن", "they (spoken)", "unâ", "3pl spoken", "fa:reg:tehrani"),
            "ایشان" to
                FaClosedSpec(
                    "pron",
                    "ایشان",
                    "they / he-she (hon.)",
                    "ishân",
                    "3pl hon.",
                    "fa:pron:core",
                ),
            "خود" to
                FaClosedSpec("pron", "خود", "self / one’s own", "khod", "refl", "fa:pron:core"),
            "خودم" to
                FaClosedSpec(
                    "pron",
                    "خود",
                    "myself / my own",
                    "khodam",
                    "1sg refl",
                    "fa:pron:core",
                ),
            "خودت" to
                FaClosedSpec(
                    "pron",
                    "خود",
                    "yourself / your own",
                    "khodat",
                    "2sg refl",
                    "fa:pron:core",
                ),
            "خودش" to
                FaClosedSpec(
                    "pron",
                    "خود",
                    "himself / herself",
                    "khodash",
                    "3sg refl",
                    "fa:pron:core",
                ),
            "این" to FaClosedSpec("det", "این", "this", "in", "dem", "fa:pron:core"),
            "آن" to FaClosedSpec("det", "آن", "that", "ân", "dem", "fa:pron:core"),
            "اون" to
                FaClosedSpec(
                    "pron",
                    "آن",
                    "that / he / she (spoken)",
                    "un",
                    "spoken",
                    "fa:reg:tehrani",
                ),
            "هر" to FaClosedSpec("det", "هر", "every / each", "har", "", "fa:pron:core"),
            "همه" to FaClosedSpec("pron", "همه", "all / everyone", "hame", "", "fa:pron:core"),
            "هیچ" to FaClosedSpec("det", "هیچ", "no / any (neg.)", "hich", "neg", "fa:verb:na_neg"),
            "چند" to
                FaClosedSpec("det", "چند", "several / how many", "chand", "", "fa:pos:propn_num"),
            "چه" to FaClosedSpec("pron", "چه", "what", "che", "q", "fa:pron:core"),
            "چی" to
                FaClosedSpec("pron", "چه", "what (spoken)", "chi", "q spoken", "fa:reg:tehrani"),
            "کی" to FaClosedSpec("pron", "کی", "who / when", "ki / key", "q", "fa:pron:core"),
            "کجا" to FaClosedSpec("adv", "کجا", "where", "kojâ", "q", "fa:pos:adv"),
            "کجاست" to
                FaClosedSpec("adv", "کجا", "where is…?", "kojâst", "q+copula", "fa:clitic:copula"),
            "چرا" to FaClosedSpec("adv", "چرا", "why / yes-indeed!", "cherâ", "q", "fa:pos:adv"),
            "چطور" to FaClosedSpec("adv", "چطور", "how", "chetor", "q", "fa:pos:adv"),
            "چطوری" to
                FaClosedSpec(
                    "adv",
                    "چطور",
                    "how are you? (2sg)",
                    "chetori",
                    "چطور+ی",
                    "fa:clitic:copula",
                ),
            "چطورید" to
                FaClosedSpec(
                    "adv",
                    "چطور",
                    "how are you? (polite)",
                    "chetorid",
                    "چطور+ید",
                    "fa:clitic:copula",
                ),
            "کجایی" to
                FaClosedSpec(
                    "adv",
                    "کجا",
                    "where are you? (2sg)",
                    "kojâyi",
                    "کجا+یی",
                    "fa:clitic:copula",
                ),
            "آیا" to
                FaClosedSpec("part", "آیا", "whether / yes-no Q", "âyâ", "q formal", "fa:pos:adv"),
            "را" to FaClosedSpec("part", "را", "DO (specific)", "râ", "obj marker", "fa:postp:ra"),
            "در" to FaClosedSpec("prep", "در", "in / at / door", "dar", "", "fa:prep:core"),
            "به" to FaClosedSpec("prep", "به", "to / at", "be", "", "fa:prep:core"),
            "از" to FaClosedSpec("prep", "از", "from / of / than", "az", "", "fa:prep:core"),
            "با" to FaClosedSpec("prep", "با", "with", "bâ", "", "fa:prep:core"),
            "برای" to FaClosedSpec("prep", "برای", "for", "barâ-ye", "", "fa:prep:core"),
            "تا" to FaClosedSpec("prep", "تا", "until / up to / counter", "tâ", "", "fa:prep:core"),
            "بر" to FaClosedSpec("prep", "بر", "on / upon", "bar", "", "fa:prep:core"),
            "بی" to FaClosedSpec("prep", "بی", "without", "bi", "", "fa:prep:core"),
            "بدون" to FaClosedSpec("prep", "بدون", "without", "bedun-e", "", "fa:prep:core"),
            "روی" to
                FaClosedSpec(
                    "prep",
                    "روی",
                    "on / on top of",
                    "ru-ye",
                    "ezafe prep",
                    "fa:prep:core",
                ),
            "زیر" to FaClosedSpec("prep", "زیر", "under", "zir-e", "ezafe prep", "fa:prep:core"),
            "کنار" to
                FaClosedSpec(
                    "prep",
                    "کنار",
                    "next to / beside",
                    "kenâr-e",
                    "ezafe prep",
                    "fa:prep:core",
                ),
            "نزدیک" to
                FaClosedSpec("prep", "نزدیک", "near", "nazdik-e", "ezafe prep", "fa:prep:core"),
            "توی" to
                FaClosedSpec(
                    "prep",
                    "توی",
                    "in / inside (spoken)",
                    "tu-ye",
                    "spoken prep",
                    "fa:reg:tehrani",
                ),
            "و" to FaClosedSpec("conj", "و", "and", "va / -o-", "", "fa:conj:core"),
            "که" to FaClosedSpec("conj_sub", "که", "that / who / which", "ke", "", "fa:conj:core"),
            "اما" to FaClosedSpec("conj", "اما", "but / however", "ammâ", "", "fa:conj:core"),
            "ولی" to FaClosedSpec("conj", "ولی", "but", "vali", "", "fa:conj:core"),
            "یا" to FaClosedSpec("conj", "یا", "or", "yâ", "", "fa:conj:core"),
            "اگر" to FaClosedSpec("conj_sub", "اگر", "if", "agar", "", "fa:conj:core"),
            "اگه" to
                FaClosedSpec("conj_sub", "اگر", "if (spoken)", "age", "spoken", "fa:reg:tehrani"),
            "چون" to FaClosedSpec("conj_sub", "چون", "because / as", "chon", "", "fa:conj:core"),
            "وقتی" to FaClosedSpec("conj_sub", "وقتی", "when", "vaqti", "", "fa:conj:core"),
            "است" to FaClosedSpec("aux", "بودن", "is", "ast", "3sg copula", "fa:clitic:copula"),
            "هست" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "is / there is",
                    "hast",
                    "3sg exist.",
                    "fa:clitic:copula",
                ),
            "هستم" to FaClosedSpec("aux", "بودن", "I am", "hastam", "1sg pres", "fa:clitic:copula"),
            "هستی" to
                FaClosedSpec("aux", "بودن", "you are", "hasti", "2sg pres", "fa:clitic:copula"),
            "هستیم" to
                FaClosedSpec("aux", "بودن", "we are", "hastim", "1pl pres", "fa:clitic:copula"),
            "هستید" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "you are (polite/pl)",
                    "hastid",
                    "2pl pres",
                    "fa:clitic:copula",
                ),
            "هستند" to
                FaClosedSpec("aux", "بودن", "they are", "hastand", "3pl pres", "fa:clitic:copula"),
            "نیست" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "is not / isn’t there",
                    "nist",
                    "3sg neg",
                    "fa:clitic:copula",
                ),
            "نیستم" to
                FaClosedSpec("aux", "بودن", "I am not", "nistam", "1sg neg", "fa:clitic:copula"),
            "بود" to FaClosedSpec("aux", "بودن", "was", "bud", "3sg past", "fa:tense:PST"),
            "بودم" to FaClosedSpec("aux", "بودن", "I was", "budam", "1sg past", "fa:tense:PST"),
            "بودیم" to FaClosedSpec("aux", "بودن", "we were", "budim", "1pl past", "fa:tense:PST"),
            "بودند" to
                FaClosedSpec("aux", "بودن", "they were", "budand", "3pl past", "fa:tense:PST"),
            "باش" to
                FaClosedSpec("aux", "بودن", "be! (imp.)", "bâsh", "2sg imp", "fa:verb:be_prefix"),
            "باشم" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "be (1sg subj.)",
                    "bâsham",
                    "1sg subj",
                    "fa:verb:be_prefix",
                ),
            "باشی" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "be (2sg subj.)",
                    "bâshi",
                    "2sg subj",
                    "fa:verb:be_prefix",
                ),
            "باشد" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "be (3sg subj.)",
                    "bâshad",
                    "3sg subj",
                    "fa:verb:be_prefix",
                ),
            "باشید" to
                FaClosedSpec(
                    "aux",
                    "بودن",
                    "be (2pl subj./imp.)",
                    "bâshid",
                    "2pl subj",
                    "fa:verb:be_prefix",
                ),
            "دارم" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "I have / am ~ing",
                    "dâram",
                    "1sg pres",
                    "fa:verb:light_other",
                ),
            "داری" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "you have / are ~ing",
                    "dâri",
                    "2sg pres",
                    "fa:verb:light_other",
                ),
            "دارد" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "has / is ~ing",
                    "dârad",
                    "3sg pres",
                    "fa:verb:light_other",
                ),
            "داره" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "has / is ~ing (spoken)",
                    "dâre",
                    "3sg spoken",
                    "fa:reg:tehrani",
                ),
            "داریم" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "we have",
                    "dârim",
                    "1pl pres",
                    "fa:verb:light_other",
                ),
            "دارید" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "you have (pl/polite)",
                    "dârid",
                    "2pl pres",
                    "fa:verb:light_other",
                ),
            "دارند" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "they have",
                    "dârand",
                    "3pl pres",
                    "fa:verb:light_other",
                ),
            "ندارم" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "I don’t have",
                    "nadâram",
                    "1sg neg",
                    "fa:verb:na_neg",
                ),
            "ندارد" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "doesn’t have",
                    "nadârad",
                    "3sg neg",
                    "fa:verb:na_neg",
                ),
            "نداره" to
                FaClosedSpec(
                    "verb",
                    "داشتن",
                    "doesn’t have (spoken)",
                    "nadâre",
                    "3sg neg spoken",
                    "fa:reg:tehrani",
                ),
            "خواهم" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "I will (formal fut.)",
                    "khâham",
                    "1sg fut aux",
                    "fa:tense:FUT",
                ),
            "خواهی" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "you will (formal fut.)",
                    "khâhi",
                    "2sg fut aux",
                    "fa:tense:FUT",
                ),
            "خواهد" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "will (3sg formal fut.)",
                    "khâhad",
                    "3sg fut aux",
                    "fa:tense:FUT",
                ),
            "خواهیم" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "we will (formal fut.)",
                    "khâhim",
                    "1pl fut aux",
                    "fa:tense:FUT",
                ),
            "خواهید" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "you will (2pl fut.)",
                    "khâhid",
                    "2pl fut aux",
                    "fa:tense:FUT",
                ),
            "خواهند" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "they will (formal fut.)",
                    "khâhand",
                    "3pl fut aux",
                    "fa:tense:FUT",
                ),
            "نخواهم" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "I will not (formal fut.)",
                    "nakhâham",
                    "1sg neg fut",
                    "fa:tense:FUT",
                ),
            "نخواهد" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "will not (3sg fut.)",
                    "nakhâhad",
                    "3sg neg fut",
                    "fa:tense:FUT",
                ),
            "نخواهند" to
                FaClosedSpec(
                    "aux",
                    "خواستن",
                    "they will not (fut.)",
                    "nakhâhand",
                    "3pl neg fut",
                    "fa:tense:FUT",
                ),
            "باید" to
                FaClosedSpec(
                    "aux",
                    "بایستن",
                    "must / should",
                    "bâyad",
                    "modal (+ subj.)",
                    "fa:verb:be_prefix",
                ),
            "شاید" to
                FaClosedSpec(
                    "adv",
                    "شاید",
                    "maybe / perhaps",
                    "shâyad",
                    "(+ subj.)",
                    "fa:verb:be_prefix",
                ),
            "نه" to
                FaClosedSpec(
                    "adv",
                    "نه",
                    "no / not (or nine)",
                    "na / noh",
                    "neg",
                    "fa:verb:na_neg",
                ),
            "بله" to FaClosedSpec("intj", "بله", "yes (polite)", "bale", "", "fa:pos:adv"),
            "خیلی" to FaClosedSpec("adv", "خیلی", "very / a lot", "kheyli", "", "fa:pos:adv"),
            "بسیار" to FaClosedSpec("adv", "بسیار", "very / many", "besyâr", "", "fa:pos:adv"),
            "هم" to FaClosedSpec("adv", "هم", "also / too / each other", "ham", "", "fa:pos:adv"),
            "هنوز" to FaClosedSpec("adv", "هنوز", "still / yet", "hanuz", "", "fa:pos:adv"),
            "همیشه" to FaClosedSpec("adv", "همیشه", "always", "hamishe", "", "fa:pos:adv"),
            "امروز" to FaClosedSpec("adv", "امروز", "today", "emruz", "", "fa:pos:adv"),
            "فردا" to FaClosedSpec("adv", "فردا", "tomorrow", "fardâ", "", "fa:pos:adv"),
            "دیروز" to FaClosedSpec("adv", "دیروز", "yesterday", "diruz", "", "fa:pos:adv"),
            "الان" to FaClosedSpec("adv", "الان", "right now", "alân", "", "fa:pos:adv"),
            "بهزودی" to
                FaClosedSpec(
                    "adv",
                    "به‌زودی",
                    "soon / shortly",
                    "be-zudi",
                    "به+زودی",
                    "fa:pos:adv",
                ),
            "بهخوبی" to FaClosedSpec("adv", "به‌خوبی", "well", "be-khubi", "به+خوبی", "fa:pos:adv"),
            "بهویژه" to
                FaClosedSpec("adv", "به‌ویژه", "especially", "be-vizhe", "به+ویژه", "fa:pos:adv"),
            "بهطور" to
                FaClosedSpec("adv", "به‌طور", "in a manner", "be-tor-e", "به+طور", "fa:pos:adv"),
            "بهعنوان" to
                FaClosedSpec(
                    "prep",
                    "به‌عنوان",
                    "as / in capacity of",
                    "be-onvân-e",
                    "ezafe prep",
                    "fa:prep:core",
                ),
            "گذشته" to FaClosedSpec("adj", "گذشته", "past / last", "gozashte", "", "fa:pos:adj"),
            "اینجا" to FaClosedSpec("adv", "این‌جا", "here", "injâ", "", "fa:pos:adv"),
            "آنجا" to FaClosedSpec("adv", "آن‌جا", "there", "ânjâ", "", "fa:pos:adv"),
            "یک" to FaClosedSpec("num", "یک", "one / a", "yek", "", "fa:pos:propn_num"),
            "دو" to FaClosedSpec("num", "دو", "two", "do", "", "fa:pos:propn_num"),
            "سه" to FaClosedSpec("num", "سه", "three", "se", "", "fa:pos:propn_num"),
            "می" to
                FaClosedSpec(
                    "part",
                    "می",
                    "imperfective prefix می‌",
                    "mi-",
                    "spaced prefix",
                    "fa:verb:mi_prefix",
                ),
            "نمی" to
                FaClosedSpec(
                    "part",
                    "نمی",
                    "neg. imperfective نمی‌",
                    "nemi-",
                    "spaced prefix",
                    "fa:verb:na_neg",
                ),
        )

    val TEHRANI_LEX_MAP: Map<String, Pair<String, String>> =
        mapOf(
            "خونه" to ("خانه" to "house / home (spoken Tehrani خونه)"),
            "نون" to ("نان" to "bread (spoken Tehrani نون)"),
            "تهرون" to ("تهران" to "Tehran (colloquial تهرون)"),
            "ایرانیا" to ("ایرانی" to "Iranians (spoken)"),
            "بچهها" to ("بچه" to "kids / guys"),
        )

    fun translatePersoArabicDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                when (c) {
                    in '۰'..'۹' -> append(('0'.code + (c.code - '۰'.code)).toChar())
                    in '٠'..'٩' -> append(('0'.code + (c.code - '٠'.code)).toChar())
                    else -> append(c)
                }
            }
        }

    fun hasExplicitEzafe(raw: String): Boolean {
        val s = raw.trim()
        return s.isNotEmpty() && (s.endsWith("هٔ") || s.endsWith("ۀ") || s.endsWith("\u0650"))
    }

    fun normFa(s: String): String {
        if (s.isEmpty()) return ""
        val mapped =
            buildString(s.length) {
                for (c in s) {
                    when (c) {
                        'ي',
                        'ى' -> append('ی')
                        'ك' -> append('ک')
                        'ة',
                        'ۀ' -> append('ه')
                        'ؤ' -> append('و')
                        '\u0640',
                        'ٔ' -> Unit
                        else -> append(c)
                    }
                }
            }
        val stripped = HARAKAT_FA_RE.replace(mapped, "")
        return MULTI_ZWNJ_RE.replace(stripped, ZWNJ).trim { it == ZWNJ_CHAR || it.isWhitespace() }
    }

    fun foldFa(s: String): String {
        val n = normFa(s).replace(ZWNJ, "").replace("ء", "")
        return WS_RE.replace(n, " ").trim()
    }

    fun humanFaFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("NEG" in parts) {
            f["neg"] = "yes"
            cards += "fa:verb:na_neg"
        }
        if ("COL" in parts) {
            f["register"] = "colloquial"
            cards += "fa:reg:tehrani"
        }
        if ("NFIN" in parts) {
            cards += "fa:form:NFIN"
            f["form"] = "inf"
            return Triple(f, cards, "infinitive")
        }
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "fa:verb:be_prefix"
        } else if ("SBJV" in parts) {
            f["mood"] = "subj"
            cards += "fa:verb:be_prefix"
        }
        when {
            "PRF" in parts -> {
                f["aspect"] = "perf"
                cards += "fa:tense:PRF"
            }
            "PST" in parts && ("IPFV" in parts || "PROG" in parts) -> {
                f["tense"] = "past_impf"
                cards += listOf("fa:verb:mi_prefix", "fa:tense:PST_IPFV")
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "fa:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "fa:tense:FUT"
            }
            "PRS" in parts && f["mood"] !in setOf("subj", "imp") -> {
                f["tense"] = "pres"
                cards += listOf("fa:verb:mi_prefix", "fa:tense:PRS")
            }
        }
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("per" in f) cards += "fa:verb:endings"
        val lbl =
            listOf(
                    if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}"
                    else f["num"].orEmpty(),
                    f["tense"].orEmpty().ifEmpty { f["aspect"].orEmpty() },
                    f["mood"].orEmpty(),
                    if (f["neg"] == "yes") "neg" else "",
                    if (f["register"] == "colloquial") "spoken" else "",
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return Triple(f, cards, lbl)
    }
}
