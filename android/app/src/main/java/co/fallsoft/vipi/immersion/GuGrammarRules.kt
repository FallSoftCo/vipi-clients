package co.fallsoft.vipi.immersion

import java.text.Normalizer

internal data class GuFusedPronSpec(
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

internal data class GuIrregVerbSpec(
    val lemma: String,
    val pos: String,
    val gloss: String,
    val subpos: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class GuClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
    val cardId: String,
)

internal data class GuAttachedCaseRule(
    val suffix: String,
    val gloss: String,
    val caseTag: String,
    val cardId: String,
)

internal data class GuVerbEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

internal data class GuAdjEndingRule(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
)

internal data class GuFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Static Gujarati (`gu`, ગુજરાતી) normalization, deterministic IAST romanization, 3-gender
 * (`-ઓ/-ઈ/-ઉં`), ergative `-એ`, attached postposition tables, UniMorph feature decoder, and
 * construction detectors.
 */
internal object GuGrammarRules {
    const val GU_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · Tatoeba (CC BY 2.0 FR)"

    const val VIRAMA_GU = '\u0acd'
    const val NUKTA_GU = '\u0abc'

    val TOKEN_RE_GU =
        Regex(
            """[\u0A80-\u0AFF]++|[0-9૦-૯]++(?:[.,][0-9૦-૯]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_GU = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++$""")
    val NUM_RE_GU = Regex("""^[0-9૦-૯]++(?:[.,][0-9૦-૯]++)*+$""")
    val GU_CHAR_RE = Regex("""[\u0A80-\u0AFF]""")
    private val HOMORG_NASAL_RE_GU =
        Regex("""ઙ્(?=[ક-ઘ])|ઞ્(?=[ચ-ઝ])|ણ્(?=[ટ-ઢ])|ન્(?=[ત-ધસ])|મ્(?=[પ-ભ])""")
    private val FINAL_SHORT_I_RE_GU = Regex("""ઇ(?![\p{L}\p{N}_])""")
    private val WS_RE = Regex("""\s+""")
    private val VOWEL_ENDED_KINDS = setOf("ca", "cv", "v")

    private val INDEP_V: Map<Char, String> =
        mapOf(
            'અ' to "a",
            'આ' to "ā",
            'ઇ' to "i",
            'ઈ' to "ī",
            'ઉ' to "u",
            'ઊ' to "ū",
            'ઋ' to "ṛ",
            'એ' to "e",
            'ઐ' to "ai",
            'ઓ' to "o",
            'ઔ' to "au",
            'ઍ' to "ê",
            'ઑ' to "ô",
        )
    private val MATRA_V: Map<Char, String> =
        mapOf(
            'ા' to "ā",
            'િ' to "i",
            'ી' to "ī",
            'ુ' to "u",
            'ૂ' to "ū",
            'ૃ' to "ṛ",
            'ે' to "e",
            'ૈ' to "ai",
            'ો' to "o",
            'ૌ' to "au",
            'ૅ' to "ê",
            'ૉ' to "ô",
        )
    private val CONS: Map<Char, String> =
        mapOf(
            'ક' to "k",
            'ખ' to "kh",
            'ગ' to "g",
            'ઘ' to "gh",
            'ઙ' to "ṅ",
            'ચ' to "c",
            'છ' to "ch",
            'જ' to "j",
            'ઝ' to "jh",
            'ઞ' to "ñ",
            'ટ' to "ṭ",
            'ઠ' to "ṭh",
            'ડ' to "ḍ",
            'ઢ' to "ḍh",
            'ણ' to "ṇ",
            'ત' to "t",
            'થ' to "th",
            'દ' to "d",
            'ધ' to "dh",
            'ન' to "n",
            'પ' to "p",
            'ફ' to "ph",
            'બ' to "b",
            'ભ' to "bh",
            'મ' to "m",
            'ય' to "y",
            'ર' to "r",
            'લ' to "l",
            'વ' to "v",
            'શ' to "ś",
            'ષ' to "ṣ",
            'સ' to "s",
            'હ' to "h",
            'ળ' to "ḷ",
        )

    fun translateGujaratiDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '૦'..'૯') append(('0'.code + (c.code - '૦'.code)).toChar()) else append(c)
            }
        }

    fun normGu(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFC)
            .replace("\u200d", "")
            .replace("\u200c", "")

    fun foldGu(s: String): String {
        val t1 = HOMORG_NASAL_RE_GU.replace(normGu(s).replace('ઁ', 'ં'), "ં")
        val t2 = FINAL_SHORT_I_RE_GU.replace(t1, "ઈ")
        return WS_RE.replace(t2, " ").trim()
    }

    fun romanizeGu(word: String): String {
        val s = normGu(word)
        if (s.isEmpty()) return ""
        return renderSchwaDeletedIast(tokenizeGujarati(s))
    }

    private fun tokenizeGujarati(s: String): List<Pair<String, String>> {
        val tokens = ArrayList<Pair<String, String>>(s.length)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cRom = CONS[ch]
            when {
                cRom != null -> {
                    if (i + 1 < n && s[i + 1] == NUKTA_GU) i += 1
                    when {
                        i + 1 < n && s[i + 1] == VIRAMA_GU -> {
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
                ch == 'ં' || ch == 'ઁ' -> {
                    tokens += "nas" to "ṁ"
                    i += 1
                }
                ch == 'ઃ' -> {
                    tokens += "vis" to "ḥ"
                    i += 1
                }
                ch in '૦'..'૯' -> {
                    tokens += "d" to ('0'.code + (ch.code - '૦'.code)).toChar().toString()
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

    fun humanGuFeats(feats: String): GuFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        when {
            "ERG" in parts || "INS" in parts -> {
                f["case"] = "erg"
                cards += "gu:case:ergative_e"
            }
            "LOC" in parts -> {
                f["case"] = "loc"
                cards += "gu:postp:attached"
            }
            "DAT" in parts || "ACC" in parts -> {
                f["case"] = "dat"
                cards += "gu:postp:attached"
            }
            "OBL" in parts || "OBL+VOC" in parts -> {
                f["case"] = "obl"
                cards += "gu:postp:attached"
            }
        }
        when {
            "NEUT" in parts -> {
                f["gen"] = "n"
                cards += "gu:gender:three"
            }
            "FEM" in parts -> {
                f["gen"] = "f"
                cards += "gu:gender:three"
            }
            "MASC" in parts -> {
                f["gen"] = "m"
                cards += "gu:gender:three"
            }
        }
        if ("PL" in parts) f["num"] = "pl" else if ("SG" in parts) f["num"] = "sg"
        when {
            "PST" in parts -> {
                f["aspect"] = "pfv"
                cards += "gu:aspect:pfv"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "gu:tense:fut"
            }
        }
        for (p in PERSON_TAGS) if (p in parts) f["per"] = p
        val tam = f["aspect"].orEmpty().ifEmpty { f["tense"].orEmpty() }
        val lbl =
            listOf(f["gen"].orEmpty(), f["num"].orEmpty(), f["case"].orEmpty(), tam)
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return GuFeatResult(f, cards, lbl)
    }

    private val PERSON_TAGS = listOf("1", "2", "3")

    val FUSED_PRON_GU: Map<String, GuFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            મેં|pron|હું|I (ergative)|હું|એ|erg.|1sg erg||gu:case:ergative_e|gu:pron:inclusive
            મને|pron|હું|to me / me|મ|ને|dat/acc|1sg dat||gu:postp:attached|gu:pron:inclusive
            મારે|pron|હું|I (have to / need)|માર|એ|obl. dat|1sg compul||gu:verb:modal|gu:case:ergative_e
            મારાથી|pron|હું|by / from me|મારા|થી|abl/inst|1sg abl||gu:postp:attached|gu:voice:passive
            મારો|pron|હું|my (masc. sg.)|માર|નો|poss. m.sg|1sg poss m|m|gu:gender:three|gu:postp:no_ni_nu
            મારી|pron|હું|my (fem.)|માર|ની|poss. f.|1sg poss f|f|gu:gender:three|gu:postp:no_ni_nu
            મારું|pron|હું|my (neut. sg.)|માર|નું|poss. n.sg|1sg poss n|n|gu:gender:three|gu:postp:no_ni_nu
            મારા|pron|હું|my (masc. pl. / obl.)|માર|ના|poss. m.obl|1sg poss obl|m|gu:postp:no_ni_nu|gu:postp:attached
            મારાં|pron|હું|my (neut. pl.)|માર|નાં|poss. n.pl|1sg poss n.pl|n|gu:gender:three|gu:postp:no_ni_nu
            તેં|pron|તું|you (તું, ergative)|તું|એ|erg.|2sg erg||gu:case:ergative_e|gu:polite:tame_tu
            તને|pron|તું|to you (intimate)|ત|ને|dat/acc|2sg dat||gu:postp:attached|gu:polite:tame_tu
            તારો|pron|તું|your (તું, m.sg)|તાર|નો|poss. m.sg|2sg poss m|m|gu:gender:three|gu:postp:no_ni_nu
            તારી|pron|તું|your (તું, f.)|તાર|ની|poss. f.|2sg poss f|f|gu:gender:three|gu:postp:no_ni_nu
            તારું|pron|તું|your (તું, n.sg)|તાર|નું|poss. n.sg|2sg poss n|n|gu:gender:three|gu:postp:no_ni_nu
            તારા|pron|તું|your (તું, obl./m.pl)|તાર|ના|poss. obl|2sg poss obl||gu:postp:no_ni_nu|gu:polite:tame_tu
            તમને|pron|તમે|to you (polite/pl.)|તમ|ને|dat/acc|2pl/hon dat||gu:polite:tame_tu|gu:postp:attached
            તમારે|pron|તમે|you (have to / polite)|તમાર|એ|compul|2pl/hon compul||gu:verb:modal|gu:polite:tame_tu
            તમારાથી|pron|તમે|by / from you (polite)|તમારા|થી|abl/inst|hon abl||gu:postp:attached|gu:polite:tame_tu
            તમારો|pron|તમે|your (polite, m.sg)|તમાર|નો|poss. m.sg|hon poss m|m|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારી|pron|તમે|your (polite, f.)|તમાર|ની|poss. f.|hon poss f|f|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારું|pron|તમે|your (polite, n.sg)|તમાર|નું|poss. n.sg|hon poss n|n|gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારા|pron|તમે|your (polite, obl./m.pl)|તમાર|ના|poss. obl|hon poss obl||gu:polite:tame_tu|gu:postp:no_ni_nu
            તમારાં|pron|તમે|your (polite, n.pl)|તમાર|નાં|poss. n.pl|hon poss n.pl|n|gu:gender:three|gu:postp:no_ni_nu
            આપણને|pron|આપણે|to us (inclusive!)|આપણ|ને|dat/acc|1pl.incl dat||gu:pron:inclusive|gu:postp:attached
            આપણો|pron|આપણે|our (inclusive, m.sg)|આપણ|નો|poss. m.sg|1pl.incl m|m|gu:pron:inclusive|gu:gender:three
            આપણી|pron|આપણે|our (inclusive, f.)|આપણ|ની|poss. f.|1pl.incl f|f|gu:pron:inclusive|gu:gender:three
            આપણું|pron|આપણે|our (inclusive, n.sg)|આપણ|નું|poss. n.sg|1pl.incl n|n|gu:pron:inclusive|gu:gender:three
            આપણા|pron|આપણે|our (inclusive, obl./m.pl)|આપણ|ના|poss. obl|1pl.incl obl||gu:pron:inclusive|gu:postp:no_ni_nu
            અમને|pron|અમે|to us (exclusive)|અમ|ને|dat/acc|1pl.excl dat||gu:pron:inclusive|gu:postp:attached
            અમારે|pron|અમે|we (excl. have to)|અમાર|એ|compul|1pl.excl compul||gu:verb:modal|gu:pron:inclusive
            અમારો|pron|અમે|our (exclusive, m.sg)|અમાર|નો|poss. m.sg|1pl.excl m|m|gu:pron:inclusive|gu:gender:three
            અમારી|pron|અમે|our (exclusive, f.)|અમાર|ની|poss. f.|1pl.excl f|f|gu:pron:inclusive|gu:gender:three
            અમારું|pron|અમે|our (exclusive, n.sg)|અમાર|નું|poss. n.sg|1pl.excl n|n|gu:pron:inclusive|gu:gender:three
            અમારા|pron|અમે|our (exclusive, obl.)|અમાર|ના|poss. obl|1pl.excl obl||gu:pron:inclusive|gu:postp:no_ni_nu
            તેણે|pron|તે|he / she (ergative)|તે|ણે|erg.|3sg erg||gu:case:ergative_e|gu:pron:inclusive
            એણે|pron|એ|he / she (ergative)|એ|ણે|erg.|3sg erg||gu:case:ergative_e|gu:pron:inclusive
            તેમણે|pron|તે|they / he-she (hon. erg.)|તેમ|ણે|pl. erg.|3pl/hon erg||gu:case:ergative_e|gu:polite:tame_tu
            એમણે|pron|એ|they / he-she (hon. erg.)|એમ|ણે|pl. erg.|3pl/hon erg||gu:case:ergative_e|gu:polite:tame_tu
            તેને|pron|તે|to him / her / it|તે|ને|dat/acc|3sg dat||gu:postp:attached|gu:pron:inclusive
            એને|pron|એ|to him / her / it|એ|ને|dat/acc|3sg dat||gu:postp:attached|gu:pron:inclusive
            તેમને|pron|તે|to them (or hon.)|તેમ|ને|dat/acc|3pl/hon dat||gu:postp:attached|gu:polite:tame_tu
            એમને|pron|એ|to them (or hon.)|એમ|ને|dat/acc|3pl/hon dat||gu:postp:attached|gu:polite:tame_tu
            તેનો|pron|તે|his / her / its (m.sg)|તે|નો|poss. m.sg|3sg poss m|m|gu:postp:no_ni_nu|gu:gender:three
            તેની|pron|તે|his / her / its (f.)|તે|ની|poss. f.|3sg poss f|f|gu:postp:no_ni_nu|gu:gender:three
            તેનું|pron|તે|his / her / its (n.sg)|તે|નું|poss. n.sg|3sg poss n|n|gu:postp:no_ni_nu|gu:gender:three
            તેના|pron|તે|his / her / its (obl.)|તે|ના|poss. obl|3sg poss obl||gu:postp:no_ni_nu|gu:postp:attached
            તેમનો|pron|તે|their (m.sg)|તેમ|નો|poss. m.sg|3pl poss m|m|gu:postp:no_ni_nu|gu:gender:three
            તેમની|pron|તે|their (f.)|તેમ|ની|poss. f.|3pl poss f|f|gu:postp:no_ni_nu|gu:gender:three
            તેમનું|pron|તે|their (n.sg)|તેમ|નું|poss. n.sg|3pl poss n|n|gu:postp:no_ni_nu|gu:gender:three
            કોણે|pron|કોણ|who? (ergative)|કોણ|એ|erg.|q erg||gu:case:ergative_e|gu:part:question
            કોને|pron|કોણ|whom / to whom?|કો|ને|dat/acc|q dat||gu:postp:attached|gu:part:question
            એની|pron|એ|his / her / its (f.)|એ|ની|poss. f.|3sg poss f|f|gu:postp:no_ni_nu|gu:gender:three
            એનો|pron|એ|his / her / its (m.sg)|એ|નો|poss. m.sg|3sg poss m|m|gu:postp:no_ni_nu|gu:gender:three
            એનું|pron|એ|his / her / its (n.sg)|એ|નું|poss. n.sg|3sg poss n|n|gu:postp:no_ni_nu|gu:gender:three
            એના|pron|એ|his / her / its (obl.)|એ|ના|poss. obl|3sg poss obl||gu:postp:no_ni_nu|gu:postp:attached
            જેમાં|pron|જે|in which (rel. loc.)|જે|માં|in|rel loc||gu:postp:attached|gu:conj:core
            કોનો|pron|કોણ|whose? (m.sg)|કો|નો|poss. m.sg|q poss m|m|gu:postp:no_ni_nu|gu:part:question
            """
            )
            .associate { c ->
                c[0] to GuFusedPronSpec(c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10])
            }

    val IRREG_VERBS_GU: Map<String, GuIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            છું|છે|aux|am|1sg pres|per=1,num=sg,tense=pres|gu:verb:aux_chu_hatu
            છે|છે|aux|is / are|2sg/3 pres|tense=pres|gu:verb:aux_chu_hatu
            છીએ|છે|aux|are (1pl)|1pl pres|per=1,num=pl,tense=pres|gu:verb:aux_chu_hatu
            છો|છે|aux|are (તમે)|2pl/hon pres|per=2,num=pl,polite=tame,tense=pres|gu:polite:tame_tu
            નથી|નથી|aux|is/am/are not|pres neg|neg=yes,tense=pres|gu:part:neg
            હતો|હતું|aux|was (masc. sg.)|m.sg past|gen=m,num=sg,tense=past|gu:verb:aux_chu_hatu
            હતી|હતું|aux|was (fem.)|f. past|gen=f,tense=past|gu:verb:aux_chu_hatu
            હતું|હતું|aux|was (neut. sg.)|n.sg past|gen=n,num=sg,tense=past|gu:verb:aux_chu_hatu
            હતા|હતું|aux|were (masc. pl. / hon)|m.pl past|gen=m,num=pl,tense=past|gu:verb:aux_chu_hatu
            હતાં|હતું|aux|were (neut. pl.)|n.pl past|gen=n,num=pl,tense=past|gu:verb:aux_chu_hatu
            હશે|હોવું|aux|will be / might be|3 fut|tense=fut|gu:tense:fut
            હોય|હોવું|aux|is (habitual / subj.)|subj/hab|mood=subj|gu:mood:subj
            જોઈએ|જોઈએ|aux|need / should|modal|modal=should|gu:verb:modal
            રહ્યો|રહેવું|aux|progressive ~ing (m.sg)|m.sg prog|gen=m,aspect=prog|gu:aspect:prog_hab
            રહી|રહેવું|aux|progressive ~ing (f.)|f. prog|gen=f,aspect=prog|gu:aspect:prog_hab
            રહ્યું|રહેવું|aux|progressive ~ing (n.sg)|n.sg prog|gen=n,aspect=prog|gu:aspect:prog_hab
            રહ્યા|રહેવું|aux|progressive ~ing (m.pl)|m.pl prog|gen=m,num=pl,aspect=prog|gu:aspect:prog_hab
            શકું|શકવું|aux|can (1sg)|1sg modal|per=1,modal=can|gu:verb:modal
            શકે|શકવું|aux|can (3rd)|3 modal|modal=can|gu:verb:modal
            શકો|શકવું|aux|can (તમે)|2pl modal|per=2,polite=tame,modal=can|gu:verb:modal
            કર્યો|કરવું|verb|did / made (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            કરી|કરવું|verb|did (f.) / having done|f. pfv / conv|gen=f,aspect=pfv|gu:aspect:pfv
            કર્યું|કરવું|verb|did / made (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            કર્યા|કરવું|verb|did (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            કરીશ|કરવું|verb|will do (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            કરશે|કરવું|verb|will do (2sg/3)|3 fut|tense=fut|gu:tense:fut
            કરીશું|કરવું|verb|will do (1pl)|1pl fut|per=1,num=pl,tense=fut|gu:tense:fut
            કરો|કરવું|verb|do! (તમે)|2pl pres/imp|per=2,polite=tame|gu:polite:tame_tu
            કરાય|કરવું|verb|is done / can be done|passive/abil|voice=pass|gu:voice:passive
            ગયો|જવું|verb|went (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            ગઈ|જવું|verb|went (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            ગયું|જવું|verb|went (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            ગયા|જવું|verb|went (m.pl/hon)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            જઈએ|જવું|verb|let’s go! / go (1pl)|1pl pres/hort|per=1,num=pl,mood=subj|gu:mood:subj
            જઈશ|જવું|verb|will go (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            જશે|જવું|verb|will go (3rd)|3 fut|tense=fut|gu:tense:fut
            જાઓ|જવું|verb|please go (તમે)|2pl imp|polite=tame,mood=imp|gu:polite:tame_tu
            આવ્યો|આવવું|verb|came (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            આવી|આવવું|verb|came (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            આવ્યું|આવવું|verb|came (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            આવ્યા|આવવું|verb|came (m.pl/hon)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            આવો|આવવું|verb|welcome! / please come|2pl imp|polite=tame,mood=imp|gu:polite:tame_tu
            આવજો|આવવું|verb|goodbye! (‘please come again’)|polite fut imp|polite=tame,mood=imp|gu:polite:chat
            આવીશ|આવવું|verb|will come (1sg)|1sg fut|per=1,tense=fut|gu:tense:fut
            આવશે|આવવું|verb|will come (3rd)|3 fut|tense=fut|gu:tense:fut
            લીધો|લેવું|verb|took (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            લીધી|લેવું|verb|took (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            લીધું|લેવું|verb|took (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            દીધું|દેવું|verb|gave (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            પીધી|પીવું|verb|drank (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            જોયો|જોવું|verb|saw (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            જોઈ|જોવું|verb|saw (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            જોયું|જોવું|verb|saw (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            કહ્યું|કહેવું|verb|said / told (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            બોલાય|બોલવું|verb|is spoken / can be spoken|passive/abil|voice=pass|gu:voice:passive
            રહો|રહેવું|verb|live / stay (તમે)|2pl pres/imp|per=2,polite=tame|gu:polite:tame_tu
            રહું|રહેવું|verb|live / stay (1sg)|1sg pres|per=1,num=sg|gu:aspect:prog_hab
            રહે|રહેવું|verb|lives / stays (3rd)|3 pres|per=3|gu:aspect:prog_hab
            થયો|થવું|verb|happened / became (m.sg)|m.sg pfv|gen=m,aspect=pfv|gu:aspect:pfv
            થઈ|થવું|verb|happened / became (f.)|f. pfv|gen=f,aspect=pfv|gu:aspect:pfv
            થયું|થવું|verb|happened / became (n.sg)|n.sg pfv|gen=n,aspect=pfv|gu:aspect:pfv
            થયા|થવું|verb|happened / became (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            દીધા|દેવું|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            """
            )
            .associate { c ->
                c[0] to
                    GuIrregVerbSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        V2GrammarPackEngine.parseFeatMap(c[5]),
                        c[6],
                    )
            }

    val CLOSED_GU: Map<String, GuClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            હું|pron|હું|I|1sg|gu:pron:inclusive
            તું|pron|તું|you (intimate)|2sg tu|gu:polite:tame_tu
            તમે|pron|તમે|you (polite / plural)|2pl/hon|gu:polite:tame_tu
            આપ|pron|આપ|you (formal honorific)|formal hon|gu:polite:tame_tu
            આપણે|pron|આપણે|we (inclusive: you & I!)|1pl.incl|gu:pron:inclusive
            અમે|pron|અમે|we (exclusive: not you)|1pl.excl|gu:pron:inclusive
            તે|pron|તે|he / she / it / that|3sg dist|gu:pron:inclusive
            એ|pron|એ|he / she / that|3sg|gu:pron:inclusive
            તેઓ|pron|તે|they|3pl|gu:pron:inclusive
            આ|det|આ|this / these|prox det|gu:pron:inclusive
            પેલું|det|પેલું|that over there (n.sg)|dist n.sg|gu:gender:three
            પોતાનો|pron|પોતાનું|one’s own (m.sg)|refl m|gu:pron:inclusive
            પોતાની|pron|પોતાનું|one’s own (f.)|refl f|gu:pron:inclusive
            પોતાનું|pron|પોતાનું|one’s own (n.sg)|refl n|gu:pron:inclusive
            શું|pron|શું|what? · yes/no Q?|q|gu:part:question
            કોણ|pron|કોણ|who?|q|gu:part:question
            ક્યાં|adv|ક્યાં|where?|q|gu:part:question
            ક્યારે|adv|ક્યારે|when?|q|gu:part:question
            કેમ|adv|કેમ|how? · why?|q|gu:polite:chat
            કેવી|adj|કેવું|how / what kind? (f.)|q f|gu:gender:three
            કેવું|adj|કેવું|how / what kind? (n.sg)|q n|gu:gender:three
            કંઈ|pron|કંઈ|anything / something|indef|gu:part:neg
            કશું|pron|કશું|anything (at all)|indef|gu:part:neg
            બધું|pron|બધું|everything (n.sg)|quant n|gu:gender:three
            બધા|pron|બધું|everyone / all (m.pl)|quant pl|gu:gender:three
            હા|intj|હા|yes|affirm|gu:polite:chat
            નહીં|part|નહીં|not / no|neg|gu:part:neg
            નહિ|part|નહીં|not / no|neg|gu:part:neg
            જ|part|જ|only / right / exact!|emphatic|gu:part:focus
            પણ|part|પણ|also / even (or ‘but’)|focus/conj|gu:part:focus
            તો|part|તો|as for (topic) / then|topic|gu:part:focus
            નો|prep|નો|of / ’s (masc. sg.)|poss m.sg|gu:postp:no_ni_nu
            ની|prep|ની|of / ’s (fem.)|poss f.|gu:postp:no_ni_nu
            નું|prep|નું|of / ’s (neut. sg.)|poss n.sg|gu:postp:no_ni_nu
            ના|prep|ના|of / ’s (masc. pl./obl.)|poss m.obl|gu:postp:no_ni_nu
            નાં|prep|નાં|of / ’s (neut. pl.)|poss n.pl|gu:postp:no_ni_nu
            માં|prep|માં|in / inside|loc|gu:postp:attached
            ને|prep|ને|to / animate DO|dat/acc|gu:postp:attached
            થી|prep|થી|from / by / with|abl/inst|gu:postp:attached
            માટે|prep|માટે|for|postp|gu:postp:relational
            સાથે|prep|સાથે|with / together|postp|gu:postp:relational
            પાસે|prep|પાસે|near / with (have)|postp|gu:postp:relational
            પર|prep|પર|on / at|postp|gu:postp:relational
            ઉપર|prep|ઉપર|on / above|postp|gu:postp:relational
            નીચે|prep|નીચે|under / below|postp|gu:postp:relational
            પછી|prep|પછી|after / later|postp/adv|gu:postp:relational
            પહેલાં|prep|પહેલાં|before / earlier|postp/adv|gu:postp:relational
            વગર|prep|વગર|without|postp|gu:postp:relational
            વિશે|prep|વિશે|about|postp|gu:postp:relational
            અને|conj|અને|and|coord|gu:conj:core
            પરંતુ|conj|પરંતુ|but / however|advers|gu:conj:core
            અથવા|conj|અથવા|or|coord|gu:conj:core
            કે|conj_sub|કે|that / or?|comp|gu:conj:core
            કારણ|conj_sub|કારણ|because / reason|reason|gu:conj:core
            જો|conj_sub|જો|if|cond|gu:conj:core
            જ્યારે|conj_sub|જ્યારે|when (rel.)|temp|gu:conj:core
            ત્યારે|adv|ત્યારે|then|temp|gu:pos:adv
            અત્યારે|adv|અત્યારે|right now|temp|gu:pos:adv
            હવે|adv|હવે|now / from now on|temp|gu:pos:adv
            આજે|adv|આજે|today|temp|gu:pos:adv
            કાલે|adv|કાલે|tomorrow / yesterday|temp|gu:pos:adv
            આવતીકાલે|adv|આવતીકાલે|tomorrow|temp|gu:pos:adv
            ગઈકાલે|adv|ગઈકાલે|yesterday|temp|gu:pos:adv
            અહીં|adv|અહીં|here|place|gu:pos:adv
            ત્યાં|adv|ત્યાં|there|place|gu:pos:adv
            ખૂબ|adv|ખૂબ|very / much|degree|gu:pos:adv
            બહુ|adv|બહુ|very / too much|degree|gu:pos:adv
            થોડું|adj|થોડું|a little (n.sg)|n.sg|gu:gender:three
            જલ્દી|adv|જલ્દી|quickly / soon|manner|gu:pos:adv
            ફરી|adv|ફરી|again|temp|gu:pos:adv
            સારો|adj|સારું|good (masc. sg.)|m.sg|gu:gender:three
            સારી|adj|સારું|good (fem.)|f.|gu:gender:three
            સારું|adj|સારું|good / fine / okay (n.sg)|n.sg|gu:polite:chat
            સારા|adj|સારું|good (masc. pl./obl.)|m.pl|gu:gender:three
            સારાં|adj|સારું|good (neut. pl.)|n.pl|gu:gender:three
            મોટો|adj|મોટું|big / elder (m.sg)|m.sg|gu:gender:three
            મોટી|adj|મોટું|big / elder (f.)|f.|gu:gender:three
            મોટું|adj|મોટું|big (n.sg)|n.sg|gu:gender:three
            નવો|adj|નવું|new (m.sg)|m.sg|gu:gender:three
            નવી|adj|નવું|new (f.)|f.|gu:gender:three
            નવું|adj|નવું|new (n.sg)|n.sg|gu:gender:three
            બરાબર|adj|બરાબર|alright / exact / fine|invar|gu:polite:chat
            આભાર|noun|આભાર|thank you / gratitude|m|gu:polite:chat
            મજામાં|adv|મજા|doing great! (‘in joy’)|મજા+માં|gu:polite:chat
            વાંધો|noun|વાંધો|problem / objection (m.)|m|gu:polite:chat
            ચાલો|intj|ચાલવું|let’s go! / alright!|hort|gu:polite:chat
            એક|num|એક|one / a||gu:pos:propn_num
            બે|num|બે|two||gu:pos:propn_num
            ત્રણ|num|ત્રણ|three||gu:pos:propn_num
            ચાર|num|ચાર|four||gu:pos:propn_num
            પાંચ|num|પાંચ|five||gu:pos:propn_num
            ન|part|ન|not / neither|neg|gu:part:neg
            કોઈ|pron|કોઈ|someone / anyone / any|indef|gu:pron:inclusive
            જે|pron|જે|who / which (rel.)|rel|gu:conj:core
            દ્વારા|prep|દ્વારા|by / through|postp|gu:postp:relational
            હેઠળ|prep|હેઠળ|under|postp|gu:postp:relational
            """
            )
            .associate { c -> c[0] to GuClosedSpec(c[1], c[2], c[3], c[4], c[5]) }

    val ATTACHED_CASE_GU: List<GuAttachedCaseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            માંથી|from inside|abl|gu:postp:attached
            ઓમાં|in (plural)|loc|gu:postp:attached
            ઓને|to / DO (plural)|dat|gu:postp:attached
            ઓથી|from / by (plural)|abl|gu:postp:attached
            ઓએ|ergative (plural)|erg|gu:case:ergative_e
            માં|in / inside|loc|gu:postp:attached
            થી|from / by / with|abl|gu:postp:attached
            ને|to / animate DO|dat|gu:postp:attached
            નો|of / ’s (m.sg)|gen|gu:postp:no_ni_nu
            ની|of / ’s (f.)|gen|gu:postp:no_ni_nu
            નું|of / ’s (n.sg)|gen|gu:postp:no_ni_nu
            નાં|of / ’s (n.pl)|gen|gu:postp:no_ni_nu
            ના|of / ’s (m.pl/obl)|gen|gu:postp:no_ni_nu
            એ|ergative / locative|erg|gu:case:ergative_e
            ઓ|plural|nom|gu:pos:noun
            """
            )
            .map { c -> GuAttachedCaseRule(c[0], c[1], c[2], c[3]) }

    val ATTACHED_CASE_NON_PL_GU: List<GuAttachedCaseRule> = ATTACHED_CASE_GU.dropLast(1)

    val VERB_ENDINGS_GU: List<GuVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            વામાં|passive / gerund loc. (-વામાં)|form=ger,case=loc|gu:voice:passive
            વાથી|causal gerund (-વાથી)|form=ger,case=inst|gu:form:nonfin
            વાનું|prospective n.sg (-વાનું)|gen=n,form=ger|gu:form:nonfin
            વાનો|prospective m.sg (-વાનો)|gen=m,form=ger|gu:form:nonfin
            વાની|prospective f. (-વાની)|gen=f,form=ger|gu:form:nonfin
            ેલો|m.sg perf. ptcp. (-એલો)|gen=m,aspect=perf|gu:aspect:pfv
            ેલી|f. perf. ptcp. (-એલી)|gen=f,aspect=perf|gu:aspect:pfv
            ેલું|n.sg perf. ptcp. (-એલું)|gen=n,aspect=perf|gu:aspect:pfv
            ેલા|m.pl perf. ptcp. (-એલા)|gen=m,num=pl,aspect=perf|gu:aspect:pfv
            ીને|conj. ptcp. (‘having ~ed’)|form=conv|gu:form:nonfin
            ીશું|1pl future (-ઈશું)|per=1,num=pl,tense=fut|gu:tense:fut
            ીશ|1sg future (-ઈશ)|per=1,num=sg,tense=fut|gu:tense:fut
            શો|2pl/hon future (-શો)|per=2,polite=tame,tense=fut|gu:tense:fut
            શે|2sg/3rd future (-શે)|tense=fut|gu:tense:fut
            યો|m.sg perfective (-યો)|gen=m,num=sg,aspect=pfv|gu:aspect:pfv
            યું|n.sg perfective (-યું)|gen=n,num=sg,aspect=pfv|gu:aspect:pfv
            યાં|n.pl perfective (-યાં)|gen=n,num=pl,aspect=pfv|gu:aspect:pfv
            યા|m.pl perfective (-યા)|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            ્યો|m.sg perfective (-યો)|gen=m,num=sg,aspect=pfv|gu:aspect:pfv
            ્યું|n.sg perfective (-યું)|gen=n,num=sg,aspect=pfv|gu:aspect:pfv
            ્યાં|n.pl perfective (-યાં)|gen=n,num=pl,aspect=pfv|gu:aspect:pfv
            ્યા|m.pl perfective (-યા)|gen=m,num=pl,aspect=pfv|gu:aspect:pfv
            તો|m.sg imperfective (-તો)|gen=m,num=sg,aspect=hab|gu:aspect:prog_hab
            તી|f. imperfective (-તી)|gen=f,aspect=hab|gu:aspect:prog_hab
            તું|n.sg imperfective (-તું)|gen=n,num=sg,aspect=hab|gu:aspect:prog_hab
            તા|m.pl imperfective (-તા)|gen=m,num=pl,aspect=hab|gu:aspect:prog_hab
            ાય|passive / capability (-આય)|voice=pass|gu:voice:passive
            ીએ|1pl pres / subjunctive (-ઈએ)|per=1,num=pl,mood=subj|gu:mood:subj
            ું|1sg pres / subjunctive (-ઉં)|per=1,num=sg,tense=pres|gu:aspect:prog_hab
            ો|2pl pres / imp (તમે -ઓ)|per=2,polite=tame|gu:polite:tame_tu
            ે|3rd pres / subjunctive (-એ)|per=3,tense=pres|gu:aspect:prog_hab
            ી|f. perfective / conv (-ઈ)|gen=f,aspect=pfv|gu:aspect:pfv
            વા|obl. infinitive (-વા)|form=inf|gu:form:nonfin
            """
            )
            .map { c ->
                GuVerbEndingRule(c[0], c[1], V2GrammarPackEngine.parseFeatMap(c[2]), c[3])
            }

    val ADJ_ENDINGS_GU: List<GuAdjEndingRule> =
        listOf(
            GuAdjEndingRule("ો", "masc. sg. (-ઓ)", mapOf("gen" to "m", "num" to "sg")),
            GuAdjEndingRule("ી", "fem. (-ઈ)", mapOf("gen" to "f")),
            GuAdjEndingRule("ા", "masc. pl./obl. (-આ)", mapOf("gen" to "m", "num" to "pl")),
            GuAdjEndingRule("ાં", "neut. pl. (-આં)", mapOf("gen" to "n", "num" to "pl")),
        )

    val HONORIFIC_SUFS_GU: List<Pair<String, String>> =
        listOf("ભાઈ" to "respectful brother (-ભાઈ)", "બેન" to "respectful sister (-બેન)")

    val RELATIONAL_POSTP_GU: Set<String> =
        setOf("માટે", "સાથે", "પાસે", "પર", "ઉપર", "નીચે", "પછી", "પહેલાં", "વગર", "વિશે")

    val LOC_NOUNS_GU: Set<String> =
        setOf("ઘર", "ગામ", "કામ", "સાંજ", "સવાર", "રાત", "દુકાન", "સ્ટેશન")

    private val AUX_CHAIN_LEMMAS = setOf("છે", "નથી", "હતું")

    fun detectConstructionsGu(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        var ergWi = -1
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary ?: continue
            val f1 = p1.features
            val raw = tokens[wi].raw

            if (p1.morphemes.any { it.role == "case" } && p1.pos != "pron") {
                out +=
                    ClauseBracket(
                        type = "attached_case_postposition",
                        shortLabel = "enclitic case",
                        label = "Attached Gujarati case postposition ($raw)",
                        surface = raw,
                        explanation = "Case suffix attached directly to “${p1.lemma}”.",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (f1["case"] == "erg") ergWi = wi
            ergWi = appendErgAndPairConstructionsGu(tokens, wordIdxs, k, wi, p1, ergWi, out)
        }
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        if ("આપણે" in lemsSeen || "અમે" in lemsSeen) {
            val isIncl = "આપણે" in lemsSeen
            val which =
                if (isIncl) "આપણે (inclusive ‘you & I’)" else "અમે (exclusive ‘we, not you’)"
            out +=
                ClauseBracket(
                    type = "inclusive_exclusive_we",
                    shortLabel = "આપણે vs. અમે",
                    label = "Clusivity distinction: $which",
                    surface = if (isIncl) "આપણે" else "અમે",
                    explanation =
                        "Gujarati separates inclusive આપણે from exclusive અમે — here using $which.",
                )
        }
        return out
    }

    private fun appendErgAndPairConstructionsGu(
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
        if (f1["aspect"] == "pfv" && p1.pos == "verb" && ergWi in 0 until wi) {
            val ergRaw = tokens[ergWi].raw
            out +=
                ClauseBracket(
                    type = "ergative_e_agreement",
                    shortLabel = "-એ + obj-verb",
                    label = "Ergative -એ past object agreement ($ergRaw … $raw)",
                    surface = "$ergRaw … $raw",
                    explanation =
                        "Ergative “$ergRaw” makes perfective “$raw” (${p1.lemma}) agree in M/F/N gender with the direct object.",
                    startIdx = ergWi,
                    endIdx = wi,
                )
            ergWi = -1
        }
        if (f1["voice"] == "pass") {
            out +=
                ClauseBracket(
                    type = "morphological_passive_ay",
                    shortLabel = "-આય passive",
                    label = "Morphological -આય passive/capability ($raw)",
                    surface = raw,
                    explanation =
                        "Derived -આય stem of “${p1.lemma}” expresses passive voice or capability.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (k + 1 < wordIdxs.size) {
            val wj = wordIdxs[k + 1]
            val p2 = tokens[wj].primary
            val raw2 = tokens[wj].raw
            val w2n = foldGu(raw2)
            if (p1.pos == "verb" && p2?.lemma in AUX_CHAIN_LEMMAS) {
                out +=
                    ClauseBracket(
                        type = "verb_auxiliary_chain",
                        shortLabel = "verb + છું/નથી/હતું",
                        label = "Verb + tense/negation auxiliary ($raw $raw2)",
                        surface = "$raw $raw2",
                        explanation =
                            "Main verb “$raw” paired with auxiliary “$raw2” (${p2?.lemma}).",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
            if (
                (f1["case"] == "gen" || f1["case"] == "obl" || "obl" in p1.subpos) &&
                    w2n in RELATIONAL_POSTP_GU
            ) {
                out +=
                    ClauseBracket(
                        type = "relational_postposition",
                        shortLabel = "obl + postp",
                        label = "Relational postposition ($raw $raw2)",
                        surface = "$raw $raw2",
                        explanation =
                            "Oblique/genitive “$raw” governed by relational postposition “$raw2”.",
                        startIdx = wi,
                        endIdx = wj,
                    )
            }
        }
        return ergWi
    }
}
