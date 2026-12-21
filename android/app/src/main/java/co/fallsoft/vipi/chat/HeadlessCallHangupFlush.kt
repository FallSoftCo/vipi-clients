package co.fallsoft.vipi.chat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.transport.DeliverySessions
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class PendingTerminalHangup(
    val accountId: UUID?,
    val peer: UUID,
    val signal: CallSignalPayload,
    val accountEpoch: Long = 0L,
)

/**
 * Retains terminal `HANGUP` signals (notification Decline, ring timeout, detached hangup) across
 * `tearDownResources()` so releasing a background `DeliverySessions` lease never drops them.
 */
internal class PendingTerminalHangupQueue(private val maxEntries: Int = MAX_ENTRIES) {
    private val entries = ArrayDeque<PendingTerminalHangup>()

    val size: Int
        get() = synchronized(entries) { entries.size }

    fun enqueue(pending: PendingTerminalHangup) {
        synchronized(entries) {
            entries.removeAll { it.signal.callId == pending.signal.callId }
            while (entries.size >= maxEntries) entries.removeFirst()
            entries.addLast(pending)
        }
    }

    fun claim(callId: String): PendingTerminalHangup? =
        synchronized(entries) {
            val match = entries.firstOrNull { it.signal.callId == callId } ?: return null
            entries.remove(match)
            match
        }

    fun requeueIfAbsent(pending: PendingTerminalHangup, currentAccountEpoch: Long) {
        synchronized(entries) {
            if (pending.accountEpoch != currentAccountEpoch) return
            if (entries.any { it.signal.callId == pending.signal.callId }) return
            while (entries.size >= maxEntries) entries.removeFirst()
            entries.addLast(pending)
        }
    }

    fun flushTo(bridge: CallSignalingBridge) {
        if (!bridge.isUsable) return
        val toSend =
            synchronized(entries) {
                val targetAccount = bridge.accountId
                val matching = mutableListOf<PendingTerminalHangup>()
                val iterator = entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    val wrongAccount =
                        entry.accountId != null &&
                            targetAccount != null &&
                            entry.accountId != targetAccount
                    if (wrongAccount) {
                        iterator.remove()
                    } else {
                        iterator.remove()
                        matching += entry
                    }
                }
                matching
            }
        for (entry in toSend) {
            bridge.sendSignal(entry.peer, entry.signal)
        }
    }

    fun snapshot(): List<PendingTerminalHangup> = synchronized(entries) { entries.toList() }

    fun clear() {
        synchronized(entries) { entries.clear() }
    }

    companion object {
        const val MAX_ENTRIES = 16
    }
}

/**
 * Acquires a transient [DeliverySessions] lease to deliver a headless terminal `HANGUP` signal
 * (lock-screen Decline or ring-timeout `MISSED`) when `VoiceCallController.activeBridge == null`.
 */
internal object HeadlessCallHangupFlush {
    internal const val RECEIVER_TIMEOUT_MS = 7_000L
    internal const val CONTROLLER_TIMEOUT_MS = 15_000L
    private val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun callbackFor(
        context: Context,
        controllerProvider: () -> VoiceCallController?,
    ): (PendingTerminalHangup) -> Unit = { pending ->
        launch(
            context = context,
            pending = pending,
            onClaim = { id -> controllerProvider()?.pendingTerminalHangups?.claim(id) },
            onFailed = { failed ->
                controllerProvider()?.let {
                    it.pendingTerminalHangups.requeueIfAbsent(failed, it.accountEpoch)
                }
            },
        )
    }

    fun runOnMainSync(action: () -> Unit) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            val latch = CountDownLatch(1)
            val posted =
                Handler(mainLooper).post {
                    try {
                        action()
                    } finally {
                        latch.countDown()
                    }
                }
            if (posted) {
                runCatching { latch.await(2, TimeUnit.SECONDS) }
            } else {
                action()
            }
        }
    }

    fun launch(
        context: Context,
        pending: PendingTerminalHangup,
        onClaim: (String) -> PendingTerminalHangup?,
        onFailed: (PendingTerminalHangup) -> Unit,
    ) {
        val app = context.applicationContext
        flushScope.launch {
            val claimed = onClaim(pending.signal.callId) ?: return@launch
            val sent =
                flushWithLease(
                    context = app,
                    peer = claimed.peer,
                    signal = claimed.signal,
                    expectedAccountId = claimed.accountId,
                    expectedUser = null,
                    timeoutMs = CONTROLLER_TIMEOUT_MS,
                )
            if (!sent) onFailed(claimed)
        }
    }

    internal suspend fun declineAndFlush(
        context: Context,
        instance: VoiceCallController?,
        callId: String,
        expectedAccount: String?,
        peerHint: UUID?,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        flushBlock:
            suspend (
                context: Context,
                peer: UUID,
                signal: CallSignalPayload,
                expectedAccountId: UUID?,
                expectedUser: String?,
                timeoutMs: Long,
            ) -> Boolean =
            ::flushWithLease,
    ): Boolean {
        val target =
            withContext(mainDispatcher) {
                val matched =
                    instance?.declineIncomingCallIfMatching(callId, triggerHeadlessFlush = false)
                when {
                    matched != null -> instance!!.pendingTerminalHangups.claim(callId) ?: matched
                    instance == null && peerHint != null ->
                        PendingTerminalHangup(
                            accountId = null,
                            peer = peerHint,
                            signal =
                                CallSignalPayload(
                                    callId = callId,
                                    type = CallSignalType.HANGUP,
                                    sentAtMs = System.currentTimeMillis(),
                                    reason = CallEndReason.DECLINED,
                                ),
                        )
                    instance != null &&
                        instance.activeCall == null &&
                        peerHint != null &&
                        !instance.isCallTombstonedOrDeclined(peerHint, callId) ->
                        PendingTerminalHangup(
                            accountId = instance.currentAccountId,
                            peer = peerHint,
                            signal =
                                CallSignalPayload(
                                    callId = callId,
                                    type = CallSignalType.HANGUP,
                                    sentAtMs = instance.wallClockMs(),
                                    reason = CallEndReason.DECLINED,
                                ),
                            accountEpoch = instance.accountEpoch,
                        )
                    else -> null
                }
            } ?: return false
        val sent =
            flushBlock(
                context,
                target.peer,
                target.signal,
                target.accountId,
                expectedAccount,
                RECEIVER_TIMEOUT_MS,
            )
        if (!sent && instance != null) {
            withContext(mainDispatcher) {
                instance.pendingTerminalHangups.requeueIfAbsent(target, instance.accountEpoch)
            }
        }
        return sent
    }

    suspend fun flushWithLease(
        context: Context,
        peer: UUID,
        signal: CallSignalPayload,
        expectedAccountId: UUID?,
        expectedUser: String?,
        timeoutMs: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val unlocked =
                suspendRunCatching { app.getSystemService(UserManager::class.java)?.isUserUnlocked }
                    .getOrNull() ?: true
            if (!unlocked) return@withContext false
            val deletionPresent = suspendRunCatching {
                PrivateDeletionStore(app).load() != null
            }
                .getOrElse {
                    return@withContext false
                }
            if (deletionPresent) return@withContext false
            val auth =
                suspendRunCatching { Authentication(app) }.getOrNull() ?: return@withContext false
            val user = auth.userID ?: return@withContext false
            if (expectedUser != null && expectedUser != user) return@withContext false
            val startedGeneration = auth.generation
            var leased: ChatSession? = null
            try {
                withTimeoutOrNull(timeoutMs) {
                    val session =
                        withContext(Dispatchers.Main.immediate) {
                            DeliverySessions.acquire(app, auth, user).also { leased = it }
                        }
                    val postAcquireDeletion = suspendRunCatching {
                        PrivateDeletionStore(app).load() != null
                    }
                        .getOrElse {
                            return@withTimeoutOrNull false
                        }
                    if (
                        postAcquireDeletion ||
                            auth.generation != startedGeneration ||
                            !auth.isCurrentAccount(user)
                    ) {
                        return@withTimeoutOrNull false
                    }
                    withContext(Dispatchers.Main.immediate) {
                        val accountMatches =
                            expectedAccountId == null ||
                                session.sessionAccountId == null ||
                                session.sessionAccountId == expectedAccountId
                        if (!accountMatches || session.isSessionClosed || !session.ready) {
                            return@withContext false
                        }
                        session.createCallSignalingBridge().sendSignalAndAwait(peer, signal)
                    }
                } ?: false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            } finally {
                leased?.let { session ->
                    withContext(NonCancellable + Dispatchers.Main.immediate) {
                        DeliverySessions.release(session)
                    }
                }
            }
        }
}
