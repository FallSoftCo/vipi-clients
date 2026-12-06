package co.fallsoft.vipi.immersion

import java.util.Locale

enum class InputScript {
    NATIVE,
    ROMANIZED,
}

enum class RomanizedTier {
    TIER1_INDIC,
    TIER1_SLAVIC,
    TIER1_GREEK,
    VETO_ONLY,
}

data class RomanizedAssessment(
    val language: String,
    val tier: RomanizedTier,
    val rawTag: String,
    val score: Double,
    val fromExplicitTag: Boolean,
)

/**
 * Pure offline `-Latn` script shield shared across Android immersion pipelines.
 *
 * Prevents Romanized text (e.g. `hi-Latn`, `ru-Latn`, `ar-Latn`) from silently having its `-Latn`
 * subtag stripped into native language codes or being misrouted as Indonesian (`id`) or English
 * (`en`), which would corrupt local NMT output and poison `IntroducedWords`.
 */
object RomanizedScriptShield {
    val tier1IndicLanguages: Set<String> = setOf("hi", "ur", "bn", "mr", "gu", "ta", "te", "kn")
    val tier1SlavicLanguages: Set<String> = setOf("ru", "uk", "bg", "mk")
    val tier1GreekLanguages: Set<String> = setOf("el")
    val vetoOnlyLanguages: Set<String> = setOf("ar", "fa", "ja", "zh", "ko", "he", "th")

    fun tierFor(language: String): RomanizedTier? =
        when (canonicalLanguageTag(language)) {
            in tier1IndicLanguages -> RomanizedTier.TIER1_INDIC
            in tier1SlavicLanguages -> RomanizedTier.TIER1_SLAVIC
            in tier1GreekLanguages -> RomanizedTier.TIER1_GREEK
            in vetoOnlyLanguages -> RomanizedTier.VETO_ONLY
            else -> null
        }

    /** Returns the base language code if [rawTag] explicitly names a `-Latn` non-Latin language. */
    fun parseExplicitLatnBase(rawTag: String): String? {
        val parts = rawTag.trim().split('-', '_')
        if (parts.size < 2) return null
        if (!parts.drop(1).any { it.equals("latn", ignoreCase = true) }) return null
        val base = canonicalLanguageTag(parts.first())
        return base.takeIf { tierFor(it) != null }
    }

    /** Delegates to [co.fallsoft.vipi.readings.ArabicReadingGuard] semantics for convenience. */
    fun isArabicVocalized(text: String): Boolean =
        co.fallsoft.vipi.readings.ArabicReadingGuard.isArabicVocalized(text)

    private fun wordsOf(s: String): Set<String> = s.split(' ').filter { it.isNotEmpty() }.toSet()

    private val protectedRegex =
        Regex(
            "```[\\s\\S]*?(?:```|$)|`[^`\\r\\n]*(?:`|$)|(?i:https?://|www\\.)\\S+|" +
                "[\\p{L}\\p{N}_.+%-]+@[\\p{L}\\p{N}_.-]+\\.[\\p{L}]{2,}|[@#][\\p{L}\\p{N}_]+"
        )
    private val wordRegex = Regex("[A-Za-z0-9']+")

    private val indonesianAnchors =
        wordsOf(
            "saya aku kamu anda tidak bukan yang dengan untuk dari sudah belum akan bisa harus mau " +
                "ingin terima kasih selamat pagi siang malam kabar bagaimana kenapa dimana kapan siapa " +
                "sangat sekali banyak sedikit rumah makan minum jalan hari ini itu mereka kami kita " +
                "adalah juga tapi tetapi karena kalau jika atau lagi nasi goreng terimakasih"
        )

    private val latinLanguageAnchors =
        wordsOf(
            "the and that with this from have they would there their what about which when could " +
                "should please because tomorrow yesterday morning evening hola gracias como estas " +
                "estoy donde cuando porque buenos dias tardes noches amigo amiga quiero puedo tengo " +
                "mañana manana bonjour bonsoir merci beaucoup comment allez vous nous avec pour dans " +
                "demain aujourdhui hallo danke bitte guten morgen abend nicht aber oder heute habari " +
                "asante karibu asubuhi jioni usiku ndiyo hapana tafadhali nzuri sana kesho sasa"
        )

    private val strongMarkers: Map<String, Set<String>> =
        mapOf(
            "hi" to
                wordsOf(
                    "aap aapka aapki aapko aana jaana karna karta karti karo karke kya kyun kyu " +
                        "kyunki kyuki kaise kaisi kahan kaha kaun kuch kal aaj abhi haan nahi nahin " +
                        "bhai yaar dost ghar bahut bohot theek thik accha achha acha hai hain hoon " +
                        "hun hoga hogi gaya gayi gaye raha rahi rahe milte milna bharosa namaste " +
                        "dhanyavaad dhanyawad tumhe tumhara mera meri mere mujhe mujhko humara woh " +
                        "yeh mein lekin phir bilkul zaroor shayad haal chalo baat samajh pata suno " +
                        "dekho bolo"
                ),
            "ur" to
                wordsOf(
                    "salam salaam assalam walaikum shukriya khuda hafiz inshallah mashallah janab " +
                        "meherbani zindagi mohabbat khush waqt subah shaam aap kaise hain hoon nahi " +
                        "nahin theek kya kal aana"
                ),
            "bn" to
                wordsOf(
                    "namaskar nomoshkar tumi ami apni kemon acho achis achen bhalo valo achi " +
                        "dhonnobad kothay keno korcho korchi khub shobai ashbe jabo khabo"
                ),
            "mr" to
                wordsOf(
                    "namaskar kasa kashi aahes ahes aahe ahe aahet tumhi bara bari dhanyavad " +
                        "kuthay karto karte udya khup maja"
                ),
            "gu" to
                wordsOf(
                    "namaste kem cho chho tame chhu majama aabhar saras shu kyare aavjo aaje " +
                        "kaale bahu"
                ),
            "ta" to
                wordsOf(
                    "vanakkam neenga neengal naan eppadi epdi irukkinga irukireergal irukken " +
                        "nalla nandri enna enga eppo aama illai vaanga ponga romba machan"
                ),
            "te" to
                wordsOf(
                    "namaskaram meeru nenu ela unnaru unnanu bagunnara bagunnanu dhanyavadalu " +
                        "enti ekkada eppudu avunu kaadu ledu randi vellandi chala manchi"
                ),
            "kn" to
                wordsOf(
                    "namaskara neevu naanu hegiddira hegiddiri chennagiddene chennagide dhanyavada " +
                        "enu elli yavaga howdu banni hogi tumba"
                ),
            "ru" to
                wordsOf(
                    "privet poka spasibo pozhaluysta pozhalusta zdravstvuy zdravstvuyte dobroe " +
                        "dobry dobryy utro vecher kak dela khorosho horosho plokho ploho zavtra " +
                        "segodnya vchera pridesh pridyosh poydem poydyom davay davai konechno ladno " +
                        "ponyatno izvini prostite mozhno nuzhno ochen bolshoe bolshoye chto gde " +
                        "kogda pochemu zachem tebya menya lyublyu skoro seychas seichas zhdu ty"
                ),
            "uk" to
                wordsOf(
                    "pryvit dyakuyu diakuiu laska yak spravy dobre zavtra sohodni vchora shcho " +
                        "khto chomu duzhe harno vybach pobachymos"
                ),
            "bg" to
                wordsOf(
                    "zdravei zdravey zdrasti blagodarya blagodaria molya molia dobre utre dnes " +
                        "vchera kakvo kade koga zashto mnogo hubavo izvinyavai shte 6te 4ao"
                ),
            "mk" to
                wordsOf(
                    "zdravo fala blagodaram molam kako dobro utre denes vcera shto kade koga " +
                        "zoshto mnogu ubavo izvini"
                ),
            "el" to
                wordsOf(
                    "kalimera kalispera kalinixta kalinychta geia efxaristo efcharisto euxaristo " +
                        "parakalo kaneis kanis kala avrio simera xthes chthes er8eis ertheis erthis " +
                        "8a tha 8elo thelo nai oxi ochi einai pou pote giati poly orea oraia filos " +
                        "agapi sagapo mporo mporeis signomi sygnomi entaxei entaxi 3ero 3erw"
                ),
            "ar" to
                wordsOf(
                    "mar7aba 7abibi 7elw 3ala 3andi 3shan 2ana 2olt 5alas 9abah ta3al shukran " +
                        "shokran yalla habibi habibti kifak keefak ezayak marhaba ahlan sabah kheir " +
                        "khair bokra bukra wallah mashallah hamdullah mafi mushkila tamam kwayes tayeb"
                ),
            "fa" to
                wordsOf(
                    "chetori khobi khoobi khobam mamnoon mamnun farda emrooz dirooz khodahafez " +
                        "khodafez chikar mikoni mikonam mikham bale kheili kheyli doostet daram " +
                        "azizam bebakhshid lotfan kojayi"
                ),
            "ja" to
                wordsOf(
                    "konnichiwa konbanwa ohayou ohayo arigatou arigato sumimasen gomennasai " +
                        "sayonara ashita kyou kinou genki desu desuka masu masen shimasu onegai " +
                        "onegaishimasu daijoubu daijobu wakarimashita wakarimasen watashi anata " +
                        "kawaii oishii tanoshii yokatta ikimashou tabemashou jaane"
                ),
            "zh" to
                wordsOf(
                    "nihao xiexie duibuqi meiguanxi zaijian mingtian jintian zuotian women nimen " +
                        "tamen shenme weishenme zenme nali keyi bukeyi xihuan zhidao buzhidao " +
                        "feichang meiyou youdian wo"
                ),
            "ko" to
                wordsOf(
                    "annyeong annyeonghaseyo gamsahamnida kamsahamnida gomawo mianhae " +
                        "joesonghamnida jinaesseo naeil oneul eoje saranghae saranghaeyo gwaenchana " +
                        "algesseo eodi eonje aniyo jinjja daebak meogeosseo mannayo sipeo hwaiting"
                ),
            "he" to
                wordsOf(
                    "shalom toda raba bevakashah bevakasha slicha boker erev layla tov mahar " +
                        "hayom etmol sababa beseder yofi nishma shlomcha shlomech lehitraot"
                ),
            "th" to
                wordsOf(
                    "sawasdee sawadee khrap krap krub khob khun khop sabai sabay aroi aroy phrung " +
                        "khao thueng"
                ),
        )

    private val urExclusive =
        wordsOf("salam salaam assalam walaikum khuda hafiz inshallah mashallah meherbani waqt")
    private val arabiziDigitPattern =
        Regex("^[a-z]*[235789][a-z]+[a-z0-9]*$|^[a-z]+[235789][a-z]*$")
    private val greeklishDigitPattern = Regex("^(?:8a|8elo|er8eis|3er[ow]|4axno|[a-z]+8[a-z]+)$")

    private val singleTokenUnambiguous: Map<String, String> =
        mapOf(
            "namaste" to "hi",
            "dhanyavaad" to "hi",
            "dhanyawad" to "hi",
            "namaskar" to "mr",
            "nomoshkar" to "bn",
            "dhonnobad" to "bn",
            "vanakkam" to "ta",
            "namaskaram" to "te",
            "namaskara" to "kn",
            "privet" to "ru",
            "spasibo" to "ru",
            "pozhaluysta" to "ru",
            "zdravstvuyte" to "ru",
            "pryvit" to "uk",
            "dyakuyu" to "uk",
            "zdravei" to "bg",
            "blagodarya" to "bg",
            "kalimera" to "el",
            "kalispera" to "el",
            "efxaristo" to "el",
            "efcharisto" to "el",
            "mar7aba" to "ar",
            "7abibi" to "ar",
            "shukran" to "ar",
            "konnichiwa" to "ja",
            "arigatou" to "ja",
            "sumimasen" to "ja",
            "annyeonghaseyo" to "ko",
            "gamsahamnida" to "ko",
            "sawasdee" to "th",
            "shalom" to "he",
        )

    fun assess(
        text: String,
        rawHypotheses: List<Pair<String, Float>> = emptyList(),
        source: String? = null,
        target: String? = null,
    ): RomanizedAssessment? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || MessageSegmentation.containsNonLatinLetters(trimmed)) return null
        if (!MessageSegmentation.containsAnyLetter(trimmed)) return null

        val stripped = protectedRegex.replace(trimmed, " ")
        val words =
            wordRegex
                .findAll(stripped)
                .map { it.value.lowercase(Locale.ROOT) }
                .filter { tok -> tok.any { it in 'a'..'z' } }
                .toList()
        if (words.isEmpty()) return null

        val latnHyps = rawHypotheses.mapNotNull { (tag, conf) ->
            parseExplicitLatnBase(tag)?.let { base -> Triple(base, tag, conf) }
        }
        val bestLatn = latnHyps.maxByOrNull { it.third }
        val nonLatnLatinTop =
            rawHypotheses
                .filter { parseExplicitLatnBase(it.first) == null }
                .map { canonicalLanguageTag(it.first) to it.second }
                .filter { it.first != "und" && it.first != "id" && it.first != "ms" }
                .maxByOrNull { it.second }

        val indonesianHits = words.count { it in indonesianAnchors }
        val latinAnchorHits = words.count { it in latinLanguageAnchors }

        if (bestLatn != null && bestLatn.third >= 0.35f) {
            val (base, rawTag, conf) = bestLatn
            val dominatedByNativeLatin =
                nonLatnLatinTop != null &&
                    nonLatnLatinTop.second > conf + 0.20f &&
                    (latinAnchorHits >= 2 || indonesianHits >= 2)
            if (!dominatedByNativeLatin) {
                val resolvedBase = resolveHiUrTie(base, words, source, target)
                tierFor(resolvedBase)?.let { tier ->
                    return RomanizedAssessment(
                        language = resolvedBase,
                        tier = tier,
                        rawTag = rawTag,
                        score = conf.toDouble(),
                        fromExplicitTag = true,
                    )
                }
            }
        }

        if (indonesianHits >= 2 && indonesianHits * 2 >= words.size) return null
        if (latinAnchorHits >= 2 && latinAnchorHits * 2 >= words.size) return null

        if (words.any { greeklishDigitPattern.matches(it) }) {
            return RomanizedAssessment("el", RomanizedTier.TIER1_GREEK, "el-Latn", 0.92, false)
        }
        if (words.any { !greeklishDigitPattern.matches(it) && arabiziDigitPattern.matches(it) }) {
            return RomanizedAssessment("ar", RomanizedTier.VETO_ONLY, "ar-Latn", 0.92, false)
        }

        if (words.size == 1) {
            val only = words.first()
            val mapped = singleTokenUnambiguous[only] ?: return null
            val resolved =
                when {
                    only == "namaskar" && (source == "bn" || target == "bn") -> "bn"
                    only == "namaste" && (source == "gu" || target == "gu") -> "gu"
                    else -> mapped
                }
            val tier = tierFor(resolved) ?: return null
            return RomanizedAssessment(resolved, tier, "$resolved-Latn", 0.85, false)
        }

        var bestLang: String? = null
        var bestHits = 0
        var bestDistinct = 0
        var bestRatio = 0.0
        val distinctWords = words.toSet()

        for ((lang, markers) in strongMarkers) {
            val hits = words.count { it in markers }
            val distinct = distinctWords.count { it in markers }
            if (hits == 0) continue
            val ratio = hits.toDouble() / words.size.toDouble()
            val thresholdMet =
                (distinct >= 2 && hits >= 2 && ratio >= 0.28) ||
                    (words.size == 2 && hits == 2) ||
                    (distinct >= 2 && (lang == source || lang == target) && ratio >= 0.25)
            if (!thresholdMet) continue
            if (hits > bestHits || (hits == bestHits && distinct > bestDistinct)) {
                bestLang = lang
                bestHits = hits
                bestDistinct = distinct
                bestRatio = ratio
            }
        }

        val winner = bestLang ?: return null
        if (latinAnchorHits >= bestHits || indonesianHits >= bestHits) return null

        val resolved = resolveHiUrTie(winner, words, source, target)
        val tier = tierFor(resolved) ?: return null
        val confidence = minOf(0.95, 0.55 + 0.40 * bestRatio)
        return RomanizedAssessment(resolved, tier, "$resolved-Latn", confidence, false)
    }

    private fun resolveHiUrTie(
        candidate: String,
        words: List<String>,
        source: String?,
        target: String?,
    ): String {
        if (candidate != "hi" && candidate != "ur") return candidate
        if (words.any { it in urExclusive }) return "ur"
        if (source == "ur" || target == "ur") return "ur"
        if (candidate == "ur" && (source == "hi" || target == "hi")) return "hi"
        return candidate
    }
}
