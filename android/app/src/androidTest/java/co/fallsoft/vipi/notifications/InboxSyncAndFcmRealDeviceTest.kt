package co.fallsoft.vipi.notifications

import android.Manifest
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.auth.SessionKeepAliveWorker
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.ServiceClient
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyStore
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Pixel 6 verification of:
 * 1. `syncInboxAndNotify()` against a real `127.0.0.1` loopback HTTP server using `ServiceClient`,
 *    `DeliverySessions`, `ChatSession`, real Keystore `MessageVault`, and real `libsignal` decrypt!
 * 2. `PushDelivery.enqueueUniqueCoalesced()` 2-slot WorkManager coalescing under 10× push storm.
 * 3. `SessionKeepAliveWorker.ensureScheduled()` / `cancel()` on real Pixel 6 WorkManager.
 */
@RunWith(AndroidJUnit4::class)
class InboxSyncAndFcmRealDeviceTest {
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

    private class MiniLoopbackHttpServer(
        private val handler: (method: String, path: String, body: String) -> Pair<Int, String>
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        private val pool = Executors.newCachedThreadPool()

        val baseUrl: String
            get() = "http://127.0.0.1:${serverSocket.localPort}"

        init {
            pool.execute {
                while (running.get()) {
                    val socket = runCatching { serverSocket.accept() }.getOrNull() ?: break
                    pool.execute {
                        socket.use { s ->
                            s.soTimeout = 5_000
                            val input = BufferedInputStream(s.getInputStream())
                            val headerBytes = ByteArrayOutputStream()
                            var prev = -1
                            var crlfCount = 0
                            while (true) {
                                val b = input.read()
                                if (b < 0) return@use
                                headerBytes.write(b)
                                if ((prev == '\r'.code && b == '\n'.code)) {
                                    crlfCount++
                                    if (crlfCount == 2) break
                                } else if (b != '\r'.code) {
                                    crlfCount = 0
                                }
                                prev = b
                            }
                            val headerText = headerBytes.toString(Charsets.UTF_8.name())
                            val lines = headerText.split("\r\n")
                            val reqParts = lines.firstOrNull()?.split(" ") ?: return@use
                            if (reqParts.size < 2) return@use
                            val method = reqParts[0]
                            val path = reqParts[1].substringBefore('?')
                            var contentLen = 0
                            for (line in lines.drop(1)) {
                                if (line.lowercase().startsWith("content-length:")) {
                                    contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                                }
                            }
                            val bodyBuf = ByteArray(contentLen)
                            var offset = 0
                            while (offset < contentLen) {
                                val read = input.read(bodyBuf, offset, contentLen - offset)
                                if (read < 0) break
                                offset += read
                            }
                            val (status, respJson) =
                                handler(method, path, bodyBuf.toString(Charsets.UTF_8))
                            val respBytes = respJson.toByteArray(Charsets.UTF_8)
                            val out = s.getOutputStream()
                            val head =
                                "HTTP/1.1 $status OK\r\n" +
                                    "Content-Type: application/json\r\n" +
                                    "Content-Length: ${respBytes.size}\r\n" +
                                    "Connection: close\r\n\r\n"
                            out.write(head.toByteArray(Charsets.US_ASCII))
                            out.write(respBytes)
                            out.flush()
                        }
                    }
                }
            }
        }

        override fun close() {
            running.set(false)
            runCatching { serverSocket.close() }
            pool.shutdownNow()
        }
    }

    private fun fakeJwt(sub: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val exp = (System.currentTimeMillis() / 1000L) + 7200L
        val h = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val p = enc.encodeToString("""{"sub":"$sub","exp":$exp}""".toByteArray())
        return "$h.$p.sig"
    }

    @Test
    fun syncInboxAndNotifyDrainsRealSignalEnvelopeOverLoopbackHttp() = runBlocking {
        val root = File(context.cacheDir, "inbox-loopback-${UUID.randomUUID()}").apply { mkdirs() }
        val isolatedContext =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val recipientId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val subject = "user_inbox_${UUID.randomUUID().toString().take(8)}"
        val records = PrivateRecords(isolatedContext)
        val savedSession = runCatching { records.read("session") }.getOrNull()
        val savedDeletion = runCatching { PrivateDeletionStore(isolatedContext).load() }.getOrNull()

        val msgId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val receiptedIds = CopyOnWriteArrayList<String>()

        // Prepare real Signal PreKey envelope encrypted from sender -> recipient on Pixel 6!
        val recipientVault = MessageVault(isolatedContext, recipientId)
        val senderVault = MessageVault(isolatedContext, senderId)
        val wireMessage: JSONObject
        try {
            val recipientCore = MessagingCore(recipientVault)
            val senderCore = MessagingCore(senderVault)
            val recipientPub = recipientCore.keys.publication(now, 1)
            recipientCore.keys.published(recipientPub.getInt("revision"))
            val claimId = UUID.randomUUID()
            senderCore.keys.establish(
                recipientId,
                claimId,
                JSONObject(recipientPub.toString())
                    .put("request_id", claimId.toString())
                    .put("user_id", recipientId.toString())
                    .put("device_id", recipientCore.device.id.toString())
                    .put("signal_device_id", 1)
                    .put("one_time", recipientPub.getJSONArray("one_time").getJSONObject(0)),
            )
            // Persist device registration so ChatSession starts straight into ready=true.
            recipientVault.transaction {
                recipientVault.put(
                    "local",
                    "registered-device",
                    recipientCore.device.id.toString().toByteArray(),
                )
            }
            val queued =
                senderCore.queue(
                    msgId,
                    recipientId,
                    "Habari kutoka Pixel 6 loopback!",
                    now,
                    now,
                )
            wireMessage =
                JSONObject()
                    .put("id", msgId.toString())
                    .put("sender_id", senderId.toString())
                    .put("sender_device_id", senderCore.device.id.toString())
                    .put("recipient_device_id", recipientCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("cipher_type", queued.envelope.type)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(queued.envelope.ciphertext),
                    )
        } finally {
            senderVault.close()
            recipientVault.close()
        }

        val serveMessage = AtomicBoolean(false)
        val delivered = AtomicBoolean(false)
        val seenRequests = CopyOnWriteArrayList<String>()
        val server = MiniLoopbackHttpServer { method, path, body ->
            seenRequests += "$method $path"
            when {
                method == "GET" && path == "/v1/me" ->
                    200 to ChatProfile(recipientId, "inbox_qa", "Inbox QA").json().toString()
                method == "POST" && path == "/v1/devices" -> {
                    val id = JSONObject(body).getString("device_id")
                    200 to JSONObject().put("id", id).put("active", true).toString()
                }
                path == "/v1/keys" ->
                    200 to JSONObject().put("revision", 2).put("remaining", 20).toString()
                method == "GET" && path == "/v1/messages/pending" -> {
                    val arr = JSONArray()
                    if (serveMessage.get() && !delivered.get()) arr.put(wireMessage)
                    200 to
                        JSONObject()
                            .put("messages", arr)
                            .put("next_cursor", JSONObject.NULL)
                            .toString()
                }
                method == "POST" && path == "/v1/messages/receipts" -> {
                    val ids = JSONObject(body).optJSONArray("message_ids") ?: JSONArray()
                    val acked = JSONArray()
                    for (i in 0 until ids.length()) {
                        val id = ids.optString(i)
                        if (id.isNotBlank()) {
                            acked.put(id)
                            receiptedIds += id
                            if (id == msgId.toString()) delivered.set(true)
                        }
                    }
                    200 to JSONObject().put("acknowledged_ids", acked).toString()
                }
                method == "POST" && path == "/v1/messages/$msgId/receipt" -> {
                    delivered.set(true)
                    receiptedIds += msgId.toString()
                    200 to JSONObject().put("state", "delivered").toString()
                }
                method == "GET" && path == "/v1/people/by-id/$senderId" ->
                    200 to ChatProfile(senderId, "sender_qa", "Sender QA").json().toString()
                method == "GET" && path == "/v1/groups" ->
                    200 to
                        JSONObject()
                            .put("groups", JSONArray())
                            .put("invitations", JSONArray())
                            .toString()
                else -> 200 to JSONObject().toString()
            }
        }

        try {
            PrivateDeletionStore(isolatedContext).remove()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", subject)
                        .put("accessToken", fakeJwt(subject))
                        .put("refreshToken", "rt-inbox")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            // Cache profile so DeliverySessions.acquire starts ChatSession ready with vault open!
            val auth = Authentication(isolatedContext)
            val serviceClient = ServiceClient(auth, subject, server.baseUrl)
            // First initialize profile via ChatSession.start() once while inbox is empty so
            // warm.start() NEVER pre-drains msgId; only serve msgId for syncInboxAndNotify!
            withContext(Dispatchers.Main) {
                val warm = DeliverySessions.acquire(isolatedContext, auth, subject, serviceClient)
                try {
                    warm.start()
                    assertTrue(warm.ready)
                } finally {
                    DeliverySessions.release(warm)
                }
            }
            assertTrue("warm.start() must not pre-drain msgId", receiptedIds.isEmpty())
            serveMessage.set(true)
            val syncOk =
                syncInboxAndNotify(
                    context = isolatedContext,
                    timeoutMs = 15_000L,
                    preloadedAuth = auth,
                    preloadedUser = subject,
                    debugTransport = serviceClient,
                    debugForceFirebaseConfigured = true,
                )
            assertTrue(
                "Expected syncInboxAndNotify to succeed cleanly; seenRequests=$seenRequests",
                syncOk,
            )
            assertTrue(
                "Expected real receipt POST for decrypted Signal message",
                msgId.toString() in receiptedIds,
            )

            // Verify decrypted plaintext was durably committed into Keystore-backed MessageVault!
            MessageVault(isolatedContext, recipientId).use { v ->
                val stored = v.transaction { v.get("incoming", msgId.toString()) }
                assertTrue(
                    "Expected decrypted message plaintext inside MessageVault",
                    stored != null &&
                        stored.toString(Charsets.UTF_8).contains("Habari kutoka Pixel 6 loopback!"),
                )
            }
        } finally {
            server.close()
            if (savedSession != null) records.write("session", savedSession)
            else records.remove("session")
            if (savedDeletion != null) PrivateDeletionStore(isolatedContext).save(savedDeletion)
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$recipientId")
                deleteEntry("co.fallsoft.vipi.messages.$senderId")
            }
        }
    }

    @Test
    fun pushDeliveryWorkManagerCoalescingBoundsChainAndSessionKeepAliveSchedules() {
        val wm = WorkManager.getInstance(context)
        val uniqueName = "vipi-test-coalesce-${UUID.randomUUID()}"
        try {
            // Use a long initial delay so the first job stays ENQUEUED, then fire a 10x push storm!
            val actions = mutableListOf<PushDelivery.InboxEnqueueAction>()
            repeat(10) {
                val req =
                    OneTimeWorkRequestBuilder<InboxWorker>()
                        .setInitialDelay(10, TimeUnit.MINUTES)
                        .setConstraints(
                            Constraints.Builder()
                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                .build()
                        )
                        .build()
                actions += PushDelivery.enqueueUniqueCoalesced(wm, uniqueName, req)
            }
            assertEquals(PushDelivery.InboxEnqueueAction.ENQUEUE_REPLACE, actions.first())
            assertTrue(
                "Subsequent 9 wakeups during queued state must coalesce as NOOP, saw $actions",
                actions.drop(1).all { it == PushDelivery.InboxEnqueueAction.COALESCE_NOOP },
            )
            val infos = wm.getWorkInfosForUniqueWork(uniqueName).get(5, TimeUnit.SECONDS)
            val active = infos.filter { !it.state.isFinished }
            assertTrue(
                "Expected <= 2 active WorkManager jobs, found ${active.size}",
                active.size <= 2,
            )

            // Verify SessionKeepAliveWorker schedules and cancels cleanly on real Pixel 6
            // WorkManager.
            SessionKeepAliveWorker.ensureScheduled(context)
            val scheduled =
                wm.getWorkInfosForUniqueWork(SessionKeepAliveWorker.UNIQUE_WORK_NAME)
                    .get(5, TimeUnit.SECONDS)
            assertTrue(
                "Expected keep-alive periodic work scheduled",
                scheduled.any { !it.state.isFinished },
            )
            SessionKeepAliveWorker.cancel(context)
        } finally {
            wm.cancelUniqueWork(uniqueName).result.get(5, TimeUnit.SECONDS)
            SessionKeepAliveWorker.cancel(context)
        }
    }
}
