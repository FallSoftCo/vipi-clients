package co.fallsoft.vipi

import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import android.speech.SpeechRecognizer
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.VoiceTranscriptImmersion
import co.fallsoft.vipi.immersion.VoiceTranscriptTranslationStatus
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.ParsedRecognitionChunk
import co.fallsoft.vipi.media.SharedPreferencesVoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.media.VoiceNoteTranscriptController
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceRecognitionAction
import co.fallsoft.vipi.media.VoiceRecognitionSessionAccumulator
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceTranscriptCapability
import co.fallsoft.vipi.media.VoiceTranscriptCatalog
import co.fallsoft.vipi.media.VoiceTranscriptEngineProbe
import co.fallsoft.vipi.media.VoiceTranscriptLocaleMatch
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import co.fallsoft.vipi.media.VoiceTranscriptUiState
import co.fallsoft.vipi.media.VoiceTranscriptUnavailableReason
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceNoteTranscriptTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested message transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Message records require an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            require(limit in 1..100)
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private class InMemoryOptInStore(initial: Boolean = false) : VoiceCaptionOptInStore {
        private val state = MutableStateFlow(initial)
        override val enabled: StateFlow<Boolean> = state.asStateFlow()

        override fun setEnabled(enabled: Boolean) {
            state.value = enabled
        }
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (data[key] as? MutableSet<String>) ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = linkedMapOf<String, Any?>()
                private val removals = linkedSetOf<String>()
                private var clearAll = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) pending[key] = values
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) pending[key] = value
                }

                override fun remove(key: String?) = apply {
                    if (key != null) removals += key
                }

                override fun clear() = apply { clearAll = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clearAll) data.clear()
                    removals.forEach { data.remove(it) }
                    data.putAll(pending)
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    private fun fakeVoiceAttachment(): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = AttachmentKind.VOICE,
            key = ByteArray(32) { 7 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 32_172L,
                    ciphertextBytes = 32_200L,
                    ciphertextSHA256 = "d".repeat(64),
                ),
            thumbnail = null,
            filename = "Voice message.m4a",
            contentType = "audio/mp4",
            durationMillis = 4_450L,
        )

    private fun sampleTranscript(
        languageCode: String = "es",
        localeIdentifier: String = "es-ES",
        text: String = "Hola buenos días",
    ): VoiceTranscriptMetadata =
        VoiceTranscriptMetadata(
            engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
            languageCode = languageCode,
            localeIdentifier = localeIdentifier,
            audioDurationMs = 4_450L,
            segments =
                text.split(" ").mapIndexed { idx, token ->
                    VoiceTranscriptSegment(idx, token, idx * 450L, 400L)
                },
            fullText = text,
            generatedAtEpochMs = 1_765_500_000_000L,
        )

    @Test
    fun cacheRoundTripsAndFailsClosedOnCorruptJson() {
        val vault = InMemoryVaultStore()
        val id = UUID.randomUUID().toString()
        val expected = sampleTranscript()
        assertNull(VoiceTranscriptCache.read(vault, id))
        VoiceTranscriptCache.write(vault, id, expected)
        assertEquals(expected, VoiceTranscriptCache.read(vault, id))

        vault.transaction {
            vault.put(VoiceTranscriptCache.VAULT_KIND, id, "not-valid-json{".toByteArray())
        }
        assertNull(VoiceTranscriptCache.read(vault, id))
    }

    @Test
    fun conversationDeletionAtomicallyPurgesVoiceTranscriptsAndPreservesOtherPeers() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val otherPeer = UUID.randomUUID()
        val incomingVoice = fakeVoiceAttachment()
        val outgoingVoice = fakeVoiceAttachment()
        val draftVoice = fakeVoiceAttachment()
        val previewVoice = fakeVoiceAttachment()
        val otherPeerVoice = fakeVoiceAttachment()

        vault.transaction {
            val incomingId = UUID.randomUUID()
            val outgoingId = UUID.randomUUID()
            val draftId = UUID.randomUUID()
            val otherId = UUID.randomUUID()
            vault.put(
                "incoming",
                incomingId.toString(),
                StoredChat(
                        ChatEnvelope(incomingId, peer, vault.account, 1000L, 1, byteArrayOf(1)),
                        "Voice message",
                        "delivered",
                        true,
                        listOf(incomingVoice),
                    )
                    .encode(),
            )
            vault.put(
                "outgoing",
                outgoingId.toString(),
                StoredChat(
                        ChatEnvelope(outgoingId, vault.account, peer, 2000L, 1, byteArrayOf(1)),
                        "Voice message",
                        "delivered",
                        true,
                        listOf(outgoingVoice),
                    )
                    .encode(),
            )
            vault.put(
                "draft",
                draftId.toString(),
                DraftChat(draftId, peer, "Voice message", 3000L, attachments = listOf(draftVoice))
                    .encode(),
            )
            vault.put(
                VoiceDrafts.RECORD,
                peer.toString(),
                previewVoice.json().toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "incoming",
                otherId.toString(),
                StoredChat(
                        ChatEnvelope(otherId, otherPeer, vault.account, 4000L, 1, byteArrayOf(1)),
                        "Voice message",
                        "delivered",
                        true,
                        listOf(otherPeerVoice),
                    )
                    .encode(),
            )

            VoiceTranscriptCache.writeInTransaction(
                vault,
                incomingVoice.id.toString(),
                sampleTranscript(),
            )
            VoiceTranscriptCache.writeInTransaction(
                vault,
                outgoingVoice.id.toString(),
                sampleTranscript(),
            )
            VoiceTranscriptCache.writeInTransaction(
                vault,
                draftVoice.id.toString(),
                sampleTranscript(),
            )
            VoiceTranscriptCache.writeInTransaction(
                vault,
                previewVoice.id.toString(),
                sampleTranscript(),
            )
            VoiceTranscriptCache.writeInTransaction(
                vault,
                otherPeerVoice.id.toString(),
                sampleTranscript(),
            )
        }

        MessageRequests.deleteConversation(vault, peer, removeContact = true)

        assertNull(VoiceTranscriptCache.read(vault, incomingVoice.id.toString()))
        assertNull(VoiceTranscriptCache.read(vault, outgoingVoice.id.toString()))
        assertNull(VoiceTranscriptCache.read(vault, draftVoice.id.toString()))
        assertNull(VoiceTranscriptCache.read(vault, previewVoice.id.toString()))
        assertEquals(
            sampleTranscript(),
            VoiceTranscriptCache.read(vault, otherPeerVoice.id.toString()),
        )
    }

    @Test
    fun singleMessageRemoveAndPurgeAllPreventInFlightResurrection() {
        val vault = InMemoryVaultStore()
        val idA = UUID.randomUUID().toString()
        val idB = UUID.randomUUID().toString()
        VoiceTranscriptCache.write(vault, idA, sampleTranscript())
        VoiceTranscriptCache.write(vault, idB, sampleTranscript())

        val tokenBeforeSingleRemove = VoiceTranscriptCache.currentDeletionToken()
        VoiceTranscriptCache.remove(vault, idA)
        assertNull(VoiceTranscriptCache.read(vault, idA))
        assertFalse(
            VoiceTranscriptCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = idA,
                metadata = sampleTranscript(),
                startedAtToken = tokenBeforeSingleRemove,
            )
        )
        assertNull(VoiceTranscriptCache.read(vault, idA))
        assertNotNull(VoiceTranscriptCache.read(vault, idB))

        val tokenBeforeGlobalPurge = VoiceTranscriptCache.currentDeletionToken()
        VoiceTranscriptCache.purgeAll(vault)
        assertNull(VoiceTranscriptCache.read(vault, idB))
        assertFalse(
            VoiceTranscriptCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = idB,
                metadata = sampleTranscript(),
                startedAtToken = tokenBeforeGlobalPurge,
            )
        )
        assertNull(VoiceTranscriptCache.read(vault, idB))
    }

    @Test
    fun inFlightTranscriptionCannotResurrectDeletedConversationTranscript() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val voice = fakeVoiceAttachment()
        vault.transaction {
            val id = UUID.randomUUID()
            vault.put(
                "incoming",
                id.toString(),
                StoredChat(
                        ChatEnvelope(id, peer, vault.account, 1000L, 1, byteArrayOf(1)),
                        "Voice message",
                        "delivered",
                        true,
                        listOf(voice),
                    )
                    .encode(),
            )
        }
        val startedToken = VoiceTranscriptCache.currentDeletionToken()
        MessageRequests.deleteConversation(vault, peer, removeContact = true)

        val saved =
            VoiceTranscriptCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = voice.id.toString(),
                metadata = sampleTranscript(),
                startedAtToken = startedToken,
            )
        assertFalse(saved)
        assertNull(VoiceTranscriptCache.read(vault, voice.id.toString()))
    }

    @Test
    fun optInDefaultsOffAndBlocksAudioAndSttUntilExplicitConsent() = runBlocking {
        val vault = InMemoryVaultStore()
        val optInStore = InMemoryOptInStore(initial = false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var probeCalls = 0
            var transcribeCalls = 0
            var audioOpenCalls = 0
            val done = CompletableDeferred<Unit>()
            val engine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = true

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe {
                        probeCalls++
                        return VoiceTranscriptEngineProbe(
                            capability =
                                VoiceTranscriptCapability.AvailableOffline(
                                    engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                                    localeIdentifier = "es-ES",
                                    maxAudioDurationMs = 180_000L,
                                ),
                            installedMatches = listOf(VoiceTranscriptLocaleMatch("es", "es-ES")),
                        )
                    }

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        transcribeCalls++
                        done.complete(Unit)
                        return sampleTranscript(languageCode = languageCode)
                    }
                }
            val openAudio: suspend () -> ParcelFileDescriptor = {
                audioOpenCalls++
                error("Audio must not open when mock transcriber does not read FD")
            }

            val firstId = UUID.randomUUID().toString()
            val controller =
                VoiceNoteTranscriptController(
                    attachmentId = firstId,
                    candidateLanguages = listOf("es", "en"),
                    durationMs = 4_450L,
                    vault = vault,
                    engine = engine,
                    optInStore = optInStore,
                    scope = scope,
                )

            assertTrue(controller.canShowTrigger)
            assertFalse(controller.isOptInEnabled)

            // First tap MUST prompt opt-in warning instead of probing or transcribing.
            controller.onCaptionTriggerClick(openAudio)
            assertTrue(controller.optInPromptVisible)
            assertFalse(controller.expanded)
            assertEquals(0, probeCalls)
            assertEquals(0, transcribeCalls)
            assertEquals(0, audioOpenCalls)

            // Dismissing keeps opt-in OFF and does nothing.
            controller.dismissOptInPrompt()
            assertFalse(controller.optInPromptVisible)
            assertFalse(optInStore.isEnabled())
            assertEquals(0, probeCalls)
            assertEquals(0, transcribeCalls)

            // Re-tap and confirm opt-in -> persists opt-in and immediately transcribes!
            controller.onCaptionTriggerClick(openAudio)
            assertTrue(controller.optInPromptVisible)
            controller.confirmOptInAndTranscribe()
            done.await()
            delay(15)

            assertTrue(optInStore.isEnabled())
            assertFalse(controller.optInPromptVisible)
            assertTrue(controller.expanded)
            assertTrue(controller.uiState is VoiceTranscriptUiState.Ready)
            assertEquals(1, probeCalls)
            assertEquals(1, transcribeCalls)
            assertNotNull(VoiceTranscriptCache.read(vault, firstId))

            // Second voice note proceeds in 1 tap with zero warning dialog!
            val secondId = UUID.randomUUID().toString()
            val secondController =
                VoiceNoteTranscriptController(
                    attachmentId = secondId,
                    candidateLanguages = listOf("es", "en"),
                    durationMs = 4_450L,
                    vault = vault,
                    engine = engine,
                    optInStore = optInStore,
                    scope = scope,
                )
            secondController.onCaptionTriggerClick(openAudio)
            delay(15)
            assertFalse(secondController.optInPromptVisible)
            assertTrue(secondController.expanded)
            assertTrue(secondController.uiState is VoiceTranscriptUiState.Ready)
            assertEquals(2, transcribeCalls)

            // Toggling opt-in OFF in Settings collapses active captions and re-arms opt-in gate!
            optInStore.setEnabled(false)
            controller.onOptInChanged(false)
            assertFalse(controller.expanded)
            assertEquals(VoiceTranscriptUiState.Idle, controller.uiState)
            controller.onCaptionTriggerClick(openAudio)
            assertTrue(controller.optInPromptVisible)
            assertFalse(controller.expanded)
            assertEquals(2, transcribeCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun sharedPreferencesOptInStoreDefaultsFalseAndPersistsToggles() {
        val prefs = InMemorySharedPreferences()
        val store1 = SharedPreferencesVoiceCaptionOptInStore(prefs)
        assertFalse(store1.isEnabled())
        assertFalse(store1.enabled.value)

        store1.setEnabled(true)
        assertTrue(store1.isEnabled())
        assertTrue(store1.enabled.value)

        val store2 = SharedPreferencesVoiceCaptionOptInStore(prefs)
        assertTrue(store2.isEnabled())

        store2.setEnabled(false)
        val store3 = SharedPreferencesVoiceCaptionOptInStore(prefs)
        assertFalse(store3.isEnabled())
    }

    @Test
    fun apiBelow33OrDisabledServiceHidesTriggerAndNeverTouchesAudio() = runBlocking {
        val vault = InMemoryVaultStore()
        val optInStore = InMemoryOptInStore(initial = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var probeCalls = 0
            var transcribeCalls = 0
            val unsupportedEngine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = false

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe {
                        probeCalls++
                        return VoiceTranscriptEngineProbe(
                            VoiceTranscriptCapability.Unavailable(
                                VoiceTranscriptUnavailableReason.OS_UNSUPPORTED
                            )
                        )
                    }

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        transcribeCalls++
                        return sampleTranscript()
                    }
                }
            val controller =
                VoiceNoteTranscriptController(
                    attachmentId = UUID.randomUUID().toString(),
                    candidateLanguages = listOf("es", "en"),
                    durationMs = 5_000L,
                    vault = vault,
                    engine = unsupportedEngine,
                    optInStore = optInStore,
                    scope = scope,
                )

            assertFalse(controller.canShowTrigger)
            controller.hydrateCachedIfAllowed()
            assertEquals(VoiceTranscriptUiState.Unavailable, controller.uiState)
            controller.onCaptionTriggerClick { error("Must never open audio on API 29-32") }
            assertFalse(controller.expanded)
            assertFalse(controller.optInPromptVisible)
            assertEquals(0, probeCalls)
            assertEquals(0, transcribeCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun androidOnDeviceFileIntentRejectsApiBelow33AndPopulatesApi33And34Extras() {
        // Direct Kotlin invocation of buildOnDeviceFileRecognitionIntent on API 32 MUST throw
        // IllegalArgumentException immediately (zero reflection).
        val api32Failure = runCatching {
            AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionIntent(
                localeIdentifier = "es-ES",
                audioSource = null,
                apiLevel = 32,
            )
        }
            .exceptionOrNull()
        assertTrue(
            "Expected IllegalArgumentException for API 32, got $api32Failure",
            api32Failure is IllegalArgumentException,
        )

        // Direct invocation of buildOnDeviceFileRecognitionSpec for API 32 also rejects cleanly.
        assertTrue(
            runCatching {
                AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionSpec(
                    localeIdentifier = "es-ES",
                    apiLevel = 32,
                )
            }
                .exceptionOrNull() is IllegalArgumentException
        )

        // API 33 populates offline 16kHz mono PCM16 audio-source extras without API 34+ word
        // timing/confidence keys.
        val spec33 =
            AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionSpec(
                localeIdentifier = "es-ES",
                apiLevel = 33,
            )
        assertEquals("android.speech.action.RECOGNIZE_SPEECH", spec33.action)
        assertEquals("free_form", spec33.stringExtras["android.speech.extra.LANGUAGE_MODEL"])
        assertEquals("es-ES", spec33.stringExtras["android.speech.extra.LANGUAGE"])
        assertEquals(
            "android.speech.extra.AUDIO_SOURCE",
            spec33.stringExtras["android.speech.extra.SEGMENTED_SESSION"],
        )
        assertEquals(true, spec33.booleanExtras["android.speech.extra.PREFER_OFFLINE"])
        assertEquals(true, spec33.booleanExtras["android.speech.extra.PARTIAL_RESULTS"])
        assertEquals(2, spec33.intExtras["android.speech.extra.AUDIO_SOURCE_ENCODING"])
        assertEquals(
            AndroidOfflineVoiceTranscriber.PCM_SAMPLE_RATE_HZ,
            spec33.intExtras["android.speech.extra.AUDIO_SOURCE_SAMPLING_RATE"],
        )
        assertEquals(
            AndroidOfflineVoiceTranscriber.PCM_CHANNEL_COUNT,
            spec33.intExtras["android.speech.extra.AUDIO_SOURCE_CHANNEL_COUNT"],
        )
        assertFalse(spec33.booleanExtras.containsKey("android.speech.extra.REQUEST_WORD_TIMING"))
        assertFalse(
            spec33.booleanExtras.containsKey("android.speech.extra.REQUEST_WORD_CONFIDENCE")
        )

        // API 34+ adds word timing and word confidence extras.
        val spec34 =
            AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionSpec(
                localeIdentifier = "ja-JP",
                apiLevel = 34,
            )
        assertEquals("ja-JP", spec34.stringExtras["android.speech.extra.LANGUAGE"])
        assertEquals(true, spec34.booleanExtras["android.speech.extra.REQUEST_WORD_TIMING"])
        assertEquals(true, spec34.booleanExtras["android.speech.extra.REQUEST_WORD_CONFIDENCE"])

        // Null audioSource on API 33+ also fails precondition cleanly.
        val missingAudioFailure = runCatching {
            AndroidOfflineVoiceTranscriber.buildOnDeviceFileRecognitionIntent(
                localeIdentifier = "es-ES",
                audioSource = null,
                apiLevel = 33,
            )
        }
            .exceptionOrNull()
        assertTrue(missingAudioFailure is IllegalArgumentException)

        val gate =
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 32,
                onDeviceServiceAvailable = true,
                isPeerTrusted = true,
                optInEnabled = true,
            )
        assertEquals(co.fallsoft.vipi.media.VoiceCaptionGateDecision.HIDDEN_UNAVAILABLE, gate)
    }

    @Test
    fun supportedLanguageCheckShowsCalmMissingNoteAndSupportsBilingualSwitch() = runBlocking {
        val vault = InMemoryVaultStore()
        val optInStore = InMemoryOptInStore(initial = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var transcribeCalls = 0
            val missingEngine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = true

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe =
                        VoiceTranscriptEngineProbe(
                            capability =
                                VoiceTranscriptCapability.Unavailable(
                                    VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
                                ),
                            installedMatches = emptyList(),
                            supportedMatches = listOf(VoiceTranscriptLocaleMatch("es", "es-ES")),
                        )

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        transcribeCalls++
                        return sampleTranscript(languageCode)
                    }
                }
            val missingController =
                VoiceNoteTranscriptController(
                    attachmentId = UUID.randomUUID().toString(),
                    candidateLanguages = listOf("es", "sw"),
                    durationMs = 4_000L,
                    vault = vault,
                    engine = missingEngine,
                    optInStore = optInStore,
                    scope = scope,
                )
            missingController.onCaptionTriggerClick {
                error("Must never open audio if pack missing")
            }
            delay(15)
            assertTrue(missingController.expanded)
            val missingState =
                missingController.uiState as? VoiceTranscriptUiState.LanguagePackMissing
            assertNotNull(missingState)
            assertEquals(listOf("es", "sw"), missingState!!.missingLanguageCodes)
            assertTrue(missingState.downloadableOnDevice)
            assertEquals(0, transcribeCalls)

            // Bilingual case: both [es, en] installed -> defaults to es, switches cleanly to en.
            val transcribedLangs = mutableListOf<String>()
            val bilingualEngine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = true

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe {
                        val installed = listOf("es-ES", "en-US")
                        val cap =
                            VoiceTranscriptCatalog.evaluateAndroidCandidateLanguages(
                                apiLevel = 34,
                                onDeviceServiceAvailable = true,
                                candidateLanguageCodes = candidateLanguageCodes,
                                installedOnDeviceLocales = installed,
                            )
                        return VoiceTranscriptEngineProbe(
                            capability = cap,
                            installedMatches =
                                VoiceTranscriptCatalog.findMatchingCandidateLocales(
                                    candidateLanguageCodes,
                                    installed,
                                ),
                        )
                    }

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        transcribedLangs += languageCode
                        return if (languageCode == "en") {
                            sampleTranscript("en", "en-US", "Good morning friends")
                        } else {
                            sampleTranscript("es", "es-ES", "Hola buenos días")
                        }
                    }
                }
            val bilingualId = UUID.randomUUID().toString()
            val bilingualController =
                VoiceNoteTranscriptController(
                    attachmentId = bilingualId,
                    candidateLanguages = listOf("es", "en"),
                    durationMs = 4_450L,
                    vault = vault,
                    engine = bilingualEngine,
                    optInStore = optInStore,
                    scope = scope,
                )
            bilingualController.onCaptionTriggerClick { error("Mock engine") }
            delay(15)
            val firstReady = bilingualController.uiState as VoiceTranscriptUiState.Ready
            assertEquals("es", firstReady.metadata.languageCode)
            assertEquals(2, bilingualController.installedCandidateLocales.size)

            bilingualController.switchSpokenLanguage("en") { error("Mock engine") }
            delay(15)
            val switchedReady = bilingualController.uiState as VoiceTranscriptUiState.Ready
            assertEquals("en", switchedReady.metadata.languageCode)
            assertEquals("Good morning friends", switchedReady.metadata.fullText)
            assertEquals(listOf("es", "en"), transcribedLangs)
            assertEquals("en", VoiceTranscriptCache.read(vault, bilingualId)?.languageCode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun untrustedMessageRequestFailsClosedEvenWhenOptInEnabledAndUnlocksAfterAccept() =
        runBlocking {
            val vault = InMemoryVaultStore()
            val peer = UUID.randomUUID()
            val voice = fakeVoiceAttachment()
            val optInStore = InMemoryOptInStore(initial = true)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                // Seed incoming voice message from an UNACCEPTED message request peer.
                vault.transaction {
                    val msgId = UUID.randomUUID()
                    vault.put(
                        "incoming",
                        msgId.toString(),
                        StoredChat(
                                ChatEnvelope(msgId, peer, vault.account, 1_000L, 1, byteArrayOf(1)),
                                "Voice message",
                                "delivered",
                                false,
                                listOf(voice),
                            )
                            .encode(),
                    )
                    val historyKey = "$peer/${"%019d".format(1_000L)}/$msgId"
                    vault.put(
                        "history",
                        historyKey,
                        JSONObject()
                            .put("kind", "incoming")
                            .put("id", msgId.toString())
                            .toString()
                            .toByteArray(Charsets.UTF_8),
                    )
                }
                assertTrue(MessageRequests.isMessageRequest(vault, peer))
                assertFalse(MessageRequests.isTrusted(vault, peer))

                var transcribeCalls = 0
                val engine =
                    object : VoiceNoteTranscriptEngine {
                        override fun isDeviceSupported(): Boolean = true

                        override suspend fun probeCandidateLanguages(
                            candidateLanguageCodes: List<String>
                        ): VoiceTranscriptEngineProbe =
                            VoiceTranscriptEngineProbe(
                                capability =
                                    VoiceTranscriptCapability.AvailableOffline(
                                        engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                                        localeIdentifier = "es-ES",
                                        maxAudioDurationMs = 180_000L,
                                    ),
                                installedMatches =
                                    listOf(VoiceTranscriptLocaleMatch("es", "es-ES")),
                            )

                        override suspend fun transcribe(
                            openAudio: suspend () -> ParcelFileDescriptor,
                            languageCode: String,
                            audioDurationMs: Long,
                        ): VoiceTranscriptMetadata {
                            transcribeCalls++
                            return sampleTranscript()
                        }
                    }
                val controller =
                    VoiceNoteTranscriptController(
                        attachmentId = voice.id.toString(),
                        candidateLanguages = listOf("es", "en"),
                        durationMs = 4_450L,
                        vault = vault,
                        engine = engine,
                        optInStore = optInStore,
                        scope = scope,
                        isPeerTrusted = { MessageRequests.isTrusted(vault, peer) },
                    )

                assertFalse(controller.canShowTrigger)
                controller.hydrateCachedIfAllowed()
                assertEquals(VoiceTranscriptUiState.Unavailable, controller.uiState)
                controller.onCaptionTriggerClick {
                    error("Must never open audio for untrusted peer")
                }
                assertFalse(controller.expanded)
                assertEquals(0, transcribeCalls)
                assertNull(VoiceTranscriptCache.read(vault, voice.id.toString()))

                // Once the user explicitly accepts the Message Request, captions become available!
                MessageRequests.accept(vault, peer)
                assertTrue(MessageRequests.isTrusted(vault, peer))
                assertTrue(controller.canShowTrigger)

                controller.onCaptionTriggerClick { error("Mock engine") }
                delay(15)
                assertTrue(controller.expanded)
                assertTrue(controller.uiState is VoiceTranscriptUiState.Ready)
                assertEquals(1, transcribeCalls)
                assertNotNull(VoiceTranscriptCache.read(vault, voice.id.toString()))
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun immersionTranslationTranslatesOfflineAndNeverDownloadsMissingModels() = runBlocking {
        var translateCalls = 0
        val readyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun isReady(source: String, target: String): Boolean =
                    (source == "es" && target == "en") || (source == "en" && target == "ja")

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String {
                    translateCalls++
                    return when (source to target) {
                        "es" to "en" -> "Hello good morning"
                        "en" to "ja" -> "おはようございます"
                        else -> error("Unexpected pair $source->$target")
                    }
                }

                override fun close() = Unit
            }

        // Foreign practice voice note (es) -> translates to native meaning (en).
        val foreignToNative =
            VoiceTranscriptImmersion.translateOfflineInternal(
                text = "Hola buenos días",
                spokenLanguage = "es",
                practiceLanguage = "es",
                nativeLanguage = "en",
                translator = readyTranslator,
                readingProvider = { _, _ ->
                    FullMessageReading(FullMessageReadingStatus.NOT_NEEDED)
                },
            )
        assertEquals(VoiceTranscriptTranslationStatus.READY, foreignToNative.status)
        assertEquals("en", foreignToNative.targetLanguage)
        assertEquals("Hello good morning", foreignToNative.translatedText)
        assertEquals(1, translateCalls)

        // Native voice note (en) -> translates to practice language (ja) + phonetic reading.
        val nativeToPractice =
            VoiceTranscriptImmersion.translateOfflineInternal(
                text = "Good morning",
                spokenLanguage = "en",
                practiceLanguage = "ja",
                nativeLanguage = "en",
                translator = readyTranslator,
                readingProvider = { _, _ ->
                    FullMessageReading(
                        FullMessageReadingStatus.AVAILABLE,
                        text = "ohayou gozaimasu",
                    )
                },
            )
        assertEquals(VoiceTranscriptTranslationStatus.READY, nativeToPractice.status)
        assertEquals("ja", nativeToPractice.targetLanguage)
        assertEquals("おはようございます", nativeToPractice.translatedText)
        assertEquals("ohayou gozaimasu", nativeToPractice.readingText)
        assertEquals(2, translateCalls)

        // Missing model (fr -> en not ready) -> fail closed, NEVER invoke translate().
        val missingModel =
            VoiceTranscriptImmersion.translateOfflineInternal(
                text = "Bonjour",
                spokenLanguage = "fr",
                practiceLanguage = "fr",
                nativeLanguage = "en",
                translator = readyTranslator,
                readingProvider = { _, _ ->
                    FullMessageReading(FullMessageReadingStatus.NOT_NEEDED)
                },
            )
        assertEquals(VoiceTranscriptTranslationStatus.MODEL_NOT_DOWNLOADED, missingModel.status)
        assertNull(missingModel.translatedText)
        assertEquals(2, translateCalls)
    }

    @Test
    fun sodaSessionDefersEarlyEmptyOnResultsUntilSpeechAndFinalResultArrive() {
        // Case A: leading-silence empty onResults arrives before speech starts, followed by
        // segmented speech + end of segmented session.
        val segmentedAcc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 3_200L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        assertEquals(VoiceRecognitionAction.DeferEmptyResult, segmentedAcc.onResults(null))
        segmentedAcc.onBeginningOfSpeech()
        assertEquals(
            VoiceRecognitionAction.Continue,
            segmentedAcc.onPartialResults(ParsedRecognitionChunk("Testing")),
        )
        assertEquals(
            VoiceRecognitionAction.Continue,
            segmentedAcc.onSegmentResults(ParsedRecognitionChunk("Testing one two")),
        )
        val segDone = segmentedAcc.onEndOfSegmentedSession() as VoiceRecognitionAction.Complete
        assertEquals("Testing one two", segDone.metadata.fullText)
        assertEquals("en", segDone.metadata.languageCode)
        assertEquals("en-US", segDone.metadata.localeIdentifier)

        // Case B: leading-silence empty onResults followed by non-empty onResults.
        val directAcc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_400L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        assertEquals(VoiceRecognitionAction.DeferEmptyResult, directAcc.onResults(null))
        directAcc.onBeginningOfSpeech()
        val directDone =
            directAcc.onResults(ParsedRecognitionChunk("Hello from Pixel"))
                as VoiceRecognitionAction.Complete
        assertEquals("Hello from Pixel", directDone.metadata.fullText)

        // Case C: truly silent audio fails cleanly when the empty-result grace window elapses.
        val silentAcc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_000L,
                segmentedMode = true,
            )
        assertEquals(VoiceRecognitionAction.DeferEmptyResult, silentAcc.onResults(null))
        val silentFailure = silentAcc.onEmptyResultGraceElapsed()
        assertTrue(silentFailure is VoiceRecognitionAction.Fail)
    }

    @Test
    fun sodaSessionAccumulatesMultiSegmentResultsWithMonotonicWordTimings() {
        val acc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 6_000L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        acc.onBeginningOfSpeech()
        acc.onPartialResults(ParsedRecognitionChunk("Good"))
        assertEquals(
            VoiceRecognitionAction.Continue,
            acc.onSegmentResults(
                ParsedRecognitionChunk(
                    text = "Good morning",
                    segments =
                        listOf(
                            VoiceTranscriptSegment(0, "Good", 100L, 200L),
                            VoiceTranscriptSegment(1, "morning", 350L, 300L),
                        ),
                )
            ),
        )
        acc.onPartialResults(ParsedRecognitionChunk("how are"))
        // Segment 2 timestamps reset to 0ms relative to segment start -> must shift monotonically.
        assertEquals(
            VoiceRecognitionAction.Continue,
            acc.onSegmentResults(
                ParsedRecognitionChunk(
                    text = "how are you",
                    segments =
                        listOf(
                            VoiceTranscriptSegment(0, "how", 0L, 150L),
                            VoiceTranscriptSegment(1, "are", 180L, 140L),
                            VoiceTranscriptSegment(2, "you", 360L, 220L),
                        ),
                )
            ),
        )
        // Trailing unfinalized partial spoken right before EOF is preserved too.
        acc.onPartialResults(ParsedRecognitionChunk("today"))
        val done = acc.onEndOfSegmentedSession() as VoiceRecognitionAction.Complete
        assertEquals("Good morning how are you today", done.metadata.fullText)
        assertEquals(6, done.metadata.segments.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), done.metadata.segments.map { it.index })
        for (i in 1 until done.metadata.segments.size) {
            assertTrue(
                "Expected monotonic startMs at index $i",
                done.metadata.segments[i].startMs >= done.metadata.segments[i - 1].startMs,
            )
        }
    }

    @Test
    fun sodaSessionFallsBackToPartialResultsWhenFinalBundleOrEofErrorIsEmpty() {
        // Case 1: SODA delivers partial results, ends speech, and emits empty onResults at EOF.
        val eofEmptyAcc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 3_000L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        eofEmptyAcc.onBeginningOfSpeech()
        eofEmptyAcc.onPartialResults(ParsedRecognitionChunk("Meet me at five"))
        eofEmptyAcc.onEndOfSpeech()
        val eofDone = eofEmptyAcc.onResults(null) as VoiceRecognitionAction.Complete
        assertEquals("Meet me at five", eofDone.metadata.fullText)

        // Case 2: SODA emits partial results and closes segmented session with no segment bundle.
        val segEmptyAcc =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_500L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        segEmptyAcc.onBeginningOfSpeech()
        segEmptyAcc.onPartialResults(ParsedRecognitionChunk("See you soon"))
        val segDone = segEmptyAcc.onEndOfSegmentedSession() as VoiceRecognitionAction.Complete
        assertEquals("See you soon", segDone.metadata.fullText)

        // Case 3: SODA emits ERROR_NO_MATCH at EOF after delivering non-empty partial results.
        val noMatchWithPartial =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_000L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        noMatchWithPartial.onBeginningOfSpeech()
        noMatchWithPartial.onPartialResults(ParsedRecognitionChunk("On my way"))
        val recovered =
            noMatchWithPartial.onError(SpeechRecognizer.ERROR_NO_MATCH)
                as VoiceRecognitionAction.Complete
        assertEquals("On my way", recovered.metadata.fullText)

        // Case 4: ERROR_NO_MATCH with zero captured speech fails cleanly.
        val noMatchEmpty =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_000L,
                segmentedMode = true,
            )
        assertTrue(
            noMatchEmpty.onError(SpeechRecognizer.ERROR_NO_MATCH) is VoiceRecognitionAction.Fail
        )

        // Case 5: Stable + unstable partial text merging avoids prefix/suffix duplication.
        assertEquals(
            "hello world",
            AndroidOfflineVoiceTranscriber.combinePartialText("hello", "world"),
        )
        assertEquals(
            "hello world",
            AndroidOfflineVoiceTranscriber.combinePartialText("hello", "hello world"),
        )
        assertEquals(
            "hello world",
            AndroidOfflineVoiceTranscriber.combinePartialText("hello world", "world"),
        )
        assertEquals("hello", AndroidOfflineVoiceTranscriber.combinePartialText("", "hello"))
    }

    @Test
    fun sodaSessionDeduplicatesFinalOnResultsAndCompletesImmediatelyWithCapturedSpeech() {
        // Vendor SODA emitting the same final phrase in both onSegmentResults and onResults must
        // never duplicate the phrase.
        val singleSegDup =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_800L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        singleSegDup.onBeginningOfSpeech()
        singleSegDup.onSegmentResults(ParsedRecognitionChunk("Meet me at five"))
        val singleDone =
            singleSegDup.onResults(ParsedRecognitionChunk("Meet me at five"))
                as VoiceRecognitionAction.Complete
        assertEquals("Meet me at five", singleDone.metadata.fullText)

        // Multi-segment session echoed in full by onResults also deduplicates cleanly.
        val multiSegDup =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 4_000L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        multiSegDup.onBeginningOfSpeech()
        multiSegDup.onSegmentResults(ParsedRecognitionChunk("Good morning"))
        multiSegDup.onSegmentResults(ParsedRecognitionChunk("everyone"))
        val multiDone =
            multiSegDup.onResults(ParsedRecognitionChunk("Good morning everyone"))
                as VoiceRecognitionAction.Complete
        assertEquals("Good morning everyone", multiDone.metadata.fullText)

        // When speech has ALREADY been captured (even without onEndOfSpeech), an empty onResults
        // must complete immediately without deferring for EMPTY_RESULT_GRACE_MS.
        val immediateFinish =
            VoiceRecognitionSessionAccumulator(
                localeIdentifier = "en-US",
                languageCode = "en",
                audioDurationMs = 2_200L,
                segmentedMode = true,
                clockMs = { 1_765_500_000_000L },
            )
        immediateFinish.onBeginningOfSpeech()
        immediateFinish.onPartialResults(ParsedRecognitionChunk("Quick check"))
        val immediateDone = immediateFinish.onResults(null) as VoiceRecognitionAction.Complete
        assertEquals("Quick check", immediateDone.metadata.fullText)
    }
}
