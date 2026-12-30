package co.fallsoft.vipi.broadcasts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Single non-self participant projected onto a 1:1 or Group Chat compact Horizon header. */
internal data class ParticipantHorizonMember(
    val userId: String,
    val displayName: String,
    val explicitPlaceId: String? = null,
    val isInQuietHours: Boolean = false,
    val isInFocus: Boolean = false,
    val quietLabel: String? = null,
    val mirrorIdentity: MirrorIdentityDescriptor? = null,
)

/** Decoupled broadcast store + callbacks so `broadcasts` never depends on `chat`. */
internal data class ParticipantBroadcastHooks(
    val store: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull(),
    val onSyncIncoming: (suspend () -> Unit)? = null,
    val onPublish: (suspend (BroadcastInnerContent) -> Unit)? = null,
    val voiceRecorderHooks: VoicePostcardRecorderHooks? = null,
    val playingVoiceBroadcastId: String? = null,
    val onToggleVoicePlayback: (String, BroadcastDeckResult) -> Unit = { _, _ -> },
    val onSendPrivateDmReply: (String, String) -> Unit = { _, _ -> },
)

/**
 * Pure deterministic policy for the fixed `92pt` Participant-Filtered Chat Horizon & tap-to-expand
 * Participant-Scoped Broadcasts deck across 1:1 and Group Chat threads.
 */
internal object ParticipantChatHorizonPolicy {
    const val FIXED_HEIGHT_PT: Float = 88f
    const val RESTING_CONTENT_HEIGHT_PT: Float = 88f
    const val HEADER_CONTENT_HEIGHT_PT: Float = RESTING_CONTENT_HEIGHT_PT
    const val CALL_RESTING_CONTENT_HEIGHT_PT: Float = 136f
    const val EXPANDED_CONTENT_HEIGHT_PT: Float = 248f
    const val TIMELINE_OVERLAP_DP: Float = 22f
    const val TIMELINE_TOP_FADE_DP: Float = 28f
    const val EXPAND_SNAP_THRESHOLD: Float = 0.35f
    const val HEADER_SCRIM_HEIGHT_PT: Float = 48f
    const val HEADER_SCRIM_TOP_ALPHA: Float = 0.30f
    const val HEADER_PILL_SURFACE_ALPHA: Float = 0.88f
    const val ALWAYS_RENDER_HEADER_WHEN_EMPTY: Boolean = true

    fun clampHeaderHeightPt(
        heightPt: Float,
        minPt: Float = RESTING_CONTENT_HEIGHT_PT,
        maxPt: Float = EXPANDED_CONTENT_HEIGHT_PT,
    ): Float = heightPt.coerceIn(minPt, maxPt.coerceAtLeast(minPt))

    fun expandFractionForHeight(
        heightPt: Float,
        minPt: Float = RESTING_CONTENT_HEIGHT_PT,
        maxPt: Float = EXPANDED_CONTENT_HEIGHT_PT,
    ): Float {
        val span = (maxPt - minPt).coerceAtLeast(1f)
        return ((heightPt - minPt) / span).coerceIn(0f, 1f)
    }

    fun settleHeaderExpanded(currentFraction: Float, velocityPxPerSec: Float): Boolean =
        when {
            velocityPxPerSec > 450f -> true
            velocityPxPerSec < -450f -> false
            else -> currentFraction >= EXPAND_SNAP_THRESHOLD
        }

    fun shouldUseSleepingZone(isInQuietHours: Boolean): Boolean = isInQuietHours

    /** Ensures floating header chrome taps NEVER leak through to open Participant Broadcasts. */
    fun shouldOpenBroadcastsFromTap(hitFloatingChrome: Boolean): Boolean = !hitFloatingChrome

    /** Always renders the Horizon-as-Header even when a thread temporarily has 0 other peers. */
    fun shouldRenderHeader(participantCount: Int): Boolean =
        ALWAYS_RENDER_HEADER_WHEN_EMPTY || participantCount > 0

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
        val hash =
            HorizonForegroundBuildingPlanner.seededHash64("peer-place:${userId.lowercase()}", 0L)
        return curatedWorldPlaces[(hash % curatedWorldPlaces.size.toULong()).toInt()]
    }

    fun avatarSlotForParticipant(userId: String): Int {
        val hash =
            HorizonForegroundBuildingPlanner.seededHash64("peer-slot:${userId.lowercase()}", 0L)
        return (hash % 12uL).toInt()
    }

    fun zoneForParticipant(userId: String, localMinuteOfDay: Int): HorizonPresenceZone {
        val normMin = Math.floorMod(localMinuteOfDay, 1440)
        val hash =
            HorizonForegroundBuildingPlanner.seededHash64("peer-zone:${userId.lowercase()}", 0L)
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
 * Unified full-bleed **Horizon-as-Header** stage for 1:1 and Group Chat threads:
 * - Sky extends seamlessly behind the status bar (`WindowInsets.statusBars`).
 * - Fixed `116dp` content stage below the status bar (never collapses on message scroll).
 * - Top atmospheric gradient scrim (`0.22f -> Transparent` over `44dp`) ensures crisp contrast
 *   across bright day, golden-hour, and night skies.
 * - Floating frosted warm-paper/glass Back, Identity, and Action pills consume their own touches so
 *   they NEVER leak into Participant-Scoped Broadcasts.
 * - Always renders even if [participants] is empty so navigation controls NEVER disappear.
 */
internal data class ParticipantHorizonSelfInfo(
    val userId: String,
    val displayName: String,
    val placeId: String,
    val activeBuildingId: String?,
    val mirrorIdentity: MirrorIdentityDescriptor?,
)

internal data class ParticipantHorizonHeaderSlots(
    val backControl: @Composable () -> Unit,
    val identityControl: @Composable () -> Unit,
    val trailingControls: @Composable RowScope.() -> Unit,
    val overlayContent: (@Composable BoxScope.() -> Unit)? = null,
)

@Composable
internal fun ParticipantChatHorizonHeader(
    self: ParticipantHorizonSelfInfo,
    participants: List<ParticipantHorizonMember>,
    modifier: Modifier = Modifier,
    broadcastHooks: ParticipantBroadcastHooks = ParticipantBroadcastHooks(),
    minContentHeightPt: Float = ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT,
    collapseTrigger: Int = 0,
    slots: ParticipantHorizonHeaderSlots,
) {
    if (!ParticipantChatHorizonPolicy.shouldRenderHeader(participants.size)) return
    val selfUserId = self.userId
    val selfDisplayName = self.displayName
    val selfPlaceId = self.placeId
    val view = LocalView.current
    val density = LocalDensity.current
    val motionEnabled = rememberVipiMotionEnabled()
    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val maxHeightPt =
        ParticipantChatHorizonPolicy.EXPANDED_CONTENT_HEIGHT_PT.coerceAtLeast(minContentHeightPt)
    var expanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragHeightPt by remember(minContentHeightPt) { mutableFloatStateOf(minContentHeightPt) }
    LaunchedEffect(collapseTrigger) {
        if (collapseTrigger > 0 && expanded) {
            expanded = false
            dragHeightPt = minContentHeightPt
        }
    }
    val targetContentHeightPt =
        if (isDragging) {
            ParticipantChatHorizonPolicy.clampHeaderHeightPt(
                dragHeightPt,
                minContentHeightPt,
                maxHeightPt,
            )
        } else if (expanded) {
            maxHeightPt
        } else {
            minContentHeightPt
        }
    val contentHeightPt by
        animateFloatAsState(
            targetValue = targetContentHeightPt,
            animationSpec =
                if (isDragging || !motionEnabled) snap()
                else spring(dampingRatio = 0.86f, stiffness = 360f),
            label = "chat-horizon-height",
        )
    val expandFraction =
        ParticipantChatHorizonPolicy.expandFractionForHeight(
            contentHeightPt,
            minContentHeightPt,
            maxHeightPt,
        )
    val totalHeightDp = statusBarTopDp + contentHeightPt.dp
    val now = LocalTime.now()
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val daySeed = today.toEpochDay()
    var expandedBroadcastsOpen by remember { mutableStateOf(false) }
    var focusedPeerId by remember { mutableStateOf<String?>(null) }
    val ritualScope = rememberCoroutineScope()
    val todayIso = remember { today.toString() }
    val momentKey =
        remember(todayIso, minuteOfDay) {
            co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.momentKeyFor(
                todayIso,
                minuteOfDay,
            )
        }
    val publishedKeys = broadcastHooks.store?.completedRitualWindowKeys.orEmpty()
    var localLitOverride by remember(momentKey) { mutableStateOf<Boolean?>(null) }
    val isPublishedForWindow = momentKey in publishedKeys
    val isRitualLit = localLitOverride ?: isPublishedForWindow
    val hasActiveRitualWindow =
        remember(broadcastHooks.store?.localState, minuteOfDay) {
            isRitualWindowActiveForBanner(broadcastHooks.store, minuteOfDay)
        }
    val handleDiegeticActivation =
        rememberBannerDiegeticActivator(broadcastHooks, ritualScope) { localLitOverride = it }

    co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(isDarkHeader = true)

    val peerPlaceMap =
        remember(participants) {
            participants.associate { p ->
                p.userId.lowercase() to
                    ParticipantChatHorizonPolicy.placeForParticipant(p.userId, p.explicitPlaceId)
            }
        }
    val horizonPeers =
        remember(participants, minuteOfDay) {
            buildParticipantHorizonPeers(participants, minuteOfDay)
        }
    val quietPeer =
        remember(participants) { participants.firstOrNull { it.isInQuietHours || it.isInFocus } }
    val peerPlaceIds = remember(peerPlaceMap) { peerPlaceMap.values.distinct() }
    val participantIdSet =
        remember(participants, selfUserId) {
            (participants.map { it.userId.lowercase() } + selfUserId.lowercase()).toSet()
        }
    val openScopedBroadcasts: (String?, Boolean) -> Unit = { initialSender, hitFloatingChrome ->
        if (ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(hitFloatingChrome)) {
            VipiHaptics.selectionTick(view)
            focusedPeerId = initialSender ?: horizonPeers.firstOrNull()?.peerId
            expandedBroadcastsOpen = true
        }
    }

    ParticipantHorizonHeaderFrame(
        modifier = modifier,
        state =
            ParticipantHorizonFrameState(
                self = self,
                horizonPeers = horizonPeers,
                peerPlaceMap = peerPlaceMap,
                peerPlaceIds = peerPlaceIds,
                quietPeer = quietPeer,
                statusBarTopDp = statusBarTopDp,
                totalHeightDp = totalHeightDp,
                expandFraction = expandFraction,
                minuteOfDay = minuteOfDay,
                daySeed = daySeed,
                todayIso = todayIso,
                hasActiveRitualWindow = hasActiveRitualWindow,
                isRitualLit = isRitualLit,
                isPublishedForWindow = isPublishedForWindow,
                minContentHeightPt = minContentHeightPt,
                maxHeightPt = maxHeightPt,
                contentHeightPt = contentHeightPt,
                onDragStart = {
                    isDragging = true
                    dragHeightPt = contentHeightPt
                },
                onDragDelta = { deltaDp ->
                    dragHeightPt =
                        ParticipantChatHorizonPolicy.clampHeaderHeightPt(
                            dragHeightPt + deltaDp,
                            minContentHeightPt,
                            maxHeightPt,
                        )
                },
                onDragCancel = { isDragging = false },
                onDragEnd = { velocityHint ->
                    val currentFrac =
                        ParticipantChatHorizonPolicy.expandFractionForHeight(
                            dragHeightPt,
                            minContentHeightPt,
                            maxHeightPt,
                        )
                    expanded =
                        ParticipantChatHorizonPolicy.settleHeaderExpanded(currentFrac, velocityHint)
                    isDragging = false
                },
                onOpenScopedBroadcasts = openScopedBroadcasts,
                onDiegeticActivation = handleDiegeticActivation,
                onToggleExpanded = { expanded = !expanded },
            ),
        slots = slots,
    )

    if (expandedBroadcastsOpen) {
        ParticipantScopedBroadcastsDialog(
            selfUserId = selfUserId,
            selfDisplayName = selfDisplayName,
            selfPlaceId = selfPlaceId,
            horizonPeers = horizonPeers,
            peerPlaceIds = peerPlaceIds,
            participantIdSet = participantIdSet,
            focusedPeerId = focusedPeerId,
            broadcastHooks = broadcastHooks,
            onDismiss = { expandedBroadcastsOpen = false },
        )
    }
}

private fun buildParticipantHorizonPeers(
    participants: List<ParticipantHorizonMember>,
    minuteOfDay: Int,
): List<HorizonPeerPresence> = participants.map { p ->
    val normId = p.userId.lowercase()
    val zone =
        if (ParticipantChatHorizonPolicy.shouldUseSleepingZone(p.isInQuietHours)) {
            HorizonPresenceZone.SLEEPING
        } else {
            ParticipantChatHorizonPolicy.zoneForParticipant(normId, minuteOfDay)
        }
    HorizonPeerPresence(
        peerId = normId,
        displayName = p.displayName,
        zone = zone,
        avatarSlot = ParticipantChatHorizonPolicy.avatarSlotForParticipant(normId),
        mirrorIdentity = p.mirrorIdentity,
    )
}

@Composable
private fun rememberBannerDiegeticActivator(
    broadcastHooks: ParticipantBroadcastHooks,
    ritualScope: kotlinx.coroutines.CoroutineScope,
    onLocalLitOverride: (Boolean) -> Unit,
): (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit =
    remember(broadcastHooks, ritualScope) {
        { act ->
            onLocalLitOverride(act.nextLit)
            if (act.nextLit) broadcastHooks.store?.markRitualWindowCompleted(act.momentKey)
            else if (broadcastHooks.store?.isRitualWindowCompleted(act.momentKey) == true) {
                broadcastHooks.store.toggleRitualWindowCompleted(act.momentKey)
            }
            if (act.shouldPublish) {
                val publisher = broadcastHooks.onPublish
                val kind =
                    GreetingRitualKind.fromWire(act.ritualKindWire) ?: GreetingRitualKind.MORNING
                if (publisher != null) {
                    ritualScope.launch {
                        publisher(
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = kind,
                                sceneId = act.sceneId,
                            )
                        )
                    }
                }
            }
        }
    }

private data class ParticipantHorizonFrameState(
    val self: ParticipantHorizonSelfInfo,
    val horizonPeers: List<HorizonPeerPresence>,
    val peerPlaceMap: Map<String, String>,
    val peerPlaceIds: List<String>,
    val quietPeer: ParticipantHorizonMember?,
    val statusBarTopDp: androidx.compose.ui.unit.Dp,
    val totalHeightDp: androidx.compose.ui.unit.Dp,
    val expandFraction: Float,
    val minuteOfDay: Int,
    val daySeed: Long,
    val todayIso: String,
    val hasActiveRitualWindow: Boolean,
    val isRitualLit: Boolean,
    val isPublishedForWindow: Boolean,
    val minContentHeightPt: Float,
    val maxHeightPt: Float,
    val contentHeightPt: Float,
    val onDragStart: () -> Unit,
    val onDragDelta: (Float) -> Unit,
    val onDragCancel: () -> Unit,
    val onDragEnd: (Float) -> Unit,
    val onOpenScopedBroadcasts: (String?, Boolean) -> Unit,
    val onDiegeticActivation: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit,
    val onToggleExpanded: () -> Unit,
)

@Composable
private fun ParticipantHorizonHeaderFrame(
    state: ParticipantHorizonFrameState,
    slots: ParticipantHorizonHeaderSlots,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val totalHeightPt = state.totalHeightDp.value
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(state.totalHeightDp)
                .pointerInput(state.minContentHeightPt, state.maxHeightPt) {
                    var lastDeltaPx = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            lastDeltaPx = 0f
                            state.onDragStart()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            lastDeltaPx = dragAmount
                            state.onDragDelta(with(density) { dragAmount.toDp().value })
                        },
                        onDragCancel = { state.onDragCancel() },
                        onDragEnd = {
                            val velocityHint =
                                if (lastDeltaPx > 6f) 600f else if (lastDeltaPx < -6f) -600f else 0f
                            state.onDragEnd(velocityHint)
                        },
                    )
                }
                .testTag("chat-participant-horizon-banner")
    ) {
        LivingHorizonCanvas(
            state =
                LivingHorizonUiState(
                    expandFraction = (0.24f + state.expandFraction * 0.66f).coerceIn(0f, 1f),
                    fullFillHeightDp = totalHeightPt,
                    fixedHeightPt = totalHeightPt,
                    localMinuteOfDay = state.minuteOfDay,
                    activeRitualWindow = state.hasActiveRitualWindow,
                    peers = state.horizonPeers,
                    showInSpaceBroadcastStrip = false,
                    placeId = state.self.placeId,
                    peerPlaceIds = state.peerPlaceIds,
                    peerPlaceByPeerId = state.peerPlaceMap,
                    selfActiveBuildingId = state.self.activeBuildingId,
                    selfMirrorIdentity = state.self.mirrorIdentity,
                    sessionSeed = state.daySeed,
                    enableWrapAroundPan = true,
                    showDiegeticRitualObject = true,
                    diegeticRitualLit = state.isRitualLit,
                    diegeticRitualPublished = state.isPublishedForWindow,
                    diegeticRitualTopInsetPt = state.statusBarTopDp.value + 44f,
                ),
            actions =
                LivingHorizonActions(
                    onPeerOrbTapped = { peerId -> state.onOpenScopedBroadcasts(peerId, false) },
                    onCanvasTapped = { state.onOpenScopedBroadcasts(null, false) },
                    onDiegeticRitualTapped = state.onDiegeticActivation,
                    onLampTapped = {
                        state.onDiegeticActivation(
                            co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.toggleActivation(
                                currentlyLit = state.isRitualLit,
                                alreadyPublishedForWindow = state.isPublishedForWindow,
                                localDateIso = state.todayIso,
                                localMinuteOfDay = state.minuteOfDay,
                            )
                        )
                    },
                    onToggleHorizonStage = state.onToggleExpanded,
                ),
        )
        if (state.quietPeer != null && state.quietPeer.isInQuietHours) {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.55f to Color(0xFF141129L).copy(alpha = 0.14f),
                                1.0f to Color(0xFF120F26L).copy(alpha = 0.34f),
                            )
                        )
            )
        }
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(
                        state.statusBarTopDp +
                            ParticipantChatHorizonPolicy.HEADER_SCRIM_HEIGHT_PT.dp
                    )
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.Black.copy(
                                        alpha = ParticipantChatHorizonPolicy.HEADER_SCRIM_TOP_ALPHA
                                    ),
                                    Color.Transparent,
                                )
                        )
                    )
        )
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                slots.backControl()
                slots.identityControl()
            }
            HorizonFloatingPillCapsule(content = slots.trailingControls)
        }
        if (state.quietPeer != null) {
            HorizonPeerQuietBadge(
                isFocus = state.quietPeer.isInFocus && !state.quietPeer.isInQuietHours,
                label = state.quietPeer.quietLabel,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 14.dp),
            )
        }
        slots.overlayContent?.invoke(this)
        HorizonPullExpandHandle(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
        )
    }
}

private fun isRitualWindowActiveForBanner(
    store: BroadcastsLocalStore?,
    minuteOfDay: Int,
): Boolean {
    if (store?.currentDeck()?.activeRitualWindow?.isActive == true) return true
    return minuteOfDay in
        BroadcastsPolicy.MORNING_START_MIN until BroadcastsPolicy.MORNING_END_MIN ||
        minuteOfDay >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
        minuteOfDay < BroadcastsPolicy.GOODNIGHT_END_MIN
}

@Composable
internal fun HorizonFloatingCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val pillColor =
        MaterialTheme.colorScheme.surface.copy(
            alpha = ParticipantChatHorizonPolicy.HEADER_PILL_SURFACE_ALPHA
        )
    Box(modifier = modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.50f)),
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { content() }
        }
    }
}

@Composable
internal fun HorizonFloatingIdentityPill(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    hasSubtitle: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val pillColor =
        MaterialTheme.colorScheme.surface.copy(
            alpha = ParticipantChatHorizonPolicy.HEADER_PILL_SURFACE_ALPHA
        )
    val pillHeight = if (hasSubtitle) 40.dp else 36.dp
    val cornerRadius = pillHeight / 2
    val base = modifier.height(pillHeight).widthIn(min = 44.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(cornerRadius),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.50f)),
            modifier = base,
        ) {
            Row(
                modifier = Modifier.padding(start = 5.dp, end = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    } else {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.50f)),
            modifier = base.clickable(enabled = true, onClick = {}),
        ) {
            Row(
                modifier = Modifier.padding(start = 5.dp, end = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun HorizonFloatingPillCapsule(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val pillColor =
        MaterialTheme.colorScheme.surface.copy(
            alpha = ParticipantChatHorizonPolicy.HEADER_PILL_SURFACE_ALPHA
        )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = pillColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 3.dp,
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.50f)),
        modifier = modifier.height(36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            content = content,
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
    modifier: Modifier = Modifier,
    broadcastHooks: ParticipantBroadcastHooks = ParticipantBroadcastHooks(),
) {
    if (participants.isEmpty()) return
    val view = LocalView.current
    val now = LocalTime.now()
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val daySeed = today.toEpochDay()

    val expandedBroadcastsOpenState = remember { mutableStateOf(false) }
    var expandedBroadcastsOpen by expandedBroadcastsOpenState
    var focusedPeerId by remember { mutableStateOf<String?>(null) }
    val ritualScope = rememberCoroutineScope()
    val todayIso = remember { today.toString() }
    val momentKey =
        remember(todayIso, minuteOfDay) {
            co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.momentKeyFor(
                todayIso,
                minuteOfDay,
            )
        }
    val publishedKeys = broadcastHooks.store?.completedRitualWindowKeys.orEmpty()
    var localLitOverride by remember(momentKey) { mutableStateOf<Boolean?>(null) }
    val isPublishedForWindow = momentKey in publishedKeys
    val isRitualLit = localLitOverride ?: isPublishedForWindow
    val hasActiveRitualWindow =
        remember(broadcastHooks.store?.localState, minuteOfDay) {
            isRitualWindowActiveForBanner(broadcastHooks.store, minuteOfDay)
        }
    val handleDiegeticActivation: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit =
        { act ->
            localLitOverride = act.nextLit
            if (act.nextLit) broadcastHooks.store?.markRitualWindowCompleted(act.momentKey)
            else if (broadcastHooks.store?.isRitualWindowCompleted(act.momentKey) == true) {
                broadcastHooks.store.toggleRitualWindowCompleted(act.momentKey)
            }
            if (act.shouldPublish) {
                val publisher = broadcastHooks.onPublish
                val kind =
                    GreetingRitualKind.fromWire(act.ritualKindWire) ?: GreetingRitualKind.MORNING
                if (publisher != null) {
                    ritualScope.launch {
                        publisher(
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = kind,
                                sceneId = act.sceneId,
                            )
                        )
                    }
                }
            }
        }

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
                    mirrorIdentity = p.mirrorIdentity,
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
                    activeRitualWindow = hasActiveRitualWindow,
                    peers = horizonPeers,
                    showInSpaceBroadcastStrip = false,
                    placeId = selfPlaceId,
                    peerPlaceIds = peerPlaceIds,
                    peerPlaceByPeerId = peerPlaceMap,
                    selfActiveBuildingId = selfActiveBuildingId,
                    selfMirrorIdentity = selfMirrorIdentity,
                    sessionSeed = daySeed,
                    enableWrapAroundPan = true,
                    showDiegeticRitualObject = true,
                    diegeticRitualLit = isRitualLit,
                    diegeticRitualPublished = isPublishedForWindow,
                ),
            actions =
                LivingHorizonActions(
                    onPeerOrbTapped = { peerId -> openScopedBroadcasts(peerId) },
                    onCanvasTapped = { openScopedBroadcasts(null) },
                    onDiegeticRitualTapped = handleDiegeticActivation,
                    onLampTapped = {
                        handleDiegeticActivation(
                            co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.toggleActivation(
                                currentlyLit = isRitualLit,
                                alreadyPublishedForWindow = isPublishedForWindow,
                                localDateIso = todayIso,
                                localMinuteOfDay = minuteOfDay,
                            )
                        )
                    },
                    onToggleHorizonStage = { openScopedBroadcasts(null) },
                ),
        )
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(0.75.dp)
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.10f))
        )
    }

    if (expandedBroadcastsOpen) {
        ParticipantScopedBroadcastsDialog(
            selfUserId = selfUserId,
            selfDisplayName = selfDisplayName,
            selfPlaceId = selfPlaceId,
            horizonPeers = horizonPeers,
            peerPlaceIds = peerPlaceIds,
            participantIdSet = participantIdSet,
            focusedPeerId = focusedPeerId,
            broadcastHooks = broadcastHooks,
            onDismiss = { expandedBroadcastsOpen = false },
        )
    }
}

@Composable
private fun ParticipantScopedBroadcastsDialog(
    selfUserId: String,
    selfDisplayName: String,
    selfPlaceId: String,
    horizonPeers: List<HorizonPeerPresence>,
    peerPlaceIds: List<String>,
    participantIdSet: Set<String>,
    focusedPeerId: String?,
    broadcastHooks: ParticipantBroadcastHooks,
    onDismiss: () -> Unit,
) {
    val broadcastsStore = broadcastHooks.store
    val publishScope = rememberCoroutineScope()
    LaunchedEffect(broadcastHooks) { broadcastHooks.onSyncIncoming?.invoke() }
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
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        var verticalDragDy by remember { mutableFloatStateOf(0f) }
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
                                    onDismiss()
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
                            broadcastsStore?.localState?.ritualKeepsakes ?: RitualKeepsakeLedger(),
                        selfUserId = selfUserId,
                        initialFocusedSenderId = focusedPeerId,
                        horizonPeers = horizonPeers,
                        placeId = selfPlaceId,
                        peerPlaceIds = peerPlaceIds,
                        syncErrorCode = broadcastsStore?.lastSyncError,
                        playingVoiceBroadcastId = broadcastHooks.playingVoiceBroadcastId,
                        voiceRecorderHooks = broadcastHooks.voiceRecorderHooks,
                        completedRitualKeys = broadcastsStore?.completedRitualWindowKeys.orEmpty(),
                    ),
                actions =
                    Floor1BroadcastsActions(
                        onReturnToHorizon = onDismiss,
                        onCardSeen = { broadcastsStore?.markBroadcastSeen(it) },
                        onDismissSyncError = { broadcastsStore?.recordSyncError(null) },
                        onToggleVoicePlayback = { cardId ->
                            broadcastHooks.onToggleVoicePlayback(cardId, scopedDeck)
                        },
                        onSendPrivateDmReply = broadcastHooks.onSendPrivateDmReply,
                        onSetRitualWindowLit = { momentKey, lit ->
                            val store = broadcastsStore ?: return@Floor1BroadcastsActions
                            if (lit) store.markRitualWindowCompleted(momentKey)
                            else if (store.isRitualWindowCompleted(momentKey)) {
                                store.toggleRitualWindowCompleted(momentKey)
                            }
                        },
                        onPublishStatusNote = { rawText, emoji ->
                            val store = broadcastsStore ?: return@Floor1BroadcastsActions
                            val clean = store.sanitizeStatusDraft(rawText).first
                            val content = BroadcastInnerContent.StatusNote(clean, emoji)
                            val publisher =
                                broadcastHooks.onPublish ?: return@Floor1BroadcastsActions
                            publishScope.launch { publisher(content) }
                        },
                        onPublishVoicePostcard = { _, _ ->
                            broadcastHooks.voiceRecorderHooks?.onPublishRecording()
                        },
                        onPublishRitual = { kind, sceneId, note ->
                            val publisher =
                                broadcastHooks.onPublish ?: return@Floor1BroadcastsActions
                            val content =
                                BroadcastInnerContent.GreetingRitual(
                                    ritualKind = kind,
                                    sceneId = sceneId.ifBlank { kind.defaultSceneId },
                                    note = note,
                                )
                            publishScope.launch { publisher(content) }
                        },
                        onReciprocateRitual = { kind, replyToId ->
                            val publisher =
                                broadcastHooks.onPublish ?: return@Floor1BroadcastsActions
                            val content =
                                BroadcastInnerContent.GreetingRitual(
                                    ritualKind = kind,
                                    sceneId = kind.defaultSceneId,
                                    inReplyToBroadcastId = replyToId,
                                )
                            publishScope.launch { publisher(content) }
                        },
                    ),
            )
        }
    }
}
