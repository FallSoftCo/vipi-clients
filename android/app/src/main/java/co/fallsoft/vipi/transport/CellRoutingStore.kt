package co.fallsoft.vipi.transport

import co.fallsoft.vipi.auth.CellRoutingPolicy
import co.fallsoft.vipi.crypto.PrivateRecords
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/** Outcome of querying authenticated `GET /v1/cell` for the signed-in account's home cell. */
internal sealed class CellAffinityOutcome {
    /** Valid allowlisted home cell URL was discovered and persisted (changed from previous). */
    data class Pinned(val url: String) : CellAffinityOutcome()

    /** Valid allowlisted home cell URL matched the already-pinned URL. */
    data class Unchanged(val url: String) : CellAffinityOutcome()

    /** Single-cell deployment (`404` or `home_public_url: null`) or transient network failure. */
    data object Unavailable : CellAffinityOutcome()

    /** Server returned a non-null `home_public_url` rejected by [CellRoutingPolicy]. */
    data object Rejected : CellAffinityOutcome()
}

/**
 * Durable encrypted persistence and process-wide read cache for the account's validated home cell
 * origin (`https://{ash,eu,ap}.api.mambovipi.app`).
 *
 * Security invariants:
 * - Stores ONLY a validated public origin string (never tokens or vault keys).
 * - Every read and write re-validates through [CellRoutingPolicy.resolvePinnedHomeCellUrl].
 * - Cleared unconditionally on sign-out, account switch, and full local account erasure.
 */
internal object CellRoutingStore {
    const val RECORD_NAME = CellRoutingPolicy.RECORD_NAME

    private val activePinnedUrl = AtomicReference<String?>(null)
    private val changeListeners = CopyOnWriteArrayList<(String) -> Unit>()

    fun addChangeListener(listener: (String) -> Unit): () -> Unit {
        changeListeners.add(listener)
        return { changeListeners.remove(listener) }
    }

    fun getActivePinnedUrl(
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL
    ): String? = CellRoutingPolicy.resolvePinnedHomeCellUrl(activePinnedUrl.get(), bootstrapBaseUrl)

    fun setActivePinnedUrl(
        candidate: String?,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        val validated =
            if (candidate == null) null
            else
                CellRoutingPolicy.resolvePinnedHomeCellUrl(candidate, bootstrapBaseUrl)
                    ?: return null
        val previous = activePinnedUrl.getAndSet(validated)
        if (validated != null && validated != previous) {
            changeListeners.forEach { it(validated) }
        }
        return validated
    }

    fun clearActivePin() {
        activePinnedUrl.set(null)
    }

    fun effectiveApiBaseUrl(
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL
    ): String =
        CellRoutingPolicy.effectiveApiBaseUrl(
            bootstrapBaseUrl = bootstrapBaseUrl,
            pinnedHomeCellUrl = activePinnedUrl.get(),
        )

    fun effectiveApiHttpUrl(
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL
    ): HttpUrl = effectiveApiBaseUrl(bootstrapBaseUrl).toHttpUrl()

    fun load(
        records: PrivateRecords,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        val stored = runCatching { records.read(RECORD_NAME) }.getOrNull() ?: return null
        return parseHomePublicUrlFromCellObject(stored, bootstrapBaseUrl)
    }

    fun hydrateFromRecords(
        records: PrivateRecords,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        val loaded = load(records, bootstrapBaseUrl)
        activePinnedUrl.set(loaded)
        return loaded
    }

    fun save(
        records: PrivateRecords,
        candidate: String?,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
        updateActive: Boolean = true,
    ): String? {
        val validated =
            CellRoutingPolicy.resolvePinnedHomeCellUrl(candidate, bootstrapBaseUrl) ?: return null
        records.write(
            RECORD_NAME,
            JSONObject().put(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL, validated),
        )
        if (updateActive) {
            val previous = activePinnedUrl.getAndSet(validated)
            if (validated != previous) {
                changeListeners.forEach { it(validated) }
            }
        }
        return validated
    }

    fun clear(records: PrivateRecords, clearActive: Boolean = true) {
        if (clearActive) {
            activePinnedUrl.set(null)
        }
        records.remove(RECORD_NAME)
    }

    fun parseHomePublicUrlFromCellJson(
        rawJson: String,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        val parsed = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return parseHomePublicUrlFromCellObject(parsed, bootstrapBaseUrl)
    }

    fun parseHomePublicUrlFromCellObject(
        json: JSONObject,
        bootstrapBaseUrl: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    ): String? {
        if (!json.has(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL)) return null
        if (json.isNull(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL)) return null
        val raw = json.opt(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL) as? String ?: return null
        return CellRoutingPolicy.resolvePinnedHomeCellUrl(raw, bootstrapBaseUrl)
    }

    /**
     * Best-effort authenticated `GET /v1/cell` discovery and persistence. Gracefully tolerates
     * `404` and `home_public_url: null` on single-cell deployments with zero surfaced error.
     */
    suspend fun refreshFromService(
        serviceClient: ServiceClient,
        records: PrivateRecords,
        device: DeviceCredential? = null,
        updateActive: Boolean = true,
        shouldCommit: () -> Boolean = { true },
    ): CellAffinityOutcome {
        if (!serviceClient.useDynamicHomeCell) {
            return CellAffinityOutcome.Unavailable
        }
        val bootstrap = serviceClient.bootstrapEndpointUrl
        val startRevision = serviceClient.authentication.signInRevision
        val startUser = serviceClient.authentication.userID
        val json =
            try {
                serviceClient.request("GET", CellRoutingPolicy.PATH_CELL, device = device)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return CellAffinityOutcome.Unavailable
            }
        currentCoroutineContext().ensureActive()
        if (
            !json.has(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL) ||
                json.isNull(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL)
        ) {
            return CellAffinityOutcome.Unavailable
        }
        val rawCandidate =
            json.opt(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL) as? String
                ?: return CellAffinityOutcome.Rejected
        val validated =
            CellRoutingPolicy.resolvePinnedHomeCellUrl(rawCandidate, bootstrap)
                ?: return CellAffinityOutcome.Rejected
        var existingMatches = false
        var notifyChange = false
        val committed =
            serviceClient.authentication.runIfSessionUnchanged(startRevision, startUser) {
                if (!shouldCommit()) return@runIfSessionUnchanged
                existingMatches = load(records, bootstrap) == validated
                if (!existingMatches) {
                    records.write(
                        RECORD_NAME,
                        JSONObject().put(CellRoutingPolicy.JSON_FIELD_HOME_PUBLIC_URL, validated),
                    )
                }
                if (updateActive) {
                    val previous = activePinnedUrl.getAndSet(validated)
                    notifyChange = validated != previous
                }
            }
        if (!committed || !shouldCommit()) {
            return CellAffinityOutcome.Unavailable
        }
        if (notifyChange) {
            changeListeners.forEach { it(validated) }
        }
        return if (existingMatches) {
            CellAffinityOutcome.Unchanged(validated)
        } else {
            CellAffinityOutcome.Pinned(validated)
        }
    }
}
