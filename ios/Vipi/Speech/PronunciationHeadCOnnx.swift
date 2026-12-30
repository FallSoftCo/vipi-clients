import Foundation
import VipiCore

#if canImport(onnxruntime_objc)
import onnxruntime_objc
#endif

struct HeadCPackFiles: Equatable, Sendable {
    let id: String
    let modelURL: URL
    let expectedSha256: String?
    let expectedBytes: Int64?
}

/// Ownership: Lazy-loaded `2.01 MB` `Head-C` Pre-LN Transformer scorer
/// (`vipi-pron-scorer-headc-v3.int8.onnx`), computing calibrated human phone accuracy,
/// mispronunciation logits, and 5 sentence scores in `~1.5 ms` on CPU (`$0` server cost,
/// zero `100/24h` quota consumption).
/// Threading: Private serial `DispatchQueue`; never touches main actor or Swift cooperative pool.
/// Security: Hard-blocked in app extensions (NSE), SHA-256 verified before load, evicted on 60s
/// idle, memory warning, and account deletion.
final class PronunciationHeadCOnnx: @unchecked Sendable {
    static let shared = PronunciationHeadCOnnx()

    private static let modelFileName = "headc.onnx"
    private static let manifestFileName = "manifest.json"

    #if canImport(onnxruntime_objc)
    private struct LoadedHeadC {
        let id: String
        let session: ORTSession
    }
    private var environment: ORTEnv?
    private var loaded: LoadedHeadC?
    #endif

    private let queue = DispatchQueue(label: "co.fallsoft.vipi.pron-headc", qos: .userInitiated)
    private var lastUsedAtMs: Int64 = 0
    private var idleEvictWorkItem: DispatchWorkItem?

    static func installedPack(in directory: URL = PronunciationDualHeadOnnx.packDirectory()) -> HeadCPackFiles? {
        let modelURL = directory.appendingPathComponent(modelFileName)
        guard FileManager.default.fileExists(atPath: modelURL.path) else { return nil }
        var id = "vipi-pron-headc-v3"
        var sha256: String? = nil
        var bytes: Int64? = nil
        let manifestURL = directory.appendingPathComponent(manifestFileName)
        if let data = try? Data(contentsOf: manifestURL),
            let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        {
            if let rawID = obj["headc_id"] as? String, !rawID.isEmpty { id = rawID }
            if let rawSha = obj["headc_sha256"] as? String {
                let clean = rawSha.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                if !clean.isEmpty { sha256 = clean }
            }
            if let rawBytes = obj["headc_bytes"] as? NSNumber, rawBytes.int64Value > 0 {
                bytes = rawBytes.int64Value
            }
        }
        return HeadCPackFiles(id: id, modelURL: modelURL, expectedSha256: sha256, expectedBytes: bytes)
    }

    static func verifyPackFile(_ pack: HeadCPackFiles) -> Bool {
        guard FileManager.default.fileExists(atPath: pack.modelURL.path) else { return false }
        if let expectedBytes = pack.expectedBytes {
            guard let attrs = try? FileManager.default.attributesOfItem(atPath: pack.modelURL.path),
                let size = (attrs[.size] as? NSNumber)?.int64Value,
                size == expectedBytes
            else { return false }
        }
        guard let expectedSha = pack.expectedSha256 else { return false }
        guard let actualSha = PronunciationDualHeadOnnx.computeSha256Hex(url: pack.modelURL) else { return false }
        return actualSha.caseInsensitiveCompare(expectedSha) == .orderedSame
    }

    func clear() {
        queue.async { self.evictLocked() }
    }

    func resetForAccountDeletion() {
        queue.sync { self.evictLocked() }
    }

    func score(
        batch: PronunciationV3Core.HeadCFeatureBatch,
        isNotificationServiceExtension: Bool = PronunciationDualHeadOnnx.isRunningInAppExtension,
        packOverride: HeadCPackFiles? = nil,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000.0)
    ) async throws -> PronunciationV3Core.HeadCScores? {
        guard !isNotificationServiceExtension, !batch.phoneIDs.isEmpty else { return nil }
        guard PronunciationDualHeadOnnx.isRuntimeAvailable else { return nil }
        guard let pack = packOverride ?? Self.installedPack() else { return nil }
        let verified = Self.verifyPackFile(pack)
        let allowed = NativeClipSignatureCore.shouldAllowModelLoad(
            isNotificationServiceExtension: isNotificationServiceExtension,
            packInstalled: true,
            sha256Verified: verified
        )
        guard allowed else { return nil }

        return try await withCheckedThrowingContinuation { continuation in
            queue.async {
                do {
                    #if canImport(onnxruntime_objc)
                    let model = try self.ensureLoadedLocked(pack: pack)
                    let result = try self.runInferenceLocked(model: model, batch: batch)
                    self.recordUsageLocked(nowMs: nowMs)
                    continuation.resume(returning: result)
                    #else
                    continuation.resume(returning: nil)
                    #endif
                } catch {
                    continuation.resume(throwing: error)
                }
            }
        }
    }

    private func evictLocked() {
        idleEvictWorkItem?.cancel()
        idleEvictWorkItem = nil
        lastUsedAtMs = 0
        #if canImport(onnxruntime_objc)
        loaded = nil
        #endif
    }

    private func recordUsageLocked(nowMs: Int64) {
        lastUsedAtMs = nowMs
        idleEvictWorkItem?.cancel()
        let item = DispatchWorkItem { [weak self] in
            guard let self else { return }
            let now = Int64(Date().timeIntervalSince1970 * 1000.0)
            if NativeClipSignatureCore.shouldEvictIdleSession(
                lastUsedAtMs: self.lastUsedAtMs,
                nowMs: now,
                idleTimeoutMs: NativeClipSignatureCore.defaultIdleEvictionMs
            ) {
                self.evictLocked()
            }
        }
        idleEvictWorkItem = item
        let delaySec = Double(NativeClipSignatureCore.defaultIdleEvictionMs) / 1000.0
        queue.asyncAfter(deadline: .now() + delaySec, execute: item)
    }

    #if canImport(onnxruntime_objc)
    private func ensureLoadedLocked(pack: HeadCPackFiles) throws -> LoadedHeadC {
        if let loaded, loaded.id == pack.id { return loaded }
        let env: ORTEnv
        if let existing = environment {
            env = existing
        } else {
            env = try ORTEnv(loggingLevel: .warning)
            environment = env
        }
        let options = try ORTSessionOptions()
        try options.setIntraOpNumThreads(2)
        try options.setGraphOptimizationLevel(.all)
        loaded = nil
        let session = try ORTSession(env: env, modelPath: pack.modelURL.path, sessionOptions: options)
        let fresh = LoadedHeadC(id: pack.id, session: session)
        loaded = fresh
        return fresh
    }

    private func runInferenceLocked(
        model: LoadedHeadC,
        batch: PronunciationV3Core.HeadCFeatureBatch
    ) throws -> PronunciationV3Core.HeadCScores {
        let lCount = batch.phoneIDs.count
        let dim = PronunciationV3Core.headCFeatureDim
        var flat = [Float](repeating: 0, count: lCount * dim)
        for i in 0..<lCount {
            let base = i * dim
            for d in 0..<dim { flat[base + d] = batch.features[i][d] }
        }
        let featsData = flat.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let phoneIDs = batch.phoneIDs
        let idsData = phoneIDs.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let lens: [Int64] = [Int64(lCount)]
        let lensData = lens.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }

        let featsTensor = try ORTValue(
            tensorData: featsData, elementType: .float,
            shape: [1, NSNumber(value: lCount), NSNumber(value: dim)]
        )
        let idsTensor = try ORTValue(
            tensorData: idsData, elementType: .int64,
            shape: [1, NSNumber(value: lCount)]
        )
        let lensTensor = try ORTValue(tensorData: lensData, elementType: .int64, shape: [1])

        let outputs = try model.session.run(
            withInputs: ["feats": featsTensor, "phone_ids": idsTensor, "lengths": lensTensor],
            outputNames: Set(["phone_acc", "phone_misp_logit", "sent_scores"]),
            runOptions: nil
        )
        guard let paVal = outputs["phone_acc"],
            let pmVal = outputs["phone_misp_logit"],
            let ssVal = outputs["sent_scores"]
        else {
            throw DualHeadPronunciationError.inferenceFailed("Missing Head-C output tensors")
        }
        let paData = try paVal.tensorData()
        let pmData = try pmVal.tensorData()
        let ssData = try ssVal.tensorData()
        guard paData.length >= lCount * MemoryLayout<Float>.stride,
            pmData.length >= lCount * MemoryLayout<Float>.stride,
            ssData.length >= 5 * MemoryLayout<Float>.stride
        else {
            throw DualHeadPronunciationError.inferenceFailed("Short Head-C output tensor")
        }
        let paPtr = paData.bytes.bindMemory(to: Float.self, capacity: lCount)
        let pmPtr = pmData.bytes.bindMemory(to: Float.self, capacity: lCount)
        let ssPtr = ssData.bytes.bindMemory(to: Float.self, capacity: 5)
        return PronunciationV3Core.HeadCScores(
            phoneAccuracy: (0..<lCount).map { Double(paPtr[$0]) },
            phoneMispLogit: (0..<lCount).map { Double(pmPtr[$0]) },
            sentenceAccuracy: Double(ssPtr[0]),
            sentenceCompleteness: Double(ssPtr[1]),
            sentenceFluency: Double(ssPtr[2]),
            sentenceProsodic: Double(ssPtr[3]),
            sentenceTotal: Double(ssPtr[4])
        )
    }
    #endif
}
