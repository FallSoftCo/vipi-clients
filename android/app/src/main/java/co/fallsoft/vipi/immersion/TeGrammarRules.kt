package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class TeFusedPronSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val stemDisp: String,
    val postpDisp: String,
    val postpGloss: String,
    val subpos: String,
    val card1: String,
    val card2: String,
)

internal data class TeIrregVerbSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val subpos: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class TeClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class TeIrregObliqueSpec(val lemma: String, val pos: String, val gloss: String)

internal data class TeCaseSuffixRule(
    val suffix: String,
    val gloss: String,
    val caseTag: String,
    val cardId: String,
)

internal data class TeVerbEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class TeGaruRule(val suffix: String, val caseTag: String, val label: String)

internal data class TeCliticRule(
    val suffix: String,
    val display: String,
    val gloss: String,
    val role: String,
    val cardId: String,
)

/**
 * Static Telugu (`te`, తెలుగు) normalization, ISO-15919 romanization, vowel harmony (`-కు/-కి`,
 * `-ను/-ని`), inclusive `మనం` vs exclusive `మేము`, honorific `-గారు/-అండీ`, verb tables, and
 * construction detectors.
 */
internal object TeGrammarRules {
    const val TE_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Tatoeba (CC BY 2.0 FR)"

    const val VIRAMA_TE = '\u0c4d'

    val TOKEN_RE_TE =
        Regex(
            """[\u0C00-\u0C7F]++|[0-9౦-౯]++(?:[.,][0-9౦-౯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_TE = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$""")
    val NUM_RE_TE = Regex("""^[0-9౦-౯]++(?:[.,][0-9౦-౯]++)*+$""")
    val TE_CHAR_RE = Regex("""[\u0C00-\u0C7F]""")
    private val WS_RE = Regex("""\s+""")

    private val INDEP_V: Map<Char, String> =
        mapOf(
            'అ' to "a",
            'ఆ' to "ā",
            'ఇ' to "i",
            'ఈ' to "ī",
            'ఉ' to "u",
            'ఊ' to "ū",
            'ఋ' to "ṛ",
            'ఎ' to "e",
            'ఏ' to "ē",
            'ఐ' to "ai",
            'ఒ' to "o",
            'ఓ' to "ō",
            'ఔ' to "au",
        )
    private val MATRA_V: Map<Char, String> =
        mapOf(
            'ా' to "ā",
            'ి' to "i",
            'ీ' to "ī",
            'ు' to "u",
            'ూ' to "ū",
            'ృ' to "ṛ",
            'ె' to "e",
            'ే' to "ē",
            'ై' to "ai",
            'ొ' to "o",
            'ో' to "ō",
            'ౌ' to "au",
        )
    private val CONS: Map<Char, String> =
        mapOf(
            'క' to "k",
            'ఖ' to "kh",
            'గ' to "g",
            'ఘ' to "gh",
            'ఙ' to "ṅ",
            'చ' to "c",
            'ఛ' to "ch",
            'జ' to "j",
            'ఝ' to "jh",
            'ఞ' to "ñ",
            'ట' to "ṭ",
            'ఠ' to "ṭh",
            'డ' to "ḍ",
            'ఢ' to "ḍh",
            'ణ' to "ṇ",
            'త' to "t",
            'థ' to "th",
            'ద' to "d",
            'ధ' to "dh",
            'న' to "n",
            'ప' to "p",
            'ఫ' to "ph",
            'బ' to "b",
            'భ' to "bh",
            'మ' to "m",
            'య' to "y",
            'ర' to "r",
            'ఱ' to "ṟ",
            'ల' to "l",
            'ళ' to "ḷ",
            'వ' to "v",
            'శ' to "ś",
            'ష' to "ṣ",
            'స' to "s",
            'హ' to "h",
        )

    fun translateTeluguDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '౦'..'౯') append(('0'.code + (c.code - '౦'.code)).toChar()) else append(c)
            }
        }

    fun normTe(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFC)
            .replace("\u200d", "")
            .replace("\u200c", "")

    fun foldTe(s: String): String = WS_RE.replace(normTe(s).replace('ఁ', 'ం'), " ").trim()

    fun romanizeTe(word: String): String {
        val s = normTe(word)
        if (s.isEmpty()) return ""
        val out = StringBuilder(s.length * 2)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cRom = CONS[ch]
            when {
                cRom != null -> {
                    if (i + 1 < n && s[i + 1] == VIRAMA_TE) {
                        out.append(cRom)
                        i += 2
                    } else if (i + 1 < n && s[i + 1] in MATRA_V) {
                        out.append(cRom).append(MATRA_V.getValue(s[i + 1]))
                        i += 2
                    } else {
                        out.append(cRom).append('a')
                        i += 1
                    }
                }
                ch in INDEP_V -> {
                    out.append(INDEP_V.getValue(ch))
                    i += 1
                }
                ch == 'ం' || ch == 'ఁ' -> {
                    out.append('ṁ')
                    i += 1
                }
                ch == 'ః' -> {
                    out.append('ḥ')
                    i += 1
                }
                ch in '౦'..'౯' -> {
                    out.append(('0'.code + (ch.code - '౦'.code)).toChar())
                    i += 1
                }
                ch in '0'..'9' -> {
                    out.append(ch)
                    i += 1
                }
                else -> i += 1
            }
        }
        return out.toString()
    }

    val FUSED_PRON_TE: Map<String, TeFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            నన్ను|pron|నేను|me (acc.)|నన్|ను|acc.|1sg acc|te:case:acc_dat|te:pron:clusivity
            నాకు|pron|నేను|to me / I have|నా|కు|dat.|1sg dat|te:case:acc_dat|te:pron:clusivity
            నా|pron|నేను|my (obl.)|నా|∅|gen. obl.|1sg gen|te:case:oblique|te:pron:clusivity
            నాతో|pron|నేను|with me|నా|తో|com.|1sg com|te:case:loc_inst|te:pron:clusivity
            నేనే|pron|నేను|I myself! (emph.)|నేను|ఏ|emph. only|1sg emph|te:part:clitics|te:pron:clusivity
            మనల్ని|pron|మనం|us (inclusive acc.)|మనల్|ని|acc.|1pl.incl acc|te:pron:clusivity|te:case:acc_dat
            మనకు|pron|మనం|to us (inclusive!)|మన|కు|dat.|1pl.incl dat|te:pron:clusivity|te:case:acc_dat
            మనకి|pron|మనం|to us (spoken incl.)|మన|కి|dat.|1pl.incl dat|te:pron:clusivity|te:case:acc_dat
            మన|pron|మనం|our (inclusive!)|మన|∅|gen. obl.|1pl.incl gen|te:pron:clusivity|te:case:oblique
            మనతో|pron|మనం|with us (inclusive)|మన|తో|com.|1pl.incl com|te:pron:clusivity|te:case:loc_inst
            మమ్మల్ని|pron|మేము|us (exclusive acc.)|మమ్మల్|ని|acc.|1pl.excl acc|te:pron:clusivity|te:case:acc_dat
            మాకు|pron|మేము|to us (exclusive!)|మా|కు|dat.|1pl.excl dat|te:pron:clusivity|te:case:acc_dat
            మా|pron|మేము|our (exclusive!)|మా|∅|gen. obl.|1pl.excl gen|te:pron:clusivity|te:case:oblique
            మాతో|pron|మేము|with us (exclusive)|మా|తో|com.|1pl.excl com|te:pron:clusivity|te:case:loc_inst
            నిన్ను|pron|నువ్వు|you (2sg acc.)|నిన్|ను|acc.|2sg acc|te:case:acc_dat|te:polite:garu_andi
            నీకు|pron|నువ్వు|to you (2sg)|నీ|కు|dat.|2sg dat|te:case:acc_dat|te:polite:garu_andi
            నీ|pron|నువ్వు|your (2sg)|నీ|∅|gen. obl.|2sg gen|te:case:oblique|te:polite:garu_andi
            నీతో|pron|నువ్వు|with you (2sg)|నీ|తో|com.|2sg com|te:case:loc_inst|te:polite:garu_andi
            మిమ్మల్ని|pron|మీరు|you (polite/pl. acc.)|మిమ్మల్|ని|acc.|2pl/hon acc|te:polite:garu_andi|te:case:acc_dat
            మీకు|pron|మీరు|to you (polite/pl.)|మీ|కు|dat.|2pl/hon dat|te:polite:garu_andi|te:case:acc_dat
            మీ|pron|మీరు|your (polite/pl.)|మీ|∅|gen. obl.|2pl/hon gen|te:polite:garu_andi|te:case:oblique
            మీతో|pron|మీరు|with you (polite)|మీ|తో|com.|2pl/hon com|te:polite:garu_andi|te:case:loc_inst
            వాడికి|pron|వాడు|to him (informal)|వాడి|కి|dat. (-కి harm.)|3sg.m dat|te:harmony:vowels|te:case:acc_dat
            వాడిని|pron|వాడు|him (informal acc.)|వాడి|ని|acc. (-ని harm.)|3sg.m acc|te:harmony:vowels|te:case:acc_dat
            అతనికి|pron|అతను|to him (polite)|అతని|కి|dat. (-కి harm.)|3sg.m dat|te:harmony:vowels|te:case:acc_dat
            అతన్ని|pron|అతను|him (polite acc.)|అతన్|ని|acc. (-ని harm.)|3sg.m acc|te:harmony:vowels|te:case:acc_dat
            ఆయనకు|pron|ఆయన|to him (honorific)|ఆయన|కు|dat. (-కు harm.)|3sg.hon dat|te:polite:garu_andi|te:harmony:vowels
            ఆమెకు|pron|ఆమె|to her|ఆమె|కు|dat.|3sg.f dat|te:case:acc_dat|te:pron:clusivity
            ఆమెకి|pron|ఆమె|to her (front -కి)|ఆమె|కి|dat. (-కి harm.)|3sg.f dat|te:harmony:vowels|te:case:acc_dat
            ఆమెను|pron|ఆమె|her (acc.)|ఆమె|ను|acc.|3sg.f acc|te:case:acc_dat|te:pron:clusivity
            వారికి|pron|వారు|to them / hon.|వారి|కి|dat. (-కి harm.)|3pl/hon dat|te:harmony:vowels|te:polite:garu_andi
            వాళ్ళకు|pron|వాళ్ళు|to them|వాళ్ళ|కు|dat.|3pl dat|te:case:acc_dat|te:pron:clusivity
            దానికి|pron|అది|to that / it|దాని|కి|dat. (-కి harm.)|3sg.n dat|te:harmony:vowels|te:case:acc_dat
            దాన్ని|pron|అది|that / it (acc.)|దాన్|ని|acc.|3sg.n acc|te:case:acc_dat|te:case:oblique
            దీనికి|pron|ఇది|to this|దీని|కి|dat. (-కి harm.)|3sg.n dat|te:harmony:vowels|te:case:acc_dat
            దీన్ని|pron|ఇది|this (acc.)|దీన్|ని|acc.|3sg.n acc|te:case:acc_dat|te:case:oblique
            తన|pron|తాను|one’s own|తన|∅|refl gen.|refl gen|te:case:oblique|te:pron:clusivity
            ఎవరికి|pron|ఎవరు|to whom?|ఎవరి|కి|dat. (-కి harm.)|q dat|te:harmony:vowels|te:part:question
            """
            )
            .associate { c ->
                c[0] to TeFusedPronSpec(c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9])
            }

    val IRREG_VERBS_TE: Map<String, TeIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            ఉన్నాను|ఉండు|verb|am / exist (1sg)|1sg pres|per=1,num=sg,tense=pres|te:verb:undu_copula
            ఉన్నావు|ఉండు|verb|are (2sg)|2sg pres|per=2,num=sg,tense=pres|te:verb:undu_copula
            ఉన్నాడు|ఉండు|verb|is (3sg.m)|3sg.m pres|per=3,gen=m,tense=pres|te:verb:undu_copula
            ఉంది|ఉండు|verb|is / there is (3sg.f/n)|3sg.f/n pres|per=3,num=sg,tense=pres|te:verb:undu_copula
            ఉన్నది|ఉండు|verb|is / exists (3sg.f/n)|3sg.f/n pres|per=3,num=sg,tense=pres|te:verb:undu_copula
            ఉన్నాము|ఉండు|verb|are (1pl)|1pl pres|per=1,num=pl,tense=pres|te:verb:undu_copula
            ఉన్నారు|ఉండు|verb|are / is (2pl / 3pl / hon)|pl/hon pres|num=pl,polite=miru,tense=pres|te:polite:garu_andi
            ఉన్నాయి|ఉండు|verb|are / exist (3pl.n)|3pl.n pres|per=3,num=pl,gen=n,tense=pres|te:verb:undu_copula
            ఉంటుంది|ఉండు|verb|will be / is (3sg.n)|3sg.n fut/hab|per=3,tense=fut|te:tense:fut_hab
            బాగుంటుంది|బాగుండు|verb|will be very nice!|3sg.n fut/hab|per=3,tense=fut|te:tense:fut_hab
            వస్తే|వచ్చు|verb|if (one) comes|conditional (-తే)|mood=cond|te:form:nonfin
            రా|వచ్చు|verb|come! (2sg)|2sg imp|per=2,mood=imp|te:polite:garu_andi
            రావటం|వచ్చు|verb|coming (verbal noun)|verbal noun|form=ger|te:form:nonfin
            రావడం|వచ్చు|verb|coming (verbal noun)|verbal noun|form=ger|te:form:nonfin
            చూడలేదు|చూడు|verb|did not see|invariant past neg|neg=yes,tense=past|te:verb:neg
            ఇచ్చాను|ఇచ్చు|verb|gave (1sg)|1sg past|per=1,num=sg,tense=past|te:tense:past
            బాగున్నాను|బాగుండు|verb|I’m doing well!|1sg pres|per=1,num=sg,tense=pres|te:polite:chat
            బాగున్నా|బాగుండు|verb|I’m good! (spoken)|spoken 1sg|per=1,register=spoken|te:polite:chat
            బాగున్నారా|బాగుండు|verb|are you well? (+ -ఆ Q)|hon pres + Q|polite=miru,q=yes|te:polite:chat
            బాగుంది|బాగుండు|verb|it’s very good / nice!|3sg.n pres|per=3,tense=pres|te:polite:chat
            లేదు|ఉండు|verb|is not / didn’t / no|neg exist/past|neg=yes|te:verb:neg
            లేరు|ఉండు|verb|are not here (human pl.)|3pl.hum neg|neg=yes,num=pl|te:verb:neg
            లేను|ఉండు|verb|am not here (1sg)|1sg neg|neg=yes,per=1|te:verb:neg
            కాదు|అవు|verb|is NOT / no (identity)|equational neg|neg=yes|te:verb:neg
            అవుతుంది|అవు|verb|becomes / happens (3n)|3sg.n fut/hab|tense=fut|te:tense:fut_hab
            అయింది|అవు|verb|happened / finished (3n)|3sg.n past|tense=past|te:tense:past
            చేస్తున్నాను|చేయు|verb|am doing (1sg)|1sg prog|per=1,num=sg,aspect=prog|te:aspect:prog
            చేస్తున్నా|చేయు|verb|am doing (spoken 1sg)|spoken 1sg prog|per=1,aspect=prog,register=spoken|te:aspect:prog
            చేస్తున్నారు|చేయు|verb|are doing (hon/pl)|pl/hon prog|polite=miru,aspect=prog|te:aspect:prog
            చేశాను|చేయు|verb|did (1sg)|1sg past|per=1,num=sg,tense=past|te:tense:past
            చేశాడు|చేయు|verb|did (3sg.m)|3sg.m past|per=3,gen=m,tense=past|te:tense:past
            చేసింది|చేయు|verb|did (3sg.f/n)|3sg.f/n past|per=3,tense=past|te:tense:past
            చేశారు|చేయు|verb|did (3pl/hon)|pl/hon past|polite=miru,tense=past|te:tense:past
            చేస్తాను|చేయు|verb|will do / do (1sg)|1sg fut/hab|per=1,num=sg,tense=fut|te:tense:fut_hab
            చేస్తారు|చేయు|verb|will do (hon/pl)|pl/hon fut|polite=miru,tense=fut|te:tense:fut_hab
            చేయాలి|చేయు|verb|must / should do|obligation (-ఆలి)|modal=must|te:verb:modal
            చెయ్యాలి|చేయు|verb|must / should do|obligation (-ఆలి)|modal=must|te:verb:modal
            చేయలేదు|చేయు|verb|did not do|invariant past neg|neg=yes,tense=past|te:verb:neg
            చేయను|చేయు|verb|won’t / don’t do (1sg)|1sg non-past neg|neg=yes,per=1|te:verb:neg
            చేయండి|చేయు|verb|please do! (మీరు)|polite imp (-ండి)|polite=miru,mood=imp|te:polite:garu_andi
            వెళ్తున్నాను|వెళ్ళు|verb|am going (1sg)|1sg prog|per=1,aspect=prog|te:aspect:prog
            వెళుతున్నాను|వెళ్ళు|verb|am going (1sg)|1sg prog|per=1,aspect=prog|te:aspect:prog
            వెళ్తున్నారు|వెళ్ళు|verb|are going (hon/pl)|pl/hon prog|polite=miru,aspect=prog|te:aspect:prog
            వెళ్ళాను|వెళ్ళు|verb|went (1sg)|1sg past|per=1,tense=past|te:tense:past
            వెళ్ళాము|వెళ్ళు|verb|went (1pl)|1pl past|per=1,num=pl,tense=past|te:tense:past
            వెళ్ళారు|వెళ్ళు|verb|went (hon/pl)|pl/hon past|polite=miru,tense=past|te:tense:past
            వెళ్తాను|వెళ్ళు|verb|will go (1sg)|1sg fut/hab|per=1,tense=fut|te:tense:fut_hab
            వెళ్దాం|వెళ్ళు|verb|let’s go! (మనం)|1pl.incl hort (-దాం)|per=1,num=pl,mood=hort|te:pron:clusivity
            వెళ్ళాలి|వెళ్ళు|verb|have to go|obligation (-ఆలి)|modal=must|te:verb:modal
            వస్తున్నాను|వచ్చు|verb|am coming (1sg)|1sg prog|per=1,aspect=prog|te:aspect:prog
            వస్తున్నా|వచ్చు|verb|coming! (spoken 1sg)|spoken 1sg prog|per=1,aspect=prog,register=spoken|te:aspect:prog
            వచ్చాను|వచ్చు|verb|came (1sg)|1sg past|per=1,tense=past|te:tense:past
            వచ్చాడు|వచ్చు|verb|came (3sg.m)|3sg.m past|per=3,gen=m,tense=past|te:tense:past
            వచ్చింది|వచ్చు|verb|came (3sg.f/n)|3sg.f/n past|per=3,tense=past|te:tense:past
            వచ్చారు|వచ్చు|verb|came (hon/pl)|pl/hon past|polite=miru,tense=past|te:tense:past
            వస్తాను|వచ్చు|verb|will come (1sg)|1sg fut/hab|per=1,tense=fut|te:tense:fut_hab
            రండి|వచ్చు|verb|welcome! / please come|polite imp (-ండి)|polite=miru,mood=imp|te:polite:garu_andi
            రాలేదు|వచ్చు|verb|did not come|past neg|neg=yes,tense=past|te:verb:neg
            చెప్పండి|చెప్పు|verb|please tell / hello!|polite imp (-ండి)|polite=miru,mood=imp|te:polite:garu_andi
            చెప్పాను|చెప్పు|verb|told / said (1sg)|1sg past|per=1,tense=past|te:tense:past
            కలుద్దాం|కలువు|verb|let’s meet! (మనం)|1pl.incl hort (-దాం)|per=1,num=pl,mood=hort|te:pron:clusivity
            పిలుద్దాం|పిలుచు|verb|let’s call/invite!|1pl.incl hort (-దాం)|per=1,num=pl,mood=hort|te:pron:clusivity
            పెడితే|పెట్టు|verb|if (one) puts|conditional (-తే)|mood=cond|te:form:nonfin
            తాగేడు|తాగు|verb|drank (3sg.m spoken)|3sg.m past|per=3,gen=m,tense=past|te:tense:past
            చూసేరు|చూడు|verb|saw (hon/pl spoken)|pl/hon past|polite=miru,tense=past|te:tense:past
            చదివేరు|చదువు|verb|read (hon/pl spoken)|pl/hon past|polite=miru,tense=past|te:tense:past
            తెలుసు|తెలియు|verb|know / is known (+ dat)|experiencer|tense=pres|te:verb:modal
            తెలియదు|తెలియు|verb|don’t know (+ dat)|neg experiencer|neg=yes|te:verb:neg
            కావాలి|కావాలి|aux|want / need (+ dat)|modal|modal=want|te:verb:modal
            వద్దు|వద్దు|aux|don’t want / don’t!|prohibitive|neg=yes,mood=imp|te:verb:neg
            """
            )
            .associate { c ->
                c[0] to
                    TeIrregVerbSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        V2GrammarPackEngine.parseFeatMap(c[5]),
                        c[6],
                    )
            }

    val CLOSED_TE: Map<String, TeClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            నేను|pron|నేను|I|1sg|te:pron:clusivity
            మనం|pron|మనం|we (inclusive: you & I!)|1pl.incl|te:pron:clusivity
            మేము|pron|మేము|we (exclusive: not you!)|1pl.excl|te:pron:clusivity
            నువ్వు|pron|నువ్వు|you (intimate sg.)|2sg|te:polite:garu_andi
            మీరు|pron|మీరు|you (polite / plural)|2pl/hon|te:polite:garu_andi
            వాడు|pron|వాడు|he (informal)|3sg m infm|te:pron:clusivity
            అతను|pron|అతను|he (neutral/polite)|3sg m|te:pron:clusivity
            ఇతను|pron|ఇతను|he (this man, polite)|3sg m prox|te:pron:clusivity
            రాము|propn|రాము|Ramu|name|te:pos:propn_num
            వెనక్కి|adv|వెనక|back / backwards|place+dat|te:harmony:vowels
            ఇడ్లీ|noun|ఇడ్లీ|idli|food|te:pos:noun
            ఆయన|pron|ఆయన|he (honorific)|3sg m hon|te:polite:garu_andi
            ఆమె|pron|ఆమె|she (polite)|3sg f|te:pron:clusivity
            ఆవిడ|pron|ఆవిడ|she (honorific)|3sg f hon|te:polite:garu_andi
            వారు|pron|వారు|they / he-she (hon.)|3pl/hon|te:polite:garu_andi
            వాళ్ళు|pron|వాళ్ళు|they (human)|3pl|te:pron:clusivity
            అది|pron|అది|that / it / she (infm)|3sg n|te:pron:clusivity
            ఇది|pron|ఇది|this / it|3sg n prox|te:pron:clusivity
            తాను|pron|తాను|oneself|refl|te:pron:clusivity
            ఈ|det|ఈ|this / these|prox det|te:pron:clusivity
            ఆ|det|ఆ|that / those|dist det|te:pron:clusivity
            ఏ|det|ఏ|which?|q det|te:part:question
            ఏమిటి|pron|ఏమిటి|what?|q|te:part:question
            ఏంటి|pron|ఏమిటి|what? (spoken = ఏమిటి)|q spoken|te:polite:chat
            ఎవరు|pron|ఎవరు|who?|q|te:part:question
            ఎక్కడ|adv|ఎక్కడ|where?|q|te:part:question
            ఎప్పుడు|adv|ఎప్పుడు|when?|q|te:part:question
            ఎందుకు|adv|ఎందుకు|why?|q|te:part:question
            ఎలా|adv|ఎలా|how?|q|te:part:question
            ఎంత|det|ఎంత|how much?|q|te:part:question
            అవును|intj|అవును|yes|affirm|te:polite:chat
            సరే|intj|సరే|okay / alright / sure|affirm|te:polite:chat
            ధన్యవాదాలు|noun|ధన్యవాదం|thank you|pl polite|te:polite:chat
            నమస్కారం|intj|నమస్కారం|hello / greetings|polite|te:polite:chat
            పర్వాలేదు|intj|పర్వాలేదు|no problem / it’s okay|reassurance|te:polite:chat
            చాలా|adv|చాలా|very / many / a lot|degree|te:pos:adv
            కొంచెం|adv|కొంచెం|a little / please|softener|te:polite:garu_andi
            దయచేసి|adv|దయచేసి|please / kindly|polite|te:polite:garu_andi
            ఇప్పుడు|adv|ఇప్పుడు|now|temp|te:pos:adv
            ఈరోజు|adv|ఈరోజు|today|temp|te:pos:adv
            నిన్న|adv|నిన్న|yesterday|temp|te:pos:adv
            రేపు|adv|రేపు|tomorrow|temp|te:pos:adv
            ఇక్కడ|adv|ఇక్కడ|here|place|te:pos:adv
            అక్కడ|adv|అక్కడ|there|place|te:pos:adv
            లోపలికి|adv|లోపల|inside / inwards|place+dat|te:case:loc_inst
            బయటకు|adv|బయట|outside / outwards|place+dat|te:case:acc_dat
            ఉదయం|noun|ఉదయం|morning|temp|te:pos:noun
            టేబుల్|noun|టేబుల్|table|loan|te:pos:noun
            హైదరాబాద్|propn|హైదరాబాద్|Hyderabad|city|te:pos:propn_num
            గాని|conj|గాని|but / or / either|coord|te:conj:core
            మరియు|conj|మరియు|and|coord|te:conj:core
            కానీ|conj|కానీ|but|advers|te:conj:core
            లేదా|conj|లేదా|or|coord|te:conj:core
            ఎందుకంటే|conj_sub|ఎందుకంటే|because|reason|te:conj:core
            అని|conj_sub|అని|that (quotative)|quot|te:conj:core
            కోసం|prep|కోసం|for|postp|te:case:loc_inst
            నుండి|prep|నుండి|from|postp|te:case:loc_inst
            నుంచి|prep|నుండి|from (spoken)|postp|te:case:loc_inst
            గురించి|prep|గురించి|about|postp|te:case:loc_inst
            మీద|prep|మీద|on / above|postp|te:case:loc_inst
            కింద|prep|కింద|under / below|postp|te:case:loc_inst
            దగ్గర|prep|దగ్గర|near / with (have)|postp|te:case:loc_inst
            తర్వాత|prep|తర్వాత|after / later|postp/adv|te:case:loc_inst
            ముందు|prep|ముందు|before / in front|postp/adv|te:case:loc_inst
            ఒక|num|ఒక|one / a|card|te:pos:propn_num
            రెండు|num|రెండు|two|card|te:pos:propn_num
            మూడు|num|మూడు|three|card|te:pos:propn_num
            ఇద్దరు|num|ఇద్దరు|two people (human)|hum num|te:pos:propn_num
            ముగ్గురు|num|ముగ్గురు|three people (human)|hum num|te:pos:propn_num
            నలుగురు|num|నలుగురు|four people (human)|hum num|te:pos:propn_num
            మంచి|adj|మంచి|good / nice||te:pos:adj
            కొత్త|adj|కొత్త|new||te:pos:adj
            పెద్ద|adj|పెద్ద|big / elder||te:pos:adj
            చిన్న|adj|చిన్న|small / young||te:pos:adj
            ఇష్టం|noun|ఇష్టం|liking / favorite (+ dat)|experiencer|te:verb:modal
            """
            )
            .associate { c -> c[0] to TeClosedSpec(c[1], c[2], c[3], c[4], c[5]) }

    val IRREG_OBLIQUE_TE: Map<String, TeIrregObliqueSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            ఇంటి|ఇల్లు|noun|house / home
            ఇంట్|ఇల్లు|noun|house / home
            ఇళ్ళ|ఇల్లు|noun|houses
            ఇళ్ళు|ఇల్లు|noun|houses
            మనుషు|మనిషి|noun|person / human
            మనుషుల|మనిషి|noun|people
            ఊరి|ఊరు|noun|town / village
            కంటి|కన్ను|noun|eye
            కళ్ళ|కన్ను|noun|eyes
            నీటి|నీరు|noun|water
            చేతి|చేయి|noun|hand
            """
            )
            .associate { c -> c[0] to TeIrregObliqueSpec(c[1], c[2], c[3]) }

    val CASE_SUFFIXES_TE: List<TeCaseSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            లోనుండి|ablative (‘from inside’)|abl|te:case:loc_inst
            లోకి|allative (‘into’)|dat|te:case:loc_inst
            నుండి|ablative (‘from’)|abl|te:case:loc_inst
            నుంచి|ablative (‘from’, spoken)|abl|te:case:loc_inst
            కోసం|benefactive (‘for’)|ben|te:case:loc_inst
            చేత|instrumental (‘by’)|inst|te:case:loc_inst
            తో|comitative/inst (‘with’)|com|te:case:loc_inst
            లో|locative (‘in’)|loc|te:case:loc_inst
            కి|dative (-కి front harmony)|dat|te:harmony:vowels
            కు|dative (-కు back harmony)|dat|te:case:acc_dat
            ని|accusative (-ని front harm.)|acc|te:harmony:vowels
            ను|accusative (-ను back harm.)|acc|te:case:acc_dat
            """
            )
            .map { c -> TeCaseSuffixRule(c[0], c[1], c[2], c[3]) }

    val VERB_ENDINGS_TE: List<TeVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            ుతున్నాను|1sg pres prog|per=1,num=sg,aspect=prog|te:aspect:prog
            తున్నాను|1sg pres prog|per=1,num=sg,aspect=prog|te:aspect:prog
            ుతున్నావు|2sg pres prog|per=2,num=sg,aspect=prog|te:aspect:prog
            ుతున్నాడు|3sg.m pres prog|per=3,gen=m,aspect=prog|te:aspect:prog
            ుతున్నారు|pl/hon pres prog|polite=miru,num=pl,aspect=prog|te:aspect:prog
            తున్నారు|pl/hon pres prog|polite=miru,num=pl,aspect=prog|te:aspect:prog
            ుతున్నాము|1pl pres prog|per=1,num=pl,aspect=prog|te:aspect:prog
            ుతున్నది|3sg.f/n pres prog|per=3,aspect=prog|te:aspect:prog
            ుతోంది|3sg.f/n pres prog|per=3,aspect=prog|te:aspect:prog
            ుతాను|1sg fut / habitual|per=1,num=sg,tense=fut|te:tense:fut_hab
            తాను|1sg fut / habitual|per=1,num=sg,tense=fut|te:tense:fut_hab
            ుతావు|2sg fut / habitual|per=2,num=sg,tense=fut|te:tense:fut_hab
            ుతాడు|3sg.m fut / hab|per=3,gen=m,tense=fut|te:tense:fut_hab
            ుతుంది|3sg.f/n fut / hab|per=3,tense=fut|te:tense:fut_hab
            ుతాయి|3pl.n fut / hab|per=3,num=pl,tense=fut|te:tense:fut_hab
            తాయి|3pl.n fut / hab|per=3,num=pl,tense=fut|te:tense:fut_hab
            ుతారు|pl/hon fut / hab|polite=miru,num=pl,tense=fut|te:tense:fut_hab
            తారు|pl/hon fut / hab|polite=miru,num=pl,tense=fut|te:tense:fut_hab
            ుతాము|1pl fut / hab|per=1,num=pl,tense=fut|te:tense:fut_hab
            ాను|1sg past (-ఆను)|per=1,num=sg,tense=past|te:tense:past
            ావు|2sg past (-ఆవు)|per=2,num=sg,tense=past|te:tense:past
            ాడు|3sg.m past (-ఆడు)|per=3,gen=m,tense=past|te:tense:past
            ింది|3sg.f/n past (-ఇంది)|per=3,tense=past|te:tense:past
            ారు|pl/hon past (-ఆరు)|polite=miru,num=pl,tense=past|te:tense:past
            ాము|1pl past (-ఆము)|per=1,num=pl,tense=past|te:tense:past
            ేను|1sg past (spoken -ఏను)|per=1,num=sg,tense=past,register=spoken|te:tense:past
            ేవు|2sg past (spoken -ఏవు)|per=2,num=sg,tense=past,register=spoken|te:tense:past
            ేడు|3sg.m past (spoken -ఏడు)|per=3,gen=m,tense=past,register=spoken|te:tense:past
            ేరు|pl/hon past (spoken -ఏరు)|polite=miru,num=pl,tense=past,register=spoken|te:tense:past
            ేము|1pl past (spoken -ఏము)|per=1,num=pl,tense=past,register=spoken|te:tense:past
            కుండా|neg converb (‘without ~ing’)|neg=yes,form=conv|te:verb:neg
            కండి|polite prohib. (‘please don’t’)|neg=yes,polite=miru,mood=imp|te:verb:neg
            లేదు|invariant past neg (-లేదు)|neg=yes,tense=past|te:verb:neg
            ాలి|obligation (‘must’ -ఆలి)|modal=must|te:verb:modal
            దాం|1pl.incl hortative (‘let’s’)|per=1,num=pl,mood=hort|te:pron:clusivity
            ండి|polite imperative (-ండి)|polite=miru,mood=imp|te:polite:garu_andi
            తే|conditional (‘if’ -తే)|mood=cond|te:form:nonfin
            టం|verbal noun (-టం)|form=ger|te:form:nonfin
            డం|verbal noun (-డం)|form=ger|te:form:nonfin
            ి|past converb (-ఇ)|form=conv,tense=past|te:form:nonfin
            """
            )
            .map { c ->
                TeVerbEndingRule(c[0], c[1], V2GrammarPackEngine.parseFeatMap(c[2]), c[3])
            }

    val GARU_RULES_TE: List<TeGaruRule> =
        listOf(
            TeGaruRule("గారికి", "dat", "hon. -గారు + dat. -కి"),
            TeGaruRule("గారిని", "acc", "hon. -గారు + acc. -ని"),
            TeGaruRule("గారితో", "com", "hon. -గారు + -తో"),
            TeGaruRule("గారి", "gen", "hon. -గారు (obl.)"),
            TeGaruRule("గారు", "nom", "honorific title (-గారు)"),
        )

    val OUTER_CLITICS_TE: List<TeCliticRule> =
        listOf(
            TeCliticRule("ా", "ఆ", "yes/no question?", "q_clitic", "te:part:question"),
            TeCliticRule("నా", "ఆ", "yes/no question?", "q_clitic", "te:part:question"),
            TeCliticRule("ే", "ఏ", "emphatic ‘only’", "focus_clitic", "te:part:clitics"),
            TeCliticRule("ో", "ఓ", "or / some (-ఓ)", "clitic", "te:part:clitics"),
        )

    val INFLECTED_TAILS_TE: List<String> =
        listOf(
            "ేరు",
            "ారు",
            "ాను",
            "ావు",
            "ాడు",
            "ింది",
            "ుంది",
            "తో",
            "కి",
            "కు",
            "లో",
            "ని",
            "ను",
        )

    val FALLBACK_CARDS_TE: Map<String, String> =
        mapOf(
            "prep" to "te:case:loc_inst",
            "pron" to "te:pron:clusivity",
            "det" to "te:pron:clusivity",
            "conj" to "te:conj:core",
            "conj_sub" to "te:conj:core",
            "part" to "te:part:clitics",
            "adj" to "te:pos:adj",
            "adv" to "te:pos:adv",
            "intj" to "te:pos:adv",
            "propn" to "te:pos:propn_num",
            "num" to "te:pos:propn_num",
            "aux" to "te:verb:modal",
            "verb" to "te:aspect:prog",
        )

    fun detectConstructionsTe(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for (wi in wordIdxs) {
            val p1 = tokens[wi].primary ?: continue
            val f1 = p1.features
            val m1 = p1.morphemes
            val raw = tokens[wi].raw

            if (!f1["harmony"].isNullOrEmpty()) {
                out +=
                    ClauseBracket(
                        type = "telugu_vowel_harmony",
                        shortLabel = "vowel harmony",
                        label = "Telugu regressive vowel harmony ($raw)",
                        surface = raw,
                        explanation =
                            "Vowel harmony on “$raw” (${p1.lemma}): front -i/-ī selects -కి/-ని and plural -లు harmonizes stem -i → -u.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (
                f1["polite"] == "garu" ||
                    m1.any { it.role == "honorific" || it.role == "polite_clitic" }
            ) {
                out +=
                    ClauseBracket(
                        type = "honorific_garu_andi",
                        shortLabel = "-గారు / -అండీ",
                        label = "Telugu honorific -గారు / -అండీ ($raw)",
                        surface = raw,
                        explanation =
                            "Honorific marker attached to “$raw” conveying respectful Telugu etiquette.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (m1.any { it.role == "case" } && p1.pos != "pron") {
                out +=
                    ClauseBracket(
                        type = "agglutinative_case_postp",
                        shortLabel = "విభక్తి case",
                        label = "Telugu oblique + case suffix ($raw)",
                        surface = raw,
                        explanation = "Case suffix attached to oblique stem of “${p1.lemma}”.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        if ("మనం" in lemsSeen || "మేము" in lemsSeen) {
            val isIncl = "మనం" in lemsSeen
            val which =
                if (isIncl) "మనం (inclusive ‘you & I’)" else "మేము (exclusive ‘we, not you’)"
            out +=
                ClauseBracket(
                    type = "inclusive_exclusive_we",
                    shortLabel = "మనం vs. మేము",
                    label = "Clusivity distinction: $which",
                    surface = if (isIncl) "మనం" else "మేము",
                    explanation =
                        "Telugu distinguishes inclusive మనం from exclusive మేము — here using $which.",
                )
        }
        return out
    }
}
