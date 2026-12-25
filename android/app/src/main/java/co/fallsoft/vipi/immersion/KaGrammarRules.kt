package co.fallsoft.vipi.immersion

internal data class KaClosedSpec(
    val pos: String,
    val lemma: String,
    val gloss: String,
    val features: Map<String, String>,
    val cardIds: List<String>,
)

internal data class KaPostpRule(
    val suffix: String,
    val basePostp: String,
    val gloss: String,
    val govCase: String,
    val cardId: String,
)

internal data class KaCaseRule(
    val suffix: String,
    val caseCode: String,
    val isPlural: Boolean,
    val gloss: String,
    val cardId: String,
)

/**
 * Static Georgian (`ka`) Mkhedruli 33-letter romanization, 7 cases, split-ergative screeves,
 * preverbs, fused postpositions, and construction detector.
 */
internal object KaGrammarRules {
    const val KA_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Georgian-GLC (CC BY-SA 4.0) · FrequencyWords (MIT)"

    val TOKEN_RE_KA =
        Regex(
            """[\u10D0-\u10FF]++(?:-[\u10D0-\u10FF]++)*+|[0-9]++(?:[.,][0-9]++)*+|[.,!?;:()\[\]"“”«»—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val PUNCT_RE_KA = Regex("""^[.,!?;:()\[\]"“”«»—–\-…]++$""")
    val NUM_RE_KA = Regex("""^[0-9]++(?:[.,][0-9]++)*+$""")
    val KA_CHAR_RE = Regex("""[\u10D0-\u10FF]""")
    val KA_WORD_RE = Regex("""^[\u10D0-\u10FF]++$""")

    val KA_VOWELS: Set<Char> = setOf('ა', 'ე', 'ი', 'ო', 'უ')

    val KA_ROMAN_MAP: Map<Char, String> =
        mapOf(
            'ა' to "a",
            'ბ' to "b",
            'გ' to "g",
            'დ' to "d",
            'ე' to "e",
            'ვ' to "v",
            'ზ' to "z",
            'თ' to "t",
            'ი' to "i",
            'კ' to "kʼ",
            'ლ' to "l",
            'მ' to "m",
            'ნ' to "n",
            'ო' to "o",
            'პ' to "pʼ",
            'ჟ' to "ž",
            'რ' to "r",
            'ს' to "s",
            'ტ' to "tʼ",
            'უ' to "u",
            'ფ' to "p",
            'ქ' to "k",
            'ღ' to "ġ",
            'ყ' to "qʼ",
            'შ' to "š",
            'ჩ' to "č",
            'ც' to "c",
            'ძ' to "dz",
            'წ' to "cʼ",
            'ჭ' to "čʼ",
            'ხ' to "x",
            'ჯ' to "ǰ",
            'ჰ' to "h",
        )

    val KA_PREVERBS: List<String> =
        listOf(
            "გარდა",
            "გადა",
            "გამო",
            "შემო",
            "წამო",
            "ჩამო",
            "ამო",
            "და",
            "გა",
            "შე",
            "წა",
            "მი",
            "მო",
            "ჩა",
            "აღ",
        )

    val KA_POSTPOSITIONS: List<KaPostpRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ისთვის|თვის|for (-istvis)|gen|ka:postp:fused
                ისკენ|კენ|toward (-iskʼen)|gen|ka:postp:fused
                ისგან|გან|from/by (-isgan)|gen|ka:postp:fused
                იდან|დან|from (-idan)|ins|ka:postp:fused
                ივით|ვით|like (-ivit)|nom|ka:postp:fused
                თან|თან|at / with (-tan)|dat|ka:postp:fused
                თვის|თვის|for (-tvis)|gen|ka:postp:fused
                დან|დან|from (-dan)|ins|ka:postp:fused
                კენ|კენ|toward (-kʼen)|gen|ka:postp:fused
                გან|გან|from / by (-gan)|gen|ka:postp:fused
                ვით|ვით|like (-vit)|nom|ka:postp:fused
                მდის|მდე|until (-mdis)|adv|ka:postp:fused
                მდე|მდე|until / up to (-mde)|adv|ka:postp:fused
                ში|ში|in / into (-ši)|dat|ka:postp:fused
                ზე|ზე|on / about (-ze)|dat|ka:postp:fused
                """
            )
            .map { KaPostpRule(it[0], it[1], it[2], it[3], it[4]) }

    val KA_CASE_SUFFIXES: List<KaCaseRule> =
        V2GrammarPackEngine.parseTableRows(
                """
                ებმა|erg|1|pl. ergative (-ebma!)|ka:case:ERG
                ების|gen|1|pl. genitive (-ebis)|ka:case:GEN
                ებით|ins|1|pl. instrumental (-ebit)|ka:case:INS
                ებად|adv|1|pl. adverbial (-ebad)|ka:case:ADV
                ებს|dat|1|pl. dative (-ebs)|ka:case:DAT
                ებო|voc|1|pl. vocative (-ebo!)|ka:case:VOC
                ები|nom|1|pl. nominative (-ebi)|ka:num:plural_eb
                მა|erg|0|ergative (-ma!)|ka:case:ERG
                ის|gen|0|genitive (-is)|ka:case:GEN
                ით|ins|0|instrumental (-it)|ka:case:INS
                ად|adv|0|adverbial (-ad)|ka:case:ADV
                მ|erg|0|ergative (-m!)|ka:case:ERG
                ს|dat|0|dative/gen. (-s)|ka:case:DAT
                თ|ins|0|instrumental (-t)|ka:case:INS
                დ|adv|0|adverbial (-d)|ka:case:ADV
                ო|voc|0|vocative (-o!)|ka:case:VOC
                """
            )
            .map { KaCaseRule(it[0], it[1], it[2] == "1", it[3], it[4]) }

    val CLOSED_EXACT_KA: Map<String, KaClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
                ვარ|aux|არის|I am|per=1,num=sg,tense=pres|ka:cop:aris_a
                ხარ|aux|არის|you are (2sg)|per=2,num=sg,tense=pres|ka:cop:aris_a
                არის|aux|არის|is (3sg)|per=3,num=sg,tense=pres|ka:cop:aris_a
                ვართ|aux|არის|we are|per=1,num=pl,tense=pres|ka:cop:aris_a
                ხართ|aux|არის|you are (2pl/polite)|per=2,num=pl,tense=pres|ka:cop:aris_a
                არიან|aux|არის|they are|per=3,num=pl,tense=pres|ka:cop:aris_a
                იყო|aux|არის|was (3sg aor.)|per=3,num=sg,tense=aor|ka:cop:aris_a
                იქნება|aux|არის|will be (3sg fut.)|per=3,num=sg,tense=fut|ka:cop:aris_a
                მყავს|verb|ჰყავს|I have (animate!)|per=1,num=sg,inv=dat|ka:verb:inversion
                გყავს|verb|ჰყავს|you have (animate!)|per=2,num=sg,inv=dat|ka:verb:inversion
                ჰყავს|verb|ჰყავს|s/he has (animate!)|per=3,num=sg,inv=dat|ka:verb:inversion
                მაქვს|verb|აქვს|I have (inanimate!)|per=1,num=sg,inv=dat|ka:verb:inversion
                გაქვს|verb|აქვს|you have (inanimate!)|per=2,num=sg,inv=dat|ka:verb:inversion
                აქვს|verb|აქვს|s/he has (inanimate!)|per=3,num=sg,inv=dat|ka:verb:inversion
                გვაქვს|verb|აქვს|we have (inanimate!)|per=1,num=pl,inv=dat|ka:verb:inversion
                მინდა|verb|უნდა|I want (dat.-inv.)|per=1,num=sg,inv=dat|ka:verb:inversion
                გინდა|verb|უნდა|you want (dat.-inv.)|per=2,num=sg,inv=dat|ka:verb:inversion
                უნდა|aux|უნდა|must / wants|mood=nec,inv=dat|ka:verb:series2_aor,ka:verb:inversion
                მიყვარს|verb|უყვარს|I love (dat.-inv.!)|per=1,num=sg,inv=dat|ka:verb:inversion
                გიყვარს|verb|უყვარს|you love (dat.-inv.)|per=2,num=sg,inv=dat|ka:verb:inversion
                უყვარს|verb|უყვარს|s/he loves (dat.-inv.)|per=3,num=sg,inv=dat|ka:verb:inversion
                მიყვარხარ|verb|უყვარს|I love you! (1sg→2sg)|per=1,obj=2sg,inv=dat|ka:verb:inversion
                მომწონს|verb|მოსწონს|I like (dat.-inv.)|per=1,num=sg,inv=dat|ka:verb:inversion
                ვიცი|verb|იცის|I know|per=1,num=sg|ka:verb:series1
                იცი|verb|იცის|you know|per=2,num=sg|ka:verb:series1
                იცის|verb|იცის|s/he knows|per=3,num=sg|ka:verb:series1
                ვცხოვრობ|verb|ცხოვრობს|I live|per=1,num=sg,series=I|ka:verb:series1
                ვმუშაობ|verb|მუშაობს|I work|per=1,num=sg,series=I|ka:verb:series1
                ვწერ|verb|წერს|I write|per=1,num=sg,series=I|ka:verb:series1
                დავწერ|verb|დაწერს|I will write|per=1,num=sg,series=I,tense=fut|ka:verb:preverb,ka:verb:series1
                დავწერე|verb|დაწერს|I wrote (aorist)|per=1,num=sg,series=II,tense=aor|ka:verb:series2_aor
                დაწერა|verb|დაწერს|s/he wrote (aorist)|per=3,num=sg,series=II,tense=aor|ka:verb:series2_aor
                დაუწერია|verb|დაწერს|has apparently written!|per=3,num=sg,series=III,tense=evid|ka:verb:series3_evid
                წაიკითხა|verb|კითხულობს|s/he read (aorist)|per=3,num=sg,series=II,tense=aor|ka:verb:series2_aor
                მოვდივარ|verb|მოდის|I am coming (hither)|per=1,num=sg,preverb=მო|ka:verb:preverb
                მოვდივართ|verb|მოდის|we are coming|per=1,num=pl,preverb=მო|ka:verb:preverb
                მოდის|verb|მოდის|comes (hither)|per=3,num=sg,preverb=მო|ka:verb:preverb
                მოვიდა|verb|მოდის|came (aorist)|per=3,num=sg,series=II,tense=aor|ka:verb:series2_aor
                მოვიდნენ|verb|მოდის|they came (aorist)|per=3,num=pl,series=II,tense=aor|ka:verb:series2_aor
                მოსულა|verb|მოდის|has apparently arrived!|per=3,num=sg,series=III,tense=evid|ka:verb:series3_evid
                მოვალ|verb|მოდის|I will come|per=1,num=sg,tense=fut,preverb=მო|ka:verb:preverb
                მივდივარ|verb|მიდის|I am going (thither)|per=1,num=sg,preverb=მი|ka:verb:preverb
                მიდის|verb|მიდის|goes (thither)|per=3,num=sg,preverb=მი|ka:verb:preverb
                წავიდე|verb|მიდის|that I go (optative!)|per=1,num=sg,series=II,mood=opt|ka:verb:series2_aor
                შევხვდები|verb|ხვდება|I will meet|per=1,num=sg,tense=fut|ka:verb:series1
                მოიტანეს|verb|მოაქვს|they brought (aorist)|per=3,num=pl,series=II,tense=aor|ka:verb:series2_aor
                ღელავ|verb|ღელავს|you worry|per=2,num=sg|ka:verb:series1
                გახსოვს|verb|ახსოვს|you remember|per=2,num=sg,inv=dat|ka:verb:inversion
                არ|part|არ|not (factual)|polarity=neg,neg_kind=factual|ka:neg:ar_ver_nu
                ვერ|part|ვერ|cannot / unable to!|polarity=neg,neg_kind=ability|ka:neg:ar_ver_nu
                ნუ|part|ნუ|don’t! (prohibitive)|polarity=neg,neg_kind=prohib|ka:neg:ar_ver_nu
                არა|intj|არა|no!|polarity=neg|ka:neg:ar_ver_nu
                კი|part|კი|yes! · whereas / as for||ka:conj:core
                დიახ|intj|დიახ|yes (formal/polite)||ka:part:clitics
                მე|pron|მე|I / me (Nom/Erg/Dat!)|per=1,num=sg|ka:pron:core
                მეც|pron|მე|I too / me too (-ც)|per=1,num=sg,clitic=ც|ka:pron:core,ka:part:clitics
                შენ|pron|შენ|you (2sg casual)|per=2,num=sg|ka:pron:core
                ის|pron|ის|he / she / it / that|per=3,num=sg,case=nom|ka:pron:core
                იგი|pron|იგი|he / she / it|per=3,num=sg,case=nom|ka:pron:core
                მან|pron|ის|he / she (Ergative!)|per=3,num=sg,case=erg|ka:pron:core,ka:case:ERG
                მას|pron|ის|to him/her/it (Dat.)|per=3,num=sg,case=dat|ka:pron:core,ka:case:DAT
                ჩვენ|pron|ჩვენ|we / us|per=1,num=pl|ka:pron:core
                თქვენ|pron|თქვენ|you (2pl / polite sg.!)|per=2,num=pl|ka:pron:core
                ისინი|pron|ისინი|they|per=3,num=pl,case=nom|ka:pron:core
                მათ|pron|ისინი|they/them (Erg./Dat.!)|per=3,num=pl,case=erg|ka:pron:core,ka:case:ERG
                ჩემი|pron|ჩემი|my / mine|poss=1sg|ka:pron:core
                შენი|pron|შენი|your (sg.)|poss=2sg|ka:pron:core
                მისი|pron|მისი|his / her / its|poss=3sg|ka:pron:core
                ჩვენი|pron|ჩვენი|our|poss=1pl|ka:pron:core
                თქვენი|pron|თქვენი|your (pl./polite)|poss=2pl|ka:pron:core
                ეს|det|ეს|this||ka:pron:core
                რომელიც|pron|რომელი|which / who (-ც rel.)|rel=yes|ka:part:clitics
                რა|pron|რა|what?|q=wh|ka:pron:core
                ვინ|pron|ვინ|who?|q=wh|ka:pron:core
                სად|adv|სად|where?|q=wh|ka:pron:core
                როგორ|adv|როგორ|how?|q=wh|ka:pron:core
                რატომ|adv|რატომ|why?|q=wh|ka:pron:core
                როდის|adv|როდის|when?|q=wh|ka:pron:core
                და|conj|და|and||ka:conj:core
                მაგრამ|conj|მაგრამ|but||ka:conj:core
                ან|conj|ან|or||ka:conj:core
                თუ|conj_sub|თუ|if · or (in Q?)||ka:conj:core
                რომ|conj_sub|რომ|that / when / so that||ka:conj:core
                რადგან|conj_sub|რადგან|because / since||ka:conj:core
                სანამ|conj_sub|სანამ|until / while||ka:conj:core
                ხომ|part|ხომ|right? / surely|q=tag|ka:part:clitics
                თურმე|part|თურმე|apparently / turns out!|evid=yes|ka:verb:series3_evid
                უფრო|adv|უფრო|more (-er)|deg=comp|ka:pos:adj
                ყველაზე|adv|ყველაზე|most (-est)|deg=sup|ka:pos:adj
                ძალიან|adv|ძალიან|very||ka:pos:adj
                დღეს|adv|დღეს|today||ka:case:DAT
                ხვალ|adv|ხვალ|tomorrow||ka:part:clitics
                გუშინ|adv|გუშინ|yesterday||ka:part:clitics
                ახლა|adv|ახლა|now||ka:part:clitics
                უკვე|adv|უკვე|already||ka:part:clitics
                სამი|num|სამი|three (3)||ka:num:plural_eb
                ორი|num|ორი|two (2)||ka:num:plural_eb
                ერთი|num|ერთი|one (1)||ka:num:plural_eb
                გამარჯობა|intj|გამარჯობა|hello!||ka:script:mkhedruli
                გაუმარჯოს|intj|გაუმარჯოს|cheers! / hey!||ka:script:mkhedruli
                მადლობა|noun|მადლობა|thank you!||ka:pos:noun
                არაფრის|pron|არაფერი|you’re welcome! (gen.)|case=gen|ka:case:GEN
                ნახვამდის|intj|ნახვამდის|goodbye!||ka:postp:fused
                უკაცრავად|intj|უკაცრავად|excuse me / sorry!|case=adv|ka:case:ADV
                """
            )
            .associate {
                it[0] to
                    KaClosedSpec(
                        pos = it[1],
                        lemma = it[2],
                        gloss = it[3],
                        features = V2GrammarPackEngine.parseFeatMap(it[4]),
                        cardIds = it[5].split(',').filter(String::isNotEmpty),
                    )
            }

    fun foldKa(s: String): String = s.trim()

    fun romanizeKa(s: String): String =
        buildString(s.length) {
            for (ch in s) append(KA_ROMAN_MAP[ch] ?: ch)
        }

    fun detectConstructions(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
    ): List<ClauseBracket> {
        val out = mutableListOf<ClauseBracket>()
        for (wi in wordIdxs) {
            val raw = tokens[wi].raw
            val p = tokens[wi].primary ?: continue
            val feats = p.features
            if (feats["case"] == "erg") {
                out +=
                    ClauseBracket(
                        type = "split_ergative_agent_ka",
                        shortLabel = "ergative -მა",
                        label = "Series II split-ergative agent ($raw)",
                        surface = raw,
                        explanation =
                            "Georgian Series II (Aorist/Optative) marks transitive agent “$raw” (${p.reading}) with ergative -მა/-მ!",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            val postp = feats["postp"].orEmpty()
            if (postp.isNotEmpty()) {
                out +=
                    ClauseBracket(
                        type = "fused_postposition_ka",
                        shortLabel = "postp. -$postp",
                        label = "Fused Georgian postposition ($raw)",
                        surface = raw,
                        explanation =
                            "Postposition -$postp glued onto “${p.lemma}” → “$raw” (${p.reading}).",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            if (feats["copula"] == "enclitic_a") {
                out +=
                    ClauseBracket(
                        type = "enclitic_copula_a_ka",
                        shortLabel = "enclitic -ა",
                        label = "Enclitic 3sg copula -ა ($raw)",
                        surface = raw,
                        explanation = "3sg copula არის (‘is’) fused onto predicate as -ა ($raw).",
                        startIdx = wi,
                        endIdx = wi,
                    )
            }
            appendNegAndInvKa(wi, raw, p, feats, out)
        }
        return out
    }

    private fun appendNegAndInvKa(
        wi: Int,
        raw: String,
        p: UniversalEntry,
        feats: Map<String, String>,
        out: MutableList<ClauseBracket>,
    ) {
        val negKind = feats["neg_kind"].orEmpty()
        if (negKind in NEG_KINDS) {
            out +=
                ClauseBracket(
                    type = "three_way_negation_ka",
                    shortLabel = "neg. $raw",
                    label = "Georgian $negKind negator ($raw)",
                    surface = raw,
                    explanation =
                        "Georgian splits negation into factual არ, modal inability ვერ (‘cannot!’), and prohibitive ნუ (‘don’t!’).",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
        if (feats["inv"] == "dat") {
            out +=
                ClauseBracket(
                    type = "dative_inversion_ka",
                    shortLabel = "dative-inv.",
                    label = "Dative-inversion verb ($raw)",
                    surface = raw,
                    explanation =
                        "Experiencer/possessor verb “$raw” (${p.reading}) encodes the logical subject as dative indirect object.",
                    startIdx = wi,
                    endIdx = wi,
                )
        }
    }

    private val NEG_KINDS = setOf("factual", "ability", "prohib")
}
