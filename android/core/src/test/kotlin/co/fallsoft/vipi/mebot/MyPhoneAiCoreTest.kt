package co.fallsoft.vipi.mebot

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Kotlin `:core` parity against the shared canonical fixture
 * `qa/protocol/my-phone-ai-vectors-v1.json`.
 */
class MyPhoneAiCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse my-phone-ai-vectors-v1.json" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/my-phone-ai-vectors-v1.json"),
                File("../qa/protocol/my-phone-ai-vectors-v1.json"),
                File("qa/protocol/my-phone-ai-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing qa/protocol/my-phone-ai-vectors-v1.json (cwd=${File(".").absolutePath})"
            )
    }

    private fun parseMessage(obj: CollabJsonValue.Obj): MyPhoneAiMessage =
        MyPhoneAiMessage(
            id = obj.entries.getValue("id").asStringOrNull()!!,
            role = MyPhoneAiRole.fromWire(obj.entries.getValue("role").asStringOrNull())!!,
            text = obj.entries.getValue("text").asStringOrNull()!!,
            timestampMs = obj.entries.getValue("timestampMs").asLongOrNull()!!,
        )

    @Test
    fun defaultsMatchSharedVectors() {
        val defaults = root.entries.getValue("defaults") as CollabJsonValue.Obj
        assertEquals(
            defaults.entries.getValue("displayName").asStringOrNull(),
            MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
        )
        assertEquals(
            defaults.entries.getValue("maxContextTurns").asLongOrNull()?.toInt(),
            MyPhoneAiPromptPolicy.MAX_CONTEXT_TURNS,
        )
        assertEquals(
            defaults.entries.getValue("maxContextChars").asLongOrNull()?.toInt(),
            MyPhoneAiPromptPolicy.MAX_CONTEXT_CHARS,
        )
        assertEquals(
            defaults.entries.getValue("maxOutputTokens").asLongOrNull()?.toInt(),
            MyPhoneAiPromptPolicy.MAX_OUTPUT_TOKENS,
        )
        assertEquals(
            defaults.entries.getValue("maxPersistedMessages").asLongOrNull()?.toInt(),
            MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES,
        )
        assertEquals(
            defaults.entries.getValue("schemaVersion").asLongOrNull()?.toInt(),
            MyPhoneAiPromptPolicy.SCHEMA_VERSION,
        )
    }

    @Test
    fun availabilityMatrixMatchesSharedVectors() {
        val cases = root.entries.getValue("availabilityCases") as CollabJsonValue.Arr
        for (item in cases.items) {
            val obj = item as CollabJsonValue.Obj
            val wire = obj.entries.getValue("wire").asStringOrNull()!!
            val status = MyPhoneAiAvailability.fromWire(wire)
            assertEquals(wire, status.wireValue)
            assertEquals(
                "showsInInbox mismatch for $wire",
                obj.entries.getValue("showsInInbox").asBoolOrNull(),
                status.showsInInbox,
            )
            assertEquals(
                "canSendMessage mismatch for $wire",
                obj.entries.getValue("canSendMessage").asBoolOrNull(),
                status.canSendMessage,
            )
            assertEquals(
                "canStartDownload mismatch for $wire",
                obj.entries.getValue("canStartDownload").asBoolOrNull(),
                status.canStartDownload,
            )
        }
        assertEquals(MyPhoneAiAvailability.UNAVAILABLE, MyPhoneAiAvailability.fromWire("unknown"))
    }

    @Test
    fun contextSelectionMatchesSharedVectors() {
        val cases = root.entries.getValue("contextSelectionCases") as CollabJsonValue.Arr
        for (item in cases.items) {
            val obj = item as CollabJsonValue.Obj
            val name = obj.entries.getValue("name").asStringOrNull()!!
            val maxTurns = obj.entries.getValue("maxTurns").asLongOrNull()!!.toInt()
            val maxChars = obj.entries.getValue("maxChars").asLongOrNull()!!.toInt()
            val history =
                (obj.entries.getValue("history") as CollabJsonValue.Arr).items.map {
                    parseMessage(it as CollabJsonValue.Obj)
                }
            val expectedIds =
                (obj.entries.getValue("expectedIds") as CollabJsonValue.Arr).items.map {
                    it.asStringOrNull()!!
                }
            val actualIds =
                MyPhoneAiPromptPolicy.selectContextTurns(history, maxTurns, maxChars).map { it.id }
            assertEquals(name, expectedIds, actualIds)
        }
    }

    @Test
    fun trimRetryMatchesSharedVectors() {
        val cases = root.entries.getValue("trimRetryCases") as CollabJsonValue.Arr
        for (item in cases.items) {
            val obj = item as CollabJsonValue.Obj
            val name = obj.entries.getValue("name").asStringOrNull()!!
            val dropCount = obj.entries.getValue("dropCount").asLongOrNull()!!.toInt()
            val input =
                (obj.entries.getValue("inputIds") as CollabJsonValue.Arr).items.mapIndexed { idx, v
                    ->
                    MyPhoneAiMessage(
                        id = v.asStringOrNull()!!,
                        role = if (idx % 2 == 0) MyPhoneAiRole.USER else MyPhoneAiRole.ASSISTANT,
                        text = "msg-$idx",
                        timestampMs = idx.toLong(),
                    )
                }
            val expectedIds =
                (obj.entries.getValue("expectedIds") as CollabJsonValue.Arr).items.map {
                    it.asStringOrNull()!!
                }
            val actualIds = MyPhoneAiPromptPolicy.trimOldestTurns(input, dropCount).map { it.id }
            assertEquals(name, expectedIds, actualIds)
        }
    }

    @Test
    fun transcriptFormattingMatchesSharedVectors() {
        val cases = root.entries.getValue("transcriptCases") as CollabJsonValue.Arr
        for (item in cases.items) {
            val obj = item as CollabJsonValue.Obj
            val name = obj.entries.getValue("name").asStringOrNull()!!
            val prior =
                (obj.entries.getValue("priorTurns") as CollabJsonValue.Arr).items.map {
                    parseMessage(it as CollabJsonValue.Obj)
                }
            val latest = obj.entries.getValue("latestUserText").asStringOrNull()!!
            val expected = obj.entries.getValue("expected").asStringOrNull()!!
            assertEquals(
                name,
                expected,
                MyPhoneAiPromptPolicy.formatConversationTranscript(prior, latest),
            )
        }
    }

    @Test
    fun searchMatchingAndSystemInstructionsMatchSharedVectors() {
        val searchCases = root.entries.getValue("searchCases") as CollabJsonValue.Arr
        for (item in searchCases.items) {
            val obj = item as CollabJsonValue.Obj
            val query = obj.entries.getValue("query").asStringOrNull()!!
            val msgs =
                (obj.entries.getValue("messages") as CollabJsonValue.Arr).items.mapIndexed { idx, v
                    ->
                    MyPhoneAiMessage(
                        "m$idx",
                        MyPhoneAiRole.ASSISTANT,
                        v.asStringOrNull()!!,
                        idx.toLong(),
                    )
                }
            assertEquals(
                "search mismatch for '$query'",
                obj.entries.getValue("expected").asBoolOrNull(),
                MyPhoneAiPromptPolicy.matchesSearchQuery(query, msgs),
            )
        }
        val sysCases = root.entries.getValue("systemInstructionCases") as CollabJsonValue.Arr
        for (item in sysCases.items) {
            val obj = item as CollabJsonValue.Obj
            val instructions =
                MyPhoneAiPromptPolicy.buildSystemInstructions(
                    knownLanguage = obj.entries.getValue("knownLanguage").asStringOrNull()!!,
                    targetLanguage = obj.entries.getValue("targetLanguage").asStringOrNull()!!,
                    immersionEnabled = obj.entries.getValue("immersionEnabled").asBoolOrNull()!!,
                )
            val mustContain =
                (obj.entries.getValue("mustContain") as CollabJsonValue.Arr).items.map {
                    it.asStringOrNull()!!
                }
            for (token in mustContain) {
                assertTrue("Expected '$token' in '$instructions'", instructions.contains(token))
            }
        }
    }

    @Test
    fun codecRoundTripAndRejectionCases() {
        val recordObj = root.entries.getValue("codecRoundTripRecord") as CollabJsonValue.Obj
        val expectedMessages =
            (recordObj.entries.getValue("messages") as CollabJsonValue.Arr).items.map {
                parseMessage(it as CollabJsonValue.Obj)
            }
        val record =
            MyPhoneAiThreadRecord(
                version = recordObj.entries.getValue("version").asLongOrNull()!!.toInt(),
                messages = expectedMessages,
                practiceLanguageOverride =
                    recordObj.entries.getValue("practiceLanguageOverride").asStringOrNull(),
            )
        val encoded = MyPhoneAiCodec.encode(record)
        val decoded = MyPhoneAiCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(record, decoded)

        assertNull(MyPhoneAiCodec.decode("{invalid json"))
        assertNull(MyPhoneAiCodec.decode("""{"version":99,"messages":[]}"""))
        assertNull(
            MyPhoneAiCodec.decode(
                """{"version":1,"messages":[{"id":"","role":"user","text":"hi","timestampMs":1}]}"""
            )
        )
        assertNull(
            MyPhoneAiCodec.decode(
                """{"version":1,"messages":[{"id":"1","role":"robot","text":"hi","timestampMs":1}]}"""
            )
        )
    }

    @Test
    fun codecCapsPersistedMessageCount() {
        val many =
            (1..260).map { i ->
                MyPhoneAiMessage(
                    "m$i",
                    if (i % 2 == 0) MyPhoneAiRole.ASSISTANT else MyPhoneAiRole.USER,
                    "t$i",
                    i.toLong(),
                )
            }
        val decoded =
            MyPhoneAiCodec.decode(MyPhoneAiCodec.encode(MyPhoneAiThreadRecord(messages = many)))!!
        assertEquals(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES, decoded.messages.size)
        assertEquals("m61", decoded.messages.first().id)
        assertEquals("m260", decoded.messages.last().id)
    }

    @Test
    fun platformCharactersMatchSharedVectors() {
        val chars = root.entries.getValue("platformCharacters") as CollabJsonValue.Obj
        for (platform in MyPhoneAiPlatform.entries) {
            val expectedObj = chars.entries.getValue(platform.wireValue) as CollabJsonValue.Obj
            val expectedSpecies = expectedObj.entries.getValue("speciesId").asStringOrNull()!!
            val expectedParts =
                (expectedObj.entries.getValue("parts") as CollabJsonValue.Obj).entries.mapValues {
                    it.value.asStringOrNull()!!
                }
            val actual = MyPhoneAiCharacterProfile.forPlatform(platform)
            assertEquals(
                "speciesId mismatch for ${platform.wireValue}",
                expectedSpecies,
                actual.speciesId,
            )
            assertEquals("parts mismatch for ${platform.wireValue}", expectedParts, actual.parts)
            assertTrue(
                "Expected non-empty parts for ${platform.wireValue}",
                actual.parts.isNotEmpty(),
            )
            assertTrue(
                "Expected non-blank part values for ${platform.wireValue}",
                actual.parts.values.all { it.isNotBlank() },
            )
        }
        assertNotEquals(
            MyPhoneAiCharacterProfile.android.speciesId,
            MyPhoneAiCharacterProfile.ios.speciesId,
        )
        assertEquals(MyPhoneAiCharacterProfile.android, MyPhoneAiCharacterProfile.current())
    }

    @Test
    fun platformCharactersCompileCleanlyAgainstCorePackV3() {
        val catalog = MirrorV3CatalogCodec.CORE_PACK_V3
        for (platform in MyPhoneAiPlatform.entries) {
            val spec = MyPhoneAiCharacterProfile.forPlatform(platform)
            assertTrue(
                "Species ${spec.speciesId} missing from core-pack-v3",
                spec.speciesId in catalog.species,
            )
            for ((slot, partId) in spec.parts) {
                val part = catalog.parts[partId]
                assertNotNull(
                    "Part '$partId' for slot '$slot' missing from core-pack-v3",
                    part,
                )
                assertEquals(
                    "Slot mismatch for part '$partId' on ${platform.wireValue}",
                    slot,
                    part!!.slot,
                )
            }
            val identity = spec.toMirrorIdentity()
            assertEquals(spec.speciesId, identity.speciesId)
            assertEquals(spec.parts, identity.parts)
            for (framing in listOf(MirrorFraming.PORTRAIT, MirrorFraming.FULL_BODY)) {
                val scene =
                    MirrorLayerGraph.compileScene(
                        identity = identity,
                        catalog = catalog,
                        framing = framing,
                    )
                assertTrue(
                    "compileScene failed for ${platform.wireValue}/$framing: ${scene.errorReason}",
                    scene.valid,
                )
                assertNull(scene.errorReason)
                assertTrue(
                    "Unexpected degradedSlots for ${platform.wireValue}/$framing: ${scene.degradedSlots}",
                    scene.degradedSlots.isEmpty(),
                )
                assertTrue(
                    "Unexpected usedFallbackSlots for ${platform.wireValue}/$framing: ${scene.usedFallbackSlots}",
                    scene.usedFallbackSlots.isEmpty(),
                )
                assertEquals(false, scene.usedAngleFallback)
            }
        }
    }
}
