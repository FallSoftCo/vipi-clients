package co.fallsoft.vipi.alonetime

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesized ambient soundscapes available inside the Alone Time Sanctuary (zero assets/network).
 */
enum class SanctuarySoundscape(
    val wireId: String,
    val label: String,
    val subtitle: String,
    val glyph: String,
) {
    RAIN_ON_PAPER(
        wireId = "rain_on_paper",
        label = "Rain",
        subtitle = "Rain on paper roof",
        glyph = "🌧",
    ),
    WARM_HEARTH(
        wireId = "warm_hearth",
        label = "Hearth",
        subtitle = "Warm gentle crackle",
        glyph = "🔥",
    ),
    NIGHT_BREEZE(
        wireId = "night_breeze",
        label = "Breeze",
        subtitle = "Soft night wind",
        glyph = "🍃",
    ),
    STILL_SILENCE(
        wireId = "still_silence",
        label = "Silence",
        subtitle = "Pure haptic calm",
        glyph = "○",
    );

    companion object {
        fun fromWire(raw: String?): SanctuarySoundscape =
            entries.firstOrNull { it.wireId == raw } ?: STILL_SILENCE
    }
}

/**
 * Pure-JVM sample generator for [SanctuaryAmbientAudioEngine]. Deterministic when seeded and
 * strictly bounded to `[-1f, 1f]` for safe 16-bit PCM output and unit testability.
 */
internal class SanctuaryNoiseSynthesizer(
    private val sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    seed: Long = 42_017L,
) {
    private val rng = Random(seed)
    private var brownState = 0f
    private var lpState = 0f
    private var bpLow = 0f
    private var bpBand = 0f
    private var dropletEnv = 0f
    private var crackleEnv = 0f
    private var crackleLowEnv = 0f
    private var phaseA = 0.0
    private var phaseB = 0.0
    private var fadeGain = 0f

    fun fillBuffer(
        mode: SanctuarySoundscape,
        target: ShortArray,
        masterGain: Float = DEFAULT_MASTER_GAIN,
        activeFadeTarget: Float = 1f,
    ): Int {
        if (mode == SanctuarySoundscape.STILL_SILENCE && fadeGain <= 0.0005f) {
            target.fill(0)
            return 0
        }
        val safeMaster = masterGain.coerceIn(0f, 1f)
        val fadeStep = 1f / (sampleRateHz * 0.25f)
        var nonZero = 0
        for (i in target.indices) {
            val targetGain = if (mode == SanctuarySoundscape.STILL_SILENCE) 0f else activeFadeTarget
            fadeGain += (targetGain - fadeGain).coerceIn(-fadeStep, fadeStep)
            val raw =
                when (mode) {
                    SanctuarySoundscape.RAIN_ON_PAPER -> nextRainSample()
                    SanctuarySoundscape.WARM_HEARTH -> nextHearthSample()
                    SanctuarySoundscape.NIGHT_BREEZE -> nextBreezeSample()
                    SanctuarySoundscape.STILL_SILENCE -> 0f
                }
            val scaled = (raw * fadeGain * safeMaster).coerceIn(-0.98f, 0.98f)
            val pcm = (scaled * Short.MAX_VALUE).toInt().toShort()
            target[i] = pcm
            if (pcm.toInt() != 0) nonZero++
        }
        return nonZero
    }

    private fun white(): Float = rng.nextFloat() * 2f - 1f

    private fun nextRainSample(): Float {
        val w = white()
        // Warm pink-leaning brown noise bed.
        brownState = (brownState + w * 0.032f).coerceIn(-1f, 1f) * 0.992f
        val pinkBlend = brownState * 0.72f + w * 0.11f
        lpState += (pinkBlend - lpState) * 0.18f
        // Soft randomized roof droplets with quick exponential decay.
        if (rng.nextFloat() < 0.0011f) {
            dropletEnv = 0.28f + rng.nextFloat() * 0.34f
        }
        dropletEnv *= 0.9915f
        val droplet = dropletEnv * white() * 0.55f
        return (lpState * 0.85f + droplet).coerceIn(-1f, 1f)
    }

    private fun nextHearthSample(): Float {
        val w = white()
        // Cozy low rumble bed.
        brownState = (brownState + w * 0.025f).coerceIn(-1f, 1f) * 0.995f
        lpState += (brownState - lpState) * 0.05f
        phaseA += (2.0 * PI * 0.17) / sampleRateHz
        val swell = 0.78f + 0.22f * sin(phaseA).toFloat()
        // Occasional soft wood crackle pops.
        if (rng.nextFloat() < 0.00042f) {
            crackleEnv = 0.45f + rng.nextFloat() * 0.40f
        }
        crackleEnv *= 0.968f
        if (rng.nextFloat() < 0.00018f) {
            crackleLowEnv = 0.32f + rng.nextFloat() * 0.25f
        }
        crackleLowEnv *= 0.994f
        val pop = crackleEnv * (w * 0.9f) + crackleLowEnv * brownState
        return (lpState * 1.15f * swell + pop * 0.55f).coerceIn(-1f, 1f)
    }

    private fun nextBreezeSample(): Float {
        val w = white()
        phaseA += (2.0 * PI * 0.085) / sampleRateHz
        phaseB += (2.0 * PI * 0.031) / sampleRateHz
        val sweep = (0.5f + 0.5f * sin(phaseA).toFloat()) * (0.65f + 0.35f * sin(phaseB).toFloat())
        // Gentle two-pole resonant wind filter.
        val cutoff = 0.025f + sweep * 0.09f
        val q = 0.26f
        bpLow += cutoff * bpBand
        val high = w - bpLow - q * bpBand
        bpBand += cutoff * high
        bpLow = bpLow.coerceIn(-1.5f, 1.5f)
        bpBand = bpBand.coerceIn(-1.5f, 1.5f)
        val env = 0.35f + 0.55f * sweep
        return (bpBand * env * 0.58f + bpLow * 0.12f).coerceIn(-1f, 1f)
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 22_050
        const val DEFAULT_MASTER_GAIN = 0.42f
    }
}

/**
 * Real streaming [AudioTrack] synthesizer for Alone Time ambient soundscapes.
 *
 * Strictly zero idle CPU when [SanctuarySoundscape.STILL_SILENCE] or paused/stopped, and releases
 * native `AudioTrack` resources reliably inside `try/finally`.
 */
internal class SanctuaryAmbientAudioEngine(
    private val context: Context? = null,
    private val sampleRateHz: Int = SanctuaryNoiseSynthesizer.DEFAULT_SAMPLE_RATE_HZ,
) {
    private class WorkerSession(
        val active: AtomicBoolean = AtomicBoolean(true),
        @Volatile var track: AudioTrack? = null,
        val focusRequest: AtomicReference<AudioFocusRequest?> = AtomicReference(null),
    )

    private val audioManager: AudioManager? =
        context?.applicationContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val activeSoundscape = AtomicReference(SanctuarySoundscape.STILL_SILENCE)
    private val currentSession = AtomicReference<WorkerSession?>(null)
    @Volatile private var worker: Thread? = null

    val currentSoundscape: SanctuarySoundscape
        get() = activeSoundscape.get()

    val isPlaying: Boolean
        get() =
            currentSession.get()?.active?.get() == true &&
                activeSoundscape.get() != SanctuarySoundscape.STILL_SILENCE

    @Synchronized
    fun select(soundscape: SanctuarySoundscape) {
        activeSoundscape.set(soundscape)
        if (soundscape == SanctuarySoundscape.STILL_SILENCE) {
            stop()
            return
        }
        val existing = currentSession.get()
        if (existing != null && existing.active.get() && worker?.isAlive == true) return
        startWorkerLocked()
    }

    @Synchronized
    fun stop() {
        val stopping = currentSession.getAndSet(null)
        val activeThread = worker
        worker = null
        if (stopping != null) {
            stopping.active.set(false)
            stopping.track?.let { t ->
                runCatching {
                    if (t.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        t.pause()
                    }
                    t.stop()
                }
            }
            stopping.focusRequest.getAndSet(null)?.let { req ->
                runCatching { audioManager?.abandonAudioFocusRequest(req) }
            }
        }
        if (activeThread != null && activeThread !== Thread.currentThread()) {
            activeThread.interrupt()
        }
    }

    private fun startWorkerLocked() {
        val session = WorkerSession()
        val attrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        val mgr = audioManager
        if (mgr != null) {
            val req =
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener { change ->
                        if (
                            change == AudioManager.AUDIOFOCUS_LOSS ||
                                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            stop()
                        }
                    }
                    .build()
            val granted = mgr.requestAudioFocus(req)
            if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                return
            }
            session.focusRequest.set(req)
        }
        currentSession.set(session)
        val thread =
            Thread(
                    { runSynthesisLoop(session, attrs) },
                    "vipi-sanctuary-audio",
                )
                .apply {
                    isDaemon = true
                    priority = Thread.NORM_PRIORITY - 1
                }
        worker = thread
        thread.start()
    }

    private fun runSynthesisLoop(session: WorkerSession, attrs: AudioAttributes) {
        val minBufBytes =
            AudioTrack.getMinBufferSize(
                sampleRateHz,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBufBytes <= 0) {
            session.active.set(false)
            currentSession.compareAndSet(session, null)
            session.focusRequest.getAndSet(null)?.let { req ->
                runCatching { audioManager?.abandonAudioFocusRequest(req) }
            }
            return
        }
        val chunkSamples = maxOf(minBufBytes / 2, 1_024)
        val pcmBuffer = ShortArray(chunkSamples)
        val synth = SanctuaryNoiseSynthesizer(sampleRateHz = sampleRateHz)
        var track: AudioTrack? = null
        try {
            val format =
                AudioFormat.Builder()
                    .setSampleRate(sampleRateHz)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            val created =
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(chunkSamples * 2 * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            if (created.state != AudioTrack.STATE_INITIALIZED) {
                created.release()
                return
            }
            track = created
            session.track = created
            if (!session.active.get()) return
            created.play()
            while (session.active.get() && !Thread.currentThread().isInterrupted) {
                val mode = activeSoundscape.get()
                val fadeTarget = if (mode == SanctuarySoundscape.STILL_SILENCE) 0f else 1f
                synth.fillBuffer(
                    mode = mode,
                    target = pcmBuffer,
                    activeFadeTarget = fadeTarget,
                )
                val written = created.write(pcmBuffer, 0, pcmBuffer.size)
                if (written < 0) break
                if (mode == SanctuarySoundscape.STILL_SILENCE) break
            }
        } catch (err: Exception) {
            android.util.Log.w(
                "SanctuaryAudio",
                "Ambient audio loop stopped: ${err.javaClass.simpleName}",
            )
        } finally {
            session.active.set(false)
            session.track = null
            currentSession.compareAndSet(session, null)
            session.focusRequest.getAndSet(null)?.let { req ->
                runCatching { audioManager?.abandonAudioFocusRequest(req) }
            }
            track?.let { active ->
                try {
                    if (active.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        active.pause()
                        active.flush()
                    }
                    active.stop()
                } catch (err: IllegalStateException) {
                    android.util.Log.d("SanctuaryAudio", "Track already stopped: ${err.message}")
                } finally {
                    active.release()
                }
            }
        }
    }
}
