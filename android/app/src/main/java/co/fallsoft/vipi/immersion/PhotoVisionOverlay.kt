package co.fallsoft.vipi.immersion

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.PhotoViewportState
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val PREF_PHOTO_LABELS_ENABLED = "photo_vision_labels_enabled"

@Stable
internal class PhotoVisionOverlayState(
    context: Context,
    val attachmentId: String,
    val vault: VaultStore?,
    val targetLanguage: String,
    val knownLanguage: String,
    val translation: ConversationTranslation?,
    val audio: ConversationAutoplay?,
) {
    private val prefs =
        context.applicationContext.getSharedPreferences("preferences", Context.MODE_PRIVATE)

    var labelsEnabled by mutableStateOf(prefs.getBoolean(PREF_PHOTO_LABELS_ENABLED, false))
        private set

    var analyzing by mutableStateOf(false)
        internal set

    var metadata by mutableStateOf<PhotoVisionMetadata?>(null)
        internal set

    var resolvedTags by mutableStateOf<List<ResolvedPhotoTag>>(emptyList())
        internal set

    var selectedTagId by mutableStateOf<String?>(null)
        internal set

    var peekingTagId by mutableStateOf<String?>(null)
        internal set

    var showReadingIds by mutableStateOf<Set<String>>(emptySet())
        internal set

    var downloadCardDismissed by mutableStateOf(false)
        internal set

    fun speechKey(tagId: String): String = "photo-tag:$attachmentId:$tagId"

    fun speakingTagId(): String? {
        val active = audio?.speech?.activeMessage ?: return null
        val prefix = "photo-tag:$attachmentId:"
        return if (active.startsWith(prefix)) active.removePrefix(prefix) else null
    }

    fun toggleLabelsEnabled() {
        val next = !labelsEnabled
        labelsEnabled = next
        prefs.edit().putBoolean(PREF_PHOTO_LABELS_ENABLED, next).apply()
        if (!next) {
            selectedTagId = null
            peekingTagId = null
            stopPhotoSpeech()
        }
    }

    fun onTapPin(resolved: ResolvedPhotoTag) {
        val tagId = resolved.tag.id
        peekingTagId = null
        val speech = audio?.speech
        // SpeechPlayback exclusively speaks the conversation's practice voice. If the offline
        // translation pack is not yet installed and the label remains in another source language
        // (e.g., untranslated English while practicing Japanese), highlight the object without
        // feeding untranslated text into the wrong TTS voice.
        val canSpeakInTarget =
            resolved.targetTranslated || resolved.sourceLanguage == targetLanguage
        if (speech == null || !canSpeakInTarget) {
            selectedTagId = if (selectedTagId == tagId) null else tagId
            return
        }
        val key = speechKey(tagId)
        if (speech.activeMessage == key) {
            speech.stop()
            selectedTagId = null
            return
        }
        selectedTagId = tagId
        if (audio.enabled || audio.manualMessage != null) {
            audio.stopPlayback()
        }
        speech.showMutedVolumeControl()
        speech.toggle(key, listOf(SpeechSpan(resolved.targetText, targetLanguage)))
    }

    fun onTogglePeek(tagId: String) {
        if (peekingTagId == tagId) {
            peekingTagId = null
        } else {
            peekingTagId = tagId
            selectedTagId = tagId
        }
    }

    fun onToggleReading(tagId: String) {
        showReadingIds =
            if (tagId in showReadingIds) showReadingIds - tagId else showReadingIds + tagId
    }

    fun stopPhotoSpeech() {
        val speech = audio?.speech ?: return
        if (speech.activeMessage?.startsWith("photo-tag:$attachmentId:") == true) {
            speech.stop()
        }
    }
}

@Composable
internal fun rememberPhotoVisionOverlayState(
    attachmentId: String,
    vault: VaultStore?,
    targetLanguage: String,
    knownLanguage: String,
    translation: ConversationTranslation?,
    audio: ConversationAutoplay?,
): PhotoVisionOverlayState {
    val context = LocalContext.current
    return remember(attachmentId, vault, targetLanguage, knownLanguage, translation, audio) {
        PhotoVisionOverlayState(
            context = context,
            attachmentId = attachmentId,
            vault = vault,
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            translation = translation,
            audio = audio,
        )
    }
}

/**
 * Full-screen photo vision overlay rendering soft active bounding-box highlights, collision-free
 * floating tag pills, hold-to-peek meaning cards, and the dismissible on-demand pack prompt.
 */
@Composable
internal fun PhotoVisionViewportOverlay(
    state: PhotoVisionOverlayState,
    bitmap: Bitmap,
    viewport: PhotoViewportState,
    activeOcrBlocks: List<MergedOcrBlock> = emptyList(),
) {
    val context = LocalContext.current
    val app = context.applicationContext
    LaunchedEffect(app) { PhotoVisionStore.refreshInstalledState(app) }
    val storeRevision = PhotoVisionStore.revision
    val packState by PhotoVisionStore.stateFlow.collectAsState()
    val fullInstalled = packState is PhotoVisionPackState.Installed
    val requestDownload = rememberPhotoVisionDownloadRequester()

    DisposableEffect(state.attachmentId) { onDispose { state.stopPhotoSpeech() } }

    // Clear any accessibility-opened or held peek card when gestures or background taps occur.
    LaunchedEffect(viewport.gestureActive, viewport.backgroundTapRevision) {
        if (viewport.gestureActive || viewport.backgroundTapRevision > 0) {
            state.peekingTagId = null
        }
    }

    LaunchedEffect(
        state.labelsEnabled,
        bitmap,
        state.attachmentId,
        fullInstalled,
        storeRevision,
        state.targetLanguage,
        state.knownLanguage,
    ) {
        if (!state.labelsEnabled) {
            state.analyzing = false
            return@LaunchedEffect
        }
        val startedToken = PhotoVisionCache.currentDeletionToken()
        val cached =
            state.vault?.let { vault ->
                withContext(Dispatchers.IO) {
                    suspendRunCatching { PhotoVisionCache.read(vault, state.attachmentId) }
                        .getOrNull()
                }
            }
        if (cached != null) state.metadata = cached
        if (!PhotoVisionCache.needsUpgrade(cached, fullInstalled)) {
            state.analyzing = false
            return@LaunchedEffect
        }
        state.analyzing = true
        try {
            val (displayMeta, persistableMeta) =
                coroutineScope {
                    val ocrJob = async {
                        PhotoTextRecognizer.recognize(
                            bitmap = bitmap,
                            targetLanguage = state.targetLanguage,
                            knownLanguage = state.knownLanguage,
                            context = app,
                        )
                    }
                    if (!fullInstalled) {
                        val ocrMeta =
                            PhotoVisionMetadata(
                                engine = PhotoVisionMetadata.ENGINE_OCR_ONLY,
                                tags = ocrJob.await(),
                                generatedAtEpochMs = System.currentTimeMillis(),
                            )
                        ocrMeta to ocrMeta
                    } else {
                        val objJob = async { LocalPhotoVision.detectObjects(app, bitmap) }
                        val objResult = objJob.await()
                        val ocrTags = ocrJob.await()
                        when (objResult) {
                            is PhotoVisionDetectResult.Success -> {
                                val fullMeta =
                                    PhotoVisionMetadata(
                                        engine = PhotoVisionMetadata.ENGINE_FULL_VISION,
                                        tags = objResult.tags + ocrTags,
                                        generatedAtEpochMs = System.currentTimeMillis(),
                                    )
                                fullMeta to fullMeta
                            }
                            is PhotoVisionDetectResult.Failed,
                            is PhotoVisionDetectResult.Unavailable -> {
                                // Never poison the vault with an empty ENGINE_FULL_VISION entry on
                                // transient failure/OOM; display OCR transiently so reopening
                                // retries.
                                val transientMeta =
                                    if (cached != null && cached.tags.isNotEmpty()) cached
                                    else
                                        PhotoVisionMetadata(
                                            engine = PhotoVisionMetadata.ENGINE_OCR_ONLY,
                                            tags = ocrTags,
                                            generatedAtEpochMs = System.currentTimeMillis(),
                                        )
                                transientMeta to null
                            }
                        }
                    }
                }
            state.metadata = displayMeta
            if (persistableMeta != null) {
                state.vault?.let { vault ->
                    withContext(Dispatchers.IO) {
                        suspendRunCatching {
                            PhotoVisionCache.writeIfNotDeleted(
                                vault = vault,
                                attachmentId = state.attachmentId,
                                metadata = persistableMeta,
                                startedAtToken = startedToken,
                            )
                        }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            state.analyzing = false
        }
    }

    val translationRevision = state.translation?.modelRevision ?: 0
    LaunchedEffect(
        state.metadata,
        state.targetLanguage,
        state.knownLanguage,
        translationRevision,
    ) {
        val tags = state.metadata?.tags.orEmpty()
        val resolved =
            if (tags.isEmpty()) emptyList()
            else
                PhotoTagImmersion.resolve(
                    context = app,
                    tags = tags,
                    targetLanguage = state.targetLanguage,
                    knownLanguage = state.knownLanguage,
                    translator = state.translation?.translator,
                )
        state.resolvedTags = resolved
        val vault = state.vault
        if (resolved.isNotEmpty() && vault != null) {
            val token = PhotoVisionCache.currentDeletionToken()
            withContext(Dispatchers.IO) {
                if (PhotoVisionCache.currentDeletionToken() == token) {
                    suspendRunCatching {
                        EncounteredVocabStore.recordPhotoTags(
                            vault = vault,
                            attachmentId = state.attachmentId,
                            knownLanguage = state.knownLanguage,
                            targetLanguage = state.targetLanguage,
                            tags = resolved,
                        )
                    }
                }
            }
        }
    }

    val speakingTagId = state.speakingTagId()
    LaunchedEffect(state.selectedTagId, state.peekingTagId, speakingTagId) {
        if (state.selectedTagId != null && state.peekingTagId == null && speakingTagId == null) {
            delay(2_600L)
            state.selectedTagId = null
        }
    }

    val motionEnabled = rememberVipiMotionEnabled()
    val showDownloadPrompt = state.labelsEnabled && !fullInstalled && !state.downloadCardDismissed
    val promptVisible =
        showDownloadPrompt && viewport.chromeVisible && abs(viewport.dismissDragY) < 24f
    val dragFade = (1f - abs(viewport.dismissDragY) / 140f).coerceIn(0f, 1f)
    val overlayAlpha by
        animateFloatAsState(
            targetValue = if (state.labelsEnabled) dragFade else 0f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "PhotoVisionOverlayAlpha",
        )
    if (!state.labelsEnabled && overlayAlpha <= 0.01f) return

    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val sideInsetPx = with(density) { 16.dp.toPx() }
    val topSafePx = statusTopPx + with(density) { 74.dp.toPx() }
    val captionInsetPx =
        when {
            viewport.captionHeightPx > 0 ->
                viewport.captionHeightPx.toFloat() + with(density) { 12.dp.toPx() }
            viewport.hasCaption && viewport.chromeVisible ->
                navBottomPx + with(density) { 92.dp.toPx() }
            else -> navBottomPx + with(density) { 24.dp.toPx() }
        }
    val bottomSafePx = captionInsetPx + if (promptVisible) with(density) { 86.dp.toPx() } else 0f
    val containerW = viewport.containerSize.width.toFloat()
    val containerH = viewport.containerSize.height.toFloat()
    val safeBounds =
        ViewportRect(
            left = sideInsetPx,
            top = topSafePx,
            right = max(sideInsetPx + 1f, containerW - sideInsetPx),
            bottom = max(topSafePx + 1f, containerH - bottomSafePx),
        )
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

    val measuredSizes = remember(state.attachmentId) { mutableStateMapOf<String, IntSize>() }
    val spacingPx = with(density) { 8.dp.toPx() }
    val offscreenMarginPx = with(density) { 72.dp.toPx() }
    val defaultPillHeightPx = with(density) { 48.dp.toPx() }
    val minPillWidthPx = with(density) { 76.dp.toPx() }
    val maxPillWidthPx = with(density) { 184.dp.toPx() }
    val charWidthPx = with(density) { 8.dp.toPx() }
    val basePadWidthPx = with(density) { 36.dp.toPx() }

    val resolvedById = remember(state.resolvedTags) { state.resolvedTags.associateBy { it.tag.id } }
    val placedPins =
        if (activeOcrBlocks.isNotEmpty()) {
            val objectResolved = state.resolvedTags.filter { it.tag.kind == PhotoVisionKind.OBJECT }
            val measuredMap = objectResolved.associate { resolved ->
                val measured = measuredSizes[resolved.tag.id]
                val shown = resolved.displayText(resolved.tag.id in state.showReadingIds)
                val width =
                    measured?.width?.toFloat()?.takeIf { it > 0f }
                        ?: (shown.length * charWidthPx + basePadWidthPx).coerceIn(
                            minPillWidthPx,
                            maxPillWidthPx,
                        )
                val height = measured?.height?.toFloat()?.takeIf { it > 0f } ?: defaultPillHeightPx
                resolved.tag.id to (width to height)
            }
            PhotoTextOverlayLayout.resolveCoexistence(
                    blocks = activeOcrBlocks,
                    objectTags = objectResolved.map { it.tag },
                    transform = transform,
                    safeBounds = safeBounds,
                    pinSpacing = spacingPx,
                    measuredSizes = measuredMap,
                )
                .resolvedPins
        } else {
            val pinInputs =
                state.resolvedTags.map { resolved ->
                    val anchor = PhotoVisionLayout.mapAnchor(resolved.tag.anchor, transform)
                    val measured = measuredSizes[resolved.tag.id]
                    val shown = resolved.displayText(resolved.tag.id in state.showReadingIds)
                    val width =
                        measured?.width?.toFloat()?.takeIf { it > 0f }
                            ?: (shown.length * charWidthPx + basePadWidthPx).coerceIn(
                                minPillWidthPx,
                                maxPillWidthPx,
                            )
                    val height =
                        measured?.height?.toFloat()?.takeIf { it > 0f } ?: defaultPillHeightPx
                    PinLayoutInput(
                        id = resolved.tag.id,
                        anchorX = anchor.x,
                        anchorY = anchor.y,
                        width = width,
                        height = height,
                        priority = resolved.tag.score,
                    )
                }
            PhotoVisionLayout.resolvePinLayout(
                items = pinInputs,
                safeBounds = safeBounds,
                spacing = spacingPx,
                excludeOffscreen = viewport.scale > 1.05f,
                offscreenMargin = offscreenMarginPx,
            )
        }

    val activeHighlightId = state.peekingTagId ?: speakingTagId ?: state.selectedTagId
    val activeHighlightTag = activeHighlightId?.let { resolvedById[it] }
    val accentColor = MaterialTheme.colorScheme.primary
    val promptBottomPaddingDp =
        with(density) {
            if (viewport.captionHeightPx > 0) viewport.captionHeightPx.toDp() + 10.dp
            else
                navBottomPx.toDp() +
                    if (viewport.hasCaption && viewport.chromeVisible) 84.dp else 18.dp
        }

    Box(Modifier.fillMaxSize().graphicsLayer { alpha = overlayAlpha }) {
        Canvas(Modifier.fillMaxSize()) {
            if (activeHighlightTag != null) {
                val boxRect = PhotoVisionLayout.mapBox(activeHighlightTag.tag.bbox, transform)
                val left = max(0f, boxRect.left)
                val top = max(0f, boxRect.top)
                val right = min(size.width, boxRect.right)
                val bottom = min(size.height, boxRect.bottom)
                val rectW = right - left
                val rectH = bottom - top
                if (rectW > 4f && rectH > 4f) {
                    val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.11f),
                        topLeft = Offset(left, top),
                        size = Size(rectW, rectH),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.88f),
                        topLeft = Offset(left, top),
                        size = Size(rectW, rectH),
                        cornerRadius = corner,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            val visualHalfHCap = 15.dp.toPx()
            for (pin in placedPins) {
                if (!pin.nudged) continue
                val anchor = Offset(pin.anchorX, pin.anchorY)
                if (anchor.x !in 0f..size.width || anchor.y !in 0f..size.height) continue
                val dx = pin.anchorX - pin.centerX
                val dy = pin.anchorY - pin.centerY
                val halfW = pin.width * 0.5f
                val halfH = min(pin.height * 0.5f, visualHalfHCap)
                val tx = if (abs(dx) > 0.01f) halfW / abs(dx) else Float.POSITIVE_INFINITY
                val ty = if (abs(dy) > 0.01f) halfH / abs(dy) else Float.POSITIVE_INFINITY
                val t = min(tx, ty)
                if (t < 1f) {
                    val edgeEnd = Offset(pin.centerX + dx * t, pin.centerY + dy * t)
                    drawLine(
                        color = Color(0x55000000),
                        start = anchor,
                        end = edgeEnd,
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.72f),
                        start = anchor,
                        end = edgeEnd,
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(color = Color(0xAA141418), radius = 4.5.dp.toPx(), center = anchor)
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = 2.5.dp.toPx(),
                    center = anchor,
                )
            }
        }

        placedPins.forEachIndexed { index, pin ->
            val resolved = resolvedById[pin.id] ?: return@forEachIndexed
            key(pin.id) {
                PhotoVisionFloatingPin(
                    pin = pin,
                    resolved = resolved,
                    showReading = pin.id in state.showReadingIds,
                    active = activeHighlightId == pin.id,
                    speaking = speakingTagId == pin.id,
                    pinIndex = index,
                    peeking = state.peekingTagId == pin.id,
                    motionEnabled = motionEnabled,
                    onMeasured = { measuredSizes[pin.id] = it },
                    onTap = { state.onTapPin(resolved) },
                    onPeekStart = {
                        state.peekingTagId = pin.id
                        state.selectedTagId = pin.id
                    },
                    onPeekEnd = { if (state.peekingTagId == pin.id) state.peekingTagId = null },
                    onTogglePeek = { state.onTogglePeek(pin.id) },
                    onToggleReading = { state.onToggleReading(pin.id) },
                )
            }
        }

        val peekPin = state.peekingTagId?.let { id -> placedPins.firstOrNull { it.id == id } }
        val peekResolved = state.peekingTagId?.let { resolvedById[it] }
        var lastPeekPair by
            remember(state.attachmentId) {
                mutableStateOf<Pair<ResolvedPinLayout, ResolvedPhotoTag>?>(null)
            }
        val activePeek =
            if (peekPin != null && peekResolved != null) peekPin to peekResolved else null
        if (activePeek != null) lastPeekPair = activePeek
        val displayPeek = activePeek ?: lastPeekPair
        if (displayPeek != null) {
            PhotoVisionPeekCard(
                visible = activePeek != null,
                pin = displayPeek.first,
                resolved = displayPeek.second,
                containerWidthPx = containerW,
                safeTopPx = topSafePx,
                safeBottomPx = safeBounds.bottom,
                motionEnabled = motionEnabled,
                onDismiss = { state.peekingTagId = null },
            )
        }

        AnimatedVisibility(
            visible = promptVisible,
            enter =
                if (motionEnabled) {
                    scaleIn(VipiMotion.snappySpec(true), initialScale = 0.92f) +
                        fadeIn(VipiMotion.InkCrossfade)
                } else {
                    fadeIn(VipiMotion.ReducedFade)
                },
            exit =
                if (motionEnabled) {
                    scaleOut(VipiMotion.exitFastSpec(true), targetScale = 0.94f) +
                        fadeOut(VipiMotion.exitFastSpec(true))
                } else {
                    fadeOut(VipiMotion.ReducedFade)
                },
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = promptBottomPaddingDp),
        ) {
            PhotoVisionDownloadPromptCard(
                packState = packState,
                onDownload = requestDownload,
                onCancel = { PhotoVisionStore.cancelDownload() },
                onDismiss = { state.downloadCardDismissed = true },
            )
        }
    }
}
