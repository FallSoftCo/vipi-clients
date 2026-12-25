package co.fallsoft.vipi.chat

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteSheetRow
import co.fallsoft.vipi.etiquette.EtiquetteSheetRowKind
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.HoldBurstCoalescer
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal sealed interface EtiquetteSendSelection {
    val isSilent: Boolean
    val etiquettePayload: EtiquettePayload?

    fun applyToFeatures(base: ChatFeatures): ChatFeatures =
        if (etiquettePayload == null) base else base.copy(etiquette = etiquettePayload)

    data object Standard : EtiquetteSendSelection {
        override val isSilent: Boolean = false
        override val etiquettePayload: EtiquettePayload? = null
    }

    data object SilentNow : EtiquetteSendSelection {
        override val isSilent: Boolean = true
        override val etiquettePayload: EtiquettePayload =
            EtiquettePayload(mode = EtiquetteMode.SILENT)
    }

    data class Deferred(val payload: EtiquettePayload) : EtiquetteSendSelection {
        override val isSilent: Boolean = false
        override val etiquettePayload: EtiquettePayload = payload
    }

    data class HoldBurst(
        val holdSeconds: Int = EtiquettePayload.DEFAULT_BURST_HOLD_SEC,
        val burstGroupId: String = UUID.randomUUID().toString().lowercase(Locale.ROOT),
    ) : EtiquetteSendSelection {
        override val isSilent: Boolean = false
        override val etiquettePayload: EtiquettePayload =
            EtiquettePayload(
                mode = EtiquetteMode.HOLD_BURST,
                burstGroupId = burstGroupId,
                burstHoldSec = HoldBurstCoalescer.clampHoldSeconds(holdSeconds),
            )
    }
}

internal fun etiquetteRowToSelection(row: EtiquetteSheetRow): EtiquetteSendSelection? =
    when (row.kind) {
        EtiquetteSheetRowKind.SILENT_NOW -> EtiquetteSendSelection.SilentNow
        EtiquetteSheetRowKind.PICK_A_TIME -> null
        EtiquetteSheetRowKind.NEXT_OPEN ->
            deferredSelection(EtiquetteBucket.NEXT_OPEN, row.deliverAlertAtMs, row.targetTz)
        EtiquetteSheetRowKind.MID_MORNING ->
            deferredSelection(EtiquetteBucket.MID_MORNING, row.deliverAlertAtMs, row.targetTz)
        EtiquetteSheetRowKind.LUNCH ->
            deferredSelection(EtiquetteBucket.LUNCH, row.deliverAlertAtMs, row.targetTz)
        EtiquetteSheetRowKind.AFTER_WORK ->
            deferredSelection(EtiquetteBucket.AFTER_WORK, row.deliverAlertAtMs, row.targetTz)
        EtiquetteSheetRowKind.EVENING ->
            deferredSelection(EtiquetteBucket.EVENING, row.deliverAlertAtMs, row.targetTz)
        EtiquetteSheetRowKind.TOMORROW_MORNING ->
            deferredSelection(EtiquetteBucket.TOMORROW_MORNING, row.deliverAlertAtMs, row.targetTz)
    }

private fun deferredSelection(
    bucket: EtiquetteBucket,
    deliverAlertAtMs: Long?,
    targetTz: String?,
): EtiquetteSendSelection.Deferred =
    EtiquetteSendSelection.Deferred(
        EtiquettePayload(
            mode = EtiquetteMode.DEFER,
            bucket = bucket,
            deliverAlertAtMs = deliverAlertAtMs,
            targetTz = targetTz,
        )
    )

internal fun formatEtiquetteTime(
    epochMs: Long,
    tzId: String?,
    locale: Locale,
    is24Hour: Boolean,
    nowMs: Long = System.currentTimeMillis(),
): String {
    val zone = runCatching {
        tzId?.let(ZoneId::of) ?: ZoneId.systemDefault()
    }
        .getOrDefault(ZoneId.systemDefault())
    val target = Instant.ofEpochMilli(epochMs).atZone(zone)
    val nowLocal = Instant.ofEpochMilli(nowMs).atZone(zone)
    val clockPattern = if (is24Hour) "HH:mm" else "h:mm a"
    val clock = DateTimeFormatter.ofPattern(clockPattern, locale).format(target)
    return if (target.toLocalDate() == nowLocal.toLocalDate()) {
        clock
    } else {
        val day = DateTimeFormatter.ofPattern("EEE", locale).format(target)
        "$day $clock"
    }
}

/**
 * Formats calm micro-status copy for message bubbles.
 *
 * Locked product rules:
 * - Outgoing `SILENT` -> "Quietly"
 * - Outgoing `DEFER` -> "Alert at <time>" (ZERO pull-forward action or button!)
 * - Outgoing `STANDARD` -> `null` (NEVER reveal receiver's routine hold!)
 * - Incoming `DEFER` -> "Arrived silently · alert held"
 */
internal fun etiquetteMicroStatusLabel(
    etiquette: EtiquettePayload?,
    outgoing: Boolean,
    locale: Locale,
    is24Hour: Boolean,
    resources: Resources,
): String? {
    if (etiquette == null) return null
    return if (outgoing) {
        when (etiquette.mode) {
            EtiquetteMode.SILENT -> resources.getString(R.string.etiquette_status_sent_quietly)
            EtiquetteMode.DEFER -> {
                val ts = etiquette.deliverAlertAtMs ?: return null
                val formatted = formatEtiquetteTime(ts, etiquette.targetTz, locale, is24Hour)
                resources.getString(R.string.etiquette_status_alert_at, formatted)
            }
            EtiquetteMode.HOLD_BURST -> {
                val holdSec = HoldBurstCoalescer.clampHoldSeconds(etiquette.burstHoldSec)
                resources.getString(R.string.etiquette_status_hold_burst, holdSec)
            }
            else -> null
        }
    } else {
        when (etiquette.mode) {
            EtiquetteMode.DEFER ->
                resources.getString(R.string.etiquette_status_arrived_silently_held)
            else -> null
        }
    }
}

/**
 * Send button shared by 1:1 Direct and Groups v2 composers. Preserves exact `"message-send"`
 * testTag, `Role.Button`, TalkBack custom actions, normal tap send, and long-press 5-row Etiquette
 * bottom sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EtiquetteSendButton(
    enabled: Boolean,
    armedSelection: EtiquetteSendSelection,
    rotationZ: Float,
    isGroup: Boolean,
    peerRoutineHint: PeerRoutineHint? = null,
    peerTimezoneId: String? = null,
    onSend: (EtiquetteSendSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val sendLabel = stringResource(R.string.send_message)
    val sendQuietlyLabel = stringResource(R.string.send_quietly_action)
    val deliveryOptionsLabel = stringResource(R.string.etiquette_a11y_delivery_options)
    var showSheet by remember { mutableStateOf(false) }

    val isArmed = armedSelection !is EtiquetteSendSelection.Standard
    val containerColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            isArmed -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    val contentColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            isArmed -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onPrimary
        }

    Box(modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier =
                Modifier.size(48.dp)
                    .graphicsLayer { this.rotationZ = rotationZ }
                    .clip(CircleShape)
                    .combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = if (isArmed) sendQuietlyLabel else sendLabel,
                        onLongClickLabel = deliveryOptionsLabel,
                        onClick = {
                            VipiHaptics.sendCommit(view)
                            onSend(armedSelection)
                        },
                        onLongClick = {
                            VipiHaptics.reactionPick(view)
                            showSheet = true
                        },
                    )
                    .semantics {
                        contentDescription = if (isArmed) sendQuietlyLabel else sendLabel
                        if (enabled) {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction(sendQuietlyLabel) {
                                        onSend(EtiquetteSendSelection.SilentNow)
                                        true
                                    },
                                    CustomAccessibilityAction(deliveryOptionsLabel) {
                                        showSheet = true
                                        true
                                    },
                                )
                        }
                    }
                    .testTag("message-send"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector =
                        when (armedSelection) {
                            is EtiquetteSendSelection.Deferred,
                            is EtiquetteSendSelection.HoldBurst -> Icons.Outlined.Schedule
                            is EtiquetteSendSelection.SilentNow -> Icons.Outlined.NotificationsOff
                            EtiquetteSendSelection.Standard -> Icons.Outlined.ArrowUpward
                        },
                    contentDescription = null,
                )
            }
        }
    }

    if (showSheet && enabled) {
        EtiquetteSendBottomSheet(
            isGroup = isGroup,
            peerRoutineHint = peerRoutineHint,
            peerTimezoneId = peerTimezoneId,
            onSelect = { selection ->
                showSheet = false
                VipiHaptics.sendCommit(view)
                onSend(selection)
            },
            onDismiss = { showSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EtiquetteSendBottomSheet(
    isGroup: Boolean,
    peerRoutineHint: PeerRoutineHint?,
    peerTimezoneId: String?,
    onSelect: (EtiquetteSendSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val nowMs = remember { System.currentTimeMillis() }
    val senderTz = remember { ZoneId.systemDefault().id }
    val rows =
        remember(nowMs, senderTz, isGroup, peerRoutineHint, peerTimezoneId) {
            EtiquetteSlotResolver.buildComposerSheetRows(
                nowMs = nowMs,
                senderTz = senderTz,
                peerRoutineHint = if (isGroup) null else peerRoutineHint,
                peerTimezoneId = if (isGroup) null else peerTimezoneId,
            )
        }
    var customPickerOpen by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("etiquette-send-sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.etiquette_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    stringResource(
                        if (isGroup) R.string.etiquette_sheet_subtitle_group
                        else R.string.etiquette_sheet_subtitle_direct
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = vipiPalette().secondary,
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            if (customPickerOpen) {
                EtiquetteCustomTimePicker(
                    nowMs = nowMs,
                    targetTz = rows.lastOrNull()?.targetTz ?: senderTz,
                    locale = locale,
                    is24Hour = is24Hour,
                    onBack = { customPickerOpen = false },
                    onConfirm = { pickedMs, tz ->
                        onSelect(
                            EtiquetteSendSelection.Deferred(
                                EtiquettePayload(
                                    mode = EtiquetteMode.DEFER,
                                    bucket = EtiquetteBucket.CUSTOM,
                                    deliverAlertAtMs = pickedMs,
                                    targetTz = tz,
                                )
                            )
                        )
                    },
                )
            } else {
                rows.forEach { row ->
                    EtiquetteSheetRowItem(
                        row = row,
                        nowMs = nowMs,
                        locale = locale,
                        is24Hour = is24Hour,
                        onClick = {
                            if (row.kind == EtiquetteSheetRowKind.PICK_A_TIME) {
                                customPickerOpen = true
                            } else {
                                etiquetteRowToSelection(row)?.let(onSelect)
                            }
                        },
                    )
                }
                if (isGroup) {
                    HoldBurstSheetRowItem(
                        onClick = { onSelect(EtiquetteSendSelection.HoldBurst()) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun EtiquetteSheetRowItem(
    row: EtiquetteSheetRow,
    nowMs: Long,
    locale: Locale,
    is24Hour: Boolean,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val title = stringResource(rowTitleRes(row.kind))
    val subtitle =
        when (row.kind) {
            EtiquetteSheetRowKind.SILENT_NOW ->
                stringResource(R.string.etiquette_row_silent_now_sub)
            EtiquetteSheetRowKind.PICK_A_TIME ->
                stringResource(R.string.etiquette_row_pick_a_time_sub)
            else ->
                row.deliverAlertAtMs?.let {
                    formatEtiquetteTime(it, row.targetTz, locale, is24Hour, nowMs)
                }
        }
    val icon = rowIcon(row.kind)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.5f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("etiquette-row-${row.kind.wireName.replace('_', '-')}"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (row.kind == EtiquetteSheetRowKind.PICK_A_TIME) {
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EtiquetteCustomTimePicker(
    nowMs: Long,
    targetTz: String,
    locale: Locale,
    is24Hour: Boolean,
    onBack: () -> Unit,
    onConfirm: (Long, String) -> Unit,
) {
    val minMs = nowMs + EtiquettePayload.MIN_CUSTOM_LEAD_MS
    val maxMs = nowMs + EtiquettePayload.MAX_DEFER_HORIZON_MS
    var selectedOffsetMinutes by remember { mutableLongStateOf(30L) }
    val candidateMs = nowMs + selectedOffsetMinutes * 60_000L
    val validation = EtiquetteSlotResolver.validateCustomPickTime(nowMs, candidateMs)
    val presets =
        listOf(
            15L to "+15m",
            30L to "+30m",
            60L to "+1h",
            120L to "+2h",
            240L to "+4h",
            480L to "+8h",
            1440L to "+24h",
        )
    val formattedCandidate = formatEtiquetteTime(candidateMs, targetTz, locale, is24Hour, nowMs)

    Column(
        modifier = Modifier.fillMaxWidth().testTag("etiquette-custom-picker"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.etiquette_custom_picker_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presets.forEach { (mins, label) ->
                FilterChip(
                    selected = selectedOffsetMinutes == mins,
                    onClick = { selectedOffsetMinutes = mins },
                    label = { Text(label) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = {
                    selectedOffsetMinutes = (selectedOffsetMinutes - 5L).coerceAtLeast(1L)
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("-5m")
            }
            OutlinedButton(
                onClick = {
                    selectedOffsetMinutes =
                        (selectedOffsetMinutes + 5L).coerceAtMost((maxMs - nowMs) / 60_000L)
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("+5m")
            }
            OutlinedButton(
                onClick = {
                    selectedOffsetMinutes =
                        (selectedOffsetMinutes + 60L).coerceAtMost((maxMs - nowMs) / 60_000L)
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("+1h")
            }
        }
        if (!validation.isValid) {
            val errorRes =
                if (validation.errorCode == "exceeds_max_horizon") {
                    R.string.etiquette_custom_picker_error_too_far
                } else {
                    R.string.etiquette_custom_picker_error_too_soon
                }
            Text(
                text = stringResource(errorRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("etiquette-custom-picker-error"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.etiquette_custom_picker_back))
            }
            Spacer(Modifier.weight(1f))
            Button(
                enabled = validation.isValid && candidateMs in minMs..maxMs,
                onClick = { validation.clampedMs?.let { onConfirm(it, targetTz) } },
                modifier = Modifier.testTag("etiquette-custom-picker-confirm"),
            ) {
                Text(stringResource(R.string.etiquette_custom_picker_confirm, formattedCandidate))
            }
        }
    }
}

@Composable
private fun HoldBurstSheetRowItem(onClick: () -> Unit) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.5f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("etiquette-row-hold-burst"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Outlined.Schedule,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.etiquette_row_hold_burst),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.etiquette_row_hold_burst_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun rowTitleRes(kind: EtiquetteSheetRowKind): Int =
    when (kind) {
        EtiquetteSheetRowKind.SILENT_NOW -> R.string.etiquette_row_silent_now
        EtiquetteSheetRowKind.NEXT_OPEN -> R.string.etiquette_row_next_open
        EtiquetteSheetRowKind.MID_MORNING -> R.string.etiquette_row_mid_morning
        EtiquetteSheetRowKind.LUNCH -> R.string.etiquette_row_lunch
        EtiquetteSheetRowKind.AFTER_WORK -> R.string.etiquette_row_after_work
        EtiquetteSheetRowKind.EVENING -> R.string.etiquette_row_evening
        EtiquetteSheetRowKind.TOMORROW_MORNING -> R.string.etiquette_row_tomorrow_morning
        EtiquetteSheetRowKind.PICK_A_TIME -> R.string.etiquette_row_pick_a_time
    }

private fun rowIcon(kind: EtiquetteSheetRowKind): ImageVector =
    when (kind) {
        EtiquetteSheetRowKind.SILENT_NOW -> Icons.Outlined.NotificationsOff
        EtiquetteSheetRowKind.NEXT_OPEN,
        EtiquetteSheetRowKind.TOMORROW_MORNING -> Icons.Outlined.WbSunny
        EtiquetteSheetRowKind.EVENING -> Icons.Outlined.Bedtime
        else -> Icons.Outlined.Schedule
    }
