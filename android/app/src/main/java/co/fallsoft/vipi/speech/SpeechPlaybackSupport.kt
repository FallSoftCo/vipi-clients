package co.fallsoft.vipi.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import co.fallsoft.vipi.core.SpeechSpan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bounded FIFO speech prewarm tracker ensuring rejected, evicted, and finished IDs never leak. */
internal class SpeechPrewarmQueue(private val maxSize: Int = 12) {
    private val queue = ArrayDeque<Pair<String, List<SpeechSpan>>>()
    private val queued = mutableSetOf<String>()

    fun reserve(message: String): Boolean = queued.add(message)

    fun release(message: String) {
        queued.remove(message)
    }

    fun isQueued(message: String): Boolean = message in queued

    fun enqueue(message: String, spans: List<SpeechSpan>) {
        if (queue.size >= maxSize) {
            val dropped = queue.removeFirst()
            queued.remove(dropped.first)
        }
        queue.addLast(message to spans)
    }

    fun enqueueTranslation(
        message: String,
        value: co.fallsoft.vipi.immersion.FullMessageTranslation,
        target: String,
        pair: LocalSpeechPair,
    ): Boolean {
        if (!reserve(message)) return false
        val pieces =
            if (value.words?.isEmpty() == true) listOf(SpeechPiece(value.practiceText, 0))
            else MessageSpeech.pieces(value)
        val first = pieces.firstOrNull()?.takeIf { it.text.isNotBlank() }
        if (first == null) {
            release(message)
            return false
        }
        val spans = listOf(SpeechSpan(first.text, target))
        if (pair.isCached(spans)) {
            release(message)
            return false
        }
        enqueue(message, spans)
        return true
    }

    fun dequeue(): Pair<String, List<SpeechSpan>>? = queue.removeFirstOrNull()

    fun clear() {
        queue.clear()
        queued.clear()
    }
}

/**
 * Whether missing-voice copy/controls should prompt the user to download a system TTS voice.
 * Suppressed while Vipi's curated Piper neural voice pack for the language is actively downloading.
 */
internal fun shouldShowSystemVoiceDownloadNeeded(
    hasNeuralVoiceCatalogEntry: Boolean,
    neuralVoiceState: NeuralVoiceState,
    downloadsEnabled: Boolean = true,
): Boolean =
    !(downloadsEnabled &&
        hasNeuralVoiceCatalogEntry &&
        neuralVoiceState is NeuralVoiceState.Downloading)

internal fun shouldShowSystemVoiceDownloadNeeded(
    context: Context,
    target: String,
    downloadsEnabled: Boolean = true,
): Boolean =
    shouldShowSystemVoiceDownloadNeeded(
        hasNeuralVoiceCatalogEntry = NeuralVoiceCatalog.forLanguage(target) != null,
        neuralVoiceState = NeuralVoiceStore.stateFor(context, target),
        downloadsEnabled = downloadsEnabled,
    )

internal fun buildSpeechAudioFocusRequest(
    attributes: AudioAttributes,
    onFocusChange: (Int) -> Unit,
): AudioFocusRequest =
    AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(
            { change -> onFocusChange(change) },
            Handler(Looper.getMainLooper()),
        )
        .build()

internal suspend fun maybeTriggerNeuralAutoDownload(
    context: Context,
    target: String,
    autoDownloadNeuralVoice: Boolean,
    autoDownloadRequested: Boolean,
    allowCellularNeuralVoice: Boolean,
): Boolean {
    if (
        autoDownloadNeuralVoice &&
            !autoDownloadRequested &&
            NeuralVoiceCatalog.forLanguage(target) != null &&
            !withContext(Dispatchers.IO) { NeuralVoiceStore.isInstalled(context, target) }
    ) {
        if (
            NeuralVoiceStore.startDownload(
                context,
                target,
                allowCellular = allowCellularNeuralVoice,
            )
        ) {
            return true
        }
    }
    return autoDownloadRequested
}

internal fun resolveSpeechPlaybackError(
    rawError: String?,
    isSystemVoicePrompt: Boolean,
    hasNeuralVoiceCatalogEntry: Boolean,
    neuralVoiceState: NeuralVoiceState,
): String? =
    if (
        isSystemVoicePrompt &&
            !shouldShowSystemVoiceDownloadNeeded(
                hasNeuralVoiceCatalogEntry = hasNeuralVoiceCatalogEntry,
                neuralVoiceState = neuralVoiceState,
            )
    ) {
        null
    } else {
        rawError
    }

internal fun buildConversationTimedSpeech(
    pair: LocalSpeechPair,
    target: String,
    fullUtterance: Boolean,
    rate: Float,
    message: String,
    projectionProvider: (suspend () -> SpeechProjection?)?,
): TimedSpeech =
    TimedSpeech(
        pair = pair,
        language = target,
        projection = null,
        fullUtterance = fullUtterance,
        speechRate = rate,
        onFirstRender = { rendered ->
            AudioQualificationHooks.emit(
                "speech_rendered",
                message,
                "path" to rendered.file.absolutePath,
                "sample_rate" to rendered.sampleRate,
                "channels" to rendered.channels,
                "duration_ms" to rendered.milliseconds,
            )
        },
        projectionProvider = projectionProvider,
    )

internal fun resolveHonestPlaybackLabel(
    context: Context,
    planned: co.fallsoft.vipi.immersion.HumanPronunciationBridge.PlannedUtterance?,
    humanWords: Int,
    studioWords: Int,
): String? {
    if (planned == null) return null
    return co.fallsoft.vipi.immersion.HumanPronunciationBridge.formatRenderedLabel(
        context,
        planned.decision.cycleDecision,
        humanWords,
        studioWords,
    )
}

internal fun resolveDowngradedSlowNoTtsLabel(
    context: Context,
    planned: co.fallsoft.vipi.immersion.HumanPronunciationBridge.PlannedUtterance?,
): String? {
    val honestDecision =
        planned?.decision?.cycleDecision?.let {
            co.fallsoft.vipi.immersion.HumanPronunciationBridge.resolvePlaybackSpeedSupport(
                it,
                supportsHumanSlow = false,
                hasNeuralTts = false,
            )
        } ?: return null
    return co.fallsoft.vipi.immersion.HumanPronunciationBridge.formatModeLabel(
        context,
        honestDecision,
    )
}

internal fun resolveNeuralFallbackLabel(
    context: Context,
    planned: co.fallsoft.vipi.immersion.HumanPronunciationBridge.PlannedUtterance?,
    playbackRate: Float,
): String? {
    if (planned == null || !planned.decision.isRecordedMode) return null
    return context.getString(
        if (playbackRate < 0.99f) co.fallsoft.vipi.R.string.pronunciation_mode_neural_slow
        else co.fallsoft.vipi.R.string.pronunciation_mode_neural
    )
}

internal class PcmQueueStreamCommand(
    val attributes: AudioAttributes,
    val first: TimedPcm,
    val queue: Channel<TimedPcm>,
    val trackSpeed: Float,
    val requireSpeed: Boolean,
    val playbackParamsApplier: ((AudioTrack, PlaybackParams) -> Unit)?,
    val isActiveRequest: () -> Boolean,
    val isPlayingState: () -> Boolean,
    val activePlayerProvider: () -> PcmSpeechPlayer?,
    val onAttachPlayer: (PcmSpeechPlayer?) -> Unit,
    val onFirstBufferStarted: suspend (PcmSpeechPlayer) -> Unit,
    val onPlayingWordChanged: (PlayingWord?) -> Unit,
    val onUnderrunsSampled: suspend (outputUnderruns: Int) -> Unit,
    val onEndOfStreamUnderruns: (Int) -> Unit,
)

internal suspend fun streamPcmQueueToAudioTrack(command: PcmQueueStreamCommand) = coroutineScope {
    val timeline = PlaybackWords()
    val observe = launch {
        while (command.isActiveRequest()) {
            val activePlayer = command.activePlayerProvider()
            if (command.isPlayingState() && activePlayer != null) {
                command.onPlayingWordChanged(timeline.at(activePlayer.playedFrames))
            }
            delay(16)
        }
    }
    try {
        withContext(Dispatchers.IO) { writeQueueThroughPlayer(command, timeline) }
    } finally {
        observe.cancel()
    }
}

private suspend fun writeQueueThroughPlayer(
    command: PcmQueueStreamCommand,
    timeline: PlaybackWords,
) {
    if (!command.isActiveRequest()) throw CancellationException("Playback stopped")
    val next =
        PcmSpeechPlayer(
            command.first.wave.sampleRate,
            command.first.wave.channels,
            command.attributes,
            playbackSpeed = command.trackSpeed,
            requirePlaybackSpeed = command.requireSpeed,
            playbackParamsApplier =
                command.playbackParamsApplier ?: { t, p -> t.playbackParams = p },
        )
    next.useOnOwnerThread {
        command.onAttachPlayer(next)
        try {
            timeline.append(command.first)
            next.append(command.first.wave) { command.onFirstBufferStarted(next) }
            for (piece in command.queue) {
                timeline.append(piece)
                next.append(piece.wave) {}
            }
            val beforeFinish = next.underruns
            command.onUnderrunsSampled(beforeFinish)
            next.finish()
            val afterFinish = next.underruns
            if (command.isActiveRequest()) {
                command.onEndOfStreamUnderruns(afterFinish - beforeFinish)
            }
        } finally {
            if (command.activePlayerProvider() === next) command.onAttachPlayer(null)
        }
    }
}
