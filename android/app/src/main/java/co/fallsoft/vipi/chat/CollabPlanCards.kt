package co.fallsoft.vipi.chat

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure vault-backed check for Places-link `"+ Add to Trip"` eligibility: returns a zero-network
 * [TripStopDraft] ONLY when the message carries a `DrawerBucket.PLACES` link AND the conversation
 * has at least one active Trip in [VipiCollabStore].
 */
internal fun findPlacesAddToTripCandidate(
    vault: VaultStore?,
    ref: ConversationRef,
    text: String,
    preview: LinkSnapshot?,
): TripStopDraft? {
    if (vault == null) return null
    val candidate =
        CollabPlansCodec.extractPlacesLinkCandidate(
            text = text,
            previewUrl = preview?.url,
            previewTitle = preview?.title,
        ) ?: return null
    val hasActiveTrip = runCatching {
        VipiCollabStore.listForConversation(vault, ref, CollabKind.TRIP).isNotEmpty()
    }
        .getOrDefault(false)
    return if (hasActiveTrip) candidate else null
}

/**
 * Subtle 1-tap `"+ Add to Trip"` pill rendered under a `Places & Plans` link card when the chat has
 * an active Trip in `VipiCollabStore` (zero recipient HTTP fetches).
 */
@Composable
internal fun PlacesLinkAddToTripPill(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    text: String,
    preview: LinkSnapshot?,
    onAddPlace: (TripStopDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    var candidate by remember(vault, ref, text, preview) { mutableStateOf<TripStopDraft?>(null) }
    LaunchedEffect(vault, ref, revision, text, preview) {
        candidate =
            if (vault == null) null
            else
                withContext(Dispatchers.IO) {
                    findPlacesAddToTripCandidate(vault, ref, text, preview)
                }
    }
    val activeCandidate = candidate ?: return

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier =
            modifier
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .clickable { onAddPlace(activeCandidate) }
                .testTag("add-to-trip-pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                Icons.Outlined.AddLocationAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.plans_add_to_trip_pill),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/**
 * Unified inline timeline renderer for Wave 6B-2 collaborative objects (`trip`, `checklist`,
 * `availability`, `decision`). Reads live merged state offline-first from [VipiCollabStore].
 */
@Composable
internal fun CollabPlanInlineCard(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    wireObj: CollabWireObject,
    onOpenPlan: (CollabWireObject) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (wireObj.kind == CollabKind.TAB_SPLIT) return
    var merged by remember(vault, ref, wireObj.id) { mutableStateOf(wireObj) }
    LaunchedEffect(vault, ref, revision, wireObj.id) {
        merged =
            if (vault == null) wireObj
            else
                withContext(Dispatchers.IO) {
                    co.fallsoft.vipi.core
                        .suspendRunCatching {
                            VipiCollabStore.get(vault, ref, wireObj.id)
                        }
                        .getOrNull() ?: wireObj
                }
    }
    val viewerZone = remember { ZoneId.systemDefault() }
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalContext.current.resources

    val summary =
        remember(merged, viewerZone, locale, resources) {
            summarizeCollabPlan(merged, viewerZone, locale, resources)
        } ?: return

    if (wireObj.op == CollabOp.PATCH) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            modifier =
                modifier
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clickable { onOpenPlan(merged) }
                    .testTag("collab-plan-patch-pill-${merged.id}"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    summary.icon,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "${summary.title} · ${summary.subtitle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .clickable { onOpenPlan(merged) }
                .testTag("collab-plan-card-${merged.kind.wire}-${merged.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                summary.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = summary.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summary.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                summary.detail?.let { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal data class CollabPlanDisplaySummary(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val detail: String? = null,
)

internal fun formatTripDateRange(startIso: String, endIso: String, locale: Locale): String? {
    val startRaw = startIso.trim()
    val endRaw = endIso.trim()
    if (startRaw.isEmpty()) return null
    val startDate = runCatching { LocalDate.parse(startRaw) }.getOrNull()
    val endDate =
        endRaw.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    if (startDate == null) {
        return if (endRaw.isNotEmpty() && endRaw != startRaw) "$startRaw – $endRaw" else startRaw
    }
    val monthDay = DateTimeFormatter.ofPattern("MMM d", locale)
    val monthDayYear = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
    return when {
        endDate == null || endDate == startDate -> startDate.format(monthDay)
        startDate.year == endDate.year ->
            "${startDate.format(monthDay)} – ${endDate.format(monthDay)}"
        else -> "${startDate.format(monthDayYear)} – ${endDate.format(monthDayYear)}"
    }
}

internal fun summarizeCollabPlan(
    obj: CollabWireObject,
    viewerZone: ZoneId,
    locale: java.util.Locale,
    resources: Resources,
): CollabPlanDisplaySummary? =
    when (obj.kind) {
        CollabKind.TRIP -> {
            val trip = CollabPlansCodec.parseTrip(obj) ?: return null
            val stopLabel =
                resources.getQuantityString(
                    R.plurals.trip_stops_count,
                    trip.stops.size,
                    trip.stops.size,
                )
            val sub =
                listOfNotNull(
                        trip.destination.takeIf { it.isNotBlank() },
                        formatTripDateRange(trip.startDate, trip.endDate, locale),
                        stopLabel,
                    )
                    .joinToString(" · ")
            val nextStop =
                trip.stops.firstOrNull()?.let {
                    resources.getString(R.string.trip_stop_day_title, it.day, it.title)
                }
            CollabPlanDisplaySummary(Icons.Outlined.Luggage, trip.title, sub, nextStop)
        }
        CollabKind.CHECKLIST -> {
            val list = CollabPlansCodec.parseChecklist(obj) ?: return null
            val preview =
                list.items.take(2).joinToString(" · ") { it.text }.takeIf { it.isNotBlank() }
            val progress =
                resources.getString(
                    R.string.checklist_progress_done,
                    list.items.count { it.done },
                    list.items.size,
                )
            CollabPlanDisplaySummary(
                Icons.Outlined.Checklist,
                list.title,
                progress,
                preview,
            )
        }
        CollabKind.AVAILABILITY -> {
            val avail = CollabPlansCodec.parseAvailability(obj) ?: return null
            val sub =
                when {
                    avail.lockedSlot != null -> {
                        val s = avail.lockedSlot!!
                        resources.getString(
                            R.string.availability_locked_summary,
                            CollabPlansCodec.formatProjectedSlotTime(
                                s.startMs,
                                s.endMs,
                                viewerZone,
                                locale,
                            ),
                        )
                    }
                    avail.bestSlot != null -> {
                        val s = avail.bestSlot!!
                        resources.getString(
                            R.string.availability_best_summary,
                            s.label,
                            s.yesActors.size,
                        )
                    }
                    else ->
                        resources.getQuantityString(
                            R.plurals.availability_time_options,
                            avail.slots.size,
                            avail.slots.size,
                        )
                }
            val detail =
                avail.slots.firstOrNull()?.let { s ->
                    CollabPlansCodec.formatProjectedSlotTime(s.startMs, s.endMs, viewerZone, locale)
                }
            CollabPlanDisplaySummary(Icons.Outlined.EventAvailable, avail.title, sub, detail)
        }
        CollabKind.DECISION -> {
            val dec = CollabPlansCodec.parseDecision(obj) ?: return null
            val eventMs = dec.eventDateMs
            val sub =
                when {
                    dec.archived -> resources.getString(R.string.decision_archived_badge)
                    eventMs != null ->
                        CollabPlansCodec.formatProjectedSlotTime(
                            eventMs,
                            null,
                            viewerZone,
                            locale,
                        )
                    else -> resources.getString(R.string.decision_pinned_fallback)
                }
            CollabPlanDisplaySummary(Icons.Outlined.CheckCircle, dec.summary, sub)
        }
        CollabKind.TAB_SPLIT -> {
            val currency = TabSplitCollabCodec.currency(obj)
            val totalMinor = TabSplitCollabCodec.totalMinor(obj)
            val (settled, totalDebtors) = TabSplitCollabCodec.settlementProgress(obj)
            CollabPlanDisplaySummary(
                Icons.Outlined.CheckCircle,
                obj.title.ifBlank { resources.getString(R.string.plans_badge_tab_split) },
                resources.getString(
                    R.string.tab_split_progress_settled,
                    PaymentDeepLinkBuilder.formatDisplayAmount(totalMinor, currency),
                    settled,
                    totalDebtors,
                ),
            )
        }
    }

/** Detail bottom sheet allowing 1-tap opening of a `tab_split` item from the `"Plans"` drawer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanTabSplitDetailSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    splitId: String,
    revision: Int,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onDismiss: () -> Unit,
) {
    var loadedObj by remember(vault, ref, splitId) { mutableStateOf<CollabWireObject?>(null) }
    var loadDone by remember(vault, ref, splitId) { mutableStateOf(false) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(vault, ref, revision, splitId) {
        val loaded = withContext(Dispatchers.IO) { VipiCollabStore.get(vault, ref, splitId) }
        loadedObj = loaded
        loadDone = true
        if (loaded == null) {
            currentOnDismiss()
        }
    }
    if (!loadDone) return
    val wireObj = loadedObj ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .navigationBarsPadding()
                    .imePadding()
        ) {
            TabSplitSummaryCard(
                chat = chat,
                ref = ref,
                wireObj = wireObj.copy(op = CollabOp.SNAPSHOT),
                author = author,
                scope = scope,
                groupsSession = groupsSession,
                group = group,
                initiallyExpanded = true,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
