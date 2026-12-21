package co.fallsoft.vipi.immersion

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ConversationMessageRow
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.vipiPalette
import org.json.JSONObject

/** Exact authored slots belong only to this lesson. Personal messages use ML Kit. */
internal class CoffeeLesson(context: Context) {
    private val languages =
        context.assets.open("tutorial/coffee-lesson.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("languages")
        }

    fun face(source: String, target: String, mode: ImmersionMode): FullMessageTranslation {
        val from = languages.getJSONObject(source)
        val to = languages.getJSONObject(target)
        val original = from.getString("text")
        if (mode == ImmersionMode.FULL_MESSAGES)
            return FullMessageTranslation(
                original,
                to.getString("text"),
                original,
                source,
                target,
                source,
                mode = mode,
            )
        val slot =
            if (from.getString("coffee").equals(to.getString("coffee"), ignoreCase = true))
                "tomorrow"
            else "coffee"
        val sourceWord = from.getString(slot)
        val replacement =
            WordReplacement(
                original.indexOf(sourceWord),
                sourceWord.length,
                sourceWord,
                to.getString(slot),
            )
        val words = listOf(replacement)
        return FullMessageTranslation(
            original,
            WordReplacement.compose(original, words, false),
            original,
            source,
            target,
            source,
            words = words,
            mode = mode,
        )
    }
}

@Composable
internal fun rememberCoffeeFace(
    source: String,
    target: String,
    mode: ImmersionMode,
): FullMessageTranslation {
    val context = LocalContext.current.applicationContext
    val lesson = remember(context) { CoffeeLesson(context) }
    return remember(lesson, source, target, mode) { lesson.face(source, target, mode) }
}

@Composable
internal fun BundledImmersionExample(
    source: String,
    target: String,
    mode: ImmersionMode,
    downloadsEnabled: Boolean = true,
) {
    val face = rememberCoffeeFace(source, target, mode)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gestures = remember(face) { FullMessageGestures().apply { this.mode = mode } }
    val speech =
        remember(target, downloadsEnabled) {
            SpeechPlayback(
                context,
                target,
                scope,
                autoDownloadNeuralVoice = downloadsEnabled,
                allowCellularNeuralVoice = false,
            )
        }
    val warmup = remember(target) { mapOf(target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmup)
    LaunchedEffect(speech) { speech.prepare(warmup) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { speech.stop() }
    DisposableEffect(speech) { onDispose { speech.close() } }
    val sampleId = "bundled-coffee-$source-$target-${mode.name}"
    val canPlay =
        speech.state in setOf(SpeechState.READY, SpeechState.PLAYING, SpeechState.RENDERING)
    fun play() {
        if (speech.state in setOf(SpeechState.READY, SpeechState.PLAYING, SpeechState.RENDERING)) {
            speech.showMutedVolumeControl()
            speech.toggleTranslation(sampleId, face)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(
                R.string.mambo_bundled_example,
                languageName(source),
                languageName(target),
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        val listen = stringResource(R.string.mambo_listen_heading)
        ConversationMessageRow(
            outgoing = true,
            modifier = Modifier.fullMessageGestures(gestures),
            bubbleModifier =
                Modifier.onGloballyPositioned {
                        gestures.register(sampleId, it.boundsInWindow(), ::play)
                    }
                    .semantics {
                        if (canPlay)
                            onClick(label = listen) {
                                play()
                                true
                            }
                    }
                    .testTag("mambo-bundled-example"),
        ) {
            val palette = vipiPalette()
            val word = face.words?.singleOrNull()
            val bodyBase = MaterialTheme.typography.bodyLarge
            val bodyStyle =
                when {
                    gestures.meaning ->
                        ArabicTypography.scaledTextStyle(bodyBase, face.original, source)
                    word == null ->
                        ArabicTypography.scaledTextStyle(bodyBase, face.practiceText, target)
                    else ->
                        ArabicTypography.inlineHeadroomStyle(bodyBase, face.practiceText, target)
                }
            val displayed = buildAnnotatedString {
                if (gestures.meaning) append(face.original)
                else if (word == null) append(face.practiceText)
                else {
                    val wordScale = ArabicTypography.opticalFontScale(word.target, target)
                    append(face.original.substring(0, word.start))
                    withStyle(
                        SpanStyle(
                            color = palette.practiceInk,
                            background = palette.practiceFill,
                            fontSize =
                                if (wordScale > ArabicTypography.STANDARD_SCALE) wordScale.em
                                else androidx.compose.ui.unit.TextUnit.Unspecified,
                        )
                    ) {
                        append(word.target)
                    }
                    append(face.original.substring(word.start + word.length))
                }
            }
            Text(displayed, Modifier.padding(16.dp), style = bodyStyle)
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.TouchApp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    stringResource(R.string.tutorial_hold),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (canPlay) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        stringResource(R.string.tutorial_tap),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (MessageSegmentation.primaryScript(target) != ScriptFamily.LATIN) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("mambo-reading-guide-cue"),
                ) {
                    Icon(
                        Icons.Outlined.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        stringResource(R.string.mambo_double_tap_reading_guide),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        ConversationVoiceUpgradeBanner(target, speech, compact = false, downloadsEnabled)
        SpeechPreparationHelp(
            speech.state,
            speech.error,
            target = target,
            downloadsEnabled = downloadsEnabled,
        ) {
            speech.prepare(warmup)
        }
    }
}
