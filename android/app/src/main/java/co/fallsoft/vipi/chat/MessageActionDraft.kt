package co.fallsoft.vipi.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Per-account composer metadata. Preview eligibility always follows the current text. */
internal class MessageActionDraft(
    private val vault: VaultStore?,
    private val conversation: ConversationRef,
    loadImmediately: Boolean = true,
) {
    private var loadedFromVault = false
    var features by mutableStateOf(ChatFeatures.EMPTY)
        private set

    var suppressed by mutableStateOf("")
        private set

    init {
        if (loadImmediately) {
            applyRestored(readFromVault())
        }
    }

    private fun readFromVault(): JSONObject? = vault?.transaction {
        vault.get("action-compose", conversation.storageKey)?.let(GroupsStore::json)
    }

    private fun applyRestored(restored: JSONObject?) {
        if (loadedFromVault) return
        loadedFromVault = true
        if (restored != null) {
            features = ChatFeatures.parse(restored, restored.optString("url"))
            suppressed = restored.optString("suppressed")
        }
    }

    suspend fun loadAsync(ioDispatcher: CoroutineDispatcher = Dispatchers.IO) {
        if (loadedFromVault || vault == null) return
        val restored = withContext(ioDispatcher) { readFromVault() }
        withContext(Dispatchers.Main.immediate) { applyRestored(restored) }
    }

    fun forSend(text: String) =
        features.copy(preview = features.preview?.takeIf { it.url in ChatFeatures.links(text) })

    fun quote(q: MessageQuote?) {
        features = features.copy(reply = q)
        persist()
    }

    fun preview(value: LinkSnapshot?, suppress: String = "") {
        features = features.copy(preview = value)
        suppressed = suppress
        persist()
    }

    fun clear() {
        features = ChatFeatures.EMPTY
        suppressed = ""
        persist()
    }

    private fun persist() {
        val store = vault ?: return
        store.transaction {
            if (features == ChatFeatures.EMPTY && suppressed.isEmpty())
                store.remove("action-compose", conversation.storageKey)
            else {
                val data =
                    JSONObject()
                        .put("url", features.preview?.url ?: "")
                        .put("suppressed", suppressed)
                features.write(data)
                store.put("action-compose", conversation.storageKey, GroupsStore.bytes(data))
            }
        }
    }

    companion object {
        internal fun removeIfMatchingInTransaction(
            vault: VaultStore,
            conversation: ConversationRef,
            sentFeatures: ChatFeatures,
        ) {
            val raw = vault.get("action-compose", conversation.storageKey) ?: return
            val restored = GroupsStore.json(raw)
            val stored = ChatFeatures.parse(restored, restored.optString("url"))
            if (stored.reply == sentFeatures.reply && stored.preview == sentFeatures.preview) {
                vault.remove("action-compose", conversation.storageKey)
            }
        }
    }
}

internal fun VaultStore.autoLinks(): Boolean = transaction {
    get("local", "auto-link-preview")?.firstOrNull() == 1.toByte()
}
