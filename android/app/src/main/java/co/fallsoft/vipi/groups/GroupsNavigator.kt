package co.fallsoft.vipi.groups

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ChatStreakBadge
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import java.util.UUID
import kotlinx.coroutines.launch

/** The opt-in debug build opens this route with the signed-in account’s immersion owner. */
@Composable
internal fun GroupsNavigator(
    chat: ChatSession,
    session: GroupsSession,
    people: List<ChatProfile>,
    source: String,
    defaultTarget: String,
    translationFor: (ConversationRef) -> ConversationTranslation?,
    targetFor: (ConversationRef) -> String,
    usesDefaultFor: (ConversationRef) -> Boolean,
    onLanguage: (ConversationRef, String) -> Unit,
    onUseDefaultLanguage: (ConversationRef) -> Unit,
    changeMode: (ImmersionMode) -> Unit,
    reviewIdentity: (UUID) -> Unit,
    onBack: () -> Unit,
    startWithCreate: Boolean = false,
    entryGroup: UUID? = null,
    onVisitConversation: (UUID) -> Unit = {},
    downloadsEnabled: Boolean = true,
    notificationPrompts: NotificationPromptCoordinator? = null,
    notificationPreviews: Boolean = true,
    onNotificationPermission: () -> Unit = {},
) {
    var route by
        remember(session.account, entryGroup) {
            mutableStateOf(
                when {
                    entryGroup != null -> "conversation"
                    startWithCreate -> "direct-create"
                    else -> "home"
                }
            )
        }
    var selected by remember(session.account, entryGroup) { mutableStateOf(entryGroup) }
    val back: () -> Unit = {
        when (route) {
            "home",
            "direct-create" -> onBack()
            "conversation" -> if (entryGroup != null) onBack() else route = "home"
            "invite" -> route = "info"
            "info" -> route = "conversation"
            else -> route = "home"
        }
    }
    LaunchedEffect(route, selected) {
        if (route == "conversation") selected?.let(onVisitConversation)
    }
    BackHandler(onBack = back)
    when (route) {
        "direct-create",
        "create" ->
            GroupCreateScreen(
                session,
                people,
                onBack = back,
                onCreated = {
                    selected = it
                    route = "conversation"
                },
            )
        "conversation" ->
            selected?.let { groupID ->
                val ref = ConversationRef.Group(groupID)
                translationFor(ref)?.let { translation ->
                    GroupConversationScreen(
                        chat,
                        session,
                        groupID,
                        people,
                        translation,
                        source,
                        targetFor(ref),
                        defaultTarget,
                        usesDefaultFor(ref),
                        changeMode,
                        onLanguage = { onLanguage(ref, it) },
                        onUseDefaultLanguage = { onUseDefaultLanguage(ref) },
                        onInfo = { route = "info" },
                        onBack = back,
                        downloadsEnabled = downloadsEnabled,
                        notificationPrompts = notificationPrompts,
                        notificationPreviews = notificationPreviews,
                        onNotificationPermission = onNotificationPermission,
                    )
                }
            }
        "info" ->
            selected?.let {
                GroupInfoScreen(
                    chat,
                    session,
                    it,
                    people,
                    reviewIdentity,
                    onInvite = { route = "invite" },
                    onLeft = { if (entryGroup != null) onBack() else route = "home" },
                    onBack = { route = "conversation" },
                )
            }
        "invite" ->
            selected?.let { GroupInviteScreen(session, it, people, onBack = { route = "info" }) }
        else ->
            GroupsHomeScreen(
                session,
                onCreate = { route = "create" },
                onOpen = {
                    selected = it
                    route = "conversation"
                },
                onBack = onBack,
            )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupFrame(
    title: String,
    onBack: () -> Unit,
    titleArt: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            if (titleArt != null)
                                BoxWithConstraints(
                                    Modifier.weight(1f).padding(end = 12.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    if (maxWidth >= 92.dp) titleArt()
                                }
                        }
                    },
                    navigationIcon = {
                        TextButton(onClick = onBack) { Text(stringResource(R.string.nav_back)) }
                    },
                )
            },
            content = content,
        )
    }
}

@Composable
internal fun GroupNotice(session: GroupsSession) {
    val scope = rememberCoroutineScope()
    session.notice?.let {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = { scope.launch { session.refresh() } }, enabled = !session.busy) {
                Text("Refresh group")
            }
        }
    }
}

@Composable
internal fun GroupStreakTitle(title: String, streak: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge)
        ChatStreakBadge(streak, group = true)
    }
}
