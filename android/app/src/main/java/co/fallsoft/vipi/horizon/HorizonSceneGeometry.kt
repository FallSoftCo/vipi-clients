package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Solar watercolor sky phase along the 24-hour local civil clock. */
enum class HorizonSkyPhase(val wire: String) {
    DAWN("dawn"),
    DAYLIGHT("daylight"),
    GOLDEN_HOUR("golden_hour"),
    TWILIGHT("twilight"),
}

/** Architectural silhouette family shared between `+0.5` Horizon and `+2` VipiTown. */
enum class HorizonSilhouetteArchetype(val wire: String) {
    GABLE_HOME("gable_home"),
    STUDIO_OFFICE("studio_office"),
    CAFE_AWNING("cafe_awning"),
    PARK_CANOPY("park_canopy"),
    ARCHED_LIBRARY("arched_library"),
    PAVILION_GYM("pavilion_gym"),
    TRANSIT_STATION("transit_station"),
    MARKET_STALLS("market_stalls"),
    TRAVEL_TOWER("travel_tower"),
    QUIET_COTTAGE("quiet_cottage"),
}

/**
 * Illustrated VipiTown structure catalog (opaque `place_id` enums only; never venue names or raw
 * coordinates). Only structures with at least one active occupant are ever mounted.
 */
enum class HorizonStructureId(
    val wire: String,
    val archetype: HorizonSilhouetteArchetype,
) {
    HOME("home", HorizonSilhouetteArchetype.GABLE_HOME),
    OFFICE("office", HorizonSilhouetteArchetype.STUDIO_OFFICE),
    CAFE_BAKERY("cafe_bakery", HorizonSilhouetteArchetype.CAFE_AWNING),
    PARK("park", HorizonSilhouetteArchetype.PARK_CANOPY),
    LIBRARY("library", HorizonSilhouetteArchetype.ARCHED_LIBRARY),
    GYM_POOL("gym_pool", HorizonSilhouetteArchetype.PAVILION_GYM),
    TRAIN_SUBWAY("train_subway", HorizonSilhouetteArchetype.TRANSIT_STATION),
    MARKET_BAZAAR("market_bazaar", HorizonSilhouetteArchetype.MARKET_STALLS),
    AIRPORT("airport", HorizonSilhouetteArchetype.TRAVEL_TOWER),
    SLEEPING("sleeping", HorizonSilhouetteArchetype.QUIET_COTTAGE);

    companion object {
        fun fromPresenceZone(zone: HorizonPresenceZone): HorizonStructureId? =
            when (zone) {
                HorizonPresenceZone.HOME -> HOME
                HorizonPresenceZone.WORK -> OFFICE
                HorizonPresenceZone.CAFE -> CAFE_BAKERY
                HorizonPresenceZone.MARKET -> MARKET_BAZAAR
                HorizonPresenceZone.PARK -> PARK
                HorizonPresenceZone.GYM -> GYM_POOL
                HorizonPresenceZone.TRANSIT -> TRAIN_SUBWAY
                HorizonPresenceZone.TRAVEL -> AIRPORT
                HorizonPresenceZone.STUDY -> LIBRARY
                HorizonPresenceZone.SLEEPING -> SLEEPING
                HorizonPresenceZone.QUIET_OFF_MAP -> null
            }

        fun fromVipiTownZone(zone: VipiTownZone): HorizonStructureId =
            when (zone) {
                VipiTownZone.HOME -> HOME
                VipiTownZone.WORK -> OFFICE
                VipiTownZone.CAFE -> CAFE_BAKERY
                VipiTownZone.MARKET -> MARKET_BAZAAR
                VipiTownZone.PARK -> PARK
                VipiTownZone.GYM -> GYM_POOL
                VipiTownZone.TRANSIT -> TRAIN_SUBWAY
                VipiTownZone.TRAVEL -> AIRPORT
                VipiTownZone.STUDY -> LIBRARY
                VipiTownZone.SLEEPING -> SLEEPING
            }
    }
}

/** Opaque 32-bit ARGB color stops for the watercolor sky, horizon hills, and solar lamp. */
data class HorizonSkyWash(
    val phase: HorizonSkyPhase,
    val zenithArgb: Long,
    val upperMidArgb: Long,
    val lowerMidArgb: Long,
    val horizonGlowArgb: Long,
    val distantHillArgb: Long,
    val foregroundMeadowArgb: Long,
    val lampCoreArgb: Long,
    val lampHaloArgb: Long,
    val structureInkArgb: Long,
    val structureFillArgb: Long,
    val windowWarmGlowArgb: Long,
    val paperGrainAlpha: Float,
    val ritualVignetteAlpha: Float,
    val isSanctuaryDesaturated: Boolean,
)

/** Active peer presence projected onto the Floor `+0.5` Living Horizon. */
data class HorizonPeerPresence(
    val peerId: String,
    val displayName: String,
    val zone: HorizonPresenceZone,
    val structureOverride: HorizonStructureId? = null,
    val localMinuteOfDay: Int? = null,
    val isWalkieReady: Boolean = false,
    val hasActiveChatter: Boolean = false,
    val avatarSlot: Int = 0,
    val avatarJpeg: ByteArray? = null,
    val aroundUntilMs: Long? = null,
    val mirrorIdentity: MirrorIdentityDescriptor? = null,
) {
    fun resolvedStructure(nowMs: Long): HorizonStructureId? {
        if (aroundUntilMs != null && aroundUntilMs <= nowMs) return null
        if (zone == HorizonPresenceZone.QUIET_OFF_MAP) return null
        return structureOverride ?: HorizonStructureId.fromPresenceZone(zone)
    }
}

/** Waiting `+1 Broadcasts` preview item rendered inside the floating thought-bubble cluster. */
data class HorizonBroadcastBubbleItem(
    val senderId: String,
    val senderName: String,
    val avatarSlot: Int = 0,
    val isFresh: Boolean = true,
)

/** Summary of an active First-Friday `Parcel` resting on the Horizon meadow. */
data class HorizonParcelSummary(
    val parcelId: String,
    val sequenceNumber: Int,
    val title: String,
    val cardCount: Int,
)

/** Interactive try-it card kind inside the transient `Parcel` unwrap slot (`<= 3` cards). */
enum class HorizonParcelSandboxKind(val wire: String) {
    WALKIE_SQUELCH_PUCK("walkie_squelch_puck"),
    VIDEO_CIRCLE_LOOP("video_circle_loop"),
    CUTOUT_STICKER_LIFT("cutout_sticker_lift"),
    DEPTH_SWIPE_MINI("depth_swipe_mini"),
    SPOILER_SHIMMER_RUB("spoiler_shimmer_rub"),
}

/** Single hands-on try-it card inside a First-Friday `Parcel` (`15-20s` muscle-memory exercise). */
data class HorizonParcelCardSpec(
    val cardId: String,
    val title: String,
    val prompt: String,
    val sandboxKind: HorizonParcelSandboxKind,
    val estimatedSeconds: Int = 18,
)

/** Complete specification for a First-Friday `Parcel` release. */
data class HorizonParcelSpec(
    val parcelId: String,
    val sequenceNumber: Int,
    val title: String,
    val cards: List<HorizonParcelCardSpec>,
) {
    /** Enforces the hard anti-nagging cap of at most 3 interactive cards (`<= 60s` total). */
    val cappedCards: List<HorizonParcelCardSpec>
        get() = cards.take(HorizonParcelStateMachine.MAX_TRY_IT_CARDS)

    val totalEstimatedSeconds: Int
        get() =
            cappedCards
                .sumOf { it.estimatedSeconds.coerceIn(5, 20) }
                .coerceAtMost(HorizonParcelStateMachine.MAX_TOTAL_DURATION_SECONDS)

    fun toSummary(): HorizonParcelSummary =
        HorizonParcelSummary(
            parcelId = parcelId,
            sequenceNumber = sequenceNumber,
            title = title,
            cardCount = cappedCards.size,
        )
}

/** Pure deterministic state for the transient First-Friday `Parcel` unwrap slot. */
data class HorizonParcelSessionState(
    val parcel: HorizonParcelSpec? = null,
    val dismissedParcelIds: Set<String> = emptySet(),
    val completedParcelIds: Set<String> = emptySet(),
    val archivedPreInstallParcelIds: Set<String> = emptySet(),
    val triedCardIds: Set<String> = emptySet(),
    val isUnwrapOpen: Boolean = false,
    val activeCardIndex: Int = 0,
    val waxSealPopAnimated: Boolean = false,
    val showsQuietArchiveNote: Boolean = false,
    val osBadgeDelta: Int = 0,
    val telemetryRequestsEmitted: Int = 0,
) {
    val isMountedInHorizon: Boolean
        get() {
            val active = parcel ?: return false
            if (active.cappedCards.isEmpty()) return false
            return active.parcelId !in dismissedParcelIds &&
                active.parcelId !in completedParcelIds &&
                active.parcelId !in archivedPreInstallParcelIds
        }

    val visibleCards: List<HorizonParcelCardSpec>
        get() = parcel?.cappedCards.orEmpty()
}

/**
 * Pure state machine governing First-Friday `Parcel` visibility, 1-tap unwrap, card interaction,
 * and 1-tap permanent vanish (`0` OS badge delta, `0` server telemetry).
 */
object HorizonParcelStateMachine {
    const val MAX_TRY_IT_CARDS = 3
    const val MAX_TOTAL_DURATION_SECONDS = 60

    fun initial(
        parcel: HorizonParcelSpec?,
        dismissedParcelIds: Set<String> = emptySet(),
        completedParcelIds: Set<String> = emptySet(),
        archivedPreInstallParcelIds: Set<String> = emptySet(),
    ): HorizonParcelSessionState =
        HorizonParcelSessionState(
            parcel = parcel,
            dismissedParcelIds = dismissedParcelIds,
            completedParcelIds = completedParcelIds,
            archivedPreInstallParcelIds = archivedPreInstallParcelIds,
        )

    fun unwrap(
        state: HorizonParcelSessionState,
        reduceMotion: Boolean,
    ): HorizonParcelSessionState {
        if (!state.isMountedInHorizon) return state
        return state.copy(
            isUnwrapOpen = true,
            activeCardIndex = 0,
            waxSealPopAnimated = !reduceMotion,
            showsQuietArchiveNote = false,
            osBadgeDelta = 0,
            telemetryRequestsEmitted = 0,
        )
    }

    fun selectCard(
        state: HorizonParcelSessionState,
        index: Int,
    ): HorizonParcelSessionState {
        val cards = state.visibleCards
        if (!state.isUnwrapOpen || cards.isEmpty()) return state
        return state.copy(
            activeCardIndex = index.coerceIn(0, cards.lastIndex),
            osBadgeDelta = 0,
            telemetryRequestsEmitted = 0,
        )
    }

    fun markCardTried(
        state: HorizonParcelSessionState,
        cardId: String,
    ): HorizonParcelSessionState {
        val cards = state.visibleCards
        if (cards.none { it.cardId == cardId }) return state
        return state.copy(
            triedCardIds = state.triedCardIds + cardId,
            osBadgeDelta = 0,
            telemetryRequestsEmitted = 0,
        )
    }

    /**
     * 1-tap permanent dismiss: vanishes the Parcel from the Horizon forever into `"Me"` / Atlas.
     */
    fun dismissPermanently(state: HorizonParcelSessionState): HorizonParcelSessionState {
        val active = state.parcel ?: return state
        return state.copy(
            dismissedParcelIds = state.dismissedParcelIds + active.parcelId,
            isUnwrapOpen = false,
            waxSealPopAnimated = false,
            showsQuietArchiveNote = true,
            osBadgeDelta = 0,
            telemetryRequestsEmitted = 0,
        )
    }

    /** 1-tap permanent completion: retires the transient slot so `+0.5` pages straight to `+1`. */
    fun completePermanently(state: HorizonParcelSessionState): HorizonParcelSessionState {
        val active = state.parcel ?: return state
        return state.copy(
            completedParcelIds = state.completedParcelIds + active.parcelId,
            isUnwrapOpen = false,
            waxSealPopAnimated = false,
            showsQuietArchiveNote = true,
            osBadgeDelta = 0,
            telemetryRequestsEmitted = 0,
        )
    }

    fun acknowledgeArchiveNote(state: HorizonParcelSessionState): HorizonParcelSessionState =
        state.copy(showsQuietArchiveNote = false)
}

/** Positioned draggable Sun / Moon Lamp representing your own `LocalRoutine` orb. */
data class HorizonLampLayout(
    val centerXPt: Float,
    val centerYPt: Float,
    val radiusPt: Float,
    val haloRadiusPt: Float,
    val isMoonLamp: Boolean,
    val quantizedMinuteOfDay: Int,
    val formattedClock: String,
    val routineWindowKind: RoutineWindowKind,
    val routineZone: VipiTownZone,
    val routineVibe: VipiTownVibe,
)

/** Positioned occupied-only VipiTown architectural silhouette along the horizon ridge. */
data class HorizonStructureLayout(
    val structureId: HorizonStructureId,
    val centerXPt: Float,
    val baselineYPt: Float,
    val widthPt: Float,
    val heightPt: Float,
    val opacity: Float,
    val occupantPeerIds: List<String>,
)

/** Positioned friend orb (`96×96` at full fill `expandFraction == 1f`). */
data class HorizonPeerOrbLayout(
    val peerId: String,
    val displayName: String,
    val monogram: String,
    val structureId: HorizonStructureId,
    val centerXPt: Float,
    val centerYPt: Float,
    val diameterPt: Float,
    val avatarSlot: Int,
    val avatarJpeg: ByteArray?,
    val isWalkieReady: Boolean,
    val audioRippleRings: Int,
    val showsChatterBubble: Boolean,
    val mirrorIdentity: MirrorIdentityDescriptor? = null,
)

/** Positioned Broadcast thought-bubble cluster (`+1 Broadcasts` glanceable density preview). */
data class HorizonBroadcastClusterLayout(
    val centerXPt: Float,
    val centerYPt: Float,
    val widthPt: Float,
    val heightPt: Float,
    val totalCount: Int,
    val previewMonograms: List<String>,
    val previewAvatarSlots: List<Int>,
    val hasFreshBroadcast: Boolean,
)

/** Positioned folded-envelope pebble for held Etiquette `push_wakes` alerts (`heldCount > 0`). */
data class HorizonEnvelopePebbleLayout(
    val centerXPt: Float,
    val centerYPt: Float,
    val widthPt: Float,
    val heightPt: Float,
    val heldCount: Int,
)

/** Positioned Wayfinder edge road shimmer (`commuteDelayMinutes >= 6` only). */
data class HorizonWayfinderShimmerLayout(
    val startXPt: Float,
    val endXPt: Float,
    val baselineYPt: Float,
    val delayMinutes: Int,
)

/** Positioned prominent wrapped First-Friday `Parcel` resting on the foreground meadow. */
data class HorizonWrappedParcelLayout(
    val centerXPt: Float,
    val centerYPt: Float,
    val widthPt: Float,
    val heightPt: Float,
    val summary: HorizonParcelSummary,
)

/** Input bundle for computing a complete `HorizonSceneLayout` (keeps parameter count compact). */
data class HorizonSceneInput(
    val viewportWidthPt: Float,
    val viewportHeightPt: Float,
    val expandFraction: Float,
    val localMinuteOfDay: Int,
    val isRtl: Boolean = false,
    val darkTheme: Boolean = false,
    val reduceMotion: Boolean = false,
    val aloneTimeActive: Boolean = false,
    val activeRitualWindow: Boolean = false,
    val compactedRiver: Boolean = false,
    val peers: List<HorizonPeerPresence> = emptyList(),
    val broadcastItems: List<HorizonBroadcastBubbleItem> = emptyList(),
    val heldAlertCount: Int = 0,
    val commuteDelayMinutes: Int = 0,
    val activeParcel: HorizonParcelSummary? = null,
    val nowMs: Long = 0L,
)

/** Complete resolved Floor `+0.5` 2D Living Horizon layout across `0f..1f` scroll-to-fill. */
data class HorizonSceneLayout(
    val expandFraction: Float,
    val canvasWidthPt: Float,
    val canvasHeightPt: Float,
    val horizonRidgeYPt: Float,
    val snapshot: HorizonSnapshot,
    val skyWash: HorizonSkyWash,
    val transitionDurationMs: Int,
    val isCalmEmptyDaySky: Boolean,
    val isRtl: Boolean,
    val reduceMotion: Boolean,
    val lamp: HorizonLampLayout,
    val structures: List<HorizonStructureLayout>,
    val peerOrbs: List<HorizonPeerOrbLayout>,
    val broadcastCluster: HorizonBroadcastClusterLayout?,
    val heldEnvelopePebble: HorizonEnvelopePebbleLayout?,
    val wayfinderShimmer: HorizonWayfinderShimmerLayout?,
    val wrappedParcel: HorizonWrappedParcelLayout?,
)

/** Result of dragging or tapping the Sun/Moon Lamp along the solar arc. */
data class HorizonRoutineDragAdjustment(
    val quantizedMinuteOfDay: Int,
    val formattedClock: String,
    val isMoonLamp: Boolean,
    val windowKind: RoutineWindowKind,
    val zone: VipiTownZone,
    val vibe: VipiTownVibe,
)

/**
 * Pure cross-platform geometry, solar-arc watercolor palette interpolation, occupied-only VipiTown
 * filtering, and `LocalRoutine` lamp mapping for Floor `+0.5`.
 */
object HorizonSceneGeometry {
    const val MIN_WAYFINDER_DELAY_MINUTES = 6
    const val FULL_FILL_ORB_DIAMETER_PT = 96f
    const val RESTING_ORB_DIAMETER_PT = 38f
    private const val MINUTES_PER_DAY = 1440
    private const val PHASE_BLEND_WINDOW_MIN = 45f

    private data class RawSkyPalette(
        val zenith: Long,
        val upperMid: Long,
        val lowerMid: Long,
        val horizonGlow: Long,
        val distantHill: Long,
        val meadow: Long,
        val lampCore: Long,
        val lampHalo: Long,
        val structureInk: Long,
        val structureFill: Long,
        val windowGlow: Long,
    )

    fun normalizeMinuteOfDay(rawMinute: Int): Int {
        val m = rawMinute % MINUTES_PER_DAY
        return if (m < 0) m + MINUTES_PER_DAY else m
    }

    fun classifySkyPhase(localMinuteOfDay: Int): HorizonSkyPhase {
        val minute = normalizeMinuteOfDay(localMinuteOfDay)
        return when {
            minute in 300 until 510 -> HorizonSkyPhase.DAWN
            minute in 510 until 990 -> HorizonSkyPhase.DAYLIGHT
            minute in 990 until 1200 -> HorizonSkyPhase.GOLDEN_HOUR
            else -> HorizonSkyPhase.TWILIGHT
        }
    }

    fun isMoonMinute(localMinuteOfDay: Int): Boolean {
        val minute = normalizeMinuteOfDay(localMinuteOfDay)
        return minute < 360 || minute >= 1140
    }

    fun formatClockHm(localMinuteOfDay: Int): String {
        val minute = normalizeMinuteOfDay(localMinuteOfDay)
        val hh = minute / 60
        val mm = minute % 60
        return "%02d:%02d".format(hh, mm)
    }

    fun monogramFor(displayName: String): String {
        val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "?"
        val first = parts.first().first().uppercaseChar().toString()
        val last = if (parts.size > 1) parts.last().first().uppercaseChar().toString() else ""
        return first + last
    }

    /** Continuous 1:1 scroll-to-fill height backed directly by `LivingHorizonPhysics`. */
    fun interpolatedHeightPt(
        expandFraction: Float,
        signals: HorizonAmbientSignals,
        fullViewportHeightPt: Float,
        compactedRiver: Boolean = false,
        reduceMotion: Boolean = false,
    ): Float {
        val clamped = expandFraction.coerceIn(0f, 1f)
        val baseSnapshot =
            LivingHorizonPhysics.initial(signals = signals, reduceMotion = reduceMotion)
        val restingPt =
            if (compactedRiver) LivingHorizonPhysics.HEIGHT_0X_PT.toFloat()
            else baseSnapshot.headerHeightPt.toFloat()
        val fullPt = max(fullViewportHeightPt, restingPt)
        return lerpFloat(restingPt, fullPt, clamped)
    }

    /** Maps a horizontal touch/drag coordinate to a 30-min quantized `LocalRoutine` window. */
    fun mapDragXToRoutineAdjustment(
        touchXPt: Float,
        canvasWidthPt: Float,
        isRtl: Boolean,
    ): HorizonRoutineDragAdjustment {
        val safeWidth = max(canvasWidthPt, 1f)
        val margin = safeWidth * 0.08f
        val usable = max(safeWidth - 2f * margin, 1f)
        val rawNorm = ((touchXPt - margin) / usable).coerceIn(0f, 1f)
        val solarProgress = if (isRtl) 1f - rawNorm else rawNorm
        val rawMinute = (solarProgress * MINUTES_PER_DAY.toFloat()).roundToInt()
        val rounded = LocalRoutineEngine.roundTo30Min(rawMinute) % MINUTES_PER_DAY
        return routineAdjustmentForMinute(rounded)
    }

    fun stepRoutineMinute(
        currentMinuteOfDay: Int,
        deltaMinutes: Int,
    ): HorizonRoutineDragAdjustment {
        val stepped = normalizeMinuteOfDay(currentMinuteOfDay + deltaMinutes)
        val rounded = LocalRoutineEngine.roundTo30Min(stepped) % MINUTES_PER_DAY
        return routineAdjustmentForMinute(rounded)
    }

    fun routineAdjustmentForMinute(localMinuteOfDay: Int): HorizonRoutineDragAdjustment {
        val minute = normalizeMinuteOfDay(localMinuteOfDay)
        val (kind, zone, vibe) =
            when {
                minute < 420 || minute >= 1320 ->
                    Triple(RoutineWindowKind.DOWNTIME, VipiTownZone.SLEEPING, VipiTownVibe.QUIET)
                minute in 540 until 720 || minute in 810 until 1020 ->
                    Triple(RoutineWindowKind.FOCUS, VipiTownZone.WORK, VipiTownVibe.FOCUS)
                minute in 720 until 810 ->
                    Triple(RoutineWindowKind.LUNCH, VipiTownZone.CAFE, VipiTownVibe.RELAXED)
                else -> Triple(RoutineWindowKind.AFTER_WORK, VipiTownZone.HOME, VipiTownVibe.AROUND)
            }
        return HorizonRoutineDragAdjustment(
            quantizedMinuteOfDay = minute,
            formattedClock = formatClockHm(minute),
            isMoonLamp = isMoonMinute(minute),
            windowKind = kind,
            zone = zone,
            vibe = vibe,
        )
    }

    /** Computes the solar arc `(x, y)` position for any `localMinuteOfDay` in `0..1439`. */
    fun solarArcPoint(
        localMinuteOfDay: Int,
        canvasWidthPt: Float,
        canvasHeightPt: Float,
        expandFraction: Float,
        isRtl: Boolean,
    ): Pair<Float, Float> {
        val clampedExpand = expandFraction.coerceIn(0f, 1f)
        val progress = normalizeMinuteOfDay(localMinuteOfDay) / MINUTES_PER_DAY.toFloat()
        val ltrXNorm = 0.10f + 0.80f * progress
        val xNorm = if (isRtl) 1f - ltrXNorm else ltrXNorm
        val arch = sin(progress * PI).toFloat()
        val lowYNorm = lerpFloat(0.56f, 0.46f, clampedExpand)
        val peakLiftNorm = lerpFloat(0.26f, 0.28f, clampedExpand)
        val yNorm = (lowYNorm - peakLiftNorm * arch).coerceIn(0.12f, 0.72f)
        return (canvasWidthPt * xNorm) to (canvasHeightPt * yNorm)
    }

    /** Resolves smooth watercolor sky stops with `Alone Time` Sanctuary desaturation shift. */
    fun resolveSkyWash(
        localMinuteOfDay: Int,
        darkTheme: Boolean,
        aloneTimeActive: Boolean,
        activeRitualWindow: Boolean,
        expandFraction: Float = 1f,
    ): HorizonSkyWash {
        val minute = normalizeMinuteOfDay(localMinuteOfDay)
        val primaryPhase = classifySkyPhase(minute)
        val (baseA, baseB, blendT) = phaseBlendPair(minute, darkTheme)
        var zenith = lerpArgb(baseA.zenith, baseB.zenith, blendT)
        var upperMid = lerpArgb(baseA.upperMid, baseB.upperMid, blendT)
        var lowerMid = lerpArgb(baseA.lowerMid, baseB.lowerMid, blendT)
        var horizonGlow = lerpArgb(baseA.horizonGlow, baseB.horizonGlow, blendT)
        var distantHill = lerpArgb(baseA.distantHill, baseB.distantHill, blendT)
        var meadow = lerpArgb(baseA.meadow, baseB.meadow, blendT)
        var lampCore = lerpArgb(baseA.lampCore, baseB.lampCore, blendT)
        var lampHalo = lerpArgb(baseA.lampHalo, baseB.lampHalo, blendT)
        var structureInk = lerpArgb(baseA.structureInk, baseB.structureInk, blendT)
        var structureFill = lerpArgb(baseA.structureFill, baseB.structureFill, blendT)
        var windowGlow = lerpArgb(baseA.windowGlow, baseB.windowGlow, blendT)

        if (aloneTimeActive) {
            val sanctuaryAnchor = if (darkTheme) 0xFF33292EL else 0xFFE9DFD4L
            zenith = desaturateTowardSanctuary(zenith, sanctuaryAnchor, 0.44f, 0.34f)
            upperMid = desaturateTowardSanctuary(upperMid, sanctuaryAnchor, 0.44f, 0.36f)
            lowerMid = desaturateTowardSanctuary(lowerMid, sanctuaryAnchor, 0.42f, 0.38f)
            horizonGlow = desaturateTowardSanctuary(horizonGlow, sanctuaryAnchor, 0.38f, 0.36f)
            distantHill = desaturateTowardSanctuary(distantHill, sanctuaryAnchor, 0.40f, 0.30f)
            meadow = desaturateTowardSanctuary(meadow, sanctuaryAnchor, 0.42f, 0.28f)
            lampCore = desaturateTowardSanctuary(lampCore, sanctuaryAnchor, 0.30f, 0.22f)
            lampHalo = desaturateTowardSanctuary(lampHalo, sanctuaryAnchor, 0.38f, 0.32f)
            structureFill = desaturateTowardSanctuary(structureFill, sanctuaryAnchor, 0.35f, 0.24f)
            windowGlow = desaturateTowardSanctuary(windowGlow, sanctuaryAnchor, 0.35f, 0.25f)
        }

        val clampedExpand = expandFraction.coerceIn(0f, 1f)
        val ritualAlpha = if (activeRitualWindow) lerpFloat(0.10f, 0.24f, clampedExpand) else 0f
        val grainAlpha = if (darkTheme) 0.036f else 0.045f

        return HorizonSkyWash(
            phase = primaryPhase,
            zenithArgb = zenith,
            upperMidArgb = upperMid,
            lowerMidArgb = lowerMid,
            horizonGlowArgb = horizonGlow,
            distantHillArgb = distantHill,
            foregroundMeadowArgb = meadow,
            lampCoreArgb = lampCore,
            lampHaloArgb = lampHalo,
            structureInkArgb = structureInk,
            structureFillArgb = structureFill,
            windowWarmGlowArgb = windowGlow,
            paperGrainAlpha = grainAlpha,
            ritualVignetteAlpha = ritualAlpha,
            isSanctuaryDesaturated = aloneTimeActive,
        )
    }

    /** Resolves the complete Floor `+0.5` scene layout with strict occupied-only honesty. */
    fun resolveScene(input: HorizonSceneInput): HorizonSceneLayout {
        val clampedExpand = input.expandFraction.coerceIn(0f, 1f)
        val width = max(input.viewportWidthPt, 120f)
        val activePeers = input.peers.filter { it.resolvedStructure(input.nowMs) != null }
        val signals =
            HorizonAmbientSignals(
                aroundPeerCount = activePeers.size + input.broadcastItems.size,
                activeRitualWindow = input.activeRitualWindow,
                untriedDropCount = if (input.activeParcel != null) 1 else 0,
                commuteDelayMinutes = input.commuteDelayMinutes,
            )
        val snapshot =
            buildContinuousSnapshot(
                signals = signals,
                expandFraction = clampedExpand,
                compactedRiver = input.compactedRiver,
                reduceMotion = input.reduceMotion,
            )
        val height =
            interpolatedHeightPt(
                expandFraction = clampedExpand,
                signals = signals,
                fullViewportHeightPt = input.viewportHeightPt,
                compactedRiver = input.compactedRiver,
                reduceMotion = input.reduceMotion,
            )
        val ridgeY = height * lerpFloat(0.76f, 0.68f, clampedExpand)
        val skyWash =
            resolveSkyWash(
                localMinuteOfDay = input.localMinuteOfDay,
                darkTheme = input.darkTheme,
                aloneTimeActive = input.aloneTimeActive,
                activeRitualWindow = input.activeRitualWindow,
                expandFraction = clampedExpand,
            )
        val lamp =
            resolveLampLayout(
                localMinuteOfDay = input.localMinuteOfDay,
                width = width,
                height = height,
                expand = clampedExpand,
                isRtl = input.isRtl,
            )
        val (structures, orbs) =
            resolveOccupiedStructuresAndOrbs(
                activePeers = activePeers,
                nowMs = input.nowMs,
                width = width,
                ridgeY = ridgeY,
                expand = clampedExpand,
                isRtl = input.isRtl,
            )
        val broadcastCluster =
            resolveBroadcastCluster(
                items = input.broadcastItems,
                width = width,
                height = height,
                expand = clampedExpand,
                isRtl = input.isRtl,
            )
        val pebble =
            resolveEnvelopePebble(
                heldCount = input.heldAlertCount,
                width = width,
                height = height,
                ridgeY = ridgeY,
                expand = clampedExpand,
                isRtl = input.isRtl,
            )
        val shimmer =
            resolveWayfinderShimmer(
                delayMinutes = input.commuteDelayMinutes,
                width = width,
                ridgeY = ridgeY,
                isRtl = input.isRtl,
            )
        val wrappedParcel =
            resolveWrappedParcel(
                parcel = input.activeParcel,
                width = width,
                height = height,
                ridgeY = ridgeY,
                expand = clampedExpand,
            )
        val durationMs =
            if (input.reduceMotion) LivingHorizonPhysics.REDUCED_MOTION_FADE_MS
            else LivingHorizonPhysics.SPRING_DURATION_MS

        return HorizonSceneLayout(
            expandFraction = clampedExpand,
            canvasWidthPt = width,
            canvasHeightPt = height,
            horizonRidgeYPt = ridgeY,
            snapshot = snapshot,
            skyWash = skyWash,
            transitionDurationMs = durationMs,
            isCalmEmptyDaySky = structures.isEmpty(),
            isRtl = input.isRtl,
            reduceMotion = input.reduceMotion,
            lamp = lamp,
            structures = structures,
            peerOrbs = orbs,
            broadcastCluster = broadcastCluster,
            heldEnvelopePebble = pebble,
            wayfinderShimmer = shimmer,
            wrappedParcel = wrappedParcel,
        )
    }

    private fun buildContinuousSnapshot(
        signals: HorizonAmbientSignals,
        expandFraction: Float,
        compactedRiver: Boolean,
        reduceMotion: Boolean,
    ): HorizonSnapshot {
        val base = LivingHorizonPhysics.initial(signals = signals, reduceMotion = reduceMotion)
        return when {
            expandFraction >= 0.5f ->
                LivingHorizonPhysics.onTapOrAccessibilityToggle(
                    current = base,
                    signals = signals,
                    reduceMotion = reduceMotion,
                )
            compactedRiver ->
                LivingHorizonPhysics.onRiverScroll(
                    current = base,
                    newScrollOffsetPt = LivingHorizonPhysics.COMPACT_SCROLL_PT,
                    signals = signals,
                    reduceMotion = reduceMotion,
                )
            else -> base
        }
    }

    private fun resolveLampLayout(
        localMinuteOfDay: Int,
        width: Float,
        height: Float,
        expand: Float,
        isRtl: Boolean,
    ): HorizonLampLayout {
        val rounded =
            LocalRoutineEngine.roundTo30Min(normalizeMinuteOfDay(localMinuteOfDay)) %
                MINUTES_PER_DAY
        val (cx, cy) = solarArcPoint(rounded, width, height, expand, isRtl)
        val adjustment = routineAdjustmentForMinute(rounded)
        val radius = lerpFloat(13f, 24f, expand)
        return HorizonLampLayout(
            centerXPt = cx,
            centerYPt = cy,
            radiusPt = radius,
            haloRadiusPt = radius * lerpFloat(1.9f, 2.5f, expand),
            isMoonLamp = adjustment.isMoonLamp,
            quantizedMinuteOfDay = adjustment.quantizedMinuteOfDay,
            formattedClock = adjustment.formattedClock,
            routineWindowKind = adjustment.windowKind,
            routineZone = adjustment.zone,
            routineVibe = adjustment.vibe,
        )
    }

    private fun resolveOccupiedStructuresAndOrbs(
        activePeers: List<HorizonPeerPresence>,
        nowMs: Long,
        width: Float,
        ridgeY: Float,
        expand: Float,
        isRtl: Boolean,
    ): Pair<List<HorizonStructureLayout>, List<HorizonPeerOrbLayout>> {
        if (activePeers.isEmpty()) return emptyList<HorizonStructureLayout>() to emptyList()
        val grouped = LinkedHashMap<HorizonStructureId, MutableList<HorizonPeerPresence>>()
        for (peer in activePeers) {
            val structureId = peer.resolvedStructure(nowMs) ?: continue
            grouped.getOrPut(structureId) { mutableListOf() }.add(peer)
        }
        if (grouped.isEmpty()) return emptyList<HorizonStructureLayout>() to emptyList()

        val entries = grouped.entries.toList()
        val count = entries.size
        val margin = width * 0.16f
        val span = max(width - 2f * margin, 1f)
        val structureWidth = lerpFloat(46f, 118f, expand)
        val structureHeight = lerpFloat(30f, 84f, expand)
        val structureOpacity = lerpFloat(0.28f, 1.0f, expand)
        val orbDiameter = lerpFloat(RESTING_ORB_DIAMETER_PT, FULL_FILL_ORB_DIAMETER_PT, expand)

        val structures = ArrayList<HorizonStructureLayout>(count)
        val orbs = ArrayList<HorizonPeerOrbLayout>(activePeers.size)

        entries.forEachIndexed { index, (structureId, occupants) ->
            val ltrFrac = if (count == 1) 0.5f else index.toFloat() / (count - 1).toFloat()
            val frac = if (isRtl) 1f - ltrFrac else ltrFrac
            val centerX = if (count == 1) width * 0.5f else margin + span * frac
            structures +=
                HorizonStructureLayout(
                    structureId = structureId,
                    centerXPt = centerX,
                    baselineYPt = ridgeY,
                    widthPt = structureWidth,
                    heightPt = structureHeight,
                    opacity = structureOpacity,
                    occupantPeerIds = occupants.map { it.peerId },
                )

            val occCount = occupants.size
            val spreadStep = min(orbDiameter * 0.78f, max(width / (activePeers.size + 2), 28f))
            occupants.forEachIndexed { occIdx, peer ->
                val centeredIdx = occIdx - (occCount - 1) / 2f
                val signedOffset = (if (isRtl) -centeredIdx else centeredIdx) * spreadStep
                val orbX =
                    (centerX + signedOffset).coerceIn(
                        orbDiameter * 0.55f,
                        width - orbDiameter * 0.55f,
                    )
                val arcLift = cos(centeredIdx * 0.45).toFloat() * lerpFloat(4f, 12f, expand)
                val orbY =
                    (ridgeY - structureHeight * 0.58f - orbDiameter * 0.34f - arcLift)
                        .coerceAtLeast(orbDiameter * 0.55f)
                orbs +=
                    HorizonPeerOrbLayout(
                        peerId = peer.peerId,
                        displayName = peer.displayName,
                        monogram = monogramFor(peer.displayName),
                        structureId = structureId,
                        centerXPt = orbX,
                        centerYPt = orbY,
                        diameterPt = orbDiameter,
                        avatarSlot = peer.avatarSlot.mod(4),
                        avatarJpeg = peer.avatarJpeg,
                        isWalkieReady = peer.isWalkieReady,
                        audioRippleRings = if (peer.isWalkieReady) 2 else 0,
                        showsChatterBubble = peer.hasActiveChatter,
                        mirrorIdentity = peer.mirrorIdentity,
                    )
            }
        }
        return structures to orbs
    }

    private fun resolveBroadcastCluster(
        items: List<HorizonBroadcastBubbleItem>,
        width: Float,
        height: Float,
        expand: Float,
        isRtl: Boolean,
    ): HorizonBroadcastClusterLayout? {
        if (items.isEmpty()) return null
        val clusterW = lerpFloat(64f, 128f, expand)
        val clusterH = lerpFloat(30f, 54f, expand)
        val ltrX = width - clusterW * 0.62f - 14f
        val cx = if (isRtl) width - ltrX else ltrX
        val cy = lerpFloat(height * 0.34f, height * 0.22f, expand).coerceAtLeast(clusterH * 0.6f)
        val top3 = items.take(3)
        return HorizonBroadcastClusterLayout(
            centerXPt = cx,
            centerYPt = cy,
            widthPt = clusterW,
            heightPt = clusterH,
            totalCount = items.size,
            previewMonograms = top3.map { monogramFor(it.senderName) },
            previewAvatarSlots = top3.map { it.avatarSlot.mod(4) },
            hasFreshBroadcast = items.any { it.isFresh },
        )
    }

    private fun resolveEnvelopePebble(
        heldCount: Int,
        width: Float,
        height: Float,
        ridgeY: Float,
        expand: Float,
        isRtl: Boolean,
    ): HorizonEnvelopePebbleLayout? {
        if (heldCount <= 0) return null
        val pebbleW = lerpFloat(42f, 56f, expand)
        val pebbleH = lerpFloat(28f, 38f, expand)
        val ltrX = 18f + pebbleW * 0.5f
        val cx = if (isRtl) width - ltrX else ltrX
        val cy = min(ridgeY + lerpFloat(6f, 26f, expand), height - pebbleH * 0.62f)
        return HorizonEnvelopePebbleLayout(
            centerXPt = cx,
            centerYPt = cy,
            widthPt = pebbleW,
            heightPt = pebbleH,
            heldCount = heldCount,
        )
    }

    private fun resolveWayfinderShimmer(
        delayMinutes: Int,
        width: Float,
        ridgeY: Float,
        isRtl: Boolean,
    ): HorizonWayfinderShimmerLayout? {
        if (delayMinutes < MIN_WAYFINDER_DELAY_MINUTES) return null
        val segWidth = min(width * 0.26f, 118f)
        val ltrStart = width - segWidth - 14f
        val ltrEnd = width - 14f
        val startX = if (isRtl) width - ltrStart else ltrStart
        val endX = if (isRtl) width - ltrEnd else ltrEnd
        return HorizonWayfinderShimmerLayout(
            startXPt = startX,
            endXPt = endX,
            baselineYPt = ridgeY + 4f,
            delayMinutes = delayMinutes,
        )
    }

    private fun resolveWrappedParcel(
        parcel: HorizonParcelSummary?,
        width: Float,
        height: Float,
        ridgeY: Float,
        expand: Float,
    ): HorizonWrappedParcelLayout? {
        if (parcel == null || parcel.cardCount <= 0) return null
        val cardW = min(width - 48f, lerpFloat(168f, 252f, expand))
        val cardH = lerpFloat(38f, 64f, expand)
        val cx = width * 0.5f
        val cy =
            lerpFloat(
                    ridgeY - 2f,
                    min(ridgeY + (height - ridgeY) * 0.48f, height - cardH * 0.72f),
                    expand,
                )
                .coerceIn(cardH * 0.55f, max(cardH * 0.55f, height - cardH * 0.58f))
        return HorizonWrappedParcelLayout(
            centerXPt = cx,
            centerYPt = cy,
            widthPt = cardW,
            heightPt = cardH,
            summary = parcel,
        )
    }

    private fun paletteForPhase(phase: HorizonSkyPhase, darkTheme: Boolean): RawSkyPalette =
        if (!darkTheme) {
            when (phase) {
                HorizonSkyPhase.DAWN ->
                    RawSkyPalette(
                        zenith = 0xFF6B5978L,
                        upperMid = 0xFFC78687L,
                        lowerMid = 0xFFF3BFAEL,
                        horizonGlow = 0xFFFFEFE0L,
                        distantHill = 0xFFD7AFA8L,
                        meadow = 0xFFEAD7CBL,
                        lampCore = 0xFFFFE5A3L,
                        lampHalo = 0xFFF7B9A1L,
                        structureInk = 0xFF472C3BL,
                        structureFill = 0xFFF5E5DAL,
                        windowGlow = 0xFFF7D58BL,
                    )
                HorizonSkyPhase.DAYLIGHT ->
                    RawSkyPalette(
                        zenith = 0xFFD7E5E3L,
                        upperMid = 0xFFEBE8E0L,
                        lowerMid = 0xFFF8ECDDL,
                        horizonGlow = 0xFFFFF8EFL,
                        distantHill = 0xFFD6CFC4L,
                        meadow = 0xFFEBDDD0L,
                        lampCore = 0xFFFFE39AL,
                        lampHalo = 0xFFFAD3A2L,
                        structureInk = 0xFF352233L,
                        structureFill = 0xFFFFF7EEL,
                        windowGlow = 0xFFF6DB8DL,
                    )
                HorizonSkyPhase.GOLDEN_HOUR ->
                    RawSkyPalette(
                        zenith = 0xFF8C5368L,
                        upperMid = 0xFFD17D74L,
                        lowerMid = 0xFFF4BAAAL,
                        horizonGlow = 0xFFFBE2BBL,
                        distantHill = 0xFFC3847BL,
                        meadow = 0xFFE5C4B5L,
                        lampCore = 0xFFFFE79EL,
                        lampHalo = 0xFFF7B28BL,
                        structureInk = 0xFF3D2232L,
                        structureFill = 0xFFF9E6DCL,
                        windowGlow = 0xFFFFDE8AL,
                    )
                HorizonSkyPhase.TWILIGHT ->
                    RawSkyPalette(
                        zenith = 0xFF281F31L,
                        upperMid = 0xFF463247L,
                        lowerMid = 0xFF6F4B5CL,
                        horizonGlow = 0xFFA27677L,
                        distantHill = 0xFF3A2939L,
                        meadow = 0xFF2D212CL,
                        lampCore = 0xFFFFF2D6L,
                        lampHalo = 0xFFC7A8BAL,
                        structureInk = 0xFFF4E4DBL,
                        structureFill = 0xFF3D2D3BL,
                        windowGlow = 0xFFF6D58EL,
                    )
            }
        } else {
            when (phase) {
                HorizonSkyPhase.DAWN ->
                    RawSkyPalette(
                        zenith = 0xFF241C2DL,
                        upperMid = 0xFF4E3446L,
                        lowerMid = 0xFF7B4E56L,
                        horizonGlow = 0xFFA36E6BL,
                        distantHill = 0xFF3B2935L,
                        meadow = 0xFF2B2029L,
                        lampCore = 0xFFFFE3A4L,
                        lampHalo = 0xFFB87874L,
                        structureInk = 0xFFF6E7E0L,
                        structureFill = 0xFF3C2B36L,
                        windowGlow = 0xFFF6D68BL,
                    )
                HorizonSkyPhase.DAYLIGHT ->
                    RawSkyPalette(
                        zenith = 0xFF242631L,
                        upperMid = 0xFF323640L,
                        lowerMid = 0xFF46424AL,
                        horizonGlow = 0xFF5D5053L,
                        distantHill = 0xFF342B34L,
                        meadow = 0xFF282028L,
                        lampCore = 0xFFFFE4A6L,
                        lampHalo = 0xFF9F8776L,
                        structureInk = 0xFFF9ECE4L,
                        structureFill = 0xFF382C36L,
                        windowGlow = 0xFFF2D48FL,
                    )
                HorizonSkyPhase.GOLDEN_HOUR ->
                    RawSkyPalette(
                        zenith = 0xFF2B1E2DL,
                        upperMid = 0xFF5A3546L,
                        lowerMid = 0xFF874D56L,
                        horizonGlow = 0xFFB3766AL,
                        distantHill = 0xFF422A35L,
                        meadow = 0xFF2E2029L,
                        lampCore = 0xFFFFE49FL,
                        lampHalo = 0xFFC57D6EL,
                        structureInk = 0xFFF9ECE4L,
                        structureFill = 0xFF422D37L,
                        windowGlow = 0xFFFFDC8EL,
                    )
                HorizonSkyPhase.TWILIGHT ->
                    RawSkyPalette(
                        zenith = 0xFF191420L,
                        upperMid = 0xFF292033L,
                        lowerMid = 0xFF3E2D42L,
                        horizonGlow = 0xFF5B4150L,
                        distantHill = 0xFF251C28L,
                        meadow = 0xFF1E1720L,
                        lampCore = 0xFFFFF0D4L,
                        lampHalo = 0xFF7D6880L,
                        structureInk = 0xFFF2E2D9L,
                        structureFill = 0xFF2F2330L,
                        windowGlow = 0xFFEEC97FL,
                    )
            }
        }

    private fun phaseBlendPair(
        minute: Int,
        darkTheme: Boolean,
    ): Triple<RawSkyPalette, RawSkyPalette, Float> {
        val current = classifySkyPhase(minute)
        val currentPalette = paletteForPhase(current, darkTheme)
        val boundaries =
            listOf(
                300 to (HorizonSkyPhase.TWILIGHT to HorizonSkyPhase.DAWN),
                510 to (HorizonSkyPhase.DAWN to HorizonSkyPhase.DAYLIGHT),
                990 to (HorizonSkyPhase.DAYLIGHT to HorizonSkyPhase.GOLDEN_HOUR),
                1200 to (HorizonSkyPhase.GOLDEN_HOUR to HorizonSkyPhase.TWILIGHT),
            )
        for ((boundary, pair) in boundaries) {
            val delta = minute - boundary
            if (kotlin.math.abs(delta) <= PHASE_BLEND_WINDOW_MIN) {
                val t =
                    ((delta + PHASE_BLEND_WINDOW_MIN) / (2f * PHASE_BLEND_WINDOW_MIN)).coerceIn(
                        0f,
                        1f,
                    )
                return Triple(
                    paletteForPhase(pair.first, darkTheme),
                    paletteForPhase(pair.second, darkTheme),
                    t,
                )
            }
        }
        return Triple(currentPalette, currentPalette, 0f)
    }

    fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
        start + (stop - start) * fraction.coerceIn(0f, 1f)

    fun lerpArgb(startArgb: Long, stopArgb: Long, fraction: Float): Long {
        val t = fraction.coerceIn(0f, 1f)
        val a0 = (startArgb ushr 24) and 0xFFL
        val r0 = (startArgb ushr 16) and 0xFFL
        val g0 = (startArgb ushr 8) and 0xFFL
        val b0 = startArgb and 0xFFL

        val a1 = (stopArgb ushr 24) and 0xFFL
        val r1 = (stopArgb ushr 16) and 0xFFL
        val g1 = (stopArgb ushr 8) and 0xFFL
        val b1 = stopArgb and 0xFFL

        val a = (a0 + ((a1 - a0) * t).roundToInt()).coerceIn(0L, 255L)
        val r = (r0 + ((r1 - r0) * t).roundToInt()).coerceIn(0L, 255L)
        val g = (g0 + ((g1 - g0) * t).roundToInt()).coerceIn(0L, 255L)
        val b = (b0 + ((b1 - b0) * t).roundToInt()).coerceIn(0L, 255L)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun desaturateTowardSanctuary(
        argb: Long,
        sanctuaryAnchorArgb: Long,
        grayMix: Float,
        anchorMix: Float,
    ): Long {
        val r = ((argb ushr 16) and 0xFFL).toFloat()
        val g = ((argb ushr 8) and 0xFFL).toFloat()
        val b = (argb and 0xFFL).toFloat()
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        val softR = lerpFloat(r, luma, grayMix).roundToInt().coerceIn(0, 255).toLong()
        val softG = lerpFloat(g, luma, grayMix).roundToInt().coerceIn(0, 255).toLong()
        val softB = lerpFloat(b, luma, grayMix).roundToInt().coerceIn(0, 255).toLong()
        val softened = (0xFFL shl 24) or (softR shl 16) or (softG shl 8) or softB
        return lerpArgb(softened, sanctuaryAnchorArgb, anchorMix)
    }
}
