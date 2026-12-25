import CoreGraphics
import Foundation
import ImageIO
import os
import UniformTypeIdentifiers

extension AttachmentRepository {
    enum PhotoFailure: Error { case dimensions }

    static func checkPhotoDimensions(width: Int, height: Int) throws {
        guard (1...16384).contains(width), (1...16384).contains(height), width * height <= 64_000_000 else {
            throw PhotoFailure.dimensions
        }
    }

    static func orientAndCapImage(_ image: CGImage, orientation: UInt32, maxPixelSize: Int) -> CGImage? {
        let safeMax = max(1, maxPixelSize)
        let swapsAxes = (5...8).contains(orientation)
        let uprightW = swapsAxes ? image.height : image.width
        let uprightH = swapsAxes ? image.width : image.height
        guard uprightW > 0, uprightH > 0 else { return nil }
        let longest = max(uprightW, uprightH)
        let scale = longest > safeMax ? CGFloat(safeMax) / CGFloat(longest) : 1.0
        let dstW = max(1, Int((CGFloat(uprightW) * scale).rounded()))
        let dstH = max(1, Int((CGFloat(uprightH) * scale).rounded()))
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard
            let context = CGContext(
                data: nil, width: dstW, height: dstH, bitsPerComponent: 8, bytesPerRow: 0,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: bitmapInfo)
        else { return nil }
        let w = CGFloat(dstW)
        let h = CGFloat(dstH)
        let transform: CGAffineTransform
        switch orientation {
        case 2: transform = CGAffineTransform(a: -1, b: 0, c: 0, d: 1, tx: w, ty: 0)
        case 3: transform = CGAffineTransform(a: -1, b: 0, c: 0, d: -1, tx: w, ty: h)
        case 4: transform = CGAffineTransform(a: 1, b: 0, c: 0, d: -1, tx: 0, ty: h)
        case 5: transform = CGAffineTransform(a: 0, b: -1, c: -1, d: 0, tx: w, ty: h)
        case 6: transform = CGAffineTransform(a: 0, b: -1, c: 1, d: 0, tx: 0, ty: h)
        case 7: transform = CGAffineTransform(a: 0, b: 1, c: 1, d: 0, tx: 0, ty: 0)
        case 8: transform = CGAffineTransform(a: 0, b: 1, c: -1, d: 0, tx: w, ty: 0)
        default: transform = .identity
        }
        context.interpolationQuality = .high
        context.concatenate(transform)
        let drawSize = swapsAxes ? CGSize(width: h, height: w) : CGSize(width: w, height: h)
        context.draw(image, in: CGRect(origin: .zero, size: drawSize))
        return context.makeImage()
    }

    static func decodeSafeThumbnail(source: CGImageSource, maxPixelSize: Int) -> CGImage? {
        let safeMax = max(1, maxPixelSize)
        guard let type = CGImageSourceGetType(source),
            UTType(type as String)?.conforms(to: .image) == true,
            let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
            let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
            let height = properties[kCGImagePropertyPixelHeight] as? NSNumber,
            (try? checkPhotoDimensions(width: width.intValue, height: height.intValue)) != nil
        else { return nil }
        if let thumb = CGImageSourceCreateThumbnailAtIndex(
            source, 0,
            [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceShouldCacheImmediately: true,
                kCGImageSourceThumbnailMaxPixelSize: safeMax
            ] as CFDictionary)
        {
            if max(thumb.width, thumb.height) <= safeMax { return thumb }
            return orientAndCapImage(thumb, orientation: 1, maxPixelSize: safeMax)
        }
        // Fail closed on oversized images if thumbnail decode fails so a 64 MP bitmap never hits RAM.
        guard max(width.intValue, height.intValue) <= safeMax,
            let raw = CGImageSourceCreateImageAtIndex(
                source, 0, [kCGImageSourceShouldCacheImmediately: false] as CFDictionary)
        else { return nil }
        let orientation = (properties[kCGImagePropertyOrientation] as? NSNumber)?.uint32Value ?? 1
        if orientation == 1, max(raw.width, raw.height) <= safeMax { return raw }
        return orientAndCapImage(raw, orientation: orientation, maxPixelSize: safeMax)
    }
}

/// Bounded in-memory LRU of locally decrypted drawer thumbnails; cleared on delete, sign-out, or account erasure.
actor ChatMediaDrawerThumbnailCache {
    static let shared = ChatMediaDrawerThumbnailCache()
    private static let maxEntries = 96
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

    private var images: [String: CGImage] = [:]
    private var order: [String] = []
    private var observedGlobalEpoch: UInt64 = 0

    private func evictIfEpochAdvanced() {
        let current = Self.currentPurgeEpoch()
        guard current != observedGlobalEpoch else { return }
        images.removeAll()
        order.removeAll()
        observedGlobalEpoch = current
    }

    /// Evicts cached thumbnails only if a synchronous purge epoch bump occurred since last access.
    func evictStaleForEpoch() {
        evictIfEpochAdvanced()
    }

    func image(account: UUID, attachmentID: String) -> CGImage? {
        evictIfEpochAdvanced()
        let key = "\(account.uuidString.lowercased())/\(attachmentID)"
        guard let value = images[key] else { return nil }
        if let idx = order.firstIndex(of: key) {
            order.remove(at: idx)
            order.append(key)
        }
        return value
    }

    func store(_ image: CGImage, account: UUID, attachmentID: String, epoch: UInt64? = nil) {
        evictIfEpochAdvanced()
        if let epoch, epoch != Self.currentPurgeEpoch() { return }
        let key = "\(account.uuidString.lowercased())/\(attachmentID)"
        images[key] = image
        if let idx = order.firstIndex(of: key) {
            order.remove(at: idx)
        }
        order.append(key)
        if order.count > Self.maxEntries {
            let overflow = order.count - Self.maxEntries
            for evicted in order.prefix(overflow) {
                images.removeValue(forKey: evicted)
            }
            order.removeFirst(overflow)
        }
    }

    func purge(attachmentIDs: Set<String>) {
        evictIfEpochAdvanced()
        guard !attachmentIDs.isEmpty else { return }
        let suffixMatches = images.keys.filter { key in
            attachmentIDs.contains { key.hasSuffix("/" + $0) }
        }
        for key in suffixMatches {
            images.removeValue(forKey: key)
            order.removeAll { $0 == key }
        }
    }

    func reset() {
        observedGlobalEpoch = Self.currentPurgeEpoch()
        images.removeAll()
        order.removeAll()
    }
}
