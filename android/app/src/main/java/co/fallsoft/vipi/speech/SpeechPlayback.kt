package co.fallsoft.vipi.speech

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.transport.CallAudioArbitration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/*
 * SpeechPlayback — conversation audio focus, utterance queue, and word-highlight playback controller.
 *
 * Ownership: Coordinates LocalSpeech / NeuralSpeech rendering with PcmSpeechPlayer, AudioFocus,
 * noisy-audio disconnect receivers, and Compose playback/highlighting state.
 * Threading/persistence: Exposes main-thread Compose state while prefetching/rendering off-main;
 * holds no persistent disk state beyond PrivateSpeechCache.
 * Security/failure invariants: Always releases AudioFocus and tears down BroadcastReceivers and
 * active AudioTrack playback on stop()/close() or background transition.
 */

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

/** Conversation-scoped: one prepared pair, one player, never a player per word. */
internal class SpeechPlayback(
    context: Context,
    private val target: String,
    private val scope: CoroutineScope,
    private val autoDownloadNeuralVoice: Boolean = false,
    private val allowCellularNeuralVoice: Boolean = false,
) : AutoCloseable, ConversationSpeech {
    private val context = context.applicationContext
    private var pair = LocalSpeechPair(context, target, target)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private var focusRequest: AudioFocusRequest? = null
    private var focusHeldEpoch: Int = -1

    private fun requestFocus(request: Int): Boolean {
        co.fallsoft.vipi.transport.MediaAudioHandoff.claim(this) { if (!closed) interrupted() }
        if (focusRequest != null) {
            focusHeldEpoch = request
            return true
        }
        val focus =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(
                    { change -> handleAudioFocusChange(focusHeldEpoch, change) },
                    Handler(Looper.getMainLooper()),
                )
                .build()
        // AudioManager registers the listener before deciding whether to grant focus.
        focusRequest = focus
        focusHeldEpoch = request
        val granted = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!granted) {
            focusRequest = null
            focusHeldEpoch = -1
        }
        return granted
    }

    internal fun handleAudioFocusChange(requestEpoch: Int, change: Int) {
        if (requestEpoch == epoch && change != AudioManager.AUDIOFOCUS_GAIN) interrupted()
    }

    internal fun handleAudioBecomingNoisy() {
        interrupted()
    }

    private val noisy =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    handleAudioBecomingNoisy()
                }
            }
        }
    override var state by mutableStateOf(SpeechState.PREPARING)
        private set

    private var rawError by mutableStateOf<String?>(null)
    private var rawErrorIsSystemVoicePrompt by mutableStateOf(false)

    override val error: String?
        get() =
            if (!rawErrorIsSystemVoicePrompt) rawError
            else
                resolveSpeechPlaybackError(
                    rawError = rawError,
                    isSystemVoicePrompt = true,
                    hasNeuralVoiceCatalogEntry = NeuralVoiceCatalog.forLanguage(target) != null,
                    neuralVoiceState = NeuralVoiceStore.stateFor(context, target),
                )

    private fun setError(message: String?, isSystemVoicePrompt: Boolean = false) {
        rawError = message
        rawErrorIsSystemVoicePrompt = message != null && isSystemVoicePrompt
    }

    var needsBetterVoice by mutableStateOf(false)
        private set

    var autoDownloadRequested by mutableStateOf(false)
        private set

    override var interruption by mutableLongStateOf(0L)
        private set

    private fun interrupted() {
        interruption++
        stop()
    }

    private var ready = false
    internal var hasNeuralTts = false
        private set

    private var closed = false
    private var epoch = 0
    private var preparation: Job? = null
    private var rendering: Job? = null
    private var modeLabelFadeJob: Job? = null
    private var prewarmJob: Job? = null
    private val prewarmTracker = SpeechPrewarmQueue(maxSize = 12)
    @Volatile private var player: PcmSpeechPlayer? = null
    var outputUnderruns = 0
        private set

    var endOfStreamUnderruns = 0
        private set

    override var activeMessage by mutableStateOf<String?>(null)
        private set

    override var activePronunciationLabel by mutableStateOf<String?>(null)
        private set

    override var activePronunciationMessageId by mutableStateOf<String?>(null)
        private set

    private val pronunciationBridge = HumanPronunciationBridge(this.context)
    private var activeCycleTargetId: String? = null
    private var activeRate: Float = SpeechCadencePolicy.NORMAL_RATE
    private var audioTrackSupportsSpeed = true
    internal val currentRate: Float
        get() = activeRate

    internal var modeLabelHoldAfterPlaybackMs: Long = MODE_LABEL_HOLD_AFTER_PLAYBACK_MS
    internal var forceOfflineVoiceUnavailableForTest: Boolean = false
        set(value) {
            require(BuildConfig.DEBUG)
            field = value
        }

    internal var playbackParamsApplierForTest:
        ((android.media.AudioTrack, android.media.PlaybackParams) -> Unit)? =
        null
        set(value) {
            require(BuildConfig.DEBUG)
            field = value
        }

    private val audioLifetime =
        PrivateSpeechCache.register(context, files = false, dispatchOnMain = true) { close() }

    init {
        androidx.core.content.ContextCompat.registerReceiver(
            this.context,
            noisy,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        CallAudioArbitration.registerTtsStopHook(this) { if (!closed) interrupted() }
    }

    fun reloadVoice(warmups: Map<String, String>) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        stop()
        preparation?.cancel()
        preparation = null
        ready = false
        pair.close()
        WarmTtsPool.clearForRoot(context)
        pair = LocalSpeechPair(context, target, target)
        prepare(warmups)
    }

    fun prepare(warmups: Map<String, String>) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed || ready || preparation?.isActive == true) return
        if (state == SpeechState.UNAVAILABLE) {
            pair.close()
            pair = LocalSpeechPair(context, target, target)
        }
        state = SpeechState.PREPARING
        setError(null)
        preparation =
            scope.launch(Dispatchers.Main.immediate) {
                if (autoDownloadNeuralVoice) {
                    NativePronunciationStore.autoDownloadIfNeeded(
                        context,
                        target,
                        allowCellular = allowCellularNeuralVoice,
                    )
                }
                suspend fun maybeStartNeuralDownload() {
                    if (
                        autoDownloadNeuralVoice &&
                            !autoDownloadRequested &&
                            NeuralVoiceCatalog.forLanguage(target) != null &&
                            !withContext(Dispatchers.IO) {
                                NeuralVoiceStore.isInstalled(context, target)
                            }
                    ) {
                        if (
                            NeuralVoiceStore.startDownload(
                                context,
                                target,
                                allowCellular = allowCellularNeuralVoice,
                            )
                        ) {
                            autoDownloadRequested = true
                        }
                    }
                }
                suspend fun tryEnableHumanOnlyFallback(
                    unavailableError: String,
                    isSystemVoiceDownloadPrompt: Boolean = false,
                ) {
                    val humanInstalled =
                        withContext(Dispatchers.IO) {
                            NativePronunciationStore.isAnyCoreInstalled(context, target)
                        }
                    needsBetterVoice = true
                    maybeStartNeuralDownload()
                    if (humanInstalled) {
                        hasNeuralTts = false
                        ready = true
                        setError(null)
                        state = SpeechState.READY
                    } else {
                        hasNeuralTts = false
                        ready = false
                        setError(
                            unavailableError,
                            isSystemVoicePrompt = isSystemVoiceDownloadPrompt,
                        )
                        state = SpeechState.UNAVAILABLE
                    }
                }
                try {
                    if (forceOfflineVoiceUnavailableForTest) {
                        throw OfflineVoiceUnavailable(target)
                    }
                    withTimeout(120_000) { pair.prepare(warmups) }
                    hasNeuralTts = true
                    ready = true
                    needsBetterVoice = pair.needsBetterVoice
                    state = SpeechState.READY
                    if (needsBetterVoice) {
                        maybeStartNeuralDownload()
                    }
                    drainPrewarm()
                } catch (_: TimeoutCancellationException) {
                    tryEnableHumanOnlyFallback(context.getString(R.string.voices_not_ready))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (missing: OfflineVoiceUnavailable) {
                    tryEnableHumanOnlyFallback(
                        context.getString(
                            R.string.voice_download_needed,
                            languageName(missing.language),
                        ),
                        isSystemVoiceDownloadPrompt = true,
                    )
                } catch (_: Exception) {
                    tryEnableHumanOnlyFallback(context.getString(R.string.voices_not_ready))
                }
            }
    }

    internal var qualificationInput: ((String, List<SpeechSpan>) -> Unit)? = null
        set(value) {
            require(BuildConfig.DEBUG)
            field = value
        }

    private fun setMissingSystemVoiceError() =
        setError(
            context.getString(R.string.voice_download_needed, languageName(target)),
            isSystemVoicePrompt = true,
        )

    override fun failureMessage(): String = error ?: context.getString(R.string.audio_play_failed)

    override fun showMutedVolumeControl() {
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_SAME,
                AudioManager.FLAG_SHOW_UI,
            )
    }

    override var playingWord by mutableStateOf<PlayingWord?>(null)
        private set

    override fun toggleTranslation(message: String, value: FullMessageTranslation) =
        toggleTranslation(message, value, focusedWordIndex = null)

    override fun toggleTranslation(
        message: String,
        value: FullMessageTranslation,
        focusedWordIndex: Int?,
    ) {
        val focusedTarget = focusedWordIndex?.let { idx -> value.words?.getOrNull(idx)?.target }
        val text =
            focusedTarget
                ?: value.words?.takeIf { it.isNotEmpty() }?.joinToString(" ") { it.target }
                ?: value.practiceText
        play(message, listOf(SpeechSpan(text, value.practiceLanguage)), value, focusedWordIndex)
    }

    fun prewarm(message: String, value: FullMessageTranslation) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (
            closed ||
                !ready ||
                !hasNeuralTts ||
                value.practiceLanguage != target ||
                activeMessage == message
        )
            return
        if (!prewarmTracker.reserve(message)) return
        val pieces =
            if (value.words?.isEmpty() == true) listOf(SpeechPiece(value.practiceText, 0))
            else MessageSpeech.pieces(value)
        val first = pieces.firstOrNull()?.takeIf { it.text.isNotBlank() }
        if (first == null) {
            prewarmTracker.release(message)
            return
        }
        val spans = listOf(SpeechSpan(first.text, target))
        if (pair.isCached(spans)) {
            prewarmTracker.release(message)
            return
        }
        prewarmTracker.enqueue(message, spans)
        drainPrewarm()
    }

    private fun cancelPrewarm() {
        prewarmJob?.cancel()
        prewarmJob = null
        prewarmTracker.clear()
    }

    private fun drainPrewarm() {
        if (
            closed ||
                !ready ||
                !hasNeuralTts ||
                activeMessage != null ||
                rendering?.isActive == true ||
                prewarmJob?.isActive == true
        )
            return
        val (message, spans) = prewarmTracker.dequeue() ?: return
        var startedJob: Job? = null
        startedJob =
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    withContext(Dispatchers.IO) { pair.prewarm(spans) }
                } finally {
                    if (prewarmJob === startedJob) {
                        prewarmTracker.release(message)
                        prewarmJob = null
                        drainPrewarm()
                    }
                }
            }
        prewarmJob = startedJob
    }

    override fun toggle(message: String, spans: List<SpeechSpan>) = play(message, spans, null, null)

    private suspend fun drivePcmTrack(
        request: Int,
        message: String,
        next: PcmSpeechPlayer,
        timeline: PlaybackWords,
        first: TimedPcm,
        queue: Channel<TimedPcm>,
        trackSpeed: Float,
    ) {
        timeline.append(first)
        next.append(first.wave) { markPlaybackStarted(request, message, next, trackSpeed) }
        for (piece in queue) {
            timeline.append(piece)
            next.append(piece.wave) {}
        }
        val beforeFinish = next.underruns
        withContext(Dispatchers.Main.immediate) {
            if (request == epoch) outputUnderruns = beforeFinish
        }
        next.finish()
        val afterFinish = next.underruns
        if (request == epoch) endOfStreamUnderruns = afterFinish - beforeFinish
    }

    private suspend fun markPlaybackStarted(
        request: Int,
        message: String,
        next: PcmSpeechPlayer,
        trackSpeed: Float,
    ) =
        withContext(Dispatchers.Main.immediate) {
            if (request != epoch) return@withContext
            if (trackSpeed != SpeechCadencePolicy.NORMAL_RATE && !next.playbackParamsApplied) {
                audioTrackSupportsSpeed = false
            }
            state = SpeechState.PLAYING
            AudioQualificationHooks.emit("pcm_started", message)
        }

    private suspend fun streamQueueToTrack(
        request: Int,
        message: String,
        first: TimedPcm,
        queue: Channel<TimedPcm>,
        trackSpeed: Float,
        requireSpeed: Boolean,
    ) = coroutineScope {
        outputUnderruns = 0
        endOfStreamUnderruns = 0
        val timeline = PlaybackWords()
        val observe = launch {
            while (request == epoch) {
                val activePlayer = player
                if (state == SpeechState.PLAYING && activePlayer != null) {
                    playingWord = timeline.at(activePlayer.playedFrames)
                }
                delay(16)
            }
        }
        try {
            withContext(Dispatchers.IO) {
                if (closed || request != epoch) throw CancellationException("Playback stopped")
                val next =
                    PcmSpeechPlayer(
                        first.wave.sampleRate,
                        first.wave.channels,
                        attributes,
                        playbackSpeed = trackSpeed,
                        requirePlaybackSpeed = requireSpeed,
                        playbackParamsApplier =
                            playbackParamsApplierForTest ?: { t, p -> t.playbackParams = p },
                    )
                next.useOnOwnerThread {
                    player = next
                    try {
                        drivePcmTrack(request, message, next, timeline, first, queue, trackSpeed)
                    } finally {
                        if (player === next) player = null
                    }
                }
            }
        } finally {
            observe.cancel()
        }
    }

    private fun play(
        message: String,
        spans: List<SpeechSpan>,
        value: FullMessageTranslation?,
        focusedWordIndex: Int?,
    ) {
        check(Looper.myLooper() == Looper.getMainLooper())
        require(spans.all { it.language == target }) {
            "Message playback uses only the practice language"
        }
        AudioQualificationHooks.emit(
            "speech_request",
            message,
            "closed" to closed,
            "ready" to ready,
            "practice_language" to target,
            "practice_text" to spans.joinToString("") { it.text },
        )
        if (closed || !ready || CallAudioArbitration.isVoiceCallActive) return
        if (BuildConfig.DEBUG) qualificationInput?.invoke(message, spans)
        val priorPrewarm = prewarmJob
        val priorRendering = rendering
        // Rapidly tapping advances cleanly without resetting cadence or bouncing OS audio focus.
        stopInternal(resetCadence = false, keepFocus = focusRequest != null)
        val chunks =
            if (value != null && value.words?.isEmpty() != true) {
                MessageSpeech.pieces(value, focusedWordIndex)
            } else {
                SpeechChunks.plan(spans).map { chunk ->
                    SpeechPiece(chunk.joinToString("") { it.text }, 0)
                }
            }
        val cycleTargetId = "$message\u0000${chunks.joinToString(" ") { it.text }.trim()}"
        val request = epoch
        activeMessage = message
        activeCycleTargetId = cycleTargetId
        activePronunciationLabel = null
        activePronunciationMessageId = null
        state = SpeechState.RENDERING
        setError(null)
        rendering =
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    priorPrewarm?.join()
                    priorRendering?.join()
                    val planned =
                        withContext(Dispatchers.IO) {
                            pronunciationBridge.planNextTap(
                                context = context,
                                targetId = cycleTargetId,
                                pieceTexts = chunks.map { it.text },
                                language = target,
                                hasNeuralTts = hasNeuralTts,
                                supportsHumanSlow = audioTrackSupportsSpeed,
                            )
                        }
                    if (closed || request != epoch) throw CancellationException("Playback stopped")
                    if (planned == null && !hasNeuralTts) {
                        stopInternal(resetCadence = false)
                        setMissingSystemVoiceError()
                        return@launch
                    }
                    val playbackRate =
                        planned?.decision?.playbackRate ?: SpeechCadencePolicy.NORMAL_RATE
                    activeRate = playbackRate
                    activePronunciationLabel = planned?.decision?.label
                    activePronunciationMessageId =
                        if (activePronunciationLabel != null) message else null
                    val trackSpeed =
                        if (audioTrackSupportsSpeed) playbackRate
                        else SpeechCadencePolicy.NORMAL_RATE
                    val synthesisRate =
                        if (
                            playbackRate == SpeechCadencePolicy.NORMAL_RATE ||
                                audioTrackSupportsSpeed
                        ) {
                            SpeechCadencePolicy.NORMAL_RATE
                        } else {
                            playbackRate
                        }
                    fun buildNeuralRenderer(
                        rate: Float,
                        projectionProvider: (suspend () -> SpeechProjection?)?,
                    ) =
                        TimedSpeech(
                            pair,
                            target,
                            projection = null,
                            fullUtterance = value?.words == null || value.words.isEmpty(),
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
                    var playbackCompleted = false
                    coroutineScope {
                        val queue = Channel<TimedPcm>(capacity = 2)
                        val projectionJob = value?.let {
                            async(Dispatchers.Default) { SpeechProjection.build(context, it) }
                        }
                        val projectionProvider = projectionJob?.let { job ->
                            suspend { job.await() }
                        }
                        val producer =
                            launch(Dispatchers.IO) {
                                try {
                                    val neuralRenderer =
                                        if (hasNeuralTts) {
                                            buildNeuralRenderer(synthesisRate, projectionProvider)
                                        } else null
                                    val emittedHuman =
                                        enqueuePlannedSpeechChunks(
                                            chunks = chunks,
                                            planned = planned,
                                            pronunciationBridge = pronunciationBridge,
                                            pair = pair,
                                            hasNeuralTts = hasNeuralTts,
                                            neuralRenderer = neuralRenderer,
                                            projectionProvider = projectionProvider,
                                            queue = queue,
                                            onRenderedSourceCounts = { h, s ->
                                                updateHonestPronunciationLabel(
                                                    this,
                                                    request,
                                                    message,
                                                    planned,
                                                    h,
                                                    s,
                                                )
                                            },
                                        )
                                    if (!emittedHuman && neuralRenderer != null) {
                                        updateNeuralFallbackLabel(
                                            request,
                                            message,
                                            planned,
                                            playbackRate,
                                        )
                                    }
                                } finally {
                                    queue.close()
                                }
                            }
                        val first = queue.receiveCatching().getOrNull()
                        if (first == null) {
                            if (request == epoch && !hasNeuralTts) {
                                stopInternal(resetCadence = false)
                                setMissingSystemVoiceError()
                            }
                            return@coroutineScope
                        }
                        if (closed || request != epoch)
                            throw CancellationException("Playback stopped")
                        if (!requestFocus(request)) {
                            stop()
                            setError(context.getString(R.string.audio_busy))
                            return@coroutineScope
                        }
                        val requireHumanSlow =
                            planned?.decision?.isRecordedMode == true &&
                                trackSpeed != SpeechCadencePolicy.NORMAL_RATE
                        try {
                            streamQueueToTrack(
                                request,
                                message,
                                first,
                                queue,
                                trackSpeed,
                                requireHumanSlow,
                            )
                            playbackCompleted = true
                        } catch (_: PlaybackSpeedUnsupportedException) {
                            audioTrackSupportsSpeed = false
                            player = null
                            if (hasNeuralTts) {
                                producer.cancel()
                                queue.cancel()
                                activePronunciationLabel =
                                    context.getString(R.string.pronunciation_mode_neural_slow)
                                activePronunciationMessageId = message
                                val fallbackQueue = Channel<TimedPcm>(capacity = 2)
                                launch(Dispatchers.IO) {
                                    try {
                                        val slowNeural =
                                            buildNeuralRenderer(playbackRate, projectionProvider)
                                        for (chunk in chunks) slowNeural.enqueue(
                                            chunk,
                                            fallbackQueue,
                                        )
                                    } finally {
                                        fallbackQueue.close()
                                    }
                                }
                                val slowFirst = fallbackQueue.receiveCatching().getOrNull()
                                if (slowFirst != null && !closed && request == epoch) {
                                    streamQueueToTrack(
                                        request,
                                        message,
                                        slowFirst,
                                        fallbackQueue,
                                        SpeechCadencePolicy.NORMAL_RATE,
                                        requireSpeed = false,
                                    )
                                    playbackCompleted = true
                                }
                            } else {
                                val honestDecision =
                                    planned?.decision?.cycleDecision?.let {
                                        HumanPronunciationBridge.resolvePlaybackSpeedSupport(
                                            it,
                                            supportsHumanSlow = false,
                                            hasNeuralTts = false,
                                        )
                                    }
                                activePronunciationLabel = honestDecision?.let {
                                    HumanPronunciationBridge.formatModeLabel(context, it)
                                }
                                activePronunciationMessageId =
                                    if (activePronunciationLabel != null) message else null
                                activeRate = SpeechCadencePolicy.NORMAL_RATE
                                streamQueueToTrack(
                                    request,
                                    message,
                                    first,
                                    queue,
                                    SpeechCadencePolicy.NORMAL_RATE,
                                    requireSpeed = false,
                                )
                                playbackCompleted = true
                            }
                        }
                    }
                    if (request == epoch && playbackCompleted) {
                        AudioQualificationHooks.emit("pcm_completed", message)
                        stopInternal(resetCadence = false, preserveModeLabel = true)
                        pronunciationBridge.onPlaybackEnded(cycleTargetId)
                        scheduleModeLabelFade(message, activePronunciationLabel)
                    }
                } catch (_: TimeoutCancellationException) {
                    if (request == epoch) {
                        stop()
                        setError(context.getString(R.string.audio_play_failed))
                    }
                } catch (cancelled: CancellationException) {
                    if (request == epoch) stop()
                    throw cancelled
                } catch (failure: Exception) {
                    AudioQualificationHooks.emit(
                        "speech_failure",
                        message,
                        "failure" to failure.javaClass.name,
                    )
                    if (request == epoch) {
                        stop()
                        setError(context.getString(R.string.audio_play_failed))
                    }
                }
            }
    }

    private fun scheduleModeLabelFade(message: String, label: String?) {
        modeLabelFadeJob?.cancel()
        if (label == null) return
        val holdMs = modeLabelHoldAfterPlaybackMs
        modeLabelFadeJob =
            scope.launch(Dispatchers.Main.immediate) {
                delay(holdMs)
                if (
                    activeMessage == null &&
                        activePronunciationMessageId == message &&
                        activePronunciationLabel == label
                ) {
                    activePronunciationLabel = null
                    activePronunciationMessageId = null
                }
            }
    }

    override fun stopFromMessageTap(message: String) {
        val matches = activeMessage == message
        val endedTarget = activeCycleTargetId
        stopInternal(resetCadence = !matches)
        if (matches && endedTarget != null) pronunciationBridge.onPlaybackEnded(endedTarget)
    }

    override fun resetCadence() {
        pronunciationBridge.reset()
        activeCycleTargetId = null
        activeRate = SpeechCadencePolicy.NORMAL_RATE
    }

    /** Reading changes, navigation and interruptions invalidate pending audio too. */
    override fun stop() = stopInternal(resetCadence = true)

    private fun stopInternal(
        resetCadence: Boolean,
        preserveModeLabel: Boolean = false,
        keepFocus: Boolean = false,
    ) {
        activeMessage?.let {
            AudioQualificationHooks.emit("speech_stopped", it, "state" to state.name)
        }
        epoch++
        cancelPrewarm()
        modeLabelFadeJob?.cancel()
        modeLabelFadeJob = null
        rendering?.cancel()
        rendering = null
        try {
            // Non-blocking signal only; the IO playback coroutine owns AudioTrack stop/release.
            player?.requestStop()
        } finally {
            player = null
            if (!keepFocus) {
                focusRequest?.let { audio.abandonAudioFocusRequest(it) }
                focusRequest = null
                focusHeldEpoch = -1
            }
        }
        playingWord = null
        activeMessage = null
        if (!preserveModeLabel) {
            activePronunciationLabel = null
            activePronunciationMessageId = null
        }
        activeCycleTargetId = null
        if (resetCadence) resetCadence() else activeRate = SpeechCadencePolicy.NORMAL_RATE
        if (ready) state = SpeechState.READY
    }

    private fun updateHonestPronunciationLabel(
        uiScope: CoroutineScope,
        request: Int,
        message: String,
        planned: HumanPronunciationBridge.PlannedUtterance?,
        humanWords: Int,
        studioWords: Int,
    ) {
        if (planned == null) return
        val honest =
            HumanPronunciationBridge.formatRenderedLabel(
                context,
                planned.decision.cycleDecision,
                humanWords,
                studioWords,
            )
        uiScope.launch(Dispatchers.Main.immediate) {
            if (request == epoch) {
                activePronunciationLabel = honest
                activePronunciationMessageId = message
            }
        }
    }

    private suspend fun updateNeuralFallbackLabel(
        request: Int,
        message: String,
        planned: HumanPronunciationBridge.PlannedUtterance?,
        playbackRate: Float,
    ) {
        if (planned == null || !planned.decision.isRecordedMode) return
        withContext(Dispatchers.Main.immediate) {
            if (request == epoch) {
                activePronunciationLabel =
                    context.getString(
                        if (playbackRate < 0.99f) R.string.pronunciation_mode_neural_slow
                        else R.string.pronunciation_mode_neural
                    )
                activePronunciationMessageId = message
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        CallAudioArbitration.unregisterTtsStopHook(this)
        co.fallsoft.vipi.transport.MediaAudioHandoff.unregister(this)
        stop()
        preparation?.cancel()
        preparation = null
        context.unregisterReceiver(noisy)
        pair.close()
        audioLifetime.close()
    }

    companion object {
        const val MODE_LABEL_HOLD_AFTER_PLAYBACK_MS = 2_200L
    }
}
