package co.fallsoft.vipi.keyboard

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.immersion.KeyboardFieldContext
import co.fallsoft.vipi.immersion.KeyboardFieldSemanticType
import co.fallsoft.vipi.immersion.KeyboardMode
import co.fallsoft.vipi.immersion.KeyboardRoute
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.immersion.LiveComposerLensState
import co.fallsoft.vipi.immersion.MultilingualAutocorrectSession
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies canonical cross-platform Wave 1 layout, RTL direction, phonetic hints default ON, Hangul
 * 2-Bulsik jamo composition, OS security bypass, and single-strip invariants against
 * `qa/protocol/keyboard-wave1-layouts-v1.json`.
 */
class Wave1KeyboardCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/keyboard-wave1-layouts-v1.json"),
                File("../qa/protocol/keyboard-wave1-layouts-v1.json"),
                File("qa/protocol/keyboard-wave1-layouts-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing keyboard-wave1-layouts-v1.json (cwd=${File(".").absolutePath})")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool '$key'" }

    private fun CollabJsonValue.Obj.int(key: String): Int =
        requireNotNull(entries[key]?.asLongOrNull()?.toInt()) { "Missing int '$key'" }

    @Test
    fun allTwelveWave1LayoutsMatchCanonicalGoldenVectors() {
        assertEquals(Wave1KeyboardLayouts.SCHEMA_VERSION, root.int("schema_version"))
        val expectedCodes = root.arr("wave1_languages").map { requireNotNull(it.asStringOrNull()) }
        assertEquals(expectedCodes, Wave1KeyboardLayouts.WAVE1_LANGUAGE_CODES)

        for (raw in root.arr("layout_expectations")) {
            val item = raw as CollabJsonValue.Obj
            val code = item.str("language")
            assertTrue(
                "Expected Wave 1 supported for $code",
                Wave1KeyboardLayouts.isWave1Supported(code),
            )
            val spec = Wave1KeyboardLayouts.specFor(code)
            assertEquals("layoutId [$code]", item.str("layout_id"), spec.layoutId.wire)
            assertEquals("isRtl [$code]", item.bool("is_rtl"), spec.isRtl)
            assertEquals("isNonLatin [$code]", item.bool("is_non_latin"), spec.isNonLatinScript)
            assertEquals(
                "phoneticHintsDefaultOn [$code]",
                item.bool("phonetic_hints_default_on"),
                spec.phoneticHintsDefaultOn,
            )
            assertEquals(
                "effectivePhoneticHints [$code]",
                item.bool("phonetic_hints_default_on"),
                Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(spec, null),
            )
            assertEquals(
                "usesHangulAutomaton [$code]",
                item.bool("uses_hangul_automaton"),
                spec.usesHangulJamoAutomaton,
            )

            val expectedRow0 = item.arr("row0_sample").map { requireNotNull(it.asStringOrNull()) }
            assertEquals("row0 [$code]", expectedRow0, spec.letterRows[0].map { it.primary })

            val allKeys = spec.letterRows.flatten()
            item.optStr("required_primary_key")?.let { reqKey ->
                assertTrue("missing '$reqKey' in $code", allKeys.any { it.primary == reqKey })
            }
            item.optStr("sample_hint_key")?.let { hintKey ->
                val found = allKeys.firstOrNull { it.primary == hintKey }
                assertNotNull("missing hint key '$hintKey' in $code", found)
                assertEquals(
                    "hint [$code:$hintKey]",
                    item.str("expected_hint"),
                    found?.phoneticHint,
                )
            }
            val diacriticKey = item.str("sample_diacritic_key")
            val expectedPrefix =
                item.arr("expected_diacritics_prefix").map { requireNotNull(it.asStringOrNull()) }
            val keySpec = allKeys.firstOrNull { it.primary == diacriticKey }
            assertNotNull("missing diacritic key '$diacriticKey' in $code", keySpec)
            assertEquals(
                "diacritics [$code:$diacriticKey]",
                expectedPrefix,
                keySpec!!.longPressVariants.take(expectedPrefix.size),
            )
        }
    }

    @Test
    fun hangulJamoCompositionAndStepBackMatchCanonicalGoldenVectors() {
        for (raw in root.arr("hangul_composition_cases")) {
            val item = raw as CollabJsonValue.Obj
            val id = item.str("id")
            val jamos = item.arr("jamo_sequence").map { requireNotNull(it.asStringOrNull()) }
            var buffer = ""
            var state = HangulCompositionState()
            for (jamo in jamos) {
                val (nextBuf, nextState) = HangulJamoAutomaton.inputJamo(buffer, state, jamo[0])
                buffer = nextBuf
                state = nextState
            }
            assertEquals("composed [$id]", item.str("expected_text"), buffer)

            val expectedSteps =
                item.arr("backspace_steps").map { requireNotNull(it.asStringOrNull()) }
            for ((stepIdx, expectedAfter) in expectedSteps.withIndex()) {
                val (nextBuf, nextState) = HangulJamoAutomaton.backspace(buffer, state)
                buffer = nextBuf
                state = nextState
                assertEquals("backspace[$id#$stepIdx]", expectedAfter, buffer)
            }
        }
    }

    @Test
    fun securityBypassAndSingleStripInvariantsMatchGoldenVectors() {
        for (raw in root.arr("security_bypass_cases")) {
            val item = raw as CollabJsonValue.Obj
            val id = item.str("id")
            val ctx =
                KeyboardFieldContext(
                    semanticType = KeyboardFieldSemanticType.fromWire(item.str("semantic_type")),
                    isSecureTextEntry = item.bool("secure_entry"),
                    hasSystemAutofillCredentialHint = item.bool("autofill_hint"),
                    hasHardwareKeyboardAttached = item.bool("hardware_keyboard"),
                    activeLanguage = item.str("active_language"),
                    draftTextBeforeCursor = item.str("draft_before_cursor"),
                )
            val decision = Wave1KeyboardEngine.evaluateSecurityGuard(ctx)
            assertEquals("route [$id]", item.str("expected_route"), decision.route.wire)
            val yielded = decision.route == KeyboardRoute.OS_SYSTEM_KEYBOARD
            assertEquals("yield [$id]", item.bool("expected_yield_to_os"), yielded)

            val spec = Wave1KeyboardLayouts.specFor(ctx.activeLanguage)
            val strip =
                Wave1KeyboardEngine.buildUnifiedStripState(
                    fallbackDecision = decision,
                    knownLanguage = "en",
                    targetLanguage = ctx.activeLanguage,
                    keyboardMode = KeyboardMode.PRACTICE_NATIVE,
                    activeSpec = spec,
                    userPhoneticHintsOverride = null,
                    session = MultilingualAutocorrectSession(buffer = ctx.draftTextBeforeCursor),
                    lensState = LiveComposerLensState(text = ctx.draftTextBeforeCursor),
                )
            assertEquals("stripCount [$id]", item.int("expected_strip_count"), strip.stripCount)
        }

        // Verify in-place transition between CANDIDATES and LIVE_LENS_PREVIEW never exceeds 1
        // strip.
        val builtIn =
            Wave1KeyboardEngine.evaluateSecurityGuard(
                KeyboardFieldContext(
                    semanticType = KeyboardFieldSemanticType.CHAT_COMPOSER,
                    activeLanguage = "es",
                    draftTextBeforeCursor = "Buenos días",
                )
            )
        val preview =
            LiveComposerLensPreview(
                sourceText = "Buenos días",
                displayText = "Good morning",
                spokenText = "Buenos días",
                spokenLanguage = "es",
            )
        val activeLens =
            LiveComposerLensState(
                    text = "Buenos días",
                    selectionCollapsed = true,
                    cursorAtEnd = true,
                    pairReady = true,
                )
                .onPreviewResolved(preview)
        val lensStrip =
            Wave1KeyboardEngine.buildUnifiedStripState(
                fallbackDecision = builtIn,
                knownLanguage = "en",
                targetLanguage = "es",
                keyboardMode = KeyboardMode.PRACTICE_NATIVE,
                activeSpec = Wave1KeyboardLayouts.specFor("es"),
                userPhoneticHintsOverride = null,
                session = MultilingualAutocorrectSession(buffer = "Buenos días"),
                lensState = activeLens,
            )
        assertEquals(1, lensStrip.stripCount)
        assertEquals(UnifiedStripMode.LIVE_LENS_PREVIEW, lensStrip.mode)
        assertEquals("Good morning", lensStrip.lensPreview?.displayText)
    }
}
