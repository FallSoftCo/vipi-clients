package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.immersion.LiveComposerLensPolicy
import co.fallsoft.vipi.immersion.SpacedExposureScorer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies every canonical Wave 1 language-production vector in
 * `qa/protocol/prosody-mirror-v1.json` (shared with Swift `VipiCoreTests`) against pure JVM Kotlin
 * (`ProsodyMirrorCore`, `SpacedExposureScorer`, `LiveComposerLensPolicy`).
 */
class ProsodyMirrorVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/prosody-mirror-v1.json"),
                File("../qa/protocol/prosody-mirror-v1.json"),
                File("qa/protocol/prosody-mirror-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing canonical prosody-mirror-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing int key '$key'" }.toInt()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.optBool(key: String): Boolean? = entries[key]?.asBoolOrNull()

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number key '$key'")
        }

    private fun CollabJsonValue.Obj.optDouble(key: String): Double? =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> null
        }

    private fun decodePcm16Base64(b64: String): DoubleArray {
        val raw = Base64.getDecoder().decode(b64)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val count = raw.size / 2
        return DoubleArray(count) { bb.short.toDouble() / 32_767.0 }
    }

    @Test
    fun pitchAndGlottalCreakVectorsMatchCanonical() {
        val cases = root.arr("pitch_and_phonation_vectors")
        assertEquals(6, cases.size)
        for (raw in cases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val sr = entry.int("sample_rate")
            val pcm = decodePcm16Base64(entry.str("pcm16_le_base64"))
            val expected = entry.obj("expected")

            val actual = ProsodyMirrorCore.analyzePitchAndPhonation(pcm, sr)
            assertEquals(
                "voicedFrames case=$name",
                expected.int("voiced_frames"),
                actual.voicedFrames,
            )
            assertEquals(
                "activeFrames case=$name",
                expected.int("active_frames"),
                actual.activeFrames,
            )
            assertEquals(
                "contourKind case=$name",
                expected.str("contour_kind"),
                actual.contourKind.wire,
            )
            assertEquals(
                "medianF0Hz case=$name",
                expected.double("median_f0_hz"),
                actual.medianF0Hz,
                0.05,
            )
            assertEquals(
                "slopeSemitones case=$name",
                expected.double("slope_semitones"),
                actual.slopeSemitones,
                0.01,
            )
            assertEquals(
                "rangeSemitones case=$name",
                expected.double("range_semitones"),
                actual.rangeSemitones,
                0.01,
            )
            expected.optBool("has_glottal_creak")?.let { expCreak ->
                assertEquals("hasGlottalCreak case=$name", expCreak, actual.hasGlottalCreak)
            }
            expected.optDouble("creaky_frame_ratio")?.let { expRatio ->
                assertEquals(
                    "creakyFrameRatio case=$name",
                    expRatio,
                    actual.creakyFrameRatio,
                    0.005,
                )
            }
        }
    }

    @Test
    fun durationRatioAndChorusingVectorsMatchCanonical() {
        val durCases = root.arr("duration_ratio_vectors")
        assertTrue(durCases.size >= 4)
        for (raw in durCases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val expected = entry.obj("expected")
            val cmp =
                ProsodyMirrorCore.compareRelativeDuration(
                    learnerSegmentMs = entry.double("learner_seg_ms"),
                    learnerWordMs = entry.double("learner_word_ms"),
                    nativeSegmentMs = entry.double("native_seg_ms"),
                    nativeWordMs = entry.double("native_word_ms"),
                )
            assertEquals("ratio case=$name", expected.double("ratio"), cmp.ratio, 0.001)
            assertEquals("verdict case=$name", expected.str("verdict"), cmp.verdict.wire)
        }

        val chorusCases = root.arr("chorusing_cadence_vectors")
        for (raw in chorusCases) {
            val entry = raw as CollabJsonValue.Obj
            val step = ProsodyMirrorCore.chorusingStep(entry.int("pass_index"))
            assertEquals(entry.double("expected_rate"), step.playbackRate, 1e-6)
            assertEquals(entry.bool("preserve_pitch"), step.preservePitch)
            assertEquals(entry.bool("consumes_immersion_quota"), step.consumesImmersionQuota)
        }
    }

    @Test
    fun productionGraduationAndComposerMirrorVectorsMatchCanonical() {
        val gradCases = root.arr("production_graduation_vectors")
        for (raw in gradCases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val rec = entry.int("receptive_count")
            val prod = entry.int("produced_count")
            assertEquals(
                "stage case=$name",
                entry.str("expected_stage"),
                SpacedExposureScorer.productionStage(rec, prod).wire,
            )
            assertEquals(
                "nudge case=$name",
                entry.bool("needs_nudge"),
                SpacedExposureScorer.needsProductionNudge(rec, prod),
            )
        }

        val compCases = root.arr("composer_production_vectors")
        for (raw in compCases) {
            val entry = raw as CollabJsonValue.Obj
            val name = entry.str("name")
            val dir =
                LiveComposerLensPolicy.resolveLensDirection(
                    draftLanguage = entry.optStr("draft_lang"),
                    knownLanguage = entry.str("known_lang"),
                    targetLanguage = entry.str("target_lang"),
                )
            assertEquals("direction case=$name", entry.str("expected_direction"), dir.wire)
            val pin =
                LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                    lensVisible = entry.bool("lens_visible"),
                    holdingVoiceCapture = entry.bool("holding_voice"),
                    direction = dir,
                )
            assertEquals("teleprompter case=$name", entry.bool("pin_teleprompter"), pin)
        }
    }
}
