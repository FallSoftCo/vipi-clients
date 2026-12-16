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
import co.fallsoft.vipi.immersion.LocalTranslation
import co.fallsoft.vipi.immersion.NativeLanguageDownloadStore
import co.fallsoft.vipi.immersion.languageName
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
    fun separateHardwarePackageSelectsFrenchAndChecksNativeInstallation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("vipiFreshHardwareTour") == "true"
        )
        val base = instrumentation.targetContext
        check(base.packageName == "co.fallsoft.vipi.tutorialqa")
        val output = java.io.File(base.filesDir, "first-selection-hardware")
        check(output.mkdir()) { "Preserve the original hardware run" }
        val device = androidx.test.uiautomator.UiDevice.getInstance(instrumentation)
        val pair = DownloadPair("en", "fr")
        val native = NativeLanguageDownloadStore()
        fun installed() =
            kotlinx.coroutines.runBlocking { native.installed(pair).containsAll(pair.models) }
        fun capture(name: String) {
            device.waitForIdle(750)
            android.os.SystemClock.sleep(350)
            check(device.takeScreenshot(java.io.File(output, "$name.png")))
        }
        assertFalse("Fresh QA app must start without the French pack", installed())
        val began = android.os.SystemClock.elapsedRealtime()
        try {
            androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithText(base.getString(R.string.continue_action)).performClick()
                compose.onNodeWithTag("mambo-target-language").performScrollTo().performClick()
                compose.onNodeWithText("French", substring = true).performScrollTo().performClick()
                compose.onNodeWithTag("mambo-pack-status").performScrollTo().assertIsDisplayed()
                capture("01-french-pack")
                val next = base.getString(R.string.continue_action)
                compose.onNodeWithText(next).performClick()
                compose.onNodeWithText("Café tomorrow?").assertIsDisplayed()
                compose.onNode(hasSetTextAction()).assertDoesNotExist()
                capture("02-french-shallow")
                compose.onNodeWithTag("tutorial-mode-FULL_MESSAGES").performClick()
                compose.onNodeWithText("Café demain ?").assertIsDisplayed()
                capture("03-french-deep")
                val cutoff = android.os.SystemClock.elapsedRealtime() + 160_000L
                val successText =
                    base.getString(R.string.languages_ready, languageName("en"), languageName("fr"))
                val failText = base.getString(R.string.languages_download_failed)
                fun has(text: String) =
                    compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
                while (
                    !has(successText) &&
                        !has(failText) &&
                        android.os.SystemClock.elapsedRealtime() < cutoff
                ) android.os.SystemClock.sleep(1_000)
                val uiReady = has(successText)
                val sdkReady = installed()
                val sample =
                    if (sdkReady)
                        kotlinx.coroutines.runBlocking {
                            LocalTranslation().use {
                                it.translate("The train leaves tomorrow.", "en", "fr")
                            }
                        }
                    else null
                val status =
                    when {
                        uiReady -> successText
                        has(failText) -> failText
                        has(base.getString(R.string.mambo_downloading_wifi)) ->
                            base.getString(R.string.mambo_downloading_wifi)
                        has(base.getString(R.string.languages_downloading)) ->
                            base.getString(R.string.languages_downloading)
                        else -> "Unresolved status"
                    }
                capture("04-final-pack-state")
                java.io
                    .File(output, "native-result.json")
                    .writeText(
                        org.json
                            .JSONObject()
                            .put("package", base.packageName)
                            .put("device", android.os.Build.MODEL)
                            .put("source", "en")
                            .put("target", "fr")
                            .put("initial_model_installed", false)
                            .put("ui_ready", uiReady)
                            .put("sdk_model_installed", sdkReady)
                            .put("status", status)
                            .put("model_translation", sample ?: org.json.JSONObject.NULL)
                            .put("elapsed_ms", android.os.SystemClock.elapsedRealtime() - began)
                            .toString(2)
                    )
                assertEquals(uiReady, sdkReady)
            }
        } finally {
            native.close()
        }
    }

    @Test
    fun pickingFrenchStartsTheRealPackAndShowsBothLessonsOffline() {
        val pair = DownloadPair("en", "fr")
        val calls = java.util.concurrent.CopyOnWriteArrayList<Pair<DownloadPair, Boolean>>()
        val sdk = NativeLanguageDownloadStore()
        val store =
            object : LanguageDownloadStore by sdk {
                override suspend fun download(pair: DownloadPair, cellular: Boolean) {
                    calls.add(pair to cellular)
                    sdk.download(pair, cellular)
                }
            }
        assertTrue(
            "Fresh offline device",
            kotlinx.coroutines.runBlocking { sdk.installed(pair) }.isEmpty(),
        )
        MainActivityJourneyFixture(
                "selected-french",
                { app -> VipiModel(app, NoJourneyModelTranslation, null) { store } },
            )
            .use { f ->
                f.launch()
                val next = f.base.getString(R.string.continue_action)
                compose.onNodeWithText(next).performClick()
                compose
                    .onNodeWithText(f.base.getString(R.string.mambo_download_selection))
                    .assertExists()
                compose.onNodeWithTag("mambo-target-language").performScrollTo().performClick()
                compose.onNodeWithText("French", substring = true).performScrollTo().performClick()
                compose.waitUntil(10_000) { calls.isNotEmpty() }
                assertEquals(listOf(pair to false), calls.toList())
                compose.onNodeWithTag("mambo-pack-status").performScrollTo().assertIsDisplayed()
                fun capture(name: String) {
                    f.device.waitForIdle(700)
                    android.os.SystemClock.sleep(350)
                    f.capture(name)
                }
                capture("01-french-pack")
                compose.onNodeWithText(next).performClick()
                compose.onNodeWithText("Café tomorrow?").assertIsDisplayed()
                compose.onNode(hasSetTextAction()).assertDoesNotExist()
                capture("02-french-shallow")
                compose.onNodeWithTag("tutorial-mode-FULL_MESSAGES").performClick()
                compose.onNodeWithText("Café demain ?").assertIsDisplayed()
                capture("03-french-deep")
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
                compose.onNodeWithText("Coffee tomorrow?").assertIsDisplayed()
                compose.runOnIdle {
                    actions
                        .first {
                            it.label == f.base.getString(R.string.full_message_show_translation)
                        }
                        .action()
                }
                compose.onNodeWithText("Café demain ?").assertIsDisplayed()
                assertEquals(pair.target, f.model.targetLanguage)
                assertEquals(listOf(pair to false), calls.toList())
                assertTrue(kotlinx.coroutines.runBlocking { sdk.installed(pair) }.isEmpty())
                java.io
                    .File(f.output, "native-dispatch.json")
                    .writeText(
                        org.json
                            .JSONObject()
                            .put("source", pair.source)
                            .put("target", pair.target)
                            .put("method", "NativeLanguageDownloadStore.download")
                            .put("cellular", false)
                            .put("dispatches", calls.size)
                            .put("installed_before", false)
                            .put("installed_after", false)
                            .put("shallow", "Café tomorrow?")
                            .put("deep", "Café demain ?")
                            .toString(2)
                    )
            }
    }

    @Test
    fun defaultsDownloadOnContinueAndHelpShowsCurrentPairWithoutARequest() {
        val calls = java.util.concurrent.CopyOnWriteArrayList<Pair<DownloadPair, Boolean>>()
        val store =
            object : LanguageDownloadStore {
                override suspend fun installed(pair: DownloadPair) = emptySet<String>()

                override suspend fun download(pair: DownloadPair, cellular: Boolean) {
                    calls.add(pair to cellular)
                    kotlinx.coroutines.awaitCancellation()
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
                val defaults = DownloadPair(f.model.knownLanguage, f.model.targetLanguage)
                compose.onNodeWithText(next).performClick()
                compose.waitUntil { calls.size == 1 }
                assertEquals(listOf(defaults to true), calls.toList())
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
                assertEquals(listOf(defaults to true), calls.toList())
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
            val bannerHeading = f.base.getString(R.string.mambo_invite_ready_user, "qa_friend")
            compose.onNodeWithTag("mambo-invitation-banner").assertIsDisplayed()
            compose.onNodeWithText(bannerHeading).assertIsDisplayed()
            f.capture("01-invitation")
            compose.onNodeWithTag("mambo-invitation-sign-in").performClick()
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
            compose.onNodeWithText(bannerHeading).assertIsDisplayed()
            f.relaunch { VipiModel(it, NoJourneyModelTranslation) }
            compose.onNodeWithText(bannerHeading).assertIsDisplayed()
            assertEquals("qa_friend", f.model.invitationUsername)
            assertEquals(null, f.model.authentication.userID)
            // First-time invited user can still step into onboarding language selection.
            compose.onNodeWithTag("mambo-continue").performClick()
            compose.onNodeWithTag("mambo-languages-title").assertIsDisplayed()
            assertEquals("qa_friend", f.model.invitationUsername)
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
