package co.fallsoft.vipi.app

import android.content.SharedPreferences
import co.fallsoft.vipi.horizon.HorizonLampGesturePolicy
import co.fallsoft.vipi.horizon.PlaceStudioVibe
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.OnboardingFriendExchange
import co.fallsoft.vipi.immersion.savedImmersionMode
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave1AUxUnitTest {
    @Test
    fun savedImmersionModeDefaultsToFullMessagesAndRespectsExplicitChoice() {
        val emptyPrefs = InMemorySharedPreferences()
        assertEquals(ImmersionMode.FULL_MESSAGES, savedImmersionMode(emptyPrefs))

        val shallowPrefs =
            InMemorySharedPreferences(mutableMapOf("immersionMode" to ImmersionMode.NEW_WORD.name))
        assertEquals(ImmersionMode.NEW_WORD, savedImmersionMode(shallowPrefs))

        val bogusPrefs = InMemorySharedPreferences(mutableMapOf("immersionMode" to "NOT_A_MODE"))
        assertEquals(ImmersionMode.FULL_MESSAGES, savedImmersionMode(bogusPrefs))
    }

    @Test
    fun horizonLampGesturePolicyDiscriminatesQuickTapFromHorizontalDrag() {
        val slop = 18f
        assertFalse(HorizonLampGesturePolicy.shouldStartHorizontalDrag(10f, 2f, slop))
        assertFalse(HorizonLampGesturePolicy.shouldStartHorizontalDrag(22f, 30f, slop))
        assertTrue(HorizonLampGesturePolicy.shouldStartHorizontalDrag(24f, 6f, slop))
        assertTrue(HorizonLampGesturePolicy.shouldStartHorizontalDrag(-24f, 8f, slop))

        assertEquals(
            HorizonLampGesturePolicy.GestureOutcome.QUICK_TAP,
            HorizonLampGesturePolicy.classifyRelease(
                startedDrag = false,
                totalDistancePx = 8f,
                touchSlopPx = slop,
            ),
        )
        assertEquals(
            HorizonLampGesturePolicy.GestureOutcome.HORIZONTAL_DRAG,
            HorizonLampGesturePolicy.classifyRelease(
                startedDrag = true,
                totalDistancePx = 40f,
                touchSlopPx = slop,
            ),
        )
        assertEquals(
            HorizonLampGesturePolicy.GestureOutcome.NONE,
            HorizonLampGesturePolicy.classifyRelease(
                startedDrag = false,
                totalDistancePx = 32f,
                touchSlopPx = slop,
            ),
        )
    }

    @Test
    fun placeStudioVibesRoundTripThroughHorizonRhythmConfig() {
        val base = MeHorizonRhythmConfig()
        for (vibe in PlaceStudioVibe.entries) {
            val updated = vibe.applyTo(base)
            assertEquals(vibe, PlaceStudioVibe.fromConfig(updated))
        }
    }

    @Test
    fun onboardingFriendExchangeContainsEveryHighlightSubstring() {
        val codes =
            listOf(
                "en",
                "es",
                "fr",
                "de",
                "it",
                "pt",
                "ja",
                "ko",
                "zh",
                "ar",
                "sw",
                "ru",
                "hi",
                "nl",
                "tr",
                "pl",
                "vi",
                "id",
                "sv",
                "no",
                "nb",
                "th",
            )
        for (code in codes) {
            val line = OnboardingFriendExchange.lineFor(code)
            assertNotNull("Missing exchange for $code", line)
            assertTrue(
                "Highlight missing in text for $code: ${line!!.highlight}",
                line.text.contains(line.highlight),
            )
            assertTrue("Blank reply for $code", line.reply.isNotBlank())
            assertFalse(
                "Weak cafe phrase leaked into $code",
                line.text.contains("Coffee tomorrow?"),
            )
        }
    }

    private class InMemorySharedPreferences(
        private val data: MutableMap<String, Any?> = mutableMapOf()
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = defValues

        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = error("unused")

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
