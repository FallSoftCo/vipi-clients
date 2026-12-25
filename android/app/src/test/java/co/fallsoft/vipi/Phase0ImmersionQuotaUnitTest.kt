package co.fallsoft.vipi

import android.app.Activity
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.AnnualOfferQuote
import co.fallsoft.vipi.immersion.BrowserImmersionMode
import co.fallsoft.vipi.immersion.BrowserPageQuotaGate
import co.fallsoft.vipi.immersion.BrowserTranslatedSegment
import co.fallsoft.vipi.immersion.BrowserTranslationBatchResult
import co.fallsoft.vipi.immersion.CachedEntitlementState
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.EntitlementSyncResult
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionBillingClient
import co.fallsoft.vipi.immersion.ImmersionEntitlementParser
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.ImmersionPlayProducts
import co.fallsoft.vipi.immersion.ImmersionQuotaController
import co.fallsoft.vipi.immersion.ImmersionQuotaStore
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MergedOcrBlock
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.immersion.NormPoint
import co.fallsoft.vipi.immersion.OcrQuad
import co.fallsoft.vipi.immersion.OcrTextRole
import co.fallsoft.vipi.immersion.PhotoTextOverlayController
import co.fallsoft.vipi.immersion.PhotoTextOverlayPhase
import co.fallsoft.vipi.immersion.PhotoTextRecognitionOutcome
import co.fallsoft.vipi.immersion.PhotoTextSceneRouter
import co.fallsoft.vipi.immersion.PhotoVisionBox
import co.fallsoft.vipi.immersion.PlayBillingGateway
import co.fallsoft.vipi.immersion.PlayBillingLaunchResult
import co.fallsoft.vipi.immersion.PlayPurchaseRecord
import co.fallsoft.vipi.immersion.QuotaPausedTaskException
import co.fallsoft.vipi.immersion.ResolvedPhotoTag
import co.fallsoft.vipi.immersion.toPhotoVisionTag
import co.fallsoft.vipi.quota.DailyImmersionAggregate
import co.fallsoft.vipi.quota.ImmersionCountableSurface
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.ImmersionQuotaCore
import co.fallsoft.vipi.quota.ImmersionQuotaPolicy
import co.fallsoft.vipi.quota.OfflineSignedJwsEntitlement
import co.fallsoft.vipi.quota.QuotaErasureTrigger
import co.fallsoft.vipi.quota.QuotaEvaluationOutcome
import co.fallsoft.vipi.quota.QuotaPersistentState
import co.fallsoft.vipi.quota.QuotaRingBufferState
import co.fallsoft.vipi.quota.QuotaRingEntry
import co.fallsoft.vipi.quota.SubscriptionEntitlementTier
import co.fallsoft.vipi.quota.TrendBackoffStage
import co.fallsoft.vipi.quota.TrendPromptResponse
import co.fallsoft.vipi.quota.VipiFreeFeature
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.nio.file.Files
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Exhaustive JVM unit tests for Android Phase 0 Subscription Pivot (`$36/yr` annual unlimited
 * immersion + `100/24h` rolling quota + `<30s` checkout + calm `ImmersionTrendAdvisor` +
 * `.vipihistory` backup exclusion + `AccountDeletion` / sign-out / device-replacement erasure).
 */
class Phase0ImmersionQuotaUnitTest {
    private val accountId = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val billingAccountHex =
        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val baseTimeMs = 1_760_000_000_000L

    private class FakeTransport : ChatTransport {
        val requests = mutableListOf<Triple<String, String, JSONObject?>>()
        var onRequest: (String, String, JSONObject?) -> JSONObject = { _, _, _ -> JSONObject() }

        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject {
            requests += Triple(method, path, body)
            return onRequest(method, path, body)
        }
    }

    private class FakeBillingGateway : PlayBillingGateway {
        var offer: AnnualOfferQuote? =
            AnnualOfferQuote(
                productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                basePlanId = ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID,
                offerToken = "offer-token-annual",
                formattedPrice = "$36.00",
                priceAmountMicros = 36_000_000L,
                currencyCode = "USD",
                prefetchedAtMonoMs = 100L,
                monthlyEquivFormatted = "$3.00",
            )
        var ownedSubscriptions: List<PlayPurchaseRecord> = emptyList()
        var launchResult: PlayBillingLaunchResult = PlayBillingLaunchResult.LAUNCHED
        var lastLaunchedAccountId: String? = null
        var lastLaunchedOffer: AnnualOfferQuote? = null
        private var listener: ((PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit)? = null

        override fun setPurchasesListener(
            listener: (PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit
        ) {
            this.listener = listener
        }

        override suspend fun prefetchAnnualOffer(): AnnualOfferQuote? = offer

        override suspend fun launchAnnualPurchase(
            activity: Activity,
            offer: AnnualOfferQuote,
            obfuscatedAccountId: String,
        ): PlayBillingLaunchResult {
            lastLaunchedOffer = offer
            lastLaunchedAccountId = obfuscatedAccountId
            return launchResult
        }

        override suspend fun queryOwnedSubscriptions(): List<PlayPurchaseRecord> =
            ownedSubscriptions

        override fun close() = Unit
    }

    private class FakeTranslator(
        var ready: Boolean = true,
        var failTranslate: Boolean = false,
        var translateCalls: AtomicInteger = AtomicInteger(0),
    ) : LanguageTranslation {
        override suspend fun translate(text: String, source: String, target: String): String {
            translateCalls.incrementAndGet()
            if (!ready) throw IllegalStateException("Missing offline translation model")
            if (failTranslate) throw IllegalStateException("Simulated offline translator error")
            return "[$target] $text"
        }

        override suspend fun isReady(source: String, target: String): Boolean = ready

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
            if (!ready) throw IllegalStateException("Offline model unavailable")
        }

        override fun close() = Unit
    }

    private class FakeLanguageId(private val result: String? = "en") : MessageTranslationLanguage {
        override suspend fun identify(text: String): String? = result

        override fun close() = Unit
    }

    /** Thread-serialized VaultStore wrapper matching real SQLite `MessageVault` lock semantics. */
    private class ConcurrentTestVaultStore(private val delegate: TestVaultStore) : VaultStore {
        private val txMutex = Any()

        override val account: UUID
            get() = delegate.account

        override fun <T> transaction(block: () -> T): T =
            synchronized(txMutex) { delegate.transaction(block) }

        override fun <T> readTransaction(block: () -> T): T =
            synchronized(txMutex) { delegate.readTransaction(block) }

        override fun get(kind: String, id: String): ByteArray? = delegate.get(kind, id)

        override fun put(kind: String, id: String, value: ByteArray) = delegate.put(kind, id, value)

        override fun remove(kind: String, id: String) = delegate.remove(kind, id)

        override fun ids(kind: String): List<String> = delegate.ids(kind)

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> = delegate.pageIDs(kind, prefix, before, limit)
    }

    private fun newController(
        vault: VaultStore = TestVaultStore(accountId),
        transport: FakeTransport = FakeTransport(),
        gateway: FakeBillingGateway = FakeBillingGateway(),
        deviceNow: () -> Long,
        serverNow: () -> Long? = { null },
        isGuest: Boolean = false,
    ): Pair<ImmersionQuotaController, ImmersionBillingClient> {
        val controller =
            ImmersionQuotaController(
                context = null,
                deviceClockMs = deviceNow,
                serverClockMs = serverNow,
                monoClockMs = { 1_000L },
                mainDispatcher = Dispatchers.Unconfined,
                ioDispatcher = Dispatchers.Unconfined,
            )
        val client = ImmersionBillingClient(transport, accountId, gateway)
        controller.attachSession(
            vaultStore = vault,
            accountId = accountId,
            api = transport,
            isGuest = isGuest,
            customBillingClient = client,
        )
        return controller to client
    }

    private fun seedFilledEntries(
        controller: ImmersionQuotaController,
        count: Int,
        startAtMs: Long,
        stepMs: Long = 1_000L,
        lastServerMs: Long = startAtMs + count * stepMs,
    ) {
        val entries =
            (1..count).map { idx ->
                QuotaRingEntry(
                    itemId = "seed-msg-%03d".format(idx),
                    surface = ImmersionCountableSurface.CHAT_MESSAGE,
                    immersedAtMs = startAtMs + idx * stepMs,
                )
            }
        controller.seedStateForTest(
            state =
                QuotaPersistentState(
                    ringState =
                        QuotaRingBufferState(
                            entries = entries,
                            lastObservedServerMs = lastServerMs,
                        )
                ),
            cache =
                CachedEntitlementState(
                    tier = SubscriptionEntitlementTier.FREE,
                    billingAccountId = billingAccountHex,
                    appAccountToken = accountId.toString(),
                    accountCreatedAtMs = startAtMs - 10L * 86_400_000L,
                ),
        )
    }

    @Test
    fun rolling24hSlidingWindowExpiresPerSlotWithoutMidnightDoubleDipAndProtectsReopenedSlots() {
        var nowMs = baseTimeMs
        val vault = TestVaultStore(accountId)
        val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
        try {
            // 40 items at T0 (e.g. 22:00) and 60 items at T0 + 90 min (23:30)
            val batch1 =
                (1..40).map { idx ->
                    QuotaRingEntry("b1-$idx", ImmersionCountableSurface.CHAT_MESSAGE, baseTimeMs)
                }
            val batch2Time = baseTimeMs + 90L * 60L * 1_000L
            val batch2 =
                (1..60).map { idx ->
                    QuotaRingEntry("b2-$idx", ImmersionCountableSurface.CHAT_MESSAGE, batch2Time)
                }
            controller.seedStateForTest(
                QuotaPersistentState(
                    ringState =
                        QuotaRingBufferState(
                            entries = batch1 + batch2,
                            lastObservedServerMs = batch2Time,
                        )
                )
            )

            // Past midnight (+2h): ZERO slots reset! 101st item silently pauses.
            nowMs = baseTimeMs + 2L * 3_600_000L
            val paused101 =
                controller.preflightCountableImmersion(
                    itemId = "msg-101",
                    event = ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                    isExplicitUserIntent = false,
                )
            assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, paused101.outcome)
            assertEquals(100, paused101.usedInWindow)
            assertEquals(0, paused101.remainingFreeInWindow)
            assertFalse(paused101.showVisibleMeter)
            assertFalse(paused101.shouldPresentCheckoutSheet)
            assertFalse(paused101.showFakeFailureOrMissingModelCopy)
            assertTrue(paused101.keepReadableInSourceLanguage)
            assertTrue(controller.isItemPaused("msg-101"))

            // Exact boundary - 1ms (86,399,999 ms): still 100 active!
            nowMs = baseTimeMs + ImmersionQuotaPolicy.ROLLING_WINDOW_MS - 1L
            val stillPaused =
                controller.preflightCountableImmersion(
                    itemId = "msg-102",
                    event = ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                    isExplicitUserIntent = false,
                )
            assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, stillPaused.outcome)
            assertEquals(100, stillPaused.usedInWindow)

            // Exact 24h boundary (86,400,000 ms): exact 40 oldest slots smoothly expire -> 60
            // active!
            nowMs = baseTimeMs + ImmersionQuotaPolicy.ROLLING_WINDOW_MS
            // Background re-check on previously paused msg-101 MUST NOT silently burn reopened
            // slot!
            val bgReopenAttempt =
                controller.preflightCountableImmersion(
                    itemId = "msg-101",
                    event = ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                    isExplicitUserIntent = false,
                    allowReopenPausedItem = false,
                )
            assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, bgReopenAttempt.outcome)
            assertEquals(60, bgReopenAttempt.usedInWindow)
            assertEquals(40, bgReopenAttempt.remainingFreeInWindow)

            // Explicit user tap on msg-101 immerses ONLY msg-101 (+1 -> 61 used)
            val drained = mutableListOf<List<String>>()
            controller.addBacklogDrainListener { drained += it }
            val explicitTap = controller.onExplicitIntentOnPaused("msg-101")
            assertEquals(QuotaEvaluationOutcome.ALLOW_AND_COUNT, explicitTap.outcome)
            assertEquals(1, explicitTap.chargedUnits)
            assertEquals(61, explicitTap.usedInWindow)
            assertEquals(listOf(listOf("msg-101")), drained)
            assertFalse(controller.isItemPaused("msg-101"))
        } finally {
            controller.close()
        }
    }

    @Test
    fun monotonicServerClockPreventsBackwardClockRollbackAndUnanchoredClockPoisoning() {
        // Verify ServerClock.anchoredServerNowMs fails closed when unanchored or wall jumps >30s.
        var wall = baseTimeMs
        var mono = 10_000L
        val serverClock = ServerClock(wallClockMs = { wall }, monoClockMs = { mono })
        assertNull(serverClock.anchoredServerNowMs())
        val apiUrl = "https://api.mambovipi.app/v1/entitlements".toHttpUrl()
        assertTrue(
            serverClock.recordAuthenticatedSample(
                serverNowMs = baseTimeMs + 500L,
                rttMs = 20L,
                fromExplicitEndpoint = false,
                responseUrl = apiUrl,
                expectedBaseUrl = apiUrl,
                localWallMs = wall,
                monoMs = mono,
            )
        )
        assertEquals(baseTimeMs + 510L, serverClock.anchoredServerNowMs())
        // Winding device wall clock backward by 48h clears ServerClock anchor cleanly.
        wall -= 48L * 3_600_000L
        mono += 1_000L
        assertNull(serverClock.anchoredServerNowMs())

        // Now verify ImmersionQuotaController persists monotonic lastObservedServerMs in vault.
        var deviceNowMs = baseTimeMs + 200_000L
        val vault = TestVaultStore(accountId)
        val (controller, _) =
            newController(
                vault = vault,
                deviceNow = { deviceNowMs },
                serverNow = { serverClock.anchoredServerNowMs() },
            )
        try {
            seedFilledEntries(
                controller,
                count = 100,
                startAtMs = baseTimeMs,
                lastServerMs = baseTimeMs + 200_000L,
            )
            // Roll back device clock by -1h, -48h, and to 1970 (0L):
            for (rolledBackMs in
                listOf(deviceNowMs - 3_600_000L, deviceNowMs - 48L * 3_600_000L, 0L)) {
                deviceNowMs = rolledBackMs
                val decision =
                    controller.preflightCountableImmersion(
                        itemId = "rollback-probe-$rolledBackMs",
                        event = ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                        isExplicitUserIntent = false,
                    )
                assertTrue("Expected rollback clamp at $rolledBackMs", decision.rollbackClamped)
                assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, decision.outcome)
                assertEquals(100, decision.usedInWindow)
                assertEquals(0, decision.remainingFreeInWindow)
            }
        } finally {
            controller.close()
        }
    }

    @Test
    fun zeroDoubleCountMatrixAcrossDirectGroupsOcrBrowserAndAllExemptSurfacesAndGrammar() =
        runBlocking {
            val nowMs = baseTimeMs + 500_000L
            val vault = TestVaultStore(accountId)
            val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
            val translator = FakeTranslator(ready = true)
            val translationStore = FullMessageTranslationStore(vault)
            val directOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    store = translationStore,
                    translator = translator,
                    language = FakeLanguageId("en"),
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                    quota = controller,
                )
            try {
                // 1. New 1:1 chat message -> +1; re-render -> 0!
                directOwner.resolve("direct-msg-1", "Hello friend")
                assertEquals(1, controller.snapshotStateForTest().ringState.entries.size)
                directOwner.resolve("direct-msg-1", "Hello friend")
                assertEquals(1, controller.snapshotStateForTest().ringState.entries.size)

                // 2. New Groups v2 message -> +1; re-render -> 0!
                directOwner.resolve("group:g1:m1", "Welcome everyone")
                assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)
                directOwner.resolve("group:g1:m1", "Welcome everyone")
                assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)

                // 3. Shallow <-> Deep toggle on already-immersed direct-msg-1 -> 0!
                val shallowOwner =
                    ConversationTranslation(
                        context = null,
                        source = "en",
                        target = "es",
                        store = translationStore,
                        translator = translator,
                        language = FakeLanguageId("en"),
                        reading = { _, _ -> FullMessageReading.notNeeded() },
                        mode = ImmersionMode.NEW_WORD,
                        romanizedNormalizer = null,
                        mainDispatcher = Dispatchers.Unconfined,
                        quota = controller,
                    )
                try {
                    shallowOwner.resolve("direct-msg-1", "Hello friend")
                    assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)
                } finally {
                    shallowOwner.close()
                }

                // 4. Imported .vipihistory message -> 0!
                val importedId = UUID.randomUUID().toString()
                vault.transaction {
                    vault.put(
                        "imported",
                        importedId,
                        JSONObject()
                            .put("type", "message")
                            .put("id", importedId)
                            .put("peer_id", UUID.randomUUID().toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", nowMs - 10_000L)
                            .put("text", "Imported hello")
                            .toString()
                            .toByteArray(),
                    )
                }
                directOwner.resolve(importedId, "Imported hello")
                assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)

                // 5. Already-in-target-language message -> 0!
                val targetLangOwner =
                    ConversationTranslation(
                        context = null,
                        source = "en",
                        target = "es",
                        store = translationStore,
                        translator = translator,
                        language = FakeLanguageId("es"),
                        reading = { _, _ -> FullMessageReading.notNeeded() },
                        mode = ImmersionMode.FULL_MESSAGES,
                        romanizedNormalizer = null,
                        mainDispatcher = Dispatchers.Unconfined,
                        quota = controller,
                    )
                try {
                    targetLangOwner.resolve("already-es-1", "Hola amigo")
                    assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)
                } finally {
                    targetLangOwner.close()
                }

                // 6. Translation failure -> 0; retry after recovery -> +1!
                translator.failTranslate = true
                try {
                    directOwner.resolve("flaky-msg-1", "Retry me")
                    fail("Expected translation failure")
                } catch (_: IllegalStateException) {
                    // Expected
                }
                assertEquals(2, controller.snapshotStateForTest().ringState.entries.size)
                translator.failTranslate = false
                directOwner.resolve("flaky-msg-1", "Retry me", retry = true)
                assertEquals(3, controller.snapshotStateForTest().ringState.entries.size)

                // 7. Photo Vision OCR (1/photo) + re-opening/toggling reading/hold -> 0!
                val ocrBlock =
                    MergedOcrBlock(
                        id = "blk-1",
                        text = "Coffee shop",
                        quad =
                            OcrQuad(
                                topLeft = NormPoint(100f, 100f),
                                topRight = NormPoint(400f, 100f),
                                bottomRight = NormPoint(400f, 200f),
                                bottomLeft = NormPoint(100f, 200f),
                            ),
                        bounds = PhotoVisionBox(100, 100, 400, 200),
                        confidence = 0.95f,
                        script = "Latn",
                        lineCount = 1,
                        averageLineHeightNorm = 60f,
                        role = OcrTextRole.CONTENT,
                    )
                val photoController =
                    PhotoTextOverlayController(
                        attachmentId = "att-photo-1",
                        targetLanguage = "es",
                        knownLanguage = "en",
                        quota = controller,
                        resolveBlocksFn = { blocks, _, _ ->
                            blocks.map { blk ->
                                ResolvedPhotoTag(
                                    tag = blk.toPhotoVisionTag(),
                                    sourceLanguage = "en",
                                    targetText = "Cafetería",
                                    knownText = blk.text,
                                    readingText = null,
                                    targetTranslated = true,
                                    knownTranslated = false,
                                )
                            }
                        },
                    )
                photoController.toggle()
                photoController.runAnalysis(800f, 1200f) {
                    PhotoTextRecognitionOutcome.Ready(
                        mergedBlocks = listOf(ocrBlock),
                        rawLines = emptyList(),
                        backgroundStatsByBlockId = emptyMap(),
                        scriptSupport = PhotoTextSceneRouter.evaluateLanguagePair("es", "en"),
                    )
                }
                assertTrue(photoController.phase is PhotoTextOverlayPhase.Ready)
                assertEquals(4, controller.snapshotStateForTest().ringState.entries.size)
                // Re-running on same photo + hold + reading toggle -> 0 additional units!
                photoController.runAnalysis(800f, 1200f) { error("Should reuse cached OCR") }
                photoController.onHoldRevealStart("blk-1")
                photoController.onHoldRevealEnd()
                photoController.onToggleReading("blk-1")
                assertEquals(4, controller.snapshotStateForTest().ringState.entries.size)

                // 8. Immersion Browser (1/page) + scroll batches + fragment change + Reader reflow
                // -> 0!
                val browserGate = BrowserPageQuotaGate(controller)
                val url1 = "https://EXAMPLE.com/article/1#intro"
                val url1Same = "https://example.com/article/1#footer"
                assertEquals(
                    ImmersionQuotaController.browserPageItemId(url1),
                    ImmersionQuotaController.browserPageItemId(url1Same),
                )
                assertFalse(ImmersionQuotaController.browserPageItemId(url1).contains("example"))
                assertTrue(browserGate.preflightPage(url1, BrowserImmersionMode.SHALLOW, false))
                browserGate.recordShallowBatchResult(
                    url1,
                    BrowserTranslationBatchResult(
                        listOf(
                            BrowserTranslatedSegment(
                                id = "s1",
                                originalText = "Hello",
                                immersedText = "Hola",
                                highlights = emptyList(),
                            )
                        )
                    ),
                )
                // Batch with no highlights (untranslated) -> 0 charges!
                assertEquals(4, controller.snapshotStateForTest().ringState.entries.size)
                // First translated batch -> +1!
                browserGate.commitTranslatedPage(url1, anyTranslated = true)
                assertEquals(5, controller.snapshotStateForTest().ringState.entries.size)
                // Subsequent scroll batch / fragment #footer / Reader mode on same page -> 0!
                browserGate.commitTranslatedPage(url1Same, anyTranslated = true)
                browserGate.recordAudioTap(url1)
                browserGate.recordHoldReveal(url1)
                assertEquals(5, controller.snapshotStateForTest().ringState.entries.size)
                // Distinct second page -> +1!
                browserGate.commitTranslatedPage("https://example.com/article/2", true)
                assertEquals(6, controller.snapshotStateForTest().ringState.entries.size)

                // 9. All exempt interactions + Grammar 0x->2x + LiveComposerLens + ALL
                // VipiFreeFeatures -> 0!
                val exemptEvents =
                    listOf(
                        ImmersionInteractionEvent.RERENDER_EXISTING,
                        ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP,
                        ImmersionInteractionEvent.PRONUNCIATION_TAP,
                        ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE,
                        ImmersionInteractionEvent.SCRIPT_ROMANIZATION_TOGGLE,
                        ImmersionInteractionEvent.SHALLOW_DEEP_TOGGLE_EXISTING,
                        ImmersionInteractionEvent.LIVE_COMPOSER_LENS_PREVIEW,
                        ImmersionInteractionEvent.CANNED_ME_PROMPT_OR_RECEIPT,
                        ImmersionInteractionEvent.ALREADY_IN_TARGET_LANGUAGE,
                        ImmersionInteractionEvent.HISTORY_IMPORT_OR_SCROLL,
                        ImmersionInteractionEvent.GRAMMAR_ZOOM_EXISTING_OR_RESTING,
                    )
                for (event in exemptEvents) {
                    val d = controller.recordExemptInteraction(event, "direct-msg-1")
                    assertEquals(QuotaEvaluationOutcome.ALLOW_FREE_EXEMPT, d.outcome)
                    assertEquals(0, d.chargedUnits)
                }
                assertEquals(6, controller.snapshotStateForTest().ringState.entries.size)

                for (feature in VipiFreeFeature.entries) {
                    val access = controller.evaluateFreeFeatureAccess(feature)
                    assertTrue(access.allowed)
                    assertFalse(access.gatedByImmersionQuota)
                    assertFalse(access.showVisibleMeter)
                }
            } finally {
                directOwner.close()
                controller.close()
            }
        }

    @Test
    fun silentPauseVsMissingModelHonestyAndNotNowSuppressionAndInstantBacklogDrain() = runBlocking {
        val nowMs = baseTimeMs + 500_000L
        val vault = TestVaultStore(accountId)
        val transport = FakeTransport()
        val gateway = FakeBillingGateway()
        val (controller, _) =
            newController(
                vault = vault,
                transport = transport,
                gateway = gateway,
                deviceNow = { nowMs },
            )
        seedFilledEntries(controller, count = 100, startAtMs = baseTimeMs)
        val translator = FakeTranslator(ready = true)
        val owner =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "es",
                store = FullMessageTranslationStore(vault),
                translator = translator,
                language = FakeLanguageId("en"),
                reading = { _, _ -> FullMessageReading.notNeeded() },
                mode = ImmersionMode.FULL_MESSAGES,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
                quota = controller,
            )
        try {
            // 1. Missing offline model at 100/100 MUST surface honest missing-model failure, NEVER
            // QUOTA_PAUSED!
            translator.ready = false
            try {
                owner.resolve("missing-model-msg", "Need French pack")
                fail("Expected missing model error")
            } catch (e: Exception) {
                assertFalse(
                    "Missing model must never become QUOTA_PAUSED",
                    e is QuotaPausedTaskException,
                )
            }
            assertEquals(
                MessageTranslationPhase.FAILED,
                owner.state("missing-model-msg", "Need French pack")?.phase,
            )
            assertFalse(controller.checkoutSheetVisible)
            assertFalse(controller.isItemPaused("missing-model-msg"))

            // 2. Model ready at 100/100: passive incoming 101..103 enter QUOTA_PAUSED silently!
            translator.ready = true
            for (idx in 101..103) {
                try {
                    owner.resolve("msg-$idx", "Incoming $idx")
                    fail("Expected silent pause for msg-$idx")
                } catch (_: QuotaPausedTaskException) {
                    // Expected silent pause
                }
                assertEquals(
                    MessageTranslationPhase.QUOTA_PAUSED,
                    owner.state("msg-$idx", "Incoming $idx")?.phase,
                )
            }
            assertFalse(controller.checkoutSheetVisible)
            assertFalse(controller.checkoutDismissedInPauseWave)
            // Zero visible meter invariant
            assertFalse(ImmersionQuotaPolicy.SHOW_VISIBLE_METER)

            // 3. Explicit tap on msg-102 opens pre-fetched checkout sheet cleanly!
            controller.prefetchOffer()
            val candidate = controller.buildCheckoutSheetCandidate(openLatencyMs = 110L)
            assertTrue(ImmersionQuotaCore.validateCheckoutSheet(candidate).valid)

            val tap102 = controller.onExplicitIntentOnPaused("msg-102")
            assertEquals(QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT, tap102.outcome)
            assertTrue(controller.checkoutSheetVisible)

            // 4. Tap "Not now": suppresses repeat popups on casual taps, enables subtle paused
            // chip!
            controller.dismissCheckoutSheet()
            assertFalse(controller.checkoutSheetVisible)
            assertTrue(controller.checkoutDismissedInPauseWave)

            val casualTap103 = controller.onExplicitIntentOnPaused("msg-103")
            assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, casualTap103.outcome)
            assertFalse(controller.checkoutSheetVisible)

            // Tapping explicit paused chip (bypassPauseWaveSuppression = true) re-opens checkout!
            val chipTap103 =
                controller.onExplicitIntentOnPaused("msg-103", bypassPauseWaveSuppression = true)
            assertEquals(QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT, chipTap103.outcome)
            assertTrue(controller.checkoutSheetVisible)

            // 5. Purchase completes -> verifies POST /v1/purchases/google {"purchase_token": ...} +
            // GET /v1/entitlements, unlocks immediately, and drains 101..103 (tapped item FIRST)!
            val drainedOrders = mutableListOf<List<String>>()
            controller.addBacklogDrainListener { drainedOrders += it }
            transport.onRequest = { method, path, body ->
                if (method == "POST" && path == "/v1/purchases/google") {
                    assertEquals(setOf("purchase_token"), body?.keys()?.asSequence()?.toSet())
                    assertEquals("tok-annual-123", body?.getString("purchase_token"))
                }
                JSONObject()
                    .put("app_account_token", accountId.toString())
                    .put("billing_account_id", billingAccountHex)
                    .put("server_time", Instant.ofEpochMilli(nowMs + 5_000L).toString())
                    .put(
                        "immersion_unlimited",
                        JSONObject()
                            .put("active", true)
                            .put(
                                "expires_at",
                                Instant.ofEpochMilli(nowMs + 365L * 86_400_000L).toString(),
                            )
                            .put("access_source", "store"),
                    )
                    .put("purchases_ready", JSONObject().put("google", true))
            }

            controller.handlePlayPurchasesUpdate(
                status = PlayBillingLaunchResult.LAUNCHED,
                records =
                    listOf(
                        PlayPurchaseRecord(
                            purchaseToken = "tok-annual-123",
                            productIds = listOf("vipi_immersion"),
                            obfuscatedAccountId = billingAccountHex,
                            purchased = true,
                            pending = false,
                            acknowledged = false,
                            purchaseTimeMs = nowMs,
                        )
                    ),
                visiblePausedItemIds = listOf("msg-101", "msg-102", "msg-103"),
            )

            assertTrue(controller.hasUnlimitedImmersion)
            assertEquals(
                SubscriptionEntitlementTier.IMMERSION_UNLIMITED,
                controller.entitlementTier,
            )
            assertFalse(controller.checkoutSheetVisible)
            assertTrue(controller.pausedItemIds.isEmpty())
            assertTrue(
                transport.requests.any { it.first == "POST" && it.second == "/v1/purchases/google" }
            )
            assertTrue(
                transport.requests.any { it.first == "GET" && it.second == "/v1/entitlements" }
            )
            assertTrue(drainedOrders.isNotEmpty())
            // Last tapped item ("msg-103") drained FIRST!
            assertEquals("msg-103", drainedOrders.first().first())
            // ConversationTranslation drained paused messages immediately to READY!
            withTimeout(3_000L) {
                while (
                    owner.state("msg-103", "Incoming 103")?.phase !=
                        MessageTranslationPhase.READY ||
                        owner.state("msg-101", "Incoming 101")?.phase !=
                            MessageTranslationPhase.READY
                ) {
                    delay(10L)
                }
            }
            assertEquals(
                MessageTranslationPhase.READY,
                owner.state("msg-103", "Incoming 103")?.phase,
            )
            assertEquals(
                MessageTranslationPhase.READY,
                owner.state("msg-101", "Incoming 101")?.phase,
            )
        } finally {
            owner.close()
            controller.close()
        }
    }

    @Test
    fun photoOcrAndBrowserPauseAtCapHonestModelNotReadyAndBillingObfuscatedAccountIdAndRestore() =
        runBlocking {
            val nowMs = baseTimeMs + 900_000L
            val vault = TestVaultStore(accountId)
            val transport = FakeTransport()
            val gateway = FakeBillingGateway()
            val (controller, _) =
                newController(
                    vault = vault,
                    transport = transport,
                    gateway = gateway,
                    deviceNow = { nowMs },
                )
            seedFilledEntries(controller, count = 100, startAtMs = baseTimeMs)
            try {
                // 1. Photo OCR at 100/100 enters QuotaPaused (NEVER ModuleUnavailable) and opens
                // checkout
                val photoController =
                    PhotoTextOverlayController(
                        attachmentId = "photo-at-cap",
                        targetLanguage = "es",
                        knownLanguage = "en",
                        quota = controller,
                    )
                photoController.toggle()
                photoController.runAnalysis(800f, 1200f) {
                    fail("Should pause before running OCR at 100/100")
                    PhotoTextRecognitionOutcome.NoTextFound
                }
                assertEquals(PhotoTextOverlayPhase.QuotaPaused, photoController.phase)
                assertTrue(controller.checkoutSheetVisible)
                controller.dismissCheckoutSheet()
                assertTrue(controller.checkoutDismissedInPauseWave)

                // 2. Browser at 100/100: modelNotReady shows honest banner (NOT paused); ready
                // model pauses!
                val browserGate = BrowserPageQuotaGate(controller)
                assertTrue(
                    browserGate.preflightPage(
                        "https://example.org/model-missing",
                        BrowserImmersionMode.SHALLOW,
                        modelNotReady = true,
                    )
                )
                assertNull(browserGate.pausedPageId)
                assertFalse(
                    browserGate.preflightPage(
                        "https://example.org/ready-page",
                        BrowserImmersionMode.SHALLOW,
                        modelNotReady = false,
                    )
                )
                assertNotNull(browserGate.pausedPageId)
                assertTrue(browserGate.shouldShowSubtlePausedChip())

                // 3. Outgoing seedPreparedTranslation at 100/100 respects quota (never bypasses
                // cap!)
                val owner =
                    ConversationTranslation(
                        context = null,
                        source = "en",
                        target = "es",
                        store = FullMessageTranslationStore(vault),
                        translator = FakeTranslator(ready = true),
                        language = FakeLanguageId("en"),
                        reading = { _, _ -> FullMessageReading.notNeeded() },
                        mode = ImmersionMode.FULL_MESSAGES,
                        romanizedNormalizer = null,
                        mainDispatcher = Dispatchers.Unconfined,
                        quota = controller,
                    )
                try {
                    owner.seedPreparedTranslation(
                        "outgoing-101",
                        "Hi from composer",
                        FullMessageTranslation(
                            original = "Hi from composer",
                            practiceText = "Hola desde el compositor",
                            meaningText = "Hi from composer",
                            inputLanguage = "en",
                            practiceLanguage = "es",
                            meaningLanguage = "en",
                            mode = ImmersionMode.FULL_MESSAGES,
                        ),
                    )
                    assertEquals(
                        MessageTranslationPhase.QUOTA_PAUSED,
                        owner.state("outgoing-101", "Hi from composer")?.phase,
                    )
                } finally {
                    owner.close()
                }

                // 4. Restore purchases queries Play Billing & posts purchase_token to
                // /v1/purchases/google
                gateway.ownedSubscriptions =
                    listOf(
                        PlayPurchaseRecord(
                            purchaseToken = "restore-token-legacy-base",
                            productIds = listOf("vipi_base"),
                            obfuscatedAccountId = billingAccountHex,
                            purchased = true,
                            pending = false,
                            acknowledged = true,
                            purchaseTimeMs = nowMs - 86_400_000L,
                        )
                    )
                transport.onRequest = { _, _, _ ->
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put("billing_account_id", billingAccountHex)
                        .put("server_time", Instant.ofEpochMilli(nowMs + 2_000L).toString())
                        .put(
                            "base",
                            JSONObject()
                                .put("active", true)
                                .put("access_source", "store")
                                .put(
                                    "expires_at",
                                    Instant.ofEpochMilli(nowMs + 30L * 86_400_000L).toString(),
                                ),
                        )
                }
                assertTrue(controller.restorePurchases())
                assertTrue(controller.hasUnlimitedImmersion)
                assertEquals(SubscriptionEntitlementTier.LEGACY_BASE, controller.entitlementTier)
                assertTrue(
                    transport.requests.any {
                        it.first == "POST" &&
                            it.second == "/v1/purchases/google" &&
                            it.third?.optString("purchase_token") == "restore-token-legacy-base"
                    }
                )
            } finally {
                controller.close()
            }
        }

    @Test
    fun outageGrace72hLegacyBaseBotMiniAndFreeBaseNonLeakAndRevocationFailClosed() = runBlocking {
        var nowMs = baseTimeMs + 1_000_000L
        val vault = TestVaultStore(accountId)
        val transport = FakeTransport()
        val (controller, _) =
            newController(vault = vault, transport = transport, deviceNow = { nowMs })
        try {
            // 1. Production free-chat base (access_source="free") MUST NOT unlock unlimited
            // immersion!
            val freeBaseSnap =
                ImmersionEntitlementParser.parse(
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put("billing_account_id", billingAccountHex)
                        .put("server_time", Instant.ofEpochMilli(nowMs).toString())
                        .put(
                            "base",
                            JSONObject().put("active", true).put("access_source", "free"),
                        )
                        .put("bot_mini", JSONObject().put("active", false)),
                    expectedAccountId = accountId,
                )
            assertEquals(SubscriptionEntitlementTier.FREE, freeBaseSnap.tier)

            // 2. Cardless trial base MUST NOT unlock unlimited immersion!
            val trialBaseSnap =
                ImmersionEntitlementParser.parse(
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put(
                            "base",
                            JSONObject().put("active", true).put("access_source", "cardless_trial"),
                        ),
                    expectedAccountId = accountId,
                )
            assertEquals(SubscriptionEntitlementTier.FREE, trialBaseSnap.tier)

            // 3. Legacy paid `base` (store) preserved!
            val legacyBaseExpiry = nowMs + 10L * 86_400_000L
            transport.onRequest = { _, _, _ ->
                JSONObject()
                    .put("app_account_token", accountId.toString())
                    .put("billing_account_id", billingAccountHex)
                    .put("server_time", Instant.ofEpochMilli(nowMs).toString())
                    .put(
                        "base",
                        JSONObject()
                            .put("active", true)
                            .put("access_source", "store")
                            .put("expires_at", Instant.ofEpochMilli(legacyBaseExpiry).toString()),
                    )
            }
            controller.refreshEntitlements()
            assertTrue(controller.hasUnlimitedImmersion)
            assertEquals(SubscriptionEntitlementTier.LEGACY_BASE, controller.entitlementTier)

            // 4. Legacy paid `bot_mini` preserved!
            val botExpiry = nowMs + 5L * 86_400_000L
            transport.onRequest = { _, _, _ ->
                JSONObject()
                    .put("app_account_token", accountId.toString())
                    .put("billing_account_id", billingAccountHex)
                    .put("server_time", Instant.ofEpochMilli(nowMs).toString())
                    .put("base", JSONObject().put("active", true).put("access_source", "free"))
                    .put(
                        "bot_mini",
                        JSONObject()
                            .put("active", true)
                            .put("access_source", "store")
                            .put("expires_at", Instant.ofEpochMilli(botExpiry).toString()),
                    )
            }
            controller.refreshEntitlements()
            assertTrue(controller.hasUnlimitedImmersion)
            assertEquals(SubscriptionEntitlementTier.LEGACY_BOT_MINI, controller.entitlementTier)

            // 5. 72h outage grace when backend unreachable:
            transport.onRequest = { _, _, _ ->
                throw ServiceFailure(503, "purchase_verification_unavailable")
            }
            // Advance to expires + 36h -> still unlimited under outage_grace_72h
            nowMs = botExpiry + 36L * 3_600_000L
            controller.refreshEntitlements()
            assertTrue(controller.currentEntitlementResolution().hasUnlimitedImmersion)
            assertEquals("outage_grace_72h", controller.currentEntitlementResolution().reason)

            // Advance to exact expires + 72h (259,200,000 ms) -> still unlimited; repeated 503 does
            // NOT extend deadline!
            nowMs = botExpiry + ImmersionQuotaPolicy.OUTAGE_GRACE_MS
            controller.refreshEntitlements()
            assertTrue(controller.currentEntitlementResolution().hasUnlimitedImmersion)

            // Advance to exact expires + 72h + 1ms -> expires cleanly to free_tier!
            nowMs = botExpiry + ImmersionQuotaPolicy.OUTAGE_GRACE_MS + 1L
            assertFalse(controller.currentEntitlementResolution().hasUnlimitedImmersion)
            assertEquals("outage_grace_expired", controller.currentEntitlementResolution().reason)

            // 6. Cross-account app_account_token mismatch AND authoritative rejection fail closed!
            try {
                ImmersionEntitlementParser.parse(
                    JSONObject()
                        .put(
                            "app_account_token",
                            UUID.fromString("99999999-9999-4999-8999-999999999999").toString(),
                        )
                        .put(
                            "immersion_unlimited",
                            JSONObject().put("active", true),
                        ),
                    expectedAccountId = accountId,
                )
                fail("Expected cross-account app_account_token mismatch to fail closed")
            } catch (error: IllegalArgumentException) {
                assertEquals("entitlement_account_mismatch", error.message)
            }
            controller.unlockAndDrainInternal(
                offlineJws =
                    OfflineSignedJwsEntitlement(
                        signatureVerified = true,
                        productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                        accountMatchesCurrentUser = true,
                        expiresAtMs = nowMs + 86_400_000L,
                    )
            )
            assertTrue(controller.hasUnlimitedImmersion)
            transport.onRequest = { _, _, _ ->
                throw ServiceFailure(409, "purchase_account_mismatch")
            }
            val rejected = controller.refreshEntitlements()
            assertTrue(rejected is EntitlementSyncResult.AuthoritativeRejected)
            assertFalse(controller.hasUnlimitedImmersion)
            assertEquals(SubscriptionEntitlementTier.FREE, controller.entitlementTier)
        } finally {
            controller.close()
        }
    }

    @Test
    fun calmTrendAdvisorGatingAndEscalatingBackoff7d21d45dPermanent() {
        var nowMs = baseTimeMs + 20L * 86_400_000L
        val currentDay = nowMs / ImmersionQuotaPolicy.ROLLING_WINDOW_MS
        val vault = TestVaultStore(accountId)
        val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
        try {
            val engagedDays =
                (0 until 10).map { offset ->
                    DailyImmersionAggregate(
                        dayIndex = currentDay - offset.toLong(),
                        immersedCount = 45 + (10 - offset) * 3,
                        audioTapCount = 8,
                        holdRevealCount = 4,
                        scriptOrDepthToggleCount = 3,
                        ocrOrBrowserCount = 2,
                        distinctSurfaceCount = 3,
                    )
                }
            controller.seedStateForTest(
                state = QuotaPersistentState(dailyAggregates = engagedDays),
                cache =
                    CachedEntitlementState(
                        tier = SubscriptionEntitlementTier.FREE,
                        accountCreatedAtMs = nowMs - 14L * 86_400_000L,
                    ),
            )

            // Blocked mid-conversation or during downtime/Alone Time or guest
            assertFalse(
                controller
                    .evaluateCalmInboxPrompt(
                        sessionId = "s1",
                        isSignedIn = true,
                        isGuest = false,
                        isCalmIdleBreak = true,
                        isMidConversation = true,
                        isDowntimeOrAloneTimeActive = false,
                        isOnboardingActive = false,
                        isAccountDeletionInProgress = false,
                    )
                    .shouldShowCalmPrompt
            )
            assertFalse(
                controller
                    .evaluateCalmInboxPrompt(
                        sessionId = "s1",
                        isSignedIn = true,
                        isGuest = false,
                        isCalmIdleBreak = true,
                        isMidConversation = false,
                        isDowntimeOrAloneTimeActive = true,
                        isOnboardingActive = false,
                        isAccountDeletionInProgress = false,
                    )
                    .shouldShowCalmPrompt
            )

            // Approved on calm idle break with zero visible meter
            val approved =
                controller.evaluateCalmInboxPrompt(
                    sessionId = "s1",
                    isSignedIn = true,
                    isGuest = false,
                    isCalmIdleBreak = true,
                    isMidConversation = false,
                    isDowntimeOrAloneTimeActive = false,
                    isOnboardingActive = false,
                    isAccountDeletionInProgress = false,
                )
            assertTrue(approved.shouldShowCalmPrompt)
            assertFalse(approved.showVisibleMeter)

            // Backoff 1: Not now -> 7d cooldown
            controller.respondToCalmPrompt(TrendPromptResponse.NOT_NOW, "s1")
            assertEquals(
                TrendBackoffStage.COOLDOWN_7D,
                controller.snapshotStateForTest().trendBackoff.stage,
            )
            nowMs += ImmersionQuotaPolicy.BACKOFF_COOLDOWN_1_MS - 1L
            assertFalse(
                controller
                    .evaluateCalmInboxPrompt("s2", true, false, true, false, false, false, false)
                    .shouldShowCalmPrompt
            )
            nowMs += 1L
            // Backoff 2: Not now -> 21d
            controller.respondToCalmPrompt(TrendPromptResponse.NOT_NOW, "s2")
            assertEquals(
                TrendBackoffStage.COOLDOWN_21D,
                controller.snapshotStateForTest().trendBackoff.stage,
            )
            nowMs += ImmersionQuotaPolicy.BACKOFF_COOLDOWN_2_MS
            // Backoff 3: Not now -> 45d
            controller.respondToCalmPrompt(TrendPromptResponse.NOT_NOW, "s3")
            assertEquals(
                TrendBackoffStage.COOLDOWN_45D,
                controller.snapshotStateForTest().trendBackoff.stage,
            )
            nowMs += ImmersionQuotaPolicy.BACKOFF_COOLDOWN_3_MS
            // Backoff 4: Not now -> PERMANENT_SILENCE
            controller.respondToCalmPrompt(TrendPromptResponse.NOT_NOW, "s4")
            assertEquals(
                TrendBackoffStage.PERMANENT_SILENCE,
                controller.snapshotStateForTest().trendBackoff.stage,
            )
            assertTrue(controller.snapshotStateForTest().trendBackoff.permanentlySilenced)
        } finally {
            controller.close()
        }
    }

    @Test
    fun vaultPersistenceHistoryBackupExclusionAndAtomicAccountErasureWipe() {
        val nowMs = baseTimeMs + 1_000_000L
        val vault = TestVaultStore(accountId)
        val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
        try {
            // Persist ring + entitlement + trend aggregates
            controller.commitCountableImmersion(
                "msg-persist-1",
                ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
            )
            controller.recordExemptInteraction(ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP)
            controller.seedStateForTest(
                state = controller.snapshotStateForTest(),
                cache =
                    CachedEntitlementState(
                        tier = SubscriptionEntitlementTier.FREE,
                        billingAccountId = billingAccountHex,
                        accountCreatedAtMs = nowMs - 86_400_000L,
                    ),
            )

            // Verify ALL 6 LOCAL_ONLY_VAULT_KEYS are present in vault!
            val storedKeys =
                ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS.flatMap { vault.rawKeys(it) }.toSet()
            for (expectedKey in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS) {
                assertTrue("Expected persisted key $expectedKey", expectedKey in storedKeys)
            }

            // Seed a real chat message alongside quota records and export .vipihistory!
            val peerId = UUID.fromString("22222222-2222-4222-8222-222222222222")
            val msgId = UUID.fromString("33333333-3333-4333-8333-333333333333")
            val env = ChatEnvelope(msgId, peerId, accountId, nowMs, 2, byteArrayOf(1, 2, 3))
            val storedMsg =
                StoredChat(env, "Hello encrypted history", "delivered", features = ChatFeatures())
            vault.transaction {
                vault.put("incoming", msgId.toString(), storedMsg.encode())
            }

            val backupStore = HistoryBackupStore(vault)
            // Verify portable() and exportableKinds() strictly exclude all quota/trend kinds & keys
            for (kind in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS) {
                assertNull(
                    backupStore.portable(kind, "{}".toByteArray(), "immersion-quota-state-v1")
                )
            }
            for (key in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS) {
                assertNull(backupStore.portable("incoming", storedMsg.encode(), key))
            }
            val filteredKinds =
                HistoryBackupStore.exportableKinds(
                    listOf("incoming", "outgoing", "imported") +
                        ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS
                )
            assertEquals(listOf("incoming", "outgoing", "imported"), filteredKinds)

            val tempFile = Files.createTempFile("phase0-backup-", ".vipihistory").toFile()
            try {
                val password = "Phase0-Backup-Passphrase-2026"
                val summary = backupStore.export(tempFile, password)
                assertEquals(1, summary.messages)
                val exportedRecords = mutableListOf<JSONObject>()
                HistoryBackupCodec.inspect(tempFile, password, accountId) { row ->
                    exportedRecords += row
                }
                assertTrue(exportedRecords.any { it.getString("type") == "message" })
                assertTrue(
                    exportedRecords.none { row ->
                        ImmersionQuotaCore.shouldExcludeFromHistoryBackup(
                            row.optString("type", ""),
                            row.optString("id", ""),
                        )
                    }
                )
            } finally {
                tempFile.delete()
            }

            // Verify reload into a fresh controller preserves ring & entitlement cache!
            val reloaded = ImmersionQuotaStore.loadPersistentState(vault)
            assertEquals(1, reloaded.ringState.entries.size)
            assertEquals("msg-persist-1", reloaded.ringState.entries.single().itemId)

            // Verify atomic wipe across ACCOUNT_DELETION, SIGN_OUT, and DEVICE_REPLACEMENT!
            for (trigger in QuotaErasureTrigger.entries) {
                controller.commitCountableImmersion(
                    "wipe-item-${trigger.wireName}",
                    ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                )
                assertFalse(ImmersionQuotaStore.verifyZeroResidualQuotaRecords(vault))
                val erasure = controller.wipeForErasure(trigger)
                assertEquals(
                    ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS.sorted(),
                    erasure.wipedVaultKeys,
                )
                assertTrue(ImmersionQuotaStore.verifyZeroResidualQuotaRecords(vault))
                assertTrue(controller.snapshotStateForTest().ringState.entries.isEmpty())
                assertTrue(controller.pausedItemIds.isEmpty())
                assertNull(ServerClock.shared.anchoredServerNowMs())
            }

            // Verify subordinate monthly equivalent formatting works cleanly without hardcoded "$"
            val monthlyUsd = ImmersionPlayProducts.formatSubordinateMonthlyEquiv(36_000_000L, "USD")
            assertNotNull(monthlyUsd)
            assertNotEquals("", monthlyUsd)
            assertNull(ImmersionPlayProducts.formatSubordinateMonthlyEquiv(0L, "USD"))
        } finally {
            controller.close()
        }
    }

    @Test
    fun rtdnRace409PurchaseSyncConflictReconcilesWithoutRevokingPayingUser() = runBlocking {
        val nowMs = baseTimeMs + 2_000_000L
        val vault = TestVaultStore(accountId)
        val transport = FakeTransport()
        val gateway = FakeBillingGateway()
        val (controller, _) =
            newController(
                vault = vault,
                transport = transport,
                gateway = gateway,
                deviceNow = { nowMs },
            )
        seedFilledEntries(controller, count = 100, startAtMs = baseTimeMs)
        try {
            // Simulate concurrent Google RTDN webhook winning DB commit 50ms ahead of POST
            // /v1/purchases/google -> backend raises 409 purchase_sync_conflict; GET
            // /v1/entitlements returns the active immersion_unlimited snapshot.
            transport.onRequest = { method, path, _ ->
                if (method == "POST" && path == "/v1/purchases/google") {
                    throw ServiceFailure(409, "purchase_sync_conflict")
                }
                JSONObject()
                    .put("app_account_token", accountId.toString())
                    .put("billing_account_id", billingAccountHex)
                    .put("server_time", Instant.ofEpochMilli(nowMs + 1_000L).toString())
                    .put("tier", "immersion_unlimited")
                    .put(
                        "immersion_unlimited",
                        JSONObject()
                            .put("active", true)
                            .put("access_source", "store")
                            .put(
                                "expires_at",
                                Instant.ofEpochMilli(nowMs + 365L * 86_400_000L).toString(),
                            )
                            .put(
                                "outage_grace_until",
                                Instant.ofEpochMilli(nowMs + ImmersionQuotaPolicy.OUTAGE_GRACE_MS)
                                    .toString(),
                            ),
                    )
                    .put("purchases_ready", JSONObject().put("google", false))
                    .put("immersion_purchases_ready", JSONObject().put("google", true))
            }

            controller.handlePlayPurchasesUpdate(
                status = PlayBillingLaunchResult.LAUNCHED,
                records =
                    listOf(
                        PlayPurchaseRecord(
                            purchaseToken = "tok-rtdn-race",
                            productIds = listOf("vipi.immersion.annual"),
                            obfuscatedAccountId = billingAccountHex,
                            purchased = true,
                            pending = false,
                            acknowledged = false,
                            purchaseTimeMs = nowMs,
                        )
                    ),
            )
            assertTrue(controller.hasUnlimitedImmersion)
            assertEquals(
                SubscriptionEntitlementTier.IMMERSION_UNLIMITED,
                controller.entitlementTier,
            )
            assertFalse(controller.snapshotEntitlementCacheForTest().explicitlyRevoked)
            assertTrue(controller.snapshotEntitlementCacheForTest().purchasesReadyGoogle)
            assertNull(controller.checkoutStatusRes)
        } finally {
            controller.close()
        }
    }

    @Test
    fun suspendedCrossAccountAndUnboundPlayPurchasesNeverSpoofOfflineOrClobberValidEntitlement() =
        runBlocking {
            val nowMs = baseTimeMs + 3_000_000L
            val otherBillingHex = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
            val vault = TestVaultStore(accountId)
            val transport = FakeTransport()
            val gateway = FakeBillingGateway()
            val (controller, _) =
                newController(
                    vault = vault,
                    transport = transport,
                    gateway = gateway,
                    deviceNow = { nowMs },
                )
            try {
                // Offline / 503 backend throughout spoofing probes
                transport.onRequest = { _, _, _ ->
                    throw ServiceFailure(503, "purchase_verification_unavailable")
                }

                // 1. Account B without synced expectedBillingId (null) attempting offline Restore
                // of Account A's Play subscription MUST NOT fabricate offline JWS or unlock!
                controller.seedStateForTest(
                    state = QuotaPersistentState(),
                    cache = CachedEntitlementState(billingAccountId = null),
                    backendReachable = false,
                )
                gateway.ownedSubscriptions =
                    listOf(
                        PlayPurchaseRecord(
                            purchaseToken = "tok-account-a-stolen",
                            productIds = listOf("vipi.immersion.annual"),
                            obfuscatedAccountId = otherBillingHex,
                            purchased = true,
                            pending = false,
                            acknowledged = true,
                            purchaseTimeMs = nowMs - 10_000L,
                        )
                    )
                assertFalse(controller.restorePurchases())
                assertFalse(controller.hasUnlimitedImmersion)
                assertNull(controller.snapshotEntitlementCacheForTest().offlineSignedJws)

                // 2. Suspended (SUBSCRIPTION_STATE_ON_HOLD) Play subscription MUST NEVER unlock!
                controller.seedStateForTest(
                    state = QuotaPersistentState(),
                    cache = CachedEntitlementState(billingAccountId = billingAccountHex),
                    backendReachable = false,
                )
                controller.handlePlayPurchasesUpdate(
                    status = PlayBillingLaunchResult.LAUNCHED,
                    records =
                        listOf(
                            PlayPurchaseRecord(
                                purchaseToken = "tok-suspended-hold",
                                productIds = listOf("vipi.immersion.annual"),
                                obfuscatedAccountId = billingAccountHex,
                                purchased = true,
                                pending = false,
                                acknowledged = false,
                                purchaseTimeMs = nowMs,
                                suspended = true,
                            )
                        ),
                )
                assertFalse(controller.hasUnlimitedImmersion)
                assertNull(controller.snapshotEntitlementCacheForTest().offlineSignedJws)

                // 3. Fresh unacknowledged bound purchase caps optimistic offline JWS strictly to
                // 72h OUTAGE_GRACE_MS (Google Play 72h acknowledgement window), NEVER 365 days!
                controller.handlePlayPurchasesUpdate(
                    status = PlayBillingLaunchResult.LAUNCHED,
                    records =
                        listOf(
                            PlayPurchaseRecord(
                                purchaseToken = "tok-fresh-offline",
                                productIds = listOf("vipi.immersion.annual"),
                                obfuscatedAccountId = billingAccountHex,
                                purchased = true,
                                pending = false,
                                acknowledged = false,
                                purchaseTimeMs = nowMs,
                            )
                        ),
                )
                assertTrue(controller.hasUnlimitedImmersion)
                val optimisticJws =
                    requireNotNull(controller.snapshotEntitlementCacheForTest().offlineSignedJws)
                assertEquals(
                    nowMs + ImmersionQuotaPolicy.OUTAGE_GRACE_MS,
                    optimisticJws.expiresAtMs,
                )

                // 4. Multi-record Restore + ALREADY_OWNED + background onAppResumed reconciliation:
                // Valid annual purchase + older mismatched legacy token -> valid subscription wins
                // and is NOT clobbered by the stale secondary token!
                controller.wipeForErasure(QuotaErasureTrigger.DEVICE_REPLACEMENT)
                controller.seedStateForTest(
                    state = QuotaPersistentState(),
                    cache = CachedEntitlementState(billingAccountId = billingAccountHex),
                )
                gateway.ownedSubscriptions =
                    listOf(
                        PlayPurchaseRecord(
                            purchaseToken = "tok-stale-other-account",
                            productIds = listOf("vipi_base"),
                            obfuscatedAccountId = otherBillingHex,
                            purchased = true,
                            pending = false,
                            acknowledged = true,
                            purchaseTimeMs = nowMs - 86_400_000L,
                        ),
                        PlayPurchaseRecord(
                            purchaseToken = "tok-bg-unacked-valid",
                            productIds = listOf("vipi.immersion.annual"),
                            obfuscatedAccountId = billingAccountHex,
                            purchased = true,
                            pending = false,
                            acknowledged = false,
                            purchaseTimeMs = nowMs,
                        ),
                    )
                transport.onRequest = { method, path, body ->
                    if (method == "POST" && path == "/v1/purchases/google") {
                        if (body?.optString("purchase_token") != "tok-bg-unacked-valid") {
                            throw ServiceFailure(409, "purchase_account_mismatch")
                        }
                    }
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put("billing_account_id", billingAccountHex)
                        .put("server_time", Instant.ofEpochMilli(nowMs + 500L).toString())
                        .put(
                            "immersion_unlimited",
                            JSONObject()
                                .put("active", true)
                                .put("access_source", "store")
                                .put(
                                    "expires_at",
                                    Instant.ofEpochMilli(nowMs + 365L * 86_400_000L).toString(),
                                ),
                        )
                }
                controller.onAppResumed()
                assertTrue(controller.hasUnlimitedImmersion)
                assertEquals(
                    SubscriptionEntitlementTier.IMMERSION_UNLIMITED,
                    controller.entitlementTier,
                )
                assertTrue(
                    transport.requests.any {
                        it.first == "POST" &&
                            it.second == "/v1/purchases/google" &&
                            it.third?.optString("purchase_token") == "tok-bg-unacked-valid"
                    }
                )
            } finally {
                controller.close()
            }
        }

    @Test
    fun parallelSlot100CoroutineRaceAdmitsExactlyOneWithoutVaultPoisoningOrBrowserDomLeak() =
        runBlocking {
            val nowMs = baseTimeMs + 4_000_000L
            val vault = ConcurrentTestVaultStore(TestVaultStore(accountId))
            val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
            seedFilledEntries(controller, count = 99, startAtMs = baseTimeMs)

            // 1. Photo OCR finding NoTextFound at 99/100 MUST release its reservation cleanly!
            val noTextPhoto =
                PhotoTextOverlayController(
                    attachmentId = "empty-photo-99",
                    targetLanguage = "es",
                    knownLanguage = "en",
                    quota = controller,
                )
            noTextPhoto.toggle()
            noTextPhoto.runAnalysis(800f, 1200f) { PhotoTextRecognitionOutcome.NoTextFound }
            assertEquals(PhotoTextOverlayPhase.NoTextFound, noTextPhoto.phase)
            assertEquals(99, controller.snapshotStateForTest().ringState.entries.size)

            // 2. Barrier-synchronized 10-way parallel race on the single remaining 100th slot
            // across default NEW_WORD (Shallow) chat, FULL_MESSAGES (Deep) chat, and Browser!
            val startGate = CompletableDeferred<Unit>()
            val slowTranslator =
                object : LanguageTranslation {
                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String {
                        delay(25L)
                        return "[$target] $text"
                    }

                    override suspend fun isReady(source: String, target: String): Boolean = true

                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override fun close() = Unit
                }
            val translationStore = FullMessageTranslationStore(vault)
            val shallowOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    store = translationStore,
                    translator = slowTranslator,
                    language = FakeLanguageId("en"),
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.NEW_WORD,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                    quota = controller,
                )
            val deepOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "fr",
                    store = translationStore,
                    translator = slowTranslator,
                    language = FakeLanguageId("en"),
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                    quota = controller,
                )
            try {
                val shallowIds = (1..6).map { "race-shallow-$it" }
                val deepIds = (1..4).map { "race-deep-$it" }
                val outcomes = coroutineScope {
                    val jobs =
                        shallowIds.map { id ->
                            async(Dispatchers.Default) {
                                startGate.await()
                                try {
                                    shallowOwner.resolve(id, "Hello world $id")
                                    id to true
                                } catch (_: QuotaPausedTaskException) {
                                    id to false
                                }
                            }
                        } +
                            deepIds.map { id ->
                                async(Dispatchers.Default) {
                                    startGate.await()
                                    try {
                                        deepOwner.resolve(id, "Bonjour monde $id")
                                        id to true
                                    } catch (_: QuotaPausedTaskException) {
                                        id to false
                                    }
                                }
                            }
                    startGate.complete(Unit)
                    jobs.awaitAll()
                }

                val admitted = outcomes.filter { it.second }.map { it.first }
                val paused = outcomes.filterNot { it.second }.map { it.first }
                assertEquals("Strictly 1 item may claim slot #100", 1, admitted.size)
                assertEquals(9, paused.size)
                assertEquals(100, controller.snapshotStateForTest().ringState.entries.size)

                // Verify ZERO paused NEW_WORD items leaked into VaultStore or bypass on re-resolve!
                for (pausedId in paused.filter { it.startsWith("race-shallow-") }) {
                    assertFalse(
                        "Paused item $pausedId must not write KIND_MSG_INDEX to vault",
                        translationStore.hasAnyImmersionRecord(pausedId),
                    )
                    try {
                        shallowOwner.resolve(pausedId, "Hello world $pausedId")
                        fail(
                            "Re-resolving paused $pausedId must remain paused, not RERENDER_EXISTING"
                        )
                    } catch (_: QuotaPausedTaskException) {
                        // Expected
                    }
                }

                // Verify BrowserPageQuotaGate blocks DOM & Reader commit injection at 100/100!
                val browserGate = BrowserPageQuotaGate(controller)
                assertFalse(
                    browserGate.commitTranslatedPage(
                        "https://example.com/101",
                        anyTranslated = true,
                    )
                )
            } finally {
                shallowOwner.close()
                deepOwner.close()
                controller.close()
            }
        }

    @Test
    fun outgoingShallowSeedPersistsMarkerPast24hAndUntranslatedEmojiNeverBurnsQuota() =
        runBlocking {
            var nowMs = baseTimeMs + 5_000_000L
            val vault = TestVaultStore(accountId)
            val (controller, _) = newController(vault = vault, deviceNow = { nowMs })
            val store = FullMessageTranslationStore(vault)
            val shallowOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    store = store,
                    translator = FakeTranslator(ready = true),
                    language = FakeLanguageId("en"),
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.NEW_WORD,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                    quota = controller,
                )
            try {
                // 1. Emoji-only / numeric messages with 0 translated characters charge 0 slots!
                shallowOwner.resolve("emoji-only-1", "👍🎉")
                shallowOwner.resolve("digits-only-1", "2026")
                assertEquals(0, controller.snapshotStateForTest().ringState.entries.size)

                // 2. Outgoing LiveComposerLens NEW_WORD seed charges +1 at T0 and writes marker
                shallowOwner.seedPreparedTranslation(
                    "out-shallow-1",
                    "See you tomorrow",
                    FullMessageTranslation(
                        original = "See you tomorrow",
                        practiceText = "See you mañana",
                        meaningText = "See you tomorrow",
                        inputLanguage = "en",
                        practiceLanguage = "es",
                        meaningLanguage = "en",
                        mode = ImmersionMode.NEW_WORD,
                    ),
                )
                withTimeout(2_000L) {
                    while (!store.hasAnyImmersionRecord("out-shallow-1")) delay(10L)
                }
                assertEquals(1, controller.snapshotStateForTest().ringState.entries.size)

                // Advance +25h (past 24h rolling window eviction!) and toggle Shallow -> Deep:
                // must charge 0 additional slots!
                nowMs += 25L * 3_600_000L
                val deepOwner =
                    ConversationTranslation(
                        context = null,
                        source = "en",
                        target = "es",
                        store = store,
                        translator = FakeTranslator(ready = true),
                        language = FakeLanguageId("en"),
                        reading = { _, _ -> FullMessageReading.notNeeded() },
                        mode = ImmersionMode.FULL_MESSAGES,
                        romanizedNormalizer = null,
                        mainDispatcher = Dispatchers.Unconfined,
                        quota = controller,
                    )
                try {
                    deepOwner.resolve("out-shallow-1", "See you tomorrow")
                    assertEquals(0, controller.snapshotStateForTest().ringState.entries.size)
                } finally {
                    deepOwner.close()
                }
            } finally {
                shallowOwner.close()
                controller.close()
            }
        }

    @Test
    fun entitlementParserHardeningEpochAntiResurrectionOfflineRollbackAndUnderscoreUrls() =
        runBlocking {
            var nowMs = baseTimeMs + 6_000_000L
            // 1. ImmersionEntitlementParser hardening against free/cardless_trial leaks & blank IDs
            val nonPaidUnlimited =
                ImmersionEntitlementParser.parse(
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put(
                            "immersion_unlimited",
                            JSONObject().put("active", true).put("access_source", "free"),
                        ),
                    expectedAccountId = accountId,
                )
            assertEquals(SubscriptionEntitlementTier.FREE, nonPaidUnlimited.tier)

            val inactiveUnlimitedWithRootBase =
                ImmersionEntitlementParser.parse(
                    JSONObject()
                        .put("app_account_token", accountId.toString())
                        .put("tier", "base")
                        .put("immersion_unlimited", JSONObject().put("active", false))
                        .put(
                            "base",
                            JSONObject().put("active", true).put("access_source", "free"),
                        ),
                    expectedAccountId = accountId,
                )
            assertEquals(SubscriptionEntitlementTier.FREE, inactiveUnlimitedWithRootBase.tier)

            for (badPayload in
                listOf(
                    JSONObject().put("app_account_token", "   "),
                    JSONObject().put("billing_account_id", "not-64-hex"),
                    JSONObject()
                        .put(
                            "billing_account_id",
                            "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
                        ),
                )) {
                try {
                    ImmersionEntitlementParser.parse(
                        badPayload,
                        expectedAccountId = accountId,
                        expectedBillingAccountId = billingAccountHex,
                    )
                    fail("Expected malformed/mismatched account field to fail closed")
                } catch (_: IllegalArgumentException) {
                    // Expected fail-closed
                }
            }

            // 2. Underscore hostname browserPageItemId collision prevention + zero URL leak
            val idSubA =
                ImmersionQuotaController.browserPageItemId(
                    "https://SUB_A.example.com:443/p?x=1#top"
                )
            val idSubASame =
                ImmersionQuotaController.browserPageItemId("https://sub_a.example.com/p?x=1#end")
            val idSubB =
                ImmersionQuotaController.browserPageItemId("https://sub_b.example.com/p?x=1#top")
            assertEquals(idSubA, idSubASame)
            assertNotEquals(idSubA, idSubB)
            assertFalse(idSubA.contains("example"))

            // 3. Session epoch prevents in-flight refreshEntitlements() from resurrecting wiped
            // state after sign-out!
            val vault = TestVaultStore(accountId)
            val transport = FakeTransport()
            val (controller, _) =
                newController(vault = vault, transport = transport, deviceNow = { nowMs })
            try {
                val requestEntered = CompletableDeferred<Unit>()
                val releaseResponse = CompletableDeferred<Unit>()
                val bgClient =
                    ImmersionBillingClient(
                        api =
                            object : ChatTransport {
                                override suspend fun request(
                                    method: String,
                                    path: String,
                                    body: JSONObject?,
                                    device: DeviceCredential?,
                                    query: Map<String, String>,
                                ): JSONObject {
                                    requestEntered.complete(Unit)
                                    releaseResponse.await()
                                    return JSONObject()
                                        .put("app_account_token", accountId.toString())
                                        .put(
                                            "immersion_unlimited",
                                            JSONObject()
                                                .put("active", true)
                                                .put("access_source", "store"),
                                        )
                                }
                            },
                        accountId = accountId,
                        gateway = FakeBillingGateway(),
                    )
                controller.attachSession(vault, accountId, transport, false, bgClient)
                val inflight = launch(Dispatchers.Default) { controller.refreshEntitlements() }
                requestEntered.await()
                controller.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
                releaseResponse.complete(Unit)
                inflight.join()
                assertFalse(controller.hasUnlimitedImmersion)
                assertTrue(ImmersionQuotaStore.verifyZeroResidualQuotaRecords(vault))

                // 4. Cold-offline backward clock jump (lastObservedServerMs == 0L) clamps new
                // entries to high-water so 1971 <-> 2026 clock ping-pong cannot evict active slots!
                val freshOfflineClient =
                    ImmersionBillingClient(transport, accountId, FakeBillingGateway())
                controller.attachSession(vault, accountId, transport, false, freshOfflineClient)
                controller.commitCountableImmersion(
                    "offline-t0-item",
                    ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                )
                val t0 = nowMs
                nowMs = 31_536_000_000L // 1971 rollback while offline
                val rolledDecision =
                    controller.commitCountableImmersion(
                        "offline-rolled-item",
                        ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                    )
                assertTrue(rolledDecision.rollbackClamped)
                assertEquals(t0, rolledDecision.effectiveNowMs)
                nowMs = t0 + 1_000L
                assertTrue(controller.isItemCountedInWindow("offline-t0-item"))
                assertTrue(controller.isItemCountedInWindow("offline-rolled-item"))
            } finally {
                controller.close()
            }
        }

    @Test
    fun billingClientClassifies403FullAccountAnd410PurchasesUnavailableAsAuthoritativeRejected() =
        runBlocking {
            val nowMs = baseTimeMs + 7_000_000L
            val vault = TestVaultStore(accountId)
            val transport = FakeTransport()
            val gateway = FakeBillingGateway()
            val (controller, client) =
                newController(
                    vault = vault,
                    transport = transport,
                    gateway = gateway,
                    deviceNow = { nowMs },
                )
            try {
                // 1. Direct ImmersionBillingClient classification for 403 / 410 account & purchase
                // blocks vs transient 403/503 outages.
                for ((status, code) in
                    listOf(
                        403 to "full_account_required",
                        403 to "account_unavailable",
                        410 to "purchases_unavailable",
                        410 to "account_unavailable",
                    )) {
                    transport.onRequest = { _, _, _ -> throw ServiceFailure(status, code) }
                    val fetchRes = client.fetchEntitlements()
                    assertEquals(EntitlementSyncResult.AuthoritativeRejected(code), fetchRes)
                    val verifyRes = client.verifyGooglePurchase("tok-rejected-$status-$code")
                    assertEquals(EntitlementSyncResult.AuthoritativeRejected(code), verifyRes)
                }

                // Unrecognized proxy/WAF 403 remains transient so paying users keep offline grace.
                transport.onRequest = { _, _, _ -> throw ServiceFailure(403, "edge_waf_temporary") }
                assertEquals(
                    EntitlementSyncResult.TransientUnavailable("edge_waf_temporary"),
                    client.fetchEntitlements(),
                )

                // 2. Controller must NEVER hold an optimistic local unlock when backend returns
                // 403 full_account_required or 410 purchases_unavailable on a fresh purchase!
                for ((status, code) in
                    listOf(403 to "full_account_required", 410 to "purchases_unavailable")) {
                    controller.seedStateForTest(
                        state = QuotaPersistentState(),
                        cache = CachedEntitlementState(billingAccountId = billingAccountHex),
                    )
                    transport.onRequest = { _, _, _ -> throw ServiceFailure(status, code) }
                    controller.handlePlayPurchasesUpdate(
                        status = PlayBillingLaunchResult.LAUNCHED,
                        records =
                            listOf(
                                PlayPurchaseRecord(
                                    purchaseToken = "tok-no-optimistic-$status",
                                    productIds = listOf("vipi.immersion.annual"),
                                    obfuscatedAccountId = billingAccountHex,
                                    purchased = true,
                                    pending = false,
                                    acknowledged = false,
                                    purchaseTimeMs = nowMs,
                                )
                            ),
                    )
                    assertFalse(
                        "HTTP $status $code must never hold optimistic local unlock",
                        controller.hasUnlimitedImmersion,
                    )
                    assertTrue(
                        "HTTP $status $code must mark entitlement explicitly revoked",
                        controller.snapshotEntitlementCacheForTest().explicitlyRevoked,
                    )
                    assertNull(controller.snapshotEntitlementCacheForTest().offlineSignedJws)
                }
            } finally {
                controller.close()
            }
        }
}
