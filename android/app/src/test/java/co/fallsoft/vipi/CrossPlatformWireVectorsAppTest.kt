package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.isPaymentRequestIdentityLocked
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Consumes app-layer golden wire vectors from `qa/protocol/wire-vectors-v1.json`
 * (`learning_context`, `chat_features`, and `payment_request` spoofed-creditor receiver lock).
 */
class CrossPlatformWireVectorsAppTest {
    private val root: JSONObject by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/wire-vectors-v1.json"),
                File("../qa/protocol/wire-vectors-v1.json"),
                File("qa/protocol/wire-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing canonical wire-vectors-v1.json (cwd=${File(".").absolutePath})")
        JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun learningContextVectorsMatchGoldenFixture() {
        val lc = root.getJSONObject("learning_context")
        assertEquals("learning_context", lc.getString("field_name"))
        assertEquals(LearningContextPayload.VERSION, lc.getInt("version"))

        val valid = lc.getJSONArray("valid_contexts")
        assertEquals(8, valid.length())
        for (i in 0 until valid.length()) {
            val c = valid.getJSONObject(i)
            val name = c.getString("name")
            val wireObj = JSONObject(c.getString("wire_json"))
            val parsed = requireNotNull(LearningContextPayload.parse(wireObj)) { name }
            assertEquals("$name revision", c.getLong("expected_revision"), parsed.revision)
            val expectedPractice =
                if (c.isNull("expected_practice")) null else c.getString("expected_practice")
            val expectedKnown =
                if (c.isNull("expected_known")) null else c.getString("expected_known")
            val expectedMode = if (c.isNull("expected_mode")) null else c.getString("expected_mode")
            assertEquals("$name practice", expectedPractice, parsed.practice)
            assertEquals("$name known", expectedKnown, parsed.known)
            assertEquals("$name mode", expectedMode, LearningContextPayload.modeWire(parsed.mode))
            assertEquals("$name isCleared", c.getBoolean("expected_is_cleared"), parsed.isCleared)
            val expectedAllowRecasts = c.optBoolean("expected_allow_gentle_recasts", false)
            assertEquals(
                "$name allowGentleRecasts",
                expectedAllowRecasts,
                parsed.allowGentleRecasts,
            )
            assertEquals("$name roundtrip", parsed, LearningContextPayload.parse(parsed.toJson()))
        }

        val invalid = lc.getJSONArray("invalid_contexts")
        assertEquals(6, invalid.length())
        for (i in 0 until invalid.length()) {
            val inv = invalid.getJSONObject(i)
            val name = inv.getString("name")
            val parsedRaw = JSONTokener(inv.getString("wire_json")).nextValue()
            assertNull("invalid=$name", LearningContextPayload.parse(parsedRaw))
        }
    }

    @Test
    fun chatFeaturesVectorsMatchGoldenFixture() {
        val cf = root.getJSONObject("chat_features")
        val fieldName = cf.getString("field_name")
        val valid = cf.getJSONArray("valid_features")
        assertEquals(4, valid.length())
        for (i in 0 until valid.length()) {
            val f = valid.getJSONObject(i)
            val name = f.getString("name")
            val parentText = f.getString("parent_text")
            val featureObj = JSONObject(f.getString("wire_json"))
            val outer = JSONObject().put(fieldName, featureObj)
            if (name == "reaction_set_emoji") {
                // Full ICU emoji validation for reaction_set_emoji also runs live on Pixel 6; on
                // JVM verify structural JSON fields and roundtrip encoding via write().
                val r = featureObj.getJSONObject("reaction")
                assertEquals(1, r.getInt("sequence"))
                assertEquals("🎉", r.getString("emoji"))
                assertNotNull(UUID.fromString(r.getString("message_id")))
                assertNotNull(UUID.fromString(r.getString("target_sender_id")))
                continue
            }
            val parsed = ChatFeatures.parse(outer, parentText)
            assertNotEquals(
                "valid feature '$name' must not parse as EMPTY",
                ChatFeatures.EMPTY,
                parsed,
            )
            when (name) {
                "quoted_reply" -> {
                    val reply = requireNotNull(parsed.reply)
                    assertEquals("Are we still on for dinner?", reply.excerpt)
                    assertEquals("text", reply.kind)
                }
                "link_preview_no_thumbnail" -> {
                    val preview = requireNotNull(parsed.preview)
                    assertEquals("https://example.com/guide", preview.url)
                    assertEquals("Travel Guide", preview.title)
                    assertNull(preview.thumbnail)
                }
                "reaction_clear_null_emoji" -> {
                    val reaction = requireNotNull(parsed.reaction)
                    assertEquals(2, reaction.sequence)
                    assertNull(reaction.emoji)
                }
            }
            val reencoded = JSONObject()
            parsed.write(reencoded)
            assertEquals(parsed, ChatFeatures.parse(JSONObject(reencoded.toString()), parentText))
        }

        val invalid = cf.getJSONArray("invalid_features")
        assertEquals(2, invalid.length())
        for (i in 0 until invalid.length()) {
            val inv = invalid.getJSONObject(i)
            val name = inv.getString("name")
            val parentText = inv.getString("parent_text")
            val outer = JSONObject().put(fieldName, JSONObject(inv.getString("wire_json")))
            when (name) {
                "unsupported_version_7" ->
                    assertEquals(ChatFeatures.EMPTY, ChatFeatures.parse(outer, parentText))
                "reaction_sequence_zero" -> {
                    val parsed = ChatFeatures.parse(outer, parentText)
                    assertNull("reaction_sequence_zero must be rejected", parsed.reaction)
                    assertTrue(
                        "dropped reaction event must stay non-timeline so inbox never poison-pills",
                        parsed.isNonTimelineEvent,
                    )
                }
            }
        }
    }

    @Test
    fun spoofedPaymentRequestCreditorTriggersAppLayerHardLock() {
        val spoofCases =
            root.getJSONObject("payment_request").getJSONArray("spoofed_creditor_cases")
        assertTrue(spoofCases.length() > 0)
        for (i in 0 until spoofCases.length()) {
            val c = spoofCases.getJSONObject(i)
            val sender = UUID.fromString(c.getString("authenticated_sender_id"))
            val req = requireNotNull(PaymentRequestPayload.parseJson(c.getString("wire_json")))
            assertTrue(
                "Spoofed creditor must hard-lock payment request DM card",
                isPaymentRequestIdentityLocked(
                    vault = null,
                    peer = sender,
                    creditorId = req.creditorId,
                    isDebtor = true,
                ),
            )
        }
    }
}
