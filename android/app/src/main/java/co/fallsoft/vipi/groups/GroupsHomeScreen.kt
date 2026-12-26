package co.fallsoft.vipi.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.NewGroupAction
import co.fallsoft.vipi.chat.RollingCountText
import co.fallsoft.vipi.chat.streakCounts
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiAnimateItem
import co.fallsoft.vipi.ui.vipiPressScale
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun GroupsHomeScreen(
    session: GroupsSession,
    onCreate: () -> Unit,
    onOpen: (UUID) -> Unit,
    onBack: () -> Unit,
    people: List<ChatProfile> = emptyList(),
) {
    val scope = rememberCoroutineScope()
    val motionEnabled = rememberVipiMotionEnabled()
    val revision = session.revision
    val peopleById = remember(people) { people.associateBy(ChatProfile::id) }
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
                        Text(
                            stringResource(R.string.groups_loading),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            if (session.invitations.isNotEmpty())
                item {
                    Text(
                        stringResource(R.string.groups_invitations_heading),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            items(session.invitations, key = { "invite:${it.id}" }) { invitation ->
                val inviterLabel =
                    co.fallsoft.vipi.chat.formatGroupInviterLabel(peopleById[invitation.invitedBy])
                OutlinedCard(vipiAnimateItem(motionEnabled, Modifier.fillMaxWidth())) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(invitation.title, style = MaterialTheme.typography.titleMedium)
                        inviterLabel?.let { label ->
                            Text(
                                stringResource(R.string.groups_invited_by_label, label),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            stringResource(R.string.groups_invitation_detail),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val joinInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = { scope.launch { session.answer(invitation, true) } },
                                enabled = !session.busy,
                                interactionSource = joinInteraction,
                                modifier =
                                    Modifier.vipiPressScale(
                                        joinInteraction,
                                        enabled = !session.busy,
                                        motionEnabled = motionEnabled,
                                    ),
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
                Card(
                    onClick = { onOpen(group.id) },
                    modifier = vipiAnimateItem(motionEnabled, Modifier.fillMaxWidth()),
                ) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GroupStreakTitle(group.title, streaks[group.id] ?: 0)
                        val context = LocalContext.current
                        val peopleLabel =
                            pluralStringResource(
                                R.plurals.group_header_people,
                                group.effectiveMemberCount,
                                group.effectiveMemberCount,
                            )
                        val mutedBadge =
                            if (group.isV2) {
                                when (group.pushLevel) {
                                    GroupPushLevel.MUTED ->
                                        " · " + stringResource(R.string.groups_badge_muted)
                                    GroupPushLevel.MENTIONS ->
                                        " · " + stringResource(R.string.groups_badge_mentions)
                                    GroupPushLevel.ALL -> ""
                                }
                            } else if (
                                GroupsUpgrade.muteDeliveryQualified &&
                                    session.preferences(group.id).muted
                            )
                                " · " + stringResource(R.string.groups_badge_muted)
                            else ""
                        Text(
                            "$peopleLabel$mutedBadge",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val unread = session.unread(group.id)
                        var lastUnread by
                            remember(group.id) { mutableIntStateOf(unread.coerceAtLeast(1)) }
                        if (unread > 0) lastUnread = unread
                        AnimatedVisibility(
                            visible = unread > 0,
                            enter = VipiMotion.bannerEnter(motionEnabled),
                            exit = VipiMotion.bannerExit(motionEnabled),
                        ) {
                            RollingCountText(
                                count = if (unread > 0) unread else lastUnread,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                motionEnabled = motionEnabled,
                                label = "group-unread-count",
                            ) { value ->
                                context.getString(R.string.groups_unread_count, value)
                            }
                        }
                    }
                }
            }
            if (session.departedGroups.isNotEmpty())
                item {
                    Text(
                        stringResource(R.string.groups_past_heading),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            items(session.departedGroups, key = { "past:${it.id}" }) { group ->
                Card(
                    onClick = { onOpen(group.id) },
                    modifier = vipiAnimateItem(motionEnabled, Modifier.fillMaxWidth()),
                ) {
                    Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GroupStreakTitle(group.title, streaks[group.id] ?: 0)
                        Text(
                            stringResource(R.string.groups_left_saved_detail),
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
                    Text(stringResource(R.string.groups_refresh_action))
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
    maxMembers: Int = GroupsUpgrade.maximumPeopleV2,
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
        val context = LocalContext.current
        val view = LocalView.current
        val motionEnabled = rememberVipiMotionEnabled()
        val isSelected = person.id in selected
        val stateLabel =
            if (isSelected) stringResource(R.string.groups_state_selected)
            else stringResource(R.string.groups_state_not_selected)
        val checkScale = remember { Animatable(1f) }
        var previousSelected by remember { mutableStateOf(isSelected) }
        LaunchedEffect(isSelected, motionEnabled) {
            if (isSelected != previousSelected) {
                previousSelected = isSelected
                if (motionEnabled) {
                    checkScale.snapTo(if (isSelected) 0.80f else 0.90f)
                    checkScale.animateTo(1f, VipiMotion.bouncyMicroSpec(true))
                } else {
                    checkScale.snapTo(1f)
                }
            }
        }
        Surface(
            onClick = {
                try {
                    onChange(
                        GroupSelection.toggle(person.id, selected, account, occupied, maxMembers)
                    )
                    VipiHaptics.selectionTick(view)
                } catch (e: IllegalArgumentException) {
                    VipiHaptics.actionReject(view)
                    onError(
                        e.message
                            ?: context.getString(R.string.groups_max_people_error, maxMembers - 1)
                    )
                }
            },
            modifier =
                vipiAnimateItem(motionEnabled, Modifier.fillMaxWidth()).semantics(
                    mergeDescendants = true
                ) {
                    role = Role.Checkbox
                    stateDescription = stateLabel
                },
        ) {
            Row(
                Modifier.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(person.displayName, style = MaterialTheme.typography.titleMedium)
                    Text("@${person.username}", style = MaterialTheme.typography.bodyLarge)
                }
                Box(
                    Modifier.graphicsLayer {
                        scaleX = checkScale.value
                        scaleY = checkScale.value
                    }
                ) {
                    Checkbox(isSelected, onCheckedChange = null)
                }
            }
        }
    }
}
