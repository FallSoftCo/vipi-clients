package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.speech.PermissiveIpaPhonemizer
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Sub-2ms cross-platform Viewport Speech Matcher & Global Triple-Tap policy core: matches a
 * learner's spoken IPA sequence (from `Dual-Head v3`) against any currently visible target-language
 * candidate on screen (full message, sub-phrase, or single word) using phonetic-feature-weighted
 * edit distance so mispronounced words still lock onto the intended visible text, with gentle
 * spatial proximity tie-breaking and strict noise/chatter rejection.
 */
object ViewportSpeechMatcherCore {
    const val TRIPLE_TAP_WINDOW_MS: Long = 240L
    const val VAD_ENDPOINT_SILENCE_MS: Long = 420L
    const val MIN_UTTERANCE_SPEECH_MS: Long = 220L
    const val MAX_UTTERANCE_MS: Long = 6_000L
    const val IDLE_AUTO_SLEEP_MS: Long = 8_000L
    const val MIN_MATCH_CONFIDENCE: Double = 0.56
    const val SPATIAL_TIE_BREAK_WEIGHT: Double = 0.06
    const val CONSUMES_IMMERSION_QUOTA: Boolean = false

    enum class SourceKind {
        CHAT_BUBBLE,
        VOICE_NOTE_CAPTION,
        PHOTO_VISION_TAG,
        READER_PARAGRAPH,
        GRAMMAR_STAGE,
        COMPOSER_LENS,
        ME_CHIP,
    }

    data class VisibleSpeechCandidate(
        val id: String,
        val text: String,
        val language: String,
        val centerYNormalized: Double,
        val readingHint: String? = null,
        val ipaHint: String? = null,
        val hasReferenceAudio: Boolean = false,
        val sourceKind: SourceKind = SourceKind.CHAT_BUBBLE,
    )

    data class WordTokenSpan(
        val wordIndex: Int,
        val surface: String,
        val charStart: Int,
        val charEndExclusive: Int,
        val ipaTokens: List<String>,
    )

    data class ViewportMatchResult(
        val candidateId: String,
        val matchedText: String,
        val wordStart: Int,
        val wordEndInclusive: Int,
        val charStart: Int,
        val charEndExclusive: Int,
        val language: String,
        val confidence: Double,
        val acousticSimilarity: Double,
        val matchedWordTokens: List<WordTokenSpan>,
        val hasReferenceAudio: Boolean,
        val sourceKind: SourceKind,
    )

    enum class VadEvent {
        IDLE,
        SPEAKING,
        UTTERANCE_READY,
        AUTO_SLEEP,
    }

    data class VadFrameState(
        val speechActive: Boolean = false,
        val speechMs: Long = 0L,
        val trailingSilenceMs: Long = 0L,
        val idleMs: Long = 0L,
    )

    /** Pure deterministic VAD stepper for 20ms PCM frames (`[-1, 1]`). */
    fun stepVadFrame(
        state: VadFrameState,
        frameRms: Double,
        frameMs: Long = 20L,
        speechThreshold: Double = 0.018,
    ): Pair<VadFrameState, VadEvent> {
        if (frameRms >= speechThreshold) {
            val nextSpeechMs = state.speechMs + frameMs
            val next = VadFrameState(speechActive = true, speechMs = nextSpeechMs)
            return if (nextSpeechMs >= MAX_UTTERANCE_MS) VadFrameState() to VadEvent.UTTERANCE_READY
            else next to VadEvent.SPEAKING
        }
        if (state.speechActive) {
            val nextSilence = state.trailingSilenceMs + frameMs
            if (nextSilence >= VAD_ENDPOINT_SILENCE_MS) {
                return if (state.speechMs >= MIN_UTTERANCE_SPEECH_MS) {
                    VadFrameState() to VadEvent.UTTERANCE_READY
                } else VadFrameState(idleMs = nextSilence) to VadEvent.IDLE
            }
            return state.copy(trailingSilenceMs = nextSilence) to VadEvent.SPEAKING
        }
        val nextIdle = state.idleMs + frameMs
        val ev = if (nextIdle >= IDLE_AUTO_SLEEP_MS) VadEvent.AUTO_SLEEP else VadEvent.IDLE
        return VadFrameState(idleMs = nextIdle) to ev
    }

    fun frameRms(
        samples: FloatArray,
        offset: Int = 0,
        length: Int = samples.size - offset,
    ): Double {
        if (length <= 0 || offset < 0 || offset >= samples.size) return 0.0
        val end = min(samples.size, offset + length)
        var sumSq = 0.0
        for (i in offset until end) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        return sqrt(sumSq / max(1, end - offset).toDouble())
    }

    /**
     * Matches spoken IPA tokens against all currently visible candidates (full text, sliding
     * 2..8-word sub-phrases, and single words). Returns `null` when confidence is below threshold.
     */
    fun matchVisibleCandidate(
        spokenIpaTokens: List<String>,
        candidates: List<VisibleSpeechCandidate>,
        anchorYNormalized: Double? = null,
    ): ViewportMatchResult? {
        val spoken = spokenIpaTokens.mapNotNull { normalizePhoneme(it) }
        if (spoken.size < 2 || candidates.isEmpty()) return null

        var best: ViewportMatchResult? = null
        var bestRank = Double.NEGATIVE_INFINITY
        for (candidate in candidates) {
            val match = bestSpanInCandidate(spoken, candidate, anchorYNormalized) ?: continue
            if (match.second > bestRank) {
                bestRank = match.second
                best = match.first
            }
        }
        return best
    }

    private fun bestSpanInCandidate(
        spoken: List<String>,
        candidate: VisibleSpeechCandidate,
        anchorYNormalized: Double?,
    ): Pair<ViewportMatchResult, Double>? {
        val spans =
            tokenizeWithIpa(
                candidate.text,
                candidate.language,
                candidate.readingHint,
                candidate.ipaHint,
            )
        if (spans.isEmpty()) return null
        val spatialBonus =
            anchorYNormalized?.let {
                (1.0 - abs(candidate.centerYNormalized - it).coerceIn(0.0, 1.0)) *
                    SPATIAL_TIE_BREAK_WEIGHT
            } ?: 0.0

        var best: Pair<ViewportMatchResult, Double>? = null
        val maxWindow = min(spans.size, 8)
        for (startIdx in spans.indices) {
            val concatIpa = ArrayList<String>(24)
            for (endIdx in startIdx until min(spans.size, startIdx + maxWindow)) {
                concatIpa.addAll(spans[endIdx].ipaTokens)
                if (concatIpa.isEmpty()) continue
                val ratio =
                    min(spoken.size, concatIpa.size).toDouble() /
                        max(spoken.size, concatIpa.size).toDouble()
                if (ratio < 0.42) continue
                val sim = phoneticSimilarity(spoken, concatIpa)
                if (sim < MIN_MATCH_CONFIDENCE) continue
                val spanBonus = if (startIdx == 0 && endIdx == spans.lastIndex) 0.015 else 0.0
                val rank = sim + spatialBonus + spanBonus
                if (best == null || rank > best.second) {
                    val cStart = spans[startIdx].charStart
                    val cEnd = spans[endIdx].charEndExclusive
                    best =
                        ViewportMatchResult(
                            candidateId = candidate.id,
                            matchedText = candidate.text.substring(cStart, cEnd),
                            wordStart = startIdx,
                            wordEndInclusive = endIdx,
                            charStart = cStart,
                            charEndExclusive = cEnd,
                            language = candidate.language,
                            confidence = min(1.0, sim),
                            acousticSimilarity = sim,
                            matchedWordTokens = spans.subList(startIdx, endIdx + 1),
                            hasReferenceAudio = candidate.hasReferenceAudio,
                            sourceKind = candidate.sourceKind,
                        ) to rank
                }
            }
        }
        return best
    }

    /** Tokenizes visible text into word spans paired with clean-room canonical IPA tokens. */
    fun tokenizeWithIpa(
        text: String,
        language: String,
        readingHint: String? = null,
        ipaHint: String? = null,
    ): List<WordTokenSpan> {
        val rawWords = extractWordSpans(text)
        if (rawWords.isEmpty()) return emptyList()
        val lang = language.lowercase().substringBefore('-').substringBefore('_')
        tokenizeFromIpaHint(rawWords, ipaHint)?.let {
            return it
        }

        val readingWords =
            if (!readingHint.isNullOrBlank()) extractWordSpans(readingHint) else emptyList()
        return rawWords.mapIndexed { idx, w ->
            val src =
                when {
                    readingWords.size == rawWords.size -> readingWords[idx].surface
                    rawWords.size == 1 && !readingHint.isNullOrBlank() -> readingHint
                    else -> w.surface
                }
            WordTokenSpan(idx, w.surface, w.start, w.end, approximateWordIpa(src, lang))
        }
    }

    private fun tokenizeFromIpaHint(
        rawWords: List<RawSpan>,
        ipaHint: String?,
    ): List<WordTokenSpan>? {
        if (ipaHint.isNullOrBlank()) return null
        val groups = ipaHint.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (groups.size == rawWords.size) {
            return rawWords.mapIndexed { idx, w ->
                WordTokenSpan(idx, w.surface, w.start, w.end, splitIpaString(groups[idx]))
            }
        }
        if (rawWords.size == 1) {
            return listOf(
                WordTokenSpan(
                    0,
                    rawWords[0].surface,
                    rawWords[0].start,
                    rawWords[0].end,
                    splitIpaString(ipaHint),
                )
            )
        }
        return null
    }

    fun approximateWordIpa(word: String, language: String): List<String> {
        val lang = language.lowercase().substringBefore('-').substringBefore('_')
        if (lang in PermissiveIpaPhonemizer.supportedLanguages) {
            val parsed = splitIpaString(PermissiveIpaPhonemizer.phonemizeWord(word, lang))
            if (parsed.isNotEmpty()) return parsed
        }
        val stripped = stripDiacritics(word.lowercase())
        val out = ArrayList<String>(stripped.length)
        var i = 0
        while (i < stripped.length) {
            val pair = if (i + 1 < stripped.length) stripped.substring(i, i + 2) else null
            val digraph = pair?.let { lookupDigraph(it, lang) }
            if (digraph != null) {
                out.addAll(digraph)
                i += 2
            } else {
                val next = if (i + 1 < stripped.length) stripped[i + 1] else '\u0000'
                lookupSingleChar(stripped[i], next, i == stripped.lastIndex, lang)?.let {
                    out.add(it)
                }
                i += 1
            }
        }
        return out
    }

    private fun stripDiacritics(text: String): String {
        val nfd = Normalizer.normalize(text, Normalizer.Form.NFD)
        return buildString(nfd.length) {
            for (ch in nfd) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) append(ch)
            }
        }
    }

    private fun lookupDigraph(pair: String, lang: String): List<String>? {
        LANG_DIGRAPHS["$lang:$pair"]?.let {
            return it
        }
        return COMMON_DIGRAPHS[pair]
    }

    private fun lookupSingleChar(c: Char, next: Char, isLast: Boolean, lang: String): String? {
        if (isLast && lang == "fr" && c in FRENCH_SILENT_FINALS) return null
        if (isLast && lang == "en" && c == 'e') return null
        if (c == 'h' && lang in SILENT_H_LANGS) return null
        if (c == 'c' && (next == 'e' || next == 'i')) return "s"
        if (c == 'g' && lang == "fr" && (next == 'e' || next == 'i')) return "ʒ"
        LANG_CHAR_OVERRIDES["$lang:$c"]?.let {
            return it
        }
        return BASE_CHAR_IPA[c]
    }

    /** Phonetic-feature-weighted similarity in `[0, 1]`. */
    fun phoneticSimilarity(spoken: List<String>, target: List<String>): Double {
        val n = spoken.size
        val m = target.size
        if (n == 0 || m == 0) return 0.0
        val dp = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 0..n) dp[i][0] = i.toDouble()
        for (j in 0..m) dp[0][j] = j.toDouble()
        for (i in 1..n) {
            for (j in 1..m) {
                val sub = dp[i - 1][j - 1] + phonemeDistance(spoken[i - 1], target[j - 1])
                dp[i][j] = min(sub, min(dp[i - 1][j] + 1.0, dp[i][j - 1] + 1.0))
            }
        }
        return (1.0 - dp[n][m] / max(n, m).toDouble()).coerceIn(0.0, 1.0)
    }

    fun phonemeDistance(aRaw: String, bRaw: String): Double {
        val a = normalizePhoneme(aRaw) ?: return 1.0
        val b = normalizePhoneme(bRaw) ?: return 1.0
        if (a == b) return 0.0
        val pair = if (a < b) "$a|$b" else "$b|$a"
        if (pair in CLOSE_PHONE_PAIRS) return 0.25
        if (a in VOWELS && b in VOWELS) return 0.45
        if (PLACE_GROUPS.any { a in it && b in it }) return 0.55
        return 1.0
    }

    private fun normalizePhoneme(raw: String): String? =
        raw.trim().replace("ː", "").replace("ˈ", "").replace("ˌ", "").replace("g", "ɡ").ifEmpty {
            null
        }

    private fun splitIpaString(ipa: String): List<String> {
        val out = ArrayList<String>()
        val clean = ipa.trim()
        var i = 0
        while (i < clean.length) {
            val ch = clean[i]
            if (ch.isWhitespace() || ch in IPA_SKIP_CHARS) {
                i += 1
                continue
            }
            val two = if (i + 1 < clean.length) clean.substring(i, i + 2) else null
            if (two != null && two in MULTI_CHAR_IPA) {
                out.add(two)
                i += 2
            } else {
                normalizePhoneme(ch.toString())?.let { out.add(it) }
                i += 1
            }
        }
        return out
    }

    private data class RawSpan(val surface: String, val start: Int, val end: Int)

    private fun extractWordSpans(text: String): List<RawSpan> {
        val out = ArrayList<RawSpan>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && !text[i].isLetterOrDigit()) i += 1
            if (i >= text.length) break
            val start = i
            while (
                i < text.length && (text[i].isLetterOrDigit() || text[i] == '\'' || text[i] == '’')
            ) i += 1
            if (i > start) out.add(RawSpan(text.substring(start, i), start, i))
        }
        return out
    }

    private val COMMON_DIGRAPHS =
        mapOf(
            "ph" to listOf("f"),
            "ch" to listOf("tʃ"),
            "sh" to listOf("ʃ"),
            "th" to listOf("t"),
            "ng" to listOf("ŋ"),
            "rr" to listOf("r"),
            "qu" to listOf("k"),
        )
    private val LANG_DIGRAPHS =
        mapOf(
            "fr:ch" to listOf("ʃ"),
            "en:th" to listOf("θ"),
            "es:gu" to listOf("ɡ"),
            "fr:gu" to listOf("ɡ"),
            "pt:gu" to listOf("ɡ"),
            "ja:ou" to listOf("o"),
            "fr:ou" to listOf("u"),
            "en:ea" to listOf("i"),
            "es:ue" to listOf("w", "e"),
        )
    private val BASE_CHAR_IPA =
        mapOf(
            'a' to "a",
            'e' to "e",
            'i' to "i",
            'y' to "i",
            'o' to "o",
            'u' to "u",
            'đ' to "d",
            'b' to "b",
            'c' to "k",
            'd' to "d",
            'f' to "f",
            'g' to "ɡ",
            'h' to "h",
            'j' to "dʒ",
            'k' to "k",
            'l' to "l",
            'm' to "m",
            'n' to "n",
            'ñ' to "ɲ",
            'p' to "p",
            'q' to "k",
            'r' to "r",
            's' to "s",
            't' to "t",
            'v' to "v",
            'w' to "w",
            'x' to "k",
            'z' to "z",
        )
    private val LANG_CHAR_OVERRIDES =
        mapOf(
            "vi:o" to "ɔ",
            "fr:u" to "y",
            "es:j" to "x",
            "fr:j" to "ʒ",
            "pt:j" to "ʒ",
            "de:j" to "j",
            "fr:r" to "ʁ",
            "es:r" to "ɾ",
            "ja:r" to "ɾ",
            "en:r" to "ɹ",
            "es:v" to "b",
            "vi:x" to "s",
            "zh:x" to "s",
        )
    private val FRENCH_SILENT_FINALS = setOf('e', 's', 't')
    private val SILENT_H_LANGS = setOf("es", "fr", "it")
    private val IPA_SKIP_CHARS = setOf('/', '[', ']', 'ˈ', 'ˌ', '.', 'ː')
    private val MULTI_CHAR_IPA =
        setOf("tʃ", "dʒ", "ts", "dz", "tɕ", "dʑ", "pʰ", "tʰ", "kʰ", "bʱ", "dʱ", "ɡʱ")
    private val VOWELS =
        setOf(
            "a",
            "ɑ",
            "æ",
            "e",
            "ɛ",
            "ə",
            "ɜ",
            "i",
            "ɪ",
            "o",
            "ɔ",
            "u",
            "ʊ",
            "y",
            "ø",
            "œ",
            "ɯ",
            "ɤ",
            "ʌ",
        )
    private val CLOSE_PHONE_PAIRS =
        setOf(
            "r|ɾ",
            "r|ʁ",
            "r|ɹ",
            "ɾ|ɹ",
            "l|ɹ",
            "l|ɾ",
            "s|θ",
            "z|ð",
            "d|ð",
            "t|θ",
            "i|ɪ",
            "u|ʊ",
            "u|y",
            "e|ɛ",
            "e|ə",
            "o|ɔ",
            "o|ə",
            "a|ɑ",
            "a|æ",
            "a|ə",
            "b|p",
            "d|t",
            "ɡ|k",
            "f|v",
            "s|z",
            "ʃ|ʒ",
            "s|ʃ",
            "k|q",
            "h|x",
            "n|ŋ",
            "n|ɲ",
            "b|v",
            "tʃ|ʃ",
            "dʒ|ʒ",
        )
    private val PLACE_GROUPS =
        listOf(
            setOf("p", "b", "m", "f", "v", "w"),
            setOf("t", "d", "n", "s", "z", "l", "r", "ɾ", "ɹ", "θ", "ð"),
            setOf("ʃ", "ʒ", "tʃ", "dʒ", "j", "ɲ"),
            setOf("k", "ɡ", "ŋ", "x", "ʁ", "q", "h"),
        )
}
