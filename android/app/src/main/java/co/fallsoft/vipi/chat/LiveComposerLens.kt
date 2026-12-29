package co.fallsoft.vipi.chat

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.ArabicTypography
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionBidiText
import co.fallsoft.vipi.immersion.LiveComposerLensPolicy
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.immersion.LiveComposerLensState
import co.fallsoft.vipi.immersion.LiveDraftTranslation
import co.fallsoft.vipi.immersion.PronunciationWordTokenizer
import co.fallsoft.vipi.immersion.previewLiveDraft
import co.fallsoft.vipi.pronunciation.ResolvedConversationalPhrase
import co.fallsoft.vipi.pronunciation.StudioPhraseResolver
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val COMPOSER_LENS_SPEECH_KEY = "__composer_lens_preview__"

/**
 * Debounced on-device translation controller for the single-surface composer lens. Never mutates
 * drafts or vocabulary while typing, cancels stale work on any edit, and hands off a warmed
 * translation on send.
 */
@Stable
internal class LiveComposerLensController(
    private val scope: CoroutineScope,
    private var isPairReady: suspend () -> Boolean,
    private var resolvePreview: suspend (String) -> LiveDraftTranslation?,
    private val debounceMs: Long = LiveComposerLensPolicy.IDLE_DELAY_MS,
) {
    var state by mutableStateOf(LiveComposerLensState())
        private set

    var pinnedTeleprompter by mutableStateOf<VoiceTeleprompterSnapshot?>(null)
        private set

    internal var onStartVoiceTeleprompter: (() -> Unit)? = null

    private var lastPrepared: FullMessageTranslation? = null
    private var pendingJob: Job? = null
    private var pendingText: String? = null
    private var readinessJob: Job? = null
    private var generation = 0L
    private var closed = false

    fun updateProviders(
        isPairReady: suspend () -> Boolean,
        resolvePreview: suspend (String) -> LiveDraftTranslation?,
    ) {
        this.isPairReady = isPairReady
        this.resolvePreview = resolvePreview
    }

    fun refreshReadiness() {
        if (closed) return
        readinessJob?.cancel()
        readinessJob = scope.launch {
            val ready =
                try {
                    isPairReady()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (closed) return@launch
            val updated = state.onPairReadyChanged(ready)
            state = updated
            if (!ready) {
                lastPrepared = null
                cancelPending()
            } else if (updated.canEnterLens && updated.preview == null) {
                scheduleResolution(updated.text)
            }
        }
    }

    fun onTranslationContextChanged() {
        if (closed) return
        lastPrepared = null
        cancelPending()
        state = state.onContextInvalidated()
        refreshReadiness()
    }

    fun onEditorChanged(
        nextText: String,
        selectionCollapsed: Boolean,
        cursorAtEnd: Boolean,
    ) {
        if (closed) return
        val previous = state
        val updated = previous.onEditorChanged(nextText, selectionCollapsed, cursorAtEnd)
        state = updated
        if (nextText != previous.text || !updated.canEnterLens) {
            lastPrepared = null
            cancelPending()
        }
        if (updated.canEnterLens && (nextText != previous.text || updated.preview == null)) {
            scheduleResolution(updated.text)
        }
    }

    fun onTapToReveal() {
        if (closed) return
        lastPrepared = null
        cancelPending()
        state = state.onTapToReveal()
    }

    fun pinCurrentPreviewForVoiceTeleprompter(): VoiceTeleprompterSnapshot? {
        val currentPreview = state.preview ?: return null
        val targetText =
            lastPrepared?.practiceText?.takeIf { it.isNotBlank() } ?: currentPreview.spokenText
        val direction =
            if (currentPreview.isReverseMeaning) {
                LiveComposerLensPolicy.LensDirection.BACK_TRANSLATION_MIRROR
            } else {
                LiveComposerLensPolicy.LensDirection.FORWARD_TO_TARGET
            }
        if (
            direction != LiveComposerLensPolicy.LensDirection.FORWARD_TO_TARGET ||
                targetText.isBlank() ||
                !LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                    lensVisible = true,
                    holdingVoiceCapture = true,
                    direction = direction,
                )
        ) {
            return null
        }
        val snapshot =
            VoiceTeleprompterSnapshot(
                targetText = targetText,
                readingGuide = lastPrepared?.practiceReading,
                targetLanguage = currentPreview.spokenLanguage,
                isReverseMeaningCheck = currentPreview.isReverseMeaning,
            )
        pinnedTeleprompter = snapshot
        return snapshot
    }

    fun dismissVoiceTeleprompter() {
        pinnedTeleprompter = null
    }

    fun consumePreparedForSend(draftText: String): FullMessageTranslation? = lastPrepared?.takeIf {
        it.original == draftText
    }

    fun close() {
        closed = true
        readinessJob?.cancel()
        readinessJob = null
        cancelPending()
        lastPrepared = null
        pinnedTeleprompter = null
    }

    private fun cancelPending() {
        generation++
        pendingText = null
        pendingJob?.cancel()
        pendingJob = null
    }

    private fun scheduleResolution(draftText: String) {
        if (closed) return
        if (pendingJob?.isActive == true && pendingText == draftText) return
        cancelPending()
        val token = ++generation
        pendingText = draftText
        pendingJob = scope.launch {
            delay(debounceMs)
            val resolved =
                try {
                    resolvePreview(draftText)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            if (closed || token != generation) return@launch
            pendingText = null
            if (state.text == draftText && state.canEnterLens) {
                val nextState = state.onPreviewResolved(resolved?.preview)
                state = nextState
                lastPrepared = if (nextState.lensVisible) resolved?.prepared else null
            }
        }
    }
}

@Composable
internal fun rememberLiveComposerLensController(
    conversationKey: Any?,
    translation: ConversationTranslation?,
): LiveComposerLensController {
    val scope = rememberCoroutineScope()
    val currentTranslation by rememberUpdatedState(translation)
    val controller =
        remember(conversationKey) {
            LiveComposerLensController(
                scope = scope,
                isPairReady = {
                    val owner = currentTranslation ?: return@LiveComposerLensController false
                    owner.translator.isReady(owner.source, owner.target) ||
                        owner.translator.isReady(owner.target, owner.source)
                },
                resolvePreview = { draft ->
                    currentTranslation?.previewLiveDraft(draft)
                },
            )
        }
    LaunchedEffect(
        controller,
        translation,
        translation?.source,
        translation?.target,
        translation?.mode,
        translation?.modelRevision,
    ) {
        controller.updateProviders(
            isPairReady = {
                val owner = currentTranslation ?: return@updateProviders false
                owner.translator.isReady(owner.source, owner.target) ||
                    owner.translator.isReady(owner.target, owner.source)
            },
            resolvePreview = { draft ->
                currentTranslation?.previewLiveDraft(draft)
            },
        )
        controller.onTranslationContextChanged()
    }
    DisposableEffect(controller) { onDispose { controller.close() } }
    return controller
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiveComposerLensInput(
    text: String,
    onTextChange: (String) -> Unit,
    controller: LiveComposerLensController,
    speech: ConversationSpeech?,
    speechTarget: String,
    modifier: Modifier = Modifier,
    conversationKey: Any? = Unit,
    canAcceptText: (String) -> Boolean = { true },
    onRejectedTextChange: () -> Unit = {},
    onBeforeSpeak: () -> Unit = {},
    enabled: Boolean = true,
    placeholder: @Composable () -> Unit,
    textStyle: TextStyle =
        MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    maxLines: Int = 6,
    shape: Shape = RoundedCornerShape(24.dp),
    colors: TextFieldColors = vipiTextFieldColors(),
    practiceInkColor: Color = vipiPalette().practiceInk,
    practiceTintColor: Color = vipiPalette().practiceFill,
    highlightFillColor: Color = vipiPalette().practiceFill.copy(alpha = 0.55f),
    speakerActiveColor: Color = vipiPalette().action,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val interactionSource = remember(conversationKey) { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    var fieldValueState by
        remember(conversationKey) {
            mutableStateOf(TextFieldValue(text = text, selection = TextRange(text.length)))
        }
    var lastCommittedText by remember(conversationKey) { mutableStateOf(text) }

    val currentTextFieldValue =
        if (text != lastCommittedText) {
            TextFieldValue(text = text, selection = TextRange(text.length))
        } else if (fieldValueState.text == text) {
            fieldValueState
        } else {
            fieldValueState.copy(
                text = text,
                selection =
                    TextRange(
                        fieldValueState.selection.start.coerceIn(0, text.length),
                        fieldValueState.selection.end.coerceIn(0, text.length),
                    ),
                composition = null,
            )
        }
    SideEffect {
        if (text != lastCommittedText) {
            lastCommittedText = text
            fieldValueState = currentTextFieldValue
        }
    }

    LaunchedEffect(controller, text) {
        if (text.isEmpty() && speech?.activeMessage == COMPOSER_LENS_SPEECH_KEY) {
            speech.stop()
        }
        val sel = currentTextFieldValue.selection
        controller.onEditorChanged(
            nextText = text,
            selectionCollapsed = sel.collapsed,
            cursorAtEnd = sel.collapsed && sel.end == text.length,
        )
    }

    val lensState = controller.state
    val lensVisible = lensState.lensVisible && lensState.text == text
    val activePreview = if (lensVisible) lensState.preview else null

    val (displayedPreview, effectiveLensAlpha) =
        rememberDisplayedLensPreview(
            conversationKey = conversationKey,
            text = text,
            lensVisible = lensVisible,
            activePreview = activePreview,
            motionEnabled = motionEnabled,
        )
    val effectiveEditorAlpha = 1f - effectiveLensAlpha

    DisposableEffect(speech) {
        onDispose {
            if (speech?.activeMessage?.startsWith(COMPOSER_LENS_SPEECH_KEY) == true) {
                speech.stop()
            }
        }
    }

    val selectedConversationalPhrase =
        remember(currentTextFieldValue.text, currentTextFieldValue.selection, speechTarget) {
            resolveComposerSelectedPhrase(
                text = currentTextFieldValue.text,
                selection = currentTextFieldValue.selection,
                speechTarget = speechTarget,
            )
        }
    val speechReady =
        speech != null &&
            speech.state in setOf(SpeechState.READY, SpeechState.RENDERING, SpeechState.PLAYING)
    val speechAvailable =
        speechReady &&
            activePreview != null &&
            activePreview.spokenLanguage == speechTarget &&
            activePreview.spokenText.isNotBlank()
    val selectionSpeechAvailable =
        speechReady && !lensVisible && selectedConversationalPhrase != null
    val showSpeaker = (lensVisible && speechAvailable) || selectionSpeechAvailable
    val teleprompterAction = controller.onStartVoiceTeleprompter
    val showSayIt =
        lensVisible &&
            activePreview != null &&
            !activePreview.isReverseMeaning &&
            activePreview.spokenText.isNotBlank() &&
            teleprompterAction != null &&
            LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                lensVisible = true,
                holdingVoiceCapture = true,
                direction = LiveComposerLensPolicy.LensDirection.FORWARD_TO_TARGET,
            )
    val showTrailing = showSpeaker || showSayIt

    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var trailingCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(showTrailing) {
        if (!showTrailing) trailingCoords = null
    }

    val baseTextColor =
        textStyle.color.takeIf { it != Color.Unspecified }
            ?: when {
                !enabled -> colors.disabledTextColor
                isFocused -> colors.focusedTextColor
                else -> colors.unfocusedTextColor
            }
    val lensColors =
        colors.copy(
            focusedTextColor = colors.focusedTextColor.copy(alpha = effectiveEditorAlpha),
            unfocusedTextColor = colors.unfocusedTextColor.copy(alpha = effectiveEditorAlpha),
            cursorColor = colors.cursorColor.copy(alpha = effectiveEditorAlpha),
            focusedContainerColor =
                lerp(colors.focusedContainerColor, practiceTintColor, 0.12f * effectiveLensAlpha),
            unfocusedContainerColor =
                lerp(colors.unfocusedContainerColor, practiceTintColor, 0.12f * effectiveLensAlpha),
            focusedIndicatorColor =
                lerp(colors.focusedIndicatorColor, practiceTintColor, 0.12f * effectiveLensAlpha),
            unfocusedIndicatorColor =
                lerp(colors.unfocusedIndicatorColor, practiceTintColor, 0.12f * effectiveLensAlpha),
        )

    BasicTextField(
        value = currentTextFieldValue,
        onValueChange = { next ->
            if (!enabled) return@BasicTextField
            val textChanged = next.text != text
            if (textChanged && !canAcceptText(next.text)) {
                onRejectedTextChange()
                return@BasicTextField
            }
            if (textChanged) {
                lastCommittedText = next.text
                if (speech?.activeMessage?.startsWith(COMPOSER_LENS_SPEECH_KEY) == true) {
                    speech.stop()
                }
            }
            fieldValueState = next
            controller.onEditorChanged(
                nextText = next.text,
                selectionCollapsed = next.selection.collapsed,
                cursorAtEnd = next.selection.collapsed && next.selection.end == next.text.length,
            )
            onTextChange(next.text)
        },
        enabled = enabled,
        textStyle =
            editorLensTextStyle(
                textStyle,
                currentTextFieldValue.text,
                speechTarget,
                baseTextColor,
                effectiveEditorAlpha,
            ),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        maxLines = maxLines,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(colors.cursorColor.copy(alpha = effectiveEditorAlpha)),
        modifier =
            modifier
                .defaultMinSize(
                    minWidth = OutlinedTextFieldDefaults.MinWidth,
                    minHeight = OutlinedTextFieldDefaults.MinHeight,
                )
                .onPlaced { containerCoords = it }
                .pointerInput(lensVisible) {
                    if (!lensVisible) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val down =
                                event.changes.firstOrNull { it.pressed && !it.previousPressed }
                            if (down != null) {
                                val parent = containerCoords
                                val trailing = trailingCoords
                                val inTrailing =
                                    parent != null &&
                                        trailing != null &&
                                        trailing.isAttached &&
                                        parent.isAttached &&
                                        parent
                                            .localBoundingBoxOf(trailing, clipBounds = false)
                                            .contains(down.position)
                                if (!inTrailing) {
                                    controller.onTapToReveal()
                                }
                            }
                        }
                    }
                },
        decorationBox = { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = currentTextFieldValue.text,
                innerTextField = {
                    Box(propagateMinConstraints = true) {
                        Box(Modifier.graphicsLayer { alpha = effectiveEditorAlpha }) {
                            innerTextField()
                        }
                        val previewToShow = displayedPreview
                        if (effectiveLensAlpha > 0.001f && previewToShow != null) {
                            val styled =
                                remember(previewToShow, practiceInkColor, highlightFillColor) {
                                    buildLensAnnotatedText(
                                        preview = previewToShow,
                                        inkColor = practiceInkColor,
                                        highlightFillColor = highlightFillColor,
                                    )
                                }
                            Text(
                                text = styled,
                                style = lensTextStyle(textStyle, practiceInkColor, previewToShow),
                                maxLines = maxLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .graphicsLayer { alpha = effectiveLensAlpha }
                                        .clearAndSetSemantics {},
                            )
                        }
                    }
                },
                enabled = enabled,
                singleLine = false,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactionSource,
                isError = false,
                placeholder = placeholder,
                trailingIcon =
                    if (showTrailing) {
                        {
                            LiveComposerLensTrailingActions(
                                spec =
                                    LensTrailingSpec(
                                        controller = controller,
                                        speech = speech,
                                        speechTarget = speechTarget,
                                        lensVisible = lensVisible,
                                        effectiveLensAlpha = effectiveLensAlpha,
                                        showSayIt = showSayIt,
                                        showSpeaker = showSpeaker,
                                        selectedPhrase = selectedConversationalPhrase,
                                        speakerActiveColor = speakerActiveColor,
                                        practiceInkColor = practiceInkColor,
                                    ),
                                onBeforeSpeak = onBeforeSpeak,
                                onStartVoiceTeleprompter = teleprompterAction,
                                onPlaced = { trailingCoords = it },
                            )
                        }
                    } else {
                        null
                    },
                colors = lensColors,
                contentPadding = OutlinedTextFieldDefaults.contentPaddingWithoutLabel(),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = enabled,
                        isError = false,
                        interactionSource = interactionSource,
                        colors = lensColors,
                        shape = shape,
                    )
                },
            )
        },
    )
}

private data class LensTrailingSpec(
    val controller: LiveComposerLensController,
    val speech: ConversationSpeech?,
    val speechTarget: String,
    val lensVisible: Boolean,
    val effectiveLensAlpha: Float,
    val showSayIt: Boolean,
    val showSpeaker: Boolean,
    val selectedPhrase: ResolvedConversationalPhrase?,
    val speakerActiveColor: Color,
    val practiceInkColor: Color,
)

@Composable
private fun LiveComposerLensTrailingActions(
    spec: LensTrailingSpec,
    onBeforeSpeak: () -> Unit,
    onStartVoiceTeleprompter: (() -> Unit)?,
    onPlaced: (LayoutCoordinates) -> Unit,
) {
    val speakerAlpha = if (spec.lensVisible) spec.effectiveLensAlpha else 1f
    val activeSelectionSpeechKey =
        spec.selectedPhrase?.let {
            "$COMPOSER_LENS_SPEECH_KEY:sel:${it.canonicalKey}"
        }
    Row(Modifier.onPlaced(onPlaced).graphicsLayer { alpha = speakerAlpha }) {
        if (spec.showSayIt && onStartVoiceTeleprompter != null) {
            IconButton(
                onClick = {
                    onBeforeSpeak()
                    onStartVoiceTeleprompter()
                },
                modifier = Modifier.size(44.dp).testTag("composer-lens-say-it"),
            ) {
                Icon(
                    Icons.Outlined.Mic,
                    contentDescription = stringResource(R.string.composer_lens_say_it),
                    tint = spec.practiceInkColor.copy(alpha = 0.78f),
                )
            }
        }
        val speech = spec.speech
        if (spec.showSpeaker && speech != null) {
            val speakingThis =
                (speech.activeMessage == COMPOSER_LENS_SPEECH_KEY ||
                    (activeSelectionSpeechKey != null &&
                        speech.activeMessage == activeSelectionSpeechKey)) &&
                    (speech.state == SpeechState.PLAYING || speech.state == SpeechState.RENDERING)
            val speakBaseDesc = stringResource(R.string.composer_lens_speak)
            IconButton(
                onClick = {
                    val selectedPhrase = spec.selectedPhrase
                    if (!spec.lensVisible && selectedPhrase != null) {
                        onBeforeSpeak()
                        speech.showMutedVolumeControl()
                        speech.toggle(
                            "$COMPOSER_LENS_SPEECH_KEY:sel:${selectedPhrase.canonicalKey}",
                            listOf(SpeechSpan(selectedPhrase.surfaceText, spec.speechTarget)),
                        )
                        return@IconButton
                    }
                    val preview = spec.controller.state.preview ?: return@IconButton
                    onBeforeSpeak()
                    speech.showMutedVolumeControl()
                    speech.toggle(
                        COMPOSER_LENS_SPEECH_KEY,
                        listOf(SpeechSpan(preview.spokenText, preview.spokenLanguage)),
                    )
                },
                modifier = Modifier.size(48.dp).testTag("composer-lens-speak"),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = speakBaseDesc,
                    tint =
                        if (speakingThis) spec.speakerActiveColor
                        else spec.practiceInkColor.copy(alpha = 0.78f),
                )
            }
        }
    }
}

@Composable
private fun rememberDisplayedLensPreview(
    conversationKey: Any?,
    text: String,
    lensVisible: Boolean,
    activePreview: LiveComposerLensPreview?,
    motionEnabled: Boolean,
): Pair<LiveComposerLensPreview?, Float> {
    var renderedPreview by
        remember(conversationKey) { mutableStateOf<LiveComposerLensPreview?>(null) }
    var lastObservedText by remember(conversationKey) { mutableStateOf(text) }
    SideEffect {
        if (text != lastObservedText) {
            lastObservedText = text
            if (!lensVisible) renderedPreview = null
        }
        if (activePreview != null && renderedPreview != activePreview) {
            renderedPreview = activePreview
        }
    }
    val displayedPreview = activePreview ?: renderedPreview.takeIf { text == lastObservedText }
    val lensProgress by
        animateFloatAsState(
            targetValue = if (lensVisible) 1f else 0f,
            animationSpec = VipiMotion.inkCrossfadeSpec(motionEnabled),
            label = "composer-lens-crossfade",
        )
    LaunchedEffect(lensVisible, lensProgress) {
        if (!lensVisible && lensProgress <= 0.001f) {
            renderedPreview = null
        }
    }
    return displayedPreview to (if (displayedPreview != null) lensProgress else 0f)
}

private fun editorLensTextStyle(
    baseStyle: TextStyle,
    text: String,
    speechTarget: String,
    color: Color,
    alpha: Float,
): TextStyle =
    ArabicTypography.scaledTextStyle(baseStyle, text, speechTarget)
        .copy(color = color.copy(alpha = alpha))

private fun lensTextStyle(
    baseStyle: TextStyle,
    inkColor: Color,
    preview: LiveComposerLensPreview,
): TextStyle {
    val direction =
        when (
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = preview.dominantLanguage,
                text = preview.displayText,
                preferDominantLanguage =
                    !preview.isReverseMeaning && preview.targetHighlights.isNotEmpty(),
            )
        ) {
            View.TEXT_DIRECTION_RTL -> TextDirection.Rtl
            View.TEXT_DIRECTION_LTR -> TextDirection.Ltr
            else -> TextDirection.Content
        }
    val arabicLang =
        if (ArabicTypography.isArabicScriptLanguage(preview.spokenLanguage)) preview.spokenLanguage
        else preview.dominantLanguage
    val opticalStyle =
        if (!preview.isReverseMeaning && preview.targetHighlights.isNotEmpty()) {
            ArabicTypography.inlineHeadroomStyle(baseStyle, preview.displayText, arabicLang)
        } else {
            ArabicTypography.scaledTextStyle(baseStyle, preview.displayText, arabicLang)
        }
    return opticalStyle.copy(color = inkColor, textDirection = direction)
}

internal fun resolveComposerSelectedPhrase(
    text: String,
    selection: TextRange,
    speechTarget: String,
): ResolvedConversationalPhrase? =
    StudioPhraseResolver.resolveSelectedPhrase(
        text = text,
        selectionStartUtf16 = selection.start,
        selectionEndUtf16 = selection.end,
        language = speechTarget,
        wordCounter = { slice, lang ->
            PronunciationWordTokenizer.tokenize(slice, lang).count { it.canonicalKey.isNotEmpty() }
        },
    )

internal fun buildLensAnnotatedText(
    preview: LiveComposerLensPreview,
    inkColor: Color,
    highlightFillColor: Color,
): AnnotatedString = buildAnnotatedString {
    val isolated =
        ImmersionBidiText.isolateInsertedRanges(
            text = preview.displayText,
            highlights = preview.targetHighlights,
            spoken = null,
            dominantLanguage = preview.dominantLanguage,
            practiceLanguage = preview.spokenLanguage,
        )
    append(isolated.text)
    val arabicLang =
        if (ArabicTypography.isArabicScriptLanguage(preview.spokenLanguage)) preview.spokenLanguage
        else preview.dominantLanguage
    for (range in isolated.highlights) {
        val start = range.first.coerceIn(0, isolated.text.length)
        val end = (range.last + 1).coerceIn(start, isolated.text.length)
        if (end > start) {
            val scale =
                ArabicTypography.opticalFontScale(
                    isolated.text.subSequence(start, end),
                    arabicLang,
                )
            addStyle(
                SpanStyle(
                    color = inkColor,
                    background = highlightFillColor,
                    fontWeight = FontWeight.Medium,
                    fontSize =
                        if (scale > ArabicTypography.STANDARD_SCALE) scale.em
                        else androidx.compose.ui.unit.TextUnit.Unspecified,
                ),
                start,
                end,
            )
        }
    }
}
