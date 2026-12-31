package co.fallsoft.vipi.immersion

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.EmbeddedMessageVerticalPadding
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.readings.FullMessageReadingFailure
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun FullMessageBubble(
    text: String,
    id: String,
    translation: ConversationTranslation,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay,
    accessibilityContext: String? = null,
    previewOriginal: Boolean = false,
    lesson: FullMessageTranslation? = null,
    horizontalPadding: Dp = 15.dp,
    topPadding: Dp = EmbeddedMessageVerticalPadding,
    bottomPadding: Dp = EmbeddedMessageVerticalPadding,
    metadata: @Composable () -> Unit,
) {
    val visibleTextPx = with(LocalDensity.current) { 12.dp.toPx() }
    val speech = audio.speech
    val state = translation.state(id, text)
    val value = lesson ?: state?.value
    // Mounted rows remember the two prepared faces. Nothing here schedules
    // translation or audio, and disposing the row releases its presentation.
    val prepared =
        remember(gestures, id, text, translation.source, translation.target) {
            mutableStateMapOf<ImmersionMode, FullMessageTranslation>()
        }
    var lastReadyMode by
        remember(gestures, id, text, translation.source, translation.target) {
            mutableStateOf(translation.mode)
        }
    SideEffect {
        if (value != null) {
            if (prepared.values.any { it.inputLanguage != value.inputLanguage }) {
                prepared.clear()
            }
            prepared[value.mode] = value
            lastReadyMode = value.mode
        }
    }
    val readingUnavailable = value?.readingStatus == FullMessageReadingStatus.UNAVAILABLE
    val showReadingFailure = readingUnavailable && !gestures.meaning && !gestures.nativeScript
    val palette = vipiPalette()
    val ink = palette.ink.toArgb()
    val activityColor = palette.spokenFill
    val spokenInk = palette.spokenInk.toArgb()
    val wordColor = palette.practiceFill.toArgb()
    val wordInk = palette.practiceInk.toArgb()
    var isVisibleInViewport by remember { mutableStateOf(false) }
    LaunchedEffect(
        translation,
        id,
        text,
        lesson,
        translation.modelRevision,
        translation.overrideRevision,
        isVisibleInViewport,
    ) {
        if (
            lesson == null &&
                (isVisibleInViewport ||
                    translation.modelRevision > 0 ||
                    translation.overrideRevision > 0)
        ) {
            translation.enqueue(id, text)
        }
    }
    LaunchedEffect(translation, id, text, lesson, translation.overrideRevision) {
        if (lesson == null) translation.enqueue(id, text)
    }
    val targetMode =
        if (value != null || translation.mode in prepared) translation.mode else lastReadyMode
    val shallow =
        value?.takeIf { it.mode == ImmersionMode.NEW_WORD } ?: prepared[ImmersionMode.NEW_WORD]
    val deep =
        value?.takeIf { it.mode == ImmersionMode.FULL_MESSAGES }
            ?: prepared[ImmersionMode.FULL_MESSAGES]
    val motionEnabled = rememberVipiMotionEnabled()
    val paired = shallow != null && deep != null
    val animateMode = paired && motionEnabled
    val targetDepth = if (targetMode == ImmersionMode.FULL_MESSAGES) 1f else 0f
    val depth =
        animateFloatAsState(
            targetDepth,
            animationSpec =
                if (animateMode) tween(VipiMotion.INK_CROSSFADE_MS, easing = LinearEasing)
                else snap(),
            label = "Immersion paragraph",
        )
    val showDeep by remember { derivedStateOf { depth.value >= .5f } }
    val travelling by
        remember(animateMode, targetDepth) {
            derivedStateOf { animateMode && depth.value != targetDepth }
        }
    val face =
        if (paired) {
            if (showDeep) deep else shallow
        } else value ?: prepared[targetMode]
    val alternateReading =
        face?.practiceReading?.let { it.isNotBlank() && it != face.practiceText } == true
    val canPlaySingleWord =
        remember(text, translation.target) {
            MessageSpeech.lexicalRanges(text, translation.target).size == 1
        }
    val canPlayFace = face?.words?.isEmpty() != true || canPlaySingleWord
    var textViewRef by remember { mutableStateOf<FullMessageTextView?>(null) }
    val play by rememberUpdatedState {
        dispatchBubbleTap(
            id = id,
            text = text,
            state = state,
            translation = translation,
            canPlayFace = canPlayFace,
            face = face,
            audio = audio,
            focusedWordIndex = null,
            onTapToHearLearned = gestures.onTapToHearLearned,
        )
    }
    val playAt by rememberUpdatedState { position: Offset ->
        dispatchBubbleTap(
            id = id,
            text = text,
            state = state,
            translation = translation,
            canPlayFace = canPlayFace,
            face = face,
            audio = audio,
            focusedWordIndex =
                resolveTappedWordIndex(
                    face = face,
                    gestures = gestures,
                    previewOriginal = previewOriginal,
                    textViewRef = textViewRef,
                    position = position,
                ),
            onTapToHearLearned = gestures.onTapToHearLearned,
        )
    }
    LaunchedEffect(isVisibleInViewport, face, speech.state, lesson, gestures.meaning) {
        if (
            lesson == null &&
                isVisibleInViewport &&
                !gestures.meaning &&
                face != null &&
                canPlayFace &&
                speech is SpeechPlayback &&
                speech.state == SpeechState.READY
        ) {
            speech.prewarm(id, face)
        }
    }
    val switchLanguage =
        if (lesson == null && translation.source != translation.target) {
            { translation.toggleInputLanguage(id, text) }
        } else {
            null
        }
    // Readings complete independently of stable paragraph geometry. Bounds
    // registration must never be the only trigger for action availability.
    SideEffect {
        gestures.mode = translation.mode
        gestures.onExemptGesture =
            translation.quota?.let { controller ->
                { evt -> controller.recordExemptInteraction(evt) }
            }
        gestures.readingAvailable(id, alternateReading)
        gestures.languageToggle(id, if (!alternateReading) switchLanguage else null)
        gestures.translated(
            id,
            face != null &&
                ((if (gestures.nativeScript) face.practiceText
                else face.practiceReading ?: face.practiceText) != face.meaningText ||
                    face.meaningText != face.original),
        )
    }
    DisposableEffect(gestures, translation, id, text) {
        translation.retain(id, text)
        onDispose { translation.release(id, text) }
    }
    DisposableEffect(gestures, id) { onDispose { gestures.remove(id) } }
    val isPressed =
        gestures.pressedMessageId == id &&
            !gestures.held &&
            gestures.actions.active != id &&
            gestures.actions.overlay?.id != id
    val pressScale by
        animateFloatAsState(
            targetValue = if (isPressed && motionEnabled) 0.985f else 1f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "Immersion press scale",
        )
    val pressTintAlpha by
        animateFloatAsState(
            targetValue = if (isPressed) 0.06f else 0f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "Immersion press tint",
        )
    val activeMirrorHighlight = voiceMirrorInlineHighlight(id)
    val mirrorWordStatuses = activeMirrorHighlight?.feedback?.wordStatuses.orEmpty()
    val isDarkPalette = palette.canvas.luminance() < 0.5f
    var textLayoutRevision by remember(id) { mutableIntStateOf(0) }
    val sweepProgress = remember(id) { Animatable(1f) }
    LaunchedEffect(activeMirrorHighlight, motionEnabled) {
        if (activeMirrorHighlight == null || !motionEnabled) {
            sweepProgress.snapTo(1f)
        } else {
            sweepProgress.snapTo(0f)
            sweepProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            )
        }
    }
    Box(Modifier.widthIn(max = 520.dp)) {
        Column(
            Modifier.widthIn(max = 520.dp)
                .registerViewportSpeech(
                    id = id,
                    text = face?.practiceText ?: text,
                    language = face?.practiceLanguage ?: translation.target,
                    readingHint = face?.practiceReading,
                    onReplay = { play() },
                )
                .onGloballyPositioned {
                    gestures.registerAt(id, it.boundsInWindow()) { tapPos -> playAt(tapPos) }
                }
                .graphicsLayer {
                    if (pressScale != 1f) {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (pressTintAlpha > 0.001f) {
                        drawRect(palette.ink.copy(alpha = pressTintAlpha))
                    }
                    if (speech.activeMessage == id || audio.manualMessage == id)
                        drawLine(
                            activityColor,
                            Offset(15.dp.toPx(), size.height - 4.dp.toPx()),
                            Offset(size.width - 15.dp.toPx(), size.height - 4.dp.toPx()),
                            2.dp.toPx(),
                        )
                }
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = topPadding,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val showingMeaning = gestures.meaning || previewOriginal
            val showingScript = gestures.nativeScript
            val animateMeaning = motionEnabled && face != null && !previewOriginal
            val meaningDepth by
                animateFloatAsState(
                    targetValue = if (showingMeaning) 1f else 0f,
                    animationSpec =
                        if (animateMeaning)
                            tween(VipiMotion.INK_CROSSFADE_MS, easing = LinearEasing)
                        else snap(),
                    label = "Immersion meaning",
                )
            val animateScript = motionEnabled && alternateReading
            val scriptDepth by
                animateFloatAsState(
                    targetValue = if (showingScript) 1f else 0f,
                    animationSpec =
                        if (animateScript) tween(VipiMotion.INK_CROSSFADE_MS, easing = LinearEasing)
                        else snap(),
                    label = "Immersion script",
                )
            val shownMeaning = if (animateMeaning) meaningDepth >= 0.5f else showingMeaning
            val shownScript = if (animateScript) scriptDepth >= 0.5f else showingScript
            val vocabRevision = EncounteredVocabStore.revision
            var encounterCounts by
                remember(translation, face, vocabRevision) {
                    mutableStateOf<Map<Pair<String, String>, Int>>(emptyMap())
                }
            LaunchedEffect(translation, face, vocabRevision) {
                val words = face?.words.orEmpty()
                encounterCounts =
                    if (face == null || words.isEmpty()) emptyMap()
                    else {
                        val keys = words.flatMap { w ->
                            listOf(
                                face.practiceLanguage to
                                    IncrementalWords.normalized(w.target, face.practiceLanguage),
                                face.inputLanguage to
                                    (w.vocabularyKey
                                        ?: IncrementalWords.normalized(
                                            w.source,
                                            face.inputLanguage,
                                        )),
                            )
                        }
                        withContext(Dispatchers.IO) { translation.vocabulary.encounterCounts(keys) }
                    }
            }
            fun encounterCountFor(word: WordReplacement): Int {
                val f = face ?: return 0
                val targetCount =
                    encounterCounts[
                        f.practiceLanguage to
                            IncrementalWords.normalized(word.target, f.practiceLanguage)] ?: 0
                val sourceKey =
                    word.vocabularyKey ?: IncrementalWords.normalized(word.source, f.inputLanguage)
                val sourceCount = encounterCounts[f.inputLanguage to sourceKey] ?: 0
                return maxOf(targetCount, sourceCount)
            }
            val faceWords = face?.words
            val restingWords =
                remember(face, faceWords, encounterCounts) {
                    faceWords?.map { w ->
                        if (SpacedExposureScorer.shouldShowAutomaticReading(encounterCountFor(w))) w
                        else w.copy(reading = null)
                    }
                }
            val restingHasReading =
                restingWords?.any { it.reading != null && it.reading != it.target } == true
            val restingPracticeText =
                remember(face, restingWords, restingHasReading) {
                    if (face == null || restingWords == null) {
                        face?.practiceReading ?: face?.practiceText
                    } else if (restingHasReading) {
                        WordReplacement.compose(face.original, restingWords, reading = true)
                    } else {
                        face.practiceText
                    }
                }
            val allWordsGraduated =
                faceWords?.isNotEmpty() == true &&
                    faceWords.all {
                        SpacedExposureScorer.isFamiliarityGraduated(encounterCountFor(it))
                    }
            val displayed =
                when {
                    face == null -> text
                    previewOriginal -> text
                    shownMeaning -> face.meaningText
                    shownScript ->
                        if (allWordsGraduated && alternateReading) {
                            face.practiceReading
                        } else {
                            face.practiceText
                        }
                    else -> restingPracticeText ?: face.practiceText
                }
            val faces =
                remember(face, travelling, shallow, deep, restingPracticeText) {
                    // Grow before swapping in a longer paragraph; shrink once a shorter
                    // face is readable. Use actual script and reading metrics in both.
                    val candidates =
                        if (travelling) listOfNotNull(shallow, deep) else listOfNotNull(face)
                    (candidates.flatMap {
                            listOfNotNull(it.practiceText, it.meaningText, it.practiceReading)
                        } + listOfNotNull(restingPracticeText))
                        .distinct()
                        .ifEmpty { listOf(text) }
                }
            AndroidView(
                factory = {
                    FullMessageTextView(it).also { tv ->
                        tv.onLayoutReady = { textLayoutRevision++ }
                        textViewRef = tv
                    }
                },
                modifier =
                    Modifier.drawBehind {
                            // Read layout revision so strokes appear on the first laid-out frame.
                            textLayoutRevision
                            val tv = textViewRef
                            if (tv != null && mirrorWordStatuses.isNotEmpty()) {
                                val runs = tv.computeVoiceMirrorRuns(mirrorWordStatuses)
                                for (run in runs) {
                                    drawHandmadeHighlighterStroke(
                                        rect = run.rect,
                                        seed = run.seed,
                                        kind = run.kind,
                                        isDark = isDarkPalette,
                                        revealProgress = sweepProgress.value,
                                    )
                                }
                            }
                        }
                        .onGloballyPositioned {
                            val clipped = it.boundsInWindow()
                            val visible =
                                clipped.width > 0 &&
                                    clipped.height > 0 &&
                                    clipped.height >= minOf(it.size.height.toFloat(), visibleTextPx)
                            isVisibleInViewport = visible
                            gestures.visible(id, visible)
                        }
                        .animateContentSize(animationSpec = if (animateMode) tween(100) else snap())
                        .graphicsLayer {
                            val modeDip =
                                if (animateMode && !showingMeaning)
                                    .72f + .28f * abs(2f * depth.value - 1f)
                                else 1f
                            val meaningDip =
                                if (animateMeaning) .64f + .36f * abs(2f * meaningDepth - 1f)
                                else 1f
                            val scriptDip =
                                if (animateScript) .68f + .32f * abs(2f * scriptDepth - 1f) else 1f
                            alpha = minOf(modeDip, meaningDip, scriptDip)
                        },
                update = { view ->
                    view.play = play.takeIf { canPlayFace }
                    view.fullMode = (face?.mode ?: translation.mode) == ImmersionMode.FULL_MESSAGES
                    view.showingNativeScript = shownScript
                    view.readingUnavailable = showReadingFailure
                    view.playing = speech.activeMessage == id || audio.manualMessage == id
                    view.reveal = { gestures.showOriginal(byTouch = false) }
                    view.practice = {
                        gestures.accessibilityMeaning = false
                        gestures.endTouchHold()
                    }
                    view.script = if (alternateReading) ({ gestures.toggleScript() }) else null
                    view.switchLanguage = if (!alternateReading) switchLanguage else null
                    view.onLongClick = gestures.actions.actionFor(id)
                    val activeWords =
                        when {
                            shownMeaning || faceWords == null -> emptyList()
                            shownScript && allWordsGraduated -> faceWords
                            shownScript -> faceWords.map { it.copy(reading = null) }
                            else -> restingWords.orEmpty()
                        }
                    val activeUsesReading = activeWords.any {
                        it.reading != null && it.reading != it.target
                    }
                    val highlights =
                        WordReplacement.ranges(activeWords, reading = activeUsesReading)
                    val highlightColors = activeWords.map { word ->
                        val alpha = SpacedExposureScorer.highlightAlpha(encounterCountFor(word))
                        if (alpha < 1f) {
                            palette.practiceFill
                                .copy(alpha = palette.practiceFill.alpha * alpha)
                                .toArgb() to ink
                        } else {
                            wordColor to wordInk
                        }
                    }
                    val word =
                        if (
                            !shownMeaning &&
                                speech.activeMessage == id &&
                                audio.speakingFace == face
                        )
                            speech.playingWord
                        else null
                    val spoken =
                        if (displayed == face?.practiceText || !alternateReading) word?.script
                        else word?.reading
                    val dominantLanguage =
                        when {
                            face == null || previewOriginal || shownMeaning ->
                                face?.inputLanguage ?: translation.source
                            face.mode == ImmersionMode.FULL_MESSAGES -> face.practiceLanguage
                            else -> face.inputLanguage
                        }
                    val practiceLanguage =
                        if (face != null && !previewOriginal && !shownMeaning) face.practiceLanguage
                        else null
                    view.bind(
                        displayed,
                        text,
                        faces,
                        ink,
                        accessibilityContext,
                        highlights,
                        wordColor,
                        spoken,
                        activityColor.toArgb(),
                        spokenInk,
                        wordInk,
                        highlightColors,
                        dominantLanguage = dominantLanguage,
                        practiceLanguage = practiceLanguage,
                    )
                    view.bindVoiceMirrorHighlight(mirrorWordStatuses, isDarkPalette)
                },
            )

            if (value == null) {
                UnresolvedTranslationStatus(translation, state, id, text)
            }
            if (readingUnavailable) {
                val retryable = value.readingFailure == FullMessageReadingFailure.PRODUCER_FAILURE
                var autoRetriedReading by remember(id) { mutableStateOf(false) }
                LaunchedEffect(readingUnavailable, retryable, id) {
                    if (retryable && !autoRetriedReading) {
                        autoRetriedReading = true
                        delay(2_000L)
                        translation.enqueue(id, text, retry = true)
                    }
                }
            }
            Row(
                Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                metadata()
            }
        }
    }
}

@Composable
private fun UnresolvedTranslationStatus(
    translation: ConversationTranslation,
    state: MessageTranslationState?,
    id: String,
    text: String,
) {
    if (state?.phase == MessageTranslationPhase.QUOTA_PAUSED) {
        val controller = translation.quota
        if (controller != null && controller.checkoutDismissedInPauseWave) {
            QuotaPausedBubbleChip(
                itemId = id,
                onClick = {
                    controller.onExplicitIntentOnPaused(id, bypassPauseWaveSuppression = true)
                },
            )
        }
        return
    }
    if (translation.downloadingModels) {
        Text(
            text = stringResource(R.string.translation_downloading_status),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("translation-downloading-status"),
        )
        return
    }
    if (state?.phase == MessageTranslationPhase.FAILED) {
        var autoRetried by remember(id, translation.mode) { mutableStateOf(false) }
        LaunchedEffect(state.phase, id, translation.mode) {
            if (!autoRetried) {
                autoRetried = true
                delay(1_500L)
                translation.enqueue(id, text, retry = true)
            }
        }
        if (autoRetried) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier =
                    Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.try_again),
                        ) {
                            translation.enqueue(id, text, retry = true)
                        }
                        .padding(vertical = 2.dp)
                        .testTag("translation-retry-chip"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.try_again),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                )
            }
        }
    }
}

private fun resolveTappedWordIndex(
    face: FullMessageTranslation?,
    gestures: FullMessageGestures,
    previewOriginal: Boolean,
    textViewRef: FullMessageTextView?,
    position: Offset,
): Int? {
    val activeWords = face?.words
    if (
        face == null ||
            face.mode != ImmersionMode.NEW_WORD ||
            gestures.meaning ||
            previewOriginal ||
            activeWords == null ||
            activeWords.size < 2
    ) {
        return null
    }
    return textViewRef?.highlightedWordIndexAtWindow(position.x, position.y)?.takeIf {
        it in activeWords.indices
    }
}

private fun dispatchBubbleTap(
    id: String,
    text: String,
    state: MessageTranslationState?,
    translation: ConversationTranslation,
    canPlayFace: Boolean,
    face: FullMessageTranslation?,
    audio: ConversationAutoplay,
    focusedWordIndex: Int?,
    onTapToHearLearned: (() -> Unit)? = null,
) {
    if (state?.phase == MessageTranslationPhase.QUOTA_PAUSED && translation.quota != null) {
        translation.quota.onExplicitIntentOnPaused(id)
        return
    }
    if (canPlayFace) {
        onTapToHearLearned?.invoke()
        translation.quota?.recordExemptInteraction(
            ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP,
            id,
        )
        audio.manual(id, text, face, focusedWordIndex = focusedWordIndex)
    }
}
