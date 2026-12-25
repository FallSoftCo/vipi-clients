package co.fallsoft.vipi.mebot

import java.text.Normalizer
import java.util.Locale

data class NormalizedUtterance(
    val rawText: String,
    val foldedText: String,
    val rawTokens: List<String>,
    val canonicalTokens: List<String>,
    val negatedTokens: Set<String>,
    val correctedTypos: Map<String, String>,
    val hashtags: List<String>,
    val handles: List<String>,
)

data class NarrativeCheckResult(
    val forceJournalCapture: Boolean,
    val reason: String,
    val cueChips: List<MeBotCueChip>,
)

/**
 * Stage 1 Normalizer, Noisy-Channel Typo Corrector, Dual-Locale Lexicon, Negation-Scope Binder, and
 * Stage 1.5 Capture-First Narrative-vs-Command Guard.
 *
 * Uses strictly locale-independent Unicode scalar normalization and integer edit-distance costs so
 * Kotlin (`:core`) and Swift (`VipiCore`) produce identical token streams.
 */
object MeBotNormalizer {
    private val whitespaceRegex = Regex("\\s+")
    private val tokenSplitRegex = Regex("[^\\p{L}\\p{N}_@#:'/-]+")

    private val builtInShorthands: Map<String, String> =
        mapOf(
            "tmrw" to "tomorrow",
            "tmr" to "tomorrow",
            "wkdays" to "weekdays",
            "wkdys" to "weekdays",
            "wknds" to "weekends",
            "snd" to "sound",
            "chklist" to "checklist",
            "chcklist" to "checklist",
            "remidner" to "reminder",
            "lang" to "language",
            "mins" to "minutes",
            "hrs" to "hours",
        )

    private val politeFillers: Set<String> = setOf("hey", "hi", "please", "pls", "plz", "kindly")

    private val negationTriggers: Set<String> =
        setOf("not", "no", "dont", "don't", "never", "stop", "off", "disable", "unmute")

    private val canonicalOntologyTerms: List<String> =
        listOf(
                "account",
                "alias",
                "around",
                "backup",
                "bedtime",
                "checklist",
                "chime",
                "contact",
                "custom",
                "delete",
                "downtime",
                "etiquette",
                "export",
                "focus",
                "forever",
                "friday",
                "gestures",
                "grammar",
                "history",
                "hours",
                "invite",
                "japanese",
                "journal",
                "language",
                "lookup",
                "lunch",
                "meaning",
                "message",
                "morning",
                "night",
                "pause",
                "payment",
                "practice",
                "previews",
                "privacy",
                "profile",
                "quiet",
                "record",
                "reminder",
                "remind",
                "routine",
                "sandbox",
                "saved",
                "schedule",
                "shallow",
                "share",
                "sharing",
                "shortcuts",
                "silence",
                "silent",
                "sleep",
                "sound",
                "spanish",
                "switch",
                "taught",
                "timezone",
                "tomorrow",
                "tonight",
                "translate",
                "venmo",
                "voice",
                "weekdays",
                "weekends",
            )
            .sorted()

    private val protectedNarrativeWords: Set<String> =
        setOf(
            "blocked",
            "checked",
            "coffee",
            "couldnt",
            "deleted",
            "didnt",
            "dinner",
            "dreamed",
            "earlier",
            "exhausted",
            "feeling",
            "flight",
            "focused",
            "grateful",
            "lunchtime",
            "memories",
            "minutes",
            "muted",
            "nothing",
            "quietly",
            "quieter",
            "reminded",
            "river",
            "sleeping",
            "sleepy",
            "slept",
            "sounded",
            "sounds",
            "talking",
            "thinking",
            "thought",
            "tired",
            "walking",
            "watching",
            "weather",
            "wished",
            "wonder",
            "yesterday",
        )

    private val qwertyNeighbors: Map<Char, String> =
        mapOf(
            'a' to "qwsz",
            'b' to "vghn",
            'c' to "xdfv",
            'd' to "serfcx",
            'e' to "wsdr",
            'f' to "drtgvc",
            'g' to "ftyhbv",
            'h' to "gyujnb",
            'i' to "ujko",
            'j' to "huikmn",
            'k' to "jiolm",
            'l' to "kop",
            'm' to "njk",
            'n' to "bhjm",
            'o' to "iklp",
            'p' to "ol",
            'q' to "wa",
            'r' to "edft",
            's' to "awedxz",
            't' to "rfgy",
            'u' to "yhji",
            'v' to "cfgb",
            'w' to "qase",
            'x' to "zsdc",
            'y' to "tghu",
            'z' to "asx",
        )

    /** Secondary target-language concept keywords for Vipi code-switched commands. */
    private val localeConceptLexicon: Map<String, Map<String, String>> =
        mapOf(
            "es" to
                mapOf(
                    "silencio" to "quiet",
                    "descanso" to "downtime",
                    "dormir" to "sleep",
                    "sonido" to "sound",
                    "tono" to "chime",
                    "lista" to "checklist",
                    "recordatorio" to "reminder",
                    "recordar" to "remind",
                    "manana" to "tomorrow",
                    "perfil" to "profile",
                    "idioma" to "language",
                    "practicar" to "practice",
                    "deshacer" to "undo",
                ),
            "fr" to
                mapOf(
                    "silencieux" to "quiet",
                    "silence" to "quiet",
                    "repos" to "downtime",
                    "dormir" to "sleep",
                    "son" to "sound",
                    "liste" to "checklist",
                    "rappel" to "reminder",
                    "demain" to "tomorrow",
                    "profil" to "profile",
                    "langue" to "language",
                    "annuler" to "undo",
                ),
            "de" to
                mapOf(
                    "ruhezeit" to "downtime",
                    "stumm" to "mute",
                    "schlafen" to "sleep",
                    "ton" to "sound",
                    "klang" to "chime",
                    "liste" to "checklist",
                    "erinnerung" to "reminder",
                    "morgen" to "tomorrow",
                    "profil" to "profile",
                    "sprache" to "language",
                    "ruckgangig" to "undo",
                ),
            "pt" to
                mapOf(
                    "silencio" to "quiet",
                    "descanso" to "downtime",
                    "dormir" to "sleep",
                    "som" to "sound",
                    "lista" to "checklist",
                    "lembrete" to "reminder",
                    "amanha" to "tomorrow",
                    "perfil" to "profile",
                    "idioma" to "language",
                    "desfazer" to "undo",
                ),
            "it" to
                mapOf(
                    "silenzio" to "quiet",
                    "pausa" to "downtime",
                    "suono" to "sound",
                    "elenco" to "checklist",
                    "promemoria" to "reminder",
                    "domani" to "tomorrow",
                    "profilo" to "profile",
                    "lingua" to "language",
                    "annulla" to "undo",
                ),
            "ja" to
                mapOf(
                    "おやすみ" to "downtime",
                    "サイレント" to "quiet",
                    "ミュート" to "mute",
                    "マイサウンド" to "sound",
                    "サウンド" to "sound",
                    "チェックリスト" to "checklist",
                    "リマインダー" to "reminder",
                    "明日" to "tomorrow",
                    "プロフィール" to "profile",
                    "日本語" to "japanese",
                    "スペイン語" to "spanish",
                    "元に戻す" to "undo",
                ),
            "ko" to
                mapOf(
                    "취침" to "downtime",
                    "무음" to "quiet",
                    "사운드" to "sound",
                    "소리" to "sound",
                    "체크리스트" to "checklist",
                    "알림" to "reminder",
                    "내일" to "tomorrow",
                    "프로필" to "profile",
                    "한국어" to "korean",
                    "취소" to "undo",
                ),
            "zh" to
                mapOf(
                    "免打扰" to "downtime",
                    "静音" to "quiet",
                    "声音" to "sound",
                    "铃声" to "chime",
                    "清单" to "checklist",
                    "提醒" to "reminder",
                    "明天" to "tomorrow",
                    "资料" to "profile",
                    "中文" to "chinese",
                    "撤销" to "undo",
                ),
            "ar" to
                mapOf(
                    "هدوء" to "downtime",
                    "صامت" to "quiet",
                    "كتم" to "mute",
                    "صوتي" to "sound",
                    "صوت" to "sound",
                    "قائمة" to "checklist",
                    "تذكير" to "reminder",
                    "غدا" to "tomorrow",
                    "ملفي" to "profile",
                    "تراجع" to "undo",
                ),
            "sw" to
                mapOf(
                    "kimya" to "quiet",
                    "utulivu" to "downtime",
                    "sauti" to "sound",
                    "orodha" to "checklist",
                    "nikumbushe" to "remind",
                    "kesho" to "tomorrow",
                    "wasifu" to "profile",
                    "lugha" to "language",
                    "tendua" to "undo",
                ),
        )

    fun foldText(text: String): String {
        if (text.isEmpty()) return ""
        val widthFolded =
            StringBuilder(text.length).apply {
                var idx = 0
                while (idx < text.length) {
                    val cp = text.codePointAt(idx)
                    idx += Character.charCount(cp)
                    when {
                        cp in 0xFF01..0xFF5E -> appendCodePoint(cp - 0xFEE0)
                        cp == 0x3000 -> append(' ')
                        cp == 0x2018 || cp == 0x2019 -> append('\'')
                        cp == 0x2013 || cp == 0x2014 -> append('-')
                        else -> appendCodePoint(cp)
                    }
                }
            }
        val nfd = Normalizer.normalize(widthFolded.toString(), Normalizer.Form.NFD)
        val stripped =
            StringBuilder(nfd.length).apply {
                var idx = 0
                while (idx < nfd.length) {
                    val cp = nfd.codePointAt(idx)
                    idx += Character.charCount(cp)
                    if (isCombiningMarkToStrip(cp)) continue
                    appendCodePoint(cp)
                }
            }
        return Normalizer.normalize(stripped.toString(), Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .trim()
            .replace(whitespaceRegex, " ")
    }

    private fun isCombiningMarkToStrip(cp: Int): Boolean =
        cp in 0x0300..0x036F || cp in 0x064B..0x065F || cp == 0x0670 || cp in 0x0591..0x05C7

    fun normalize(
        rawText: String,
        knownLanguage: String,
        targetLanguage: String,
        learnedTypos: Map<String, LearnedTypoEntry>,
        contacts: List<MeBotContact>,
    ): NormalizedUtterance {
        val folded = foldText(rawText)
        val activeLocales =
            linkedSetOf(
                MeBotImmersionRenderer.canonicalLang(knownLanguage),
                MeBotImmersionRenderer.canonicalLang(targetLanguage),
            )
        val segmented = injectNonSpaceLexiconBoundaries(folded, activeLocales)
        val rawTokens =
            segmented
                .split(tokenSplitRegex)
                .map { it.trim('\'', '-', '/', ':') }
                .filter { it.isNotEmpty() }

        val contactNames =
            contacts
                .flatMap {
                    listOf(foldText(it.displayName), foldText(it.handle)) +
                        foldText(it.displayName).split(' ')
                }
                .filter { it.isNotEmpty() }
                .toSet()

        val corrected = LinkedHashMap<String, String>()
        val canonical = ArrayList<String>(rawTokens.size)
        for (tok in rawTokens) {
            if (tok in politeFillers && rawTokens.size > 2) continue
            val mapped = resolveToken(tok, activeLocales, learnedTypos, contactNames, corrected)
            canonical += mapped
        }

        val negated = LinkedHashSet<String>()
        var negWindow = 0
        for (tok in canonical) {
            if (tok in negationTriggers) {
                negWindow = 2
                if (tok == "unmute") negated += "mute"
                continue
            }
            if (negWindow > 0) {
                if (tok !in setOf("my", "the", "a", "to", "for")) {
                    negated += tok
                    negWindow--
                }
            }
        }

        val hashtags = rawTokens.filter { it.startsWith('#') && it.length > 1 }
        val handles = rawTokens.filter { it.startsWith('@') && it.length > 1 }
        return NormalizedUtterance(
            rawText = rawText,
            foldedText = folded,
            rawTokens = rawTokens,
            canonicalTokens = canonical,
            negatedTokens = negated,
            correctedTypos = corrected,
            hashtags = hashtags,
            handles = handles,
        )
    }

    private fun injectNonSpaceLexiconBoundaries(folded: String, locales: Set<String>): String {
        var working = folded
        for (lang in locales) {
            if (lang != "ja" && lang != "zh" && lang != "ko") continue
            val lex = localeConceptLexicon[lang] ?: continue
            for (term in lex.keys.sortedByDescending { it.length }) {
                if (working.contains(term)) {
                    working = working.replace(term, " $term ")
                }
            }
        }
        return working.replace(whitespaceRegex, " ").trim()
    }

    private fun resolveToken(
        token: String,
        activeLocales: Set<String>,
        learnedTypos: Map<String, LearnedTypoEntry>,
        contactNames: Set<String>,
        correctedOut: MutableMap<String, String>,
    ): String {
        for (lang in activeLocales) {
            val hit = localeConceptLexicon[lang]?.get(token)
            if (hit != null) return hit
        }
        val learned = learnedTypos[token]
        if (learned != null && (learned.explicit || learned.count >= 2)) {
            correctedOut[token] = learned.canonical
            return learned.canonical
        }
        val shorthand = builtInShorthands[token]
        if (shorthand != null) {
            correctedOut[token] = shorthand
            return shorthand
        }
        if (
            token.length < 5 ||
                token.startsWith('@') ||
                token.startsWith('#') ||
                token in protectedNarrativeWords ||
                token in contactNames ||
                token in canonicalOntologyTerms ||
                !token.all { it in 'a'..'z' }
        ) {
            return token
        }
        val maxCost = if (token.length <= 6) 10 else 18
        var bestTerm: String? = null
        var bestCost = maxCost + 1
        for (candidate in canonicalOntologyTerms) {
            if (kotlin.math.abs(candidate.length - token.length) > 2) continue
            val cost = weightedDamerauLevenshtein(token, candidate, maxCost)
            if (cost < bestCost) {
                bestCost = cost
                bestTerm = candidate
            }
        }
        if (bestTerm != null) {
            correctedOut[token] = bestTerm
            return bestTerm
        }
        return token
    }

    fun weightedDamerauLevenshtein(a: String, b: String, maxCost: Int): Int {
        val n = a.length
        val m = b.length
        val inf = maxCost + 100
        val dp = Array(n + 1) { IntArray(m + 1) { inf } }
        dp[0][0] = 0
        for (i in 1..n) dp[i][0] = i * 10
        for (j in 1..m) dp[0][j] = j * 10
        for (i in 1..n) {
            var rowMin = inf
            for (j in 1..m) {
                val subCost =
                    when {
                        a[i - 1] == b[j - 1] -> 0
                        qwertyNeighbors[a[i - 1]]?.contains(b[j - 1]) == true -> 8
                        else -> 10
                    }
                var best =
                    minOf(
                        dp[i - 1][j] + 10,
                        dp[i][j - 1] + 10,
                        dp[i - 1][j - 1] + subCost,
                    )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, dp[i - 2][j - 2] + 8)
                }
                dp[i][j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > maxCost) return inf
        }
        return dp[n][m]
    }
}
