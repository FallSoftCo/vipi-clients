package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.parseCanonicalUuid
import java.util.Locale

/** Daily greeting ritual time-of-day kind (`morning` `05:00–11:30`, `goodnight` `20:00–02:00`). */
enum class GreetingRitualKind(val wireName: String, val defaultSceneId: String) {
    MORNING("morning", defaultSceneId = "sunrise_bloom"),
    GOODNIGHT("goodnight", defaultSceneId = "starry_window");

    companion object {
        fun fromWire(raw: String?): GreetingRitualKind? =
            when (raw) {
                "morning",
                "good_morning" -> MORNING
                "goodnight",
                "good_night" -> GOODNIGHT
                else -> null
            }
    }
}

/** Local civil window status for Floor `+1` Daily Greeting Rituals. */
enum class ActiveRitualWindow(val wireName: String, val matchingKind: GreetingRitualKind?) {
    MORNING("morning", GreetingRitualKind.MORNING),
    GOODNIGHT("goodnight", GreetingRitualKind.GOODNIGHT),
    DISSOLVED("dissolved", null);

    val isActive: Boolean
        get() = matchingKind != null
}

/** Decrypted E2EE inner broadcast payload variants (`v1`) for Floor `+1 Broadcasts`. */
sealed interface BroadcastInnerContent {
    val wireType: String

    /** 24h photo/moment share with audience subset ID & Sender-Key rotation epoch. */
    data class CircleMoment(
        val mediaBlobId: String,
        val mediaSha256: String,
        val mimeType: String,
        val widthPx: Int,
        val heightPx: Int,
        val caption: String?,
        val thumbnailRef: String?,
    ) : BroadcastInnerContent {
        override val wireType: String = "circle_moment"
    }

    /**
     * Short calm voice broadcast (`<= 60s`, normalized `0..100` waveform samples, `24h` expiry).
     */
    data class VoicePostcard(
        val mediaBlobId: String,
        val mediaSha256: String,
        val mimeType: String,
        val durationMs: Long,
        val waveformSamples: List<Int>,
        val transcriptHint: String?,
        val mediaKeyB64: String? = null,
        val mediaAttachmentId: String? = null,
        val mediaPlaintextBytes: Long? = null,
    ) : BroadcastInnerContent {
        override val wireType: String = "voice_postcard"
    }

    /** Ephemeral text note strictly `<= 60` Unicode extended grapheme clusters (`24h` expiry). */
    data class StatusNote(
        val text: String,
        val moodEmoji: String? = null,
    ) : BroadcastInnerContent {
        override val wireType: String = "status_note"

        val graphemeCount: Int
            get() = BroadcastGraphemes.count(text)
    }

    /** Silent time-windowed Morning / Goodnight collectible greeting ritual (`< 10 KB` scene). */
    data class GreetingRitual(
        val ritualKind: GreetingRitualKind,
        val sceneId: String,
        val mirrorPoseId: String? = null,
        val note: String? = null,
        val inReplyToBroadcastId: String? = null,
    ) : BroadcastInnerContent {
        override val wireType: String = "greeting_ritual"
    }

    /** Calm weekly recap inside `+1 Broadcasts` (strictly `triggersPushAlert == false`). */
    data class SundayDigest(
        val weekStartIsoDate: String,
        val highlightsCount: Int,
        val friendDisplayNames: List<String>,
        val summaryLine: String,
    ) : BroadcastInnerContent {
        override val wireType: String = "sunday_digest"
        val triggersPushAlert: Boolean = false
        val osBadgeDelta: Int = 0
    }
}

/** Decrypted E2EE inner broadcast envelope (`v1`) after Signal Sender-Key authentication. */
data class BroadcastInnerEnvelope(
    val version: Int = BroadcastsPolicy.SCHEMA_VERSION,
    val broadcastId: String,
    val sentAtMs: Long,
    val expiresAtMs: Long,
    val audienceSubsetId: String,
    val keyEpoch: Int,
    val content: BroadcastInnerContent,
)

/**
 * Compact local reference stub (`<= 8,192` UTF-8 bytes) attaching a broadcast card preview to a
 * private 1:1 E2EE DM reply (zero public comments!).
 */
data class BroadcastDmReplyStub(
    val version: Int = BroadcastsPolicy.SCHEMA_VERSION,
    val broadcastId: String,
    val recipientPeerId: String,
    val broadcastType: String,
    val previewSnippet: String,
    val mediaBlobId: String?,
    val thumbnailBase64: String?,
    val broadcastSentAtMs: Long,
    val broadcastExpiresAtMs: Long,
    val replyText: String,
    val createdAtMs: Long,
) {
    val targetThreadKind: String = "direct_1to1"
    val allowsPublicComments: Boolean = false

    fun toCanonicalJson(): String = BroadcastsInnerCodec.encodeDmReplyStubJson(this)

    val utf8ByteLength: Int
        get() = toCanonicalJson().toByteArray(Charsets.UTF_8).size
}

/** Non-secret per-card widget item inside [WidgetBroadcastSnapshot]. */
data class WidgetBroadcastItem(
    val broadcastId: String,
    val senderDisplayName: String,
    val broadcastType: String,
    val captionPreview: String?,
    val sanitizedThumbnailFile: String?,
    val sentAtMs: Long,
    val expiresAtMs: Long,
)

/**
 * Zero-vault-key snapshot written to App Group / Glance shared container. Contains ONLY non-secret
 * display metadata, relative thumbnail filename, and expiry timestamps — cleared immediately on
 * `AccountDeletion` or expiry.
 */
data class WidgetBroadcastSnapshot(
    val version: Int = BroadcastsPolicy.SCHEMA_VERSION,
    val generatedAtMs: Long,
    val nextExpiryAtMs: Long?,
    val items: List<WidgetBroadcastItem>,
) {
    val containsVaultKeyMaterial: Boolean = false

    fun purgeExpired(nowMs: Long): WidgetBroadcastSnapshot {
        val surviving = items.filter { nowMs < it.expiresAtMs }
        return WidgetBroadcastSnapshot(
            version = version,
            generatedAtMs = nowMs,
            nextExpiryAtMs = surviving.minOfOrNull { it.expiresAtMs },
            items = surviving,
        )
    }

    fun toCanonicalJson(): String = BroadcastsInnerCodec.encodeWidgetSnapshotJson(this)

    companion object {
        fun empty(nowMs: Long): WidgetBroadcastSnapshot =
            WidgetBroadcastSnapshot(
                version = BroadcastsPolicy.SCHEMA_VERSION,
                generatedAtMs = nowMs,
                nextExpiryAtMs = null,
                items = emptyList(),
            )
    }
}

/** Pure-core codec and validator for decrypted inner payloads, 1:1 DM reply stubs, and widgets. */
object BroadcastsInnerCodec {
    private val ALLOWED_IMAGE_MIMES =
        setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/avif")
    private val ALLOWED_AUDIO_MIMES =
        setOf(
            "audio/ogg",
            "audio/opus",
            "audio/mp4",
            "audio/x-m4a",
            "audio/aac",
            "audio/x-caf",
        )
    private val CURATED_RITUAL_SCENES =
        setOf(
            "sunrise_bloom",
            "steaming_matcha",
            "gentle_rain",
            "paper_lanterns",
            "starry_window",
            "fireflies",
        )
    private val SAFE_THUMBNAIL_FILE_REGEX = Regex("^[A-Za-z0-9_.-]{1,128}$")
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val URL_SUBSTRING_REGEX = Regex("(?i)(?:https?://|www\\.)")

    private val FORBIDDEN_WIDGET_SECRET_KEYS =
        setOf(
            "vault_key",
            "sqlcipher_key",
            "sender_key",
            "distribution_key",
            "chain_key",
            "private_key",
            "identity_key",
            "ciphertext",
            "sealed_header",
            "access_token",
            "refresh_token",
            "sender_id",
            "sender_device_id",
            "media_sha256",
        )

    private val ALLOWED_WIDGET_ROOT_KEYS =
        setOf(
            "version",
            "generated_at_ms",
            "next_expiry_at_ms",
            "contains_vault_key_material",
            "items",
        )
    private val ALLOWED_WIDGET_ITEM_KEYS =
        setOf(
            "broadcast_id",
            "sender_display_name",
            "broadcast_type",
            "caption_preview",
            "sanitized_thumbnail_file",
            "sent_at_ms",
            "expires_at_ms",
        )

    /**
     * Live-typing `StatusNote` sanitizer: preserves spaces while replacing line breaks/tabs with
     * spaces, stripping control/BiDi characters, and capping at `<= 60` grapheme clusters.
     */
    fun truncateStatusNoteDraft(raw: String): String {
        val clean = BroadcastGraphemes.sanitizeSingleLineDraft(raw)
        return BroadcastGraphemes.truncate(clean, BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES)
    }

    /** Deterministically sanitizes and truncates a `StatusNote` to `<= 60` grapheme clusters. */
    fun truncateStatusNote(raw: String): String {
        val clean = BroadcastGraphemes.sanitizeSingleLine(raw)
        return BroadcastGraphemes.truncate(clean, BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES)
    }

    /** Strictly validates a `StatusNote` (`1..60` Unicode extended grapheme clusters). */
    fun validateStatusNote(
        rawText: String,
        moodEmoji: String? = null,
    ): BroadcastCodecResult<BroadcastInnerContent.StatusNote> {
        val clean = BroadcastGraphemes.sanitizeSingleLine(rawText)
        if (clean.isEmpty()) return BroadcastCodecResult.Err("empty_status_note")
        val graphemes = BroadcastGraphemes.count(clean)
        if (graphemes > BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES) {
            return BroadcastCodecResult.Err("status_note_too_long")
        }
        val cleanEmoji =
            if (moodEmoji != null) {
                val trimmed = BroadcastGraphemes.sanitizeSingleLine(moodEmoji)
                if (trimmed.isEmpty() || BroadcastGraphemes.count(trimmed) != 1) {
                    return BroadcastCodecResult.Err("invalid_mood_emoji")
                }
                trimmed
            } else {
                null
            }
        return BroadcastCodecResult.Ok(BroadcastInnerContent.StatusNote(clean, cleanEmoji))
    }

    fun sanitizeThumbnailFilename(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (!SAFE_THUMBNAIL_FILE_REGEX.matches(trimmed)) return null
        if (trimmed == "." || trimmed == ".." || ".." in trimmed) return null
        return trimmed
    }

    fun validateEnvelope(
        envelope: BroadcastInnerEnvelope
    ): BroadcastCodecResult<BroadcastInnerEnvelope> {
        if (envelope.version != BroadcastsPolicy.SCHEMA_VERSION) {
            return BroadcastCodecResult.Err("unsupported_inner_version")
        }
        val cleanBid =
            parseCanonicalUuid(envelope.broadcastId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        if (envelope.sentAtMs <= 0L) return BroadcastCodecResult.Err("invalid_sent_at")
        val ttlMs = envelope.expiresAtMs - envelope.sentAtMs
        if (
            ttlMs < BroadcastsPolicy.MIN_BROADCAST_TTL_MS ||
                ttlMs > BroadcastsPolicy.MAX_BROADCAST_TTL_MS
        ) {
            return BroadcastCodecResult.Err("invalid_inner_expiry")
        }
        if (!BroadcastsPolicy.isValidDistributionId(envelope.audienceSubsetId)) {
            return BroadcastCodecResult.Err("invalid_audience_subset_id")
        }
        if (envelope.keyEpoch < 1) return BroadcastCodecResult.Err("invalid_key_epoch")
        val validContent =
            when (val c = validateContent(envelope.content)) {
                is BroadcastCodecResult.Err -> return c
                is BroadcastCodecResult.Ok -> c.value
            }
        return BroadcastCodecResult.Ok(
            envelope.copy(broadcastId = cleanBid, content = validContent)
        )
    }

    private fun validateContent(
        content: BroadcastInnerContent
    ): BroadcastCodecResult<BroadcastInnerContent> =
        when (content) {
            is BroadcastInnerContent.CircleMoment -> validateCircleMoment(content)
            is BroadcastInnerContent.VoicePostcard -> validateVoicePostcard(content)
            is BroadcastInnerContent.StatusNote ->
                validateStatusNote(content.text, content.moodEmoji)
            is BroadcastInnerContent.GreetingRitual -> validateGreetingRitual(content)
            is BroadcastInnerContent.SundayDigest -> validateSundayDigest(content)
        }

    private fun validateCircleMoment(
        m: BroadcastInnerContent.CircleMoment
    ): BroadcastCodecResult<BroadcastInnerContent.CircleMoment> {
        val blobId =
            parseCanonicalUuid(m.mediaBlobId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
        val sha = m.mediaSha256.lowercase(Locale.ROOT)
        if (!BroadcastsPolicy.isValidSha256Hex(sha)) {
            return BroadcastCodecResult.Err("invalid_media_sha256")
        }
        val mime = m.mimeType.trim().lowercase(Locale.ROOT)
        if (mime !in ALLOWED_IMAGE_MIMES) return BroadcastCodecResult.Err("invalid_moment_mime")
        if (m.widthPx !in 1..8_192 || m.heightPx !in 1..8_192) {
            return BroadcastCodecResult.Err("invalid_moment_dimensions")
        }
        val cleanCaption =
            m.caption?.let { raw ->
                val c = BroadcastGraphemes.sanitizeSingleLine(raw)
                if (BroadcastGraphemes.count(c) > BroadcastsPolicy.MAX_CAPTION_GRAPHEMES) {
                    return BroadcastCodecResult.Err("moment_caption_too_long")
                }
                c.ifEmpty { null }
            }
        val cleanThumb =
            if (m.thumbnailRef != null) {
                sanitizeThumbnailFilename(m.thumbnailRef)
                    ?: return BroadcastCodecResult.Err("invalid_thumbnail_ref")
            } else {
                null
            }
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.CircleMoment(
                mediaBlobId = blobId,
                mediaSha256 = sha,
                mimeType = mime,
                widthPx = m.widthPx,
                heightPx = m.heightPx,
                caption = cleanCaption,
                thumbnailRef = cleanThumb,
            )
        )
    }

    private fun validateVoicePostcard(
        v: BroadcastInnerContent.VoicePostcard
    ): BroadcastCodecResult<BroadcastInnerContent.VoicePostcard> {
        val blobId =
            parseCanonicalUuid(v.mediaBlobId)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
        val sha = v.mediaSha256.lowercase(Locale.ROOT)
        if (!BroadcastsPolicy.isValidSha256Hex(sha)) {
            return BroadcastCodecResult.Err("invalid_media_sha256")
        }
        val mime = v.mimeType.trim().lowercase(Locale.ROOT)
        if (mime !in ALLOWED_AUDIO_MIMES) return BroadcastCodecResult.Err("invalid_voice_mime")
        if (v.durationMs < 1L) return BroadcastCodecResult.Err("invalid_voice_duration")
        if (v.durationMs > BroadcastsPolicy.MAX_VOICE_POSTCARD_DURATION_MS) {
            return BroadcastCodecResult.Err("voice_postcard_duration_exceeded")
        }
        if (
            v.waveformSamples.isEmpty() ||
                v.waveformSamples.size > BroadcastsPolicy.MAX_VOICE_WAVEFORM_SAMPLES ||
                v.waveformSamples.any { it !in 0..100 }
        ) {
            return BroadcastCodecResult.Err("invalid_waveform_samples")
        }
        val cleanTranscript =
            v.transcriptHint?.let { raw ->
                val c = BroadcastGraphemes.sanitizeSingleLine(raw)
                if (BroadcastGraphemes.count(c) > BroadcastsPolicy.MAX_VOICE_TRANSCRIPT_GRAPHEMES) {
                    return BroadcastCodecResult.Err("voice_transcript_too_long")
                }
                c.ifEmpty { null }
            }
        val cleanKeyB64 =
            v.mediaKeyB64
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { encoded ->
                    val decoded = BroadcastsPolicy.decodeStrictBase64(encoded)
                    if (decoded == null || decoded.size != 32) {
                        return BroadcastCodecResult.Err("invalid_media_key")
                    }
                    encoded
                }
        val cleanAttachmentId =
            v.mediaAttachmentId
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { raw ->
                    parseCanonicalUuid(raw)?.toString()
                        ?: return BroadcastCodecResult.Err("invalid_media_attachment_id")
                }
        val cleanPlaintextBytes =
            v.mediaPlaintextBytes?.let { bytes ->
                if (bytes !in 1L..33_554_432L) {
                    return BroadcastCodecResult.Err("invalid_media_plaintext_bytes")
                }
                bytes
            }
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.VoicePostcard(
                mediaBlobId = blobId,
                mediaSha256 = sha,
                mimeType = mime,
                durationMs = v.durationMs,
                waveformSamples = v.waveformSamples.toList(),
                transcriptHint = cleanTranscript,
                mediaKeyB64 = cleanKeyB64,
                mediaAttachmentId = cleanAttachmentId,
                mediaPlaintextBytes = cleanPlaintextBytes,
            )
        )
    }

    private fun validateGreetingRitual(
        g: BroadcastInnerContent.GreetingRitual
    ): BroadcastCodecResult<BroadcastInnerContent.GreetingRitual> {
        val rawScene = g.sceneId.trim().lowercase(Locale.ROOT)
        if (rawScene.isEmpty()) return BroadcastCodecResult.Err("invalid_ritual_scene")
        val resolvedScene =
            if (rawScene in CURATED_RITUAL_SCENES) rawScene else g.ritualKind.defaultSceneId
        val cleanPose =
            if (g.mirrorPoseId != null) {
                if (!BroadcastsPolicy.isValidKindSlug(g.mirrorPoseId)) {
                    return BroadcastCodecResult.Err("invalid_mirror_pose_id")
                }
                g.mirrorPoseId
            } else {
                null
            }
        val cleanNote =
            g.note?.let { raw ->
                val c = BroadcastGraphemes.sanitizeSingleLine(raw)
                if (URL_SUBSTRING_REGEX.containsMatchIn(c)) {
                    return BroadcastCodecResult.Err("ritual_note_url_forbidden")
                }
                if (BroadcastGraphemes.count(c) > BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES) {
                    return BroadcastCodecResult.Err("ritual_note_too_long")
                }
                c.ifEmpty { null }
            }
        val cleanReplyTo =
            if (g.inReplyToBroadcastId != null) {
                parseCanonicalUuid(g.inReplyToBroadcastId)?.toString()
                    ?: return BroadcastCodecResult.Err("invalid_reply_to_broadcast_id")
            } else {
                null
            }
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.GreetingRitual(
                ritualKind = g.ritualKind,
                sceneId = resolvedScene,
                mirrorPoseId = cleanPose,
                note = cleanNote,
                inReplyToBroadcastId = cleanReplyTo,
            )
        )
    }

    private fun validateSundayDigest(
        d: BroadcastInnerContent.SundayDigest
    ): BroadcastCodecResult<BroadcastInnerContent.SundayDigest> {
        if (!ISO_DATE_REGEX.matches(d.weekStartIsoDate)) {
            return BroadcastCodecResult.Err("invalid_digest_week")
        }
        if (d.highlightsCount !in 0..100) {
            return BroadcastCodecResult.Err("invalid_digest_highlights_count")
        }
        if (d.friendDisplayNames.size > 12) {
            return BroadcastCodecResult.Err("too_many_digest_friends")
        }
        val cleanNames =
            d.friendDisplayNames.mapNotNull { raw ->
                BroadcastGraphemes.truncate(BroadcastGraphemes.sanitizeSingleLine(raw), 32)
                    .ifEmpty { null }
            }
        val cleanSummary = BroadcastGraphemes.sanitizeSingleLine(d.summaryLine)
        if (
            cleanSummary.isEmpty() ||
                BroadcastGraphemes.count(cleanSummary) >
                    BroadcastsPolicy.MAX_VOICE_TRANSCRIPT_GRAPHEMES
        ) {
            return BroadcastCodecResult.Err("invalid_digest_summary")
        }
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.SundayDigest(
                weekStartIsoDate = d.weekStartIsoDate,
                highlightsCount = d.highlightsCount,
                friendDisplayNames = cleanNames,
                summaryLine = cleanSummary,
            )
        )
    }

    fun encodeInnerEnvelopeJson(envelope: BroadcastInnerEnvelope): String {
        val contentObj =
            when (val c = envelope.content) {
                is BroadcastInnerContent.CircleMoment ->
                    BroadcastJson.ObjVal(
                        mapOf(
                            "type" to BroadcastJson.StrVal(c.wireType),
                            "media_blob_id" to BroadcastJson.StrVal(c.mediaBlobId),
                            "media_sha256" to BroadcastJson.StrVal(c.mediaSha256),
                            "mime_type" to BroadcastJson.StrVal(c.mimeType),
                            "width_px" to BroadcastJson.IntVal(c.widthPx.toLong()),
                            "height_px" to BroadcastJson.IntVal(c.heightPx.toLong()),
                            "caption" to
                                (c.caption?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                            "thumbnail_ref" to
                                (c.thumbnailRef?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                        )
                    )
                is BroadcastInnerContent.VoicePostcard ->
                    BroadcastJson.ObjVal(
                        buildMap {
                            put("type", BroadcastJson.StrVal(c.wireType))
                            put("media_blob_id", BroadcastJson.StrVal(c.mediaBlobId))
                            put("media_sha256", BroadcastJson.StrVal(c.mediaSha256))
                            put("mime_type", BroadcastJson.StrVal(c.mimeType))
                            put("duration_ms", BroadcastJson.IntVal(c.durationMs))
                            put(
                                "waveform_samples",
                                BroadcastJson.ArrVal(
                                    c.waveformSamples.map { BroadcastJson.IntVal(it.toLong()) }
                                ),
                            )
                            put(
                                "transcript_hint",
                                c.transcriptHint?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null,
                            )
                            c.mediaKeyB64?.let { put("media_key_b64", BroadcastJson.StrVal(it)) }
                            c.mediaAttachmentId?.let {
                                put("media_attachment_id", BroadcastJson.StrVal(it))
                            }
                            c.mediaPlaintextBytes?.let {
                                put("media_plaintext_bytes", BroadcastJson.IntVal(it))
                            }
                        }
                    )
                is BroadcastInnerContent.StatusNote ->
                    BroadcastJson.ObjVal(
                        mapOf(
                            "type" to BroadcastJson.StrVal(c.wireType),
                            "text" to BroadcastJson.StrVal(c.text),
                            "mood_emoji" to
                                (c.moodEmoji?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                        )
                    )
                is BroadcastInnerContent.GreetingRitual ->
                    BroadcastJson.ObjVal(
                        mapOf(
                            "type" to BroadcastJson.StrVal(c.wireType),
                            "ritual_kind" to BroadcastJson.StrVal(c.ritualKind.wireName),
                            "scene_id" to BroadcastJson.StrVal(c.sceneId),
                            "mirror_pose_id" to
                                (c.mirrorPoseId?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                            "note" to (c.note?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                            "in_reply_to_broadcast_id" to
                                (c.inReplyToBroadcastId?.let(BroadcastJson::StrVal)
                                    ?: BroadcastJson.Null),
                        )
                    )
                is BroadcastInnerContent.SundayDigest ->
                    BroadcastJson.ObjVal(
                        mapOf(
                            "type" to BroadcastJson.StrVal(c.wireType),
                            "week_start_iso_date" to BroadcastJson.StrVal(c.weekStartIsoDate),
                            "highlights_count" to BroadcastJson.IntVal(c.highlightsCount.toLong()),
                            "friend_display_names" to
                                BroadcastJson.ArrVal(
                                    c.friendDisplayNames.map(BroadcastJson::StrVal)
                                ),
                            "summary_line" to BroadcastJson.StrVal(c.summaryLine),
                            "triggers_push_alert" to BroadcastJson.BoolVal(false),
                        )
                    )
            }
        return BroadcastJson.ObjVal(
                mapOf(
                    "version" to BroadcastJson.IntVal(envelope.version.toLong()),
                    "broadcast_id" to BroadcastJson.StrVal(envelope.broadcastId),
                    "sent_at_ms" to BroadcastJson.IntVal(envelope.sentAtMs),
                    "expires_at_ms" to BroadcastJson.IntVal(envelope.expiresAtMs),
                    "audience_subset_id" to BroadcastJson.StrVal(envelope.audienceSubsetId),
                    "key_epoch" to BroadcastJson.IntVal(envelope.keyEpoch.toLong()),
                    "content" to contentObj,
                )
            )
            .toCanonicalJson()
    }

    fun decodeInnerEnvelopeJson(rawJson: String): BroadcastCodecResult<BroadcastInnerEnvelope> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        val version =
            obj.entries["version"]?.strictInt()
                ?: return BroadcastCodecResult.Err("unsupported_inner_version")
        if (version != BroadcastsPolicy.SCHEMA_VERSION) {
            return BroadcastCodecResult.Err("unsupported_inner_version")
        }
        val bid =
            obj.entries["broadcast_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val sentAt =
            obj.entries["sent_at_ms"]?.strictLong()
                ?: return BroadcastCodecResult.Err("invalid_sent_at")
        val expiresAt =
            obj.entries["expires_at_ms"]?.strictLong()
                ?: return BroadcastCodecResult.Err("invalid_inner_expiry")
        val subsetId =
            obj.entries["audience_subset_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_audience_subset_id")
        val epoch =
            obj.entries["key_epoch"]?.strictInt()
                ?: return BroadcastCodecResult.Err("invalid_key_epoch")
        val contentObj =
            obj.entries["content"] as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("invalid_inner_content")
        val content =
            when (val r = decodeInnerContent(contentObj)) {
                is BroadcastCodecResult.Err -> return r
                is BroadcastCodecResult.Ok -> r.value
            }
        return validateEnvelope(
            BroadcastInnerEnvelope(
                version = version,
                broadcastId = bid,
                sentAtMs = sentAt,
                expiresAtMs = expiresAt,
                audienceSubsetId = subsetId,
                keyEpoch = epoch,
                content = content,
            )
        )
    }

    private fun decodeInnerContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        return when (obj.entries["type"]?.strictString()) {
            "circle_moment" -> decodeMomentContent(obj)
            "voice_postcard" -> decodeVoiceContent(obj)
            "status_note" -> decodeStatusContent(obj)
            "greeting_ritual" -> decodeRitualContent(obj)
            "sunday_digest" -> decodeDigestContent(obj)
            else -> BroadcastCodecResult.Err("unknown_inner_content_type")
        }
    }

    private fun decodeMomentContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        val blobId =
            obj.entries["media_blob_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
        val sha =
            obj.entries["media_sha256"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_media_sha256")
        val mime =
            obj.entries["mime_type"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_moment_mime")
        val w =
            obj.entries["width_px"]?.strictInt()
                ?: return BroadcastCodecResult.Err("invalid_moment_dimensions")
        val h =
            obj.entries["height_px"]?.strictInt()
                ?: return BroadcastCodecResult.Err("invalid_moment_dimensions")
        val caption =
            optStrOrFail(obj, "caption") ?: return BroadcastCodecResult.Err("invalid_caption")
        val thumb =
            optStrOrFail(obj, "thumbnail_ref")
                ?: return BroadcastCodecResult.Err("invalid_thumbnail_ref")
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.CircleMoment(blobId, sha, mime, w, h, caption.v, thumb.v)
        )
    }

    private fun decodeVoiceContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        val blobId =
            obj.entries["media_blob_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
        val sha =
            obj.entries["media_sha256"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_media_sha256")
        val mime =
            obj.entries["mime_type"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_voice_mime")
        val dur =
            obj.entries["duration_ms"]?.strictLong()
                ?: return BroadcastCodecResult.Err("invalid_voice_duration")
        val arr =
            (obj.entries["waveform_samples"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_waveform_samples")
        val samples = ArrayList<Int>(arr.size)
        for (s in arr) {
            val v = s.strictInt() ?: return BroadcastCodecResult.Err("invalid_waveform_samples")
            samples.add(v)
        }
        val hint =
            optStrOrFail(obj, "transcript_hint")
                ?: return BroadcastCodecResult.Err("invalid_voice_transcript")
        val mediaKey =
            optStrOrFail(obj, "media_key_b64")
                ?: return BroadcastCodecResult.Err("invalid_media_key")
        val mediaAttachmentId =
            optStrOrFail(obj, "media_attachment_id")
                ?: return BroadcastCodecResult.Err("invalid_media_attachment_id")
        val mediaPlaintextBytesRaw = obj.entries["media_plaintext_bytes"]
        val mediaPlaintextBytes =
            when (mediaPlaintextBytesRaw) {
                null,
                BroadcastJson.Null -> null
                else ->
                    mediaPlaintextBytesRaw.strictLong()
                        ?: return BroadcastCodecResult.Err("invalid_media_plaintext_bytes")
            }
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.VoicePostcard(
                mediaBlobId = blobId,
                mediaSha256 = sha,
                mimeType = mime,
                durationMs = dur,
                waveformSamples = samples,
                transcriptHint = hint.v,
                mediaKeyB64 = mediaKey.v,
                mediaAttachmentId = mediaAttachmentId.v,
                mediaPlaintextBytes = mediaPlaintextBytes,
            )
        )
    }

    private fun decodeStatusContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        val text =
            obj.entries["text"]?.strictString()
                ?: return BroadcastCodecResult.Err("empty_status_note")
        val emoji =
            optStrOrFail(obj, "mood_emoji") ?: return BroadcastCodecResult.Err("invalid_mood_emoji")
        return validateStatusNote(text, emoji.v)
    }

    private fun decodeRitualContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        val kind =
            GreetingRitualKind.fromWire(obj.entries["ritual_kind"]?.strictString())
                ?: return BroadcastCodecResult.Err("invalid_ritual_kind")
        val scene =
            obj.entries["scene_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_ritual_scene")
        val pose =
            optStrOrFail(obj, "mirror_pose_id")
                ?: return BroadcastCodecResult.Err("invalid_mirror_pose_id")
        val note =
            optStrOrFail(obj, "note") ?: return BroadcastCodecResult.Err("invalid_ritual_note")
        val replyTo =
            optStrOrFail(obj, "in_reply_to_broadcast_id")
                ?: return BroadcastCodecResult.Err("invalid_reply_to_broadcast_id")
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.GreetingRitual(kind, scene, pose.v, note.v, replyTo.v)
        )
    }

    private fun decodeDigestContent(
        obj: BroadcastJson.ObjVal
    ): BroadcastCodecResult<BroadcastInnerContent> {
        if ("triggers_push_alert" in obj.entries) {
            val push =
                obj.entries["triggers_push_alert"]?.strictBool()
                    ?: return BroadcastCodecResult.Err("sunday_digest_push_forbidden")
            if (push) return BroadcastCodecResult.Err("sunday_digest_push_forbidden")
        }
        val week =
            obj.entries["week_start_iso_date"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_digest_week")
        val count =
            obj.entries["highlights_count"]?.strictInt()
                ?: return BroadcastCodecResult.Err("invalid_digest_highlights_count")
        val arr =
            (obj.entries["friend_display_names"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_digest_friends")
        val names = ArrayList<String>(arr.size)
        for (item in arr) {
            val s = item.strictString() ?: return BroadcastCodecResult.Err("invalid_digest_friends")
            names.add(s)
        }
        val summary =
            obj.entries["summary_line"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_digest_summary")
        return BroadcastCodecResult.Ok(
            BroadcastInnerContent.SundayDigest(week, count, names, summary)
        )
    }

    fun encodeDmReplyStubJson(stub: BroadcastDmReplyStub): String =
        BroadcastJson.ObjVal(
                mapOf(
                    "version" to BroadcastJson.IntVal(stub.version.toLong()),
                    "target_thread_kind" to BroadcastJson.StrVal(stub.targetThreadKind),
                    "allows_public_comments" to BroadcastJson.BoolVal(false),
                    "broadcast_id" to BroadcastJson.StrVal(stub.broadcastId),
                    "recipient_peer_id" to BroadcastJson.StrVal(stub.recipientPeerId),
                    "broadcast_type" to BroadcastJson.StrVal(stub.broadcastType),
                    "preview_snippet" to BroadcastJson.StrVal(stub.previewSnippet),
                    "media_blob_id" to
                        (stub.mediaBlobId?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                    "thumbnail_base64" to
                        (stub.thumbnailBase64?.let(BroadcastJson::StrVal) ?: BroadcastJson.Null),
                    "broadcast_sent_at_ms" to BroadcastJson.IntVal(stub.broadcastSentAtMs),
                    "broadcast_expires_at_ms" to BroadcastJson.IntVal(stub.broadcastExpiresAtMs),
                    "reply_text" to BroadcastJson.StrVal(stub.replyText),
                    "created_at_ms" to BroadcastJson.IntVal(stub.createdAtMs),
                )
            )
            .toCanonicalJson()

    fun encodeWidgetSnapshotJson(snapshot: WidgetBroadcastSnapshot): String =
        BroadcastJson.ObjVal(
                mapOf(
                    "version" to BroadcastJson.IntVal(snapshot.version.toLong()),
                    "generated_at_ms" to BroadcastJson.IntVal(snapshot.generatedAtMs),
                    "next_expiry_at_ms" to
                        (snapshot.nextExpiryAtMs?.let(BroadcastJson::IntVal) ?: BroadcastJson.Null),
                    "contains_vault_key_material" to BroadcastJson.BoolVal(false),
                    "items" to
                        BroadcastJson.ArrVal(
                            snapshot.items.map { item ->
                                BroadcastJson.ObjVal(
                                    mapOf(
                                        "broadcast_id" to BroadcastJson.StrVal(item.broadcastId),
                                        "sender_display_name" to
                                            BroadcastJson.StrVal(item.senderDisplayName),
                                        "broadcast_type" to
                                            BroadcastJson.StrVal(item.broadcastType),
                                        "caption_preview" to
                                            (item.captionPreview?.let(BroadcastJson::StrVal)
                                                ?: BroadcastJson.Null),
                                        "sanitized_thumbnail_file" to
                                            (item.sanitizedThumbnailFile?.let(BroadcastJson::StrVal)
                                                ?: BroadcastJson.Null),
                                        "sent_at_ms" to BroadcastJson.IntVal(item.sentAtMs),
                                        "expires_at_ms" to BroadcastJson.IntVal(item.expiresAtMs),
                                    )
                                )
                            }
                        ),
                )
            )
            .toCanonicalJson()

    internal fun checkWidgetJsonSafety(obj: BroadcastJson.ObjVal, isRoot: Boolean): String? {
        val allowed = if (isRoot) ALLOWED_WIDGET_ROOT_KEYS else ALLOWED_WIDGET_ITEM_KEYS
        for (key in obj.entries.keys) {
            if (key.lowercase(Locale.ROOT) in FORBIDDEN_WIDGET_SECRET_KEYS) {
                return "widget_secret_material_forbidden"
            }
            if (key !in allowed) return "unexpected_widget_field"
        }
        return null
    }

    private data class OptStr(val v: String?)

    private fun optStrOrFail(obj: BroadcastJson.ObjVal, key: String): OptStr? {
        val v = obj.entries[key] ?: return OptStr(null)
        if (v is BroadcastJson.Null) return OptStr(null)
        val s = v.strictString() ?: return null
        return OptStr(s)
    }
}
