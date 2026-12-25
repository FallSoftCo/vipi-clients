package co.fallsoft.vipi.immersion

/**
 * Static Portuguese (`pt`) linguistic rule tables mirroring `vipi-grammar-lab/engine/pt_rules.py`.
 */
internal object PtGrammarRules {
    data class ContrSpec(
        val p1: String,
        val p2: String,
        val gloss: String,
        val cardId: String,
        val features: Map<String, String>,
    )

    data class ColloqSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
        val features: Map<String, String>,
        val cardId: String,
    )

    data class ClosedSpec(
        val pos: String,
        val lemma: String,
        val gloss: String,
        val subpos: String,
    )

    val TOKEN_RE =
        Regex(
            """[A-Za-zÀ-ÖØ-öø-ÿ0-9][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]*+(?:-[A-Za-zÀ-ÖØ-öø-ÿ0-9][A-Za-zÀ-ÖØ-öø-ÿ0-9\p{Mn}]*+)*+|[.,!?;:()\[\]"“”«»—–…]+|\s+|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE = Regex("""^[.,!?;:()\[\]"“”«»—–…]+$""")
    val PT_LETTER_RE = Regex("""[A-Za-zÀ-ÖØ-öø-ÿ]""")
    val CLAUSE_BREAK_CHARS = setOf(',', ';', '.', '!', '?', ':')

    val PAR_1S_PRES = listOf("V", "IND", "PRS", "1", "SG")
    val PAR_3S_PRES = listOf("V", "IND", "PRS", "3", "SG")
    val PAR_1S_PRET = listOf("V", "IND", "PST", "PFV", "1", "SG")
    val PAR_1P_PERS_INF = listOf("V", "NFIN", "1", "PL")
    val PAR_3S_FUT_SBJV = listOf("V", "SBJV", "FUT", "3", "SG")
    val PAR_PTCP = listOf("V.PTCP", "PST", "MASC", "SG")

    val VERB_LOOKALIKE_HINTS =
        setOf(
            "e",
            "foi",
            "era",
            "esta",
            "estou",
            "ta",
            "to",
            "tem",
            "ha",
            "vai",
            "vou",
            "pode",
            "quer",
            "disse",
            "fez",
            "deu",
            "liga",
            "avisa",
            "ajuda",
        )
    val NEG_CARD_WORDS = setOf("não", "nao", "nunca", "jamais", "nada", "ninguém", "ninguem", "nem")
    val PROCLITIC_PRONS = setOf("me", "te", "se", "lhe", "lhes", "nos", "vos")
    val POS_DEFAULT_CARD =
        mapOf(
            "pron" to "pt:pron:address",
            "det" to "pt:det:core",
            "prep" to "pt:prep:core",
            "conj" to "pt:conj:core",
            "conj_sub" to "pt:conj:core",
            "adj" to "pt:pos:adj",
            "adv" to "pt:pos:adv",
            "part" to "pt:pos:adv",
            "intj" to "pt:pos:adv",
            "num" to "pt:pos:num_propn",
            "propn" to "pt:pos:num_propn",
        )
    val LO_LA_CLITICS = setOf("lo", "la", "los", "las")
    val NASAL_CLITICS = setOf("no", "na", "nos", "nas")
    val NOS_CLITIC_PREV = setOf("que", "nao", "ja", "nunca", "para", "sem", "vai", "vou")
    val AUX_LEMMAS = setOf("ser", "estar", "ter", "haver")
    val SER_ESTAR_FICAR = setOf("ser", "estar", "ficar")
    val REL_PRON_NEXT = setOf("que", "qual", "quais")
    val OBJ_PRON_PREV = setOf("nao", "que", "ja", "nunca", "quem", "se", "como", "quando")
    val COMO_PREP_PREV = setOf("assim", "bem", "tal")
    val QUE_REL_PREV_POS = setOf("noun", "propn", "pron")
    val QUE_REL_PREV_WORDS = setOf("o", "a", "os", "as", "aquilo", "algo", "nada", "tudo", "quem")
    val QUAL_SG_PREV = setOf("o", "a", "no", "na", "do", "da", "pelo", "pela", "ao")
    val QUAL_PL_PREV = setOf("os", "as", "nos", "nas", "dos", "das", "pelos", "pelas", "aos")
    val CLOSED_TENSE_CARD_TAGS =
        listOf(
            "subj" to "pt:mood:SBJV",
            "pret" to "pt:tense:PST_PFV",
            "impf" to "pt:tense:PST_IPFV",
            "fut" to "pt:tense:FUT",
            "pres" to "pt:tense:PRS",
        )
    val DET_PREV =
        setOf(
            "o",
            "a",
            "os",
            "as",
            "um",
            "uma",
            "uns",
            "umas",
            "do",
            "da",
            "dos",
            "das",
            "no",
            "na",
            "nos",
            "nas",
            "ao",
            "aos",
            "pelo",
            "pela",
            "meu",
            "minha",
            "seu",
            "sua",
            "nosso",
            "nossa",
            "este",
            "esta",
            "esse",
            "essa",
            "aquele",
            "aquela",
            "cada",
            "muito",
            "muita",
            "muitos",
            "muitas",
            "outro",
            "outra",
            "outros",
            "outras",
        )
    val PREP_NON_INF_PREV =
        setOf(
            "de",
            "em",
            "por",
            "para",
            "com",
            "sem",
            "sobre",
            "entre",
            "ate",
            "desde",
            "durante",
            "contra",
        )
    val NOM_LEX_POS = setOf("noun", "adj", "num")
    val CLOSED_LEX_POS = setOf("prep", "conj", "det", "pron", "adv", "intj", "num")
    val DIM_SUFFIXES = listOf("inhos", "inhas", "inho", "inha")
    val DIM_BASE_POS = setOf("noun", "adj", "adv")
    val PL_IS_ENDINGS = listOf("ais", "eis", "ois", "uis")
    val PERS_INF_TRIGGERS =
        setOf(
            "para",
            "pra",
            "por",
            "sem",
            "ate",
            "ao",
            "de",
            "antes",
            "depois",
            "apesar",
            "importante",
            "melhor",
            "bom",
            "preciso",
        )
    val PERS_INF_CONSTR_TRIGGERS =
        setOf("para", "pra", "por", "sem", "ao", "antes", "depois", "apesar")
    val ACCENT_STRICT_REGISTERS = mapOf("pa" to "pá", "ne" to "né", "ta" to "tá", "to" to "tô")
    val SENT_START_PUNCT = setOf(".", "!", "?", "«", "\"", "“")
    val BR_PROCLISIS_CLITICS = setOf("me", "te", "se", "lhe", "lhes", "nos")
    val BR_PROCLISIS_PREV = setOf("eu", "voce", "ele", "ela", "a gente", "vou", "vai", "vamos")
    val TER_PRES_NORMS = setOf("tenho", "tens", "tem", "temos", "têm")

    val CLITIC_GLOSS =
        mapOf(
            "me" to "me / to me",
            "te" to "you / to you",
            "se" to "self / each other",
            "lhe" to "to him/her/you",
            "lhes" to "to them/you",
            "nos" to "us / to us",
            "vos" to "you all",
            "o" to "him / it",
            "a" to "her / it",
            "os" to "them (m.)",
            "as" to "them (f.)",
            "lo" to "him / it",
            "la" to "her / it",
            "los" to "them (m.)",
            "las" to "them (f.)",
            "no" to "him / it",
            "na" to "her / it",
            "nas" to "them (f.)",
        )
    val MESO_ENDINGS =
        mapOf(
            "ei" to ("1sg fut" to "FUT"),
            "ás" to ("2sg fut" to "FUT"),
            "á" to ("3sg fut" to "FUT"),
            "emos" to ("1pl fut" to "FUT"),
            "eis" to ("2pl fut" to "FUT"),
            "ão" to ("3pl fut" to "FUT"),
            "ia" to ("1/3sg cond" to "COND"),
            "ias" to ("2sg cond" to "COND"),
            "íamos" to ("1pl cond" to "COND"),
            "íeis" to ("2pl cond" to "COND"),
            "iam" to ("3pl cond" to "COND"),
        )
    val MESO_IRREG_STEMS = mapOf("dir" to "dizer", "far" to "fazer", "trar" to "trazer")
    val IRREG_FUT_SUBJ_LEMMAS =
        mapOf(
            "for" to "ser",
            "fores" to "ser",
            "formos" to "ser",
            "fordes" to "ser",
            "forem" to "ser",
            "estiver" to "estar",
            "estiveres" to "estar",
            "estivermos" to "estar",
            "estiverem" to "estar",
            "tiver" to "ter",
            "tiveres" to "ter",
            "tivermos" to "ter",
            "tiverem" to "ter",
            "houver" to "haver",
            "houverem" to "haver",
            "fizer" to "fazer",
            "fizeres" to "fazer",
            "fizermos" to "fazer",
            "fizerem" to "fazer",
            "disser" to "dizer",
            "disseres" to "dizer",
            "dissermos" to "dizer",
            "disserem" to "dizer",
            "trouxer" to "trazer",
            "trouxermos" to "trazer",
            "trouxerem" to "trazer",
            "vier" to "vir",
            "vieres" to "vir",
            "viermos" to "vir",
            "vierem" to "vir",
            "puder" to "poder",
            "puderes" to "poder",
            "pudermos" to "poder",
            "puderem" to "poder",
            "quiser" to "querer",
            "quiseres" to "querer",
            "quisermos" to "querer",
            "quiserem" to "querer",
            "souber" to "saber",
            "souberes" to "saber",
            "soubermos" to "saber",
            "souberem" to "saber",
            "couber" to "caber",
            "pusermos" to "pôr",
            "puser" to "pôr",
            "puserem" to "pôr",
        )
    val COLLOQ_PT =
        mapOf(
            "tô" to
                ColloqSpec(
                    "aux",
                    "estar",
                    "I’m (estou)",
                    "1sg pres (spoken)",
                    mapOf(
                        "per" to "1",
                        "num" to "sg",
                        "tense" to "pres",
                        "register" to "colloquial",
                    ),
                    "pt:estar",
                ),
            "tá" to
                ColloqSpec(
                    "aux",
                    "estar",
                    "is / okay (está)",
                    "3sg pres (spoken)",
                    mapOf(
                        "per" to "3",
                        "num" to "sg",
                        "tense" to "pres",
                        "register" to "colloquial",
                    ),
                    "pt:estar",
                ),
            "tava" to
                ColloqSpec(
                    "aux",
                    "estar",
                    "was (estava)",
                    "1/3sg impf (spoken)",
                    mapOf("num" to "sg", "tense" to "impf", "register" to "colloquial"),
                    "pt:estar",
                ),
            "pra" to
                ColloqSpec(
                    "prep",
                    "para",
                    "for / to (para)",
                    "spoken contr.",
                    mapOf("register" to "colloquial"),
                    "pt:prep:core",
                ),
            "né" to
                ColloqSpec(
                    "part",
                    "não é",
                    "right? (não é?)",
                    "tag",
                    mapOf("register" to "colloquial"),
                    "pt:neg:nao",
                ),
            "cadê" to
                ColloqSpec(
                    "adv",
                    "cadê",
                    "where is…?",
                    "BR spoken",
                    mapOf("register" to "BR"),
                    "pt:pos:adv",
                ),
        )
    val A_PREP_PREV =
        setOf(
            "ir",
            "vou",
            "vai",
            "vamos",
            "estou",
            "esta",
            "estava",
            "chegar",
            "chegou",
            "voltar",
            "voltou",
            "obrigado",
            "obrigada",
            "comecar",
            "comecou",
            "continuar",
            "passou",
            "passar",
            "devido",
            "gracas",
            "quanto",
            "ate",
            "para",
            "frente",
            "relacao",
            "ajudar",
            "ajudou",
            "levar",
            "levou",
            "obrigar",
            "obrigou",
            "referente",
            "acesso",
            "direito",
            "apoio",
        )
    val A_PREP_NEXT =
        setOf(
            "partir",
            "fim",
            "respeito",
            "cerca",
            "longo",
            "curto",
            "tempo",
            "pe",
            "bordo",
            "ele",
            "ela",
            "eles",
            "elas",
            "voce",
            "voces",
            "mim",
            "ti",
            "si",
            "nos",
            "quem",
            "todos",
            "todas",
            "tudo",
            "isso",
            "isto",
            "aquilo",
            "cada",
            "qual",
            "quais",
            "seu",
            "seus",
            "meu",
            "meus",
            "nosso",
            "nossos",
            "um",
            "uns",
            "este",
            "estes",
            "esse",
            "esses",
            "aquele",
            "aqueles",
            "outro",
            "outros",
            "algum",
            "alguns",
            "nenhum",
        )
    val CONTR_PT =
        mapOf(
            "do" to
                ContrSpec(
                    "de",
                    "o",
                    "of/from the (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "da" to
                ContrSpec(
                    "de",
                    "a",
                    "of/from the (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "dos" to
                ContrSpec(
                    "de",
                    "os",
                    "of/from the (m.pl.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "das" to
                ContrSpec(
                    "de",
                    "as",
                    "of/from the (f.pl.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "dum" to
                ContrSpec(
                    "de",
                    "um",
                    "of a (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "duma" to
                ContrSpec(
                    "de",
                    "uma",
                    "of a (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "duns" to
                ContrSpec(
                    "de",
                    "uns",
                    "of some (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "dumas" to
                ContrSpec(
                    "de",
                    "umas",
                    "of some (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "dele" to
                ContrSpec(
                    "de",
                    "ele",
                    "his / of him",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg", "per" to "3"),
                ),
            "dela" to
                ContrSpec(
                    "de",
                    "ela",
                    "her / of her",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg", "per" to "3"),
                ),
            "deles" to
                ContrSpec(
                    "de",
                    "eles",
                    "their (m.) / of them",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl", "per" to "3"),
                ),
            "delas" to
                ContrSpec(
                    "de",
                    "elas",
                    "their (f.) / of them",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl", "per" to "3"),
                ),
            "deste" to
                ContrSpec(
                    "de",
                    "este",
                    "of this (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "desta" to
                ContrSpec(
                    "de",
                    "esta",
                    "of this (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "destes" to
                ContrSpec(
                    "de",
                    "estes",
                    "of these (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "destas" to
                ContrSpec(
                    "de",
                    "estas",
                    "of these (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "disto" to ContrSpec("de", "isto", "of this", "pt:contr:de", mapOf("num" to "sg")),
            "desse" to
                ContrSpec(
                    "de",
                    "esse",
                    "of that (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "dessa" to
                ContrSpec(
                    "de",
                    "essa",
                    "of that (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "desses" to
                ContrSpec(
                    "de",
                    "esses",
                    "of those (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "dessas" to
                ContrSpec(
                    "de",
                    "essas",
                    "of those (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "disso" to ContrSpec("de", "isso", "of that", "pt:contr:de", mapOf("num" to "sg")),
            "daquele" to
                ContrSpec(
                    "de",
                    "aquele",
                    "of that (over there, m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "daquela" to
                ContrSpec(
                    "de",
                    "aquela",
                    "of that (over there, f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "daqueles" to
                ContrSpec(
                    "de",
                    "aqueles",
                    "of those (m.)",
                    "pt:contr:de",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "daquelas" to
                ContrSpec(
                    "de",
                    "aquelas",
                    "of those (f.)",
                    "pt:contr:de",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "daquilo" to ContrSpec("de", "aquilo", "of that", "pt:contr:de", mapOf("num" to "sg")),
            "daqui" to ContrSpec("de", "aqui", "from here", "pt:contr:de", emptyMap()),
            "daí" to ContrSpec("de", "aí", "from there / so then", "pt:contr:de", emptyMap()),
            "dali" to ContrSpec("de", "ali", "from over there", "pt:contr:de", emptyMap()),
            "no" to
                ContrSpec(
                    "em",
                    "o",
                    "in/on the (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "na" to
                ContrSpec(
                    "em",
                    "a",
                    "in/on the (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "nas" to
                ContrSpec(
                    "em",
                    "as",
                    "in/on the (f.pl.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "num" to
                ContrSpec(
                    "em",
                    "um",
                    "in a (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "numa" to
                ContrSpec(
                    "em",
                    "uma",
                    "in a (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "nuns" to
                ContrSpec(
                    "em",
                    "uns",
                    "in some (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "numas" to
                ContrSpec(
                    "em",
                    "umas",
                    "in some (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "nele" to
                ContrSpec(
                    "em",
                    "ele",
                    "in/on him/it",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg", "per" to "3"),
                ),
            "nela" to
                ContrSpec(
                    "em",
                    "ela",
                    "in/on her/it",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg", "per" to "3"),
                ),
            "neles" to
                ContrSpec(
                    "em",
                    "eles",
                    "in/on them (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "pl", "per" to "3"),
                ),
            "nelas" to
                ContrSpec(
                    "em",
                    "elas",
                    "in/on them (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl", "per" to "3"),
                ),
            "neste" to
                ContrSpec(
                    "em",
                    "este",
                    "in this (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "nesta" to
                ContrSpec(
                    "em",
                    "esta",
                    "in this (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "nestes" to
                ContrSpec(
                    "em",
                    "estes",
                    "in these (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "nestas" to
                ContrSpec(
                    "em",
                    "estas",
                    "in these (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "nisto" to ContrSpec("em", "isto", "in this", "pt:contr:em", mapOf("num" to "sg")),
            "nesse" to
                ContrSpec(
                    "em",
                    "esse",
                    "in that (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "nessa" to
                ContrSpec(
                    "em",
                    "essa",
                    "in that (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "nesses" to
                ContrSpec(
                    "em",
                    "esses",
                    "in those (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "nessas" to
                ContrSpec(
                    "em",
                    "essas",
                    "in those (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "nisso" to ContrSpec("em", "isso", "in that", "pt:contr:em", mapOf("num" to "sg")),
            "naquele" to
                ContrSpec(
                    "em",
                    "aquele",
                    "in that (over there, m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "naquela" to
                ContrSpec(
                    "em",
                    "aquela",
                    "in that (over there, f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "naqueles" to
                ContrSpec(
                    "em",
                    "aqueles",
                    "in those (m.)",
                    "pt:contr:em",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "naquelas" to
                ContrSpec(
                    "em",
                    "aquelas",
                    "in those (f.)",
                    "pt:contr:em",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "naquilo" to ContrSpec("em", "aquilo", "in that", "pt:contr:em", mapOf("num" to "sg")),
            "ao" to
                ContrSpec(
                    "a",
                    "o",
                    "to/at the (m.)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "aos" to
                ContrSpec(
                    "a",
                    "os",
                    "to/at the (m.pl.)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "à" to
                ContrSpec(
                    "a",
                    "a",
                    "to/at the (f., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "f", "num" to "sg", "crase" to "yes"),
                ),
            "às" to
                ContrSpec(
                    "a",
                    "as",
                    "to/at the (f.pl., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "f", "num" to "pl", "crase" to "yes"),
                ),
            "àquele" to
                ContrSpec(
                    "a",
                    "aquele",
                    "to that (m., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "m", "num" to "sg", "crase" to "yes"),
                ),
            "àquela" to
                ContrSpec(
                    "a",
                    "aquela",
                    "to that (f., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "f", "num" to "sg", "crase" to "yes"),
                ),
            "àqueles" to
                ContrSpec(
                    "a",
                    "aqueles",
                    "to those (m., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "m", "num" to "pl", "crase" to "yes"),
                ),
            "àquelas" to
                ContrSpec(
                    "a",
                    "aquelas",
                    "to those (f., crase)",
                    "pt:contr:a_crase",
                    mapOf("gen" to "f", "num" to "pl", "crase" to "yes"),
                ),
            "àquilo" to
                ContrSpec(
                    "a",
                    "aquilo",
                    "to that (crase)",
                    "pt:contr:a_crase",
                    mapOf("num" to "sg", "crase" to "yes"),
                ),
            "pelo" to
                ContrSpec(
                    "por",
                    "o",
                    "by/through the (m.)",
                    "pt:contr:por",
                    mapOf("gen" to "m", "num" to "sg"),
                ),
            "pela" to
                ContrSpec(
                    "por",
                    "a",
                    "by/through the (f.)",
                    "pt:contr:por",
                    mapOf("gen" to "f", "num" to "sg"),
                ),
            "pelos" to
                ContrSpec(
                    "por",
                    "os",
                    "by/through the (m.pl.)",
                    "pt:contr:por",
                    mapOf("gen" to "m", "num" to "pl"),
                ),
            "pelas" to
                ContrSpec(
                    "por",
                    "as",
                    "by/through the (f.pl.)",
                    "pt:contr:por",
                    mapOf("gen" to "f", "num" to "pl"),
                ),
            "pro" to
                ContrSpec(
                    "para",
                    "o",
                    "to/for the (spoken)",
                    "pt:prep:core",
                    mapOf("gen" to "m", "num" to "sg", "register" to "colloquial"),
                ),
            "pros" to
                ContrSpec(
                    "para",
                    "os",
                    "to/for the (spoken)",
                    "pt:prep:core",
                    mapOf("gen" to "m", "num" to "pl", "register" to "colloquial"),
                ),
            "pras" to
                ContrSpec(
                    "para",
                    "as",
                    "to/for the (spoken)",
                    "pt:prep:core",
                    mapOf("gen" to "f", "num" to "pl", "register" to "colloquial"),
                ),
        )
    val CLOSED_STATIC =
        mapOf(
            "e" to ClosedSpec("conj", "e", "and", ""),
            "é" to ClosedSpec("aux", "ser", "is", "3s pres"),
            "são" to ClosedSpec("aux", "ser", "are", "3p pres"),
            "sou" to ClosedSpec("aux", "ser", "am", "1s pres"),
            "foi" to ClosedSpec("aux", "ser", "was / went", "3s pret"),
            "foram" to ClosedSpec("aux", "ser", "were / went", "3p pret"),
            "era" to ClosedSpec("aux", "ser", "was (impf.)", "1/3s impf"),
            "seja" to ClosedSpec("aux", "ser", "be (subj.)", "1/3s subj"),
            "será" to ClosedSpec("aux", "ser", "will be", "3s fut"),
            "está" to ClosedSpec("aux", "estar", "is (state/loc)", "3s pres"),
            "estou" to ClosedSpec("aux", "estar", "am (state/loc)", "1s pres"),
            "estão" to ClosedSpec("aux", "estar", "are (state/loc)", "3p pres"),
            "estava" to ClosedSpec("aux", "estar", "was (state/loc)", "1/3s impf"),
            "tem" to ClosedSpec("verb", "ter", "has / there is", "3s pres"),
            "têm" to ClosedSpec("verb", "ter", "have (pl.)", "3p pres"),
            "tenho" to ClosedSpec("verb", "ter", "I have", "1s pres"),
            "tinha" to ClosedSpec("verb", "ter", "had", "1/3s impf"),
            "há" to ClosedSpec("verb", "haver", "there is / ago", "3s pres"),
            "de" to ClosedSpec("prep", "de", "of / from", ""),
            "em" to ClosedSpec("prep", "em", "in / on / at", ""),
            "para" to ClosedSpec("prep", "para", "for / to", ""),
            "por" to ClosedSpec("prep", "por", "by / through / for", ""),
            "com" to ClosedSpec("prep", "com", "with", ""),
            "sem" to ClosedSpec("prep", "sem", "without", ""),
            "até" to ClosedSpec("prep", "até", "until / even", ""),
            "entre" to ClosedSpec("prep", "entre", "between / among", ""),
            "sobre" to ClosedSpec("prep", "sobre", "about / on", ""),
            "desde" to ClosedSpec("prep", "desde", "since / from", ""),
            "durante" to ClosedSpec("prep", "durante", "during", ""),
            "contra" to ClosedSpec("prep", "contra", "against", ""),
            "mas" to ClosedSpec("conj", "mas", "but", ""),
            "mais" to ClosedSpec("adv", "mais", "more / most", ""),
            "ou" to ClosedSpec("conj", "ou", "or", ""),
            "não" to ClosedSpec("adv", "não", "not / no", "neg"),
            "já" to ClosedSpec("adv", "já", "already / right now", ""),
            "ainda" to ClosedSpec("adv", "ainda", "still / yet", ""),
            "muito" to ClosedSpec("adv", "muito", "very / much", ""),
            "bem" to ClosedSpec("adv", "bem", "well / very", ""),
            "também" to ClosedSpec("adv", "também", "also / too", ""),
            "então" to ClosedSpec("adv", "então", "then / so", ""),
            "assim" to ClosedSpec("adv", "assim", "thus / like this", ""),
            "agora" to ClosedSpec("adv", "agora", "now", ""),
            "cerca" to ClosedSpec("adv", "cerca", "about / roughly (cerca de)", ""),
            "vezes" to ClosedSpec("noun", "vez", "times", "f.pl"),
            "cada" to ClosedSpec("det", "cada", "each / every", ""),
            "dois" to ClosedSpec("num", "dois", "two (m.)", "m"),
            "duas" to ClosedSpec("num", "dois", "two (f.)", "f"),
            "três" to ClosedSpec("num", "três", "three", ""),
            "quatro" to ClosedSpec("num", "quatro", "four", ""),
            "cinco" to ClosedSpec("num", "cinco", "five", ""),
            "seis" to ClosedSpec("num", "seis", "six", ""),
            "sete" to ClosedSpec("num", "sete", "seven", ""),
            "oito" to ClosedSpec("num", "oito", "eight", ""),
            "nove" to ClosedSpec("num", "nove", "nine", ""),
            "dez" to ClosedSpec("num", "dez", "ten", ""),
            "cem" to ClosedSpec("num", "cem", "one hundred", ""),
            "mil" to ClosedSpec("num", "mil", "thousand", ""),
            "quando" to ClosedSpec("conj_sub", "quando", "when", ""),
            "embora" to ClosedSpec("conj_sub", "embora", "although", ""),
            "porque" to ClosedSpec("conj_sub", "porque", "because", ""),
            "um" to ClosedSpec("det", "um", "a / one (m.)", "m"),
            "uma" to ClosedSpec("det", "um", "a / one (f.)", "f"),
            "uns" to ClosedSpec("det", "um", "some (m.)", "m.pl"),
            "umas" to ClosedSpec("det", "um", "some (f.)", "f.pl"),
            "meu" to ClosedSpec("det", "meu", "my (m.)", "m"),
            "minha" to ClosedSpec("det", "meu", "my (f.)", "f"),
            "meus" to ClosedSpec("det", "meu", "my (m.pl.)", "m.pl"),
            "minhas" to ClosedSpec("det", "meu", "my (f.pl.)", "f.pl"),
            "seu" to ClosedSpec("det", "seu", "your / his / her", "m"),
            "sua" to ClosedSpec("det", "seu", "your / his / her (f.)", "f"),
            "seus" to ClosedSpec("det", "seu", "your / his / her (m.pl.)", "m.pl"),
            "suas" to ClosedSpec("det", "seu", "your / his / her (f.pl.)", "f.pl"),
            "nosso" to ClosedSpec("det", "nosso", "our (m.)", "m"),
            "nossa" to ClosedSpec("det", "nosso", "our (f.)", "f"),
            "nossos" to ClosedSpec("det", "nosso", "our (m.pl.)", "m.pl"),
            "nossas" to ClosedSpec("det", "nosso", "our (f.pl.)", "f.pl"),
            "este" to ClosedSpec("det", "este", "this (m.)", "m"),
            "esta" to ClosedSpec("det", "este", "this (f.)", "f"),
            "estes" to ClosedSpec("det", "este", "these (m.)", "m.pl"),
            "estas" to ClosedSpec("det", "este", "these (f.)", "f.pl"),
            "isto" to ClosedSpec("pron", "isto", "this", ""),
            "esse" to ClosedSpec("det", "esse", "that / this (m.)", "m"),
            "essa" to ClosedSpec("det", "esse", "that / this (f.)", "f"),
            "esses" to ClosedSpec("det", "esse", "those (m.)", "m.pl"),
            "essas" to ClosedSpec("det", "esse", "those (f.)", "f.pl"),
            "isso" to ClosedSpec("pron", "isso", "that", ""),
            "aquele" to ClosedSpec("det", "aquele", "that (over there, m.)", "m"),
            "aquela" to ClosedSpec("det", "aquele", "that (over there, f.)", "f"),
            "aqueles" to ClosedSpec("det", "aquele", "those (m.)", "m.pl"),
            "aquelas" to ClosedSpec("det", "aquele", "those (f.)", "f.pl"),
            "aquilo" to ClosedSpec("pron", "aquilo", "that", ""),
            "eu" to ClosedSpec("pron", "eu", "I", "1sg"),
            "tu" to ClosedSpec("pron", "tu", "you (tu)", "2sg"),
            "você" to ClosedSpec("pron", "você", "you", "3sg"),
            "vocês" to ClosedSpec("pron", "você", "you all", "3pl"),
            "ele" to ClosedSpec("pron", "ele", "he / it", "3sg m"),
            "ela" to ClosedSpec("pron", "ela", "she / it", "3sg f"),
            "eles" to ClosedSpec("pron", "ele", "they (m.)", "3pl m"),
            "elas" to ClosedSpec("pron", "ela", "they (f.)", "3pl f"),
            "nós" to ClosedSpec("pron", "nós", "we / us", "1pl"),
            "me" to ClosedSpec("pron", "me", "me / to me", "1sg clitic"),
            "te" to ClosedSpec("pron", "te", "you / to you", "2sg clitic"),
            "lhe" to ClosedSpec("pron", "lhe", "to him / her / you", "3sg clitic"),
            "lhes" to ClosedSpec("pron", "lhe", "to them / you", "3pl clitic"),
        )
}
