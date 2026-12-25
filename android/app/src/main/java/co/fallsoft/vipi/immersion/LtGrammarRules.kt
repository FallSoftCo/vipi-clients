package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

internal data class LtClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val cardId: String,
)

internal data class LtNounEndingRule(
    val suffix: String,
    val restores: List<String>,
    val caseCode: String,
    val gloss: String,
    val cardId: String,
)

internal data class LtVerbEndingRule(
    val suffix: String,
    val restores: List<String>,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class LtReflTailRule(
    val suffix: String,
    val restoreV: String,
    val directEnds: List<String>,
)

internal data class LtFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Declarative Lithuanian (`lt`) 7-case declensions, pitch-accent stripper, mobile reflexive
 * `-s(i)-`, `ne-/nebe-` negation, participles, and UniMorph feature decoders.
 */
internal object LtGrammarRules {
    val TOKEN_RE_LT =
        Regex(
            """[A-Za-zĄČĘĖĮŠŲŪŽąčęėįšųūž]++(?:-[A-Za-zĄČĘĖĮŠŲŪŽąčęėįšųūž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]+$""")
    val SENT_END_PUNCTS: Set<String> = setOf(".", "!", "?")

    val LT_VERBAL_PREFIXES: List<String> =
        listOf(
            "nebe",
            "tebe",
            "ap",
            "api",
            "at",
            "ati",
            "į",
            "iš",
            "nu",
            "pa",
            "par",
            "per",
            "pra",
            "pri",
            "su",
            "už",
        )

    val LT_ASPECT_PREFIXES: List<String> =
        listOf("ap", "at", "į", "iš", "nu", "pa", "par", "per", "pra", "pri", "su", "už")

    val LT_INFIX_PREFIXES: List<String> = listOf("ne", "nebe") + LT_VERBAL_PREFIXES

    val LT_NEG_CLOSED: Set<String> = setOf("ne", "nėra", "nebėra", "nebuvo", "nebus")

    val LT_REFL_TAIL_RULES: List<LtReflTailRule> =
        listOf(
            LtReflTailRule("iuosi", "iu", listOf("tis", "ėtis", "ytis")),
            LtReflTailRule("uosi", "u", listOf("tis", "otis", "autis")),
            LtReflTailRule("iesi", "i", listOf("tis", "ėtis", "ytis")),
            LtReflTailRule("asi", "a", listOf("tis", "ytis", "otis")),
            LtReflTailRule("isi", "i", listOf("ėtis", "ytis", "tis")),
            LtReflTailRule("osi", "o", listOf("ytis", "otis", "tis")),
            LtReflTailRule("amės", "ame", listOf("tis", "ėtis")),
            LtReflTailRule("atės", "ate", listOf("tis", "ėtis")),
            LtReflTailRule("tis", "ti", listOf("tis")),
        )

    val LT_DIMINUTIVES: List<Pair<String, List<String>>> =
        listOf(
            "ėlė" to listOf("ė", "a"),
            "ėlę" to listOf("ė", "a"),
            "elis" to listOf("as", "is"),
            "elį" to listOf("as", "is"),
            "ukas" to listOf("as", "is"),
            "ytė" to listOf("a", "ė"),
        )

    val LT_NOUN_ENDINGS: List<LtNounEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                iuose|ias,ys,is|loc_pl|in (loc. pl.)|lt:c:ins_loc
                uose|as,us|loc_pl|in (loc. pl.)|lt:c:ins_loc
                ose|a|loc_pl|in (loc. pl.)|lt:c:ins_loc
                ėse|ė|loc_pl|in (loc. pl.)|lt:c:ins_loc
                iais|ias,ys,is|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                omis|a|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                ėmis|ė|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                imis|is|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                umis|us|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                ais|as|ins_pl|with/by (ins. pl.)|lt:c:ins_loc
                iams|ias,ys,is|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                ams|as|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                oms|a|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                ėms|ė|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                ims|is|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                ums|us|dat_pl|to/for (dat. pl.)|lt:c:dat_acc
                yje|is,ys|loc|in / at (loc.)|lt:c:ins_loc
                uje|us,ius|loc|in / at (loc.)|lt:c:ins_loc
                oje|a|loc|in / at (loc.)|lt:c:ins_loc
                ėje|ė|loc|in / at (loc.)|lt:c:ins_loc
                iui|ias,ys,is,ius|dat|to/for (dat.)|lt:c:dat_acc
                ui|as,us|dat|to/for (dat.)|lt:c:dat_acc
                ai|a,as|dat_voc|to (dat.) / nom.pl. / voc.!|lt:c:dat_acc
                ei|ė,is|dat|to/for (dat.)|lt:c:dat_acc
                aus|us|gen|of (gen.)|lt:c:gen
                io|ias,ys,is|gen|of (gen.)|lt:c:gen
                os|a|gen|of (gen.) / nom.pl.|lt:c:gen
                ės|ė|gen|of (gen.) / nom.pl.|lt:c:gen
                iu|ias,ys,is,ius|ins|by/with (ins.)|lt:c:ins_loc
                us|as,us|acc_pl|acc. pl.|lt:c:dat_acc
                as|a,as|acc_pl|acc. pl. / nom.|lt:c:nom_voc
                es|ė,is|acc_pl|acc. pl.|lt:c:dat_acc
                ią|ia|acc|direct obj. (acc.)|lt:c:dat_acc
                ą|as,a|acc|direct obj. (acc.)|lt:c:dat_acc
                ę|ė|acc|direct obj. (acc.)|lt:c:dat_acc
                į|is,ys|acc|direct obj. (acc.)|lt:c:dat_acc
                ų|as,a,ė,is,ys,us|gen_pl|of (gen. pl.) / acc.|lt:c:gen
                o|as|gen|of (gen.)|lt:c:gen
                u|as|ins|by/with (ins.)|lt:c:ins_loc
                e|as,ė|loc_voc|in (loc.) / voc.!|lt:c:nom_voc
                i|is|voc|vocative!|lt:c:nom_voc
                """
            )
            .map { p -> LtNounEndingRule(p[0], p[1].split(','), p[2], p[3], p[4]) }

    val LT_VERB_ENDINGS: List<LtVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                davome|ti,ėti,yti,oti|1pl freq. past (used to)|lt:v:pres_past|per=1,num=pl,tense=past_hab
                davote|ti,ėti,yti,oti|2pl freq. past (used to)|lt:v:pres_past|per=2,num=pl,tense=past_hab
                davau|ti,ėti,yti,oti|1sg freq. past (used to)|lt:v:pres_past|per=1,num=sg,tense=past_hab
                davai|ti,ėti,yti,oti|2sg freq. past (used to)|lt:v:pres_past|per=2,num=sg,tense=past_hab
                davo|ti,ėti,yti,oti|3rd freq. past (used to)|lt:v:pres_past|per=3,tense=past_hab
                tumėte|ti,ėti,yti,oti|2pl cond. (would)|lt:v:fut_cond_imp|per=2,num=pl,mood=cond
                tume|ti,ėti,yti,oti|1pl cond. (would)|lt:v:fut_cond_imp|per=1,num=pl,mood=cond
                čiau|ti,ėti,yti,oti|1sg cond. (would)|lt:v:fut_cond_imp|per=1,num=sg,mood=cond
                tum|ti,ėti,yti,oti|2sg cond. (would)|lt:v:fut_cond_imp|per=2,num=sg,mood=cond
                tų|ti,ėti,yti,oti|3rd cond. (would)|lt:v:fut_cond_imp|per=3,mood=cond
                sime|ti,ėti,yti,oti|1pl future|lt:v:fut_cond_imp|per=1,num=pl,tense=fut
                site|ti,ėti,yti,oti|2pl future|lt:v:fut_cond_imp|per=2,num=pl,tense=fut
                siu|ti,ėti,yti,oti|1sg future|lt:v:fut_cond_imp|per=1,num=sg,tense=fut
                damas|ti,ėti,yti,oti|while ~ing (m.sg. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,gen=m
                dama|ti,ėti,yti,oti|while ~ing (f.sg. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,gen=f
                dami|ti,ėti,yti,oti|while ~ing (m.pl. half-ptcp)|lt:v:ptcp_pass_evid|form=half_ptcp,num=pl
                antis|ti,ėti,auti|pres. active ptcp|lt:v:ptcp_pass_evid|form=ptcp_act,tense=pres
                anti|ti,ėti,auti|pres. active ptcp (f.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=pres
                omas|yti,ti|pres. passive ptcp|lt:v:ptcp_pass_evid|voice=pass,tense=pres
                oma|yti,ti|pres. passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=pres
                amas|ti,ėti|pres. passive ptcp|lt:v:ptcp_pass_evid|voice=pass,tense=pres
                ama|ti,ėti|pres. passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=pres
                tas|ti|past passive ptcp (m.)|lt:v:ptcp_pass_evid|voice=pass,tense=past
                ta|ti|past passive ptcp (f./n.)|lt:v:ptcp_pass_evid|voice=pass,tense=past
                kite|ti,ėti,yti,oti|2pl/polite imperative|lt:v:fut_cond_imp|per=2,num=pl,mood=imp
                kime|ti,ėti,yti,oti|1pl imperative (let’s!)|lt:v:fut_cond_imp|per=1,num=pl,mood=imp
                ame|ti,ėti|1pl pres.|lt:v:pres_past|per=1,num=pl,tense=pres
                ate|ti,ėti|2pl pres.|lt:v:pres_past|per=2,num=pl,tense=pres
                ome|yti,oti,ti|1pl pres./past|lt:v:pres_past|per=1,num=pl
                ote|yti,oti,ti|2pl pres./past|lt:v:pres_past|per=2,num=pl
                ėme|ti,ėti,yti|1pl past|lt:v:pres_past|per=1,num=pl,tense=past
                ėte|ti,ėti,yti|2pl past|lt:v:pres_past|per=2,num=pl,tense=past
                ęs|ti,ėti|past active ptcp (m.sg.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=past
                usi|ti,ėti|past active ptcp (f.sg.)|lt:v:ptcp_pass_evid|form=ptcp_act,tense=past
                iau|yti,oti,ėti,ti|1sg past|lt:v:pres_past|per=1,num=sg,tense=past
                iu|ėti,yti,ti|1sg pres.|lt:v:pres_past|per=1,num=sg,tense=pres
                au|yti,oti,ti,ėti|1sg pres./past|lt:v:pres_past|per=1,num=sg
                k|ti,ėti,yti,oti|2sg imperative!|lt:v:fut_cond_imp|per=2,num=sg,mood=imp
                """
            )
            .map { p ->
                LtVerbEndingRule(
                    p[0],
                    p[1].split(','),
                    p[2],
                    p[3],
                    V2GrammarPackEngine.parseFeatMap(p[4]),
                )
            }

    val CLOSED_LT: Map<String, LtClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                esu|aux|būti|I am|lt:v:pres_past
                esi|aux|būti|you are|lt:v:pres_past
                yra|aux|būti|is / are / exists|lt:v:pres_past
                esame|aux|būti|we are|lt:v:pres_past
                esate|aux|būti|you (pl./polite) are|lt:v:pres_past
                buvo|aux|būti|was / were|lt:v:pres_past
                buvau|aux|būti|I was|lt:v:pres_past
                bus|aux|būti|will be|lt:v:fut_cond_imp
                būsiu|aux|būti|I will be|lt:v:fut_cond_imp
                būtų|aux|būti|would be|lt:v:fut_cond_imp
                būti|aux|būti|to be|lt:v:pres_past
                nėra|aux|būti|is not / there isn’t (+ gen.)|lt:v:neg_ne
                nebėra|aux|būti|there is no longer (+ gen.)|lt:v:neg_ne
                nebuvo|aux|būti|was not|lt:v:neg_ne
                nebus|aux|būti|will not be|lt:v:neg_ne
                ar|part|ar|Q? / whether / or|lt:pos:conj_q
                ne|part|ne|no / not|lt:v:neg_ne
                taip|adv|taip|yes / so / thus|lt:pos:conj_q
                tarsi|part|tarsi|as if / seemingly|lt:pos:conj_q
                nors|conj_sub|nors|although / even|lt:pos:conj_q
                vėliau|adv|vėliau|later|lt:pos:adj_adv_num
                namuose|noun|namai|at home (loc. pl.)|lt:c:ins_loc
                galima|adj|galimas|possible / one may (n.)|lt:pos:adj_adv_num
                to|det|tas|of that (gen.)|lt:c:gen
                tą|det|tas|that (acc.)|lt:c:dat_acc
                toks|det|toks|such (m.)|lt:pos:pron_det
                juos|pron|jis|them (m. acc.)|lt:c:dat_acc
                tik|part|tik|only / just|lt:pos:conj_q
                net|part|net|even|lt:pos:conj_q
                dar|part|dar|still / yet / more|lt:pos:conj_q
                jau|part|jau|already|lt:pos:conj_q
                gal|part|gal|maybe / perhaps|lt:pos:conj_q
                ir|conj|ir|and / also|lt:pos:conj_q
                o|conj|o|whereas / and|lt:pos:conj_q
                bet|conj|bet|but / however|lt:pos:conj_q
                arba|conj|arba|or|lt:pos:conj_q
                kad|conj_sub|kad|that / so that|lt:pos:conj_q
                jog|conj_sub|jog|that|lt:pos:conj_q
                nes|conj_sub|nes|because|lt:pos:conj_q
                kai|conj_sub|kai|when|lt:pos:conj_q
                jei|conj_sub|jei|if|lt:pos:conj_q
                jeigu|conj_sub|jeigu|if|lt:pos:conj_q
                kaip|conj_sub|kaip|how / like / as|lt:pos:conj_q
                nei|conj_sub|nei|than / nor|lt:pos:conj_q
                į|prep|į|into / to (+ acc.)|lt:pos:prep
                iš|prep|iš|out of / from (+ gen.)|lt:pos:prep
                su|prep|su|with (+ ins.)|lt:pos:prep
                apie|prep|apie|about (+ acc.)|lt:pos:prep
                nuo|prep|nuo|from / since (+ gen.)|lt:pos:prep
                iki|prep|iki|until / see ya (+ gen.)|lt:pos:prep
                be|prep|be|without (+ gen.)|lt:pos:prep
                prie|prep|prie|at / near (+ gen.)|lt:pos:prep
                per|prep|per|through / during (+ acc.)|lt:pos:prep
                už|prep|už|behind / for|lt:pos:prep
                dėl|prep|dėl|because of / for (+ gen.)|lt:pos:prep
                pas|prep|pas|at/to someone’s (+ acc.)|lt:pos:prep
                ant|prep|ant|on top of (+ gen.)|lt:pos:prep
                po|prep|po|after / under / each|lt:pos:prep
                aš|pron|aš|I|lt:pos:pron_det
                mano|pron|aš|my|lt:c:gen
                man|pron|aš|to me (dat.)|lt:c:dat_acc
                mane|pron|aš|me (acc.)|lt:c:dat_acc
                manimi|pron|aš|with me (ins.)|lt:c:ins_loc
                tu|pron|tu|you (2sg)|lt:pos:pron_det
                tavo|pron|tu|your (2sg)|lt:c:gen
                tau|pron|tu|to you (dat.)|lt:c:dat_acc
                tave|pron|tu|you (acc.)|lt:c:dat_acc
                tavimi|pron|tu|with you (ins.)|lt:c:ins_loc
                jis|pron|jis|he / it (m.)|lt:pos:pron_det
                ji|pron|jis|she / it (f.)|lt:pos:pron_det
                jo|pron|jis|his / its|lt:c:gen
                jos|pron|jis|her / their (f.)|lt:c:gen
                jam|pron|jis|to him|lt:c:dat_acc
                jai|pron|jis|to her|lt:c:dat_acc
                jie|pron|jis|they (m.)|lt:pos:pron_det
                jų|pron|jis|their|lt:c:gen
                jiems|pron|jis|to them|lt:c:dat_acc
                mes|pron|mes|we|lt:pos:pron_det
                mūsų|pron|mes|our|lt:c:gen
                mums|pron|mes|to us|lt:c:dat_acc
                jūs|pron|jūs|you (2pl / polite)|lt:pos:pron_det
                jūsų|pron|jūs|your (2pl / polite)|lt:c:gen
                jums|pron|jūs|to you (2pl / polite)|lt:c:dat_acc
                savo|pron|savęs|one’s own (refl. poss.)|lt:pos:pron_det
                tai|pron|tas|that / it|lt:pos:pron_det
                šis|det|šis|this (m.)|lt:pos:pron_det
                ši|det|šis|this (f.)|lt:pos:pron_det
                šių|det|šis|of these|lt:c:gen
                tas|det|tas|that (m.)|lt:pos:pron_det
                kuris|det|kuris|which / who|lt:pos:pron_det
                kas|pron|kas|who / what|lt:pos:pron_det
                ką|pron|kas|what / whom (acc.)|lt:c:dat_acc
                nieko|pron|niekas|nothing (gen.)|lt:c:gen
                viskas|pron|viskas|everything|lt:pos:pron_det
                labai|adv|labai|very / very much|lt:pos:adj_adv_num
                gerai|adv|gerai|well / okay!|lt:pos:adj_adv_num
                tikrai|adv|tikrai|really / truly|lt:pos:adj_adv_num
                šiaip|adv|šiaip|by the way / otherwise|lt:pos:adj_adv_num
                aišku|adj|aiškus|clear / got it! (neuter)|lt:pos:adj_adv_num
                čia|adv|čia|here|lt:pos:adj_adv_num
                ten|adv|ten|there|lt:pos:adj_adv_num
                dabar|adv|dabar|now|lt:pos:adj_adv_num
                šiandien|adv|šiandien|today|lt:pos:adj_adv_num
                rytoj|adv|rytoj|tomorrow|lt:pos:adj_adv_num
                vakar|adv|vakar|yesterday|lt:pos:adj_adv_num
                kur|adv|kur|where|lt:pos:conj_q
                kada|adv|kada|when|lt:pos:conj_q
                labas|intj|labas|hi! / good|lt:c:nom_voc
                ačiū|intj|ačiū|thank you!|lt:pos:conj_q
                prašom|intj|prašom|please / you’re welcome|lt:pos:conj_q
                nu|intj|nu|well… (colloquial)|lt:pos:conj_q
                super|intj|super|super! / awesome!|lt:pos:adj_adv_num
                """
            )
            .associate { p -> p[0] to LtClosedSpec(p[1], p[2], p[3], p[4]) }

    private val CASE_MAP: List<Triple<String, String, String>> =
        listOf(
            Triple("VOC", "voc", "lt:c:nom_voc"),
            Triple("LOC", "loc", "lt:c:ins_loc"),
            Triple("IN+ESS", "loc", "lt:c:ins_loc"),
            Triple("INS", "ins", "lt:c:ins_loc"),
            Triple("INST", "ins", "lt:c:ins_loc"),
            Triple("GEN", "gen", "lt:c:gen"),
            Triple("DAT", "dat", "lt:c:dat_acc"),
            Triple("ACC", "acc", "lt:c:dat_acc"),
            Triple("NOM", "nom", "lt:c:nom_voc"),
        )

    fun stripLtPitch(s: String): String {
        if (s.isEmpty()) return ""
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        val cleaned =
            buildString(nfd.length) {
                for (c in nfd) {
                    if (c != '\u0300' && c != '\u0301' && c != '\u0303') append(c)
                }
            }
        return Normalizer.normalize(cleaned, Normalizer.Form.NFC)
    }

    fun foldLt(s: String): String = stripLtPitch(s).lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun humanLtFeats(feats: String): LtFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        for ((tag, code, cid) in CASE_MAP) {
            if (tag in parts) {
                f["case"] = code
                cards += cid
                break
            }
        }
        applyVerbFeats(parts, f, cards)
        applyAgrFeats(parts, f)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["voice"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["tense"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return LtFeatResult(f, cards, lbl)
    }

    private fun applyVerbFeats(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("REFL" in parts) {
            f["refl"] = "yes"
            cards += "lt:v:refl_si"
        }
        when {
            "PASS" in parts -> {
                f["voice"] = "pass"
                cards += "lt:v:ptcp_pass_evid"
            }
            "V.PTCP" in parts || "V.CVB" in parts -> cards += "lt:v:ptcp_pass_evid"
        }
        when {
            "COND" in parts || "SBJV" in parts -> {
                f["mood"] = "cond"
                cards += "lt:v:fut_cond_imp"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "lt:v:fut_cond_imp"
            }
        }
        when {
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "lt:v:fut_cond_imp"
            }
            "PST" in parts -> {
                f["tense"] = if ("HAB" in parts) "past_hab" else "past"
                cards += "lt:v:pres_past"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "lt:v:pres_past"
            }
        }
    }

    private fun applyAgrFeats(parts: Set<String>, f: MutableMap<String, String>) {
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
        }
        when {
            "SG" in parts -> f["num"] = "sg"
            "PL" in parts -> f["num"] = "pl"
            "DU" in parts -> f["num"] = "du"
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for (t in wToks) {
            val p = t.primary ?: continue
            val fn = foldLt(t.raw)
            if (p.features["neg"] == "yes" && (p.pos == "verb" || p.pos == "aux") && fn != "ne") {
                out +=
                    ClauseBracket(
                        type = "prefix_negation_genitive",
                        shortLabel = "ne- (+ gen.)",
                        label = "Fused ne-/nebe- verb negation (+ genitive of negation)",
                        surface = t.raw,
                        explanation =
                            "Lithuanian glues ne-/nebe- onto the verb and shifts any direct object from accusative to genitive.",
                    )
            }
            if (p.features["refl"] == "yes") {
                val isInfix = LT_INFIX_PREFIXES.any { px -> fn.startsWith("${px}si") }
                out +=
                    ClauseBracket(
                        type = "mobile_reflexive_si",
                        shortLabel = if (isInfix) "-si- infix" else "-s(i) tail",
                        label =
                            "Mobile reflexive -s(i)- (" +
                                (if (isInfix) "shifted after prefix" else "word-final") +
                                ")",
                        surface = t.raw,
                        explanation =
                            "Reflexive -s(i)- sits at the end of unprefixed verbs (keltis) and jumps right after any prefix (atsikelti, nesijaudink).",
                    )
            }
            if (p.features["tense"] == "past_hab") {
                out +=
                    ClauseBracket(
                        type = "frequentative_past",
                        shortLabel = "-davo",
                        label = "Frequentative past (-davo 'used to')",
                        surface = t.raw,
                        explanation = "Dedicated Lithuanian tense marking repeated past habits.",
                    )
            }
        }
        return out
    }
}
