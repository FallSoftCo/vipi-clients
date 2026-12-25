package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class MrFusedPronSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val stemDisp: String,
    val postpDisp: String,
    val postpGloss: String,
    val subpos: String,
    val gen: String,
    val card1: String,
    val card2: String,
)

internal data class MrIrregVerbSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val subpos: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class MrClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class MrAttachedPostpRule(
    val suffix: String,
    val gloss: String,
    val caseTag: String,
    val cardId: String,
)

internal data class MrIrregObliqueSpec(val lemma: String, val pos: String, val gloss: String)

internal data class MrVerbEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class MrPluralRule(
    val suffix: String,
    val replacement: String,
    val label: String,
    val features: Map<String, String>,
)

/**
 * Static Marathi (`mr`, मराठी Devanagari) normalization, IAST romanization, 3-gender agreement,
 * सामान्यरूप oblique tables, split-ergative & spoken verb tables, and construction detectors.
 */
internal object MrGrammarRules {
    const val MR_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · Tatoeba (CC BY 2.0 FR)"

    const val VIRAMA_MR = '\u094d'
    const val NUKTA_MR = '\u093c'

    val TOKEN_RE_MR =
        Regex(
            """[\u0900-\u0963\u0970-\u097F]++|[0-9०-९]++(?:[.,][0-9०-९]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_MR = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$""")
    val NUM_RE_MR = Regex("""^[0-9०-९]++(?:[.,][0-9०-९]++)*+$""")
    val MR_CHAR_RE = Regex("""[\u0900-\u097F]""")
    private val HOMORG_NASAL_RE_MR =
        Regex("""ङ्(?=[क-घ])|ञ्(?=[च-झ])|ण्(?=[ट-ढ])|न्(?=[त-धस])|म्(?=[प-भ])""")
    private val WS_RE = Regex("""\s+""")

    private val INDEP_V: Map<Char, String> =
        mapOf(
            'अ' to "a",
            'आ' to "ā",
            'इ' to "i",
            'ई' to "ī",
            'उ' to "u",
            'ऊ' to "ū",
            'ऋ' to "ṛ",
            'ए' to "e",
            'ऐ' to "ai",
            'ओ' to "o",
            'औ' to "au",
            'ऑ' to "ô",
            'ऍ' to "ê",
        )
    private val MATRA_V: Map<Char, String> =
        mapOf(
            'ा' to "ā",
            'ि' to "i",
            'ी' to "ī",
            'ु' to "u",
            'ू' to "ū",
            'ृ' to "ṛ",
            'े' to "e",
            'ै' to "ai",
            'ो' to "o",
            'ौ' to "au",
            'ॉ' to "ô",
            'ॅ' to "ê",
        )
    private val CONS: Map<Char, String> =
        mapOf(
            'क' to "k",
            'ख' to "kh",
            'ग' to "g",
            'घ' to "gh",
            'ङ' to "ṅ",
            'च' to "c",
            'छ' to "ch",
            'ज' to "j",
            'झ' to "jh",
            'ञ' to "ñ",
            'ट' to "ṭ",
            'ठ' to "ṭh",
            'ड' to "ḍ",
            'ढ' to "ḍh",
            'ण' to "ṇ",
            'त' to "t",
            'थ' to "th",
            'द' to "d",
            'ध' to "dh",
            'न' to "n",
            'प' to "p",
            'फ' to "ph",
            'ब' to "b",
            'भ' to "bh",
            'म' to "m",
            'य' to "y",
            'र' to "r",
            'ल' to "l",
            'व' to "v",
            'श' to "ś",
            'ष' to "ṣ",
            'स' to "s",
            'ह' to "h",
            'ळ' to "ḷ",
        )

    fun translateDevanagariDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '०'..'९') append(('0'.code + (c.code - '०'.code)).toChar()) else append(c)
            }
        }

    fun normMr(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFC)
            .replace("\u200d", "")
            .replace("\u200c", "")

    fun foldMr(s: String): String {
        val t = HOMORG_NASAL_RE_MR.replace(normMr(s).replace('ँ', 'ं'), "ं")
        return WS_RE.replace(t, " ").trim()
    }

    fun romanizeMr(word: String): String {
        val s = normMr(word)
        if (s.isEmpty()) return ""
        val tokens = tokenizeDevanagariMr(s)
        return renderSchwaDeletedIast(tokens)
    }

    private fun tokenizeDevanagariMr(s: String): List<Pair<String, String>> {
        val tokens = ArrayList<Pair<String, String>>(s.length)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cRom = CONS[ch]
            when {
                cRom != null -> {
                    if (i + 1 < n && s[i + 1] == NUKTA_MR) i += 1
                    when {
                        i + 1 < n && s[i + 1] == VIRAMA_MR -> {
                            tokens += "c_bare" to cRom
                            i += 2
                        }
                        i + 1 < n && s[i + 1] in MATRA_V -> {
                            tokens += "cv" to (cRom + MATRA_V.getValue(s[i + 1]))
                            i += 2
                        }
                        else -> {
                            tokens += "ca" to cRom
                            i += 1
                        }
                    }
                }
                ch in INDEP_V -> {
                    tokens += "v" to INDEP_V.getValue(ch)
                    i += 1
                }
                ch == 'ं' || ch == 'ँ' -> {
                    tokens += "nas" to "ṁ"
                    i += 1
                }
                ch == 'ः' -> {
                    tokens += "vis" to "ḥ"
                    i += 1
                }
                ch in '०'..'९' -> {
                    tokens += "d" to ('0'.code + (ch.code - '०'.code)).toChar().toString()
                    i += 1
                }
                ch in '0'..'9' -> {
                    tokens += "d" to ch.toString()
                    i += 1
                }
                else -> i += 1
            }
        }
        return tokens
    }

    private fun renderSchwaDeletedIast(tokens: List<Pair<String, String>>): String {
        val out = StringBuilder(tokens.size * 2)
        val m = tokens.size
        for ((idx, pair) in tokens.withIndex()) {
            val (k, v) = pair
            if (k != "ca") {
                out.append(v)
                continue
            }
            val isLast = idx == m - 1
            val prevCluster = idx > 0 && tokens[idx - 1].first == "c_bare"
            val deleteMedial =
                idx in 1 until (m - 1) &&
                    tokens[idx - 1].first in VOWEL_ENDED_KINDS &&
                    tokens[idx + 1].first == "cv" &&
                    !prevCluster
            if ((isLast && idx > 0 && !prevCluster) || deleteMedial) {
                out.append(v)
            } else {
                out.append(v).append('a')
            }
        }
        return out.toString()
    }

    private val VOWEL_ENDED_KINDS = setOf("ca", "cv", "v")

    val FUSED_PRON_MR: Map<String, MrFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            मला|pron|मी|to me / I (dat.)|मज|ला|to/dat.|1sg dat||mr:postp:attached|mr:pron:inclusive
            माझा|pron|मी|my (masc. sg.)|माझ|चा|poss. m.sg|1sg poss m|m|mr:gender:three|mr:postp:cha
            माझी|pron|मी|my (fem. sg./N.pl)|माझ|ची|poss. f.|1sg poss f|f|mr:gender:three|mr:postp:cha
            माझे|pron|मी|my (neut. sg./M.pl)|माझ|चे|poss. n.sg/m.pl|1sg poss n|n|mr:gender:three|mr:postp:cha
            माझ्या|pron|मी|my (obl. / fem. pl.)|माझ|च्या|poss. obl|1sg poss obl||mr:case:samanyarup|mr:postp:cha
            माझ्याकडे|pron|मी|with me / I have|माझ्या|कडे|at/have|1sg +कडे||mr:postp:attached|mr:case:samanyarup
            माझ्यासाठी|pron|मी|for me|माझ्या|साठी|for|1sg +साठी||mr:postp:attached|mr:case:samanyarup
            माझ्याशी|pron|मी|with / to me|माझ्या|शी|with|1sg +शी||mr:postp:attached|mr:case:samanyarup
            तुला|pron|तू|to you (intimate)|तुज|ला|to/dat.|2sg dat||mr:postp:attached|mr:polite:tiers
            तुझा|pron|तू|your (tu, m.sg)|तुझ|चा|poss. m.sg|2sg poss m|m|mr:gender:three|mr:postp:cha
            तुझी|pron|तू|your (tu, f.sg)|तुझ|ची|poss. f.|2sg poss f|f|mr:gender:three|mr:postp:cha
            तुझे|pron|तू|your (tu, n.sg/m.pl)|तुझ|चे|poss. n.sg|2sg poss n|n|mr:gender:three|mr:postp:cha
            तुझ्या|pron|तू|your (tu, obl.)|तुझ|च्या|poss. obl|2sg poss obl||mr:case:samanyarup|mr:postp:cha
            तुझ्यासाठी|pron|तू|for you (tu)|तुझ्या|साठी|for|2sg +साठी||mr:postp:attached|mr:polite:tiers
            तुम्हाला|pron|तुम्ही|to you (polite/pl.)|तुम्हा|ला|to/dat.|2pl/hon dat||mr:polite:tiers|mr:postp:attached
            तुमचा|pron|तुम्ही|your (polite, m.sg)|तुम|चा|poss. m.sg|hon poss m|m|mr:polite:tiers|mr:postp:cha
            तुमची|pron|तुम्ही|your (polite, f.sg)|तुम|ची|poss. f.|hon poss f|f|mr:polite:tiers|mr:postp:cha
            तुमचे|pron|तुम्ही|your (polite, n.sg/m.pl)|तुम|चे|poss. n.sg|hon poss n|n|mr:polite:tiers|mr:postp:cha
            तुमच्या|pron|तुम्ही|your (polite, obl.)|तुम|च्या|poss. obl|hon poss obl||mr:polite:tiers|mr:case:samanyarup
            तुमच्यासाठी|pron|तुम्ही|for you (polite)|तुमच्या|साठी|for|hon +साठी||mr:polite:tiers|mr:postp:attached
            तुमच्याशी|pron|तुम्ही|with you (polite)|तुमच्या|शी|with|hon +शी||mr:polite:tiers|mr:postp:attached
            आम्हाला|pron|आम्ही|to us (exclusive)|आम्हा|ला|to/dat.|1pl.excl dat||mr:pron:inclusive|mr:postp:attached
            आमचा|pron|आम्ही|our (excl., m.sg)|आम|चा|poss. m.sg|1pl.excl poss m|m|mr:pron:inclusive|mr:postp:cha
            आमची|pron|आम्ही|our (excl., f.sg)|आम|ची|poss. f.|1pl.excl poss f|f|mr:pron:inclusive|mr:postp:cha
            आमचे|pron|आम्ही|our (excl., n.sg/m.pl)|आम|चे|poss. n.sg|1pl.excl poss n|n|mr:pron:inclusive|mr:postp:cha
            आमच्या|pron|आम्ही|our (excl., obl.)|आम|च्या|poss. obl|1pl.excl obl||mr:pron:inclusive|mr:case:samanyarup
            आपल्याला|pron|आपण|to us (incl.) / to you (hon.)|आपल्या|ला|to/dat.|1pl.incl dat||mr:pron:inclusive|mr:postp:attached
            आपला|pron|आपण|our (incl.) / one’s own (m.)|आपल|चा|poss. m.sg|incl poss m|m|mr:pron:inclusive|mr:gender:three
            आपली|pron|आपण|our (incl.) / one’s own (f.)|आपल|ची|poss. f.|incl poss f|f|mr:pron:inclusive|mr:gender:three
            आपले|pron|आपण|our (incl.) / your (hon., n.)|आपल|चे|poss. n.sg|incl poss n|n|mr:pron:inclusive|mr:gender:three
            आपल्या|pron|आपण|our (incl., obl.)|आपल|च्या|poss. obl|incl obl||mr:pron:inclusive|mr:case:samanyarup
            त्याने|pron|तो|he / it (ergative)|त्या|ने|erg.|3sg.m/n erg|m|mr:case:ergative|mr:case:samanyarup
            तिने|pron|तो|she (ergative)|ति|ने|erg.|3sg.f erg|f|mr:case:ergative|mr:case:samanyarup
            त्यांनी|pron|तो|they / he-she (hon. erg.)|त्यां|नी|pl. erg.|3pl/hon erg||mr:case:ergative|mr:polite:tiers
            त्याला|pron|तो|to him / him|त्या|ला|to/acc|3sg.m dat|m|mr:postp:attached|mr:case:samanyarup
            तिला|pron|तो|to her / her|ति|ला|to/acc|3sg.f dat|f|mr:postp:attached|mr:case:samanyarup
            त्यांना|pron|तो|to them / them (or hon.)|त्यां|ना|pl. dat/acc|3pl dat||mr:postp:attached|mr:case:samanyarup
            त्याचा|pron|तो|his / its (m.sg)|त्या|चा|poss. m.sg|3sg.m poss m|m|mr:postp:cha|mr:gender:three
            त्याची|pron|तो|his / its (f.sg)|त्या|ची|poss. f.|3sg.m poss f|f|mr:postp:cha|mr:gender:three
            त्याचे|pron|तो|his / its (n.sg/m.pl)|त्या|चे|poss. n.sg|3sg.m poss n|n|mr:postp:cha|mr:gender:three
            त्याच्या|pron|तो|his / its (obl.)|त्या|च्या|poss. obl|3sg.m obl||mr:postp:cha|mr:case:samanyarup
            तिचा|pron|तो|her (m.sg)|ति|चा|poss. m.sg|3sg.f poss m|m|mr:postp:cha|mr:gender:three
            तिची|pron|तो|her (f.sg)|ति|ची|poss. f.|3sg.f poss f|f|mr:postp:cha|mr:gender:three
            तिचे|pron|तो|her (n.sg/m.pl)|ति|चे|poss. n.sg|3sg.f poss n|n|mr:postp:cha|mr:gender:three
            तिच्या|pron|तो|her (obl.)|ति|च्या|poss. obl|3sg.f obl||mr:postp:cha|mr:case:samanyarup
            त्यांचा|pron|तो|their (m.sg)|त्यां|चा|poss. m.sg|3pl poss m|m|mr:postp:cha|mr:gender:three
            त्यांची|pron|तो|their (f.sg)|त्यां|ची|poss. f.|3pl poss f|f|mr:postp:cha|mr:gender:three
            त्यांचे|pron|तो|their (n.sg/m.pl)|त्यां|चे|poss. n.sg|3pl poss n|n|mr:postp:cha|mr:gender:three
            त्यांच्या|pron|तो|their (obl.)|त्यां|च्या|poss. obl|3pl obl||mr:postp:cha|mr:case:samanyarup
            ह्याने|pron|हा|this person (erg.)|ह्या|ने|erg.|prox erg||mr:case:ergative|mr:case:samanyarup
            याने|pron|हा|this person (erg.)|या|ने|erg.|prox erg||mr:case:ergative|mr:case:samanyarup
            याला|pron|हा|to this / him|या|ला|to/dat.|prox dat||mr:postp:attached|mr:case:samanyarup
            याचा|pron|हा|of this (m.sg)|या|चा|poss. m.sg|prox poss m|m|mr:postp:cha|mr:gender:three
            याची|pron|हा|of this (f.sg)|या|ची|poss. f.|prox poss f|f|mr:postp:cha|mr:gender:three
            याचे|pron|हा|of this (n.sg)|या|चे|poss. n.sg|prox poss n|n|mr:postp:cha|mr:gender:three
            याच्या|pron|हा|of this (obl.)|या|च्या|poss. obl|prox obl||mr:postp:cha|mr:case:samanyarup
            कोणी|pron|कोण|who (erg.) / someone|कोण|ई|erg.|q/indef erg||mr:case:ergative|mr:part:question
            कुणी|pron|कोण|who (erg.) / someone|कुण|ई|erg.|q/indef erg||mr:case:ergative|mr:part:question
            कोणाला|pron|कोण|to whom? / anyone|कोणा|ला|to/dat.|q dat||mr:postp:attached|mr:part:question
            कुणाला|pron|कोण|to whom? / anyone|कुणा|ला|to/dat.|q dat||mr:postp:attached|mr:part:question
            कोणाचा|pron|कोण|whose? (m.sg)|कोणा|चा|poss. m.sg|q poss m|m|mr:postp:cha|mr:part:question
            """
            )
            .associate { c ->
                c[0] to MrFusedPronSpec(c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10])
            }

    val IRREG_VERBS_MR: Map<String, MrIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            आहे|असणे|aux|am / is|1sg/3sg pres|tense=pres,num=sg|mr:verb:copula_ahe
            आहेस|असणे|aux|are (तू)|2sg pres|per=2,num=sg,tense=pres|mr:verb:copula_ahe
            आहोत|असणे|aux|are (1pl)|1pl pres|per=1,num=pl,tense=pres|mr:verb:copula_ahe
            आहात|असणे|aux|are (तुम्ही)|2pl/hon pres|per=2,num=pl,polite=tumhi,tense=pres|mr:polite:tiers
            आहेत|असणे|aux|are (3pl/hon)|3pl pres|per=3,num=pl,tense=pres|mr:verb:copula_ahe
            नाही|असणे|aux|is not / no|neg pres|neg=yes,tense=pres|mr:verb:neg_nahi
            नाहीस|असणे|aux|are not (तू)|2sg neg pres|per=2,neg=yes,tense=pres|mr:verb:neg_nahi
            नाहीत|असणे|aux|are not (pl.)|3pl neg pres|num=pl,neg=yes,tense=pres|mr:verb:neg_nahi
            होता|असणे|aux|was (masc. sg.)|m.sg past|gen=m,num=sg,tense=past|mr:verb:copula_ahe
            होती|असणे|aux|was (fem. sg.)|f.sg past|gen=f,num=sg,tense=past|mr:verb:copula_ahe
            होते|असणे|aux|was (neut. sg.) / were (m.pl/hon)|n.sg/m.pl past|gen=n,tense=past|mr:verb:copula_ahe
            होत्या|असणे|aux|were (fem. pl.)|f.pl past|gen=f,num=pl,tense=past|mr:verb:copula_ahe
            होतो|असणे|aux|was (1sg.m) / were (1pl)|1 past|per=1,tense=past|mr:verb:copula_ahe
            नव्हता|असणे|aux|was not (masc. sg.)|m.sg neg past|gen=m,neg=yes,tense=past|mr:verb:neg_nahi
            नव्हती|असणे|aux|was not (fem. sg.)|f.sg neg past|gen=f,neg=yes,tense=past|mr:verb:neg_nahi
            नव्हते|असणे|aux|was/were not (n.sg/m.pl)|n.sg/m.pl neg past|gen=n,neg=yes,tense=past|mr:verb:neg_nahi
            नको|नको|aux|don’t! / not wanted|prohibitive sg|neg=yes,mood=imp|mr:verb:neg_nahi
            नका|नको|aux|please don’t! (तुम्ही)|prohibitive hon|neg=yes,mood=imp,polite=tumhi|mr:verb:neg_nahi
            पाहिजे|पाहिजे|aux|want / need / should|modal|modal=need|mr:verb:modal
            हवा|हवे|aux|wanted / needed (m.sg)|modal m.sg|gen=m,modal=want|mr:verb:modal
            हवी|हवे|aux|wanted / needed (f.sg)|modal f.sg|gen=f,modal=want|mr:verb:modal
            हवे|हवे|aux|wanted / needed (n.sg/m.pl)|modal n.sg|gen=n,modal=want|mr:verb:modal
            हवं|हवे|aux|wanted (spoken n.sg)|spoken n.sg|gen=n,modal=want|mr:verb:modal
            केला|करणे|verb|did / made (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|mr:aspect:pfv
            केली|करणे|verb|did / made (f.sg/n.pl)|f.sg pfv|gen=f,aspect=pfv|mr:aspect:pfv
            केले|करणे|verb|did / made (n.sg/m.pl)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            केलं|करणे|verb|did / made (spoken n.sg)|spoken n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            केलेस|करणे|verb|you (तू) did (n.sg + -स!)|n.sg pfv + 2sg -स|gen=n,per=2,aspect=pfv|mr:case:ergative
            करा|करणे|verb|please do! (तुम्ही)|hon imp|mood=imp,polite=tumhi|mr:polite:tiers
            करू|करणे|verb|do (neg/hortative stem)|inf/hort|form=stem|mr:mood:optative
            करतोय|करणे|verb|am/is doing (m. spoken)|m.sg prog spoken|gen=m,aspect=prog,register=spoken|mr:aspect:prog
            करतेय|करणे|verb|am/is doing (f. spoken)|f.sg prog spoken|gen=f,aspect=prog,register=spoken|mr:aspect:prog
            गेला|जाणे|verb|went (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|mr:aspect:pfv
            गेली|जाणे|verb|went (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|mr:aspect:pfv
            गेले|जाणे|verb|went (n.sg / m.pl / hon)|n.sg/hon pfv|aspect=pfv|mr:aspect:pfv
            गेलो|जाणे|verb|went (1sg.m / 1pl)|1 pfv|per=1,aspect=pfv|mr:aspect:pfv
            जाऊया|जाणे|verb|let’s go! (आपण)|1pl.incl hort|mood=hort,per=1|mr:mood:optative
            आला|येणे|verb|came (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|mr:aspect:pfv
            आली|येणे|verb|came (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|mr:aspect:pfv
            आले|येणे|verb|came (n.sg / m.pl / hon)|n.sg/hon pfv|aspect=pfv|mr:aspect:pfv
            आलो|येणे|verb|came (1sg.m / 1pl)|1 pfv|per=1,aspect=pfv|mr:aspect:pfv
            या|येणे|verb|please come! (तुम्ही)|hon imp|mood=imp,polite=tumhi|mr:polite:tiers
            येतोय|येणे|verb|am/is coming (m. spoken)|m.sg prog spoken|gen=m,aspect=prog,register=spoken|mr:aspect:prog
            येतेय|येणे|verb|am/is coming (f. spoken)|f.sg prog spoken|gen=f,aspect=prog,register=spoken|mr:aspect:prog
            येत|येणे|verb|coming|impf ptcp|aspect=prog|mr:aspect:prog
            होत|होणे|verb|happening / becoming|impf ptcp|aspect=prog|mr:aspect:prog
            झाला|होणे|verb|became / happened (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|mr:aspect:pfv
            झाली|होणे|verb|became / happened (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|mr:aspect:pfv
            झाले|होणे|verb|became / happened (n.sg/pl)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            झालं|होणे|verb|happened / done (spoken n.)|spoken n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            झालंय|होणे|verb|has happened (spoken n.)|spoken perf|gen=n,aspect=perf,register=spoken|mr:aspect:prog
            चाललंय|चालणे|verb|is going on (spoken n.)|চালले+आहे|gen=n,aspect=prog,register=spoken|mr:aspect:prog
            दिला|देणे|verb|gave (m.sg)|m.sg pfv|gen=m,aspect=pfv|mr:aspect:pfv
            दिली|देणे|verb|gave (f.sg)|f.sg pfv|gen=f,aspect=pfv|mr:aspect:pfv
            दिले|देणे|verb|gave (n.sg/m.pl)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            द्या|देणे|verb|please give! (तुम्ही)|hon imp|mood=imp,polite=tumhi|mr:polite:tiers
            घेतला|घेणे|verb|took (m.sg)|m.sg pfv|gen=m,aspect=pfv|mr:aspect:pfv
            घेतली|घेणे|verb|took (f.sg)|f.sg pfv|gen=f,aspect=pfv|mr:aspect:pfv
            घेतले|घेणे|verb|took (n.sg/m.pl)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            घ्या|घेणे|verb|please take! (तुम्ही)|hon imp|mood=imp,polite=tumhi|mr:polite:tiers
            सांगितले|सांगणे|verb|told / said (n.sg)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            सांगा|सांगणे|verb|please tell! (तुम्ही)|hon imp|mood=imp,polite=tumhi|mr:polite:tiers
            म्हणाला|म्हणणे|verb|said (m.sg)|m.sg pfv|gen=m,aspect=pfv|mr:aspect:pfv
            म्हणाली|म्हणणे|verb|said (f.sg)|f.sg pfv|gen=f,aspect=pfv|mr:aspect:pfv
            खाल्ला|खाणे|verb|ate (m.sg)|m.sg pfv|gen=m,aspect=pfv|mr:aspect:pfv
            खाल्लास|खाणे|verb|you (तू) ate (m.sg + -स)|m.sg pfv + 2sg|gen=m,per=2,aspect=pfv|mr:case:ergative
            पाहिले|पाहणे|verb|saw (n.sg/m.pl)|n.sg pfv|gen=n,aspect=pfv|mr:aspect:pfv
            भेटूया|भेटणे|verb|let’s meet! (आपण)|1pl.incl hort|mood=hort,per=1|mr:mood:optative
            येईन|येणे|verb|will come (1sg)|1sg fut|per=1,num=sg,tense=fut|mr:tense:fut
            येईल|येणे|verb|will come (3sg)|3sg fut|per=3,num=sg,tense=fut|mr:tense:fut
            यावे|येणे|verb|should / may come (n./hon)|optative|mood=subj|mr:mood:optative
            जाईन|जाणे|verb|will go (1sg)|1sg fut|per=1,num=sg,tense=fut|mr:tense:fut
            जाऊन|जाणे|verb|having gone|conj. ptcp.|form=conv|mr:form:nonfin
            घेऊन|घेणे|verb|having taken / with|conj. ptcp.|form=conv|mr:form:nonfin
            येऊन|येणे|verb|having come|conj. ptcp.|form=conv|mr:form:nonfin
            देऊन|देणे|verb|having given|conj. ptcp.|form=conv|mr:form:nonfin
            करीत|करणे|verb|doing|impf ptcp|aspect=prog|mr:aspect:prog
            """
            )
            .associate { c ->
                c[0] to
                    MrIrregVerbSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        V2GrammarPackEngine.parseFeatMap(c[5]),
                        c[6],
                    )
            }

    val CLOSED_MR: Map<String, MrClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            मी|pron|मी|I|1sg|mr:pron:inclusive
            तू|pron|तू|you (intimate)|2sg tu|mr:polite:tiers
            तुम्ही|pron|तुम्ही|you (polite / plural)|2pl/hon|mr:polite:tiers
            आपण|pron|आपण|we (inclusive!) · you (formal)|1pl.incl / hon|mr:pron:inclusive
            आम्ही|pron|आम्ही|we (exclusive — not you)|1pl.excl|mr:pron:inclusive
            तो|pron|तो|he / that (masc. sg.)|3sg m|mr:gender:three
            ती|pron|तो|she (f.sg) / those (n.pl)|3sg f / n.pl|mr:gender:three
            ते|pron|तो|it (n.sg) / they (m.pl/hon)|3sg n / m.pl|mr:gender:three
            त्या|pron|तो|they (f.pl) / that (obl.)|3pl f / obl|mr:case:samanyarup
            हा|det|हा|this (masc. sg.)|prox m.sg|mr:gender:three
            ही|det|हा|this (fem. sg.) / these (n.pl)|prox f.sg|mr:gender:three
            हे|det|हा|this (neut. sg.) / these (m.pl)|prox n.sg|mr:gender:three
            ह्या|det|हा|these (f.pl) / this (obl.)|prox obl|mr:case:samanyarup
            या|det|हा|this (obl.) / these|prox obl|mr:case:samanyarup
            तरी|part|तरी|still / even so / at least|concessive|mr:part:focus
            आणखी|adv|आणखी|more / further|quant|mr:pos:adv
            कशाला|adv|कशाला|why / what for?|q dat|mr:part:question
            इतक्यात|adv|इतक्यात|just now / meanwhile|temp|mr:pos:adv
            सहन|noun|सहन|endurance / tolerating||mr:pos:noun
            स्वतः|pron|स्वतः|oneself|refl|mr:pron:inclusive
            काय|pron|काय|what?|q|mr:part:question
            कोण|pron|कोण|who?|q|mr:part:question
            कुठे|adv|कुठे|where?|q|mr:part:question
            कधी|adv|कधी|when?|q|mr:part:question
            कसा|adj|कसा|how? (masc. sg.)|q m.sg|mr:gender:three
            कशी|adj|कसा|how? (fem. sg.)|q f.sg|mr:gender:three
            कसे|adj|कसा|how? (neut. / polite pl.)|q n.sg/hon|mr:polite:tiers
            का|part|का|yes/no Q? (final) · why?|q|mr:part:question
            काही|det|काही|some / any|indef|mr:pron:inclusive
            सर्व|det|सर्व|all / every|quant|mr:pos:adj
            सगळे|pron|सगळा|everyone / all|quant|mr:pos:adj
            हो|intj|हो|yes|affirm|mr:polite:chat
            होय|intj|होय|yes (emphatic/formal)|affirm|mr:polite:chat
            बरं|intj|बरे|okay / alright / fine (n.)|chat n.sg|mr:polite:chat
            बरे|adj|बरे|good / alright (n.)|n.sg|mr:polite:chat
            छान|adj|छान|nice / lovely / great|invar|mr:pos:adj
            चांगला|adj|चांगला|good (masc. sg.)|m.sg|mr:gender:three
            चांगली|adj|चांगला|good (fem. sg.)|f.sg|mr:gender:three
            चांगले|adj|चांगला|good (neut. sg. / m.pl)|n.sg/m.pl|mr:gender:three
            चांगल्या|adj|चांगला|good (obl. / fem. pl.)|obl/f.pl|mr:case:samanyarup
            मोठा|adj|मोठा|big / elder (masc. sg.)|m.sg|mr:gender:three
            मोठी|adj|मोठा|big / elder (fem. sg.)|f.sg|mr:gender:three
            मोठे|adj|मोठा|big (neut. sg. / m.pl)|n.sg/m.pl|mr:gender:three
            मोठ्या|adj|मोठा|big (obl. / f.pl)|obl|mr:case:samanyarup
            नवीन|adj|नवीन|new|invar|mr:pos:adj
            थोडा|adj|थोडा|a little (m.sg)|m.sg|mr:gender:three
            थोडी|adj|थोडा|a little (f.sg)|f.sg|mr:gender:three
            थोडे|adj|थोडा|a little (n.sg/m.pl)|n.sg|mr:gender:three
            आणि|conj|आणि|and|coord|mr:conj:core
            व|conj|व|and|coord|mr:conj:core
            पण|conj|पण|but / also|advers|mr:conj:core
            परंतु|conj|परंतु|but / however|advers|mr:conj:core
            किंवा|conj|किंवा|or|coord|mr:conj:core
            की|conj_sub|की|that / or?|comp|mr:conj:core
            कारण|conj_sub|कारण|because|reason|mr:conj:core
            जर|conj_sub|जर|if|cond|mr:conj:core
            तर|part|तर|then / as for (topic)|topic/correl|mr:part:focus
            म्हणून|conj|म्हणून|therefore / so|result|mr:conj:core
            सुद्धा|part|सुद्धा|also / even|focus|mr:part:focus
            चा|prep|चा|of / ’s (masc. sg.)|poss m.sg|mr:postp:cha
            ची|prep|चा|of / ’s (fem. sg./n.pl)|poss f.sg|mr:postp:cha
            चे|prep|चा|of / ’s (neut. sg./m.pl)|poss n.sg|mr:postp:cha
            च्या|prep|चा|of / ’s (obl. / fem. pl.)|poss obl|mr:postp:cha
            साठी|prep|साठी|for|postp|mr:postp:attached
            वर|prep|वर|on / above|postp|mr:postp:attached
            मध्ये|prep|मध्ये|in / inside|postp|mr:postp:attached
            बरोबर|prep|बरोबर|with / right|postp/adj|mr:postp:attached
            सोबत|prep|सोबत|with / together|postp|mr:postp:attached
            कडे|prep|कडे|towards / with (have)|postp|mr:postp:attached
            आता|adv|आता|now|temp|mr:pos:adv
            आज|adv|आज|today|temp|mr:pos:adv
            उद्या|adv|उद्या|tomorrow|temp|mr:pos:adv
            काल|adv|काल|yesterday|temp|mr:pos:adv
            इथे|adv|इथे|here|place|mr:pos:adv
            तिथे|adv|तिथे|there|place|mr:pos:adv
            खूप|adv|खूप|very / a lot|degree|mr:pos:adv
            लवकर|adv|लवकर|quickly / soon / early|manner|mr:pos:adv
            पुन्हा|adv|पुन्हा|again|temp|mr:pos:adv
            कृपया|adv|कृपया|please / kindly|formal|mr:polite:tiers
            धन्यवाद|intj|धन्यवाद|thank you|polite|mr:polite:chat
            हरकत|noun|हरकत|objection / problem (f.)|f|mr:pos:noun
            माहीत|adj|माहीत|known|experiencer|mr:verb:modal
            एक|num|एक|one / a||mr:pos:propn_num
            दोन|num|दोन|two||mr:pos:propn_num
            तीन|num|तीन|three||mr:pos:propn_num
            चार|num|चार|four||mr:pos:propn_num
            पाच|num|पाच|five||mr:pos:propn_num
            दहा|num|दहा|ten||mr:pos:propn_num
            हजार|num|हजार|thousand||mr:pos:propn_num
            येथे|adv|येथे|here|place|mr:pos:adv
            तेथे|adv|तेथे|there|place|mr:pos:adv
            जरा|adv|जरा|a little / slightly|degree|mr:pos:adv
            """
            )
            .associate { c -> c[0] to MrClosedSpec(c[1], c[2], c[3], c[4], c[5]) }

    val ATTACHED_POSTP_MR: List<MrAttachedPostpRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            च्यासाठी|for (gen+साठी)|ben|mr:postp:attached
            च्याबरोबर|with (gen+बरोबर)|com|mr:postp:attached
            च्यामध्ये|inside|loc|mr:postp:attached
            च्याकडे|at / with|loc|mr:postp:attached
            च्यावर|on|loc|mr:postp:attached
            बरोबर|with|com|mr:postp:attached
            पर्यंत|until / up to|term|mr:postp:attached
            शिवाय|without / except|priv|mr:postp:attached
            बद्दल|about|topic|mr:postp:attached
            विषयी|about|topic|mr:postp:attached
            मध्ये|in / inside|loc|mr:postp:attached
            साठी|for|ben|mr:postp:attached
            सोबत|with|com|mr:postp:attached
            कडून|from / by|abl|mr:postp:attached
            वरून|from on / via|abl|mr:postp:attached
            खाली|under|loc|mr:postp:attached
            जवळ|near / with|loc|mr:postp:attached
            पुढे|in front / ahead|loc|mr:postp:attached
            मागे|behind / after|loc|mr:postp:attached
            मुळे|because of|caus|mr:postp:attached
            तून|from inside|abl|mr:postp:attached
            हून|from / than|abl|mr:postp:attached
            कडे|towards / have|loc|mr:postp:attached
            वर|on / at|loc|mr:postp:attached
            च्या|of (obl./f.pl)|gen|mr:postp:cha
            चा|of (m.sg)|gen|mr:postp:cha
            ची|of (f.sg/n.pl)|gen|mr:postp:cha
            चे|of (n.sg/m.pl)|gen|mr:postp:cha
            नी|by / erg. (pl.)|erg|mr:case:ergative
            ने|by / erg. (sg.)|erg|mr:case:ergative
            ना|to (pl. dat/acc)|dat|mr:postp:attached
            ला|to / DO (dat/acc)|dat|mr:postp:attached
            शी|with / to|soc|mr:postp:attached
            त|in / at (loc.)|loc|mr:postp:attached
            """
            )
            .map { c -> MrAttachedPostpRule(c[0], c[1], c[2], c[3]) }

    val IRREG_OBLIQUE_MR: Map<String, MrIrregObliqueSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            मुला|मुलगा|noun|boy / son
            मुलां|मुलगा|noun|boys / children
            मुली|मुलगी|noun|girl / daughter
            मुलीं|मुलगी|noun|girls / daughters
            माणसा|माणूस|noun|person / man
            माणसां|माणूस|noun|people
            पुण्या|पुणे|propn|Pune
            पाण्या|पाणी|noun|water
            लोकां|लोक|noun|people
            घरा|घर|noun|house / home
            घरी|घर|noun|at home (old loc.)
            """
            )
            .associate { c -> c[0] to MrIrregObliqueSpec(c[1], c[2], c[3]) }

    val VERB_ENDINGS_MR: List<MrVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            तोय|m.sg prog (spoken = -त आहे)|gen=m,aspect=prog,register=spoken|mr:aspect:prog
            तेय|f.sg prog (spoken = -त आहे)|gen=f,aspect=prog,register=spoken|mr:aspect:prog
            लंय|n.sg perf (spoken = -ले आहे)|gen=n,aspect=perf,register=spoken|mr:aspect:prog
            लाय|m.sg perf (spoken = -ला आहे)|gen=m,aspect=perf,register=spoken|mr:aspect:prog
            लीय|f.sg perf (spoken = -ली आहे)|gen=f,aspect=perf,register=spoken|mr:aspect:prog
            लास|m.sg pfv + 2sg -स (तू)|gen=m,per=2,aspect=pfv|mr:case:ergative
            लीस|f.sg pfv + 2sg -स (तू)|gen=f,per=2,aspect=pfv|mr:case:ergative
            लेस|n.sg pfv + 2sg -स (तू)|gen=n,per=2,aspect=pfv|mr:case:ergative
            ऊया|1pl.incl hortative (‘let’s!’)|per=1,num=pl,mood=hort|mr:mood:optative
            ूया|1pl.incl hortative (‘let’s!’)|per=1,num=pl,mood=hort|mr:mood:optative
            ऊन|conjunctive ptcp. (‘having ~ed’)|form=conv|mr:form:nonfin
            ून|conjunctive ptcp. (‘having ~ed’)|form=conv|mr:form:nonfin
            णार|prospective (‘going to’)|tense=fut,aspect=prosp|mr:tense:fut
            ायचा|m.sg prosp/oblig (-आयचा)|gen=m,modal=should|mr:mood:optative
            ायची|f. prosp/oblig (-आयची)|gen=f,modal=should|mr:mood:optative
            ायचे|n.sg prosp/oblig (-आयचे)|gen=n,modal=should|mr:mood:optative
            ावा|m.sg optative (‘should/may’)|gen=m,mood=subj|mr:mood:optative
            ावी|f.sg optative (‘should/may’)|gen=f,mood=subj|mr:mood:optative
            ावे|n.sg/hon optative (‘should/may’)|gen=n,mood=subj|mr:mood:optative
            शील|2sg future (तू)|per=2,num=sg,tense=fut|mr:tense:fut
            तील|3pl future|per=3,num=pl,tense=fut|mr:tense:fut
            ईन|1sg future|per=1,num=sg,tense=fut|mr:tense:fut
            ीन|1sg future|per=1,num=sg,tense=fut|mr:tense:fut
            ईल|3sg future|per=3,num=sg,tense=fut|mr:tense:fut
            ील|3sg future|per=3,num=sg,tense=fut|mr:tense:fut
            ेल|3sg future|per=3,num=sg,tense=fut|mr:tense:fut
            तात|3pl / hon present|num=pl,tense=pres|mr:aspect:hab
            तोस|2sg.m present (तू)|per=2,gen=m,tense=pres|mr:aspect:hab
            तेस|2sg.f present (तू)|per=2,gen=f,tense=pres|mr:aspect:hab
            तो|m.sg / 1pl present|gen=m,tense=pres|mr:aspect:hab
            ते|f.sg / n.sg present|gen=f,tense=pres|mr:aspect:hab
            ल्या|f.pl perfective|gen=f,num=pl,aspect=pfv|mr:aspect:pfv
            ला|m.sg perfective|gen=m,num=sg,aspect=pfv|mr:aspect:pfv
            ली|f.sg / n.pl perfective|gen=f,aspect=pfv|mr:aspect:pfv
            ले|n.sg / m.pl / hon perfective|gen=n,aspect=pfv|mr:aspect:pfv
            लं|n.sg perfective (spoken)|gen=n,aspect=pfv,register=spoken|mr:aspect:pfv
            लो|1st perfective|per=1,aspect=pfv|mr:aspect:pfv
            त|imperfective ptcp. (-त)|aspect=prog|mr:aspect:prog
            ा|polite imp. (तुम्ही)|mood=imp,polite=tumhi|mr:polite:tiers
            ू|neg/hortative stem (-ऊ)|form=stem|mr:verb:neg_nahi
            """
            )
            .map { c ->
                MrVerbEndingRule(c[0], c[1], V2GrammarPackEngine.parseFeatMap(c[2]), c[3])
            }

    val FOCUS_CLITICS_MR: List<Pair<String, String>> =
        listOf("सुद्धा" to "also / even", "च" to "only / exact (emph.)", "ही" to "also / too")

    val PLURAL_RULES_MR: List<MrPluralRule> =
        listOf(
            MrPluralRule("े", "", "neut. pl.", mapOf("gen" to "n", "num" to "pl")),
            MrPluralRule("े", "ा", "masc. pl.", mapOf("gen" to "m", "num" to "pl")),
            MrPluralRule("ी", "े", "neut. pl. (-णे→-णी)", mapOf("gen" to "n", "num" to "pl")),
            MrPluralRule("ी", "ा", "fem. sg.", mapOf("gen" to "f", "num" to "sg")),
        )

    val FALLBACK_CARDS_MR: Map<String, String> =
        mapOf(
            "pron" to "mr:pron:inclusive",
            "det" to "mr:pron:inclusive",
            "conj" to "mr:conj:core",
            "conj_sub" to "mr:conj:core",
            "part" to "mr:part:focus",
            "adj" to "mr:pos:adj",
            "adv" to "mr:pos:adv",
            "intj" to "mr:pos:adv",
            "propn" to "mr:pos:propn_num",
            "num" to "mr:pos:propn_num",
            "aux" to "mr:verb:copula_ahe",
        )

    fun detectConstructionsMr(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var ergWi = -1
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary ?: continue
            val f1 = p1.features
            val raw = tokens[wi].raw

            if (f1["obl"] == "samanyarup" || p1.morphemes.any { it.role == "oblique_stem" }) {
                out +=
                    ClauseBracket(
                        type = "samanyarup_postposition",
                        shortLabel = "सामान्यरूप + postp",
                        label = "Oblique सामान्यरूप + attached postposition ($raw)",
                        surface = raw,
                        explanation =
                            "Noun “${p1.lemma}” shifts into सामान्यरूप oblique stem before its attached Marathi postposition.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (f1["case"] == "erg") ergWi = wi
            ergWi = appendErgativeAndVerbConstructionsMr(tokens, wordIdxs, k, wi, p1, ergWi, out)
        }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        if ("आपण" in lemsSeen || "आम्ही" in lemsSeen) {
            val isIncl = "आपण" in lemsSeen
            val which =
                if (isIncl) "आपण (inclusive ‘you & I’ / formal)"
                else "आम्ही (exclusive ‘we, not you’)"
            out +=
                ClauseBracket(
                    type = "inclusive_exclusive_we",
                    shortLabel = "आपण vs. आम्ही",
                    label = "Clusivity distinction: $which",
                    surface = if (isIncl) "आपण" else "आम्ही",
                    explanation =
                        "Marathi contrasts inclusive आपण against exclusive आम्ही — here using $which.",
                )
        }
        return out
    }

    private fun appendErgativeAndVerbConstructionsMr(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        k: Int,
        wi: Int,
        p1: UniversalEntry,
        ergWiIn: Int,
        out: MutableList<ClauseBracket>,
    ): Int {
        var ergWi = ergWiIn
        val f1 = p1.features
        val raw = tokens[wi].raw
        if (f1["aspect"] == "pfv" && p1.pos == "verb") {
            if (ergWi in 0 until wi) {
                val ergRaw = tokens[ergWi].raw
                out +=
                    ClauseBracket(
                        type = "split_ergative_ne",
                        shortLabel = "-ने/-नी erg.",
                        label = "3rd-person ergative -ने/-नी object agreement ($ergRaw … $raw)",
                        surface = "$ergRaw … $raw",
                        explanation =
                            "3rd-person ergative “$ergRaw” makes perfective “$raw” agree in M/F/N gender with the direct object.",
                        startIdx = ergWi,
                        endIdx = wi,
                    )
                ergWi = -1
            } else if (f1["per"] == "2") {
                out +=
                    ClauseBracket(
                        type = "split_ergative_2sg_s",
                        shortLabel = "तू + obj-verb-स",
                        label = "Marathi split-ergative 2sg -स ($raw)",
                        surface = raw,
                        explanation =
                            "In Marathi split-ergativity, तू takes NO -ने AND stamps 2sg -स onto the object-agreeing past verb “$raw”!",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
        }
        if (f1["register"] == "spoken" && (f1["aspect"] == "prog" || f1["aspect"] == "perf")) {
            out +=
                ClauseBracket(
                    type = "spoken_contracted_ahe",
                    shortLabel = "spoken -य (आहे)",
                    label = "Spoken contracted आहे ($raw)",
                    surface = raw,
                    explanation =
                        "Spoken Marathi fuses auxiliary आहे directly onto “${p1.lemma}” as final -य (“$raw”).",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val p2 = tokens[wj].primary
            if (p1.pos == "verb" && f1["aspect"] == "prog" && p2?.lemma == "असणे") {
                val raw2 = tokens[wj].raw
                out +=
                    ClauseBracket(
                        type = "progressive_ahe",
                        shortLabel = "-त + असणे",
                        label = "Progressive aspect ($raw $raw2)",
                        surface = "$raw $raw2",
                        explanation = "Imperfective -त participle “$raw” + auxiliary “$raw2”.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
        return ergWi
    }
}
