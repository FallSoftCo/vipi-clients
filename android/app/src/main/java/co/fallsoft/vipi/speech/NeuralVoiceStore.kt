package co.fallsoft.vipi.speech

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

internal sealed interface NeuralVoiceState {
    data object Idle : NeuralVoiceState

    data class Downloading(val progress: Float) : NeuralVoiceState

    data object Installed : NeuralVoiceState

    data object Failed : NeuralVoiceState
}

/**
 * Account-independent on-device downloader & SHA-256 verified store for Vipi's neural VITS voice
 * packs. Models live under `noBackupFilesDir/speech/neural/<voiceId>/` and are verified byte-for-
 * byte before atomic publish. Zero plaintext messages ever touch the network.
 */
internal object NeuralVoiceStore {
    private const val ROOT_DIR = "speech/neural"
    private const val MODEL_FILE = "model.onnx"
    private const val CONFIG_FILE = "model.onnx.json"
    private const val MARKER_FILE = "verified.sha256"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = mutableMapOf<String, Job>()
    private val jobLock = Any()

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    var revision by mutableIntStateOf(0)
        private set

    val states = mutableStateMapOf<String, NeuralVoiceState>()

    private fun voiceDir(context: Context, spec: NeuralVoiceSpec): File =
        File(context.applicationContext.noBackupFilesDir, "$ROOT_DIR/${spec.id}")

    private fun markerValue(spec: NeuralVoiceSpec): String =
        "${spec.onnxSha256}:${spec.configSha256}"

    fun isInstalled(context: Context, language: String): Boolean =
        installedFiles(context, language) != null

    fun installedFiles(context: Context, language: String): Pair<File, File>? {
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return null
        val dir = voiceDir(context, spec)
        val model = File(dir, MODEL_FILE)
        val config = File(dir, CONFIG_FILE)
        val marker = File(dir, MARKER_FILE)
        if (!model.isFile || !config.isFile || !marker.isFile) return null
        if (model.length() != spec.onnxBytes || config.length() != spec.configBytes) return null
        val saved = runCatching { marker.readText().trim() }.getOrNull() ?: return null
        return if (saved == markerValue(spec)) model to config else null
    }

    fun stateFor(context: Context, language: String): NeuralVoiceState {
        val current = states[language]
        if (current is NeuralVoiceState.Downloading) return current
        if (isInstalled(context, language)) return NeuralVoiceState.Installed
        return current ?: NeuralVoiceState.Idle
    }

    fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun startDownload(context: Context, language: String, allowCellular: Boolean = true): Boolean {
        val app = context.applicationContext
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return false
        if (isInstalled(app, language)) {
            updateState(language, NeuralVoiceState.Installed)
            return false
        }
        if (!canDownloadOnNetwork(app, allowCellular)) return false
        synchronized(jobLock) {
            if (activeJobs[language]?.isActive == true) return true
            activeJobs[language] = scope.launch {
                updateState(language, NeuralVoiceState.Downloading(0f))
                try {
                    downloadSpec(app, spec) { progress ->
                        updateState(language, NeuralVoiceState.Downloading(progress))
                    }
                    updateState(language, NeuralVoiceState.Installed, bumpRevision = true)
                } catch (cancelled: CancellationException) {
                    updateState(language, NeuralVoiceState.Idle)
                    throw cancelled
                } catch (_: Exception) {
                    updateState(language, NeuralVoiceState.Failed)
                } finally {
                    synchronized(jobLock) { activeJobs.remove(language) }
                }
            }
        }
        return true
    }

    fun cancelDownload(language: String) {
        synchronized(jobLock) {
            activeJobs.remove(language)?.cancel()
        }
        updateState(language, NeuralVoiceState.Idle)
    }

    suspend fun remove(context: Context, language: String) {
        val app = context.applicationContext
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return
        cancelDownload(language)
        NeuralSpeech.evict(spec.id)
        withContext(Dispatchers.IO) { voiceDir(app, spec).deleteRecursively() }
        updateState(language, NeuralVoiceState.Idle, bumpRevision = true)
    }

    /**
     * Checks whether Google Speech Services already has an offline voice for [language]; if not,
     * automatically starts downloading Vipi's curated neural voice pack in the background.
     */
    suspend fun autoDownloadIfNeeded(
        context: Context,
        language: String,
        allowCellular: Boolean = true,
    ) {
        val app = context.applicationContext
        if (NeuralVoiceCatalog.forLanguage(language) == null) return
        if (isInstalled(app, language)) return
        if (!canDownloadOnNetwork(app, allowCellular)) return
        if (hasGoogleOfflineVoice(app, language)) return
        startDownload(app, language, allowCellular)
    }

    fun googleVoiceInstallIntent(context: Context): Intent {
        val installed = installedTtsEnginePackages(context.applicationContext)
        return if (GOOGLE_TTS_ENGINE in installed) {
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(GOOGLE_TTS_ENGINE)
        } else {
            Intent("com.android.settings.TTS_SETTINGS")
        }
    }

    fun hasGoogleTtsEngine(context: Context): Boolean =
        GOOGLE_TTS_ENGINE in installedTtsEnginePackages(context.applicationContext)

    private fun updateState(
        language: String,
        state: NeuralVoiceState,
        bumpRevision: Boolean = false,
    ) {
        scope.launch(Dispatchers.Main.immediate) {
            states[language] = state
            if (bumpRevision) revision++
        }
    }

    private suspend fun downloadSpec(
        context: Context,
        spec: NeuralVoiceSpec,
        onProgress: (Float) -> Unit,
    ) =
        withContext(Dispatchers.IO) {
            val dir = voiceDir(context, spec).apply { check(isDirectory || mkdirs()) }
            val configTarget = File(dir, CONFIG_FILE)
            val modelTarget = File(dir, MODEL_FILE)
            val marker = File(dir, MARKER_FILE)

            downloadVerifiedFile(
                url = spec.configUrl,
                target = configTarget,
                expectedBytes = spec.configBytes,
                expectedSha256 = spec.configSha256,
                onBytes = {},
            )
            var lastReported = -1
            downloadVerifiedFile(
                url = spec.onnxUrl,
                target = modelTarget,
                expectedBytes = spec.onnxBytes,
                expectedSha256 = spec.onnxSha256,
                onBytes = { read ->
                    val pct = ((read * 100L) / spec.onnxBytes).toInt().coerceIn(0, 100)
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct / 100f)
                    }
                },
            )
            val markerTemp = File(dir, "$MARKER_FILE.partial")
            markerTemp.writeText(markerValue(spec))
            if (!markerTemp.renameTo(marker)) {
                marker.writeText(markerValue(spec))
                markerTemp.delete()
            }
        }

    private suspend fun downloadVerifiedFile(
        url: String,
        target: File,
        expectedBytes: Long,
        expectedSha256: String,
        onBytes: (Long) -> Unit,
    ) =
        withContext(Dispatchers.IO) {
            if (
                target.isFile &&
                    target.length() == expectedBytes &&
                    sha256Of(target) == expectedSha256
            ) {
                onBytes(expectedBytes)
                return@withContext
            }
            val temp = File(target.parentFile, "${target.name}.partial")
            try {
                val req = Request.Builder().url(url).get().build()
                http.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Voice download HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty voice download body")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(temp).use { output ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > expectedBytes) {
                                    throw IOException("Voice download exceeded expected size")
                                }
                                digest.update(buffer, 0, n)
                                output.write(buffer, 0, n)
                                onBytes(total)
                            }
                            output.flush()
                            output.fd.sync()
                        }
                    }
                    if (total != expectedBytes) {
                        throw IOException("Voice download incomplete ($total != $expectedBytes)")
                    }
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha256) {
                        throw IOException("Voice download SHA-256 mismatch")
                    }
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    throw IOException("Could not publish verified neural voice file")
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
