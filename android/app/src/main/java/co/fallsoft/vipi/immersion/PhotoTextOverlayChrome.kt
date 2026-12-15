package co.fallsoft.vipi.immersion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalettes
import kotlin.math.roundToInt

/**
 * Dark-chrome-safe accent so active photo viewer pills stay high-contrast in Light and Dark Mode.
 */
internal val PhotoOverlayChromeAccent: Color = VipiPalettes.Dark.action

/**
 * On-demand `"Text"` header toggle pill shown alongside `PhotoVisionHeaderToggle` in
 * `FullScreenPhotoViewer` whenever photo immersion is available.
 */
@Composable
internal fun PhotoTextHeaderToggle(controller: PhotoTextOverlayController) {
    val active = controller.active
    val accent = PhotoOverlayChromeAccent
    val containerColor = if (active) Color(0xD91A1A20) else Color(0x99141418)
    val borderColor = if (active) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f)
    val toggleDesc =
        stringResource(
            if (active) R.string.photo_text_toggle_on else R.string.photo_text_toggle_off
        )
    val label = stringResource(R.string.photo_text_toggle)

    Box(
        modifier =
            Modifier.heightIn(min = 48.dp)
                .toggleable(
                    value = active,
                    role = Role.Switch,
                    onValueChange = { controller.toggle() },
                )
                .semantics { contentDescription = toggleDesc }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("photo-text-toggle"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.clip(CircleShape)
                    .background(containerColor)
                    .border(1.dp, borderColor, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (active && controller.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = accent,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Translate,
                    contentDescription = null,
                    tint = if (active) accent else Color.White.copy(alpha = 0.84f),
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Translucent bottom caption / tap-to-peek card for busy memes & heterogeneous photos
 * (`PEEK_CAPTION` mode) — never paints ugly opaque patches across the photo itself.
 */
@Composable
internal fun MemePeekCaptionLayer(
    controller: PhotoTextOverlayController,
    blocks: List<TranslatedOcrBlock>,
    transform: PhotoViewportTransform,
    bottomPadding: Dp,
    motionEnabled: Boolean,
) {
    val view = LocalView.current
    val accent = PhotoOverlayChromeAccent
    var showOriginalCompare by remember(controller.attachmentId) { mutableStateOf(false) }
    val speakingAll = controller.isSpeakingFullSheet()
    val anySpeakable = blocks.any { it.isSpeakableInTarget(controller.targetLanguage) }
    val captionAlpha by
        animateFloatAsState(
            targetValue = if (controller.holdingOriginal) 0f else 1f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "MemeCaptionHoldFade",
        )

    if (showOriginalCompare && !controller.holdingOriginal) {
        Canvas(Modifier.fillMaxSize()) {
            for (item in blocks) {
                drawOcrQuadOutline(
                    quad = item.block.quad,
                    transform = transform,
                    strokeColor = Color.White.copy(alpha = 0.42f),
                    fillColor = Color.Transparent,
                    strokePx = 1.dp.toPx(),
                )
            }
        }
    }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = captionAlpha }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xDB141418),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            shadowElevation = 10.dp,
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding)
                    .pointerInput(controller.attachmentId) {
                        detectTapGestures(
                            onTap = { showOriginalCompare = !showOriginalCompare },
                            onLongPress = {
                                VipiHaptics.immersionRevealHold(view)
                                controller.onHoldRevealStart()
                            },
                            onPress = {
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    controller.onHoldRevealEnd()
                                }
                            },
                        )
                    }
                    .testTag("photo-text-peek-caption"),
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val combinedTranslated = blocks.joinToString("\n") { it.targetText }
                    Text(
                        text = combinedTranslated,
                        color = Color.White,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val combinedReading =
                        blocks
                            .mapNotNull { it.readingText }
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString(" · ")
                    if (combinedReading != null) {
                        Text(
                            text = combinedReading,
                            color = accent,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showOriginalCompare) {
                        val originalText =
                            blocks.joinToString("\n") { it.secondaryMeaning ?: it.block.text }
                        Text(
                            text = originalText,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.photo_text_caption_peek_original),
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (anySpeakable) {
                    IconButton(
                        onClick = { controller.onSpeakAll(blocks) },
                        modifier = Modifier.testTag("photo-text-caption-speak"),
                    ) {
                        Icon(
                            imageVector =
                                if (speakingAll) Icons.Outlined.StopCircle
                                else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription =
                                stringResource(
                                    if (speakingAll) R.string.photo_text_stop_speaking
                                    else R.string.photo_text_speak_block
                                ),
                            tint = if (speakingAll) accent else Color.White,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating tap-to-peek card for inline OCR quads with reading toggle and explicit Speaker button.
 */
@Composable
internal fun PhotoTextPeekCard(
    item: TranslatedOcrBlock,
    anchorRect: ViewportRect,
    containerWidthPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    showReading: Boolean,
    speaking: Boolean,
    canSpeak: Boolean,
    onToggleReading: () -> Unit,
    onSpeak: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val accent = PhotoOverlayChromeAccent
    var measured by remember(item.block.id) { mutableStateOf(IntSize.Zero) }
    val cardW = measured.width.takeIf { it > 0 }?.toFloat() ?: with(density) { 248.dp.toPx() }
    val cardH = measured.height.takeIf { it > 0 }?.toFloat() ?: with(density) { 96.dp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val marginPx = with(density) { 16.dp.toPx() }

    val aboveY = anchorRect.top - cardH - gapPx
    val belowY = anchorRect.bottom + gapPx
    val rawY = if (aboveY >= safeTopPx) aboveY else belowY
    val maxY = (safeBottomPx - cardH).coerceAtLeast(safeTopPx)
    val yPx = rawY.coerceIn(safeTopPx, maxY)
    val maxX = (containerWidthPx - cardW - marginPx).coerceAtLeast(marginPx)
    val xPx = (anchorRect.centerX - cardW * 0.5f).coerceIn(marginPx, maxX)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xF216161C),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        shadowElevation = 12.dp,
        modifier =
            Modifier.offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                .widthIn(min = 180.dp, max = 288.dp)
                .onSizeChanged { measured = it }
                .clickable(onClick = onDismiss)
                .testTag("photo-text-peek-card"),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.displayText(showReading),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.hasAlternateReading) {
                    Text(
                        text =
                            if (showReading) item.targetText else requireNotNull(item.readingText),
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onToggleReading),
                    )
                }
                item.secondaryMeaning?.let { meaning ->
                    Text(
                        text = meaning,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canSpeak) {
                IconButton(
                    onClick = onSpeak,
                    modifier = Modifier.testTag("photo-text-peek-speak"),
                ) {
                    Icon(
                        imageVector =
                            if (speaking) Icons.Outlined.StopCircle
                            else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription =
                            stringResource(
                                if (speaking) R.string.photo_text_stop_speaking
                                else R.string.photo_text_speak_block
                            ),
                        tint = if (speaking) accent else Color.White,
                    )
                }
            }
        }
    }
}

/** Calm non-blocking status banner for model downloads, unsupported scripts, or empty scans. */
@Composable
internal fun PhotoTextStatusBanner(
    message: String,
    loading: Boolean,
    bottomPadding: Dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xE6141418),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 8.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding)
                .testTag("photo-text-status-banner"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = PhotoOverlayChromeAccent,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = PhotoOverlayChromeAccent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = message,
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.photo_text_dismiss_status),
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
