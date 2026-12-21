package co.fallsoft.vipi.media

import co.fallsoft.vipi.chat.CollabJsonValue
import java.util.UUID

/**
 * Pure JVM 1:1 E2EE WebRTC voice call signaling wire codec, SDP Opus FEC/RED policy & DTLS
 * fingerprint validator, and deterministic call session state machine.
 *
 * Exact cross-platform wire schema inside 1:1 `ChatPayload` (matches iOS byte-for-byte):
 * ```json
 * "call_signal": {
 *   "version": 1,
 *   "call_id": "<uuid>",
 *   "type": "offer"|"answer"|"ice"|"ringing"|"busy"|"hangup"|"ice_restart"|"instant_clip",
 *   "sent_at_ms": 1765670400000,
 *   "sdp": "<string?>",
 *   "ice": { "sdp_mid": "0", "sdp_m_line_index": 0, "candidate": "..." },
 *   "reason": "completed"|"declined"|"missed"|"busy"|"failed",
 *   "pre_ring_warm": true
 * }
 * ```
 */
enum class CallSignalType(val wire: String) {
    OFFER("offer"),
    ANSWER("answer"),
    ICE("ice"),
    RINGING("ringing"),
    BUSY("busy"),
    HANGUP("hangup"),
    ICE_RESTART("ice_restart"),
    INSTANT_CLIP("instant_clip"),
    RESUME_LIVE("resume_live");

    companion object {
        fun fromWire(raw: String?): CallSignalType? = entries.firstOrNull { it.wire == raw }
    }
}

enum class CallEndReason(val wire: String) {
    COMPLETED("completed"),
    DECLINED("declined"),
    MISSED("missed"),
    BUSY("busy"),
    FAILED("failed");

    companion object {
        fun fromWire(raw: String?): CallEndReason? = entries.firstOrNull { it.wire == raw }
    }
}

data class IceCandidatePayload(val sdpMid: String, val sdpMLineIndex: Int, val candidate: String) {
    fun isValid(): Boolean =
        sdpMid.toByteArray(Charsets.UTF_8).size <= MAX_SDP_MID_BYTES &&
            sdpMid.none { it.isISOControl() } &&
            sdpMLineIndex in 0..MAX_M_LINE_INDEX &&
            candidate.isNotBlank() &&
            candidate.toByteArray(Charsets.UTF_8).size <= MAX_CANDIDATE_BYTES &&
            candidate.none { it.isISOControl() }

    companion object {
        const val MAX_SDP_MID_BYTES = 128
        const val MAX_M_LINE_INDEX = 64
        const val MAX_CANDIDATE_BYTES = 2_048
    }
}

data class CallSignalPayload(
    val version: Int = VERSION,
    val callId: String,
    val type: CallSignalType,
    val sentAtMs: Long,
    val sdp: String? = null,
    val ice: IceCandidatePayload? = null,
    val reason: CallEndReason? = null,
    val preRingWarm: Boolean = false,
    val clipId: String? = null,
    val clipBase64: String? = null,
    val clipDurationMs: Int? = null,
    val clipMime: String? = null,
) {
    val requiresCallUrgency: Boolean
        get() = type == CallSignalType.OFFER

    val transportUrgency: String?
        get() =
            when (type) {
                CallSignalType.OFFER -> "call"
                CallSignalType.HANGUP,
                CallSignalType.BUSY -> "call_cancel"
                else -> null
            }

    val isSilentOnWire: Boolean
        get() = type != CallSignalType.OFFER

    /** Offers older than 45 seconds (or skewed far into the future) must never ring the device. */
    fun isStaleOffer(nowMs: Long): Boolean {
        if (type != CallSignalType.OFFER) return false
        val ageMs = nowMs - sentAtMs
        return ageMs > MAX_OFFER_AGE_MS || ageMs < -MAX_FUTURE_SKEW_MS
    }

    fun isAcceptableAt(nowMs: Long): Boolean = !isStaleOffer(nowMs)

    fun fallbackText(): String =
        when (type) {
            CallSignalType.OFFER -> "Voice call"
            CallSignalType.ANSWER -> "Voice call answered"
            CallSignalType.ICE -> "Call connection update"
            CallSignalType.RINGING -> "Voice call ringing"
            CallSignalType.BUSY -> "Voice call busy"
            CallSignalType.HANGUP -> "Voice call ended"
            CallSignalType.ICE_RESTART -> "Voice call reconnecting"
            CallSignalType.INSTANT_CLIP -> "Instant voice clip"
            CallSignalType.RESUME_LIVE -> "Voice call resumed"
        }

    fun encodeJson(): String {
        val sb = StringBuilder(256)
        sb.append("{\"version\":").append(version)
        sb.append(",\"call_id\":")
        CollabJsonValue.appendEscapedString(sb, callId)
        sb.append(",\"type\":")
        CollabJsonValue.appendEscapedString(sb, type.wire)
        sb.append(",\"sent_at_ms\":").append(sentAtMs)
        if (sdp != null) {
            sb.append(",\"sdp\":")
            CollabJsonValue.appendEscapedString(sb, sdp)
        }
        if (ice != null) {
            sb.append(",\"ice\":{\"sdp_mid\":")
            CollabJsonValue.appendEscapedString(sb, ice.sdpMid)
            sb.append(",\"sdp_m_line_index\":").append(ice.sdpMLineIndex)
            sb.append(",\"candidate\":")
            CollabJsonValue.appendEscapedString(sb, ice.candidate)
            sb.append('}')
        }
        if (reason != null) {
            sb.append(",\"reason\":")
            CollabJsonValue.appendEscapedString(sb, reason.wire)
        }
        if (preRingWarm) {
            sb.append(",\"pre_ring_warm\":true")
        }
        if (clipId != null) {
            sb.append(",\"clip_id\":")
            CollabJsonValue.appendEscapedString(sb, clipId)
        }
        if (clipBase64 != null) {
            sb.append(",\"clip_data_b64\":")
            CollabJsonValue.appendEscapedString(sb, clipBase64)
        }
        if (clipDurationMs != null) {
            sb.append(",\"clip_duration_ms\":").append(clipDurationMs)
        }
        if (clipMime != null) {
            sb.append(",\"clip_mime\":")
            CollabJsonValue.appendEscapedString(sb, clipMime)
        }
        sb.append('}')
        return sb.toString()
    }

    companion object {
        const val FIELD_NAME = "call_signal"
        const val VERSION = 1
        const val MAX_OFFER_AGE_MS = 45_000L
        const val MAX_FUTURE_SKEW_MS = 60_000L
        const val MAX_SDP_BYTES = 24_576
        const val MAX_CLIP_BASE64_BYTES = 48_000
        const val MIN_CLIP_DURATION_MS = 100
        const val MAX_CLIP_DURATION_MS = 30_000
        private val ALLOWED_CLIP_MIMES =
            setOf("audio/mp4", "audio/aac", "audio/ogg", "audio/opus", "audio/webm")

        private fun rawClipBase64(entries: Map<String, CollabJsonValue>): CollabJsonValue? =
            if (entries.containsKey("clip_data_b64")) entries["clip_data_b64"]
            else entries["clip_b64"]

        private fun isValidSdp(raw: String): Boolean {
            if (raw.isBlank()) return false
            if (raw.toByteArray(Charsets.UTF_8).size > MAX_SDP_BYTES) return false
            return raw.all { ch -> ch == '\r' || ch == '\n' || !ch.isISOControl() }
        }

        fun parseJson(json: String): CallSignalPayload? {
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val e = obj.entries
            if (e["version"]?.asLongOrNull() != VERSION.toLong()) return null
            val rawCallId = e["call_id"]?.asStringOrNull()?.trim() ?: return null
            val callId =
                runCatching { UUID.fromString(rawCallId).toString() }.getOrNull() ?: return null
            val type = CallSignalType.fromWire(e["type"]?.asStringOrNull()) ?: return null
            val sentAtMs = e["sent_at_ms"]?.asLongOrNull()?.takeIf { it > 0L } ?: return null

            val sdpVal = e["sdp"]
            val sdp =
                when (sdpVal) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> sdpVal.value.takeIf(::isValidSdp) ?: return null
                    else -> return null
                }

            val iceVal = e["ice"]
            val ice =
                when (iceVal) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Obj -> {
                        val ie = iceVal.entries
                        val midVal = ie["sdp_mid"]
                        val mid =
                            when (midVal) {
                                null,
                                CollabJsonValue.Null -> ""
                                is CollabJsonValue.Str -> midVal.value
                                else -> return null
                            }
                        val mLine = ie["sdp_m_line_index"]?.asLongOrNull() ?: return null
                        val cand = ie["candidate"]?.asStringOrNull() ?: return null
                        if (mLine !in 0L..IceCandidatePayload.MAX_M_LINE_INDEX.toLong()) return null
                        IceCandidatePayload(mid, mLine.toInt(), cand).takeIf { it.isValid() }
                            ?: return null
                    }
                    else -> return null
                }

            val reasonVal = e["reason"]
            val reason =
                when (reasonVal) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> CallEndReason.fromWire(reasonVal.value) ?: return null
                    else -> return null
                }

            val preRingVal = e["pre_ring_warm"]
            val preRingWarm =
                when (preRingVal) {
                    null,
                    CollabJsonValue.Null -> false
                    is CollabJsonValue.Bool -> preRingVal.value
                    else -> return null
                }

            val clipId =
                when (val v = e["clip_id"]) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str ->
                        runCatching { UUID.fromString(v.value.trim()).toString() }.getOrNull()
                            ?: return null
                    else -> return null
                }
            val clipBase64 =
                when (val v = rawClipBase64(e)) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str ->
                        v.value.takeIf {
                            it.isNotBlank() &&
                                it.length <= MAX_CLIP_BASE64_BYTES &&
                                it.none(Char::isISOControl)
                        } ?: return null
                    else -> return null
                }
            val clipDurationMs =
                when (val v = e["clip_duration_ms"]) {
                    null,
                    CollabJsonValue.Null -> null
                    else ->
                        v.asLongOrNull()
                            ?.takeIf {
                                it in MIN_CLIP_DURATION_MS.toLong()..MAX_CLIP_DURATION_MS.toLong()
                            }
                            ?.toInt() ?: return null
                }
            val clipMime =
                when (val v = e["clip_mime"]) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str ->
                        v.value.lowercase().takeIf { it in ALLOWED_CLIP_MIMES } ?: return null
                    else -> return null
                }

            // Enforce type-specific structural requirements.
            when (type) {
                CallSignalType.OFFER,
                CallSignalType.ANSWER,
                CallSignalType.ICE_RESTART -> if (sdp == null) return null
                CallSignalType.ICE -> if (ice == null) return null
                CallSignalType.INSTANT_CLIP -> {
                    val hasAnyClipField =
                        clipId != null ||
                            clipBase64 != null ||
                            clipDurationMs != null ||
                            clipMime != null
                    val hasCompleteClip =
                        clipId != null && clipBase64 != null && clipDurationMs != null
                    if (hasAnyClipField && !hasCompleteClip) return null
                }
                CallSignalType.RINGING,
                CallSignalType.BUSY,
                CallSignalType.HANGUP,
                CallSignalType.RESUME_LIVE -> Unit
            }

            return CallSignalPayload(
                version = VERSION,
                callId = callId,
                type = type,
                sentAtMs = sentAtMs,
                sdp = sdp,
                ice = ice,
                reason = reason,
                preRingWarm = preRingWarm,
                clipId = clipId,
                clipBase64 = clipBase64,
                clipDurationMs = clipDurationMs,
                clipMime = clipMime,
            )
        }
    }
}

data class DtlsFingerprint(val algorithm: String, val value: String)

/**
 * Deterministic SDP policy enforcing Opus In-Band FEC (`useinbandfec=1`), `ptime=20`, dynamic RFC
 * 2198 audio redundancy (`audio/red`) when loss exceeds 3%, and strict DTLS-SRTP fingerprint
 * verification.
 */
object SdpAudioPolicy {
    const val DEFAULT_PTIME_MS = 20
    const val DEFAULT_OPUS_BITRATE_BPS = 32_000
    const val RESILIENT_OPUS_BITRATE_BPS = 14_000
    const val RED_OPUS_BITRATE_BPS = 48_000
    const val RED_LOSS_THRESHOLD_PERCENT = 3.0
    const val RED_LOSS_THRESHOLD_PERMILLE = 30

    private val RTPMAP_OPUS =
        Regex("""^a=rtpmap:(\d+)\s+opus/48000/2\s*$""", RegexOption.IGNORE_CASE)
    private val RTPMAP_RED = Regex("""^a=rtpmap:(\d+)\s+red/48000/2\s*$""", RegexOption.IGNORE_CASE)
    private val FINGERPRINT_LINE =
        Regex("""^a=fingerprint:(sha-256|sha-384|sha-512)\s+([0-9A-Fa-f:]+)\s*$""")
    private val HEX_PAIR = Regex("""^[0-9A-Fa-f]{2}$""")

    fun shouldEnableRed(lossPercent: Double): Boolean = lossPercent > RED_LOSS_THRESHOLD_PERCENT

    fun shouldEnableRedPermille(lossPermille: Int): Boolean =
        lossPermille > RED_LOSS_THRESHOLD_PERMILLE

    fun extractDtlsFingerprints(sdp: String): List<DtlsFingerprint> {
        val out = ArrayList<DtlsFingerprint>()
        for (rawLine in sdp.split('\n')) {
            val line = rawLine.trimEnd('\r').trim()
            val match = FINGERPRINT_LINE.matchEntire(line) ?: continue
            val alg = match.groupValues[1].lowercase()
            val value = match.groupValues[2].uppercase()
            val expectedOctets =
                when (alg) {
                    "sha-256" -> 32
                    "sha-384" -> 48
                    "sha-512" -> 64
                    else -> continue
                }
            val octets = value.split(':')
            if (octets.size == expectedOctets && octets.all { HEX_PAIR.matches(it) }) {
                out.add(DtlsFingerprint(alg, value))
            }
        }
        return out
    }

    /**
     * Fail-closed check ensuring the SDP negotiates ICE + audio + valid SHA-256+ DTLS fingerprint.
     */
    fun hasValidDtlsFingerprint(sdp: String): Boolean {
        var hasAudio = false
        var hasIceUfrag = false
        var hasIcePwd = false
        for (rawLine in sdp.split('\n')) {
            val line = rawLine.trimEnd('\r')
            if (line.startsWith("m=audio ")) hasAudio = true
            else if (
                line.startsWith("a=ice-ufrag:") &&
                    line.substring("a=ice-ufrag:".length).isNotBlank()
            )
                hasIceUfrag = true
            else if (
                line.startsWith("a=ice-pwd:") && line.substring("a=ice-pwd:".length).isNotBlank()
            )
                hasIcePwd = true
        }
        return hasAudio && hasIceUfrag && hasIcePwd && extractDtlsFingerprints(sdp).isNotEmpty()
    }

    /**
     * Canonical normalized DTLS fingerprint value (`XX:XX:...` uppercase hex pairs), preferring
     * `sha-256` when multiple fingerprints are present in the SDP.
     */
    fun normalizedDtlsFingerprint(sdp: String): String? {
        val fingerprints = extractDtlsFingerprints(sdp)
        val chosen =
            fingerprints.firstOrNull { it.algorithm == "sha-256" } ?: fingerprints.firstOrNull()
        return chosen?.value
    }

    /**
     * Normalizes a raw colon-separated hex DTLS fingerprint (`32`, `48`, or `64` hex octets) to
     * uppercase canonical form, or returns `null` if malformed.
     */
    fun normalizeFingerprintValue(raw: String): String? {
        val trimmed = raw.trim().uppercase()
        if (trimmed.isEmpty()) return null
        val octets = trimmed.split(':')
        if (octets.size !in setOf(32, 48, 64)) return null
        if (!octets.all { HEX_PAIR.matches(it) }) return null
        return octets.joinToString(":")
    }

    /**
     * First 4 uppercase hex octets (`XX:XX:XX:XX`) of the SDP's DTLS fingerprint for pre-answer
     * call SAS UI.
     */
    fun shortFingerprintPrefix(sdp: String): String? {
        val fp = normalizedDtlsFingerprint(sdp) ?: return null
        val octets = fp.split(':')
        return if (octets.size >= 4) octets.take(4).joinToString(":") else null
    }

    /**
     * Symmetric 4-byte call SAS code (`XX:XX:XX:XX`) derived identically on caller and callee from
     * both endpoints' normalized DTLS fingerprints: `SHA-256(min(fpA, fpB) + "|" + max(fpA, fpB))`
     * formatted as the first 4 uppercase hex octets.
     */
    fun symmetricPairSas(fingerprintA: String, fingerprintB: String): String? {
        val normA = normalizeFingerprintValue(fingerprintA) ?: return null
        val normB = normalizeFingerprintValue(fingerprintB) ?: return null
        val (first, second) = if (normA <= normB) normA to normB else normB to normA
        val digest =
            java.security.MessageDigest.getInstance("SHA-256")
                .digest("$first|$second".toByteArray(Charsets.UTF_8))
        return (0 until 4).joinToString(":") { idx ->
            "%02X".format(java.util.Locale.ROOT, digest[idx].toInt() and 0xFF)
        }
    }

    /**
     * Computes [symmetricPairSas] directly from local and remote SDPs when both carry valid DTLS
     * fingerprints.
     */
    fun symmetricPairSasFromSdps(localSdp: String, remoteSdp: String): String? {
        val localFp = normalizedDtlsFingerprint(localSdp) ?: return null
        val remoteFp = normalizedDtlsFingerprint(remoteSdp) ?: return null
        return symmetricPairSas(localFp, remoteFp)
    }

    /**
     * Resolves the 4-byte SAS display code for a call: symmetric pair SAS once both local and
     * remote fingerprints are known, falling back to the 4-byte prefix of whichever fingerprint is
     * available during pre-answer dialing/ringing.
     */
    fun resolveCallSasPrefix(localFingerprint: String?, remoteFingerprint: String?): String? {
        val localNorm = localFingerprint?.let(::normalizeFingerprintValue)
        val remoteNorm = remoteFingerprint?.let(::normalizeFingerprintValue)
        if (localNorm != null && remoteNorm != null) {
            return symmetricPairSas(localNorm, remoteNorm)
        }
        val fallback = remoteNorm ?: localNorm ?: return null
        val octets = fallback.split(':')
        return if (octets.size >= 4) octets.take(4).joinToString(":") else null
    }

    fun applyAudioPolicy(
        sdp: String,
        enableRed: Boolean = false,
        weakSignal: Boolean = false,
    ): String {
        val rawLines = sdp.replace("\r\n", "\n").split('\n').toMutableList()
        val trailingBlank = rawLines.isNotEmpty() && rawLines.last().isEmpty()
        if (trailingBlank) rawLines.removeAt(rawLines.lastIndex)

        val audioStart = rawLines.indexOfFirst { it.startsWith("m=audio ") }
        if (audioStart < 0) return sdp
        val audioEnd =
            ((audioStart + 1) until rawLines.size).firstOrNull { rawLines[it].startsWith("m=") }
                ?: rawLines.size

        var opusPt: String? = null
        var existingRedPt: String? = null
        for (i in (audioStart + 1) until audioEnd) {
            val line = rawLines[i]
            if (opusPt == null) {
                RTPMAP_OPUS.matchEntire(line)?.let { opusPt = it.groupValues[1] }
            }
            if (existingRedPt == null) {
                RTPMAP_RED.matchEntire(line)?.let { existingRedPt = it.groupValues[1] }
            }
        }
        val opus = opusPt ?: return sdp

        val mTokens = rawLines[audioStart].trim().split(Regex("\\s+")).toMutableList()
        if (mTokens.size < 4) return sdp
        val usedPayloads = mTokens.subList(3, mTokens.size).toMutableList()

        val targetBitrate =
            when {
                enableRed -> RED_OPUS_BITRATE_BPS
                weakSignal -> RESILIENT_OPUS_BITRATE_BPS
                else -> DEFAULT_OPUS_BITRATE_BPS
            }

        // Rebuild the audio media section cleanly with enforced ptime, Opus FEC, and optional RED.
        val section = rawLines.subList(audioStart + 1, audioEnd).toMutableList()

        // 1. Enforce a=ptime:20 while preserving RFC 4566 §5 media header order (i=/c=/b=/k= before
        // any a= attribute lines).
        val lastHeaderIdx = section.indexOfLast {
            it.startsWith("i=") || it.startsWith("c=") || it.startsWith("b=") || it.startsWith("k=")
        }
        val ptimeIndex = section.indexOfFirst { it.startsWith("a=ptime:") }
        if (ptimeIndex >= 0 && ptimeIndex > lastHeaderIdx) {
            section[ptimeIndex] = "a=ptime:$DEFAULT_PTIME_MS"
        } else {
            if (ptimeIndex >= 0) section.removeAt(ptimeIndex)
            val insertAfter =
                section.indexOfLast {
                    it.startsWith("i=") ||
                        it.startsWith("c=") ||
                        it.startsWith("b=") ||
                        it.startsWith("k=")
                } + 1
            section.add(insertAfter, "a=ptime:$DEFAULT_PTIME_MS")
        }

        // 2. Enforce Opus fmtp (useinbandfec=1; minptime=10; maxaveragebitrate=...)
        val opusFmtpPrefix = "a=fmtp:$opus "
        val opusFmtpIdx = section.indexOfFirst { it.startsWith(opusFmtpPrefix) }
        val updatedOpusFmtp =
            buildOpusFmtp(
                existing =
                    if (opusFmtpIdx >= 0) section[opusFmtpIdx].removePrefix(opusFmtpPrefix) else "",
                targetBitrate = targetBitrate,
                enableDtx = weakSignal,
            )
        if (opusFmtpIdx >= 0) {
            section[opusFmtpIdx] = "$opusFmtpPrefix$updatedOpusFmtp"
        } else {
            val opusRtpmapIdx = section.indexOfFirst { it.startsWith("a=rtpmap:$opus ") }
            val insertAt = if (opusRtpmapIdx >= 0) opusRtpmapIdx + 1 else section.size
            section.add(insertAt, "$opusFmtpPrefix$updatedOpusFmtp")
        }

        // 3. Dynamic RFC 2198 RED negotiation when loss > 3%
        if (enableRed) {
            val redPt = existingRedPt ?: allocateDynamicPayloadType(usedPayloads)
            if (redPt != null) {
                usedPayloads.remove(redPt)
                val opusPos = usedPayloads.indexOf(opus).coerceAtLeast(0)
                usedPayloads.add(opusPos, redPt)

                val redRtpmap = "a=rtpmap:$redPt red/48000/2"
                val redFmtp = "a=fmtp:$redPt $opus/$opus"
                if (section.none { it.startsWith("a=rtpmap:$redPt ") }) {
                    val opusRtpmapIdx = section.indexOfFirst { it.startsWith("a=rtpmap:$opus ") }
                    val insertAt = if (opusRtpmapIdx >= 0) opusRtpmapIdx else section.size
                    section.add(insertAt, redRtpmap)
                }
                val redFmtpIdx = section.indexOfFirst { it.startsWith("a=fmtp:$redPt ") }
                if (redFmtpIdx >= 0) {
                    section[redFmtpIdx] = redFmtp
                } else {
                    val redRtpmapIdx = section.indexOfFirst { it.startsWith("a=rtpmap:$redPt ") }
                    val insertAt = if (redRtpmapIdx >= 0) redRtpmapIdx + 1 else section.size
                    section.add(insertAt, redFmtp)
                }
            }
        } else if (existingRedPt != null && opus in usedPayloads && existingRedPt in usedPayloads) {
            usedPayloads.remove(opus)
            usedPayloads.add(0, opus)
        }

        val rebuiltM = (mTokens.subList(0, 3) + usedPayloads).joinToString(" ")
        val out = ArrayList<String>(rawLines.size + 4)
        out.addAll(rawLines.subList(0, audioStart))
        out.add(rebuiltM)
        out.addAll(section)
        out.addAll(rawLines.subList(audioEnd, rawLines.size))
        return out.joinToString("\r\n") + "\r\n"
    }

    private fun buildOpusFmtp(existing: String, targetBitrate: Int, enableDtx: Boolean): String {
        val params = LinkedHashMap<String, String>()
        for (part in existing.split(';')) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                params[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
            } else {
                params[trimmed] = ""
            }
        }
        params["minptime"] = "10"
        params["useinbandfec"] = "1"
        params["maxaveragebitrate"] = targetBitrate.toString()
        if (enableDtx) params["usedtx"] = "1"
        return params.entries.joinToString(";") { (k, v) -> if (v.isEmpty()) k else "$k=$v" }
    }

    private fun allocateDynamicPayloadType(used: List<String>): String? {
        val usedSet = used.toSet()
        if ("63" !in usedSet) return "63"
        for (pt in 96..127) {
            val s = pt.toString()
            if (s !in usedSet) return s
        }
        for (pt in 64..95) {
            val s = pt.toString()
            if (s !in usedSet) return s
        }
        return null
    }
}

enum class CallSessionState {
    IDLE,
    OUTGOING_DIALING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    INSTANT_CLIPS,
    ENDED;

    val isActiveSession: Boolean
        get() = this != IDLE && this != ENDED
}

sealed interface CallSessionEvent {
    data object StartOutgoing : CallSessionEvent

    data class IncomingOffer(val preRingWarm: Boolean = true) : CallSessionEvent

    data object LocalAnswer : CallSessionEvent

    data object RemoteAnswer : CallSessionEvent

    data object IceConnected : CallSessionEvent

    data object NetworkHandoff : CallSessionEvent

    data object IceRecovered : CallSessionEvent

    data object SwitchToInstantClips : CallSessionEvent

    data object ResumeLiveCall : CallSessionEvent

    data class End(val reason: CallEndReason) : CallSessionEvent

    data object Reset : CallSessionEvent
}

/** Deterministic 1:1 call session state machine enforcing Pre-Ring ICE warm-up mic safety. */
object CallSessionStateMachine {
    fun reduce(current: CallSessionState, event: CallSessionEvent): CallSessionState =
        when (event) {
            CallSessionEvent.StartOutgoing ->
                if (current == CallSessionState.IDLE || current == CallSessionState.ENDED) {
                    CallSessionState.OUTGOING_DIALING
                } else current

            is CallSessionEvent.IncomingOffer ->
                if (current == CallSessionState.IDLE || current == CallSessionState.ENDED) {
                    CallSessionState.INCOMING_RINGING
                } else current

            CallSessionEvent.LocalAnswer ->
                if (current == CallSessionState.INCOMING_RINGING) CallSessionState.CONNECTING
                else current

            CallSessionEvent.RemoteAnswer ->
                if (current == CallSessionState.OUTGOING_DIALING) CallSessionState.CONNECTING
                else current

            CallSessionEvent.IceConnected ->
                if (
                    current in
                        setOf(
                            CallSessionState.CONNECTING,
                            CallSessionState.OUTGOING_DIALING,
                            CallSessionState.RECONNECTING,
                        )
                ) {
                    CallSessionState.CONNECTED
                } else current

            CallSessionEvent.NetworkHandoff ->
                if (current == CallSessionState.CONNECTED) CallSessionState.RECONNECTING
                else current

            CallSessionEvent.IceRecovered ->
                if (current == CallSessionState.RECONNECTING) CallSessionState.CONNECTED
                else current

            CallSessionEvent.SwitchToInstantClips ->
                if (
                    current in
                        setOf(
                            CallSessionState.CONNECTED,
                            CallSessionState.RECONNECTING,
                            CallSessionState.CONNECTING,
                        )
                ) {
                    CallSessionState.INSTANT_CLIPS
                } else current

            CallSessionEvent.ResumeLiveCall ->
                if (current == CallSessionState.INSTANT_CLIPS) CallSessionState.CONNECTED
                else current

            is CallSessionEvent.End ->
                if (current != CallSessionState.IDLE) CallSessionState.ENDED else current

            CallSessionEvent.Reset -> CallSessionState.IDLE
        }

    /** Pre-Ring ICE warm-up runs during `INCOMING_RINGING` with microphone strictly disabled. */
    fun isMicCaptureAllowed(state: CallSessionState): Boolean =
        state in
            setOf(
                CallSessionState.OUTGOING_DIALING,
                CallSessionState.CONNECTING,
                CallSessionState.CONNECTED,
                CallSessionState.RECONNECTING,
            )

    fun isRemotePlayoutAllowed(state: CallSessionState): Boolean =
        state in
            setOf(
                CallSessionState.CONNECTING,
                CallSessionState.CONNECTED,
                CallSessionState.RECONNECTING,
            )

    fun isPreRingWarmupState(state: CallSessionState): Boolean =
        state == CallSessionState.INCOMING_RINGING

    /**
     * RFC 8829 Perfect Negotiation tiebreaker: lexicographically lower UUID acts as polite peer.
     */
    fun isPolitePeer(selfAccountId: String, peerAccountId: String): Boolean =
        selfAccountId.lowercase() < peerAccountId.lowercase()
}
