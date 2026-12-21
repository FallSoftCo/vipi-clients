package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Network
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.StrictModeGuard
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.DrawerBucket
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.TimelineDayEntry
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.resolveDebouncedLinkPreview
import co.fallsoft.vipi.chat.runWithBoundedSqliteBusyRetry
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultBusyException
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupChangedCoalescer
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.SyncInboxOutcome
import co.fallsoft.vipi.notifications.resolveInboxWorkerResult
import co.fallsoft.vipi.notifications.shouldPostFallbackAlert
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.NetworkCallbackRegistry
import co.fallsoft.vipi.transport.OutboxNetworkMonitor
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorContext
import co.fallsoft.vipi.transport.VipiErrorCopy
import java.io.Closeable
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class A5a2OutboxErrorsAndGuardsUnitTest {

    private val allLocaleDirs =
        listOf(
            "values",
            "values-ar",
            "values-de",
            "values-es",
            "values-fr",
            "values-it",
            "values-ja",
            "values-ko",
            "values-pt",
            "values-pt-rBR",
            "values-pt-rPT",
            "values-sw",
            "values-zh",
            "values-zh-rTW",
        )

    private fun parseStringsXml(localeDir: String): Map<String, String> {
        val file = File("src/main/res/$localeDir/strings.xml")
        assertTrue("Missing ${file.path}", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            map[el.getAttribute("name")] = el.textContent.orEmpty()
        }
        return map
    }

    private fun stringIdToNameMap(): Map<Int, String> =
        R.string::class.java.fields.associate { field -> field.getInt(null) to field.name }

    @Test
    fun vipiErrorCopyMapsAllRealBackendCodesAcrossAll14Locales() {
        val idToName = stringIdToNameMap()
        val localizedByDir = allLocaleDirs.associateWith(::parseStringsXml)
        val snakeCodeRegex = Regex("""\b[a-z]+_[a-z0-9_]+\b""")

        assertTrue(VipiErrorCopy.mappedBackendCodes.size >= 155)
        for ((code, descriptor) in VipiErrorCopy.mappedBackendCodes) {
            val keyName = idToName[descriptor.stringRes]
            assertNotNull("Missing R.string name for code '$code'", keyName)
            for (dir in allLocaleDirs) {
                val value = localizedByDir.getValue(dir)[keyName]
                assertTrue(
                    "Missing/blank translation for '$code' -> '$keyName' in $dir",
                    !value.isNullOrBlank(),
                )
                assertFalse(
                    "Raw backend code leaked into $dir '$keyName': $value",
                    value!!.contains(code) || snakeCodeRegex.containsMatchIn(value),
                )
            }
        }

        // Terminal vs retryable classification checks.
        assertTrue(VipiErrorCopy.descriptor("media_too_large", 413)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("device_revoked", 401)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("group_unavailable", 404)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("key_id_reuse", 409)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("invalid_inbox_cursor", 400)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("invalid_push_registration", 400)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("identity_link_unavailable", 404)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("media_direct_upload_required", 400)!!.isTerminal)
        assertTrue(VipiErrorCopy.descriptor("media_direct_download_required", 400)!!.isTerminal)

        assertFalse(VipiErrorCopy.descriptor("stale_group_epoch", 409)!!.isTerminal)
        assertFalse(VipiErrorCopy.descriptor("too_many_requests", 429)!!.isTerminal)
        assertFalse(VipiErrorCopy.descriptor("service_unavailable", 503)!!.isTerminal)
        assertFalse(VipiErrorCopy.descriptor("media_busy", 503)!!.isTerminal)
        assertFalse(VipiErrorCopy.descriptor("media_not_ready", 409)!!.isTerminal)
        assertFalse(VipiErrorCopy.descriptor("recipient_keys_unavailable", 409)!!.isTerminal)

        // Context overrides matching iOS I7.
        assertEquals(
            R.string.group_error_identity_changed,
            VipiErrorCopy.descriptor("recipient_identity_changed", 409, VipiErrorContext.GROUP)!!
                .stringRes,
        )
        assertEquals(
            R.string.chat_message_delivery_failed,
            VipiErrorCopy.descriptor("recipient_identity_changed", 409, VipiErrorContext.DIRECT)!!
                .stringRes,
        )
        assertEquals(
            R.string.error_auth_rate_limited,
            VipiErrorCopy.descriptor("too_many_requests", 429, VipiErrorContext.AUTH)!!.stringRes,
        )
        assertEquals(
            R.string.error_auth_rate_limited,
            VipiErrorCopy.descriptor("unknown_limit", 429, VipiErrorContext.INVITATION)!!.stringRes,
        )

        // HTTP status fallbacks.
        assertEquals(R.string.error_too_large, VipiErrorCopy.descriptor("x", 413)!!.stringRes)
        assertEquals(
            R.string.chat_rate_limited_notice,
            VipiErrorCopy.descriptor("x", 429)!!.stringRes,
        )
        assertEquals(
            R.string.auth_reconnect_required,
            VipiErrorCopy.descriptor("x", 401)!!.stringRes,
        )
        assertEquals(
            R.string.error_permission_denied,
            VipiErrorCopy.descriptor("x", 403)!!.stringRes,
        )
        assertEquals(
            R.string.error_item_unavailable,
            VipiErrorCopy.descriptor("x", 404)!!.stringRes,
        )
        for (status in listOf(408, 500, 502, 503, 504, 507)) {
            assertEquals(
                R.string.error_temp_unavailable,
                VipiErrorCopy.descriptor("x", status)!!.stringRes,
            )
            assertFalse(VipiErrorCopy.descriptor("x", status)!!.isTerminal)
        }
        assertNull(VipiErrorCopy.descriptor("unknown_code", 418))

        // GroupsSession.explanation delegates cleanly to VipiErrorCopy.
        assertEquals(
            VipiErrorCopy.descriptor("stale_group_epoch", 409, VipiErrorContext.GROUP)!!.fallback,
            GroupsSession.explanation(ServiceFailure(409, "stale_group_epoch")),
        )
        assertEquals(
            VipiErrorCopy.descriptor("group_unavailable", 404, VipiErrorContext.GROUP)!!.fallback,
            GroupsSession.explanation(ServiceFailure(404, "group_unavailable")),
        )
        assertEquals(
            VipiErrorCopy.descriptor("media_too_large", 413, VipiErrorContext.GROUP)!!.fallback,
            GroupsSession.explanation(ServiceFailure(413, "media_too_large")),
        )
        assertEquals(
            VipiErrorCopy.descriptor("device_revoked", 401, VipiErrorContext.GROUP)!!.fallback,
            GroupsSession.explanation(ServiceFailure(401, "device_revoked")),
        )
        assertEquals(
            VipiErrorCopy.descriptor("recipient_identity_changed", 409, VipiErrorContext.GROUP)!!
                .fallback,
            GroupsSession.explanation(PeerIdentityChanged(UUID.randomUUID())),
        )
    }

    @Test
    fun outboxNetworkMonitorFiresOncePerReconnectAndUnregistersOnClose() {
        val registered = AtomicInteger(0)
        val unregistered = AtomicInteger(0)
        var lostCb: ((Network?) -> Unit)? = null
        var availableCb: ((Network?) -> Unit)? = null
        val registry =
            object : NetworkCallbackRegistry {
                override fun register(
                    onLost: (Network?) -> Unit,
                    onValidatedAvailable: (Network?) -> Unit,
                ): Closeable {
                    registered.incrementAndGet()
                    lostCb = onLost
                    availableCb = onValidatedAvailable
                    return Closeable { unregistered.incrementAndGet() }
                }
            }
        val triggers = AtomicInteger(0)
        val monitor =
            OutboxNetworkMonitor(
                registry = registry,
                initiallyConnected = true,
                onReconnected = { triggers.incrementAndGet() },
            )
        monitor.start()
        monitor.start()
        assertEquals(1, registered.get())

        // Repeated validated event while already online does not spam reconnect.
        monitor.onNetworkValidated("netA")
        assertEquals(0, triggers.get())

        // Offline -> online triggers once.
        monitor.onNetworkLost("netA")
        monitor.onNetworkValidated("netA")
        monitor.onNetworkValidated("netA")
        assertEquals(1, triggers.get())

        // Network handoff A -> B triggers once.
        monitor.onNetworkValidated("netB")
        assertEquals(2, triggers.get())

        // Unregister is idempotent and suppresses post-close callbacks.
        monitor.close()
        monitor.close()
        assertEquals(1, unregistered.get())
        lostCb?.invoke(null)
        availableCb?.invoke(null)
        assertEquals(2, triggers.get())

        // Starting offline fires immediately on first validated connection.
        val offlineTriggers = AtomicInteger(0)
        val offlineMonitor =
            OutboxNetworkMonitor(
                registry = registry,
                initiallyConnected = false,
                onReconnected = { offlineTriggers.incrementAndGet() },
            )
        offlineMonitor.start()
        offlineMonitor.onNetworkValidated("netC")
        offlineMonitor.onNetworkValidated("netC")
        assertEquals(1, offlineTriggers.get())
        offlineMonitor.close()
    }

    @Test
    fun retryFailedMessageReusesDraftUuidAndReplacesOutgoingWithAttachmentSafely() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val history = ConversationHistory(vault)
        val journal = MessageJournal(vault)
        val now = 1_760_000_000_000L
        val attachment =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { 7 },
                original = MediaPart(UUID.randomUUID(), "original", 100L, 128L, "a".repeat(64)),
                thumbnail = null,
                filename = "photo.jpg",
                contentType = "image/jpeg",
                width = 10,
                height = 10,
            )

        // 1. Failed draft with attachment reuses its UUID in place without duplicating rows.
        val draftId = UUID.randomUUID()
        journal.saveDraft(
            id = draftId,
            recipient = peer,
            text = "Draft with photo",
            createdAt = now,
            now = now,
            attachments = listOf(attachment),
        )
        vault.put(
            "draft",
            draftId.toString(),
            DraftChat.parse(vault.get("draft", draftId.toString())!!)
                .copy(state = "failed")
                .encode(),
        )
        val retriedDraftId = journal.retryFailedMessage(draftId, peer, now + 5_000L)
        assertEquals(draftId, retriedDraftId)
        assertEquals("queued", journal.draft(draftId)?.state)
        assertEquals(listOf(attachment), journal.draft(draftId)?.attachments)
        assertEquals(1, history.messages(peer).size)

        // 2. Expired failed draft transitions to expired and returns null.
        val oldId = UUID.randomUUID()
        journal.saveDraft(oldId, peer, "Old draft", now, now)
        vault.put(
            "draft",
            oldId.toString(),
            DraftChat.parse(vault.get("draft", oldId.toString())!!).copy(state = "failed").encode(),
        )
        assertNull(journal.retryFailedMessage(oldId, peer, now + MessageJournal.TTL + 1L))
        assertEquals("expired", journal.draft(oldId)?.state)

        // 3. Failed outgoing with attachment + quote gets replaced cleanly with a new UUID.
        val peer2 = UUID.randomUUID()
        val outgoingId = UUID.randomUUID()
        val features =
            ChatFeatures(reply = MessageQuote(UUID.randomUUID(), peer2, "text", "Prior message"))
        val stored =
            StoredChat(
                envelope =
                    ChatEnvelope(
                        outgoingId,
                        account,
                        peer2,
                        now,
                        4,
                        ByteArray(64) { 3 },
                    ),
                text = "Photo reply",
                state = "failed",
                attachments = listOf(attachment),
                features = features,
                silent = true,
            )
        vault.put("outgoing", outgoingId.toString(), stored.encode())
        vault.put("pending", outgoingId.toString(), byteArrayOf(1))
        ConversationHistory.record(vault, "outgoing", outgoingId, peer2, now)
        assertEquals(1, history.messages(peer2).size)

        val retryNow = now + 10_000L
        val replacementId = journal.retryFailedMessage(outgoingId, peer2, retryNow)
        assertNotNull(replacementId)
        assertNotEquals(outgoingId, replacementId)
        assertNull(vault.get("outgoing", outgoingId.toString()))
        assertNull(vault.get("pending", outgoingId.toString()))

        val replacement = journal.draft(replacementId!!)
        assertNotNull(replacement)
        assertEquals("queued", replacement!!.state)
        assertEquals("Photo reply", replacement.text)
        assertEquals(listOf(attachment), replacement.attachments)
        assertEquals(features, replacement.features)
        assertTrue(replacement.silent)
        val threadMessages = history.messages(peer2)
        assertEquals(1, threadMessages.size)
        assertEquals(replacementId, threadMessages.single().id)
        assertEquals(replacementId, history.threads().first { it.peer == peer2 }.latest?.id)

        // 4. Non-failed outgoing message is untouched and returns null.
        val sentId = UUID.randomUUID()
        vault.put(
            "outgoing",
            sentId.toString(),
            stored.copy(envelope = stored.envelope.copy(id = sentId), state = "accepted").encode(),
        )
        assertNull(journal.retryFailedMessage(sentId, peer2, retryNow + 1_000L))
        assertEquals("accepted", journal.outgoing(sentId)?.state)
    }

    @Test
    fun boundedSqliteBusyRetryTerminatesAfterMaxAttempts() = runBlocking {
        val attempts = AtomicInteger(0)
        val delays = mutableListOf<Long>()
        var threwBusy = false
        try {
            runWithBoundedSqliteBusyRetry(
                maxAttempts = 3,
                baseDelayMs = 10L,
                delayFn = { delays += it },
            ) {
                attempts.incrementAndGet()
                throw VaultBusyException(IllegalStateException("SQLITE_BUSY"))
            }
        } catch (_: VaultBusyException) {
            threwBusy = true
        }
        assertTrue(threwBusy)
        assertEquals(4, attempts.get())
        assertEquals(listOf(10L, 20L, 30L), delays)

        val recoverAttempts = AtomicInteger(0)
        runWithBoundedSqliteBusyRetry(maxAttempts = 3, baseDelayMs = 5L, delayFn = {}) {
            if (recoverAttempts.incrementAndGet() < 3) {
                throw VaultBusyException(IllegalStateException("database is locked"))
            }
        }
        assertEquals(3, recoverAttempts.get())

        val fatalAttempts = AtomicInteger(0)
        var threwFatal = false
        try {
            runWithBoundedSqliteBusyRetry(maxAttempts = 3, baseDelayMs = 5L, delayFn = {}) {
                fatalAttempts.incrementAndGet()
                throw IllegalStateException("permanent error")
            }
        } catch (_: IllegalStateException) {
            threwFatal = true
        }
        assertTrue(threwFatal)
        assertEquals(1, fatalAttempts.get())

        val cancelAttempts = AtomicInteger(0)
        var threwCancel = false
        try {
            runWithBoundedSqliteBusyRetry(maxAttempts = 3, baseDelayMs = 5L, delayFn = {}) {
                cancelAttempts.incrementAndGet()
                throw CancellationException("stopped")
            }
        } catch (_: CancellationException) {
            threwCancel = true
        }
        assertTrue(threwCancel)
        assertEquals(1, cancelAttempts.get())
    }

    @Test
    fun timelineDayDividerAssignsUniqueKeysForOutOfOrderSameDayCollisions() {
        val d1Am = Instant.parse("2026-12-20T09:00:00Z").toEpochMilli()
        val d2Am = Instant.parse("2026-12-21T09:00:00Z").toEpochMilli()
        val d1Pm = Instant.parse("2026-12-20T15:00:00Z").toEpochMilli()
        val d2Pm = Instant.parse("2026-12-21T15:00:00Z").toEpochMilli()
        val d1Eve = Instant.parse("2026-12-20T21:00:00Z").toEpochMilli()

        val items =
            listOf(
                "m1" to d1Am,
                "m2" to d2Am,
                "m3" to d1Pm,
                "m4" to d2Pm,
                "m5" to d1Eve,
            )
        val entries =
            buildTimelineEntries(
                items = items,
                timestampMs = { it.second },
                id = { it.first },
                zoneId = ZoneOffset.UTC,
            )
        val keys = entries.map { it.stableKey }
        assertEquals("Duplicate LazyColumn keys found: $keys", keys.size, keys.toSet().size)
        val dividers = entries.filterIsInstance<TimelineDayEntry.DayDivider>().map { it.stableKey }
        assertEquals(
            listOf(
                "day-2026-12-20",
                "day-2026-12-21",
                "day-2026-12-20#1",
                "day-2026-12-21#1",
                "day-2026-12-20#2",
            ),
            dividers,
        )

        val normal =
            buildTimelineEntries(
                items = listOf("a" to d1Am, "b" to d1Pm, "c" to d2Am),
                timestampMs = { it.second },
                id = { it.first },
                zoneId = ZoneOffset.UTC,
            )
        assertEquals(
            listOf("day-2026-12-20", "day-2026-12-21"),
            normal.filterIsInstance<TimelineDayEntry.DayDivider>().map { it.stableKey },
        )
    }

    @Test
    fun groupChangedEventSingleFlightCoalescesBurstsAndTracksMaxSeqEpoch() = runBlocking {
        val groupId = UUID.randomUUID()
        val coalescer = GroupChangedCoalescer()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val activeCalls = AtomicInteger(0)
        val maxConcurrency = AtomicInteger(0)
        val observed = java.util.concurrent.CopyOnWriteArrayList<Pair<Long, Int>>()
        var closed = false

        val jobs =
            listOf(
                async {
                    coalescer.dispatch(groupId, seq = 2, epoch = 2, isClosed = { closed }) { _, s, e
                        ->
                        val c = activeCalls.incrementAndGet()
                        maxConcurrency.accumulateAndGet(c, ::maxOf)
                        try {
                            observed += s to e
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                        } finally {
                            activeCalls.decrementAndGet()
                        }
                    }
                },
                async {
                    firstStarted.await()
                    coalescer.dispatch(groupId, seq = 5, epoch = 3, isClosed = { closed }) { _, s, e
                        ->
                        observed += s to e
                    }
                },
                async {
                    firstStarted.await()
                    coalescer.dispatch(groupId, seq = 3, epoch = 2, isClosed = { closed }) { _, s, e
                        ->
                        observed += s to e
                    }
                },
                async {
                    firstStarted.await()
                    coalescer.dispatch(groupId, seq = 8, epoch = 3, isClosed = { closed }) { _, s, e
                        ->
                        observed += s to e
                    }
                },
                async {
                    firstStarted.await()
                    coalescer.dispatch(groupId, seq = 4, epoch = 4, isClosed = { closed }) { _, s, e
                        ->
                        observed += s to e
                    }
                },
            )
        firstStarted.await()
        delay(30)
        assertEquals("Only 1 pass must run concurrently", 1, maxConcurrency.get())
        releaseFirst.complete(Unit)
        jobs.awaitAll()
        assertEquals("Burst must coalesce to single-flight", 1, maxConcurrency.get())
        assertEquals(listOf(2L to 2, 8L to 4), observed.toList())
        closed = true
        coalescer.clear()

        // Non-cancellation error must not wedge running or loop infinitely.
        var closed2 = false
        val failedOnce = AtomicInteger(0)
        val reported = java.util.concurrent.CopyOnWriteArrayList<Exception>()
        coalescer.dispatch(
            groupId = groupId,
            seq = 10,
            epoch = 5,
            isClosed = { closed2 },
            onError = { reported += it },
        ) { _, _, _ ->
            failedOnce.incrementAndGet()
            throw IllegalStateException("transient boom")
        }
        assertEquals(1, failedOnce.get())
        assertEquals(1, reported.size)
        var recovered = false
        coalescer.dispatch(groupId, seq = 11, epoch = 5, isClosed = { closed2 }) { _, s, e ->
            recovered = (s == 11L && e == 5)
        }
        assertTrue("Coalescer must not stay wedged after error", recovered)
    }

    @Test
    fun retryFailedMessageUpdatesDrawerCountsWithoutGhostRows() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val history = ConversationHistory(vault)
        val journal = MessageJournal(vault)
        val now = 1_760_000_000_000L
        val ref = ConversationRef.Direct(peer)
        val photo =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { 9 },
                original = MediaPart(UUID.randomUUID(), "original", 200L, 228L, "b".repeat(64)),
                thumbnail = null,
                filename = "trip.jpg",
                contentType = "image/jpeg",
                width = 32,
                height = 32,
            )
        val preview = LinkSnapshot("https://example.com/trip", "Trip", "example.com")
        val failedId = UUID.randomUUID()
        val stored =
            StoredChat(
                envelope = ChatEnvelope(failedId, account, peer, now, 4, ByteArray(64) { 4 }),
                text = "Look https://example.com/trip",
                state = "failed",
                attachments = listOf(photo),
                features = ChatFeatures(preview = preview),
            )
        vault.put("outgoing", failedId.toString(), stored.encode())
        vault.put("pending", failedId.toString(), byteArrayOf(1))
        ConversationHistory.record(vault, "outgoing", failedId, peer, now)
        ChatMediaDrawerStore.indexDirectMessageInTransaction(
            vault = vault,
            peer = peer,
            messageId = failedId,
            timestampMs = now,
            outgoing = true,
            senderId = account,
            text = stored.text,
            preview = preview,
            attachments = stored.attachments,
        )
        val beforeCounts = ChatMediaDrawerStore.readCounts(vault, ref)
        assertEquals(1, beforeCounts.counts[DrawerBucket.PHOTOS] ?: 0)
        assertEquals(1, beforeCounts.counts[DrawerBucket.ARTICLES] ?: 0)

        val replacementId = journal.retryFailedMessage(failedId, peer, now + 5_000L)
        assertNotNull(replacementId)
        assertNotEquals(failedId, replacementId)
        val afterCounts = ChatMediaDrawerStore.readCounts(vault, ref)
        assertEquals(1, afterCounts.counts[DrawerBucket.PHOTOS] ?: 0)
        assertEquals(1, afterCounts.counts[DrawerBucket.ARTICLES] ?: 0)
        val mediaPage = ChatMediaDrawerStore.pageEntries(vault, ref, DrawerBucket.PHOTOS)
        assertEquals(listOf(replacementId), mediaPage.entries.map { it.messageId })
        val linksPage = ChatMediaDrawerStore.pageEntries(vault, ref, DrawerBucket.ARTICLES)
        assertEquals(listOf(replacementId), linksPage.entries.map { it.messageId })
        assertEquals(1, history.messages(peer).size)
    }

    @Test
    fun retryFailedMessagePreservesLatestOnNonLatestAndBackwardNtp() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val history = ConversationHistory(vault)
        val journal = MessageJournal(vault)
        val t100 = 1_760_000_100_000L
        val t200 = 1_760_000_200_000L
        val t300 = 1_760_000_300_000L
        val t400 = 1_760_000_400_000L

        // Case A: non-latest failed message retried leaves newer accepted message as thread latest.
        val oldFailed = UUID.randomUUID()
        val newerAccepted = UUID.randomUUID()
        vault.put(
            "outgoing",
            oldFailed.toString(),
            StoredChat(
                    ChatEnvelope(oldFailed, account, peer, t100, 4, ByteArray(64) { 1 }),
                    "old",
                    "failed",
                )
                .encode(),
        )
        ConversationHistory.record(vault, "outgoing", oldFailed, peer, t100)
        vault.put(
            "outgoing",
            newerAccepted.toString(),
            StoredChat(
                    ChatEnvelope(newerAccepted, account, peer, t300, 4, ByteArray(64) { 2 }),
                    "new",
                    "accepted",
                )
                .encode(),
        )
        ConversationHistory.record(vault, "outgoing", newerAccepted, peer, t300)

        val retriedOld = journal.retryFailedMessage(oldFailed, peer, t200)
        assertNotNull(retriedOld)
        val threadAfterA = history.threads().first { it.peer == peer }
        assertEquals(newerAccepted, threadAfterA.latest?.id)
        assertEquals(2, history.messages(peer).size)

        // Case B: latest failed message retried after NTP stepped backward does NOT regress latest.
        val peer2 = UUID.randomUUID()
        val acceptedAt300 = UUID.randomUUID()
        val failedAt400 = UUID.randomUUID()
        vault.put(
            "outgoing",
            acceptedAt300.toString(),
            StoredChat(
                    ChatEnvelope(acceptedAt300, account, peer2, t300, 4, ByteArray(64) { 3 }),
                    "keep",
                    "accepted",
                )
                .encode(),
        )
        ConversationHistory.record(vault, "outgoing", acceptedAt300, peer2, t300)
        vault.put(
            "outgoing",
            failedAt400.toString(),
            StoredChat(
                    ChatEnvelope(failedAt400, account, peer2, t400, 4, ByteArray(64) { 4 }),
                    "fail",
                    "failed",
                )
                .encode(),
        )
        ConversationHistory.record(vault, "outgoing", failedAt400, peer2, t400)
        val retriedBackward = journal.retryFailedMessage(failedAt400, peer2, t200)
        assertNotNull(retriedBackward)
        val threadAfterB = history.threads().first { it.peer == peer2 }
        assertEquals(acceptedAt300, threadAfterB.latest?.id)
        assertEquals(2, history.messages(peer2).size)
    }

    @Test
    fun inboxWorkerFailsTerminallyWithoutRetryOnStorageFault() {
        val gen = UUID.randomUUID()
        assertEquals(
            androidx.work.ListenableWorker.Result.failure(),
            resolveInboxWorkerResult(SyncInboxOutcome.STORAGE_FAULT, runAttemptCount = 0),
        )
        assertFalse(
            shouldPostFallbackAlert(
                outcome = SyncInboxOutcome.STORAGE_FAULT,
                runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                urgency = "message",
                expectedUser = "u1",
                startedGeneration = gen,
                currentGeneration = gen,
                notificationsAllowed = true,
                isCurrentAccount = { true },
                hasPendingDeletion = { false },
            )
        )
        assertEquals(
            androidx.work.ListenableWorker.Result.success(),
            resolveInboxWorkerResult(SyncInboxOutcome.COMPLETE, runAttemptCount = 0),
        )
        assertFalse(
            shouldPostFallbackAlert(
                outcome = SyncInboxOutcome.COMPLETE,
                runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                urgency = "message",
                expectedUser = "u1",
                startedGeneration = gen,
                currentGeneration = gen,
                notificationsAllowed = true,
                isCurrentAccount = { true },
                hasPendingDeletion = { false },
            )
        )
        assertEquals(
            androidx.work.ListenableWorker.Result.retry(),
            resolveInboxWorkerResult(SyncInboxOutcome.RETRY, runAttemptCount = 0),
        )
        assertTrue(
            shouldPostFallbackAlert(
                outcome = SyncInboxOutcome.RETRY,
                runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                urgency = "message",
                expectedUser = "u1",
                startedGeneration = gen,
                currentGeneration = gen,
                notificationsAllowed = true,
                isCurrentAccount = { true },
                hasPendingDeletion = { false },
            )
        )
        assertEquals(
            androidx.work.ListenableWorker.Result.failure(),
            resolveInboxWorkerResult(
                SyncInboxOutcome.RETRY,
                runAttemptCount = InboxWorker.MAX_TRANSIENT_RETRY_ATTEMPTS,
            ),
        )
    }

    @Test
    fun actionComposerDebouncedLinkPreviewCancelsStaleAndGuardsGeneration() = runBlocking {
        val generation = AtomicInteger(1)
        val fetchCount = AtomicInteger(0)

        // Superseded before debounce finishes: fetch must never execute.
        val superseded = async {
            resolveDebouncedLinkPreview(
                url = "https://example.com/a",
                debounceMs = 60L,
                token = 1,
                currentToken = { generation.get() },
                fetch = {
                    fetchCount.incrementAndGet()
                    LinkSnapshot("https://example.com/a", "example.com", "Title")
                },
            )
        }
        generation.set(2)
        assertEquals(false to null, superseded.await())
        assertEquals(0, fetchCount.get())

        // Generation advances while HTTP fetch is in flight: stale snapshot is dropped.
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val inFlight = async {
            resolveDebouncedLinkPreview(
                url = "https://example.com/b",
                debounceMs = 0L,
                token = 2,
                currentToken = { generation.get() },
                fetch = {
                    fetchCount.incrementAndGet()
                    started.complete(Unit)
                    release.await()
                    LinkSnapshot("https://example.com/b", "example.com", "Stale")
                },
            )
        }
        started.await()
        generation.set(3)
        release.complete(Unit)
        assertFalse(inFlight.await().first)
        assertEquals(1, fetchCount.get())

        // Fresh generation returns true with snapshot.
        val fresh =
            resolveDebouncedLinkPreview(
                url = "https://example.com/c",
                debounceMs = 0L,
                token = 3,
                currentToken = { generation.get() },
                fetch = { LinkSnapshot(it, "Fresh", "example.com") },
            )
        assertTrue(fresh.first)
        assertEquals("Fresh", fresh.second?.title)
    }

    @Test
    fun strictModeGuardAllowlistsOnlyVendorStartupFrames() {
        assertFalse(
            StrictModeGuard.shouldRecord(listOf("com.google.firebase.FirebaseApp.initializeApp"))
        )
        assertFalse(
            StrictModeGuard.shouldRecord(
                listOf(
                    "com.google.firebase.FirebaseApp.initializeApp",
                    "co.fallsoft.vipi.app.VipiApplication.onCreate",
                )
            )
        )
        assertFalse(
            StrictModeGuard.shouldRecord(
                listOf(
                    "android.app.SharedPreferencesImpl.loadFromDisk",
                    "co.fallsoft.vipi.app.VipiModel.init",
                )
            )
        )
        assertTrue(
            StrictModeGuard.shouldRecord(
                listOf(
                    "co.fallsoft.vipi.groups.GroupsStore.save",
                    "co.fallsoft.vipi.groups.GroupsSession.put",
                )
            )
        )
        assertTrue(
            StrictModeGuard.shouldRecord(
                listOf(
                    "android.database.sqlite.SQLiteDatabase.rawQuery",
                    "co.fallsoft.vipi.crypto.MessageVault.get",
                )
            )
        )
    }

    @Test
    fun inboxGroupPersistsAcrossProcessDeathAndClearsOnSignOutOrAccountSwitch() {
        val dir = Files.createTempDirectory("vipi-a5a2-model").toFile()
        try {
            val app = TestApplication(dir)
            val userA = "user-a"
            val userB = "user-b"
            val groupId = UUID.randomUUID()
            val keyProvider = InMemoryKeyProvider()
            val storage = DiskRecordStorage()
            val recordsA = PrivateRecords(File(dir, "records-a"), keyProvider, storage)
            recordsA.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", userA)
                        .put("accessToken", "tok-a")
                        .put("refreshToken", "rt-a")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val authA =
                Authentication(
                    appContextOrNull = app,
                    records = recordsA,
                    ioDispatcher = Dispatchers.IO,
                )
            val inviteRecords = PrivateRecords(File(dir, "invites"), keyProvider, storage)
            val noopTranslator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String = text

                    override fun close() = Unit
                }
            val workflow =
                object : VipiWorkflowBoundary {
                    override fun transport(
                        authentication: Authentication,
                        userID: String,
                    ): ChatTransport =
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject = JSONObject()
                        }

                    override fun requestPush(context: Context, registration: Boolean) = Unit

                    override fun cancelPush(context: Context) = Unit

                    override fun foregroundEvents(
                        scope: kotlinx.coroutines.CoroutineScope,
                        authentication: Authentication,
                        chat: ChatSession,
                    ): ForegroundInboxEvents = error("unused")

                    override fun deletionTransport(
                        authentication: Authentication
                    ): DeletionTransport? = null
                }

            val savedState = SavedStateHandle()
            val model1 =
                VipiModel(
                    application = app,
                    savedStateHandle = savedState,
                    translator = noopTranslator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = authA,
                    tourStore = { error("unused") },
                )
            model1.inboxGroup = groupId
            model1.screen = Screen.GROUPS
            assertEquals(groupId.toString(), savedState.get<String>("nav_inbox_group"))
            assertEquals(Screen.GROUPS.name, savedState.get<String>("nav_screen"))
            assertEquals(userA, savedState.get<String>("nav_user_id"))

            // Recreate VipiModel with same account + SavedStateHandle (process death).
            val modelRestored =
                VipiModel(
                    application = app,
                    savedStateHandle = savedState,
                    translator = noopTranslator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = authA,
                    tourStore = { error("unused") },
                )
            assertEquals(Screen.GROUPS, modelRestored.screen)
            assertEquals(groupId, modelRestored.inboxGroup)

            // Recreate for a different account: inboxGroup must NOT leak.
            val recordsB = PrivateRecords(File(dir, "records-b"), keyProvider, storage)
            recordsB.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", userB)
                        .put("accessToken", "tok-b")
                        .put("refreshToken", "rt-b")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val authB =
                Authentication(
                    appContextOrNull = app,
                    records = recordsB,
                    ioDispatcher = Dispatchers.IO,
                )
            val modelOther =
                VipiModel(
                    application = app,
                    savedStateHandle = savedState,
                    translator = noopTranslator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = authB,
                    tourStore = { error("unused") },
                )
            assertNull(modelOther.inboxGroup)
            assertNotEquals(Screen.GROUPS, modelOther.screen)

            // Sign-out clears both in-memory field and SavedStateHandle key.
            modelRestored.clearAccountUiState(signedOutUser = userA)
            assertNull(modelRestored.inboxGroup)
            assertNull(savedState.get<String>("nav_inbox_group"))
        } finally {
            dir.deleteRecursively()
        }
    }

    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = ConcurrentHashMap<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }
    }

    private class DiskRecordStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(
            baseFile: File,
            bytes: ByteArray,
            syncDirectory: () -> Unit,
        ) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private class TestApplication(private val rootDir: File) : Application() {
        private val prefsByName = ConcurrentHashMap<String, InMemorySharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(values)

        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (values[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (values[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (values[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                private var clearAll = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) pending[key] = values?.toSet()
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) pending[key] = value
                }

                override fun remove(key: String?) = apply {
                    if (key != null) pending[key] = null
                }

                override fun clear() = apply { clearAll = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clearAll) values.clear()
                    for ((k, v) in pending) {
                        if (v == null) values.remove(k) else values[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    private class InMemoryVaultStore(override val account: UUID) : VaultStore {
        private val data = linkedMapOf<Pair<String, String>, ByteArray>()

        override fun <T> transaction(block: () -> T): T = block()

        override fun get(kind: String, id: String): ByteArray? = data[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            data[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            data.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            data.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> =
            ids(kind)
                .filter { it.startsWith(prefix) && (before == null || it < before) }
                .sortedDescending()
                .take(limit)
    }
}
