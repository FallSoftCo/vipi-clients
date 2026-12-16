package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID

/**
 * Captures the reader's current visible message anchor before a quote/drawer/search/digest jump.
 */
internal fun currentReadingAnchorMessageId(
    list: LazyListState,
    messageIds: List<UUID>,
    followingLatest: Boolean,
): UUID? {
    if (messageIds.isEmpty()) return null
    if (followingLatest) return messageIds.lastOrNull()
    val idSet = messageIds.toHashSet()
    return list.layoutInfo.visibleItemsInfo.lastOrNull { it.key is UUID && it.key in idSet }?.key
        as? UUID
        ?: list.layoutInfo.visibleItemsInfo.firstOrNull { it.key is UUID && it.key in idSet }?.key
            as? UUID
        ?: messageIds.lastOrNull()
}

/** Calm, dismissible `"Back to reading ↓"` breadcrumb pill floating above the composer. */
@Composable
internal fun JumpBackBreadcrumbPill(
    anchor: JumpBackAnchor?,
    onJumpBack: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val palette = vipiPalette()
    AnimatedVisibility(
        visible = anchor != null,
        modifier = modifier,
        enter =
            scaleIn(VipiMotion.snappySpec(motionEnabled), initialScale = 0.88f) +
                slideInVertically(VipiMotion.snappyIntOffset(motionEnabled)) { it / 2 } +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            scaleOut(VipiMotion.exitFastSpec(motionEnabled), targetScale = 0.88f) +
                slideOutVertically(VipiMotion.exitFastIntOffset(motionEnabled)) { it / 2 } +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.surface,
            contentColor = palette.ink,
            border = BorderStroke(1.dp, palette.separator),
            shadowElevation = 3.dp,
            modifier = Modifier.heightIn(min = 44.dp).testTag("conversation-jump-back"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier =
                        Modifier.clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                            .clickable(role = Role.Button, onClick = onJumpBack)
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
                            .testTag("conversation-jump-back-action"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.jump_back_to_reading),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = palette.action,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier =
                        Modifier.padding(end = 2.dp)
                            .size(48.dp)
                            .testTag("conversation-jump-back-dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.jump_back_dismiss),
                        tint = palette.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Coordinates the dismissible `"Back to reading ↓"` breadcrumb pill with [JumpToLatestControl]
 * cleanly above the composer without overlapping on narrow or large-font viewports.
 */
@Composable
internal fun BoxScope.TimelineFloatingControlsBar(
    jumpBackAnchor: JumpBackAnchor?,
    onJumpBack: () -> Unit,
    onDismissJumpBack: () -> Unit,
    showJumpToLatest: Boolean,
    newMessagesBelow: Int,
    onJumpToLatest: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    Row(
        modifier = modifier.align(Alignment.BottomEnd).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JumpBackBreadcrumbPill(
            anchor = jumpBackAnchor,
            onJumpBack = onJumpBack,
            onDismiss = onDismissJumpBack,
            modifier = Modifier.weight(1f, fill = false),
            motionEnabled = motionEnabled,
        )
        JumpToLatestControl(
            visible = showJumpToLatest,
            newMessagesBelow = newMessagesBelow,
            onClick = onJumpToLatest,
            motionEnabled = motionEnabled,
        )
    }
}
