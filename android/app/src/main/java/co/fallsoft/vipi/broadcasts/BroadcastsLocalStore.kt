package co.fallsoft.vipi.broadcasts

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** Decryption boundary authenticating an opaque [BroadcastWireItem] via Signal `SenderKeyStore`. */
fun interface BroadcastPayloadDecryptor {
    fun decrypt(item: BroadcastWireItem, receivedAtMs: Long): DecryptedBroadcastRecord?
}

/** Encryption boundary sealing an inner [BroadcastInnerEnvelope] into Sender-Key ciphertext. */
fun interface BroadcastPayloadEncryptor {
    fun encrypt(envelopeJson: String, distributionId: String, circleSlot: Int?): ByteArray
}

/** Immutable request bundle for [BroadcastsLocalStore.publishPreparedBroadcast]. */
internal data class PreparedBroadcastPublishRequest(
    val envelope: BroadcastInnerEnvelope,
    val ciphertext: ByteArray,
    val recipients: List<BroadcastRecipientWireTarget>,
    val apiClient: BroadcastsApiClient,
    val device: DeviceCredential,
    val audienceSubsetId: String = envelope.audienceSubsetId,
    val circleSlot: Int = 0,
    val ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
    val mediaBlobId: String? = null,
    val nowMs: Long = System.currentTimeMillis(),
    val selfUserIdOverride: String? = null,
    val selfDisplayNameOverride: String? = null,
)

/**
 * Ephemeral local state & persistence coordinator for Floor `+1 Broadcasts & Daily Rituals`.
 *
 * Security & privacy invariants:
 * - Wraps pure-core [BroadcastsLocalState], [BroadcastsDeckEngine], and [BroadcastsInnerCodec].
 * - Enforces strict `<= 24h` TTL eviction (`purgeExpired`) on load, on every fetch/publish, and on
 *   clock ticks so expired broadcasts, DM reply stubs, and widget items never linger on disk.
 * - Stores local ephemeral payloads exclusively under `noBackupFilesDir/broadcasts/` and writes
 *   ONLY sanitized zero-vault-key [WidgetBroadcastSnapshot] JSON (`contains_vault_key_material:
 *   false`) to widget preferences.
 * - Registers live instances weakly so [clearForAccountDeletion] atomically wipes both in-memory
 *   state and all persisted files/preferences with zero residue.
 */
internal class BroadcastsLocalStore(
    private val noBackupFilesDir: File,
    private val prefs: SharedPreferences? = null,
    private val selfUserId: String = "self",
    private val selfDisplayName: String = "You",
    private val zoneIdProvider: () -> ZoneId = ZoneId::systemDefault,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val persistExecutor: Executor = defaultPersistExecutor,
) {
    var localState by mutableStateOf(BroadcastsLocalState())
        private set

    var lastSyncError by mutableStateOf<String?>(null)
        private set

    var isSyncing by mutableStateOf(false)
        private set

    var completedRitualWindowKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    init {
        registerInstance(this)
        loadFromDisk()
    }

    /** Rebuilds the chronological Floor `+1` card deck after evicting expired items at [nowMs]. */
    fun currentDeck(
        nowMs: Long = clockMs(),
        untrustedPeerIds: Set<String> = emptySet(),
    ): BroadcastDeckResult {
        purgeExpiredIfNeeded(nowMs)
        return BroadcastsDeckEngine.buildBroadcastDeck(
            records = localState.activePayloads.values.toList(),
            nowMs = nowMs,
            localZoneId = zoneIdProvider().id,
            blockedPeerIds = localState.blockedPeerIds,
            untrustedPeerIds = untrustedPeerIds,
            peerTimezoneHints = localState.peerTimezoneHints,
            selfUserId = selfUserId,
        )
    }

    /** Explicitly purges all `>= 24h` / expired broadcasts, DM reply stubs, and widget cards. */
    fun purgeExpired(nowMs: Long = clockMs()): BroadcastsLocalState {
        val purged = localState.purgeExpired(nowMs)
        if (purged != localState) {
            localState = purged
            persistAll(nowMs)
        }
        return localState
    }

    private fun purgeExpiredIfNeeded(nowMs: Long) {
        val hasExpiredPayload =
            localState.activePayloads.values.any { nowMs >= it.envelope.expiresAtMs }
        val hasExpiredStub =
            localState.pendingDmReplyStubs.values.any { nowMs >= it.broadcastExpiresAtMs }
        val hasExpiredWidget =
            localState.widgetSnapshot?.items?.any { nowMs >= it.expiresAtMs } == true
        if (hasExpiredPayload || hasExpiredStub || hasExpiredWidget) {
            purgeExpired(nowMs)
        }
    }

    fun setRitualKeepsakesOptIn(optedIn: Boolean, nowMs: Long = clockMs()) {
        localState =
            if (optedIn) {
                localState.copy(ritualKeepsakes = localState.ritualKeepsakes.copy(optedIn = true))
            } else {
                localState.copy(ritualKeepsakes = RitualKeepsakeLedger(optedIn = false))
            }
        persistAll(nowMs)
    }

    fun registerPeerTimezone(peerId: String, zoneId: String?, revisionMs: Long = clockMs()) {
        localState = localState.withPeerTimezone(peerId, zoneId, revisionMs)
    }

    fun registerPeerSenderKeyDistribution(
        peerId: String,
        distributionId: String? = null,
        circleSlot: Int? = null,
    ) {
        if (peerId.isBlank()) return
        val distHash = BroadcastsPolicy.distributionHash(distributionId, circleSlot)
        val existing = localState.peerSenderKeyDistributions[peerId].orEmpty()
        localState =
            localState.copy(
                peerSenderKeyDistributions =
                    localState.peerSenderKeyDistributions + (peerId to (existing + distHash))
            )
    }

    fun configureCircleSlot(
        circleSlot: Int,
        distributionId: String,
        keyEpoch: Int,
        memberPeerIds: Set<String>,
        nowMs: Long = clockMs(),
    ) {
        if (circleSlot !in BroadcastsPolicy.MIN_CIRCLE_SLOT..BroadcastsPolicy.MAX_CIRCLE_SLOT) {
            return
        }
        if (!BroadcastsPolicy.isValidDistributionId(distributionId) || keyEpoch < 1) return
        val slotState =
            CircleSlotKeyState(
                circleSlot = circleSlot,
                distributionId = distributionId,
                keyEpoch = keyEpoch,
                memberPeerIds = memberPeerIds - selfUserId,
                needsKeyRotation = false,
            )
        localState =
            localState.copy(circleSlots = localState.circleSlots + (circleSlot to slotState))
        persistAll(nowMs)
    }

    /** Ingests an authenticated [DecryptedBroadcastRecord] after strict TTL & schema checks. */
    fun ingestDecryptedRecord(
        record: DecryptedBroadcastRecord,
        nowMs: Long = clockMs(),
    ): Boolean {
        if (nowMs >= record.envelope.expiresAtMs) {
            purgeExpiredIfNeeded(nowMs)
            return false
        }
        if (record.authenticatedSenderId in localState.blockedPeerIds) return false
        val validatedEnv =
            when (val res = BroadcastsInnerCodec.validateEnvelope(record.envelope)) {
                is BroadcastCodecResult.Err -> return false
                is BroadcastCodecResult.Ok -> res.value
            }
        val cleanRecord = record.copy(envelope = validatedEnv)
        val nextPayloads =
            localState.activePayloads.filterValues { nowMs < it.envelope.expiresAtMs } +
                (validatedEnv.broadcastId to cleanRecord)
        val nextKeepsakes =
            when (val c = validatedEnv.content) {
                is BroadcastInnerContent.GreetingRitual ->
                    if (record.authenticatedSenderId != selfUserId) {
                        localState.ritualKeepsakes.recordRitual(
                            peerId = record.authenticatedSenderId,
                            broadcastId = validatedEnv.broadcastId,
                            kind = c.ritualKind,
                        )
                    } else {
                        localState.ritualKeepsakes
                    }
                else -> localState.ritualKeepsakes
            }
        val nextWidget =
            BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records = nextPayloads.values.toList(),
                nowMs = nowMs,
                blockedPeerIds = localState.blockedPeerIds,
            )
        localState =
            localState
                .copy(
                    activePayloads = nextPayloads,
                    ritualKeepsakes = nextKeepsakes,
                    widgetSnapshot = nextWidget,
                )
                .purgeExpired(nowMs)
        persistAll(nowMs)
        return true
    }

    /**
     * Pulls pending broadcasts from `GET /v1/broadcasts`, authenticates `distribution_hash`,
     * decrypts unexpired items, evicts stale items, and ACKs processed deliveries via `POST
     * /v1/broadcasts/ack`.
     */
    suspend fun syncFromServer(
        apiClient: BroadcastsApiClient,
        device: DeviceCredential,
        decryptor: BroadcastPayloadDecryptor,
        ackConsumed: Boolean = true,
        nowMs: Long = clockMs(),
    ): Int {
        isSyncing = true
        lastSyncError = null
        try {
            purgeExpired(nowMs)
            val wireItems = apiClient.fetchAllPendingBroadcasts(device = device)
            val ackCandidates = ArrayList<String>(wireItems.size)
            var ingestedCount = 0
            for (item in wireItems) {
                if (nowMs >= item.expiresAtMs) {
                    ackCandidates.add(item.broadcastId)
                    continue
                }
                val expectedHash =
                    if (
                        item.circleSlot != null && localState.circleSlots[item.circleSlot] != null
                    ) {
                        localState.circleSlots[item.circleSlot]?.distributionHash
                    } else {
                        null
                    }
                if (expectedHash != null && expectedHash != item.distributionHash) {
                    continue
                }
                val decrypted = decryptor.decrypt(item, nowMs)
                if (decrypted != null) {
                    if (
                        !decrypted.envelope.broadcastId.equals(item.broadcastId, ignoreCase = true)
                    ) {
                        continue
                    }
                    val allowedDists =
                        localState.peerSenderKeyDistributions[decrypted.authenticatedSenderId]
                    if (allowedDists != null && item.distributionHash !in allowedDists) {
                        continue
                    }
                    if (ingestDecryptedRecord(decrypted, nowMs)) {
                        ingestedCount++
                    }
                    ackCandidates.add(item.broadcastId)
                }
            }
            if (ackConsumed && ackCandidates.isNotEmpty()) {
                for (chunk in ackCandidates.chunked(BroadcastsPolicy.MAX_ACK_BATCH)) {
                    apiClient.ackBroadcasts(chunk, device)
                }
            }
            return ingestedCount
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (apiErr: BroadcastsApiException) {
            lastSyncError = apiErr.code
            throw apiErr
        } finally {
            isSyncing = false
        }
    }

    /** Handles `410 Gone` by immediately evicting the expired broadcast locally. */
    fun evictGoneBroadcast(broadcastId: String, nowMs: Long = clockMs()) {
        if (broadcastId !in localState.activePayloads) return
        val remaining = localState.activePayloads - broadcastId
        val remainingStubs =
            localState.pendingDmReplyStubs.filterValues { it.broadcastId != broadcastId }
        val nextWidget =
            BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records = remaining.values.toList(),
                nowMs = nowMs,
                blockedPeerIds = localState.blockedPeerIds,
            )
        localState =
            localState.copy(
                activePayloads = remaining,
                pendingDmReplyStubs = remainingStubs,
                widgetSnapshot = nextWidget,
            )
        persistAll(nowMs)
    }

    /** Marks a broadcast card seen on horizontal pager settle. */
    fun markBroadcastSeen(broadcastId: String, nowMs: Long = clockMs()) {
        val current = localState.activePayloads[broadcastId] ?: return
        if (current.isSeen) return
        localState =
            localState.copy(
                activePayloads =
                    localState.activePayloads + (broadcastId to current.copy(isSeen = true))
            )
        persistAll(nowMs)
    }

    /** Deterministically sanitizes and caps a Status Note draft at `<= 60` grapheme clusters. */
    fun sanitizeStatusDraft(rawText: String): Pair<String, Int> {
        val truncated = BroadcastsInnerCodec.truncateStatusNote(rawText)
        return truncated to BroadcastGraphemes.count(truncated)
    }

    /**
     * Publishes a pre-encrypted broadcast envelope with per-recipient sealed headers to `POST
     * /v1/broadcasts`. Only ingests the sender's own local card AFTER the relay returns 2xx.
     */
    suspend fun publishPreparedBroadcast(
        request: PreparedBroadcastPublishRequest
    ): BroadcastSendReceipt {
        val clampedTtl =
            BroadcastsPolicy.clampTtlSeconds(request.ttlSeconds)
                ?: throw BroadcastsApiException(400, "invalid_broadcast_ttl")
        val validEnv =
            when (val res = BroadcastsInnerCodec.validateEnvelope(request.envelope)) {
                is BroadcastCodecResult.Err -> throw BroadcastsApiException(400, res.errorCode)
                is BroadcastCodecResult.Ok -> res.value
            }
        val effectiveSelfId = request.selfUserIdOverride?.takeIf { it.isNotBlank() } ?: selfUserId
        val effectiveSelfName =
            request.selfDisplayNameOverride?.takeIf { it.isNotBlank() } ?: selfDisplayName
        val receipt =
            request.apiClient.buildAndSendBroadcast(
                broadcastId = validEnv.broadcastId,
                ciphertext = request.ciphertext,
                recipients = request.recipients,
                actorId = effectiveSelfId,
                actorDevice = request.device,
                distributionId = request.audienceSubsetId,
                circleSlot = request.circleSlot,
                kind = validEnv.content.wireType,
                mediaBlobId = request.mediaBlobId,
                ttlSeconds = clampedTtl,
            )
        lastSyncError = null
        ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId = effectiveSelfId,
                senderDisplayName = effectiveSelfName,
                envelope =
                    validEnv.copy(expiresAtMs = minOf(validEnv.expiresAtMs, receipt.expiresAtMs)),
                receivedAtMs = request.nowMs,
                isSeen = true,
            ),
            nowMs = request.nowMs,
        )
        return receipt
    }

    /** Publishes an encrypted personal-circle broadcast (`silent = true`, `ttl <= 24h`). */
    suspend fun publishBroadcast(
        content: BroadcastInnerContent,
        recipients: List<BroadcastRecipientWireTarget>,
        apiClient: BroadcastsApiClient,
        device: DeviceCredential,
        encryptor: BroadcastPayloadEncryptor,
        audienceSubsetId: String = "circle.close",
        circleSlot: Int = 0,
        keyEpoch: Int = 1,
        ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
        mediaBlobId: String? = null,
        nowMs: Long = clockMs(),
    ): BroadcastSendReceipt {
        val clampedTtl =
            BroadcastsPolicy.clampTtlSeconds(ttlSeconds)
                ?: throw BroadcastsApiException(400, "invalid_broadcast_ttl")
        val bid = UUID.randomUUID().toString()
        val envelope =
            BroadcastInnerEnvelope(
                broadcastId = bid,
                sentAtMs = nowMs,
                expiresAtMs = nowMs + clampedTtl * 1_000L,
                audienceSubsetId = audienceSubsetId,
                keyEpoch = keyEpoch,
                content = content,
            )
        val validEnv =
            when (val res = BroadcastsInnerCodec.validateEnvelope(envelope)) {
                is BroadcastCodecResult.Err -> throw BroadcastsApiException(400, res.errorCode)
                is BroadcastCodecResult.Ok -> res.value
            }
        val innerJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(validEnv)
        val ciphertext = encryptor.encrypt(innerJson, audienceSubsetId, circleSlot)
        val paddedCiphertext =
            if (ciphertext.size >= BroadcastsPolicy.MIN_CIPHERTEXT_BYTES) {
                ciphertext
            } else {
                ciphertext + ByteArray(BroadcastsPolicy.MIN_CIPHERTEXT_BYTES - ciphertext.size)
            }
        return publishPreparedBroadcast(
            PreparedBroadcastPublishRequest(
                envelope = validEnv,
                ciphertext = paddedCiphertext,
                recipients = recipients,
                apiClient = apiClient,
                device = device,
                audienceSubsetId = audienceSubsetId,
                circleSlot = circleSlot,
                ttlSeconds = clampedTtl,
                mediaBlobId = mediaBlobId,
                nowMs = nowMs,
            )
        )
    }

    /**
     * Builds a validated `<= 8 KB` private 1:1 E2EE DM reply stub (`target_thread_kind ==
     * "direct_1to1"`, `allows_public_comments == false`) and routes straight into the peer's 1:1 DM
     * thread.
     */
    fun routePrivateDmReply(
        broadcastId: String,
        replyText: String,
        nowMs: Long = clockMs(),
        onRouteToDirectThread: (String, BroadcastDmReplyStub) -> Unit = { _, _ -> },
    ): BroadcastCodecResult<BroadcastDmReplyStub> {
        purgeExpiredIfNeeded(nowMs)
        val record =
            localState.activePayloads[broadcastId]
                ?: return BroadcastCodecResult.Err("broadcast_expired")
        val stubRes =
            BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record = record,
                selfUserId = selfUserId,
                replyText = replyText,
                nowMs = nowMs,
            )
        if (stubRes is BroadcastCodecResult.Ok) {
            val stub = stubRes.value
            val seenRecord = record.copy(isSeen = true)
            localState =
                localState.copy(
                    activePayloads = localState.activePayloads + (broadcastId to seenRecord),
                    pendingDmReplyStubs =
                        localState.pendingDmReplyStubs + (stub.broadcastId to stub),
                )
            persistAll(nowMs)
            onRouteToDirectThread(stub.recipientPeerId, stub)
        }
        return stubRes
    }

    /** Clears a pending DM reply stub once handed off to `ChatSession.send`. */
    fun markDmReplyStubDispatched(broadcastId: String, nowMs: Long = clockMs()) {
        if (broadcastId !in localState.pendingDmReplyStubs) return
        localState =
            localState.copy(pendingDmReplyStubs = localState.pendingDmReplyStubs - broadcastId)
        persistAll(nowMs)
    }

    /** Atomically removes all state for [peerId] and bumps Circle `keyEpoch` on affected slots. */
    fun wipePeer(peerId: String, nowMs: Long = clockMs()) {
        localState = localState.wipePeer(peerId = peerId, nowMs = nowMs)
        persistAll(nowMs)
    }

    internal fun recordSyncError(code: String?) {
        lastSyncError = code
    }

    fun isRitualWindowCompleted(momentKey: String): Boolean =
        momentKey.trim() in completedRitualWindowKeys

    fun markRitualWindowCompleted(momentKey: String, nowMs: Long = clockMs()) {
        val clean = momentKey.trim()
        if (clean.isEmpty() || clean in completedRitualWindowKeys) return
        completedRitualWindowKeys = completedRitualWindowKeys + clean
        persistAll(nowMs)
    }

    fun toggleRitualWindowCompleted(momentKey: String, nowMs: Long = clockMs()): Boolean {
        val clean = momentKey.trim()
        if (clean.isEmpty()) return false
        val nextLit = clean !in completedRitualWindowKeys
        completedRitualWindowKeys =
            if (nextLit) completedRitualWindowKeys + clean else completedRitualWindowKeys - clean
        persistAll(nowMs)
        return nextLit
    }

    internal fun resetInMemoryForErasure() {
        localState = localState.wipeForAccountDeletion()
        completedRitualWindowKeys = emptySet()
        lastSyncError = null
        isSyncing = false
    }

    private fun storeDir(): File = File(noBackupFilesDir, DIR_NAME)

    private fun persistAll(nowMs: Long) {
        val dir = storeDir()
        val fresh = localState.purgeExpired(nowMs)
        val payloadsJson = serializePayloadsJson(fresh).toString()
        val keepsakesJson = serializeKeepsakesJson(fresh).toString()
        val snapshot =
            fresh.widgetSnapshot
                ?: BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                    records = fresh.activePayloads.values.toList(),
                    nowMs = nowMs,
                    blockedPeerIds = fresh.blockedPeerIds,
                )
        val widgetJson = snapshot.toCanonicalJson()
        val ritualKeysJson = JSONArray(completedRitualWindowKeys.sorted()).toString()
        val dirKey = dirKeyFor(noBackupFilesDir)
        val capturedEpoch = erasureEpochFor(dirKey)
        persistExecutor.execute {
            synchronized(diskWriteLock) {
                if (erasureEpochFor(dirKey) != capturedEpoch) return@execute
                prefs?.edit()?.putString(PREF_WIDGET_SNAPSHOT_KEY, widgetJson)?.commit()
                if (!dir.exists() && !dir.mkdirs()) return@execute
                writeAtomicTextSync(File(dir, "$KIND_PAYLOADS.json"), payloadsJson)
                writeAtomicTextSync(File(dir, "$KIND_KEEPSAKES.json"), keepsakesJson)
                writeAtomicTextSync(File(dir, "$KIND_WIDGET.json"), widgetJson)
                writeAtomicTextSync(File(dir, "$KIND_RITUAL_COMPLETION.json"), ritualKeysJson)
            }
        }
    }

    internal fun flushPendingWrites(timeoutMs: Long = 2_000L) {
        val latch = CountDownLatch(1)
        persistExecutor.execute { latch.countDown() }
        runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    private fun loadFromDisk() {
        val now = clockMs()
        val dir = storeDir()
        if (!dir.exists()) return
        val loadedPayloads = readPayloadsJson(File(dir, "$KIND_PAYLOADS.json"), now)
        val loadedKeepsakes = readKeepsakesJson(File(dir, "$KIND_KEEPSAKES.json"))
        completedRitualWindowKeys =
            readCompletedRitualKeys(File(dir, "$KIND_RITUAL_COMPLETION.json"))
        val widgetSnapshot =
            BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records = loadedPayloads.values.toList(),
                nowMs = now,
            )
        localState =
            BroadcastsLocalState(
                    activePayloads = loadedPayloads,
                    ritualKeepsakes = loadedKeepsakes,
                    widgetSnapshot = widgetSnapshot,
                )
                .purgeExpired(now)
    }

    private fun serializePayloadsJson(state: BroadcastsLocalState): JSONObject {
        val arr = JSONArray()
        for (rec in state.activePayloads.values) {
            arr.put(
                JSONObject()
                    .put("sender_id", rec.authenticatedSenderId)
                    .put("sender_name", rec.senderDisplayName)
                    .put("avatar_ref", rec.senderAvatarRef ?: JSONObject.NULL)
                    .put("mirror_pose_id", rec.senderMirrorPoseId ?: JSONObject.NULL)
                    .put("received_at_ms", rec.receivedAtMs)
                    .put("is_seen", rec.isSeen)
                    .put(
                        "envelope_json",
                        BroadcastsInnerCodec.encodeInnerEnvelopeJson(rec.envelope),
                    )
            )
        }
        return JSONObject().put("records", arr)
    }

    private fun readPayloadsJson(
        file: File,
        nowMs: Long,
    ): Map<String, DecryptedBroadcastRecord> {
        if (!file.isFile) return emptyMap()
        val out = LinkedHashMap<String, DecryptedBroadcastRecord>()
        try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("records") ?: return emptyMap()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val envJson = obj.optString("envelope_json", "")
                val env =
                    (BroadcastsInnerCodec.decodeInnerEnvelopeJson(envJson)
                            as? BroadcastCodecResult.Ok)
                        ?.value ?: continue
                if (nowMs >= env.expiresAtMs) continue
                val senderId = obj.optString("sender_id", "").takeIf { it.isNotBlank() } ?: continue
                val senderName = obj.optString("sender_name", "Friend")
                val avatarRef =
                    if (obj.isNull("avatar_ref")) null else obj.optString("avatar_ref", null)
                val poseId =
                    if (obj.isNull("mirror_pose_id")) null
                    else obj.optString("mirror_pose_id", null)
                out[env.broadcastId] =
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = senderId,
                        senderDisplayName = senderName,
                        senderAvatarRef = avatarRef,
                        senderMirrorPoseId = poseId,
                        envelope = env,
                        receivedAtMs = obj.optLong("received_at_ms", env.sentAtMs),
                        isSeen = obj.optBoolean("is_seen", false),
                    )
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        return out
    }

    private fun serializeKeepsakesJson(state: BroadcastsLocalState): JSONObject {
        val ledger = state.ritualKeepsakes
        val peersObj = JSONObject()
        for ((peerId, kindMap) in ledger.countsByPeer) {
            peersObj.put(
                peerId,
                JSONObject()
                    .put("morning", kindMap[GreetingRitualKind.MORNING] ?: 0)
                    .put("goodnight", kindMap[GreetingRitualKind.GOODNIGHT] ?: 0),
            )
        }
        return JSONObject().put("opted_in", ledger.optedIn).put("counts", peersObj)
    }

    private fun readKeepsakesJson(file: File): RitualKeepsakeLedger {
        if (!file.isFile) return RitualKeepsakeLedger()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val optedIn = root.optBoolean("opted_in", false)
            if (!optedIn) return RitualKeepsakeLedger(optedIn = false)
            val countsObj = root.optJSONObject("counts") ?: JSONObject()
            val map = LinkedHashMap<String, Map<GreetingRitualKind, Int>>()
            for (peerId in countsObj.keys()) {
                val p = countsObj.optJSONObject(peerId) ?: continue
                map[peerId] =
                    mapOf(
                        GreetingRitualKind.MORNING to p.optInt("morning", 0).coerceAtLeast(0),
                        GreetingRitualKind.GOODNIGHT to p.optInt("goodnight", 0).coerceAtLeast(0),
                    )
            }
            RitualKeepsakeLedger(optedIn = true, countsByPeer = map)
        } catch (_: Exception) {
            RitualKeepsakeLedger()
        }
    }

    private fun readCompletedRitualKeys(file: File): Set<String> {
        if (!file.isFile) return emptySet()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildSet {
                for (i in 0 until arr.length()) {
                    arr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun writeAtomicJson(target: File, json: JSONObject) {
        writeAtomicText(target, json.toString())
    }

    private fun writeAtomicText(target: File, content: String) {
        writeAtomicTextSync(target, content)
    }

    companion object {
        const val DIR_NAME = "broadcasts"
        const val PREFS_NAME = "broadcasts_widget_prefs"
        const val PREF_WIDGET_SNAPSHOT_KEY = "widget_broadcast_snapshot_v1"
        private const val KIND_PAYLOADS = "broadcast-payload"
        private const val KIND_KEEPSAKES = "ritual-keepsake"
        private const val KIND_WIDGET = "broadcast-widget-snapshot"
        private const val KIND_RITUAL_COMPLETION = "ritual-completion"

        private val registryLock = Any()
        private val diskWriteLock = Any()
        private val dirErasureEpochs = HashMap<String, AtomicLong>()
        private val liveStores = ArrayList<WeakReference<BroadcastsLocalStore>>()
        private val lastIncomingSyncMono = AtomicLong(0L)
        private val defaultPersistExecutor: Executor =
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "vipi-broadcasts-io").apply { isDaemon = true }
            }

        private fun dirKeyFor(noBackupFilesDir: File): String = runCatching {
            noBackupFilesDir.canonicalPath
        }
            .getOrElse { noBackupFilesDir.path }

        private fun erasureEpochFor(dirKey: String): Long =
            synchronized(diskWriteLock) {
                dirErasureEpochs.getOrPut(dirKey) { AtomicLong(0L) }.get()
            }

        private fun bumpErasureEpoch(dirKey: String) {
            synchronized(diskWriteLock) {
                dirErasureEpochs.getOrPut(dirKey) { AtomicLong(0L) }.incrementAndGet()
            }
        }

        private fun writeAtomicTextSync(target: File, content: String) {
            val dir = target.parentFile ?: return
            if (!dir.exists() && !dir.mkdirs()) return
            val tmp = File(dir, "${target.name}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                    out.fd.sync()
                }
                if (!tmp.renameTo(target)) {
                    target.writeText(content, Charsets.UTF_8)
                    tmp.delete()
                }
            } catch (_: Exception) {
                tmp.delete()
            }
        }

        private fun flushDefaultPersistExecutor(timeoutMs: Long = 2_000L) {
            val latch = CountDownLatch(1)
            defaultPersistExecutor.execute { latch.countDown() }
            runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
        }

        internal fun lastIncomingSyncMonoMs(): Long = lastIncomingSyncMono.get()

        internal fun markIncomingSyncCompleted() {
            lastIncomingSyncMono.set(System.nanoTime() / 1_000_000L)
        }

        internal fun resetIncomingSyncCooldown() {
            lastIncomingSyncMono.set(0L)
        }

        fun fromContext(
            context: Context,
            selfUserId: String = "self",
            selfDisplayName: String = "You",
            clockMs: () -> Long = System::currentTimeMillis,
        ): BroadcastsLocalStore {
            val appCtx = context.applicationContext
            return BroadcastsLocalStore(
                noBackupFilesDir = appCtx.noBackupFilesDir,
                prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
                selfUserId = selfUserId,
                selfDisplayName = selfDisplayName,
                clockMs = clockMs,
            )
        }

        private fun registerInstance(store: BroadcastsLocalStore) {
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.add(WeakReference(store))
            }
        }

        fun activeInstanceOrNull(): BroadcastsLocalStore? =
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.lastOrNull()?.get()
            }

        fun clearForAccountDeletion(context: Context) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            clearForAccountDeletion(appCtx.noBackupFilesDir, prefs)
            val dataDir = appCtx.filesDir?.parentFile
            if (dataDir != null) {
                val sharedPrefsXml = File(dataDir, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsXml.exists()) {
                    sharedPrefsXml.delete()
                }
            }
        }

        fun clearForAccountDeletion(noBackupFilesDir: File, prefs: SharedPreferences?) {
            resetIncomingSyncCooldown()
            val dirKey = dirKeyFor(noBackupFilesDir)
            bumpErasureEpoch(dirKey)
            val active =
                synchronized(registryLock) {
                    val list = liveStores.mapNotNull { it.get() }
                    liveStores.removeAll { it.get() == null }
                    list
                }
            var drainedAny = false
            for (store in active) {
                if (dirKeyFor(store.noBackupFilesDir) == dirKey) {
                    store.resetInMemoryForErasure()
                    store.flushPendingWrites()
                    drainedAny = true
                }
            }
            if (!drainedAny) {
                flushDefaultPersistExecutor()
            }
            synchronized(diskWriteLock) {
                if (prefs != null) {
                    val editor = prefs.edit()
                    editor.remove(PREF_WIDGET_SNAPSHOT_KEY)
                    for (kind in BroadcastsPolicy.LOCAL_VAULT_KINDS) {
                        editor.remove(kind)
                    }
                    editor.clear().commit()
                }
                val dir = File(noBackupFilesDir, DIR_NAME)
                if (dir.exists()) {
                    for (kind in BroadcastsPolicy.LOCAL_VAULT_KINDS) {
                        File(dir, "$kind.json").delete()
                    }
                    check(dir.deleteRecursively()) {
                        "BroadcastsLocalStore local cleanup incomplete"
                    }
                }
                bumpErasureEpoch(dirKey)
            }
        }
    }
}
