package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.mebot.MeBotEngine
import co.fallsoft.vipi.mebot.MeBotIntent
import co.fallsoft.vipi.mebot.MeBotNormalizer
import co.fallsoft.vipi.mebot.RoutineWindowSpec

/**
 * Pure-core state machine, scroll/detent physics, gesture axis classifier, isolated Room draft
 * buffer, zero-tab Universal Omnibar router, and 3-tier `LocalPresenceArbiter` for **The Living
 * Horizon (`0× / 1× / 2×`)**.
 */
enum class HorizonZoomStage(val wire: String) {
    COMPACTED_0X("0x"),
    RESTING_1X("1x"),
    EXPANDED_2X("2x");

    companion object {
        fun fromWire(raw: String?): HorizonZoomStage? = entries.firstOrNull { it.wire == raw }
    }
}

enum class HorizonMotionMode(val wire: String) {
    SPRING("spring"),
    REDUCED_FADE("reduced_fade"),
}

enum class HorizonTouchAxisOwner(val wire: String) {
    SYSTEM_BACK_EDGE("system_back_edge"),
    HORIZONTAL_ROW_SWIPE("horizontal_row_swipe"),
    VERTICAL_RIVER_OR_HORIZON("vertical_river_or_horizon"),
}

data class HorizonAmbientSignals(
    val aroundPeerCount: Int = 0,
    val activeRitualWindow: Boolean = false,
    val untriedDropCount: Int = 0,
    val commuteDelayMinutes: Int = 0,
) {
    val hasLivePeekContent: Boolean
        get() =
            aroundPeerCount > 0 ||
                activeRitualWindow ||
                untriedDropCount > 0 ||
                commuteDelayMinutes >= 6
}

data class HorizonSnapshot(
    val stage: HorizonZoomStage = HorizonZoomStage.RESTING_1X,
    val riverScrollOffsetPt: Int = 0,
    val savedRiverScrollOffsetPt: Int = 0,
    val headerHeightPt: Int = LivingHorizonPhysics.HEIGHT_1X_CALM_PT,
    val transitionDurationMs: Int = LivingHorizonPhysics.SPRING_DURATION_MS,
    val motionMode: HorizonMotionMode = HorizonMotionMode.SPRING,
    val emitsHapticDetentTick: Boolean = false,
    val calmEmptySky: Boolean = true,
)

object LivingHorizonPhysics {
    const val HEIGHT_0X_PT = 52
    const val HEIGHT_1X_CALM_PT = 76
    const val HEIGHT_1X_LIVE_PT = 116
    const val STAGE_EXPAND_TRAVEL_PT = 240
    const val SNAP_DETENT_BP = 3_500
    const val FLING_VELOCITY_PT_PER_SEC = 650
    const val FLING_MIN_PULL_BP = 1_000
    const val COMPACT_SCROLL_PT = 72
    const val RESTORE_1X_SCROLL_PT = 24
    const val SPRING_DURATION_MS = 320
    const val REDUCED_MOTION_FADE_MS = 120
    const val LEADING_EDGE_POP_PT = 20
    const val HORIZONTAL_RATIO_BP = 14_000

    fun initial(
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Boolean = false,
    ): HorizonSnapshot {
        val calm = !signals.hasLivePeekContent
        return HorizonSnapshot(
            stage = HorizonZoomStage.RESTING_1X,
            riverScrollOffsetPt = 0,
            savedRiverScrollOffsetPt = 0,
            headerHeightPt = if (calm) HEIGHT_1X_CALM_PT else HEIGHT_1X_LIVE_PT,
            transitionDurationMs = if (reduceMotion) REDUCED_MOTION_FADE_MS else SPRING_DURATION_MS,
            motionMode =
                if (reduceMotion) HorizonMotionMode.REDUCED_FADE else HorizonMotionMode.SPRING,
            emitsHapticDetentTick = false,
            calmEmptySky = calm,
        )
    }

    fun onRiverScroll(
        current: HorizonSnapshot,
        newScrollOffsetPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): HorizonSnapshot {
        if (current.stage == HorizonZoomStage.EXPANDED_2X) return current
        val clamped = newScrollOffsetPt.coerceAtLeast(0)
        val nextStage =
            when {
                clamped >= COMPACT_SCROLL_PT -> HorizonZoomStage.COMPACTED_0X
                current.stage == HorizonZoomStage.COMPACTED_0X && clamped > RESTORE_1X_SCROLL_PT ->
                    HorizonZoomStage.COMPACTED_0X
                else -> HorizonZoomStage.RESTING_1X
            }
        return buildSettledSnapshot(
            stage = nextStage,
            riverOffsetPt = clamped,
            savedOffsetPt = clamped,
            signals = signals,
            reduceMotion = reduceMotion,
            haptic = false,
        )
    }

    fun onVerticalPullRelease(
        current: HorizonSnapshot,
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        gestureStartedAtTop: Boolean,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): HorizonSnapshot {
        if (current.stage != HorizonZoomStage.EXPANDED_2X) {
            if (!gestureStartedAtTop || current.riverScrollOffsetPt > 0 || pullDistancePt <= 0) {
                return current.copy(emitsHapticDetentTick = false)
            }
            val pullBp = (pullDistancePt * 10_000) / STAGE_EXPAND_TRAVEL_PT
            val shouldExpand =
                pullBp >= SNAP_DETENT_BP ||
                    (flingVelocityPtPerSec >= FLING_VELOCITY_PT_PER_SEC &&
                        pullBp >= FLING_MIN_PULL_BP)
            return if (shouldExpand) {
                buildSettledSnapshot(
                    stage = HorizonZoomStage.EXPANDED_2X,
                    riverOffsetPt = 0,
                    savedOffsetPt = current.riverScrollOffsetPt,
                    signals = signals,
                    reduceMotion = reduceMotion,
                    haptic = !reduceMotion,
                )
            } else {
                buildSettledSnapshot(
                    stage = HorizonZoomStage.RESTING_1X,
                    riverOffsetPt = current.riverScrollOffsetPt,
                    savedOffsetPt = current.riverScrollOffsetPt,
                    signals = signals,
                    reduceMotion = reduceMotion,
                    haptic = false,
                )
            }
        }

        val collapsePullPt = (-pullDistancePt).coerceAtLeast(0)
        val collapseBp = (collapsePullPt * 10_000) / STAGE_EXPAND_TRAVEL_PT
        val shouldCollapse =
            collapseBp >= SNAP_DETENT_BP ||
                (flingVelocityPtPerSec <= -FLING_VELOCITY_PT_PER_SEC &&
                    collapseBp >= FLING_MIN_PULL_BP)
        if (!shouldCollapse) return current.copy(emitsHapticDetentTick = false)
        return collapseFromStage(current, signals, reduceMotion)
    }

    fun onTapOrAccessibilityToggle(
        current: HorizonSnapshot,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): HorizonSnapshot =
        if (current.stage == HorizonZoomStage.EXPANDED_2X) {
            collapseFromStage(current, signals, reduceMotion)
        } else {
            buildSettledSnapshot(
                stage = HorizonZoomStage.EXPANDED_2X,
                riverOffsetPt = current.riverScrollOffsetPt,
                savedOffsetPt = current.riverScrollOffsetPt,
                signals = signals,
                reduceMotion = reduceMotion,
                haptic = !reduceMotion,
            )
        }

    private fun collapseFromStage(
        current: HorizonSnapshot,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): HorizonSnapshot {
        val restored = current.savedRiverScrollOffsetPt.coerceAtLeast(0)
        val targetStage =
            if (restored >= COMPACT_SCROLL_PT) HorizonZoomStage.COMPACTED_0X
            else HorizonZoomStage.RESTING_1X
        return buildSettledSnapshot(
            stage = targetStage,
            riverOffsetPt = restored,
            savedOffsetPt = restored,
            signals = signals,
            reduceMotion = reduceMotion,
            haptic = !reduceMotion,
        )
    }

    private fun buildSettledSnapshot(
        stage: HorizonZoomStage,
        riverOffsetPt: Int,
        savedOffsetPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
        haptic: Boolean,
    ): HorizonSnapshot {
        val calm = !signals.hasLivePeekContent
        val height =
            when (stage) {
                HorizonZoomStage.COMPACTED_0X -> HEIGHT_0X_PT
                HorizonZoomStage.RESTING_1X -> if (calm) HEIGHT_1X_CALM_PT else HEIGHT_1X_LIVE_PT
                HorizonZoomStage.EXPANDED_2X -> HEIGHT_1X_LIVE_PT + STAGE_EXPAND_TRAVEL_PT
            }
        return HorizonSnapshot(
            stage = stage,
            riverScrollOffsetPt = riverOffsetPt,
            savedRiverScrollOffsetPt = savedOffsetPt,
            headerHeightPt = height,
            transitionDurationMs = if (reduceMotion) REDUCED_MOTION_FADE_MS else SPRING_DURATION_MS,
            motionMode =
                if (reduceMotion) HorizonMotionMode.REDUCED_FADE else HorizonMotionMode.SPRING,
            emitsHapticDetentTick = haptic,
            calmEmptySky = calm,
        )
    }

    /**
     * Proves mutual exclusion between iOS `NavigationStack` leading-edge back pop, horizontal
     * `HomeInboxSwipeRow` triage swipes, and vertical Living Horizon / People River scroll.
     */
    fun classifyTouchAxis(
        startXPt: Int,
        viewportWidthPt: Int,
        dxPt: Int,
        dyPt: Int,
        rowSettledOffsetPt: Int,
        isRightToLeft: Boolean,
    ): HorizonTouchAxisOwner {
        if (rowSettledOffsetPt == 0 && viewportWidthPt > 0) {
            val inLeadingEdge =
                if (isRightToLeft) (viewportWidthPt - startXPt) < LEADING_EDGE_POP_PT
                else startXPt < LEADING_EDGE_POP_PT
            if (inLeadingEdge) return HorizonTouchAxisOwner.SYSTEM_BACK_EDGE
        }
        val absDx = kotlin.math.abs(dxPt)
        val absDy = kotlin.math.abs(dyPt)
        return if (absDx * 10_000 > absDy * HORIZONTAL_RATIO_BP) {
            HorizonTouchAxisOwner.HORIZONTAL_ROW_SWIPE
        } else {
            HorizonTouchAxisOwner.VERTICAL_RIVER_OR_HORIZON
        }
    }
}

data class RoomDraft(
    val text: String = "",
    val hasVoiceDraft: Boolean = false,
) {
    val isNonEmpty: Boolean
        get() = text.isNotEmpty() || hasVoiceDraft
}

data class SentRoomMessage(
    val recipientPeerId: String,
    val text: String,
    val hadVoiceDraft: Boolean,
)

/**
 * Per-contact isolated `roomDrafts[peer]` buffer and visual tether invariant for `2×` VipiTown /
 * "The Room" shared bottom composer.
 */
class HorizonRoomDraftStore(initialActivePeerId: String? = null) {
    var activePeerId: String? = initialActivePeerId
        private set

    var lens: String = "town"
        private set

    private val roomDrafts = LinkedHashMap<String, RoomDraft>()

    val tetherTargetPeerId: String?
        get() = activePeerId

    val sendPillAvatarPeerId: String?
        get() = activePeerId

    fun activeDraft(): RoomDraft = activePeerId?.let { roomDrafts[it] } ?: RoomDraft()

    fun savedDraftPeers(): Set<String> =
        roomDrafts.entries.filter { it.value.isNonEmpty }.mapTo(LinkedHashSet()) { it.key }

    fun toggleLens(): String {
        lens = if (lens == "town") "bubbles" else "town"
        return lens
    }

    fun updateActiveDraft(text: String, hasVoiceDraft: Boolean = false) {
        val peer = activePeerId ?: return
        val draft = RoomDraft(text = text, hasVoiceDraft = hasVoiceDraft)
        if (draft.isNonEmpty) roomDrafts[peer] = draft else roomDrafts.remove(peer)
    }

    /** Switches recipient target, stashing the previous draft and emitting a selection tick. */
    fun selectPeer(newPeerId: String): Boolean {
        val changed = activePeerId != newPeerId
        activePeerId = newPeerId
        return changed
    }

    fun sendActiveDraft(): SentRoomMessage? {
        val peer = activePeerId ?: return null
        val draft = roomDrafts[peer] ?: return null
        if (!draft.isNonEmpty) return null
        roomDrafts.remove(peer)
        return SentRoomMessage(
            recipientPeerId = peer,
            text = draft.text,
            hadVoiceDraft = draft.hasVoiceDraft,
        )
    }

    fun clearAll() {
        activePeerId = null
        roomDrafts.clear()
    }
}

enum class OmnibarRouteKind(val wire: String) {
    OPEN_CAPABILITY_ATLAS("open_capability_atlas"),
    FILTER_OR_OPEN_PEER("filter_or_open_peer"),
    ROUTE_WAYFINDER("route_wayfinder"),
    ROUTE_ME_COMMAND("route_me_command"),
    ROUTE_ME_JOURNAL("route_me_journal"),
    SEARCH_PEOPLE_AND_MESSAGES("search_people_and_messages"),
}

data class OmnibarRouteDecision(
    val kind: OmnibarRouteKind,
    val matchedPeerId: String? = null,
    val meIntent: MeBotIntent? = null,
    val isE2eeSurface: Boolean = true,
    val offersSaveToMeChip: Boolean = false,
)

/** Zero-tab Bottom Universal Omnibar deterministic router (replaces vertical `.searchable`). */
object HorizonOmnibarRouter {
    private val wayfinderPrefixes = listOf("wayfind ", "wayfinder", "traffic", "commute", "eta to ")

    fun route(
        rawInput: String,
        openAtlasTapped: Boolean,
        meEngine: MeBotEngine,
    ): OmnibarRouteDecision {
        if (openAtlasTapped || rawInput.trim() == "[atlas]") {
            return OmnibarRouteDecision(kind = OmnibarRouteKind.OPEN_CAPABILITY_ATLAS)
        }
        val folded = MeBotNormalizer.foldText(rawInput)
        if (folded.isEmpty()) {
            return OmnibarRouteDecision(kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES)
        }
        if (wayfinderPrefixes.any { folded == it.trim() || folded.startsWith(it) }) {
            return OmnibarRouteDecision(
                kind = OmnibarRouteKind.ROUTE_WAYFINDER,
                isE2eeSurface = false,
            )
        }
        if (folded.startsWith("@")) {
            val handle = folded.removePrefix("@").substringBefore(' ')
            val peer =
                meEngine.contacts.firstOrNull { MeBotNormalizer.foldText(it.handle) == handle }
            if (peer != null) {
                return OmnibarRouteDecision(
                    kind = OmnibarRouteKind.FILTER_OR_OPEN_PEER,
                    matchedPeerId = peer.id,
                )
            }
        }
        val exactContact =
            meEngine.contacts.singleOrNull {
                MeBotNormalizer.foldText(it.displayName) == folded ||
                    MeBotNormalizer.foldText(it.handle) == folded
            }
        if (exactContact != null) {
            return OmnibarRouteDecision(
                kind = OmnibarRouteKind.FILTER_OR_OPEN_PEER,
                matchedPeerId = exactContact.id,
            )
        }

        val probe =
            MeBotEngine(
                knownLanguage = meEngine.knownLanguage,
                targetLanguage = meEngine.targetLanguage,
                initialContacts = meEngine.contacts,
                initialVault = meEngine.vault,
            )
        val result = probe.processInput(rawInput)
        if (
            result.intent != MeBotIntent.JOURNAL_CAPTURE &&
                result.confidenceBp >= MeBotEngine.TAU_DIRECT_BP
        ) {
            return OmnibarRouteDecision(
                kind = OmnibarRouteKind.ROUTE_ME_COMMAND,
                meIntent = result.intent,
            )
        }
        if (result.narrativeCaptured || folded.startsWith("note:") || folded.contains(" #")) {
            return OmnibarRouteDecision(
                kind = OmnibarRouteKind.ROUTE_ME_JOURNAL,
                meIntent = MeBotIntent.JOURNAL_CAPTURE,
            )
        }
        return OmnibarRouteDecision(
            kind = OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES,
            offersSaveToMeChip = true,
        )
    }
}

enum class HorizonPresenceZone(val wire: String) {
    HOME("home"),
    WORK("work"),
    CAFE("cafe"),
    MARKET("market"),
    PARK("park"),
    GYM("gym"),
    TRANSIT("transit"),
    TRAVEL("travel"),
    STUDY("study"),
    SLEEPING("sleeping"),
    QUIET_OFF_MAP("quiet_off_map");

    companion object {
        fun fromWire(raw: String?): HorizonPresenceZone? = entries.firstOrNull { it.wire == raw }
    }
}

data class PresenceManualException(
    val zone: HorizonPresenceZone,
    val vibe: String,
    val expiresAtMs: Long,
    val pausedQuiet: Boolean = false,
)

data class PresenceLocalGeofenceState(
    val zone: HorizonPresenceZone,
    val enteredAtMs: Long?,
    val exitedAtMs: Long? = null,
)

data class PresenceResolution(
    val zone: HorizonPresenceZone,
    val vibe: String,
    val sourceTier: String,
    val aroundUntilMs: Long?,
    val emitsBroadcast: Boolean,
    val canViewLivePeerOccupancy: Boolean,
)

/**
 * Deterministic 3-tier `LocalPresenceArbiter` (`Manual TTL Exception > Local Geofence w/ 3m dwell >
 * Unified LocalRoutine`) + zero-budget Widget auto-decay timeline generator.
 */
object LocalPresenceArbiter {
    const val GEOFENCE_DWELL_MS = 180_000L
    const val MAX_BROADCAST_TTL_MS = 12L * 60L * 60L * 1_000L

    fun resolve(
        nowMs: Long,
        localMinuteOfDay: Int,
        localDayBit: Int,
        manualException: PresenceManualException?,
        geofence: PresenceLocalGeofenceState?,
        routineWindows: Map<RoutineWindowKind, RoutineWindowSpec>,
    ): PresenceResolution {
        if (manualException != null && nowMs < manualException.expiresAtMs) {
            if (
                manualException.pausedQuiet ||
                    manualException.zone == HorizonPresenceZone.QUIET_OFF_MAP
            ) {
                return PresenceResolution(
                    zone = HorizonPresenceZone.QUIET_OFF_MAP,
                    vibe = "quiet",
                    sourceTier = "manual_exception",
                    aroundUntilMs = manualException.expiresAtMs,
                    emitsBroadcast = false,
                    canViewLivePeerOccupancy = false,
                )
            }
            val clampedUntil = minOf(manualException.expiresAtMs, nowMs + MAX_BROADCAST_TTL_MS)
            return PresenceResolution(
                zone = manualException.zone,
                vibe = manualException.vibe,
                sourceTier = "manual_exception",
                aroundUntilMs = clampedUntil,
                emitsBroadcast = true,
                canViewLivePeerOccupancy = true,
            )
        }

        if (geofence != null && isGeofenceSettledActive(nowMs, geofence)) {
            return PresenceResolution(
                zone = geofence.zone,
                vibe = if (geofence.zone == HorizonPresenceZone.WORK) "focus" else "around",
                sourceTier = "local_geofence",
                aroundUntilMs = nowMs + 2L * 60L * 60L * 1_000L,
                emitsBroadcast = true,
                canViewLivePeerOccupancy = true,
            )
        }

        val activeRoutine = findActiveRoutineKind(localMinuteOfDay, localDayBit, routineWindows)
        val (zone, vibe) =
            when (activeRoutine) {
                RoutineWindowKind.DOWNTIME -> HorizonPresenceZone.SLEEPING to "sleeping"
                RoutineWindowKind.FOCUS -> HorizonPresenceZone.WORK to "focus"
                RoutineWindowKind.LUNCH -> HorizonPresenceZone.CAFE to "relaxed"
                RoutineWindowKind.AFTER_WORK,
                null -> HorizonPresenceZone.HOME to "relaxed"
            }
        return PresenceResolution(
            zone = zone,
            vibe = vibe,
            sourceTier = "default_routine",
            aroundUntilMs = nowMs + 4L * 60L * 60L * 1_000L,
            emitsBroadcast = true,
            canViewLivePeerOccupancy = true,
        )
    }

    private fun isGeofenceSettledActive(nowMs: Long, gf: PresenceLocalGeofenceState): Boolean {
        val entered = gf.enteredAtMs ?: return false
        if (nowMs - entered < GEOFENCE_DWELL_MS) return false
        val exited = gf.exitedAtMs
        if (exited != null && nowMs - exited >= GEOFENCE_DWELL_MS) return false
        return true
    }

    private fun findActiveRoutineKind(
        minuteOfDay: Int,
        dayBit: Int,
        windows: Map<RoutineWindowKind, RoutineWindowSpec>,
    ): RoutineWindowKind? {
        val order =
            listOf(
                RoutineWindowKind.DOWNTIME,
                RoutineWindowKind.FOCUS,
                RoutineWindowKind.LUNCH,
                RoutineWindowKind.AFTER_WORK,
            )
        for (kind in order) {
            val spec = windows[kind] ?: continue
            if ((spec.daysMask and dayBit) == 0) continue
            val inWindow =
                if (spec.startMin <= spec.endMin) {
                    minuteOfDay in spec.startMin until spec.endMin
                } else {
                    minuteOfDay >= spec.startMin || minuteOfDay < spec.endMin
                }
            if (inWindow) return kind
        }
        return null
    }

    /**
     * Generates deterministic pre-scheduled WidgetKit / Glance auto-decay snapshot timestamps
     * (`+15m`, `+30m` freshness steps + exact `aroundUntilMs` expiry) spending zero reload budget.
     */
    fun buildWidgetAutoDecaySchedule(nowMs: Long, peerAroundUntilMs: List<Long>): List<Long> {
        val step15 = 15L * 60L * 1_000L
        val step30 = 30L * 60L * 1_000L
        val points = sortedSetOf(nowMs)
        for (until in peerAroundUntilMs) {
            if (until <= nowMs) continue
            if (nowMs + step15 < until) points += nowMs + step15
            if (nowMs + step30 < until) points += nowMs + step30
            points += until
        }
        return points.toList()
    }
}
