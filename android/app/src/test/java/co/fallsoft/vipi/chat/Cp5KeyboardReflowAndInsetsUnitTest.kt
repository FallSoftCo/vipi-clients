package co.fallsoft.vipi.chat

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.OnboardingPage
import co.fallsoft.vipi.app.shouldSuppressOnboardingFishCanvas
import co.fallsoft.vipi.groups.GroupWalkieInlinePolicy
import co.fallsoft.vipi.immersion.VoiceBannerKind
import co.fallsoft.vipi.immersion.shouldShowConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.shouldShowFloatingNaturalVoicePill
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.notifications.ConversationPromptTarget
import co.fallsoft.vipi.notifications.ConversationPromptTrigger
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.SpeechState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Cp5KeyboardReflowAndInsetsUnitTest {

    private fun appSource(relativePath: String): File {
        val candidates =
            listOf(
                File(relativePath),
                File("app/$relativePath"),
                File("android/app/$relativePath"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from cwd=${File(".").absolutePath}")
    }

    @Test
    fun groupConversationScreenDoesNotConsumeTopStatusBarInsetsAboveTopBar() {
        val src =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationScreen.kt").readText()
        val scaffoldToTopBar =
            src.substringAfter("contentWindowInsets =")
                .substringBefore("GroupConversationTopBarSlot(")

        assertFalse(
            "GroupConversationScreen must not consume full Scaffold padding (including top status bar) above GroupConversationTopBarSlot",
            scaffoldToTopBar.contains("consumeWindowInsets(padding)"),
        )
        assertTrue(
            "GroupConversationScreen must consume only bottom padding so statusBarsPadding() keeps the real status-bar inset",
            scaffoldToTopBar.contains("PaddingValues(bottom = padding.calculateBottomPadding())"),
        )
    }

    @Test
    fun activeInChatCallKeepsBothCallControlsAndComposerReachableAndTogglesCompactForIme() {
        val hostSlots =
            appSource("src/main/java/co/fallsoft/vipi/chat/FriendConversationHostSlots.kt")
                .readText()
        val bottomBarBody =
            hostSlots
                .substringAfter("internal fun DirectChatBottomBar(")
                .substringBefore("internal fun DirectConversationVisibilityAndReadEffects(")

        val callBranch =
            bottomBarBody
                .substringAfter("if (inChatCall != null && voiceCallController != null)")
                .substringBefore("FriendConversationComposer(")
        assertTrue(callBranch.contains("InChatCallControlsDock("))
        assertTrue(callBranch.contains("compactForIme = extras.imeVisible"))
        assertTrue(callBranch.contains("applyNavigationBarsPadding = false"))
        assertFalse(
            "DirectChatBottomBar must NOT hide FriendConversationComposer in an else branch during an active call",
            callBranch.contains("else"),
        )
        assertTrue(
            "FriendConversationComposer must always follow InChatCallControlsDock inside the chat Column",
            bottomBarBody.indexOf("InChatCallControlsDock(") <
                bottomBarBody.indexOf("FriendConversationComposer("),
        )
        assertTrue(
            "DirectChatBottomBar must forward extras.imeVisible into FriendConversationComposer",
            bottomBarBody.contains("composerLayout.copy(imeVisible = extras.imeVisible)"),
        )

        val callDockSrc =
            appSource("src/main/java/co/fallsoft/vipi/chat/InChatVoiceCall.kt").readText()
        val dockBody =
            callDockSrc
                .substringAfter("internal fun InChatCallControlsDock(")
                .substringBefore("internal fun ActiveCallReturnStrip(")
        assertTrue(dockBody.contains("if (!compactForIme)"))
        assertTrue(dockBody.contains("ActiveCallControls("))
        assertTrue(dockBody.contains("CompactInChatCallControls("))
        assertTrue(dockBody.contains("compactForIme || !applyNavigationBarsPadding"))
    }

    @Test
    fun composerAppliesImePaddingOutsideHeightInMaxFooterCap() {
        val dmComposer =
            appSource("src/main/java/co/fallsoft/vipi/chat/FriendConversationComposer.kt")
                .readText()
        val dmFooterModifiers =
            dmComposer
                .substringAfter("FriendConversationComposer(")
                .substringAfter("Column(")
                .substringBefore(") {")
        val imeIndex = dmFooterModifiers.indexOf(".imePadding()")
        val heightCapIndex = dmFooterModifiers.indexOf(".heightIn(max = footerMaxHeight)")
        assertTrue("FriendConversationComposer must apply .imePadding()", imeIndex >= 0)
        assertTrue(
            "FriendConversationComposer must apply .heightIn(max = footerMaxHeight)",
            heightCapIndex >= 0,
        )
        assertTrue(
            ".imePadding() MUST precede .heightIn(max = footerMaxHeight) so the keyboard never crushes the composer",
            imeIndex < heightCapIndex,
        )

        val groupComposer =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationComposer.kt")
                .readText()
        val groupFooterModifiers =
            groupComposer
                .substringAfter("internal fun GroupConversationComposer(")
                .substringAfter("Column(")
                .substringBefore(") {")
        val groupImeIndex = groupFooterModifiers.indexOf(".imePadding()")
        val groupHeightCapIndex = groupFooterModifiers.indexOf(".heightIn(max =")
        assertTrue("GroupConversationComposer must apply .imePadding()", groupImeIndex >= 0)
        assertTrue(
            "GroupConversationComposer must not wrap .imePadding() inside a heightIn(max = ...) cap",
            groupHeightCapIndex < 0 || groupImeIndex < groupHeightCapIndex,
        )
    }

    @Test
    fun bulkyFooterAlertBannersAreRemovedAndReplacedBySingleFloatingIconAction() {
        // Pure gating & priority policies.
        assertFalse(
            shouldShowSpeechPreparationHelp(
                hasNeuralVoiceCatalogEntry = false,
                neuralVoiceState = NeuralVoiceState.Idle,
                showVoiceHelp = true,
                speechState = SpeechState.UNAVAILABLE,
                downloadsEnabled = true,
                imeVisible = true,
            )
        )
        assertTrue(
            shouldShowSpeechPreparationHelp(
                hasNeuralVoiceCatalogEntry = false,
                neuralVoiceState = NeuralVoiceState.Idle,
                showVoiceHelp = true,
                speechState = SpeechState.UNAVAILABLE,
                downloadsEnabled = true,
                imeVisible = false,
            )
        )
        assertFalse(
            shouldShowFloatingNaturalVoicePill(
                banner = VoiceBannerKind.Download(megabytes = 42),
                dismissed = false,
                suppressedByOverlay = false,
                imeVisible = true,
            )
        )
        assertFalse(
            shouldShowFloatingNaturalVoicePill(
                banner = VoiceBannerKind.Downloading(percent = 50),
                dismissed = false,
                suppressedByOverlay = false,
                imeVisible = true,
            )
        )
        assertFalse(
            shouldShowConversationVoiceUpgradeBanner(
                banner = VoiceBannerKind.GoogleInstall,
                suppressed = false,
                imeVisible = true,
            )
        )
        assertTrue(
            shouldShowConversationVoiceUpgradeBanner(
                banner = VoiceBannerKind.GoogleInstall,
                suppressed = false,
                imeVisible = false,
            )
        )
        assertFalse(
            shouldShowFloatingChatAction(
                actionPresent = true,
                suppressed = false,
                imeVisible = true,
            )
        )
        assertTrue(
            shouldShowFloatingChatAction(
                actionPresent = true,
                suppressed = false,
                imeVisible = false,
            )
        )
        assertNull(selectPriorityFloatingIssue())
        assertEquals(
            FloatingChatIssueKind.DEVICE_RECOVERY,
            selectPriorityFloatingIssue(
                needsDeviceRecovery = true,
                securityChanged = true,
                groupUnbootstrapped = true,
                translationRetryNeeded = true,
                voiceSettingsNeeded = true,
                hasNoticeError = true,
            ),
        )
        assertEquals(
            FloatingChatIssueKind.GROUP_RESYNC,
            selectPriorityFloatingIssue(
                groupUnbootstrapped = true,
                translationRetryNeeded = true,
                hasNoticeError = true,
            ),
        )
        assertEquals(
            FloatingChatIssueKind.VOICE_SETTINGS,
            selectPriorityFloatingIssue(
                voiceSettingsNeeded = true,
                hasNoticeError = true,
                notificationsPromptActive = true,
            ),
        )
        assertEquals(
            FloatingChatIssueKind.NOTICE_ERROR,
            selectPriorityFloatingIssue(
                hasNoticeError = true,
                notificationsPromptActive = true,
            ),
        )
        assertEquals(
            FloatingChatIssueKind.NOTIFICATIONS,
            selectPriorityFloatingIssue(notificationsPromptActive = true),
        )
        assertEquals(
            Icons.Outlined.NotificationsActive,
            floatingChatActionIcon(FloatingChatIssueKind.NOTIFICATIONS),
        )

        // Notification prompt FAB routes to direct OS permission when askable, or concise
        // confirmation dialog when settings-only, honoring privacy and group/direct copy.
        val directPostSend =
            resolveNotificationPromptActionSpec(
                prompt =
                    ConversationPromptTarget(
                        title = "Sofía",
                        trigger = ConversationPromptTrigger.POST_SEND,
                        isGroup = false,
                    ),
                showSenderAndMessage = true,
                useSettings = false,
            )
        assertTrue(directPostSend.directTap)
        assertEquals(R.string.notification_turn_on_short, directPostSend.primaryRes)
        assertEquals(R.string.notification_reply_later, directPostSend.dismissRes)
        assertEquals(R.string.notification_reply_prompt, directPostSend.detailRes)
        assertEquals("Sofía", directPostSend.detailArg)

        val directPrivateSettings =
            resolveNotificationPromptActionSpec(
                prompt =
                    ConversationPromptTarget(
                        title = "Sofía",
                        trigger = ConversationPromptTrigger.POST_SEND,
                        isGroup = false,
                    ),
                showSenderAndMessage = false,
                useSettings = true,
            )
        assertFalse(directPrivateSettings.directTap)
        assertEquals(R.string.notification_open_settings_button, directPrivateSettings.primaryRes)
        assertEquals(R.string.notification_reply_prompt_private, directPrivateSettings.detailRes)

        val groupNamedSettings =
            resolveNotificationPromptActionSpec(
                prompt =
                    ConversationPromptTarget(
                        title = "Surf Club",
                        trigger = ConversationPromptTrigger.RECEIVED_MESSAGE,
                        isGroup = true,
                    ),
                showSenderAndMessage = true,
                useSettings = true,
            )
        assertFalse(groupNamedSettings.directTap)
        assertEquals(R.string.notification_prompt_group_title, groupNamedSettings.titleRes)
        assertEquals("Surf Club", groupNamedSettings.titleArg)
        assertEquals(R.string.notification_prompt_group_body, groupNamedSettings.detailRes)

        val groupBlankPrivate =
            resolveNotificationPromptActionSpec(
                prompt =
                    ConversationPromptTarget(
                        title = "",
                        trigger = ConversationPromptTrigger.RECEIVED_MESSAGE,
                        isGroup = true,
                    ),
                showSenderAndMessage = false,
                useSettings = false,
            )
        assertTrue(groupBlankPrivate.directTap)
        assertEquals(
            R.string.notification_prompt_group_title_fallback,
            groupBlankPrivate.titleRes,
        )
        assertNull(groupBlankPrivate.titleArg)
        assertEquals(
            R.string.notification_prompt_received_body_private,
            groupBlankPrivate.detailRes,
        )
        assertNull(groupBlankPrivate.detailArg)

        // Structural verification: zero bulky text-alert banners or notification cards inside
        // DM or Group footers.
        val dmComposer =
            appSource("src/main/java/co/fallsoft/vipi/chat/FriendConversationComposer.kt")
                .readText()
        assertFalse(dmComposer.contains("SpeechPreparationHelp"))
        assertFalse(dmComposer.contains("VipiSpeechStatusNotice"))
        assertFalse(dmComposer.contains("downloading_named_languages"))
        assertFalse(dmComposer.contains("device_recovery_connect_action"))
        assertFalse(dmComposer.contains("security_review_changed_action"))
        assertFalse(dmComposer.contains("ReplyNotificationCard"))
        assertFalse(dmComposer.contains("ConversationNotificationPromptCard"))

        val dmScreen =
            appSource("src/main/java/co/fallsoft/vipi/chat/FriendConversationScreen.kt").readText()
        assertTrue(dmScreen.contains("hasReplyInvitation = false"))

        val groupComposer =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationComposer.kt")
                .readText()
        assertFalse(groupComposer.contains("SpeechPreparationHelp"))
        assertFalse(groupComposer.contains("VipiSpeechStatusNotice"))
        assertFalse(groupComposer.contains("GroupUnbootstrappedComposerBanner"))
        assertFalse(groupComposer.contains("group-unbootstrapped-composer-banner"))
        assertFalse(groupComposer.contains("ConversationNotificationPromptCard"))
        assertFalse(groupComposer.contains("ReplyNotificationCard"))

        val groupScreen =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationScreen.kt").readText()
        assertFalse(groupScreen.contains("GroupConversationStatusBanners("))
        assertTrue(groupScreen.contains("GroupFloatingActionRailHost("))
        assertTrue(groupScreen.contains("Alignment.BottomEnd"))
        assertTrue(groupScreen.contains("rememberGroupFloatingRailBundle("))
        assertTrue(groupScreen.contains("bottomPadding = groupRail.timelineBottomPadding"))
        val groupQol =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationQol.kt").readText()
        assertTrue(groupQol.contains("FloatingChatActionRail("))
        assertTrue(groupQol.contains("rememberNotificationPromptFloatingAction("))
        assertTrue(groupQol.contains("FloatingChatIssueKind.NOTIFICATIONS"))
        assertTrue(groupQol.contains("rememberGroupFloatingTimelineClearanceDp("))
        val groupTimeline =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationTimeline.kt")
                .readText()
        assertTrue(groupTimeline.contains("bottom = bottomPadding"))

        val dmSlots =
            appSource("src/main/java/co/fallsoft/vipi/chat/FriendConversationHostSlots.kt")
                .readText()
        assertTrue(dmSlots.contains("FloatingChatActionRail("))
        assertTrue(dmSlots.contains("Alignment.BottomEnd"))
        assertTrue(dmSlots.contains("rememberNotificationPromptFloatingAction("))
        assertTrue(dmSlots.contains("FloatingChatIssueKind.NOTIFICATIONS"))

        // Compact 44dp frosted icon circle for FloatingNaturalVoicePill (never wide text pill).
        val voicePrompt =
            appSource("src/main/java/co/fallsoft/vipi/immersion/NeuralVoicePrompt.kt").readText()
        val floatingBody =
            voicePrompt
                .substringAfter("internal fun FloatingNaturalVoicePill(")
                .substringBefore("internal fun ConversationVoiceUpgradeBanner(")
        assertTrue(floatingBody.contains("shape = CircleShape"))
        assertTrue(floatingBody.contains("Modifier.size(44.dp)"))
        assertFalse(floatingBody.contains("RoundedCornerShape(999.dp)"))
    }

    @Test
    fun allForegroundHeadersAndSheetsGuardStatusBarClearance() {
        val banner =
            appSource("src/main/java/co/fallsoft/vipi/broadcasts/ParticipantChatHorizonBanner.kt")
                .readText()
        assertTrue(banner.contains(".statusBarsPadding()"))

        val floor1 =
            appSource("src/main/java/co/fallsoft/vipi/broadcasts/Floor1BroadcastsScreen.kt")
                .readText()
        val dockBody =
            floor1
                .substringAfter("private fun Floor1BottomOverlayDock(")
                .substringBefore("private fun Floor1FloatingTopChrome(")
        assertTrue(
            "Floor1BottomOverlayDock must apply .statusBarsPadding() so IME-open composer never collides with status bar",
            dockBody.contains(".statusBarsPadding()"),
        )
        val topChromeBody =
            floor1
                .substringAfter("private fun Floor1FloatingTopChrome(")
                .substringBefore("private fun Floor1SyncErrorBanner(")
        assertTrue(
            "Floor1FloatingTopChrome must apply .statusBarsPadding()",
            topChromeBody.contains(".statusBarsPadding()"),
        )

        val underground =
            appSource("src/main/java/co/fallsoft/vipi/app/SpatialUndergroundFloors.kt").readText()
        assertTrue(
            "Floor -2 must apply .statusBarsPadding()",
            underground
                .substringBefore("spatial-floor-minus2-routine-sounds")
                .takeLast(260)
                .contains(".statusBarsPadding()"),
        )
        assertTrue(
            "Floor -3 must apply .statusBarsPadding()",
            underground
                .substringBefore("spatial-floor-minus3-privacy-account")
                .takeLast(260)
                .contains(".statusBarsPadding()"),
        )

        val customSound =
            appSource("src/main/java/co/fallsoft/vipi/chat/CustomSoundPickerSheet.kt").readText()
        assertTrue(
            customSound
                .substringAfter("private fun CustomSoundDialogBody(")
                .contains(".statusBarsPadding()")
        )

        val placeStudio =
            appSource("src/main/java/co/fallsoft/vipi/horizon/PlaceAndRitualsStudioSheet.kt")
                .readText()
        assertTrue(placeStudio.contains(".statusBarsPadding()"))

        val sanctuary =
            appSource("src/main/java/co/fallsoft/vipi/alonetime/AloneTimeSanctuarySheet.kt")
                .readText()
        assertTrue(sanctuary.contains(".statusBarsPadding()"))

        val onboarding =
            appSource("src/main/java/co/fallsoft/vipi/app/MamboOnboarding.kt").readText()
        assertTrue(onboarding.contains(".safeDrawingPadding()"))
    }

    @Test
    fun groupWalkieExpansionScrollClipAndClearancePreventBottomClippingWithoutFightingScroll() {
        assertEquals(
            90,
            GroupWalkieInlinePolicy.computeExpansionScrollClipPx(
                itemOffset = 500,
                itemSize = 190,
                visibleBottom = 600,
                lastSeenItemSize = 44,
            ),
        )
        assertEquals(
            0,
            GroupWalkieInlinePolicy.computeExpansionScrollClipPx(
                itemOffset = 500,
                itemSize = 190,
                visibleBottom = 600,
                lastSeenItemSize = 190,
            ),
        )
        assertEquals(
            0,
            GroupWalkieInlinePolicy.computeExpansionScrollClipPx(
                itemOffset = 350,
                itemSize = 190,
                visibleBottom = 600,
                lastSeenItemSize = 120,
            ),
        )

        val timelineSrc =
            appSource("src/main/java/co/fallsoft/vipi/groups/GroupConversationTimeline.kt")
                .readText()
        assertFalse(
            "Group Walkie must NOT float inside LazyColumn with dead 48dp inline padding",
            timelineSrc.contains("bottom = if (walkieExpanded) 48.dp else 20.dp"),
        )
        assertTrue(timelineSrc.contains("GroupWalkieUnderLayerSlot("))
    }

    @Test
    fun onboardingSuppressesFishCanvasOnWelcomeAndDemoMatchingIosStep10B() {
        assertTrue(shouldSuppressOnboardingFishCanvas(false, OnboardingPage.WELCOME))
        assertTrue(shouldSuppressOnboardingFishCanvas(false, OnboardingPage.DEMO))
        assertTrue(shouldSuppressOnboardingFishCanvas(false, OnboardingPage.NOTIFICATIONS))
        assertTrue(shouldSuppressOnboardingFishCanvas(true, OnboardingPage.WELCOME))
        assertTrue(shouldSuppressOnboardingFishCanvas(true, OnboardingPage.DEMO))
        assertFalse(shouldSuppressOnboardingFishCanvas(true, OnboardingPage.NOTIFICATIONS))

        val onboardingSrc =
            appSource("src/main/java/co/fallsoft/vipi/app/MamboOnboarding.kt").readText()
        assertTrue(
            onboardingSrc.contains(
                "plainBackground = prefersIncreasedContrast() || suppressFishCanvas"
            )
        )
    }
}
