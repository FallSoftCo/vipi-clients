package co.fallsoft.vipi.immersion

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArabicTypographyTest {
    @Test
    fun detectsArabicScriptUnicodeBlocksAndIgnoresLatinAndOtherScripts() {
        assertTrue(ArabicTypography.containsArabicScript("مرحبا"))
        assertTrue(ArabicTypography.containsArabicScript("سلام خوبی؟"))
        assertTrue(ArabicTypography.containsArabicScript("کافی کل؟"))
        assertTrue(ArabicTypography.containsArabicScript("ياخشىمۇسىز"))
        assertTrue(ArabicTypography.containsArabicScript("Coffee قَهْوَة tomorrow?"))
        assertTrue(ArabicTypography.containsArabicScript("\u0750")) // Arabic Supplement
        assertTrue(ArabicTypography.containsArabicScript("\u08A0")) // Arabic Extended-A
        assertTrue(ArabicTypography.containsArabicScript("\uFB50")) // Presentation Forms-A
        assertTrue(ArabicTypography.containsArabicScript("\uFE70")) // Presentation Forms-B

        assertFalse(ArabicTypography.containsArabicScript(""))
        assertFalse(ArabicTypography.containsArabicScript(null))
        assertFalse(ArabicTypography.containsArabicScript("Coffee tomorrow?"))
        assertFalse(ArabicTypography.containsArabicScript("qahwa ghadan?"))
        assertFalse(ArabicTypography.containsArabicScript("こんにちは"))
        assertFalse(ArabicTypography.containsArabicScript("שלום"))
    }

    @Test
    fun opticalFontScaleUsesExpectedFactorsAndKeepsReadingGuidesStandard() {
        assertEquals(1.25f, ArabicTypography.opticalFontScale("قَهْوَة غدًا؟", "ar"), 0.001f)
        assertEquals(1.25f, ArabicTypography.opticalFontScale("سلام", "fa"), 0.001f)
        assertEquals(1.25f, ArabicTypography.opticalFontScale("ياخشىمۇسىز", "ug"), 0.001f)
        assertEquals(1.28f, ArabicTypography.opticalFontScale("کل کافی؟", "ur"), 0.001f)

        // Reading guides & Latin translations stay at 1.0x even for Arabic-script target languages.
        assertEquals(1.0f, ArabicTypography.opticalFontScale("qahwa ghadan?", "ar"), 0.001f)
        assertEquals(1.0f, ArabicTypography.opticalFontScale("salaam", "fa"), 0.001f)
        assertEquals(1.0f, ArabicTypography.opticalFontScale("kal coffee?", "ur"), 0.001f)
        assertEquals(1.0f, ArabicTypography.opticalFontScale("Café demain ?", "fr"), 0.001f)
    }

    @Test
    fun maxOpticalFontScaleAndTextStylePreserveDynamicSpScalingAndHeadroom() {
        val faces = listOf("Coffee tomorrow?", "qahwa ghadan?", "قَهْوَة غَدًا؟")
        assertEquals(1.25f, ArabicTypography.maxOpticalFontScale(faces, "ar"), 0.001f)
        assertEquals(
            1.28f,
            ArabicTypography.maxOpticalFontScale(listOf("Coffee?", "کافی؟"), "ur"),
            0.001f,
        )

        val base = TextStyle(fontSize = 18.sp, lineHeight = 24.sp)
        assertEquals(base, ArabicTypography.scaledTextStyle(base, "qahwa", "ar"))

        val scaledAr = ArabicTypography.scaledTextStyle(base, "قَهْوَة", "ar")
        assertEquals(22.5f, scaledAr.fontSize.value, 0.01f)
        assertTrue(scaledAr.lineHeight.value > base.lineHeight.value * 1.2f)

        val scaledUr = ArabicTypography.scaledTextStyle(base, "کافی", "ur")
        assertEquals(23.04f, scaledUr.fontSize.value, 0.02f)
        assertTrue(scaledUr.lineHeight.value > scaledAr.lineHeight.value)

        val inlineMixed =
            ArabicTypography.inlineHeadroomStyle(base, "Coffee قَهْوَة tomorrow?", "ar")
        assertEquals(18f, inlineMixed.fontSize.value, 0.01f)
        assertTrue(inlineMixed.lineHeight.value > base.lineHeight.value)
    }

    @Test
    fun arabicScriptRangesStayWithinValidBounds() {
        val mixed = "Coffee قَهْوَة tomorrow غَدًا?"
        val ranges = ArabicTypography.arabicScriptRanges(mixed)
        assertEquals(2, ranges.size)
        for (range in ranges) {
            assertTrue(range.first >= 0 && range.last < mixed.length)
            assertTrue(range.first <= range.last)
        }
        assertEquals("قَهْوَة", mixed.substring(ranges[0]))
        assertEquals("غَدًا", mixed.substring(ranges[1]))
        assertTrue(ArabicTypography.arabicScriptRanges("Latin only").isEmpty())
    }
}
