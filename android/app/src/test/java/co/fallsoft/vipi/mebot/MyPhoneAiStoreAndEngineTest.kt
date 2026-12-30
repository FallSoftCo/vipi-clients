package co.fallsoft.vipi.mebot

import android.graphics.Bitmap
import com.google.mlkit.genai.common.FeatureStatus
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeMyPhoneAiBackend(
    var status: Int = FeatureStatus.AVAILABLE,
    var downloadEvents: List<MyPhoneAiDownloadEvent> = emptyList(),
    var systemPromptAvailable: Boolean = true,
    var responder: (String, String, Int, MyPhoneAiImagePayload?) -> Flow<String> = { _, _, _, _ ->
        flowOf("Hello!")
    },
) : MyPhoneAiBackend {
    val recordedPrompts = ArrayList<Pair<String, String>>()
    val recordedImages = ArrayList<MyPhoneAiImagePayload?>()
    var closed = false

    override suspend fun checkStatus(): Int = status

    override fun download(): Flow<MyPhoneAiDownloadEvent> = flow {
        for (event in downloadEvents) {
            if (event is MyPhoneAiDownloadEvent.Completed) status = FeatureStatus.AVAILABLE
            emit(event)
        }
    }

    override suspend fun isSystemPromptAvailable(): Boolean = systemPromptAvailable

    override fun generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        image: MyPhoneAiImagePayload?,
    ): Flow<String> {
        recordedPrompts.add(systemInstructions to prompt)
        recordedImages.add(image)
        return responder(systemInstructions, prompt, maxOutputTokens, image)
    }

    override fun close() {
        closed = true
    }
}

private class FakeMediaPreprocessor(
    var ocrText: String? = null,
    var transcript: String? = null,
    var videoDurationMs: Long? = 5_000L,
) : MyPhoneAiMediaPreprocessor {
    override suspend fun decodeAndScalePhoto(bytes: ByteArray, maxDimension: Int): Bitmap? = null

    override suspend fun extractPhotoContext(
        bitmap: Bitmap,
        knownLanguage: String,
        targetLanguage: String,
    ): String? = ocrText

    override suspend fun transcribeMedia(
        bytes: ByteArray,
        mimeType: String,
        durationMs: Long,
        knownLanguage: String,
        targetLanguage: String,
    ): String? = transcript

    override suspend fun extractVideoMetadata(
        bytes: ByteArray,
        mimeType: String,
    ): MyPhoneAiVideoMetadata =
        MyPhoneAiVideoMetadata(keyframe = null, durationMs = videoDurationMs)
}

class MyPhoneAiStoreAndEngineTest {
    private fun tempDir(): File = Files.createTempDirectory("my-phone-ai-test").toFile()

    @Test
    fun availabilityMapsAllFeatureStatuses() = runBlocking {
        val backend = FakeMyPhoneAiBackend(status = FeatureStatus.AVAILABLE)
        val engine = MyPhoneAiEngine { backend }
        assertEquals(MyPhoneAiAvailability.AVAILABLE, engine.availability())

        backend.status = FeatureStatus.DOWNLOADABLE
        assertEquals(MyPhoneAiAvailability.DOWNLOADABLE, engine.availability())

        backend.status = FeatureStatus.DOWNLOADING
        assertEquals(MyPhoneAiAvailability.DOWNLOADING, engine.availability())

        backend.status = FeatureStatus.UNAVAILABLE
        assertEquals(MyPhoneAiAvailability.UNAVAILABLE, engine.availability())
        engine.close()
        assertTrue(backend.closed)
    }

    @Test
    fun engineStreamsDeltasAndTrimsOldestTurnsOnContextWindowExceeded() = runBlocking {
        var attempt = 0
        val backend = FakeMyPhoneAiBackend { _, prompt, _, _ ->
            attempt++
            if (attempt == 1) {
                assertTrue(prompt.contains("turn-1"))
                flow {
                    emit("partial-should-reset")
                    throw MyPhoneAiBackendException(MyPhoneAiFailureKind.CONTEXT_WINDOW_EXCEEDED)
                }
            } else {
                assertFalse(
                    "Expected oldest turns trimmed on retry: $prompt",
                    prompt.contains("turn-1"),
                )
                assertFalse(
                    "Expected oldest turns trimmed on retry: $prompt",
                    prompt.contains("turn-2"),
                )
                assertTrue(prompt.contains("turn-3"))
                flow {
                    emit("Hola ")
                    emit("amigo")
                }
            }
        }
        val engine = MyPhoneAiEngine { backend }
        val prior =
            listOf(
                MyPhoneAiMessage("1", MyPhoneAiRole.USER, "turn-1", 1L),
                MyPhoneAiMessage("2", MyPhoneAiRole.ASSISTANT, "turn-2", 2L),
                MyPhoneAiMessage("3", MyPhoneAiRole.USER, "turn-3", 3L),
                MyPhoneAiMessage("4", MyPhoneAiRole.ASSISTANT, "turn-4", 4L),
            )
        val partials = ArrayList<String>()
        val result = engine.replyStream("system", prior, "latest") { partials.add(it) }
        assertEquals(MyPhoneAiReplyResult.Success("Hola amigo", trimmedContext = true), result)
        assertTrue("Expected partial reset on context retry", partials.contains(""))
        assertEquals("Hola amigo", partials.last())
        engine.close()
    }

    @Test
    fun enginePropagatesCancellation() = runBlocking {
        val backend = FakeMyPhoneAiBackend { _, _, _, _ ->
            flow { throw CancellationException("user stopped") }
        }
        val engine = MyPhoneAiEngine { backend }
        var sawCancellation = false
        try {
            engine.replyStream("sys", emptyList(), "hi") {}
        } catch (_: CancellationException) {
            sawCancellation = true
        }
        assertTrue(sawCancellation)
        engine.close()
    }

    @Test
    fun storeEncryptsOnDiskPersistsAcrossRestartAndWipesCleanly() = runBlocking {
        val dir = tempDir()
        try {
            val cipher = JvmAesGcmMyPhoneCipher()
            val backend = FakeMyPhoneAiBackend { system, prompt, _, _ ->
                assertTrue(system.contains("es"))
                assertTrue(prompt.contains("Good morning"))
                flowOf("¡Buenos ", "días!")
            }
            val store1 =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = cipher,
                    engine = MyPhoneAiEngine { backend },
                    clockMs = { 1000L },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertEquals(MyPhoneAiAvailability.AVAILABLE, store1.refreshAvailabilityNow())
            store1.updatePracticeLanguageOverride("es")
            assertTrue(
                store1.sendMessage(
                    rawText = "Good morning",
                    knownLanguage = "en",
                    defaultTargetLanguage = "fr",
                    immersionEnabled = true,
                )
            )
            store1.persistNowForTests()
            assertEquals(2, store1.messages.size)
            assertEquals("¡Buenos días!", store1.messages.last().text)

            val encryptedFile =
                File(dir, "${MyPhoneAiStore.DIR_NAME}/${MyPhoneAiStore.THREAD_FILE_NAME}")
            assertTrue(encryptedFile.exists())
            val rawDisk = encryptedFile.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(
                "Plaintext message must never appear on disk",
                rawDisk.contains("Good morning"),
            )
            assertFalse("Plaintext reply must never appear on disk", rawDisk.contains("Buenos"))

            val wrongCipher = JvmAesGcmMyPhoneCipher()
            val storeWrongKey =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = wrongCipher,
                    engine = MyPhoneAiEngine { FakeMyPhoneAiBackend() },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertTrue("Wrong key must fail closed", storeWrongKey.messages.isEmpty())
            storeWrongKey.close()

            val store2 =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = cipher,
                    engine = MyPhoneAiEngine { FakeMyPhoneAiBackend() },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertEquals(2, store2.messages.size)
            assertEquals("es", store2.practiceLanguageOverride)
            assertEquals("Good morning", store2.messages[0].text)
            assertEquals("¡Buenos días!", store2.messages[1].text)

            MyPhoneAiStore.clearForAccountDeletion(dir, null, cipher)
            assertTrue(store2.messages.isEmpty())
            assertNull(store2.practiceLanguageOverride)
            assertFalse(File(dir, MyPhoneAiStore.DIR_NAME).exists())

            val storeAfterWipe =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = cipher,
                    engine = MyPhoneAiEngine { FakeMyPhoneAiBackend() },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertTrue(storeAfterWipe.messages.isEmpty())
            assertNotEquals(encryptedFile.exists(), true)
            store1.close()
            store2.close()
            storeAfterWipe.close()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun storeHandlesDownloadFlowAndBlocksSendWhileUnavailable() = runBlocking {
        val dir = tempDir()
        try {
            val backend =
                FakeMyPhoneAiBackend(
                    status = FeatureStatus.DOWNLOADABLE,
                    downloadEvents =
                        listOf(
                            MyPhoneAiDownloadEvent.Started(100L),
                            MyPhoneAiDownloadEvent.Progress(50L),
                            MyPhoneAiDownloadEvent.Completed,
                        ),
                )
            val store =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = JvmAesGcmMyPhoneCipher(),
                    engine = MyPhoneAiEngine { backend },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertEquals(MyPhoneAiAvailability.DOWNLOADABLE, store.refreshAvailabilityNow())
            assertFalse(store.sendMessage("Hi", "en", "es", true))
            store.startDownload()
            assertEquals(MyPhoneAiAvailability.AVAILABLE, store.availability)
            assertTrue(store.sendMessage("Hi", "en", "es", true))
            assertEquals(2, store.messages.size)
            store.clearHistory()
            assertTrue(store.messages.isEmpty())
            store.close()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun encryptedMediaBlobRoundTripsRejectsTraversalAndWipesOnClearAndErasure() = runBlocking {
        val dir = tempDir()
        val cacheDir = tempDir()
        try {
            val cipher = JvmAesGcmMyPhoneCipher()
            val store =
                MyPhoneAiStore(
                    noBackupFilesDirProvider = { dir },
                    cipher = cipher,
                    engine = MyPhoneAiEngine { FakeMyPhoneAiBackend() },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                    cacheDirProvider = { cacheDir },
                )
            val secretBytes = "super-secret-photo-bytes-123".toByteArray(Charsets.UTF_8)
            assertFalse(store.writeEncryptedMedia("../escape.jpg", secretBytes))
            assertFalse(store.writeEncryptedMedia("sub/photo.jpg", secretBytes))
            assertFalse(store.writeEncryptedMedia("bad\\photo.jpg", secretBytes))
            assertFalse(store.writeEncryptedMedia("nul\u0000.jpg", secretBytes))
            assertFalse(store.writeEncryptedMedia("", secretBytes))
            assertNull(store.readEncryptedMedia("../escape.jpg"))
            assertFalse(File(dir, "escape.jpg").exists())

            assertTrue(store.writeEncryptedMedia("photo_safe.jpg", secretBytes))
            val onDisk =
                File(
                    dir,
                    "${MyPhoneAiStore.DIR_NAME}/${MyPhoneAiStore.MEDIA_DIR_NAME}/photo_safe.jpg",
                )
            assertTrue(onDisk.isFile)
            assertFalse(
                "Plaintext media bytes must never appear on disk",
                onDisk.readBytes().toString(Charsets.ISO_8859_1).contains("super-secret-photo"),
            )
            assertArrayEquals(secretBytes, store.readEncryptedMedia("photo_safe.jpg"))

            val staged =
                store.writeScopedTempPlaybackFile(
                    MyPhoneAiAttachment(
                        MyPhoneAiAttachmentKind.VOICE_NOTE,
                        "photo_safe.jpg",
                        "audio/mp4",
                    ),
                    cacheDir,
                )
            assertNotNull(staged)
            assertTrue(staged!!.isFile)

            val wrongKeyStore =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = JvmAesGcmMyPhoneCipher(),
                    engine = MyPhoneAiEngine { FakeMyPhoneAiBackend() },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            assertNull(wrongKeyStore.readEncryptedMedia("photo_safe.jpg"))
            wrongKeyStore.close()

            store.clearChat()
            assertFalse("clearChat must wipe media blobs", onDisk.exists())
            assertFalse("clearChat must wipe temp playback file", staged.exists())
            assertFalse(
                File(dir, "${MyPhoneAiStore.DIR_NAME}/${MyPhoneAiStore.MEDIA_DIR_NAME}").exists()
            )

            assertTrue(store.writeEncryptedMedia("voice_wipe.m4a", secretBytes))
            val wipeFile =
                File(
                    dir,
                    "${MyPhoneAiStore.DIR_NAME}/${MyPhoneAiStore.MEDIA_DIR_NAME}/voice_wipe.m4a",
                )
            assertTrue(wipeFile.exists())
            MyPhoneAiStore.clearForAccountDeletion(dir, null, cipher)
            assertFalse(wipeFile.exists())
            assertFalse(File(dir, MyPhoneAiStore.DIR_NAME).exists())
            store.close()
        } finally {
            dir.deleteRecursively()
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun engineForwardsImagePayloadAndFallsBackToOcrTextOnGenAiFailure() = runBlocking {
        val sampleJpeg =
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val backend = FakeMyPhoneAiBackend { _, prompt, _, image ->
            if (image != null) {
                assertArrayEquals(sampleJpeg, image.jpegBytes)
                flow {
                    throw MyPhoneAiBackendException(
                        MyPhoneAiFailureKind.UNAVAILABLE,
                        imageAttemptFailed = true,
                    )
                }
            } else {
                assertTrue(
                    "Fallback prompt must retain OCR context: $prompt",
                    prompt.contains("Panadería"),
                )
                assertTrue(
                    "Fallback prompt must retain user question: $prompt",
                    prompt.contains("What is this?"),
                )
                flowOf("It's a bakery sign.")
            }
        }
        val engine = MyPhoneAiEngine { backend }
        val photo =
            MyPhoneAiAttachment(
                kind = MyPhoneAiAttachmentKind.PHOTO,
                relativePath = "cafe_01.jpg",
                mimeType = "image/jpeg",
                extractedContext = "Panadería Artesanal",
            )
        val result =
            engine.replyStream(
                systemInstructions = "system",
                priorTurns = emptyList(),
                userText = "What is this?",
                attachment = photo,
                image = MyPhoneAiImagePayload(jpegBytes = sampleJpeg),
            ) {}
        assertEquals(2, backend.recordedImages.size)
        assertNotNull(backend.recordedImages[0])
        assertNull(backend.recordedImages[1])
        assertEquals(
            MyPhoneAiReplyResult.Success("It's a bakery sign.", trimmedContext = false),
            result,
        )
        engine.close()
    }

    @Test
    fun storeSendsVoiceNoteAndVideoCircleWithMultiTurnContextPreservation() = runBlocking {
        val dir = tempDir()
        val scratch = tempDir()
        try {
            val cipher = JvmAesGcmMyPhoneCipher()
            val preprocessor =
                FakeMediaPreprocessor(
                    transcript = "Nos vemos en la plaza",
                    videoDurationMs = 6_000L,
                )
            val backend = FakeMyPhoneAiBackend { _, prompt, _, _ ->
                flowOf("Reply for: ${prompt.take(30)}")
            }
            val store =
                MyPhoneAiStore(
                    noBackupFilesDir = dir,
                    cipher = cipher,
                    engine = MyPhoneAiEngine { backend },
                    clockMs = { 2_000L },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Unconfined,
                    mediaPreprocessor = preprocessor,
                )
            assertEquals(MyPhoneAiAvailability.AVAILABLE, store.refreshAvailabilityNow())

            val voiceFile =
                File(scratch, "capture.m4a").apply { writeBytes("fake-m4a-audio".toByteArray()) }
            assertTrue(
                store.sendVoiceNoteMessage(
                    audioFile = voiceFile,
                    durationMs = 4_200L,
                    knownLanguage = "en",
                    defaultTargetLanguage = "es",
                    immersionEnabled = true,
                    deleteSourceFile = true,
                )
            )
            assertFalse(
                "Owned voice capture file must be deleted after encryption",
                voiceFile.exists(),
            )
            assertEquals(2, store.messages.size)
            assertEquals(MyPhoneAiAttachmentKind.VOICE_NOTE, store.messages[0].attachment?.kind)
            assertEquals("Nos vemos en la plaza", store.messages[0].attachment?.extractedContext)
            assertTrue(backend.recordedPrompts[0].second.contains("[Voice note (0:04)]"))

            val circleFile =
                File(scratch, "circle.mp4").apply { writeBytes("fake-mp4-circle".toByteArray()) }
            assertTrue(
                store.sendVideoMessage(
                    videoFile = circleFile,
                    isVideoCircle = true,
                    caption = "Translate",
                    knownLanguage = "en",
                    defaultTargetLanguage = "es",
                    immersionEnabled = true,
                    deleteSourceFile = true,
                )
            )
            assertFalse(
                "Owned video circle file must be deleted after encryption",
                circleFile.exists(),
            )
            assertEquals(MyPhoneAiAttachmentKind.VIDEO_CIRCLE, store.messages[2].attachment?.kind)
            assertEquals(6_000L, store.messages[2].attachment?.durationMs)
            assertTrue(backend.recordedPrompts[1].second.contains("Audio: Nos vemos en la plaza"))

            assertTrue(store.sendMessage("Follow up", "en", "es", true))
            val followUpPrompt = backend.recordedPrompts.last().second
            assertTrue(
                "Multi-turn follow-up must keep voice note transcript",
                followUpPrompt.contains("[Voice note (0:04)]"),
            )
            assertTrue(
                "Multi-turn follow-up must keep video circle context",
                followUpPrompt.contains("[Video circle (0:06)]"),
            )
            store.close()
        } finally {
            dir.deleteRecursively()
            scratch.deleteRecursively()
        }
    }
}
