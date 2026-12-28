import Foundation
import VipiCore

/// Monotonic-anchored server clock preventing `-15m` / skewed device clocks from breaking
/// broadcast TTLs or DM ordering while never extending expired sealed-sender certificates.
final class ServerClock: @unchecked Sendable {
    static let shared = ServerClock()
    static let maxRTTMs: Int64 = 10_000
    static let maxWallJumpMs: Int64 = 30_000
    static let explicitSamplePreferenceMs: Int64 = 10 * 60 * 1_000
    static let minPlausibleServerMs: Int64 = 1_700_000_000_000  // 2023-11-14T22:13:20Z
    static let maxPlausibleServerMs: Int64 = 4_102_444_800_000  // 2100-01-01T00:00:00Z
    static let trustedHost = URL(string: CellRoutingPolicy.defaultBootstrapBaseURL)!.host!

    private static let httpDateLock = NSLock()
    private static let httpDateFormatters: [DateFormatter] = [
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEEE, dd-MMM-yy HH:mm:ss zzz",
        "EEE MMM d HH:mm:ss yyyy"
    ].map { format in
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = TimeZone(secondsFromGMT: 0)
        fmt.dateFormat = format
        return fmt
    }

    private let configuredHost: String
    private let lock = NSLock()
    private var anchorServerNowMs: Int64?
    private var anchorHost: String?
    private var anchorPort: Int?
    private var wallAtSyncMs: Int64 = 0
    private var monoAtSyncMs: Int64 = 0
    private var lastExplicitMonoMs: Int64?

    init(trustedHost: String = ServerClock.trustedHost) {
        self.configuredHost = trustedHost.lowercased()
    }

    static func monotonicNowMs() -> Int64 {
        Int64((ProcessInfo.processInfo.systemUptime * 1_000).rounded())
    }

    static func wallNowMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1_000)
    }

    static func normalizedPort(for url: URL) -> Int? {
        if let port = url.port { return port }
        switch url.scheme?.lowercased() {
        case "https": return 443
        case "http": return 80
        default: return nil
        }
    }

    private static func parseHTTPDate(_ raw: String) -> Date? {
        httpDateLock.withLock {
            for fmt in httpDateFormatters {
                if let date = fmt.date(from: raw) { return date }
            }
            return nil
        }
    }

    private func clearLocked() {
        anchorServerNowMs = nil
        anchorHost = nil
        anchorPort = nil
        wallAtSyncMs = 0
        monoAtSyncMs = 0
        lastExplicitMonoMs = nil
    }

    func reset() {
        lock.withLock { clearLocked() }
    }

    func recordHTTPResponse(
        _ response: HTTPURLResponse,
        expectedBaseURL: URL,
        rttMs: Int64,
        wasRedirected: Bool = false,
        servedFromCache: Bool = false,
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) {
        guard (200...299).contains(response.statusCode),
            !wasRedirected,
            !servedFromCache
        else { return }
        // Fail closed on any Age header other than strictly "0" (reject malformed, comma-joined, or positive Age).
        if let ageRaw = response.value(forHTTPHeaderField: "Age") {
            let trimmed = ageRaw.trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmed == "0" else { return }
        }
        guard
            let dateHeader = response.value(forHTTPHeaderField: "Date")?
                .trimmingCharacters(in: .whitespacesAndNewlines),
            let parsed = Self.parseHTTPDate(dateHeader)
        else { return }
        let serverMs = Int64((parsed.timeIntervalSince1970 * 1_000).rounded())
        recordAuthenticatedSample(
            serverNowMs: serverMs,
            rttMs: rttMs,
            fromExplicitEndpoint: false,
            responseURL: response.url,
            expectedBaseURL: expectedBaseURL,
            statusCode: response.statusCode,
            wasRedirected: wasRedirected,
            servedFromCache: servedFromCache,
            localWallMs: localWallMs,
            monoMs: monoMs
        )
    }

    func recordAuthenticatedSample(
        serverNowMs: Int64,
        rttMs: Int64,
        fromExplicitEndpoint: Bool,
        responseURL: URL?,
        expectedBaseURL: URL? = nil,
        statusCode: Int = 200,
        wasRedirected: Bool = false,
        servedFromCache: Bool = false,
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) {
        let baseURL = expectedBaseURL ?? responseURL
        guard (200...299).contains(statusCode),
            !wasRedirected,
            !servedFromCache,
            (Self.minPlausibleServerMs...Self.maxPlausibleServerMs).contains(serverNowMs),
            rttMs >= 0, rttMs <= Self.maxRTTMs,
            let responseURL,
            let baseURL,
            responseURL.scheme?.lowercased() == "https",
            baseURL.scheme?.lowercased() == "https",
            let responseHost = responseURL.host?.lowercased(),
            let baseHost = baseURL.host?.lowercased(),
            responseHost == baseHost,
            CellRoutingPolicy.isTrustedAPIHost(responseHost, bootstrapBaseURL: "https://\(configuredHost)"),
            let responsePort = Self.normalizedPort(for: responseURL),
            let basePort = Self.normalizedPort(for: baseURL),
            responsePort == basePort
        else { return }
        let halfRTT = rttMs / 2
        guard serverNowMs <= Int64.max - halfRTT else { return }
        let anchored = serverNowMs + halfRTT
        guard (Self.minPlausibleServerMs...Self.maxPlausibleServerMs).contains(anchored) else { return }
        lock.withLock {
            if let existingHost = anchorHost, existingHost != responseHost || anchorPort != responsePort {
                clearLocked()
            }
            if !fromExplicitEndpoint, let explicitMono = lastExplicitMonoMs,
                monoMs >= explicitMono, (monoMs - explicitMono) < Self.explicitSamplePreferenceMs
            {
                return
            }
            anchorServerNowMs = anchored
            anchorHost = responseHost
            anchorPort = responsePort
            wallAtSyncMs = localWallMs
            monoAtSyncMs = monoMs
            if fromExplicitEndpoint {
                lastExplicitMonoMs = monoMs
            }
        }
    }

    func anchoredServerNowMs(
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) -> Int64? {
        lock.withLock {
            guard let anchor = anchorServerNowMs else { return nil }
            guard monoMs >= monoAtSyncMs else {
                clearLocked()
                return nil
            }
            let monoDelta = monoMs - monoAtSyncMs
            let wallDelta = localWallMs.subtractingReportingOverflow(wallAtSyncMs)
            guard !wallDelta.overflow else {
                clearLocked()
                return nil
            }
            let drift =
                wallDelta.partialValue >= monoDelta
                ? wallDelta.partialValue.subtractingReportingOverflow(monoDelta)
                : monoDelta.subtractingReportingOverflow(wallDelta.partialValue)
            if drift.overflow || drift.partialValue > Self.maxWallJumpMs {
                clearLocked()
                return nil
            }
            guard anchor <= Int64.max - monoDelta else {
                clearLocked()
                return nil
            }
            return anchor + monoDelta
        }
    }

    func effectiveServerNowMs(
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) -> Int64 {
        anchoredServerNowMs(localWallMs: localWallMs, monoMs: monoMs) ?? localWallMs
    }

    var serverClockOffsetMs: Int64 { offsetMs() }

    func offsetMs(
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) -> Int64 {
        effectiveServerNowMs(localWallMs: localWallMs, monoMs: monoMs) - localWallMs
    }

    /// Never extends expired sealed-sender certificate validity via negative server offset.
    func sealedCertCheckNowMs(
        localWallMs: Int64 = ServerClock.wallNowMs(),
        monoMs: Int64 = ServerClock.monotonicNowMs()
    ) -> Int64 {
        max(localWallMs, effectiveServerNowMs(localWallMs: localWallMs, monoMs: monoMs))
    }
}
