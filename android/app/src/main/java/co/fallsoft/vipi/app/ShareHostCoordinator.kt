package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.isMessageRequestLive
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.media.AttachmentKind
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

    data class Wayfind(override val shareId: String, val locationUri: String) : ShareHostOverlay {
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
 * Coordinates live host execution for staged Universal Shares handed off from
 * [ShareReceiveActivity]. Loads manifests strictly on [ioDispatcher], enforces expiry, signed-out,
 * guest, SSRF, and trusted-target checks, routes every [ShareRouteDestination], and deletes staged
 * files only after handoff succeeds or is cancelled.
 */
internal class ShareHostCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val noBackupDir: File = appContext.noBackupFilesDir,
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
            ShareDirectShortcuts.clearAllShortcuts(appContext)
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
            chat = chat,
            onOpenDirect = onOpenDirect,
            onOpenGroup = onOpenGroup,
            onOpenBackup = onOpenBackup,
        )
    }

    private suspend fun dispatchDestination(
        request: PendingShareHandoff,
        record: StagedShareRecord,
        destination: ShareRouteDestination,
        chat: ChatSession?,
        onOpenDirect: (UUID) -> Unit,
        onOpenGroup: (UUID) -> Unit,
        onOpenBackup: () -> Unit,
    ): ShareHostOutcome =
        when (destination) {
            ShareRouteDestination.IMMERSION_BROWSER -> routeImmersionBrowser(record)
            ShareRouteDestination.TRANSLATE_GRAMMAR -> routeTranslateGrammar(record)
            ShareRouteDestination.OCR_PHOTO -> routeOcrPhoto(record)
            ShareRouteDestination.IMPORT_HISTORY -> routeImportHistory(record, chat, onOpenBackup)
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
                    chat = chat,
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
        activeOverlay = ShareHostOverlay.OcrPhoto(record.id, file, imageItem.descriptor.filename)
        lastOutcome = ShareHostOutcome.ROUTED_OCR_PHOTO
        return lastOutcome
    }

    private suspend fun routeImportHistory(
        record: StagedShareRecord,
        chat: ChatSession?,
        onOpenBackup: () -> Unit,
    ): ShareHostOutcome {
        if (chat == null || !chat.ready || chat.profile?.id == null) {
            lastOutcome = ShareHostOutcome.WAITING_FOR_SESSION
            return lastOutcome
        }
        val account = requireNotNull(chat.profile).id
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
        val validLocation =
            raw != null &&
                (ShareTargetCore.classifyTextOrUrl(raw) == SharePayloadKind.LOCATION ||
                    ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(raw))
        if (!validLocation) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_INVALID_PAYLOAD)
        }
        val safeLocation = checkNotNull(raw)
        pendingShare = null
        activeOverlay = ShareHostOverlay.Wayfind(record.id, safeLocation)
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
        chat: ChatSession?,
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
        if (chat == null || !chat.ready) {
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
        val group = chat.groups?.takeIf { it.isActive(targetUuid) }?.group(targetUuid)
        if (group != null && group.role(requireNotNull(chat.groups).account) != null) {
            pendingShare = null
            onOpenGroup(targetUuid)
            activeOverlay =
                ShareHostOverlay.ConversationDraft(
                    shareId = record.id,
                    recipient = ShareRecipientTarget.Group(targetUuid, group.title),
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
        if (!isTrustedDirectPeer(chat, targetUuid)) {
            return rejectAndDelete(record.id, ShareHostOutcome.REJECTED_UNTRUSTED_TARGET)
        }
        pendingShare = null
        onOpenDirect(targetUuid)
        activeOverlay =
            ShareHostOverlay.ConversationDraft(
                shareId = record.id,
                recipient = ShareRecipientTarget.DirectPeer(targetUuid, chat.name(targetUuid)),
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
    ): Result<Unit> {
        val silent = etiquette != ShareEtiquetteMode.SEND_NOW
        return try {
            if (draft.stagedFiles.isEmpty()) {
                commitTextDraft(chat, draft.recipient, caption.trim(), silent)
            } else {
                commitAttachmentDraft(chat, draft, caption.trim(), silent)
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
        chat: ChatSession,
        recipient: ShareRecipientTarget,
        text: String,
        silent: Boolean,
    ) {
        require(text.isNotBlank()) { "Empty message" }
        when (recipient) {
            is ShareRecipientTarget.DirectPeer -> {
                chat.sendWithFeaturesAsync(
                    text = text,
                    peer = recipient.peerId,
                    features = ChatFeatures.EMPTY,
                    silent = silent,
                )
                chat.requestSynchronize()
            }
            is ShareRecipientTarget.Group -> {
                val groups = requireNotNull(chat.groups)
                val group = requireNotNull(groups.group(recipient.groupId))
                checkNotNull(groups.enqueueOutgoing(group, text, silent = silent))
            }
        }
    }

    private suspend fun commitAttachmentDraft(
        chat: ChatSession,
        draft: ShareHostOverlay.ConversationDraft,
        caption: String,
        silent: Boolean,
    ) {
        val account = requireNotNull(chat.profile?.id) { "Account not ready" }
        val repo = AttachmentRepository(appContext, account)
        val preview = repo.newPreview()
        try {
            val prepared =
                draft.items.mapNotNull { item ->
                    val rel = item.relativePath ?: return@mapNotNull null
                    val file = draft.stagedFiles[rel] ?: return@mapNotNull null
                    val kind = mapAttachmentKind(item.descriptor.kind, draft.destination)
                    preview.prepare(
                        uri = Uri.fromFile(file),
                        kind = kind,
                        displayFilename = item.descriptor.filename,
                        declaredMime = item.descriptor.mimeType,
                    )
                }
            require(prepared.isNotEmpty()) { "No staged attachments" }
            when (val recipient = draft.recipient) {
                is ShareRecipientTarget.DirectPeer -> {
                    chat.requirePeerMedia(recipient.peerId)
                    prepared.forEachIndexed { idx, manifest ->
                        repo.adopt(preview, manifest) { committed ->
                            chat.sendMediaWithFeatures(
                                text = if (idx == 0) caption else "",
                                peer = recipient.peerId,
                                manifest = manifest,
                                features = ChatFeatures.EMPTY,
                                onCommitted = committed,
                                silent = silent,
                            )
                        }
                    }
                    chat.requestSynchronize()
                }
                is ShareRecipientTarget.Group -> {
                    val groups = requireNotNull(chat.groups)
                    val group = requireNotNull(groups.group(recipient.groupId))
                    prepared.forEachIndexed { idx, manifest ->
                        repo.adopt(preview, manifest) { committed ->
                            checkNotNull(
                                groups.enqueueOutgoing(
                                    group = group,
                                    text = if (idx == 0) caption else "",
                                    silent = silent,
                                    attachments = listOf(manifest),
                                    onCommitted = { committed() },
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            preview.closePreview()
        }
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

    fun openLauncherShortcutTarget(model: VipiModel, targetId: String) {
        if (targetId == ShareReceiveActivity.TARGET_ME_ID) return
        val uuid = parseUuidOrNull(targetId) ?: return
        val activeChat = model.chat
        val isGroup = activeChat?.groups?.isActive(uuid) == true
        if (isGroup) {
            model.openNotification(null, model.authentication.userID, targetId)
        } else {
            model.openNotification(targetId, model.authentication.userID, null)
        }
    }

    private fun copyToHistoryTransferFile(source: File, account: UUID): File? {
        if (!source.isFile || source.length() !in 1..HistoryBackupCodec.MAX_FILE_BYTES) return null
        val dest = HistoryTransferFiles.temporary(appContext, account)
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

    private fun isTrustedDirectPeer(chat: ChatSession, peerId: UUID): Boolean {
        if (peerId == chat.profile?.id) return false
        if (peerId in chat.blockedPeers) return false
        if (peerId in chat.pendingRequestPeers) return false
        if (peerId in chat.peersNeedingRecovery) return false
        if (chat.isMessageRequestLive(peerId)) return false
        return peerId in chat.contacts || chat.threads.any { it.peer == peerId }
    }

    private fun parseUuidOrNull(raw: String): UUID? =
        try {
            UUID.fromString(raw)
        } catch (_: IllegalArgumentException) {
            null
        }

    companion object {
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
