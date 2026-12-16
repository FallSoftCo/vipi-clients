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
        case modelLoadFailed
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
            if Task.isCancelled { return [] }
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
        do {
            let loadedDFine = try MLModel(contentsOf: urls.dfine, configuration: config)
            let loadedSigLIP2 = try MLModel(contentsOf: urls.siglip2, configuration: config)
            dfineModel = loadedDFine
            siglip2Model = loadedSigLIP2
            return (loadedDFine, loadedSigLIP2)
        } catch {
            dfineModel = nil
            siglip2Model = nil
            throw EngineError.modelLoadFailed
        }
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
                sizes.withUnsafeMutableBytes { raw, strides in
                    let dst = raw.bindMemory(to: Int32.self)
                    let step = strides.count >= 2 ? strides[1] : 1
                    if dst.count > step {
                        dst[0] = Int32(Self.dfineInputSize)
                        dst[step] = Int32(Self.dfineInputSize)
                    }
                }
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
        array.withUnsafeMutableBytes { raw, strides in
            let dst = raw.bindMemory(to: Float.self)
            guard strides.count == 4 else { return }
            let channelStride = strides[1]
            let rowStride = strides[2]
            let colStride = strides[3]
            for y in 0..<size {
                let rowBase = y * rowStride
                let rgbaRow = y * bytesPerRow
                for x in 0..<size {
                    let rgbaOffset = rgbaRow + x * 4
                    let pixelBase = rowBase + x * colStride
                    dst[pixelBase] = (Float(rgba[rgbaOffset]) - mean) * scale
                    dst[channelStride + pixelBase] = (Float(rgba[rgbaOffset + 1]) - mean) * scale
                    dst[channelStride * 2 + pixelBase] = (Float(rgba[rgbaOffset + 2]) - mean) * scale
                }
            }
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

    /// Stride-aware, IOSurface-safe `MLMultiArray` reader with portable IEEE-754 FP16 decoding.
    private func copyFloatArray(from array: MLMultiArray, into dst: inout [Float]) {
        let shape = array.shape.map(\.intValue)
        let strides = array.strides.map(\.intValue)
        let logicalCount = shape.isEmpty ? array.count : shape.reduce(1, *)
        let count = min(dst.count, logicalCount)
        guard count > 0 else { return }

        let contiguous = Self.isCContiguous(shape: shape, strides: strides)
        switch array.dataType {
        case .float32:
            array.withUnsafeBytes { raw in
                let buf = raw.bindMemory(to: Float.self)
                Self.readStrided(
                    count: count, shape: shape, strides: strides, contiguous: contiguous, into: &dst
                ) { offset in offset >= 0 && offset < buf.count ? buf[offset] : 0 }
            }
        case .float16:
            array.withUnsafeBytes { raw in
                let buf = raw.bindMemory(to: UInt16.self)
                Self.readStrided(
                    count: count, shape: shape, strides: strides, contiguous: contiguous, into: &dst
                ) { offset in
                    offset >= 0 && offset < buf.count
                        ? PhotoVisionPipelineCore.fp16BitsToFloat(buf[offset]) : 0
                }
            }
        case .double:
            array.withUnsafeBytes { raw in
                let buf = raw.bindMemory(to: Double.self)
                Self.readStrided(
                    count: count, shape: shape, strides: strides, contiguous: contiguous, into: &dst
                ) { offset in offset >= 0 && offset < buf.count ? Float(buf[offset]) : 0 }
            }
        default:
            for idx in 0..<count {
                dst[idx] = array[idx].floatValue
            }
        }
    }

    private static func isCContiguous(shape: [Int], strides: [Int]) -> Bool {
        guard shape.count == strides.count, !shape.isEmpty else { return false }
        var expected = 1
        for axis in stride(from: shape.count - 1, through: 0, by: -1) {
            let extent = shape[axis]
            if extent > 1 && strides[axis] != expected { return false }
            expected *= max(extent, 1)
        }
        return true
    }

    private static func readStrided(
        count: Int,
        shape: [Int],
        strides: [Int],
        contiguous: Bool,
        into dst: inout [Float],
        readElement: (Int) -> Float
    ) {
        if contiguous || shape.count != strides.count || shape.isEmpty {
            for idx in 0..<count {
                dst[idx] = readElement(idx)
            }
            return
        }
        let rank = shape.count
        var coords = [Int](repeating: 0, count: rank)
        var offset = 0
        for outIdx in 0..<count {
            dst[outIdx] = readElement(offset)
            var axis = rank - 1
            while axis >= 0 {
                coords[axis] += 1
                offset += strides[axis]
                if coords[axis] < shape[axis] { break }
                offset -= coords[axis] * strides[axis]
                coords[axis] = 0
                axis -= 1
            }
        }
    }
}
