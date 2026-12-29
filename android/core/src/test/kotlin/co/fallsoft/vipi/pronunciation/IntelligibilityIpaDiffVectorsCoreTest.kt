package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class IntelligibilityIpaDiffVectorsCoreTest {
    private fun loadRoot(): Map<String, CollabJsonValue> {
        val candidates =
            listOf(
                File("../../qa/protocol/intelligibility-ipa-diff-v1.json"),
                File("../qa/protocol/intelligibility-ipa-diff-v1.json"),
                File("qa/protocol/intelligibility-ipa-diff-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/intelligibility-ipa-diff-v1.json")
        return (CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as CollabJsonValue.Obj).entries
    }

    private fun CollabJsonValue.asObj(): Map<String, CollabJsonValue> =
        (this as CollabJsonValue.Obj).entries

    private fun CollabJsonValue.asArr(): List<CollabJsonValue> = (this as CollabJsonValue.Arr).items

    private fun CollabJsonValue.asStr(): String = (this as CollabJsonValue.Str).value

    private fun CollabJsonValue.asStrOrNull(): String? = (this as? CollabJsonValue.Str)?.value

    private fun CollabJsonValue.asInt(): Int =
        requireNotNull(asLongOrNull()) { "Expected integer JSON number" }.toInt()

    private fun CollabJsonValue.asDouble(): Double =
        when (this) {
            is CollabJsonValue.DoubleNum -> value
            is CollabJsonValue.IntNum -> value.toDouble()
            else -> error("Expected numeric JSON value")
        }

    private fun CollabJsonValue.asBool(): Boolean = (this as CollabJsonValue.Bool).value

    @Test
    fun ipaDiffVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val vectors = root.getValue("ipa_diff_vectors").asArr()
        assertEquals(5, vectors.size)
        for (raw in vectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val res =
                IntelligibilityIpaDiffCore.compareAsrIntelligibility(
                    intendedText = v.getValue("intended_text").asStr(),
                    heardText = v.getValue("heard_text").asStr(),
                    intendedIpa = v.getValue("intended_ipa").asStr(),
                    heardIpa = v.getValue("heard_ipa").asStr(),
                )
            assertEquals(name, v.getValue("expected_exact").asBool(), res.isExactMatch)
            assertEquals(
                name,
                v.getValue("expected_score").asDouble(),
                res.intelligibilityScore,
                1e-4,
            )
            assertEquals(
                name,
                v["expected_contrast_kind"]?.asStrOrNull(),
                res.firstContrast?.kind?.wire,
            )
            assertEquals(
                name,
                v["expected_intended_phone"]?.asStrOrNull(),
                res.firstContrast?.intendedPhone,
            )
            assertEquals(
                name,
                v["expected_heard_phone"]?.asStrOrNull(),
                res.firstContrast?.heardPhone,
            )
        }
    }

    @Test
    fun karaokeCursorVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val vectors = root.getValue("karaoke_cursor_vectors").asArr()
        assertEquals(4, vectors.size)
        for (raw in vectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val res =
                IntelligibilityIpaDiffCore.advanceKaraokeCursor(
                    expectedWords = v.getValue("expected_words").asArr().map { it.asStr() },
                    spokenTranscript = v.getValue("spoken_transcript").asStr(),
                    currentCursor = v.getValue("current_cursor").asInt(),
                    lookahead = v.getValue("lookahead").asInt(),
                )
            assertEquals(name, v.getValue("expected_next_cursor").asInt(), res.nextCursor)
            assertEquals(
                name,
                v.getValue("expected_newly_cleared").asArr().map { it.asInt() },
                res.newlyClearedIndices,
            )
            assertEquals(
                name,
                v.getValue("expected_completed_fraction").asDouble(),
                res.completedFraction,
                1e-6,
            )
        }
    }

    @Test
    fun blurRecallVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val vectors = root.getValue("blur_recall_vectors").asArr()
        assertEquals(4, vectors.size)
        for (raw in vectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val outcome =
                IntelligibilityIpaDiffCore.evaluateRecallAttempt(
                    target = v.getValue("target").asStr(),
                    attempt = v.getValue("attempt").asStr(),
                )
            assertEquals(name, v.getValue("expected_outcome").asStr(), outcome.wire)
        }
    }
}
