package co.fallsoft.vipi.chat

import android.content.Context
import android.graphics.Bitmap
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.MediaActionFailure
import co.fallsoft.vipi.media.PhotoTooLarge
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun ChatSession.verifyPeerMediaCapability(peer: UUID) {
    val device = eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
    val store = requireNotNull(sessionVault)
    val known = store.transaction {
        store.get("peer-device", peer.toString())?.toString(Charsets.UTF_8)
    }
    val result =
        try {
            sessionRequest("GET", "/v1/media/capability/$peer", device = device)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: IOException) {
            if (failure is ServiceFailure && failure.status == 404) {
                store.transaction { store.remove("peer-media-device", peer.toString()) }
                throw ServiceFailure(0, "media_peer_unavailable")
            }
            // Only a previously observed capability for this exact Signal device can qualify an
            // offline draft.
            val transient = failure !is ServiceFailure || failure.status >= 500
            val cached = store.transaction {
                store.get("peer-media-device", peer.toString())?.toString(Charsets.UTF_8)
            }
            if (
                transient &&
                    known != null &&
                    known == cached &&
                    eventDevice() == device &&
                    peer !in peersNeedingRecovery &&
                    peer !in blockedPeers
            )
                return
            throw failure
        }
    check(
        device == eventDevice() &&
            !isSessionClosed &&
            peer !in blockedPeers &&
            peer !in peersNeedingRecovery
    )
    if (result.optInt("version") != 1 || result.isNull("device_id")) {
        store.transaction { store.remove("peer-media-device", peer.toString()) }
        throw ServiceFailure(0, "media_peer_unavailable")
    }
    val target = UUID.fromString(result.getString("device_id"))
    if (known != null && known != target.toString()) throw PeerIdentityChanged(peer)
    store.transaction {
        store.put("peer-media-device", peer.toString(), target.toString().toByteArray())
    }
}

internal suspend fun ChatSession.openPeerMedia(
    peer: UUID,
    attachment: AttachmentManifest,
    repository: AttachmentRepository,
): File {
    val device = eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
    fun valid() =
        profile?.id == repository.account &&
            device == eventDevice() &&
            peer !in blockedPeers &&
            peer !in peersNeedingRecovery &&
            isTrustedLive(peer)
    check(valid())
    val file = repository.open(attachment, false, requireNotNull(sessionMediaTransport), device)
    if (!valid()) {
        file.delete()
        throw CancellationException("Chat changed")
    }
    return file
}

internal suspend fun ChatSession.openPeerPhoto(
    peer: UUID,
    manifest: AttachmentManifest,
    repository: AttachmentRepository,
): Bitmap {
    fun currentDevice(): DeviceCredential {
        ensureSessionOpen()
        require(
            profile?.id == repository.account &&
                peer !in blockedPeers &&
                peer !in peersNeedingRecovery &&
                isTrustedLive(peer)
        )
        return eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
    }
    val device = currentDevice()
    val image =
        repository.viewPhoto(
            manifest,
            sessionMediaTransport ?: throw ServiceFailure(0, "media_not_enabled"),
            device,
        )
    check(currentDevice() == device)
    return image
}

internal suspend fun ChatSession.loadPeerPhotoThumbnail(
    peer: UUID,
    manifest: AttachmentManifest,
    repository: AttachmentRepository,
): Bitmap? {
    if (!isTrustedLive(peer)) return null
    fun currentDevice(): DeviceCredential {
        ensureSessionOpen()
        require(
            profile?.id == repository.account &&
                peer !in blockedPeers &&
                peer !in peersNeedingRecovery &&
                isTrustedLive(peer)
        )
        return eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
    }
    val device = currentDevice()
    val image =
        repository.fetchPhotoThumbnail(
            manifest,
            sessionMediaTransport ?: throw ServiceFailure(0, "media_not_enabled"),
            device,
        )
    check(currentDevice() == device)
    return image
}

internal suspend fun ChatSession.queuePeerReaction(
    peer: UUID,
    target: UUID,
    sender: UUID,
    emoji: String?,
): UUID {
    val device = requireNotNull(eventDevice())
    val store = requireNotNull(sessionVault)
    check(peer !in blockedPeers && peer !in peersNeedingRecovery && isTrustedLive(peer))
    val targetDeviceId = resolvePeerChatFeaturesDevice(this, store, peer, device)
    val targetMessage = requireNotNull(quoteTarget(peer, target, sender))
    require(targetMessage.state in setOf("accepted", "delivered", "read"))
    check(peer !in blockedPeers && peer !in peersNeedingRecovery && isTrustedLive(peer))
    val event = UUID.randomUUID()
    val now = effectiveServerNowMs
    store.transaction {
        check(store.get("peer-device", peer.toString())?.toString(Charsets.UTF_8) == targetDeviceId)
        val next =
            ConversationReactions(store)
                .next(ConversationRef.Direct(peer), target, sender, device.id, emoji)
        requireNotNull(sessionCore)
            .journal
            .saveDraftInTransaction(
                event,
                peer,
                ChatFeatures.EVENT_BODY,
                now,
                now,
                features = ChatFeatures(reaction = next),
            )
        store.put(
            "action-recipient-device",
            event.toString(),
            targetDeviceId.toByteArray(),
        )
        store.put("action-origin-device", event.toString(), device.id.toString().toByteArray())
    }
    return event
}

private suspend fun resolvePeerChatFeaturesDevice(
    session: ChatSession,
    store: co.fallsoft.vipi.crypto.VaultStore,
    peer: UUID,
    device: DeviceCredential,
): String {
    val known = store.transaction {
        store.get("peer-device", peer.toString())?.toString(Charsets.UTF_8)
    }
    val support =
        try {
            session.sessionRequest("GET", "/v1/people/$peer/chat-features", device = device)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: IOException) {
            if (failure is ServiceFailure && failure.status == 404) {
                store.transaction { store.remove("peer-chat-features-device", peer.toString()) }
                throw ServiceFailure(0, "chat_features_unavailable")
            }
            val transient = failure !is ServiceFailure || failure.status >= 500
            val cached = store.transaction {
                store.get("peer-chat-features-device", peer.toString())?.toString(Charsets.UTF_8)
            }
            if (
                transient &&
                    known != null &&
                    known == cached &&
                    session.eventDevice() == device &&
                    peer !in session.peersNeedingRecovery &&
                    peer !in session.blockedPeers
            ) {
                return known
            }
            throw failure
        }
    check(
        session.eventDevice() == device &&
            support.optInt("version") >= 1 &&
            !support.isNull("device_id")
    )
    val targetDeviceId = support.getString("device_id")
    store.transaction {
        store.put("peer-chat-features-device", peer.toString(), targetDeviceId.toByteArray())
    }
    return targetDeviceId
}

private fun finishOutgoingCommitOnMain(
    session: ChatSession,
    id: UUID,
    text: String,
    peer: UUID,
    features: ChatFeatures,
    preparedTranslation: FullMessageTranslation?,
    snapshot: ChatSession.ReloadedSessionSnapshot?,
    onCommitted: () -> Unit,
) {
    onCommitted()
    session.pendingRetryAttempts = 0
    session.pendingRetryJob?.cancel()
    session.pendingRetryJob = null
    if (!features.isNonTimelineEvent) {
        session.acceptedPeers = session.acceptedPeers + peer
        session.pendingRequestPeers = session.pendingRequestPeers - peer
        val owner = session.translationFor(ConversationRef.Direct(peer))
        val warm = preparedTranslation ?: owner?.consumeStagedTranslation(text)
        if (
            owner != null &&
                warm != null &&
                warm.original == text &&
                warm.practiceLanguage == owner.target &&
                warm.meaningLanguage == owner.source &&
                warm.mode == owner.mode
        ) {
            owner.seedPreparedTranslation(id.toString(), text, warm)
        }
        session.enqueueDurableTranslation(ConversationRef.Direct(peer), id.toString())
        session.notifyNewMessage(peer, id.toString(), text)
    }
    if (snapshot != null) {
        session.applySessionSnapshot(snapshot)
    } else {
        session.reloadSession()
    }
}

internal suspend fun enqueueOutgoingMessageAsync(
    session: ChatSession,
    text: String,
    peer: UUID,
    attachments: List<AttachmentManifest>,
    onCommitted: () -> Unit = {},
    consumeVoiceDraft: Boolean = false,
    features: ChatFeatures = ChatFeatures.EMPTY,
    preparedTranslation: FullMessageTranslation? = null,
    silent: Boolean = false,
): UUID {
    session.ensureSessionOpen()
    val activeCore = session.sessionCore
    if (!session.ready || activeCore == null) throw ServiceFailure(0, "device_not_ready")
    val now = session.effectiveServerNowMs
    if (peer in session.blockedPeers) throw ServiceFailure(0, "contact_blocked")
    if (peer in session.peersNeedingRecovery) throw PeerIdentityChanged(peer)
    val id = UUID.randomUUID()
    val history = session.sessionHistory
    val store = session.sessionVault
    val blocked = session.blockedPeers
    val snapshot =
        if (!features.isNonTimelineEvent) {
            var committed = false
            session.composeDraftDebouncer.runSerializedWriteAndClearIfUnchanged(
                key = peer,
                expectedText = text,
            ) { clearDraft ->
                activeCore.journal.saveDraft(
                    id,
                    peer,
                    text,
                    now,
                    now,
                    consumeCompose = clearDraft,
                    attachments = attachments,
                    consumeVoiceDraft = consumeVoiceDraft,
                    features = features,
                    silent = silent,
                )
                committed = true
            }
            if (!committed) throw CancellationException("Chat session closed")
            session.vaultWork.run { session.readSessionSnapshot(history, store, blocked) }
        } else {
            session.vaultWork.run {
                activeCore.journal.saveDraft(
                    id,
                    peer,
                    text,
                    now,
                    now,
                    consumeCompose = false,
                    attachments = attachments,
                    consumeVoiceDraft = consumeVoiceDraft,
                    features = features,
                    silent = silent,
                )
                session.readSessionSnapshot(history, store, blocked)
            }
        }
    withContext(Dispatchers.Main.immediate) {
        session.ensureSessionOpen()
        finishOutgoingCommitOnMain(
            session = session,
            id = id,
            text = text,
            peer = peer,
            features = features,
            preparedTranslation = preparedTranslation,
            snapshot = snapshot,
            onCommitted = onCommitted,
        )
    }
    return id
}

internal fun ChatSession.enqueueOutgoingMessage(
    text: String,
    peer: UUID,
    attachments: List<AttachmentManifest>,
    onCommitted: () -> Unit = {},
    consumeVoiceDraft: Boolean = false,
    features: ChatFeatures = ChatFeatures.EMPTY,
    preparedTranslation: FullMessageTranslation? = null,
    silent: Boolean = false,
): UUID {
    ensureSessionOpen()
    val activeCore = sessionCore
    if (!ready || activeCore == null) throw ServiceFailure(0, "device_not_ready")
    val now = effectiveServerNowMs
    if (peer in blockedPeers) throw ServiceFailure(0, "contact_blocked")
    if (peer in peersNeedingRecovery) throw PeerIdentityChanged(peer)
    val id = UUID.randomUUID()
    val save = { clearDraft: Boolean ->
        activeCore.journal.saveDraft(
            id,
            peer,
            text,
            now,
            now,
            consumeCompose = clearDraft,
            attachments = attachments,
            consumeVoiceDraft = consumeVoiceDraft,
            features = features,
            silent = silent,
        )
    }
    if (!features.isNonTimelineEvent) {
        if (!composeDraftDebouncer.writeSynchronously(peer) { save(true) }) {
            throw CancellationException("Chat session closed")
        }
    } else {
        save(false)
    }
    finishOutgoingCommitOnMain(
        session = this,
        id = id,
        text = text,
        peer = peer,
        features = features,
        preparedTranslation = preparedTranslation,
        snapshot = null,
        onCommitted = onCommitted,
    )
    return id
}

internal fun ChatSession.enqueueCallSignal(peer: UUID, signal: CallSignalPayload): UUID =
    enqueueOutgoingMessage(
        text = signal.fallbackText(),
        peer = peer,
        attachments = emptyList(),
        features = ChatFeatures(callSignal = signal),
        silent = signal.isSilentOnWire,
    )

internal suspend fun ChatSession.uploadDraftAttachments(
    activeCore: MessagingCore,
    attachments: List<AttachmentManifest>,
) {
    if (attachments.isEmpty()) return
    ensureSessionOpen()
    val bytes = sessionMediaTransport ?: throw ServiceFailure(0, "media_not_enabled")
    val repository = AttachmentRepository(appContext, requireNotNull(profile).id)
    for (manifest in attachments) {
        repository.ensureUploaded(manifest, sessionApi, bytes, activeCore.device)
        ensureSessionOpen()
        if (sessionCore !== activeCore) throw CancellationException("Account changed")
    }
}

internal fun isSessionFatalSendFailure(error: ServiceFailure): Boolean =
    error.status == 401 ||
        error.code in
            setOf(
                "device_revoked",
                "device_replacement_confirmation_required",
                "device_registration_conflict",
                "sign_in_required",
                "recent_sign_in_required",
            )

internal fun terminalSendState(error: ServiceFailure): String? =
    when {
        error.status == 410 && error.code == "message_expired" -> "expired"
        error.status == 413 || error.code == "media_too_large" -> "failed"
        error.status == 403 && error.code == "call_conversation_required" -> "failed"
        error.status == 404 && error.code == "recipient_unavailable" -> "failed"
        error.status == 409 &&
            error.code in
                setOf(
                    "recipient_identity_changed",
                    "message_id_conflict",
                    "media_id_conflict",
                    "recipient_media_unsupported",
                    "chat_features_unavailable",
                ) -> "failed"
        error.status == 400 &&
            error.code in
                setOf(
                    "invalid_ciphertext",
                    "invalid_ciphertext_size",
                    "invalid_cipher_type",
                ) -> "failed"
        else -> null
    }

private fun explainVaultStorageFailure(context: Context, error: Exception): String? =
    when (co.fallsoft.vipi.crypto.VaultSqliteDurability.findVaultStorageCause(error)) {
        is co.fallsoft.vipi.crypto.VaultFullException ->
            context.getString(R.string.vault_storage_full_banner)
        is co.fallsoft.vipi.crypto.VaultCorruptException ->
            context.getString(R.string.vault_storage_corrupt_banner)
        else -> null
    }

internal fun explainChatFailure(context: Context, error: Exception): String {
    explainVaultStorageFailure(context, error)?.let {
        return it
    }
    if (error is ServiceFailure && error.code == "chat_features_unavailable")
        return context.getString(R.string.message_react_unavailable)
    if (
        error is ServiceFailure &&
            error.code in
                setOf(
                    "media_peer_unavailable",
                    "media_not_enabled",
                    "recipient_media_unsupported",
                )
    )
        return context.getString(R.string.media_peer_unavailable)
    if (error is MediaActionFailure) return context.getString(error.label)
    if (error is PhotoTooLarge) return context.getString(R.string.photo_too_large)
    if (error is PeerIdentityChanged)
        return context.getString(R.string.security_peer_identity_changed_notice)
    if (error is ServiceFailure) {
        when (error.code) {
            "username_unavailable",
            "username_taken" -> return context.getString(R.string.profile_username_taken)
            "username_change_cooldown" ->
                return context.getString(R.string.profile_username_cooldown)
            "person_not_found" -> return context.getString(R.string.chat_username_not_found)
            "invalid_username" -> return context.getString(R.string.profile_username_invalid_short)
            "invalid_display_name",
            "display_name_too_long" ->
                return context.getString(R.string.profile_invalid_display_name)
            "own_username" -> return context.getString(R.string.chat_self_username_error)
            "service_not_available" -> return context.getString(R.string.auth_preview_not_enabled)
            "device_replacement_confirmation_required",
            "device_registration_conflict" ->
                return context.getString(R.string.device_recovery_active_elsewhere)
            "recent_sign_in_required",
            "sign_in_required",
            "device_revoked" -> return context.getString(R.string.auth_reconnect_required)
            "call_conversation_required" ->
                return context.getString(R.string.call_conversation_required_notice)
            "recipient_keys_unavailable" ->
                return context.getString(R.string.chat_friend_needs_open_vipi)
            "device_not_ready" -> return context.getString(R.string.chat_connect_finish_setup)
            "contact_blocked" -> return context.getString(R.string.chat_unblock_to_send)
            "message_expired" -> return context.getString(R.string.chat_message_expired_notice)
            "recipient_unavailable",
            "recipient_identity_changed",
            "message_id_conflict",
            "invalid_ciphertext",
            "invalid_ciphertext_size",
            "invalid_cipher_type" -> return context.getString(R.string.chat_message_delivery_failed)
        }
        if (error.status == 429) return context.getString(R.string.chat_rate_limited_notice)
    }
    return context.getString(R.string.chat_offline_saved_notice)
}
