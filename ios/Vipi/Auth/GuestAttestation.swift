import CryptoKit
import DeviceCheck
import Foundation
import os

/// Canonical protocol constants mirroring `qa/protocol/attestation-v1.json`.
enum GuestAttestationProtocol {
    static let version = 1
    static let challengeMethod = "POST"
    static let challengePath = "/v1/guest/challenge"
    static let challengeStatus = 200
    static let challengeRequestFields: Set<String> = ["device_id", "platform"]
    static let challengeResponseFields: Set<String> = ["challenge_id", "nonce", "expires_at"]
    static let sessionFields: Set<String> = [
        "attestation_token",
        "attestation_provider",
        "attestation_challenge_id",
        "attestation_key_id"
    ]
    static let provider = "app_attest"
    static let platform = "ios"
    static let teamID = "3TNL2455JT"
    static let bundleID = "co.fallsoft.vipi"
    static let requestTimeoutSeconds: TimeInterval = 5
}

struct GuestAttestationPayload: Equatable, Sendable {
    let token: String
    let provider: String
    let challengeID: String
    let keyID: String
}

struct GuestAttestationChallenge: Equatable, Sendable {
    let challengeID: String
    let nonce: String
    let expiresAt: String

    static func parse(data: Data) throws -> GuestAttestationChallenge {
        struct WireResponse: Decodable {
            let challenge_id: String
            let nonce: String
            let expires_at: String
        }
        let decoded = try JSONDecoder().decode(WireResponse.self, from: data)
        let challengeID = decoded.challenge_id.trimmingCharacters(in: .whitespacesAndNewlines)
        let nonce = decoded.nonce.trimmingCharacters(in: .whitespacesAndNewlines)
        let expiresAt = decoded.expires_at.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !challengeID.isEmpty, challengeID.count <= 128,
            !nonce.isEmpty, nonce.count <= 512,
            !expiresAt.isEmpty, expiresAt.count <= 128
        else {
            throw ServiceFailure(status: 0, code: "invalid_response")
        }
        return GuestAttestationChallenge(
            challengeID: challengeID,
            nonce: nonce,
            expiresAt: expiresAt
        )
    }
}

protocol AppAttestDriving: Sendable {
    var isSupported: Bool { get }
    func generateKey() async throws -> String
    func attestKey(_ keyID: String, clientDataHash: Data) async throws -> Data
}

struct SystemAppAttestDriver: AppAttestDriving {
    var isSupported: Bool {
        DCAppAttestService.shared.isSupported
    }

    func generateKey() async throws -> String {
        try await withCheckedThrowingContinuation { continuation in
            DCAppAttestService.shared.generateKey { keyID, error in
                if let error {
                    continuation.resume(throwing: error)
                } else if let keyID {
                    continuation.resume(returning: keyID)
                } else {
                    continuation.resume(throwing: DCError(.unknownSystemFailure))
                }
            }
        }
    }

    func attestKey(_ keyID: String, clientDataHash: Data) async throws -> Data {
        try await withCheckedThrowingContinuation { continuation in
            DCAppAttestService.shared.attestKey(keyID, clientDataHash: clientDataHash) { object, error in
                if let error {
                    continuation.resume(throwing: error)
                } else if let object {
                    continuation.resume(returning: object)
                } else {
                    continuation.resume(throwing: DCError(.unknownSystemFailure))
                }
            }
        }
    }
}

/// Hardware-backed Apple App Attest client for `POST /v1/guest/sessions`.
/// Returns `nil` gracefully on Simulator, unsupported OS, challenge timeout, or DeviceCheck errors
/// so `"off"` / `"monitor"` modes never block onboarding. Never logs nonce, keyID, or attestationObject.
struct GuestAttestationClient: Sendable {
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "guest-attest")
    private let driver: any AppAttestDriving
    private let challengeTimeout: TimeInterval
    private let attestTimeout: TimeInterval
    private let challengeFetcher: @Sendable (UUID) async -> GuestAttestationChallenge?

    init(
        driver: any AppAttestDriving = SystemAppAttestDriver(),
        challengeTimeout: TimeInterval = GuestAttestationProtocol.requestTimeoutSeconds,
        attestTimeout: TimeInterval = GuestAttestationProtocol.requestTimeoutSeconds,
        challengeFetcher: @escaping @Sendable (UUID) async -> GuestAttestationChallenge?
    ) {
        self.driver = driver
        self.challengeTimeout = challengeTimeout
        self.attestTimeout = attestTimeout
        self.challengeFetcher = challengeFetcher
    }

    static func clientDataHash(forNonce nonce: String) -> Data {
        Data(SHA256.hash(data: Data(nonce.utf8)))
    }

    func attest(deviceID: UUID) async -> GuestAttestationPayload? {
        guard !Task.isCancelled, driver.isSupported else { return nil }
        let fetcher = challengeFetcher
        guard
            let challenge = await Self.runWithTimeout(
                seconds: challengeTimeout,
                operation: { await fetcher(deviceID) }
            )
        else {
            return nil
        }
        guard !Task.isCancelled else { return nil }

        let activeDriver = driver
        guard
            let keyID = await Self.runWithTimeout(
                seconds: attestTimeout,
                operation: {
                    do {
                        return try await activeDriver.generateKey()
                    } catch {
                        Self.logFailure(stage: "generate_key", error: error)
                        return nil
                    }
                }
            )
        else {
            return nil
        }
        guard !Task.isCancelled, !keyID.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }

        let clientHash = Self.clientDataHash(forNonce: challenge.nonce)
        guard
            let attestationObject = await Self.runWithTimeout(
                seconds: attestTimeout,
                operation: {
                    do {
                        return try await activeDriver.attestKey(keyID, clientDataHash: clientHash)
                    } catch {
                        Self.logFailure(stage: "attest_key", error: error)
                        return nil
                    }
                }
            ),
            !attestationObject.isEmpty
        else {
            return nil
        }
        guard !Task.isCancelled else { return nil }

        return GuestAttestationPayload(
            token: attestationObject.base64EncodedString(),
            provider: GuestAttestationProtocol.provider,
            challengeID: challenge.challengeID,
            keyID: keyID
        )
    }

    private final class TimeoutGate<T: Sendable>: @unchecked Sendable {
        private let lock = NSLock()
        private var continuation: CheckedContinuation<T?, Never>?
        private var workTask: Task<Void, Never>?
        private var timerTask: Task<Void, Never>?
        private var finished = false

        func start(
            continuation: CheckedContinuation<T?, Never>,
            seconds: TimeInterval,
            operation: @escaping @Sendable () async -> T?
        ) {
            let alreadyFinished: Bool = lock.withLock {
                if finished { return true }
                self.continuation = continuation
                return false
            }
            if alreadyFinished {
                continuation.resume(returning: nil)
                return
            }
            let work = Task { [weak self] in
                let value = await operation()
                self?.finish(with: value)
            }
            let timer = Task { [weak self] in
                guard (try? await Task.sleep(for: .seconds(seconds))) != nil else { return }
                self?.finish(with: nil)
            }
            let tasksToCancel: (Task<Void, Never>?, Task<Void, Never>?) = lock.withLock {
                if finished {
                    return (work, timer)
                }
                workTask = work
                timerTask = timer
                return (nil, nil)
            }
            tasksToCancel.0?.cancel()
            tasksToCancel.1?.cancel()
        }

        func cancel() {
            finish(with: nil)
        }

        private func finish(with value: T?) {
            let pending: (CheckedContinuation<T?, Never>?, Task<Void, Never>?, Task<Void, Never>?) =
                lock.withLock {
                    guard !finished else { return (nil, nil, nil) }
                    finished = true
                    let cont = continuation
                    let work = workTask
                    let timer = timerTask
                    continuation = nil
                    workTask = nil
                    timerTask = nil
                    return (cont, work, timer)
                }
            pending.1?.cancel()
            pending.2?.cancel()
            pending.0?.resume(returning: value)
        }
    }

    private static func runWithTimeout<T: Sendable>(
        seconds: TimeInterval,
        operation: @escaping @Sendable () async -> T?
    ) async -> T? {
        guard !Task.isCancelled else { return nil }
        let capped = min(
            30,
            max(0.01, seconds.isFinite ? seconds : GuestAttestationProtocol.requestTimeoutSeconds)
        )
        let gate = TimeoutGate<T>()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                gate.start(continuation: continuation, seconds: capped, operation: operation)
            }
        } onCancel: {
            gate.cancel()
        }
    }

    private static func logFailure(stage: String, error: any Error) {
        if let dcError = error as? DCError {
            logger.notice(
                "guest_attest_failed stage=\(stage, privacy: .public) code=\(dcError.code.rawValue, privacy: .public)"
            )
        } else {
            logger.notice("guest_attest_failed stage=\(stage, privacy: .public)")
        }
    }
}
