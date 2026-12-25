package co.fallsoft.vipi.mediaradio

import co.fallsoft.vipi.chat.CollabWireObject
import kotlin.math.max

/**
 * Optional E2EE track metadata attached by the sender on-device (`Layer 0`).
 *
 * Receiver resolves lazily **on tap** (never on message receipt). Spotify-derived API metadata and
 * artwork are strictly transient and stripped from `.vipihistory` backups.
 */
data class E2eeTrackMetadata(
    val isrc: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val durationMs: Long? = null,
) {
    fun sanitized(): E2eeTrackMetadata {
        val cleanIsrc = CrossProviderTrackMatcher.normalizeIsrc(isrc)
        val cleanTitle = title?.let(CollabWireObject::sanitizeTitle)?.takeIf { it.isNotEmpty() }
        val cleanArtist = artist?.let(CollabWireObject::sanitizeTitle)?.takeIf { it.isNotEmpty() }
        val cleanDuration = durationMs?.takeIf { it in 1L..MAX_TRACK_DURATION_MS }
        return E2eeTrackMetadata(
            isrc = cleanIsrc,
            title = cleanTitle,
            artist = cleanArtist,
            durationMs = cleanDuration,
        )
    }

    val isEmpty: Boolean
        get() = isrc == null && title == null && artist == null && durationMs == null

    companion object {
        const val MAX_TRACK_DURATION_MS = 43_200_000L
    }
}

/**
 * Ephemeral in-memory Spotify API metadata/artwork entry (`Layer 0` & `Layer 3` Non-Streaming SDA).
 *
 * Never written to `.vipihistory` exports and expires after [SPOTIFY_TRANSIENT_TTL_MS].
 */
data class TransientSpotifyMetadata(
    val spotifyTrackId: String,
    val title: String?,
    val artist: String?,
    val artworkUrl: String?,
    val fetchedAtMs: Long,
) {
    fun isExpired(nowMs: Long): Boolean =
        nowMs < fetchedAtMs - MAX_CLOCK_SKEW_MS || nowMs >= fetchedAtMs + SPOTIFY_TRANSIENT_TTL_MS

    companion object {
        const val SPOTIFY_TRANSIENT_TTL_MS = 3_600_000L
        private const val MAX_CLOCK_SKEW_MS = 60_000L
    }
}

/**
 * Deterministic per-thread queue entry (`itemId == "$messageId:$trackIndex"`).
 *
 * [link] dictates [MediaQueueKind] (`music_queue` vs `youtube_queue`); YouTube links (including
 * `music.youtube.com`) never enter `music_queue`.
 */
data class MediaQueueItem(
    val itemId: String,
    val messageId: String,
    val trackIndex: Int,
    val createdAtMs: Long,
    val senderUserId: String,
    val link: ExtractedMediaLink,
    val e2eeMetadata: E2eeTrackMetadata? = null,
    val transientSpotifyMetadata: TransientSpotifyMetadata? = null,
) {
    /**
     * Scrubs all transient Spotify API metadata and artwork before `.vipihistory` persistence so
     * zero permanent Spotify catalog metadata or artwork is retained in backup archives.
     */
    fun scrubbedForHistoryBackup(): MediaQueueItem =
        copy(
            e2eeMetadata =
                if (link.provider == MediaLinkProvider.SPOTIFY) null
                else e2eeMetadata?.sanitized()?.takeUnless { it.isEmpty },
            transientSpotifyMetadata = null,
        )

    fun activeTransientSpotifyMetadata(nowMs: Long): TransientSpotifyMetadata? =
        transientSpotifyMetadata?.takeIf {
            !it.isExpired(nowMs)
        }

    companion object {
        fun formatItemId(messageId: String, trackIndex: Int): String = "$messageId:$trackIndex"
    }
}

/** Local per-thread playback cursor (`{ item_id, position_ms, updated_at }`). */
data class PlaybackCursor(
    val itemId: String,
    val positionMs: Long,
    val updatedAtMs: Long,
) {
    fun normalized(): PlaybackCursor = copy(positionMs = max(0L, positionMs))
}

/** Message input fed into [ThreadMediaQueueEngine] to derive deterministic per-thread queues. */
data class ThreadMessageMediaInput(
    val messageId: String,
    val createdAtMs: Long,
    val senderUserId: String,
    val bodyText: String,
    val metadataByTrackIndex: Map<Int, E2eeTrackMetadata> = emptyMap(),
    val transientSpotifyByTrackId: Map<String, TransientSpotifyMetadata> = emptyMap(),
    val isDeleted: Boolean = false,
)

/** Segregated per-thread `music_queue` and `youtube_queue` plus independent local cursors. */
data class ThreadMediaQueues(
    val threadId: String,
    val musicQueue: List<MediaQueueItem>,
    val youtubeQueue: List<MediaQueueItem>,
    val musicCursor: PlaybackCursor? = null,
    val youtubeCursor: PlaybackCursor? = null,
)

/** Result of `"Play from here"` cursor activation on a specific [MediaQueueKind]. */
data class PlayFromHereResult(
    val queues: ThreadMediaQueues,
    val cursor: PlaybackCursor,
    val activeSlice: List<MediaQueueItem>,
)

/**
 * Vault backup & `AccountDeletion` policy for Phase 6 Media Sequencing, Live Radio & Watch
 * Together.
 */
object MediaVaultPersistencePolicy {
    val HISTORY_BACKUP_STRIPPED_VAULT_KINDS: Set<String> =
        setOf(
            "media-music-queue",
            "media-youtube-queue",
            "media-playback-cursor",
            "spotify-transient-meta",
            "spotify-pkce-token",
            "live-radio-presence",
            "watch-together-anchor",
        )

    fun shouldStripVaultKindFromBackup(vaultKind: String): Boolean =
        vaultKind in HISTORY_BACKUP_STRIPPED_VAULT_KINDS
}

/** Account-scoped Phase 6 state container supporting atomic wipe on `AccountDeletion`. */
data class AccountMediaRadioState(
    val musicProvider: MusicProviderPreference = MusicProviderPreference.NONE,
    val threadsById: Map<String, ThreadMediaQueues> = emptyMap(),
    val hasSpotifyRefreshToken: Boolean = false,
    val vipiRadioPlaylistId: String? = null,
    val transientSpotifyCache: Map<String, TransientSpotifyMetadata> = emptyMap(),
    val crossProviderCache: Map<String, String> = emptyMap(),
    val activePresenceThreads: Set<String> = emptySet(),
    val activeWatchTogetherSessions: Set<String> = emptySet(),
) {
    val isCompletelyErased: Boolean
        get() =
            musicProvider == MusicProviderPreference.NONE &&
                threadsById.isEmpty() &&
                !hasSpotifyRefreshToken &&
                vipiRadioPlaylistId == null &&
                transientSpotifyCache.isEmpty() &&
                crossProviderCache.isEmpty() &&
                activePresenceThreads.isEmpty() &&
                activeWatchTogetherSessions.isEmpty()

    /**
     * Atomically erases all queues, cursors, PKCE credentials, transient caches, and sync state.
     */
    fun eraseForAccountDeletion(): AccountMediaRadioState = AccountMediaRadioState()
}

/**
 * Pure deterministic builder and cursor reducer for per-thread `music_queue` and `youtube_queue`.
 */
object ThreadMediaQueueEngine {
    internal val UNICODE_SCALAR_ORDER = Comparator<String> { a, b -> compareUnicodeScalars(a, b) }

    fun buildQueues(
        threadId: String,
        messages: List<ThreadMessageMediaInput>,
        existingMusicCursor: PlaybackCursor? = null,
        existingYoutubeCursor: PlaybackCursor? = null,
    ): ThreadMediaQueues {
        val prevMusicIds = messagesAllPossibleOrder(messages, MediaQueueKind.MUSIC)
        val prevYoutubeIds = messagesAllPossibleOrder(messages, MediaQueueKind.YOUTUBE)

        val dedupedMessages = LinkedHashMap<String, ThreadMessageMediaInput>()
        for (msg in messages) {
            val cleanId = msg.messageId.trim()
            if (cleanId.isEmpty()) continue
            val existing = dedupedMessages[cleanId]
            if (existing == null || msg.isDeleted) {
                dedupedMessages[cleanId] = msg.copy(messageId = cleanId)
            }
        }

        val sortedMessages =
            dedupedMessages.values
                .filter { !it.isDeleted }
                .sortedWith(
                    compareBy<ThreadMessageMediaInput> { it.createdAtMs }
                        .thenBy(UNICODE_SCALAR_ORDER) { it.messageId }
                )

        val musicItems = ArrayList<MediaQueueItem>()
        val youtubeItems = ArrayList<MediaQueueItem>()

        for (msg in sortedMessages) {
            val links = MediaLinkExtractor.extractAllFromMessage(msg.bodyText)
            for ((trackIdx, link) in links.withIndex()) {
                val itemId = MediaQueueItem.formatItemId(msg.messageId, trackIdx)
                val sanitizedMeta =
                    msg.metadataByTrackIndex[trackIdx]?.sanitized()?.takeUnless { it.isEmpty }
                val transientSpotify =
                    if (link.provider == MediaLinkProvider.SPOTIFY) {
                        msg.transientSpotifyByTrackId[link.providerTrackId]
                    } else {
                        null
                    }
                val item =
                    MediaQueueItem(
                        itemId = itemId,
                        messageId = msg.messageId,
                        trackIndex = trackIdx,
                        createdAtMs = msg.createdAtMs,
                        senderUserId = msg.senderUserId,
                        link = link,
                        e2eeMetadata = sanitizedMeta,
                        transientSpotifyMetadata = transientSpotify,
                    )
                when (link.queueKind) {
                    MediaQueueKind.MUSIC -> musicItems.add(item)
                    MediaQueueKind.YOUTUBE -> youtubeItems.add(item)
                }
            }
        }

        return ThreadMediaQueues(
            threadId = threadId,
            musicQueue = musicItems,
            youtubeQueue = youtubeItems,
            musicCursor = reconcileCursor(existingMusicCursor, musicItems, prevMusicIds),
            youtubeCursor = reconcileCursor(existingYoutubeCursor, youtubeItems, prevYoutubeIds),
        )
    }

    /**
     * Activates `"Play from here"` for [targetItemId] inside [queueKind], refusing cross-queue
     * cursor contamination (`YouTube` item IDs are rejected for `music_queue` and vice versa).
     */
    fun playFromHere(
        queues: ThreadMediaQueues,
        queueKind: MediaQueueKind,
        targetItemId: String,
        startPositionMs: Long = 0L,
        nowMs: Long,
    ): PlayFromHereResult? {
        val targetList =
            when (queueKind) {
                MediaQueueKind.MUSIC -> queues.musicQueue
                MediaQueueKind.YOUTUBE -> queues.youtubeQueue
            }
        val idx = targetList.indexOfFirst { it.itemId == targetItemId }
        if (idx < 0) return null

        val cursor =
            PlaybackCursor(
                itemId = targetItemId,
                positionMs = max(0L, startPositionMs),
                updatedAtMs = nowMs,
            )
        val updated =
            when (queueKind) {
                MediaQueueKind.MUSIC -> queues.copy(musicCursor = cursor)
                MediaQueueKind.YOUTUBE -> queues.copy(youtubeCursor = cursor)
            }
        return PlayFromHereResult(
            queues = updated,
            cursor = cursor,
            activeSlice = targetList.subList(idx, targetList.size),
        )
    }

    private fun messagesAllPossibleOrder(
        messages: List<ThreadMessageMediaInput>,
        kind: MediaQueueKind,
    ): List<String> {
        val seen = LinkedHashMap<String, ThreadMessageMediaInput>()
        for (msg in messages) {
            val cleanId = msg.messageId.trim()
            if (cleanId.isNotEmpty() && cleanId !in seen) {
                seen[cleanId] = msg.copy(messageId = cleanId)
            }
        }
        val sorted =
            seen.values.sortedWith(
                compareBy<ThreadMessageMediaInput> { it.createdAtMs }
                    .thenBy(UNICODE_SCALAR_ORDER) { it.messageId }
            )
        val ids = ArrayList<String>()
        for (msg in sorted) {
            val links = MediaLinkExtractor.extractAllFromMessage(msg.bodyText)
            for ((trackIdx, link) in links.withIndex()) {
                if (link.queueKind == kind) {
                    ids.add(MediaQueueItem.formatItemId(msg.messageId, trackIdx))
                }
            }
        }
        return ids
    }

    private fun reconcileCursor(
        existing: PlaybackCursor?,
        liveQueue: List<MediaQueueItem>,
        historicalOrderIds: List<String>,
    ): PlaybackCursor? {
        if (existing == null || liveQueue.isEmpty()) return null
        if (liveQueue.any { it.itemId == existing.itemId }) {
            return existing.normalized()
        }
        val liveSet = liveQueue.mapTo(HashSet()) { it.itemId }
        val oldIdx = historicalOrderIds.indexOf(existing.itemId)
        if (oldIdx >= 0) {
            for (i in (oldIdx + 1) until historicalOrderIds.size) {
                val candidateId = historicalOrderIds[i]
                if (candidateId in liveSet) {
                    return PlaybackCursor(
                        itemId = candidateId,
                        positionMs = 0L,
                        updatedAtMs = existing.updatedAtMs,
                    )
                }
            }
        }
        return PlaybackCursor(
            itemId = liveQueue.first().itemId,
            positionMs = 0L,
            updatedAtMs = existing.updatedAtMs,
        )
    }

    internal fun compareUnicodeScalars(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val cpA = a.codePointAt(i)
            val cpB = b.codePointAt(j)
            if (cpA != cpB) return cpA.compareTo(cpB)
            i += Character.charCount(cpA)
            j += Character.charCount(cpB)
        }
        return (a.length - i).compareTo(b.length - j)
    }
}
