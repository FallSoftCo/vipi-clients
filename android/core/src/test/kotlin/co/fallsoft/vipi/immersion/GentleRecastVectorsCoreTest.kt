package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GentleRecastVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/gentle-recast-v1.json"),
                File("../qa/protocol/gentle-recast-v1.json"),
                File("qa/protocol/gentle-recast-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing canonical gentle-recast-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing int '$key'" }.toInt()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool '$key'" }

    @Test
    fun gateAndWireVectorsMatchCanonicalGoldenSpec() {
        assertEquals(1, root.int("schema_version"))
        assertFalse(GentleRecastCore.CONSUMES_IMMERSION_QUOTA)

        for (raw in root.arr("gate_cases")) {
            val tc = raw as CollabJsonValue.Obj
            val id = tc.str("id")
            val actual =
                GentleRecastCore.canOfferGentleRecast(
                    isPeerTrustedLive = tc.bool("is_peer_trusted_live"),
                    peerBlocked = tc.bool("peer_blocked"),
                    peerIdentityChanged = tc.bool("peer_identity_changed"),
                    isMessageRequest = tc.bool("is_message_request"),
                    peerAllowGentleRecasts = tc.bool("peer_allow_gentle_recasts"),
                    targetMessageOutgoing = tc.bool("target_message_outgoing"),
                    originalText = tc.str("original_text"),
                    suggestedText = tc.str("suggested_text"),
                )
            assertEquals("Gate mismatch on $id", tc.bool("expected_allowed"), actual)
        }

        for (raw in root.arr("wire_cases")) {
            val wc = raw as CollabJsonValue.Obj
            val id = wc.str("id")
            val obj = requireNotNull(CollabJsonValue.parse(wc.str("json")) as? CollabJsonValue.Obj)
            val parsed =
                GentleRecastCore.Payload.create(
                    version = obj.entries["version"]?.asLongOrNull()?.toInt() ?: -1,
                    targetMessageId = obj.optStr("target_message_id") ?: "",
                    suggestedText = obj.optStr("suggested_text") ?: "",
                    note = obj.optStr("note"),
                    language = obj.optStr("language"),
                )
            if (wc.bool("expected_valid")) {
                assertNotNull("Expected valid payload for $id", parsed)
                assertEquals(wc.str("expected_target_id"), parsed!!.targetMessageId)
                assertEquals(wc.str("expected_suggested"), parsed.suggestedText)
                assertEquals(wc.optStr("expected_note"), parsed.note)
                assertEquals(wc.optStr("expected_language"), parsed.language)
            } else {
                assertNull("Expected rejection for $id", parsed)
            }
        }
    }

    @Test
    fun diffVectorsMatchCanonicalGoldenSpec() {
        for (raw in root.arr("diff_cases")) {
            val dc = raw as CollabJsonValue.Obj
            val id = dc.str("id")
            val actual =
                GentleRecastCore.computeDiffSpans(
                    original = dc.str("original"),
                    suggested = dc.str("suggested"),
                )
            val expected = dc.arr("expected_spans")
            assertEquals("Span count mismatch on $id", expected.size, actual.size)
            for (k in expected.indices) {
                val exp = expected[k] as CollabJsonValue.Obj
                assertEquals("Kind mismatch on $id[$k]", exp.str("kind"), actual[k].kind.wire)
                assertEquals("Text mismatch on $id[$k]", exp.str("text"), actual[k].text)
            }
        }
    }
}
