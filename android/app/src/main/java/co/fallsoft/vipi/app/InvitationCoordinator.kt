package co.fallsoft.vipi.app

import android.content.Context
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.auth.friendInviteText
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.groups.GroupInviteLinkJoinResult
import co.fallsoft.vipi.groups.GroupInviteLinkPreview
import co.fallsoft.vipi.groups.joinGroupInviteLink
import co.fallsoft.vipi.groups.previewGroupInviteLink
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

internal data class PendingGroupJoin(
    val token: String,
    val preview: GroupInviteLinkPreview,
)

/**
 * Coordinates incoming friend and group invitation links, Play Install Referrer tokens, pre-signup
 * outgoing invitation drafts, and post-sign-in activation against [ChatSession].
 */
internal fun VipiModel.acceptFriendInvitationUrl(url: String): Boolean {
    val groupToken = FriendInvitationLink.groupToken(url)
    val token = if (groupToken == null) FriendInvitationLink.token(url) else null
    val username =
        if (groupToken == null && token == null) FriendInvitationLink.username(url) else null
    if (groupToken == null && token == null && username == null) {
        if (FriendInvitationLink.isInviteUrl(url)) {
            if (!deletion.active) {
                invitationError =
                    if (url.contains("/group", ignoreCase = true))
                        R.string.group_invite_link_unavailable
                    else R.string.invitation_unavailable
            }
            return true
        }
        return false
    }
    if (deletion.active) return true
    notificationPeer = null
    notificationRequested = false
    pendingGroupJoin = null
    val inviterName = FriendInvitationLink.inviterName(url)
    val nextInvitation =
        buildPendingInvitation(groupToken, token, authentication.userID, inviterName)
    val (mergedInvitation, samePendingToken) =
        mergePendingInvitation(pendingInvitation, nextInvitation)
    persistPendingInvitation(mergedInvitation)
    invitationError = null
    invitationDeferred = false
    if (samePendingToken) retryInvitation()
    invitationUsername = username
    prefs
        .edit()
        .putBoolean("inviteReferrerRead", true)
        .putString("invitationUsername", username)
        .commit()
    val firstRunGuest =
        authentication.userID == null &&
            screen in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL)
    when {
        firstRunGuest ->
            if (screen != Screen.WELCOME) {
                navigateToScreen(Screen.WELCOME)
            }
        groupToken != null || token != null ->
            navigateToScreen(
                if (
                    (chat?.needsProfile == true || chat?.needsIdentitySetup == true) &&
                        chat?.userID == authentication.userID
                )
                    Screen.PROFILE
                else Screen.HOME
            )
        authentication.userID == null -> navigateToScreen(Screen.HOME)
        chat?.ready == true && chat?.userID == authentication.userID ->
            navigateToScreen(Screen.NEW_CHAT)
    }
    return true
}

private fun mergePendingInvitation(
    existing: PendingInvitation?,
    next: PendingInvitation?,
): Pair<PendingInvitation?, Boolean> {
    if (next == null || existing == null) return next to false
    val sameToken = next.token == existing.token && next.isGroup == existing.isGroup
    if (!sameToken) return next to false
    val merged =
        next.copy(
            inviter = existing.inviter,
            inviterName = next.inviterName ?: existing.inviterName,
        )
    return merged to true
}

private fun buildPendingInvitation(
    groupToken: String?,
    token: String?,
    owner: String?,
    inviterName: String? = null,
): PendingInvitation? =
    when {
        groupToken != null ->
            PendingInvitation(groupToken, owner, isGroup = true, inviterName = inviterName)
        token != null -> PendingInvitation(token, owner, isGroup = false, inviterName = inviterName)
        else -> null
    }

internal suspend fun VipiModel.consumeInstallReferrerInvitation(read: suspend () -> String?) {
    if (prefs.getBoolean("inviteReferrerRead", false) || deletion.active) return
    val raw =
        try {
            read()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        } ?: return
    // A direct link can arrive while the Play Store connection is pending.
    if (prefs.getBoolean("inviteReferrerRead", false) || deletion.active) return
    val groupToken = FriendInvitationLink.referrerGroupToken(raw)
    val token = FriendInvitationLink.referrerToken(raw)
    if (pendingInvitation == null && invitationUsername == null) {
        when {
            groupToken != null ->
                acceptFriendInvitationUrl(FriendInvitationLink.groupUrl(groupToken))
            token != null ->
                acceptFriendInvitationUrl("https://api.mambovipi.app/invite/join/$token")
            else -> prefs.edit().putBoolean("inviteReferrerRead", true).apply()
        }
    } else prefs.edit().putBoolean("inviteReferrerRead", true).apply()
}

internal fun VipiModel.persistPendingInvitation(next: PendingInvitation?) {
    if (next == pendingInvitation) return
    if (next == null) {
        waitingForInviter = false
        invitationDeferred = false
        inviteRecords.remove("pending-invitation")
    } else inviteRecords.write("pending-invitation", next.json())
    pendingInvitation = next
}

private fun canDrivePendingInvitation(
    model: VipiModel,
    active: ChatSession,
    account: String,
): Boolean =
    active.userID == account &&
        active.ready &&
        !active.needsReauthentication &&
        !active.needsDeviceRecovery &&
        !active.needsProfile &&
        !active.needsIdentitySetup &&
        !active.busy &&
        active.profile != null &&
        model.screen == Screen.HOME &&
        !model.claimingInvitation &&
        !model.joiningGroupByLink &&
        model.pendingGroupJoin == null &&
        model.invitationError == null &&
        !model.invitationDeferred

internal suspend fun VipiModel.drivePendingInvitation() {
    val account = authentication.userID ?: return
    if (deletion.active) return
    chat
        ?.takeIf { it.userID == account && it.ready && !it.needsReauthentication }
        ?.let { activateOutgoingInvitationDrafts(it) }
    val pending = pendingInvitation ?: return
    if (pending.owner != null && pending.owner != account) {
        persistPendingInvitation(null)
        invitationError = null
        return
    }
    if (pending.owner == null) persistPendingInvitation(pending.copy(owner = account))
    val active = chat ?: return
    if (!canDrivePendingInvitation(this, active, account)) return

    fun current() =
        !deletion.active &&
            authentication.userID == account &&
            chat === active &&
            pendingInvitation?.token == pending.token &&
            pendingInvitation?.isGroup == pending.isGroup &&
            pendingInvitation?.owner == account

    if (pending.isGroup) {
        val groups = active.groups ?: return
        claimingInvitation = true
        try {
            val preview = groups.previewGroupInviteLink(pending.token)
            if (!current()) return
            if (preview.alreadyMember) {
                groups.refresh()
                if (!current()) return
                persistPendingInvitation(null)
                openGroupFromInbox(preview.groupId)
            } else {
                pendingGroupJoin = PendingGroupJoin(pending.token, preview)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (!current()) return
            when {
                failure is ServiceFailure &&
                    failure.status == 404 &&
                    failure.code in
                        setOf("group_invite_link_unavailable", "invite_unavailable") -> {
                    persistPendingInvitation(null)
                    invitationError = R.string.group_invite_link_unavailable
                }
                failure is ServiceFailure && failure.code == "group_full" -> {
                    persistPendingInvitation(null)
                    invitationError = R.string.group_invite_link_full
                }
                active.needsReauthentication || active.needsDeviceRecovery -> Unit
                else -> invitationError = R.string.invitation_try_again
            }
        } finally {
            claimingInvitation = false
        }
        return
    }

    claimingInvitation = true
    try {
        val inviter = pending.inviter ?: pollForInviter(active, pending.token, ::current) ?: return
        if (!current()) return
        persistPendingInvitation(
            PendingInvitation(
                token = pending.token,
                owner = account,
                inviter = inviter,
                inviterName = pending.inviterName,
            )
        )
        active.saveInvitedFriend(inviter)
        openDirectConversation(inviter.id)
        persistPendingInvitation(null)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        if (!current()) return
        when {
            failure is ServiceFailure &&
                failure.status == 404 &&
                failure.code == "invite_unavailable" -> {
                persistPendingInvitation(null)
                invitationError = R.string.invitation_unavailable
            }
            active.needsReauthentication || active.needsDeviceRecovery -> Unit
            else -> invitationError = R.string.invitation_try_again
        }
    } finally {
        claimingInvitation = false
    }
}

internal suspend fun VipiModel.executePendingGroupJoin() {
    val pending = pendingGroupJoin ?: return
    val active = chat ?: return
    val groups = active.groups ?: return
    val account = authentication.userID ?: return
    if (joiningGroupByLink || active.userID != account || !active.ready) return
    joiningGroupByLink = true
    try {
        when (val result = groups.joinGroupInviteLink(pending.token, pending.preview)) {
            is GroupInviteLinkJoinResult.Joined -> {
                pendingGroupJoin = null
                persistPendingInvitation(null)
                invitationError = null
                invitationStatus = null
                openGroupFromInbox(result.snapshot.id)
            }
            is GroupInviteLinkJoinResult.PendingApproval -> {
                pendingGroupJoin = null
                persistPendingInvitation(null)
                invitationError = null
                invitationStatus = R.string.group_invite_link_pending_approval
            }
            null -> {
                pendingGroupJoin = null
                val noticeText = groups.notice.orEmpty()
                val dynamicCap = pending.preview.maxMembers
                invitationError =
                    when {
                        noticeText.contains("full", ignoreCase = true) ||
                            noticeText.contains(dynamicCap.toString()) ->
                            R.string.group_invite_link_full
                        else -> R.string.invitation_try_again
                    }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        pendingGroupJoin = null
        when {
            failure is ServiceFailure &&
                failure.code in setOf("group_invite_link_unavailable", "invite_unavailable") -> {
                persistPendingInvitation(null)
                invitationError = R.string.group_invite_link_unavailable
            }
            failure is ServiceFailure && failure.code == "group_full" -> {
                persistPendingInvitation(null)
                invitationError = R.string.group_invite_link_full
            }
            else -> invitationError = R.string.invitation_try_again
        }
    } finally {
        joiningGroupByLink = false
    }
}

private suspend fun VipiModel.pollForInviter(
    active: ChatSession,
    token: String,
    current: () -> Boolean,
): ChatProfile? {
    // Stepped 30-minute foreground polling: 10s for 2m, 30s for 8m, 60s for 20m.
    // Reopening the app also re-triggers claiming for the full 7-day draft window.
    for (attempt in 0 until 48) {
        if (!current()) return null
        active.claimInvitation(token)?.let {
            return it
        }
        waitingForInviter = true
        val waitMs =
            when {
                attempt < 12 -> 10_000L
                attempt < 28 -> 30_000L
                else -> 60_000L
            }
        delay(waitMs)
    }
    return null
}

private fun VipiModel.readOutgoingInvitations(): List<JSONObject> {
    val items =
        inviteRecords.read("outgoing-invitations")?.optJSONArray("items") ?: return emptyList()
    val now = Instant.now()
    return (0 until items.length()).map(items::getJSONObject).filter {
        runCatching { Instant.parse(it.getString("expires_at")).isAfter(now) }.getOrDefault(false)
    }
}

private fun VipiModel.writeOutgoingInvitations(items: List<JSONObject>) {
    inviteRecords.write("outgoing-invitations", JSONObject().put("items", JSONArray(items)))
}

internal suspend fun VipiModel.mintOnboardingInvitationText(context: Context): String {
    if (chat?.ready == true && chat?.profile != null && chat?.userID == authentication.userID)
        return mintPersonalInvitationText(context)
    check(readOutgoingInvitations().size < 4)
    val draft =
        try {
            ServiceClient(authentication, "").draftInvitation()
        } catch (failure: ServiceFailure) {
            if (failure.code in setOf("invitation_endpoint_missing", "invitations_unavailable"))
                return mamboShareMessage(context)
            throw failure
        }
    val url = draft.getString("url")
    require(FriendInvitationLink.token(url) != null)
    require(Instant.parse(draft.getString("expires_at")).isAfter(Instant.now()))
    writeOutgoingInvitations(readOutgoingInvitations() + draft)
    return context.getString(R.string.onboarding_personal_invite, url)
}

internal suspend fun VipiModel.activateOutgoingInvitationDrafts(active: ChatSession) {
    val account = active.userID
    fun current() = !deletion.active && authentication.userID == account && chat === active
    val drafts = readOutgoingInvitations()
    if (drafts.isEmpty() || !current()) return
    drafts.filterNot { it.has("account") }.forEach { it.put("account", account) }
    writeOutgoingInvitations(drafts)
    for (draft in drafts.filter { it.optString("account") == account }) {
        if (!current()) return
        val url = draft.getString("url")
        val token = FriendInvitationLink.token(url) ?: continue
        try {
            active.activateInvitation(token, draft.getString("owner_secret"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (failure !is ServiceFailure || failure.code != "invite_unavailable") return
        }
        if (!current()) return
        writeOutgoingInvitations(readOutgoingInvitations().filter { it.getString("url") != url })
    }
}

internal suspend fun VipiModel.mintPersonalInvitationText(context: Context): String {
    val active = requireNotNull(chat)
    val owner = requireNotNull(active.profile)
    check(active.userID == authentication.userID)
    val url = active.mintInvitation()
    check(
        active === chat && active.userID == authentication.userID && active.profile?.id == owner.id
    )
    val shareUrl =
        FriendInvitationLink.appendInviterFragment(
            url,
            owner.displayName.ifBlank { owner.username },
        )
    return friendInviteText(context, owner.username, shareUrl)
}
