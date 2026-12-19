package co.fallsoft.vipi

import android.view.View
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.withFrameNanos
import androidx.work.NetworkType
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.CallTrustGateResult
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.commitAndSyncDirectMedia
import co.fallsoft.vipi.chat.finishDirectSendOnComposeScope
import co.fallsoft.vipi.chat.isPushRegistrationExplicitlyFalse
import co.fallsoft.vipi.chat.readCachedGroupProtocolVersion
import co.fallsoft.vipi.chat.shouldMarkDirectConversationRead
import co.fallsoft.vipi.chat.writeCachedGroupProtocolVersion
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.executeGroupsSynchronizePass
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.ImmersionBidiText
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.notifications.shouldRetryWhenSessionNotReady
import co.fallsoft.vipi.speech.NeuralInferenceParams
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.SynthesizedSentenceSpan
import co.fallsoft.vipi.speech.alignSentenceWordMarks
import co.fallsoft.vipi.speech.buildSpeechPairCacheKey
import co.fallsoft.vipi.speech.effectiveNeuralLengthScale
import co.fallsoft.vipi.speech.estimateWordMarks
import co.fallsoft.vipi.speech.hasAbnormalTrailingRepetition
import co.fallsoft.vipi.speech.maxNeuralSentenceFrames
import co.fallsoft.vipi.speech.synthesizeSentenceWithGuard
import co.fallsoft.vipi.transport.BackgroundPushBudget
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic JVM regression suite for RC3-Android Push Zero-Drop Fixes (Part A), TTS /
 * Deep-Prosody / Piper VITS Hardening (Part B), and RC2 Phase 2 Hardware Findings (Part C).
 */
class Rc3AndroidPushAndTtsRegressionTest {

    // ---------------------------------------------------------------------------------------------
    // Part A — Android Zero-Drop Push Notification Fixes
    // ---------------------------------------------------------------------------------------------

    @Test
    fun p0_2_cachedGroupProtocolVersionAndGroupsSynchronizePassPropagateFailures() = runBlocking {
        val account = UUID.randomUUID()
        val vault = TestVaultStore(account)
        assertNull(readCachedGroupProtocolVersion(vault))

        writeCachedGroupProtocolVersion(vault, 2)
        assertEquals(2, readCachedGroupProtocolVersion(vault))

        val groupId = UUID.randomUUID()
        val v2Group =
            GroupSnapshot(
                id = groupId,
                title = "RC3 Group",
                epoch = 1,
                state = "active",
                members =
                    listOf(GroupMember(account, "Me", "me", GroupRole.OWNER, 1, UUID.randomUUID())),
                invitations = emptyList(),
                protocolVersion = 2,
                maxMembers = 250,
            )

        // 1. Refresh failure -> synchronize pass MUST return false (schedules WorkManager retry).
        val refreshFailed =
            executeGroupsSynchronizePass(
                refresh = { false },
                groups = { listOf(v2Group) },
                isClosed = { false },
                retryHeld = {},
                flushControls = {},
                syncV2Broadcasts = {},
                retryQueued = {},
            )
        assertFalse("Refresh failure must propagate completed=false", refreshFailed)

        // 2. V2 broadcast sync failure -> synchronize pass MUST return false even if refresh
        // passed.
        val broadcastFailed =
            executeGroupsSynchronizePass(
                refresh = { true },
                groups = { listOf(v2Group) },
                isClosed = { false },
                retryHeld = {},
                flushControls = {},
                syncV2Broadcasts = { throw IOException("transient Doze reset") },
                retryQueued = {},
            )
        assertFalse("V2 broadcast sync failure must propagate completed=false", broadcastFailed)

        // 3. V2 control flush failure -> synchronize pass MUST return false.
        val controlFailed =
            executeGroupsSynchronizePass(
                refresh = { true },
                groups = { listOf(v2Group) },
                isClosed = { false },
                retryHeld = {},
                flushControls = { throw IOException("control flush timeout") },
                syncV2Broadcasts = {},
                retryQueued = {},
            )
        assertFalse("V2 control flush failure must propagate completed=false", controlFailed)

        // 4. Clean refresh + control flush + broadcast sync -> returns true.
        val clean =
            executeGroupsSynchronizePass(
                refresh = { true },
                groups = { listOf(v2Group) },
                isClosed = { false },
                retryHeld = {},
                flushControls = {},
                syncV2Broadcasts = {},
                retryQueued = {},
            )
        assertTrue(clean)
    }

    @Test
    fun p0_3_and_p1_5_markReadAndUiVisibilityGuardDefeatLockedBackgroundAndStaleActivityFlag() {
        // P0-3: DM markRead requires followingLatest AND foreground AND actively visible unlocked
        // UI.
        assertTrue(
            shouldMarkDirectConversationRead(
                followingLatest = true,
                foreground = true,
                uiActivelyVisible = true,
            )
        )
        assertFalse(
            "Locked or backgrounded screen must never mark DM read",
            shouldMarkDirectConversationRead(
                followingLatest = true,
                foreground = true,
                uiActivelyVisible = false,
            ),
        )
        assertFalse(
            "ON_PAUSE (foreground=false) must never mark DM read",
            shouldMarkDirectConversationRead(
                followingLatest = true,
                foreground = false,
                uiActivelyVisible = true,
            ),
        )
        assertFalse(
            "Scrolled up must never mark DM read",
            shouldMarkDirectConversationRead(
                followingLatest = false,
                foreground = true,
                uiActivelyVisible = true,
            ),
        )

        // P1-5: Stale activityVisible=true MUST NEVER suppress notifications when process is
        // stopped
        // or screen is off/locked.
        assertFalse(
            "Stale activityVisible=true with processStarted=false must return false",
            PushDelivery.evaluateUiActivelyVisible(
                interactive = true,
                keyguardLocked = false,
                activityVisibilityTracked = true,
                activityVisible = true,
                processStarted = false,
            ),
        )
        assertFalse(
            "Locked keyguard must return false even when processStarted and activityVisible",
            PushDelivery.evaluateUiActivelyVisible(
                interactive = true,
                keyguardLocked = true,
                activityVisibilityTracked = true,
                activityVisible = true,
                processStarted = true,
            ),
        )
        assertFalse(
            "Non-interactive screen must return false",
            PushDelivery.evaluateUiActivelyVisible(
                interactive = false,
                keyguardLocked = false,
                activityVisibilityTracked = true,
                activityVisible = true,
                processStarted = true,
            ),
        )
        assertFalse(
            "onDispose resetting activityVisible=false must return false",
            PushDelivery.evaluateUiActivelyVisible(
                interactive = true,
                keyguardLocked = false,
                activityVisibilityTracked = true,
                activityVisible = false,
                processStarted = true,
            ),
        )
        assertTrue(
            PushDelivery.evaluateUiActivelyVisible(
                interactive = true,
                keyguardLocked = false,
                activityVisibilityTracked = true,
                activityVisible = true,
                processStarted = true,
            )
        )
        // Standalone foreground UI tests without bridge still evaluate true when unlocked &
        // started.
        assertTrue(
            PushDelivery.evaluateUiActivelyVisible(
                interactive = true,
                keyguardLocked = false,
                activityVisibilityTracked = false,
                activityVisible = false,
                processStarted = true,
            )
        )

        // Visibility change flow bumps on setActivityVisible so DirectConversationMarkReadEffect
        // wakes.
        val beforeSeq = PushDelivery.activityVisibilityChanges.value
        PushDelivery.setActivityVisible(true)
        assertEquals(beforeSeq + 1L, PushDelivery.activityVisibilityChanges.value)
        PushDelivery.setActivityVisible(false)
        assertEquals(beforeSeq + 2L, PushDelivery.activityVisibilityChanges.value)
        PushDelivery.resetActivityVisibilityForTests()
    }

    @Test
    fun p1_6_pushRegisteredFalseParsingAndThrottledRecovery() {
        assertTrue(isPushRegistrationExplicitlyFalse(JSONObject().put("push_registered", false)))
        assertFalse(isPushRegistrationExplicitlyFalse(JSONObject().put("push_registered", true)))
        assertFalse(
            "Older backend omitting push_registered must be ignored gracefully",
            isPushRegistrationExplicitlyFalse(JSONObject().put("group_protocol_version", 2)),
        )
        assertFalse(
            isPushRegistrationExplicitlyFalse(JSONObject().put("push_registered", JSONObject.NULL))
        )
        assertFalse(isPushRegistrationExplicitlyFalse(JSONObject().put("push_registered", "false")))

        PushDelivery.resetPushRecoveryThrottleForTests()
        var cleared = 0
        var enqueued = 0

        // Notifications denied -> clears stale watermark, does NOT spin registration worker.
        assertFalse(
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 1_000L,
                notificationsAllowed = false,
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        )
        assertEquals(1, cleared)
        assertEquals(0, enqueued)

        // Notifications allowed -> clears & triggers once immediately.
        assertTrue(
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 2_000L,
                notificationsAllowed = true,
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        )
        assertEquals(2, cleared)
        assertEquals(1, enqueued)

        // Repeated call within 60s throttle window clears watermark but does NOT re-enqueue.
        assertFalse(
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 30_000L,
                notificationsAllowed = true,
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        )
        assertEquals(3, cleared)
        assertEquals(1, enqueued)

        // Once 60s window elapses -> triggers cleanly again.
        assertTrue(
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 2_000L + PushDelivery.PUSH_RECOVERY_THROTTLE_MS,
                notificationsAllowed = true,
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        )
        assertEquals(4, cleared)
        assertEquals(2, enqueued)
        PushDelivery.resetPushRecoveryThrottleForTests()
    }

    @Test
    fun p1_7_coldStartRetryBudgetedBackgroundTimeoutAndImmediateFallbackWorkRequest() =
        runBlocking {
            // 1. Direct Boot / KeyStore read failure -> retry; clean unregistered device ->
            // terminal.
            assertTrue(
                shouldRetryWhenSessionNotReady(userUnlocked = false, cachedVaultLoadFailed = false)
            )
            assertTrue(
                shouldRetryWhenSessionNotReady(userUnlocked = true, cachedVaultLoadFailed = true)
            )
            assertFalse(
                shouldRetryWhenSessionNotReady(userUnlocked = true, cachedVaultLoadFailed = false)
            )

            // 2. BackgroundPushBudget stays strictly inside 18s fast-path budget.
            val budget = BackgroundPushBudget.forFastPath(VipiMessagingService.FAST_PATH_TIMEOUT_MS)
            assertTrue(budget.authTimeoutMs in 500L..BackgroundPushBudget.MAX_AUTH_TIMEOUT_MS)
            assertTrue(budget.apiTimeoutMs in 500L..BackgroundPushBudget.MAX_API_TIMEOUT_MS)
            assertTrue(
                budget.authTimeoutMs + budget.apiTimeoutMs <
                    VipiMessagingService.FAST_PATH_TIMEOUT_MS
            )

            // 3. Immediate fallback WorkRequest omits NetworkType.CONNECTED so Doze gating cannot
            // stall it.
            val immediateFallbackReq =
                PushDelivery.buildInboxWorkRequest(
                    registration = false,
                    immediateFallback = true,
                    sdkInt = 35,
                )
            assertEquals(
                NetworkType.NOT_REQUIRED,
                immediateFallbackReq.workSpec.constraints.requiredNetworkType,
            )
            assertTrue(immediateFallbackReq.workSpec.expedited)

            val registrationReq =
                PushDelivery.buildInboxWorkRequest(
                    registration = true,
                    immediateFallback = true,
                    sdkInt = 35,
                )
            assertEquals(
                NetworkType.CONNECTED,
                registrationReq.workSpec.constraints.requiredNetworkType,
            )

            val normalReq =
                PushDelivery.buildInboxWorkRequest(
                    registration = false,
                    immediateFallback = false,
                    sdkInt = 35,
                )
            assertEquals(NetworkType.CONNECTED, normalReq.workSpec.constraints.requiredNetworkType)

            // 4. Stalled loopback server with BackgroundPushBudget fails fast well inside timeout.
            val tempDir = Files.createTempDirectory("rc3-push-budget").toFile()
            val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            val acceptThread = Thread {
                runCatching {
                    val sock = server.accept()
                    Thread.sleep(8_000L)
                    sock.close()
                }
            }
                .apply {
                    isDaemon = true
                    start()
                }
            try {
                val keyProvider =
                    object : PrivateRecordKeyProvider {
                        private val keys = mutableMapOf<String, SecretKey>()

                        override fun getKey(alias: String): SecretKey? = keys[alias]

                        override fun generateKey(alias: String): SecretKey =
                            KeyGenerator.getInstance("AES")
                                .apply { init(256) }
                                .generateKey()
                                .also { keys[alias] = it }
                    }
                val storage =
                    object : PrivateRecordStorage {
                        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                        override fun writeAtomic(
                            baseFile: File,
                            bytes: ByteArray,
                            syncDirectory: () -> Unit,
                        ) {
                            baseFile.parentFile?.mkdirs()
                            baseFile.writeBytes(bytes)
                            syncDirectory()
                        }

                        override fun syncDirectory(directory: File) = Unit
                    }
                val records = PrivateRecords(tempDir, keyProvider, storage)
                val expFuture = (System.currentTimeMillis() / 1000L) + 3600L
                val enc = Base64.getUrlEncoder().withoutPadding()
                val jwt =
                    "${enc.encodeToString("""{"alg":"RS256"}""".toByteArray())}." +
                        "${enc.encodeToString("""{"sub":"u_budget","exp":$expFuture}""".toByteArray())}.sig"
                records.write(
                    "session",
                    IdentityAuthority.VIPI_PRODUCTION.tag(
                        JSONObject()
                            .put("accessToken", jwt)
                            .put("refreshToken", "ref_budget")
                            .put("userID", "u_budget")
                    ),
                )
                val auth =
                    Authentication(
                        appContextOrNull = null,
                        records = records,
                        ioDispatcher = Dispatchers.IO,
                    )
                val client =
                    ServiceClient(
                        authentication = auth,
                        userID = "u_budget",
                        endpoint = "http://127.0.0.1:${server.localPort}",
                    )
                val startedMs = System.currentTimeMillis()
                val threw =
                    try {
                        withContext(
                            BackgroundPushBudget(authTimeoutMs = 500L, apiTimeoutMs = 700L)
                        ) {
                            client.request("GET", "/v1/me")
                        }
                        false
                    } catch (_: IOException) {
                        true
                    }
                val elapsedMs = System.currentTimeMillis() - startedMs
                assertTrue("Stalled push request must fail with IOException", threw)
                assertTrue(
                    "BackgroundPushBudget must bound stalled socket (elapsed=${elapsedMs}ms)",
                    elapsedMs < 3_500L,
                )
            } finally {
                runCatching { server.close() }
                acceptThread.interrupt()
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun p2_captionlessMediaPreviewLabelsAndForwardCompatShouldHandlePushData() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)

        fun seedMediaDm(
            text: String,
            kind: AttachmentKind,
            targetPeer: UUID = peer,
            accepted: Boolean = true,
        ): UUID {
            val msgId = UUID.randomUUID()
            val envelope =
                ChatEnvelope(msgId, targetPeer, account, 1_765_670_400_000L, 3, ByteArray(48) { 9 })
            val part =
                MediaPart(
                    blobId = UUID.randomUUID(),
                    role = "original",
                    plaintextBytes = 4_096,
                    ciphertextBytes = 4_124,
                    ciphertextSHA256 = "0".repeat(64),
                )
            val attachment =
                AttachmentManifest(
                    id = UUID.randomUUID(),
                    kind = kind,
                    key = ByteArray(32) { 3 },
                    original = part,
                    thumbnail = null,
                    filename = "media.bin",
                    contentType = "application/octet-stream",
                )
            val stored =
                StoredChat(
                    envelope,
                    text,
                    "delivered",
                    seen = false,
                    attachments = listOf(attachment),
                )
            vault.transaction {
                if (accepted) {
                    MessageRequests.markAcceptedInTransaction(vault, targetPeer)
                }
                vault.put(
                    "local",
                    "notification-previews",
                    "consent-v1".toByteArray(Charsets.UTF_8),
                )
                vault.put("incoming", msgId.toString(), stored.encode())
                val cursor = "$targetPeer/0000001765670400000/$msgId"
                val summary =
                    JSONObject()
                        .put("peer", targetPeer.toString())
                        .put("latest", cursor)
                        .put("unread", 1)
                        .put("notificationDeliveryTracked", true)
                        .put("notificationMessage", msgId.toString())
                        .put("notificationConsent", "consent-v1")
                vault.put(
                    "thread",
                    targetPeer.toString(),
                    summary.toString().toByteArray(Charsets.UTF_8),
                )
            }
            return msgId
        }

        val labeler: (AttachmentKind) -> String = { kind ->
            when (kind) {
                AttachmentKind.PHOTO -> "Photo"
                AttachmentKind.VOICE -> "Voice message"
                AttachmentKind.VIDEO -> "Video"
                AttachmentKind.FILE -> "File"
            }
        }

        // Captionless Photo -> "Photo", originalForImmersion = null
        seedMediaDm("", AttachmentKind.PHOTO)
        val photoDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                protectedStorageAvailable = true,
                notificationPreviews = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Photo", photoDelivery?.preview)
        assertNull(photoDelivery?.originalForImmersion)

        // Captionless Voice -> "Voice message"
        seedMediaDm("   ", AttachmentKind.VOICE)
        val voiceDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                protectedStorageAvailable = true,
                notificationPreviews = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Voice message", voiceDelivery?.preview)
        assertNull(voiceDelivery?.originalForImmersion)

        // Captionless Video -> "Video"
        seedMediaDm("", AttachmentKind.VIDEO)
        val videoDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                protectedStorageAvailable = true,
                notificationPreviews = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Video", videoDelivery?.preview)
        assertNull(videoDelivery?.originalForImmersion)

        // Captioned Photo -> prefers caption text and preserves originalForImmersion
        seedMediaDm("Sunset in Lisbon!", AttachmentKind.PHOTO)
        val captionedDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                protectedStorageAvailable = true,
                notificationPreviews = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertEquals("Sunset in Lisbon!", captionedDelivery?.preview)
        assertEquals("Sunset in Lisbon!", captionedDelivery?.originalForImmersion)

        // Previews disabled -> null preview even for captionless photo
        seedMediaDm("", AttachmentKind.PHOTO)
        val hiddenDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = peer,
                protectedStorageAvailable = true,
                notificationPreviews = false,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertNull(hiddenDelivery?.preview)

        // Untrusted message request -> never leaks attachment preview
        val untrustedPeer = UUID.randomUUID()
        seedMediaDm("", AttachmentKind.PHOTO, targetPeer = untrustedPeer, accepted = false)
        val requestDelivery = vault.transaction {
            MessageRequests.buildNotificationDeliveryInTransaction(
                vault = vault,
                peer = untrustedPeer,
                protectedStorageAvailable = true,
                notificationPreviews = true,
                sanitizePreview = { it.trim() },
                attachmentLabel = labeler,
            )
        }
        assertTrue(requestDelivery?.isMessageRequest == true)
        assertNull(requestDelivery?.preview)

        // Forward-compatible shouldHandlePushData accepts unknown metadata keys, rejects bad
        // kind/urgency
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf(
                    "kind" to "inbox_changed",
                    "server_ts" to "1765670400",
                    "delivery_hint" to "v2",
                )
            )
        )
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf(
                    "kind" to "inbox_changed",
                    "urgency" to "call",
                    "future_field" to "ok",
                )
            )
        )
        assertFalse(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "other_event", "future_field" to "ok")
            )
        )
        assertFalse(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "bogus_urgency")
            )
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Part B — Android TTS / Deep-Prosody / Piper VITS Hardening
    // ---------------------------------------------------------------------------------------------

    @Test
    fun neuralSpeechRunawayDurationAndTrailingRepetitionRetryOnceThenFailClosed() {
        val sampleRate = 22_050

        // 1. SpeechRate lengthScale clamping [0.5, 2.0]
        assertEquals(2.0f, effectiveNeuralLengthScale(1.0f, 0.25f), 1e-4f)
        assertEquals(1.0f, effectiveNeuralLengthScale(1.0f, 1.0f), 1e-4f)
        assertEquals(0.5f, effectiveNeuralLengthScale(1.0f, 3.0f), 1e-4f)

        // 2. Per-sentence maxNeuralSentenceFrames bounds (min 3.5s, cap 30s)
        assertEquals(
            (sampleRate * 3.5).toInt(),
            maxNeuralSentenceFrames(sampleRate, phonemeCount = 3),
        )
        assertEquals(
            (sampleRate * 30.0).toInt(),
            maxNeuralSentenceFrames(sampleRate, phonemeCount = 500),
        )

        // 3. Runaway duration triggers ONE deterministic retry with noiseScale=0.333, noiseW=0.0
        val seenParams = mutableListOf<NeuralInferenceParams>()
        val base = NeuralInferenceParams(noiseScale = 0.667f, lengthScale = 1.0f, noiseW = 0.8f)
        val recovered =
            synthesizeSentenceWithGuard(
                sampleRate = sampleRate,
                phonemeCount = 8,
                baseParams = base,
            ) { params ->
                seenParams += params
                if (seenParams.size == 1) {
                    FloatArray(sampleRate * 12) { 0.1f } // runaway (> 3.5s bound)
                } else {
                    FloatArray(sampleRate * 1) { idx ->
                        (sin(2.0 * PI * 240.0 * idx / sampleRate) * 0.25).toFloat()
                    }
                }
            }
        assertEquals(2, seenParams.size)
        assertEquals(base, seenParams[0])
        assertEquals(0.333f, seenParams[1].noiseScale, 1e-4f)
        assertEquals(0.0f, seenParams[1].noiseW, 1e-4f)
        assertEquals(sampleRate, recovered.size)

        // 4. Abnormal sustained trailing drone past expected duration triggers retry cleanly.
        val droningAudio =
            FloatArray((sampleRate * 3.2).toInt()) { idx ->
                (sin(2.0 * PI * 210.0 * idx / sampleRate) * 0.35).toFloat()
            }
        assertTrue(
            "Sustained monotone drone tail must be detected",
            hasAbnormalTrailingRepetition(droningAudio, sampleRate, phonemeCount = 6),
        )
        var droneAttempts = 0
        val cleanAfterDrone =
            synthesizeSentenceWithGuard(sampleRate, phonemeCount = 6, baseParams = base) {
                droneAttempts++
                if (droneAttempts == 1) droningAudio
                else FloatArray((sampleRate * 0.9).toInt()) { 0.15f }
            }
        assertEquals(2, droneAttempts)
        assertEquals((sampleRate * 0.9).toInt(), cleanAfterDrone.size)

        // 5. Persistent runaway on retry MUST fail closed with IOException.
        val err =
            assertThrows(IOException::class.java) {
                synthesizeSentenceWithGuard(sampleRate, phonemeCount = 8, baseParams = base) {
                    FloatArray(sampleRate * 12) { 0.2f }
                }
            }
        assertEquals("Neural synthesis exceeded duration bound", err.message)
    }

    @Test
    fun neuralSpeechPerSentenceWordAlignmentPreservesUnevenSentenceBoundariesAndMarksEstimateSynthetic() {
        val sampleRate = 16_000
        val text = "Hi there. Welcome back to our group."
        val s1Range = 0 until 9 // "Hi there."
        val s2Range = 10 until text.length // "Welcome back to our group."

        // Sentence 1: short 0.5s voiced (8000 frames), followed by 160ms silence (2560 frames),
        // Sentence 2: long 2.2s voiced (35200 frames).
        val s1Frames = 8_000
        val pauseFrames = 2_560
        val s2Frames = 35_200
        val totalFrames = s1Frames + pauseFrames + s2Frames
        val buf = ByteBuffer.allocate(totalFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until totalFrames) {
            val voiced =
                (f in 400 until s1Frames - 400) ||
                    (f in (s1Frames + pauseFrames + 400) until totalFrames - 400)
            val sample =
                if (voiced) {
                    (sin(2.0 * PI * 300.0 * f / sampleRate) * 14_000.0).roundToInt().toShort()
                } else {
                    0
                }
            buf.putShort(sample)
        }
        val wave = PcmWave(sampleRate, 1, buf.array())
        val spans =
            listOf(
                SynthesizedSentenceSpan(s1Range, startFrame = 0, frameCount = s1Frames),
                SynthesizedSentenceSpan(
                    s2Range,
                    startFrame = s1Frames + pauseFrames,
                    frameCount = s2Frames,
                ),
            )
        val aligned = alignSentenceWordMarks(text, sampleRate, buf.array(), spans)
        assertEquals(7, aligned.size)

        // First 2 words ("Hi", "there") MUST stay inside sentence 1 [0 .. s1Frames)
        assertTrue(aligned[0].frame in 0 until s1Frames)
        assertTrue(aligned[1].frame in 0 until s1Frames)
        assertTrue(aligned[1].frame > aligned[0].frame)

        // Remaining 5 words ("Welcome" .. "group") MUST stay inside sentence 2 [s1+pause .. total)
        val s2Start = s1Frames + pauseFrames
        for (idx in 2 until aligned.size) {
            assertTrue(
                "Word $idx frame=${aligned[idx].frame} must stay in sentence 2 [$s2Start..$totalFrames)",
                aligned[idx].frame in s2Start until totalFrames,
            )
            if (idx > 2) {
                assertTrue(aligned[idx].frame > aligned[idx - 1].frame)
            }
        }

        // Legacy proportional estimateWordMarks always flags synthetic=true so it cannot bypass
        // alignment.
        val synthetic = estimateWordMarks(text, totalFrames)
        assertTrue(synthetic.isNotEmpty())
        assertTrue(synthetic.all { it.synthetic })
    }

    @Test
    fun localSpeechPairCacheKeyFollowsLiveVoiceIdAndSpeechRate() {
        val spans = listOf(SpeechSpan("Hello world", "en"))
        var currentVoiceId: String? = "en-us-system-a"

        val keyA = buildSpeechPairCacheKey(spans, { currentVoiceId }, speechRate = 1.0f)
        assertNotNull(keyA)

        // Switching/recreating voice engine to a new voice ID MUST yield a new cache key.
        currentVoiceId = "vipi-neural:en:en_US-lessac-medium"
        val keyB = buildSpeechPairCacheKey(spans, { currentVoiceId }, speechRate = 1.0f)
        assertNotNull(keyB)
        assertNotEquals(keyA!!.second, keyB!!.second)

        // Changing speechRate MUST yield a distinct cache key.
        val keySlow = buildSpeechPairCacheKey(spans, { currentVoiceId }, speechRate = 0.72f)
        assertNotNull(keySlow)
        assertNotEquals(keyB.second, keySlow!!.second)

        // Missing voice ID returns null (never hashes stale/missing voice state).
        currentVoiceId = null
        assertNull(buildSpeechPairCacheKey(spans, { currentVoiceId }, speechRate = 1.0f))
    }

    @Test
    fun humanSpeechStitcherAbortsRunawayBridgedWordCleanly() {
        // Minimum ceiling is 2_200 ms at 24 kHz = 52_800 samples.
        assertEquals(52_800, HumanSpeechStitcher.maxNeuralBridgeWordSamples("hola"))
        // Longer word scales at 350 ms/codepoint: 10 codepoints -> 3_500 ms = 84_000 samples.
        assertEquals(84_000, HumanSpeechStitcher.maxNeuralBridgeWordSamples("comprension".take(10)))

        // Normal 400ms bridged word succeeds.
        val normalWord =
            ShortArray(9_600) { idx ->
                (sin(2.0 * PI * 280.0 * idx / 24_000.0) * 10_000.0).roundToInt().toShort()
            }
        val conditioned = HumanSpeechStitcher.conditionBoundedNeuralBridgeWord("hola", normalWord)
        assertNotNull("Normal bridged word must succeed", conditioned)
        assertTrue(conditioned!!.size <= HumanSpeechStitcher.maxNeuralBridgeWordSamples("hola"))

        // Runaway 4_000ms bridged word for "hola" MUST abort (return null) so SpeechPlayback falls
        // back smoothly to full-sentence TTS instead of stitching hallucinated trailing audio.
        val runawayWord =
            ShortArray(96_000) { idx ->
                (sin(2.0 * PI * 280.0 * idx / 24_000.0) * 10_000.0).roundToInt().toShort()
            }
        assertNull(
            "Runaway bridged word exceeding ceiling must abort cleanly to null",
            HumanSpeechStitcher.conditionBoundedNeuralBridgeWord("hola", runawayWord),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Part C — RC2 Phase 2 Hardware Findings (Photo Sync Stall, Symmetric DTLS SAS, GV2 RTL Bidi)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun c1_photoSendFromViewModelScopeWithoutMonotonicFrameClockTriggersSyncImmediately() =
        runBlocking {
            val events = CopyOnWriteArrayList<String>()
            val revealCompleted = CompletableDeferred<Unit>()
            // Simulate Compose's rememberCoroutineScope() which HAS a MonotonicFrameClock.
            val composeFrameClock =
                object : MonotonicFrameClock {
                    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
                        onFrame(1_000_000L)
                }
            val composeScope =
                CoroutineScope(SupervisorJob() + Dispatchers.Default + composeFrameClock)
            // Simulate VipiModel.mediaComposerHost = MediaComposerHost(viewModelScope) which has
            // NO MonotonicFrameClock in its CoroutineContext!
            val viewModelLikeContext = Dispatchers.Default
            try {
                withContext(viewModelLikeContext) {
                    commitAndSyncDirectMedia(
                        commit = { events += "commit" },
                        requestSync = { events += "sync" },
                        onCommittedSend = { events += "ui_refresh" },
                        onFinishSend = {
                            finishDirectSendOnComposeScope(
                                requestSync = { events += "finish_sync" },
                                composeScope = composeScope,
                            ) {
                                // This threw IllegalStateException before the RC3 fix when run
                                // directly on viewModelScope!
                                withFrameNanos {}
                                events += "reveal_newest"
                                revealCompleted.complete(Unit)
                            }
                        },
                    )
                }
                revealCompleted.await()
                assertEquals("commit", events[0])
                assertEquals("sync", events[1])
                assertEquals("ui_refresh", events[2])
                assertTrue(events.contains("finish_sync"))
                assertTrue(events.contains("reveal_newest"))
            } finally {
                composeScope.cancel()
            }
        }

    @Test
    fun c2_callerAndCalleeConvergeToIdenticalSymmetricDtlsSasAcrossAnswerAndIceRestart() =
        runBlocking {
            val aliceId = UUID.randomUUID()
            val bobId = UUID.randomUUID()
            val aliceVault =
                TestVaultStore(aliceId).apply {
                    transaction { MessageRequests.markAcceptedInTransaction(this, bobId) }
                }
            val bobVault =
                TestVaultStore(bobId).apply {
                    transaction { MessageRequests.markAcceptedInTransaction(this, aliceId) }
                }

            val fpAlice1 =
                "dc:e8:2b:cf:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff:00:01:02:03:04:05:06:07:08:09:0a:0b:0c"
            val fpBob1 =
                "C6:25:D3:1E:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:10:20:30:40:50:60:70:80:90:A0:B0:C0"
            val fpAlice2 =
                "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:01:12:23:34:45:56:67:78:89:9A:AB:BC:CD:DE:EF:F0"
            val fpBob2 =
                "0F:1E:2D:3C:4B:5A:69:78:87:96:A5:B4:C3:D2:E1:F0:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:01"

            fun sdpWith(fp: String) =
                "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
                    "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
                    "a=fingerprint:sha-256 $fp\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"

            class StubEngine(
                private val localOfferSdp: String,
                private val localAnswerSdp: String,
            ) : VoiceCallMediaEngine {
                override var isMicEnabled = false
                override val isRemotePlayoutMuted = false
                override val isRedEnabled = false
                override val isClipsChannelOpen = false
                var listener: VoiceCallEngineListener? = null

                override fun startOutgoingCall(
                    iceServers: List<IceServerConfig>,
                    listener: VoiceCallEngineListener,
                ) {
                    this.listener = listener
                    listener.onLocalOfferReady(localOfferSdp, isIceRestart = false)
                }

                override fun prepareIncomingOffer(
                    remoteOfferSdp: String,
                    iceServers: List<IceServerConfig>,
                    listener: VoiceCallEngineListener,
                ) {
                    this.listener = listener
                }

                override fun answerIncomingCall() {
                    isMicEnabled = true
                    listener?.onLocalAnswerReady(localAnswerSdp)
                }

                override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

                override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) =
                    Unit

                override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

                override fun setMicrophoneMuted(muted: Boolean) {
                    isMicEnabled = !muted
                }

                override fun setRemotePlayoutMuted(muted: Boolean) = Unit

                override fun setRedEnabled(enabled: Boolean) = Unit

                override fun restartIce() = Unit

                override fun sendHealthPacket(packet: CallHealthPacket) = true

                override fun sendInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = false

                override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

                override fun close() = Unit
            }

            fun stubAudio() =
                object : CallAudioController {
                    override val routeState = CallAudioRouteState()
                    override val pcmSnapshot = PcmFrameSnapshot(true, false, false)

                    override fun activateForCall(
                        onRouteChanged: (CallAudioRouteState) -> Unit,
                        onAudioFocusLost: (Boolean) -> Unit,
                        onAudioFocusGained: () -> Unit,
                    ) = Unit

                    override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

                    override fun setSpeakerEnabled(enabled: Boolean) = Unit

                    override fun switchToPhoneMic() = Unit

                    override fun selectRoute(route: co.fallsoft.vipi.media.CallAudioRoute) = Unit

                    override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

                    override fun onPreEncoderPcm(
                        bytes: ByteArray,
                        sampleRateHz: Int,
                        channels: Int,
                        muted: Boolean,
                    ) = Unit

                    override fun release() = Unit
                }

            val aliceSent = CopyOnWriteArrayList<CallSignalPayload>()
            val bobSent = CopyOnWriteArrayList<CallSignalPayload>()

            fun bridgeFor(
                selfId: UUID,
                vault: VaultStore,
                peerName: String,
                out: MutableList<CallSignalPayload>,
            ) =
                object : CallSignalingBridge {
                    override val accountId = selfId
                    override val vault = vault
                    override val blockedPeers = emptySet<UUID>()
                    override val peersNeedingRecovery = emptySet<UUID>()

                    override fun peerDisplayName(peer: UUID) = peerName

                    override suspend fun fetchTurnCredentials() =
                        TurnCredentialsResult(emptyList(), 300, false)

                    override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                        out += signal
                    }

                    override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
                }

            val aliceEngine = StubEngine(sdpWith(fpAlice1), sdpWith(fpAlice1))
            val bobEngine = StubEngine(sdpWith(fpBob1), sdpWith(fpBob1))
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val aliceCtrl =
                VoiceCallController(
                    scope = scope,
                    engineFactory = { aliceEngine },
                    audioFactory = ::stubAudio,
                    wallClockMs = { 10_000L },
                    monoClockMs = { 10_000L },
                    autoStartTimers = false,
                )
            val bobCtrl =
                VoiceCallController(
                    scope = scope,
                    engineFactory = { bobEngine },
                    audioFactory = ::stubAudio,
                    wallClockMs = { 10_000L },
                    monoClockMs = { 10_000L },
                    autoStartTimers = false,
                )
            try {
                val aliceBridge = bridgeFor(aliceId, aliceVault, "Bob", aliceSent)
                val bobBridge = bridgeFor(bobId, bobVault, "Alice", bobSent)

                // 1. Alice starts outgoing call -> shows offerer prefix DC:E8:2B:CF during dialing.
                assertEquals(
                    CallTrustGateResult.ALLOWED,
                    aliceCtrl.startOutgoingCall(aliceBridge, bobId),
                )
                val offer = aliceSent.first { it.type == CallSignalType.OFFER }
                assertEquals("DC:E8:2B:CF", aliceCtrl.activeCall?.dtlsFingerprintPrefix)

                // 2. Bob receives OFFER -> shows same offerer prefix DC:E8:2B:CF while ringing.
                assertTrue(bobCtrl.onIncomingSignal(bobBridge, aliceId, offer, nowMs = 10_000L))
                assertEquals(CallSessionState.INCOMING_RINGING, bobCtrl.activeCall?.sessionState)
                assertEquals("DC:E8:2B:CF", bobCtrl.activeCall?.dtlsFingerprintPrefix)

                // 3. Bob answers -> onLocalAnswerReady sets localFp + remoteFp -> symmetric SAS
                // 07:81:80:72!
                bobCtrl.answerIncomingCall()
                val answer = bobSent.first { it.type == CallSignalType.ANSWER }
                assertEquals("07:81:80:72", bobCtrl.activeCall?.dtlsFingerprintPrefix)

                // 4. Alice receives ANSWER -> converges to IDENTICAL symmetric SAS 07:81:80:72!
                assertTrue(aliceCtrl.onIncomingSignal(aliceBridge, bobId, answer, nowMs = 10_100L))
                assertEquals("07:81:80:72", aliceCtrl.activeCall?.dtlsFingerprintPrefix)
                assertEquals(
                    bobCtrl.activeCall?.dtlsFingerprintPrefix,
                    aliceCtrl.activeCall?.dtlsFingerprintPrefix,
                )

                // 5. ICE restart with rotated fingerprints -> both sides converge to new SAS
                // 12:2B:20:7C!
                aliceEngine.listener!!.onLocalOfferReady(sdpWith(fpAlice2), isIceRestart = true)
                val restartOffer = aliceSent.first { it.type == CallSignalType.ICE_RESTART }
                assertTrue(
                    bobCtrl.onIncomingSignal(bobBridge, aliceId, restartOffer, nowMs = 10_500L)
                )
                bobEngine.listener!!.onLocalAnswerReady(sdpWith(fpBob2))
                val restartAnswer = bobSent.last { it.type == CallSignalType.ANSWER }
                assertTrue(
                    aliceCtrl.onIncomingSignal(aliceBridge, bobId, restartAnswer, nowMs = 10_600L)
                )
                assertEquals("12:2B:20:7C", bobCtrl.activeCall?.dtlsFingerprintPrefix)
                assertEquals("12:2B:20:7C", aliceCtrl.activeCall?.dtlsFingerprintPrefix)
            } finally {
                scope.cancel()
            }
        }

    @Test
    fun c3_gv2ShallowStrongLtrTextForcesLtrEvenWhenDominantLanguageIsRtlOrNull() {
        // Pure English / Spanish Shallow message must NEVER render with TEXT_DIRECTION_RTL
        // (which flipped trailing '!' into leading '!RC2 group shallow check from iPhone SE').
        assertEquals(
            View.TEXT_DIRECTION_LTR,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = "ar",
                text = "RC2 group shallow check from iPhone SE!",
            ),
        )
        assertEquals(
            View.TEXT_DIRECTION_LTR,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = "he",
                text = "RC2 grupo shallow check from iPhone SE!",
            ),
        )
        assertEquals(
            View.TEXT_DIRECTION_LTR,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = null,
                text = "RC2 group shallow check from iPhone SE!",
            ),
        )

        // Pure RTL text forces TEXT_DIRECTION_RTL even if dominantLanguage is mislabeled LTR.
        assertEquals(
            View.TEXT_DIRECTION_RTL,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = "en",
                text = "مرحبا بالعالم!",
            ),
        )

        // Mixed-script Shallow messages respect dominantLanguage!
        assertEquals(
            View.TEXT_DIRECTION_LTR,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = "en",
                text = "Hello مرحبا from Vipi!",
            ),
        )
        assertEquals(
            View.TEXT_DIRECTION_RTL,
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = "ar",
                text = "مرحبا grupo بالعالم!",
            ),
        )
    }
}
