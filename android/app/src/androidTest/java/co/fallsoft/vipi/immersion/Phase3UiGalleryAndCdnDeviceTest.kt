package co.fallsoft.vipi.immersion

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import co.fallsoft.vipi.pronunciation.ProsodyMirrorCore
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.DualHeadPackFiles
import co.fallsoft.vipi.speech.HeadCPackFiles
import co.fallsoft.vipi.speech.PronunciationDualHeadOnnx
import co.fallsoft.vipi.speech.PronunciationHeadCOnnx
import co.fallsoft.vipi.speech.PronunciationPackStore
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Phase3UiGalleryAndCdnDeviceTest {
    @get:Rule val compose = createComposeRule()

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
            File(ctx.getExternalFilesDir("phase3-ui-gallery"), "android").apply { mkdirs() }
        val refWavSpanish = File(ctx.cacheDir, "gallery-ref-es.wav")
        val refWavVietnamese = File(ctx.cacheDir, "gallery-ref-vi.wav")
        writePcm16Wav(refWavSpanish, synthesizeContourDouble(rising = true, glottalMid = false))
        writePcm16Wav(refWavVietnamese, synthesizeContourDouble(rising = true, glottalMid = true))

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
                candidateId = "msg-2",
                match =
                    ViewportSpeechMatcherCore.ViewportMatchResult(
                        candidateId = "msg-2",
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
                            listOf("Me", "encanta", "ese", "perro", "pequeño").mapIndexed { i, w ->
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
                    ParcelFileDescriptor.open(refWavSpanish, ParcelFileDescriptor.MODE_READ_ONLY)
                },
                onPracticed = {},
            )
        val clearSpanishText = "¿Qué tal el fin de semana?"
        val clearSpanishHighlight =
            ViewportActiveHighlight(
                candidateId = "msg-1",
                match =
                    ViewportSpeechMatcherCore.ViewportMatchResult(
                        candidateId = "msg-1",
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
                loadReferencePfd = null,
                onPracticed = {},
            )
        val vietGlottalFeedback =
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
            )

        var appearance by mutableStateOf(Appearance.LIGHT)
        var showSheet by mutableStateOf<Int?>(null)

        compose.setContent {
            VipiTheme(appearance = appearance) {
                Box(Modifier.fillMaxSize()) {
                    GalleryChatBackdrop()
                    ViewportVoiceMirrorHost(enabled = true)
                    when (showSheet) {
                        1 ->
                            ProsodyMirrorPracticeSheet(
                                phraseText = "¿Qué tal el fin de semana?",
                                targetLanguage = "es",
                                openReferenceAudio = {
                                    ParcelFileDescriptor.open(
                                        refWavSpanish,
                                        ParcelFileDescriptor.MODE_READ_ONLY,
                                    )
                                },
                                onPracticed = {},
                                onDismiss = {},
                                initialCoachFeedback = clearSpanishFeedback,
                                initialLearnerProsody = spanishLearner,
                            )
                        2 ->
                            ProsodyMirrorPracticeSheet(
                                phraseText = "con mã đẹp quá",
                                targetLanguage = "vi",
                                openReferenceAudio = {
                                    ParcelFileDescriptor.open(
                                        refWavVietnamese,
                                        ParcelFileDescriptor.MODE_READ_ONLY,
                                    )
                                },
                                onPracticed = {},
                                onDismiss = {},
                                initialCoachFeedback = vietGlottalFeedback,
                                initialLearnerProsody = vietLearnerGlottal,
                            )
                    }
                }
            }
        }

        // 1. Global Triple-Tap Listening Overlay (Light)
        compose.runOnUiThread {
            appearance = Appearance.LIGHT
            showSheet = null
            ViewportVoiceMirrorController.applyStateForUiTest(
                phase = ViewportMirrorPhase.LISTENING,
                liveRms = 0.085f,
                activeHighlight = null,
            )
        }
        waitAndCapture(File(outDir, "android_01_viewport_listening_light.png"))

        // 2. Global Triple-Tap In-Place Amber Polish Highlight (Light)
        compose.runOnUiThread {
            ViewportVoiceMirrorController.applyStateForUiTest(
                phase = ViewportMirrorPhase.IDLE,
                liveRms = 0f,
                activeHighlight = polishSpanishHighlight,
            )
        }
        waitAndCapture(File(outDir, "android_02_viewport_polish_light.png"))

        // 3. Paper-and-Ink Living Sound Mirror — Clear Spanish Take (Light)
        compose.runOnUiThread {
            ViewportVoiceMirrorController.applyStateForUiTest()
            showSheet = 1
        }
        waitAndCapture(File(outDir, "android_03_mirror_clear_light.png"), extraWaitMs = 650L)

        // 4. Paper-and-Ink Living Sound Mirror — Vietnamese Glottal Polish (Light)
        compose.runOnUiThread { showSheet = 2 }
        waitAndCapture(
            File(outDir, "android_04_mirror_glottal_polish_light.png"),
            extraWaitMs = 650L,
        )

        // 5. Paper-and-Ink Living Sound Mirror — Vietnamese Glottal Polish (Dark)
        compose.runOnUiThread { appearance = Appearance.DARK }
        waitAndCapture(
            File(outDir, "android_05_mirror_glottal_polish_dark.png"),
            extraWaitMs = 650L,
        )

        // 6. Global Triple-Tap In-Place Sage Clear Highlight (Dark)
        compose.runOnUiThread {
            showSheet = null
            ViewportVoiceMirrorController.applyStateForUiTest(
                phase = ViewportMirrorPhase.IDLE,
                liveRms = 0f,
                activeHighlight = clearSpanishHighlight,
            )
        }
        waitAndCapture(File(outDir, "android_06_viewport_clear_dark.png"))

        compose.runOnUiThread { ViewportVoiceMirrorController.dismissAll() }
        refWavSpanish.delete()
        refWavVietnamese.delete()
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

    @Composable
    private fun GalleryChatBackdrop() {
        val palette = vipiPalette()
        val hl = ViewportVoiceMirrorController.activeHighlight
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .background(palette.canvas)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Box(
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(palette.action.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "S",
                        color = palette.action,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
                Column {
                    Text(
                        "Sofía",
                        color = palette.ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text("Spanish · Deep immersion", color = palette.secondary, fontSize = 12.sp)
                }
            }
            GalleryBubble(
                id = "msg-1",
                text = "¿Qué tal el fin de semana?",
                subtext = "10:14 AM",
                outgoing = false,
                highlight = hl?.takeIf { it.candidateId == "msg-1" },
            )
            GalleryBubble(
                id = "msg-out-1",
                text = "¡Genial! Fuimos al parque temprano.",
                subtext = "10:15 AM",
                outgoing = true,
                highlight = null,
            )
            GalleryBubble(
                id = "msg-2",
                text = "Me encanta ese perro pequeño",
                subtext = "10:16 AM",
                outgoing = false,
                highlight = hl?.takeIf { it.candidateId == "msg-2" },
            )
            GalleryBubble(
                id = "msg-3",
                text = "Vamos a tomar un café luego",
                subtext = "10:17 AM",
                outgoing = false,
                highlight = null,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    @Composable
    private fun GalleryBubble(
        id: String,
        text: String,
        subtext: String,
        outgoing: Boolean,
        highlight: ViewportActiveHighlight?,
    ) {
        val palette = vipiPalette()
        val isPolish = highlight?.feedback?.tone == PronunciationV3Core.CoachTone.POLISH_ONE
        val borderColor =
            when {
                highlight == null -> Color.Transparent
                isPolish -> Color(0xFFD98A2B)
                else -> Color(0xFF4D9A6A)
            }
        val bg =
            when {
                highlight != null && isPolish -> Color(0xFFD98A2B).copy(alpha = 0.14f)
                highlight != null -> Color(0xFF4D9A6A).copy(alpha = 0.14f)
                outgoing -> palette.outgoing
                else -> palette.incoming
            }
        val ink = if (outgoing && highlight == null) palette.outgoingInk else palette.ink
        val sec =
            if (outgoing && highlight == null) palette.outgoingSecondary else palette.secondary

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
        ) {
            Surface(
                color = bg,
                shape = RoundedCornerShape(20.dp),
                border = if (highlight != null) BorderStroke(1.5.dp, borderColor) else null,
                modifier = Modifier.widthIn(max = 290.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                    Text(text = text, color = ink, fontSize = 16.sp, lineHeight = 22.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(text = subtext, color = sec, fontSize = 11.sp)
                }
            }
        }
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
