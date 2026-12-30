package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.walkieflow.ChatRowSwipeConfig
import co.fallsoft.vipi.walkieflow.ChatRowSwipeEngine
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.TriageActionKind
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy

/**
 * Warm live audio-level pulsing halo ring drawn around the row's circular avatar position during
 * short leading pull (`48–132dp`, Walkie PTT).
 */
@Composable
internal fun WalkieAvatarAudioPulseHalo(
    visualState: WalkieMorphingCircleVisualState,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    val baseDiameter = WalkieSwipeRowMath.AVATAR_RESTING_DIAMETER_DP.dp
    Canvas(
        modifier =
            modifier.padding(start = 16.dp).size(baseDiameter).testTag("walkie-avatar-pulse-halo")
    ) {
        val baseRadius = size.minDimension * 0.5f
        val outerRadius = baseRadius * visualState.avatarPulseScale
        drawCircle(
            color = palette.action.copy(alpha = visualState.avatarPulseAlpha * 0.35f),
            radius = outerRadius,
        )
        drawCircle(
            color = palette.action.copy(alpha = visualState.avatarPulseAlpha),
            radius = outerRadius,
            style = Stroke(width = 2.5.dp.toPx()),
        )
    }
}

/**
 * Shared full-screen overlay state letting any swiped [WalkieSwipeChatRow] present its circular
 * camera preview dead-center on screen (`Alignment.Center`), completely independent of the swiped
 * row's horizontal `translationX`, vertical list scroll position, or asymmetric screen insets.
 */
internal data class VideoCircleOverlayPayload(
    val ownerKey: String,
    val visualState: WalkieMorphingCircleVisualState,
    val countdown: ExpressCaptureCountdown,
    val swipePhase: ChatRowSwipePhase,
    val cameraPreviewContent: (@Composable () -> Unit)? = null,
)

@Stable
internal class ActiveVideoCircleOverlayState {
    var payload by mutableStateOf<VideoCircleOverlayPayload?>(null)
        private set

    fun publish(next: VideoCircleOverlayPayload) {
        payload = next
    }

    fun clearIfOwner(ownerKey: String) {
        if (payload?.ownerKey == ownerKey) {
            payload = null
        }
    }
}

internal val LocalVideoCircleOverlayHost =
    staticCompositionLocalOf<ActiveVideoCircleOverlayState?> { null }

/**
 * Full-screen dead-center overlay host mounted outside `Scaffold`, `LazyColumn`, and safe-drawing
 * horizontal padding so the swipe-to-record circular preview sits symmetrically dead-center.
 */
@Composable
internal fun BoxScope.FullScreenCenteredVideoCircleOverlayHost(
    hostState: ActiveVideoCircleOverlayState,
    palette: VipiPalette,
) {
    val active = hostState.payload ?: return
    val scrimAlpha = (active.visualState.morphFraction * 0.34f).coerceIn(0f, 0.34f)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.fillMaxSize()
                .zIndex(100f)
                .background(Color.Black.copy(alpha = scrimAlpha))
                .testTag("video-circle-fullscreen-overlay-host"),
    ) {
        CenteredWalkieVideoCirclePreviewCard(
            visualState = active.visualState,
            countdown = active.countdown,
            palette = palette,
            swipePhase = active.swipePhase,
            cameraPreviewContent = active.cameraPreviewContent,
        )
    }
}

/**
 * Zero-reflow floating morphing-circle camera viewfinder (`52dp -> 172dp`) centered dead-center
 * (`Alignment.Center`, zero horizontal offset from row drag or insets).
 *
 * When rendered standalone (no [LocalVideoCircleOverlayHost]), uses [BoxScope.matchParentSize] +
 * unbounded [wrapContentSize] centered at `Alignment.Center` so vertical chat list height never
 * shifts by a single pixel while preserving real non-zero TalkBack accessibility bounds.
 */
@Composable
internal fun BoxScope.WalkieMorphingVideoCircleOverlay(
    visualState: WalkieMorphingCircleVisualState,
    countdown: ExpressCaptureCountdown,
    palette: VipiPalette,
    swipePhase: ChatRowSwipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
    cameraPreviewContent: (@Composable () -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.matchParentSize().wrapContentSize(align = Alignment.Center, unbounded = true),
    ) {
        CenteredWalkieVideoCirclePreviewCard(
            visualState = visualState,
            countdown = countdown,
            palette = palette,
            swipePhase = swipePhase,
            cameraPreviewContent = cameraPreviewContent,
        )
    }
}

@Composable
private fun CenteredWalkieVideoCirclePreviewCard(
    visualState: WalkieMorphingCircleVisualState,
    countdown: ExpressCaptureCountdown,
    palette: VipiPalette,
    swipePhase: ChatRowSwipePhase,
    cameraPreviewContent: (@Composable () -> Unit)?,
) {
    val diameterDp = visualState.circleDiameterDp.dp
    val boxHeightDp = (visualState.circleDiameterDp + 18f).dp
    val viewfinderA11y =
        stringResource(
            R.string.floor0_video_circle_viewfinder_a11y,
            countdown.remainingSecondsCeil,
        )
    val recipientBadgeText =
        stringResource(
            R.string.floor0_video_circle_recipient_badge,
            visualState.recipientFirstName,
        )

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier =
            Modifier.size(width = diameterDp, height = boxHeightDp)
                .testTag("video-circle-viewfinder")
                .semantics { contentDescription = viewfinderA11y },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(diameterDp),
        ) {
            Surface(
                shape = CircleShape,
                shadowElevation = 12.dp,
                color = palette.surface,
                modifier = Modifier.size((diameterDp - 8.dp).coerceAtLeast(36.dp)),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.fillMaxSize()
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors =
                                        listOf(
                                            palette.outgoing.copy(alpha = 0.88f),
                                            palette.spokenFill,
                                        )
                                )
                            ),
                ) {
                    if (cameraPreviewContent != null) {
                        cameraPreviewContent()
                    } else {
                        WalkieVideoCircleCameraPreview(
                            swipePhase = swipePhase,
                            morphFraction = visualState.morphFraction,
                            fallbackTint = palette.spokenInk,
                        )
                    }
                    if (visualState.morphFraction >= 0.72f) {
                        Surface(
                            color = palette.surface.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                        ) {
                            Text(
                                text = countdown.formattedElapsed,
                                color = palette.action,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 3.5.dp.toPx()
                val inset = strokePx * 0.5f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                drawArc(
                    color = palette.separator.copy(alpha = 0.75f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                drawArc(
                    color = palette.action,
                    startAngle = -90f,
                    sweepAngle = 360f * countdown.progressFraction,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        if (visualState.morphFraction >= 0.65f) {
            Surface(
                color = palette.surface,
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, palette.separator),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(20.dp)
                                .clip(CircleShape)
                                .background(palette.action.copy(alpha = 0.18f)),
                    ) {
                        Text(
                            text = visualState.recipientInitials,
                            color = palette.action,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = recipientBadgeText,
                        color = palette.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TriageTrailingTray(
    threadId: String,
    swipeConfig: ChatRowSwipeConfig,
    palette: VipiPalette,
    onSelectAction: (TriageActionKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions =
        remember(swipeConfig.isGuest) {
            ChatRowSwipeEngine.triageActionsForRow(swipeConfig.isGuest)
        }
    val totalTrayDp =
        if (swipeConfig.isGuest) WalkieFlowPolicy.TRIAGE_GUEST_TRAY_WIDTH_DP
        else WalkieFlowPolicy.TRIAGE_TRAY_WIDTH_DP
    val tileWidthDp = (totalTrayDp.toFloat() / actions.size.coerceAtLeast(1)).dp

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { kind ->
            val (label, icon, bg, fg) = resolveTriageTileVisuals(kind, swipeConfig, palette)
            TriageTileButton(
                label = label,
                icon = icon,
                container = bg,
                content = fg,
                width = tileWidthDp,
                tag = "walkie-triage-${kind.wire}-$threadId",
                onClick = { onSelectAction(kind) },
            )
        }
    }
}

private data class TriageTileVisual(
    val label: String,
    val icon: ImageVector,
    val container: Color,
    val content: Color,
)

@Composable
private fun resolveTriageTileVisuals(
    kind: TriageActionKind,
    config: ChatRowSwipeConfig,
    palette: VipiPalette,
): TriageTileVisual =
    when (kind) {
        TriageActionKind.PIN ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isPinned) R.string.inbox_action_unpin
                        else R.string.inbox_action_pin
                    ),
                icon = Icons.Outlined.PushPin,
                container = palette.action,
                content = palette.onAction,
            )
        TriageActionKind.UNREAD ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isUnread) R.string.inbox_action_read_short
                        else R.string.inbox_action_unread_short
                    ),
                icon =
                    if (config.isUnread) Icons.Outlined.MarkChatRead
                    else Icons.Outlined.MarkChatUnread,
                container = palette.practiceFill,
                content = palette.practiceInk,
            )
        TriageActionKind.MUTE ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isMuted) R.string.call_action_unmute
                        else R.string.call_action_mute
                    ),
                icon =
                    if (config.isMuted) Icons.Outlined.NotificationsActive
                    else Icons.Outlined.NotificationsOff,
                container = palette.subdued,
                content = palette.ink,
            )
        TriageActionKind.ARCHIVE ->
            TriageTileVisual(
                label =
                    stringResource(
                        if (config.isArchived) R.string.inbox_action_unarchive
                        else R.string.inbox_action_archive
                    ),
                icon = if (config.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                container = palette.focus,
                content = palette.onAction,
            )
    }

@Composable
private fun TriageTileButton(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    width: Dp,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier.width(width)
                .fillMaxHeight()
                .background(container)
                .testTag(tag)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
