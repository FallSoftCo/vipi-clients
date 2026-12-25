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
 * Factory opening the appropriate read-only SQLite [GrammarPackEngine] for each of Vipi's 65
 * flagship grammar languages (`ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh, nl,
 * pl, uk, sv, el, cs, ro, ca, da, nb, sk, hr, sr, bg, sl, is, sq, fi, hu, et, lt, lv, sw, id, ms,
 * vi, tl, af, az, eu, be, bs, mk, gl, ga, cy, th, bn, ta, te, mr, gu, kn, ml, ka, ug, eo, ht, mt`),
 * wrapped in [GuardedGrammarPackEngine].
 */
internal object GrammarEngine {
    private val FACTORIES: Map<String, (File) -> GrammarPackEngine> =
        mapOf(
            "ar" to ::ArabicGrammarEngine,
            "en" to ::EnGrammarAnalyzer,
            "es" to ::EsGrammarAnalyzer,
            "fr" to ::FrGrammarAnalyzer,
            "pt" to ::PtGrammarAnalyzer,
            "it" to ::ItGrammarAnalyzer,
            "ja" to ::JaGrammarAnalyzer,
            "ko" to ::KoGrammarAnalyzer,
            "zh" to ::ZhGrammarAnalyzer,
            "de" to ::DeGrammarAnalyzer,
            "ru" to ::RuGrammarAnalyzer,
            "tr" to ::TrGrammarAnalyzer,
            "he" to ::HeGrammarAnalyzer,
            "fa" to ::FaGrammarAnalyzer,
            "hi" to ::HiGrammarAnalyzer,
            "ur" to ::UrGrammarAnalyzer,
            "nl" to ::NlGrammarAnalyzer,
            "pl" to ::PlGrammarAnalyzer,
            "uk" to ::UkGrammarAnalyzer,
            "sv" to ::SvGrammarAnalyzer,
            "el" to ::ElGrammarAnalyzer,
            "cs" to ::CsGrammarAnalyzer,
            "ro" to ::RoGrammarAnalyzer,
            "ca" to ::CaGrammarAnalyzer,
            "da" to ::DaGrammarAnalyzer,
            "nb" to ::NbGrammarAnalyzer,
            "sk" to ::SkGrammarAnalyzer,
            "hr" to ::HrGrammarAnalyzer,
            "sr" to ::SrGrammarAnalyzer,
            "bg" to ::BgGrammarAnalyzer,
            "sl" to ::SlGrammarAnalyzer,
            "is" to ::IsGrammarAnalyzer,
            "sq" to ::SqGrammarAnalyzer,
            "fi" to ::FiGrammarAnalyzer,
            "hu" to ::HuGrammarAnalyzer,
            "et" to ::EtGrammarAnalyzer,
            "lt" to ::LtGrammarAnalyzer,
            "lv" to ::LvGrammarAnalyzer,
            "sw" to ::SwGrammarAnalyzer,
            "id" to ::IdGrammarAnalyzer,
            "ms" to ::MsGrammarAnalyzer,
            "vi" to ::ViGrammarAnalyzer,
            "tl" to ::TlGrammarAnalyzer,
            "af" to ::AfGrammarAnalyzer,
            "az" to ::AzGrammarAnalyzer,
            "eu" to ::EuGrammarAnalyzer,
            "be" to ::BeGrammarAnalyzer,
            "bs" to ::BsGrammarAnalyzer,
            "mk" to ::MkGrammarAnalyzer,
            "gl" to ::GlGrammarAnalyzer,
            "ga" to ::GaGrammarAnalyzer,
            "cy" to ::CyGrammarAnalyzer,
            "th" to ::ThGrammarAnalyzer,
            "bn" to ::BnGrammarAnalyzer,
            "ta" to ::TaGrammarAnalyzer,
            "te" to ::TeGrammarAnalyzer,
            "mr" to ::MrGrammarAnalyzer,
            "gu" to ::GuGrammarAnalyzer,
            "kn" to ::KnGrammarAnalyzer,
            "ml" to ::MlGrammarAnalyzer,
            "ka" to ::KaGrammarAnalyzer,
            "ug" to ::UgGrammarAnalyzer,
            "eo" to ::EoGrammarAnalyzer,
            "ht" to ::HtGrammarAnalyzer,
            "mt" to ::MtGrammarAnalyzer,
        )

    fun open(language: String, dbFile: File): GrammarPackEngine {
        val code = GrammarCatalog.canonicalGrammarLanguage(language)
        val factory =
            FACTORIES[code]
                ?: throw IllegalArgumentException("Unsupported grammar pack language: $code")
        return GuardedGrammarPackEngine(factory(dbFile))
    }
}
