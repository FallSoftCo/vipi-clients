package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPlanner
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.ui.VipiHaptics
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** Single non-self participant projected onto a 1:1 or Group Chat fixed `92dp` Horizon header. */
internal data class ParticipantHorizonMember(
    val userId: String,
    val displayName: String,
    val explicitPlaceId: String? = null,
)

/**
 * Pure deterministic policy for the fixed `92pt` Participant-Filtered Chat Horizon & tap-to-expand
 * Participant-Scoped Broadcasts deck across 1:1 and Group Chat threads.
 */
internal object ParticipantChatHorizonPolicy {
    const val FIXED_HEIGHT_PT: Float = 92f

    private val curatedWorldPlaces: List<String> =
        listOf(
            "us/nyc/brooklyn/williamsburg",
            "jp/kyoto/higashiyama/gion",
            "ch/bernese_oberland/lauterbrunnen",
            "ma/marrakech/medina/jemaa",
            "pt/lisbon/alfama",
            "us/nyc/manhattan/soho",
            "ca/montreal/mile_end",
            "mx/cdmx/roma_norte",
            "us/portland",
            "us/la/santa_monica",
            "us/miami/south_beach",
            "au/sydney/manly/beachfront",
        )

    fun placeForParticipant(userId: String, explicitPlaceId: String? = null): String {
        val explicit = explicitPlaceId?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return HorizonFlattenedWorldPainter.normalizePlaceId(explicit)
        val hash = HorizonForegroundBuildingPlanner.seededHash64("peer-place:${userId.lowercase()}", 0L)
        return curatedWorldPlaces[(hash % curatedWorldPlaces.size.toULong()).toInt()]
    }

    fun avatarSlotForParticipant(userId: String): Int {
        val hash = HorizonForegroundBuildingPlanner.seededHash64("peer-slot:${userId.lowercase()}", 0L)
        return (hash % 12uL).toInt()
    }

    fun zoneForParticipant(userId: String, localMinuteOfDay: Int): HorizonPresenceZone {
        val normMin = Math.floorMod(localMinuteOfDay, 1440)
        val hash = HorizonForegroundBuildingPlanner.seededHash64("peer-zone:${userId.lowercase()}", 0L)
        val variant = (hash % 3uL).toInt()
        return when {
            normMin < 360 || normMin >= 1365 -> HorizonPresenceZone.SLEEPING
            normMin < 570 ->
                when (variant) {
                    0 -> HorizonPresenceZone.CAFE
                    1 -> HorizonPresenceZone.HOME
                    else -> HorizonPresenceZone.PARK
                }
            normMin < 1050 ->
                when (variant) {
                    0 -> HorizonPresenceZone.WORK
                    1 -> HorizonPresenceZone.STUDY
                    else -> HorizonPresenceZone.CAFE
                }
            else ->
                when (variant) {
                    0 -> HorizonPresenceZone.CAFE
                    1 -> HorizonPresenceZone.PARK
                    else -> HorizonPresenceZone.HOME
                }
        }
    }

    /**
     * Filters [deck] strictly to broadcasts authored by [allowedParticipantIds] (the participants
     * of this 1:1 or Group Chat thread, including [selfUserId]).
     */
    fun filterDeckToParticipants(
        deck: BroadcastDeckResult,
        allowedParticipantIds: Set<String>,
        selfUserId: String,
    ): BroadcastDeckResult {
        val allowedNorm =
            (allowedParticipantIds + selfUserId)
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .toSet()
        val scopedCards =
            deck.cards.filter { card ->
                val sender =
                    DailyRitualMomentPolicy.senderIdForCard(card, selfUserId = null)
                        ?.trim()
                        ?.lowercase()
                sender != null && sender in allowedNorm
            }
        val scopedOrbs =
            deck.horizonPreview.topSenderOrbs.filter { orb ->
                orb.senderId.trim().lowercase() in allowedNorm
            }
        return deck.copy(
            cards = scopedCards,
            horizonPreview =
                deck.horizonPreview.copy(
                    count = scopedCards.size,
                    rawItemCount = scopedCards.size,
                    unseenCount = scopedOrbs.count { it.hasUnseen },
                    topSenderOrbs = scopedOrbs,
                ),
        )
    }
}

/**
 * Fixed slim `92dp` Participant-Filtered Chat Horizon header pinned inside 1:1 and Group Chat
 * threads (never collapses on message scroll). Supports 360° wrap-around drag panning and unfolds
 * on tap into the full-screen Participant-Scoped Broadcasts overlay (`Floor1BroadcastsScreen`).
 */
@Composable
internal fun ParticipantChatHorizonBanner(
    selfUserId: String,
    selfDisplayName: String,
    selfPlaceId: String,
    selfActiveBuildingId: String?,
    selfMirrorIdentity: MirrorIdentityDescriptor?,
    participants: List<ParticipantHorizonMember>,
    broadcastsStore: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull(),
    modifier: Modifier = Modifier,
) {
    if (participants.isEmpty()) return
    val view = LocalView.current
    val now = LocalTime.now()
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val daySeed = today.toEpochDay()

    var expandedBroadcastsOpen by remember { mutableStateOf(false) }
    var focusedPeerId by remember { mutableStateOf<String?>(null) }

    val peerPlaceMap =
        remember(participants) {
            participants.associate { p ->
                p.userId.lowercase() to
                    ParticipantChatHorizonPolicy.placeForParticipant(p.userId, p.explicitPlaceId)
            }
        }
    val horizonPeers =
        remember(participants, minuteOfDay) {
            participants.map { p ->
                val normId = p.userId.lowercase()
                HorizonPeerPresence(
                    peerId = normId,
                    displayName = p.displayName,
                    zone = ParticipantChatHorizonPolicy.zoneForParticipant(normId, minuteOfDay),
                    avatarSlot = ParticipantChatHorizonPolicy.avatarSlotForParticipant(normId),
                )
            }
        }
    val peerPlaceIds = remember(peerPlaceMap) { peerPlaceMap.values.distinct() }
    val participantIdSet =
        remember(participants, selfUserId) {
            (participants.map { it.userId.lowercase() } + selfUserId.lowercase()).toSet()
        }

    val openScopedBroadcasts: (String?) -> Unit = { initialSender ->
        VipiHaptics.selectionTick(view)
        focusedPeerId = initialSender ?: horizonPeers.firstOrNull()?.peerId
        expandedBroadcastsOpen = true
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(ParticipantChatHorizonPolicy.FIXED_HEIGHT_PT.dp)
                .testTag("chat-participant-horizon-banner")
    ) {
        LivingHorizonCanvas(
            state =
                LivingHorizonUiState(
                    expandFraction = 0.24f,
                    fullFillHeightDp = ParticipantChatHorizonPolicy.FIXED_HEIGHT_PT,
                    fixedHeightPt = ParticipantChatHorizonPolicy.FIXED_HEIGHT_PT,
                    localMinuteOfDay = minuteOfDay,
                    peers = horizonPeers,
                    showInSpaceBroadcastStrip = false,
                    placeId = selfPlaceId,
                    peerPlaceIds = peerPlaceIds,
                    peerPlaceByPeerId = peerPlaceMap,
                    selfActiveBuildingId = selfActiveBuildingId,
                    selfMirrorIdentity = selfMirrorIdentity,
                    sessionSeed = daySeed,
                    enableWrapAroundPan = true,
                ),
            actions =
                LivingHorizonActions(
                    onPeerOrbTapped = { peerId -> openScopedBroadcasts(peerId) },
                    onCanvasTapped = { openScopedBroadcasts(null) },
                    onToggleHorizonStage = { openScopedBroadcasts(null) },
                ),
        )
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(0.75.dp)
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.10f))
        )
    }

    if (expandedBroadcastsOpen) {
        val rawDeck =
            remember(broadcastsStore?.localState) {
                broadcastsStore?.currentDeck()
                    ?: BroadcastsDeckEngine.buildBroadcastDeck(
                        records = emptyList(),
                        nowMs = System.currentTimeMillis(),
                        localZoneId = java.time.ZoneId.systemDefault().id,
                        selfUserId = selfUserId,
                    )
            }
        val scopedDeck =
            remember(rawDeck, participantIdSet, selfUserId) {
                ParticipantChatHorizonPolicy.filterDeckToParticipants(
                    deck = rawDeck,
                    allowedParticipantIds = participantIdSet,
                    selfUserId = selfUserId,
                )
            }
        Dialog(
            onDismissRequest = { expandedBroadcastsOpen = false },
            properties =
                DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
        ) {
            var verticalDragDy by remember { mutableStateOf(0f) }
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .testTag("chat-participant-scoped-broadcasts-modal")
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { verticalDragDy = 0f },
                                onVerticalDrag = { _, dragAmount -> verticalDragDy += dragAmount },
                                onDragEnd = {
                                    if (verticalDragDy < -56.dp.toPx()) {
                                        expandedBroadcastsOpen = false
                                    }
                                    verticalDragDy = 0f
                                },
                            )
                        }
            ) {
                Floor1BroadcastsScreen(
                    state =
                        Floor1BroadcastsUiState(
                            deck = scopedDeck,
                            keepsakeLedger =
                                broadcastsStore?.localState?.ritualKeepsakes
                                    ?: RitualKeepsakeLedger(),
                            selfUserId = selfUserId,
                            initialFocusedSenderId = focusedPeerId,
                            horizonPeers = horizonPeers,
                            placeId = selfPlaceId,
                            peerPlaceIds = peerPlaceIds,
                        ),
                    actions =
                        Floor1BroadcastsActions(
                            onReturnToHorizon = { expandedBroadcastsOpen = false },
                            onCardSeen = { broadcastsStore?.markBroadcastSeen(it) },
                            onPublishStatusNote = { rawText, emoji ->
                                val store = broadcastsStore ?: return@Floor1BroadcastsActions
                                val nowMs = System.currentTimeMillis()
                                val clean = store.sanitizeStatusDraft(rawText).first
                                val env =
                                    BroadcastInnerEnvelope(
                                        broadcastId = UUID.randomUUID().toString(),
                                        sentAtMs = nowMs,
                                        expiresAtMs =
                                            nowMs + BroadcastsPolicy.DEFAULT_TTL_SECONDS * 1_000L,
                                        audienceSubsetId = "circle.close",
                                        keyEpoch = 1,
                                        content = BroadcastInnerContent.StatusNote(clean, emoji),
                                    )
                                store.ingestDecryptedRecord(
                                    DecryptedBroadcastRecord(
                                        authenticatedSenderId = selfUserId,
                                        senderDisplayName = selfDisplayName,
                                        envelope = env,
                                        receivedAtMs = nowMs,
                                        isSeen = true,
                                    ),
                                    nowMs,
                                )
                            },
                            onPublishVoicePostcard = { durationMs, waveform ->
                                val store = broadcastsStore ?: return@Floor1BroadcastsActions
                                val nowMs = System.currentTimeMillis()
                                val env =
                                    BroadcastInnerEnvelope(
                                        broadcastId = UUID.randomUUID().toString(),
                                        sentAtMs = nowMs,
                                        expiresAtMs =
                                            nowMs + BroadcastsPolicy.DEFAULT_TTL_SECONDS * 1_000L,
                                        audienceSubsetId = "circle.close",
                                        keyEpoch = 1,
                                        content =
                                            BroadcastInnerContent.VoicePostcard(
                                                mediaBlobId = UUID.randomUUID().toString(),
                                                mediaSha256 = "0".repeat(64),
                                                mimeType = "audio/ogg",
                                                durationMs = durationMs.coerceIn(1_000L, 60_000L),
                                                waveformSamples =
                                                    waveform.ifEmpty { listOf(28, 52, 64, 41) },
                                                transcriptHint = null,
                                            ),
                                    )
                                store.ingestDecryptedRecord(
                                    DecryptedBroadcastRecord(
                                        authenticatedSenderId = selfUserId,
                                        senderDisplayName = selfDisplayName,
                                        envelope = env,
                                        receivedAtMs = nowMs,
                                        isSeen = true,
                                    ),
                                    nowMs,
                                )
                            },
                        ),
                )
            }
        }
    }
}
