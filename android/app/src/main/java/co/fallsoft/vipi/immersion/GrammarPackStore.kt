package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * On-demand offline grammar pack downloader, verifier, handle cache, and erasure store.
 *
 * Ownership: Stores decompressed `*.sqlite` runtime data strictly inside
 * `context.noBackupFilesDir/grammar/` (never bundled inside the base APK). Security invariants:
 * - Downloads strictly via pooled unauthenticated cookie-free [VipiHttpClients] over HTTPS.
 * - Verifies exact `gzip_bytes` + streaming `gzip_sha256` before decompression.
 * - Decompresses through a bounded stream capped strictly at `spec.bytes`, computing raw `sha256`,
 *   flushing + `fd.sync()`, and atomically swapping into `{runtime_data}`.
 * - Rejects path traversal and always deletes temporary partials on error/cancellation.
 * - [deleteAll] closes open handles and erases `grammar/` completely during account erasure.
 */
internal object GrammarPackStore {
    private const val DIR_NAME = "grammar"
    private const val BUFFER_BYTES = 65_536
    private val lock = Any()
    private val downloadMutexes = HashMap<String, Mutex>()
    private val openEngines = HashMap<String, GrammarPackEngine>()

    @Volatile private var cachedCatalog: GrammarCatalog? = null

    fun catalog(context: Context): GrammarCatalog {
        cachedCatalog?.let {
            return it
        }
        synchronized(lock) {
            cachedCatalog?.let {
                return it
            }
            val raw =
                context.applicationContext.assets
                    .open(GrammarCatalog.CATALOG_ASSET_PATH)
                    .bufferedReader()
                    .use { it.readText() }
            return GrammarCatalog.parse(raw).also { cachedCatalog = it }
        }
    }

    fun specFor(context: Context, language: String): GrammarPackSpec? =
        catalog(context).specFor(language)

    fun supportedLanguages(context: Context): List<String> =
        catalog(context).packs.keys.sortedBy {
            GrammarCatalog.FLAGSHIP_LANGUAGES.indexOf(it).takeIf { idx -> idx >= 0 }
                ?: Int.MAX_VALUE
        }

    fun grammarDir(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, DIR_NAME)

    fun packFile(baseDir: File, spec: GrammarPackSpec): File {
        val name = spec.runtimeData
        require(name.isNotBlank() && !name.contains('/') && !name.contains('\\') && name != "..") {
            "Invalid grammar runtime filename '$name'"
        }
        val parent = File(baseDir, DIR_NAME)
        val candidate = File(parent, name)
        return candidate
    }

    fun isInstalled(context: Context, language: String): Boolean {
        val spec = specFor(context, language) ?: return false
        return isInstalled(context.applicationContext.noBackupFilesDir, spec)
    }

    internal fun isInstalled(baseDir: File, spec: GrammarPackSpec): Boolean {
        val target = packFile(baseDir, spec)
        return target.isFile && target.length() == spec.bytes
    }

    fun installedLanguages(context: Context): Set<String> {
        val cat = catalog(context)
        val baseDir = context.applicationContext.noBackupFilesDir
        return cat.packs.values.filter { isInstalled(baseDir, it) }.map { it.language }.toSet()
    }

    fun formatSizeMiB(bytes: Long): String {
        val mib = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MiB", mib)
    }

    fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun download(
        context: Context,
        language: String,
        allowCellular: Boolean = true,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): File {
        val app = context.applicationContext
        val spec =
            specFor(app, language)
                ?: throw IllegalArgumentException("Unsupported grammar language: $language")
        if (isInstalled(app.noBackupFilesDir, spec)) {
            return packFile(app.noBackupFilesDir, spec)
        }
        if (!canDownloadOnNetwork(app, allowCellular)) {
            throw IOException("Wi-Fi required to download grammar pack for ${spec.language}")
        }
        val client = VipiHttpClients.pronunciationCorePackClient()
        return downloadPack(
            baseDir = app.noBackupFilesDir,
            spec = spec,
            baseUrl = GrammarCatalog.CDN_BASE_URL,
            httpClient = client,
            allowLoopbackHttp = false,
            onProgress = onProgress,
        )
    }

    internal suspend fun downloadPack(
        baseDir: File,
        spec: GrammarPackSpec,
        baseUrl: String = GrammarCatalog.CDN_BASE_URL,
        httpClient: OkHttpClient = VipiHttpClients.pronunciationCorePackClient(),
        allowLoopbackHttp: Boolean = false,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): File =
        withContext(Dispatchers.IO) {
            val mutex = synchronized(lock) { downloadMutexes.getOrPut(spec.language) { Mutex() } }
            mutex.withLock {
                val target = packFile(baseDir, spec)
                if (isInstalled(baseDir, spec)) return@withLock target
                val dir = target.parentFile ?: throw IOException("Invalid grammar directory")
                check(dir.isDirectory || dir.mkdirs()) {
                    "Could not create grammar directory ${dir.path}"
                }
                val url = GrammarCatalog.resolveDownloadUrl(baseUrl, spec, allowLoopbackHttp)
                val gzTemp = File(dir, "${spec.runtimeData}.${UUID.randomUUID()}.gz.partial")
                val rawTemp = File(dir, "${spec.runtimeData}.${UUID.randomUUID()}.sqlite.partial")
                try {
                    val downloader =
                        VerifiedFileDownloader(
                            client = httpClient,
                            allowLoopbackHttp = allowLoopbackHttp,
                            redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
                        )
                    downloader.downloadFile(
                        url = url,
                        target = gzTemp,
                        options =
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = spec.gzipBytes,
                                expectedBytes = spec.gzipBytes,
                                expectedSha256 = spec.gzipSha256,
                                stripIdentityHeaders = true,
                                retry = VerifiedFileDownloader.RetryPolicy(maxRetries = 2),
                                onProgress = { done -> onProgress?.invoke(done, spec.gzipBytes) },
                            ),
                    )
                    currentCoroutineContext().ensureActive()
                    decompressAndVerify(gzTemp, rawTemp, spec)
                    currentCoroutineContext().ensureActive()
                    val evicted = synchronized(lock) { openEngines.remove(spec.language) }
                    closeEngineQuietly(evicted)
                    synchronized(lock) { VerifiedFileDownloader.atomicReplaceFile(rawTemp, target) }
                    target
                } finally {
                    if (gzTemp.exists()) gzTemp.delete()
                    if (rawTemp.exists()) rawTemp.delete()
                }
            }
        }

    private suspend fun decompressAndVerify(gzFile: File, rawOut: File, spec: GrammarPackSpec) {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val buffer = ByteArray(BUFFER_BYTES)
        FileInputStream(gzFile).use { fis ->
            GZIPInputStream(fis, BUFFER_BYTES).use { gzis ->
                FileOutputStream(rawOut).use { fos ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = gzis.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        if (read.toLong() > spec.bytes - total) {
                            throw VerifiedFileDownloader.SizeExceededException(
                                Long.MAX_VALUE,
                                spec.bytes,
                            )
                        }
                        total += read
                        digest.update(buffer, 0, read)
                        fos.write(buffer, 0, read)
                    }
                    fos.flush()
                    fos.fd.sync()
                }
            }
        }
        if (total != spec.bytes) {
            throw VerifiedFileDownloader.SizeMismatchException(total, spec.bytes)
        }
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (actualSha != spec.sha256.lowercase(Locale.ROOT)) {
            throw VerifiedFileDownloader.ChecksumMismatchException()
        }
    }

    fun openEngine(context: Context, language: String): GrammarPackEngine? {
        val app = context.applicationContext
        val spec = specFor(app, language) ?: return null
        return openEngineInBaseDir(app.noBackupFilesDir, spec) {
            GrammarEngine.open(spec.language, it)
        }
    }

    internal fun openEngineInBaseDir(
        baseDir: File,
        spec: GrammarPackSpec,
        factory: (File) -> GrammarPackEngine,
    ): GrammarPackEngine? {
        val target = packFile(baseDir, spec)
        if (!target.isFile || target.length() != spec.bytes) return null
        synchronized(lock) {
            openEngines[spec.language]?.let { existing ->
                val guarded = existing as? GuardedGrammarPackEngine
                if (guarded == null || !guarded.isClosed) return existing
                openEngines.remove(spec.language)
            }
            val created =
                when (val raw = factory(target)) {
                    is GuardedGrammarPackEngine -> raw
                    else -> GuardedGrammarPackEngine(raw)
                }
            openEngines[spec.language] = created
            return created
        }
    }

    fun remove(context: Context, language: String) {
        val app = context.applicationContext
        val spec = specFor(app, language) ?: return
        removeInBaseDir(app.noBackupFilesDir, spec)
    }

    internal fun removeInBaseDir(baseDir: File, spec: GrammarPackSpec) {
        val evicted = synchronized(lock) { openEngines.remove(spec.language) }
        closeEngineQuietly(evicted)
        synchronized(lock) {
            val file = packFile(baseDir, spec)
            if (file.exists()) file.delete()
        }
    }

    fun deleteAll(context: Context) {
        deleteAllInBaseDir(context.applicationContext.noBackupFilesDir)
    }

    internal fun deleteAllInBaseDir(baseDir: File) {
        val evicted =
            synchronized(lock) {
                val all = openEngines.values.toList()
                openEngines.clear()
                all
            }
        evicted.forEach(::closeEngineQuietly)
        synchronized(lock) {
            val dir = File(baseDir, DIR_NAME)
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    private fun closeEngineQuietly(engine: GrammarPackEngine?) {
        if (engine == null) return
        try {
            engine.close()
        } catch (error: Exception) {
            Log.w("VipiGrammar", "Failed to close grammar engine: ${error.javaClass.simpleName}")
        }
    }
}
