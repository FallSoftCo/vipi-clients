package co.fallsoft.vipi

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import co.fallsoft.vipi.app.VipiApplication
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.InboxWorkerDependencies
import co.fallsoft.vipi.notifications.NotificationTaxonomy
import co.fallsoft.vipi.notifications.VipiMessagingService
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the Android push receiver manifest contract, WorkManager custom Configuration.Provider
 * initialization, legacy `"co.fallsoft.vipi.InboxWorker"` upgrade resolution, and end-to-end
 * `InboxWorker` execution on device.
 */
class PushWorkManagerUpgradeDeviceTest {
    @Test
    fun legacyInboxWorkerClassNameResolvesToNotificationsInboxWorker() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext
        assertTrue("Expected VipiApplication", app is VipiApplication)
        assertTrue(
            "VipiApplication must implement Configuration.Provider",
            app is Configuration.Provider,
        )

        WorkManagerParamCaptureWorker.reset()
        val request = OneTimeWorkRequestBuilder<WorkManagerParamCaptureWorker>().build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get(10, TimeUnit.SECONDS)
        assertTrue(
            "WorkManager must fall back to default instantiation for unrelated workers",
            WorkManagerParamCaptureWorker.latch.await(15, TimeUnit.SECONDS),
        )
        val params = requireNotNull(WorkManagerParamCaptureWorker.captured)
        val factory = (app as Configuration.Provider).workManagerConfiguration.workerFactory

        val legacy =
            factory.createWorkerWithDefaultFallback(context, "co.fallsoft.vipi.InboxWorker", params)
        assertNotNull("Legacy co.fallsoft.vipi.InboxWorker must resolve after package move", legacy)
        assertEquals(InboxWorker::class.java, legacy!!.javaClass)

        val current =
            factory.createWorkerWithDefaultFallback(context, InboxWorker::class.java.name, params)
        assertNotNull("Current InboxWorker FQCN must resolve", current)
        assertEquals(InboxWorker::class.java, current!!.javaClass)

        assertNull(
            "Custom WorkerFactory must not hijack unknown worker classes",
            factory.createWorker(context, "co.fallsoft.vipi.NonExistentWorker", params),
        )
    }

    @Test
    fun workManagerExecutesInboxWorkerEndToEnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val workManager = WorkManager.getInstance(context)
        val root =
            File(context.cacheDir, "inbox-worker-e2e-${UUID.randomUUID()}").apply { mkdirs() }
        val isolatedContext =
            object : android.content.ContextWrapper(context) {
                override fun getNoBackupFilesDir(): File = File(root, "private").apply { mkdirs() }
            }
        val expectedUser = "user_inbox_worker_${UUID.randomUUID().toString().take(8)}"
        PrivateRecords(isolatedContext)
            .write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", expectedUser)
                        .put("accessToken", "tok-inbox")
                        .put("refreshToken", "rt-inbox")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
        val syncCalls = AtomicInteger(0)
        val syncedUser = AtomicReference<String?>(null)
        val regCalls = AtomicInteger(0)
        val vipiApp = context.applicationContext as VipiApplication
        fun installInboxDeps(deps: InboxWorkerDependencies) {
            vipiApp.setDebugWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker? =
                        if (workerClassName == InboxWorker::class.java.name) {
                            InboxWorker(appContext, workerParameters, deps)
                        } else null
                }
            )
        }
        try {
            // 1. Real WorkManager enqueue executes InboxWorker sync path (not FIREBASE_CONFIGURED
            //    no-op!) and passes the authenticated user into syncExecutor.
            installInboxDeps(
                InboxWorkerDependencies(
                    forceFirebaseConfigured = true,
                    authFactory = { Authentication(isolatedContext) },
                    deletionLoader = { null },
                    syncExecutor = { _, _, _, user ->
                        syncedUser.set(user)
                        syncCalls.incrementAndGet()
                        true
                    },
                    registerExecutor = { _, _, _ -> regCalls.incrementAndGet() },
                )
            )
            val syncReq = OneTimeWorkRequestBuilder<InboxWorker>().build()
            workManager.enqueue(syncReq).result.get(10, TimeUnit.SECONDS)
            val syncInfo = awaitFinishedWork(workManager, syncReq.id)
            assertEquals(WorkInfo.State.SUCCEEDED, syncInfo.state)
            assertEquals("InboxWorker must actually execute sync path", 1, syncCalls.get())
            assertEquals(expectedUser, syncedUser.get())
            assertEquals(0, regCalls.get())

            // 2. Pending account deletion short-circuits sync cleanly without touching network.
            installInboxDeps(
                InboxWorkerDependencies(
                    forceFirebaseConfigured = true,
                    authFactory = { Authentication(isolatedContext) },
                    deletionLoader = {
                        DeletionRecord(
                            account = UUID.randomUUID(),
                            userID = expectedUser,
                            secret = "s".repeat(43),
                            createdAt = System.currentTimeMillis(),
                        )
                    },
                    syncExecutor = { _, _, _, _ ->
                        syncCalls.incrementAndGet()
                        true
                    },
                )
            )
            val blockedReq = OneTimeWorkRequestBuilder<InboxWorker>().build()
            workManager.enqueue(blockedReq).result.get(10, TimeUnit.SECONDS)
            assertEquals(
                WorkInfo.State.SUCCEEDED,
                awaitFinishedWork(workManager, blockedReq.id).state,
            )
            assertEquals("Pending deletion must prevent sync execution", 1, syncCalls.get())

            // 3. Registration inputData routes through registration branch.
            installInboxDeps(
                InboxWorkerDependencies(
                    forceFirebaseConfigured = true,
                    authFactory = { Authentication(isolatedContext) },
                    deletionLoader = { null },
                    registerExecutor = { _, _, user ->
                        assertEquals(expectedUser, user)
                        regCalls.incrementAndGet()
                    },
                )
            )
            val regReq =
                OneTimeWorkRequestBuilder<InboxWorker>()
                    .setInputData(workDataOf("registration" to true))
                    .build()
            workManager.enqueue(regReq).result.get(10, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitFinishedWork(workManager, regReq.id).state)
            assertEquals("Registration branch must execute", 1, regCalls.get())

            // 4. Transient deletion-store read failure MUST fail closed (no sync/registration)
            //    AND return Result.retry() (never silently drop as SUCCEEDED).
            val unavailableSyncReq = OneTimeWorkRequestBuilder<InboxWorker>().build()
            val unavailableRegReq =
                OneTimeWorkRequestBuilder<InboxWorker>()
                    .setInputData(workDataOf("registration" to true))
                    .build()
            try {
                installInboxDeps(
                    InboxWorkerDependencies(
                        forceFirebaseConfigured = true,
                        authFactory = { Authentication(isolatedContext) },
                        deletionLoader = {
                            throw IllegalStateException("transient keystore error")
                        },
                        syncExecutor = { _, _, _, _ ->
                            syncCalls.incrementAndGet()
                            true
                        },
                        registerExecutor = { _, _, _ -> regCalls.incrementAndGet() },
                    )
                )
                workManager.enqueue(unavailableSyncReq).result.get(10, TimeUnit.SECONDS)
                val syncRetryInfo = awaitRetryAttempt(workManager, unavailableSyncReq.id)
                assertEquals(WorkInfo.State.ENQUEUED, syncRetryInfo.state)
                assertTrue(syncRetryInfo.runAttemptCount >= 1)
                assertEquals("Unavailable deletion store must suppress sync", 1, syncCalls.get())

                workManager.enqueue(unavailableRegReq).result.get(10, TimeUnit.SECONDS)
                val regRetryInfo = awaitRetryAttempt(workManager, unavailableRegReq.id)
                assertEquals(WorkInfo.State.ENQUEUED, regRetryInfo.state)
                assertTrue(regRetryInfo.runAttemptCount >= 1)
                assertEquals(
                    "Unavailable deletion store must suppress registration",
                    1,
                    regCalls.get(),
                )
            } finally {
                workManager.cancelWorkById(unavailableSyncReq.id).result.get(5, TimeUnit.SECONDS)
                workManager.cancelWorkById(unavailableRegReq.id).result.get(5, TimeUnit.SECONDS)
            }
        } finally {
            vipiApp.setDebugWorkerFactory(null)
            root.deleteRecursively()
        }
    }

    private fun awaitRetryAttempt(workManager: WorkManager, id: UUID): WorkInfo {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        var info: WorkInfo? = null
        while (System.nanoTime() < deadline) {
            info = workManager.getWorkInfoById(id).get(5, TimeUnit.SECONDS)
            if (info?.state == WorkInfo.State.ENQUEUED && info.runAttemptCount >= 1) return info
            if (info?.state?.isFinished == true) {
                error("Expected WorkInfo $id to retry, but finished with state=${info.state}")
            }
            Thread.sleep(100)
        }
        error(
            "Timed out waiting for retry of WorkInfo $id (last state=${info?.state}, attempts=${info?.runAttemptCount})"
        )
    }

    private fun awaitFinishedWork(workManager: WorkManager, id: UUID): WorkInfo {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        var info: WorkInfo? = null
        while (System.nanoTime() < deadline) {
            info = workManager.getWorkInfoById(id).get(5, TimeUnit.SECONDS)
            if (info?.state?.isFinished == true) return info
            Thread.sleep(100)
        }
        error("Timed out waiting for WorkInfo $id (last state=${info?.state})")
    }

    @Test
    fun manifestRegistersMessagingServiceDisablesDefaultWorkInitAndCreatesPrivateChannel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = context.packageManager

        val services =
            pm.queryIntentServices(
                Intent("com.google.firebase.MESSAGING_EVENT").setPackage(context.packageName),
                0,
            )
        val messaging = services.singleOrNull {
            it.serviceInfo.name == VipiMessagingService::class.java.name
        }
        assertNotNull("VipiMessagingService must be registered for MESSAGING_EVENT", messaging)
        assertFalse("VipiMessagingService must not be exported", messaging!!.serviceInfo.exported)

        val startup =
            pm.getProviderInfo(
                ComponentName(context, "androidx.startup.InitializationProvider"),
                PackageManager.GET_META_DATA,
            )
        assertFalse(
            "Default WorkManagerInitializer must stay removed so VipiApplication Configuration.Provider runs",
            startup.metaData?.containsKey("androidx.work.WorkManagerInitializer") == true,
        )

        val channel =
            context
                .getSystemService(NotificationManager::class.java)
                .getNotificationChannel(NotificationTaxonomy.CHANNEL_DM_MESSAGES)
        assertNotNull("VipiApplication must register the DM messages notification channel", channel)
        // Android normalizes channel VISIBILITY_PRIVATE (0) to VISIBILITY_NO_OVERRIDE (-1000) when
        // it matches the system default; verify the channel is never set to VISIBILITY_PUBLIC.
        assertTrue(
            "Messages channel must stay private on lock screen (got ${channel!!.lockscreenVisibility})",
            channel.lockscreenVisibility == Notification.VISIBILITY_PRIVATE ||
                channel.lockscreenVisibility == -1000,
        )
        assertTrue(channel.name.toString().isNotBlank())
        assertTrue((channel.description ?: "").isNotBlank())
    }
}

class WorkManagerParamCaptureWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {
    override fun doWork(): Result {
        captured = inputParameters
        latch.countDown()
        return Result.success()
    }

    private val inputParameters: WorkerParameters = params

    companion object {
        @Volatile var captured: WorkerParameters? = null
        @Volatile var latch: CountDownLatch = CountDownLatch(1)

        fun reset() {
            captured = null
            latch = CountDownLatch(1)
        }
    }
}
