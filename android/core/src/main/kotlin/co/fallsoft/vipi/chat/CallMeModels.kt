package co.fallsoft.vipi.chat

import java.util.UUID

/**
 * Pure JVM wire models and auto-clearing lifecycle state machine for actionable `"Call Me"` pings
 * (`call_me` inside 1:1 `ChatPayload`).
 *
 * Exact cross-platform wire schema (matches iOS byte-for-byte):
 * ```json
 * "call_me": {
 *   "version": 1,
 *   "id": "<uuid>",
 *   "action": "request" | "ack" | "cancel" | "resolved",
 *   "urgency": "casual" | "soon" | "urgent",
 *   "window": "when_free" | "after_delay" | "available_for",
 *   "delay_min": 20,
 *   "expires_at_ms": 1765674000000,
 *   "topic": "Quick question about dinner"
 * }
 * ```
 */
enum class CallMeAction(val wire: String) {
    REQUEST("request"),
    ACK("ack"),
    CANCEL("cancel"),
    RESOLVED("resolved");

    val isTerminal: Boolean
        get() = this != REQUEST

    companion object {
        fun fromWire(raw: String?): CallMeAction? = entries.firstOrNull { it.wire == raw }
    }
}

enum class CallMeUrgency(val wire: String, val label: String) {
    CASUAL("casual", "Casual"),
    SOON("soon", "Soon"),
    URGENT("urgent", "Urgent");

    val shouldSendSilently: Boolean
        get() = this == CASUAL

    companion object {
        fun fromWire(raw: String?): CallMeUrgency? = entries.firstOrNull { it.wire == raw }
    }
}

enum class CallMeWindow(val wire: String) {
    WHEN_FREE("when_free"),
    AFTER_DELAY("after_delay"),
    AVAILABLE_FOR("available_for");

    companion object {
        fun fromWire(raw: String?): CallMeWindow? = entries.firstOrNull { it.wire == raw }
    }
}

enum class CallMeTimingPreset(
    val window: CallMeWindow,
    val delayMin: Int,
    val ttlMs: Long,
    val label: String,
) {
    WHEN_FREE(CallMeWindow.WHEN_FREE, 0, 12L * 60 * 60_000L, "When free"),
    IN_20_MIN(CallMeWindow.AFTER_DELAY, 20, (6L * 60 + 20L) * 60_000L, "In 20 min"),
    AFTER_1_HR(CallMeWindow.AFTER_DELAY, 60, (6L * 60 + 60L) * 60_000L, "After 1 hr"),
    FREE_FOR_30M(CallMeWindow.AVAILABLE_FOR, 30, 30L * 60_000L, "Free for 30m"),
}

enum class CallMeStatus {
    ACTIVE,
    SNOOZED,
    ACKED,
    CANCELLED,
    RESOLVED,
    EXPIRED;

    val isTerminal: Boolean
        get() = this in setOf(ACKED, CANCELLED, RESOLVED, EXPIRED)
}

/** Exact cross-platform `call_me` wire payload. */
data class CallMePayload(
    val version: Int = VERSION,
    val id: String,
    val action: CallMeAction,
    val urgency: CallMeUrgency,
    val window: CallMeWindow,
    val delayMin: Int,
    val expiresAtMs: Long,
    val topic: String? = null,
) {
    val isSilentOnWire: Boolean
        get() = action.isTerminal || urgency.shouldSendSilently

    fun encodeJson(): String {
        val sb = StringBuilder(160)
        sb.append("{\"version\":").append(version)
        sb.append(",\"id\":")
        CollabJsonValue.appendEscapedString(sb, id)
        sb.append(",\"action\":")
        CollabJsonValue.appendEscapedString(sb, action.wire)
        sb.append(",\"urgency\":")
        CollabJsonValue.appendEscapedString(sb, urgency.wire)
        sb.append(",\"window\":")
        CollabJsonValue.appendEscapedString(sb, window.wire)
        sb.append(",\"delay_min\":").append(delayMin)
        sb.append(",\"expires_at_ms\":").append(expiresAtMs)
        val cleanTopic = sanitizeTopic(topic)
        if (cleanTopic != null) {
            sb.append(",\"topic\":")
            CollabJsonValue.appendEscapedString(sb, cleanTopic)
        }
        sb.append('}')
        return sb.toString()
    }

    /** Human-readable plain-text fallback so older store builds render cleanly without 409s. */
    fun plainTextFallback(): String {
        val cleanTopic = sanitizeTopic(topic)
        return when (action) {
            CallMeAction.REQUEST -> {
                val timing =
                    when (window) {
                        CallMeWindow.WHEN_FREE -> "when you're free"
                        CallMeWindow.AFTER_DELAY ->
                            if (delayMin >= 60 && delayMin % 60 == 0) {
                                val hrs = delayMin / 60
                                "after $hrs hr"
                            } else "in $delayMin min"
                        CallMeWindow.AVAILABLE_FOR -> "free for $delayMin min"
                    }
                val base = "Call me ($timing)"
                if (cleanTopic != null) "$base — $cleanTopic" else base
            }
            CallMeAction.ACK -> "Can't call today — let's text instead"
            CallMeAction.CANCEL -> "Never mind, sorted — no need to call"
            CallMeAction.RESOLVED -> "Callback resolved"
        }
    }

    companion object {
        const val FIELD_NAME = "call_me"
        const val VERSION = 1
        const val MAX_TOPIC_LENGTH = 80
        const val MAX_DELAY_MIN = 1440
        const val SNOOZE_DURATION_MS = 30L * 60_000L
        const val URGENT_COOLDOWN_MS = 30L * 60_000L
        const val MAX_TTL_MS = 24L * 60L * 60L * 1_000L

        fun clampExpiresAtMs(expiresAtMs: Long, nowMs: Long): Long {
            val safeNow = nowMs.coerceAtLeast(1L)
            val maxExpires =
                if (Long.MAX_VALUE - safeNow <= MAX_TTL_MS) Long.MAX_VALUE else safeNow + MAX_TTL_MS
            return minOf(expiresAtMs, maxExpires)
        }

        fun sanitizeTopic(raw: String?): String? {
            val cleaned =
                raw?.replace('\n', ' ')
                    ?.replace('\r', ' ')
                    ?.filterNot { it.isISOControl() }
                    ?.trim()
                    ?.take(MAX_TOPIC_LENGTH)
            return cleaned?.takeIf { it.isNotEmpty() }
        }

        fun createRequest(
            preset: CallMeTimingPreset,
            urgency: CallMeUrgency,
            topic: String?,
            nowMs: Long,
            id: String = UUID.randomUUID().toString(),
        ): CallMePayload =
            CallMePayload(
                version = VERSION,
                id = id,
                action = CallMeAction.REQUEST,
                urgency = urgency,
                window = preset.window,
                delayMin = preset.delayMin,
                expiresAtMs = nowMs.coerceAtLeast(1L) + preset.ttlMs,
                topic = sanitizeTopic(topic),
            )

        fun createFollowUp(original: CallMePayload, action: CallMeAction): CallMePayload {
            require(action != CallMeAction.REQUEST) {
                "Follow-up action must be ack/cancel/resolved"
            }
            return original.copy(action = action)
        }

        fun parseJson(json: String): CallMePayload? {
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val e = obj.entries
            if (e["version"]?.asLongOrNull() != VERSION.toLong()) return null
            val rawId = e["id"]?.asStringOrNull()?.trim() ?: return null
            val id = runCatching { UUID.fromString(rawId).toString() }.getOrNull() ?: return null
            val action = CallMeAction.fromWire(e["action"]?.asStringOrNull()) ?: return null
            val urgency = CallMeUrgency.fromWire(e["urgency"]?.asStringOrNull()) ?: return null
            val window = CallMeWindow.fromWire(e["window"]?.asStringOrNull()) ?: return null
            val delayMinLong = e["delay_min"]?.asLongOrNull() ?: 0L
            if (delayMinLong !in 0L..MAX_DELAY_MIN.toLong()) return null
            val expiresAtMs = e["expires_at_ms"]?.asLongOrNull()?.takeIf { it > 0L } ?: return null
            val rawTopicVal = e["topic"]
            val topic =
                when (rawTopicVal) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> sanitizeTopic(rawTopicVal.value)
                    else -> return null
                }
            return CallMePayload(
                version = VERSION,
                id = id,
                action = action,
                urgency = urgency,
                window = window,
                delayMin = delayMinLong.toInt(),
                expiresAtMs = expiresAtMs,
                topic = topic,
            )
        }
    }
}

/** Persisted per-peer `"Call Me"` active state record. */
data class CallMeRecord(
    val payload: CallMePayload,
    val peerId: String,
    val outgoing: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val snoozedUntilMs: Long? = null,
    val status: CallMeStatus = CallMeStatus.ACTIVE,
) {
    fun encodeJson(): String {
        val sb = StringBuilder(256)
        sb.append("{\"payload\":").append(payload.encodeJson())
        sb.append(",\"peer_id\":")
        CollabJsonValue.appendEscapedString(sb, peerId)
        sb.append(",\"outgoing\":").append(outgoing)
        sb.append(",\"created_at_ms\":").append(createdAtMs)
        sb.append(",\"updated_at_ms\":").append(updatedAtMs)
        sb.append(",\"snoozed_until_ms\":").append(snoozedUntilMs?.toString() ?: "null")
        sb.append(",\"status\":")
        CollabJsonValue.appendEscapedString(sb, status.name)
        sb.append('}')
        return sb.toString()
    }

    companion object {
        fun parseJson(json: String): CallMeRecord? {
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            val e = obj.entries
            val payloadObj = e["payload"] as? CollabJsonValue.Obj ?: return null
            val payload = CallMePayload.parseJson(payloadObj.toCanonicalJson()) ?: return null
            val peerId = e["peer_id"]?.asStringOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val outgoing = e["outgoing"]?.asBoolOrNull() ?: return null
            val createdAt = e["created_at_ms"]?.asLongOrNull() ?: return null
            val updatedAt = e["updated_at_ms"]?.asLongOrNull() ?: createdAt
            val snoozed = e["snoozed_until_ms"]?.asLongOrNull()
            val statusStr = e["status"]?.asStringOrNull() ?: CallMeStatus.ACTIVE.name
            val status = runCatching { CallMeStatus.valueOf(statusStr) }.getOrNull() ?: return null
            return CallMeRecord(
                payload = payload,
                peerId = peerId,
                outgoing = outgoing,
                createdAtMs = createdAt,
                updatedAtMs = updatedAt,
                snoozedUntilMs = snoozed,
                status = status,
            )
        }
    }
}

/** Pure deterministic lifecycle evaluator & auto-clearing reducer for `"Call Me"` pings. */
object CallMeStateMachine {
    fun effectiveStatus(record: CallMeRecord, nowMs: Long): CallMeStatus {
        if (record.status.isTerminal) return record.status
        if (nowMs >= record.payload.expiresAtMs) return CallMeStatus.EXPIRED
        val snoozeUntil = record.snoozedUntilMs
        if (snoozeUntil != null && nowMs < snoozeUntil) return CallMeStatus.SNOOZED
        return CallMeStatus.ACTIVE
    }

    fun isActiveOrSnoozed(record: CallMeRecord?, nowMs: Long): Boolean {
        if (record == null) return false
        val st = effectiveStatus(record, nowMs)
        return st == CallMeStatus.ACTIVE || st == CallMeStatus.SNOOZED
    }

    fun isBannerVisible(record: CallMeRecord?, nowMs: Long): Boolean =
        record != null && effectiveStatus(record, nowMs) == CallMeStatus.ACTIVE

    fun isInboxBadgeVisible(record: CallMeRecord?, nowMs: Long): Boolean =
        record != null && !record.outgoing && effectiveStatus(record, nowMs) == CallMeStatus.ACTIVE

    fun inboxBadgeText(record: CallMeRecord): String =
        "Wants a call · ${record.payload.urgency.label}"

    fun canSendUrgent(lastUrgentSentAtMs: Long?, nowMs: Long): Boolean =
        lastUrgentSentAtMs == null || nowMs - lastUrgentSentAtMs >= CallMePayload.URGENT_COOLDOWN_MS

    /**
     * Applies an incoming or outgoing [CallMePayload] transition to [current], automatically
     * clearing on `ack`, `cancel`, `resolved`, or expiry (`nowMs >= expiresAtMs`).
     */
    fun reduce(
        current: CallMeRecord?,
        incoming: CallMePayload,
        peerId: String,
        outgoing: Boolean,
        nowMs: Long,
    ): CallMeRecord? {
        return when (incoming.action) {
            CallMeAction.REQUEST -> {
                val clampedExpires = CallMePayload.clampExpiresAtMs(incoming.expiresAtMs, nowMs)
                val safeIncoming =
                    if (clampedExpires != incoming.expiresAtMs) {
                        incoming.copy(expiresAtMs = clampedExpires)
                    } else {
                        incoming
                    }
                if (nowMs >= safeIncoming.expiresAtMs) {
                    if (current != null && current.payload.id == safeIncoming.id) {
                        current.copy(updatedAtMs = nowMs, status = CallMeStatus.EXPIRED)
                    } else null
                } else if (
                    current != null &&
                        current.payload.id == safeIncoming.id &&
                        current.status.isTerminal
                ) {
                    // Never resurrect an already-terminal ping ID on duplicate/out-of-order
                    // delivery.
                    current
                } else {
                    CallMeRecord(
                        payload = safeIncoming,
                        peerId = peerId,
                        outgoing = outgoing,
                        createdAtMs = nowMs,
                        updatedAtMs = nowMs,
                        snoozedUntilMs = null,
                        status = CallMeStatus.ACTIVE,
                    )
                }
            }
            CallMeAction.ACK -> transitionTerminal(current, incoming.id, CallMeStatus.ACKED, nowMs)
            CallMeAction.CANCEL ->
                transitionTerminal(current, incoming.id, CallMeStatus.CANCELLED, nowMs)
            CallMeAction.RESOLVED ->
                transitionTerminal(current, incoming.id, CallMeStatus.RESOLVED, nowMs)
        }
    }

    fun snooze(
        current: CallMeRecord,
        nowMs: Long,
        durationMs: Long = CallMePayload.SNOOZE_DURATION_MS,
    ): CallMeRecord? {
        if (effectiveStatus(current, nowMs).isTerminal) return null
        val until = minOf(nowMs + durationMs.coerceAtLeast(60_000L), current.payload.expiresAtMs)
        return current.copy(
            updatedAtMs = nowMs,
            snoozedUntilMs = until,
            status =
                if (until >= current.payload.expiresAtMs) CallMeStatus.EXPIRED
                else CallMeStatus.SNOOZED,
        )
    }

    fun resolveOnCallConnected(current: CallMeRecord?, nowMs: Long): CallMeRecord? {
        if (current == null || effectiveStatus(current, nowMs).isTerminal) return null
        return current.copy(
            updatedAtMs = nowMs,
            snoozedUntilMs = null,
            status = CallMeStatus.RESOLVED,
        )
    }

    private fun transitionTerminal(
        current: CallMeRecord?,
        targetId: String,
        terminal: CallMeStatus,
        nowMs: Long,
    ): CallMeRecord? {
        if (current == null) return null
        if (current.payload.id != targetId && terminal != CallMeStatus.RESOLVED) return current
        return current.copy(
            updatedAtMs = nowMs,
            snoozedUntilMs = null,
            status = terminal,
        )
    }
}
