package co.fallsoft.vipi.speech

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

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
        VipiHttpClients.modelDownloadClient(enforceHttpsNetworkInterceptor = true)

    private val http: OkHttpClient by lazy { createHttpClient() }
    private val downloader: VerifiedFileDownloader by lazy {
        VerifiedFileDownloader(
            client = http,
            redirectPolicy = VerifiedFileDownloader.RedirectPolicy.HttpsOnly(),
        )
    }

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
     * Tri-state on-disk integrity check for a neural voice pack:
     * - `true`: files exist and match pinned sizes, marker, and SHA-256 digests.
     * - `false`: explicit missing file, size mismatch, marker mismatch, or SHA-256 mismatch.
     * - `null`: transient I/O or permission error (caller MUST NOT delete valid pack files).
     */
    internal fun registerActiveJobForTest(language: String, job: Job?): Job? =
        synchronized(stateLock) {
            if (job == null) activeJobs.remove(language) else activeJobs.put(language, job)
        }

    fun verifyPackIntegrity(context: Context, language: String): Boolean? {
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return null
        val downloading = synchronized(stateLock) { activeJobs[language]?.isActive == true }
        if (downloading) return null
        return verifyPackDirectoryIntegrity(
            rootDir = File(context.applicationContext.noBackupFilesDir, ROOT_DIR),
            voiceDir = voiceDir(context, spec),
            spec = spec,
            hashFile = ::sha256Of,
        )
    }

    internal fun verifyPackDirectoryIntegrity(
        rootDir: File,
        voiceDir: File,
        spec: NeuralVoiceSpec,
        hashFile: (File) -> String = ::sha256Of,
    ): Boolean? =
        try {
            val base = rootDir.parentFile?.parentFile
            if (base != null && (!base.exists() || !base.canRead())) return null
            if (!voiceDir.exists()) return false
            if (!voiceDir.isDirectory || !voiceDir.canRead()) return null
            val model = File(voiceDir, MODEL_FILE)
            val config = File(voiceDir, CONFIG_FILE)
            val marker = File(voiceDir, MARKER_FILE)
            if (!model.exists() || !config.exists() || !marker.exists()) return false
            if (!model.isFile || !config.isFile || !marker.isFile) return false
            if (!model.canRead() || !config.canRead() || !marker.canRead()) return null
            if (model.length() != spec.onnxBytes || config.length() != spec.configBytes)
                return false
            val saved = marker.readText(Charsets.UTF_8).trim()
            if (saved != markerValue(spec)) return false
            hashFile(model) == spec.onnxSha256 && hashFile(config) == spec.configSha256
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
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
            publishState(language, NeuralVoiceState.Downloading(0f), epoch)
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

    /**
     * Deletes a verified-corrupt neural voice pack and resets `Installed -> Idle` **only** when no
     * download job is currently active for [language], preventing self-heal from cancelling or
     * deleting an in-flight download.
     */
    internal suspend fun removeCorruptIfIdle(context: Context, language: String): Boolean {
        val app = context.applicationContext
        val spec = NeuralVoiceCatalog.forLanguage(language) ?: return false
        val epoch =
            synchronized(stateLock) {
                if (activeJobs[language]?.isActive == true) return false
                nextEpochLocked(language)
            }
        withContext(NonCancellable) {
            NeuralSpeech.evict(spec.id)
            withContext(Dispatchers.IO) {
                if (isEpochCurrent(language, epoch)) {
                    voiceDir(app, spec).deleteRecursively()
                }
            }
            publishState(language, NeuralVoiceState.Idle, epoch, bumpRevision = true)
        }
        return true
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

    internal var isMainLooperForTest: (() -> Boolean)? = null

    internal fun publishStateForTest(
        language: String,
        state: NeuralVoiceState,
        bumpRevision: Boolean = false,
    ) {
        val epoch = synchronized(stateLock) { nextEpochLocked(language) }
        publishState(language, state, epoch, bumpRevision)
    }

    internal fun resetLanguageStateForTest(language: String) {
        synchronized(stateLock) {
            nextEpochLocked(language)
            hydratedLanguages.remove(language)
            hydratingLanguages.remove(language)
            _statesFlow.value = _statesFlow.value - language
        }
        states.remove(language)
    }

    private fun isOnMainLooper(): Boolean =
        isMainLooperForTest?.invoke()
            ?: try {
                val mainLooper = Looper.getMainLooper()
                mainLooper != null && Looper.myLooper() == mainLooper
            } catch (_: RuntimeException) {
                // Plain JVM unit tests do not stub android.os.Looper.
                false
            }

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
        if (isOnMainLooper()) {
            if (!isEpochCurrent(language, expectedEpoch)) return
            states[language] = state
            if (bumpRevision) revision++
        } else {
            scope.launch(uiDispatcher) {
                if (!isEpochCurrent(language, expectedEpoch)) return@launch
                states[language] = state
                if (bumpRevision) revision++
            }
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
            if (!isSafeVoiceUrl(url)) {
                throw IOException("Refusing non-HTTPS neural voice URL")
            }
            try {
                downloader.downloadFile(
                    url = url,
                    target = target,
                    options =
                        VerifiedFileDownloader.RequestOptions(
                            maxBytes = expectedBytes,
                            expectedBytes = expectedBytes,
                            expectedSha256 = expectedSha256,
                            retry = VerifiedFileDownloader.RetryPolicy(maxRetries = 1),
                            onProgress = onBytes,
                            onCallCreated = { call ->
                                synchronized(stateLock) {
                                    if ((stateEpochs[language] ?: 0L) != epoch) {
                                        call.cancel()
                                        throw CancellationException(
                                            "Neural voice download superseded"
                                        )
                                    }
                                    activeCalls[language] = call
                                }
                            },
                        ),
                    beforeCommit = {
                        if (!isEpochCurrent(language, epoch)) {
                            throw CancellationException(
                                "Neural voice download superseded before rename"
                            )
                        }
                    },
                )
            } finally {
                synchronized(stateLock) {
                    if ((stateEpochs[language] ?: 0L) == epoch) activeCalls.remove(language)
                }
            }
        }

    private fun sha256Of(file: File): String = VerifiedFileDownloader.sha256Hex(file)
}
