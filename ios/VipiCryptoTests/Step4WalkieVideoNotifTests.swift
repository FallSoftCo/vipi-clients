import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import UserNotifications
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Step4WalkieVideoNotifTests: XCTestCase {
    private func sampleManifest(
        kind: AttachmentKind,
        filename: String? = nil,
        durationMillis: Int? = 8_400,
        transcriptPreview: String? = nil
    ) -> AttachmentManifest {
        let resolvedName =
            filename
            ?? (kind == .video ? "video-circle.mp4" : (kind == .voice ? "voice.m4a" : "file.bin"))
        let contentType = kind == .video ? "video/mp4" : (kind == .voice ? "audio/mp4" : "application/octet-stream")
        return AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: kind,
            key: Data(repeating: 0x3A, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 512,
                ciphertextBytes: 540,
                ciphertextSHA256: String(repeating: "b", count: 64)
            ),
            thumbnail: nil,
            filename: resolvedName,
            contentType: contentType,
            width: kind == .video ? 480 : nil,
            height: kind == .video ? 480 : nil,
            durationMillis: durationMillis,
            transcript_preview: transcriptPreview
        )
    }

    private func sourceURL(relativePath: String) -> URL {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent(relativePath)
    }

    // MARK: - 1. Edge-to-Edge Recessed Under-Chat Walkie Layer & Studio Waveform (#52)

    func testGroupWalkieUnderLayerPolicyWaveformPlayheadAndPullUpHold() {
        XCTAssertEqual(GroupWalkieInlinePolicy.collapsedHeightPt, 24)
        XCTAssertEqual(GroupWalkieInlinePolicy.expandedHeightPt, 96)
        XCTAssertEqual(GroupWalkieInlinePolicy.cornerRadiusPt, 0)
        XCTAssertEqual(GroupWalkieInlinePolicy.waveformBarCount, 96)
        XCTAssertGreaterThanOrEqual(GroupWalkieInlinePolicy.waveformBarCount, 72)
        XCTAssertEqual(WalkieAudioRules.maxLevelHistorySamples, 96)
        XCTAssertEqual(GroupWalkieInlinePolicy.waveformHairlineWidthPt, 1.5, accuracy: 0.01)
        XCTAssertEqual(GroupWalkieInlinePolicy.playheadPositionFraction, 0.72, accuracy: 0.001)
        XCTAssertEqual(GroupWalkieInlinePolicy.pullUpHoldThresholdPt, 44)
        XCTAssertEqual(GroupWalkieInlinePolicy.pullUpHoldDwellSeconds, 0.20, accuracy: 0.001)
        XCTAssertEqual(GroupWalkieInlinePolicy.tapVsHoldThresholdSeconds, 0.24, accuracy: 0.001)

        let playheadIdx = GroupWalkieInlinePolicy.playheadBarIndex()
        XCTAssertEqual(playheadIdx, 68)

        // Recessed layer reveal lift & reserved bottom height prevent ScrollView resize jitter.
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedReservedBottomPt(
                isVisible: false, isExpandedOrActive: false, isPullUpRecording: false
            ),
            0
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedReservedBottomPt(
                isVisible: true, isExpandedOrActive: false, isPullUpRecording: false
            ),
            24
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedReservedBottomPt(
                isVisible: true, isExpandedOrActive: true, isPullUpRecording: true
            ),
            24
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedReservedBottomPt(
                isVisible: true, isExpandedOrActive: true, isPullUpRecording: false
            ),
            96
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedPeekLiftPt(
                overscrollPastBottomPt: 0, isPullUpRecording: false, isExpandedOrActive: false
            ),
            0
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedPeekLiftPt(
                overscrollPastBottomPt: 200, isPullUpRecording: false, isExpandedOrActive: false
            ),
            72
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedPeekLiftPt(
                overscrollPastBottomPt: .nan, isPullUpRecording: false, isExpandedOrActive: false
            ),
            0
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedLayerHeightPt(
                isExpandedOrActive: false, isPullUpRecording: false, overscrollPastBottomPt: 0
            ),
            24
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedLayerHeightPt(
                isExpandedOrActive: true, isPullUpRecording: false, overscrollPastBottomPt: 0
            ),
            96
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.resolvedLayerHeightPt(
                isExpandedOrActive: false, isPullUpRecording: true, overscrollPastBottomPt: 0
            ),
            96
        )

        // Continuous pull-up-and-hold trigger requires threshold + dwell + held finger + not already recording.
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 43.5, holdDurationSeconds: 0.25, isFingerHeld: true, isAlreadyRecording: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 52, holdDurationSeconds: 0.12, isFingerHeld: true, isAlreadyRecording: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 52, holdDurationSeconds: 0.25, isFingerHeld: false, isAlreadyRecording: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 52, holdDurationSeconds: 0.25, isFingerHeld: true, isAlreadyRecording: true
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: .nan, holdDurationSeconds: 0.25, isFingerHeld: true, isAlreadyRecording: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 52, holdDurationSeconds: .infinity, isFingerHeld: true, isAlreadyRecording: false
            )
        )
        XCTAssertTrue(
            GroupWalkieInlinePolicy.shouldActivateFromPullUpHold(
                pullPastBottomPt: 44, holdDurationSeconds: 0.20, isFingerHeld: true, isAlreadyRecording: false
            )
        )

        // Tap-anywhere hands-free toggle vs press-and-hold release-to-send.
        XCTAssertTrue(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                heldSeconds: 0.08, startedRecordingOnThisPress: true, wasHandsFreeBeforePress: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                heldSeconds: 0.24, startedRecordingOnThisPress: true, wasHandsFreeBeforePress: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                heldSeconds: 1.4, startedRecordingOnThisPress: true, wasHandsFreeBeforePress: false
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                heldSeconds: 0.07, startedRecordingOnThisPress: false, wasHandsFreeBeforePress: true
            )
        )
        XCTAssertFalse(
            GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                heldSeconds: .nan, startedRecordingOnThisPress: true, wasHandsFreeBeforePress: false
            )
        )

        // High-density 96-bar studio waveform across idle, recording (playhead scroll + ahead ticks),
        // incoming speaker, and encrypting.
        let idleBars = GroupWalkieInlinePolicy.resolveBannerWaveformBars(
            phase: .idle, liveHistory: [], liveLevel: 0, incomingActive: false, animationPhase: 0
        )
        XCTAssertEqual(idleBars.count, 96)
        XCTAssertTrue(idleBars.allSatisfy { $0 >= 0.03 && $0 <= 0.22 })

        let recBars = GroupWalkieInlinePolicy.resolveBannerWaveformBars(
            phase: .recording,
            liveHistory: [0.05, 0.4, 0.95],
            liveLevel: 0.85,
            incomingActive: false,
            animationPhase: 0.5
        )
        XCTAssertEqual(recBars.count, 96)
        XCTAssertTrue(recBars.allSatisfy { $0 >= 0.03 && $0 <= 1.0 })
        XCTAssertGreaterThan(recBars[playheadIdx], recBars[playheadIdx - 2])
        XCTAssertGreaterThan(recBars[playheadIdx], 0.70)
        // Ahead of the studio playhead needle sits uniform delicate dotted baseline ticks.
        XCTAssertTrue(recBars[(playheadIdx + 1)...].allSatisfy { abs($0 - 0.04) < 0.001 })

        let incomingBars = GroupWalkieInlinePolicy.resolveBannerWaveformBars(
            phase: .idle, liveHistory: [], liveLevel: 0, incomingActive: true, animationPhase: 1.2
        )
        XCTAssertEqual(incomingBars.count, 96)
        XCTAssertTrue(incomingBars.allSatisfy { $0 >= 0.04 && $0 <= 1.0 })
        XCTAssertGreaterThan(incomingBars.max() ?? 0, 0.35)

        let sendingBars = GroupWalkieInlinePolicy.resolveBannerWaveformBars(
            phase: .encrypting, liveHistory: [], liveLevel: 0, incomingActive: false, animationPhase: 0.7
        )
        XCTAssertEqual(sendingBars.count, 96)
        XCTAssertTrue(sendingBars.allSatisfy { $0 >= 0.03 && $0 <= 0.45 })
        XCTAssertTrue(
            GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                barCount: 0, phase: .idle, liveHistory: [], liveLevel: 0, incomingActive: false, animationPhase: 0
            ).isEmpty
        )

        // Elapsed timer and studio copy.
        XCTAssertEqual(GroupWalkieInlinePolicy.formattedElapsed(seconds: 0), "0:00")
        XCTAssertEqual(GroupWalkieInlinePolicy.formattedElapsed(seconds: 4.9), "0:04")
        XCTAssertEqual(GroupWalkieInlinePolicy.formattedElapsed(seconds: 67.2), "1:07")
        XCTAssertEqual(GroupWalkieInlinePolicy.formattedElapsed(seconds: .nan), "0:00")

        XCTAssertEqual(
            GroupWalkieInlinePolicy.bannerStatusLine(
                phase: .idle, elapsedSeconds: 0, incomingSpeakerName: nil, isHandsFree: false, lastError: nil
            ),
            "Tap or hold anywhere"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.bannerStatusLine(
                phase: .recording, elapsedSeconds: 4.4, incomingSpeakerName: nil, isHandsFree: false, lastError: nil
            ),
            "Live · 0:04"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.bannerStatusLine(
                phase: .recording, elapsedSeconds: 4.4, incomingSpeakerName: nil, isHandsFree: true, lastError: nil
            ),
            "Live · 0:04 · Tap to send"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.bannerStatusLine(
                phase: .encrypting, elapsedSeconds: 0, incomingSpeakerName: nil, isHandsFree: false, lastError: nil
            ),
            "Sending…"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.bannerStatusLine(
                phase: .idle, elapsedSeconds: 0, incomingSpeakerName: "Sofía", isHandsFree: false, lastError: nil
            ),
            "Sofía is talking"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.studioHintLabel(
                phase: .recording, incomingSpeakerName: nil, isHandsFree: false, lastError: nil
            ),
            "Release to send"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.studioHintLabel(
                phase: .recording, incomingSpeakerName: nil, isHandsFree: true, lastError: nil
            ),
            "Tap to send"
        )
        XCTAssertNil(GroupWalkieInlinePolicy.liveSpeakerBadge(isRecording: false, incomingSpeakerName: nil))
        XCTAssertEqual(
            GroupWalkieInlinePolicy.liveSpeakerBadge(isRecording: true, incomingSpeakerName: "Kenji")?.text,
            "Live · talking to group"
        )
        XCTAssertEqual(
            GroupWalkieInlinePolicy.liveSpeakerBadge(isRecording: false, incomingSpeakerName: "Kenji")?.text,
            "Kenji is talking"
        )
    }

    func testGroupConversationUIStatePullUpHoldDwellActivationAndEarlyReleaseCancel() async throws {
        let ui = GroupConversationUIState(immersion: ConversationImmersion())
        var activated = 0

        // Early release before dwell cancels cleanly without firing and resets overscroll peek.
        ui.isScrollInteracting = true
        ui.evaluateWalkiePullUpHold(overscrollPastBottomPt: 52, eligible: true) { activated += 1 }
        try await Task.sleep(for: .milliseconds(80))
        ui.isScrollInteracting = false
        ui.cancelGroupWalkiePullUpHold()
        try await Task.sleep(for: .milliseconds(180))
        XCTAssertEqual(activated, 0)
        XCTAssertFalse(ui.isGroupWalkiePullUpRecording)
        XCTAssertEqual(ui.currentOverscrollPastBottomPt, 0)

        // Sustained pull >= 44pt past 0.20s activates exactly once and clears on finger lift.
        ui.isScrollInteracting = true
        ui.evaluateWalkiePullUpHold(overscrollPastBottomPt: 48, eligible: true) { activated += 1 }
        try await Task.sleep(for: .milliseconds(270))
        XCTAssertEqual(activated, 1)
        XCTAssertTrue(ui.isGroupWalkiePullUpRecording)

        ui.isScrollInteracting = false
        ui.cancelGroupWalkiePullUpHold()
        XCTAssertFalse(ui.isGroupWalkiePullUpRecording)
    }

    func testGroupWalkieUsesEdgeToEdgeUnderLayerOutsideScrollWithZeroRoundedChrome() throws {
        let groupViewFile = sourceURL(relativePath: "Vipi/Groups/GroupConversationView.swift")
        if FileManager.default.fileExists(atPath: groupViewFile.path) {
            let source = try String(contentsOf: groupViewFile, encoding: .utf8)
            XCTAssertFalse(source.contains("showGroupWalkie"))
            XCTAssertFalse(source.contains("GroupWalkieStageSheet"))
            XCTAssertFalse(source.contains("GroupWalkieInlinePanel("))
            XCTAssertFalse(source.contains(".sheet(isPresented: $showGroupWalkie)"))
            XCTAssertTrue(source.contains("GroupWalkieUnderLayerView("))
            XCTAssertTrue(source.contains("overscrollPastBottom"))
            XCTAssertTrue(source.contains("evaluateWalkiePullUpHold("))
            XCTAssertTrue(source.contains("pullUpRecording: ui.isGroupWalkiePullUpRecording"))
            // Under-layer MUST live in conversationBody (outside LazyVStack / conversationScroll).
            let bodyRange = try XCTUnwrap(source.range(of: "var conversationBody"))
            let scrollRange = try XCTUnwrap(source.range(of: "var conversationScroll"))
            let footerRange = try XCTUnwrap(source.range(of: "var conversationFooter"))
            let underLayerRange = try XCTUnwrap(source.range(of: "GroupWalkieUnderLayerView("))
            XCTAssertGreaterThan(underLayerRange.lowerBound, bodyRange.lowerBound)
            XCTAssertLessThan(underLayerRange.lowerBound, scrollRange.lowerBound)
            XCTAssertLessThan(underLayerRange.lowerBound, footerRange.lowerBound)
        }

        let walkieFile = sourceURL(relativePath: "Vipi/Groups/GroupWalkiePullUpSheet.swift")
        if FileManager.default.fileExists(atPath: walkieFile.path) {
            let source = try String(contentsOf: walkieFile, encoding: .utf8)
            XCTAssertFalse(source.contains(".sheet("))
            XCTAssertFalse(source.contains("GroupWalkieStageSheet"))
            XCTAssertFalse(source.contains("GroupWalkieInlinePanel"))
            XCTAssertFalse(source.contains("Capsule("))
            XCTAssertFalse(source.contains("RoundedRectangle("))
            XCTAssertFalse(source.contains("chevron.down"))
            XCTAssertFalse(source.contains("chevron.up"))
            XCTAssertFalse(source.contains("whisperMemberStrip"))
            XCTAssertFalse(source.contains("group-walkie-whisper-"))
            XCTAssertFalse(source.contains("holdingMemberID"))
            XCTAssertFalse(source.contains("Whisper 1:1"))
            XCTAssertFalse(source.contains("Divider()"))
            XCTAssertFalse(source.contains("group-walkie-main-orb"))
            XCTAssertFalse(source.contains("wholeGroupWalkieOrb"))
            XCTAssertTrue(source.contains("struct GroupWalkieUnderLayerView"))
            XCTAssertTrue(source.contains("group-walkie-banner"))
            XCTAssertTrue(source.contains("DragGesture(minimumDistance: 0)"))
            XCTAssertTrue(source.contains("Canvas {"))
            XCTAssertTrue(source.contains("LinearGradient("))
            XCTAssertTrue(source.contains("Rectangle()"))
            XCTAssertTrue(source.contains("shouldActivateFromPullUpHold("))
            XCTAssertTrue(source.contains("resolveBannerWaveformBars("))
            XCTAssertTrue(source.contains("shouldToggleHandsFreeOnRelease("))
        }
    }

    // MARK: - 2. Inline Circular Video Circle Playback & Zero "Video" Modal (#21)

    func testVideoCirclePlaybackPolicyProgressFormattingAndPlaceholder() {
        XCTAssertEqual(VideoCirclePlaybackPolicy.diameterPt, 212)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: 0, durationSeconds: 10), 0)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: 5, durationSeconds: 10), 0.5)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: 15, durationSeconds: 10), 1.0)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: -2, durationSeconds: 10), 0)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: 3, durationSeconds: 0), 0)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: .nan, durationSeconds: 10), 0)
        XCTAssertEqual(VideoCirclePlaybackPolicy.normalizedProgress(elapsedSeconds: 3, durationSeconds: .infinity), 0)

        XCTAssertEqual(
            VideoCirclePlaybackPolicy.formattedDuration(
                elapsedSeconds: nil,
                totalSeconds: nil,
                fallbackMillis: 12_400,
                isPlaying: false
            ),
            "0:12"
        )
        XCTAssertEqual(
            VideoCirclePlaybackPolicy.formattedDuration(
                elapsedSeconds: 4.9,
                totalSeconds: 15.0,
                fallbackMillis: 15_000,
                isPlaying: true
            ),
            "0:04"
        )
        XCTAssertEqual(
            VideoCirclePlaybackPolicy.formattedDuration(
                elapsedSeconds: 65.2,
                totalSeconds: 90.0,
                fallbackMillis: nil,
                isPlaying: true
            ),
            "1:05"
        )

        let circle = sampleManifest(kind: .video, filename: "video-circle.mp4", durationMillis: 10_000)
        let regularVideo = sampleManifest(kind: .video, filename: "clip.mp4", durationMillis: 10_000)
        let voice = sampleManifest(kind: .voice)

        XCTAssertTrue(VideoCirclePlaybackPolicy.isVideoCircleAttachment(circle, text: "Video"))
        XCTAssertTrue(VideoCirclePlaybackPolicy.isVideoCircleAttachment(regularVideo, text: "Video circle"))
        XCTAssertFalse(VideoCirclePlaybackPolicy.isVideoCircleAttachment(regularVideo, text: "Check this out"))
        XCTAssertFalse(VideoCirclePlaybackPolicy.isVideoCircleAttachment(voice, text: "Video circle"))

        // Placeholder parity hides redundant "Video circle" caption under circular bubble.
        XCTAssertTrue(ChatItem.isVideoOnlyPlaceholder(text: "Video circle", attachments: [circle]))
        XCTAssertTrue(ChatItem.isVideoOnlyPlaceholder(text: "Video", attachments: [regularVideo]))
        XCTAssertFalse(ChatItem.isVideoOnlyPlaceholder(text: "Look at this sunset", attachments: [circle]))
    }

    func testMediaPlaybackButtonRendersInlineCircularVideoWithZeroModalSheet() throws {
        let buttonFile = sourceURL(relativePath: "Vipi/Media/MediaPlaybackButton.swift")
        if FileManager.default.fileExists(atPath: buttonFile.path) {
            let source = try String(contentsOf: buttonFile, encoding: .utf8)
            XCTAssertFalse(source.contains(".sheet("))
            XCTAssertFalse(source.contains(".navigationTitle(\"Video\")"))
            XCTAssertTrue(source.contains("InlineVideoCirclePlayer("))
        }

        let playerFile = sourceURL(relativePath: "Vipi/Media/InlineVideoCirclePlayer.swift")
        if FileManager.default.fileExists(atPath: playerFile.path) {
            let source = try String(contentsOf: playerFile, encoding: .utf8)
            XCTAssertFalse(source.contains(".sheet("))
            XCTAssertFalse(source.contains(".fullScreenCover("))
            XCTAssertTrue(source.contains("AVPlayerLayer"))
            XCTAssertTrue(source.contains(".resizeAspectFill"))
            XCTAssertTrue(source.contains("clipShape(Circle())"))
            XCTAssertTrue(source.contains("Circle()"))
            XCTAssertTrue(source.contains(".trim(from: 0, to: progress)"))
            XCTAssertTrue(source.contains("AudioSessionCoordinator"))
            XCTAssertTrue(source.contains("VoiceAudioHandoff"))
        }

        // Verify circular player view hosts cleanly with a real intrinsic 212x212 frame.
        let circle = sampleManifest(kind: .video, filename: "video-circle.mp4", durationMillis: 9_000)
        XCTAssertTrue(MediaPlaybackButton.shouldUseVideoCirclePlayer(manifest: circle, text: "Video circle"))
        let landscapeClip = AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .video,
            key: Data(repeating: 0x3A, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 512,
                ciphertextBytes: 540,
                ciphertextSHA256: String(repeating: "c", count: 64)
            ),
            thumbnail: nil,
            filename: "vacation.mp4",
            contentType: "video/mp4",
            width: 1920,
            height: 1080,
            durationMillis: 18_000,
            transcript_preview: nil
        )
        XCTAssertFalse(MediaPlaybackButton.shouldUseVideoCirclePlayer(manifest: landscapeClip, text: "Check this out"))
        let clipHost = UIHostingController(
            rootView: InlineRegularVideoPlayer(manifest: landscapeClip, available: true) {
                throw CancellationError()
            }
        )
        let clipFitted = clipHost.sizeThatFits(in: CGSize(width: 390, height: 400))
        XCTAssertGreaterThan(clipFitted.width, clipFitted.height)

        let host = UIHostingController(
            rootView: InlineVideoCirclePlayer(manifest: circle, available: true) {
                throw CancellationError()
            }
        )
        let fitted = host.sizeThatFits(in: CGSize(width: 390, height: 400))
        XCTAssertEqual(fitted.width, 212, accuracy: 1.0)
        XCTAssertEqual(fitted.height, 212, accuracy: 1.0)
    }

    // MARK: - 3. Centered Swipe-to-Record Video Circle Preview (#22)

    func testCenteredPreviewFrameIsDeadCenterAcrossViewports() {
        let sizes = [
            CGSize(width: 375, height: 667),  // iPhone SE
            CGSize(width: 390, height: 844),  // iPhone 14/15
            CGSize(width: 430, height: 932),  // iPhone Pro Max
            CGSize(width: 1194, height: 834)  // iPad landscape
        ]
        for size in sizes {
            let frame = WalkieSwipeRowMath.computeCenteredPreviewFrame(
                containerSize: size,
                diameterPt: WalkieSwipeRowMath.videoCircleDiameterPt
            )
            XCTAssertEqual(frame.midX, size.width * 0.5, accuracy: 0.01)
            XCTAssertEqual(frame.midY, size.height * 0.5, accuracy: 0.01)
            XCTAssertEqual(frame.width, 172, accuracy: 0.01)
            XCTAssertEqual(frame.height, 172, accuracy: 0.01)
        }

        // Guard against non-finite / negative dimensions.
        let degenerate = WalkieSwipeRowMath.computeCenteredPreviewFrame(
            containerSize: CGSize(width: -10, height: CGFloat.nan),
            diameterPt: -5
        )
        XCTAssertEqual(degenerate, CGRect.zero)
    }

    func testVideoCirclePreviewOverlayHasNoSidewaysRowOffsetAndIsHostedExternally() throws {
        let overlayFile = sourceURL(relativePath: "Vipi/WalkieFlow/WalkieMorphingVideoCircleOverlayView.swift")
        if FileManager.default.fileExists(atPath: overlayFile.path) {
            let source = try String(contentsOf: overlayFile, encoding: .utf8)
            XCTAssertFalse(source.contains("leadingOffset"))
            XCTAssertFalse(source.contains("anchorCenterXPt"))
        }

        let hostFile = sourceURL(relativePath: "Vipi/App/HomeInboxWalkieRowHost.swift")
        if FileManager.default.fileExists(atPath: hostFile.path) {
            let source = try String(contentsOf: hostFile, encoding: .utf8)
            XCTAssertTrue(source.contains("hostsOverlayExternally: true"))
            XCTAssertTrue(source.contains("struct HomeCenteredVideoCircleOverlayHost"))
            XCTAssertTrue(source.contains(".ignoresSafeArea()"))
            XCTAssertTrue(source.contains("computeCenteredPreviewFrame"))
        }

        let homeFile = sourceURL(relativePath: "Vipi/App/HomeView.swift")
        if FileManager.default.fileExists(atPath: homeFile.path) {
            let source = try String(contentsOf: homeFile, encoding: .utf8)
            XCTAssertTrue(source.contains("HomeCenteredVideoCircleOverlayHost(walkieStore: walkieStore)"))
        }
    }

    // MARK: - 4. Single Consolidated Voice/Walkie Notification + Walkie Autoplay Distinction (#6)

    func testConsolidatedVoiceNotificationPolicyAndSingleCaptionInvariant() {
        XCTAssertFalse(ConsolidatedVoiceNotificationPolicy.postsSeparateCaptionNotification)
        XCTAssertEqual(
            ConsolidatedVoiceNotificationPolicy.consolidateVoiceBody(
                transcriptPreview: "Meet at seven!",
                fallback: "Voice message",
                allowTranscriptPreview: true
            ),
            "🎤 \"Meet at seven!\""
        )
        XCTAssertEqual(
            ConsolidatedVoiceNotificationPolicy.consolidateVoiceBody(
                transcriptPreview: nil,
                fallback: "Voice message",
                allowTranscriptPreview: true
            ),
            "Voice message"
        )
        XCTAssertEqual(
            ConsolidatedVoiceNotificationPolicy.consolidateVoiceBody(
                transcriptPreview: "Secret 1234",
                fallback: "Voice message",
                allowTranscriptPreview: false
            ),
            "Voice message"
        )

        let id = UUID().uuidString.lowercased()
        XCTAssertTrue(
            ConsolidatedVoiceNotificationPolicy.isSameMessageDelivery(
                previousMessageID: id,
                nextMessageID: id.uppercased()
            )
        )
        XCTAssertFalse(
            ConsolidatedVoiceNotificationPolicy.isSameMessageDelivery(
                previousMessageID: id,
                nextMessageID: UUID().uuidString
            )
        )
        XCTAssertFalse(
            ConsolidatedVoiceNotificationPolicy.isSameMessageDelivery(
                previousMessageID: nil,
                nextMessageID: id
            )
        )

        let manifestWithTranscript = sampleManifest(
            kind: .voice,
            transcriptPreview: "On my way now"
        )
        XCTAssertEqual(
            NotificationEnvelope.attachmentPreviewLabel(for: [manifestWithTranscript], allowTranscriptPreview: true),
            "🎤 \"On my way now\""
        )
        XCTAssertEqual(
            NotificationEnvelope.attachmentPreviewLabel(for: [manifestWithTranscript], allowTranscriptPreview: false),
            String(localized: "Voice message")
        )
    }

    func testNotificationProcessorNeverPostsSecondCaptionRequest() throws {
        let processorFile = sourceURL(relativePath: "Vipi/Notifications/NotificationServiceProcessor.swift")
        if FileManager.default.fileExists(atPath: processorFile.path) {
            let source = try String(contentsOf: processorFile, encoding: .utf8)
            XCTAssertFalse(source.contains("UNUserNotificationCenter.current().add("))
            XCTAssertTrue(source.contains("activeRequests.removeValue(forKey: invocationID)"))
        }

        let transcriptFile = sourceURL(relativePath: "Vipi/Media/VoiceNoteTranscriptController.swift")
        if FileManager.default.fileExists(atPath: transcriptFile.path) {
            let source = try String(contentsOf: transcriptFile, encoding: .utf8)
            XCTAssertFalse(source.contains("UNNotificationRequest"))
            XCTAssertFalse(source.contains("UNUserNotificationCenter"))
        }
    }

    func testWalkieAutoplayVsRegularVoiceMessageGatingAndDeduplication() {
        let voice = sampleManifest(kind: .voice)
        let video = sampleManifest(kind: .video)
        let msgID = UUID()

        // Classification: strictly "Voice walkie" + single .voice attachment.
        XCTAssertTrue(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "Voice walkie", attachments: [voice]))
        XCTAssertTrue(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "  Voice walkie  ", attachments: [voice]))
        XCTAssertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "Voice message", attachments: [voice]))
        XCTAssertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "", attachments: [voice]))
        XCTAssertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "Listen to this!", attachments: [voice]))
        XCTAssertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "Voice walkie", attachments: [video]))
        XCTAssertFalse(WalkieAutoplayPolicy.isWalkieVoiceMessage(text: "Voice walkie", attachments: [voice, voice]))

        // Positive live foreground incoming Walkie autoplays.
        XCTAssertTrue(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                text: "Voice walkie",
                attachments: [voice],
                isOutgoing: false,
                isForeground: true,
                isVoiceCallActive: false,
                isSanctuaryBlocked: false,
                isMessageRequest: false,
                isBlocked: false,
                isSilent: false,
                messageID: msgID,
                playedIDs: []
            )
        )

        // Regular Voice Message ALWAYS remains tap-to-play.
        XCTAssertFalse(
            WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                text: "Voice message",
                attachments: [voice],
                isOutgoing: false,
                isForeground: true,
                isVoiceCallActive: false,
                isSanctuaryBlocked: false,
                isMessageRequest: false,
                isBlocked: false,
                isSilent: false,
                messageID: msgID,
                playedIDs: []
            )
        )

        // Every safety gate blocks autoplay cleanly.
        let cases: [(Bool, Bool, Bool, Bool, Bool, Bool, Bool, Set<UUID>)] = [
            (true, true, false, false, false, false, false, []),  // outgoing
            (false, false, false, false, false, false, false, []),  // background
            (false, true, true, false, false, false, false, []),  // active voice call
            (false, true, false, true, false, false, false, []),  // Alone Time Sanctuary
            (false, true, false, false, true, false, false, []),  // message request
            (false, true, false, false, false, true, false, []),  // blocked peer
            (false, true, false, false, false, false, true, []),  // silent message
            (false, true, false, false, false, false, false, [msgID])  // already played (scroll-back)
        ]
        for (out, fg, call, sanctuary, req, blocked, silent, played) in cases {
            XCTAssertFalse(
                WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                    text: "Voice walkie",
                    attachments: [voice],
                    isOutgoing: out,
                    isForeground: fg,
                    isVoiceCallActive: call,
                    isSanctuaryBlocked: sanctuary,
                    isMessageRequest: req,
                    isBlocked: blocked,
                    isSilent: silent,
                    messageID: msgID,
                    playedIDs: played
                )
            )
        }

        // Deduplicator enforces never-replay and bounded FIFO eviction.
        let dedup = WalkieAutoplayDeduplicator(maxEntries: 3)
        let a = UUID()
        let b = UUID()
        let c = UUID()
        let d = UUID()
        XCTAssertTrue(dedup.markPlayed(a))
        XCTAssertFalse(dedup.markPlayed(a))
        XCTAssertTrue(dedup.hasPlayed(a))
        dedup.markAllPlayed([b, c, d])
        XCTAssertFalse(dedup.hasPlayed(a))
        XCTAssertTrue(dedup.hasPlayed(b))
        XCTAssertTrue(dedup.hasPlayed(c))
        XCTAssertTrue(dedup.hasPlayed(d))
        dedup.clear()
        XCTAssertTrue(dedup.snapshot().isEmpty)
    }
}
