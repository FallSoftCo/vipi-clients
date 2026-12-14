package co.fallsoft.vipi

import android.Manifest
import android.app.NotificationManager
import android.content.ContextWrapper
import androidx.core.app.NotificationManagerCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.chat.SavedMessageWorkName
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.MessageReminderWorker
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Real on-device WorkManager & notification worker verification on Pixel 6 for
 * `MessageReminderWorker` and `CallMeReminderWorker` (valid account posting, mismatched-account
 * suppression, pending-deletion suppression, and cancel APIs).
 */
class WorkManagerWorkersDeviceTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    @Before
    fun grantNotificationPermission() {
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    private fun awaitWorkSucceeded(workId: UUID): WorkInfo {
        val wm = WorkManager.getInstance(context)
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            val info = wm.getWorkInfoById(workId).get(2, TimeUnit.SECONDS)
            if (info != null && info.state.isFinished) return info
            Thread.sleep(40L)
        }
        error("Work $workId did not finish within timeout")
    }

    @Test
    fun messageReminderWorkerEnforcesAccountDeletionGuardsAndPostsNotification() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val wm = WorkManager.getInstance(context)
        val records = PrivateRecords(context)
        val savedSession = runCatching { records.read("session") }.getOrNull()
        val savedDeletion = runCatching { PrivateDeletionStore(context).load() }.getOrNull()
        val activeUser = "user_rem_${UUID.randomUUID().toString().take(8)}"
        val peer = UUID.randomUUID()
        val msgOk = UUID.randomUUID()
        val msgMismatch = UUID.randomUUID()
        val msgDeleting = UUID.randomUUID()
        val expectedTagOk =
            MessageReminderWorker.notificationTag(
                MessageReminderWorker.TYPE_DIRECT,
                peer.toString(),
                msgOk.toString(),
            )
        val mismatchTag =
            MessageReminderWorker.notificationTag(
                MessageReminderWorker.TYPE_DIRECT,
                peer.toString(),
                msgMismatch.toString(),
            )
        val deletingTag =
            MessageReminderWorker.notificationTag(
                MessageReminderWorker.TYPE_DIRECT,
                peer.toString(),
                msgDeleting.toString(),
            )

        try {
            // Seed a valid signed-in session for activeUser.
            PrivateDeletionStore(context).remove()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", activeUser)
                        .put("accessToken", "tok-rem")
                        .put("refreshToken", "rt-rem")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )

            // 1. Mismatched account must suppress notification cleanly.
            val reqMismatch =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to "user_other_account",
                            "conversation_type" to MessageReminderWorker.TYPE_DIRECT,
                            "target_id" to peer.toString(),
                            "message_id" to msgMismatch.toString(),
                        )
                    )
                    .build()
            wm.enqueue(reqMismatch).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkSucceeded(reqMismatch.id).state)
            assertFalse(nm.activeNotifications.any { it.tag == mismatchTag })

            // 2. Valid signed-in account MUST post private reminder notification!
            val reqOk =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "conversation_type" to MessageReminderWorker.TYPE_DIRECT,
                            "target_id" to peer.toString(),
                            "message_id" to msgOk.toString(),
                        )
                    )
                    .build()
            wm.enqueue(reqOk).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkSucceeded(reqOk.id).state)
            val deadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.none { it.tag == expectedTagOk } &&
                    System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue(
                "MessageReminderWorker must post notification for active signed-in account",
                nm.activeNotifications.any { it.tag == expectedTagOk },
            )

            // Verify cancelMessage removes the posted reminder notification.
            MessageReminderWorker.cancelMessage(context, ConversationRef.Direct(peer), msgOk)
            val clearDeadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.any { it.tag == expectedTagOk } &&
                    System.currentTimeMillis() < clearDeadline
            ) {
                Thread.sleep(30L)
            }
            assertFalse(nm.activeNotifications.any { it.tag == expectedTagOk })

            // 3. Pending deletion MUST suppress notification even for matching activeUser!
            PrivateDeletionStore(context)
                .save(
                    DeletionRecord(
                        account = UUID.randomUUID(),
                        userID = activeUser,
                        secret = "b".repeat(43),
                        createdAt = System.currentTimeMillis(),
                        phase = DeletionRecord.Phase.PREPARED,
                    )
                )
            val reqDeleting =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "conversation_type" to MessageReminderWorker.TYPE_DIRECT,
                            "target_id" to peer.toString(),
                            "message_id" to msgDeleting.toString(),
                        )
                    )
                    .build()
            wm.enqueue(reqDeleting).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkSucceeded(reqDeleting.id).state)
            assertFalse(nm.activeNotifications.any { it.tag == deletingTag })

            // 4. Schedule + cancelConversation lifecycle via real WorkManager.
            MessageReminderWorker.schedule(
                context = context,
                accountUserId = activeUser,
                ref = ConversationRef.Direct(peer),
                messageId = UUID.randomUUID(),
                preset = ReminderPreset.IN_ONE_HOUR,
            )
            MessageReminderWorker.cancelConversation(context, ConversationRef.Direct(peer))
        } finally {
            PrivateDeletionStore(context).remove()
            if (savedDeletion != null) PrivateDeletionStore(context).save(savedDeletion)
            if (savedSession != null) records.write("session", savedSession)
            else records.remove("session")
            MessageReminderWorker.cancelAll(context)
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    @Test
    fun callMeReminderWorkerEnforcesAccountDeletionGuardsAndPostsNotification() {
        val nm = context.getSystemService(NotificationManager::class.java)
        val wm = WorkManager.getInstance(context)
        val records = PrivateRecords(context)
        val savedSession = runCatching { records.read("session") }.getOrNull()
        val savedDeletion = runCatching { PrivateDeletionStore(context).load() }.getOrNull()
        val activeUser = "user_cm_${UUID.randomUUID().toString().take(8)}"
        val peer = UUID.randomUUID()
        val pingOk = "ping-${UUID.randomUUID()}"
        val pingMismatch = "ping-mismatch-${UUID.randomUUID()}"
        val expectedTagOk = CallMeReminderWorker.notificationTag(peer.toString(), pingOk)
        val mismatchTag = CallMeReminderWorker.notificationTag(peer.toString(), pingMismatch)

        try {
            PrivateDeletionStore(context).remove()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", activeUser)
                        .put("accessToken", "tok-cm")
                        .put("refreshToken", "rt-cm")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )

            // 1. Mismatched account suppressed.
            val reqMismatch =
                OneTimeWorkRequestBuilder<CallMeReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to "user_wrong",
                            "peer_id" to peer.toString(),
                            "ping_id" to pingMismatch,
                        )
                    )
                    .build()
            wm.enqueue(reqMismatch).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkSucceeded(reqMismatch.id).state)
            assertFalse(nm.activeNotifications.any { it.tag == mismatchTag })

            // 2. Valid signed-in account posts CallMe snooze notification!
            val reqOk =
                OneTimeWorkRequestBuilder<CallMeReminderWorker>()
                    .setInputData(
                        workDataOf(
                            "account_user_id" to activeUser,
                            "peer_id" to peer.toString(),
                            "ping_id" to pingOk,
                        )
                    )
                    .build()
            wm.enqueue(reqOk).result.get(5, TimeUnit.SECONDS)
            assertEquals(WorkInfo.State.SUCCEEDED, awaitWorkSucceeded(reqOk.id).state)
            val deadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.none { it.tag == expectedTagOk } &&
                    System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue(
                "CallMeReminderWorker must post snooze notification for active account",
                nm.activeNotifications.any { it.tag == expectedTagOk },
            )

            // 3. cancelPeer cancels both scheduled work and posted notification!
            CallMeReminderWorker.scheduleSnooze(context, activeUser, peer, "ping-queued", 300_000L)
            CallMeReminderWorker.cancelPeer(context, peer)
            val clearDeadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.any { it.tag == expectedTagOk } &&
                    System.currentTimeMillis() < clearDeadline
            ) {
                Thread.sleep(30L)
            }
            assertFalse(nm.activeNotifications.any { it.tag == expectedTagOk })
        } finally {
            PrivateDeletionStore(context).remove()
            if (savedDeletion != null) PrivateDeletionStore(context).save(savedDeletion)
            if (savedSession != null) records.write("session", savedSession)
            else records.remove("session")
            CallMeReminderWorker.cancelAll(context)
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    @Test
    fun workerFactoryInstantiatesAllWorkersAndValidatesMissingInput() = runBlocking {
        val factory =
            (context.applicationContext as Configuration.Provider)
                .workManagerConfiguration
                .workerFactory
        WorkManagerParamCaptureWorker.reset()
        val probe = OneTimeWorkRequestBuilder<WorkManagerParamCaptureWorker>().build()
        WorkManager.getInstance(context).enqueue(probe).result.get(5, TimeUnit.SECONDS)
        assertTrue(WorkManagerParamCaptureWorker.latch.await(10, TimeUnit.SECONDS))
        val params = requireNotNull(WorkManagerParamCaptureWorker.captured)

        val root = File(context.cacheDir, "wm-isolated-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        try {
            val mr =
                factory.createWorkerWithDefaultFallback(
                    isolated,
                    MessageReminderWorker::class.java.name,
                    params,
                ) as MessageReminderWorker
            assertEquals(ListenableWorker.Result.success(), mr.doWork())

            val cm =
                factory.createWorkerWithDefaultFallback(
                    isolated,
                    CallMeReminderWorker::class.java.name,
                    params,
                ) as CallMeReminderWorker
            assertEquals(ListenableWorker.Result.success(), cm.doWork())

            assertTrue(
                SavedMessageWorkName.uniqueWorkName("direct:abc", "123")
                    .startsWith("vipi-message-reminder-")
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
