import Foundation
import SwiftUI
import UIKit
import XCTest

@testable import Vipi

@MainActor
final class I8PhaseBPolishTests: XCTestCase {
    private let allLocales = [
        "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
    ]

    private final class StubTransport: ChatTransport {
        var requests: [(method: String, path: String)] = []
        var handler: (@Sendable (String, String, Data?, [String: String]) async throws -> Data)?

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            _ = device
            requests.append((method, path))
            guard let handler else { throw ServiceFailure(status: 0, code: "offline") }
            let data = try await handler(method, path, body, query)
            return try JSONDecoder().decode(type, from: data)
        }
    }

    private final class StubVoiceCapture: VoiceCapture {
        var phase: VoiceMessageRecorder.Phase = .denied
        var currentTime: Double = 0
        var level: Double = 0
        func begin() async {}
        func stop() {}
        func take() -> ChosenMedia? { nil }
        func cancel() { phase = .idle }
    }

    private final class RecordingNetworkChecks: @unchecked Sendable {
        private let lock = NSLock()
        private var values: [Bool] = []

        func record(_ value: Bool) {
            lock.lock()
            values.append(value)
            lock.unlock()
        }

        func snapshot() -> [Bool] {
            lock.lock()
            defer { lock.unlock() }
            return values
        }
    }

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i8-\(label)-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func contrastRatio(_ fg: UIColor, _ bg: UIColor) -> Double {
        func linear(_ value: CGFloat) -> Double {
            let c = Double(value)
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        func luminance(_ color: UIColor) -> Double {
            var r: CGFloat = 0
            var g: CGFloat = 0
            var b: CGFloat = 0
            var a: CGFloat = 0
            XCTAssertTrue(color.getRed(&r, green: &g, blue: &b, alpha: &a))
            return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
        }
        let l1 = luminance(fg)
        let l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    // MARK: - 1. DeveloperContactPolicy Auto-Hide & Safe Lookup Matrix

    func testDeveloperContactPolicyAutoHideMatrix() {
        let devID = UUID()
        let otherID = UUID()
        let devContact = ChatProfile(id: devID, username: "rjuniyer", display_name: "Arjun")
        let devUpper = ChatProfile(id: devID, username: "RJUNIYER", display_name: "Arjun")
        let friend = ChatProfile(id: otherID, username: "maya", display_name: "Maya")

        // Normal user with no developer contact -> shown
        XCTAssertTrue(
            DeveloperContactPolicy.shouldShow(
                ownUsername: "alice", contacts: [friend], threadPeerIDs: [otherID], blockedPeers: []))
        // Unsigned user -> shown safely (never crashes)
        XCTAssertTrue(DeveloperContactPolicy.shouldShow(for: nil))
        XCTAssertTrue(
            OnboardingView.canShowDeveloperContact(hasPendingInvitation: false, chat: nil))
        XCTAssertFalse(
            OnboardingView.canShowDeveloperContact(hasPendingInvitation: true, chat: nil))

        // Self account (case-insensitive & trimmed/@-prefixed) -> hidden
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: "rjuniyer", contacts: [], blockedPeers: []))
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: "RJUNIYER", contacts: [], blockedPeers: []))
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: " @RjUnIyEr ", contacts: [], blockedPeers: []))

        // Already in contacts (exact or uppercase) -> hidden
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: "alice", contacts: [devContact], blockedPeers: []))
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: "alice", contacts: [devUpper], blockedPeers: []))

        // Blocked by user -> hidden
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(ownUsername: "alice", contacts: [devContact], blockedPeers: [devID]))

        // Imported peer with thread or block -> hidden; orphan imported peer without thread/block -> still shown
        let imported = [devID: HistoryBackupPeer(id: devID, username: "rjuniyer", displayName: "Arjun")]
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername: "alice", contacts: [], threadPeerIDs: [devID], blockedPeers: [],
                importedPeers: imported))
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername: "alice", contacts: [], threadPeerIDs: [], blockedPeers: [devID],
                importedPeers: imported))
        XCTAssertTrue(
            DeveloperContactPolicy.shouldShow(
                ownUsername: "alice", contacts: [], threadPeerIDs: [], blockedPeers: [],
                importedPeers: imported))

        // LTR isolation helper vs copyable clipboard handle (no invisible BiDi marks on pasteboard)
        XCTAssertEqual(DeveloperContactPolicy.displayHandle("rjuniyer"), "\u{2066}@rjuniyer\u{2069}")
        XCTAssertEqual(DeveloperContactPolicy.displayHandle("@alice"), "\u{2066}@alice\u{2069}")
        XCTAssertEqual(DeveloperContactPolicy.displayHandle("   "), "")
        XCTAssertEqual(DeveloperContactPolicy.copyableHandle("alice"), "@alice")
        XCTAssertEqual(DeveloperContactPolicy.copyableHandle(" @alice "), "@alice")
        XCTAssertNil(DeveloperContactPolicy.copyableHandle(""))
        XCTAssertNil(DeveloperContactPolicy.copyableHandle("   "))
        XCTAssertNil(DeveloperContactPolicy.copyableHandle("@"))
    }

    func testDeveloperLookupUsesNormalFindFlowNeverSendsMessageAndHandlesErrors() async throws {
        let root = try makeTempDir("dev-lookup")
        let account = UUID()
        let devID = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let transport = StubTransport()
        let session = ChatSession(
            qualificationAPI: transport,
            userID: "i8-user-\(UUID().uuidString)",
            ready: true,
            profile: ChatProfile(id: account, username: "alice", display_name: "Alice"),
            vault: vault)
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        defer { try? session.close() }

        // 1. Offline error -> calm localized copy, no message sent.
        transport.handler = { _, _, _, _ in throw URLError(.notConnectedToInternet) }
        do {
            _ = try await session.find(DeveloperContactPolicy.handle)
            XCTFail("Expected offline failure")
        } catch {
            XCTAssertEqual(
                DeveloperContactPolicy.errorMessage(for: error),
                String(
                    localized:
                        "You appear to be offline. Check your connection and try again to reach @rjuniyer."
                ))
        }
        XCTAssertEqual(transport.requests.count, 1)
        XCTAssertEqual(transport.requests.first?.method, "GET")
        XCTAssertEqual(transport.requests.first?.path, "/v1/people/rjuniyer")

        // 2. 404 / person_not_found -> calm localized copy.
        let notFoundErr = ServiceFailure(status: 404, code: "person_not_found")
        XCTAssertEqual(
            DeveloperContactPolicy.errorMessage(for: notFoundErr),
            String(localized: "Couldn’t find the developer account right now. You can try again later."))
        XCTAssertEqual(
            DeveloperContactPolicy.errorMessage(for: ServiceFailure(status: 0, code: "own_username")),
            String(localized: "That’s your own account."))
        XCTAssertEqual(
            DeveloperContactPolicy.errorMessage(for: ServiceFailure(status: 0, code: "contact_blocked")),
            String(localized: "Unblock @rjuniyer in Settings to start a chat."))

        // 3. Successful lookup saves contact, sends ZERO messages, and auto-hides the card afterward.
        transport.requests.removeAll()
        transport.handler = { method, path, _, _ in
            XCTAssertEqual(method, "GET")
            XCTAssertEqual(path, "/v1/people/rjuniyer")
            let profile = ChatProfile(id: devID, username: "rjuniyer", display_name: "Arjun")
            return try JSONEncoder().encode(profile)
        }
        let found = try await session.find(DeveloperContactPolicy.handle)
        XCTAssertEqual(found.id, devID)
        XCTAssertEqual(transport.requests.count, 1)
        XCTAssertTrue(transport.requests.allSatisfy { $0.method == "GET" && $0.path == "/v1/people/rjuniyer" })
        XCTAssertFalse(
            DeveloperContactPolicy.shouldShow(for: session),
            "Card must auto-hide once rjuniyer is a contact")
        XCTAssertFalse(
            try session.history?.messages(peer: devID).isEmpty == false,
            "Lookup must NEVER silently send a message")

        // 4. Unsigned / unready session never crashes on lookup.
        let unsigned = ChatSession(
            qualificationAPI: transport,
            userID: "i8-unsigned-\(UUID().uuidString)",
            ready: false,
            profile: nil,
            vault: nil)
        XCTAssertTrue(DeveloperContactPolicy.shouldShow(for: unsigned))
        do {
            _ = try await unsigned.find(DeveloperContactPolicy.handle)
            XCTFail("Expected device_not_ready")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "device_not_ready")
        }
    }

    // MARK: - 2. All New I8 Strings Present Across 14 Bundles + Arabic LTR Isolation

    func testI8StringsLocalizedAcrossAll14BundlesAndArabicIsolatesHandle() {
        let appBundle = Bundle.main
        var bundles: [String: Bundle] = [:]
        for locale in allLocales {
            let bundle = appBundle.path(forResource: locale, ofType: "lproj").flatMap(Bundle.init(path:))
            XCTAssertNotNil(bundle, "Missing .lproj bundle for \(locale)")
            bundles[locale] = bundle
        }

        let keys = [
            "Copy",
            "Copied",
            "Create a group",
            "Your username",
            "Start chat",
            "Tour Vipi",
            "Replay tour",
            "Username copied",
            "Chat with @rjuniyer (developer)",
            "Say hi, ask a question, or test end-to-end encrypted chat. Nothing is sent until you tap Send.",
            "Couldn’t find the developer account right now. You can try again later.",
            "That’s your own account.",
            "Unblock @rjuniyer in Settings to start a chat.",
            "You appear to be offline. Check your connection and try again to reach @rjuniyer.",
            "Download over cellular data",
            "Uses Wi-Fi only so language packs don’t use mobile data.",
            "Language packs can also download over mobile data.",
            "Secure HTTPS connection",
            "End-to-end encryption verification",
            "Security number changed",
            "Conversation locked until accepted"
        ]

        for key in keys {
            for locale in allLocales {
                let fallback = locale == "en" ? key : "__MISSING__"
                let value = bundles[locale]?.localizedString(forKey: key, value: fallback, table: nil) ?? "__MISSING__"
                XCTAssertNotEqual(value, "__MISSING__", "Missing \(locale) localization for: \(key)")
                XCTAssertFalse(value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if locale == "ar" && key.contains("@rjuniyer") {
                    XCTAssertTrue(
                        value.contains("\u{2066}@rjuniyer\u{2069}"),
                        "Arabic string must wrap @rjuniyer in LTR isolate: \(value)")
                }
            }
        }
    }

    // MARK: - 3. Invitation HTTP 429 Copy Does Not Mention Saved Messages

    func testInvitationRateLimit429UsesInviteFriendlyCopy() throws {
        let dir = try makeTempDir("invite-429")
        let inbox = InvitationInbox(folder: dir)
        let token = String(repeating: "b", count: 43)
        try inbox.receive(token, owner: nil, kind: .friend)
        let id = try XCTUnwrap(inbox.pending?.id)
        inbox.claimFailed(ServiceFailure(status: 429, code: "rate_limited"), id: id)
        XCTAssertNotNil(inbox.pending)
        let notice = try XCTUnwrap(inbox.notice)
        XCTAssertFalse(notice.localizedCaseInsensitiveContains("messages are saved"))
        XCTAssertEqual(notice, String(localized: "Too many attempts. Wait a few minutes and try again."))
    }

    // MARK: - 4. VipiDesign.destructiveText WCAG AA (>= 4.5:1)

    func testDestructiveTextMeetsWCAGAAAcrossLightAndDarkSurfaces() {
        let destructiveUI = UIColor(VipiDesign.destructiveText)
        let canvasUI = VipiPalette.uiColor(.canvas)
        let surfaceUI = VipiPalette.uiColor(.surface)
        let incomingUI = VipiPalette.uiColor(.incoming)
        let subduedUI = VipiPalette.uiColor(.subdued)

        let schemes: [(String, UITraitCollection)] = [
            (
                "light",
                UITraitCollection { traits in
                    traits.userInterfaceStyle = .light
                    traits.accessibilityContrast = .normal
                }
            ),
            (
                "light-hc",
                UITraitCollection { traits in
                    traits.userInterfaceStyle = .light
                    traits.accessibilityContrast = .high
                }
            ),
            (
                "dark",
                UITraitCollection { traits in
                    traits.userInterfaceStyle = .dark
                    traits.accessibilityContrast = .normal
                }
            ),
            (
                "dark-hc",
                UITraitCollection { traits in
                    traits.userInterfaceStyle = .dark
                    traits.accessibilityContrast = .high
                }
            )
        ]

        for (name, traits) in schemes {
            let fg = destructiveUI.resolvedColor(with: traits)
            for (bgName, bgRole) in [
                ("canvas", canvasUI), ("surface", surfaceUI), ("incoming", incomingUI), ("subdued", subduedUI)
            ] {
                let bg = bgRole.resolvedColor(with: traits)
                let ratio = contrastRatio(fg, bg)
                XCTAssertGreaterThanOrEqual(
                    ratio, 4.5,
                    "destructiveText \(name) on \(bgName) contrast \(ratio) is below WCAG AA 4.5:1")
            }
        }
    }

    // MARK: - 5. Voice Denied Notice Clears on Resume When Granted

    func testVoiceDeniedNoticeClearsOnlyWhenMicPermissionIsGranted() async {
        let capture = StubVoiceCapture()
        let composer = InlineVoiceComposer(recorder: capture)
        let root = try? makeTempDir("voice-notice")
        let account = UUID()
        let peer = UUID()
        guard let root, let vault = try? MessageVault(account: account, directory: root) else {
            return XCTFail("Failed to build MessageVault")
        }
        let session = ChatSession(
            qualificationAPI: StubTransport(),
            userID: "i8-voice-\(UUID().uuidString)",
            ready: true,
            profile: ChatProfile(id: account, username: "alice", display_name: "Alice"),
            vault: vault)
        session.acceptedPeers.insert(peer)
        defer { try? session.close() }

        composer.bind(session, peer: peer) {}
        composer.begin(lock: true)
        for _ in 0..<40 where !composer.denied {
            try? await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertTrue(composer.denied)
        XCTAssertNotNil(composer.notice)

        // Still denied -> notice must stay visible.
        composer.clearDeniedNoticeIfAuthorized(recordPermissionGranted: false)
        XCTAssertTrue(composer.denied)
        XCTAssertNotNil(composer.notice)

        // Permission granted in Settings -> both flags clear immediately.
        composer.clearDeniedNoticeIfAuthorized(recordPermissionGranted: true)
        XCTAssertFalse(composer.denied)
        XCTAssertNil(composer.notice)

        // Non-denied notice (e.g. recorder failure) must be preserved when mic permission is granted.
        let failingCapture = StubVoiceCapture()
        failingCapture.phase = .failed
        let otherComposer = InlineVoiceComposer(recorder: failingCapture)
        otherComposer.bind(session, peer: peer) {}
        otherComposer.begin(lock: true)
        for _ in 0..<40 where otherComposer.notice == nil {
            try? await Task.sleep(for: .milliseconds(25))
        }
        XCTAssertFalse(otherComposer.denied)
        let savedNotice = try? XCTUnwrap(otherComposer.notice)
        XCTAssertNotNil(savedNotice)
        otherComposer.clearDeniedNoticeIfAuthorized(recordPermissionGranted: true)
        XCTAssertEqual(otherComposer.notice, savedNotice)
    }

    // MARK: - 7. Round-1 Red-Team Regressions

    func testPendingDeveloperChatClearsOnSignOutSwitchAndUnsignedSheetDismiss() {
        let suiteName = "co.fallsoft.vipi.i8auth.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let state = AppState(defaults: defaults)

        // Sign-out clears pendingDeveloperChat (unless protected data reload is pending).
        state.pendingDeveloperChat = true
        state.handleAuthSessionTransition(previous: "user-a", value: nil, pendingProtectedDataReload: true)
        XCTAssertTrue(state.pendingDeveloperChat)
        state.handleAuthSessionTransition(previous: "user-a", value: nil, pendingProtectedDataReload: false)
        XCTAssertFalse(state.pendingDeveloperChat)

        // A -> B account switch clears pendingDeveloperChat so B never inherits A's intent.
        state.pendingDeveloperChat = true
        state.handleAuthSessionTransition(previous: "user-a", value: "user-b", pendingProtectedDataReload: false)
        XCTAssertFalse(state.pendingDeveloperChat)

        // Completing sign-in from unsigned preserves pendingDeveloperChat.
        state.pendingDeveloperChat = true
        state.handleAuthSessionTransition(previous: nil, value: "user-a", pendingProtectedDataReload: false)
        XCTAssertTrue(state.pendingDeveloperChat)

        // continueWithoutAccount() clears pendingDeveloperChat.
        state.continueWithoutAccount()
        XCTAssertFalse(state.pendingDeveloperChat)

        // Dismissed accountSheet clears only when unsigned.
        XCTAssertTrue(OnboardingView.shouldClearPendingDeveloperChatOnAccountSheetDismiss(signedInUserID: nil))
        XCTAssertFalse(OnboardingView.shouldClearPendingDeveloperChatOnAccountSheetDismiss(signedInUserID: "user-a"))
    }

    func testAllowCellularPreferencePropagatesThroughCoordinatorAndSpeechPlayback() async throws {
        let suiteName = "co.fallsoft.vipi.i8cell.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let dir = try makeTempDir("cellular-prop")
        let storage = NativePronunciationStorage(
            corePacksDirectory: dir.appendingPathComponent("core"),
            bucketCacheDirectory: dir.appendingPathComponent("buckets"))
        let checks = RecordingNetworkChecks()
        let store = NativePronunciationStore(
            storage: storage,
            defaults: defaults,
            networkCheck: { allowCellular in
                checks.record(allowCellular)
                return false
            }
        )

        // 1. LanguageSwitchDownloadCoordinator honors provider default (false) then enabled (true).
        let coordDefault = LanguageSwitchDownloadCoordinator(
            pronunciationStore: store,
            allowCellularProvider: { CellularDownloadPreference.isAllowed(defaults: defaults) }
        )
        coordDefault.request(languages: ["en", "es"], source: "en", target: "es")
        for _ in 0..<40 where checks.snapshot().count < 1 {
            try? await Task.sleep(for: .milliseconds(25))
        }
        coordDefault.cancel()

        defaults.set(true, forKey: CellularDownloadPreference.defaultsKey)
        coordDefault.request(pairs: [TranslationPair(source: "en", target: "fr")])
        for _ in 0..<40 where checks.snapshot().count < 2 {
            try? await Task.sleep(for: .milliseconds(25))
        }
        coordDefault.cancel()
        XCTAssertEqual(checks.snapshot(), [false, true])

        // 2. SpeechPlayback forwards allowCellular to BOTH pronunciationStore and neuralAutoDownload.
        let neuralChecks = RecordingNetworkChecks()
        defaults.set(false, forKey: CellularDownloadPreference.defaultsKey)
        let speechOff = SpeechPlayback(
            autoDownloadNeuralVoice: true,
            pronunciationStore: store,
            allowCellularProvider: { CellularDownloadPreference.isAllowed(defaults: defaults) },
            neuralAutoDownload: { _, allow in neuralChecks.record(allow) }
        )
        speechOff.maybeStartVoiceAutoDownloads(target: "sw", includeNeural: true)
        for _ in 0..<40 where checks.snapshot().count < 3 || neuralChecks.snapshot().count < 1 {
            try? await Task.sleep(for: .milliseconds(25))
        }

        defaults.set(true, forKey: CellularDownloadPreference.defaultsKey)
        let speechOn = SpeechPlayback(
            autoDownloadNeuralVoice: true,
            pronunciationStore: store,
            allowCellularProvider: { CellularDownloadPreference.isAllowed(defaults: defaults) },
            neuralAutoDownload: { _, allow in neuralChecks.record(allow) }
        )
        speechOn.maybeStartVoiceAutoDownloads(target: "hi", includeNeural: true)
        for _ in 0..<40 where checks.snapshot().count < 4 || neuralChecks.snapshot().count < 2 {
            try? await Task.sleep(for: .milliseconds(25))
        }

        XCTAssertEqual(checks.snapshot(), [false, true, false, true])
        XCTAssertEqual(neuralChecks.snapshot(), [false, true])
    }

    // MARK: - 6. Tour Vipi Replay State & Watermark Calmness & Survey Disabled

    func testTourVipiReplayStateDoesNotMutateAppStateAndCellularDefaultsSafe() {
        let suiteName = "co.fallsoft.vipi.i8tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let state = AppState(defaults: defaults)
        XCTAssertFalse(state.allowCellularDownloads, "Cellular downloads must default OFF (Wi-Fi only)")
        state.onboarding = .account
        state.isAuthenticated = true
        state.guestMode = false
        state.knownLanguage = "en"
        state.targetLanguage = "ja"
        state.pendingNotificationPreviews = false
        state.invitationUsername = "maya"

        var replay = TourVipiReplayState(
            knownLanguage: state.knownLanguage,
            targetLanguage: state.targetLanguage,
            allowCellularDownloads: state.allowCellularDownloads,
            notificationPreviews: state.pendingNotificationPreviews ?? true
        )
        replay.selectKnownLanguage("ja")
        replay.allowCellularDownloads = true
        replay.notificationPreviews = true

        XCTAssertEqual(replay.knownLanguage, "ja")
        XCTAssertEqual(replay.targetLanguage, "es")
        XCTAssertEqual(state.onboarding, .account)
        XCTAssertTrue(state.isAuthenticated)
        XCTAssertFalse(state.guestMode)
        XCTAssertEqual(state.knownLanguage, "en")
        XCTAssertEqual(state.targetLanguage, "ja")
        XCTAssertFalse(state.allowCellularDownloads)
        XCTAssertEqual(state.pendingNotificationPreviews, false)
        XCTAssertEqual(state.invitationUsername, "maya")
        XCTAssertNil(state.onboardingDownloadPair)

        // Founder directive: US$1/month funding survey stays disabled.
        XCTAssertFalse(ChatFeedback.surveyEnabled)
    }

    func testOnboardingWatermarkIsCalmerThanConversationScene() {
        for deep in [false, true] {
            for dark in [false, true] {
                let calm = ConversationWaterScene.mackerelOpacity(
                    listSurface: false, calmWatermark: true, deep: deep, dark: dark)
                let regular = ConversationWaterScene.mackerelOpacity(
                    listSurface: false, calmWatermark: false, deep: deep, dark: dark)
                XCTAssertLessThan(calm, regular * 0.5)
                XCTAssertLessThanOrEqual(calm, 0.15)
            }
        }
    }
}
