package co.fallsoft.vipi.mediaradio

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabWireObject

/** Peer trust state gating ambient Live Radio presence (`Layer 5`). */
data class MediaPeerTrust(
    val isTrusted: Boolean,
    val isBlocked: Boolean = false,
) {
    val isAllowedInLiveRadio: Boolean
        get() = isTrusted && !isBlocked
}

/**
 * Ephemeral E2EE Live Radio presence beacon (`Layer 5`).
 *
 * Strictly music-only (`Spotify` / `Apple Music`, never `YouTube`), transient, TTL-bounded, and
 * carries zero playback position so listeners never clock-sync or fight ad/buffer drift.
 */
data class LiveRadioPresenceBeacon(
    val version: Int = VERSION,
    val threadId: String,
    val userId: String,
    val displayName: String,
    val isListening: Boolean,
    val inThreadRadio: Boolean,
    val queueItemId: String? = null,
    val provider: MediaLinkProvider? = null,
    val providerTrackId: String? = null,
    val isrc: String? = null,
    val trackTitle: String? = null,
    val artistName: String? = null,
    val emittedAtMs: Long,
    val ttlMs: Long = DEFAULT_TTL_MS,
) {
    fun clamped(): LiveRadioPresenceBeacon? {
        val cleanThread = threadId.trim().takeIf { it.isNotEmpty() } ?: return null
        val cleanUser = userId.trim().takeIf { it.isNotEmpty() } ?: return null
        val cleanName =
            CollabWireObject.sanitizeTitle(displayName).takeIf { it.isNotEmpty() } ?: return null
        if (emittedAtMs <= 0L || provider == MediaLinkProvider.YOUTUBE) return null
        return LiveRadioPresenceBeacon(
            version = VERSION,
            threadId = cleanThread,
            userId = cleanUser,
            displayName = cleanName,
            isListening = isListening,
            inThreadRadio = inThreadRadio,
            queueItemId = queueItemId?.trim()?.takeIf { it.isNotEmpty() },
            provider = provider,
            providerTrackId = providerTrackId?.trim()?.takeIf { it.isNotEmpty() },
            isrc = CrossProviderTrackMatcher.normalizeIsrc(isrc),
            trackTitle =
                trackTitle?.let(CollabWireObject::sanitizeTitle)?.takeIf { it.isNotEmpty() },
            artistName =
                artistName?.let(CollabWireObject::sanitizeTitle)?.takeIf { it.isNotEmpty() },
            emittedAtMs = emittedAtMs,
            ttlMs = ttlMs.coerceIn(MIN_TTL_MS, MAX_TTL_MS),
        )
    }

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                    "thread_id" to CollabJsonValue.Str(threadId),
                    "user_id" to CollabJsonValue.Str(userId),
                    "display_name" to CollabJsonValue.Str(displayName),
                    "is_listening" to CollabJsonValue.Bool(isListening),
                    "in_thread_radio" to CollabJsonValue.Bool(inThreadRadio),
                    "queue_item_id" to
                        (queueItemId?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null),
                    "provider" to
                        (provider?.let { CollabJsonValue.Str(it.wireName) }
                            ?: CollabJsonValue.Null),
                    "provider_track_id" to
                        (providerTrackId?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null),
                    "isrc" to (isrc?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null),
                    "track_title" to
                        (trackTitle?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null),
                    "artist_name" to
                        (artistName?.let(CollabJsonValue::Str) ?: CollabJsonValue.Null),
                    "emitted_at_ms" to CollabJsonValue.IntNum(emittedAtMs),
                    "ttl_ms" to CollabJsonValue.IntNum(ttlMs.coerceIn(MIN_TTL_MS, MAX_TTL_MS)),
                )
            )
            .toCanonicalJson()

    companion object {
        const val VERSION = 1
        const val MIN_TTL_MS = 15_000L
        const val DEFAULT_TTL_MS = 90_000L
        const val MAX_TTL_MS = 180_000L
        const val MAX_FUTURE_SKEW_MS = 30_000L

        fun decodeWire(json: String): LiveRadioPresenceBeacon? {
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            if (obj.entries["version"]?.asLongOrNull()?.toInt() != VERSION) return null
            val threadId = obj.entries["thread_id"]?.asStringOrNull() ?: return null
            val userId = obj.entries["user_id"]?.asStringOrNull() ?: return null
            val displayName = obj.entries["display_name"]?.asStringOrNull() ?: return null
            val isListening = obj.entries["is_listening"]?.asBoolOrNull() ?: return null
            val inThreadRadio = obj.entries["in_thread_radio"]?.asBoolOrNull() ?: return null
            val emittedAtMs = obj.entries["emitted_at_ms"]?.asLongOrNull() ?: return null
            val ttlMs = obj.entries["ttl_ms"]?.asLongOrNull() ?: DEFAULT_TTL_MS
            val rawProvider = obj.entries["provider"]?.asStringOrNull()
            val provider =
                if (rawProvider != null) {
                    MediaLinkProvider.fromWire(rawProvider) ?: return null
                } else {
                    null
                }
            return LiveRadioPresenceBeacon(
                    version = VERSION,
                    threadId = threadId,
                    userId = userId,
                    displayName = displayName,
                    isListening = isListening,
                    inThreadRadio = inThreadRadio,
                    queueItemId = obj.entries["queue_item_id"]?.asStringOrNull(),
                    provider = provider,
                    providerTrackId = obj.entries["provider_track_id"]?.asStringOrNull(),
                    isrc = obj.entries["isrc"]?.asStringOrNull(),
                    trackTitle = obj.entries["track_title"]?.asStringOrNull(),
                    artistName = obj.entries["artist_name"]?.asStringOrNull(),
                    emittedAtMs = emittedAtMs,
                    ttlMs = ttlMs,
                )
                .clamped()
        }
    }
}

/**
 * Active, trust-verified peer currently listening in a thread's Live Radio Playlist (`Layer 5`).
 */
data class ActiveRadioListener(
    val userId: String,
    val displayName: String,
    val resolvedQueueItemId: String?,
    val trackTitle: String?,
    val artistName: String?,
    val emittedAtMs: Long,
    val expiresAtMs: Long,
)

/** Reduced UI state for the ambient Live Radio pill and song-bubble avatars (`Layer 5`). */
data class LiveRadioPresenceState(
    val activeListeners: List<ActiveRadioListener>,
    val activeCount: Int,
    val leadListenerName: String?,
    val leadTrackTitle: String?,
    val calmPillText: String?,
    val avatarsByItemId: Map<String, List<ActiveRadioListener>>,
)

/** 1-tap `"Tune in here"` target starting cleanly at `positionMs == 0` (zero clock sync!). */
data class TuneInTarget(
    val listenerUserId: String,
    val targetItemId: String,
    val cursor: PlaybackCursor,
)

/** Pure Layer 5 Live Radio presence reducer & `"Tune in here"` target resolver. */
object LiveRadioPresenceEngine {
    fun reducePresence(
        threadId: String,
        selfUserId: String,
        nowMs: Long,
        beacons: List<LiveRadioPresenceBeacon>,
        trustByUserId: Map<String, MediaPeerTrust>,
        threadMusicQueue: List<MediaQueueItem>,
    ): LiveRadioPresenceState {
        val latestByUser = HashMap<String, LiveRadioPresenceBeacon>()
        for (raw in beacons) {
            val beacon = raw.clamped() ?: continue
            if (beacon.threadId != threadId || beacon.userId == selfUserId) continue
            if (beacon.emittedAtMs > nowMs + LiveRadioPresenceBeacon.MAX_FUTURE_SKEW_MS) continue
            val trust = trustByUserId[beacon.userId]
            if (trust == null || !trust.isAllowedInLiveRadio) continue
            val prev = latestByUser[beacon.userId]
            if (prev == null || beacon.emittedAtMs >= prev.emittedAtMs) {
                latestByUser[beacon.userId] = beacon
            }
        }

        val queueById = threadMusicQueue.associateBy { it.itemId }
        val active = ArrayList<ActiveRadioListener>()
        for (beacon in latestByUser.values) {
            val expiresAt = beacon.emittedAtMs + beacon.ttlMs
            if (!beacon.isListening || !beacon.inThreadRadio || nowMs >= expiresAt) continue
            val matchedItem = resolveMatchingQueueItem(beacon, threadMusicQueue, queueById)
            active.add(
                ActiveRadioListener(
                    userId = beacon.userId,
                    displayName = beacon.displayName,
                    resolvedQueueItemId = matchedItem?.itemId,
                    trackTitle = beacon.trackTitle ?: matchedItem?.e2eeMetadata?.title,
                    artistName = beacon.artistName ?: matchedItem?.e2eeMetadata?.artist,
                    emittedAtMs = beacon.emittedAtMs,
                    expiresAtMs = expiresAt,
                )
            )
        }

        active.sortWith(
            compareByDescending<ActiveRadioListener> { it.emittedAtMs }
                .thenBy(ThreadMediaQueueEngine.UNICODE_SCALAR_ORDER) { it.userId }
        )

        val avatars = LinkedHashMap<String, MutableList<ActiveRadioListener>>()
        for (listener in active) {
            val itemId = listener.resolvedQueueItemId ?: continue
            avatars.getOrPut(itemId) { ArrayList() }.add(listener)
        }

        val lead = active.firstOrNull()
        val count = active.size
        val pillText =
            when {
                count == 0 || lead == null -> null
                lead.trackTitle != null ->
                    "$count listening · ${lead.displayName} is on ${lead.trackTitle}"
                else -> "$count listening · ${lead.displayName}"
            }

        return LiveRadioPresenceState(
            activeListeners = active,
            activeCount = count,
            leadListenerName = lead?.displayName,
            leadTrackTitle = lead?.trackTitle,
            calmPillText = pillText,
            avatarsByItemId = avatars,
        )
    }

    /** Resolves 1-tap `"Tune in here"` target at `positionMs = 0L` (strictly zero clock sync). */
    fun resolveTuneInTarget(
        presence: LiveRadioPresenceState,
        threadMusicQueue: List<MediaQueueItem>,
        nowMs: Long,
        preferredUserId: String? = null,
    ): TuneInTarget? {
        val validItemIds = threadMusicQueue.mapTo(HashSet()) { it.itemId }
        val candidate =
            if (preferredUserId != null) {
                presence.activeListeners.firstOrNull {
                    it.userId == preferredUserId && it.resolvedQueueItemId in validItemIds
                }
            } else {
                presence.activeListeners.firstOrNull { it.resolvedQueueItemId in validItemIds }
            }
        val itemId = candidate?.resolvedQueueItemId ?: return null
        return TuneInTarget(
            listenerUserId = candidate.userId,
            targetItemId = itemId,
            cursor = PlaybackCursor(itemId = itemId, positionMs = 0L, updatedAtMs = nowMs),
        )
    }

    private fun resolveMatchingQueueItem(
        beacon: LiveRadioPresenceBeacon,
        threadMusicQueue: List<MediaQueueItem>,
        queueById: Map<String, MediaQueueItem>,
    ): MediaQueueItem? {
        beacon.queueItemId?.let {
            queueById[it]?.let { direct ->
                return direct
            }
        }
        beacon.isrc?.let { normIsrc ->
            threadMusicQueue
                .lastOrNull {
                    CrossProviderTrackMatcher.normalizeIsrc(it.e2eeMetadata?.isrc) == normIsrc
                }
                ?.let {
                    return it
                }
        }
        if (beacon.provider != null && beacon.providerTrackId != null) {
            return threadMusicQueue.lastOrNull {
                it.link.provider == beacon.provider &&
                    it.link.providerTrackId == beacon.providerTrackId
            }
        }
        return null
    }
}
