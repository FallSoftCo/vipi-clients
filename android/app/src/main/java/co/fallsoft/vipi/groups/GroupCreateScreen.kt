package co.fallsoft.vipi.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.ui.ScreenSpot
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale
import java.util.UUID
import kotlinx.coroutines.launch

internal fun canCreateGroup(busy: Boolean, name: String): Boolean =
    !busy && runCatching { GroupSelection.name(name) }.isSuccess

@Composable
internal fun GroupCreateScreen(
    session: GroupsSession,
    people: List<ChatProfile>,
    onBack: () -> Unit,
    onCreated: (UUID) -> Unit,
) {
    var name by remember(session) { mutableStateOf("") }
    var nameEdited by remember(session) { mutableStateOf(false) }
    var selected by remember(session) { mutableStateOf(emptySet<UUID>()) }
    var selectedEdited by remember(session) { mutableStateOf(false) }
    var loadedDraftPeople by remember(session) { mutableStateOf<Set<UUID>?>(null) }
    var draftPeopleApplied by remember(session) { mutableStateOf(false) }
    var saved by remember(session) { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var editingName by remember { mutableStateOf(false) }
    var created by remember(session) { mutableStateOf<UUID?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        val loaded =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                session.store.creationDraft() to session.pendingCreateTitle()
            }
        val draft = loaded.first
        val pendingTitle = loaded.second
        if (!nameEdited && name.isEmpty()) name = pendingTitle ?: draft?.title.orEmpty()
        loadedDraftPeople = draft?.people
        if (created == null) created = draft?.createdGroup
    }
    LaunchedEffect(session, loadedDraftPeople, people) {
        val draftPeople = loadedDraftPeople ?: return@LaunchedEffect
        if (!selectedEdited && !draftPeopleApplied && people.isNotEmpty()) {
            selected = draftPeople.intersect(people.map { it.id }.toSet())
            draftPeopleApplied = true
        }
    }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val activeError = error ?: session.notice
    var lastError by remember { mutableStateOf(activeError) }
    if (activeError != null) lastError = activeError
    LaunchedEffect(session.notice) {
        if (session.notice != null) VipiHaptics.actionReject(view)
    }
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
                            nameEdited = true
                            saved = false
                        },
                        label = { Text(stringResource(R.string.group_field_name)) },
                        placeholder = { Text(stringResource(R.string.group_field_example)) },
                        enabled = created == null && !session.busy,
                        modifier =
                            Modifier.fillMaxWidth().onFocusChanged { editingName = it.isFocused },
                    )
                }
                val maxMembers = GroupsUpgrade.maximumPeopleFor(session.serverProtocolVersion)
                item {
                    Text(
                        stringResource(R.string.group_field_limit_dynamic, maxMembers),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                item {
                    co.fallsoft.vipi.ui.VipiBrandText(
                        stringResource(R.string.group_field_privacy),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    Text(
                        stringResource(
                            R.string.group_field_selected_dynamic,
                            selected.size + 1,
                            maxMembers,
                        ),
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
                        selectedEdited = true
                        error = null
                        saved = false
                    },
                    { error = it },
                    maxMembers = maxMembers,
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                AnimatedVisibility(
                    visible = activeError != null,
                    enter = VipiMotion.bannerEnter(motionEnabled),
                    exit = VipiMotion.bannerExit(motionEnabled),
                ) {
                    (activeError ?: lastError)?.let { errorText ->
                        Text(
                            errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                if (!session.remoteAvailable) {
                    Text(
                        stringResource(
                            if (saved) R.string.group_draft_saved else R.string.group_draft_offline
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    val draftEnabled = !saved && (name.isNotBlank() || selected.isNotEmpty())
                    val draftInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            session.store.saveCreationDraft(
                                GroupCreationDraft(name, selected, created)
                            )
                            saved = true
                        },
                        enabled = draftEnabled,
                        interactionSource = draftInteraction,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .vipiPressScale(
                                    draftInteraction,
                                    enabled = draftEnabled,
                                    motionEnabled = motionEnabled,
                                ),
                    ) {
                        Text(stringResource(R.string.group_draft_save))
                    }
                } else {
                    val createEnabled = canCreateGroup(busy = session.busy, name = name)
                    val createInteraction = remember { MutableInteractionSource() }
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
                        enabled = createEnabled,
                        interactionSource = createInteraction,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .vipiPressScale(
                                    createInteraction,
                                    enabled = createEnabled,
                                    motionEnabled = motionEnabled,
                                ),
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
}
