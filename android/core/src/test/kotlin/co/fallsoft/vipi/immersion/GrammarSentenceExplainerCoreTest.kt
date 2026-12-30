package co.fallsoft.vipi.immersion

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies [GrammarSentenceExplainer] against the shared canonical cross-platform golden vectors in
 * `qa/protocol/grammar-sentence-explainer-vectors-v1.json`.
 */
class GrammarSentenceExplainerCoreTest {
    private fun loadVectorFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/grammar-sentence-explainer-vectors-v1.json"),
                File("../qa/protocol/grammar-sentence-explainer-vectors-v1.json"),
                File("qa/protocol/grammar-sentence-explainer-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Could not locate qa/protocol/grammar-sentence-explainer-vectors-v1.json from ${File(".").absolutePath}"
            )
    }

    @Test
    fun passesAllCanonicalGoldenVectors() {
        val root = TestJsonReader(loadVectorFile().readText(Charsets.UTF_8)).parseObject()
        @Suppress("UNCHECKED_CAST") val cases = root["cases"] as List<Map<String, Any?>>
        assertTrue("Expected at least 4 canonical vector cases", cases.size >= 4)

        for (caseObj in cases) {
            val name = caseObj["name"] as String
            val message = buildUniversalMessage(caseObj)
            val explanation = GrammarSentenceExplainer.explain(message)

            assertTrue("[$name] summary must be non-blank", explanation.summary.isNotBlank())
            assertTrue("[$name] paragraph must be non-blank", explanation.paragraph.isNotBlank())
            assertTrue(
                "[$name] summary length ${explanation.summary.length} should stay concise (<= 220): ${explanation.summary}",
                explanation.summary.length <= 220,
            )
            assertTrue(
                "[$name] paragraph length ${explanation.paragraph.length} should stay <= 520: ${explanation.paragraph}",
                explanation.paragraph.length <= 520,
            )

            @Suppress("UNCHECKED_CAST")
            val summaryNeedles = caseObj["summaryMustContainAll"] as List<String>
            for (needle in summaryNeedles) {
                assertTrue(
                    "[$name] summary missing '$needle': ${explanation.summary}",
                    explanation.summary
                        .lowercase(Locale.ROOT)
                        .contains(needle.lowercase(Locale.ROOT)),
                )
            }

            @Suppress("UNCHECKED_CAST")
            val paragraphNeedles = caseObj["paragraphMustContainAll"] as List<String>
            for (needle in paragraphNeedles) {
                assertTrue(
                    "[$name] paragraph missing '$needle': ${explanation.paragraph}",
                    explanation.paragraph
                        .lowercase(Locale.ROOT)
                        .contains(needle.lowercase(Locale.ROOT)),
                )
            }

            @Suppress("UNCHECKED_CAST") val forbidden = caseObj["mustNotContain"] as List<String>
            for (bad in forbidden) {
                assertFalse(
                    "[$name] summary must not contain '$bad': ${explanation.summary}",
                    explanation.summary.contains(bad, ignoreCase = true),
                )
                assertFalse(
                    "[$name] paragraph must not contain '$bad': ${explanation.paragraph}",
                    explanation.paragraph.contains(bad, ignoreCase = true),
                )
            }
        }
    }

    @Test
    fun detectsSpanishCuandoPresentSubjunctiveEvenWithoutMoodTag() {
        assertTrue(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("llegue", "llegar"))
        assertTrue(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("busques", "buscar"))
        assertTrue(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("empiece", "empezar"))
        assertTrue(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("escriba", "escribir"))
        assertTrue(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("salga", "salir"))
        assertFalse(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("llegué", "llegar"))
        assertFalse(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("llamo", "llamar"))
        assertFalse(GrammarSentenceExplainer.isSpanishPresentSubjunctiveForm("llegar", "llegar"))
    }

    @Test
    fun handlesPunctuationOnlyAndEmptyMessagesWithoutRawTags() {
        val emptyMsg =
            UniversalMessage(
                lang = "es",
                isRtl = false,
                input = "   ",
                registerStatus = "standard",
                registerFlags = emptyList(),
                phrases = emptyList(),
                constructions = emptyList(),
                conceptOccurrences = emptyMap(),
                tokens = emptyList(),
            )
        val expl = GrammarSentenceExplainer.explain(emptyMsg)
        assertTrue(expl.summary.isNotBlank())
        assertTrue(expl.paragraph.isNotBlank())
        assertFalse(expl.summary.contains("POS:"))
        assertEquals(expl.summary, expl.paragraph)
    }

    @Suppress("UNCHECKED_CAST")
    private fun buildUniversalMessage(obj: Map<String, Any?>): UniversalMessage {
        val lang = obj["lang"] as String
        val input = obj["input"] as String
        val registerStatus = obj["registerStatus"] as? String ?: "standard"
        val rawTokens = obj["tokens"] as? List<Map<String, Any?>> ?: emptyList()
        var cursor = 0
        val tokens = rawTokens.map { t ->
            val raw = t["raw"] as String
            val start = input.indexOf(raw, cursor).let { if (it >= 0) it else cursor }
            val end = (start + raw.length).coerceAtMost(input.length)
            cursor = end
            val lemma = t["lemma"] as? String ?: raw
            val pos = t["pos"] as? String ?: "word"
            val gloss = t["gloss"] as? String ?: ""
            val feats =
                (t["features"] as? Map<String, Any?>).orEmpty().mapValues { it.value.toString() }
            val entry =
                UniversalEntry(
                    surface = raw,
                    reading = "",
                    shortGloss = gloss,
                    senses = if (gloss.isNotEmpty()) listOf(gloss) else emptyList(),
                    lemma = lemma,
                    pos = pos,
                    subpos = "",
                    morphemes = emptyList(),
                    features = feats,
                    paradigm = emptyMap(),
                    chars = emptyList(),
                    extraNote = "",
                    cards = emptyList(),
                    conceptIds = emptyList(),
                )
            UniversalToken(
                kind = "word",
                raw = raw,
                startUtf16 = start,
                endUtf16 = end,
                resolved = true,
                primary = entry,
            )
        }
        val phrases =
            (obj["phrases"] as? List<Map<String, Any?>>).orEmpty().map { p ->
                UniversalPhrase(
                    phraseId = p["id"] as? String ?: "",
                    displayForm = p["displayForm"] as? String ?: "",
                    meaning = p["meaning"] as? String ?: "",
                    explanation = p["explanation"] as? String ?: "",
                )
            }
        val constructions =
            (obj["constructions"] as? List<Map<String, Any?>>).orEmpty().map { c ->
                ClauseBracket(
                    type = c["type"] as? String ?: "",
                    shortLabel = c["shortLabel"] as? String ?: "",
                    label = c["label"] as? String ?: "",
                    surface = c["surface"] as? String ?: "",
                    explanation = c["explanation"] as? String ?: "",
                    startIdx = (c["startIdx"] as? Number)?.toInt() ?: -1,
                    endIdx = (c["endIdx"] as? Number)?.toInt() ?: -1,
                )
            }
        return UniversalMessage(
            lang = lang,
            isRtl = lang in setOf("ar", "he", "fa", "ur", "ug"),
            input = input,
            registerStatus = registerStatus,
            registerFlags = emptyList(),
            phrases = phrases,
            constructions = constructions,
            conceptOccurrences = emptyMap(),
            tokens = tokens,
        )
    }

    private class TestJsonReader(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            check(next() == '{') { "Expected '{' at $pos" }
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                check(next() == ':') { "Expected ':' at $pos" }
                map[key] = parseValue()
                skipWs()
                when (next()) {
                    ',' -> continue
                    '}' -> return map
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            check(next() == '[') { "Expected '[' at $pos" }
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                when (next()) {
                    ',' -> continue
                    ']' -> return list
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseValue(): Any? {
            skipWs()
            return when (peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expect("true", true)
                'f' -> expect("false", false)
                'n' -> expect("null", null)
                else -> parseNumber()
            }
        }

        private fun parseString(): String {
            check(next() == '"') { "Expected '\"' at $pos" }
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    val esc = src[pos++]
                    sb.append(
                        when (esc) {
                            '"',
                            '\\',
                            '/' -> esc
                            'b' -> '\b'
                            'f' -> '\u000C'
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            'u' -> {
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                hex.toInt(16).toChar()
                            }
                            else -> error("Bad escape \\$esc")
                        }
                    )
                } else {
                    sb.append(c)
                }
            }
            error("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val raw = src.substring(start, pos)
            return if (isFloat) raw.toDouble() else raw.toLong()
        }

        private fun expect(lit: String, value: Any?): Any? {
            check(src.startsWith(lit, pos)) { "Expected $lit at $pos" }
            pos += lit.length
            return value
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = src[pos]

        private fun next(): Char = src[pos++]
    }
}
