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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
    private val stateLock = Any()
    private val activeJobs = mutableMapOf<String, Job>()
    private val activeCalls = mutableMapOf<String, Call>()
    private val stateEpochs = mutableMapOf<String, Long>()
    private val hydratedLanguages = mutableSetOf<String>()
    private val hydratingLanguages = mutableSetOf<String>()

    internal var uiDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate

    private val _statesFlow = MutableStateFlow<Map<String, NeuralVoiceState>>(emptyMap())
    val statesFlow: StateFlow<Map<String, NeuralVoiceState>> = _statesFlow.asStateFlow()

    internal fun isSafeVoiceUrl(url: String): Boolean = url.toHttpUrlOrNull()?.isHttps == true

    internal fun createHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

    private val http: OkHttpClient by lazy { createHttpClient() }

    var revision by mutableIntStateOf(0)
        private set

    val states = mutableStateMapOf<String, NeuralVoiceState>()

    private fun voiceDir(context: Context, spec: NeuralVoiceSpec): File =
        File(context.applicationContext.noBackupFilesDir, "$ROOT_DIR/${spec.id}")

    private fun markerValue(spec: NeuralVoiceSpec): String =
        "${spec.onnxSha256}:${spec.configSha256}"

    private fun nextEpochLocked(language: String): Long {
        val next = (stateEpochs[language] ?: 0L) + 1L
        stateEpochs[language] = next
        return next
    }

    private fun isEpochCurrent(language: String, epoch: Long): Boolean =
        synchronized(stateLock) { (stateEpochs[language] ?: 0L) == epoch }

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

    /**
     * Returns the cached in-memory voice state without performing any synchronous filesystem I/O on
     * the calling thread, triggering one-shot background hydration on [Dispatchers.IO] when a
     * language has not yet been inspected.
     */
    fun stateFor(context: Context, language: String): NeuralVoiceState {
        if (NeuralVoiceCatalog.forLanguage(language) == null) return NeuralVoiceState.Idle
        val snapshotState = states[language]
        val flowState = _statesFlow.value[language]
        hydrateAsyncIfNeeded(context.applicationContext, language)
        return snapshotState ?: flowState ?: NeuralVoiceState.Idle
    }

    private fun hydrateAsyncIfNeeded(app: Context, language: String) {
        val epoch: Long
        synchronized(stateLock) {
            if (language in hydratedLanguages || language in hydratingLanguages) return
            if (activeJobs[language]?.isActive == true) return
            hydratingLanguages.add(language)
            epoch = stateEpochs[language] ?: 0L
        }
        scope.launch(Dispatchers.IO) {
            try {
                val installed = installedFiles(app, language) != null
                val resolved = if (installed) NeuralVoiceState.Installed else NeuralVoiceState.Idle
                val shouldPublish =
                    synchronized(stateLock) {
                        if ((stateEpochs[language] ?: 0L) != epoch) return@synchronized false
                        if (activeJobs[language]?.isActive == true) return@synchronized false
                        hydratedLanguages.add(language)
                        val previous = _statesFlow.value[language]
                        _statesFlow.value = _statesFlow.value + (language to resolved)
                        previous != resolved || installed
                    }
                if (shouldPublish) {
                    scope.launch(uiDispatcher) {
                        if (!isEpochCurrent(language, epoch)) return@launch
                        states[language] = resolved
                        if (installed) revision++
                    }
                }
            } finally {
                synchronized(stateLock) { hydratingLanguages.remove(language) }
            }
        }
    }

    fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun startDownload(context: Context, language: String, allowCellular: Boolean = false): Boolean {
        val app = context.applicationContext
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return false
        if (_statesFlow.value[language] is NeuralVoiceState.Installed) return false
        if (!canDownloadOnNetwork(app, allowCellular)) return false
        synchronized(stateLock) {
            if (activeJobs[language]?.isActive == true) return true
            val epoch = nextEpochLocked(language)
            activeJobs[language] = scope.launch {
                val alreadyInstalled =
                    withContext(Dispatchers.IO) { installedFiles(app, language) != null }
                if (alreadyInstalled) {
                    publishState(
                        language,
                        NeuralVoiceState.Installed,
                        epoch,
                        bumpRevision = true,
                    )
                    return@launch
                }
                publishState(language, NeuralVoiceState.Downloading(0f), epoch)
                try {
                    downloadSpec(app, spec, language, epoch) { progress ->
                        publishState(language, NeuralVoiceState.Downloading(progress), epoch)
                    }
                    publishState(
                        language,
                        NeuralVoiceState.Installed,
                        epoch,
                        bumpRevision = true,
                    )
                } catch (cancelled: CancellationException) {
                    publishState(language, NeuralVoiceState.Idle, epoch)
                    throw cancelled
                } catch (_: Exception) {
                    publishState(language, NeuralVoiceState.Failed, epoch)
                } finally {
                    val currentJob = coroutineContext[Job]
                    synchronized(stateLock) {
                        if (activeJobs[language] === currentJob) {
                            activeJobs.remove(language)
                        }
                        if ((stateEpochs[language] ?: 0L) == epoch) {
                            activeCalls.remove(language)
                        }
                    }
                }
            }
        }
        return true
    }

    fun cancelDownload(language: String) {
        val epoch: Long
        val job: Job?
        val call: Call?
        synchronized(stateLock) {
            epoch = nextEpochLocked(language)
            job = activeJobs.remove(language)
            call = activeCalls.remove(language)
        }
        call?.cancel()
        job?.cancel()
        publishState(language, NeuralVoiceState.Idle, epoch)
    }

    suspend fun remove(context: Context, language: String) {
        val app = context.applicationContext
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return
        val epoch: Long
        val job: Job?
        val call: Call?
        synchronized(stateLock) {
            epoch = nextEpochLocked(language)
            job = activeJobs.remove(language)
            call = activeCalls.remove(language)
        }
        call?.cancel()
        job?.cancel()
        withContext(NonCancellable) {
            job?.join()
            NeuralSpeech.evict(spec.id)
            withContext(Dispatchers.IO) {
                if (isEpochCurrent(language, epoch)) {
                    voiceDir(app, spec).deleteRecursively()
                }
            }
            publishState(language, NeuralVoiceState.Idle, epoch, bumpRevision = true)
        }
    }

    /**
     * Checks whether Google Speech Services already has an offline voice for [language]; if not,
     * starts downloading Vipi's curated neural voice pack in the background honoring
     * [allowCellular].
     */
    suspend fun autoDownloadIfNeeded(
        context: Context,
        language: String,
        allowCellular: Boolean = false,
    ) {
        val app = context.applicationContext
        if (NeuralVoiceCatalog.forLanguage(language) == null) return
        if (withContext(Dispatchers.IO) { isInstalled(app, language) }) return
        if (!canDownloadOnNetwork(app, allowCellular)) return
        if (withContext(Dispatchers.IO) { hasGoogleOfflineVoice(app, language) }) return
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

    private fun publishState(
        language: String,
        state: NeuralVoiceState,
        expectedEpoch: Long,
        bumpRevision: Boolean = false,
    ) {
        synchronized(stateLock) {
            if ((stateEpochs[language] ?: 0L) != expectedEpoch) return
            hydratedLanguages.add(language)
            _statesFlow.value = _statesFlow.value + (language to state)
        }
        scope.launch(uiDispatcher) {
            if (!isEpochCurrent(language, expectedEpoch)) return@launch
            states[language] = state
            if (bumpRevision) revision++
        }
    }

    private suspend fun downloadSpec(
        context: Context,
        spec: NeuralVoiceSpec,
        language: String,
        epoch: Long,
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
                language = language,
                epoch = epoch,
                onBytes = {},
            )
            var lastReported = -1
            downloadVerifiedFile(
                url = spec.onnxUrl,
                target = modelTarget,
                expectedBytes = spec.onnxBytes,
                expectedSha256 = spec.onnxSha256,
                language = language,
                epoch = epoch,
                onBytes = { read ->
                    val pct = ((read * 100L) / spec.onnxBytes).toInt().coerceIn(0, 100)
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct / 100f)
                    }
                },
            )
            if (!isEpochCurrent(language, epoch)) {
                throw CancellationException("Neural voice download superseded before marker")
            }
            val markerTemp = File(dir, "$MARKER_FILE.partial")
            markerTemp.writeText(markerValue(spec))
            if (!isEpochCurrent(language, epoch)) {
                markerTemp.delete()
                throw CancellationException("Neural voice download superseded before publish")
            }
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
        language: String,
        epoch: Long,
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
            if (!isSafeVoiceUrl(url)) {
                throw IOException("Refusing non-HTTPS neural voice URL")
            }
            val req = Request.Builder().url(url).get().build()
            if (!req.url.isHttps) {
                throw IOException("Refusing non-HTTPS neural voice URL")
            }
            val call = http.newCall(req)
            synchronized(stateLock) {
                if ((stateEpochs[language] ?: 0L) != epoch) {
                    call.cancel()
                    throw CancellationException("Neural voice download superseded")
                }
                activeCalls[language] = call
            }
            val cancelHandle =
                currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) call.cancel()
                }
            try {
                call.execute().use { response ->
                    if (!response.request.url.isHttps) {
                        throw IOException("Refusing HTTPS downgrade redirect")
                    }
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
                if (!isEpochCurrent(language, epoch)) {
                    throw CancellationException("Neural voice download superseded before rename")
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    throw IOException("Could not publish verified neural voice file")
                }
            } finally {
                cancelHandle?.dispose()
                synchronized(stateLock) {
                    if (activeCalls[language] === call) activeCalls.remove(language)
                }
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
