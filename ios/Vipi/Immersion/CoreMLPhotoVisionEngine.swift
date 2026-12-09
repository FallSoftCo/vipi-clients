import CoreGraphics
import CoreML
import CoreVideo
import Foundation
import VipiCore

/// Ownership: On-device CoreML two-stage object tagging engine mirroring Android's
/// `D-FINE-S + SigLIP2 + Hierarchical Word Packs` architecture whenever compiled CoreML models
/// (`dfine_s.mlmodelc`, `siglip2_vision.mlmodelc`) are installed in `PhotoVisionStore`.
/// Threading: Synchronized via `NSLock` (`@unchecked Sendable`); all CoreML `MLModel`
/// allocations and synchronous predictions stay confined to this lock on background queues.
/// Security: Processes in-memory `CGImage` crops strictly on device with zero network I/O.
final class CoreMLPhotoVisionEngine: @unchecked Sendable {
    private static let dfineInputSize = 640
    private static let siglip2InputSize = 256

    enum EngineError: Error {
        case modelsNotInstalled
        case invalidTensorOutput
        case pixelBufferFailed
    }

    private let store: PhotoVisionStore
    private let lock = NSLock()
    private var dfineModel: MLModel?
    private var siglip2Model: MLModel?

    init(store: PhotoVisionStore = .shared) {
        self.store = store
    }

    func unloadModels() {
        lock.lock()
        dfineModel = nil
        siglip2Model = nil
        lock.unlock()
    }

    func detectAndTagObjects(in image: CGImage, packs: PhotoVisionWordPacks) throws -> [PhotoVisionTag] {
        lock.lock()
        defer { lock.unlock() }
        let (dfine, siglip2) = try loadModelsLocked()

        let (logits, predBoxes) = try runDFine(model: dfine, image: image)
        let proposals = PhotoVisionPipelineCore.decodeDFineProposals(
            logits: logits,
            predBoxes: predBoxes,
            dfineLabels: packs.dfineLabels)
        guard !proposals.isEmpty else { return [] }

        let proposalRects = proposals.map(\.rect)
        var resolved: [PhotoVisionTag] = []
        resolved.reserveCapacity(proposals.count)

        for (index, proposal) in proposals.enumerated() {
            let cropRect = PhotoVisionPipelineCore.neighborAwareCropRect(for: index, proposals: proposalRects)
            guard let crop = cropImage(image, normalizedRect: cropRect) else { continue }
            guard let embedding = try? runSigLIP2(model: siglip2, crop: crop, dim: packs.embeddingDim) else {
                continue
            }
            if let tag = PhotoVisionPipelineCore.resolveObjectTag(
                proposal: proposal,
                cropEmbedding: embedding,
                packs: packs,
                tagID: "obj-\(index)")
            {
                resolved.append(tag)
            }
        }
        return resolved
    }

    private func loadModelsLocked() throws -> (MLModel, MLModel) {
        if let dfineModel, let siglip2Model { return (dfineModel, siglip2Model) }
        guard let urls = store.modelURLs() else { throw EngineError.modelsNotInstalled }
        let config = MLModelConfiguration()
        config.computeUnits = .all
        let loadedDFine = try MLModel(contentsOf: urls.dfine, configuration: config)
        let loadedSigLIP2 = try MLModel(contentsOf: urls.siglip2, configuration: config)
        dfineModel = loadedDFine
        siglip2Model = loadedSigLIP2
        return (loadedDFine, loadedSigLIP2)
    }

    private func runDFine(model: MLModel, image: CGImage) throws -> (logits: [Float], predBoxes: [Float]) {
        let inputs = model.modelDescription.inputDescriptionsByName
        var featureMap: [String: Any] = [:]

        for (name, desc) in inputs {
            if desc.type == .image {
                let width = desc.imageConstraint?.pixelsWide ?? Self.dfineInputSize
                let height = desc.imageConstraint?.pixelsHigh ?? Self.dfineInputSize
                featureMap[name] = try MLFeatureValue(
                    cgImage: image, pixelsWide: width, pixelsHigh: height,
                    pixelFormatType: kCVPixelFormatType_32BGRA, options: nil)
            } else if name.lowercased().contains("size") {
                let sizes = try MLMultiArray(shape: [1, 2], dataType: .int32)
                let ptr = sizes.dataPointer.bindMemory(to: Int32.self, capacity: 2)
                ptr[0] = Int32(Self.dfineInputSize)
                ptr[1] = Int32(Self.dfineInputSize)
                featureMap[name] = sizes
            } else {
                featureMap[name] = try makeCHWTensor(
                    from: image, size: Self.dfineInputSize, mean: 0.0, scale: 1.0 / 255.0)
            }
        }

        let provider = try MLDictionaryFeatureProvider(dictionary: featureMap)
        let output = try model.prediction(from: provider)

        let expectedLogits = PhotoVisionPipelineCore.dfineNumQueries * PhotoVisionPipelineCore.dfineNumClasses
        let expectedBoxes = PhotoVisionPipelineCore.dfineNumQueries * 4

        let logitsArray =
            output.featureValue(for: "logits")?.multiArrayValue
            ?? output.featureNames.compactMap { output.featureValue(for: $0)?.multiArrayValue }
            .first { $0.count == expectedLogits }
        let boxesArray =
            output.featureValue(for: "pred_boxes")?.multiArrayValue
            ?? output.featureValue(for: "boxes")?.multiArrayValue
            ?? output.featureNames.compactMap { output.featureValue(for: $0)?.multiArrayValue }
            .first { $0.count == expectedBoxes }

        guard let logitsArray, let boxesArray,
            logitsArray.count >= expectedLogits, boxesArray.count >= expectedBoxes
        else { throw EngineError.invalidTensorOutput }

        var logits = [Float](repeating: 0, count: expectedLogits)
        var boxes = [Float](repeating: 0, count: expectedBoxes)
        copyFloatArray(from: logitsArray, into: &logits)
        copyFloatArray(from: boxesArray, into: &boxes)
        return (logits, boxes)
    }

    private func runSigLIP2(model: MLModel, crop: CGImage, dim: Int) throws -> [Float] {
        let inputs = model.modelDescription.inputDescriptionsByName
        var featureMap: [String: Any] = [:]
        for (name, desc) in inputs {
            if desc.type == .image {
                let width = desc.imageConstraint?.pixelsWide ?? Self.siglip2InputSize
                let height = desc.imageConstraint?.pixelsHigh ?? Self.siglip2InputSize
                featureMap[name] = try MLFeatureValue(
                    cgImage: crop, pixelsWide: width, pixelsHigh: height,
                    pixelFormatType: kCVPixelFormatType_32BGRA, options: nil)
            } else {
                // SigLIP2 standard normalization: (pixel / 255.0 - 0.5) / 0.5 = pixel * (2 / 255) - 1.
                featureMap[name] = try makeCHWTensor(
                    from: crop, size: Self.siglip2InputSize, mean: 127.5, scale: 1.0 / 127.5)
            }
        }
        let provider = try MLDictionaryFeatureProvider(dictionary: featureMap)
        let output = try model.prediction(from: provider)

        let embeddingArray =
            output.featureValue(for: "pooler_output")?.multiArrayValue
            ?? output.featureValue(for: "image_embeds")?.multiArrayValue
            ?? output.featureNames.compactMap { output.featureValue(for: $0)?.multiArrayValue }
            .first { $0.count == dim }
        guard let embeddingArray, embeddingArray.count >= dim else {
            throw EngineError.invalidTensorOutput
        }
        var embedding = [Float](repeating: 0, count: dim)
        copyFloatArray(from: embeddingArray, into: &embedding)
        return PhotoVisionPipelineCore.l2Normalize(embedding)
    }

    private func makeCHWTensor(from image: CGImage, size: Int, mean: Float, scale: Float) throws -> MLMultiArray {
        let bytesPerRow = size * 4
        var rgba = [UInt8](repeating: 0, count: size * bytesPerRow)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGImageAlphaInfo.noneSkipLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        let rendered = rgba.withUnsafeMutableBytes { raw -> Bool in
            guard let ptr = raw.baseAddress,
                let ctx = CGContext(
                    data: ptr, width: size, height: size, bitsPerComponent: 8,
                    bytesPerRow: bytesPerRow, space: colorSpace, bitmapInfo: bitmapInfo)
            else { return false }
            ctx.interpolationQuality = .high
            ctx.draw(image, in: CGRect(x: 0, y: 0, width: size, height: size))
            return true
        }
        guard rendered else { throw EngineError.pixelBufferFailed }

        let array = try MLMultiArray(
            shape: [1, 3, NSNumber(value: size), NSNumber(value: size)],
            dataType: .float32)
        let planeSize = size * size
        let dst = array.dataPointer.bindMemory(to: Float.self, capacity: planeSize * 3)
        for pixel in 0..<planeSize {
            let offset = pixel * 4
            dst[pixel] = (Float(rgba[offset]) - mean) * scale
            dst[planeSize + pixel] = (Float(rgba[offset + 1]) - mean) * scale
            dst[planeSize * 2 + pixel] = (Float(rgba[offset + 2]) - mean) * scale
        }
        return array
    }

    private func cropImage(_ image: CGImage, normalizedRect: PhotoVisionNormalizedRect) -> CGImage? {
        let w = CGFloat(image.width)
        let h = CGFloat(image.height)
        guard w > 1, h > 1 else { return nil }
        let x = floor(CGFloat(normalizedRect.x1) * w)
        let y = floor(CGFloat(normalizedRect.y1) * h)
        let rectW = max(2, ceil(CGFloat(normalizedRect.width) * w))
        let rectH = max(2, ceil(CGFloat(normalizedRect.height) * h))
        let cropRect = CGRect(x: x, y: y, width: rectW, height: rectH)
            .intersection(CGRect(x: 0, y: 0, width: w, height: h))
        guard cropRect.width >= 2, cropRect.height >= 2 else { return nil }
        return image.cropping(to: cropRect)
    }

    private func copyFloatArray(from array: MLMultiArray, into dst: inout [Float]) {
        let count = min(dst.count, array.count)
        switch array.dataType {
        case .float32:
            let ptr = array.dataPointer.bindMemory(to: Float.self, capacity: count)
            for idx in 0..<count { dst[idx] = ptr[idx] }
        case .float16:
            let ptr = array.dataPointer.bindMemory(to: Float16.self, capacity: count)
            for idx in 0..<count { dst[idx] = Float(ptr[idx]) }
        default:
            for idx in 0..<count { dst[idx] = array[idx].floatValue }
        }
    }
}
