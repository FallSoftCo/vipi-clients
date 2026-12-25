package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.ServerQuietWindow
import co.fallsoft.vipi.etiquette.TimezoneTravelResult
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.transport.ServiceFailure
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * LocalRoutineStore — encrypted MessageVault persistence and trust-gated E2EE piggyback
 * coordinator for unified LocalRoutine (`routine-local`), `routine_hint`, per-contact etiquette
 * overrides (`etiquette-contact-policy`), and opt-in 60-min UTC server quiet window sync.
 *
 * Security/privacy invariants:
 * - `routine_hint` defaults ON for trusted friends, rounds all windows to 30-min multiples, strips
 *   all custom labels/IDs/zones, and is hard OFF for Message Requests, blocked peers, guests, and
 *   peers with unreviewed identity changes.
 * - `serverQuietWindowEnabled` defaults OFF (explicit opt-in only, 60-min UTC coarse blocks).
 * - `peer-routine-hint` and `sent-routine-hint` are stripped from `.vipihistory` backups.
 */
internal data class LocalRoutineConfig(
    val schedule: LocalRoutineSchedule,
    val revision: Long,
    val globalUrgentKnockEnabled: Boolean = false,
    val deviceEtiquette: GroupEtiquettePreference = GroupEtiquettePreference.DEFAULT,
)

internal data class ContactEtiquettePolicyRecord(
    val override: ContactEtiquetteOverride = ContactEtiquetteOverride.DEFAULT,
    val vipUrgentOnly: Boolean = false,
    val lastUrgentKnockAtMs: Long? = null,
)

internal object LocalRoutineStore {
    const val KIND_LOCAL = "local"
    const val ID_SCHEDULE = "routine-local"
    const val ID_SELF_GUEST = "is-guest-account"
    const val KIND_PEER = "peer-routine-hint"
    const val KIND_SENT = "sent-routine-hint"
    const val KIND_CONTACT_POLICY = "etiquette-contact-policy"
    private const val MAX_WIRED_PAYLOAD_BYTES = 58 * 1024
    internal const val TOMBSTONE_RETENTION_MS = MessageJournal.TTL
    private const val DEFAULT_DOWNTIME_START_MIN = 23 * 60
    private const val DEFAULT_DOWNTIME_END_MIN = 7 * 60

    private data class StoredPeerRecord(val hint: PeerRoutineHint, val receivedAtMs: Long)

    private data class SentRecord(val fingerprint: String, val revision: Long)

    fun peerKey(peer: UUID): String = "direct:$peer"

    fun deliveredKey(peer: UUID, device: String): String = "delivered:direct:$peer:$device"

    fun outgoingKey(messageId: UUID): String = "outgoing:$messageId"

    fun defaultDowntimeBlock(): LocalRoutineBlock =
        LocalRoutineBlock(
            id = "default-downtime",
            kind = RoutineWindowKind.DOWNTIME,
            zone = VipiTownZone.SLEEPING,
            vibe = VipiTownVibe.QUIET,
            days = WeekdayMask.ALL_DAYS,
            startMin = DEFAULT_DOWNTIME_START_MIN,
            endMin = DEFAULT_DOWNTIME_END_MIN,
        )

    fun defaultSchedule(currentZoneId: String = ZoneId.systemDefault().id): LocalRoutineSchedule {
        val cleanTz = PeerTimezoneHint.normalizeZoneId(currentZoneId) ?: "UTC"
        return LocalRoutineSchedule(
            tz = cleanTz,
            blocks = emptyList(),
            shareRoutineHint = true,
            serverQuietWindowEnabled = false,
            exception = null,
        )
    }

    fun readConfig(
        vault: VaultStore,
        currentZoneId: String = ZoneId.systemDefault().id,
    ): LocalRoutineConfig = vault.transaction { readConfigInTransaction(vault, currentZoneId) }

    fun readConfigInTransaction(
        vault: VaultStore,
        currentZoneId: String = ZoneId.systemDefault().id,
    ): LocalRoutineConfig {
        val raw = vault.get(KIND_LOCAL, ID_SCHEDULE)
        if (raw == null) {
            return LocalRoutineConfig(
                schedule = defaultSchedule(currentZoneId),
                revision = 0L,
                globalUrgentKnockEnabled = false,
            )
        }
        return parseConfigJson(raw)
            ?: LocalRoutineConfig(
                schedule = defaultSchedule(currentZoneId),
                revision = 0L,
                globalUrgentKnockEnabled = false,
            )
    }

    fun saveSchedule(
        vault: VaultStore,
        schedule: LocalRoutineSchedule,
        globalUrgentKnockEnabled: Boolean? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): LocalRoutineConfig = vault.transaction {
        saveScheduleInTransaction(vault, schedule, globalUrgentKnockEnabled, nowMs)
    }

    fun saveScheduleInTransaction(
        vault: VaultStore,
        schedule: LocalRoutineSchedule,
        globalUrgentKnockEnabled: Boolean? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): LocalRoutineConfig {
        val existing = readConfigInTransaction(vault, schedule.tz)
        val cleanTz = PeerTimezoneHint.normalizeZoneId(schedule.tz) ?: existing.schedule.tz
        val nextRev = maxOf(existing.revision + 1L, nowMs.coerceAtLeast(1L))
        val updated =
            LocalRoutineConfig(
                schedule = schedule.copy(tz = cleanTz),
                revision = nextRev,
                globalUrgentKnockEnabled =
                    globalUrgentKnockEnabled ?: existing.globalUrgentKnockEnabled,
                deviceEtiquette = existing.deviceEtiquette,
            )
        writeConfigInTransaction(vault, updated)
        purgeExpiredTombstonesInTransaction(vault, nowMs)
        return updated
    }

    fun isShareRoutineHintEnabled(vault: VaultStore): Boolean =
        readConfig(vault).schedule.shareRoutineHint

    fun setShareRoutineHintEnabled(
        vault: VaultStore,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        currentZoneId: String = ZoneId.systemDefault().id,
    ): LocalRoutineConfig = vault.transaction {
        val current = readConfigInTransaction(vault, currentZoneId)
        saveScheduleInTransaction(
            vault = vault,
            schedule = current.schedule.copy(shareRoutineHint = enabled),
            nowMs = nowMs,
        )
    }

    fun isServerQuietWindowEnabled(vault: VaultStore): Boolean =
        readConfig(vault).schedule.serverQuietWindowEnabled

    fun isGlobalUrgentKnockEnabled(vault: VaultStore): Boolean =
        readConfig(vault).globalUrgentKnockEnabled

    fun setGlobalUrgentKnockEnabled(
        vault: VaultStore,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        currentZoneId: String = ZoneId.systemDefault().id,
    ): LocalRoutineConfig = vault.transaction {
        val current = readConfigInTransaction(vault, currentZoneId)
        val updated = current.copy(globalUrgentKnockEnabled = enabled)
        writeConfigInTransaction(vault, updated)
        purgeExpiredTombstonesInTransaction(vault, nowMs)
        updated
    }

    fun isSelfGuestInTransaction(vault: VaultStore): Boolean =
        vault.get(KIND_LOCAL, ID_SELF_GUEST)?.let { it.isNotEmpty() && it[0] != 0.toByte() } == true

    fun setSelfGuestInTransaction(vault: VaultStore, isGuest: Boolean) {
        if (isGuest) {
            vault.put(KIND_LOCAL, ID_SELF_GUEST, byteArrayOf(1))
        } else {
            vault.remove(KIND_LOCAL, ID_SELF_GUEST)
        }
    }

    fun setServerQuietWindowEnabled(
        vault: VaultStore,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
        currentZoneId: String = ZoneId.systemDefault().id,
    ): Pair<LocalRoutineConfig, ServerQuietWindow> = vault.transaction {
        val current = readConfigInTransaction(vault, currentZoneId)
        val blocks =
            if (enabled && current.schedule.blocks.none { it.kind == RoutineWindowKind.DOWNTIME }) {
                current.schedule.blocks + defaultDowntimeBlock()
            } else {
                current.schedule.blocks
            }
        val saved =
            saveScheduleInTransaction(
                vault = vault,
                schedule =
                    current.schedule.copy(blocks = blocks, serverQuietWindowEnabled = enabled),
                nowMs = nowMs,
            )
        saved to LocalRoutineEngine.deriveServerQuietWindow(saved.schedule, nowMs)
    }

    fun applyTimezoneTravel(
        vault: VaultStore,
        newTz: String = ZoneId.systemDefault().id,
        nowMs: Long = System.currentTimeMillis(),
    ): TimezoneTravelResult = vault.transaction {
        val current = readConfigInTransaction(vault, newTz)
        val travel =
            LocalRoutineEngine.applyTimezoneTravel(
                schedule = current.schedule,
                newTz = newTz,
                nowMs = nowMs,
                previousRevision = current.revision,
            )
        if (travel.tzChanged) {
            writeConfigInTransaction(
                vault,
                current.copy(schedule = travel.updatedSchedule, revision = travel.revision),
            )
        }
        travel
    }

    fun setDeviceEtiquettePreference(
        vault: VaultStore,
        preference: GroupEtiquettePreference,
        nowMs: Long = System.currentTimeMillis(),
        currentZoneId: String = ZoneId.systemDefault().id,
    ): Pair<LocalRoutineConfig, ServerQuietWindow> = vault.transaction {
        val current = readConfigInTransaction(vault, currentZoneId)
        val normalized = preference.normalized()
        val updated = current.copy(deviceEtiquette = normalized)
        writeConfigInTransaction(vault, updated)
        purgeExpiredTombstonesInTransaction(vault, nowMs)
        updated to LocalRoutineEngine.deriveServerQuietWindow(updated.schedule, nowMs)
    }

    fun buildServerQuietWindowPayload(
        window: ServerQuietWindow,
        deviceEtiquette: GroupEtiquettePreference = GroupEtiquettePreference.DEFAULT,
        includeDefaultEtiquette: Boolean = false,
    ): JSONObject {
        val arr = JSONArray()
        for (block in window.blocksUtc) {
            arr.put(
                JSONObject()
                    .put("start_utc_min", block.startUtcMin)
                    .put("end_utc_min", block.endUtcMin)
            )
        }
        val normalized = deviceEtiquette.normalized()
        return JSONObject().put("enabled", window.enabled).put("blocks_utc", arr).also { body ->
            if (
                includeDefaultEtiquette || normalized.mode != GroupEtiquettePreferenceMode.DEFAULT
            ) {
                body.put("etiquette_mode", normalized.mode.wireName)
                if (normalized.mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                    normalized.effectiveBurstHoldSeconds?.let {
                        body.put("burst_hold_seconds", it)
                    }
                }
            }
        }
    }

    suspend fun pushQuietWindowToServer(
        session: ChatSession,
        window: ServerQuietWindow,
        deviceEtiquette: GroupEtiquettePreference? = null,
        includeDefaultEtiquette: Boolean = false,
    ): Boolean {
        if (session.isGuest) return true
        val device = session.eventDevice() ?: return true
        val resolvedEtiquette = deviceEtiquette ?: session.localRoutineConfig().deviceEtiquette
        val payload =
            buildServerQuietWindowPayload(
                window = window,
                deviceEtiquette = resolvedEtiquette,
                includeDefaultEtiquette = includeDefaultEtiquette,
            )
        return try {
            session.sessionRequest("PUT", "/v1/devices/quiet-window", payload, device)
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            failure.status in setOf(404, 405, 501)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncSessionDeviceEtiquette(
        session: ChatSession,
        preference: GroupEtiquettePreference,
    ): Boolean {
        val store = session.sessionVault ?: return false
        val nowMs = session.effectiveServerNowMs
        val (saved, window) =
            session.vaultWork.run { setDeviceEtiquettePreference(store, preference, nowMs = nowMs) }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSessionClosed && session.sessionVault === store) {
                session.applyCachedRoutineConfig(saved)
            }
        }
        return pushQuietWindowToServer(
            session = session,
            window = window,
            deviceEtiquette = saved.deviceEtiquette,
            includeDefaultEtiquette = true,
        )
    }

    suspend fun saveSessionScheduleAsync(
        session: ChatSession,
        schedule: LocalRoutineSchedule,
        globalUrgentKnockEnabled: Boolean? = null,
    ): Boolean {
        val store = session.sessionVault ?: return false
        val nowMs = session.effectiveServerNowMs
        val saved =
            session.vaultWork.run {
                saveSchedule(store, schedule, globalUrgentKnockEnabled, nowMs)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSessionClosed && session.sessionVault === store) {
                session.applyCachedRoutineConfig(saved)
            }
        }
        return if (saved.schedule.serverQuietWindowEnabled) {
            pushQuietWindowToServer(
                session,
                LocalRoutineEngine.deriveServerQuietWindow(saved.schedule, nowMs),
            )
        } else {
            true
        }
    }

    suspend fun setSessionGlobalUrgentKnockAsync(
        session: ChatSession,
        enabled: Boolean,
    ): Boolean {
        val store = session.sessionVault ?: return false
        val nowMs = session.effectiveServerNowMs
        val saved =
            session.vaultWork.run { setGlobalUrgentKnockEnabled(store, enabled, nowMs = nowMs) }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSessionClosed && session.sessionVault === store) {
                session.applyCachedRoutineConfig(saved)
            }
        }
        return true
    }

    suspend fun reconcileSessionTimezoneTravelAsync(
        session: ChatSession,
        newTz: String = ZoneId.systemDefault().id,
    ): Boolean {
        if (session.isSessionClosed) return false
        val store = session.sessionVault ?: return false
        val nowMs = session.effectiveServerNowMs
        val (travel, config) =
            session.vaultWork.run {
                applyTimezoneTravel(store, newTz = newTz, nowMs = nowMs) to readConfig(store, newTz)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSessionClosed && session.sessionVault === store) {
                session.applyCachedRoutineConfig(config, bump = travel.tzChanged)
            }
        }
        val shouldSync =
            (travel.tzChanged || session.pendingQuietWindowResync) &&
                travel.updatedSchedule.serverQuietWindowEnabled
        if (shouldSync) {
            val ok = pushQuietWindowToServer(session, travel.serverQuietWindow)
            if (ok) session.pendingQuietWindowResync = false
            return ok
        }
        return travel.tzChanged
    }

    suspend fun syncSessionServerQuietWindow(
        session: ChatSession,
        enabled: Boolean,
    ): Boolean {
        val store = session.sessionVault ?: return false
        val nowMs = session.effectiveServerNowMs
        val (saved, window) =
            session.vaultWork.run { setServerQuietWindowEnabled(store, enabled, nowMs = nowMs) }
        withContext(Dispatchers.Main.immediate) {
            if (!session.isSessionClosed && session.sessionVault === store) {
                session.applyCachedRoutineConfig(saved)
            }
        }
        return pushQuietWindowToServer(session, window)
    }

    fun contactPolicyInTransaction(vault: VaultStore, peer: UUID): ContactEtiquettePolicyRecord {
        val bytes =
            vault.get(KIND_CONTACT_POLICY, peer.toString()) ?: return ContactEtiquettePolicyRecord()
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
                ?: return ContactEtiquettePolicyRecord()
        val lastKnock =
            if (obj.has("last_urgent_knock_at_ms") && !obj.isNull("last_urgent_knock_at_ms")) {
                obj.optLong("last_urgent_knock_at_ms", 0L).takeIf { it > 0L }
            } else null
        return ContactEtiquettePolicyRecord(
            override = ContactEtiquetteOverride.fromWire(obj.optString("override", "default")),
            vipUrgentOnly = obj.optBoolean("vip_urgent_only", false),
            lastUrgentKnockAtMs = lastKnock,
        )
    }

    fun saveContactPolicyInTransaction(
        vault: VaultStore,
        peer: UUID,
        policy: ContactEtiquettePolicyRecord,
    ) {
        val isDefault =
            policy.override == ContactEtiquetteOverride.DEFAULT &&
                !policy.vipUrgentOnly &&
                policy.lastUrgentKnockAtMs == null
        if (isDefault) {
            vault.remove(KIND_CONTACT_POLICY, peer.toString())
            return
        }
        val obj =
            JSONObject()
                .put("override", policy.override.wireName)
                .put("vip_urgent_only", policy.vipUrgentOnly)
        policy.lastUrgentKnockAtMs?.let { obj.put("last_urgent_knock_at_ms", it) }
        vault.put(KIND_CONTACT_POLICY, peer.toString(), obj.toString().toByteArray(Charsets.UTF_8))
    }

    fun trustContextInTransaction(
        vault: VaultStore,
        peer: UUID,
        isGuestPeer: Boolean = false,
        isSelfGuest: Boolean = false,
    ): EtiquetteTrustContext {
        if (peer == vault.account) {
            return EtiquetteTrustContext(isTrusted = false)
        }
        val selfGuest = isSelfGuest || isSelfGuestInTransaction(vault)
        val blocked = vault.get("blocked", peer.toString()) != null
        val recovery = vault.get("peer-recovery-needed", peer.toString()) != null
        val trusted = !blocked && !recovery && MessageRequests.isTrustedInTransaction(vault, peer)
        val guestContact =
            selfGuest ||
                isGuestPeer ||
                vault
                    .get("contact", peer.toString())
                    ?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }
                    ?.optBoolean("is_guest", false) == true
        return EtiquetteTrustContext(
            isTrusted = trusted,
            isBlocked = blocked,
            isGuest = guestContact,
            hasUnreviewedIdentityChange = recovery,
        )
    }

    fun attachIfNeededInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        peer: UUID,
        peerDevice: String?,
        messageId: UUID,
        currentZoneId: String = ZoneId.systemDefault().id,
        nowMs: Long = System.currentTimeMillis(),
        maxPayloadBytes: Int = MAX_WIRED_PAYLOAD_BYTES,
        isSelfGuest: Boolean = false,
    ) {
        if (isSelfGuest || isSelfGuestInTransaction(vault) || peer == vault.account) return
        val trust = trustContextInTransaction(vault, peer, isSelfGuest = isSelfGuest)
        if (!trust.canShareOrAcceptProfileHints) return
        val device = peerDevice?.takeIf { it.isNotBlank() } ?: return
        val config = ensureRevisionInTransaction(vault, currentZoneId, nowMs)
        val hint =
            LocalRoutineEngine.deriveRoutineHint(config.schedule, config.revision, trust) ?: return
        val fingerprint = hintFingerprint(hint)
        val contact = "direct:$peer:$device"
        val delivered = readSentInTransaction(vault, deliveredKey(peer, device))
        val hasConflict = hasConflictingInflightInTransaction(vault, contact, fingerprint)

        // Never transmit a tombstone to a peer device that never received an active routine hint.
        if (!hint.enabled && delivered == null && !hasConflict) return
        if (delivered != null && delivered.fingerprint == fingerprint && !hasConflict) return

        payload.put(PeerRoutineHint.FIELD_NAME, JSONObject(hint.toCanonicalJson()))
        if (payload.toString().toByteArray(Charsets.UTF_8).size > maxPayloadBytes) {
            payload.remove(PeerRoutineHint.FIELD_NAME)
            return
        }
        vault.put(
            KIND_SENT,
            outgoingKey(messageId),
            JSONObject()
                .put("peer", peer.toString())
                .put("device", device)
                .put("contact", contact)
                .put("fingerprint", fingerprint)
                .put("revision", hint.revision)
                .toString()
                .toByteArray(Charsets.UTF_8),
        )
    }

    fun recordOutgoingStatusInTransaction(
        vault: VaultStore,
        messageId: UUID,
        status: String,
    ) {
        if (status == "accepted") return
        val outKey = outgoingKey(messageId)
        val raw = vault.get(KIND_SENT, outKey) ?: return
        if (status == "delivered" || status == "read") {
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
                            if (fingerprint == "off") {
                                vault.remove(KIND_SENT, dKey)
                            } else {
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
        }
        vault.remove(KIND_SENT, outKey)
    }

    fun receivePeerInTransaction(
        vault: VaultStore,
        peer: UUID,
        raw: Any?,
        nowMs: Long = System.currentTimeMillis(),
        isSelfGuest: Boolean = false,
    ) {
        if (isSelfGuest || isSelfGuestInTransaction(vault) || peer == vault.account) return
        val trust = trustContextInTransaction(vault, peer, isSelfGuest = isSelfGuest)
        if (!trust.canShareOrAcceptProfileHints) return
        val jsonStr =
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> raw
                else -> return
            }
        val incoming = PeerRoutineHint.parseWire(jsonStr, trust) ?: return
        val existing = readPeerRecordInTransaction(vault, peer)
        if (!PeerRoutineHint.shouldAcceptRevision(existing?.hint?.revision, incoming.revision)) {
            return
        }
        val storedJson =
            JSONObject(incoming.toCanonicalJson()).put("received_at", nowMs.coerceAtLeast(0L))
        vault.put(KIND_PEER, peerKey(peer), storedJson.toString().toByteArray(Charsets.UTF_8))
        purgeExpiredTombstonesInTransaction(vault, nowMs)
    }

    fun peerRoutineHint(vault: VaultStore, peer: UUID): PeerRoutineHint? = vault.transaction {
        peerRoutineHintInTransaction(vault, peer)
    }

    fun peerRoutineHintInTransaction(vault: VaultStore, peer: UUID): PeerRoutineHint? {
        val trust = trustContextInTransaction(vault, peer)
        if (!trust.canShareOrAcceptProfileHints) return null
        return readPeerRecordInTransaction(vault, peer)?.hint?.takeIf { it.enabled }
    }

    fun allPeerRoutineHintsInTransaction(vault: VaultStore): Map<UUID, PeerRoutineHint> {
        if (isSelfGuestInTransaction(vault)) return emptyMap()
        val out = LinkedHashMap<UUID, PeerRoutineHint>()
        for (rawKey in vault.ids(KIND_PEER)) {
            if (!rawKey.startsWith("direct:")) continue
            val peer =
                runCatching { UUID.fromString(rawKey.removePrefix("direct:")) }.getOrNull()
                    ?: continue
            peerRoutineHintInTransaction(vault, peer)?.let { out[peer] = it }
        }
        return out
    }

    fun purgeExpiredTombstonesInTransaction(
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        retentionMs: Long = TOMBSTONE_RETENTION_MS,
    ): Int {
        var removed = 0
        val trust = EtiquetteTrustContext(isTrusted = true)
        for (id in vault.ids(KIND_PEER)) {
            val bytes = vault.get(KIND_PEER, id) ?: continue
            val obj =
                runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: continue
            val hint = PeerRoutineHint.parseWire(obj.toString(), trust)
            if (hint == null) {
                vault.remove(KIND_PEER, id)
                removed++
                continue
            }
            if (!hint.enabled) {
                val receivedAt = obj.optLong("received_at", 0L)
                if (receivedAt <= 0L || nowMs - receivedAt >= retentionMs) {
                    vault.remove(KIND_PEER, id)
                    removed++
                }
            }
        }
        return removed
    }

    fun wipeDirectInTransaction(vault: VaultStore, peer: UUID) {
        wipeDirectBatchInTransaction(vault, setOf(peer))
    }

    fun wipeDirectBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val peerStrs = peers.mapTo(HashSet()) { it.toString() }
        val prefixes = peerStrs.map { "delivered:direct:$it:" }
        for (peer in peers) {
            vault.remove(KIND_PEER, peerKey(peer))
            vault.remove(KIND_CONTACT_POLICY, peer.toString())
        }
        for (id in vault.ids(KIND_SENT)) {
            if (prefixes.any { id.startsWith(it) }) {
                vault.remove(KIND_SENT, id)
            } else if (id.startsWith("outgoing:")) {
                val recordedPeer =
                    vault
                        .get(KIND_SENT, id)
                        ?.let {
                            runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
                        }
                        ?.optString("peer")
                if (recordedPeer != null && recordedPeer in peerStrs) {
                    vault.remove(KIND_SENT, id)
                }
            }
        }
    }

    private fun ensureRevisionInTransaction(
        vault: VaultStore,
        currentZoneId: String,
        nowMs: Long,
    ): LocalRoutineConfig {
        val existing = readConfigInTransaction(vault, currentZoneId)
        val cleanZone = PeerTimezoneHint.normalizeZoneId(currentZoneId) ?: existing.schedule.tz
        if (existing.revision > 0L && existing.schedule.tz == cleanZone) {
            return existing
        }
        val nextRev = maxOf(existing.revision + 1L, nowMs.coerceAtLeast(1L))
        val updated =
            existing.copy(schedule = existing.schedule.copy(tz = cleanZone), revision = nextRev)
        writeConfigInTransaction(vault, updated)
        return updated
    }

    private fun hintFingerprint(hint: PeerRoutineHint): String {
        if (!hint.enabled) return "off"
        val winStr =
            hint.windows.joinToString(";") {
                "${it.kind.wireName}:${it.days}:${it.startMin}-${it.endMin}"
            }
        return "on|${hint.tz}|$winStr"
    }

    private fun readPeerRecordInTransaction(vault: VaultStore, peer: UUID): StoredPeerRecord? {
        val bytes = vault.get(KIND_PEER, peerKey(peer)) ?: return null
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val hint =
            PeerRoutineHint.parseWire(obj.toString(), EtiquetteTrustContext(isTrusted = true))
                ?: return null
        return StoredPeerRecord(hint = hint, receivedAtMs = obj.optLong("received_at", 0L))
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

    private fun writeConfigInTransaction(vault: VaultStore, config: LocalRoutineConfig) {
        val blocksArr = JSONArray()
        for (b in config.schedule.blocks) {
            if (!b.isValidLocal) continue
            blocksArr.put(
                JSONObject()
                    .put("id", b.id)
                    .put("kind", b.kind?.wireName ?: JSONObject.NULL)
                    .put("zone", b.zone.wireName)
                    .put("vibe", b.vibe.wireName)
                    .put("days", b.days)
                    .put("start_min", b.startMin)
                    .put("end_min", b.endMin)
            )
        }
        val obj =
            JSONObject()
                .put("version", PeerRoutineHint.VERSION)
                .put("revision", config.revision)
                .put("tz", config.schedule.tz)
                .put("share_routine_hint", config.schedule.shareRoutineHint)
                .put("server_quiet_window_enabled", config.schedule.serverQuietWindowEnabled)
                .put("global_urgent_knock_enabled", config.globalUrgentKnockEnabled)
                .put("device_etiquette_mode", config.deviceEtiquette.mode.wireName)
                .put("blocks", blocksArr)
        config.deviceEtiquette.effectiveBurstHoldSeconds?.let {
            obj.put("device_burst_hold_seconds", it)
        }
        config.schedule.exception?.let { exc ->
            obj.put(
                "exception",
                JSONObject()
                    .put("kind", exc.kind.wireName)
                    .put("zone", exc.zone.wireName)
                    .put("vibe", exc.vibe.wireName)
                    .put("expires_at_ms", exc.expiresAtMs),
            )
        }
        vault.put(KIND_LOCAL, ID_SCHEDULE, obj.toString().toByteArray(Charsets.UTF_8))
    }

    private fun parseConfigJson(bytes: ByteArray): LocalRoutineConfig? {
        val obj =
            runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull() ?: return null
        val tz = PeerTimezoneHint.normalizeZoneId(obj.optString("tz")) ?: ZoneId.systemDefault().id
        val blocksArr = obj.optJSONArray("blocks") ?: JSONArray()
        val blocks = ArrayList<LocalRoutineBlock>(blocksArr.length())
        for (i in 0 until blocksArr.length()) {
            val bObj = blocksArr.optJSONObject(i) ?: continue
            val id = bObj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val kind =
                if (bObj.isNull("kind")) null
                else RoutineWindowKind.fromWire(bObj.optString("kind"))
            val zone = VipiTownZone.fromWire(bObj.optString("zone")) ?: VipiTownZone.HOME
            val vibe = VipiTownVibe.fromWire(bObj.optString("vibe")) ?: VipiTownVibe.RELAXED
            val block =
                LocalRoutineBlock(
                    id = id,
                    kind = kind,
                    zone = zone,
                    vibe = vibe,
                    days = bObj.optInt("days", 0),
                    startMin = bObj.optInt("start_min", 0),
                    endMin = bObj.optInt("end_min", 0),
                )
            if (block.isValidLocal) blocks.add(block)
        }
        val exc =
            obj.optJSONObject("exception")?.let { eObj ->
                val eKind = LocalRoutineExceptionKind.fromWire(eObj.optString("kind"))
                val eZone = VipiTownZone.fromWire(eObj.optString("zone"))
                val eVibe = VipiTownVibe.fromWire(eObj.optString("vibe"))
                val exp = eObj.optLong("expires_at_ms", 0L)
                if (eKind != null && eZone != null && eVibe != null && exp > 0L) {
                    LocalRoutineException(eKind, eZone, eVibe, exp)
                } else null
            }
        val rawDeviceHold =
            if (obj.has("device_burst_hold_seconds") && !obj.isNull("device_burst_hold_seconds")) {
                obj.optInt("device_burst_hold_seconds", 0).takeIf { it > 0 }
            } else null
        val deviceEtiquette =
            GroupEtiquettePreference.fromWire(
                obj.optString("device_etiquette_mode", "default"),
                rawDeviceHold,
            )
        return LocalRoutineConfig(
            schedule =
                LocalRoutineSchedule(
                    tz = tz,
                    blocks = blocks,
                    shareRoutineHint = obj.optBoolean("share_routine_hint", true),
                    serverQuietWindowEnabled = obj.optBoolean("server_quiet_window_enabled", false),
                    exception = exc,
                ),
            revision = obj.optLong("revision", 0L),
            globalUrgentKnockEnabled = obj.optBoolean("global_urgent_knock_enabled", false),
            deviceEtiquette = deviceEtiquette,
        )
    }
}
