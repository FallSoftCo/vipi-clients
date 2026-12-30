package co.fallsoft.vipi.transport

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.auth.Authentication
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.ByteString
import org.json.JSONObject

/** Foreground wakeups only. Message contents still use the authenticated durable inbox. */
internal class ForegroundInboxEvents(
    private val scope: CoroutineScope,
    private val accessToken: suspend (rejected: String?) -> String,
    private val device: () -> DeviceCredential?,
    private val synchronize: suspend () -> Unit,
    endpoint: String = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
    private val sockets: WebSocket.Factory = VipiHttpClients.eventsClient,
    private val retryPause: suspend (Long) -> Unit = { delay(it) },
    private val onDeviceRevoked: () -> Unit = {},
    private val verifyDeviceRevoked: (suspend () -> Boolean)? = null,
    private val onTyping: (java.util.UUID, Boolean) -> Unit = { _, _ -> },
    private val onReceipts: (java.util.UUID) -> Unit = {},
    private val onConnected: () -> Unit = {},
    private val assertMainThread: () -> Unit = {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
    },
    private val randomLong: (Long, Long) -> Long = { from, until -> Random.nextLong(from, until) },
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val onGroupChanged: (java.util.UUID, Long, Int) -> Unit = { _, _, _ -> },
    private val onSkdmRequested: (java.util.UUID, java.util.UUID, java.util.UUID) -> Unit =
        { _, _, _ ->
        },
    private val onGroupInvitationsChanged: (Long) -> Unit = {},
    private val onHello: (Long?) -> Unit = {},
    private val onDeliveryStatus: (java.util.UUID, String, Long?) -> Unit = { _, _, _ -> },
    private val onRefreshHomeCell: (suspend () -> Unit)? = null,
) : AutoCloseable {
    private val bootstrapEndpointUrl: String = endpoint
    private val useDynamicHomeCell: Boolean = endpoint == CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
    private val base =
        endpoint.toHttpUrl().also {
            require(
                it.encodedPath == "/" &&
                    it.query == null &&
                    it.fragment == null &&
                    it.username.isEmpty() &&
                    it.password.isEmpty()
            )
            require(
                it.isHttps || (BuildConfig.DEBUG && it.scheme == "http" && it.host == "127.0.0.1")
            )
        }
    private val lifecycleLock = Any()
    @Volatile private var job: Job? = null
    @Volatile private var started = false
    @Volatile private var generation = 0L
    @Volatile private var connectedBaseUrl: HttpUrl? = null
    @Volatile private var lastCellRefreshMs: Long? = null
    private var removeCellListener: (() -> Unit)? = null

    private fun activeBaseUrl(): HttpUrl =
        if (useDynamicHomeCell) CellRoutingStore.effectiveApiHttpUrl(bootstrapEndpointUrl) else base

    private fun registerCellChangeListenerIfNeeded() {
        if (!useDynamicHomeCell || removeCellListener != null) return
        removeCellListener = CellRoutingStore.addChangeListener {
            scope.launch { reconnectIfEndpointChanged() }
        }
    }

    fun start() {
        assertMainThread()
        synchronized(lifecycleLock) {
            started = true
            registerCellChangeListenerIfNeeded()
            if (job?.isActive == true) return
            val thisGen = ++generation
            job = launchLoopLocked(thisGen)
        }
    }

    private fun isGenerationActive(thisGen: Long): Boolean = started && generation == thisGen

    private suspend fun drainInboxSignals(signals: Channel<Unit>) {
        for (signal in signals) {
            for (attempt in 0..2) {
                try {
                    synchronize()
                    break
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // A transient inbox failure must not discard its only wakeup.
                    // The ordinary inbox path owns the user-visible error state.
                    if (attempt < 2) delay(1000L shl attempt)
                }
            }
        }
    }

    private suspend fun resolveDeviceRevoked(): Boolean =
        try {
            if (verifyDeviceRevoked != null) verifyDeviceRevoked()
            else {
                synchronize()
                false
            }
        } catch (error: CancellationException) {
            throw error
        } catch (failure: ServiceFailure) {
            failure.code == "device_revoked"
        } catch (_: Exception) {
            false
        }

    private suspend fun nextLoopToken(rejected: String?): String? =
        try {
            accessToken(rejected)
        } catch (_: Authentication.SignInRequired) {
            null
        } catch (error: CancellationException) {
            throw error
        }

    private suspend fun maybeRefreshHomeCell(
        code: Int,
        openedForMs: Long,
        wasPinned: Boolean,
    ): Boolean {
        val refresher = onRefreshHomeCell ?: return false
        if (!useDynamicHomeCell || !shouldRefreshHomeCell(code, openedForMs, wasPinned)) {
            return false
        }
        val now = clockMs()
        val previous = lastCellRefreshMs
        if (previous != null && now >= previous && now - previous < CELL_REFRESH_THROTTLE_MS) {
            return false
        }
        lastCellRefreshMs = now
        return try {
            refresher()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort refresh; normal reconnect backoff handles transient failures.
            false
        }
    }

    internal fun recordConnectedBase(thisGen: Long): HttpUrl? =
        synchronized(lifecycleLock) {
            if (!isGenerationActive(thisGen)) return@synchronized null
            val currentBase = activeBaseUrl()
            connectedBaseUrl = currentBase
            currentBase
        }

    private fun launchLoopLocked(thisGen: Long): Job = scope.launch {
        coroutineScope {
            val signals = Channel<Unit>(Channel.CONFLATED)
            val receiver = launch { drainInboxSignals(signals) }
            var rejected: String? = null
            var failures = 0
            try {
                while (isActive && isGenerationActive(thisGen)) {
                    val currentDevice = device() ?: break
                    val token =
                        try {
                            nextLoopToken(rejected) ?: break
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failures = (failures + 1).coerceAtMost(6)
                            retryPause(backoff(failures, randomLong))
                            continue
                        }
                    if (!isActive || !isGenerationActive(thisGen)) break
                    rejected = null
                    val currentBase = recordConnectedBase(thisGen) ?: break
                    val wasPinned =
                        useDynamicHomeCell &&
                            (currentBase != base ||
                                CellRoutingStore.getActivePinnedUrl(bootstrapEndpointUrl) != null)
                    val ended =
                        connection(
                            buildEventsRequest(currentBase, token, currentDevice),
                            signals,
                            thisGen,
                        )
                    if (!isActive || !isGenerationActive(thisGen)) break
                    maybeRefreshHomeCell(ended.code, ended.openedForMs, wasPinned)
                    if (!isActive || !isGenerationActive(thisGen)) break
                    if (useDynamicHomeCell && activeBaseUrl() != currentBase) {
                        failures = 0
                        continue
                    }
                    val closeAction = classifyCloseCode(ended.code)
                    if (closeAction == CloseAction.VERIFY_DEVICE_REVOKED) {
                        if (resolveDeviceRevoked()) {
                            onDeviceRevoked()
                            break
                        }
                        if (device() == null) break
                    }
                    if (closeAction == CloseAction.STOP_TERMINAL) break
                    if (closeAction == CloseAction.REFRESH_TOKEN_OR_STOP) rejected = token
                    val healthyDisconnect = ended.openedForMs >= HEALTHY_SESSION_MS
                    failures = if (healthyDisconnect) 0 else (failures + 1).coerceAtMost(6)
                    retryPause(
                        reconnectDelayMs(
                            failures,
                            healthyDisconnect,
                            ended.retryAfterMs,
                            randomLong,
                        )
                    )
                }
            } finally {
                signals.close()
                receiver.cancelAndJoin()
            }
        }
    }

    private suspend fun connection(
        request: Request,
        signals: Channel<Unit>,
        thisGen: Long,
    ): End {
        val done = CompletableDeferred<End>()
        var openedAt = 0L
        fun finish(code: Int, retryAfterMs: Long? = null) {
            done.complete(
                End(
                    code = code,
                    openedForMs =
                        if (openedAt == 0L) 0 else (clockMs() - openedAt).coerceAtLeast(0L),
                    retryAfterMs = retryAfterMs,
                )
            )
        }
        val socket =
            sockets.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        openedAt = clockMs()
                        if (done.isActive && started && generation == thisGen) {
                            signals.trySend(Unit)
                            scope.launch {
                                if (
                                    done.isActive &&
                                        started &&
                                        generation == thisGen &&
                                        job?.isActive == true
                                ) {
                                    onConnected()
                                }
                            }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (!done.isActive || !started || generation != thisGen) return
                        try {
                            dispatchEventText(text, done, signals, thisGen)
                        } catch (_: Exception) {
                            webSocket.close(1008, "Invalid event")
                            finish(1008)
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        webSocket.close(1003, "Text events required")
                        finish(1003)
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(code, null)
                        finish(code)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        finish(code)
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) {
                        val retryAfter =
                            RetryAfterHeader.parseDelayMs(
                                response?.header("Retry-After"),
                                nowMs = clockMs(),
                            )
                        finish(response?.code ?: 0, retryAfter)
                    }
                },
            )
        try {
            return done.await()
        } finally {
            done.cancel()
            socket.cancel()
        }
    }

    private fun emitIfActive(done: CompletableDeferred<End>, thisGen: Long, action: () -> Unit) {
        scope.launch {
            if (done.isActive && started && generation == thisGen && job?.isActive == true) action()
        }
    }

    private fun dispatchEventText(
        text: String,
        done: CompletableDeferred<End>,
        signals: Channel<Unit>,
        thisGen: Long,
    ) {
        require(text.length <= MAX_EVENT_TEXT_LENGTH)
        val value = JSONObject(text)
        when (value.getString("event")) {
            "hello",
            "delivery_ready" -> {
                val rev = parseOptionalNonNegativeLong(value, "invitations_revision")
                emitIfActive(done, thisGen) { onHello(rev) }
            }
            "group_invitations_changed" -> {
                val rev = requireNonNegativeLong(value, "invitations_revision")
                emitIfActive(done, thisGen) { onGroupInvitationsChanged(rev) }
            }
            "delivery_status" -> dispatchDeliveryStatusEvent(value, done, thisGen)
            "delivery" -> {
                // Delivery stream pushes ciphertext batches up to 96 KiB alongside wakeups.
                // Wake the durable HTTP inbox sync as the single source of truth so receipts
                // are only committed after SQLCipher persistence succeeds.
                val messages = value.optJSONArray("messages")
                require(messages != null)
                signals.trySend(Unit)
            }
            "delivery_ack" -> Unit
            "inbox_changed" -> {
                require(value.length() == 1)
                signals.trySend(Unit)
            }
            "typing",
            "receipts_changed" -> dispatchPeerEvent(value, done, thisGen)
            "group_changed" -> dispatchGroupChangedEvent(value, done, signals, thisGen)
            "skdm_requested" -> dispatchSkdmRequestedEvent(value, done, thisGen)
            else -> throw IllegalArgumentException()
        }
    }

    private fun dispatchDeliveryStatusEvent(
        value: JSONObject,
        done: CompletableDeferred<End>,
        thisGen: Long,
    ) {
        val messageId = requireCanonicalUuid(value, "message_id")
        val state = value.getString("state")
        require(state.isNotEmpty())
        val acceptedAt = parseOptionalNonNegativeLong(value, "accepted_at_ms")
        emitIfActive(done, thisGen) { onDeliveryStatus(messageId, state, acceptedAt) }
    }

    private fun dispatchPeerEvent(
        value: JSONObject,
        done: CompletableDeferred<End>,
        thisGen: Long,
    ) {
        val peer = requireCanonicalUuid(value, "peer")
        if (value.getString("event") == "typing") {
            require(value.length() == 3 && value.get("active") is Boolean)
            val active = value.getBoolean("active")
            emitIfActive(done, thisGen) { onTyping(peer, active) }
        } else {
            require(value.length() == 2)
            emitIfActive(done, thisGen) { onReceipts(peer) }
        }
    }

    private fun dispatchGroupChangedEvent(
        value: JSONObject,
        done: CompletableDeferred<End>,
        signals: Channel<Unit>,
        thisGen: Long,
    ) {
        val groupId = requireCanonicalUuid(value, "group_id")
        val seq = value.getLong("seq")
        val epoch = value.getInt("epoch")
        require(seq >= 0L && epoch >= 1)
        signals.trySend(Unit)
        emitIfActive(done, thisGen) { onGroupChanged(groupId, seq, epoch) }
    }

    private fun dispatchSkdmRequestedEvent(
        value: JSONObject,
        done: CompletableDeferred<End>,
        thisGen: Long,
    ) {
        val groupId = requireCanonicalUuid(value, "group_id")
        val requesterId = requireCanonicalUuid(value, "requester_id")
        val requesterDeviceId = requireCanonicalUuid(value, "requester_device_id")
        emitIfActive(done, thisGen) { onSkdmRequested(groupId, requesterId, requesterDeviceId) }
    }

    private data class End(val code: Int, val openedForMs: Long, val retryAfterMs: Long? = null)

    internal fun reconnectIfEndpointChanged() {
        val previousJob: Job?
        synchronized(lifecycleLock) {
            if (!started || job?.isActive != true) return
            val desired = activeBaseUrl()
            if (connectedBaseUrl == null || connectedBaseUrl == desired) return
            previousJob = job
            connectedBaseUrl = null
            val nextGen = ++generation
            job = launchLoopLocked(nextGen)
        }
        previousJob?.cancel()
    }

    fun stop() {
        val remove: (() -> Unit)?
        val previousJob: Job?
        synchronized(lifecycleLock) {
            started = false
            generation++
            remove = removeCellListener
            removeCellListener = null
            connectedBaseUrl = null
            previousJob = job
            job = null
        }
        remove?.invoke()
        previousJob?.cancel()
    }

    override fun close() = stop()

    internal enum class CloseAction {
        VERIFY_DEVICE_REVOKED,
        REFRESH_TOKEN_OR_STOP,
        STOP_TERMINAL,
        RECONNECT,
    }

    companion object {
        internal fun classifyCloseCode(code: Int): CloseAction =
            when (code) {
                403,
                4403 -> CloseAction.VERIFY_DEVICE_REVOKED
                401,
                4401 -> CloseAction.REFRESH_TOKEN_OR_STOP
                1003,
                1008 -> CloseAction.STOP_TERMINAL
                else -> CloseAction.RECONNECT
            }

        internal const val HEALTHY_SESSION_MS = 30_000L
        internal const val HEALTHY_SPREAD_MIN_MS = 2_000L
        internal const val HEALTHY_SPREAD_MAX_MS = 15_000L
        internal const val MAX_BACKOFF_MS = 60_000L
        internal const val MAX_EVENT_TEXT_LENGTH = 131_072
        internal const val CELL_REFRESH_THROTTLE_MS = 30_000L

        internal fun shouldRefreshHomeCell(
            code: Int,
            openedForMs: Long,
            wasPinned: Boolean,
        ): Boolean {
            if (code == 4421) return true
            if (openedForMs > 0L) return false
            return code == 421 || (wasPinned && (code == 401 || code == 404))
        }

        internal fun buildEventsRequest(
            base: HttpUrl,
            token: String,
            currentDevice: DeviceCredential,
        ): Request =
            Request.Builder()
                .url(base.newBuilder().encodedPath("/v1/events").build())
                .header("Authorization", "Bearer $token")
                .header("X-Vipi-Device-ID", currentDevice.id.toString())
                .header("X-Vipi-Device-Secret", currentDevice.secret)
                .header("X-Vipi-Chat-Features", "1")
                .header("X-Vipi-Chat-Events", "1")
                .header("X-Vipi-Group-Protocol", "2")
                .header("X-Vipi-Delivery-Stream", "1")
                .build()

        private fun requireCanonicalUuid(obj: JSONObject, key: String): java.util.UUID {
            val raw = obj.getString(key)
            return java.util.UUID.fromString(raw).also { require(it.toString() == raw) }
        }

        private fun requireNonNegativeLong(obj: JSONObject, key: String): Long {
            val raw = obj.get(key)
            require((raw is Int || raw is Long) && (raw as Number).toLong() >= 0L)
            return (raw as Number).toLong()
        }

        private fun parseOptionalNonNegativeLong(obj: JSONObject, key: String): Long? {
            if (!obj.has(key) || obj.isNull(key)) return null
            return requireNonNegativeLong(obj, key)
        }

        /** Full exponential jitter over `[0, min(60s, base * 2^failures)]`. */
        internal fun backoff(
            failures: Int,
            randomLong: (Long, Long) -> Long = { from, until -> Random.nextLong(from, until) },
        ): Long {
            val ceiling = (1000L shl failures.coerceIn(0, 6)).coerceAtMost(MAX_BACKOFF_MS)
            return randomLong(0L, ceiling + 1L).coerceIn(0L, ceiling)
        }

        internal fun reconnectDelayMs(
            failures: Int,
            healthyDisconnect: Boolean,
            retryAfterMs: Long?,
            randomLong: (Long, Long) -> Long = { from, until -> Random.nextLong(from, until) },
        ): Long {
            val baseDelay =
                if (healthyDisconnect) {
                    randomLong(HEALTHY_SPREAD_MIN_MS, HEALTHY_SPREAD_MAX_MS + 1L)
                        .coerceIn(HEALTHY_SPREAD_MIN_MS, HEALTHY_SPREAD_MAX_MS)
                } else {
                    backoff(failures, randomLong)
                }
            if (retryAfterMs == null) return baseDelay
            val spread = randomLong(0L, 2_001L).coerceIn(0L, 2_000L)
            return maxOf(baseDelay, retryAfterMs + spread)
        }
    }
}
