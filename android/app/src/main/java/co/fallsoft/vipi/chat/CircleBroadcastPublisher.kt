package co.fallsoft.vipi.chat

import co.fallsoft.vipi.broadcasts.BroadcastCodecResult
import co.fallsoft.vipi.broadcasts.BroadcastE2eeCodec
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastRecipientWireTarget
import co.fallsoft.vipi.broadcasts.BroadcastSendReceipt
import co.fallsoft.vipi.broadcasts.BroadcastWireItem
import co.fallsoft.vipi.broadcasts.BroadcastsApiClient
import co.fallsoft.vipi.broadcasts.BroadcastsApiException
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.PreparedBroadcastPublishRequest
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceClient
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Publishes and receives cross-platform E2EE Floor `+1` / Floor `0` personal-circle broadcasts via
 * `POST /v1/broadcasts`, `GET /v1/broadcasts`, and `POST /v1/broadcasts/ack`.
 *
 * Placed in `co.fallsoft.vipi.chat` to satisfy the 14-subsystem DAG (`chat -> broadcasts`, zero
 * `broadcasts -> chat` back-edge).
 */
internal object CircleBroadcastPublisher {
    private const val FOREGROUND_SYNC_COOLDOWN_MS = 15_000L

    private data class SyncContext(
        val device: DeviceCredential,
        val core: MessagingCore,
        val apiClient: BroadcastsApiClient,
        val certNowMs: Long,
        val blockedSnapshot: Set<UUID>,
        val recoverySnapshot: Set<UUID>,
        val contactsSnapshot: Map<UUID, ChatProfile>,
    )

    suspend fun publish(
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        selfId: String,
        selfName: String,
        content: BroadcastInnerContent,
        audienceSubsetId: String = "circle.close",
        circleSlot: Int = 0,
        keyEpoch: Int = 1,
        ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
        apiClientOverride: BroadcastsApiClient? = null,
        clockMs: () -> Long = System::currentTimeMillis,
    ): BroadcastSendReceipt? {
        val nowMs = clockMs()
        val eligiblePeers = eligibleCirclePeers(chat)
        if (eligiblePeers.isEmpty()) {
            store.recordSyncError(null)
            ingestLocalOnly(
                store = store,
                selfId = selfId,
                selfName = selfName,
                content = content,
                audienceSubsetId = audienceSubsetId,
                keyEpoch = keyEpoch,
                ttlSeconds = ttlSeconds,
                nowMs = nowMs,
            )
            return null
        }
        val device = chat?.eventDevice()
        val core = chat?.sessionCore
        val apiClient = apiClientOverride ?: createApiClient(chat)
        if (chat == null || device == null || core == null || apiClient == null) {
            store.recordSyncError("broadcast_device_unavailable")
            return null
        }
        val clampedTtl = BroadcastsPolicy.clampTtlSeconds(ttlSeconds)
        if (clampedTtl == null) {
            store.recordSyncError("invalid_broadcast_ttl")
            return null
        }
        val validEnv =
            buildValidatedEnvelope(content, audienceSubsetId, keyEpoch, clampedTtl, nowMs)
        if (validEnv is BroadcastCodecResult.Err) {
            store.recordSyncError(validEnv.errorCode)
            return null
        }
        val envelope = (validEnv as BroadcastCodecResult.Ok).value
        val keyBytes = BroadcastE2eeCodec.generateKey()
        val ciphertext =
            BroadcastE2eeCodec.encryptBytes(
                plaintextUtf8 = BroadcastsInnerCodec.encodeInnerEnvelopeJson(envelope),
                broadcastId = envelope.broadcastId,
                keyBytes = keyBytes,
            )
        val headerBytes =
            BroadcastE2eeCodec.encodeHeaderJson(
                    broadcastId = envelope.broadcastId,
                    keyBytes = keyBytes,
                    senderName = selfName,
                )
                .toByteArray(Charsets.UTF_8)
        val recipients =
            sealRecipientsOrRecordError(store, chat, core, eligiblePeers, headerBytes, nowMs)
                ?: return null
        val canonicalSelfId = chat.profile?.id?.toString()?.lowercase(Locale.ROOT) ?: selfId
        val mediaBlobId = resolveBroadcastMediaBlobId(envelope.content)
        return sendPreparedBroadcast(
            store = store,
            request =
                PreparedBroadcastPublishRequest(
                    envelope = envelope,
                    ciphertext = ciphertext,
                    recipients = recipients,
                    apiClient = apiClient,
                    device = device,
                    audienceSubsetId = audienceSubsetId,
                    circleSlot = circleSlot,
                    ttlSeconds = clampedTtl,
                    mediaBlobId = mediaBlobId,
                    nowMs = nowMs,
                    selfUserIdOverride = canonicalSelfId,
                    selfDisplayNameOverride = selfName,
                ),
        )
    }

    /**
     * Pulls pending broadcasts from `GET /v1/broadcasts`, authenticates per-recipient
     * `sealed_header`s via Signal `SealedSender`, decrypts `VB1\0` AES-256-GCM envelopes, and ACKs
     * consumed items. Respects a 15-second cooldown unless [force] is `true`.
     */
    suspend fun syncIncoming(
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        force: Boolean = false,
        apiClientOverride: BroadcastsApiClient? = null,
        clockMs: () -> Long = System::currentTimeMillis,
    ): Int {
        val ctx = buildSyncContext(chat, apiClientOverride) ?: return 0
        if (isSyncThrottled(force)) return 0
        return try {
            val nowMs = clockMs()
            val wireItems = ctx.apiClient.fetchAllPendingBroadcasts(device = ctx.device)
            BroadcastsLocalStore.markIncomingSyncCompleted()
            val (decryptedRecords, ackCandidates) = decryptWireBatch(wireItems, nowMs, ctx)
            val ingestedCount =
                ingestAndAckBroadcasts(store, ctx, decryptedRecords, ackCandidates, nowMs)
            store.recordSyncError(null)
            ingestedCount
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (apiErr: BroadcastsApiException) {
            store.recordSyncError(apiErr.code)
            0
        } catch (_: Exception) {
            0
        }
    }

    internal fun resolveBroadcastMediaBlobId(content: BroadcastInnerContent): String? =
        when (content) {
            is BroadcastInnerContent.VoicePostcard -> content.mediaBlobId
            is BroadcastInnerContent.CircleMoment -> content.mediaBlobId
            else -> null
        }

    private fun buildSyncContext(
        chat: ChatSession?,
        apiClientOverride: BroadcastsApiClient?,
    ): SyncContext? {
        if (chat == null || !chat.ready || chat.isSessionClosed || chat.isGuest) return null
        if (chat.needsReauthentication || chat.needsDeviceRecovery) return null
        val device = chat.eventDevice() ?: return null
        val core = chat.sessionCore ?: return null
        val apiClient = apiClientOverride ?: createApiClient(chat) ?: return null
        return SyncContext(
            device = device,
            core = core,
            apiClient = apiClient,
            certNowMs = chat.certValidationNowMs,
            blockedSnapshot = chat.blockedPeers,
            recoverySnapshot = chat.peersNeedingRecovery,
            contactsSnapshot = chat.contacts,
        )
    }

    private fun isSyncThrottled(force: Boolean): Boolean {
        if (force) return false
        val monoNow = System.nanoTime() / 1_000_000L
        val last = BroadcastsLocalStore.lastIncomingSyncMonoMs()
        return last > 0L && monoNow - last < FOREGROUND_SYNC_COOLDOWN_MS
    }

    private suspend fun decryptWireBatch(
        wireItems: List<BroadcastWireItem>,
        nowMs: Long,
        ctx: SyncContext,
    ): Pair<List<DecryptedBroadcastRecord>, List<String>> =
        withContext(Dispatchers.IO) {
            val decryptedRecords = ArrayList<DecryptedBroadcastRecord>(wireItems.size)
            val ackCandidates = ArrayList<String>(wireItems.size)
            for (item in wireItems) {
                if (nowMs >= item.expiresAtMs) {
                    ackCandidates.add(item.broadcastId)
                    continue
                }
                val decrypted =
                    decryptWireItem(
                        item = item,
                        receivedAtMs = nowMs,
                        core = ctx.core,
                        certNowMs = ctx.certNowMs,
                        isBlocked = { peer ->
                            peer in ctx.blockedSnapshot || peer in ctx.recoverySnapshot
                        },
                        resolveDisplayName = { peer ->
                            resolveProfileName(ctx.contactsSnapshot[peer])
                        },
                    )
                if (decrypted != null) {
                    decryptedRecords.add(decrypted)
                    ackCandidates.add(item.broadcastId)
                }
            }
            decryptedRecords to ackCandidates
        }

    private suspend fun ingestAndAckBroadcasts(
        store: BroadcastsLocalStore,
        ctx: SyncContext,
        records: List<DecryptedBroadcastRecord>,
        ackCandidates: List<String>,
        nowMs: Long,
    ): Int {
        var ingestedCount = 0
        store.purgeExpired(nowMs)
        for (record in records) {
            if (store.ingestDecryptedRecord(record, nowMs)) {
                ingestedCount++
            }
        }
        for (chunk in ackCandidates.chunked(BroadcastsPolicy.MAX_ACK_BATCH)) {
            ctx.apiClient.ackBroadcasts(chunk, ctx.device)
        }
        return ingestedCount
    }

    private fun resolveProfileName(profile: ChatProfile?): String? = profile?.let {
        it.displayName.ifBlank { it.username }
    }

    internal fun decryptWireItem(
        item: BroadcastWireItem,
        receivedAtMs: Long,
        core: MessagingCore,
        certNowMs: Long = receivedAtMs,
        isBlocked: (UUID) -> Boolean = { false },
        resolveDisplayName: (UUID) -> String? = { null },
    ): DecryptedBroadcastRecord? {
        val sealedHeader = item.sealedHeader ?: return null
        if (sealedHeader.isEmpty()) return null
        val (authenticatedSender, headerBytes) =
            core.decryptOpaqueSealed(
                ciphertext = sealedHeader,
                now = receivedAtMs,
                isBlocked = isBlocked,
                stampedAtMs = item.createdAtMs,
                certNow = certNowMs,
            ) ?: return null
        if (isBlocked(authenticatedSender)) return null
        val headerJson =
            try {
                headerBytes.toString(Charsets.UTF_8)
            } catch (_: Exception) {
                return null
            }
        val header =
            BroadcastE2eeCodec.decodeHeaderJson(headerJson, item.broadcastId) ?: return null
        val envelopeJson =
            BroadcastE2eeCodec.decryptBytes(item.ciphertext, item.broadcastId, header.keyBytes)
                ?: return null
        val envelope =
            (BroadcastsInnerCodec.decodeInnerEnvelopeJson(envelopeJson) as? BroadcastCodecResult.Ok)
                ?.value ?: return null
        if (!envelope.broadcastId.equals(item.broadcastId, ignoreCase = true)) {
            return null
        }
        val displayName =
            resolveDisplayName(authenticatedSender)?.takeIf { it.isNotBlank() }
                ?: header.senderName
                ?: "Friend"
        return DecryptedBroadcastRecord(
            authenticatedSenderId = authenticatedSender.toString().lowercase(Locale.ROOT),
            senderDisplayName = displayName,
            envelope = envelope,
            receivedAtMs = receivedAtMs,
            isSeen = false,
        )
    }

    internal fun resetSyncCooldown() {
        BroadcastsLocalStore.resetIncomingSyncCooldown()
    }

    private fun buildValidatedEnvelope(
        content: BroadcastInnerContent,
        audienceSubsetId: String,
        keyEpoch: Int,
        clampedTtl: Int,
        nowMs: Long,
    ): BroadcastCodecResult<BroadcastInnerEnvelope> {
        val envelope =
            BroadcastInnerEnvelope(
                broadcastId = UUID.randomUUID().toString().lowercase(Locale.ROOT),
                sentAtMs = nowMs,
                expiresAtMs = nowMs + clampedTtl * 1_000L,
                audienceSubsetId = audienceSubsetId,
                keyEpoch = keyEpoch,
                content = content,
            )
        return BroadcastsInnerCodec.validateEnvelope(envelope)
    }

    private suspend fun sealRecipientsOrRecordError(
        store: BroadcastsLocalStore,
        chat: ChatSession,
        core: MessagingCore,
        eligiblePeers: List<UUID>,
        headerBytes: ByteArray,
        nowMs: Long,
    ): List<BroadcastRecipientWireTarget>? {
        val recipients =
            try {
                wrapRecipientTargets(chat, core, eligiblePeers, headerBytes, nowMs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                store.recordSyncError(err.javaClass.simpleName)
                return null
            }
        if (recipients.isEmpty()) {
            store.recordSyncError("broadcast_recipients_unsealable")
            return null
        }
        return recipients
    }

    private suspend fun sendPreparedBroadcast(
        store: BroadcastsLocalStore,
        request: PreparedBroadcastPublishRequest,
    ): BroadcastSendReceipt? =
        try {
            store.publishPreparedBroadcast(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (apiErr: BroadcastsApiException) {
            store.recordSyncError(apiErr.code)
            null
        } catch (ioErr: Exception) {
            store.recordSyncError(ioErr.javaClass.simpleName)
            null
        }

    private fun createApiClient(chat: ChatSession?): BroadcastsApiClient? {
        val serviceClient = chat?.sessionApi as? ServiceClient ?: return null
        return BroadcastsApiClient(
            tokenProvider = { rejected ->
                serviceClient.authentication.accessToken(chat.userID, rejected)
            },
            endpoint = serviceClient.bootstrapEndpointUrl,
        )
    }

    private fun eligibleCirclePeers(chat: ChatSession?): List<UUID> {
        if (chat == null) return emptyList()
        val selfUuid = chat.profile?.id
        val blocked = chat.blockedPeers
        val recovery = chat.peersNeedingRecovery
        return chat.acceptedPeers.filter { peer ->
            peer != selfUuid && peer !in blocked && peer !in recovery
        }
    }

    private suspend fun wrapRecipientTargets(
        chat: ChatSession,
        core: MessagingCore,
        eligiblePeers: List<UUID>,
        headerBytes: ByteArray,
        nowMs: Long,
    ): List<BroadcastRecipientWireTarget> {
        val vault = chat.sessionVault ?: return emptyList()
        chat.ensureSenderCertificateFor(core)
        val targets = ArrayList<BroadcastRecipientWireTarget>(eligiblePeers.size)
        for (peer in eligiblePeers) {
            if (chat.contacts[peer]?.isGuest == true) continue
            val sessionReady = suspendRunCatching { chat.establishPeerSession(peer) }.isSuccess
            if (!sessionReady) continue
            val wrapped =
                withContext(Dispatchers.IO) {
                    val peerKey = peer.toString()
                    val rawDevice =
                        vault.transaction {
                            vault.get("peer-device", peerKey)?.toString(Charsets.UTF_8)
                        } ?: return@withContext null
                    val deviceUuid =
                        suspendRunCatching { UUID.fromString(rawDevice) }.getOrNull()
                            ?: return@withContext null
                    val sealed =
                        core.encryptOpaqueSealed(
                            plaintext = headerBytes,
                            peer = peer,
                            now = nowMs,
                            certNow = chat.certValidationNowMs,
                        ) ?: return@withContext null
                    if (
                        sealed.size !in
                            BroadcastsPolicy.MIN_SEALED_HEADER_BYTES..BroadcastsPolicy
                                    .MAX_SEALED_HEADER_BYTES
                    ) {
                        return@withContext null
                    }
                    BroadcastRecipientWireTarget(
                        recipientId = peer.toString().lowercase(Locale.ROOT),
                        recipientDeviceId = deviceUuid.toString().lowercase(Locale.ROOT),
                        sealedHeader = sealed,
                    )
                }
            if (wrapped != null) {
                targets.add(wrapped)
            }
        }
        return targets
    }

    internal fun ingestLocalOnly(
        store: BroadcastsLocalStore,
        selfId: String,
        selfName: String,
        content: BroadcastInnerContent,
        audienceSubsetId: String = "circle.close",
        keyEpoch: Int = 1,
        ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val envelope =
            BroadcastInnerEnvelope(
                broadcastId = UUID.randomUUID().toString().lowercase(Locale.ROOT),
                sentAtMs = nowMs,
                expiresAtMs = nowMs + ttlSeconds * 1_000L,
                audienceSubsetId = audienceSubsetId,
                keyEpoch = keyEpoch,
                content = content,
            )
        store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId = selfId,
                senderDisplayName = selfName,
                envelope = envelope,
                receivedAtMs = nowMs,
                isSeen = true,
            ),
            nowMs = nowMs,
        )
    }
}
