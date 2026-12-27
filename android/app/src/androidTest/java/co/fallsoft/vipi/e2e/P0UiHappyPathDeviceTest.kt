package co.fallsoft.vipi.e2e

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.SettingsView
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ChatsInbox
import co.fallsoft.vipi.chat.EditDisplayNameDialog
import co.fallsoft.vipi.chat.FriendConversationScreen
import co.fallsoft.vipi.chat.ProfileSetupScreen
import co.fallsoft.vipi.chat.VipiLivingProfileData
import co.fallsoft.vipi.chat.VipiProfileSelfActions
import co.fallsoft.vipi.chat.VipiProfileShell
import co.fallsoft.vipi.chat.VipiProfileShellMode
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.groups.GroupConversationScreen
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.rememberWaterClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * Live UI-driven happy-path verification on real Pixel 6 against real local vipi-backend + PG16
 * (Alembic 20261226_01).
 *
 * Drives the ACTUAL production Compose screens wired to real ChatSession / GroupsSession /
 * ServiceClient with zero mocked repositories. Skips hermetically unless `-e vipiP0UiLive true`.
 */
class P0UiHappyPathDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val tag = "VipiP0UiLive"

    private fun log(msg: String) {
        Log.i(tag, msg)
        println("[$tag] $msg")
    }

    private fun isolatedContext(base: Context, label: String): Context {
        val root = File(base.cacheDir, "p0-ui-$label-${UUID.randomUUID()}").apply { mkdirs() }
        val prefsCache = HashMap<String, SharedPreferences>()
        return object : Application() {
            init {
                attachBaseContext(base)
            }

            override fun getApplicationContext(): Context = this

            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }

            override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }

            override fun getDatabasePath(name: String): File =
                File(root, "databases/$name").apply { parentFile?.mkdirs() }

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                prefsCache.getOrPut(name) {
                    base.getSharedPreferences("p0ui_${label}_${root.name}_$name", mode)
                }
        }
    }

    private fun httpJson(
        url: String,
        method: String = "GET",
        body: JSONObject? = null,
        bearer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JSONObject =
        (URL(url).openConnection() as HttpURLConnection).run {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 25_000
            setRequestProperty("Content-Type", "application/json")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = responseCode
            val stream = if (code in 200..299) inputStream else errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            disconnect()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code $method $url -> $raw")
            }
            if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }

    private fun postScreenshot(ctrlUrl: String, name: String) {
        compose.waitForIdle()
        Thread.sleep(500)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        requireNotNull(bitmap) { "uiAutomation.takeScreenshot() returned null for $name" }
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val bytes = baos.toByteArray()
        (URL("$ctrlUrl/save-shot/pixel6/$name").openConnection() as HttpURLConnection).run {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("Content-Type", "application/octet-stream")
            outputStream.use { it.write(bytes) }
            val code = responseCode
            disconnect()
            check(code in 200..299) { "Failed uploading screenshot $name: HTTP $code" }
        }
        log("SHOT pixel6/$name (${bytes.size} bytes)")
    }

    private fun setModelChat(model: VipiModel, chat: ChatSession?) {
        val field =
            VipiModel::class.java.getDeclaredField("chat\$delegate").apply {
                isAccessible = true
            }
        @Suppress("UNCHECKED_CAST") val state = field.get(model) as MutableState<Any?>
        state.value = chat
    }

    private fun randomDeviceSecret(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun writeSession(ctx: Context, subject: String, accessToken: String) {
        PrivateRecords(ctx)
            .write(
                "session",
                IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", subject)
                        .put("accessToken", accessToken)
                        .put("refreshToken", "p0-ui-live-fixture")
                ),
            )
    }

    private suspend fun createReadyPeer(
        base: Context,
        relayUrl: String,
        ctrlUrl: String,
        label: String,
        username: String,
        displayName: String,
    ): Pair<ChatSession, JSONObject> {
        val minted =
            withContext(Dispatchers.IO) {
                httpJson(
                    "$ctrlUrl/mint-token",
                    "POST",
                    JSONObject()
                        .put("subject", "user_${label}_${UUID.randomUUID().toString().take(8)}"),
                )
            }
        val subject = minted.getString("subject")
        val token = minted.getString("access_token")
        val ctx = isolatedContext(base, label)
        writeSession(ctx, subject, token)
        val transport = ServiceClient(Authentication(ctx), subject, relayUrl)
        val session = ChatSession(ctx, transport, subject)
        session.start()
        if (session.needsProfile) {
            session.createProfile(username, displayName)
        }
        check(session.ready) { "Peer $label not ready: ${session.notice}" }
        return session to minted
    }

    @Test
    fun verifyAllFourUiHappyPathsLiveOnPixel6() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Pass -e vipiP0UiLive true", args.getString("vipiP0UiLive") == "true")
        val relayUrl = args.getString("relayUrl") ?: "http://127.0.0.1:19423"
        val ctrlUrl = args.getString("ctrlUrl") ?: "http://127.0.0.1:19424"

        val status = httpJson("$ctrlUrl/status")
        val trustRoot = status.getString("trust_root_public_key")
        val defaultPeerUsername = status.getString("guest_default_peer_username")
        log("Connected to live PG16 backend alembic=${status.getString("alembic_revision")}")

        VipiTrustRoot.testExtraPublicKeyBase64 = trustRoot
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val model = VipiModel(base.applicationContext as Application)
        val runSuffix = UUID.randomUUID().toString().replace("-", "").take(6)

        val closeables = mutableListOf<ChatSession>()
        try {
            // Seed Maya Chen & Kenji Sato as real PG16 users with real keys (unique usernames ->
            // idempotent).
            val mayaUsername = "maya_px6_$runSuffix"
            val (mayaChat, _) =
                runBlocking {
                    withContext(Dispatchers.Main.immediate) {
                        createReadyPeer(
                            base,
                            relayUrl,
                            ctrlUrl,
                            "maya",
                            mayaUsername,
                            "Maya Chen",
                        )
                    }
                }
            closeables += mayaChat
            val mayaId = requireNotNull(mayaChat.profile).id

            val (kenjiChat, _) =
                runBlocking {
                    withContext(Dispatchers.Main.immediate) {
                        createReadyPeer(
                            base,
                            relayUrl,
                            ctrlUrl,
                            "kenji",
                            "kenji_$runSuffix",
                            "Kenji Sato",
                        )
                    }
                }
            closeables += kenjiChat
            val kenjiId = requireNotNull(kenjiChat.profile).id
            log("Seeded peers maya=$mayaId (@$defaultPeerUsername), kenji=$kenjiId")

            // =========================================================================
            // FLOW 1: Live Guest Claim -> Router -> Finish your profile -> Cold Relaunch ->
            // Continue
            // =========================================================================
            val guestDeviceId = UUID.randomUUID()
            val guestDeviceSecret = randomDeviceSecret()
            val guestResp =
                httpJson(
                    "$relayUrl/v1/guest/sessions",
                    "POST",
                    JSONObject()
                        .put("device_id", guestDeviceId.toString())
                        .put("device_secret", guestDeviceSecret)
                        .put("invite_username", mayaUsername),
                )
            val guestAccessToken = guestResp.getString("access_token")
            val guestAccountId = UUID.fromString(guestResp.getString("id"))
            val claimMinted =
                httpJson(
                    "$ctrlUrl/mint-token",
                    "POST",
                    JSONObject()
                        .put("subject", "user_claimed_px6_$runSuffix")
                        .put("email", "alex.px6.$runSuffix@example.invalid"),
                )
            val claimSub = claimMinted.getString("subject")
            val claimToken = claimMinted.getString("access_token")
            val claimResp =
                httpJson(
                    "$relayUrl/v1/guest/claim",
                    "POST",
                    JSONObject().put("workos_access_token", claimToken),
                    bearer = guestAccessToken,
                    extraHeaders =
                        mapOf(
                            "X-Vipi-Device-ID" to guestDeviceId.toString(),
                            "X-Vipi-Device-Secret" to guestDeviceSecret,
                        ),
                )
            log(
                "Claimed guest -> ${claimResp.optJSONObject("user")?.optString("onboarding_state")}"
            )

            val pgAfterClaim = httpJson("$ctrlUrl/pg/user?subject=$claimSub")
            assertEquals("IDENTITY_REQUIRED", pgAfterClaim.getString("onboarding_state"))
            assertEquals(guestAccountId.toString(), pgAfterClaim.getString("id"))

            val mainCtx = isolatedContext(base, "px6main")
            // Seed the real guest vault's service-device + registered-device (mirrors
            // GuestChatCoordinator)
            val claimProfileJson = claimResp.optJSONObject("profile") ?: claimResp
            val claimSubHash =
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(claimSub.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            PrivateRecords(mainCtx).write("profile-$claimSubHash", claimProfileJson)
            val guestVault = MessageVault(mainCtx, guestAccountId)
            try {
                guestVault.transaction {
                    guestVault.put(
                        "local",
                        "service-device",
                        JSONObject()
                            .put("id", guestDeviceId.toString())
                            .put("secret", guestDeviceSecret)
                            .toString()
                            .toByteArray(Charsets.UTF_8),
                    )
                    guestVault.put(
                        "local",
                        "registered-device",
                        guestDeviceId.toString().toByteArray(Charsets.UTF_8),
                    )
                }
            } finally {
                guestVault.close()
            }
            writeSession(mainCtx, claimSub, claimToken)
            val mainTransport = ServiceClient(Authentication(mainCtx), claimSub, relayUrl)
            val mainChat1 = ChatSession(mainCtx, mainTransport, claimSub)
            closeables += mainChat1

            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mainChat1.start()
                    assertTrue(
                        "Expected needsIdentitySetup=true after guest claim",
                        mainChat1.needsIdentitySetup,
                    )
                }
            }
            // Cold relaunch mid-setup: fresh ChatSession calls GET /v1/me -> STILL
            // IDENTITY_REQUIRED
            val mainChat = ChatSession(mainCtx, mainTransport, claimSub)
            closeables += mainChat
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mainChat.start()
                    assertTrue(
                        "Cold relaunch mid-setup MUST keep needsIdentitySetup=true",
                        mainChat.needsIdentitySetup,
                    )
                }
            }

            // Route using VipiApp's exact rule: needsIdentitySetup -> Screen.PROFILE ->
            // ProfileSetupScreen
            var activeScreen by
                mutableStateOf(
                    if (mainChat.needsProfile || mainChat.needsIdentitySetup) Screen.PROFILE
                    else Screen.HOME
                )
            val flowStage = mutableStateOf("flow1")
            val showSelfShell = mutableStateOf(false)
            val showSelfEditDialog = mutableStateOf(false)
            val targetGroupId = mutableStateOf<UUID?>(null)

            compose.runOnIdle {
                model.authentication.userID = claimSub
                model.authentication.isGuest = false
                setModelChat(model, mainChat)
                model.navigate(activeScreen)
            }

            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .statusBarsPadding()
                    ) {
                        when (flowStage.value) {
                            "flow1" ->
                                Column(
                                    Modifier.fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(24.dp)
                                ) {
                                    ProfileSetupScreen(model)
                                }
                            "flow2" ->
                                if (showSelfShell.value) {
                                    val profile = mainChat.profile
                                    if (profile != null) {
                                        VipiProfileShell(
                                            mode =
                                                VipiProfileShellMode.Self(
                                                    profile =
                                                        VipiLivingProfileData(
                                                            id = profile.id,
                                                            displayName = profile.displayName,
                                                            username = profile.username,
                                                            isGuest = false,
                                                            localMinuteOfDay = 10 * 60 + 15,
                                                            localTimeLabel = "10:15 AM",
                                                            languagesSummary = "Japanese",
                                                        ),
                                                    actions =
                                                        VipiProfileSelfActions(
                                                            onEditDisplayName = {
                                                                showSelfEditDialog.value = true
                                                            }
                                                        ),
                                                )
                                        )
                                        if (showSelfEditDialog.value) {
                                            EditDisplayNameDialog(mainChat) {
                                                showSelfEditDialog.value = false
                                            }
                                        }
                                    }
                                } else {
                                    Column(
                                        Modifier.fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 20.dp, vertical = 16.dp)
                                    ) {
                                        SettingsView(model)
                                    }
                                }
                            "flow3" ->
                                FriendConversationScreen(
                                    chat = mainChat,
                                    peer = mayaId,
                                    source = "en",
                                    animateBackground = false,
                                    waterClock = rememberWaterClock(),
                                    back = {},
                                )
                            "flow4_inbox" ->
                                ChatsInbox(
                                    model = model,
                                    listState = rememberLazyListState(),
                                    waterClock = rememberWaterClock(),
                                )
                            "flow4_group" -> {
                                val gid = targetGroupId.value
                                val groups = mainChat.groups
                                val trans = gid?.let {
                                    mainChat.translationFor(ConversationRef.Group(it))
                                }
                                if (gid != null && groups != null && trans != null) {
                                    GroupConversationScreen(
                                        chat = mainChat,
                                        session = groups,
                                        groupID = gid,
                                        people =
                                            listOfNotNull(
                                                mayaChat.profile,
                                                kenjiChat.profile,
                                                mainChat.profile,
                                            ),
                                        translation = trans,
                                        source = "en",
                                        target = "es",
                                        defaultTarget = "es",
                                        targetUsesDefault = true,
                                        changeMode = { _: ImmersionMode -> },
                                        onLanguage = {},
                                        onUseDefaultLanguage = {},
                                        onInfo = {},
                                        onBack = {},
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Assert ProfileSetupScreen is shown (NOT Home!)
            compose.onNodeWithText("Set up your profile", substring = true).assertIsDisplayed()
            val nameNodeText =
                compose.onNodeWithTag("profile-name").fetchSemanticsNode().config.toString()
            val userNodeText =
                compose.onNodeWithTag("profile-username").fetchSemanticsNode().config.toString()
            assertFalse(
                "Name MUST NOT be Guest",
                nameNodeText.contains("TextSubstitution=Guest") ||
                    nameNodeText.contains("EditableText=[Guest]"),
            )
            assertFalse(
                "Username MUST NOT be g_<hex>",
                Regex("g_[0-9a-f]{12}").containsMatchIn(userNodeText),
            )
            postScreenshot(ctrlUrl, "flow1_finish_profile")

            // Type confirmed name + clean username & wait for live availability check
            val chosenHandle = "alex_px6_$runSuffix"
            compose.onNodeWithTag("profile-name").performTextClearance()
            compose.onNodeWithTag("profile-name").performTextInput("Alex Rivera")
            compose.onNodeWithTag("profile-username").performScrollTo().performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput(chosenHandle)
            compose.waitUntil(10_000) {
                compose
                    .onAllNodesWithText("Available", substring = false)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose
                .onNodeWithTag("profile-submit")
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            compose.waitUntil(15_000) {
                !mainChat.needsIdentitySetup && mainChat.profile != null && !mainChat.busy
            }

            val pgAfterComplete = httpJson("$ctrlUrl/pg/user?id=$guestAccountId")
            assertEquals("ACTIVE", pgAfterComplete.getString("onboarding_state"))
            assertEquals(chosenHandle, pgAfterComplete.getString("username"))
            assertTrue(
                "PG16 display_name must be encrypted at rest (enc:v1:...)",
                pgAfterComplete.getString("display_name").startsWith("enc:v1:"),
            )
            assertEquals("Alex Rivera", requireNotNull(mainChat.profile).displayName)
            assertTrue(
                "username_changed_at MUST be NULL right after complete-identity",
                pgAfterComplete.isNull("username_changed_at"),
            )
            log(
                "FLOW 1 PASS: Guest claim -> Finish your profile -> Cold Relaunch -> Continue -> ACTIVE (username_changed_at=NULL)"
            )

            // =========================================================================
            // FLOW 2: Tap-Name Display Name Edit (Settings & VipiProfileShell(.Self))
            // =========================================================================
            compose.runOnIdle { flowStage.value = "flow2" }
            compose.waitForIdle()
            assertEquals(
                "Settings MUST have ZERO redundant 'Display name' row",
                0,
                compose.onAllNodesWithText("Display name").fetchSemanticsNodes().size,
            )
            compose.onNodeWithText("Change username").assertIsDisplayed()
            compose.onNodeWithTag("settings-edit-display-name-header").performClick()
            compose.onNodeWithTag("edit-display-name-input").assertIsDisplayed()
            compose.onNodeWithTag("edit-display-name-input").performTextClearance()
            compose.onNodeWithTag("edit-display-name-input").performTextInput("Maya Chen-Lin")
            compose.onNodeWithTag("edit-display-name-save").performClick()
            compose.waitUntil(10_000) {
                mainChat.profile?.displayName == "Maya Chen-Lin" && !mainChat.busy
            }
            val pgAfterRename = httpJson("$ctrlUrl/pg/user?id=$guestAccountId")
            assertTrue(
                "PG16 display_name must stay encrypted at rest (enc:v1:...)",
                pgAfterRename.getString("display_name").startsWith("enc:v1:"),
            )
            assertNotEquals(
                "PG16 ciphertext must change after PATCH /v1/me rename",
                pgAfterComplete.getString("display_name"),
                pgAfterRename.getString("display_name"),
            )
            // Verify fresh GET /v1/me returns decrypted "Maya Chen-Lin"
            val meAfterRename = httpJson("$relayUrl/v1/me", bearer = claimToken)
            assertEquals("Maya Chen-Lin", meAfterRename.getString("display_name"))
            compose.onNodeWithText("Maya Chen-Lin").assertIsDisplayed()
            postScreenshot(ctrlUrl, "flow2_settings_renamed")

            // Also verify tapping name in VipiProfileShell(.Self) opens EditDisplayNameDialog
            compose.runOnIdle { showSelfShell.value = true }
            compose.waitForIdle()
            compose.onNodeWithTag("profile-shell-display-name-edit").performClick()
            compose.onNodeWithTag("edit-display-name-input").assertIsDisplayed()
            compose.onNodeWithTag("edit-display-name-cancel").performClick()
            log(
                "FLOW 2 PASS: Zero redundant Display name row, Settings + Self shell tap-name -> PATCH /v1/me -> Maya Chen-Lin"
            )

            // =========================================================================
            // FLOW 3: 1:1 Chat Header Tap -> VipiProfileShell(.Contact) + Clipboard + Share Toggle
            // + Blocked
            // =========================================================================
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mainChat.find(mayaUsername)
                    assertEquals(mayaId, mainChat.contacts[mayaId]?.id)
                }
            }
            compose.runOnIdle { flowStage.value = "flow3" }
            compose.waitForIdle()
            compose.onNodeWithTag("conversation-identity-trigger").performClick()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodes(hasTestTag("vipi-profile-shell-contact"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithTag("profile-shell-backdrop-unshared").assertIsDisplayed()
            compose.onNodeWithTag("contact-profile-quick-actions").assertIsDisplayed()
            compose.onNodeWithTag("contact-profile-media-drawer").assertIsDisplayed()
            compose.onNodeWithTag("contact-profile-language-bridge").assertIsDisplayed()
            compose
                .onNodeWithTag("contact-profile-privacy-safety")
                .performScrollTo()
                .assertIsDisplayed()

            // Tap @username -> verify OS clipboard contains "@<peer_username>"
            compose.onNodeWithTag("profile-shell-handle").performScrollTo().performClick()
            val clipboard = base.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(base)?.toString()
            assertEquals("@$mayaUsername", clipText)
            postScreenshot(ctrlUrl, "flow3_contact_profile")

            // Toggle "Share my language in this chat" and verify persistence across close + reopen
            val toggle = compose.onNodeWithTag("contact-profile-share-language-toggle")
            toggle.performScrollTo()
            val initiallyOn =
                try {
                    toggle.assert(isOn())
                    true
                } catch (_: AssertionError) {
                    false
                }
            toggle.performClick()
            compose.waitForIdle()
            val afterClick = if (initiallyOn) isOff() else isOn()
            compose.onNodeWithTag("contact-profile-share-language-toggle").assert(afterClick)
            // Dismiss sheet via real device back
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.pressBack()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodes(hasTestTag("vipi-profile-shell-contact"))
                    .fetchSemanticsNodes()
                    .isEmpty()
            }
            // Re-open and verify persisted state
            compose.onNodeWithTag("conversation-identity-trigger").performClick()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodes(hasTestTag("vipi-profile-shell-contact"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose
                .onNodeWithTag("contact-profile-share-language-toggle")
                .performScrollTo()
                .assert(afterClick)

            // Block peer & verify tapping header still opens VipiProfileShell(.Contact) showing
            // Unblock
            device.pressBack()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodes(hasTestTag("vipi-profile-shell-contact"))
                    .fetchSemanticsNodes()
                    .isEmpty()
            }
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mainChat.setBlocked(true, mayaId)
                }
            }
            compose.waitForIdle()
            compose.onNodeWithTag("conversation-identity-trigger").performClick()
            compose.waitUntil(5_000) {
                compose
                    .onAllNodes(hasTestTag("vipi-profile-shell-contact"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithTag("contact-profile-block").performScrollTo().assertIsDisplayed()
            compose
                .onNode(
                    hasTestTag("contact-profile-block").and(hasText("Unblock", substring = true))
                )
                .assertIsDisplayed()
            device.pressBack()
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mainChat.setBlocked(false, mayaId)
                }
            }
            log(
                "FLOW 3 PASS: 1:1 header -> VipiProfileShell(.Contact), clipboard=@$mayaUsername, share toggle persisted, blocked shows Unblock"
            )

            // =========================================================================
            // FLOW 4: HomeGroupInvitationsSection Tap Accept -> Live Production
            // GroupConversationScreen
            // =========================================================================
            val mayaGroups = requireNotNull(mayaChat.groups)
            val kenjiGroups = requireNotNull(kenjiChat.groups)
            val myGroups = requireNotNull(mainChat.groups)

            val kyotoGroup = runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    mayaChat.find("kenji_$runSuffix")
                    mayaChat.find(chosenHandle)
                    kenjiChat.find(mayaUsername)
                    mainChat.find(mayaUsername)
                    mainChat.find("kenji_$runSuffix")
                    // Establish Maya <-> Kenji as friends (accepted 1:1 contact) so Groups v2
                    // BootstrapRosterPacket from Maya auto-bootstraps Kenji cleanly.
                    mayaChat.sendWithFeatures(
                        "Hey Kenji — planning Kyoto!",
                        kenjiId,
                        co.fallsoft.vipi.chat.ChatFeatures.EMPTY,
                        silent = false,
                    )
                    mayaChat.synchronize()
                    kenjiChat.synchronize()
                    co.fallsoft.vipi.chat.MessageRequests.accept(
                        requireNotNull(kenjiChat.sessionVault),
                        mayaId,
                    )
                    co.fallsoft.vipi.chat.MessageRequests.accept(
                        requireNotNull(mainChat.sessionVault),
                        mayaId,
                    )
                    co.fallsoft.vipi.chat.MessageRequests.accept(
                        requireNotNull(mayaChat.sessionVault),
                        kenjiId,
                    )
                    val created =
                        requireNotNull(
                            mayaGroups.create("Kyoto Trip", setOf(kenjiId, guestAccountId))
                        ) {
                            "Maya failed creating Kyoto Trip: ${mayaGroups.notice}"
                        }
                    assertTrue(
                        "Maya failed inviting Kenji: ${mayaGroups.notice}",
                        mayaGroups.invite(requireNotNull(mayaGroups.group(created.id)), kenjiId),
                    )
                    assertTrue(
                        "Maya failed inviting Pixel 6 user: ${mayaGroups.notice}",
                        mayaGroups.invite(
                            requireNotNull(mayaGroups.group(created.id)),
                            guestAccountId,
                        ),
                    )
                    // Kenji accepts first so he can send a message in Kyoto Trip
                    withTimeout(15_000) {
                        while (kenjiGroups.invitations.none { it.group == created.id }) {
                            kenjiGroups.refresh()
                            delay(250)
                        }
                    }
                    val kenjiInvite = kenjiGroups.invitations.first { it.group == created.id }
                    kenjiGroups.answer(kenjiInvite, accept = true)
                    kenjiGroups.refresh()
                    mayaGroups.refresh()
                    myGroups.refresh()
                    created
                }
            }
            val myInvite = runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    withTimeout(15_000) {
                        while (myGroups.invitations.none { it.group == kyotoGroup.id }) {
                            myGroups.refresh()
                            delay(250)
                        }
                    }
                    myGroups.invitations.first { it.group == kyotoGroup.id }
                }
            }
            val inviteSuffix = myInvite.id.toString().lowercase()
            compose.runOnIdle { flowStage.value = "flow4_inbox" }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Kyoto Trip").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Invited by Maya Chen", substring = true).assertIsDisplayed()
            compose.onNodeWithTag("home-group-invite-join-$inviteSuffix").assertIsDisplayed()
            compose.onNodeWithTag("home-group-invite-decline-$inviteSuffix").assertIsDisplayed()
            postScreenshot(ctrlUrl, "flow4_invite_banner")

            // Tap ACTUAL Join group button
            compose.onNodeWithTag("home-group-invite-join-$inviteSuffix").performClick()
            compose.waitUntil(15_000) {
                myGroups.invitations.none { it.id == myInvite.id } &&
                    myGroups.group(kyotoGroup.id) != null
            }
            compose.onNodeWithText("Kyoto Trip").assertIsDisplayed()

            // After our account joined, Maya (admin) refreshes until all 3 members appear, approves
            // both,
            // sends a 2-message burst, and Kenji sends 1 message (real E2EE!).
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    withTimeout(20_000) {
                        while ((mayaGroups.group(kyotoGroup.id)?.members?.size ?: 0) < 3) {
                            mayaChat.synchronize()
                            mayaGroups.refresh()
                            delay(300)
                        }
                    }
                    // Back-to-back approveJoin for Kenji + Pixel 6 with ZERO sync between them and
                    // ZERO manual sendResyncToMember — verifies the epoch-bump / partial-roster
                    // SKDM race fix live!
                    listOf(kenjiId, guestAccountId).forEach { memberId ->
                        if (!mayaGroups.approved(kyotoGroup.id, memberId)) {
                            val active = requireNotNull(mayaGroups.group(kyotoGroup.id))
                            mayaGroups.approveJoin(active, memberId)
                            log(
                                "Maya approveJoin($memberId) -> approved=${mayaGroups.approved(kyotoGroup.id, memberId)} notice=${mayaGroups.notice}"
                            )
                        }
                    }
                    // Now sync both joined members — both MUST auto-bootstrap cleanly without
                    // manual resync!
                    repeat(20) { round ->
                        mayaChat.synchronize()
                        kenjiChat.synchronize()
                        mainChat.synchronize()
                        mayaGroups.refresh()
                        kenjiGroups.refresh()
                        myGroups.refresh()
                        val kp = kenjiGroups.pendingApprovals(kyotoGroup.id)
                        val mp = myGroups.pendingApprovals(kyotoGroup.id)
                        log(
                            "Sync round=$round mayaApproved=[k=${mayaGroups.approved(kyotoGroup.id, kenjiId)},p=${mayaGroups.approved(kyotoGroup.id, guestAccountId)}] " +
                                "kenjiApproved=${kenjiGroups.approved(kyotoGroup.id, kenjiId)} kenjiPending=${kp.size} " +
                                "myApproved=${myGroups.approved(kyotoGroup.id, guestAccountId)} myPending=${mp.size}"
                        )
                        kp.forEach {
                            if (kenjiGroups.canBootstrap(it)) kenjiGroups.confirmBootstrap(it)
                        }
                        mp.forEach { if (myGroups.canBootstrap(it)) myGroups.confirmBootstrap(it) }
                        if (
                            kenjiGroups.approved(kyotoGroup.id, kenjiId) &&
                                myGroups.approved(kyotoGroup.id, guestAccountId)
                        ) {
                            return@repeat
                        }
                        delay(300)
                    }
                    assertTrue(
                        "Kenji MUST auto-bootstrap after back-to-back approveJoin with ZERO manual sendResyncToMember",
                        kenjiGroups.approved(kyotoGroup.id, kenjiId),
                    )
                    assertTrue(
                        "Pixel 6 MUST auto-bootstrap after back-to-back approveJoin with ZERO manual sendResyncToMember",
                        myGroups.approved(kyotoGroup.id, guestAccountId),
                    )
                    val mayaSnap = requireNotNull(mayaGroups.group(kyotoGroup.id))
                    assertTrue(
                        "Maya send 1 failed: ${mayaGroups.notice}",
                        mayaGroups.send(mayaSnap, "Booked our ryokan near Kiyomizu-dera!"),
                    )
                    delay(200)
                    assertTrue(
                        "Maya send 2 failed: ${mayaGroups.notice}",
                        mayaGroups.send(mayaSnap, "Check-in starts at 3pm on Friday."),
                    )
                    // Sync so Kenji & Pixel 6 receive Maya's SKDM & messages
                    repeat(5) {
                        mayaChat.synchronize()
                        kenjiChat.synchronize()
                        mainChat.synchronize()
                        kenjiGroups.refresh()
                        myGroups.refresh()
                        delay(250)
                    }
                    val kenjiSnap = requireNotNull(kenjiGroups.group(kyotoGroup.id))
                    var kenjiSent =
                        kenjiGroups.send(kenjiSnap, "I'll grab IC cards at Kyoto Station.")
                    if (!kenjiSent) {
                        log(
                            "Kenji send blocked (${kenjiGroups.notice}); checking kenjiApproved=${kenjiGroups.approved(kyotoGroup.id, kenjiId)} pending=${kenjiGroups.pendingApprovals(kyotoGroup.id).size}"
                        )
                        // Re-try after confirming any pending controls from Maya
                        kenjiChat.synchronize()
                        kenjiGroups.refresh()
                        kenjiGroups.pendingApprovals(kyotoGroup.id).forEach {
                            if (kenjiGroups.canBootstrap(it)) kenjiGroups.confirmBootstrap(it)
                        }
                        val snap2 = requireNotNull(kenjiGroups.group(kyotoGroup.id))
                        kenjiSent = kenjiGroups.send(snap2, "I'll grab IC cards at Kyoto Station.")
                    }
                    assertTrue(
                        "Kenji send failed: ${kenjiGroups.notice}",
                        kenjiSent,
                    )
                    // Sync until our Pixel 6 account decrypts all 3 E2EE messages
                    withTimeout(25_000) {
                        while (true) {
                            mainChat.synchronize()
                            mayaChat.synchronize()
                            kenjiChat.synchronize()
                            myGroups.refresh()
                            val msgs = myGroups.messages(kyotoGroup.id)
                            if (msgs.size >= 3) break
                            log(
                                "Pixel 6 waiting for 3 E2EE msgs: got=${msgs.size} myNotice=${myGroups.notice}"
                            )
                            delay(400)
                        }
                    }
                }
            }

            compose.runOnIdle {
                targetGroupId.value = kyotoGroup.id
                flowStage.value = "flow4_group"
            }
            compose.waitForIdle()
            Thread.sleep(900)
            // Verify real E2EE decrypted messages are in GroupsSession AND rendered with outer
            // burst attribution.
            val decryptedMsgs = myGroups.messages(kyotoGroup.id)
            assertTrue(
                "Expected 3 decrypted E2EE messages in Kyoto Trip, got ${decryptedMsgs.size}",
                decryptedMsgs.size >= 3,
            )
            assertTrue(decryptedMsgs.any { it.text.contains("ryokan", ignoreCase = true) })
            assertTrue(decryptedMsgs.any { it.text.contains("Check-in", ignoreCase = true) })
            assertTrue(decryptedMsgs.any { it.text.contains("IC cards", ignoreCase = true) })
            compose
                .onNode(hasText("Maya Chen", substring = true), useUnmergedTree = true)
                .assertIsDisplayed()
            compose
                .onNode(hasText("Kenji Sato", substring = true), useUnmergedTree = true)
                .assertIsDisplayed()
            postScreenshot(ctrlUrl, "flow4_group_chat")
            log(
                "FLOW 4 PASS: HomeGroupInvitationsSection Accept -> Kyoto Trip -> real production GroupConversationScreen with burst attribution!"
            )
        } finally {
            VipiTrustRoot.testExtraPublicKeyBase64 = null
            closeables.asReversed().forEach { runCatching { it.close() } }
        }
    }
}
