package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.BergamotCatalog
import co.fallsoft.vipi.immersion.BergamotDemotionState
import co.fallsoft.vipi.immersion.BergamotDirectionSpec
import co.fallsoft.vipi.immersion.BergamotFileSpec
import co.fallsoft.vipi.immersion.BergamotLanguageSpec
import co.fallsoft.vipi.immersion.BergamotManifest
import co.fallsoft.vipi.immersion.BergamotNativeRuntime
import co.fallsoft.vipi.immersion.BergamotPackException
import co.fallsoft.vipi.immersion.BergamotPackFailureKind
import co.fallsoft.vipi.immersion.BergamotPackRepository
import co.fallsoft.vipi.immersion.BergamotTranslationEngine
import co.fallsoft.vipi.immersion.ConversationTranslationUiState
import co.fallsoft.vipi.immersion.LocalTranslation
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.immersion.MessageTranslationState
import co.fallsoft.vipi.immersion.PackNetwork
import co.fallsoft.vipi.immersion.PlayAssetBergamotPackStore
import co.fallsoft.vipi.immersion.ResolvedBergamotDirection
import co.fallsoft.vipi.immersion.availableTranslationLanguages
import co.fallsoft.vipi.immersion.bergamotAbiSupportedProviderForTest
import co.fallsoft.vipi.immersion.translationCodes
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.android.play.core.assetpacks.AssetPackManager
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.AssetPackStates
import com.google.android.play.core.assetpacks.model.AssetPackErrorCode
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translator
import java.io.File
import java.lang.reflect.Proxy
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BergamotConcurrencyAndPackStoreTest {
    @Test
    fun removeLanguageSerializesWithTranslateAndEvictsEvenWhenCancelled() = runBlocking {
        val removeStarted = CompletableDeferred<Unit>()
        val allowRemoveToFinish = CompletableDeferred<Unit>()
        val installed = mutableSetOf("fr")
        val repo =
            object : BergamotPackRepository {
                override fun isInstalled(code: String): Boolean = code in installed

                override fun installedCodes(candidates: Collection<String>): Set<String> =
                    candidates.filter { it in installed }.toSet()

                override fun resolveDirection(code: String, enToXx: Boolean) =
                    if (code !in installed) null
                    else
                        ResolvedBergamotDirection(
                            modelPath = "/packs/$code/model.bin",
                            srcVocabPath = "/packs/$code/vocab.spm",
                            trgVocabPath = "/packs/$code/vocab.spm",
                            lexPath = null,
                        )

                override suspend fun download(code: String, cellularAllowed: Boolean) {
                    installed += code
                }

                override suspend fun remove(code: String) {
                    removeStarted.complete(Unit)
                    try {
                        allowRemoveToFinish.await()
                    } finally {
                        installed -= code
                    }
                }
            }
        val liveHandles = mutableSetOf<Long>()
        val nextHandle = AtomicInteger(1)
        val runtime =
            object : BergamotNativeRuntime {
                override fun isSupported(): Boolean = true

                override fun createModel(configYaml: String): Long =
                    nextHandle.getAndIncrement().toLong().also { liveHandles += it }

                override fun translate(handle: Long, text: ByteArray): ByteArray {
                    check(handle in liveHandles)
                    return "ok".toByteArray(Charsets.UTF_8)
                }

                override fun destroyModel(handle: Long) {
                    liveHandles.remove(handle)
                }
            }
        val engine = BergamotTranslationEngine(repo, runtime)
        assertEquals("ok", engine.translateLeg("hello", "en", "fr"))
        assertEquals(1, engine.loadedModelCountForTest())

        // Start removal and cancel it while packRepo.remove is suspended.
        val removeJob = launch(Dispatchers.Default) { engine.removeLanguage("fr") }
        removeStarted.await()
        // Concurrent translateLeg must block behind removeLanguage's mutex and then fail cleanly
        // after removal rather than reloading files mid-deletion.
        val translateResult =
            async(Dispatchers.Default) { runCatching { engine.translateLeg("hi", "en", "fr") } }
        removeJob.cancel()
        removeJob.join()

        // NonCancellable eviction must have cleared all native handles for "fr".
        assertEquals(0, engine.loadedModelCountForTest())
        assertTrue(liveHandles.isEmpty())
        assertTrue(translateResult.await().isFailure)
    }

    @Test
    fun playAssetPackStoreUnregistersListenerOnFailureAndCancelsOnWifiLoss() = runBlocking {
        val tmpDir = java.nio.file.Files.createTempDirectory("bergamot-pad-test").toFile()
        try {
            val manifest = testManifest("fr", tmpDir, createFiles = false)
            val listeners = CopyOnWriteArrayList<AssetPackStateUpdateListener>()
            val cancelledPacks = CopyOnWriteArrayList<String>()
            val fetchDeferred = TaskCompletionSource<AssetPackStates>()

            val fakeManager =
                Proxy.newProxyInstance(
                    AssetPackManager::class.java.classLoader,
                    arrayOf(AssetPackManager::class.java),
                ) { _, method, args ->
                    when (method.name) {
                        "registerListener" -> {
                            listeners += args[0] as AssetPackStateUpdateListener
                            null
                        }
                        "unregisterListener" -> {
                            listeners -= args[0] as AssetPackStateUpdateListener
                            null
                        }
                        "fetch" -> fetchDeferred.task
                        "cancel" -> {
                            @Suppress("UNCHECKED_CAST")
                            cancelledPacks += (args[0] as List<String>)
                            null
                        }
                        "getPackLocation" -> null
                        else -> null
                    }
                } as AssetPackManager

            val networkFlow = MutableSharedFlow<PackNetwork>(replay = 1)
            networkFlow.emit(PackNetwork(connected = true, wifi = true))

            val store =
                PlayAssetBergamotPackStore(
                    managerProvider = { fakeManager },
                    manifestProvider = { manifest },
                    networkProvider = { PackNetwork(connected = true, wifi = true) },
                    networkFlowProvider = { networkFlow },
                    privateBaseDirProvider = { tmpDir },
                )

            val pendingState =
                object : AssetPackState() {
                    override fun name(): String = "bergamot_fr"

                    override fun status(): Int = AssetPackStatus.DOWNLOADING

                    override fun errorCode(): Int = AssetPackErrorCode.NO_ERROR

                    override fun bytesDownloaded(): Long = 0L

                    override fun totalBytesToDownload(): Long = 100L

                    override fun transferProgressPercentage(): Int = 0

                    override fun updateAvailability(): Int = 0

                    override fun availableVersionTag(): String = "1"

                    override fun installedVersionTag(): String = "1"
                }
            val fakeStates =
                object : AssetPackStates() {
                    override fun totalBytes(): Long = 100L

                    override fun packStates(): Map<String, AssetPackState> =
                        mapOf("bergamot_fr" to pendingState)
                }
            fetchDeferred.setResult(fakeStates)

            val downloadJob =
                async(Dispatchers.Default) {
                    try {
                        store.download("fr", cellularAllowed = false)
                        null
                    } catch (e: BergamotPackException) {
                        e
                    }
                }

            // Wait until listener is registered, then drop Wi-Fi mid-download.
            var waited = 0
            while (listeners.isEmpty() && waited < 200) {
                kotlinx.coroutines.delay(5)
                waited++
            }
            assertEquals(1, listeners.size)
            networkFlow.emit(PackNetwork(connected = true, wifi = false))

            val error = downloadJob.await()
            assertEquals(BergamotPackFailureKind.WIFI_REQUIRED, error?.kind)
            assertTrue("bergamot_fr" in cancelledPacks)
            assertTrue("Listener must be unregistered on exit", listeners.isEmpty())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun playAssetPackStoreVerifiesPrivatePackSha256AndRejectsTampering() {
        val tmpDir = java.nio.file.Files.createTempDirectory("bergamot-sha-test").toFile()
        try {
            val manifest = testManifest("fr", tmpDir, createFiles = true)
            val fakeManager =
                Proxy.newProxyInstance(
                    AssetPackManager::class.java.classLoader,
                    arrayOf(AssetPackManager::class.java),
                ) { _, method, _ ->
                    if (method.name == "getPackLocation") null else null
                } as AssetPackManager

            val store =
                PlayAssetBergamotPackStore(
                    managerProvider = { fakeManager },
                    manifestProvider = { manifest },
                    networkProvider = { PackNetwork(connected = false, wifi = false) },
                    networkFlowProvider = { null },
                    privateBaseDirProvider = { tmpDir },
                )
            assertTrue(store.isInstalled("fr"))

            // Tamper a single byte while keeping byte length identical; SHA-256 must reject it.
            val modelFile = File(tmpDir, "bergamot/fr/en_to_xx/model.bin")
            val tampered = modelFile.readBytes().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
            modelFile.writeBytes(tampered)
            modelFile.setLastModified(modelFile.lastModified() + 5_000L)
            assertFalse(store.isInstalled("fr"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun practiceLanguagesGatesBergamotOnlyCodesOnDemotion() {
        val prevProvider = bergamotAbiSupportedProviderForTest
        val prevDemoted = BergamotDemotionState.isDemoted()
        try {
            bergamotAbiSupportedProviderForTest = { true }
            BergamotDemotionState.update(false)
            assertTrue(translationCodes.containsAll(BergamotCatalog.BERGAMOT_ONLY_CODES))
            assertTrue(availableTranslationLanguages().any { it.code == "sr" })

            BergamotDemotionState.update(true)
            for (code in BergamotCatalog.BERGAMOT_ONLY_CODES) {
                assertFalse("Demoted Bergamot must hide $code", code in translationCodes)
            }
            assertTrue("ML Kit languages remain available when demoted", "fr" in translationCodes)
        } finally {
            bergamotAbiSupportedProviderForTest = prevProvider
            BergamotDemotionState.update(prevDemoted)
        }
    }

    @Test
    fun localTranslationCloseWaitsUntilInFlightTranslateFinishes() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val translateTask = TaskCompletionSource<String>()
        val closedDuringTranslate = AtomicBoolean(false)
        val closeCount = AtomicInteger(0)

        val fakeTranslator =
            object : Translator {
                override fun translate(text: String): Task<String> {
                    started.complete(Unit)
                    return translateTask.task
                }

                override fun downloadModelIfNeeded(): Task<Void> = Tasks.forResult(null)

                override fun downloadModelIfNeeded(conditions: DownloadConditions): Task<Void> =
                    Tasks.forResult(null)

                override fun close() {
                    if (!translateTask.task.isComplete) closedDuringTranslate.set(true)
                    closeCount.incrementAndGet()
                }
            }

        val local =
            LocalTranslation(
                clientFactory = { _, _ -> fakeTranslator },
                installedModelsProvider = { setOf("fr") },
            )

        val job = async(Dispatchers.Default) { local.translate("hello", "en", "fr") }
        started.await()

        // Close concurrently while translate() is still suspended on translateTask.
        local.close()
        assertFalse(
            "close() must not close client during in-flight translate",
            closedDuringTranslate.get(),
        )
        assertEquals(0, closeCount.get())

        // Complete translate(); client must now close exactly once in finally.
        translateTask.setResult("bonjour")
        assertEquals("bonjour", job.await())
        assertEquals(1, closeCount.get())

        // Subsequent calls after close() must fail with CancellationException without recreating.
        try {
            local.translate("again", "en", "fr")
            fail("Expected CancellationException after close()")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test
    fun localTranslationProtectsBareDomainLiteralsVerbatim() = runBlocking {
        val seenByMlKit = mutableListOf<String>()
        val fakeTranslator =
            object : Translator {
                override fun translate(text: String): Task<String> {
                    seenByMlKit += text
                    // Simulate ML Kit corrupting raw "pool.ntp.org" -> "pool.nttp.org" if unmasked.
                    val out =
                        text
                            .replace("pool.ntp.org", "pool.nttp.org")
                            .replace("check", "revisa")
                            .replace("tomorrow", "mañana")
                    return Tasks.forResult(out)
                }

                override fun downloadModelIfNeeded(): Task<Void> = Tasks.forResult(null)

                override fun downloadModelIfNeeded(conditions: DownloadConditions): Task<Void> =
                    Tasks.forResult(null)

                override fun close() = Unit
            }

        val local =
            LocalTranslation(
                clientFactory = { _, _ -> fakeTranslator },
                installedModelsProvider = { setOf("es") },
            )
        try {
            val translated = local.translate("check pool.ntp.org tomorrow", "en", "es")
            assertEquals("revisa pool.ntp.org mañana", translated)
            assertEquals(listOf("check VURL0V tomorrow"), seenByMlKit)
        } finally {
            local.close()
        }
    }

    @Test
    fun trimStatesPrunesCancelledPreparingAndTranslatingEntries() {
        val lock = Any()
        val uiState = ConversationTranslationUiState(lock, Dispatchers.Unconfined)
        synchronized(lock) {
            uiState.recordStateLocked(
                "stale-prep",
                MessageTranslationState(MessageTranslationPhase.PREPARING),
            )
            uiState.recordStateLocked(
                "stale-trans",
                MessageTranslationState(MessageTranslationPhase.TRANSLATING),
            )
            uiState.recordStateLocked(
                "active-trans",
                MessageTranslationState(MessageTranslationPhase.TRANSLATING),
            )
            for (i in 0 until 140) {
                uiState.recordStateLocked(
                    "fail-$i",
                    MessageTranslationState(
                        MessageTranslationPhase.FAILED,
                        failure = "IOException",
                    ),
                )
            }
            val removed =
                uiState.trimStatesLocked(
                    activeTasks = setOf("active-trans"),
                    completedKeys = emptySet(),
                    isObserved = { false },
                )
            assertTrue("stale-prep" in removed)
            assertTrue("stale-trans" in removed)
            assertFalse("active-trans" in removed)
            assertNull(uiState.shadowStateLocked("stale-prep"))
            assertNull(uiState.shadowStateLocked("stale-trans"))
            assertEquals(
                MessageTranslationPhase.TRANSLATING,
                uiState.shadowStateLocked("active-trans")?.phase,
            )
            // Unobserved failures capped at 128 -> 12 evicted + 2 stale = 14 removed.
            assertEquals(14, removed.size)
        }
    }

    private fun testManifest(code: String, root: File, createFiles: Boolean): BergamotManifest {
        val modelBytes = "model-bytes-payload".toByteArray(Charsets.UTF_8)
        val vocabBytes = "vocab-bytes-payload".toByteArray(Charsets.UTF_8)
        fun sha(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
        if (createFiles) {
            for (dir in listOf("en_to_xx", "xx_to_en")) {
                val d = File(root, "bergamot/$code/$dir").apply { mkdirs() }
                File(d, "model.bin").writeBytes(modelBytes)
                File(d, "vocab.spm").writeBytes(vocabBytes)
            }
        }
        val files =
            listOf(
                BergamotFileSpec("model", "model.bin", modelBytes.size.toLong(), sha(modelBytes)),
                BergamotFileSpec("vocab", "vocab.spm", vocabBytes.size.toLong(), sha(vocabBytes)),
            )
        val enToXx = BergamotDirectionSpec("en", code, "3.0", "base", files)
        val xxToEn = BergamotDirectionSpec(code, "en", "3.0", "base", files)
        return BergamotManifest(
            schema = BergamotCatalog.MANIFEST_SCHEMA,
            license = "MPL-2.0",
            languages =
                mapOf(
                    code to
                        BergamotLanguageSpec(
                            vipiCode = code,
                            mozillaCode = code,
                            nameEn = "French",
                            packName = "bergamot_$code",
                            compressedBytes = 100L,
                            decompressedBytes = 200L,
                            enToXx = enToXx,
                            xxToEn = xxToEn,
                        )
                ),
        )
    }
}
