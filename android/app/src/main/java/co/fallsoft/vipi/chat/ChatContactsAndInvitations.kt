package co.fallsoft.vipi.chat

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.SenderKeyRotationReason
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.sounds.CustomSoundGcTrigger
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
    if (version == (blockVersions[peer] ?: 0) && peer !in changingBlocks) {
        val changed = (peer in blockedPeers) != blocked
        applyLocalBlock(blocked, peer)
        if (changed) suspendRunCatching { groups?.refresh(silent = true) }
    }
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
        suspendRunCatching { groups?.refresh() }
    } finally {
        changingBlocks.remove(peer)
    }
}

internal fun ChatSession.applyLocalBlock(blocked: Boolean, peer: UUID) {
    val activeCore = sessionCore ?: return
    activeCore.journal.setBlocked(blocked, peer)
    if (blocked) {
        PushDelivery.clearPeer(appContext, userID, peer)
        MessageReminderWorker.cancelConversation(appContext, ConversationRef.Direct(peer))
        CallMeReminderWorker.cancelPeer(appContext, peer)
        CustomSoundChannelManager.onPeerRemovedOrBlocked(
            appContext,
            sessionVault,
            peer,
            CustomSoundGcTrigger.PEER_BLOCKED,
        )
        DeferredAlertScheduler.cancelForConversation(
            appContext,
            peer,
            isGroup = false,
            accountUserId = userID,
        )
        pendingRequestPeers = pendingRequestPeers - peer
        groups?.let { g ->
            g.groups
                .filter { it.isV2 && it.members.any { m -> m.id == peer } }
                .forEach { snap ->
                    g.v2.senderKeys.markRotationRequired(
                        snap.id,
                        SenderKeyRotationReason.MEMBER_REMOVED.wire,
                    )
                }
        }
    } else {
        sessionVault?.let { store ->
            store.transaction { GroupsV2SenderKeys.purgePeerSkipsInTransaction(store, peer) }
        }
    }
    blockedPeers = if (blocked) blockedPeers + peer else blockedPeers - peer
    reloadSession()
}

internal fun ChatSession.savedReportReason(item: ChatItem): String? = sessionVault?.let {
    HumanReportStore.savedDirectReason(it, item)
}

internal fun ChatSession.savedGroupReportReason(message: GroupMessage): String? =
    sessionVault?.let {
        HumanReportStore.savedGroupReason(it, message)
    }

internal suspend fun ChatSession.submitMessageReport(item: ChatItem, reason: String) {
    val store = requireNotNull(sessionVault)
    val report = HumanReportStore.prepareDirectMessage(store, item, reason)
    dispatchPreparedReport(report)
}

internal suspend fun ChatSession.submitGroupMessageReport(
    peer: UUID,
    message: GroupMessage,
    reason: String,
) {
    val store = requireNotNull(sessionVault)
    val report = HumanReportStore.prepareGroupMessage(store, peer, message, reason)
    dispatchPreparedReport(report)
}

internal suspend fun ChatSession.submitPersonReport(peer: UUID, reason: String) {
    val store = requireNotNull(sessionVault)
    val report = HumanReportStore.preparePerson(store, peer, reason)
    dispatchPreparedReport(report)
}

private suspend fun ChatSession.dispatchPreparedReport(report: HumanReportStore.SavedReport) {
    val store = requireNotNull(sessionVault)
    val activeCore = requireNotNull(sessionCore)
    if (report.isReported) return
    val result = sessionRequest("POST", "/v1/reports", report.request, activeCore.device)
    check(result.getBoolean("reported") && result.getString("report_id") == report.reportId)
    HumanReportStore.complete(store, report)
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
