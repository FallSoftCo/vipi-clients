import AuthenticationServices
import Foundation
import Observation
import UIKit
import VipiCore
import WorkOS

/// Ownership: Primary authentication state machine owning WorkOS PKCE sign-in,
/// token refresh single-flighting, and explicit legacy-to-FallSoft identity linking.
/// Threading: `@MainActor @Observable`; serializes token refresh via `refreshTask`
/// guarded by `sessionGeneration` so stale exchanges can never overwrite a newer session.
/// Security: Persists sessions and pending PKCE verifiers only in `KeychainStore`
/// (`AfterFirstUnlockThisDeviceOnly`); refuses cross-authority/cross-subject rebinding.
@MainActor @Observable final class AuthenticationManager: NSObject, ASWebAuthenticationPresentationContextProviding {
    enum SessionFailure: Error { case signInRequired, accountChanged }
    private(set) var session: VipiSession?
    private(set) var busy = false
    var errorMessage: String?
    var canLinkFallsoft: Bool { session?.authority == .vipiProduction }
    private var webSession: ASWebAuthenticationSession?
    private var refreshTask: Task<String, Error>?
    private var refreshID = UUID()
    private var sessionGeneration = UUID()

    func setAuthBusy(_ value: Bool) { busy = value }

    func currentSessionGeneration() -> UUID { sessionGeneration }

    func commitVerifiedSession(
        userID: String, accessToken: String, refreshToken: String, clientID: String, expectedUser: String?,
        startedGeneration: UUID, signInMethod: SignInAuthMethod? = nil, suggestedDisplayName: String? = nil
    ) throws -> Bool {
        guard startedGeneration == sessionGeneration else { throw SessionFailure.accountChanged }
        let authority = try IdentityAuthority.configured(clientID)
        guard userID.hasPrefix("user_"), userID.count <= 128,
            !accessToken.isEmpty, accessToken.count <= 32_768,
            !refreshToken.isEmpty, refreshToken.count <= 16_384
        else { throw SessionFailure.signInRequired }
        if let expected = expectedUser, userID != expected {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        if let saved = try storedSession(), !saved.isBound(to: authority, subject: userID) {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        if let current = session, !current.isBound(to: authority, subject: userID) {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        let value = VipiSession(
            userID: userID, accessToken: accessToken, refreshToken: refreshToken, authority: authority,
            signInMethod: signInMethod ?? session?.signInMethod,
            suggestedDisplayName: suggestedDisplayName ?? session?.suggestedDisplayName)
        try KeychainStore.save(JSONEncoder().encode(value), account: "session")
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        session = value
        return true
    }
    private let callback = "co.fallsoft.vipi://auth/callback"
    private let identityHTTP = URLSession(
        configuration: .ephemeral, delegate: NoIdentityLinkRedirects(), delegateQueue: nil)
    #if DEBUG
    var qualificationSignInLaunch: ((URL) throws -> Void)?
    var qualificationCodeExchange: ((String, String, IdentityAuthority) async throws -> VipiSession)?
    var qualificationLinkRequest: ((String, String, Data?, String, IdentityLinkIntent) async throws -> Data)?
    #endif
    private func storedSession() throws -> VipiSession? {
        guard let data = try KeychainStore.read(account: "session") else { return nil }
        return try JSONDecoder().decode(VipiSession.self, from: data)
    }
    override init() {
        super.init()
        if let data = try? KeychainStore.read(account: "session") {
            session = try? JSONDecoder().decode(VipiSession.self, from: data)
        }
    }
    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).first(
            where: \.isKeyWindow) ?? ASPresentationAnchor()
    }
    func signIn(expectedUser: String? = nil, provider: SignInProvider = .email) {
        guard !busy else { return }
        errorMessage = nil
        do {
            let saved = try storedSession()
            if let saved {
                guard saved.userID == session?.userID else { throw SessionFailure.accountChanged }
            }
            let configuredID = Bundle.main.object(forInfoDictionaryKey: "WorkOSClientID") as? String ?? ""
            let authority = try IdentityAuthority.forSignIn(
                saved: saved?.authority, hasExpectedUser: expectedUser != nil, configuredClientID: configuredID)
            let boundUser = expectedUser ?? session?.userID
            try launchSignIn(authority: authority, expectedUser: boundUser, provider: provider)
        } catch {
            busy = false
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }

    private func launchSignIn(
        authority: IdentityAuthority, expectedUser: String?, provider: SignInProvider, link: IdentityLinkIntent? = nil,
        sourceLink: IdentityLinkIntent? = nil
    ) throws {
        let client = PublicClient(clientID: authority.clientID)
        let authorization = try client.getAuthorizationUrlWithPKCE(redirectUri: callback, provider: "authkit")
        let reauthenticate = expectedUser != nil || link != nil
        let pending = PendingSignIn(
            state: authorization.state, verifier: authorization.codeVerifier, createdAt: Date(),
            expectedUser: expectedUser, authority: authority, link: link, sourceLink: sourceLink,
            provider: reauthenticate ? nil : provider)
        try KeychainStore.save(JSONEncoder().encode(pending), account: "pending-sign-in")
        let url = try signInAuthorizationURL(
            authorization.url, provider: provider, reauthenticate: reauthenticate)
        busy = true
        #if DEBUG
        if let qualificationSignInLaunch {
            try qualificationSignInLaunch(url)
            return
        }
        #endif
        let auth = ASWebAuthenticationSession(url: url, callbackURLScheme: "co.fallsoft.vipi") {
            [weak self] callbackURL, error in
            Task { @MainActor in
                guard let self else { return }
                self.webSession = nil
                if let callbackURL {
                    await self.complete(callbackURL)
                } else {
                    self.finishCancelledSignIn(error)
                }
            }
        }
        auth.presentationContextProvider = self
        webSession = auth
        if !auth.start() {
            busy = false
            webSession = nil
            KeychainStore.delete(account: "pending-sign-in")
            errorMessage = String(localized: "Sign-in couldn’t open. Please try again.")
        }
    }
    private func finishCancelledSignIn(_ error: Error?) {
        busy = false
        KeychainStore.delete(account: "pending-sign-in")
        if (error as? ASWebAuthenticationSessionError)?.code != .canceledLogin {
            errorMessage = String(localized: "We couldn’t finish signing in. Please try again.")
        }
    }
    #if DEBUG
    func qualificationCancelSignIn() {
        finishCancelledSignIn(
            NSError(
                domain: ASWebAuthenticationSessionError.errorDomain,
                code: ASWebAuthenticationSessionError.Code.canceledLogin.rawValue))
    }
    #endif
    /// Explicit migration; ordinary sign-in never links or replaces accounts.
    func beginFallsoftLink(accountID: UUID, device: DeviceCredential) {
        guard !busy else { return }
        errorMessage = nil
        do {
            guard let current = try storedSession(), current.authority == .vipiProduction,
                current.userID == session?.userID
            else { throw SessionFailure.accountChanged }
            let previous = try KeychainStore.read(account: "pending-identity-link").map {
                try JSONDecoder().decode(IdentityLinkJournal.self, from: $0)
            }
            var intent =
                previous?.intent
                ?? IdentityLinkIntent(
                    accountID: accountID, requestID: UUID(), oldUserID: current.userID,
                    deviceID: device.id, deviceSecret: device.secret)
            if let previous { intent.expectedSharedUser = previous.candidate.userID }
            try intent.validate()
            guard intent.accountID == accountID, intent.oldUserID == current.userID, intent.deviceID == device.id,
                intent.deviceSecret == device.secret
            else { throw SessionFailure.accountChanged }
            // One explicit action obtains both fresh proofs, never a refresh
            // token substituted for the recent legacy sign-in requirement.
            try launchSignIn(
                authority: .vipiProduction, expectedUser: current.userID, provider: .email, sourceLink: intent)
        } catch {
            busy = false
            KeychainStore.delete(account: "pending-sign-in")
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }
    func complete(_ url: URL) async {
        guard let intent = await consumeSignIn(url) else { return }
        do {
            guard let current = try storedSession(), current.isBound(to: .vipiProduction, subject: intent.oldUserID),
                session?.isBound(to: .vipiProduction, subject: intent.oldUserID) == true
            else { throw SessionFailure.accountChanged }
            try launchSignIn(authority: .fallsoftVipiProduction, expectedUser: nil, provider: .email, link: intent)
        } catch {
            busy = false
            KeychainStore.delete(account: "pending-sign-in")
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }
    private func exchangeCode(
        _ code: String, verifier: String, authority: IdentityAuthority, requestedProvider: SignInProvider?
    ) async throws -> VipiSession {
        #if DEBUG
        if let qualificationCodeExchange {
            let session = try await qualificationCodeExchange(code, verifier, authority)
            if session.signInMethod != nil { return session }
            return VipiSession(
                userID: session.userID, accessToken: session.accessToken, refreshToken: session.refreshToken,
                authority: session.authority, signInMethod: requestedProvider?.authMethod,
                suggestedDisplayName: session.suggestedDisplayName)
        }
        #endif
        let result = try await PublicClient(clientID: authority.clientID).authenticateWithCode(
            code: code, codeVerifier: verifier)
        let method = SignInAuthMethod.resolve(
            reportedMethod: result.authenticationMethod?.rawValue,
            requestedProvider: requestedProvider?.rawValue)
        let displayName = SignInProfilePolicy.extractDisplayName(
            firstName: result.user.firstName,
            lastName: result.user.lastName,
            fullName: result.user.name)
        return VipiSession(
            userID: result.user.id, accessToken: result.accessToken, refreshToken: result.refreshToken,
            authority: authority, signInMethod: method, suggestedDisplayName: displayName)
    }
    private func consumeSignIn(_ url: URL) async -> IdentityLinkIntent? {
        guard url.scheme == "co.fallsoft.vipi", url.host == "auth", url.path == "/callback",
            url.port == nil, url.user == nil, url.password == nil, url.fragment == nil
        else { return nil }
        defer {
            busy = false
            KeychainStore.delete(account: "pending-sign-in")
        }
        do {
            guard let data = try KeychainStore.read(account: "pending-sign-in"),
                let pending = try? JSONDecoder().decode(PendingSignIn.self, from: data)
            else {
                errorMessage = String(localized: "We couldn’t verify this sign-in. Please start again.")
                return nil
            }
            let age = Date().timeIntervalSince(pending.createdAt)
            if age >= 600 {
                errorMessage = String(localized: "This sign-in attempt expired. Please start again.")
                return nil
            }
            guard age >= 0,
                let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
                let items = parts.queryItems,
                items.filter({ $0.name == "state" }).count == 1,
                items.first(where: { $0.name == "state" })?.value == pending.state,
                items.filter({ $0.name == "code" }).count == 1,
                let code = items.first(where: { $0.name == "code" })?.value, !code.isEmpty
            else {
                errorMessage = String(localized: "We couldn’t verify this sign-in. Please start again.")
                return nil
            }
            KeychainStore.delete(account: "pending-sign-in")
            let generation = sessionGeneration
            let result = try await exchangeCode(
                code, verifier: pending.verifier, authority: pending.authority, requestedProvider: pending.provider)
            guard result.authority == pending.authority else { throw SessionFailure.accountChanged }
            guard generation == sessionGeneration else { throw SessionFailure.accountChanged }
            if let intent = pending.link {
                guard session?.isBound(to: .vipiProduction, subject: intent.oldUserID) == true else {
                    throw SessionFailure.accountChanged
                }
                let candidate = VipiSession(
                    userID: result.userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                    authority: pending.authority, signInMethod: result.signInMethod,
                    suggestedDisplayName: result.suggestedDisplayName)
                let journal = try IdentityLinkJournal(intent: intent, candidate: candidate)
                try KeychainStore.save(JSONEncoder().encode(journal), account: "pending-identity-link")
                try await finishFallsoftLink(journal, generation: generation)
                return nil
            }
            if let expected = pending.expectedUser, result.userID != expected {
                errorMessage = String(localized: "Sign in to the same account to continue.")
                return nil
            }
            if let session, !session.isBound(to: pending.authority, subject: result.userID) {
                errorMessage = String(localized: "Sign in to the same account to continue.")
                return nil
            }
            let value = VipiSession(
                userID: result.userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                authority: pending.authority,
                signInMethod: result.signInMethod ?? session?.signInMethod,
                suggestedDisplayName: result.suggestedDisplayName ?? session?.suggestedDisplayName)
            try KeychainStore.save(JSONEncoder().encode(value), account: "session")
            sessionGeneration = UUID()
            refreshID = UUID()
            refreshTask?.cancel()
            refreshTask = nil
            session = value
            if let intent = pending.sourceLink {
                guard pending.authority == .vipiProduction, result.userID == intent.oldUserID else {
                    throw SessionFailure.accountChanged
                }
                return intent
            }
        } catch { errorMessage = String(localized: "We couldn’t finish signing in. Please try again.") }
        return nil
    }
    func resumeFallsoftLink() async {
        guard !busy else { return }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            guard let data = try KeychainStore.read(account: "pending-identity-link") else {
                throw SessionFailure.accountChanged
            }
            try await finishFallsoftLink(
                JSONDecoder().decode(IdentityLinkJournal.self, from: data), generation: sessionGeneration)
        } catch { errorMessage = String(localized: "We couldn’t finish signing in. Please try again.") }
    }
    private func finishFallsoftLink(_ journal: IdentityLinkJournal, generation: UUID) async throws {
        guard let current = try storedSession() else { throw SessionFailure.accountChanged }
        let next = journal.candidate
        if journal.verifiedProfile != nil, current.isBound(to: .fallsoftVipiProduction, subject: next.userID) {
            guard let cache = try KeychainStore.read(account: "profile-" + next.userID),
                try JSONDecoder().decode(IdentityLinkProfile.self, from: cache).id == journal.intent.accountID,
                generation == sessionGeneration
            else { throw SessionFailure.accountChanged }
            if session?.isBound(to: .fallsoftVipiProduction, subject: next.userID) != true {
                sessionGeneration = UUID()
                refreshID = UUID()
                refreshTask?.cancel()
                refreshTask = nil
            }
            session = current
            try removeObsoleteLegacyProfile(journal)
            try KeychainStore.deleteChecked(account: "pending-identity-link")
            return
        }
        guard current.isBound(to: .vipiProduction, subject: journal.intent.oldUserID),
            session?.isBound(to: .vipiProduction, subject: journal.intent.oldUserID) == true
        else { throw SessionFailure.accountChanged }
        var oldToken = try await accessToken(for: journal.intent.oldUserID)
        let body = try JSONSerialization.data(withJSONObject: [
            "request_id": journal.intent.requestID.uuidString.lowercased(),
            "expected_account_id": journal.intent.accountID.uuidString.lowercased(),
            "fallsoft_access_token": next.accessToken
        ])
        let receiptData: Data
        do {
            receiptData = try await linkRequest(
                "POST", "/v1/identity-links/fallsoft", body: body, token: oldToken, intent: journal.intent)
        } catch let failure as ServiceFailure where failure.status == 401 && failure.code == "sign_in_required" {
            oldToken = try await accessToken(for: journal.intent.oldUserID, rejected: oldToken)
            receiptData = try await linkRequest(
                "POST", "/v1/identity-links/fallsoft", body: body, token: oldToken, intent: journal.intent)
        }
        try JSONDecoder().decode(IdentityLinkReceipt.self, from: receiptData).validate(
            intent: journal.intent, candidate: next)
        let profileData = try await linkRequest(
            "GET", "/v1/me", body: nil, token: next.accessToken, intent: journal.intent)
        let profile = try JSONDecoder().decode(IdentityLinkProfile.self, from: profileData)
        guard profile.id == journal.intent.accountID, generation == sessionGeneration,
            session?.isBound(to: .vipiProduction, subject: journal.intent.oldUserID) == true
        else { throw SessionFailure.accountChanged }
        let verified = try IdentityLinkJournal(intent: journal.intent, candidate: next, verifiedProfile: profile)
        try KeychainStore.save(JSONEncoder().encode(verified), account: "pending-identity-link")
        try KeychainStore.save(JSONEncoder().encode(profile), account: "profile-" + next.userID)
        try KeychainStore.save(JSONEncoder().encode(next), account: "session")
        guard let saved = try storedSession(), saved.isBound(to: .fallsoftVipiProduction, subject: next.userID),
            saved.accessToken == next.accessToken, saved.refreshToken == next.refreshToken
        else { throw SessionFailure.accountChanged }
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        session = saved
        try removeObsoleteLegacyProfile(verified)
        try KeychainStore.deleteChecked(account: "pending-identity-link")
    }
    private func removeObsoleteLegacyProfile(_ journal: IdentityLinkJournal) throws {
        // The stable account UUID owns the vault. Only its obsolete subject
        // cache is removed after the new profile/session are durable.
        guard journal.intent.oldUserID != journal.candidate.userID else { return }
        try KeychainStore.deleteChecked(account: "profile-" + journal.intent.oldUserID)
    }
    private func linkRequest(_ method: String, _ path: String, body: Data?, token: String, intent: IdentityLinkIntent)
        async throws -> Data
    {
        #if DEBUG
        if let qualificationLinkRequest { return try await qualificationLinkRequest(method, path, body, token, intent) }
        #endif
        guard ["/v1/identity-links/fallsoft", "/v1/me"].contains(path),
            let url = URL(string: "https://api.mambovipi.app" + path)
        else { throw SessionFailure.accountChanged }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpBody = body
        request.timeoutInterval = 25
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        request.setValue(intent.deviceID.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        request.setValue(intent.deviceSecret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        let (stream, response) = try await identityHTTP.bytes(for: request)
        guard let response = response as? HTTPURLResponse, response.expectedContentLength <= 65_536 else {
            throw URLError(.badServerResponse)
        }
        var result = Data()
        for try await byte in stream {
            guard result.count < 65_536 else { throw URLError(.dataLengthExceedsMaximum) }
            result.append(byte)
        }
        guard (200...299).contains(response.statusCode) else {
            let error =
                (try? JSONSerialization.jsonObject(with: result) as? [String: Any])?["error"] as? String
                ?? "service_unavailable"
            throw ServiceFailure(status: response.statusCode, code: error)
        }
        return result
    }
    /// Refresh only after the service rejects this exact access token. Concurrent
    /// requests share one exchange; an old response cannot restore a signed-out
    /// session or attach a newly signed-in account to the old account's vault.
    func accessToken(for userID: String, rejected: String? = nil) async throws -> String {
        guard let current = session, current.userID == userID else { throw SessionFailure.signInRequired }
        let client = PublicClient(clientID: current.authority.clientID)
        guard let rejected, rejected == current.accessToken else { return current.accessToken }
        if let refreshTask { return try await refreshTask.value }
        let generation = sessionGeneration, id = UUID()
        refreshID = id
        let task = Task { @MainActor [self] () throws -> String in
            let result = try await Self.withRefreshRecovery {
                try await client.authenticateWithRefreshToken(refreshToken: current.refreshToken)
            }
            try Task.checkCancellation()
            guard sessionGeneration == generation, session?.refreshToken == current.refreshToken,
                result.user.id == userID
            else { throw SessionFailure.accountChanged }
            let refreshedName = SignInProfilePolicy.extractDisplayName(
                firstName: result.user.firstName, lastName: result.user.lastName, fullName: result.user.name)
            let value = VipiSession(
                userID: userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                authority: current.authority,
                signInMethod: current.signInMethod
                    ?? SignInAuthMethod.resolve(
                        reportedMethod: result.authenticationMethod?.rawValue, requestedProvider: nil),
                suggestedDisplayName: current.suggestedDisplayName ?? refreshedName)
            try KeychainStore.save(JSONEncoder().encode(value), account: "session")
            session = value
            return value.accessToken
        }
        refreshTask = task
        defer { if refreshID == id { refreshTask = nil } }
        return try await task.value
    }
    static func refreshRequiresSignIn(_ error: Error) -> Bool {
        guard let error = error as? WorkOSError else { return false }
        switch error {
        case .authentication: return true
        case .badRequest(let payload):
            if payload.code == "invalid_grant" { return true }
            // WorkOS keeps OAuth's `error` field in raw, separate from `code`.
            if case .object(let body) = payload.raw { return body["error"] == .string("invalid_grant") }
            return false
        default: return false
        }
    }
    private static func withRefreshRecovery<T>(_ operation: () async throws -> T) async throws -> T {
        do { return try await operation() } catch {
            if refreshRequiresSignIn(error) { throw SessionFailure.signInRequired }
            throw error
        }
    }
    func signOutLocally() {
        PushNotifications.shared.clearOutsidePreviews()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        webSession?.cancel()
        webSession = nil
        session = nil
        busy = false
        KeychainStore.delete(account: "session")
        KeychainStore.delete(account: "pending-sign-in")
        KeychainStore.delete(account: "pending-identity-link")
    }
    func eraseLocalSession(for userID: String) throws {
        guard session?.userID == userID else { return }
        try KeychainStore.deleteChecked(account: "session")
        try KeychainStore.deleteChecked(account: "pending-sign-in")
        signOutLocally()
    }
}
