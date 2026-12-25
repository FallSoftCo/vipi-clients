package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.quota.ImmersionQuotaCore
import co.fallsoft.vipi.quota.ImmersionQuotaPolicy
import co.fallsoft.vipi.quota.OfflineSignedJwsEntitlement
import co.fallsoft.vipi.quota.QuotaErasureResult
import co.fallsoft.vipi.quota.QuotaErasureTrigger
import co.fallsoft.vipi.quota.QuotaPersistentState
import co.fallsoft.vipi.quota.SubscriptionEntitlementTier
import co.fallsoft.vipi.transport.ServerClock
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-only cached entitlement and billing-identity metadata persisted inside encrypted
 * [VaultStore] (`MessageVault`) under `immersion-entitlement-cache-v1`. Strictly excluded from
 * `.vipihistory` backups and wiped atomically on account deletion, sign-out, and device
 * replacement.
 */
internal data class CachedEntitlementState(
    val tier: SubscriptionEntitlementTier = SubscriptionEntitlementTier.FREE,
    val expiresAtMs: Long? = null,
    val outageGraceUntilMs: Long? = null,
    val explicitlyRevoked: Boolean = false,
    val billingAccountId: String? = null,
    val appAccountToken: String? = null,
    val purchasesReadyGoogle: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val accountCreatedAtMs: Long = 0L,
    val offlineSignedJws: OfflineSignedJwsEntitlement? = null,
    val pendingPurchaseToken: String? = null,
) {
    fun toJson(): JSONObject {
        val obj =
            JSONObject()
                .put("version", ImmersionQuotaPolicy.SCHEMA_VERSION)
                .put("tier", tier.wireName)
                .put("expires_at_ms", expiresAtMs ?: JSONObject.NULL)
                .put("outage_grace_until_ms", outageGraceUntilMs ?: JSONObject.NULL)
                .put("explicitly_revoked", explicitlyRevoked)
                .put("billing_account_id", billingAccountId ?: JSONObject.NULL)
                .put("app_account_token", appAccountToken ?: JSONObject.NULL)
                .put("purchases_ready_google", purchasesReadyGoogle)
                .put("last_synced_at_ms", lastSyncedAtMs)
                .put("account_created_at_ms", accountCreatedAtMs)
                .put("pending_purchase_token", pendingPurchaseToken ?: JSONObject.NULL)
        val jws = offlineSignedJws
        obj.put(
            "offline_signed_jws",
            if (jws == null) JSONObject.NULL
            else
                JSONObject()
                    .put("signature_verified", jws.signatureVerified)
                    .put("product_id", jws.productId)
                    .put("account_matches_current_user", jws.accountMatchesCurrentUser)
                    .put("expires_at_ms", jws.expiresAtMs)
                    .put("revoked_at_ms", jws.revokedAtMs ?: JSONObject.NULL),
        )
        return obj
    }

    fun withVerifiedSnapshot(
        snap: ParsedEntitlementSnapshot,
        nowMs: Long,
        lastObservedServerMs: Long,
        submittedToken: String?,
    ): CachedEntitlementState {
        val effectiveServer = maxOf(lastObservedServerMs, snap.serverTimeMs ?: 0L)
        val preservingStale = snap.verificationUnavailable && !snap.tier.grantsUnlimitedImmersion
        val resolvedTier = if (preservingStale) tier else snap.tier
        val resolvedExpires =
            if (preservingStale) snap.expiresAtMs ?: expiresAtMs else snap.expiresAtMs
        val grace =
            snap.outageGraceUntilMs ?: computeFallbackOutageGrace(snap, nowMs, effectiveServer)
        val nextJws =
            when {
                snap.explicitlyRevoked -> null
                snap.tier.grantsUnlimitedImmersion -> offlineSignedJws
                else -> null
            }
        val nextPending =
            if (submittedToken != null && pendingPurchaseToken == submittedToken) null
            else pendingPurchaseToken
        return copy(
            tier = resolvedTier,
            expiresAtMs = resolvedExpires,
            outageGraceUntilMs = grace,
            explicitlyRevoked = snap.explicitlyRevoked,
            billingAccountId = snap.billingAccountId ?: billingAccountId,
            appAccountToken = snap.appAccountToken ?: appAccountToken,
            purchasesReadyGoogle = snap.purchasesReadyGoogle,
            lastSyncedAtMs = maxOf(nowMs, effectiveServer),
            offlineSignedJws = nextJws,
            pendingPurchaseToken = nextPending,
        )
    }

    private fun computeFallbackOutageGrace(
        snap: ParsedEntitlementSnapshot,
        nowMs: Long,
        effectiveServer: Long,
    ): Long? {
        if (!snap.verificationUnavailable || !tier.grantsUnlimitedImmersion || explicitlyRevoked) {
            return null
        }
        val anchor =
            snap.expiresAtMs
                ?: expiresAtMs
                ?: lastSyncedAtMs.takeIf { it > 0L }
                ?: maxOf(nowMs, effectiveServer)
        return outageGraceUntilMs ?: (anchor + ImmersionQuotaPolicy.OUTAGE_GRACE_MS)
    }

    fun withTransientOutageGrace(nowMs: Long, lastObservedServerMs: Long): CachedEntitlementState {
        if (!tier.grantsUnlimitedImmersion || explicitlyRevoked || outageGraceUntilMs != null) {
            return this
        }
        val anchor =
            expiresAtMs ?: lastSyncedAtMs.takeIf { it > 0L } ?: maxOf(nowMs, lastObservedServerMs)
        return copy(outageGraceUntilMs = anchor + ImmersionQuotaPolicy.OUTAGE_GRACE_MS)
    }

    fun withAuthoritativeRejection(): CachedEntitlementState =
        copy(
            tier = SubscriptionEntitlementTier.FREE,
            explicitlyRevoked = true,
            offlineSignedJws = null,
            outageGraceUntilMs = null,
            pendingPurchaseToken = null,
        )

    companion object {
        fun fromJsonOrNull(raw: String): CachedEntitlementState? =
            try {
                val obj = JSONObject(raw)
                if (obj.optInt("version", -1) != ImmersionQuotaPolicy.SCHEMA_VERSION) return null
                val tier =
                    SubscriptionEntitlementTier.fromWireName(obj.optString("tier", "free"))
                        ?: SubscriptionEntitlementTier.FREE
                val jwsObj = obj.optJSONObject("offline_signed_jws")
                val jws = jwsObj?.let { j ->
                    OfflineSignedJwsEntitlement(
                        signatureVerified = j.optBoolean("signature_verified", false),
                        productId = j.optString("product_id", ""),
                        accountMatchesCurrentUser =
                            j.optBoolean("account_matches_current_user", false),
                        expiresAtMs = j.optLong("expires_at_ms", 0L),
                        revokedAtMs = optNullableLong(j, "revoked_at_ms"),
                    )
                }
                CachedEntitlementState(
                    tier = tier,
                    expiresAtMs = optNullableLong(obj, "expires_at_ms"),
                    outageGraceUntilMs = optNullableLong(obj, "outage_grace_until_ms"),
                    explicitlyRevoked = obj.optBoolean("explicitly_revoked", false),
                    billingAccountId =
                        optNullableString(obj, "billing_account_id")?.takeIf {
                            BILLING_ACCOUNT_ID_REGEX.matches(it)
                        },
                    appAccountToken = optNullableString(obj, "app_account_token"),
                    purchasesReadyGoogle = obj.optBoolean("purchases_ready_google", false),
                    lastSyncedAtMs = obj.optLong("last_synced_at_ms", 0L).coerceAtLeast(0L),
                    accountCreatedAtMs = obj.optLong("account_created_at_ms", 0L).coerceAtLeast(0L),
                    offlineSignedJws = jws,
                    pendingPurchaseToken = optNullableString(obj, "pending_purchase_token"),
                )
            } catch (_: Exception) {
                null
            }

        private fun optNullableLong(obj: JSONObject, key: String): Long? =
            if (!obj.has(key) || obj.isNull(key)) null else obj.optLong(key)

        private fun optNullableString(obj: JSONObject, key: String): String? =
            if (!obj.has(key) || obj.isNull(key)) null
            else obj.optString(key).takeIf { it.isNotBlank() }
    }
}

/** Parsed server response from `GET /v1/entitlements` or `POST /v1/purchases/google`. */
internal data class ParsedEntitlementSnapshot(
    val tier: SubscriptionEntitlementTier,
    val expiresAtMs: Long?,
    val outageGraceUntilMs: Long? = null,
    val explicitlyRevoked: Boolean,
    val verificationUnavailable: Boolean,
    val serverTimeMs: Long?,
    val billingAccountId: String?,
    val appAccountToken: String?,
    val purchasesReadyGoogle: Boolean,
)

internal val BILLING_ACCOUNT_ID_REGEX = Regex("[a-f0-9]{64}")

internal object ImmersionEntitlementParser {
    private val NON_PAID_BASE_SOURCES = setOf("free", "cardless_trial")

    fun parse(
        json: JSONObject,
        expectedAccountId: UUID? = null,
        expectedBillingAccountId: String? = null,
    ): ParsedEntitlementSnapshot {
        val rawToken = parseAppAccountTokenFailClosed(json, expectedAccountId)
        val billingAccountId = parseBillingAccountIdFailClosed(json, expectedBillingAccountId)
        val serverTimeMs = parseServerTimeMs(json)
        val purchasesReadyGoogle =
            json.optJSONObject("immersion_purchases_ready")?.optBoolean("google", false)
                ?: json.optJSONObject("purchases_ready")?.optBoolean("google", false)
                ?: false

        val unlimitedObj =
            json.optJSONObject("immersion_unlimited") ?: json.optJSONObject("unlimited_immersion")
        val baseObj = json.optJSONObject("base")
        val botMiniObj = json.optJSONObject("bot_mini")

        val verificationUnavailable =
            (unlimitedObj?.optBoolean("verification_unavailable", false) == true) ||
                (baseObj?.optBoolean("verification_unavailable", false) == true) ||
                (botMiniObj?.optBoolean("verification_unavailable", false) == true)

        val (tier, expiresAtMs, revoked) =
            resolveTierAndExpiry(json, unlimitedObj, baseObj, botMiniObj)
        val outageGraceUntilMs =
            if (tier.grantsUnlimitedImmersion && !revoked) {
                unlimitedObj?.let { parseIsoOrEpochMs(it, "outage_grace_until") }
                    ?: parseIsoOrEpochMs(json, "outage_grace_until")
            } else null
        return ParsedEntitlementSnapshot(
            tier = tier,
            expiresAtMs = expiresAtMs,
            outageGraceUntilMs = outageGraceUntilMs,
            explicitlyRevoked = revoked,
            verificationUnavailable = verificationUnavailable,
            serverTimeMs = serverTimeMs,
            billingAccountId = billingAccountId,
            appAccountToken = rawToken,
            purchasesReadyGoogle = purchasesReadyGoogle,
        )
    }

    private fun parseAppAccountTokenFailClosed(
        json: JSONObject,
        expectedAccountId: UUID?,
    ): String? {
        if (!json.has("app_account_token") || json.isNull("app_account_token")) return null
        val raw = json.optString("app_account_token").trim()
        require(raw.isNotEmpty()) { "entitlement_account_mismatch" }
        val parsedUuid =
            try {
                UUID.fromString(raw)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("entitlement_account_mismatch")
            }
        if (expectedAccountId != null) {
            require(parsedUuid == expectedAccountId) { "entitlement_account_mismatch" }
        }
        return raw
    }

    private fun parseBillingAccountIdFailClosed(
        json: JSONObject,
        expectedBillingAccountId: String?,
    ): String? {
        if (!json.has("billing_account_id") || json.isNull("billing_account_id")) return null
        val normalized = json.optString("billing_account_id").trim().lowercase(Locale.ROOT)
        require(BILLING_ACCOUNT_ID_REGEX.matches(normalized)) { "entitlement_account_mismatch" }
        if (expectedBillingAccountId != null) {
            require(normalized == expectedBillingAccountId.lowercase(Locale.ROOT)) {
                "entitlement_account_mismatch"
            }
        }
        return normalized
    }

    private fun resolveTierAndExpiry(
        root: JSONObject,
        unlimitedObj: JSONObject?,
        baseObj: JSONObject?,
        botMiniObj: JSONObject?,
    ): Triple<SubscriptionEntitlementTier, Long?, Boolean> {
        val rootRevoked = root.optBoolean("revoked", false)
        val unlimitedRevoked = unlimitedObj?.optBoolean("revoked", false) == true
        val rootTier =
            SubscriptionEntitlementTier.fromWireName(root.optString("tier", ""))?.takeIf {
                it.grantsUnlimitedImmersion
            }
        if (
            unlimitedObj != null &&
                unlimitedObj.optBoolean("active", false) &&
                !unlimitedRevoked &&
                !rootRevoked &&
                !hasNonPaidAccessSource(unlimitedObj)
        ) {
            return Triple(
                rootTier ?: SubscriptionEntitlementTier.IMMERSION_UNLIMITED,
                parseIsoOrEpochMs(unlimitedObj, "expires_at"),
                false,
            )
        }
        if (
            unlimitedObj == null &&
                rootTier != null &&
                !rootRevoked &&
                root.optBoolean("active", true) &&
                !hasNonPaidAccessSource(root) &&
                matchesRootTierNestedObject(rootTier, baseObj, botMiniObj)
        ) {
            return Triple(rootTier, parseIsoOrEpochMs(root, "expires_at"), false)
        }
        if (!rootRevoked && isPaidLegacyRecord(baseObj)) {
            return Triple(
                SubscriptionEntitlementTier.LEGACY_BASE,
                parseIsoOrEpochMs(requireNotNull(baseObj), "expires_at"),
                false,
            )
        }
        if (!rootRevoked && isPaidLegacyRecord(botMiniObj)) {
            return Triple(
                SubscriptionEntitlementTier.LEGACY_BOT_MINI,
                parseIsoOrEpochMs(requireNotNull(botMiniObj), "expires_at"),
                false,
            )
        }
        val expiredCandidate =
            unlimitedObj?.takeUnless(::hasNonPaidAccessSource)?.let {
                parseIsoOrEpochMs(it, "expires_at")
            }
                ?: baseObj?.takeIf(::wasPaidLegacyRecord)?.let {
                    parseIsoOrEpochMs(it, "expires_at")
                }
                ?: botMiniObj?.takeIf(::wasPaidLegacyRecord)?.let {
                    parseIsoOrEpochMs(it, "expires_at")
                }
        return Triple(
            SubscriptionEntitlementTier.FREE,
            expiredCandidate,
            rootRevoked || unlimitedRevoked,
        )
    }

    private fun matchesRootTierNestedObject(
        rootTier: SubscriptionEntitlementTier,
        baseObj: JSONObject?,
        botMiniObj: JSONObject?,
    ): Boolean =
        when (rootTier) {
            SubscriptionEntitlementTier.LEGACY_BASE ->
                baseObj == null || isPaidLegacyRecord(baseObj)
            SubscriptionEntitlementTier.LEGACY_BOT_MINI ->
                botMiniObj == null || isPaidLegacyRecord(botMiniObj)
            else -> true
        }

    private fun hasNonPaidAccessSource(obj: JSONObject): Boolean {
        if (!obj.has("access_source") || obj.isNull("access_source")) return false
        return obj.optString("access_source").trim().lowercase(Locale.ROOT) in NON_PAID_BASE_SOURCES
    }

    private fun isPaidLegacyRecord(obj: JSONObject?): Boolean {
        if (obj == null || !obj.optBoolean("active", false)) return false
        if (obj.optBoolean("revoked", false)) return false
        return !hasNonPaidAccessSource(obj)
    }

    private fun wasPaidLegacyRecord(obj: JSONObject): Boolean {
        val source =
            if (!obj.has("access_source") || obj.isNull("access_source")) null
            else obj.optString("access_source").trim().lowercase(Locale.ROOT)
        return source != null && source !in NON_PAID_BASE_SOURCES
    }

    private fun parseServerTimeMs(json: JSONObject): Long? {
        val explicit =
            ServerClock.parsePositiveOptionalLong(json, "server_now_ms")
                ?: parseIsoOrEpochMs(json, "server_time")
        return explicit?.takeIf {
            it in ServerClock.MIN_PLAUSIBLE_SERVER_MS..ServerClock.MAX_PLAUSIBLE_SERVER_MS
        }
    }

    private fun parseIsoOrEpochMs(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val raw: Any? = obj.opt(key)) {
            is Long -> raw.takeIf { it > 0L }
            is Int -> raw.toLong().takeIf { it > 0L }
            is String ->
                raw.trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { iso ->
                        try {
                            Instant.parse(iso).toEpochMilli()
                        } catch (_: Exception) {
                            null
                        }
                    }
            else -> null
        }
    }
}

/**
 * Encrypted local-only `MessageVault` store for Phase 0 rolling immersion quota ring buffer,
 * entitlement cache (`72h` outage grace), and behavioral trend aggregates/backoff.
 *
 * Uses strictly [ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS] and
 * [ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS], excluded from `.vipihistory` export/import and
 * atomically wiped on `AccountDeletion`, sign-out, and device replacement.
 */
internal object ImmersionQuotaStore {
    const val KIND_QUOTA = "immersion-quota"
    const val KIND_QUOTA_RING = "immersion-quota-ring"
    const val KIND_TREND = "immersion-trend"

    const val KEY_ENTITLEMENT_CACHE = "immersion-entitlement-cache-v1"
    const val KEY_PAUSE_STATE = "immersion-pause-state-v1"
    const val KEY_QUOTA_RING = "immersion-quota-ring-v1"
    const val KEY_QUOTA_STATE = "immersion-quota-state-v1"
    const val KEY_TREND_AGGREGATES = "immersion-trend-aggregates-v1"
    const val KEY_TREND_BACKOFF = "immersion-trend-backoff-v1"

    private const val PRIVATE_FALLBACK_RECORD = "immersion-quota-state-v1"

    private val liveControllers = CopyOnWriteArrayList<ImmersionQuotaController>()

    fun registerController(controller: ImmersionQuotaController) {
        liveControllers.addIfAbsent(controller)
    }

    fun unregisterController(controller: ImmersionQuotaController) {
        liveControllers.remove(controller)
    }

    fun loadPersistentState(vault: VaultStore): QuotaPersistentState = vault.readTransaction {
        val raw =
            vault.get(KIND_QUOTA, KEY_QUOTA_STATE)?.toString(Charsets.UTF_8)
                ?: return@readTransaction QuotaPersistentState()
        ImmersionQuotaCore.decodePersistentStateJson(raw).state ?: QuotaPersistentState()
    }

    fun savePersistentState(vault: VaultStore, state: QuotaPersistentState) {
        val canonicalJson = ImmersionQuotaCore.encodePersistentStateJson(state)
        val root = JSONObject(canonicalJson)
        val ringJson = root.getJSONObject("ringState")
        val ringEntriesJson =
            JSONObject()
                .put("version", state.version)
                .put("lastObservedServerMs", state.ringState.lastObservedServerMs)
                .put("entries", ringJson.getJSONArray("entries"))
                .toString()
        val pauseStateJson =
            JSONObject()
                .put("version", state.version)
                .put("pausedBacklogItemIds", ringJson.getJSONArray("pausedBacklogItemIds"))
                .put(
                    "lastTappedPausedItemId",
                    state.ringState.lastTappedPausedItemId ?: JSONObject.NULL,
                )
                .put(
                    "checkoutDismissedInPauseWave",
                    state.ringState.checkoutDismissedInPauseWave,
                )
                .toString()
        val aggregatesJson =
            JSONObject()
                .put("version", state.version)
                .put("dailyAggregates", root.getJSONArray("dailyAggregates"))
                .toString()
        val backoffJson = root.getJSONObject("trendBackoff").toString()

        vault.transaction {
            vault.put(KIND_QUOTA, KEY_QUOTA_STATE, canonicalJson.toByteArray(Charsets.UTF_8))
            vault.put(KIND_QUOTA_RING, KEY_QUOTA_RING, ringEntriesJson.toByteArray(Charsets.UTF_8))
            vault.put(KIND_QUOTA, KEY_PAUSE_STATE, pauseStateJson.toByteArray(Charsets.UTF_8))
            vault.put(
                KIND_TREND,
                KEY_TREND_AGGREGATES,
                aggregatesJson.toByteArray(Charsets.UTF_8),
            )
            vault.put(KIND_TREND, KEY_TREND_BACKOFF, backoffJson.toByteArray(Charsets.UTF_8))
        }
    }

    fun loadEntitlementCache(
        vault: VaultStore,
        defaultAccountCreatedAtMs: Long,
    ): CachedEntitlementState = vault.readTransaction {
        val raw = vault.get(KIND_QUOTA, KEY_ENTITLEMENT_CACHE)?.toString(Charsets.UTF_8)
        val loaded = raw?.let(CachedEntitlementState::fromJsonOrNull)
        when {
            loaded == null -> CachedEntitlementState(accountCreatedAtMs = defaultAccountCreatedAtMs)
            loaded.accountCreatedAtMs <= 0L ->
                loaded.copy(accountCreatedAtMs = defaultAccountCreatedAtMs)
            else -> loaded
        }
    }

    fun saveEntitlementCache(vault: VaultStore, cache: CachedEntitlementState) {
        val bytes = cache.toJson().toString().toByteArray(Charsets.UTF_8)
        vault.transaction { vault.put(KIND_QUOTA, KEY_ENTITLEMENT_CACHE, bytes) }
    }

    fun wipeAll(vault: VaultStore, trigger: QuotaErasureTrigger): QuotaErasureResult =
        vault.transaction {
            wipeAllInTransaction(vault, trigger)
        }

    fun wipeAllInTransaction(vault: VaultStore, trigger: QuotaErasureTrigger): QuotaErasureResult {
        val result = ImmersionQuotaCore.wipeOnAccountErasure(trigger)
        for (kind in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS) {
            for (key in result.wipedVaultKeys) {
                vault.remove(kind, key)
            }
            for (residual in vault.ids(kind)) {
                vault.remove(kind, residual)
            }
        }
        return result
    }

    /**
     * Atomically clears in-memory controller state and any private-record quota sidecars during
     * `AccountDeletion.eraseLocal`. Safe to call even if no controller is active or vault directory
     * is about to be deleted.
     */
    fun clearForAccountErasure(
        context: Context,
        accountId: UUID,
        trigger: QuotaErasureTrigger = QuotaErasureTrigger.ACCOUNT_DELETION,
    ): QuotaErasureResult {
        val erasure = ImmersionQuotaCore.wipeOnAccountErasure(trigger)
        for (controller in liveControllers.toList()) {
            if (controller.boundAccountId == null || controller.boundAccountId == accountId) {
                controller.wipeForErasure(trigger)
            }
        }
        runCatching { PrivateRecords(context).remove(PRIVATE_FALLBACK_RECORD) }
        return erasure
    }

    /** Wipes all active live controllers during `Authentication.signOutLocally()`. */
    fun wipeAllLiveControllers(
        context: Context? = null,
        trigger: QuotaErasureTrigger = QuotaErasureTrigger.SIGN_OUT,
    ) {
        for (controller in liveControllers.toList()) {
            runCatching { controller.wipeForErasure(trigger) }
        }
        if (context != null) {
            runCatching { PrivateRecords(context).remove(PRIVATE_FALLBACK_RECORD) }
        }
    }

    fun verifyZeroResidualQuotaRecords(vault: VaultStore): Boolean = vault.readTransaction {
        ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS.all { kind -> vault.ids(kind).isEmpty() } &&
            ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS.all { key ->
                ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS.all { kind ->
                    vault.get(kind, key) == null
                }
            }
    }

    internal fun allKindsForAudit(): Set<String> = ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS

    internal fun allKeysForAudit(): List<String> =
        ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS.sorted()

    @Suppress("unused")
    internal fun exportKeySummaryJson(vault: VaultStore): JSONObject = vault.readTransaction {
        val out = JSONObject()
        for (kind in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS.sorted()) {
            out.put(kind, JSONArray(vault.ids(kind)))
        }
        out
    }

    fun photoOcrItemId(attachmentId: String): String =
        "photo_ocr:${attachmentId.trim()}".take(ImmersionQuotaPolicy.MAX_ITEM_ID_LENGTH)

    /**
     * Privacy-preserving deterministic page ID (`1/page` quota unit, zero raw URL text stored in
     * encrypted vault ring buffer). Strips fragment `#...` and lowercases scheme/host/authority.
     */
    fun browserPageItemId(rawUrl: String): String {
        val normalized =
            try {
                val uri = URI(rawUrl.trim())
                val scheme = (uri.scheme ?: "https").lowercase(Locale.ROOT)
                val hostOrAuth =
                    (uri.host?.let { h ->
                            val port =
                                if (
                                    uri.port > 0 &&
                                        !((scheme == "https" && uri.port == 443) ||
                                            (scheme == "http" && uri.port == 80))
                                )
                                    ":${uri.port}"
                                else ""
                            "${h.lowercase(Locale.ROOT)}$port"
                        }
                            ?: uri.rawAuthority
                                ?.lowercase(Locale.ROOT)
                                ?.removeSuffix(":443")
                                ?.removeSuffix(":80"))
                        .orEmpty()
                val path = uri.rawPath.orEmpty().ifEmpty { "/" }
                val query = uri.rawQuery?.let { "?$it" }.orEmpty()
                "$scheme://$hostOrAuth$path$query"
            } catch (_: Exception) {
                normalizeFallbackUrlWithoutFragment(rawUrl)
            }
        val hex =
            MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(32)
        return "browser_page:$hex"
    }

    private fun normalizeFallbackUrlWithoutFragment(rawUrl: String): String {
        val noFrag = rawUrl.trim().substringBefore('#')
        val schemeSep = noFrag.indexOf("://")
        if (schemeSep <= 0) return noFrag
        val scheme = noFrag.substring(0, schemeSep).lowercase(Locale.ROOT)
        val rest = noFrag.substring(schemeSep + 3)
        val pathIdx = rest.indexOfFirst { it == '/' || it == '?' }
        return if (pathIdx < 0) {
            "$scheme://${rest.lowercase(Locale.ROOT)}"
        } else {
            "$scheme://${rest.substring(0, pathIdx).lowercase(Locale.ROOT)}${rest.substring(pathIdx)}"
        }
    }
}
