package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.UUID
import kotlin.math.max

/**
 * Pure cross-platform policy, E2EE wire payload codec, and calm word-diff engine for Wave 2 Opt-In
 * Gentle Friend Recasts (`$0` server cost, strictly E2EE, zero `100/24h` quota cost).
 *
 * Mirrored 1:1 with Swift `VipiCore.GentleRecastCore` and verified against canonical golden vectors
 * in `qa/protocol/gentle-recast-v1.json`.
 */
object GentleRecastCore {
    const val CURRENT_VERSION: Int = 1
    const val MAX_SUGGESTED_BYTES: Int = 600
    const val MAX_NOTE_CHARS: Int = 140
    const val CONSUMES_IMMERSION_QUOTA: Boolean = false

    enum class DiffKind(val wire: String) {
        EQUAL("equal"),
        REMOVED("removed"),
        SUGGESTED("suggested"),
    }

    data class DiffSpan(val kind: DiffKind, val text: String)

    data class Payload(
        val version: Int = CURRENT_VERSION,
        val targetMessageId: String,
        val suggestedText: String,
        val note: String? = null,
        val language: String? = null,
    ) {
        companion object {
            fun create(
                version: Int = CURRENT_VERSION,
                targetMessageId: String,
                suggestedText: String,
                note: String? = null,
                language: String? = null,
            ): Payload? {
                if (version != CURRENT_VERSION) return null
                val cleanId = canonicalUuid(targetMessageId) ?: return null
                val cleanSuggested = sanitizeText(suggestedText)
                if (
                    cleanSuggested.isEmpty() ||
                        cleanSuggested.toByteArray(Charsets.UTF_8).size > MAX_SUGGESTED_BYTES
                ) {
                    return null
                }
                val cleanNote =
                    note?.let(::sanitizeText)?.takeIf { it.isNotEmpty() }?.take(MAX_NOTE_CHARS)
                val cleanLang = normalizeLanguageCode(language)
                return Payload(
                    version = version,
                    targetMessageId = cleanId,
                    suggestedText = cleanSuggested,
                    note = cleanNote,
                    language = cleanLang,
                )
            }
        }
    }

    /** Strict E2EE trust + explicit peer opt-in gate for offering or displaying a gentle recast. */
    fun canOfferGentleRecast(
        isPeerTrustedLive: Boolean,
        peerBlocked: Boolean,
        peerIdentityChanged: Boolean,
        isMessageRequest: Boolean,
        peerAllowGentleRecasts: Boolean,
        targetMessageOutgoing: Boolean,
        originalText: String,
        suggestedText: String,
    ): Boolean {
        if (
            !isPeerTrustedLive ||
                peerBlocked ||
                peerIdentityChanged ||
                isMessageRequest ||
                !peerAllowGentleRecasts ||
                targetMessageOutgoing
        ) {
            return false
        }
        val orig = sanitizeText(originalText)
        val sugg = sanitizeText(suggestedText)
        if (
            orig.isEmpty() ||
                sugg.isEmpty() ||
                orig.toByteArray(Charsets.UTF_8).size > MAX_SUGGESTED_BYTES ||
                sugg.toByteArray(Charsets.UTF_8).size > MAX_SUGGESTED_BYTES
        ) {
            return false
        }
        val nOrig = Normalizer.normalize(orig, Normalizer.Form.NFC)
        val nSugg = Normalizer.normalize(sugg, Normalizer.Form.NFC)
        return !nOrig.equals(nSugg, ignoreCase = true)
    }

    /** Deterministic LCS word-level diff producing calm `equal` / `removed` / `suggested` spans. */
    fun computeDiffSpans(original: String, suggested: String): List<DiffSpan> {
        val a = splitTokens(original)
        val b = splitTokens(suggested)
        val n = a.size
        val m = b.size
        if (n == 0) return b.map { DiffSpan(DiffKind.SUGGESTED, it) }
        if (m == 0) return a.map { DiffSpan(DiffKind.REMOVED, it) }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] =
                    if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else max(dp[i + 1][j], dp[i][j + 1])
            }
        }

        val spans = ArrayList<DiffSpan>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    spans.add(DiffSpan(DiffKind.EQUAL, b[j]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    spans.add(DiffSpan(DiffKind.REMOVED, a[i]))
                    i++
                }
                else -> {
                    spans.add(DiffSpan(DiffKind.SUGGESTED, b[j]))
                    j++
                }
            }
        }
        while (i < n) {
            spans.add(DiffSpan(DiffKind.REMOVED, a[i]))
            i++
        }
        while (j < m) {
            spans.add(DiffSpan(DiffKind.SUGGESTED, b[j]))
            j++
        }
        return spans
    }

    fun canonicalUuid(raw: String): String? {
        val trimmed = raw.trim()
        val parsed =
            try {
                UUID.fromString(trimmed)
            } catch (_: IllegalArgumentException) {
                return null
            }
        return if (parsed.toString().equals(trimmed, ignoreCase = true)) {
            parsed.toString().lowercase()
        } else {
            null
        }
    }

    fun sanitizeText(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            if (cp == 0x20 || cp == 0x0A || cp >= 0x20) {
                sb.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return sb.toString().trim()
    }

    private val LANG_REGEX = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8}){0,2}$")

    fun normalizeLanguageCode(raw: String?): String? {
        val trimmed = raw?.trim()?.replace('_', '-')?.lowercase() ?: return null
        return if (trimmed.length in 2..16 && LANG_REGEX.matches(trimmed)) trimmed else null
    }

    private fun splitTokens(text: String): List<String> =
        sanitizeText(text).split(Regex("\\s+")).filter { it.isNotEmpty() }
}
