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
            if (
                runCatching { PrivateDeletionStore(app).load() }
                    .getOrElse {
                        return@withContext Result.retry()
                    } != null
            ) {
                return@withContext Result.success()
            }
            val auth = Authentication(app)
            val user = auth.userID ?: return@withContext Result.success()
            try {
                auth.refreshSessionIfNeeded(user)
                Result.success()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                if (runAttemptCount < 5) Result.retry() else Result.failure()
            } catch (_: Exception) {
                if (runAttemptCount < 5) Result.retry() else Result.failure()
            }
        }

    companion object {
        internal const val UNIQUE_WORK_NAME = "vipi-session-keepalive"
        internal const val KEEP_ALIVE_INTERVAL_HOURS = 12L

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
            try {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(UNIQUE_WORK_NAME)
            } catch (_: RuntimeException) {
                // Uninitialized WorkManager or unit-test environments skip cancellation.
            }
        }
    }
}
