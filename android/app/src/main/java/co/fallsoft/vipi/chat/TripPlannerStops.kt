package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.translateLinkTitleIfReady
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun TripStopRow(
    stop: TripStop,
    showDayBadge: Boolean,
    upvotedBySelf: Boolean,
    translateEnabled: Boolean,
    translation: ConversationTranslation?,
    onOpenUrl: (String) -> Unit,
    onToggleVote: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var translatedTitle by
        remember(stop.id, stop.title, translateEnabled) { mutableStateOf<String?>(null) }
    var translatedNotes by
        remember(stop.id, stop.notes, translateEnabled) { mutableStateOf<String?>(null) }
    LaunchedEffect(
        stop.title,
        stop.notes,
        translateEnabled,
        translation,
        translation?.modelRevision,
    ) {
        if (!translateEnabled || translation == null) {
            translatedTitle = null
            translatedNotes = null
        } else {
            translatedTitle = translation.translateLinkTitleIfReady(stop.title)
            translatedNotes = stop.notes?.let { translation.translateLinkTitleIfReady(it) }
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("trip-stop-row-${stop.id}"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    tripCategoryIcon(stop.category),
                    contentDescription = tripCategoryLabel(stop.category),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        translatedTitle ?: stop.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val meta =
                        listOfNotNull(
                                if (showDayBadge) stringResource(R.string.trip_day_label, stop.day)
                                else null,
                                stop.time,
                                tripCategoryLabel(stop.category),
                            )
                            .joinToString(" · ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.trip_stop_edit_desc),
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.trip_stop_delete_desc),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            val displayNotes = translatedNotes ?: stop.notes
            if (!displayNotes.isNullOrBlank()) {
                Text(
                    displayNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = upvotedBySelf,
                    onClick = onToggleVote,
                    leadingIcon = { Icon(Icons.Outlined.ThumbUp, null, Modifier.size(15.dp)) },
                    label = {
                        Text(
                            if (stop.upvotes > 0) "${stop.upvotes}"
                            else stringResource(R.string.trip_stop_upvote)
                        )
                    },
                    modifier = Modifier.testTag("trip-stop-vote-${stop.id}"),
                )
                stop.url?.let { validUrl ->
                    AssistChip(
                        onClick = { onOpenUrl(validUrl) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(15.dp))
                        },
                        label = {
                            Text(
                                stringResource(R.string.trip_open_link_action),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripStopEditorDialog(
    dayCount: Int,
    initial: TripStopDraft,
    isEdit: Boolean,
    onSave: (TripStopDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    var day by remember { mutableIntStateOf(initial.day.coerceAtLeast(1)) }
    var category by remember { mutableStateOf(initial.category) }
    var title by remember { mutableStateOf(initial.title) }
    var time by remember { mutableStateOf(initial.time.orEmpty()) }
    var url by remember { mutableStateOf(initial.url.orEmpty()) }
    var notes by remember { mutableStateOf(initial.notes.orEmpty()) }

    val urlInvalid = url.isNotBlank() && CollabPlansCodec.validateStopUrl(url) == null
    val timeInvalid = time.isNotBlank() && CollabPlansFormatting.normalizeStopTime(time) == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isEdit) R.string.trip_save_stop_action else R.string.trip_add_stop_action
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (d in 1..dayCount.coerceIn(1, 30)) {
                        FilterChip(
                            selected = day == d,
                            onClick = { day = d },
                            label = { Text(stringResource(R.string.trip_day_label, d)) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TripStopCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(tripCategoryLabel(cat)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(160) },
                    label = { Text(stringResource(R.string.trip_stop_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(5) },
                    label = { Text(stringResource(R.string.trip_stop_time_hint)) },
                    singleLine = true,
                    isError = timeInvalid,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.take(512) },
                    label = { Text(stringResource(R.string.trip_stop_url_hint)) },
                    singleLine = true,
                    isError = urlInvalid,
                    supportingText =
                        if (urlInvalid) {
                            { Text(stringResource(R.string.trip_stop_url_invalid)) }
                        } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = { Text(stringResource(R.string.trip_stop_notes_hint)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && !urlInvalid && !timeInvalid,
                onClick = {
                    onSave(
                        TripStopDraft(
                            day = day,
                            category = category,
                            title = title.trim(),
                            time = time.trim().ifEmpty { null },
                            url = url.trim().ifEmpty { null },
                            notes = notes.trim().ifEmpty { null },
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.trip_save_stop_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}

/** Quick confirm/day-picker modal triggered by the 1-tap `"+ Add to Trip"` Places-link pill. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddPlaceToTripSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    selfId: UUID,
    draft: TripStopDraft,
    revision: Int,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onAdded: (String) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeTrips =
        remember(revision, ref) {
            VipiCollabStore.listForConversation(vault, ref, CollabKind.TRIP).mapNotNull { obj ->
                CollabPlansCodec.parseTrip(obj)?.let { obj to it }
            }
        }
    if (activeTrips.isEmpty()) {
        onDismiss()
        return
    }
    var selectedTripIdx by remember { mutableIntStateOf(0) }
    val (tripObj, tripState) = activeTrips[selectedTripIdx.coerceIn(activeTrips.indices)]
    var day by remember(tripObj.id) { mutableIntStateOf(1) }
    var title by remember(draft) { mutableStateOf(draft.title) }
    var category by remember(draft) { mutableStateOf(draft.category) }
    var time by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding()
                    .imePadding()
                    .testTag("quick-add-to-trip-sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.trip_quick_add_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (activeTrips.size > 1) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    activeTrips.forEachIndexed { idx, (_, parsedTrip) ->
                        FilterChip(
                            selected = selectedTripIdx == idx,
                            onClick = { selectedTripIdx = idx },
                            label = { Text(parsedTrip.title) },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(160) },
                label = { Text(stringResource(R.string.trip_stop_title_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in 1..tripState.dayCount.coerceIn(1, 30)) {
                    FilterChip(
                        selected = day == d,
                        onClick = { day = d },
                        label = { Text(stringResource(R.string.trip_day_label, d)) },
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TripStopCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(tripCategoryLabel(cat)) },
                    )
                }
            }
            OutlinedTextField(
                value = time,
                onValueChange = { time = it.take(5) },
                label = { Text(stringResource(R.string.trip_stop_time_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = !sending && title.isNotBlank(),
                onClick = {
                    sending = true
                    scope.launch {
                        val nextDraft =
                            TripStopDraft(
                                day = day,
                                category = category,
                                title = title.trim(),
                                time = time.trim().ifEmpty { null },
                                url = draft.url,
                            )
                        val patch =
                            CollabPlansCodec.buildUpsertTripStopPatch(
                                existing = tripObj,
                                stopId = UUID.randomUUID().toString(),
                                draft = nextDraft,
                                actorId = selfId.toString(),
                                nowMs = System.currentTimeMillis(),
                            )
                        val ok =
                            CollabPlanDispatcher.sendCollab(
                                chat = chat,
                                ref = ref,
                                obj = patch,
                                fallbackText =
                                    "Added ${nextDraft.title} to ${tripState.title} (Day $day)",
                                silent = true,
                                groupsSession = groupsSession,
                                group = group,
                                onError = onError,
                            )
                        sending = false
                        if (ok) onAdded(tripObj.id)
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("quick-add-to-trip-confirm"),
            ) {
                Text(stringResource(R.string.trip_add_stop_action))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
