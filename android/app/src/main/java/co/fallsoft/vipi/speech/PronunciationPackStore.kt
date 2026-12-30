package co.fallsoft.vipi.speech

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

/**
 * Independent background installer for Vipi's universal clean-room v3 pronunciation pack (`45.7 MB`
 * total across all 21 languages: `43.70 MB` Dual-Head v3 + `2.01 MB` Head-C + `tokens_v3.txt`).
 *
 * Pre-fetches silently alongside language preparation (honoring Wi-Fi / cellular preferences) so
 * the user's very first global triple-tap works instantaneously offline with zero download prompt.
 *
 * Security invariants:
 * - Unauthenticated pooled HTTPS via
 *   [VipiHttpClients.pronunciationCorePackClient] + [VerifiedFileDownloader] (`RefuseAll`
 *   redirects, `stripIdentityHeaders = true`).
 * - Exact byte length + streaming SHA-256 verification before atomic file publish.
 * - Stored strictly under `context.noBackupFilesDir/pronunciation-dualhead/` and wiped cleanly on
 *   `AccountDeletion`.
 */
internal object PronunciationPackStore {
    const val DEFAULT_CDN_BASE_URL: String = "https://voices.mambovipi.app/pron-v3"
    const val PACK_ID: String = "vipi-pron-dualhead-v3"
    const val HEADC_ID: String = "vipi-pron-headc-v3"
    const val TOKENS_V3_BYTES: Long = 555L
    const val TOKENS_V3_SHA256: String =
        "1942e5d4fcf24df6e817d21c68a049f2eba343fdea827f796dc90e793d55a98c"

    data class UniversalV3Spec(
        val id: String = PACK_ID,
        val headCId: String = HEADC_ID,
        val dualHeadPath: String = "vipi-pron-dualhead-v3.int8.onnx",
        val dualHeadBytes: Long = PronunciationV3Core.DUAL_HEAD_V3_BYTES,
        val dualHeadSha256: String = PronunciationV3Core.DUAL_HEAD_V3_MODEL_SHA256,
        val headCPath: String = "vipi-pron-scorer-headc-v3.int8.onnx",
        val headCBytes: Long = PronunciationV3Core.HEAD_C_V3_BYTES,
        val headCSha256: String = PronunciationV3Core.HEAD_C_V3_MODEL_SHA256,
        val tokensPath: String = "tokens_v3.txt",
        val tokensBytes: Long = TOKENS_V3_BYTES,
        val tokensSha256: String = TOKENS_V3_SHA256,
    )

    private val lock = Any()
    private val installMutex = Mutex()
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var deleteEpoch: Long = 0L

    fun isUniversalV3Installed(
        context: Context,
        spec: UniversalV3Spec = UniversalV3Spec(),
    ): Boolean = isUniversalV3InstalledInDir(PronunciationDualHeadOnnx.packDirectory(context), spec)

    internal fun isUniversalV3InstalledInDir(
        dir: File,
        spec: UniversalV3Spec = UniversalV3Spec(),
    ): Boolean {
        val model = File(dir, "model.onnx")
        val headc = File(dir, "headc.onnx")
        val tokens = File(dir, "tokens.txt")
        val manifest = File(dir, "manifest.json")
        return model.isFile &&
            model.length() == spec.dualHeadBytes &&
            headc.isFile &&
            headc.length() == spec.headCBytes &&
            tokens.isFile &&
            tokens.length() == spec.tokensBytes &&
            manifest.isFile
    }

    /**
     * Fire-and-forget independent background prefetch invoked alongside language preparation and
     * switching. Never throws, never blocks UI, and honors [allowCellular].
     */
    fun prefetchBestEffort(
        context: Context,
        allowCellular: Boolean,
        baseUrl: String = DEFAULT_CDN_BASE_URL,
        spec: UniversalV3Spec = UniversalV3Spec(),
    ) {
        val app = context.applicationContext
        if (isUniversalV3Installed(app, spec)) return
        if (!allowCellular && isOnMeteredNetwork(app)) return
        prefetchScope.launch {
            try {
                ensureInstalled(
                    dir = PronunciationDualHeadOnnx.packDirectory(app),
                    baseUrl = baseUrl,
                    spec = spec,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Log.d("PronunciationPackStore", "Background v3 prefetch skipped: ${err.message}")
            }
        }
    }

    internal suspend fun ensureInstalled(
        dir: File,
        baseUrl: String = DEFAULT_CDN_BASE_URL,
        spec: UniversalV3Spec = UniversalV3Spec(),
        httpClient: OkHttpClient = VipiHttpClients.pronunciationCorePackClient(),
        allowLoopbackHttp: Boolean = false,
    ): Boolean =
        withContext(Dispatchers.IO) {
            installMutex.withLock {
                val epoch = synchronized(lock) { deleteEpoch }
                if (isUniversalV3InstalledInDir(dir, spec)) return@withLock true
                check(dir.isDirectory || dir.mkdirs()) {
                    "Unable to create pronunciation pack directory ${dir.path}"
                }
                val downloader =
                    VerifiedFileDownloader(
                        client = httpClient,
                        allowLoopbackHttp = allowLoopbackHttp,
                        redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
                    )
                val cleanBase = baseUrl.trimEnd('/')
                val sid = UUID.randomUUID().toString()
                val tmpModel = File(dir, ".model.$sid.partial")
                val tmpHeadC = File(dir, ".headc.$sid.partial")
                val tmpTokens = File(dir, ".tokens.$sid.partial")
                val tmpManifest = File(dir, ".manifest.$sid.partial")
                try {
                    downloadAsset(
                        downloader,
                        "$cleanBase/${spec.tokensPath}",
                        tmpTokens,
                        spec.tokensBytes,
                        spec.tokensSha256,
                    )
                    checkEpoch(epoch)
                    downloadAsset(
                        downloader,
                        "$cleanBase/${spec.headCPath}",
                        tmpHeadC,
                        spec.headCBytes,
                        spec.headCSha256,
                    )
                    checkEpoch(epoch)
                    downloadAsset(
                        downloader,
                        "$cleanBase/${spec.dualHeadPath}",
                        tmpModel,
                        spec.dualHeadBytes,
                        spec.dualHeadSha256,
                    )
                    checkEpoch(epoch)
                    tmpManifest.writeText(buildManifestJson(spec), Charsets.UTF_8)
                    publishAtomically(dir, epoch, tmpTokens, tmpHeadC, tmpModel, tmpManifest)
                    true
                } finally {
                    tmpTokens.delete()
                    tmpHeadC.delete()
                    tmpModel.delete()
                    tmpManifest.delete()
                }
            }
        }

    fun clearForAccountDeletion(context: Context) {
        synchronized(lock) { deleteEpoch += 1L }
        prefetchScope.coroutineContext.cancelChildren()
        PronunciationHeadCOnnx.clear()
        PronunciationDualHeadOnnx.wipeInstalledPack(context)
    }

    private suspend fun downloadAsset(
        downloader: VerifiedFileDownloader,
        url: String,
        target: File,
        expectedBytes: Long,
        expectedSha256: String,
    ) {
        downloader.downloadFile(
            url = url,
            target = target,
            options =
                VerifiedFileDownloader.RequestOptions(
                    maxBytes = expectedBytes,
                    expectedBytes = expectedBytes,
                    expectedSha256 = expectedSha256,
                    stripIdentityHeaders = true,
                    retry = VerifiedFileDownloader.RetryPolicy(maxRetries = 1),
                ),
        )
    }

    private fun checkEpoch(expected: Long) {
        if (synchronized(lock) { deleteEpoch != expected }) {
            throw CancellationException("PronunciationPackStore cleared during download")
        }
    }

    private fun publishAtomically(
        dir: File,
        epoch: Long,
        tmpTokens: File,
        tmpHeadC: File,
        tmpModel: File,
        tmpManifest: File,
    ) {
        val stale =
            synchronized(lock) {
                if (deleteEpoch != epoch) {
                    true
                } else {
                    VerifiedFileDownloader.atomicReplaceFile(tmpTokens, File(dir, "tokens.txt"))
                    VerifiedFileDownloader.atomicReplaceFile(tmpHeadC, File(dir, "headc.onnx"))
                    VerifiedFileDownloader.atomicReplaceFile(tmpModel, File(dir, "model.onnx"))
                    VerifiedFileDownloader.atomicReplaceFile(
                        tmpManifest,
                        File(dir, "manifest.json"),
                    )
                    false
                }
            }
        if (stale) throw CancellationException("PronunciationPackStore cleared before publish")
    }

    private fun buildManifestJson(spec: UniversalV3Spec): String =
        JSONObject()
            .put("id", spec.id)
            .put("sha256", spec.dualHeadSha256)
            .put("bytes", spec.dualHeadBytes)
            .put("headc_id", spec.headCId)
            .put("headc_sha256", spec.headCSha256)
            .put("headc_bytes", spec.headCBytes)
            .put("tokens_sha256", spec.tokensSha256)
            .put("tokens_bytes", spec.tokensBytes)
            .toString()

    private fun isOnMeteredNetwork(context: Context): Boolean {
        val cm =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
        val active = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(active) ?: return true
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
