import CoreGraphics
import CoreVideo
import Foundation
import os
import VipiCore
@preconcurrency import Vision

/// Result of on-demand full-scene Apple Vision `.accurate` OCR with oriented 4-corner quads
/// and local `CGImage` backdrop luminance statistics for scene-routed overlay rendering.
struct PhotoTextOcrSnapshot: Equatable, Sendable {
    let lines: [OcrLineInput]
    let mergedBlocks: [MergedOcrBlock]
    let backgroundStatsByBlockID: [String: BackgroundSampleStats]
    let recognitionLanguages: [String]

    static let empty = PhotoTextOcrSnapshot(
        lines: [],
        mergedBlocks: [],
        backgroundStatsByBlockID: [:],
        recognitionLanguages: [])
}

/// Ownership: Receiver-side on-device photo tagging coordinator combining Apple's 0 MB
/// built-in Vision engine (`VNRecognizeTextRequest` + `VNGenerateForegroundInstanceMaskRequest`
/// + `VNClassifyImageRequest`) with the optional CoreML `D-FINE-S + SigLIP2` upgrade engine.
/// Threading: Actor serializing in-flight deduplication per `attachmentID` and dispatching
/// Vision / CoreML inference onto detached background tasks so scrolling/zooming never blocks.
/// Security: Plaintext images never leave device RAM; derived tags cache exclusively inside
/// per-account AES-GCM encrypted `MessageVault` records.
actor LocalPhotoVision {
    static let shared = LocalPhotoVision()

    private static let maxPurgedIDs = 512
    private static let globalPurgeEpoch = OSAllocatedUnfairLock<UInt64>(initialState: 0)

    static func currentPurgeEpoch() -> UInt64 {
        globalPurgeEpoch.withLock { $0 }
    }

    @discardableResult
    static func bumpPurgeEpochSync() -> UInt64 {
        globalPurgeEpoch.withLock { epoch in
            epoch &+= 1
            return epoch
        }
    }

    private let store: PhotoVisionStore
    private let coreMLEngine: CoreMLPhotoVisionEngine
    private let pipelineYield: (@Sendable () async -> Void)?
    private let cancellationCheck: (@Sendable () -> Bool)?
    private var observedGlobalEpoch: UInt64 = 0
    private var inFlight: [String: (token: UUID, task: Task<PhotoVisionMetadata?, Never>)] = [:]
    private var ocrInFlight: [String: (token: UUID, task: Task<PhotoTextOcrSnapshot, Never>)] = [:]
    private var purgedIDs: Set<String> = []
    private var purgedOrder: [String] = []

    init(
        store: PhotoVisionStore = .shared,
        pipelineYield: (@Sendable () async -> Void)? = nil,
        cancellationCheck: (@Sendable () -> Bool)? = nil
    ) {
        self.store = store
        self.coreMLEngine = CoreMLPhotoVisionEngine(store: store)
        self.pipelineYield = pipelineYield
        self.cancellationCheck = cancellationCheck
    }

    private static func isCancelled(
        capturedGlobalEpoch: UInt64,
        cancellationCheck: (@Sendable () -> Bool)?
    ) -> Bool {
        Task.isCancelled || (cancellationCheck?() ?? false) || capturedGlobalEpoch != currentPurgeEpoch()
    }

    private func evictIfEpochAdvanced() {
        let current = Self.currentPurgeEpoch()
        guard current != observedGlobalEpoch else { return }
        observedGlobalEpoch = current
        for entry in inFlight.values {
            entry.task.cancel()
        }
        inFlight.removeAll()
        for entry in ocrInFlight.values {
            entry.task.cancel()
        }
        ocrInFlight.removeAll()
        purgedIDs.removeAll()
        purgedOrder.removeAll()
        coreMLEngine.unloadModels()
        store.evictWordPackMemoryCache()
    }

    /// Evicts in-flight vision work and model caches only if a synchronous purge epoch bump occurred.
    func evictStaleForEpoch() {
        evictIfEpochAdvanced()
    }

    func handleMemoryWarning() {
        evictIfEpochAdvanced()
        coreMLEngine.unloadModels()
        store.evictWordPackMemoryCache()
    }

    func reset() {
        observedGlobalEpoch = Self.currentPurgeEpoch()
        for entry in inFlight.values {
            entry.task.cancel()
        }
        inFlight.removeAll()
        for entry in ocrInFlight.values {
            entry.task.cancel()
        }
        ocrInFlight.removeAll()
        purgedIDs.removeAll()
        purgedOrder.removeAll()
        coreMLEngine.unloadModels()
        store.evictWordPackMemoryCache()
    }

    func isPurged(_ attachmentID: String) -> Bool {
        evictIfEpochAdvanced()
        return purgedIDs.contains(attachmentID)
    }

    func purgedCount() -> Int {
        evictIfEpochAdvanced()
        return purgedIDs.count
    }

    /// Cancels any in-flight inference for deleted attachments, marks their IDs purged so
    /// late completions cannot re-populate the cache, and removes any raced cache rows.
    func cancelAndPurge(attachmentIDs: Set<String>, vault: MessageVault? = nil) {
        evictIfEpochAdvanced()
        guard !attachmentIDs.isEmpty else { return }
        for id in attachmentIDs where !id.isEmpty {
            if purgedIDs.insert(id).inserted {
                purgedOrder.append(id)
            } else if let existingIndex = purgedOrder.firstIndex(of: id) {
                purgedOrder.remove(at: existingIndex)
                purgedOrder.append(id)
            }
            inFlight.removeValue(forKey: id)?.task.cancel()
            let ocrPrefix = "\(id)|"
            for key in ocrInFlight.keys where key.hasPrefix(ocrPrefix) {
                ocrInFlight.removeValue(forKey: key)?.task.cancel()
            }
            if let vault {
                PhotoVisionCache.remove(attachmentID: id, vault: vault)
            }
        }
        if purgedOrder.count > Self.maxPurgedIDs {
            let overflow = purgedOrder.count - Self.maxPurgedIDs
            for evicted in purgedOrder.prefix(overflow) {
                purgedIDs.remove(evicted)
            }
            purgedOrder.removeFirst(overflow)
        }
    }

    func analyze(
        image: CGImage,
        attachmentID: String,
        vault: MessageVault?
    ) async -> PhotoVisionMetadata {
        let emptyResult = PhotoVisionMetadata(
            schema: PhotoVisionMetadata.currentSchema,
            engine: PhotoVisionMetadata.appleVisionEngine,
            tags: [],
            generatedAtEpochMs: 0)
        evictIfEpochAdvanced()
        guard !attachmentID.isEmpty, !purgedIDs.contains(attachmentID) else { return emptyResult }

        let capturedGlobalEpoch = Self.currentPurgeEpoch()
        let cancelHook = cancellationCheck
        guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook) else {
            return emptyResult
        }
        let coreMLInstalled = store.isCoreMLPackInstalled()
        if let vault, let cached = PhotoVisionCache.load(attachmentID: attachmentID, vault: vault),
            !PhotoVisionCache.shouldUpgrade(cached: cached, coreMLAvailable: coreMLInstalled)
        {
            return cached
        }
        if let existing = inFlight[attachmentID] {
            let existingResult = await existing.task.value
            guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook),
                !purgedIDs.contains(attachmentID)
            else {
                return emptyResult
            }
            return existingResult ?? emptyResult
        }
        let token = UUID()
        let storeRef = store
        let coreMLRef = coreMLEngine
        let yieldHook = pipelineYield
        let task = Task.detached(priority: .userInitiated) { () -> PhotoVisionMetadata? in
            let output = Self.runPipeline(
                image: image,
                store: storeRef,
                coreMLEngine: coreMLRef,
                coreMLInstalled: coreMLInstalled,
                capturedGlobalEpoch: capturedGlobalEpoch,
                cancellationCheck: cancelHook)
            if let yieldHook { await yieldHook() }
            guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook) else {
                return nil
            }
            return output
        }
        inFlight[attachmentID] = (token, task)
        let result = await task.value
        if inFlight[attachmentID]?.token == token {
            inFlight.removeValue(forKey: attachmentID)
        }
        guard let result,
            !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook),
            !purgedIDs.contains(attachmentID)
        else {
            return emptyResult
        }
        if let vault {
            PhotoVisionCache.save(result, attachmentID: attachmentID, vault: vault)
        }
        return result
    }

    private static func runPipeline(
        image: CGImage,
        store: PhotoVisionStore,
        coreMLEngine: CoreMLPhotoVisionEngine,
        coreMLInstalled: Bool,
        capturedGlobalEpoch: UInt64 = currentPurgeEpoch(),
        cancellationCheck: (@Sendable () -> Bool)? = nil
    ) -> PhotoVisionMetadata? {
        let isStopped = { isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancellationCheck) }
        guard !isStopped() else { return nil }
        let ocrTags = recognizeText(in: image, isStopped: isStopped)
        guard !isStopped() else { return nil }
        var objectTags: [PhotoVisionTag] = []
        var engineName = PhotoVisionMetadata.appleVisionEngine

        if coreMLInstalled, let packs = store.loadBundledWordPacks() {
            do {
                objectTags = try coreMLEngine.detectAndTagObjects(in: image, packs: packs)
                guard !isStopped() else { return nil }
                engineName = PhotoVisionMetadata.coreMLDFineSigLIP2Engine
                store.recordCoreMLSuccess()
            } catch CoreMLPhotoVisionEngine.EngineError.modelLoadFailed {
                coreMLEngine.unloadModels()
                store.recordCoreMLFailure(isModelLoadFailure: true)
                objectTags = detectObjectsWithAppleVision(in: image, isStopped: isStopped)
            } catch {
                store.recordCoreMLFailure(isModelLoadFailure: false)
                objectTags = detectObjectsWithAppleVision(in: image, isStopped: isStopped)
            }
        } else {
            objectTags = detectObjectsWithAppleVision(in: image, isStopped: isStopped)
        }
        guard !isStopped() else { return nil }

        let finalTags = PhotoVisionPipelineCore.finalizeTags(objects: objectTags, texts: ocrTags)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        return PhotoVisionMetadata(
            schema: PhotoVisionMetadata.currentSchema,
            engine: engineName,
            tags: finalTags,
            generatedAtEpochMs: nowMs)
    }

    // MARK: - Apple Vision OCR (0 MB Built-In)

    private static func recognizeText(in image: CGImage, isStopped: () -> Bool) -> [PhotoVisionTag] {
        guard !isStopped() else { return [] }
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.automaticallyDetectsLanguage = true
        request.usesLanguageCorrection = true
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        do {
            try handler.perform([request])
        } catch {
            return []
        }
        guard !isStopped(), let observations = request.results, !observations.isEmpty else { return [] }

        var tags: [PhotoVisionTag] = []
        tags.reserveCapacity(min(observations.count, 12))

        for (index, observation) in observations.enumerated() {
            if isStopped() { return [] }
            guard let candidate = observation.topCandidates(1).first else { continue }
            guard candidate.confidence >= 0.45 else { continue }
            let cleaned = sanitizeOCRText(candidate.string)
            guard isMeaningfulOCRText(cleaned) else { continue }

            // Vision bounding boxes use bottom-left origin; flip Y into top-left 0...1000 coordinates.
            let rawBox = observation.boundingBox
            let x1 = Int((rawBox.minX * 1000.0).rounded())
            let x2 = Int((rawBox.maxX * 1000.0).rounded())
            let y1 = Int(((1.0 - rawBox.maxY) * 1000.0).rounded())
            let y2 = Int(((1.0 - rawBox.minY) * 1000.0).rounded())
            let visionBox = PhotoVisionBox(x1: x1, y1: y1, x2: x2, y2: y2)
            guard visionBox.width >= 12, visionBox.height >= 8, visionBox.areaNormalized >= 0.0005 else {
                continue
            }
            let score = min(max(Int((candidate.confidence * 100.0).rounded()), 1), 100)
            tags.append(
                PhotoVisionTag(
                    id: "txt-\(index)",
                    kind: .text,
                    label: cleaned,
                    score: score,
                    bbox: visionBox,
                    pack: "apple-vision-ocr",
                    script: dominantScriptName(for: cleaned)))
        }
        guard !isStopped() else { return [] }
        return tags
    }

    private static func sanitizeOCRText(_ raw: String) -> String {
        let collapsed =
            raw
            .components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
            .trimmingCharacters(in: CharacterSet.punctuationCharacters.union(.symbols).union(.whitespaces))
        if collapsed.count <= 48 { return collapsed }
        return String(collapsed.prefix(48)).trimmingCharacters(in: .whitespaces)
    }

    private static func isMeaningfulOCRText(_ text: String) -> Bool {
        guard !text.isEmpty else { return false }
        let letters = text.unicodeScalars.filter { CharacterSet.letters.contains($0) }
        guard !letters.isEmpty else { return false }
        if letters.count == 1 {
            // Single CJK / Kana / Hangul characters are often complete signs (e.g., 出口/茶/開);
            // single Latin characters are usually OCR noise.
            return ScriptKind.containsNonLatinLetters(text)
        }
        return letters.count >= 2
    }

    private static func dominantScriptName(for text: String) -> String? {
        var counts: [ScriptKind: Int] = [:]
        for scalar in text.unicodeScalars {
            if let kind = ScriptKind.of(scalar) {
                counts[kind, default: 0] += 1
            }
        }
        guard let dominant = counts.max(by: { $0.value < $1.value })?.key else { return nil }
        switch dominant {
        case .latin: return "latin"
        case .arabic: return "arabic"
        case .cyrillic: return "cyrillic"
        case .devanagari: return "devanagari"
        case .bengali: return "bengali"
        case .gujarati: return "gujarati"
        case .kannada: return "kannada"
        case .malayalam: return "malayalam"
        case .tamil: return "tamil"
        case .telugu: return "telugu"
        case .greek: return "greek"
        case .hebrew: return "hebrew"
        case .georgian: return "georgian"
        case .hangul: return "hangul"
        case .kana: return "kana"
        case .han: return "han"
        case .thai: return "thai"
        case .other: return "other"
        }
    }

    // MARK: - Apple Vision Foreground Instances + Classification (0 MB Built-In)

    private static let ignoredVisionTaxonomy: Set<String> = [
        "structure", "indoors", "outdoors", "interior room", "exterior", "material",
        "pattern", "photography", "art", "illustration", "document", "text", "screenshot",
        "blur", "daytime", "night", "sunlight", "horizon", "lighting", "color", "texture",
        "consumer electronics", "machine", "equipment", "device", "object", "thing",
        "people", "adult", "portrait", "selfie", "crowd scene", "activity", "event",
        "sport", "leisure", "nature", "scenery", "landscape", "urban", "city", "rural",
        "food and drink", "prepared food", "cuisine", "dishware", "tableware"
    ]

    private static func detectObjectsWithAppleVision(
        in image: CGImage, isStopped: () -> Bool = { Task.isCancelled }
    ) -> [PhotoVisionTag] {
        guard !isStopped() else { return [] }
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        let maskRequest = VNGenerateForegroundInstanceMaskRequest()
        var tags: [PhotoVisionTag] = []

        if (try? handler.perform([maskRequest])) != nil,
            let maskObservation = maskRequest.results?.first,
            !maskObservation.allInstances.isEmpty
        {
            for (offset, instanceIndex) in maskObservation.allInstances.prefix(8).enumerated() {
                if isStopped() { return [] }
                guard
                    let maskBuffer = try? maskObservation.generateScaledMaskForImage(
                        forInstances: IndexSet(integer: instanceIndex), from: handler),
                    let rect = maskBoundingRect(maskBuffer),
                    rect.area >= PhotoVisionPipelineCore.minProposalArea,
                    let cropped = cropImage(image, normalizedRect: expandRect(rect, padding: 0.08))
                else { continue }

                if let match = classifyConcreteLabel(in: cropped, minConfidence: 0.25, isStopped: isStopped) {
                    tags.append(
                        PhotoVisionTag(
                            id: "av-\(offset)",
                            kind: .object,
                            label: match.label,
                            score: match.score,
                            bbox: rect.toPhotoVisionBox(),
                            pack: "apple-vision"))
                }
            }
        }

        // Clean fallback for flat scenes or Simulator environments where foreground instance masks
        // are unavailable: classify the full image and emit up to 2 high-confidence concrete tags.
        if tags.isEmpty && !isStopped() {
            let fullMatches = classifyConcreteLabels(
                in: image, minConfidence: 0.42, limit: 2, isStopped: isStopped)
            for (index, match) in fullMatches.enumerated() {
                let offsetY = index == 0 ? 0 : 120
                let box = PhotoVisionBox(x1: 260, y1: 280 + offsetY, x2: 740, y2: 640 + offsetY)
                tags.append(
                    PhotoVisionTag(
                        id: "av-scene-\(index)",
                        kind: .object,
                        label: match.label,
                        score: match.score,
                        bbox: box,
                        pack: "apple-vision"))
            }
        }
        return tags
    }

    private static func classifyConcreteLabel(
        in image: CGImage, minConfidence: Float, isStopped: () -> Bool = { Task.isCancelled }
    ) -> (label: String, score: Int)? {
        classifyConcreteLabels(in: image, minConfidence: minConfidence, limit: 1, isStopped: isStopped).first
    }

    private static func classifyConcreteLabels(
        in image: CGImage, minConfidence: Float, limit: Int, isStopped: () -> Bool = { Task.isCancelled }
    ) -> [(label: String, score: Int)] {
        guard !isStopped() else { return [] }
        let request = VNClassifyImageRequest()
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        do {
            try handler.perform([request])
        } catch {
            return []
        }
        guard !isStopped(), let results = request.results, !results.isEmpty else { return [] }
        let ordered = results.sorted { $0.confidence > $1.confidence }
        var concrete: [(label: String, score: Int)] = []
        for observation in ordered where observation.confidence >= minConfidence {
            guard let clean = cleanVisionIdentifier(observation.identifier) else { continue }
            if ignoredVisionTaxonomy.contains(clean) { continue }
            if PhotoVisionPipelineCore.backgroundFillers.contains(clean) { continue }
            let score = min(max(Int((observation.confidence * 100.0).rounded()), 1), 100)
            concrete.append((clean, score))
            if concrete.count >= limit { break }
        }
        return concrete
    }

    private static func cleanVisionIdentifier(_ identifier: String) -> String? {
        let cleaned =
            identifier
            .replacingOccurrences(of: "_", with: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
        guard cleaned.count >= 2, cleaned.count <= 40 else { return nil }
        return cleaned
    }

    /// Scans a top-left-origin `CVPixelBuffer` foreground mask to compute a tight normalized rect.
    private static func maskBoundingRect(_ pixelBuffer: CVPixelBuffer) -> PhotoVisionNormalizedRect? {
        CVPixelBufferLockBaseAddress(pixelBuffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pixelBuffer, .readOnly) }
        guard let baseAddress = CVPixelBufferGetBaseAddress(pixelBuffer) else { return nil }
        let width = CVPixelBufferGetWidth(pixelBuffer)
        let height = CVPixelBufferGetHeight(pixelBuffer)
        let bytesPerRow = CVPixelBufferGetBytesPerRow(pixelBuffer)
        guard width > 0, height > 0 else { return nil }

        let format = CVPixelBufferGetPixelFormatType(pixelBuffer)
        let step = max(1, min(width, height) / 160)
        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1

        if format == kCVPixelFormatType_OneComponent32Float {
            for y in stride(from: 0, to: height, by: step) {
                let rowPtr = baseAddress.advanced(by: y * bytesPerRow).assumingMemoryBound(to: Float.self)
                for x in stride(from: 0, to: width, by: step) {
                    if rowPtr[x] > 0.5 {
                        if x < minX { minX = x }
                        if x > maxX { maxX = x }
                        if y < minY { minY = y }
                        if y > maxY { maxY = y }
                    }
                }
            }
        } else if format == kCVPixelFormatType_OneComponent8 {
            for y in stride(from: 0, to: height, by: step) {
                let rowPtr = baseAddress.advanced(by: y * bytesPerRow).assumingMemoryBound(to: UInt8.self)
                for x in stride(from: 0, to: width, by: step) {
                    if rowPtr[x] > 127 {
                        if x < minX { minX = x }
                        if x > maxX { maxX = x }
                        if y < minY { minY = y }
                        if y > maxY { maxY = y }
                    }
                }
            }
        } else {
            return nil
        }

        guard maxX >= minX, maxY >= minY else { return nil }
        return PhotoVisionNormalizedRect(
            x1: Float(minX) / Float(width),
            y1: Float(minY) / Float(height),
            x2: Float(min(width, maxX + step)) / Float(width),
            y2: Float(min(height, maxY + step)) / Float(height))
    }

    private static func expandRect(
        _ rect: PhotoVisionNormalizedRect, padding: Float
    ) -> PhotoVisionNormalizedRect {
        let padX = rect.width * padding
        let padY = rect.height * padding
        return PhotoVisionNormalizedRect(
            x1: rect.x1 - padX, y1: rect.y1 - padY,
            x2: rect.x2 + padX, y2: rect.y2 + padY)
    }

    private static func cropImage(_ image: CGImage, normalizedRect: PhotoVisionNormalizedRect) -> CGImage? {
        let w = CGFloat(image.width)
        let h = CGFloat(image.height)
        guard w > 1, h > 1 else { return nil }
        let cropRect = CGRect(
            x: floor(CGFloat(normalizedRect.x1) * w),
            y: floor(CGFloat(normalizedRect.y1) * h),
            width: max(2, ceil(CGFloat(normalizedRect.width) * w)),
            height: max(2, ceil(CGFloat(normalizedRect.height) * h))
        ).intersection(CGRect(x: 0, y: 0, width: w, height: h))
        guard cropRect.width >= 2, cropRect.height >= 2 else { return nil }
        return image.cropping(to: cropRect)
    }

    // MARK: - On-Demand Scoped Accurate OCR + Oriented Quads + Backdrop Sampling

    /// Queries Apple Vision's runtime-supported `.accurate` recognition languages at the latest revision.
    static func supportedAccurateRecognitionLanguages() -> [String] {
        let request = VNRecognizeTextRequest()
        request.revision = VNRecognizeTextRequest.currentRevision
        request.recognitionLevel = .accurate
        if let langs = try? request.supportedRecognitionLanguages(), !langs.isEmpty {
            return langs
        }
        request.revision = VNRecognizeTextRequestRevision3
        return (try? request.supportedRecognitionLanguages()) ?? []
    }

    /// Runs on-demand scoped `.accurate` OCR with oriented 4-corner quads and local backdrop
    /// luminance/stdev sampling for scene-routed overlay rendering.
    func recognizeSceneText(
        in image: CGImage,
        attachmentID: String,
        practiceLanguage: String,
        nativeLanguage: String
    ) async -> PhotoTextOcrSnapshot {
        evictIfEpochAdvanced()
        guard !attachmentID.isEmpty, !purgedIDs.contains(attachmentID) else { return .empty }
        let capturedGlobalEpoch = Self.currentPurgeEpoch()
        let cancelHook = cancellationCheck
        guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook) else {
            return .empty
        }
        let practice = PhotoTextOverlayLayout.canonicalLanguageCode(practiceLanguage)
        let native = PhotoTextOverlayLayout.canonicalLanguageCode(nativeLanguage)
        let cacheKey = "\(attachmentID)|\(practice)|\(native)"
        if let existing = ocrInFlight[cacheKey] {
            let existingSnapshot = await existing.task.value
            guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook),
                !purgedIDs.contains(attachmentID)
            else { return .empty }
            return existingSnapshot
        }
        let token = UUID()
        let yieldHook = pipelineYield
        let task = Task.detached(priority: .userInitiated) { () -> PhotoTextOcrSnapshot in
            let output = Self.runScopedAccurateOCR(
                in: image,
                practiceLanguage: practice,
                nativeLanguage: native,
                capturedGlobalEpoch: capturedGlobalEpoch,
                cancellationCheck: cancelHook)
            if let yieldHook { await yieldHook() }
            guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook) else {
                return .empty
            }
            return output
        }
        ocrInFlight[cacheKey] = (token, task)
        let snapshot = await task.value
        if ocrInFlight[cacheKey]?.token == token {
            ocrInFlight.removeValue(forKey: cacheKey)
        }
        guard !Self.isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancelHook),
            !purgedIDs.contains(attachmentID)
        else { return .empty }
        return snapshot
    }

    /// Synchronous scoped `.accurate` OCR extraction using `[practiceLang, nativeLang, "en-US"]`
    /// intersected with Vision's `supportedRecognitionLanguages` (never unconstrained auto-detect).
    static func runScopedAccurateOCR(
        in image: CGImage,
        practiceLanguage: String,
        nativeLanguage: String,
        supportedLanguagesOverride: [String]? = nil,
        capturedGlobalEpoch: UInt64 = currentPurgeEpoch(),
        cancellationCheck: (@Sendable () -> Bool)? = nil
    ) -> PhotoTextOcrSnapshot {
        let isStopped = { isCancelled(capturedGlobalEpoch: capturedGlobalEpoch, cancellationCheck: cancellationCheck) }
        guard !isStopped() else { return .empty }
        let supported = supportedLanguagesOverride ?? supportedAccurateRecognitionLanguages()
        let support = PhotoTextOverlayLayout.assessScriptSupport(
            practiceLanguage: practiceLanguage,
            nativeLanguage: nativeLanguage,
            supportedVisionLanguages: supported)
        guard support.canRunOcr, !isStopped() else { return .empty }

        let request = VNRecognizeTextRequest()
        request.revision = VNRecognizeTextRequest.currentRevision
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        request.automaticallyDetectsLanguage = false
        request.recognitionLanguages = support.recognitionLanguages

        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        do {
            try handler.perform([request])
        } catch {
            return .empty
        }
        guard !isStopped() else { return .empty }
        guard let observations = request.results, !observations.isEmpty else {
            return PhotoTextOcrSnapshot(
                lines: [],
                mergedBlocks: [],
                backgroundStatsByBlockID: [:],
                recognitionLanguages: support.recognitionLanguages)
        }

        var lines: [OcrLineInput] = []
        lines.reserveCapacity(observations.count)
        for (index, observation) in observations.enumerated() {
            if isStopped() { return .empty }
            guard let candidate = observation.topCandidates(1).first else { continue }
            guard candidate.confidence >= 0.30 else { continue }
            let collapsed =
                candidate.string
                .components(separatedBy: .whitespacesAndNewlines)
                .filter { !$0.isEmpty }
                .joined(separator: " ")
            guard !collapsed.isEmpty else { continue }

            let quad = OcrQuad(
                topLeft: visionToTopLeftNorm(observation.topLeft),
                topRight: visionToTopLeftNorm(observation.topRight),
                bottomRight: visionToTopLeftNorm(observation.bottomRight),
                bottomLeft: visionToTopLeftNorm(observation.bottomLeft))
            let bounds = quad.axisAlignedBounds
            guard bounds.width >= 6, bounds.height >= 4 else { continue }

            lines.append(
                OcrLineInput(
                    id: "ocr-line-\(index)",
                    text: collapsed,
                    confidence: Double(candidate.confidence),
                    quad: quad,
                    script: dominantScriptName(for: collapsed)))
        }

        guard !isStopped() else { return .empty }
        let mergedBlocks = PhotoTextOverlayLayout.mergeLines(lines)
        guard !isStopped() else { return .empty }
        let backgroundStats = sampleBorderBackgroundStats(in: image, blocks: mergedBlocks)
        guard !isStopped() else { return .empty }
        return PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: mergedBlocks,
            backgroundStatsByBlockID: backgroundStats,
            recognitionLanguages: support.recognitionLanguages)
    }

    /// Converts an Apple Vision normalized bottom-left point `(0...1)` into UIKit top-left `0...1000`.
    static func visionToTopLeftNorm(_ point: CGPoint) -> NormPoint {
        NormPoint(
            x: min(max(Double(point.x) * 1000.0, 0.0), 1000.0),
            y: min(max((1.0 - Double(point.y)) * 1000.0, 0.0), 1000.0))
    }

    /// Samples border pixels around each content OCR block from a single compact downsampled RGBA8
    /// raster (`<= 256px` longest edge) to drive WCAG AA backdrop matching and busy-meme detection.
    static func sampleBorderBackgroundStats(
        in image: CGImage,
        blocks: [MergedOcrBlock]
    ) -> [String: BackgroundSampleStats] {
        let contentBlocks = blocks.filter { $0.role == .content }
        guard !contentBlocks.isEmpty, image.width > 0, image.height > 0 else { return [:] }

        let maxDim = 256.0
        let scale = min(1.0, maxDim / Double(max(image.width, image.height)))
        let sampleW = max(1, Int((Double(image.width) * scale).rounded()))
        let sampleH = max(1, Int((Double(image.height) * scale).rounded()))
        let bytesPerRow = sampleW * 4
        var pixels = [UInt8](repeating: 0, count: bytesPerRow * sampleH)

        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        let drawn: Bool = pixels.withUnsafeMutableBytes { rawBuffer in
            guard let baseAddress = rawBuffer.baseAddress,
                let context = CGContext(
                    data: baseAddress,
                    width: sampleW,
                    height: sampleH,
                    bitsPerComponent: 8,
                    bytesPerRow: bytesPerRow,
                    space: CGColorSpaceCreateDeviceRGB(),
                    bitmapInfo: bitmapInfo)
            else { return false }
            context.interpolationQuality = .low
            context.draw(image, in: CGRect(x: 0, y: 0, width: sampleW, height: sampleH))
            return true
        }
        guard drawn else { return [:] }

        func pixelARGB(x: Int, y: Int) -> UInt32 {
            let cx = min(max(x, 0), sampleW - 1)
            let cy = min(max(y, 0), sampleH - 1)
            let offset = (cy * sampleW + cx) * 4
            let r = UInt32(pixels[offset])
            let g = UInt32(pixels[offset + 1])
            let b = UInt32(pixels[offset + 2])
            return (0xFF << 24) | (r << 16) | (g << 8) | b
        }

        let pad = 2
        var result: [String: BackgroundSampleStats] = [:]
        result.reserveCapacity(contentBlocks.count)
        for block in contentBlocks {
            let x1 = min(max(Int((Double(block.bounds.x1) / 1000.0) * Double(sampleW)) - pad, 0), sampleW - 1)
            let y1 = min(max(Int((Double(block.bounds.y1) / 1000.0) * Double(sampleH)) - pad, 0), sampleH - 1)
            let x2 = min(max(Int((Double(block.bounds.x2) / 1000.0) * Double(sampleW)) + pad, x1), sampleW - 1)
            let y2 = min(max(Int((Double(block.bounds.y2) / 1000.0) * Double(sampleH)) + pad, y1), sampleH - 1)
            let stepX = max(1, (x2 - x1) / 20)
            let stepY = max(1, (y2 - y1) / 10)
            var samples: [UInt32] = []
            samples.reserveCapacity(64)
            var x = x1
            while x <= x2 {
                samples.append(pixelARGB(x: x, y: y1))
                samples.append(pixelARGB(x: x, y: y2))
                x += stepX
            }
            var y = y1
            while y <= y2 {
                samples.append(pixelARGB(x: x1, y: y))
                samples.append(pixelARGB(x: x2, y: y))
                y += stepY
            }
            result[block.id] = PhotoTextOverlayLayout.analyzeBackgroundSamples(samples)
        }
        return result
    }
}
