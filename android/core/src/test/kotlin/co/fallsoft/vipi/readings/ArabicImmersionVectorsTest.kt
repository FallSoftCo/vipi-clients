package co.fallsoft.vipi.readings

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.immersion.TranslationIntegrityGuard
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies exact byte-for-byte cross-platform parity between Kotlin `:core` ([ArabicReadings] and
 * [TranslationIntegrityGuard]) and the shared canonical fixture
 * `qa/protocol/arabic-immersion-vectors-v1.json` (also asserted by Swift `VipiCoreTests` and
 * `VipiCryptoTests`).
 */
class ArabicImmersionVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) {
            "Failed to parse arabic-immersion-vectors-v1.json at ${file.absolutePath}"
        }
    }

    private val reader: ArabicReadings by lazy {
        requireNotNull(ArabicReadings.fromClasspath()) {
            "arabic-vocalized.tsv.gz must be bundled on :core test classpath"
        }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/arabic-immersion-vectors-v1.json"),
                File("../qa/protocol/arabic-immersion-vectors-v1.json"),
                File("qa/protocol/arabic-immersion-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing canonical arabic-immersion-vectors-v1.json (cwd=${File(".").absolutePath})"
            )
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()?.toInt()) { "Missing int key '$key'" }

    @Test
    fun bundledArabicLexiconLoadsAllEntriesAndMatchesPolicyMetadata() {
        assertEquals(root.str("lexicon_policy"), ArabicReadings.POLICY)
        assertEquals(root.str("lexicon_sha256"), ArabicReadings.DATA_SHA256)
        assertTrue(
            "Expected >= 20,000 MSA entries, got ${reader.entryCount}",
            reader.entryCount >= 20_000,
        )
        assertNotNull(ArabicReadings.fromClasspath())
    }

    @Test
    fun allGate3ArabicAttestationVectorsMatchExactExpectation() {
        val cases = root.arr("gate3_arabic_attestation_vectors")
        assertTrue("Expected at least 30 Gate 3 Arabic vectors", cases.size >= 30)
        for (item in cases) {
            val entry = item as CollabJsonValue.Obj
            val name = entry.str("name")
            val isolated = entry.str("isolated")
            val sentence = entry.str("sentence")
            val expected = entry.bool("expected")
            val actual =
                TranslationIntegrityGuard.isContextuallyAttested(
                    isolatedWordTranslation = isolated,
                    fullSentenceTranslation = sentence,
                    targetLanguage = "ar",
                )
            assertEquals("Gate 3 mismatch for '$name' ($isolated in $sentence)", expected, actual)
        }
    }

    @Test
    fun allArabicReadingVectorsMatchExactLatinPiecesAndZeroArtifacts() {
        val forbidden = root.arr("forbidden_artifacts").map { requireNotNull(it.asStringOrNull()) }
        val cases = root.arr("arabic_reading_vectors")
        assertTrue("Expected at least 15 Arabic reading vectors", cases.size >= 15)
        for (item in cases) {
            val entry = item as CollabJsonValue.Obj
            val name = entry.str("name")
            val input = entry.str("input")
            val expectedReading = entry.str("expected_reading")
            val expectedPieces =
                entry.arr("expected_pieces").map { p ->
                    val po = p as CollabJsonValue.Obj
                    ArabicReadings.Piece(
                        startUTF16 = po.int("start"),
                        endUTF16 = po.int("end"),
                        source = po.str("source"),
                        rendered = po.str("rendered"),
                    )
                }

            val result = reader.resolve(input)
            assertEquals("Reading mismatch for '$name' ($input)", expectedReading, result.reading)
            assertEquals("Pieces mismatch for '$name' ($input)", expectedPieces, result.pieces)
            assertEquals(
                "Pieces source concat must equal input for '$name'",
                input,
                result.pieces.joinToString("") { it.source },
            )
            assertEquals(
                "Pieces rendered concat must equal reading for '$name'",
                result.reading,
                result.pieces.joinToString("") { it.rendered },
            )
            for (artifact in forbidden) {
                assertFalse(
                    "Forbidden ISO-233 artifact '$artifact' in '$name': ${result.reading}",
                    result.reading.contains(artifact),
                )
            }
            for (cp in result.reading.codePoints().toArray()) {
                assertFalse(
                    "Remaining Arabic script U+${cp.toString(16)} in '$name': ${result.reading}",
                    Character.UnicodeScript.of(cp) == Character.UnicodeScript.ARABIC,
                )
            }
        }
    }
}
