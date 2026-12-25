package co.fallsoft.vipi.immersion

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.PhotoViewportState
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Scene-routed on-demand photo text immersion overlay:
 * - [PhotoTextPresentationMode.INLINE_OVERLAY]: Oriented `OcrQuad` matched-backdrop cards with WCAG
 *   AA ink, smooth crossfade, Hold-to-Reveal original image, and tap-to-peek + Speaker button.
 * - [PhotoTextPresentationMode.SHEET]: Subtle translucent highlight outlines on the photo + calm
 *   reading-order `"Translated text"` [PhotoTextTranslatedSheet].
 * - [PhotoTextPresentationMode.PEEK_CAPTION]: Translucent bottom caption / tap-to-peek card for
 *   busy memes without opaque patches defacing the photo.
 */
@Composable
internal fun PhotoTextViewportOverlay(
    controller: PhotoTextOverlayController,
    bitmap: Bitmap,
    viewport: PhotoViewportState,
    objectTags: List<PhotoVisionTag> = emptyList(),
) {
    val app = LocalContext.current.applicationContext
    val motionEnabled = rememberVipiMotionEnabled()
    val translationRevision = controller.translation?.modelRevision ?: 0
    val quotaRevision = controller.quota?.quotaRevision ?: 0

    // Silently prefetch ML Kit script modules in background via Play Services deferredInstall.
    LaunchedEffect(app, controller.targetLanguage, controller.knownLanguage) {
        PhotoTextRecognizer.prefetchModules(
            app,
            controller.targetLanguage,
            controller.knownLanguage,
        )
    }

    // Always clean up speech & reset active overlay when leaving the full-screen viewer.
    DisposableEffect(controller.attachmentId) { onDispose { controller.deactivate() } }

    // Dismiss floating peek cards when the user zooms/pans or taps the photo background.
    LaunchedEffect(viewport.gestureActive, viewport.backgroundTapRevision) {
        if (viewport.gestureActive || viewport.backgroundTapRevision > 0) {
            controller.onDismissPeek()
        }
    }

    val containerW = viewport.containerSize.width.toFloat()
    val containerH = viewport.containerSize.height.toFloat()
    val fitted =
        PhotoVisionLayout.fittedImageRect(
            containerWidth = containerW,
            containerHeight = containerH,
            imageWidth = viewport.imageWidth,
            imageHeight = viewport.imageHeight,
        )

    LaunchedEffect(
        controller.active,
        bitmap,
        controller.targetLanguage,
        controller.knownLanguage,
        translationRevision,
        quotaRevision,
        objectTags.size,
    ) {
        if (!controller.active) return@LaunchedEffect
        controller.runAnalysis(
            viewportImageWidthPx = fitted.width,
            viewportImageHeightPx = fitted.height,
            objectTags = objectTags,
            recognizeFn = { onProgress ->
                PhotoTextRecognizer.recognizeBlocks(
                    context = app,
                    bitmap = bitmap,
                    targetLanguage = controller.targetLanguage,
                    knownLanguage = controller.knownLanguage,
                    onProgress = onProgress,
                )
            },
        )
    }

    val dragFade = (1f - abs(viewport.dismissDragY) / 140f).coerceIn(0f, 1f)
    val overlayAlpha by
        animateFloatAsState(
            targetValue = if (controller.active) dragFade else 0f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "PhotoTextOverlayAlpha",
        )
    if (!controller.active && overlayAlpha <= 0.01f) return

    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val topSafePx = statusTopPx + with(density) { 74.dp.toPx() }
    val bottomBarPaddingDp =
        with(density) {
            if (viewport.captionHeightPx > 0) viewport.captionHeightPx.toDp() + 10.dp
            else
                navBottomPx.toDp() +
                    if (viewport.hasCaption && viewport.chromeVisible) 84.dp else 18.dp
        }
    val safeBottomPx =
        containerH - with(density) { bottomBarPaddingDp.toPx() } - with(density) { 12.dp.toPx() }

    val transform =
        PhotoViewportTransform(
            containerWidth = containerW,
            containerHeight = containerH,
            imageWidth = viewport.imageWidth,
            imageHeight = viewport.imageHeight,
            scale = viewport.scale,
            offsetX = viewport.offset.x,
            offsetY = viewport.translationY,
            dismissDragY = viewport.translationY,
        )

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = overlayAlpha }) {
        when (val phase = controller.phase) {
            PhotoTextOverlayPhase.Off,
            PhotoTextOverlayPhase.Recognizing -> Unit
            is PhotoTextOverlayPhase.DownloadingModel -> {
                val msg =
                    phase.progress?.let { frac ->
                        stringResource(
                            R.string.photo_text_downloading_model_pct,
                            (frac * 100f).roundToInt().coerceIn(0, 100),
                        )
                    } ?: stringResource(R.string.photo_text_downloading_model)
                PhotoTextStatusBanner(
                    message = msg,
                    loading = true,
                    bottomPadding = bottomBarPaddingDp,
                    onDismiss = { controller.onDismissStatus() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            is PhotoTextOverlayPhase.DownloadingInBackground -> {
                PhotoTextStatusBanner(
                    message = stringResource(R.string.photo_text_downloading_background),
                    loading = false,
                    bottomPadding = bottomBarPaddingDp,
                    onDismiss = { controller.onDismissStatus() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            is PhotoTextOverlayPhase.UnsupportedScript -> {
                val names =
                    phase.unsupportedLanguages.joinToString(", ") { code -> languageName(code) }
                PhotoTextStatusBanner(
                    message = stringResource(R.string.photo_text_unsupported_script, names),
                    loading = false,
                    bottomPadding = bottomBarPaddingDp,
                    onDismiss = { controller.onDismissStatus() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            PhotoTextOverlayPhase.ModuleUnavailable -> {
                PhotoTextStatusBanner(
                    message = stringResource(R.string.photo_text_unavailable),
                    loading = false,
                    bottomPadding = bottomBarPaddingDp,
                    onDismiss = { controller.onDismissStatus() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            PhotoTextOverlayPhase.NoTextFound -> {
                PhotoTextStatusBanner(
                    message = stringResource(R.string.photo_text_no_text),
                    loading = false,
                    bottomPadding = bottomBarPaddingDp,
                    onDismiss = { controller.onDismissStatus() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            PhotoTextOverlayPhase.QuotaPaused ->
                PhotoTextQuotaPausedSlot(
                    controller = controller,
                    bottomPadding = bottomBarPaddingDp,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            is PhotoTextOverlayPhase.Ready -> {
                when (phase.presentationMode) {
                    PhotoTextPresentationMode.INLINE_OVERLAY ->
                        InlineQuadOverlayLayer(
                            controller = controller,
                            blocks = phase.blocks,
                            transform = transform,
                            viewport = viewport,
                            containerWidthPx = containerW,
                            safeTopPx = topSafePx,
                            safeBottomPx = safeBottomPx,
                            motionEnabled = motionEnabled,
                        )
                    PhotoTextPresentationMode.SHEET ->
                        SheetHighlightOverlayLayer(
                            controller = controller,
                            phase = phase,
                            transform = transform,
                            viewport = viewport,
                            bottomPadding = bottomBarPaddingDp,
                            motionEnabled = motionEnabled,
                        )
                    PhotoTextPresentationMode.PEEK_CAPTION ->
                        MemePeekCaptionLayer(
                            controller = controller,
                            blocks = phase.blocks,
                            transform = transform,
                            bottomPadding = bottomBarPaddingDp,
                            motionEnabled = motionEnabled,
                        )
                }
            }
        }

        PhotoTextOriginalBadge(
            visible = controller.holdingOriginal,
            motionEnabled = motionEnabled,
            topPadding = with(density) { topSafePx.toDp() + 8.dp },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun PhotoTextOriginalBadge(
    visible: Boolean,
    motionEnabled: Boolean,
    topPadding: Dp,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)),
        exit = fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled)),
        modifier = modifier.padding(top = topPadding),
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xD9141418),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        ) {
            Text(
                text = stringResource(R.string.photo_text_original_badge),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PhotoTextQuotaPausedSlot(
    controller: PhotoTextOverlayController,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val quotaController = controller.quota ?: return
    if (!quotaController.checkoutDismissedInPauseWave) return
    QuotaPausedBubbleChip(
        itemId = controller.quotaItemId,
        onClick = {
            quotaController.onExplicitIntentOnPaused(
                controller.quotaItemId,
                bypassPauseWaveSuppression = true,
            )
        },
        modifier = modifier.padding(bottom = bottomPadding),
    )
}

/**
 * Converts raw pixel line height to `sp` BEFORE clamping so high-DPI screens aren't capped at
 * ~13sp.
 */
internal fun computeOcrOverlayFontSp(rawPx: Float, scaledDensity: Float): Float {
    val safeScale = scaledDensity.coerceAtLeast(0.5f)
    return (rawPx / safeScale).coerceIn(11f, 34f)
}

/**
 * Ensures inline translated OCR cards fully mask underlying source glyphs without bleed-through.
 */
internal fun resolveOcrBackdropColor(appearance: OverlayAppearance): Color {
    val base = Color(appearance.backdropArgb)
    return when (appearance.style) {
        OverlayRenderStyle.IN_PLACE_MATCHED_CARD -> base.copy(alpha = 1f)
        OverlayRenderStyle.FROSTED_TRANSLUCENT_PILL -> base.copy(alpha = max(base.alpha, 0.96f))
        OverlayRenderStyle.MINIMAL_OUTLINE_OR_PEEK -> base.copy(alpha = max(base.alpha, 0.96f))
    }
}

@Composable
private fun InlineQuadOverlayLayer(
    controller: PhotoTextOverlayController,
    blocks: List<TranslatedOcrBlock>,
    transform: PhotoViewportTransform,
    viewport: PhotoViewportState,
    containerWidthPx: Float,
    safeTopPx: Float,
    safeBottomPx: Float,
    motionEnabled: Boolean,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val accent = VipiPalettes.Dark.action
    val measuredSizes = remember(controller.attachmentId) { mutableStateMapOf<String, IntSize>() }
    val cardsAlpha by
        animateFloatAsState(
            targetValue = if (controller.holdingOriginal) 0f else 1f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "InlineOcrHoldFade",
        )
    val fitted =
        PhotoVisionLayout.fittedImageRect(
            transform.containerWidth,
            transform.containerHeight,
            transform.imageWidth,
            transform.imageHeight,
        )
    val speakingId = controller.speakingBlockId()
    val activeQuadId = controller.peekingBlockId ?: speakingId

    Canvas(Modifier.fillMaxSize()) {
        for (item in blocks) {
            if (item.block.id != activeQuadId && !controller.holdingOriginal) continue
            drawOcrQuadOutline(
                quad = item.block.quad,
                transform = transform,
                strokeColor =
                    if (item.block.id == activeQuadId) accent.copy(alpha = 0.92f)
                    else Color.White.copy(alpha = 0.35f),
                fillColor =
                    if (item.block.id == activeQuadId) accent.copy(alpha = 0.14f)
                    else Color.Transparent,
                strokePx = 2.dp.toPx(),
            )
        }
    }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = cardsAlpha }) {
        for (item in blocks) {
            if (!PhotoTextOverlayLayout.isBlockReadableAtZoom(item.block, transform)) continue
            val q = item.block.quad
            val tl = PhotoVisionLayout.mapPointFloat(q.topLeft.x, q.topLeft.y, transform)
            val tr = PhotoVisionLayout.mapPointFloat(q.topRight.x, q.topRight.y, transform)
            val br = PhotoVisionLayout.mapPointFloat(q.bottomRight.x, q.bottomRight.y, transform)
            val bl = PhotoVisionLayout.mapPointFloat(q.bottomLeft.x, q.bottomLeft.y, transform)
            val screenCx = (tl.x + tr.x + br.x + bl.x) * 0.25f
            val screenCy = (tl.y + tr.y + br.y + bl.y) * 0.25f
            val screenQuadW = hypot(tr.x - tl.x, tr.y - tl.y).coerceAtLeast(40f)
            val screenQuadH = hypot(bl.x - tl.x, bl.y - tl.y).coerceAtLeast(22f)
            val rawTiltDeg =
                Math.toDegrees(atan2((tr.y - tl.y).toDouble(), (tr.x - tl.x).toDouble())).toFloat()
            val tiltDeg = if (abs(rawTiltDeg) < 1.5f) 0f else rawTiltDeg
            val widthDp = with(density) { max(48f, screenQuadW).toDp() + 8.dp }
            val heightDp = with(density) { max(22f, screenQuadH).toDp() + 6.dp }
            val fontSp =
                with(density) {
                    val rawPx =
                        (item.block.averageLineHeightNorm / 1000f) *
                            fitted.height *
                            transform.scale *
                            item.expansionFit.fontScale *
                            0.82f
                    computeOcrOverlayFontSp(rawPx, density.density * density.fontScale).sp
                }
            val measured = measuredSizes[item.block.id]
            val minMaskWPx = with(density) { widthDp.toPx() }
            val minMaskHPx = with(density) { heightDp.toPx() }
            val cardW = measured?.width?.takeIf { it > 0 }?.toFloat() ?: minMaskWPx
            val cardH = measured?.height?.takeIf { it > 0 }?.toFloat() ?: minMaskHPx
            val isHighlighted = item.block.id == activeQuadId
            val showReading = item.block.id in controller.showReadingIds
            val corner =
                if (item.appearance.style == OverlayRenderStyle.IN_PLACE_MATCHED_CARD) 6.dp
                else 12.dp
            val backdropColor = resolveOcrBackdropColor(item.appearance)

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier.offset {
                            IntOffset(
                                (screenCx - cardW * 0.5f).roundToInt(),
                                (screenCy - cardH * 0.5f).roundToInt(),
                            )
                        }
                        .defaultMinSize(minWidth = widthDp, minHeight = heightDp)
                        .widthIn(min = widthDp, max = maxOf(widthDp * 1.18f, widthDp + 24.dp))
                        .onSizeChanged { measuredSizes[item.block.id] = it }
                        .graphicsLayer { rotationZ = tiltDeg }
                        .clip(RoundedCornerShape(corner))
                        .background(backdropColor)
                        .border(
                            width = if (isHighlighted) 1.5.dp else 0.75.dp,
                            color =
                                if (isHighlighted) accent.copy(alpha = 0.90f)
                                else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(corner),
                        )
                        .then(
                            if (viewport.gestureActive) Modifier
                            else
                                Modifier.pointerInput(item.block.id) {
                                    detectTapGestures(
                                        onTap = { controller.onTapBlock(item.block.id) },
                                        onLongPress = {
                                            VipiHaptics.immersionRevealHold(view)
                                            controller.onHoldRevealStart(item.block.id)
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
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .testTag("photo-text-quad-${item.block.id}"),
            ) {
                Text(
                    text = item.displayText(showReading),
                    color = Color(item.appearance.inkArgb),
                    fontSize = fontSp,
                    lineHeight = fontSp * 1.15f,
                    fontWeight = FontWeight.Medium,
                    maxLines = min(6, item.expansionFit.renderedLines + 1),
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val peekItem = controller.peekingBlockId?.let { id -> blocks.firstOrNull { it.block.id == id } }
    if (peekItem != null && !controller.holdingOriginal) {
        val boxRect = PhotoVisionLayout.mapBox(peekItem.block.bounds, transform)
        PhotoTextPeekCard(
            item = peekItem,
            anchorRect = boxRect,
            containerWidthPx = containerWidthPx,
            safeTopPx = safeTopPx,
            safeBottomPx = safeBottomPx,
            showReading = peekItem.block.id in controller.showReadingIds,
            speaking = speakingId == peekItem.block.id,
            canSpeak = peekItem.isSpeakableInTarget(controller.targetLanguage),
            onToggleReading = { controller.onToggleReading(peekItem.block.id) },
            onSpeak = { controller.onSpeakBlock(peekItem) },
            onDismiss = { controller.onDismissPeek() },
        )
    }
}

@Composable
private fun SheetHighlightOverlayLayer(
    controller: PhotoTextOverlayController,
    phase: PhotoTextOverlayPhase.Ready,
    transform: PhotoViewportTransform,
    viewport: PhotoViewportState,
    bottomPadding: Dp,
    motionEnabled: Boolean,
) {
    val accent = VipiPalettes.Dark.action
    val density = LocalDensity.current
    Canvas(Modifier.fillMaxSize()) {
        for (item in phase.blocks) {
            drawOcrQuadOutline(
                quad = item.block.quad,
                transform = transform,
                strokeColor = accent.copy(alpha = 0.58f),
                fillColor = accent.copy(alpha = 0.08f),
                strokePx = 1.5.dp.toPx(),
            )
        }
    }

    if (!phase.sheetOpen && !viewport.gestureActive) {
        for (item in phase.blocks) {
            val rect = PhotoVisionLayout.mapBox(item.block.bounds, transform)
            Box(
                modifier =
                    Modifier.offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                        .size(
                            width = with(density) { max(32f, rect.width).toDp() },
                            height = with(density) { max(24f, rect.height).toDp() },
                        )
                        .clickable { controller.openSheet() }
            )
        }
        Box(Modifier.fillMaxSize()) {
            Surface(
                shape = CircleShape,
                color = Color(0xE6141418),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.72f)),
                shadowElevation = 8.dp,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding)
                        .clickable { controller.openSheet() }
                        .testTag("photo-text-reopen-sheet"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Subject,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text =
                            stringResource(R.string.photo_text_sheet_open_pill, phase.blocks.size),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    if (phase.sheetOpen) {
        PhotoTextTranslatedSheet(
            controller = controller,
            blocks = phase.blocks,
            motionEnabled = motionEnabled,
            onDismiss = { controller.dismissSheet() },
        )
    }
}

internal fun DrawScope.drawOcrQuadOutline(
    quad: OcrQuad,
    transform: PhotoViewportTransform,
    strokeColor: Color,
    fillColor: Color,
    strokePx: Float,
) {
    val tl = PhotoVisionLayout.mapPointFloat(quad.topLeft.x, quad.topLeft.y, transform)
    val tr = PhotoVisionLayout.mapPointFloat(quad.topRight.x, quad.topRight.y, transform)
    val br = PhotoVisionLayout.mapPointFloat(quad.bottomRight.x, quad.bottomRight.y, transform)
    val bl = PhotoVisionLayout.mapPointFloat(quad.bottomLeft.x, quad.bottomLeft.y, transform)
    val path =
        Path().apply {
            moveTo(tl.x, tl.y)
            lineTo(tr.x, tr.y)
            lineTo(br.x, br.y)
            lineTo(bl.x, bl.y)
            close()
        }
    if (fillColor != Color.Transparent) {
        drawPath(path = path, color = fillColor)
    }
    drawPath(path = path, color = strokeColor, style = Stroke(width = strokePx))
}
