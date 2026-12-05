package co.fallsoft.vipi.groups

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ActionComposer
import co.fallsoft.vipi.chat.ActionFooter
import co.fallsoft.vipi.chat.AppliedReactionsBadge
import co.fallsoft.vipi.chat.BottomAnchoredTimeline
import co.fallsoft.vipi.chat.BubbleFooterColumn
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatStreakBadge
import co.fallsoft.vipi.chat.ConversationHeader
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.MessageReactionOverlayHost
import co.fallsoft.vipi.chat.NewGroupAction
import co.fallsoft.vipi.chat.QuoteStrip
import co.fallsoft.vipi.chat.SnapshotCard
import co.fallsoft.vipi.chat.autoLinks
import co.fallsoft.vipi.chat.bubbleHighlight
import co.fallsoft.vipi.chat.messageSwipes
import co.fallsoft.vipi.chat.resolvedComposeLineHeight
import co.fallsoft.vipi.chat.streakCounts
import co.fallsoft.vipi.chat.topOuterReactionBadge
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ChatGesturesGuideDialog
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestureCue
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.SpeechPreparationHelp
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.ScreenSpot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private data class GroupConfirmation(
    val title: String,
    val detail: String,
    val action: String,
    val suffix: String,
    val method: String,
    val fields: Map<String, String> = emptyMap(),
)

@Composable
internal fun GroupInfoScreen(
    session: GroupsSession,
    groupID: UUID,
    people: List<ChatProfile>,
    reviewIdentity: (UUID) -> Unit,
    onInvite: () -> Unit,
    onLeft: () -> Unit,
    onBack: () -> Unit,
) {
    val group = session.group(groupID)
    val revision = session.revision
    var name by remember(groupID) { mutableStateOf(group?.title ?: "") }
    var confirmation by remember { mutableStateOf<GroupConfirmation?>(null) }
    var bootstrap by remember { mutableStateOf<GroupPendingControl?>(null) }
    val scope = rememberCoroutineScope()
    GroupFrame(stringResource(R.string.group_field_info), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (group == null)
                item {
                    Text(
                        "You’re no longer a member of this group.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            if (group != null) {
                if (session.hasRejectedApproval(groupID))
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "An invalid group approval was blocked",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                "That approval couldn’t change who’s in this group. Your existing messages are still saved. Review the people and their encryption details before continuing.",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            TextButton(onClick = { session.dismissRejectedApproval(groupID) }) {
                                Text("Dismiss this notice")
                            }
                        }
                    }
                if (session.pendingChanges(groupID) > 0)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Saved group change", style = MaterialTheme.typography.titleLarge)
                            session.pendingDescriptions(groupID, people).forEach {
                                Text(it, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "This change is waiting to be confirmed. Continue it before making another change or sending messages.",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Button(
                                onClick = { scope.launch { session.resumePending(groupID) } },
                                enabled = !session.busy && !session.recoveryCancelled(groupID),
                            ) {
                                Text("Resume saved group change")
                            }
                            GroupRecoveryCard(session, groupID)
                        }
                    }
                if (!session.isActive(groupID))
                    item {
                        Text(
                            "You’re no longer in this group. These people and roles describe the last saved roster. Your messages remain available here.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                if (session.hasMembershipConflict(groupID))
                    item {
                        Text(
                            "Conflicting encrypted group approvals were received. New messages are held. Ask an admin to resolve the group history or create a new group with confirmed identities.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (session.isActive(groupID) && group.manages(session.account)) {
                            OutlinedTextField(
                                name,
                                { name = it },
                                label = { Text(stringResource(R.string.group_field_name)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = { scope.launch { session.rename(group, name) } },
                                enabled =
                                    !session.busy &&
                                        name != group.title &&
                                        runCatching { GroupSelection.name(name) }.isSuccess,
                            ) {
                                Text("Save name")
                            }
                        } else Text(group.title, style = MaterialTheme.typography.headlineMedium)
                        if (GroupsUpgrade.muteDeliveryQualified) {
                            Row {
                                Text(
                                    "Mute this group",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    session.preferences(groupID).muted,
                                    { session.mute(groupID, it) },
                                )
                            }
                            Text(
                                "Muted groups keep unread counts. Your device won’t alert you about new messages from this group.",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Text(
                            "Your language practice settings apply to you alone. Other people can practise different languages in the same conversation.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "People · ${group.members.size} of 16",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
                items(
                    session.heldControls(groupID),
                    key = { "held-control:${it.routed.envelope.id}" },
                ) { item ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Group approval waiting for encryption review",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "Confirm the inviter’s existing encryption details, then try opening the saved group approval.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(onClick = { reviewIdentity(item.routed.envelope.sender) }) {
                            Text("Review inviter’s encryption details")
                        }
                        TextButton(onClick = { session.retryHeld(groupID) }) {
                            Text("Try opening group approval")
                        }
                    }
                }
                items(session.pendingApprovals(groupID), key = { "approval:${it.id}" }) { control ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            "Confirm group membership",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "This approval came through an existing encrypted conversation. Review the inviter’s encryption details and everyone listed below before you confirm.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        TextButton(onClick = { reviewIdentity(control.sender) }) {
                            Text("Review inviter’s encryption details")
                        }
                        control.transition.members.forEach { person ->
                            val member = group.members.firstOrNull { it.id == person.id }
                            Text(
                                (member?.let { "${it.name} · @${it.username}" }
                                    ?: person.id.toString()) + " · ${person.role.wire}",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        if (session.canBootstrap(control))
                            Button(onClick = { bootstrap = control }) {
                                Text("Confirm these people")
                            }
                        else
                            Text(
                                "An earlier group approval is missing. If its original sender is still in this group, ask them to resend it. If they’ve left or changed devices, start a new group after confirming everyone’s encryption details. These messages stay saved here.",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                    }
                }
                items(group.members, key = { it.id }) { member ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                member.name + if (member.id == session.account) " (you)" else "",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "@${member.username} · ${member.role.wire.replaceFirstChar(Char::uppercase)}",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (member.id != session.account)
                                TextButton(onClick = { reviewIdentity(member.id) }) {
                                    Text("Encryption details")
                                }
                            if (
                                !session.approved(groupID, member.id) &&
                                    session.isActive(groupID) &&
                                    group.manages(session.account) &&
                                    member.id != session.account
                            ) {
                                Text(
                                    "This person joined, and an existing admin still needs to approve their membership securely.",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                TextButton(
                                    onClick = {
                                        confirmation =
                                            GroupConfirmation(
                                                "Approve ${member.name} for this group?",
                                                "Confirm their encryption details first. Your approval will let everyone send them future group messages.",
                                                "Approve membership",
                                                "/approve/${member.id}",
                                                "POST",
                                            )
                                    }
                                ) {
                                    Text("Approve this person")
                                }
                            }
                            if (
                                session.isActive(groupID) &&
                                    group.role(session.account) == GroupRole.OWNER &&
                                    member.id != session.account
                            ) {
                                TextButton(
                                    onClick = {
                                        confirmation =
                                            GroupConfirmation(
                                                if (member.role == GroupRole.ADMIN)
                                                    "Remove admin role?"
                                                else "Make ${member.name} an admin?",
                                                "Admins can invite people, rename the group and remove members.",
                                                "Confirm role change",
                                                "/members/${member.id}",
                                                "PATCH",
                                                mapOf(
                                                    "role" to
                                                        if (member.role == GroupRole.ADMIN) "member"
                                                        else "admin"
                                                ),
                                            )
                                    }
                                ) {
                                    Text(
                                        if (member.role == GroupRole.ADMIN) "Remove admin role"
                                        else "Make admin"
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        confirmation =
                                            GroupConfirmation(
                                                "Make ${member.name} the owner?",
                                                "They’ll manage admin roles and ownership. You’ll become an admin.",
                                                "Transfer ownership",
                                                "/members/${member.id}",
                                                "PATCH",
                                                mapOf("role" to "owner"),
                                            )
                                    }
                                ) {
                                    Text("Transfer ownership")
                                }
                            }
                            if (
                                session.isActive(groupID) &&
                                    group.removes(session.account, member.id)
                            )
                                TextButton(
                                    onClick = {
                                        confirmation =
                                            GroupConfirmation(
                                                "Remove ${member.name}?",
                                                "They won’t receive future messages. Messages already delivered stay on their device.",
                                                "Remove person",
                                                "/members/${member.id}",
                                                "DELETE",
                                            )
                                    }
                                ) {
                                    Text(
                                        "Remove from group",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                        }
                    }
                }
                if (session.isActive(groupID) && group.manages(session.account))
                    item {
                        Button(onClick = onInvite, enabled = group.members.size < 16) {
                            Text(stringResource(R.string.group_field_invite))
                        }
                    }
                if (group.invitations.isNotEmpty())
                    item {
                        Text("Pending invitations", style = MaterialTheme.typography.titleLarge)
                    }
                items(group.invitations, key = { "pending:${it.id}" }) { invitation ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            people.firstOrNull { it.id == invitation.user }?.displayName
                                ?: "Invited person",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Waiting for them to accept",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (session.isActive(groupID) && group.manages(session.account))
                            TextButton(
                                onClick = {
                                    confirmation =
                                        GroupConfirmation(
                                            "Cancel this invitation?",
                                            "This person won’t be able to join using this invitation.",
                                            "Cancel invitation",
                                            "/invitations/${invitation.id}",
                                            "DELETE",
                                        )
                                }
                            ) {
                                Text("Cancel invitation")
                            }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text(
                            "Message text is end-to-end encrypted between current devices. Vipi can see the group name, people, roles and invitations. New members don’t receive earlier messages.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "Removing someone or leaving can’t erase copies already delivered. Blocking a person also leaves groups you share.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        OutlinedButton(
                            enabled = session.isActive(groupID),
                            onClick = {
                                confirmation =
                                    GroupConfirmation(
                                        "Leave ${group.title}?",
                                        (if (
                                            session.isActive(groupID) &&
                                                group.role(session.account) == GroupRole.OWNER
                                        )
                                            "Transfer ownership to another person before leaving. "
                                        else "") +
                                            "You’ll stop receiving new messages. Your saved messages remain on this device.",
                                        "Leave group",
                                        "/leave",
                                        "POST",
                                    )
                            },
                        ) {
                            Text("Leave group", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            item { GroupNotice(session) }
        }
    }
    confirmation?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(action.title) },
            text = { Text(action.detail, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmation = null
                        if (group != null)
                            scope.launch {
                                if (action.suffix == "/leave") {
                                    if (session.leave(group)) onLeft()
                                } else if (action.suffix.startsWith("/approve/"))
                                    session.approveJoin(
                                        group,
                                        UUID.fromString(action.suffix.removePrefix("/approve/")),
                                    )
                                else
                                    session.change(
                                        group,
                                        action.method,
                                        action.suffix,
                                        action.fields,
                                    )
                            }
                    }
                ) {
                    Text(action.action)
                }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
        )
    }
    bootstrap?.let { control ->
        AlertDialog(
            onDismissRequest = { bootstrap = null },
            title = { Text("Trust this inviter and confirm this exact group?") },
            text = {
                Text(
                    "Only confirm after reviewing the inviter’s existing encryption details and the complete list of people above.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        session.confirmBootstrap(control)
                        bootstrap = null
                    }
                ) {
                    Text("Confirm group membership")
                }
            },
            dismissButton = { TextButton(onClick = { bootstrap = null }) { Text("Cancel") } },
        )
    }
}
