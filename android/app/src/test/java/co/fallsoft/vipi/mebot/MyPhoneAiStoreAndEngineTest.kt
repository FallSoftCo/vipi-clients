package co.fallsoft.vipi.mebot

import com.google.mlkit.genai.common.FeatureStatus
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeMyPhoneAiBackend(
    var status: Int = FeatureStatus.AVAILABLE,
    var downloadEvents: List<MyPhoneAiDownloadEvent> = emptyList(),
    var systemPromptAvailable: Boolean = true,
    var responder: (String, String, Int) -> Flow<String> = { _, _, _ -> flowOf("Hello!") },
) : MyPhoneAiBackend {
    val recordedPrompts = ArrayList<Pair<String, String>>()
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
    ): Flow<String> {
        recordedPrompts.add(systemInstructions to prompt)
        return responder(systemInstructions, prompt, maxOutputTokens)
    }

    override fun close() {
        closed = true
    }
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
        val backend = FakeMyPhoneAiBackend { _, prompt, _ ->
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
        val backend = FakeMyPhoneAiBackend { _, _, _ ->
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
            val backend = FakeMyPhoneAiBackend { system, prompt, _ ->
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
}
