package co.fallsoft.vipi.immersion

/** Static Urdu (`ur`, RTL Nastaliq + Roman Urdu) normalization, transliteration, and tables. */
internal object UrGrammarRules {
    data class UrFusedPronSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val reading: String,
        val stemDisp: String,
        val postpDisp: String,
        val postpGloss: String,
        val subpos: String,
        val card1: String,
        val card2: String,
    )

    data class UrIrregVerbSpec(
        val lemma: String,
        val pos: String,
        val gloss: String,
        val reading: String,
        val subpos: String,
        val features: Map<String, String>,
        val cardId: String,
    )

    data class UrClosedSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val reading: String,
        val subpos: String,
        val cardId: String,
    )

    data class UrVerbEndingRule(
        val suffix: String,
        val label: String,
        val features: Map<String, String>,
        val cardId: String,
    )

    const val UR_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Roman Urdu Reading Lexicon (Apache-2.0 / MIT / CC BY-SA 4.0)"

    private const val UR_LETTER =
        """[\u0621-\u065F\u0670-\u06D3\u06D5-\u06EF\u06FA-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]"""

    val TOKEN_RE_UR =
        Regex(
            """[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]++|[0-9۰-۹٠-٩]++(?:[.,٫][0-9۰-۹٠-٩]++)*+|$UR_LETTER++(?:\u200c$UR_LETTER++)*+|[A-Za-z0-9]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_UR = Regex("""^[.,!?;:،؛؟۔٪()\[\]"“”‘’«»—–\-…]+$""")
    val NUM_RE_UR = Regex("""^[0-9۰-۹٠-٩]+(?:[.,٫][0-9۰-۹٠-٩]+)*$""")
    val UR_CHAR_RE = Regex("""[\u0600-\u06FF\uFB50-\uFDFF\uFE70-\uFEFF]""")
    private val HARAKAT_UR_RE =
        Regex("""[\u0610-\u061A\u064B-\u064F\u0651-\u0653\u0655-\u065F\u0670\u06D6-\u06ED]""")
    private val WS_RE = Regex("""\s+""")

    private val ASPIRATED_UR: Map<String, String> =
        mapOf(
            "بھ" to "bh",
            "پھ" to "ph",
            "تھ" to "th",
            "ٹھ" to "ṭh",
            "جھ" to "jh",
            "چھ" to "ch",
            "دھ" to "dh",
            "ڈھ" to "ḍh",
            "رھ" to "rh",
            "کھ" to "kh",
            "گھ" to "gh",
            "لھ" to "lh",
            "مھ" to "mh",
            "نھ" to "nh",
        )
    private val CHAR_ROM_UR: Map<Char, String> =
        mapOf(
            'آ' to "ā",
            'ا' to "a",
            'أ' to "a",
            'إ' to "i",
            'ب' to "b",
            'پ' to "p",
            'ت' to "t",
            'ٹ' to "ṭ",
            'ث' to "s",
            'ج' to "j",
            'چ' to "c",
            'ح' to "h",
            'خ' to "kh",
            'د' to "d",
            'ڈ' to "ḍ",
            'ذ' to "z",
            'ر' to "r",
            'ڑ' to "ṛ",
            'ز' to "z",
            'ژ' to "zh",
            'س' to "s",
            'ش' to "sh",
            'ص' to "s",
            'ض' to "z",
            'ط' to "t",
            'ظ' to "z",
            'ع' to "a",
            'غ' to "gh",
            'ف' to "f",
            'ق' to "q",
            'ک' to "k",
            'گ' to "g",
            'ل' to "l",
            'م' to "m",
            'ن' to "n",
            'ں' to "ṉ",
            'و' to "o",
            'ؤ' to "o",
            'ہ' to "h",
            'ۃ' to "a",
            'ة' to "a",
            'ھ' to "h",
            'ء' to "",
            'ی' to "ī",
            'ئ' to "i",
            'ے' to "e",
        )

    private val IZAFAT_EXCLUSIONS = setOf("لیے", "لئے", "چائے", "جائے", "آئے", "گئے", "نئے")

    fun hasIzafatUr(raw: String): Boolean {
        val s = raw.trim()
        return s.isNotEmpty() &&
            s !in IZAFAT_EXCLUSIONS &&
            (s.endsWith("\u0650") || s.endsWith("ۂ") || s.endsWith("ۂ") || s.endsWith("ئے"))
    }

    fun normUr(s: String): String {
        if (s.isEmpty()) return ""
        val mapped =
            buildString(s.length) {
                for (c in s) {
                    when (c) {
                        'ي',
                        'ى' -> append('ی')
                        'ك' -> append('ک')
                        'ه',
                        'ە',
                        'ۂ' -> append('ہ')
                        '\u0640',
                        '\u0650',
                        'ٔ',
                        '\u200c' -> Unit
                        else -> append(c)
                    }
                }
            }
        return WS_RE.replace(HARAKAT_UR_RE.replace(mapped, ""), " ").trim()
    }

    fun foldUr(s: String): String {
        val t =
            normUr(s)
                .replace('ۃ', 'ہ')
                .replace('ة', 'ہ')
                .replace("ء", "")
                .replace("لئے", "لیے")
                .replace("چاہئے", "چاہیے")
                .replace("کیجئے", "کیجیے")
                .replace("دیجئے", "دیجیے")
                .replace("لیجئے", "لیجیے")
        return WS_RE.replace(t, " ").trim()
    }

    fun romanizeUr(word: String): String {
        val s = normUr(word)
        if (s.isEmpty()) return ""
        val out = StringBuilder(s.length * 2)
        var i = 0
        val n = s.length
        while (i < n) {
            if (i + 1 < n) {
                val di = s.substring(i, i + 2)
                val asp = ASPIRATED_UR[di]
                if (asp != null) {
                    out.append(asp)
                    i += 2
                    continue
                }
            }
            val ch = s[i]
            when {
                ch == 'ا' && i > 0 -> out.append("ā")
                ch == 'ہ' && i == n - 1 && i > 0 && s[i - 1] !in setOf('ا', 'و', 'ی', 'ے') ->
                    out.append("a")
                ch == 'ی' && i == 0 -> out.append("y")
                ch == 'و' && i == 0 -> out.append("v")
                else -> out.append(CHAR_ROM_UR[ch].orEmpty())
            }
            i += 1
        }
        return out.toString()
    }

    val VERB_ENDINGS_UR: List<UrVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            ئیے|hon imp (آپ)|mood=imp,polite=aap|ur:polite:adab
            یے|hon imp (آپ)|mood=imp,polite=aap|ur:polite:adab
            تا|m.sg hab.|gen=m,num=sg,aspect=hab|ur:aspect:hab
            تیں|f.pl hab.|gen=f,num=pl,aspect=hab|ur:aspect:hab
            تی|f. hab.|gen=f,aspect=hab|ur:aspect:hab
            تے|m.pl/hon hab.|gen=m,num=pl,aspect=hab|ur:aspect:hab
            نے|obl. inf.|form=inf,case=obl|ur:form:NFIN_KAR
            نی|f. inf.|form=inf,gen=f|ur:form:NFIN_KAR
            ؤں|1sg subj.|per=1,num=sg,mood=subj|ur:mood:SBJV
            وں|1sg subj.|per=1,num=sg,mood=subj|ur:mood:SBJV
            ئیں|pl/hon subj.|num=pl,mood=subj|ur:mood:SBJV
            یں|pl/hon subj.|num=pl,mood=subj|ur:mood:SBJV
            ؤ|2pl imp (تم)|mood=imp,polite=tum|ur:polite:adab
            یا|m.sg pfv.|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ئی|f.sg pfv.|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ئے|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            ا|m.sg pfv.|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ی|f.sg pfv.|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ے|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            """
            )
            .map { c -> UrVerbEndingRule(c[0], c[1], V2GrammarPackEngine.parseFeatMap(c[2]), c[3]) }

    val FUSED_PRON_UR: Map<String, UrFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            مجھے|pron|میں|to me / I (dat.)|mujhe|مجھ|کو|to/DO|1sg dat|ur:postp:ko|ur:case:oblique
            تجھے|pron|تو|to you (tu)|tujhe|تجھ|کو|to/DO|2sg dat|ur:postp:ko|ur:polite:adab
            تمہیں|pron|تم|to you / you|tumheṉ|تم|کو|to/DO|2pl dat|ur:postp:ko|ur:polite:adab
            اسے|pron|وہ|him / her / to him-her|use / ise|اس|کو|to/DO|3sg dat|ur:postp:ko|ur:case:oblique
            ہمیں|pron|ہم|to us / us|hameṉ|ہم|کو|to/DO|1pl dat|ur:postp:ko|ur:case:oblique
            انہیں|pron|وہ|them / to them|unheṉ / inheṉ|ان|کو|to/DO|3pl dat|ur:postp:ko|ur:case:oblique
            کسے|pron|کون|whom / to whom|kise|کس|کو|to/DO|q dat|ur:postp:ko|ur:case:oblique
            جسے|pron|جو|whom (rel.)|jise|جس|کو|to/DO|rel dat|ur:postp:ko|ur:case:oblique
            میرا|pron|میں|my (m.sg)|merā|مجھ|را|poss. m.sg|1sg poss m|ur:postp:ka_ke_ki|ur:pron:core
            میری|pron|میں|my (f.)|merī|مجھ|ری|poss. f.|1sg poss f|ur:postp:ka_ke_ki|ur:pron:core
            میرے|pron|میں|my (m.pl/obl)|mere|مجھ|رے|poss. m.obl|1sg poss obl|ur:postp:ka_ke_ki|ur:case:oblique
            تیرا|pron|تو|your (tu, m.sg)|terā|تجھ|را|poss. m.sg|2sg poss m|ur:postp:ka_ke_ki|ur:polite:adab
            تیری|pron|تو|your (tu, f.)|terī|تجھ|ری|poss. f.|2sg poss f|ur:postp:ka_ke_ki|ur:polite:adab
            تیرے|pron|تو|your (tu, m.obl)|tere|تجھ|رے|poss. m.obl|2sg poss obl|ur:postp:ka_ke_ki|ur:polite:adab
            تمہارا|pron|تم|your (m.sg)|tumhārā|تم|ہارا|poss. m.sg|2pl poss m|ur:postp:ka_ke_ki|ur:polite:adab
            تمہاری|pron|تم|your (f.)|tumhārī|تم|ہاری|poss. f.|2pl poss f|ur:postp:ka_ke_ki|ur:polite:adab
            تمہارے|pron|تم|your (m.pl/obl)|tumhāre|تم|ہارے|poss. m.obl|2pl poss obl|ur:postp:ka_ke_ki|ur:polite:adab
            ہمارا|pron|ہم|our (m.sg)|hamārā|ہم|آرا|poss. m.sg|1pl poss m|ur:postp:ka_ke_ki|ur:pron:core
            ہماری|pron|ہم|our (f.)|hamārī|ہم|آری|poss. f.|1pl poss f|ur:postp:ka_ke_ki|ur:pron:core
            ہمارے|pron|ہم|our (m.pl/obl)|hamāre|ہم|آرے|poss. m.obl|1pl poss obl|ur:postp:ka_ke_ki|ur:case:oblique
            انہوں|pron|وہ|they / he-she (hon. obl.)|unhoṉ|وہ|وں|obl.pl|3pl obl|ur:case:oblique|ur:pron:core
            """
            )
            .associate { c ->
                c[0] to UrFusedPronSpec(c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10])
            }

    val IRREG_VERBS_UR: Map<String, UrIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            ہوں|ہونا|aux|am|hūṉ|1sg pres|per=1,num=sg,tense=pres|ur:verb:copula
            ہے|ہونا|aux|is|hai|3sg pres|per=3,num=sg,tense=pres|ur:verb:copula
            ہو|ہونا|aux|are (تم) / be|ho|2pl pres / subj|per=2,tense=pres|ur:verb:copula
            ہیں|ہونا|aux|are (pl. / آپ)|haiṉ|pl / hon pres|num=pl,tense=pres|ur:verb:copula
            تھا|ہونا|aux|was (m.sg)|thā|m.sg past|gen=m,num=sg,tense=past|ur:verb:copula
            تھی|ہونا|aux|was (f.sg)|thī|f.sg past|gen=f,num=sg,tense=past|ur:verb:copula
            تھے|ہونا|aux|were (m.pl / آپ)|the|m.pl past|gen=m,num=pl,tense=past|ur:verb:copula
            تھیں|ہونا|aux|were (f.pl)|thīṉ|f.pl past|gen=f,num=pl,tense=past|ur:verb:copula
            ہوا|ہونا|verb|happened / became (m.)|huā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            ہوئی|ہونا|verb|happened / became (f.)|huī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            ہوئے|ہونا|verb|happened / became (m.pl)|hue|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            گا|گا|aux|will (m.sg)|gā|m.sg fut|gen=m,num=sg,tense=fut|ur:tense:FUT
            گی|گا|aux|will (f.)|gī|f. fut|gen=f,tense=fut|ur:tense:FUT
            گے|گا|aux|will (m.pl / آپ)|ge|m.pl fut|gen=m,num=pl,tense=fut|ur:tense:FUT
            کیے|کرنا|verb|did / made (m.pl)|kiye|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            کیجیے|کرنا|verb|please do (آپ)|kījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            کرو|کرنا|verb|do! (تم)|karo|2pl imp|mood=imp,polite=tum|ur:polite:adab
            کروں|کرنا|verb|do (1sg subj.)|karūṉ|1sg subj|per=1,num=sg,mood=subj|ur:mood:SBJV
            کریں|کرنا|verb|do (pl/hon subj.)|kareṉ|pl/hon subj|num=pl,mood=subj|ur:mood:SBJV
            گیا|جانا|verb|went / completion (m.sg)|gayā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            گئی|جانا|verb|went / completion (f.sg)|gaī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            گئے|جانا|verb|went / completion (m.pl)|gae|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            گئیں|جانا|verb|went (f.pl)|gaīṉ|f.pl pfv|gen=f,num=pl,aspect=pfv|ur:aspect:pfv
            جائیے|جانا|verb|please go (آپ)|jāiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            دیا|دینا|verb|gave (m.sg)|diyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            دی|دینا|verb|gave (f.sg)|dī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            دیے|دینا|verb|gave (m.pl)|diye|m.pl pfv|gen=m,num=pl,aspect=pfv|ur:aspect:pfv
            دے|دینا|verb|give (3sg subj. / stem)|de|3sg subj|mood=subj|ur:mood:SBJV
            دیں|دینا|verb|give (pl/hon subj.)|deṉ|pl subj|num=pl,mood=subj|ur:mood:SBJV
            دیجیے|دینا|verb|please give (آپ)|dījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لیا|لینا|verb|took (m.sg)|liyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            لی|لینا|verb|took (f.sg)|lī|f.sg pfv|gen=f,num=sg,aspect=pfv|ur:aspect:pfv
            لے|لینا|verb|take (3sg subj. / stem)|le|3sg subj|mood=subj|ur:mood:SBJV
            لیں|لینا|verb|take (pl/hon subj.)|leṉ|pl subj|num=pl,mood=subj|ur:mood:SBJV
            لیجیے|لینا|verb|please take (آپ)|lījiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لو|لینا|verb|take! (تم)|lo|2pl imp|mood=imp,polite=tum|ur:verb:vector_modal
            پیا|پینا|verb|drank (m.sg)|piyā|m.sg pfv|gen=m,num=sg,aspect=pfv|ur:aspect:pfv
            پی|پینا|verb|drank (f.) / drink|pī|f. pfv|gen=f,aspect=pfv|ur:aspect:pfv
            آئیے|آنا|verb|please come (آپ)|āiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            لائیے|لانا|verb|please bring (آپ)|lāiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            فرمائیے|فرمانا|verb|please say / grace (آپ)|farmāiye|adab hon imp|mood=imp,polite=adab|ur:polite:adab
            بیٹھیے|بیٹھنا|verb|please sit (آپ)|baiṭhiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            رکھیے|رکھنا|verb|please place/keep (آپ)|rakhiye|hon imp|mood=imp,polite=aap|ur:polite:adab
            رہا|رہنا|aux|progressive ~ing (m.sg)|rahā|m.sg prog|gen=m,num=sg,aspect=prog|ur:aspect:prog
            رہی|رہنا|aux|progressive ~ing (f.)|rahī|f. prog|gen=f,aspect=prog|ur:aspect:prog
            رہے|رہنا|aux|progressive ~ing (m.pl/hon)|rahe|m.pl prog|gen=m,num=pl,aspect=prog|ur:aspect:prog
            سکتا|سکنا|aux|can (m.sg)|saktā|m.sg modal|gen=m,num=sg,modal=can|ur:verb:vector_modal
            سکتی|سکنا|aux|can (f.)|saktī|f. modal|gen=f,modal=can|ur:verb:vector_modal
            سکتے|سکنا|aux|can (m.pl/hon)|sakte|m.pl modal|gen=m,num=pl,modal=can|ur:verb:vector_modal
            چکا|چکنا|aux|already finished (m.sg)|cukā|m.sg completive|gen=m,aspect=pfv|ur:verb:vector_modal
            چکی|چکنا|aux|already finished (f.)|cukī|f. completive|gen=f,aspect=pfv|ur:verb:vector_modal
            چکے|چکنا|aux|already finished (m.pl)|cuke|m.pl completive|gen=m,num=pl,aspect=pfv|ur:verb:vector_modal
            پڑتا|پڑنا|aux|have to (m.sg)|paṛtā|compulsion|gen=m|ur:verb:compulsion
            پڑا|پڑنا|aux|had to / fell (m.sg)|paṛā|m.sg pfv|gen=m,aspect=pfv|ur:verb:compulsion
            چاہیے|چاہیے|aux|need / should|cāhiye|modal|modal=should|ur:verb:compulsion
            """
            )
            .associate { c ->
                c[0] to
                    UrIrregVerbSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        c[5],
                        V2GrammarPackEngine.parseFeatMap(c[6]),
                        c[7],
                    )
            }

    val CLOSED_UR: Map<String, UrClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            نے|prep|نے|ergative subj.|ne|erg|ur:postp:ne
            کو|prep|کو|to / DO / dat.|ko|acc/dat|ur:postp:ko
            کا|prep|کا|of / ’s (m.sg)|kā|poss m.sg|ur:postp:ka_ke_ki
            کے|prep|کا|of / ’s (m.pl/obl)|ke|poss m.obl|ur:postp:ka_ke_ki
            کی|prep|کا|of / ’s (f.)|kī|poss f.|ur:postp:ka_ke_ki
            پر|prep|پر|on / at|par|loc|ur:postp:loc_abl
            پہ|prep|پر|on / at (spoken)|pe|loc spoken|ur:postp:loc_abl
            سے|prep|سے|from / with / than|se|abl/ins|ur:postp:loc_abl
            تک|prep|تک|until / up to|tak||ur:postp:loc_abl
            لیے|prep|لیے|for (کے لیے)|liye|postp|ur:postp:compound
            ساتھ|prep|ساتھ|with / together|sāth|postp|ur:postp:compound
            بعد|prep|بعد|after (کے بعد)|ba'd|postp|ur:postp:compound
            پہلے|prep|پہلے|before / first|pahle|postp/adv|ur:postp:compound
            پاس|prep|پاس|near / have (کے پاس)|pās|postp|ur:postp:compound
            بارے|prep|بارے|about (کے بارے میں)|bāre|postp|ur:postp:compound
            بغیر|prep|بغیر|without (کے بغیر)|baghair|postp|ur:postp:compound
            طرف|prep|طرف|toward (کی طرف)|taraf|postp|ur:postp:compound
            وجہ|noun|وجہ|reason (کی وجہ سے)|vajah|f.|ur:postp:compound
            والا|prep|والا|one with / about to (m.)|vālā|m.sg|ur:form:NFIN_KAR
            والے|prep|والا|ones with / about to (m.pl/obl)|vāle|m.pl/obl|ur:form:NFIN_KAR
            والی|prep|والا|one with / about to (f.)|vālī|f.|ur:form:NFIN_KAR
            ہم|pron|ہم|we|ham|1pl|ur:pron:core
            تم|pron|تم|you (familiar)|tum|2pl tum|ur:polite:adab
            آپ|pron|آپ|you (respectful)|āp|hon aap|ur:polite:adab
            یہ|pron|یہ|this / he / she / these|ye|near|ur:pron:core
            وہ|pron|وہ|that / he / she / they|vo|far|ur:pron:core
            اس|det|وہ|this / that / him-her (obl.)|is / us|sg obl|ur:case:oblique
            ان|det|وہ|these / those / them (obl.)|in / un|pl obl|ur:case:oblique
            مجھ|pron|میں|me (obl. stem)|mujh|1sg obl|ur:case:oblique
            کس|det|کون|which / whom (obl.)|kis|q obl|ur:case:oblique
            جس|pron|جو|which / whom (rel. obl.)|jis|rel obl|ur:case:oblique
            اپنا|pron|اپنا|one’s own (m.sg)|apnā|refl m.sg|ur:pron:core
            اپنی|pron|اپنا|one’s own (f.)|apnī|refl f.|ur:pron:core
            اپنے|pron|اپنا|one’s own (m.pl/obl)|apne|refl m.obl|ur:pron:core
            کون|pron|کون|who|kaun|q|ur:pron:core
            جو|pron|جو|who / which (rel.)|jo|rel|ur:pron:core
            کوئی|det|کوئی|someone / any|koī|indef|ur:pron:core
            کسی|pron|کوئی|someone / any (obl.)|kisī|indef obl|ur:case:oblique
            کچھ|det|کچھ|some / something|kuch|indef|ur:pron:core
            سب|pron|سب|all / everyone|sab||ur:pron:core
            نہیں|part|نہیں|not / no|nahīṉ|neg|ur:part:focus_neg
            مت|part|مت|don’t! (imperative)|mat|neg imp|ur:part:focus_neg
            نہ|part|نہ|not / do not (polite)|na|neg|ur:part:focus_neg
            بھی|part|بھی|also / too / even|bhī|focus|ur:part:focus_neg
            ہی|part|ہی|only / right (emphatic)|hī|focus|ur:part:focus_neg
            تو|part|تو|as for (topic) / then (or tu)|to / tū|topic|ur:part:focus_neg
            جی|part|جی|yes (polite) / respect marker|jī|honorific|ur:polite:adab
            اور|conj|اور|and / more|aur||ur:conj:core
            لیکن|conj|لیکن|but|lekin||ur:conj:core
            مگر|conj|مگر|but|magar||ur:conj:core
            یا|conj|یا|or|yā||ur:conj:core
            کہ|conj_sub|کہ|that|ke / kih||ur:conj:core
            کیونکہ|conj_sub|کیونکہ|because|kyoṉke||ur:conj:core
            اگر|conj_sub|اگر|if|agar||ur:conj:core
            تاکہ|conj_sub|تاکہ|so that (+ subj.)|tāke||ur:mood:SBJV
            جب|conj_sub|جب|when|jab||ur:conj:core
            تب|adv|تب|then|tab||ur:pos:adv
            اب|adv|اب|now|ab||ur:pos:adv
            ابھی|adv|ابھی|right now / still|abhī|اب+ہی|ur:part:focus_neg
            یہاں|adv|یہاں|here|yahāṉ||ur:pos:adv
            وہاں|adv|وہاں|there|vahāṉ||ur:pos:adv
            کہاں|adv|کہاں|where?|kahāṉ|q|ur:pos:adv
            کب|adv|کب|when?|kab|q|ur:pos:adv
            کیوں|adv|کیوں|why?|kyoṉ|q|ur:pos:adv
            کیسے|adv|کیسے|how?|kaise|q|ur:pos:adv
            بہت|adv|بہت|very / much|bahut||ur:pos:adv
            تھوڑا|adj|تھوڑا|a little (m.)|thoṛā|m.sg|ur:pos:adj
            تھوڑی|adj|تھوڑا|a little (f.)|thoṛī|f.|ur:pos:adj
            کل|adv|کل|yesterday / tomorrow|kal||ur:pos:adv
            آج|adv|آج|today|āj||ur:pos:adv
            پھر|adv|پھر|again / then|phir||ur:pos:adv
            جلدی|adv|جلدی|quickly / early|jaldī||ur:pos:adv
            ضرور|adv|ضرور|definitely / surely|zarūr||ur:pos:adv
            شاید|adv|شاید|maybe / perhaps|shāyad|(+ subj.)|ur:mood:SBJV
            روز|adv|روز|daily / every day|roz||ur:pos:adv
            براہ|prep|براہ|by way of (براہِ کرم kindly)|barāh-e|izafat|ur:syntax:izafat
            ایک|det|ایک|one / a|ek||ur:pos:propn_num
            دو|num|دو|two (or give!)|do||ur:pos:propn_num
            تین|num|تین|three|tīn||ur:pos:propn_num
            چار|num|چار|four|cār||ur:pos:propn_num
            پانچ|num|پانچ|five|pāṉc||ur:pos:propn_num
            دس|num|دس|ten|das||ur:pos:propn_num
            پورا|adj|پورا|full / complete (m.sg)|pūrā|m.sg|ur:pos:adj
            پوری|adj|پورا|full / complete (f.)|pūrī|f.|ur:pos:adj
            پورے|adj|پورا|full / complete (m.pl/obl)|pūre|m.pl/obl|ur:pos:adj
            السلام|intj|السلام|peace (السلام علیکم)|as-salāmu|greeting|ur:polite:adab
            علیکم|intj|علیکم|upon you (السلام علیکم)|alaikum|greeting|ur:polite:adab
            عائشہ|propn|عائشہ|Aisha|Ā'isha|name|ur:pos:propn_num
            احمد|propn|احمد|Ahmad|Ahmad|name|ur:pos:propn_num
            """
            )
            .associate { c -> c[0] to UrClosedSpec(c[1], c[2], c[3], c[4], c[5], c[6]) }

    val SENT_END_PUNCTS_UR = setOf("۔", ".", "!", "?", "؟", "\"", "“")
    val CLAUSE_RESET_PUNCTS_UR = setOf("۔", ".", "!", "?", "؟")
    val COMPOUND_POSTP_TAILS_UR =
        setOf(
            "لیے",
            "ساتھ",
            "بعد",
            "پہلے",
            "پاس",
            "بارے",
            "بغیر",
            "طرف",
            "وجہ",
            "خلاف",
            "علاوہ",
            "نیچے",
            "اوپر",
            "سامنے",
            "پیچھے",
            "اندر",
            "باہر",
        )
    val POSTPOSITIONS_UR = setOf("نے", "کو", "کا", "کے", "کی", "میں", "پر", "پہ", "سے", "تک")
    val LIGHT_VERBS_UR = setOf("کرنا", "ہونا", "دینا", "فرمانا", "لانا", "رکھنا")
    val VECTOR_LEMMAS_UR = setOf("جانا", "لینا", "دینا", "پڑنا")
    val MODAL_LEMMAS_UR = setOf("سکنا", "پانا", "چکنا")

    fun humanUrFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("OBL" in parts) {
            f["case"] = "obl"
            cards += "ur:case:oblique"
        }
        if ("NFIN" in parts) {
            cards += "ur:form:NFIN_KAR"
            f["form"] = "inf"
            return Triple(f, cards, "infinitive")
        }
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "ur:polite:adab"
        } else if ("SBJV" in parts) {
            f["mood"] = "subj"
            cards += "ur:mood:SBJV"
        }
        when {
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "ur:tense:FUT"
            }
            "PROG" in parts -> {
                f["aspect"] = "prog"
                cards += "ur:aspect:prog"
            }
            "HAB" in parts || "IPFV" in parts -> {
                f["aspect"] = "hab"
                cards += "ur:aspect:hab"
            }
            "PFV" in parts || "PST" in parts -> {
                f["aspect"] = "pfv"
                cards += "ur:aspect:pfv"
            }
        }
        if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
        if ("PL" in parts) f["num"] = "pl" else if ("SG" in parts) f["num"] = "sg"
        for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
        val lbl =
            listOf(
                    f["gen"].orEmpty(),
                    f["num"].orEmpty(),
                    f["case"].orEmpty(),
                    f["aspect"].orEmpty().ifEmpty {
                        f["tense"].orEmpty().ifEmpty { f["mood"].orEmpty() }
                    },
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return Triple(f, cards, lbl)
    }
}
