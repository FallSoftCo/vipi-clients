package co.fallsoft.vipi.immersion

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.FriendConversationScreen
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.DualHeadPackFiles
import co.fallsoft.vipi.speech.HeadCPackFiles
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import co.fallsoft.vipi.speech.PronunciationHeadCOnnx
import co.fallsoft.vipi.speech.PronunciationPackStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.util.UUID
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase3UiGalleryAndCdnDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class GalleryFakeTransport(private val account: UUID) : ChatTransport {
        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject =
            when {
                path == "/v1/me" -> ChatProfile(account, "gallery_owner", "Maya").json()
                path == "/v1/devices" ->
                    JSONObject()
                        .put("id", requireNotNull(body).getString("device_id"))
                        .put("active", true)
                path == "/v1/keys" -> JSONObject().put("revision", 1).put("remaining", 20)
                path == "/v1/messages/pending" ->
                    JSONObject().put("messages", JSONArray()).put("next_cursor", JSONObject.NULL)
                else -> JSONObject()
            }
    }

    private val noopSpanishTranslator =
        object : LanguageTranslation {
            override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
                Unit

            override suspend fun isReady(source: String, target: String): Boolean = true

            override suspend fun translate(text: String, source: String, target: String): String =
                text

            override fun close() = Unit
        }

    @Test
    fun liveBunnyCdn_downloadsUniversalV3PackAndScoresOnArm64() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val tmpDir = File(ctx.cacheDir, "live-cdn-pron-v3-${System.currentTimeMillis()}")
        try {
            val installed = PronunciationPackStore.ensureInstalled(dir = tmpDir)
            assertTrue("Live CDN pron-v3 install must succeed", installed)
            assertTrue(PronunciationPackStore.isUniversalV3InstalledInDir(tmpDir))

            val dhPack =
                DualHeadPackFiles(
                    id = PronunciationPackStore.PACK_ID,
                    modelFile = File(tmpDir, "model.onnx"),
                    tokensFile = File(tmpDir, "tokens.txt"),
                    expectedSha256 = PronunciationV3Core.DUAL_HEAD_V3_MODEL_SHA256,
                    expectedBytes = PronunciationV3Core.DUAL_HEAD_V3_BYTES,
                )
            val hcPack =
                HeadCPackFiles(
                    id = PronunciationPackStore.HEADC_ID,
                    modelFile = File(tmpDir, "headc.onnx"),
                    expectedSha256 = PronunciationV3Core.HEAD_C_V3_MODEL_SHA256,
                    expectedBytes = PronunciationV3Core.HEAD_C_V3_BYTES,
                )

            val pcm = synthesizeRisingPcmFloat(durationSec = 0.55)
            val raw =
                PronunciationDualHeadOnnx.encodeRaw(
                    context = ctx,
                    samples = pcm,
                    packOverride = dhPack,
                    nowMsProvider = { 500_000L },
                )
            assertTrue("Real v3 encoder frames > 15", raw.logProbs.size > 15)
            assertEquals(PronunciationV3Core.HEAD_D_EMBED_DIM, raw.clipEmbed.first().size)

            val tid = raw.tokenToId["a"] ?: 1
            val batch =
                PronunciationV3Core.buildHeadCFeatures(
                    logProbs = raw.logProbs.toTypedArray(),
                    prosody = raw.rawProsody.toTypedArray(),
                    clipEmbed = raw.clipEmbed.toTypedArray(),
                    xRms = raw.xRms,
                    targetGroups = listOf(intArrayOf(tid)),
                    wordInitialFlags = booleanArrayOf(true),
                )
            val scores =
                PronunciationHeadCOnnx.score(
                    context = ctx,
                    batch = batch,
                    packOverride = hcPack,
                    nowMsProvider = { 500_000L },
                )
            assertNotNull("Head-C live CDN pack must return calibrated scores", scores)
            assertTrue(scores!!.sentenceTotal in 0.0..10.0)
            PronunciationHeadCOnnx.clear()
            PronunciationDualHeadOnnx.clear()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun capturePhase3UiGalleryOnPixel6() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val outDir =
            File(ctx.getExternalFilesDir("phase3-ui-gallery"), "android").apply {
                deleteRecursively()
                mkdirs()
            }
        val refWavSpanish = File(ctx.cacheDir, "gallery-ref-es.wav")
        val refWavVietnamese = File(ctx.cacheDir, "gallery-ref-vi.wav")
        writePcm16Wav(refWavSpanish, synthesizeContourDouble(rising = true, glottalMid = false))
        writePcm16Wav(refWavVietnamese, synthesizeContourDouble(rising = true, glottalMid = true))

        val root = File(ctx.cacheDir, "realchat-gallery-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(ctx) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msg1Id = UUID.randomUUID()
        val msgOut1Id = UUID.randomUUID()
        val msg2Id = UUID.randomUUID()
        val msg3Id = UUID.randomUUID()
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(
                        isolated,
                        GalleryFakeTransport(account),
                        "gallery-${UUID.randomUUID()}",
                    )
                    .also { it.start() }
            }
        }
        try {
            val vault = requireNotNull(chat.streakVault)
            val now = System.currentTimeMillis()
            val seeded =
                listOf(
                    Triple(msg1Id, false, "¿Qué tal el fin de semana?"),
                    Triple(msgOut1Id, true, "¡Genial! Fuimos al parque temprano."),
                    Triple(msg2Id, false, "Me encanta ese perro pequeño"),
                    Triple(msg3Id, false, "¿Vamos a tomar un café luego?"),
                )
            vault.transaction {
                vault.put(
                    "contact",
                    peer.toString(),
                    ChatProfile(peer, "elena", "Elena").json().toString().toByteArray(),
                )
                vault.put("accepted-peer", peer.toString(), byteArrayOf(1))
                seeded.forEachIndexed { idx, (id, outgoing, text) ->
                    val ts = now - (seeded.size - idx) * 60_000L
                    val env =
                        ChatEnvelope(
                            id,
                            if (outgoing) account else peer,
                            if (outgoing) peer else account,
                            ts,
                            1,
                            byteArrayOf(1),
                        )
                    val kind = if (outgoing) "outgoing" else "incoming"
                    vault.put(
                        kind,
                        id.toString(),
                        StoredChat(env, text, "delivered", true).encode(),
                    )
                    ConversationHistory.record(vault, kind, id, peer, ts, unread = false)
                }
            }
            runBlocking {
                withContext(Dispatchers.Main) {
                    chat.configureTranslations(
                        source = "en",
                        target = "es",
                        factory = { noopSpanishTranslator },
                        mode = ImmersionMode.FULL_MESSAGES,
                    )
                    chat.reloadSessionAsync()
                }
            }

            val spanishLearner =
                ProsodyMirrorCore.analyzePitchAndPhonation(
                    synthesizeContourDouble(rising = true, glottalMid = false, freqScale = 1.03)
                )
            val vietLearnerGlottal =
                ProsodyMirrorCore.analyzePitchAndPhonation(
                    synthesizeContourDouble(rising = false, glottalMid = true, freqScale = 0.94)
                )

            val clearSpanishFeedback =
                PronunciationV3Core.CoachFeedback(
                    tone = PronunciationV3Core.CoachTone.CLEAR,
                    tipKind = PronunciationV3Core.ArticulatoryTipKind.CLEAR_NATIVE_EAR,
                    focusWordIndex = null,
                    focusWordText = null,
                    expectedIpa = null,
                    heardIpa = null,
                    wordStatuses =
                        listOf("¿Qué", "tal", "el", "fin", "de", "semana?").mapIndexed { idx, w ->
                            PronunciationV3Core.WordFeedback(
                                idx,
                                w,
                                PronunciationV3Core.WordVisualStatus.CLEAR,
                            )
                        },
                )
            val polishSpanishText = "Me encanta ese perro pequeño"
            val polishSpanishHighlight =
                ViewportActiveHighlight(
                    candidateId = msg2Id.toString(),
                    match =
                        ViewportSpeechMatcherCore.ViewportMatchResult(
                            candidateId = msg2Id.toString(),
                            matchedText = polishSpanishText,
                            wordStart = 0,
                            wordEndInclusive = 4,
                            charStart = 0,
                            charEndExclusive = polishSpanishText.length,
                            language = "es",
                            confidence = 0.89,
                            acousticSimilarity = 0.88,
                            matchedWordTokens =
                                ViewportSpeechMatcherCore.tokenizeWithIpa(polishSpanishText, "es"),
                            hasReferenceAudio = true,
                            sourceKind = ViewportSpeechMatcherCore.SourceKind.CHAT_BUBBLE,
                        ),
                    feedback =
                        PronunciationV3Core.CoachFeedback(
                            tone = PronunciationV3Core.CoachTone.POLISH_ONE,
                            tipKind = PronunciationV3Core.ArticulatoryTipKind.SOUND_CONTRAST,
                            focusWordIndex = 3,
                            focusWordText = "perro",
                            expectedIpa = "r",
                            heardIpa = "ɾ",
                            wordStatuses =
                                listOf("Me", "encanta", "ese", "perro", "pequeño").mapIndexed { i, w
                                    ->
                                    PronunciationV3Core.WordFeedback(
                                        i,
                                        w,
                                        if (i == 3) PronunciationV3Core.WordVisualStatus.POLISH
                                        else PronunciationV3Core.WordVisualStatus.CLEAR,
                                    )
                                },
                        ),
                    learnerProsody = spanishLearner,
                    headDTrajectorySimilarity = 0.78,
                    onReplay = {},
                    loadReferencePfd = {
                        ParcelFileDescriptor.open(
                            refWavSpanish,
                            ParcelFileDescriptor.MODE_READ_ONLY,
                        )
                    },
                    onPracticed = {},
                )
            val clearSpanishText = "¿Qué tal el fin de semana?"
            val clearSpanishHighlight =
                ViewportActiveHighlight(
                    candidateId = msg1Id.toString(),
                    match =
                        ViewportSpeechMatcherCore.ViewportMatchResult(
                            candidateId = msg1Id.toString(),
                            matchedText = clearSpanishText,
                            wordStart = 0,
                            wordEndInclusive = 5,
                            charStart = 0,
                            charEndExclusive = clearSpanishText.length,
                            language = "es",
                            confidence = 0.94,
                            acousticSimilarity = 0.95,
                            matchedWordTokens =
                                ViewportSpeechMatcherCore.tokenizeWithIpa(clearSpanishText, "es"),
                            hasReferenceAudio = true,
                            sourceKind = ViewportSpeechMatcherCore.SourceKind.CHAT_BUBBLE,
                        ),
                    feedback = clearSpanishFeedback,
                    learnerProsody = spanishLearner,
                    headDTrajectorySimilarity = 0.88,
                    onReplay = {},
                    loadReferencePfd = {
                        ParcelFileDescriptor.open(
                            refWavSpanish,
                            ParcelFileDescriptor.MODE_READ_ONLY,
                        )
                    },
                    onPracticed = {},
                )
            val vietGlottalText = "con mã đẹp quá"
            val vietGlottalHighlight =
                ViewportActiveHighlight(
                    candidateId = msg2Id.toString(),
                    match =
                        ViewportSpeechMatcherCore.ViewportMatchResult(
                            candidateId = msg2Id.toString(),
                            matchedText = vietGlottalText,
                            wordStart = 0,
                            wordEndInclusive = 3,
                            charStart = 0,
                            charEndExclusive = vietGlottalText.length,
                            language = "vi",
                            confidence = 0.86,
                            acousticSimilarity = 0.81,
                            matchedWordTokens =
                                ViewportSpeechMatcherCore.tokenizeWithIpa(vietGlottalText, "vi"),
                            hasReferenceAudio = true,
                            sourceKind = ViewportSpeechMatcherCore.SourceKind.CHAT_BUBBLE,
                        ),
                    feedback =
                        PronunciationV3Core.CoachFeedback(
                            tone = PronunciationV3Core.CoachTone.POLISH_ONE,
                            tipKind = PronunciationV3Core.ArticulatoryTipKind.GLOTTAL_CREAK_ADD,
                            focusWordIndex = 1,
                            focusWordText = "mã",
                            expectedIpa = "aˀ",
                            heardIpa = "a",
                            wordStatuses =
                                listOf("con", "mã", "đẹp", "quá").mapIndexed { idx, w ->
                                    PronunciationV3Core.WordFeedback(
                                        idx,
                                        w,
                                        if (idx == 1) PronunciationV3Core.WordVisualStatus.POLISH
                                        else PronunciationV3Core.WordVisualStatus.CLEAR,
                                    )
                                },
                        ),
                    learnerProsody = vietLearnerGlottal,
                    headDTrajectorySimilarity = 0.74,
                    onReplay = {},
                    loadReferencePfd = {
                        ParcelFileDescriptor.open(
                            refWavVietnamese,
                            ParcelFileDescriptor.MODE_READ_ONLY,
                        )
                    },
                    onPracticed = {},
                )

            var appearance by mutableStateOf(Appearance.LIGHT)

            fun applyEdgeToEdge(lightIcons: Boolean) {
                val win = compose.activity.window
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(win, win.decorView).apply {
                    isAppearanceLightStatusBars = lightIcons
                    isAppearanceLightNavigationBars = lightIcons
                }
            }

            compose.runOnUiThread { applyEdgeToEdge(lightIcons = true) }
            compose.setContent {
                VipiTheme(appearance = appearance) {
                    Box(Modifier.fillMaxSize()) {
                        FriendConversationScreen(
                            chat = chat,
                            peer = peer,
                            source = "en",
                            animateBackground = false,
                            downloadsEnabled = false,
                            back = {},
                        )
                        ViewportVoiceMirrorHost(enabled = true)
                    }
                }
            }

            // Wait for real FriendConversationScreen timeline & bubbles to load off-Main
            compose.waitForIdle()
            Thread.sleep(900L)

            // 1. Real-chat Listening (Light) — morphed full-width living waveform bottom bar
            compose.runOnUiThread {
                appearance = Appearance.LIGHT
                applyEdgeToEdge(lightIcons = true)
                ViewportVoiceMirrorController.closeExpandedMirror()
                ViewportVoiceMirrorController.applyStateForUiTest(
                    phase = ViewportMirrorPhase.LISTENING,
                    liveRms = 0.62f,
                    activeHighlight = null,
                )
            }
            waitAndCapture(
                File(outDir, "android_01_realchat_listening_light.png"),
                extraWaitMs = 600L,
            )

            // 2. Real-chat Listening (Dark) — morphed full-width living waveform bottom bar
            compose.runOnUiThread {
                appearance = Appearance.DARK
                applyEdgeToEdge(lightIcons = false)
                ViewportVoiceMirrorController.applyStateForUiTest(
                    phase = ViewportMirrorPhase.LISTENING,
                    liveRms = 0.66f,
                    activeHighlight = null,
                )
            }
            waitAndCapture(
                File(outDir, "android_02_realchat_listening_dark.png"),
                extraWaitMs = 600L,
            )

            // 3. Real-chat Amber Polish Highlight (Light) — handmade stroke inline behind `perro`
            compose.runOnUiThread {
                appearance = Appearance.LIGHT
                applyEdgeToEdge(lightIcons = true)
                ViewportVoiceMirrorController.applyStateForUiTest(
                    phase = ViewportMirrorPhase.IDLE,
                    liveRms = 0f,
                    activeHighlight = polishSpanishHighlight,
                )
            }
            waitAndCapture(File(outDir, "android_03_realchat_polish_light.png"), extraWaitMs = 650L)

            // 4. Real-chat Sage Clear Highlight (Dark) — handmade sage brush stroke across phrase
            compose.runOnUiThread {
                appearance = Appearance.DARK
                applyEdgeToEdge(lightIcons = false)
                ViewportVoiceMirrorController.applyStateForUiTest(
                    phase = ViewportMirrorPhase.IDLE,
                    liveRms = 0f,
                    activeHighlight = clearSpanishHighlight,
                )
            }
            waitAndCapture(File(outDir, "android_04_realchat_clear_dark.png"), extraWaitMs = 650L)

            // 5. Full-bleed Deep dive canvas — Clear Spanish Take (Light)
            compose.runOnUiThread {
                appearance = Appearance.LIGHT
                applyEdgeToEdge(lightIcons = true)
                ViewportVoiceMirrorController.applyDeepDiveRecordingRmsForUiTest(null)
                ViewportVoiceMirrorController.openExpandedMirror(clearSpanishHighlight)
            }
            compose.waitUntil(5_000L) {
                runCatching {
                    compose.onNodeWithText("Native", useUnmergedTree = true).fetchSemanticsNode()
                }
                    .isSuccess
            }
            waitAndCapture(
                File(outDir, "android_05_deepdive_clear_light.png"),
                extraWaitMs = 1_050L,
            )

            // 6. Full-bleed Deep dive canvas — Clear Spanish Take (Dark)
            compose.runOnUiThread {
                appearance = Appearance.DARK
                applyEdgeToEdge(lightIcons = false)
            }
            waitAndCapture(
                File(outDir, "android_06_deepdive_clear_dark.png"),
                extraWaitMs = 900L,
            )

            // 7. Full-bleed Deep dive canvas — Active Recording + Vietnamese Glottal `mã` (Light)
            compose.runOnUiThread {
                appearance = Appearance.LIGHT
                applyEdgeToEdge(lightIcons = true)
                ViewportVoiceMirrorController.openExpandedMirror(vietGlottalHighlight)
                ViewportVoiceMirrorController.applyDeepDiveRecordingRmsForUiTest(0.68f)
            }
            waitAndCapture(
                File(outDir, "android_07_deepdive_glottal_light.png"),
                extraWaitMs = 1_050L,
            )

            // 8. Full-bleed Deep dive canvas — Active Recording + Vietnamese Glottal `mã` (Dark)
            compose.runOnUiThread {
                appearance = Appearance.DARK
                applyEdgeToEdge(lightIcons = false)
                ViewportVoiceMirrorController.applyDeepDiveRecordingRmsForUiTest(0.72f)
            }
            waitAndCapture(
                File(outDir, "android_08_deepdive_glottal_dark.png"),
                extraWaitMs = 950L,
            )

            compose.runOnUiThread { ViewportVoiceMirrorController.dismissAll() }
        } finally {
            runBlocking { withContext(Dispatchers.Main) { chat.close() } }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
            refWavSpanish.delete()
            refWavVietnamese.delete()
        }
    }

    private fun waitAndCapture(target: File, extraWaitMs: Long = 350L) {
        compose.waitForIdle()
        Thread.sleep(extraWaitMs)
        val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        assertNotNull("Pixel 6 screenshot must succeed for ${target.name}", bmp)
        FileOutputStream(target).use { out ->
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        bmp.recycle()
        assertTrue("${target.name} must be non-empty", target.length() > 10_000L)
    }

    private fun synthesizeRisingPcmFloat(durationSec: Double): FloatArray {
        val sr = 16_000.0
        val n = (durationSec * sr).toInt()
        return FloatArray(n) { i ->
            val t = i / sr
            val phase = 2.0 * PI * (120.0 * t + 0.5 * 45.0 / durationSec * t * t)
            val env = min(1.0, min(i / 320.0, (n - 1 - i) / 320.0))
            ((0.35 * sin(phase) + 0.2 * sin(2 * phase) + 0.12 * sin(3 * phase)) * env).toFloat()
        }
    }

    private fun synthesizeContourDouble(
        rising: Boolean,
        glottalMid: Boolean,
        freqScale: Double = 1.0,
    ): DoubleArray {
        val sr = 16_000.0
        val dur = 0.85
        val n = (dur * sr).toInt()
        var phase = 0.0
        return DoubleArray(n) { i ->
            val frac = i / n.toDouble()
            val baseF0 =
                if (rising) {
                    125.0 + 48.0 * sin(frac * PI * 0.82) + 18.0 * frac
                } else {
                    158.0 - 38.0 * frac + 12.0 * sin(frac * PI * 2.0)
                }
            val creakDrop =
                if (glottalMid && frac in 0.42..0.56) {
                    // Brief glottalized creak break characteristic of Vietnamese ngã tone
                    0.22 + 0.35 * sin((frac - 0.42) * 90.0)
                } else {
                    1.0
                }
            val f0 = (baseF0 * freqScale).coerceIn(75.0, 320.0)
            phase += 2.0 * PI * f0 / sr
            val env = min(1.0, min(i / 400.0, (n - 1 - i) / 400.0))
            (0.42 * sin(phase) + 0.22 * sin(2.0 * phase) + 0.12 * sin(3.0 * phase)) *
                env *
                creakDrop
        }
    }

    private fun writePcm16Wav(file: File, pcm: DoubleArray, sampleRate: Int = 16_000) {
        val dataBytes = pcm.size * 2
        val header =
            ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + dataBytes)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray())
                putInt(dataBytes)
            }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            val buf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (s in pcm) {
                buf.putShort((s.coerceIn(-1.0, 1.0) * 32_767.0).toInt().toShort())
            }
            out.write(buf.array())
        }
    }
}
