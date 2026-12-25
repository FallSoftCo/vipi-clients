package co.fallsoft.vipi.sounds

import co.fallsoft.vipi.chat.CollabJsonValue
import java.util.Locale

/**
 * Canonical constants shared with Swift `VipiCore` via `qa/protocol/custom-sounds-vectors-v1.json`.
 */
object CustomSoundsPolicy {
    const val MANIFEST_VERSION: Int = 1
    val DEFAULT_GLOBAL_POLICY: CustomSoundGlobalPolicy =
        CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS
    const val MIN_DURATION_MS: Long = 1L
    const val MAX_DURATION_MS: Long = 5_000L
    const val MAX_PAYLOAD_BYTES: Long = 262_144L
    const val TARGET_LOUDNESS_LUFS: Double = -16.0
    const val TRUE_PEAK_CEILING_DBTP: Double = -1.0
    const val MAX_LINEAR_PEAK: Double = 0.89125
    const val SILENCE_FLOOR_LUFS: Double = -60.0
    const val FADE_IN_MS: Int = 50
    const val FADE_OUT_MS: Int = 20
    const val BURST_COOLDOWN_MS: Long = 15_000L
    const val MANIFEST_MAX_AGE_MS: Long = 90L * 24L * 60L * 60L * 1000L
    const val FUTURE_CLOCK_SKEW_TOLERANCE_MS: Long = 300_000L
    const val MAX_FILENAME_LENGTH: Int = 64
    const val ANDROID_MAX_ROTATIONS_PER_24H: Int = 2
    const val ANDROID_ROTATION_WINDOW_MS: Long = 24L * 60L * 60L * 1000L
    const val ANDROID_MAX_DYNAMIC_CHANNELS: Int = 16
    const val ANDROID_DEFAULT_MESSAGE_CHANNEL_ID: String = "vipi_messages_alerts"
    const val ANDROID_DEFAULT_CALL_ME_CHANNEL_ID: String = "vipi_call_me_alerts"
    const val ANDROID_DEFAULT_GROUP_CHANNEL_ID: String = "vipi_groups_alerts"
    const val WIRE_FIELD_NAME: String = "notification_sound"
    const val IOS_MAX_CACHED_SOUNDS: Int = 20
    const val IOS_MAX_CACHE_BYTES: Long = 5L * 1024L * 1024L
    const val ANDROID_MAX_CACHED_SOUNDS: Int = 20
    const val ANDROID_MAX_CACHE_BYTES: Long = 5L * 1024L * 1024L
    val DEVICE_RECOVERY_WIPE_VAULT_KINDS: List<String> =
        listOf(
            "custom-sound-sent",
            "custom-sound-burst",
            "custom-sound-channels",
            "custom-sound-manifest",
            "custom-sound-blob",
        )
}

enum class CustomSoundGlobalPolicy(val wireName: String) {
    ALLOW_TRUSTED_FRIENDS("allow_trusted_friends"),
    ASK_PER_FRIEND("ask_per_friend"),
    ALWAYS_DEFAULT("always_default");

    companion object {
        fun fromWireName(raw: String): CustomSoundGlobalPolicy? = entries.firstOrNull {
            it.wireName == raw.lowercase(Locale.ROOT)
        }
    }
}

enum class CustomSoundPeerOverride(val wireName: String) {
    INHERIT("inherit"),
    ALLOW("allow"),
    MUTE_CUSTOM_USE_DEFAULT("mute_custom_use_default"),
    SILENT("silent");

    companion object {
        fun fromWireName(raw: String): CustomSoundPeerOverride? = entries.firstOrNull {
            it.wireName == raw.lowercase(Locale.ROOT)
        }
    }
}

enum class CustomSoundSlot(val wireName: String) {
    MESSAGE("message"),
    CALL_ME("call_me"),
    GROUP("group");

    companion object {
        fun fromWireName(raw: String): CustomSoundSlot? = entries.firstOrNull {
            it.wireName == raw.lowercase(Locale.ROOT)
        }
    }
}

enum class CustomSoundPlaybackAction(val wireName: String) {
    PLAY_CUSTOM("play_custom"),
    FALLBACK_DEFAULT("fallback_default"),
    SILENT("silent"),
}

enum class CustomSoundGcTrigger(val wireName: String) {
    PEER_DELETED("peer_deleted"),
    PEER_BLOCKED("peer_blocked"),
    SOUND_RESET("sound_reset"),
    ACCOUNT_ERASURE("account_erasure");

    companion object {
        fun fromWireName(raw: String): CustomSoundGcTrigger? = entries.firstOrNull {
            it.wireName == raw.lowercase(Locale.ROOT)
        }
    }
}

/** E2EE `custom_sound` v1 wire manifest carried strictly inside encrypted Signal/MLS payloads. */
data class CustomSoundManifest(
    val version: Int = CustomSoundsPolicy.MANIFEST_VERSION,
    val slot: CustomSoundSlot,
    val mediaId: String,
    val sha256: String,
    val durationMs: Long,
    val byteLength: Long,
    val mimeType: String,
    val updatedAtMs: Long,
    val removed: Boolean = false,
)

data class CustomSoundManifestDecodeResult(
    val manifest: CustomSoundManifest?,
    val errorReason: String?,
)

data class CustomSoundManifestUpdateDecision(val accepted: Boolean, val reason: String)

data class PushPrivacyCheckResult(
    val isPrivacySafe: Boolean,
    val leakedFields: List<String>,
    val reason: String?,
)

data class SoundContainerValidationResult(
    val valid: Boolean,
    val canonicalMime: String?,
    val canonicalExtension: String?,
    val rejectedReason: String?,
)

data class CustomSoundEvaluationContext(
    val eventSlot: CustomSoundSlot,
    val entityId: String,
    val globalPolicy: CustomSoundGlobalPolicy = CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY,
    val peerOverride: CustomSoundPeerOverride = CustomSoundPeerOverride.INHERIT,
    val isSignedIn: Boolean = true,
    val isGuest: Boolean = false,
    val isTrustedSender: Boolean = true,
    val isMessageRequest: Boolean = false,
    val isBlocked: Boolean = false,
    val hasUnreviewedIdentityChange: Boolean = false,
    val isChatMuted: Boolean = false,
    val isDowntimeActive: Boolean = false,
    val isEtiquetteQuietWindow: Boolean = false,
    val isOsDndActive: Boolean = false,
    val nowMs: Long,
    val lastCustomPlayAtMs: Long? = null,
    val burstCooldownMs: Long = CustomSoundsPolicy.BURST_COOLDOWN_MS,
    val manifest: CustomSoundManifest? = null,
    val verifiedBlobSha256: String? = null,
    val verifiedBlobBytes: Long? = null,
    val isLocalAssetReady: Boolean = false,
)

data class CustomSoundPlaybackDecision(
    val action: CustomSoundPlaybackAction,
    val reason: String,
    val resolvedMediaId: String?,
    val updatedLastCustomPlayAtMs: Long?,
)

data class AndroidSoundChannelRecord(
    val channelId: String,
    val slot: CustomSoundSlot,
    val entityId: String,
    val soundSha256: String,
    val createdAtMs: Long,
    val lastUsedAtMs: Long,
    val userModifiedOsSettings: Boolean = false,
)

data class AndroidChannelRegistryState(
    val activeChannels: List<AndroidSoundChannelRecord> = emptyList(),
    val rotationHistory: Map<String, List<Long>> = emptyMap(),
)

data class AndroidChannelResolution(
    val resolvedChannelId: String,
    val usedFallbackDefault: Boolean,
    val createdChannelId: String?,
    val deletedChannelIds: List<String>,
    val rotationsUsedInWindow: Int,
    val remainingRotationBudget: Int,
    val reason: String,
    val updatedState: AndroidChannelRegistryState,
)

data class AndroidChannelGcResult(
    val deletedChannelIds: List<String>,
    val updatedState: AndroidChannelRegistryState,
)

internal object CustomSoundManifestCodec {
    fun validate(manifest: CustomSoundManifest): String? {
        if (manifest.version != CustomSoundsPolicy.MANIFEST_VERSION) return "unsupported_version"
        if (manifest.updatedAtMs <= 0L) return "invalid_timestamp"
        if (manifest.removed) {
            val clean =
                manifest.mediaId.isEmpty() &&
                    manifest.sha256.isEmpty() &&
                    manifest.durationMs == 0L &&
                    manifest.byteLength == 0L
            return if (clean) null else "invalid_tombstone"
        }
        return when {
            !CustomSoundsCore.isValidMediaId(manifest.mediaId) -> "invalid_media_id"
            !CustomSoundsCore.isValidLowercaseSha256(manifest.sha256) -> "invalid_sha256"
            manifest.durationMs < CustomSoundsPolicy.MIN_DURATION_MS -> "invalid_duration"
            manifest.durationMs > CustomSoundsPolicy.MAX_DURATION_MS -> "duration_too_long"
            manifest.byteLength <= 0L -> "invalid_byte_length"
            manifest.byteLength > CustomSoundsPolicy.MAX_PAYLOAD_BYTES -> "payload_too_large"
            CustomSoundsCore.normalizeCanonicalAudioMime(manifest.mimeType) == null ->
                "unsupported_mime"
            else -> null
        }
    }

    fun encode(manifest: CustomSoundManifest): String? {
        if (validate(manifest) != null) return null
        val mime =
            if (manifest.removed) ""
            else CustomSoundsCore.normalizeCanonicalAudioMime(manifest.mimeType) ?: return null
        return CollabJsonValue.Obj(
                mapOf(
                    "byteLength" to CollabJsonValue.IntNum(manifest.byteLength),
                    "durationMs" to CollabJsonValue.IntNum(manifest.durationMs),
                    "mediaId" to CollabJsonValue.Str(manifest.mediaId),
                    "mimeType" to CollabJsonValue.Str(mime),
                    "removed" to CollabJsonValue.Bool(manifest.removed),
                    "sha256" to CollabJsonValue.Str(manifest.sha256),
                    "slot" to CollabJsonValue.Str(manifest.slot.wireName),
                    "updatedAtMs" to CollabJsonValue.IntNum(manifest.updatedAtMs),
                    "version" to CollabJsonValue.IntNum(manifest.version.toLong()),
                )
            )
            .toCanonicalJson()
    }

    fun decode(rawJson: String): CustomSoundManifestDecodeResult {
        val e =
            (CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj)?.entries
                ?: return CustomSoundManifestDecodeResult(null, "malformed_json")
        val ver =
            e["version"]?.asLongOrNull()
                ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        if (ver != CustomSoundsPolicy.MANIFEST_VERSION.toLong()) {
            return CustomSoundManifestDecodeResult(null, "unsupported_version")
        }
        val slotRaw =
            e["slot"]?.asStringOrNull()
                ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val slot =
            CustomSoundSlot.fromWireName(slotRaw)
                ?: return CustomSoundManifestDecodeResult(null, "invalid_slot")
        val updated =
            e["updatedAtMs"]?.asLongOrNull()
                ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val removed = e["removed"]?.asBoolOrNull() ?: false
        fun strField(k: String): String? =
            e[k]?.asStringOrNull() ?: if (removed && k !in e) "" else null
        fun longField(k: String): Long? =
            e[k]?.asLongOrNull() ?: if (removed && k !in e) 0L else null
        val mediaId =
            strField("mediaId") ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val sha256 =
            strField("sha256") ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val dur =
            longField("durationMs") ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val bytes =
            longField("byteLength") ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val rawMime =
            strField("mimeType") ?: return CustomSoundManifestDecodeResult(null, "missing_field")
        val mime =
            if (removed) "" else CustomSoundsCore.normalizeCanonicalAudioMime(rawMime) ?: rawMime
        val candidate =
            CustomSoundManifest(
                ver.toInt(),
                slot,
                mediaId,
                sha256,
                dur,
                bytes,
                mime,
                updated,
                removed,
            )
        val err = validate(candidate)
        return if (err == null) CustomSoundManifestDecodeResult(candidate, null)
        else CustomSoundManifestDecodeResult(null, err)
    }

    fun shouldAcceptUpdate(
        current: CustomSoundManifest?,
        incoming: CustomSoundManifest,
        nowMs: Long,
    ): CustomSoundManifestUpdateDecision {
        validate(incoming)?.let {
            return CustomSoundManifestUpdateDecision(false, it)
        }
        if (incoming.updatedAtMs > nowMs + CustomSoundsPolicy.FUTURE_CLOCK_SKEW_TOLERANCE_MS) {
            return CustomSoundManifestUpdateDecision(false, "future_timestamp")
        }
        val expired =
            !incoming.removed &&
                nowMs > incoming.updatedAtMs &&
                (nowMs - incoming.updatedAtMs) > CustomSoundsPolicy.MANIFEST_MAX_AGE_MS
        return when {
            expired -> CustomSoundManifestUpdateDecision(false, "manifest_expired")
            current != null && incoming.slot != current.slot ->
                CustomSoundManifestUpdateDecision(false, "slot_mismatch")
            current != null && incoming.updatedAtMs <= current.updatedAtMs ->
                CustomSoundManifestUpdateDecision(false, "stale_manifest_revision")
            else ->
                CustomSoundManifestUpdateDecision(
                    true,
                    if (incoming.removed) "accepted_tombstone" else "accepted",
                )
        }
    }
}
