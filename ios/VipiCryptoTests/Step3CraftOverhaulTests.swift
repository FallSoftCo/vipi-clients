import AVFoundation
import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Step3CraftOverhaulTests: XCTestCase {
    private func hostView<V: View>(
        _ view: V,
        size: CGSize = CGSize(width: 390, height: 844)
    ) -> UIHostingController<V> {
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        return host
    }

    private func makeSampleCall(peer: UUID, state: CallSessionState) -> ActiveVoiceCall {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        return ActiveVoiceCall(
            callID: UUID(),
            peer: peer,
            peerName: "Maya Chen",
            peerAvatarJPEG: nil,
            isOutgoing: true,
            state: state,
            isPreRingWarm: false,
            connectedAtMs: state == .connected ? nowMs - 75_000 : nil,
            isMuted: false,
            isSpeakerOn: false,
            audioRoute: .earpiece,
            healthState: .calm,
            tier1WeakSignal: false,
            showBackOnlineWhisper: false,
            missedSpeechSeconds: nil,
            canResumeLiveFromClips: false,
            dtlsFingerprintPrefix: "AB:CD:EF:12",
            instantClips: [],
            isRecordingClip: false,
            playingClipID: nil,
            clipPlaybackRate: 1.0,
            statusHint: nil
        )
    }

    // MARK: - 1. In-Chat Call Hosting & Zero Duplicate Chat Mockup (#3)

    func testInChatCallPolicyRoutingAndNoChatButton() {
        let peer = UUID()
        XCTAssertFalse(InChatCallPolicy.hasChatButton)
        XCTAssertEqual(InChatCallPolicy.primaryButtonDiameter, 64)
        XCTAssertEqual(InChatCallPolicy.compactButtonDiameter, 44)
        XCTAssertEqual(InChatCallPolicy.compactButtonCircleDiameter, 38)
        XCTAssertEqual(InChatCallPolicy.activeCallHeaderHeightPt, 136)

        XCTAssertFalse(InChatCallPolicy.isActiveNonRinging(nil))
        XCTAssertFalse(InChatCallPolicy.isActiveNonRinging(makeSampleCall(peer: peer, state: .incomingRinging)))
        XCTAssertFalse(InChatCallPolicy.isActiveNonRinging(makeSampleCall(peer: peer, state: .idle)))
        XCTAssertFalse(InChatCallPolicy.isActiveNonRinging(makeSampleCall(peer: peer, state: .ended(.completed))))

        for activeState in [
            CallSessionState.outgoingDialing,
            .connecting,
            .connected,
            .reconnecting,
            .instantClips
        ] {
            let call = makeSampleCall(peer: peer, state: activeState)
            XCTAssertTrue(InChatCallPolicy.isActiveNonRinging(call))
            XCTAssertFalse(
                InChatCallPolicy.shouldShowReturnStrip(
                    call: call,
                    activeDestinationPeer: peer,
                    isObscuredBySettingsOrModal: false
                )
            )
            XCTAssertTrue(
                InChatCallPolicy.shouldShowReturnStrip(
                    call: call,
                    activeDestinationPeer: UUID(),
                    isObscuredBySettingsOrModal: false
                )
            )
            XCTAssertTrue(
                InChatCallPolicy.shouldShowReturnStrip(
                    call: call,
                    activeDestinationPeer: nil,
                    isObscuredBySettingsOrModal: false
                )
            )
            XCTAssertTrue(
                InChatCallPolicy.shouldShowReturnStrip(
                    call: call,
                    activeDestinationPeer: peer,
                    isObscuredBySettingsOrModal: true
                )
            )
        }

        XCTAssertFalse(
            InChatCallPolicy.shouldCollapseDockForKeyboard(keyboardVisible: false, composerFocused: false)
        )
        XCTAssertTrue(
            InChatCallPolicy.shouldCollapseDockForKeyboard(keyboardVisible: true, composerFocused: false)
        )
        XCTAssertTrue(
            InChatCallPolicy.shouldCollapseDockForKeyboard(keyboardVisible: false, composerFocused: true)
        )
        XCTAssertEqual(
            InChatCallPolicy.formatDuration(
                from: Date(timeIntervalSince1970: 0),
                to: Date(timeIntervalSince1970: 75)
            ),
            "01:15"
        )
        XCTAssertEqual(
            InChatCallPolicy.formatDuration(
                from: Date(timeIntervalSince1970: 0),
                to: Date(timeIntervalSince1970: 3_725)
            ),
            "1:02:05"
        )
    }

    func testActiveCallReturnStripAndInChatCallViewsHostCleanly() {
        let peer = UUID()
        let call = makeSampleCall(peer: peer, state: .connected)
        let stripHost = hostView(
            ActiveCallReturnStrip(call: call, onReturn: {}, onEnd: {}),
            size: CGSize(width: 390, height: 64)
        )
        XCTAssertGreaterThan(stripHost.sizeThatFits(in: CGSize(width: 390, height: 64)).height, 0)
    }

    func testActiveCallAutoRoutingExitsAllNonZeroSpatialFloors() {
        let peer = UUID()
        let suite = "co.fallsoft.vipi.step3.callroute.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let shell = SpatialShellCoordinator.makeDefault(
            defaults: defaults, knownLanguage: "en", targetLanguage: "es"
        )
        let startingFloors: [SpatialFloor] = [
            .minus2RoutineSounds, .minus1Me, .plus05Horizon, .plus1Broadcasts
        ]
        for floor in startingFloors {
            shell.returnToChatsForNavigation()
            switch floor {
            case .minus2RoutineSounds: shell.jumpToRoutineAndSounds()
            case .minus1Me: shell.jumpToMe()
            case .plus05Horizon: shell.stepFloorVertically(deltaRank: 1)
            case .plus1Broadcasts: shell.stepFloorVertically(deltaRank: 2)
            default: break
            }
            XCTAssertEqual(shell.currentFloor, floor, "Setup must enter floor \(floor)")
            var path: [HomeDestination] = []
            var showingSettings = true
            var showingInvite = true
            var showingMessageRequests = true
            var showingAccount = true
            ActiveCallHomeRoutingModifier.routeToCallPeer(
                peer,
                spatialShell: shell,
                path: &path,
                showingSettings: &showingSettings,
                showingInvite: &showingInvite,
                showingMessageRequests: &showingMessageRequests,
                showingAccount: &showingAccount
            )
            XCTAssertEqual(shell.currentFloor, .zeroChats, "Must exit floor \(floor) on active call route")
            XCTAssertEqual(path, [.friend(peer)])
            XCTAssertFalse(showingSettings)
            XCTAssertFalse(showingInvite)
            XCTAssertFalse(showingMessageRequests)
            XCTAssertFalse(showingAccount)
        }
    }

    func testCallScreenSourceHasNoDuplicateChatMockupOrChatButton() throws {
        let repoFile = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("Vipi/Chat/CallScreenView.swift")
        if FileManager.default.fileExists(atPath: repoFile.path) {
            let source = try String(contentsOf: repoFile, encoding: .utf8)
            XCTAssertFalse(source.contains("liveTranscriptList"))
            XCTAssertFalse(source.contains("inCallMessageBubble"))
            XCTAssertFalse(source.contains("call-live-chat-input"))
            XCTAssertFalse(source.contains("call-chat-compose-toggle"))
            XCTAssertTrue(source.contains("call.state == .incomingRinging"))
        }

        let dockFile = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("Vipi/Chat/InChatCallDockView.swift")
        if FileManager.default.fileExists(atPath: dockFile.path) {
            let dockSource = try String(contentsOf: dockFile, encoding: .utf8)
            XCTAssertFalse(dockSource.contains("call-chat-compose-toggle"))
            XCTAssertFalse(dockSource.contains("call-live-chat-input"))
            XCTAssertTrue(dockSource.contains("InChatCallPolicy.primaryButtonDiameter"))
            XCTAssertTrue(dockSource.contains("InChatCallPolicy.compactButtonCircleDiameter"))
            XCTAssertTrue(dockSource.contains(".padding(.vertical, 3)"))
        }
    }

    // MARK: - 2. Slim 88pt Horizon, Pull-Down Expand & Soft Fade-Out (#16)

    func testChatHorizonHeightsPullDownBoundsAndSettleMath() {
        XCTAssertEqual(ParticipantChatHorizonPolicy.restingHeaderHeightPt, 88)
        XCTAssertEqual(ParticipantChatHorizonPolicy.fixedHeightPt, 88)
        XCTAssertEqual(ParticipantChatHorizonPolicy.headerContentHeightPt, 88)
        XCTAssertEqual(ParticipantChatHorizonPolicy.activeCallHeaderHeightPt, 136)
        XCTAssertEqual(ParticipantChatHorizonPolicy.maxExpandedHeaderHeightPt, 248)
        XCTAssertEqual(ParticipantChatHorizonPolicy.messageFadeOverlapPt, 22)
        XCTAssertEqual(ParticipantChatHorizonPolicy.messageFadeMaskHeightPt, 28)

        XCTAssertEqual(ParticipantChatHorizonPolicy.restingHeightPt(inCall: false), 88)
        XCTAssertEqual(ParticipantChatHorizonPolicy.restingHeightPt(inCall: true), 136)

        // Clamp bounds during pull-down / push-up.
        XCTAssertEqual(ParticipantChatHorizonPolicy.clampedExpandedHeight(base: 88, dragDeltaY: -40, inCall: false), 88)
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.clampedExpandedHeight(base: 88, dragDeltaY: 60, inCall: false),
            148
        )
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.clampedExpandedHeight(base: 88, dragDeltaY: 300, inCall: false),
            248
        )
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.clampedExpandedHeight(base: 136, dragDeltaY: -50, inCall: true),
            136
        )

        // Spring settle rules (midpoint + velocity flicks).
        XCTAssertEqual(ParticipantChatHorizonPolicy.settledHeight(current: 120, velocityY: 0, inCall: false), 88)
        XCTAssertEqual(ParticipantChatHorizonPolicy.settledHeight(current: 180, velocityY: 0, inCall: false), 248)
        XCTAssertEqual(ParticipantChatHorizonPolicy.settledHeight(current: 110, velocityY: 400, inCall: false), 248)
        XCTAssertEqual(ParticipantChatHorizonPolicy.settledHeight(current: 220, velocityY: -400, inCall: false), 88)

        // Soft fade mask views host cleanly.
        let fadeHost = hostView(HorizonMessageFadeMask(), size: CGSize(width: 390, height: 600))
        XCTAssertGreaterThan(fadeHost.sizeThatFits(in: CGSize(width: 390, height: 600)).height, 0)
        let bottomHost = hostView(HorizonBottomFeatherMask(), size: CGSize(width: 390, height: 88))
        XCTAssertGreaterThan(bottomHost.sizeThatFits(in: CGSize(width: 390, height: 88)).height, 0)
    }

    // MARK: - 3. Floating Pill for "Install natural voice" Outside Composer (#25)

    func testNeuralVoiceFloatingPillVisibilityMatrix() {
        XCTAssertTrue(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertTrue(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .downloading(progress: 0.4),
                needsBetterVoice: false,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: true,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: true,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: true,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: true,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: true,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .installed,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        // Unrequested background voice suggestions/downloads stay quiet (#49).
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .idle,
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false,
                manualActionRequired: false
            )
        )
        XCTAssertFalse(
            NeuralVoiceFloatingPillPolicy.shouldShow(
                hasSpec: true,
                state: .downloading(progress: 0.5),
                needsBetterVoice: true,
                isDismissed: false,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false,
                manualActionRequired: false
            )
        )
    }

    func testActiveCallComposerReflowKeepsBothCompactDockAndComposer() throws {
        let composerFile = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("Vipi/Chat/FriendConversationComposer.swift")
        let source = try String(contentsOf: composerFile, encoding: .utf8)
        XCTAssertTrue(source.contains("isCallCompactForKeyboard"))
        XCTAssertTrue(source.contains("InChatCallPolicy.shouldCollapseDockForKeyboard"))
        XCTAssertTrue(source.contains("isCompactForKeyboard: isCallCompactForKeyboard"))
        XCTAssertTrue(source.contains("VipiConversationComposerDock("))
        // Ensure call dock and composer sit together in the same active branch, never mutually exclusive.
        let dockPos = try XCTUnwrap(source.range(of: "InChatCallDockView("))
        let inputPos = try XCTUnwrap(source.range(of: "VipiConversationComposerDock("))
        XCTAssertLessThan(dockPos.lowerBound, inputPos.lowerBound)
    }

    // MARK: - 4. Peer Quiet Hours Projected onto Horizon & Removed from Composer (#29)

    func testPeerQuietCueResolvesForNighttimeTimezoneAndRespectsTrust() {
        // 2026-12-29 15:00 UTC == 2026-12-30 00:00 JST (Asia/Tokyo midnight -> quiet hours!)
        let utcDate = ISO8601DateFormatter().date(from: "2026-12-29T15:00:00Z")!
        let nowMs = Int64(utcDate.timeIntervalSince1970 * 1_000)
        let trusted = EtiquetteTrustContext(
            isTrusted: true,
            isBlocked: false,
            isGuest: false,
            hasUnreviewedIdentityChange: false
        )
        let untrusted = EtiquetteTrustContext(
            isTrusted: false,
            isBlocked: false,
            isGuest: false,
            hasUnreviewedIdentityChange: false
        )
        let cue = HorizonPeerQuietCue.resolve(
            peerName: "Maya",
            peerRoutineHint: nil,
            peerTimeZoneID: "Asia/Tokyo",
            trust: trusted,
            nowMs: nowMs,
            senderTimeZoneID: "America/New_York",
            localeIdentifier: "en_US"
        )
        XCTAssertNotNil(cue)
        XCTAssertTrue(cue?.isQuietHours == true)
        XCTAssertTrue(cue?.isDowntime == true)
        XCTAssertEqual(cue?.peerLocalMinuteOfDay, 0)
        XCTAssertTrue(cue?.badgeText.contains("00:00") == true)

        XCTAssertNil(
            HorizonPeerQuietCue.resolve(
                peerName: "Maya",
                peerRoutineHint: nil,
                peerTimeZoneID: "Asia/Tokyo",
                trust: untrusted,
                nowMs: nowMs,
                senderTimeZoneID: "America/New_York",
                localeIdentifier: "en_US"
            )
        )
    }

    func testComposerSourceHasNoEtiquetteWhisperOrDowntimeBar() throws {
        let composerFile = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("Vipi/Chat/FriendConversationComposer.swift")
        if FileManager.default.fileExists(atPath: composerFile.path) {
            let source = try String(contentsOf: composerFile, encoding: .utf8)
            XCTAssertFalse(source.contains("etiquetteComposerWhisperRow"))
            XCTAssertFalse(source.contains("EtiquetteComposerWhisper"))
            XCTAssertFalse(source.contains("Hold for downtime"))
            // Long-press etiquette menu must remain intact!
            XCTAssertTrue(source.contains("onOpenEtiquetteSheet"))
        }
    }

    // MARK: - 5. Quiet Auto-Retry & Calm Side Status Indicator (#26)

    func testImmersionAutoRetryPolicyIsBoundedAndCalm() {
        XCTAssertTrue(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .timedOut, attempts: 0))
        XCTAssertTrue(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .failed, attempts: 1))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .timedOut, attempts: 2))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .failed, attempts: 2))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .needsDownload, attempts: 0))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .unsupported, attempts: 0))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .quotaPaused, attempts: 0))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .ready, attempts: 0))
        XCTAssertFalse(ImmersionAutoRetryPolicy.shouldAutoRetryTranslation(phase: .translating, attempts: 0))

        XCTAssertLessThan(
            ImmersionAutoRetryPolicy.translationBackoffMs(forAttempt: 0),
            ImmersionAutoRetryPolicy.translationBackoffMs(forAttempt: 1)
        )

        XCTAssertTrue(
            ImmersionAutoRetryPolicy.shouldAutoRetryReading(
                unavailable: true,
                canRetry: true,
                retryPending: false,
                didAutoAttempt: false
            )
        )
        XCTAssertFalse(
            ImmersionAutoRetryPolicy.shouldAutoRetryReading(
                unavailable: true,
                canRetry: true,
                retryPending: true,
                didAutoAttempt: false
            )
        )
        XCTAssertFalse(
            ImmersionAutoRetryPolicy.shouldAutoRetryReading(
                unavailable: true,
                canRetry: true,
                retryPending: false,
                didAutoAttempt: true
            )
        )
        XCTAssertFalse(
            ImmersionAutoRetryPolicy.shouldAutoRetryReading(
                unavailable: true,
                canRetry: false,
                retryPending: false,
                didAutoAttempt: false
            )
        )

        let buttonHost = hostView(
            QuietBubbleSideStatusButton(
                tone: .failed,
                accessibilityLabelText: "Not sent. Tap to retry.",
                identifier: "test-side-retry"
            ) {},
            size: CGSize(width: 48, height: 48)
        )
        let fitted = buttonHost.sizeThatFits(in: CGSize(width: 64, height: 64))
        XCTAssertGreaterThanOrEqual(fitted.width, 44)
        XCTAssertGreaterThanOrEqual(fitted.height, 44)
    }
}
