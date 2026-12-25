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
import co.fallsoft.vipi.chat.setChatLanguageSharingEnabled
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionBrowserHost
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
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
    val vaultState =
        rememberGroupInfoVaultState(chat, session, revision, chatRevision, groupID, group, people)
    val memberContexts = vaultState.memberContexts
    val ownGroupContext = vaultState.ownGroupContext
    val groupLanguageStats =
        remember(memberContexts) { summarizeGroupLanguages(memberContexts.values) }
    val globalSharing = vaultState.globalSharing
    val groupSharing = vaultState.groupSharing
    val approvedMemberIds = vaultState.approvedMemberIds
    val isUnbootstrapped = vaultState.loaded && vaultState.isUnbootstrapped
    var reportableMessages by remember(groupID) { mutableStateOf<List<GroupMessage>>(emptyList()) }
    LaunchedEffect(revision, groupID, chat.blockedPeers) {
        reportableMessages =
            withContext(Dispatchers.IO) {
                suspendRunCatching {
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
            ?: vaultState.savedSenderNames[id]
            ?: fallbackMemberName
    var name by remember(groupID) { mutableStateOf(group?.title ?: "") }
    var memberSearch by remember(groupID) { mutableStateOf("") }
    var showAllMembers by remember(groupID) { mutableStateOf(false) }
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
                suspendRunCatching {
                    ChatMediaDrawerStore.readCounts(session.store.vault, groupRef)
                }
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
                            stringResource(R.string.group_no_longer_member_notice),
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
                    if (vaultState.hasRejectedApproval)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    stringResource(R.string.group_invalid_approval_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    stringResource(R.string.group_invalid_approval_detail),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            session.dismissRejectedApprovalAsync(groupID)
                                        }
                                    }
                                ) {
                                    Text(stringResource(R.string.group_dismiss_notice_action))
                                }
                            }
                        }
                    if (vaultState.pendingChanges > 0)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    stringResource(R.string.group_saved_change_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                vaultState.pendingDescriptions.forEach {
                                    Text(it, style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    stringResource(R.string.group_saved_change_detail),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Button(
                                    onClick = { scope.launch { session.resumePending(groupID) } },
                                    enabled = !session.busy && !vaultState.recoveryCancelled,
                                ) {
                                    Text(stringResource(R.string.group_resume_saved_change_action))
                                }
                                GroupRecoveryCard(session, groupID)
                            }
                        }
                    if (!session.isActive(groupID))
                        item {
                            Text(
                                stringResource(R.string.group_departed_roster_detail),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    if (isUnbootstrapped)
                        item(key = "group-unbootstrapped-banner") {
                            GroupUnbootstrappedBanner(
                                group,
                                session.account,
                                vaultState.bootstrapSyncPending,
                            )
                        }
                    if (vaultState.hasMembershipConflict)
                        item {
                            Text(
                                stringResource(R.string.group_conflicting_approvals_detail),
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
                                if (name != group.title) {
                                    Button(
                                        onClick = { scope.launch { session.rename(group, name) } },
                                        enabled =
                                            !session.busy &&
                                                runCatching { GroupSelection.name(name) }.isSuccess,
                                    ) {
                                        Text(stringResource(R.string.group_save_name_action))
                                    }
                                }
                            } else
                                Text(group.title, style = MaterialTheme.typography.headlineMedium)
                            if (session.isActive(groupID) && group.isV2) {
                                GroupPushLevelCard(
                                    group,
                                    session.busy,
                                    { level ->
                                        scope.launch { session.setPushLevel(group, level) }
                                    },
                                    chat,
                                )
                            } else if (GroupsUpgrade.muteDeliveryQualified) {
                                Row {
                                    Text(
                                        stringResource(R.string.group_mute_title),
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        vaultState.muted,
                                        { muted ->
                                            scope.launch { session.muteAsync(groupID, muted) }
                                        },
                                    )
                                }
                                Text(
                                    stringResource(R.string.group_mute_detail),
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
                                stringResource(R.string.group_language_personal_detail),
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
                        }
                    }
                    if (session.isActive(groupID) && group.manages(session.account))
                        item(key = "group-invite-actions") {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Button(
                                    onClick = onInvite,
                                    enabled = group.effectiveMemberCount < group.maxMembers,
                                    modifier = Modifier.testTag("group-info-invite-button"),
                                ) {
                                    Text(stringResource(R.string.group_field_invite))
                                }
                                GroupInviteLinkCard(session, group)
                            }
                        }
                    val activePendingInvitations =
                        group.invitations.filter { inv ->
                            inv.state == "pending" && group.members.none { it.id == inv.user }
                        }
                    if (activePendingInvitations.isNotEmpty())
                        item(key = "group-pending-invitations-header") {
                            Text(
                                stringResource(R.string.group_pending_invitations_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    items(activePendingInvitations, key = { "pending:${it.id}" }) { invitation ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                people.firstOrNull { it.id == invitation.user }?.displayName
                                    ?: stringResource(R.string.group_invited_person_fallback),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                stringResource(R.string.group_waiting_for_accept),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (session.isActive(groupID) && group.manages(session.account))
                                TextButton(
                                    onClick = {
                                        confirmation =
                                            cancelInvitationConfirmation(
                                                chat.appContext,
                                                invitation.id,
                                            )
                                    }
                                ) {
                                    Text(stringResource(R.string.group_cancel_invitation_action))
                                }
                        }
                    }
                    item(key = "group-people-header") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(
                                    R.string.group_people_count_of_max,
                                    group.effectiveMemberCount,
                                    group.maxMembers,
                                ),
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
                        vaultState.heldControls,
                        key = { "held-control:${it.routed.envelope.id}" },
                    ) { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                stringResource(R.string.group_approval_waiting_review_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                stringResource(R.string.group_approval_waiting_review_detail),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            TextButton(onClick = { reviewIdentity(item.routed.envelope.sender) }) {
                                Text(stringResource(R.string.group_review_inviter_encryption))
                            }
                            TextButton(
                                onClick = {
                                    scope.launch { session.retryHeldAsync(groupID) }
                                }
                            ) {
                                Text(stringResource(R.string.group_try_open_approval))
                            }
                        }
                    }
                    items(vaultState.pendingApprovals, key = { "approval:${it.id}" }) { control ->
                        GroupPendingApprovalCard(
                            group = group,
                            control = control,
                            canBootstrap = control.id in vaultState.bootstrappableApprovalIds,
                            onReviewIdentity = { reviewIdentity(control.sender) },
                            onBootstrap = { bootstrap = control },
                        )
                    }
                    val filteredMembers =
                        if (memberSearch.isBlank()) group.members
                        else
                            group.members.filter {
                                it.name.contains(memberSearch, ignoreCase = true) ||
                                    it.username.contains(memberSearch, ignoreCase = true)
                            }
                    val visibleMembers =
                        if (
                            memberSearch.isBlank() &&
                                !showAllMembers &&
                                filteredMembers.size > GROUP_INFO_INITIAL_VISIBLE_MEMBERS
                        ) {
                            filteredMembers.take(GROUP_INFO_INITIAL_VISIBLE_MEMBERS)
                        } else {
                            filteredMembers
                        }
                    val activeBootstrapped =
                        vaultState.loaded && !isUnbootstrapped && session.isActive(groupID)
                    items(visibleMembers, key = { it.id }) { member ->
                        val isSelf = member.id == session.account
                        val memberLearningContext =
                            if (isSelf) ownGroupContext else memberContexts[member.id]
                        GroupInfoMemberRow(
                            member = member,
                            isSelf = isSelf,
                            needsApproval =
                                activeBootstrapped &&
                                    member.id !in approvedMemberIds &&
                                    group.manages(session.account) &&
                                    !isSelf,
                            canManageRoles =
                                activeBootstrapped &&
                                    group.role(session.account) == GroupRole.OWNER &&
                                    !isSelf,
                            canRemove =
                                activeBootstrapped && group.removes(session.account, member.id),
                            isBlocked = member.id in chat.blockedPeers,
                            blockBusy = blockBusy,
                            learningContext = memberLearningContext,
                            actions =
                                buildGroupMemberRowActions(
                                        context = chat.appContext,
                                        session = session,
                                        group = group,
                                        member = member,
                                        isUnbootstrapped = isUnbootstrapped,
                                        scope = scope,
                                        onReviewIdentity = { reviewIdentity(member.id) },
                                        onReport = { reportTarget = it },
                                        onBlock = { blockTarget = it },
                                        onConfirm = { confirmation = it },
                                        onSafetyNotice = { safetyNotice = it },
                                    )
                                    .withoutResyncIfBlocked(member.id in chat.blockedPeers),
                        )
                    }
                    if (
                        memberSearch.isBlank() &&
                            filteredMembers.size > GROUP_INFO_INITIAL_VISIBLE_MEMBERS
                    ) {
                        item(key = "group-members-toggle-all") {
                            OutlinedButton(
                                onClick = { showAllMembers = !showAllMembers },
                                modifier =
                                    Modifier.fillMaxWidth().testTag("group-members-toggle-all"),
                            ) {
                                Text(
                                    if (showAllMembers)
                                        stringResource(R.string.group_members_show_fewer)
                                    else
                                        stringResource(
                                            R.string.group_members_show_all,
                                            filteredMembers.size,
                                        )
                                )
                            }
                        }
                    }
                    item {
                        GroupLeaveSection(
                            context = chat.appContext,
                            active = session.isActive(groupID),
                            group = group,
                            account = session.account,
                            isUnbootstrapped = isUnbootstrapped,
                            onConfirmLeave = { confirmation = it },
                        )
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
        val isDestructive = action.suffix == "/leave" || action.method == "DELETE"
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
                    Text(
                        action.action,
                        color =
                            if (isDestructive) vipiDestructiveTextColor()
                            else MaterialTheme.colorScheme.primary,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmation = null },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
    bootstrap?.let { control ->
        AlertDialog(
            onDismissRequest = { bootstrap = null },
            title = { Text(stringResource(R.string.group_bootstrap_confirm_title)) },
            text = {
                Text(
                    stringResource(R.string.group_bootstrap_confirm_detail),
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
                    Text(stringResource(R.string.group_confirm_membership_title))
                }
            },
            dismissButton = {
                TextButton(onClick = { bootstrap = null }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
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
        isV2 = group?.isV2 == true,
    )
}

@Composable
private fun GroupUnbootstrappedBanner(
    group: GroupSnapshot,
    account: UUID,
    syncing: Boolean = false,
) {
    val soleOwner =
        group.role(account) == GroupRole.OWNER &&
            group.members.none { it.id != account && it.role != GroupRole.MEMBER }
    Column(
        Modifier.fillMaxWidth().testTag("group-unbootstrapped-banner"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(
                if (syncing) R.string.group_unbootstrapped_syncing_title
                else R.string.group_unbootstrapped_banner_title
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(
                if (soleOwner) R.string.group_unbootstrapped_sole_owner_detail
                else R.string.group_unbootstrapped_banner_detail
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun GroupLeaveSection(
    context: android.content.Context,
    active: Boolean,
    group: GroupSnapshot,
    account: UUID,
    isUnbootstrapped: Boolean,
    onConfirmLeave: (GroupConfirmation) -> Unit,
) {
    val isOwner = active && group.role(account) == GroupRole.OWNER
    val soleOwnerBlocked = isOwner && group.members.size > 1 && !isUnbootstrapped
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            stringResource(R.string.group_privacy_summary),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(R.string.group_leave_privacy_note),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (soleOwnerBlocked) {
            Text(
                stringResource(R.string.group_leave_transfer_first_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            enabled = active && !soleOwnerBlocked,
            onClick = {
                onConfirmLeave(
                    leaveGroupConfirmation(context, group.title, isOwner && !isUnbootstrapped)
                )
            },
        ) {
            Text(
                stringResource(R.string.group_leave_action),
                color =
                    if (active && !soleOwnerBlocked) vipiDestructiveTextColor()
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun GroupMemberRowActions.withoutResyncIfBlocked(blocked: Boolean): GroupMemberRowActions =
    if (blocked) copy(onResync = null) else this

private fun buildGroupMemberRowActions(
    context: android.content.Context,
    session: GroupsSession,
    group: GroupSnapshot,
    member: GroupMember,
    isUnbootstrapped: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    onReviewIdentity: () -> Unit,
    onReport: (GroupReportTarget) -> Unit,
    onBlock: (GroupMemberBlockTarget) -> Unit,
    onConfirm: (GroupConfirmation) -> Unit,
    onSafetyNotice: (String) -> Unit,
): GroupMemberRowActions {
    val canResync =
        !isUnbootstrapped &&
            session.isActive(group.id) &&
            group.manages(session.account) &&
            member.id != session.account
    return GroupMemberRowActions(
        onReviewIdentity = onReviewIdentity,
        onReport = { onReport(GroupReportTarget(member.id, member.name, null)) },
        onBlock = { onBlock(GroupMemberBlockTarget(member.id, member.name)) },
        onApprove = { onConfirm(approveMemberConfirmation(context, member)) },
        onToggleAdmin = { onConfirm(toggleAdminConfirmation(context, member)) },
        onTransferOwnership = { onConfirm(transferOwnershipConfirmation(context, member)) },
        onRemove = { onConfirm(removeMemberConfirmation(context, member)) },
        onResync =
            if (canResync) {
                {
                    scope.launch {
                        if (session.sendResyncToMember(group.id, member.id)) {
                            onSafetyNotice(context.getString(R.string.group_resync_sent_notice))
                        }
                    }
                }
            } else null,
    )
}

private fun cancelInvitationConfirmation(context: android.content.Context, invitationId: UUID) =
    GroupConfirmation(
        context.getString(R.string.group_cancel_invitation_confirm_title),
        context.getString(R.string.group_cancel_invitation_confirm_detail),
        context.getString(R.string.group_cancel_invitation_action),
        "/invitations/$invitationId",
        "DELETE",
    )

private fun approveMemberConfirmation(context: android.content.Context, member: GroupMember) =
    GroupConfirmation(
        context.getString(R.string.group_approve_member_confirm_title, member.name),
        context.getString(R.string.group_approve_member_confirm_detail),
        context.getString(R.string.group_approve_membership_action),
        "/approve/${member.id}",
        "POST",
    )

private fun toggleAdminConfirmation(context: android.content.Context, member: GroupMember) =
    GroupConfirmation(
        if (member.role == GroupRole.ADMIN)
            context.getString(R.string.group_remove_admin_confirm_title)
        else context.getString(R.string.group_make_admin_confirm_title, member.name),
        context.getString(R.string.group_admin_role_confirm_detail),
        context.getString(R.string.group_confirm_role_change_action),
        "/members/${member.id}",
        "PATCH",
        mapOf("role" to if (member.role == GroupRole.ADMIN) "member" else "admin"),
    )

private fun transferOwnershipConfirmation(context: android.content.Context, member: GroupMember) =
    GroupConfirmation(
        context.getString(R.string.group_make_owner_confirm_title, member.name),
        context.getString(R.string.group_make_owner_confirm_detail),
        context.getString(R.string.group_transfer_ownership_action),
        "/members/${member.id}",
        "PATCH",
        mapOf("role" to "owner"),
    )

private fun removeMemberConfirmation(context: android.content.Context, member: GroupMember) =
    GroupConfirmation(
        context.getString(R.string.group_remove_member_confirm_title, member.name),
        context.getString(R.string.group_remove_member_confirm_detail),
        context.getString(R.string.group_remove_person_action),
        "/members/${member.id}",
        "DELETE",
    )

private fun leaveGroupConfirmation(
    context: android.content.Context,
    title: String,
    isOwner: Boolean,
) =
    GroupConfirmation(
        context.getString(R.string.group_leave_confirm_title, title),
        context.getString(
            if (isOwner) R.string.group_leave_transfer_first_detail
            else R.string.group_leave_confirm_detail
        ),
        context.getString(R.string.group_leave_action),
        "/leave",
        "POST",
    )

@Composable
private fun GroupPendingApprovalCard(
    group: GroupSnapshot,
    control: GroupPendingControl,
    canBootstrap: Boolean,
    onReviewIdentity: () -> Unit,
    onBootstrap: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            stringResource(R.string.group_confirm_membership_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            stringResource(R.string.group_confirm_membership_detail),
            style = MaterialTheme.typography.bodyLarge,
        )
        TextButton(onClick = onReviewIdentity) {
            Text(stringResource(R.string.group_review_inviter_encryption))
        }
        control.transition.members.forEach { person ->
            val member = group.members.firstOrNull { it.id == person.id }
            Text(
                (member?.let { "${it.name} · @${it.username}" } ?: person.id.toString()) +
                    " · ${person.role.localizedLabel()}",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (canBootstrap) {
            Button(onClick = onBootstrap) {
                Text(stringResource(R.string.group_confirm_these_people_action))
            }
        } else {
            Text(
                stringResource(R.string.group_earlier_approval_missing_detail),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
