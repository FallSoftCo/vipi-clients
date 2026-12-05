package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceClient
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Rule

/** Ephemeral test overlay. Uses native UI, service and Signal stores and real private HTTP. */
abstract class RegularMediaPairBase {
    @get:Rule val compose = createEmptyComposeRule()
    internal val inst
        get() = InstrumentationRegistry.getInstrumentation()

    internal val app
        get() = inst.targetContext.applicationContext as Application

    internal val config
        get() = JSONObject(File(app.filesDir, "media-ui-config.json").readText())

    internal val runID
        get() = config.getString("run").also { require(it.matches(Regex("[a-zA-Z0-9-]{1,96}"))) }

    internal val stateFile
        get() = File(app.filesDir, "regular-media-ui-$runID-state.json")

    internal fun readState() = JSONObject(stateFile.readText())

    internal fun exactFixtureSession(session: JSONObject, expected: JSONObject): Boolean =
        session.length() == expected.length() &&
            expected.keys().asSequence().all { key -> session.opt(key) == expected.get(key) }

    internal fun model(useRetainedSession: Boolean): VipiModel {
        val c = config
        require(c.getBoolean("isolated_signed_authentication"))
        val endpoint = c.getString("endpoint")
        require(java.net.URI(endpoint).host == "127.0.0.1")
        val subject = c.getString("expected_subject")
        require(subject.startsWith("user_localpair_"))
        val records = PrivateRecords(app)
        val expectedSession =
            IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", subject)
                    .put("accessToken", c.getString("access_token"))
                    .put("refreshToken", "inert-local-no-refresh")
            )
        if (useRetainedSession) {
            check(exactFixtureSession(requireNotNull(records.read("session")), expectedSession))
        } else {
            check(records.read("session") == null)
            records.write("session", expectedSession)
        }
        val boundary =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport {
                    check(userID == subject)
                    return ServiceClient(authentication, userID, endpoint)
                }

                override fun requestPush(context: Context, registration: Boolean) {}

                override fun cancelPush(context: Context) {}

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ) =
                    ForegroundInboxEvents(
                        scope,
                        { c.getString("access_token") },
                        chat::eventDevice,
                        { chat.synchronize() },
                        endpoint = endpoint,
                        onTyping = chat::peerTypingEvent,
                        onReceipts = chat::receiptEvent,
                        onConnected = chat::eventConnected,
                    )

                override fun translationClient(): LanguageTranslation = NoJourneyModelTranslation
            }
        return VipiModel(app, NoJourneyModelTranslation, boundary).also {
            it.changeConversationAnimation(false)
        }
    }

    internal fun stage(label: String, action: (MainActivityJourneyFixture) -> Unit) {
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("vipiRegularMediaPair") == "true"
        )
        check(InstrumentationRegistry.getArguments().getString("vipiDedicatedEmulator") == "true")
        val c = config
        if (!c.getString("username").startsWith("vma")) error("Dedicated media identity required")
        val owner = PrivateRecords(app)
        val marker = File(app.filesDir, "regular-media-ui-$runID-${label}.json")
        val retained = owner.read("session")
        check(!marker.exists() && (retained == null || label == "voice-playback"))
        try {
            MainActivityJourneyFixture("regular-media-ui-$label", { model(retained != null) })
                .use { f ->
                    action(f)
                    marker.writeText(
                        JSONObject()
                            .put("run", c.getString("run"))
                            .put("stage", label)
                            .put("pid", android.os.Process.myPid())
                            .put("terminal", "passed")
                            .toString()
                    )
                }
        } finally {
            val current = owner.read("session")
            if (retained != null) {
                check(current != null && exactFixtureSession(current, retained))
            } else if (current != null) {
                check(current.getString("userID") == c.getString("expected_subject"))
                owner.remove("session")
            }
        }
    }

    internal fun capture(f: MainActivityJourneyFixture, name: String) {
        compose.waitForIdle()
        SystemClock.sleep(650)
        f.capture(name)
    }
}
