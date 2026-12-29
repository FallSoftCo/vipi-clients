package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.parseCanonicalUuid
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Decrypted Floor `+1` broadcast record authenticated via Signal `SenderKeyStore`. */
data class DecryptedBroadcastRecord(
    val authenticatedSenderId: String,
    val senderDisplayName: String,
    val senderAvatarRef: String? = null,
    val senderMirrorPoseId: String? = null,
    val envelope: BroadcastInnerEnvelope,
    val receivedAtMs: Long,
    val isSeen: Boolean = false,
)

/**
 * Cross-timezone greeting evaluation produced from `PeerTimezoneStore` (`>= 2h` delta, `<= 6h`
 * age).
 */
data class CrossTimezoneRitualBridge(
    val isBridgedAbroad: Boolean,
    val isTimezoneShared: Boolean,
    val peerZoneId: String?,
    val offsetDeltaSeconds: Int,
    val peerHour24: Int?,
    val peerMinute: Int?,
    val recommendedReciprocationKind: GreetingRitualKind,
)

/** Single friend greeting folded inside a calm [BroadcastDeckCard.RitualClusterCard]. */
data class RitualClusterEntry(
    val broadcastId: String,
    val senderId: String,
    val senderDisplayName: String,
    val senderAvatarRef: String?,
    val ritualKind: GreetingRitualKind,
    val sceneId: String,
    val mirrorPoseId: String?,
    val note: String?,
    val sentAtMs: Long,
    val expiresAtMs: Long,
    val isSeen: Boolean,
    val crossTimezoneBridge: CrossTimezoneRitualBridge,
)

/** Chronological horizontal card deck item on Floor `+1 Broadcasts`. */
sealed interface BroadcastDeckCard {
    val cardId: String
    val anchorSentAtMs: Long

    data class MomentCard(
        val record: DecryptedBroadcastRecord,
        val moment: BroadcastInnerContent.CircleMoment,
    ) : BroadcastDeckCard {
        override val cardId: String = record.envelope.broadcastId
        override val anchorSentAtMs: Long = record.envelope.sentAtMs
    }

    data class VoicePostcardCard(
        val record: DecryptedBroadcastRecord,
        val postcard: BroadcastInnerContent.VoicePostcard,
    ) : BroadcastDeckCard {
        override val cardId: String = record.envelope.broadcastId
        override val anchorSentAtMs: Long = record.envelope.sentAtMs
    }

    data class StatusNoteCard(
        val record: DecryptedBroadcastRecord,
        val statusNote: BroadcastInnerContent.StatusNote,
    ) : BroadcastDeckCard {
        override val cardId: String = record.envelope.broadcastId
        override val anchorSentAtMs: Long = record.envelope.sentAtMs
    }

    data class RitualClusterCard(
        val window: GreetingRitualKind,
        val entries: List<RitualClusterEntry>,
    ) : BroadcastDeckCard {
        override val cardId: String = "00_ritual_cluster_${window.wireName}"
        override val anchorSentAtMs: Long = entries.minOf { it.sentAtMs }
        val totalCount: Int = entries.size
        val abroadCount: Int = entries.count { it.crossTimezoneBridge.isBridgedAbroad }
        val unseenCount: Int = entries.count { !it.isSeen }
    }

    data class SundayDigestCard(
        val record: DecryptedBroadcastRecord,
        val digest: BroadcastInnerContent.SundayDigest,
    ) : BroadcastDeckCard {
        override val cardId: String = record.envelope.broadcastId
        override val anchorSentAtMs: Long = record.envelope.sentAtMs
    }
}

/** Freshness band for Floor `+0.5 Horizon` thought-bubble cluster preview. */
enum class BroadcastFreshnessBand(val wireName: String) {
    EMPTY("empty"),
    FRESH("fresh"),
    WARM("warm"),
    QUIET("quiet"),
}

/** Sender orb summary (`max 3`) inside Floor `+0.5 Horizon` thought-bubble cluster. */
data class HorizonSenderOrb(
    val senderId: String,
    val displayName: String,
    val avatarRef: String?,
    val mirrorPoseId: String?,
    val latestBroadcastType: String,
    val latestSentAtMs: Long,
    val hasUnseen: Boolean,
)

/** Visual-first preview summary for Floor `+0.5 Horizon` thought-bubble cluster. */
data class HorizonBroadcastPreview(
    val count: Int,
    val rawItemCount: Int,
    val unseenCount: Int,
    val freshnessBand: BroadcastFreshnessBand,
    val topSenderOrbs: List<HorizonSenderOrb>,
)

/** Complete Floor `+1` chronological horizontal deck + `+0.5` Horizon cluster summary. */
data class BroadcastDeckResult(
    val activeRitualWindow: ActiveRitualWindow,
    val cards: List<BroadcastDeckCard>,
    val horizonPreview: HorizonBroadcastPreview,
)

/**
 * Opt-in, non-coercive cumulative ritual keepsake counter (`ritual-keepsake`).
 *
 * Counts cumulative shared rituals per friend and unlocks local stamps at `[10, 30, 100, 365]`.
 * Never resets to zero on skipped days and tracks nothing when `optedIn == false`.
 */
data class RitualKeepsakeLedger(
    val optedIn: Boolean = false,
    val countsByPeer: Map<String, Map<GreetingRitualKind, Int>> = emptyMap(),
    val seenBroadcastIdsByPeer: Map<String, Set<String>> = emptyMap(),
) {
    fun recordRitual(
        peerId: String,
        broadcastId: String,
        kind: GreetingRitualKind,
    ): RitualKeepsakeLedger {
        if (!optedIn || peerId.isBlank() || broadcastId.isBlank()) return this
        val seenForPeer = seenBroadcastIdsByPeer[peerId].orEmpty()
        if (broadcastId in seenForPeer) return this
        val prevKindCounts = countsByPeer[peerId].orEmpty()
        val updatedKindCounts = prevKindCounts + (kind to ((prevKindCounts[kind] ?: 0) + 1))
        return copy(
            countsByPeer = countsByPeer + (peerId to updatedKindCounts),
            seenBroadcastIdsByPeer =
                seenBroadcastIdsByPeer + (peerId to (seenForPeer + broadcastId)),
        )
    }

    fun cumulativeCount(peerId: String, kind: GreetingRitualKind? = null): Int {
        if (!optedIn) return 0
        val peerMap = countsByPeer[peerId] ?: return 0
        return if (kind != null) peerMap[kind] ?: 0 else peerMap.values.sum()
    }

    fun unlockedMilestones(peerId: String): List<Int> {
        val total = cumulativeCount(peerId)
        return BroadcastsPolicy.RITUAL_MILESTONES.filter { total >= it }
    }

    fun wipePeer(peerId: String): RitualKeepsakeLedger =
        copy(
            countsByPeer = countsByPeer - peerId,
            seenBroadcastIdsByPeer = seenBroadcastIdsByPeer - peerId,
        )

    fun wipeAll(): RitualKeepsakeLedger = RitualKeepsakeLedger(optedIn = false)
}

/**
 * Pure engine building Floor `+1` chronological horizontal broadcast card decks, Morning/Goodnight
 * time-window dissolution & `PeerTimezoneStore` cross-TZ bridges, `<= 8,192 B` private 1:1 DM reply
 * stubs, and zero-vault-key widget snapshots.
 */
object BroadcastsDeckEngine {
    /**
     * Evaluates the local civil ritual window:
     * - `05:00–11:30` (`300 until 690`) -> [ActiveRitualWindow.MORNING]
     * - `20:00–02:00` (`>= 1200 || < 120`) -> [ActiveRitualWindow.GOODNIGHT]
     * - `11:30–20:00` (`690 until 1200`) and `02:00–05:00` (`120 until 300`) ->
     *   [ActiveRitualWindow.DISSOLVED]
     */
    fun activeRitualWindowForMinuteOfDay(minuteOfDay: Int): ActiveRitualWindow {
        val mod = ((minuteOfDay % 1_440) + 1_440) % 1_440
        return when {
            mod in BroadcastsPolicy.MORNING_START_MIN until BroadcastsPolicy.MORNING_END_MIN ->
                ActiveRitualWindow.MORNING
            mod >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
                mod < BroadcastsPolicy.GOODNIGHT_END_MIN -> ActiveRitualWindow.GOODNIGHT
            else -> ActiveRitualWindow.DISSOLVED
        }
    }

    fun activeRitualWindow(nowMs: Long, localZoneId: String): ActiveRitualWindow {
        val zone =
            PeerTimezoneHint.normalizeZoneId(localZoneId)?.let(ZoneId::of) ?: ZoneId.of("UTC")
        val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        return activeRitualWindowForMinuteOfDay(zdt.hour * 60 + zdt.minute)
    }

    /**
     * Evaluates `PeerTimezoneStore` cross-TZ greeting bridge (`|Δoffset| >= 2h`, `age <= 6h`). When
     * the peer opted out (`tz == null`), never exposes `peerZoneId` and falls back cleanly.
     */
    fun evaluateCrossTimezoneBridge(
        ritualKind: GreetingRitualKind,
        sentAtMs: Long,
        nowMs: Long,
        localZoneId: String,
        peerHint: PeerTimezoneHint?,
    ): CrossTimezoneRitualBridge {
        val cleanPeerTz = peerHint?.tz?.let(PeerTimezoneHint::normalizeZoneId)
        if (cleanPeerTz == null) {
            return CrossTimezoneRitualBridge(
                isBridgedAbroad = false,
                isTimezoneShared = false,
                peerZoneId = null,
                offsetDeltaSeconds = 0,
                peerHour24 = null,
                peerMinute = null,
                recommendedReciprocationKind = ritualKind,
            )
        }
        val localZone =
            PeerTimezoneHint.normalizeZoneId(localZoneId)?.let(ZoneId::of) ?: ZoneId.of("UTC")
        val peerZone = ZoneId.of(cleanPeerTz)
        val nowInstant = Instant.ofEpochMilli(nowMs)
        val peerOffset = peerZone.rules.getOffset(nowInstant).totalSeconds
        val localOffset = localZone.rules.getOffset(nowInstant).totalSeconds
        val delta = abs(peerOffset - localOffset)
        val peerNow = nowInstant.atZone(peerZone)
        val ageMs = nowMs - sentAtMs
        val isFreshCrossTz =
            delta >= BroadcastsPolicy.CROSS_TZ_MIN_DELTA_SECONDS &&
                ageMs in 0L..BroadcastsPolicy.CROSS_TZ_MAX_AGE_MS
        val recommended =
            if (delta >= BroadcastsPolicy.CROSS_TZ_MIN_DELTA_SECONDS) {
                if (peerNow.hour in 5..17) GreetingRitualKind.MORNING
                else GreetingRitualKind.GOODNIGHT
            } else {
                ritualKind
            }
        return CrossTimezoneRitualBridge(
            isBridgedAbroad = isFreshCrossTz,
            isTimezoneShared = true,
            peerZoneId = peerZone.id,
            offsetDeltaSeconds = delta,
            peerHour24 = peerNow.hour,
            peerMinute = peerNow.minute,
            recommendedReciprocationKind = recommended,
        )
    }

    /**
     * Builds the chronological horizontal `+1 Broadcasts` deck and `+0.5 Horizon` preview summary:
     * 1. Drops expired items (`nowMs >= expiresAtMs`), blocked peers, and untrusted peers.
     * 2. Dissolves all `GreetingRitual` cards cleanly during `11:30–20:00` and `02:00–05:00`, or
     *    groups active same-window + fresh cross-TZ bridged greetings into 1 `RitualClusterCard`.
     * 3. Orders cards chronologically (`anchorSentAtMs ASC, cardId ASC`) and computes top 3 orbs.
     */
    fun buildBroadcastDeck(
        records: List<DecryptedBroadcastRecord>,
        nowMs: Long,
        localZoneId: String,
        blockedPeerIds: Set<String> = emptySet(),
        untrustedPeerIds: Set<String> = emptySet(),
        peerTimezoneHints: Map<String, PeerTimezoneHint> = emptyMap(),
        selfUserId: String? = null,
    ): BroadcastDeckResult {
        val window = activeRitualWindow(nowMs, localZoneId)
        val seenIds = HashSet<String>()
        val nonRitualCards = ArrayList<BroadcastDeckCard>()
        val visibleRecordsForPreview = ArrayList<DecryptedBroadcastRecord>()
        val ritualBySender =
            LinkedHashMap<String, Pair<DecryptedBroadcastRecord, RitualClusterEntry>>()

        for (rec in records) {
            if (nowMs >= rec.envelope.expiresAtMs) continue
            if (rec.authenticatedSenderId in blockedPeerIds) continue
            if (rec.authenticatedSenderId in untrustedPeerIds) continue
            if (BroadcastsInnerCodec.validateEnvelope(rec.envelope) is BroadcastCodecResult.Err) {
                continue
            }
            if (!seenIds.add(rec.envelope.broadcastId)) continue

            when (val content = rec.envelope.content) {
                is BroadcastInnerContent.CircleMoment -> {
                    nonRitualCards.add(BroadcastDeckCard.MomentCard(rec, content))
                    visibleRecordsForPreview.add(rec)
                }
                is BroadcastInnerContent.VoicePostcard -> {
                    nonRitualCards.add(BroadcastDeckCard.VoicePostcardCard(rec, content))
                    visibleRecordsForPreview.add(rec)
                }
                is BroadcastInnerContent.StatusNote -> {
                    nonRitualCards.add(BroadcastDeckCard.StatusNoteCard(rec, content))
                    visibleRecordsForPreview.add(rec)
                }
                is BroadcastInnerContent.SundayDigest -> {
                    nonRitualCards.add(BroadcastDeckCard.SundayDigestCard(rec, content))
                    visibleRecordsForPreview.add(rec)
                }
                is BroadcastInnerContent.GreetingRitual -> {
                    val activeKind = window.matchingKind ?: continue
                    val bridge =
                        evaluateCrossTimezoneBridge(
                            ritualKind = content.ritualKind,
                            sentAtMs = rec.envelope.sentAtMs,
                            nowMs = nowMs,
                            localZoneId = localZoneId,
                            peerHint = peerTimezoneHints[rec.authenticatedSenderId],
                        )
                    val isEligible = content.ritualKind == activeKind || bridge.isBridgedAbroad
                    if (!isEligible) continue
                    val entry =
                        RitualClusterEntry(
                            broadcastId = rec.envelope.broadcastId,
                            senderId = rec.authenticatedSenderId,
                            senderDisplayName =
                                BroadcastGraphemes.truncate(
                                    BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
                                    32,
                                ),
                            senderAvatarRef = rec.senderAvatarRef,
                            ritualKind = content.ritualKind,
                            sceneId = content.sceneId,
                            mirrorPoseId = content.mirrorPoseId ?: rec.senderMirrorPoseId,
                            note = content.note,
                            sentAtMs = rec.envelope.sentAtMs,
                            expiresAtMs = rec.envelope.expiresAtMs,
                            isSeen = rec.isSeen,
                            crossTimezoneBridge = bridge,
                        )
                    val existing = ritualBySender[rec.authenticatedSenderId]
                    if (
                        existing == null ||
                            rec.envelope.sentAtMs > existing.second.sentAtMs ||
                            (rec.envelope.sentAtMs == existing.second.sentAtMs &&
                                rec.envelope.broadcastId < existing.second.broadcastId)
                    ) {
                        ritualBySender[rec.authenticatedSenderId] = rec to entry
                    }
                }
            }
        }

        val allCards = ArrayList<BroadcastDeckCard>(nonRitualCards.size + 1)
        allCards.addAll(nonRitualCards)
        val activeKind = window.matchingKind
        if (activeKind != null && ritualBySender.isNotEmpty()) {
            val sortedEntries =
                ritualBySender.values
                    .map { it.second }
                    .sortedWith(compareBy({ it.sentAtMs }, { it.broadcastId }))
            allCards.add(BroadcastDeckCard.RitualClusterCard(activeKind, sortedEntries))
            ritualBySender.values.forEach { visibleRecordsForPreview.add(it.first) }
        }

        allCards.sortWith(compareBy({ it.anchorSentAtMs }, { it.cardId }))
        val preview = buildHorizonPreview(allCards, visibleRecordsForPreview, nowMs, selfUserId)
        return BroadcastDeckResult(
            activeRitualWindow = window,
            cards = allCards,
            horizonPreview = preview,
        )
    }

    private fun buildHorizonPreview(
        cards: List<BroadcastDeckCard>,
        visibleRecords: List<DecryptedBroadcastRecord>,
        nowMs: Long,
        selfUserId: String?,
    ): HorizonBroadcastPreview {
        if (cards.isEmpty() || visibleRecords.isEmpty()) {
            return HorizonBroadcastPreview(
                count = 0,
                rawItemCount = 0,
                unseenCount = 0,
                freshnessBand = BroadcastFreshnessBand.EMPTY,
                topSenderOrbs = emptyList(),
            )
        }
        val latestSentAt = visibleRecords.maxOf { it.envelope.sentAtMs }
        val newestAge = (nowMs - latestSentAt).coerceAtLeast(0L)
        val freshness =
            when {
                newestAge < BroadcastsPolicy.HORIZON_FRESH_MAX_AGE_MS ->
                    BroadcastFreshnessBand.FRESH
                newestAge < BroadcastsPolicy.HORIZON_WARM_MAX_AGE_MS -> BroadcastFreshnessBand.WARM
                else -> BroadcastFreshnessBand.QUIET
            }
        val orbsBySender = LinkedHashMap<String, HorizonSenderOrb>()
        val sortedByNewest =
            visibleRecords.sortedWith(
                compareByDescending<DecryptedBroadcastRecord> { it.envelope.sentAtMs }
                    .thenBy { it.authenticatedSenderId }
                    .thenBy { it.envelope.broadcastId }
            )
        for (rec in sortedByNewest) {
            if (selfUserId != null && rec.authenticatedSenderId == selfUserId) continue
            if (rec.envelope.content is BroadcastInnerContent.SundayDigest) continue
            val pose =
                (rec.envelope.content as? BroadcastInnerContent.GreetingRitual)?.mirrorPoseId
                    ?: rec.senderMirrorPoseId
            val prev = orbsBySender[rec.authenticatedSenderId]
            if (prev == null) {
                orbsBySender[rec.authenticatedSenderId] =
                    HorizonSenderOrb(
                        senderId = rec.authenticatedSenderId,
                        displayName =
                            BroadcastGraphemes.truncate(
                                BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
                                32,
                            ),
                        avatarRef = rec.senderAvatarRef,
                        mirrorPoseId = pose,
                        latestBroadcastType = rec.envelope.content.wireType,
                        latestSentAtMs = rec.envelope.sentAtMs,
                        hasUnseen = !rec.isSeen,
                    )
            } else if (!rec.isSeen && !prev.hasUnseen) {
                orbsBySender[rec.authenticatedSenderId] = prev.copy(hasUnseen = true)
            }
        }
        val topOrbs = orbsBySender.values.take(BroadcastsPolicy.HORIZON_TOP_ORB_LIMIT)
        return HorizonBroadcastPreview(
            count = cards.size,
            rawItemCount = visibleRecords.size,
            unseenCount = visibleRecords.count { !it.isSeen },
            freshnessBand = freshness,
            topSenderOrbs = topOrbs,
        )
    }

    /**
     * Generates a private 1:1 E2EE DM reply stub (`<= 8,192` UTF-8 bytes, zero public comments!)
     * referencing an active peer broadcast card.
     */
    fun buildPrivateDmReplyStub(
        record: DecryptedBroadcastRecord,
        selfUserId: String,
        replyText: String,
        nowMs: Long,
        thumbnailPreviewBytes: ByteArray? = null,
    ): BroadcastCodecResult<BroadcastDmReplyStub> {
        if (record.authenticatedSenderId.isBlank() || selfUserId.isBlank()) {
            return BroadcastCodecResult.Err("invalid_peer_id")
        }
        if (record.authenticatedSenderId == selfUserId) {
            return BroadcastCodecResult.Err("self_reply_not_allowed")
        }
        if (nowMs >= record.envelope.expiresAtMs) {
            return BroadcastCodecResult.Err("broadcast_expired")
        }
        if (BroadcastsInnerCodec.validateEnvelope(record.envelope) is BroadcastCodecResult.Err) {
            return BroadcastCodecResult.Err("invalid_broadcast_envelope")
        }
        val cleanReply = BroadcastGraphemes.sanitizeSingleLine(replyText)
        if (cleanReply.isEmpty()) return BroadcastCodecResult.Err("empty_reply_text")

        val (snippet, blobId) =
            when (val c = record.envelope.content) {
                is BroadcastInnerContent.CircleMoment ->
                    BroadcastGraphemes.truncate(c.caption ?: "Circle photo", 120) to c.mediaBlobId
                is BroadcastInnerContent.VoicePostcard -> {
                    val roundedSec = ((c.durationMs + 500L) / 1_000L).coerceAtLeast(1L)
                    BroadcastGraphemes.truncate(
                        c.transcriptHint ?: "Voice postcard (${roundedSec}s)",
                        120,
                    ) to c.mediaBlobId
                }
                is BroadcastInnerContent.StatusNote ->
                    BroadcastGraphemes.truncate(c.text, 120) to null
                is BroadcastInnerContent.GreetingRitual ->
                    BroadcastGraphemes.truncate(
                        c.note ?: "Greeting (${c.ritualKind.wireName})",
                        120,
                    ) to null
                is BroadcastInnerContent.SundayDigest ->
                    return BroadcastCodecResult.Err("digest_not_replyable")
            }

        val thumbB64 = thumbnailPreviewBytes?.let(BroadcastsPolicy::encodeBase64)
        val stub =
            BroadcastDmReplyStub(
                version = BroadcastsPolicy.SCHEMA_VERSION,
                broadcastId = record.envelope.broadcastId,
                recipientPeerId = record.authenticatedSenderId,
                broadcastType = record.envelope.content.wireType,
                previewSnippet = snippet,
                mediaBlobId = blobId,
                thumbnailBase64 = thumbB64,
                broadcastSentAtMs = record.envelope.sentAtMs,
                broadcastExpiresAtMs = record.envelope.expiresAtMs,
                replyText = cleanReply,
                createdAtMs = nowMs,
            )
        if (stub.utf8ByteLength > BroadcastsPolicy.MAX_DM_REPLY_STUB_BYTES) {
            return BroadcastCodecResult.Err("dm_reply_stub_too_large")
        }
        return BroadcastCodecResult.Ok(stub)
    }

    fun decodePrivateDmReplyStub(rawJson: String): BroadcastCodecResult<BroadcastDmReplyStub> {
        if (rawJson.toByteArray(Charsets.UTF_8).size > BroadcastsPolicy.MAX_DM_REPLY_STUB_BYTES) {
            return BroadcastCodecResult.Err("dm_reply_stub_too_large")
        }
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        if (obj.entries["version"]?.strictInt() != BroadcastsPolicy.SCHEMA_VERSION) {
            return BroadcastCodecResult.Err("unsupported_stub_version")
        }
        if (obj.entries["target_thread_kind"]?.strictString() != "direct_1to1") {
            return BroadcastCodecResult.Err("public_broadcast_comments_forbidden")
        }
        if (obj.entries["allows_public_comments"]?.strictBool() != false) {
            return BroadcastCodecResult.Err("public_broadcast_comments_forbidden")
        }
        val bidRaw =
            obj.entries["broadcast_id"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val bid =
            parseCanonicalUuid(bidRaw)?.toString()
                ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
        val peerId =
            obj.entries["recipient_peer_id"]?.strictString()?.takeIf { it.isNotBlank() }
                ?: return BroadcastCodecResult.Err("invalid_peer_id")
        val bType =
            obj.entries["broadcast_type"]?.strictString()?.takeIf {
                it in setOf("circle_moment", "voice_postcard", "status_note", "greeting_ritual")
            } ?: return BroadcastCodecResult.Err("invalid_broadcast_type")
        val snippet =
            obj.entries["preview_snippet"]?.strictString()
                ?: return BroadcastCodecResult.Err("invalid_preview_snippet")
        val mediaId =
            when (val m = obj.entries["media_blob_id"]) {
                null,
                BroadcastJson.Null -> null
                else ->
                    m.strictString()?.let { parseCanonicalUuid(it)?.toString() }
                        ?: return BroadcastCodecResult.Err("invalid_media_blob_id")
            }
        val thumbB64 =
            when (val t = obj.entries["thumbnail_base64"]) {
                null,
                BroadcastJson.Null -> null
                else -> {
                    val s = t.strictString() ?: return BroadcastCodecResult.Err("invalid_thumbnail")
                    if (BroadcastsPolicy.decodeStrictBase64(s) == null) {
                        return BroadcastCodecResult.Err("invalid_thumbnail")
                    }
                    s
                }
            }
        val sentAt =
            obj.entries["broadcast_sent_at_ms"]?.strictLong()?.takeIf { it > 0L }
                ?: return BroadcastCodecResult.Err("invalid_sent_at")
        val expAt =
            obj.entries["broadcast_expires_at_ms"]?.strictLong()?.takeIf { it > sentAt }
                ?: return BroadcastCodecResult.Err("invalid_inner_expiry")
        val replyText =
            obj.entries["reply_text"]
                ?.strictString()
                ?.let(BroadcastGraphemes::sanitizeSingleLine)
                ?.takeIf { it.isNotEmpty() } ?: return BroadcastCodecResult.Err("empty_reply_text")
        val createdAt =
            obj.entries["created_at_ms"]?.strictLong()?.takeIf { it > 0L }
                ?: return BroadcastCodecResult.Err("invalid_created_at")
        return BroadcastCodecResult.Ok(
            BroadcastDmReplyStub(
                version = BroadcastsPolicy.SCHEMA_VERSION,
                broadcastId = bid,
                recipientPeerId = peerId,
                broadcastType = bType,
                previewSnippet = BroadcastGraphemes.truncate(snippet, 120),
                mediaBlobId = mediaId,
                thumbnailBase64 = thumbB64,
                broadcastSentAtMs = sentAt,
                broadcastExpiresAtMs = expAt,
                replyText = replyText,
                createdAtMs = createdAt,
            )
        )
    }

    /**
     * Builds a sanitized, zero-vault-key [WidgetBroadcastSnapshot] for App Group / Glance widgets.
     */
    fun buildWidgetBroadcastSnapshot(
        records: List<DecryptedBroadcastRecord>,
        nowMs: Long,
        blockedPeerIds: Set<String> = emptySet(),
        untrustedPeerIds: Set<String> = emptySet(),
        maxItems: Int = BroadcastsPolicy.DEFAULT_WIDGET_ITEMS,
    ): WidgetBroadcastSnapshot {
        val clampedMax = maxItems.coerceIn(1, BroadcastsPolicy.MAX_WIDGET_ITEMS)
        val seenIds = HashSet<String>()
        val candidates = ArrayList<WidgetBroadcastItem>()
        for (rec in records) {
            if (nowMs >= rec.envelope.expiresAtMs) continue
            if (rec.authenticatedSenderId in blockedPeerIds) continue
            if (rec.authenticatedSenderId in untrustedPeerIds) continue
            if (BroadcastsInnerCodec.validateEnvelope(rec.envelope) is BroadcastCodecResult.Err) {
                continue
            }
            if (!seenIds.add(rec.envelope.broadcastId)) continue
            val item = toWidgetItemOrNull(rec) ?: continue
            candidates.add(item)
        }
        val selected =
            candidates
                .sortedWith(
                    compareByDescending<WidgetBroadcastItem> { it.sentAtMs }
                        .thenBy { it.broadcastId }
                )
                .take(clampedMax)
        return WidgetBroadcastSnapshot(
            version = BroadcastsPolicy.SCHEMA_VERSION,
            generatedAtMs = nowMs,
            nextExpiryAtMs = selected.minOfOrNull { it.expiresAtMs },
            items = selected,
        )
    }

    private fun toWidgetItemOrNull(rec: DecryptedBroadcastRecord): WidgetBroadcastItem? {
        val safeName =
            BroadcastGraphemes.truncate(
                    BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
                    32,
                )
                .ifEmpty { "Friend" }
        return when (val c = rec.envelope.content) {
            is BroadcastInnerContent.CircleMoment ->
                WidgetBroadcastItem(
                    broadcastId = rec.envelope.broadcastId,
                    senderDisplayName = safeName,
                    broadcastType = c.wireType,
                    captionPreview =
                        c.caption?.let {
                            BroadcastGraphemes.truncate(
                                it,
                                BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES,
                            )
                        },
                    sanitizedThumbnailFile =
                        BroadcastsInnerCodec.sanitizeThumbnailFilename(c.thumbnailRef),
                    sentAtMs = rec.envelope.sentAtMs,
                    expiresAtMs = rec.envelope.expiresAtMs,
                )
            is BroadcastInnerContent.StatusNote ->
                WidgetBroadcastItem(
                    broadcastId = rec.envelope.broadcastId,
                    senderDisplayName = safeName,
                    broadcastType = c.wireType,
                    captionPreview =
                        BroadcastGraphemes.truncate(
                            c.text,
                            BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES,
                        ),
                    sanitizedThumbnailFile = null,
                    sentAtMs = rec.envelope.sentAtMs,
                    expiresAtMs = rec.envelope.expiresAtMs,
                )
            is BroadcastInnerContent.VoicePostcard,
            is BroadcastInnerContent.GreetingRitual,
            is BroadcastInnerContent.SundayDigest -> null
        }
    }

    fun decodeWidgetBroadcastSnapshot(
        rawJson: String,
        nowMs: Long,
    ): BroadcastCodecResult<WidgetBroadcastSnapshot> {
        val obj =
            BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal
                ?: return BroadcastCodecResult.Err("malformed_json")
        BroadcastsInnerCodec.checkWidgetJsonSafety(obj, isRoot = true)?.let {
            return BroadcastCodecResult.Err(it)
        }
        if (obj.entries["version"]?.strictInt() != BroadcastsPolicy.SCHEMA_VERSION) {
            return BroadcastCodecResult.Err("unsupported_widget_version")
        }
        if (obj.entries["contains_vault_key_material"]?.strictBool() != false) {
            return BroadcastCodecResult.Err("widget_secret_material_forbidden")
        }
        val genAt =
            obj.entries["generated_at_ms"]?.strictLong()
                ?: return BroadcastCodecResult.Err("invalid_generated_at")
        val arr =
            (obj.entries["items"] as? BroadcastJson.ArrVal)?.items
                ?: return BroadcastCodecResult.Err("invalid_widget_items")
        if (arr.size > BroadcastsPolicy.MAX_WIDGET_ITEMS) {
            return BroadcastCodecResult.Err("too_many_widget_items")
        }
        val parsed = ArrayList<WidgetBroadcastItem>(arr.size)
        for (rawItem in arr) {
            val itemObj =
                rawItem as? BroadcastJson.ObjVal
                    ?: return BroadcastCodecResult.Err("invalid_widget_item")
            BroadcastsInnerCodec.checkWidgetJsonSafety(itemObj, isRoot = false)?.let {
                return BroadcastCodecResult.Err(it)
            }
            val bid =
                itemObj.entries["broadcast_id"]?.strictString()?.let {
                    parseCanonicalUuid(it)?.toString()
                } ?: return BroadcastCodecResult.Err("invalid_broadcast_id")
            val name =
                itemObj.entries["sender_display_name"]
                    ?.strictString()
                    ?.let(BroadcastGraphemes::sanitizeSingleLine)
                    ?.takeIf { it.isNotEmpty() }
                    ?: return BroadcastCodecResult.Err("invalid_sender_display_name")
            val bType =
                itemObj.entries["broadcast_type"]?.strictString()?.takeIf {
                    it == "circle_moment" || it == "status_note"
                } ?: return BroadcastCodecResult.Err("invalid_broadcast_type")
            val cap =
                when (val cv = itemObj.entries["caption_preview"]) {
                    null,
                    BroadcastJson.Null -> null
                    else ->
                        cv.strictString()?.let {
                            BroadcastGraphemes.truncate(
                                BroadcastGraphemes.sanitizeSingleLine(it),
                                BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES,
                            )
                        } ?: return BroadcastCodecResult.Err("invalid_caption")
                }
            val thumb =
                when (val tv = itemObj.entries["sanitized_thumbnail_file"]) {
                    null,
                    BroadcastJson.Null -> null
                    else -> {
                        val s =
                            tv.strictString()
                                ?: return BroadcastCodecResult.Err("invalid_thumbnail_ref")
                        BroadcastsInnerCodec.sanitizeThumbnailFilename(s)
                            ?: return BroadcastCodecResult.Err("invalid_thumbnail_ref")
                    }
                }
            val sentAt =
                itemObj.entries["sent_at_ms"]?.strictLong()?.takeIf { it > 0L }
                    ?: return BroadcastCodecResult.Err("invalid_sent_at")
            val expAt =
                itemObj.entries["expires_at_ms"]?.strictLong()?.takeIf { it > sentAt }
                    ?: return BroadcastCodecResult.Err("invalid_inner_expiry")
            if (nowMs < expAt) {
                parsed.add(
                    WidgetBroadcastItem(
                        broadcastId = bid,
                        senderDisplayName = BroadcastGraphemes.truncate(name, 32),
                        broadcastType = bType,
                        captionPreview = cap,
                        sanitizedThumbnailFile = thumb,
                        sentAtMs = sentAt,
                        expiresAtMs = expAt,
                    )
                )
            }
        }
        return BroadcastCodecResult.Ok(
            WidgetBroadcastSnapshot(
                version = BroadcastsPolicy.SCHEMA_VERSION,
                generatedAtMs = genAt,
                nextExpiryAtMs = parsed.minOfOrNull { it.expiresAtMs },
                items = parsed,
            )
        )
    }
}
