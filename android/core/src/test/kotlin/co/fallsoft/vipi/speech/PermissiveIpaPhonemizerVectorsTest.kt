package co.fallsoft.vipi.speech

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies exact byte-for-byte parity between Kotlin `:core` `PermissiveIpaPhonemizer` and the
 * shared canonical fixture `qa/protocol/phonemizer-vectors-v1.json` (also asserted by Swift
 * `VipiCoreTests`).
 */
class PermissiveIpaPhonemizerVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) {
            "Failed to parse phonemizer-vectors-v1.json at ${file.absolutePath}"
        }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/phonemizer-vectors-v1.json"),
                File("../qa/protocol/phonemizer-vectors-v1.json"),
                File("qa/protocol/phonemizer-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing canonical phonemizer-vectors-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    @Test
    fun supportedLanguageSetMatchesCanonicalFixture() {
        val expected =
            root.arr("supported_languages").map { requireNotNull(it.asStringOrNull()) }.toSet()
        assertEquals(expected, PermissiveIpaPhonemizer.supportedLanguages)
        for (lang in expected) {
            assertTrue("Expected support for $lang", PermissiveIpaPhonemizer.supports(lang))
            assertTrue(
                "Expected regional BCP-47 support for $lang",
                PermissiveIpaPhonemizer.supports("${lang.uppercase()}_XX"),
            )
        }
        assertFalse(PermissiveIpaPhonemizer.supports("en"))
        assertFalse(PermissiveIpaPhonemizer.supports("zz"))
    }

    @Test
    fun allGoldenPhonemizeVectorsMatchExactIpaSequences() {
        val cases = root.arr("phonemize_vectors")
        assertTrue("Expected at least 40 golden vectors", cases.size >= 40)
        val coveredLanguages = mutableSetOf<String>()
        for (item in cases) {
            val entry = item as CollabJsonValue.Obj
            val id = entry.str("id")
            val language = entry.str("language")
            val input = entry.str("input")
            val expected = entry.arr("expected_clauses").map { requireNotNull(it.asStringOrNull()) }
            val actual = PermissiveIpaPhonemizer.phonemize(input, language)
            assertEquals("Phonemizer mismatch for vector '$id' ($language)", expected, actual)
            val canonical = PermissiveIpaPhonemizer.canonicalLanguage(language)
            if (canonical in PermissiveIpaPhonemizer.supportedLanguages && expected.isNotEmpty()) {
                coveredLanguages.add(canonical)
            }
        }
        assertEquals(
            "Every supported rule_ipa language must be exercised by non-empty golden vectors",
            PermissiveIpaPhonemizer.supportedLanguages,
            coveredLanguages,
        )
    }

    @Test
    fun allPiperEncodingVectorsMatchExactTokenIds() {
        val cases = root.arr("piper_encoding_vectors")
        assertTrue("Expected at least 5 Piper encoding vectors", cases.size >= 5)
        for (item in cases) {
            val entry = item as CollabJsonValue.Obj
            val id = entry.str("id")
            val sentence = entry.str("sentence")
            val useNfc = entry.bool("use_nfc")
            val matchMultiChar = entry.bool("match_multi_char")
            val rawMap = entry.obj("phoneme_id_map")
            val map =
                rawMap.entries.mapValues { (_, v) ->
                    (v as CollabJsonValue.Arr).items.map {
                        requireNotNull(it.asLongOrNull()).toInt()
                    }
                }
            val expected =
                entry.arr("expected_ids").map { requireNotNull(it.asLongOrNull()) }.toLongArray()
            val actual =
                PermissiveIpaPhonemizer.encodePiperIds(
                    sentence = sentence,
                    phonemeIdMap = map,
                    useNfc = useNfc,
                    matchMultiChar = matchMultiChar,
                )
            assertArrayEquals("Piper ID encoding mismatch for vector '$id'", expected, actual)
        }
    }
}
