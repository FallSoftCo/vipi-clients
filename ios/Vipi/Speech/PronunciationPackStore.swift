import Darwin
import Foundation
import Observation
import os
import VipiCore

/// Ownership: Independent background installer for Vipi's universal clean-room v3 pronunciation
/// bundle (`45.7 MB` total across all 21 languages: `43.70 MB` Dual-Head v3 + `2.01 MB` Head-C +
/// `tokens_v3.txt`), pre-fetched alongside language preparation so the first triple-tap works
/// immediately offline with zero download prompt.
/// Threading: `@MainActor @Observable`; streaming downloads run on `VerifiedFileDownloader`.
/// Security: Unauthenticated HTTPS CDN (`redirectPolicy: .refuseAll`), exact byte-size + streaming
/// SHA-256 verification, atomic `rename` publish, backup-excluded, and wiped on `AccountDeletion`.
@MainActor @Observable final class PronunciationPackStore {
    static let shared = PronunciationPackStore()

    nonisolated static let defaultCdnBaseURL = URL(string: "https://voices.mambovipi.app/pron-v3")!
    nonisolated static let tokensV3Bytes: Int64 = 555
    nonisolated static let tokensV3Sha256 = "1942e5d4fcf24df6e817d21c68a049f2eba343fdea827f796dc90e793d55a98c"

    struct UniversalV3Spec: Equatable, Sendable {
        var id: String = "vipi-pron-dualhead-v3"
        var headCID: String = "vipi-pron-headc-v3"
        var dualHeadPath: String = "vipi-pron-dualhead-v3.int8.onnx"
        var dualHeadBytes: Int64 = PronunciationV3Core.dualHeadV3Bytes
        var dualHeadSha256: String = PronunciationV3Core.dualHeadV3ModelSha256
        var headCPath: String = "vipi-pron-scorer-headc-v3.int8.onnx"
        var headCBytes: Int64 = PronunciationV3Core.headCV3Bytes
        var headCSha256: String = PronunciationV3Core.headCV3ModelSha256
        var tokensPath: String = "tokens_v3.txt"
        var tokensBytes: Int64 = PronunciationPackStore.tokensV3Bytes
        var tokensSha256: String = PronunciationPackStore.tokensV3Sha256
    }

    let baseURL: URL
    let storageRoot: URL
    let spec: UniversalV3Spec

    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "PronunciationPackStore")
    private(set) var isInstalled: Bool = false
    private let downloader: VerifiedFileDownloader
    private var inFlightTask: Task<Bool, Error>?
    private var prefetchTask: Task<Void, Never>?
    private var resetEpoch: UInt64 = 0

    init(
        baseURL: URL = PronunciationPackStore.defaultCdnBaseURL,
        storageRoot: URL = PronunciationDualHeadOnnx.packDirectory(),
        spec: UniversalV3Spec = UniversalV3Spec(),
        allowLoopbackHTTP: Bool = false,
        requestTimeout: TimeInterval = 30
    ) {
        self.baseURL = baseURL
        self.storageRoot = storageRoot
        self.spec = spec
        self.downloader = VerifiedFileDownloader(
            allowedOrigin: baseURL,
            allowLoopbackHTTP: allowLoopbackHTTP,
            redirectPolicy: .refuseAll,
            queueLabel: "co.fallsoft.vipi.pron-v3-cdn",
            requestTimeout: requestTimeout,
            resourceTimeout: max(180, requestTimeout * 6)
        )
        self.isInstalled = Self.checkInstalled(in: storageRoot, spec: spec)
    }

    static func checkInstalled(in directory: URL, spec: UniversalV3Spec = UniversalV3Spec()) -> Bool {
        let fm = FileManager.default
        let checks: [(String, Int64)] = [
            ("model.onnx", spec.dualHeadBytes),
            ("headc.onnx", spec.headCBytes),
            ("tokens.txt", spec.tokensBytes)
        ]
        for (name, expectedBytes) in checks {
            let url = directory.appendingPathComponent(name)
            guard let attrs = try? fm.attributesOfItem(atPath: url.path),
                let size = (attrs[.size] as? NSNumber)?.int64Value,
                size == expectedBytes
            else { return false }
        }
        return fm.fileExists(atPath: directory.appendingPathComponent("manifest.json").path)
    }

    /// Fire-and-forget independent background prefetch invoked alongside language preparation.
    func prefetchBestEffort(allowCellular: Bool) {
        if Self.checkInstalled(in: storageRoot, spec: spec) {
            isInstalled = true
            return
        }
        guard prefetchTask == nil, inFlightTask == nil else { return }
        let epoch = resetEpoch
        prefetchTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer { self.prefetchTask = nil }
            guard self.resetEpoch == epoch else { return }
            do {
                _ = try await self.ensureInstalled(allowCellular: allowCellular)
            } catch {
                Self.logger.debug("Background v3 prefetch deferred: \(error.localizedDescription, privacy: .public)")
            }
        }
    }

    @discardableResult
    func ensureInstalled(allowCellular: Bool) async throws -> Bool {
        if Self.checkInstalled(in: storageRoot, spec: spec) {
            isInstalled = true
            return true
        }
        if let existing = inFlightTask {
            return try await existing.value
        }
        let epoch = resetEpoch
        let task = Task<Bool, Error> { [weak self] in
            guard let self else { return false }
            defer {
                if self.resetEpoch == epoch { self.inFlightTask = nil }
            }
            let installed = try await self.downloadAndPublish(epoch: epoch, allowCellular: allowCellular)
            if self.resetEpoch == epoch { self.isInstalled = installed }
            return installed
        }
        inFlightTask = task
        return try await task.value
    }

    func resetForAccountDeletion() {
        resetEpoch &+= 1
        prefetchTask?.cancel()
        prefetchTask = nil
        inFlightTask?.cancel()
        inFlightTask = nil
        isInstalled = false
        PronunciationHeadCOnnx.shared.clear()
        PronunciationDualHeadOnnx.shared.resetForAccountDeletion()
        if FileManager.default.fileExists(atPath: storageRoot.path) {
            try? FileManager.default.removeItem(at: storageRoot)
        }
    }

    private func downloadAndPublish(epoch: UInt64, allowCellular: Bool) async throws -> Bool {
        try FileManager.default.createDirectory(at: storageRoot, withIntermediateDirectories: true)
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        var mutableRoot = storageRoot
        try? mutableRoot.setResourceValues(dirValues)

        let sid = UUID().uuidString
        let tmpTokens = storageRoot.appendingPathComponent(".tokens.\(sid).tmp")
        let tmpHeadC = storageRoot.appendingPathComponent(".headc.\(sid).tmp")
        let tmpModel = storageRoot.appendingPathComponent(".model.\(sid).tmp")
        let tmpManifest = storageRoot.appendingPathComponent(".manifest.\(sid).tmp")
        defer {
            for tmp in [tmpTokens, tmpHeadC, tmpModel, tmpManifest] {
                try? FileManager.default.removeItem(at: tmp)
            }
        }

        try await downloadAsset(
            path: spec.tokensPath, to: tmpTokens, bytes: spec.tokensBytes, sha256: spec.tokensSha256,
            allowCellular: allowCellular)
        try ensureCurrent(epoch)
        try await downloadAsset(
            path: spec.headCPath, to: tmpHeadC, bytes: spec.headCBytes, sha256: spec.headCSha256,
            allowCellular: allowCellular)
        try ensureCurrent(epoch)
        try await downloadAsset(
            path: spec.dualHeadPath, to: tmpModel, bytes: spec.dualHeadBytes, sha256: spec.dualHeadSha256,
            allowCellular: allowCellular)
        try ensureCurrent(epoch)

        let manifestData = try JSONSerialization.data(withJSONObject: [
            "id": spec.id,
            "sha256": spec.dualHeadSha256,
            "bytes": spec.dualHeadBytes,
            "headc_id": spec.headCID,
            "headc_sha256": spec.headCSha256,
            "headc_bytes": spec.headCBytes,
            "tokens_sha256": spec.tokensSha256,
            "tokens_bytes": spec.tokensBytes
        ])
        try manifestData.write(to: tmpManifest, options: .atomic)
        try ensureCurrent(epoch)

        for (src, dstName) in [
            (tmpTokens, "tokens.txt"), (tmpHeadC, "headc.onnx"), (tmpModel, "model.onnx"),
            (tmpManifest, "manifest.json")
        ] {
            var rv = URLResourceValues()
            rv.isExcludedFromBackup = true
            var mSrc = src
            try? mSrc.setResourceValues(rv)
            let dst = storageRoot.appendingPathComponent(dstName)
            guard rename(src.path, dst.path) == 0 else {
                throw DualHeadPronunciationError.corruptPack
            }
        }
        return true
    }

    private func downloadAsset(
        path: String, to destination: URL, bytes: Int64, sha256: String, allowCellular: Bool
    ) async throws {
        let remoteURL = baseURL.appendingPathComponent(path)
        try await downloader.downloadFile(
            from: remoteURL,
            to: destination,
            options: .init(
                accept: "application/octet-stream",
                maxBytes: bytes,
                expectedBytes: bytes,
                expectedSha256: sha256,
                allowsCellularAccess: allowCellular,
                acceptedStatusCodes: 200..<201,
                maxRetries: 1
            )
        )
    }

    private func ensureCurrent(_ expected: UInt64) throws {
        guard resetEpoch == expected, !Task.isCancelled else {
            throw CancellationError()
        }
    }
}
