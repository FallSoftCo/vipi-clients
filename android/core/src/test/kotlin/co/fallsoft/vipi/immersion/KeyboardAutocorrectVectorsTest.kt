package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies 100% pass of all canonical cross-platform vectors in
 * `qa/protocol/keyboard-autocorrect-vectors-v1.json` (shared with Swift `VipiCoreTests`).
 */
class KeyboardAutocorrectVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/keyboard-autocorrect-vectors-v1.json"),
                File("../qa/protocol/keyboard-autocorrect-vectors-v1.json"),
                File("qa/protocol/keyboard-autocorrect-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Missing keyboard-autocorrect-vectors-v1.json (cwd=${File(".").absolutePath})"
                )
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()?.toInt()) { "Missing int key '$key'" }

    private fun CollabJsonValue.Obj.strList(key: String): List<String> =
        (entries[key] as? CollabJsonValue.Arr)?.items?.map {
            requireNotNull(it.asStringOrNull())
        } ?: emptyList()

    private fun assertEvaluationVector(entry: CollabJsonValue.Obj) {
        val name = entry.str("name")
        val personal =
            entry.strList("personal_lexicon").associate {
                KeyboardTextNormalizer.asciiLowercase(it) to 5
            }
        val context =
            AutocorrectContext(
                knownLanguage = entry.str("known_language"),
                targetLanguage = entry.str("target_language"),
                keyboardMode = KeyboardMode.fromWire(entry.str("keyboard_mode")),
                layout = KeyboardLayoutId.fromWire(entry.str("layout")),
                precedingTokens = entry.strList("preceding_tokens"),
                personalLexicon = personal,
            )
        val actual = MultilingualAutocorrectEngine.evaluate(entry.str("input_token"), context)
        assertEquals(
            "committed mismatch [$name]",
            entry.str("expected_committed"),
            actual.committedToken,
        )
        assertEquals("action mismatch [$name]", entry.str("expected_action"), actual.action.wire)
        assertEquals("reason mismatch [$name]", entry.str("expected_reason"), actual.reason.wire)
        assertEquals(
            "effectiveLanguage mismatch [$name]",
            entry.str("expected_effective_language"),
            actual.effectiveLanguage,
        )
        entry.optStr("expected_top_suggestion")?.let { expectedSuggestion ->
            assertTrue(
                "Expected top suggestion '$expectedSuggestion' in ${actual.suggestions} [$name]",
                actual.suggestions.firstOrNull() == expectedSuggestion,
            )
        }
    }

    @Test
    fun bilingualPreservationVectorsPassWithZeroFalsePositiveMangling() {
        val vectors = root.arr("bilingual_preservation_vectors")
        assertTrue(vectors.size >= 20)
        for (item in vectors) {
            assertEvaluationVector(item as CollabJsonValue.Obj)
        }
    }

    @Test
    fun diacriticRestorationVectorsHonorTargetLanguageInertiaWithoutClobberingEnglish() {
        val vectors = root.arr("diacritic_restoration_vectors")
        assertTrue(vectors.size >= 15)
        for (item in vectors) {
            assertEvaluationVector(item as CollabJsonValue.Obj)
        }
    }

    @Test
    fun spatialLayoutVectorsWeightQwertyAzertyAndQwertzAdjacency() {
        val vectors = root.arr("spatial_layout_vectors")
        assertTrue(vectors.size >= 12)
        for (item in vectors) {
            assertEvaluationVector(item as CollabJsonValue.Obj)
        }
    }

    @Test
    fun singleBackspaceUndoAndSessionSuppressionTranscriptsPass() {
        val transcripts = root.arr("undo_session_transcripts")
        assertTrue(transcripts.size >= 5)
        for (item in transcripts) {
            val t = item as CollabJsonValue.Obj
            val name = t.str("name")
            val known = t.str("known_language")
            val target = t.str("target_language")
            val mode = KeyboardMode.fromWire(t.str("keyboard_mode"))
            val layout = KeyboardLayoutId.fromWire(t.str("layout"))
            var session = MultilingualAutocorrectSession()

            for ((idx, stepVal) in t.arr("steps").withIndex()) {
                val step = stepVal as CollabJsonValue.Obj
                val label = "$name#step$idx"
                when (val op = step.str("op")) {
                    "type_and_commit" -> {
                        val out =
                            session.typeAndCommit(
                                word = step.str("text"),
                                delimiter = step.str("delimiter"),
                                knownLanguage = known,
                                targetLanguage = target,
                                keyboardMode = mode,
                                layout = layout,
                            )
                        session = out.session
                        assertEquals("buffer [$label]", step.str("expected_buffer"), out.buffer)
                        assertEquals(
                            "action [$label]",
                            step.str("expected_action"),
                            out.decision.action.wire,
                        )
                        assertEquals(
                            "reason [$label]",
                            step.str("expected_reason"),
                            out.decision.reason.wire,
                        )
                    }
                    "commit_delimiter" -> {
                        val out =
                            session.commitPendingWord(
                                delimiter = step.str("delimiter"),
                                knownLanguage = known,
                                targetLanguage = target,
                                keyboardMode = mode,
                                layout = layout,
                            )
                        session = out.session
                        assertEquals("buffer [$label]", step.str("expected_buffer"), out.buffer)
                        assertEquals(
                            "action [$label]",
                            step.str("expected_action"),
                            out.decision.action.wire,
                        )
                        assertEquals(
                            "reason [$label]",
                            step.str("expected_reason"),
                            out.decision.reason.wire,
                        )
                    }
                    "backspace" -> {
                        val out = session.onBackspace()
                        session = out.session
                        assertEquals("buffer [$label]", step.str("expected_buffer"), out.buffer)
                        assertEquals(
                            "reverted [$label]",
                            step.bool("expected_reverted"),
                            out.didRevertAutocorrect,
                        )
                        step.optStr("expected_reverted_token")?.let { expectedTok ->
                            assertEquals("revertedToken [$label]", expectedTok, out.revertedToToken)
                        }
                    }
                    "reset_session" -> {
                        session = session.reset()
                        assertEquals("buffer [$label]", step.str("expected_buffer"), session.buffer)
                        assertTrue(session.suppressedWords.isEmpty())
                    }
                    else -> error("Unknown transcript op '$op' in $label")
                }
            }
        }
    }

    @Test
    fun contextGatedOsFallbackVectorsMatchExactRoutesAndInlineGuards() {
        val vectors = root.arr("os_fallback_vectors")
        assertTrue(vectors.size >= 14)
        for (item in vectors) {
            val entry = item as CollabJsonValue.Obj
            val name = entry.str("name")
            val ctx =
                KeyboardFieldContext(
                    semanticType = KeyboardFieldSemanticType.fromWire(entry.str("semantic_type")),
                    isSecureTextEntry = entry.bool("is_secure_text_entry"),
                    hasSystemAutofillCredentialHint = entry.bool("has_autofill_credential_hint"),
                    hasHardwareKeyboardAttached = entry.bool("has_hardware_keyboard"),
                    activeLanguage = entry.str("active_language"),
                    draftTextBeforeCursor = entry.str("draft_before_cursor"),
                )
            val actual = KeyboardFallbackPolicy.evaluate(ctx)
            assertEquals("route [$name]", entry.str("expected_route"), actual.route.wire)
            assertEquals("reason [$name]", entry.str("expected_reason"), actual.reason.wire)
            assertEquals(
                "suppressToken [$name]",
                entry.bool("expected_suppress_token_autocorrect"),
                actual.suppressAutocorrectForActiveToken,
            )
        }
    }

    @Test
    fun scriptBackspaceVectorsPeelCombiningMarksAndDeleteFullEmojiGraphemes() {
        val vectors = root.arr("script_backspace_vectors")
        assertTrue(vectors.size >= 10)
        for (item in vectors) {
            val entry = item as CollabJsonValue.Obj
            val name = entry.str("name")
            val actual =
                KeyboardBackspacePolicy.deleteBackward(
                    text = entry.str("input"),
                    isComposingHangulJamo = entry.bool("composing_hangul"),
                )
            assertEquals("backspace [$name]", entry.str("expected_after_backspace"), actual)
        }
    }

    @Test
    fun localeInvarianceCrossLanguageTieAndSeedParityHold() {
        val counts = root.obj("seed_lexicon_counts")
        val seed = MultilingualLexicon.defaultSeed()
        for (lang in listOf("en", "es", "fr", "de")) {
            assertEquals("seed count [$lang]", counts.int(lang), seed.wordsFor(lang).size)
        }
        for (lang in listOf("ja", "ar", "hi", "ko", "ru", "el", "he")) {
            assertEquals("romanized count [$lang]", counts.int(lang), seed.romanizedFor(lang).size)
        }
        assertEquals("slang count", counts.int("slang"), seed.chatSlangShield.size)

        // Turkish uppercase 'I' and legacy ISO aliases normalize deterministically.
        assertEquals("istanbul", KeyboardTextNormalizer.asciiLowercase("ISTANBUL"))
        assertEquals(
            "espanol cafe uber",
            KeyboardTextNormalizer.foldAsciiSkeleton("Español Café Über"),
        )
        assertEquals("zh", KeyboardTextNormalizer.canonicalLanguage("cmn-Hans"))
        assertEquals("he", KeyboardTextNormalizer.canonicalLanguage("iw"))
        assertEquals("id", KeyboardTextNormalizer.canonicalLanguage("in"))
        assertEquals("no", KeyboardTextNormalizer.canonicalLanguage("nb-NO"))
        assertEquals("tl", KeyboardTextNormalizer.canonicalLanguage("fil"))

        // Hangul full 4-step jamo decomposition: 몫 (compound jongseong ㄳ) -> 목 -> 모 -> ㅁ -> ""
        val s1 = KeyboardBackspacePolicy.deleteBackward("몫", isComposingHangulJamo = true)
        assertEquals("목", s1)
        val s2 = KeyboardBackspacePolicy.deleteBackward(s1, isComposingHangulJamo = true)
        assertEquals("모", s2)
        val s3 = KeyboardBackspacePolicy.deleteBackward(s2, isComposingHangulJamo = true)
        assertEquals("ㅁ", s3)
        val s4 = KeyboardBackspacePolicy.deleteBackward(s3, isComposingHangulJamo = true)
        assertEquals("", s4)

        // Genuine cross-language tie (editCostMp = 950 >= 900, score delta = 10 < 120) must veto
        // auto-clobber.
        val customLexicon =
            seed.copy(
                languageWords =
                    mapOf(
                        "en" to mapOf("paso" to 5),
                        "es" to mapOf("paho" to 9),
                    )
            )
        val tieDecision =
            MultilingualAutocorrectEngine.evaluate(
                rawToken = "pafo",
                context =
                    AutocorrectContext(
                        knownLanguage = "en",
                        targetLanguage = "es",
                        keyboardMode = KeyboardMode.KNOWN,
                        layout = KeyboardLayoutId.QWERTY,
                    ),
                lexicon = customLexicon,
            )
        assertEquals(AutocorrectAction.NO_CHANGE, tieDecision.action)
        assertEquals(AutocorrectReason.AMBIGUOUS_CROSS_LANGUAGE_TIE, tieDecision.reason)
        assertEquals(listOf("paso", "paho"), tieDecision.suggestions)
        assertFalse(tieDecision.committedToken == "paso")
    }
}
