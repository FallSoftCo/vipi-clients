package co.fallsoft.vipi.keyboard

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ShallowProductionKeyboardVectorsCoreTest {
    private fun loadRoot(): Map<String, CollabJsonValue> {
        val candidates =
            listOf(
                File("../../qa/protocol/shallow-production-keyboard-v1.json"),
                File("../qa/protocol/shallow-production-keyboard-v1.json"),
                File("qa/protocol/shallow-production-keyboard-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/shallow-production-keyboard-v1.json")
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
    fun keycapFadeAndMasteryVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val fadeVectors = root.getValue("keycap_fade_vectors").asArr()
        assertEquals(8, fadeVectors.size)
        for (raw in fadeVectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val actual =
                ShallowProductionKeyboardCore.keycapHintAlpha(
                    correctTaps = v.getValue("correct_taps").asInt(),
                    holdingToPeek = v.getValue("holding_to_peek").asBool(),
                )
            assertEquals(name, v.getValue("expected_alpha").asDouble(), actual, 1e-6)
        }

        val tapVectors = root.getValue("keycap_tap_update_vectors").asArr()
        assertEquals(4, tapVectors.size)
        for (raw in tapVectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val actual =
                ShallowProductionKeyboardCore.updateKeycapMasteryTaps(
                    currentTaps = v.getValue("current_taps").asInt(),
                    wasCorrect = v.getValue("was_correct").asBool(),
                )
            assertEquals(name, v.getValue("expected_taps").asInt(), actual)
        }
    }

    @Test
    fun shallowProductionChipVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val chipVectors = root.getValue("shallow_chip_vectors").asArr()
        assertEquals(4, chipVectors.size)
        for (raw in chipVectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val candidates =
                v.getValue("candidates").asArr().map { cRaw ->
                    val c = cRaw.asObj()
                    ShallowProductionKeyboardCore.ReadyWordCandidate(
                        knownLemma = c.getValue("known_lemma").asStr(),
                        targetLemma = c.getValue("target_lemma").asStr(),
                        receptiveCount = c.getValue("receptive_count").asInt(),
                        producedCount = c.getValue("produced_count").asInt(),
                        readingHint = c["reading_hint"]?.asStrOrNull(),
                    )
                }
            val expected =
                v.getValue("expected").asArr().map { eRaw ->
                    val e = eRaw.asObj()
                    ShallowProductionKeyboardCore.ShallowProductionChip(
                        targetText = e.getValue("target_text").asStr(),
                        sourceGloss = e.getValue("source_gloss").asStr(),
                        replaceStart = e.getValue("replace_start").asInt(),
                        replaceEnd = e.getValue("replace_end").asInt(),
                        isProductionNudge = e.getValue("is_production_nudge").asBool(),
                        isExactMatch = e.getValue("is_exact_match").asBool(),
                    )
                }
            val actual =
                ShallowProductionKeyboardCore.suggestShallowProductionChips(
                    draft = v.getValue("draft").asStr(),
                    candidates = candidates,
                    maxChips = v.getValue("max_chips").asInt(),
                )
            assertEquals(name, expected, actual)
        }
    }

    @Test
    fun codeSwitchGapVectorsMatchCanonicalFixture() {
        val root = loadRoot()
        val gapVectors = root.getValue("code_switch_gap_vectors").asArr()
        assertEquals(5, gapVectors.size)
        for (raw in gapVectors) {
            val v = raw.asObj()
            val name = v.getValue("name").asStr()
            val known = v.getValue("known_lexicon").asArr().mapTo(HashSet()) { it.asStr() }
            val target = v.getValue("target_lexicon").asArr().mapTo(HashSet()) { it.asStr() }
            val expected =
                v.getValue("expected_gaps").asArr().map { gRaw ->
                    val g = gRaw.asObj()
                    ShallowProductionKeyboardCore.CodeSwitchGap(
                        token = g.getValue("token").asStr(),
                        start = g.getValue("start").asInt(),
                        end = g.getValue("end").asInt(),
                    )
                }
            val actual =
                ShallowProductionKeyboardCore.detectCodeSwitchGapWords(
                    draft = v.getValue("draft").asStr(),
                    knownLexicon = known,
                    targetLexicon = target,
                )
            assertEquals(name, expected, actual)
        }
    }
}
