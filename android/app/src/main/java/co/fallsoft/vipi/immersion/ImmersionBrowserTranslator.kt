package co.fallsoft.vipi.immersion

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal data class BrowserTranslationBatchResult(
    val segments: List<BrowserTranslatedSegment>,
    val modelNotReady: Boolean = false,
)

internal sealed interface ReaderTranslationUpdate {
    data object ModelNotReady : ReaderTranslationUpdate

    data class TitleReady(val translatedTitle: String) : ReaderTranslationUpdate

    data class ParagraphReady(
        val index: Int,
        val paragraph: TranslatedReaderParagraph,
    ) : ReaderTranslationUpdate
}

/**
 * Local-only web translator wired to Vipi's on-device [LanguageTranslation] and read-only
 * [IntroducedWords] lookup. Live WebView batches run Shallow word-level immersion only; full Deep
 * translation streams progressively into the native Compose Reader View with bounded LRU caching.
 * Ephemeral session learning never writes webpage entries into the encrypted chat vault.
 */
internal class ImmersionBrowserTranslator(
    private val sourceLanguage: String,
    private val targetLanguage: String,
    private val translator: LanguageTranslation,
    private val vocabulary: IntroducedWords? = null,
    private val maxSegmentCacheEntries: Int = 256,
    private val maxReaderCacheEntries: Int = 256,
    private val languageIdentifier: MessageTranslationLanguage? = null,
) {
    private val lock = Any()
    private val sessionVocabulary = mutableMapOf<String, String>()
    private val segmentCache =
        object :
            LinkedHashMap<String, BrowserTranslatedSegment>(maxSegmentCacheEntries, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, BrowserTranslatedSegment>?
            ): Boolean = size > maxSegmentCacheEntries
        }
    private val readerCache =
        object : LinkedHashMap<String, String>(maxReaderCacheEntries, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, String>?
            ): Boolean = size > maxReaderCacheEntries
        }

    /** Translates a live WebView DOM batch strictly in [BrowserLiveDomMode.SHALLOW] (or [OFF]). */
    suspend fun translateLiveDomBatch(
        segments: List<BrowserSegment>,
        mode: BrowserLiveDomMode,
    ): BrowserTranslationBatchResult {
        if (
            mode == BrowserLiveDomMode.OFF || sourceLanguage == targetLanguage || segments.isEmpty()
        ) {
            return BrowserTranslationBatchResult(
                segments.map { BrowserTranslatedSegment(it.id, it.text, it.text) }
            )
        }

        if (!isTranslatorReady(sourceLanguage, targetLanguage)) {
            return BrowserTranslationBatchResult(
                segments = segments.map { BrowserTranslatedSegment(it.id, it.text, it.text) },
                modelNotReady = true,
            )
        }

        val out = ArrayList<BrowserTranslatedSegment>(segments.size)
        for (segment in segments) {
            currentCoroutineContext().ensureActive()
            val cacheKey = "shallow\u0000$sourceLanguage\u0000$targetLanguage\u0000${segment.text}"
            val cached = synchronized(lock) { segmentCache[cacheKey] }
            if (cached != null) {
                out += cached.copy(id = segment.id)
                continue
            }

            val translated = translateShallow(segment)
            synchronized(lock) { segmentCache[cacheKey] = translated }
            out += translated
        }
        return BrowserTranslationBatchResult(out)
    }

    /** Returns an already-cached Reader translation for [text], if available in this session. */
    fun cachedReaderTranslation(
        text: String,
        effectiveSource: String = sourceLanguage,
    ): String? {
        if (text.isBlank()) return null
        val key = readerCacheKey(text, effectiveSource)
        return synchronized(lock) { readerCache[key] }
    }

    /**
     * Streams progressive on-device Deep translations for an extracted [ReaderArticle], emitting
     * the title first followed by each paragraph as soon as it translates (or immediately from the
     * session LRU cache).
     */
    fun translateReaderArticle(article: ReaderArticle): Flow<ReaderTranslationUpdate> = flow {
        if (sourceLanguage == targetLanguage) {
            if (article.title.isNotBlank()) {
                emit(ReaderTranslationUpdate.TitleReady(article.title))
            }
            article.paragraphs.forEachIndexed { index, paragraph ->
                emit(
                    ReaderTranslationUpdate.ParagraphReady(
                        index = index,
                        paragraph =
                            TranslatedReaderParagraph(
                                paragraph = paragraph,
                                translatedText = paragraph.text,
                                status = ReaderParagraphStatus.TRANSLATED,
                            ),
                    )
                )
            }
            return@flow
        }

        if (!isTranslatorReady(sourceLanguage, targetLanguage)) {
            emit(ReaderTranslationUpdate.ModelNotReady)
            return@flow
        }
        val readinessCache = mutableMapOf((sourceLanguage to targetLanguage) to true)

        if (article.title.isNotBlank()) {
            currentCoroutineContext().ensureActive()
            val translatedTitle = translateReaderTextCached(article.title, readinessCache)
            if (!translatedTitle.isNullOrBlank()) {
                emit(ReaderTranslationUpdate.TitleReady(translatedTitle))
            }
        }

        article.paragraphs.forEachIndexed { index, paragraph ->
            currentCoroutineContext().ensureActive()
            val translated = translateReaderTextCached(paragraph.text, readinessCache)
            val updated =
                if (!translated.isNullOrBlank()) {
                    TranslatedReaderParagraph(
                        paragraph = paragraph,
                        translatedText = translated,
                        status = ReaderParagraphStatus.TRANSLATED,
                    )
                } else {
                    TranslatedReaderParagraph(
                        paragraph = paragraph,
                        translatedText = null,
                        status = ReaderParagraphStatus.FAILED,
                    )
                }
            emit(ReaderTranslationUpdate.ParagraphReady(index = index, paragraph = updated))
        }
    }

    private suspend fun isTranslatorReady(source: String, target: String): Boolean =
        try {
            translator.isReady(source, target)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }

    private suspend fun isPairReady(
        source: String,
        target: String,
        readinessCache: MutableMap<Pair<String, String>, Boolean>,
    ): Boolean {
        val pair = source to target
        readinessCache[pair]?.let {
            return it
        }
        val ready = isTranslatorReady(source, target)
        readinessCache[pair] = ready
        return ready
    }

    private suspend fun detectSource(raw: String): String {
        val identifier = languageIdentifier ?: return sourceLanguage
        val detected =
            try {
                identifier.identify(raw)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        return detected?.let(::translationCode) ?: sourceLanguage
    }

    private fun readerCacheKey(
        text: String,
        effectiveSource: String = sourceLanguage,
    ): String = "reader\u0000$effectiveSource\u0000$targetLanguage\u0000$text"

    private suspend fun translateReaderTextCached(
        raw: String,
        readinessCache: MutableMap<Pair<String, String>, Boolean>,
    ): String? {
        if (!MessageSegmentation.containsAnyLetter(raw)) return raw
        val effectiveSource = detectSource(raw)
        if (effectiveSource == targetLanguage) return raw
        val key = readerCacheKey(raw, effectiveSource)
        synchronized(lock) { readerCache[key] }
            ?.let {
                return it
            }
        if (
            effectiveSource != sourceLanguage &&
                !isPairReady(effectiveSource, targetLanguage, readinessCache)
        ) {
            return null
        }

        val translated = translateDeepText(raw, effectiveSource) ?: return null
        synchronized(lock) { readerCache[key] = translated }
        return translated
    }

    private suspend fun translateDeepText(raw: String, effectiveSource: String): String? {
        val masked = LiteralMasking.mask(raw, maskWrapperTags = false)
        val translated =
            try {
                translator.translate(masked.masked, effectiveSource, targetLanguage).trim()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
        if (translated.isBlank()) return null
        return LiteralMasking.restore(
            translated,
            masked.placeholders,
            allowFuzzyCaseAndSpacing = true,
        )
    }

    /**
     * Stateless / session-local Shallow word-level immersion for live WebView DOM text nodes.
     *
     * Security invariant (C-P1-1): NEVER reads from the private E2EE chat [vocabulary] vault when
     * rewriting live webpage DOM nodes, preventing any page's `MutationObserver` from probing
     * private chat vocabulary. Personalized chat-vault highlighting is restricted strictly to
     * native Compose Reader Mode.
     */
    private suspend fun translateShallow(segment: BrowserSegment): BrowserTranslatedSegment {
        val raw = segment.text
        val tokens = ImmersionBrowserWordSelector.tokens(raw, sourceLanguage)
        if (tokens.isEmpty()) {
            return BrowserTranslatedSegment(segment.id, raw, raw)
        }

        val replacements = mutableMapOf<String, String>()
        val unseen = mutableListOf<ImmersionBrowserWordSelector.Token>()

        for (tok in tokens) {
            if (tok.normalizedKey in replacements) continue
            val knownFromSession = synchronized(lock) { sessionVocabulary[tok.normalizedKey] }
            if (knownFromSession != null) {
                replacements[tok.normalizedKey] = knownFromSession
            } else {
                unseen += tok
            }
        }

        if (unseen.isNotEmpty() && replacements.isEmpty()) {
            val ranked =
                unseen.sortedWith(
                    compareByDescending<ImmersionBrowserWordSelector.Token> { it.text.length }
                        .thenBy { it.normalizedKey }
                )
            val start =
                IncrementalWords.candidateStart(segment.id + ":" + raw.hashCode(), ranked.size)
            for (offset in ranked.indices) {
                val candidate = ranked[(start + offset) % ranked.size]
                val translatedWord =
                    try {
                        translator
                            .translateWordInContext(
                                candidate.text,
                                raw,
                                sourceLanguage,
                                targetLanguage,
                            )
                            .trim()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ""
                    }
                if (
                    translatedWord.isNotBlank() &&
                        ImmersionBrowserWordSelector.normalize(translatedWord, sourceLanguage) !=
                            candidate.normalizedKey
                ) {
                    synchronized(lock) {
                        sessionVocabulary[candidate.normalizedKey] = translatedWord
                    }
                    replacements[candidate.normalizedKey] = translatedWord
                    break
                }
            }
        }

        val (composed, spans) =
            ImmersionBrowserWordSelector.composeShallow(raw, tokens, replacements)
        return BrowserTranslatedSegment(segment.id, raw, composed, spans)
    }
}
