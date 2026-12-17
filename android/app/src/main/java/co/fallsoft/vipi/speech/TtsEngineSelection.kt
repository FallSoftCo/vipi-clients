package co.fallsoft.vipi.speech

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import co.fallsoft.vipi.immersion.installedPracticeCode
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val GOOGLE_TTS_ENGINE = "com.google.android.tts"

/**
 * Determines the ordered list of Android TextToSpeech engines to probe for offline voices.
 *
 * Samsung devices default to `com.samsung.SMT`, which frequently lacks installed offline voices for
 * practice languages and previously caused Vipi to fall straight back to bundled eSpeak-NG even
 * when Google Speech Services (`com.google.android.tts` — the Pixel TTS engine) is already
 * installed. Probing Google TTS first gives Pixel-grade offline synthesis on Samsung devices with
 * zero APK size impact, while still falling back to Vipi's downloaded neural VITS voice, the system
 * default engine, and finally bundled eSpeak.
 *
 * A `null` entry represents the system default TTS engine.
 */
internal fun preferredTtsEngines(
    installedEnginePackages: Set<String>,
    defaultEngine: String? = null,
): List<String?> {
    if (GOOGLE_TTS_ENGINE !in installedEnginePackages) return listOf(null)
    return if (defaultEngine == GOOGLE_TTS_ENGINE) {
        listOf(GOOGLE_TTS_ENGINE)
    } else {
        listOf(GOOGLE_TTS_ENGINE, null)
    }
}

/**
 * Avoids opening a redundant second connection to the system default engine when the already-tried
 * preferred engine is itself the device default (e.g. Pixel phones).
 */
internal fun shouldTryNextTtsEngine(
    triedEngine: String?,
    nextEngine: String?,
    reportedDefaultEngine: String?,
): Boolean {
    if (nextEngine == null && triedEngine != null && triedEngine == reportedDefaultEngine) {
        return false
    }
    return true
}

internal fun installedTtsEnginePackages(context: Context): Set<String> = runCatching {
    context.packageManager
        .queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
        .mapNotNull { it.serviceInfo?.packageName }
        .toSet()
}
    .getOrDefault(emptySet())

internal fun createTextToSpeech(
    context: Context,
    enginePackage: String?,
    onInit: (Int) -> Unit,
): TextToSpeech =
    if (enginePackage == null) TextToSpeech(context.applicationContext, onInit)
    else TextToSpeech(context.applicationContext, onInit, enginePackage)

/**
 * Checks whether Google Speech Services (`com.google.android.tts`) has an offline voice installed.
 */
internal suspend fun hasGoogleOfflineVoice(context: Context, language: String): Boolean {
    val app = context.applicationContext
    if (GOOGLE_TTS_ENGINE !in installedTtsEnginePackages(app)) return false
    val ready = CompletableDeferred<Int>()
    val engine = createTextToSpeech(app, GOOGLE_TTS_ENGINE) { ready.complete(it) }
    return try {
        if (withTimeoutOrNull(4_000) { ready.await() } == TextToSpeech.SUCCESS) {
            engine.voices.orEmpty().any { it.installedPracticeCode() == language }
        } else false
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        false
    } finally {
        engine.shutdown()
    }
}

/**
 * Stateless warm TTS engine & verified-voice registry keyed by cache root so test contexts stay
 * isolated.
 */
internal object WarmTtsPool {
    internal data class Acquired(
        val tts: TextToSpeech,
        val ready: CompletableDeferred<Unit>,
        val selectedVoiceName: String?,
        val enginePackage: String?,
        val fallbackEngines: List<String?>,
    )

    private data class Entry(
        val tts: TextToSpeech,
        val ready: CompletableDeferred<Unit>,
        val selectedVoiceName: String?,
        val enginePackage: String?,
    )

    private val lock = Any()
    private val idle = mutableMapOf<Pair<String, String>, Entry>()
    private val warmedVoices = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private fun rootKey(context: Context): String = context.applicationContext.cacheDir.path

    fun isVoiceWarmed(voiceId: String): Boolean = warmedVoices.contains(voiceId)

    fun markVoiceWarmed(voiceId: String) {
        warmedVoices.add(voiceId)
    }

    fun acquire(context: Context, language: String): Acquired {
        val app = context.applicationContext
        val key = rootKey(app) to language
        synchronized(lock) {
            idle.remove(key)?.let { entry ->
                return Acquired(
                    entry.tts,
                    entry.ready,
                    entry.selectedVoiceName,
                    entry.enginePackage,
                    emptyList(),
                )
            }
        }
        val candidates = preferredTtsEngines(installedTtsEnginePackages(app))
        val firstEngine = candidates.first()
        val ready = CompletableDeferred<Unit>()
        val tts =
            createTextToSpeech(app, firstEngine) { status ->
                if (status == TextToSpeech.SUCCESS) ready.complete(Unit)
                else ready.completeExceptionally(OfflineVoiceUnavailable(language))
            }
        return Acquired(tts, ready, null, firstEngine, candidates.drop(1))
    }

    fun release(
        context: Context,
        language: String,
        tts: TextToSpeech,
        ready: CompletableDeferred<Unit>,
        selectedVoiceName: String?,
        enginePackage: String?,
    ) {
        val key = rootKey(context) to language
        tts.setOnUtteranceProgressListener(null)
        tts.stop()
        val replaced: Entry?
        synchronized(lock) {
            if (idle.size >= 4 && key !in idle) {
                val oldest = idle.keys.first()
                replaced = idle.remove(oldest)
            } else {
                replaced = idle[key]
            }
            idle[key] = Entry(tts, ready, selectedVoiceName, enginePackage)
        }
        replaced?.tts?.shutdown()
    }

    fun clearForRoot(context: Context) {
        val prefix = rootKey(context)
        val removed = mutableListOf<Entry>()
        synchronized(lock) {
            val it = idle.entries.iterator()
            while (it.hasNext()) {
                val next = it.next()
                if (next.key.first == prefix) {
                    removed += next.value
                    it.remove()
                }
            }
        }
        removed.forEach { entry ->
            entry.tts.stop()
            entry.tts.shutdown()
            entry.ready.cancel()
        }
    }

    suspend fun prewarm(context: Context, language: String) {
        val app = context.applicationContext
        val key = rootKey(app) to language
        val alreadyPooled = synchronized(lock) { key in idle }
        if (alreadyPooled) return
        var voice: LocalVoice? = null
        var temp: File? = null
        try {
            voice = withContext(Dispatchers.Main.immediate) { LocalVoice(app, language) }
            val voiceId = voice.select()
            if (!isVoiceWarmed(voiceId)) {
                temp =
                    withContext(Dispatchers.IO) {
                        File.createTempFile("warm-", ".wav", app.cacheDir)
                    }
                voice.render("1", temp)
                markVoiceWarmed(voiceId)
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Warmup is best-effort; voice initializes lazily during playback if needed.
        } finally {
            temp?.delete()
            voice?.let {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main.immediate) {
                    it.close()
                }
            }
        }
    }
}
