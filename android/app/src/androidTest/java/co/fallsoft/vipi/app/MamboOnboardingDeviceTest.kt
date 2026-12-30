package co.fallsoft.vipi

import android.content.res.Configuration
import android.net.Uri
import android.os.LocaleList
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VIPI_HOME_URL
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.mamboShareMessage
import co.fallsoft.vipi.immersion.BergamotCatalog
import co.fallsoft.vipi.immersion.BergamotNative
import co.fallsoft.vipi.immersion.CoffeeLesson
import co.fallsoft.vipi.immersion.DownloadPair
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageDownloadStore
import co.fallsoft.vipi.immersion.translationCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Native guest onboarding and incoming links share the same consent-gated sign-in. */
class MamboOnboardingDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun demoPageShowsOnlyConceptWithoutSelectorsDownloadsOrOptions() {
        val calls = java.util.concurrent.CopyOnWriteArrayList<Pair<DownloadPair, Boolean>>()
        val store =
            object : LanguageDownloadStore {
                override suspend fun installed(pair: DownloadPair) = emptySet<String>()

                override suspend fun download(pair: DownloadPair, cellular: Boolean) {
                    calls.add(pair to cellular)
                    error("Onboarding Page 2 must never trigger downloads")
                }

                override suspend fun remove(pair: DownloadPair) = error("unexpected removal")

                override fun close() {}
            }
        MainActivityJourneyFixture(
                "minimal-demo-page",
                { app -> VipiModel(app, NoJourneyModelTranslation, null) { store } },
            )
            .use { f ->
                f.launch()
                val next = f.base.getString(R.string.continue_action)
                compose.onNodeWithText(next).performClick()
                compose.onNodeWithTag("mambo-demo-title").assertIsDisplayed()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_demo_heading))
                    .assertIsDisplayed()
                compose.onNodeWithTag("mambo-bundled-example").assertIsDisplayed()
                compose.onNodeWithTag("mambo-demo-cue").assertIsDisplayed()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_demo_cue))
                    .assertIsDisplayed()

                compose.onNodeWithTag("mambo-known-language").assertDoesNotExist()
                compose.onNodeWithTag("mambo-target-language").assertDoesNotExist()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_i_speak))
                    .assertDoesNotExist()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_im_learning))
                    .assertDoesNotExist()
                compose.onNodeWithTag("tutorial-mode-NEW_WORD").assertDoesNotExist()
                compose.onNodeWithTag("tutorial-mode-FULL_MESSAGES").assertDoesNotExist()
                compose.onNodeWithTag("mambo-pack-status").assertDoesNotExist()
                compose.onNodeWithTag("voice-upgrade-download").assertDoesNotExist()
                compose.onNodeWithTag("voice-upgrade-google").assertDoesNotExist()
                compose.onNodeWithTag("voice-upgrade-retry").assertDoesNotExist()
                compose.onNodeWithText("Install natural", substring = true).assertDoesNotExist()
                compose
                    .onNodeWithText(f.base.getString(R.string.languages_allow_mobile_data))
                    .assertDoesNotExist()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_downloading_wifi))
                    .assertDoesNotExist()
                assertTrue(calls.isEmpty())

                val lesson =
                    CoffeeLesson(f.base)
                        .face(
                            f.model.knownLanguage,
                            f.model.targetLanguage,
                            ImmersionMode.FULL_MESSAGES,
                        )
                compose.onNodeWithText(lesson.practiceText).assertIsDisplayed()
                compose.onNode(hasSetTextAction()).assertDoesNotExist()
                val actions =
                    compose
                        .onNode(
                            hasAnyDescendant(hasTestTag("mambo-bundled-example")) and
                                SemanticsMatcher.keyIsDefined(
                                    androidx.compose.ui.semantics.SemanticsActions.CustomActions
                                )
                        )
                        .fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
                compose.runOnIdle {
                    actions
                        .first { it.label == f.base.getString(R.string.full_translation_meaning) }
                        .action()
                }
                compose.onNodeWithText(lesson.original).assertIsDisplayed()
                compose.runOnIdle {
                    actions
                        .first {
                            it.label == f.base.getString(R.string.full_message_show_translation)
                        }
                        .action()
                }
                compose.onNodeWithText(lesson.practiceText).assertIsDisplayed()
                f.capture("01-minimal-demo")

                compose.onNodeWithText(next).performClick()
                compose.onNodeWithTag("mambo-notifications-title").assertIsDisplayed()
                assertTrue(calls.isEmpty())
            }
    }

    @Test
    fun demoPageSkipsDownloadsAndHelpShowsCurrentPairWithoutARequest() {
        val calls = java.util.concurrent.CopyOnWriteArrayList<Pair<DownloadPair, Boolean>>()
        val store =
            object : LanguageDownloadStore {
                override suspend fun installed(pair: DownloadPair) = emptySet<String>()

                override suspend fun download(pair: DownloadPair, cellular: Boolean) {
                    calls.add(pair to cellular)
                    error("Onboarding Page 2 must never trigger downloads")
                }

                override suspend fun remove(pair: DownloadPair) = error("unexpected removal")

                override fun close() {}
            }
        MainActivityJourneyFixture(
                "selected-help",
                { app -> VipiModel(app, NoJourneyModelTranslation, null) { store } },
            )
            .use { f ->
                f.launch()
                val next = f.base.getString(R.string.continue_action)
                compose.onNodeWithText(next).performClick()
                compose.onNodeWithTag("mambo-demo-title").assertIsDisplayed()
                assertTrue(calls.isEmpty())
                compose.runOnIdle {
                    f.model.selectKnown("en")
                    f.model.selectTarget("fr")
                    f.model.selectImmersionMode(ImmersionMode.NEW_WORD)
                    f.model.navigate(Screen.SETTINGS)
                }
                compose.onNodeWithTag("settings-help").performScrollTo().performClick()
                compose.onNodeWithTag("tutorial-reentry").performScrollTo().performClick()
                fun drawn(): String {
                    var value = ""
                    f.instrumentation.runOnMainSync {
                        value = f.paragraphs().singleOrNull()?.text?.toString().orEmpty()
                    }
                    return value
                }
                compose.waitUntil(12_000) { drawn() == "Café tomorrow?" }
                compose.onNodeWithTag("tutorial-mode-FULL_MESSAGES").performClick()
                compose.waitUntil(12_000) { drawn() == "Café demain ?" }
                assertTrue(calls.isEmpty())
            }
    }

    @Test
    fun authoredLessonMatchesAllAvailablePairs() {
        val lesson = CoffeeLesson(InstrumentationRegistry.getInstrumentation().targetContext)
        val expectedCount =
            59 + if (BergamotNative.isAvailable) BergamotCatalog.BERGAMOT_ONLY_CODES.size else 0
        assertEquals(expectedCount, translationCodes.size)
        for (source in translationCodes) for (target in translationCodes - source) {
            val shallow = lesson.face(source, target, ImmersionMode.NEW_WORD)
            val deep = lesson.face(source, target, ImmersionMode.FULL_MESSAGES)
            assertEquals(
                lesson.face(target, source, ImmersionMode.NEW_WORD).original,
                deep.practiceText,
            )
            assertEquals(source, shallow.inputLanguage)
            assertEquals(target, deep.practiceLanguage)
            val word = requireNotNull(shallow.words).single()
            assertEquals(
                shallow.original.replaceRange(word.start, word.start + word.length, word.target),
                shallow.practiceText,
            )
        }
        assertEquals("¿Café demain?", lesson.face("es", "fr", ImmersionMode.NEW_WORD).practiceText)
    }

    @Test
    fun guestCanOpenSignInAndResumeAnIncomingInvitation() {
        MainActivityJourneyFixture("mambo-invite").use { f ->
            f.launch()
            compose.onNodeWithTag("mambo-sign-in").performClick()
            val signIn = compose.onNodeWithTag("mambo-create-account")
            signIn.assertIsNotEnabled()
            compose.onNodeWithTag("mambo-not-now").performClick()
            compose.onNodeWithTag("mambo-name-title").assertIsDisplayed()
        }
        MainActivityJourneyFixture("mambo-guest-invitation").use { f ->
            f.launch(Uri.parse("https://api.mambovipi.app/invite/qa_friend"))
            val inviteSubtitle = f.base.getString(R.string.mambo_welcome_invite_friend, "qa_friend")
            val inviteCta = f.base.getString(R.string.guest_join_to_chat_with_friend, "qa_friend")
            compose.onNodeWithTag("mambo-invitation-banner").assertDoesNotExist()
            compose.onNodeWithTag("mambo-dismiss-invitation").assertDoesNotExist()
            compose.onNodeWithText(inviteSubtitle).assertIsDisplayed()
            compose.onNodeWithText(inviteCta).assertIsDisplayed()
            f.capture("01-invitation")
            compose.onNodeWithTag("mambo-sign-in").performClick()
            val signIn = compose.onNodeWithTag("mambo-sign-in-google")
            signIn.assertIsNotEnabled()
            compose.onNodeWithTag("mambo-create-account").assertIsNotEnabled()
            compose.onNodeWithTag("mambo-terms").performClick()
            signIn.assertIsEnabled()
            compose.onNodeWithTag("mambo-create-account").assertIsEnabled()
            f.capture("02-sign-in-consent")
            // Capture only the handoff. The real action must create a PKCE transaction
            // without contacting an identity provider or asking for a person's credentials.
            var authorization: Uri? = null
            compose.runOnIdle {
                f.model.authentication.qualificationSignInLaunch = { authorization = it }
            }
            signIn.performClick()
            compose.runOnIdle {
                val url = requireNotNull(authorization)
                assertEquals("https", url.scheme)
                assertEquals("api.workos.com", url.host)
                assertEquals("S256", url.getQueryParameter("code_challenge_method"))
                assertEquals(
                    "co.fallsoft.vipi://auth/callback",
                    url.getQueryParameter("redirect_uri"),
                )
                assertFalse(url.getQueryParameter("state").isNullOrBlank())
                assertFalse(url.getQueryParameter("code_challenge").isNullOrBlank())
                assertEquals("qa_friend", f.model.invitationUsername)
            }
            compose.onNodeWithTag("mambo-not-now").performClick()
            f.recreate()
            compose.onNodeWithText(inviteSubtitle).assertIsDisplayed()
            f.relaunch { VipiModel(it, NoJourneyModelTranslation) }
            compose.onNodeWithText(inviteSubtitle).assertIsDisplayed()
            assertEquals("qa_friend", f.model.invitationUsername)
            assertEquals(null, f.model.authentication.userID)
        }
    }

    @Test
    fun inviteSharesOnlyTheHomepage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (locale in
            listOf(
                "ar",
                "de",
                "es",
                "fr",
                "it",
                "ja",
                "ko",
                "pt-PT",
                "pt-BR",
                "sw",
                "zh-CN",
                "zh-TW",
            )) {
            val configuration =
                Configuration(context.resources.configuration).apply {
                    setLocales(LocaleList.forLanguageTags(locale))
                }
            val localized = context.createConfigurationContext(configuration)
            for (key in
                listOf(
                    R.string.mambo_meaning,
                    R.string.mambo_account_detail,
                    R.string.inbox_invited_account,
                )) {
                assertFalse(
                    locale,
                    context
                        .createConfigurationContext(
                            Configuration(configuration).apply {
                                setLocales(LocaleList.forLanguageTags("en"))
                            }
                        )
                        .getString(key, "qa_friend") == localized.getString(key, "qa_friend"),
                )
            }
            assertTrue(mamboShareMessage(localized).endsWith("\n$VIPI_HOME_URL"))
            assertTrue(
                localized
                    .getString(R.string.inbox_invited_account, "qa_friend")
                    .contains("@qa_friend")
            )
        }
        val message = mamboShareMessage(context)
        assertEquals("https://mambovipi.app", VIPI_HOME_URL)
        assertTrue(message.contains(VIPI_HOME_URL))
        assertFalse(message.contains("play.google.com"))
        assertFalse(message.contains("apps.apple.com"))
        assertFalse(message.contains("Download it here"))
    }
}
