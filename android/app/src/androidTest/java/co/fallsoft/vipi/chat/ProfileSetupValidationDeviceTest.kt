package co.fallsoft.vipi

import android.app.Application
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ProfileSetupScreen
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileSetupValidationDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsClearInlineValidationAndTakenUsernameErrors() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "profile-val-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = root
            }
        val account = UUID.randomUUID()
        val chatApi =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    when (path) {
                        "/v1/me" ->
                            when {
                                method == "GET" -> throw ServiceFailure(404, "profile_required")
                                body?.optString("username") == "taken_name" ->
                                    throw ServiceFailure(409, "username_unavailable")
                                else ->
                                    ChatProfile(
                                            account,
                                            body?.optString("username") ?: "fresh_name",
                                            body?.optString("display_name") ?: "Alex",
                                        )
                                        .json()
                            }
                        "/v1/devices" ->
                            JSONObject()
                                .put("id", requireNotNull(body).getString("device_id"))
                                .put("active", true)
                        "/v1/keys" -> JSONObject().put("revision", 1).put("remaining", 20)
                        "/v1/messages/pending" ->
                            JSONObject()
                                .put("messages", JSONArray())
                                .put("next_cursor", JSONObject.NULL)
                        else -> JSONObject()
                    }
            }
        val chat = ChatSession(isolated, chatApi, "profile-val-${UUID.randomUUID()}")
        val model = VipiModel(base.applicationContext as Application)
        fun setChat(value: ChatSession) {
            val field =
                VipiModel::class.java.getDeclaredField("chat\$delegate").apply {
                    isAccessible = true
                }
            @Suppress("UNCHECKED_CAST") val state = field.get(model) as MutableState<Any?>
            state.value = value
        }
        try {
            runBlocking { chat.start() }
            compose.runOnIdle {
                setChat(chat)
                model.navigate(Screen.PROFILE)
            }
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                        ProfileSetupScreen(model)
                    }
                }
            }

            compose.onNodeWithTag("profile-name").performTextInput("Alex")
            compose.onNodeWithTag("profile-username").performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput("abcdefghijklmnopqrstuvwxyz")
            compose.onNodeWithText("26/24").assertIsDisplayed()
            compose
                .onNodeWithText("Username is too long (26/24 characters max).")
                .assertIsDisplayed()
            compose.onNodeWithTag("profile-submit").performScrollTo().assertIsNotEnabled()

            compose.onNodeWithTag("profile-username").performScrollTo().performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput("@alex")
            compose.onNodeWithText("Enter your username without @.").assertIsDisplayed()
            compose.onNodeWithTag("profile-submit").performScrollTo().assertIsNotEnabled()

            compose.onNodeWithTag("profile-username").performScrollTo().performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput("ab")
            compose.onNodeWithTag("profile-name").performScrollTo().performClick()
            compose
                .onNodeWithText("Username is too short — use at least 3 characters (2/24).")
                .assertIsDisplayed()

            compose.onNodeWithTag("profile-username").performScrollTo().performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput("taken_name")
            compose
                .onNodeWithTag("profile-submit")
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            compose.waitUntil(10_000) { chat.notice != null && !chat.busy }
            compose.onNodeWithTag("profile-error").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("profile-username").performScrollTo()
            compose
                .onNodeWithTag("profile-username-error", useUnmergedTree = true)
                .assertIsDisplayed()
            compose
                .onAllNodes(
                    androidx.compose.ui.test.hasText("That username isn’t available. Try another.")
                )
                .fetchSemanticsNodes()
                .also { assertEquals(2, it.size) }

            compose.onNodeWithTag("profile-username").performScrollTo().performTextClearance()
            compose.onNodeWithTag("profile-username").performTextInput("fresh_name")
            compose.onNodeWithTag("profile-error").assertDoesNotExist()
            compose
                .onNodeWithTag("profile-submit")
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            compose.waitUntil(15_000) { model.screen == Screen.HOME }
            assertEquals(Screen.HOME, model.screen)
        } finally {
            compose.runOnIdle { chat.close() }
            root.deleteRecursively()
        }
    }
}
