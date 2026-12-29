package co.fallsoft.vipi.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.util.Log
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.sounds.AndroidChannelGcResult
import co.fallsoft.vipi.sounds.AndroidChannelRegistryState
import co.fallsoft.vipi.sounds.AndroidChannelResolution
import co.fallsoft.vipi.sounds.CustomSoundEvaluationContext
import co.fallsoft.vipi.sounds.CustomSoundGcTrigger
import co.fallsoft.vipi.sounds.CustomSoundPlaybackAction
import co.fallsoft.vipi.sounds.CustomSoundPlaybackDecision
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.io.File
import java.util.UUID

internal data class CustomSoundRouteRequest(
    val slot: CustomSoundSlot,
    val entityId: String,
    val overrideKey: String,
    val displayLabel: String? = null,
    val isSignedIn: Boolean = true,
    val isGuest: Boolean = false,
    val isTrustedSender: Boolean = true,
    val isMessageRequest: Boolean = false,
    val isBlocked: Boolean = false,
    val hasUnreviewedIdentityChange: Boolean = false,
    val isChatMuted: Boolean = false,
    val isDowntimeActive: Boolean = false,
    val isEtiquetteQuietWindow: Boolean = false,
    val nowMs: Long = System.currentTimeMillis(),
)

internal typealias DynamicChannelResolver =
    (
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        soundFile: File,
        displayLabel: String?,
        nowMs: Long,
    ) -> AndroidChannelResolution

internal data class CustomSoundRouteResult(
    val channelId: String,
    val decision: CustomSoundPlaybackDecision,
    val channelResolution: AndroidChannelResolution? = null,
)

/**
 * Android 8+ dynamic `NotificationChannel` manager for Phase 3 Custom Notification Sounds.
 *
 * Delegates channel ID generation (`vipi_{peer|callme|group}_<entityHash8>_<soundHash8>`),
 * rolling-24h `max 2` rotation budgeting, 16-channel LRU eviction, user OS override preservation,
 * and the Hard Safety Silencer Matrix strictly to pure-core [CustomSoundsCore].
 */
internal object CustomSoundChannelManager {
    private const val TAG = "VipiCustomSounds"
    private const val CHANNEL_PREFS = "vipi_custom_sound_channels"
    private const val KEY_DYNAMIC_IDS = "dynamic_ids"
    private val DYNAMIC_PREFIXES = listOf("vipi_peer_", "vipi_callme_", "vipi_group_")

    fun isDynamicCustomChannelId(channelId: String): Boolean = DYNAMIC_PREFIXES.any {
        channelId.startsWith(it)
    }

    fun ensureDefaultSlotChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        createChannelIfMissing(
            manager = manager,
            channelId = CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID,
            name = context.getString(R.string.notification_channel_messages),
            description = context.getString(R.string.notification_channel_description),
        )
        createChannelIfMissing(
            manager = manager,
            channelId = CustomSoundsPolicy.ANDROID_DEFAULT_CALL_ME_CHANNEL_ID,
            name = context.getString(R.string.custom_sound_channel_call_me),
            description = context.getString(R.string.custom_sound_channel_call_me_desc),
        )
        createChannelIfMissing(
            manager = manager,
            channelId = CustomSoundsPolicy.ANDROID_DEFAULT_GROUP_CHANNEL_ID,
            name = context.getString(R.string.custom_sound_channel_groups),
            description = context.getString(R.string.custom_sound_channel_groups_desc),
        )
    }

    private fun createChannelIfMissing(
        manager: NotificationManager,
        channelId: String,
        name: String,
        description: String,
    ) {
        if (manager.getNotificationChannel(channelId) != null) return
        manager.createNotificationChannel(
            NotificationChannel(channelId, name, NotificationManager.IMPORTANCE_HIGH).apply {
                this.description = description
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
        )
    }

    fun isOsDndActive(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
                when (manager.currentInterruptionFilter) {
                    NotificationManager.INTERRUPTION_FILTER_NONE,
                    NotificationManager.INTERRUPTION_FILTER_ALARMS,
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true
                    else -> false
                }
            }
            .getOrDefault(false)
    }

    fun resolveNotificationRoute(
        context: Context,
        vault: VaultStore,
        request: CustomSoundRouteRequest,
        osDndActiveOverride: Boolean? = null,
    ): CustomSoundRouteResult {
        ensureDefaultSlotChannels(context)
        val osDnd = osDndActiveOverride ?: isOsDndActive(context)
        return resolveNotificationRouteWithCacheDir(
            cacheDir = CustomSoundStore.soundCacheDir(context),
            vault = vault,
            request = request,
            osDndActive = osDnd,
            resolveDynamicChannel = { slot, entityId, soundSha256, soundFile, displayLabel, nowMs ->
                resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = slot,
                    entityId = entityId,
                    soundSha256 = soundSha256,
                    soundFile = soundFile,
                    displayLabel = displayLabel,
                    nowMs = nowMs,
                )
            },
        )
    }

    internal fun resolveNotificationRouteWithCacheDir(
        cacheDir: File,
        vault: VaultStore,
        request: CustomSoundRouteRequest,
        osDndActive: Boolean = false,
        resolveDynamicChannel: DynamicChannelResolver =
            { slot, entityId, soundSha256, _, _, nowMs ->
                resolveDynamicChannelInVault(vault, slot, entityId, soundSha256, nowMs)
            },
    ): CustomSoundRouteResult {
        val defaultChannel = CustomSoundsCore.defaultAndroidChannelId(request.slot)
        val snapshot = readRouteVaultSnapshot(vault, request)
        val manifest = snapshot.manifest
        val resolvedLocal =
            resolveVerifiedLocalForRoute(cacheDir, request, manifest, snapshot.localAsset)
        val decision =
            CustomSoundsCore.evaluatePlayback(
                CustomSoundEvaluationContext(
                    eventSlot = request.slot,
                    entityId = request.entityId,
                    globalPolicy = snapshot.globalPolicy,
                    peerOverride = snapshot.peerOverride,
                    isSignedIn = request.isSignedIn,
                    isGuest = request.isGuest,
                    isTrustedSender = request.isTrustedSender,
                    isMessageRequest = request.isMessageRequest,
                    isBlocked = request.isBlocked,
                    hasUnreviewedIdentityChange = request.hasUnreviewedIdentityChange,
                    isChatMuted = request.isChatMuted,
                    isDowntimeActive = request.isDowntimeActive,
                    isEtiquetteQuietWindow = request.isEtiquetteQuietWindow,
                    isOsDndActive = osDndActive,
                    nowMs = request.nowMs,
                    lastCustomPlayAtMs = snapshot.lastCustomPlayAtMs,
                    manifest = manifest,
                    verifiedBlobSha256 = resolvedLocal?.policySha256,
                    verifiedBlobBytes = resolvedLocal?.policyBytes,
                    isLocalAssetReady = resolvedLocal != null,
                )
            )
        if (
            decision.action != CustomSoundPlaybackAction.PLAY_CUSTOM ||
                manifest == null ||
                resolvedLocal == null
        ) {
            return CustomSoundRouteResult(
                channelId = defaultChannel,
                decision = decision,
                channelResolution = null,
            )
        }
        val resolution =
            resolveDynamicChannel(
                request.slot,
                request.entityId,
                manifest.sha256,
                resolvedLocal.file,
                request.displayLabel,
                request.nowMs,
            )
        vault.transaction {
            decision.updatedLastCustomPlayAtMs?.let { ts ->
                CustomSoundStore.recordCustomPlayAtMsInTransaction(
                    vault,
                    request.slot,
                    request.entityId,
                    ts,
                )
            }
        }
        return CustomSoundRouteResult(
            channelId = resolution.resolvedChannelId,
            decision = decision,
            channelResolution = resolution,
        )
    }

    internal fun resolveDynamicChannelInVault(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        nowMs: Long,
    ): AndroidChannelResolution {
        val currentState = vault.transaction {
            CustomSoundStore.readChannelRegistryStateInTransaction(vault)
        }
        val resolution =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                state = currentState,
                slot = slot,
                entityId = entityId,
                soundSha256 = soundSha256,
                nowMs = nowMs,
            )
        vault.transaction {
            CustomSoundStore.saveChannelRegistryStateInTransaction(vault, resolution.updatedState)
        }
        return resolution
    }

    internal fun collectGarbageInVault(
        vault: VaultStore,
        trigger: CustomSoundGcTrigger,
        entityId: String? = null,
        slot: CustomSoundSlot? = null,
    ): AndroidChannelGcResult {
        val state = vault.transaction {
            CustomSoundStore.readChannelRegistryStateInTransaction(vault)
        }
        val gc = CustomSoundsCore.collectGarbageChannels(state, trigger, entityId, slot)
        vault.transaction {
            CustomSoundStore.saveChannelRegistryStateInTransaction(vault, gc.updatedState)
        }
        return gc
    }

    private data class ResolvedRouteLocalFile(
        val file: File,
        val policySha256: String,
        val policyBytes: Long,
    )

    private fun readRouteVaultSnapshot(
        vault: VaultStore,
        request: CustomSoundRouteRequest,
    ): RouteVaultSnapshot = vault.transaction {
        RouteVaultSnapshot(
            globalPolicy = CustomSoundStore.readGlobalPolicyInTransaction(vault),
            peerOverride =
                CustomSoundStore.readEntityOverrideInTransaction(vault, request.overrideKey),
            manifest =
                CustomSoundStore.readPeerDescriptorInTransaction(
                        vault,
                        request.slot,
                        request.entityId,
                    )
                    ?.manifest,
            lastCustomPlayAtMs =
                CustomSoundStore.readLastCustomPlayAtMsInTransaction(
                    vault,
                    request.slot,
                    request.entityId,
                ),
            localAsset =
                CustomSoundStore.readLocalAssetInTransaction(vault, request.slot, request.entityId),
        )
    }

    private fun resolveVerifiedLocalForRoute(
        cacheDir: File,
        request: CustomSoundRouteRequest,
        manifest: co.fallsoft.vipi.sounds.CustomSoundManifest?,
        localAsset: LocalVerifiedSoundAsset?,
    ): ResolvedRouteLocalFile? {
        if (manifest == null || manifest.removed) return null
        CustomSoundStore.resolveVerifiedSoundFile(
                cacheDir = cacheDir,
                slot = request.slot,
                entityId = request.entityId,
                manifest = manifest,
            )
            ?.let {
                return ResolvedRouteLocalFile(it.file, it.sha256, it.byteLength)
            }
        if (localAsset == null || localAsset.sourceSha256 != manifest.sha256) return null
        val verified =
            CustomSoundStore.resolveVerifiedLocalAsset(
                cacheDir = cacheDir,
                asset = localAsset,
                durationMs = manifest.durationMs,
            ) ?: return null
        return ResolvedRouteLocalFile(verified.file, manifest.sha256, manifest.byteLength)
    }

    fun resolveOrCreateDynamicChannel(
        context: Context,
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        soundFile: File,
        displayLabel: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): AndroidChannelResolution {
        val manager = context.getSystemService(NotificationManager::class.java)
        val currentState = vault.transaction {
            CustomSoundStore.readChannelRegistryStateInTransaction(vault)
        }
        val syncedState = syncOsUserOverrides(context, manager, currentState)
        val resolution =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                state = syncedState,
                slot = slot,
                entityId = entityId,
                soundSha256 = soundSha256,
                nowMs = nowMs,
            )
        val effectiveResolution =
            if (manager != null) {
                applyResolvedDynamicChannel(
                    resolution = resolution,
                    slot = slot,
                    soundFile = soundFile,
                    deleteChannel = { oldId ->
                        runCatching { manager.deleteNotificationChannel(oldId) }
                            .onFailure { err ->
                                Log.w(TAG, "delete_channel_failed:${err.javaClass.simpleName}")
                            }
                    },
                    createChannel = { createdId, file ->
                        createDynamicChannelWithSound(
                            context = context,
                            manager = manager,
                            channelId = createdId,
                            slot = slot,
                            soundFile = file,
                            displayLabel = displayLabel,
                        )
                    },
                    refreshSoundUriPermission = { file ->
                        CustomSoundStore.notificationSoundUri(context, file) != null
                    },
                )
            } else {
                resolution
            }
        if (effectiveResolution.reason == "channel_sound_uri_unavailable") {
            return effectiveResolution
        }
        vault.transaction {
            CustomSoundStore.saveChannelRegistryStateInTransaction(
                vault,
                effectiveResolution.updatedState,
            )
        }
        persistDynamicChannelIdMirror(context, effectiveResolution.updatedState)
        return effectiveResolution
    }

    internal fun applyResolvedDynamicChannel(
        resolution: AndroidChannelResolution,
        slot: CustomSoundSlot,
        soundFile: File,
        deleteChannel: (String) -> Unit,
        createChannel: (String, File) -> Boolean,
        refreshSoundUriPermission: (File) -> Boolean,
    ): AndroidChannelResolution {
        val createdId = resolution.createdChannelId
        if (createdId != null) {
            val createdOk = createChannel(createdId, soundFile)
            if (!createdOk) {
                return resolution.copy(
                    resolvedChannelId = CustomSoundsCore.defaultAndroidChannelId(slot),
                    usedFallbackDefault = true,
                    createdChannelId = null,
                    reason = "channel_sound_uri_unavailable",
                )
            }
            for (oldId in resolution.deletedChannelIds) {
                deleteChannel(oldId)
            }
        } else if (!resolution.usedFallbackDefault) {
            // Re-grant ephemeral FileProvider read permissions for com.android.systemui / android
            // on every dynamic channel reuse so custom notification sounds survive device reboot.
            if (!refreshSoundUriPermission(soundFile)) {
                return resolution.copy(
                    resolvedChannelId = CustomSoundsCore.defaultAndroidChannelId(slot),
                    usedFallbackDefault = true,
                    createdChannelId = null,
                    reason = "channel_sound_uri_unavailable",
                )
            }
            for (oldId in resolution.deletedChannelIds) {
                deleteChannel(oldId)
            }
        } else {
            for (oldId in resolution.deletedChannelIds) {
                deleteChannel(oldId)
            }
        }
        return resolution
    }

    fun collectGarbage(
        context: Context,
        vault: VaultStore,
        trigger: CustomSoundGcTrigger,
        entityId: String? = null,
        slot: CustomSoundSlot? = null,
    ): AndroidChannelGcResult {
        val state = vault.transaction {
            CustomSoundStore.readChannelRegistryStateInTransaction(vault)
        }
        val gc = CustomSoundsCore.collectGarbageChannels(state, trigger, entityId, slot)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager != null) {
            for (channelId in gc.deletedChannelIds) {
                runCatching { manager.deleteNotificationChannel(channelId) }
            }
        }
        vault.transaction {
            CustomSoundStore.saveChannelRegistryStateInTransaction(vault, gc.updatedState)
        }
        persistDynamicChannelIdMirror(context, gc.updatedState)
        return gc
    }

    fun onPeerRemovedOrBlocked(
        context: Context,
        vault: VaultStore?,
        peer: UUID,
        trigger: CustomSoundGcTrigger,
    ) {
        val entityId = CustomSoundStore.directEntityId(peer)
        if (vault != null) {
            runCatching { collectGarbage(context, vault, trigger, entityId) }
        }
        CustomSoundStore.wipePeerFiles(context, peer)
    }

    fun onGroupRemoved(context: Context, vault: VaultStore?, groupId: UUID) {
        val entityId = CustomSoundStore.groupEntityId(groupId)
        if (vault != null) {
            runCatching {
                collectGarbage(
                    context,
                    vault,
                    CustomSoundGcTrigger.PEER_DELETED,
                    entityId,
                    CustomSoundSlot.GROUP,
                )
            }
        }
        CustomSoundStore.wipeGroupFiles(context, groupId)
    }

    fun wipeAllDynamicChannels(context: Context): Int {
        val app = runCatching { context.applicationContext }.getOrNull() ?: context
        val manager = runCatching {
            app.getSystemService(NotificationManager::class.java)
        }
            .getOrNull()
        val idsToDelete = LinkedHashSet<String>()
        runCatching {
            val prefs = app.getSharedPreferences(CHANNEL_PREFS, Context.MODE_PRIVATE)
            idsToDelete += prefs.getStringSet(KEY_DYNAMIC_IDS, emptySet()).orEmpty()
            prefs.edit().remove(KEY_DYNAMIC_IDS).apply()
        }
        if (manager != null) {
            runCatching {
                manager.notificationChannels
                    .map { it.id }
                    .filter(::isDynamicCustomChannelId)
                    .forEach { idsToDelete += it }
            }
            var deleted = 0
            for (id in idsToDelete) {
                if (runCatching { manager.deleteNotificationChannel(id) }.isSuccess) {
                    deleted++
                }
            }
            return deleted
        }
        return 0
    }

    private fun syncOsUserOverrides(
        context: Context,
        manager: NotificationManager?,
        state: AndroidChannelRegistryState,
    ): AndroidChannelRegistryState {
        if (manager == null || state.activeChannels.isEmpty()) return state
        val updated =
            state.activeChannels.map { rec ->
                if (rec.userModifiedOsSettings) return@map rec
                val osChannel =
                    runCatching { manager.getNotificationChannel(rec.channelId) }.getOrNull()
                        ?: return@map rec
                val expectedPrefix = "content://${context.packageName}.captures/"
                val currentSound = osChannel.sound?.toString().orEmpty()
                val soundChanged =
                    currentSound.isEmpty() || !currentSound.startsWith(expectedPrefix)
                val importanceChanged = osChannel.importance != NotificationManager.IMPORTANCE_HIGH
                if (soundChanged || importanceChanged) {
                    rec.copy(userModifiedOsSettings = true)
                } else {
                    rec
                }
            }
        return state.copy(activeChannels = updated)
    }

    private fun createDynamicChannelWithSound(
        context: Context,
        manager: NotificationManager,
        channelId: String,
        slot: CustomSoundSlot,
        soundFile: File,
        displayLabel: String?,
    ): Boolean {
        val soundUri: Uri =
            CustomSoundStore.notificationSoundUri(context, soundFile) ?: return false
        val attrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val baseTitle =
            when (slot) {
                CustomSoundSlot.MESSAGE -> context.getString(R.string.custom_sound_channel_peer)
                CustomSoundSlot.CALL_ME -> context.getString(R.string.custom_sound_channel_call_me)
                CustomSoundSlot.GROUP -> context.getString(R.string.custom_sound_channel_groups)
            }
        val cleanLabel = displayLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(32)
        val channelName = if (cleanLabel != null) "$baseTitle · $cleanLabel" else baseTitle
        val channel =
            NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.custom_sound_channel_dynamic_desc)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                setSound(soundUri, attrs)
                enableVibration(true)
            }
        return runCatching {
                manager.createNotificationChannel(channel)
                true
            }
            .getOrDefault(false)
    }

    private fun persistDynamicChannelIdMirror(
        context: Context,
        state: AndroidChannelRegistryState,
    ) {
        runCatching {
            val ids = state.activeChannels.mapTo(HashSet()) { it.channelId }
            context.applicationContext
                .getSharedPreferences(CHANNEL_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_DYNAMIC_IDS, ids)
                .apply()
        }
    }

    private data class RouteVaultSnapshot(
        val globalPolicy: co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy,
        val peerOverride: co.fallsoft.vipi.sounds.CustomSoundPeerOverride,
        val manifest: co.fallsoft.vipi.sounds.CustomSoundManifest?,
        val lastCustomPlayAtMs: Long?,
        val localAsset: LocalVerifiedSoundAsset?,
    )
}
