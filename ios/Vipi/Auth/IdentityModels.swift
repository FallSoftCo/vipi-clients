import Foundation
import VipiCore

/// A stored verifier/token may only be sent to an explicitly reviewed client.
enum IdentityAuthority: String, Codable, Sendable, CaseIterable {
    case vipiProduction = "vipi-production", vipiStaging = "vipi-staging", fallsoftVipiProduction =
        "fallsoft-vipi-production", vipiGuest = "vipi-guest"
    var clientID: String {
        switch self {
        case .vipiProduction: "client_01M6VYVQQ9GWVNS95DFGABXEW9"
        case .vipiStaging: "client_01M5S2CDSQ8F7FEX26G3CY9VS1"
        case .fallsoftVipiProduction: "client_01M7N9Y2DGSJJVT1ZV6TY7DTZ4"
        case .vipiGuest: GuestProtocol.authority
        }
    }
    var isGuest: Bool { self == .vipiGuest }
    static var legacy: Self {
        #if DEBUG
        if Bundle.main.object(forInfoDictionaryKey: "WorkOSClientID") as? String == Self.vipiStaging.clientID {
            return .vipiStaging
        }
        #endif
        return .vipiProduction
    }
    static func configured(_ clientID: String) throws -> Self {
        guard clientID != GuestProtocol.authority,
            let value = allCases.first(where: { !$0.isGuest && $0.clientID == clientID })
        else {
            throw URLError(.userAuthenticationRequired)
        }
        return value
    }
    static func forSignIn(saved: Self?, hasExpectedUser: Bool, configuredClientID: String) throws -> Self {
        if let saved { return saved }
        return try hasExpectedUser ? .legacy : configured(configuredClientID)
    }
    private enum Keys: String, CodingKey { case formatVersion, authority, clientID }
    static func read(from decoder: any Decoder) throws -> Self {
        let record = try decoder.container(keyedBy: Keys.self)
        if !record.contains(.formatVersion) && !record.contains(.authority) && !record.contains(.clientID) {
            return .legacy
        }
        guard try record.decode(Int.self, forKey: .formatVersion) == 2 else {
            throw DecodingError.dataCorruptedError(
                forKey: .formatVersion, in: record, debugDescription: "Unsupported sign-in record")
        }
        let authority = try record.decode(Self.self, forKey: .authority)
        guard try record.decode(String.self, forKey: .clientID) == authority.clientID else {
            throw DecodingError.dataCorruptedError(
                forKey: .clientID, in: record, debugDescription: "Sign-in authority mismatch")
        }
        return authority
    }
    func write(to encoder: any Encoder) throws {
        var record = encoder.container(keyedBy: Keys.self)
        try record.encode(2, forKey: .formatVersion)
        try record.encode(self, forKey: .authority)
        try record.encode(clientID, forKey: .clientID)
    }
}

struct VipiSession: Codable, Sendable {
    let userID: String
    let accessToken: String
    let refreshToken: String
    let authority: IdentityAuthority
    let signInMethod: SignInAuthMethod?
    let suggestedDisplayName: String?
    let lastRefreshAt: Date?
    init(
        userID: String, accessToken: String, refreshToken: String, authority: IdentityAuthority = .legacy,
        signInMethod: SignInAuthMethod? = nil, suggestedDisplayName: String? = nil,
        lastRefreshAt: Date? = Date()
    ) {
        self.userID = userID
        self.accessToken = accessToken
        self.refreshToken = refreshToken
        self.authority = authority
        self.signInMethod = signInMethod
        self.suggestedDisplayName = SignInProfilePolicy.sanitizeDisplayName(suggestedDisplayName)
        self.lastRefreshAt = lastRefreshAt
    }
    var isAppleSignIn: Bool { SignInProfilePolicy.shouldAutoProvisionProfile(method: signInMethod) }
    var isGuest: Bool { authority.isGuest && GuestProtocol.isGuestUserID(userID) }
    func isBound(to authority: IdentityAuthority, subject: String) -> Bool {
        self.authority == authority && userID == subject
    }
    private enum Keys: String, CodingKey {
        case userID, accessToken, refreshToken, signInMethod, suggestedDisplayName, lastRefreshAt
    }
    init(from decoder: any Decoder) throws {
        let record = try decoder.container(keyedBy: Keys.self)
        userID = try record.decode(String.self, forKey: .userID)
        accessToken = try record.decode(String.self, forKey: .accessToken)
        refreshToken = try record.decode(String.self, forKey: .refreshToken)
        authority = try IdentityAuthority.read(from: decoder)
        let rawMethod = try record.decodeIfPresent(String.self, forKey: .signInMethod)
        signInMethod = SignInAuthMethod.resolve(reportedMethod: rawMethod, requestedProvider: nil)
        suggestedDisplayName = SignInProfilePolicy.sanitizeDisplayName(
            try record.decodeIfPresent(String.self, forKey: .suggestedDisplayName))
        lastRefreshAt = try record.decodeIfPresent(Date.self, forKey: .lastRefreshAt)
    }
    func encode(to encoder: any Encoder) throws {
        var record = encoder.container(keyedBy: Keys.self)
        try record.encode(userID, forKey: .userID)
        try record.encode(accessToken, forKey: .accessToken)
        try record.encode(refreshToken, forKey: .refreshToken)
        try record.encodeIfPresent(signInMethod?.rawValue, forKey: .signInMethod)
        try record.encodeIfPresent(suggestedDisplayName, forKey: .suggestedDisplayName)
        try record.encodeIfPresent(lastRefreshAt, forKey: .lastRefreshAt)
        try authority.write(to: encoder)
    }
}
struct PendingSignIn: Codable {
    let state: String
    let verifier: String
    let createdAt: Date
    let expectedUser: String?
    let authority: IdentityAuthority
    let link: IdentityLinkIntent?
    let sourceLink: IdentityLinkIntent?
    let provider: SignInProvider?
    let claimingGuest: Bool?
    let clearLoginHint: Bool?
    init(
        state: String, verifier: String, createdAt: Date, expectedUser: String?, authority: IdentityAuthority,
        link: IdentityLinkIntent? = nil, sourceLink: IdentityLinkIntent? = nil, provider: SignInProvider? = nil,
        claimingGuest: Bool? = nil, clearLoginHint: Bool? = nil
    ) {
        self.state = state
        self.verifier = verifier
        self.createdAt = createdAt
        self.expectedUser = expectedUser
        self.authority = authority
        self.link = link
        self.sourceLink = sourceLink
        self.provider = provider
        self.claimingGuest = claimingGuest
        self.clearLoginHint = clearLoginHint
    }
    private enum Keys: String, CodingKey {
        case state, verifier, createdAt, expectedUser, link, sourceLink, provider, claimingGuest, clearLoginHint
    }
    init(from decoder: any Decoder) throws {
        let record = try decoder.container(keyedBy: Keys.self)
        state = try record.decode(String.self, forKey: .state)
        verifier = try record.decode(String.self, forKey: .verifier)
        createdAt = try record.decode(Date.self, forKey: .createdAt)
        expectedUser = try record.decodeIfPresent(String.self, forKey: .expectedUser)
        authority = try IdentityAuthority.read(from: decoder)
        link = try record.decodeIfPresent(IdentityLinkIntent.self, forKey: .link)
        sourceLink = try record.decodeIfPresent(IdentityLinkIntent.self, forKey: .sourceLink)
        let rawProvider = try record.decodeIfPresent(String.self, forKey: .provider)
        provider = rawProvider.flatMap(SignInProvider.init(rawValue:))
        claimingGuest = try record.decodeIfPresent(Bool.self, forKey: .claimingGuest)
        clearLoginHint = try record.decodeIfPresent(Bool.self, forKey: .clearLoginHint)
        guard link == nil || sourceLink == nil else { throw URLError(.userAuthenticationRequired) }
        if let sourceLink {
            try sourceLink.validate()
            guard authority == .vipiProduction, expectedUser == sourceLink.oldUserID else {
                throw URLError(.userAuthenticationRequired)
            }
        }
        if let link {
            try link.validate()
            guard authority == .fallsoftVipiProduction else { throw URLError(.userAuthenticationRequired) }
        }
    }
    func encode(to encoder: any Encoder) throws {
        var record = encoder.container(keyedBy: Keys.self)
        try record.encode(state, forKey: .state)
        try record.encode(verifier, forKey: .verifier)
        try record.encode(createdAt, forKey: .createdAt)
        try record.encodeIfPresent(expectedUser, forKey: .expectedUser)
        try record.encodeIfPresent(link, forKey: .link)
        try record.encodeIfPresent(sourceLink, forKey: .sourceLink)
        try record.encodeIfPresent(provider?.rawValue, forKey: .provider)
        try record.encodeIfPresent(claimingGuest, forKey: .claimingGuest)
        try record.encodeIfPresent(clearLoginHint, forKey: .clearLoginHint)
        try authority.write(to: encoder)
    }
}

struct IdentityLinkIntent: Codable {
    let accountID: UUID
    let requestID: UUID
    let oldUserID: String
    let deviceID: UUID
    let deviceSecret: String
    var expectedSharedUser: String?
    func validate() throws {
        guard oldUserID.hasPrefix("user_"), oldUserID.count <= 128,
            deviceSecret.range(of: "^[A-Za-z0-9_-]{43}$", options: .regularExpression) != nil,
            expectedSharedUser == nil || (expectedSharedUser!.hasPrefix("user_") && expectedSharedUser!.count <= 128)
        else { throw URLError(.userAuthenticationRequired) }
    }
}
struct IdentityLinkProfile: Codable {
    let id: UUID
    let username: String
    let display_name: String
}
struct IdentityLinkJournal: Codable {
    let linkFormatVersion: Int
    let intent: IdentityLinkIntent
    let candidate: VipiSession
    let verifiedProfile: IdentityLinkProfile?
    private enum CodingKeys: String, CodingKey { case linkFormatVersion, intent, candidate, verifiedProfile }
    init(intent: IdentityLinkIntent, candidate: VipiSession, verifiedProfile: IdentityLinkProfile? = nil) throws {
        self.linkFormatVersion = 1
        self.intent = intent
        self.candidate = candidate
        self.verifiedProfile = verifiedProfile
        try validate()
    }
    init(from decoder: any Decoder) throws {
        let record = try decoder.container(keyedBy: CodingKeys.self)
        linkFormatVersion = try record.decode(Int.self, forKey: .linkFormatVersion)
        intent = try record.decode(IdentityLinkIntent.self, forKey: .intent)
        candidate = try record.decode(VipiSession.self, forKey: .candidate)
        verifiedProfile = try record.decodeIfPresent(IdentityLinkProfile.self, forKey: .verifiedProfile)
        try validate()
    }
    private func validate() throws {
        try intent.validate()
        guard linkFormatVersion == 1, candidate.authority == .fallsoftVipiProduction,
            candidate.userID.hasPrefix("user_"), candidate.userID.count <= 128,
            (1...32768).contains(candidate.accessToken.count), (1...16384).contains(candidate.refreshToken.count),
            intent.expectedSharedUser == nil || intent.expectedSharedUser == candidate.userID,
            verifiedProfile == nil || verifiedProfile?.id == intent.accountID
        else { throw URLError(.userAuthenticationRequired) }
    }
}
struct IdentityLinkReceipt: Decodable {
    let request_id: UUID
    let account_id: UUID
    let authority_id: String
    let authentication_subject: String
    let binding_revision: Int
    func validate(intent: IdentityLinkIntent, candidate: VipiSession) throws {
        guard request_id == intent.requestID, account_id == intent.accountID,
            authority_id == IdentityAuthority.fallsoftVipiProduction.rawValue,
            authentication_subject == candidate.userID, binding_revision == 1
        else { throw URLError(.userAuthenticationRequired) }
    }
}

/// Email opens hosted AuthKit, which also offers the environment's enabled providers.
enum SignInProvider: String, CaseIterable, Codable, Sendable {
    case email = "authkit", google = "GoogleOAuth", apple = "AppleOAuth"

    var authMethod: SignInAuthMethod {
        switch self {
        case .email: .email
        case .google: .google
        case .apple: .apple
        }
    }
}

func signInAuthorizationURL(
    _ start: URL, provider: SignInProvider, reauthenticate: Bool, clearLoginHint: Bool = false
) throws -> URL {
    guard var parts = URLComponents(url: start, resolvingAgainstBaseURL: false) else { throw URLError(.badURL) }
    var strippedNames: Set<String> = ["provider", "max_age", "screen_hint"]
    if clearLoginHint {
        strippedNames.insert("login_hint")
    }
    var items = (parts.queryItems ?? []).filter { !strippedNames.contains($0.name) }
    // Let AuthKit select the existing account's factors for fresh authentication.
    // A direct upstream OAuth session is not proof of recent authentication.
    items.append(URLQueryItem(name: "provider", value: reauthenticate ? "authkit" : provider.rawValue))
    if reauthenticate || clearLoginHint {
        items += [URLQueryItem(name: "max_age", value: "0"), URLQueryItem(name: "screen_hint", value: "sign-in")]
    }
    parts.queryItems = items
    guard let url = parts.url else { throw URLError(.badURL) }
    return url
}

final class NoIdentityLinkRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) { completionHandler(nil) }
}
