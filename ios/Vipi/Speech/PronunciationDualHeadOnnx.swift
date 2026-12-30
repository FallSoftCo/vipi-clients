import CryptoKit
import Foundation
import os
import VipiCore

#if canImport(onnxruntime_objc)
import onnxruntime_objc
#endif

enum DualHeadPronunciationError: Error, Equatable, Sendable {
    case runtimeUnavailable
    case blockedInExtension
    case packNotInstalled
    case corruptPack
    case emptyAudio
    case inferenceFailed(String)
}

struct DualHeadPackFiles: Equatable, Sendable {
    let id: String
    let modelURL: URL
    let tokensURL: URL
    let expectedSha256: String?
    let expectedBytes: Int64?
}

struct DualHeadProsodyFrame: Equatable, Sendable {
    let pitchSemitones: Double
    let pitchSlopeSemitones: Double
    let modalProb: Double
    let creakyProb: Double
    let breathyProb: Double
    let voicedProb: Double
}

struct DualHeadEvaluatedPhone: Equatable, Sendable {
    let targetToken: String
    let heardToken: String
    let gopLogProb: Double
    let calibratedDelta: Double
    let durationMs: Double
    let meanPitchSemitones: Double
    let peakCreakyProb: Double
    let peakBreathyProb: Double
    let verdict: PronunciationGopCore.PhoneVerdict
}

struct DualHeadRawPass: Equatable, Sendable {
    let modelID: String
    let tokens: [String]
    let tokenToID: [String: Int]
    let logProbs: [[Double]]
    let rawProsody: [[Double]]
    let prosodyFrames: [DualHeadProsodyFrame]
    let clipEmbed: [[Double]]
    let xRms: [Double]
    let greedyIpaTokens: [String]
    let inferenceMs: Double
}

struct DualHeadAnalysisResult: Equatable, Sendable {
    let modelID: String
    let frameCount: Int
    let vocabSize: Int
    let inferenceMs: Double
    let greedyIpaTokens: [String]
    let meanVoicedProb: Double
    let peakCreakyProb: Double
    let peakBreathyProb: Double
    let pitchRangeSemitones: Double
    let pitchSlopeSemitones: Double
    let alignedPhones: [DualHeadEvaluatedPhone]
    let clipEmbedFrames: Int
    let consumesImmersionQuota: Bool
}

/// Ownership: Clean-room on-device Dual-Head Conformer-CTC pronunciation runner (`$0` server cost,
/// strictly offline, zero `100/24h` immersion quota cost).
/// Threading: All ONNX session loading, inference, and 60s idle eviction run on one private serial
/// `DispatchQueue` (never the UI actor or Swift cooperative pool).
/// Security: Hard-blocked in app extensions (NSE `24 MB` cap), verifies SHA-256 before load,
/// and evicts immediately on memory warnings and account deletion.
final class PronunciationDualHeadOnnx: @unchecked Sendable {
    static let shared = PronunciationDualHeadOnnx()

    private static let packDirName = "pronunciation-dualhead"
    private static let modelFileName = "model.onnx"
    private static let tokensFileName = "tokens.txt"
    private static let manifestFileName = "manifest.json"
    private static let blankID = 0
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "PronunciationDualHeadOnnx")

    static var isRuntimeAvailable: Bool {
        #if canImport(onnxruntime_objc)
        true
        #else
        false
        #endif
    }

    static var isRunningInAppExtension: Bool {
        Bundle.main.bundlePath.hasSuffix(".appex")
    }

    #if canImport(onnxruntime_objc)
    private struct LoadedDualHead {
        let id: String
        let tokens: [String]
        let tokenToID: [String: Int]
        let session: ORTSession
        var supportsClipEmbed: Bool
    }
    private var environment: ORTEnv?
    private var loaded: LoadedDualHead?
    #endif

    private let queue = DispatchQueue(label: "co.fallsoft.vipi.pron-dualhead", qos: .userInitiated)
    private var lastUsedAtMs: Int64 = 0
    private var idleEvictWorkItem: DispatchWorkItem?

    static func packDirectory() -> URL {
        URL.applicationSupportDirectory.appendingPathComponent(packDirName, isDirectory: true)
    }

    static func installedPack(in directory: URL = packDirectory()) -> DualHeadPackFiles? {
        let modelURL = directory.appendingPathComponent(modelFileName)
        let tokensURL = directory.appendingPathComponent(tokensFileName)
        let fm = FileManager.default
        guard fm.fileExists(atPath: modelURL.path), fm.fileExists(atPath: tokensURL.path) else {
            return nil
        }
        var id = "vipi-pron-dualhead"
        var sha256: String? = nil
        var bytes: Int64? = nil
        let manifestURL = directory.appendingPathComponent(manifestFileName)
        if let data = try? Data(contentsOf: manifestURL),
            let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        {
            if let rawID = obj["id"] as? String, !rawID.isEmpty { id = rawID }
            if let rawSha = obj["sha256"] as? String {
                let clean = rawSha.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                if !clean.isEmpty { sha256 = clean }
            }
            if let rawBytes = obj["bytes"] as? NSNumber, rawBytes.int64Value > 0 {
                bytes = rawBytes.int64Value
            }
        }
        return DualHeadPackFiles(
            id: id,
            modelURL: modelURL,
            tokensURL: tokensURL,
            expectedSha256: sha256,
            expectedBytes: bytes
        )
    }

    static func verifyPackFile(_ pack: DualHeadPackFiles) -> Bool {
        let fm = FileManager.default
        guard fm.fileExists(atPath: pack.modelURL.path), fm.fileExists(atPath: pack.tokensURL.path) else {
            return false
        }
        if let expectedBytes = pack.expectedBytes {
            guard let attrs = try? fm.attributesOfItem(atPath: pack.modelURL.path),
                let fileSize = (attrs[.size] as? NSNumber)?.int64Value,
                fileSize == expectedBytes
            else {
                return false
            }
        }
        guard let expectedSha = pack.expectedSha256 else { return false }
        guard let actualSha = computeSha256Hex(url: pack.modelURL) else { return false }
        return actualSha.caseInsensitiveCompare(expectedSha) == .orderedSame
    }

    static func computeSha256Hex(url: URL) -> String? {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }
        var hasher = SHA256()
        while autoreleasepool(invoking: {
            let chunk = try? handle.read(upToCount: 64 * 1024)
            guard let chunk, !chunk.isEmpty else { return false }
            hasher.update(data: chunk)
            return true
        }) {}
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    }

    func clear() {
        queue.async {
            self.evictLocked()
        }
    }

    func evictIfIdle(
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000.0),
        idleTimeoutMs: Int64 = NativeClipSignatureCore.defaultIdleEvictionMs
    ) async -> Bool {
        await withCheckedContinuation { continuation in
            queue.async {
                guard self.lastUsedAtMs > 0 else {
                    continuation.resume(returning: false)
                    return
                }
                if NativeClipSignatureCore.shouldEvictIdleSession(
                    lastUsedAtMs: self.lastUsedAtMs,
                    nowMs: nowMs,
                    idleTimeoutMs: idleTimeoutMs
                ) {
                    self.evictLocked()
                    continuation.resume(returning: true)
                } else {
                    continuation.resume(returning: false)
                }
            }
        }
    }

    func resetForAccountDeletion() {
        queue.sync {
            self.evictLocked()
        }
    }

    func encodeRaw(
        samples: [Float],
        sampleRate: Int = PronunciationAcousticFeatureCore.sampleRate,
        isNotificationServiceExtension: Bool = PronunciationDualHeadOnnx.isRunningInAppExtension,
        packOverride: DualHeadPackFiles? = nil,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000.0)
    ) async throws -> DualHeadRawPass {
        guard !isNotificationServiceExtension else {
            throw DualHeadPronunciationError.blockedInExtension
        }
        guard Self.isRuntimeAvailable else {
            throw DualHeadPronunciationError.runtimeUnavailable
        }
        guard !samples.isEmpty else {
            throw DualHeadPronunciationError.emptyAudio
        }
        let pack = packOverride ?? Self.installedPack()
        let verified = pack.map { Self.verifyPackFile($0) } ?? false
        let allowed = NativeClipSignatureCore.shouldAllowModelLoad(
            isNotificationServiceExtension: isNotificationServiceExtension,
            packInstalled: pack != nil,
            sha256Verified: verified
        )
        guard allowed, let pack else {
            if pack == nil { throw DualHeadPronunciationError.packNotInstalled }
            throw DualHeadPronunciationError.corruptPack
        }

        let samples16k = PronunciationAcousticFeatureCore.resampleTo16k(
            samples: samples, sourceSampleRate: sampleRate)
        let features = PronunciationAcousticFeatureCore.extract85Dim(samples16k: samples16k)
        guard features.frames > 0 else {
            throw DualHeadPronunciationError.emptyAudio
        }
        let featDim = PronunciationAcousticFeatureCore.featureDim
        let xRms = (0..<features.frames).map { Double(features.data[$0 * featDim + 84]) }

        return try await withCheckedThrowingContinuation { continuation in
            queue.async {
                do {
                    #if canImport(onnxruntime_objc)
                    let model = try self.ensureLoadedLocked(pack: pack)
                    let t0 = DispatchTime.now().uptimeNanoseconds
                    let rawOut = try self.runInferenceLocked(model: model, features: features)
                    let elapsedMs = Double(DispatchTime.now().uptimeNanoseconds - t0) / 1_000_000.0
                    self.recordUsageLocked(nowMs: nowMs)
                    let greedy = Self.decodeGreedyCTC(logProbs: rawOut.logProbs, tokens: model.tokens)
                    let pass = DualHeadRawPass(
                        modelID: model.id,
                        tokens: model.tokens,
                        tokenToID: model.tokenToID,
                        logProbs: rawOut.logProbs,
                        rawProsody: rawOut.rawProsody,
                        prosodyFrames: rawOut.prosodyFrames,
                        clipEmbed: rawOut.clipEmbed,
                        xRms: xRms,
                        greedyIpaTokens: greedy,
                        inferenceMs: elapsedMs
                    )
                    continuation.resume(returning: pass)
                    #else
                    throw DualHeadPronunciationError.runtimeUnavailable
                    #endif
                } catch {
                    continuation.resume(throwing: error)
                }
            }
        }
    }

    func analyze(
        samples: [Float],
        sampleRate: Int = PronunciationAcousticFeatureCore.sampleRate,
        targetTokens: [String] = [],
        nativeSignature: NativeClipSignatureCore.Signature? = nil,
        toneSensitive: Bool = false,
        lengthSensitive: Bool = false,
        isNotificationServiceExtension: Bool = PronunciationDualHeadOnnx.isRunningInAppExtension,
        packOverride: DualHeadPackFiles? = nil,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000.0)
    ) async throws -> DualHeadAnalysisResult {
        let raw = try await encodeRaw(
            samples: samples,
            sampleRate: sampleRate,
            isNotificationServiceExtension: isNotificationServiceExtension,
            packOverride: packOverride,
            nowMs: nowMs
        )
        return Self.buildAnalysisResult(
            modelID: raw.modelID,
            tokens: raw.tokens,
            tokenToID: raw.tokenToID,
            logProbs: raw.logProbs,
            prosodyFrames: raw.prosodyFrames,
            inferenceMs: raw.inferenceMs,
            targetTokens: targetTokens,
            nativeSignature: nativeSignature,
            toneSensitive: toneSensitive,
            lengthSensitive: lengthSensitive,
            clipEmbedFrames: raw.clipEmbed.count
        )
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
    private func ensureLoadedLocked(pack: DualHeadPackFiles) throws -> LoadedDualHead {
        if let loaded, loaded.id == pack.id { return loaded }
        let tokenText = try String(contentsOf: pack.tokensURL, encoding: .utf8)
        let tokens = Self.parseTokens(tokenText)
        var tokenToID: [String: Int] = [:]
        tokenToID.reserveCapacity(tokens.count)
        for (idx, tok) in tokens.enumerated() { tokenToID[tok] = idx }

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
        let fresh = LoadedDualHead(
            id: pack.id, tokens: tokens, tokenToID: tokenToID, session: session, supportsClipEmbed: true
        )
        loaded = fresh
        return fresh
    }

    private struct RawInferenceOutput {
        let logProbs: [[Double]]
        let rawProsody: [[Double]]
        let prosodyFrames: [DualHeadProsodyFrame]
        let clipEmbed: [[Double]]
    }

    private func runInferenceLocked(
        model: LoadedDualHead,
        features: PronunciationAcousticFeatureCore.FeatureMatrix
    ) throws -> RawInferenceOutput {
        let xData = features.data.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let xTensor = try ORTValue(
            tensorData: xData,
            elementType: .float,
            shape: [1, NSNumber(value: features.frames), NSNumber(value: features.featureDim)]
        )
        let lens: [Int64] = [Int64(features.frames)]
        let lensData = lens.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let lensTensor = try ORTValue(tensorData: lensData, elementType: .int64, shape: [1])

        let outputs: [String: ORTValue]
        if model.supportsClipEmbed {
            do {
                outputs = try model.session.run(
                    withInputs: ["x": xTensor, "x_lens": lensTensor],
                    outputNames: Set(["ipa_log_probs", "prosody_out", "out_lens", "clip_embed"]),
                    runOptions: nil
                )
            } catch {
                loaded?.supportsClipEmbed = false
                outputs = try model.session.run(
                    withInputs: ["x": xTensor, "x_lens": lensTensor],
                    outputNames: Set(["ipa_log_probs", "prosody_out", "out_lens"]),
                    runOptions: nil
                )
            }
        } else {
            outputs = try model.session.run(
                withInputs: ["x": xTensor, "x_lens": lensTensor],
                outputNames: Set(["ipa_log_probs", "prosody_out", "out_lens"]),
                runOptions: nil
            )
        }
        return try unpackInferenceOutputs(outputs)
    }

    private func unpackInferenceOutputs(_ outputs: [String: ORTValue]) throws -> RawInferenceOutput {
        guard let ipaVal = outputs["ipa_log_probs"],
            let prosVal = outputs["prosody_out"],
            let lenVal = outputs["out_lens"]
        else {
            throw DualHeadPronunciationError.inferenceFailed("Missing dual-head output tensors")
        }

        let ipaShape = try ipaVal.tensorTypeAndShapeInfo().shape.map { $0.intValue }
        guard ipaShape.count == 3 else {
            throw DualHeadPronunciationError.inferenceFailed("Unexpected ipa_log_probs shape")
        }
        let maxT = ipaShape[1]
        let vocab = ipaShape[2]

        let lenData = try lenVal.tensorData()
        guard lenData.length >= MemoryLayout<Int64>.stride else {
            throw DualHeadPronunciationError.inferenceFailed("Short out_lens tensor")
        }
        let outLen = lenData.bytes.bindMemory(to: Int64.self, capacity: 1).pointee
        let tOut = max(0, min(Int(outLen), maxT))

        let ipaData = try ipaVal.tensorData()
        guard maxT >= 0, vocab >= 0, ipaData.length >= maxT * vocab * MemoryLayout<Float>.stride else {
            throw DualHeadPronunciationError.inferenceFailed("Short ipa_log_probs tensor")
        }
        let ipaPtr = ipaData.bytes.bindMemory(to: Float.self, capacity: maxT * vocab)
        var logProbs: [[Double]] = []
        logProbs.reserveCapacity(tOut)
        for t in 0..<tOut {
            var row = [Double](repeating: 0, count: vocab)
            let base = t * vocab
            for v in 0..<vocab { row[v] = Double(ipaPtr[base + v]) }
            logProbs.append(row)
        }

        let prosData = try prosVal.tensorData()
        guard prosData.length >= maxT * 6 * MemoryLayout<Float>.stride else {
            throw DualHeadPronunciationError.inferenceFailed("Short prosody_out tensor")
        }
        let prosPtr = prosData.bytes.bindMemory(to: Float.self, capacity: maxT * 6)
        var rawProsody: [[Double]] = []
        var prosody: [DualHeadProsodyFrame] = []
        rawProsody.reserveCapacity(tOut)
        prosody.reserveCapacity(tOut)
        for t in 0..<tOut {
            let base = t * 6
            let slice = [
                prosPtr[base], prosPtr[base + 1], prosPtr[base + 2],
                prosPtr[base + 3], prosPtr[base + 4], prosPtr[base + 5]
            ]
            rawProsody.append(slice.map(Double.init))
            prosody.append(Self.decodeProsodyFrame(slice))
        }

        var clipEmbed: [[Double]] = []
        if let embVal = outputs["clip_embed"],
            let embShape = try? embVal.tensorTypeAndShapeInfo().shape.map({ $0.intValue }),
            embShape.count == 3
        {
            let embT = min(tOut, embShape[1])
            let embDim = embShape[2]
            if let embData = try? embVal.tensorData(),
                embShape[1] >= 0, embDim >= 0,
                embData.length >= embShape[1] * embDim * MemoryLayout<Float>.stride
            {
                let embPtr = embData.bytes.bindMemory(to: Float.self, capacity: embShape[1] * embDim)
                clipEmbed.reserveCapacity(embT)
                for t in 0..<embT {
                    var row = [Double](repeating: 0, count: embDim)
                    let base = t * embDim
                    for d in 0..<embDim { row[d] = Double(embPtr[base + d]) }
                    clipEmbed.append(row)
                }
            }
        }
        return RawInferenceOutput(
            logProbs: logProbs, rawProsody: rawProsody, prosodyFrames: prosody, clipEmbed: clipEmbed
        )
    }
    #endif

    static func parseTokens(_ text: String) -> [String] {
        text.split(whereSeparator: \.isNewline)
            .compactMap { raw -> String? in
                let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !trimmed.isEmpty else { return nil }
                return trimmed.split(whereSeparator: \.isWhitespace).first.map(String.init)
            }
    }

    static func decodeProsodyFrame(_ raw: [Float]) -> DualHeadProsodyFrame {
        guard raw.count >= 6 else {
            return DualHeadProsodyFrame(
                pitchSemitones: 0, pitchSlopeSemitones: 0, modalProb: 1,
                creakyProb: 0, breathyProb: 0, voicedProb: 0
            )
        }
        let pitchSemi = Double(raw[0]) * 12.0
        let pitchSlope = Double(raw[1]) * 6.0
        let l0 = Double(raw[2])
        let l1 = Double(raw[3])
        let l2 = Double(raw[4])
        let m = max(l0, max(l1, l2))
        let e0 = exp(l0 - m)
        let e1 = exp(l1 - m)
        let e2 = exp(l2 - m)
        let sumE = e0 + e1 + e2
        let clampedVoiced = min(max(Double(raw[5]), -30.0), 30.0)
        let voiced = 1.0 / (1.0 + exp(-clampedVoiced))
        return DualHeadProsodyFrame(
            pitchSemitones: pitchSemi,
            pitchSlopeSemitones: pitchSlope,
            modalProb: e0 / sumE,
            creakyProb: e1 / sumE,
            breathyProb: e2 / sumE,
            voicedProb: voiced
        )
    }

    static func buildAnalysisResult(
        modelID: String,
        tokens: [String],
        tokenToID: [String: Int],
        logProbs: [[Double]],
        prosodyFrames: [DualHeadProsodyFrame],
        inferenceMs: Double,
        targetTokens: [String],
        nativeSignature: NativeClipSignatureCore.Signature?,
        toneSensitive: Bool,
        lengthSensitive: Bool,
        clipEmbedFrames: Int = 0
    ) -> DualHeadAnalysisResult {
        let greedy = decodeGreedyCTC(logProbs: logProbs, tokens: tokens)
        let effectiveTargets = targetTokens.isEmpty ? (nativeSignature?.ipaTokens ?? []) : targetTokens
        let targetIDs = effectiveTargets.compactMap { tokenToID[$0] }
        let aligned =
            (!targetIDs.isEmpty && !logProbs.isEmpty)
            ? PronunciationGopCore.alignAndScoreGop(logProbs: logProbs, targetIDs: targetIDs, blankID: blankID)
            : []

        let totalAlignedFrames = max(1, aligned.reduce(0) { $0 + max(1, $1.endFrame - $1.startFrame + 1) })
        var evaluated: [DualHeadEvaluatedPhone] = []
        evaluated.reserveCapacity(aligned.count)

        for (idx, score) in aligned.enumerated() {
            let targetTok = score.targetID < tokens.count ? tokens[score.targetID] : "?"
            let heardTok = score.heardID < tokens.count ? tokens[score.heardID] : "?"
            let refBaseline =
                (nativeSignature != nil && idx < nativeSignature!.phoneBaselineLogProbs.count)
                ? nativeSignature!.phoneBaselineLogProbs[idx] : 0.0
            let delta = PronunciationGopCore.calibratedGopDelta(rawGop: score.gopLogProb, nativeRefGop: refBaseline)
            var pitchSum = 0.0
            var pitchCount = 0
            var peakCreaky = 0.0
            var peakBreathy = 0.0
            if !prosodyFrames.isEmpty {
                let lo = min(max(score.startFrame, 0), prosodyFrames.count - 1)
                let hi = min(max(score.endFrame, lo), prosodyFrames.count - 1)
                for t in lo...hi {
                    let pf = prosodyFrames[t]
                    if pf.voicedProb >= 0.45 {
                        pitchSum += pf.pitchSemitones
                        pitchCount += 1
                    }
                    if pf.creakyProb > peakCreaky { peakCreaky = pf.creakyProb }
                    if pf.breathyProb > peakBreathy { peakBreathy = pf.breathyProb }
                }
            }
            let meanPitch = pitchCount > 0 ? pitchSum / Double(pitchCount) : 0.0
            let expectedPhonation =
                (nativeSignature != nil && idx < nativeSignature!.phonationFlags.count)
                ? nativeSignature!.phonationFlags[idx] : nil
            let expectedDurRatio =
                (nativeSignature != nil && idx < nativeSignature!.relativeDurationRatios.count)
                ? nativeSignature!.relativeDurationRatios[idx] : 1.0
            let actualShare = Double(max(1, score.endFrame - score.startFrame + 1)) / Double(totalAlignedFrames)
            let relDurRatio =
                (expectedDurRatio > 0.0 && nativeSignature != nil)
                ? (actualShare * Double(aligned.count)) / expectedDurRatio : 1.0

            let verdict = PronunciationGopCore.fuseDualHeadPhoneFeedback(
                PronunciationGopCore.DualHeadFusionInput(
                    rawGop: score.gopLogProb,
                    nativeRefGop: refBaseline,
                    pitchMaeSemi: 0.0,
                    expectedCreaky: expectedPhonation == .creaky,
                    learnerCreakyProb: peakCreaky,
                    expectedBreathy: expectedPhonation == .breathy,
                    learnerBreathyProb: peakBreathy,
                    relativeDurationRatio: relDurRatio,
                    toneSensitive: toneSensitive,
                    lengthSensitive: lengthSensitive
                )
            )
            evaluated.append(
                DualHeadEvaluatedPhone(
                    targetToken: targetTok,
                    heardToken: heardTok,
                    gopLogProb: score.gopLogProb,
                    calibratedDelta: delta,
                    durationMs: score.durationMs,
                    meanPitchSemitones: meanPitch,
                    peakCreakyProb: peakCreaky,
                    peakBreathyProb: peakBreathy,
                    verdict: verdict
                )
            )
        }

        let summary = summarizeProsody(prosodyFrames)
        return DualHeadAnalysisResult(
            modelID: modelID,
            frameCount: logProbs.count,
            vocabSize: tokens.count,
            inferenceMs: inferenceMs,
            greedyIpaTokens: greedy,
            meanVoicedProb: summary.meanVoiced,
            peakCreakyProb: summary.peakCreaky,
            peakBreathyProb: summary.peakBreathy,
            pitchRangeSemitones: summary.pitchRange,
            pitchSlopeSemitones: summary.pitchSlope,
            alignedPhones: evaluated,
            clipEmbedFrames: clipEmbedFrames,
            consumesImmersionQuota: PronunciationGopCore.consumesImmersionQuota
        )
    }

    private static func decodeGreedyCTC(logProbs: [[Double]], tokens: [String]) -> [String] {
        var out: [String] = []
        var prev = -1
        for row in logProbs where !row.isEmpty {
            var bestIdx = 0
            var bestVal = row[0]
            for v in 1..<row.count where row[v] > bestVal {
                bestVal = row[v]
                bestIdx = v
            }
            if bestIdx != prev && bestIdx != blankID && bestIdx < tokens.count {
                out.append(tokens[bestIdx])
            }
            prev = bestIdx
        }
        return out
    }

    private static func summarizeProsody(_ frames: [DualHeadProsodyFrame]) -> (
        meanVoiced: Double, peakCreaky: Double, peakBreathy: Double, pitchRange: Double, pitchSlope: Double
    ) {
        guard !frames.isEmpty else { return (0, 0, 0, 0, 0) }
        var voicedSum = 0.0
        var peakCreaky = 0.0
        var peakBreathy = 0.0
        var voicedPitches: [Double] = []
        for f in frames {
            voicedSum += f.voicedProb
            if f.creakyProb > peakCreaky { peakCreaky = f.creakyProb }
            if f.breathyProb > peakBreathy { peakBreathy = f.breathyProb }
            if f.voicedProb >= 0.5 { voicedPitches.append(f.pitchSemitones) }
        }
        let range: Double
        if voicedPitches.count >= 2, let hi = voicedPitches.max(), let lo = voicedPitches.min() {
            range = hi - lo
        } else {
            range = 0.0
        }
        let slope: Double
        if voicedPitches.count >= 4 {
            let q = max(1, voicedPitches.count / 4)
            let headMed = medianOf(Array(voicedPitches.prefix(q)))
            let tailMed = medianOf(Array(voicedPitches.suffix(q)))
            slope = tailMed - headMed
        } else {
            slope = 0.0
        }
        return (voicedSum / Double(frames.count), peakCreaky, peakBreathy, range, slope)
    }

    private static func medianOf(_ values: [Double]) -> Double {
        guard !values.isEmpty else { return 0.0 }
        let sorted = values.sorted()
        let mid = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[mid] : 0.5 * (sorted[mid - 1] + sorted[mid])
    }
}
