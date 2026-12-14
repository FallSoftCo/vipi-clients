package co.fallsoft.vipi

import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MlKitOcrScript
import co.fallsoft.vipi.immersion.NormPoint
import co.fallsoft.vipi.immersion.OcrLineInput
import co.fallsoft.vipi.immersion.OcrQuad
import co.fallsoft.vipi.immersion.OcrTextRole
import co.fallsoft.vipi.immersion.OverlayRenderStyle
import co.fallsoft.vipi.immersion.PhotoTagImmersion
import co.fallsoft.vipi.immersion.PhotoTextOcrProgress
import co.fallsoft.vipi.immersion.PhotoTextOverlayController
import co.fallsoft.vipi.immersion.PhotoTextOverlayLayout
import co.fallsoft.vipi.immersion.PhotoTextOverlayPhase
import co.fallsoft.vipi.immersion.PhotoTextPresentationMode
import co.fallsoft.vipi.immersion.PhotoTextRecognitionOutcome
import co.fallsoft.vipi.immersion.PhotoTextSceneRouter
import co.fallsoft.vipi.immersion.toPhotoVisionTag
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.SpeechState
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTextOverlayControllerTest {

    private class FakeSpeech : ConversationSpeech {
        override var state: SpeechState = SpeechState.READY
        override var error: String? = null
        override var activeMessage: String? = null
        override var interruption: Long = 0L
        val spokenRequests = mutableListOf<Pair<String, List<SpeechSpan>>>()
        var stopCount = 0

        override fun toggle(message: String, spans: List<SpeechSpan>) {
            if (activeMessage == message) {
                stop()
                return
            }
            activeMessage = message
            spokenRequests += message to spans
        }

        override fun stop() {
            stopCount++
            activeMessage = null
        }

        override fun showMutedVolumeControl() = Unit

        override fun failureMessage(): String = "unavailable"
    }

    private fun fakeTranslator(
        ready: Boolean = true,
        map: Map<String, String> = emptyMap(),
    ): LanguageTranslation =
        object : LanguageTranslation {
            override suspend fun prepare(
                source: String,
                target: String,
                cellularAllowed: Boolean,
            ) = throw AssertionError("Photo text immersion must never silently download models")

            override suspend fun isReady(source: String, target: String): Boolean = ready

            override suspend fun translate(text: String, source: String, target: String): String =
                map[text] ?: "[$target] $text"

            override fun close() = Unit
        }

    @Test
    fun defaultsCleanOffWithZeroOverlayClutter() {
        val controller =
            PhotoTextOverlayController(
                attachmentId = "att-clean",
                targetLanguage = "es",
                knownLanguage = "en",
            )
        assertFalse(controller.active)
        assertEquals(PhotoTextOverlayPhase.Off, controller.phase)
        assertTrue(controller.activeContentBlocks.isEmpty())
        assertFalse(controller.holdingOriginal)
        assertNull(controller.peekingBlockId)
    }

    @Test
    fun unsupportedScriptPairReportsCalmStatusWithoutRunningOcr() = runBlocking {
        var recognizerInvocations = 0
        val controller =
            PhotoTextOverlayController(
                attachmentId = "att-ar-ru",
                targetLanguage = "ar",
                knownLanguage = "ru",
            )

        controller.toggle()
        assertTrue(controller.active)
        assertEquals(
            PhotoTextOverlayPhase.UnsupportedScript(listOf("ar", "ru")),
            controller.phase,
        )

        controller.runAnalysis(1080f, 1920f) {
            recognizerInvocations++
            PhotoTextRecognitionOutcome.NoTextFound
        }
        assertEquals(0, recognizerInvocations)
        assertEquals(
            PhotoTextOverlayPhase.UnsupportedScript(listOf("ar", "ru")),
            controller.phase,
        )

        // Dismissing status banner returns viewer cleanly to Off.
        controller.onDismissStatus()
        assertFalse(controller.active)
        assertEquals(PhotoTextOverlayPhase.Off, controller.phase)
    }

    @Test
    fun partialScriptPairSurfacesUnsupportedScriptWhenNoSupportedTextFound() = runBlocking {
        val controller =
            PhotoTextOverlayController(
                attachmentId = "att-en-ar",
                targetLanguage = "ar",
                knownLanguage = "en",
            )
        controller.toggle()
        assertEquals(PhotoTextOverlayPhase.Recognizing, controller.phase)

        controller.runAnalysis(1080f, 1920f) {
            PhotoTextRecognitionOutcome.UnsupportedScript(listOf("ar"))
        }
        assertEquals(PhotoTextOverlayPhase.UnsupportedScript(listOf("ar")), controller.phase)
    }

    @Test
    fun moduleInstallDownloadProgressTransitionsCleanlyToInlineOverlayAndSpeech() = runBlocking {
        val speech = FakeSpeech()
        val translator =
            fakeTranslator(
                ready = true,
                map = mapOf("Fresh coffee every morning" to "毎朝淹れたてのコーヒー"),
            )
        val controller =
            PhotoTextOverlayController(
                attachmentId = "att-ja",
                targetLanguage = "ja",
                knownLanguage = "en",
                speechOverride = speech,
                resolveBlocksFn = { blocks, target, known ->
                    PhotoTagImmersion.resolveInternal(
                        tags = blocks.map { it.toPhotoVisionTag() },
                        targetLanguage = target,
                        knownLanguage = known,
                        translator = translator,
                        readingProvider = { text, lang ->
                            if (lang == "ja" && text == "毎朝淹れたてのコーヒー") {
                                FullMessageReading.available("maiasa iretate no kōhī")
                            } else {
                                FullMessageReading.notNeeded()
                            }
                        },
                    )
                },
            )

        val lines =
            listOf(
                OcrLineInput(
                    "l0",
                    "Fresh coffee every morning",
                    0.96f,
                    OcrQuad.fromAxisAligned(100f, 220f, 700f, 270f),
                    "Latn",
                )
            )
        val merged = PhotoTextOverlayLayout.mergeLines(lines)
        val bgStats =
            merged
                .filter { it.role == OcrTextRole.CONTENT }
                .associate {
                    it.id to
                        PhotoTextOverlayLayout.analyzeBackgroundSamples(
                            IntArray(16) { 0xFF15202B.toInt() }
                        )
                }

        val observedPhases = mutableListOf<PhotoTextOverlayPhase>()
        controller.toggle()
        observedPhases += controller.phase

        controller.runAnalysis(1080f, 1920f) { onProgress ->
            onProgress(PhotoTextOcrProgress.DownloadingModel(MlKitOcrScript.JAPANESE, null))
            observedPhases += controller.phase
            onProgress(PhotoTextOcrProgress.DownloadingModel(MlKitOcrScript.JAPANESE, 0.55f))
            observedPhases += controller.phase
            onProgress(PhotoTextOcrProgress.Scanning)
            observedPhases += controller.phase
            PhotoTextRecognitionOutcome.Ready(
                rawLines = lines,
                mergedBlocks = merged,
                backgroundStatsByBlockId = bgStats,
                scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("ja", "en"),
            )
        }
        observedPhases += controller.phase

        assertTrue(observedPhases[0] is PhotoTextOverlayPhase.Recognizing)
        assertEquals(
            PhotoTextOverlayPhase.DownloadingModel(MlKitOcrScript.JAPANESE, null),
            observedPhases[1],
        )
        assertEquals(
            PhotoTextOverlayPhase.DownloadingModel(MlKitOcrScript.JAPANESE, 0.55f),
            observedPhases[2],
        )
        assertTrue(observedPhases[3] is PhotoTextOverlayPhase.Recognizing)

        val ready = controller.phase as PhotoTextOverlayPhase.Ready
        assertEquals(PhotoTextPresentationMode.INLINE_OVERLAY, ready.presentationMode)
        assertFalse(ready.sheetOpen)
        assertEquals(1, ready.blocks.size)
        val block = ready.blocks.single()
        assertEquals("毎朝淹れたてのコーヒー", block.targetText)
        assertEquals("maiasa iretate no kōhī", block.readingText)
        assertEquals(OverlayRenderStyle.IN_PLACE_MATCHED_CARD, block.appearance.style)

        // Tap-to-peek, reading toggle, hold-to-reveal, and explicit Speaker button
        controller.onTapBlock(block.block.id)
        assertEquals(block.block.id, controller.peekingBlockId)
        controller.onToggleReading(block.block.id)
        assertEquals(
            "maiasa iretate no kōhī",
            block.displayText(block.block.id in controller.showReadingIds),
        )

        controller.onHoldRevealStart(block.block.id)
        assertTrue(controller.holdingOriginal)
        assertEquals(block.block.id, controller.holdingBlockId)
        controller.onHoldRevealEnd()
        assertFalse(controller.holdingOriginal)

        controller.onSpeakBlock(block)
        assertEquals(block.block.id, controller.speakingBlockId())
        assertEquals(1, speech.spokenRequests.size)
        assertEquals(listOf(SpeechSpan("毎朝淹れたてのコーヒー", "ja")), speech.spokenRequests[0].second)

        // Tapping toggle OFF stops active speech and clears overlay cleanly.
        controller.toggle()
        assertFalse(controller.active)
        assertEquals(PhotoTextOverlayPhase.Off, controller.phase)
        assertNull(speech.activeMessage)
    }

    @Test
    fun denseMenuRoutesToModalSheetWithSpeakAllAndReusesSessionCache() = runBlocking {
        val speech = FakeSpeech()
        val translator = fakeTranslator(ready = true)
        val controller =
            PhotoTextOverlayController(
                attachmentId = "att-menu",
                targetLanguage = "de",
                knownLanguage = "en",
                speechOverride = speech,
                resolveBlocksFn = { blocks, target, known ->
                    PhotoTagImmersion.resolveInternal(
                        tags = blocks.map { it.toPhotoVisionTag() },
                        targetLanguage = target,
                        knownLanguage = known,
                        translator = translator,
                        readingProvider = { _, _ -> FullMessageReading.notNeeded() },
                    )
                },
            )

        val menuLines =
            (0 until 9).map { idx ->
                OcrLineInput(
                    id = "m-$idx",
                    text = "Signature Dish Number $idx",
                    confidence = 0.98f,
                    quad = OcrQuad.fromAxisAligned(60f, 100f + idx * 80f, 450f, 128f + idx * 80f),
                    script = "Latn",
                )
            }
        val merged = PhotoTextOverlayLayout.mergeLines(menuLines)
        val paperStats =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(16) { 0xFFF5EEDE.toInt() })
        var ocrCalls = 0
        val recognize: suspend ((PhotoTextOcrProgress) -> Unit) -> PhotoTextRecognitionOutcome = {
            ocrCalls++
            PhotoTextRecognitionOutcome.Ready(
                rawLines = menuLines,
                mergedBlocks = merged,
                backgroundStatsByBlockId = merged.associate { it.id to paperStats },
                scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("de", "en"),
            )
        }

        controller.toggle()
        controller.runAnalysis(1080f, 1440f, recognizeFn = recognize)

        val ready = controller.phase as PhotoTextOverlayPhase.Ready
        assertEquals(PhotoTextPresentationMode.SHEET, ready.presentationMode)
        assertTrue(ready.sheetOpen)
        assertEquals(9, ready.blocks.size)
        assertEquals(1, ocrCalls)

        // Dismiss sheet (keeps subtle outlines), re-open sheet, and speak full sheet in reading
        // order.
        controller.dismissSheet()
        assertFalse((controller.phase as PhotoTextOverlayPhase.Ready).sheetOpen)
        controller.openSheet()
        assertTrue((controller.phase as PhotoTextOverlayPhase.Ready).sheetOpen)

        controller.onSpeakAll(ready.blocks)
        assertTrue(controller.isSpeakingFullSheet())
        assertEquals(9, speech.spokenRequests.single().second.size)

        // Toggle OFF then ON reuses session-cached OCR without re-running ML Kit.
        controller.toggle()
        assertEquals(PhotoTextOverlayPhase.Off, controller.phase)
        controller.toggle()
        controller.runAnalysis(1080f, 1440f, recognizeFn = recognize)
        assertEquals(1, ocrCalls)
        assertEquals(
            PhotoTextPresentationMode.SHEET,
            (controller.phase as PhotoTextOverlayPhase.Ready).presentationMode,
        )
    }

    @Test
    fun busyMemeRoutesToPeekCaptionAndSkewedSignPreservesOrientedQuad() = runBlocking {
        val memeLines =
            listOf(
                OcrLineInput(
                    "m0",
                    "WHEN YOU ORDER ESPRESSO",
                    0.99f,
                    OcrQuad.fromAxisAligned(70f, 35f, 930f, 100f),
                ),
                OcrLineInput(
                    "m1",
                    "AND THEY UNDERSTAND",
                    0.99f,
                    OcrQuad.fromAxisAligned(140f, 820f, 860f, 890f),
                ),
            )
        val mergedMeme = PhotoTextOverlayLayout.mergeLines(memeLines)
        val splitBg =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(
                IntArray(20) { if (it < 10) 0xFFFFFFFF.toInt() else 0xFF0A0A0E.toInt() }
            )

        val memeController =
            PhotoTextOverlayController("att-meme", targetLanguage = "es", knownLanguage = "en")
        memeController.toggle()
        memeController.runAnalysis(1080f, 1080f) {
            PhotoTextRecognitionOutcome.Ready(
                rawLines = memeLines,
                mergedBlocks = mergedMeme,
                backgroundStatsByBlockId = mergedMeme.associate { it.id to splitBg },
                scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("es", "en"),
            )
        }
        val memeReady = memeController.phase as PhotoTextOverlayPhase.Ready
        assertEquals(PhotoTextPresentationMode.PEEK_CAPTION, memeReady.presentationMode)
        assertFalse(memeReady.sheetOpen)
        assertEquals(
            OverlayRenderStyle.MINIMAL_OUTLINE_OR_PEEK,
            memeReady.blocks.first().appearance.style,
        )

        // Skewed street sign preserves oriented quad tilt in INLINE_OVERLAY mode.
        val tiltedQuad =
            OcrQuad(
                topLeft = NormPoint(166f, 250f),
                topRight = NormPoint(535f, 196f),
                bottomRight = NormPoint(541f, 260f),
                bottomLeft = NormPoint(172f, 318f),
            )
        val signLines = listOf(OcrLineInput("s0", "CALLE DE ALCALÁ", 0.99f, tiltedQuad))
        val mergedSign = PhotoTextOverlayLayout.mergeLines(signLines)
        val signBg =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(16) { 0xFF1A4E8A.toInt() })
        val signController =
            PhotoTextOverlayController("att-sign", targetLanguage = "en", knownLanguage = "es")
        signController.toggle()
        signController.runAnalysis(1080f, 810f) {
            PhotoTextRecognitionOutcome.Ready(
                rawLines = signLines,
                mergedBlocks = mergedSign,
                backgroundStatsByBlockId = mergedSign.associate { it.id to signBg },
                scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("en", "es"),
            )
        }
        val signReady = signController.phase as PhotoTextOverlayPhase.Ready
        assertEquals(PhotoTextPresentationMode.INLINE_OVERLAY, signReady.presentationMode)
        assertTrue(abs(signReady.blocks.single().block.quad.tiltAngleDegrees - (-8.3f)) < 2f)
    }

    @Test
    fun deactivateDuringInFlightRecognitionDiscardsStaleResultAndUntranslatedSpeechIsGuarded() =
        runBlocking {
            val speech = FakeSpeech()
            val gate = CompletableDeferred<Unit>()
            val controller =
                PhotoTextOverlayController(
                    attachmentId = "att-race",
                    targetLanguage = "ja",
                    knownLanguage = "en",
                    speechOverride = speech,
                )
            controller.toggle()
            val job = launch {
                controller.runAnalysis(1080f, 1920f) {
                    gate.await()
                    PhotoTextRecognitionOutcome.NoTextFound
                }
            }
            // User turns Text OFF while recognition is still in flight.
            controller.deactivate()
            gate.complete(Unit)
            job.join()
            assertFalse(controller.active)
            assertEquals(PhotoTextOverlayPhase.Off, controller.phase)

            // Untranslated block (translation pack not ready) must NOT speak English via Japanese
            // TTS.
            val lines =
                listOf(
                    OcrLineInput(
                        "u0",
                        "Bakery",
                        0.95f,
                        OcrQuad.fromAxisAligned(100f, 200f, 350f, 250f),
                    )
                )
            val merged = PhotoTextOverlayLayout.mergeLines(lines)
            val bg =
                PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(8) { 0xFFFFFFFF.toInt() })
            controller.toggle()
            controller.runAnalysis(1080f, 1920f) {
                PhotoTextRecognitionOutcome.Ready(
                    rawLines = lines,
                    mergedBlocks = merged,
                    backgroundStatsByBlockId = merged.associate { it.id to bg },
                    scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("ja", "en"),
                )
            }
            val block = (controller.phase as PhotoTextOverlayPhase.Ready).blocks.single()
            assertFalse(block.isSpeakableInTarget("ja"))
            controller.onSpeakBlock(block)
            assertTrue(speech.spokenRequests.isEmpty())
        }
}
