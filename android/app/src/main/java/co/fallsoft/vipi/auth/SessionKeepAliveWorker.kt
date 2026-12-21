package co.fallsoft.vipi.auth

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Periodic background keep-alive that refreshes the single-use WorkOS session before the sliding
 * inactivity window expires, using the shared process-wide refresh lock and non-cancellable store
 * commit so it never races with FCM wakes or foreground sync.
 */
class SessionKeepAliveWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val app = applicationContext
            val auth = Authentication(app)
            executeKeepAlive(
                runAttemptCount = runAttemptCount,
                loadDeletionPending = { PrivateDeletionStore(app).load() != null },
                activeUserId = { auth.userID },
                refreshSession = { user -> auth.refreshSessionIfNeeded(user) },
            )
        }

    companion object {
        internal const val UNIQUE_WORK_NAME = "vipi-session-keepalive"
        internal const val KEEP_ALIVE_INTERVAL_HOURS = 12L
        internal const val MAX_RETRY_ATTEMPTS = 5
        private val scheduleLock = Any()
        private val scheduleEpoch = AtomicLong(0L)

        internal fun currentScheduleEpoch(): Long = scheduleEpoch.get()

        internal fun invalidatePendingSchedule(): Long =
            synchronized(scheduleLock) { scheduleEpoch.incrementAndGet() }

        internal fun ensureScheduledIfUnchanged(
            context: Context,
            expectedEpoch: Long,
            enqueue: (Context) -> Unit = ::ensureScheduled,
        ): Boolean =
            synchronized(scheduleLock) {
                if (scheduleEpoch.get() != expectedEpoch) return false
                enqueue(context)
                true
            }

        internal suspend fun executeKeepAlive(
            runAttemptCount: Int,
            loadDeletionPending: () -> Boolean,
            activeUserId: () -> String?,
            refreshSession: suspend (String) -> Boolean,
        ): Result {
            val deletionPending =
                try {
                    loadDeletionPending()
                } catch (_: Exception) {
                    return Result.retry()
                }
            if (deletionPending) {
                return Result.success()
            }
            val user = activeUserId() ?: return Result.success()
            return try {
                refreshSession(user)
                Result.success()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Authentication.SignInRequired) {
                // Terminal auth expiry/revocation must NOT trigger WorkManager retry storms.
                Result.failure()
            } catch (_: IOException) {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
            } catch (_: Exception) {
                if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
            }
        }

        fun ensureScheduled(context: Context) {
            try {
                val request =
                    PeriodicWorkRequestBuilder<SessionKeepAliveWorker>(
                            KEEP_ALIVE_INTERVAL_HOURS,
                            TimeUnit.HOURS,
                        )
                        .setConstraints(
                            Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .build()
                        )
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        UNIQUE_WORK_NAME,
                        ExistingPeriodicWorkPolicy.KEEP,
                        request,
                    )
            } catch (_: RuntimeException) {
                // Uninitialized WorkManager or unit-test environments skip scheduling.
            }
        }

        fun cancel(context: Context) {
            synchronized(scheduleLock) {
                scheduleEpoch.incrementAndGet()
                try {
                    WorkManager.getInstance(context.applicationContext)
                        .cancelUniqueWork(UNIQUE_WORK_NAME)
                } catch (_: RuntimeException) {
                    // Uninitialized WorkManager or unit-test environments skip cancellation.
                }
            }
        }
    }
}
