package co.fallsoft.vipi.keyboard

import java.text.Normalizer
import java.util.Locale

/**
 * Pure cross-platform Wave 2 Built-In Keyboard language-production core (`$0` cost, offline):
 * 1. Auto-fading per-key Latin phonetic keycap hints (`keycapHintAlpha` + hold-to-peek).
 * 2. Shallow Production 1-tap target swap chips driven by encrypted `EncounteredVocabStore` words.
 * 3. Mixed-draft Code-Switch Bridge gap word extraction (preserves target tokens & cognates).
 *
 * Mirrored 1:1 in Swift (`VipiCore.ShallowProductionKeyboardCore`) and pinned to canonical golden
 * vectors in `qa/protocol/shallow-production-keyboard-v1.json`.
 */
object ShallowProductionKeyboardCore {
    const val FULL_HINT_TAP_CEILING = 4
    const val MID_FADE_TAP_CEILING = 20
    const val MASTERY_TAP_THRESHOLD = 25
    const val MAX_STORED_TAPS = 30
    const val MISS_STEP_BACK = 3
    const val MIN_PREFIX_CHARS = 2

    data class ReadyWordCandidate(
        val knownLemma: String,
        val targetLemma: String,
        val receptiveCount: Int,
        val producedCount: Int = 0,
        val readingHint: String? = null,
    )

    data class ShallowProductionChip(
        val targetText: String,
        val sourceGloss: String,
        val replaceStart: Int,
        val replaceEnd: Int,
        val isProductionNudge: Boolean,
        val isExactMatch: Boolean,
        val readingHint: String? = null,
    )

    data class CodeSwitchGap(
        val token: String,
        val start: Int,
        val end: Int,
    )

    /**
     * Computes local per-key Latin phonetic hint opacity (`0.0 .. 1.0`). Hold-to-peek always
     * restores `1.0` immediately.
     */
    fun keycapHintAlpha(correctTaps: Int, holdingToPeek: Boolean): Double {
        if (holdingToPeek) return 1.0
        val taps = correctTaps.coerceAtLeast(0)
        if (taps <= FULL_HINT_TAP_CEILING) return 1.0
        if (taps <= MID_FADE_TAP_CEILING) {
            return maxOf(0.15, 1.0 - (taps - FULL_HINT_TAP_CEILING).toDouble() * 0.053125)
        }
        if (taps < MASTERY_TAP_THRESHOLD) {
            return maxOf(0.0, 0.15 - (taps - MID_FADE_TAP_CEILING).toDouble() * 0.0375)
        }
        return 0.0
    }

    /** Updates a key's local touch-typing mastery counter (never synced off-device). */
    fun updateKeycapMasteryTaps(currentTaps: Int, wasCorrect: Boolean): Int {
        val clamped = currentTaps.coerceIn(0, MAX_STORED_TAPS)
        return if (wasCorrect) {
            (clamped + 1).coerceAtMost(MAX_STORED_TAPS)
        } else {
            (clamped - MISS_STEP_BACK).coerceAtLeast(0)
        }
    }

    /** Ranks up to [maxChips] calm 1-tap Shallow Production swap chips for the trailing word. */
    fun suggestShallowProductionChips(
        draft: String,
        candidates: List<ReadyWordCandidate>,
        maxChips: Int = 3,
    ): List<ShallowProductionChip> {
        if (maxChips <= 0 || draft.isEmpty() || candidates.isEmpty()) return emptyList()
        if (draft.last().isWhitespace()) return emptyList()
        val active = trailingActiveToken(draft) ?: return emptyList()
        if (active.text.length < MIN_PREFIX_CHARS || active.hasProtectedPrefix) return emptyList()

        val activeLower = normalizeLower(active.text)
        val existingTokens = extractWordSpans(draft).mapTo(HashSet()) { normalizeLower(it.text) }
        val shouldCapitalize = active.text.first().isUpperCase()

        val scored = mutableListOf<Pair<ShallowProductionChip, Int>>()
        val seenTargets = HashSet<String>()

        for (candidate in candidates) {
            val knownLower = normalizeLower(candidate.knownLemma.trim())
            val targetRaw = candidate.targetLemma.trim()
            val targetLower = normalizeLower(targetRaw)
            if (knownLower.isEmpty() || targetRaw.isEmpty()) continue
            if (targetLower in existingTokens) continue
            if (!seenTargets.add(targetLower)) continue

            val isExact = knownLower == activeLower
            val isPrefix = !isExact && knownLower.startsWith(activeLower)
            if (!isExact && !isPrefix) continue

            val displayTarget =
                if (shouldCapitalize) capitalizeLeadingLetter(targetRaw) else targetRaw
            val chip =
                ShallowProductionChip(
                    targetText = displayTarget,
                    sourceGloss = knownLower,
                    replaceStart = active.startUtf16,
                    replaceEnd = active.endUtf16,
                    isProductionNudge = candidate.producedCount == 0,
                    isExactMatch = isExact,
                    readingHint = candidate.readingHint,
                )
            scored += chip to candidate.receptiveCount
        }

        scored.sortWith(
            compareByDescending<Pair<ShallowProductionChip, Int>> { it.first.isExactMatch }
                .thenByDescending { it.first.isProductionNudge }
                .thenByDescending { it.second }
                .thenBy { it.first.targetText.lowercase(Locale.ROOT) }
        )
        return scored.take(maxChips).map { it.first }
    }

    /**
     * Extracts known-language gap words inside a mixed target+known draft so the Code-Switch Bridge
     * preserves target words/cognates untouched and bridges only genuine vocabulary gaps.
     */
    fun detectCodeSwitchGapWords(
        draft: String,
        knownLexicon: Set<String>,
        targetLexicon: Set<String>,
    ): List<CodeSwitchGap> {
        val spans = extractWordSpans(draft)
        if (spans.isEmpty()) return emptyList()
        val normalizedKnown = knownLexicon.mapTo(HashSet(), ::normalizeLower)
        val normalizedTarget = targetLexicon.mapTo(HashSet(), ::normalizeLower)

        var hasTargetSignal = false
        val knownExclusive = mutableListOf<CodeSwitchGap>()

        for (span in spans) {
            if (span.hasProtectedPrefix) continue
            val lower = normalizeLower(span.text)
            val inKnown = lower in normalizedKnown
            val inTarget = lower in normalizedTarget || containsNonLatinLetter(span.text)
            if (inTarget && !inKnown) {
                hasTargetSignal = true
            } else if (inKnown && !inTarget) {
                knownExclusive +=
                    CodeSwitchGap(token = span.text, start = span.startUtf16, end = span.endUtf16)
            }
        }

        return if (hasTargetSignal) knownExclusive else emptyList()
    }

    private data class WordSpan(
        val text: String,
        val startUtf16: Int,
        val endUtf16: Int,
        val hasProtectedPrefix: Boolean,
    )

    private fun extractWordSpans(text: String): List<WordSpan> {
        val spans = mutableListOf<WordSpan>()
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && !isWordChar(text[i])) i++
            if (i >= n) break
            val start = i
            val hasProtected =
                if (start > 0) {
                    val prev = text[start - 1]
                    prev == '@' || prev == '#' || prev == '/' || prev == ':'
                } else {
                    false
                }
            while (i < n && isWordChar(text[i])) i++
            spans += WordSpan(text.substring(start, i), start, i, hasProtected)
        }
        return spans
    }

    private fun trailingActiveToken(text: String): WordSpan? {
        val spans = extractWordSpans(text)
        val last = spans.lastOrNull() ?: return null
        return if (last.endUtf16 == text.length) last else null
    }

    private fun isWordChar(ch: Char): Boolean = ch.isLetter() || ch == '\'' || ch == '’'

    private fun containsNonLatinLetter(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetter(cp) && cp >= 0x0250) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun normalizeLower(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    private fun capitalizeLeadingLetter(text: String): String {
        if (text.isEmpty()) return text
        return text.substring(0, 1).uppercase(Locale.ROOT) + text.substring(1)
    }
}
