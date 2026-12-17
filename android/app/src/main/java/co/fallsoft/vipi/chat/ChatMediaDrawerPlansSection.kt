package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.ui.vipiPalette
import java.time.ZoneId

/**
 * Returns active conversation plans (`trip`, `checklist`, `availability`, `tab_split`, and
 * active/upcoming non-archived `decision` objects) from [VipiCollabStore], filtered offline by
 * [searchQuery].
 */
internal fun collectConversationPlansForDrawer(
    vault: VaultStore,
    ref: ConversationRef,
    nowMs: Long = System.currentTimeMillis(),
    searchQuery: String = "",
): List<CollabWireObject> =
    filterPlansForDrawer(VipiCollabStore.listForConversation(vault, ref), nowMs, searchQuery)

internal fun filterPlansForDrawer(
    objects: List<CollabWireObject>,
    nowMs: Long,
    searchQuery: String = "",
): List<CollabWireObject> {
    val active = objects.filter { obj ->
        when (obj.kind) {
            CollabKind.DECISION -> CollabPlansCodec.parseDecision(obj)?.isActiveAt(nowMs) == true
            else -> true
        }
    }
    if (BilingualSearchMatcher.normalize(searchQuery).isEmpty()) return active
    return active.filter { obj ->
        val searchable = buildList {
            add(obj.title)
            add(obj.kind.wire)
            when (obj.kind) {
                CollabKind.TRIP ->
                    CollabPlansCodec.parseTrip(obj)?.let { t ->
                        add(t.destination)
                        t.stops.forEach { add(it.title) }
                    }
                CollabKind.CHECKLIST ->
                    CollabPlansCodec.parseChecklist(obj)?.items?.forEach { add(it.text) }
                CollabKind.AVAILABILITY ->
                    CollabPlansCodec.parseAvailability(obj)?.let { a ->
                        add(a.note)
                        a.slots.forEach { add(it.label) }
                    }
                CollabKind.DECISION -> CollabPlansCodec.parseDecision(obj)?.let { add(it.summary) }
                CollabKind.TAB_SPLIT -> add(TabSplitCollabCodec.currency(obj))
            }
        }
        BilingualSearchMatcher.matches(searchQuery, searchable)
    }
}

private fun drawerPlanIcon(kind: CollabKind): ImageVector =
    when (kind) {
        CollabKind.TRIP -> Icons.Outlined.Luggage
        CollabKind.CHECKLIST -> Icons.Outlined.Checklist
        CollabKind.AVAILABILITY -> Icons.Outlined.EventAvailable
        CollabKind.TAB_SPLIT -> Icons.AutoMirrored.Outlined.ReceiptLong
        CollabKind.DECISION -> Icons.Outlined.CheckCircle
    }

@Composable
private fun drawerPlanKindBadge(kind: CollabKind): String =
    when (kind) {
        CollabKind.TRIP -> stringResource(R.string.plans_quick_trip)
        CollabKind.CHECKLIST -> stringResource(R.string.plans_quick_list)
        CollabKind.AVAILABILITY -> stringResource(R.string.plans_menu_availability)
        CollabKind.TAB_SPLIT -> stringResource(R.string.plans_badge_tab_split)
        CollabKind.DECISION -> stringResource(R.string.plans_badge_decision)
    }

/**
 * `"Plans"` list rendered inside [ChatMediaDrawerSheet] showing all active Trips, Checklists,
 * Availability Finders, Tab Splits, and Decisions for the conversation with 1-tap open.
 */
@Composable
internal fun DrawerPlansList(
    plans: List<CollabWireObject>,
    searchQuery: String,
    onOpenPlan: (CollabWireObject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val locale = LocalConfiguration.current.locales[0]
    val viewerZone = remember { ZoneId.systemDefault() }
    val nowMs = remember(plans) { System.currentTimeMillis() }
    val visible =
        remember(plans, searchQuery, nowMs) { filterPlansForDrawer(plans, nowMs, searchQuery) }

    if (visible.isEmpty()) {
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.EventNote,
                null,
                tint = palette.secondary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text =
                    if (searchQuery.isNotBlank())
                        stringResource(R.string.drawer_search_empty, searchQuery.trim())
                    else stringResource(R.string.plans_drawer_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                textAlign = TextAlign.Center,
            )
            if (searchQuery.isBlank()) {
                Text(
                    text = stringResource(R.string.plans_drawer_empty_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    val resources = LocalContext.current.resources
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize().testTag("drawer-plans-list"),
    ) {
        items(visible, key = { "${it.kind.wire}:${it.id}" }) { obj ->
            val summary = summarizeCollabPlan(obj, viewerZone, locale, resources) ?: return@items
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenPlan(obj) }
                        .testTag("drawer-plan-card-${obj.kind.wire}-${obj.id}"),
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        drawerPlanIcon(obj.kind),
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = drawerPlanKindBadge(obj.kind),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.action,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = summary.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = summary.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = palette.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
