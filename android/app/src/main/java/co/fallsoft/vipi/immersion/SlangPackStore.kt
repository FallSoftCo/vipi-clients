package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import co.fallsoft.vipi.core.slang.SlangCatalog
import co.fallsoft.vipi.core.slang.SlangPackSpec
import co.fallsoft.vipi.core.slang.SlangTranslationAugmenter
import co.fallsoft.vipi.core.slang.Vsl1PackReader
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Read-only lookup provider pairing installed `VSL1` pack lookup with installed language discovery
 * for deterministic short-phrase LID hints and pre-NMT slang augmentation.
 */
internal class SlangPackLookupProvider(
    val packProvider: (String) -> Vsl1PackReader?,
    val installedLanguages: () -> List<String>,
)

/**
 * Verified on-demand store and bounded LRU mmap reader cache for `VSL1` slang/idiom binary packs.
 *
 * Security invariants (mirroring [GrammarPackStore]):
 * - Downloads strictly via pooled cookie-free [VipiHttpClients] over HTTPS with redirects refused.
 * - Verifies exact `gzip_bytes` + streaming `gzip_sha256` before decompression.
 * - Decompresses through a bounded stream capped strictly at `spec.rawBytes` (zip-bomb safe),
 *   verifies `raw_sha256`, validates `VSL1` header + IEEE CRC32 + language code via
 *   [Vsl1PackReader], calls `fd.sync()`, and atomically replaces into
 *   `context.noBackupFilesDir/slang-v1/`.
 * - Hot-path [getInstalledPack] never performs network I/O or triggers implicit downloads.
 */
internal object SlangPackStore {
    private const val DIR_NAME = "slang-v1"
    private const val BUFFER_BYTES = 32_768
    internal const val MAX_CACHED_READERS = 8

    private val lock = Any()
    private var deleteEpoch: Long = 0L
    private val downloadMutexes = HashMap<String, Mutex>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val readerCache =
        object : LinkedHashMap<String, Pair<String, Vsl1PackReader>>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Pair<String, Vsl1PackReader>>?
            ): Boolean = size > MAX_CACHED_READERS
        }

    fun defaultProviderOrNull(
        context: Context? = BergamotRuntimeContext.appContext
    ): ((String) -> Vsl1PackReader?)? {
        val app = context?.applicationContext ?: return null
        return { lang -> getInstalledPack(app, lang) }
    }

    fun defaultLookupProviderOrNull(
        context: Context? = BergamotRuntimeContext.appContext
    ): SlangPackLookupProvider? {
        val app = context?.applicationContext ?: return null
        return SlangPackLookupProvider(
            packProvider = { lang -> getInstalledPack(app, lang) },
            installedLanguages = { installedLanguages(app) },
        )
    }

    fun installedLanguages(context: Context): List<String> {
        val app = context.applicationContext
        val catalog = SlangCatalogLoader.load(app)
        return installedLanguagesInBaseDir(app.noBackupFilesDir, catalog)
    }

    internal fun installedLanguagesInBaseDir(baseDir: File, catalog: SlangCatalog): List<String> {
        val dir = slangDir(baseDir)
        if (!dir.isDirectory) return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        val result = ArrayList<String>()
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(".vsl1")) continue
            val name = file.name
            val lang =
                if (name.startsWith("slang-") && "-v1-" in name) {
                    name.removePrefix("slang-").substringBefore("-v1-")
                } else {
                    name.removeSuffix(".vsl1")
                }
            val canonical = SlangTranslationAugmenter.canonicalSlangLanguage(lang)
            if (canonical.isEmpty()) continue
            val spec = catalog.specFor(canonical)
            if (spec != null) {
                if (file.name == spec.localFileName && file.length() == spec.rawBytes) {
                    result.add(canonical)
                }
            } else if (file.length() >= 64L) {
                result.add(canonical)
            }
        }
        return result.distinct().sorted()
    }

    fun slangDir(baseDir: File): File = File(baseDir, DIR_NAME)

    fun packFile(baseDir: File, spec: SlangPackSpec): File {
        val name = spec.localFileName
        require(
            name.endsWith(".vsl1") &&
                !name.contains('/') &&
                !name.contains('\\') &&
                !name.contains("..")
        ) {
            "Invalid slang pack filename '$name'"
        }
        return File(slangDir(baseDir), name)
    }

    fun isInstalled(context: Context, language: String): Boolean {
        val spec = SlangCatalogLoader.load(context).specFor(language) ?: return false
        return isInstalled(context.applicationContext.noBackupFilesDir, spec)
    }

    internal fun isInstalled(baseDir: File, spec: SlangPackSpec): Boolean {
        val target = packFile(baseDir, spec)
        return target.isFile && target.length() == spec.rawBytes
    }

    fun getInstalledPack(context: Context, language: String): Vsl1PackReader? {
        val app = context.applicationContext
        val spec = SlangCatalogLoader.load(app).specFor(language) ?: return null
        return getInstalledPackInBaseDir(app.noBackupFilesDir, spec)
    }

    internal fun getInstalledPackInBaseDir(baseDir: File, spec: SlangPackSpec): Vsl1PackReader? {
        val cacheKey = spec.lang
        val expectedName = spec.localFileName
        val epoch =
            synchronized(lock) {
                readerCache[cacheKey]?.let { (cachedName, reader) ->
                    if (cachedName == expectedName) return reader
                    readerCache.remove(cacheKey)
                }
                deleteEpoch
            }
        val target = packFile(baseDir, spec)
        if (!target.isFile || target.length() != spec.rawBytes) return null
        val reader =
            try {
                Vsl1PackReader.fromFile(target).also {
                    check(it.lang == spec.lang) {
                        "VSL1 lang mismatch: expected ${spec.lang}, got ${it.lang}"
                    }
                }
            } catch (error: Exception) {
                SlangCatalogLoader.logWarn(
                    "Removing corrupt slang pack ${target.name}: ${error.javaClass.simpleName}"
                )
                target.delete()
                return null
            }
        synchronized(lock) {
            if (deleteEpoch == epoch) {
                readerCache[cacheKey] = expectedName to reader
            }
        }
        return reader
    }

    fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    suspend fun ensureInstalled(
        context: Context,
        language: String,
        allowCellular: Boolean = true,
    ): File? {
        val app = context.applicationContext
        val spec = SlangCatalogLoader.load(app).specFor(language) ?: return null
        val baseDir = app.noBackupFilesDir
        if (isInstalled(baseDir, spec)) return packFile(baseDir, spec)
        if (!canDownloadOnNetwork(app, allowCellular)) return null
        return downloadPack(
            baseDir = baseDir,
            spec = spec,
            baseUrl = SlangCatalog.CDN_BASE_URL,
            httpClient = VipiHttpClients.pronunciationCorePackClient(),
            allowLoopbackHttp = false,
        )
    }

    internal suspend fun downloadPack(
        baseDir: File,
        spec: SlangPackSpec,
        baseUrl: String = SlangCatalog.CDN_BASE_URL,
        httpClient: OkHttpClient = VipiHttpClients.pronunciationCorePackClient(),
        allowLoopbackHttp: Boolean = false,
    ): File =
        withContext(Dispatchers.IO) {
            val mutex = synchronized(lock) { downloadMutexes.getOrPut(spec.lang) { Mutex() } }
            mutex.withLock {
                val epoch = synchronized(lock) { deleteEpoch }
                val target = packFile(baseDir, spec)
                if (isInstalled(baseDir, spec)) return@withLock target
                val dir = target.parentFile ?: throw IOException("Invalid slang directory")
                check(dir.isDirectory || dir.mkdirs()) {
                    "Could not create slang directory ${dir.path}"
                }
                val url = SlangCatalog.resolveDownloadUrl(baseUrl, spec, allowLoopbackHttp)
                val gzTemp = File(dir, "${spec.localFileName}.${UUID.randomUUID()}.gz.partial")
                val rawTemp = File(dir, "${spec.localFileName}.${UUID.randomUUID()}.vsl1.partial")
                try {
                    val downloader =
                        VerifiedFileDownloader(
                            client = httpClient,
                            allowLoopbackHttp = allowLoopbackHttp,
                            redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
                        )
                    try {
                        downloader.downloadFile(
                            url = url,
                            target = gzTemp,
                            options =
                                VerifiedFileDownloader.RequestOptions(
                                    maxBytes = spec.gzipBytes,
                                    expectedBytes = spec.gzipBytes,
                                    expectedSha256 = spec.gzipSha256,
                                    stripIdentityHeaders = true,
                                    retry = VerifiedFileDownloader.RetryPolicy(maxRetries = 1),
                                ),
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Exception) {
                        if (synchronized(lock) { deleteEpoch != epoch }) {
                            throw CancellationException("Slang pack store cleared during download")
                        }
                        throw err
                    }
                    if (synchronized(lock) { deleteEpoch != epoch }) {
                        throw CancellationException("Slang pack store cleared during download")
                    }
                    currentCoroutineContext().ensureActive()
                    try {
                        decompressAndVerify(gzTemp, rawTemp, spec)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (err: Exception) {
                        if (synchronized(lock) { deleteEpoch != epoch }) {
                            throw CancellationException("Slang pack store cleared during download")
                        }
                        throw err
                    }
                    currentCoroutineContext().ensureActive()
                    val verifiedReader = readPackOrCancelIfCleared(rawTemp, epoch)
                    check(verifiedReader.lang == spec.lang) {
                        "VSL1 pack lang '${verifiedReader.lang}' != catalog '${spec.lang}'"
                    }
                    val staleBeforeReplace =
                        synchronized(lock) {
                            if (deleteEpoch != epoch) {
                                true
                            } else {
                                readerCache.remove(spec.lang)
                                VerifiedFileDownloader.atomicReplaceFile(rawTemp, target)
                                false
                            }
                        }
                    if (staleBeforeReplace) {
                        rawTemp.delete()
                        throw CancellationException("Slang pack store cleared during download")
                    }
                    cleanupStaleVersions(dir, spec)
                    val installedReader = readPackOrCancelIfCleared(target, epoch)
                    val staleBeforeCache =
                        synchronized(lock) {
                            if (deleteEpoch != epoch) {
                                true
                            } else {
                                readerCache[spec.lang] = spec.localFileName to installedReader
                                false
                            }
                        }
                    if (staleBeforeCache) {
                        target.delete()
                        throw CancellationException("Slang pack store cleared during install")
                    }
                    target
                } finally {
                    if (gzTemp.exists()) gzTemp.delete()
                    if (rawTemp.exists()) rawTemp.delete()
                }
            }
        }

    suspend fun prefetchForPair(
        context: Context,
        source: String,
        target: String,
        allowCellular: Boolean = true,
    ) {
        val langs =
            listOf(source, target, "en")
                .map(SlangTranslationAugmenter::canonicalSlangLanguage)
                .filter { it.isNotEmpty() }
                .distinct()
        for (lang in langs) {
            try {
                ensureInstalled(context, lang, allowCellular)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                SlangCatalogLoader.logWarn(
                    "Slang pack prefetch skipped for $lang: ${error.javaClass.simpleName}"
                )
            }
        }
    }

    fun prefetchForPairInBackground(
        source: String,
        target: String,
        allowCellular: Boolean = true,
        context: Context? = BergamotRuntimeContext.appContext,
    ) {
        val app = context?.applicationContext ?: return
        prefetchScope.launch { prefetchForPair(app, source, target, allowCellular) }
    }

    fun deleteAll(context: Context) {
        deleteAllInBaseDir(context.applicationContext.noBackupFilesDir)
    }

    internal fun deleteAllInBaseDir(baseDir: File) {
        synchronized(lock) {
            deleteEpoch += 1L
            prefetchScope.coroutineContext.cancelChildren()
            readerCache.clear()
            val dir = slangDir(baseDir)
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    internal fun launchPrefetchJobForTest(block: suspend () -> Unit): Job = prefetchScope.launch {
        block()
    }

    internal fun cachedReaderCountForTest(): Int = synchronized(lock) { readerCache.size }

    internal fun clearCacheForTest() {
        synchronized(lock) { readerCache.clear() }
    }

    private suspend fun decompressAndVerify(gzFile: File, rawOut: File, spec: SlangPackSpec) {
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
                        if (read.toLong() > spec.rawBytes - total) {
                            throw VerifiedFileDownloader.SizeExceededException(
                                Long.MAX_VALUE,
                                spec.rawBytes,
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
        if (total != spec.rawBytes) {
            throw VerifiedFileDownloader.SizeMismatchException(total, spec.rawBytes)
        }
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (actualSha != spec.rawSha256.lowercase(Locale.ROOT)) {
            throw VerifiedFileDownloader.ChecksumMismatchException()
        }
    }

    private fun readPackOrCancelIfCleared(file: File, epoch: Long): Vsl1PackReader {
        return try {
            Vsl1PackReader.fromFile(file)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            if (synchronized(lock) { deleteEpoch != epoch }) {
                throw CancellationException("Slang pack store cleared during read")
            }
            throw err
        }
    }

    private fun cleanupStaleVersions(dir: File, current: SlangPackSpec) {
        val prefix = "slang-${current.lang}-v1-"
        val currentName = current.localFileName
        dir.listFiles()?.forEach { file ->
            if (
                file.isFile &&
                    file.name.startsWith(prefix) &&
                    file.name.endsWith(".vsl1") &&
                    file.name != currentName
            ) {
                file.delete()
            }
        }
    }
}
