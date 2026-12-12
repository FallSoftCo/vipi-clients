import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class ChatMotionTests: XCTestCase {
    func testMotionTokensAndComponentsRenderInHostingController() {
        let now = Date()
        let account = UUID()
        let targetID = UUID()
        let voice = InlineVoiceComposer()
        let reactions = [
            MessageReactions.Entry(actor: account, device: UUID(), event: UUID(), sequence: 1, emoji: "👍"),
            MessageReactions.Entry(actor: UUID(), device: UUID(), event: UUID(), sequence: 1, emoji: "❤️")
        ]
        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                TimelineDayDivider(date: now)
                TypingIndicatorBubble()
                ScrollToLatestPill(unreadCount: 0, onTap: {})
                ScrollToLatestPill(unreadCount: 3, onTap: {})
                MessageDeliveryMark(state: "queued")
                MessageDeliveryMark(state: "accepted")
                MessageDeliveryMark(state: "delivered")
                MessageDeliveryMark(state: "read")
                MessageBubbleRow(
                    outgoing: true,
                    highlighted: false,
                    isActionTarget: true,
                    topOuterBadge: AnyView(
                        AppliedReactionsBadge(
                            targetID: targetID,
                            account: account,
                            entries: reactions,
                            allowReaction: true,
                            name: { _ in "Friend" },
                            onOpenBar: {}
                        )
                    )
                ) {
                    Text("Salama")
                        .padding(10)
                }
                .vipiMessageInsertionTransition(active: true, outgoing: true)
                ComposerTrailingAction(
                    showsSend: false,
                    canSend: false,
                    voice: voice,
                    micEnabled: true,
                    prepareMic: {},
                    onSend: {}
                )
                ComposerTrailingAction(
                    showsSend: true,
                    canSend: true,
                    voice: voice,
                    micEnabled: true,
                    prepareMic: {},
                    onSend: {}
                )
                .vipiAnimation(VipiMotion.gentle, value: true)
                .vipiAnimation(VipiMotion.exitFast, value: true)
            }
            .padding()
            .vipiAnimation(VipiMotion.snappy, value: true)
        )
        host.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.view.bounds.height, 0)
    }

    func testDayDividerIDsIdentifyTransitionsAcrossTimestamps() {
        let calendar = Calendar(identifier: .gregorian)
        let base = Date(timeIntervalSince1970: 1_765_000_000)
        let sameDay = base.addingTimeInterval(3600)
        let nextDay = calendar.date(byAdding: .day, value: 1, to: base)!
        let ids = TimelineDayGrouping.dividerIDs(
            for: [(1, base), (2, sameDay), (3, nextDay)],
            id: \.0,
            date: \.1,
            calendar: calendar
        )
        XCTAssertEqual(ids, [1, 3])
    }

    func testPhase2MediaVoiceAndImmersionMotionComponentsAndHaptics() {
        VipiHaptics.prepareVoiceRecordStart()
        VipiHaptics.voiceRecordStart()
        VipiHaptics.prepareVoiceLockSnap()
        VipiHaptics.voiceLockSnap()
        VipiHaptics.prepareVoiceDiscard()
        VipiHaptics.voiceDiscard()
        VipiHaptics.immersionRevealHold()
        VipiHaptics.scriptSwitchDoubleTap()

        let voice = InlineVoiceComposer()
        let manifest = AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .voice,
            key: Data(repeating: 1, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 128,
                ciphertextBytes: 156,
                ciphertextSHA256: String(repeating: "a", count: 64)
            ),
            thumbnail: nil,
            filename: "voice.m4a",
            contentType: "audio/mp4",
            width: nil,
            height: nil,
            durationMillis: 4500
        )

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64))
        let cgImage = renderer.image { ctx in
            UIColor.systemTeal.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
        }.cgImage!

        let visionModel = PhotoVisionOverlayModel(
            attachmentID: "motion-test-photo",
            immersion: ConversationImmersion(),
            speech: SpeechPlayback(),
            knownLanguage: "en",
            targetLanguage: "es"
        )

        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                VoiceRecordingHalo(active: true)
                VoiceLevelVisualizer(isRecording: true) { 0.42 }
                InlineVoiceStatus(voice: voice)
                InlineVoiceNote(manifest: manifest, available: true) {
                    URL(fileURLWithPath: "/dev/null")
                }
                ConversationPhotoButton(available: true) { cgImage }
                PhotoVisionLabelsToggleButton(
                    labelsVisible: .constant(true),
                    isAnalyzing: false,
                    tagCount: 3
                )
                PhotoVisionOverlay(
                    image: cgImage,
                    viewport: PhotoViewportState(containerSize: CGSize(width: 390, height: 400)),
                    model: visionModel,
                    labelsVisible: true
                )
                FullScreenPhotoViewer(load: { cgImage })
            }
            .padding()
        )
        host.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.view.bounds.height, 0)
    }

    func testChatReadingStatePressTrackingAndRevealEligibility() {
        let suite = "motion-press-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let reading = ChatReadingState(defaults: defaults)
        let identity = ImmersionRequestIdentity(
            messageID: "msg-1",
            text: "Hello",
            source: "en",
            target: "es",
            inputLanguage: "en",
            generation: UUID()
        )
        reading.register(
            .init(
                identity: identity,
                frame: CGRect(x: 20, y: 100, width: 240, height: 60),
                activate: { _ in true },
                hasAlternateScript: true,
                visibleTranslation: true
            )
        )
        reading.setQuoteFrame(
            CGRect(x: 24, y: 104, width: 200, height: 24),
            for: "msg-1",
            onTap: {}
        )

        XCTAssertNil(reading.pressableMessageID(at: CGPoint(x: 40, y: 112)))
        XCTAssertEqual(reading.pressableMessageID(at: CGPoint(x: 40, y: 145)), "msg-1")
        XCTAssertTrue(reading.canRevealOnHold(at: CGPoint(x: 40, y: 145)))
        XCTAssertTrue(reading.rowSupportsScriptSwitch(at: CGPoint(x: 40, y: 145)))

        reading.setPressedMessage("msg-1")
        XCTAssertEqual(reading.pressedMessageID, "msg-1")
        reading.hold(at: CGPoint(x: 40, y: 145))
        XCTAssertNil(reading.pressedMessageID)
        XCTAssertFalse(reading.canRevealOnHold(at: CGPoint(x: 40, y: 145)))
        reading.releaseHold()
        XCTAssertNil(reading.pressedMessageID)

        reading.setPressedMessage("msg-1")
        reading.cancelInteractions()
        XCTAssertNil(reading.pressedMessageID)
    }

    func testPhase3NavigationInboxOnboardingAndChromeMotion() {
        VipiHaptics.prepareSelection()
        VipiHaptics.selectionChanged()
        VipiHaptics.prepareValidationError()
        VipiHaptics.validationFailed()
        XCTAssertEqual(VipiHaptics.selection, SensoryFeedback.selection)
        XCTAssertEqual(VipiHaptics.validationError, SensoryFeedback.error)

        let suite = "phase3-motion-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let appState = AppState(defaults: defaults)
        let authentication = AuthenticationManager()
        let account = UUID()
        let friend = ChatProfile(id: UUID(), username: "amina_sw", display_name: "Amina")

        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                ForegroundMessageBanner(title: "Amina", message: "Habari yako?", onTap: {})
                    .vipiBannerAnimation(isPresented: true, value: true)
                InboxUnreadBadge(count: 4, accessibilityLabelText: "4 unread messages")
                    .vipiBadgePopTransition()
                    .vipiBadgePopAnimation(visible: true, value: 4)
                ConversationStreakLabel(count: 7, scope: .direct)
                PrimaryButton(title: "Continue") {}
                Button("Create group") {}
                    .buttonStyle(VipiProminentButtonStyle())
                ImmersionModeChoices(mode: .incremental, onSelect: { _ in })
                Text("Page step")
                    .vipiStepSlideTransition(direction: .forward)
                Text("Validation error")
                    .vipiValidationErrorTransition()
                    .vipiValidationErrorAnimation(hasError: true, value: true)
                    .vipiValidationErrorFeedback(trigger: "error") { $0 != nil }
                List {
                    GroupPeoplePicker(
                        people: [friend],
                        account: account,
                        selected: .constant([friend.id]),
                        notice: .constant(nil)
                    )
                }
                .frame(height: 120)
            }
            .vipiInboxReorderAnimation(ids: [friend.id])
            .vipiRootCrossfade(value: RootScreenKind.authenticated)
            .padding()
        )
        host.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.view.bounds.height, 0)

        let onboardingHost = UIHostingController(
            rootView: OnboardingView()
                .environment(appState)
                .environment(authentication)
        )
        onboardingHost.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        onboardingHost.view.layoutIfNeeded()
        XCTAssertGreaterThan(onboardingHost.view.bounds.height, 0)

        let accountHost = UIHostingController(
            rootView: OnboardingAccountSheet()
                .environment(authentication)
        )
        accountHost.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        accountHost.view.layoutIfNeeded()
        XCTAssertGreaterThan(accountHost.view.bounds.height, 0)
    }
}
