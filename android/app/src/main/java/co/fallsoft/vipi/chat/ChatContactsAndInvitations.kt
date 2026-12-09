package co.fallsoft.vipi.chat

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal suspend fun ChatSession.lookupPerson(input: String): ChatProfile {
    val activeCore = sessionCore
    val store = sessionVault
    if (!ready || activeCore == null || store == null) throw ServiceFailure(0, "device_not_ready")
    val username = normalizeLookupUsername(input)
    val value =
        ChatProfile.parse(sessionRequest("GET", "/v1/people/$username", device = activeCore.device))
    if (value.id == profile?.id) throw ServiceFailure(0, "own_username")
    val blocked = value.id in blockedPeers
    store.transaction {
        store.put(
            "contact",
            value.id.toString(),
            value.json().toString().toByteArray(Charsets.UTF_8),
        )
        if (!blocked && !MessageRequests.isBlockedInTransaction(store, value.id)) {
            MessageRequests.markAcceptedInTransaction(store, value.id)
        }
    }
    contacts = contacts + (value.id to value)
    if (!blocked) {
        acceptedPeers = acceptedPeers + value.id
        pendingRequestPeers = pendingRequestPeers - value.id
    }
    return value
}

internal suspend fun ChatSession.mintFriendInvitation(): String {
    check(ready && !needsReauthentication && profile != null)
    val url =
        try {
            sessionRequest("POST", "/v1/invitations").getString("url")
        } catch (failure: ServiceFailure) {
            val unavailable =
                (failure.status == 404 && failure.code == "invitation_endpoint_missing") ||
                    (failure.status == 503 && failure.code == "invitations_unavailable")
            if (!unavailable) throw failure
            val username = requireNotNull(profile).username
            val legacy = "https://api.mambovipi.app/invite/$username"
            require(FriendInvitationLink.username(legacy) == username)
            return legacy
        }
    require(FriendInvitationLink.token(url) != null)
    return url
}

internal suspend fun ChatSession.activateFriendInvitation(token: String, ownerSecret: String) {
    check(ready && profile != null && !needsReauthentication)
    check(
        sessionRequest(
                "POST",
                "/v1/invitations/activate",
                JSONObject().put("token", token).put("owner_secret", ownerSecret),
            )
            .getBoolean("activated")
    )
}

internal suspend fun ChatSession.claimFriendInvitation(token: String): ChatProfile? {
    check(eventDevice() != null)
    try {
        val response =
            sessionRequest("POST", "/v1/invitations/claim", JSONObject().put("token", token))
        return if (response.optString("status") == "awaiting_inviter") null
        else ChatProfile.parse(response.getJSONObject("inviter"))
    } catch (failure: ServiceFailure) {
        if (failure.status == 401) needsReauthentication = true
        throw failure
    }
}

internal fun ChatSession.persistInvitedFriend(friend: ChatProfile) {
    val store = requireNotNull(sessionVault)
    check(ready && !isSessionClosed && !needsReauthentication && store.account == profile?.id)
    if (friend.id == store.account || friend.id in blockedPeers)
        throw ServiceFailure(404, "invite_unavailable")
    val id = friend.id.toString()
    store.transaction {
        store.put("contact", id, friend.json().toString().toByteArray(Charsets.UTF_8))
        MessageRequests.markAcceptedInTransaction(store, friend.id)
        if (store.get("thread", id) == null) store.put("invited-thread", id, byteArrayOf(1))
    }
    contacts = contacts + (friend.id to friend)
    acceptedPeers = acceptedPeers + friend.id
    pendingRequestPeers = pendingRequestPeers - friend.id
    reloadSession()
}

internal fun ChatSession.listSavedFriends(): List<SavedFriend> {
    val own = profile?.id ?: return emptyList()
    val recents = acceptedThreads.map { it.peer }
    val ids =
        recents +
            contacts.values
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
                .map { it.id }
    return ids.distinct()
        .filter { it != own && it !in blockedPeers && !isMessageRequest(it) }
        .map { id ->
            val known = contacts[id]
            SavedFriend(
                id,
                known?.displayName?.ifBlank { known.username } ?: name(id),
                known?.username,
            )
        }
}

internal suspend fun ChatSession.refreshPeerBlock(peer: UUID) {
    val activeCore = sessionCore ?: throw ServiceFailure(0, "device_not_ready")
    if (peer in changingBlocks) return
    val version = blockVersions[peer] ?: 0
    val blocked =
        sessionRequest("GET", "/v1/blocks/$peer", device = activeCore.device).getBoolean("blocked")
    if (version == (blockVersions[peer] ?: 0) && peer !in changingBlocks)
        applyLocalBlock(blocked, peer)
}

internal suspend fun ChatSession.updatePeerBlock(blocked: Boolean, peer: UUID) {
    val activeCore = sessionCore
    if (!ready || activeCore == null) throw ServiceFailure(0, "device_not_ready")
    if (!changingBlocks.add(peer)) throw ServiceFailure(0, "block_in_progress")
    blockVersions[peer] = (blockVersions[peer] ?: 0) + 1
    try {
        val value =
            sessionRequest(
                "PUT",
                "/v1/blocks/$peer",
                JSONObject().put("blocked", blocked),
                activeCore.device,
            )
        check(value.getBoolean("blocked") == blocked)
        applyLocalBlock(blocked, peer)
    } finally {
        changingBlocks.remove(peer)
    }
}

internal fun ChatSession.applyLocalBlock(blocked: Boolean, peer: UUID) {
    val activeCore = sessionCore ?: return
    activeCore.journal.setBlocked(blocked, peer)
    if (blocked) {
        PushDelivery.clearPeer(appContext, userID, peer)
        pendingRequestPeers = pendingRequestPeers - peer
    }
    blockedPeers = if (blocked) blockedPeers + peer else blockedPeers - peer
    reloadSession()
}

internal fun ChatSession.savedReportReason(item: ChatItem): String? = sessionVault?.transaction {
    requireNotNull(sessionVault).get("human-report", item.id.toString())?.let {
        JSONObject(it.toString(Charsets.UTF_8)).getJSONObject("request").getString("reason")
    }
}

internal suspend fun ChatSession.submitMessageReport(item: ChatItem, reason: String) {
    val store = requireNotNull(sessionVault)
    val activeCore = requireNotNull(sessionCore)
    require(
        !item.outgoing &&
            item.state != "imported" &&
            reason in setOf("spam", "harassment", "harmful", "other")
    )
    val report = store.transaction {
        val original = StoredChat.parse(requireNotNull(store.get("incoming", item.id.toString())))
        require(
            original.envelope.sender == item.peer &&
                original.text == item.text &&
                item.text.toByteArray(Charsets.UTF_8).size <= 32768
        )
        store.get("human-report", item.id.toString())?.let {
            JSONObject(it.toString(Charsets.UTF_8))
        }
            ?: JSONObject()
                .put("state", "pending")
                .put(
                    "request",
                    JSONObject()
                        .put("report_id", UUID.randomUUID().toString())
                        .put("reported_user_id", item.peer.toString())
                        .put("message_id", item.id.toString())
                        .put("reason", reason)
                        .put("selected_text", original.text)
                        .put("consent_version", "report-v1"),
                )
                .also {
                    store.put(
                        "human-report",
                        item.id.toString(),
                        it.toString().toByteArray(Charsets.UTF_8),
                    )
                }
    }
    if (report.getString("state") == "reported") return
    val body = report.getJSONObject("request")
    require(body.getString("reason") == reason)
    val result = sessionRequest("POST", "/v1/reports", body, activeCore.device)
    check(
        result.getBoolean("reported") &&
            result.getString("report_id") == body.getString("report_id")
    )
    store.transaction {
        store.put(
            "human-report",
            item.id.toString(),
            report.put("state", "reported").toString().toByteArray(Charsets.UTF_8),
        )
    }
}

internal suspend fun ChatSession.checkFundingSurveyAvailable(session: String): Boolean {
    if (checkedSurveySession == session) return false
    checkedSurveySession = session
    return try {
        eventDevice()?.let {
            sessionRequest("GET", LaunchFeedback.PATH, device = it).get("available") == true
        } ?: false
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }
}

internal suspend fun ChatSession.retryPendingFundingChoice() {
    val ledger = feedback ?: return
    val choice = ledger.pending() ?: return
    val device = eventDevice() ?: return
    try {
        sessionRequest("PUT", LaunchFeedback.PATH, JSONObject().put("choice", choice), device)
        ledger.submitted(choice)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        /* The encrypted pending answer survives offline and process death. */
    }
}
