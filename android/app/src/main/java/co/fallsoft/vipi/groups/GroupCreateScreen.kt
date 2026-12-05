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

@Composable
internal fun GroupCreateScreen(
    session: GroupsSession,
    people: List<ChatProfile>,
    onBack: () -> Unit,
    onCreated: (UUID) -> Unit,
) {
    val draft = remember(session) { session.store.creationDraft() }
    var name by
        remember(session) { mutableStateOf(session.pendingCreateTitle() ?: draft?.title.orEmpty()) }
    var selected by
        remember(session) {
            mutableStateOf(draft?.people.orEmpty().intersect(people.map { it.id }.toSet()))
        }
    var saved by remember(session) { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var editingName by remember { mutableStateOf(false) }
    var created by remember(session) { mutableStateOf(draft?.createdGroup) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    GroupFrame(
        stringResource(R.string.new_group_action),
        onBack,
        titleArt = { ScreenSpot(R.drawable.vipi_spot_new_group, editingName) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag("new-group-roster"),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    OutlinedTextField(
                        name,
                        {
                            name = it
                            saved = false
                        },
                        label = { Text(stringResource(R.string.group_field_name)) },
                        placeholder = { Text(stringResource(R.string.group_field_example)) },
                        enabled = created == null && !session.busy,
                        modifier =
                            Modifier.fillMaxWidth().onFocusChanged { editingName = it.isFocused },
                    )
                }
                item {
                    Text(
                        stringResource(R.string.group_field_limit),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                item {
                    Text(
                        stringResource(R.string.group_field_privacy),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    Text(
                        stringResource(R.string.group_field_selected, selected.size + 1),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                groupPeoplePicker(
                    people,
                    session.account,
                    emptySet(),
                    selected,
                    search,
                    { search = it },
                    {
                        selected = it
                        error = null
                        saved = false
                    },
                    { error = it },
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                (error ?: session.notice)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (!session.remoteAvailable) {
                    Text(
                        stringResource(
                            if (saved) R.string.group_draft_saved else R.string.group_draft_offline
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    Button(
                        onClick = {
                            session.store.saveCreationDraft(
                                GroupCreationDraft(name, selected, created)
                            )
                            saved = true
                        },
                        enabled = !saved && (name.isNotBlank() || selected.isNotEmpty()),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.group_draft_save))
                    }
                } else
                    Button(
                        onClick = {
                            scope.launch {
                                session.store.saveCreationDraft(
                                    GroupCreationDraft(name, selected, created)
                                )
                                var current =
                                    if (created != null)
                                        session.group(requireNotNull(created)) ?: return@launch
                                    else
                                        session.create(name, selected)?.also { created = it.id }
                                            ?: return@launch
                                for (id in selected.sortedBy(UUID::toString)) {
                                    if (
                                        current.members.none { it.id == id } &&
                                            current.invitations.none { it.user == id }
                                    ) {
                                        if (!session.invite(current, id)) return@launch
                                        current = session.group(current.id) ?: return@launch
                                    }
                                    selected = selected - id
                                    if (selected.isNotEmpty())
                                        session.store.saveCreationDraft(
                                            GroupCreationDraft(name, selected, current.id)
                                        )
                                }
                                session.store.clearCreationDraft()
                                onCreated(current.id)
                            }
                        },
                        enabled =
                            !session.busy &&
                                (created != null || selected.isNotEmpty()) &&
                                runCatching { GroupSelection.name(name) }.isSuccess,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(
                            when {
                                created != null -> stringResource(R.string.group_field_retry)
                                selected.isEmpty() -> stringResource(R.string.group_field_create)
                                else ->
                                    stringResource(R.string.group_field_invite_count, selected.size)
                            }
                        )
                    }
            }
        }
    }
}
