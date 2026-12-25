package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class KnFusedPronSpec(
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

internal data class KnIrregVerbSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val subpos: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class KnClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class KnCaseSuffixRule(
    val suffix: String,
    val gloss: String,
    val tag: String,
    val cardId: String,
)

internal data class KnCliticRule(
    val matra: String,
    val display: String,
    val gloss: String,
    val role: String,
    val cardId: String,
)

internal data class KnCopSuffixRule(
    val suffix: String,
    val display: String,
    val label: String,
    val outPos: String,
)

internal data class KnPluralSuffixRule(
    val suffix: String,
    val display: String,
    val gloss: String,
)

internal data class KnVerbEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

/**
 * Static Kannada (`kn`, ಕನ್ನಡ + ISO-15919) normalization, romanizer, 7 cases, plurals, tense-PNG
 * verb tables, Bengaluru spoken contractions, and construction detector.
 */
internal object KnGrammarRules {
    const val KN_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · Tatoeba (CC BY 2.0 FR)"

    const val VIRAMA_KN: Char = '\u0ccd'

    val TOKEN_RE_KN =
        Regex(
            """[\u0C80-\u0CFF]++|[0-9೦-೯]++(?:[.,][0-9೦-೯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_KN = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$""")
    val NUM_RE_KN = Regex("""^[0-9೦-೯]++(?:[.,][0-9೦-೯]++)*+$""")
    val KN_CHAR_RE = Regex("""[\u0C80-\u0CFF]""")

    private val INDEP_V: Map<Char, String> =
        mapOf(
            'ಅ' to "a",
            'ಆ' to "ā",
            'ಇ' to "i",
            'ಈ' to "ī",
            'ಉ' to "u",
            'ಊ' to "ū",
            'ಋ' to "ṛ",
            'ಎ' to "e",
            'ಏ' to "ē",
            'ಐ' to "ai",
            'ಒ' to "o",
            'ಓ' to "ō",
            'ಔ' to "au",
        )
    private val MATRA_V: Map<Char, String> =
        mapOf(
            'ಾ' to "ā",
            'ಿ' to "i",
            'ೀ' to "ī",
            'ು' to "u",
            'ೂ' to "ū",
            'ೃ' to "ṛ",
            'ೆ' to "e",
            'ೇ' to "ē",
            'ೈ' to "ai",
            'ೊ' to "o",
            'ೋ' to "ō",
            'ೌ' to "au",
        )
    private val CONS: Map<Char, String> =
        mapOf(
            'ಕ' to "k",
            'ಖ' to "kh",
            'ಗ' to "g",
            'ಘ' to "gh",
            'ಙ' to "ṅ",
            'ಚ' to "c",
            'ಛ' to "ch",
            'ಜ' to "j",
            'ಝ' to "jh",
            'ಞ' to "ñ",
            'ಟ' to "ṭ",
            'ಠ' to "ṭh",
            'ಡ' to "ḍ",
            'ಢ' to "ḍh",
            'ಣ' to "ṇ",
            'ತ' to "t",
            'ಥ' to "th",
            'ದ' to "d",
            'ಧ' to "dh",
            'ನ' to "n",
            'ಪ' to "p",
            'ಫ' to "ph",
            'ಬ' to "b",
            'ಭ' to "bh",
            'ಮ' to "m",
            'ಯ' to "y",
            'ರ' to "r",
            'ಱ' to "ṟ",
            'ಲ' to "l",
            'ಳ' to "ḷ",
            'ೞ' to "ḻ",
            'ವ' to "v",
            'ಶ' to "ś",
            'ಷ' to "ṣ",
            'ಸ' to "s",
            'ಹ' to "h",
        )

    fun translateKannadaDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '೦'..'೯') append(('0'.code + (c.code - '೦'.code)).toChar()) else append(c)
            }
        }

    fun normKn(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFC)
            .replace("\u200d", "")
            .replace("\u200c", "")

    fun foldKn(s: String): String = V2GrammarPackEngine.collapseWhitespace(normKn(s))

    fun romanizeKn(word: String): String {
        val s = normKn(word)
        if (s.isEmpty()) return ""
        val out = StringBuilder(s.length * 2)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cRom = CONS[ch]
            if (cRom != null) {
                i = appendConsonantKn(s, i, n, cRom, out)
            } else {
                appendNonConsonantKn(ch, out)
                i += 1
            }
        }
        return out.toString()
    }

    private fun appendConsonantKn(
        s: String,
        i: Int,
        n: Int,
        cRom: String,
        out: StringBuilder,
    ): Int {
        if (i + 1 < n && s[i + 1] == VIRAMA_KN) {
            out.append(cRom)
            return i + 2
        }
        val mv = if (i + 1 < n) MATRA_V[s[i + 1]] else null
        if (mv != null) {
            out.append(cRom).append(mv)
            return i + 2
        }
        out.append(cRom).append('a')
        return i + 1
    }

    private fun appendNonConsonantKn(ch: Char, out: StringBuilder) {
        val iv = INDEP_V[ch]
        when {
            iv != null -> out.append(iv)
            ch == 'ಂ' -> out.append("ṁ")
            ch == 'ಃ' -> out.append("ḥ")
            ch in '೦'..'೯' -> out.append(('0'.code + (ch.code - '೦'.code)).toChar())
            ch in '0'..'9' -> out.append(ch)
        }
    }

    val FUSED_PRON_KN: Map<String, KnFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ನನ್ನನ್ನು|pron|ನಾನು|me (acc.)|ನನ್ನ|ಅನ್ನು|acc.|1sg acc|kn:case:acc_annu|kn:pron:core
                ನನಗೆ|pron|ನಾನು|to me / I have-know|ನನ|ಗೆ|dat.|1sg dat|kn:case:dat_ge|kn:pron:core
                ನನ್ನ|pron|ನಾನು|my (gen.)|ನನ್|ಅ|gen.|1sg gen|kn:case:gen_loc|kn:pron:core
                ನನ್ನಿಂದ|pron|ನಾನು|by / from me|ನನ್ನ|ಇಂದ|inst/abl|1sg inst|kn:case:inst_inda|kn:pron:core
                ನಾನೇ|pron|ನಾನು|I myself! (emph.)|ನಾನು|ಏ|emph. only|1sg emph|kn:part:clitics|kn:pron:core
                ನಮ್ಮನ್ನು|pron|ನಾವು|us (acc.)|ನಮ್ಮ|ಅನ್ನು|acc.|1pl acc|kn:case:acc_annu|kn:pron:core
                ನಮಗೆ|pron|ನಾವು|to us / we have|ನಮ|ಗೆ|dat.|1pl dat|kn:case:dat_ge|kn:pron:core
                ನಮ್ಮ|pron|ನಾವು|our (gen.)|ನಮ್|ಅ|gen.|1pl gen|kn:case:gen_loc|kn:pron:core
                ನಿನ್ನನ್ನು|pron|ನೀನು|you (2sg acc.)|ನಿನ್ನ|ಅನ್ನು|acc.|2sg acc|kn:case:acc_annu|kn:polite:nivu_ninu
                ನಿನಗೆ|pron|ನೀನು|to you (2sg)|ನಿನ|ಗೆ|dat.|2sg dat|kn:case:dat_ge|kn:polite:nivu_ninu
                ನಿನ್ನ|pron|ನೀನು|your (2sg)|ನಿನ್|ಅ|gen.|2sg gen|kn:case:gen_loc|kn:polite:nivu_ninu
                ನಿಮ್ಮನ್ನು|pron|ನೀವು|you (polite/pl. acc.)|ನಿಮ್ಮ|ಅನ್ನು|acc.|2pl/hon acc|kn:polite:nivu_ninu|kn:case:acc_annu
                ನಿಮಗೆ|pron|ನೀವು|to you (polite/pl.)|ನಿಮ|ಗೆ|dat.|2pl/hon dat|kn:polite:nivu_ninu|kn:case:dat_ge
                ನಿಮ್ಮ|pron|ನೀವು|your (polite/pl.)|ನಿಮ್|ಅ|gen.|2pl/hon gen|kn:polite:nivu_ninu|kn:case:gen_loc
                ಅವನನ್ನು|pron|ಅವನು|him (acc.)|ಅವನ|ಅನ್ನು|acc.|3sg.m acc|kn:case:acc_annu|kn:pron:core
                ಅವನಿಗೆ|pron|ಅವನು|to him|ಅವನಿ|ಗೆ|dat.|3sg.m dat|kn:case:dat_ge|kn:pron:core
                ಅವನ|pron|ಅವನು|his (gen.)|ಅವನ|ಅ|gen.|3sg.m gen|kn:case:gen_loc|kn:pron:core
                ಅವಳನ್ನು|pron|ಅವಳು|her (acc.)|ಅವಳ|ಅನ್ನು|acc.|3sg.f acc|kn:case:acc_annu|kn:pron:core
                ಅವಳಿಗೆ|pron|ಅವಳು|to her|ಅವಳಿ|ಗೆ|dat.|3sg.f dat|kn:case:dat_ge|kn:pron:core
                ಅವಳ|pron|ಅವಳು|her (gen.)|ಅವಳ|ಅ|gen.|3sg.f gen|kn:case:gen_loc|kn:pron:core
                ಅವರನ್ನು|pron|ಅವರು|them / him-her (hon. acc.)|ಅವರ|ಅನ್ನು|acc.|3pl/hon acc|kn:polite:nivu_ninu|kn:case:acc_annu
                ಅವರಿಗೆ|pron|ಅವರು|to them / hon.|ಅವರಿ|ಗೆ|dat.|3pl/hon dat|kn:polite:nivu_ninu|kn:case:dat_ge
                ಅವರ|pron|ಅವರು|their / hon. (gen.)|ಅವರ|ಅ|gen.|3pl/hon gen|kn:polite:nivu_ninu|kn:case:gen_loc
                ಅದನ್ನು|pron|ಅದು|that / it (acc.)|ಅದ|ಅನ್ನು|acc.|3sg.n acc|kn:case:acc_annu|kn:pron:core
                ಅದಕ್ಕೆ|pron|ಅದು|to/for that|ಅದ|ಕ್ಕೆ|dat.|3sg.n dat|kn:case:dat_ge|kn:pron:core
                ಇದನ್ನು|pron|ಇದು|this (acc.)|ಇದ|ಅನ್ನು|acc.|3sg.n acc|kn:case:acc_annu|kn:pron:core
                ಇದಕ್ಕೆ|pron|ಇದು|to/for this|ಇದ|ಕ್ಕೆ|dat.|3sg.n dat|kn:case:dat_ge|kn:pron:core
                ತನ್ನ|pron|ತಾನು|one’s own (gen.)|ತನ್|ಅ|refl gen|refl gen|kn:case:gen_loc|kn:pron:core
                ತನಗೆ|pron|ತಾನು|to oneself|ತನ|ಗೆ|refl dat|refl dat|kn:case:dat_ge|kn:pron:core
                ಯಾರಿಗೆ|pron|ಯಾರು|to whom?|ಯಾರಿ|ಗೆ|dat.|q dat|kn:case:dat_ge|kn:part:question
                ಯಾರನ್ನು|pron|ಯಾರು|whom?|ಯಾರ|ಅನ್ನು|acc.|q acc|kn:case:acc_annu|kn:part:question
                """
            )
            .associate {
                it[0] to
                    KnFusedPronSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        stemDisp = it[4],
                        postpDisp = it[5],
                        postpGloss = it[6],
                        subpos = it[7],
                        card1 = it[8],
                        card2 = it[9],
                    )
            }

    val IRREG_VERBS_KN: Map<String, KnIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ಇದ್ದೇನೆ|ಇರು|verb|am (1sg)|1sg pres|per=1,num=sg,tense=pres|kn:verb:iru_copula
                ಇದ್ದೀಯ|ಇರು|verb|are (2sg ನೀನು)|2sg pres|per=2,num=sg,tense=pres|kn:verb:iru_copula
                ಇದ್ದೀರಿ|ಇರು|verb|are (2pl/hon ನೀವು)|2pl/hon pres|per=2,polite=nivu,tense=pres|kn:polite:nivu_ninu
                ಇದ್ದಾನೆ|ಇರು|verb|is (3sg.m)|3sg.m pres|per=3,gen=m,tense=pres|kn:verb:iru_copula
                ಇದ್ದಾಳೆ|ಇರು|verb|is (3sg.f)|3sg.f pres|per=3,gen=f,tense=pres|kn:verb:iru_copula
                ಇದ್ದಾರೆ|ಇರು|verb|are / is (3pl/hon)|3pl/hon pres|per=3,num=pl,tense=pres|kn:polite:nivu_ninu
                ಇದೆ|ಇರು|verb|is / there is (3sg.n)|3sg.n pres|per=3,gen=n,tense=pres|kn:verb:iru_copula
                ಇವೆ|ಇರು|verb|are (3pl.n)|3pl.n pres|per=3,gen=n,num=pl,tense=pres|kn:verb:iru_copula
                ಇತ್ತು|ಇರು|verb|was (3sg.n)|3sg.n past|per=3,gen=n,tense=past|kn:verb:iru_copula
                ಚೆನ್ನಾಗಿದ್ದೇನೆ|ಚೆನ್ನಾಗಿರು|verb|I’m doing well!|1sg pres|per=1,num=sg,tense=pres|kn:polite:chat
                ಚೆನ್ನಾಗಿದ್ದೀನಿ|ಚೆನ್ನಾಗಿರು|verb|I’m good! (spoken)|spoken 1sg|per=1,register=spoken|kn:register:spoken
                ಚೆನ್ನಾಗಿದ್ದೀರಾ|ಚೆನ್ನಾಗಿರು|verb|are you well? (+ -ಆ Q)|hon pres + Q|polite=nivu,q=yes|kn:polite:chat
                ಚೆನ್ನಾಗಿದೆ|ಚೆನ್ನಾಗಿರು|verb|it’s very nice / good!|3sg.n pres|per=3,gen=n,tense=pres|kn:polite:chat
                ಹೇಗಿದ್ದೀರಿ|ಹೇಗಿರು|verb|how are you? (polite)|hon pres|polite=nivu,q=yes|kn:polite:chat
                ಹೇಗಿದ್ದೀಯ|ಹೇಗಿರು|verb|how are you? (2sg)|2sg pres|per=2,q=yes|kn:polite:nivu_ninu
                ಮಾಡ್ತೀನಿ|ಮಾಡು|verb|do / will do (spoken 1sg)|spoken = ಮಾಡುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
                ಹೋಗ್ತೀನಿ|ಹೋಗು|verb|go / will go (spoken 1sg)|spoken = ಹೋಗುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
                ಬರ್ತೀನಿ|ಬರು|verb|come / coming (spoken 1sg)|spoken = ಬರುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
                ಹೇಳ್ತೀನಿ|ಹೇಳು|verb|tell / will tell (spoken)|spoken = ಹೇಳುತ್ತೇನೆ|per=1,tense=pres,register=spoken|kn:register:spoken
                ಬಂದೆ|ಬರು|verb|came (1sg)|1sg past|per=1,num=sg,tense=past|kn:tense:past
                ಬಂದೆನು|ಬರು|verb|came (1sg lit.)|1sg past|per=1,num=sg,tense=past|kn:tense:past
                ಬಂದನು|ಬರು|verb|came (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
                ಬಂದ|ಬರು|verb|came (3m) / who came|past / rel. ptcp.|tense=past|kn:tense:past
                ಬಂದಳು|ಬರು|verb|came (3sg.f)|3sg.f past|per=3,gen=f,tense=past|kn:tense:past
                ಬಂದರು|ಬರು|verb|came (3pl/hon)|3pl/hon past|per=3,num=pl,tense=past|kn:tense:past
                ಬಂತು|ಬರು|verb|came (3sg.n)|3sg.n past|per=3,gen=n,tense=past|kn:tense:past
                ಬನ್ನಿ|ಬರು|verb|welcome! / please come|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
                ಬಾ|ಬರು|verb|come! (2sg ನೀನು)|2sg imp|per=2,mood=imp|kn:polite:nivu_ninu
                ಬಂದರೆ|ಬರು|verb|if (one) comes|conditional (-ದರೆ)|mood=cond|kn:form:nonfin
                ಬರಲಿಲ್ಲ|ಬರು|verb|did not come|past neg|neg=yes,tense=past|kn:verb:neg
                ಹೋದೆ|ಹೋಗು|verb|went (1sg)|1sg past|per=1,num=sg,tense=past|kn:tense:past
                ಹೋದನು|ಹೋಗು|verb|went (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
                ಹೋದರು|ಹೋಗು|verb|went (3pl/hon)|3pl/hon past|per=3,num=pl,tense=past|kn:tense:past
                ಹೋಗೋಣ|ಹೋಗು|verb|let’s go!|1pl hortative (-ಓಣ)|per=1,num=pl,mood=hort|kn:form:nonfin
                ಹೋಗಿ|ಹೋಗು|verb|please go / having gone|polite imp / conv|polite=nivu|kn:polite:nivu_ninu
                ಕೊಂಡನು|ಕೊಳ್ಳು|verb|bought / took (3sg.m)|3sg.m past|per=3,gen=m,tense=past|kn:tense:past
                ಕೊಡಿ|ಕೊಡು|verb|please give! (ನೀವು)|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
                ಹೇಳಿ|ಹೇಳು|verb|please tell! (ನೀವು)|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
                ಕುಳಿತುಕೊಳ್ಳಿ|ಕುಳಿತುಕೊಳ್ಳು|verb|please sit down!|polite imp (-ಇ)|polite=nivu,mood=imp|kn:polite:nivu_ninu
                ಆಯಿತು|ಆಗು|verb|happened / done / okay!|3sg.n past|gen=n,tense=past|kn:tense:past
                ಆಯ್ತು|ಆಗು|verb|okay / done! (spoken)|spoken 3n past|gen=n,tense=past,register=spoken|kn:register:spoken
                ಆಯ್ತಾ|ಆಗು|verb|happened? / had (meal)?|spoken past + -ಆ Q|q=yes,register=spoken|kn:register:spoken
                ಆಗಿದ್ದ|ಆಗು|verb|had become / was|rel. past|tense=past|kn:tense:past
                ಗೊತ್ತು|ಗೊತ್ತು|verb|know / is known (+ dat)|experiencer|tense=pres|kn:verb:modal
                ಗೊತ್ತಾ|ಗೊತ್ತು|verb|do you know? (+ -ಆ Q)|experiencer + Q|q=yes|kn:part:question
                ಗೊತ್ತಿಲ್ಲ|ಗೊತ್ತು|verb|don’t know (+ dat)|neg experiencer|neg=yes|kn:verb:neg
                ಬೇಕು|ಬೇಕು|aux|want / need / must|modal|modal=need|kn:verb:modal
                ಬೇಡ|ಬೇಡ|aux|don’t want / don’t! (2sg)|neg modal|neg=yes,mood=imp|kn:verb:neg
                ಬೇಡಿ|ಬೇಡ|aux|please don’t! (ನೀವು)|polite prohib (-ಇ)|neg=yes,polite=nivu,mood=imp|kn:verb:neg
                ಸಾಕು|ಸಾಕು|aux|enough!|modal||kn:verb:modal
                ಇಲ್ಲ|ಇಲ್ಲ|part|no / is not / did not|exist/past neg|neg=yes|kn:verb:neg
                ಅಲ್ಲ|ಅಲ್ಲ|part|is NOT (equational neg.)|identity neg|neg=yes|kn:verb:neg
                """
            )
            .associate {
                it[0] to
                    KnIrregVerbSpec(
                        lemma = it[1],
                        pos = it[2],
                        gloss = it[3],
                        subpos = it[4],
                        features = V2GrammarPackEngine.parseFeatMap(it[5]),
                        cardId = it[6],
                    )
            }

    val CLOSED_KN: Map<String, KnClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ನಾನು|pron|ನಾನು|I|1sg|kn:pron:core
                ನಾವು|pron|ನಾವು|we|1pl|kn:pron:core
                ನೀನು|pron|ನೀನು|you (intimate sg.)|2sg|kn:polite:nivu_ninu
                ನೀವು|pron|ನೀವು|you (polite / plural)|2pl/hon|kn:polite:nivu_ninu
                ಅವನು|pron|ಅವನು|he (that man)|3sg m|kn:pron:core
                ಇವನು|pron|ಇವನು|he (this man)|3sg m prox|kn:pron:core
                ಅವಳು|pron|ಅವಳು|she (that woman)|3sg f|kn:pron:core
                ಇವಳು|pron|ಇವಳು|she (this woman)|3sg f prox|kn:pron:core
                ಅವರು|pron|ಅವರು|they / he-she (honorific)|3pl/hon|kn:polite:nivu_ninu
                ಇವರು|pron|ಇವರು|they / he-she (hon. prox)|3pl/hon|kn:polite:nivu_ninu
                ಅದು|pron|ಅದು|that / it (non-human)|3sg n|kn:pron:core
                ಇದು|pron|ಇದು|this / it|3sg n prox|kn:pron:core
                ತಾನು|pron|ತಾನು|oneself|refl|kn:pron:core
                ಎಲ್ಲರು|pron|ಎಲ್ಲರು|everyone|quant hum|kn:plural:galu_aru
                ಎಲ್ಲಾ|det|ಎಲ್ಲಾ|all / every|quant|kn:pos:adj
                ಈ|det|ಈ|this / these|prox det|kn:pron:core
                ಆ|det|ಆ|that / those|dist det|kn:pron:core
                ಯಾವ|det|ಯಾವ|which?|q det|kn:part:question
                ಏನು|pron|ಏನು|what?|q|kn:part:question
                ಯಾರು|pron|ಯಾರು|who?|q|kn:part:question
                ಎಲ್ಲಿ|adv|ಎಲ್ಲಿ|where?|q|kn:part:question
                ಯಾವಾಗ|adv|ಯಾವಾಗ|when?|q|kn:part:question
                ಯಾಕೆ|adv|ಯಾಕೆ|why?|q|kn:part:question
                ಏಕೆ|adv|ಏಕೆ|why? (formal)|q|kn:part:question
                ಹೇಗೆ|adv|ಹೇಗೆ|how?|q|kn:part:question
                ಎಷ್ಟು|det|ಎಷ್ಟು|how much / how many?|q|kn:part:question
                ಹೌದು|intj|ಹೌದು|yes|affirm|kn:polite:chat
                ಸರಿ|intj|ಸರಿ|okay / alright / right|affirm|kn:polite:chat
                ಧನ್ಯವಾದ|noun|ಧನ್ಯವಾದ|thank you|polite|kn:polite:chat
                ಧನ್ಯವಾದಗಳು|noun|ಧನ್ಯವಾದ|thank you very much|pl polite|kn:polite:chat
                ನಮಸ್ಕಾರ|intj|ನಮಸ್ಕಾರ|hello / greetings|polite|kn:polite:chat
                ಪರವಾಗಿಲ್ಲ|intj|ಪರವಾಗಿಲ್ಲ|no problem / it’s fine|reassurance|kn:polite:chat
                ದಯವಿಟ್ಟು|adv|ದಯವಿಟ್ಟು|please / kindly|polite|kn:polite:nivu_ninu
                ತುಂಬಾ|adv|ತುಂಬಾ|very / a lot|degree|kn:pos:adv
                ಸ್ವಲ್ಪ|adv|ಸ್ವಲ್ಪ|a little / please|softener|kn:polite:nivu_ninu
                ಈಗ|adv|ಈಗ|now|temp|kn:pos:adv
                ಇಂದು|adv|ಇಂದು|today|temp|kn:pos:adv
                ಇವತ್ತು|adv|ಇವತ್ತು|today (spoken)|temp|kn:register:spoken
                ನಿನ್ನೆ|adv|ನಿನ್ನೆ|yesterday|temp|kn:pos:adv
                ನಾಳೆ|adv|ನಾಳೆ|tomorrow|temp|kn:pos:adv
                ಇಲ್ಲಿ|adv|ಇಲ್ಲಿ|here|place|kn:pos:adv
                ಅಲ್ಲಿ|adv|ಅಲ್ಲಿ|there|place|kn:pos:adv
                ಹೊರಗೆ|adv|ಹೊರಗೆ|outside|place|kn:pos:adv
                ಒಳಗೆ|adv|ಒಳಗೆ|inside|place|kn:pos:adv
                ಇನ್ನೂ|adv|ಇನ್ನೂ|still / yet / more|temp|kn:pos:adv
                ಇಲ್ಲಿಂದ|adv|ಇಲ್ಲಿ|from here|place+abl|kn:case:inst_inda
                ಆಕೆ|pron|ಆಕೆ|she (polite)|3sg f|kn:pron:core
                ಆಕೆಯ|pron|ಆಕೆ|her (polite gen.)|3sg f gen|kn:case:gen_loc
                ಮೊದಲ|adj|ಮೊದಲು|first|ord|kn:pos:adj
                ಎಂಬುದು|conj_sub|ಎಂಬುದು|that / the fact that|quot nom|kn:conj:core
                ಮತ್ತು|conj|ಮತ್ತು|and|coord|kn:conj:core
                ಆದರೆ|conj|ಆದರೆ|but / however|advers|kn:conj:core
                ಅಥವಾ|conj|ಅಥವಾ|or|coord|kn:conj:core
                ಏಕೆಂದರೆ|conj_sub|ಏಕೆಂದರೆ|because|reason|kn:conj:core
                ಎಂದು|conj_sub|ಎಂದು|that (quotative)|quot|kn:conj:core
                ಅಂತ|conj_sub|ಎಂದು|that (spoken quot.)|spoken quot|kn:register:spoken
                ಮೇಲೆ|prep|ಮೇಲೆ|on / above / after|postp|kn:case:gen_loc
                ಕೆಳಗೆ|prep|ಕೆಳಗೆ|under / below|postp|kn:case:gen_loc
                ಜೊತೆ|prep|ಜೊತೆ|with / together (+ gen)|postp|kn:case:gen_loc
                ಬಗ್ಗೆ|prep|ಬಗ್ಗೆ|about (+ gen)|postp|kn:case:gen_loc
                ನಂತರ|prep|ನಂತರ|after|postp|kn:case:gen_loc
                ಮೊದಲು|prep|ಮೊದಲು|before / first|postp/adv|kn:case:gen_loc
                ಮುಂದೆ|prep|ಮುಂದೆ|in front / ahead|postp|kn:case:gen_loc
                ಹಿಂದೆ|prep|ಹಿಂದೆ|behind / ago|postp|kn:case:gen_loc
                ಹತ್ತಿರ|prep|ಹತ್ತಿರ|near / with (have)|postp|kn:case:gen_loc
                ಒಂದು|num|ಒಂದು|one / a|card|kn:pos:propn_num
                ಎರಡು|num|ಎರಡು|two|card|kn:pos:propn_num
                ಮೂರು|num|ಮೂರು|three|card|kn:pos:propn_num
                ನಾಲ್ಕು|num|ನಾಲ್ಕು|four|card|kn:pos:propn_num
                ಐದು|num|ಐದು|five|card|kn:pos:propn_num
                ಹತ್ತು|num|ಹತ್ತು|ten|card|kn:pos:propn_num
                ಇಬ್ಬರು|num|ಇಬ್ಬರು|two people (human)|hum num|kn:plural:galu_aru
                ಮೂವರು|num|ಮೂವರು|three people (human)|hum num|kn:plural:galu_aru
                ಹೊಸ|adj|ಹೊಸ|new||kn:pos:adj
                ದೊಡ್ಡ|adj|ದೊಡ್ಡ|big / elder||kn:pos:adj
                ಚಿಕ್ಕ|adj|ಚಿಕ್ಕ|small / young||kn:pos:adj
                ಒಳ್ಳೆಯ|adj|ಒಳ್ಳೆಯ|good / fine||kn:pos:adj
                ಹಳೆಯ|adj|ಹಳೆಯ|old||kn:pos:adj
                """
            )
            .associate { it[0] to KnClosedSpec(it[1], it[2], it[3], it[4], it[5]) }

    val CASE_SUFFIXES_KN: List<KnCaseSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ಯಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
                ದಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
                ಿನಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
                ನಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
                ಲ್ಲಿ|locative (-ಅಲ್ಲಿ)|loc|kn:case:gen_loc
                ೇಲಿ|spoken locative (= -ಅಲ್ಲಿ)|loc|kn:register:spoken
                ಯನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
                ವನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
                ನನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
                ನ್ನು|accusative (-ಅನ್ನು)|acc|kn:case:acc_annu
                ಯಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
                ದಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
                ಿನಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
                ನಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
                ಿಂದ|inst / abl (-ಇಂದ)|inst|kn:case:inst_inda
                ಕ್ಕಾಗಿ|benefactive (‘for’)|ben|kn:case:dat_ge
                ಗಾಗಿ|benefactive (‘for’)|ben|kn:case:dat_ge
                ಕ್ಕೆ|dative (-ಕ್ಕೆ)|dat|kn:case:dat_ge
                ನಿಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
                ಿಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
                ಗೆ|dative (-ಗೆ)|dat|kn:case:dat_ge
                ಯು|nominative (-ಉ)|nom|kn:pos:noun
                ವು|nominative (-ವು)|nom|kn:pos:noun
                ಿನ|genitive (-ಅ)|gen|kn:case:gen_loc
                ದ|genitive (-ಅ)|gen|kn:case:gen_loc
                ಯ|genitive (-ಅ)|gen|kn:case:gen_loc
                ನ|genitive (-ಅ)|gen|kn:case:gen_loc
                """
            )
            .map { KnCaseSuffixRule(it[0], it[1], it[2], it[3]) }

    val CLITICS_KN: List<KnCliticRule> =
        listOf(
            KnCliticRule("ಾ", "ಆ", "yes/no question?", "q_clitic", "kn:part:question"),
            KnCliticRule("ೇ", "ಏ", "emphatic ‘only’", "focus_clitic", "kn:part:clitics"),
            KnCliticRule("ೂ", "ಊ", "also / and", "clitic", "kn:part:clitics"),
        )

    val COP_SUFFIXES_KN: List<KnCopSuffixRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ವಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
                ಯಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
                ಾಗಿದೆ|ಆಗಿದೆ|is / has become (-ಆಗಿದೆ)|noun
                ವಾಗಿದ್ದಾರೆ|ಆಗಿದ್ದಾರೆ|are (3pl.hon -ಆಗಿದ್ದಾರೆ)|noun
                ಯಾಗಿದ್ದಾರೆ|ಆಗಿದ್ದಾರೆ|are (3pl.hon -ಆಗಿದ್ದಾರೆ)|noun
                ಾಗಿದ್ದಳು|ಆಗಿದ್ದಳು|was (3sg.f -ಆಗಿದ್ದಳು)|noun
                ಯಾಗಿದ್ದಳು|ಆಗಿದ್ದಳು|was (3sg.f -ಆಗಿದ್ದಳು)|noun
                ಾಗಿದ್ದನು|ಆಗಿದ್ದನು|was (3sg.m -ಆಗಿದ್ದನು)|noun
                ಯಾಗಿದ್ದನು|ಆಗಿದ್ದನು|was (3sg.m -ಆಗಿದ್ದನು)|noun
                ವಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
                ಯಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
                ಾಗಿ|ಆಗಿ|adverbial (-ಆಗಿ)|adv
                ವಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|noun
                ಯಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|noun
                ದಲ್ಲ|ಅಲ್ಲ|is NOT (-ಅಲ್ಲ)|adj
                """
            )
            .map { KnCopSuffixRule(it[0], it[1], it[2], it[3]) }

    val PLURAL_SUFFIXES_KN: List<KnPluralSuffixRule> =
        listOf(
            KnPluralSuffixRule("ಗಳು", "ಗಳು", "plural (-ಗಳು)"),
            KnPluralSuffixRule("ಗಳ", "ಗಳು", "plural (-ಗಳು)"),
            KnPluralSuffixRule("ಂದಿರು", "ಂದಿರು", "kinship plural"),
            KnPluralSuffixRule("ರು", "ಅರು", "human plural (-ಅರು)"),
            KnPluralSuffixRule("ರ", "ಅರು", "human plural (-ಅರು)"),
        )

    val VERB_ENDINGS_KN: List<KnVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ುತ್ತಿದ್ದೇನೆ|1sg pres prog|per=1,num=sg,aspect=prog|kn:aspect:prog_perf
                ುತ್ತಿದ್ದೀರಿ|2pl/hon pres prog|per=2,polite=nivu,aspect=prog|kn:aspect:prog_perf
                ುತ್ತಿದ್ದಾರೆ|3pl/hon pres prog|per=3,num=pl,aspect=prog|kn:aspect:prog_perf
                ುತ್ತಿದ್ದಾನೆ|3sg.m pres prog|per=3,gen=m,aspect=prog|kn:aspect:prog_perf
                ುತ್ತಿದ್ದಾಳೆ|3sg.f pres prog|per=3,gen=f,aspect=prog|kn:aspect:prog_perf
                ಿದ್ದೇನೆ|1sg pres perf|per=1,num=sg,aspect=perf|kn:aspect:prog_perf
                ಿದ್ದಾರೆ|3pl/hon pres perf|per=3,num=pl,aspect=perf|kn:aspect:prog_perf
                ಿದೆ|1sg past / 3n pres perf|tense=past|kn:tense:past
                ್ತೀನಿ|1sg non-past (spoken)|per=1,num=sg,tense=pres,register=spoken|kn:register:spoken
                ್ತೀರಾ|2pl/hon non-past Q (spoken)|per=2,polite=nivu,q=yes,register=spoken|kn:register:spoken
                ್ತಾರೆ|3pl/hon non-past (spoken)|per=3,num=pl,tense=pres,register=spoken|kn:register:spoken
                ುತ್ತೇನೆ|1sg non-past (-ಉತ್ತೇನೆ)|per=1,num=sg,tense=pres|kn:tense:nonpast
                ುತ್ತೇವೆ|1pl non-past (-ಉತ್ತೇವೆ)|per=1,num=pl,tense=pres|kn:tense:nonpast
                ುತ್ತೀಯ|2sg non-past (ನೀನು)|per=2,num=sg,tense=pres|kn:tense:nonpast
                ುತ್ತೀರಿ|2pl/hon non-past (ನೀವು)|per=2,polite=nivu,tense=pres|kn:polite:nivu_ninu
                ುತ್ತಾನೆ|3sg.m non-past|per=3,gen=m,tense=pres|kn:tense:nonpast
                ುತ್ತಾಳೆ|3sg.f non-past|per=3,gen=f,tense=pres|kn:tense:nonpast
                ುತ್ತಾರೆ|3pl/hon non-past|per=3,num=pl,tense=pres|kn:tense:nonpast
                ುತ್ತದೆ|3sg.n non-past|per=3,gen=n,tense=pres|kn:tense:nonpast
                ುತ್ತವೆ|3pl.n non-past|per=3,gen=n,num=pl,tense=pres|kn:tense:nonpast
                ಿದೆನು|1sg past (-ಇದೆನು)|per=1,num=sg,tense=past|kn:tense:past
                ಿದೆವು|1pl past (-ಇದೆವು)|per=1,num=pl,tense=past|kn:tense:past
                ಿದನು|3sg.m past (-ಇದನು)|per=3,gen=m,tense=past|kn:tense:past
                ಿದಳು|3sg.f past (-ಇದಳು)|per=3,gen=f,tense=past|kn:tense:past
                ಿದರು|3pl/hon past (-ಇದರು)|per=3,num=pl,tense=past|kn:tense:past
                ಿತು|3sg.n past (-ಇತು)|per=3,gen=n,tense=past|kn:tense:past
                ುವೆನು|1sg lit. future (-ಉವೆನು)|per=1,num=sg,tense=fut|kn:tense:fut_lit
                ುವೆವು|1pl lit. future (-ಉವೆವು)|per=1,num=pl,tense=fut|kn:tense:fut_lit
                ುವೆ|1sg lit. future (-ಉವೆ)|per=1,num=sg,tense=fut|kn:tense:fut_lit
                ುವರು|3pl/hon lit. future|per=3,num=pl,tense=fut|kn:tense:fut_lit
                ುವುದಕ್ಕೆ|gerund + dative (‘in order to’)|form=ger,case=dat|kn:form:nonfin
                ುವುದಿಲ್ಲ|non-past neg (-ಉವುದಿಲ್ಲ)|neg=yes,tense=pres|kn:verb:neg
                ಲಿಲ್ಲ|past neg (-ಲಿಲ್ಲ)|neg=yes,tense=past|kn:verb:neg
                ಬೇಡಿ|polite prohib. (‘please don’t’)|neg=yes,polite=nivu,mood=imp|kn:verb:neg
                ಬಾರದು|prohibitive (‘must not’)|neg=yes|kn:verb:neg
                ಿದರೆ|conditional (‘if’ -ಇದರೆ)|mood=cond|kn:form:nonfin
                ಿದಾಗ|temporal (‘when’ -ಇದಾಗ)|form=part,tense=past|kn:form:nonfin
                ುವಾಗ|temporal (‘while’ -ಉವಾಗ)|form=part,tense=pres|kn:form:nonfin
                ಿಸಿದನು|3sg.m causative past|per=3,gen=m,tense=past|kn:tense:past
                ಿಸಿದರು|3pl/hon causative past|per=3,num=pl,tense=past|kn:tense:past
                ಿಸುತ್ತದೆ|3sg.n causative non-past|per=3,gen=n,tense=pres|kn:tense:nonpast
                ಿದ|past rel. participle (-ಇದ)|form=part,tense=past|kn:form:nonfin
                ುವ|non-past rel. participle (-ಉವ)|form=part,tense=pres|kn:form:nonfin
                ೋಣ|1pl hortative (‘let’s’ -ಓಣ)|per=1,num=pl,mood=hort|kn:form:nonfin
                ಿರಿ|2pl/hon imp/past (-ಇರಿ)|polite=nivu|kn:polite:nivu_ninu
                ಿ|polite imp (-ಇ) / conv|polite=nivu|kn:polite:nivu_ninu
                """
            )
            .map {
                KnVerbEndingRule(
                    suffix = it[0],
                    label = it[1],
                    features = V2GrammarPackEngine.parseFeatMap(it[2]),
                    cardId = it[3],
                )
            }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): Pair<List<ClauseBracket>, Boolean> {
        val out = mutableListOf<ClauseBracket>()
        var hasSpoken = false
        for (wi in wordIdxs) {
            val raw = tokens[wi].raw
            val p1 = tokens[wi].primary ?: continue
            val f1 = p1.features
            val m1 = p1.morphemes
            if (f1["register"] == "spoken") hasSpoken = true
            if (p1.pos != "pron" && m1.any { it.role == "case" }) {
                out +=
                    ClauseBracket(
                        type = "vibhakti_case_chain",
                        shortLabel = "ವಿಭಕ್ತಿ case",
                        label = "Kannada vibhakti case chain ($raw)",
                        surface = raw,
                        explanation =
                            "Agglutinative Kannada case suffix attached to “${p1.lemma}”.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            val hasPng = !f1["per"].isNullOrEmpty() || m1.any { it.role == "ending" }
            if (p1.pos == "verb" && hasPng) {
                out +=
                    ClauseBracket(
                        type = "tense_png_verb_chain",
                        shortLabel = "tense + PNG",
                        label = "Kannada tense-PNG verb chain ($raw)",
                        surface = raw,
                        explanation =
                            "Verb “${p1.lemma}” inflected for tense/aspect and person-number-gender.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val hasPolite =
            "ನೀವು" in lemsSeen ||
                wordIdxs.any { tokens[it].primary?.features?.get("polite") == "nivu" }
        if (hasPolite) {
            out +=
                ClauseBracket(
                    type = "politeness_nivu",
                    shortLabel = "ನೀವು polite",
                    label = "Respectful ನೀವು / -ಇ register",
                    surface = "ನೀವು",
                    explanation =
                        "Uses polite ನೀವು pronoun tier, respectful ಅವರು, and/or -ಇ/-ಇರಿ polite verb endings.",
                )
        }
        return out to hasSpoken
    }
}
