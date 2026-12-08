package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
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
    var search by remember { mutableStateOf("") }
    GroupFrame(stringResource(R.string.group_field_invite), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Text(
                    "People choose whether to join. They’ll only receive messages sent after they accept.",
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
                )
                item {
                    (notice ?: session.notice)?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item {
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
                        enabled = !session.busy && selected.isNotEmpty(),
                    ) {
                        Text("Invite ${selected.size} people")
                    }
                }
            }
        }
    }
}
