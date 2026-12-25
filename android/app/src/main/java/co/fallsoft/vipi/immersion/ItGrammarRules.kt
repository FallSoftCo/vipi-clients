package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Static Italian (`it`) articulated prepositions, elisions, clitic clusters, and UniMorph decoders.
 */
internal object ItGrammarRules {
    data class ContrItSpec(
        val p1: String,
        val p2: String,
        val gloss: String,
        val features: Map<String, String>,
    )

    data class GlieSpec(
        val p2: String,
        val gloss: String,
        val features: Map<String, String>,
    )

    data class AuxItSpec(val subpos: String, val features: Map<String, String>)

    data class ClosedItSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
    )

    val RAW_CHUNK_RE =
        Regex(
            """['’]?[A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]++(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]++)*+['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…]+$""")
    val IT_LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ]""")
    val DECADE_APOS_RE = Regex("""^['’]\d{2}$""")
    val ELISION_PREFIX_IT_RE =
        Regex(
            """^(dell|all|dall|nell|sull|coll|gliel|quest|quell|bell|sant|grand|anch|dov|com|quant|nient|null|tutt|senz|sott|mezz|altr|un|[ldcnmtsv])['’](?=[A-Za-zÀ-ÖØ-öø-ÿ0-9])""",
            RegexOption.IGNORE_CASE,
        )

    val SENT_END_PUNCTS = setOf(".", "!", "?", "«", "\"", "“")
    val KEEP_WHOLE_APOS = setOf("po'", "fa'", "da'", "di'", "va'", "sta'", "be'", "mo'", "to'")

    val CONTR_IT: Map<String, ContrItSpec> =
        mapOf(
            "del" to
                ContrItSpec(
                    "di",
                    "il",
                    "of/from the · some (m.sg.)",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dello" to
                ContrItSpec(
                    "di",
                    "lo",
                    "of/from the · some (m.sg.)",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dell'" to
                ContrItSpec(
                    "di",
                    "l'",
                    "of/from the · some (+ vowel)",
                    mapOf("num" to "sg", "elided" to "yes"),
                ),
            "della" to
                ContrItSpec(
                    "di",
                    "la",
                    "of/from the · some (f.sg.)",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "dei" to
                ContrItSpec(
                    "di",
                    "i",
                    "of/from the · some (m.pl.)",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "degli" to
                ContrItSpec(
                    "di",
                    "gli",
                    "of/from the · some (m.pl.)",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "delle" to
                ContrItSpec(
                    "di",
                    "le",
                    "of/from the · some (f.pl.)",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "al" to ContrItSpec("a", "il", "to/at the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "allo" to
                ContrItSpec("a", "lo", "to/at the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "all'" to
                ContrItSpec(
                    "a",
                    "l'",
                    "to/at the (+ vowel)",
                    mapOf("num" to "sg", "elided" to "yes"),
                ),
            "alla" to
                ContrItSpec("a", "la", "to/at the (f.sg.)", mapOf("gen" to "f", "num" to "sg")),
            "ai" to ContrItSpec("a", "i", "to/at the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "agli" to
                ContrItSpec("a", "gli", "to/at the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "alle" to
                ContrItSpec("a", "le", "to/at the (f.pl.)", mapOf("gen" to "f", "num" to "pl")),
            "dal" to
                ContrItSpec(
                    "da",
                    "il",
                    "from/by/at the (m.sg.)",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dallo" to
                ContrItSpec(
                    "da",
                    "lo",
                    "from/by/at the (m.sg.)",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dall'" to
                ContrItSpec(
                    "da",
                    "l'",
                    "from/by/at the (+ vowel)",
                    mapOf("num" to "sg", "elided" to "yes"),
                ),
            "dalla" to
                ContrItSpec(
                    "da",
                    "la",
                    "from/by/at the (f.sg.)",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "dai" to
                ContrItSpec(
                    "da",
                    "i",
                    "from/by/at the (m.pl.)",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "dagli" to
                ContrItSpec(
                    "da",
                    "gli",
                    "from/by/at the (m.pl.)",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "dalle" to
                ContrItSpec(
                    "da",
                    "le",
                    "from/by/at the (f.pl.)",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "nel" to
                ContrItSpec("in", "il", "in/into the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "nello" to
                ContrItSpec("in", "lo", "in/into the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "nell'" to
                ContrItSpec(
                    "in",
                    "l'",
                    "in/into the (+ vowel)",
                    mapOf("num" to "sg", "elided" to "yes"),
                ),
            "nella" to
                ContrItSpec("in", "la", "in/into the (f.sg.)", mapOf("gen" to "f", "num" to "sg")),
            "nei" to
                ContrItSpec("in", "i", "in/into the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "negli" to
                ContrItSpec("in", "gli", "in/into the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "nelle" to
                ContrItSpec("in", "le", "in/into the (f.pl.)", mapOf("gen" to "f", "num" to "pl")),
            "sul" to
                ContrItSpec("su", "il", "on/about the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "sullo" to
                ContrItSpec("su", "lo", "on/about the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "sull'" to
                ContrItSpec(
                    "su",
                    "l'",
                    "on/about the (+ vowel)",
                    mapOf("num" to "sg", "elided" to "yes"),
                ),
            "sulla" to
                ContrItSpec("su", "la", "on/about the (f.sg.)", mapOf("gen" to "f", "num" to "sg")),
            "sui" to
                ContrItSpec("su", "i", "on/about the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "sugli" to
                ContrItSpec(
                    "su",
                    "gli",
                    "on/about the (m.pl.)",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "sulle" to
                ContrItSpec("su", "le", "on/about the (f.pl.)", mapOf("gen" to "f", "num" to "pl")),
            "col" to
                ContrItSpec("con", "il", "with the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "coi" to
                ContrItSpec("con", "i", "with the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "collo" to
                ContrItSpec("con", "lo", "with the (m.sg.)", mapOf("gen" to "m", "num" to "sg")),
            "colla" to
                ContrItSpec("con", "la", "with the (f.sg.)", mapOf("gen" to "f", "num" to "sg")),
            "cogli" to
                ContrItSpec("con", "gli", "with the (m.pl.)", mapOf("gen" to "m", "num" to "pl")),
            "colle" to
                ContrItSpec("con", "le", "with the (f.pl.)", mapOf("gen" to "f", "num" to "pl")),
        )

    val COMBINED_GLIE: Map<String, GlieSpec> =
        mapOf(
            "glielo" to
                GlieSpec(
                    "lo",
                    "it (m.) to him/her/Lei",
                    mapOf("per" to "3", "gen" to "m", "num" to "sg"),
                ),
            "gliela" to
                GlieSpec(
                    "la",
                    "it (f.) to him/her/Lei",
                    mapOf("per" to "3", "gen" to "f", "num" to "sg"),
                ),
            "glieli" to
                GlieSpec(
                    "li",
                    "them (m.) to him/her/Lei",
                    mapOf("per" to "3", "gen" to "m", "num" to "pl"),
                ),
            "gliele" to
                GlieSpec(
                    "le",
                    "them (f.) to him/her/Lei",
                    mapOf("per" to "3", "gen" to "f", "num" to "pl"),
                ),
            "gliene" to GlieSpec("ne", "of it/some to him/her/Lei", mapOf("per" to "3")),
            "gliel'" to
                GlieSpec(
                    "l'",
                    "it to him/her/Lei (+ vowel)",
                    mapOf("per" to "3", "elided" to "yes"),
                ),
        )

    val CLITIC_FIRST_E_MAP =
        mapOf("me" to "mi", "te" to "ti", "se" to "si", "ce" to "ci", "ve" to "vi")
    val CLITIC_SECOND_IT = setOf("lo", "la", "li", "le", "l'", "ne", "n'")

    val ENCLITIC_DOUBLES: List<Pair<String, List<Pair<String, String>>>> =
        listOf(
            "glielo" to listOf("gli" to "to him/her/Lei", "lo" to "it (m.)"),
            "gliela" to listOf("gli" to "to him/her/Lei", "la" to "it (f.)"),
            "glieli" to listOf("gli" to "to him/her/Lei", "li" to "them (m.)"),
            "gliele" to listOf("gli" to "to him/her/Lei", "le" to "them (f.)"),
            "gliene" to listOf("gli" to "to him/her/Lei", "ne" to "of it/some"),
            "melo" to listOf("mi" to "to me", "lo" to "it (m.)"),
            "mela" to listOf("mi" to "to me", "la" to "it (f.)"),
            "meli" to listOf("mi" to "to me", "li" to "them (m.)"),
            "mele" to listOf("mi" to "to me", "le" to "them (f.)"),
            "mene" to listOf("mi" to "self", "ne" to "of it/away"),
            "telo" to listOf("ti" to "to you", "lo" to "it (m.)"),
            "tela" to listOf("ti" to "to you", "la" to "it (f.)"),
            "teli" to listOf("ti" to "to you", "li" to "them (m.)"),
            "tele" to listOf("ti" to "to you", "le" to "them (f.)"),
            "tene" to listOf("ti" to "self", "ne" to "away/of it"),
            "selo" to listOf("si" to "self", "lo" to "it (m.)"),
            "sela" to listOf("si" to "self", "la" to "it (f.)"),
            "sene" to listOf("si" to "self", "ne" to "away/of it"),
            "celo" to listOf("ci" to "to us", "lo" to "it (m.)"),
            "cela" to listOf("ci" to "to us", "la" to "it (f.)"),
            "cene" to listOf("ci" to "to us", "ne" to "of it/away"),
            "velo" to listOf("vi" to "to you all", "lo" to "it (m.)"),
            "vela" to listOf("vi" to "to you all", "la" to "it (f.)"),
            "vene" to listOf("vi" to "to you all", "ne" to "of it/away"),
        )

    val ENCLITIC_SINGLES: Map<String, String> =
        mapOf(
            "mi" to "me / to me",
            "ti" to "you / to you",
            "si" to "oneself / each other",
            "ci" to "us / there / to it",
            "vi" to "you all / there",
            "gli" to "to him / them",
            "lo" to "him / it (m.)",
            "la" to "her / it (f.)",
            "li" to "them (m.)",
            "le" to "them (f.) / to her",
            "ne" to "of it / some",
        )

    val MONO_IMP_STEMS: Map<String, Pair<String, String>> =
        mapOf(
            "da" to ("dare" to "give"),
            "di" to ("dire" to "say / tell"),
            "fa" to ("fare" to "do / make"),
            "va" to ("andare" to "go"),
            "sta" to ("stare" to "stay / be"),
        )

    val ESSERE_FORMS: Map<String, AuxItSpec> =
        mapOf(
            "è" to AuxItSpec("3sg pres", mapOf("per" to "3", "num" to "sg", "tense" to "pres")),
            "sono" to AuxItSpec("1sg / 3pl pres", mapOf("tense" to "pres")),
            "sei" to AuxItSpec("2sg pres", mapOf("per" to "2", "num" to "sg", "tense" to "pres")),
            "siamo" to AuxItSpec("1pl pres", mapOf("per" to "1", "num" to "pl", "tense" to "pres")),
            "siete" to AuxItSpec("2pl pres", mapOf("per" to "2", "num" to "pl", "tense" to "pres")),
            "ero" to AuxItSpec("1sg impf", mapOf("per" to "1", "num" to "sg", "tense" to "impf")),
            "eri" to AuxItSpec("2sg impf", mapOf("per" to "2", "num" to "sg", "tense" to "impf")),
            "era" to AuxItSpec("3sg impf", mapOf("per" to "3", "num" to "sg", "tense" to "impf")),
            "eravamo" to
                AuxItSpec("1pl impf", mapOf("per" to "1", "num" to "pl", "tense" to "impf")),
            "erano" to AuxItSpec("3pl impf", mapOf("per" to "3", "num" to "pl", "tense" to "impf")),
            "fui" to AuxItSpec("1sg p.rem", mapOf("per" to "1", "num" to "sg", "tense" to "past")),
            "fu" to AuxItSpec("3sg p.rem", mapOf("per" to "3", "num" to "sg", "tense" to "past")),
            "furono" to
                AuxItSpec("3pl p.rem", mapOf("per" to "3", "num" to "pl", "tense" to "past")),
            "sarò" to AuxItSpec("1sg fut", mapOf("per" to "1", "num" to "sg", "tense" to "fut")),
            "sarai" to AuxItSpec("2sg fut", mapOf("per" to "2", "num" to "sg", "tense" to "fut")),
            "sarà" to AuxItSpec("3sg fut", mapOf("per" to "3", "num" to "sg", "tense" to "fut")),
            "saremo" to AuxItSpec("1pl fut", mapOf("per" to "1", "num" to "pl", "tense" to "fut")),
            "saranno" to AuxItSpec("3pl fut", mapOf("per" to "3", "num" to "pl", "tense" to "fut")),
            "sarei" to AuxItSpec("1sg cond", mapOf("per" to "1", "num" to "sg", "mood" to "cond")),
            "sarebbe" to
                AuxItSpec("3sg cond", mapOf("per" to "3", "num" to "sg", "mood" to "cond")),
            "sarebbero" to
                AuxItSpec("3pl cond", mapOf("per" to "3", "num" to "pl", "mood" to "cond")),
            "sia" to AuxItSpec("1/2/3sg subj", mapOf("num" to "sg", "mood" to "subj")),
            "siano" to AuxItSpec("3pl subj", mapOf("per" to "3", "num" to "pl", "mood" to "subj")),
            "fossi" to
                AuxItSpec(
                    "1/2sg impf.subj",
                    mapOf("num" to "sg", "mood" to "subj", "tense" to "impf"),
                ),
            "fosse" to
                AuxItSpec(
                    "3sg impf.subj",
                    mapOf("per" to "3", "num" to "sg", "mood" to "subj", "tense" to "impf"),
                ),
            "fossero" to
                AuxItSpec(
                    "3pl impf.subj",
                    mapOf("per" to "3", "num" to "pl", "mood" to "subj", "tense" to "impf"),
                ),
            "stato" to AuxItSpec("ptcp m.sg", mapOf("form" to "ptcp", "gen" to "m", "num" to "sg")),
            "stata" to AuxItSpec("ptcp f.sg", mapOf("form" to "ptcp", "gen" to "f", "num" to "sg")),
            "stati" to AuxItSpec("ptcp m.pl", mapOf("form" to "ptcp", "gen" to "m", "num" to "pl")),
            "state" to AuxItSpec("ptcp f.pl", mapOf("form" to "ptcp", "gen" to "f", "num" to "pl")),
            "essere" to AuxItSpec("infinitive", mapOf("form" to "inf")),
            "esser" to AuxItSpec("apoc. infinitive", mapOf("form" to "inf")),
        )

    val AVERE_FORMS: Map<String, AuxItSpec> =
        mapOf(
            "ho" to AuxItSpec("1sg pres", mapOf("per" to "1", "num" to "sg", "tense" to "pres")),
            "hai" to AuxItSpec("2sg pres", mapOf("per" to "2", "num" to "sg", "tense" to "pres")),
            "ha" to AuxItSpec("3sg pres", mapOf("per" to "3", "num" to "sg", "tense" to "pres")),
            "abbiamo" to
                AuxItSpec("1pl pres", mapOf("per" to "1", "num" to "pl", "tense" to "pres")),
            "avete" to AuxItSpec("2pl pres", mapOf("per" to "2", "num" to "pl", "tense" to "pres")),
            "hanno" to AuxItSpec("3pl pres", mapOf("per" to "3", "num" to "pl", "tense" to "pres")),
            "avevo" to AuxItSpec("1sg impf", mapOf("per" to "1", "num" to "sg", "tense" to "impf")),
            "aveva" to AuxItSpec("3sg impf", mapOf("per" to "3", "num" to "sg", "tense" to "impf")),
            "avevano" to
                AuxItSpec("3pl impf", mapOf("per" to "3", "num" to "pl", "tense" to "impf")),
            "ebbe" to AuxItSpec("3sg p.rem", mapOf("per" to "3", "num" to "sg", "tense" to "past")),
            "ebbero" to
                AuxItSpec("3pl p.rem", mapOf("per" to "3", "num" to "pl", "tense" to "past")),
            "avrò" to AuxItSpec("1sg fut", mapOf("per" to "1", "num" to "sg", "tense" to "fut")),
            "avrà" to AuxItSpec("3sg fut", mapOf("per" to "3", "num" to "sg", "tense" to "fut")),
            "avranno" to AuxItSpec("3pl fut", mapOf("per" to "3", "num" to "pl", "tense" to "fut")),
            "avrei" to AuxItSpec("1sg cond", mapOf("per" to "1", "num" to "sg", "mood" to "cond")),
            "avrebbe" to
                AuxItSpec("3sg cond", mapOf("per" to "3", "num" to "sg", "mood" to "cond")),
            "avrebbero" to
                AuxItSpec("3pl cond", mapOf("per" to "3", "num" to "pl", "mood" to "cond")),
            "abbia" to AuxItSpec("1/2/3sg subj", mapOf("num" to "sg", "mood" to "subj")),
            "abbiano" to
                AuxItSpec("3pl subj", mapOf("per" to "3", "num" to "pl", "mood" to "subj")),
            "avessi" to
                AuxItSpec(
                    "1/2sg impf.subj",
                    mapOf("num" to "sg", "mood" to "subj", "tense" to "impf"),
                ),
            "avesse" to
                AuxItSpec(
                    "3sg impf.subj",
                    mapOf("per" to "3", "num" to "sg", "mood" to "subj", "tense" to "impf"),
                ),
            "avessero" to
                AuxItSpec(
                    "3pl impf.subj",
                    mapOf("per" to "3", "num" to "pl", "mood" to "subj", "tense" to "impf"),
                ),
            "avuto" to AuxItSpec("ptcp", mapOf("form" to "ptcp", "gen" to "m", "num" to "sg")),
            "avere" to AuxItSpec("infinitive", mapOf("form" to "inf")),
            "aver" to AuxItSpec("apoc. infinitive", mapOf("form" to "inf")),
        )

    val APOCOPE_ADJ_DET: Map<String, ClosedItSpec> =
        mapOf(
            "bel" to ClosedItSpec("adj", "bello", "beautiful / nice (m.)", "m.sg apoc."),
            "begli" to ClosedItSpec("adj", "bello", "beautiful / nice (m.pl.)", "m.pl"),
            "bei" to ClosedItSpec("adj", "bello", "beautiful / nice (m.pl.)", "m.pl"),
            "quel" to ClosedItSpec("det", "quello", "that (m.)", "m.sg apoc."),
            "quegli" to ClosedItSpec("det", "quello", "those (m.pl.)", "m.pl"),
            "quei" to ClosedItSpec("det", "quello", "those (m.pl.)", "m.pl"),
            "buon" to ClosedItSpec("adj", "buono", "good (m.)", "m.sg apoc."),
            "gran" to ClosedItSpec("adj", "grande", "great / big", "apoc."),
            "san" to ClosedItSpec("adj", "santo", "Saint", "m.sg apoc."),
            "maggior" to ClosedItSpec("adj", "maggiore", "greater / main", "apoc."),
            "minor" to ClosedItSpec("adj", "minore", "lesser / minor", "apoc."),
            "miglior" to ClosedItSpec("adj", "migliore", "better / best", "apoc."),
            "peggior" to ClosedItSpec("adj", "peggiore", "worse / worst", "apoc."),
            "ben" to ClosedItSpec("adv", "bene", "well / quite", "apoc."),
            "nessun" to ClosedItSpec("det", "nessuno", "no / not any (m.)", "m.sg apoc."),
            "alcun" to ClosedItSpec("det", "alcuno", "any (m.)", "m.sg apoc."),
            "ciascun" to ClosedItSpec("det", "ciascuno", "each (m.)", "m.sg apoc."),
        )

    val ELIDED_WORDS_IT: Map<String, ClosedItSpec> =
        mapOf(
            "quest" to ClosedItSpec("det", "questo", "this", "it:elision:clitic_sub"),
            "quell" to ClosedItSpec("det", "quello", "that", "it:elision:clitic_sub"),
            "bell" to ClosedItSpec("adj", "bello", "beautiful / nice", "it:pos:adj"),
            "sant" to ClosedItSpec("adj", "santo", "Saint / holy", "it:pos:adj"),
            "grand" to ClosedItSpec("adj", "grande", "great / big", "it:pos:adj"),
            "anch" to ClosedItSpec("adv", "anche", "also / even", "it:elision:clitic_sub"),
            "dov" to ClosedItSpec("adv", "dove", "where", "it:elision:clitic_sub"),
            "com" to ClosedItSpec("adv", "come", "how / like", "it:elision:clitic_sub"),
            "quant" to ClosedItSpec("adv", "quanto", "how much", "it:elision:clitic_sub"),
            "nient" to ClosedItSpec("pron", "niente", "nothing", "it:elision:clitic_sub"),
            "null" to ClosedItSpec("pron", "nulla", "nothing", "it:elision:clitic_sub"),
            "tutt" to ClosedItSpec("adv", "tutto", "all / quite", "it:elision:clitic_sub"),
            "senz" to ClosedItSpec("prep", "senza", "without", "it:prep:core"),
            "sott" to ClosedItSpec("prep", "sotto", "under", "it:prep:core"),
            "mezz" to ClosedItSpec("adj", "mezzo", "half", "it:pos:adj"),
            "altr" to ClosedItSpec("adj", "altro", "other", "it:pos:adj"),
        )

    val CARDINAL_NUMS =
        setOf(
            "zero",
            "due",
            "tre",
            "quattro",
            "cinque",
            "sette",
            "otto",
            "nove",
            "dieci",
            "undici",
            "dodici",
            "tredici",
            "quattordici",
            "quindici",
            "sedici",
            "diciassette",
            "diciotto",
            "diciannove",
            "venti",
            "ventuno",
            "ventotto",
            "trenta",
            "quaranta",
            "cinquanta",
            "sessanta",
            "settanta",
            "ottanta",
            "novanta",
            "cento",
            "mille",
            "mila",
        )

    val CLOSED_EXACT: Map<String, ClosedItSpec> =
        mapOf(
            "di" to ClosedItSpec("prep", "di", "of / from", ""),
            "a" to ClosedItSpec("prep", "a", "to / at / in", ""),
            "ad" to ClosedItSpec("prep", "a", "to / at (+ vowel)", ""),
            "da" to ClosedItSpec("prep", "da", "from / since / at [place]", ""),
            "in" to ClosedItSpec("prep", "in", "in / to", ""),
            "con" to ClosedItSpec("prep", "con", "with", ""),
            "su" to ClosedItSpec("prep", "su", "on / about", ""),
            "per" to ClosedItSpec("prep", "per", "for / through", ""),
            "tra" to ClosedItSpec("prep", "tra", "between / in [delay]", ""),
            "fra" to ClosedItSpec("prep", "fra", "between / in [delay]", ""),
            "senza" to ClosedItSpec("prep", "senza", "without", ""),
            "durante" to ClosedItSpec("prep", "durante", "during", ""),
            "contro" to ClosedItSpec("prep", "contro", "against", ""),
            "verso" to ClosedItSpec("prep", "verso", "toward / around", ""),
            "sotto" to ClosedItSpec("prep", "sotto", "under", ""),
            "sopra" to ClosedItSpec("prep", "sopra", "above / on", ""),
            "dentro" to ClosedItSpec("prep", "dentro", "inside", ""),
            "fino" to ClosedItSpec("prep", "fino", "until / up to (+ a)", ""),
            "secondo" to ClosedItSpec("prep", "secondo", "according to", ""),
            "presso" to ClosedItSpec("prep", "presso", "at / near / with", ""),
            "oltre" to ClosedItSpec("prep", "oltre", "beyond / over", ""),
            "attraverso" to ClosedItSpec("prep", "attraverso", "through / across", ""),
            "lungo" to ClosedItSpec("prep", "lungo", "along", ""),
            "tuttavia" to ClosedItSpec("adv", "tuttavia", "however / nevertheless", ""),
            "circa" to ClosedItSpec("adv", "circa", "approximately / about", ""),
            "intorno" to ClosedItSpec("adv", "intorno", "around", ""),
            "spesso" to ClosedItSpec("adv", "spesso", "often", ""),
            "inoltre" to ClosedItSpec("adv", "inoltre", "furthermore / besides", ""),
            "infatti" to ClosedItSpec("adv", "infatti", "indeed / in fact", ""),
            "forse" to ClosedItSpec("adv", "forse", "maybe / perhaps", ""),
            "quasi" to ClosedItSpec("adv", "quasi", "almost", ""),
            "insieme" to ClosedItSpec("adv", "insieme", "together", ""),
            "stesso" to ClosedItSpec("adj", "stesso", "same / -self (m.)", "m"),
            "stessa" to ClosedItSpec("adj", "stesso", "same / -self (f.)", "f"),
            "stessi" to ClosedItSpec("adj", "stesso", "same / -selves (m.pl.)", "m.pl"),
            "stesse" to ClosedItSpec("adj", "stesso", "same / -selves (f.pl.)", "f.pl"),
            "alcuni" to ClosedItSpec("det", "alcuno", "some / a few (m.pl.)", "m.pl"),
            "alcune" to ClosedItSpec("det", "alcuno", "some / a few (f.pl.)", "f.pl"),
            "e" to ClosedItSpec("conj", "e", "and", ""),
            "ed" to ClosedItSpec("conj", "e", "and (+ vowel)", ""),
            "ma" to ClosedItSpec("conj", "ma", "but", ""),
            "o" to ClosedItSpec("conj", "o", "or", ""),
            "od" to ClosedItSpec("conj", "o", "or (+ vowel)", ""),
            "però" to ClosedItSpec("conj", "però", "however / though", ""),
            "quindi" to ClosedItSpec("conj", "quindi", "therefore / so", ""),
            "perché" to ClosedItSpec("conj_sub", "perché", "why / because", ""),
            "quando" to ClosedItSpec("conj_sub", "quando", "when", ""),
            "mentre" to ClosedItSpec("conj_sub", "mentre", "while / whereas", ""),
            "se" to ClosedItSpec("conj_sub", "se", "if / whether", ""),
            "sebbene" to ClosedItSpec("conj_sub", "sebbene", "although (+ subj.)", ""),
            "benché" to ClosedItSpec("conj_sub", "benché", "although (+ subj.)", ""),
            "nonostante" to ClosedItSpec("conj_sub", "nonostante", "despite / although", ""),
            "finché" to ClosedItSpec("conj_sub", "finché", "until / as long as", ""),
            "purché" to ClosedItSpec("conj_sub", "purché", "provided that (+ subj.)", ""),
            "il" to ClosedItSpec("det", "il", "the (m.sg.)", "m"),
            "i" to ClosedItSpec("det", "il", "the (m.pl.)", "m.pl"),
            "un" to ClosedItSpec("det", "uno", "a / one (m. — no apostrophe!)", "m"),
            "uno" to ClosedItSpec("det", "uno", "a / one (m. + sC/z)", "m"),
            "una" to ClosedItSpec("det", "uno", "a / one (f.)", "f"),
            "mio" to ClosedItSpec("det", "mio", "my (m.sg.)", "m"),
            "mia" to ClosedItSpec("det", "mio", "my (f.sg.)", "f"),
            "miei" to ClosedItSpec("det", "mio", "my (m.pl.)", "m.pl"),
            "mie" to ClosedItSpec("det", "mio", "my (f.pl.)", "f.pl"),
            "tuo" to ClosedItSpec("det", "tuo", "your (m.sg.)", "m"),
            "tua" to ClosedItSpec("det", "tuo", "your (f.sg.)", "f"),
            "tuoi" to ClosedItSpec("det", "tuo", "your (m.pl.)", "m.pl"),
            "tue" to ClosedItSpec("det", "tuo", "your (f.pl.)", "f.pl"),
            "suo" to ClosedItSpec("det", "suo", "his / her / Lei’s (m.)", "m"),
            "sua" to ClosedItSpec("det", "suo", "his / her / Lei’s (f.)", "f"),
            "suoi" to ClosedItSpec("det", "suo", "his / her (m.pl.)", "m.pl"),
            "sue" to ClosedItSpec("det", "suo", "his / her (f.pl.)", "f.pl"),
            "nostro" to ClosedItSpec("det", "nostro", "our (m.sg.)", "m"),
            "nostra" to ClosedItSpec("det", "nostro", "our (f.sg.)", "f"),
            "nostri" to ClosedItSpec("det", "nostro", "our (m.pl.)", "m.pl"),
            "nostre" to ClosedItSpec("det", "nostro", "our (f.pl.)", "f.pl"),
            "vostro" to ClosedItSpec("det", "vostro", "your pl. (m.)", "m"),
            "vostra" to ClosedItSpec("det", "vostro", "your pl. (f.)", "f"),
            "vostri" to ClosedItSpec("det", "vostro", "your pl. (m.pl.)", "m.pl"),
            "vostre" to ClosedItSpec("det", "vostro", "your pl. (f.pl.)", "f.pl"),
            "proprio" to ClosedItSpec("det", "proprio", "one’s own / really", "m"),
            "propria" to ClosedItSpec("det", "proprio", "one’s own (f.)", "f"),
            "propri" to ClosedItSpec("det", "proprio", "one’s own (m.pl.)", "m.pl"),
            "proprie" to ClosedItSpec("det", "proprio", "one’s own (f.pl.)", "f.pl"),
            "ogni" to ClosedItSpec("det", "ogni", "each / every (+ sg.!)", "sg"),
            "qualche" to ClosedItSpec("det", "qualche", "some / a few (+ sg.!)", "sg"),
            "qualsiasi" to ClosedItSpec("det", "qualsiasi", "any", ""),
            "io" to ClosedItSpec("pron", "io", "I", "1sg"),
            "tu" to ClosedItSpec("pron", "tu", "you (informal)", "2sg"),
            "lui" to ClosedItSpec("pron", "lui", "he / him", "3sg m"),
            "lei" to ClosedItSpec("pron", "lei", "she / her (Lei = formal you)", "3sg f"),
            "noi" to ClosedItSpec("pron", "noi", "we / us", "1pl"),
            "voi" to ClosedItSpec("pron", "voi", "you all (2pl)", "2pl"),
            "loro" to ClosedItSpec("pron", "loro", "they / them / their", "3pl"),
            "sé" to ClosedItSpec("pron", "sé", "oneself (tonic)", "refl"),
            "cui" to ClosedItSpec("pron", "cui", "whom / which (after prep.)", "rel"),
            "chi" to ClosedItSpec("pron", "chi", "who / whoever", "rel/wh"),
            "ciò" to ClosedItSpec("pron", "ciò", "that / what", "dem"),
            "qualcosa" to ClosedItSpec("pron", "qualcosa", "something", "indef"),
            "qualcuno" to ClosedItSpec("pron", "qualcuno", "someone", "indef"),
            "niente" to ClosedItSpec("pron", "niente", "nothing / anything", "neg"),
            "nulla" to ClosedItSpec("pron", "nulla", "nothing", "neg"),
            "nessuno" to ClosedItSpec("pron", "nessuno", "no one / nobody", "neg"),
            "mi" to ClosedItSpec("pron", "mi", "me / to me", "1sg clitic"),
            "ti" to ClosedItSpec("pron", "ti", "you / to you", "2sg clitic"),
            "si" to ClosedItSpec("pron", "si", "oneself / impersonal one", "3 clitic"),
            "sì" to ClosedItSpec("adv", "sì", "yes", ""),
            "ci" to ClosedItSpec("pron", "ci", "us / there / about it", "clitic"),
            "vi" to ClosedItSpec("pron", "vi", "you all / there", "2pl clitic"),
            "ne" to ClosedItSpec("pron", "ne", "of it / some / from there", "clitic"),
            "né" to ClosedItSpec("conj", "né", "neither / nor", "neg"),
            "non" to ClosedItSpec("adv", "non", "not", "neg"),
            "più" to ClosedItSpec("adv", "più", "more / most / anymore", ""),
            "già" to ClosedItSpec("adv", "già", "already / right!", ""),
            "ancora" to ClosedItSpec("adv", "ancora", "still / yet / again / more", ""),
            "sempre" to ClosedItSpec("adv", "sempre", "always", ""),
            "mai" to ClosedItSpec("adv", "mai", "never / ever", "neg"),
            "anche" to ClosedItSpec("adv", "anche", "also / too / even", ""),
            "molto" to ClosedItSpec("adv", "molto", "very / much", ""),
            "poco" to ClosedItSpec("adv", "poco", "little / not much", ""),
            "bene" to ClosedItSpec("adv", "bene", "well", ""),
            "male" to ClosedItSpec("adv", "male", "badly", ""),
            "così" to ClosedItSpec("adv", "così", "so / like this", ""),
            "qui" to ClosedItSpec("adv", "qui", "here", ""),
            "qua" to ClosedItSpec("adv", "qua", "over here", ""),
            "lì" to ClosedItSpec("adv", "lì", "there", ""),
            "là" to ClosedItSpec("adv", "là", "over there", ""),
            "dove" to ClosedItSpec("adv", "dove", "where", ""),
            "oggi" to ClosedItSpec("adv", "oggi", "today", ""),
            "ieri" to ClosedItSpec("adv", "ieri", "yesterday", ""),
            "domani" to ClosedItSpec("adv", "domani", "tomorrow", ""),
            "subito" to ClosedItSpec("adv", "subito", "right away", ""),
            "adesso" to ClosedItSpec("adv", "adesso", "now", ""),
            "ora" to ClosedItSpec("adv", "ora", "now (or noun: hour)", ""),
            "ecco" to ClosedItSpec("adv", "ecco", "here is / there you go!", ""),
        )

    val VERB_LOOKALIKES_IT =
        setOf(
            "va",
            "vado",
            "vai",
            "vanno",
            "fa",
            "faccio",
            "fai",
            "fanno",
            "sta",
            "sto",
            "stai",
            "stanno",
            "puo",
            "posso",
            "vuole",
            "voglio",
            "deve",
            "devo",
            "sa",
            "so",
            "dice",
            "dico",
            "vede",
            "vedo",
            "viene",
            "vengo",
            "do",
            "piace",
            "piacciono",
            "ci",
            "ne",
        )
    val NON_VERB_LOOKALIKES_IT =
        setOf("da", "e", "la", "le", "lo", "li", "gli", "parte", "lavoro", "volta", "causa", "fine")
    val KNOWN_PARTICIPLES_IT =
        setOf(
            "stato",
            "stata",
            "stati",
            "state",
            "avuto",
            "fatto",
            "fatta",
            "fatti",
            "fatte",
            "detto",
            "detta",
            "visto",
            "vista",
            "visti",
            "viste",
            "scritto",
            "letto",
            "preso",
            "messo",
            "venuto",
            "venuta",
            "andato",
            "andata",
            "andati",
            "andate",
        )
    val ENCLITIC_FAST_TAILS =
        listOf(
            "glielo",
            "gliela",
            "glieli",
            "gliele",
            "gliene",
            "melo",
            "mela",
            "telo",
            "tela",
            "selo",
            "celo",
            "mmi",
            "cci",
            "ttene",
            "arlo",
            "erlo",
            "irlo",
            "arsi",
            "ersi",
            "irsi",
            "ndosi",
            "ndogli",
            "ndolo",
        )

    fun foldIt(s: String): String {
        val t = s.lowercase(Locale.ROOT).trim().replace('’', '\'')
        return V2GrammarPackEngine.stripNonSpacingMarks(t)
    }

    fun humanItFeats(feats: String): Triple<Map<String, String>, List<String>, String> {
        val parts = feats.split(';').toSet()
        if ("NFIN" in parts)
            return Triple(mapOf("form" to "inf"), listOf("it:form:NFIN"), "infinitive")
        if ("V.CVB" in parts)
            return Triple(mapOf("form" to "gerund"), listOf("it:form:CVB"), "gerundio")
        if ("V.PTCP" in parts && "PRS" !in parts) {
            val f = LinkedHashMap<String, String>()
            f["form"] = "ptcp"
            if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
            if ("PL" in parts) f["num"] = "pl" else if ("SG" in parts) f["num"] = "sg"
            return Triple(f, listOf("it:form:PTCP"), "past participle")
        }
        val f = LinkedHashMap<String, String>()
        val cards = mutableListOf<String>()
        decodeItMoodAndTense(parts, f, cards)
        for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
        if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
        if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
        val perNum = f["per"]?.let { "$it${f["num"].orEmpty()}" } ?: f["num"].orEmpty()
        val lbl =
            listOf(perNum, f["gen"].orEmpty(), f["tense"].orEmpty(), f["mood"].orEmpty())
                .filter(String::isNotEmpty)
                .joinToString(" ")
        return Triple(f, cards, lbl)
    }

    private fun decodeItMoodAndTense(
        parts: Set<String>,
        f: MutableMap<String, String>,
        cards: MutableList<String>,
    ) {
        when {
            "SBJV" in parts -> {
                f["mood"] = "subj"
                cards += "it:mood:SBJV"
            }
            "IMP" in parts -> {
                f["mood"] = "imp"
                cards += "it:mood:IMP"
            }
            "COND" in parts -> {
                f["mood"] = "cond"
                cards += "it:mood:COND"
            }
            "IND" in parts -> f["mood"] = "ind"
        }
        val mood = f["mood"]
        when {
            "PST" in parts && "IPFV" in parts -> {
                f["tense"] = "impf"
                if (mood != "subj") cards += "it:tense:IPFV"
            }
            "PST" in parts && "PFV" in parts -> {
                f["tense"] = "past"
                cards += "it:tense:PST_PFV"
            }
            "PST" in parts && mood == "subj" -> f["tense"] = "impf"
            "FUT" in parts -> {
                f["tense"] = "fut"
                cards += "it:tense:FUT"
            }
            "PRS" in parts && mood !in setOf("subj", "imp", "cond") -> {
                f["tense"] = "pres"
                cards += "it:tense:PRS"
            }
        }
    }
}
