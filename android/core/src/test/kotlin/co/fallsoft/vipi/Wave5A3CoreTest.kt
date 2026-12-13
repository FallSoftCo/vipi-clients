package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.immersion.GenAiTranslationPrompt
import co.fallsoft.vipi.immersion.SpacedExposureScorer
import co.fallsoft.vipi.immersion.VocabEncounter
import co.fallsoft.vipi.media.VoiceNoteSpeedPolicy
import co.fallsoft.vipi.speech.SpeechCadencePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave5A3CoreTest {
    @Test
    fun speechCadencePolicyTogglesWithinWindowAndResetsOnTimeoutOrOtherMessage() {
        var now = 10_000L
        val policy = SpeechCadencePolicy(repeatWindowMs = 5_000L, nowMs = { now })

        // First tap on msg-a starts at 1.0f
        assertEquals(SpeechCadencePolicy.NORMAL_RATE, policy.nextRateForStart("msg-a"), 0.001f)
        now += 1_000L
        policy.onPlaybackEnded("msg-a", SpeechCadencePolicy.NORMAL_RATE)

        // Repeat tap within 5000ms starts at 0.78f
        now += 2_000L
        assertEquals(SpeechCadencePolicy.SLOW_RATE, policy.nextRateForStart("msg-a"), 0.001f)

        // Stopping and immediately re-tapping toggles back 0.78f -> 1.0f
        now += 400L
        policy.onPlaybackEnded("msg-a", SpeechCadencePolicy.SLOW_RATE)
        now += 200L
        assertEquals(SpeechCadencePolicy.NORMAL_RATE, policy.nextRateForStart("msg-a"), 0.001f)

        // Tapping another message immediately resets to 1.0f
        now += 100L
        policy.onPlaybackEnded("msg-a", SpeechCadencePolicy.NORMAL_RATE)
        now += 300L
        assertEquals(SpeechCadencePolicy.NORMAL_RATE, policy.nextRateForStart("msg-b"), 0.001f)

        // Elapsed window beyond 5000ms resets back to 1.0f
        now += 500L
        policy.onPlaybackEnded("msg-b", SpeechCadencePolicy.NORMAL_RATE)
        now += 5_001L
        assertEquals(SpeechCadencePolicy.NORMAL_RATE, policy.nextRateForStart("msg-b"), 0.001f)

        // Explicit reset clears cadence immediately
        policy.nextRateForStart("msg-c")
        policy.onPlaybackEnded("msg-c", SpeechCadencePolicy.NORMAL_RATE)
        policy.reset()
        assertEquals(SpeechCadencePolicy.NORMAL_RATE, policy.nextRateForStart("msg-c"), 0.001f)
    }

    @Test
    fun voiceNoteSpeedPolicyCyclesDeterministicallyAndHidesWhenIdle() {
        assertEquals(listOf(1.0f, 0.75f, 1.5f), VoiceNoteSpeedPolicy.ORDERED_SPEEDS)
        assertEquals(0.75f, VoiceNoteSpeedPolicy.nextSpeed(1.0f), 0.001f)
        assertEquals(1.5f, VoiceNoteSpeedPolicy.nextSpeed(0.75f), 0.001f)
        assertEquals(1.0f, VoiceNoteSpeedPolicy.nextSpeed(1.5f), 0.001f)

        assertEquals("1×", VoiceNoteSpeedPolicy.label(1.0f))
        assertEquals("0.75×", VoiceNoteSpeedPolicy.label(0.75f))
        assertEquals("1.5×", VoiceNoteSpeedPolicy.label(1.5f))

        assertFalse(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = false, isPaused = false))
        assertTrue(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = true, isPaused = false))
        assertTrue(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = false, isPaused = true))
    }

    @Test
    fun ambientChromeLocaleResolvesTargetHintsOnlyInDeepModeWithCleanFallbacks() {
        val expected =
            mapOf(
                "es" to "Mensaje",
                "es-MX" to "Mensaje",
                "fr" to "Message",
                "ja" to "メッセージ",
                "de" to "Nachricht",
                "ko" to "메시지",
                "zh" to "消息",
                "zh-TW" to "訊息",
                "zh-Hant-HK" to "訊息",
                "ar" to "رسالة",
                "sw" to "Ujumbe",
                "ru" to "Сообщение",
                "pt" to "Mensagem",
                "pt-BR" to "Mensagem",
                "it" to "Messaggio",
                "te" to "సందేశం",
            )
        for ((tag, hint) in expected) {
            assertEquals(
                "Deep hint mismatch for $tag",
                hint,
                AmbientChromeLocale.composerPlaceholder(tag),
            )
            assertEquals(
                hint,
                AmbientChromeLocale.resolveComposerPlaceholder(
                    targetLanguage = tag,
                    isDeepMode = true,
                    fallback = "Message",
                ),
            )
            assertEquals(
                "Message",
                AmbientChromeLocale.resolveComposerPlaceholder(
                    targetLanguage = tag,
                    isDeepMode = false,
                    fallback = "Message",
                ),
            )
        }
        assertNull(AmbientChromeLocale.composerPlaceholder("zz-ZZ"))
        assertEquals(
            "Fallback",
            AmbientChromeLocale.resolveComposerPlaceholder(
                targetLanguage = "zz-ZZ",
                isDeepMode = true,
                fallback = "Fallback",
            ),
        )
    }

    @Test
    fun spacedExposureScorerPeaksAtOneThreeSevenDaysAndGraduatesFamiliarWords() {
        val now = 20L * SpacedExposureScorer.DAY_MS

        val boost1d =
            SpacedExposureScorer.exposureBoost(now - 1L * SpacedExposureScorer.DAY_MS, now)
        val boostHalfD =
            SpacedExposureScorer.exposureBoost(now - SpacedExposureScorer.DAY_MS / 2, now)
        val boost3d =
            SpacedExposureScorer.exposureBoost(now - 3L * SpacedExposureScorer.DAY_MS, now)
        val boost2d =
            SpacedExposureScorer.exposureBoost(now - 2L * SpacedExposureScorer.DAY_MS, now)
        val boost7d =
            SpacedExposureScorer.exposureBoost(now - 7L * SpacedExposureScorer.DAY_MS, now)
        val boost5d =
            SpacedExposureScorer.exposureBoost(now - 5L * SpacedExposureScorer.DAY_MS, now)
        val boost14d =
            SpacedExposureScorer.exposureBoost(now - 14L * SpacedExposureScorer.DAY_MS, now)

        assertTrue("Expected 1d ($boost1d) > 0.5d ($boostHalfD)", boost1d > boostHalfD)
        assertTrue("Expected 3d ($boost3d) > 2d ($boost2d)", boost3d > boost2d)
        assertTrue("Expected 7d ($boost7d) > 5d ($boost5d)", boost7d > boost5d)
        assertTrue("Expected 7d ($boost7d) > 14d ($boost14d)", boost7d > boost14d)
        assertEquals(0.0, boost14d, 0.001)

        assertFalse(SpacedExposureScorer.isFamiliarityGraduated(4))
        assertTrue(SpacedExposureScorer.isFamiliarityGraduated(5))
        assertTrue(SpacedExposureScorer.shouldShowAutomaticReading(4))
        assertFalse(SpacedExposureScorer.shouldShowAutomaticReading(5))
        assertEquals(
            SpacedExposureScorer.ACTIVE_HIGHLIGHT_ALPHA,
            SpacedExposureScorer.highlightAlpha(4),
            0.001f,
        )
        assertEquals(
            SpacedExposureScorer.GRADUATED_HIGHLIGHT_ALPHA,
            SpacedExposureScorer.highlightAlpha(5),
            0.001f,
        )

        val candidates = listOf("morning", "coffee", "station", "walk")
        val encounters =
            mapOf(
                "coffee" to
                    VocabEncounter(
                        count = 1,
                        lastEncounteredAtMs = now - SpacedExposureScorer.DAY_MS,
                    )
            )
        assertEquals(
            listOf("station", "walk", "morning", "coffee"),
            SpacedExposureScorer.prioritizeCandidates(
                candidates = candidates,
                nowMs = now,
                baseStartIndex = 2,
                encounterFor = { null },
            ),
        )
        assertEquals(
            "coffee",
            SpacedExposureScorer.prioritizeCandidates(
                    candidates = candidates,
                    nowMs = now,
                    baseStartIndex = 2,
                    encounterFor = { encounters[it] },
                )
                .first(),
        )
    }

    @Test
    fun bilingualSearchMatcherStripsLatinAndArabicMarksWhilePreservingJapaneseKana() {
        assertTrue(BilingualSearchMatcher.matches("cafe", "I love Café con leche"))
        assertTrue(BilingualSearchMatcher.matches("manana", "Nos vemos mañana por la tarde"))
        assertTrue(BilingualSearchMatcher.matches("cafe mañana", "Drink coffee", "Café mañana"))
        assertTrue(BilingualSearchMatcher.matches("كتب", "هو كَتَبَ رسالة"))

        // Preserve Japanese dakuten distinction (が vs か)
        assertTrue(BilingualSearchMatcher.matches("がっこう", "今日はがっこうに行く"))
        assertFalse(BilingualSearchMatcher.matches("かっこう", "今日はがっこうに行く"))
    }

    @Test
    fun genAiPromptBypassesShortUtterancesFramesToneAndRejectsLocalizedChatter() {
        // <= 2-word & short no-space utterances skip Tier 0 Gemini Nano cleanly
        for (shortText in listOf("ok", "omw", "got it", "hi!", "いいえ", "好的", "123 ok")) {
            assertFalse(
                "Expected short utterance bypass for '$shortText'",
                GenAiTranslationPrompt.isEligibleInput(shortText, "en", "es"),
            )
        }
        assertTrue(GenAiTranslationPrompt.isEligibleInput("See you tomorrow!", "en", "es"))
        assertTrue(GenAiTranslationPrompt.isEligibleInput("今日はありがとうございます", "ja", "en"))

        val prompt = GenAiTranslationPrompt.buildSentencePrompt("See you at five", "en", "es")
        assertTrue(prompt.contains("casual message between friends"))
        assertTrue(prompt.contains("natural, conversational Spanish"))
        assertTrue(prompt.contains("<msg>\nSee you at five\n</msg>"))

        val original = "Meet me outside the station"
        val masked = GenAiTranslationPrompt.maskTechnicalLiterals(original)
        val localizedChatter =
            listOf(
                "¡Claro! Nos vemos fuera de la estación",
                "La traducción al español: Nos vemos fuera",
                "Bien sûr, retrouvons-nous devant la gare",
                "Voici la traduction : Retrouvons-nous devant la gare",
                "Gerne, wir treffen uns vor dem Bahnhof",
                "Die Übersetzung ins Deutsche: Wir treffen uns",
            )
        for (bad in localizedChatter) {
            val target =
                if (
                    bad.contains("gare") || bad.contains("français") || bad.contains("traduction")
                ) {
                    "fr"
                } else if (bad.contains("Bahnhof") || bad.contains("Übersetzung")) {
                    "de"
                } else {
                    "es"
                }
            assertNull(
                "Expected localized chatter rejection for: $bad",
                GenAiTranslationPrompt.validateAndRestoreSentence(
                    bad,
                    original,
                    masked,
                    "en",
                    target,
                ),
            )
        }

        // Authentic affirmative translation stays permitted when source started with an affirmative
        val srcAffirmative = "Sure, meet me outside the station"
        val maskedAffirmative = GenAiTranslationPrompt.maskTechnicalLiterals(srcAffirmative)
        assertNotNull(
            GenAiTranslationPrompt.validateAndRestoreSentence(
                rawOutput = "¡Claro! Nos vemos fuera de la estación",
                originalText = srcAffirmative,
                masked = maskedAffirmative,
                sourceLanguage = "en",
                targetLanguage = "es",
            )
        )
    }
}
