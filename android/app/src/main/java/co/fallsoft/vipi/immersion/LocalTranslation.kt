package co.fallsoft.vipi.immersion

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/** No server fallback. Translation calls never trigger a download implicitly. */
interface LanguageTranslation : AutoCloseable {
    suspend fun prepare(source: String, target: String, cellularAllowed: Boolean)

    suspend fun translate(text: String, source: String, target: String): String

    /**
     * Translates a single [word] in the context of its containing [sentence]. Context-aware
     * implementations (such as on-device GenAI) may override this to disambiguate polysemous words
     * directly; sentence/phrase NMT engines inherit isolated single-word [translate].
     */
    suspend fun translateWordInContext(
        word: String,
        sentence: String,
        source: String,
        target: String,
    ): String = translate(word, source, target)

    // Controlled boundaries must declare their readiness. A message itself
    // never authorizes downloading a newly detected third-language model.
    suspend fun isReady(source: String, target: String): Boolean = source == target
}

internal val LanguageTranslation.requiresStrictPrimaryReadiness: Boolean
    get() = this is LocalTranslation || this is HybridLocalTranslation

class LocalTranslation
internal constructor(
    private val clientFactory: (String, String) -> Translator = { src, dst ->
        Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build()
        )
    },
    private val installedModelsProvider: suspend () -> Set<String> = {
        RemoteModelManager.getInstance()
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .await()
            .map { it.language }
            .toSet()
    },
) : LanguageTranslation {
    constructor() : this(clientFactory = defaultClientFactory)

    private val mutex = Mutex()
    private val stateLock = Any()
    private var closed = false
    private var inUse = false
    private var client: Translator? = null
    private var direction: Pair<String, String>? = null

    private suspend fun <T> withClientLock(block: suspend () -> T): T = mutex.withLock {
        synchronized(stateLock) {
            if (closed) throw CancellationException("LocalTranslation closed")
            inUse = true
        }
        try {
            block()
        } finally {
            val toClose =
                synchronized(stateLock) {
                    inUse = false
                    if (closed) {
                        val current = client
                        client = null
                        direction = null
                        current
                    } else {
                        null
                    }
                }
            toClose?.close()
        }
    }

    /** Must be invoked only while [mutex] is held and [inUse] is `true`. */
    private fun acquireClientLocked(source: String, target: String): Translator {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        require(src != dst)
        require(src in mlKitTranslationCodes && dst in mlKitTranslationCodes)
        val existing =
            synchronized(stateLock) {
                if (closed) throw CancellationException("LocalTranslation closed")
                if (direction == src to dst) client else null
            }
        if (existing != null) return existing
        val previous =
            synchronized(stateLock) {
                val old = client
                client = null
                direction = null
                old
            }
        previous?.close()
        val created = clientFactory(src, dst)
        val shouldDiscard =
            synchronized(stateLock) {
                if (closed) {
                    true
                } else {
                    client = created
                    direction = src to dst
                    false
                }
            }
        if (shouldDiscard) {
            created.close()
            throw CancellationException("LocalTranslation closed")
        }
        return created
    }

    override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean): Unit =
        withClientLock {
            val src = canonicalLanguageTag(source)
            val dst = canonicalLanguageTag(target)
            require(src in mlKitTranslationCodes && dst in mlKitTranslationCodes)
            // A locally installed pair can translate offline without starting the
            // SDK download workflow or waiting for its remote configuration.
            if (isReady(src, dst)) return@withClientLock
            val conditions =
                DownloadConditions.Builder().apply { if (!cellularAllowed) requireWifi() }.build()
            acquireClientLocked(src, dst).downloadModelIfNeeded(conditions).await()
        }

    override suspend fun isReady(source: String, target: String): Boolean {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src == dst) return true
        if (src !in mlKitTranslationCodes || dst !in mlKitTranslationCodes) return false
        val installed = installedModelsProvider()
        return (src == "en" || src in installed) && (dst == "en" || dst in installed)
    }

    override suspend fun translate(text: String, source: String, target: String): String =
        withClientLock {
            // Callers pass complete selected lexical units. Protect technical literals (URLs, bare
            // domains like pool.ntp.org, emails, @handles, code spans) from ML Kit corruption while
            // preserving SDK output intact for prose.
            require(text.length <= 65_536)
            val masked = LiteralMasking.mask(text, maskWrapperTags = false)
            if (masked.placeholders.isEmpty()) {
                return@withClientLock acquireClientLocked(source, target).translate(text).await()
            }
            val segments =
                BergamotTextGuard.splitPreservingLayout(masked.masked, masked.placeholders)
            if (segments.none { it.needsTranslation }) {
                return@withClientLock text
            }
            val client = acquireClientLocked(source, target)
            val translatedCores = segments.map { seg ->
                if (!seg.needsTranslation) seg.core else client.translate(seg.core).await()
            }
            val reassembled = BergamotTextGuard.reassemble(segments, translatedCores)
            LiteralMasking.restore(
                reassembled,
                masked.placeholders,
                allowFuzzyCaseAndSpacing = true,
            ) ?: text
        }

    override fun close() {
        val toClose =
            synchronized(stateLock) {
                closed = true
                if (!inUse) {
                    val current = client
                    client = null
                    direction = null
                    current
                } else {
                    null
                }
            }
        toClose?.close()
    }

    private companion object {
        val defaultClientFactory: (String, String) -> Translator = { src, dst ->
            Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build()
            )
        }
    }
}
