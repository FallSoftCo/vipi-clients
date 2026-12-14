package co.fallsoft.vipi.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.LocalActivity
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.immersion.LocalImmersionBrowserOpener
import co.fallsoft.vipi.immersion.openInExternalBrowser
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun tripCategoryIcon(category: TripStopCategory): ImageVector =
    when (category) {
        TripStopCategory.TRANSIT -> Icons.Outlined.FlightTakeoff
        TripStopCategory.STAY -> Icons.Outlined.Hotel
        TripStopCategory.FOOD -> Icons.Outlined.Restaurant
        TripStopCategory.ACTIVITY -> Icons.Outlined.LocalActivity
        TripStopCategory.PIN -> Icons.Outlined.Place
    }

internal fun tripCategoryLabel(category: TripStopCategory): String =
    when (category) {
        TripStopCategory.TRANSIT -> "Transit"
        TripStopCategory.STAY -> "Stay"
        TripStopCategory.FOOD -> "Food"
        TripStopCategory.ACTIVITY -> "Activity"
        TripStopCategory.PIN -> "Pin"
    }

/**
 * Interactive Trip / Itinerary Planner sheet (`kind = "trip"`) supporting creation, day-by-day
 * browsing, chronological stops, 1-tap validated Maps/Link open, upvotes, add/edit/delete, and
 * optional on-device Immersion translation of foreign stop titles/notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripPlannerSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    selfId: UUID,
    tripId: String?,
    revision: Int,
    translation: ConversationTranslation?,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onMutated: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var localBump by remember(tripId) { mutableIntStateOf(0) }
    val wireObj =
        remember(tripId, revision, localBump, ref) {
            tripId?.let { VipiCollabStore.get(vault, ref, it) }
        }
    val parsed = remember(wireObj) { wireObj?.let(CollabPlansCodec::parseTrip) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (tripId == null || wireObj == null || parsed == null) {
            TripCreateContent(
                chat = chat,
                ref = ref,
                selfId = selfId,
                scope = scope,
                groupsSession = groupsSession,
                group = group,
                onCreated = {
                    onMutated()
                    onDismiss()
                },
                onError = onError,
            )
        } else {
            TripDetailContent(
                chat = chat,
                ref = ref,
                selfId = selfId,
                wireObj = wireObj,
                trip = parsed,
                translation = translation,
                scope = scope,
                groupsSession = groupsSession,
                group = group,
                onChanged = {
                    localBump++
                    onMutated()
                },
                onError = onError,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripCreateContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onCreated: () -> Unit,
    onError: (String) -> Unit,
) {
    val today = remember { LocalDate.now() }
    var title by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(today.plusDays(7).toString()) }
    var endDate by remember { mutableStateOf(today.plusDays(9).toString()) }
    var tz by remember { mutableStateOf(ZoneId.systemDefault().id) }
    var sending by remember { mutableStateOf(false) }

    val startValid = CollabPlansFormatting.normalizeIsoDate(startDate) != null
    val endValid =
        CollabPlansFormatting.normalizeIsoDate(endDate)?.let { e ->
            val s = CollabPlansFormatting.normalizeIsoDate(startDate)
            s != null && e >= s
        } == true

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("trip-create-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.trip_sheet_create_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(120) },
            label = { Text(stringResource(R.string.trip_title_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("trip-title-input"),
        )
        OutlinedTextField(
            value = destination,
            onValueChange = { destination = it.take(120) },
            label = { Text(stringResource(R.string.trip_destination_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("trip-destination-input"),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = startDate,
                onValueChange = { startDate = it.take(10) },
                label = { Text(stringResource(R.string.trip_start_date_hint)) },
                singleLine = true,
                isError = !startValid,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = endDate,
                onValueChange = { endDate = it.take(10) },
                label = { Text(stringResource(R.string.trip_end_date_hint)) },
                singleLine = true,
                isError = !endValid,
                modifier = Modifier.weight(1f),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2L to "3 days", 4L to "5 days", 6L to "1 week").forEach { (plusDays, label) ->
                AssistChip(
                    onClick = {
                        val base =
                            CollabPlansFormatting.normalizeIsoDate(startDate)?.let(LocalDate::parse)
                                ?: today
                        endDate = base.plusDays(plusDays).toString()
                    },
                    label = { Text(label) },
                )
            }
        }
        OutlinedTextField(
            value = tz,
            onValueChange = { tz = it.take(64) },
            label = { Text(stringResource(R.string.trip_tz_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                sending = true
                scope.launch {
                    val normStart =
                        CollabPlansFormatting.normalizeIsoDate(startDate) ?: today.toString()
                    val normEnd = CollabPlansFormatting.normalizeIsoDate(endDate) ?: normStart
                    val obj =
                        CollabPlansCodec.createTrip(
                            tripId = UUID.randomUUID().toString(),
                            title = title.ifBlank { destination },
                            destination = destination,
                            startDate = normStart,
                            endDate = normEnd,
                            tz = tz.takeIf { it.isNotBlank() },
                            actorId = selfId.toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    val fallback =
                        CollabPlansFormatting.tripPlainTextFallback(
                            obj.title,
                            destination,
                            normStart,
                            normEnd,
                        )
                    val ok =
                        CollabPlanDispatcher.sendCollab(
                            chat = chat,
                            ref = ref,
                            obj = obj,
                            fallbackText = fallback,
                            silent = false,
                            groupsSession = groupsSession,
                            group = group,
                            onError = onError,
                        )
                    sending = false
                    if (ok) onCreated()
                }
            },
            enabled =
                !sending &&
                    (title.isNotBlank() || destination.isNotBlank()) &&
                    startValid &&
                    endValid,
            modifier = Modifier.fillMaxWidth().testTag("trip-create-submit"),
        ) {
            Text(stringResource(R.string.trip_create_action))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TripDetailContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    wireObj: CollabWireObject,
    trip: TripPlanState,
    translation: ConversationTranslation?,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val openInImmersion = LocalImmersionBrowserOpener.current
    var selectedDay by remember(trip.id) { mutableIntStateOf(0) }
    var translateEnabled by remember(trip.id) { mutableStateOf(false) }
    var editingStop by remember(trip.id) { mutableStateOf<Pair<String?, TripStopDraft>?>(null) }

    val visibleStops =
        remember(trip.stops, selectedDay) {
            if (selectedDay == 0) trip.stops else trip.stopsForDay(selectedDay)
        }
    val selfNorm = selfId.toString().lowercase()

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("trip-detail-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    trip.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val subtitle =
                    listOfNotNull(
                            trip.destination.takeIf { it.isNotBlank() },
                            if (trip.startDate.isNotBlank()) "${trip.startDate} – ${trip.endDate}"
                            else null,
                            trip.tz,
                        )
                        .joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (translation != null) {
                FilterChip(
                    selected = translateEnabled,
                    onClick = { translateEnabled = !translateEnabled },
                    leadingIcon = { Icon(Icons.Outlined.Translate, null, Modifier.size(16.dp)) },
                    label = {
                        Text(
                            stringResource(
                                if (translateEnabled) R.string.trip_original_stops_action
                                else R.string.trip_translate_stops_action
                            )
                        )
                    },
                    modifier = Modifier.testTag("trip-translate-toggle"),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedDay == 0,
                onClick = { selectedDay = 0 },
                label = { Text(stringResource(R.string.trip_day_all)) },
            )
            for (day in 1..trip.dayCount) {
                FilterChip(
                    selected = selectedDay == day,
                    onClick = { selectedDay = day },
                    label = { Text(stringResource(R.string.trip_day_label, day)) },
                    modifier = Modifier.testTag("trip-day-tab-$day"),
                )
            }
        }

        if (visibleStops.isEmpty()) {
            Text(
                stringResource(R.string.trip_empty_day),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        } else {
            visibleStops.forEach { stop ->
                TripStopRow(
                    stop = stop,
                    showDayBadge = selectedDay == 0,
                    upvotedBySelf = selfNorm in stop.upvotedBy,
                    translateEnabled = translateEnabled,
                    translation = translation,
                    onOpenUrl = { url ->
                        if (!ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url)) return@TripStopRow
                        val bucket = SmartLinkClassifier.classify(url)?.bucket
                        if (bucket == DrawerBucket.ARTICLES && openInImmersion != null) {
                            openInImmersion(url)
                        } else {
                            openInExternalBrowser(context, url)
                        }
                    },
                    onToggleVote = {
                        scope.launch {
                            val patch =
                                CollabPlansCodec.buildToggleTripVotePatch(
                                    existing = wireObj,
                                    stopId = stop.id,
                                    actorId = selfId.toString(),
                                    nowMs = System.currentTimeMillis(),
                                )
                            if (
                                CollabPlanDispatcher.sendCollab(
                                    chat,
                                    ref,
                                    patch,
                                    "Voted on ${stop.title} (${trip.title})",
                                    silent = true,
                                    groupsSession = groupsSession,
                                    group = group,
                                    onError = onError,
                                )
                            ) {
                                onChanged()
                            }
                        }
                    },
                    onEdit = {
                        editingStop =
                            stop.id to
                                TripStopDraft(
                                    day = stop.day,
                                    category = stop.category,
                                    title = stop.title,
                                    time = stop.time,
                                    url = stop.url,
                                    notes = stop.notes,
                                )
                    },
                    onDelete = {
                        scope.launch {
                            val patch =
                                CollabPlansCodec.buildDeleteTripStopPatch(
                                    existing = wireObj,
                                    stopId = stop.id,
                                    actorId = selfId.toString(),
                                    nowMs = System.currentTimeMillis(),
                                )
                            if (
                                CollabPlanDispatcher.sendCollab(
                                    chat,
                                    ref,
                                    patch,
                                    "Removed ${stop.title} from ${trip.title}",
                                    silent = true,
                                    groupsSession = groupsSession,
                                    group = group,
                                    onError = onError,
                                )
                            ) {
                                onChanged()
                            }
                        }
                    },
                )
            }
        }

        OutlinedButton(
            onClick = {
                editingStop =
                    null to TripStopDraft(day = if (selectedDay > 0) selectedDay else 1, title = "")
            },
            modifier = Modifier.fillMaxWidth().testTag("trip-add-stop-button"),
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(stringResource(R.string.trip_add_stop_action))
        }
        Spacer(Modifier.height(8.dp))
    }

    editingStop?.let { (stopId, initialDraft) ->
        TripStopEditorDialog(
            dayCount = maxOf(trip.dayCount, initialDraft.day) + 1,
            initial = initialDraft,
            isEdit = stopId != null,
            onSave = { savedDraft ->
                editingStop = null
                scope.launch {
                    val patch =
                        CollabPlansCodec.buildUpsertTripStopPatch(
                            existing = wireObj,
                            stopId = stopId ?: UUID.randomUUID().toString(),
                            draft = savedDraft,
                            actorId = selfId.toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    val verb = if (stopId == null) "Added" else "Updated"
                    if (
                        CollabPlanDispatcher.sendCollab(
                            chat,
                            ref,
                            patch,
                            "$verb ${savedDraft.title} (Day ${savedDraft.day}) · ${trip.title}",
                            silent = true,
                            groupsSession = groupsSession,
                            group = group,
                            onError = onError,
                        )
                    ) {
                        onChanged()
                    }
                }
            },
            onDismiss = { editingStop = null },
        )
    }
}
