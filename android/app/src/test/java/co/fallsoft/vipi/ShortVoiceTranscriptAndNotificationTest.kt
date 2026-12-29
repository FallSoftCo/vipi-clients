package co.fallsoft.vipi

import android.os.ParcelFileDescriptor
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.formatAttachmentNotificationPreview
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MAX_TRANSCRIPT_PREVIEW_CHARS
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS
import co.fallsoft.vipi.media.ShortVoiceTranscriptHelper
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceTranscriptCapability
import co.fallsoft.vipi.media.VoiceTranscriptEngineProbe
import co.fallsoft.vipi.media.VoiceTranscriptLocaleMatch
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import co.fallsoft.vipi.media.VoiceTranscriptUnavailableReason
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortVoiceTranscriptAndNotificationTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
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

        private fun checkTx() = check(inTx) { "Requires transaction" }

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

    private fun sampleVoiceManifest(
        transcriptPreview: String? = null,
        transcriptLang: String? = null,
        durationMillis: Long? = 4_200L,
    ): AttachmentManifest =
        AttachmentManifest(
            id = UUID.randomUUID(),
            kind = AttachmentKind.VOICE,
            key = ByteArray(32) { 7 },
            original =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 2_048L,
                    ciphertextBytes = 2_076L,
                    ciphertextSHA256 = "a".repeat(64),
                ),
            thumbnail = null,
            filename = "voice.m4a",
            contentType = "audio/mp4",
            durationMillis = durationMillis,
            transcriptPreview = transcriptPreview,
            transcriptLang = transcriptLang,
        )

    private fun sampleMetadata(
        text: String,
        languageCode: String = "es",
        durationMs: Long = 4_200L,
    ) =
        VoiceTranscriptMetadata(
            engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
            languageCode = languageCode,
            localeIdentifier = "$languageCode-ES",
            audioDurationMs = durationMs,
            segments = listOf(VoiceTranscriptSegment(0, text.ifBlank { "x" }, 0L, durationMs)),
            fullText = text,
            generatedAtEpochMs = 1_765_500_000_000L,
        )

    @Test
    fun attachmentManifestOmitsNullTranscriptKeysAndRoundTripsSanitizedValues() {
        val legacy = sampleVoiceManifest(transcriptPreview = null, transcriptLang = null)
        val legacyJson = legacy.json()
        assertFalse(legacyJson.has("transcript_preview"))
        assertFalse(legacyJson.has("transcript_lang"))
        assertEquals(legacy, AttachmentManifest.parse(JSONObject(legacyJson.toString())))

        val withTranscript =
            sampleVoiceManifest(transcriptPreview = "On my way home", transcriptLang = "en")
        val encoded = withTranscript.json()
        assertEquals("On my way home", encoded.getString("transcript_preview"))
        assertEquals("en", encoded.getString("transcript_lang"))
        assertEquals(withTranscript, AttachmentManifest.parse(JSONObject(encoded.toString())))

        // Sanitize dirty incoming JSON without throwing validation errors
        val dirtyJson =
            legacy
                .json()
                .put("transcript_preview", "  \u202EHola\n\tamigos\u2066  ")
                .put("transcript_lang", "ES-MX")
        val parsedDirty = AttachmentManifest.parse(dirtyJson)
        assertEquals("Hola amigos", parsedDirty.transcriptPreview)
        assertEquals("es-mx", parsedDirty.transcriptLang)

        // Blank/BiDi-only and non-string incoming values drop cleanly to null
        val blankJson =
            legacy.json().put("transcript_preview", " \u200E\u202E\n ").put("transcript_lang", 123)
        val parsedBlank = AttachmentManifest.parse(blankJson)
        assertNull(parsedBlank.transcriptPreview)
        assertNull(parsedBlank.transcriptLang)

        // Overlong incoming preview caps cleanly at 220 code points
        val overlongJson =
            legacy.json().put("transcript_preview", "é".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS + 25))
        val parsedOverlong = AttachmentManifest.parse(overlongJson)
        val truncatedPreview = parsedOverlong.transcriptPreview
        assertNotNull(truncatedPreview)
        assertEquals(
            MAX_TRANSCRIPT_PREVIEW_CHARS,
            truncatedPreview?.codePointCount(0, truncatedPreview.length),
        )
        assertTrue(truncatedPreview?.endsWith("…") == true)

        // Outgoing validate() rejects blank or >220 code point preview
        assertThrowsIllegalArg {
            sampleVoiceManifest(transcriptPreview = "   ").validate()
        }
        assertThrowsIllegalArg {
            sampleVoiceManifest(transcriptPreview = "a".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS + 1))
                .validate()
        }
    }

    @Test
    fun shortClipHelperSkipsOver30sTimesOutFailOpenAndRethrowsCancellation() = runBlocking {
        val tempFile =
            File.createTempFile("short-voice-test-", ".m4a").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
                deleteOnExit()
            }
        try {
            var probeCalls = 0
            var transcribeCalls = 0
            val happyEngine =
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
                        return sampleMetadata(
                            text = "  \u202E¿Nos vemos\na las cinco? ",
                            languageCode = languageCode,
                            durationMs = audioDurationMs,
                        )
                    }
                }

            val dummyOpen: suspend () -> ParcelFileDescriptor = {
                error("should not open real fd in fake engine")
            }

            // Duration <= 0 and > 30s must short-circuit without probing
            assertNull(
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = 0L,
                    candidateLanguageCodes = listOf("es"),
                    engine = happyEngine,
                    openAudioOverride = dummyOpen,
                )
            )
            assertNull(
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS + 1L,
                    candidateLanguageCodes = listOf("es"),
                    engine = happyEngine,
                    openAudioOverride = dummyOpen,
                )
            )
            assertEquals(0, probeCalls)
            assertEquals(0, transcribeCalls)

            // Inclusive 30s boundary succeeds with sanitized text & canonical lang
            val ok =
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS,
                    candidateLanguageCodes = listOf("es-ES", "en"),
                    engine = happyEngine,
                    openAudioOverride = dummyOpen,
                )
            assertEquals("¿Nos vemos a las cinco?" to "es", ok)
            assertEquals(1, probeCalls)
            assertEquals(1, transcribeCalls)

            // Timeout past budget fails open with null
            val slowEngine =
                object : VoiceNoteTranscriptEngine by happyEngine {
                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        delay(2_500L)
                        return sampleMetadata("Too late")
                    }

                    override suspend fun transcribeResolved(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        localeIdentifier: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata =
                        transcribe(openAudio, languageCode, audioDurationMs)
                }
            assertNull(
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = 4_000L,
                    candidateLanguageCodes = listOf("es"),
                    engine = slowEngine,
                    budgetMs = 60L,
                    openAudioOverride = dummyOpen,
                )
            )

            // Unavailable offline pack fails open with null
            val missingPackEngine =
                object : VoiceNoteTranscriptEngine by happyEngine {
                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ) =
                        VoiceTranscriptEngineProbe(
                            VoiceTranscriptCapability.Unavailable(
                                VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
                            )
                        )
                }
            assertNull(
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = 4_000L,
                    candidateLanguageCodes = listOf("es"),
                    engine = missingPackEngine,
                    openAudioOverride = dummyOpen,
                )
            )

            // Unexpected engine error fails open with null
            val throwingEngine =
                object : VoiceNoteTranscriptEngine by happyEngine {
                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata = throw IllegalStateException("codec error")

                    override suspend fun transcribeResolved(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        localeIdentifier: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata =
                        transcribe(openAudio, languageCode, audioDurationMs)
                }
            assertNull(
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = 4_000L,
                    candidateLanguageCodes = listOf("es"),
                    engine = throwingEngine,
                    openAudioOverride = dummyOpen,
                )
            )

            // Outer CancellationException must propagate instead of being swallowed
            val entered = CompletableDeferred<Unit>()
            val cancellingEngine =
                object : VoiceNoteTranscriptEngine by happyEngine {
                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        entered.complete(Unit)
                        delay(5_000L)
                        return sampleMetadata("Never")
                    }

                    override suspend fun transcribeResolved(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        localeIdentifier: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata =
                        transcribe(openAudio, languageCode, audioDurationMs)
                }
            var caughtCancel = false
            val job = launch {
                try {
                    ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                        audioFile = tempFile,
                        durationMs = 4_000L,
                        candidateLanguageCodes = listOf("es"),
                        engine = cancellingEngine,
                        budgetMs = 5_000L,
                        openAudioOverride = dummyOpen,
                    )
                } catch (_: CancellationException) {
                    caughtCancel = true
                }
            }
            entered.await()
            job.cancel()
            job.join()
            assertTrue("Expected CancellationException to propagate", caughtCancel)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun notificationDeliveryUsesVoiceTranscriptPreviewAndPreservesPrivacyGuards() {
        val account = UUID.randomUUID()
        val trustedPeer = UUID.randomUUID()
        val requestPeer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)

        fun seedVoiceDm(
            peer: UUID,
            accepted: Boolean,
            text: String = "",
            transcriptPreview: String?,
            transcriptLang: String? = "en",
        ) {
            val msgId = UUID.randomUUID()
            val envelope =
                ChatEnvelope(msgId, peer, account, 1_765_670_400_000L, 3, ByteArray(48) { 9 })
            val stored =
                StoredChat(
                    envelope,
                    text,
                    "delivered",
                    seen = false,
                    attachments =
                        listOf(
                            sampleVoiceManifest(
                                transcriptPreview = transcriptPreview,
                                transcriptLang = transcriptLang,
                            )
                        ),
                )
            vault.transaction {
                if (accepted) MessageRequests.markAcceptedInTransaction(vault, peer)
                vault.put("local", "notification-previews", "consent-v1".toByteArray())
                vault.put("incoming", msgId.toString(), stored.encode())
                val summary =
                    JSONObject()
                        .put("peer", peer.toString())
                        .put("latest", "$peer/0000001765670400000/$msgId")
                        .put("unread", 1)
                        .put("notificationDeliveryTracked", true)
                        .put("notificationMessage", msgId.toString())
                        .put("notificationConsent", "consent-v1")
                vault.put("thread", peer.toString(), summary.toString().toByteArray())
            }
        }

        val labeler: (AttachmentKind) -> String = { kind ->
            if (kind == AttachmentKind.VOICE) "Voice message" else kind.name
        }

        // Trusted peer + unlocked + previews allowed + blank text -> formatted transcript snippet
        seedVoiceDm(
            peer = trustedPeer,
            accepted = true,
            text = "  ",
            transcriptPreview = "See you at \u202Ethe cafe\nin 10 min",
        )
        val previewDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = trustedPeer,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertNotNull(previewDelivery)
        assertEquals("🎤 \"See you at the cafe in 10 min\"", previewDelivery?.preview)
        assertNull(previewDelivery?.originalForImmersion)

        // Placeholder titles ("Voice message" and "Voice walkie") MUST route into the voice
        // transcript preview and keep originalForImmersion == null.
        for (placeholder in listOf("Voice message", "Voice walkie")) {
            seedVoiceDm(
                peer = trustedPeer,
                accepted = true,
                text = placeholder,
                transcriptPreview = "On my way now",
            )
            val placeholderDelivery = vault.transaction {
                MessageRequests.buildNotificationDeliveryInTransaction(
                    vault = vault,
                    peer = trustedPeer,
                    notificationPreviews = true,
                    protectedStorageAvailable = true,
                    sanitizePreview = { it.trim() },
                    attachmentLabel = labeler,
                )
            }
            assertNotNull(placeholderDelivery)
            assertEquals("🎤 \"On my way now\"", placeholderDelivery?.preview)
            assertNull(
                "Expected null originalForImmersion for '$placeholder'",
                placeholderDelivery?.originalForImmersion,
            )

            // Same shared group/DM resolver check
            val (groupPreview, groupOriginal) =
                co.fallsoft.vipi.chat.resolveNotificationPreview(
                    text = placeholder,
                    attachments = listOf(sampleVoiceManifest(transcriptPreview = "On my way now")),
                    attachmentLabel = labeler,
                    sanitizePreview = { it.trim() },
                )
            assertEquals("🎤 \"On my way now\"", groupPreview)
            assertNull(groupOriginal)
        }

        // Missing or blank transcript -> falls back to "Voice message"
        seedVoiceDm(peer = trustedPeer, accepted = true, transcriptPreview = null)
        val fallbackDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = trustedPeer,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Voice message", fallbackDelivery?.preview)

        // Non-blank caption text wins over voice transcript preview
        seedVoiceDm(
            peer = trustedPeer,
            accepted = true,
            text = "Quick update",
            transcriptPreview = "Ignored voice snippet",
        )
        val captionDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = trustedPeer,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Quick update", captionDelivery?.preview)
        assertEquals("Quick update", captionDelivery?.originalForImmersion)

        // Hidden previews -> null (never exposes transcript)
        seedVoiceDm(peer = trustedPeer, accepted = true, transcriptPreview = "Secret voice note")
        val hiddenDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = trustedPeer,
                notificationPreviews = false,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertNull(hiddenDelivery?.preview)

        // Locked device / unavailable protected storage -> null
        val lockedDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = trustedPeer,
                notificationPreviews = true,
                protectedStorageAvailable = false,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertNull(lockedDelivery?.preview)

        // Unaccepted Message Request -> NEVER leaks transcript preview
        seedVoiceDm(peer = requestPeer, accepted = false, transcriptPreview = "Stranger audio")
        val requestDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = requestPeer,
                notificationPreviews = true,
                protectedStorageAvailable = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertTrue(requestDelivery?.isMessageRequest == true)
        assertNull(requestDelivery?.preview)

        // Shared group/DM formatter check
        assertEquals(
            "🎤 \"Heads up\"",
            formatAttachmentNotificationPreview(
                attachment = sampleVoiceManifest(transcriptPreview = "Heads up"),
                attachmentLabel = labeler,
                sanitizePreview = { it.trim() },
            ),
        )
        assertEquals(
            "Voice message",
            formatAttachmentNotificationPreview(
                attachment = sampleVoiceManifest(transcriptPreview = " \u200E\n "),
                attachmentLabel = labeler,
                sanitizePreview = { it.trim() },
            ),
        )
    }

    @Test
    fun shortClipHelperCallsTranscribeResolvedWithMatchedLocaleWithoutReprobing() = runBlocking {
        val tempFile =
            File.createTempFile("short-voice-resolved-", ".m4a").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4))
                deleteOnExit()
            }
        try {
            var probeCalls = 0
            var resolvedCalls = 0
            var legacyTranscribeCalls = 0
            var capturedLocaleId: String? = null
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
                                    localeIdentifier = "en-US",
                                    maxAudioDurationMs = 180_000L,
                                ),
                            installedMatches = listOf(VoiceTranscriptLocaleMatch("es", "es-MX")),
                        )
                    }

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        legacyTranscribeCalls++
                        error("Should call transcribeResolved instead of transcribe")
                    }

                    override suspend fun transcribeResolved(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        localeIdentifier: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        resolvedCalls++
                        capturedLocaleId = localeIdentifier
                        return sampleMetadata(
                            text = "Hola desde Mexico",
                            languageCode = languageCode,
                            durationMs = audioDurationMs,
                        )
                    }
                }
            val result =
                ShortVoiceTranscriptHelper.transcribeShortClipWithEngine(
                    audioFile = tempFile,
                    durationMs = 4_000L,
                    candidateLanguageCodes = listOf("es", "en"),
                    engine = engine,
                    openAudioOverride = { error("unused in fake") },
                )
            assertEquals("Hola desde Mexico" to "es", result)
            assertEquals(1, probeCalls)
            assertEquals(1, resolvedCalls)
            assertEquals(0, legacyTranscribeCalls)
            assertEquals("es-MX", capturedLocaleId)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun instantVoicePreviewRemainsVisibleWhileCollapsedAndDedupesWhenExpanded() {
        val ready = co.fallsoft.vipi.media.VoiceTranscriptUiState.Ready(sampleMetadata("Full text"))
        val transcribing = co.fallsoft.vipi.media.VoiceTranscriptUiState.Transcribing
        val idle = co.fallsoft.vipi.media.VoiceTranscriptUiState.Idle

        assertTrue(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = "Quick preview",
                expanded = false,
                uiState = ready,
            )
        )
        assertTrue(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = "Quick preview",
                expanded = false,
                uiState = transcribing,
            )
        )
        assertFalse(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = "Quick preview",
                expanded = true,
                uiState = ready,
            )
        )
        assertFalse(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = "Quick preview",
                expanded = true,
                uiState = transcribing,
            )
        )
        assertTrue(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = "Quick preview",
                expanded = true,
                uiState = idle,
            )
        )
        assertFalse(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = false,
                sanitizedPreview = "Quick preview",
                expanded = false,
                uiState = idle,
            )
        )
        assertFalse(
            co.fallsoft.vipi.chat.shouldShowInstantVoicePreview(
                hasTrustedPeer = true,
                sanitizedPreview = null,
                expanded = false,
                uiState = idle,
            )
        )
    }

    private fun assertThrowsIllegalArg(block: () -> Unit) {
        var threw = false
        try {
            block()
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected IllegalArgumentException", threw)
    }
}
