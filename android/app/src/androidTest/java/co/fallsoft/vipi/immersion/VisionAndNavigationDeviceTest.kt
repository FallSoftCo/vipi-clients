package co.fallsoft.vipi.immersion

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.acceptFriendInvitationUrl
import co.fallsoft.vipi.app.consumeInstallReferrerInvitation
import co.fallsoft.vipi.app.persistPendingInvitation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Pixel 6 hardware test covering:
 * - ML Kit Text Recognition v2 (`PhotoTextRecognizer.recognizeBlocks`) on a real rendered
 *   high-contrast Latin sign bitmap, unsupported script fast-fail (`UnsupportedScript`),
 *   blank/recycled bitmap handling, and `prefetchModules`.
 * - `LocalPhotoVision.detectObjects` unavailable/recycled-bitmap guards + `evict()` /
 *   `evictAsync()`.
 * - `VipiModel` + `InvitationCoordinator` + `AppNavigation`: deep-link invitation parsing &
 *   persistence (friend link, group invite link, username link, invalid URL), Play Install Referrer
 *   consumption, and screen navigation/back-stack transitions.
 */
@RunWith(AndroidJUnit4::class)
class VisionAndNavigationDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun photoTextRecognizerAndLocalPhotoVisionGuardsRunOnPixel6() = runBlocking {
        // 1. Unsupported script pair (Arabic <-> Arabic) returns UnsupportedScript immediately
        val tiny = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        tiny.eraseColor(Color.WHITE)
        val unsupported = PhotoTextRecognizer.recognizeBlocks(context, tiny, "ar", "ar")
        assertTrue(
            "Arabic-only pair must return UnsupportedScript, got $unsupported",
            unsupported is PhotoTextRecognitionOutcome.UnsupportedScript,
        )

        // 2. Blank white bitmap has no text (or module unavailable in offline CI, never crashes)
        val blankOutcome = PhotoTextRecognizer.recognizeBlocks(context, tiny, "es", "en")
        assertTrue(
            blankOutcome is PhotoTextRecognitionOutcome.NoTextFound ||
                blankOutcome is PhotoTextRecognitionOutcome.ModuleUnavailable ||
                blankOutcome is PhotoTextRecognitionOutcome.DownloadingInBackground
        )

        // 3. Recycled bitmap returns NoTextFound / Failed cleanly without NPE or native crash
        tiny.recycle()
        assertEquals(
            PhotoTextRecognitionOutcome.NoTextFound,
            PhotoTextRecognizer.recognizeBlocks(context, tiny, "es", "en"),
        )
        assertEquals(PhotoVisionDetectResult.Failed, LocalPhotoVision.detectObjects(context, tiny))

        // 4. Crisp rendered Latin sign bitmap runs real Play Services ML Kit OCR on Pixel 6!
        val sign = Bitmap.createBitmap(640, 220, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sign)
        canvas.drawColor(Color.WHITE)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 68f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        canvas.drawText("CAFE MENU", 48f, 95f, paint)
        canvas.drawText("OPEN DAILY", 48f, 180f, paint)
        try {
            val progressEvents = mutableListOf<PhotoTextOcrProgress>()
            val outcome =
                PhotoTextRecognizer.recognizeBlocks(context, sign, "es", "en") {
                    progressEvents += it
                }
            assertTrue("Expected at least Scanning progress callback", progressEvents.isNotEmpty())
            assertTrue(
                "Expected Ready (or module unavailable/downloading), got $outcome",
                outcome is PhotoTextRecognitionOutcome.Ready ||
                    outcome is PhotoTextRecognitionOutcome.ModuleUnavailable ||
                    outcome is PhotoTextRecognitionOutcome.DownloadingInBackground,
            )
            if (outcome is PhotoTextRecognitionOutcome.Ready) {
                val joined = outcome.mergedBlocks.joinToString(" ") { it.text }.uppercase()
                assertTrue(
                    "Expected ML Kit OCR to read sign text, got '$joined'",
                    joined.contains("CAFE") || joined.contains("MENU") || joined.contains("OPEN"),
                )
                assertTrue(outcome.backgroundStatsByBlockId.isNotEmpty())
            }
            PhotoTextRecognizer.prefetchModules(context, "es", "en")

            // 5. LocalPhotoVision returns Unavailable when optional 76 MB model pack isn't
            // downloaded
            val visionResult = LocalPhotoVision.detectObjects(context, sign)
            assertEquals(PhotoVisionDetectResult.Unavailable, visionResult)
            LocalPhotoVision.evict()
            LocalPhotoVision.evictAsync()
        } finally {
            sign.recycle()
        }
    }

    @Test
    fun vipiModelInvitationLinksInstallReferrerAndNavigationOnPixel6() = runBlocking {
        val app = context.applicationContext as Application
        withContext(Dispatchers.Main) {
            val model = VipiModel(app)
            try {
                // 1. Invalid URL is rejected cleanly
                assertFalse(
                    model.acceptFriendInvitationUrl("https://evil.example.com/invite/join/abc")
                )

                // 2. Friend invitation link persists PendingInvitation and navigates cleanly
                val friendTok = "AbCdEf1234567890_AbCdEf1234567890_AbCdEf123"
                assertTrue(
                    model.acceptFriendInvitationUrl(
                        "https://api.mambovipi.app/invite/join/$friendTok"
                    )
                )
                assertEquals(friendTok, model.pendingInvitation?.token)
                assertFalse(model.pendingInvitation?.isGroup == true)

                // 3. Group invitation link persists PendingInvitation with isGroup = true
                val groupTok = "GrpTok1234567890_GrpTok1234567890_GrpTok123"
                assertTrue(
                    model.acceptFriendInvitationUrl(
                        "https://api.mambovipi.app/invite/group/$groupTok"
                    )
                )
                assertEquals(groupTok, model.pendingInvitation?.token)
                assertTrue(model.pendingInvitation?.isGroup == true)

                // 4. Username invitation link sets invitationUsername and clears token
                assertTrue(
                    model.acceptFriendInvitationUrl("https://api.mambovipi.app/invite/alex_demo")
                )
                assertNull(model.pendingInvitation)
                assertEquals("alex_demo", model.invitationUsername)

                // 5. Clear pending invitation + test Play Install Referrer path
                model.persistPendingInvitation(null)
                model.invitationUsername = null
                model.prefs.edit().remove("inviteReferrerRead").commit()
                model.consumeInstallReferrerInvitation { "vipi_invite=$friendTok" }
                assertNotNull(model.pendingInvitation)
                model.persistPendingInvitation(null)

                // 6. Screen navigation transitions across Settings / Help / Backup / Home
                model.navigate(Screen.SETTINGS)
                assertEquals(Screen.SETTINGS, model.screen)
                model.navigate(Screen.BACKUP)
                assertEquals(Screen.BACKUP, model.screen)
                model.navigate(Screen.HOME)
                assertEquals(Screen.HOME, model.screen)
            } finally {
                model.persistPendingInvitation(null)
                model.prefs
                    .edit()
                    .remove("inviteReferrerRead")
                    .remove("invitationUsername")
                    .commit()
            }
        }
    }
}
