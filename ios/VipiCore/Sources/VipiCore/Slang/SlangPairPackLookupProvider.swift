import Foundation
import os

/// Thread-safe, zero-network, read-only LRU reader over installed bidirectional `.vsl2` packs
/// stored in the shared App Group container (`group.co.fallsoft.vipi.notifications/slang-pairs-v2/{a}-{b}.vsl2`).
/// Safe for direct use inside the 24 MB `VipiNotificationService` extension (`mmap` clean VM only).
public final class SlangPairPackLookupProvider: Sendable {
    public static let appGroupIdentifier = "group.co.fallsoft.vipi.notifications"
    public static let directoryName = "slang-pairs-v2"

    /// Main-app shared provider (caches up to 6 `mmap`'d pair readers).
    public static let shared = SlangPairPackLookupProvider(maxCachedPacks: 6)

    /// Notification Service Extension provider (strictly capped at 2 `mmap`'d pair readers < 2 MB VM).
    public static let notificationExtension = SlangPairPackLookupProvider(
        maxCachedPacks: 2,
        cacheMisses: false
    )

    private struct CacheState: Sendable {
        var readers: [String: Vsl2PairPackReader] = [:]
        var missing: Set<String> = []
        var order: [String] = []
        var generation: UInt64 = 0
    }

    public let storageRoot: URL
    public let maxCachedPacks: Int
    public let cacheMisses: Bool
    private let state = OSAllocatedUnfairLock(initialState: CacheState())

    public init(storageRoot: URL? = nil, maxCachedPacks: Int = 6, cacheMisses: Bool = true) {
        self.storageRoot = storageRoot ?? Self.defaultAppGroupStorageRoot()
        self.maxCachedPacks = max(1, maxCachedPacks)
        self.cacheMisses = cacheMisses
    }

    public static func defaultAppGroupStorageRoot() -> URL {
        if let container = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: appGroupIdentifier
        ) {
            return container.appendingPathComponent(directoryName, isDirectory: true)
        }
        let appSupport =
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return appSupport.appendingPathComponent(directoryName, isDirectory: true)
    }

    public func packURL(for lang1: String, and lang2: String) -> URL? {
        guard let key = SlangPairCatalogParser.canonicalPairId(lang1, lang2) else { return nil }
        return storageRoot.appendingPathComponent("\(key).vsl2", isDirectory: false)
    }

    /// Returns a cached `mmap`'d bidirectional reader for `(lang1, lang2)`, or `nil` if absent/corrupt.
    /// Never performs network I/O.
    public func reader(for lang1: String, and lang2: String) -> Vsl2PairPackReader? {
        guard let (a, b) = SlangPairCatalogParser.canonicalPairLangs(lang1, lang2) else { return nil }
        let key = "\(a)-\(b)"

        let cached = state.withLock { s -> (hit: Bool, reader: Vsl2PairPackReader?, gen: UInt64) in
            if let existing = s.readers[key] {
                if let idx = s.order.firstIndex(of: key) { s.order.remove(at: idx) }
                s.order.append(key)
                return (true, existing, s.generation)
            }
            if s.missing.contains(key) {
                return (true, nil, s.generation)
            }
            return (false, nil, s.generation)
        }
        if cached.hit { return cached.reader }

        let url = storageRoot.appendingPathComponent("\(key).vsl2", isDirectory: false)
        let loaded: Vsl2PairPackReader? = {
            guard let candidate = try? Vsl2PairPackReader(contentsOf: url),
                candidate.langA == a, candidate.langB == b
            else { return nil }
            return candidate
        }()

        state.withLock { s in
            guard s.generation == cached.gen else { return }
            guard let loaded else {
                if cacheMisses { s.missing.insert(key) }
                return
            }
            s.missing.remove(key)
            s.readers[key] = loaded
            if let idx = s.order.firstIndex(of: key) { s.order.remove(at: idx) }
            s.order.append(key)
            while s.order.count > maxCachedPacks {
                let evicted = s.order.removeFirst()
                s.readers.removeValue(forKey: evicted)
            }
        }
        return loaded
    }

    public func invalidate(_ lang1: String, _ lang2: String) {
        guard let key = SlangPairCatalogParser.canonicalPairId(lang1, lang2) else { return }
        state.withLock { s in
            s.generation &+= 1
            s.missing.remove(key)
            s.readers.removeValue(forKey: key)
            if let idx = s.order.firstIndex(of: key) { s.order.remove(at: idx) }
        }
    }

    public func invalidateAll() {
        state.withLock { s in
            s.generation &+= 1
            s.missing.removeAll()
            s.readers.removeAll()
            s.order.removeAll()
        }
    }
}
