package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.*
import co.fallsoft.vipi.R
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal data class DownloadPair(val source: String, val target: String) {
    val valid: Boolean
        get() = source != target && source in translationCodes && target in translationCodes

    val models: Set<String>
        get() = setOf(source, target) - "en" // English is built into ML Kit.
}

/** Native model state, independent of transient messages or cached translations. */
internal interface LanguageDownloadStore : AutoCloseable {
    suspend fun installed(pair: DownloadPair): Set<String>

    suspend fun download(pair: DownloadPair, cellular: Boolean)

    suspend fun remove(pair: DownloadPair)
}

internal class NativeLanguageDownloadStore(context: Context? = BergamotRuntimeContext.appContext) :
    LanguageDownloadStore {
    private val manager = RemoteModelManager.getInstance()
    private val translator = LocalTranslation()
    private val bergamot = BergamotEnginePool.defaultOrNull(context)
    private val hybrid =
        HybridLocalTranslation(fallback = translator, genAi = null, bergamot = bergamot)

    override suspend fun installed(pair: DownloadPair): Set<String> {
        require(pair.valid)
        val bergamotReady =
            withContext(Dispatchers.IO) { bergamot?.installedLanguages(pair.models).orEmpty() }
        val mlKitReady =
            (pair.models - bergamotReady)
                .filter { code ->
                    code in mlKitTranslationCodes &&
                        manager
                            .isModelDownloaded(TranslateRemoteModel.Builder(code).build())
                            .await()
                }
                .toSet()
        return bergamotReady + mlKitReady
    }

    override suspend fun download(pair: DownloadPair, cellular: Boolean) {
        require(pair.valid)
        hybrid.prepare(pair.source, pair.target, cellular)
    }

    override suspend fun remove(pair: DownloadPair) {
        require(pair.valid)
        translator.close()
        for (code in pair.models) {
            if (bergamot != null && code in BergamotCatalog.SUPPORTED_CODES) {
                bergamot.removeLanguage(code)
            }
            if (code in mlKitTranslationCodes) {
                val model = TranslateRemoteModel.Builder(code).build()
                if (manager.isModelDownloaded(model).await()) {
                    manager.deleteDownloadedModel(model).await()
                }
            }
        }
    }

    override fun close() = hybrid.close()
}

internal enum class DownloadOperation(val label: Int) {
    DOWNLOADING(R.string.languages_downloading),
    REMOVING(R.string.languages_removing),
}

internal enum class DownloadFailure(val label: Int) {
    CHECK(R.string.languages_check_failed),
    DOWNLOAD(R.string.languages_download_failed),
    REMOVE(R.string.languages_remove_failed),
}

/** Every async completion is tied to the exact visit and pair that requested it. */
internal class LanguageDownloads(
    private val store: LanguageDownloadStore = NativeLanguageDownloadStore()
) : AutoCloseable {
    var pair by mutableStateOf<DownloadPair?>(null)
        private set

    var installed by mutableStateOf<Set<String>?>(null)
        private set

    var checking by mutableStateOf(false)
        private set

    var operation by mutableStateOf<DownloadOperation?>(null)
        private set

    var message by mutableStateOf<DownloadFailure?>(null)
        private set

    val busy: Boolean
        get() = operation != null

    val ready: Boolean
        get() = pair?.models?.let { installed?.containsAll(it) } == true

    private var epoch = 0L
    private var closed = false

    private fun current(token: Long) = !closed && token == epoch

    suspend fun refresh(value: DownloadPair) {
        if (closed || busy) return
        val token = ++epoch
        pair = value
        installed = null
        checking = true
        message = null
        try {
            require(value.valid)
            val observed = store.installed(value)
            require(value.models.containsAll(observed))
            if (current(token)) installed = observed
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (current(token)) message = DownloadFailure.CHECK
        } finally {
            if (current(token)) checking = false
        }
    }

    suspend fun download(cellular: Boolean) {
        val value = pair ?: return
        if (closed || busy || checking || !value.valid || ready || installed == null) return
        perform(value, DownloadOperation.DOWNLOADING, DownloadFailure.DOWNLOAD) {
            store.download(value, cellular)
        }
    }

    suspend fun remove() {
        val value = pair ?: return
        if (closed || busy || checking || !value.valid || installed.isNullOrEmpty()) return
        perform(value, DownloadOperation.REMOVING, DownloadFailure.REMOVE) { store.remove(value) }
    }

    private suspend fun perform(
        value: DownloadPair,
        label: DownloadOperation,
        failure: DownloadFailure,
        action: suspend () -> Unit,
    ) {
        val token = ++epoch
        operation = label
        message = null
        try {
            action()
            val observed = store.installed(value)
            require(value.models.containsAll(observed))
            if (current(token)) installed = observed
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (current(token)) {
                // A failed operation can still have partially changed native storage.
                installed = null
                message = failure
                try {
                    val observed = store.installed(value)
                    require(value.models.containsAll(observed))
                    if (current(token)) installed = observed
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    /* Check again remains available. */
                }
            }
        } finally {
            if (current(token)) operation = null
        }
    }

    fun invalidate() {
        epoch++
        checking = false
        operation = null
        installed = null
        message = null
    }

    override fun close() {
        invalidate()
        closed = true
        store.close()
    }
}

internal data class PackNetwork(val connected: Boolean, val wifi: Boolean)

internal fun packNetworks(manager: ConnectivityManager): Flow<PackNetwork> = callbackFlow {
    fun update() {
        val caps = manager.getNetworkCapabilities(manager.activeNetwork)
        val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        trySend(
            PackNetwork(
                connected,
                connected && caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            )
        )
    }
    val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                update()

            override fun onLost(network: Network) = update()
        }
    manager.registerDefaultNetworkCallback(callback)
    update()
    awaitClose { manager.unregisterNetworkCallback(callback) }
}
    .distinctUntilChanged()

/**
 * Each new choice has its own receipt of installation. A late SDK task cannot mark a newer pair
 * ready.
 */
internal class OnboardingDownloads(
    store: LanguageDownloadStore,
    private val scope: kotlinx.coroutines.CoroutineScope,
    networks: Flow<PackNetwork>,
) : AutoCloseable {
    val downloads = LanguageDownloads(store)
    var selected by mutableStateOf<DownloadPair?>(null)
        private set

    var cellular by mutableStateOf(true)
        private set

    private var active: kotlinx.coroutines.Job? = null

    private var network by mutableStateOf<PackNetwork?>(null)
    val awaitingNetwork: Boolean
        get() = network?.let { if (cellular) !it.connected else !it.wifi } == true

    private val networkJob = scope.launch {
        networks.collect { current ->
            val wasWaiting = awaitingNetwork
            network = current
            // Some SDK failures are terminal even while Wi-Fi is unavailable.
            // Re-submit that confirmed pair when its network condition becomes eligible.
            if (wasWaiting && !awaitingNetwork && downloads.message == DownloadFailure.DOWNLOAD)
                selected?.let { request(it, retry = true) }
        }
    }

    fun request(pair: DownloadPair, retry: Boolean = false) {
        if (!pair.valid || (selected == pair && !retry)) return
        active?.cancel()
        downloads.invalidate()
        selected = pair
        val useCellular = cellular
        active =
            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                downloads.refresh(pair)
                ensureActive()
                downloads.download(useCellular)
            }
    }

    fun allowCellular(value: Boolean) {
        if (cellular == value) return
        cellular = value
        selected?.takeIf { !downloads.ready }?.let { request(it, retry = true) }
    }

    fun revisit() {
        if (active?.isActive != true) {
            selected = null
            downloads.invalidate()
        }
    }

    override fun close() {
        networkJob.cancel()
        active?.cancel()
        downloads.close()
    }
}

internal fun currentPackNetwork(context: Context): PackNetwork {
    val manager =
        context.getSystemService(ConnectivityManager::class.java)
            ?: return PackNetwork(connected = false, wifi = false)
    val caps = manager.getNetworkCapabilities(manager.activeNetwork)
    val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    return PackNetwork(
        connected = connected,
        wifi = connected && caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
    )
}

internal suspend fun detectLanguagesForTexts(texts: List<String>): Set<String> {
    if (texts.isEmpty()) return emptySet()
    val identifier =
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder().setConfidenceThreshold(.8f).build()
        )
    return try {
        buildSet {
            for (text in texts.takeLast(24)) {
                if (text.isBlank()) continue
                val detected =
                    try {
                        identifier.identifyLanguage(text).await()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                detected?.let(::translationCode)?.let(::add)
            }
        }
    } finally {
        identifier.close()
    }
}

internal suspend fun missingTranslationModels(
    requiredLanguages: Set<String>,
    context: Context? = BergamotRuntimeContext.appContext,
): List<String> {
    val needed =
        requiredLanguages
            .map(::canonicalLanguageTag)
            .filter { it in translationCodes && it != "en" }
            .distinct()
    if (needed.isEmpty()) return emptyList()
    val bergamotInstalled =
        withContext(Dispatchers.IO) {
            BergamotEnginePool.defaultOrNull(context)?.installedLanguages(needed).orEmpty()
        }
    val remaining = needed.filter { it !in bergamotInstalled }
    if (remaining.isEmpty()) return emptyList()
    val manager = RemoteModelManager.getInstance()
    val mlKitDownloaded =
        manager
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .await()
            .map { it.language }
            .toSet()
    return remaining.filter { it !in mlKitDownloaded || it !in mlKitTranslationCodes }
}

internal suspend fun downloadTranslationModels(
    models: List<String>,
    allowCellular: Boolean,
    context: Context? = BergamotRuntimeContext.appContext,
) {
    if (models.isEmpty()) return
    context?.applicationContext?.let { app ->
        for (code in models) {
            SlangPackStore.prefetchForPairInBackground(code, "en", allowCellular, app)
        }
        co.fallsoft.vipi.speech.PronunciationPackStore.prefetchBestEffort(app, allowCellular)
    }
    val bergamot = BergamotEnginePool.defaultOrNull(context)
    HybridLocalTranslation(fallback = LocalTranslation(), genAi = null, bergamot = bergamot).use {
        translator ->
        for (code in models) {
            if (code == "en" || code !in translationCodes) continue
            if (!translator.isReady("en", code)) {
                translator.prepare("en", code, allowCellular)
            }
        }
    }
}
