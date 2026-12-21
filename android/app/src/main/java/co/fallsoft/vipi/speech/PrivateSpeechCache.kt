package co.fallsoft.vipi.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext

/** Disposable message audio has a shorter lifetime than reusable public voice data. */
internal object PrivateSpeechCache {
    private val gate = Any()
    private val leases = mutableSetOf<Lease>()

    internal var mainThreadRunner: (() -> Unit) -> Unit = ::dispatchToMainDefault
    internal var clearPoolAction: (Context) -> Unit = WarmTtsPool::clearForRoot
    internal var deleteTreeAction: (File) -> Boolean = { target ->
        !target.exists() || target.deleteRecursively()
    }

    private fun dispatchToMainDefault(action: () -> Unit) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            Handler(mainLooper).post(action)
        }
    }

    internal fun isGateHeldForTest(): Boolean = Thread.holdsLock(gate)

    internal data class DetachedLease(
        val jobs: List<Job>,
        val invalidate: () -> Unit,
        val dispatchOnMain: Boolean,
        val root: File?,
    )

    class Lease
    internal constructor(
        internal val base: File,
        internal val root: File?,
        private val dispatchOnMain: Boolean,
        private val invalidate: () -> Unit,
    ) : AutoCloseable {
        private var closed = false
        private val jobs = mutableSetOf<Job>()

        fun <T> access(block: (File) -> T): T =
            synchronized(gate) {
                if (closed) throw CancellationException("Speech account ended")
                block(requireNotNull(root))
            }

        suspend fun <T> track(block: suspend () -> T): T = coroutineScope {
            val job = requireNotNull(currentCoroutineContext()[Job])
            synchronized(gate) {
                if (closed) throw CancellationException("Speech account ended")
                jobs += job
            }
            try {
                block()
            } finally {
                synchronized(gate) { jobs -= job }
            }
        }

        internal fun detachLocked(): DetachedLease? {
            if (closed) return null
            closed = true
            leases -= this
            val pending = jobs.toList()
            jobs.clear()
            return DetachedLease(pending, invalidate, dispatchOnMain, root)
        }

        override fun close() {
            val detached = synchronized(gate) { detachLocked() } ?: return
            detached.jobs.forEach { it.cancel(CancellationException("Speech account ended")) }
            runInvalidate(detached)
            detached.root?.let {
                check(!it.exists() || it.deleteRecursively()) {
                    "Private speech cleanup incomplete"
                }
            }
        }
    }

    private fun runInvalidate(detached: DetachedLease) {
        if (detached.dispatchOnMain) {
            mainThreadRunner(detached.invalidate)
        } else {
            detached.invalidate()
        }
    }

    fun register(
        context: Context,
        files: Boolean,
        dispatchOnMain: Boolean = false,
        invalidate: () -> Unit,
    ): Lease =
        synchronized(gate) {
            val base = File(context.cacheDir, "vipi-speech")
            // A unique directory prevents a late native writer from entering a new account's cache.
            val root =
                if (files)
                    File(base, UUID.randomUUID().toString()).apply {
                        check(mkdirs()) { "Private speech cache unavailable" }
                    }
                else null
            Lease(base, root, dispatchOnMain, invalidate).also { leases += it }
        }

    private fun runCaptured(recordError: (Throwable) -> Unit, action: () -> Unit) {
        try {
            action()
        } catch (error: Throwable) {
            recordError(error)
        }
    }

    private fun sweepUnownedEntries(root: File, recordError: (Throwable) -> Unit) {
        synchronized(gate) {
            val activeLeases = leases.filter { it.base == root }
            runCaptured(recordError) {
                if (activeLeases.isEmpty()) {
                    check(deleteTreeAction(root)) { "Private speech cleanup incomplete" }
                    return@runCaptured
                }
                if (!root.exists()) return@runCaptured
                val activeRoots = activeLeases.mapNotNull { it.root }.toSet()
                root
                    .listFiles()
                    .orEmpty()
                    .filter { it !in activeRoots }
                    .forEach { entry ->
                        check(deleteTreeAction(entry)) { "Private speech cleanup incomplete" }
                    }
            }
        }
    }

    fun erase(context: Context) {
        val root = File(context.cacheDir, "vipi-speech")
        val detached =
            synchronized(gate) {
                leases.filter { it.base == root }.mapNotNull { it.detachLocked() }
            }
        // Cancel jobs and invalidate leases (closing LocalVoice without re-pooling) strictly
        // outside `gate` BEFORE deleting files so active writers stop first and a delete error
        // can never leak jobs, TTS engines, BroadcastReceivers, or skip clearing WarmTtsPool.
        var firstError: Throwable? = null
        val recordError: (Throwable) -> Unit = { error ->
            if (firstError == null) firstError = error
        }
        try {
            detached.forEach { item ->
                item.jobs.forEach { it.cancel(CancellationException("Speech account ended")) }
            }
            detached.forEach { item -> runCaptured(recordError) { runInvalidate(item) } }
            detached.forEach { item ->
                item.root?.let { leaseRoot ->
                    runCaptured(recordError) {
                        check(deleteTreeAction(leaseRoot)) { "Private speech cleanup incomplete" }
                    }
                }
            }
            // Sweep legacy flat-cache files and abandoned dirs while sparing any newly registered
            // lease created after `gate` was released.
            sweepUnownedEntries(root, recordError)
        } finally {
            clearPoolAction(context)
        }
        firstError?.let { throw it }
    }
}
