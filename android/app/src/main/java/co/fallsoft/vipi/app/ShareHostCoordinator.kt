package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.isMessageRequestLive
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.ShareEtiquetteMode
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.SharePayloadKind
import co.fallsoft.vipi.media.ShareRouteDestination
import co.fallsoft.vipi.media.ShareTargetCore
import co.fallsoft.vipi.media.StagedShareItem
import co.fallsoft.vipi.media.StagedShareRecord
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PendingShareHandoff(
    val shareId: String,
    val targetId: String,
    val destination: ShareRouteDestination?,
    val etiquette: ShareEtiquetteMode,
)

internal enum class ShareHostOutcome {
    IDLE,
    WAITING_FOR_SESSION,
    ROUTED_IMMERSION_BROWSER,
    ROUTED_TRANSLATE_GRAMMAR,
    ROUTED_OCR_PHOTO,
    ROUTED_IMPORT_HISTORY,
    ROUTED_CONVERSATION_DIRECT,
    ROUTED_CONVERSATION_GROUP,
    ROUTED_ME_CAPTURE,
    ROUTED_WAYFIND,
    ROUTED_IMPORT_AVATAR_PACK,
    ROUTED_CUSTOM_SOUND,
    REJECTED_DELETION_ACTIVE,
    REJECTED_SIGNED_OUT,
    REJECTED_GUEST_MEDIA,
    REJECTED_MISSING_OR_EXPIRED,
    REJECTED_INVALID_PAYLOAD,
    REJECTED_UNTRUSTED_TARGET,
}

internal sealed interface ShareRecipientTarget {
    val displayName: String

    data class DirectPeer(val peerId: UUID, override val displayName: String) : ShareRecipientTarget

    data class Group(val groupId: UUID, override val displayName: String) : ShareRecipientTarget
}

internal sealed interface ShareHostOverlay {
    val shareId: String
    val ownsStagedShareDir: Boolean

    data class ImmersionBrowser(override val shareId: String, val url: String) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = false
    }

    data class TranslateGrammar(override val shareId: String, val text: String) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = false
    }

    data class OcrPhoto(
        override val shareId: String,
        val imageFile: File,
        val filename: String,
        val caption: String? = null,
    ) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = true
    }

    data class ConversationDraft(
        override val shareId: String,
        val recipient: ShareRecipientTarget,
        val destination: ShareRouteDestination,
        val etiquette: ShareEtiquetteMode,
        val items: List<StagedShareItem>,
        val stagedFiles: Map<String, File>,
        val initialText: String,
    ) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = stagedFiles.isNotEmpty()
    }

    data class MeCapture(
        override val shareId: String,
        val record: StagedShareRecord,
        val stagedFiles: Map<String, File>,
        val etiquette: ShareEtiquetteMode,
    ) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = stagedFiles.isNotEmpty()
    }

    data class Wayfind(
        override val shareId: String,
        val locationUri: String,
        val safeExternalUri: String =
            ShareHostCoordinator.safeWayfindUri(locationUri) ?: locationUri,
    ) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = false
    }

    data class StagedItemPreview(
        override val shareId: String,
        val destination: ShareRouteDestination,
        val filename: String,
        val mimeType: String,
        val sizeBytes: Long,
        val durationMs: Long?,
        val file: File,
    ) : ShareHostOverlay {
        override val ownsStagedShareDir: Boolean = true
    }
}

/**
 * Thin live conversation adapter allowing [ShareHostCoordinator] to execute identically against
 * production [ChatSession] and deterministic `MessageJournal`-backed JVM unit tests.
 */
internal interface ShareConversationGateway {
    val ready: Boolean
    val accountId: UUID?
    val acceptedPeers: Set<UUID>
    val blockedPeers: Set<UUID>
    val pendingRequestPeers: Set<UUID>
    val peersNeedingRecovery: Set<UUID>
    val nowMs: Long

    fun isMessageRequestLive(peerId: UUID): Boolean

    fun peerDisplayName(peerId: UUID): String

    fun activeV2GroupTitle(groupId: UUID): String?

    fun peerRoutineHint(peerId: UUID): PeerRoutineHint?

    fun createAttachmentRepository(account: UUID): AttachmentRepository

    suspend fun requirePeerMedia(peerId: UUID)

    suspend fun sendDirectText(
        peerId: UUID,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
    )

    fun sendDirectMedia(
        peerId: UUID,
        text: String,
        manifest: AttachmentManifest,
        features: ChatFeatures,
        silent: Boolean,
        onCommitted: () -> Unit,
    )

    fun requestSynchronize()

    suspend fun sendGroupMessage(
        groupId: UUID,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
        attachments: List<AttachmentManifest>,
        onCommitted: () -> Unit,
    )
}

internal class ChatSessionShareGateway(
    private val appContext: Context,
    private val chat: ChatSession,
) : ShareConversationGateway {
    override val ready: Boolean
        get() = chat.ready && !chat.isSessionClosed

    override val accountId: UUID?
        get() = chat.profile?.id

    override val acceptedPeers: Set<UUID>
        get() = chat.acceptedPeers

    override val blockedPeers: Set<UUID>
        get() = chat.blockedPeers

    override val pendingRequestPeers: Set<UUID>
        get() = chat.pendingRequestPeers

    override val peersNeedingRecovery: Set<UUID>
        get() = chat.peersNeedingRecovery

    override val nowMs: Long
        get() = chat.effectiveServerNowMs

    override fun isMessageRequestLive(peerId: UUID): Boolean = chat.isMessageRequestLive(peerId)

    override fun peerDisplayName(peerId: UUID): String = chat.name(peerId)

    override fun activeV2GroupTitle(groupId: UUID): String? {
        val groups = chat.groups ?: return null
        if (!groups.isActive(groupId)) return null
        val group = groups.group(groupId) ?: return null
        if (!group.isV2 || group.role(groups.account) == null) return null
        return group.title
    }

    override fun peerRoutineHint(peerId: UUID): PeerRoutineHint? = chat.peerRoutineHint(peerId)

    override fun createAttachmentRepository(account: UUID): AttachmentRepository =
        AttachmentRepository(appContext, account)

    override suspend fun requirePeerMedia(peerId: UUID) {
        chat.requirePeerMedia(peerId)
    }

    override suspend fun sendDirectText(
        peerId: UUID,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
    ) {
        chat.sendWithFeaturesAsync(
            text = text,
            peer = peerId,
            features = features,
            silent = silent,
        )
        chat.requestSynchronize()
    }

    override fun sendDirectMedia(
        peerId: UUID,
        text: String,
        manifest: AttachmentManifest,
        features: ChatFeatures,
        silent: Boolean,
        onCommitted: () -> Unit,
    ) {
        chat.sendMediaWithFeatures(
            text = text,
            peer = peerId,
            manifest = manifest,
            features = features,
            onCommitted = onCommitted,
            silent = silent,
            consumeVoiceDraft = false,
        )
    }

    override fun requestSynchronize() {
        chat.requestSynchronize()
    }

    override suspend fun sendGroupMessage(
        groupId: UUID,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
        attachments: List<AttachmentManifest>,
        onCommitted: () -> Unit,
    ) {
        val groups = requireNotNull(chat.groups)
        val group = requireNotNull(groups.group(groupId))
        checkNotNull(
            groups.enqueueOutgoing(
                group = group,
                text = text,
                features = features,
                silent = silent,
                attachments = attachments,
                onCommitted = { onCommitted() },
            )
        )
    }
}

/**
 * Coordinates live host execution for staged Universal Shares handed off from
 * [ShareReceiveActivity]. Loads manifests strictly on [ioDispatcher], enforces expiry, signed-out,
 * guest, SSRF, and trusted-target checks, routes every [ShareRouteDestination], and deletes staged
 * files only after handoff succeeds or is cancelled.
 */
internal class ShareHostCoordinator(
    private val appContext: Context?,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val noBackupDir: File = requireNotNull(appContext).noBackupFilesDir,
) {
    var pendingShare by mutableStateOf<PendingShareHandoff?>(null)
        internal set

    var activeOverlay by mutableStateOf<ShareHostOverlay?>(null)
        internal set

    var pendingBackupFile by mutableStateOf<File?>(null)
        internal set

    var lastOutcome by mutableStateOf(ShareHostOutcome.IDLE)
        internal set

    fun handleShareIntent(intent: Intent, deletionActive: Boolean) {
        val shareId = intent.getStringExtra(ShareReceiveActivity.EXTRA_SHARE_ID)
        if (shareId.isNullOrBlank()) return
        if (deletionActive) {
            lastOutcome = ShareHostOutcome.REJECTED_DELETION_ACTIVE
            deleteShareAsync(shareId)
            return
        }
        val targetId =
            intent.getStringExtra(ShareReceiveActivity.EXTRA_TARGET_ID)?.takeIf { it.isNotBlank() }
                ?: ShareReceiveActivity.TARGET_ME_ID
        val destination =
            ShareRouteDestination.fromWireName(
                intent.getStringExtra(ShareReceiveActivity.EXTRA_ROUTE_DESTINATION)
            )
        val etiquette =
            ShareEtiquetteMode.fromWireName(
                intent.getStringExtra(ShareReceiveActivity.EXTRA_ETIQUETTE_MODE)
            )
        pendingShare = PendingShareHandoff(shareId, targetId, destination, etiquette)
    }

    fun consumePendingBackupFile() {
        pendingBackupFile = null
    }

    fun dismissOverlay() {
        val current = activeOverlay ?: return
        activeOverlay = null
        if (current.ownsStagedShareDir) {
            deleteShareAsync(current.shareId)
        }
    }

    fun transitionMeToBrowser(me: ShareHostOverlay.MeCapture, url: String) {
        if (!ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url)) return
        activeOverlay = ShareHostOverlay.ImmersionBrowser(me.shareId, url)
        deleteShareAsync(me.shareId)
    }

    fun transitionMeToTranslate(me: ShareHostOverlay.MeCapture, text: String) {
        if (text.isBlank()) return
        activeOverlay = ShareHostOverlay.TranslateGrammar(me.shareId, text)
        deleteShareAsync(me.shareId)
    }

    fun transitionMeToOcr(me: ShareHostOverlay.MeCapture, file: File, filename: String) {
        activeOverlay = ShareHostOverlay.OcrPhoto(me.shareId, file, filename)
    }

    fun clearOnAccountSignOut() {
        val stalePending = pendingShare
        val staleOverlay = activeOverlay
        val staleBackup = pendingBackupFile
        pendingShare = null
        activeOverlay = null
        pendingBackupFile = null
        lastOutcome = ShareHostOutcome.IDLE
        scope.launch(ioDispatcher) {
            stalePending?.let { ShareInboxStorage.deleteStagedShare(noBackupDir, it.shareId) }
            staleOverlay?.let { ShareInboxStorage.deleteStagedShare(noBackupDir, it.shareId) }
            staleBackup?.delete()
            ShareInboxStorage.wipeAll(noBackupDir)
            appContext?.let(ShareDirectShortcuts::clearAllShortcuts)
        }
    }

    fun clearTransientState() {
        pendingShare = null
        activeOverlay = null
        pendingBackupFile?.delete()
        pendingBackupFile = null
    }

    suspend fun processPendingIfReady(
        model: VipiModel,
        nowMs: Long = System.currentTimeMillis(),
    ): ShareHostOutcome {
        val request = pendingShare ?: return ShareHostOutcome.IDLE
        return routeHandoff(
            request = request,
            isSignedIn = model.authentication.userID != null,
            isGuest = model.authentication.isGuest || model.chat?.isGuest == true,
            deletionActive = model.deletion.active,
            chat = model.chat,
            onOpenDirect = { peerId -> model.openConversation(peerId) },
            onOpenGroup = { groupId ->
                model.inboxGroup = groupId
                model.createGroupOnEntry = false
                model.navigate(Screen.GROUPS)
            },
            onOpenBackup = { model.navigate(Screen.BACKUP) },
            nowMs = nowMs,
        )
    }

    internal suspend fun routeHandoff(
        request: PendingShareHandoff,
        isSignedIn: Boolean,
        isGuest: Boolean,
        deletionActive: Boolean,
        chat: ChatSession?,
        onOpenDirect: (UUID) -> Unit,
        onOpenGroup: (UUID) -> Unit,
        onOpenBackup: () -> Unit,
        nowMs: Long = System.currentTimeMillis(),
    ): ShareHostOutcome {
        val gateway =
            if (chat != null && appContext != null) ChatSessionShareGateway(appContext, chat)
            else null
        return routeHandoffWithGateway(
            request = request,
            isSignedIn = isSignedIn,
            isGuest = isGuest,
            deletionActive = deletionActive,
            gateway = gateway,
            onOpenDirect = onOpenDirect,
            onOpenGroup = onOpenGroup,
            onOpenBackup = onOpenBackup,
            nowMs = nowMs,
        )
    }

    internal suspend fun routeHandoffWithGateway(
        request: PendingShareHandoff,
        isSignedIn: Boolean,
        isGuest: Boolean,
        deletionActive: Boolean,
        gateway: ShareConversationGateway?,
        onOpenDirect: (UUID) -> Unit,
        onOpenGroup: (UUID) -> Unit,
        onOpenBackup: () -> Unit,
        nowMs: Long = System.currentTimeMillis(),
    ): ShareHostOutcome {
        if (deletionActive) {
            return rejectAndDelete(request.shareId, ShareHostOutcome.REJECTED_DELETION_ACTIVE)
        }
        if (!isSignedIn) {
            return rejectAndDelete(request.shareId, ShareHostOutcome.REJECTED_SIGNED_OUT)
        }
        val record =
            withContext(ioDispatcher) {
                ShareInboxStorage.sweepExpired(noBackupDir, nowMs)
                ShareInboxStorage.loadStagedShare(noBackupDir, request.shareId)
            }
        if (record == null || ShareTargetCore.isStagedShareExpired(record.createdAtMs, nowMs)) {
            return rejectAndDelete(request.shareId, ShareHostOutcome.REJECTED_MISSING_OR_EXPIRED)
        }
        val routing =
            ShareTargetCore.routeShare(
                items = record.acceptedDescriptors(),
                isGuest = isGuest,
                isSignedIn = true,
            )
        if (routing.rejectedReason == "guest_media_not_allowed") {
            return rejectAndDelete(request.shareId, ShareHostOutcome.REJECTED_GUEST_MEDIA)
        }
        val destination = request.destination ?: routing.primaryDestination
        if (destination == null || record.acceptedDescriptors().isEmpty()) {
            return rejectAndDelete(request.shareId, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        }
        return dispatchDestination(
            request = request,
            record = record,
            destination = destination,
            gateway = gateway,
            onOpenDirect = onOpenDirect,
            onOpenGroup = onOpenGroup,
            onOpenBackup = onOpenBackup,
        )
    }

    private suspend fun dispatchDestination(
        request: PendingShareHandoff,
        record: StagedShareRecord,
        destination: ShareRouteDestination,
        gateway: ShareConversationGateway?,
        onOpenDirect: (UUID) -> Unit,
        onOpenGroup: (UUID) -> Unit,
        onOpenBackup: () -> Unit,
    ): ShareHostOutcome =
        when (destination) {
            ShareRouteDestination.IMMERSION_BROWSER -> routeImmersionBrowser(record)
            ShareRouteDestination.TRANSLATE_GRAMMAR -> routeTranslateGrammar(record)
            ShareRouteDestination.OCR_PHOTO -> routeOcrPhoto(record)
            ShareRouteDestination.IMPORT_HISTORY ->
                routeImportHistory(record, gateway, onOpenBackup)
            ShareRouteDestination.WAYFIND -> routeWayfind(record)
            ShareRouteDestination.IMPORT_AVATAR_PACK,
            ShareRouteDestination.CUSTOM_SOUND_CANDIDATE ->
                routeStagedItemPreview(record, destination)
            ShareRouteDestination.ENCRYPTED_FILE,
            ShareRouteDestination.CHAT_MEDIA,
            ShareRouteDestination.VOICE_MESSAGE ->
                routeConversationOrMe(
                    request = request,
                    record = record,
                    destination = destination,
                    gateway = gateway,
                    onOpenDirect = onOpenDirect,
                    onOpenGroup = onOpenGroup,
                )
        }

    private suspend fun routeImmersionBrowser(record: StagedShareRecord): ShareHostOutcome {
        val url =
            record.acceptedDescriptors().firstOrNull { !it.textOrUrl.isNullOrBlank() }?.textOrUrl
        if (url == null || !ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url)) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        }
        pendingShare = null
        activeOverlay = ShareHostOverlay.ImmersionBrowser(record.id, url)
        withContext(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, record.id) }
        lastOutcome = ShareHostOutcome.ROUTED_IMMERSION_BROWSER
        return lastOutcome
    }

    private suspend fun routeTranslateGrammar(record: StagedShareRecord): ShareHostOutcome {
        val text =
            record
                .acceptedDescriptors()
                .firstOrNull { !it.textOrUrl.isNullOrBlank() }
                ?.textOrUrl
                ?.trim()
        if (text.isNullOrEmpty()) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        }
        pendingShare = null
        activeOverlay = ShareHostOverlay.TranslateGrammar(record.id, text)
        withContext(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, record.id) }
        lastOutcome = ShareHostOutcome.ROUTED_TRANSLATE_GRAMMAR
        return lastOutcome
    }

    private suspend fun routeOcrPhoto(record: StagedShareRecord): ShareHostOutcome {
        val imageItem =
            record.items.firstOrNull {
                it.rejectedReason == null &&
                    it.descriptor.kind == SharePayloadKind.IMAGE &&
                    it.relativePath != null
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        val file =
            withContext(ioDispatcher) {
                ShareInboxStorage.resolveStagedFile(noBackupDir, record.id, imageItem.relativePath)
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        pendingShare = null
        activeOverlay =
            ShareHostOverlay.OcrPhoto(
                shareId = record.id,
                imageFile = file,
                filename = imageItem.descriptor.filename,
                caption = imageItem.descriptor.textOrUrl,
            )
        lastOutcome = ShareHostOutcome.ROUTED_OCR_PHOTO
        return lastOutcome
    }

    private suspend fun routeImportHistory(
        record: StagedShareRecord,
        gateway: ShareConversationGateway?,
        onOpenBackup: () -> Unit,
    ): ShareHostOutcome {
        val account = gateway?.takeIf { it.ready }?.accountId
        if (account == null) {
            lastOutcome = ShareHostOutcome.WAITING_FOR_SESSION
            return lastOutcome
        }
        val backupItem =
            record.items.firstOrNull {
                it.rejectedReason == null &&
                    it.descriptor.kind == SharePayloadKind.HISTORY_BACKUP &&
                    it.relativePath != null
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        val copied =
            withContext(ioDispatcher) {
                val source =
                    ShareInboxStorage.resolveStagedFile(
                        noBackupDir,
                        record.id,
                        backupItem.relativePath,
                    ) ?: return@withContext null
                copyToHistoryTransferFile(source, account)
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        pendingShare = null
        pendingBackupFile?.delete()
        pendingBackupFile = copied
        withContext(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, record.id) }
        onOpenBackup()
        lastOutcome = ShareHostOutcome.ROUTED_IMPORT_HISTORY
        return lastOutcome
    }

    private suspend fun routeWayfind(record: StagedShareRecord): ShareHostOutcome {
        val raw =
            record
                .acceptedDescriptors()
                .firstOrNull { !it.textOrUrl.isNullOrBlank() }
                ?.textOrUrl
                ?.trim()
        val safeExternal = raw?.let(::safeWayfindUri)
        if (raw == null || safeExternal == null) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        }
        pendingShare = null
        activeOverlay =
            ShareHostOverlay.Wayfind(
                shareId = record.id,
                locationUri = raw,
                safeExternalUri = safeExternal,
            )
        withContext(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, record.id) }
        lastOutcome = ShareHostOutcome.ROUTED_WAYFIND
        return lastOutcome
    }

    private suspend fun routeStagedItemPreview(
        record: StagedShareRecord,
        destination: ShareRouteDestination,
    ): ShareHostOutcome {
        val expectedKind =
            if (destination == ShareRouteDestination.IMPORT_AVATAR_PACK) {
                SharePayloadKind.AVATAR_PACK
            } else {
                SharePayloadKind.AUDIO
            }
        val item =
            record.items.firstOrNull {
                it.rejectedReason == null &&
                    it.descriptor.kind == expectedKind &&
                    it.relativePath != null
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        val file =
            withContext(ioDispatcher) {
                ShareInboxStorage.resolveStagedFile(noBackupDir, record.id, item.relativePath)
            } ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        pendingShare = null
        activeOverlay =
            ShareHostOverlay.StagedItemPreview(
                shareId = record.id,
                destination = destination,
                filename = item.descriptor.filename,
                mimeType = item.descriptor.mimeType,
                sizeBytes = item.descriptor.sizeBytes,
                durationMs = item.descriptor.durationMs,
                file = file,
            )
        lastOutcome =
            if (destination == ShareRouteDestination.IMPORT_AVATAR_PACK) {
                ShareHostOutcome.ROUTED_IMPORT_AVATAR_PACK
            } else {
                ShareHostOutcome.ROUTED_CUSTOM_SOUND
            }
        return lastOutcome
    }

    private suspend fun routeConversationOrMe(
        request: PendingShareHandoff,
        record: StagedShareRecord,
        destination: ShareRouteDestination,
        gateway: ShareConversationGateway?,
        onOpenDirect: (UUID) -> Unit,
        onOpenGroup: (UUID) -> Unit,
    ): ShareHostOutcome {
        val stagedFiles = resolveAcceptedFiles(record)
        if (request.targetId == ShareReceiveActivity.TARGET_ME_ID) {
            pendingShare = null
            activeOverlay =
                ShareHostOverlay.MeCapture(record.id, record, stagedFiles, request.etiquette)
            if (stagedFiles.isEmpty()) {
                withContext(ioDispatcher) {
                    ShareInboxStorage.deleteStagedShare(noBackupDir, record.id)
                }
            }
            lastOutcome = ShareHostOutcome.ROUTED_ME_CAPTURE
            return lastOutcome
        }
        if (gateway == null || !gateway.ready) {
            lastOutcome = ShareHostOutcome.WAITING_FOR_SESSION
            return lastOutcome
        }
        val targetUuid =
            parseUuidOrNull(request.targetId)
                ?: return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_UNTRUSTED_TARGET)
        val acceptedItems = record.items.filter { it.rejectedReason == null }
        val initialText =
            acceptedItems
                .firstOrNull { !it.descriptor.textOrUrl.isNullOrBlank() }
                ?.descriptor
                ?.textOrUrl
                .orEmpty()
        val groupTitle = gateway.activeV2GroupTitle(targetUuid)
        if (groupTitle != null) {
            pendingShare = null
            onOpenGroup(targetUuid)
            activeOverlay =
                ShareHostOverlay.ConversationDraft(
                    shareId = record.id,
                    recipient = ShareRecipientTarget.Group(targetUuid, groupTitle),
                    destination = destination,
                    etiquette = request.etiquette,
                    items = acceptedItems,
                    stagedFiles = stagedFiles,
                    initialText = initialText,
                )
            if (stagedFiles.isEmpty()) {
                withContext(ioDispatcher) {
                    ShareInboxStorage.deleteStagedShare(noBackupDir, record.id)
                }
            }
            lastOutcome = ShareHostOutcome.ROUTED_CONVERSATION_GROUP
            return lastOutcome
        }
        if (!isTrustedDirectPeer(gateway, targetUuid)) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_UNTRUSTED_TARGET)
        }
        pendingShare = null
        onOpenDirect(targetUuid)
        activeOverlay =
            ShareHostOverlay.ConversationDraft(
                shareId = record.id,
                recipient =
                    ShareRecipientTarget.DirectPeer(
                        targetUuid,
                        gateway.peerDisplayName(targetUuid),
                    ),
                destination = destination,
                etiquette = request.etiquette,
                items = acceptedItems,
                stagedFiles = stagedFiles,
                initialText = initialText,
            )
        if (stagedFiles.isEmpty()) {
            withContext(ioDispatcher) {
                ShareInboxStorage.deleteStagedShare(noBackupDir, record.id)
            }
        }
        lastOutcome = ShareHostOutcome.ROUTED_CONVERSATION_DIRECT
        return lastOutcome
    }

    suspend fun commitConversationDraft(
        chat: ChatSession,
        draft: ShareHostOverlay.ConversationDraft,
        caption: String,
        etiquette: ShareEtiquetteMode,
    ): Result<Unit> =
        commitConversationDraftWithGateway(
            gateway = ChatSessionShareGateway(requireNotNull(appContext), chat),
            draft = draft,
            caption = caption,
            etiquette = etiquette,
        )

    internal suspend fun commitConversationDraftWithGateway(
        gateway: ShareConversationGateway,
        draft: ShareHostOverlay.ConversationDraft,
        caption: String,
        etiquette: ShareEtiquetteMode,
        senderTz: String = ZoneId.systemDefault().id,
    ): Result<Unit> {
        val (features, silent) =
            resolveEtiquetteFeatures(
                gateway = gateway,
                recipient = draft.recipient,
                etiquette = etiquette,
                senderTz = senderTz,
            )
        return try {
            if (draft.stagedFiles.isEmpty()) {
                commitTextDraft(gateway, draft.recipient, caption.trim(), features, silent)
            } else {
                commitAttachmentDraft(gateway, draft, caption.trim(), features, silent)
            }
            activeOverlay = null
            withContext(ioDispatcher) {
                ShareInboxStorage.deleteStagedShare(noBackupDir, draft.shareId)
            }
            Result.success(Unit)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    fun copyDraftToComposer(
        chat: ChatSession,
        draft: ShareHostOverlay.ConversationDraft,
        caption: String,
    ) {
        val trimmed = caption.trim()
        if (trimmed.isNotEmpty()) {
            when (val recipient = draft.recipient) {
                is ShareRecipientTarget.DirectPeer -> {
                    chat.saveCompose(trimmed, recipient.peerId)
                    chat.bumpRevision()
                }
                is ShareRecipientTarget.Group -> {
                    chat.groups?.scheduleDraft(recipient.groupId, trimmed)
                    chat.groups?.flushDraft(recipient.groupId)
                }
            }
        }
        dismissOverlay()
    }

    private suspend fun commitTextDraft(
        gateway: ShareConversationGateway,
        recipient: ShareRecipientTarget,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
    ) {
        require(text.isNotBlank()) { "Empty message" }
        when (recipient) {
            is ShareRecipientTarget.DirectPeer ->
                gateway.sendDirectText(recipient.peerId, text, features, silent)
            is ShareRecipientTarget.Group ->
                gateway.sendGroupMessage(
                    groupId = recipient.groupId,
                    text = text,
                    features = features,
                    silent = silent,
                    attachments = emptyList(),
                    onCommitted = {},
                )
        }
    }

    private suspend fun commitAttachmentDraft(
        gateway: ShareConversationGateway,
        draft: ShareHostOverlay.ConversationDraft,
        caption: String,
        features: ChatFeatures,
        silent: Boolean,
    ) {
        val account = requireNotNull(gateway.accountId) { "Account not ready" }
        val repo = gateway.createAttachmentRepository(account)
        val preview = repo.newPreview()
        try {
            val prepared =
                draft.items.mapNotNull { item ->
                    val rel = item.relativePath ?: return@mapNotNull null
                    val file = draft.stagedFiles[rel] ?: return@mapNotNull null
                    val kind = mapAttachmentKind(item.descriptor.kind, draft.destination)
                    prepareStagedAttachment(preview, file, kind, item)
                }
            require(prepared.isNotEmpty()) { "No staged attachments" }
            when (val recipient = draft.recipient) {
                is ShareRecipientTarget.DirectPeer -> {
                    gateway.requirePeerMedia(recipient.peerId)
                    prepared.forEachIndexed { idx, manifest ->
                        val itemText = synthesizeAttachmentText(caption, idx, manifest)
                        repo.adopt(preview, manifest) { committed ->
                            gateway.sendDirectMedia(
                                peerId = recipient.peerId,
                                text = itemText,
                                manifest = manifest,
                                features = features,
                                silent = silent,
                                onCommitted = committed,
                            )
                        }
                    }
                    gateway.requestSynchronize()
                }
                is ShareRecipientTarget.Group -> {
                    prepared.forEachIndexed { idx, manifest ->
                        val itemText = synthesizeAttachmentText(caption, idx, manifest)
                        repo.adopt(preview, manifest) { committed ->
                            gateway.sendGroupMessage(
                                groupId = recipient.groupId,
                                text = itemText,
                                features = features,
                                silent = silent,
                                attachments = listOf(manifest),
                                onCommitted = committed,
                            )
                        }
                    }
                }
            }
        } finally {
            preview.closePreview()
        }
    }

    private suspend fun prepareStagedAttachment(
        preview: AttachmentRepository,
        file: File,
        kind: AttachmentKind,
        item: StagedShareItem,
    ): AttachmentManifest {
        if (kind == AttachmentKind.VOICE) {
            return try {
                preview.prepareFile(
                    sourceFile = file,
                    kind = AttachmentKind.VOICE,
                    displayFilename = item.descriptor.filename,
                    declaredMime = item.descriptor.mimeType,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                preview.prepareFile(
                    sourceFile = file,
                    kind = AttachmentKind.FILE,
                    displayFilename = item.descriptor.filename,
                    declaredMime = item.descriptor.mimeType,
                )
            }
        }
        return preview.prepareFile(
            sourceFile = file,
            kind = kind,
            displayFilename = item.descriptor.filename,
            declaredMime = item.descriptor.mimeType,
        )
    }

    private suspend fun resolveAcceptedFiles(record: StagedShareRecord): Map<String, File> =
        withContext(ioDispatcher) {
            val out = LinkedHashMap<String, File>()
            record.items.forEach { item ->
                val rel = item.relativePath
                if (item.rejectedReason == null && rel != null) {
                    ShareInboxStorage.resolveStagedFile(noBackupDir, record.id, rel)?.let {
                        out[rel] = it
                    }
                }
            }
            out
        }

    fun openLauncherShortcutTarget(model: VipiModel, targetId: String): Boolean {
        if (targetId == ShareReceiveActivity.TARGET_ME_ID) return false
        if (
            model.deletion.active ||
                model.authentication.userID == null ||
                model.authentication.isGuest
        ) {
            return false
        }
        val uuid = parseUuidOrNull(targetId) ?: return false
        val activeChat = model.chat ?: return false
        if (!activeChat.ready || activeChat.isSessionClosed || activeChat.isGuest) return false
        val groups = activeChat.groups
        val group = groups?.takeIf { it.isActive(uuid) }?.group(uuid)
        if (group != null && group.isV2 && group.role(groups.account) != null) {
            model.openNotification(null, model.authentication.userID, targetId)
            return true
        }
        if (!isTrustedDirectPeer(activeChat, uuid)) return false
        model.openNotification(targetId, model.authentication.userID, null)
        return true
    }

    private fun copyToHistoryTransferFile(source: File, account: UUID): File? {
        if (!source.isFile || source.length() !in 1..HistoryBackupCodec.MAX_FILE_BYTES) return null
        val dest =
            if (appContext != null) {
                HistoryTransferFiles.temporary(appContext, account)
            } else {
                val transferDir = File(noBackupDir, "history-transfer/$account").apply { mkdirs() }
                File(transferDir, "import-${UUID.randomUUID()}.vipihistory")
            }
        return try {
            source.inputStream().use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(65_536)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        require(total <= HistoryBackupCodec.MAX_FILE_BYTES)
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            }
            check(dest.setWritable(false, true))
            dest
        } catch (_: Exception) {
            dest.delete()
            null
        }
    }

    private suspend fun rejectAndDelete(
        shareId: String,
        outcome: ShareHostOutcome,
    ): ShareHostOutcome {
        pendingShare = null
        lastOutcome = outcome
        withContext(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, shareId) }
        return outcome
    }

    private fun deleteShareAsync(shareId: String) {
        scope.launch(ioDispatcher) { ShareInboxStorage.deleteStagedShare(noBackupDir, shareId) }
    }

    internal fun isTrustedDirectPeer(chat: ChatSession, peerId: UUID): Boolean =
        isTrustedDirectPeer(
            ownId = chat.profile?.id,
            peerId = peerId,
            acceptedPeers = chat.acceptedPeers,
            blockedPeers = chat.blockedPeers,
            pendingRequestPeers = chat.pendingRequestPeers,
            peersNeedingRecovery = chat.peersNeedingRecovery,
            isMessageRequestLive = chat::isMessageRequestLive,
        )

    internal fun isTrustedDirectPeer(gateway: ShareConversationGateway, peerId: UUID): Boolean =
        isTrustedDirectPeer(
            ownId = gateway.accountId,
            peerId = peerId,
            acceptedPeers = gateway.acceptedPeers,
            blockedPeers = gateway.blockedPeers,
            pendingRequestPeers = gateway.pendingRequestPeers,
            peersNeedingRecovery = gateway.peersNeedingRecovery,
            isMessageRequestLive = gateway::isMessageRequestLive,
        )

    private fun parseUuidOrNull(raw: String): UUID? =
        try {
            UUID.fromString(raw)
        } catch (_: IllegalArgumentException) {
            null
        }

    companion object {
        internal fun isTrustedDirectPeer(
            ownId: UUID?,
            peerId: UUID,
            acceptedPeers: Set<UUID>,
            blockedPeers: Set<UUID>,
            pendingRequestPeers: Set<UUID>,
            peersNeedingRecovery: Set<UUID>,
            isMessageRequestLive: (UUID) -> Boolean,
        ): Boolean {
            if (peerId == ownId) return false
            if (peerId !in acceptedPeers) return false
            if (peerId in blockedPeers) return false
            if (peerId in pendingRequestPeers) return false
            if (peerId in peersNeedingRecovery) return false
            if (isMessageRequestLive(peerId)) return false
            return true
        }

        internal fun synthesizeAttachmentText(
            caption: String,
            itemIndex: Int,
            manifest: AttachmentManifest,
        ): String {
            val trimmed = if (itemIndex == 0) caption.trim() else ""
            if (trimmed.isNotEmpty()) return trimmed
            return when (manifest.kind) {
                AttachmentKind.PHOTO -> "Photo"
                AttachmentKind.VIDEO -> "Video"
                AttachmentKind.VOICE -> "Voice message"
                AttachmentKind.FILE ->
                    ShareTargetCore.sanitizeFilename(manifest.filename).ifBlank { "File" }
            }
        }

        internal fun resolveEtiquetteFeatures(
            gateway: ShareConversationGateway,
            recipient: ShareRecipientTarget,
            etiquette: ShareEtiquetteMode,
            senderTz: String = ZoneId.systemDefault().id,
        ): Pair<ChatFeatures, Boolean> =
            when (etiquette) {
                ShareEtiquetteMode.SEND_NOW -> ChatFeatures.EMPTY to false
                ShareEtiquetteMode.SEND_QUIETLY ->
                    ChatFeatures(etiquette = EtiquettePayload(mode = EtiquetteMode.SILENT)) to true
                ShareEtiquetteMode.NEXT_OPEN_WINDOW -> {
                    val nowMs = gateway.nowMs
                    val activeHint =
                        (recipient as? ShareRecipientTarget.DirectPeer)
                            ?.let { gateway.peerRoutineHint(it.peerId) }
                            ?.validated()
                            ?.takeIf { it.enabled && it.tz != null }
                    if (activeHint != null) {
                        val slot =
                            EtiquetteSlotResolver.resolveBucket(
                                bucket = EtiquetteBucket.NEXT_OPEN,
                                nowMs = nowMs,
                                senderTz = senderTz,
                                peerRoutineHint = activeHint,
                                peerTimezoneId = activeHint.tz,
                            )
                        val payload =
                            EtiquettePayload(
                                    mode = EtiquetteMode.DEFER,
                                    bucket = EtiquetteBucket.NEXT_OPEN,
                                    deliverAlertAtMs = slot.deliverAlertAtMs,
                                    targetTz = slot.targetTz,
                                )
                                .clamped(nowMs)
                        ChatFeatures(etiquette = payload) to true
                    } else {
                        ChatFeatures(etiquette = EtiquettePayload(mode = EtiquetteMode.SILENT)) to
                            true
                    }
                }
            }

        /**
         * Canonicalizes and validates a `WAYFIND` location string identically to iOS `safeMapsURL`:
         * single-line `geo:lat,lon` coordinates or
         * `ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl` strictly on allowlisted public map
         * hosts.
         */
        internal fun safeWayfindUri(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            if (ShareTargetCore.classifyTextOrUrl(trimmed) != SharePayloadKind.LOCATION) {
                return null
            }
            if (trimmed.lowercase(Locale.ROOT).startsWith("geo:")) {
                val body = trimmed.substring(4).substringBefore('?').substringBefore(';')
                val parts = body.split(',')
                if (parts.size < 2) return null
                val lat = parts[0].toDoubleOrNull() ?: return null
                val lon = parts[1].toDoubleOrNull() ?: return null
                if (lat.isNaN() || lon.isNaN() || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                    return null
                }
                return "geo:$lat,$lon"
            }
            if (!ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(trimmed)) return null
            return trimmed
        }

        internal fun mapAttachmentKind(
            payloadKind: SharePayloadKind,
            destination: ShareRouteDestination,
        ): AttachmentKind =
            when {
                destination == ShareRouteDestination.ENCRYPTED_FILE -> AttachmentKind.FILE
                payloadKind == SharePayloadKind.IMAGE -> AttachmentKind.PHOTO
                payloadKind == SharePayloadKind.VIDEO -> AttachmentKind.VIDEO
                payloadKind == SharePayloadKind.AUDIO -> AttachmentKind.VOICE
                else -> AttachmentKind.FILE
            }
    }
}
