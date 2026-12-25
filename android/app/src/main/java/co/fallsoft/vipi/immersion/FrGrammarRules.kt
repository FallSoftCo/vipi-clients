package co.fallsoft.vipi.immersion

/** Static French (`fr`) linguistic rule tables mirroring `vipi-grammar-lab/engine/fr_rules.py`. */
internal object FrGrammarRules {
    data class ContrSpec(
        val p1: String,
        val p2: String,
        val gloss: String,
        val cardId: String,
        val features: Map<String, String>,
    )

    data class ClosedSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
    )

    data class AuxFormSpec(val subpos: String, val features: Map<String, String>)

    data class ElidedStaticSpec(
        val reading: String,
        val gloss: String,
        val sense: String,
        val lemma: String,
        val pos: String,
        val subpos: String,
        val morphGloss: String,
        val morphRole: String,
        val features: Map<String, String>,
        val note: String,
        val cardId: String,
        val conceptPos: String,
        val extraConcepts: List<String>,
    )

    val RAW_CHUNK_RE =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9]+(?:['’\-][A-Za-zÀ-ÖØ-öø-ÿŒœÆæ0-9]+)*['’]?|[.,!?;:()\[\]"“”«»—–…]+|\s+|."""
        )
    val ELISION_PREFIX_RE =
        Regex(
            """^(jusqu|lorsqu|puisqu|quoiqu|[ldqjncmst])['’](?=[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ])""",
            RegexOption.IGNORE_CASE,
        )
    val INV_PRON_SUFFIX_RE =
        Regex(
            """^([A-Za-zÀ-ÖØ-öø-ÿŒœÆæ]{2,})(-t-(?:il|elle|on)|-(?:je|tu|il|ils|elle|elles|on|nous|vous|ce|ci|là|la))$""",
            RegexOption.IGNORE_CASE,
        )
    val IMP_ENCLITIC_RE =
        Regex(
            """^([A-Za-zÀ-ÖØ-öø-ÿŒœÆæ]{2,})(-(?:le|la|les|lui|leur))?(-(?:moi|toi|nous|vous|lui|leur|le|la|les|y|en))$""",
            RegexOption.IGNORE_CASE,
        )
    val VOWEL_INITIAL_RE = Regex("""^[aeiouyàâäéèêëîïôöùûüœæh]""", RegexOption.IGNORE_CASE)
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…]+$""")
    val FR_LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿŒœÆæ]""")
    val WS_RE = Regex("""\s+""")

    val PARADIGM_TARGETS =
        listOf(
            "1s_pres" to "V;IND;PRS;1;SG",
            "3s_pres" to "V;IND;PRS;3;SG",
            "1p_pres" to "V;IND;PRS;1;PL",
            "1s_impf" to "V;IND;PST;IPFV;1;SG",
            "1s_fut" to "V;IND;FUT;1;SG",
            "1s_sbjv" to "V;SBJV;PRS;1;SG",
            "participle" to "V.PTCP;PST;MASC;SG",
        )

    val VERB_LOOKALIKE_HINTS =
        setOf(
            "est",
            "sont",
            "suis",
            "es",
            "sommes",
            "etes",
            "etait",
            "etaient",
            "sera",
            "soit",
            "a",
            "ai",
            "as",
            "avons",
            "avez",
            "ont",
            "avait",
            "avaient",
            "aura",
            "ait",
            "va",
            "vais",
            "vont",
            "peut",
            "veut",
            "doit",
            "faut",
            "fait",
            "dit",
            "voit",
            "sait",
            "y",
            "en",
            "lui",
            "leur",
        )
    val KEEP_WHOLE_APOS =
        setOf(
            "aujourd'hui",
            "quelqu'un",
            "quelqu'une",
            "quelques-uns",
            "quelques-unes",
            "main-d'oeuvre",
            "chef-d'oeuvre",
            "chefs-d'oeuvre",
            "hors-d'oeuvre",
            "presqu'ile",
            "prud'homme",
            "prud'hommes",
            "entr'acte",
            "trompe-l'oeil",
            "porte-d'or",
            "didn't",
            "don't",
        )
    val KEEP_HYPHEN_COMPOUNDS =
        setOf(
            "peut-etre",
            "rendez-vous",
            "au-dela",
            "au-dessus",
            "au-dessous",
            "entre-temps",
            "c'est-a-dire",
            "vis-a-vis",
            "apres-midi",
            "week-end",
            "grand-pere",
            "grand-mere",
            "grands-parents",
            "petit-fils",
            "petite-fille",
            "beau-pere",
            "belle-mere",
            "sud-est",
            "sud-ouest",
            "nord-est",
            "nord-ouest",
            "etats-unis",
            "royaume-uni",
            "grande-bretagne",
            "basse-autriche",
            "basse-californie",
            "haute-garonne",
            "asie-pacifique",
            "porte-parole",
            "savoir-faire",
            "laissez-passer",
            "soi-disant",
        )
    val DEM_PRON_STEMS = setOf("celui", "celle", "ceux", "celles")
    val NEG_CARD_NORMS =
        setOf("ne", "n'", "pas", "jamais", "rien", "personne", "aucun", "aucune", "guere", "ni")
    val ME_TE_SE_NORMS = setOf("me", "m'", "te", "t'", "se", "s'")
    val LE_CLITIC_NORMS = setOf("le", "la", "l'", "les")
    val POS_DEFAULT_CARD =
        mapOf(
            "pron" to "fr:pron:subj_tonic",
            "det" to "fr:det:core",
            "prep" to "fr:prep:core",
            "conj" to "fr:conj:core",
            "conj_sub" to "fr:conj:core",
            "adj" to "fr:pos:adj",
            "adv" to "fr:pos:adv",
            "part" to "fr:pos:adv",
            "intj" to "fr:pos:adv",
            "propn" to "fr:pos:propn_num",
            "num" to "fr:pos:propn_num",
        )
    val PTCP_ENDINGS = listOf("ée", "ées", "és", "ie", "ies", "ue", "ues")
    val INV_GLOSS_MAP =
        mapOf(
            "il" to "he/it",
            "elle" to "she/it",
            "ils" to "they (m.)",
            "elles" to "they (f.)",
            "on" to "one/we",
            "ce" to "it/that",
            "je" to "I",
            "tu" to "you",
            "nous" to "we",
            "vous" to "you",
            "moi" to "me",
            "toi" to "you",
            "lui" to "to him/her",
            "leur" to "to them",
            "y" to "there",
            "en" to "of it",
            "ci" to "here",
            "là" to "there",
            "la" to "there",
        )
    val ELIDED_D_NEG_PREV = setOf("pas", "plus", "jamais", "rien", "point")
    val ELIDED_D_ADJ_NEXT =
        setOf("autres", "bons", "bonnes", "grands", "grandes", "nouveaux", "nouvelles")
    val QUE_CONJ_PREV =
        setOf(
            "alors",
            "bien",
            "parce",
            "pendant",
            "tandis",
            "autant",
            "plus",
            "moins",
            "aussi",
            "sans",
            "avant",
            "apres",
            "depuis",
            "des",
            "jusqu'",
        )
    val TU_COLLOQ_NEXT =
        setOf("as", "es", "avais", "etais", "auras", "iras", "inquiete", "inquietes")
    val TU_COLLOQ_BLOCK_PREV = setOf("je", "il", "elle", "on", "ne", "qui")
    val ELIDED_SUB_MAP =
        mapOf(
            "jusqu" to "until / up to",
            "lorsqu" to "when",
            "puisqu" to "since",
            "quoiqu" to "although",
        )
    val ELIDED_STATIC_MAP =
        mapOf(
            "n" to
                ElidedStaticSpec(
                    "/n/",
                    "not (ne…)",
                    "elided pre-verbal negator ne before vowel/mute h",
                    "ne",
                    "adv",
                    "neg proclitic",
                    "not",
                    "particle",
                    mapOf("neg" to "yes", "elided" to "yes"),
                    "First half of French two-part negation (n’… pas / plus / jamais / rien).",
                    "fr:elision:ne",
                    "part",
                    listOf("fr:ne_pas_negation", "fr:elision_liaison"),
                ),
            "c" to
                ElidedStaticSpec(
                    "/s/",
                    "it / that",
                    "elided demonstrative pronoun ce before être (c’est / c’était)",
                    "ce",
                    "pron",
                    "dem",
                    "it/that",
                    "pron",
                    mapOf("elided" to "yes"),
                    "ce elides to c’ before forms of être starting with e- (c’est, c’était).",
                    "fr:elision:ce",
                    "pron",
                    listOf("fr:elision_liaison"),
                ),
            "m" to
                ElidedStaticSpec(
                    "/m/",
                    "me / to me",
                    "elided 1st-person object/reflexive clitic me",
                    "me",
                    "pron",
                    "1sg clitic",
                    "me",
                    "clitic",
                    mapOf("per" to "1", "num" to "sg", "elided" to "yes"),
                    "Object/reflexive clitic me elided before a vowel or mute h.",
                    "fr:clitic:me_te_se",
                    "pron",
                    listOf("fr:clitic_order", "fr:elision_liaison"),
                ),
        )
    val CONTR_FR =
        mapOf(
            "au" to
                ContrSpec(
                    "à",
                    "le",
                    "to/at the (m.)",
                    "fr:contr:au",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "aux" to ContrSpec("à", "les", "to/at the (pl.)", "fr:contr:au", mapOf("num" to "pl")),
            "du" to
                ContrSpec(
                    "de",
                    "le",
                    "of the / some (m.)",
                    "fr:contr:du",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "duquel" to
                ContrSpec(
                    "de",
                    "lequel",
                    "of which (m.sg.)",
                    "fr:contr:du",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "desquels" to
                ContrSpec(
                    "de",
                    "lesquels",
                    "of which (m.pl.)",
                    "fr:contr:du",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "desquelles" to
                ContrSpec(
                    "de",
                    "lesquelles",
                    "of which (f.pl.)",
                    "fr:contr:du",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "auquel" to
                ContrSpec(
                    "à",
                    "lequel",
                    "to which (m.sg.)",
                    "fr:contr:au",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "auxquels" to
                ContrSpec(
                    "à",
                    "lesquels",
                    "to which (m.pl.)",
                    "fr:contr:au",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "auxquelles" to
                ContrSpec(
                    "à",
                    "lesquelles",
                    "to which (f.pl.)",
                    "fr:contr:au",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
        )
    val LE_PREP_PREV =
        setOf(
            "dans",
            "sur",
            "pour",
            "avec",
            "sans",
            "chez",
            "par",
            "vers",
            "sous",
            "entre",
            "contre",
            "de",
            "à",
            "a",
        )
    val CE_PRON_NEXT =
        setOf(
            "est",
            "sont",
            "etait",
            "etaient",
            "sera",
            "serait",
            "soit",
            "qui",
            "que",
            "qu'",
            "dont",
        )
    val EST_COMPASS_PREV = setOf("l'", "au", "du", "nord", "sud")
    val DET_PREV =
        setOf(
            "le",
            "la",
            "les",
            "l'",
            "un",
            "une",
            "des",
            "du",
            "au",
            "aux",
            "mon",
            "ma",
            "mes",
            "ton",
            "ta",
            "tes",
            "son",
            "sa",
            "ses",
            "notre",
            "nos",
            "votre",
            "vos",
            "leur",
            "leurs",
            "ce",
            "cet",
            "cette",
            "ces",
            "quelques",
            "plusieurs",
        )
    val AUX_PREV =
        setOf(
            "ai",
            "as",
            "a",
            "avons",
            "avez",
            "ont",
            "avais",
            "avait",
            "avaient",
            "suis",
            "es",
            "est",
            "sommes",
            "etes",
            "sont",
            "etais",
            "etait",
            "etaient",
            "ete",
            "etre",
            "avoir",
            "pas",
            "deja",
            "bien",
            "jamais",
            "plus",
        )
    val CLOSED_LEX_POS = setOf("prep", "conj", "det", "pron", "adv", "intj")
    val PREVERB_CLITICS =
        setOf(
            "me",
            "m'",
            "te",
            "t'",
            "se",
            "s'",
            "nous",
            "vous",
            "le",
            "la",
            "l'",
            "les",
            "lui",
            "leur",
            "y",
            "en",
        )
    val NEG_SECOND =
        setOf(
            "pas",
            "jamais",
            "plus",
            "rien",
            "personne",
            "aucun",
            "aucune",
            "guere",
            "guère",
            "point",
            "ni",
        )
    val PC_MID_ADVERBS =
        setOf("pas", "jamais", "plus", "deja", "bien", "encore", "toujours", "tout", "rien")
    val CLITIC_PREV_SUBJECTS =
        setOf("je", "tu", "il", "elle", "on", "ils", "elles", "ne", "n'", "qui")
    val SINGLE_CLITIC_TRIGGERS = setOf("y", "en", "lui", "leur")
    val LIAISON_TRIGGERS =
        mapOf(
            "les" to "[lez‿]",
            "des" to "[dez‿]",
            "ces" to "[sez‿]",
            "mes" to "[mez‿]",
            "tes" to "[tez‿]",
            "ses" to "[sez‿]",
            "aux" to "[oz‿]",
            "nous" to "[nuz‿]",
            "vous" to "[vuz‿]",
            "ils" to "[ilz‿]",
            "elles" to "[ɛlz‿]",
            "un" to "[œ̃n‿]",
            "on" to "[ɔ̃n‿]",
            "en" to "[ɑ̃n‿]",
            "mon" to "[mɔ̃n‿]",
            "ton" to "[tɔ̃n‿]",
            "son" to "[sɔ̃n‿]",
            "est" to "[ɛt‿]",
            "c'est" to "[sɛt‿]",
            "petit" to "[pətit‿]",
            "grand" to "[ɡʁɑ̃t‿]",
            "tout" to "[tut‿]",
            "très" to "[tʁɛz‿]",
        )
    val ETRE_FORMS =
        mapOf(
            "est" to AuxFormSpec("3s pres", mapOf("per" to "3", "num" to "sg", "tense" to "pres")),
            "sont" to AuxFormSpec("3p pres", mapOf("per" to "3", "num" to "pl", "tense" to "pres")),
            "suis" to AuxFormSpec("1s pres", mapOf("per" to "1", "num" to "sg", "tense" to "pres")),
            "es" to AuxFormSpec("2s pres", mapOf("per" to "2", "num" to "sg", "tense" to "pres")),
            "sommes" to
                AuxFormSpec("1p pres", mapOf("per" to "1", "num" to "pl", "tense" to "pres")),
            "êtes" to AuxFormSpec("2p pres", mapOf("per" to "2", "num" to "pl", "tense" to "pres")),
            "était" to
                AuxFormSpec("3s impf", mapOf("per" to "3", "num" to "sg", "tense" to "impf")),
            "étaient" to
                AuxFormSpec("3p impf", mapOf("per" to "3", "num" to "pl", "tense" to "impf")),
            "étais" to AuxFormSpec("1/2s impf", mapOf("num" to "sg", "tense" to "impf")),
            "étions" to
                AuxFormSpec("1p impf", mapOf("per" to "1", "num" to "pl", "tense" to "impf")),
            "sera" to AuxFormSpec("3s fut", mapOf("per" to "3", "num" to "sg", "tense" to "fut")),
            "seront" to AuxFormSpec("3p fut", mapOf("per" to "3", "num" to "pl", "tense" to "fut")),
            "serait" to
                AuxFormSpec("3s cond", mapOf("per" to "3", "num" to "sg", "mood" to "cond")),
            "soit" to AuxFormSpec("3s subj", mapOf("per" to "3", "num" to "sg", "mood" to "subj")),
            "soient" to
                AuxFormSpec("3p subj", mapOf("per" to "3", "num" to "pl", "mood" to "subj")),
            "été" to AuxFormSpec("participle", mapOf("form" to "ptcp")),
            "fus" to AuxFormSpec("1/2s past", mapOf("tense" to "past")),
            "fut" to AuxFormSpec("3s past", mapOf("per" to "3", "num" to "sg", "tense" to "past")),
        )
    val AVOIR_FORMS =
        mapOf(
            "a" to AuxFormSpec("3s pres", mapOf("per" to "3", "num" to "sg", "tense" to "pres")),
            "ai" to AuxFormSpec("1s pres", mapOf("per" to "1", "num" to "sg", "tense" to "pres")),
            "as" to AuxFormSpec("2s pres", mapOf("per" to "2", "num" to "sg", "tense" to "pres")),
            "avons" to
                AuxFormSpec("1p pres", mapOf("per" to "1", "num" to "pl", "tense" to "pres")),
            "avez" to AuxFormSpec("2p pres", mapOf("per" to "2", "num" to "pl", "tense" to "pres")),
            "ont" to AuxFormSpec("3p pres", mapOf("per" to "3", "num" to "pl", "tense" to "pres")),
            "avait" to
                AuxFormSpec("3s impf", mapOf("per" to "3", "num" to "sg", "tense" to "impf")),
            "avaient" to
                AuxFormSpec("3p impf", mapOf("per" to "3", "num" to "pl", "tense" to "impf")),
            "avais" to AuxFormSpec("1/2s impf", mapOf("num" to "sg", "tense" to "impf")),
            "aura" to AuxFormSpec("3s fut", mapOf("per" to "3", "num" to "sg", "tense" to "fut")),
            "auront" to AuxFormSpec("3p fut", mapOf("per" to "3", "num" to "pl", "tense" to "fut")),
            "aurait" to
                AuxFormSpec("3s cond", mapOf("per" to "3", "num" to "sg", "mood" to "cond")),
            "ait" to AuxFormSpec("3s subj", mapOf("per" to "3", "num" to "sg", "mood" to "subj")),
            "aient" to AuxFormSpec("3p subj", mapOf("per" to "3", "num" to "pl", "mood" to "subj")),
            "eu" to AuxFormSpec("participle", mapOf("form" to "ptcp")),
        )
    val CLOSED_EXACT =
        mapOf(
            "à" to ClosedSpec("prep", "à", "to / at / in", ""),
            "de" to ClosedSpec("prep", "de", "of / from", ""),
            "dans" to ClosedSpec("prep", "dans", "in / inside", ""),
            "sur" to ClosedSpec("prep", "sur", "on / about", ""),
            "pour" to ClosedSpec("prep", "pour", "for / to", ""),
            "avec" to ClosedSpec("prep", "avec", "with", ""),
            "sans" to ClosedSpec("prep", "sans", "without", ""),
            "par" to ClosedSpec("prep", "par", "by / through", ""),
            "chez" to ClosedSpec("prep", "chez", "at [someone’s] place", ""),
            "vers" to ClosedSpec("prep", "vers", "toward / around", ""),
            "depuis" to ClosedSpec("prep", "depuis", "since / for", ""),
            "pendant" to ClosedSpec("prep", "pendant", "during / for", ""),
            "contre" to ClosedSpec("prep", "contre", "against", ""),
            "entre" to ClosedSpec("prep", "entre", "between / among", ""),
            "sous" to ClosedSpec("prep", "sous", "under", ""),
            "selon" to ClosedSpec("prep", "selon", "according to", ""),
            "et" to ClosedSpec("conj", "et", "and", ""),
            "mais" to ClosedSpec("conj", "mais", "but", ""),
            "ou" to ClosedSpec("conj", "ou", "or", ""),
            "où" to ClosedSpec("adv", "où", "where / when", ""),
            "là" to ClosedSpec("adv", "là", "there / here", ""),
            "donc" to ClosedSpec("conj", "donc", "so / therefore", ""),
            "car" to ClosedSpec("conj", "car", "for / because", ""),
            "comme" to ClosedSpec("conj_sub", "comme", "as / like / since", ""),
            "quand" to ClosedSpec("conj_sub", "quand", "when", ""),
            "si" to ClosedSpec("conj_sub", "si", "if / so / yes!", ""),
            "un" to ClosedSpec("det", "un", "a / one (m.)", "m"),
            "une" to ClosedSpec("det", "un", "a / one (f.)", "f"),
            "mon" to ClosedSpec("det", "mon", "my (m.)", "m"),
            "ma" to ClosedSpec("det", "mon", "my (f.)", "f"),
            "mes" to ClosedSpec("det", "mon", "my (pl.)", "pl"),
            "ton" to ClosedSpec("det", "ton", "your (m.)", "m"),
            "ta" to ClosedSpec("det", "ton", "your (f.)", "f"),
            "tes" to ClosedSpec("det", "ton", "your (pl.)", "pl"),
            "son" to ClosedSpec("det", "son", "his / her / its (m.)", "m"),
            "sa" to ClosedSpec("det", "son", "his / her / its (f.)", "f"),
            "ses" to ClosedSpec("det", "son", "his / her / its (pl.)", "pl"),
            "notre" to ClosedSpec("det", "notre", "our", "sg"),
            "nos" to ClosedSpec("det", "notre", "our (pl.)", "pl"),
            "votre" to ClosedSpec("det", "votre", "your", "sg"),
            "vos" to ClosedSpec("det", "votre", "your (pl.)", "pl"),
            "leurs" to ClosedSpec("det", "leur", "their (pl.)", "pl"),
            "cet" to ClosedSpec("det", "ce", "this (m. + vowel)", "m"),
            "cette" to ClosedSpec("det", "ce", "this (f.)", "f"),
            "ces" to ClosedSpec("det", "ce", "these / those", "pl"),
            "je" to ClosedSpec("pron", "je", "I", "1sg"),
            "tu" to ClosedSpec("pron", "tu", "you (informal)", "2sg"),
            "il" to ClosedSpec("pron", "il", "he / it", "3sg m"),
            "elle" to ClosedSpec("pron", "elle", "she / it", "3sg f"),
            "on" to ClosedSpec("pron", "on", "we / one", "3sg"),
            "nous" to ClosedSpec("pron", "nous", "we / us", "1pl"),
            "vous" to ClosedSpec("pron", "vous", "you (polite/pl.)", "2pl"),
            "ils" to ClosedSpec("pron", "il", "they (m.)", "3pl m"),
            "elles" to ClosedSpec("pron", "elle", "they (f.)", "3pl f"),
            "moi" to ClosedSpec("pron", "moi", "me (tonic)", "1sg"),
            "toi" to ClosedSpec("pron", "toi", "you (tonic)", "2sg"),
            "lui" to ClosedSpec("pron", "lui", "to him/her · him", "3sg"),
            "eux" to ClosedSpec("pron", "eux", "them (m. tonic)", "3pl"),
            "me" to ClosedSpec("pron", "me", "me / to me", "1sg"),
            "te" to ClosedSpec("pron", "te", "you / to you", "2sg"),
            "se" to ClosedSpec("pron", "se", "oneself / each other", "3"),
            "qui" to ClosedSpec("pron", "qui", "who / which (subj.)", "rel"),
            "dont" to ClosedSpec("pron", "dont", "whose / of which", "rel"),
            "cela" to ClosedSpec("pron", "cela", "that", "dem"),
            "ça" to ClosedSpec("pron", "ça", "that / it", "dem"),
            "ceci" to ClosedSpec("pron", "ceci", "this", "dem"),
            "celui" to ClosedSpec("pron", "celui", "the one (m.)", "m"),
            "celle" to ClosedSpec("pron", "celui", "the one (f.)", "f"),
            "ceux" to ClosedSpec("pron", "celui", "those / the ones", "m.pl"),
            "celles" to ClosedSpec("pron", "celui", "those (f.)", "f.pl"),
            "y" to ClosedSpec("pron", "y", "there / to it", "clitic"),
            "ne" to ClosedSpec("adv", "ne", "not (ne…)", "neg"),
            "pas" to ClosedSpec("adv", "pas", "not", "neg"),
            "plus" to ClosedSpec("adv", "plus", "more / no more", "deg/neg"),
            "jamais" to ClosedSpec("adv", "jamais", "never / ever", "neg"),
            "rien" to ClosedSpec("pron", "rien", "nothing", "neg"),
            "très" to ClosedSpec("adv", "très", "very", ""),
            "bien" to ClosedSpec("adv", "bien", "well / very", ""),
            "aussi" to ClosedSpec("adv", "aussi", "also / as", ""),
            "même" to ClosedSpec("adv", "même", "even / same", ""),
            "encore" to ClosedSpec("adv", "encore", "still / again", ""),
            "déjà" to ClosedSpec("adv", "déjà", "already", ""),
            "toujours" to ClosedSpec("adv", "toujours", "always / still", ""),
        )
}
