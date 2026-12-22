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
    endpoint: String = "https://api.mambovipi.app",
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
) : AutoCloseable {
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
    private var job: Job? = null

    private data class End(val code: Int, val openedForMs: Long, val retryAfterMs: Long? = null)

    fun start() {
        assertMainThread()
        if (job?.isActive == true) return
        job = scope.launch {
            coroutineScope {
                val signals = Channel<Unit>(Channel.CONFLATED)
                val receiver = launch {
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
                var rejected: String? = null
                var failures = 0
                try {
                    while (isActive) {
                        val currentDevice = device() ?: break
                        val token =
                            try {
                                accessToken(rejected)
                            } catch (_: Authentication.SignInRequired) {
                                break
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                failures = (failures + 1).coerceAtMost(6)
                                retryPause(backoff(failures, randomLong))
                                continue
                            }
                        rejected = null
                        val request =
                            Request.Builder()
                                .url(base.newBuilder().encodedPath("/v1/events").build())
                                .header("Authorization", "Bearer $token")
                                .header("X-Vipi-Device-ID", currentDevice.id.toString())
                                .header("X-Vipi-Device-Secret", currentDevice.secret)
                                .header("X-Vipi-Chat-Events", "1")
                                .header("X-Vipi-Group-Protocol", "2")
                                .build()
                        val ended = connection(request, signals)
                        val closeAction = classifyCloseCode(ended.code)
                        if (closeAction == CloseAction.VERIFY_DEVICE_REVOKED) {
                            val confirmedRevoked =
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
                            if (confirmedRevoked) {
                                onDeviceRevoked()
                                break
                            }
                            if (device() == null) break
                        }
                        if (closeAction == CloseAction.STOP_TERMINAL) break
                        if (closeAction == CloseAction.REFRESH_TOKEN_OR_STOP) rejected = token
                        val healthyDisconnect = ended.openedForMs >= HEALTHY_SESSION_MS
                        failures = if (healthyDisconnect) 0 else (failures + 1).coerceAtMost(6)
                        val delayMs =
                            reconnectDelayMs(
                                failures = failures,
                                healthyDisconnect = healthyDisconnect,
                                retryAfterMs = ended.retryAfterMs,
                                randomLong = randomLong,
                            )
                        retryPause(delayMs)
                    }
                } finally {
                    signals.close()
                    receiver.cancelAndJoin()
                }
            }
        }
    }

    private suspend fun connection(request: Request, signals: Channel<Unit>): End {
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
                        if (done.isActive) {
                            signals.trySend(Unit)
                            scope.launch {
                                if (done.isActive && job?.isActive == true) onConnected()
                            }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (!done.isActive) return
                        try {
                            require(text.length <= 512)
                            val value = JSONObject(text)
                            when (value.getString("event")) {
                                "inbox_changed" -> {
                                    require(value.length() == 1)
                                    signals.trySend(Unit)
                                }
                                "typing",
                                "receipts_changed" -> {
                                    val raw = value.getString("peer")
                                    val peer = java.util.UUID.fromString(raw)
                                    require(peer.toString() == raw)
                                    if (value.getString("event") == "typing") {
                                        require(
                                            value.length() == 3 && value.get("active") is Boolean
                                        )
                                        val active = value.getBoolean("active")
                                        scope.launch {
                                            if (done.isActive && job?.isActive == true)
                                                onTyping(peer, active)
                                        }
                                    } else {
                                        require(value.length() == 2)
                                        scope.launch {
                                            if (done.isActive && job?.isActive == true)
                                                onReceipts(peer)
                                        }
                                    }
                                }
                                "group_changed" -> {
                                    val rawGroup = value.getString("group_id")
                                    val groupId = java.util.UUID.fromString(rawGroup)
                                    require(groupId.toString() == rawGroup)
                                    val seq = value.getLong("seq")
                                    val epoch = value.getInt("epoch")
                                    require(seq >= 0L && epoch >= 1)
                                    signals.trySend(Unit)
                                    scope.launch {
                                        if (done.isActive && job?.isActive == true)
                                            onGroupChanged(groupId, seq, epoch)
                                    }
                                }
                                "skdm_requested" -> {
                                    val rawGroup = value.getString("group_id")
                                    val rawReq = value.getString("requester_id")
                                    val rawDev = value.getString("requester_device_id")
                                    val groupId = java.util.UUID.fromString(rawGroup)
                                    val requesterId = java.util.UUID.fromString(rawReq)
                                    val requesterDeviceId = java.util.UUID.fromString(rawDev)
                                    require(
                                        groupId.toString() == rawGroup &&
                                            requesterId.toString() == rawReq &&
                                            requesterDeviceId.toString() == rawDev
                                    )
                                    scope.launch {
                                        if (done.isActive && job?.isActive == true)
                                            onSkdmRequested(groupId, requesterId, requesterDeviceId)
                                    }
                                }
                                else -> throw IllegalArgumentException()
                            }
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

    fun stop() {
        job?.cancel()
        job = null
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
