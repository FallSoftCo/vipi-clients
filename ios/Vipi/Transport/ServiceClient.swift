import Foundation
import Security
import VipiCore

struct NoContentResponse: Decodable {}
struct MagicAuthSessionResponse: Decodable, Sendable {
    let user_id: String
    let access_token: String
    let refresh_token: String
    let client_id: String
    var first_name: String? = nil
    var last_name: String? = nil
    var name: String? = nil
    var display_name: String? = nil
}

/// ICE/TURN server entry returned by `POST /v1/calls/turn-credentials`.
struct TurnIceServer: Codable, Equatable, Hashable, Sendable {
    let urls: [String]
    let username: String?
    let credential: String?

    init(urls: [String], username: String? = nil, credential: String? = nil) {
        self.urls = urls
        self.username = username
        self.credential = credential
    }

    private enum CodingKeys: String, CodingKey {
        case urls
        case username
        case credential
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let list = try? c.decode([String].self, forKey: .urls) {
            urls = list
        } else if let single = try? c.decode(String.self, forKey: .urls) {
            urls = [single]
        } else {
            urls = []
        }
        username = try c.decodeIfPresent(String.self, forKey: .username)
        credential = try c.decodeIfPresent(String.self, forKey: .credential)
    }

    var validated: TurnIceServer? {
        let cleanUrls = urls.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { url in
            let lower = url.lowercased()
            return
                (lower.hasPrefix("stun:") || lower.hasPrefix("stuns:") || lower.hasPrefix("turn:")
                || lower.hasPrefix("turns:"))
                && url.count <= 256
        }
        guard !cleanUrls.isEmpty else { return nil }
        return TurnIceServer(urls: cleanUrls, username: username, credential: credential)
    }
}

/// Decodes Cloudflare Realtime (`ice_servers` / `iceServers`) or flat Coturn (`urls`/`username`/`credential`)
/// TURN credentials returned by `POST /v1/calls/turn-credentials`, with graceful STUN fallback.
struct TurnCredentialsResponse: Decodable, Equatable, Sendable {
    static let stunFallback: [TurnIceServer] = [
        TurnIceServer(urls: ["stun:stun.cloudflare.com:3478", "stun:stun.l.google.com:19302"])
    ]

    let iceServers: [TurnIceServer]
    let ttlSeconds: Int?

    private enum CodingKeys: String, CodingKey {
        case iceServersSnake = "ice_servers"
        case iceServersCamel = "iceServers"
        case urls
        case username
        case credential
        case ttl
        case ttlSeconds = "ttl_seconds"
    }

    init(iceServers: [TurnIceServer], ttlSeconds: Int? = nil) {
        self.iceServers = iceServers
        self.ttlSeconds = ttlSeconds
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let snake = try? c.decode([TurnIceServer].self, forKey: .iceServersSnake) {
            iceServers = snake
        } else if let camel = try? c.decode([TurnIceServer].self, forKey: .iceServersCamel) {
            iceServers = camel
        } else {
            let flatUrls: [String]
            if let list = try? c.decode([String].self, forKey: .urls) {
                flatUrls = list
            } else if let single = try? c.decode(String.self, forKey: .urls) {
                flatUrls = [single]
            } else {
                flatUrls = []
            }
            if !flatUrls.isEmpty {
                let user = try c.decodeIfPresent(String.self, forKey: .username)
                let cred = try c.decodeIfPresent(String.self, forKey: .credential)
                iceServers = [TurnIceServer(urls: flatUrls, username: user, credential: cred)]
            } else {
                iceServers = []
            }
        }
        ttlSeconds =
            (try? c.decodeIfPresent(Int.self, forKey: .ttl))
            ?? (try? c.decodeIfPresent(Int.self, forKey: .ttlSeconds))
    }

    var resolvedIceServers: [TurnIceServer] {
        let valid = iceServers.compactMap(\.validated)
        return valid.isEmpty ? Self.stunFallback : valid
    }

    var resolvedResult: TurnCredentialsResult {
        let valid = iceServers.compactMap(\.validated)
        if valid.isEmpty {
            return TurnCredentialsResult(iceServers: Self.stunFallback, ttlSeconds: nil, fromFallback: true)
        }
        return TurnCredentialsResult(iceServers: valid, ttlSeconds: ttlSeconds, fromFallback: false)
    }
}

/// Resolved ICE/TURN credentials preserving TTL and fallback provenance so calls can
/// refresh expiring TURN tokens (or transient STUN fallbacks) before ICE restarts.
struct TurnCredentialsResult: Equatable, Sendable {
    let iceServers: [TurnIceServer]
    let ttlSeconds: Int?
    let fromFallback: Bool
}
private struct ServiceErrorBody: Decodable {
    let error: String?
    let detail: String?
    let next_change_at: String?
    let home_public_url: String?
}
private final class NoServiceRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) { completionHandler(nil) }
}

@MainActor protocol ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T
}
extension ChatTransport {
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data? = nil, device: DeviceCredential? = nil,
        query: [String: String] = [:]
    ) async throws -> T {
        try await request(method, path, body: body, device: device, query: query, as: T.self)
    }

    /// Requests ephemeral Cloudflare/Coturn ICE credentials from `POST /v1/calls/turn-credentials`,
    /// preserving `ttlSeconds` and `fromFallback` provenance for mid-call TURN refresh on ICE restart.
    func fetchTurnCredentialsResult(device: DeviceCredential) async -> TurnCredentialsResult {
        do {
            let response: TurnCredentialsResponse = try await request(
                "POST",
                "/v1/calls/turn-credentials",
                body: Data("{}".utf8),
                device: device
            )
            return response.resolvedResult
        } catch {
            return TurnCredentialsResult(
                iceServers: TurnCredentialsResponse.stunFallback,
                ttlSeconds: nil,
                fromFallback: true
            )
        }
    }

    /// Requests ephemeral Cloudflare/Coturn ICE credentials from `POST /v1/calls/turn-credentials`,
    /// falling back gracefully to public STUN servers on `503` / unconfigured relay.
    func fetchTurnCredentials(device: DeviceCredential) async -> [TurnIceServer] {
        await fetchTurnCredentialsResult(device: device).iceServers
    }
}

@MainActor protocol ChatAccessTokenSource {
    func accessToken(for userID: String, rejected: String?) async throws -> String
}
extension AuthenticationManager: ChatAccessTokenSource {}

@MainActor final class ServiceClient: ChatTransport {
    private struct ServerTimeProbe: Decodable {
        let server_now_ms: Int64?
    }

    private static let quotaCap429Codes: Set<String> = [
        "daily_quota_exceeded", "quota_exceeded", "chat_features_backlog_full"
    ]
    static let maxRetryAfterSeconds: TimeInterval = 30.0
    static let default429CooldownSeconds: TimeInterval = 1.0
    static let maxRateLimitScopes = 128
    static let maxHomeCellRelocations = 1

    private var retryNotBeforeByScope: [String: TimeInterval] = [:]

    static func normalizedRateLimitScope(method: String, path: String) -> String {
        let parts = path.split(separator: "/").map(String.init)
        var normalized: [String] = []
        normalized.reserveCapacity(parts.count)
        for (idx, part) in parts.enumerated() {
            if UUID(uuidString: part) != nil {
                normalized.append("{id}")
                continue
            }
            if idx == 2, parts[0] == "v1" {
                switch parts[1] {
                case "people":
                    normalized.append(part == "by-id" ? "by-id" : "{handle}")
                    continue
                case "blocks", "conversations", "messages", "groups", "account-deletions":
                    let staticGroupSegments: Set<String> = ["skdm-requests", "invite-links"]
                    if parts[1] == "groups", staticGroupSegments.contains(part) {
                        normalized.append(part)
                    } else if parts[1] == "blocks", part == "batch" {
                        normalized.append(part)
                    } else if parts[1] == "messages", part == "pending" {
                        normalized.append(part)
                    } else if parts[1] == "groups", part == "invites" {
                        normalized.append(part)
                    } else {
                        normalized.append("{id}")
                    }
                    continue
                case "invitations":
                    normalized.append(["claim", "activate", "draft"].contains(part) ? part : "{token}")
                    continue
                case "media":
                    normalized.append(["capability", "uploads"].contains(part) ? part : "{id}")
                    continue
                default:
                    break
                }
            }
            if idx == 3, parts[0] == "v1" {
                if parts[1] == "groups", parts[2] == "invites" {
                    normalized.append("{token}")
                    continue
                }
                if parts[1] == "groups", parts[2] == "invite-links" {
                    normalized.append(["preview", "join"].contains(part) ? part : "{token}")
                    continue
                }
                if parts[1] == "people", parts[2] == "by-id" {
                    normalized.append("{id}")
                    continue
                }
                if parts[1] == "media", ["capability", "uploads"].contains(parts[2]) {
                    normalized.append("{id}")
                    continue
                }
            }
            if part.count >= 24 && part.rangeOfCharacter(from: .alphanumerics.inverted) == nil {
                normalized.append("{id}")
            } else {
                normalized.append(part)
            }
        }
        return "\(method.uppercased()) /\(normalized.joined(separator: "/"))"
    }

    private static func isRetryableGetDisconnect(_ error: URLError) -> Bool {
        switch error.code {
        case .networkConnectionLost, .cannotParseResponse:
            return true
        default:
            return false
        }
    }

    @discardableResult
    private func recordRateLimitCooldown(scope: String, retryAfter: TimeInterval, code: String) -> TimeInterval? {
        guard !Self.quotaCap429Codes.contains(code) else { return nil }
        let clamped = min(Self.maxRetryAfterSeconds, max(0.25, retryAfter))
        let jitter = max(0.0, min(0.5, retryJitter()))
        let delay = clamped + jitter
        let nowUptime = uptimeProvider()
        retryNotBeforeByScope[scope] = max(retryNotBeforeByScope[scope] ?? 0, nowUptime + delay)
        if retryNotBeforeByScope.count > Self.maxRateLimitScopes {
            let expired = retryNotBeforeByScope.filter { $0.value <= nowUptime }.map(\.key)
            for key in expired { retryNotBeforeByScope.removeValue(forKey: key) }
            if retryNotBeforeByScope.count > Self.maxRateLimitScopes {
                let oldest = retryNotBeforeByScope.sorted { $0.value < $1.value }
                    .prefix(retryNotBeforeByScope.count - Self.maxRateLimitScopes)
                for (key, _) in oldest { retryNotBeforeByScope.removeValue(forKey: key) }
            }
        }
        return delay
    }

    static func makeEphemeralSession(
        protocolClasses: [AnyClass]? = nil,
        requestTimeout: TimeInterval = 30,
        resourceTimeout: TimeInterval = 30
    ) -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.timeoutIntervalForRequest = max(25, min(90, requestTimeout))
        config.timeoutIntervalForResource = max(30, min(90, resourceTimeout))
        if let protocolClasses { config.protocolClasses = protocolClasses }
        return URLSession(configuration: config, delegate: NoServiceRedirects(), delegateQueue: nil)
    }

    static func draftInvitation(protocolClasses: [AnyClass]? = nil) async throws -> OutgoingInvitation {
        let session = makeEphemeralSession(protocolClasses: protocolClasses)
        defer { session.invalidateAndCancel() }
        let base = CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: defaultBaseURL)
        var request = URLRequest(url: URL(string: "/v1/invitations/draft", relativeTo: base)!.absoluteURL)
        request.httpMethod = "POST"
        request.timeoutInterval = 15
        let (data, response) = try await BoundedHTTPClient.data(
            for: request,
            using: session,
            maxBytes: 2048,
            overflowError: ServiceFailure(status: 0, code: "invalid_response"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
        guard response.statusCode == 200 else {
            let decoded = try? JSONDecoder().decode(ServiceErrorBody.self, from: data)
            throw ServiceFailure(
                status: response.statusCode,
                code: decoded?.error ?? "service_unavailable",
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response)
            )
        }
        return try JSONDecoder().decode(OutgoingInvitation.self, from: data)
    }

    static func startMagicAuth(email: String, protocolClasses: [AnyClass]? = nil) async throws {
        let session = makeEphemeralSession(protocolClasses: protocolClasses)
        defer { session.invalidateAndCancel() }
        let base = CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: defaultBaseURL)
        var request = URLRequest(url: URL(string: "/v1/auth/magic/start", relativeTo: base)!.absoluteURL)
        request.httpMethod = "POST"
        request.timeoutInterval = 15
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.httpBody = try JSONSerialization.data(withJSONObject: [
            "email": email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        ])
        let (data, response) = try await BoundedHTTPClient.data(
            for: request,
            using: session,
            maxBytes: 4096,
            overflowError: ServiceFailure(status: 0, code: "invalid_response"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
        guard (200...299).contains(response.statusCode) else {
            let decoded = try? JSONDecoder().decode(ServiceErrorBody.self, from: data)
            if response.statusCode == 404, decoded?.error == nil, decoded?.detail == "Not Found" {
                throw ServiceFailure(status: 404, code: "magic_auth_unavailable")
            }
            throw ServiceFailure(
                status: response.statusCode,
                code: decoded?.error ?? "service_unavailable",
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response)
            )
        }
    }

    static func verifyMagicAuth(
        email: String, code: String, protocolClasses: [AnyClass]? = nil
    ) async throws -> MagicAuthSessionResponse {
        let session = makeEphemeralSession(protocolClasses: protocolClasses)
        defer { session.invalidateAndCancel() }
        let base = CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: defaultBaseURL)
        var request = URLRequest(url: URL(string: "/v1/auth/magic/verify", relativeTo: base)!.absoluteURL)
        request.httpMethod = "POST"
        request.timeoutInterval = 15
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.httpBody = try JSONSerialization.data(withJSONObject: [
            "email": email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
            "code": code.trimmingCharacters(in: .whitespacesAndNewlines)
        ])
        let (data, response) = try await BoundedHTTPClient.data(
            for: request,
            using: session,
            maxBytes: 16_384,
            overflowError: ServiceFailure(status: 0, code: "invalid_response"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
        guard (200...299).contains(response.statusCode) else {
            let decoded = try? JSONDecoder().decode(ServiceErrorBody.self, from: data)
            if response.statusCode == 404, decoded?.error == nil, decoded?.detail == "Not Found" {
                throw ServiceFailure(status: 404, code: "magic_auth_unavailable")
            }
            throw ServiceFailure(
                status: response.statusCode,
                code: decoded?.error ?? "service_unavailable",
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response)
            )
        }
        return try JSONDecoder().decode(MagicAuthSessionResponse.self, from: data)
    }

    static let defaultBaseURL = URL(string: CellRoutingStore.activeBootstrapBaseURL)!

    enum CellAffinityOutcome: Equatable, Sendable {
        case pinned(URL)
        case unchanged(URL)
        case unavailable
        case rejected
    }

    private let authentication: any ChatAccessTokenSource
    let userID: String
    var acceptsGroupEnvelopes = false
    var advertisedGroupProtocolVersion = GroupsUpgrade.protocolVersion
    let endpoint: URL
    private let endpointProvider: @Sendable () -> URL
    private let homeCellDefaultsSuite: String?
    var onHomeCellRelocated: (@MainActor (URL) -> Void)?
    var currentEffectiveEndpoint: URL { endpointProvider() }
    private let http: URLSession
    private let eventHTTP: URLSession
    private let eventDelegate: EventSocketSessionDelegate
    private let protocolClasses: [AnyClass]?
    private let requestTimeout: TimeInterval
    private let resourceTimeout: TimeInterval
    private let serverClock: ServerClock
    private let retryJitter: @Sendable () -> TimeInterval
    private let uptimeProvider: @Sendable () -> TimeInterval
    let media: CiphertextTransport
    init(
        authentication: any ChatAccessTokenSource, userID: String,
        endpoint: URL = ServiceClient.defaultBaseURL, responseTimeout: TimeInterval = 30,
        protocolClasses: [AnyClass]? = nil,
        serverClock: ServerClock = .shared,
        retryJitter: @escaping @Sendable () -> TimeInterval = { Double.random(in: 0.0...0.5) },
        uptimeProvider: @escaping @Sendable () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        endpointProvider: (@Sendable () -> URL)? = nil,
        homeCellDefaultsSuite: String? = nil
    ) throws {
        var permitted = endpoint.scheme == "https"
        #if DEBUG
        permitted = permitted || (endpoint.scheme == "http" && endpoint.host == "127.0.0.1")
        #endif
        guard permitted, endpoint.user == nil, endpoint.password == nil, endpoint.query == nil,
            endpoint.fragment == nil,
            endpoint.path.isEmpty || endpoint.path == "/"
        else { throw ServiceFailure(status: 0, code: "invalid_service_address") }
        self.authentication = authentication
        self.userID = userID
        self.endpoint = endpoint
        let resolvedSuite =
            homeCellDefaultsSuite
            ?? (endpoint == Self.defaultBaseURL ? CellRoutingStore.appGroupIdentifier : nil)
        self.homeCellDefaultsSuite = resolvedSuite
        let resolvedProvider: @Sendable () -> URL
        if let endpointProvider {
            resolvedProvider = endpointProvider
        } else if endpoint == Self.defaultBaseURL, let resolvedSuite {
            resolvedProvider = {
                CellRoutingStore.effectiveAPIBaseURL(
                    bootstrapBaseURL: endpoint,
                    defaults: UserDefaults(suiteName: resolvedSuite)
                )
            }
        } else {
            resolvedProvider = { endpoint }
        }
        self.endpointProvider = resolvedProvider
        self.protocolClasses = protocolClasses
        self.requestTimeout = max(25, min(90, responseTimeout))
        self.resourceTimeout = max(30, min(90, responseTimeout))
        self.serverClock = serverClock
        self.retryJitter = retryJitter
        self.uptimeProvider = uptimeProvider
        media = try CiphertextTransport(
            endpoint: endpoint,
            protocolClasses: protocolClasses,
            endpointProvider: resolvedProvider
        ) {
            [authentication, userID] rejected in
            try await authentication.accessToken(for: userID, rejected: rejected)
        }
        http = Self.makeEphemeralSession(
            protocolClasses: protocolClasses,
            requestTimeout: requestTimeout,
            resourceTimeout: resourceTimeout)
        let events = URLSessionConfiguration.ephemeral
        events.urlCache = nil
        events.httpCookieStorage = nil
        events.timeoutIntervalForRequest = 30
        events.timeoutIntervalForResource = 86_400
        let delegate = EventSocketSessionDelegate()
        self.eventDelegate = delegate
        eventHTTP = URLSession(configuration: events, delegate: delegate, delegateQueue: nil)
    }
    deinit {
        http.invalidateAndCancel()
        eventHTTP.invalidateAndCancel()
    }
    var transportProtocolClasses: [AnyClass]? { protocolClasses }
    func fetchAccessToken(rejectedToken: String?) async throws -> String {
        try await authentication.accessToken(for: userID, rejected: rejectedToken)
    }
    func openEvents(device: DeviceCredential) async throws -> any ForegroundEventSocket {
        let activeBase = currentEffectiveEndpoint
        var components = URLComponents(url: activeBase, resolvingAgainstBaseURL: false)!
        components.scheme = activeBase.scheme == "https" ? "wss" : "ws"
        components.path = "/v1/events"
        let token = try await authentication.accessToken(for: userID, rejected: nil)
        try Task.checkCancellation()
        var request = URLRequest(url: components.url!)
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        request.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        request.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        request.setValue("1", forHTTPHeaderField: "X-Vipi-Chat-Events")
        request.setValue("1", forHTTPHeaderField: "X-Vipi-Delivery-Stream")
        // Always advertise chat features on /v1/events so opening the socket never clears
        // devices.chat_features_v1_until in backend/gateway and breaks live reactions.
        request.setValue("1", forHTTPHeaderField: "X-Vipi-Chat-Features")
        // Always advertise group protocol on /v1/events (matching Android ForegroundInboxEvents.kt:341)
        // so opening the socket before GET /v1/me finishes never drops group_invitations_changed,
        // group_changed, or skdm_requested for up to 3600s. Backend safely gates guest/non-v2 accounts.
        request.setValue(String(advertisedGroupProtocolVersion), forHTTPHeaderField: "X-Vipi-Group-Protocol")
        return NativeEventSocket(task: eventHTTP.webSocketTask(with: request), delegate: eventDelegate) {
            [authentication, userID] in
            _ = try await authentication.accessToken(for: userID, rejected: token)
        }
    }
    private enum RequestRetryAction {
        case retryWithToken(String)
        case retryWithHomeCell(URL)
    }

    private static func makeRequestURL(base: URL, path: String, query: [String: String]) throws -> URL {
        guard path.hasPrefix("/v1/"), !path.contains(".."), !path.contains("?"), !path.contains("#"),
            let url = URL(string: path, relativeTo: base)?.absoluteURL
        else { throw ServiceFailure(status: 0, code: "invalid_request") }
        var components = URLComponents(url: url, resolvingAgainstBaseURL: false)!
        components.queryItems =
            query.isEmpty
            ? nil : query.sorted(by: { $0.key < $1.key }).map { URLQueryItem(name: $0.key, value: $0.value) }
        guard let requestURL = components.url else { throw ServiceFailure(status: 0, code: "invalid_request") }
        return requestURL
    }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data? = nil, device: DeviceCredential? = nil,
        query: [String: String] = [:], as type: T.Type = T.self
    ) async throws -> T {
        var activeBase = currentEffectiveEndpoint
        var requestURL = try Self.makeRequestURL(base: activeBase, path: path, query: query)
        try Task.checkCancellation()
        let scope = Self.normalizedRateLimitScope(method: method, path: path)
        let nowUptime = uptimeProvider()
        if let deadline = retryNotBeforeByScope[scope] {
            if nowUptime < deadline {
                throw ServiceFailure(
                    status: 429,
                    code: "rate_limited",
                    retryAfterSeconds: ceil(deadline - nowUptime)
                )
            }
            retryNotBeforeByScope.removeValue(forKey: scope)
        }
        let startSessionGeneration = (authentication as? AuthenticationManager)?.currentSessionGeneration()
        var token = try await authentication.accessToken(for: userID, rejected: nil)
        var didFreshGetRetry = false
        var didRefreshToken = false
        var relocations = 0
        while true {
            try Task.checkCancellation()
            var request = URLRequest(url: requestURL)
            request.httpMethod = method
            request.httpBody = body
            request.cachePolicy = .reloadIgnoringLocalCacheData
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            if device != nil, method == "GET", path == "/v1/messages/pending" {
                request.setValue("1", forHTTPHeaderField: "X-Vipi-Chat-Features")
            }
            if device != nil, acceptsGroupEnvelopes, GroupsUpgrade.isEnvelopeRequest(method: method, path: path) {
                request.setValue(String(advertisedGroupProtocolVersion), forHTTPHeaderField: "X-Vipi-Group-Protocol")
            } else if GroupsUpgrade.isProtocolAdvertisementRequest(method: method, path: path) {
                request.setValue(String(GroupsUpgrade.protocolVersion), forHTTPHeaderField: "X-Vipi-Group-Protocol")
            }
            if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
            if let device {
                request.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
                request.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
            }
            let startMonoMs = ServerClock.monotonicNowMs()
            let (data, response, meta) = try await performRequestData(
                for: request, isGET: method.uppercased() == "GET", allowFreshRetry: &didFreshGetRetry)
            let endMonoMs = ServerClock.monotonicNowMs()
            if (200...299).contains(response.statusCode) {
                recordServerClockSample(
                    path: path, data: data, response: response, meta: meta,
                    expectedBaseURL: activeBase, rttMs: max(0, endMonoMs - startMonoMs))
                if response.statusCode == 204, data.isEmpty, let noContent = NoContentResponse() as? T {
                    return noContent
                }
                return try JSONDecoder().decode(T.self, from: data)
            }
            switch try await handleRequestFailure(
                status: response.statusCode, data: data, response: response,
                path: path, scope: scope, canRefreshToken: !didRefreshToken,
                canRelocateHomeCell: relocations < Self.maxHomeCellRelocations,
                activeBase: activeBase, token: token,
                startSessionGeneration: startSessionGeneration)
            {
            case .retryWithToken(let retryToken):
                didRefreshToken = true
                token = retryToken
            case .retryWithHomeCell(let relocatedURL):
                relocations += 1
                activeBase = relocatedURL
                requestURL = try Self.makeRequestURL(base: activeBase, path: path, query: query)
            }
        }
    }

    private func recordServerClockSample(
        path: String, data: Data, response: HTTPURLResponse,
        meta: BoundedHTTPClient.ResponseMeta, expectedBaseURL: URL, rttMs: Int64
    ) {
        if path == "/v1/sender-certificate",
            let probe = try? JSONDecoder().decode(ServerTimeProbe.self, from: data),
            let serverNowMs = probe.server_now_ms
        {
            serverClock.recordAuthenticatedSample(
                serverNowMs: serverNowMs,
                rttMs: rttMs,
                fromExplicitEndpoint: true,
                responseURL: response.url,
                expectedBaseURL: expectedBaseURL,
                statusCode: response.statusCode,
                wasRedirected: meta.wasRedirected,
                servedFromCache: meta.servedFromCache
            )
            return
        }
        serverClock.recordHTTPResponse(
            response,
            expectedBaseURL: expectedBaseURL,
            rttMs: rttMs,
            wasRedirected: meta.wasRedirected,
            servedFromCache: meta.servedFromCache
        )
    }

    /// Best-effort authenticated `GET /v1/cell` discovery. Gracefully tolerates `404` and
    /// `home_public_url: null` on single-cell deployments with zero user-visible error.
    func refreshHomeCellAffinity(
        device: DeviceCredential? = nil,
        defaults: UserDefaults? = nil,
        shouldCommit: (@MainActor @Sendable () -> Bool)? = nil
    ) async -> CellAffinityOutcome {
        struct CellPayload: Decodable {
            let home_public_url: String?
        }
        let targetDefaults =
            defaults ?? homeCellDefaultsSuite.flatMap { UserDefaults(suiteName: $0) }
        guard let targetDefaults else {
            return .unavailable
        }
        if defaults == nil, endpoint != Self.defaultBaseURL {
            return .unavailable
        }
        let authManager = authentication as? AuthenticationManager
        let startGeneration: UUID? = await MainActor.run {
            authManager?.currentSessionGeneration()
        }
        let payload: CellPayload
        do {
            payload = try await request("GET", CellRoutingPolicy.pathCell, device: device)
        } catch is CancellationError {
            return .unavailable
        } catch {
            return .unavailable
        }
        guard !Task.isCancelled, let rawCandidate = payload.home_public_url else {
            return .unavailable
        }
        let bootstrap = endpoint.absoluteString
        guard
            let validated = CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: rawCandidate,
                bootstrapBaseURL: bootstrap
            ),
            let validatedURL = URL(string: validated)
        else {
            return .rejected
        }
        let currentUserID = userID
        return await MainActor.run {
            guard !Task.isCancelled else { return .unavailable }
            if let shouldCommit, !shouldCommit() {
                return .unavailable
            }
            if let startGeneration, let authManager,
                !authManager.checkRefreshGeneration(startGeneration, expectedUser: currentUserID)
            {
                return .unavailable
            }
            let existing = CellRoutingStore.pinnedHomeCellURL(
                bootstrapBaseURL: bootstrap,
                defaults: targetDefaults
            )
            if existing == validated {
                return .unchanged(validatedURL)
            }
            _ = CellRoutingStore.savePinnedHomeCellURL(
                validated,
                bootstrapBaseURL: bootstrap,
                defaults: targetDefaults
            )
            return .pinned(validatedURL)
        }
    }

    private func performRequestData(
        for request: URLRequest, isGET: Bool, allowFreshRetry: inout Bool
    ) async throws -> (Data, HTTPURLResponse, BoundedHTTPClient.ResponseMeta) {
        do {
            return try await BoundedHTTPClient.dataWithMeta(
                for: request, using: http, maxBytes: 12_000_000,
                overflowError: ServiceFailure(status: 0, code: "response_too_large"),
                invalidResponseError: ServiceFailure(status: 0, code: "invalid_response"))
        } catch let urlError as URLError
            where isGET && !allowFreshRetry && !Task.isCancelled && Self.isRetryableGetDisconnect(urlError)
        {
            try Task.checkCancellation()
            allowFreshRetry = true
            let freshSession = Self.makeEphemeralSession(
                protocolClasses: protocolClasses,
                requestTimeout: requestTimeout,
                resourceTimeout: resourceTimeout)
            defer { freshSession.invalidateAndCancel() }
            var freshRequest = request
            freshRequest.cachePolicy = .reloadIgnoringLocalCacheData
            return try await BoundedHTTPClient.dataWithMeta(
                for: freshRequest, using: freshSession, maxBytes: 12_000_000,
                overflowError: ServiceFailure(status: 0, code: "response_too_large"),
                invalidResponseError: ServiceFailure(status: 0, code: "invalid_response"))
        }
    }

    private func handleRequestFailure(
        status: Int, data: Data, response: HTTPURLResponse, path: String, scope: String,
        canRefreshToken: Bool, canRelocateHomeCell: Bool, activeBase: URL, token: String,
        startSessionGeneration: UUID?
    ) async throws -> RequestRetryAction {
        let decodedError = try? JSONDecoder().decode(ServiceErrorBody.self, from: data)
        let nonRefreshable401 = ["device_revoked", "recent_sign_in_required", "guest_expired"].contains(
            decodedError?.error ?? "")
        let invitationNeedsSignIn =
            status == 401
            && ["/v1/invitations", "/v1/invitations/claim", "/v1/invitations/activate"].contains(path)
            && !nonRefreshable401
        let code = invitationNeedsSignIn ? "sign_in_required" : decodedError?.error ?? "service_unavailable"
        let retryRefDate = Date(timeIntervalSince1970: Double(serverClock.effectiveServerNowMs()) / 1_000.0)
        let rawRetryAfter = ServiceFailure.parseRetryAfter(response, now: retryRefDate)
        var effectiveRetryAfter = rawRetryAfter.map { min(Self.maxRetryAfterSeconds, max(0.0, $0)) }
        if status == 429 {
            let appliedDelay = recordRateLimitCooldown(
                scope: scope, retryAfter: rawRetryAfter ?? Self.default429CooldownSeconds, code: code)
            if let appliedDelay {
                effectiveRetryAfter = ceil(appliedDelay)
            }
        } else if status == 503, let rawRetryAfter {
            if let appliedDelay = recordRateLimitCooldown(scope: scope, retryAfter: rawRetryAfter, code: code) {
                effectiveRetryAfter = ceil(appliedDelay)
            }
        }
        if canRefreshToken, status == 401, !nonRefreshable401 {
            return .retryWithToken(try await authentication.accessToken(for: userID, rejected: token))
        }
        let headerHomeCellURL = response.value(forHTTPHeaderField: CellRoutingPolicy.headerHomeCellURL)
        let validatedCellMovedURL =
            status == 421
            ? CellRoutingPolicy.resolveCellMovedURL(
                headerValue: headerHomeCellURL,
                errorCode: decodedError?.error,
                bodyHomePublicURL: decodedError?.home_public_url,
                bootstrapBaseURL: endpoint.absoluteString
            ) : nil
        if status == 421, canRelocateHomeCell, let validated = validatedCellMovedURL,
            let relocatedURL = persistRelocatedHomeCell(
                validated,
                activeBase: activeBase,
                startSessionGeneration: startSessionGeneration
            )
        {
            return .retryWithHomeCell(relocatedURL)
        }
        let homePublicURL =
            validatedCellMovedURL
            ?? CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: decodedError?.home_public_url,
                bootstrapBaseURL: endpoint.absoluteString
            )
        throw ServiceFailure(
            status: status, code: code, nextChangeAt: decodedError?.next_change_at,
            retryAfterSeconds: effectiveRetryAfter, homePublicURL: homePublicURL)
    }

    private func persistRelocatedHomeCell(
        _ validated: String,
        activeBase: URL,
        startSessionGeneration: UUID?
    ) -> URL? {
        guard !Task.isCancelled,
            let validatedURL = URL(string: validated),
            validatedURL != activeBase,
            let suite = homeCellDefaultsSuite,
            let targetDefaults = UserDefaults(suiteName: suite)
        else { return nil }
        if let startSessionGeneration, let authManager = authentication as? AuthenticationManager,
            !authManager.checkRefreshGeneration(startSessionGeneration, expectedUser: userID)
        {
            return nil
        }
        let bootstrap = endpoint.absoluteString
        let previous = CellRoutingStore.pinnedHomeCellURL(
            bootstrapBaseURL: bootstrap,
            defaults: targetDefaults
        )
        guard
            CellRoutingStore.savePinnedHomeCellURL(
                validated,
                bootstrapBaseURL: bootstrap,
                defaults: targetDefaults
            ) != nil
        else { return nil }
        if previous != validated {
            onHomeCellRelocated?(validatedURL)
        }
        return validatedURL
    }
}
