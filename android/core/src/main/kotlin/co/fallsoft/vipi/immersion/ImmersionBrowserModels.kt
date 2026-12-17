package co.fallsoft.vipi.immersion

import java.net.URI
import java.text.Normalizer
import java.util.Locale

/**
 * User-facing 3-state mode for Vipi's Hybrid In-App Immersion Browser:
 * - [OFF]: original live webpage, zero DOM mutations.
 * - [SHALLOW]: live webpage with safe in-place word-level immersion (`inplace-text` + CSS Highlight
 *   API, skipping buttons and navigation chrome).
 * - [READER]: Deep full-article immersion rendered inside a native Compose Reader View (`0` CLS)
 *   extracted from the page DOM, falling back gracefully to [SHALLOW] if the page is not
 *   readerable.
 */
enum class BrowserImmersionMode(val wireValue: String) {
    OFF("off"),
    SHALLOW("shallow"),
    READER("reader");

    /**
     * Live WebView DOM policy: Deep immersion NEVER mutates the live WebView DOM. Only [OFF] or
     * [SHALLOW] may ever be sent to `vipi-immersion-dom.js`.
     */
    fun toLiveDomMode(): BrowserLiveDomMode =
        when (this) {
            OFF -> BrowserLiveDomMode.OFF
            SHALLOW -> BrowserLiveDomMode.SHALLOW
            READER -> BrowserLiveDomMode.SHALLOW
        }

    fun next(): BrowserImmersionMode =
        when (this) {
            SHALLOW -> READER
            READER -> OFF
            OFF -> SHALLOW
        }

    companion object {
        fun fromWire(value: String?): BrowserImmersionMode =
            when (value?.lowercase(Locale.ROOT)) {
                "shallow" -> SHALLOW
                "reader",
                "deep" -> READER
                else -> OFF
            }
    }
}

/**
 * Constrained wire mode permitted inside the live WebView DOM script (`vipi-immersion-dom.js`).
 * Making Deep unrepresentable here guarantees live DOM layout-shift regressions cannot recur.
 */
enum class BrowserLiveDomMode(val wireValue: String) {
    OFF("off"),
    SHALLOW("shallow");

    companion object {
        fun fromWire(value: String?): BrowserLiveDomMode =
            when (value?.lowercase(Locale.ROOT)) {
                "shallow" -> SHALLOW
                else -> OFF
            }
    }
}

data class BrowserSegment(val id: String, val text: String, val kind: String = "textNode")

data class BrowserHighlightSpan(val start: Int, val end: Int)

data class BrowserTranslatedSegment(
    val id: String,
    val originalText: String,
    val immersedText: String,
    val highlights: List<BrowserHighlightSpan> = emptyList(),
)

data class BrowserPaletteColors(
    val practiceFillHex: String,
    val practiceInkHex: String,
    val highlightBorderHex: String,
)

enum class ReaderParagraphKind(val wireValue: String) {
    HEADING("heading"),
    PARAGRAPH("paragraph"),
    QUOTE("quote"),
    LIST_ITEM("listItem");

    companion object {
        fun fromWire(value: String?): ReaderParagraphKind =
            when (value) {
                "heading" -> HEADING
                "quote" -> QUOTE
                "listItem" -> LIST_ITEM
                else -> PARAGRAPH
            }
    }
}

data class ReaderParagraph(
    val id: String,
    val kind: ReaderParagraphKind,
    val text: String,
)

data class ReaderArticle(
    val title: String,
    val byline: String,
    val siteName: String,
    val url: String,
    val isReaderable: Boolean,
    val paragraphs: List<ReaderParagraph>,
) {
    val canDisplayReader: Boolean
        get() = isReaderable && paragraphs.any { it.text.isNotBlank() }
}

enum class ReaderParagraphStatus {
    PENDING,
    TRANSLATED,
    FAILED,
}

data class TranslatedReaderParagraph(
    val paragraph: ReaderParagraph,
    val translatedText: String? = null,
    val status: ReaderParagraphStatus = ReaderParagraphStatus.PENDING,
) {
    fun displayText(revealed: Boolean): String =
        if (revealed || translatedText.isNullOrBlank()) paragraph.text else translatedText

    val hasTranslation: Boolean
        get() = !translatedText.isNullOrBlank() && translatedText != paragraph.text
}

sealed interface ReaderExtractionOutcome {
    data class ShowReader(val article: ReaderArticle) : ReaderExtractionOutcome

    data class FallbackToShallow(val showNotice: Boolean) : ReaderExtractionOutcome
}

/** Pure JVM policy helpers for Reader View extraction fallback and visible speech selection. */
object ImmersionBrowserReaderPolicy {
    fun resolveExtraction(
        article: ReaderArticle,
        requestedByUser: Boolean,
    ): ReaderExtractionOutcome =
        if (article.canDisplayReader) {
            ReaderExtractionOutcome.ShowReader(article)
        } else {
            ReaderExtractionOutcome.FallbackToShallow(showNotice = requestedByUser)
        }

    /**
     * Builds the active/visible Reader speech payload starting from [startParagraphIndex],
     * optionally prefixed with the article title when scrolled to the top.
     */
    fun collectSpeechText(
        title: String,
        translatedTitle: String?,
        paragraphs: List<TranslatedReaderParagraph>,
        startParagraphIndex: Int,
        includeTitle: Boolean,
        revealed: Boolean,
        maxChars: Int = 1500,
    ): String {
        if (maxChars <= 0) return ""
        val parts = mutableListOf<String>()
        if (includeTitle) {
            val activeTitle = (if (revealed) title else (translatedTitle ?: title)).trim()
            if (activeTitle.isNotEmpty()) parts += activeTitle
        }
        val safeStart = startParagraphIndex.coerceAtLeast(0)
        if (safeStart < paragraphs.size) {
            for (index in safeStart until paragraphs.size) {
                val text = paragraphs[index].displayText(revealed).trim()
                if (text.isNotEmpty()) parts += text
            }
        }
        if (parts.isEmpty()) return ""

        val out = StringBuilder()
        for (part in parts) {
            if (out.isEmpty()) {
                if (part.length <= maxChars) {
                    out.append(part)
                } else {
                    out.append(truncateAtWordBoundary(part, maxChars))
                    break
                }
            } else {
                val separator = "\n\n"
                if (out.length + separator.length + part.length > maxChars) break
                out.append(separator).append(part)
            }
        }
        return out.toString().trim()
    }

    private fun truncateAtWordBoundary(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val slice = text.substring(0, maxChars)
        val lastSpace = slice.lastIndexOf(' ')
        return if (lastSpace > maxChars / 2) slice.substring(0, lastSpace).trimEnd()
        else slice.trimEnd()
    }
}

/**
 * Validates web URLs before opening inside the immersion browser, launching external browser
 * handoff, or dispatching WebView bridge events.
 * - [isAllowedHttpsUrl]: strict public `https://` allowlist for in-app WebView (matching
 *   `usesCleartextTraffic="false"` and mixed-content blocking).
 * - [isAllowedExternalWebUrl]: public `https://` and `http://` allowlist for external browser
 *   escape (`CustomTabsIntent` / `ACTION_VIEW`), always blocking `javascript:`, `file:`,
 *   `content:`, `data:`, `blob:`, `intent:`, credentials, custom ports, and local/private hosts.
 */
object ImmersionBrowserUrlPolicy {
    private val blockedHostSuffixes =
        listOf(
            ".localhost",
            ".local",
            ".localdomain",
            ".internal",
            ".corp",
            ".home",
            ".lan",
            ".test",
            ".onion",
            ".arpa",
        )

    private val numericLabelRegex = Regex("""^(?:0[xX][0-9a-fA-F]+|[0-9]+)$""")
    private val canonicalDecimalOctetRegex = Regex("""^(?:0|[1-9][0-9]{0,2})$""")
    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun isAllowedHttpsUrl(rawUrl: String): Boolean = isAllowedUrl(rawUrl, allowHttp = false)

    fun isAllowedExternalWebUrl(rawUrl: String): Boolean = isAllowedUrl(rawUrl, allowHttp = true)

    private fun isAllowedUrl(rawUrl: String, allowHttp: Boolean): Boolean {
        if (rawUrl.isBlank() || rawUrl.toByteArray(Charsets.UTF_8).size > 2048) return false
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val allowedPort =
            when {
                scheme == "https" -> 443
                allowHttp && scheme == "http" -> 80
                else -> return false
            }
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != allowedPort) return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (
            host.isEmpty() ||
                host.startsWith('[') ||
                host.contains(':') ||
                !host.contains('.') ||
                host.endsWith('.')
        ) {
            return false
        }
        if (blockedHostSuffixes.any { host.endsWith(it) } || host == "localhost") return false
        val labels = host.split('.')
        if (labels.any { it.isEmpty() }) return false
        val numericHostOrTld =
            labels.all { numericLabelRegex.matches(it) } || numericLabelRegex.matches(labels.last())
        if (numericHostOrTld) {
            // Reject non-canonical IPv4 literals (short forms like 127.1 / 192.168.1, octal
            // 0177.0.0.1, hex 0x7f.0.0.1, integer 2130706433) and require canonical 4-octet
            // decimal.
            if (labels.size != 4 || labels.any { !canonicalDecimalOctetRegex.matches(it) }) {
                return false
            }
        }
        val ipMatch = ipv4Regex.matchEntire(host)
        if (ipMatch != null) {
            val octets = ipMatch.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return false
            val (a, b, c, _) = octets
            val blockedIp =
                a == 0 ||
                    a == 10 ||
                    a == 127 ||
                    a >= 224 ||
                    (a == 100 && b in 64..127) ||
                    (a == 169 && b == 254) ||
                    (a == 172 && b in 16..31) ||
                    (a == 192 && (b == 0 || b == 168 || (b == 88 && c == 99))) ||
                    (a == 198 && (b in 18..19 || (b == 51 && c == 100))) ||
                    (a == 203 && b == 0 && c == 113)
            if (blockedIp) return false
        }
        return true
    }

    fun originFor(rawUrl: String): String? {
        if (!isAllowedHttpsUrl(rawUrl)) return null
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        return "https://$host"
    }

    fun displayHost(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return ""
        return uri.host.orEmpty().removePrefix("www.")
    }
}

/**
 * Pure JVM token selector for browser Shallow mode. Picks candidate words excluding URLs, handles,
 * hashtags, code ticks, and numeric literals so webpage code/prices/URLs are never corrupted.
 */
object ImmersionBrowserWordSelector {
    data class Token(val start: Int, val end: Int, val text: String, val normalizedKey: String)

    private val protectedLiterals =
        Regex(
            "```[\\s\\S]*?(?:```|$)|`[^`\\r\\n]*(?:`|$)|(?i:https?://|www\\.)[^\\s<>]+|" +
                "[\\p{L}\\p{N}\\p{M}_.+%-]+@[\\p{L}\\p{N}\\p{M}_.-]+\\.[\\p{L}\\p{M}]{2,}|" +
                "[@#][\\p{L}\\p{N}_]+|\\S*\\p{N}\\S*"
        )
    private val wordRegex = Regex("""[\p{L}\p{M}]+(?:['’\-][\p{L}\p{M}]+)*""")

    fun normalize(word: String, language: String): String =
        Normalizer.normalize(word, Normalizer.Form.NFC).lowercase(Locale.forLanguageTag(language))

    fun tokens(text: String, language: String): List<Token> {
        val blocked = protectedLiterals.findAll(text).map { it.range }.toList()
        val result = mutableListOf<Token>()
        for (match in wordRegex.findAll(text)) {
            val start = match.range.first
            val end = match.range.last + 1
            if (blocked.any { start <= it.last && end > it.first }) continue
            val word = match.value
            if (word.length < 2) continue
            result += Token(start, end, word, normalize(word, language))
        }
        return result
    }

    fun composeShallow(
        original: String,
        tokens: List<Token>,
        translationsByKey: Map<String, String>,
    ): Pair<String, List<BrowserHighlightSpan>> {
        if (tokens.isEmpty() || translationsByKey.isEmpty()) return original to emptyList()
        val out = StringBuilder(original.length)
        val spans = mutableListOf<BrowserHighlightSpan>()
        var cursor = 0
        for (tok in tokens) {
            val replacement = translationsByKey[tok.normalizedKey] ?: continue
            if (tok.start < cursor) continue
            out.append(original, cursor, tok.start)
            val spanStart = out.length
            out.append(replacement)
            spans += BrowserHighlightSpan(spanStart, out.length)
            cursor = tok.end
        }
        if (spans.isEmpty()) return original to emptyList()
        out.append(original, cursor, original.length)
        return out.toString() to spans
    }
}

/**
 * Zero-dependency JSON payload serializer shared by Android WebView & JVM unit tests. Live WebView
 * messages accept [BrowserLiveDomMode] exclusively so Deep mode is never dispatched into live DOM.
 */
object ImmersionBrowserJson {
    fun escapeString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003c")
                '>' -> sb.append("\\u003e")
                '&' -> sb.append("\\u0026")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(Locale.ROOT, ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun buildConfigObject(
        mode: BrowserLiveDomMode,
        sourceLanguage: String,
        targetLanguage: String,
        palette: BrowserPaletteColors,
    ): String = buildString {
        append('{')
        append("\"mode\":").append(escapeString(mode.wireValue)).append(',')
        append("\"sourceLanguage\":").append(escapeString(sourceLanguage)).append(',')
        append("\"targetLanguage\":").append(escapeString(targetLanguage)).append(',')
        append("\"mutationStrategy\":\"inplace-text\",")
        append("\"skipButtons\":true,")
        append("\"skipNavChrome\":true,")
        append("\"palette\":{")
        append("\"practiceFill\":").append(escapeString(palette.practiceFillHex)).append(',')
        append("\"practiceInk\":").append(escapeString(palette.practiceInkHex)).append(',')
        append("\"highlightBorder\":").append(escapeString(palette.highlightBorderHex))
        append("}}")
    }

    fun buildSetModeMessage(
        mode: BrowserLiveDomMode,
        sourceLanguage: String,
        targetLanguage: String,
        palette: BrowserPaletteColors,
    ): String =
        "{\"type\":\"setMode\",\"mode\":${escapeString(mode.wireValue)}," +
            "\"config\":${buildConfigObject(mode, sourceLanguage, targetLanguage, palette)}}"

    fun buildTranslationsMessage(
        batchId: String,
        mode: BrowserLiveDomMode,
        results: List<BrowserTranslatedSegment>,
    ): String = buildString {
        append("{\"type\":\"translations\",")
        append("\"batchId\":").append(escapeString(batchId)).append(',')
        append("\"mode\":").append(escapeString(mode.wireValue)).append(',')
        append("\"results\":[")
        results.forEachIndexed { idx, item ->
            if (idx > 0) append(',')
            append('{')
            append("\"id\":").append(escapeString(item.id)).append(',')
            append("\"originalText\":").append(escapeString(item.originalText)).append(',')
            append("\"immersedText\":").append(escapeString(item.immersedText)).append(',')
            append("\"highlights\":[")
            item.highlights.forEachIndexed { sIdx, span ->
                if (sIdx > 0) append(',')
                append("{\"start\":${span.start},\"end\":${span.end}}")
            }
            append("]}")
        }
        append("]}")
    }

    fun buildSpeechRequestMessage(requestId: String): String =
        "{\"type\":\"requestSpeechText\",\"requestId\":${escapeString(requestId)}}"

    fun buildExtractReaderMessage(requestId: String): String =
        "{\"type\":\"extractReader\",\"requestId\":${escapeString(requestId)}}"

    fun buildDestroyMessage(): String = "{\"type\":\"destroy\"}"
}
