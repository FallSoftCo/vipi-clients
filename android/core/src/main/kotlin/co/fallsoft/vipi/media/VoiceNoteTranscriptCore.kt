package co.fallsoft.vipi.media

import kotlin.math.max
import kotlin.math.min

/**
 * Cross-platform constants for bounded sender-side short voice/walkie notification transcripts.
 * Matches iOS byte-for-byte.
 */
const val SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS: Long = 30_000L
const val SENDER_TRANSCRIPT_BUDGET_MS: Long = 1_800L
const val MAX_TRANSCRIPT_PREVIEW_CHARS: Int = 220

/**
 * Sanitizes an untrusted or locally generated short voice transcript snippet for E2EE envelopes,
 * notifications, and instant caption previews.
 *
 * Strips control, format, and BiDi override/isolate characters (`U+202A..U+202E`, `U+2066..U+2069`,
 * `U+200E..U+200F`, `U+061C`), collapses all whitespace/newlines into single spaces, trims, caps
 * cleanly at [MAX_TRANSCRIPT_PREVIEW_CHARS] Unicode code points (appending `"…"` when truncated),
 * and returns `null` when blank.
 */
fun sanitizeTranscriptPreview(raw: String?): String? {
    if (raw.isNullOrEmpty()) return null
    val sb = StringBuilder(min(raw.length, MAX_TRANSCRIPT_PREVIEW_CHARS + 16))
    var pendingSpace = false
    var index = 0
    while (index < raw.length) {
        val cp = raw.codePointAt(index)
        index += Character.charCount(cp)
        val isLineOrSpace =
            Character.isWhitespace(cp) ||
                Character.isSpaceChar(cp) ||
                cp == 0x0A ||
                cp == 0x0D ||
                cp == 0x09 ||
                cp == 0x0B ||
                cp == 0x0C ||
                cp == 0x85 ||
                cp == 0x2028 ||
                cp == 0x2029
        if (isLineOrSpace) {
            if (sb.isNotEmpty()) pendingSpace = true
            continue
        }
        if (isDisallowedPreviewControlOrBidi(cp)) {
            continue
        }
        if (pendingSpace) {
            sb.append(' ')
            pendingSpace = false
        }
        sb.appendCodePoint(cp)
    }
    val collapsed = sb.toString().trim()
    if (collapsed.isEmpty()) return null
    val codePoints = collapsed.codePointCount(0, collapsed.length)
    if (codePoints <= MAX_TRANSCRIPT_PREVIEW_CHARS) return collapsed
    val endOffset = collapsed.offsetByCodePoints(0, MAX_TRANSCRIPT_PREVIEW_CHARS - 1)
    return collapsed.substring(0, endOffset).trimEnd() + "…"
}

private fun isDisallowedPreviewControlOrBidi(cp: Int): Boolean {
    if (cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp in 0x200E..0x200F || cp == 0x061C) {
        return true
    }
    val type = Character.getType(cp)
    return type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt()
}

/**
 * Normalizes an optional BCP-47 transcript language hint (ASCII `[a-z0-9-]{2,16}`) carried in
 * `AttachmentManifest.transcript_lang`. Matches iOS byte-for-byte.
 */
fun sanitizeTranscriptLang(raw: String?): String? {
    val trimmed = raw?.trim()?.replace('_', '-')?.lowercase().orEmpty()
    if (trimmed.length !in 2..16) return null
    if (!trimmed.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) {
        return null
    }
    return trimmed
}

/**
 * Formats a voice message notification body from an optional sanitized transcript preview,
 * returning `"🎤 \"$clean\""` when present or [fallback] otherwise.
 */
fun formatVoiceNotificationBody(transcriptPreview: String?, fallback: String): String {
    val clean = sanitizeTranscriptPreview(transcriptPreview) ?: return fallback
    return "🎤 \"$clean\""
}

/**
 * Fail-closed reason explaining why strictly on-device voice note transcription cannot run.
 *
 * Notice there is NO network-fallback path: if on-device recognition is missing, unsupported,
 * disabled, untrusted, or not opted in, captions remain unavailable rather than sending audio
 * off-device.
 */
enum class VoiceTranscriptUnavailableReason {
    OS_UNSUPPORTED,
    LANGUAGE_UNSUPPORTED,
    OFFLINE_ASSET_MISSING,
    PERMISSION_DENIED,
    ENGINE_DISABLED,
    FORMAT_UNSUPPORTED,
    UNTRUSTED_PEER,
    OPT_IN_REQUIRED,
}

/** Matched `(canonicalLanguageCode, installedLocaleIdentifier)` pair for bilingual voice notes. */
data class VoiceTranscriptLocaleMatch(
    val languageCode: String,
    val localeIdentifier: String,
)

/**
 * Pure deterministic gate deciding how Android handles a voice note caption control before touching
 * audio or on-device speech recognition.
 */
enum class VoiceCaptionGateDecision {
    /** API < 33 or on-device speech service absent: hide trigger completely, zero crash. */
    HIDDEN_UNAVAILABLE,

    /** Unaccepted Message Request (`isTrusted == false`): fail closed, never open audio or STT. */
    BLOCKED_UNTRUSTED,

    /** API 33+ trusted peer, user has not yet accepted Android opt-in caveat warning. */
    PROMPT_OPT_IN,

    /** API 33+ trusted peer with explicit opt-in consent: check installed language packs & run. */
    READY,
}

/** Fail-closed capability state evaluated before offering or starting voice transcription. */
sealed interface VoiceTranscriptCapability {
    data class AvailableOffline(
        val engine: String,
        val localeIdentifier: String,
        val maxAudioDurationMs: Long? = null,
    ) : VoiceTranscriptCapability {
        val languageCode: String
            get() = VoiceTranscriptCatalog.canonicalBaseCode(localeIdentifier)
    }

    data class Unavailable(val reason: VoiceTranscriptUnavailableReason) : VoiceTranscriptCapability
}

/** Single time-aligned word or phrase segment inside an offline voice note transcript. */
data class VoiceTranscriptSegment(
    val index: Int,
    val text: String,
    val startMs: Long,
    val durationMs: Long,
    val confidence: Float? = null,
) {
    init {
        require(index >= 0) { "Segment index must be >= 0: $index" }
        require(text.isNotEmpty()) { "Segment text must not be empty" }
        require(startMs >= 0L) { "Segment startMs must be >= 0: $startMs" }
        require(durationMs >= 0L) { "Segment durationMs must be >= 0: $durationMs" }
        require(confidence == null || (confidence.isFinite() && confidence in 0f..1f)) {
            "Segment confidence must be in [0, 1]: $confidence"
        }
    }

    val endMs: Long
        get() = startMs + durationMs
}

/** Versioned encrypted-at-rest transcript record for one voice note attachment. */
data class VoiceTranscriptMetadata(
    val schema: Int = CURRENT_SCHEMA,
    val engine: String,
    val languageCode: String,
    val localeIdentifier: String,
    val audioDurationMs: Long,
    val truncatedAtMs: Long? = null,
    val segments: List<VoiceTranscriptSegment>,
    val fullText: String,
    val generatedAtEpochMs: Long,
) {
    init {
        require(schema == CURRENT_SCHEMA) { "Unsupported transcript schema: $schema" }
        require(engine.isNotBlank()) { "Transcript engine must not be blank" }
        require(languageCode.isNotBlank()) { "Language code must not be blank" }
        require(localeIdentifier.isNotBlank()) { "Locale identifier must not be blank" }
        require(audioDurationMs >= 0L) { "Audio duration must be >= 0: $audioDurationMs" }
        require(truncatedAtMs == null || truncatedAtMs > 0L) {
            "Truncated timestamp must be > 0: $truncatedAtMs"
        }
        require(generatedAtEpochMs >= 0L) {
            "Generated timestamp must be >= 0: $generatedAtEpochMs"
        }
    }

    val isTruncated: Boolean
        get() = truncatedAtMs != null && audioDurationMs > truncatedAtMs + 500L

    fun encodeJson(): String = VoiceTranscriptJson.encodeMetadata(this)

    companion object {
        const val CURRENT_SCHEMA = 1
        const val ENGINE_ANDROID_ON_DEVICE = "android-ondevice-speech-v1"
        const val ENGINE_APPLE_SPEECH_TRANSCRIBER = "apple-speech-transcriber-v1"
        const val ENGINE_APPLE_SF_ON_DEVICE = "apple-sf-ondevice-v1"
        const val APPLE_SF_SPEECH_LIMIT_MS = 60_000L
        const val VIPI_MAX_VOICE_DURATION_MS = 180_000L
        const val ANDROID_FILE_INPUT_MIN_API = 33

        fun parseJson(json: String): VoiceTranscriptMetadata =
            VoiceTranscriptJson.parseMetadata(json)

        fun parseJsonOrNull(json: String): VoiceTranscriptMetadata? = runCatching {
            parseJson(json)
        }
            .getOrNull()
    }
}

/** Deterministic timestamp-to-segment synchronization for live voice note caption highlighting. */
object VoiceTranscriptSync {
    /**
     * Maps playback [elapsedMs] onto the active [VoiceTranscriptSegment] index, or `null` when
     * playback is before the first spoken segment or well past the end of the final segment.
     *
     * Handles contiguous segments, small natural pauses up to [gapBridgeMs] without flickering, and
     * overlapping timestamps by preferring the latest segment whose `startMs <= elapsedMs`.
     */
    fun activeSegmentIndex(
        segments: List<VoiceTranscriptSegment>,
        elapsedMs: Long,
        leadToleranceMs: Long = 30L,
        gapBridgeMs: Long = 140L,
    ): Int? {
        if (segments.isEmpty() || elapsedMs < 0L) return null

        val firstStart = segments.first().startMs
        if (elapsedMs + leadToleranceMs < firstStart) return null
        if (elapsedMs < firstStart) return 0

        var activeMatch: Int? = null
        var priorSegmentIndex: Int? = null
        for (i in segments.indices) {
            val seg = segments[i]
            val start = seg.startMs
            val end = max(seg.startMs, seg.endMs)
            if (elapsedMs in start..end) {
                activeMatch = i
            }
            if (seg.startMs <= elapsedMs) {
                priorSegmentIndex = i
            } else {
                break
            }
        }
        if (activeMatch != null) return activeMatch

        val priorIdx = priorSegmentIndex ?: return null
        val prior = segments[priorIdx]
        val gapAfterPrior = elapsedMs - prior.endMs
        if (gapAfterPrior in 0L..gapBridgeMs) {
            return priorIdx
        }
        return null
    }

    /** Normalized [0f, 1f] progress across the transcript timeline. */
    fun progressFraction(elapsedMs: Long, totalDurationMs: Long): Float {
        if (totalDurationMs <= 0L) return 0f
        return min(1f, max(0f, elapsedMs.toFloat() / totalDurationMs.toFloat()))
    }
}

/**
 * Pure-JVM capability evaluation, Android opt-in / trust gate, and measured OS STT catalog bounds.
 *
 * Unknown languages, untrusted peers, disabled opt-in, or missing offline packs always fail closed.
 */
object VoiceTranscriptCatalog {
    /**
     * Exact 9 Vipi base languages supported by Apple iOS 26 `SpeechTranscriber` (measured via
     * `SpeechTranscriber.supportedLocales` in Xcode 26.6 SDK).
     */
    val APPLE_SPEECH_TRANSCRIBER_BASE_LANGUAGES: Set<String> =
        setOf("de", "en", "es", "fr", "it", "ja", "ko", "pt", "zh")

    /**
     * Exact 32 Vipi base languages present in `SFSpeechRecognizer.supportedLocales()` (requires
     * per-device `supportsOnDeviceRecognition == true` AND user authorization).
     */
    val APPLE_SF_SPEECH_RECOGNIZER_BASE_LANGUAGES: Set<String> =
        setOf(
            "ar",
            "ca",
            "cs",
            "da",
            "de",
            "el",
            "en",
            "es",
            "fi",
            "fr",
            "he",
            "hi",
            "hr",
            "hu",
            "id",
            "it",
            "ja",
            "ko",
            "ms",
            "nl",
            "no",
            "pl",
            "pt",
            "ro",
            "ru",
            "sk",
            "sv",
            "th",
            "tr",
            "uk",
            "vi",
            "zh",
        )

    fun canonicalBaseCode(tag: String): String {
        val base = tag.trim().replace('_', '-').lowercase().substringBefore('-')
        return when (base) {
            "nb",
            "nn" -> "no"
            "iw" -> "he"
            "in" -> "id"
            "fil" -> "tl"
            "cmn" -> "zh"
            else -> base
        }
    }

    /** Deduplicates and canonicalizes ordered candidate languages such as `[practice, native]`. */
    fun normalizeCandidateLanguages(candidateLanguageCodes: Collection<String>): List<String> {
        val seen = LinkedHashSet<String>()
        for (raw in candidateLanguageCodes) {
            val code = canonicalBaseCode(raw)
            if (code.isNotBlank()) seen += code
        }
        return seen.toList()
    }

    /**
     * Evaluates the strict-offline Android gate (API 33+, on-device service, peer trust, opt-in)
     * before probing or opening any audio file.
     */
    fun resolveAndroidCaptionGate(
        apiLevel: Int,
        onDeviceServiceAvailable: Boolean,
        isPeerTrusted: Boolean,
        optInEnabled: Boolean,
    ): VoiceCaptionGateDecision {
        if (!isPeerTrusted) return VoiceCaptionGateDecision.BLOCKED_UNTRUSTED
        if (
            apiLevel < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API ||
                !onDeviceServiceAvailable
        ) {
            return VoiceCaptionGateDecision.HIDDEN_UNAVAILABLE
        }
        if (!optInEnabled) return VoiceCaptionGateDecision.PROMPT_OPT_IN
        return VoiceCaptionGateDecision.READY
    }

    fun evaluateAndroidCapability(
        apiLevel: Int,
        onDeviceServiceAvailable: Boolean,
        languageCode: String,
        installedOnDeviceLocales: Collection<String>,
    ): VoiceTranscriptCapability =
        evaluateAndroidCandidateLanguages(
            apiLevel = apiLevel,
            onDeviceServiceAvailable = onDeviceServiceAvailable,
            candidateLanguageCodes = listOf(languageCode),
            installedOnDeviceLocales = installedOnDeviceLocales,
        )

    /**
     * Checks ordered candidate languages (`[conversationPracticeLang, nativeLang]`) against the
     * device's installed offline locales returned by `checkRecognitionSupport`.
     */
    fun evaluateAndroidCandidateLanguages(
        apiLevel: Int,
        onDeviceServiceAvailable: Boolean,
        candidateLanguageCodes: Collection<String>,
        installedOnDeviceLocales: Collection<String>,
    ): VoiceTranscriptCapability {
        if (apiLevel < VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            return VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.OS_UNSUPPORTED
            )
        }
        if (!onDeviceServiceAvailable) {
            return VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.ENGINE_DISABLED
            )
        }
        val normalizedCandidates = normalizeCandidateLanguages(candidateLanguageCodes)
        if (normalizedCandidates.isEmpty()) {
            return VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.LANGUAGE_UNSUPPORTED
            )
        }
        val matched =
            findMatchingCandidateLocales(normalizedCandidates, installedOnDeviceLocales)
                .firstOrNull()
                ?: return VoiceTranscriptCapability.Unavailable(
                    VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
                )
        return VoiceTranscriptCapability.AvailableOffline(
            engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
            localeIdentifier = matched.localeIdentifier,
            maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
        )
    }

    /** Returns every ordered candidate language that has a matching locale in [locales]. */
    fun findMatchingCandidateLocales(
        candidateLanguageCodes: Collection<String>,
        locales: Collection<String>,
    ): List<VoiceTranscriptLocaleMatch> {
        val candidates = normalizeCandidateLanguages(candidateLanguageCodes)
        if (candidates.isEmpty() || locales.isEmpty()) return emptyList()
        val matches = mutableListOf<VoiceTranscriptLocaleMatch>()
        for (code in candidates) {
            val locale = findBestMatchingLocale(code, locales)
            if (locale != null) {
                matches +=
                    VoiceTranscriptLocaleMatch(languageCode = code, localeIdentifier = locale)
            }
        }
        return matches
    }

    fun evaluateAppleSpeechTranscriberCapability(
        languageCode: String,
        isTranscriberAvailable: Boolean,
        supportedLocales: Collection<String>,
        installedLocales: Collection<String>,
    ): VoiceTranscriptCapability {
        if (!isTranscriberAvailable) {
            return VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.OS_UNSUPPORTED
            )
        }
        val targetBase = canonicalBaseCode(languageCode)
        val supportedMatch =
            findBestMatchingLocale(targetBase, supportedLocales)
                ?: return VoiceTranscriptCapability.Unavailable(
                    VoiceTranscriptUnavailableReason.LANGUAGE_UNSUPPORTED
                )
        val installedMatch =
            findBestMatchingLocale(targetBase, installedLocales)
                ?: return VoiceTranscriptCapability.Unavailable(
                    VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
                )
        return VoiceTranscriptCapability.AvailableOffline(
            engine = VoiceTranscriptMetadata.ENGINE_APPLE_SPEECH_TRANSCRIBER,
            localeIdentifier = installedMatch.ifBlank { supportedMatch },
            maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
        )
    }

    fun findBestMatchingLocale(targetBase: String, locales: Collection<String>): String? {
        val normalizedTarget = canonicalBaseCode(targetBase)
        if (normalizedTarget.isBlank()) return null
        val preferred =
            mapOf(
                "en" to "en-US",
                "es" to "es-ES",
                "fr" to "fr-FR",
                "de" to "de-DE",
                "it" to "it-IT",
                "pt" to "pt-BR",
                "ja" to "ja-JP",
                "ko" to "ko-KR",
                "zh" to "zh-CN",
                "ar" to "ar-SA",
                "no" to "nb-NO",
            )[normalizedTarget]
        val normalized = locales.map { it.replace('_', '-') }
        if (preferred != null) {
            normalized
                .firstOrNull { it.equals(preferred, ignoreCase = true) }
                ?.let {
                    return it
                }
        }
        return normalized.firstOrNull { canonicalBaseCode(it) == normalizedTarget }
    }
}

/** Pure-JVM strict JSON codec for [VoiceTranscriptMetadata] with zero external dependencies. */
internal object VoiceTranscriptJson {
    private const val MAX_JSON_BYTES = 512 * 1024
    private const val MAX_DEPTH = 16

    fun encodeMetadata(meta: VoiceTranscriptMetadata): String {
        val sb = StringBuilder(256 + meta.segments.size * 64)
        sb.append('{')
        appendIntField(sb, "schema", meta.schema)
        sb.append(',')
        appendStringField(sb, "engine", meta.engine)
        sb.append(',')
        appendStringField(sb, "language_code", meta.languageCode)
        sb.append(',')
        appendStringField(sb, "locale_identifier", meta.localeIdentifier)
        sb.append(',')
        appendLongField(sb, "audio_duration_ms", meta.audioDurationMs)
        if (meta.truncatedAtMs != null) {
            sb.append(',')
            appendLongField(sb, "truncated_at_ms", meta.truncatedAtMs)
        }
        sb.append(',')
        appendStringField(sb, "full_text", meta.fullText)
        sb.append(',')
        appendLongField(sb, "generated_at_epoch_ms", meta.generatedAtEpochMs)
        sb.append(",\"segments\":[")
        meta.segments.forEachIndexed { idx, seg ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            appendIntField(sb, "index", seg.index)
            sb.append(',')
            appendStringField(sb, "text", seg.text)
            sb.append(',')
            appendLongField(sb, "start_ms", seg.startMs)
            sb.append(',')
            appendLongField(sb, "duration_ms", seg.durationMs)
            if (seg.confidence != null) {
                sb.append(",\"confidence\":")
                sb.append(seg.confidence)
            }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun parseMetadata(json: String): VoiceTranscriptMetadata {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_JSON_BYTES) {
            "VoiceTranscript JSON exceeds max size"
        }
        val root = Parser(json).parseObject()
        val schema = asInt(root["schema"], "schema")
        val engine = asString(root["engine"], "engine")
        val languageCode = asString(root["language_code"], "language_code")
        val localeIdentifier = asString(root["locale_identifier"], "locale_identifier")
        val audioDurationMs = asLong(root["audio_duration_ms"], "audio_duration_ms")
        val truncatedAtMs = root["truncated_at_ms"]?.let { asLong(it, "truncated_at_ms") }
        val fullText = asString(root["full_text"], "full_text")
        val generatedAtEpochMs = asLong(root["generated_at_epoch_ms"], "generated_at_epoch_ms")
        val rawSegments = root["segments"] as? List<*> ?: error("Missing segments array")
        val segments = rawSegments.mapIndexed { idx, entry ->
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: error("Segment $idx is not an object")
            VoiceTranscriptSegment(
                index = asInt(obj["index"], "segments[$idx].index"),
                text = asString(obj["text"], "segments[$idx].text"),
                startMs = asLong(obj["start_ms"], "segments[$idx].start_ms"),
                durationMs = asLong(obj["duration_ms"], "segments[$idx].duration_ms"),
                confidence = obj["confidence"]?.let { asFloat(it, "segments[$idx].confidence") },
            )
        }
        return VoiceTranscriptMetadata(
            schema = schema,
            engine = engine,
            languageCode = languageCode,
            localeIdentifier = localeIdentifier,
            audioDurationMs = audioDurationMs,
            truncatedAtMs = truncatedAtMs,
            segments = segments,
            fullText = fullText,
            generatedAtEpochMs = generatedAtEpochMs,
        )
    }

    private fun appendIntField(sb: StringBuilder, key: String, value: Int) {
        appendQuoted(sb, key)
        sb.append(':').append(value)
    }

    private fun appendLongField(sb: StringBuilder, key: String, value: Long) {
        appendQuoted(sb, key)
        sb.append(':').append(value)
    }

    private fun appendStringField(sb: StringBuilder, key: String, value: String) {
        appendQuoted(sb, key)
        sb.append(':')
        appendQuoted(sb, value)
    }

    private fun appendQuoted(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
    }

    private fun asInt(v: Any?, name: String): Int =
        (v as? Number)?.toLong()?.let {
            require(it in Int.MIN_VALUE..Int.MAX_VALUE) { "$name out of Int range" }
            it.toInt()
        } ?: error("Expected integer for $name")

    private fun asLong(v: Any?, name: String): Long =
        (v as? Number)?.toLong() ?: error("Expected long for $name")

    private fun asFloat(v: Any?, name: String): Float =
        (v as? Number)?.toFloat() ?: error("Expected float for $name")

    private fun asString(v: Any?, name: String): String =
        v as? String ?: error("Expected string for $name")

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWhitespace()
            val map = parseObjectInternal(0)
            skipWhitespace()
            require(pos == src.length) { "Trailing JSON content at $pos" }
            return map
        }

        private fun parseValue(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "JSON nesting exceeds $MAX_DEPTH" }
            skipWhitespace()
            require(pos < src.length) { "Unexpected EOF at $pos" }
            return when (val c = src[pos]) {
                '{' -> parseObjectInternal(depth + 1)
                '[' -> parseArrayInternal(depth + 1)
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-',
                in '0'..'9' -> parseNumber()
                else -> error("Unexpected JSON token '$c' at $pos")
            }
        }

        private fun parseObjectInternal(depth: Int): Map<String, Any?> {
            require(src[pos] == '{')
            pos++
            skipWhitespace()
            val map = linkedMapOf<String, Any?>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                require(pos < src.length && src[pos] == '"') { "Expected key at $pos" }
                val key = parseString()
                skipWhitespace()
                require(pos < src.length && src[pos] == ':') { "Expected ':' at $pos" }
                pos++
                map[key] = parseValue(depth)
                skipWhitespace()
                require(pos < src.length) { "Unterminated object" }
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArrayInternal(depth: Int): List<Any?> {
            require(src[pos] == '[')
            pos++
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue(depth)
                skipWhitespace()
                require(pos < src.length) { "Unterminated array" }
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            require(src[pos] == '"')
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(pos < src.length) { "Unterminated escape" }
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(pos + 4 <= src.length) { "Invalid unicode escape" }
                                val code = src.substring(pos, pos + 4).toInt(16)
                                pos += 4
                                sb.append(code.toChar())
                            }
                            else -> error("Invalid escape '\\$esc'")
                        }
                    }
                    else -> {
                        require(c.code >= 0x20) { "Unescaped control char in JSON" }
                        sb.append(c)
                    }
                }
            }
            error("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            var isFloat = false
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                require(pos < src.length && src[pos] in '0'..'9') { "Invalid float at $pos" }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                require(pos < src.length && src[pos] in '0'..'9') { "Invalid exponent at $pos" }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun <T> expectLiteral(lit: String, value: T): T {
            require(src.startsWith(lit, pos)) { "Expected '$lit' at $pos" }
            pos += lit.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos] in charArrayOf(' ', '\n', '\r', '\t')) pos++
        }
    }
}
