package co.fallsoft.vipi.immersion

import java.io.File
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.withLock

/**
 * Concurrency-guarded wrapper around a [GrammarPackEngine] ensuring active `explain()` and
 * `inspectLemma()` SQLite queries hold a read lock while `close()` / `remove()` / `deleteAll()`
 * acquires the write lock, preventing close-after-use `IllegalStateException` races.
 */
internal class GuardedGrammarPackEngine(private val delegate: GrammarPackEngine) :
    GrammarPackEngine {
    private val rwLock = ReentrantReadWriteLock()
    private var closed = false

    override val lang: String = delegate.lang
    override val isRtl: Boolean = delegate.isRtl
    override val attribution: String = delegate.attribution
    override val concepts: Map<String, ConceptNode> = delegate.concepts
    override val crossLang: Map<String, List<CrossLangRow>> = delegate.crossLang

    val isClosed: Boolean
        get() = rwLock.readLock().withLock { closed }

    override fun explain(text: String): UniversalMessage =
        rwLock.readLock().withLock {
            if (closed) {
                return UniversalMessage(
                    lang = lang,
                    isRtl = isRtl,
                    input = text,
                    registerStatus = "closed",
                    registerFlags = emptyList(),
                    phrases = emptyList(),
                    constructions = emptyList(),
                    conceptOccurrences = emptyMap(),
                    tokens = emptyList(),
                )
            }
            delegate.explain(text)
        }

    override fun inspectLemma(lemma: String): UniversalToken? =
        rwLock.readLock().withLock {
            if (closed) return null
            delegate.inspectLemma(lemma)
        }

    override fun close() {
        rwLock.writeLock().withLock {
            if (closed) return
            closed = true
            delegate.close()
        }
    }
}

/**
 * Factory opening the appropriate read-only SQLite [GrammarPackEngine] for each of Vipi's 16
 * flagship grammar languages (`ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh`),
 * wrapped in [GuardedGrammarPackEngine].
 */
internal object GrammarEngine {
    fun open(language: String, dbFile: File): GrammarPackEngine {
        val raw =
            when (val code = canonicalLanguageTag(language)) {
                "ar" -> ArabicGrammarEngine(dbFile)
                "en" -> EnGrammarAnalyzer(dbFile)
                "es" -> EsGrammarAnalyzer(dbFile)
                "fr" -> FrGrammarAnalyzer(dbFile)
                "pt" -> PtGrammarAnalyzer(dbFile)
                "it" -> ItGrammarAnalyzer(dbFile)
                "ja" -> JaGrammarAnalyzer(dbFile)
                "ko" -> KoGrammarAnalyzer(dbFile)
                "zh" -> ZhGrammarAnalyzer(dbFile)
                "de" -> DeGrammarAnalyzer(dbFile)
                "ru" -> RuGrammarAnalyzer(dbFile)
                "tr" -> TrGrammarAnalyzer(dbFile)
                "he" -> HeGrammarAnalyzer(dbFile)
                "fa" -> FaGrammarAnalyzer(dbFile)
                "hi" -> HiGrammarAnalyzer(dbFile)
                "ur" -> UrGrammarAnalyzer(dbFile)
                else -> throw IllegalArgumentException("Unsupported grammar pack language: $code")
            }
        return GuardedGrammarPackEngine(raw)
    }
}
