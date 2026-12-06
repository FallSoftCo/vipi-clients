package co.fallsoft.vipi

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import co.fallsoft.vipi.app.VipiApplication
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.VipiMessagingService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
        val request = OneTimeWorkRequestBuilder<InboxWorker>().build()
        workManager.enqueue(request).result.get(10, TimeUnit.SECONDS)

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        var info: WorkInfo? = null
        while (System.nanoTime() < deadline) {
            info = workManager.getWorkInfoById(request.id).get(5, TimeUnit.SECONDS)
            if (info?.state?.isFinished == true) break
            Thread.sleep(100)
        }
        assertNotNull(info)
        assertEquals(WorkInfo.State.SUCCEEDED, info!!.state)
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
                .getNotificationChannel(PushDelivery.CHANNEL)
        assertNotNull("VipiApplication must register the messages notification channel", channel)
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
