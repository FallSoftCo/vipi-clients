package co.fallsoft.vipi.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.app.SpatialAuxiliaryDestination
import co.fallsoft.vipi.app.SpatialAuxiliaryRouteAction
import co.fallsoft.vipi.app.resolveSpatialAuxiliaryRouteAction
import co.fallsoft.vipi.auth.shouldShowGuestCapCard
import co.fallsoft.vipi.chat.shouldShowPassiveGuestBanner
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioral & resource-integrity tests for:
 * - `#42`: Passive guest `"Save account"` banners suppressed while hard-limit sign-up prompts hold
 * - `#43`: Signature `VipiWordmarkFontFamily` wordmark styling & bundled OFL TrueType asset
 */
class WordmarkAndGuestChromeUnitTest {
    private fun locateAppMain(): File {
        val candidates =
            listOf(
                File("src/main"),
                File("app/src/main"),
                File("android/app/src/main"),
            )
        return candidates.first { it.isDirectory }
    }

    @Test
    fun passiveGuestBannerStaysHiddenWhileHardLimitCapPromptTriggersAtCap() {
        for (isGuest in listOf(false, true)) {
            for (capReached in listOf(false, true)) {
                for (expired in listOf(false, true)) {
                    assertFalse(
                        "Passive guest banner must stay hidden ($isGuest,$capReached,$expired)",
                        shouldShowPassiveGuestBanner(isGuest, capReached, expired),
                    )
                }
            }
        }

        // Real hard limits still fire cleanly:
        assertFalse(shouldShowGuestCapCard(true, 0, 0, 4, false))
        assertFalse(shouldShowGuestCapCard(true, 3, 3, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 3, 4, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 4, 0, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 1, 1, 4, true))
        assertFalse(shouldShowGuestCapCard(false, 4, 4, 4, true))

        // Floor +1 / Broadcasts guest gate still routes straight to the sign-up claim sheet.
        assertEquals(
            SpatialAuxiliaryRouteAction.SHOW_GUEST_CLAIM_SHEET,
            resolveSpatialAuxiliaryRouteAction(
                pending = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT,
                hasStreakVault = true,
                isGuest = true,
                userId = "guest-123",
            ),
        )
    }

    @Test
    fun englishGuestStringsUseClearSignUpCopyWithoutSaveAccountPhrasing() {
        val stringsXml = File(locateAppMain(), "res/values/strings.xml").readText(Charsets.UTF_8)
        assertFalse(
            "English strings.xml must not retain unclear 'Save account'",
            stringsXml.contains("Save account", ignoreCase = true),
        )
        assertFalse(
            "English strings.xml must not retain unclear 'Save your account'",
            stringsXml.contains("Save your account", ignoreCase = true),
        )
        assertTrue(stringsXml.contains(">Create your account</string>"))
        assertTrue(stringsXml.contains(">Sign up</string>"))
        assertTrue(
            stringsXml.contains(
                ">Create an account to keep chatting. You can still read incoming messages here.</string>"
            )
        )
    }

    @Test
    fun formatWithVipiWordmarkStylesWholeWordBrandMatchesStrictly() {
        val plum = VipiWordmarkColors.DayInk

        val delete = formatWithVipiWordmark("Delete Vipi account", brandColor = plum)
        assertEquals("Delete Vipi account", delete.text)
        assertEquals(1, delete.spanStyles.size)
        val deleteSpan = delete.spanStyles.single()
        assertEquals(7, deleteSpan.start)
        assertEquals(11, deleteSpan.end)
        assertEquals("Vipi", delete.text.substring(deleteSpan.start, deleteSpan.end))
        assertEquals(VipiWordmarkFontFamily, deleteSpan.item.fontFamily)
        assertEquals(FontWeight.Normal, deleteSpan.item.fontWeight)
        assertEquals(0.sp, deleteSpan.item.letterSpacing)
        assertEquals(plum, deleteSpan.item.color)

        val greeting = formatWithVipiWordmark("Mambo Vipi", brandColor = plum)
        assertEquals(listOf(6..9), findVipiWordmarkRanges(greeting.text))
        assertEquals(VipiWordmarkFontFamily, greeting.spanStyles.single().item.fontFamily)

        // Punctuation, possessives, lowercase, and multiple occurrences match cleanly.
        assertEquals(listOf(0..3), findVipiWordmarkRanges("Vipi’s servers"))
        assertEquals(listOf(0..3), findVipiWordmarkRanges("vipi"))
        assertEquals(listOf(0..3), findVipiWordmarkRanges("Vipi?"))
        assertEquals(listOf(8..11), findVipiWordmarkRanges("chat on Vipi."))
        assertEquals(listOf(4..7), findVipiWordmarkRanges("Try Vipi—learn a language"))
        assertEquals(
            listOf(15..18, 31..34),
            findVipiWordmarkRanges("Join “Home” on Vipi—chat while Vipi translates."),
        )

        // Slugs, domains, handles, package names, and compound brand words are NEVER mangled.
        val untouched =
            listOf(
                "vipi-us-ash",
                "mambovipi.app",
                "vipi.app",
                "co.fallsoft.vipi",
                "VipiTown",
                "vipi_wordmark",
                "@vipi",
                "Vipi-chat-history.vipihistory",
                "Export Gift (.vipiavatarpack)",
                "VIP",
                "hello world",
                "",
            )
        for (sample in untouched) {
            val formatted = formatWithVipiWordmark(sample, brandColor = Color.Red)
            assertTrue(
                "Must not apply wordmark span to '$sample'",
                formatted.spanStyles.isEmpty(),
            )
        }
    }

    @Test
    fun wordmarkFontAssetIsValidTrueTypeAndOflLicenseIsIndexed() {
        val mainDir = locateAppMain()
        val fontFile = File(mainDir, "res/font/vipi_wordmark.ttf")
        assertTrue("Missing res/font/vipi_wordmark.ttf", fontFile.isFile)
        val fontBytes = fontFile.readBytes()
        assertTrue("Expected font >= 30KB, got ${fontBytes.size}", fontBytes.size >= 30_000)
        // TrueType sfnt signature 0x00010000
        assertEquals(0x00, fontBytes[0].toInt() and 0xFF)
        assertEquals(0x01, fontBytes[1].toInt() and 0xFF)
        assertEquals(0x00, fontBytes[2].toInt() and 0xFF)
        assertEquals(0x00, fontBytes[3].toInt() and 0xFF)

        val upstreamIndex =
            JSONObject(File(mainDir, "assets/legal/upstream/index.json").readText(Charsets.UTF_8))
                .getJSONArray("licenses")
        var foundOfl: JSONObject? = null
        for (i in 0 until upstreamIndex.length()) {
            val row = upstreamIndex.getJSONObject(i)
            if (row.getString("coordinate") == "google-fonts:kaushan-script:OFL-1.1") {
                foundOfl = row
            }
        }
        assertTrue(
            "Kaushan Script OFL license missing from legal/upstream/index.json",
            foundOfl != null,
        )
        val oflFile = File(mainDir, "assets/${foundOfl!!.getString("asset")}")
        assertTrue("Missing OFL license asset", oflFile.isFile)
        val oflBytes = oflFile.readBytes()
        assertEquals(foundOfl.getInt("bytes"), oflBytes.size)
        val sha =
            MessageDigest.getInstance("SHA-256").digest(oflBytes).joinToString("") {
                "%02x".format(it)
            }
        assertEquals(foundOfl.getString("sha256"), sha)
    }
}
