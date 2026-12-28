package co.fallsoft.vipi.chat

import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.app.SpatialAuthTier
import co.fallsoft.vipi.app.SpatialFloor
import co.fallsoft.vipi.app.SpatialShellCoordinator
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.ui.VipiPalettes
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the Floor `0` Home Horizon-as-Header policy invariants and global-language-picker
 * removal alongside live `SpatialShellCoordinator` bidirectional vertical ascent (`0 -> +0.5 -> +1`
 * and back `1 -> 0.5 -> 0`).
 */
class HomeHorizonHeaderPolicyUnitTest {

    @Test
    fun `global practice language picker is removed from Home and Settings`() {
        assertFalse(HomeHorizonHeaderPolicy.SHOW_GLOBAL_LANGUAGE_PICKER)
        assertFalse(HomeHorizonHeaderPolicy.shouldShowGlobalLanguagePicker())
        assertFalse(HomeHorizonHeaderPolicy.shouldShowSettingsGlobalLanguageValue())
    }

    @Test
    fun `full-bleed Home Horizon header is active only in normal Floor 0 mode`() {
        assertTrue(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive = false,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive = true,
                searchActive = true,
                selectMode = false,
            )
        )
        assertFalse(
            HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
                spatialActive = true,
                searchActive = false,
                selectMode = true,
            )
        )
    }

    @Test
    fun `floating top pill taps never leak into Horizon expansion`() {
        assertFalse(HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome = true))
        assertTrue(HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome = false))
    }

    @Test
    fun `status bar header polarity adapts to bright daytime light mode vs dark skies and landscape`() {
        // Light Mode daytime portrait (pale mint #D7E5E3, lum ~0.76) uses dark icons with zero
        // darkening scrim so status-bar contrast clears WCAG cleanly.
        assertFalse(
            HomeHorizonHeaderPolicy.shouldUseDarkStatusBarHeader(
                darkTheme = false,
                skyZenithLuminance = 0.76f,
                isLandscape = false,
            )
        )
        assertEquals(0f, HomeHorizonHeaderPolicy.topScrimAlpha(isDarkHeader = false), 0f)

        // Dark Mode, dusk/dawn/night skies, or landscape (buildings behind status bar flanks) use
        // light icons with the subtle top atmospheric scrim.
        assertTrue(
            HomeHorizonHeaderPolicy.shouldUseDarkStatusBarHeader(
                darkTheme = true,
                skyZenithLuminance = 0.76f,
                isLandscape = false,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldUseDarkStatusBarHeader(
                darkTheme = false,
                skyZenithLuminance = 0.13f,
                isLandscape = false,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldUseDarkStatusBarHeader(
                darkTheme = false,
                skyZenithLuminance = 0.76f,
                isLandscape = true,
            )
        )
        assertEquals(
            HomeHorizonHeaderPolicy.HEADER_SCRIM_TOP_ALPHA,
            HomeHorizonHeaderPolicy.topScrimAlpha(isDarkHeader = true),
            0f,
        )
    }

    @Test
    fun `light theme resolves to dark omnibar colors when app appearance is dark`() {
        val light = MeSpaceAppTheme.GUAVA_CREAM.resolvedForAppearance(darkMode = false)
        assertFalse(light.isDark)
        assertTrue(light.surface.luminance() > 0.8f)

        val darkFallback = MeSpaceAppTheme.GUAVA_CREAM.resolvedForAppearance(darkMode = true)
        assertTrue(darkFallback.isDark)
        assertTrue(darkFallback.surface.luminance() < 0.1f)
        assertTrue(darkFallback.ink.luminance() > 0.7f)

        val darkPalette =
            MeSpaceAppTheme.GUAVA_CREAM.resolvedForAppearance(
                darkMode = true,
                palette = VipiPalettes.Dark,
            )
        assertTrue(darkPalette.isDark)
        assertEquals(VipiPalettes.Dark.surface, darkPalette.surface)
        assertEquals(VipiPalettes.Dark.ink, darkPalette.ink)
        assertEquals(VipiPalettes.Dark.separator, darkPalette.separator)
        assertTrue(darkPalette.surface.luminance() < 0.1f)
        assertTrue(darkPalette.ink.luminance() > 0.7f)
    }

    @Test
    fun `spatial Omnibar search active ignores stale searchOpen when query is cleared`() {
        // Stale searchOpen=true left behind after leaving Floor 0 with text and clearing on return
        assertFalse(
            HomeHorizonHeaderPolicy.isSearchActive(
                spatialActive = true,
                searchOpen = true,
                searchQuery = "",
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.isSearchActive(
                spatialActive = true,
                searchOpen = false,
                searchQuery = "arjun",
            )
        )
        // Non-spatial fallback header keeps explicit toggle control
        assertTrue(
            HomeHorizonHeaderPolicy.isSearchActive(
                spatialActive = false,
                searchOpen = true,
                searchQuery = "",
            )
        )
        assertFalse(
            HomeHorizonHeaderPolicy.isSearchActive(
                spatialActive = false,
                searchOpen = false,
                searchQuery = "",
            )
        )
    }

    @Test
    fun `fallback search header hides only in compact landscape spatial search with IME visible`() {
        assertFalse(
            HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
                spatialActive = true,
                searchActive = true,
                compactLandscape = true,
                imeVisible = true,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
                spatialActive = true,
                searchActive = true,
                compactLandscape = false,
                imeVisible = true,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
                spatialActive = true,
                searchActive = true,
                compactLandscape = true,
                imeVisible = false,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
                spatialActive = false,
                searchActive = true,
                compactLandscape = true,
                imeVisible = true,
            )
        )
        assertTrue(
            HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
                spatialActive = true,
                searchActive = false,
                compactLandscape = true,
                imeVisible = true,
            )
        )
    }

    @Test
    fun `pulling down on full-bleed Home Horizon header ascends 0 to 0_5 to 1 and back cleanly`() {
        val tempDir = Files.createTempDirectory("vipi-home-horizon-test").toFile()
        try {
            val prefs = InMemoryPrefs()
            val zone = ZoneId.of("UTC")
            val meStore =
                MeSpaceStore(
                    noBackupFilesDir = tempDir,
                    prefs = prefs,
                    knownLanguage = "en",
                    targetLanguage = "es",
                    clockMs = { 1_798_200_000_000L },
                )
            val aloneStore =
                AloneTimeLocalStore(
                    noBackupFilesDir = tempDir,
                    prefs = prefs,
                    selfPeerId = "self-user",
                    zoneIdProvider = { zone },
                    clockMs = { 1_798_200_000_000L },
                )
            val mirrorVault =
                MirrorLocalVault(
                    vaultRootDir = File(tempDir, "MirrorVaultV1"),
                    giftExportCacheDir = File(tempDir, "MirrorGiftExports"),
                )
            val broadcastsStore =
                BroadcastsLocalStore(
                    noBackupFilesDir = tempDir,
                    prefs = prefs,
                    selfUserId = "self-user",
                    selfDisplayName = "You",
                    zoneIdProvider = { zone },
                    clockMs = { 1_798_200_000_000L },
                )
            val coordinator =
                SpatialShellCoordinator(
                    meStore = meStore,
                    aloneTimeStore = aloneStore,
                    mirrorVault = mirrorVault,
                    broadcastsStore = broadcastsStore,
                    initialAuthTier = SpatialAuthTier.FULL_ACCOUNT,
                )

            assertEquals(SpatialFloor.ZERO_CHATS, coordinator.currentFloor)
            coordinator.onTopPullChanged(pullDistancePt = 110, gestureStartedAtTop = true)
            assertTrue(coordinator.horizonExpandFraction > 0.3f)
            assertTrue(
                coordinator.onVerticalPullRelease(
                    pullDistancePt = 110,
                    flingVelocityPtPerSec = 330,
                    gestureStartedAtTop = true,
                    riverScrollOffsetPt = 0,
                    reduceMotion = false,
                )
            )
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, coordinator.currentFloor)

            assertTrue(
                coordinator.onVerticalPullRelease(
                    pullDistancePt = 180,
                    flingVelocityPtPerSec = 540,
                    gestureStartedAtTop = true,
                    riverScrollOffsetPt = 0,
                    reduceMotion = false,
                )
            )
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, coordinator.currentFloor)

            coordinator.stepDownFromBroadcasts()
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, coordinator.currentFloor)
            coordinator.jumpToChats()
            assertEquals(SpatialFloor.ZERO_CHATS, coordinator.currentFloor)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `pull state tracker resets to 0dp when reversing pull past zero instead of freezing`() {
        val tracker = HomeHorizonHeaderPolicy.PullStateTracker()
        val density = 3f

        // Initial upward drag (before any positive pull) is ignored and never builds negative debt.
        assertEquals(null, tracker.onDragDelta(-24f, density))
        assertEquals(0f, tracker.pullPx, 0f)
        assertFalse(tracker.hadPositivePull)

        // Pull down +90px -> emits 30dp.
        assertEquals(30, tracker.onDragDelta(90f, density))
        assertTrue(tracker.hadPositivePull)

        // Partial reverse -30px -> emits 20dp.
        assertEquals(20, tracker.onDragDelta(-30f, density))
        assertTrue(tracker.hadPositivePull)

        // Reverse past 0 (-75px -> -15px) -> clamps to 0px, emits 0 ONCE, clears flag.
        assertEquals(0, tracker.onDragDelta(-75f, density))
        assertEquals(0f, tracker.pullPx, 0f)
        assertFalse(tracker.hadPositivePull)

        // Continuing upward emits null and does not accumulate negative dead-zone.
        assertEquals(null, tracker.onDragDelta(-40f, density))
        assertEquals(0f, tracker.pullPx, 0f)

        // Immediate pull down +18px responds immediately with 6dp.
        assertEquals(6, tracker.onDragDelta(18f, density))
        assertTrue(tracker.hadPositivePull)

        // Exact zero crossing (-18px) also emits 0 cleanly.
        assertEquals(0, tracker.onDragDelta(-18f, density))
        assertFalse(tracker.hadPositivePull)
    }

    private class InMemoryPrefs : android.content.SharedPreferences {
        private val map = java.util.concurrent.ConcurrentHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)

        override fun getString(key: String?, defValue: String?): String? =
            (map[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (map[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (map[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (map[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = map.containsKey(key)

        override fun edit(): android.content.SharedPreferences.Editor =
            object : android.content.SharedPreferences.Editor {
                private val pending = HashMap<String, Any?>()
                private var clear = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) pending[key] = values?.toSet()
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) pending[key] = value
                }

                override fun remove(key: String?) = apply { if (key != null) pending[key] = null }

                override fun clear() = apply { clear = true }

                override fun commit(): Boolean {
                    if (clear) map.clear()
                    for ((k, v) in pending) {
                        if (v == null) map.remove(k) else map[k] = v
                    }
                    return true
                }

                override fun apply() {
                    commit()
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
