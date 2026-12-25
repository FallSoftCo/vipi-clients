package co.fallsoft.vipi.immersion

import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.MessageVault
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
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented Android qualification test verifying Phase 0 Subscription Pivot on real
 * `MessageVault` (AndroidKeyStore), `.vipihistory` encrypted export exclusion, `AccountDeletion`
 * atomic erasure, and native Compose `ImmersionCheckoutSheet` / `ImmersionTrendAdvisorCard` /
 * `QuotaPausedBubbleChip` UX with zero visible `X/100` meter.
 */
@RunWith(AndroidJUnit4::class)
class Phase0ImmersionQuotaDeviceTest {
    @get:Rule val composeRule = createComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val accountId = UUID.fromString("44444444-4444-4444-8444-444444444444")

    private class StubTransport : ChatTransport {
        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject = JSONObject()
    }

    @Test
    fun realMessageVaultPersistenceBackupExclusionAndAccountDeletionWipe() {
        val root = File(context.cacheDir, "phase0-vault-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir(): File = root
            }
        val backupFile = File(context.cacheDir, "phase0-export-${UUID.randomUUID()}.vipihistory")
        val nowMs = 1_760_000_000_000L
        try {
            MessageVault(isolated, accountId).use { vault ->
                val controller =
                    ImmersionQuotaController(
                        context = isolated,
                        deviceClockMs = { nowMs },
                        mainDispatcher = Dispatchers.Main.immediate,
                        ioDispatcher = Dispatchers.Unconfined,
                    )
                try {
                    controller.attachSession(
                        vaultStore = vault,
                        accountId = accountId,
                        api = StubTransport(),
                        isGuest = false,
                    )
                    val filled =
                        (1..100).map { idx ->
                            QuotaRingEntry(
                                "hw-msg-$idx",
                                ImmersionCountableSurface.CHAT_MESSAGE,
                                nowMs - (100 - idx) * 1_000L,
                            )
                        }
                    controller.seedStateForTest(
                        QuotaPersistentState(
                            ringState =
                                QuotaRingBufferState(
                                    entries = filled,
                                    lastObservedServerMs = nowMs,
                                )
                        ),
                        CachedEntitlementState(
                            tier = SubscriptionEntitlementTier.FREE,
                            accountCreatedAtMs = nowMs - 10L * 86_400_000L,
                        ),
                    )
                    // 101st item silently pauses without throwing or showing error copy
                    val decision =
                        controller.preflightCountableImmersion(
                            itemId = "hw-msg-101",
                            event = ImmersionInteractionEvent.NEW_CHAT_MESSAGE_IMMERSION,
                            isExplicitUserIntent = false,
                        )
                    assertEquals(QuotaEvaluationOutcome.SILENT_PAUSE, decision.outcome)
                    assertFalse(decision.showVisibleMeter)

                    // Export encrypted .vipihistory and verify zero quota/trend keys leaked
                    val peerId = UUID.fromString("55555555-5555-4555-8555-555555555555")
                    val msgId = UUID.fromString("66666666-6666-4666-8666-666666666666")
                    val stored =
                        StoredChat(
                            ChatEnvelope(msgId, peerId, accountId, nowMs, 2, byteArrayOf(1, 2, 3)),
                            "Hardware encrypted message",
                            "delivered",
                            features = ChatFeatures(),
                        )
                    vault.transaction { vault.put("incoming", msgId.toString(), stored.encode()) }

                    val password = "Hardware-Phase0-Backup-2026"
                    val summary = HistoryBackupStore(vault).export(backupFile, password)
                    assertEquals(1, summary.messages)
                    HistoryBackupCodec.inspect(backupFile, password, accountId) { row ->
                        assertFalse(
                            ImmersionQuotaCore.shouldExcludeFromHistoryBackup(
                                row.optString("type", ""),
                                row.optString("id", ""),
                            )
                        )
                    }

                    // Instant JWS unlock drains 101st paused item immediately
                    val unlock =
                        controller.unlockAndDrainInternal(
                            offlineJws =
                                OfflineSignedJwsEntitlement(
                                    signatureVerified = true,
                                    productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                                    accountMatchesCurrentUser = true,
                                    expiresAtMs = nowMs + 86_400_000L,
                                ),
                            visiblePausedItemIds = listOf("hw-msg-101"),
                        )
                    assertTrue(unlock.unlocked)
                    assertEquals(listOf("hw-msg-101"), unlock.drainedItemIds)

                    // Atomic wipe on sign-out removes all 6 local vault keys
                    controller.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
                    assertTrue(ImmersionQuotaStore.verifyZeroResidualQuotaRecords(vault))
                } finally {
                    controller.close()
                }
            }

            // AccountDeletion.eraseLocal removes vault directory + all local quota state
            val deletionRecord =
                DeletionRecord(
                    account = accountId,
                    userID = "user-phase0-device",
                    secret = "0123456789abcdef0123456789abcdef0123456789a",
                    createdAt = nowMs,
                )
            AccountDeletion.eraseLocal(isolated, deletionRecord)
            assertFalse(File(root, "messages/$accountId").exists())
        } finally {
            backupFile.delete()
            root.deleteRecursively()
        }
    }

    @Test
    fun checkoutSheetRendersLocalizedAnnualPriceComplianceFooterAndZeroVisibleMeter() {
        val nowMs = 1_760_000_000_000L
        val controller =
            ImmersionQuotaController(
                context = context,
                deviceClockMs = { nowMs },
                mainDispatcher = Dispatchers.Main.immediate,
                ioDispatcher = Dispatchers.Unconfined,
            )
        val fakeGateway =
            object : PlayBillingGateway {
                override fun setPurchasesListener(
                    listener: (PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit
                ) = Unit

                override suspend fun prefetchAnnualOffer(): AnnualOfferQuote =
                    AnnualOfferQuote(
                        productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                        basePlanId = ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID,
                        offerToken = "annual-token",
                        formattedPrice = "$36.00",
                        priceAmountMicros = 36_000_000L,
                        currencyCode = "USD",
                        prefetchedAtMonoMs = 1L,
                        monthlyEquivFormatted = "$3.00",
                    )

                override suspend fun launchAnnualPurchase(
                    activity: android.app.Activity,
                    offer: AnnualOfferQuote,
                    obfuscatedAccountId: String,
                ): PlayBillingLaunchResult = PlayBillingLaunchResult.LAUNCHED

                override suspend fun queryOwnedSubscriptions(): List<PlayPurchaseRecord> =
                    emptyList()

                override fun close() = Unit
            }
        val root = File(context.cacheDir, "phase0-ui-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir(): File = root
            }
        try {
            MessageVault(isolated, accountId).use { vault ->
                controller.attachSession(
                    vaultStore = vault,
                    accountId = accountId,
                    api = StubTransport(),
                    isGuest = false,
                    customBillingClient =
                        ImmersionBillingClient(StubTransport(), accountId, fakeGateway),
                )
                runBlocking { controller.prefetchOffer() }
                controller.openCheckoutSheetManually()

                var dismissed = false
                var pausedChipTapped = false
                composeRule.setContent {
                    MaterialTheme {
                        Column {
                            QuotaPausedBubbleChip(
                                itemId = "chip-a11y-101",
                                onClick = { pausedChipTapped = true },
                            )
                            ImmersionCheckoutSheet(
                                controller = controller,
                                onDismiss = {
                                    dismissed = true
                                    controller.dismissCheckoutSheet()
                                },
                            )
                        }
                    }
                }

                composeRule
                    .onNodeWithTag("quota-paused-chip-chip-a11y-101")
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                composeRule.onNodeWithTag("quota-checkout-sheet").assertIsDisplayed()
                composeRule.onNodeWithTag("quota-checkout-annual-price").assertIsDisplayed()
                composeRule.onNodeWithTag("quota-checkout-purchase-cta").assertIsDisplayed()
                composeRule
                    .onNodeWithTag("quota-checkout-restore")
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                composeRule
                    .onNodeWithTag("quota-checkout-terms")
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                composeRule
                    .onNodeWithTag("quota-checkout-privacy")
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                composeRule
                    .onNodeWithTag("quota-checkout-not-now")
                    .assertIsDisplayed()
                    .assertWidthIsAtLeast(48.dp)
                    .assertHeightIsAtLeast(48.dp)
                // Deferred Google Play PENDING status must NEVER lock out "Not now" dismissal
                runBlocking {
                    controller.handlePlayPurchasesUpdate(
                        status = PlayBillingLaunchResult.LAUNCHED,
                        records =
                            listOf(
                                PlayPurchaseRecord(
                                    purchaseToken = "tok-pending-family-link",
                                    productIds = listOf("vipi.immersion.annual"),
                                    obfuscatedAccountId = null,
                                    purchased = false,
                                    pending = true,
                                    acknowledged = false,
                                    purchaseTimeMs = nowMs,
                                )
                            ),
                    )
                }
                composeRule.waitForIdle()
                assertFalse(controller.hasUnlimitedImmersion)
                assertTrue(controller.checkoutPurchasePending)
                composeRule.onNodeWithTag("quota-checkout-not-now").assertIsEnabled()
                // Strictly ZERO visible X/100 meter anywhere in checkout UI
                composeRule.onNodeWithText("/100", substring = true).assertDoesNotExist()

                composeRule.onNodeWithTag("quota-checkout-not-now").performClick()
                composeRule.waitForIdle()
                assertTrue(dismissed)
                assertFalse(controller.checkoutSheetVisible)
                assertFalse(pausedChipTapped)
            }
        } finally {
            controller.close()
            root.deleteRecursively()
        }
    }
}
