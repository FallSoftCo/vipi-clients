package co.fallsoft.vipi.immersion

/**
 * Static Modern Hebrew (`he`) phonological rules, proclitics, inflected prepositions, and UniMorph
 * decoders.
 */
internal object HeGrammarRules {
    data class PrefAtomSpec(
        val gloss: String,
        val role: String,
        val cardId: String,
        val rom: String,
    )

    data class InflectedPrepHeSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val reading: String,
        val prepForm: String,
        val prepGloss: String,
        val sufGloss: String,
        val features: Map<String, String>,
    )

    data class ClosedHeSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val reading: String,
        val subpos: String,
        val cardId: String,
    )

    data class HufSuffixRule(
        val suffix: String,
        val label: String,
        val features: Map<String, String>,
    )

    const val HE_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Hebrew Reading Lexicon (CC BY 4.0 / CC BY-SA 4.0 / MIT)"

    val TOKEN_RE_HE =
        Regex(
            """[\u0590-\u05FF]++(?:["״'׳][\u0590-\u05FF]++)*+['׳]?|[0-9]++(?:[.,][0-9]++)*+|[A-Za-z0-9]++|[.,!?;:()\[\]"“”«»—–\-…־״׳]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_HE = Regex("""^[.,!?;:()\[\]"“”«»—–\-…־״׳]+$""")
    val NUM_RE_HE = Regex("""^[0-9]+(?:[.,][0-9]+)*$""")
    val HE_CHAR_RE = Regex("""[\u0590-\u05FF]""")
    val NIQQUD_RE = Regex("""[\u0591-\u05BD\u05BF\u05C1-\u05C2\u05C4-\u05C5\u05C7]""")
    val DEF_PREP_NIQQUD_RE =
        Regex("""^(?:ו[\u0591-\u05C7]*)?(?:ש[\u0591-\u05C7]*)?[בכל]\u05BC?[\u05B7\u05B8]""")
    private val WS_SPLIT_RE = Regex("""\s+""")

    val TO_FINAL = mapOf('כ' to 'ך', 'מ' to 'ם', 'נ' to 'ן', 'פ' to 'ף', 'צ' to 'ץ')
    val FROM_FINAL = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')

    val BINYAN_CARDS: Map<String, Pair<String, String>> =
        mapOf(
            "pa" to ("he:binyan:paal" to "Pa'al"),
            "pa'al" to ("he:binyan:paal" to "Pa'al"),
            "qal" to ("he:binyan:paal" to "Pa'al"),
            "nif" to ("he:binyan:nifal" to "Nif'al"),
            "nif'al" to ("he:binyan:nifal" to "Nif'al"),
            "pi" to ("he:binyan:piel" to "Pi'el"),
            "pi'el" to ("he:binyan:piel" to "Pi'el"),
            "pu" to ("he:binyan:pual" to "Pu'al"),
            "pu'al" to ("he:binyan:pual" to "Pu'al"),
            "hif" to ("he:binyan:hifil" to "Hif'il"),
            "hif'il" to ("he:binyan:hifil" to "Hif'il"),
            "huf" to ("he:binyan:hufal" to "Huf'al"),
            "huf'al" to ("he:binyan:hufal" to "Huf'al"),
            "hit" to ("he:binyan:hitpael" to "Hitpa'el"),
            "hitpa'el" to ("he:binyan:hitpael" to "Hitpa'el"),
            "hitpu'al" to ("he:binyan:hitpael" to "Hitpa'el"),
            "nitpa'el" to ("he:binyan:hitpael" to "Hitpa'el"),
        )

    val PREF_ATOM: Map<String, PrefAtomSpec> =
        mapOf(
            "ו" to PrefAtomSpec("and", "conj", "he:pre:vav", "ve"),
            "ש" to PrefAtomSpec("that / which", "conj_sub", "he:pre:she", "she"),
            "ה" to PrefAtomSpec("the", "det", "he:pre:ha", "ha"),
            "ב" to PrefAtomSpec("in / at", "prep", "he:pre:be", "be"),
            "כ" to PrefAtomSpec("as / like", "prep", "he:pre:ke", "ke"),
            "ל" to PrefAtomSpec("to / for", "prep", "he:pre:le", "le"),
            "מ" to PrefAtomSpec("from / than", "prep", "he:pre:mi", "me"),
        )

    val PREFIX_CHAINS_HE: List<Pair<String, List<String>>> =
        listOf(
            "וכשה" to listOf("ו", "כ", "ש", "ה"),
            "ומה" to listOf("ו", "מ", "ה"),
            "ושה" to listOf("ו", "ש", "ה"),
            "ושב" to listOf("ו", "ש", "ב"),
            "ושכ" to listOf("ו", "ש", "כ"),
            "ושל" to listOf("ו", "ש", "ל"),
            "ושמ" to listOf("ו", "ש", "מ"),
            "וכש" to listOf("ו", "כ", "ש"),
            "כשה" to listOf("כ", "ש", "ה"),
            "שמה" to listOf("ש", "מ", "ה"),
            "מה" to listOf("מ", "ה"),
            "וה" to listOf("ו", "ה"),
            "וב" to listOf("ו", "ב"),
            "וכ" to listOf("ו", "כ"),
            "ול" to listOf("ו", "ל"),
            "ומ" to listOf("ו", "מ"),
            "וש" to listOf("ו", "ש"),
            "שה" to listOf("ש", "ה"),
            "שב" to listOf("ש", "ב"),
            "שכ" to listOf("ש", "כ"),
            "של" to listOf("ש", "ל"),
            "שמ" to listOf("ש", "מ"),
            "כש" to listOf("כ", "ש"),
            "מש" to listOf("מ", "ש"),
            "ו" to listOf("ו"),
            "ש" to listOf("ש"),
            "ה" to listOf("ה"),
            "ב" to listOf("ב"),
            "כ" to listOf("כ"),
            "ל" to listOf("ל"),
            "מ" to listOf("מ"),
        )

    val INFLECTED_PREPS_HE: Map<String, InflectedPrepHeSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            שלי|prep|של|my / mine|sheli|של|of|1sg (my)|per=1,num=sg
            שלך|prep|של|your / yours|shelkha / shelakh|של|of|2sg (your)|per=2,num=sg
            שלו|prep|של|his / its|shelo|של|of|3m.sg (his)|per=3,num=sg,gen=m
            שלה|prep|של|her / hers|shela|של|of|3f.sg (her)|per=3,num=sg,gen=f
            שלנו|prep|של|our / ours|shelanu|של|of|1pl (our)|per=1,num=pl
            שלכם|prep|של|your (pl.)|shelakhem|של|of|2m.pl (your)|per=2,num=pl,gen=m
            שלכן|prep|של|your (f.pl.)|shelakhen|של|of|2f.pl (your)|per=2,num=pl,gen=f
            שלהם|prep|של|their / theirs|shelahem|של|of|3m.pl (their)|per=3,num=pl,gen=m
            שלהן|prep|של|their (f.pl.)|shelahen|של|of|3f.pl (their)|per=3,num=pl,gen=f
            אותי|pron|את|me (obj.)|oti|את|DO|1sg (me)|per=1,num=sg,case=acc
            אותך|pron|את|you (obj.)|otkha / otakh|את|DO|2sg (you)|per=2,num=sg,case=acc
            אותו|pron|את|him / it|oto|את|DO|3m.sg (him)|per=3,num=sg,gen=m,case=acc
            אותה|pron|את|her / it|ota|את|DO|3f.sg (her)|per=3,num=sg,gen=f,case=acc
            אותנו|pron|את|us (obj.)|otanu|את|DO|1pl (us)|per=1,num=pl,case=acc
            אתכם|pron|את|you all (obj.)|etkhem|את|DO|2m.pl|per=2,num=pl,case=acc
            אותכם|pron|את|you all (spoken)|otkhem|את|DO|2m.pl|per=2,num=pl,case=acc
            אתכן|pron|את|you (f.pl. obj.)|etkhen|את|DO|2f.pl|per=2,num=pl,gen=f,case=acc
            אותם|pron|את|them (m.)|otam|את|DO|3m.pl (them)|per=3,num=pl,gen=m,case=acc
            אותן|pron|את|them (f.)|otan|את|DO|3f.pl (them)|per=3,num=pl,gen=f,case=acc
            איתי|prep|עם|with me|iti|עם|with|1sg (me)|per=1,num=sg
            אתי|prep|עם|with me|iti|עם|with|1sg (me)|per=1,num=sg
            איתך|prep|עם|with you|itkha / itakh|עם|with|2sg (you)|per=2,num=sg
            אתך|prep|עם|with you|itkha / itakh|עם|with|2sg (you)|per=2,num=sg
            איתו|prep|עם|with him|ito|עם|with|3m.sg (him)|per=3,num=sg,gen=m
            אתו|prep|עם|with him|ito|עם|with|3m.sg (him)|per=3,num=sg,gen=m
            איתה|prep|עם|with her|ita|עם|with|3f.sg (her)|per=3,num=sg,gen=f
            איתנו|prep|עם|with us|itanu|עם|with|1pl (us)|per=1,num=pl
            אתנו|prep|עם|with us|itanu|עם|with|1pl (us)|per=1,num=pl
            איתכם|prep|עם|with you all|itkhem|עם|with|2pl (you)|per=2,num=pl
            איתם|prep|עם|with them|itam|עם|with|3pl (them)|per=3,num=pl
            עמי|prep|עם|with me (lit.)|imi|עם|with|1sg (me)|per=1,num=sg
            עמו|prep|עם|with him (lit.)|imo|עם|with|3m.sg (him)|per=3,num=sg
            לי|prep|ל|to / for me|li|ל|to/for|1sg (me)|per=1,num=sg
            לך|prep|ל|to / for you|lekha / lakh|ל|to/for|2sg (you)|per=2,num=sg
            לו|prep|ל|to / for him|lo|ל|to/for|3m.sg (him)|per=3,num=sg,gen=m
            לה|prep|ל|to / for her|la|ל|to/for|3f.sg (her)|per=3,num=sg,gen=f
            לנו|prep|ל|to / for us|lanu|ל|to/for|1pl (us)|per=1,num=pl
            לכם|prep|ל|to / for you all|lakhem|ל|to/for|2m.pl|per=2,num=pl
            לכן|prep|ל|to / for you (f.pl)|lakhen|ל|to/for|2f.pl|per=2,num=pl,gen=f
            להם|prep|ל|to / for them|lahem|ל|to/for|3m.pl|per=3,num=pl
            להן|prep|ל|to / for them (f.)|lahen|ל|to/for|3f.pl|per=3,num=pl,gen=f
            בי|prep|ב|in / at me|bi|ב|in/at|1sg (me)|per=1,num=sg
            בך|prep|ב|in / at you|bekha / bakh|ב|in/at|2sg (you)|per=2,num=sg
            בו|prep|ב|in / at him/it|bo|ב|in/at|3m.sg|per=3,num=sg,gen=m
            בה|prep|ב|in / at her/it|ba|ב|in/at|3f.sg|per=3,num=sg,gen=f
            בנו|prep|ב|in / at us|banu|ב|in/at|1pl (us)|per=1,num=pl
            בכם|prep|ב|in / at you all|bakhem|ב|in/at|2pl|per=2,num=pl
            בהם|prep|ב|in / at them|bahem|ב|in/at|3m.pl|per=3,num=pl
            בהן|prep|ב|in / at them (f.)|bahen|ב|in/at|3f.pl|per=3,num=pl,gen=f
            ממני|prep|מן|from / than me|mimeni|מן|from|1sg (me)|per=1,num=sg
            ממך|prep|מן|from / than you|mimkha / mimekh|מן|from|2sg (you)|per=2,num=sg
            ממנו|prep|מן|from him / us|mimenu|מן|from|3m.sg / 1pl|per=3,num=sg
            ממנה|prep|מן|from her / it|mimena|מן|from|3f.sg|per=3,num=sg,gen=f
            מאיתנו|prep|מן|from us|me'itanu|מן|from|1pl (us)|per=1,num=pl
            מכם|prep|מן|from you all|mikhem|מן|from|2pl|per=2,num=pl
            מהם|prep|מן|from them|mehem|מן|from|3m.pl|per=3,num=pl
            מהן|prep|מן|from them (f.)|mehen|מן|from|3f.pl|per=3,num=pl,gen=f
            אליי|prep|אל|to / toward me|elay|אל|to|1sg (me)|per=1,num=sg
            אליך|prep|אל|to / toward you|elekha / elayikh|אל|to|2sg (you)|per=2,num=sg
            אליו|prep|אל|to / toward him|elav|אל|to|3m.sg|per=3,num=sg,gen=m
            אליה|prep|אל|to / toward her|eleha|אל|to|3f.sg|per=3,num=sg,gen=f
            אלינו|prep|אל|to / toward us|elenu|אל|to|1pl|per=1,num=pl
            אליהם|prep|אל|to / toward them|elehem|אל|to|3pl|per=3,num=pl
            עליי|prep|על|on / about me|alay|על|on/about|1sg (me)|per=1,num=sg
            עליך|prep|על|on / about you|alekha / alayikh|על|on/about|2sg (you)|per=2,num=sg
            עליו|prep|על|on / about him|alav|על|on/about|3m.sg|per=3,num=sg,gen=m
            עליה|prep|על|on / about her|aleha|על|on/about|3f.sg|per=3,num=sg,gen=f
            עלינו|prep|על|on / about us|alenu|על|on/about|1pl|per=1,num=pl
            עליהם|prep|על|on / about them|alehem|על|on/about|3pl|per=3,num=pl
            אצלי|prep|אצל|at my place / with me|etsli|אצל|at/with|1sg (me)|per=1,num=sg
            אצלך|prep|אצל|at your place|etslekha / etslekh|אצל|at/with|2sg (you)|per=2,num=sg
            אצלו|prep|אצל|at his place|etslo|אצל|at/with|3m.sg|per=3,num=sg,gen=m
            אצלה|prep|אצל|at her place|etsla|אצל|at/with|3f.sg|per=3,num=sg,gen=f
            אצלנו|prep|אצל|at our place|etslenu|אצל|at/with|1pl|per=1,num=pl
            אצלם|prep|אצל|at their place|etslam|אצל|at/with|3pl|per=3,num=pl
            בשבילי|prep|בשביל|for me|bishvili|בשביל|for|1sg|per=1,num=sg
            בשבילך|prep|בשביל|for you|bishvilkha|בשביל|for|2sg|per=2,num=sg
            בשבילו|prep|בשביל|for him|bishvilo|בשביל|for|3m.sg|per=3,num=sg
            בשבילה|prep|בשביל|for her|bishvila|בשביל|for|3f.sg|per=3,num=sg,gen=f
            בשבילנו|prep|בשביל|for us|bishvilenu|בשביל|for|1pl|per=1,num=pl
            כמוני|prep|כמו|like me|kamoni|כמו|like|1sg|per=1,num=sg
            כמוך|prep|כמו|like you|kamokha|כמו|like|2sg|per=2,num=sg
            אינו|aux|אין|is not (3m.sg)|eino|אין|not|3m.sg|per=3,num=sg,gen=m,neg=yes
            אינה|aux|אין|is not (3f.sg)|eina|אין|not|3f.sg|per=3,num=sg,gen=f,neg=yes
            אינם|aux|אין|are not (3m.pl)|einam|אין|not|3m.pl|per=3,num=pl,neg=yes
            אינני|aux|אין|I am not|eineni|אין|not|1sg|per=1,num=sg,neg=yes
            """
            )
            .associate { c ->
                c[0] to
                    InflectedPrepHeSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        c[5],
                        c[6],
                        c[7],
                        V2GrammarPackEngine.parseFeatMap(c[8]),
                    )
            }

    val CLOSED_HE: Map<String, ClosedHeSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            אני|pron|אני|I|ani|1sg|he:pron:core
            אתה|pron|אתה|you (m.sg)|ata|2m.sg|he:pron:core
            הוא|pron|הוא|he / it / is|hu|3m.sg|he:pron:core
            היא|pron|היא|she / it / is|hi|3f.sg|he:pron:core
            אנחנו|pron|אנחנו|we|anakhnu|1pl|he:pron:core
            אנו|pron|אנחנו|we (formal)|anu|1pl|he:pron:core
            אתם|pron|אתם|you all (m./mixed)|atem|2m.pl|he:pron:core
            אתן|pron|אתן|you all (f.)|aten|2f.pl|he:pron:core
            הם|pron|הם|they / are (m.)|hem|3m.pl|he:pron:core
            הן|pron|הן|they / are (f.)|hen|3f.pl|he:pron:core
            זה|pron|זה|this / it (m.)|ze|dem.m|he:pron:core
            זאת|pron|זה|this / it (f.)|zot|dem.f|he:pron:core
            זו|pron|זה|this (f.)|zo|dem.f|he:pron:core
            אלה|pron|אלה|these|ele|dem.pl|he:pron:core
            אלו|pron|אלה|these / those|elu|dem.pl|he:pron:core
            מה|pron|מה|what|ma|q|he:pron:core
            מי|pron|מי|who|mi|q|he:pron:core
            איפה|adv|איפה|where|eifo|q|he:pos:adv
            מתי|adv|מתי|when|matay|q|he:pos:adv
            למה|adv|למה|why|lama|q|he:pos:adv
            איך|adv|איך|how|eikh|q|he:pos:adv
            כמה|adv|כמה|how much / several|kama|q/quant|he:pos:adv
            האם|part|האם|whether / yes-no Q|ha'im|q|he:pos:adv
            של|prep|של|of / ’s|shel||he:prep:core
            על|prep|על|on / about|al||he:prep:core
            עם|prep|עם|with|im||he:prep:core
            אל|prep|אל|to / toward (or don’t!)|el / al||he:prep:core
            מן|prep|מן|from|min||he:prep:core
            אצל|prep|אצל|at [someone’s] place|etsel||he:prep:core
            בשביל|prep|בשביל|for|bishvil||he:prep:core
            עבור|prep|עבור|for / on behalf of|avur||he:prep:core
            לפני|prep|לפני|before / ago|lifnei||he:prep:core
            אחרי|prep|אחרי|after / behind|akharei||he:prep:core
            לאחר|prep|לאחר|after (formal)|le'akhar||he:prep:core
            בין|prep|בין|between / among|bein||he:prep:core
            כמו|prep|כמו|like / as|kmo||he:prep:core
            ליד|prep|ליד|next to / near|leyad||he:prep:core
            בלי|prep|בלי|without|bli||he:prep:core
            ללא|prep|ללא|without (formal)|lelo||he:prep:core
            נגד|prep|נגד|against|neged||he:prep:core
            תחת|prep|תחת|under|takhat||he:prep:core
            בתוך|prep|בתוך|inside|betokh||he:prep:core
            מול|prep|מול|opposite / facing|mul||he:prep:core
            דרך|prep|דרך|through / way|derekh||he:prep:core
            עד|prep|עד|until / up to|ad||he:prep:core
            בעקבות|prep|בעקבות|following / in wake of|be'ikvot||he:prep:core
            באמצעות|prep|באמצעות|by means of / via|be'emtsa'ut||he:prep:core
            בידי|prep|בידי|by (agent) / in hands of|biydei||he:prep:core
            מנת|noun|מנת|for sake of (על מנת)|menat|construct|he:constr:smikhut
            פי|noun|פה|according to (על פי) / mouth of|pi|construct|he:constr:smikhut
            שני|num|שניים|two (m. construct)|shnei|construct|he:pos:propn_num
            שתי|num|שתיים|two (f. construct)|shtei|construct|he:pos:propn_num
            שניים|num|שניים|two (m.)|shnayim|m|he:pos:propn_num
            שתיים|num|שתיים|two (f.)|shtayim|f|he:pos:propn_num
            רבים|adj|רב|many (m.pl)|rabim|m.pl|he:pos:adj
            רבות|adj|רב|many (f.pl)|rabot|f.pl|he:pos:adj
            נוספים|adj|נוסף|additional (m.pl)|nosafim|m.pl|he:pos:adj
            נוספות|adj|נוסף|additional (f.pl)|nosafot|f.pl|he:pos:adj
            יש|verb|יש|there is / have|yesh|existential|he:pred:yesh_ein
            אין|verb|אין|there is no / don’t have|ein|neg existential|he:pred:yesh_ein
            לא|adv|לא|no / not|lo|neg|he:neg:lo_al
            כן|adv|כן|yes / indeed|ken||he:pos:adv
            אבל|conj|אבל|but|aval||he:conj:core
            אך|conj|אך|however / but|akh||he:conj:core
            או|conj|או|or|o||he:conj:core
            אם|conj_sub|אם|if / whether|im||he:conj:core
            כי|conj_sub|כי|because / that|ki||he:conj:core
            אשר|conj_sub|אשר|which / who (formal)|asher|rel|he:conj:core
            כדי|conj_sub|כדי|in order to|kdei||he:conj:core
            בגלל|prep|בגלל|because of|biglal||he:prep:core
            למרות|prep|למרות|despite|lamrot||he:prep:core
            גם|adv|גם|also / too|gam||he:pos:adv
            רק|adv|רק|only / just|rak||he:pos:adv
            כבר|adv|כבר|already|kvar||he:pos:adv
            עוד|adv|עוד|more / still|od||he:pos:adv
            עכשיו|adv|עכשיו|now|akhshav||he:pos:adv
            היום|adv|היום|today|hayom||he:pos:adv
            מחר|adv|מחר|tomorrow|makhar||he:pos:adv
            אתמול|adv|אתמול|yesterday|etmol||he:pos:adv
            תמיד|adv|תמיד|always|tamid||he:pos:adv
            מאוד|adv|מאוד|very / much|me'od||he:pos:adv
            הכי|adv|הכי|the most (superlative)|hakhi|superlative|he:pos:adv
            יותר|adv|יותר|more|yoter|comparative|he:pos:adv
            פחות|adv|פחות|less|pakhot||he:pos:adv
            כאן|adv|כאן|here|kan||he:pos:adv
            פה|adv|פה|here (spoken)|po||he:pos:adv
            שם|adv|שם|there|sham||he:pos:adv
            הנה|adv|הנה|here! / hither|hine / hena||he:pos:adv
            אולי|adv|אולי|maybe / perhaps|ulay||he:pos:adv
            בכלל|adv|בכלל|at all / in general|bikhlal||he:pos:adv
            בבקשה|intj|בבקשה|please / you’re welcome|bevakasha||he:pos:adv
            תודה|intj|תודה|thank you|toda||he:pos:adv
            שלום|intj|שלום|hello / peace|shalom||he:pos:adv
            היי|intj|היי|hi / hey|hay||he:pos:adv
            אפשר|adv|אפשר|possible / may I…?|efshar|modal|he:form:NFIN
            צריך|adj|צריך|need to / must (m.)|tsarikh|modal|he:form:NFIN
            צריכה|adj|צריך|need to / must (f.)|tsrikha|modal f.|he:form:NFIN
            יכול|adj|יכול|can / able (m.)|yakhol|modal|he:form:NFIN
            יכולה|adj|יכול|can / able (f.)|yekhola|modal f.|he:form:NFIN
            כל|det|כל|all / every|kol||he:pos:adj
            הכל|pron|הכל|everything|hakol||he:pron:core
            הרבה|det|הרבה|many / a lot|harbe||he:pos:adv
            קצת|adv|קצת|a little|ktsat||he:pos:adv
            ללכת|verb|הלך|to go / walk|lalekhet|inf (Pa'al)|he:form:NFIN
            לעשות|verb|עשה|to do / make|la'asot|inf (Pa'al)|he:form:NFIN
            להיות|verb|היה|to be|lihyot|inf (Pa'al)|he:form:NFIN
            לראות|verb|ראה|to see|lir'ot|inf (Pa'al)|he:form:NFIN
            לבוא|verb|בא|to come|lavo|inf (Pa'al)|he:form:NFIN
            לתת|verb|נתן|to give|latet|inf (Pa'al)|he:form:NFIN
            לקחת|verb|לקח|to take|lakakhat|inf (Pa'al)|he:form:NFIN
            לדעת|verb|ידע|to know|lada'at|inf (Pa'al)|he:form:NFIN
            לומר|verb|אמר|to say|lomar|inf (Pa'al)|he:form:NFIN
            להגיד|verb|הגיד|to tell / say|lehagid|inf (Hif'il)|he:form:NFIN
            לשבת|verb|ישב|to sit|lashevet|inf (Pa'al)|he:form:NFIN
            לצאת|verb|יצא|to go out / leave|latset|inf (Pa'al)|he:form:NFIN
            לדבר|verb|דיבר|to speak|ledaber|inf (Pi'el)|he:form:NFIN
            לשלם|verb|שילם|to pay|leshalem|inf (Pi'el)|he:form:NFIN
            """
            )
            .associate { c -> c[0] to ClosedHeSpec(c[1], c[2], c[3], c[4], c[5], c[6]) }

    val HUF_PAST_SUFFIXES =
        listOf(
            HufSuffixRule(
                "",
                "3m.sg past",
                mapOf("tense" to "past", "per" to "3", "gen" to "m", "num" to "sg"),
            ),
            HufSuffixRule("תי", "1sg past", mapOf("tense" to "past", "per" to "1", "num" to "sg")),
            HufSuffixRule(
                "תם",
                "2m.pl past",
                mapOf("tense" to "past", "per" to "2", "gen" to "m", "num" to "pl"),
            ),
            HufSuffixRule(
                "תן",
                "2f.pl past",
                mapOf("tense" to "past", "per" to "2", "gen" to "f", "num" to "pl"),
            ),
            HufSuffixRule("נו", "1pl past", mapOf("tense" to "past", "per" to "1", "num" to "pl")),
            HufSuffixRule("ו", "3pl past", mapOf("tense" to "past", "per" to "3", "num" to "pl")),
            HufSuffixRule(
                "ה",
                "3f.sg past",
                mapOf("tense" to "past", "per" to "3", "gen" to "f", "num" to "sg"),
            ),
            HufSuffixRule("ת", "2sg past", mapOf("tense" to "past", "per" to "2", "num" to "sg")),
        )
    val HUF_PRES_SUFFIXES =
        listOf(
            HufSuffixRule(
                "ים",
                "m.pl pres.",
                mapOf("tense" to "pres", "gen" to "m", "num" to "pl"),
            ),
            HufSuffixRule(
                "ות",
                "f.pl pres.",
                mapOf("tense" to "pres", "gen" to "f", "num" to "pl"),
            ),
            HufSuffixRule("ת", "f.sg pres.", mapOf("tense" to "pres", "gen" to "f", "num" to "sg")),
            HufSuffixRule("", "m.sg pres.", mapOf("tense" to "pres", "gen" to "m", "num" to "sg")),
        )

    fun stripNiqqud(s: String): String =
        NIQQUD_RE.replace(s, "")
            .replace('״', '"')
            .replace('׳', '\'')
            .replace("\u200f", "")
            .replace("\u200e", "")
            .trim()

    fun fixFinalHe(s: String): String {
        if (s.isEmpty()) return s
        val chars = s.toCharArray()
        for (i in chars.indices) {
            val isEnd = (i == chars.lastIndex) || (i == chars.lastIndex - 1 && chars.last() == '\'')
            val ch = chars[i]
            if (isEnd && ch in TO_FINAL && chars.last() != '\'') {
                chars[i] = TO_FINAL.getValue(ch)
            } else if (!isEnd && ch in FROM_FINAL && chars[i + 1] !in "\"'-־ ") {
                chars[i] = FROM_FINAL.getValue(ch)
            }
        }
        return String(chars)
    }

    fun foldHe(s: String): String {
        val t = stripNiqqud(s).replace("\"", "")
        if (t.isEmpty()) return ""
        return t.split(WS_SPLIT_RE)
            .filter(String::isNotEmpty)
            .joinToString(" ", transform = ::fixFinalHe)
    }

    fun humanHeFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        if ("NFIN" in parts || "V.MSDR" in parts) {
            return Triple(mapOf("form" to "inf"), listOf("he:form:NFIN"), "infinitive")
        }
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "he:mood:IMP"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "he:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "he:tense:FUT"
            }
            "PRS" in parts || "V.PTCP" in parts -> {
                f["tense"] = "pres"
                cards += "he:tense:PRS"
            }
        }
        for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
        when {
            "SG" in parts -> f["num"] = "sg"
            "PL" in parts -> f["num"] = "pl"
            "DU" in parts -> f["num"] = "du"
        }
        if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
        if ("CONSSD" in parts || "CONST" in parts) {
            f["state"] = "construct"
            cards += "he:constr:smikhut"
        }
        val perNum = f["per"]?.let { "$it${f["num"].orEmpty()}" } ?: f["num"].orEmpty()
        val lbl =
            listOf(
                    perNum,
                    f["gen"].orEmpty(),
                    f["tense"] ?: f["mood"].orEmpty(),
                    if (f["state"] == "construct") "construct" else "",
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return Triple(f, cards, lbl)
    }
}
