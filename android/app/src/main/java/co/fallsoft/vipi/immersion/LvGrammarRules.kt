package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

internal data class LvClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val cardId: String,
)

internal data class LvNounEndingRule(
    val suffix: String,
    val restores: List<String>,
    val caseCode: String,
    val gloss: String,
    val cardId: String,
)

internal data class LvVerbEndingRule(
    val suffix: String,
    val restores: List<String>,
    val gloss: String,
    val cardId: String,
    val features: Map<String, String>,
)

internal data class LvFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

/**
 * Declarative Latvian (`lv`) 7-case declensions, macron/palatalization helpers, `jā-` debitive
 * mood, `-ties` reflexives, `ne-/nav` negation, and UniMorph feature decoders.
 */
internal object LvGrammarRules {
    val TOKEN_RE_LV =
        Regex(
            """[A-Za-zĀČĒĢĪĶĻŅŠŪŽāčēģīķļņšūž]++(?:-[A-Za-zĀČĒĢĪĶĻŅŠŪŽāčēģīķļņšūž]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”‘’«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”‘’«»—–…]+$""")
    val SENT_END_PUNCTS: Set<String> = setOf(".", "!", "?")

    val LV_UNPALATALIZE: List<Pair<String, String>> =
        listOf(
            "dz" to "g",
            "š" to "t",
            "š" to "s",
            "ž" to "d",
            "ž" to "z",
            "č" to "c",
            "ņ" to "n",
            "ļ" to "l",
            "ķ" to "k",
            "ģ" to "g",
            "pj" to "p",
            "bj" to "b",
            "mj" to "m",
            "vj" to "v",
        )

    val LV_VERBAL_PREFIXES: List<String> =
        listOf("aiz", "pār", "pie", "ap", "at", "ie", "iz", "no", "pa", "sa", "uz")

    val LV_NEG_CLOSED: Set<String> = setOf("nav", "nebija", "nebūs", "ne", "nē")
    val LV_QUOT_CLOSED: Set<String> = setOf("esot", "būšot")

    val LV_NOUN_ENDINGS: List<LvNounEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ajam|s,š|dat_def|definite dat. m.sg.|lv:pos:adj_def
                ajai|a|dat_def|definite dat. f.sg.|lv:pos:adj_def
                ajā|s,š,a|loc_def|definite loc. sg.|lv:pos:adj_def
                ajos|s,š|loc_def_pl|definite loc. m.pl.|lv:pos:adj_def
                ajās|a|loc_def_pl|definite loc. f.pl.|lv:pos:adj_def
                ajiem|s,š|dat_def_pl|definite dat. m.pl.|lv:pos:adj_def
                ajām|a|dat_def_pl|definite dat. f.pl.|lv:pos:adj_def
                ais|s,š|nom_def|definite nom. m.sg.|lv:pos:adj_def
                iem|s,š,is|dat_pl|to/for/with (dat. m.pl.)|lv:c:dat
                ām|a|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
                ēm|e|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
                īm|s|dat_pl|to/for/with (dat. f.pl.)|lv:c:dat
                os|s,š,is|loc_pl|in / at (loc. m.pl.)|lv:c:loc
                ās|a|loc_pl|in / at (loc. f.pl.)|lv:c:loc
                ēs|e|loc_pl|in / at (loc. f.pl.)|lv:c:loc
                am|s,š|dat|to/for (dat. m.sg.)|lv:c:dat
                im|is,s|dat|to/for (dat. sg.)|lv:c:dat
                ai|a|dat|to/for (dat. f.sg.)|lv:c:dat
                ei|e|dat|to/for (dat. f.sg.)|lv:c:dat
                us|s,š,is,us|acc_pl|acc. m.pl.|lv:c:acc_ins
                as|a|gen_acc_pl|of (gen. sg.) / nom-acc f.pl.|lv:c:gen
                es|e|gen_acc_pl|of (gen. sg.) / nom-acc f.pl.|lv:c:gen
                ā|a,s,š|loc|in / at (loc. sg.)|lv:c:loc
                ē|e|loc|in / at (loc. sg.)|lv:c:loc
                ī|is,s|loc|in / at (loc. sg.)|lv:c:loc
                ū|us|loc|in / at (loc. sg.)|lv:c:loc
                u|s,š,a,e,is|acc_gen|acc. sg. / gen. pl.|lv:c:acc_ins
                i|is,e,s|acc_nom_pl|acc. sg. / nom. m.pl. / voc.|lv:c:nom_voc
                a|s,š,is|gen|of (gen. m.sg.)|lv:c:gen
                """
            )
            .map { p -> LvNounEndingRule(p[0], p[1].split(','), p[2], p[3], p[4]) }

    val LV_VERB_ENDINGS: List<LvVerbEndingRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                amies|ties,āties,ēties,īties|1pl refl. pres.|lv:v:refl_neg|per=1,num=pl,tense=pres,refl=yes
                aties|ties,āties,ēties,īties|2pl refl. pres.|lv:v:refl_neg|per=2,num=pl,tense=pres,refl=yes
                simies|ties|1pl refl. fut.|lv:v:refl_neg|per=1,num=pl,tense=fut,refl=yes
                šos|ties|1sg refl. fut.|lv:v:refl_neg|per=1,num=sg,tense=fut,refl=yes
                sies|ties|2sg/3rd refl. fut.|lv:v:refl_neg|tense=fut,refl=yes
                oties|ties,āties,ēties,īties|quotative / while ~ing (refl.)|lv:v:cond_rel_imp|mood=quot,refl=yes
                tos|ties|conditional refl. (would)|lv:v:cond_rel_imp|mood=cond,refl=yes
                ies|ties,āties,ēties,īties|2sg refl. pres./imp.|lv:v:refl_neg|per=2,num=sg,refl=yes
                ās|āties,ēties,īties,ties|3rd refl. pres./past|lv:v:refl_neg|per=3,refl=yes
                as|ties,īties,ēties|3rd refl. pres.|lv:v:refl_neg|per=3,tense=pres,refl=yes
                os|ties,āties,ēties,īties|1sg refl. pres.|lv:v:refl_neg|per=1,num=sg,tense=pres,refl=yes
                šot|t|future quotative (reportedly will)|lv:v:cond_rel_imp|mood=quot,tense=fut
                ot|t,āt,ēt,īt,ot|quotative (-ot) / while ~ing|lv:v:cond_rel_imp|mood=quot
                tu|t|conditional (would — all persons)|lv:v:cond_rel_imp|mood=cond
                sim|t|1pl future|lv:v:pres_past_fut|per=1,num=pl,tense=fut
                siet|t|2pl future|lv:v:pres_past_fut|per=2,num=pl,tense=fut
                šu|t|1sg future|lv:v:pres_past_fut|per=1,num=sg,tense=fut
                si|t|2sg future|lv:v:pres_past_fut|per=2,num=sg,tense=fut
                iet|t,āt,ēt,īt|2pl/polite imperative|lv:v:cond_rel_imp|per=2,num=pl,mood=imp
                ām|āt,ēt,īt,t|1pl pres./past|lv:v:pres_past_fut|per=1,num=pl
                āt|āt,ēt,īt,t|2pl pres./past|lv:v:pres_past_fut|per=2,num=pl
                am|t,īt,ēt|1pl pres.|lv:v:pres_past_fut|per=1,num=pl,tense=pres
                at|t,īt,ēt|2pl pres.|lv:v:pres_past_fut|per=2,num=pl,tense=pres
                ts|t|past passive ptcp (m.sg.)|lv:v:pass_ptcp|voice=pass,tense=past,gen=m
                ta|t|past passive ptcp (f.sg.)|lv:v:pass_ptcp|voice=pass,tense=past,gen=f
                ti|t|past passive ptcp (m.pl.)|lv:v:pass_ptcp|voice=pass,tense=past,num=pl
                tas|t|past passive ptcp (f.pl.)|lv:v:pass_ptcp|voice=pass,tense=past,num=pl
                is|t|past active ptcp (m.sg.)|lv:v:pass_ptcp|form=ptcp_act,tense=past,gen=m
                usi|t|past active ptcp (f.sg.)|lv:v:pass_ptcp|form=ptcp_act,tense=past,gen=f
                """
            )
            .map { p ->
                LvVerbEndingRule(
                    p[0],
                    p[1].split(','),
                    p[2],
                    p[3],
                    V2GrammarPackEngine.parseFeatMap(p[4]),
                )
            }

    val CLOSED_LV: Map<String, LvClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                esmu|aux|būt|I am|lv:v:pres_past_fut
                esi|aux|būt|you are|lv:v:pres_past_fut
                ir|aux|būt|is / are / has|lv:v:pres_past_fut
                esam|aux|būt|we are|lv:v:pres_past_fut
                esat|aux|būt|you (pl./polite) are|lv:v:pres_past_fut
                bija|aux|būt|was / were / had|lv:v:pres_past_fut
                biju|aux|būt|I was|lv:v:pres_past_fut
                būs|aux|būt|will be|lv:v:pres_past_fut
                būšu|aux|būt|I will be|lv:v:pres_past_fut
                būtu|aux|būt|would be|lv:v:cond_rel_imp
                esot|aux|būt|reportedly is|lv:v:cond_rel_imp
                būšot|aux|būt|reportedly will be|lv:v:cond_rel_imp
                jābūt|aux|būt|must be (debitive!)|lv:v:debitive
                būt|aux|būt|to be|lv:v:pres_past_fut
                nav|aux|būt|is not / doesn’t have (+ gen.)|lv:v:refl_neg
                nebija|aux|būt|was not|lv:v:refl_neg
                nebūs|aux|būt|will not be|lv:v:refl_neg
                tiek|aux|tikt|gets / is being (pass.)|lv:v:pass_ptcp
                tika|aux|tikt|got / was (pass.)|lv:v:pass_ptcp
                tiks|aux|tikt|will get / be (pass.)|lv:v:pass_ptcp
                vai|conj_sub|vai|Q? / whether / or|lv:pos:conj_q_adv
                un|conj|un|and|lv:pos:conj_q_adv
                bet|conj|bet|but / however|lv:pos:conj_q_adv
                nevis|conj|nevis|rather than / not|lv:pos:conj_q_adv
                ka|conj_sub|ka|that (clause)|lv:pos:conj_q_adv
                jo|conj_sub|jo|because|lv:pos:conj_q_adv
                ja|conj_sub|ja|if|lv:pos:conj_q_adv
                kad|adv|kad|when|lv:pos:conj_q_adv
                lai|part|lai|so that / may|lv:pos:conj_q_adv
                kā|adv|kā|how / like / as|lv:pos:conj_q_adv
                nekā|conj_sub|nekā|than|lv:pos:conj_q_adv
                kamēr|conj_sub|kamēr|while / until|lv:pos:conj_q_adv
                ne|part|ne|not / nor|lv:v:refl_neg
                nē|intj|nē|no|lv:v:refl_neg
                jā|intj|jā|yes|lv:pos:conj_q_adv
                arī|part|arī|also / too|lv:pos:conj_q_adv
                tikai|part|tikai|only / just|lv:pos:conj_q_adv
                pat|part|pat|even|lv:pos:conj_q_adv
                jau|adv|jau|already|lv:pos:conj_q_adv
                vēl|adv|vēl|still / yet / more|lv:pos:conj_q_adv
                gan|part|gan|indeed / both|lv:pos:conj_q_adv
                kaut|part|kaut|even / though|lv:pos:conj_q_adv
                ar|prep|ar|with / by (+ acc. sg. / dat. pl.)|lv:pos:prep
                uz|prep|uz|to / onto (+ acc. sg. / dat. pl.)|lv:pos:prep
                no|prep|no|from (+ gen. sg. / dat. pl.)|lv:pos:prep
                par|prep|par|about / for (+ acc. sg. / dat. pl.)|lv:pos:prep
                pie|prep|pie|at / by (+ gen. sg. / dat. pl.)|lv:pos:prep
                pēc|prep|pēc|after / for (+ gen. sg. / dat. pl.)|lv:pos:prep
                pirms|prep|pirms|before (+ gen. sg. / dat. pl.)|lv:pos:prep
                bez|prep|bez|without (+ gen. sg. / dat. pl.)|lv:pos:prep
                līdz|prep|līdz|until / up to (+ dat.)|lv:pos:prep
                pa|prep|pa|along / through (+ acc./dat.)|lv:pos:prep
                es|pron|es|I|lv:pos:pron_det
                man|pron|es|to me / I (have/must)|lv:c:dat
                mani|pron|es|me (acc.)|lv:c:acc_ins
                mans|det|mans|my (m.)|lv:pos:pron_det
                mana|det|mans|my (f.)|lv:pos:pron_det
                tu|pron|tu|you (2sg)|lv:pos:pron_det
                tev|pron|tu|to you / you (have/must)|lv:c:dat
                tevi|pron|tu|you (acc.)|lv:c:acc_ins
                viņš|pron|viņš|he|lv:pos:pron_det
                viņa|pron|viņa|she / his|lv:pos:pron_det
                viņam|pron|viņš|to him|lv:c:dat
                viņai|pron|viņa|to her|lv:c:dat
                viņi|pron|viņš|they (m./mixed)|lv:pos:pron_det
                viņas|pron|viņa|they (f.) / her|lv:pos:pron_det
                mēs|pron|mēs|we|lv:pos:pron_det
                mums|pron|mēs|to us / we (have/must)|lv:c:dat
                jūs|pron|jūs|you (2pl / polite)|lv:pos:pron_det
                jums|pron|jūs|to you (2pl / polite)|lv:c:dat
                savs|det|savs|one’s own (m.)|lv:pos:pron_det
                sava|det|sava|one’s own (f.)|lv:pos:pron_det
                savu|det|savs|one’s own (acc.)|lv:pos:pron_det
                savā|det|sava|in one’s own|lv:c:loc
                kas|pron|kas|who / what / which|lv:pos:pron_det
                ko|pron|kas|what / whom (acc.)|lv:c:acc_ins
                kam|pron|kas|to whom / to what|lv:c:dat
                tas|det|tas|that / it (m.)|lv:pos:pron_det
                tā|det|tā|that (f.) / so|lv:pos:pron_det
                to|det|tas|that / it (acc.)|lv:c:acc_ins
                tās|det|tas|of that / those (f.)|lv:pos:pron_det
                tai|det|tas|to that (dat.)|lv:c:dat
                tos|det|tas|those (m. acc.)|lv:c:acc_ins
                tāda|det|tāds|such (f.)|lv:pos:pron_det
                tevis|pron|tu|of you (gen.)|lv:c:gen
                tajā|det|tas|in that|lv:c:loc
                šis|det|šis|this (m.)|lv:pos:pron_det
                šī|det|šī|this (f.)|lv:pos:pron_det
                viss|det|viss|all / everything|lv:pos:pron_det
                nekas|pron|nekas|nothing|lv:pos:pron_det
                ļoti|adv|ļoti|very|lv:pos:conj_q_adv
                labi|adv|labi|well / okay!|lv:pos:conj_q_adv
                tiešām|adv|tiešām|really / truly|lv:pos:conj_q_adv
                forši|adv|forši|cool! / nicely (colloq.)|lv:pos:conj_q_adv
                protams|adv|protams|of course!|lv:pos:conj_q_adv
                skaidrs|adj|skaidrs|clear / got it!|lv:pos:adj_def
                šodien|adv|šodien|today|lv:pos:conj_q_adv
                rīt|adv|rīt|tomorrow|lv:pos:conj_q_adv
                vakar|adv|vakar|yesterday|lv:pos:conj_q_adv
                tagad|adv|tagad|now|lv:pos:conj_q_adv
                drīz|adv|drīz|soon|lv:pos:conj_q_adv
                šeit|adv|šeit|here|lv:pos:conj_q_adv
                tur|adv|tur|there|lv:pos:conj_q_adv
                čau|intj|čau|hi! / bye! (casual)|lv:pos:conj_q_adv
                paldies|intj|paldies|thank you!|lv:pos:conj_q_adv
                lūdzu|intj|lūgt|please / you’re welcome|lv:v:pres_past_fut
                nu|part|nu|well… / come on|lv:pos:conj_q_adv
                sveiki|intj|sveiks|hello! (pl./casual)|lv:c:nom_voc
                sveiks|intj|sveiks|hi! (to m.)|lv:c:nom_voc
                atā|intj|atā|bye-bye!|lv:pos:conj_q_adv
                """
            )
            .associate { p -> p[0] to LvClosedSpec(p[1], p[2], p[3], p[4]) }

    private val CASE_MAP: List<Triple<String, String, String>> =
        listOf(
            Triple("VOC", "voc", "lv:c:nom_voc"),
            Triple("LOC", "loc", "lv:c:loc"),
            Triple("ESS", "loc", "lv:c:loc"),
            Triple("DAT", "dat", "lv:c:dat"),
            Triple("GEN", "gen", "lv:c:gen"),
            Triple("ACC", "acc", "lv:c:acc_ins"),
            Triple("INS", "ins", "lv:c:acc_ins"),
            Triple("INST", "ins", "lv:c:acc_ins"),
            Triple("NOM", "nom", "lv:c:nom_voc"),
        )

    private val PLURAL_DAT_ENDINGS = listOf("iem", "ām", "ēm")

    fun stripLvTone(s: String): String {
        if (s.isEmpty()) return ""
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        val cleaned =
            buildString(nfd.length) {
                for (c in nfd) {
                    if (c != '\u0300' && c != '\u0301' && c != '\u0302' && c != '\u0303') append(c)
                }
            }
        return Normalizer.normalize(cleaned, Normalizer.Form.NFC)
    }

    fun foldLv(s: String): String = stripLvTone(s).lowercase(Locale.ROOT).trim().replace('’', '\'')

    fun humanLvFeats(feats: String): LvFeatResult {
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
        applyMoodTenseFeats(parts, f, cards)
        applyAgrFeats(parts, f)
        val defLbl = if (f["def"].orEmpty().isNotEmpty()) "def" else ""
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    defLbl,
                    f["mood"].orEmpty(),
                    f["tense"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return LvFeatResult(f, cards, lbl)
    }

    private fun applyMoodTenseFeats(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        if ("DEF" in parts) {
            f["def"] = "yes"
            cards += "lv:pos:adj_def"
        }
        when {
            "DEB" in parts -> {
                f["mood"] = "deb"
                cards += "lv:v:debitive"
            }
            "QUOT" in parts || "RPRT" in parts -> {
                f["mood"] = "quot"
                cards += "lv:v:cond_rel_imp"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "lv:v:cond_rel_imp"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "lv:v:cond_rel_imp"
            }
        }
        if ("REFL" in parts) {
            f["refl"] = "yes"
            cards += "lv:v:refl_neg"
        }
        if ("PASS" in parts || "V.PTCP" in parts) {
            cards += "lv:v:pass_ptcp"
        }
        when {
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "lv:v:pres_past_fut"
            }
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "lv:v:pres_past_fut"
            }
            "PRS" in parts -> {
                f["tense"] = "pres"
                cards += "lv:v:pres_past_fut"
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
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for ((i, t) in wToks.withIndex()) {
            val p = t.primary ?: continue
            val fn = foldLv(t.raw)
            if (
                p.features["mood"] == "deb" || (fn.startsWith("jā") && fn.length >= 5 && fn != "jā")
            ) {
                out +=
                    ClauseBracket(
                        type = "debitive_mood",
                        shortLabel = "jā- ('must')",
                        label = "Debitive mood (jā- prefix + dative experiencer)",
                        surface = t.raw,
                        explanation =
                            "Unique Latvian mood expressing obligation ('must'): person in dative, verb prefixed with jā-, 3rd-person object in nominative.",
                    )
            }
            if (p.features["mood"] == "quot") {
                out +=
                    ClauseBracket(
                        type = "quotative_mood",
                        shortLabel = "-ot",
                        label = "Evidential relative mood (-ot / esot)",
                        surface = t.raw,
                        explanation =
                            "Person-invariant mood reporting hearsay, news, or secondhand information.",
                    )
            }
            if (
                p.pos == "prep" &&
                    i + 1 < wToks.size &&
                    PLURAL_DAT_ENDINGS.any { foldLv(wToks[i + 1].raw).endsWith(it) }
            ) {
                out +=
                    ClauseBracket(
                        type = "plural_prep_dative",
                        shortLabel = "prep + pl. DAT",
                        label = "Plural-dative preposition rule",
                        surface = "${t.raw} ${wToks[i + 1].raw}",
                        explanation =
                            "In Latvian, EVERY preposition governs the dative case in the plural, regardless of its singular case.",
                    )
            }
        }
        return out
    }
}
