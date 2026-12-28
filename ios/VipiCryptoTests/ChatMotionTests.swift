import AVFAudio
import AVFoundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class ChatMotionTests: XCTestCase {
    private func assertSwiftUIIntrinsicLayout<V: View>(
        _ view: V,
        proposalWidth: CGFloat = 390,
        proposalHeight: CGFloat = .greatestFiniteMagnitude,
        minWidth: CGFloat = 20,
        minHeight: CGFloat = 20,
        file: StaticString = #filePath,
        line: UInt = #line
    ) {
        let host = UIHostingController(rootView: view)
        let fitted = host.sizeThatFits(in: CGSize(width: proposalWidth, height: proposalHeight))
        XCTAssertTrue(
            fitted.width.isFinite && fitted.height.isFinite, "Non-finite SwiftUI layout size", file: file, line: line)
        XCTAssertGreaterThanOrEqual(
            fitted.width, minWidth, "Expected rendered width >= \(minWidth), got \(fitted.width)", file: file,
            line: line)
        XCTAssertGreaterThanOrEqual(
            fitted.height, minHeight, "Expected rendered height >= \(minHeight), got \(fitted.height)", file: file,
            line: line)
    }

    func testMotionTokensAndComponentsRenderInHostingController() {
        let now = Date()
        let account = UUID()
        let targetID = UUID()
        let voice = InlineVoiceComposer()
        let reactions = [
            MessageReactions.Entry(actor: account, device: UUID(), event: UUID(), sequence: 1, emoji: "👍"),
            MessageReactions.Entry(actor: UUID(), device: UUID(), event: UUID(), sequence: 1, emoji: "❤️")
        ]
        let view = VStack(spacing: 12) {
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
        assertSwiftUIIntrinsicLayout(view, minWidth: 100, minHeight: 180)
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
        XCTAssertEqual(VipiHaptics.reactionPick, SensoryFeedback.selection)
        XCTAssertEqual(VipiHaptics.voiceDiscardFeedback, SensoryFeedback.warning)
        XCTAssertEqual(VipiHaptics.sendCommit, SensoryFeedback.impact(weight: .light, intensity: 0.7))
        XCTAssertEqual(VipiHaptics.scrollToLatestTap, SensoryFeedback.impact(weight: .light, intensity: 0.6))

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

        let view = VStack(spacing: 12) {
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
        assertSwiftUIIntrinsicLayout(view, proposalHeight: 844, minWidth: 100, minHeight: 150)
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
        XCTAssertEqual(VipiHaptics.selection, SensoryFeedback.selection)
        XCTAssertEqual(VipiHaptics.validationError, SensoryFeedback.error)

        let suite = "phase3-motion-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let appState = AppState(defaults: defaults)
        let authentication = AuthenticationManager()
        let account = UUID()
        let friend = ChatProfile(id: UUID(), username: "amina_sw", display_name: "Amina")

        let chromeView = VStack(spacing: 12) {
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
        assertSwiftUIIntrinsicLayout(chromeView, minWidth: 200, minHeight: 300)

        assertSwiftUIIntrinsicLayout(
            OnboardingView()
                .environment(appState)
                .environment(authentication),
            proposalHeight: 844,
            minWidth: 200,
            minHeight: 200
        )

        assertSwiftUIIntrinsicLayout(
            OnboardingAccountSheet()
                .environment(authentication),
            proposalHeight: 844,
            minWidth: 200,
            minHeight: 150
        )
    }

    func testChatReadingStateCornerArmingTrackingAndHintRetirement() throws {
        let reading = ChatReadingState()
        let incomingID = UUID()
        let outgoingID = UUID()
        reading.registerBubbleAction(
            .init(
                id: incomingID,
                frame: CGRect(x: 20, y: 100, width: 220, height: 80),
                outgoing: false,
                allowReaction: true,
                hasRestingCue: true,
                trigger: {}))
        reading.registerBubbleAction(
            .init(
                id: outgoingID,
                frame: CGRect(x: 150, y: 200, width: 220, height: 80),
                outgoing: true,
                allowReaction: true,
                hasRestingCue: true,
                trigger: {}))

        // LTR: incoming top-right, outgoing top-left.
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 112), rtl: false), incomingID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 32, y: 112), rtl: false))
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 162, y: 212), rtl: false), outgoingID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 358, y: 212), rtl: false))

        // RTL: incoming top-left, outgoing top-right.
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 32, y: 112), rtl: true), incomingID)
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 358, y: 212), rtl: true), outgoingID)

        // Expanded outer chip hit zone (>= 48x48pt) covers the 26pt chip 4pt outside each bubble edge.
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 257, y: 111), rtl: false), incomingID)
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 133, y: 211), rtl: false), outgoingID)
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 3, y: 111), rtl: true), incomingID)
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 387, y: 211), rtl: true), outgoingID)

        // Direct-tap reaction cue frames track and clean up cleanly.
        let cueFrame = CGRect(x: 235, y: 89, width: 44, height: 44)
        reading.setReactionCueFrame(cueFrame, for: incomingID)
        XCTAssertTrue(reading.pointInReactionCue(CGPoint(x: 257, y: 111)))
        reading.removeReactionCueFrame(for: incomingID)
        XCTAssertFalse(reading.pointInReactionCue(CGPoint(x: 257, y: 111)))

        // Upper bubble's body is never stolen by the lower bubble's upward corner slop.
        let stackedLowerID = UUID()
        reading.registerBubbleAction(
            .init(
                id: stackedLowerID,
                frame: CGRect(x: 20, y: 188, width: 220, height: 60),
                outgoing: false,
                allowReaction: true,
                hasRestingCue: true,
                trigger: {}))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 130, y: 179), rtl: false))
        reading.removeBubbleAction(stackedLowerID)

        // Without a resting cue, outer gutter and top slop stay un-armed.
        let plainID = UUID()
        reading.registerBubbleAction(
            .init(
                id: plainID,
                frame: CGRect(x: 20, y: 300, width: 220, height: 80),
                outgoing: false,
                allowReaction: true,
                hasRestingCue: false,
                trigger: {}))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 257, y: 311), rtl: false))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 294), rtl: false))
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 312), rtl: false), plainID)
        reading.updateBubbleActionState(
            plainID,
            allowReaction: true,
            hasRestingCue: true,
            hasAppliedReactions: false
        )
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 257, y: 311), rtl: false), plainID)
        reading.setCornerArmingMessage(plainID)
        XCTAssertEqual(reading.cornerArmingMessageID, plainID)
        reading.updateBubbleActionState(
            plainID,
            allowReaction: true,
            hasRestingCue: false,
            hasAppliedReactions: true
        )
        XCTAssertNil(reading.cornerArmingMessageID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 257, y: 311), rtl: false))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 312), rtl: false))
        reading.removeBubbleAction(plainID)

        // Bubbles with applied reactions never arm corner reactions.
        let reactedID = UUID()
        reading.registerBubbleAction(
            .init(
                id: reactedID,
                frame: CGRect(x: 20, y: 400, width: 220, height: 80),
                outgoing: false,
                allowReaction: true,
                hasRestingCue: false,
                hasAppliedReactions: true,
                trigger: {}))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 412), rtl: false))
        reading.removeBubbleAction(reactedID)

        // Outgoing voice note play button (semantic top-leading) is never hijacked in LTR or RTL.
        let voiceOutID = UUID()
        reading.registerBubbleAction(
            .init(
                id: voiceOutID,
                frame: CGRect(x: 150, y: 500, width: 220, height: 64),
                outgoing: true,
                allowReaction: true,
                hasRestingCue: false,
                isVoiceNote: true,
                trigger: {}))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 162, y: 516), rtl: false))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 358, y: 516), rtl: true))
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 162, y: 516), rtl: true))
        reading.removeBubbleAction(voiceOutID)

        // Incoming voice note keeps outer reaction corner active in both LTR and RTL while protecting play button.
        let voiceInID = UUID()
        reading.registerBubbleAction(
            .init(
                id: voiceInID,
                frame: CGRect(x: 20, y: 500, width: 220, height: 64),
                outgoing: false,
                allowReaction: true,
                hasRestingCue: false,
                isVoiceNote: true,
                trigger: {}))
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 516), rtl: false), voiceInID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 32, y: 516), rtl: false))
        XCTAssertEqual(reading.cornerArmingCandidateID(at: CGPoint(x: 32, y: 516), rtl: true), voiceInID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 516), rtl: true))
        reading.removeBubbleAction(voiceInID)

        reading.setCornerArmingMessage(incomingID)
        XCTAssertEqual(reading.cornerArmingMessageID, incomingID)
        reading.setBubbleActionAllowed(incomingID, allowed: false)
        XCTAssertNil(reading.cornerArmingMessageID)
        XCTAssertNil(reading.cornerArmingCandidateID(at: CGPoint(x: 228, y: 112), rtl: false))

        reading.setBubbleActionAllowed(incomingID, allowed: true)
        reading.setCornerArmingMessage(incomingID)
        reading.hold(at: CGPoint(x: 228, y: 112))
        XCTAssertNil(reading.cornerArmingMessageID)

        reading.setCornerArmingMessage(outgoingID)
        reading.cancelInteractions()
        XCTAssertNil(reading.cornerArmingMessageID)

        let account = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("corner-hint-\(UUID())")
        defer {
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        var vault = try MessageVault(account: account, directory: folder)
        XCTAssertEqual(ReactionCornerHintStore.openCount(vault), 0)
        XCTAssertFalse(ReactionCornerHintStore.isRetired(vault))
        XCTAssertEqual(ReactionCornerHintStore.recordOpen(vault), 1)
        XCTAssertEqual(ReactionCornerHintStore.recordOpen(vault), 2)
        XCTAssertFalse(ReactionCornerHintStore.isRetired(vault))
        XCTAssertEqual(ReactionCornerHintStore.recordOpen(vault), 3)
        XCTAssertTrue(ReactionCornerHintStore.isRetired(vault))
        try vault.close()
        vault = try MessageVault(account: account, directory: folder)
        XCTAssertTrue(ReactionCornerHintStore.isRetired(vault))
        try vault.close()
    }

    func testTopOuterReactionOverlayCueFrameCoversTop11Points() throws {
        let reading = ChatReadingState()
        let messageID = UUID()
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = CGRect(x: 0, y: 0, width: 390, height: 400)
        var measuredBubble: CGRect = .zero
        var measuredCue: CGRect = .zero
        let host = UIHostingController(
            rootView: VStack {
                MessageBubbleRow(
                    outgoing: false,
                    showRestingCornerHint: true,
                    onBubbleFrame: { measuredBubble = $0 },
                    onTapReactionCorner: {},
                    onReactionCueFrame: { frame in
                        measuredCue = frame
                        reading.setReactionCueFrame(frame, for: messageID)
                    }
                ) {
                    Text("Hola").padding(12)
                }
                .padding(.horizontal, 18)
                .padding(.top, 40)
                Spacer()
            }
        )
        window.rootViewController = host
        window.makeKeyAndVisible()
        defer {
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.08))
        XCTAssertEqual(measuredCue.minY, measuredBubble.minY - 11, accuracy: 0.5)
        XCTAssertEqual(measuredCue.maxY, measuredBubble.minY + 33, accuracy: 0.5)
        XCTAssertTrue(reading.pointInReactionCue(CGPoint(x: measuredCue.midX, y: measuredCue.minY + 2)))
        XCTAssertTrue(reading.pointInReactionCue(CGPoint(x: measuredCue.midX, y: measuredCue.minY + 10)))
        XCTAssertFalse(reading.pointInReactionCue(CGPoint(x: measuredCue.midX, y: measuredBubble.minY - 13)))
    }

    func testMultiTouchTrackerStaysActiveUntilFinalTouchLifts() {
        let tracker = MultiTouchTracker()
        var beganCount = 0
        tracker.onMultiTouchBegan = { beganCount += 1 }
        let tokenA = NSObject()
        let tokenB = NSObject()
        let idA = ObjectIdentifier(tokenA)
        let idB = ObjectIdentifier(tokenB)

        tracker.recordTouchesBegan([idA])
        XCTAssertFalse(tracker.isMultiTouchActive)
        XCTAssertEqual(beganCount, 0)

        tracker.recordTouchesBegan([idB])
        XCTAssertTrue(tracker.isMultiTouchActive)
        XCTAssertEqual(beganCount, 1)
        XCTAssertEqual(tracker.lastMultiTouchAt, 0)

        // Lifting the first finger mid-pinch must NOT clear suppression or stamp lastMultiTouchAt.
        tracker.recordTouchesEnded([idA], now: 100.0)
        XCTAssertTrue(tracker.isMultiTouchActive)
        XCTAssertEqual(tracker.lastMultiTouchAt, 0)

        // Lifting the final finger ends multi-touch and records the timestamp.
        tracker.recordTouchesEnded([idB], now: 101.5)
        XCTAssertFalse(tracker.isMultiTouchActive)
        XCTAssertEqual(tracker.lastMultiTouchAt, 101.5)
    }

    func testGrammarLanguageDetectorResolveCacheIsBoundedAndMemoizes() {
        GrammarLanguageDetector.clearResolveCacheForTesting()
        let first = GrammarLanguageDetector.resolveTarget(
            rawText: "Hola amigo, cómo estás?",
            targetLanguage: "es",
            knownLanguage: "en"
        )
        XCTAssertEqual(first?.language, .es)
        XCTAssertEqual(GrammarLanguageDetector.resolveCacheCountForTesting, 1)

        let second = GrammarLanguageDetector.resolveTarget(
            rawText: "Hola amigo, cómo estás?",
            targetLanguage: "es",
            knownLanguage: "en"
        )
        XCTAssertEqual(second?.language, .es)
        XCTAssertEqual(GrammarLanguageDetector.resolveCacheCountForTesting, 1)

        for idx in 0..<(GrammarLanguageDetector.maxResolveCacheEntries + 40) {
            _ = GrammarLanguageDetector.resolveTarget(
                rawText: "Mensaje número \(idx)",
                targetLanguage: "es",
                knownLanguage: "en"
            )
        }
        XCTAssertEqual(
            GrammarLanguageDetector.resolveCacheCountForTesting,
            GrammarLanguageDetector.maxResolveCacheEntries
        )
        GrammarLanguageDetector.clearResolveCacheForTesting()
    }

    func testPhase5PeerLearningAndReactionCornerViewsRenderInHostingController() throws {
        let peerID = UUID()
        let peerContext = try PeerLearningContext(revision: 100, practice: "en", known: "es", mode: .deep)
        let summary = GroupLanguageSummary(
            peerContexts: [peerID: peerContext],
            selfContext: try PeerLearningContext(revision: 100, practice: "es", known: "en", mode: .deep),
            pills: [
                GroupLanguagePillItem(code: "en", name: "English", count: 1),
                GroupLanguagePillItem(code: "es", name: "Spanish", count: 1)
            ])
        let view = VStack(spacing: 12) {
            ConversationStreakLabel(
                count: 14, scope: .direct, headerName: "Alex",
                headerSubtitle: "EN ⇄ ES · Learning English",
                compactHeaderSubtitle: "EN ⇄ ES",
                onIdentityTap: {})
            ConversationStreakLabel(
                count: 0, scope: .group, headerName: "Book club",
                headerSubtitle: "3 people · 2 languages",
                compactHeaderSubtitle: "2 languages",
                onIdentityTap: {})
            MessageBubbleRow(
                outgoing: false,
                isCornerArming: false,
                showRestingCornerHint: true
            ) {
                Text("Hola").padding(10)
            }
            MessageBubbleRow(
                outgoing: true,
                isCornerArming: true,
                showRestingCornerHint: false
            ) {
                Text("Hello").padding(10)
            }
            GroupLanguagesPillStrip(summary: summary)
            PrivacyPromiseView(vault: nil)
            LanguageBridgeSheet(
                peerName: "Alex",
                myKnown: "en",
                myPractice: "fr",
                myMode: .fullMessages,
                peerContext: peerContext,
                globalSharingEnabled: true,
                chatSharingEnabled: .constant(true),
                onMatchLanguage: { _ in })
        }
        .padding()
        assertSwiftUIIntrinsicLayout(view, proposalHeight: 844, minWidth: 200, minHeight: 200)
    }

    func testLiveComposerLensHostingControllerRender() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = scene.coordinateSpace.bounds

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, pair in
                pair.target == "es" && text == "Hello friend" ? "Hola amigo" : text
            }
        )
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { immersion.close() }

        let controller = LiveComposerLensController()
        let speech = SpeechPlayback()
        defer { speech.close() }

        var draft = "Hello friend"
        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                LiveComposerLensInput(
                    text: Binding(get: { draft }, set: { draft = $0 }),
                    placeholder: "Message",
                    focus: .constant(false),
                    maximumBytes: ConversationHistory.maximumDraftBytes,
                    rejected: {},
                    controller: controller,
                    immersion: immersion,
                    speech: speech,
                    speechScopeID: "smoke"
                )
            }
            .padding()
        )
        window.rootViewController = host
        window.makeKeyAndVisible()
        defer {
            window.rootViewController = nil
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }

        host.view.layoutIfNeeded()
        let initialSize = host.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertGreaterThanOrEqual(initialSize.height, 36)

        let renderDeadline = ContinuousClock.now.advanced(by: .seconds(3))
        while !controller.lensVisible && ContinuousClock.now < renderDeadline {
            try await Task.sleep(for: .milliseconds(25))
        }
        host.view.layoutIfNeeded()
        XCTAssertTrue(
            controller.lensVisible,
            "pairReady=\(controller.pairReady) phase=\(controller.phase) eligible=\(controller.isEligible) preview=\(String(describing: controller.preview?.displayText))"
        )
        XCTAssertTrue(controller.isEligible)
        XCTAssertEqual(controller.preview?.displayText, "Hola amigo")
        let expandedSize = host.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertGreaterThanOrEqual(expandedSize.width, 200)
        XCTAssertGreaterThanOrEqual(expandedSize.height, 80)
        XCTAssertLessThan(expandedSize.height, 400)

        controller.handleTextChange("")
        XCTAssertFalse(controller.lensVisible)
        XCTAssertNil(controller.preview)
    }

    func testLiveComposerLensBidirectionalShallowReadOnlyRevealAndSendSeed() async throws {
        let account = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("lens-test-\(UUID())")
        defer {
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let vault = try MessageVault(account: account, directory: folder)
        defer { try? vault.close() }

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { text in
                if text.contains("Buenos") { return "es" }
                return "en"
            },
            nativeTranslation: { text, pair in
                switch (pair.source, pair.target, text) {
                case ("en", "es", "Hello friend"): return "Hola amigo"
                case ("en", "es", "Hello friend!"): return "¡Hola amigo!"
                case ("es", "en", "Buenos días"): return "Good morning"
                case ("en", "es", "I need water"): return "Necesito agua"
                case ("en", "es", "water"): return "agua"
                case ("en", "es", "need"): return "necesito"
                default: return text
                }
            }
        )
        immersion.attachCache(vault)
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { immersion.close() }

        let controller = LiveComposerLensController()
        let speech = SpeechPlayback()
        defer { speech.close() }
        controller.bind(immersion: immersion, speech: speech, speechScopeID: "test")
        await controller.refreshPairReadiness()
        XCTAssertTrue(controller.pairReady)

        // Single character stays in .editing
        controller.handleTextChange("H")
        try await Task.sleep(for: .milliseconds(700))
        XCTAssertFalse(controller.lensVisible)
        XCTAssertEqual(controller.phase, .editing)

        // Deep mode forward (en -> es) after 600ms debounce
        controller.handleTextChange("Hello friend")
        controller.handleSelectionChange(NSRange(location: 12, length: 0), in: "Hello friend")
        XCTAssertFalse(controller.lensVisible)
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertTrue(controller.lensVisible)
        XCTAssertEqual(controller.preview?.displayText, "Hola amigo")
        XCTAssertEqual(controller.preview?.spokenLanguage, "es")
        XCTAssertEqual(controller.preview?.isReverseMeaningCheck, false)

        // Moving cursor mid-sentence exits lens immediately
        controller.handleSelectionChange(NSRange(location: 4, length: 0), in: "Hello friend")
        XCTAssertFalse(controller.lensVisible)
        XCTAssertEqual(controller.phase, .editing)

        // Active selection keeps lens off
        controller.handleSelectionChange(NSRange(location: 0, length: 5), in: "Hello friend")
        try await Task.sleep(for: .milliseconds(700))
        XCTAssertFalse(controller.lensVisible)

        // Returning cursor to end re-enters lens after debounce
        controller.handleSelectionChange(NSRange(location: 12, length: 0), in: "Hello friend")
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertTrue(controller.lensVisible)

        // Tapping preview reveals authentic editor and sticks until next edit
        controller.revealOriginal(for: "Hello friend")
        XCTAssertFalse(controller.lensVisible)
        XCTAssertEqual(controller.revealedDraftText, "Hello friend")
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertFalse(controller.lensVisible)

        // Next edit clears sticky reveal
        controller.handleTextChange("Hello friend!")
        controller.handleSelectionChange(NSRange(location: 13, length: 0), in: "Hello friend!")
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertTrue(controller.lensVisible)
        XCTAssertEqual(controller.preview?.displayText, "¡Hola amigo!")

        // Deep mode reverse meaning check (es -> en) keeps target spoken
        controller.handleTextChange("Buenos días")
        controller.handleSelectionChange(NSRange(location: 11, length: 0), in: "Buenos días")
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertTrue(controller.lensVisible)
        XCTAssertEqual(controller.preview?.displayText, "Good morning")
        XCTAssertEqual(controller.preview?.isReverseMeaningCheck, true)
        XCTAssertEqual(controller.preview?.spokenLanguage, "es")
        XCTAssertEqual(controller.preview?.spokenSpans.map(\.text), ["Buenos días"])

        // Shallow mode read-only preview never mutates IntroducedWords in MessageVault
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        controller.bind(immersion: immersion, speech: speech, speechScopeID: "test")
        await controller.refreshPairReadiness()
        controller.handleTextChange("I need water")
        controller.handleSelectionChange(NSRange(location: 12, length: 0), in: "I need water")
        try await Task.sleep(for: .milliseconds(750))
        XCTAssertTrue(controller.lensVisible)
        XCTAssertEqual(try vault.transaction { try vault.ids("introduced-word").count }, 0)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 0)

        // Seamless send handoff seeds ConversationImmersion cache and commits plan only on send
        let prepared = try XCTUnwrap(controller.consumePreparedPreview(for: "I need water"))
        immersion.seedOutgoingTranslation(prepared, messageID: "sent-shallow-1")
        await immersion.flushPendingCacheWrites()
        let seeded = try XCTUnwrap(
            immersion.translation(for: immersion.identity(messageID: "sent-shallow-1", text: "I need water"))
        )
        XCTAssertEqual(seeded.practiceText, prepared.displayText)
        XCTAssertEqual(try vault.transaction { try vault.ids("introduced-word").count }, 1)
    }

    func testMessageEditorHidesVisualTextWhilePreservingFocusAndDraft() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = scene.coordinateSpace.bounds

        var text = "Hello world"
        var focused = true
        var hideVisual = false
        var selections: [NSRange] = []

        func makeRoot() -> some View {
            MessageEditor(
                text: Binding(get: { text }, set: { text = $0 }),
                placeholder: "Message",
                focus: Binding(get: { focused }, set: { focused = $0 }),
                maximumBytes: ConversationHistory.maximumDraftBytes,
                rejected: {},
                onSelectionChange: { selections.append($0) },
                hideVisualText: hideVisual
            )
            .frame(width: 280, height: 44)
        }

        let host = UIHostingController(rootView: makeRoot())
        window.rootViewController = host
        window.makeKeyAndVisible()
        defer {
            window.rootViewController = nil
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }

        func findDraftTextView(in view: UIView) -> DraftTextView? {
            if let tv = view as? DraftTextView { return tv }
            return view.subviews.lazy.compactMap(findDraftTextView(in:)).first
        }

        host.view.layoutIfNeeded()
        let focusDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while findDraftTextView(in: host.view)?.isFirstResponder != true && ContinuousClock.now < focusDeadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        let editor = try XCTUnwrap(findDraftTextView(in: host.view))
        XCTAssertEqual(editor.text, "Hello world")
        XCTAssertTrue(editor.isFirstResponder)

        hideVisual = true
        host.rootView = makeRoot()
        host.view.layoutIfNeeded()
        try await Task.sleep(for: .milliseconds(40))
        XCTAssertEqual(editor.textColor, .clear)
        XCTAssertEqual(editor.tintColor, .clear)
        XCTAssertEqual(editor.text, "Hello world")
        XCTAssertTrue(editor.isFirstResponder)

        hideVisual = false
        host.rootView = makeRoot()
        host.view.layoutIfNeeded()
        try await Task.sleep(for: .milliseconds(40))
        XCTAssertNotEqual(editor.textColor, .clear)
        XCTAssertNotEqual(editor.tintColor, .clear)
        XCTAssertFalse(selections.isEmpty)
    }

    func testSpeechPlaybackRepeatTapSlowdownAndWordHighlightingAt078() async throws {
        let testClock = MutableTestClock(100.0)
        let player = SpeechPlayback(clock: { testClock.now })
        defer { player.close() }
        player.prepare(source: "en", target: "en", warmups: ["en": "Hello."])
        let readyDeadline = ContinuousClock.now.advanced(by: .seconds(30))
        while player.state != .ready && ContinuousClock.now < readyDeadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertEqual(player.state, .ready)

        // First tap on msg-1 -> 1.0x
        player.toggle(message: "msg-1", spans: [("Water.", "en")])
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        let firstDeadline = ContinuousClock.now.advanced(by: .seconds(15))
        while player.activeMessage != nil && ContinuousClock.now < firstDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(player.lastCompletion?.message, "msg-1")
        XCTAssertEqual(player.lastCompletion?.succeeded, true)

        // Repeat tap within 5s -> 0.78x pitch-preserved via AVAudioUnitTimePitch + word highlights
        testClock.now = 102.0
        player.toggle(message: "msg-1", spans: [("Water bread coffee.", "en")])
        XCTAssertEqual(player.activeRate, 0.78, accuracy: 0.001)
        var observedPitchRate: Float?
        var observedPitchCents: Float?
        var highlightedWords = Set<String>()
        let slowDeadline = ContinuousClock.now.advanced(by: .seconds(25))
        while player.activeMessage != nil && ContinuousClock.now < slowDeadline {
            if player.state == .playing {
                observedPitchRate = observedPitchRate ?? player.activeTimePitchRate
                observedPitchCents = observedPitchCents ?? player.activeTimePitchCents
            }
            if let word = player.activeWord {
                highlightedWords.insert(word.text.lowercased())
            }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertEqual(try XCTUnwrap(observedPitchRate), 0.78, accuracy: 0.001)
        XCTAssertEqual(try XCTUnwrap(observedPitchCents), 0.0, accuracy: 0.001)
        XCTAssertTrue(highlightedWords.contains("water"), "Expected water in \(highlightedWords)")
        XCTAssertTrue(highlightedWords.contains("bread"), "Expected bread in \(highlightedWords)")
        XCTAssertTrue(highlightedWords.contains("coffee"), "Expected coffee in \(highlightedWords)")
        XCTAssertNil(player.activeWord)

        // Third tap within 5s -> toggles back to 1.0x
        testClock.now = 104.0
        player.toggle(message: "msg-1", spans: [("Water.", "en")])
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        player.stop()

        // Different message resets cleanly to 1.0x even immediately after a slow tap
        testClock.now = 104.5
        player.toggle(message: "msg-1", spans: [("Water.", "en")])
        XCTAssertEqual(player.activeRate, 0.78, accuracy: 0.001)
        player.toggle(message: "msg-2", spans: [("Water.", "en")])
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        player.stop()

        let scaled = SpeechPlayback.utteranceRate(for: SpeechCadencePolicy.slowRate)
        XCTAssertLessThan(scaled, AVSpeechUtteranceDefaultSpeechRate)
        XCTAssertGreaterThanOrEqual(scaled, AVSpeechUtteranceMinimumSpeechRate)
    }

    func testVoiceNotePlayerSpeedCyclingAndIdleVisibility() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("voice-speed-\(UUID())")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let clipURL = folder.appendingPathComponent("note.caf")
        defer { try? FileManager.default.removeItem(at: folder) }

        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: 8_000, channels: 1))
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 16_000))
        buffer.frameLength = buffer.frameCapacity
        let samples = try XCTUnwrap(buffer.floatChannelData)[0]
        for index in 0..<Int(buffer.frameLength) {
            samples[index] = Float(0.05 * sin(2 * .pi * 220 * Double(index) / 8_000))
        }
        let audioFile = try AVAudioFile(forWriting: clipURL, settings: format.settings)
        try audioFile.write(from: buffer)

        let note = VoiceNotePlayer()
        defer { note.clear() }
        XCTAssertEqual(note.playbackRate, 1.0, accuracy: 0.001)
        XCTAssertFalse(note.showsSpeedControl)
        XCTAssertEqual(VoiceNotePlayer.speedLabel(for: note.playbackRate), "1×")

        note.toggle { clipURL }
        let playDeadline = ContinuousClock.now.advanced(by: .seconds(5))
        while note.state != .playing && ContinuousClock.now < playDeadline {
            try await Task.sleep(for: .milliseconds(15))
        }
        XCTAssertEqual(note.state, .playing)
        XCTAssertTrue(note.showsSpeedControl)

        note.cycleSpeed()
        XCTAssertEqual(note.playbackRate, 0.75, accuracy: 0.001)
        XCTAssertEqual(VoiceNotePlayer.speedLabel(for: note.playbackRate), "0.75×")
        XCTAssertTrue(note.showsSpeedControl)

        note.cycleSpeed()
        XCTAssertEqual(note.playbackRate, 1.5, accuracy: 0.001)
        XCTAssertEqual(VoiceNotePlayer.speedLabel(for: note.playbackRate), "1.5×")

        // Pausing mid-playback preserves speed control visibility and active rate
        note.toggle { clipURL }
        XCTAssertEqual(note.state, .paused)
        XCTAssertTrue(note.showsSpeedControl)
        XCTAssertEqual(note.playbackRate, 1.5, accuracy: 0.001)

        note.cycleSpeed()
        XCTAssertEqual(note.playbackRate, 1.0, accuracy: 0.001)
        XCTAssertEqual(VoiceNotePlayer.speedLabel(for: note.playbackRate), "1×")

        note.clear()
        XCTAssertEqual(note.state, .idle)
        XCTAssertFalse(note.showsSpeedControl)
        XCTAssertEqual(note.playbackRate, 1.0, accuracy: 0.001)
    }

    func testTimelineDayDividerTargetLocaleAndImmersedLinkCardRender() async throws {
        let now = Date()
        let yesterday = Calendar(identifier: .gregorian).date(byAdding: .day, value: -1, to: now)!
        let fallback = Locale(identifier: "en_US")
        let calendar = Calendar(identifier: .gregorian)

        XCTAssertEqual(
            TimelineDayDivider.formattedDay(
                date: now, targetLanguage: "es", showingMeaning: false, fallbackLocale: fallback, calendar: calendar
            ).lowercased(),
            "hoy"
        )
        XCTAssertEqual(
            TimelineDayDivider.formattedDay(
                date: yesterday, targetLanguage: "es", showingMeaning: false, fallbackLocale: fallback,
                calendar: calendar
            ).lowercased(),
            "ayer"
        )
        XCTAssertEqual(
            TimelineDayDivider.formattedDay(
                date: now, targetLanguage: "ja", showingMeaning: false, fallbackLocale: fallback, calendar: calendar),
            "今日"
        )
        XCTAssertEqual(
            TimelineDayDivider.formattedDay(
                date: now, targetLanguage: "es", showingMeaning: true, fallbackLocale: fallback, calendar: calendar),
            "Today"
        )

        let account = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("link-card-\(UUID())")
        let vault = try MessageVault(account: account, directory: folder)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        var translationCalls = 0
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, pair in
                translationCalls += 1
                XCTAssertEqual(pair.target, "es")
                return text == "Morning Coffee Recipe" ? "Receta de café de la mañana" : text
            }
        )
        immersion.attachCache(vault)
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)

        let first = await immersion.prepareLinkTitle(messageID: "link-1", title: "Morning Coffee Recipe")
        XCTAssertEqual(first?.practiceText, "Receta de café de la mañana")
        XCTAssertEqual(first?.meaningText, "Morning Coffee Recipe")
        XCTAssertEqual(translationCalls, 1)
        immersion.close()

        let reopened = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { _, _ in
                XCTFail("Cached link preview title must not call nativeTranslation again")
                return ""
            }
        )
        reopened.attachCache(vault)
        await reopened.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        let cached = await reopened.prepareLinkTitle(messageID: "link-1", title: "Morning Coffee Recipe")
        XCTAssertEqual(cached?.practiceText, "Receta de café de la mañana")
        XCTAssertEqual(cached?.meaningText, "Morning Coffee Recipe")

        let preview = ChatFeatures.Preview(url: "https://example.com/coffee", title: "Morning Coffee Recipe")
        let reading = ChatReadingState()
        assertSwiftUIIntrinsicLayout(
            VStack(spacing: 12) {
                TimelineDayDivider(date: now, targetLanguage: "es", showingMeaning: false)
                TimelineDayDivider(date: now, targetLanguage: "es", showingMeaning: true)
                ImmersedLinkCard(preview: preview, messageID: "link-1", immersion: reopened, reading: reading)
            }.padding(),
            minWidth: 160,
            minHeight: 80
        )

        try reopened.forget(messageIDs: ["link-1"])
        XCTAssertNil(reopened.cachedLinkTitle(messageID: "link-1", title: "Morning Coffee Recipe"))
        reopened.close()
    }

    func testSpacedExposurePhotoToShallowBoostFamiliarityGraduationAndWipe() async throws {
        let account = UUID()
        let peer = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("exposure-\(UUID())")
        let vault = try MessageVault(account: account, directory: folder)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let t0: TimeInterval = 1_765_000_000
        let msgID = UUID()
        let photoAttachmentID = UUID().uuidString.lowercased()
        let nowMs: Int64 = 1_765_000_000_000
        try MessageJournal(vault: vault).saveDraft(
            id: msgID, recipient: peer, text: "alpha bravo apple", createdAt: nowMs, now: nowMs,
            attachments: [
                AttachmentManifest(
                    version: 1,
                    id: photoAttachmentID,
                    kind: .photo,
                    key: Data(repeating: 2, count: 32),
                    original: MediaPart(
                        blobID: UUID().uuidString.lowercased(), role: "original",
                        plaintextBytes: 100, ciphertextBytes: 128,
                        ciphertextSHA256: String(repeating: "a", count: 64)
                    ),
                    thumbnail: nil, filename: "p.jpg", contentType: "image/jpeg",
                    width: 64, height: 64, durationMillis: nil
                )
            ]
        )

        SpacedExposureStore.recordPhotoEncounter(
            vault: vault,
            targetLanguage: "es",
            targetText: "manzana",
            knownLanguage: "en",
            knownText: "apple",
            attachmentID: photoAttachmentID,
            now: t0
        )

        let testClock = MutableTestClock(t0 + 86_400)
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in
                switch text.lowercased() {
                case "alpha bravo apple": return "alfa bravo manzana"
                case "apple": return "manzana"
                default: return "palabra"
                }
            }
        )
        immersion.exposureClock = { testClock.now }
        immersion.attachCache(vault)
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        defer { immersion.close() }

        let result = await immersion.translatedMessage(
            for: immersion.identity(messageID: msgID.uuidString, text: "alpha bravo apple")
        )
        let unwrapped = try XCTUnwrap(result)
        XCTAssertEqual(unwrapped.words?.map(\.source), ["apple"])
        XCTAssertEqual(unwrapped.words?.map(\.target), ["manzana"])

        // Recording 3 more encounters brings manzana to 5 (photo + 4 messages) -> familiar!
        for extra in 1...3 {
            testClock.now += 60
            SpacedExposureStore.recordPhotoEncounter(
                vault: vault,
                targetLanguage: "es",
                targetText: "manzana",
                knownLanguage: "en",
                knownText: "apple",
                attachmentID: "att-photo-extra-\(extra)",
                now: testClock.now
            )
        }
        immersion.reloadEncounteredVocab()
        let familiar = immersion.familiarWordIDs(for: unwrapped)
        XCTAssertFalse(familiar.isEmpty)

        // Verify softened highlight visuals preserve exact attachment bounds without jitter
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        window.frame = scene.coordinateSpace.bounds
        func renderAndMeasureAttachment(familiarIDs: Set<Int>) async throws -> (bounds: CGRect, fillAlpha: CGFloat) {
            let reading = ChatReadingState()
            let host = UIHostingController(
                rootView: ImmersionBubble(
                    result: unwrapped.presentation, sourceLanguage: "en", targetLanguage: "es",
                    messageID: "bounds-check", embedded: true, reading: reading, incremental: true,
                    familiarWordIDs: familiarIDs
                ).frame(maxWidth: 320))
            window.rootViewController = host
            window.makeKeyAndVisible()
            func find(_ view: UIView) -> ImmersionTextContainer? {
                if let match = view as? ImmersionTextContainer { return match }
                return view.subviews.lazy.compactMap(find).first
            }
            for _ in 0..<20 {
                host.view.layoutIfNeeded()
                if let tv = find(host.view)?.textView, tv.attributedText.length > 0 {
                    var found: ImmersionWordAttachment?
                    tv.attributedText.enumerateAttribute(
                        .attachment, in: NSRange(location: 0, length: tv.attributedText.length)
                    ) { value, _, _ in
                        if found == nil, let att = value as? ImmersionWordAttachment { found = att }
                    }
                    if let att = found {
                        let bounds = att.attachmentBounds(
                            for: tv.textContainer, proposedLineFragment: CGRect(x: 0, y: 0, width: 300, height: 30),
                            glyphPosition: .zero, characterIndex: 0)
                        return (bounds, att.fill.cgColor.alpha)
                    }
                }
                try await Task.sleep(for: .milliseconds(15))
            }
            throw NSError(domain: "Wave5A3Test", code: 1)
        }
        defer {
            window.rootViewController = nil
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }
        let unfamiliarMetrics = try await renderAndMeasureAttachment(familiarIDs: [])
        let familiarMetrics = try await renderAndMeasureAttachment(familiarIDs: familiar)
        XCTAssertEqual(unfamiliarMetrics.bounds.width, familiarMetrics.bounds.width, accuracy: 0.01)
        XCTAssertEqual(unfamiliarMetrics.bounds.height, familiarMetrics.bounds.height, accuracy: 0.01)
        XCTAssertLessThan(familiarMetrics.fillAlpha, unfamiliarMetrics.fillAlpha)

        // Check Reading Graduation for non-Latin Japanese
        let jaTranslation = FullMessageTranslation(
            original: "Water",
            practiceText: "みず",
            meaningText: "Water",
            inputLanguage: "en",
            practiceLanguage: "ja",
            meaningLanguage: "en",
            practiceReading: "mizu",
            readingState: .init(status: .available, failure: nil, policy: FullSentenceReadings.statePolicy),
            words: [WordReplacement(start: 0, length: 5, source: "Water", target: "みず", reading: "mizu")]
        )
        for index in 1...5 {
            SpacedExposureStore.recordPhotoEncounter(
                vault: vault, targetLanguage: "ja", targetText: "みず", knownLanguage: "en", knownText: "water",
                attachmentID: "ja-\(index)", now: testClock.now
            )
        }
        immersion.reloadEncounteredVocab()
        XCTAssertTrue(immersion.readingsGraduated(for: jaTranslation))

        // Deleting conversation wipes message + attachment provenance from encountered-vocab
        let deleted = try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertEqual(deleted.removedMessageIDs, [msgID])
        let remaining = SpacedExposureStore.loadAll(vault)
        let appleEntry = remaining.first { $0.language == "es" && $0.lemma == "manzana" }
        XCTAssertEqual(appleEntry?.count, 3)
        XCTAssertFalse(appleEntry?.provenance.contains("a:" + photoAttachmentID) ?? true)
        XCTAssertFalse(appleEntry?.provenance.contains("m:" + msgID.uuidString.lowercased()) ?? true)
    }

    func testBilingualEncryptedInboxAndFriendsSearch() async throws {
        let account = UUID()
        let cafePeer = UUID()
        let teaPeer = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("bilingual-search-\(UUID())")
        let vault = try MessageVault(account: account, directory: folder)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let journal = MessageJournal(vault: vault)
        let joseProfile = ChatProfile(id: cafePeer, username: "jose_p", display_name: "José Pérez")
        let aikoProfile = ChatProfile(id: teaPeer, username: "aiko_t", display_name: "Aiko")
        try vault.transaction {
            try vault.put("contact", cafePeer.uuidString.lowercased(), JSONEncoder().encode(joseProfile))
            try vault.put("contact", teaPeer.uuidString.lowercased(), JSONEncoder().encode(aikoProfile))
            try MessageRequests.markAcceptedInTransaction(vault, peer: cafePeer)
            try MessageRequests.markAcceptedInTransaction(vault, peer: teaPeer)
        }

        let msg1 = UUID()
        let msg1Latest = UUID()
        let msg2 = UUID()
        try journal.saveDraft(id: msg1, recipient: cafePeer, text: "Coffee tomorrow", createdAt: 1000, now: 1000)
        try journal.saveDraft(id: msg1Latest, recipient: cafePeer, text: "See you soon", createdAt: 1500, now: 1500)
        try journal.saveDraft(id: msg2, recipient: teaPeer, text: "Matcha at the park", createdAt: 2000, now: 2000)

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in
                switch text {
                case "Coffee tomorrow": return "Mañana café"
                case "See you soon": return "Hasta pronto"
                default: return "Matcha en el parque"
                }
            }
        )
        immersion.attachCache(vault)
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        _ = await immersion.translatedMessage(
            for: immersion.identity(messageID: msg1.uuidString, text: "Coffee tomorrow"))
        _ = await immersion.translatedMessage(
            for: immersion.identity(messageID: msg1Latest.uuidString, text: "See you soon"))
        _ = await immersion.translatedMessage(
            for: immersion.identity(messageID: msg2.uuidString, text: "Matcha at the park"))
        await immersion.flushPendingCacheWrites()
        immersion.close()

        let history = try ConversationHistory(vault: vault)
        let threads = try history.threads()
        let session = ChatSession(
            qualificationAPI: BilingualSearchTransport(),
            userID: "owner",
            ready: true,
            profile: ChatProfile(id: account, username: "owner", display_name: "Owner"),
            vault: vault
        )
        session.history = history
        session.threads = threads
        session.contacts = [cafePeer: joseProfile, teaPeer: aikoProfile]
        session.acceptedPeers = [cafePeer, teaPeer]

        XCTAssertEqual(session.savedFriends(matching: "jose").map(\.id), [cafePeer])
        let conversations = threads.map(InboxConversation.friend)

        // Matches translated cached text without diacritics ("cafe" matches "Mañana café")
        let spanishHit = HomeInboxSearch.matchingDestinations(
            query: "cafe", conversations: conversations, chat: session, groups: nil)
        XCTAssertEqual(spanishHit, [.friend(cafePeer)])

        // Matches original English text ("coffee")
        let englishHit = HomeInboxSearch.matchingDestinations(
            query: "COFFEE", conversations: conversations, chat: session, groups: nil)
        XCTAssertEqual(englishHit, [.friend(cafePeer)])

        // Matches another thread ("parque")
        let groupOrParkHit = HomeInboxSearch.matchingDestinations(
            query: "parque", conversations: conversations, chat: session, groups: nil)
        XCTAssertEqual(groupOrParkHit, [.friend(teaPeer)])
    }
}

private struct BilingualSearchTransport: ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?,
        query: [String: String], as type: T.Type
    ) async throws -> T {
        throw CancellationError()
    }
}

private final class MutableTestClock: @unchecked Sendable {
    private let lock = NSLock()
    private var current: TimeInterval

    init(_ initial: TimeInterval) {
        self.current = initial
    }

    var now: TimeInterval {
        get { lock.withLock { current } }
        set { lock.withLock { current = newValue } }
    }
}
