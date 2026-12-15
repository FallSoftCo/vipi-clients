package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.CollabPlansOverlaysHost
import co.fallsoft.vipi.chat.DrawerCountsState
import co.fallsoft.vipi.chat.DrawerSummaryCardRow
import co.fallsoft.vipi.chat.GroupChatMediaDrawer
import co.fallsoft.vipi.chat.MessageChoice
import co.fallsoft.vipi.chat.MessageReportChooser
import co.fallsoft.vipi.chat.groupMemberLanguageContexts
import co.fallsoft.vipi.chat.isChatLanguageSharingEnabled
import co.fallsoft.vipi.chat.isGlobalLanguageSharingEnabled
import co.fallsoft.vipi.chat.ownEffectiveLearningContext
import co.fallsoft.vipi.chat.setChatLanguageSharingEnabled
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.notifications.MessageReminderWorker
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    chat: ChatSession,
    session: GroupsSession,
    groupID: UUID,
    people: List<ChatProfile>,
    reviewIdentity: (UUID) -> Unit,
    onInvite: () -> Unit,
    onLeft: () -> Unit,
    onBack: () -> Unit,
    source: String = "en",
    target: String = "",
    translation: ConversationTranslation? = null,
    onJumpToMessage: ((UUID) -> Unit)? = null,
) {
    val group = session.group(groupID)
    val revision = session.revision
    val chatRevision = chat.revision
    val groupRef = remember(groupID) { ConversationRef.Group(groupID) }
    val memberContexts =
        remember(revision, chatRevision, group, chat.blockedPeers, chat.peersNeedingRecovery) {
            chat.groupMemberLanguageContexts(groupID, group, includeSelf = true)
        }
    val ownGroupContext =
        remember(revision, chatRevision, groupRef) {
            chat.ownEffectiveLearningContext(groupRef)
        }
    val groupLanguageStats =
        remember(memberContexts) { summarizeGroupLanguages(memberContexts.values) }
    val globalSharing = remember(chatRevision) { chat.isGlobalLanguageSharingEnabled() }
    val groupSharing =
        remember(chatRevision, groupRef) { chat.isChatLanguageSharingEnabled(groupRef) }
    val approvedMemberIds = remember(revision, groupID) { session.approvedMemberIds(groupID) }
    var reportableMessages by remember(groupID) { mutableStateOf<List<GroupMessage>>(emptyList()) }
    LaunchedEffect(revision, groupID, chat.blockedPeers) {
        reportableMessages =
            withContext(Dispatchers.IO) {
                runCatching {
                        val recent =
                            session
                                .pageMessages(groupID, before = null, limit = 100)
                                .asReversed()
                                .map { it.second }
                        GroupSafetyFilter.reportableMessages(
                            recent,
                            session.account,
                            chat.blockedPeers,
                        )
                    }
                    .getOrDefault(emptyList())
            }
    }
    val fallbackMemberName = stringResource(R.string.group_member_fallback)
    fun memberDisplayName(id: UUID): String =
        group?.members?.firstOrNull { it.id == id }?.name
            ?: people.firstOrNull { it.id == id }?.displayName
            ?: session.savedSenderName(groupID, id)
            ?: fallbackMemberName
    var name by remember(groupID) { mutableStateOf(group?.title ?: "") }
    var memberSearch by remember(groupID) { mutableStateOf("") }
    var confirmation by remember { mutableStateOf<GroupConfirmation?>(null) }
    var bootstrap by remember { mutableStateOf<GroupPendingControl?>(null) }
    var choosingReport by remember(groupID) { mutableStateOf(false) }
    var reportTarget by remember(groupID) { mutableStateOf<GroupReportTarget?>(null) }
    var blockTarget by remember(groupID) { mutableStateOf<GroupMemberBlockTarget?>(null) }
    var blockBusy by remember(groupID) { mutableStateOf(false) }
    var safetyNotice by remember(groupID) { mutableStateOf<String?>(null) }
    var showMediaDrawer by remember(groupID) { mutableStateOf(false) }
    var mediaCounts by remember(groupID) { mutableStateOf<DrawerCountsState?>(null) }
    LaunchedEffect(groupID) { session.ensureFullRoster(groupID) }
    LaunchedEffect(revision, groupID, showMediaDrawer) {
        mediaCounts =
            withContext(Dispatchers.IO) {
                runCatching { ChatMediaDrawerStore.readCounts(session.store.vault, groupRef) }
                    .getOrNull()
            }
    }
    val scope = rememberCoroutineScope()
    ImmersionBrowserHost(
        sourceLanguage = source,
        targetLanguage = target.ifBlank { chat.targetLanguage(groupRef) },
        translation = translation,
        speech = null,
    ) {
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
                    item(key = "group-shared-drawer") {
                        DrawerSummaryCardRow(
                            title = stringResource(R.string.drawer_title_group),
                            counts = mediaCounts,
                            isGroup = true,
                            onClick = { showMediaDrawer = true },
                            modifier = Modifier.testTag("group-info-media-drawer"),
                        )
                    }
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
                                Text(
                                    "Saved group change",
                                    style = MaterialTheme.typography.titleLarge,
                                )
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
                            } else
                                Text(group.title, style = MaterialTheme.typography.headlineMedium)
                            if (session.isActive(groupID) && group.isV2) {
                                GroupPushLevelCard(
                                    group = group,
                                    busy = session.busy,
                                    onSelect = { level ->
                                        scope.launch { session.setPushLevel(group, level) }
                                    },
                                )
                            } else if (GroupsUpgrade.muteDeliveryQualified) {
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
                            if (
                                session.isActive(groupID) &&
                                    group.manages(session.account) &&
                                    group.joinRequests.isNotEmpty()
                            ) {
                                GroupPendingJoinRequestsCard(
                                    requests = group.joinRequests,
                                    busy = session.busy,
                                    displayNameFor = ::memberDisplayName,
                                    onApproveAll = { ids ->
                                        scope.launch { session.approveJoinRequests(group, ids) }
                                    },
                                    onDecline = { reqId ->
                                        scope.launch { session.declineJoinRequest(group, reqId) }
                                    },
                                )
                            }
                            Text(
                                "Your language practice settings apply to you alone. Other people can practise different languages in the same conversation.",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            GroupLanguageSharingRow(
                                globalSharingEnabled = globalSharing,
                                groupSharingEnabled = groupSharing,
                                onToggle = { enabled ->
                                    chat.setChatLanguageSharingEnabled(groupRef, enabled)
                                },
                            )
                            GroupLanguagesSummaryStrip(groupLanguageStats)
                            if (reportableMessages.isNotEmpty()) {
                                TextButton(
                                    onClick = { choosingReport = true },
                                    modifier = Modifier.testTag("group-report-message-picker"),
                                ) {
                                    Text(stringResource(R.string.report_message))
                                }
                            }
                            safetyNotice?.let { notice ->
                                Text(
                                    notice,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                "People · ${group.effectiveMemberCount} of ${group.maxMembers}",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            if (group.members.size > 20) {
                                OutlinedTextField(
                                    value = memberSearch,
                                    onValueChange = { memberSearch = it },
                                    label = {
                                        Text(stringResource(R.string.group_member_search_label))
                                    },
                                    singleLine = true,
                                    modifier =
                                        Modifier.fillMaxWidth().testTag("group-member-search"),
                                )
                            }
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
                    items(session.pendingApprovals(groupID), key = { "approval:${it.id}" }) {
                        control ->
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
                    val visibleMembers =
                        if (memberSearch.isBlank()) group.members
                        else
                            group.members.filter {
                                it.name.contains(memberSearch, ignoreCase = true) ||
                                    it.username.contains(memberSearch, ignoreCase = true)
                            }
                    items(visibleMembers, key = { it.id }) { member ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    member.name +
                                        if (member.id == session.account) " (you)" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "@${member.username} · ${member.role.wire.replaceFirstChar(Char::uppercase)}",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                val memberLearningContext =
                                    if (member.id == session.account) ownGroupContext
                                    else memberContexts[member.id]
                                GroupMemberLanguageTag(
                                    payload = memberLearningContext,
                                    memberId = member.id.toString().lowercase(),
                                )
                                if (member.id != session.account) {
                                    TextButton(onClick = { reviewIdentity(member.id) }) {
                                        Text(stringResource(R.string.group_encryption_details))
                                    }
                                    TextButton(
                                        onClick = {
                                            reportTarget =
                                                GroupReportTarget(
                                                    peer = member.id,
                                                    peerName = member.name,
                                                    message = null,
                                                )
                                        },
                                        modifier =
                                            Modifier.testTag(
                                                "group-member-report-${member.id.toString().lowercase()}"
                                            ),
                                    ) {
                                        Text(stringResource(R.string.group_member_report_action))
                                    }
                                    if (member.id !in chat.blockedPeers) {
                                        TextButton(
                                            onClick = {
                                                blockTarget =
                                                    GroupMemberBlockTarget(
                                                        id = member.id,
                                                        name = member.name,
                                                    )
                                            },
                                            enabled = !blockBusy,
                                            modifier =
                                                Modifier.testTag(
                                                    "group-member-block-${member.id.toString().lowercase()}"
                                                ),
                                        ) {
                                            Text(
                                                stringResource(R.string.chat_block_action),
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                                if (
                                    member.id !in approvedMemberIds &&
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
                                                            if (member.role == GroupRole.ADMIN)
                                                                "member"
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
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Button(
                                    onClick = onInvite,
                                    enabled = group.effectiveMemberCount < group.maxMembers,
                                ) {
                                    Text(stringResource(R.string.group_field_invite))
                                }
                                GroupInviteLinkCard(session, group)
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
        val drawerPlans = remember(groupID) { CollabPlanSheetState() }
        if (showMediaDrawer && group != null) {
            GroupChatMediaDrawer(
                vault = session.store.vault,
                groupID = groupID,
                blockedPeers = chat.blockedPeers,
                translation = translation,
                author = { id ->
                    if (id == session.account) chat.appContext.getString(R.string.message_self)
                    else memberDisplayName(id)
                },
                onJumpToMessage = { msgId ->
                    showMediaDrawer = false
                    onJumpToMessage?.invoke(msgId)
                },
                onSavedChanged = { session.revision++ },
                onOpenPlan = { drawerPlans.openExisting(it) },
                onDismiss = { showMediaDrawer = false },
            )
        }
        if (group != null) {
            CollabPlansOverlaysHost(
                chat = chat,
                vault = session.store.vault,
                ref = groupRef,
                plans = drawerPlans,
                author = { id ->
                    if (id == session.account) chat.appContext.getString(R.string.message_self)
                    else memberDisplayName(id)
                },
                translation = translation,
                scope = scope,
                groupsSession = session,
                group = group,
                onJumpToMessage = onJumpToMessage,
                onMutated = { session.revision++ },
            )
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
                                    if (session.leave(group)) {
                                        MessageReminderWorker.cancelConversation(
                                            chat.appContext,
                                            groupRef,
                                        )
                                        onLeft()
                                    }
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
    if (choosingReport) {
        MessageReportChooser(
            messages = reportableMessages.map { MessageChoice(it.id.toString(), it.text) },
            select = { id ->
                choosingReport = false
                reportableMessages
                    .firstOrNull { it.id.toString() == id }
                    ?.let { selected ->
                        reportTarget =
                            GroupReportTarget(
                                peer = selected.sender,
                                peerName = memberDisplayName(selected.sender),
                                message = selected,
                            )
                    }
            },
            dismiss = { choosingReport = false },
        )
    }
    reportTarget?.let { targetReport ->
        GroupHumanReportDialog(
            chat = chat,
            target = targetReport,
            onDismiss = { reportTarget = null },
            onReported = { safetyNotice = it },
            scope = scope,
        )
    }
    GroupMemberBlockDialogs(
        chat = chat,
        session = session,
        target = blockTarget,
        busy = blockBusy,
        onBusyChange = { blockBusy = it },
        onDismiss = { blockTarget = null },
        onBlocked = onLeft,
        scope = scope,
    )
}
