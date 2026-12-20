package co.fallsoft.vipi.immersion

import java.text.BreakIterator
import java.util.Locale

fun canonicalLanguageTag(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return when (val lang = locale.language) {
        "cmn" -> "zh"
        "nb" -> "no"
        "fil" -> "tl"
        "iw" -> "he"
        "in" -> "id"
        "" -> tag.lowercase(Locale.ROOT)
        else -> lang
    }
}

enum class ScriptFamily {
    LATIN,
    ARABIC,
    CYRILLIC,
    DEVANAGARI,
    BENGALI,
    GUJARATI,
    KANNADA,
    MALAYALAM,
    TAMIL,
    TELUGU,
    GREEK,
    HEBREW,
    GEORGIAN,
    HANGUL,
    KANA,
    HAN,
    THAI,
    OTHER,
}

enum class ScriptRunKind {
    SOURCE,
    TARGET,
    LITERAL,
}

data class ScriptRun(val start: Int, val end: Int, val kind: ScriptRunKind)

data class SegmentClassification(
    val language: String,
    val mixedDistinctScripts: Boolean = false,
)

/**
 * Pure script, sentence, and binary `{source, target}` classification helpers shared across Full
 * and Shallow immersion paths.
 */
object MessageSegmentation {
    private val catalogLanguages =
        setOf(
            "af",
            "ar",
            "az",
            "be",
            "bg",
            "bn",
            "bs",
            "ca",
            "cs",
            "cy",
            "da",
            "de",
            "el",
            "en",
            "eo",
            "es",
            "et",
            "eu",
            "fa",
            "fi",
            "fr",
            "ga",
            "gl",
            "gu",
            "he",
            "hi",
            "hr",
            "ht",
            "hu",
            "id",
            "is",
            "it",
            "ja",
            "ka",
            "kn",
            "ko",
            "lt",
            "lv",
            "mk",
            "ml",
            "mr",
            "ms",
            "mt",
            "nl",
            "no",
            "pl",
            "pt",
            "ro",
            "ru",
            "sk",
            "sl",
            "sq",
            "sr",
            "sv",
            "sw",
            "ta",
            "te",
            "th",
            "tl",
            "tr",
            "ug",
            "uk",
            "ur",
            "vi",
            "zh",
        )

    fun scriptOf(codePoint: Int): ScriptFamily? {
        if (!Character.isLetter(codePoint)) return null
        return when (codePoint) {
            in 0x0041..0x024F,
            in 0x1E00..0x1EFF,
            in 0x2C60..0x2C7F,
            in 0xA720..0xA7FF -> ScriptFamily.LATIN
            in 0x0370..0x03FF,
            in 0x1F00..0x1FFF -> ScriptFamily.GREEK
            in 0x0400..0x052F,
            in 0x2DE0..0x2DFF,
            in 0xA640..0xA69F -> ScriptFamily.CYRILLIC
            in 0x0590..0x05FF,
            in 0xFB1D..0xFB4F -> ScriptFamily.HEBREW
            in 0x0600..0x06FF,
            in 0x0750..0x077F,
            in 0x08A0..0x08FF,
            in 0xFB50..0xFDFF,
            in 0xFE70..0xFEFF -> ScriptFamily.ARABIC
            in 0x0900..0x097F -> ScriptFamily.DEVANAGARI
            in 0x0980..0x09FF -> ScriptFamily.BENGALI
            in 0x0A80..0x0AFF -> ScriptFamily.GUJARATI
            in 0x0B80..0x0BFF -> ScriptFamily.TAMIL
            in 0x0C00..0x0C7F -> ScriptFamily.TELUGU
            in 0x0C80..0x0CFF -> ScriptFamily.KANNADA
            in 0x0D00..0x0D7F -> ScriptFamily.MALAYALAM
            in 0x0E00..0x0E7F -> ScriptFamily.THAI
            in 0x10A0..0x10FF,
            in 0x2D00..0x2D2F -> ScriptFamily.GEORGIAN
            in 0x1100..0x11FF,
            in 0x3130..0x318F,
            in 0xA960..0xA97F,
            in 0xAC00..0xD7AF,
            in 0xD7B0..0xD7FF -> ScriptFamily.HANGUL
            in 0x3040..0x309F,
            in 0x30A0..0x30FF,
            in 0x31F0..0x31FF,
            in 0xFF65..0xFF9F -> ScriptFamily.KANA
            in 0x3400..0x4DBF,
            in 0x4E00..0x9FFF,
            in 0xF900..0xFAFF,
            in 0x20000..0x2A6DF -> ScriptFamily.HAN
            else -> ScriptFamily.OTHER
        }
    }

    fun primaryScript(language: String): ScriptFamily =
        when (canonicalLanguageTag(language)) {
            "ar",
            "fa",
            "ug",
            "ur" -> ScriptFamily.ARABIC
            "ru",
            "uk",
            "bg",
            "be",
            "mk",
            "sr" -> ScriptFamily.CYRILLIC
            "hi",
            "mr" -> ScriptFamily.DEVANAGARI
            "bn" -> ScriptFamily.BENGALI
            "gu" -> ScriptFamily.GUJARATI
            "kn" -> ScriptFamily.KANNADA
            "ml" -> ScriptFamily.MALAYALAM
            "ta" -> ScriptFamily.TAMIL
            "te" -> ScriptFamily.TELUGU
            "el" -> ScriptFamily.GREEK
            "he" -> ScriptFamily.HEBREW
            "ka" -> ScriptFamily.GEORGIAN
            "ko" -> ScriptFamily.HANGUL
            "ja" -> ScriptFamily.KANA
            "zh" -> ScriptFamily.HAN
            "th" -> ScriptFamily.THAI
            else -> ScriptFamily.LATIN
        }

    fun hasDistinctScripts(source: String, target: String): Boolean {
        val s = canonicalLanguageTag(source)
        val t = canonicalLanguageTag(target)
        if (setOf(s, t) == setOf("zh", "ja")) return false
        return primaryScript(s) != primaryScript(t)
    }

    fun containsLetters(text: String, language: String): Boolean {
        val code = canonicalLanguageTag(language)
        val expected = primaryScript(code)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val kind = scriptOf(cp)
            if (kind != null) {
                if (code == "ja" && (kind == ScriptFamily.KANA || kind == ScriptFamily.HAN))
                    return true
                if (kind == expected) return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    fun containsNonLatinLetters(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val kind = scriptOf(cp)
            if (kind != null && kind != ScriptFamily.LATIN) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun containsAnyLetter(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (Character.isLetter(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun hasNonAsciiLetter(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp > 0x7F && Character.isLetter(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun wordCount(text: String, language: String, limit: Int = 3): Int {
        val iterator = BreakIterator.getWordInstance(Locale.forLanguageTag(language))
        iterator.setText(text)
        var start = iterator.first()
        var end = iterator.next()
        var count = 0
        while (end != BreakIterator.DONE) {
            if (containsAnyLetter(text.substring(start, end))) {
                count++
                if (count >= limit) return count
            }
            start = end
            end = iterator.next()
        }
        return count
    }

    fun sentenceRanges(text: String): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val ranges = mutableListOf<IntRange>()
        fun appendSentences(blockStart: Int, blockEnd: Int) {
            val block = text.substring(blockStart, blockEnd)
            val iterator = BreakIterator.getSentenceInstance(Locale.ROOT)
            iterator.setText(block)
            var start = iterator.first()
            var end = iterator.next()
            var count = 0
            while (end != BreakIterator.DONE) {
                var s = start
                var e = end
                while (s < e && text[blockStart + s].isWhitespace()) s++
                while (e > s && text[blockStart + e - 1].isWhitespace()) e--
                if (e > s) {
                    ranges += (blockStart + s) until (blockStart + e)
                    count++
                }
                start = end
                end = iterator.next()
            }
            if (count == 0 && block.isNotBlank()) {
                var s = blockStart
                var e = blockEnd
                while (s < e && text[s].isWhitespace()) s++
                while (e > s && text[e - 1].isWhitespace()) e--
                if (e > s) ranges += s until e
            }
        }
        var lineStart = 0
        var i = 0
        while (i < text.length) {
            if (text[i] == '\n' || text[i] == '\r') {
                if (lineStart < i) appendSentences(lineStart, i)
                while (i < text.length && (text[i] == '\n' || text[i] == '\r')) i++
                lineStart = i
            } else {
                i++
            }
        }
        if (lineStart < text.length) appendSentences(lineStart, text.length)
        return ranges.ifEmpty { listOf(text.indices) }
    }

    /**
     * Splits a single mixed-script sentence into contiguous SOURCE, TARGET, and LITERAL runs so
     * foreign-script tokens are preserved verbatim without ML Kit corruption.
     */
    fun scriptRuns(text: String, source: String, target: String): List<ScriptRun> {
        if (text.isEmpty() || !hasDistinctScripts(source, target)) {
            return listOf(ScriptRun(0, text.length, ScriptRunKind.SOURCE))
        }
        val sourceCode = canonicalLanguageTag(source)
        val targetCode = canonicalLanguageTag(target)
        val sourceScript = primaryScript(sourceCode)
        val targetScript = primaryScript(targetCode)

        fun matchesScript(kind: ScriptFamily, lang: String, expected: ScriptFamily): Boolean =
            if (lang == "ja") kind == ScriptFamily.KANA || kind == ScriptFamily.HAN
            else kind == expected

        data class TaggedPoint(val start: Int, val end: Int, val tag: ScriptRunKind)
        val points = mutableListOf<TaggedPoint>()
        var idx = 0
        while (idx < text.length) {
            val cp = text.codePointAt(idx)
            val next = idx + Character.charCount(cp)
            val family = scriptOf(cp)
            val tag =
                when {
                    family == null -> ScriptRunKind.LITERAL
                    matchesScript(family, targetCode, targetScript) -> ScriptRunKind.TARGET
                    matchesScript(family, sourceCode, sourceScript) -> ScriptRunKind.SOURCE
                    else -> ScriptRunKind.SOURCE
                }
            points += TaggedPoint(idx, next, tag)
            idx = next
        }

        val letterTags = points.filter { it.tag != ScriptRunKind.LITERAL }
        if (
            letterTags.none { it.tag == ScriptRunKind.TARGET } ||
                letterTags.none { it.tag == ScriptRunKind.SOURCE }
        ) {
            val singleKind =
                if (letterTags.any { it.tag == ScriptRunKind.TARGET }) ScriptRunKind.TARGET
                else ScriptRunKind.SOURCE
            return listOf(ScriptRun(0, text.length, singleKind))
        }

        // Partition around alternating SOURCE and TARGET letter clusters; neutral characters inside
        // a same-kind cluster stay inside that run, while gaps strictly between different kinds or
        // outside edges become LITERAL (except trailing terminal punctuation after the final SOURCE
        // run).
        val rawClusters = mutableListOf<ScriptRun>()
        var pos = 0
        while (pos < points.size) {
            val pt = points[pos]
            if (pt.tag == ScriptRunKind.LITERAL) {
                var endPos = pos + 1
                while (endPos < points.size && points[endPos].tag == ScriptRunKind.LITERAL) endPos++
                rawClusters += ScriptRun(pt.start, points[endPos - 1].end, ScriptRunKind.LITERAL)
                pos = endPos
                continue
            }
            val activeKind = pt.tag
            val runStart = pt.start
            var lastActiveEnd = pt.end
            var scan = pos + 1
            while (scan < points.size) {
                if (points[scan].tag == activeKind) {
                    lastActiveEnd = points[scan].end
                    scan++
                } else if (points[scan].tag == ScriptRunKind.LITERAL) {
                    var lookahead = scan + 1
                    while (
                        lookahead < points.size && points[lookahead].tag == ScriptRunKind.LITERAL
                    ) {
                        lookahead++
                    }
                    if (lookahead < points.size && points[lookahead].tag == activeKind) {
                        lastActiveEnd = points[lookahead].end
                        scan = lookahead + 1
                    } else {
                        break
                    }
                } else {
                    break
                }
            }
            // Keep trailing non-whitespace punctuation glued to a SOURCE run at end of sentence
            // (or before whitespace gap), e.g., "today!" -> translate with punctuation.
            var extEnd = lastActiveEnd
            if (activeKind == ScriptRunKind.SOURCE) {
                var trail = pos
                while (trail < points.size && points[trail].end <= lastActiveEnd) trail++
                while (
                    trail < points.size &&
                        points[trail].tag == ScriptRunKind.LITERAL &&
                        !text.substring(points[trail].start, points[trail].end).all {
                            it.isWhitespace()
                        } &&
                        (trail + 1 >= points.size || points[trail + 1].tag != ScriptRunKind.TARGET)
                ) {
                    extEnd = points[trail].end
                    trail++
                }
            }
            rawClusters += ScriptRun(runStart, extEnd, activeKind)
            var nextPos = pos
            while (nextPos < points.size && points[nextPos].end <= extEnd) nextPos++
            pos = nextPos
        }
        return rawClusters
    }

    fun matchesShortTarget(
        text: String,
        target: String,
        source: String?,
        hypotheses: List<Pair<String, Float>>,
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.toByteArray(Charsets.UTF_8).size > 32_768) return false
        val targetCode = canonicalLanguageTag(target)
        val sourceCode = source?.let(::canonicalLanguageTag)
        val nonLatin = containsNonLatinLetters(trimmed)
        if (sourceCode != null && hasDistinctScripts(sourceCode, targetCode)) {
            if (containsLetters(trimmed, sourceCode) && containsLetters(trimmed, targetCode)) {
                return false
            }
        }
        var targetScore = 0f
        var sourceScore = 0f
        for ((lang, score) in hypotheses) {
            val code = canonicalLanguageTag(lang)
            if (code == targetCode) targetScore = maxOf(targetScore, score)
            if (sourceCode != null && code == sourceCode) sourceScore = maxOf(sourceScore, score)
        }
        val topCode = hypotheses.firstOrNull()?.first?.let(::canonicalLanguageTag)
        if (topCode == targetCode && nonLatin && sourceScore < 0.15f) return true
        if (sourceCode != null && sourceScore >= 0.20f && !nonLatin) return false
        val hasDiacritic = hasNonAsciiLetter(trimmed)
        val threshold = if (hasDiacritic || nonLatin) 0.35f else 0.45f
        if (targetScore < threshold) return false
        if (sourceCode != null && !nonLatin && targetScore <= sourceScore + 0.15f) return false
        return true
    }

    fun classifySegment(
        segment: String,
        source: String,
        target: String,
        hypotheses: List<Pair<String, Float>>,
        allowedLanguages: Set<String> = catalogLanguages,
        tokenCountProvider: (String, String) -> Int = ::wordCount,
    ): SegmentClassification {
        val trimmed = segment.trim()
        if (trimmed.isEmpty() || !containsAnyLetter(trimmed)) {
            return SegmentClassification(source)
        }
        val sourceCode = canonicalLanguageTag(source)
        val targetCode = canonicalLanguageTag(target)
        val distinctScripts = hasDistinctScripts(sourceCode, targetCode)
        val hasSourceScript = containsLetters(trimmed, sourceCode)
        val hasTargetScript = containsLetters(trimmed, targetCode)
        val nonLatin = containsNonLatinLetters(trimmed)

        val normalizedHyps = hypotheses.mapNotNull { (code, score) ->
            val c = canonicalLanguageTag(code)
            c.takeIf { it in allowedLanguages }?.let { it to score }
        }
        val top = normalizedHyps.firstOrNull()
        val sourceScore =
            normalizedHyps.filter { it.first == sourceCode }.maxOfOrNull { it.second } ?: 0f
        val targetScore =
            normalizedHyps.filter { it.first == targetCode }.maxOfOrNull { it.second } ?: 0f

        if (distinctScripts) {
            if (hasSourceScript && hasTargetScript) {
                return SegmentClassification(sourceCode, mixedDistinctScripts = true)
            }
            if (hasTargetScript && !hasSourceScript) {
                return classifyTargetScriptSegment(
                    trimmed,
                    sourceCode,
                    targetCode,
                    nonLatin,
                    normalizedHyps,
                    targetScore,
                    tokenCountProvider,
                )
            }
            if (!hasSourceScript && !hasTargetScript) {
                if (
                    top != null &&
                        top.first != sourceCode &&
                        (nonLatin || tokenCountProvider(trimmed, sourceCode) >= 3)
                ) {
                    return SegmentClassification(top.first)
                }
                return SegmentClassification(sourceCode)
            }
            // hasSourceScript && !hasTargetScript
            if (
                tokenCountProvider(trimmed, sourceCode) >= 3 &&
                    top != null &&
                    top.first != sourceCode &&
                    top.first != targetCode &&
                    top.second >= 0.75f &&
                    top.second > sourceScore + 0.25f
            ) {
                return SegmentClassification(top.first)
            }
            return SegmentClassification(sourceCode)
        }

        // Same-script pair (Latin<->Latin or zh<->ja)
        if (nonLatin) {
            if (top != null) return SegmentClassification(top.first)
            return SegmentClassification(sourceCode)
        }
        if (matchesShortTarget(trimmed, targetCode, sourceCode, normalizedHyps)) {
            return SegmentClassification(targetCode)
        }
        if (tokenCountProvider(trimmed, sourceCode) >= 3) {
            if (targetScore >= 0.50f && sourceScore < 0.20f && targetScore > sourceScore + 0.15f) {
                return SegmentClassification(targetCode)
            }
            if (
                top != null &&
                    top.first != sourceCode &&
                    top.first != targetCode &&
                    top.second >= 0.75f &&
                    top.second > sourceScore + 0.25f &&
                    top.second > targetScore + 0.25f
            ) {
                return SegmentClassification(top.first)
            }
        }
        return SegmentClassification(sourceCode)
    }

    private fun classifyTargetScriptSegment(
        trimmed: String,
        sourceCode: String,
        targetCode: String,
        nonLatin: Boolean,
        normalizedHyps: List<Pair<String, Float>>,
        targetScore: Float,
        tokenCountProvider: (String, String) -> Int,
    ): SegmentClassification {
        if (targetCode == "ug" && looksLikeUyghur(trimmed)) return SegmentClassification("ug")
        if (matchesShortTarget(trimmed, targetCode, sourceCode, normalizedHyps)) {
            return SegmentClassification(targetCode)
        }
        if (nonLatin) return SegmentClassification(targetCode)
        val top = normalizedHyps.firstOrNull()
        val tCount = tokenCountProvider(trimmed, targetCode)
        if (tCount < 3 && (top == null || top.first == targetCode)) {
            return SegmentClassification(targetCode)
        }
        if (tCount >= 3) {
            if (
                top != null &&
                    top.first != sourceCode &&
                    top.first != targetCode &&
                    top.second >= 0.75f &&
                    top.second > targetScore + 0.25f
            ) {
                return SegmentClassification(top.first)
            }
            if (top == null || top.first == targetCode) return SegmentClassification(targetCode)
        }
        return SegmentClassification(sourceCode)
    }

    private val uyghurDistinctCodePoints =
        setOf(0x06C6, 0x06C7, 0x06C8, 0x06CB, 0x06D0, 0x06D5, 0x06AD)

    fun looksLikeUyghur(text: String): Boolean {
        var arabicLetters = 0
        var uyghurMarkers = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (
                Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC &&
                    Character.isLetter(cp)
            ) {
                arabicLetters++
                if (cp in uyghurDistinctCodePoints) uyghurMarkers++
            }
            i += Character.charCount(cp)
        }
        return arabicLetters >= 3 && uyghurMarkers >= 2
    }
}
