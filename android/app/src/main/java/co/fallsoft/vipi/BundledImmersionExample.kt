package co.fallsoft.vipi

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** One authored conversation excerpt with its own recordings. Personal text never enters here. */
@Composable
internal fun BundledImmersionExample(mode: ImmersionMode) {
    val context = LocalContext.current
    val gestures = remember(mode) { FullMessageGestures().apply { this.mode = mode } }
    val shallow = mode == ImmersionMode.NEW_WORD
    val clip = if (shallow) R.raw.mambo_window_word else R.raw.mambo_window_full
    var player by remember(clip) { mutableStateOf<MediaPlayer?>(null) }
    var playbackFailed by remember(clip) { mutableStateOf(false) }
    fun stopPlayback() {
        player?.release()
        player = null
    }
    fun play() {
        stopPlayback()
        playbackFailed = false
        try {
            val sample = checkNotNull(MediaPlayer.create(context, clip))
            player = sample
            sample.setOnCompletionListener { if (player === it) stopPlayback() }
            sample.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    stopPlayback()
                    playbackFailed = true
                }
                true
            }
            sample.start()
        } catch (_: Exception) {
            stopPlayback()
            playbackFailed = true
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stopPlayback() }
    DisposableEffect(clip) { onDispose { stopPlayback() } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.mambo_bundled_example, languageName("en"), languageName("es")),
            style = MaterialTheme.typography.labelLarge,
        )
        val sampleId = "bundled-window"
        val listen = stringResource(R.string.mambo_listen_heading)
        ConversationMessageRow(
            outgoing = true,
            modifier = Modifier.fullMessageGestures(gestures),
            bubbleModifier =
                Modifier.onGloballyPositioned {
                        gestures.register(sampleId, it.boundsInWindow(), ::play)
                    }
                    .semantics {
                        onClick(label = listen) {
                            play()
                            true
                        }
                    }
                    .testTag("mambo-bundled-example"),
        ) {
            val palette = vipiPalette()
            val displayed = buildAnnotatedString {
                when {
                    gestures.meaning -> append("I’ll wait by the window.")
                    shallow -> {
                        append("I’ll wait by the ")
                        withStyle(
                            SpanStyle(
                                color = palette.practiceInk,
                                background = palette.practiceFill,
                            )
                        ) {
                            append("ventana")
                        }
                        append(".")
                    }
                    else -> append("Te espero junto a la ventana.")
                }
            }
            Text(displayed, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            stringResource(R.string.mambo_bundled_hint),
            style = MaterialTheme.typography.bodySmall,
        )
        if (playbackFailed) Text(stringResource(R.string.audio_play_failed))
    }
}
