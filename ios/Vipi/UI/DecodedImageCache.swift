import CryptoKit
import Foundation
import ImageIO
import UIKit
import os

/// Bounded in-memory cache of downsampled `UIImage` thumbnails decoded off `@MainActor`
/// via `CGImageSourceCreateThumbnailAtIndex`. Cleared automatically on memory warnings
/// and explicitly from `VipiApp` / `AccountDeletion` with a purge-epoch barrier so in-flight
/// decodes cannot repopulate `NSCache` after sign-out or account erasure.
final class DecodedImageCache: @unchecked Sendable {
    static let shared = DecodedImageCache()
    private let cache = NSCache<NSString, UIImage>()
    private let purgeEpoch = OSAllocatedUnfairLock(initialState: UInt64(0))
    private var memoryWarningObserver: NSObjectProtocol?

    init(countLimit: Int = 128, totalCostLimit: Int = 16 * 1024 * 1024) {
        cache.countLimit = countLimit
        cache.totalCostLimit = totalCostLimit
        memoryWarningObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: nil
        ) { [weak self] _ in
            self?.handleMemoryWarning()
        }
    }

    deinit {
        if let memoryWarningObserver {
            NotificationCenter.default.removeObserver(memoryWarningObserver)
        }
    }

    static func dataHashHex(_ data: Data) -> String {
        // Constant-time bounded fingerprint for large JPEGs in `View.body`;
        // full SHA-256 for small payloads (<= 4 KiB).
        if data.count <= 4_096 {
            return SHA256.hash(data: data).prefix(16).map { String(format: "%02x", $0) }.joined()
        }
        var hasher = SHA256()
        var count = Int64(data.count)
        withUnsafeBytes(of: &count) { hasher.update(bufferPointer: $0) }
        let window = 64
        let step = max(1, (data.count - window) / 7)
        for index in 0..<8 {
            let startOffset = min(data.count - window, index * step)
            let start = data.index(data.startIndex, offsetBy: startOffset)
            let end = data.index(start, offsetBy: window)
            hasher.update(data: data[start..<end])
        }
        return hasher.finalize().prefix(16).map { String(format: "%02x", $0) }.joined()
    }

    static func avatarKey(peer: UUID, data: Data, maxPixelSize: Int) -> String {
        "avatar:\(peer.uuidString.lowercased()):\(maxPixelSize):\(dataHashHex(data))"
    }

    static func linkPreviewKey(url: String, data: Data, maxPixelSize: Int) -> String {
        "link:\(url):\(maxPixelSize):\(dataHashHex(data))"
    }

    func cachedImage(for key: String) -> UIImage? {
        cache.object(forKey: key as NSString)
    }

    func handleMemoryWarning() {
        purgeEpoch.withLock {
            $0 &+= 1
            cache.removeAllObjects()
        }
    }

    func decodeAndCache(data: Data, key: String, maxPixelSize: Int) async -> UIImage? {
        if let existing = cachedImage(for: key) {
            return existing
        }
        let capturedEpoch = purgeEpoch.withLock { $0 }
        let targetMax = max(16, min(maxPixelSize, 1024))
        let decoded = await Task.detached(priority: .userInitiated) { [weak self] () -> UIImage? in
            guard !Task.isCancelled else { return nil }
            guard let cgImage = Self.decodeThumbnailCGImage(data: data, maxPixelSize: targetMax) else {
                return nil
            }
            guard !Task.isCancelled else { return nil }
            let image = UIImage(cgImage: cgImage)
            let cost = max(1, cgImage.bytesPerRow * cgImage.height)
            guard !Task.isCancelled, let self else { return nil }
            let shouldStore = self.purgeEpoch.withLock { current -> Bool in
                guard current == capturedEpoch else { return false }
                self.cache.setObject(image, forKey: key as NSString, cost: cost)
                return true
            }
            return shouldStore ? image : nil
        }.value
        return decoded
    }

    nonisolated static func decodeThumbnailCGImage(data: Data, maxPixelSize: Int) -> CGImage? {
        guard !data.isEmpty else { return nil }
        guard
            let source = CGImageSourceCreateWithData(
                data as CFData,
                [kCGImageSourceShouldCache: false] as CFDictionary)
        else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: max(16, maxPixelSize)
        ]
        return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    }
}
