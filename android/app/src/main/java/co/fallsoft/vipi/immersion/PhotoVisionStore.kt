package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

internal sealed interface PhotoVisionPackState {
    data object Idle : PhotoVisionPackState

    data class Downloading(val progress: Float) : PhotoVisionPackState

    data object Installed : PhotoVisionPackState

    data object Failed : PhotoVisionPackState
}

internal data class PhotoVisionModelFiles(val dfineModel: File, val siglip2Model: File)

/**
 * Account-independent on-device downloader and SHA-256 verified store for Vipi's Apache-2.0 photo
 * vision models (`D-FINE-S Objects365 FP16` + `SigLIP2-base-patch32-256 Q4F16`).
 *
 * Models live under `noBackupFilesDir/vision/dfine-siglip2-v1/` and are verified byte-for-byte
 * against pinned digests from `data/vision/provenance.json` before atomic publish. Plaintext photos
 * never leave the device.
 */
internal object PhotoVisionStore {
    const val PACK_ID = "dfine-siglip2-v1"
    const val APPROXIMATE_MEGABYTES = 76

    private const val ROOT_DIR = "vision"
    private const val DFINE_FILE = "dfine_s_obj365_fp16.onnx"
    private const val SIGLIP2_FILE = "siglip2_base_patch32_256_q4f16.onnx"
    private const val MARKER_FILE = "verified.sha256"

    private const val DFINE_URL =
        "https://huggingface.co/onnx-community/dfine_s_obj365-ONNX/resolve/a61e4cdfe4f9d3188a305d91e37dbf38688ffbb8/onnx/model_fp16.onnx"
    private const val DFINE_BYTES = 21_335_891L
    private const val DFINE_SHA256 =
        "0acee6c44082a997bb3b7a70709bcba893e63f9f8337e9a02d0345a7c0e88c1e"

    private const val SIGLIP2_URL =
        "https://huggingface.co/onnx-community/siglip2-base-patch32-256-ONNX/resolve/7efccb86b5b6601bfe9e14326e1c11b40b68d44c/onnx/vision_model_q4f16.onnx"
    private const val SIGLIP2_BYTES = 57_965_596L
    private const val SIGLIP2_SHA256 =
        "2811fb7243e61036bec127236089ebde43942d446874e6a36715e4c9b268ffec4"

    private const val TOTAL_BYTES = DFINE_BYTES + SIGLIP2_BYTES
    private const val MARKER_VALUE = "$DFINE_SHA256:$SIGLIP2_SHA256"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobLock = Any()
    private val stateEpoch = AtomicLong(0L)
    private val hydrated = AtomicBoolean(false)
    private var activeJob: Job? = null

    internal fun buildHttpClient(): OkHttpClient =
        co.fallsoft.vipi.transport.VipiHttpClients.modelDownloadClient(
            enforceHttpsNetworkInterceptor = true
        )

    private val http: OkHttpClient by lazy { buildHttpClient() }

    private val _stateFlow = MutableStateFlow<PhotoVisionPackState>(PhotoVisionPackState.Idle)
    val stateFlow: StateFlow<PhotoVisionPackState> = _stateFlow.asStateFlow()

    var revision by mutableIntStateOf(0)
        private set

    var state by mutableStateOf<PhotoVisionPackState>(PhotoVisionPackState.Idle)
        private set

    private fun packDir(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, "$ROOT_DIR/$PACK_ID")

    fun isInstalled(context: Context): Boolean = installedFiles(context) != null

    fun installedFiles(context: Context): PhotoVisionModelFiles? {
        val dir = packDir(context)
        val dfine = File(dir, DFINE_FILE)
        val siglip2 = File(dir, SIGLIP2_FILE)
        val marker = File(dir, MARKER_FILE)
        if (!dfine.isFile || !siglip2.isFile || !marker.isFile) return null
        if (dfine.length() != DFINE_BYTES || siglip2.length() != SIGLIP2_BYTES) return null
        val saved = runCatching { marker.readText().trim() }.getOrNull() ?: return null
        return if (saved == MARKER_VALUE) PhotoVisionModelFiles(dfine, siglip2) else null
    }

    /**
     * Re-verifies on-disk ONNX model SHA-256 digests after a native ORT load/inference failure.
     * Deletes the pack directory and resets state to [PhotoVisionPackState.Idle] if either file is
     * missing, truncated, or corrupted so the user can cleanly re-download.
     */
    fun purgeIfCorrupted(context: Context): Boolean {
        val app = context.applicationContext
        val dir = packDir(app)
        if (!dir.exists()) return false
        val dfine = File(dir, DFINE_FILE)
        val siglip2 = File(dir, SIGLIP2_FILE)
        val marker = File(dir, MARKER_FILE)
        val valid =
            dfine.isFile &&
                siglip2.isFile &&
                marker.isFile &&
                dfine.length() == DFINE_BYTES &&
                siglip2.length() == SIGLIP2_BYTES &&
                runCatching { marker.readText().trim() }.getOrNull() == MARKER_VALUE &&
                runCatching { sha256Of(dfine) == DFINE_SHA256 }.getOrDefault(false) &&
                runCatching { sha256Of(siglip2) == SIGLIP2_SHA256 }.getOrDefault(false)
        if (valid) return false
        dir.deleteRecursively()
        val epoch =
            synchronized(jobLock) {
                if (activeJob?.isActive == true) return true
                hydrated.set(true)
                stateEpoch.incrementAndGet()
            }
        updateStateForEpoch(epoch, PhotoVisionPackState.Idle, bumpRevision = true)
        return true
    }

    /**
     * Hydrates the cached pack state from disk asynchronously on `Dispatchers.IO` at most once
     * (subsequent state transitions are maintained in memory on download/cancel/remove).
     */
    fun ensureHydrated(context: Context) {
        if (!hydrated.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) { refreshInstalledState(app) }
    }

    suspend fun refreshInstalledState(context: Context) {
        val app = context.applicationContext
        val epochBefore = stateEpoch.get()
        val installed = withContext(Dispatchers.IO) { isInstalled(app) }
        val next =
            synchronized(jobLock) {
                if (activeJob?.isActive == true || stateEpoch.get() != epochBefore) return
                hydrated.set(true)
                val current = _stateFlow.value
                when {
                    installed -> PhotoVisionPackState.Installed
                    current is PhotoVisionPackState.Failed -> PhotoVisionPackState.Failed
                    else -> PhotoVisionPackState.Idle
                }
            }
        if (_stateFlow.value != next) {
            updateStateForEpoch(epochBefore, next, bumpRevision = installed)
        }
    }

    /**
     * Pure in-memory read safe for 60-120 Hz Compose composition. Never touches the filesystem on
     * the calling thread; kicks off one-shot `Dispatchers.IO` hydration if not yet hydrated.
     */
    fun currentState(context: Context): PhotoVisionPackState {
        ensureHydrated(context)
        return _stateFlow.value
    }

    fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun startDownload(context: Context, allowCellular: Boolean = false): Boolean {
        val app = context.applicationContext
        if (_stateFlow.value is PhotoVisionPackState.Installed) {
            return false
        }
        if (!canDownloadOnNetwork(app, allowCellular)) {
            val epoch = stateEpoch.incrementAndGet()
            updateStateForEpoch(epoch, PhotoVisionPackState.Failed)
            return false
        }
        synchronized(jobLock) {
            if (activeJob?.isActive == true) return true
            val epoch = stateEpoch.incrementAndGet()
            lateinit var launched: Job
            launched =
                scope.launch(start = CoroutineStart.LAZY) {
                    if (isInstalled(app)) {
                        hydrated.set(true)
                        updateStateIfJobActive(
                            launched,
                            epoch,
                            PhotoVisionPackState.Installed,
                            bumpRevision = true,
                        )
                        return@launch
                    }
                    updateStateIfJobActive(launched, epoch, PhotoVisionPackState.Downloading(0f))
                    try {
                        downloadPack(app, allowCellular) { progress ->
                            updateStateIfJobActive(
                                launched,
                                epoch,
                                PhotoVisionPackState.Downloading(progress),
                            )
                        }
                        hydrated.set(true)
                        updateStateIfJobActive(
                            launched,
                            epoch,
                            PhotoVisionPackState.Installed,
                            bumpRevision = true,
                        )
                    } catch (cancelled: CancellationException) {
                        updateStateIfJobActive(launched, epoch, PhotoVisionPackState.Idle)
                        throw cancelled
                    } catch (_: Exception) {
                        updateStateIfJobActive(launched, epoch, PhotoVisionPackState.Failed)
                    } finally {
                        synchronized(jobLock) {
                            if (activeJob === launched) activeJob = null
                        }
                    }
                }
            activeJob = launched
            launched.start()
        }
        return true
    }

    fun cancelDownload() {
        val jobToCancel: Job?
        val epoch: Long
        synchronized(jobLock) {
            jobToCancel = activeJob
            activeJob = null
            epoch = stateEpoch.incrementAndGet()
        }
        jobToCancel?.cancel()
        updateStateForEpoch(epoch, PhotoVisionPackState.Idle)
    }

    suspend fun remove(context: Context) {
        val app = context.applicationContext
        val jobToCancel: Job?
        val epoch: Long
        synchronized(jobLock) {
            jobToCancel = activeJob
            activeJob = null
            epoch = stateEpoch.incrementAndGet()
        }
        jobToCancel?.cancelAndJoin()
        LocalPhotoVision.evict()
        withContext(Dispatchers.IO) { packDir(app).deleteRecursively() }
        hydrated.set(true)
        updateStateForEpoch(epoch, PhotoVisionPackState.Idle, bumpRevision = true)
    }

    private fun updateStateIfJobActive(
        job: Job,
        epoch: Long,
        next: PhotoVisionPackState,
        bumpRevision: Boolean = false,
    ) {
        val stillOwner = synchronized(jobLock) { activeJob === job }
        if (!stillOwner || stateEpoch.get() != epoch) return
        updateStateForEpoch(epoch, next, bumpRevision)
    }

    private fun updateStateForEpoch(
        epoch: Long,
        next: PhotoVisionPackState,
        bumpRevision: Boolean = false,
    ) {
        if (stateEpoch.get() != epoch) return
        _stateFlow.value = next
        scope.launch(Dispatchers.Main.immediate) {
            if (stateEpoch.get() != epoch) return@launch
            state = next
            if (bumpRevision) revision++
        }
    }

    private suspend fun downloadPack(
        context: Context,
        allowCellular: Boolean,
        onProgress: (Float) -> Unit,
    ) =
        withContext(Dispatchers.IO) {
            val dir = packDir(context).apply { check(isDirectory || mkdirs()) }
            cleanupStalePartials(dir)
            val dfineTarget = File(dir, DFINE_FILE)
            val siglip2Target = File(dir, SIGLIP2_FILE)
            val marker = File(dir, MARKER_FILE)

            var lastPct = -1
            fun reportTotal(bytesRead: Long) {
                val pct = ((bytesRead * 100L) / TOTAL_BYTES).toInt().coerceIn(0, 100)
                if (pct != lastPct) {
                    lastPct = pct
                    onProgress(pct / 100f)
                }
            }

            coroutineScope {
                val wifiLost = AtomicBoolean(false)
                val activeCall = AtomicReference<Call?>(null)
                var wifiGuardJob: Job? = null
                if (!allowCellular) {
                    val cm = context.getSystemService(ConnectivityManager::class.java)
                    if (cm != null) {
                        wifiGuardJob =
                            launch(Dispatchers.IO) {
                                packNetworks(cm).collect { current ->
                                    if (!current.wifi) {
                                        wifiLost.set(true)
                                        activeCall.get()?.cancel()
                                    }
                                }
                            }
                    }
                }
                fun ensureWifiIfRequired() {
                    if (!allowCellular && wifiLost.get()) {
                        throw IOException("Wi-Fi connection lost during vision model download")
                    }
                }
                try {
                    downloadVerifiedFile(
                        url = DFINE_URL,
                        target = dfineTarget,
                        expectedBytes = DFINE_BYTES,
                        expectedSha256 = DFINE_SHA256,
                        activeCall = activeCall,
                        ensureWifi = ::ensureWifiIfRequired,
                        onBytes = { read -> reportTotal(read) },
                    )
                    downloadVerifiedFile(
                        url = SIGLIP2_URL,
                        target = siglip2Target,
                        expectedBytes = SIGLIP2_BYTES,
                        expectedSha256 = SIGLIP2_SHA256,
                        activeCall = activeCall,
                        ensureWifi = ::ensureWifiIfRequired,
                        onBytes = { read -> reportTotal(DFINE_BYTES + read) },
                    )

                    val markerTemp = File(dir, "$MARKER_FILE.${UUID.randomUUID()}.partial")
                    try {
                        markerTemp.writeText(MARKER_VALUE)
                        if (!markerTemp.renameTo(marker)) {
                            marker.writeText(MARKER_VALUE)
                            markerTemp.delete()
                        }
                    } finally {
                        if (markerTemp.exists()) markerTemp.delete()
                    }
                } finally {
                    activeCall.set(null)
                    wifiGuardJob?.cancel()
                }
            }
        }

    private fun cleanupStalePartials(dir: File) {
        dir.listFiles()?.forEach { child ->
            if (child.isFile && child.name.endsWith(".partial")) {
                child.delete()
            }
        }
    }

    private suspend fun downloadVerifiedFile(
        url: String,
        target: File,
        expectedBytes: Long,
        expectedSha256: String,
        activeCall: AtomicReference<Call?>,
        ensureWifi: () -> Unit,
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
            ensureWifi()
            val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.partial")
            val req = Request.Builder().url(url).get().build()
            val call = http.newCall(req)
            activeCall.set(call)
            val cancelHandle =
                currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) call.cancel()
                }
            try {
                ensureActive()
                ensureWifi()
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Vision model download HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty vision download body")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(temp).use { output ->
                            val buffer = ByteArray(65_536)
                            while (true) {
                                ensureActive()
                                ensureWifi()
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > expectedBytes) {
                                    throw IOException("Vision download exceeded expected size")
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
                        throw IOException("Vision download incomplete ($total != $expectedBytes)")
                    }
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha256) {
                        throw IOException("Vision download SHA-256 mismatch")
                    }
                }
                ensureActive()
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    throw IOException("Could not publish verified vision model file")
                }
            } finally {
                activeCall.compareAndSet(call, null)
                cancelHandle?.dispose()
                if (temp.exists()) temp.delete()
            }
        }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65_536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
