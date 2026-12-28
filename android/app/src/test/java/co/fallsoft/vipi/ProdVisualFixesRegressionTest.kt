package co.fallsoft.vipi

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.LivingHorizonAnimationPolicy
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression invariants for P0/P1 production visual fixes:
 * - Seamless multi-biome horizontal cross-fade slice geometry (`20%` overlap, zero gaps)
 * - 14/14 Android locale parity with zero literal `%%` in unformatted `me_empty_welcome`
 * - Localized `Me` composer note placeholder and Broadcasts toolbar placeholder
 * - WCAG contrast invariants across light/dark `Me` themes
 */
class ProdVisualFixesRegressionTest {

    @Test
    fun multiBiomeSliceWindows_coverFullWidthWithSeamlessOverlap() {
        val totalWidth = 1000f
        for (count in 1..4) {
            val segW = totalWidth / count.toFloat()
            val windows =
                (0 until count).map { idx ->
                    HorizonFlattenedWorldPainter.computeMultiBiomeSliceWindow(
                        index = idx,
                        count = count,
                        totalWidthPx = totalWidth,
                        overlapFraction = 0.20f,
                    )
                }
            assertEquals(0f, windows.first().leftPx, 0.01f)
            assertFalse(windows.first().hasLeftFeather)
            assertEquals(totalWidth, windows.last().rightPx, 0.01f)

            for (idx in 1 until count) {
                val prev = windows[idx - 1]
                val curr = windows[idx]
                assertTrue("Slice $idx must cross-fade on left edge", curr.hasLeftFeather)
                val overlapWidth = prev.rightPx - curr.leftPx
                assertEquals(
                    "Adjacent biome slices must overlap by 20% of segment width",
                    segW * 0.20f,
                    overlapWidth,
                    0.5f,
                )
                assertEquals(curr.leftPx, curr.fadeInStartPx, 0.01f)
                assertEquals(prev.rightPx, curr.fadeInEndPx, 0.01f)
                val seamMid = idx * segW
                assertTrue(
                    "Seam midpoint must sit inside the cross-fade ramp",
                    seamMid > curr.fadeInStartPx && seamMid < curr.fadeInEndPx,
                )
            }
        }
    }

    @Test
    fun all14Locales_haveCleanPercentAndRequiredPlaceholders() {
        val resDir = resolveAndroidResDir()
        val expectedLocales =
            listOf(
                "values",
                "values-ar",
                "values-de",
                "values-es",
                "values-fr",
                "values-it",
                "values-ja",
                "values-ko",
                "values-pt",
                "values-pt-rBR",
                "values-pt-rPT",
                "values-sw",
                "values-zh",
                "values-zh-rTW",
            )
        val factory = DocumentBuilderFactory.newInstance()
        for (locale in expectedLocales) {
            val file = File(resDir, "$locale/strings.xml")
            assertTrue("Missing $locale/strings.xml", file.exists())
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val entries = HashMap<String, String>(nodes.length)
            var welcomeFormattedAttr: String? = null
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                val name = el.attributes?.getNamedItem("name")?.nodeValue ?: continue
                entries[name] = el.textContent ?: ""
                if (name == "me_empty_welcome") {
                    welcomeFormattedAttr = el.attributes?.getNamedItem("formatted")?.nodeValue
                }
            }
            val welcome = entries["me_empty_welcome"]
            assertTrue("Missing me_empty_welcome in $locale", !welcome.isNullOrBlank())
            assertEquals(
                "me_empty_welcome must declare formatted=\"false\" in $locale",
                "false",
                welcomeFormattedAttr,
            )
            assertFalse(
                "Unformatted me_empty_welcome must not contain literal %% in $locale: $welcome",
                welcome!!.contains("%%"),
            )
            val notePh = entries["me_composer_note_placeholder"]
            assertTrue("Missing me_composer_note_placeholder in $locale", !notePh.isNullOrBlank())
            val toolbarPh = entries["broadcasts_toolbar_placeholder"]
            assertTrue(
                "Missing broadcasts_toolbar_placeholder in $locale",
                !toolbarPh.isNullOrBlank(),
            )
            if (locale == "values") {
                assertFalse(
                    "English Me composer placeholder must not be Spanish",
                    notePh!!.contains("Escribe", ignoreCase = true),
                )
            }
            if (locale == "values-es") {
                assertTrue(
                    "Spanish Me composer placeholder should be localized in Spanish",
                    notePh!!.contains("Escribe", ignoreCase = true),
                )
            }
        }
    }

    @Test
    fun meThemes_maintainWcagContrastOnCanvasAndSurface() {
        for (theme in MeSpaceAppTheme.entries) {
            val c = theme.resolveColors(sanctuaryDesaturated = false)
            assertTrue(
                "${theme.name} ink/canvas contrast must be >= 4.5:1",
                wcagContrast(c.ink, c.canvas) >= 4.5,
            )
            assertTrue(
                "${theme.name} ink/surface contrast must be >= 4.5:1",
                wcagContrast(c.ink, c.surface) >= 4.5,
            )
            assertTrue(
                "${theme.name} secondaryInk/surface contrast must be >= 4.5:1",
                wcagContrast(c.secondaryInk, c.surface) >= 4.5,
            )
            assertTrue(
                "${theme.name} onAction/actionFill contrast must be >= 4.5:1",
                wcagContrast(c.onAction, c.actionFill) >= 4.5,
            )
        }
    }

    @Test
    fun livingHorizonAnimationPolicy_pausesWhenInactiveReducedOrRestingIdle() {
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = false,
                reduceMotion = false,
                isInteracting = true,
                inSettleWindow = true,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = true,
                isInteracting = true,
                inSettleWindow = true,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                inSettleWindow = false,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = true,
                inSettleWindow = false,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                inSettleWindow = true,
            )
        )
    }

    private fun wcagContrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun resolveAndroidResDir(): File {
        val candidates =
            listOf(
                File("src/main/res"),
                File("app/src/main/res"),
                File("android/app/src/main/res"),
            )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate android/app/src/main/res from ${File(".").absolutePath}")
    }
}
