package co.fallsoft.vipi.sounds

import java.security.MessageDigest
import java.util.Locale

/**
 * Pure JVM policy engine, Hard Safety Silencer Matrix, container/manifest validator, and Android
 * `NotificationChannel` rolling-24h rotation budget manager for Phase 3 Custom Notification Sounds.
 */
object CustomSoundsCore {
    private val WINDOWS_RESERVED_NAMES =
        ("CON,PRN,AUX,NUL,COM1,COM2,COM3,COM4,COM5,COM6,COM7,COM8,COM9," +
                "LPT1,LPT2,LPT3,LPT4,LPT5,LPT6,LPT7,LPT8,LPT9")
            .split(',')
            .toSet()

    private val EXECUTABLE_EXTENSIONS =
        ("exe,dll,bat,cmd,com,msi,ps1,sh,bash,zsh,apk,dex,so,dylib,app,dmg,pkg,deb,rpm," +
                "jar,class,js,mjs,cjs,vbs,wsf,hta,scr,pif,cpl,lnk")
            .split(',')
            .toSet()

    private val ILLEGAL_FILENAME_CHARS = setOf('<', '>', ':', '"', '|', '?', '*')

    private val ALLOWED_OUTER_PUSH_KEYS =
        ("aps,mutable-content,content-available,envelope,envelope_id,ciphertext," +
                "wake_token,wake_bucket,version")
            .split(',')
            .toSet()

    private fun rejectContainer(reason: String) =
        SoundContainerValidationResult(false, null, null, reason)

    fun shouldStripVaultKindFromBackup(kind: String): Boolean = kind.startsWith("custom-sound-")

    fun sha256Hex(utf8Text: String): String {
        val digest =
            MessageDigest.getInstance("SHA-256").digest(utf8Text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }

    fun isValidLowercaseSha256(raw: String): Boolean =
        raw.length == 64 && raw.all { it in '0'..'9' || it in 'a'..'f' }

    fun isValidMediaId(raw: String): Boolean =
        raw.length in 8..64 && raw.all { isAsciiAlphanumeric(it) || it == '_' || it == '-' }

    fun normalizeCanonicalAudioMime(raw: String?): String? =
        when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "audio/x-caf",
            "audio/caf" -> "audio/x-caf"
            "audio/ogg",
            "audio/opus" -> "audio/ogg"
            "audio/mp4",
            "audio/x-m4a",
            "audio/aac" -> "audio/mp4"
            else -> null
        }

    fun defaultAndroidChannelId(slot: CustomSoundSlot): String =
        when (slot) {
            CustomSoundSlot.MESSAGE -> CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID
            CustomSoundSlot.CALL_ME -> CustomSoundsPolicy.ANDROID_DEFAULT_CALL_ME_CHANNEL_ID
            CustomSoundSlot.GROUP -> CustomSoundsPolicy.ANDROID_DEFAULT_GROUP_CHANNEL_ID
        }

    fun deterministicAndroidChannelId(
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
    ): String? {
        val trimmedEntity = entityId.trim()
        val normalizedSha = soundSha256.trim().lowercase(Locale.ROOT)
        if (trimmedEntity.isEmpty() || !isValidLowercaseSha256(normalizedSha)) return null
        val prefix =
            when (slot) {
                CustomSoundSlot.MESSAGE -> "vipi_peer"
                CustomSoundSlot.CALL_ME -> "vipi_callme"
                CustomSoundSlot.GROUP -> "vipi_group"
            }
        return "${prefix}_${sha256Hex(trimmedEntity).take(8)}_${normalizedSha.take(8)}"
    }

    fun localCacheFilename(
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        platformExtension: String,
    ): String? {
        val trimmedEntity = entityId.trim()
        val normalizedSha = soundSha256.trim().lowercase(Locale.ROOT)
        val ext = platformExtension.trim().lowercase(Locale.ROOT)
        if (trimmedEntity.isEmpty() || !isValidLowercaseSha256(normalizedSha)) return null
        if (ext != "caf" && ext != "opus" && ext != "m4a") return null
        return "vipi_${slot.wireName}_${sha256Hex(trimmedEntity).take(8)}_${normalizedSha.take(12)}.$ext"
    }

    fun validateManifest(manifest: CustomSoundManifest): String? =
        CustomSoundManifestCodec.validate(manifest)

    fun encodeManifestJson(manifest: CustomSoundManifest): String? =
        CustomSoundManifestCodec.encode(manifest)

    fun decodeManifestJson(rawJson: String): CustomSoundManifestDecodeResult =
        CustomSoundManifestCodec.decode(rawJson)

    fun shouldAcceptManifestUpdate(
        current: CustomSoundManifest?,
        incoming: CustomSoundManifest,
        nowMs: Long,
    ): CustomSoundManifestUpdateDecision =
        CustomSoundManifestCodec.shouldAcceptUpdate(current, incoming, nowMs)

    fun validateOuterPushPayload(
        outerKeys: Collection<String>,
        apsSoundField: String?,
    ): PushPrivacyCheckResult {
        val leaked =
            outerKeys
                .map { it.trim() }
                .filter { it.isEmpty() || it.lowercase(Locale.ROOT) !in ALLOWED_OUTER_PUSH_KEYS }
                .distinct()
                .sorted()
        if (leaked.isNotEmpty()) {
            return PushPrivacyCheckResult(false, leaked, "outer_push_metadata_leak")
        }
        val snd = apsSoundField?.trim()
        if (!snd.isNullOrEmpty() && !snd.equals("default", ignoreCase = true)) {
            return PushPrivacyCheckResult(false, listOf("aps.sound"), "aps_sound_plaintext_leak")
        }
        return PushPrivacyCheckResult(true, emptyList(), null)
    }

    fun validateSoundContainer(
        filename: String,
        declaredMime: String?,
        headerBytes: ByteArray,
        byteLength: Long,
        durationMs: Long,
    ): SoundContainerValidationResult {
        validateStrictFilename(filename)?.let {
            return rejectContainer(it)
        }
        val ext = filename.substringAfterLast('.').lowercase(Locale.ROOT)
        return when {
            ext in EXECUTABLE_EXTENSIONS -> rejectContainer("executable_payload")
            durationMs < CustomSoundsPolicy.MIN_DURATION_MS -> rejectContainer("invalid_duration")
            durationMs > CustomSoundsPolicy.MAX_DURATION_MS -> rejectContainer("duration_too_long")
            byteLength <= 0L -> rejectContainer("invalid_byte_length")
            byteLength > CustomSoundsPolicy.MAX_PAYLOAD_BYTES ->
                rejectContainer("payload_too_large")
            isExecutableOrActiveHeader(headerBytes) -> rejectContainer("executable_payload")
            else -> inspectAudioContainerByExtension(ext, declaredMime, headerBytes)
        }
    }

    fun evaluatePlayback(ctx: CustomSoundEvaluationContext): CustomSoundPlaybackDecision {
        fun silent(r: String) =
            CustomSoundPlaybackDecision(
                CustomSoundPlaybackAction.SILENT,
                r,
                null,
                ctx.lastCustomPlayAtMs,
            )
        fun fallback(r: String) =
            CustomSoundPlaybackDecision(
                CustomSoundPlaybackAction.FALLBACK_DEFAULT,
                r,
                null,
                ctx.lastCustomPlayAtMs,
            )

        checkHardSilenceGates(ctx)?.let {
            return silent(it)
        }
        checkHardFallbackGates(ctx)?.let {
            return fallback(it)
        }
        val manifest = ctx.manifest ?: return fallback("no_custom_sound")
        checkManifestAndAssetGates(ctx, manifest)?.let {
            return fallback(it)
        }
        val delta = ctx.lastCustomPlayAtMs?.let { ctx.nowMs - it }
        if (
            delta != null &&
                ctx.burstCooldownMs > 0L &&
                delta in -ctx.burstCooldownMs until ctx.burstCooldownMs
        ) {
            return silent("burst_rate_limited")
        }
        return CustomSoundPlaybackDecision(
            CustomSoundPlaybackAction.PLAY_CUSTOM,
            "allowed",
            manifest.mediaId,
            ctx.nowMs,
        )
    }

    fun resolveAndroidNotificationChannel(
        state: AndroidChannelRegistryState,
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        nowMs: Long,
    ): AndroidChannelResolution {
        val defaultChannel = defaultAndroidChannelId(slot)
        val trimmedEntity = entityId.trim()
        val normalizedSha = soundSha256.trim().lowercase(Locale.ROOT)
        val candidateId =
            deterministicAndroidChannelId(slot, trimmedEntity, normalizedSha)
                ?: return fallbackChannel(defaultChannel, 0, "invalid_channel_input", state)
        val historyKey = "${slot.wireName}:$trimmedEntity"
        val recent =
            state.rotationHistory[historyKey].orEmpty().filter {
                (nowMs - it) in 0L until CustomSoundsPolicy.ANDROID_ROTATION_WINDOW_MS
            }
        val prunedState =
            AndroidChannelRegistryState(
                state.activeChannels,
                state.rotationHistory + (historyKey to recent),
            )
        val existing =
            state.activeChannels.firstOrNull { it.slot == slot && it.entityId == trimmedEntity }

        if (
            existing != null &&
                (existing.channelId == candidateId || existing.userModifiedOsSettings)
        ) {
            val refreshed =
                state.activeChannels.map {
                    if (it.channelId == existing.channelId) {
                        it.copy(lastUsedAtMs = maxOf(it.lastUsedAtMs, nowMs))
                    } else it
                }
            val reason =
                if (existing.channelId == candidateId) "reused_existing_channel"
                else "user_os_override_preserved"
            val rem =
                (CustomSoundsPolicy.ANDROID_MAX_ROTATIONS_PER_24H - recent.size).coerceAtLeast(0)
            return AndroidChannelResolution(
                existing.channelId,
                false,
                null,
                emptyList(),
                recent.size,
                rem,
                reason,
                prunedState.copy(activeChannels = refreshed),
            )
        }
        if (recent.size >= CustomSoundsPolicy.ANDROID_MAX_ROTATIONS_PER_24H) {
            return fallbackChannel(
                defaultChannel,
                recent.size,
                "rotation_budget_exhausted",
                prunedState,
            )
        }
        return allocateOrRotateChannel(
            prunedState,
            historyKey,
            recent,
            existing,
            candidateId,
            slot,
            trimmedEntity,
            normalizedSha,
            nowMs,
        )
    }

    fun collectGarbageChannels(
        state: AndroidChannelRegistryState,
        trigger: CustomSoundGcTrigger,
        entityId: String? = null,
        slot: CustomSoundSlot? = null,
    ): AndroidChannelGcResult {
        if (trigger == CustomSoundGcTrigger.ACCOUNT_ERASURE) {
            return AndroidChannelGcResult(
                state.activeChannels.map { it.channelId }.sorted(),
                AndroidChannelRegistryState(),
            )
        }
        val target = entityId?.trim().orEmpty()
        if (target.isEmpty()) return AndroidChannelGcResult(emptyList(), state)
        val remove: (AndroidSoundChannelRecord) -> Boolean = { rec ->
            rec.entityId == target &&
                (trigger != CustomSoundGcTrigger.SOUND_RESET || slot == null || rec.slot == slot)
        }
        val deleted = state.activeChannels.filter(remove).map { it.channelId }.sorted()
        return AndroidChannelGcResult(
            deleted,
            AndroidChannelRegistryState(
                state.activeChannels.filterNot(remove),
                state.rotationHistory,
            ),
        )
    }

    private fun fallbackChannel(
        defaultId: String,
        used: Int,
        reason: String,
        state: AndroidChannelRegistryState,
    ): AndroidChannelResolution {
        val rem = (CustomSoundsPolicy.ANDROID_MAX_ROTATIONS_PER_24H - used).coerceAtLeast(0)
        return AndroidChannelResolution(
            defaultId,
            true,
            null,
            emptyList(),
            used,
            rem,
            reason,
            state,
        )
    }

    private fun allocateOrRotateChannel(
        prunedState: AndroidChannelRegistryState,
        historyKey: String,
        recent: List<Long>,
        existing: AndroidSoundChannelRecord?,
        candidateId: String,
        slot: CustomSoundSlot,
        trimmedEntity: String,
        normalizedSha: String,
        nowMs: Long,
    ): AndroidChannelResolution {
        val deleted = mutableListOf<String>()
        var working = prunedState.activeChannels
        if (existing != null) {
            deleted.add(existing.channelId)
            working = working.filterNot { it.channelId == existing.channelId }
        } else if (working.size >= CustomSoundsPolicy.ANDROID_MAX_DYNAMIC_CHANNELS) {
            val victim =
                working
                    .filter { !it.userModifiedOsSettings }
                    .minWithOrNull(
                        compareBy<AndroidSoundChannelRecord> { it.lastUsedAtMs }
                            .thenBy { it.channelId }
                    )
                    ?: return fallbackChannel(
                        defaultAndroidChannelId(slot),
                        recent.size,
                        "channel_cap_exhausted",
                        prunedState,
                    )
            deleted.add(victim.channelId)
            working = working.filterNot { it.channelId == victim.channelId }
        }
        val created =
            AndroidSoundChannelRecord(
                candidateId,
                slot,
                trimmedEntity,
                normalizedSha,
                nowMs,
                nowMs,
                false,
            )
        val updatedRecent = recent + nowMs
        val rem =
            (CustomSoundsPolicy.ANDROID_MAX_ROTATIONS_PER_24H - updatedRecent.size).coerceAtLeast(0)
        val nextState =
            AndroidChannelRegistryState(
                working + created,
                prunedState.rotationHistory + (historyKey to updatedRecent),
            )
        val reason = if (existing != null) "rotated_channel" else "created_channel"
        return AndroidChannelResolution(
            candidateId,
            false,
            candidateId,
            deleted.sorted(),
            updatedRecent.size,
            rem,
            reason,
            nextState,
        )
    }

    private fun checkHardSilenceGates(ctx: CustomSoundEvaluationContext): String? =
        when {
            !ctx.isSignedIn -> "signed_out"
            ctx.isBlocked -> "blocked_peer"
            ctx.isChatMuted || ctx.peerOverride == CustomSoundPeerOverride.SILENT -> "chat_muted"
            ctx.isDowntimeActive -> "recipient_downtime"
            ctx.isEtiquetteQuietWindow -> "etiquette_quiet_window"
            ctx.isOsDndActive -> "os_dnd_active"
            else -> null
        }

    private fun checkHardFallbackGates(ctx: CustomSoundEvaluationContext): String? =
        when {
            ctx.isGuest -> "guest_mode"
            ctx.isMessageRequest -> "message_request"
            !ctx.isTrustedSender -> "untrusted_sender"
            ctx.hasUnreviewedIdentityChange -> "identity_key_changed"
            ctx.peerOverride == CustomSoundPeerOverride.MUTE_CUSTOM_USE_DEFAULT ->
                "peer_muted_custom"
            ctx.peerOverride == CustomSoundPeerOverride.INHERIT &&
                ctx.globalPolicy == CustomSoundGlobalPolicy.ALWAYS_DEFAULT ->
                "global_policy_default"
            ctx.peerOverride == CustomSoundPeerOverride.INHERIT &&
                ctx.globalPolicy == CustomSoundGlobalPolicy.ASK_PER_FRIEND ->
                "ask_per_friend_unapproved"
            else -> null
        }

    private fun checkManifestAndAssetGates(
        ctx: CustomSoundEvaluationContext,
        m: CustomSoundManifest,
    ): String? {
        if (m.removed) return "no_custom_sound"
        if (m.slot != ctx.eventSlot) return "slot_mismatch"
        validateManifest(m)?.let {
            return it
        }
        if (
            ctx.nowMs > m.updatedAtMs &&
                (ctx.nowMs - m.updatedAtMs) > CustomSoundsPolicy.MANIFEST_MAX_AGE_MS
        ) {
            return "manifest_expired"
        }
        if (
            ctx.verifiedBlobBytes != null &&
                ctx.verifiedBlobBytes > CustomSoundsPolicy.MAX_PAYLOAD_BYTES
        ) {
            return "payload_too_large"
        }
        if (ctx.verifiedBlobBytes != null && ctx.verifiedBlobBytes != m.byteLength) {
            return "size_mismatch"
        }
        if (ctx.verifiedBlobSha256?.trim()?.lowercase(Locale.ROOT) != m.sha256) {
            return "hash_mismatch"
        }
        return if (!ctx.isLocalAssetReady) "asset_not_ready" else null
    }

    private fun isForbiddenFilenameChar(ch: Char): Boolean {
        if (ch in ILLEGAL_FILENAME_CHARS) return true
        val c = ch.code
        if (c in 0x00..0x1F || c in 0x7F..0x9F || c == 0x200E || c == 0x200F || c == 0xFEFF) {
            return true
        }
        return c in 0x202A..0x202E || c in 0x2066..0x2069
    }

    internal fun isAsciiAlphanumeric(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'A'..'Z' || ch in 'a'..'z'

    private fun validateStrictFilename(raw: String): String? {
        if (raw.isEmpty() || raw.length > CustomSoundsPolicy.MAX_FILENAME_LENGTH) {
            return "unsafe_filename"
        }
        if (raw.contains('/') || raw.contains('\\') || raw.contains("..")) return "path_traversal"
        if (raw.any(::isForbiddenFilenameChar)) return "unsafe_filename"
        if (
            raw.first() == '.' ||
                raw.first().isWhitespace() ||
                raw.last() == '.' ||
                raw.last().isWhitespace()
        ) {
            return "unsafe_filename"
        }
        val dot = raw.lastIndexOf('.')
        if (dot <= 0 || dot >= raw.length - 1) return "unsafe_filename"
        val stem = raw.substring(0, dot)
        val ext = raw.substring(dot + 1)
        if (stem.uppercase(Locale.ROOT) in WINDOWS_RESERVED_NAMES) return "unsafe_filename"
        return if (ext.length <= 8 && ext.all(::isAsciiAlphanumeric)) null else "unsafe_filename"
    }

    private fun inspectAudioContainerByExtension(
        ext: String,
        declaredMime: String?,
        header: ByteArray,
    ): SoundContainerValidationResult {
        val mime = declaredMime?.trim()?.takeIf { it.isNotEmpty() }?.lowercase(Locale.ROOT)
        return when (ext) {
            "caf" -> {
                if (mime != null && mime != "audio/x-caf" && mime != "audio/caf") {
                    return rejectContainer("mime_mismatch")
                }
                val ok =
                    header.size >= 8 &&
                        matchesAt(header, 0, "caff") &&
                        header[4].toInt() == 0 &&
                        header[5].toInt() == 1
                if (ok) SoundContainerValidationResult(true, "audio/x-caf", "caf", null)
                else rejectContainer("magic_mismatch")
            }
            "opus",
            "ogg" -> {
                if (mime != null && mime != "audio/ogg" && mime != "audio/opus") {
                    return rejectContainer("mime_mismatch")
                }
                if (header.size < 36 || !matchesAt(header, 0, "OggS")) {
                    return rejectContainer("magic_mismatch")
                }
                if (!matchesAt(header, 28, "OpusHead")) {
                    return rejectContainer("unsupported_codec")
                }
                SoundContainerValidationResult(true, "audio/ogg", "opus", null)
            }
            "m4a" -> {
                if (mime != null && mime !in setOf("audio/mp4", "audio/x-m4a", "audio/aac")) {
                    return rejectContainer("mime_mismatch")
                }
                val ok =
                    header.size >= 12 &&
                        matchesAt(header, 4, "ftyp") &&
                        (matchesAt(header, 8, "M4A ") || matchesAt(header, 8, "mp4a"))
                if (ok) SoundContainerValidationResult(true, "audio/mp4", "m4a", null)
                else rejectContainer("magic_mismatch")
            }
            else -> rejectContainer("unsupported_container")
        }
    }

    private fun isExecutableOrActiveHeader(h: ByteArray): Boolean {
        val binaryExec =
            startsWith(h, 0x4D, 0x5A) ||
                startsWith(h, 0x7F, 0x45, 0x4C, 0x46) ||
                isMachO(h) ||
                startsWith(h, 0x23, 0x21) ||
                startsWith(h, 0x64, 0x65, 0x78, 0x0A) ||
                startsWith(h, 0x00, 0x61, 0x73, 0x6D)
        if (binaryExec) return true
        val ascii = h.take(256).toByteArray().decodeToString().trimStart().lowercase(Locale.ROOT)
        return ascii.startsWith("<!doctype html") ||
            ascii.startsWith("<html") ||
            ascii.startsWith("<script") ||
            ascii.startsWith("<svg") ||
            (ascii.startsWith("<?xml") && (ascii.contains("<svg") || ascii.contains("<html")))
    }

    private fun isMachO(h: ByteArray): Boolean =
        startsWith(h, 0xFE, 0xED, 0xFA, 0xCE) ||
            startsWith(h, 0xFE, 0xED, 0xFA, 0xCF) ||
            startsWith(h, 0xCE, 0xFA, 0xED, 0xFE) ||
            startsWith(h, 0xCF, 0xFA, 0xED, 0xFE) ||
            startsWith(h, 0xCA, 0xFE, 0xBA, 0xBE)

    private fun startsWith(h: ByteArray, vararg expected: Int): Boolean =
        h.size >= expected.size && expected.indices.all { (h[it].toInt() and 0xFF) == expected[it] }

    private fun matchesAt(h: ByteArray, offset: Int, ascii: String): Boolean =
        h.size >= offset + ascii.length &&
            ascii.indices.all { (h[offset + it].toInt() and 0xFF) == ascii[it].code }
}
