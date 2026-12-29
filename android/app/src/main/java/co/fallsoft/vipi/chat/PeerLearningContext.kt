package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationLanguageStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.knownVipiLanguageCode
import java.util.UUID
import org.json.JSONObject

internal data class LearningContextPayload(
    val version: Int = VERSION,
    val revision: Long,
    val practice: String?,
    val known: String?,
    val mode: ImmersionMode?,
    val allowGentleRecasts: Boolean = false,
) {
    val isCleared: Boolean
        get() = practice == null

    val fingerprint: String
        get() =
            if (practice == null) "off"
            else {
                val base = "on|$practice|${known.orEmpty()}|${modeWire(mode).orEmpty()}"
                if (allowGentleRecasts) "$base|recast=1" else base
            }

    fun toJson(): JSONObject =
        JSONObject()
            .put("version", version)
            .put("revision", revision)
            .put("practice", practice ?: JSONObject.NULL)
            .put("known", known ?: JSONObject.NULL)
            .put("mode", modeWire(mode) ?: JSONObject.NULL)
            .apply {
                if (practice != null && allowGentleRecasts) {
                    put("allow_gentle_recasts", true)
                }
            }

    companion object {
        const val VERSION = 1

        fun modeWire(mode: ImmersionMode?): String? =
            when (mode) {
                ImmersionMode.NEW_WORD -> "shallow"
                ImmersionMode.FULL_MESSAGES -> "deep"
                null -> null
            }

        fun parseMode(raw: Any?): ImmersionMode? =
            when (raw) {
                "shallow" -> ImmersionMode.NEW_WORD
                "deep" -> ImmersionMode.FULL_MESSAGES
                else -> null
            }

        fun parse(raw: Any?): LearningContextPayload? = runCatching {
            val obj = raw as? JSONObject ?: return@runCatching null
            val versionVal = obj.opt("version")
            if (
                (versionVal !is Int && versionVal !is Long) ||
                    (versionVal as Number).toLong() != VERSION.toLong()
            ) {
                return@runCatching null
            }
            val revVal = obj.opt("revision")
            if (revVal !is Int && revVal !is Long) return@runCatching null
            val revision = (revVal as Number).toLong()
            if (revision <= 0L) return@runCatching null

            if (!obj.has("practice") || obj.isNull("practice")) {
                return@runCatching LearningContextPayload(
                    version = VERSION,
                    revision = revision,
                    practice = null,
                    known = null,
                    mode = null,
                )
            }
            val rawPractice = obj.opt("practice") as? String ?: return@runCatching null
            val practice = knownVipiLanguageCode(rawPractice) ?: return@runCatching null
            val known =
                if (!obj.has("known") || obj.isNull("known")) null
                else
                    (obj.opt("known") as? String)?.let(::knownVipiLanguageCode)?.takeIf {
                        it != practice
                    }
            val mode =
                if (!obj.has("mode") || obj.isNull("mode")) null else parseMode(obj.opt("mode"))
            val allowGentleRecasts =
                if (obj.has("allow_gentle_recasts") && !obj.isNull("allow_gentle_recasts")) {
                    obj.opt("allow_gentle_recasts") as? Boolean == true
                } else {
                    false
                }
            LearningContextPayload(
                version = VERSION,
                revision = revision,
                practice = practice,
                known = known,
                mode = mode,
                allowGentleRecasts = allowGentleRecasts,
            )
        }
            .getOrNull()
    }
}

internal object PeerLearningContextStore {
    const val KIND_LOCAL = "local"
    const val ID_GLOBAL = "learning-context-global"
    const val KIND_CHAT = "learning-context-chat"
    const val KIND_PEER = "peer-learning-context"
    const val KIND_SENT = "sent-learning-context"
    private const val MAX_WIRED_PAYLOAD_BYTES = 62_000

    private data class GlobalConfig(
        val sharingEnabled: Boolean,
        val known: String?,
        val target: String?,
        val mode: ImmersionMode?,
        val revision: Long,
    )

    private data class ChatConfig(
        val sharingEnabled: Boolean,
        val revision: Long,
        val allowGentleRecasts: Boolean = false,
    )

    private data class SentRecord(val fingerprint: String, val revision: Long)

    fun peerKey(ref: ConversationRef, peer: UUID): String =
        when (ref) {
            is ConversationRef.Direct -> "direct:$peer"
            is ConversationRef.Group -> "group:${ref.groupID}:$peer"
        }

    fun deliveredKey(ref: ConversationRef, peer: UUID, device: String): String =
        "delivered:${ref.storageKey}:$peer:$device"

    fun outgoingKey(messageId: UUID): String = "outgoing:$messageId"

    fun isGlobalSharingEnabled(vault: VaultStore): Boolean = vault.transaction {
        readGlobalInTransaction(vault)?.sharingEnabled ?: true
    }

    fun setGlobalSharingEnabled(
        vault: VaultStore,
        enabled: Boolean,
        now: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val current = readGlobalInTransaction(vault)
        val nextRev = nextRevisionInTransaction(vault, now)
        writeGlobalInTransaction(
            vault,
            GlobalConfig(
                sharingEnabled = enabled,
                known = current?.known,
                target = current?.target,
                mode = current?.mode,
                revision = nextRev,
            ),
        )
    }

    fun isChatSharingEnabled(vault: VaultStore, ref: ConversationRef): Boolean = vault.transaction {
        readChatInTransaction(vault, ref)?.sharingEnabled ?: true
    }

    fun setChatSharingEnabled(
        vault: VaultStore,
        ref: ConversationRef,
        enabled: Boolean,
        now: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val current = readChatInTransaction(vault, ref)
        val nextRev = nextRevisionInTransaction(vault, now)
        writeChatInTransaction(
            vault,
            ref,
            ChatConfig(
                sharingEnabled = enabled,
                revision = nextRev,
                allowGentleRecasts = current?.allowGentleRecasts ?: false,
            ),
        )
    }

    /** Per-conversation opt-in for E2EE gentle phrasing tips (strictly default OFF). */
    fun isGentleRecastsAllowedInTransaction(vault: VaultStore, ref: ConversationRef): Boolean =
        readChatInTransaction(vault, ref)?.allowGentleRecasts ?: false

    fun isGentleRecastsAllowed(vault: VaultStore, ref: ConversationRef): Boolean =
        vault.transaction {
            isGentleRecastsAllowedInTransaction(vault, ref)
        }

    fun setGentleRecastsAllowed(
        vault: VaultStore,
        ref: ConversationRef,
        enabled: Boolean,
        now: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val current = readChatInTransaction(vault, ref)
        val nextRev = nextRevisionInTransaction(vault, now)
        writeChatInTransaction(
            vault,
            ref,
            ChatConfig(
                sharingEnabled = current?.sharingEnabled ?: true,
                revision = nextRev,
                allowGentleRecasts = enabled,
            ),
        )
    }

    fun syncGlobalConfig(
        vault: VaultStore,
        known: String,
        defaultTarget: String,
        mode: ImmersionMode,
        now: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val current = readGlobalInTransaction(vault)
        if (
            current != null &&
                current.known == known &&
                current.target == defaultTarget &&
                current.mode == mode
        ) {
            return@transaction
        }
        val nextRev = nextRevisionInTransaction(vault, now)
        writeGlobalInTransaction(
            vault,
            GlobalConfig(
                sharingEnabled = current?.sharingEnabled ?: true,
                known = known,
                target = defaultTarget,
                mode = mode,
                revision = nextRev,
            ),
        )
    }

    fun bumpConversationOverrideRevision(
        vault: VaultStore,
        ref: ConversationRef,
        now: Long = System.currentTimeMillis(),
    ) = vault.transaction {
        val current = readChatInTransaction(vault, ref)
        val nextRev = nextRevisionInTransaction(vault, now)
        writeChatInTransaction(
            vault,
            ref,
            ChatConfig(
                sharingEnabled = current?.sharingEnabled ?: true,
                revision = nextRev,
                allowGentleRecasts = current?.allowGentleRecasts ?: false,
            ),
        )
    }

    private fun nextRevisionInTransaction(vault: VaultStore, now: Long): Long {
        var maxRev = readGlobalInTransaction(vault)?.revision ?: 0L
        for (id in vault.ids(KIND_CHAT)) {
            val rev =
                vault.get(KIND_CHAT, id)?.let {
                    runCatching { JSONObject(it.toString(Charsets.UTF_8)).optLong("revision", 0L) }
                        .getOrDefault(0L)
                } ?: 0L
            if (rev > maxRev) maxRev = rev
        }
        return maxOf(maxRev + 1L, now)
    }

    fun effectiveLocalPayload(vault: VaultStore, ref: ConversationRef): LearningContextPayload? =
        vault.transaction {
            effectiveLocalPayloadInTransaction(vault, ref)
        }

    fun effectiveLocalPayloadInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
    ): LearningContextPayload? {
        val global = readGlobalInTransaction(vault)
        val chat = readChatInTransaction(vault, ref)
        if (global == null && chat == null) return null
        val sharingEnabled = (global?.sharingEnabled ?: true) && (chat?.sharingEnabled ?: true)
        val revision = maxOf(global?.revision ?: 0L, chat?.revision ?: 0L, 1L)
        if (!sharingEnabled) {
            return LearningContextPayload(
                version = LearningContextPayload.VERSION,
                revision = revision,
                practice = null,
                known = null,
                mode = null,
            )
        }
        val known = global?.known ?: return null
        val defaultTarget = global.target ?: return null
        val mode = global.mode ?: return null
        val overrideTarget = ConversationLanguageStore(vault).getInTransaction(ref)
        val practice = overrideTarget?.takeIf { it != known } ?: defaultTarget
        return LearningContextPayload(
            version = LearningContextPayload.VERSION,
            revision = revision,
            practice = practice,
            known = known,
            mode = mode,
            allowGentleRecasts = chat?.allowGentleRecasts ?: false,
        )
    }

    fun attachIfNeededInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        ref: ConversationRef,
        peer: UUID,
        peerDevice: String?,
        messageId: UUID,
        maxPayloadBytes: Int = MAX_WIRED_PAYLOAD_BYTES,
    ) {
        if (ref is ConversationRef.Direct && ref.peer != peer) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return
        if (ref is ConversationRef.Direct && !MessageRequests.isTrustedInTransaction(vault, peer)) {
            return
        }
        val device = peerDevice?.takeIf { it.isNotBlank() } ?: return
        val current = effectiveLocalPayloadInTransaction(vault, ref) ?: return
        val contact = "${ref.storageKey}:$peer:$device"
        val delivered = readSentInTransaction(vault, deliveredKey(ref, peer, device))
        if (
            delivered != null &&
                delivered.fingerprint == current.fingerprint &&
                !hasConflictingInflightInTransaction(vault, contact, current.fingerprint)
        ) {
            return
        }
        payload.put("learning_context", current.toJson())
        if (payload.toString().toByteArray(Charsets.UTF_8).size > maxPayloadBytes) {
            payload.remove("learning_context")
            return
        }
        vault.put(
            KIND_SENT,
            outgoingKey(messageId),
            JSONObject()
                .put("ref", ref.storageKey)
                .put("peer", peer.toString())
                .put("device", device)
                .put("contact", contact)
                .put("fingerprint", current.fingerprint)
                .put("revision", current.revision)
                .toString()
                .toByteArray(Charsets.UTF_8),
        )
    }

    fun recordOutgoingStatusInTransaction(
        vault: VaultStore,
        messageId: UUID,
        status: String,
        acceptOnAccepted: Boolean = false,
    ) {
        if (!acceptOnAccepted && status == "accepted") return
        val outKey = outgoingKey(messageId)
        val raw = vault.get(KIND_SENT, outKey) ?: return
        val confirmed =
            status == "read" || status == "delivered" || (acceptOnAccepted && status == "accepted")
        if (confirmed) {
            runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }
                .getOrNull()
                ?.let { data ->
                    val contact = data.optString("contact")
                    val fingerprint = data.optString("fingerprint")
                    val revision = data.optLong("revision", 0L)
                    if (contact.isNotEmpty() && fingerprint.isNotEmpty() && revision > 0L) {
                        val dKey = "delivered:$contact"
                        val existing = readSentInTransaction(vault, dKey)
                        if (existing == null || revision >= existing.revision) {
                            vault.put(
                                KIND_SENT,
                                dKey,
                                JSONObject()
                                    .put("fingerprint", fingerprint)
                                    .put("revision", revision)
                                    .toString()
                                    .toByteArray(Charsets.UTF_8),
                            )
                        }
                    }
                }
        }
        vault.remove(KIND_SENT, outKey)
    }

    fun receivePeerInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        peer: UUID,
        raw: Any?,
    ) {
        if (ref is ConversationRef.Direct && ref.peer != peer) return
        if (vault.get("blocked", peer.toString()) != null) return
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return
        val incoming = LearningContextPayload.parse(raw) ?: return
        val key = peerKey(ref, peer)
        val existing = storedPeerRecordInTransaction(vault, ref, peer)
        if (existing != null && incoming.revision <= existing.revision) return
        vault.put(KIND_PEER, key, incoming.toJson().toString().toByteArray(Charsets.UTF_8))
    }

    fun peerContext(vault: VaultStore, ref: ConversationRef, peer: UUID): LearningContextPayload? =
        vault.transaction {
            peerContextInTransaction(vault, ref, peer)
        }

    fun peerContextInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        peer: UUID,
    ): LearningContextPayload? {
        if (ref is ConversationRef.Direct && ref.peer != peer) return null
        if (vault.get("blocked", peer.toString()) != null) return null
        if (vault.get("peer-recovery-needed", peer.toString()) != null) return null
        if (ref is ConversationRef.Direct && !MessageRequests.isTrustedInTransaction(vault, peer)) {
            return null
        }
        return storedPeerRecordInTransaction(vault, ref, peer)?.takeIf { it.practice != null }
    }

    fun storedPeerRecordInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        peer: UUID,
    ): LearningContextPayload? {
        if (ref is ConversationRef.Direct && ref.peer != peer) return null
        val bytes = vault.get(KIND_PEER, peerKey(ref, peer)) ?: return null
        val json =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        return LearningContextPayload.parse(json)
    }

    fun wipeDirectInTransaction(vault: VaultStore, peer: UUID) {
        wipeDirectBatchInTransaction(vault, setOf(peer))
    }

    fun wipeDirectBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val directRefs = peers.mapTo(HashSet()) { ConversationRef.Direct(it).storageKey }
        val deliveredPrefixes = directRefs.map { "delivered:$it:" }
        for (ref in directRefs) {
            vault.remove(KIND_PEER, ref)
            vault.remove(KIND_CHAT, ref)
        }
        for (id in vault.ids(KIND_SENT)) {
            if (deliveredPrefixes.any { id.startsWith(it) }) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val ref =
                    vault
                        .get(KIND_SENT, id)
                        ?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                        ?.optString("ref")
                if (ref != null && ref in directRefs) vault.remove(KIND_SENT, id)
            }
        }
    }

    fun wipeGroupInTransaction(vault: VaultStore, groupId: UUID) {
        val groupRef = ConversationRef.Group(groupId).storageKey
        vault.remove(KIND_CHAT, groupRef)
        val peerPrefix = "$groupRef:"
        for (id in vault.ids(KIND_PEER)) {
            if (id.startsWith(peerPrefix)) vault.remove(KIND_PEER, id)
        }
        val deliveredPrefix = "delivered:$groupRef:"
        for (id in vault.ids(KIND_SENT)) {
            if (id.startsWith(deliveredPrefix)) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val ref =
                    vault
                        .get(KIND_SENT, id)
                        ?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                        ?.optString("ref")
                if (ref == groupRef) vault.remove(KIND_SENT, id)
            }
        }
    }

    fun wipePeerEverywhereInTransaction(vault: VaultStore, peer: UUID) {
        wipePeersEverywhereBatchInTransaction(vault, setOf(peer))
    }

    fun wipePeersEverywhereBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val peerStrs = peers.mapTo(HashSet()) { it.toString() }
        val directRefs = peers.mapTo(HashSet()) { ConversationRef.Direct(it).storageKey }
        val deliveredDirectPrefixes = directRefs.map { "delivered:$it:" }
        for (ref in directRefs) {
            vault.remove(KIND_PEER, ref)
            vault.remove(KIND_CHAT, ref)
        }
        for (id in vault.ids(KIND_PEER)) {
            val sep = id.lastIndexOf(':')
            if (sep >= 0 && id.substring(sep + 1) in peerStrs) vault.remove(KIND_PEER, id)
        }
        for (id in vault.ids(KIND_SENT)) {
            val matchesDirect = deliveredDirectPrefixes.any { id.startsWith(it) }
            val matchesGroup = id.startsWith("delivered:group:") && peerStrs.any { ":$it:" in id }
            if (matchesDirect || matchesGroup) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val recordedPeer =
                    vault
                        .get(KIND_SENT, id)
                        ?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                        ?.optString("peer")
                if (recordedPeer != null && recordedPeer in peerStrs) vault.remove(KIND_SENT, id)
            }
        }
    }

    private fun readGlobalInTransaction(vault: VaultStore): GlobalConfig? {
        val bytes = vault.get(KIND_LOCAL, ID_GLOBAL) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        if (obj.optInt("version") != 1) return null
        val sharing = obj.optBoolean("sharing_enabled", true)
        val known = obj.opt("known")?.let { it as? String }?.let(::knownVipiLanguageCode)
        val target = obj.opt("target")?.let { it as? String }?.let(::knownVipiLanguageCode)
        val mode = obj.opt("mode")?.let { LearningContextPayload.parseMode(it) }
        val revision = obj.optLong("revision", 0L)
        return GlobalConfig(sharing, known, target, mode, revision)
    }

    private fun writeGlobalInTransaction(vault: VaultStore, config: GlobalConfig) {
        val json =
            JSONObject()
                .put("version", 1)
                .put("sharing_enabled", config.sharingEnabled)
                .put("known", config.known ?: JSONObject.NULL)
                .put("target", config.target ?: JSONObject.NULL)
                .put("mode", LearningContextPayload.modeWire(config.mode) ?: JSONObject.NULL)
                .put("revision", config.revision)
        vault.put(KIND_LOCAL, ID_GLOBAL, json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun readChatInTransaction(vault: VaultStore, ref: ConversationRef): ChatConfig? {
        val bytes = vault.get(KIND_CHAT, ref.storageKey) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        if (obj.optInt("version") != 1) return null
        return ChatConfig(
            sharingEnabled = obj.optBoolean("sharing_enabled", true),
            revision = obj.optLong("revision", 0L),
            allowGentleRecasts = obj.optBoolean("allow_gentle_recasts", false),
        )
    }

    private fun writeChatInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        config: ChatConfig,
    ) {
        val json =
            JSONObject()
                .put("version", 1)
                .put("sharing_enabled", config.sharingEnabled)
                .put("revision", config.revision)
                .apply {
                    if (config.allowGentleRecasts) {
                        put("allow_gentle_recasts", true)
                    }
                }
        vault.put(KIND_CHAT, ref.storageKey, json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun readSentInTransaction(vault: VaultStore, key: String): SentRecord? {
        val bytes = vault.get(KIND_SENT, key) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val fp = obj.optString("fingerprint").takeIf { it.isNotEmpty() } ?: return null
        val rev = obj.optLong("revision", 0L).takeIf { it > 0L } ?: return null
        return SentRecord(fp, rev)
    }

    private fun hasConflictingInflightInTransaction(
        vault: VaultStore,
        contact: String,
        currentFingerprint: String,
    ): Boolean {
        for (id in vault.ids(KIND_SENT)) {
            if (!id.startsWith("outgoing:")) continue
            val obj =
                vault.get(KIND_SENT, id)?.let {
                    runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                } ?: continue
            if (
                obj.optString("contact") == contact &&
                    obj.optString("fingerprint") != currentFingerprint
            ) {
                return true
            }
        }
        return false
    }
}
