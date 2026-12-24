package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Disjoint Studio Voice (`studio-v1/`, `.vpack` v2, `license_id = 7`) pronunciation store and
 * honest UI labeling helper.
 *
 * Strictly isolated from open-licensed human `.vpack` v1 packs (`NativePronunciationStore`):
 * - Uses separate on-disk directories (`studio-voice-packs`, `studio-voice-buckets`,
 *   `studio-voice-bloom`).
 * - Uses `PronunciationCdnClient.studio()` targeting `studio-v1/catalog-v1.json` and accepting only
 *   `.vpack` v2 / `license_id = 7` containers.
 * - Never labels studio-synthesized clips as "Human".
 */
internal object StudioVoiceStore {
    const val CORE_DIR_NAME = "studio-voice-packs"
    const val BUCKETS_DIR_NAME = "studio-voice-buckets"
    const val BLOOM_DIR_NAME = "studio-voice-bloom"

    @Volatile private var cached: PronunciationStoreInstance? = null
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightDownloads = ConcurrentHashMap<String, Job>()

    fun instance(context: Context): PronunciationStoreInstance =
        cached
            ?: synchronized(this) {
                cached
                    ?: run {
                        val appCtx = context.applicationContext
                        create(
                                noBackupFilesDir = appCtx.noBackupFilesDir,
                                cacheDir = appCtx.cacheDir,
                                isOfflineOnlyProvider = {
                                    NativePronunciationStore.isOfflineOnly(appCtx)
                                },
                            )
                            .also { cached = it }
                    }
            }

    internal fun create(
        noBackupFilesDir: File,
        cacheDir: File,
        cdnClient: PronunciationCdnClient = PronunciationCdnClient.studio(),
        isOfflineOnlyProvider: () -> Boolean = { false },
        maxBucketCacheBytes: Long = PronunciationStoreInstance.DEFAULT_MAX_BUCKET_CACHE_BYTES,
        clockMs: () -> Long = System::currentTimeMillis,
        catalogTtlMs: Long = PronunciationStoreInstance.DEFAULT_CATALOG_TTL_MS,
    ): PronunciationStoreInstance {
        require(cdnClient.allowStudio) {
            "StudioVoiceStore requires a studio-enabled PronunciationCdnClient"
        }
        return PronunciationStoreInstance(
            noBackupFilesDir = noBackupFilesDir,
            cacheDir = cacheDir,
            cdnClient = cdnClient,
            isOfflineOnlyProvider = isOfflineOnlyProvider,
            maxBucketCacheBytes = maxBucketCacheBytes,
            clockMs = clockMs,
            catalogTtlMs = catalogTtlMs,
            coreDirName = CORE_DIR_NAME,
            bucketsDirName = BUCKETS_DIR_NAME,
            bloomDirName = BLOOM_DIR_NAME,
            allowStudio = true,
        )
    }

    /** Cancels an in-flight background Studio Voice download for [language], if any. */
    fun cancelDownload(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        inFlightDownloads.remove(baseLang)?.cancel()
    }

    /** Cancels all in-flight background Studio Voice downloads (e.g. offline-only or erasure). */
    fun cancelAllDownloads() {
        val jobs = ArrayList(inFlightDownloads.values)
        inFlightDownloads.clear()
        jobs.forEach { it.cancel() }
    }

    /** Wipes all downloaded Studio Voice packs, Blooms, and cached privacy buckets. */
    fun clearForAccountDeletion(context: Context) {
        cancelAllDownloads()
        val appCtx = context.applicationContext
        val inst = synchronized(this) { cached }
        if (inst != null) {
            inst.clearAll()
        } else {
            File(appCtx.noBackupFilesDir, CORE_DIR_NAME).deleteRecursively()
            File(appCtx.noBackupFilesDir, BLOOM_DIR_NAME).deleteRecursively()
            File(appCtx.cacheDir, BUCKETS_DIR_NAME).deleteRecursively()
        }
        synchronized(this) { cached = null }
    }

    /** Fetches and validates `studio-v1/catalog-v1.json`. */
    suspend fun fetchCatalog(
        context: Context,
        forceRefresh: Boolean = false,
    ): VpackCatalogManifest = instance(context).getCatalog(forceRefresh = forceRefresh)

    /**
     * Best-effort background download of a language's disjoint Studio Voice Core Pack so Human and
     * Studio Voice stay seamlessly mixed without blocking or failing human downloads if
     * `studio-v1/` is unavailable or returns HTTP 404.
     */
    fun startBackgroundCoreDownload(
        context: Context,
        language: String,
        allowCellular: Boolean = false,
    ) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val appCtx = context.applicationContext
        if (NativePronunciationStore.isOfflineOnly(appCtx)) return
        if (!NativePronunciationStore.canDownloadOnNetwork(appCtx, allowCellular)) return
        val existing = inFlightDownloads[baseLang]
        if (existing != null && existing.isActive) return
        val job = bgScope.launch {
            try {
                val store = instance(appCtx)
                if (store.isCorePackInstalled(baseLang)) return@launch
                store.downloadCorePackFromCdn(baseLang)
                NativePronunciationStore.notifyStudioPackChanged()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: Exception) {
                // Non-fatal: Studio Voice pack may not yet be published for this language.
                android.util.Log.d(
                    "StudioVoiceStore",
                    "Background core pack skipped ($baseLang): ${ex.javaClass.simpleName}",
                )
            }
        }
        val prev = inFlightDownloads.putIfAbsent(baseLang, job)
        if (prev != null && prev.isActive) {
            job.cancel()
            return
        }
        job.invokeOnCompletion { inFlightDownloads.remove(baseLang, job) }
    }

    fun removeCorePack(context: Context, language: String) {
        cancelDownload(language)
        instance(context.applicationContext).removeCorePack(language)
        NativePronunciationStore.notifyStudioPackChanged()
    }
}

/** Honest user-facing badge labels for disjoint Studio Voice audio clips. */
internal object StudioVoiceLabel {
    const val BASE_LABEL = "Studio Voice"
    const val SLOW_LABEL = "Studio Voice · Slow"
    const val CATALOG_PATH = PronunciationCatalogParser.STUDIO_CATALOG_PATH

    fun format(accent: String? = null, slow: Boolean = false): String {
        val regionalAccent = accent?.takeIf(HumanPronunciationBridge::isRegionalAccentTag)?.trim()
        return when {
            slow && regionalAccent != null -> "$SLOW_LABEL · $regionalAccent"
            slow -> SLOW_LABEL
            regionalAccent != null -> "$BASE_LABEL · $regionalAccent"
            else -> BASE_LABEL
        }
    }
}
