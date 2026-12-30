import Foundation
import os
import VipiCore
import XCTest

@testable import Vipi

final class Rc6GuestChatTests: XCTestCase {
    private final class StubURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: ((URLRequest) throws -> (HTTPURLResponse, Data))?
        private static let lock = NSLock()

        static func setHandler(_ next: ((URLRequest) throws -> (HTTPURLResponse, Data))?) {
            lock.withLock { handler = next }
        }

        private static func currentHandler() -> ((URLRequest) throws -> (HTTPURLResponse, Data))? {
            lock.withLock { handler }
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            guard let handler = Self.currentHandler() else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (response, data) = try handler(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }

        override func stopLoading() {}
    }

    private final class InMemoryKeychain: @unchecked Sendable {
        private let lock = NSLock()
        private var store: [String: Data] = [:]

        func read(_ account: String) -> Data? {
            lock.withLock { store[account] }
        }

        func save(_ data: Data, _ account: String) {
            lock.withLock { store[account] = data }
        }

        func delete(_ account: String) {
            lock.withLock { store.removeValue(forKey: account) }
        }
    }

    private func makeHTTPResponse(url: URL, status: Int) -> HTTPURLResponse {
        HTTPURLResponse(
            url: url,
            statusCode: status,
            httpVersion: "HTTP/1.1",
            headerFields: ["Content-Type": "application/json"]
        )!
    }

    private func makeBodyData(from request: URLRequest) -> Data {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count > 0 { data.append(buffer, count: count) } else { break }
        }
        return data
    }

    private func makeTempDir() -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rc6-guest-" + UUID().uuidString)
        addTeardownBlock {
            try? FileManager.default.removeItem(at: dir)
        }
        return dir
    }

    private func makeGuestRecord(
        userID: UUID = UUID(),
        origin: GuestOrigin = .organic,
        peerID: UUID = UUID(),
        peerUsername: String = GuestProtocol.defaultPeerUsername,
        outboundCount: Int = 0,
        outboundCap: Int = GuestProtocol.outboundMessageCap,
        expiresAtISO: String = "2099-01-01T00:00:00+00:00",
        token: String = "guest-jwt-token-fixture"
    ) throws -> GuestSessionRecord {
        let device = try DeviceCredential.generate()
        return try GuestSessionRecord(
            userID: userID,
            username: "g_0123456789abcdef",
            displayName: "Guest",
            deviceID: device.id,
            deviceSecret: device.secret,
            origin: origin,
            allowedPeerID: peerID,
            allowedPeerUsername: peerUsername,
            allowedPeerDisplayName: peerUsername == "rjuniyer" ? "Arjun" : "Friend",
            outboundCount: outboundCount,
            outboundCap: outboundCap,
            expiresAtISO: expiresAtISO,
            accessToken: token,
            accessExpiresAtISO: "2099-01-01T01:00:00+00:00"
        )
    }

    private func createSessionJSON(record: GuestSessionRecord) throws -> Data {
        try JSONSerialization.data(withJSONObject: [
            "access_token": record.accessToken,
            "expires_at": record.accessExpiresAtISO,
            "id": record.userID.uuidString.lowercased(),
            "device_id": record.deviceID.uuidString.lowercased(),
            "username": record.username,
            "display_name": record.displayName,
            "is_guest": true,
            "guest_origin": record.origin.rawValue,
            "guest_allowed_peer_id": record.allowedPeerID.uuidString.lowercased(),
            "guest_outbound_count": record.outboundCount,
            "guest_outbound_cap": record.outboundCap,
            "guest_expires_at": record.expiresAtISO,
            "peer": [
                "id": record.allowedPeerID.uuidString.lowercased(),
                "username": record.allowedPeerUsername,
                "display_name": record.allowedPeerDisplayName
            ]
        ])
    }

    override func tearDown() {
        StubURLProtocol.setHandler(nil)
        super.tearDown()
    }

    func testGuestProtocolMatchesCanonicalVectorsAndErrorCopy() throws {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "guest-vectors-v1", withExtension: "json"),
            "guest-vectors-v1.json must be bundled in VipiCryptoTests resources"
        )
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        XCTAssertEqual(root["version"] as? Int, GuestProtocol.version)
        XCTAssertEqual(root["advance_trigger"] as? String, GuestProtocol.advanceTrigger)
        XCTAssertEqual(root["guest_outbound_message_cap"] as? Int, GuestProtocol.outboundMessageCap)
        XCTAssertEqual(root["guest_ttl_hours"] as? Int, GuestProtocol.ttlHours)
        XCTAssertEqual(root["guest_jwt_ttl_seconds"] as? Int, GuestProtocol.jwtTTLSeconds)
        XCTAssertEqual(root["guest_max_ciphertext_bytes"] as? Int, GuestProtocol.maxCiphertextBytes)
        XCTAssertEqual(root["guest_default_peer_username"] as? String, GuestProtocol.defaultPeerUsername)
        XCTAssertEqual(root["authority"] as? String, GuestProtocol.authority)
        XCTAssertEqual(root["issuer"] as? String, GuestProtocol.issuer)
        XCTAssertEqual(root["subject_prefix"] as? String, GuestProtocol.subjectPrefix)
        XCTAssertEqual(root["username_prefix"] as? String, GuestProtocol.usernamePrefix)
        XCTAssertEqual(Set(root["origins"] as? [String] ?? []), GuestProtocol.origins)
        XCTAssertEqual(Set(root["attestation_modes"] as? [String] ?? []), GuestProtocol.attestationModes)

        let endpoints = try XCTUnwrap(root["endpoints"] as? [String: [String: Any]])
        XCTAssertEqual(endpoints["create_session"]?["path"] as? String, GuestProtocol.createSessionPath)
        XCTAssertEqual(endpoints["create_session"]?["status"] as? Int, GuestProtocol.createSessionStatus)
        XCTAssertEqual(endpoints["create_session"]?["draft_status"] as? Int, GuestProtocol.createSessionDraftStatus)
        XCTAssertEqual(endpoints["refresh_session"]?["path"] as? String, GuestProtocol.refreshSessionPath)
        XCTAssertEqual(endpoints["refresh_session"]?["status"] as? Int, GuestProtocol.refreshSessionStatus)
        XCTAssertEqual(endpoints["claim_account"]?["path"] as? String, GuestProtocol.claimAccountPath)
        XCTAssertEqual(endpoints["claim_account"]?["status"] as? Int, GuestProtocol.claimAccountStatus)

        let meFields = try XCTUnwrap(root["me_fields"] as? [String: [String]])
        XCTAssertEqual(Set(meFields["always"] ?? []), GuestProtocol.meFieldsAlways)
        XCTAssertEqual(Set(meFields["when_guest"] ?? []), GuestProtocol.meFieldsWhenGuest)
        XCTAssertEqual(Set(root["claim_response_fields"] as? [String] ?? []), GuestProtocol.claimResponseFields)

        let vectorCodes = Set(root["error_codes"] as? [String] ?? [])
        XCTAssertEqual(vectorCodes, GuestProtocol.errorCodes)
        for code in vectorCodes {
            let descriptor = VipiErrorCopy.descriptor(code: code)
            XCTAssertNotNil(descriptor, "Missing VipiErrorCopy mapping for guest vector code \(code)")
            XCTAssertFalse(descriptor?.key.contains(code) ?? true, "Raw code leaked for \(code)")
        }
    }

    @MainActor func testAccountTierAndIdentityAuthorityStaySeparateFromGuestMode() throws {
        let suiteName = "rc6-guest-defaults-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock { defaults.removePersistentDomain(forName: suiteName) }

        let state = AppState(defaults: defaults)
        state.continueWithoutAccount()
        XCTAssertTrue(state.guestMode)

        let record = try makeGuestRecord()
        XCTAssertEqual(AccountTier.resolve(sessionUserID: nil, guestRecord: record), .signedOutPreview)
        XCTAssertTrue(AccountTier.resolve(sessionUserID: record.subject, guestRecord: record).isGuest)
        XCTAssertEqual(
            AccountTier.resolve(sessionUserID: "user_full123", guestRecord: record),
            .full(userID: "user_full123")
        )
        XCTAssertThrowsError(try IdentityAuthority.configured(GuestProtocol.authority))
        XCTAssertTrue(state.guestMode, "Legacy signed-out guestMode flag must not be overloaded or mutated")
    }

    @MainActor func testInviteVsOrganicRoutingNeverRedirectsFailedInvitesOrGroups() async throws {
        let keychain = InMemoryKeychain()
        var requestBodies: [[String: Any]] = []
        let inviterID = UUID()
        var nextStatus = 202
        var nextPayload: [String: Any] = ["status": "awaiting_inviter"]

        StubURLProtocol.setHandler { request in
            if request.url?.path == GuestAttestationProtocol.challengePath {
                let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_not_configured"])
                return (self.makeHTTPResponse(url: request.url!, status: 503), data)
            }
            let body = self.makeBodyData(from: request)
            if let json = try? JSONSerialization.jsonObject(with: body) as? [String: Any] {
                requestBodies.append(json)
            }
            let data = try JSONSerialization.data(withJSONObject: nextPayload)
            return (self.makeHTTPResponse(url: request.url!, status: nextStatus), data)
        }

        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self]),
            qualificationGuestVaultDirectory: makeTempDir()
        )

        // Group invite: never starts guest session, never hits network, never redirects to @rjuniyer.
        let groupInvite = InvitationContinuation(id: UUID(), token: "grp_tok", owner: nil, kind: .group)
        let groupOutcome = await auth.startGuestSession(pendingInvitation: groupInvite, invitationUsername: nil)
        guard case .groupRequiresFullSignIn = groupOutcome else {
            return XCTFail("Expected groupRequiresFullSignIn, got \(groupOutcome)")
        }
        XCTAssertEqual(requestBodies.count, 0)
        XCTAssertEqual(auth.guestFlowState, .groupRequiresSignIn)
        XCTAssertNil(auth.guestSession)

        // Draft friend invite (202 awaiting_inviter): stays calm, no redirect, no guest session.
        let friendInvite = InvitationContinuation(id: UUID(), token: "fr_tok", owner: nil, kind: .friend)
        let awaitingOutcome = await auth.startGuestSession(pendingInvitation: friendInvite, invitationUsername: nil)
        guard case .awaitingInviter = awaitingOutcome else {
            return XCTFail("Expected awaitingInviter, got \(awaitingOutcome)")
        }
        XCTAssertEqual(requestBodies.last?["invite_token"] as? String, "fr_tok")
        XCTAssertEqual(auth.guestFlowState, .awaitingInviter(token: "fr_tok"))
        XCTAssertNil(auth.guestSession)

        // Unavailable invite (404 invite_unavailable): never redirects to @rjuniyer.
        nextStatus = 404
        nextPayload = ["error": "invite_unavailable"]
        let unavailableOutcome = await auth.startGuestSession(pendingInvitation: friendInvite, invitationUsername: nil)
        guard case .inviteUnavailable("invite_unavailable") = unavailableOutcome else {
            return XCTFail("Expected inviteUnavailable, got \(unavailableOutcome)")
        }
        XCTAssertEqual(auth.guestFlowState, .inviteUnavailable(code: "invite_unavailable"))
        XCTAssertNil(auth.guestSession)
        XCTAssertNil(auth.session)

        // Legacy username invite (404 person_not_found): never redirects to @rjuniyer.
        nextStatus = 404
        nextPayload = ["error": "person_not_found"]
        let missingUserOutcome = await auth.startGuestSession(pendingInvitation: nil, invitationUsername: "ghostuser")
        guard case .inviteUnavailable("person_not_found") = missingUserOutcome else {
            return XCTFail("Expected inviteUnavailable(person_not_found), got \(missingUserOutcome)")
        }
        XCTAssertEqual(requestBodies.last?["invite_username"] as? String, "ghostuser")
        XCTAssertNil(auth.guestSession)

        // Active friend invite (201): opens inviter chat directly (not @rjuniyer).
        let expectedGuestID = UUID()
        StubURLProtocol.setHandler { request in
            if request.url?.path == GuestAttestationProtocol.challengePath {
                let data = try JSONSerialization.data(withJSONObject: ["error": "attestation_not_configured"])
                return (self.makeHTTPResponse(url: request.url!, status: 503), data)
            }
            let body = try JSONSerialization.jsonObject(with: self.makeBodyData(from: request)) as! [String: Any]
            let devID = UUID(uuidString: body["device_id"] as! String)!
            let secret = body["device_secret"] as! String
            let record = try GuestSessionRecord(
                userID: expectedGuestID,
                username: "g_abcdef0123456789",
                deviceID: devID,
                deviceSecret: secret,
                origin: .invite,
                allowedPeerID: inviterID,
                allowedPeerUsername: "maya",
                allowedPeerDisplayName: "Maya",
                outboundCount: 0,
                outboundCap: 4,
                expiresAtISO: "2099-01-01T00:00:00+00:00",
                accessToken: "guest-tok-invite",
                accessExpiresAtISO: "2099-01-01T01:00:00+00:00"
            )
            return (self.makeHTTPResponse(url: request.url!, status: 201), try self.createSessionJSON(record: record))
        }
        let startedOutcome = await auth.startGuestSession(pendingInvitation: friendInvite, invitationUsername: nil)
        guard case .started(let record, let peer) = startedOutcome else {
            return XCTFail("Expected started, got \(startedOutcome)")
        }
        XCTAssertEqual(record.origin, .invite)
        XCTAssertEqual(peer.id, inviterID)
        XCTAssertEqual(peer.username, "maya")
        XCTAssertTrue(auth.isGuest)
        XCTAssertEqual(auth.pendingGuestOpenPeerID, inviterID)
    }

    @MainActor func testGuestVaultSeedingAbortsInBackgroundAndInPlaceClaimPreservesUUIDAndDevice() async throws {
        let vaultRoot = makeTempDir()
        let guestID = UUID()
        let inviterID = UUID()
        let record = try makeGuestRecord(userID: guestID, origin: .invite, peerID: inviterID, peerUsername: "maya")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + guestID.uuidString.lowercased()) }

        // Background gate prevents shared-container vault access (`0xdead10cc` invariant).
        let bgGate = VaultBackgroundGate()
        bgGate.isInBackground = true
        do {
            try await GuestVaultStore.seedGuestVault(
                record: record,
                peerProfile: record.peerProfile,
                directory: vaultRoot,
                backgroundGate: bgGate
            )
            XCTFail("Expected CancellationError when backgrounded")
        } catch is CancellationError {}

        // Foreground seeding succeeds and persists real device credentials + guest metadata + peer thread.
        bgGate.isInBackground = false
        try await GuestVaultStore.seedGuestVault(
            record: record,
            peerProfile: record.peerProfile,
            directory: vaultRoot,
            backgroundGate: bgGate
        )
        let vault = try MessageVault(account: guestID, directory: vaultRoot)
        defer { try? vault.close() }
        let savedDevice = try DeviceCredential.registered(vault: vault)
        XCTAssertEqual(savedDevice.id, record.deviceID)
        XCTAssertEqual(savedDevice.secret, record.deviceSecret)
        let meta = await GuestVaultStore.readGuestMetadataAsync(
            vault: vault,
            runner: VaultWorkRunner(),
            backgroundGate: VaultBackgroundGate()
        )
        XCTAssertEqual(meta?.origin, .invite)
        XCTAssertEqual(meta?.allowedPeerID, inviterID)

        // Claim in place preserves UUID & device, deletes guest-session, enables push, sets promptAddDeveloper.
        let keychain = InMemoryKeychain()
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")
        keychain.save(try JSONEncoder().encode(record.ownProfile), "profile-" + record.subject)

        StubURLProtocol.setHandler { request in
            XCTAssertEqual(request.url?.path, GuestProtocol.claimAccountPath)
            XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer \(record.accessToken)")
            XCTAssertEqual(
                request.value(forHTTPHeaderField: "X-Vipi-Device-ID"),
                record.deviceID.uuidString.lowercased()
            )
            let data = try JSONSerialization.data(withJSONObject: [
                "id": guestID.uuidString.lowercased(),
                "username": "saved_user",
                "display_name": "Saved User",
                "is_guest": false,
                "prompt_add_developer": true,
                "claimed_in_place": true
            ])
            return (self.makeHTTPResponse(url: request.url!, status: 200), data)
        }

        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )
        let workOSCandidate = VipiSession(
            userID: "user_claimed_123",
            accessToken: "workos-access-tok",
            refreshToken: "workos-refresh-tok",
            authority: .vipiProduction
        )
        let outcome = await auth.claimGuest(with: workOSCandidate, displayName: "Saved User", username: "saved_user")
        guard case .claimed(let result, _) = outcome else {
            return XCTFail("Expected claimed outcome, got \(outcome)")
        }
        XCTAssertEqual(result.id, guestID)
        XCTAssertTrue(result.claimedInPlace)
        XCTAssertTrue(result.promptAddDeveloper)
        XCTAssertFalse(auth.isGuest)
        XCTAssertNil(auth.guestSession)
        XCTAssertNil(keychain.read(GuestProtocol.keychainAccount))
        XCTAssertNil(keychain.read("profile-" + record.subject))
        XCTAssertTrue(auth.postClaimPromptAddDeveloper)
        XCTAssertTrue(auth.postClaimPushRegistrationPending)
        XCTAssertEqual(auth.postClaimOpenPeerID, inviterID)

        let savedFullProfile = try JSONDecoder().decode(
            ChatProfile.self,
            from: try XCTUnwrap(keychain.read("profile-user_claimed_123"))
        )
        XCTAssertEqual(savedFullProfile.id, guestID)

        // AppState preserves pendingNotificationPreviews on in-place claim.
        let suiteName = "rc6-guest-claim-state-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock { defaults.removePersistentDomain(forName: suiteName) }
        let appState = AppState(defaults: defaults)
        appState.pendingNotificationPreviews = true
        appState.handleAuthSessionTransition(
            previous: record.subject,
            value: "user_claimed_123",
            pendingProtectedDataReload: false,
            isInPlaceGuestClaim: auth.consumeInPlaceGuestClaimFlag()
        )
        XCTAssertEqual(appState.pendingNotificationPreviews, true)
        XCTAssertTrue(appState.isAuthenticated)
    }

    @MainActor func testFourMessageCapAndTextOnlyAndPeerAllowlist() async throws {
        let vaultRoot = makeTempDir()
        let guestID = UUID()
        let peerID = UUID()
        let otherPeerID = UUID()
        addTeardownBlock { KeychainStore.delete(account: "messages-" + guestID.uuidString.lowercased()) }
        let record = try makeGuestRecord(userID: guestID, origin: .organic, peerID: peerID)
        try await GuestVaultStore.seedGuestVault(
            record: record,
            peerProfile: record.peerProfile,
            directory: vaultRoot
        )
        let vault = try MessageVault(account: guestID, directory: vaultRoot)
        let core = try MessagingCore(vault: vault)
        let history = try ConversationHistory(vault: vault)
        var capHits = 0
        final class NoopTransport: ChatTransport {
            func request<T: Decodable>(
                _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
                as type: T.Type
            ) async throws -> T {
                throw ServiceFailure(status: 403, code: "guest_cap_reached")
            }
        }
        let chat = ChatSession(
            qualificationAPI: NoopTransport(),
            userID: record.subject,
            ready: true,
            profile: record.ownProfile,
            vault: vault
        )
        chat.core = core
        chat.history = history
        chat.configureGuestSession(record)
        chat.onGuestCapReached = { _ in capHits += 1 }
        defer { try? chat.close() }

        // Wrong peer rejected.
        XCTAssertThrowsError(try chat.send("Hi", peer: otherPeerID)) { error in
            XCTAssertEqual((error as? ServiceFailure)?.code, "guest_peer_not_allowed")
        }
        // Photos/voice rejected for guest.
        XCTAssertFalse(chat.canViewPhoto(peer: peerID))

        // Send 1..4 real outgoing drafts; 4th triggers cap reached.
        for idx in 1...4 {
            _ = try chat.send("Message \(idx)", peer: peerID)
            XCTAssertEqual(chat.guestOutboundCount, idx)
            if idx < 4 {
                XCTAssertFalse(chat.guestCapReached)
            } else {
                XCTAssertTrue(chat.guestCapReached)
            }
        }
        XCTAssertGreaterThanOrEqual(capHits, 1)

        // 5th send is blocked by cap == 4.
        XCTAssertThrowsError(try chat.send("Message 5", peer: peerID)) { error in
            XCTAssertEqual((error as? ServiceFailure)?.code, "guest_cap_reached")
        }

        // Background gate aborts async count query (`0xdead10cc` invariant).
        let bgGate = VaultBackgroundGate()
        bgGate.isInBackground = true
        let bgCount = await GuestVaultStore.countNonFailedOutgoingMessagesAsync(
            vault: vault,
            peer: peerID,
            runner: VaultWorkRunner(),
            backgroundGate: bgGate
        )
        XCTAssertNil(bgCount)

        // Server 403 guest_cap_reached is terminal (non-transient).
        let capError = ServiceFailure(status: 403, code: "guest_cap_reached")
        XCTAssertEqual(ChatSession.terminalSendState(capError), "failed")
        XCTAssertFalse(ChatSession.isTransientSyncError(capError))
    }

    @MainActor func testCollisionBothPathsPreserveGuestOrEraseOnSwitch() async throws {
        let keychain = InMemoryKeychain()
        let guestID = UUID()
        let peerID = UUID()
        let record = try makeGuestRecord(userID: guestID, origin: .invite, peerID: peerID, peerUsername: "maya")
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")

        StubURLProtocol.setHandler { request in
            let data = try JSONSerialization.data(withJSONObject: ["error": "account_already_exists"])
            return (self.makeHTTPResponse(url: request.url!, status: 409), data)
        }

        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )
        var launchedURL: URL?
        auth.qualificationSignInLaunch = { launchedURL = $0 }

        let existing = VipiSession(
            userID: "user_existing_999",
            accessToken: "workos-existing",
            refreshToken: "refresh-existing",
            authority: .vipiProduction
        )
        let outcome = await auth.claimGuest(with: existing)
        guard case .alreadyExists = outcome else {
            return XCTFail("Expected alreadyExists, got \(outcome)")
        }
        XCTAssertNotNil(auth.pendingGuestClaimCollision)
        XCTAssertTrue(auth.isGuest)

        // Direct URL helper strips login_hint and enforces max_age=0.
        let withHint = URL(string: "https://api.workos.com/authorize?login_hint=alice@example.com&state=abc")!
        let cleaned = try signInAuthorizationURL(
            withHint,
            provider: .email,
            reauthenticate: false,
            clearLoginHint: true
        )
        let cleanedItems = URLComponents(url: cleaned, resolvingAgainstBaseURL: false)?.queryItems ?? []
        XCTAssertNil(cleanedItems.first(where: { $0.name == "login_hint" }))
        XCTAssertEqual(cleanedItems.first(where: { $0.name == "max_age" })?.value, "0")

        // Path 1: "Use another email" retains guest session & opens auth with max_age=0 and NO login_hint.
        auth.resolveCollisionUseAnotherEmail(provider: .email, launchBrowser: true)
        XCTAssertNil(auth.pendingGuestClaimCollision)
        XCTAssertTrue(auth.isGuest)
        XCTAssertNotNil(keychain.read(GuestProtocol.keychainAccount))
        let items = URLComponents(url: try XCTUnwrap(launchedURL), resolvingAgainstBaseURL: false)?.queryItems ?? []
        XCTAssertNil(items.first(where: { $0.name == "login_hint" }))
        XCTAssertEqual(items.first(where: { $0.name == "max_age" })?.value, "0")

        // Path 2: "Sign in to existing account" erases guest session & local vault, commits existing account.
        _ = await auth.claimGuest(with: existing)
        var erasedAccount: UUID?
        let switched = await auth.resolveCollisionSignInToExisting(
            closeChat: {},
            eraseLocalVault: { deletion in erasedAccount = deletion.account }
        )
        XCTAssertTrue(switched)
        XCTAssertEqual(erasedAccount, guestID)
        XCTAssertFalse(auth.isGuest)
        XCTAssertNil(auth.guestSession)
        XCTAssertNil(keychain.read(GuestProtocol.keychainAccount))
        XCTAssertEqual(auth.session?.userID, "user_existing_999")
    }

    @MainActor func testCollisionSignInToExistingSurvivesImmediateSheetDismissal() async throws {
        let keychain = InMemoryKeychain()
        let guestID = UUID()
        let peerID = UUID()
        let record = try makeGuestRecord(userID: guestID, origin: .invite, peerID: peerID, peerUsername: "maya")
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")

        StubURLProtocol.setHandler { request in
            let data = try JSONSerialization.data(withJSONObject: ["error": "account_already_exists"])
            return (self.makeHTTPResponse(url: request.url!, status: 409), data)
        }
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )
        let existing = VipiSession(
            userID: "user_existing_after_dismiss",
            accessToken: "workos-existing-2",
            refreshToken: "refresh-existing-2",
            authority: .vipiProduction
        )
        _ = await auth.claimGuest(with: existing)
        let captured = try XCTUnwrap(auth.pendingGuestClaimCollision)

        // Simulate SwiftUI `.sheet(item:)` setter clearing `pendingGuestClaimCollision = nil`
        // synchronously on `dismiss()` BEFORE the async resolution Task executes.
        auth.setPendingGuestClaimCollision(nil)
        XCTAssertNil(auth.pendingGuestClaimCollision)

        var erasedAccount: UUID?
        let switched = await auth.resolveCollisionSignInToExisting(
            collision: captured,
            closeChat: {},
            eraseLocalVault: { deletion in erasedAccount = deletion.account }
        )
        XCTAssertTrue(switched)
        XCTAssertEqual(erasedAccount, guestID)
        XCTAssertFalse(auth.isGuest)
        XCTAssertNil(auth.guestSession)
        XCTAssertEqual(auth.session?.userID, "user_existing_after_dismiss")
    }

    @MainActor func testPushRegistrationSkippedWhileGuestAndEnabledPostClaim() async throws {
        var httpPaths: [String] = []
        StubURLProtocol.setHandler { request in
            httpPaths.append("\(request.httpMethod ?? "") \(request.url?.path ?? "")")
            let data = Data("{}".utf8)
            return (self.makeHTTPResponse(url: request.url!, status: 200), data)
        }
        let keychain = InMemoryKeychain()
        let record = try makeGuestRecord()
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) }
        )
        let client = try ServiceClient(
            authentication: auth,
            userID: record.subject,
            protocolClasses: [StubURLProtocol.self]
        )
        let vaultRoot = makeTempDir()
        addTeardownBlock { KeychainStore.delete(account: "messages-" + record.userID.uuidString.lowercased()) }
        let vault = try MessageVault(account: record.userID, directory: vaultRoot)
        let core = try MessagingCore(vault: vault)
        let chat = ChatSession(
            qualificationAPI: client,
            userID: record.subject,
            ready: true,
            profile: record.ownProfile,
            vault: vault
        )
        chat.core = core
        chat.configureGuestSession(record)
        defer { try? chat.close() }

        // Direct calls while guest send ZERO requests.
        try await chat.registerPush(token: "deadbeef", environment: "sandbox")
        try await chat.registerVoipPush(token: "cafebabe", environment: "sandbox")
        let push = PushNotifications(
            notificationSettingsProvider: { NotificationSettingsSnapshot(authorizationStatus: .authorized) },
            registerRemoteNotificationsHandler: {},
            pushEnvironmentProvider: { "development" }
        )
        await push.attach(chat)
        push.receivedToken(Data([0xDE, 0xAD, 0xBE, 0xEF]))
        await push.publish()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertTrue(httpPaths.isEmpty, "Push must never register while guest: \(httpPaths)")

        let voipBridge = PushKitBridge(
            pushEnvironmentProvider: { "development" }
        )
        await voipBridge.attach(chat, allowRegistration: true)
        voipBridge.receivedVoipToken(String(repeating: "ab", count: 32))
        await voipBridge.publishIfReady()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertTrue(httpPaths.isEmpty, "VoIP push must never register while guest: \(httpPaths)")
        voipBridge.detach()
        push.detach()

        // Post-claim: flipping isGuestAccount = false re-enables PUT /v1/devices/push.
        chat.configureGuestSession(nil)
        try await chat.registerPush(token: "deadbeef", environment: "sandbox")
        XCTAssertEqual(httpPaths, ["PUT /v1/devices/push"])
    }

    @MainActor func testGuestExpiredNonLoopingAndWS4401Vs4403AndAccountDeleted() async throws {
        // 1. ServiceClient never retry-refreshes on 401 guest_expired.
        var httpCalls = 0
        StubURLProtocol.setHandler { request in
            httpCalls += 1
            let data = try JSONSerialization.data(withJSONObject: ["error": "guest_expired"])
            return (self.makeHTTPResponse(url: request.url!, status: 401), data)
        }
        let keychain = InMemoryKeychain()
        let record = try makeGuestRecord()
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )
        let client = try ServiceClient(
            authentication: auth,
            userID: record.subject,
            protocolClasses: [StubURLProtocol.self]
        )
        do {
            let _: ChatProfile = try await client.request("GET", "/v1/me")
            XCTFail("Expected guest_expired")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.status, 401)
            XCTAssertEqual(failure.code, "guest_expired")
        }
        XCTAssertEqual(httpCalls, 1)

        // 2. Refresh returning 401 guest_expired marks expired with zero looping.
        do {
            _ = try await auth.performSingleFlightRefresh(userID: record.subject)
            XCTFail("Expected SessionFailure.guestExpired")
        } catch let err as AuthenticationManager.SessionFailure {
            XCTAssertEqual(err, .guestExpired)
        }
        XCTAssertEqual(auth.guestFlowState, .expired)
        XCTAssertTrue(auth.lastRefreshBlockedBySignIn)

        // 3. ForegroundEvents: 4401 refreshes token without calling verifyAuthorizationEnded; 4403 verifies revocation.
        final class TestSocket: ForegroundEventSocket {
            var failureCode: Int
            var refreshes = 0
            var refreshError: Error?
            init(failureCode: Int, refreshError: Error? = nil) {
                self.failureCode = failureCode
                self.refreshError = refreshError
            }
            func receiveHint() async throws { throw URLError(.networkConnectionLost) }
            func refreshAuthorization() async throws {
                refreshes += 1
                if let refreshError { throw refreshError }
            }
            func close() {}
        }
        var verify4401Called = false
        var ended4401 = 0
        let s4401 = TestSocket(failureCode: 4401, refreshError: ServiceFailure(status: 401, code: "guest_expired"))
        let events4401 = ForegroundEvents(
            connect: { s4401 },
            hint: {},
            authorizationEnded: { ended4401 += 1 },
            verifyAuthorizationEnded: {
                verify4401Called = true
                return true
            },
            sleep: { _ in },
            jitter: { 0 }
        )
        events4401.start()
        for _ in 0..<100 where !events4401.blocked { try await Task.sleep(for: .milliseconds(10)) }
        XCTAssertTrue(events4401.blocked)
        XCTAssertEqual(s4401.refreshes, 1)
        XCTAssertFalse(verify4401Called)
        XCTAssertEqual(ended4401, 1)

        var verify4403Called = false
        let s4403 = TestSocket(failureCode: 4403)
        let events4403 = ForegroundEvents(
            connect: { s4403 },
            hint: {},
            verifyAuthorizationEnded: {
                verify4403Called = true
                return true
            },
            sleep: { _ in },
            jitter: { 0 }
        )
        events4403.start()
        for _ in 0..<100 where !events4403.blocked { try await Task.sleep(for: .milliseconds(10)) }
        XCTAssertTrue(events4403.blocked)
        XCTAssertTrue(verify4403Called)
        XCTAssertEqual(s4403.refreshes, 0)

        // 4. signOutLocally wipes guest-session and resets guest flow state cleanly.
        auth.signOutLocally()
        XCTAssertFalse(auth.isGuest)
        XCTAssertNil(auth.guestSession)
        XCTAssertNil(keychain.read(GuestProtocol.keychainAccount))
        XCTAssertEqual(auth.guestFlowState, .idle)
    }

    private func makeTestJWT(expEpochSeconds: Int) throws -> String {
        func b64url(_ data: Data) -> String {
            data.base64EncodedString()
                .replacingOccurrences(of: "+", with: "-")
                .replacingOccurrences(of: "/", with: "_")
                .replacingOccurrences(of: "=", with: "")
        }
        let header = try JSONSerialization.data(withJSONObject: ["alg": "HS256", "typ": "JWT"])
        let payload = try JSONSerialization.data(withJSONObject: [
            "iss": "vipi-guest",
            "exp": expEpochSeconds
        ])
        return "\(b64url(header)).\(b64url(payload)).sig"
    }

    @MainActor func testGuestDeleteSendsDeviceHeadersAndDeviceRevokedOffersEscapeHatch() async throws {
        let keychain = InMemoryKeychain()
        let guestID = UUID()
        let record = try makeGuestRecord(userID: guestID, token: "guest-del-tok")
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) }
        )

        var capturedDeviceID: String?
        var capturedDeviceSecret: String?
        var capturedAuth: String?
        StubURLProtocol.setHandler { request in
            capturedDeviceID = request.value(forHTTPHeaderField: "X-Vipi-Device-ID")
            capturedDeviceSecret = request.value(forHTTPHeaderField: "X-Vipi-Device-Secret")
            capturedAuth = request.value(forHTTPHeaderField: "Authorization")
            let data = try JSONSerialization.data(withJSONObject: [
                "account_id": guestID.uuidString.lowercased(),
                "status": "deletion_requested"
            ])
            return (self.makeHTTPResponse(url: request.url!, status: 200), data)
        }

        let service = AccountDeletionService(authentication: auth, protocolClasses: [StubURLProtocol.self])
        let deletionRecord = DeletionRecord(
            account: guestID,
            userID: record.subject,
            secret: "receipt-secret",
            createdAt: Date(),
            phase: .prepared,
            localErased: false
        )
        let reply = try await service.submit(deletionRecord)
        XCTAssertEqual(reply.account_id, guestID)
        XCTAssertEqual(capturedDeviceID, record.deviceID.uuidString.lowercased())
        XCTAssertEqual(capturedDeviceSecret, record.deviceSecret)
        XCTAssertEqual(capturedAuth, "Bearer guest-del-tok")

        // When guest DELETE throws 401 device_revoked, AccountDeletion offers force-clear escape immediately.
        final class MemoryDeletionStore: DeletionStore {
            var stored: DeletionRecord?
            init(_ value: DeletionRecord?) { stored = value }
            func load() throws -> DeletionRecord? { stored }
            func save(_ record: DeletionRecord) throws { stored = record }
            func remove() throws { stored = nil }
        }
        final class RevokedDeletionTransport: DeletionTransport {
            func submit(_ record: DeletionRecord) async throws -> DeletionReply {
                throw ServiceFailure(status: 401, code: "device_revoked")
            }
            func status(_ record: DeletionRecord) async throws -> DeletionReply {
                throw ServiceFailure(status: 404, code: "deletion_receipt_unavailable")
            }
        }
        let deletion = AccountDeletion(
            store: MemoryDeletionStore(deletionRecord),
            service: RevokedDeletionTransport(),
            erase: { _ in },
            signOut: { _ in }
        )
        await deletion.resume()
        XCTAssertTrue(deletion.canOfferForceClearEscape)
        XCTAssertFalse(deletion.needsSignIn)
        XCTAssertNotNil(deletion.notice)
    }

    @MainActor func testDeletingExpiredGuestCompletesInsteadOfRequiringWorkOSSignIn() async throws {
        final class MemoryDeletionStore: DeletionStore {
            var stored: DeletionRecord?
            init(_ value: DeletionRecord?) { stored = value }
            func load() throws -> DeletionRecord? { stored }
            func save(_ record: DeletionRecord) throws { stored = record }
            func remove() throws { stored = nil }
        }
        final class ExpiredSubmitTransport: DeletionTransport {
            let submitError: Error
            init(_ submitError: Error) { self.submitError = submitError }
            func submit(_ record: DeletionRecord) async throws -> DeletionReply {
                throw submitError
            }
            func status(_ record: DeletionRecord) async throws -> DeletionReply {
                throw ServiceFailure(status: 404, code: "deletion_receipt_unavailable")
            }
        }

        let guestID = UUID()
        let guestSubject = GuestProtocol.subjectPrefix + guestID.uuidString.lowercased()
        for err: Error in [
            ServiceFailure(status: 401, code: "guest_expired"),
            AuthenticationManager.SessionFailure.guestExpired,
            AuthenticationManager.SessionFailure.accountDeleted
        ] {
            var erased = false
            var signedOut = false
            let rec = DeletionRecord(
                account: guestID,
                userID: guestSubject,
                secret: "receipt-secret",
                createdAt: Date(),
                phase: .prepared,
                localErased: false
            )
            let store = MemoryDeletionStore(rec)
            let deletion = AccountDeletion(
                store: store,
                service: ExpiredSubmitTransport(err),
                erase: { _ in erased = true },
                signOut: { _ in signedOut = true }
            )
            await deletion.resume()
            XCTAssertFalse(deletion.needsSignIn, "Expired guest must never demand WorkOS sign-in for \(err)")
            XCTAssertTrue(erased)
            XCTAssertTrue(signedOut)
            XCTAssertEqual(store.stored?.phase, .completed)
            XCTAssertEqual(store.stored?.localErased, true)
        }

        // probeAccountExists treats 401 guest_expired as non-existent.
        let keychain = InMemoryKeychain()
        let record = try makeGuestRecord(userID: guestID)
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) }
        )
        StubURLProtocol.setHandler { request in
            let data = try JSONSerialization.data(withJSONObject: ["error": "guest_expired"])
            return (self.makeHTTPResponse(url: request.url!, status: 401), data)
        }
        let service = AccountDeletionService(authentication: auth, protocolClasses: [StubURLProtocol.self])
        let exists = try await service.probeAccountExists(
            DeletionRecord(account: guestID, userID: record.subject, secret: "s", createdAt: Date())
        )
        XCTAssertFalse(exists)
    }

    @MainActor func testClaimGuestRefreshesExpiredJWTAndRetries401SignInRequiredOnce() async throws {
        let keychain = InMemoryKeychain()
        let guestID = UUID()
        let inviterID = UUID()
        let expiredJWT = try makeTestJWT(expEpochSeconds: Int(Date().timeIntervalSince1970) - 300)
        let refreshedJWT1 = try makeTestJWT(expEpochSeconds: Int(Date().timeIntervalSince1970) + 3600)
        let refreshedJWT2 = try makeTestJWT(expEpochSeconds: Int(Date().timeIntervalSince1970) + 7200)
        let record = try makeGuestRecord(
            userID: guestID,
            origin: .invite,
            peerID: inviterID,
            peerUsername: "maya",
            token: expiredJWT
        )
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")

        var calls: [(path: String, auth: String?)] = []
        var refreshCount = 0
        var claimCount = 0
        StubURLProtocol.setHandler { request in
            let path = request.url?.path ?? ""
            let bearer = request.value(forHTTPHeaderField: "Authorization")
            calls.append((path, bearer))
            if path == GuestProtocol.refreshSessionPath {
                refreshCount += 1
                let nextToken = refreshCount == 1 ? refreshedJWT1 : refreshedJWT2
                let data = try JSONSerialization.data(withJSONObject: [
                    "access_token": nextToken,
                    "expires_at": "2099-01-01T01:00:00+00:00",
                    "guest_expires_at": "2099-01-08T00:00:00+00:00"
                ])
                return (self.makeHTTPResponse(url: request.url!, status: 200), data)
            }
            if path == GuestProtocol.claimAccountPath {
                claimCount += 1
                if claimCount == 1 {
                    let data = try JSONSerialization.data(withJSONObject: ["error": "sign_in_required"])
                    return (self.makeHTTPResponse(url: request.url!, status: 401), data)
                }
                let data = try JSONSerialization.data(withJSONObject: [
                    "id": guestID.uuidString.lowercased(),
                    "username": "maya_guest_saved",
                    "display_name": "Saved",
                    "is_guest": false,
                    "prompt_add_developer": true,
                    "claimed_in_place": true
                ])
                return (self.makeHTTPResponse(url: request.url!, status: 200), data)
            }
            throw URLError(.badServerResponse)
        }

        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )
        let candidate = VipiSession(
            userID: "user_after_refresh",
            accessToken: "workos-tok",
            refreshToken: "workos-ref",
            authority: .vipiProduction
        )
        let outcome = await auth.claimGuest(with: candidate)
        guard case .claimed = outcome else {
            return XCTFail("Expected claimed after pre-refresh + 1-shot retry, got \(outcome)")
        }
        XCTAssertEqual(
            calls.map(\.path),
            [
                GuestProtocol.refreshSessionPath,
                GuestProtocol.claimAccountPath,
                GuestProtocol.refreshSessionPath,
                GuestProtocol.claimAccountPath
            ]
        )
        XCTAssertEqual(calls[1].auth, "Bearer \(refreshedJWT1)")
        XCTAssertEqual(calls[3].auth, "Bearer \(refreshedJWT2)")
        XCTAssertFalse(auth.isGuest)
    }

    @MainActor func testCollisionClosesChatPreservesGlobalDefaultsAndTracksSingleSheetOwner() async throws {
        let keychain = InMemoryKeychain()
        let guestID = UUID()
        let record = try makeGuestRecord(userID: guestID, origin: .organic)
        keychain.save(try JSONEncoder().encode(record), GuestProtocol.keychainAccount)
        keychain.save(try JSONEncoder().encode(record.toVipiSession(refreshedAt: Date())), "session")

        StubURLProtocol.setHandler { request in
            let data = try JSONSerialization.data(withJSONObject: ["error": "account_already_exists"])
            return (self.makeHTTPResponse(url: request.url!, status: 409), data)
        }
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) },
            guestAPI: GuestSessionAPI(protocolClasses: [StubURLProtocol.self])
        )

        // Reference-counted single sheet owner prevents duplicate OnboardingAccountSheet collision prompts.
        XCTAssertFalse(auth.isGuestClaimSheetPresented)
        auth.setGuestClaimSheetPresented(true)
        XCTAssertTrue(auth.isGuestClaimSheetPresented)
        auth.setGuestClaimSheetPresented(false)
        XCTAssertFalse(auth.isGuestClaimSheetPresented)

        let existing = VipiSession(
            userID: "user_existing_hook",
            accessToken: "workos-tok",
            refreshToken: "workos-ref",
            authority: .vipiProduction
        )
        _ = await auth.claimGuest(with: existing)

        var order: [String] = []
        auth.onCloseActiveChat = { order.append("close") }
        let switched = await auth.resolveCollisionSignInToExisting(eraseLocalVault: { _ in order.append("erase") })
        XCTAssertTrue(switched)
        XCTAssertEqual(order, ["close", "erase"])

        // Guest-scoped erase removes ONLY guest vault/account keys and preserves global UserDefaults.
        let vaultRoot = makeTempDir()
        let accountKey = guestID.uuidString.lowercased()
        try await GuestVaultStore.seedGuestVault(record: record, peerProfile: record.peerProfile, directory: vaultRoot)
        let suiteName = "rc6-guest-scoped-erase-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock { defaults.removePersistentDomain(forName: suiteName) }
        defaults.set("fr", forKey: "knownLanguage")
        defaults.set("ja", forKey: "targetLanguage")
        defaults.set("fullMessages", forKey: "immersionMode")
        defaults.set("welcome", forKey: "onboardingStep")
        defaults.set(false, forKey: "notifications-enabled-" + accountKey)

        var deletedKeys: [String] = []
        await GuestVaultStore.eraseGuestAccountData(
            account: guestID,
            userID: record.subject,
            sharedRoot: vaultRoot,
            legacyRoot: vaultRoot,
            defaults: defaults,
            deleteKeychain: { deletedKeys.append($0) }
        )
        XCTAssertFalse(FileManager.default.fileExists(atPath: vaultRoot.appendingPathComponent(accountKey).path))
        XCTAssertTrue(deletedKeys.contains("messages-" + accountKey))
        XCTAssertTrue(deletedKeys.contains(GuestProtocol.keychainAccount))
        XCTAssertNil(defaults.object(forKey: "notifications-enabled-" + accountKey))
        XCTAssertEqual(defaults.string(forKey: "knownLanguage"), "fr")
        XCTAssertEqual(defaults.string(forKey: "targetLanguage"), "ja")
        XCTAssertEqual(defaults.string(forKey: "immersionMode"), "fullMessages")
        XCTAssertEqual(defaults.string(forKey: "onboardingStep"), "welcome")
    }

    @MainActor func testStaleOnGuestExpiredIgnoredPostClaimAndCloseClearsCallbacks() throws {
        let keychain = InMemoryKeychain()
        let fullSession = VipiSession(
            userID: "user_already_claimed",
            accessToken: "workos-tok",
            refreshToken: "workos-ref",
            authority: .vipiProduction
        )
        keychain.save(try JSONEncoder().encode(fullSession), "session")
        let auth = AuthenticationManager(
            qualificationKeychainRead: { keychain.read($0) },
            qualificationKeychainSave: { keychain.save($0, $1) },
            qualificationKeychainDelete: { keychain.delete($0) }
        )
        auth.markGuestExpired(expectedUserID: "guest:00000000-0000-0000-0000-000000000001")
        XCTAssertEqual(auth.guestFlowState, .idle)
        XCTAssertFalse(auth.lastRefreshBlockedBySignIn)

        final class NoopAPI: ChatTransport {
            func request<T: Decodable>(
                _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
                as type: T.Type
            ) async throws -> T {
                throw ServiceFailure(status: 401, code: "guest_expired")
            }
        }
        let chat = ChatSession(qualificationAPI: NoopAPI(), userID: "guest:test", ready: true)
        chat.onGuestMeUpdated = { _ in }
        chat.onGuestCapReached = { _ in }
        chat.onGuestExpired = { XCTFail("Stale callback must be cleared on close()") }
        chat.onGuestAccountDeleted = { XCTFail("Stale callback must be cleared on close()") }
        try chat.close()
        XCTAssertNil(chat.onGuestMeUpdated)
        XCTAssertNil(chat.onGuestCapReached)
        XCTAssertNil(chat.onGuestExpired)
        XCTAssertNil(chat.onGuestAccountDeleted)
    }

    @MainActor func testGuestPeerProfileRefreshClearsStaleBadgeAndThrottles() async throws {
        final class ProfileStubAPI: ChatTransport, @unchecked Sendable {
            private let lock = NSLock()
            private var responses: [Data]
            private(set) var paths: [String] = []
            init(responses: [Data]) { self.responses = responses }
            func request<T: Decodable>(
                _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
                as type: T.Type
            ) async throws -> T {
                let data: Data = lock.withLock {
                    paths.append("\(method) \(path)")
                    return responses.isEmpty ? Data() : responses.removeFirst()
                }
                return try JSONDecoder().decode(type, from: data)
            }
        }

        let host = UUID(), peer = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + host.uuidString.lowercased())
        }
        let vault = try MessageVault(account: host, directory: root)
        let core = try MessagingCore(vault: vault)
        let initialGuest = ChatProfile(
            id: peer, username: "g_7eefb42f434aa962", display_name: "Guest Friend", is_guest: true)
        let stillGuestJSON = try JSONEncoder().encode(initialGuest)
        let upgradedJSON = try JSONSerialization.data(withJSONObject: [
            "id": peer.uuidString.lowercased(),
            "username": "inspired_katydid_33797",
            "display_name": "Guest Friend",
            "is_guest": false,
            "onboarding_state": "active"
        ])
        let api = ProfileStubAPI(responses: [stillGuestJSON, upgradedJSON])
        let hostProfile = ChatProfile(id: host, username: "host_user", display_name: "Host")
        let chat = ChatSession(
            qualificationAPI: api, userID: host.uuidString.lowercased(),
            profile: hostProfile, vault: vault)
        chat.core = core
        defer { try? chat.close() }

        let freshNowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        try vault.transaction {
            try vault.put("contact", peer.uuidString.lowercased(), stillGuestJSON)
            try vault.put("contact-fetched-at", peer.uuidString.lowercased(), Data(String(freshNowMs).utf8))
        }
        chat.contacts[peer] = initialGuest
        chat.contactFetchedAtMs[peer] = freshNowMs
        XCTAssertTrue(chat.isGuestPeer(peer))
        let initialRevision = chat.revision

        // 1) First call refreshes even though contactFetchedAtMs is fresh (<24h TTL).
        let t0 = Date()
        let first = await chat.refreshGuestPeerProfileIfDue(peer, now: t0)
        XCTAssertEqual(first?.isGuestPeer, true)
        XCTAssertEqual(api.paths, ["GET /v1/people/by-id/\(peer.uuidString.lowercased())"])

        // 2) Second call within 30s is throttled (no request storm).
        _ = await chat.refreshGuestPeerProfileIfDue(peer, now: t0.addingTimeInterval(15))
        XCTAssertEqual(api.paths.count, 1)

        // 3) After 30s, refresh fetches upgraded full account and updates memory + vault.
        let upgraded = await chat.refreshGuestPeerProfileIfDue(peer, now: t0.addingTimeInterval(31))
        XCTAssertEqual(api.paths.count, 2)
        XCTAssertEqual(upgraded?.isGuestPeer, false)
        XCTAssertEqual(upgraded?.username, "inspired_katydid_33797")
        XCTAssertFalse(chat.isGuestPeer(peer))
        XCTAssertEqual(chat.contacts[peer]?.username, "inspired_katydid_33797")
        XCTAssertGreaterThan(chat.revision, initialRevision)
        let persisted = try vault.readTransaction {
            guard let bytes = try vault.get("contact", peer.uuidString.lowercased()) else { return nil as ChatProfile? }
            return try JSONDecoder().decode(ChatProfile.self, from: bytes)
        }
        XCTAssertEqual(persisted?.isGuestPeer, false)
        XCTAssertEqual(persisted?.username, "inspired_katydid_33797")
        XCTAssertFalse(
            try vault.readTransaction { try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer) })

        // 4) Subsequent call after upgrade is a no-op (no more polling).
        _ = await chat.refreshGuestPeerProfileIfDue(peer, now: t0.addingTimeInterval(120))
        XCTAssertEqual(api.paths.count, 2)
    }
}
