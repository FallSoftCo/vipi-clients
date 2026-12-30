package co.fallsoft.vipi.chat

import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.mebot.MyPhoneAiCharacterProfile
import co.fallsoft.vipi.mebot.MyPhoneAiPromptPolicy
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorSurfacePresentation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies real runtime propagation of Android's bespoke `tree_frog` character through the Horizon
 * scene layout and Mirror surface presentation, plus the full immersive UI wiring of `"My Phone"`.
 */
class MyPhoneAiImmersionUiContractTest {
    private fun locateChatFile(name: String): File {
        val candidates =
            listOf(
                File("src/main/java/co/fallsoft/vipi/chat/$name"),
                File("android/app/src/main/java/co/fallsoft/vipi/chat/$name"),
                File("app/src/main/java/co/fallsoft/vipi/chat/$name"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing chat source file $name (cwd=${File(".").absolutePath})")
    }

    @Test
    fun androidTreeFrogAlwaysRendersVectorAvatarOnEverySurface() {
        val identity = MyPhoneAiCharacterProfile.android.toMirrorIdentity()
        for (surface in MirrorRenderSurface.entries) {
            assertEquals(
                "Expected VECTOR_AVATAR for surface=$surface even when hasProfilePhoto=true",
                MirrorSurfacePresentation.VECTOR_AVATAR,
                MirrorLayerGraph.resolveSurfacePresentation(
                    identity = identity,
                    surface = surface,
                    hasProfilePhoto = true,
                ),
            )
        }
    }

    @Test
    fun horizonSceneGeometryPropagatesTreeFrogIdentityToPeerOrb() {
        val androidIdentity = MyPhoneAiCharacterProfile.android.toMirrorIdentity()
        val scene =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 88f,
                    expandFraction = 0.24f,
                    localMinuteOfDay = 720,
                    peers =
                        listOf(
                            HorizonPeerPresence(
                                peerId = MyPhoneAiCharacterProfile.PEER_ID,
                                displayName = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                                zone = HorizonPresenceZone.CAFE,
                                mirrorIdentity = androidIdentity,
                            )
                        ),
                )
            )
        val phoneOrb = scene.peerOrbs.firstOrNull { it.peerId == MyPhoneAiCharacterProfile.PEER_ID }
        assertNotNull("Expected My Phone orb in resolved Horizon scene", phoneOrb)
        assertEquals(androidIdentity, phoneOrb!!.mirrorIdentity)
        assertEquals("tree_frog", phoneOrb.mirrorIdentity!!.speciesId)
    }

    @Test
    fun myPhoneViewsAndHorizonChatReuseRealImmersiveChatChrome() {
        val views = locateChatFile("MyPhoneAiViews.kt").readText(Charsets.UTF_8)
        val screen = locateChatFile("MyPhoneAiHorizonChat.kt").readText(Charsets.UTF_8)
        val mediaViews = locateChatFile("MyPhoneAiMediaViews.kt").readText(Charsets.UTF_8)
        val mediaComposer = locateChatFile("MyPhoneAiMediaComposer.kt").readText(Charsets.UTF_8)
        val combined = "$screen\n$views"

        assertTrue(
            "MyPhoneAiAvatar must render MirrorAvatarCanvas",
            views.contains("MirrorAvatarCanvas("),
        )
        assertTrue(
            "MyPhoneAiAvatar must load MyPhoneAiCharacterProfile.android",
            views.contains("MyPhoneAiCharacterProfile.android.toMirrorIdentity()"),
        )
        assertFalse(
            "MyPhoneAiViews must not fall back to Icons.Rounded.Smartphone",
            views.contains("Icons.Rounded.Smartphone"),
        )
        assertFalse(
            "MyPhoneAiHorizonChat must not fall back to Icons.Rounded.Smartphone",
            screen.contains("Icons.Rounded.Smartphone"),
        )

        for (required in
            listOf(
                "ParticipantChatHorizonHeader(",
                "HorizonBackPillButton(",
                "HorizonIdentityPillContent(",
                "MyPhoneAiAvatar(size = 28.dp)",
                "HorizonCompactThreadControls(",
                "ConversationWallpaperBackdrop(",
                "topEdgeVerticalFade(",
                "ConversationMessageRow(",
                "BubbleFooterColumn(",
                "FullMessageBubble(",
                "ChatMessageMetadata(",
                "AmbientChromeLocale.resolveComposerPlaceholder(",
                "vipiTextFieldColors()",
            )) {
            assertTrue(
                "Expected $required in MyPhoneAiHorizonChat/MyPhoneAiViews",
                combined.contains(required),
            )
        }
        assertFalse(
            "MyPhoneAiHorizonChat must use ConversationWallpaperBackdrop rather than hardcoded ConversationWaterScene",
            screen.contains("ConversationWaterScene("),
        )
        assertTrue(
            "MyPhoneAi media bubbles must reuse InlineVoicePlayer",
            mediaViews.contains("InlineVoicePlayer("),
        )
        assertTrue(
            "MyPhoneAi video circle bubbles must reuse InlineCircularVideoPlayer",
            mediaViews.contains("InlineCircularVideoPlayer("),
        )
        assertTrue(
            "MyPhoneAi composer must reuse CameraCaptureOverlay and PickVisualMedia",
            mediaComposer.contains("CameraCaptureOverlay(") &&
                mediaComposer.contains("PickVisualMedia("),
        )
    }
}
