package co.fallsoft.vipi

import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.chat.CallHangupCrimson
import co.fallsoft.vipi.chat.computeConversationHeaderLayout
import co.fallsoft.vipi.chat.formatTripDateRange
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.OverlayAppearance
import co.fallsoft.vipi.immersion.OverlayRenderStyle
import co.fallsoft.vipi.immersion.PhotoOverlayChromeAccent
import co.fallsoft.vipi.immersion.PronunciationAudioAttribution
import co.fallsoft.vipi.immersion.computeOcrOverlayFontSp
import co.fallsoft.vipi.immersion.formatPackBytes
import co.fallsoft.vipi.immersion.resolveOcrBackdropColor
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.materialColors
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UxAuditRegressionUnitTest {

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = maxOf(a.luminance().toDouble(), b.luminance().toDouble())
        val l2 = minOf(a.luminance().toDouble(), b.luminance().toDouble())
        return (l1 + 0.05) / (l2 + 0.05)
    }

    @Test
    fun p0_1_pronunciationModePillMeetsWcgAaaContrastAcrossAllPalettes() {
        val palettes =
            listOf(
                "Light" to VipiPalettes.Light,
                "Dark" to VipiPalettes.Dark,
                "IncreasedContrastLight" to VipiPalettes.IncreasedContrastLight,
                "IncreasedContrastDark" to VipiPalettes.IncreasedContrastDark,
            )
        for ((name, palette) in palettes) {
            val ratio = contrastRatio(palette.spokenFill, palette.spokenInk)
            assertTrue(
                "$name spokenFill/spokenInk contrast ($ratio) must exceed WCAG AAA 7.0",
                ratio >= 7.0,
            )
        }
    }

    @Test
    fun p0_2_materialColorsNeverCollideErrorContainerWithSurface() {
        val schemes =
            listOf(
                "Light" to VipiPalettes.Light.materialColors(dark = false),
                "Dark" to VipiPalettes.Dark.materialColors(dark = true),
                "IncreasedContrastLight" to
                    VipiPalettes.IncreasedContrastLight.materialColors(dark = false),
                "IncreasedContrastDark" to
                    VipiPalettes.IncreasedContrastDark.materialColors(dark = true),
            )
        for ((name, colors) in schemes) {
            assertNotEquals(
                "$name errorContainer must be distinct from surface",
                colors.surface,
                colors.errorContainer,
            )
            assertNotEquals(
                "$name errorContainer must be distinct from surfaceContainerLow",
                colors.surfaceContainerLow,
                colors.errorContainer,
            )
            assertEquals(
                "$name contentColorFor(surface) must resolve to onSurface",
                colors.onSurface,
                colors.contentColorFor(colors.surface),
            )
            assertEquals(
                "$name contentColorFor(surfaceContainerLow) must resolve to onSurface",
                colors.onSurface,
                colors.contentColorFor(colors.surfaceContainerLow),
            )
            assertEquals(
                "$name contentColorFor(errorContainer) must resolve to onErrorContainer",
                colors.onErrorContainer,
                colors.contentColorFor(colors.errorContainer),
            )
            val errRatio = contrastRatio(colors.errorContainer, colors.onErrorContainer)
            assertTrue(
                "$name errorContainer/onErrorContainer contrast ($errRatio) must meet WCAG AA",
                errRatio >= 4.5,
            )
        }
    }

    @Test
    fun p0_4_and_p1_1_conversationHeaderPreventsCrushedNamesWhileKeeping320dpCompact() {
        // 200-member Group chat on Pixel 6 (411dp) with Groups + overflow buttons (count=2)
        val groupLayout =
            computeConversationHeaderLayout(
                maxWidthDp = 411f,
                nameWidthDp = 320f,
                nameFontSizeDp = 22f,
                streak = 0,
                streakWidthDp = 0f,
                fullActionWidthDp = 295f,
                iconActionWidthDp = 162f,
                hasCallButton = false,
                overflowActionCount = 2,
            )
        assertTrue("Group header must move controls to secondRow", groupLayout.secondRow)
        assertTrue(
            "Group title must receive generous width (was ${groupLayout.availableIdentityWidthDp}dp)",
            groupLayout.availableIdentityWidthDp >= 200f,
        )

        // 1:1 chat on Pixel 6 (403dp) with Sofía Mendoza + streak=9 + Call button
        val directLayout =
            computeConversationHeaderLayout(
                maxWidthDp = 403f,
                nameWidthDp = 148f,
                nameFontSizeDp = 22f,
                streak = 9,
                streakWidthDp = 56f,
                fullActionWidthDp = 195f,
                iconActionWidthDp = 100f,
                hasCallButton = true,
                overflowActionCount = 1,
            )
        assertTrue(
            "1:1 header with streak + call must move controls to secondRow",
            directLayout.secondRow,
        )
        assertTrue(
            "1:1 peer name must fit comfortably (was ${directLayout.availableIdentityWidthDp}dp)",
            directLayout.availableIdentityWidthDp >= 150f,
        )

        // 320dp small phone without call button or streak stays compact on one row
        val compact320 =
            computeConversationHeaderLayout(
                maxWidthDp = 320f,
                nameWidthDp = 240f,
                nameFontSizeDp = 22f,
                streak = 0,
                streakWidthDp = 0f,
                fullActionWidthDp = 295f,
                iconActionWidthDp = 162f,
                hasCallButton = false,
                overflowActionCount = 1,
            )
        assertFalse(
            "320dp header without callButton/streak keeps compact controls on single row",
            compact320.secondRow,
        )
    }

    @Test
    fun p0_5_photoOcrFontSpAndOpaqueBackdropAndDarkChromeContrast() {
        // 64px headline on Pixel 6 (2.625 density) must scale to ~24.4sp, NOT clamp raw px to 34px
        // (~13sp)
        val headlineSp = computeOcrOverlayFontSp(rawPx = 64f, scaledDensity = 2.625f)
        assertTrue("Headline OCR text ($headlineSp sp) must exceed 20sp", headlineSp in 23f..26f)
        assertEquals(11f, computeOcrOverlayFontSp(rawPx = 12f, scaledDensity = 2.625f), 0.01f)
        assertEquals(34f, computeOcrOverlayFontSp(rawPx = 220f, scaledDensity = 2.625f), 0.01f)

        // Matched backdrop card must render fully opaque (alpha = 1f) to prevent source
        // bleed-through
        val matched =
            OverlayAppearance(
                style = OverlayRenderStyle.IN_PLACE_MATCHED_CARD,
                backdropArgb = 0xF0FFF8EF.toInt(),
                inkArgb = 0xFF141418.toInt(),
                contrastRatio = 15.0f,
            )
        assertEquals(1.0f, resolveOcrBackdropColor(matched).alpha, 0.001f)

        // Dark photo viewer pill accent must meet high contrast against dark #1A1A20 pill
        val pillContrast = contrastRatio(PhotoOverlayChromeAccent, Color(0xFF1A1A20))
        assertTrue(
            "Photo viewer active pill accent contrast ($pillContrast) must be >= 7.0",
            pillContrast >= 7.0,
        )
    }

    @Test
    fun p1_9_callHangupCrimsonMeetsHighContrastWithWhiteIcon() {
        val ratio = contrastRatio(CallHangupCrimson, Color.White)
        assertTrue("Call hangup red vs white icon contrast ($ratio) must be >= 5.5", ratio >= 5.5)
    }

    @Test
    fun p1_4_and_p1_12_pronunciationSizeFormattingAndCorpusLabels() {
        assertEquals("6.5\u00A0MB", formatPackBytes(6_781_128L, nonBreakingSpace = true))
        assertEquals(
            "Lingua Libre / WikIPA",
            NativePronunciationStore.formatPronunciationCorpusSource("lingualibre_wikipa"),
        )
        assertEquals(
            "Common Voice / FLEURS (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource("cv_extracted"),
        )
        assertEquals(
            "Google FLEURS (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource(
                "cv_extracted",
                license = VpackLicense.CC_BY_4_0,
            ),
        )
        assertEquals(
            "Mozilla Common Voice (Word-Extracted)",
            NativePronunciationStore.formatPronunciationCorpusSource(
                "cv_extracted",
                license = VpackLicense.CC0_1_0,
            ),
        )
        assertEquals(
            "Wikimedia Commons",
            NativePronunciationStore.formatPronunciationCorpusSource("commons_studio"),
        )
        assertEquals(
            "Shtooka",
            NativePronunciationStore.formatPronunciationCorpusSource("shtooka_swac"),
        )
        assertEquals(
            "Wiktionary / Wikimedia Commons",
            NativePronunciationStore.formatPronunciationCorpusSource("wikipa"),
        )
        val notices =
            NativePronunciationStore.formatAudioAttributionNotice(
                listOf(
                    PronunciationAudioAttribution(
                        language = "es",
                        packKind = VpackPackKind.BUCKET,
                        speakerName = "AdrianAbdulBaha",
                        source = "lingualibre_wikipa",
                        baseUrl = "https://lingualibre.org",
                        license = VpackLicense.CC_BY_SA_4_0,
                    )
                )
            )
        val joined = notices.joinToString("\n")
        assertTrue(joined.contains("Lingua Libre / WikIPA"))
        assertTrue(joined.contains("cached rare-word audio"))
        assertFalse(joined.contains("lingualibre_wikipa"))
        assertFalse(joined.contains("cached privacy buckets"))
    }

    @Test
    fun p2_1_genericAccentCollapsesToHumanWhileRegionalSubtagPersists() {
        fun decision(mode: PronunciationPlaybackMode, accent: String?, alt: Boolean = false) =
            PronunciationCycleDecision(
                mode = mode,
                stepIndex = 0,
                totalSteps = 1,
                playbackRate = mode.playbackRate,
                usesWholePhraseClip = false,
                preferAlternateAccent = alt,
                badgeKey = mode.badgeKey,
                accentLabel = accent,
                speakerLabel = null,
            )

        assertEquals(
            "Human",
            HumanPronunciationBridge.formatDefaultModeLabel(
                decision(PronunciationPlaybackMode.HUMAN_WORDS_NORMAL, "es")
            ),
        )
        assertEquals(
            "Human · Slow",
            HumanPronunciationBridge.formatDefaultModeLabel(
                decision(PronunciationPlaybackMode.HUMAN_SLOW, "es", alt = true)
            ),
        )
        assertEquals(
            "Human · Mexico",
            HumanPronunciationBridge.formatDefaultModeLabel(
                decision(PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL, "es-MX")
            ),
        )
        assertEquals(
            "Human · Slow · Spain",
            HumanPronunciationBridge.formatDefaultModeLabel(
                decision(PronunciationPlaybackMode.HUMAN_SLOW, "es-ES", alt = true)
            ),
        )
    }

    @Test
    fun whisperPillPhraseKeepsShortTextAndTruncatesAtWordBoundary() {
        assertEquals(
            "Me encanta ese perro pequeño",
            co.fallsoft.vipi.immersion.wordSafeWhisperPhrase("Me encanta ese perro pequeño"),
        )
        val long = "Me encanta ese perro pequeño que corre feliz por el parque cada mañana temprana"
        val shortened = co.fallsoft.vipi.immersion.wordSafeWhisperPhrase(long)
        assertTrue(shortened.endsWith("…"))
        assertTrue(long.startsWith(shortened.removeSuffix("…") + " "))
    }

    @Test
    fun p2_6_tripDateRangeFormatsHumanReadably() {
        assertEquals(
            "May 14 – May 17",
            formatTripDateRange("2027-05-14", "2027-05-17", Locale.US),
        )
        assertEquals(
            "Dec 29, 2026 – Jan 3, 2027",
            formatTripDateRange("2026-12-29", "2027-01-03", Locale.US),
        )
        assertEquals(
            "May 14",
            formatTripDateRange("2027-05-14", "2027-05-14", Locale.US),
        )
    }
}
