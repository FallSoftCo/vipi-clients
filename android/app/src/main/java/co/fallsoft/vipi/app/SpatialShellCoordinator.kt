package co.fallsoft.vipi.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.horizon.HorizonAmbientSignals
import co.fallsoft.vipi.horizon.HorizonParcelSessionState
import co.fallsoft.vipi.horizon.HorizonParcelSpec
import co.fallsoft.vipi.horizon.HorizonParcelStateMachine
import co.fallsoft.vipi.horizon.HorizonZoomStage
import co.fallsoft.vipi.horizon.LivingHorizonPhysics
import co.fallsoft.vipi.horizon.UniversalOmnibarController
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeComposerMode
import co.fallsoft.vipi.mebot.MeDirectoryDestination
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorErasureTrigger
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.io.File

/** Shared Spatial Shell State Coordinator (`-3 ↔ -2 ↔ -1 ↔ 0 ↔ +0.5 ↔ +1`). */
internal class SpatialShellCoordinator(
    val meStore: MeSpaceStore,
    val aloneTimeStore: AloneTimeLocalStore,
    val mirrorVault: MirrorLocalVault,
    val broadcastsStore: BroadcastsLocalStore,
    initialAuthTier: SpatialAuthTier = SpatialAuthTier.FULL_ACCOUNT,
) {
    val omnibar = UniversalOmnibarController { meStore.engine }
    val usesTopPullDownSearch: Boolean = false

    var authTier by mutableStateOf(initialAuthTier)
        private set

    var currentFloor by mutableStateOf(SpatialFloor.ZERO_CHATS)
        private set

    var minus1SideRoom by mutableStateOf(FloorMinus1SideRoom.CENTER_ME)
        private set

    var horizonSnapshot by mutableStateOf(LivingHorizonPhysics.initial())
        private set

    var horizonExpandFraction by mutableFloatStateOf(0f)
        private set

    var horizonPanOffsetPt by mutableFloatStateOf(0f)
        private set

    var climbToBroadcastsPullFraction by mutableFloatStateOf(0f)
        private set

    var meExitPullFraction by mutableFloatStateOf(0f)
        private set

    var parcelSession by mutableStateOf(HorizonParcelSessionState())
        private set

    var inboxSearchQuery by mutableStateOf("")
        private set

    var pendingOpenPeerId by mutableStateOf<String?>(null)
        private set

    var pendingAuxiliaryDestination by mutableStateOf<SpatialAuxiliaryDestination?>(null)
        private set

    var openCustomSoundsOnFloor2 by mutableStateOf(false)
        private set

    var focusedBroadcastSenderId by mutableStateOf<String?>(null)
        private set

    var dismissedRitualMomentKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    var completedRitualMomentKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    private fun setFloor(
        floor: SpatialFloor,
        expand: Float,
        room: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME,
    ) {
        currentFloor = floor
        minus1SideRoom = room
        horizonExpandFraction = expand
        climbToBroadcastsPullFraction = 0f
        meExitPullFraction = 0f
        if (floor != SpatialFloor.PLUS_1_BROADCASTS) {
            focusedBroadcastSenderId = null
        }
    }

    fun syncAuthTier(userId: String?, isGuest: Boolean) {
        authTier =
            when {
                userId.isNullOrBlank() -> SpatialAuthTier.SIGNED_OUT
                isGuest -> SpatialAuthTier.GUEST_STARTER
                else -> SpatialAuthTier.FULL_ACCOUNT
            }
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            horizonPanOffsetPt = 0f
            if (currentFloor != SpatialFloor.ZERO_CHATS) {
                setFloor(SpatialFloor.ZERO_CHATS, 0f)
            }
        } else if (
            authTier == SpatialAuthTier.GUEST_STARTER &&
                currentFloor == SpatialFloor.PLUS_1_BROADCASTS
        ) {
            setFloor(SpatialFloor.PLUS_0_5_HORIZON, 1f)
        }
    }

    fun updateHorizonPanOffset(offsetPt: Float) {
        horizonPanOffsetPt = if (offsetPt.isFinite()) offsetPt else 0f
    }

    fun onRiverScroll(
        scrollOffsetPt: Int,
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Boolean = false,
    ) {
        if (currentFloor != SpatialFloor.ZERO_CHATS) return
        horizonSnapshot =
            LivingHorizonPhysics.onRiverScroll(
                horizonSnapshot,
                scrollOffsetPt.coerceAtLeast(0),
                signals,
                reduceMotion,
            )
    }

    fun onTopPullChanged(
        pullDistancePt: Int,
        gestureStartedAtTop: Boolean,
        riverScrollOffsetPt: Int = horizonSnapshot.riverScrollOffsetPt,
    ) {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            horizonExpandFraction = 0f
            climbToBroadcastsPullFraction = 0f
            meExitPullFraction = 0f
            return
        }
        val travel = LivingHorizonPhysics.STAGE_EXPAND_TRAVEL_PT.toFloat()
        when (currentFloor) {
            SpatialFloor.ZERO_CHATS -> {
                if (!canUnfoldTop(gestureStartedAtTop, riverScrollOffsetPt, pullDistancePt)) {
                    horizonExpandFraction = 0f
                    climbToBroadcastsPullFraction = 0f
                    return
                }
                horizonExpandFraction = (pullDistancePt / travel).coerceIn(0f, 1f)
                climbToBroadcastsPullFraction = 0f
            }
            SpatialFloor.PLUS_0_5_HORIZON ->
                if (pullDistancePt >= 0) {
                    horizonExpandFraction = 1f
                    climbToBroadcastsPullFraction = (pullDistancePt / travel).coerceIn(0f, 1f)
                } else {
                    climbToBroadcastsPullFraction = 0f
                    horizonExpandFraction = (1f + pullDistancePt / travel).coerceIn(0f, 1f)
                }
            SpatialFloor.MINUS_1_ME -> {
                meExitPullFraction =
                    SpatialFloorTransitionEngine.meExitPullFraction(
                        pullDownPt = pullDistancePt,
                        isAtTop = gestureStartedAtTop,
                        sideRoom = minus1SideRoom,
                    )
            }
            SpatialFloor.MINUS_2_ROUTINE_SOUNDS,
            SpatialFloor.MINUS_3_PRIVACY_ACCOUNT,
            SpatialFloor.PLUS_1_BROADCASTS -> Unit
        }
    }

    fun onVerticalPullRelease(
        pullDistancePt: Int,
        flingVelocityPtPerSec: Int,
        gestureStartedAtTop: Boolean,
        riverScrollOffsetPt: Int = horizonSnapshot.riverScrollOffsetPt,
        signals: HorizonAmbientSignals = HorizonAmbientSignals(),
        reduceMotion: Boolean = false,
        gestureStartedAtBottom: Boolean = true,
    ): Boolean {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            horizonExpandFraction = 0f
            climbToBroadcastsPullFraction = 0f
            return false
        }
        return when (currentFloor) {
            SpatialFloor.ZERO_CHATS ->
                releaseFromZeroChats(
                    pullDistancePt,
                    flingVelocityPtPerSec,
                    gestureStartedAtTop,
                    riverScrollOffsetPt,
                    signals,
                    reduceMotion,
                )
            SpatialFloor.PLUS_0_5_HORIZON ->
                releaseFromHorizon(pullDistancePt, flingVelocityPtPerSec, signals, reduceMotion)
            SpatialFloor.PLUS_1_BROADCASTS ->
                if (pullDistancePt < 0 && meetsThreshold(-pullDistancePt, -flingVelocityPtPerSec)) {
                    stepDownFromBroadcasts()
                    !reduceMotion
                } else false
            SpatialFloor.MINUS_1_ME ->
                if (pullDistancePt < 0) {
                    onBottomUpPullReleaseFromMe(
                        pullUpDistancePt = -pullDistancePt,
                        flingVelocityPtPerSec = flingVelocityPtPerSec,
                        isAtBottom = gestureStartedAtBottom,
                        reduceMotion = reduceMotion,
                    )
                } else {
                    onTopPullReleaseFromMe(
                        pullDownPt = pullDistancePt,
                        flingVelocityPtPerSec = flingVelocityPtPerSec,
                        isAtTop = gestureStartedAtTop,
                        reduceMotion = reduceMotion,
                    )
                }
            SpatialFloor.MINUS_2_ROUTINE_SOUNDS,
            SpatialFloor.MINUS_3_PRIVACY_ACCOUNT -> {
                val target =
                    SpatialFloorTransitionEngine.resolveVerticalTransition(
                        currentFloor = currentFloor,
                        pullDistancePt = pullDistancePt,
                        flingVelocityPtPerSec = flingVelocityPtPerSec,
                        isAtTop = gestureStartedAtTop,
                        isAtBottom = gestureStartedAtBottom,
                    ) ?: return false
                setFloor(target, 0f)
                !reduceMotion
            }
        }
    }

    private fun canUnfoldTop(startedAtTop: Boolean, offsetPt: Int, pullPt: Int): Boolean =
        startedAtTop && offsetPt <= 0 && pullPt > 0 && inboxSearchQuery.isBlank()

    private fun releaseFromZeroChats(
        pullPt: Int,
        velPt: Int,
        startedAtTop: Boolean,
        offsetPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): Boolean {
        climbToBroadcastsPullFraction = 0f
        if (!canUnfoldTop(startedAtTop, offsetPt, pullPt)) {
            horizonExpandFraction = 0f
            return false
        }
        horizonSnapshot =
            LivingHorizonPhysics.onVerticalPullRelease(
                horizonSnapshot.copy(riverScrollOffsetPt = 0),
                pullPt,
                velPt,
                true,
                signals,
                reduceMotion,
            )
        return if (horizonSnapshot.stage == HorizonZoomStage.EXPANDED_2X) {
            setFloor(SpatialFloor.PLUS_0_5_HORIZON, 1f)
            horizonSnapshot.emitsHapticDetentTick
        } else {
            horizonExpandFraction = 0f
            false
        }
    }

    private fun releaseFromHorizon(
        pullPt: Int,
        velPt: Int,
        signals: HorizonAmbientSignals,
        reduceMotion: Boolean,
    ): Boolean {
        climbToBroadcastsPullFraction = 0f
        if (pullPt > 0) {
            horizonExpandFraction = 1f
            if (!meetsThreshold(pullPt, velPt)) return false
            if (parcelSession.isMountedInHorizon && parcelSession.isUnwrapOpen) return false
            if (authTier == SpatialAuthTier.GUEST_STARTER) {
                pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
                return false
            }
            focusedBroadcastSenderId = null
            currentFloor = SpatialFloor.PLUS_1_BROADCASTS
            return !reduceMotion
        }
        if (pullPt < 0) {
            horizonSnapshot =
                LivingHorizonPhysics.onVerticalPullRelease(
                    horizonSnapshot.copy(stage = HorizonZoomStage.EXPANDED_2X),
                    pullPt,
                    velPt,
                    true,
                    signals,
                    reduceMotion,
                )
            if (horizonSnapshot.stage != HorizonZoomStage.EXPANDED_2X) {
                setFloor(SpatialFloor.ZERO_CHATS, 0f)
                return horizonSnapshot.emitsHapticDetentTick
            }
        }
        horizonExpandFraction = 1f
        return false
    }

    private fun meetsThreshold(distancePt: Int, velocityPtPerSec: Int): Boolean {
        if (distancePt <= 0) return false
        val ratioBp = (distancePt * 10_000) / LivingHorizonPhysics.STAGE_EXPAND_TRAVEL_PT
        return ratioBp >= LivingHorizonPhysics.SNAP_DETENT_BP ||
            (velocityPtPerSec >= LivingHorizonPhysics.FLING_VELOCITY_PT_PER_SEC &&
                ratioBp >= LivingHorizonPhysics.FLING_MIN_PULL_BP)
    }

    fun stepFloorVertically(deltaRank: Int) {
        if (deltaRank == 0) return
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        when (SpatialFloor.fromRankClamped(currentFloor.rank + deltaRank)) {
            SpatialFloor.MINUS_3_PRIVACY_ACCOUNT -> jumpToPrivacyAndAccount()
            SpatialFloor.MINUS_2_ROUTINE_SOUNDS -> jumpToRoutineAndSounds()
            SpatialFloor.MINUS_1_ME -> jumpToMe(FloorMinus1SideRoom.CENTER_ME)
            SpatialFloor.ZERO_CHATS -> jumpToChats()
            SpatialFloor.PLUS_0_5_HORIZON -> unfoldToHorizon()
            SpatialFloor.PLUS_1_BROADCASTS -> if (!openBroadcasts()) unfoldToHorizon()
        }
    }

    fun jumpToRoutineAndSounds(openCustomSounds: Boolean = false) {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        horizonSnapshot =
            horizonSnapshot.copy(savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt)
        openCustomSoundsOnFloor2 = openCustomSounds
        setFloor(SpatialFloor.MINUS_2_ROUTINE_SOUNDS, 0f)
    }

    fun consumeOpenCustomSoundsOnFloor2(): Boolean = openCustomSoundsOnFloor2.also {
        openCustomSoundsOnFloor2 = false
    }

    fun jumpToPrivacyAndAccount() {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        horizonSnapshot =
            horizonSnapshot.copy(savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt)
        setFloor(SpatialFloor.MINUS_3_PRIVACY_ACCOUNT, 0f)
    }

    fun onBottomUpPullReleaseFromMe(
        pullUpDistancePt: Int,
        flingVelocityPtPerSec: Int,
        isAtBottom: Boolean,
        reduceMotion: Boolean = false,
    ): Boolean {
        if (
            currentFloor != SpatialFloor.MINUS_1_ME ||
                minus1SideRoom != FloorMinus1SideRoom.CENTER_ME ||
                !isAtBottom ||
                !meetsThreshold(pullUpDistancePt, -flingVelocityPtPerSec)
        ) {
            return false
        }
        jumpToRoutineAndSounds()
        return !reduceMotion
    }

    fun jumpToMe(sideRoom: FloorMinus1SideRoom = FloorMinus1SideRoom.CENTER_ME) {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        horizonSnapshot =
            horizonSnapshot.copy(savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt)
        setFloor(SpatialFloor.MINUS_1_ME, 0f, sideRoom)
    }

    fun onTopPullReleaseFromMe(
        pullDownPt: Int,
        flingVelocityPtPerSec: Int,
        isAtTop: Boolean,
        reduceMotion: Boolean = false,
    ): Boolean {
        meExitPullFraction = 0f
        if (currentFloor != SpatialFloor.MINUS_1_ME) return false
        if (authTier == SpatialAuthTier.SIGNED_OUT) return false
        if (
            !SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                pullDownPt = pullDownPt,
                flingVelocityPtPerSec = flingVelocityPtPerSec,
                isAtTop = isAtTop,
                sideRoom = minus1SideRoom,
            )
        ) {
            return false
        }
        jumpToChats()
        return !reduceMotion
    }

    fun onBottomUpPullReleaseToMe(
        pullUpDistancePt: Int,
        flingVelocityPtPerSec: Int,
        reduceMotion: Boolean = false,
    ): Boolean {
        if (
            currentFloor != SpatialFloor.ZERO_CHATS ||
                !meetsThreshold(pullUpDistancePt, -flingVelocityPtPerSec)
        ) {
            return false
        }
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return false
        }
        jumpToMe(FloorMinus1SideRoom.CENTER_ME)
        return !reduceMotion
    }

    fun openMinus1SideRoom(room: FloorMinus1SideRoom) = jumpToMe(room)

    fun returnToCenterMe() {
        minus1SideRoom = FloorMinus1SideRoom.CENTER_ME
    }

    fun stepMinus1Horizontal(dxPt: Int, isRtl: Boolean): FloorMinus1SideRoom {
        if (
            currentFloor != SpatialFloor.MINUS_1_ME ||
                minus1SideRoom == FloorMinus1SideRoom.LEADING_MIRROR
        ) {
            return minus1SideRoom
        }
        val signedDx = if (isRtl) -dxPt else dxPt
        if (minus1SideRoom == FloorMinus1SideRoom.CENTER_ME) {
            if (signedDx >= 72) minus1SideRoom = FloorMinus1SideRoom.LEADING_MIRROR
            else if (signedDx <= -72) minus1SideRoom = FloorMinus1SideRoom.TRAILING_ALONE_TIME
        } else if (minus1SideRoom == FloorMinus1SideRoom.TRAILING_ALONE_TIME && signedDx >= 72) {
            minus1SideRoom = FloorMinus1SideRoom.CENTER_ME
        }
        return minus1SideRoom
    }

    fun jumpToChats() {
        val restored = horizonSnapshot.savedRiverScrollOffsetPt.coerceAtLeast(0)
        val stage =
            if (restored >= LivingHorizonPhysics.COMPACT_SCROLL_PT) HorizonZoomStage.COMPACTED_0X
            else HorizonZoomStage.RESTING_1X
        horizonSnapshot =
            horizonSnapshot.copy(
                stage = stage,
                riverScrollOffsetPt = restored,
                emitsHapticDetentTick = false,
            )
        setFloor(SpatialFloor.ZERO_CHATS, 0f)
    }

    fun returnToChatsForNavigation() {
        jumpToChats()
    }

    fun unfoldToHorizon() {
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        horizonSnapshot =
            horizonSnapshot.copy(
                stage = HorizonZoomStage.EXPANDED_2X,
                savedRiverScrollOffsetPt = horizonSnapshot.riverScrollOffsetPt,
            )
        setFloor(SpatialFloor.PLUS_0_5_HORIZON, 1f)
    }

    fun openBroadcasts(focusedSenderId: String? = null): Boolean {
        if (authTier != SpatialAuthTier.FULL_ACCOUNT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return false
        }
        focusedBroadcastSenderId = focusedSenderId?.trim()?.takeIf { it.isNotEmpty() }
        setFloor(SpatialFloor.PLUS_1_BROADCASTS, 1f)
        return true
    }

    fun dismissContextualRitualMoment(momentKey: String) {
        val clean = momentKey.trim()
        if (clean.isNotEmpty()) dismissedRitualMomentKeys = dismissedRitualMomentKeys + clean
    }

    fun completeContextualRitualMoment(momentKey: String) {
        val clean = momentKey.trim()
        if (clean.isNotEmpty()) completedRitualMomentKeys = completedRitualMomentKeys + clean
    }

    fun stepDownFromBroadcasts() {
        if (currentFloor == SpatialFloor.PLUS_1_BROADCASTS)
            setFloor(SpatialFloor.PLUS_0_5_HORIZON, 1f)
    }

    fun updateSearchQuery(query: String) {
        inboxSearchQuery = query
        if (omnibar.query != query) omnibar.updateQuery(query)
    }

    fun routeMeDirectoryDestination(destination: MeDirectoryDestination) {
        when (destination) {
            MeDirectoryDestination.SETUP_WIZARD -> meStore.openSetupWizard()
            MeDirectoryDestination.APP_THEMES -> meStore.openThemePicker()
            MeDirectoryDestination.MIRROR -> openMinus1SideRoom(FloorMinus1SideRoom.LEADING_MIRROR)
            MeDirectoryDestination.ALONE_TIME ->
                openMinus1SideRoom(FloorMinus1SideRoom.TRAILING_ALONE_TIME)
            MeDirectoryDestination.CUSTOM_SOUNDS ->
                if (authTier == SpatialAuthTier.FULL_ACCOUNT) {
                    jumpToRoutineAndSounds(openCustomSounds = true)
                } else {
                    pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
                }
            MeDirectoryDestination.ROUTINE_AND_ETIQUETTE ->
                if (authTier == SpatialAuthTier.FULL_ACCOUNT) {
                    jumpToRoutineAndSounds()
                } else {
                    pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
                }
            MeDirectoryDestination.LEARNED_PHRASES ->
                pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GRAMMAR
            MeDirectoryDestination.HISTORY_BACKUP ->
                routeFullAccountDestination(SpatialAuxiliaryDestination.BACKUP)
            MeDirectoryDestination.DELETE_ACCOUNT -> jumpToPrivacyAndAccount()
        }
    }

    private fun routeFullAccountDestination(target: SpatialAuxiliaryDestination) {
        pendingAuxiliaryDestination =
            if (authTier == SpatialAuthTier.FULL_ACCOUNT) target
            else SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
    }

    fun executeOmnibarCommandInMe(rawCommand: String) = submitOmnibarTurnToMe(rawCommand, false)

    fun saveOmnibarNoteToMe(rawNote: String) = submitOmnibarTurnToMe(rawNote, true)

    private fun submitOmnibarTurnToMe(rawText: String, forceNotePrefix: Boolean) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        clearOmnibarQuery()
        if (authTier == SpatialAuthTier.SIGNED_OUT) {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT
            return
        }
        val payload =
            if (forceNotePrefix && !trimmed.startsWith("note:", ignoreCase = true)) "note: $trimmed"
            else trimmed
        meStore.setComposerModeValue(MeComposerMode.NOTE)
        meStore.processTurn(payload)
        jumpToMe(FloorMinus1SideRoom.CENTER_ME)
    }

    fun openOmnibarPeerChat(peerId: String) {
        val trimmed = peerId.trim()
        if (trimmed.isEmpty()) return
        clearOmnibarQuery()
        returnToChatsForNavigation()
        pendingOpenPeerId = trimmed
    }

    fun openOmnibarWayfinder(rawQuery: String) {
        val trimmed = rawQuery.trim()
        clearOmnibarQuery()
        if (trimmed.isNotEmpty()) {
            saveOmnibarNoteToMe(trimmed)
        } else {
            pendingAuxiliaryDestination = SpatialAuxiliaryDestination.PLACE_RITUALS
        }
    }

    private fun clearOmnibarQuery() {
        updateSearchQuery("")
        omnibar.clearQuery()
    }

    fun consumePendingAuxiliaryDestination(): SpatialAuxiliaryDestination? {
        val next = pendingAuxiliaryDestination
        pendingAuxiliaryDestination = null
        return next
    }

    fun consumePendingOpenPeerId(): String? = pendingOpenPeerId.also { pendingOpenPeerId = null }

    fun mountFirstFridayParcel(parcel: HorizonParcelSpec?) {
        parcelSession =
            HorizonParcelStateMachine.initial(
                parcel,
                parcelSession.dismissedParcelIds,
                parcelSession.completedParcelIds,
                parcelSession.archivedPreInstallParcelIds,
            )
    }

    fun unwrapParcel(reduceMotion: Boolean = false) {
        parcelSession = HorizonParcelStateMachine.unwrap(parcelSession, reduceMotion)
    }

    fun selectParcelCard(index: Int) {
        parcelSession = HorizonParcelStateMachine.selectCard(parcelSession, index)
    }

    fun tryParcelCard(cardId: String) {
        parcelSession = HorizonParcelStateMachine.markCardTried(parcelSession, cardId)
    }

    fun dismissParcelPermanently() {
        parcelSession = HorizonParcelStateMachine.dismissPermanently(parcelSession)
    }

    fun completeParcelPermanently() {
        parcelSession = HorizonParcelStateMachine.completePermanently(parcelSession)
    }

    fun acknowledgeParcelArchiveNote() {
        parcelSession = HorizonParcelStateMachine.acknowledgeArchiveNote(parcelSession)
    }

    fun handleBackPress(): Boolean {
        return when (currentFloor) {
            SpatialFloor.MINUS_3_PRIVACY_ACCOUNT -> jumpToRoutineAndSounds().let { true }
            SpatialFloor.MINUS_2_ROUTINE_SOUNDS ->
                jumpToMe(FloorMinus1SideRoom.CENTER_ME).let { true }
            SpatialFloor.MINUS_1_ME -> {
                if (minus1SideRoom != FloorMinus1SideRoom.CENTER_ME) returnToCenterMe()
                else jumpToChats()
                true
            }
            SpatialFloor.PLUS_1_BROADCASTS -> stepDownFromBroadcasts().let { true }
            SpatialFloor.PLUS_0_5_HORIZON -> jumpToChats().let { true }
            SpatialFloor.ZERO_CHATS ->
                inboxSearchQuery.isNotEmpty().also { if (it) clearOmnibarQuery() }
        }
    }

    fun resetForSignOutOrErasure(
        context: Context? = null,
        noBackupFilesDir: File? = null,
        mePrefs: SharedPreferences? = null,
        aloneTimePrefs: SharedPreferences? = null,
        broadcastsPrefs: SharedPreferences? = null,
        isAccountDeletion: Boolean = false,
    ) {
        clearOmnibarQuery()
        setFloor(SpatialFloor.ZERO_CHATS, 0f)
        horizonSnapshot = LivingHorizonPhysics.initial()
        horizonPanOffsetPt = 0f
        parcelSession = HorizonParcelSessionState()
        pendingOpenPeerId = null
        pendingAuxiliaryDestination = null
        openCustomSoundsOnFloor2 = false
        focusedBroadcastSenderId = null
        dismissedRitualMomentKeys = emptySet()
        completedRitualMomentKeys = emptySet()
        mirrorVault.eraseForTrigger(
            if (isAccountDeletion) MirrorErasureTrigger.ACCOUNT_DELETION
            else MirrorErasureTrigger.SIGN_OUT
        )
        if (context != null) {
            MeSpaceStore.clearForAccountDeletion(context)
            AloneTimeLocalStore.clearForAccountDeletion(context)
            BroadcastsLocalStore.clearForAccountDeletion(context)
            if (isAccountDeletion) MirrorLocalVault.clearForAccountDeletion(context)
            else MirrorLocalVault.clearForAccountSwitch(context)
        } else if (noBackupFilesDir != null) {
            MeSpaceStore.clearForAccountDeletion(noBackupFilesDir, mePrefs)
            AloneTimeLocalStore.clearForAccountDeletion(noBackupFilesDir, aloneTimePrefs)
            BroadcastsLocalStore.clearForAccountDeletion(noBackupFilesDir, broadcastsPrefs)
        }
    }

    companion object {
        fun fromContext(
            context: Context,
            knownLanguage: String = "en",
            targetLanguage: String = "es",
            selfUserId: String = "self",
            selfDisplayName: String = "You",
            contacts: List<MeBotContact> = emptyList(),
            initialAuthTier: SpatialAuthTier = SpatialAuthTier.FULL_ACCOUNT,
        ): SpatialShellCoordinator =
            SpatialShellCoordinator(
                MeSpaceStore.fromContext(context, knownLanguage, targetLanguage, contacts),
                AloneTimeLocalStore.fromContext(context, selfUserId),
                MirrorLocalVault.instance(context),
                BroadcastsLocalStore.fromContext(context, selfUserId, selfDisplayName),
                initialAuthTier,
            )

        fun wipeAllStoresForSignOut(context: Context) {
            MeSpaceStore.clearForAccountDeletion(context)
            AloneTimeLocalStore.clearForAccountDeletion(context)
            MirrorLocalVault.clearForAccountSwitch(context)
            BroadcastsLocalStore.clearForAccountDeletion(context)
        }
    }
}
