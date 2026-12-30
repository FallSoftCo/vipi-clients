package co.fallsoft.vipi.app

import android.content.SharedPreferences
import co.fallsoft.vipi.alonetime.AloneTimeDurationPreset
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.horizon.HorizonParcelCardSpec
import co.fallsoft.vipi.horizon.HorizonParcelSandboxKind
import co.fallsoft.vipi.horizon.HorizonParcelSpec
import co.fallsoft.vipi.horizon.HorizonZoomStage
import co.fallsoft.vipi.horizon.LivingHorizonPhysics
import co.fallsoft.vipi.horizon.OmnibarRouteKind
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeDirectoryDestination
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real JVM integration test suite verifying Vipi's Live Root Spatial Shell (`-1 ↔ 0 ↔ +0.5 ↔ +1`)
 * across real local stores (`MeSpaceStore`, `AloneTimeLocalStore`, `MirrorLocalVault`,
 * `BroadcastsLocalStore`), continuous pull-down physics, transient First-Friday Parcel gating,
 * bottom-up `"Me"` escape hatch, LTR/RTL side-room isolation, `"Me"` directory and Omnibar routes,
 * guest/signed-out guards, zero `.searchable` hijack, and atomic sign-out/erasure wipes.
 */
class SpatialShellIntegrationUnitTest {
    private val sampleContacts =
        listOf(
            MeBotContact(
                id = "peer-alex",
                displayName = "Alex Rivera",
                handle = "alex_r",
                trusted = true,
            ),
            MeBotContact(
                id = "peer-mina",
                displayName = "Mina Park",
                handle = "mina_p",
                trusted = true,
            ),
        )

    @Test
    fun `bounded spatial floors expose unified six altitude stack with zero overflow`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell
            assertEquals(6, SpatialFloor.entries.size)
            assertEquals(
                listOf(-3.0, -2.0, -1.0, 0.0, 0.5, 1.0),
                SpatialFloor.entries.map { it.altitude },
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertFalse(shell.usesTopPullDownSearch)

            shell.stepFloorVertically(1)
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertEquals(1f, shell.horizonExpandFraction, 0.0001f)

            shell.stepFloorVertically(1)
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)

            // Stepping or pulling above +1 strictly clamps at +1 Broadcasts (zero +2/+3 floors).
            shell.stepFloorVertically(5)
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 260,
                    flingVelocityPtPerSec = 1_200,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)

            // Stepping down sequentially traverses +1 -> +0.5 -> 0 -> -1 -> -2 -> -3.
            shell.stepFloorVertically(-1)
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            shell.stepFloorVertically(-1)
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            shell.stepFloorVertically(-1)
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            shell.stepFloorVertically(-1)
            assertEquals(SpatialFloor.MINUS_2_ROUTINE_SOUNDS, shell.currentFloor)
            shell.stepFloorVertically(-1)
            assertEquals(SpatialFloor.MINUS_3_PRIVACY_ACCOUNT, shell.currentFloor)

            // Clamping at -3 Privacy & Account: pulling further UP stays on -3.
            shell.stepFloorVertically(-5)
            assertEquals(SpatialFloor.MINUS_3_PRIVACY_ACCOUNT, shell.currentFloor)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = -220,
                    flingVelocityPtPerSec = -900,
                    gestureStartedAtTop = false,
                    gestureStartedAtBottom = true,
                )
            )
            assertEquals(SpatialFloor.MINUS_3_PRIVACY_ACCOUNT, shell.currentFloor)

            // Pulling DOWN at top ascends -3 -> -2 -> -1.
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = 120,
                    flingVelocityPtPerSec = 600,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.MINUS_2_ROUTINE_SOUNDS, shell.currentFloor)
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = 120,
                    flingVelocityPtPerSec = 600,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)

            // Scrolled down inside Me (isAtTop = false): pulling DOWN scrolls notes, never exits.
            shell.onTopPullChanged(pullDistancePt = 120, gestureStartedAtTop = false)
            assertEquals(0f, shell.meExitPullFraction, 0.001f)
            assertFalse(
                shell.onTopPullReleaseFromMe(
                    pullDownPt = 120,
                    flingVelocityPtPerSec = 900,
                    isAtTop = false,
                )
            )
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)

            // Pull DOWN at top past threshold ascends cleanly to Floor 0 Chats.
            shell.onTopPullChanged(pullDistancePt = 34, gestureStartedAtTop = true)
            assertEquals(0.5f, shell.meExitPullFraction, 0.001f)
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = 220,
                    flingVelocityPtPerSec = 900,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(0f, shell.meExitPullFraction, 0.001f)
        }

    @Test
    fun `floor minus1 top pull policy and all six vertical transitions obey locked scroll law`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell
            // 1. Pull DOWN past threshold at top ascends -1 -> 0.
            assertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = SpatialFloorTransitionEngine.ME_EXIT_SNAP_DISTANCE_PT,
                    flingVelocityPtPerSec = 0,
                    isAtTop = true,
                )
            )
            assertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = 24,
                    flingVelocityPtPerSec = 650,
                    isAtTop = true,
                )
            )
            assertTrue(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt = 12,
                    dyPt = 72,
                    isAtTop = true,
                )
            )

            // 2. Pull DOWN while scrolled down inside Me (isAtTop = false) stays on -1.
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = 120,
                    flingVelocityPtPerSec = 900,
                    isAtTop = false,
                )
            )
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt = 0,
                    dyPt = 120,
                    isAtTop = false,
                )
            )

            // 3. Pull UP (scrolling down into Me notes, dy < 0) NEVER exits Floor -1.
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = -72,
                    flingVelocityPtPerSec = -900,
                    isAtTop = true,
                )
            )
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt = 0,
                    dyPt = -72,
                    isAtTop = true,
                )
            )

            // 4. Small pull DOWN below threshold (e.g. 24pt slow drag) stays on -1.
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = 24,
                    flingVelocityPtPerSec = 120,
                    isAtTop = true,
                )
            )
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt = 0,
                    dyPt = 40,
                    isAtTop = true,
                )
            )

            // Side-room and horizontal dominance guards.
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByTopPullRelease(
                    pullDownPt = 120,
                    flingVelocityPtPerSec = 900,
                    isAtTop = true,
                    sideRoom = FloorMinus1SideRoom.LEADING_MIRROR,
                )
            )
            assertFalse(
                SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                    dxPt = 90,
                    dyPt = 60,
                    isAtTop = true,
                )
            )
            assertFalse(
                SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt = 75, dyPt = 120)
            )
            assertTrue(
                SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt = 84, dyPt = 10)
            )
            assertTrue(
                SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(dxPt = -84, dyPt = -10)
            )

            // 5. All 6 adjacent transitions obey one consistent sign law:
            //    pull DOWN (dy > 0) ascends; pull UP (dy < 0) descends.
            assertEquals(
                SpatialFloor.ZERO_CHATS,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.MINUS_1_ME,
                    pullDistancePt = 90,
                    flingVelocityPtPerSec = 200,
                    isAtTop = true,
                ),
            )
            assertEquals(
                SpatialFloor.PLUS_0_5_HORIZON,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.ZERO_CHATS,
                    pullDistancePt = 96,
                    flingVelocityPtPerSec = 200,
                    isAtTop = true,
                ),
            )
            assertEquals(
                SpatialFloor.PLUS_1_BROADCASTS,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.PLUS_0_5_HORIZON,
                    pullDistancePt = 96,
                    flingVelocityPtPerSec = 200,
                    isAtTop = true,
                ),
            )
            assertEquals(
                SpatialFloor.PLUS_0_5_HORIZON,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.PLUS_1_BROADCASTS,
                    pullDistancePt = -96,
                    flingVelocityPtPerSec = -200,
                    isAtBottom = true,
                ),
            )
            assertEquals(
                SpatialFloor.ZERO_CHATS,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.PLUS_0_5_HORIZON,
                    pullDistancePt = -96,
                    flingVelocityPtPerSec = -200,
                    isAtBottom = true,
                ),
            )
            assertEquals(
                SpatialFloor.MINUS_1_ME,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = SpatialFloor.ZERO_CHATS,
                    pullDistancePt = -96,
                    flingVelocityPtPerSec = -200,
                    isAtBottom = true,
                ),
            )
            // Verify coordinator rejects pulling UP on Floor -1 and honors pulling DOWN at top.
            shell.jumpToMe()
            assertFalse(
                shell.onTopPullReleaseFromMe(
                    pullDownPt = -96,
                    flingVelocityPtPerSec = -800,
                    isAtTop = true,
                )
            )
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertFalse(
                shell.onTopPullReleaseFromMe(
                    pullDownPt = 24,
                    flingVelocityPtPerSec = 100,
                    isAtTop = true,
                )
            )
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertTrue(
                shell.onTopPullReleaseFromMe(
                    pullDownPt = 72,
                    flingVelocityPtPerSec = 200,
                    isAtTop = true,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
        }

    @Test
    fun `continuous pull down unfolds horizon 0 to 1 and promotes to broadcasts with parcel gate`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell

            // Sub-detent pull (< 35% of 240pt = 84pt) interpolates smoothly then snaps back to 0.
            shell.onTopPullChanged(
                pullDistancePt = 60,
                gestureStartedAtTop = true,
                riverScrollOffsetPt = 0,
            )
            assertEquals(0.25f, shell.horizonExpandFraction, 0.001f)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 60,
                    flingVelocityPtPerSec = 120,
                    gestureStartedAtTop = true,
                    riverScrollOffsetPt = 0,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(0f, shell.horizonExpandFraction, 0.001f)

            // >= 35% pull (90pt >= 84pt) unfolds cleanly to Floor +0.5 Horizon.
            shell.onTopPullChanged(
                pullDistancePt = 90,
                gestureStartedAtTop = true,
                riverScrollOffsetPt = 0,
            )
            assertTrue(shell.horizonExpandFraction >= 0.37f)
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = 90,
                    flingVelocityPtPerSec = 200,
                    gestureStartedAtTop = true,
                    riverScrollOffsetPt = 0,
                )
            )
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertEquals(1f, shell.horizonExpandFraction, 0.001f)

            // Mount and unwrap a First-Friday Parcel: while unwrap playground is open, pull-down
            // stays on +0.5 so the user's open sandbox isn't lost; once dismissed, pull-down
            // promotes directly to +1 Broadcasts.
            val parcel =
                HorizonParcelSpec(
                    parcelId = "parcel-2026-12",
                    sequenceNumber = 1,
                    title = "Winter Walkie Drop",
                    cards =
                        listOf(
                            HorizonParcelCardSpec(
                                cardId = "card-walkie",
                                title = "Express Walkie",
                                prompt = "Swipe right to talk.",
                                sandboxKind = HorizonParcelSandboxKind.WALKIE_SQUELCH_PUCK,
                            )
                        ),
                )
            shell.mountFirstFridayParcel(parcel)
            shell.unwrapParcel(reduceMotion = false)
            assertTrue(shell.parcelSession.isMountedInHorizon && shell.parcelSession.isUnwrapOpen)

            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 120,
                    flingVelocityPtPerSec = 800,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)

            shell.dismissParcelPermanently()
            assertFalse(shell.parcelSession.isMountedInHorizon)

            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = 110,
                    flingVelocityPtPerSec = 400,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)

            // Upward pull from +1 Broadcasts steps down to +0.5 Horizon, and upward pull from +0.5
            // folds back to Floor 0 Chats.
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = -100,
                    flingVelocityPtPerSec = -300,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertTrue(
                shell.onVerticalPullRelease(
                    pullDistancePt = -100,
                    flingVelocityPtPerSec = -300,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(0f, shell.horizonExpandFraction, 0.001f)
        }

    @Test
    fun `non top scroll and active omnibar search never hijack horizon pull down`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell

            // Scrolling down into chat list compacts Horizon to 0x (52pt) and blocks top unfold.
            shell.onRiverScroll(scrollOffsetPt = 140)
            assertEquals(HorizonZoomStage.COMPACTED_0X, shell.horizonSnapshot.stage)
            assertEquals(LivingHorizonPhysics.HEIGHT_0X_PT, shell.horizonSnapshot.headerHeightPt)

            shell.onTopPullChanged(pullDistancePt = 150, gestureStartedAtTop = false)
            assertEquals(0f, shell.horizonExpandFraction, 0.001f)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 150,
                    flingVelocityPtPerSec = 900,
                    gestureStartedAtTop = false,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)

            // Even at offset 0, active Omnibar search query isolates filtering from Horizon unfold.
            shell.onRiverScroll(scrollOffsetPt = 0)
            shell.updateSearchQuery("matcha")
            assertEquals("matcha", shell.omnibar.query)
            shell.onTopPullChanged(
                pullDistancePt = 160,
                gestureStartedAtTop = true,
                riverScrollOffsetPt = 0,
            )
            assertEquals(0f, shell.horizonExpandFraction, 0.001f)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 160,
                    flingVelocityPtPerSec = 950,
                    gestureStartedAtTop = true,
                    riverScrollOffsetPt = 0,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)

            // Back press clears active Omnibar search before delegating to system back.
            assertTrue(shell.handleBackPress())
            assertEquals("", shell.inboxSearchQuery)
            assertEquals("", shell.omnibar.query)
            assertFalse(shell.handleBackPress())
        }

    @Test
    fun `bottom up pull and 1 tap me jump preserve deep scroll offset and isolate mirror drags`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell

            // Deep river scroll offset (2,400pt) never traps the user: 1-tap jump enters -1 Me
            // immediately and restores 2,400pt on return to Floor 0.
            shell.onRiverScroll(scrollOffsetPt = 2_400)
            shell.jumpToMe()
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.CENTER_ME, shell.minus1SideRoom)
            shell.jumpToChats()
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(2_400, shell.horizonSnapshot.riverScrollOffsetPt)

            // Sub-threshold bottom pull stays on Floor 0; >= 35% bottom pull jumps to -1 Me.
            assertFalse(
                shell.onBottomUpPullReleaseToMe(
                    pullUpDistancePt = 40,
                    flingVelocityPtPerSec = -120,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)

            assertTrue(
                shell.onBottomUpPullReleaseToMe(
                    pullUpDistancePt = 96,
                    flingVelocityPtPerSec = -700,
                )
            )
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.CENTER_ME, shell.minus1SideRoom)

            // LTR horizontal step: swipe left (-90pt) -> Trailing Alone Time; swipe right (+90pt)
            // -> Center Me; swipe right (+90pt) -> Leading Mirror.
            assertEquals(
                FloorMinus1SideRoom.TRAILING_ALONE_TIME,
                shell.stepMinus1Horizontal(dxPt = -90, isRtl = false),
            )
            assertEquals(
                FloorMinus1SideRoom.CENTER_ME,
                shell.stepMinus1Horizontal(dxPt = 90, isRtl = false),
            )
            assertEquals(
                FloorMinus1SideRoom.LEADING_MIRROR,
                shell.stepMinus1Horizontal(dxPt = 90, isRtl = false),
            )

            // Mirror Studio 2D canvas drag isolation: horizontal drags inside Mirror NEVER exit.
            assertEquals(
                FloorMinus1SideRoom.LEADING_MIRROR,
                shell.stepMinus1Horizontal(dxPt = -320, isRtl = false),
            )
            assertEquals(
                FloorMinus1SideRoom.LEADING_MIRROR,
                shell.stepMinus1Horizontal(dxPt = 320, isRtl = true),
            )
            assertTrue(shell.handleBackPress())
            assertEquals(FloorMinus1SideRoom.CENTER_ME, shell.minus1SideRoom)

            // RTL mirroring: swipe left (-90pt in RTL) enters Leading Mirror; swipe right (+90pt
            // in RTL) from Center enters Trailing Alone Time.
            assertEquals(
                FloorMinus1SideRoom.TRAILING_ALONE_TIME,
                shell.stepMinus1Horizontal(dxPt = 90, isRtl = true),
            )
            assertEquals(
                FloorMinus1SideRoom.CENTER_ME,
                shell.stepMinus1Horizontal(dxPt = -90, isRtl = true),
            )
            assertEquals(
                FloorMinus1SideRoom.LEADING_MIRROR,
                shell.stepMinus1Horizontal(dxPt = -90, isRtl = true),
            )
            shell.returnToCenterMe()
            assertTrue(shell.handleBackPress())
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
        }

    @Test
    fun `me directory destinations and omnibar routes jump directly to live surfaces`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell
            shell.routeMeDirectoryDestination(MeDirectoryDestination.MIRROR)
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.LEADING_MIRROR, shell.minus1SideRoom)

            shell.routeMeDirectoryDestination(MeDirectoryDestination.ALONE_TIME)
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.TRAILING_ALONE_TIME, shell.minus1SideRoom)

            shell.routeMeDirectoryDestination(MeDirectoryDestination.APP_THEMES)
            assertTrue(shell.meStore.isThemePickerOpen)
            shell.meStore.dismissThemePicker()

            // Directory destinations route directly into unified underground floors (-2 / -3).
            shell.routeMeDirectoryDestination(MeDirectoryDestination.LEARNED_PHRASES)
            assertEquals(
                SpatialAuxiliaryDestination.GRAMMAR,
                shell.consumePendingAuxiliaryDestination(),
            )
            assertNull(shell.consumePendingAuxiliaryDestination())

            shell.routeMeDirectoryDestination(MeDirectoryDestination.CUSTOM_SOUNDS)
            assertEquals(SpatialFloor.MINUS_2_ROUTINE_SOUNDS, shell.currentFloor)
            assertTrue(shell.consumeOpenCustomSoundsOnFloor2())
            assertFalse(shell.consumeOpenCustomSoundsOnFloor2())

            shell.routeMeDirectoryDestination(MeDirectoryDestination.ROUTINE_AND_ETIQUETTE)
            assertEquals(SpatialFloor.MINUS_2_ROUTINE_SOUNDS, shell.currentFloor)

            shell.routeMeDirectoryDestination(MeDirectoryDestination.HISTORY_BACKUP)
            assertEquals(
                SpatialAuxiliaryDestination.BACKUP,
                shell.consumePendingAuxiliaryDestination(),
            )

            shell.routeMeDirectoryDestination(MeDirectoryDestination.DELETE_ACCOUNT)
            assertEquals(SpatialFloor.MINUS_3_PRIVACY_ACCOUNT, shell.currentFloor)

            // Legacy "[atlas]" input stays on standard search without opening any drawer.
            shell.updateSearchQuery("[atlas]")
            assertEquals(
                OmnibarRouteKind.SEARCH_PEOPLE_AND_MESSAGES,
                shell.omnibar.routeDecision.kind,
            )

            // Omnibar command execution in Me updates real MeSpaceStore vault & undo stack.
            shell.executeOmnibarCommandInMe("set downtime 23:00 to 07:00")
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertNotNull(shell.meStore.vaultState.routineWindows[RoutineWindowKind.DOWNTIME])
            assertEquals(1, shell.meStore.undoDepth)

            // Omnibar note capture appends journal entry into MeSpaceStore.
            shell.jumpToChats()
            shell.saveOmnibarNoteToMe("buy ceremonial matcha")
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertTrue(
                shell.meStore.vaultState.journalEntries.any { it.contains("ceremonial matcha") }
            )

            // Omnibar peer & wayfinder routing.
            shell.openOmnibarPeerChat("peer-alex")
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals("peer-alex", shell.consumePendingOpenPeerId())

            shell.openOmnibarWayfinder("")
            assertEquals(
                SpatialAuxiliaryDestination.PLACE_RITUALS,
                shell.consumePendingAuxiliaryDestination(),
            )
            shell.openOmnibarWayfinder("note for evening walk")
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertTrue(shell.meStore.vaultState.journalEntries.any { it.contains("evening walk") })
        }

    @Test
    fun `signed out and guest starter tiers enforce spatial guards cleanly`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell

            // Signed-out tier stays on Floor 0 and routes restricted jumps to account sheet.
            shell.syncAuthTier(userId = null, isGuest = false)
            assertEquals(SpatialAuthTier.SIGNED_OUT, shell.authTier)
            shell.jumpToMe()
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(
                SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT,
                shell.consumePendingAuxiliaryDestination(),
            )

            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 180,
                    flingVelocityPtPerSec = 950,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)

            // Guest starter tier permits local Me / Alone Time / Horizon +0.5 / Grammar, but guards
            // circle-only +1 Broadcasts, Custom Sounds, Etiquette, and Share Target.
            shell.syncAuthTier(userId = "guest:1234", isGuest = true)
            assertEquals(SpatialAuthTier.GUEST_STARTER, shell.authTier)

            shell.jumpToMe(FloorMinus1SideRoom.TRAILING_ALONE_TIME)
            assertEquals(SpatialFloor.MINUS_1_ME, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.TRAILING_ALONE_TIME, shell.minus1SideRoom)

            shell.unfoldToHorizon()
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertFalse(
                shell.onVerticalPullRelease(
                    pullDistancePt = 140,
                    flingVelocityPtPerSec = 850,
                    gestureStartedAtTop = true,
                )
            )
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertEquals(
                SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT,
                shell.consumePendingAuxiliaryDestination(),
            )

            shell.routeMeDirectoryDestination(MeDirectoryDestination.LEARNED_PHRASES)
            assertEquals(
                SpatialAuxiliaryDestination.GRAMMAR,
                shell.consumePendingAuxiliaryDestination(),
            )

            for (restricted in
                listOf(
                    MeDirectoryDestination.CUSTOM_SOUNDS,
                    MeDirectoryDestination.ROUTINE_AND_ETIQUETTE,
                    MeDirectoryDestination.HISTORY_BACKUP,
                )) {
                shell.routeMeDirectoryDestination(restricted)
                assertEquals(
                    SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT,
                    shell.consumePendingAuxiliaryDestination(),
                )
            }
        }

    @Test
    fun `sign out and account deletion reset floor to 0 and wipe all 4 local spatial stores`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell
            val nowMs = 1_798_200_000_000L

            // Populate real state on disk across all 4 spatial stores.
            shell.meStore.selectTheme(MeSpaceAppTheme.WARM_ESPRESSO, nowMs = nowMs)
            shell.meStore.processTurn("note: secret private journal entry", nowMs = nowMs)
            assertTrue(shell.meStore.timeline.isNotEmpty())

            shell.aloneTimeStore.startSession(AloneTimeDurationPreset.MINUTES_45, nowMs = nowMs)
            assertTrue(shell.aloneTimeStore.sessionState.phase.isSanctuaryActive)

            val savedMirror =
                shell.mirrorVault.saveActiveIdentity(
                    MirrorLocalVault.defaultStarterIdentity()
                        .copy(mode = MirrorIdentityMode.AVATAR, speciesId = "moon_bear")
                )
            assertEquals("moon_bear", savedMirror.speciesId)
            assertTrue(fixture.mirrorVaultDir.exists())

            val broadcastEnv =
                BroadcastInnerEnvelope(
                    broadcastId = "11111111-2222-4333-8444-555555555555",
                    sentAtMs = nowMs,
                    expiresAtMs = nowMs + BroadcastsPolicy.DEFAULT_TTL_SECONDS * 1_000L,
                    audienceSubsetId = "circle.close",
                    keyEpoch = 1,
                    content = BroadcastInnerContent.StatusNote(text = "Warm tea on the balcony"),
                )
            assertTrue(
                shell.broadcastsStore.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = "peer-alex",
                        senderDisplayName = "Alex Rivera",
                        envelope = broadcastEnv,
                        receivedAtMs = nowMs,
                        isSeen = false,
                    ),
                    nowMs = nowMs,
                )
            )
            assertEquals(1, shell.broadcastsStore.localState.activePayloads.size)

            // Leave shell on +1 Broadcasts with active search query.
            shell.openBroadcasts()
            shell.updateSearchQuery("balcony")
            assertEquals(SpatialFloor.PLUS_1_BROADCASTS, shell.currentFloor)

            // Trigger atomic sign-out / erasure reset.
            shell.resetForSignOutOrErasure(
                noBackupFilesDir = fixture.noBackupDir,
                mePrefs = fixture.mePrefs,
                aloneTimePrefs = fixture.alonePrefs,
                broadcastsPrefs = fixture.broadcastsPrefs,
                isAccountDeletion = true,
            )

            // Shell returns to Floor 0 with zero transient residue.
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(FloorMinus1SideRoom.CENTER_ME, shell.minus1SideRoom)
            assertEquals(0f, shell.horizonExpandFraction, 0.001f)
            assertEquals("", shell.inboxSearchQuery)
            assertEquals("", shell.omnibar.query)

            // All 4 live store instances are wiped in memory AND zero files remain on disk.
            assertTrue(shell.meStore.timeline.isEmpty())
            assertEquals(MeSpaceAppTheme.GUAVA_CREAM, shell.meStore.activeTheme)
            assertFalse(shell.aloneTimeStore.sessionState.phase.isSanctuaryActive)
            assertNull(shell.mirrorVault.currentState.activeIdentity)
            assertTrue(shell.broadcastsStore.localState.activePayloads.isEmpty())

            assertFalse(File(fixture.noBackupDir, MeSpaceStore.DIR_NAME).exists())
            assertFalse(File(fixture.noBackupDir, "alone-time").exists())
            assertFalse(fixture.mirrorVaultDir.exists())
            assertFalse(File(fixture.noBackupDir, "broadcasts").exists())
        }

    @Test
    fun `horizon pan offset persists across floor 0 and plus0_5 transitions and resets on sign out`() =
        withSpatialFixture { fixture ->
            val shell = fixture.shell
            assertEquals(0f, shell.horizonPanOffsetPt, 0.0001f)

            // Pan from NYC to Tokyo on Floor 0.
            shell.updateHorizonPanOffset(640.5f)
            assertEquals(640.5f, shell.horizonPanOffsetPt, 0.0001f)

            // Expand to Floor +0.5 -> stays on Tokyo.
            shell.unfoldToHorizon()
            assertEquals(SpatialFloor.PLUS_0_5_HORIZON, shell.currentFloor)
            assertEquals(640.5f, shell.horizonPanOffsetPt, 0.0001f)

            // Pan further on Floor +0.5 and return to Floor 0 -> preserved.
            shell.updateHorizonPanOffset(1024f)
            shell.jumpToChats()
            assertEquals(SpatialFloor.ZERO_CHATS, shell.currentFloor)
            assertEquals(1024f, shell.horizonPanOffsetPt, 0.0001f)

            // Non-finite input sanitizes to 0f.
            shell.updateHorizonPanOffset(Float.NaN)
            assertEquals(0f, shell.horizonPanOffsetPt, 0.0001f)

            // Sign-out / erasure strictly resets pan offset to 0f.
            shell.updateHorizonPanOffset(312f)
            shell.resetForSignOutOrErasure(
                noBackupFilesDir = fixture.noBackupDir,
                mePrefs = fixture.mePrefs,
                aloneTimePrefs = fixture.alonePrefs,
                broadcastsPrefs = fixture.broadcastsPrefs,
            )
            assertEquals(0f, shell.horizonPanOffsetPt, 0.0001f)

            // Signed-out tier sync also clears pan offset.
            shell.updateHorizonPanOffset(220f)
            shell.syncAuthTier(userId = null, isGuest = false)
            assertEquals(0f, shell.horizonPanOffsetPt, 0.0001f)
        }

    private data class SpatialFixture(
        val rootDir: File,
        val noBackupDir: File,
        val mirrorVaultDir: File,
        val mePrefs: SharedPreferences,
        val alonePrefs: SharedPreferences,
        val broadcastsPrefs: SharedPreferences,
        val shell: SpatialShellCoordinator,
    )

    private fun withSpatialFixture(block: (SpatialFixture) -> Unit) {
        val rootDir = Files.createTempDirectory("vipi-spatial-shell-test").toFile()
        try {
            val noBackupDir = File(rootDir, "no_backup").apply { mkdirs() }
            val mirrorVaultDir = File(noBackupDir, MirrorLocalVault.VAULT_DIR_NAME)
            val mirrorGiftDir = File(rootDir, "mirror_gifts")
            val mePrefs = SpatialTestMemoryPrefs()
            val alonePrefs = SpatialTestMemoryPrefs()
            val broadcastsPrefs = SpatialTestMemoryPrefs()
            val fixedClock = { 1_798_200_000_000L }

            val meStore =
                MeSpaceStore(
                    noBackupFilesDir = noBackupDir,
                    prefs = mePrefs,
                    knownLanguage = "en",
                    targetLanguage = "es",
                    initialContacts = sampleContacts,
                    clockMs = fixedClock,
                )
            val aloneStore =
                AloneTimeLocalStore(
                    noBackupFilesDir = noBackupDir,
                    prefs = alonePrefs,
                    selfPeerId = "self-user",
                    zoneIdProvider = { ZoneId.of("UTC") },
                    clockMs = fixedClock,
                )
            val mirrorVault = MirrorLocalVault.createForDirectory(mirrorVaultDir, mirrorGiftDir)
            val broadcastsStore =
                BroadcastsLocalStore(
                    noBackupFilesDir = noBackupDir,
                    prefs = broadcastsPrefs,
                    selfUserId = "self-user",
                    selfDisplayName = "You",
                    zoneIdProvider = { ZoneId.of("UTC") },
                    clockMs = fixedClock,
                )
            val shell =
                SpatialShellCoordinator(
                    meStore = meStore,
                    aloneTimeStore = aloneStore,
                    mirrorVault = mirrorVault,
                    broadcastsStore = broadcastsStore,
                    initialAuthTier = SpatialAuthTier.FULL_ACCOUNT,
                )
            block(
                SpatialFixture(
                    rootDir = rootDir,
                    noBackupDir = noBackupDir,
                    mirrorVaultDir = mirrorVaultDir,
                    mePrefs = mePrefs,
                    alonePrefs = alonePrefs,
                    broadcastsPrefs = broadcastsPrefs,
                    shell = shell,
                )
            )
        } finally {
            rootDir.deleteRecursively()
        }
    }

    private class SpatialTestMemoryPrefs : SharedPreferences {
        private val map = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(map)

        override fun getString(key: String?, defValue: String?): String? =
            (key?.let { map[it] } as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (key?.let { map[it] } as? MutableSet<String>) ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (key?.let { map[it] } as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (key?.let { map[it] } as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (key?.let { map[it] } as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (key?.let { map[it] } as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = key != null && map.containsKey(key)

        override fun edit(): SharedPreferences.Editor = EditorImpl()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(
                key: String?,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toMutableSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor =
                apply {
                    if (key != null) pending[key] = value
                }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

            override fun commit(): Boolean {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
                return true
            }

            override fun apply() {
                commit()
            }
        }
    }
}
