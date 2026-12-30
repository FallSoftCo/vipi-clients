import VipiCore
import XCTest
@testable import Vipi

@MainActor final class FriendInvitationLinkTests: XCTestCase {
    func testInvitationsSurviveOnboardingRelaunchAndCanBeDismissed() throws {
        let key = "vipi-invitation-test-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: key))
        defer { defaults.removePersistentDomain(forName: key) }
        let state = AppState(defaults: defaults)
        XCTAssertTrue(state.acceptInvitation(try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/Alice_123"))))
        XCTAssertFalse(state.isAuthenticated)
        XCTAssertEqual(state.onboarding, .welcome)
        XCTAssertEqual(AppState(defaults: defaults).invitationUsername, "alice_123")
        XCTAssertFalse(
            state.acceptInvitation(try XCTUnwrap(URL(string: "co.fallsoft.vipi://auth/callback?code=unused"))))
        XCTAssertEqual(state.invitationUsername, "alice_123", "Authentication must not consume the pending friend")
        state.invitationUsername = nil
        XCTAssertNil(AppState(defaults: defaults).invitationUsername)
    }

    func testStrictLinkBoundaryAndBothEntryPoints() throws {
        for raw in [
            "https://api.mambovipi.app/invite/Alice_123",
            "HTTPS://API.MAMBOVIPI.APP/invite/Alice_123/?fbclid=IwAR12345",
            "https://api.mambovipi.app/invite/Alice_123?igsh=xyz&utm_source=ig#fragment",
            "co.fallsoft.vipi://invite/Alice_123",
            "co.fallsoft.vipi://invite/Alice_123/?utm_medium=dm"
        ] {
            XCTAssertEqual(FriendInvitationLink.username(in: try XCTUnwrap(URL(string: raw))), "alice_123", raw)
        }
        for raw in [
            "https://evil.example/invite/alice", "http://api.mambovipi.app/invite/alice",
            "https://api.mambovipi.app.evil.example/invite/alice", "https://alice@api.mambovipi.app/invite/bob",
            "https://api.mambovipi.app:443/invite/alice", "https://api.mambovipi.app/invite/alice/extra",
            "https://api.mambovipi.app/invite/%61lice",
            "https://api.mambovipi.app/invite/%2falice", "https://api.mambovipi.app/invite/аlice",
            "https://api.mambovipi.app/invite/1alice", "https://api.mambovipi.app/invite/a",
            "https://api.mambovipi.app/invite/" + String(repeating: "a", count: 25),
            "https://api.mambovipi.app/invite/admin", "https://api.mambovipi.app/invite/vBot",
            "co.fallsoft.vipi://auth/callback?code=untouched&state=untouched"
        ] {
            XCTAssertNil(FriendInvitationLink.username(in: try XCTUnwrap(URL(string: raw))), raw)
        }
    }

    func testInviterFragmentParsingSanitizationAndRoundTrip() throws {
        let token = String(repeating: "a", count: 43)
        let baseURL = try XCTUnwrap(URL(string: InvitationContinuation.prefix + token))
        let tagged = InvitationContinuation.appendingInviterFragment(to: baseURL, name: "Arjun\n\r\t Mehta")
        XCTAssertEqual(tagged.fragment, "from=Arjun%20Mehta")
        XCTAssertNil(tagged.query, "Inviter name must stay in client-only fragment, never query")
        XCTAssertEqual(InvitationContinuation.inviterName(in: tagged), "Arjun Mehta")
        XCTAssertEqual(InvitationContinuation.token(in: tagged), token)

        // ?from= fallback works and caps to 24 visible characters
        let longName = String(repeating: "x", count: 40)
        let queryFallback = try XCTUnwrap(URL(string: InvitationContinuation.prefix + token + "?from=" + longName))
        XCTAssertEqual(InvitationContinuation.inviterName(in: queryFallback)?.count, 24)

        // Fragment takes precedence over ?from= query
        let both = try XCTUnwrap(
            URL(string: InvitationContinuation.prefix + token + "?from=QueryName#from=FragName")
        )
        XCTAssertEqual(InvitationContinuation.inviterName(in: both), "FragName")

        // Control chars and zero-width format chars are stripped
        XCTAssertEqual(InvitationContinuation.sanitizeInviterName("  \u{200B}Maya\u{0007}\nRose  "), "Maya Rose")
        XCTAssertNil(InvitationContinuation.sanitizeInviterName("  \n\t\u{200B}  "))

        // Backward-compatible Codable decode without inviterName defaults to nil
        let legacyJSON = Data(
            #"{"id":"11111111-1111-1111-1111-111111111111","token":"\#(token)","kind":"friend"}"#.utf8
        )
        let decodedLegacy = try JSONDecoder().decode(InvitationContinuation.self, from: legacyJSON)
        XCTAssertNil(decodedLegacy.inviterName)

        // Full AppState acceptInvitation + Onboarding CTA resolution
        let key = "vipi-inviter-fragment-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: key))
        defer { defaults.removePersistentDomain(forName: key) }
        let state = AppState(defaults: defaults)
        XCTAssertTrue(state.acceptInvitation(tagged))
        XCTAssertEqual(state.invitations.pending?.inviterName, "Arjun Mehta")
        XCTAssertEqual(
            OnboardingView.invitePrimaryButtonTitle(inviterName: "Arjun Mehta"),
            "Join to chat with Arjun Mehta"
        )
        XCTAssertEqual(OnboardingView.invitePrimaryButtonTitle(inviterName: nil), "Join to chat")
        XCTAssertEqual(OnboardingView.invitePrimaryButtonTitle(inviterName: "   "), "Join to chat")
    }

    func testClipInvitationHandoffPreservesAndBackCompatDecodesInviterName() throws {
        let token = String(repeating: "b", count: 43)
        let receiptID = UUID()
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }
        let receiptURL = tempDir.appendingPathComponent("saved-invitation")
        try Data(receiptID.uuidString.utf8).write(to: receiptURL)

        let withInviter = try ClipInvitationHandoff.read(
            receiptURL: receiptURL,
            readKeychain: { _ in (errSecSuccess, Data("\(token)#from=Arjun%20K".utf8)) },
            deleteKeychain: { _ in }
        )
        XCTAssertEqual(withInviter?.token, token)
        XCTAssertEqual(withInviter?.kind, .friend)
        XCTAssertEqual(withInviter?.inviterName, "Arjun K")

        let legacy = try ClipInvitationHandoff.read(
            receiptURL: receiptURL,
            readKeychain: { _ in (errSecSuccess, Data("group:\(token)".utf8)) },
            deleteKeychain: { _ in }
        )
        XCTAssertEqual(legacy?.token, token)
        XCTAssertEqual(legacy?.kind, .group)
        XCTAssertNil(legacy?.inviterName)
    }

    func testDeepImmersionDefaultAndTooltipReset() throws {
        let key = "vipi-deep-default-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: key))
        defer { defaults.removePersistentDomain(forName: key) }

        let state = AppState(defaults: defaults)
        XCTAssertEqual(state.immersionMode, .fullMessages)
        XCTAssertFalse(DeepImmersionTooltipStore.isDismissed(defaults: defaults))

        state.immersionMode = .incremental
        DeepImmersionTooltipStore.markDismissed(defaults: defaults)
        XCTAssertTrue(DeepImmersionTooltipStore.isDismissed(defaults: defaults))

        state.resetForFreshStart()
        XCTAssertEqual(state.immersionMode, .fullMessages)
        XCTAssertFalse(DeepImmersionTooltipStore.isDismissed(defaults: defaults))
    }

    func testInviteURLValidationRejectsTraversalReservedAndSpoofedInviterFragments() throws {
        for traversal in [
            "https://api.mambovipi.app/invite/../privacy#from=Evil",
            "https://api.mambovipi.app/invite/%2e%2e/privacy#from=Evil",
            "https://api.mambovipi.app/invite/%2E/foo#from=Evil",
            "https://api.mambovipi.app/invite/./foo#from=Evil",
            "co.fallsoft.vipi://invite/../privacy#from=Evil",
            "co.fallsoft.vipi://invite/%2e%2e/privacy#from=Evil"
        ] {
            let url = try XCTUnwrap(URL(string: traversal))
            XCTAssertFalse(InvitationContinuation.isInviteEndpoint(url), traversal)
            XCTAssertNil(InvitationContinuation.inviterName(in: url), traversal)
        }

        for spoofed in [
            "https://api.mambovipi.app/invite/admin#from=Evil",
            "https://api.mambovipi.app/invite/vipi#from=Evil",
            "https://evil.example/x#from=Evil",
            "https://api.mambovipi.app/invite/join/short#from=Evil",
            "https://api.mambovipi.app:443/invite/alice_123#from=Evil"
        ] {
            let url = try XCTUnwrap(URL(string: spoofed))
            XCTAssertNil(InvitationContinuation.inviterName(in: url), spoofed)
        }

        let validUserURL = try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/alice_123#from=Alice"))
        XCTAssertEqual(InvitationContinuation.inviterName(in: validUserURL), "Alice")

        let emptyClipState = InvitationContinuation.ClipReceiveState(
            token: nil, kind: .friend, inviterName: "Stale", invalidLink: false,
            saved: false, failed: false, showStore: false
        )
        let badInvite = try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/join/not-a-token#from=Evil"))
        let nextClip = InvitationContinuation.resolveClipReceive(url: badInvite, current: emptyClipState)
        XCTAssertNil(nextClip.token)
        XCTAssertNil(nextClip.inviterName)
        XCTAssertTrue(nextClip.invalidLink)
    }

    func testDiegeticRitualObjectResolvesMoonHoursToEveningLantern() {
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(1_080), .eveningLantern)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(1_140), .eveningLantern)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(1_170), .eveningLantern)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(150), .eveningLantern)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(270), .eveningLantern)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(300), .morningKettle)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(420), .morningKettle)
        XCTAssertEqual(HorizonDiegeticObjectKind.forMinuteOfDay(780), .afternoonKite)
    }

    func testLampGestureTapVsDragAndPlaceStudioPolicy() {
        XCTAssertTrue(HorizonLampGesturePolicy.isQuickTap(translationWidth: 0, translationHeight: 0))
        XCTAssertTrue(HorizonLampGesturePolicy.isQuickTap(translationWidth: 6, translationHeight: 6))
        XCTAssertFalse(HorizonLampGesturePolicy.isQuickTap(translationWidth: 12, translationHeight: 0))
        XCTAssertFalse(HorizonLampGesturePolicy.isQuickTap(translationWidth: 0, translationHeight: 15))

        var cfg = MeHorizonRhythmConfig()
        StudioPlaceVibe.cafe.apply(to: &cfg)
        XCTAssertEqual(PlaceAndRitualsPolicy.activeVibe(for: cfg), .cafe)
        XCTAssertEqual(PlaceAndRitualsPolicy.pillLabel(for: cfg), "Cafe")

        StudioPlaceVibe.studio.apply(to: &cfg)
        XCTAssertEqual(PlaceAndRitualsPolicy.activeVibe(for: cfg), .studio)

        StudioPlaceVibe.walking.apply(to: &cfg)
        XCTAssertEqual(PlaceAndRitualsPolicy.activeVibe(for: cfg), .walking)

        StudioPlaceVibe.traveling.apply(to: &cfg)
        XCTAssertEqual(PlaceAndRitualsPolicy.activeVibe(for: cfg), .traveling)

        StudioPlaceVibe.home.apply(to: &cfg)
        XCTAssertEqual(PlaceAndRitualsPolicy.activeVibe(for: cfg), .home)
        XCTAssertTrue(PlaceAndRitualsPolicy.pillLabel(for: cfg).hasPrefix("Home"))

        let existing = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [
                LocalRoutineBlock(
                    id: "work_1", kind: .focus, zone: .work, vibe: .focus,
                    days: WeekdayMask.weekdays, startMin: 540, endMin: 1_020
                )
            ]
        )
        let updated = PlaceAndRitualsPolicy.updatingSleepWindow(
            in: existing, wakeMinuteOfDay: 420, sleepStartMinute: 1_320
        )
        XCTAssertEqual(updated.blocks.filter { $0.id == "work_1" }.count, 1)
        let sleep = updated.blocks.first { $0.kind == .downtime }
        XCTAssertEqual(sleep?.startMin, 1_320)
        XCTAssertEqual(sleep?.endMin, 420)
    }

    func testOnboardingFriendPreviewEntriesMatchValidSpans() throws {
        XCTAssertGreaterThanOrEqual(OnboardingFriendPreview.entries.count, 25)
        for (code, entry) in OnboardingFriendPreview.entries {
            XCTAssertFalse(entry.incomingText.isEmpty, code)
            XCTAssertFalse(entry.outgoingText.isEmpty, code)
            XCTAssertEqual(entry.incomingText.components(separatedBy: entry.incomingPhrase).count, 2, code)
            XCTAssertEqual(entry.outgoingText.components(separatedBy: entry.outgoingPhrase).count, 2, code)
        }
        let pair = try XCTUnwrap(OnboardingFriendPreview.exchange(for: .init(source: "en", target: "es")))
        XCTAssertTrue(pair.incoming.original.contains("last train"))
        XCTAssertTrue(try XCTUnwrap(pair.incoming.translation).contains("último tren"))
        XCTAssertTrue(pair.outgoing.original.contains("ten minutes"))
        XCTAssertTrue(try XCTUnwrap(pair.outgoing.translation).contains("diez minutos"))
    }
}
