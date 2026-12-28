import Foundation
import VipiCore

/// Authenticated device header credentials for `/v1/broadcasts` requests without coupling to `Auth`.
public struct BroadcastsDeviceHeaders: Equatable, Hashable, Sendable {
    public let deviceId: UUID
    public let deviceSecret: String

    public init(deviceId: UUID, deviceSecret: String) {
        self.deviceId = deviceId
        self.deviceSecret = deviceSecret
    }
}

/// Supplies bearer access tokens to `BroadcastsApiClient`.
@MainActor
public protocol BroadcastsTokenProviding {
    func accessToken(rejectedToken: String?) async throws -> String
}

/// Closure-backed adapter conforming to `BroadcastsTokenProviding`.
@MainActor
public final class ClosureBroadcastsTokenProvider: BroadcastsTokenProviding {
    private let resolver: @MainActor (String?) async throws -> String

    public init(_ resolver: @escaping @MainActor (String?) async throws -> String) {
        self.resolver = resolver
    }

    public func accessToken(rejectedToken: String?) async throws -> String {
        try await resolver(rejectedToken)
    }
}

/// Structured wire or protocol error raised by `BroadcastsApiClient`.
public struct BroadcastsApiError: Error, Equatable, Sendable {
    public let status: Int
    public let code: String
    public let retryAfterSeconds: TimeInterval?

    public init(status: Int, code: String, retryAfterSeconds: TimeInterval? = nil) {
        self.status = status
        self.code = code
        self.retryAfterSeconds = retryAfterSeconds
    }

    public var isUnauthorized: Bool { status == 401 }
    public var isForbidden: Bool { status == 403 }
    public var isConflict: Bool { status == 409 }
    public var isGone: Bool { status == 410 }
    public var isPayloadTooLarge: Bool { status == 413 }
    public var isRateLimited: Bool { status == 429 }
}

/// Live personal-circle Sender-Key broadcast wire client aligned byte-for-byte with `vipi-backend`
/// (`723bb874`: `POST /v1/broadcasts`, `GET /v1/broadcasts`, `POST /v1/broadcasts/ack`).
///
/// Security & architecture invariants:
/// - Routes all HTTP via redirect-refusing `ServiceClient.makeEphemeralSession` and bounded
///   `BoundedHTTPClient.dataWithMeta` (`URLSession.shared` is never used).
/// - Outbound JSON is generated strictly by `BroadcastsWireCodec` (`silent = true`, `ttl <= 86,400`,
///   zero `sender_id` or `sender_device_id` on the wire).
/// - Inbound JSON is validated strictly by `BroadcastsWireCodec`, failing closed on any leaked
///   sender metadata, unexpected fields, invalid `distribution_hash`, or non-silent payload.
/// - Enforces per-scope `429` / `503` `Retry-After` cooldowns, 1-shot `401` token refresh, and
///   explicit `410` expiry signaling.
@MainActor
public final class BroadcastsApiClient {
    public static let defaultBaseURL = URL(string: CellRoutingPolicy.defaultBootstrapBaseURL)!
    public static let pathBroadcasts = "/v1/broadcasts"
    public static let pathBroadcastsAck = "/v1/broadcasts/ack"

    private static let scopeSend = "broadcasts-send"
    private static let scopeRead = "broadcasts-read"
    private static let scopeAck = "broadcasts-ack"
    private static let maxWireResponseBytes = 10_485_760
    private static let default429CooldownSeconds: TimeInterval = 1.0
    private static let maxCooldownSeconds: TimeInterval = 30.0
    private static let nonRefreshable401Codes: Set<String> = [
        "device_revoked",
        "recent_sign_in_required",
        "guest_expired"
    ]

    private let tokenProvider: any BroadcastsTokenProviding
    public let endpoint: URL
    private let session: URLSession
    private let protocolClasses: [AnyClass]?
    private let uptimeProvider: @Sendable () -> TimeInterval
    private var retryNotBeforeByScope: [String: TimeInterval] = [:]

    public init(
        tokenProvider: any BroadcastsTokenProviding,
        endpoint: URL = BroadcastsApiClient.defaultBaseURL,
        protocolClasses: [AnyClass]? = nil,
        allowCleartextLoopbackForTests: Bool = false,
        uptimeProvider: @escaping @Sendable () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) throws {
        var permitted = endpoint.scheme == "https"
        #if DEBUG
        permitted = permitted || (endpoint.scheme == "http" && endpoint.host == "127.0.0.1")
        #endif
        if allowCleartextLoopbackForTests && endpoint.scheme == "http" && endpoint.host == "127.0.0.1" {
            permitted = true
        }
        guard permitted,
            endpoint.user == nil,
            endpoint.password == nil,
            endpoint.query == nil,
            endpoint.fragment == nil,
            endpoint.path.isEmpty || endpoint.path == "/"
        else {
            throw BroadcastsApiError(status: 0, code: "invalid_service_address")
        }
        self.tokenProvider = tokenProvider
        self.endpoint = endpoint
        self.protocolClasses = protocolClasses
        self.uptimeProvider = uptimeProvider
        self.session = ServiceClient.makeEphemeralSession(
            protocolClasses: protocolClasses,
            requestTimeout: 25,
            resourceTimeout: 30
        )
    }

    deinit {
        session.invalidateAndCancel()
    }

    /// Validates and submits `POST /v1/broadcasts`, returning the validated server receipt.
    public func buildAndSendBroadcast(
        broadcastId: String,
        ciphertext: Data,
        recipients: [BroadcastRecipientWireTarget],
        actorId: String,
        actorDevice: BroadcastsDeviceHeaders,
        distributionId: String? = nil,
        circleSlot: Int? = nil,
        kind: String? = nil,
        mediaBlobId: String? = nil,
        ttlSeconds: Int = BroadcastsPolicy.defaultTtlSeconds
    ) async throws -> BroadcastSendReceipt {
        let requestResult = BroadcastsWireCodec.validateAndBuildSendRequest(
            broadcastId: broadcastId,
            ciphertext: ciphertext,
            recipients: recipients,
            actorId: actorId,
            actorDeviceId: actorDevice.deviceId.uuidString.lowercased(),
            distributionId: distributionId,
            circleSlot: circleSlot,
            kind: kind,
            mediaBlobId: mediaBlobId,
            ttlSeconds: ttlSeconds,
            silent: true
        )
        switch requestResult {
        case .err(let code):
            throw BroadcastsApiError(status: 400, code: code)
        case .ok(let validated):
            return try await sendBroadcast(validated, device: actorDevice)
        }
    }

    /// Submits an already-validated `BroadcastSendRequest` to `POST /v1/broadcasts`.
    public func sendBroadcast(
        _ request: BroadcastSendRequest,
        device: BroadcastsDeviceHeaders
    ) async throws -> BroadcastSendReceipt {
        guard request.silent else {
            throw BroadcastsApiError(status: 400, code: "broadcast_must_be_silent")
        }
        let jsonBody = BroadcastsWireCodec.encodeSendRequestJson(request)
        let rawResponse = try await exchangeRawJson(
            method: "POST",
            path: Self.pathBroadcasts,
            scope: Self.scopeSend,
            device: device,
            query: [:],
            jsonBody: jsonBody
        )
        switch BroadcastsWireCodec.decodeSendReceiptJson(rawResponse) {
        case .err(let code):
            throw BroadcastsApiError(status: 502, code: code)
        case .ok(let receipt):
            return receipt
        }
    }

    /// Fetches one keyset-paginated batch from `GET /v1/broadcasts`.
    public func fetchBroadcasts(
        device: BroadcastsDeviceHeaders,
        limit: Int = BroadcastsPolicy.defaultFetchLimit,
        after: String? = nil
    ) async throws -> BroadcastFetchResponse {
        let validatedLimit: Int
        switch BroadcastsWireCodec.validateFetchQuery(limit: limit, after: after) {
        case .err(let code):
            throw BroadcastsApiError(status: 400, code: code)
        case .ok(let validated):
            validatedLimit = validated
        }
        var query: [String: String] = ["limit": String(validatedLimit)]
        if let cursor = after {
            query["after"] = cursor
        }
        let rawResponse = try await exchangeRawJson(
            method: "GET",
            path: Self.pathBroadcasts,
            scope: Self.scopeRead,
            device: device,
            query: query,
            jsonBody: nil
        )
        switch BroadcastsWireCodec.decodeFetchResponseJson(rawResponse) {
        case .err(let code):
            throw BroadcastsApiError(status: 502, code: code)
        case .ok(let response):
            return response
        }
    }

    /// Drains up to `maxPages` pages of unexpired broadcasts from `GET /v1/broadcasts`.
    public func fetchAllPendingBroadcasts(
        device: BroadcastsDeviceHeaders,
        pageLimit: Int = BroadcastsPolicy.defaultFetchLimit,
        maxPages: Int = 5
    ) async throws -> [BroadcastWireItem] {
        let safeMaxPages = min(max(maxPages, 1), 20)
        var collected: [BroadcastWireItem] = []
        var seenIds: Set<String> = []
        var cursor: String?
        for _ in 0..<safeMaxPages {
            try Task.checkCancellation()
            let page = try await fetchBroadcasts(device: device, limit: pageLimit, after: cursor)
            for item in page.broadcasts where seenIds.insert(item.broadcastId).inserted {
                collected.append(item)
            }
            guard page.hasMore, let next = page.nextCursor, next != cursor else {
                break
            }
            cursor = next
        }
        return collected
    }

    /// Acknowledges consumed broadcast deliveries via `POST /v1/broadcasts/ack`.
    public func ackBroadcasts(
        _ broadcastIds: [String],
        device: BroadcastsDeviceHeaders
    ) async throws -> BroadcastAckResponse {
        let ackReq: BroadcastAckRequest
        switch BroadcastsWireCodec.validateAndBuildAckRequest(broadcastIds: broadcastIds) {
        case .err(let code):
            throw BroadcastsApiError(status: 400, code: code)
        case .ok(let validated):
            ackReq = validated
        }
        let jsonBody = BroadcastsWireCodec.encodeAckRequestJson(ackReq)
        let rawResponse = try await exchangeRawJson(
            method: "POST",
            path: Self.pathBroadcastsAck,
            scope: Self.scopeAck,
            device: device,
            query: [:],
            jsonBody: jsonBody
        )
        switch BroadcastsWireCodec.decodeAckResponseJson(rawResponse) {
        case .err(let code):
            throw BroadcastsApiError(status: 502, code: code)
        case .ok(let response):
            return response
        }
    }

    /// Single-delivery convenience wrapper around `POST /v1/broadcasts/ack`.
    public func ackBroadcast(
        _ broadcastId: String,
        device: BroadcastsDeviceHeaders
    ) async throws -> BroadcastAckResponse {
        try await ackBroadcasts([broadcastId], device: device)
    }

    private func exchangeRawJson(
        method: String,
        path: String,
        scope: String,
        device: BroadcastsDeviceHeaders,
        query: [String: String],
        jsonBody: String?
    ) async throws -> String {
        try enforceRateLimitCooldown(scope: scope)
        var token = try await fetchToken(rejectedToken: nil)
        for attempt in 0...1 {
            try Task.checkCancellation()
            let request = try buildURLRequest(
                method: method,
                path: path,
                query: query,
                jsonBody: jsonBody,
                token: token,
                device: device
            )
            let (data, response, _) = try await BoundedHTTPClient.dataWithMeta(
                for: request,
                using: session,
                maxBytes: Self.maxWireResponseBytes,
                overflowError: BroadcastsApiError(status: 502, code: "response_too_large"),
                invalidResponseError: BroadcastsApiError(status: 502, code: "invalid_response")
            )
            let cacheControl = (response.value(forHTTPHeaderField: "Cache-Control") ?? "").lowercased()
            if (200...299).contains(response.statusCode), cacheControl.contains("public") {
                throw BroadcastsApiError(status: 502, code: "unsafe_public_cache_header")
            }
            guard let bodyText = String(data: data, encoding: .utf8) else {
                throw BroadcastsApiError(status: 502, code: "invalid_utf8_response")
            }
            if (200...299).contains(response.statusCode) {
                return bodyText
            }
            let errorCode = Self.extractServerErrorCode(rawBody: bodyText, status: response.statusCode)
            let retryAfter = Self.parseRetryAfterSeconds(response)
            if response.statusCode == 429 || response.statusCode == 503 {
                recordRateLimitCooldown(scope: scope, retryAfter: retryAfter)
            }
            if attempt == 0,
                response.statusCode == 401,
                !Self.nonRefreshable401Codes.contains(errorCode)
            {
                token = try await fetchToken(rejectedToken: token)
                continue
            }
            throw BroadcastsApiError(
                status: response.statusCode,
                code: errorCode,
                retryAfterSeconds: retryAfter
            )
        }
        throw BroadcastsApiError(status: 401, code: "sign_in_required")
    }

    private func fetchToken(rejectedToken: String?) async throws -> String {
        do {
            let resolved = try await tokenProvider.accessToken(rejectedToken: rejectedToken)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if resolved.isEmpty {
                throw BroadcastsApiError(status: 401, code: "sign_in_required")
            }
            return resolved
        } catch let cancellation as CancellationError {
            throw cancellation
        } catch let apiError as BroadcastsApiError {
            throw apiError
        } catch {
            throw BroadcastsApiError(status: 401, code: "sign_in_required")
        }
    }

    private func enforceRateLimitCooldown(scope: String) throws {
        let now = uptimeProvider()
        if let deadline = retryNotBeforeByScope[scope] {
            if now < deadline {
                throw BroadcastsApiError(
                    status: 429,
                    code: "rate_limited",
                    retryAfterSeconds: ceil(deadline - now)
                )
            }
            retryNotBeforeByScope.removeValue(forKey: scope)
        }
    }

    private func recordRateLimitCooldown(scope: String, retryAfter: TimeInterval?) {
        let clamped = min(Self.maxCooldownSeconds, max(0.25, retryAfter ?? Self.default429CooldownSeconds))
        let now = uptimeProvider()
        retryNotBeforeByScope[scope] = max(retryNotBeforeByScope[scope] ?? 0, now + clamped)
    }

    private func buildURLRequest(
        method: String,
        path: String,
        query: [String: String],
        jsonBody: String?,
        token: String,
        device: BroadcastsDeviceHeaders
    ) throws -> URLRequest {
        let activeBase =
            endpoint == Self.defaultBaseURL
            ? CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: endpoint)
            : endpoint
        guard path.hasPrefix("/v1/"),
            !path.contains(".."),
            !path.contains("?"),
            !path.contains("#"),
            let relativeURL = URL(string: path, relativeTo: activeBase)?.absoluteURL,
            var components = URLComponents(url: relativeURL, resolvingAgainstBaseURL: false)
        else {
            throw BroadcastsApiError(status: 400, code: "invalid_request")
        }
        if !query.isEmpty {
            components.queryItems = query.sorted { $0.key < $1.key }.map {
                URLQueryItem(name: $0.key, value: $0.value)
            }
        }
        guard let requestURL = components.url else {
            throw BroadcastsApiError(status: 400, code: "invalid_request")
        }
        var request = URLRequest(url: requestURL)
        request.httpMethod = method
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        request.setValue(device.deviceId.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        request.setValue(device.deviceSecret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("no-store", forHTTPHeaderField: "Cache-Control")
        if let jsonBody {
            request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            request.httpBody = Data(jsonBody.utf8)
        }
        return request
    }

    private static func extractServerErrorCode(rawBody: String, status: Int) -> String {
        if case .objVal(let entries)? = BroadcastJson.parse(rawBody) {
            if let err = entries["error"]?.strictString(), !err.isEmpty {
                return err
            }
            if let detail = entries["detail"]?.strictString(), !detail.isEmpty {
                return detail
            }
        }
        switch status {
        case 401: return "sign_in_required"
        case 403: return "full_account_required"
        case 409: return "broadcast_id_conflict"
        case 410: return "broadcast_gone"
        case 413: return "broadcast_payload_too_large"
        case 429: return "too_many_requests"
        default: return "service_unavailable"
        }
    }

    private static func parseRetryAfterSeconds(_ response: HTTPURLResponse) -> TimeInterval? {
        guard
            let raw = response.value(forHTTPHeaderField: "Retry-After")?
                .trimmingCharacters(in: .whitespacesAndNewlines),
            !raw.isEmpty
        else {
            return nil
        }
        if let seconds = Double(raw) {
            return min(max(0, seconds), 300)
        }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
        if let targetDate = formatter.date(from: raw) {
            return min(max(0, targetDate.timeIntervalSinceNow), 300)
        }
        return nil
    }
}
