package co.fallsoft.vipi.app

import co.fallsoft.vipi.horizon.LivingHorizonPhysics
import kotlin.math.abs

/**
 * Bounded live vertical altitudes of Vipi's Root Spatial Shell (`-3 ↔ -2 ↔ -1 ↔ 0 ↔ +0.5 ↔ +1`).
 */
internal enum class SpatialFloor(val wireId: String, val rank: Int, val altitude: Double) {
    MINUS_3_PRIVACY_ACCOUNT("floor_minus_3_privacy_account", -3, -3.0),
    MINUS_2_ROUTINE_SOUNDS("floor_minus_2_routine_sounds", -2, -2.0),
    MINUS_1_ME("floor_minus_1_me", -1, -1.0),
    ZERO_CHATS("floor_0_chats", 0, 0.0),
    PLUS_0_5_HORIZON("floor_plus_0_5_horizon", 1, 0.5),
    PLUS_1_BROADCASTS("floor_plus_1_broadcasts", 2, 1.0);

    companion object {
        const val MIN_RANK = -3
        const val MAX_RANK = 2

        fun fromRankClamped(rank: Int): SpatialFloor =
            when (rank.coerceIn(MIN_RANK, MAX_RANK)) {
                -3 -> MINUS_3_PRIVACY_ACCOUNT
                -2 -> MINUS_2_ROUTINE_SOUNDS
                -1 -> MINUS_1_ME
                0 -> ZERO_CHATS
                1 -> PLUS_0_5_HORIZON
                else -> PLUS_1_BROADCASTS
            }
    }
}

/** Horizontal rooms on Floor `-1` (`[ Mirror Studio ] ← [ "Me" ] → [ Alone Time ]`). */
internal enum class FloorMinus1SideRoom(val wireId: String) {
    LEADING_MIRROR("mirror"),
    CENTER_ME("me"),
    TRAILING_ALONE_TIME("alone_time"),
}

/** Authentication tier governing guest-mode & signed-out spatial guards. */
internal enum class SpatialAuthTier(val wireId: String) {
    SIGNED_OUT("signed_out"),
    GUEST_STARTER("guest_starter"),
    FULL_ACCOUNT("full_account"),
}

/** Host screens/sheets triggered in 1 tap from Omnibar or `"Me"`. */
internal enum class SpatialAuxiliaryDestination(val wireId: String) {
    GRAMMAR("grammar"),
    CUSTOM_SOUNDS("custom_sounds"),
    ETIQUETTE("etiquette"),
    PLACE_RITUALS("place_rituals"),
    SETTINGS("settings"),
    BACKUP("backup"),
    GUEST_CLAIM_ACCOUNT("guest_claim_account"),
}

/**
 * Pure directional scroll policy enforcing the locked Spatial Floor Bidirectional Scroll Law: `+1
 * (Broadcasts) ↑ +0.5 (Living Horizon) ↑ 0 (Chats) ↓ -1 ("Me")`.
 *
 * - Pull DOWN (`dyPt > 0`, at top of floor) ascends UP one altitude (`-1 → 0 → +0.5 → +1`).
 * - Pull UP (`dyPt < 0`, at bottom of floor) descends DOWN one altitude (`+1 → +0.5 → 0 → -1`).
 */
internal object SpatialFloorTransitionEngine {
    const val ME_EXIT_SNAP_DISTANCE_PT = 68
    const val ME_EXIT_FLING_MIN_PULL_PT = 24
    const val ME_EXIT_FLING_VELOCITY_PT_PER_SEC = LivingHorizonPhysics.FLING_VELOCITY_PT_PER_SEC
    const val ME_TOP_SCROLL_TOLERANCE_PT = 4
    const val HORIZONTAL_SWIPE_MIN_PT = 72
    const val VERTICAL_DOMINANCE_RATIO = 1.5
    const val HORIZONTAL_DOMINANCE_RATIO = 1.25

    fun meExitPullFraction(
        pullDownPt: Int,
        isAtTop: Boolean,
        sideRoom: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME,
    ): Float {
        if (sideRoom != FloorMinus1SideRoom.CENTER_ME || !isAtTop || pullDownPt <= 0) return 0f
        return (pullDownPt.toFloat() / ME_EXIT_SNAP_DISTANCE_PT.toFloat()).coerceIn(0f, 1f)
    }

    fun shouldExitMeByTopPullRelease(
        pullDownPt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Boolean,
        sideRoom: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME,
    ): Boolean {
        if (sideRoom != FloorMinus1SideRoom.CENTER_ME || !isAtTop || pullDownPt <= 0) return false
        return pullDownPt >= ME_EXIT_SNAP_DISTANCE_PT ||
            (flingVelocityPtPerSec >= ME_EXIT_FLING_VELOCITY_PT_PER_SEC &&
                pullDownPt >= ME_EXIT_FLING_MIN_PULL_PT)
    }

    fun shouldExitMeByHeaderPullDown(
        dxPt: Int,
        dyPt: Int,
        isAtTop: Boolean,
        sideRoom: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME,
        flingVelocityPtPerSec: Int = 0,
    ): Boolean {
        if (dyPt <= 0) return false
        if (abs(dyPt).toDouble() <= abs(dxPt).toDouble() * VERTICAL_DOMINANCE_RATIO) return false
        return shouldExitMeByTopPullRelease(
            pullDownPt = dyPt,
            flingVelocityPtPerSec = flingVelocityPtPerSec,
            isAtTop = isAtTop,
            sideRoom = sideRoom,
        )
    }

    fun shouldStepMinus1Horizontal(dxPt: Int, dyPt: Int): Boolean =
        abs(dxPt) >= HORIZONTAL_SWIPE_MIN_PT &&
            abs(dxPt).toDouble() >= abs(dyPt).toDouble() * HORIZONTAL_DOMINANCE_RATIO

    private fun meetsStandardThreshold(distancePt: Int, velocityPtPerSec: Int): Boolean {
        if (distancePt <= 0) return false
        val ratioBp = (distancePt * 10_000) / LivingHorizonPhysics.STAGE_EXPAND_TRAVEL_PT
        return ratioBp >= LivingHorizonPhysics.SNAP_DETENT_BP ||
            (velocityPtPerSec >= LivingHorizonPhysics.FLING_VELOCITY_PT_PER_SEC &&
                ratioBp >= LivingHorizonPhysics.FLING_MIN_PULL_BP)
    }

    fun resolveVerticalTransition(
        currentFloor: SpatialFloor,
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Boolean = true,
        isAtBottom: Boolean = true,
        sideRoom: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME,
    ): SpatialFloor? {
        if (pullDistancePt > 0) {
            if (!isAtTop) return null
            val target = SpatialFloor.fromRankClamped(currentFloor.rank + 1)
            if (target == currentFloor) return null
            val allowed =
                if (currentFloor == SpatialFloor.MINUS_1_ME) {
                    shouldExitMeByTopPullRelease(
                        pullDownPt = pullDistancePt,
                        flingVelocityPtPerSec = flingVelocityPtPerSec,
                        isAtTop = isAtTop,
                        sideRoom = sideRoom,
                    )
                } else {
                    meetsStandardThreshold(pullDistancePt, flingVelocityPtPerSec)
                }
            return if (allowed) target else null
        }
        if (pullDistancePt < 0) {
            if (!isAtBottom) return null
            if (
                currentFloor == SpatialFloor.MINUS_1_ME && sideRoom != FloorMinus1SideRoom.CENTER_ME
            ) {
                return null
            }
            val target = SpatialFloor.fromRankClamped(currentFloor.rank - 1)
            if (target == currentFloor) return null
            return if (meetsStandardThreshold(-pullDistancePt, -flingVelocityPtPerSec)) target
            else null
        }
        return null
    }
}
