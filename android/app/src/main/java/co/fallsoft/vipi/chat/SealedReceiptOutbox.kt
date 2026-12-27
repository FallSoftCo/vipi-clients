package co.fallsoft.vipi.chat

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class SealedPeerDrainResult(
    val completed: Boolean,
    val rateLimited: Boolean,
)

internal enum class SealedReceiptSendResult {
    SENT,
    TERMINAL_DROPPED,
    RATE_LIMITED,
    TRANSIENT_FAILED,
    UNAVAILABLE,
}

internal data class EncryptedSealedReceipt(
    val sendJson: JSONObject,
    val certExpiresMs: Long,
)

internal data class CachedSealedReceipt(
    val cacheKey: String,
    val ids: List<UUID>,
    val sendJson: JSONObject,
    val createdAtMs: Long,
    val certExpiresMs: Long,
)

/**
 * Durable sealed-receipt envelope cache & terminal-status dispatcher.
 *
 * Security & ratchet invariant: Once a `"delivery"` or `"read"` sealed receipt is encrypted via
 * Signal `SessionCipher`, its exact wire payload and `SenderCertificate` expiry are persisted under
 * [KIND_CACHE] in the same SQLite transaction so transient retries (`5xx`/offline/`429`) resend the
 * identical ciphertext without advancing the Double Ratchet sending chain, while invalidating
 * cleanly once the embedded sender certificate expires.
 */
internal object SealedReceiptOutbox {
    internal const val KIND_CACHE = "sealed-receipt-envelope"
    internal val PERMANENT_HTTP_STATUSES = setOf(400, 403, 404, 409, 410)

    internal fun cacheKey(kind: String, peer: UUID): String =
        "$kind/${peer.toString().lowercase(Locale.ROOT)}"

    internal fun prepareOrReuse(
        vault: VaultStore,
        kind: String,
        peer: UUID,
        ids: List<UUID>,
        nowMs: Long,
        certNowMs: Long = nowMs,
        encryptInTransaction: (List<UUID>) -> EncryptedSealedReceipt?,
    ): CachedSealedReceipt? {
        if (ids.isEmpty() || kind !in setOf("delivery", "read")) return null
        val key = cacheKey(kind, peer)
        val pendingSet = ids.toSet()
        return vault.transaction {
            val currentDevice = vault.get("peer-device", peer.toString())?.toString(Charsets.UTF_8)
            val existing = loadCachedInTransaction(vault, key)
            if (existing != null) {
                val expired = nowMs >= existing.createdAtMs + MessageJournal.TTL
                // Legacy entries missing cert_expires_ms decode as 0L and re-encrypt cleanly.
                val certExpired = certNowMs >= existing.certExpiresMs
                val deviceMatches =
                    currentDevice != null &&
                        existing.recipientDevice.equals(currentDevice, ignoreCase = true)
                val intersects = existing.ids.any { it in pendingSet }
                if (!expired && !certExpired && deviceMatches && intersects) {
                    return@transaction CachedSealedReceipt(
                        cacheKey = key,
                        ids = existing.ids,
                        sendJson = existing.sendJson,
                        createdAtMs = existing.createdAtMs,
                        certExpiresMs = existing.certExpiresMs,
                    )
                }
                vault.remove(KIND_CACHE, key)
            }
            val fresh = encryptInTransaction(ids) ?: return@transaction null
            val recipientDevice =
                fresh.sendJson.optString("recipient_device_id", currentDevice ?: "")
            val record =
                JSONObject()
                    .put("peer", peer.toString().lowercase(Locale.ROOT))
                    .put("kind", kind)
                    .put("recipient_device", recipientDevice)
                    .put("created_at_ms", nowMs)
                    .put("cert_expires_ms", fresh.certExpiresMs)
                    .put("ids", JSONArray(ids.map(UUID::toString)))
                    .put("send_json", fresh.sendJson)
            vault.put(KIND_CACHE, key, record.toString().toByteArray(Charsets.UTF_8))
            CachedSealedReceipt(
                cacheKey = key,
                ids = ids,
                sendJson = fresh.sendJson,
                createdAtMs = nowMs,
                certExpiresMs = fresh.certExpiresMs,
            )
        }
    }

    internal suspend fun sendBatch(
        vault: VaultStore,
        core: MessagingCore,
        kind: String,
        peer: UUID,
        ids: List<UUID>,
        nowMs: Long,
        certNowMs: Long,
        post: suspend (JSONObject) -> JSONObject,
        onAcknowledge: suspend (List<UUID>) -> Unit,
        onMarkPeerRecoveryNeeded: (UUID) -> Unit,
        onRecordStorageFault: (Throwable) -> Boolean,
    ): SealedReceiptSendResult =
        sendBatchWithEncryptor(
            vault = vault,
            kind = kind,
            peer = peer,
            ids = ids,
            nowMs = nowMs,
            certNowMs = certNowMs,
            encryptInTransaction = { batchIds ->
                core
                    .queueSealedReceiptInTransaction(
                        ids = batchIds,
                        kind = kind,
                        peer = peer,
                        now = nowMs,
                        certNow = certNowMs,
                    )
                    ?.let { prepared ->
                        EncryptedSealedReceipt(
                            sendJson = prepared.routed.sendJSON(),
                            certExpiresMs = prepared.certExpiresMs,
                        )
                    }
            },
            post = post,
            onAcknowledge = onAcknowledge,
            onMarkPeerRecoveryNeeded = onMarkPeerRecoveryNeeded,
            onRecordStorageFault = onRecordStorageFault,
        )

    internal suspend fun sendBatchWithEncryptor(
        vault: VaultStore,
        kind: String,
        peer: UUID,
        ids: List<UUID>,
        nowMs: Long,
        certNowMs: Long = nowMs,
        encryptInTransaction: (List<UUID>) -> EncryptedSealedReceipt?,
        post: suspend (JSONObject) -> JSONObject,
        onAcknowledge: suspend (List<UUID>) -> Unit,
        onMarkPeerRecoveryNeeded: (UUID) -> Unit,
        onRecordStorageFault: (Throwable) -> Boolean,
    ): SealedReceiptSendResult {
        val prepared =
            try {
                withContext(Dispatchers.IO) {
                    prepareOrReuse(vault, kind, peer, ids, nowMs, certNowMs, encryptInTransaction)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (onRecordStorageFault(error)) throw error
                return SealedReceiptSendResult.UNAVAILABLE
            } ?: return SealedReceiptSendResult.UNAVAILABLE
        return try {
            post(prepared.sendJson)
            withContext(Dispatchers.IO) { removeCached(vault, prepared.cacheKey) }
            onAcknowledge(prepared.ids)
            SealedReceiptSendResult.SENT
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (auth: Authentication.SignInRequired) {
            throw auth
        } catch (error: ServiceFailure) {
            if (isSessionFatalSendFailure(error)) throw error
            if (error.status == 429) return SealedReceiptSendResult.RATE_LIMITED
            if (shouldMarkPeerRecovery(error)) onMarkPeerRecoveryNeeded(peer)
            if (error.status in PERMANENT_HTTP_STATUSES) {
                withContext(Dispatchers.IO) { removeCached(vault, prepared.cacheKey) }
                onAcknowledge(prepared.ids)
                SealedReceiptSendResult.TERMINAL_DROPPED
            } else {
                SealedReceiptSendResult.TRANSIENT_FAILED
            }
        } catch (error: Exception) {
            if (onRecordStorageFault(error)) throw error
            SealedReceiptSendResult.TRANSIENT_FAILED
        }
    }

    internal suspend fun drainPeerDeliveryReceipts(
        vault: VaultStore,
        peer: UUID,
        ids: List<UUID>,
        isPeerBlockedOrNeedsRecovery: () -> Boolean,
        sendAttempt: suspend (List<UUID>, (List<UUID>) -> Unit) -> SealedReceiptSendResult,
        removePendingIds: suspend (List<UUID>) -> Unit,
    ): Boolean =
        drainPeerDeliveryReceiptsWithOutcome(
                vault = vault,
                peer = peer,
                ids = ids,
                isPeerBlockedOrNeedsRecovery = isPeerBlockedOrNeedsRecovery,
                sendAttempt = sendAttempt,
                removePendingIds = removePendingIds,
            )
            .rateLimited

    internal suspend fun drainPeerDeliveryReceiptsWithOutcome(
        vault: VaultStore,
        peer: UUID,
        ids: List<UUID>,
        isPeerBlockedOrNeedsRecovery: () -> Boolean,
        sendAttempt: suspend (List<UUID>, (List<UUID>) -> Unit) -> SealedReceiptSendResult,
        removePendingIds: suspend (List<UUID>) -> Unit,
    ): SealedPeerDrainResult {
        val remaining = ids.toMutableList()
        var attempts = 0
        while (remaining.isNotEmpty() && attempts < 4) {
            if (isPeerBlockedOrNeedsRecovery()) {
                withContext(Dispatchers.IO) {
                    vault.transaction { purgePeerInTransaction(vault, peer) }
                }
                removePendingIds(remaining.toList())
                return SealedPeerDrainResult(completed = true, rateLimited = false)
            }
            attempts++
            val outcome =
                sendAttempt(remaining.toList()) { ackIds -> remaining.removeAll(ackIds.toSet()) }
            if (outcome == SealedReceiptSendResult.RATE_LIMITED) {
                return SealedPeerDrainResult(completed = false, rateLimited = true)
            }
            if (
                outcome == SealedReceiptSendResult.TRANSIENT_FAILED ||
                    outcome == SealedReceiptSendResult.UNAVAILABLE
            ) {
                return SealedPeerDrainResult(completed = false, rateLimited = false)
            }
        }
        return SealedPeerDrainResult(completed = remaining.isEmpty(), rateLimited = false)
    }

    internal const val MAX_BATCH_RECEIPT_IDS = 64
    private val TERMINAL_RECEIPT_STATES =
        setOf("delivered", "expired", "unavailable", "identity_changed")

    /**
     * Acknowledges server-queued message receipts via `POST /v1/messages/receipts` (1..64 UUIDs),
     * falling back cleanly to single `POST /v1/messages/{id}/receipt` if an older server returns
     * HTTP `404`.
     */
    internal suspend fun acknowledgeBatchIds(
        pendingIds: List<UUID>,
        postBatch: suspend (JSONObject) -> JSONObject,
        postSingle: suspend (UUID) -> JSONObject,
        onAccepted: suspend (UUID) -> Unit,
        onRecordStorageFault: (Throwable) -> Boolean = { false },
    ): Boolean {
        if (pendingIds.isEmpty()) return true
        for (chunk in pendingIds.chunked(MAX_BATCH_RECEIPT_IDS)) {
            val batchBody = JSONObject().put("message_ids", JSONArray(chunk.map(UUID::toString)))
            val fallbackToSingle =
                try {
                    val response = postBatch(batchBody)
                    val ackArray = response.optJSONArray("acknowledged_ids") ?: JSONArray()
                    val chunkSet = chunk.toSet()
                    val ackIds = LinkedHashSet<UUID>()
                    for (idx in 0 until ackArray.length()) {
                        val raw = ackArray.optString(idx, "")
                        val parsed =
                            try {
                                if (raw.isEmpty()) null else UUID.fromString(raw)
                            } catch (_: IllegalArgumentException) {
                                null
                            }
                        if (parsed != null && parsed in chunkSet) ackIds.add(parsed)
                    }
                    for (id in ackIds) onAccepted(id)
                    if (ackIds.size < chunk.size) return false
                    false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (auth: Authentication.SignInRequired) {
                    throw auth
                } catch (error: ServiceFailure) {
                    if (isSessionFatalSendFailure(error)) throw error
                    if (error.status == 404) true else return false
                } catch (error: Exception) {
                    onRecordStorageFault(error)
                    return false
                }
            if (fallbackToSingle) {
                if (
                    !acknowledgeSingleFallback(chunk, postSingle, onAccepted, onRecordStorageFault)
                ) {
                    return false
                }
            }
        }
        return true
    }

    private suspend fun acknowledgeSingleFallback(
        ids: List<UUID>,
        postSingle: suspend (UUID) -> JSONObject,
        onAccepted: suspend (UUID) -> Unit,
        onRecordStorageFault: (Throwable) -> Boolean,
    ): Boolean {
        for (id in ids) {
            try {
                val state = postSingle(id).getString("state")
                if (state in TERMINAL_RECEIPT_STATES) onAccepted(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (auth: Authentication.SignInRequired) {
                throw auth
            } catch (error: ServiceFailure) {
                if (isSessionFatalSendFailure(error)) throw error
                if (error.status in PERMANENT_HTTP_STATUSES) {
                    onAccepted(id)
                    continue
                }
                return false
            } catch (error: Exception) {
                onRecordStorageFault(error)
                return false
            }
        }
        return true
    }

    internal fun shouldMarkPeerRecovery(error: ServiceFailure): Boolean =
        error.code == "recipient_identity_changed" ||
            (error.status == 409 && error.code != "message_id_conflict")

    internal fun removeCached(vault: VaultStore, key: String) {
        vault.transaction { vault.remove(KIND_CACHE, key) }
    }

    internal fun purgePeerInTransaction(vault: VaultStore, peer: UUID) {
        val peerLower = peer.toString().lowercase(Locale.ROOT)
        for (kind in listOf("delivery", "read")) {
            vault.remove(KIND_CACHE, "$kind/$peerLower")
        }
    }

    private data class StoredCachedReceipt(
        val ids: List<UUID>,
        val recipientDevice: String,
        val createdAtMs: Long,
        val certExpiresMs: Long,
        val sendJson: JSONObject,
    )

    private fun loadCachedInTransaction(vault: VaultStore, key: String): StoredCachedReceipt? {
        val raw = vault.get(KIND_CACHE, key) ?: return null
        return runCatching {
            val obj = JSONObject(raw.toString(Charsets.UTF_8))
            val idsJson = obj.getJSONArray("ids")
            val ids = (0 until idsJson.length()).map { UUID.fromString(idsJson.getString(it)) }
            if (ids.isEmpty()) return null
            StoredCachedReceipt(
                ids = ids,
                recipientDevice = obj.optString("recipient_device", ""),
                createdAtMs = obj.getLong("created_at_ms"),
                certExpiresMs = obj.optLong("cert_expires_ms", 0L),
                sendJson = obj.getJSONObject("send_json"),
            )
        }
            .getOrNull()
    }
}
