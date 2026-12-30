package co.fallsoft.vipi

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeThemeCommandParser
import co.fallsoft.vipi.ui.ConversationWallpaper
import co.fallsoft.vipi.ui.MamboWallpaperPolicy
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.VipiThemeId
import co.fallsoft.vipi.ui.VipiThemePalettes
import co.fallsoft.vipi.ui.onOutgoing
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 9 verification suite covering full-spectrum themes (Light & Dark + Increased Contrast), WCAG
 * AA text & waveform contrast, exclusive Mambo swimming fish gating, paired wallpaper auto-sync,
 * independent wallpaper persistence across reload, and full account erasure reset.
 */
class Pre113Step9ThemeWallpaperUnitTest {

    @Test
    fun allThemesProduceDistinctFullSpectrumPalettesInLightAndDarkModes() {
        val themes = VipiThemeId.entries
        assertEquals(6, themes.size)
        for (dark in listOf(false, true)) {
            val modeLabel = if (dark) "dark" else "light"
            val resolved = themes.associateWith { VipiThemePalettes.resolve(it, dark = dark) }
            // Mambo stays byte-for-byte identical to the baseline VipiPalettes.
            assertEquals(
                if (dark) VipiPalettes.Dark else VipiPalettes.Light,
                resolved[VipiThemeId.MAMBO],
            )
            // Every pair of themes must differ across canvas, bubbles, accent, and waveforms.
            for (i in themes.indices) {
                for (j in i + 1 until themes.size) {
                    val a = resolved.getValue(themes[i])
                    val b = resolved.getValue(themes[j])
                    val pair = "${themes[i]} vs ${themes[j]} ($modeLabel)"
                    assertNotEquals("canvas must differ: $pair", a.canvas, b.canvas)
                    assertNotEquals("incoming must differ: $pair", a.incoming, b.incoming)
                    assertNotEquals("outgoing must differ: $pair", a.outgoing, b.outgoing)
                    assertNotEquals("action must differ: $pair", a.action, b.action)
                    assertNotEquals(
                        "waveformPlayed must differ: $pair",
                        a.waveformPlayed,
                        b.waveformPlayed,
                    )
                    assertNotEquals(
                        "outgoingWaveformPlayed must differ: $pair",
                        a.outgoingWaveformPlayed,
                        b.outgoingWaveformPlayed,
                    )
                }
            }
        }
    }

    @Test
    fun allThemesMeetWcagAaContrastOnBubblesHeadersAndWaveformsInAllModes() {
        for (themeId in VipiThemeId.entries) {
            for (dark in listOf(false, true)) {
                for (increased in listOf(false, true)) {
                    val label = "$themeId dark=$dark increased=$increased"
                    val p =
                        VipiThemePalettes.resolve(
                            themeId = themeId,
                            dark = dark,
                            increasedContrast = increased,
                        )
                    assertContrast(label, "ink/canvas", p.ink, p.canvas, 4.5)
                    assertContrast(label, "ink/surface", p.ink, p.surface, 4.5)
                    assertContrast(label, "secondary/surface", p.secondary, p.surface, 4.5)
                    assertContrast(label, "ink/incoming", p.ink, p.incoming, 4.5)
                    assertContrast(label, "secondary/incoming", p.secondary, p.incoming, 4.5)
                    assertContrast(label, "outgoingInk/outgoing", p.outgoingInk, p.outgoing, 4.5)
                    assertContrast(
                        label,
                        "outgoingSecondary/outgoing",
                        p.outgoingSecondary,
                        p.outgoing,
                        4.5,
                    )
                    assertContrast(label, "onAction/action", p.onAction, p.action, 4.5)
                    assertContrast(
                        label,
                        "practiceInk/practiceFill",
                        p.practiceInk,
                        p.practiceFill,
                        4.5,
                    )
                    assertContrast(label, "spokenInk/spokenFill", p.spokenInk, p.spokenFill, 4.5)
                    p.avatars.forEachIndexed { idx, avatarFill ->
                        assertContrast(
                            label,
                            "avatarInk/avatars[$idx]",
                            p.avatarInk,
                            avatarFill,
                            4.5,
                        )
                    }
                    assertContrast(
                        label,
                        "waveformPlayed/incoming",
                        p.waveformPlayed,
                        p.incoming,
                        3.0,
                    )
                    assertContrast(
                        label,
                        "outgoingWaveformPlayed/outgoing",
                        p.outgoingWaveformPlayed,
                        p.outgoing,
                        3.0,
                    )
                    // Verify onOutgoing() projects outgoing waveform tokens cleanly.
                    val out = p.onOutgoing()
                    assertEquals(p.outgoingWaveformPlayed, out.waveformPlayed)
                    assertEquals(p.outgoingWaveformUnplayed, out.waveformUnplayed)
                    // Polarity check: light canvases stay light, dark canvases stay dark.
                    if (dark) {
                        assertTrue("$label canvas should be dark", p.canvas.luminance() < 0.1f)
                    } else {
                        assertTrue("$label canvas should be light", p.canvas.luminance() > 0.7f)
                    }
                }
            }
        }
    }

    @Test
    fun mamboSwimmingFishBackdropIsStrictlyExclusiveToMamboWallpaper() {
        assertTrue(ConversationWallpaper.MAMBO.usesSwimmingFish)
        assertTrue(MamboWallpaperPolicy.usesMamboFishBackdrop(ConversationWallpaper.MAMBO))
        assertTrue(MamboWallpaperPolicy.usesMamboFishBackdrop(VipiThemeId.MAMBO, null))
        assertTrue(
            MamboWallpaperPolicy.usesMamboFishBackdrop(
                VipiThemeId.TERRACOTTA,
                ConversationWallpaper.MAMBO,
            )
        )

        // Every non-Mambo wallpaper must return false.
        val nonMamboWallpapers =
            ConversationWallpaper.entries.filter { it != ConversationWallpaper.MAMBO }
        assertEquals(6, nonMamboWallpapers.size)
        for (wallpaper in nonMamboWallpapers) {
            assertFalse(
                "Swimming fish must be disabled for $wallpaper",
                wallpaper.usesSwimmingFish,
            )
            assertFalse(
                "Policy must disable fish for $wallpaper",
                MamboWallpaperPolicy.usesMamboFishBackdrop(wallpaper),
            )
            assertFalse(
                "Mambo theme with $wallpaper override must disable fish",
                MamboWallpaperPolicy.usesMamboFishBackdrop(VipiThemeId.MAMBO, wallpaper),
            )
        }

        // Every non-Mambo theme with default wallpaper must return false.
        for (themeId in VipiThemeId.entries) {
            if (themeId == VipiThemeId.MAMBO) continue
            assertFalse(
                "Theme $themeId default wallpaper must not use swimming fish",
                MamboWallpaperPolicy.usesMamboFishBackdrop(themeId, null),
            )
        }
    }

    @Test
    fun themeSelectionUpdatesPairedWallpaperOverridePersistsAndResetsOnErasure() {
        val tempRoot = Files.createTempDirectory("vipi-step9-themes").toFile()
        try {
            val prefs = InMemoryPrefs()
            val store1 = MeSpaceStore(noBackupFilesDir = tempRoot, prefs = prefs)

            // Defaults: Mambo theme + Mambo fish wallpaper.
            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, store1.activeTheme)
            assertEquals(ConversationWallpaper.MAMBO, store1.activeWallpaper)
            assertNull(store1.wallpaperOverride)

            // Choosing a theme automatically updates paired wallpaper.
            store1.selectTheme(MeSpaceAppTheme.STUDIO_LINEN, nowMs = 1_000L)
            assertEquals(ConversationWallpaper.STUDIO_LINEN, store1.activeWallpaper)
            assertNull(store1.wallpaperOverride)

            // Choosing an independent wallpaper override persists in prefs + JSON across reload.
            store1.selectWallpaper(ConversationWallpaper.PLAIN)
            assertEquals(ConversationWallpaper.PLAIN, store1.wallpaperOverride)
            assertEquals(ConversationWallpaper.PLAIN, store1.activeWallpaper)

            val reloadedWithPrefs = MeSpaceStore(noBackupFilesDir = tempRoot, prefs = prefs)
            assertEquals(MeSpaceAppTheme.STUDIO_LINEN, reloadedWithPrefs.activeTheme)
            assertEquals(ConversationWallpaper.PLAIN, reloadedWithPrefs.wallpaperOverride)
            assertEquals(ConversationWallpaper.PLAIN, reloadedWithPrefs.activeWallpaper)

            // Reload without prefs falls back to JSON persistence cleanly.
            val reloadedJsonOnly = MeSpaceStore(noBackupFilesDir = tempRoot, prefs = null)
            assertEquals(MeSpaceAppTheme.STUDIO_LINEN, reloadedJsonOnly.activeTheme)
            assertEquals(ConversationWallpaper.PLAIN, reloadedJsonOnly.wallpaperOverride)

            // Selecting another theme clears the override and switches to that theme's paired
            // wallpaper.
            reloadedWithPrefs.selectThemeId(VipiThemeId.BOTANICAL_MATCHA, nowMs = 2_000L)
            assertEquals(MeSpaceAppTheme.BOTANICAL_MATCHA, reloadedWithPrefs.activeTheme)
            assertNull(reloadedWithPrefs.wallpaperOverride)
            assertEquals(ConversationWallpaper.BOTANICAL_MATCHA, reloadedWithPrefs.activeWallpaper)

            val reloadedAfterThemeSwitch = MeSpaceStore(noBackupFilesDir = tempRoot, prefs = prefs)
            assertEquals(MeSpaceAppTheme.BOTANICAL_MATCHA, reloadedAfterThemeSwitch.activeTheme)
            assertNull(reloadedAfterThemeSwitch.wallpaperOverride)
            assertEquals(
                ConversationWallpaper.BOTANICAL_MATCHA,
                reloadedAfterThemeSwitch.activeWallpaper,
            )

            // Setting an override back to the theme's paired default stores null override.
            reloadedAfterThemeSwitch.selectWallpaper(ConversationWallpaper.STARLIGHT)
            assertEquals(
                ConversationWallpaper.STARLIGHT,
                reloadedAfterThemeSwitch.wallpaperOverride,
            )
            reloadedAfterThemeSwitch.selectWallpaper(ConversationWallpaper.BOTANICAL_MATCHA)
            assertNull(reloadedAfterThemeSwitch.wallpaperOverride)

            // Account erasure wipes prefs, disk, and resets live state to Mambo default.
            reloadedAfterThemeSwitch.selectTheme(MeSpaceAppTheme.WARM_ESPRESSO, nowMs = 3_000L)
            reloadedAfterThemeSwitch.selectWallpaper(ConversationWallpaper.COASTAL)
            MeSpaceStore.clearForAccountDeletion(tempRoot, prefs)

            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, reloadedAfterThemeSwitch.activeTheme)
            assertNull(reloadedAfterThemeSwitch.wallpaperOverride)
            assertEquals(ConversationWallpaper.MAMBO, reloadedAfterThemeSwitch.activeWallpaper)
            assertTrue(prefs.all.isEmpty())
            assertFalse(File(tempRoot, MeSpaceStore.DIR_NAME).exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun themeRoundTripAndInlineCommandParserSupportAllSixThemes() {
        assertEquals(6, MeSpaceAppTheme.entries.size)
        for (theme in MeSpaceAppTheme.entries) {
            assertEquals(theme, MeSpaceAppTheme.fromWire(theme.wireId))
            assertEquals(theme, MeSpaceAppTheme.fromThemeId(theme.themeId))
            assertEquals(theme.themeId.defaultWallpaper, theme.defaultWallpaper)
        }
        assertEquals(VipiThemeId.MAMBO, VipiThemeId.fromWire("mambo"))
        assertEquals(VipiThemeId.STUDIO_LINEN, VipiThemeId.fromWire("studio_linen"))
        assertEquals(VipiThemeId.TERRACOTTA, VipiThemeId.fromWire("terracotta"))
        assertEquals(VipiThemeId.BOTANICAL_MATCHA, VipiThemeId.fromWire("matcha"))
        assertEquals(VipiThemeId.STARLIGHT, VipiThemeId.fromWire("starlight"))
        assertEquals(VipiThemeId.COASTAL, VipiThemeId.fromWire("coastal"))

        assertEquals(
            MeSpaceAppTheme.STUDIO_LINEN,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "switch theme to studio linen",
                "en",
                "es",
                emptyList(),
            ),
        )
        assertEquals(
            MeSpaceAppTheme.BOTANICAL_MATCHA,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "use matcha theme",
                "en",
                "es",
                emptyList(),
            ),
        )
        assertEquals(
            MeSpaceAppTheme.WARM_ESPRESSO,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "set theme terracotta",
                "en",
                "es",
                emptyList(),
            ),
        )
        assertEquals(
            MeSpaceAppTheme.CEDAR_DUSK,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "switch theme to starlight",
                "en",
                "es",
                emptyList(),
            ),
        )
        assertEquals(
            MeSpaceAppTheme.MIST_PAPER,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "use coastal palette",
                "en",
                "es",
                emptyList(),
            ),
        )
        assertEquals(
            MeSpaceAppTheme.GUAVA_CREAM,
            MeThemeCommandParser.detectInlineThemeSwitch(
                "switch theme to mambo",
                "en",
                "es",
                emptyList(),
            ),
        )
        // Narrative prose mentioning theme words must still capture as journal note.
        assertNull(
            MeThemeCommandParser.detectInlineThemeSwitch(
                "yesterday my matcha tea was nice near the coastal cliff",
                "en",
                "es",
                emptyList(),
            )
        )
    }

    private fun assertContrast(
        label: String,
        pair: String,
        fg: Color,
        bg: Color,
        minRatio: Double,
    ) {
        val ratio = wcagContrast(fg, bg)
        assertTrue(
            "$label $pair contrast %.2f < %.2f".format(ratio, minRatio),
            ratio >= minRatio,
        )
    }

    private fun wcagContrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private class InMemoryPrefs : SharedPreferences {
        private val data = ConcurrentHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") ((data[key] as? MutableSet<String>) ?: defValues)

        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = key != null && data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = EditorImpl(data)

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private class EditorImpl(private val target: ConcurrentHashMap<String, Any?>) :
            SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values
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

            override fun remove(key: String?) = apply { if (key != null) pending[key] = REMOVED }

            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) target.clear()
                for ((k, v) in pending) {
                    if (v === REMOVED || v == null) target.remove(k) else target[k] = v
                }
                pending.clear()
                clearAll = false
            }

            private companion object {
                val REMOVED = Any()
            }
        }
    }
}
