package co.fallsoft.vipi.immersion

import java.util.Locale

internal data class UkClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val subpos: String,
)

internal data class UkSynthFutRule(
    val suffix: String,
    val features: Map<String, String>,
)

internal data class UkFeatResult(
    val features: Map<String, String>,
    val cardIds: List<String>,
    val label: String,
)

internal object UkGrammarRules {
    val RAW_CHUNK_RE =
        Regex(
            """[А-ЯІЇЄҐа-яіїєґ\u0301]++(?:['’ʼ‘\-][А-ЯІЇЄҐа-яіїєґ\u0301]++)*+|[0-9]++|[.,!?;:()\[\]"“”«»—–…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…\-]+$""")
    val LETTER_RE = Regex("""[А-ЯІЇЄҐа-яіїєґ]""")

    private val UK_LAT_BASE: Map<Char, String> =
        mapOf(
            'а' to "a",
            'б' to "b",
            'в' to "v",
            'г' to "h",
            'ґ' to "g",
            'д' to "d",
            'е' to "e",
            'ж' to "zh",
            'з' to "z",
            'и' to "y",
            'і' to "i",
            'ї' to "yi",
            'й' to "y",
            'к' to "k",
            'л' to "l",
            'м' to "m",
            'н' to "n",
            'о' to "o",
            'п' to "p",
            'р' to "r",
            'с' to "s",
            'т' to "t",
            'у' to "u",
            'ф' to "f",
            'х' to "kh",
            'ц' to "ts",
            'ч' to "ch",
            'ш' to "sh",
            'щ' to "shch",
            'ь' to "'",
        )

    private const val GLIDE_PREV = "аеєиіїоуюя' -"

    val SYNTH_FUT_ENDINGS_UK: List<UkSynthFutRule> =
        listOf(
            UkSynthFutRule(
                "тимемося",
                mapOf(
                    "per" to "1",
                    "num" to "pl",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимемось",
                mapOf(
                    "per" to "1",
                    "num" to "pl",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тиметеся",
                mapOf(
                    "per" to "2",
                    "num" to "pl",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимуться",
                mapOf(
                    "per" to "3",
                    "num" to "pl",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тиметься",
                mapOf(
                    "per" to "3",
                    "num" to "sg",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимешся",
                mapOf(
                    "per" to "2",
                    "num" to "sg",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимуся",
                mapOf(
                    "per" to "1",
                    "num" to "sg",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимусь",
                mapOf(
                    "per" to "1",
                    "num" to "sg",
                    "tense" to "fut",
                    "asp" to "impf",
                    "refl" to "yes",
                ),
            ),
            UkSynthFutRule(
                "тимемо",
                mapOf("per" to "1", "num" to "pl", "tense" to "fut", "asp" to "impf"),
            ),
            UkSynthFutRule(
                "тимете",
                mapOf("per" to "2", "num" to "pl", "tense" to "fut", "asp" to "impf"),
            ),
            UkSynthFutRule(
                "тимуть",
                mapOf("per" to "3", "num" to "pl", "tense" to "fut", "asp" to "impf"),
            ),
            UkSynthFutRule(
                "тимеш",
                mapOf("per" to "2", "num" to "sg", "tense" to "fut", "asp" to "impf"),
            ),
            UkSynthFutRule(
                "тиме",
                mapOf("per" to "3", "num" to "sg", "tense" to "fut", "asp" to "impf"),
            ),
            UkSynthFutRule(
                "тиму",
                mapOf("per" to "1", "num" to "sg", "tense" to "fut", "asp" to "impf"),
            ),
        )

    val PREP_CASES_UK: Map<String, String> =
        mapOf(
            "до" to "genitive",
            "від" to "genitive",
            "без" to "genitive",
            "для" to "genitive",
            "біля" to "genitive",
            "після" to "genitive",
            "коло" to "genitive",
            "крім" to "genitive",
            "завдяки" to "dative",
            "всупереч" to "dative",
            "про" to "accusative",
            "через" to "accusative",
            "при" to "locative",
            "у" to "locative (in) / genitive (by/have) / accusative (into)",
            "в" to "locative (in) / genitive (by/have) / accusative (into)",
            "на" to "locative (static) / accusative (motion)",
            "з" to "instrumental (with) / genitive (from)",
            "із" to "instrumental (with) / genitive (from)",
            "зі" to "instrumental (with) / genitive (from)",
            "по" to "locative (along/by) / accusative",
            "за" to "instrumental (behind) / accusative (for)",
            "під" to "instrumental / accusative",
            "над" to "instrumental",
            "між" to "instrumental",
            "перед" to "instrumental",
        )

    val CLOSED_EXACT_UK: Map<String, UkClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                є|verb|бути|is / are / exists|pres
                був|aux|бути|was (m.)|m past
                була|aux|бути|was (f.)|f past
                було|aux|бути|was (n.)|n past
                були|aux|бути|were (pl.)|pl past
                буду|aux|бути|will be (1sg)|1s fut
                будеш|aux|бути|will be (2sg)|2s fut
                буде|aux|бути|will be (3sg)|3s fut
                будемо|aux|бути|will be (1pl)|1p fut
                будете|aux|бути|will be (2pl)|2p fut
                будуть|aux|бути|will be (3pl)|3p fut
                бути|aux|бути|to be|inf
                немає|adv|немає|there is no (+Gen.)|neg.exist
                нема|adv|немає|there is no (spoken)|neg.exist
                не|part|не|not|neg
                дякую|verb|дякувати|thank (1sg) / thanks|1s pres
                прошу|verb|просити|ask (1sg) / please|1s pres
                ні|part|ні|no / neither|neg
                так|adv|так|yes / so / thus|
                чи|part|чи|whether / Q / or|interrog
                би|aux|би|would (cond.)|cond
                б|aux|б|would (cond.)|cond
                же|part|же|(emphasis)|emph
                ж|part|ж|(emphasis)|emph
                ну|part|ну|well / come on|disc
                ось|part|ось|here is / look|disc
                і|conj|і|and|
                й|conj|й|and (euphonic)|
                та|conj|та|and / but|
                але|conj|але|but|
                а|conj|а|whereas / and|
                або|conj|або|or|
                що|conj_sub|що|that / what|
                щоб|conj_sub|щоб|in order to / that|
                щоби|conj_sub|щоб|in order to|
                бо|conj_sub|бо|because|
                якщо|conj_sub|якщо|if|
                коли|conj_sub|коли|when|
                хоча|conj_sub|хоча|although|
                хоч|conj_sub|хоча|although / even|
                як|conj_sub|як|how / as / when|
                я|pron|я|I|1sg nom
                мене|pron|я|me (gen./acc.)|1sg gen/acc
                мені|pron|я|to me (dat./loc.)|1sg dat/loc
                мною|pron|я|with me (ins.)|1sg ins
                ти|pron|ти|you (informal)|2sg nom
                тебе|pron|ти|you (gen./acc.)|2sg gen/acc
                тобі|pron|ти|to you (dat./loc.)|2sg dat/loc
                тобою|pron|ти|with you (ins.)|2sg ins
                він|pron|він|he|3sg m
                вона|pron|вона|she|3sg f
                воно|pron|воно|it|3sg n
                вони|pron|вони|they|3pl
                його|pron|він|him / his|3sg gen/acc
                нього|pron|він|him (after prep.)|3sg gen/acc
                йому|pron|він|to him|3sg dat
                ньому|pron|він|him (loc.)|3sg loc
                ним|pron|він|with him (ins.)|3sg ins
                її|pron|вона|her / hers|3sg f gen/acc
                неї|pron|вона|her (after prep.)|3sg f gen
                їй|pron|вона|to her|3sg f dat
                нею|pron|вона|with her (ins.)|3sg f ins
                їх|pron|вони|them / their|3pl gen/acc
                них|pron|вони|them (after prep.)|3pl gen/loc
                їм|pron|вони|to them|3pl dat
                ними|pron|вони|with them (ins.)|3pl ins
                ми|pron|ми|we|1pl nom
                нас|pron|ми|us|1pl gen/acc/loc
                нам|pron|ми|to us|1pl dat
                нами|pron|ми|with us|1pl ins
                ви|pron|ви|you (pl./polite)|2pl nom
                вас|pron|ви|you (obj.)|2pl gen/acc/loc
                вам|pron|ви|to you|2pl dat
                вами|pron|ви|with you|2pl ins
                хто|pron|хто|who|nom
                нічого|pron|ніщо|nothing (gen.)|neg
                ніхто|pron|ніхто|nobody|neg
                все|pron|весь|everything / all|n
                це|pron|це|this / it|n
                цей|det|цей|this (m.)|m
                ця|det|цей|this (f.)|f
                ці|det|цей|these|pl
                цього|det|цей|this (gen./acc.)|m/n gen
                цієї|det|цей|this (f. gen.)|f gen
                цій|det|цей|this (f. dat./loc.)|f dat/loc
                цю|det|цей|this (f. acc.)|f acc
                мій|det|мій|my (m.)|m
                моя|det|мій|my (f.)|f
                моє|det|мій|my (n.)|n
                мої|det|мій|my (pl.)|pl
                твій|det|твій|your (m.)|m
                твоя|det|твій|your (f.)|f
                свій|det|свій|one’s own|m
                своя|det|свій|one’s own (f.)|f
                своє|det|свій|one’s own (n.)|n
                свої|det|свій|one’s own (pl.)|pl
                своєму|det|свій|one’s own (dat./loc.)|dat/loc
                свою|det|свій|one’s own (f.acc)|f acc
                наш|det|наш|our (m.)|m
                наша|det|наш|our (f.)|f
                нашій|det|наш|our (f. dat./loc.)|f loc
                їхній|det|їхній|their|m
                який|det|який|which / what (m.)|rel m
                яка|det|який|which / what (f.)|rel f
                яке|det|який|which / what (n.)|rel n
                які|det|який|which / who (pl.)|rel pl
                якого|det|який|which (gen./acc.)|rel gen
                якій|det|який|which (f. dat./loc.)|rel loc
                яких|det|який|which (pl. gen./loc.)|rel pl
                тому|adv|тому|therefore / ago|
                більш|adv|більш|more (comp.)|cmp
                найбільш|adv|найбільш|most (sup.)|sup
                у|prep|у|in / at / by|
                в|prep|в|in / at / into|
                з|prep|з|with / from|
                із|prep|з|with / from|
                зі|prep|з|with / from|
                на|prep|на|on / at / to|
                до|prep|до|to / until|
                від|prep|від|from|
                про|prep|про|about|
                за|prep|за|for / behind|
                по|prep|по|along / by|
                без|prep|без|without|
                для|prep|для|for|
                біля|prep|біля|near / by|
                після|prep|після|after|
                через|prep|через|through / because of / in [time]|
                треба|adv|треба|need to / must|modal
                можна|adv|можна|may / possible|modal
                варто|adv|варто|worth ~ing|modal
                дуже|adv|дуже|very / very much|
                вже|adv|вже|already|
                ще|adv|ще|still / yet / more|
                тут|adv|тут|here|
                там|adv|там|there|
                зараз|adv|зараз|right now|
                сьогодні|adv|сьогодні|today|
                завтра|adv|завтра|tomorrow|
                вчора|adv|вчора|yesterday|
                """
            )
            .associate { p -> p[0] to UkClosedSpec(p[1], p[2], p[3], p.getOrElse(4) { "" }) }

    val CASE_SUFFIXES_UK: List<Triple<String, String, String>> =
        listOf(
            Triple("ого", "uk:case:GEN", "gen/acc m/n"),
            Triple("ому", "uk:case:DAT", "dat/loc m/n"),
            Triple("ими", "uk:case:INS", "ins pl"),
            Triple("іми", "uk:case:INS", "ins pl"),
            Triple("ою", "uk:case:INS", "ins f"),
            Triple("ею", "uk:case:INS", "ins f"),
            Triple("єю", "uk:case:INS", "ins f"),
            Triple("ої", "uk:case:GEN", "gen f"),
            Triple("ій", "uk:case:LOC", "dat/loc f"),
            Triple("их", "uk:case:GEN", "gen/loc pl"),
            Triple("іх", "uk:case:GEN", "gen/loc pl"),
            Triple("им", "uk:case:INS", "ins/dat"),
            Triple("ові", "uk:case:DAT", "dat m"),
            Triple("еві", "uk:case:DAT", "dat m"),
        )

    val VERB_FALLBACK_UK: List<List<String>> =
        V2GrammarPackEngine.parseTableRows(
            """
            ує|увати|uk:tense:PRS|3s pres
            ює|ювати|uk:tense:PRS|3s pres
            ують|увати|uk:tense:PRS|3p pres
            юють|ювати|uk:tense:PRS|3p pres
            ає|ати|uk:tense:PRS|3s pres
            яє|яти|uk:tense:PRS|3s pres
            ають|ати|uk:tense:PRS|3p pres
            яють|яти|uk:tense:PRS|3p pres
            ав|ати|uk:tense:PST|m past
            ала|ати|uk:tense:PST|f past
            али|ати|uk:tense:PST|pl past
            """
        )

    val NOUN_FALLBACK_UK: List<Triple<String, List<String>, Pair<String, String>>> =
        listOf(
            Triple("і", listOf("а", "я", "о", ""), "uk:case:LOC" to "loc/nom.pl"),
            Triple("и", listOf("а", ""), "uk:case:GEN" to "gen.sg/nom.pl"),
            Triple("у", listOf("а", ""), "uk:case:ACC" to "acc/gen/dat"),
            Triple("ю", listOf("я", ""), "uk:case:ACC" to "acc/gen/dat"),
        )

    private val CASE_TAGS =
        listOf(
            "NOM" to "NOM",
            "GEN" to "GEN",
            "DAT" to "DAT",
            "ACC" to "ACC",
            "INS" to "INS",
            "ESS" to "LOC",
            "VOC" to "VOC",
        )

    fun foldUk(s: String): String =
        s.replace("\u0301", "")
            .replace("\u0300", "")
            .replace('’', '\'')
            .replace('ʼ', '\'')
            .replace('‘', '\'')
            .replace('`', '\'')
            .lowercase(Locale.ROOT)
            .trim()

    fun translitUk(s: String): String {
        val clean = s.replace("\u0301", "").replace('’', '\'').replace('ʼ', '\'').replace('‘', '\'')
        val out = StringBuilder(clean.length + 8)
        for (i in clean.indices) {
            val ch = clean[i]
            val low = ch.lowercaseChar()
            val atGlide = i == 0 || clean[i - 1].lowercaseChar() in GLIDE_PREV
            val piece =
                when (low) {
                    'є' -> if (atGlide) "ye" else "ie"
                    'ї' -> if (atGlide) "yi" else "i"
                    'ю' -> if (atGlide) "yu" else "iu"
                    'я' -> if (atGlide) "ya" else "ia"
                    '\'' -> "'"
                    else -> UK_LAT_BASE[low] ?: ch.toString()
                }
            if (ch.isUpperCase() && piece.isNotEmpty()) {
                out.append(V2GrammarPackEngine.capitalizeFirst(piece))
            } else {
                out.append(piece)
            }
        }
        return out.toString()
    }

    fun humanUkFeats(feats: String, aspect: String = ""): UkFeatResult {
        val parts = feats.split(';').toSet()
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        if ("IMPERS" in parts) {
            cards += "uk:form:NO_TO"
            f["form"] = "no_to"
            if (aspect.isNotEmpty()) f["asp"] = aspect
            return UkFeatResult(f, cards, "impers. -но/-то")
        }
        if ("NFIN" in parts) {
            cards += "uk:form:NFIN"
            if (aspect == "pfv") cards += "uk:asp:PFV"
            else if (aspect == "impf") cards += "uk:asp:IPFV"
            f["form"] = "inf"
            if (aspect.isNotEmpty()) f["asp"] = aspect
            return UkFeatResult(f, cards, "inf. $aspect".trim())
        }
        for ((tag, cidS) in CASE_TAGS) {
            if (tag in parts) {
                f["case"] = cidS.lowercase(Locale.ROOT)
                cards += "uk:case:$cidS"
                break
            }
        }
        if ("IMP" in parts) {
            f["mood"] = "imp"
            cards += "uk:mood:IMP"
        }
        applyTenseAndAspect(parts, aspect, f, cards)
        applyPersonNumberGender(parts, f)
        val perNum =
            if ("per" in f) "${f["per"].orEmpty()}${f["num"].orEmpty()}" else f["num"].orEmpty()
        val lbl =
            listOf(
                    f["case"].orEmpty(),
                    f["gen"].orEmpty(),
                    perNum,
                    f["tense"].orEmpty(),
                    f["mood"].orEmpty(),
                    f["asp"].orEmpty(),
                )
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return UkFeatResult(f, cards, lbl)
    }

    private fun applyTenseAndAspect(
        parts: Set<String>,
        aspect: String,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "PST" in parts -> {
                f["tense"] = "past"
                cards += "uk:tense:PST"
            }
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "uk:tense:FUT"
            }
            "PRS" in parts -> {
                if (aspect == "pfv") {
                    f["tense"] = "fut"
                    cards += "uk:tense:FUT"
                } else {
                    f["tense"] = "pres"
                    cards += "uk:tense:PRS"
                }
            }
        }
        if (aspect == "pfv") {
            f["asp"] = "pfv"
            if ("uk:asp:PFV" !in cards) cards += "uk:asp:PFV"
        } else if (aspect == "impf") {
            f["asp"] = "impf"
            if ("uk:asp:IPFV" !in cards) cards += "uk:asp:IPFV"
        }
    }

    private fun applyPersonNumberGender(parts: Set<String>, f: MutableMap<String, String>) {
        for (p in listOf("1", "2", "3")) {
            if (p in parts) f["per"] = p
        }
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        when {
            "MASC" in parts -> f["gen"] = "m"
            "FEM" in parts -> f["gen"] = "f"
            "NEUT" in parts -> f["gen"] = "n"
        }
    }

    fun detectConstructions(wToks: List<UniversalToken>): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        wToks
            .firstOrNull { it.primary?.features?.get("case") == "voc" }
            ?.let { vocT ->
                out +=
                    ClauseBracket(
                        type = "vocative_address",
                        shortLabel = "кличний",
                        label = "Ukrainian Vocative (${vocT.raw})",
                        surface = vocT.raw,
                        explanation =
                            "“${vocT.raw}” inflects into Ukrainian’s mandatory Vocative case (кличний відмінок) for direct address.",
                    )
            }
        wToks
            .firstOrNull { it.primary?.features?.get("synthetic_future") == "yes" }
            ?.let { sfT ->
                out +=
                    ClauseBracket(
                        type = "synthetic_future",
                        shortLabel = "-тиму",
                        label = "Synthetic imperfective future (${sfT.raw})",
                        surface = sfT.raw,
                        explanation =
                            "One-word Ukrainian synthetic imperfective future built directly on the -ти infinitive.",
                    )
            }
        wToks
            .firstOrNull { it.primary?.features?.get("form") == "no_to" }
            ?.let { ntT ->
                out +=
                    ClauseBracket(
                        type = "impersonal_no_to",
                        shortLabel = "-но/-то",
                        label = "Impersonal passive result (${ntT.raw})",
                        surface = ntT.raw,
                        explanation =
                            "Invariant -но/-то passive predicate “${ntT.raw}” reports an accomplished result while governing direct Accusative objects.",
                    )
            }
        detectExistenceAndPrep(wToks, out)
        return out
    }

    private fun detectExistenceAndPrep(
        wToks: List<UniversalToken>,
        out: MutableList<ClauseBracket>,
    ) {
        val nemIdx = wToks.indexOfFirst { foldUk(it.raw) in setOf("немає", "нема") }
        if (nemIdx >= 0) {
            val genT =
                wToks
                    .subList(minOf(nemIdx + 1, wToks.size), minOf(nemIdx + 4, wToks.size))
                    .firstOrNull { it.primary?.features?.get("case") == "gen" }
            val nemRaw = wToks[nemIdx].raw
            out +=
                ClauseBracket(
                    type = "nemaye_genitive",
                    shortLabel = "немає+Gen",
                    label =
                        "Negated existence ($nemRaw${if (genT != null) " ${genT.raw}" else ""})",
                    surface = if (genT != null) "$nemRaw ${genT.raw}" else nemRaw,
                    explanation =
                        "Ukrainian немає / нема always puts the absent item into the Genitive case.",
                )
        } else if (wToks.any { foldUk(it.raw) == "є" }) {
            out +=
                ClauseBracket(
                    type = "existential_ye",
                    shortLabel = "є",
                    label = "Explicit existential / possession є",
                    surface = "є",
                    explanation =
                        "Ukrainian retains explicit present-tense є to assert existence or possession (У мене є…).",
                )
        }
        for (i in 0 until wToks.size - 1) {
            val gov = PREP_CASES_UK[foldUk(wToks[i].raw)] ?: continue
            out +=
                ClauseBracket(
                    type = "prep_case",
                    shortLabel = "+${gov.take(4)}",
                    label = "Preposition ${wToks[i].raw} + $gov",
                    surface = "${wToks[i].raw} ${wToks[i + 1].raw}",
                    explanation = "“${wToks[i].raw}” governs $gov.",
                )
            break
        }
    }
}
