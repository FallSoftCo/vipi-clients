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
internal fun GroupsHomeScreen(
    session: GroupsSession,
    onCreate: () -> Unit,
    onOpen: (UUID) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val revision = session.revision
    val streaks =
        streakCounts(
            session.store.vault,
            true,
            (session.groups + session.departedGroups).map { it.id },
            revision,
        )
    LaunchedEffect(session) { session.refresh() }
    GroupFrame(stringResource(R.string.groups_title), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item { NewGroupAction(onClick = onCreate) }
            item { GroupNotice(session) }
            if (session.busy && !session.loaded)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Loading groups", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            if (session.invitations.isNotEmpty())
                item { Text("Invitations", style = MaterialTheme.typography.titleLarge) }
            items(session.invitations, key = { "invite:${it.id}" }) { invitation ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(invitation.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "You’re invited to join. You’ll receive messages sent after you join; earlier messages stay private.",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { scope.launch { session.answer(invitation, true) } },
                                enabled = !session.busy,
                            ) {
                                Text(stringResource(R.string.group_field_join))
                            }
                            OutlinedButton(
                                onClick = { scope.launch { session.answer(invitation, false) } },
                                enabled = !session.busy,
                            ) {
                                Text(stringResource(R.string.group_field_decline))
                            }
                        }
                    }
                }
            }
            if (session.groups.isEmpty() && !session.busy)
                item {
                    Text(
                        stringResource(R.string.groups_none_yet),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            items(session.groups.sortedBy { it.title.lowercase() }, key = { it.id }) { group ->
                Card(onClick = { onOpen(group.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GroupStreakTitle(group.title, streaks[group.id] ?: 0)
                        Text(
                            "${group.members.size} people${if (GroupsUpgrade.muteDeliveryQualified && session.preferences(group.id).muted) " · Muted" else ""}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val unread = session.unread(group.id)
                        if (unread > 0)
                            Text(
                                "$unread unread",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                            )
                    }
                }
            }
            if (session.departedGroups.isNotEmpty())
                item { Text("Past groups", style = MaterialTheme.typography.titleLarge) }
            items(session.departedGroups, key = { "past:${it.id}" }) { group ->
                Card(onClick = { onOpen(group.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GroupStreakTitle(group.title, streaks[group.id] ?: 0)
                        Text(
                            "Left group · Messages saved here",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            item {
                TextButton(
                    onClick = { scope.launch { session.refresh() } },
                    enabled = !session.busy,
                ) {
                    Text("Refresh groups")
                }
            }
        }
    }
}

internal fun LazyListScope.groupPeoplePicker(
    people: List<ChatProfile>,
    account: UUID,
    occupied: Set<UUID>,
    selected: Set<UUID>,
    search: String,
    onSearch: (String) -> Unit,
    onChange: (Set<UUID>) -> Unit,
    onError: (String) -> Unit,
) {
    item {
        OutlinedTextField(
            search,
            onSearch,
            label = { Text(stringResource(R.string.group_field_search)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
    }
    val matches =
        people
            .filter {
                it.id != account &&
                    it.id !in occupied &&
                    (search.isEmpty() ||
                        it.displayName.contains(search, true) ||
                        it.username.contains(search, true))
            }
            .sortedBy { it.displayName.lowercase() }
    if (matches.isEmpty())
        item {
            Text(
                if (people.isEmpty()) stringResource(R.string.group_field_add_first)
                else stringResource(R.string.group_field_no_match),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    items(matches, key = { it.id }) { person ->
        Surface(
            onClick = {
                try {
                    onChange(GroupSelection.toggle(person.id, selected, account, occupied))
                } catch (e: IllegalArgumentException) {
                    onError(e.message ?: "You can choose up to 15 other people.")
                }
            },
            modifier =
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    role = Role.Checkbox
                    stateDescription = if (person.id in selected) "Selected" else "Not selected"
                },
        ) {
            Row(
                Modifier.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(person.displayName, style = MaterialTheme.typography.titleMedium)
                    Text("@${person.username}", style = MaterialTheme.typography.bodyLarge)
                }
                Checkbox(person.id in selected, onCheckedChange = null)
            }
        }
    }
}
