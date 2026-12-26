package co.fallsoft.vipi.groups

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ChatStreakBadge
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.ui.PredictiveBackHost
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiScreenTransition
import java.util.UUID
import kotlinx.coroutines.launch

internal fun groupRouteDepth(route: String): Int =
    when (route) {
        "home",
        "direct-create" -> 0
        "create" -> 1
        "conversation" -> 2
        "info" -> 3
        "invite" -> 4
        else -> 0
    }

private data class GroupNavDestination(val route: String, val groupId: UUID?, val depth: Int) {
    val contentKey: String
        get() = if (route == "conversation" && groupId != null) "$route:$groupId" else route
}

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
    initialJumpMessageId: UUID? = null,
    onConsumeInitialJumpMessage: () -> Unit = {},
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
    var pendingJumpMessageId by remember(session.account, selected) { mutableStateOf<UUID?>(null) }
    val activeJumpMessageId = pendingJumpMessageId ?: initialJumpMessageId
    LaunchedEffect(route, selected) {
        val activeId = if (route == "conversation") selected else null
        chat.activeGroupId = activeId
        if (activeId != null) onVisitConversation(activeId)
    }
    DisposableEffect(chat) { onDispose { chat.activeGroupId = null } }
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val destination =
        GroupNavDestination(
            route = route,
            groupId = if (route == "home" || route == "direct-create") null else selected,
            depth = groupRouteDepth(route),
        )
    AnimatedContent(
        targetState = destination,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentKey = { it.contentKey },
        transitionSpec = {
            vipiScreenTransition(
                fromDepth = initialState.depth,
                toDepth = targetState.depth,
                rtl = rtl,
                motionEnabled = motionEnabled,
            )
        },
        label = "groups-route",
    ) { target ->
        val slotActive =
            route == target.route &&
                (target.route == "home" ||
                    target.route == "direct-create" ||
                    selected == target.groupId)
        val slotBack: () -> Unit = {
            when (target.route) {
                "home",
                "direct-create" -> onBack()
                "conversation" -> if (entryGroup != null) onBack() else route = "home"
                "invite" -> route = "info"
                "info" -> route = "conversation"
                else -> route = "home"
            }
        }
        PredictiveBackHost(
            enabled = slotActive,
            onBack = slotBack,
            motionEnabled = motionEnabled,
        ) {
            when (target.route) {
                "direct-create",
                "create" ->
                    GroupCreateScreen(
                        session,
                        people,
                        onBack = slotBack,
                        onCreated = {
                            selected = it
                            route = "conversation"
                        },
                    )
                "conversation" ->
                    target.groupId?.let { groupID ->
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
                                onBack = slotBack,
                                downloadsEnabled = downloadsEnabled,
                                notificationPrompts = notificationPrompts,
                                notificationPreviews = notificationPreviews,
                                onNotificationPermission = onNotificationPermission,
                                pendingJumpMessageId = activeJumpMessageId,
                                onConsumeJumpMessage = {
                                    pendingJumpMessageId = null
                                    onConsumeInitialJumpMessage()
                                },
                            )
                        }
                    }
                "info" ->
                    target.groupId?.let { groupID ->
                        val ref = ConversationRef.Group(groupID)
                        GroupInfoScreen(
                            chat,
                            session,
                            groupID,
                            people,
                            reviewIdentity,
                            onInvite = { route = "invite" },
                            onLeft = { if (entryGroup != null) onBack() else route = "home" },
                            onBack = { route = "conversation" },
                            source = source,
                            target = targetFor(ref),
                            translation = translationFor(ref),
                            onJumpToMessage = { msgId ->
                                pendingJumpMessageId = msgId
                                route = "conversation"
                            },
                        )
                    }
                "invite" ->
                    target.groupId?.let {
                        GroupInviteScreen(session, it, people, onBack = { route = "info" })
                    }
                else ->
                    GroupsHomeScreen(
                        session,
                        people = people,
                        onCreate = { route = "create" },
                        onOpen = {
                            selected = it
                            route = "conversation"
                        },
                        onBack = onBack,
                    )
            }
        }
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
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back),
                            )
                        }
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
                Text(stringResource(R.string.groups_refresh_single_action))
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
