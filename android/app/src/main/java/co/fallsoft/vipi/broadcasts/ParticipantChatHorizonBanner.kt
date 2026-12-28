package co.fallsoft.vipi.broadcasts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Single non-self participant projected onto a 1:1 or Group Chat fixed `92dp` Horizon header. */
internal data class ParticipantHorizonMember(
    val userId: String,
    val displayName: String,
    val explicitPlaceId: String? = null,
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
    const val FIXED_HEIGHT_PT: Float = 92f
    const val HEADER_CONTENT_HEIGHT_PT: Float = 116f
    const val HEADER_SCRIM_HEIGHT_PT: Float = 48f
    const val HEADER_SCRIM_TOP_ALPHA: Float = 0.30f
    const val HEADER_PILL_SURFACE_ALPHA: Float = 0.88f
    const val ALWAYS_RENDER_HEADER_WHEN_EMPTY: Boolean = true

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
@Composable
internal fun ParticipantChatHorizonHeader(
    selfUserId: String,
    selfDisplayName: String,
    selfPlaceId: String,
    selfActiveBuildingId: String?,
    selfMirrorIdentity: MirrorIdentityDescriptor?,
    participants: List<ParticipantHorizonMember>,
    modifier: Modifier = Modifier,
    broadcastHooks: ParticipantBroadcastHooks = ParticipantBroadcastHooks(),
    backControl: @Composable () -> Unit,
    identityControl: @Composable () -> Unit,
    trailingControls: @Composable RowScope.() -> Unit,
) {
    if (!ParticipantChatHorizonPolicy.shouldRenderHeader(participants.size)) return
    val view = LocalView.current
    val density = LocalDensity.current
    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val totalHeightDp = statusBarTopDp + ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT.dp
    val totalHeightPt = totalHeightDp.value
    val now = LocalTime.now()
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val daySeed = today.toEpochDay()

    val expandedBroadcastsOpenState = remember { mutableStateOf(false) }
    var expandedBroadcastsOpen by expandedBroadcastsOpenState
    var focusedPeerId by remember { mutableStateOf<String?>(null) }
    var ritualSheetKind by remember { mutableStateOf<GreetingRitualKind?>(null) }
    val ritualScope = rememberCoroutineScope()
    val hasActiveRitualWindow =
        remember(broadcastHooks.store?.localState, minuteOfDay) {
            isRitualWindowActiveForBanner(broadcastHooks.store, minuteOfDay)
        }
    val currentRitualKind = ritualKindForMinute(minuteOfDay)

    // Ensure crisp light status-bar icons over the full-bleed sky & top atmospheric scrim without
    // racing against another mounted Horizon header during pop/push transitions.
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

    val openScopedBroadcasts: (String?, Boolean) -> Unit = { initialSender, hitFloatingChrome ->
        if (ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(hitFloatingChrome)) {
            VipiHaptics.selectionTick(view)
            focusedPeerId = initialSender ?: horizonPeers.firstOrNull()?.peerId
            expandedBroadcastsOpen = true
        }
    }

    Box(
        modifier =
            modifier.fillMaxWidth().height(totalHeightDp).testTag("chat-participant-horizon-banner")
    ) {
        LivingHorizonCanvas(
            state =
                LivingHorizonUiState(
                    expandFraction = 0.30f,
                    fullFillHeightDp = totalHeightPt,
                    fixedHeightPt = totalHeightPt,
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
                ),
            actions =
                LivingHorizonActions(
                    onPeerOrbTapped = { peerId -> openScopedBroadcasts(peerId, false) },
                    onCanvasTapped = { openScopedBroadcasts(null, false) },
                    onLampTapped = { ritualSheetKind = currentRitualKind },
                    onToggleHorizonStage = { openScopedBroadcasts(null, false) },
                ),
        )
        // Subtle top atmospheric scrim for crisp status-bar + floating-pill contrast over any sky.
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(statusBarTopDp + ParticipantChatHorizonPolicy.HEADER_SCRIM_HEIGHT_PT.dp)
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
        // Floating frosted warm-paper/glass controls pinned below status bar on top of the sky.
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
                backControl()
                identityControl()
            }
            HorizonFloatingPillCapsule(content = trailingControls)
        }
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(0.75.dp)
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.12f))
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

    ritualSheetKind?.let { kind ->
        DailyRitualModalSheet(
            ritualKind = kind,
            onSendRitual = { chosenKind, sceneId, note ->
                val publisher = broadcastHooks.onPublish ?: return@DailyRitualModalSheet
                ritualScope.launch {
                    publisher(
                        BroadcastInnerContent.GreetingRitual(
                            ritualKind = chosenKind,
                            sceneId = sceneId,
                            note = note,
                        )
                    )
                }
            },
            onDismiss = { ritualSheetKind = null },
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

private fun ritualKindForMinute(minuteOfDay: Int): GreetingRitualKind {
    val isNight =
        minuteOfDay >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
            minuteOfDay < BroadcastsPolicy.MORNING_START_MIN
    return if (isNight) GreetingRitualKind.GOODNIGHT else GreetingRitualKind.MORNING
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
    var ritualSheetKind by remember { mutableStateOf<GreetingRitualKind?>(null) }
    val ritualScope = rememberCoroutineScope()
    val hasActiveRitualWindow =
        remember(broadcastHooks.store?.localState, minuteOfDay) {
            isRitualWindowActiveForBanner(broadcastHooks.store, minuteOfDay)
        }
    val currentRitualKind = ritualKindForMinute(minuteOfDay)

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
                ),
            actions =
                LivingHorizonActions(
                    onPeerOrbTapped = { peerId -> openScopedBroadcasts(peerId) },
                    onCanvasTapped = { openScopedBroadcasts(null) },
                    onLampTapped = { ritualSheetKind = currentRitualKind },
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

    ritualSheetKind?.let { kind ->
        DailyRitualModalSheet(
            ritualKind = kind,
            onSendRitual = { chosenKind, sceneId, note ->
                val publisher = broadcastHooks.onPublish ?: return@DailyRitualModalSheet
                ritualScope.launch {
                    publisher(
                        BroadcastInnerContent.GreetingRitual(
                            ritualKind = chosenKind,
                            sceneId = sceneId,
                            note = note,
                        )
                    )
                }
            },
            onDismiss = { ritualSheetKind = null },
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
