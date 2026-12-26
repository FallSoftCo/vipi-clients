package co.fallsoft.vipi.pronunciation

/**
 * Resolved everyday `2..6` word conversational phrase from a user tap or text selection in chat,
 * composer, or grammar popover.
 */
data class ResolvedConversationalPhrase(
    val surfaceText: String,
    val canonicalKey: String,
    val language: String,
    val wordCount: Int,
    val startUtf16: Int,
    val endUtf16: Int,
)

/**
 * Contiguous target-language practice run resolved when a user taps a highlighted word in a Shallow
 * immersion chat bubble.
 */
data class FocusedPracticeRun(
    val text: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val wordIndices: List<Int>,
    val practiceWordCount: Int,
    val isStudioPhraseEligible: Boolean,
)

/**
 * Segment emitted by [StudioPhraseResolver.planGreedySubPhraseSpans] when stitching local
 * `studio-phrases-v1` `2..6` word conversational phrases inside longer utterances.
 */
sealed interface PhraseStitchSegment {
    data class Phrase(
        val startSpanIndex: Int,
        val endSpanIndexExclusive: Int,
        val canonicalKey: String,
    ) : PhraseStitchSegment {
        val wordCount: Int
            get() = endSpanIndexExclusive - startSpanIndex
    }

    data class SingleWord(val spanIndex: Int) : PhraseStitchSegment
}

/**
 * Pure cross-platform conversational phrase resolver for `studio-phrases-v1/` (`65` languages,
 * `.vpack` v2, `license_id = 7`, `2..6` word phrases).
 *
 * Enforces 1:1 parity across Android (`:core`) and iOS (`VipiCore`):
 * - `2..6` word eligibility & UTF-16 surrogate-safe text selection extraction for Composer/Popover.
 * - Contiguous `2..6` word practice-run grouping when tapping adjacent immersed words in Chat.
 * - Punctuation-aware greedy `6 -> 2` word sub-phrase segmentation for offline Studio stitching.
 * - Dynamic canonical high-bits bucket routing (`key_hash64 >> (64 - bit_length(num_buckets -
 *   1))`).
 * - Strict exclusion of `VpackLicense.STUDIO_VOICE` (`license_id = 7`) from Open Licenses.
 */
object StudioPhraseResolver {

    /**
     * Strictly excludes proprietary generated Studio audio (`license_id = 7`) from Open Licenses
     * and Creative Commons speaker attribution ledgers.
     */
    fun isOpenLicenseEligible(license: VpackLicense): Boolean = license != VpackLicense.STUDIO_VOICE

    /**
     * Routes [canonicalPhraseKey] to its lowercase hex bucket (`00..3f` for `num_buckets = 64`)
     * using canonical high-bits (`key_hash64 >> (64 - (num_buckets - 1).bit_length())`).
     */
    fun routeBucketHex(
        language: String,
        canonicalPhraseKey: String,
        numBuckets: Int,
    ): String {
        require(PronunciationCatalogParser.isValidBucketCount(numBuckets)) {
            "Invalid studio-phrases-v1 bucket count: $numBuckets"
        }
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        require(baseLang.isNotEmpty() && canonicalPhraseKey.isNotBlank()) {
            "Language and canonicalPhraseKey must be non-empty"
        }
        return VpackBucketKey.bucketHex(baseLang, canonicalPhraseKey, numBuckets)
    }

    /**
     * Extracts an eligible `2..6` word conversational phrase from a UTF-16 selection range
     * (`[selectionStartUtf16, selectionEndUtf16)`) in Composer or Popover text.
     *
     * Returns `null` when the selection is collapsed, blank, `< 2` words, or `> 6` words.
     */
    fun resolveSelectedPhrase(
        text: String,
        selectionStartUtf16: Int,
        selectionEndUtf16: Int,
        language: String,
        wordCounter: ((slice: String, canonicalLanguage: String) -> Int)? = null,
    ): ResolvedConversationalPhrase? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (baseLang.isEmpty() || text.isEmpty()) return null

        var lo = minOf(selectionStartUtf16, selectionEndUtf16).coerceIn(0, text.length)
        var hi = maxOf(selectionStartUtf16, selectionEndUtf16).coerceIn(0, text.length)
        if (lo in 1 until text.length && Character.isLowSurrogate(text[lo])) {
            lo -= 1
        }
        if (hi in 1 until text.length && Character.isLowSurrogate(text[hi])) {
            hi += 1
        }
        if (lo >= hi) return null

        val rawSlice = text.substring(lo, hi)
        val trimmed = rawSlice.trim()
        if (trimmed.isEmpty()) return null

        val canonicalKey = PronunciationTextNormalizer.normalize(trimmed, baseLang)
        if (canonicalKey.isEmpty()) return null

        val count = wordCounter?.invoke(trimmed, baseLang) ?: defaultWordCount(trimmed, baseLang)
        if (!PronunciationTextNormalizer.isStudioPhraseWordCount(count)) return null

        val leadTrim = rawSlice.indexOf(trimmed).coerceAtLeast(0)
        val resolvedStart = lo + leadTrim
        val resolvedEnd = (resolvedStart + trimmed.length).coerceAtMost(hi)
        return ResolvedConversationalPhrase(
            surfaceText = trimmed,
            canonicalKey = canonicalKey,
            language = baseLang,
            wordCount = count,
            startUtf16 = resolvedStart,
            endUtf16 = resolvedEnd,
        )
    }

    /**
     * Resolves a tap on [focusedWordIndex] inside [practiceText] where [wordRangesUtf16] are
     * inclusive UTF-16 `IntRange`s of highlighted practice words:
     * - Adjacent practice words separated ONLY by whitespace, punctuation, or Bidi isolate controls
     *   form a contiguous target-language run.
     * - If the tapped word belongs to a multi-word contiguous run whose total word count is `2..6`,
     *   returns the full contiguous conversational phrase run so `studio-phrases-v1/` plays natural
     *   phrase audio.
     * - Otherwise (non-adjacent single word like `"agua"` in `"I want pan and agua"`, or `> 6`
     *   words), returns only the single tapped word entry.
     */
    fun resolveFocusedPracticeRun(
        practiceText: String,
        wordRangesUtf16: List<IntRange>,
        focusedWordIndex: Int,
        language: String,
        wordCounter: ((slice: String, canonicalLanguage: String) -> Int)? = null,
    ): FocusedPracticeRun? {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (baseLang.isEmpty() || focusedWordIndex !in wordRangesUtf16.indices) return null

        val runs = ArrayList<MutableList<Int>>()
        for (idx in wordRangesUtf16.indices) {
            val current = wordRangesUtf16[idx]
            if (current.first < 0 || current.last >= practiceText.length || current.isEmpty()) {
                return null
            }
            val prevRun = runs.lastOrNull()
            if (prevRun == null) {
                runs.add(mutableListOf(idx))
            } else {
                val prevRange = wordRangesUtf16[prevRun.last()]
                val canJoin =
                    current.first > prevRange.last &&
                        isPurePhraseConnectorGap(
                            practiceText.substring(prevRange.last + 1, current.first)
                        )
                if (canJoin) {
                    prevRun.add(idx)
                } else {
                    runs.add(mutableListOf(idx))
                }
            }
        }

        val containingRun = runs.firstOrNull { focusedWordIndex in it } ?: return null
        if (containingRun.size >= 2) {
            val runStart = wordRangesUtf16[containingRun.first()].first
            val runEndExclusive = wordRangesUtf16[containingRun.last()].last + 1
            val runText = practiceText.substring(runStart, runEndExclusive)
            val runWords =
                wordCounter?.invoke(runText, baseLang) ?: defaultWordCount(runText, baseLang)
            if (PronunciationTextNormalizer.isStudioPhraseWordCount(runWords)) {
                return FocusedPracticeRun(
                    text = runText,
                    startUtf16 = runStart,
                    endUtf16 = runEndExclusive,
                    wordIndices = containingRun.toList(),
                    practiceWordCount = runWords,
                    isStudioPhraseEligible = true,
                )
            }
        }

        val single = wordRangesUtf16[focusedWordIndex]
        val singleStart = single.first
        val singleEndExclusive = single.last + 1
        val singleText = practiceText.substring(singleStart, singleEndExclusive)
        val singleWords =
            wordCounter?.invoke(singleText, baseLang) ?: defaultWordCount(singleText, baseLang)
        return FocusedPracticeRun(
            text = singleText,
            startUtf16 = singleStart,
            endUtf16 = singleEndExclusive,
            wordIndices = listOf(focusedWordIndex),
            practiceWordCount = singleWords,
            isStudioPhraseEligible =
                PronunciationTextNormalizer.isStudioPhraseWordCount(singleWords),
        )
    }

    /**
     * Deterministically segments [spans] into greedy `6 -> 2` word conversational sub-phrases
     * matching [hasLocalPhraseMatch] (strictly local Core Pack / cached Stage-2 buckets) without
     * crossing clause or sentence punctuation pauses.
     */
    fun planGreedySubPhraseSpans(
        spans: List<PronunciationWordSpan>,
        hasLocalPhraseMatch: (canonicalPhraseKey: String) -> Boolean,
    ): List<PhraseStitchSegment> {
        if (spans.isEmpty()) return emptyList()
        val result = ArrayList<PhraseStitchSegment>(spans.size)
        var i = 0
        while (i < spans.size) {
            if (spans[i].canonicalKey.isEmpty()) {
                result.add(PhraseStitchSegment.SingleWord(i))
                i += 1
                continue
            }
            var maxEnd = i + 1
            val limit = minOf(spans.size, i + PronunciationTextNormalizer.MAX_STUDIO_PHRASE_WORDS)
            while (maxEnd < limit) {
                val prev = spans[maxEnd - 1]
                val next = spans[maxEnd]
                if (
                    prev.pauseNormalMs > PronunciationTextNormalizer.STANDARD_GAP_NORMAL_MS ||
                        next.canonicalKey.isEmpty()
                ) {
                    break
                }
                maxEnd += 1
            }

            var matchedPhrase: PhraseStitchSegment.Phrase? = null
            for (len in (maxEnd - i) downTo PronunciationTextNormalizer.MIN_STUDIO_PHRASE_WORDS) {
                val key = buildString {
                    for (k in i until (i + len)) {
                        if (k > i) append(' ')
                        append(spans[k].canonicalKey)
                    }
                }
                if (key.isNotEmpty() && hasLocalPhraseMatch(key)) {
                    matchedPhrase =
                        PhraseStitchSegment.Phrase(
                            startSpanIndex = i,
                            endSpanIndexExclusive = i + len,
                            canonicalKey = key,
                        )
                    break
                }
            }
            if (matchedPhrase != null) {
                result.add(matchedPhrase)
                i = matchedPhrase.endSpanIndexExclusive
            } else {
                result.add(PhraseStitchSegment.SingleWord(i))
                i += 1
            }
        }
        return result
    }

    /**
     * Returns `true` iff [gap] contains zero letters, digits, or symbol-words (allowing only
     * whitespace, punctuation, and Unicode Bidi isolate/directional marks).
     */
    fun isPurePhraseConnectorGap(gap: String): Boolean {
        var i = 0
        while (i < gap.length) {
            val cp = gap.codePointAt(i)
            i += Character.charCount(cp)
            if (isBidiFormattingCodePoint(cp)) continue
            if (Character.isLetterOrDigit(cp)) return false
            if (Character.getType(cp) == Character.OTHER_SYMBOL.toInt()) return false
        }
        return true
    }

    private fun isBidiFormattingCodePoint(cp: Int): Boolean =
        cp in 0x2066..0x2069 || cp == 0x200E || cp == 0x200F || cp in 0x202A..0x202E

    private fun defaultWordCount(text: String, canonicalLang: String): Int =
        PronunciationTextNormalizer.tokenize(text, canonicalLang).count {
            it.canonicalKey.isNotEmpty()
        }
}
