package co.fallsoft.vipi

import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.horizon.HorizonAmbientSignals
import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonMotionMode
import co.fallsoft.vipi.horizon.HorizonParcelCardSpec
import co.fallsoft.vipi.horizon.HorizonParcelSandboxKind
import co.fallsoft.vipi.horizon.HorizonParcelSpec
import co.fallsoft.vipi.horizon.HorizonParcelStateMachine
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonStructureId
import co.fallsoft.vipi.horizon.HorizonZoomStage
import co.fallsoft.vipi.horizon.LivingHorizonPhysics
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonPlus05CanvasAndParcelUnitTest {

    @Test
    fun emptyDayCalmHonestyMountsZeroStructuresWhenZeroActivePeers() {
        val calmLayout =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 640f,
                    expandFraction = 0f,
                    localMinuteOfDay = 8 * 60 + 30,
                    peers = emptyList(),
                )
            )
        assertTrue(calmLayout.isCalmEmptyDaySky)
        assertTrue(calmLayout.structures.isEmpty())
        assertTrue(calmLayout.peerOrbs.isEmpty())
        assertNull(calmLayout.broadcastCluster)
        assertNull(calmLayout.heldEnvelopePebble)
        assertNull(calmLayout.wayfinderShimmer)
        assertNull(calmLayout.wrappedParcel)
        assertEquals(76f, calmLayout.canvasHeightPt, 0.01f)

        // Quiet off-map and expired presence TTLs must never fabricate ghost-town buildings.
        val quietOrExpiredPeers =
            listOf(
                HorizonPeerPresence(
                    peerId = "peer-quiet",
                    displayName = "Mina",
                    zone = HorizonPresenceZone.QUIET_OFF_MAP,
                ),
                HorizonPeerPresence(
                    peerId = "peer-expired",
                    displayName = "Tomas",
                    zone = HorizonPresenceZone.CAFE,
                    aroundUntilMs = 1_000L,
                ),
            )
        val filteredLayout =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 640f,
                    expandFraction = 1f,
                    localMinuteOfDay = 10 * 60,
                    peers = quietOrExpiredPeers,
                    nowMs = 1_000L,
                )
            )
        assertTrue(filteredLayout.isCalmEmptyDaySky)
        assertTrue(filteredLayout.structures.isEmpty())
        assertTrue(filteredLayout.peerOrbs.isEmpty())
    }

    @Test
    fun occupiedOnlySilhouettesFilterStrictlyToActivePeerPlacesAndScaleOrbsTo96x96() {
        val peers =
            listOf(
                HorizonPeerPresence(
                    peerId = "maya",
                    displayName = "Maya Lin",
                    zone = HorizonPresenceZone.CAFE,
                    isWalkieReady = true,
                    hasActiveChatter = true,
                    avatarSlot = 1,
                ),
                HorizonPeerPresence(
                    peerId = "kenji",
                    displayName = "Kenji Sato",
                    zone = HorizonPresenceZone.CAFE,
                    isWalkieReady = false,
                    avatarSlot = 2,
                ),
                HorizonPeerPresence(
                    peerId = "sofia",
                    displayName = "Sofia Alvarez",
                    zone = HorizonPresenceZone.PARK,
                    isWalkieReady = true,
                    avatarSlot = 3,
                ),
            )

        val resting =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 412f,
                    viewportHeightPt = 720f,
                    expandFraction = 0f,
                    localMinuteOfDay = 17 * 60 + 30,
                    peers = peers,
                )
            )
        assertEquals(116f, resting.canvasHeightPt, 0.01f)
        assertEquals(
            listOf(HorizonStructureId.CAFE_BAKERY, HorizonStructureId.PARK),
            resting.structures.map { it.structureId },
        )
        assertEquals(38f, resting.peerOrbs.first().diameterPt, 0.01f)

        val fullFill =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 412f,
                    viewportHeightPt = 720f,
                    expandFraction = 1f,
                    localMinuteOfDay = 17 * 60 + 30,
                    peers = peers,
                )
            )
        assertFalse(fullFill.isCalmEmptyDaySky)
        assertEquals(720f, fullFill.canvasHeightPt, 0.01f)
        assertEquals(HorizonZoomStage.EXPANDED_2X, fullFill.snapshot.stage)
        assertEquals(2, fullFill.structures.size)
        assertEquals(listOf("maya", "kenji"), fullFill.structures[0].occupantPeerIds)
        assertEquals(listOf("sofia"), fullFill.structures[1].occupantPeerIds)
        assertEquals(1.0f, fullFill.structures[0].opacity, 0.001f)

        assertEquals(3, fullFill.peerOrbs.size)
        for (orb in fullFill.peerOrbs) {
            assertEquals(96f, orb.diameterPt, 0.01f)
        }
        val mayaOrb = fullFill.peerOrbs.first { it.peerId == "maya" }
        val kenjiOrb = fullFill.peerOrbs.first { it.peerId == "kenji" }
        assertEquals("ML", mayaOrb.monogram)
        assertEquals(2, mayaOrb.audioRippleRings)
        assertTrue(mayaOrb.showsChatterBubble)
        assertEquals(0, kenjiOrb.audioRippleRings)
        assertFalse(kenjiOrb.showsChatterBubble)
        assertTrue(abs(mayaOrb.centerXPt - kenjiOrb.centerXPt) >= 24f)
    }

    @Test
    fun continuousOneToOneExpandFractionInterpolatesLinearlyAcrossStages() {
        val liveSignals = HorizonAmbientSignals(aroundPeerCount = 2)
        assertEquals(
            116f,
            HorizonSceneGeometry.interpolatedHeightPt(0f, liveSignals, 616f),
            0.01f,
        )
        assertEquals(
            366f,
            HorizonSceneGeometry.interpolatedHeightPt(0.5f, liveSignals, 616f),
            0.01f,
        )
        assertEquals(
            616f,
            HorizonSceneGeometry.interpolatedHeightPt(1f, liveSignals, 616f),
            0.01f,
        )
        assertEquals(
            52f,
            HorizonSceneGeometry.interpolatedHeightPt(
                0f,
                liveSignals,
                616f,
                compactedRiver = true,
            ),
            0.01f,
        )
        // Out-of-bounds clamping
        assertEquals(
            116f,
            HorizonSceneGeometry.interpolatedHeightPt(-0.3f, liveSignals, 616f),
            0.01f,
        )
        assertEquals(
            616f,
            HorizonSceneGeometry.interpolatedHeightPt(1.4f, liveSignals, 616f),
            0.01f,
        )
    }

    @Test
    fun heldEnvelopePebbleAndWayfinderShimmerRespectStrictVisibilityThresholds() {
        // Held alerts: <= 0 hidden, > 0 shown.
        val zeroHeld =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 600f,
                    expandFraction = 1f,
                    localMinuteOfDay = 600,
                    heldAlertCount = 0,
                    commuteDelayMinutes = 5,
                )
            )
        assertNull(zeroHeld.heldEnvelopePebble)
        assertNull(zeroHeld.wayfinderShimmer)

        val negativeHeld =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 600f,
                    expandFraction = 1f,
                    localMinuteOfDay = 600,
                    heldAlertCount = -1,
                    commuteDelayMinutes = 0,
                )
            )
        assertNull(negativeHeld.heldEnvelopePebble)
        assertNull(negativeHeld.wayfinderShimmer)

        val thresholdMet =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 600f,
                    expandFraction = 1f,
                    localMinuteOfDay = 600,
                    heldAlertCount = 1,
                    commuteDelayMinutes = 6,
                )
            )
        assertNotNull(thresholdMet.heldEnvelopePebble)
        assertEquals(1, thresholdMet.heldEnvelopePebble?.heldCount)
        assertNotNull(thresholdMet.wayfinderShimmer)
        assertEquals(6, thresholdMet.wayfinderShimmer?.delayMinutes)
    }

    @Test
    fun draggableSunMoonLampMapsDirectlyTo30MinQuantizedLocalRoutineWindows() {
        val width = 400f
        val dawnAdj = HorizonSceneGeometry.mapDragXToRoutineAdjustment(50f, width, isRtl = false)
        assertEquals(0, dawnAdj.quantizedMinuteOfDay % 30)
        assertTrue(dawnAdj.isMoonLamp)
        assertEquals(RoutineWindowKind.DOWNTIME, dawnAdj.windowKind)
        assertEquals(VipiTownZone.SLEEPING, dawnAdj.zone)
        assertEquals(VipiTownVibe.QUIET, dawnAdj.vibe)

        val focusAdj = HorizonSceneGeometry.mapDragXToRoutineAdjustment(172f, width, isRtl = false)
        assertEquals(0, focusAdj.quantizedMinuteOfDay % 30)
        assertFalse(focusAdj.isMoonLamp)
        assertEquals(RoutineWindowKind.FOCUS, focusAdj.windowKind)
        assertEquals(VipiTownZone.WORK, focusAdj.zone)

        val lunchAdj = HorizonSceneGeometry.routineAdjustmentForMinute(12 * 60 + 30)
        assertEquals("12:30", lunchAdj.formattedClock)
        assertEquals(RoutineWindowKind.LUNCH, lunchAdj.windowKind)
        assertEquals(VipiTownZone.CAFE, lunchAdj.zone)
        assertFalse(lunchAdj.windowKind.holdsAlerts)

        val eveningAdj = HorizonSceneGeometry.routineAdjustmentForMinute(19 * 60 + 30)
        assertEquals("19:30", eveningAdj.formattedClock)
        assertTrue(eveningAdj.isMoonLamp)
        assertEquals(RoutineWindowKind.AFTER_WORK, eveningAdj.windowKind)

        // Stepping across midnight wraps cleanly at 30-min granularity.
        val wrappedBack = HorizonSceneGeometry.stepRoutineMinute(0, -30)
        assertEquals(23 * 60 + 30, wrappedBack.quantizedMinuteOfDay)
        val wrappedForward = HorizonSceneGeometry.stepRoutineMinute(23 * 60 + 30, 30)
        assertEquals(0, wrappedForward.quantizedMinuteOfDay)

        // Plug into LocalRoutineEngine to verify real alert-holding behavior.
        val schedule =
            LocalRoutineSchedule(
                tz = "UTC",
                blocks =
                    listOf(
                        LocalRoutineBlock(
                            id = "lamp-block",
                            kind = dawnAdj.windowKind,
                            zone = dawnAdj.zone,
                            vibe = dawnAdj.vibe,
                            days = WeekdayMask.ALL_DAYS,
                            startMin = dawnAdj.quantizedMinuteOfDay,
                            endMin = (dawnAdj.quantizedMinuteOfDay + 120) % 1440,
                        )
                    ),
            )
        val eval =
            LocalRoutineEngine.evaluate(
                schedule = schedule,
                nowMs = dawnAdj.quantizedMinuteOfDay * 60_000L + 60_000L,
            )
        assertTrue(eval.isAlertHolding)
        assertEquals(RoutineWindowKind.DOWNTIME, eval.activeKind)
    }

    @Test
    fun solarSkyWashesAndAloneTimeSanctuaryDesaturationTransitionCleanly() {
        assertEquals(HorizonSkyPhase.DAWN, HorizonSceneGeometry.classifySkyPhase(6 * 60))
        assertEquals(HorizonSkyPhase.DAYLIGHT, HorizonSceneGeometry.classifySkyPhase(12 * 60))
        assertEquals(HorizonSkyPhase.GOLDEN_HOUR, HorizonSceneGeometry.classifySkyPhase(18 * 60))
        assertEquals(HorizonSkyPhase.TWILIGHT, HorizonSceneGeometry.classifySkyPhase(22 * 60))

        val vividGolden =
            HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay = 18 * 60,
                darkTheme = false,
                aloneTimeActive = false,
                activeRitualWindow = false,
            )
        val sanctuaryGolden =
            HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay = 18 * 60,
                darkTheme = false,
                aloneTimeActive = true,
                activeRitualWindow = true,
                expandFraction = 1f,
            )
        assertFalse(vividGolden.isSanctuaryDesaturated)
        assertTrue(sanctuaryGolden.isSanctuaryDesaturated)
        assertEquals(0f, vividGolden.ritualVignetteAlpha, 0.001f)
        assertEquals(0.24f, sanctuaryGolden.ritualVignetteAlpha, 0.001f)

        // Chroma spread must strictly decrease in Alone Time Sanctuary mode.
        assertTrue(rgbChroma(sanctuaryGolden.zenithArgb) < rgbChroma(vividGolden.zenithArgb))
        assertTrue(rgbChroma(sanctuaryGolden.lowerMidArgb) < rgbChroma(vividGolden.lowerMidArgb))
    }

    @Test
    fun firstFridayParcelCapsAtThreeCardsAndVanishesPermanentlyOnOneTap() {
        val fiveCards =
            (1..5).map { idx ->
                HorizonParcelCardSpec(
                    cardId = "card-$idx",
                    title = "Feature $idx",
                    prompt = "Try feature $idx",
                    sandboxKind = HorizonParcelSandboxKind.WALKIE_SQUELCH_PUCK,
                    estimatedSeconds = 25,
                )
            }
        val spec =
            HorizonParcelSpec(
                parcelId = "parcel-001",
                sequenceNumber = 1,
                title = "Parcel #1 · Voice, Video & Cutouts",
                cards = fiveCards,
            )
        assertEquals(3, spec.cappedCards.size)
        assertTrue(spec.totalEstimatedSeconds <= 60)

        val initial = HorizonParcelStateMachine.initial(spec)
        assertTrue(initial.isMountedInHorizon)
        assertFalse(initial.isUnwrapOpen)
        assertEquals(0, initial.osBadgeDelta)
        assertEquals(0, initial.telemetryRequestsEmitted)

        // Unwrap with normal motion vs Reduce Motion
        val unwrapped = HorizonParcelStateMachine.unwrap(initial, reduceMotion = false)
        assertTrue(unwrapped.isUnwrapOpen)
        assertTrue(unwrapped.waxSealPopAnimated)

        val unwrappedReduced = HorizonParcelStateMachine.unwrap(initial, reduceMotion = true)
        assertTrue(unwrappedReduced.isUnwrapOpen)
        assertFalse(unwrappedReduced.waxSealPopAnimated)

        val cardSelected = HorizonParcelStateMachine.selectCard(unwrapped, 99)
        assertEquals(2, cardSelected.activeCardIndex)

        val tried = HorizonParcelStateMachine.markCardTried(cardSelected, "card-1")
        assertTrue("card-1" in tried.triedCardIds)
        val ignoredUnknown = HorizonParcelStateMachine.markCardTried(tried, "card-999")
        assertEquals(tried.triedCardIds, ignoredUnknown.triedCardIds)

        // 1-tap permanent dismiss vanishes slot forever with 0 badge delta & 0 telemetry.
        val dismissed = HorizonParcelStateMachine.dismissPermanently(tried)
        assertFalse(dismissed.isMountedInHorizon)
        assertFalse(dismissed.isUnwrapOpen)
        assertTrue(dismissed.showsQuietArchiveNote)
        assertEquals(0, dismissed.osBadgeDelta)
        assertEquals(0, dismissed.telemetryRequestsEmitted)

        val reloadedAfterDismiss =
            HorizonParcelStateMachine.initial(
                parcel = spec,
                dismissedParcelIds = dismissed.dismissedParcelIds,
            )
        assertFalse(reloadedAfterDismiss.isMountedInHorizon)

        // 1-tap complete also vanishes permanently, and pre-install archived parcels stay hidden.
        val completed = HorizonParcelStateMachine.completePermanently(unwrapped)
        assertFalse(completed.isMountedInHorizon)
        assertTrue("parcel-001" in completed.completedParcelIds)

        val preInstall =
            HorizonParcelStateMachine.initial(
                parcel = spec,
                archivedPreInstallParcelIds = setOf("parcel-001"),
            )
        assertFalse(preInstall.isMountedInHorizon)
    }

    @Test
    fun reduceMotionUses120MsCrossFadeAndRtlMirrorsEveryHorizontalCoordinate() {
        val peers =
            listOf(
                HorizonPeerPresence("p1", "Noor", HorizonPresenceZone.CAFE, isWalkieReady = true),
                HorizonPeerPresence("p2", "Zayd", HorizonPresenceZone.STUDY),
            )
        val broadcasts = listOf(HorizonBroadcastBubbleItem("b1", "Layla", avatarSlot = 1))
        val width = 390f

        val ltr =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = width,
                    viewportHeightPt = 620f,
                    expandFraction = 1f,
                    localMinuteOfDay = 9 * 60 + 30,
                    isRtl = false,
                    reduceMotion = false,
                    peers = peers,
                    broadcastItems = broadcasts,
                    heldAlertCount = 2,
                    commuteDelayMinutes = 9,
                )
            )
        val rtlReduced =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = width,
                    viewportHeightPt = 620f,
                    expandFraction = 1f,
                    localMinuteOfDay = 9 * 60 + 30,
                    isRtl = true,
                    reduceMotion = true,
                    peers = peers,
                    broadcastItems = broadcasts,
                    heldAlertCount = 2,
                    commuteDelayMinutes = 9,
                )
            )

        assertEquals(LivingHorizonPhysics.SPRING_DURATION_MS, ltr.transitionDurationMs)
        assertEquals(HorizonMotionMode.SPRING, ltr.snapshot.motionMode)
        assertEquals(LivingHorizonPhysics.REDUCED_MOTION_FADE_MS, rtlReduced.transitionDurationMs)
        assertEquals(120, rtlReduced.transitionDurationMs)
        assertEquals(HorizonMotionMode.REDUCED_FADE, rtlReduced.snapshot.motionMode)
        assertFalse(rtlReduced.snapshot.emitsHapticDetentTick)

        assertEquals(width, ltr.lamp.centerXPt + rtlReduced.lamp.centerXPt, 0.02f)
        assertEquals(
            width,
            ltr.structures[0].centerXPt + rtlReduced.structures[0].centerXPt,
            0.02f,
        )
        assertEquals(
            width,
            ltr.peerOrbs[0].centerXPt + rtlReduced.peerOrbs[0].centerXPt,
            0.02f,
        )
        assertEquals(
            width,
            ltr.broadcastCluster!!.centerXPt + rtlReduced.broadcastCluster!!.centerXPt,
            0.02f,
        )
        assertEquals(
            width,
            ltr.heldEnvelopePebble!!.centerXPt + rtlReduced.heldEnvelopePebble!!.centerXPt,
            0.02f,
        )
        assertEquals(
            width,
            ltr.wayfinderShimmer!!.startXPt + rtlReduced.wayfinderShimmer!!.startXPt,
            0.02f,
        )

        val dragLtr = HorizonSceneGeometry.mapDragXToRoutineAdjustment(92f, width, isRtl = false)
        val dragRtl =
            HorizonSceneGeometry.mapDragXToRoutineAdjustment(width - 92f, width, isRtl = true)
        assertEquals(dragLtr, dragRtl)
    }

    private fun rgbChroma(argb: Long): Long {
        val r = (argb ushr 16) and 0xFFL
        val g = (argb ushr 8) and 0xFFL
        val b = argb and 0xFFL
        return maxOf(r, g, b) - minOf(r, g, b)
    }
}
