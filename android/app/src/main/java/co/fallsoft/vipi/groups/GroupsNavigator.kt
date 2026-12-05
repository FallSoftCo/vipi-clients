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

/** The opt-in debug build opens this route with the signed-in account’s immersion owner. */
@Composable
internal fun GroupsNavigator(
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
                    )
                }
            }
        "info" ->
            selected?.let {
                GroupInfoScreen(
                    session,
                    it,
                    people,
                    reviewIdentity,
                    onInvite = { route = "invite" },
                    onLeft = { route = "home" },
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
