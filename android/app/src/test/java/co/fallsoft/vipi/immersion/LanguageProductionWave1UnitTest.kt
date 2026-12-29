package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.chat.LiveComposerLensController
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.mebot.insertMeReflectionWord
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.readings.FullMessageReading
import java.util.UUID
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageProductionWave1UnitTest {
    private class InMemoryVault(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val map = linkedMapOf<Pair<String, String>, ByteArray>()
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            inTx = true
            return try {
                block()
            } finally {
                inTx = false
            }
        }

        override fun get(kind: String, id: String): ByteArray? = map[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            map[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            map.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            map.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> =
            ids(kind)
                .filter { it.startsWith(prefix) && (before == null || it < before) }
                .sortedDescending()
                .take(limit)
    }

    private class ReverseOnlyTranslator(private val ready: Set<Pair<String, String>>) :
        LanguageTranslation {
        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
            Unit

        override suspend fun isReady(source: String, target: String): Boolean =
            source == target || (source to target) in ready

        override suspend fun translate(text: String, source: String, target: String): String =
            "$target:$text"

        override suspend fun translateWordInContext(
            word: String,
            sentence: String,
            source: String,
            target: String,
        ): String = "$target:$word"

        override fun close() = Unit
    }

    @Test
    fun encounteredVocabStore_graduatesPassiveToActiveAndPreservesLegacyRows() {
        val vault = InMemoryVault()
        // Record 5 distinct passive encounters for "café" and 2 for "agua".
        for (i in 1..5) {
            vault.transaction {
                EncounteredVocabStore.recordEncountersInTransaction(
                    vault = vault,
                    sourceId = "msg:$i",
                    entries = listOf("es" to "café"),
                    nowMs = 1_000_000L + i * 1_000L,
                )
            }
        }
        for (i in 1..2) {
            vault.transaction {
                EncounteredVocabStore.recordEncountersInTransaction(
                    vault = vault,
                    sourceId = "msg:agua:$i",
                    entries = listOf("es" to "agua"),
                    nowMs = 1_000_000L + i * 1_000L,
                )
            }
        }

        val readyBefore = EncounteredVocabStore.readReadyToProduce(vault, "es")
        assertEquals(listOf("café"), readyBefore.map { it.lemma })
        assertEquals(
            VocabProductionStage.READY_TO_PRODUCE,
            SpacedExposureScorer.productionStage(
                readyBefore.first().encounter.count,
                readyBefore.first().encounter.producedCount,
            ),
        )

        // Active learner production graduates "café" and deduplicates identical sourceId.
        assertTrue(
            EncounteredVocabStore.recordProducedText(
                vault = vault,
                sourceId = "msg:out:1",
                targetLanguage = "es",
                text = "Quiero un café ahora",
                nowMs = 2_000_000L,
            )
        )
        assertFalse(
            EncounteredVocabStore.recordProducedText(
                vault = vault,
                sourceId = "msg:out:1",
                targetLanguage = "es",
                text = "Quiero un café ahora",
                nowMs = 2_001_000L,
            )
        )

        val afterFirstProd =
            EncounteredVocabStore.readEncounters(vault, "es", listOf("café"))["café"]
        assertNotNull(afterFirstProd)
        assertEquals(5, afterFirstProd!!.count)
        assertEquals(1, afterFirstProd.producedCount)
        assertEquals(2_000_000L, afterFirstProd.lastProducedAtMs)
        assertEquals(
            VocabProductionStage.PRACTICING_PRODUCTION,
            SpacedExposureScorer.productionStage(
                afterFirstProd.count,
                afterFirstProd.producedCount,
            ),
        )
        assertTrue(EncounteredVocabStore.readReadyToProduce(vault, "es").isEmpty())

        // Subsequent passive encounter MUST NOT clobber producedCount or lastProducedAtMs.
        vault.transaction {
            EncounteredVocabStore.recordEncountersInTransaction(
                vault = vault,
                sourceId = "msg:6",
                entries = listOf("es" to "café"),
                nowMs = 2_500_000L,
            )
        }
        val afterPassive =
            EncounteredVocabStore.readEncounters(vault, "es", listOf("café"))["café"]!!
        assertEquals(6, afterPassive.count)
        assertEquals(1, afterPassive.producedCount)
        assertEquals(2_000_000L, afterPassive.lastProducedAtMs)

        // Two more distinct active productions graduate to FLUENT_ACTIVE.
        EncounteredVocabStore.recordProducedText(vault, "voice:2", "es", "café", 3_000_000L)
        EncounteredVocabStore.recordProducedText(vault, "shadow:3", "es", "café", 3_500_000L)
        val fluent = EncounteredVocabStore.readEncounters(vault, "es", listOf("café"))["café"]!!
        assertEquals(3, fluent.producedCount)
        assertEquals(
            VocabProductionStage.ACTIVE_MASTERED,
            SpacedExposureScorer.productionStage(fluent.count, fluent.producedCount),
        )

        // Wipe clears all encountered-vocab rows cleanly.
        EncounteredVocabStore.wipeAll(vault)
        assertTrue(
            vault.transaction { vault.ids(EncounteredVocabStore.KIND_ENCOUNTERED_VOCAB) }.isEmpty()
        )
    }

    @Test
    fun encounteredVocabStore_decodesLegacyJsonWithoutProducedFields() {
        val vault = InMemoryVault()
        // Trigger index key creation and insert a pre-Wave-1 JSON row lacking
        // produced_count/lang/lemma.
        vault.transaction {
            EncounteredVocabStore.recordEncountersInTransaction(
                vault,
                "seed",
                listOf("es" to "hola"),
                1_000L,
            )
            val id = vault.ids(EncounteredVocabStore.KIND_ENCOUNTERED_VOCAB).single()
            val legacy =
                JSONObject()
                    .put("count", 4)
                    .put("last_ms", 55_000L)
                    .put("sources", JSONArray(listOf("legacy-src")))
            vault.put(
                EncounteredVocabStore.KIND_ENCOUNTERED_VOCAB,
                id,
                legacy.toString().toByteArray(Charsets.UTF_8),
            )
        }
        val decoded = EncounteredVocabStore.readEncounters(vault, "es", listOf("hola"))["hola"]
        assertNotNull(decoded)
        assertEquals(4, decoded!!.count)
        assertEquals(55_000L, decoded.lastEncounteredAtMs)
        assertEquals(0, decoded.producedCount)
        assertNull(decoded.lastProducedAtMs)
    }

    @Test
    fun backTranslationMirrorWorksWhenOnlyReversePairIsReady_andTeleprompterGuardsDirection() =
        runBlocking {
            val reverseOnly = ReverseOnlyTranslator(ready = setOf("es" to "en"))
            val detector =
                object : MessageTranslationLanguage {
                    override suspend fun identify(text: String): String = "es"

                    override fun close() = Unit
                }
            val conv =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    store = null,
                    translator = reverseOnly,
                    language = detector,
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            try {
                val reversePreview = conv.previewLiveDraft("¿Dónde nos vemos?")
                assertNotNull(reversePreview)
                assertTrue(reversePreview!!.preview.isReverseMeaning)
                assertEquals("en:¿Dónde nos vemos?", reversePreview.preview.displayText)

                // Controller must refuse pinning a reverse meaning check as a voice teleprompter.
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                try {
                    val controller =
                        LiveComposerLensController(
                            scope = scope,
                            isPairReady = { true },
                            resolvePreview = { reversePreview },
                            debounceMs = 1L,
                        )
                    controller.refreshReadiness()
                    controller.onEditorChanged("¿Dónde nos vemos?", true, true)
                    withTimeout(1_000L) {
                        while (!controller.state.lensVisible) delay(5L)
                    }
                    assertNull(controller.pinCurrentPreviewForVoiceTeleprompter())
                    assertNull(controller.pinnedTeleprompter)
                    controller.close()
                } finally {
                    scope.cancel()
                }
            } finally {
                conv.close()
            }
        }

    @Test
    fun voiceTeleprompterPinsForwardPreviewAndDismissesCleanly() = runBlocking {
        val forwardTranslator = ReverseOnlyTranslator(ready = setOf("en" to "es"))
        val detector =
            object : MessageTranslationLanguage {
                override suspend fun identify(text: String): String = "en"

                override fun close() = Unit
            }
        val conv =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "es",
                store = null,
                translator = forwardTranslator,
                language = detector,
                reading = { _, _ -> FullMessageReading.notNeeded() },
                mode = ImmersionMode.FULL_MESSAGES,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
            )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val forward = conv.previewLiveDraft("Where should we meet?")
            assertNotNull(forward)
            assertFalse(forward!!.preview.isReverseMeaning)

            val controller =
                LiveComposerLensController(
                    scope = scope,
                    isPairReady = { true },
                    resolvePreview = { forward },
                    debounceMs = 1L,
                )
            controller.refreshReadiness()
            controller.onEditorChanged("Where should we meet?", true, true)
            withTimeout(1_000L) {
                while (!controller.state.lensVisible) delay(5L)
            }
            val pinned = controller.pinCurrentPreviewForVoiceTeleprompter()
            assertNotNull(pinned)
            assertEquals("es:Where should we meet?", pinned!!.targetText)
            assertEquals("es", pinned.targetLanguage)
            assertFalse(pinned.isReverseMeaningCheck)

            controller.dismissVoiceTeleprompter()
            assertNull(controller.pinnedTeleprompter)
            controller.close()
        } finally {
            scope.cancel()
            conv.close()
        }
    }

    @Test
    fun prosodyComparisonDistinguishesRisingVsFallingContours() {
        val risingA = synthesizeSweepNormalized(startHz = 130.0, endHz = 240.0, durationSec = 0.5)
        val risingB = synthesizeSweepNormalized(startHz = 145.0, endHz = 265.0, durationSec = 0.5)
        val falling = synthesizeSweepNormalized(startHz = 250.0, endHz = 125.0, durationSec = 0.5)

        val ref = ProsodyMirrorCore.analyzePitchAndPhonation(risingA, 16_000)
        val same = ProsodyMirrorCore.analyzePitchAndPhonation(risingB, 16_000)
        val opposite = ProsodyMirrorCore.analyzePitchAndPhonation(falling, 16_000)

        val goodMatch = ProsodyComparisonResult.compare(ref, same)
        val badMatch = ProsodyComparisonResult.compare(ref, opposite)

        assertTrue(
            "Same rising contour should score high pitchMatch (got ${goodMatch.pitchMatch})",
            goodMatch.pitchMatch > 0.85,
        )
        assertTrue(
            "Opposite falling contour should score noticeably lower (good=${goodMatch.pitchMatch}, bad=${badMatch.pitchMatch})",
            goodMatch.pitchMatch - badMatch.pitchMatch > 0.30,
        )
        assertTrue(goodMatch.rhythmMatch > 0.85)
    }

    @Test
    fun meReflectionWordInsertionAndZeroLlmGraduationLoop() {
        assertEquals("madrugada ", insertMeReflectionWord("", "madrugada"))
        assertEquals("madrugada ", insertMeReflectionWord("   ", " madrugada "))
        assertEquals("Hoy de madrugada ", insertMeReflectionWord("Hoy de", "madrugada"))
        assertEquals("Hoy de madrugada ", insertMeReflectionWord("Hoy de ", "madrugada"))
        assertEquals("Hoy", insertMeReflectionWord("Hoy", "   "))

        val vault = InMemoryVault()
        for (i in 1..4) {
            vault.transaction {
                EncounteredVocabStore.recordEncountersInTransaction(
                    vault = vault,
                    sourceId = "chat:$i",
                    entries = listOf("es" to "madrugada"),
                    nowMs = 1_000_000L + i * 1_000L,
                )
            }
        }
        // Below familiarity threshold (5), word stays receptive-only and is not nudged yet.
        assertTrue(EncounteredVocabStore.readReadyToProduce(vault, "es", limit = 3).isEmpty())

        vault.transaction {
            EncounteredVocabStore.recordEncountersInTransaction(
                vault = vault,
                sourceId = "chat:5",
                entries = listOf("es" to "madrugada"),
                nowMs = 1_005_000L,
            )
        }
        val ready = EncounteredVocabStore.readReadyToProduce(vault, "es", limit = 3)
        assertEquals(listOf("madrugada"), ready.map { it.lemma })

        // Committing a "-1 Me" note using the prompted word graduates it out of readyToProduce.
        assertTrue(
            EncounteredVocabStore.recordProducedText(
                vault = vault,
                sourceId = "me:9001",
                targetLanguage = "es",
                text = "Me desperté de madrugada para estudiar",
                nowMs = 2_000_000L,
            )
        )
        assertTrue(EncounteredVocabStore.readReadyToProduce(vault, "es", limit = 3).isEmpty())
        val updated =
            EncounteredVocabStore.readEncounters(vault, "es", listOf("madrugada"))["madrugada"]
        assertNotNull(updated)
        assertEquals(1, updated!!.producedCount)
    }

    private fun synthesizeSweepNormalized(
        startHz: Double,
        endHz: Double,
        durationSec: Double,
        sr: Int = 16_000,
    ): DoubleArray {
        val n = (durationSec * sr).roundToInt()
        var phase = 0.0
        return DoubleArray(n) { i ->
            val t = i.toDouble() / (n - 1).coerceAtLeast(1)
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / sr.toDouble()
            0.55 * sin(phase) + 0.25 * sin(2.0 * phase)
        }
    }
}
