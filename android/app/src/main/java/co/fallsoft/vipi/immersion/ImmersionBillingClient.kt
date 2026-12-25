package co.fallsoft.vipi.immersion

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import co.fallsoft.vipi.quota.ImmersionQuotaPolicy
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ServiceFailure
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import java.io.IOException
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

internal data class AnnualOfferQuote(
    val productId: String,
    val basePlanId: String,
    val offerToken: String,
    val formattedPrice: String,
    val priceAmountMicros: Long,
    val currencyCode: String,
    val prefetchedAtMonoMs: Long,
    val monthlyEquivFormatted: String? = null,
    internal val productDetailsRef: ProductDetails? = null,
)

internal data class PlayPurchaseRecord(
    val purchaseToken: String,
    val productIds: List<String>,
    val obfuscatedAccountId: String?,
    val purchased: Boolean,
    val pending: Boolean,
    val acknowledged: Boolean,
    val purchaseTimeMs: Long,
    val suspended: Boolean = false,
)

internal enum class PlayBillingLaunchResult {
    LAUNCHED,
    ALREADY_OWNED,
    USER_CANCELED,
    UNAVAILABLE,
    ERROR,
}

internal sealed interface EntitlementSyncResult {
    data class Verified(val snapshot: ParsedEntitlementSnapshot) : EntitlementSyncResult

    data class TransientUnavailable(val code: String) : EntitlementSyncResult

    data class AuthoritativeRejected(val code: String) : EntitlementSyncResult
}

internal interface PlayBillingGateway : AutoCloseable {
    fun setPurchasesListener(listener: (PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit)

    suspend fun prefetchAnnualOffer(): AnnualOfferQuote?

    suspend fun launchAnnualPurchase(
        activity: Activity,
        offer: AnnualOfferQuote,
        obfuscatedAccountId: String,
    ): PlayBillingLaunchResult

    suspend fun queryOwnedSubscriptions(): List<PlayPurchaseRecord>
}

internal object ImmersionPlayProducts {
    const val PRIMARY_ANNUAL_PRODUCT_ID = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID
    const val GOOGLE_ANNUAL_ALIAS_PRODUCT_ID = "vipi_immersion"
    const val ANNUAL_BASE_PLAN_ID = ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID
    const val ANNUAL_BILLING_PERIOD = "P1Y"

    val CHECKOUT_PRODUCT_IDS: List<String> =
        listOf(PRIMARY_ANNUAL_PRODUCT_ID, GOOGLE_ANNUAL_ALIAS_PRODUCT_ID)

    val RESTORABLE_PRODUCT_IDS: Set<String> =
        ImmersionQuotaPolicy.ALLOWED_UNLIMITED_PRODUCT_IDS +
            setOf(GOOGLE_ANNUAL_ALIAS_PRODUCT_ID, "vipi_base", "vipi_bot_mini")

    fun sortEligiblePurchases(records: List<PlayPurchaseRecord>): List<PlayPurchaseRecord> =
        records
            .filter { it.purchased && !it.pending && !it.suspended }
            .sortedWith(
                compareByDescending<PlayPurchaseRecord> { rec ->
                        rec.productIds.any { it in CHECKOUT_PRODUCT_IDS }
                    }
                    .thenByDescending { it.purchaseTimeMs }
            )

    fun filterUnacknowledgedForAccount(
        owned: List<PlayPurchaseRecord>,
        expectedBillingId: String,
    ): List<PlayPurchaseRecord> = owned.filter { rec ->
        rec.purchased &&
            !rec.pending &&
            !rec.suspended &&
            !rec.acknowledged &&
            rec.obfuscatedAccountId?.trim()?.lowercase(Locale.ROOT) == expectedBillingId &&
            rec.productIds.any { it in RESTORABLE_PRODUCT_IDS }
    }

    fun formatSubordinateMonthlyEquiv(
        priceAmountMicros: Long,
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
    ): String? {
        if (priceAmountMicros <= 0L || currencyCode.isBlank()) return null
        return try {
            val currency = Currency.getInstance(currencyCode.uppercase(Locale.ROOT))
            val formatter = NumberFormat.getCurrencyInstance(locale)
            formatter.currency = currency
            val monthlyAmount = priceAmountMicros.toDouble() / 1_000_000.0 / 12.0
            formatter.format(monthlyAmount)
        } catch (_: Exception) {
            null
        }
    }

    fun selectAnnualOfferQuote(
        detailsList: List<ProductDetails>,
        nowMonoMs: Long = SystemClock.elapsedRealtime(),
    ): AnnualOfferQuote? {
        val ordered = CHECKOUT_PRODUCT_IDS.mapNotNull { pid ->
            detailsList.firstOrNull { it.productId == pid }
        }
        for (product in ordered) {
            val annualOffer =
                product.subscriptionOfferDetails.orEmpty().firstOrNull { offer ->
                    val phase = offer.pricingPhases.pricingPhaseList.singleOrNull()
                    offer.basePlanId == ANNUAL_BASE_PLAN_ID &&
                        offer.offerId == null &&
                        phase?.billingPeriod == ANNUAL_BILLING_PERIOD &&
                        phase.priceAmountMicros > 0L &&
                        phase.recurrenceMode == ProductDetails.RecurrenceMode.INFINITE_RECURRING
                } ?: continue
            val phase = annualOffer.pricingPhases.pricingPhaseList.single()
            return AnnualOfferQuote(
                productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                basePlanId = ANNUAL_BASE_PLAN_ID,
                offerToken = annualOffer.offerToken,
                formattedPrice = phase.formattedPrice,
                priceAmountMicros = phase.priceAmountMicros,
                currencyCode = phase.priceCurrencyCode,
                prefetchedAtMonoMs = nowMonoMs,
                monthlyEquivFormatted =
                    formatSubordinateMonthlyEquiv(phase.priceAmountMicros, phase.priceCurrencyCode),
                productDetailsRef = product,
            )
        }
        return null
    }
}

/**
 * Production Google Play Billing Library adapter (`com.android.billingclient:billing-ktx:9.1.0`).
 * Supports pre-fetching `vipi.immersion.annual` / `vipi_immersion` (`basePlanId == "annual"`, zero
 * free trial), launching Play checkout bound to `obfuscatedAccountId = billing_account_id`, and
 * restoring active/legacy subscriptions.
 */
internal class RealPlayBillingGateway(
    context: Context,
    private val scope: CoroutineScope,
    private val monoClockMs: () -> Long = SystemClock::elapsedRealtime,
) : PlayBillingGateway {
    private val appContext = context.applicationContext
    private val connectionLock = Mutex()
    @Volatile private var closed = false
    @Volatile
    private var listener: ((PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit)? = null

    private val lazyClient = lazy {
        BillingClient.newBuilder(appContext)
            .setListener { result, purchases ->
                val records = purchases.orEmpty().map(::toPlayPurchaseRecord)
                val status =
                    when (result.responseCode) {
                        BillingClient.BillingResponseCode.OK -> PlayBillingLaunchResult.LAUNCHED
                        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
                            PlayBillingLaunchResult.ALREADY_OWNED
                        BillingClient.BillingResponseCode.USER_CANCELED ->
                            PlayBillingLaunchResult.USER_CANCELED
                        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
                        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED ->
                            PlayBillingLaunchResult.UNAVAILABLE
                        else -> PlayBillingLaunchResult.ERROR
                    }
                scope.launch {
                    if (!closed) {
                        listener?.invoke(status, records)
                    }
                }
            }
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            )
            .enableAutoServiceReconnection()
            .build()
    }

    private val client: BillingClient
        get() = lazyClient.value

    override fun setPurchasesListener(
        listener: (PlayBillingLaunchResult, List<PlayPurchaseRecord>) -> Unit
    ) {
        this.listener = listener
    }

    private suspend fun ensureConnected() = connectionLock.withLock {
        check(!closed) { "Billing gateway closed" }
        if (client.isReady) return@withLock
        withTimeout(CONNECT_TIMEOUT_MS) {
            suspendCancellableCoroutine<Unit> { cont ->
                client.startConnection(
                    object : BillingClientStateListener {
                        override fun onBillingSetupFinished(result: BillingResult) {
                            if (!cont.isActive) return
                            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                                cont.resume(Unit)
                            } else {
                                cont.resumeWithException(
                                    IOException("Play Billing unavailable: ${result.responseCode}")
                                )
                            }
                        }

                        override fun onBillingServiceDisconnected() = Unit
                    }
                )
            }
        }
    }

    override suspend fun prefetchAnnualOffer(): AnnualOfferQuote? {
        if (closed) return null
        return try {
            ensureConnected()
            val details =
                try {
                    queryAnnualProductDetails()
                } catch (_: PlayServiceDisconnectedException) {
                    ensureConnected()
                    queryAnnualProductDetails()
                }
            if (closed) null
            else ImmersionPlayProducts.selectAnnualOfferQuote(details, monoClockMs())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: TimeoutCancellationException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun queryAnnualProductDetails(): List<ProductDetails> =
        withTimeout(QUERY_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val products =
                    ImmersionPlayProducts.CHECKOUT_PRODUCT_IDS.map { productId ->
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(productId)
                            .setProductType(BillingClient.ProductType.SUBS)
                            .build()
                    }
                client.queryProductDetailsAsync(
                    QueryProductDetailsParams.newBuilder().setProductList(products).build()
                ) { result, detailsResult ->
                    if (!cont.isActive) return@queryProductDetailsAsync
                    when (result.responseCode) {
                        BillingClient.BillingResponseCode.OK ->
                            cont.resume(detailsResult.productDetailsList)
                        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED ->
                            cont.resumeWithException(PlayServiceDisconnectedException())
                        else ->
                            cont.resumeWithException(
                                IOException("Product query failed: ${result.responseCode}")
                            )
                    }
                }
            }
        }

    override suspend fun launchAnnualPurchase(
        activity: Activity,
        offer: AnnualOfferQuote,
        obfuscatedAccountId: String,
    ): PlayBillingLaunchResult {
        if (closed || !BILLING_ACCOUNT_ID_REGEX.matches(obfuscatedAccountId)) {
            return PlayBillingLaunchResult.ERROR
        }
        val details = offer.productDetailsRef ?: return PlayBillingLaunchResult.UNAVAILABLE
        return try {
            ensureConnected()
            val productParams =
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .setOfferToken(offer.offerToken)
                    .build()
            val params =
                BillingFlowParams.newBuilder()
                    .setObfuscatedAccountId(obfuscatedAccountId)
                    .setProductDetailsParamsList(listOf(productParams))
                    .build()
            val result = client.launchBillingFlow(activity, params)
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> PlayBillingLaunchResult.LAUNCHED
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
                    PlayBillingLaunchResult.ALREADY_OWNED
                BillingClient.BillingResponseCode.USER_CANCELED ->
                    PlayBillingLaunchResult.USER_CANCELED
                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
                BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
                BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
                BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED ->
                    PlayBillingLaunchResult.UNAVAILABLE
                else -> PlayBillingLaunchResult.ERROR
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            PlayBillingLaunchResult.UNAVAILABLE
        }
    }

    override suspend fun queryOwnedSubscriptions(): List<PlayPurchaseRecord> {
        if (closed) return emptyList()
        ensureConnected()
        return try {
            queryOwnedSubscriptionsOnce()
        } catch (_: PlayServiceDisconnectedException) {
            ensureConnected()
            queryOwnedSubscriptionsOnce()
        }
    }

    private suspend fun queryOwnedSubscriptionsOnce(): List<PlayPurchaseRecord> =
        withTimeout(QUERY_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                client.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder()
                        .setProductType(BillingClient.ProductType.SUBS)
                        .includeSuspendedSubscriptions(true)
                        .build()
                ) { result, purchases ->
                    if (!cont.isActive) return@queryPurchasesAsync
                    when (result.responseCode) {
                        BillingClient.BillingResponseCode.OK ->
                            cont.resume(purchases.map(::toPlayPurchaseRecord))
                        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED ->
                            cont.resumeWithException(PlayServiceDisconnectedException())
                        else ->
                            cont.resumeWithException(
                                IOException("Purchase query failed: ${result.responseCode}")
                            )
                    }
                }
            }
        }

    private fun toPlayPurchaseRecord(purchase: Purchase): PlayPurchaseRecord =
        PlayPurchaseRecord(
            purchaseToken = purchase.purchaseToken,
            productIds = purchase.products,
            obfuscatedAccountId = purchase.accountIdentifiers?.obfuscatedAccountId,
            purchased =
                purchase.purchaseState == Purchase.PurchaseState.PURCHASED && !purchase.isSuspended,
            pending = purchase.purchaseState == Purchase.PurchaseState.PENDING,
            acknowledged = purchase.isAcknowledged,
            purchaseTimeMs = purchase.purchaseTime,
            suspended = purchase.isSuspended,
        )

    private class PlayServiceDisconnectedException : IOException("Play Billing disconnected")

    override fun close() {
        closed = true
        listener = null
        if (lazyClient.isInitialized()) {
            runCatching { client.endConnection() }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val QUERY_TIMEOUT_MS = 15_000L
    }
}

/**
 * Coordinates backend `/v1/entitlements` + `/v1/purchases/google` verification with
 * [PlayBillingGateway]. Strict `extra="forbid"` wire body (`{"purchase_token": token}`).
 */
internal class ImmersionBillingClient(
    private val api: ChatTransport,
    private val accountId: UUID,
    internal val gateway: PlayBillingGateway,
    private val expectedBillingAccountId: () -> String? = { null },
) : AutoCloseable {
    private val apiLock = Mutex()
    @Volatile private var closed = false

    suspend fun fetchEntitlements(): EntitlementSyncResult =
        executeEntitlementRequest(method = "GET", path = "/v1/entitlements", body = null)

    suspend fun verifyGooglePurchase(purchaseToken: String): EntitlementSyncResult {
        val clean = purchaseToken.trim()
        if (clean.isEmpty() || clean.length > 4096 || clean.any(Char::isWhitespace)) {
            return EntitlementSyncResult.AuthoritativeRejected("purchase_invalid")
        }
        val postResult =
            executeEntitlementRequest(
                method = "POST",
                path = "/v1/purchases/google",
                body = JSONObject().put("purchase_token", clean),
            )
        if (
            postResult is EntitlementSyncResult.TransientUnavailable &&
                postResult.code == "purchase_sync_conflict"
        ) {
            // Concurrent Google RTDN webhook or duplicate claim committed a newer verified_at for
            // the same account; reconcile immediately from authoritative GET /v1/entitlements.
            return fetchEntitlements()
        }
        if (postResult !is EntitlementSyncResult.Verified) return postResult
        // Follow up with authoritative GET /v1/entitlements to capture fresh billing metadata;
        // if that secondary read transiently fails, keep the verified POST snapshot.
        return when (val refreshed = fetchEntitlements()) {
            is EntitlementSyncResult.Verified -> refreshed
            is EntitlementSyncResult.TransientUnavailable -> postResult
            is EntitlementSyncResult.AuthoritativeRejected -> refreshed
        }
    }

    private suspend fun executeEntitlementRequest(
        method: String,
        path: String,
        body: JSONObject?,
    ): EntitlementSyncResult = apiLock.withLock {
        if (closed) return@withLock EntitlementSyncResult.TransientUnavailable("billing_closed")
        try {
            val response = api.request(method, path, body)
            val parsed =
                ImmersionEntitlementParser.parse(
                    response,
                    expectedAccountId = accountId,
                    expectedBillingAccountId = expectedBillingAccountId(),
                )
            EntitlementSyncResult.Verified(parsed)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            classifyServiceFailure(failure)
        } catch (_: IllegalArgumentException) {
            EntitlementSyncResult.AuthoritativeRejected("purchase_account_mismatch")
        } catch (_: Exception) {
            EntitlementSyncResult.TransientUnavailable("service_unavailable")
        }
    }

    private fun classifyServiceFailure(failure: ServiceFailure): EntitlementSyncResult =
        when {
            failure.code in AUTHORITATIVE_REJECTION_CODES || failure.status in setOf(400, 422) ->
                EntitlementSyncResult.AuthoritativeRejected(failure.code)
            else -> EntitlementSyncResult.TransientUnavailable(failure.code)
        }

    override fun close() {
        closed = true
        gateway.close()
    }

    companion object {
        private val AUTHORITATIVE_REJECTION_CODES =
            setOf(
                "purchase_invalid",
                "purchase_reference_corrupt",
                "purchase_account_mismatch",
                "purchase_environment_mismatch",
                "entitlement_revoked",
                "full_account_required",
                "account_unavailable",
                "purchases_unavailable",
            )
    }
}
