package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure, testable lifecycle coordinator for Stage 1 Core Pack downloads, automatic Wi-Fi-friendly
 * pre-downloads (onboarding, language switch, Language Downloads), catalog availability probing,
 * cancellation, and full per-language removal.
 */
internal class PronunciationDownloadCoordinator(
    private val storeProvider: () -> PronunciationStoreInstance,
    private val isOfflineOnlyProvider: () -> Boolean,
    private val canDownloadOnNetworkProvider: (allowCellular: Boolean) -> Boolean,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onStatePublished:
        (
            language: String,
            state: PronunciationPackState,
            bumpRevision: Boolean,
            isCurrent: () -> Boolean,
        ) -> Unit =
        { _, _, _, _ ->
        },
    private val onCatalogCoreBytes: (language: String, bytes: Long) -> Unit = { _, _ -> },
) {
    private val stateLock = Any()
    private val activeJobs = HashMap<String, Job>()
    private val stateEpochs = HashMap<String, Long>()
    private val hydratedLanguages = HashSet<String>()
    private val hydratingLanguages = HashSet<String>()
    private val catalogProbedLanguages = HashSet<String>()

    private val _statesFlow = MutableStateFlow<Map<String, PronunciationPackState>>(emptyMap())
    val statesFlow: StateFlow<Map<String, PronunciationPackState>> = _statesFlow.asStateFlow()

    fun currentState(language: String): PronunciationPackState {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return PronunciationPackState.Idle
        return _statesFlow.value[baseLang] ?: PronunciationPackState.Idle
    }

    fun hydrateAsyncIfNeeded(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val epoch: Long
        synchronized(stateLock) {
            if (baseLang in hydratedLanguages || baseLang in hydratingLanguages) return
            if (activeJobs[baseLang]?.isActive == true) return
            hydratingLanguages.add(baseLang)
            epoch = stateEpochs[baseLang] ?: 0L
        }
        scope.launch(ioDispatcher) {
            try {
                val stats = suspendRunCatching {
                    storeProvider().corePackStats(baseLang)
                }
                    .getOrNull()
                val resolved = stats ?: PronunciationPackState.Idle
                val shouldPublish =
                    synchronized(stateLock) {
                        if ((stateEpochs[baseLang] ?: 0L) != epoch) return@synchronized false
                        if (activeJobs[baseLang]?.isActive == true) return@synchronized false
                        hydratedLanguages.add(baseLang)
                        val prev = _statesFlow.value[baseLang]
                        if (prev is PronunciationPackState.Unavailable && stats == null) {
                            return@synchronized false
                        }
                        _statesFlow.value = _statesFlow.value + (baseLang to resolved)
                        prev != resolved || stats != null
                    }
                if (shouldPublish) {
                    onStatePublished(baseLang, resolved, stats != null) {
                        isEpochCurrent(baseLang, epoch)
                    }
                }
            } finally {
                synchronized(stateLock) { hydratingLanguages.remove(baseLang) }
            }
        }
    }

    /**
     * Non-blocking catalog probe marking languages absent from `catalog-v1.json` as
     * [PronunciationPackState.Unavailable] so UI displays "Coming soon" instead of failing on tap.
     */
    fun refreshCatalogAvailability(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        if (isOfflineOnlyProvider() || !canDownloadOnNetworkProvider(true)) return
        val epoch: Long
        synchronized(stateLock) {
            if (activeJobs[baseLang]?.isActive == true) return
            if (!catalogProbedLanguages.add(baseLang)) return
            epoch = stateEpochs[baseLang] ?: 0L
        }
        scope.launch(ioDispatcher) {
            try {
                val store = storeProvider()
                val installed = suspendRunCatching { store.corePackStats(baseLang) }.getOrNull()
                if (installed != null) {
                    publishState(baseLang, installed, epoch, bumpRevision = true)
                    // F-P1-2: reconcile installed Core Pack / Bloom / num_buckets against the
                    // refreshed catalog (refreshing Core Pack on unmetered Wi-Fi, and Bloom /
                    // bucket partitioning on any permitted network).
                    val catalog = store.getCatalog()
                    val entry = catalog.entry(baseLang)
                    if (entry != null && entry.corePack.bytes > 0L) {
                        onCatalogCoreBytes(baseLang, entry.corePack.bytes)
                    }
                    val updated =
                        store.reconcileInstalledWithCatalog(
                            language = baseLang,
                            catalog = catalog,
                            refreshCorePack = canDownloadOnNetworkProvider(false),
                        )
                    if (updated) {
                        suspendRunCatching { store.corePackStats(baseLang) }
                            .getOrNull()
                            ?.let { refreshed ->
                                publishState(baseLang, refreshed, epoch, bumpRevision = true)
                            }
                    }
                    return@launch
                }
                val catalog = store.getCatalog()
                val entry = catalog.entry(baseLang)
                val current = _statesFlow.value[baseLang]
                if (entry == null) {
                    publishState(baseLang, PronunciationPackState.Unavailable, epoch)
                } else {
                    if (entry.corePack.bytes > 0L)
                        onCatalogCoreBytes(baseLang, entry.corePack.bytes)
                    if (current is PronunciationPackState.Unavailable) {
                        publishState(baseLang, PronunciationPackState.Idle, epoch)
                    }
                }
            } catch (cancelled: CancellationException) {
                synchronized(stateLock) { catalogProbedLanguages.remove(baseLang) }
                throw cancelled
            } catch (_: Exception) {
                // Transient offline/network error during background probe: allow retry later
                // without surfacing a false error banner.
                synchronized(stateLock) { catalogProbedLanguages.remove(baseLang) }
            }
        }
    }

    /**
     * Starts a verified Core Pack download. Returns `true` when a new download job was launched,
     * and `false` when blocked by `offlineOnly`, network policy, invalid language, already
     * installed, or an identical download is already in flight.
     */
    fun startCoreDownload(
        language: String,
        allowCellular: Boolean = true,
        automatic: Boolean = false,
    ): Boolean {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return false
        if (isOfflineOnlyProvider()) return false
        if (!canDownloadOnNetworkProvider(allowCellular)) return false
        synchronized(stateLock) {
            if (_statesFlow.value[baseLang] is PronunciationPackState.Installed) return false
            if (activeJobs[baseLang]?.isActive == true) return false
            val epoch = nextEpochLocked(baseLang)
            activeJobs[baseLang] =
                scope.launch(ioDispatcher) {
                    try {
                        val store = storeProvider()
                        val existing = suspendRunCatching {
                            store.corePackStats(baseLang)
                        }
                            .getOrNull()
                        if (existing != null) {
                            publishState(baseLang, existing, epoch, bumpRevision = true)
                            return@launch
                        }
                        val catalog =
                            try {
                                store.getCatalog()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                publishState(
                                    baseLang,
                                    if (automatic) PronunciationPackState.Idle
                                    else PronunciationPackState.Failed,
                                    epoch,
                                )
                                return@launch
                            }
                        val entry = catalog.entry(baseLang)
                        if (entry == null) {
                            synchronized(stateLock) { catalogProbedLanguages.add(baseLang) }
                            publishState(baseLang, PronunciationPackState.Unavailable, epoch)
                            return@launch
                        }
                        if (entry.corePack.bytes > 0L)
                            onCatalogCoreBytes(baseLang, entry.corePack.bytes)
                        publishState(baseLang, PronunciationPackState.Downloading(0f), epoch)
                        store.downloadCorePackFromCdn(baseLang) { progress ->
                            publishState(
                                baseLang,
                                PronunciationPackState.Downloading(progress),
                                epoch,
                            )
                        }
                        val installed = suspendRunCatching {
                            store.corePackStats(baseLang)
                        }
                            .getOrNull()
                        if (installed != null) {
                            publishState(baseLang, installed, epoch, bumpRevision = true)
                        } else {
                            publishState(
                                baseLang,
                                if (automatic) PronunciationPackState.Idle
                                else PronunciationPackState.Failed,
                                epoch,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        publishState(baseLang, PronunciationPackState.Idle, epoch)
                        throw cancelled
                    } catch (_: Exception) {
                        publishState(
                            baseLang,
                            if (automatic) PronunciationPackState.Idle
                            else PronunciationPackState.Failed,
                            epoch,
                        )
                    } finally {
                        val currentJob = coroutineContext[Job]
                        synchronized(stateLock) {
                            if (activeJobs[baseLang] === currentJob) {
                                activeJobs.remove(baseLang)
                            }
                        }
                    }
                }
        }
        return true
    }

    /** Non-blocking, idempotent, exception-safe auto-download helper for onboarding/switching. */
    fun autoDownloadIfNeeded(language: String, allowCellular: Boolean = false): Boolean =
        runCatching {
            startCoreDownload(
                language = language,
                allowCellular = allowCellular,
                automatic = true,
            )
        }
        .getOrDefault(false)

    fun cancelCoreDownload(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val epoch: Long
        val job: Job?
        synchronized(stateLock) {
            epoch = nextEpochLocked(baseLang)
            job = activeJobs.remove(baseLang)
        }
        job?.cancel()
        publishState(baseLang, PronunciationPackState.Idle, epoch)
    }

    suspend fun removeCorePack(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val epoch: Long
        val job: Job?
        synchronized(stateLock) {
            epoch = nextEpochLocked(baseLang)
            job = activeJobs.remove(baseLang)
            catalogProbedLanguages.remove(baseLang)
        }
        job?.cancel()
        withContext(NonCancellable) {
            job?.join()
            withContext(ioDispatcher) { storeProvider().removeCorePack(baseLang) }
            publishState(baseLang, PronunciationPackState.Idle, epoch, bumpRevision = true)
        }
    }

    /** Waits for any active download job for [language] to complete (for deterministic tests). */
    internal suspend fun awaitActiveDownload(language: String) {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val job = synchronized(stateLock) { activeJobs[baseLang] }
        job?.join()
    }

    internal fun resetProbesForTransientClear() {
        synchronized(stateLock) { catalogProbedLanguages.clear() }
    }

    internal fun cancelAllForAccountDeletion() {
        val jobsToCancel: List<Job>
        val cancelledLangs: List<Pair<String, Long>>
        synchronized(stateLock) {
            jobsToCancel = activeJobs.values.toList()
            cancelledLangs = activeJobs.keys.map { lang -> lang to nextEpochLocked(lang) }
            activeJobs.clear()
            catalogProbedLanguages.clear()
            val updated = _statesFlow.value.toMutableMap()
            for ((lang, _) in cancelledLangs) {
                if (updated[lang] is PronunciationPackState.Downloading) {
                    updated[lang] = PronunciationPackState.Idle
                }
            }
            _statesFlow.value = updated
        }
        jobsToCancel.forEach { it.cancel() }
        for ((lang, epoch) in cancelledLangs) {
            onStatePublished(lang, PronunciationPackState.Idle, false) {
                isEpochCurrent(lang, epoch)
            }
        }
    }

    private fun nextEpochLocked(language: String): Long {
        val next = (stateEpochs[language] ?: 0L) + 1L
        stateEpochs[language] = next
        return next
    }

    private fun isEpochCurrent(language: String, epoch: Long): Boolean =
        synchronized(stateLock) { (stateEpochs[language] ?: 0L) == epoch }

    private fun publishState(
        language: String,
        state: PronunciationPackState,
        expectedEpoch: Long,
        bumpRevision: Boolean = false,
    ) {
        synchronized(stateLock) {
            if ((stateEpochs[language] ?: 0L) != expectedEpoch) return
            hydratedLanguages.add(language)
            _statesFlow.value = _statesFlow.value + (language to state)
        }
        onStatePublished(language, state, bumpRevision) { isEpochCurrent(language, expectedEpoch) }
    }
}
