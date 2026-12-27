import CoreGraphics
import Foundation
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class WalkieFlowHardwareTests: XCTestCase {
    func testCallMeTapConfirmSettleAndPullPastIntoWalkieControllerFlow() {
        let coordinator = WalkieFlowSessionCoordinator()
        let controller = WalkieSwipeRowController(coordinator: coordinator)
        let uiState = WalkieSwipeRowUiState(
            threadId: "peer-maya", displayName: "Maya Chen", supportsCallMe: true
        )
        let cfg = uiState.toSwipeConfig(isRtl: false, reduceMotion: false)

        // 1. Partial swipe < 52pt -> CALL_ME_PEEK -> dismissed noop (0pt)
        XCTAssertTrue(
            controller.onDragBegan(config: cfg, startXInRowDp: 64, rowWidthDp: 375, nowMs: 1_000))
        XCTAssertNil(controller.onDragDelta(config: cfg, rawDxDp: 40, rawDyDp: 0, nowMs: 1_050))
        XCTAssertEqual(controller.gestureState.phase, .callMePeek)
        XCTAssertEqual(controller.onDragEnded(config: cfg, nowMs: 1_100).kind, .dismissedNoop)
        XCTAssertEqual(controller.settledLogicalOffsetDp, 0)

        // 2. Swipe 52..115pt -> CALL_ME_ARMED -> settles open at +92pt (NEVER auto-fires!)
        XCTAssertTrue(
            controller.onDragBegan(config: cfg, startXInRowDp: 64, rowWidthDp: 375, nowMs: 2_000))
        XCTAssertEqual(
            controller.onDragDelta(config: cfg, rawDxDp: 76, rawDyDp: 0, nowMs: 2_050),
            .callMeArm
        )
        XCTAssertEqual(controller.gestureState.phase, .callMeArmed)
        XCTAssertNil(controller.activeCaptureFor("peer-maya"))
        let settled = controller.onDragEnded(config: cfg, nowMs: 2_100)
        XCTAssertEqual(settled.kind, .settledCallMeOpen)
        XCTAssertEqual(settled.settledLogicalOffsetDp, 92)
        XCTAssertEqual(controller.settledLogicalOffsetDp, 92)

        // 3. Continue pulling right from settled +92pt tray past 116pt -> Walkie PTT starts!
        XCTAssertTrue(
            controller.onDragBegan(config: cfg, startXInRowDp: 120, rowWidthDp: 375, nowMs: 3_000))
        XCTAssertEqual(
            controller.onDragDelta(config: cfg, rawDxDp: 32, rawDyDp: 0, nowMs: 3_050),
            .walkieStart
        )
        XCTAssertEqual(controller.gestureState.phase, .expressWalkiePtt)
        XCTAssertEqual(controller.activeCaptureFor("peer-maya")?.mode, .walkiePtt)

        // 4. Pull back below hysteresis (88pt) -> EXPRESS_CANCEL_ZONE (NEVER drops back to CALL_ME_ARMED!)
        XCTAssertEqual(
            controller.onDragDelta(config: cfg, rawDxDp: -10, rawDyDp: 0, nowMs: 3_200),
            .cancelZoneWarn
        )
        XCTAssertEqual(controller.gestureState.phase, .expressCancelZone)
        let cancelled = controller.onDragEnded(config: cfg, nowMs: 3_400)
        XCTAssertEqual(cancelled.kind, .cancelledInCancelZone)
        XCTAssertEqual(cancelled.settledLogicalOffsetDp, 0)
        XCTAssertNil(controller.activeCaptureFor("peer-maya"))
    }

    func testLeadingSwipeWalkiePttHysteresisCancelAnd15sVideoCircleEscalation() {
        let coordinator = WalkieFlowSessionCoordinator()
        let controller = WalkieSwipeRowController(coordinator: coordinator)
        let uiState = WalkieSwipeRowUiState(
            threadId: "peer-maya",
            displayName: "Maya Lin",
            hasPtChannelEntitlement: true,
            captionsEnabled: true,
            captionLanguageTag: "en",
            supportsCallMe: false
        )
        let config = uiState.toSwipeConfig(isRtl: false, reduceMotion: false)

        XCTAssertTrue(
            controller.onDragBegan(
                config: config,
                startXInRowDp: 64,
                rowWidthDp: 375,
                nowMs: 1_000
            )
        )

        // Below 48pt Walkie detent: peek only, zero active capture.
        XCTAssertNil(controller.onDragDelta(config: config, rawDxDp: 28, rawDyDp: 2, nowMs: 1_040))
        XCTAssertEqual(controller.gestureState.phase, .expressPeek)
        XCTAssertNil(controller.activeCaptureFor("peer-maya"))

        // Cross 48pt Walkie PTT detent: starts active capture on PTChannelManager rail + Horizon ripple.
        let walkieCue = controller.onDragDelta(config: config, rawDxDp: 52, rawDyDp: 2, nowMs: 1_100)
        XCTAssertEqual(walkieCue, .walkieStart)
        XCTAssertEqual(controller.gestureState.phase, .expressWalkiePtt)
        XCTAssertEqual(controller.activeCaptureFor("peer-maya")?.transportRail, .ptChannelManager)
        let activeRipples = coordinator.state.activeHorizonRipples(nowMs: 1_200)
        XCTAssertEqual(activeRipples.count, 1)
        XCTAssertFalse(activeRipples[0].leaksContentPreview)

        // Hysteresis hold at 32pt stays active; drop to 31pt enters cancel zone.
        XCTAssertNil(controller.onDragDelta(config: config, rawDxDp: 32, rawDyDp: 2, nowMs: 1_300))
        XCTAssertEqual(controller.gestureState.phase, .expressWalkiePtt)
        let cancelCue = controller.onDragDelta(config: config, rawDxDp: 31, rawDyDp: 2, nowMs: 1_400)
        XCTAssertEqual(cancelCue, .cancelZoneWarn)
        XCTAssertEqual(controller.gestureState.phase, .expressCancelZone)

        let cancelled = controller.onDragEnded(config: config, nowMs: 2_000)
        XCTAssertEqual(cancelled.kind, .cancelledInCancelZone)
        XCTAssertTrue(coordinator.state.committedCaptures().isEmpty)
        XCTAssertTrue(coordinator.state.activeHorizonRipples(nowMs: 2_000).isEmpty)

        // Escalate Walkie -> deep pull (>= 132pt) Video Circle with sanitized captions + 1:1 circle crop.
        controller.onDragBegan(config: config, startXInRowDp: 70, rowWidthDp: 375, nowMs: 3_000)
        controller.onDragDelta(config: config, rawDxDp: 56, rawDyDp: 0, nowMs: 3_050)
        XCTAssertTrue(
            coordinator.state.updateLiveTranscript(
                expectedThreadId: "peer-maya",
                rawTranscript: "  Meet   at the park! \n "
            )
        )
        let videoCue = controller.onDragDelta(config: config, rawDxDp: 136, rawDyDp: 3, nowMs: 3_200)
        XCTAssertEqual(videoCue, .videoCircleLock)
        XCTAssertEqual(controller.gestureState.phase, .expressVideoCircle)

        // Hysteresis hold at 88pt stays Video Circle; 87pt warns cancel; 132pt re-locks.
        controller.onDragDelta(config: config, rawDxDp: 88, rawDyDp: 3, nowMs: 3_500)
        XCTAssertEqual(controller.gestureState.phase, .expressVideoCircle)
        XCTAssertEqual(
            controller.onDragDelta(config: config, rawDxDp: 87, rawDyDp: 3, nowMs: 3_600),
            .cancelZoneWarn
        )
        XCTAssertEqual(
            controller.onDragDelta(config: config, rawDxDp: 132, rawDyDp: 3, nowMs: 3_700),
            .videoCircleLock
        )

        let committed = controller.onDragEnded(config: config, nowMs: 6_450)
        XCTAssertEqual(committed.kind, .committedVideoCircle)
        XCTAssertEqual(committed.committedCapture?.recipientThreadId, "peer-maya")
        XCTAssertEqual(committed.committedCapture?.durationMs, 3_400)
        XCTAssertEqual(committed.committedCapture?.maxAllowedDurationMs, 15_000)
        XCTAssertEqual(committed.committedCapture?.videoCropSpec?.aspectRatio, "1:1")
        XCTAssertEqual(committed.committedCapture?.videoCropSpec?.cropMask, "circle")
        XCTAssertEqual(committed.committedCapture?.videoCropSpec?.frameDimensionPx, 360)
        XCTAssertEqual(committed.committedCapture?.captions.transcriptPreview, "Meet at the park!")
    }

    func testHardCapAutoCommitEnforces15sVideoCircleAnd30sWalkiePttLimits() {
        let controller = WalkieSwipeRowController()
        let uiState = WalkieSwipeRowUiState(
            threadId: "peer-kenji", displayName: "Kenji Sato", supportsCallMe: false)
        let config = uiState.toSwipeConfig(isRtl: false, reduceMotion: false)

        controller.onDragBegan(config: config, startXInRowDp: 80, rowWidthDp: 375, nowMs: 10_000)
        controller.onDragDelta(config: config, rawDxDp: 140, rawDyDp: 0, nowMs: 10_100)
        XCTAssertNil(controller.onTimerTick(config: config, nowMs: 25_099))
        XCTAssertEqual(controller.activeCountdownFor("peer-kenji")?.remainingSecondsCeil, 1)

        let autoVideo = controller.onTimerTick(config: config, nowMs: 25_100)
        XCTAssertEqual(autoVideo?.kind, .committedVideoCircle)
        XCTAssertEqual(autoVideo?.committedCapture?.durationMs, 15_000)
        XCTAssertFalse(controller.isDragging)

        controller.onDragBegan(config: config, startXInRowDp: 80, rowWidthDp: 375, nowMs: 30_000)
        controller.onDragDelta(config: config, rawDxDp: 60, rawDyDp: 0, nowMs: 30_050)
        XCTAssertNil(controller.onTimerTick(config: config, nowMs: 60_049))
        let autoWalkie = controller.onTimerTick(config: config, nowMs: 60_050)
        XCTAssertEqual(autoWalkie?.kind, .committedWalkiePtt)
        XCTAssertEqual(autoWalkie?.committedCapture?.durationMs, 30_000)
        XCTAssertEqual(autoWalkie?.committedCapture?.appGroupSoundCompatible, true)
    }

    func testInteractivePopBackEdgeGuardAndRtlMirroringOnCompact375PtWidth() {
        let controller = WalkieSwipeRowController()
        let uiState = WalkieSwipeRowUiState(
            threadId: "peer-noor", displayName: "Noor", supportsCallMe: false)
        let ltrConfig = uiState.toSwipeConfig(isRtl: false, reduceMotion: false)
        let rtlConfig = uiState.toSwipeConfig(isRtl: true, reduceMotion: false)

        // LTR: 19pt (< 20pt) rejected to protect iOS interactive pop-back; 20pt accepted.
        controller.onDragBegan(config: ltrConfig, startXInRowDp: 19, rowWidthDp: 375, nowMs: 100)
        controller.onDragDelta(config: ltrConfig, rawDxDp: 64, rawDyDp: 0, nowMs: 140)
        XCTAssertEqual(controller.gestureState.directionLock, .systemEdgeRejected)
        controller.onDragCancelled(threadId: "peer-noor")

        controller.onDragBegan(config: ltrConfig, startXInRowDp: 20, rowWidthDp: 375, nowMs: 200)
        controller.onDragDelta(config: ltrConfig, rawDxDp: 64, rawDyDp: 0, nowMs: 240)
        XCTAssertEqual(controller.gestureState.directionLock, .express)
        controller.onDragCancelled(threadId: "peer-noor")

        // RTL: 356pt on 375pt row (375 - 356 = 19 < 20pt) rejected; 355pt accepted.
        controller.onDragBegan(config: rtlConfig, startXInRowDp: 356, rowWidthDp: 375, nowMs: 300)
        controller.onDragDelta(config: rtlConfig, rawDxDp: -64, rawDyDp: 0, nowMs: 340)
        XCTAssertEqual(controller.gestureState.directionLock, .systemEdgeRejected)
        controller.onDragCancelled(threadId: "peer-noor")

        controller.onDragBegan(config: rtlConfig, startXInRowDp: 355, rowWidthDp: 375, nowMs: 400)
        controller.onDragDelta(config: rtlConfig, rawDxDp: -64, rawDyDp: 0, nowMs: 450)
        XCTAssertEqual(controller.gestureState.phase, .expressWalkiePtt)
        XCTAssertEqual(controller.currentLogicalOffsetDp(), 64)
        XCTAssertEqual(controller.currentVisualTranslationDp(isRtl: true), -64)
        XCTAssertEqual(
            controller.onDragEnded(config: rtlConfig, nowMs: 1_100).kind, .committedWalkiePtt)

        // RTL trailing Triage (+90pt physical -> -148pt settled logical, +148pt visual).
        controller.onDragBegan(config: rtlConfig, startXInRowDp: 200, rowWidthDp: 375, nowMs: 1_500)
        XCTAssertEqual(
            controller.onDragDelta(config: rtlConfig, rawDxDp: 90, rawDyDp: 0, nowMs: 1_560),
            .triageArm
        )
        let settled = controller.onDragEnded(config: rtlConfig, nowMs: 1_600)
        XCTAssertEqual(settled.kind, .settledTriageOpen)
        XCTAssertEqual(controller.settledLogicalOffsetDp, -WalkieFlowPolicy.triageTrayWidthDp)
        XCTAssertEqual(
            controller.currentVisualTranslationDp(isRtl: true), WalkieFlowPolicy.triageTrayWidthDp)
    }

    func testRapidFirePreemptionAcrossPinnedRowsAndThreadRightwardFlowMediaRadio() {
        let shared = WalkieFlowSessionCoordinator()
        let rowA = WalkieSwipeRowController(coordinator: shared)
        let rowB = WalkieSwipeRowController(coordinator: shared)
        let cfgA = WalkieSwipeRowUiState(threadId: "maya", displayName: "Maya", supportsCallMe: false)
            .toSwipeConfig(isRtl: false, reduceMotion: false)
        let cfgB = WalkieSwipeRowUiState(threadId: "sofia", displayName: "Sofia", supportsCallMe: false)
            .toSwipeConfig(isRtl: false, reduceMotion: false)

        rowA.onDragBegan(config: cfgA, startXInRowDp: 80, rowWidthDp: 375, nowMs: 1_000)
        rowA.onDragDelta(config: cfgA, rawDxDp: 64, rawDyDp: 0, nowMs: 1_050)
        rowB.onDragBegan(config: cfgB, startXInRowDp: 80, rowWidthDp: 375, nowMs: 1_950)
        rowB.onDragDelta(config: cfgB, rawDxDp: 64, rawDyDp: 0, nowMs: 2_000)
        XCTAssertEqual(shared.state.committedCaptures().count, 1)
        XCTAssertEqual(shared.state.committedCaptures().first?.recipientThreadId, "maya")
        XCTAssertEqual(
            rowB.onDragEnded(config: cfgB, nowMs: 2_700).committedCapture?.recipientThreadId, "sofia")

        // In-Thread Rightward Flow: OS pop-back allowed ONLY on .chat leading 8%.
        let flow = ThreadRightwardFlowController(threadId: "thread-tokyo", coordinator: shared)
        XCTAssertTrue(flow.shouldAllowSystemBackPop(isRtl: false, touchStartXFraction: 0.04))
        XCTAssertTrue(flow.shouldAllowSystemBackPop(isRtl: true, touchStartXFraction: 0.96))
        XCTAssertFalse(flow.shouldAllowSystemBackPop(isRtl: false, touchStartXFraction: 0.15))

        // Bubble swipe-to-reply damped detent (56pt arm, 52pt hold, 51pt disarm, 120pt forward escape).
        flow.onBubbleDragStep(
            messageId: "m1", rawDxDp: 58, rawDyDp: 0, isRtl: false, reduceMotion: false)
        XCTAssertTrue(flow.isBubbleReplyArmed)
        flow.onBubbleDragStep(
            messageId: "m1", rawDxDp: 52, rawDyDp: 0, isRtl: false, reduceMotion: false)
        XCTAssertTrue(flow.isBubbleReplyArmed)
        flow.onBubbleDragStep(
            messageId: "m1", rawDxDp: 51, rawDyDp: 0, isRtl: false, reduceMotion: false)
        XCTAssertFalse(flow.isBubbleReplyArmed)

        let guarded = flow.onBubbleDragStep(
            messageId: "m1",
            rawDxDp: -90,
            rawDyDp: 2,
            isRtl: false,
            reduceMotion: false
        )
        XCTAssertEqual(guarded.outcome, .bubbleDetentGuarded)
        let escaped = flow.onBubbleDragStep(
            messageId: "m1",
            rawDxDp: -124,
            rawDyDp: 2,
            isRtl: false,
            reduceMotion: false
        )
        XCTAssertEqual(escaped.outcome, .stepPaneForward)
        XCTAssertEqual(flow.activePane, .plansAndPlay)
        XCTAssertFalse(flow.shouldAllowSystemBackPop(isRtl: false, touchStartXFraction: 0.03))

        // Advance to .mediaRadioCapsules, then verify leading-edge swipe steps back to .plansAndPlay.
        _ = flow.evaluateAndCommitHorizontalSwipe(
            isRtl: false,
            touchStartXFraction: 0.5,
            rawDxDp: -80,
            rawDyDp: 0,
            velocityXDpPerSec: -400,
            reduceMotion: false
        )
        XCTAssertEqual(flow.activePane, .mediaRadioCapsules)
        let stepBack = flow.evaluateAndCommitHorizontalSwipe(
            isRtl: false,
            touchStartXFraction: 0.02,
            rawDxDp: 84,
            rawDyDp: 0,
            velocityXDpPerSec: 450,
            reduceMotion: true
        )
        XCTAssertEqual(stepBack.outcome, .stepPaneBackward)
        XCTAssertFalse(stepBack.allowsSystemBackPop)
        XCTAssertEqual(stepBack.transitionDurationMs, 120)
        XCTAssertEqual(flow.activePane, .plansAndPlay)

        // Verify iOS Apple Music .findEquivalents + .tail append & Live Radio Tune-In at positionMs == 0.
        let flowState = ThreadRightwardFlowUiState(
            threadId: "thread-tokyo",
            selfUserId: "self",
            threadTitle: "Tokyo Friends",
            musicProvider: .appleMusic,
            userStorefront: "us",
            activePlayingThreadId: "thread-tokyo",
            currentSystemEntryItemId: "msg-a:0",
            messagesForMediaQueue: [
                ThreadMessageMediaInput(
                    messageId: "msg-a",
                    createdAtMs: 1_000,
                    senderUserId: "maya",
                    bodyText:
                        "https://music.apple.com/jp/album/night/1440857781?i=1440857789 https://youtu.be/dQw4w9WgXcQ",
                    metadataByTrackIndex: [
                        0: E2eeTrackMetadata(isrc: "JPPO02000001", title: "Night Walk", artist: "Aoi")
                    ]
                )
            ],
            radioBeacons: [
                LiveRadioPresenceBeacon(
                    threadId: "thread-tokyo",
                    userId: "maya",
                    displayName: "Maya",
                    isListening: true,
                    inThreadRadio: true,
                    queueItemId: "msg-a:0",
                    provider: .appleMusic,
                    providerTrackId: "1440857789",
                    trackTitle: "Night Walk",
                    emittedAtMs: 45_000
                )
            ],
            peerTrustByUserId: ["maya": MediaPeerTrust(isTrusted: true, isBlocked: false)],
            nowMs: 50_000
        )

        let queues = flow.deriveMediaQueues(flowState)
        XCTAssertEqual(queues.musicQueue.count, 1)
        XCTAssertEqual(queues.youtubeQueue.count, 1)
        let presence = flow.deriveLiveRadioPresence(flowState, queues: queues)
        XCTAssertEqual(presence.activeCount, 1)
        let tuneIn = flow.tuneInLiveRadio(flowState, queues: queues, presence: presence)
        XCTAssertEqual(tuneIn?.cursor.positionMs, 0)
        XCTAssertEqual(flow.musicCursor, tuneIn?.cursor)

        let appleOut = flow.playMusicFromHere(flowState, queues: queues, targetItemId: "msg-a:0")
        XCTAssertEqual(flow.musicCursor, appleOut?.playResult.cursor)
        XCTAssertEqual(appleOut?.appleMusicPlan?.supportedOnPlatform, true)
        XCTAssertEqual(appleOut?.appleMusicPlan?.needsFindEquivalents, true)
        XCTAssertEqual(appleOut?.appleMusicPlan?.shouldAppendTailLive, true)

        shared.state.wipeForAccountDeletion()
        XCTAssertTrue(shared.state.isCompletelyClean)
    }

    func testBundledFloor0CanonicalWireVectorsLoadOnDevice() throws {
        let bundle = Bundle(for: Self.self)
        let bundledUrl = bundle.url(
            forResource: "floor0-walkie-threadflow-vectors-v1",
            withExtension: "json"
        )
        let fallbackUrl = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("qa/protocol/floor0-walkie-threadflow-vectors-v1.json")
        guard
            let targetUrl = bundledUrl
                ?? (FileManager.default.fileExists(atPath: fallbackUrl.path) ? fallbackUrl : nil)
        else {
            XCTFail("Missing floor0-walkie-threadflow-vectors-v1.json in bundle and repo")
            return
        }
        let data = try Data(contentsOf: targetUrl)
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(json["schema_version"] as? Int, WalkieFlowPolicy.schemaVersion)
    }

    func testMorphingVideoCircleGeometryAndWalkieAvatarPulseEnforceZeroVerticalReflow() {
        let idle = WalkieSwipeRowMath.computeMorphingVisualState(
            phase: .idle,
            logicalOffsetDp: 0,
            activeMode: nil,
            audioLevel: 0.8,
            elapsedMs: 400,
            reduceMotion: false,
            displayName: "Maya Lin"
        )
        XCTAssertFalse(idle.showWalkieAvatarPulse)
        XCTAssertFalse(idle.showMorphingVideoCircle)
        XCTAssertEqual(idle.circleDiameterPt, 52, accuracy: 0.01)
        XCTAssertEqual(idle.verticalLayoutHeightDeltaPt, 0)
        XCTAssertEqual(idle.recipientFirstName, "Maya")
        XCTAssertEqual(idle.recipientInitials, "ML")

        let walkieLoud = WalkieSwipeRowMath.computeMorphingVisualState(
            phase: .expressWalkiePtt,
            logicalOffsetDp: 64,
            activeMode: .walkiePtt,
            audioLevel: 0.88,
            elapsedMs: 250,
            reduceMotion: false,
            displayName: "Maya Lin"
        )
        let walkieQuiet = WalkieSwipeRowMath.computeMorphingVisualState(
            phase: .expressWalkiePtt,
            logicalOffsetDp: 64,
            activeMode: .walkiePtt,
            audioLevel: 0.12,
            elapsedMs: 250,
            reduceMotion: false,
            displayName: "Maya Lin"
        )
        XCTAssertTrue(walkieLoud.showWalkieAvatarPulse)
        XCTAssertGreaterThan(walkieLoud.avatarPulseScale, walkieQuiet.avatarPulseScale)
        XCTAssertEqual(walkieLoud.verticalLayoutHeightDeltaPt, 0)

        let fullVideo = WalkieSwipeRowMath.computeMorphingVisualState(
            phase: .expressVideoCircle,
            logicalOffsetDp: 152,
            activeMode: .videoCircle,
            audioLevel: 0.7,
            elapsedMs: 4_000,
            reduceMotion: false,
            displayName: "Maya Lin"
        )
        XCTAssertTrue(fullVideo.showMorphingVideoCircle)
        XCTAssertEqual(fullVideo.morphFraction, 1.0, accuracy: 0.001)
        XCTAssertEqual(fullVideo.circleDiameterPt, 172, accuracy: 0.01)
        XCTAssertEqual(fullVideo.verticalLayoutHeightDeltaPt, 0)

        let shrinkCancel = WalkieSwipeRowMath.computeMorphingVisualState(
            phase: .expressCancelZone,
            logicalOffsetDp: 60,
            activeMode: .videoCircle,
            audioLevel: 0.5,
            elapsedMs: 4_500,
            reduceMotion: false,
            displayName: "Maya Lin"
        )
        XCTAssertGreaterThan(shrinkCancel.morphFraction, 0.10)
        XCTAssertLessThan(shrinkCancel.circleDiameterPt, 100)
        XCTAssertEqual(shrinkCancel.verticalLayoutHeightDeltaPt, 0)
    }

    func testVideoCircleCameraSessionControllerPermissionFallbackStartAndCleanTeardown() {
        let deniedController = WalkieVideoCircleCameraSessionController(
            authorizationProvider: { .notDetermined },
            hardwareProbeProvider: { .init(hasFrontCamera: true, hasBackCamera: true) },
            useSyntheticSessionDriver: true
        )
        let deniedDecision = deniedController.updateLifecycle(
            swipePhase: .expressVideoCircle,
            isAppForeground: true
        )
        XCTAssertFalse(deniedDecision.shouldRunSession)
        XCTAssertTrue(deniedDecision.showFallbackGlyph)
        XCTAssertFalse(deniedController.isSessionRunning)
        XCTAssertEqual(deniedController.startTransitionCount, 0)

        let authorizedController = WalkieVideoCircleCameraSessionController(
            authorizationProvider: { .authorized },
            hardwareProbeProvider: { .init(hasFrontCamera: true, hasBackCamera: true) },
            useSyntheticSessionDriver: true
        )
        _ = authorizedController.updateLifecycle(
            swipePhase: .expressWalkiePtt,
            isAppForeground: true
        )
        XCTAssertFalse(authorizedController.isSessionRunning)

        let started = authorizedController.updateLifecycle(
            swipePhase: .expressVideoCircle,
            isAppForeground: true
        )
        XCTAssertTrue(started.shouldRunSession)
        XCTAssertEqual(started.selectedLens, .front)
        XCTAssertTrue(authorizedController.isSessionRunning)
        XCTAssertEqual(authorizedController.activeLens, .front)
        XCTAssertEqual(authorizedController.startTransitionCount, 1)

        _ = authorizedController.updateLifecycle(
            swipePhase: .expressCancelZone,
            isAppForeground: true
        )
        XCTAssertFalse(authorizedController.isSessionRunning)
        XCTAssertEqual(authorizedController.activeLens, .none)
        XCTAssertEqual(authorizedController.stopTransitionCount, 1)

        _ = authorizedController.updateLifecycle(
            swipePhase: .expressVideoCircle,
            isAppForeground: true
        )
        XCTAssertTrue(authorizedController.isSessionRunning)
        _ = authorizedController.updateLifecycle(
            swipePhase: .expressVideoCircle,
            isAppForeground: false
        )
        XCTAssertFalse(authorizedController.isSessionRunning)
        XCTAssertEqual(authorizedController.stopTransitionCount, 2)
    }
}
