package co.fallsoft.vipi.groups

import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal class GroupsAPI(
    internal val transport: ChatTransport,
    internal val device: DeviceCredential,
) {
    val originalDeviceID: UUID
        get() = device.id

    val v2: GroupsV2Api = GroupsV2Api(transport, device)

    data class Listing(val groups: List<GroupSnapshot>, val invitations: List<GroupInvitation>)

    suspend fun list(): Listing {
        val o = transport.request("GET", "/v1/groups", device = device)
        return Listing(
            o.getJSONArray("groups").objects().map(GroupSnapshot::parse),
            o.getJSONArray("invitations").objects().map(GroupInvitation::parse),
        )
    }

    suspend fun detail(group: UUID) =
        GroupSnapshot.parse(transport.request("GET", "/v1/groups/$group", device = device))

    suspend fun create(id: UUID, title: String, initialMemberIds: Collection<UUID> = emptyList()) =
        GroupSnapshot.parse(
            transport.request(
                "POST",
                "/v1/groups",
                JSONObject().put("id", id).put("title", title).also { body ->
                    putInitialMemberIds(body, initialMemberIds)
                },
                device,
            )
        )

    suspend fun create(
        id: UUID,
        encryptedTitle: ByteArray,
        initialMemberIds: Collection<UUID> = emptyList(),
    ) =
        GroupSnapshot.parse(
            transport.request(
                "POST",
                "/v1/groups",
                JSONObject()
                    .put("id", id)
                    .put(
                        "encrypted_title",
                        java.util.Base64.getEncoder().encodeToString(encryptedTitle),
                    )
                    .also { body -> putInitialMemberIds(body, initialMemberIds) },
                device,
            )
        )

    private fun putInitialMemberIds(body: JSONObject, initialMemberIds: Collection<UUID>) {
        val ids = initialMemberIds.map { it.toString().lowercase() }.distinct().sorted().take(64)
        if (ids.isNotEmpty()) {
            body.put("initial_member_ids", JSONArray(ids))
        }
    }

    data class Changed(val snapshot: GroupSnapshot, val control: JSONObject?)

    suspend fun change(
        group: GroupSnapshot,
        method: String,
        suffix: String,
        request: UUID,
        fields: Map<String, String>,
        control: GroupFanout? = null,
    ): Changed {
        val body = JSONObject(fields).put("request_id", request).put("expected_epoch", group.epoch)
        control?.let { body.put("control", JSONObject(it.body)) }
        val response = transport.request(method, "/v1/groups/${group.id}$suffix", body, device)
        return Changed(GroupSnapshot.parse(response), response.optJSONObject("control_acceptance"))
    }

    suspend fun answer(
        invitation: GroupInvitation,
        accept: Boolean,
        request: UUID,
    ): GroupSnapshot? {
        val o =
            transport.request(
                "POST",
                "/v1/groups/${invitation.group}/invitations/${invitation.id}/${if (accept) "accept" else "decline"}",
                JSONObject().put("request_id", request).put("expected_epoch", invitation.epoch),
                device,
            )
        return if (accept) GroupSnapshot.parse(o) else null
    }

    suspend fun leave(group: GroupSnapshot, request: UUID, control: GroupFanout): JSONObject {
        val response =
            transport.request(
                "POST",
                "/v1/groups/${group.id}/leave",
                JSONObject()
                    .put("request_id", request)
                    .put("expected_epoch", group.epoch)
                    .put("control", JSONObject(control.body)),
                device,
            )
        require(response.getBoolean("left"))
        return response.getJSONObject("control_acceptance")
    }

    suspend fun leaveV2(group: GroupSnapshot, request: UUID) {
        val response =
            transport.request(
                "POST",
                "/v1/groups/${group.id}/leave",
                JSONObject().put("request_id", request).put("expected_epoch", group.epoch),
                device,
            )
        require(response.getBoolean("left"))
    }

    suspend fun recoverLeave(group: GroupSnapshot, request: UUID) {
        val response =
            transport.request(
                "POST",
                "/v1/groups/${group.id}/recover-leave",
                JSONObject().put("request_id", request.toString()),
                device,
            )
        require(response.optBoolean("left", true))
    }

    suspend fun sendControl(fanout: GroupFanout) =
        transport.request(
            "POST",
            "/v1/groups/${fanout.group}/controls",
            JSONObject(fanout.body),
            device,
        )

    suspend fun send(fanout: GroupFanout) =
        transport.request(
            "POST",
            "/v1/groups/${fanout.group}/messages",
            JSONObject(fanout.body),
            device,
        )

    suspend fun resolve(original: PreparedGroupOperation): GroupOperationResolution {
        val result =
            transport.request(
                "POST",
                "/v1/groups/${original.group}/operations/${original.request}/cancel",
                JSONObject(original.body),
                device,
            )
        return original.resolution(result)
    }

    suspend fun createInviteLink(
        group: UUID,
        claimTokenHash: String,
        encryptedPreview: ByteArray?,
        instantJoin: Boolean = false,
    ): GroupInviteLinkSummary {
        val body =
            JSONObject()
                .put("claim_token_hash", claimTokenHash)
                .put("instant_join", instantJoin)
                .also { obj ->
                    encryptedPreview?.let {
                        obj.put(
                            "encrypted_preview",
                            java.util.Base64.getEncoder().encodeToString(it),
                        )
                    }
                }
        return GroupInviteLinkSummary.parse(
            transport.request("POST", "/v1/groups/$group/invite-links", body, device)
        )
    }

    suspend fun revokeInviteLinks(group: UUID) {
        transport.request("DELETE", "/v1/groups/$group/invite-links", device = device)
    }

    suspend fun previewInviteLink(claimToken: String): GroupInviteLinkPreview =
        GroupInviteLinkPreview.parse(
            transport.request(
                "POST",
                "/v1/groups/invite-links/preview",
                JSONObject().put("claim_token", claimToken),
                device,
            )
        )

    suspend fun joinInviteLink(claimToken: String, request: UUID): GroupSnapshot =
        GroupSnapshot.parse(
            transport.request(
                "POST",
                "/v1/groups/invite-links/join",
                JSONObject().put("claim_token", claimToken).put("request_id", request),
                device,
            )
        )

    suspend fun joinInviteLinkV2(claimToken: String, request: UUID): GroupInviteLinkJoinResult {
        val response =
            transport.request(
                "POST",
                "/v1/groups/invite-links/join",
                JSONObject().put("claim_token", claimToken).put("request_id", request),
                device,
            )
        return if (response.optNonNullString("status") == "pending_approval") {
            GroupInviteLinkJoinResult.PendingApproval(
                groupId = response.uuid("group_id"),
                requestId = response.uuid("request_id"),
            )
        } else {
            GroupInviteLinkJoinResult.Joined(GroupSnapshot.parse(response))
        }
    }
}
