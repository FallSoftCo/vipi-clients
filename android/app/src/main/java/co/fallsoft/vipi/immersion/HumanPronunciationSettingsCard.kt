package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackPackKind
import java.io.File
import java.util.Locale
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

/**
 * Process-scoped manager coordinating [PronunciationStoreInstance], download lifecycle state,
 * `"Offline pronunciations only"` preference, atomic sign-out/erasure cache wiping, and audio
 * license attributions.
 */
internal object NativePronunciationStore {
    const val APPROXIMATE_CORE_PACK_MB = 15
    const val PREF_OFFLINE_ONLY = "pronunciation_offline_only"
    private const val PREFS_NAME = "preferences"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private val activeJobs = HashMap<String, Job>()
    private val stateEpochs = HashMap<String, Long>()
    private val hydratedLanguages = HashSet<String>()
    private val hydratingLanguages = HashSet<String>()

    @Volatile private var defaultInstance: PronunciationStoreInstance? = null
    @Volatile private var defaultRootKey: String? = null

    internal var uiDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate

    private val _statesFlow = MutableStateFlow<Map<String, PronunciationPackState>>(emptyMap())
    val statesFlow: StateFlow<Map<String, PronunciationPackState>> = _statesFlow.asStateFlow()

    var revision by mutableIntStateOf(0)
        private set

    var offlineOnlyRevision by mutableIntStateOf(0)
        private set

    val states = mutableStateMapOf<String, PronunciationPackState>()

    fun instance(context: Context): PronunciationStoreInstance {
        val app = context.applicationContext
        val key = "${app.noBackupFilesDir.absolutePath}|${app.cacheDir.absolutePath}"
        defaultInstance?.let { existing ->
            if (defaultRootKey == key) return existing
        }
        return synchronized(stateLock) {
            defaultInstance?.takeIf { defaultRootKey == key }
                ?: PronunciationStoreInstance(
                        noBackupFilesDir = app.noBackupFilesDir,
                        cacheDir = app.cacheDir,
                        cdnClient = PronunciationCdnClient(),
                        isOfflineOnlyProvider = { isOfflineOnly(app) },
                    )
                    .also {
                        defaultInstance = it
                        defaultRootKey = key
                    }
        }
    }

    fun isOfflineOnly(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_OFFLINE_ONLY, false)

    fun setOfflineOnly(context: Context, offlineOnly: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(PREF_OFFLINE_ONLY, offlineOnly)
            .apply()
        scope.launch(uiDispatcher) { offlineOnlyRevision++ }
    }

    fun stateFor(context: Context, language: String): PronunciationPackState {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return PronunciationPackState.Idle
        val snapshot = states[baseLang]
        val flow = _statesFlow.value[baseLang]
        hydrateAsyncIfNeeded(context.applicationContext, baseLang)
        return snapshot ?: flow ?: PronunciationPackState.Idle
    }

    fun isCoreInstalled(context: Context, language: String): Boolean =
        instance(context).isCorePackInstalled(language)

    fun startCoreDownload(
        context: Context,
        language: String,
        allowCellular: Boolean = true,
    ): Boolean {
        val app = context.applicationContext
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return false
        if (!canDownloadOnNetwork(app, allowCellular)) return false
        synchronized(stateLock) {
            if (activeJobs[baseLang]?.isActive == true) return true
            val epoch = nextEpochLocked(baseLang)
            activeJobs[baseLang] = scope.launch {
                val existing = withContext(Dispatchers.IO) { instance(app).corePackStats(baseLang) }
                if (existing != null) {
                    publishState(baseLang, existing, epoch, bumpRevision = true)
                    return@launch
                }
                publishState(baseLang, PronunciationPackState.Downloading(0f), epoch)
                try {
                    instance(app).downloadCorePackFromCdn(baseLang) { progress ->
                        publishState(baseLang, PronunciationPackState.Downloading(progress), epoch)
                    }
                    val installed =
                        withContext(Dispatchers.IO) { instance(app).corePackStats(baseLang) }
                            ?: PronunciationPackState.Failed
                    publishState(
                        baseLang,
                        installed,
                        epoch,
                        bumpRevision = installed is PronunciationPackState.Installed,
                    )
                } catch (cancelled: CancellationException) {
                    publishState(baseLang, PronunciationPackState.Idle, epoch)
                    throw cancelled
                } catch (_: Exception) {
                    publishState(baseLang, PronunciationPackState.Failed, epoch)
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

    fun evictInMemoryBucketReaders() {
        defaultInstance?.evictInMemoryBucketReaders()
    }

    suspend fun removeCorePack(context: Context, language: String) {
        val app = context.applicationContext
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return
        val epoch: Long
        val job: Job?
        synchronized(stateLock) {
            epoch = nextEpochLocked(baseLang)
            job = activeJobs.remove(baseLang)
        }
        job?.cancel()
        withContext(NonCancellable) {
            job?.join()
            withContext(Dispatchers.IO) { instance(app).removeCorePack(baseLang) }
            publishState(baseLang, PronunciationPackState.Idle, epoch, bumpRevision = true)
        }
    }

    /** Atomically wipes Stage 2 LRU buckets & Bloom filters on sign-out and account erasure. */
    fun clearTransientCache(context: Context) {
        val app = context.applicationContext
        runCatching { instance(app).clearTransientCache() }
        runCatching {
            File(app.cacheDir, PronunciationStoreInstance.BUCKETS_DIR_NAME).deleteRecursively()
        }
        runCatching {
            File(app.cacheDir, PronunciationStoreInstance.BLOOM_DIR_NAME).deleteRecursively()
        }
    }

    fun collectAudioAttributions(context: Context): List<PronunciationAudioAttribution> =
        instance(context).collectAudioAttributions()

    fun formatAudioAttributionNotice(
        attributions: List<PronunciationAudioAttribution>
    ): List<String> {
        val intro =
            "Vipi uses exclusively commercial-safe, open-licensed human pronunciation " +
                "recordings verified against strict SPDX allowlists (CC0-1.0, Public Domain, " +
                "CC-BY-2.0-FR, CC-BY-3.0, CC-BY-4.0, CC-BY-SA-3.0, CC-BY-SA-4.0)."
        val corpora =
            "Supported open-licensed human pronunciation corpora include Lingua Libre, " +
                "Wikimedia Commons, Wiktionary, Shtooka, Tatoeba, Google FLEURS, and Mozilla " +
                "Common Voice (CC0, CC-BY, and CC-BY-SA). Per-speaker attributions are read " +
                "directly from installed offline packs and cached privacy buckets below."
        if (attributions.isEmpty()) {
            return listOf(
                intro,
                corpora,
                "No human pronunciation packs or cached buckets are currently loaded on this device.",
            )
        }
        val lines = ArrayList<String>(attributions.size + 2)
        lines.add(intro)
        lines.add(corpora)
        for (item in attributions) {
            val packLabel =
                if (item.packKind == VpackPackKind.CORE) "Core Pack" else "Cached Bucket"
            val urlPart = if (item.baseUrl.isNotBlank()) " · ${item.baseUrl}" else ""
            lines.add(
                "[${item.language} · $packLabel] ${item.speakerName} (${item.source}) — " +
                    "${item.license.spdxLabel}$urlPart"
            )
        }
        return lines
    }

    private fun hydrateAsyncIfNeeded(app: Context, baseLang: String) {
        val epoch: Long
        synchronized(stateLock) {
            if (baseLang in hydratedLanguages || baseLang in hydratingLanguages) return
            if (activeJobs[baseLang]?.isActive == true) return
            hydratingLanguages.add(baseLang)
            epoch = stateEpochs[baseLang] ?: 0L
        }
        scope.launch(Dispatchers.IO) {
            try {
                val stats = instance(app).corePackStats(baseLang)
                val resolved = stats ?: PronunciationPackState.Idle
                val shouldPublish =
                    synchronized(stateLock) {
                        if ((stateEpochs[baseLang] ?: 0L) != epoch) return@synchronized false
                        if (activeJobs[baseLang]?.isActive == true) return@synchronized false
                        hydratedLanguages.add(baseLang)
                        val prev = _statesFlow.value[baseLang]
                        _statesFlow.value = _statesFlow.value + (baseLang to resolved)
                        prev != resolved || stats != null
                    }
                if (shouldPublish) {
                    scope.launch(uiDispatcher) {
                        if (!isEpochCurrent(baseLang, epoch)) return@launch
                        states[baseLang] = resolved
                        if (stats != null) revision++
                    }
                }
            } finally {
                synchronized(stateLock) { hydratingLanguages.remove(baseLang) }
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
        scope.launch(uiDispatcher) {
            if (!isEpochCurrent(language, expectedEpoch)) return@launch
            states[language] = state
            if (bumpRevision) revision++
        }
    }

    private fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return allowCellular || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}

/**
 * Clean Stage 1 offline human pronunciation pack download/delete manager and "Offline
 * pronunciations only" privacy toggle displayed in Language Downloads alongside neural voices.
 */
@Composable
internal fun HumanPronunciationSettingsCard(target: String) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    NativePronunciationStore.revision
    NativePronunciationStore.offlineOnlyRevision
    val state = NativePronunciationStore.stateFor(app, target)
    val offlineOnly = NativePronunciationStore.isOfflineOnly(app)
    val name = languageName(target)
    val installed = state as? PronunciationPackState.Installed
    val offlineSwitchLabel = stringResource(R.string.pronunciation_offline_only_title)

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag("human-pronunciation-settings-card"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    if (installed != null) Icons.Outlined.CheckCircle else Icons.Outlined.GraphicEq,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.pronunciation_pack_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                    val summary =
                        when (state) {
                            is PronunciationPackState.Downloading -> {
                                val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                                stringResource(R.string.pronunciation_pack_downloading, name, pct)
                            }
                            is PronunciationPackState.Installed ->
                                stringResource(
                                    R.string.pronunciation_pack_ready,
                                    name,
                                    formatPackBytes(state.bytes),
                                )
                            PronunciationPackState.Idle ->
                                stringResource(
                                    R.string.pronunciation_pack_prompt,
                                    name,
                                    NativePronunciationStore.APPROXIMATE_CORE_PACK_MB,
                                )
                            PronunciationPackState.Failed ->
                                stringResource(R.string.pronunciation_pack_failed, name)
                        }
                    Text(
                        summary,
                        color =
                            if (state is PronunciationPackState.Failed)
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when (state) {
                is PronunciationPackState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = { NativePronunciationStore.cancelCoreDownload(target) },
                        modifier = Modifier.testTag("human-pronunciation-cancel-button"),
                    ) {
                        Text(stringResource(R.string.pronunciation_pack_cancel_action))
                    }
                }
                is PronunciationPackState.Installed -> {
                    TextButton(
                        onClick = {
                            scope.launch { NativePronunciationStore.removeCorePack(app, target) }
                        },
                        modifier = Modifier.testTag("human-pronunciation-remove-button"),
                    ) {
                        Text(
                            stringResource(R.string.pronunciation_pack_remove_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                PronunciationPackState.Idle,
                PronunciationPackState.Failed -> {
                    Button(
                        onClick = {
                            NativePronunciationStore.startCoreDownload(
                                app,
                                target,
                                allowCellular = true,
                            )
                        },
                        modifier =
                            Modifier.fillMaxWidth().testTag("human-pronunciation-download-button"),
                    ) {
                        Text(
                            if (state is PronunciationPackState.Failed) {
                                stringResource(R.string.pronunciation_pack_retry_action, name)
                            } else {
                                stringResource(
                                    R.string.pronunciation_pack_download_action,
                                    name,
                                    NativePronunciationStore.APPROXIMATE_CORE_PACK_MB,
                                )
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        offlineSwitchLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        stringResource(R.string.pronunciation_offline_only_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = offlineOnly,
                    onCheckedChange = { checked ->
                        NativePronunciationStore.setOfflineOnly(app, checked)
                    },
                    modifier =
                        Modifier.testTag("pronunciation-offline-only-switch").semantics {
                            contentDescription = offlineSwitchLabel
                        },
                )
            }
        }
    }
}

private fun formatPackBytes(bytes: Long): String {
    if (bytes < 1024L * 1024L) {
        val kb = maxOf(1L, bytes / 1024L)
        return "$kb KB"
    }
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
