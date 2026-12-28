package co.fallsoft.vipi.core.slang

import java.text.Normalizer
import java.util.Locale
import java.util.regex.Pattern

/**
 * Pure JVM reference implementation of Vipi's 6-stage deterministic slang normalizer and FNV-1a
 * 64-bit hash, matching `scripts/slang_normalizer.py` bit-for-bit.
 */
object SlangNormalizer {
    const val VSL1_VERSION = 1
    const val VSL1_HEADER_SIZE = 64
    const val VSL1_RECORD_SIZE = 36

    const val FNV1A_64_OFFSET: ULong = 0xCBF29CE484222325uL
    const val FNV1A_64_PRIME: ULong = 0x00000100000001B3uL

    const val FLAG_ACCENT_FOLD_SAFE = 1 shl 0
    const val FLAG_POLARITY_QUESTION = 1 shl 1
    const val FLAG_POLARITY_EXCLAMATION = 1 shl 2
    const val FLAG_CLAUSE_OPENER_ONLY = 1 shl 3
    const val REGISTER_SHIFT = 4
    const val REGISTER_MASK = 0x000F shl REGISTER_SHIFT
    const val FLAG_IS_FOLDED_ALIAS = 1 shl 8

    val REGISTER_CODE_TO_NAME: Map<Int, String> =
        mapOf(0 to "casual", 1 to "slang", 2 to "idiom", 3 to "internet", 4 to "polite")

    private val WHITESPACE_RUN_REGEX = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS)

    private val LAUGHTER_TOKEN_PATTERN =
        Pattern.compile(
            "^(?:" +
                "(?:ha){2,}h?|" +
                "(?:he){2,}h?|" +
                "lol|lmao|mdr|" +
                "(?:ja){2,}j?|" +
                "k{3,}|w{3,}|" +
                "\u314b{2,}|\u314e{2,}|" +
                "5{3,}|" +
                "(?:\u0445\u0430){2,}\u0445?|" +
                "\u05d7{3,}|" +
                "\u0647{3,}" +
                ")[,\\.\\s!\uff01]*",
            Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.UNICODE_CHARACTER_CLASS,
        )

    private val ELONGATION_PATTERN =
        Pattern.compile("([^\\W\\d_])\\1{2,}", Pattern.UNICODE_CHARACTER_CLASS)

    internal val TOKEN_SPAN_PATTERN: Pattern =
        Pattern.compile(
            "[^\\s,.;:!?¿¡()\\[\\]{}\"'«»“”‘’—–…\u061f\uff1f\uff01]+",
            Pattern.UNICODE_CHARACTER_CLASS,
        )

    private const val QUESTION_MARKS = "?؟？"
    private const val EXCLAMATION_MARKS = "!！"
    private const val TRAILING_PUNCT_CHARS = "?؟？!！.…"

    fun localeLower(text: String, lang: String = ""): String {
        val baseLang = baseLangCode(lang)
        val adjusted =
            if (baseLang == "tr" || baseLang == "az") {
                text.replace("İ", "i").replace("I", "ı")
            } else {
                text
            }
        return adjusted.lowercase(Locale.ROOT)
    }

    fun localeUpperFirst(text: String, lang: String = ""): String {
        if (text.isEmpty()) return text
        var idx = 0
        while (idx < text.length && (text[idx] == '¿' || text[idx] == '¡')) {
            idx++
        }
        if (idx >= text.length) return text
        val cp = text.codePointAt(idx)
        val charCount = Character.charCount(cp)
        val first = text.substring(idx, idx + charCount)
        val baseLang = baseLangCode(lang)
        val upper =
            when {
                (baseLang == "tr" || baseLang == "az") && first == "i" -> "İ"
                (baseLang == "tr" || baseLang == "az") && first == "ı" -> "I"
                else -> first.uppercase(Locale.ROOT)
            }
        return text.substring(0, idx) + upper + text.substring(idx + charCount)
    }

    fun foldScript(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == 0x0640 -> Unit // Arabic tatweel
                cp == 0x0623 || cp == 0x0625 || cp == 0x0622 -> sb.append('\u0627') // أ/إ/آ -> ا
                cp == 0x0649 -> sb.append('\u064a') // ى -> ي
                cp == 0x03C2 -> sb.append('\u03c3') // ς -> σ
                cp in 0x064B..0x065F || cp == 0x0670 -> Unit // Arabic tashkeel
                cp in 0x0591..0x05C7 -> Unit // Hebrew niqqud
                else -> sb.appendCodePoint(cp)
            }
        }
        return WHITESPACE_RUN_REGEX.matcher(sb.toString()).replaceAll(" ").trim()
    }

    fun foldAccents(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        var i = 0
        while (i < decomposed.length) {
            val cp = decomposed.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) {
                sb.appendCodePoint(cp)
            }
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    fun elongationCandidates(text: String): List<String> {
        val candidates = ArrayList<String>(3)
        candidates.add(text)
        val matcher = ELONGATION_PATTERN.matcher(text)
        if (matcher.find()) {
            val two = replaceElongation(text, repeatCount = 2)
            if (two !in candidates) candidates.add(two)
            val one = replaceElongation(text, repeatCount = 1)
            if (one !in candidates) candidates.add(one)
        }
        return candidates
    }

    fun fnv1a64(data: ByteArray): ULong {
        var h = FNV1A_64_OFFSET
        for (b in data) {
            h = h xor (b.toULong() and 0xFFuL)
            h *= FNV1A_64_PRIME
        }
        return h
    }

    fun fnv1a64Str(text: String): ULong = fnv1a64(text.toByteArray(Charsets.UTF_8))

    fun fnv1a64Hex(hash: ULong): String = "0x${hash.toString(16).padStart(16, '0')}"

    fun normalizeForLookup(text: String, lang: String = ""): NormalizedEnvelope {
        val (leadingWs, bodyAll, trailingWs) = trimOuterWhitespace(text)
        val (afterEmoji, trailingEmoji) = peelTrailingEmoji(bodyAll)
        val (leadingLaughter, afterLaughter) = peelLeadingLaughter(afterEmoji)
        val (leadingPunct, coreRaw, trailingPunct, polarity) =
            peelPunctuationPolarity(afterLaughter)
        val wasCapitalized = detectCapitalization(coreRaw)
        val coreNorm = normalizeCore(coreRaw, lang)
        return NormalizedEnvelope(
            original = text,
            leadingWs = leadingWs,
            trailingWs = trailingWs,
            leadingLaughter = leadingLaughter,
            leadingPunct = leadingPunct,
            coreRaw = coreRaw,
            coreNorm = coreNorm,
            trailingPunct = trailingPunct,
            trailingEmoji = trailingEmoji,
            polarity = polarity,
            wasCapitalized = wasCapitalized,
        )
    }

    fun reattachEnvelope(
        env: NormalizedEnvelope,
        replacement: String,
        targetLang: String = "",
        keepLeadingPunct: Boolean? = null,
    ): String {
        var out = replacement
        if (env.wasCapitalized && out.isNotEmpty()) {
            out = localeUpperFirst(out, targetLang)
        }
        val keepLead = keepLeadingPunct ?: (baseLangCode(targetLang) == "es")
        val leadP = if (keepLead && !out.startsWith(env.leadingPunct)) env.leadingPunct else ""
        val trailP = resolveTrailingPunct(env.trailingPunct, out)
        return buildString(
            env.leadingWs.length +
                env.leadingLaughter.length +
                leadP.length +
                out.length +
                trailP.length +
                env.trailingEmoji.length +
                env.trailingWs.length
        ) {
            append(env.leadingWs)
            append(env.leadingLaughter)
            append(leadP)
            append(out)
            append(trailP)
            append(env.trailingEmoji)
            append(env.trailingWs)
        }
    }

    internal fun normalizeCore(coreRaw: String, lang: String): String {
        val nfkc = Normalizer.normalize(coreRaw, Normalizer.Form.NFKC)
        val quotes = unifyQuotes(nfkc)
        return foldScript(localeLower(quotes, lang))
    }

    internal fun trimOuterWhitespace(text: String): Triple<String, String, String> {
        var lEnd = 0
        while (lEnd < text.length) {
            val cp = text.codePointAt(lEnd)
            if (!isPythonSpace(cp)) break
            lEnd += Character.charCount(cp)
        }
        var rStart = text.length
        while (rStart > lEnd) {
            val cp = text.codePointBefore(rStart)
            if (!isPythonSpace(cp)) break
            rStart -= Character.charCount(cp)
        }
        return Triple(text.substring(0, lEnd), text.substring(lEnd, rStart), text.substring(rStart))
    }

    internal fun peelTrailingEmoji(text: String): Pair<String, String> {
        var idx = text.length
        var foundEmoji = false
        while (idx > 0) {
            val endCluster = idx
            var j = idx
            while (j > 0) {
                val cp = text.codePointBefore(j)
                if (!isEmojiModifierOrJoiner(cp)) break
                j -= Character.charCount(cp)
            }
            if (j == 0) break
            val cp = text.codePointBefore(j)
            val cpChars = Character.charCount(cp)
            val isKeycap =
                j < idx && text.substring(j, idx).contains('\u20E3') && cp in KEYCAP_BASES
            if (!isEmojiBaseCodepoint(cp) && !isKeycap) break
            j -= cpChars
            if (cp in 0x1F1E6..0x1F1FF && j > 0) {
                val prev = text.codePointBefore(j)
                if (prev in 0x1F1E6..0x1F1FF) {
                    j -= Character.charCount(prev)
                }
            }
            j = walkBackZwjChain(text, j)
            if (j < endCluster) {
                foundEmoji = true
                idx = j
            } else {
                break
            }
        }
        if (!foundEmoji) return text to ""
        val body = text.substring(0, idx)
        if (body.isBlankOrPythonSpace()) return text to ""
        var wsStart = idx
        while (wsStart > 0) {
            val cp = text.codePointBefore(wsStart)
            if (!isPythonSpace(cp)) break
            wsStart -= Character.charCount(cp)
        }
        return text.substring(0, wsStart) to text.substring(wsStart)
    }

    internal fun peelPunctuationPolarity(text: String): PunctEnvelope {
        val leading = StringBuilder()
        var start = 0
        var invPolarity = "neutral"
        while (start < text.length && (text[start] == '¿' || text[start] == '¡')) {
            val ch = text[start++]
            leading.append(ch)
            if (invPolarity == "neutral") {
                invPolarity = if (ch == '¿') "question" else "exclamation"
            }
        }
        var trailStart = text.length
        while (trailStart > start && text[trailStart - 1] in TRAILING_PUNCT_CHARS) {
            trailStart--
        }
        val core = text.substring(start, trailStart)
        val trailing = text.substring(trailStart)
        val polarity =
            when {
                trailing.any { it in QUESTION_MARKS } -> "question"
                trailing.any { it in EXCLAMATION_MARKS } -> "exclamation"
                "..." in trailing || "…" in trailing -> "ellipsis"
                else -> invPolarity
            }
        return PunctEnvelope(leading.toString(), core, trailing, polarity)
    }

    internal fun detectCapitalization(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isLetter(cp)) {
                val isLower = Character.isLowerCase(cp)
                val isUpper = Character.isUpperCase(cp)
                return if (!isLower && !isUpper) false else isUpper
            }
        }
        return false
    }

    private fun peelLeadingLaughter(text: String): Pair<String, String> {
        val peeled = StringBuilder()
        var cur = text
        while (true) {
            val matcher = LAUGHTER_TOKEN_PATTERN.matcher(cur)
            if (!matcher.find() || matcher.start() != 0) break
            val end = matcher.end()
            val remainder = cur.substring(end)
            if (remainder.isBlankOrPythonSpace()) break
            val matchedStr = matcher.group(0)
            if (!hasLaughterSeparator(matchedStr)) break
            peeled.append(matchedStr)
            cur = remainder
        }
        return peeled.toString() to cur
    }

    private fun hasLaughterSeparator(matched: String): Boolean {
        var i = 0
        while (i < matched.length) {
            val cp = matched.codePointAt(i)
            if (
                cp == ','.code ||
                    cp == '.'.code ||
                    cp == '!'.code ||
                    cp == 0xFF01 ||
                    isPythonSpace(cp)
            ) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    private fun resolveTrailingPunct(rawTrailing: String, out: String): String {
        if (rawTrailing.isEmpty()) return ""
        if (out.endsWith(rawTrailing)) return ""
        if (rawTrailing.length == 1 && out.isNotEmpty()) {
            val lastOut = out[out.length - 1]
            val onlyTrail = rawTrailing[0]
            if (lastOut in QUESTION_MARKS && onlyTrail in QUESTION_MARKS) return ""
            if (lastOut in EXCLAMATION_MARKS && onlyTrail in EXCLAMATION_MARKS) return ""
        }
        return rawTrailing
    }

    private fun replaceElongation(text: String, repeatCount: Int): String {
        val matcher = ELONGATION_PATTERN.matcher(text)
        val sb = StringBuffer(text.length)
        while (matcher.find()) {
            val ch = matcher.group(1)
            matcher.appendReplacement(
                sb,
                java.util.regex.Matcher.quoteReplacement(ch.repeat(repeatCount)),
            )
        }
        matcher.appendTail(sb)
        return sb.toString()
    }

    private fun unifyQuotes(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '\u2019',
                '\u2018',
                '\u201B',
                '\u02BC' -> sb.append('\'')
                '\u201C',
                '\u201D' -> sb.append('"')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun walkBackZwjChain(text: String, initialJ: Int): Int {
        var j = initialJ
        while (j > 0 && text[j - 1] == '\u200D') {
            var k = j - 1
            while (k > 0) {
                val cp = text.codePointBefore(k)
                if (!isEmojiModifierOrJoiner(cp)) break
                k -= Character.charCount(cp)
            }
            if (k == 0) break
            val prevCp = text.codePointBefore(k)
            if (!isEmojiBaseCodepoint(prevCp)) break
            j = k - Character.charCount(prevCp)
        }
        return j
    }

    private fun isEmojiBaseCodepoint(cp: Int): Boolean =
        cp in 0x1F300..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0x2300..0x23FF ||
            cp in 0x1F1E6..0x1F1FF ||
            cp in 0x2B00..0x2BFF ||
            cp in EXTRA_EMOJI_BASES

    private fun isEmojiModifierOrJoiner(cp: Int): Boolean =
        cp == 0x200D ||
            cp == 0xFE0E ||
            cp == 0xFE0F ||
            cp == 0x20E3 ||
            cp in 0x1F3FB..0x1F3FF ||
            cp in 0xE0020..0xE007F

    private fun isPythonSpace(cp: Int): Boolean =
        Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    private fun String.isBlankOrPythonSpace(): Boolean {
        var i = 0
        while (i < length) {
            val cp = codePointAt(i)
            if (!isPythonSpace(cp)) return false
            i += Character.charCount(cp)
        }
        return true
    }

    private fun baseLangCode(lang: String): String =
        lang.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)

    private val KEYCAP_BASES =
        setOf(
            '0'.code,
            '1'.code,
            '2'.code,
            '3'.code,
            '4'.code,
            '5'.code,
            '6'.code,
            '7'.code,
            '8'.code,
            '9'.code,
            '#'.code,
            '*'.code,
        )
    private val EXTRA_EMOJI_BASES =
        setOf(
            0x203C,
            0x2049,
            0x2122,
            0x2139,
            0x24C2,
            0x2934,
            0x2935,
            0x3030,
            0x303D,
            0x3297,
            0x3299,
        )
}

internal data class PunctEnvelope(
    val leadingPunct: String,
    val core: String,
    val trailingPunct: String,
    val polarity: String,
)

/** Output of Stages 1–3 of the 6-stage deterministic slang normalizer. */
data class NormalizedEnvelope(
    val original: String,
    val leadingWs: String,
    val trailingWs: String,
    val leadingLaughter: String,
    val leadingPunct: String,
    val coreRaw: String,
    val coreNorm: String,
    val trailingPunct: String,
    val trailingEmoji: String,
    val polarity: String,
    val wasCapitalized: Boolean,
)
