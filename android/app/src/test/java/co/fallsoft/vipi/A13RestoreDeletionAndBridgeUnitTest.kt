package co.fallsoft.vipi

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.dispatchActivitySafely
import co.fallsoft.vipi.app.guestSafeScreens
import co.fallsoft.vipi.app.launchOnboardingLegalUrl
import co.fallsoft.vipi.app.resolveGuestSafeScreen
import co.fallsoft.vipi.app.resolveInitialScreenForState
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.AccountDeletionService
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionProbeResult
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionStore
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.shouldShowInboxErrorSignOut
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ImmersionBrowserBridge
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.notifications.shouldShowFullScreenCallGuidance
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit coverage for RC6-A13:
 * 1. Guest-safe process-restore redirection (sync & deferred hydration paths).
 * 2. `AccountDeletion.forceClearDeviceAndSignOut()` unconditional sign-out on `loadFailed`.
 * 3. `AccountDeletionService.probeAccount()` handling `(403, "account_deleted")`.
 * 4. `ImmersionBrowserBridge` same-origin `page1 -> page2` navigation epoch race.
 * 5. `OnboardingScreens` missing-handler `startActivity` safety, `NotificationSetup`
 *    `incomingCallAllowed` semantics, and `ChatsInbox` error-state Sign Out visibility.
 */
class A13RestoreDeletionAndBridgeUnitTest {
    private val authOnlyScreens =
        listOf(
            Screen.CONVERSATION,
            Screen.GROUPS,
            Screen.BACKUP,
            Screen.PROFILE,
            Screen.DELETE_ACCOUNT,
            Screen.NEW_CHAT,
        )

    @Test
    fun vipiModelSyncAndDeferredRestoreRedirectAuthOnlyScreensWhenSignedOut() {
        withTempDir { dir ->
            val userA = "user-a"
            val peerId = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val keyProvider = MemoryKeyProvider()
            val storage = DiskStorage()
            val authRecords = PrivateRecords(File(dir, "auth"), keyProvider, storage)
            val invites = PrivateRecords(File(dir, "invites"), keyProvider, storage)

            for (authScreen in authOnlyScreens) {
                for (savedUser in listOf(userA, null)) {
                    // 1. Synchronous startup with activeUserId == null must never stay on
                    // auth-only.
                    val syncApp = TestApplication(File(dir, "sync-${authScreen.name}-$savedUser"))
                    syncApp
                        .getSharedPreferences("preferences", 0)
                        .edit()
                        .putInt("onboardingVersion", 3)
                        .putString("onboardingStep", Screen.HOME.name)
                        .apply()
                    val syncHandle =
                        SavedStateHandle(
                            buildMap {
                                put("nav_screen", authScreen.name)
                                put("nav_selected_peer", peerId.toString())
                                put("nav_inbox_group", groupId.toString())
                                if (savedUser != null) put("nav_user_id", savedUser)
                            }
                        )
                    val syncModel =
                        VipiModel(
                            application = syncApp,
                            savedStateHandle = syncHandle,
                            translator = NoopTranslator,
                            workflow = NoopWorkflow,
                            inviteRecords = invites,
                            authentication =
                                Authentication(
                                    syncApp,
                                    authRecords,
                                    deferInitialSessionRead = false,
                                ),
                            tourStore = { error("unused") },
                            deferInitialDiskRead = false,
                        )
                    assertEquals(
                        "Sync restore must redirect $authScreen (savedUser=$savedUser) to HOME",
                        Screen.HOME,
                        syncModel.screen,
                    )
                    assertNull(syncModel.selectedPeer)
                    assertNull(syncModel.inboxGroup)

                    // 2. Deferred hydration resolving persistedUser == null must sanitize handle
                    // too.
                    val defApp = TestApplication(File(dir, "def-${authScreen.name}-$savedUser"))
                    defApp
                        .getSharedPreferences("preferences", 0)
                        .edit()
                        .putInt("onboardingVersion", 3)
                        .putString("onboardingStep", Screen.HOME.name)
                        .apply()
                    val defHandle =
                        SavedStateHandle(
                            buildMap {
                                put("nav_screen", authScreen.name)
                                put("nav_selected_peer", peerId.toString())
                                put("nav_inbox_group", groupId.toString())
                                if (savedUser != null) put("nav_user_id", savedUser)
                            }
                        )
                    val defModel =
                        VipiModel(
                            application = defApp,
                            savedStateHandle = defHandle,
                            translator = NoopTranslator,
                            workflow = NoopWorkflow,
                            inviteRecords = invites,
                            authentication =
                                Authentication(defApp, authRecords, deferInitialSessionRead = true),
                            tourStore = { error("unused") },
                            deferInitialDiskRead = true,
                        )
                    defModel.completeDeferredHydration(
                        deletionResult = null to false,
                        persistedUser = null,
                        persistedInvite = null,
                    )
                    assertEquals(
                        "Deferred restore must redirect $authScreen (savedUser=$savedUser) to HOME",
                        Screen.HOME,
                        defModel.screen,
                    )
                    assertEquals(Screen.HOME.name, defHandle.get<String>("nav_screen"))
                    assertNull(defHandle.get<String>("nav_user_id"))
                    assertNull(defModel.selectedPeer)
                    assertNull(defModel.inboxGroup)
                }
            }

            // 3. Deferred hydration with invite redirects auth-only screens to WELCOME.
            val inviteApp = TestApplication(File(dir, "invite"))
            val inviteHandle =
                SavedStateHandle(
                    mapOf("nav_screen" to Screen.CONVERSATION.name, "nav_user_id" to userA)
                )
            val inviteModel =
                VipiModel(
                    application = inviteApp,
                    savedStateHandle = inviteHandle,
                    translator = NoopTranslator,
                    workflow = NoopWorkflow,
                    inviteRecords = invites,
                    authentication =
                        Authentication(inviteApp, authRecords, deferInitialSessionRead = true),
                    tourStore = { error("unused") },
                    deferInitialDiskRead = true,
                )
            inviteModel.completeDeferredHydration(
                deletionResult = null to false,
                persistedUser = null,
                persistedInvite = PendingInvitation("tok_invite", owner = null, isGroup = false),
            )
            assertEquals(Screen.WELCOME, inviteModel.screen)
            assertEquals(Screen.WELCOME.name, inviteHandle.get<String>("nav_screen"))

            // 4. Guest-safe screens remain preserved when signed out; matching signed-in restores.
            for (safe in guestSafeScreens) {
                assertEquals(
                    safe,
                    resolveInitialScreenForState(
                        restoredNavScreen = safe,
                        restoredUserId = null,
                        storedScreen = Screen.HOME,
                        firstRunScreens =
                            setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL, Screen.ACCOUNT),
                        onboardingNeedsWelcomeStep = false,
                        activeUserId = null,
                        hasInvite = false,
                    ),
                )
            }
            assertEquals(
                Screen.HOME,
                resolveGuestSafeScreen(
                    Screen.DELETE_ACCOUNT,
                    activeUserId = null,
                    hasInvite = false,
                ),
            )
            assertEquals(
                Screen.WELCOME,
                resolveGuestSafeScreen(Screen.PROFILE, activeUserId = null, hasInvite = true),
            )

            // 5. Even corrupted storedScreen in prefs cannot open auth-only screen when signed out.
            assertEquals(
                Screen.HOME,
                resolveInitialScreenForState(
                    restoredNavScreen = null,
                    restoredUserId = null,
                    storedScreen = Screen.DELETE_ACCOUNT,
                    firstRunScreens =
                        setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL, Screen.ACCOUNT),
                    onboardingNeedsWelcomeStep = false,
                    activeUserId = null,
                    hasInvite = false,
                ),
            )

            // 6. Account mismatch with signed-in user B never restores user A's CONVERSATION.
            val userBRecords = PrivateRecords(File(dir, "auth-b"), keyProvider, storage)
            userBRecords.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user-b")
                        .put("accessToken", "tok-b")
                        .put("refreshToken", "rt-b")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val bApp = TestApplication(File(dir, "user-b"))
            val bHandle =
                SavedStateHandle(
                    mapOf(
                        "nav_screen" to Screen.CONVERSATION.name,
                        "nav_user_id" to userA,
                        "nav_selected_peer" to peerId.toString(),
                    )
                )
            val bModel =
                VipiModel(
                    application = bApp,
                    savedStateHandle = bHandle,
                    translator = NoopTranslator,
                    workflow = NoopWorkflow,
                    inviteRecords = invites,
                    authentication =
                        Authentication(bApp, userBRecords, deferInitialSessionRead = false),
                    tourStore = { error("unused") },
                    deferInitialDiskRead = false,
                )
            assertEquals(Screen.HOME, bModel.screen)
            assertNull(bModel.selectedPeer)

            // 7. Deferred hydration with matching persistedUser == userA preserves CONVERSATION
            // and account-scoped peer/group selections.
            val userARecords = PrivateRecords(File(dir, "auth-a-match"), keyProvider, storage)
            val aApp = TestApplication(File(dir, "user-a-match"))
            val aHandle =
                SavedStateHandle(
                    mapOf(
                        "nav_screen" to Screen.CONVERSATION.name,
                        "nav_user_id" to userA,
                        "nav_selected_peer" to peerId.toString(),
                        "nav_inbox_group" to groupId.toString(),
                    )
                )
            val aModel =
                VipiModel(
                    application = aApp,
                    savedStateHandle = aHandle,
                    translator = NoopTranslator,
                    workflow = NoopWorkflow,
                    inviteRecords = invites,
                    authentication =
                        Authentication(aApp, userARecords, deferInitialSessionRead = true),
                    tourStore = { error("unused") },
                    deferInitialDiskRead = true,
                )
            aModel.completeDeferredHydration(
                deletionResult = null to false,
                persistedUser = userA,
                persistedInvite = null,
            )
            assertEquals(Screen.CONVERSATION, aModel.screen)
            assertEquals(peerId, aModel.selectedPeer)
            assertEquals(groupId, aModel.inboxGroup)
            assertEquals(Screen.CONVERSATION.name, aHandle.get<String>("nav_screen"))
            assertEquals(userA, aHandle.get<String>("nav_user_id"))
        }
    }

    @Test
    fun forceClearDeviceAndSignOutSignsOutUnconditionallyOnLoadFailed() {
        val store = FakeDeletionStore(failLoad = true)
        var erased = 0
        val signedOutUsers = mutableListOf<String>()
        var currentSessionSignedOut = 0
        val deletion =
            AccountDeletion(
                store = store,
                service = NoopDeletionTransport,
                erase = { erased++ },
                signOut = { signedOutUsers += it },
                deferInitialLoad = false,
                signOutCurrentSession = { currentSessionSignedOut++ },
            )
        assertTrue(deletion.loadFailed)
        assertNull(deletion.pending)
        assertTrue(deletion.active)

        deletion.forceClearDeviceAndSignOut()

        assertEquals(1, currentSessionSignedOut)
        assertEquals(0, erased)
        assertTrue(signedOutUsers.isEmpty())
        assertEquals(1, store.removeCalls)
        assertFalse(deletion.active)
        assertFalse(deletion.loadFailed)
        assertFalse(deletion.terminalRecoveryAvailable)
        assertNull(deletion.notice)

        // A late deferred initial load error cannot resurrect loadFailed after force-clear.
        deletion.applyDeferredInitialLoad(null to true)
        assertFalse(deletion.loadFailed)
        assertFalse(deletion.active)

        // When a concrete record exists, erase + targeted signOut run without invoking
        // signOutCurrentSession (preserving cross-account isolation).
        val record =
            DeletionRecord(
                account = UUID.randomUUID(),
                userID = "user-del-1",
                secret = "a".repeat(43),
                createdAt = System.currentTimeMillis(),
                phase = DeletionRecord.Phase.PREPARED,
                localErased = false,
            )
        val recordStore = FakeDeletionStore(record = record)
        var recordErased = 0
        val recordSignedOut = mutableListOf<String>()
        var recordCurrentSignOut = 0
        val deletionWithRecord =
            AccountDeletion(
                store = recordStore,
                service = NoopDeletionTransport,
                erase = { recordErased++ },
                signOut = { recordSignedOut += it },
                deferInitialLoad = false,
                signOutCurrentSession = { recordCurrentSignOut++ },
            )
        deletionWithRecord.forceClearDeviceAndSignOut()
        assertEquals(1, recordErased)
        assertEquals(listOf("user-del-1"), recordSignedOut)
        assertEquals(0, recordCurrentSignOut)
        assertNull(recordStore.record)
        assertFalse(deletionWithRecord.active)
    }

    @Test
    fun probeAccountTreats403AccountDeletedAsGoneAndKeepsRestrictedAnd503Unknown() = runBlocking {
        withTempDir { dir ->
            val app = TestApplication(dir)
            val records = PrivateRecords(File(dir, "auth"), MemoryKeyProvider(), DiskStorage())
            val auth = Authentication(app, records, deferInitialSessionRead = true)
            val accountId = UUID.randomUUID()
            val record =
                DeletionRecord(
                    account = accountId,
                    userID = "user-probe",
                    secret = "b".repeat(43),
                    createdAt = System.currentTimeMillis(),
                )

            suspend fun probeWith(block: suspend () -> JSONObject): DeletionProbeResult =
                AccountDeletionService(auth) { block() }.probeAccount(record)

            assertEquals(
                DeletionProbeResult.ACCOUNT_GONE,
                probeWith { throw ServiceFailure(403, "account_deleted") },
            )
            assertEquals(
                DeletionProbeResult.UNKNOWN,
                probeWith { throw ServiceFailure(403, "account_restricted") },
            )
            assertEquals(
                DeletionProbeResult.UNKNOWN,
                probeWith { throw ServiceFailure(403, "account_suspended") },
            )
            assertEquals(
                DeletionProbeResult.UNKNOWN,
                probeWith { throw ServiceFailure(503, "service_unavailable") },
            )
            assertEquals(
                DeletionProbeResult.UNKNOWN,
                probeWith { throw ServiceFailure(429, "rate_limited") },
            )
            assertEquals(
                DeletionProbeResult.UNKNOWN,
                probeWith { throw IOException("offline") },
            )
            assertEquals(
                DeletionProbeResult.ACCOUNT_GONE,
                probeWith { throw ServiceFailure(404, "profile_required") },
            )
            assertEquals(
                DeletionProbeResult.ACCOUNT_GONE,
                probeWith { throw ServiceFailure(410, "gone") },
            )
            assertEquals(
                DeletionProbeResult.NEEDS_SIGN_IN,
                probeWith { throw ServiceFailure(401, "invalid_token") },
            )
            assertEquals(
                DeletionProbeResult.NEEDS_SIGN_IN,
                probeWith { throw Authentication.SignInRequired() },
            )
            assertEquals(
                DeletionProbeResult.ACCOUNT_ACTIVE,
                probeWith { JSONObject().put("id", accountId.toString()) },
            )
            assertEquals(
                DeletionProbeResult.ACCOUNT_GONE,
                probeWith { JSONObject().put("id", UUID.randomUUID().toString()) },
            )

            try {
                probeWith { throw CancellationException("cancelled") }
                fail("CancellationException must never be swallowed")
            } catch (_: CancellationException) {
                // expected
            }
        }
    }

    @Test
    fun immersionBridgeSameOriginNavigationDropsStaleProxyAndDeliversInitToPage2() {
        val origin = "https://example.com"
        val nonce = "vipi-hello-test-nonce"
        val page1Token = Any()
        val page2Token = Any()
        val page1Messages = mutableListOf<String>()
        val page2Messages = mutableListOf<String>()
        val bridge = ImmersionBrowserBridge(domScriptSource = "") {}

        fun helloJson(resumed: Boolean = false) =
            JSONObject()
                .put("type", "bridgeHello")
                .put("nonce", nonce)
                .put("resumed", resumed)
                .toString()

        // Page 1 handshake & attach (epoch 1).
        val epoch1 = bridge.onNavigationStarted()
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { page1Messages += it },
                replyEpoch = epoch1,
            )
        )
        bridge.attachDocumentStartConfig(origin, """{"page":1}""")
        assertEquals(1, page1Messages.size)
        assertEquals(1, JSONObject(page1Messages[0]).getJSONObject("config").getInt("page"))

        // Order B: same-origin navigation to page2 where onPageFinished attaches BEFORE page2
        // hello.
        val epoch2 = bridge.onNavigationStarted()
        assertTrue(epoch2 > epoch1)
        assertEquals("destroy", JSONObject(page1Messages.last()).getString("type"))
        page1Messages.clear()

        // Sending commands after navigation start must NOT leak into page1's dying proxy.
        bridge.sendJson("""{"type":"setMode","mode":"off"}""")
        assertTrue(page1Messages.isEmpty())

        bridge.attachDocumentStartConfig(origin, """{"page":2}""")
        assertTrue(
            "init for page2 must NEVER be posted into page1's dying proxy",
            page1Messages.isEmpty(),
        )

        // Late stale bridgeHello from page1 (production default replyEpoch AND explicit epoch1)
        // must be dropped without stealing pending init or activating page1's retired proxy.
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { page1Messages += it },
            )
        )
        assertTrue(
            "Retired page1 proxy must be rejected even with production default replyEpoch",
            page1Messages.isEmpty(),
        )
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { page1Messages += it },
                replyEpoch = epoch1,
            )
        )
        assertTrue(page1Messages.isEmpty())

        // Stale BFCache resumed hello (both explicit old epoch AND default epoch) while page2 has
        // queued pendingInitConfigJson must NOT steal page2's config or overwrite its proxy.
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(resumed = true),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { page1Messages += it },
                replyEpoch = epoch1,
            )
        )
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(resumed = true),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { page1Messages += it },
            )
        )
        assertTrue(
            "BFCache resumed hello must never steal forward page2 pendingInitConfigJson",
            page1Messages.isEmpty(),
        )

        // Wrong origin / wrong nonce must NOT steal pending init.
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = "https://other.example",
                expectedNonce = nonce,
                replyToken = Any(),
                postMessage = { fail("Wrong origin must never receive init") },
                replyEpoch = epoch2,
            )
        )
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = JSONObject().put("type", "bridgeHello").put("nonce", "wrong").toString(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = Any(),
                postMessage = { fail("Wrong nonce must never receive init") },
                replyEpoch = epoch2,
            )
        )

        // Real page2 bridgeHello (epoch2) receives pending init cleanly!
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page2Token,
                postMessage = { page2Messages += it },
                replyEpoch = epoch2,
            )
        )
        assertEquals(1, page2Messages.size)
        val initObj = JSONObject(page2Messages[0])
        assertEquals("init", initObj.getString("type"))
        assertEquals(2, initObj.getJSONObject("config").getInt("page"))

        // Order A: navigation to page3 where page3's bridgeHello arrives BEFORE onPageFinished.
        val page3Messages = mutableListOf<String>()
        val epoch3 = bridge.onNavigationStarted()
        assertTrue(epoch3 > epoch2)
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = Any(),
                postMessage = { page3Messages += it },
                replyEpoch = epoch3,
            )
        )
        assertTrue(page3Messages.isEmpty())
        bridge.attachDocumentStartConfig(origin, """{"page":3}""")
        assertEquals(1, page3Messages.size)
        assertEquals("init", JSONObject(page3Messages[0]).getString("type"))
        assertEquals(3, JSONObject(page3Messages[0]).getJSONObject("config").getInt("page"))

        // BFCache resume after navigation restores lastInitConfigJson for the same origin cleanly.
        val resumedMessages = mutableListOf<String>()
        val epoch4 = bridge.onNavigationStarted()
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(resumed = true),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = Any(),
                postMessage = { resumedMessages += it },
                replyEpoch = epoch4,
            )
        )
        assertEquals(1, resumedMessages.size)
        assertEquals("init", JSONObject(resumedMessages[0]).getString("type"))
        assertEquals(3, JSONObject(resumedMessages[0]).getJSONObject("config").getInt("page"))

        // Cross-origin A -> B -> goBack(A) BFCache must NEVER leak origin B's config to origin A.
        val originB = "https://other.example"
        val originBMessages = mutableListOf<String>()
        val epoch5 = bridge.onNavigationStarted()
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(),
                originStr = originB,
                expectedNonce = nonce,
                replyToken = Any(),
                postMessage = { originBMessages += it },
                replyEpoch = epoch5,
            )
        )
        bridge.attachDocumentStartConfig(originB, """{"page":99,"origin":"b"}""")
        assertEquals(1, originBMessages.size)
        assertEquals(99, JSONObject(originBMessages[0]).getJSONObject("config").getInt("page"))

        val backToAMessages = mutableListOf<String>()
        val epoch6 = bridge.onNavigationStarted()
        assertTrue(epoch6 > epoch5)
        assertTrue(
            bridge.tryHandleBridgeHello(
                raw = helloJson(resumed = true),
                originStr = origin,
                expectedNonce = nonce,
                replyToken = page1Token,
                postMessage = { backToAMessages += it },
            )
        )
        assertTrue(
            "Cross-origin goBack(A) must never receive origin B's lastInitConfigJson",
            backToAMessages.isEmpty(),
        )
        // And commands sent after rejected cross-origin resume must not reach origin A or B.
        bridge.sendJson("""{"type":"setMode","mode":"off"}""")
        assertTrue(backToAMessages.isEmpty())
    }

    @Test
    fun onboardingActivitySafetyNotificationSetupAndInboxSignOutPolicies() {
        val dispatched = mutableListOf<Intent>()
        val okIntent = Intent()
        assertTrue(dispatchActivitySafely(okIntent) { dispatched += it })
        assertEquals(listOf(okIntent), dispatched)
        assertFalse(
            dispatchActivitySafely(Intent()) { throw ActivityNotFoundException("no browser") }
        )
        assertFalse(dispatchActivitySafely(Intent()) { throw SecurityException("restricted") })
        withTempDir { dir ->
            val app = TestApplication(dir)
            // Under android.jar unit-test stubs Uri.parse returns null; guard must return false.
            assertFalse(launchOnboardingLegalUrl(app, "https://mambovipi.app/terms.html") {})
        }

        // Full-screen call guidance depends on incomingCallAllowed, not muted message channel.
        assertTrue(
            shouldShowFullScreenCallGuidance(
                sdkInt = 34,
                notificationsAllowed = false,
                fullScreenAllowed = false,
                incomingCallAllowed = true,
            )
        )
        assertFalse(
            shouldShowFullScreenCallGuidance(
                sdkInt = 34,
                notificationsAllowed = true,
                fullScreenAllowed = false,
                incomingCallAllowed = false,
            )
        )
        assertFalse(
            shouldShowFullScreenCallGuidance(
                sdkInt = 34,
                notificationsAllowed = false,
                fullScreenAllowed = true,
                incomingCallAllowed = true,
            )
        )
        assertFalse(
            shouldShowFullScreenCallGuidance(
                sdkInt = 33,
                notificationsAllowed = false,
                fullScreenAllowed = false,
                incomingCallAllowed = true,
            )
        )
        assertFalse(
            shouldShowFullScreenCallGuidance(
                sdkInt = 34,
                notificationsAllowed = false,
                fullScreenAllowed = false,
                incomingCallAllowed = false,
            )
        )

        // Inbox Sign Out escape hatch shows only when signed in, idle, and showing an error/notice.
        assertFalse(shouldShowInboxErrorSignOut(null, "err", null, chatBusy = false))
        assertFalse(shouldShowInboxErrorSignOut("user-1", "err", null, chatBusy = true))
        assertFalse(shouldShowInboxErrorSignOut("user-1", null, null, chatBusy = false))
        assertTrue(shouldShowInboxErrorSignOut("user-1", "vault failed", null, chatBusy = false))
        assertTrue(shouldShowInboxErrorSignOut("user-1", null, "server notice", chatBusy = false))
    }

    private inline fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("vipi-a13-").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private class FakeDeletionStore(
        var record: DeletionRecord? = null,
        private val failLoad: Boolean = false,
    ) : DeletionStore {
        var removeCalls = 0

        override fun load(): DeletionRecord? {
            if (failLoad) throw IOException("keystore unreadable")
            return record
        }

        override fun save(record: DeletionRecord) {
            this.record = record
        }

        override fun remove() {
            removeCalls++
            record = null
        }
    }

    private object NoopDeletionTransport : DeletionTransport {
        override suspend fun submit(record: DeletionRecord): JSONObject = error("unused")

        override suspend fun status(record: DeletionRecord): JSONObject = error("unused")
    }

    private object NoopTranslator : LanguageTranslation {
        override suspend fun prepare(
            source: String,
            target: String,
            cellularAllowed: Boolean,
        ) = Unit

        override suspend fun translate(text: String, source: String, target: String): String = text

        override fun close() = Unit
    }

    private object NoopWorkflow : VipiWorkflowBoundary {
        override fun transport(authentication: Authentication, userID: String): ChatTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject = JSONObject()
            }

        override fun requestPush(context: Context, registration: Boolean) = Unit

        override fun cancelPush(context: Context) = Unit

        override fun foregroundEvents(
            scope: CoroutineScope,
            authentication: Authentication,
            chat: ChatSession,
        ): ForegroundInboxEvents = error("unused")
    }

    private class MemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }

        override fun deleteKey(alias: String) {
            keys.remove(alias)
        }
    }

    private class DiskStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            val tmp = File(baseFile.parentFile, "${baseFile.name}.new")
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (baseFile.exists()) baseFile.delete()
            check(tmp.renameTo(baseFile)) { "rename failed" }
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    @Test
    fun clearAccountUiStateResetsInMemoryAndPersistedUpgradeCharacterIntroFlags() {
        val dir = Files.createTempDirectory("vipi-upgrade-reset-test").toFile()
        try {
            val keyProvider = MemoryKeyProvider()
            val storage = DiskStorage()

            // Case 1: pre-1.1.3 upgrade flag active in memory (`isPreV113Upgrade = true`)
            val upgradeDir = File(dir, "upgrader").apply { mkdirs() }
            val upgradeApp = TestApplication(upgradeDir)
            val upgradePrefs = upgradeApp.getSharedPreferences("preferences", 0)
            upgradePrefs
                .edit()
                .putBoolean(co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL, true)
                .apply()
            val upgradeModel =
                VipiModel(
                    application = upgradeApp,
                    savedStateHandle = SavedStateHandle(),
                    translator = NoopTranslator,
                    workflow = NoopWorkflow,
                    inviteRecords =
                        PrivateRecords(File(upgradeDir, "invites"), keyProvider, storage),
                    authentication =
                        Authentication(
                            upgradeApp,
                            PrivateRecords(File(upgradeDir, "auth"), keyProvider, storage),
                            deferInitialSessionRead = false,
                        ),
                    tourStore = { error("unused") },
                    deferInitialDiskRead = false,
                )
            assertEquals(Triple(false, false, true), upgradeModel.upgradeCharacterIntroState())
            upgradeModel.clearAccountUiState(signedOutUser = "upgrader-user")
            assertEquals(Triple(false, false, false), upgradeModel.upgradeCharacterIntroState())
            assertFalse(upgradePrefs.contains(co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL))

            // Case 2: seen & completed fresh v1.1.3 onboarding flags active in memory
            val freshDir = File(dir, "fresh").apply { mkdirs() }
            val freshApp = TestApplication(freshDir)
            val freshPrefs = freshApp.getSharedPreferences("preferences", 0)
            freshPrefs
                .edit()
                .putBoolean(co.fallsoft.vipi.app.PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, true)
                .putBoolean(co.fallsoft.vipi.app.PREF_COMPLETED_FRESH_V113_ONBOARDING, true)
                .putBoolean(co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL, true)
                .apply()
            val freshModel =
                VipiModel(
                    application = freshApp,
                    savedStateHandle = SavedStateHandle(),
                    translator = NoopTranslator,
                    workflow = NoopWorkflow,
                    inviteRecords = PrivateRecords(File(freshDir, "invites"), keyProvider, storage),
                    authentication =
                        Authentication(
                            freshApp,
                            PrivateRecords(File(freshDir, "auth"), keyProvider, storage),
                            deferInitialSessionRead = false,
                        ),
                    tourStore = { error("unused") },
                    deferInitialDiskRead = false,
                )
            assertEquals(Triple(true, true, false), freshModel.upgradeCharacterIntroState())
            freshModel.clearAccountUiState(signedOutUser = "fresh-user")
            assertEquals(Triple(false, false, false), freshModel.upgradeCharacterIntroState())
            assertFalse(
                freshPrefs.contains(co.fallsoft.vipi.app.PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO)
            )
            assertFalse(
                freshPrefs.contains(co.fallsoft.vipi.app.PREF_COMPLETED_FRESH_V113_ONBOARDING)
            )
            assertFalse(freshPrefs.contains(co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL))
        } finally {
            dir.deleteRecursively()
        }
    }

    private class TestApplication(private val rootDir: File) : Application() {
        private val prefsByName = ConcurrentHashMap<String, InMemorySharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(values)

        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (values[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (values[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (values[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                private var clearAll = false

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
                    if (key != null) pending[key] = null
                }

                override fun clear() = apply { clearAll = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clearAll) values.clear()
                    for ((k, v) in pending) {
                        if (v == null) values.remove(k) else values[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
