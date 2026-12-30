package co.fallsoft.vipi

import android.content.SharedPreferences
import co.fallsoft.vipi.app.MagicAuthStep
import co.fallsoft.vipi.app.OnboardingPage
import co.fallsoft.vipi.app.PREF_COMPLETED_FRESH_V113_ONBOARDING
import co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL
import co.fallsoft.vipi.app.PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO
import co.fallsoft.vipi.app.WelcomePrimaryActionKind
import co.fallsoft.vipi.app.applyGuestClaimAlreadyExistsState
import co.fallsoft.vipi.app.clearUpgradeCharacterIntroPrefs
import co.fallsoft.vipi.app.detectAndPersistPreV113Upgrade
import co.fallsoft.vipi.app.markFreshV113OnboardingCompleted
import co.fallsoft.vipi.app.persistUpgradeCharacterIntroSeen
import co.fallsoft.vipi.app.resolveOnboardingWelcomeSpec
import co.fallsoft.vipi.app.shouldShowUpgradeCharacterIntro
import co.fallsoft.vipi.auth.GuestClaimCollision
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.InboxPromptVisibilityPolicy
import co.fallsoft.vipi.chat.PREF_DEVELOPER_ROW_DISMISSED
import co.fallsoft.vipi.chat.PREF_PROFILE_ROW_DISMISSED
import co.fallsoft.vipi.horizon.OmnibarRouteKind
import co.fallsoft.vipi.horizon.UniversalOmnibarController
import co.fallsoft.vipi.mebot.MeBotEngine
import co.fallsoft.vipi.mirror.MirrorErasureTrigger
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioral unit tests for the Pre-1.1.3 UI/UX Craft Overhaul (Android):
 * 1. 3 focused onboarding pages, clean Page 1 greeting spec, invite weaving without banner.
 * 2. Randomized default character assignment persisted immediately from the full roster.
 * 3. Pre-1.1.3 upgrader detection and one-time character/Me intro gating + erasure reset.
 * 4. Source-level invariants preventing regressions (no invite dismiss card, no dev contact on
 *    Notifications page, no standalone collision AlertDialog modal, accurate gesture copy).
 */
class Pre113UiUxOverhaulUnitTest {
    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? =
            data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            data[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            data[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                private var cleared = false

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

                override fun remove(key: String?) = apply {
                    if (key != null) pending[key] = REMOVED
                }

                override fun clear() = apply {
                    cleared = true
                    pending.clear()
                }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (cleared) data.clear()
                    for ((k, v) in pending) {
                        if (v === REMOVED) data.remove(k) else data[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private object REMOVED
    }

    @Test
    fun onboardingHasThreeFocusedPagesAndCleanWelcomeSpecs() {
        assertEquals(
            listOf(OnboardingPage.WELCOME, OnboardingPage.DEMO, OnboardingPage.NOTIFICATIONS),
            OnboardingPage.entries,
        )

        val coldLaunch =
            resolveOnboardingWelcomeSpec(
                hasUserId = false,
                invitationUsername = null,
                inviterName = null,
                inviterDisplayName = null,
                isGroupInvite = false,
                hasPendingInvitation = false,
            )
        assertEquals(WelcomePrimaryActionKind.CONTINUE_TO_DEMO, coldLaunch.primaryActionKind)
        assertTrue(coldLaunch.showSecondarySignIn)
        assertFalse(coldLaunch.hasInvitation)

        val namedInvite =
            resolveOnboardingWelcomeSpec(
                hasUserId = false,
                invitationUsername = "maya_handle",
                inviterName = "Maya",
                inviterDisplayName = null,
                isGroupInvite = false,
                hasPendingInvitation = true,
            )
        assertEquals(WelcomePrimaryActionKind.JOIN_INVITE_AS_GUEST, namedInvite.primaryActionKind)
        assertEquals("Maya", namedInvite.inviterDisplayName)
        assertTrue(namedInvite.showSecondarySignIn)
        assertTrue(namedInvite.hasInvitation)

        val usernameFallbackInvite =
            resolveOnboardingWelcomeSpec(
                hasUserId = false,
                invitationUsername = "qa_friend",
                inviterName = "   ",
                inviterDisplayName = null,
                isGroupInvite = false,
                hasPendingInvitation = false,
            )
        assertEquals(
            WelcomePrimaryActionKind.JOIN_INVITE_AS_GUEST,
            usernameFallbackInvite.primaryActionKind,
        )
        assertEquals("qa_friend", usernameFallbackInvite.inviterDisplayName)

        val groupInvite =
            resolveOnboardingWelcomeSpec(
                hasUserId = false,
                invitationUsername = "maya",
                inviterName = "Maya",
                inviterDisplayName = null,
                isGroupInvite = true,
                hasPendingInvitation = true,
            )
        assertEquals(WelcomePrimaryActionKind.SIGN_IN_GROUP_INVITE, groupInvite.primaryActionKind)
        assertFalse(
            "Group invite must never render a redundant second Sign in button",
            groupInvite.showSecondarySignIn,
        )

        val replaySignedIn =
            resolveOnboardingWelcomeSpec(
                hasUserId = true,
                invitationUsername = "maya",
                inviterName = "Maya",
                inviterDisplayName = null,
                isGroupInvite = false,
                hasPendingInvitation = true,
            )
        assertEquals(WelcomePrimaryActionKind.CONTINUE_TO_DEMO, replaySignedIn.primaryActionKind)
        assertFalse(replaySignedIn.showSecondarySignIn)
    }

    @Test
    fun randomizedDefaultCharacterDrawsAcrossFullRosterPersistsAndReRandomizesAfterErasure() {
        val roster = MirrorLocalVault.fullCharacterRoster()
        assertTrue("Expected full character roster (>10 species)", roster.size > 10)
        val sampled =
            (0 until 60)
                .map { seed -> MirrorLocalVault.pickRandomSpeciesId(roster, Random(seed)) }
                .toSet()
        assertTrue(
            "Default character picker must draw across roster, got only $sampled",
            sampled.size >= 10,
        )

        val tempRoot = Files.createTempDirectory("vipi-random-starter-").toFile()
        try {
            val vaultDir = File(tempRoot, "vault")
            val cacheDir = File(tempRoot, "cache")
            val picks = ArrayDeque(listOf("barn_owl", "capybara"))
            val picker: (List<String>) -> String = { available ->
                val chosen = picks.removeFirstOrNull() ?: available.first()
                check(chosen in available)
                chosen
            }
            val vault1 = MirrorLocalVault.createForDirectory(vaultDir, cacheDir, picker)
            assertNull(vault1.currentState.activeIdentity)
            val first = vault1.loadOrDefaultIdentity()
            assertEquals("barn_owl", first.speciesId)
            assertEquals(1L, first.revision)
            assertNotNull(vault1.currentState.activeIdentity)

            // Repeated reads and process restart keep the exact persisted character.
            assertEquals("barn_owl", vault1.loadOrDefaultIdentity().speciesId)
            val vault2 = MirrorLocalVault.createForDirectory(vaultDir, cacheDir, picker)
            assertEquals("barn_owl", vault2.loadOrDefaultIdentity().speciesId)
            assertEquals(1, picks.size)

            // Full account erasure wipes disk and lets the next launch pick a fresh character.
            vault2.eraseForTrigger(MirrorErasureTrigger.ACCOUNT_DELETION)
            assertNull(vault2.currentState.activeIdentity)
            assertEquals("capybara", vault2.loadOrDefaultIdentity().speciesId)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun upgradeCharacterIntroDetectionGatesOnlyUnseenPreV113AuthenticatedUpgraders() {
        val prefs = InMemorySharedPreferences()

        // Fresh signed-out launch is NOT a pre-1.1.3 upgrade.
        assertFalse(
            detectAndPersistPreV113Upgrade(
                prefs = prefs,
                isAuthenticated = false,
                isGuest = false,
                storedScreenIsFirstRun = true,
            )
        )
        assertFalse(prefs.getBoolean(PREF_HAD_PRE_V113_INSTALL, false))

        // Completing fresh 1.1.3 onboarding suppresses the upgrade intro permanently.
        markFreshV113OnboardingCompleted(prefs)
        assertTrue(prefs.getBoolean(PREF_COMPLETED_FRESH_V113_ONBOARDING, false))
        assertTrue(prefs.getBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, false))
        assertFalse(
            detectAndPersistPreV113Upgrade(
                prefs = prefs,
                isAuthenticated = true,
                isGuest = false,
                storedScreenIsFirstRun = false,
            )
        )

        // Account deletion clears all three flags cleanly.
        clearUpgradeCharacterIntroPrefs(prefs)
        assertFalse(prefs.contains(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO))
        assertFalse(prefs.contains(PREF_COMPLETED_FRESH_V113_ONBOARDING))
        assertFalse(prefs.contains(PREF_HAD_PRE_V113_INSTALL))

        // Authenticated pre-1.1.3 upgrader landing directly on HOME triggers detection once.
        assertTrue(
            detectAndPersistPreV113Upgrade(
                prefs = prefs,
                isAuthenticated = true,
                isGuest = false,
                storedScreenIsFirstRun = false,
            )
        )
        assertTrue(prefs.getBoolean(PREF_HAD_PRE_V113_INSTALL, false))
        assertTrue(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = false,
                isHomeVisible = true,
                isDeletionActive = false,
                hasCompletedProfile = true,
                hasSeenIntro = false,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )

        // Guarded off for guests, non-HOME floors, incomplete profiles, or active deletion.
        assertFalse(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = true,
                isHomeVisible = true,
                isDeletionActive = false,
                hasCompletedProfile = true,
                hasSeenIntro = false,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )
        assertFalse(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = false,
                isHomeVisible = false,
                isDeletionActive = false,
                hasCompletedProfile = true,
                hasSeenIntro = false,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )
        assertFalse(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = false,
                isHomeVisible = true,
                isDeletionActive = true,
                hasCompletedProfile = true,
                hasSeenIntro = false,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )
        assertFalse(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = false,
                isHomeVisible = true,
                isDeletionActive = false,
                hasCompletedProfile = false,
                hasSeenIntro = false,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )

        // Dismissing persists seen flag so subsequent launches never show it again.
        persistUpgradeCharacterIntroSeen(prefs)
        assertFalse(
            detectAndPersistPreV113Upgrade(
                prefs = prefs,
                isAuthenticated = true,
                isGuest = false,
                storedScreenIsFirstRun = false,
            )
        )
        assertFalse(
            shouldShowUpgradeCharacterIntro(
                isAuthenticated = true,
                isGuest = false,
                isHomeVisible = true,
                isDeletionActive = false,
                hasCompletedProfile = true,
                hasSeenIntro = true,
                completedFreshV113Onboarding = false,
                isPreV113Upgrade = true,
            )
        )
    }

    @Test
    fun guestClaimCollisionKeepsAccountSheetOpenOnEmailStepInline() {
        val collision =
            GuestClaimCollision(
                workOsAccessToken = "tok",
                workOsResult = JSONObject().put("access_token", "tok"),
                workOsUserId = "user_existing",
                authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
            )
        var capturedCollision: GuestClaimCollision? = null
        var step = MagicAuthStep.CHOOSER
        var sheetVisible = false
        applyGuestClaimAlreadyExistsState(
            setCollision = { capturedCollision = it },
            setInitialStep = { step = it },
            setShowSheet = { sheetVisible = it },
            collision = collision,
        )
        assertEquals(collision, capturedCollision)
        assertEquals(MagicAuthStep.EMAIL, step)
        assertTrue(sheetVisible)
    }

    @Test
    fun onboardingAndCollisionScreensEnforceRemovedClutterAndInlineContracts() {
        val onboardingSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboOnboarding.kt").readText(Charsets.UTF_8)
        assertFalse(onboardingSrc.contains("mambo-invitation-banner"))
        assertFalse(onboardingSrc.contains("mambo-dismiss-invitation"))
        assertFalse(onboardingSrc.contains("mambo_dismiss_invitation"))
        assertFalse(onboardingSrc.contains("mambo_see_how_it_works"))

        val notifSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboNotificationsPage.kt")
                .readText(Charsets.UTF_8)
        assertFalse(notifSrc.contains("DeveloperContactCard"))
        assertFalse(notifSrc.contains("OnboardingDeveloperContactSlot"))
        assertFalse(notifSrc.contains("Delivery Active"))

        val guestCoordSrc =
            File("src/main/java/co/fallsoft/vipi/app/GuestChatCoordinator.kt")
                .readText(Charsets.UTF_8)
        assertFalse(guestCoordSrc.contains("guest_collision_title"))
        assertTrue(guestCoordSrc.contains("applyGuestClaimAlreadyExistsState"))
        assertTrue(guestCoordSrc.contains("MagicAuthStep.${MagicAuthStep.EMAIL.name}"))

        val accountSheetSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboAccountSheet.kt").readText(Charsets.UTF_8)
        assertTrue(accountSheetSrc.contains("guest-collision-inline"))
        assertTrue(accountSheetSrc.contains("guest-collision-existing"))
        assertTrue(accountSheetSrc.contains("guest-collision-another-email"))

        val stringsXml = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        assertTrue(stringsXml.contains("Hold anywhere to peek in your language"))
        assertFalse(stringsXml.contains("hold a bubble", ignoreCase = true))
    }

    @Test
    fun step2RemovesCapabilityAtlasAndGridIconAndFallsBackAtlasTokenToSearch() {
        val omnibarSrc =
            File("src/main/java/co/fallsoft/vipi/horizon/UniversalOmnibarAndAtlas.kt")
                .readText(Charsets.UTF_8)
        assertFalse(omnibarSrc.contains("GridView"))
        assertFalse(omnibarSrc.contains("LiveCapabilityAtlasSheetContent"))
        assertFalse(omnibarSrc.contains("HorizonAtlasDestination"))
        assertFalse(omnibarSrc.contains("isAtlasOpen"))
        assertFalse(omnibarSrc.contains("tapOpenAtlas"))
        assertFalse(omnibarSrc.contains("ModalBottomSheet"))
        assertFalse(omnibarSrc.contains("Capability Atlas"))
        assertTrue(omnibarSrc.contains("onJumpToMe"))
        assertTrue(omnibarSrc.contains("omnibar_placeholder"))

        val coordSrc =
            File("src/main/java/co/fallsoft/vipi/app/SpatialShellCoordinator.kt")
                .readText(Charsets.UTF_8)
        assertFalse(coordSrc.contains("HorizonAtlasDestination"))
        assertFalse(coordSrc.contains("routeAtlasDestination"))
        assertFalse(coordSrc.contains("isAtlasOpen"))
        assertFalse(coordSrc.contains("dismissAtlas"))

        val rootSrc =
            File("src/main/java/co/fallsoft/vipi/app/SpatialShellRoot.kt").readText(Charsets.UTF_8)
        assertFalse(rootSrc.contains("isAtlasOpen"))
        assertFalse(rootSrc.contains("onSelectAtlasDestination"))
        assertFalse(rootSrc.contains("routeAtlasDestination"))

        val stringsXml = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        assertFalse(stringsXml.contains("omnibar_open_atlas_a11y"))
        assertFalse(stringsXml.contains("atlas_sheet_title"))
        assertFalse(stringsXml.contains("Capability Atlas"))

        val controller = UniversalOmnibarController { MeBotEngine() }
        controller.updateQuery("[atlas]")
        assertEquals(OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES, controller.routeDecision.kind)
    }

    @Test
    fun step2InboxPromptVisibilityPolicyEnforcesAllFourUnifiedRowsAndAutoClear() {
        assertTrue(
            InboxPromptVisibilityPolicy.shouldShowFindFriendRow(
                canCompose = true,
                hasFriendChats = false,
                searchActive = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowFindFriendRow(
                canCompose = true,
                hasFriendChats = true,
                searchActive = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowFindFriendRow(
                canCompose = true,
                hasFriendChats = false,
                searchActive = true,
            )
        )

        assertTrue(
            InboxPromptVisibilityPolicy.shouldShowDeveloperRow(
                canCompose = true,
                dismissed = false,
                developerEligible = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowDeveloperRow(
                canCompose = true,
                dismissed = true,
                developerEligible = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowDeveloperRow(
                canCompose = true,
                dismissed = false,
                developerEligible = false,
                searchActive = false,
                selectMode = false,
            )
        )

        assertFalse(
            InboxPromptVisibilityPolicy.hasCustomizedProfileOrCharacter(
                mirrorIdentityRevision = 1L,
                hasCompletedMeSetup = false,
            )
        )
        assertTrue(
            InboxPromptVisibilityPolicy.hasCustomizedProfileOrCharacter(
                mirrorIdentityRevision = 2L,
                hasCompletedMeSetup = false,
            )
        )
        assertTrue(
            InboxPromptVisibilityPolicy.hasCustomizedProfileOrCharacter(
                mirrorIdentityRevision = 1L,
                hasCompletedMeSetup = true,
            )
        )
        assertTrue(
            InboxPromptVisibilityPolicy.shouldShowProfileSetupRow(
                canCompose = true,
                dismissed = false,
                hasCustomizedProfile = false,
                hasProfileDestination = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowProfileSetupRow(
                canCompose = true,
                dismissed = false,
                hasCustomizedProfile = true,
                hasProfileDestination = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowProfileSetupRow(
                canCompose = true,
                dismissed = true,
                hasCustomizedProfile = false,
                hasProfileDestination = true,
                searchActive = false,
                selectMode = false,
            )
        )

        assertTrue(
            InboxPromptVisibilityPolicy.shouldShowNotificationRow(
                notificationEligible = true,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowNotificationRow(
                notificationEligible = false,
                searchActive = false,
                selectMode = false,
            )
        )
        assertFalse(
            InboxPromptVisibilityPolicy.shouldShowNotificationRow(
                notificationEligible = true,
                searchActive = true,
                selectMode = false,
            )
        )
    }

    @Test
    fun step2InboxUsesCleanDeveloperFirstChatRowsWithoutBoxedPromoCards() {
        val stringsXml = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        val devTitleMatch =
            Regex("""<string name="developer_contact_title"[^>]*>([^<]+)</string>""")
                .find(stringsXml)
        val devTitle = devTitleMatch?.groupValues?.get(1).orEmpty()
        assertTrue("Developer title should be non-empty", devTitle.isNotBlank())
        assertTrue(
            "Developer title must present the developer role first, got: $devTitle",
            devTitle.contains("developer", ignoreCase = true),
        )
        assertFalse(
            "Developer title must not show @rjuniyer handle, got: $devTitle",
            devTitle.contains("@rjuniyer", ignoreCase = true),
        )
        val devSubtitleMatch =
            Regex("""<string name="developer_contact_subtitle"[^>]*>([^<]+)</string>""")
                .find(stringsXml)
        val devSubtitle = devSubtitleMatch?.groupValues?.get(1).orEmpty()
        assertFalse(devSubtitle.contains("end-to-end encrypted", ignoreCase = true))
        assertTrue(stringsXml.contains("name=\"inbox_row_find_friend_title\""))
        assertTrue(stringsXml.contains("name=\"inbox_row_setup_profile_title\""))
        assertTrue(stringsXml.contains("name=\"inbox_row_notifications_subtitle\""))

        val devFileSrc =
            File("src/main/java/co/fallsoft/vipi/chat/DeveloperContactCard.kt")
                .readText(Charsets.UTF_8)
        assertFalse(devFileSrc.contains("fun DeveloperContactCard("))
        assertFalse(devFileSrc.contains("fun EmptyInboxUsernameRow("))
        assertFalse(devFileSrc.contains("EmptyInboxNotificationCard"))
        assertTrue(devFileSrc.contains("fun InboxPromptRow("))
        assertTrue(devFileSrc.contains("fun InboxFindFriendRow("))
        assertTrue(devFileSrc.contains("fun InboxDeveloperRow("))
        assertTrue(devFileSrc.contains("fun InboxProfileSetupRow("))
        assertTrue(devFileSrc.contains("fun InboxNotificationRow("))

        val inboxSrc =
            File("src/main/java/co/fallsoft/vipi/chat/ChatsInbox.kt").readText(Charsets.UTF_8)
        assertFalse(inboxSrc.contains("PopulatedInboxNotificationBanner"))
        assertFalse(inboxSrc.contains("hideFabForEmptyOnboarding"))
        assertTrue(inboxSrc.contains("InboxDeveloperRow"))
        assertTrue(inboxSrc.contains("InboxProfileSetupRow"))
        assertTrue(inboxSrc.contains("InboxNotificationRow"))

        val notifCardSrc =
            File("src/main/java/co/fallsoft/vipi/notifications/NotificationPromptCard.kt")
                .readText(Charsets.UTF_8)
        assertFalse(notifCardSrc.contains("fun EmptyInboxNotificationCard("))
        assertFalse(notifCardSrc.contains("fun PopulatedInboxNotificationBanner("))
        assertTrue(notifCardSrc.contains("fun rememberNotificationPromptRowState("))

        val onboardingNotifSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboNotificationsPage.kt")
                .readText(Charsets.UTF_8)
        assertFalse(
            "Skipping notifications during onboarding must not suppress the inbox row",
            onboardingNotifSrc.contains("dismissInboxPrompt"),
        )

        val erasureSrc =
            File("src/main/java/co/fallsoft/vipi/auth/AccountDeletion.kt").readText(Charsets.UTF_8)
        assertTrue(erasureSrc.contains("PREF_DEVELOPER_ROW_DISMISSED"))
        assertTrue(erasureSrc.contains("PREF_PROFILE_ROW_DISMISSED"))
        assertEquals("developerInboxRowDismissed", PREF_DEVELOPER_ROW_DISMISSED)
        assertEquals("profileSetupInboxRowDismissed", PREF_PROFILE_ROW_DISMISSED)
    }

    @Test
    fun onboardingPage2IsMinimalWithoutLanguageSelectorsDownloadsOrExtraOptions() {
        val demoSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboDemoPage.kt").readText(Charsets.UTF_8)
        val demoBody =
            demoSrc
                .substringAfter("internal fun MamboDemoPage(")
                .substringBefore("internal fun TourDownloadNetwork(")
        assertFalse(demoBody.contains("mambo-known-language"))
        assertFalse(demoBody.contains("mambo-target-language"))
        assertFalse(demoBody.contains("CompactLanguageField"))
        assertFalse(demoBody.contains("LanguageChoiceMenu"))
        assertFalse(demoBody.contains("mambo_i_speak"))
        assertFalse(demoBody.contains("mambo_im_learning"))
        assertFalse(demoBody.contains("confirmTourLanguages"))
        assertFalse(demoBody.contains("autoDownloadIfNeeded"))
        assertFalse(demoBody.contains("TourDownloadStatus("))
        assertFalse(demoBody.contains("TourDownloadNetwork("))
        assertFalse(demoBody.contains("tutorial-mode-"))
        assertFalse(demoBody.contains("mambo_shallow_detail"))
        assertFalse(demoBody.contains("mambo_deep_detail"))
        assertFalse(demoBody.contains("mambo_demo_detail"))
        assertTrue(demoBody.contains("downloadsEnabled = false"))
        assertTrue(demoBody.contains("minimalDemo = true"))
        assertTrue(demoBody.contains("showSpeechHelpOnlyAfterTap = true"))
        assertTrue(demoBody.contains("mode = ImmersionMode.FULL_MESSAGES"))

        val onboardingSrc =
            File("src/main/java/co/fallsoft/vipi/app/MamboOnboarding.kt").readText(Charsets.UTF_8)
        assertFalse(onboardingSrc.contains("previewMode"))
        assertFalse(onboardingSrc.contains("onModeChange"))

        val exampleSrc =
            File("src/main/java/co/fallsoft/vipi/immersion/BundledImmersionExample.kt")
                .readText(Charsets.UTF_8)
        assertTrue(exampleSrc.contains("minimalDemo: Boolean = false"))
        assertTrue(exampleSrc.contains("if (!minimalDemo)"))
        assertTrue(exampleSrc.contains("if (minimalDemo)"))
        assertTrue(exampleSrc.contains("R.string.mambo_demo_cue"))
        assertTrue(exampleSrc.contains("mambo-demo-cue"))

        val stringsXml = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        assertTrue(
            stringsXml.contains(
                """<string name="mambo_demo_heading" formatted="false">Chat in any language</string>"""
            )
        )
        assertTrue(
            stringsXml.contains(
                """<string name="mambo_demo_cue" formatted="false">Hold anywhere to peek · Tap to hear</string>"""
            )
        )
        assertFalse(stringsXml.contains("name=\"mambo_demo_detail\""))
    }
}
