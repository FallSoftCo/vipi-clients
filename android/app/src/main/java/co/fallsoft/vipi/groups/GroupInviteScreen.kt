package co.fallsoft.vipi.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun GroupInviteScreen(
    session: GroupsSession,
    groupID: UUID,
    people: List<ChatProfile>,
    onBack: () -> Unit,
) {
    var selected by remember { mutableStateOf(emptySet<UUID>()) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val activeNotice = notice ?: session.notice
    var lastNotice by remember { mutableStateOf(activeNotice) }
    if (activeNotice != null) lastNotice = activeNotice
    LaunchedEffect(session.notice) {
        if (session.notice != null) VipiHaptics.actionReject(view)
    }
    var search by remember { mutableStateOf("") }
    GroupFrame(stringResource(R.string.group_field_invite), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.group_invite_screen_intro),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            session.group(groupID)?.let { group ->
                if (session.isActive(groupID) && group.manages(session.account)) {
                    item { GroupInviteLinkCard(session, group) }
                }
                groupPeoplePicker(
                    people,
                    session.account,
                    (group.members.filter { it.id != session.account }.map { it.id } +
                            group.invitations.map { it.user })
                        .toSet(),
                    selected,
                    search,
                    { search = it },
                    {
                        selected = it
                        notice = null
                    },
                    { notice = it },
                    maxMembers = group.maxMembers,
                )
                item {
                    AnimatedVisibility(
                        visible = activeNotice != null,
                        enter = VipiMotion.bannerEnter(motionEnabled),
                        exit = VipiMotion.bannerExit(motionEnabled),
                    ) {
                        (activeNotice ?: lastNotice)?.let { errorText ->
                            Text(
                                errorText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                item {
                    val inviteEnabled = !session.busy && selected.isNotEmpty()
                    val inviteInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            scope.launch {
                                for (id in selected.sortedBy(UUID::toString)) {
                                    val current = session.group(groupID) ?: return@launch
                                    if (!session.invite(current, id)) return@launch
                                    selected = selected - id
                                }
                                onBack()
                            }
                        },
                        enabled = inviteEnabled,
                        interactionSource = inviteInteraction,
                        modifier =
                            Modifier.vipiPressScale(
                                inviteInteraction,
                                enabled = inviteEnabled,
                                motionEnabled = motionEnabled,
                            ),
                    ) {
                        Text(
                            pluralStringResource(
                                R.plurals.group_invite_people_action,
                                selected.size,
                                selected.size,
                            )
                        )
                    }
                }
            }
        }
    }
}
