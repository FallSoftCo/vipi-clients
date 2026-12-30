package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PronunciationV3VectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-v3-vectors-v1.json"),
                File("../qa/protocol/pronunciation-v3-vectors-v1.json"),
                File("qa/protocol/pronunciation-v3-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing pronunciation-v3-vectors-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing int '$key'" }.toInt()

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number '$key'")
        }

    private fun asMatrix(items: List<CollabJsonValue>): Array<DoubleArray> =
        Array(items.size) { r ->
            val row = (items[r] as CollabJsonValue.Arr).items
            DoubleArray(row.size) { c ->
                when (val v = row[c]) {
                    is CollabJsonValue.DoubleNum -> v.value
                    is CollabJsonValue.IntNum -> v.value.toDouble()
                    else -> error("Non-numeric cell")
                }
            }
        }

    @Test
    fun headCFeatureVectorsMatchPythonBitClosely() {
        assertEquals(PronunciationV3Core.HEAD_C_FEATURE_DIM, root.int("head_c_feature_dim"))
        assertEquals(PronunciationV3Core.HEAD_C_V3_MODEL_SHA256, root.str("head_c_model_sha256"))
        assertEquals(
            PronunciationV3Core.DUAL_HEAD_V3_MODEL_SHA256,
            root.str("dual_head_v3_model_sha256"),
        )
        assertFalse(PronunciationV3Core.CONSUMES_IMMERSION_QUOTA)

        val cases = root.arr("head_c_feature_vectors")
        assertTrue(cases.size >= 2)
        for (raw in cases) {
            val obj = raw as CollabJsonValue.Obj
            val name = obj.str("name")
            val targetGroups =
                obj.arr("target_groups").map { g ->
                    (g as CollabJsonValue.Arr)
                        .items
                        .map { it.asLongOrNull()!!.toInt() }
                        .toIntArray()
                }
            val wordFlags =
                obj.arr("word_initial_flags").map { it.asBoolOrNull()!! }.toBooleanArray()
            val logProbs = asMatrix(obj.arr("log_probs"))
            val prosody = asMatrix(obj.arr("prosody"))
            val clipEmbed = asMatrix(obj.arr("clip_embed"))
            val xRms =
                obj.arr("x_rms")
                    .map {
                        when (it) {
                            is CollabJsonValue.DoubleNum -> it.value
                            is CollabJsonValue.IntNum -> it.value.toDouble()
                            else -> error("Non-numeric rms")
                        }
                    }
                    .toDoubleArray()

            val batch =
                PronunciationV3Core.buildHeadCFeatures(
                    logProbs = logProbs,
                    prosody = prosody,
                    clipEmbed = clipEmbed,
                    xRms = xRms,
                    targetGroups = targetGroups,
                    wordInitialFlags = wordFlags,
                )

            val expectedPhoneIds = obj.arr("expected_phone_ids").map { it.asLongOrNull()!! }
            assertEquals("$name phoneIds size", expectedPhoneIds.size, batch.phoneIds.size)
            for (i in expectedPhoneIds.indices) {
                assertEquals("$name phoneId[$i]", expectedPhoneIds[i], batch.phoneIds[i])
            }
            val expectedGops =
                obj.arr("expected_raw_gops").map { (it as CollabJsonValue.DoubleNum).value }
            for (i in expectedGops.indices) {
                assertEquals(
                    "$name rawGop[$i]",
                    expectedGops[i],
                    batch.phones[i].rawGopPeakLp,
                    1e-4,
                )
            }
            val expectedFeats = asMatrix(obj.arr("expected_feats"))
            assertEquals("$name feat rows", expectedFeats.size, batch.features.size)
            for (i in expectedFeats.indices) {
                assertEquals(
                    "$name feat cols",
                    PronunciationV3Core.HEAD_C_FEATURE_DIM,
                    batch.features[i].size,
                )
                for (d in 0 until PronunciationV3Core.HEAD_C_FEATURE_DIM) {
                    assertEquals(
                        "$name feat[$i][$d]",
                        expectedFeats[i][d],
                        batch.features[i][d].toDouble(),
                        2e-4,
                    )
                }
            }
        }
    }

    @Test
    fun headDTrajectoryVectorsMatchAndLocalizeDrift() {
        val cases = root.arr("head_d_trajectory_vectors")
        assertTrue(cases.size >= 3)
        for (raw in cases) {
            val obj = raw as CollabJsonValue.Obj
            val name = obj.str("name")
            val res =
                PronunciationV3Core.compareTrajectoryEmbeddings(
                    learner = asMatrix(obj.arr("learner")),
                    reference = asMatrix(obj.arr("reference")),
                )
            assertTrue(
                "$name sim=${res.similarity} < ${obj.double("expected_min_similarity")}",
                res.similarity >= obj.double("expected_min_similarity"),
            )
            assertTrue(
                "$name sim=${res.similarity} > ${obj.double("expected_max_similarity")}",
                res.similarity <= obj.double("expected_max_similarity"),
            )
            obj.entries["expected_weakest_ref_index"]?.asLongOrNull()?.let { expectedWeak ->
                assertEquals("$name weakest index", expectedWeak.toInt(), res.weakestReferenceIndex)
            }
        }
    }

    @Test
    fun viewportMatcherVectorsRecoverMispronunciationsAndRejectChatter() {
        assertFalse(ViewportSpeechMatcherCore.CONSUMES_IMMERSION_QUOTA)
        val cases = root.arr("viewport_matcher_vectors")
        assertTrue(cases.size >= 6)
        for (raw in cases) {
            val obj = raw as CollabJsonValue.Obj
            val name = obj.str("name")
            val spoken = obj.arr("spoken_ipa").map { it.asStringOrNull()!! }
            val anchorY = obj.double("anchor_y")
            val candidates =
                obj.arr("candidates").map { cRaw ->
                    val c = cRaw as CollabJsonValue.Obj
                    ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                        id = c.str("id"),
                        text = c.str("text"),
                        language = c.str("language"),
                        centerYNormalized = c.double("center_y"),
                        readingHint = c.optStr("reading_hint"),
                        ipaHint = c.optStr("ipa_hint"),
                    )
                }
            val match = ViewportSpeechMatcherCore.matchVisibleCandidate(spoken, candidates, anchorY)
            val expectedId = obj.optStr("expected_candidate_id")
            if (expectedId == null) {
                assertNull("$name should reject unrelated speech", match)
            } else {
                assertNotNull("$name should match $expectedId", match)
                assertEquals("$name candidateId", expectedId, match!!.candidateId)
                assertEquals(
                    "$name matchedText",
                    obj.str("expected_matched_text"),
                    match.matchedText,
                )
                assertEquals("$name wordStart", obj.int("expected_word_start"), match.wordStart)
                assertEquals("$name wordEnd", obj.int("expected_word_end"), match.wordEndInclusive)
            }
        }
    }

    @Test
    fun coachFeedbackAndVadStateMachineRespectInvariants() {
        val slippedScores =
            PronunciationV3Core.HeadCScores(
                phoneAccuracy = doubleArrayOf(1.99, 2.0, 1.11, 1.97),
                phoneMispLogit = doubleArrayOf(-5.70, -5.92, -0.48, -5.73),
                sentenceAccuracy = 9.19,
                sentenceCompleteness = 10.0,
                sentenceFluency = 10.0,
                sentenceProsodic = 9.86,
                sentenceTotal = 9.11,
            )
        val polish =
            PronunciationV3Core.composeFeedback(
                words = listOf("Mi", "perro"),
                phoneToWordIndex = intArrayOf(1, 1, 1, 1),
                expectedIpaByPhone = listOf("p", "e", "r", "o"),
                heardIpaByPhone = listOf("p", "e", "ɾ", "o"),
                headCScores = slippedScores,
                rawGops = doubleArrayOf(-0.1, -0.1, -7.2, -0.1),
                meanVoicedProb = 0.85,
            )
        assertEquals(PronunciationV3Core.CoachTone.POLISH_ONE, polish.tone)
        assertEquals("perro", polish.focusWordText)
        assertEquals("r", polish.expectedIpa)
        assertEquals("ɾ", polish.heardIpa)
        assertEquals(
            1,
            polish.wordStatuses.count { it.status == PronunciationV3Core.WordVisualStatus.POLISH },
        )

        // VAD endpoint detection + idle auto-sleep
        var vad = ViewportSpeechMatcherCore.VadFrameState()
        var lastEvent = ViewportSpeechMatcherCore.VadEvent.IDLE
        repeat(15) {
            val (s, e) = ViewportSpeechMatcherCore.stepVadFrame(vad, frameRms = 0.08)
            vad = s
            lastEvent = e
        }
        assertEquals(ViewportSpeechMatcherCore.VadEvent.SPEAKING, lastEvent)
        repeat(22) {
            val (s, e) = ViewportSpeechMatcherCore.stepVadFrame(vad, frameRms = 0.002)
            vad = s
            if (e == ViewportSpeechMatcherCore.VadEvent.UTTERANCE_READY) lastEvent = e
        }
        assertEquals(ViewportSpeechMatcherCore.VadEvent.UTTERANCE_READY, lastEvent)

        // Quiet idle auto-sleeps after 8s
        var sleepState = ViewportSpeechMatcherCore.VadFrameState()
        var sleepEvent = ViewportSpeechMatcherCore.VadEvent.IDLE
        repeat(405) {
            val (s, e) = ViewportSpeechMatcherCore.stepVadFrame(sleepState, frameRms = 0.001)
            sleepState = s
            sleepEvent = e
        }
        assertEquals(ViewportSpeechMatcherCore.VadEvent.AUTO_SLEEP, sleepEvent)
    }

    @Test
    fun mutationKillersPreventFalseMatchesNanFeaturesAndMissedCreak() {
        // 1. Single-phoneme click/cough never triggers a false viewport highlight
        val singleClick =
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens = listOf("t"),
                candidates =
                    listOf(ViewportSpeechMatcherCore.VisibleSpeechCandidate("a", "tu", "es", 0.5)),
                anchorYNormalized = 0.5,
            )
        assertNull("1-phone click must not false-match", singleClick)

        // 2. Emoji/punctuation/empty candidates never crash and keep exact substring bounds
        val emojiCandidates =
            listOf(
                ViewportSpeechMatcherCore.VisibleSpeechCandidate("empty", "   🔥🔥  ", "es", 0.2),
                ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                    "ok",
                    "¡Hola, amigo! 😊",
                    "es",
                    0.6,
                ),
            )
        val holaMatch =
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens = listOf("o", "l", "a"),
                candidates = emojiCandidates,
                anchorYNormalized = 0.5,
            )
        assertNotNull(holaMatch)
        assertEquals("Hola", holaMatch!!.matchedText)
        assertEquals(
            "Hola",
            "¡Hola, amigo! 😊".substring(holaMatch.charStart, holaMatch.charEndExclusive),
        )

        // 3. Spatial tie-breaker genuinely flips between top and bottom identical words
        val dupes =
            listOf(
                ViewportSpeechMatcherCore.VisibleSpeechCandidate("top", "Merci", "fr", 0.15),
                ViewportSpeechMatcherCore.VisibleSpeechCandidate("bot", "Merci", "fr", 0.85),
            )
        assertEquals(
            "top",
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                    listOf("m", "ɛ", "ʁ", "s", "i"),
                    dupes,
                    0.12,
                )!!
                .candidateId,
        )
        assertEquals(
            "bot",
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                    listOf("m", "ɛ", "ʁ", "s", "i"),
                    dupes,
                    0.88,
                )!!
                .candidateId,
        )

        // 4. Vietnamese glottal creak missing MUST surface GLOTTAL_CREAK_ADD even when phones are
        // clean
        val creakMiss =
            PronunciationV3Core.composeFeedback(
                words = listOf("mã"),
                phoneToWordIndex = intArrayOf(0, 0),
                expectedIpaByPhone = listOf("m", "a"),
                heardIpaByPhone = listOf("m", "a"),
                headCScores =
                    PronunciationV3Core.HeadCScores(
                        phoneAccuracy = doubleArrayOf(2.0, 2.0),
                        phoneMispLogit = doubleArrayOf(-6.0, -6.0),
                        sentenceAccuracy = 9.8,
                        sentenceCompleteness = 10.0,
                        sentenceFluency = 9.5,
                        sentenceProsodic = 9.5,
                        sentenceTotal = 9.6,
                    ),
                rawGops = doubleArrayOf(-0.2, -0.2),
                meanVoicedProb = 0.9,
                expectedGlottalCreak = true,
                learnerPeakCreakProb = 0.04,
            )
        assertEquals(PronunciationV3Core.CoachTone.POLISH_ONE, creakMiss.tone)
        assertEquals(PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD, creakMiss.tipKind)

        // 5. Silent audio MUST emit RETRY_QUIET, never false CLEAR
        val silent =
            PronunciationV3Core.composeFeedback(
                words = listOf("Hola"),
                phoneToWordIndex = intArrayOf(0, 0),
                expectedIpaByPhone = listOf("o", "l"),
                heardIpaByPhone = listOf("o", "l"),
                headCScores = null,
                rawGops = doubleArrayOf(-0.1, -0.1),
                meanVoicedProb = 0.04,
            )
        assertEquals(PronunciationV3Core.CoachTone.RETRY_QUIET, silent.tone)

        // 6. Zero-duration / allophone-group forced alignment never emits NaN or Infinity
        val shortLp = Array(2) { DoubleArray(10) { -2.302585 } }
        val shortPros = Array(2) { DoubleArray(6) { 0.0 } }
        val shortEmb = Array(2) { DoubleArray(64) { 0.125 } }
        val batch =
            PronunciationV3Core.buildHeadCFeatures(
                logProbs = shortLp,
                prosody = shortPros,
                clipEmbed = shortEmb,
                xRms = doubleArrayOf(0.0, 0.0, 0.0, 0.0),
                targetGroups =
                    listOf(intArrayOf(1, 2), intArrayOf(3), intArrayOf(4), intArrayOf(5)),
                wordInitialFlags = booleanArrayOf(true, false, false, false),
            )
        assertEquals(4, batch.features.size)
        for (row in batch.features) {
            for (v in row) assertTrue("Feature must be finite", v.isFinite())
        }
    }
}
