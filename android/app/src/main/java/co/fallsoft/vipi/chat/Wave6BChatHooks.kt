package co.fallsoft.vipi.chat

import android.content.Context
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceWaveformCache
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundStore
import java.util.UUID
import org.json.JSONObject

/**
 * Centralized Wave 6B-1 protocol & atomic-purge hooks keeping `MessageJournal`, `GroupsCrypto`,
 * `MessageRequests`, `GroupsStore`, and `AccountDeletion` concise and strictly modular.
 */
internal object Wave6BChatHooks {
    fun onDirectSaveDraftInTransaction(
        vault: VaultStore,
        recipient: UUID,
        features: ChatFeatures,
        nowMs: Long,
    ) {
        features.collabObj?.let { obj ->
            VipiCollabStore.applyLocalInTransaction(vault, ConversationRef.Direct(recipient), obj)
        }
        features.callMe?.let { ping ->
            CallMeStore.recordOutgoingInTransaction(vault, recipient, ping, nowMs)
        }
    }

    fun onDirectQueuePayloadInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        recipient: UUID,
        peerDevice: String?,
        messageId: UUID,
        features: ChatFeatures,
        nowMs: Long,
        maxPayloadBytes: Int = MessageJournal.MAX_PIGGYBACK_PAYLOAD_BYTES,
    ) {
        if (features.reaction == null && features.callSignal == null) {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault = vault,
                payload = payload,
                ref = ConversationRef.Direct(recipient),
                peer = recipient,
                peerDevice = peerDevice,
                messageId = messageId,
                nowMs = nowMs,
                maxPayloadBytes = maxPayloadBytes,
            )
        }
    }

    fun onDirectReceiveInTransaction(
        vault: VaultStore,
        sender: UUID,
        payload: JSONObject,
        features: ChatFeatures,
        nowMs: Long,
    ) {
        payload.opt(PeerPaymentProfile.FIELD_NAME)?.let { rawProfile ->
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault = vault,
                peer = sender,
                raw = rawProfile,
                nowMs = nowMs,
                requireDirectTrust = true,
            )
        }
        features.collabObj?.let { obj ->
            VipiCollabStore.receiveInTransaction(
                vault = vault,
                ref = ConversationRef.Direct(sender),
                sender = sender,
                incoming = obj,
                nowMs = nowMs,
            )
        }
        features.callMe?.let { ping ->
            CallMeStore.receiveInTransaction(
                vault = vault,
                peer = sender,
                payload = ping,
                nowMs = nowMs,
            )
        }
    }

    fun onDirectOutgoingStatusInTransaction(
        vault: VaultStore,
        messageId: UUID,
        status: String,
    ) {
        PeerPaymentProfileStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = messageId,
            status = status,
            acceptOnAccepted = false,
        )
    }

    fun onPeerBlockedInTransaction(vault: VaultStore, peer: UUID) {
        PeerPaymentProfileStore.wipePeerEverywhereInTransaction(vault, peer)
        CallMeStore.wipeDirectInTransaction(vault, peer)
    }

    fun onDirectConversationDeleteInTransaction(vault: VaultStore, peer: UUID) {
        VipiCollabStore.purgeConversationInTransaction(vault, ConversationRef.Direct(peer))
        CallMeStore.wipeDirectInTransaction(vault, peer)
        PeerPaymentProfileStore.wipeDirectInTransaction(vault, peer)
    }

    fun onGroupSaveMessageInTransaction(vault: VaultStore, message: GroupMessage) {
        if (message.sender == vault.account && message.features.collabObj != null) {
            VipiCollabStore.applyLocalInTransaction(
                vault = vault,
                ref = ConversationRef.Group(message.group),
                incoming = message.features.collabObj,
            )
        }
    }

    fun onGroupPreparePayloadInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        groupId: UUID,
        peer: UUID,
        peerDevice: String?,
        messageId: UUID,
        features: ChatFeatures,
        nowMs: Long,
    ) {
        if (features.reaction == null) {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault = vault,
                payload = payload,
                ref = ConversationRef.Group(groupId),
                peer = peer,
                peerDevice = peerDevice,
                messageId = messageId,
                nowMs = nowMs,
            )
        }
    }

    fun onGroupDeliveryStatusInTransaction(
        vault: VaultStore,
        deliveryId: UUID,
        status: String,
    ) {
        PeerPaymentProfileStore.recordOutgoingStatusInTransaction(
            vault = vault,
            messageId = deliveryId,
            status = status,
            acceptOnAccepted = true,
        )
    }

    fun onGroupReceiveInTransaction(
        vault: VaultStore,
        groupId: UUID,
        sender: UUID,
        payload: JSONObject,
        features: ChatFeatures,
        nowMs: Long,
    ) {
        payload.opt(PeerPaymentProfile.FIELD_NAME)?.let { rawProfile ->
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault = vault,
                peer = sender,
                raw = rawProfile,
                nowMs = nowMs,
                requireDirectTrust = false,
            )
        }
        features.collabObj?.let { obj ->
            VipiCollabStore.receiveInTransaction(
                vault = vault,
                ref = ConversationRef.Group(groupId),
                sender = sender,
                incoming = obj,
                nowMs = nowMs,
            )
        }
    }

    fun onGroupReleaseAuthorizedInTransaction(vault: VaultStore, message: GroupMessage) {
        if (message.delivery == GroupDelivery.RECEIVED && message.features.collabObj != null) {
            VipiCollabStore.receiveInTransaction(
                vault = vault,
                ref = ConversationRef.Group(message.group),
                sender = message.sender,
                incoming = message.features.collabObj,
            )
        }
    }

    fun onGroupPurgeInTransaction(vault: VaultStore, groupId: UUID) {
        VipiCollabStore.purgeConversationInTransaction(vault, ConversationRef.Group(groupId))
        PeerPaymentProfileStore.wipeGroupInTransaction(vault, groupId)
        PeerLearningContextStore.wipeGroupInTransaction(vault, groupId)
        CustomSoundStore.wipeGroupInTransaction(vault, groupId)
    }

    fun bumpGlobalPurgeEpochs() {
        VipiCollabStore.bumpGlobalPurgeEpoch()
        CallMeStore.bumpGlobalPurgeEpoch()
        PeerPaymentProfileStore.bumpGlobalPurgeEpoch()
        VoicePlaybackResumeStore.bumpGlobalPurgeEpoch()
        VoiceTranscriptCache.bumpGlobalPurgeEpoch()
        VoiceWaveformCache.clearAll()
    }

    fun onAccountEraseLocal(context: Context) {
        bumpGlobalPurgeEpochs()
        CallMeReminderWorker.cancelAll(context)
        VoiceCallController.onAccountSignedOutIfInitialized()
    }
}
