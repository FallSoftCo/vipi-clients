package co.fallsoft.vipi.readings

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.immersion.MessageSegmentation
import co.fallsoft.vipi.immersion.TranslationIntegrityGuard
import co.fallsoft.vipi.speech.PermissiveIpaNonLatinRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies exact byte-for-byte cross-platform parity between Kotlin `:core` and the shared
 * canonical fixture `qa/protocol/multilang-immersion-vectors-v1.json` (also asserted by Swift
 * `VipiCoreTests` and `VipiCryptoTests`).
 */
class MultilangImmersionVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/multilang-immersion-vectors-v1.json"),
                File("../qa/protocol/multilang-immersion-vectors-v1.json"),
                File("qa/protocol/multilang-immersion-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Missing multilang-immersion-vectors-v1.json (cwd=${File(".").absolutePath})"
                )
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private val readers: Map<String, LexiconReadings> by lazy {
        LexiconReadings.supportedLanguages.associateWith { lang ->
            requireNotNull(LexiconReadings.fromClasspath(lang)) {
                "Missing bundled lexicon on classpath for '$lang'"
            }
        }
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()?.toInt()) { "Missing int key '$key'" }

    @Test
    fun allFourLexiconsLoadAndMatchPinnedProvenanceMetadata() {
        val lexicons = root.obj("lexicons")
        for (lang in LexiconReadings.supportedLanguages) {
            val meta = lexicons.obj(lang)
            val reader = requireNotNull(readers[lang])
            assertTrue(
                "Expected >= ${meta.int("min_entries")} entries for $lang, got ${reader.entryCount}",
                reader.entryCount >= meta.int("min_entries"),
            )
            assertEquals(
                "${meta.str("policy")}:${meta.str("sha256")}",
                LexiconReadings.policyFor(lang),
            )
            assertNotNull(LexiconReadings.fromClasspath(lang))
        }
    }

    @Test
    fun readingVectorsProduceExactReadingsUtf16PiecesAndZeroArtifacts() {
        val forbidden = root.arr("forbidden_artifacts").map { requireNotNull(it.asStringOrNull()) }
        for (item in root.arr("reading_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val name = entry.str("name")
            val lang = entry.str("language")
            val input = entry.str("input")
            val expected = entry.str("expected_reading")
            if (lang == "ug") {
                val res = UyghurReadings.resolve(input)
                assertEquals("Reading mismatch for '$name'", expected, res.reading)
                assertEquals(
                    "Pieces concat mismatch for '$name'",
                    res.reading,
                    res.pieces.joinToString("") { it.rendered },
                )
                assertFalse(
                    "Remaining Arabic in '$name'",
                    UyghurReadings.containsRemainingArabicLetters(res.reading),
                )
            } else {
                val res = requireNotNull(readers[lang]).resolve(input)
                assertEquals("Reading mismatch for '$name'", expected, res.reading)
                assertEquals(
                    "Source concat mismatch for '$name'",
                    input,
                    res.pieces.joinToString("") { it.source },
                )
                assertEquals(
                    "Rendered concat mismatch for '$name'",
                    res.reading.replace(" ", ""),
                    res.pieces.joinToString("") { it.rendered }.replace(" ", ""),
                )
                for (artifact in forbidden) {
                    assertFalse(
                        "Forbidden '$artifact' in '$name': ${res.reading}",
                        res.reading.contains(artifact),
                    )
                }
            }
        }
    }

    @Test
    fun indoAryanKoreanJapaneseAndMacedonianScriptFixesMatchVectors() {
        for (item in root.arr("indo_aryan_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val res = IndoAryanReadings.resolve(entry.str("input"), entry.str("language"))
            assertEquals(entry.str("name"), entry.str("expected_reading"), res.reading)
            assertEquals(entry.str("input"), res.pieces.joinToString("") { it.source })
        }
        for (item in root.arr("korean_jamo_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val res = KoreanReadings.resolve(entry.str("input"))
            assertEquals(entry.str("name"), entry.str("expected_reading"), res.reading)
        }
        for (item in root.arr("japanese_terminal_tsu_vectors")) {
            val entry = item as CollabJsonValue.Obj
            assertEquals(
                entry.str("name"),
                entry.str("expected_reading"),
                KanaRomanizer.romanize(entry.str("input")),
            )
        }
        for (item in root.arr("mk_ipa_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val ipa = PermissiveIpaNonLatinRules.phonemizeMacedonian(entry.str("input"))
            assertTrue(entry.str("name"), ipa.contains('i') && ipa.contains('ɛ'))
        }
    }

    @Test
    fun multiScriptGate3DoubleArticleFunctionWordAndSegmentVectorsMatch() {
        for (item in root.arr("gate3_multilang_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val actual =
                TranslationIntegrityGuard.isContextuallyAttested(
                    isolatedWordTranslation = entry.str("isolated"),
                    fullSentenceTranslation = entry.str("sentence"),
                    targetLanguage = entry.str("lang"),
                )
            assertEquals(
                "Gate 3 mismatch for '${entry.str("name")}'",
                entry.bool("expected"),
                actual,
            )
        }
        for (item in root.arr("double_article_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val actual =
                TranslationIntegrityGuard.stripRedundantLeadingArticle(
                    entry.str("source_prefix"),
                    entry.str("translation"),
                    entry.str("target"),
                )
            assertEquals(entry.str("expected"), actual)
        }
        for (item in root.arr("function_word_vectors")) {
            val entry = item as CollabJsonValue.Obj
            assertEquals(
                entry.str("word"),
                entry.bool("expected"),
                TranslationIntegrityGuard.isLowPriorityFunctionWord(
                    entry.str("word"),
                    entry.str("lang"),
                ),
            )
        }
        for (item in root.arr("segment_classification_vectors")) {
            val entry = item as CollabJsonValue.Obj
            val actual =
                MessageSegmentation.classifySegment(
                    segment = entry.str("text"),
                    source = entry.str("source"),
                    target = entry.str("target"),
                    hypotheses = emptyList(),
                )
            assertEquals(entry.str("name"), entry.str("expected"), actual.language)
        }
    }
}
