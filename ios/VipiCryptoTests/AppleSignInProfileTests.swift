import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class AppleSignInProfileTests: XCTestCase {
    private final class ProfileProvisionTransport: ChatTransport {
        let account: UUID
        var getMeCount = 0
        var putPayloads: [(username: String, displayName: String)] = []
        var putFailures: [Error] = []
        var createdProfile: ChatProfile?

        init(account: UUID) {
            self.account = account
        }

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            let value: Data
            switch (method, path) {
            case ("GET", "/v1/me"):
                getMeCount += 1
                guard let createdProfile else {
                    throw ServiceFailure(status: 404, code: "profile_required")
                }
                value = try JSONEncoder().encode(createdProfile)
            case ("PUT", "/v1/me"):
                let input = try JSONSerialization.jsonObject(with: body!) as! [String: Any]
                let username = input["username"] as? String ?? ""
                let displayName = input["display_name"] as? String ?? ""
                putPayloads.append((username: username, displayName: displayName))
                if !putFailures.isEmpty {
                    throw putFailures.removeFirst()
                }
                let profile = ChatProfile(id: account, username: username, display_name: displayName)
                createdProfile = profile
                value = try JSONEncoder().encode(profile)
            case ("POST", "/v1/devices"):
                let input = try JSONSerialization.jsonObject(with: body!) as! [String: Any]
                value = try JSONSerialization.data(withJSONObject: ["id": input["device_id"]!, "active": true])
            case ("PUT", "/v1/devices/chat-features"):
                value = Data(#"{"version":1}"#.utf8)
            case ("GET", "/v1/keys"):
                value = Data(#"{"revision":1,"remaining":20}"#.utf8)
            case ("GET", "/v1/messages/pending"):
                value = Data(#"{"messages":[],"next_cursor":null}"#.utf8)
            default:
                throw ServiceFailure(status: 500, code: "unexpected_fixture_path")
            }
            return try JSONDecoder().decode(T.self, from: value)
        }
    }

    private func cleanup(account: UUID, userID: String, chat: ChatSession) {
        let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Messages").appendingPathComponent(account.uuidString.lowercased())
        try? chat.close()
        KeychainStore.delete(account: "profile-" + userID)
        KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        try? FileManager.default.removeItem(at: folder)
    }

    func testFirstTimeAppleSignInAutoProvisionsWithAppleNameWithoutProfilePrompt() async throws {
        let account = UUID()
        let userID = "siwa-first-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        let chat = try ChatSession(
            api: api, userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Jane Doe"))
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()

        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(chat.profile?.id, account)
        XCTAssertEqual(chat.profile?.display_name, "Jane Doe")
        XCTAssertEqual(api.putPayloads.count, 1)
        XCTAssertEqual(api.putPayloads.first?.displayName, "Jane Doe")
        XCTAssertTrue(HandleGenerator.isValid(chat.profile?.username ?? ""))
    }

    func testRepeatAppleSignInWithNilNameAutoProvisionsWithSafeFallbackWithoutPrompting() async throws {
        let account = UUID()
        let userID = "siwa-repeat-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        let chat = try ChatSession(
            api: api, userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: nil))
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()

        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        let profile = try XCTUnwrap(chat.profile)
        XCTAssertTrue(HandleGenerator.isValid(profile.username))
        XCTAssertEqual(
            profile.display_name,
            SignInProfilePolicy.fallbackDisplayName(forUsername: profile.username))
        XCTAssertFalse(profile.display_name.contains("@"))
    }

    func testAppleSignInRetriesUsernameCollisionDuringAutoProvision() async throws {
        let account = UUID()
        let userID = "siwa-collision-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        api.putFailures = [ServiceFailure(status: 409, code: "username_unavailable")]
        let chat = try ChatSession(
            api: api, userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Samira"))
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()

        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(api.putPayloads.count, 2)
        XCTAssertNotEqual(api.putPayloads[0].username, api.putPayloads[1].username)
        XCTAssertEqual(chat.profile?.display_name, "Samira")
        XCTAssertEqual(chat.profile?.username, api.putPayloads[1].username)
    }

    func testAppleSignInFallsBackToSafeDisplayNameIfServerRejectsProviderName() async throws {
        for failure in [
            ServiceFailure(status: 422, code: "invalid_request"),
            ServiceFailure(status: 422, code: "invalid_display_name")
        ] {
            let account = UUID()
            let userID = "siwa-name-fallback-" + UUID().uuidString
            let api = ProfileProvisionTransport(account: account)
            api.putFailures = [failure]
            let chat = try ChatSession(
                api: api, userID: userID,
                signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Custom Name"))
            defer { cleanup(account: account, userID: userID, chat: chat) }

            await chat.start()

            XCTAssertFalse(chat.needsProfile)
            XCTAssertTrue(chat.ready)
            XCTAssertEqual(api.putPayloads.count, 2)
            XCTAssertEqual(api.putPayloads[0].displayName, "Custom Name")
            XCTAssertEqual(
                api.putPayloads[1].displayName,
                SignInProfilePolicy.fallbackDisplayName(forUsername: api.putPayloads[1].username))
        }
    }

    func testAppleSignInRecoversFromConcurrentProfileAlreadyExists() async throws {
        let account = UUID()
        let userID = "siwa-concurrent-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        let concurrent = ChatProfile(id: account, username: "concurrent_otter_12345", display_name: "Jane Doe")
        api.putFailures = [ServiceFailure(status: 409, code: "profile_already_exists")]
        // After PUT returns 409 profile_already_exists, GET /v1/me returns the concurrent profile.
        let racingAPI = ConcurrentProfileTransport(
            inner: api, concurrentProfile: concurrent)
        let chat = try ChatSession(
            api: racingAPI, userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Jane Doe"))
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()

        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(chat.profile, concurrent)
        XCTAssertEqual(api.getMeCount, 2)
        XCTAssertEqual(api.putPayloads.count, 1)
    }

    func testLiveSignInSeedProviderUpdatesAndClearsNeedsProfileOnAppleRefresh() async throws {
        let account = UUID()
        let userID = "siwa-live-seed-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        var currentSeed = SignInProfileSeed(method: nil, suggestedDisplayName: nil)
        let chat = try ChatSession(api: api, userID: userID, signInSeedProvider: { currentSeed })
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()
        XCTAssertTrue(chat.needsProfile)
        XCTAssertTrue(api.putPayloads.isEmpty)

        currentSeed = SignInProfileSeed(method: .apple, suggestedDisplayName: "Jane Doe")
        await chat.start()
        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(chat.profile?.display_name, "Jane Doe")
        XCTAssertEqual(api.putPayloads.count, 1)
    }

    private final class ConcurrentProfileTransport: ChatTransport {
        let inner: ProfileProvisionTransport
        let concurrentProfile: ChatProfile
        init(inner: ProfileProvisionTransport, concurrentProfile: ChatProfile) {
            self.inner = inner
            self.concurrentProfile = concurrentProfile
        }
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            do {
                return try await inner.request(method, path, body: body, device: device, query: query, as: type)
            } catch let failure as ServiceFailure
                where method == "PUT" && path == "/v1/me" && failure.code == "profile_already_exists"
            {
                inner.createdProfile = concurrentProfile
                throw failure
            }
        }
    }

    func testAppleSignInNetworkErrorDoesNotFallbackToMandatoryNameForm() async throws {
        let account = UUID()
        let userID = "siwa-offline-" + UUID().uuidString
        let api = ProfileProvisionTransport(account: account)
        api.putFailures = [URLError(.notConnectedToInternet)]
        let chat = try ChatSession(
            api: api, userID: userID,
            signInSeed: SignInProfileSeed(method: .apple, suggestedDisplayName: "Jane Doe"))
        defer { cleanup(account: account, userID: userID, chat: chat) }

        await chat.start()

        XCTAssertFalse(chat.needsProfile)
        XCTAssertNil(chat.profile)
        XCTAssertNotNil(chat.notice)
        XCTAssertEqual(api.putPayloads.count, 1)

        // Retrying after connectivity returns completes auto-provisioning cleanly.
        await chat.start()
        XCTAssertFalse(chat.needsProfile)
        XCTAssertTrue(chat.ready)
        XCTAssertEqual(chat.profile?.display_name, "Jane Doe")
    }

    func testNonAppleSignInRetainsProfileSetupAndPrefillsGoogleName() async throws {
        let googleAccount = UUID()
        let googleUser = "google-setup-" + UUID().uuidString
        let googleAPI = ProfileProvisionTransport(account: googleAccount)
        let googleChat = try ChatSession(
            api: googleAPI, userID: googleUser,
            signInSeed: SignInProfileSeed(method: .google, suggestedDisplayName: "Alex Rivera"))
        defer { cleanup(account: googleAccount, userID: googleUser, chat: googleChat) }

        await googleChat.start()
        XCTAssertTrue(googleChat.needsProfile)
        XCTAssertNil(googleChat.profile)
        XCTAssertEqual(googleChat.suggestedDisplayName, "Alex Rivera")
        XCTAssertTrue(googleAPI.putPayloads.isEmpty)

        let emailAccount = UUID()
        let emailUser = "email-setup-" + UUID().uuidString
        let emailAPI = ProfileProvisionTransport(account: emailAccount)
        let emailChat = try ChatSession(
            api: emailAPI, userID: emailUser,
            signInSeed: SignInProfileSeed(method: .email, suggestedDisplayName: nil))
        defer { cleanup(account: emailAccount, userID: emailUser, chat: emailChat) }

        await emailChat.start()
        XCTAssertTrue(emailChat.needsProfile)
        XCTAssertNil(emailChat.profile)
        XCTAssertNil(emailChat.suggestedDisplayName)
        XCTAssertTrue(emailAPI.putPayloads.isEmpty)
    }
}
