package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.media.MessageAttachments
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

internal object GroupsV2BroadcastCodec {
    fun buildBootstrapZlib(
        group: GroupSnapshot,
        membership: GroupsMembership,
        store: GroupsStore,
        keyGeneration: Int,
    ): ByteArray? {
        val approved = membership.current(group.id) ?: return null
        val v2Roster = approved.toV2Roster(group.epoch, group.maxMembers)
        val titleKeyB64 =
            GroupTitleCrypto.loadRecord(group.id, store.vault)?.key?.let {
                Base64.getEncoder().encodeToString(it)
            }
        return BootstrapRosterPacket(
                groupId = v2Roster.canonicalGroupId,
                epoch = group.epoch,
                revision = v2Roster.revision,
                keyGeneration = keyGeneration,
                maxMembers = group.maxMembers,
                rosterHash = GroupsV2RosterHash.compute(v2Roster),
                members = v2Roster.members,
                titleKeyB64 = titleKeyB64,
            )
            .encodeZlib()
    }

    fun buildBroadcastPayload(
        account: UUID,
        deviceId: UUID,
        store: GroupsStore,
        group: GroupSnapshot,
        message: GroupMessage,
        approvedRevision: Int,
        nowMs: Long,
    ): JSONObject {
        val payload =
            JSONObject()
                .put("version", 2)
                .put("kind", "group-v2")
                .put("id", message.id.toString().lowercase(Locale.ROOT))
                .put("sender", account.toString().lowercase(Locale.ROOT))
                .put("sender_device_id", deviceId.toString().lowercase(Locale.ROOT))
                .put("createdAt", message.createdAt)
                .put("text", message.text)
                .put("group_id", group.id.toString().lowercase(Locale.ROOT))
                .put("group_epoch", group.epoch)
                .put("group_message_id", message.id.toString().lowercase(Locale.ROOT))
                .put("group_revision", approvedRevision)
        message.features.writeWire(payload)
        if (message.attachments.isNotEmpty()) {
            payload.put(
                "attachments",
                MessageAttachments.json(
                    message.attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)
                ),
            )
        }
        val behavior = group.largeRoomBehavior
        if (!message.features.isNonTimelineEvent) {
            store.vault.transaction {
                if (behavior.broadcastPaymentProfile) {
                    Wave6BChatHooks.onGroupPreparePayloadInTransaction(
                        vault = store.vault,
                        payload = payload,
                        groupId = group.id,
                        peer = group.id,
                        peerDevice = "group-broadcast",
                        messageId = message.id,
                        features = message.features,
                        nowMs = nowMs,
                    )
                }
            }
        }
        return payload
    }

    fun resolveTitle(raw: GroupSnapshot, fallbackTitle: String, store: GroupsStore): GroupSnapshot {
        val resolved = GroupTitleCrypto.resolve(raw, store.vault)
        return if (resolved.title.isEmpty()) {
            resolved.copy(title = fallbackTitle.ifEmpty { "Encrypted group" })
        } else resolved
    }
}
