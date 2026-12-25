package co.fallsoft.vipi.immersion

import java.text.Normalizer

/**
 * Static Hindi (`hi`, Devanagari + IAST) normalization, deterministic IAST romanizer, and tables.
 */
internal object HiGrammarRules {
    data class HiFusedPronSpec(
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

    data class HiIrregVerbSpec(
        val lemma: String,
        val pos: String,
        val gloss: String,
        val subpos: String,
        val features: Map<String, String>,
        val cardId: String,
    )

    data class HiClosedSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
        val cardId: String,
    )

    data class HiVerbEndingRule(
        val suffix: String,
        val label: String,
        val features: Map<String, String>,
        val cardId: String,
    )

    const val VIRAMA = '\u094d'
    const val NUKTA = '\u093c'

    val TOKEN_RE_HI =
        Regex(
            """[\u0900-\u0963\u0970-\u097F]++|[0-9०-९]++(?:[.,][0-9०-९]++)*+|[A-Za-z0-9]++|[.,!?;:।॥()\[\]"“”‘’«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_HI = Regex("""^[.,!?;:।॥()\[\]"“”‘’«»—–\-…]+$""")
    val NUM_RE_HI = Regex("""^[0-9०-९]+(?:[.,][0-9०-९]+)*$""")
    val HI_CHAR_RE = Regex("""[\u0900-\u097F]""")
    private val HALF_NASAL_RE = Regex("""[ङञणनम]्(?=[क-ह])""")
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
            'ॠ' to "ṝ",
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
    private val NUKTA_CONS: Map<Char, String> =
        mapOf(
            'क' to "q",
            'ख' to "ḳh",
            'ग' to "ġ",
            'ज' to "z",
            'ड' to "ṛ",
            'ढ' to "ṛh",
            'फ' to "f",
            'य' to "ẏ",
        )

    fun translateDevanagariDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '०'..'९') append(('0'.code + (c.code - '०'.code)).toChar()) else append(c)
            }
        }

    fun normHi(s: String): String =
        Normalizer.normalize(s.trim(), Normalizer.Form.NFC)
            .replace("\u200d", "")
            .replace("\u200c", "")

    fun foldHi(s: String): String {
        val t = HALF_NASAL_RE.replace(normHi(s).replace('ँ', 'ं').replace("त्त्व", "त्व"), "ं")
        val out = StringBuilder(t.length)
        for (i in t.indices) {
            val ch = t[i]
            if (ch == NUKTA && i > 0 && t[i - 1] != 'ड' && t[i - 1] != 'ढ') continue
            out.append(ch)
        }
        return WS_RE.replace(out.toString(), " ").trim()
    }

    fun romanizeHi(word: String): String {
        val s = normHi(word)
        if (s.isEmpty()) return ""
        val tokens = ArrayList<Pair<String, String>>(s.length)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            val cBase = CONS[ch]
            if (cBase != null) {
                var cRom = cBase
                if (i + 1 < n && s[i + 1] == NUKTA) {
                    cRom = NUKTA_CONS[ch] ?: cRom
                    i += 1
                }
                when {
                    i + 1 < n && s[i + 1] == VIRAMA -> {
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
            } else if (ch in INDEP_V) {
                tokens += "v" to INDEP_V.getValue(ch)
                i += 1
            } else if (ch == 'ं') {
                tokens += "nas" to "ṁ"
                i += 1
            } else if (ch == 'ँ') {
                tokens += "nas" to "̃"
                i += 1
            } else if (ch == 'ः') {
                tokens += "vis" to "ḥ"
                i += 1
            } else if (ch in '०'..'९' || ch in '0'..'9') {
                val d = if (ch in '०'..'९') ('0'.code + (ch.code - '०'.code)).toChar() else ch
                tokens += "d" to d.toString()
                i += 1
            } else {
                i += 1
            }
        }
        return renderIastSyllables(tokens)
    }

    private fun renderIastSyllables(tokens: List<Pair<String, String>>): String {
        val out = ArrayList<String>(tokens.size)
        val m = tokens.size
        for ((idx, pair) in tokens.withIndex()) {
            val (k, v) = pair
            when (k) {
                "ca" -> out += if (shouldDeleteSchwaHi(tokens, idx, m)) v else "${v}a"
                "nas" -> out += resolveIastNasalHi(tokens, out, idx, m, v)
                else -> out += v
            }
        }
        return out.joinToString("")
    }

    private fun shouldDeleteSchwaHi(
        tokens: List<Pair<String, String>>,
        idx: Int,
        total: Int,
    ): Boolean {
        if (idx > 0 && tokens[idx - 1].first == "c_bare") return false
        val isLastSyll =
            idx == total - 1 || (idx == total - 2 && tokens[idx + 1].first == "nas" && idx > 0)
        if (isLastSyll && idx > 0) return true
        return idx in 1 until (total - 1) &&
            tokens[idx - 1].first in setOf("ca", "cv", "v") &&
            tokens[idx + 1].first == "cv"
    }

    private fun resolveIastNasalHi(
        tokens: List<Pair<String, String>>,
        out: List<String>,
        idx: Int,
        total: Int,
        rawNasal: String,
    ): String {
        if (rawNasal == "̃") {
            val prevVow =
                out.lastOrNull()?.let { prev ->
                    listOf("ā", "ī", "ū", "e", "o").any(prev::endsWith)
                } == true
            return if (idx == total - 1 && prevVow) "n" else "̃"
        }
        val nxtC =
            if (idx + 1 < total && tokens[idx + 1].first in setOf("ca", "cv", "c_bare"))
                tokens[idx + 1].second
            else ""
        return when {
            listOf("p", "b", "m").any(nxtC::startsWith) -> "m"
            listOf("t", "d", "s", "c", "j", "l", "r").any(nxtC::startsWith) -> "n"
            nxtC.startsWith("ṭ") || nxtC.startsWith("ḍ") -> "ṇ"
            nxtC.startsWith("k") || nxtC.startsWith("g") -> "ṅ"
            idx == total - 1 -> "n"
            else -> "ṁ"
        }
    }

    val VERB_ENDINGS_HI: List<HiVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
            ऊंगा|1sg.m fut|per=1,num=sg,gen=m,tense=fut|hi:tense:FUT
            ऊंगी|1sg.f fut|per=1,num=sg,gen=f,tense=fut|hi:tense:FUT
            ूंगा|1sg.m fut|per=1,num=sg,gen=m,tense=fut|hi:tense:FUT
            ूंगी|1sg.f fut|per=1,num=sg,gen=f,tense=fut|hi:tense:FUT
            एंगे|pl/hon.m fut|num=pl,gen=m,tense=fut|hi:tense:FUT
            एंगी|pl/hon.f fut|num=pl,gen=f,tense=fut|hi:tense:FUT
            ेंगे|pl/hon.m fut|num=pl,gen=m,tense=fut|hi:tense:FUT
            ेंगी|pl/hon.f fut|num=pl,gen=f,tense=fut|hi:tense:FUT
            ोगे|2pl.m fut|per=2,gen=m,tense=fut|hi:tense:FUT
            ोगी|2pl.f fut|per=2,gen=f,tense=fut|hi:tense:FUT
            ओगे|2pl.m fut|per=2,gen=m,tense=fut|hi:tense:FUT
            एगा|3sg.m fut|per=3,num=sg,gen=m,tense=fut|hi:tense:FUT
            एगी|3sg.f fut|per=3,num=sg,gen=f,tense=fut|hi:tense:FUT
            ेगा|3sg.m fut|per=3,num=sg,gen=m,tense=fut|hi:tense:FUT
            ेगी|3sg.f fut|per=3,num=sg,gen=f,tense=fut|hi:tense:FUT
            इए|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            िये|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            िए|hon imp (आप)|mood=imp,polite=aap|hi:polite:aap_tum_tu
            ता|m.sg hab.|gen=m,num=sg,aspect=hab|hi:aspect:hab
            तीं|f.pl hab.|gen=f,num=pl,aspect=hab|hi:aspect:hab
            ती|f. hab.|gen=f,aspect=hab|hi:aspect:hab
            ते|m.pl/hon hab.|gen=m,num=pl,aspect=hab|hi:aspect:hab
            ने|obl. inf.|form=inf,case=obl|hi:form:NFIN_KAR
            नी|f. inf.|form=inf,gen=f|hi:form:NFIN_KAR
            ऊं|1sg subj.|per=1,num=sg,mood=subj|hi:mood:SBJV
            ूं|1sg subj.|per=1,num=sg,mood=subj|hi:mood:SBJV
            एं|pl/hon subj.|num=pl,mood=subj|hi:mood:SBJV
            ें|pl/hon subj.|num=pl,mood=subj|hi:mood:SBJV
            ओ|2pl imp (तुम)|mood=imp,polite=tum|hi:polite:aap_tum_tu
            ो|2pl imp (तुम)|mood=imp,polite=tum|hi:polite:aap_tum_tu
            या|m.sg pfv.|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            यी|f.sg pfv.|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            ये|m.pl pfv.|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            ा|m.sg pfv.|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            ीं|f.pl pfv.|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            ी|f.sg pfv.|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            े|m.pl pfv. / 3sg subj.|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            """
            )
            .map { c -> HiVerbEndingRule(c[0], c[1], V2GrammarPackEngine.parseFeatMap(c[2]), c[3]) }

    val FUSED_PRON_HI: Map<String, HiFusedPronSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            मैंने|pron|मैं|I (erg.)|मैं|ने|erg.|1sg erg|hi:postp:ne|hi:case:oblique
            तुमने|pron|तुम|you (erg.)|तुम|ने|erg.|2pl erg|hi:postp:ne|hi:polite:aap_tum_tu
            आपने|pron|आप|you (hon. erg.)|आप|ने|erg.|hon erg|hi:postp:ne|hi:polite:aap_tum_tu
            उसने|pron|वह|he / she (erg.)|उस|ने|erg.|3sg erg|hi:postp:ne|hi:case:oblique
            इसने|pron|यह|he / she / this (erg.)|इस|ने|erg.|3sg erg|hi:postp:ne|hi:case:oblique
            हमने|pron|हम|we (erg.)|हम|ने|erg.|1pl erg|hi:postp:ne|hi:case:oblique
            उन्होंने|pron|वह|they / he-she (hon. erg.)|उन्हों|ने|erg.|3pl erg|hi:postp:ne|hi:case:oblique
            इन्होंने|pron|यह|they / he-she (hon. erg.)|इन्हों|ने|erg.|3pl erg|hi:postp:ne|hi:case:oblique
            किसने|pron|कौन|who (erg.)|किस|ने|erg.|q erg|hi:postp:ne|hi:case:oblique
            जिसने|pron|जो|who (rel. erg.)|जिस|ने|erg.|rel erg|hi:postp:ne|hi:case:oblique
            मुझे|pron|मैं|to me / I (dat.)|मुझ|को|to/DO|1sg dat|hi:postp:ko|hi:case:oblique
            मुझको|pron|मैं|to me / me|मुझ|को|to/DO|1sg dat|hi:postp:ko|hi:case:oblique
            तुझे|pron|तू|to you (tu)|तुझ|को|to/DO|2sg dat|hi:postp:ko|hi:polite:aap_tum_tu
            तुम्हें|pron|तुम|to you / you|तुम|को|to/DO|2pl dat|hi:postp:ko|hi:polite:aap_tum_tu
            तुमको|pron|तुम|to you / you|तुम|को|to/DO|2pl dat|hi:postp:ko|hi:polite:aap_tum_tu
            आपको|pron|आप|to you (polite)|आप|को|to/DO|hon dat|hi:postp:ko|hi:polite:aap_tum_tu
            उसे|pron|वह|him / her / to him-her|उस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            उसको|pron|वह|him / her / to him-her|उस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            इसे|pron|यह|this / him / her (obj.)|इस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            इसको|pron|यह|this / him / her (obj.)|इस|को|to/DO|3sg dat|hi:postp:ko|hi:case:oblique
            हमें|pron|हम|to us / us|हम|को|to/DO|1pl dat|hi:postp:ko|hi:case:oblique
            हमको|pron|हम|to us / us|हम|को|to/DO|1pl dat|hi:postp:ko|hi:case:oblique
            उन्हें|pron|वह|them / to them|उन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            उनको|pron|वह|them / to them|उन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            इन्हें|pron|यह|them / these (obj.)|इन|को|to/DO|3pl dat|hi:postp:ko|hi:case:oblique
            किसे|pron|कौन|whom / to whom|किस|को|to/DO|q dat|hi:postp:ko|hi:case:oblique
            मुझसे|pron|मैं|from / with me|मुझ|से|from/with|1sg abl|hi:postp:loc_abl|hi:case:oblique
            तुमसे|pron|तुम|from / with you|तुम|से|from/with|2pl abl|hi:postp:loc_abl|hi:polite:aap_tum_tu
            आपसे|pron|आप|from / with you (hon.)|आप|से|from/with|hon abl|hi:postp:loc_abl|hi:polite:aap_tum_tu
            उससे|pron|वह|from / with him-her-it|उस|से|from/with|3sg abl|hi:postp:loc_abl|hi:case:oblique
            इससे|pron|यह|from / by this|इस|से|from/with|3sg abl|hi:postp:loc_abl|hi:case:oblique
            हमसे|pron|हम|from / with us|हम|से|from/with|1pl abl|hi:postp:loc_abl|hi:case:oblique
            सबसे|pron|सब|than all (superlative)|सब|से|than|superlative|hi:postp:loc_abl|hi:pos:adj
            उसमें|pron|वह|in it / in that|उस|में|in|3sg loc|hi:postp:loc_abl|hi:case:oblique
            इसमें|pron|यह|in this / in it|इस|में|in|3sg loc|hi:postp:loc_abl|hi:case:oblique
            जिसमें|pron|जो|in which|जिस|में|in|rel loc|hi:postp:loc_abl|hi:case:oblique
            मेरा|pron|मैं|my (m.sg)|मुझ|रा|poss. m.sg|1sg poss m|hi:postp:ka_ke_ki|hi:pron:core
            मेरी|pron|मैं|my (f.)|मुझ|री|poss. f.|1sg poss f|hi:postp:ka_ke_ki|hi:pron:core
            मेरे|pron|मैं|my (m.pl/obl)|मुझ|रे|poss. m.obl|1sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            तेरा|pron|तू|your (tu, m.sg)|तुझ|रा|poss. m.sg|2sg poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तेरी|pron|तू|your (tu, f.)|तुझ|री|poss. f.|2sg poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तेरे|pron|तू|your (tu, m.obl)|तुझ|रे|poss. m.obl|2sg poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारा|pron|तुम|your (m.sg)|तुम|हारा|poss. m.sg|2pl poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारी|pron|तुम|your (f.)|तुम|हारी|poss. f.|2pl poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            तुम्हारे|pron|तुम|your (m.pl/obl)|तुम|हारे|poss. m.obl|2pl poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपका|pron|आप|your (polite, m.sg)|आप|का|poss. m.sg|hon poss m|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपकी|pron|आप|your (polite, f.)|आप|की|poss. f.|hon poss f|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            आपके|pron|आप|your (polite, m.obl/pl)|आप|के|poss. m.obl|hon poss obl|hi:postp:ka_ke_ki|hi:polite:aap_tum_tu
            उसका|pron|वह|his / her / its (m.sg)|उस|का|poss. m.sg|3sg poss m|hi:postp:ka_ke_ki|hi:case:oblique
            उसकी|pron|वह|his / her / its (f.)|उस|की|poss. f.|3sg poss f|hi:postp:ka_ke_ki|hi:case:oblique
            उसके|pron|वह|his / her (m.obl/pl)|उस|के|poss. m.obl|3sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            इसका|pron|यह|its / his / her (m.sg)|इस|का|poss. m.sg|3sg poss m|hi:postp:ka_ke_ki|hi:case:oblique
            इसकी|pron|यह|its / his / her (f.)|इस|की|poss. f.|3sg poss f|hi:postp:ka_ke_ki|hi:case:oblique
            इसके|pron|यह|its / his / her (m.obl)|इस|के|poss. m.obl|3sg poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            हमारा|pron|हम|our (m.sg)|हम|आरा|poss. m.sg|1pl poss m|hi:postp:ka_ke_ki|hi:pron:core
            हमारी|pron|हम|our (f.)|हम|आरी|poss. f.|1pl poss f|hi:postp:ka_ke_ki|hi:pron:core
            हमारे|pron|हम|our (m.pl/obl)|हम|आरे|poss. m.obl|1pl poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            उनका|pron|वह|their (m.sg)|उन|का|poss. m.sg|3pl poss m|hi:postp:ka_ke_ki|hi:case:oblique
            उनकी|pron|वह|their (f.)|उन|की|poss. f.|3pl poss f|hi:postp:ka_ke_ki|hi:case:oblique
            उनके|pron|वह|their (m.pl/obl)|उन|के|poss. m.obl|3pl poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            उनमें|pron|वह|among / in them|उन|में|in|3pl loc|hi:postp:loc_abl|hi:case:oblique
            इनमें|pron|यह|among / in these|इन|में|in|3pl loc|hi:postp:loc_abl|hi:case:oblique
            जिनमें|pron|जो|in which (pl.)|जिन|में|in|rel.pl loc|hi:postp:loc_abl|hi:case:oblique
            जिन्हें|pron|जो|whom (rel. pl.)|जिन|को|to/DO|rel.pl dat|hi:postp:ko|hi:case:oblique
            जिनको|pron|जो|whom (rel. pl.)|जिन|को|to/DO|rel.pl dat|hi:postp:ko|hi:case:oblique
            जिसका|pron|जो|whose (m.sg)|जिस|का|poss. m.sg|rel poss m|hi:postp:ka_ke_ki|hi:case:oblique
            जिसकी|pron|जो|whose (f.)|जिस|की|poss. f.|rel poss f|hi:postp:ka_ke_ki|hi:case:oblique
            जिसके|pron|जो|whose (m.obl/pl)|जिस|के|poss. m.obl|rel poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            जिनका|pron|जो|whose (pl. m.sg)|जिन|का|poss. m.sg|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            जिनकी|pron|जो|whose (pl. f.)|जिन|की|poss. f.|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            जिनके|pron|जो|whose (pl. m.obl)|जिन|के|poss. m.obl|rel.pl poss|hi:postp:ka_ke_ki|hi:case:oblique
            किसका|pron|कौन|whose? (m.sg)|किस|का|poss. m.sg|q poss m|hi:postp:ka_ke_ki|hi:case:oblique
            किसकी|pron|कौन|whose? (f.)|किस|की|poss. f.|q poss f|hi:postp:ka_ke_ki|hi:case:oblique
            किसके|pron|कौन|whose? (m.obl/pl)|किस|के|poss. m.obl|q poss obl|hi:postp:ka_ke_ki|hi:case:oblique
            """
            )
            .associate { c ->
                c[0] to HiFusedPronSpec(c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9])
            }

    val IRREG_VERBS_HI: Map<String, HiIrregVerbSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            हूं|होना|aux|am|1sg pres|per=1,num=sg,tense=pres|hi:verb:copula
            है|होना|aux|is|3sg pres|per=3,num=sg,tense=pres|hi:verb:copula
            हो|होना|aux|are (तुम) / be|2pl pres / subj|per=2,tense=pres|hi:verb:copula
            हैं|होना|aux|are (pl. / आप)|pl / hon pres|num=pl,tense=pres|hi:verb:copula
            था|होना|aux|was (m.sg)|m.sg past|gen=m,num=sg,tense=past|hi:verb:copula
            थी|होना|aux|was (f.sg)|f.sg past|gen=f,num=sg,tense=past|hi:verb:copula
            थे|होना|aux|were (m.pl / आप)|m.pl past|gen=m,num=pl,tense=past|hi:verb:copula
            थीं|होना|aux|were (f.pl)|f.pl past|gen=f,num=pl,tense=past|hi:verb:copula
            होगा|होना|aux|will be (m.sg)|m.sg fut|gen=m,num=sg,tense=fut|hi:tense:FUT
            होगी|होना|aux|will be (f.)|f. fut|gen=f,tense=fut|hi:tense:FUT
            होंगे|होना|aux|will be (m.pl/hon)|m.pl fut|gen=m,num=pl,tense=fut|hi:tense:FUT
            हुआ|होना|verb|happened / became (m.)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            हुई|होना|verb|happened / became (f.)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            हुए|होना|verb|happened / became (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            होता|होना|verb|is / happens (m.sg)|m.sg hab|gen=m,num=sg,aspect=hab|hi:aspect:hab
            होती|होना|verb|is / happens (f.)|f. hab|gen=f,aspect=hab|hi:aspect:hab
            होते|होना|verb|are / happen (m.pl)|m.pl hab|gen=m,num=pl,aspect=hab|hi:aspect:hab
            कहा|कहना|verb|said / told (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            कही|कहना|verb|said / told (f.)|f. pfv|gen=f,aspect=pfv|hi:aspect:pfv
            कर|करना|verb|having ~ed / do|stem / conv|form=stem|hi:form:NFIN_KAR
            दी|देना|verb|gave (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            दीं|देना|verb|gave (f.pl)|f.pl pfv|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            ली|लेना|verb|took (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            किया|करना|verb|did / made (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            किए|करना|verb|did / made (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            किये|करना|verb|did / made (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            कीजिए|करना|verb|please do (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            कीजिये|करना|verb|please do (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            करो|करना|verb|do! (तुम)|2pl imp|mood=imp,polite=tum|hi:polite:aap_tum_tu
            गया|जाना|verb|went / completion (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            गई|जाना|verb|went / completion (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            गयी|जाना|verb|went / completion (f.sg)|f.sg pfv|gen=f,num=sg,aspect=pfv|hi:aspect:pfv
            गए|जाना|verb|went / completion (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            गये|जाना|verb|went / completion (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            गईं|जाना|verb|went (f.pl)|f.pl pfv|gen=f,num=pl,aspect=pfv|hi:aspect:pfv
            जाइए|जाना|verb|please go (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            दिया|देना|verb|gave (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            दिए|देना|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            दिये|देना|verb|gave (m.pl)|m.pl pfv|gen=m,num=pl,aspect=pfv|hi:aspect:pfv
            दीजिए|देना|verb|please give (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            दो|देना|verb|give! (तुम) / two|2pl imp|mood=imp,polite=tum|hi:verb:vector
            लिया|लेना|verb|took (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            लीजिए|लेना|verb|please take (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            लो|लेना|verb|take! (तुम)|2pl imp|mood=imp,polite=tum|hi:verb:vector
            पिया|पीना|verb|drank (m.sg)|m.sg pfv|gen=m,num=sg,aspect=pfv|hi:aspect:pfv
            पी|पीना|verb|drank (f.) / drink|f. pfv|gen=f,aspect=pfv|hi:aspect:pfv
            आइए|आना|verb|please come (आप)|hon imp|mood=imp,polite=aap|hi:polite:aap_tum_tu
            रहा|रहना|aux|progressive ~ing (m.sg)|m.sg prog|gen=m,num=sg,aspect=prog|hi:aspect:prog
            रही|रहना|aux|progressive ~ing (f.)|f. prog|gen=f,aspect=prog|hi:aspect:prog
            रहे|रहना|aux|progressive ~ing (m.pl/hon)|m.pl prog|gen=m,num=pl,aspect=prog|hi:aspect:prog
            सकता|सकना|aux|can (m.sg)|m.sg modal|gen=m,num=sg,modal=can|hi:verb:modal
            सकती|सकना|aux|can (f.)|f. modal|gen=f,modal=can|hi:verb:modal
            सकते|सकना|aux|can (m.pl/hon)|m.pl modal|gen=m,num=pl,modal=can|hi:verb:modal
            सकूं|सकना|aux|may be able (1sg)|1sg subj modal|per=1,modal=can|hi:verb:modal
            सके|सकना|aux|may be able (3sg)|3sg subj modal|modal=can|hi:verb:modal
            चुका|चुकना|aux|already finished (m.sg)|m.sg completive|gen=m,aspect=pfv|hi:verb:modal
            चुकी|चुकना|aux|already finished (f.)|f. completive|gen=f,aspect=pfv|hi:verb:modal
            चुके|चुकना|aux|already finished (m.pl)|m.pl completive|gen=m,num=pl,aspect=pfv|hi:verb:modal
            पड़ता|पड़ना|aux|have to (m.sg)|compulsion|gen=m|hi:verb:compulsion
            पड़ा|पड़ना|aux|had to / fell (m.sg)|m.sg pfv|gen=m,aspect=pfv|hi:verb:compulsion
            पड़ेगा|पड़ना|aux|will have to (m.sg)|m.sg fut|tense=fut|hi:verb:compulsion
            चाहिए|चाहिए|aux|need / should|modal|modal=should|hi:verb:compulsion
            """
            )
            .associate { c ->
                c[0] to
                    HiIrregVerbSpec(
                        c[1],
                        c[2],
                        c[3],
                        c[4],
                        V2GrammarPackEngine.parseFeatMap(c[5]),
                        c[6],
                    )
            }

    val CLOSED_HI: Map<String, HiClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            ने|prep|ने|ergative subj.|erg|hi:postp:ne
            को|prep|को|to / DO / dat.|acc/dat|hi:postp:ko
            का|prep|का|of / ’s (m.sg)|poss m.sg|hi:postp:ka_ke_ki
            के|prep|का|of / ’s (m.pl/obl)|poss m.obl|hi:postp:ka_ke_ki
            की|prep|का|of / ’s (f.)|poss f.|hi:postp:ka_ke_ki
            में|prep|में|in / inside|loc|hi:postp:loc_abl
            पर|prep|पर|on / at (or but)|loc|hi:postp:loc_abl
            पे|prep|पर|on / at (spoken)|loc spoken|hi:postp:loc_abl
            से|prep|से|from / with / than|abl/ins|hi:postp:loc_abl
            तक|prep|तक|until / up to||hi:postp:loc_abl
            लिए|prep|लिए|for (के लिए)|postp|hi:postp:compound
            लिये|prep|लिए|for (के लिए)|postp|hi:postp:compound
            साथ|prep|साथ|with / together|postp|hi:postp:compound
            बाद|prep|बाद|after (के बाद)|postp|hi:postp:compound
            पहले|prep|पहले|before / first|postp/adv|hi:postp:compound
            पास|prep|पास|near / have (के पास)|postp|hi:postp:compound
            बारे|prep|बारे|about (के बारे में)|postp|hi:postp:compound
            बिना|prep|बिना|without|postp|hi:postp:compound
            द्वारा|prep|द्वारा|by / through|postp|hi:postp:compound
            वाला|prep|वाला|one with / about to (m.)|m.sg|hi:form:NFIN_KAR
            वाले|prep|वाला|ones with / about to (m.pl/obl)|m.pl/obl|hi:form:NFIN_KAR
            वाली|prep|वाला|one with / about to (f.)|f.|hi:form:NFIN_KAR
            मैं|pron|मैं|I|1sg|hi:pron:core
            हम|pron|हम|we|1pl|hi:pron:core
            तू|pron|तू|you (intimate)|2sg tu|hi:polite:aap_tum_tu
            तुम|pron|तुम|you (familiar)|2pl tum|hi:polite:aap_tum_tu
            आप|pron|आप|you (respectful)|hon aap|hi:polite:aap_tum_tu
            यह|pron|यह|this / he / she / it|3sg near|hi:pron:core
            वह|pron|वह|that / he / she|3sg far|hi:pron:core
            ये|pron|यह|these / this / they|near|hi:pron:core
            वे|pron|वह|they / those|3pl far|hi:pron:core
            वो|pron|वह|he / she / that / they (spoken)|spoken|hi:pron:core
            इस|det|यह|this / him-her (obl.)|sg obl|hi:case:oblique
            उस|det|वह|that / him-her (obl.)|sg obl|hi:case:oblique
            इन|det|यह|these / them (obl. pl.)|pl obl|hi:case:oblique
            उन|det|वह|those / them (obl. pl.)|pl obl|hi:case:oblique
            किस|det|कौन|which / whom (obl.)|q obl|hi:case:oblique
            जिस|pron|जो|which / whom (rel. obl.)|rel obl|hi:case:oblique
            अपना|pron|अपना|one’s own (m.sg)|refl m.sg|hi:pron:core
            अपनी|pron|अपना|one’s own (f.)|refl f.|hi:pron:core
            अपने|pron|अपना|one’s own (m.pl/obl)|refl m.obl|hi:pron:core
            कौन|pron|कौन|who|q|hi:pron:core
            क्या|part|क्या|yes/no Q? · what?|q|hi:part:focus_neg
            जो|pron|जो|who / which (rel.)|rel|hi:pron:core
            कोई|det|कोई|someone / any|indef|hi:pron:core
            किसी|pron|कोई|someone / any (obl.)|indef obl|hi:case:oblique
            कुछ|det|कुछ|some / something|indef|hi:pron:core
            सब|pron|सब|all / everyone||hi:pron:core
            नहीं|part|नहीं|not / no|neg|hi:part:focus_neg
            मत|part|मत|don’t! (imperative)|neg imp|hi:part:focus_neg
            न|part|न|not / right?|neg|hi:part:focus_neg
            भी|part|भी|also / too / even|focus|hi:part:focus_neg
            ही|part|ही|only / right (emphatic)|focus|hi:part:focus_neg
            तो|part|तो|as for (topic) / then|topic|hi:part:focus_neg
            जी|part|जी|respect marker / yes|honorific|hi:polite:aap_tum_tu
            और|conj|और|and / more||hi:conj:core
            लेकिन|conj|लेकिन|but||hi:conj:core
            मगर|conj|मगर|but||hi:conj:core
            या|conj|या|or||hi:conj:core
            कि|conj_sub|कि|that||hi:conj:core
            क्योंकि|conj_sub|क्योंकि|because||hi:conj:core
            अगर|conj_sub|अगर|if||hi:conj:core
            जब|conj_sub|जब|when||hi:conj:core
            तब|adv|तब|then||hi:pos:adv
            अब|adv|अब|now||hi:pos:adv
            अभी|adv|अभी|right now / still|अब+ही|hi:part:focus_neg
            यहाँ|adv|यहाँ|here||hi:pos:adv
            यहां|adv|यहाँ|here||hi:pos:adv
            वहाँ|adv|वहाँ|there||hi:pos:adv
            वहां|adv|वहाँ|there||hi:pos:adv
            कहाँ|adv|कहाँ|where|q|hi:pos:adv
            कहां|adv|कहाँ|where|q|hi:pos:adv
            कब|adv|कब|when?|q|hi:pos:adv
            क्यों|adv|क्यों|why?|q|hi:pos:adv
            कैसे|adv|कैसे|how?|q|hi:pos:adv
            कैसा|adj|कैसा|how / what kind (m.)|q|hi:pos:adj
            कैसी|adj|कैसा|how / what kind (f.)|q|hi:pos:adj
            बहुत|adv|बहुत|very / many||hi:pos:adv
            थोड़ा|adj|थोड़ा|a little (m.)|m.sg|hi:pos:adj
            थोड़ी|adj|थोड़ा|a little (f.)|f.|hi:pos:adj
            कल|adv|कल|yesterday / tomorrow||hi:pos:adv
            आज|adv|आज|today||hi:pos:adv
            फिर|adv|फिर|again / then||hi:pos:adv
            जल्दी|adv|जल्दी|quickly / early||hi:pos:adv
            जरूर|adv|ज़रूर|definitely / surely||hi:pos:adv
            बिल्कुल|adv|बिल्कुल|absolutely / completely||hi:pos:adv
            शायद|adv|शायद|maybe / perhaps|(+ subj.)|hi:mood:SBJV
            कृपया|adv|कृपया|please / kindly|formal|hi:polite:aap_tum_tu
            एक|det|एक|one / a||hi:pos:propn_num
            तीन|num|तीन|three||hi:pos:propn_num
            चार|num|चार|four||hi:pos:propn_num
            पांच|num|पाँच|five||hi:pos:propn_num
            दस|num|दस|ten||hi:pos:propn_num
            गरम|adj|गरम|hot / warm||hi:pos:adj
            पूरा|adj|पूरा|full / complete (m.sg)|m.sg|hi:pos:adj
            पूरी|adj|पूरा|full / complete (f.)|f.|hi:pos:adj
            पूरे|adj|पूरा|full / complete (m.pl/obl)|m.pl/obl|hi:pos:adj
            जबर्दस्त|adj|ज़बरदस्त|tremendous / awesome||hi:pos:adj
            अधिकतर|det|अधिकतर|most / majority||hi:pos:adj
            कई|det|कई|several / many||hi:pos:adj
            जैसा|adj|जैसा|like / such as (m.)|m.sg|hi:pos:adj
            जैसी|adj|जैसा|like / such as (f.)|f.|hi:pos:adj
            जैसे|prep|जैसा|like / such as||hi:postp:loc_abl
            """
            )
            .associate { c -> c[0] to HiClosedSpec(c[1], c[2], c[3], c[4], c[5]) }

    val SENT_END_PUNCTS_HI = setOf("।", "॥", ".", "!", "?", "\"", "“")
    val CLAUSE_RESET_PUNCTS_HI = setOf("।", "॥", ".", "!", "?")
    val COMPOUND_POSTP_TAILS_HI =
        setOf(
            "लिए",
            "लिये",
            "साथ",
            "बाद",
            "पहले",
            "पास",
            "बारे",
            "बिना",
            "द्वारा",
            "संबंध",
            "तरफ",
            "वजह",
            "खिलाफ",
            "अलावा",
            "नीचे",
            "ऊपर",
            "सामने",
            "पीछे",
            "अंदर",
            "बाहर",
        )
    val POSTPOSITIONS_HI = setOf("ने", "को", "का", "के", "की", "में", "पर", "पे", "से", "तक")
    val VECTOR_LEMMAS_HI = setOf("जाना", "लेना", "देना", "पड़ना", "डालना", "बैठना")
    val MODAL_LEMMAS_HI = setOf("सकना", "पाना", "चुकना")

    fun humanHiFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("OBL" in parts) {
            f["case"] = "obl"
            cards += "hi:case:oblique"
        }
        if ("NFIN" in parts) {
            cards += "hi:form:NFIN_KAR"
            f["form"] = "inf"
            return Triple(f, cards, "infinitive")
        }
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "hi:polite:aap_tum_tu"
        } else if ("SBJV" in parts) {
            f["mood"] = "subj"
            cards += "hi:mood:SBJV"
        }
        when {
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "hi:tense:FUT"
            }
            "PROG" in parts -> {
                f["aspect"] = "prog"
                cards += "hi:aspect:prog"
            }
            "HAB" in parts || "IPFV" in parts -> {
                f["aspect"] = "hab"
                cards += "hi:aspect:hab"
            }
            "PFV" in parts || "PST" in parts -> {
                f["aspect"] = "pfv"
                cards += "hi:aspect:pfv"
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
