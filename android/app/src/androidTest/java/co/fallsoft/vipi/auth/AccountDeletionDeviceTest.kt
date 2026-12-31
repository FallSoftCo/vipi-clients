package co.fallsoft.vipi

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionStore
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupModel
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.chat.SavedMessageWorkName
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.NotificationTaxonomy
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AccountDeletionDeviceTest {
    private class Store : DeletionStore {
        var record: DeletionRecord? = null
        var failSave = false
        var failLoad = false

        override fun load(): DeletionRecord? {
            if (failLoad) throw IOException()
            return record
        }

        override fun save(record: DeletionRecord) {
            if (failSave) {
                failSave = false
                throw IOException()
            }
            this.record = record
        }

        override fun remove() {
            record = null
        }
    }

    private class Transport : DeletionTransport {
        var submitCount = 0
        var statusCount = 0
        var submitBlock: (DeletionRecord) -> JSONObject = { error("Unexpected submit") }
        var statusBlock: (DeletionRecord) -> JSONObject = {
            throw ServiceFailure(404, "deletion_receipt_unavailable")
        }

        override suspend fun submit(record: DeletionRecord): JSONObject {
            submitCount++
            return submitBlock(record)
        }

        override suspend fun status(record: DeletionRecord): JSONObject {
            statusCount++
            return statusBlock(record)
        }
    }

    private fun reply(account: UUID, status: String = "deleted") =
        JSONObject().put("account_id", account).put("status", status)

    @Test
    fun lostResponseRecoversAfterRestartWithoutResubmission() = runBlocking {
        withContext(Dispatchers.Main) {
            val store = Store()
            val api = Transport()
            val account = UUID.randomUUID()
            var closed = false
            var erased = 0
            val signedOut = mutableListOf<String>()
            val first = AccountDeletion(store, api, { erased++ }, { signedOut += it })
            first.begin(account, "user_deletion_qa") { closed = true }
            val saved = requireNotNull(store.record)
            assertTrue(closed)
            assertEquals(43, saved.secret.length)
            api.submitBlock = { record ->
                assertEquals(store.record?.secret, record.secret)
                api.statusBlock = { receipt ->
                    assertEquals(saved.secret, receipt.secret)
                    reply(account)
                }
                throw IOException("Lost response")
            }
            first.resume()
            assertEquals(0, erased)
            assertEquals(DeletionRecord.Phase.PREPARED, first.pending?.phase)
            assertNotNull(first.notice)
            val restarted = AccountDeletion(store, api, { erased++ }, { signedOut += it })
            restarted.resume()
            assertEquals(1, api.submitCount)
            assertEquals(1, erased)
            assertEquals(DeletionRecord.Phase.COMPLETED, restarted.pending?.phase)
            assertEquals(listOf("user_deletion_qa"), signedOut)
            restarted.finish()
            assertNull(store.record)
            assertFalse(restarted.active)
        }
    }

    @Test
    fun mismatchAndExpiredReceiptNeverEraseOrInventSuccess() = runBlocking {
        withContext(Dispatchers.Main) {
            val store = Store()
            val api = Transport()
            val manager =
                AccountDeletion(
                    store,
                    api,
                    { fail("Unconfirmed deletion erased local data") },
                    { fail() },
                )
            manager.begin(UUID.randomUUID(), "user_qa") {}
            api.submitBlock = { reply(UUID.randomUUID()) }
            manager.resume()
            assertEquals(DeletionRecord.Phase.PREPARED, manager.pending?.phase)
            assertNotNull(manager.notice)
            val secret = store.record!!.secret
            api.submitBlock = { throw ServiceFailure(401, "recent_sign_in_required") }
            manager.resume()
            assertTrue(manager.needsSignIn)
            assertEquals(secret, store.record?.secret)
            store.record =
                store.record!!.copy(createdAt = System.currentTimeMillis() - 8 * 86_400_000L)
            val restart = AccountDeletion(store, api, { fail() }, { fail() })
            val count = api.submitCount
            restart.resume()
            assertEquals(count, api.submitCount)
            assertTrue(restart.active)
            assertNotNull(restart.notice)
        }
    }

    @Test
    fun receiptWriteAndCleanupFailuresRemainRecoverable() = runBlocking {
        withContext(Dispatchers.Main) {
            val store = Store()
            val api = Transport()
            var attempts = 0
            val manager =
                AccountDeletion(
                    store,
                    api,
                    {
                        attempts++
                        if (attempts == 1) throw IOException()
                    },
                    {},
                )
            manager.begin(UUID.randomUUID(), "user_qa") {}
            api.statusBlock = { reply(it.account) }
            store.failSave = true
            manager.resume()
            assertEquals(0, attempts)
            assertEquals(DeletionRecord.Phase.PREPARED, manager.pending?.phase)
            manager.resume()
            assertEquals(1, attempts)
            assertEquals(DeletionRecord.Phase.COMPLETED, manager.pending?.phase)
            assertFalse(manager.pending!!.localErased)
            manager.finish()
            assertTrue(manager.active)
            val checks = api.statusCount
            manager.resume()
            assertEquals(2, attempts)
            assertEquals(checks, api.statusCount)
            assertTrue(manager.pending!!.localErased)
            manager.finish()
            assertFalse(manager.active)
            store.failLoad = true
            val unreadable = AccountDeletion(store, api, { fail() }, { fail() })
            assertTrue(unreadable.active)
            assertTrue(unreadable.loadFailed)
        }
    }

    @Test
    fun eraseOnlyConfirmedAccountsFilesAndKeys() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "delete-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }

                override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val other = UUID.randomUUID()
        val user = "delete-fixture-${UUID.randomUUID()}"
        val digest =
            MessageDigest.getInstance("SHA-256").digest(user.toByteArray()).joinToString("") {
                "%02x".format(it)
            }
        val password = "synthetic backup password only"
        val ownerStaging = HistoryTransferFiles.temporary(context, account)
        val otherStaging = HistoryTransferFiles.temporary(context, other)
        val externalExport =
            File(root, "user-selected/Documents/keep.vipihistory").apply { parentFile!!.mkdirs() }
        val legacyUnscoped =
            File(context.noBackupFilesDir, "history-transfer/unattributed-legacy.vipihistory")
        val allGroupsV2Kinds =
            GroupsV2SenderKeys.ALL_VAULT_KINDS +
                listOf(
                    "group-approved",
                    GroupsMembership.KIND_APPROVED_EPOCH,
                    "group-membership-conflict",
                )
        val pronBucketFile =
            File(context.cacheDir, "${PronunciationStoreInstance.BUCKETS_DIR_NAME}/ar/01.vpack")
        val pronBloomFile =
            File(context.cacheDir, "${PronunciationStoreInstance.BLOOM_DIR_NAME}/ar-bloom-v1.bin")
        val pronPartialFile =
            File(
                context.noBackupFilesDir,
                "${PronunciationStoreInstance.CORE_DIR_NAME}/es-core-v1.vpack.partial",
            )
        try {
            MessageVault(context, account).use { target ->
                target.transaction {
                    target.put("test", "body", "secret".toByteArray())
                    for (kind in allGroupsV2Kinds) {
                        target.put(kind, "target-seed", "target-$kind".toByteArray())
                    }
                }
                HistoryBackupStore(target).export(ownerStaging, password)
            }
            // Seed Native Pronunciation Stage 2 buckets, Bloom filter, orphan .partial, and pref
            listOf(pronBucketFile, pronBloomFile, pronPartialFile).forEach {
                it.parentFile!!.mkdirs()
                it.writeBytes("vpack-seed".toByteArray())
            }
            NativePronunciationStore.setOfflineOnly(context, true)
            // This export outlives its transfer model, as after process death.
            ownerStaging.copyTo(externalExport)
            ownerStaging.copyTo(legacyUnscoped)
            val externalBytes = externalExport.readBytes()
            MessageVault(context, other).use { preserved ->
                preserved.transaction {
                    preserved.put("test", "body", "keep".toByteArray())
                    for (kind in allGroupsV2Kinds) {
                        preserved.put(kind, "other-seed", "keep-$kind".toByteArray())
                    }
                }
                HistoryBackupStore(preserved).export(otherStaging, password)
                val otherBytes = otherStaging.readBytes()
                PrivateRecords(context).write("profile-$digest", JSONObject().put("test", true))
                val record =
                    DeletionRecord(
                        account,
                        user,
                        "a".repeat(43),
                        System.currentTimeMillis(),
                        DeletionRecord.Phase.REQUESTED,
                    )
                AccountDeletion.eraseLocal(context, record)
                AccountDeletion.eraseLocal(context, record)
                assertFalse(File(context.noBackupFilesDir, "messages/$account").exists())
                assertFalse(ownerStaging.exists())
                assertFalse(ownerStaging.parentFile!!.exists())
                assertFalse("Stage 2 pronunciation buckets must be erased", pronBucketFile.exists())
                assertFalse("Stage 2 pronunciation Bloom must be erased", pronBloomFile.exists())
                assertFalse("Orphan .vpack.partial must be erased", pronPartialFile.exists())
                assertFalse(
                    "Offline-only pronunciation pref must be cleared",
                    NativePronunciationStore.isOfflineOnly(context),
                )
                assertArrayEquals(otherBytes, otherStaging.readBytes())
                assertArrayEquals(externalBytes, externalExport.readBytes())
                assertArrayEquals(externalBytes, legacyUnscoped.readBytes())
                assertEquals(
                    HistoryBackupCodec.Summary(0, 0),
                    HistoryBackupStore(preserved).validate(otherStaging, password).summary,
                )
                assertEquals(
                    HistoryBackupCodec.Summary(0, 0),
                    HistoryBackupCodec.inspect(externalExport, password, account).summary,
                )
                assertFalse(
                    KeyStore.getInstance("AndroidKeyStore")
                        .apply { load(null) }
                        .containsAlias("co.fallsoft.vipi.messages.$account")
                )
                assertNull(PrivateRecords(context).read("profile-$digest"))
                // Reopen target account vault -> zero residual Groups v2 records!
                MessageVault(context, account).use { reopenedTarget ->
                    reopenedTarget.transaction {
                        for (kind in allGroupsV2Kinds) {
                            assertTrue(
                                "Erased target account must have 0 rows in '$kind'",
                                reopenedTarget.ids(kind).isEmpty(),
                            )
                        }
                    }
                }
                // Other account's Groups v2 records must stay 100% intact!
                preserved.transaction {
                    assertArrayEquals("keep".toByteArray(), preserved.get("test", "body"))
                    for (kind in allGroupsV2Kinds) {
                        assertArrayEquals(
                            "Other account's '$kind' must remain untouched",
                            "keep-$kind".toByteArray(),
                            preserved.get(kind, "other-seed"),
                        )
                    }
                }
            }
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                listOf(account, other).forEach { deleteEntry("co.fallsoft.vipi.messages.$it") }
            }
        }
    }

    @Test
    fun clearRemovesOnlyItsCompletedTransferCopies() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "backup-cancel-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val other = UUID.randomUUID()
        try {
            val password = "synthetic backup cancellation password"
            val staged = HistoryTransferFiles.temporary(context, account)
            HistoryBackupCodec.write(staged, password, account) {}
            val exported = HistoryTransferFiles.temporary(context, account)
            staged.copyTo(exported)
            val otherActive = HistoryTransferFiles.temporary(context, other)
            HistoryBackupCodec.write(otherActive, password, other) {}
            val otherBytes = otherActive.readBytes()
            val model =
                HistoryBackupModel().also {
                    it.staged = staged
                    it.exported = exported
                    it.password = "not persisted"
                    it.confirmation = "not persisted"
                }
            model.clear()
            model.clear()
            assertFalse(staged.exists())
            assertFalse(exported.exists())
            assertArrayEquals(otherBytes, otherActive.readBytes())
            assertEquals(
                HistoryBackupCodec.Summary(0, 0),
                HistoryBackupCodec.inspect(otherActive, password, other).summary,
            )
            assertNull(model.staged)
            assertNull(model.exported)
            assertEquals("", model.password)
            assertEquals("", model.confirmation)
            assertFalse(
                HistoryTransferFiles.temporary(context, account)
                    .canonicalPath
                    .startsWith(otherActive.parentFile!!.canonicalPath + File.separator)
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun clearDuringEncryptedExportRemovesItsUnfinishedCopyAfterIoStops() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root =
            File(base.cacheDir, "backup-active-cancel-${UUID.randomUUID()}").apply { mkdirs() }
        val context =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val other = UUID.randomUUID()
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val model = HistoryBackupModel()
        var exporting: Job? = null
        try {
            val password = "synthetic active export password"
            val owned = HistoryTransferFiles.temporary(context, account)
            val otherActive = HistoryTransferFiles.temporary(context, other)
            HistoryBackupCodec.write(otherActive, password, other) {}
            val otherBytes = otherActive.readBytes()
            MessageVault(context, account).use { vault ->
                exporting =
                    launch(Dispatchers.Main) {
                        model.prepareExport(owned) { file ->
                            val activeJob = currentCoroutineContext()[Job]!!
                            withContext(Dispatchers.IO) {
                                var checks = 0
                                HistoryBackupStore(vault).export(file, password) {
                                    // Stop after the codec has encrypted its metadata,
                                    // while the actual export still owns the output.
                                    if (++checks >= 2) {
                                        entered.complete(Unit)
                                        check(release.await(10, TimeUnit.SECONDS)) {
                                            "Export cancellation fixture timed out"
                                        }
                                    }
                                    activeJob.ensureActive()
                                }
                            }
                        }
                    }
                withContext(Dispatchers.Main) { model.job = exporting }
                // Wait for actual encrypted output after the full password KDF on this device.
                withTimeout(120_000) { entered.await() }
                assertTrue(owned.exists())
                withContext(Dispatchers.Main) {
                    model.clear()
                    model.clear()
                }
                release.countDown()
                withTimeout(15_000) { exporting!!.join() }
                assertTrue(exporting!!.isCancelled)
                assertFalse(owned.exists())
                assertNull(model.exported)
                assertArrayEquals(otherBytes, otherActive.readBytes())
                assertEquals(
                    HistoryBackupCodec.Summary(0, 0),
                    HistoryBackupCodec.inspect(otherActive, password, other).summary,
                )
            }
        } finally {
            release.countDown()
            withContext(NonCancellable) { exporting?.cancelAndJoin() }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun cannotFinishUntilSavedSignInIsRemoved() = runBlocking {
        withContext(Dispatchers.Main) {
            val store = Store()
            val api = Transport()
            var attempts = 0
            val manager =
                AccountDeletion(
                    store,
                    api,
                    {},
                    {
                        attempts++
                        if (attempts == 1) throw IOException()
                    },
                )
            manager.begin(UUID.randomUUID(), "user_qa") {}
            api.statusBlock = { reply(it.account) }
            manager.resume()
            manager.finish()
            assertTrue(manager.active)
            assertFalse(manager.pending!!.localErased)
            manager.resume()
            manager.finish()
            assertFalse(manager.active)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun eraseLocalWipesPhase6ArtifactsWorkersNotificationsPrefsAndActiveCall() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(
            base.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        val root = File(base.cacheDir, "delete-phase6-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val user = "delete-phase6-${UUID.randomUUID().toString().take(8)}"
        val clipsDir = File(base.cacheDir, "call-instant-clips").apply { mkdirs() }
        val clipFile =
            File(clipsDir, "clip-erasure-test.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val speechLease = PrivateSpeechCache.register(base, files = true) {}
        val speechFile = speechLease.access { dir ->
            File(dir, "tts-secret.wav").apply { writeText("secret") }
        }
        val nm = base.getSystemService(NotificationManager::class.java)
        val wm = WorkManager.getInstance(base)
        val mainPrefs = base.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val legacyCaptionPrefs =
            base.getSharedPreferences("vipi_voice_captions", Context.MODE_PRIVATE)
        val controller = VoiceCallController.ensureInitialized(base)

        try {
            // Seed pending CallMeReminderWorker & MessageReminderWorker jobs.
            CallMeReminderWorker.scheduleSnooze(
                base,
                user,
                peer,
                "ping-erase-1",
                delayMs = 300_000L,
            )
            MessageReminderWorker.schedule(
                context = base,
                accountUserId = user,
                ref = ConversationRef.Direct(peer),
                messageId = msgId,
                preset = ReminderPreset.IN_ONE_HOUR,
            )
            // Wait until WorkManager records them as ENQUEUED.
            val enqueuedDeadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < enqueuedDeadline) {
                val cm =
                    wm.getWorkInfosByTag(CallMeReminderWorker.GLOBAL_TAG).get(2, TimeUnit.SECONDS)
                val mr =
                    wm.getWorkInfosByTag(SavedMessageWorkName.GLOBAL_TAG).get(2, TimeUnit.SECONDS)
                if (
                    cm.any { it.state == WorkInfo.State.ENQUEUED } &&
                        mr.any { it.state == WorkInfo.State.ENQUEUED }
                )
                    break
                Thread.sleep(30L)
            }

            // Seed posted message notification (ID=1, tag prefix "vipi-message-").
            val postedTag = "vipi-message-${UUID.randomUUID()}"
            val notif =
                NotificationCompat.Builder(base, NotificationTaxonomy.CHANNEL_DM_MESSAGES)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle("Test")
                    .setContentText("Secret")
                    .build()
            NotificationManagerCompat.from(base).notify(postedTag, 1, notif)
            val postedDeadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.none { it.tag == postedTag } &&
                    System.currentTimeMillis() < postedDeadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue(nm.activeNotifications.any { it.tag == postedTag })

            // Seed SharedPreferences (voice captions opt-in, vision labels, previews, invite,
            // legacy).
            VoiceCaptionOptInPrefs.shared(base).setEnabled(true)
            mainPrefs
                .edit()
                .putBoolean("photo_vision_labels_enabled", true)
                .putBoolean("pendingNotificationPreviews", true)
                .putString("invitationUsername", "secret_friend")
                .commit()
            legacyCaptionPrefs.edit().putBoolean("enabled", true).commit()

            // Seed an active incoming call in VoiceCallController via real onIncomingSignal()
            // backed by a real SQLCipher vault with peer marked trusted.
            val tokenBefore = ChatMediaDrawerStore.currentPurgeToken()
            val offerSdp =
                "v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n" +
                    "a=ice-ufrag:testufrag\r\na=ice-pwd:testpassword123456789012\r\n" +
                    "a=fingerprint:sha-256 00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:" +
                    "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF\r\na=rtpmap:111 opus/48000/2\r\n"
            MessageVault(isolated, account).use { trustVault ->
                trustVault.transaction {
                    MessageRequests.markAcceptedInTransaction(trustVault, peer)
                }
                val callBridge =
                    object : CallSignalingBridge {
                        override val accountId: UUID = account
                        override val vault: VaultStore = trustVault
                        override val blockedPeers: Set<UUID> = emptySet()
                        override val peersNeedingRecovery: Set<UUID> = emptySet()

                        override fun peerDisplayName(peer: UUID): String = "Alice"

                        override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
                            TurnCredentialsClient.fallbackResult()

                        override fun sendSignal(peer: UUID, signal: CallSignalPayload) = Unit

                        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
                    }
                val nowMs = System.currentTimeMillis()
                val offerSignal =
                    CallSignalPayload(
                        callId = UUID.randomUUID().toString(),
                        type = CallSignalType.OFFER,
                        sentAtMs = nowMs,
                        sdp = offerSdp,
                    )
                instrumentation.runOnMainSync {
                    assertTrue(controller.onIncomingSignal(callBridge, peer, offerSignal, nowMs))
                }
            }
            assertNotNull("Active call must exist before eraseLocal", controller.activeCall)

            // Execute real AccountDeletion.eraseLocal!
            val record =
                DeletionRecord(
                    account,
                    user,
                    "a".repeat(43),
                    System.currentTimeMillis(),
                    DeletionRecord.Phase.REQUESTED,
                )
            AccountDeletion.eraseLocal(isolated, record)
            // Wait for main-looper onAccountSignedOut() teardown posted by eraseLocal.
            instrumentation.runOnMainSync {}

            // Verify EVERY single Phase 6 artifact is wiped/cancelled/bumped!
            assertFalse("call-instant-clips file must be deleted", clipFile.exists())
            assertFalse("call-instant-clips directory must be deleted", clipsDir.exists())
            assertFalse("PrivateSpeechCache file must be deleted", speechFile.exists())
            assertTrue(
                "ChatMediaDrawerStore purge epoch must advance",
                ChatMediaDrawerStore.currentPurgeToken() > tokenBefore,
            )
            assertNull("Active voice call must be torn down on eraseLocal", controller.activeCall)

            assertFalse(VoiceCaptionOptInPrefs.shared(base).isEnabled())
            assertFalse(mainPrefs.contains("voice_note_captions_opt_in_enabled"))
            assertFalse(mainPrefs.contains("photo_vision_labels_enabled"))
            assertFalse(mainPrefs.contains("pendingNotificationPreviews"))
            assertFalse(mainPrefs.contains("invitationUsername"))
            assertTrue(legacyCaptionPrefs.all.isEmpty())

            // Verify both WorkManager reminder queues are cancelled.
            val cancelDeadline = System.currentTimeMillis() + 5_000L
            var cmActive = true
            var mrActive = true
            while ((cmActive || mrActive) && System.currentTimeMillis() < cancelDeadline) {
                cmActive =
                    wm.getWorkInfosByTag(CallMeReminderWorker.GLOBAL_TAG)
                        .get(2, TimeUnit.SECONDS)
                        .any { !it.state.isFinished }
                mrActive =
                    wm.getWorkInfosByTag(SavedMessageWorkName.GLOBAL_TAG)
                        .get(2, TimeUnit.SECONDS)
                        .any { !it.state.isFinished }
                if (cmActive || mrActive) Thread.sleep(40L)
            }
            assertFalse("CallMeReminderWorker jobs must be cancelled", cmActive)
            assertFalse("MessageReminderWorker jobs must be cancelled", mrActive)

            // Verify posted notification is cleared.
            val notifClearDeadline = System.currentTimeMillis() + 3_000L
            while (
                nm.activeNotifications.any { it.tag == postedTag } &&
                    System.currentTimeMillis() < notifClearDeadline
            ) {
                Thread.sleep(30L)
            }
            assertFalse(
                "Posted notification must be cleared on eraseLocal",
                nm.activeNotifications.any { it.tag == postedTag },
            )
        } finally {
            runCatching { speechLease.close() }
            runCatching { controller.onAccountSignedOut() }
            runCatching { NotificationManagerCompat.from(base).cancelAll() }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }
}
