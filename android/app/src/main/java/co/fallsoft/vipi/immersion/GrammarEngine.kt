package co.fallsoft.vipi.immersion

import java.io.File

/**
 * Factory opening the appropriate read-only SQLite [GrammarPackEngine] for each of Vipi's 8
 * flagship grammar languages (`ar, es, de, ru, tr, ja, ko, zh`).
 */
internal object GrammarEngine {
    fun open(language: String, dbFile: File): GrammarPackEngine =
        when (val code = canonicalLanguageTag(language)) {
            "ar" -> ArabicGrammarEngine(dbFile)
            "es" -> EsGrammarAnalyzer(dbFile)
            "ja" -> JaGrammarAnalyzer(dbFile)
            "ko" -> KoGrammarAnalyzer(dbFile)
            "zh" -> ZhGrammarAnalyzer(dbFile)
            "de" -> DeGrammarAnalyzer(dbFile)
            "ru" -> RuGrammarAnalyzer(dbFile)
            "tr" -> TrGrammarAnalyzer(dbFile)
            else -> throw IllegalArgumentException("Unsupported grammar pack language: $code")
        }
}
