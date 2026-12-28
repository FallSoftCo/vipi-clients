package co.fallsoft.vipi.immersion

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatBubbleFrame
import co.fallsoft.vipi.readings.FullMessageReadings
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import kotlinx.coroutines.delay

/**
 * Two transient owners preserve the shallow plan when trying Deep and back. No
 * FullMessageTranslationStore, MessageVault, chat, account or send boundary.
 */
internal class ImmersionTutorialTranslations(
    context: android.content.Context,
    source: String,
    target: String,
    factory: (() -> LanguageTranslation)? = null,
) : AutoCloseable {
    private val owners =
        ImmersionMode.entries.associateWith { mode ->
            OnboardingPreviewSource.translation(
                context,
                source,
                target,
                translator = factory?.invoke() ?: HybridLocalTranslation(),
                mode = mode,
            )
        }

    operator fun get(mode: ImmersionMode) = owners.getValue(mode)

    override fun close() {
        owners.values.forEach { it.close() }
    }
}

/** The real message view supplies touch and native accessibility actions. */
@Composable
internal fun ImmersionTutorialContent(
    source: String,
    target: String,
    mode: ImmersionMode,
    onToggle: () -> Unit,
    scrolling: Boolean = false,
    translatorFactory: (() -> LanguageTranslation)? = null,
    gestures: FullMessageGestures? = null,
) {
    val context = LocalContext.current
    val owners =
        remember(source, target, translatorFactory) {
            ImmersionTutorialTranslations(context, source, target, translatorFactory)
        }
    val translation = owners[mode]
    val baseFace = rememberCoffeeFace(source, target, mode)
    val face = rememberLessonReading(context, baseFace)
    val text = baseFace.original
    val id = ImmersionTutorialSource.messageID(source, target)
    val scope = rememberCoroutineScope()
    val speech = remember(source, target) { SpeechPlayback(context, target, scope) }
    val localGestures = remember(source, target) { FullMessageGestures() }
    val activeGestures = gestures ?: localGestures
    val audio =
        remember(translation, speech) { ConversationAutoplay(translation, speech, scope) {} }
    val warmups = remember(target) { mapOf(target to "1") }
    LaunchedEffect(speech) { speech.prepare(warmups) }
    LaunchedEffect(activeGestures, mode) {
        activeGestures.mode = mode
        activeGestures.held = false
        activeGestures.accessibilityMeaning = false
        speech.stop()
    }
    LaunchedEffect(activeGestures.meaning, scrolling) {
        if (activeGestures.meaning || scrolling) audio.setAutoplayEnabled(false)
        if (scrolling) activeGestures.held = false
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, audio, activeGestures) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                audio.setAutoplayEnabled(false)
                activeGestures.endTouchHold()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            activeGestures.endTouchHold()
            audio.close()
        }
    }
    DisposableEffect(owners) { onDispose { owners.close() } }
    DisposableEffect(speech) { onDispose { speech.close() } }
    val ready = activeGestures.hasVisibleTranslation
    val resumed = lifecycle.currentStateAsState().value == Lifecycle.State.RESUMED
    val animate =
        android.animation.ValueAnimator.areAnimatorsEnabled() &&
            !context
                .getSystemService(android.view.accessibility.AccessibilityManager::class.java)
                .isTouchExplorationEnabled
    var used by remember(owners) { mutableStateOf(false) }
    var touched by remember(owners) { mutableStateOf(false) }
    var ring by remember(owners) { mutableStateOf(false) }
    var demonstration by remember(owners) { mutableStateOf(false) }
    LaunchedEffect(
        ready,
        resumed,
        animate,
        scrolling,
        touched,
        mode,
        activeGestures.meaning,
        activeGestures.nativeScript,
    ) {
        if (
            !animate ||
                !ready ||
                !resumed ||
                scrolling ||
                touched ||
                used ||
                activeGestures.meaning ||
                activeGestures.nativeScript
        )
            return@LaunchedEffect
        used = true
        try {
            delay(750)
            ring = true
            delay(450)
            demonstration = true
            delay(1_500)
        } finally {
            demonstration = false
            ring = false
        }
    }
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .pointerInput(owners) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touched = true
                    }
                }
                .then(
                    if (gestures == null) Modifier.fullMessageGestures(activeGestures) else Modifier
                ),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            stringResource(R.string.immersion_mode_title),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() }.testTag("tutorial-title"),
        )
        TutorialModeSelector(
            mode = mode,
            onChoose = {
                audio.setAutoplayEnabled(false)
                onToggle()
            },
        )
        Box(Modifier.fillMaxWidth().testTag("tutorial-message")) {
            ChatBubbleFrame(
                false,
                Modifier.fillMaxWidth().registerBubblePlayback(activeGestures, id),
            ) {
                FullMessageBubble(
                    text,
                    id,
                    translation,
                    activeGestures,
                    audio,
                    previewOriginal = demonstration && !touched,
                    lesson = face,
                ) {}
            }
            if (!touched && ready && (ring || !animate)) {
                val ink = MaterialTheme.colorScheme.primary
                Box(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 6.dp)
                        .size(if (demonstration) 18.dp else 22.dp)
                        .border(2.dp, ink, CircleShape)
                        .testTag("tutorial-hold-ring")
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (
                speech.state in setOf(SpeechState.READY, SpeechState.RENDERING, SpeechState.PLAYING)
            )
                Text(
                    stringResource(R.string.tutorial_tap),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            Text(
                stringResource(R.string.tutorial_hold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (activeGestures.canSwitchScript)
                Text(
                    stringResource(R.string.tutorial_script),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
        if (speech.state == SpeechState.PREPARING)
            Text(
                stringResource(R.string.tutorial_preparing_voice),
                style = MaterialTheme.typography.bodyMedium,
            )
        SpeechPreparationHelp(speech.state, speech.error, target = target) {
            speech.prepare(warmups)
        }
    }
}

@Composable
private fun TutorialModeSelector(mode: ImmersionMode, onChoose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ImmersionMode.entries.forEach { choice ->
                val active = choice == mode
                val choose = { if (!active) onChoose() }
                val label: @Composable () -> Unit = {
                    Icon(
                        if (choice == ImmersionMode.FULL_MESSAGES) Icons.Outlined.Anchor
                        else Icons.Outlined.Waves,
                        null,
                        Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (choice == ImmersionMode.FULL_MESSAGES) R.string.immersion_mode_full
                            else R.string.immersion_mode_words_short
                        ),
                        maxLines = 2,
                    )
                }
                val item =
                    Modifier.heightIn(min = 48.dp)
                        .testTag("tutorial-mode-${choice.name}")
                        .semantics {
                            role = Role.RadioButton
                            selected = active
                        }
                if (active)
                    FilledTonalButton(onClick = choose, modifier = item, content = { label() })
                else OutlinedButton(onClick = choose, modifier = item, content = { label() })
            }
        }
        // Reserve the taller localized description at this font size. Each
        // sentence draws in full, and the example keeps its place below it.
        Box(Modifier.fillMaxWidth()) {
            ImmersionMode.entries.forEach { choice ->
                val resource =
                    if (choice == ImmersionMode.NEW_WORD) R.string.tutorial_shallow_description
                    else R.string.tutorial_deep_description
                Text(
                    stringResource(resource),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        if (mode == choice) Modifier
                        else Modifier.alpha(0f).clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun rememberLessonReading(
    context: android.content.Context,
    base: FullMessageTranslation,
): FullMessageTranslation {
    var face by remember(base) { mutableStateOf(base) }
    LaunchedEffect(base) {
        val word = base.words?.singleOrNull()
        val reading =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                FullMessageReadings.read(
                    context,
                    word?.target ?: base.practiceText,
                    base.practiceLanguage,
                )
            }
        val words = word?.let { listOf(it.copy(reading = reading.text)) }
        val guide =
            if (words != null && reading.text != null)
                WordReplacement.compose(base.original, words, true)
            else reading.text
        face =
            base.copy(
                words = words,
                practiceReading = guide,
                readingStatus = reading.status,
                readingFailure = reading.failure,
            )
    }
    return face
}
