package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.StudioPhraseResolver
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
        inst?.clearAll()
        File(appCtx.noBackupFilesDir, CORE_DIR_NAME).deleteRecursively()
        File(appCtx.noBackupFilesDir, BLOOM_DIR_NAME).deleteRecursively()
        File(appCtx.cacheDir, BUCKETS_DIR_NAME).deleteRecursively()
        File(appCtx.cacheDir, BLOOM_DIR_NAME).deleteRecursively()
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

/**
 * Disjoint Studio Phrases (`studio-phrases-v1/`, `.vpack` v2, `license_id = 7`) conversational 2–6
 * word phrase store.
 *
 * Strictly isolated from both human `v1/` packs and single-word `studio-v1/` packs:
 * - Stores Core Packs (`studio_phrase_packs/`), Stage-2 buckets (`studio_phrase_buckets/`), and
 *   `VBF1` Blooms (`studio_phrase_bloom/`) exclusively under `noBackupFilesDir`.
 * - Uses `PronunciationCdnClient.studioPhrases()` targeting `studio-phrases-v1/catalog-v1.json`.
 * - Only consulted for everyday `2..6` word phrases so single-word taps stay on `v1/` +
 *   `studio-v1/` with zero extra network calls.
 * - Atomically wiped on account deletion, sign-out, and account switch.
 */
internal object StudioPhrasesStore {
    const val STUDIO_PHRASES_CATALOG_URL = PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_URL
    const val CORE_DIR_NAME = "studio_phrase_packs"
    const val BUCKETS_DIR_NAME = "studio_phrase_buckets"
    const val BLOOM_DIR_NAME = "studio_phrase_bloom"

    @Volatile private var cached: PronunciationStoreInstance? = null
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightDownloads = ConcurrentHashMap<String, Job>()

    /**
     * Returns `true` iff [text] tokenizes to an everyday `2..6` word phrase eligible for
     * `studio-phrases-v1/` lookup (including ICU word segmentation for `ja`/`zh`/`th`).
     */
    fun isEligiblePhrase(text: String, language: String): Boolean {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (baseLang.isEmpty() || text.isBlank()) return false
        val wordCount =
            PronunciationWordTokenizer.tokenize(text, baseLang).count {
                it.canonicalKey.isNotEmpty()
            }
        return PronunciationTextNormalizer.isStudioPhraseWordCount(wordCount)
    }

    /** Routes [canonicalPhraseKey] using canonical high-bits against catalog [numBuckets]. */
    fun routeBucketHex(language: String, canonicalPhraseKey: String, numBuckets: Int): String =
        StudioPhraseResolver.routeBucketHex(language, canonicalPhraseKey, numBuckets)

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
        cdnClient: PronunciationCdnClient = PronunciationCdnClient.studioPhrases(),
        isOfflineOnlyProvider: () -> Boolean = { false },
        maxBucketCacheBytes: Long = PronunciationStoreInstance.DEFAULT_MAX_BUCKET_CACHE_BYTES,
        clockMs: () -> Long = System::currentTimeMillis,
        catalogTtlMs: Long = PronunciationStoreInstance.DEFAULT_CATALOG_TTL_MS,
    ): PronunciationStoreInstance {
        require(cdnClient.allowStudio && cdnClient.isStudioPhrases) {
            "StudioPhrasesStore requires a studio-phrases-enabled PronunciationCdnClient"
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

    fun cancelDownload(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        inFlightDownloads.remove(baseLang)?.cancel()
    }

    fun cancelAllDownloads() {
        val jobs = ArrayList(inFlightDownloads.values)
        inFlightDownloads.clear()
        jobs.forEach { it.cancel() }
    }

    /** Wipes all `studio-phrases-v1` packs, Blooms, and Stage-2 buckets on account deletion. */
    fun clearForAccountDeletion(context: Context) {
        wipeAll(context)
    }

    /** Wipes all `studio-phrases-v1` packs, Blooms, and Stage-2 buckets on sign-out/switch. */
    fun clearForAccountSwitch(context: Context) {
        wipeAll(context)
    }

    private fun wipeAll(context: Context) {
        cancelAllDownloads()
        val appCtx = context.applicationContext
        val inst = synchronized(this) { cached }
        if (inst != null) {
            inst.clearAll()
        }
        File(appCtx.noBackupFilesDir, CORE_DIR_NAME).deleteRecursively()
        File(appCtx.noBackupFilesDir, BUCKETS_DIR_NAME).deleteRecursively()
        File(appCtx.noBackupFilesDir, BLOOM_DIR_NAME).deleteRecursively()
        File(appCtx.cacheDir, BLOOM_DIR_NAME).deleteRecursively()
        synchronized(this) { cached = null }
    }

    suspend fun fetchCatalog(
        context: Context,
        forceRefresh: Boolean = false,
    ): VpackCatalogManifest = instance(context).getCatalog(forceRefresh = forceRefresh)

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
                android.util.Log.d(
                    "StudioPhrasesStore",
                    "Background phrase core pack skipped ($baseLang): ${ex.javaClass.simpleName}",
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
        val regional =
            co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer.formatRegionalAccentLabel(
                accent
            )
        return when {
            slow && regional != null -> "$SLOW_LABEL · $regional"
            slow -> SLOW_LABEL
            regional != null -> "$BASE_LABEL · $regional"
            else -> BASE_LABEL
        }
    }
}
