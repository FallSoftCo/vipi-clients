package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.normalizeAttributionBaseUrl as coreNormalizeAttributionBaseUrl
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Process-scoped manager coordinating [PronunciationStoreInstance], download lifecycle state,
 * `"Offline pronunciations only"` preference, atomic sign-out/erasure cache wiping, and audio
 * license attributions.
 */
internal object NativePronunciationStore {
    const val APPROXIMATE_CORE_PACK_MB = 24
    const val PREF_OFFLINE_ONLY = "pronunciation_offline_only"
    const val GLOBAL_AUDIO_NOTICES_URL =
        "${PronunciationCdnClient.DEFAULT_BASE_URL}/v1/THIRD_PARTY_AUDIO_NOTICES.json"
    const val AUDIO_PROCESSING_DISCLOSURE =
        "Audio recordings are trimmed, band-pass filtered, loudness-normalized to -16 LUFS, " +
            "and encoded as 48 kHz Ogg Opus for consistent playback; word-extracted clips from " +
            "Common Voice / FLEURS are segmented from open-licensed sentences via forced " +
            "alignment. Spoken content is unmodified; licensed audio is provided as-is without " +
            "warranties."
    private const val PREFS_NAME = "preferences"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()

    @Volatile private var defaultInstance: PronunciationStoreInstance? = null
    @Volatile private var defaultRootKey: String? = null
    @Volatile private var activeCoordinator: PronunciationDownloadCoordinator? = null
    @Volatile private var activeCoordinatorRootKey: String? = null

    internal var uiDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate

    var revision by mutableIntStateOf(0)
        private set

    var offlineOnlyRevision by mutableIntStateOf(0)
        private set

    val states = mutableStateMapOf<String, PronunciationPackState>()

    val catalogCoreBytes = mutableStateMapOf<String, Long>()

    fun statesFlow(context: Context): StateFlow<Map<String, PronunciationPackState>> =
        coordinator(context).statesFlow

    fun instance(context: Context): PronunciationStoreInstance {
        val app = context.applicationContext
        val key = "${app.noBackupFilesDir.absolutePath}|${app.cacheDir.absolutePath}"
        defaultInstance?.let { existing ->
            if (defaultRootKey == key) {
                val phrases = StudioPhrasesStore.instance(app)
                if (existing.companionStudioPhrasesStore !== phrases) {
                    existing.companionStudioPhrasesStore = phrases
                }
                return existing
            }
        }
        return synchronized(stateLock) {
            defaultInstance
                ?.takeIf { defaultRootKey == key }
                ?.also { existing ->
                    val phrases = StudioPhrasesStore.instance(app)
                    if (existing.companionStudioPhrasesStore !== phrases) {
                        existing.companionStudioPhrasesStore = phrases
                    }
                }
                ?: PronunciationStoreInstance(
                        noBackupFilesDir = app.noBackupFilesDir,
                        cacheDir = app.cacheDir,
                        cdnClient = PronunciationCdnClient(),
                        isOfflineOnlyProvider = { isOfflineOnly(app) },
                        companionStudioStore = StudioVoiceStore.instance(app),
                    )
                    .also {
                        it.companionStudioPhrasesStore = StudioPhrasesStore.instance(app)
                        defaultInstance = it
                        defaultRootKey = key
                    }
        }
    }

    private fun coordinator(context: Context): PronunciationDownloadCoordinator {
        val app = context.applicationContext
        val key = "${app.noBackupFilesDir.absolutePath}|${app.cacheDir.absolutePath}"
        activeCoordinator?.let { existing ->
            if (activeCoordinatorRootKey == key) return existing
        }
        return synchronized(stateLock) {
            activeCoordinator?.takeIf { activeCoordinatorRootKey == key }
                ?: PronunciationDownloadCoordinator(
                        storeProvider = { instance(app) },
                        isOfflineOnlyProvider = { isOfflineOnly(app) },
                        canDownloadOnNetworkProvider = { allowCellular ->
                            canDownloadOnNetwork(app, allowCellular)
                        },
                        scope = scope,
                        onStatePublished = { lang, state, bumpRevision, isCurrent ->
                            scope.launch(uiDispatcher) {
                                if (!isCurrent()) return@launch
                                states[lang] = state
                                if (bumpRevision) revision++
                            }
                        },
                        onCatalogCoreBytes = { lang, bytes ->
                            scope.launch(uiDispatcher) { catalogCoreBytes[lang] = bytes }
                        },
                    )
                    .also {
                        activeCoordinator = it
                        activeCoordinatorRootKey = key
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
        if (offlineOnly) {
            StudioVoiceStore.cancelAllDownloads()
            StudioPhrasesStore.cancelAllDownloads()
        }
        notifyOfflineOnlyReset()
    }

    fun notifyOfflineOnlyReset() {
        scope.launch(uiDispatcher) { offlineOnlyRevision++ }
    }

    fun notifyStudioPackChanged() {
        scope.launch(uiDispatcher) { revision++ }
    }

    fun stateFor(context: Context, language: String): PronunciationPackState {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        if (!PronunciationCdnClient.isSafeLangCode(baseLang)) return PronunciationPackState.Idle
        val app = context.applicationContext
        val coord = coordinator(app)
        val snapshot = states[baseLang]
        val flow = coord.currentState(baseLang)
        coord.hydrateAsyncIfNeeded(baseLang)
        return snapshot ?: flow
    }

    fun isCoreInstalled(context: Context, language: String): Boolean =
        instance(context).isCorePackInstalled(language)

    fun isAnyCoreInstalled(context: Context, language: String): Boolean =
        isCoreInstalled(context, language) ||
            StudioVoiceStore.instance(context).isCorePackInstalled(language) ||
            StudioPhrasesStore.instance(context).isCorePackInstalled(language)

    fun installedLanguages(context: Context): Set<String> =
        instance(context).installedCoreLanguages()

    fun installedAnyLanguages(context: Context): Set<String> =
        installedLanguages(context) +
            StudioVoiceStore.instance(context).installedCoreLanguages() +
            StudioPhrasesStore.instance(context).installedCoreLanguages()

    fun refreshCatalogAvailability(context: Context, language: String) {
        coordinator(context).refreshCatalogAvailability(language)
    }

    fun startCoreDownload(
        context: Context,
        language: String,
        allowCellular: Boolean = true,
    ): Boolean {
        StudioVoiceStore.startBackgroundCoreDownload(context, language, allowCellular)
        StudioPhrasesStore.startBackgroundCoreDownload(context, language, allowCellular)
        return coordinator(context).startCoreDownload(language, allowCellular, automatic = false)
    }

    fun autoDownloadIfNeeded(
        context: Context,
        language: String,
        allowCellular: Boolean = false,
    ): Boolean {
        StudioVoiceStore.startBackgroundCoreDownload(context, language, allowCellular)
        StudioPhrasesStore.startBackgroundCoreDownload(context, language, allowCellular)
        return coordinator(context).autoDownloadIfNeeded(language, allowCellular = allowCellular)
    }

    fun cancelCoreDownload(language: String) {
        StudioVoiceStore.cancelDownload(language)
        StudioPhrasesStore.cancelDownload(language)
        activeCoordinator?.cancelCoreDownload(language)
    }

    fun evictInMemoryBucketReaders() {
        defaultInstance?.evictInMemoryBucketReaders()
        defaultInstance?.companionStudioStore?.evictInMemoryBucketReaders()
        defaultInstance?.companionStudioPhrasesStore?.evictInMemoryBucketReaders()
        OggOpusDecoder.releaseCachedCodec()
    }

    suspend fun removeCorePack(context: Context, language: String) {
        StudioVoiceStore.removeCorePack(context, language)
        StudioPhrasesStore.removeCorePack(context, language)
        coordinator(context).removeCorePack(language)
    }

    suspend fun deleteCorePack(context: Context, language: String) {
        removeCorePack(context, language)
    }

    /**
     * Atomically wipes Stage 2 transient LRU buckets on sign-out while preserving account-
     * independent Stage 1 Core Packs AND their `VBF1` Bloom filters.
     */
    fun clearTransientCache(context: Context) {
        val app = context.applicationContext
        runCatching { instance(app).clearTransientCache(clearInstalledBloom = false) }
        runCatching {
            File(app.cacheDir, PronunciationStoreInstance.BUCKETS_DIR_NAME).deleteRecursively()
        }
        runCatching {
            StudioVoiceStore.instance(app).clearTransientCache(clearInstalledBloom = false)
        }
        runCatching { File(app.cacheDir, StudioVoiceStore.BUCKETS_DIR_NAME).deleteRecursively() }
        runCatching { StudioPhrasesStore.clearForAccountSwitch(app) }
        synchronized(stateLock) {
            defaultInstance?.companionStudioPhrasesStore = StudioPhrasesStore.instance(app)
        }
        activeCoordinator?.resetProbesForTransientClear()
    }

    /**
     * Atomically cancels in-flight downloads and wipes Stage 2 LRU buckets AND Bloom filters during
     * full local account deletion.
     */
    fun clearForAccountDeletion(context: Context) {
        val app = context.applicationContext
        activeCoordinator?.cancelAllForAccountDeletion()
        runCatching { StudioVoiceStore.clearForAccountDeletion(app) }
        runCatching { StudioPhrasesStore.clearForAccountDeletion(app) }
        runCatching { OggOpusDecoder.releaseCachedCodec() }
        runCatching { instance(app).clearTransientCache(clearInstalledBloom = true) }
        runCatching {
            File(app.cacheDir, PronunciationStoreInstance.BUCKETS_DIR_NAME).deleteRecursively()
        }
        runCatching {
            File(app.cacheDir, PronunciationStoreInstance.BLOOM_DIR_NAME).deleteRecursively()
        }
        runCatching {
            File(app.noBackupFilesDir, PronunciationStoreInstance.BLOOM_DIR_NAME)
                .deleteRecursively()
        }
        synchronized(stateLock) {
            defaultInstance = null
            defaultRootKey = null
        }
        notifyOfflineOnlyReset()
    }

    fun collectAudioAttributions(context: Context): List<PronunciationAudioAttribution> =
        instance(context).collectAudioAttributions()

    fun cachedCatalog(context: Context): VpackCatalogManifest? =
        instance(context).cachedCatalogSnapshot()

    fun normalizeAttributionBaseUrl(raw: String): String = coreNormalizeAttributionBaseUrl(raw)

    fun formatPronunciationCorpusSource(
        source: String,
        license: VpackLicense? = null,
        baseUrl: String = "",
    ): String {
        val raw = source.trim()
        if (raw.isEmpty()) return "Open Pronunciation Corpus"
        return when (raw.lowercase(Locale.ROOT)) {
            "commons_studio" -> "Wikimedia Commons"
            "lingualibre_wikipa" -> "Lingua Libre / WikIPA"
            "lingualibre" -> "Lingua Libre"
            "wiktionary_commons",
            "wikipa",
            "wiktionary",
            "wikimedia",
            "wikimedia_commons" -> "Wiktionary / Wikimedia Commons"
            "shtooka",
            "shtooka_swac" -> "Shtooka"
            "tatoeba" -> "Tatoeba"
            "common_voice",
            "commonvoice" -> "Mozilla Common Voice"
            "fleurs",
            "google_fleurs" -> "Google FLEURS"
            "cv_extracted" ->
                when {
                    license == VpackLicense.CC_BY_4_0 ||
                        baseUrl.contains("fleurs", ignoreCase = true) ->
                        "Google FLEURS (Word-Extracted)"
                    license == VpackLicense.CC0_1_0 -> "Mozilla Common Voice (Word-Extracted)"
                    else -> "Common Voice / FLEURS (Word-Extracted)"
                }
            else ->
                raw.replace('_', ' ')
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .joinToString(" ") { part ->
                        part.replaceFirstChar { ch -> ch.titlecase(Locale.US) }
                    }
        }
    }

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
                "directly from installed offline packs and cached rare-word audio below."
        if (attributions.isEmpty()) {
            return listOf(
                intro,
                corpora,
                AUDIO_PROCESSING_DISCLOSURE,
                "No human pronunciation packs or cached rare-word audio are currently loaded on this device.",
            )
        }
        val lines = ArrayList<String>(attributions.size + 3)
        lines.add(intro)
        lines.add(corpora)
        lines.add(AUDIO_PROCESSING_DISCLOSURE)
        for (item in attributions) {
            val packLabel = if (item.packKind == VpackPackKind.CORE) "Core Pack" else "Cached Audio"
            val sourceLabel =
                formatPronunciationCorpusSource(item.source, item.license, item.baseUrl)
            val safeUrl = normalizeAttributionBaseUrl(item.baseUrl)
            val urlPart = if (safeUrl.isNotEmpty()) " · $safeUrl" else ""
            lines.add(
                "[${item.language} · $packLabel] ${item.speakerName} ($sourceLabel) — " +
                    "${item.license.spdxLabel} (${item.license.deedUrl})$urlPart"
            )
        }
        return lines
    }

    internal fun canDownloadOnNetwork(context: Context, allowCellular: Boolean): Boolean {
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
internal fun HumanPronunciationSettingsCard(
    target: String,
    onOpenAudioCredits: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    NativePronunciationStore.revision
    NativePronunciationStore.offlineOnlyRevision
    val state = NativePronunciationStore.stateFor(app, target)
    val offlineOnly = NativePronunciationStore.isOfflineOnly(app)
    val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(target)
    val catalogBytes = NativePronunciationStore.catalogCoreBytes[baseLang]
    val sizeLabel =
        catalogBytes?.takeIf { it > 0L }?.let { formatPackBytes(it, nonBreakingSpace = true) }
            ?: stringResource(R.string.pronunciation_pack_size_fallback)
    val name = languageName(target)
    val installed = state as? PronunciationPackState.Installed
    val offlineSwitchLabel = stringResource(R.string.pronunciation_offline_only_title)
    val offlineOnlyHint = stringResource(R.string.pronunciation_pack_offline_only_hint)
    val noNetworkHint = stringResource(R.string.pronunciation_pack_no_network_hint)
    var downloadNotice by remember(target, offlineOnly, state) { mutableStateOf<String?>(null) }
    var confirmRemoval by remember(target) { mutableStateOf(false) }

    LaunchedEffect(target, offlineOnly) {
        if (!offlineOnly) {
            NativePronunciationStore.refreshCatalogAvailability(app, target)
        }
    }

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
                            PronunciationPackState.Unavailable ->
                                stringResource(R.string.pronunciation_pack_unavailable, name)
                            PronunciationPackState.Idle ->
                                stringResource(R.string.pronunciation_pack_prompt, name, sizeLabel)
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
                        onClick = { confirmRemoval = true },
                        modifier = Modifier.testTag("human-pronunciation-remove-button"),
                    ) {
                        Text(
                            stringResource(R.string.pronunciation_pack_remove_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                PronunciationPackState.Unavailable -> {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier =
                            Modifier.fillMaxWidth().testTag("human-pronunciation-unavailable"),
                    ) {
                        Text(stringResource(R.string.pronunciation_pack_coming_soon))
                    }
                }
                PronunciationPackState.Idle,
                PronunciationPackState.Failed -> {
                    Button(
                        onClick = {
                            when {
                                offlineOnly -> downloadNotice = offlineOnlyHint
                                !NativePronunciationStore.canDownloadOnNetwork(
                                    app,
                                    allowCellular = true,
                                ) -> downloadNotice = noNetworkHint
                                else -> {
                                    downloadNotice = null
                                    NativePronunciationStore.startCoreDownload(
                                        app,
                                        target,
                                        allowCellular = true,
                                    )
                                }
                            }
                        },
                        modifier =
                            Modifier.fillMaxWidth().testTag("human-pronunciation-download-button"),
                    ) {
                        Text(
                            text =
                                if (state is PronunciationPackState.Failed) {
                                    stringResource(R.string.pronunciation_pack_retry_action, name)
                                } else {
                                    stringResource(
                                        R.string.pronunciation_pack_download_action,
                                        name,
                                        sizeLabel,
                                    )
                                },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            downloadNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("human-pronunciation-notice"),
                )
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

            if (onOpenAudioCredits != null) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                TextButton(
                    onClick = onOpenAudioCredits,
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("pronunciation-audio-credits-link"),
                ) {
                    Text(
                        stringResource(R.string.pronunciation_audio_credits_link),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Start,
                    )
                }
            }
        }
    }

    if (confirmRemoval) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.pronunciation_pack_remove_confirm_title)) },
            text = {
                Text(stringResource(R.string.pronunciation_pack_remove_confirm_detail, name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoval = false
                        scope.launch { NativePronunciationStore.removeCorePack(app, target) }
                    },
                    modifier = Modifier.testTag("human-pronunciation-confirm-remove"),
                ) {
                    Text(
                        stringResource(R.string.action_remove),
                        color = vipiDestructiveTextColor(),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmRemoval = false },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                    modifier = Modifier.testTag("human-pronunciation-cancel-remove"),
                ) {
                    Text(stringResource(R.string.pronunciation_pack_keep_action))
                }
            },
        )
    }
}

internal fun formatPackBytes(bytes: Long, nonBreakingSpace: Boolean = false): String {
    val sep = if (nonBreakingSpace) "\u00A0" else " "
    if (bytes < 1024L * 1024L) {
        val kb = maxOf(1L, bytes / 1024L)
        return "$kb${sep}KB"
    }
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f%sMB", mb, sep)
}
