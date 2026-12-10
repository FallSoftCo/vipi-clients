package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/**
 * Durable encrypted ledger for user-initiated safety reports (`POST /v1/reports`).
 *
 * Authoritative original plaintext is always read back from the encrypted vault inside an atomic
 * transaction—never from translated UI renderings—and retries reuse the exact same `report_id` so
 * uncertain network responses never create duplicate server reports.
 */
internal object HumanReportStore {
    const val RECORD_KIND = "human-report"
    const val CONSENT_VERSION = "report-v1"
    const val MAX_TEXT_BYTES = 32768
    val VALID_REASONS = setOf("spam", "harassment", "harmful", "other")

    data class SavedReport(val key: String, val state: String, val request: JSONObject) {
        val isReported: Boolean
            get() = state == "reported"

        val reportId: String
            get() = request.getString("report_id")

        val reason: String
            get() = request.getString("reason")
    }

    fun groupReportKey(message: GroupMessage): String = "group:${message.group}:${message.id}"

    fun personReportKey(peer: UUID, reason: String): String = "person:$peer:$reason"

    fun savedDirectReason(vault: VaultStore, item: ChatItem): String? = vault.transaction {
        vault.get(RECORD_KIND, item.id.toString())?.let {
            JSONObject(it.toString(Charsets.UTF_8)).getJSONObject("request").getString("reason")
        }
    }

    fun savedGroupReason(vault: VaultStore, message: GroupMessage): String? = vault.transaction {
        vault.get(RECORD_KIND, groupReportKey(message))?.let {
            JSONObject(it.toString(Charsets.UTF_8)).getJSONObject("request").getString("reason")
        }
    }

    fun prepareDirectMessage(vault: VaultStore, item: ChatItem, reason: String): SavedReport {
        require(!item.outgoing && item.state != "imported" && reason in VALID_REASONS)
        return vault.transaction {
            require(item.peer != vault.account)
            val original =
                StoredChat.parse(requireNotNull(vault.get("incoming", item.id.toString())))
            require(
                original.envelope.id == item.id &&
                    original.envelope.sender == item.peer &&
                    original.envelope.recipient == vault.account &&
                    original.text == item.text &&
                    original.text.isNotBlank() &&
                    original.text.toByteArray(Charsets.UTF_8).size <= MAX_TEXT_BYTES
            )
            upsertInTransaction(
                vault = vault,
                key = item.id.toString(),
                peer = item.peer,
                messageId = item.id,
                selectedText = original.text,
                reason = reason,
            )
        }
    }

    fun prepareGroupMessage(
        vault: VaultStore,
        peer: UUID,
        message: GroupMessage,
        reason: String,
    ): SavedReport {
        require(
            peer != vault.account &&
                message.sender == peer &&
                message.delivery == GroupDelivery.RECEIVED &&
                message.features.reaction == null &&
                reason in VALID_REASONS
        )
        return vault.transaction {
            val storageKey = "${message.group}/${message.id}"
            val raw = requireNotNull(vault.get("group-message", storageKey))
            val original = GroupMessage.parse(JSONObject(raw.toString(Charsets.UTF_8)))
            require(
                original.id == message.id &&
                    original.group == message.group &&
                    original.sender == peer &&
                    original.delivery == GroupDelivery.RECEIVED &&
                    original.features.reaction == null &&
                    original.text == message.text &&
                    original.text.isNotBlank() &&
                    original.text.toByteArray(Charsets.UTF_8).size <= MAX_TEXT_BYTES
            )
            upsertInTransaction(
                vault = vault,
                key = groupReportKey(message),
                peer = peer,
                messageId = message.id,
                selectedText = original.text,
                reason = reason,
            )
        }
    }

    fun preparePerson(vault: VaultStore, peer: UUID, reason: String): SavedReport {
        require(peer != vault.account && reason in VALID_REASONS)
        return vault.transaction {
            upsertInTransaction(
                vault = vault,
                key = personReportKey(peer, reason),
                peer = peer,
                messageId = null,
                selectedText = null,
                reason = reason,
            )
        }
    }

    fun complete(vault: VaultStore, report: SavedReport) {
        vault.transaction {
            val raw = requireNotNull(vault.get(RECORD_KIND, report.key))
            val existing = JSONObject(raw.toString(Charsets.UTF_8))
            val savedReq = existing.getJSONObject("request")
            check(
                savedReq.getString("report_id") == report.reportId &&
                    savedReq.getString("reported_user_id") ==
                        report.request.getString("reported_user_id") &&
                    savedReq.getString("reason") == report.reason
            )
            existing.put("state", "reported")
            vault.put(RECORD_KIND, report.key, existing.toString().toByteArray(Charsets.UTF_8))
        }
    }

    private fun upsertInTransaction(
        vault: VaultStore,
        key: String,
        peer: UUID,
        messageId: UUID?,
        selectedText: String?,
        reason: String,
    ): SavedReport {
        val saved =
            vault.get(RECORD_KIND, key)?.let { JSONObject(it.toString(Charsets.UTF_8)) }
                ?: JSONObject()
                    .put("state", "pending")
                    .put(
                        "request",
                        JSONObject()
                            .put("report_id", UUID.randomUUID().toString())
                            .put("reported_user_id", peer.toString())
                            .put("message_id", messageId?.toString() ?: JSONObject.NULL)
                            .put("reason", reason)
                            .put("selected_text", selectedText ?: JSONObject.NULL)
                            .put("consent_version", CONSENT_VERSION),
                    )
                    .also {
                        vault.put(RECORD_KIND, key, it.toString().toByteArray(Charsets.UTF_8))
                    }
        val request = saved.getJSONObject("request")
        require(request.getString("reason") == reason)
        return SavedReport(key = key, state = saved.getString("state"), request = request)
    }

    fun sortBlockedPeers(blockedPeers: Set<UUID>, nameFor: (UUID) -> String): List<UUID> =
        blockedPeers.sortedWith(
            compareBy<UUID> { nameFor(it).lowercase(Locale.ROOT) }.thenBy { it.toString() }
        )
}
