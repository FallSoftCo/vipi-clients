package co.fallsoft.vipi.chat

import android.content.Context
import android.net.Uri
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CustomSoundAudioEngine
import co.fallsoft.vipi.media.CustomSoundPreset
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundRouteRequest
import co.fallsoft.vipi.notifications.CustomSoundRouteResult
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.LocalVerifiedSoundAsset
import co.fallsoft.vipi.notifications.StoredSoundDescriptor
import co.fallsoft.vipi.notifications.VerifiedLocalSound
import co.fallsoft.vipi.sounds.CustomSoundAudioNormalizer
import co.fallsoft.vipi.sounds.CustomSoundGcTrigger
import co.fallsoft.vipi.sounds.CustomSoundManifest
import co.fallsoft.vipi.sounds.CustomSoundNormalizedAudio
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.io.ByteArrayInputStream
import java.io.File
import java.time.ZoneId
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Coordinates E2EE Bunny blob encryption/upload/download via [AttachmentRepository], deterministic
 * preset materialization, and Hard Safety Silencer notification channel routing for Phase 3 Custom
 * Notification Sounds.
 */
internal object CustomSoundSyncCoordinator {
    suspend fun saveOwnPreset(
        context: Context,
        vault: VaultStore,
        slot: CustomSoundSlot,
        preset: CustomSoundPreset,
        groupId: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): StoredSoundDescriptor? =
        withContext(Dispatchers.IO) {
            if (preset == CustomSoundPreset.DEFAULT) {
                val tombstone = CustomSoundStore.resetOwnSound(vault, slot, groupId, nowMs)
                if (slot == CustomSoundSlot.GROUP && groupId != null) {
                    val entityId = CustomSoundStore.groupEntityId(groupId)
                    CustomSoundChannelManager.collectGarbage(
                        context,
                        vault,
                        CustomSoundGcTrigger.SOUND_RESET,
                        entityId,
                        CustomSoundSlot.GROUP,
                    )
                    CustomSoundStore.wipeGroupFiles(context, groupId)
                }
                return@withContext StoredSoundDescriptor(manifest = tombstone)
            }
            val normalized = CustomSoundAudioEngine.renderNormalizedPreset(preset)
            if (!normalized.accepted) return@withContext null
            val encoded = encodeToTempM4a(context, normalized) ?: return@withContext null
            val bytes = encoded.bytes
            val sha = CustomSoundStore.sha256Hex(bytes)
            val prev = CustomSoundStore.readOwnDescriptor(vault, slot, groupId)?.manifest
            val updatedAt = maxOf(nowMs.coerceAtLeast(1L), (prev?.updatedAtMs ?: 0L) + 1L)
            val manifest =
                CustomSoundManifest(
                    version = CustomSoundsPolicy.MANIFEST_VERSION,
                    slot = slot,
                    mediaId = "preset_${preset.id}_${sha.take(12)}",
                    sha256 = sha,
                    durationMs = encoded.durationMs,
                    byteLength = bytes.size.toLong(),
                    mimeType = encoded.mimeType,
                    updatedAtMs = updatedAt,
                    removed = false,
                )
            val descriptor = StoredSoundDescriptor(manifest = manifest, presetId = preset.id)
            CustomSoundStore.saveOwnDescriptor(vault, descriptor, groupId)
            if (slot == CustomSoundSlot.GROUP && groupId != null) {
                val entityId = CustomSoundStore.groupEntityId(groupId)
                CustomSoundStore.storeVerifiedSoundFile(
                    context = context,
                    slot = CustomSoundSlot.GROUP,
                    entityId = entityId,
                    bytes = bytes,
                    declaredMime = encoded.mimeType,
                    durationMs = encoded.durationMs,
                    expectedSha256 = sha,
                )
            }
            descriptor
        }

    suspend fun saveAndUploadOwnRecording(
        chat: ChatSession,
        vault: VaultStore,
        slot: CustomSoundSlot,
        normalized: CustomSoundNormalizedAudio,
        groupId: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): StoredSoundDescriptor? =
        withContext(Dispatchers.IO) {
            if (!normalized.accepted) return@withContext null
            val encoded = encodeToTempM4a(chat.appContext, normalized) ?: return@withContext null
            val bytes = encoded.bytes
            val sha = CustomSoundStore.sha256Hex(bytes)
            val attachmentManifest = uploadEncryptedSoundBlob(chat, bytes, encoded.durationMs)
            // Fail closed when media transport is active so we never broadcast an unresolvable
            // manifest whose encrypted Bunny blob failed to upload.
            if (chat.sessionMediaTransport != null && attachmentManifest == null) {
                return@withContext null
            }
            val mediaId =
                attachmentManifest?.id?.toString()?.lowercase(Locale.ROOT) ?: "snd_${sha.take(24)}"
            val prev = CustomSoundStore.readOwnDescriptor(vault, slot, groupId)?.manifest
            val updatedAt = maxOf(nowMs.coerceAtLeast(1L), (prev?.updatedAtMs ?: 0L) + 1L)
            val manifest =
                CustomSoundManifest(
                    version = CustomSoundsPolicy.MANIFEST_VERSION,
                    slot = slot,
                    mediaId = mediaId,
                    sha256 = sha,
                    durationMs = encoded.durationMs,
                    byteLength = bytes.size.toLong(),
                    mimeType = encoded.mimeType,
                    updatedAtMs = updatedAt,
                    removed = false,
                )
            val descriptor =
                StoredSoundDescriptor(
                    manifest = manifest,
                    presetId = null,
                    attachmentJson = attachmentManifest?.json()?.toString(),
                    blobId =
                        attachmentManifest?.original?.blobId?.toString()?.lowercase(Locale.ROOT),
                    keyB64 =
                        attachmentManifest?.key?.let { Base64.getEncoder().encodeToString(it) },
                    cipherSha256 = attachmentManifest?.original?.ciphertextSHA256,
                    cipherBytes = attachmentManifest?.original?.ciphertextBytes,
                )
            CustomSoundStore.saveOwnDescriptor(vault, descriptor, groupId)
            if (slot == CustomSoundSlot.GROUP && groupId != null) {
                CustomSoundStore.storeVerifiedSoundFile(
                    context = chat.appContext,
                    slot = CustomSoundSlot.GROUP,
                    entityId = CustomSoundStore.groupEntityId(groupId),
                    bytes = bytes,
                    declaredMime = encoded.mimeType,
                    durationMs = encoded.durationMs,
                    expectedSha256 = sha,
                )
            }
            descriptor
        }

    suspend fun ensureLocalSoundCached(
        chat: ChatSession,
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        descriptor: StoredSoundDescriptor,
    ): VerifiedLocalSound? =
        withContext(Dispatchers.IO) {
            if (descriptor.manifest.removed) {
                CustomSoundChannelManager.collectGarbage(
                    chat.appContext,
                    vault,
                    CustomSoundGcTrigger.SOUND_RESET,
                    entityId,
                    slot,
                )
                vault.transaction {
                    CustomSoundStore.removeLocalAssetInTransaction(vault, slot, entityId)
                }
                CustomSoundStore.wipeEntityFiles(
                    CustomSoundStore.soundCacheDir(chat.appContext),
                    entityId,
                    slot = slot,
                )
                return@withContext null
            }
            CustomSoundStore.resolveVerifiedSoundFile(
                    chat.appContext,
                    slot,
                    entityId,
                    descriptor.manifest,
                )
                ?.let {
                    return@withContext it
                }
            val existingLocal = vault.transaction {
                CustomSoundStore.readLocalAssetInTransaction(vault, slot, entityId)
            }
            if (existingLocal != null && existingLocal.sourceSha256 == descriptor.manifest.sha256) {
                CustomSoundStore.resolveVerifiedLocalAsset(
                        chat.appContext,
                        existingLocal,
                        descriptor.manifest.durationMs,
                    )
                    ?.let {
                        return@withContext it
                    }
            }
            materializePresetIfApplicable(chat.appContext, vault, slot, entityId, descriptor)?.let {
                return@withContext it
            }
            downloadAndMaterializeBlob(chat, vault, slot, entityId, descriptor)
        }

    private fun materializePresetIfApplicable(
        context: Context,
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        descriptor: StoredSoundDescriptor,
    ): VerifiedLocalSound? {
        val preset = CustomSoundPreset.fromId(descriptor.presetId) ?: return null
        if (preset == CustomSoundPreset.DEFAULT) return null
        val normalized = CustomSoundAudioEngine.renderNormalizedPreset(preset)
        if (!normalized.accepted) return null
        val encoded = encodeToTempM4a(context, normalized) ?: return null
        val sourceMime = CustomSoundsCore.normalizeCanonicalAudioMime(descriptor.manifest.mimeType)
        if (sourceMime == "audio/mp4") {
            return CustomSoundStore.storeVerifiedSoundFile(
                context = context,
                slot = slot,
                entityId = entityId,
                bytes = encoded.bytes,
                declaredMime = encoded.mimeType,
                durationMs = encoded.durationMs,
                expectedSha256 = descriptor.manifest.sha256,
            )
        }
        // Cross-platform preset (e.g. iOS `.caf` preset manifest) -> synthesize local `.m4a` and
        // bind its verified SHA-256 to the peer's manifest SHA-256 in vault `KIND_LOCAL_ASSET`.
        val stored =
            CustomSoundStore.storeVerifiedSoundFile(
                context = context,
                slot = slot,
                entityId = entityId,
                bytes = encoded.bytes,
                declaredMime = encoded.mimeType,
                durationMs = encoded.durationMs,
            ) ?: return null
        persistLocalAssetBinding(
            vault,
            slot,
            entityId,
            descriptor.manifest.sha256,
            stored,
            encoded.mimeType,
        )
        return stored
    }

    private suspend fun downloadAndMaterializeBlob(
        chat: ChatSession,
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        descriptor: StoredSoundDescriptor,
    ): VerifiedLocalSound? {
        val mediaTransport = chat.sessionMediaTransport ?: return null
        val device = chat.eventDevice() ?: return null
        val account = chat.profile?.id ?: return null
        val manifest = resolveAttachmentManifest(descriptor) ?: return null
        val repo = AttachmentRepository(chat.appContext, account)
        val decryptedFile =
            suspendRunCatching {
                repo.open(manifest, thumbnail = false, bytes = mediaTransport, device = device)
            }
                .getOrNull() ?: return null
        val bytes =
            try {
                if (decryptedFile.length() > CustomSoundsPolicy.MAX_PAYLOAD_BYTES) return null
                decryptedFile.readBytes()
            } finally {
                decryptedFile.delete()
            }
        val expectedMime =
            CustomSoundsCore.normalizeCanonicalAudioMime(descriptor.manifest.mimeType)
                ?: return null
        if (
            bytes.size.toLong() != descriptor.manifest.byteLength ||
                CustomSoundStore.sha256Hex(bytes) != descriptor.manifest.sha256
        ) {
            return null
        }
        if (expectedMime == "audio/mp4" || expectedMime == "audio/ogg") {
            return CustomSoundStore.storeVerifiedSoundFile(
                context = chat.appContext,
                slot = slot,
                entityId = entityId,
                bytes = bytes,
                declaredMime = expectedMime,
                durationMs = descriptor.manifest.durationMs,
                expectedSha256 = descriptor.manifest.sha256,
            )
        }
        if (expectedMime != "audio/x-caf") return null
        val header = if (bytes.size <= 256) bytes else bytes.copyOf(256)
        val validCaf =
            CustomSoundsCore.validateSoundContainer(
                filename = "sound.caf",
                declaredMime = "audio/x-caf",
                headerBytes = header,
                byteLength = bytes.size.toLong(),
                durationMs = descriptor.manifest.durationMs,
            )
        if (!validCaf.valid) return null
        val (mono, sampleRateHz) = CustomSoundAudioEngine.decodeLinearPcmCaf(bytes) ?: return null
        val normalized = CustomSoundAudioNormalizer.normalize(mono, sampleRateHz, channels = 1)
        if (!normalized.accepted) return null
        val encoded = encodeToTempM4a(chat.appContext, normalized) ?: return null
        val stored =
            CustomSoundStore.storeVerifiedSoundFile(
                context = chat.appContext,
                slot = slot,
                entityId = entityId,
                bytes = encoded.bytes,
                declaredMime = encoded.mimeType,
                durationMs = encoded.durationMs,
            ) ?: return null
        persistLocalAssetBinding(
            vault,
            slot,
            entityId,
            descriptor.manifest.sha256,
            stored,
            encoded.mimeType,
        )
        return stored
    }

    private fun persistLocalAssetBinding(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        sourceSha256: String,
        stored: VerifiedLocalSound,
        localMime: String,
    ) {
        vault.transaction {
            CustomSoundStore.saveLocalAssetInTransaction(
                vault = vault,
                slot = slot,
                entityId = entityId,
                asset =
                    LocalVerifiedSoundAsset(
                        sourceSha256 = sourceSha256,
                        filename = stored.file.name,
                        localSha256 = stored.sha256,
                        localBytes = stored.byteLength,
                        localMime = localMime,
                    ),
            )
        }
    }

    internal fun resolveAttachmentManifest(descriptor: StoredSoundDescriptor): AttachmentManifest? {
        val m = descriptor.manifest
        if (
            descriptor.blobId != null &&
                descriptor.keyB64 != null &&
                descriptor.cipherSha256 != null &&
                descriptor.cipherBytes != null
        ) {
            return runCatching {
                val mime = CustomSoundsCore.normalizeCanonicalAudioMime(m.mimeType) ?: "audio/mp4"
                val ext =
                    when (mime) {
                        "audio/x-caf" -> "caf"
                        "audio/ogg" -> "opus"
                        else -> "m4a"
                    }
                AttachmentManifest(
                        id = UUID.fromString(m.mediaId),
                        kind = AttachmentKind.FILE,
                        key = Base64.getDecoder().decode(descriptor.keyB64),
                        original =
                            MediaPart(
                                blobId = UUID.fromString(descriptor.blobId),
                                role = "original",
                                plaintextBytes = m.byteLength,
                                ciphertextBytes = descriptor.cipherBytes,
                                ciphertextSHA256 = descriptor.cipherSha256,
                            ),
                        thumbnail = null,
                        filename = "sound.$ext",
                        contentType = mime,
                        width = null,
                        height = null,
                        durationMillis = m.durationMs,
                    )
                    .also { it.validate() }
            }
                .getOrNull()
        }
        val rawAttachment = descriptor.attachmentJson ?: return null
        return runCatching { AttachmentManifest.parse(JSONObject(rawAttachment)) }.getOrNull()
    }

    suspend fun hydrateDirectPeerSoundsIfNeeded(
        chat: ChatSession,
        vault: VaultStore,
        peer: UUID,
    ) {
        if (chat.isGuest || peer in chat.blockedPeers || peer in chat.peersNeedingRecovery) return
        val entityId = CustomSoundStore.directEntityId(peer)
        for (slot in listOf(CustomSoundSlot.MESSAGE, CustomSoundSlot.CALL_ME)) {
            val desc = CustomSoundStore.readPeerDescriptor(vault, slot, entityId) ?: continue
            ensureLocalSoundCached(chat, vault, slot, entityId, desc)
        }
    }

    suspend fun hydrateGroupSoundIfNeeded(
        chat: ChatSession,
        vault: VaultStore,
        groupId: UUID,
    ) {
        if (chat.isGuest) return
        val entityId = CustomSoundStore.groupEntityId(groupId)
        val desc =
            CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.GROUP, entityId) ?: return
        ensureLocalSoundCached(chat, vault, CustomSoundSlot.GROUP, entityId, desc)
    }

    fun resolveDirectAlertRoute(
        context: Context,
        chat: ChatSession,
        peer: UUID,
        slot: CustomSoundSlot,
        isMessageRequest: Boolean,
        displayLabel: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): CustomSoundRouteResult? {
        val vault = chat.sessionVault ?: return null
        val entityId = CustomSoundStore.directEntityId(peer)
        val (downtimeActive, quietActive) = evaluateRoutineSilence(vault, nowMs)
        val isBlocked = peer in chat.blockedPeers
        val hasRecovery = peer in chat.peersNeedingRecovery
        val isMuted = chat.isDirectMuted(peer)
        val isTrusted = !isMessageRequest && !isBlocked && chat.isTrustedLive(peer)
        val isPeerGuest = chat.contacts[peer]?.isGuest == true
        return CustomSoundChannelManager.resolveNotificationRoute(
            context = context,
            vault = vault,
            request =
                CustomSoundRouteRequest(
                    slot = slot,
                    entityId = entityId,
                    overrideKey = CustomSoundStore.directOverrideKey(peer),
                    displayLabel = displayLabel,
                    isSignedIn = chat.ready && !chat.isSessionClosed,
                    isGuest = chat.isGuest || isPeerGuest,
                    isTrustedSender = isTrusted,
                    isMessageRequest = isMessageRequest,
                    isBlocked = isBlocked,
                    hasUnreviewedIdentityChange = hasRecovery,
                    isChatMuted = isMuted,
                    isDowntimeActive = downtimeActive,
                    isEtiquetteQuietWindow = quietActive,
                    nowMs = nowMs,
                ),
        )
    }

    fun resolveGroupAlertRoute(
        context: Context,
        chat: ChatSession,
        groupId: UUID,
        displayLabel: String?,
        isMuted: Boolean,
        senderId: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): CustomSoundRouteResult? {
        val vault = chat.sessionVault ?: return null
        val entityId = CustomSoundStore.groupEntityId(groupId)
        val (downtimeActive, quietActive) = evaluateRoutineSilence(vault, nowMs)
        val senderBlocked = senderId != null && senderId in chat.blockedPeers
        val senderRecovery = senderId != null && senderId in chat.peersNeedingRecovery
        val effectiveMuted = isMuted || chat.groups?.preferences(groupId)?.muted == true
        return CustomSoundChannelManager.resolveNotificationRoute(
            context = context,
            vault = vault,
            request =
                CustomSoundRouteRequest(
                    slot = CustomSoundSlot.GROUP,
                    entityId = entityId,
                    overrideKey = CustomSoundStore.groupOverrideKey(groupId),
                    displayLabel = displayLabel,
                    isSignedIn = chat.ready && !chat.isSessionClosed,
                    isGuest = chat.isGuest,
                    isTrustedSender = true,
                    isMessageRequest = false,
                    isBlocked = senderBlocked,
                    hasUnreviewedIdentityChange = senderRecovery,
                    isChatMuted = effectiveMuted,
                    isDowntimeActive = downtimeActive,
                    isEtiquetteQuietWindow = quietActive,
                    nowMs = nowMs,
                ),
        )
    }

    private fun evaluateRoutineSilence(vault: VaultStore, nowMs: Long): Pair<Boolean, Boolean> {
        val config =
            runCatching { LocalRoutineStore.readConfig(vault, ZoneId.systemDefault().id) }
                .getOrNull() ?: return false to false
        val eval =
            runCatching { LocalRoutineEngine.evaluate(config.schedule, nowMs) }.getOrNull()
                ?: return false to false
        val downtime = eval.activeKind == RoutineWindowKind.DOWNTIME
        val quiet =
            eval.isAlertHolding ||
                (config.schedule.serverQuietWindowEnabled &&
                    (eval.activeKind == RoutineWindowKind.DOWNTIME ||
                        eval.activeKind == RoutineWindowKind.FOCUS))
        return downtime to quiet
    }

    private fun encodeToTempM4a(
        context: Context,
        normalized: CustomSoundNormalizedAudio,
    ): co.fallsoft.vipi.media.EncodedCustomSoundFile? {
        val temp = File.createTempFile("custom-snd-", ".m4a", context.cacheDir)
        return try {
            CustomSoundAudioEngine.encodeNormalizedToM4aFile(normalized, temp)
        } catch (_: Exception) {
            null
        } finally {
            temp.delete()
        }
    }

    private suspend fun uploadEncryptedSoundBlob(
        chat: ChatSession,
        bytes: ByteArray,
        durationMs: Long,
    ): AttachmentManifest? {
        val account = chat.profile?.id ?: return null
        val device = chat.eventDevice() ?: return null
        val mediaTransport = chat.sessionMediaTransport ?: return null
        val repo = AttachmentRepository(chat.appContext, account)
        val temp = File.createTempFile("custom-upload-", ".m4a", chat.appContext.cacheDir)
        return try {
            temp.writeBytes(bytes)
            val id = UUID.randomUUID()
            val key = MediaCryptography.freshKey()
            val rootDir =
                File(chat.appContext.noBackupFilesDir, "attachments/$account").apply { mkdirs() }
            val (part, sealedFile) =
                MediaCryptography.seal(
                    input = ByteArrayInputStream(bytes),
                    directory = rootDir,
                    key = key,
                    attachment = id,
                    role = "original",
                    maxBytes = CustomSoundsPolicy.MAX_PAYLOAD_BYTES,
                )
            val manifest =
                AttachmentManifest(
                    id = id,
                    kind = AttachmentKind.FILE,
                    key = key,
                    original = part,
                    thumbnail = null,
                    filename = "sound.m4a",
                    contentType = "audio/mp4",
                    width = null,
                    height = null,
                    durationMillis = durationMs,
                )
            val uploaded = suspendRunCatching {
                repo.ensureUploaded(manifest, chat.sessionApi, mediaTransport, device)
                true
            }
                .getOrDefault(false)
            sealedFile.delete()
            if (uploaded) manifest else null
        } finally {
            temp.delete()
        }
    }

    fun isSafeCustomSoundShareUri(context: Context, uri: Uri?): Boolean {
        if (uri == null || uri.scheme != "content") return false
        if (uri.authority != "${context.packageName}.captures") return false
        val path = uri.path ?: return false
        return path.startsWith("/${CustomSoundStore.SOUND_CACHE_DIR_NAME}/") && !path.contains("..")
    }
}
