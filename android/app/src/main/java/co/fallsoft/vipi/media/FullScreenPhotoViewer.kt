package co.fallsoft.vipi.media

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.transport.ServiceFailure
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Live geometry & chrome state exposed by [FullScreenPhotoViewer] to decoupled overlays. */
internal data class PhotoViewportState(
    val containerSize: IntSize,
    val imageWidth: Int,
    val imageHeight: Int,
    val scale: Float,
    val offset: Offset,
    val dismissDragY: Float,
    val translationY: Float,
    val chromeVisible: Boolean,
    val hasCaption: Boolean,
    val captionHeightPx: Int = 0,
    val gestureActive: Boolean = false,
    val backgroundTapRevision: Int = 0,
)

/**
 * Full-screen edge-to-edge WhatsApp-style photo viewer with source-bounds hero zoom, synchronized
 * double-tap zoom/pan, unified 110.dp vertical swipe-to-dismiss, crossfade bitmap hydration, and
 * tap-to-toggle translucent header/caption chrome.
 */
@Composable
internal fun FullScreenPhotoViewer(
    placeholder: Bitmap?,
    senderName: String?,
    timestampLabel: String?,
    caption: String?,
    open: suspend () -> Bitmap,
    sourceBounds: Rect? = null,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    motionSpecs: MediaMotionSpecs = MediaMotionSpecs(),
    onLoaded: () -> Unit = {},
    headerAction: @Composable () -> Unit = {},
    headerSecondaryAction: @Composable () -> Unit = {},
    viewportOverlay: @Composable (Bitmap, PhotoViewportState) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableIntStateOf(0) }
    val currentOpen by rememberUpdatedState(open)
    val currentLoaded by rememberUpdatedState(onLoaded)
    val currentDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(attempt) {
        error = 0
        try {
            image = currentOpen()
            currentLoaded()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            error =
                when {
                    failure is PhotoTooLarge -> R.string.photo_too_large
                    failure is ServiceFailure && failure.status in setOf(403, 404, 410) ->
                        R.string.photo_unavailable
                    else -> R.string.photo_open_error
                }
        }
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { PHOTO_DISMISS_THRESHOLD_DP.dp.toPx() }
    val scaleAnim = remember { Animatable(1f) }
    val offsetAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dismissDragAnim = remember { Animatable(0f) }
    val openProgress = remember { Animatable(if (motionEnabled) 0f else 1f) }
    val openAlpha = remember { Animatable(0f) }

    var gestureAnimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var gestureActive by remember { mutableStateOf(false) }
    var backgroundTapRevision by remember { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var captionHeightPx by remember(caption) { mutableIntStateOf(0) }
    var chromeVisible by remember { mutableStateOf(true) }
    var dismissing by remember { mutableStateOf(false) }
    var dismissFromDrag by remember { mutableStateOf(false) }

    LaunchedEffect(containerSize.width > 0) {
        if (containerSize.width <= 0 || dismissing) return@LaunchedEffect
        if (!motionEnabled) {
            openProgress.snapTo(1f)
            openAlpha.animateTo(1f, motionSpecs.reducedFadeFloat)
        } else {
            coroutineScope {
                launch { openProgress.animateTo(1f, motionSpecs.resolveGentle(true)) }
                launch { openAlpha.animateTo(1f, motionSpecs.resolveFade(true)) }
            }
        }
    }

    LaunchedEffect(dismissing) {
        if (!dismissing) return@LaunchedEffect
        gestureAnimJob?.cancel()
        if (dismissFromDrag) {
            val sign = if (dismissDragAnim.value < 0f) -1f else 1f
            val exitDistance = maxOf(containerSize.height * 0.65f, thresholdPx * 2.2f)
            if (!motionEnabled) {
                openAlpha.animateTo(0f, motionSpecs.reducedFadeFloat)
            } else {
                coroutineScope {
                    launch {
                        dismissDragAnim.animateTo(
                            sign * exitDistance,
                            motionSpecs.resolveExitFast(true),
                        )
                    }
                    launch { openAlpha.animateTo(0f, motionSpecs.resolveFade(true)) }
                }
            }
        } else if (!motionEnabled) {
            openAlpha.animateTo(0f, motionSpecs.reducedFadeFloat)
        } else if (scaleAnim.value <= 1.05f && sourceBounds != null) {
            coroutineScope {
                launch { openProgress.animateTo(0f, motionSpecs.resolveExitFast(true)) }
                launch { openAlpha.animateTo(0f, motionSpecs.resolveFade(true)) }
            }
        } else {
            coroutineScope {
                launch { openProgress.animateTo(0.86f, motionSpecs.resolveExitFast(true)) }
                launch { openAlpha.animateTo(0f, motionSpecs.resolveFade(true)) }
            }
        }
        currentDismiss()
    }

    fun requestDismiss(fromDrag: Boolean) {
        if (dismissing) return
        dismissFromDrag = fromDrag
        dismissing = true
    }

    fun clampOffset(candidate: Offset, zoom: Float): Offset {
        if (zoom <= 1f || containerSize == IntSize.Zero) return Offset.Zero
        val maxX = (containerSize.width * (zoom - 1f)) / 2f
        val maxY = (containerSize.height * (zoom - 1f)) / 2f
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    val effectiveScale = scaleAnim.value
    val effectiveOffset = offsetAnim.value
    val effectiveDismissDragY = dismissDragAnim.value
    val dragScrim =
        if (effectiveScale <= 1.01f) photoDragScrimAlpha(effectiveDismissDragY, thresholdPx) else 1f
    val backdropAlpha = (dragScrim * openAlpha.value).coerceIn(0f, 1f)
    val hydratedAlpha by
        animateFloatAsState(
            targetValue = if (image != null) 1f else 0f,
            animationSpec = motionSpecs.resolveFade(motionEnabled),
            label = "PhotoHydrationAlpha",
        )
    val loadingOverlayAlpha by
        animateFloatAsState(
            targetValue = if (image == null && error == 0) 1f else 0f,
            animationSpec = motionSpecs.resolveFade(motionEnabled),
            label = "PhotoLoadingAlpha",
        )

    Dialog(
        onDismissRequest = { requestDismiss(fromDrag = false) },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
            ),
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha))
                .onSizeChanged { containerSize = it }
                .testTag("fullscreen-photo-viewer")
        ) {
            val activeBitmap = image ?: placeholder
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(dismissing, motionEnabled, thresholdPx) {
                        if (dismissing) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            var pinching = false
                            var draggingToDismiss = false
                            var panningZoomed = false
                            var totalDrag = Offset.Zero
                            val touchSlop = viewConfiguration.touchSlop
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pointerCount = event.changes.count { it.pressed }
                                if (pointerCount >= 2) {
                                    gestureAnimJob?.cancel()
                                    pinching = true
                                    gestureActive = true
                                    draggingToDismiss = false
                                    panningZoomed = false
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val nextScale = (scaleAnim.value * zoomChange).coerceIn(1f, 5f)
                                    val nextOffset =
                                        if (nextScale <= 1.01f) Offset.Zero
                                        else clampOffset(offsetAnim.value + panChange, nextScale)
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        scaleAnim.snapTo(nextScale)
                                        offsetAnim.snapTo(nextOffset)
                                        dismissDragAnim.snapTo(0f)
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (pointerCount == 1) {
                                    val pan = event.calculatePan()
                                    totalDrag += pan
                                    if (scaleAnim.value > 1.05f) {
                                        if (
                                            !panningZoomed &&
                                                hypot(totalDrag.x, totalDrag.y) > touchSlop
                                        ) {
                                            gestureAnimJob?.cancel()
                                            panningZoomed = true
                                            gestureActive = true
                                        }
                                        if (panningZoomed) {
                                            val nextOffset =
                                                clampOffset(
                                                    offsetAnim.value + pan,
                                                    scaleAnim.value,
                                                )
                                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                offsetAnim.snapTo(nextOffset)
                                            }
                                            event.changes.forEach {
                                                if (it.positionChanged()) it.consume()
                                            }
                                        }
                                    } else if (
                                        draggingToDismiss ||
                                            (abs(totalDrag.y) > touchSlop &&
                                                abs(totalDrag.y) > abs(totalDrag.x))
                                    ) {
                                        if (!draggingToDismiss) gestureAnimJob?.cancel()
                                        draggingToDismiss = true
                                        gestureActive = true
                                        val nextDrag = dismissDragAnim.value + pan.y
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            dismissDragAnim.snapTo(nextDrag)
                                        }
                                        event.changes.forEach {
                                            if (it.positionChanged()) it.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            gestureActive = false

                            if (pinching && scaleAnim.value <= 1.05f) {
                                gestureAnimJob = scope.launch {
                                    val specFloat = motionSpecs.resolveSnappy(motionEnabled)
                                    val specOffset = motionSpecs.resolveSmoothOffset(motionEnabled)
                                    coroutineScope {
                                        launch { scaleAnim.animateTo(1f, specFloat) }
                                        launch { offsetAnim.animateTo(Offset.Zero, specOffset) }
                                    }
                                }
                            } else if (draggingToDismiss) {
                                if (shouldDismissPhotoDrag(dismissDragAnim.value, thresholdPx)) {
                                    requestDismiss(fromDrag = true)
                                } else {
                                    gestureAnimJob = scope.launch {
                                        dismissDragAnim.animateTo(
                                            0f,
                                            motionSpecs.resolveSnappy(motionEnabled),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(dismissing, motionEnabled) {
                        if (dismissing) return@pointerInput
                        detectTapGestures(
                            onTap = {
                                chromeVisible = !chromeVisible
                                backgroundTapRevision++
                            },
                            onDoubleTap = { tap ->
                                val targetScale: Float
                                val targetOffset: Offset
                                if (scaleAnim.value > 1.05f) {
                                    targetScale = 1f
                                    targetOffset = Offset.Zero
                                } else {
                                    targetScale = 2.5f
                                    val cx = containerSize.width / 2f
                                    val cy = containerSize.height / 2f
                                    val shifted =
                                        Offset(
                                            (cx - tap.x) * (targetScale - 1f),
                                            (cy - tap.y) * (targetScale - 1f),
                                        )
                                    targetOffset = clampOffset(shifted, targetScale)
                                }
                                gestureAnimJob?.cancel()
                                gestureAnimJob = scope.launch {
                                    val scaleSpec = motionSpecs.resolveSmoothFloat(motionEnabled)
                                    val offsetSpec = motionSpecs.resolveSmoothOffset(motionEnabled)
                                    coroutineScope {
                                        launch { scaleAnim.animateTo(targetScale, scaleSpec) }
                                        launch {
                                            offsetAnim.animateTo(targetOffset, offsetSpec)
                                        }
                                    }
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    activeBitmap != null && error == 0 -> {
                        val heroStart =
                            computePhotoHeroStart(
                                sourceBounds = sourceBounds,
                                containerSize = containerSize,
                                imageWidth = activeBitmap.width,
                                imageHeight = activeBitmap.height,
                                motionEnabled = motionEnabled,
                            )
                        val hero =
                            interpolatePhotoHero(
                                start = heroStart,
                                progress = openProgress.value,
                                alphaProgress = openAlpha.value,
                            )
                        val dragScale =
                            if (effectiveScale <= 1.01f)
                                photoDragScale(effectiveDismissDragY, thresholdPx)
                            else 1f
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = effectiveScale * hero.scale * dragScale
                                scaleY = effectiveScale * hero.scale * dragScale
                                translationX = effectiveOffset.x + hero.translationX
                                translationY =
                                    effectiveOffset.y + effectiveDismissDragY + hero.translationY
                                alpha = hero.alpha
                            }
                        ) {
                            if (placeholder != null && (image == null || hydratedAlpha < 0.99f)) {
                                Image(
                                    placeholder.asImageBitmap(),
                                    if (image == null) stringResource(R.string.photo_message)
                                    else null,
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                            image?.let { fullBitmap ->
                                Image(
                                    fullBitmap.asImageBitmap(),
                                    stringResource(R.string.photo_viewed),
                                    Modifier.fillMaxSize().graphicsLayer { alpha = hydratedAlpha },
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                        if (loadingOverlayAlpha > 0.01f) {
                            Box(
                                Modifier.size(56.dp)
                                    .graphicsLayer { alpha = loadingOverlayAlpha * openAlpha.value }
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    Modifier.size(28.dp),
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                )
                            }
                        }
                    }
                    error != 0 -> {
                        Column(
                            Modifier.padding(32.dp).graphicsLayer { alpha = openAlpha.value },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                stringResource(error),
                                color = Color.White.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center,
                                fontSize = 15.sp,
                            )
                            if (error == R.string.photo_open_error) {
                                Button(onClick = { attempt++ }) {
                                    Text(stringResource(R.string.photo_retry))
                                }
                            }
                        }
                    }
                    else -> {
                        Column(
                            Modifier.graphicsLayer { alpha = openAlpha.value },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                            Text(
                                stringResource(R.string.photo_opening),
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 14.sp,
                            )
                        }
                    }
                }

                val loadedBitmap = image
                if (
                    loadedBitmap != null &&
                        error == 0 &&
                        !dismissing &&
                        containerSize.width > 0 &&
                        containerSize.height > 0
                ) {
                    viewportOverlay(
                        loadedBitmap,
                        PhotoViewportState(
                            containerSize = containerSize,
                            imageWidth = loadedBitmap.width,
                            imageHeight = loadedBitmap.height,
                            scale = effectiveScale,
                            offset = effectiveOffset,
                            dismissDragY = effectiveDismissDragY,
                            translationY = effectiveOffset.y + effectiveDismissDragY,
                            chromeVisible = chromeVisible,
                            hasCaption = !caption.isNullOrBlank(),
                            captionHeightPx =
                                if (!caption.isNullOrBlank() && chromeVisible) captionHeightPx
                                else 0,
                            gestureActive = gestureActive,
                            backgroundTapRevision = backgroundTapRevision,
                        ),
                    )
                }
            }

            // Top translucent scrim bar: Back + Sender + Timestamp + Optional Header Action
            val chromeShown =
                !dismissing &&
                    chromeVisible &&
                    abs(effectiveDismissDragY) < 24f &&
                    openAlpha.value > 0.4f
            AnimatedVisibility(
                visible = chromeShown,
                enter = fadeIn(motionSpecs.resolveFade(motionEnabled)),
                exit = fadeOut(motionSpecs.resolveExitFast(motionEnabled)),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = { requestDismiss(fromDrag = false) }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            stringResource(R.string.photo_close),
                            tint = Color.White,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        if (!senderName.isNullOrBlank()) {
                            Text(
                                senderName,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!timestampLabel.isNullOrBlank()) {
                            Text(
                                timestampLabel,
                                color = Color.White.copy(alpha = 0.74f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        headerSecondaryAction()
                        headerAction()
                    }
                }
            }

            // Bottom translucent caption bar (when a real caption exists)
            if (!caption.isNullOrBlank()) {
                AnimatedVisibility(
                    visible = chromeShown,
                    enter = fadeIn(motionSpecs.resolveFade(motionEnabled)),
                    exit = fadeOut(motionSpecs.resolveExitFast(motionEnabled)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .onSizeChanged { captionHeightPx = it.height }
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                caption,
                                color = Color.White,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
