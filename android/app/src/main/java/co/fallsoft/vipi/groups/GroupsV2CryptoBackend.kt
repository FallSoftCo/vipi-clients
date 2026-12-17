package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import java.util.UUID
import org.json.JSONObject
import org.signal.libsignal.protocol.DuplicateMessageException
import org.signal.libsignal.protocol.InvalidKeyException
import org.signal.libsignal.protocol.InvalidMessageException
import org.signal.libsignal.protocol.LegacyMessageException
import org.signal.libsignal.protocol.NoSessionException
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.UntrustedIdentityException
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.groups.InvalidSenderKeySessionException
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import org.signal.libsignal.protocol.message.SenderKeyMessage
import org.signal.libsignal.protocol.message.SignalMessage

/*
 * GroupsV2CryptoBackend — narrow cryptographic adapter decoupling libsignal-client 0.105.0
 * JNI calls from GroupsV2SenderKeys & GroupsV2Coordinator orchestration logic.
 *
 * Production always uses [LibsignalGroupsV2CryptoBackend]; JVM unit tests can exercise the full
 * coordinator state machine, vault transaction rollbacks, and cursor/skip invariants against a
 * deterministic authenticated cipher without Android JNI.
 */
internal interface GroupsV2CryptoBackend {
    val localDeviceId: UUID

    fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean

    fun deleteLocalSenderKeyInTransaction(groupId: UUID)

    fun deletePeerSenderKeyInTransaction(groupId: UUID, senderUserId: UUID) {}

    fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray

    fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray

    fun decryptBroadcastInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        ciphertext: ByteArray,
    ): BroadcastDecryptResult

    fun processSenderKeyDistributionInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        skdmBytes: ByteArray,
    )

    fun containsPeerSessionInTransaction(peerId: UUID): Boolean

    fun hasPeerSession(peerId: UUID): Boolean

    fun deletePeerSessionInTransaction(peerId: UUID)

    fun establishGroupPeer(
        peer: UUID,
        requestID: UUID,
        response: JSONObject,
        autoAcceptUnverifiedChange: Boolean,
    )

    fun sealPairwiseInTransaction(peerId: UUID, plaintext: ByteArray): Pair<Int, ByteArray>

    fun openPairwiseInTransaction(
        peerId: UUID,
        cipherType: Int,
        ciphertext: ByteArray,
    ): ByteArray
}

internal class LibsignalGroupsV2CryptoBackend(
    private val store: DurableSignalStore,
    private val core: MessagingCore,
) : GroupsV2CryptoBackend {
    private val localAddress
        get() = GroupsV2SenderKeys.senderAddress(store.vault.account)

    override val localDeviceId: UUID
        get() = core.device.id

    override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
        store.loadSenderKey(localAddress, groupId) != null

    override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
        store.deleteSenderKey(localAddress, groupId)
    }

    override fun deletePeerSenderKeyInTransaction(groupId: UUID, senderUserId: UUID) {
        store.deleteSenderKey(GroupsV2SenderKeys.senderAddress(senderUserId), groupId)
    }

    override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
        GroupSessionBuilder(store).create(localAddress, groupId).serialize()

    override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
        val cipher = GroupCipher(store, localAddress).encrypt(groupId, plaintext)
        require(cipher.type == CiphertextMessage.SENDERKEY_TYPE) {
            "Expected SENDERKEY_TYPE (${CiphertextMessage.SENDERKEY_TYPE}), got ${cipher.type}"
        }
        val serialized = cipher.serialize()
        require(serialized.size in 32..GroupsV2SenderKeys.MAX_BROADCAST_CIPHERTEXT_BYTES) {
            "Invalid Sender Key ciphertext size: ${serialized.size}"
        }
        return serialized
    }

    override fun decryptBroadcastInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        ciphertext: ByteArray,
    ): BroadcastDecryptResult {
        if (ciphertext.size !in 32..GroupsV2SenderKeys.MAX_BROADCAST_CIPHERTEXT_BYTES) {
            return BroadcastDecryptResult.Invalid("Invalid ciphertext size")
        }
        val skm =
            try {
                SenderKeyMessage(ciphertext)
            } catch (err: InvalidMessageException) {
                return BroadcastDecryptResult.Invalid(err.message ?: "invalid_sender_key_message")
            } catch (err: LegacyMessageException) {
                return BroadcastDecryptResult.Invalid(err.message ?: "legacy_sender_key_message")
            }
        if (skm.distributionId != groupId) {
            return BroadcastDecryptResult.Invalid(
                "Cross-group SenderKeyMessage distribution_id ${skm.distributionId} != $groupId"
            )
        }
        val senderAddr = GroupsV2SenderKeys.senderAddress(senderUserId)
        if (store.loadSenderKey(senderAddr, groupId) == null) {
            return BroadcastDecryptResult.MissingSenderKey(senderUserId)
        }
        return try {
            val clear = GroupCipher(store, senderAddr).decrypt(ciphertext)
            BroadcastDecryptResult.Decrypted(clear)
        } catch (_: NoSessionException) {
            BroadcastDecryptResult.MissingSenderKey(senderUserId)
        } catch (_: InvalidSenderKeySessionException) {
            BroadcastDecryptResult.MissingSenderKey(senderUserId)
        } catch (_: DuplicateMessageException) {
            BroadcastDecryptResult.Duplicate
        } catch (err: InvalidMessageException) {
            val message = err.message.orEmpty()
            if (GroupsV2SenderKeys.isMissingSenderKeyStateMessage(message)) {
                BroadcastDecryptResult.MissingSenderKey(senderUserId)
            } else {
                BroadcastDecryptResult.Invalid(message.ifEmpty { "invalid_sender_key_message" })
            }
        } catch (err: LegacyMessageException) {
            BroadcastDecryptResult.Invalid(err.message ?: "legacy_sender_key_message")
        } catch (err: AssertionError) {
            // libsignal-android 0.105.0 FilterExceptions wraps native InvalidKeyException
            // ("invalid signature detected") from GroupCipher.decrypt into an AssertionError.
            val cause = err.cause
            if (cause is InvalidKeyException) {
                BroadcastDecryptResult.Invalid(cause.message ?: "invalid_signature")
            } else {
                throw err
            }
        }
    }

    override fun processSenderKeyDistributionInTransaction(
        groupId: UUID,
        senderUserId: UUID,
        skdmBytes: ByteArray,
    ) {
        val skdm = SenderKeyDistributionMessage(skdmBytes)
        require(skdm.distributionId == groupId) {
            "SKDM distribution_id ${skdm.distributionId} does not match group $groupId"
        }
        GroupSessionBuilder(store).process(GroupsV2SenderKeys.senderAddress(senderUserId), skdm)
    }

    override fun containsPeerSessionInTransaction(peerId: UUID): Boolean =
        store.containsSession(GroupsV2SenderKeys.senderAddress(peerId))

    override fun hasPeerSession(peerId: UUID): Boolean = core.hasSession(peerId)

    override fun deletePeerSessionInTransaction(peerId: UUID) {
        store.deleteSession(GroupsV2SenderKeys.senderAddress(peerId))
    }

    override fun establishGroupPeer(
        peer: UUID,
        requestID: UUID,
        response: JSONObject,
        autoAcceptUnverifiedChange: Boolean,
    ) {
        core.keys.establishGroupPeer(
            peer = peer,
            requestID = requestID,
            response = response,
            autoAcceptUnverifiedChange = autoAcceptUnverifiedChange,
        )
    }

    override fun sealPairwiseInTransaction(
        peerId: UUID,
        plaintext: ByteArray,
    ): Pair<Int, ByteArray> {
        val peerAddr = GroupsV2SenderKeys.senderAddress(peerId)
        val cipher = SessionCipher(store, localAddress, peerAddr).encrypt(plaintext)
        return cipher.type to cipher.serialize()
    }

    override fun openPairwiseInTransaction(
        peerId: UUID,
        cipherType: Int,
        ciphertext: ByteArray,
    ): ByteArray {
        val peerAddr = GroupsV2SenderKeys.senderAddress(peerId)
        val cipher = SessionCipher(store, localAddress, peerAddr)
        return try {
            if (cipherType == 3) cipher.decrypt(PreKeySignalMessage(ciphertext))
            else cipher.decrypt(SignalMessage(ciphertext))
        } catch (_: UntrustedIdentityException) {
            throw PeerIdentityChanged(peerId)
        }
    }
}
