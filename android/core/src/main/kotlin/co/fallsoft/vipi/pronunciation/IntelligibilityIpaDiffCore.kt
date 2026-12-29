package co.fallsoft.vipi.pronunciation

import java.text.Normalizer
import java.util.Locale

/**
 * Pure cross-platform Wave 2 speech-intelligibility & active-recall core (`$0` cost, offline):
 * 1. OS ASR Intelligibility IPA-Diff (`compareAsrIntelligibility`).
 * 2. `ImmersionReaderView` Karaoke Read-Aloud real-time word-clearing cursor
 *    (`advanceKaraokeCursor`).
 * 3. `PhotoVisionOverlay` Blur-to-Recall evaluation (`evaluateRecallAttempt`).
 *
 * Mirrored 1:1 in Swift (`VipiCore.IntelligibilityIpaDiffCore`) and pinned to canonical golden
 * vectors in `qa/protocol/intelligibility-ipa-diff-v1.json`.
 */
object IntelligibilityIpaDiffCore {
    const val DEFAULT_LOOKAHEAD_WINDOW = 3

    enum class ContrastKind(val wire: String) {
        SUBSTITUTION("substitution"),
        DELETION("deletion"),
        INSERTION("insertion"),
    }

    data class PhonemeContrast(
        val kind: ContrastKind,
        val intendedPhone: String?,
        val heardPhone: String?,
    )

    data class IntelligibilityDiffResult(
        val isExactMatch: Boolean,
        val intelligibilityScore: Double,
        val firstContrast: PhonemeContrast?,
    )

    data class KaraokeCursorUpdate(
        val nextCursor: Int,
        val newlyClearedIndices: List<Int>,
        val completedFraction: Double,
    )

    enum class RecallOutcome(val wire: String) {
        EXACT("exact"),
        CLOSE_DIACRITIC("close_diacritic"),
        RETRY("retry"),
    }

    /**
     * Compares on-device OS ASR transcript against intended text + IPA to surface a single
     * actionable phoneme contrast without requiring any external LLM or cloud API.
     */
    fun compareAsrIntelligibility(
        intendedText: String,
        heardText: String,
        intendedIpa: String,
        heardIpa: String,
    ): IntelligibilityDiffResult {
        val normIntended = normalizeText(intendedText, stripDiacritics = false)
        val normHeard = normalizeText(heardText, stripDiacritics = false)
        if (normIntended.isNotEmpty() && normIntended == normHeard) {
            return IntelligibilityDiffResult(
                isExactMatch = true,
                intelligibilityScore = 1.0,
                firstContrast = null,
            )
        }

        val a = tokenizeIpa(intendedIpa)
        val b = tokenizeIpa(heardIpa)
        if (a.isEmpty() && b.isEmpty()) {
            return IntelligibilityDiffResult(
                isExactMatch = false,
                intelligibilityScore = 0.0,
                firstContrast = null,
            )
        }

        val n = a.size
        val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j
        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] =
                    minOf(
                        dp[i - 1][j - 1] + cost,
                        minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    )
            }
        }

        val edits = dp[n][m]
        if (edits == 0) {
            return IntelligibilityDiffResult(
                isExactMatch = true,
                intelligibilityScore = 1.0,
                firstContrast = null,
            )
        }

        val ops = mutableListOf<PhonemeContrast>()
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && a[i - 1] == b[j - 1] && dp[i][j] == dp[i - 1][j - 1]) {
                i--
                j--
            } else if (i > 0 && j > 0 && dp[i][j] == dp[i - 1][j - 1] + 1) {
                ops += PhonemeContrast(ContrastKind.SUBSTITUTION, a[i - 1], b[j - 1])
                i--
                j--
            } else if (i > 0 && dp[i][j] == dp[i - 1][j] + 1) {
                ops += PhonemeContrast(ContrastKind.DELETION, a[i - 1], null)
                i--
            } else {
                ops += PhonemeContrast(ContrastKind.INSERTION, null, b[j - 1])
                j--
            }
        }

        val firstContrast = ops.lastOrNull()
        val denom = maxOf(1, maxOf(n, m)).toDouble()
        val score = maxOf(0.0, 1.0 - edits.toDouble() / denom)
        return IntelligibilityDiffResult(
            isExactMatch = false,
            intelligibilityScore = score,
            firstContrast = firstContrast,
        )
    }

    /**
     * Advances the real-time Karaoke Read-Aloud cursor monotonically using streaming ASR tokens.
     */
    fun advanceKaraokeCursor(
        expectedWords: List<String>,
        spokenTranscript: String,
        currentCursor: Int,
        lookahead: Int = DEFAULT_LOOKAHEAD_WINDOW,
    ): KaraokeCursorUpdate {
        val total = expectedWords.size
        if (total == 0) {
            return KaraokeCursorUpdate(
                nextCursor = 0,
                newlyClearedIndices = emptyList(),
                completedFraction = 0.0,
            )
        }
        val start = currentCursor.coerceIn(0, total)
        val window = lookahead.coerceAtLeast(1)
        val spokenTokens = splitNormalizedWords(spokenTranscript, stripDiacritics = true)
        if (spokenTokens.isEmpty() || start >= total) {
            return KaraokeCursorUpdate(
                nextCursor = start,
                newlyClearedIndices = emptyList(),
                completedFraction = start.toDouble() / total.toDouble(),
            )
        }

        val normalizedExpected = expectedWords.map { normalizeText(it, stripDiacritics = true) }
        var cursor = start
        for (token in spokenTokens) {
            if (cursor >= total) break
            val endSearch = minOf(total - 1, cursor + window)
            val matchIndex = (cursor..endSearch).firstOrNull { normalizedExpected[it] == token }
            if (matchIndex != null) {
                cursor = matchIndex + 1
            }
        }

        val cleared = if (cursor > start) (start until cursor).toList() else emptyList()
        return KaraokeCursorUpdate(
            nextCursor = cursor,
            newlyClearedIndices = cleared,
            completedFraction = cursor.toDouble() / total.toDouble(),
        )
    }

    /**
     * Evaluates a learner's Photo Vision Blur-to-Recall guess (`exact`, `close_diacritic`, or
     * `retry`).
     */
    fun evaluateRecallAttempt(target: String, attempt: String): RecallOutcome {
        val normTarget = normalizeText(target, stripDiacritics = false)
        val normAttempt = normalizeText(attempt, stripDiacritics = false)
        if (normTarget.isEmpty() || normAttempt.isEmpty()) return RecallOutcome.RETRY
        if (normTarget == normAttempt) return RecallOutcome.EXACT

        val foldedTarget = normalizeText(target, stripDiacritics = true)
        val foldedAttempt = normalizeText(attempt, stripDiacritics = true)
        return if (foldedTarget.isNotEmpty() && foldedTarget == foldedAttempt) {
            RecallOutcome.CLOSE_DIACRITIC
        } else {
            RecallOutcome.RETRY
        }
    }

    /**
     * Splits an IPA string into phonetic units (combining diacritics and IPA modifiers stay
     * attached).
     */
    fun tokenizeIpa(raw: String): List<String> {
        val wrappers =
            setOf('/', '[', ']', 'ˈ', 'ˌ', '.', ' ', '\t', '\n', '|', '‖').mapTo(HashSet()) {
                it.code
            }
        val modifiers =
            setOf('ː', 'ˑ', 'ʰ', 'ʱ', 'ʼ', 'ʲ', 'ʷ', 'ˤ', 'ˠ', '̚', '\u0303', '\u032F').mapTo(
                HashSet()
            ) {
                it.code
            }
        val normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val units = mutableListOf<String>()
        var idx = 0
        while (idx < normalized.length) {
            val cp = normalized.codePointAt(idx)
            idx += Character.charCount(cp)
            if (cp in wrappers) continue
            val type = Character.getType(cp)
            val isCombining =
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt()
            val str = String(Character.toChars(cp))
            if ((isCombining || cp in modifiers) && units.isNotEmpty()) {
                units[units.lastIndex] = units.last() + str
            } else {
                units += str
            }
        }
        return units
    }

    private fun normalizeText(raw: String, stripDiacritics: Boolean): String =
        splitNormalizedWords(raw, stripDiacritics).joinToString(" ")

    private fun splitNormalizedWords(raw: String, stripDiacritics: Boolean): List<String> {
        val source =
            if (stripDiacritics) stripCombiningDiacritics(raw)
            else Normalizer.normalize(raw, Normalizer.Form.NFC)
        val lower = source.lowercase(Locale.ROOT)
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < lower.length) {
            val cp = lower.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isLetter(cp) || Character.isDigit(cp)) {
                current.appendCodePoint(cp)
            } else if (current.isNotEmpty()) {
                tokens += current.toString()
                current.setLength(0)
            }
        }
        if (current.isNotEmpty()) tokens += current.toString()
        return tokens
    }

    private fun stripCombiningDiacritics(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        var i = 0
        while (i < decomposed.length) {
            val cp = decomposed.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) {
                out.appendCodePoint(cp)
            }
        }
        return Normalizer.normalize(out.toString(), Normalizer.Form.NFC)
    }
}
