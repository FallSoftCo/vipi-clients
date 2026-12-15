package co.fallsoft.vipi.immersion

/**
 * Pure speech text extractor for Vipi's In-App Immersion Browser ensuring untranslated
 * source-language DOM paragraphs are NEVER tagged as `targetLanguage` and fed into target-language
 * human pronunciation or TTS.
 *
 * - **Shallow (`SHALLOW`)**: extracts ONLY the visible translated target-language immersion spans
 *   (from [BrowserTranslatedSegment.highlights]) in viewport order.
 * - **Deep (`READER`)**: extracts ONLY translated target-language title/paragraphs (skipping
 *   pending/failed untranslated source paragraphs when `sourceLanguage != targetLanguage`).
 * - **Off (`OFF`)**: returns empty when `sourceLanguage != targetLanguage` so raw source pages are
 *   never read with the wrong target voice.
 */
internal object ImmersionBrowserSpeechExtractor {
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun extractLiveDomSpeech(
        mode: BrowserImmersionMode,
        visibleDomText: String,
        translatedSegments: List<BrowserTranslatedSegment>,
        sourceLanguage: String,
        targetLanguage: String,
        maxChars: Int = 1_500,
    ): String {
        if (maxChars <= 0) return ""
        val trimmed = visibleDomText.trim()
        if (trimmed.isEmpty()) return ""
        if (sourceLanguage == targetLanguage) {
            return collapseWhitespace(trimmed).take(maxChars).trim()
        }
        if (mode != BrowserImmersionMode.SHALLOW) return ""
        return extractShallowTargetSpans(trimmed, translatedSegments, maxChars)
    }

    fun extractShallowTargetSpans(
        visibleDomText: String,
        translatedSegments: List<BrowserTranslatedSegment>,
        maxChars: Int = 1_500,
    ): String {
        if (maxChars <= 0 || visibleDomText.isBlank() || translatedSegments.isEmpty()) return ""
        val normalizedVisible = collapseWhitespace(visibleDomText)
        if (normalizedVisible.isEmpty()) return ""

        val matchedByPosition = ArrayList<Pair<Int, List<String>>>()
        for (segment in translatedSegments) {
            if (segment.highlights.isEmpty()) continue
            val words = extractHighlightWords(segment)
            if (words.isEmpty()) continue
            val normImmersed = collapseWhitespace(segment.immersedText)
            val fullIdx =
                if (normImmersed.isNotEmpty()) normalizedVisible.indexOf(normImmersed) else -1
            if (fullIdx >= 0) {
                matchedByPosition.add(fullIdx to words)
                continue
            }
            // Fallback when DOM already returned target-only spans rather than full paragraphs:
            // verify every highlight word appears in order in the visible speech payload.
            val orderedIdx = findOrderedSubsequenceIndex(normalizedVisible, words)
            if (orderedIdx >= 0) {
                matchedByPosition.add(orderedIdx to words)
            }
        }
        if (matchedByPosition.isEmpty()) return ""

        matchedByPosition.sortBy { it.first }
        val out = StringBuilder()
        var previousWord: String? = null
        for ((_, words) in matchedByPosition) {
            for (word in words) {
                if (word.equals(previousWord, ignoreCase = true)) continue
                val sep = if (out.isEmpty()) "" else ", "
                if (out.length + sep.length + word.length > maxChars) {
                    return out.toString().trim()
                }
                out.append(sep).append(word)
                previousWord = word
            }
        }
        return out.toString().trim()
    }

    fun extractDeepReaderSpeech(
        title: String,
        translatedTitle: String?,
        paragraphs: List<TranslatedReaderParagraph>,
        startParagraphIndex: Int,
        includeTitle: Boolean,
        sourceLanguage: String,
        targetLanguage: String,
        maxChars: Int = 1_500,
    ): String {
        if (maxChars <= 0) return ""
        if (sourceLanguage == targetLanguage) {
            return ImmersionBrowserReaderPolicy.collectSpeechText(
                title = title,
                translatedTitle = translatedTitle,
                paragraphs = paragraphs,
                startParagraphIndex = startParagraphIndex,
                includeTitle = includeTitle,
                revealed = false,
                maxChars = maxChars,
            )
        }
        val parts = ArrayList<String>()
        if (includeTitle) {
            val cleanTitle = translatedTitle?.trim().orEmpty()
            if (cleanTitle.isNotEmpty()) parts.add(cleanTitle)
        }
        val safeStart = startParagraphIndex.coerceAtLeast(0)
        for (idx in safeStart until paragraphs.size) {
            val entry = paragraphs[idx]
            if (entry.status != ReaderParagraphStatus.TRANSLATED) continue
            val translated = entry.translatedText?.trim().orEmpty()
            if (translated.isNotEmpty()) parts.add(translated)
        }
        if (parts.isEmpty()) return ""
        val out = StringBuilder()
        for (part in parts) {
            if (out.isEmpty()) {
                if (part.length <= maxChars) {
                    out.append(part)
                } else {
                    val slice = part.substring(0, maxChars)
                    val lastSpace = slice.lastIndexOf(' ')
                    out.append(
                        if (lastSpace > maxChars / 2) slice.substring(0, lastSpace).trimEnd()
                        else slice.trimEnd()
                    )
                    break
                }
            } else {
                val sep = "\n\n"
                if (out.length + sep.length + part.length > maxChars) break
                out.append(sep).append(part)
            }
        }
        return out.toString().trim()
    }

    private fun extractHighlightWords(segment: BrowserTranslatedSegment): List<String> {
        val text = segment.immersedText
        val out = ArrayList<String>(segment.highlights.size)
        for (span in segment.highlights) {
            if (span.start < 0 || span.end <= span.start || span.end > text.length) continue
            val slice = collapseWhitespace(text.substring(span.start, span.end))
            if (slice.isNotEmpty()) out.add(slice)
        }
        return out
    }

    private fun findOrderedSubsequenceIndex(haystack: String, words: List<String>): Int {
        var firstIdx = -1
        var searchFrom = 0
        for (word in words) {
            val idx = haystack.indexOf(word, startIndex = searchFrom)
            if (idx < 0) return -1
            if (firstIdx < 0) firstIdx = idx
            searchFrom = idx + word.length
        }
        return firstIdx
    }

    private fun collapseWhitespace(text: String): String =
        WHITESPACE_REGEX.replace(text.trim(), " ")
}
