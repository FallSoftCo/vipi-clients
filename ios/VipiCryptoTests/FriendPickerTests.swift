import Contacts
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class FriendPickerTests: XCTestCase {
    func testInvitationParserAcceptsOnlyTheExactPublicTokenRoute() throws {
        let token = String(repeating: "A", count: 42) + "_"
        let link = InvitationContinuation.prefix + token
        XCTAssertEqual(InvitationContinuation.token(in: try XCTUnwrap(URL(string: link))), token)
        for accepted in [
            link, link + "/", link + "?a=b", link + "#x",
            "co.fallsoft.vipi://invite/join/" + token
        ] {
            XCTAssertEqual(InvitationContinuation.token(in: try XCTUnwrap(URL(string: accepted))), token, accepted)
        }
        for wrong in [
            String(link.dropLast()), link + "Z",
            link.replacingOccurrences(of: "https://", with: "http://"),
            link.replacingOccurrences(of: "api.", with: "other."),
            link.replacingOccurrences(of: "join/", with: "join/%2F")
        ] {
            XCTAssertNil(InvitationContinuation.token(in: try XCTUnwrap(URL(string: wrong))), wrong)
        }
        XCTAssertNil(FriendInvitationLink.username(in: try XCTUnwrap(URL(string: link))))
        XCTAssertEqual(
            FriendInvitationLink.username(in: try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/fixture"))),
            "fixture")
    }

    func testPendingInvitationSurvivesRestartAndCannotMoveBetweenAccounts() throws {
        let dir = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: dir) }
        let inbox = InvitationInbox(folder: dir)
        try inbox.receive(String(repeating: "A", count: 43), owner: nil)
        let old = try XCTUnwrap(inbox.bind(to: "first"))
        let reopened = InvitationInbox(folder: dir)
        XCTAssertEqual(reopened.pending, old)
        XCTAssertNil(try reopened.bind(to: "second"))
        XCTAssertNil(InvitationInbox(folder: dir).pending)
        try reopened.receive(String(repeating: "B", count: 43), owner: "second")
        try reopened.discard(old)
        XCTAssertEqual(reopened.pending?.owner, "second")
        reopened.cancel()
        XCTAssertNil(InvitationInbox(folder: dir).pending)
    }

    func testClaimSavesOnlyContactAndEmptyThreadWithoutReplacingMessages() async throws {
        let account = UUID(), peer = UUID(), token = String(repeating: "a", count: 43)
        let dir = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let vault = try MessageVault(account: account, directory: dir)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: dir)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let history = try ConversationHistory(vault: vault)
        let transport = InvitationTestTransport(peer: peer, token: token)
        let session = ChatSession(
            qualificationAPI: transport, userID: "account", ready: true,
            profile: .init(id: account, username: "owner", display_name: "Owner"), vault: vault)
        let link = try await session.createInvitation()
        XCTAssertEqual(InvitationContinuation.token(in: link), token)
        let invitation = InvitationContinuation(id: UUID(), token: token, owner: "account")
        var active = true
        transport.beforeClaimReply = { active = false }
        do {
            _ = try await session.claimInvitation(invitation) { active }
            XCTFail("A stale account received the invitation")
        } catch is CancellationError {}
        XCTAssertTrue(try history.threads().isEmpty)
        XCTAssertTrue(session.contacts.isEmpty)
        transport.beforeClaimReply = nil
        let result = try await session.claimInvitation(invitation) { true }
        XCTAssertEqual(result, peer)
        XCTAssertEqual(session.contacts[peer]?.username, "inviter")
        XCTAssertEqual(try history.threads().map(\.peer), [peer])
        XCTAssertNil(try history.threads().first?.latest)
        XCTAssertTrue(try history.messages(peer: peer).isEmpty)
        let draft = UUID(), now: Int64 = 1_800_000_000_000
        try MessageJournal(vault: vault).saveDraft(
            id: draft, recipient: peer, text: "Existing draft", createdAt: now, now: now)
        _ = try await session.claimInvitation(invitation) { true }
        XCTAssertEqual(try history.messages(peer: peer).map(\.id), [draft])
        XCTAssertEqual(try history.threads().first?.latest?.id, draft)
        XCTAssertEqual(transport.paths, ["/v1/invitations"] + Array(repeating: "/v1/invitations/claim", count: 3))
    }

    func testClaimRetryExpiryAndStaleResponse() throws {
        let dir = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: dir) }
        let inbox = InvitationInbox(folder: dir)
        try inbox.receive(String(repeating: "A", count: 43), owner: "first")
        let first = try XCTUnwrap(inbox.pending)
        for status in [0, 401, 429, 503] {
            inbox.claimFailed(ServiceFailure(status: status, code: "temporary"), id: first.id)
            XCTAssertEqual(inbox.pending, first)
        }
        try inbox.receive(String(repeating: "B", count: 43), owner: "first")
        let newer = try XCTUnwrap(inbox.pending)
        let expired = ServiceFailure(status: 404, code: "invite_unavailable")
        inbox.claimFailed(expired, id: first.id)
        XCTAssertEqual(inbox.pending, newer)
        inbox.claimFailed(expired, id: newer.id)
        XCTAssertNil(InvitationInbox(folder: dir).pending)
        XCTAssertNotNil(inbox.notice)
    }

    func testSharingFallsBackOnlyForMissingHistoricalRouteOrDisabledFeature() async throws {
        let transport = InvitationTestTransport(peer: UUID(), token: String(repeating: "a", count: 43))
        let session = ChatSession(
            qualificationAPI: transport, userID: "user", ready: true,
            profile: .init(id: UUID(), username: "fixture", display_name: "Fixture"))
        for failure in [
            ServiceFailure(status: 404, code: "service_unavailable"),
            ServiceFailure(status: 503, code: "invitations_unavailable")
        ] {
            transport.creationFailure = failure
            let url = try await session.createInvitation()
            XCTAssertEqual(FriendInvitationLink.username(in: url), "fixture")
            XCTAssertTrue(FriendInvitation.message(username: "fixture", url: url).contains("/invite/fixture"))
        }
        for failure in [
            ServiceFailure(status: 0, code: "network"), ServiceFailure(status: 429, code: "limited"),
            ServiceFailure(status: 500, code: "service_unavailable"), ServiceFailure(status: 503, code: "other"),
            ServiceFailure(status: 404, code: "profile_required"),
            ServiceFailure(status: 401, code: "sign_in_required")
        ] {
            transport.creationFailure = failure
            do {
                _ = try await session.createInvitation()
                XCTFail("Unexpected fallback for \(failure.status)")
            } catch let caught as ServiceFailure { XCTAssertEqual(caught.code, failure.code) }
        }
    }

    func testDraftKeepsOnlyExplicitRecipientForItsNativeComposer() {
        let url = URL(string: InvitationContinuation.prefix + String(repeating: "a", count: 43))!
        let body = FriendInvitation.message(username: "fixture", url: url)
        let tel = "+1 202-555-0147", mail = "friend@example.invalid"
        let sms = InviteDraft.make(channel: .message, body: body, recipient: tel, canMessage: true, canMail: true)
        XCTAssertEqual(sms.channel, .message)
        XCTAssertEqual(sms.recipient, tel)
        let email = InviteDraft.make(channel: .mail, body: body, recipient: mail, canMessage: true, canMail: true)
        XCTAssertEqual(email.channel, .mail)
        XCTAssertEqual(email.recipient, mail)
        for (channel, address) in [(InviteDraft.Channel.message, tel), (.mail, mail)] {
            let share = InviteDraft.make(
                channel: channel, body: body, recipient: address, canMessage: false, canMail: false)
            XCTAssertEqual(share.channel, .share)
            XCTAssertNil(share.recipient)
            XCTAssertFalse(share.body.contains(address))
            XCTAssertTrue(share.body.contains(url.absoluteString))
        }
    }

    func testPrepareOrRemoveOwnedContactsForLimitedPicker() throws {
        #if targetEnvironment(simulator)
        let phase = ProcessInfo.processInfo.environment["VIPI_LIMITED_PICKER_FIXTURE"]
        try XCTSkipUnless(
            ["prepare", "remove"].contains(phase) && Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            "Requires the isolated native contact picker UI run")
        let store = CNContactStore()
        XCTAssertEqual(CNContactStore.authorizationStatus(for: .contacts), .authorized)
        let marker = URL.documentsDirectory.appendingPathComponent("vipi-picker-owned-fixture.json")
        let names = ["Vipi Cedar Fixture", "Vipi Maple Fixture"]
        let change = CNSaveRequest()
        if phase == "prepare" {
            XCTAssertFalse(FileManager.default.fileExists(atPath: marker.path))
            let contacts = names.enumerated().map { index, name in
                let contact = CNMutableContact()
                contact.givenName = name
                contact.emailAddresses = [
                    CNLabeledValue(label: CNLabelHome, value: "picker-\(index)@example.invalid" as NSString)
                ]
                change.add(contact, toContainerWithIdentifier: nil)
                return contact
            }
            try store.execute(change)
            try JSONEncoder().encode(contacts.map(\.identifier)).write(to: marker, options: .withoutOverwriting)
        } else {
            let ids = try JSONDecoder().decode([String].self, from: Data(contentsOf: marker))
            for (index, id) in ids.enumerated() {
                let contact = try store.unifiedContact(
                    withIdentifier: id, keysToFetch: [CNContactGivenNameKey as CNKeyDescriptor])
                let owned = try XCTUnwrap(
                    contact.givenName == names[index] ? contact.mutableCopy() as? CNMutableContact : nil)
                change.delete(owned)
            }
            try store.execute(change)
            try FileManager.default.removeItem(at: marker)
        }
        #else
        throw XCTSkip("Owned fixture requires an isolated simulator")
        #endif
    }

    func testLimitedAndDeniedContactAccessOnOwnedSimulator() async throws {
        #if targetEnvironment(simulator)
        let env = ProcessInfo.processInfo.environment
        try XCTSkipUnless(
            env["VIPI_CONTACTS_ACCESS"] != nil && Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            "Requires an explicit OS permission state on an isolated QA simulator")
        let expected = try XCTUnwrap(
            ["limited": CNAuthorizationStatus.limited, "denied": .denied][env["VIPI_CONTACTS_ACCESS"] ?? ""])
        XCTAssertEqual(Bundle.main.bundleIdentifier, "co.fallsoft.vipi.uxqa")
        XCTAssertEqual(CNContactStore.authorizationStatus(for: .contacts), expected)
        let session = PhoneInviteContacts()
        session.enabled = true
        session.refresh()
        while session.loading { try await Task.sleep(for: .milliseconds(20)) }
        XCTAssertEqual(session.status, expected)
        if expected == .denied {
            XCTAssertTrue(session.targets.isEmpty)
            let read = try await PhoneInviteContacts.readTargets()
            XCTAssertTrue(read.isEmpty)
        }
        #else
        throw XCTSkip("Synthetic address book test is simulator-only")
        #endif
    }

    func testGrantedDeviceContactsAndClearingOnOwnedSimulator() async throws {
        #if targetEnvironment(simulator)
        let environment = ProcessInfo.processInfo.environment
        try XCTSkipUnless(
            environment["VIPI_SYNTHETIC_CONTACTS"] == "1" && Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            "Requires the isolated Vipi QA simulator with explicit synthetic contacts permission")
        let store = CNContactStore()
        XCTAssertEqual(CNContactStore.authorizationStatus(for: .contacts), .authorized)
        let contact = CNMutableContact()
        contact.givenName = "VipiQA" + UUID().uuidString.prefix(8)
        contact.familyName = "Invitation"
        contact.phoneNumbers = [
            CNLabeledValue(label: CNLabelPhoneNumberMobile, value: CNPhoneNumber(stringValue: "+1 202-555-0147"))
        ]
        contact.emailAddresses = [CNLabeledValue(label: CNLabelHome, value: "invite@example.invalid")]
        let add = CNSaveRequest()
        add.add(contact, toContainerWithIdentifier: nil)
        try store.execute(add)
        defer {
            let remove = CNSaveRequest()
            remove.delete(contact)
            XCTAssertNoThrow(try store.execute(remove))
        }

        let session = PhoneInviteContacts()
        XCTAssertTrue(session.targets.isEmpty)
        session.enabled = true
        session.refresh()
        let deadline = ContinuousClock.now.advanced(by: .seconds(8))
        while !session.targets.contains(where: { $0.name.contains(contact.givenName) })
            && ContinuousClock.now < deadline
        {
            try await Task.sleep(for: .milliseconds(50))
        }
        let matches = session.targets.filter { $0.matches(contact.givenName) }
        XCTAssertEqual(matches.count, 2)
        let number = try XCTUnwrap(matches.first(where: { $0.channel == .message }))
        let current = try await PhoneInviteContacts.readTargets(contactID: number.contactID)
        XCTAssertEqual(Set(current.map(\.id)), Set(matches.map(\.id)))
        XCTAssertTrue(number.matches("2025550147"))
        XCTAssertFalse(number.matches("unknown@example.invalid"))
        let email = try XCTUnwrap(matches.first(where: { $0.channel == .mail }))
        XCTAssertTrue(email.matches("INVITE@EXAMPLE"))
        XCTAssertEqual(email.address, "invite@example.invalid")
        session.clear()
        XCTAssertTrue(session.targets.isEmpty)
        #else
        throw XCTSkip("Synthetic address book test is simulator-only")
        #endif
    }
}

@MainActor private final class InvitationTestTransport: ChatTransport {
    let peer: UUID
    let token: String
    var paths: [String] = []
    var creationFailure: ServiceFailure?
    var beforeClaimReply: (() -> Void)?
    init(peer: UUID, token: String) {
        self.peer = peer
        self.token = token
    }
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?,
        query: [String: String], as type: T.Type
    ) async throws -> T {
        paths.append(path)
        XCTAssertEqual(method, "POST")
        XCTAssertNil(device)
        let json: [String: Any]
        switch path {
        case "/v1/invitations":
            if let creationFailure { throw creationFailure }
            XCTAssertNil(body)
            json = ["url": InvitationContinuation.prefix + token, "expires_at": "2026-12-29T00:00:00Z"]
        case "/v1/invitations/claim":
            beforeClaimReply?()
            XCTAssertEqual(try JSONDecoder().decode([String: String].self, from: XCTUnwrap(body)), ["token": token])
            json = ["inviter": ["id": peer.uuidString, "username": "inviter", "display_name": "Inviter"]]
        default:
            XCTFail("Unexpected transport method")
            throw CancellationError()
        }
        return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: json))
    }
}
