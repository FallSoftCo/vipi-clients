package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PronunciationGopVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-gop-vectors-v1.json"),
                File("../qa/protocol/pronunciation-gop-vectors-v1.json"),
                File("qa/protocol/pronunciation-gop-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing pronunciation-gop-vectors-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string '$key'" }

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing int '$key'" }.toInt()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool '$key'" }

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number '$key'")
        }

    @Test
    fun ctcViterbiGopVectorsMatchCanonical() {
        assertEquals(1, root.int("schema_version"))
        assertFalse(PronunciationGopCore.CONSUMES_IMMERSION_QUOTA)

        for (raw in root.arr("alignment_cases")) {
            val ac = raw as CollabJsonValue.Obj
            val id = ac.str("id")
            val targetIds =
                ac.arr("target_ids").map { requireNotNull(it.asLongOrNull()).toInt() }.toIntArray()
            val logProbs =
                ac.arr("log_probs")
                    .map { row ->
                        (row as CollabJsonValue.Arr)
                            .items
                            .map { cell ->
                                when (cell) {
                                    is CollabJsonValue.DoubleNum -> cell.value
                                    is CollabJsonValue.IntNum -> cell.value.toDouble()
                                    else -> error("Non-numeric log_prob in $id")
                                }
                            }
                            .toDoubleArray()
                    }
                    .toTypedArray()

            val actual =
                PronunciationGopCore.alignAndScoreGop(
                    logProbs = logProbs,
                    targetIds = targetIds,
                    blankId = ac.int("blank_id"),
                    frameMs = ac.double("frame_ms"),
                )
            val expected = ac.arr("expected")
            assertEquals(id, expected.size, actual.size)
            for (k in expected.indices) {
                val exp = expected[k] as CollabJsonValue.Obj
                val got = actual[k]
                assertEquals("$id[$k] targetId", exp.int("target_id"), got.targetId)
                assertEquals("$id[$k] startFrame", exp.int("start_frame"), got.startFrame)
                assertEquals("$id[$k] endFrame", exp.int("end_frame"), got.endFrame)
                assertEquals("$id[$k] durationMs", exp.double("duration_ms"), got.durationMs, 1e-3)
                assertEquals("$id[$k] gopLogProb", exp.double("gop_log_prob"), got.gopLogProb, 1e-4)
                assertEquals("$id[$k] heardId", exp.int("heard_id"), got.heardId)
            }
        }
    }

    @Test
    fun dualHeadBossLanguageFusionVectorsMatchCanonical() {
        for (raw in root.arr("fusion_cases")) {
            val fc = raw as CollabJsonValue.Obj
            val id = fc.str("id")
            val input =
                PronunciationGopCore.DualHeadFusionInput(
                    rawGop = fc.double("raw_gop"),
                    nativeRefGop = fc.double("native_ref_gop"),
                    pitchMaeSemi = fc.double("pitch_mae_semi"),
                    expectedCreaky = fc.bool("expected_creaky"),
                    learnerCreakyProb = fc.double("learner_creaky_prob"),
                    expectedBreathy = fc.bool("expected_breathy"),
                    learnerBreathyProb = fc.double("learner_breathy_prob"),
                    relativeDurationRatio = fc.double("relative_duration_ratio"),
                    toneSensitive = fc.bool("tone_sensitive"),
                    lengthSensitive = fc.bool("length_sensitive"),
                )
            val actual = PronunciationGopCore.fuseDualHeadPhoneFeedback(input)
            assertEquals("Fusion mismatch on $id", fc.str("expected_verdict"), actual.wire)
        }
    }
}
