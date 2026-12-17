package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.core.suspendRunCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Low-level native binding seam allowing deterministic JVM unit tests without `.so` loading. */
internal interface BergamotNativeRuntime {
    fun isSupported(): Boolean

    fun createModel(configYaml: String): Long

    fun translate(handle: Long, text: ByteArray): ByteArray?

    fun destroyModel(handle: Long)
}

internal object RealBergamotNativeRuntime : BergamotNativeRuntime {
    override fun isSupported(): Boolean = BergamotNative.isAvailable

    override fun createModel(configYaml: String): Long {
        check(BergamotNative.ensureLibraryLoaded()) { "libvipi_bergamot.so is not loaded" }
        return BergamotNative.nativeCreateModel(configYaml)
    }

    override fun translate(handle: Long, text: ByteArray): ByteArray? {
        check(BergamotNative.ensureLibraryLoaded()) { "libvipi_bergamot.so is not loaded" }
        return BergamotNative.nativeTranslate(handle, text)
    }

    override fun destroyModel(handle: Long) {
        if (BergamotNative.ensureLibraryLoaded()) {
            BergamotNative.nativeDestroyModel(handle)
        }
    }
}

/**
 * Process-scoped in-memory cache of [BergamotHealthStore.isDemoted], hydrated asynchronously on
 * `Dispatchers.IO` so UI pickers ([PracticeLanguages]) can gate Bergamot-only languages without
 * synchronous `SharedPreferences` reads or eager native library loading on the Main thread.
 */
internal object BergamotDemotionState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _demotedFlow = MutableStateFlow(false)
    val demotedFlow: StateFlow<Boolean> = _demotedFlow.asStateFlow()

    @Volatile private var hydrated = false

    fun isDemoted(): Boolean = _demotedFlow.value

    fun update(value: Boolean) {
        _demotedFlow.value = value
        hydrated = true
    }

    fun warmAsync(context: Context) {
        if (hydrated) return
        val app = context.applicationContext
        scope.launch {
            suspendRunCatching { SharedPrefsBergamotHealthStore.shared(app).isDemoted() }
                .onSuccess { update(it) }
        }
    }

    suspend fun refresh(context: Context): Boolean {
        val app = context.applicationContext
        val value =
            withContext(Dispatchers.IO) {
                suspendRunCatching { SharedPrefsBergamotHealthStore.shared(app).isDemoted() }
                    .getOrDefault(false)
            }
        update(value)
        return value
    }
}

/**
 * Persisted two-strike native crash sentinel: if native model creation or first-inference backend
 * initialization terminates the process twice on the current app version, Bergamot auto-demotes to
 * ML Kit fallback so Vipi never crash-loops. Recoverable thrown exceptions clear `in_flight` in
 * `finally` and never count as process crashes.
 */
internal interface BergamotHealthStore {
    fun isDemoted(): Boolean

    fun markNativeCriticalStarted()

    fun clearNativeCriticalInFlight()

    fun markNativeCriticalSucceeded()
}

internal class SharedPrefsBergamotHealthStore(
    context: Context,
    private val versionCode: Int = BuildConfig.VERSION_CODE,
) : BergamotHealthStore {
    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private var reconciled = false

    override fun isDemoted(): Boolean =
        synchronized(lock) {
            reconcileLocked()
            val demoted = prefs.getInt(KEY_CRASHES, 0) >= MAX_CONSECUTIVE_CRASHES
            BergamotDemotionState.update(demoted)
            demoted
        }

    override fun markNativeCriticalStarted() {
        synchronized(lock) {
            reconcileLocked()
            prefs.edit().putInt(KEY_VERSION, versionCode).putBoolean(KEY_IN_FLIGHT, true).commit()
        }
    }

    override fun clearNativeCriticalInFlight() {
        synchronized(lock) {
            prefs.edit().putInt(KEY_VERSION, versionCode).putBoolean(KEY_IN_FLIGHT, false).commit()
        }
    }

    override fun markNativeCriticalSucceeded() {
        synchronized(lock) {
            prefs
                .edit()
                .putInt(KEY_VERSION, versionCode)
                .putBoolean(KEY_IN_FLIGHT, false)
                .putInt(KEY_CRASHES, 0)
                .commit()
            BergamotDemotionState.update(false)
        }
    }

    private fun reconcileLocked() {
        if (reconciled) return
        reconciled = true
        val recordedVersion = prefs.getInt(KEY_VERSION, -1)
        if (recordedVersion != versionCode) {
            prefs
                .edit()
                .putInt(KEY_VERSION, versionCode)
                .putBoolean(KEY_IN_FLIGHT, false)
                .putInt(KEY_CRASHES, 0)
                .commit()
            BergamotDemotionState.update(false)
            return
        }
        if (prefs.getBoolean(KEY_IN_FLIGHT, false)) {
            val crashes = prefs.getInt(KEY_CRASHES, 0) + 1
            prefs.edit().putBoolean(KEY_IN_FLIGHT, false).putInt(KEY_CRASHES, crashes).commit()
            BergamotDemotionState.update(crashes >= MAX_CONSECUTIVE_CRASHES)
        } else {
            BergamotDemotionState.update(prefs.getInt(KEY_CRASHES, 0) >= MAX_CONSECUTIVE_CRASHES)
        }
    }

    companion object {
        private const val PREFS_NAME = "vipi_bergamot_health"
        private const val KEY_VERSION = "version_code"
        private const val KEY_IN_FLIGHT = "load_in_flight"
        private const val KEY_CRASHES = "consecutive_crashes"
        private const val MAX_CONSECUTIVE_CRASHES = 2

        @Volatile private var sharedInstance: SharedPrefsBergamotHealthStore? = null

        fun shared(context: Context): SharedPrefsBergamotHealthStore {
            val app = context.applicationContext
            return sharedInstance
                ?: synchronized(this) {
                    sharedInstance
                        ?: SharedPrefsBergamotHealthStore(app).also { sharedInstance = it }
                }
        }
    }
}

/**
 * Tier 1 on-device neural machine translation engine backed by Mozilla Firefox Translations v3.0
 * (`libvipi_bergamot.so` + Play Asset Delivery packs).
 *
 * Ownership: Maintains a bounded LRU-2 pool of native directional handles (`<= 2` loaded models in
 * RAM), serializes all native lifecycle, inference, and pack removal calls under [engineMutex],
 * applies [BergamotTextGuard] to preserve fenced/inline code, URLs, `@handles`, and newlines, and
 * exposes memory-trim eviction for [co.fallsoft.vipi.app.VipiApplication.onTrimMemory].
 */
internal class BergamotTranslationEngine(
    private val packRepo: BergamotPackRepository,
    private val runtime: BergamotNativeRuntime = RealBergamotNativeRuntime,
    private val health: BergamotHealthStore? = null,
    private val maxLoadedModels: Int = DEFAULT_MAX_LOADED_MODELS,
) {
    private data class DirectionKey(val languageCode: String, val enToXx: Boolean)

    private class CachedModel(
        val handle: Long,
        val resolved: ResolvedBergamotDirection,
        var backendVerified: Boolean = false,
    )

    private val engineMutex = Mutex()
    private val lru = LinkedHashMap<DirectionKey, CachedModel>(4, 0.75f, true)

    val isSupported: Boolean
        get() = runtime.isSupported() && (health?.isDemoted() != true)

    fun isLanguageInstalled(code: String): Boolean = isSupported && packRepo.isInstalled(code)

    fun installedLanguages(candidates: Collection<String>): Set<String> =
        if (!isSupported) emptySet() else packRepo.installedCodes(candidates)

    suspend fun downloadLanguage(code: String, cellularAllowed: Boolean) {
        packRepo.download(code, cellularAllowed)
    }

    suspend fun removeLanguage(code: String) {
        val canonical = canonicalLanguageTag(code)
        engineMutex.withLock {
            withContext(NonCancellable + Dispatchers.IO) { evictLanguageLocked(canonical) }
            try {
                packRepo.remove(canonical)
            } finally {
                // NonCancellable guarantees stale native handles are always destroyed even if
                // removal is cancelled mid-flight, while engineMutex blocks concurrent reloads.
                withContext(NonCancellable + Dispatchers.IO) { evictLanguageLocked(canonical) }
            }
        }
    }

    /**
     * Translates a single directional leg (`en -> xx` or `xx -> en`) strictly offline using the
     * installed Bergamot pack. Throws [IllegalStateException] if the pack is missing or Bergamot is
     * unavailable/demoted.
     */
    suspend fun translateLeg(text: String, source: String, target: String): String {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        require(src != dst && (src == "en" || dst == "en")) {
            "Bergamot leg must be en↔xx, got $src->$dst"
        }
        require(text.length <= MAX_INPUT_CHARS) {
            "Bergamot input exceeds $MAX_INPUT_CHARS characters"
        }
        val enToXx = src == "en"
        val nonEnglish = if (enToXx) dst else src
        require(nonEnglish in BergamotCatalog.SUPPORTED_CODES) {
            "Language '$nonEnglish' is not in Bergamot catalog"
        }
        check(withContext(Dispatchers.IO) { isSupported }) {
            "Bergamot native engine is unavailable or demoted on this device"
        }
        if (!MessageSegmentation.containsAnyLetter(text)) return text

        return withContext(Dispatchers.Default) {
            engineMutex.withLock {
                val cached = ensureLoadedLocked(DirectionKey(nonEnglish, enToXx))
                translateGuardedLocked(cached, text)
            }
        }
    }

    suspend fun evictLanguage(code: String) {
        val canonical = canonicalLanguageTag(code)
        engineMutex.withLock {
            withContext(NonCancellable + Dispatchers.IO) { evictLanguageLocked(canonical) }
        }
    }

    suspend fun evictAll() {
        engineMutex.withLock {
            withContext(NonCancellable + Dispatchers.IO) {
                val handles = lru.values.map { it.handle }
                lru.clear()
                for (handle in handles) {
                    suspendRunCatching { runtime.destroyModel(handle) }
                }
            }
        }
    }

    internal fun loadedModelCountForTest(): Int = lru.size

    private fun evictLanguageLocked(canonical: String) {
        for (enToXx in listOf(true, false)) {
            lru.remove(DirectionKey(canonical, enToXx))?.let {
                runCatching { runtime.destroyModel(it.handle) }
            }
        }
    }

    private suspend fun ensureLoadedLocked(key: DirectionKey): CachedModel =
        withContext(Dispatchers.IO) {
            val resolved =
                packRepo.resolveDirection(key.languageCode, key.enToXx)
                    ?: error("Bergamot pack for '${key.languageCode}' is not installed")
            val existing = lru[key]
            if (existing != null && existing.resolved == resolved) {
                return@withContext existing
            }
            if (existing != null) {
                lru.remove(key)
                suspendRunCatching { runtime.destroyModel(existing.handle) }
            }
            while (lru.size >= maxLoadedModels) {
                val eldest = lru.entries.iterator().next()
                lru.remove(eldest.key)
                suspendRunCatching { runtime.destroyModel(eldest.value.handle) }
            }
            val yaml =
                BergamotCatalog.buildMarianConfigYaml(
                    modelPath = resolved.modelPath,
                    srcVocabPath = resolved.srcVocabPath,
                    trgVocabPath = resolved.trgVocabPath,
                    lexPath = resolved.lexPath,
                )
            health?.markNativeCriticalStarted()
            val handle =
                try {
                    runtime.createModel(yaml).also { created ->
                        check(created > 0L) {
                            "Bergamot nativeCreateModel returned invalid handle for $key"
                        }
                    }
                } finally {
                    health?.clearNativeCriticalInFlight()
                }
            CachedModel(handle, resolved).also { lru[key] = it }
        }

    private suspend fun translateGuardedLocked(cached: CachedModel, text: String): String {
        val masked = BergamotTextGuard.maskLiterals(text)
        val segments = BergamotTextGuard.splitPreservingLayout(masked.masked, masked.placeholders)
        val translatedCores = segments.map { seg ->
            currentCoroutineContext().ensureActive()
            if (!seg.needsTranslation) seg.core else translateRawLocked(cached, seg.core)
        }
        val reassembled = BergamotTextGuard.reassemble(segments, translatedCores)
        val restored = BergamotTextGuard.restoreLiterals(reassembled, masked.placeholders)
        if (restored != null) return restored

        // Safe fallback if SentencePiece dropped/mangled an opaque placeholder token: translate
        // line-by-line unmasked so Bergamot-only languages never fail or drop user text.
        val unmaskedSegments = BergamotTextGuard.splitPreservingLayout(text, emptyList())
        val unmaskedCores = unmaskedSegments.map { seg ->
            currentCoroutineContext().ensureActive()
            if (!seg.needsTranslation) seg.core else translateRawLocked(cached, seg.core)
        }
        return BergamotTextGuard.reassemble(unmaskedSegments, unmaskedCores)
    }

    private suspend fun translateRawLocked(cached: CachedModel, text: String): String {
        val payload = text.toByteArray(Charsets.UTF_8)
        if (!cached.backendVerified) {
            // Marian initializes ExpressionGraph, weight transposition, and SIMD kernels lazily on
            // the first translateBatch() call; guard that first call with the crash sentinel.
            withContext(Dispatchers.IO) { health?.markNativeCriticalStarted() }
            var succeeded = false
            try {
                val outBytes =
                    runtime.translate(cached.handle, payload)
                        ?: error("Bergamot nativeTranslate returned null")
                cached.backendVerified = true
                withContext(NonCancellable + Dispatchers.IO) {
                    health?.markNativeCriticalSucceeded()
                }
                succeeded = true
                return outBytes.toString(Charsets.UTF_8)
            } finally {
                if (!succeeded) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        health?.clearNativeCriticalInFlight()
                    }
                }
            }
        }
        val outBytes =
            runtime.translate(cached.handle, payload)
                ?: error("Bergamot nativeTranslate returned null")
        return outBytes.toString(Charsets.UTF_8)
    }

    companion object {
        const val DEFAULT_MAX_LOADED_MODELS = 2
        const val MAX_INPUT_CHARS = 65_536
    }
}

/**
 * Process-shared Tier 1 Bergamot engine pool hooked into [co.fallsoft.vipi.app.VipiApplication].
 */
internal object BergamotEnginePool {
    private val evictScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var shared: BergamotTranslationEngine? = null

    fun defaultOrNull(
        context: Context? = BergamotRuntimeContext.appContext
    ): BergamotTranslationEngine? {
        val app = context?.applicationContext ?: return null
        BergamotRuntimeContext.init(app)
        return shared
            ?: synchronized(this) {
                shared
                    ?: PlayAssetBergamotPackStore.defaultOrNull(app)
                        ?.let { repo ->
                            BergamotTranslationEngine(
                                packRepo = repo,
                                runtime = RealBergamotNativeRuntime,
                                health = SharedPrefsBergamotHealthStore.shared(app),
                            )
                        }
                        ?.also { shared = it }
            }
    }

    fun evictAsync() {
        val engine = shared ?: return
        evictScope.launch { engine.evictAll() }
    }
}
