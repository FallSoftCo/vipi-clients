package co.fallsoft.vipi.immersion

/**
 * Pure JVM Arabic orthography normalizer and tokenizer for Vipi offline grammar analysis. Zero
 * Android or third-party dependencies.
 */
object ArabicGrammarNormalizer {
    private val harakatRegex = Regex("[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]")
    private val shortVowelOnlyRegex =
        Regex("[\u0610-\u061A\u064B-\u0650\u0652-\u065F\u0670\u06D6-\u06ED\u0640#]")
    private val arabicTokenRegex =
        Regex("[\u0621-\u064A\u0671][\u0621-\u064A\u0671\u064B-\u065F\u0670\u0640]*")
    private val protectedRegex =
        Regex(
            """https?://\S+|www\.\S+|[\w.+-]+@[\w-]+\.[\w.-]+|`[^`]+`|@[A-Za-z0-9_.\-]+|#[A-Za-z0-9_]+"""
        )
    private val elongatedRegex = Regex("([\u0621-\u064A])\\1{2,}")

    private const val TATWEEL = '\u0640'
    const val FATHA = '\u064E'
    const val DAMMA = '\u064F'
    const val KASRA = '\u0650'
    const val SHADDA = '\u0651'
    const val SUKUN = '\u0652'
    const val FATHATAN = '\u064B'
    const val DAMMATAN = '\u064C'
    const val KASRATAN = '\u064D'

    private val tanweenSet = setOf(FATHATAN, DAMMATAN, KASRATAN)
    private const val PUNCT_CHARS = ".,!?;:،؛؟\"'()[]{}«»…-–—/"

    fun foldChar(ch: Char): Char =
        when (ch) {
            'أ',
            'إ',
            'آ',
            'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            'ؤ' -> 'و'
            'ئ' -> 'ي'
            else -> ch
        }

    fun stripAll(s: String): String =
        harakatRegex.replace(s, "").replace("\u0640", "").replace('ٱ', 'ا').replace("#", "")

    fun normAr(s: String): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder(s.length)
        for (ch in stripAll(s)) sb.append(foldChar(ch))
        return sb.toString().trim()
    }

    fun skelAr(s: String): String = shortVowelOnlyRegex.replace(s, "").replace('ٱ', 'ا').trim()

    fun isHarakat(ch: Char): Boolean {
        val code = ch.code
        return code in 0x0610..0x061A ||
            code in 0x064B..0x065F ||
            code == 0x0670 ||
            code in 0x06D6..0x06ED
    }

    private fun extractTrailingTanween(word: String): String {
        val clean = word.replace("\u0640", "")
        if (clean.isEmpty()) return ""
        if (clean.last() in tanweenSet) return clean.last().toString()
        if (clean.length >= 2 && clean.last() == 'ا' && clean[clean.length - 2] in tanweenSet) {
            return clean[clean.length - 2].toString()
        }
        return ""
    }

    fun tokenize(text: String): List<TokenSpan> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<TokenSpan>()
        val protRanges =
            protectedRegex.findAll(text).map { it.range.first to (it.range.last + 1) }.toList()
        var protIdx = 0
        var pos = 0

        while (pos < text.length) {
            if (protIdx < protRanges.size && pos == protRanges[protIdx].first) {
                val (s, e) = protRanges[protIdx]
                spans += emitSpan("protected", text.substring(s, e), s)
                pos = e
                protIdx++
                continue
            }
            val limit = if (protIdx < protRanges.size) protRanges[protIdx].first else text.length
            val seg = text.substring(pos, limit)
            val m = arabicTokenRegex.find(seg)
            if (m == null) {
                emitNonArabic(seg, pos, spans)
                pos = limit
                continue
            }
            if (m.range.first > 0) emitNonArabic(seg.substring(0, m.range.first), pos, spans)
            spans += emitSpan("arabic", m.value, pos + m.range.first)
            pos += m.range.last + 1
        }
        return spans
    }

    private fun emitSpan(kind: String, raw: String, startUtf16: Int): TokenSpan {
        val endUtf16 = startUtf16 + raw.length
        if (kind != "arabic") {
            return TokenSpan(kind = kind, raw = raw, startUtf16 = startUtf16, endUtf16 = endUtf16)
        }
        val notes = mutableListOf<String>()
        val noTatweel = raw.replace(TATWEEL.toString(), "")
        if (noTatweel != raw) notes += "Kashida stretching removed."
        val hasDiac = harakatRegex.containsMatchIn(noTatweel)
        val trailingTan = extractTrailingTanween(noTatweel)
        val unfolded = harakatRegex.replace(noTatweel, "").replace('ٱ', 'ا')
        val collapsed = elongatedRegex.replace(unfolded, "$1")
        if (collapsed != unfolded) notes += "Elongation collapsed (“$unfolded” → “$collapsed”)."
        return TokenSpan(
            kind = "arabic",
            raw = raw,
            startUtf16 = startUtf16,
            endUtf16 = endUtf16,
            cleanUnfolded = collapsed,
            norm = normAr(collapsed),
            hasDiacritics = hasDiac,
            userDiacSkeleton = if (hasDiac) noTatweel else "",
            trailingTanween = trailingTan,
            chatNotes = notes,
        )
    }

    private fun emitNonArabic(seg: String, basePos: Int, out: MutableList<TokenSpan>) {
        var bufKind: String? = null
        var bufStart = basePos
        val buf = StringBuilder()
        for (idx in seg.indices) {
            val ch = seg[idx]
            val k =
                when {
                    ch.isWhitespace() -> "space"
                    ch in PUNCT_CHARS -> "punct"
                    else -> "other"
                }
            if (bufKind != null && k != bufKind) {
                out += emitSpan(bufKind, buf.toString(), bufStart)
                buf.setLength(0)
                bufStart = basePos + idx
            }
            bufKind = k
            buf.append(ch)
        }
        if (bufKind != null && buf.isNotEmpty()) out += emitSpan(bufKind, buf.toString(), bufStart)
    }
}
