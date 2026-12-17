package co.fallsoft.vipi.speech

import android.content.Context
import android.util.AtomicFile
import androidx.annotation.Keep
import co.fallsoft.vipi.readings.JapaneseSpeechReading
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/*
 * SwahiliSpeech — bundled offline eSpeak-NG + Sonic JNI speech synthesizer.
 *
 * Ownership: Extracts versioned voice assets, drives libvipi_speech.so JNI synthesis calls
 * (prepareNative / renderNative), and enforces cancellation/frame callbacks via Job.
 * Threading/persistence: Single-flight Mutex protects native global eSpeak-NG state; asset
 * extraction uses AtomicFile into app-private storage.
 * Security/failure invariants: All synthesis runs 100% offline in-process; SwahiliSpeech.Job
 * callbacks are @Keep-annotated and ProGuard-preserved for R8 JNI ABI safety.
 */
/** Reading the picker inventory does not initialize the native synthesizer. */
internal object BundledVoiceData {
    const val ASSETS = "speech/espeak-ng-699e7969"
    private var cachedVoices: Map<String, String>? = null

    fun manifest(context: Context) =
        JSONObject(
            context.assets.open("$ASSETS/manifest.json").bufferedReader().use { it.readText() }
        )

    @Synchronized
    fun voices(context: Context): Map<String, String> =
        cachedVoices
            ?: run {
                val profiles = manifest(context).getJSONObject("voices")
                profiles
                    .keys()
                    .asSequence()
                    .associateWith { profiles.getJSONObject(it).getString("voice") }
                    .also { cachedVoices = it }
            }
}

/** Pinned offline fallback. C state has exactly one serialized owner. */
@Keep
internal object SwahiliSpeech {
    // Keep existing verified installations in their original private directory.
    const val IDENTIFIER = "espeak-ng-699e7969-sw"
    private val mutex = Mutex()
    private var preparedRoot: String? = null

    @Keep
    class Job {
        private val cancelled = AtomicBoolean(false)
        private val frames = AtomicInteger(0)

        fun cancel() {
            cancelled.set(true)
        }

        @Keep fun isCancelled() = cancelled.get()

        @Keep
        fun onFrames(count: Int) {
            frames.addAndGet(count)
        }

        fun generatedFrames() = frames.get()
    }

    init {
        System.loadLibrary("vipi_speech")
    }

    @JvmStatic private external fun prepareNative(root: String): Int

    @JvmStatic
    private external fun renderNative(
        text: ByteArray,
        destination: String,
        job: Job,
        language: String,
    ): IntArray

    @JvmStatic private external fun phonemizeNative(text: ByteArray, voiceName: String): String?

    fun identifier(language: String) = "espeak-ng-699e7969-$language"

    /**
     * Converts UTF-8 text into newline-separated IPA phoneme sentences using the bundled eSpeak-NG
     * phonemizer (no audio synthesis), feeding downloaded Piper VITS ONNX neural voices.
     */
    suspend fun phonemize(context: Context, text: String, voiceName: String): List<String> {
        require(text.isNotBlank() && '\u0000' !in text)
        prepare(context, "sw")
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                ensureActive()
                val raw =
                    phonemizeNative(text.toByteArray(Charsets.UTF_8), voiceName)
                        ?: throw java.io.IOException("Failed to phonemize text for $voiceName")
                raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            }
        }
    }

    private fun needsPreparation(root: File): Boolean =
        preparedRoot != root.path || !File(root, "espeak-ng-data/phontab").isFile

    suspend fun prepare(context: Context, language: String = "sw"): String = mutex.withLock {
        require(language in BundledVoiceData.voices(context))
        withContext(Dispatchers.IO) {
            val root = File(context.noBackupFilesDir, "speech/$IDENTIFIER").apply { mkdirs() }
            if (needsPreparation(root)) {
                val manifest = BundledVoiceData.manifest(context)
                val files = manifest.getJSONArray("files")
                for (index in 0 until files.length()) {
                    ensureActive()
                    val row = files.getJSONObject(index)
                    val name = row.getString("path")
                    require(
                        name.startsWith("espeak-ng-data/") &&
                            name.split('/').none { it in setOf("", ".", "..") }
                    )
                    val file = File(root, name)
                    fun matches() =
                        file.isFile &&
                            file.length() == row.getLong("bytes") &&
                            file.inputStream().use { stream ->
                                val digest = MessageDigest.getInstance("SHA-256")
                                val buffer = ByteArray(65536)
                                while (true) {
                                    ensureActive()
                                    val count = stream.read(buffer)
                                    if (count < 0) break
                                    digest.update(buffer, 0, count)
                                }
                                digest.digest().joinToString("") { "%02x".format(it) } ==
                                    row.getString("sha256")
                            }
                    if (!matches()) {
                        file.parentFile!!.mkdirs()
                        val atomic = AtomicFile(file)
                        val output = atomic.startWrite()
                        try {
                            context.assets.open("${BundledVoiceData.ASSETS}/$name").use { input ->
                                val buffer = ByteArray(65536)
                                var total = 0L
                                while (true) {
                                    ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= row.getLong("bytes"))
                                    output.write(buffer, 0, count)
                                }
                            }
                            atomic.finishWrite(output)
                        } catch (error: Throwable) {
                            atomic.failWrite(output)
                            throw error
                        }
                        require(matches()) { "Bundled speech data failed verification" }
                    }
                    check(file.setWritable(false, true))
                }
                check(prepareNative(root.path) > 0)
                preparedRoot = root.path
            }
            identifier(language)
        }
    }

    suspend fun render(
        context: Context,
        text: String,
        destination: File,
        job: Job,
        language: String = "sw",
    ): RenderedSpeech {
        require(text.isNotBlank() && '\u0000' !in text)
        prepare(context, language)
        return mutex.withLock {
            try {
                withContext(Dispatchers.IO) {
                    ensureActive()
                    if (job.isCancelled()) throw CancellationException("Speech cancelled")
                    suspendCancellableCoroutine { continuation ->
                        continuation.invokeOnCancellation { job.cancel() }
                        try {
                            val japanese =
                                if (language == "ja") JapaneseSpeechReading.pronunciation(text)
                                else null
                            val spoken = japanese?.first ?: text
                            ensureActive()
                            val result =
                                renderNative(
                                    spoken.toByteArray(Charsets.UTF_8),
                                    destination.path,
                                    job,
                                    BundledVoiceData.voices(context).getValue(language),
                                )
                            if (job.isCancelled()) throw CancellationException("Speech cancelled")
                            val count = spoken.codePointCount(0, spoken.length)
                            val marks = buildList {
                                for (i in 2 until result.size step 3) {
                                    val start = result[i]
                                    val length = result[i + 1]
                                    if (start !in 0 until count || length !in 1..(count - start))
                                        continue
                                    val range =
                                        spoken.offsetByCodePoints(0, start) until
                                            spoken.offsetByCodePoints(0, start + length)
                                    val surface =
                                        if (japanese == null) range
                                        else japanese.second.word(range).reading ?: continue
                                    val frame = result[i + 2]
                                    if (frame in 0 until result[1])
                                        add(SpeechMark(surface.first, surface.last + 1, frame))
                                }
                            }
                            val speech =
                                RenderedSpeech(
                                    destination,
                                    result[1] * 1000.0 / result[0],
                                    result[0],
                                    1,
                                    marks,
                                )
                            if (continuation.isActive) continuation.resume(speech)
                            else destination.delete()
                        } catch (error: Throwable) {
                            destination.delete()
                            val failure =
                                if (job.isCancelled())
                                    CancellationException("Speech cancelled").apply {
                                        initCause(error)
                                    }
                                else error
                            if (continuation.isActive) continuation.resumeWithException(failure)
                        }
                    }
                }
            } catch (error: Throwable) {
                job.cancel()
                destination.delete()
                throw error
            }
        }
    }
}
