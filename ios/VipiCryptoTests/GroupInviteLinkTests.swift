import XCTest
@testable import Vipi

@MainActor final class GroupInviteLinkTests: XCTestCase {
    func testSplitKeyDerivationMatchesCrossPlatformVector() {
        let token = String(repeating: "A", count: 43)
        let claim = GroupInviteLinkCrypto.claimToken(for: token)
        let claimHash = GroupInviteLinkCrypto.claimTokenHashHex(for: claim)
        XCTAssertEqual(claim, "6TPNzoGr-VTKRVxzPod4n394HCA2ICoYdtc2Cwwz6RI")
        XCTAssertEqual(claimHash, "b5a45186c898ec3b950028936de35b1126de08c039cb2a039751aea87d5b3472")
    }

    func testZeroKnowledgePreviewRoundTripAndWrongTokenRejection() throws {
        let token = try GroupInviteLinkCrypto.generateToken()
        XCTAssertEqual(token.count, 43)
        XCTAssertTrue(InvitationContinuation.isValidToken(token))

        let groupID = UUID()
        let titleKey = GroupTitleCrypto.newKey()
        let ciphertext = try GroupInviteLinkCrypto.encryptPreview(
            groupID: groupID, epoch: 4, title: "Coffee Club", titleKey: titleKey, linkToken: token)

        let opened = try XCTUnwrap(GroupInviteLinkCrypto.decryptPreview(ciphertext, linkToken: token))
        XCTAssertEqual(opened.group_id, groupID)
        XCTAssertEqual(opened.epoch, 4)
        XCTAssertEqual(opened.title, "Coffee Club")
        XCTAssertEqual(opened.title_key, titleKey)

        let wrongToken = try GroupInviteLinkCrypto.generateToken()
        XCTAssertNil(GroupInviteLinkCrypto.decryptPreview(ciphertext, linkToken: wrongToken))
    }

    func testGroupInviteContinuationParsingAndLegacyDecoding() throws {
        let token = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AbCdE"
        let httpsURL = try XCTUnwrap(InvitationContinuation.groupURL(token: token))
        XCTAssertEqual(httpsURL.absoluteString, "https://api.mambovipi.app/invite/group/\(token)")
        XCTAssertEqual(InvitationContinuation.groupToken(in: httpsURL), token)
        XCTAssertNil(InvitationContinuation.token(in: httpsURL))

        let customURL = try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/group/\(token)"))
        XCTAssertEqual(InvitationContinuation.groupToken(in: customURL), token)
        XCTAssertNil(InvitationContinuation.token(in: customURL))

        for accepted in [
            "https://api.mambovipi.app/invite/group/\(token)?x=1",
            "https://api.mambovipi.app/invite/group/\(token)#frag",
            "https://api.mambovipi.app/invite/group/\(token)/?fbclid=IwAR123"
        ] {
            XCTAssertEqual(InvitationContinuation.groupToken(in: try XCTUnwrap(URL(string: accepted))), token, accepted)
        }

        for bad in [
            "https://evil.example/invite/group/\(token)",
            "https://api.mambovipi.app/invite/group/short",
            "http://api.mambovipi.app/invite/group/\(token)",
            "https://api.mambovipi.app/invite/group/\(token)/extra"
        ] {
            XCTAssertNil(InvitationContinuation.groupToken(in: try XCTUnwrap(URL(string: bad))), bad)
        }

        // Legacy stored pending.json without `kind` decodes cleanly as `.friend`.
        let legacyJSON = """
            {"id":"11111111-2222-3333-4444-555555555555","token":"\(token)","owner":"u1"}
            """
        let decodedLegacy = try JSONDecoder().decode(InvitationContinuation.self, from: Data(legacyJSON.utf8))
        XCTAssertEqual(decodedLegacy.kind, .friend)

        let groupCont = InvitationContinuation(id: UUID(), token: token, owner: "u1", kind: .group)
        let roundTripped = try JSONDecoder().decode(
            InvitationContinuation.self, from: JSONEncoder().encode(groupCont))
        XCTAssertEqual(roundTripped, groupCont)
    }

    func testGroupInviteURLPersistsThroughOnboarding() throws {
        let key = "vipi-group-invite-test-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: key))
        defer { defaults.removePersistentDomain(forName: key) }
        let state = AppState(defaults: defaults)
        let token = try GroupInviteLinkCrypto.generateToken()
        let url = try XCTUnwrap(InvitationContinuation.groupURL(token: token))

        XCTAssertTrue(state.acceptInvitation(url))
        XCTAssertEqual(state.invitations.pending?.kind, .group)
        XCTAssertEqual(state.invitations.pending?.token, token)
        state.invitations.cancel()
        XCTAssertNil(state.invitations.pending)
    }
}
