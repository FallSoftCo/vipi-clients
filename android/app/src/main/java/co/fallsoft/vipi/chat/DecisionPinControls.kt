package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Calm single-line dismissible upcoming Decision strip rendered at the top of 1:1 & Group
 * conversations (`✓ Fri Dinner · Osteria @ 7:30 PM ›`). Auto-hides once `event_date_ms + 6h < now`
 * or archived.
 */
@Composable
internal fun UpcomingDecisionStrip(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    dismissedIds: Set<String>,
    enabled: Boolean = true,
    onOpenDecision: (String) -> Unit,
    onDismissDecision: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!enabled || vault == null) return
    var nowMs by remember(ref) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ref, revision) {
        nowMs = System.currentTimeMillis()
        while (true) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val decision =
        remember(vault, ref, revision, nowMs, dismissedIds) {
            val objects = runCatching {
                VipiCollabStore.listForConversation(vault, ref, CollabKind.DECISION)
            }
                .getOrDefault(emptyList())
            CollabPlansCodec.activeBannerDecision(objects, nowMs, dismissedIds)
        } ?: return

    val locale = LocalConfiguration.current.locales[0]
    val viewerZone = remember { ZoneId.systemDefault() }
    val label =
        remember(decision, viewerZone, locale) {
            CollabPlansCodec.formatDecisionStripLabel(decision, viewerZone, locale)
        }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clickable { onOpenDecision(decision.id) }
                .testTag("upcoming-decision-strip"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
            IconButton(
                onClick = { onDismissDecision(decision.id) },
                modifier = Modifier.size(48.dp).testTag("upcoming-decision-dismiss"),
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.decision_dismiss_desc),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

private enum class DecisionDateMode {
    NONE,
    TONIGHT,
    TOMORROW,
    CUSTOM,
}

/** Dialog triggered from long-press `"Pin as Decision"` prefilled with message text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PinDecisionDialog(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    target: PinDecisionTarget,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onPinned: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val viewerZone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(viewerZone) }
    var summary by remember(target) { mutableStateOf(target.prefillSummary.trim().take(160)) }
    var dateMode by remember(target) { mutableStateOf(DecisionDateMode.NONE) }
    var customDate by remember { mutableStateOf(today.plusDays(1).toString()) }
    var customTime by remember { mutableStateOf("19:30") }
    var sending by remember { mutableStateOf(false) }

    val resolvedEventMs: Long? =
        when (dateMode) {
            DecisionDateMode.NONE -> null
            DecisionDateMode.TONIGHT ->
                CollabPlansFormatting.parseLocalDateTimeToEpochMs(
                    today.toString(),
                    "19:30",
                    viewerZone,
                )
            DecisionDateMode.TOMORROW ->
                CollabPlansFormatting.parseLocalDateTimeToEpochMs(
                    today.plusDays(1).toString(),
                    "19:00",
                    viewerZone,
                )
            DecisionDateMode.CUSTOM ->
                CollabPlansFormatting.parseLocalDateTimeToEpochMs(
                    customDate,
                    customTime,
                    viewerZone,
                )
        }
    val customInvalid = dateMode == DecisionDateMode.CUSTOM && resolvedEventMs == null

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text(stringResource(R.string.decision_pin_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it.take(180) },
                    label = { Text(stringResource(R.string.decision_summary_hint)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("pin-decision-summary-input"),
                )
                Text(
                    stringResource(R.string.decision_date_optional),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                            DecisionDateMode.NONE to stringResource(R.string.decision_no_date),
                            DecisionDateMode.TONIGHT to
                                stringResource(R.string.decision_tonight_preset),
                            DecisionDateMode.TOMORROW to
                                stringResource(R.string.decision_tomorrow_preset),
                            DecisionDateMode.CUSTOM to
                                stringResource(R.string.tab_split_mode_custom),
                        )
                        .forEach { (mode, label) ->
                            FilterChip(
                                selected = dateMode == mode,
                                onClick = { dateMode = mode },
                                label = { Text(label) },
                            )
                        }
                }
                if (dateMode == DecisionDateMode.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customDate,
                            onValueChange = { customDate = it.take(10) },
                            label = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            isError = CollabPlansFormatting.normalizeIsoDate(customDate) == null,
                            modifier = Modifier.weight(1.2f),
                        )
                        OutlinedTextField(
                            value = customTime,
                            onValueChange = { customTime = it.take(5) },
                            label = { Text("HH:MM") },
                            singleLine = true,
                            isError = CollabPlansFormatting.normalizeStopTime(customTime) == null,
                            modifier = Modifier.weight(0.8f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !sending && summary.isNotBlank() && !customInvalid,
                onClick = {
                    sending = true
                    scope.launch {
                        val obj =
                            CollabPlansCodec.createDecision(
                                decisionId = UUID.randomUUID().toString(),
                                summary = summary.trim(),
                                eventDateMs = resolvedEventMs,
                                sourceMsgId = target.sourceMsgId,
                                actorId = selfId.toString(),
                                nowMs = System.currentTimeMillis(),
                            )
                        val fallback =
                            CollabPlansFormatting.decisionPlainTextFallback(
                                summary.trim(),
                                resolvedEventMs,
                                viewerZone,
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
                        if (ok) onPinned()
                    }
                },
                modifier = Modifier.testTag("pin-decision-confirm"),
            ) {
                Text(stringResource(R.string.decision_pin_action))
            }
        },
        dismissButton = {
            TextButton(enabled = !sending, onClick = onDismiss) {
                Text(stringResource(R.string.cancel_action))
            }
        },
    )
}

/** Detail sheet for viewing, jumping to source message, or archiving a pinned Decision. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DecisionDetailSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    selfId: UUID,
    decisionId: String,
    revision: Int,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onJumpToMessage: ((UUID) -> Unit)? = null,
    onMutated: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var loadedObj by remember(vault, ref, decisionId) { mutableStateOf<CollabWireObject?>(null) }
    var loadDone by remember(vault, ref, decisionId) { mutableStateOf(false) }
    LaunchedEffect(vault, ref, revision, decisionId) {
        loadedObj = withContext(Dispatchers.IO) { VipiCollabStore.get(vault, ref, decisionId) }
        loadDone = true
    }
    if (!loadDone) return
    val wireObj = loadedObj
    val decision = remember(wireObj) { wireObj?.let(CollabPlansCodec::parseDecision) }
    if (wireObj == null || decision == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val viewerZone = remember { ZoneId.systemDefault() }
    val locale = LocalConfiguration.current.locales[0]
    val sourceUuid = decision.sourceMsgId?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding()
                    .imePadding()
                    .testTag("decision-detail-sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    decision.summary,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            decision.eventDateMs?.let { eventMs ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Event,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        CollabPlansCodec.formatProjectedSlotTime(eventMs, null, viewerZone, locale),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (decision.archived) {
                Text(
                    stringResource(R.string.decision_archived_badge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sourceUuid != null && onJumpToMessage != null) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onJumpToMessage(sourceUuid)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.decision_jump_source))
                }
            }
            if (!decision.archived) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val patch =
                                CollabPlansCodec.buildArchiveDecisionPatch(
                                    existing = wireObj,
                                    archived = true,
                                    actorId = selfId.toString(),
                                    nowMs = System.currentTimeMillis(),
                                )
                            if (
                                CollabPlanDispatcher.sendCollab(
                                    chat = chat,
                                    ref = ref,
                                    obj = patch,
                                    fallbackText = "Archived decision: ${decision.summary}",
                                    silent = true,
                                    groupsSession = groupsSession,
                                    group = group,
                                    onError = onError,
                                )
                            ) {
                                onMutated()
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("decision-archive-button"),
                ) {
                    Icon(Icons.Outlined.Archive, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.decision_archive_action))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
