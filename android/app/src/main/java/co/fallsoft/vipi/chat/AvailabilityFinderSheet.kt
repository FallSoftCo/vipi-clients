package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private data class SlotDraftRow(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val dateIso: String,
    val timeHm: String,
    val durationHours: Int = 2,
)

/**
 * Timezone-projected Availability / Date Finder sheet (`kind = "availability"`) with 2–5 candidate
 * slots, live best-slot winner highlighting, 1-tap Yes/Maybe/No chips, and 1-tap `"Lock as
 * Decision"`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AvailabilityFinderSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    selfId: UUID,
    availabilityId: String?,
    revision: Int,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onMutated: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var localBump by remember(availabilityId) { mutableIntStateOf(0) }
    val wireObj =
        remember(availabilityId, revision, localBump, ref) {
            availabilityId?.let { VipiCollabStore.get(vault, ref, it) }
        }
    val parsed = remember(wireObj) { wireObj?.let(CollabPlansCodec::parseAvailability) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (availabilityId == null || wireObj == null || parsed == null) {
            AvailabilityCreateContent(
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
            AvailabilityDetailContent(
                chat = chat,
                ref = ref,
                selfId = selfId,
                wireObj = wireObj,
                availability = parsed,
                author = author,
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

@Composable
private fun AvailabilityCreateContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onCreated: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val viewerZone = remember { ZoneId.systemDefault() }
    val locale = LocalConfiguration.current.locales[0]
    val today = remember { LocalDate.now(viewerZone) }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val drafts = remember {
        mutableStateListOf(
            SlotDraftRow(
                label = context.getString(R.string.availability_option_numbered, 1),
                dateIso = today.plusDays(1).toString(),
                timeHm = "19:00",
            ),
            SlotDraftRow(
                label = context.getString(R.string.availability_option_numbered, 2),
                dateIso = today.plusDays(2).toString(),
                timeHm = "19:00",
            ),
        )
    }
    var sending by remember { mutableStateOf(false) }

    val resolvedSlots = drafts.mapNotNull { row ->
        val startMs =
            CollabPlansFormatting.parseLocalDateTimeToEpochMs(row.dateIso, row.timeHm, viewerZone)
                ?: return@mapNotNull null
        val endMs = if (row.durationHours > 0) startMs + row.durationHours * 3_600_000L else null
        AvailabilitySlotInput(
            id = row.id,
            startMs = startMs,
            endMs = endMs,
            label = row.label.trim().ifBlank { "Option" },
        )
    }
    val canSubmit = !sending && drafts.size in 2..5 && resolvedSlots.size == drafts.size

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("availability-create-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.availability_sheet_create_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            stringResource(R.string.availability_tz_caption, viewerZone.id),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(120) },
            label = { Text(stringResource(R.string.availability_title_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("availability-title-input"),
        )
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(240) },
            label = { Text(stringResource(R.string.availability_note_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        drafts.forEachIndexed { idx, row ->
            val previewMs =
                CollabPlansFormatting.parseLocalDateTimeToEpochMs(
                    row.dateIso,
                    row.timeHm,
                    viewerZone,
                )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = row.label,
                            onValueChange = { drafts[idx] = row.copy(label = it.take(80)) },
                            label = { Text(stringResource(R.string.availability_slot_label_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (drafts.size > 2) {
                            IconButton(onClick = { drafts.removeAt(idx) }) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription =
                                        stringResource(R.string.availability_remove_option_desc),
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = row.dateIso,
                            onValueChange = { drafts[idx] = row.copy(dateIso = it.take(10)) },
                            label = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            isError = CollabPlansFormatting.normalizeIsoDate(row.dateIso) == null,
                            modifier = Modifier.weight(1.2f),
                        )
                        OutlinedTextField(
                            value = row.timeHm,
                            onValueChange = { drafts[idx] = row.copy(timeHm = it.take(5)) },
                            label = { Text("HH:MM") },
                            singleLine = true,
                            isError = CollabPlansFormatting.normalizeStopTime(row.timeHm) == null,
                            modifier = Modifier.weight(0.8f),
                        )
                    }
                    if (previewMs != null) {
                        val endMs =
                            if (row.durationHours > 0) previewMs + row.durationHours * 3_600_000L
                            else null
                        Text(
                            CollabPlansCodec.formatProjectedSlotTime(
                                previewMs,
                                endMs,
                                viewerZone,
                                locale,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        if (drafts.size < 5) {
            OutlinedButton(
                onClick = {
                    val nextDay = today.plusDays((drafts.size + 1).toLong())
                    drafts.add(
                        SlotDraftRow(
                            label =
                                context.getString(
                                    R.string.availability_option_numbered,
                                    drafts.size + 1,
                                ),
                            dateIso = nextDay.toString(),
                            timeHm = "19:00",
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("availability-add-slot-button"),
            ) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.availability_add_slot))
            }
        }
        Button(
            enabled = canSubmit,
            onClick = {
                sending = true
                scope.launch {
                    val obj =
                        CollabPlansCodec.createAvailability(
                            availabilityId = UUID.randomUUID().toString(),
                            title = title,
                            note = note.takeIf { it.isNotBlank() },
                            slots = resolvedSlots,
                            actorId = selfId.toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    val fallback =
                        CollabPlansFormatting.availabilityPlainTextFallback(
                            obj.title,
                            resolvedSlots.size,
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
            modifier = Modifier.fillMaxWidth().testTag("availability-create-submit"),
        ) {
            Text(stringResource(R.string.availability_send_action))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AvailabilityDetailContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    wireObj: CollabWireObject,
    availability: AvailabilityPlanState,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    val viewerZone = remember { ZoneId.systemDefault() }
    val locale = LocalConfiguration.current.locales[0]
    val selfNorm = selfId.toString().lowercase()
    val isLocked = availability.lockedSlotId != null

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("availability-detail-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            availability.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        availability.note?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.availability_tz_caption, viewerZone.id),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        availability.slots.forEach { slot ->
            val currentRsvp =
                when {
                    selfNorm in slot.yesActors -> AvailabilityRsvp.YES
                    selfNorm in slot.maybeActors -> AvailabilityRsvp.MAYBE
                    selfNorm in slot.noActors -> AvailabilityRsvp.NO
                    else -> null
                }
            val borderColor =
                when {
                    slot.isLocked -> MaterialTheme.colorScheme.primary
                    slot.isWinner -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color =
                    if (slot.isLocked || slot.isWinner)
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                border =
                    BorderStroke(if (slot.isLocked || slot.isWinner) 1.5.dp else 1.dp, borderColor),
                modifier = Modifier.fillMaxWidth().testTag("availability-slot-${slot.id}"),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                slot.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                CollabPlansCodec.formatProjectedSlotTime(
                                    slot.startMs,
                                    slot.endMs,
                                    viewerZone,
                                    locale,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (slot.isLocked) {
                            Icon(
                                Icons.Outlined.Lock,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                stringResource(R.string.availability_locked_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else if (slot.isWinner) {
                            Icon(
                                Icons.Outlined.StarOutline,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                stringResource(R.string.availability_best_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                                AvailabilityRsvp.YES to R.string.availability_yes,
                                AvailabilityRsvp.MAYBE to R.string.availability_maybe,
                                AvailabilityRsvp.NO to R.string.availability_no,
                            )
                            .forEach { (rsvp, labelRes) ->
                                FilterChip(
                                    selected = currentRsvp == rsvp,
                                    enabled = !isLocked,
                                    onClick = {
                                        scope.launch {
                                            val patch =
                                                CollabPlansCodec.buildAvailabilityRsvpPatch(
                                                    existing = wireObj,
                                                    slotId = slot.id,
                                                    rsvp = rsvp,
                                                    actorId = selfId.toString(),
                                                    nowMs = System.currentTimeMillis(),
                                                )
                                            if (
                                                CollabPlanDispatcher.sendCollab(
                                                    chat,
                                                    ref,
                                                    patch,
                                                    "RSVP ${rsvp.wire}: ${slot.label} (${availability.title})",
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
                                    label = { Text(stringResource(labelRes)) },
                                    modifier =
                                        Modifier.testTag(
                                            "availability-rsvp-${slot.id}-${rsvp.wire}"
                                        ),
                                )
                            }
                    }

                    val yesNames =
                        slot.yesActors.mapNotNull {
                            runCatching { UUID.fromString(it) }.getOrNull()?.let(author)
                        }
                    val tally =
                        "${slot.yesActors.size} Yes · ${slot.maybeActors.size} Maybe · ${slot.noActors.size} No" +
                            if (yesNames.isNotEmpty()) " (${yesNames.joinToString(", ")})" else ""
                    Text(
                        tally,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (!isLocked) {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    val nowMs = System.currentTimeMillis()
                                    val lockPatch =
                                        CollabPlansCodec.buildLockAvailabilitySlotPatch(
                                            existing = wireObj,
                                            slotId = slot.id,
                                            actorId = selfId.toString(),
                                            nowMs = nowMs,
                                        )
                                    val summary =
                                        if (
                                            slot.label.equals(availability.title, ignoreCase = true)
                                        ) {
                                            availability.title
                                        } else {
                                            "${availability.title} · ${slot.label}"
                                        }
                                    val decisionObj =
                                        CollabPlansCodec.createDecision(
                                            decisionId = UUID.randomUUID().toString(),
                                            summary = summary,
                                            eventDateMs = slot.startMs,
                                            sourceMsgId = null,
                                            actorId = selfId.toString(),
                                            nowMs = nowMs + 1L,
                                        )
                                    val locked =
                                        CollabPlanDispatcher.sendCollab(
                                            chat,
                                            ref,
                                            lockPatch,
                                            "Locked ${slot.label} (${availability.title})",
                                            silent = true,
                                            groupsSession = groupsSession,
                                            group = group,
                                            onError = onError,
                                        )
                                    if (locked) {
                                        CollabPlanDispatcher.sendCollab(
                                            chat,
                                            ref,
                                            decisionObj,
                                            CollabPlansFormatting.decisionPlainTextFallback(
                                                summary,
                                                slot.startMs,
                                                viewerZone,
                                            ),
                                            silent = false,
                                            groupsSession = groupsSession,
                                            group = group,
                                            onError = onError,
                                        )
                                        onChanged()
                                    }
                                }
                            },
                            modifier = Modifier.testTag("availability-lock-${slot.id}"),
                        ) {
                            Icon(Icons.Outlined.EventAvailable, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.availability_lock_action))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
