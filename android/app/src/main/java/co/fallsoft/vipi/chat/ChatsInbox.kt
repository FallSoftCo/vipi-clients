package co.fallsoft.vipi.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.FeedbackInvitation
import co.fallsoft.vipi.app.MamboAccountSheet
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.DeviceRecoveryCard
import co.fallsoft.vipi.auth.ReauthenticationCard
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatsInbox(model: VipiModel, listState: LazyListState, waterClock: WaterClock) {
    val chat = model.chat
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    val threads = chat?.threads.orEmpty()
    val groups = chat?.takeIf { it.userID == model.authentication.userID }?.groups
    val activeGroups =
        remember(groups, groups?.groups) {
            if (groups == null) emptyList()
            else groups.groups.filter { it.role(groups.account) != null }
        }
    var summaries by remember(groups) { mutableStateOf(emptyMap<UUID, Pair<GroupMessage?, Int>>()) }
    LaunchedEffect(groups, activeGroups, groups?.revision) {
        if (groups != null && activeGroups.isNotEmpty()) {
            // Older histories build their encrypted summary once, outside the UI thread.
            summaries =
                withContext(Dispatchers.IO) {
                    activeGroups.associate { it.id to groups.store.inboxSummary(it.id) }
                }
        }
    }
    val groupRows =
        remember(activeGroups, summaries) {
            activeGroups.map { group ->
                InboxGroup(group, summaries[group.id]?.first, summaries[group.id]?.second ?: 0)
            }
        }
    val rows =
        remember(threads, groupRows) {
            (threads.map { InboxEntry.Direct(it) } + groupRows).sortedWith(
                compareByDescending<InboxEntry> { it.time }.thenBy { it.key }
            )
        }
    val groupStreaks =
        streakCounts(chat?.streakVault, true, groupRows.map { it.group.id }, groups?.revision ?: 0)
    val streaks =
        streakCounts(chat?.streakVault, false, threads.map { it.peer }, chat?.revision ?: 0)
    val ready = chat?.ready == true
    val needsRecovery = chat?.needsDeviceRecovery == true
    val needsSignIn = chat?.needsReauthentication == true
    val loading =
        model.authentication.userID != null &&
            !needsRecovery &&
            !needsSignIn &&
            (!ready || model.chatError != null)
    val newChat = { model.navigate(Screen.NEW_CHAT) }
    val canCompose =
        ready && !needsRecovery && !needsSignIn && chat.userID == model.authentication.userID
    val newChatLabel = stringResource(R.string.nav_new_chat)
    // The action belongs to the conversation pane on expanded/folded widths.
    // The outer canvas still covers the complete edge-to-edge window.
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        ConversationWaterScene(
            model.immersionMode,
            model.animateConversationBackground,
            Modifier.matchParentSize(),
            waterClock,
            plainBackground = prefersIncreasedContrast(),
            listSurface = true,
        )
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            floatingActionButtonPosition = FabPosition.End,
            floatingActionButton = {
                if (canCompose) NewChatFab(newChat)
                else if (rows.isNotEmpty())
                    FloatingActionButton(
                        onClick = { if (ready) newChat() },
                        containerColor =
                            if (ready) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor =
                            if (ready) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier.testTag("inbox-compose").semantics {
                                contentDescription = newChatLabel
                                if (!ready) disabled()
                            },
                    ) {
                        Icon(Icons.Outlined.Edit, null)
                    }
            },
        ) { insets ->
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                    ChatsHeader(model)
                    if (canCompose) FeedbackInvitation(chat, model.feedbackSession)
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
                    )
                    // Reserve the complete 56dp FAB +16dp placement gap +16dp
                    // breathing room, so the final row scrolls fully above it.
                    LazyColumn(
                        Modifier.fillMaxSize().testTag("inbox-list"),
                        state = listState,
                        contentPadding =
                            PaddingValues(
                                bottom = if (rows.isNotEmpty() || canCompose) 88.dp else 0.dp
                            ),
                    ) {
                        if (chat != null && needsRecovery)
                            item("recovery") {
                                Box(Modifier.padding(20.dp)) {
                                    DeviceRecoveryCard(chat) {
                                        model.authentication.signIn(
                                            context,
                                            expectedUser = chat.userID,
                                        )
                                    }
                                }
                            }
                        else if (chat != null && needsSignIn)
                            item("authorization") {
                                Box(Modifier.padding(20.dp)) {
                                    ReauthenticationCard(
                                        chat,
                                        model.authentication.busy,
                                        model.authentication.error,
                                    ) { expected ->
                                        model.authentication.signIn(
                                            context,
                                            expectedUser = expected,
                                        )
                                    }
                                }
                            }
                        if (loading)
                            item("loading") {
                                Column(
                                    Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (chat?.busy == true)
                                        Text(
                                            stringResource(R.string.inbox_connecting),
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    Text(
                                        model.chatError
                                            ?: chat?.notice
                                            ?: stringResource(R.string.conversations_local),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (chat?.busy == true)
                                        CircularProgressIndicator(Modifier.size(24.dp))
                                    else
                                        TextButton(
                                            onClick = { scope.launch { model.activateChats() } }
                                        ) {
                                            Text(stringResource(R.string.inbox_try_again))
                                        }
                                }
                            }
                        else {
                            if (model.waitingForInviter && model.pendingInvitation != null) {
                                item("invitation-waiting") {
                                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                        Text(
                                            stringResource(R.string.invitation_waiting_for_friend),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Row {
                                            TextButton(onClick = model::retryInvitation) {
                                                Text(stringResource(R.string.inbox_try_again))
                                            }
                                            TextButton(
                                                onClick = {
                                                    model.dismissInvitationError(discard = true)
                                                }
                                            ) {
                                                Text(
                                                    stringResource(
                                                        R.string.dismiss_friend_invitation
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (!needsSignIn && !needsRecovery)
                                chat?.notice?.let { notice ->
                                    item("notice") {
                                        Text(
                                            notice,
                                            Modifier.padding(20.dp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            if (rows.isNotEmpty() && chat != null) {
                                items(rows, key = { it.key }) { row ->
                                    when (row) {
                                        is InboxEntry.Direct ->
                                            InboxConversationRow(
                                                chat,
                                                row.thread,
                                                streaks[row.thread.peer] ?: 0,
                                            ) {
                                                model.openConversation(row.thread.peer)
                                            }
                                        is InboxGroup ->
                                            InboxRow(
                                                row.group.id,
                                                row.group.title,
                                                row.unread,
                                                row.latest?.createdAt,
                                                groupStreaks[row.group.id] ?: 0,
                                                true,
                                                { model.openInboxGroup(row.group.id) },
                                            ) {
                                                row.latest?.let { message ->
                                                    InboxMessagePreview(
                                                        chat,
                                                        ConversationRef.Group(row.group.id),
                                                        message.renderID,
                                                        message.text,
                                                        row.unread > 0,
                                                    )
                                                }
                                                    ?: Text(
                                                        stringResource(R.string.groups_title),
                                                        color =
                                                            MaterialTheme.colorScheme
                                                                .onSurfaceVariant,
                                                    )
                                            }
                                    }
                                }
                            } else if (model.authentication.userID == null)
                                item("account") {
                                    InboxSignedOutPrompt(model) { accountSheet = true }
                                }
                            else if (!needsRecovery && !needsSignIn)
                                item("empty") {
                                    InboxEmptyPrompt(
                                        model,
                                        canCompose = canCompose,
                                        ready = ready,
                                        newChatLabel = newChatLabel,
                                        onNewChat = newChat,
                                    )
                                }
                        }
                    }
                }
            }
        }
    }
    if (accountSheet)
        MamboAccountSheet(
            model,
            signIn = true,
            onDismiss = { accountSheet = false },
            onContinueWithoutAccount = { accountSheet = false },
        )
}

internal sealed interface InboxEntry {
    val time: Long?
    val key: String

    data class Direct(val thread: ChatThread) : InboxEntry {
        override val time
            get() = thread.latest?.createdAt

        override val key
            get() = thread.peer.toString()
    }
}

internal data class InboxGroup(
    val group: GroupSnapshot,
    val latest: GroupMessage?,
    val unread: Int,
) : InboxEntry {
    override val time
        get() = latest?.createdAt

    override val key
        get() = "group-${group.id}"
}

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.InboxSignedOutPrompt(
    model: VipiModel,
    onSignIn: () -> Unit,
) {
    Column(
        Modifier.fillParentMaxSize().testTag("inbox-account").padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.AccountCircle,
                null,
                Modifier.padding(18.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        val invited = model.invitationUsername
        val heading =
            if (model.pendingInvitation != null) stringResource(R.string.invitation_sign_in)
            else if (invited == null) stringResource(R.string.inbox_account_required)
            else stringResource(R.string.inbox_invited_account, invited)
        Text(
            heading,
            textAlign = TextAlign.Center,
            fontSize = 23.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.inbox_account_detail),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onSignIn,
            modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-sign-in"),
        ) {
            Text(
                stringResource(R.string.inbox_sign_in),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.InboxEmptyPrompt(
    model: VipiModel,
    canCompose: Boolean,
    ready: Boolean,
    newChatLabel: String,
    onNewChat: () -> Unit,
) {
    Column(
        Modifier.fillParentMaxSize().testTag("inbox-empty").padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.Forum,
                null,
                Modifier.padding(18.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.inbox_find_or_invite),
            textAlign = TextAlign.Center,
            fontSize = 23.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.inbox_empty_any_friend),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!canCompose) Spacer(Modifier.height(16.dp))
        if (!canCompose)
            Button(
                onClick = onNewChat,
                enabled = ready,
                modifier =
                    Modifier.heightIn(min = 48.dp).testTag("inbox-compose").semantics {
                        contentDescription = newChatLabel
                    },
            ) {
                Text(newChatLabel, style = MaterialTheme.typography.titleMedium)
            }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { model.openGuide() },
            modifier = Modifier.testTag("inbox-empty-tour"),
        ) {
            Text(stringResource(R.string.mambo_reentry))
        }
    }
}
