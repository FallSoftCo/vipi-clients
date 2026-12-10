package co.fallsoft.vipi.immersion

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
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

class LocalTranslation : LanguageTranslation {
    private val mutex = Mutex()
    private var client: Translator? = null
    private var direction: Pair<String, String>? = null

    private fun client(source: String, target: String): Translator {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        require(src != dst)
        require(src in mlKitTranslationCodes && dst in mlKitTranslationCodes)
        if (direction != src to dst) {
            close()
            client =
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(src)
                        .setTargetLanguage(dst)
                        .build()
                )
            direction = src to dst
        }
        return checkNotNull(client)
    }

    override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean): Unit =
        mutex.withLock {
            val src = canonicalLanguageTag(source)
            val dst = canonicalLanguageTag(target)
            require(src in mlKitTranslationCodes && dst in mlKitTranslationCodes)
            // A locally installed pair can translate offline without starting the
            // SDK download workflow or waiting for its remote configuration.
            if (isReady(src, dst)) return@withLock
            val conditions =
                DownloadConditions.Builder().apply { if (!cellularAllowed) requireWifi() }.build()
            client(src, dst).downloadModelIfNeeded(conditions).await()
        }

    override suspend fun isReady(source: String, target: String): Boolean {
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src == dst) return true
        if (src !in mlKitTranslationCodes || dst !in mlKitTranslationCodes) return false
        val installed =
            RemoteModelManager.getInstance()
                .getDownloadedModels(TranslateRemoteModel::class.java)
                .await()
                .map { it.language }
                .toSet()
        return (src == "en" || src in installed) && (dst == "en" || dst in installed)
    }

    override suspend fun translate(text: String, source: String, target: String): String =
        mutex.withLock {
            // Callers pass complete selected lexical units. The SDK output is
            // preserved intact; no word/phrase dictionary or truncation is used.
            require(text.length <= 65_536)
            client(source, target).translate(text).await()
        }

    override fun close() {
        client?.close()
        client = null
        direction = null
    }
}
