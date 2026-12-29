import Foundation
import os

/// Thread-safe, zero-network, read-only LRU reader over installed `.vsl1` packs stored in the
/// shared App Group container (`group.co.fallsoft.vipi.notifications/slang-v1/{lang}.vsl1`).
/// Safe for direct use inside the 24 MB `VipiNotificationService` extension (`mmap` clean VM only).
public final class SlangPackLookupProvider: Sendable {
    public static let appGroupIdentifier = "group.co.fallsoft.vipi.notifications"
    public static let directoryName = "slang-v1"

    /// Main-app shared provider (caches up to 6 `mmap`'d readers).
    public static let shared = SlangPackLookupProvider(maxCachedPacks: 6)

    /// Notification Service Extension provider (strictly capped at 2 `mmap`'d readers).
    public static let notificationExtension = SlangPackLookupProvider(maxCachedPacks: 2, cacheMisses: false)

    private struct CacheState: Sendable {
        var readers: [String: Vsl1PackReader] = [:]
        var missing: Set<String> = []
        var order: [String] = []
        var installedLanguages: [String]? = nil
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

    public func packURL(for language: String) -> URL {
        let key = SlangTranslationAugmenter.canonicalLanguage(language)
        return storageRoot.appendingPathComponent("\(key).vsl1", isDirectory: false)
    }

    /// Returns a cached `mmap`'d reader for `language`, or `nil` if not installed or corrupt.
    /// Never performs network I/O.
    public func reader(for language: String) -> Vsl1PackReader? {
        let key = SlangTranslationAugmenter.canonicalLanguage(language)
        guard !key.isEmpty,
            key.utf8.allSatisfy({ (0x61...0x7A).contains($0) || (0x30...0x39).contains($0) || $0 == 0x2D })
        else { return nil }

        let cached = state.withLock { s -> (hit: Bool, reader: Vsl1PackReader?, gen: UInt64) in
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

        let url = storageRoot.appendingPathComponent("\(key).vsl1", isDirectory: false)
        let loaded = try? Vsl1PackReader(contentsOf: url)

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

    /// Returns sorted canonical language codes for `.vsl1` packs present in `storageRoot`.
    /// Cached in memory and refreshed on `invalidate(_:)` / `clearCache()`.
    public func installedLanguages() -> [String] {
        let cached = state.withLock { s -> (hit: Bool, langs: [String], gen: UInt64) in
            if let existing = s.installedLanguages {
                return (true, existing, s.generation)
            }
            return (false, [], s.generation)
        }
        if cached.hit { return cached.langs }

        let scanned: [String]
        if let files = try? FileManager.default.contentsOfDirectory(
            at: storageRoot,
            includingPropertiesForKeys: nil,
            options: [.skipsHiddenFiles]
        ) {
            var seen = Set<String>()
            var langs: [String] = []
            for file in files where file.pathExtension.lowercased() == "vsl1" {
                let stem = file.deletingPathExtension().lastPathComponent
                let key = SlangTranslationAugmenter.canonicalLanguage(stem)
                if !key.isEmpty,
                    key.utf8.allSatisfy({
                        (0x61...0x7A).contains($0) || (0x30...0x39).contains($0) || $0 == 0x2D
                    }),
                    seen.insert(key).inserted
                {
                    langs.append(key)
                }
            }
            langs.sort()
            scanned = langs
        } else {
            scanned = []
        }

        state.withLock { s in
            guard s.generation == cached.gen else { return }
            s.installedLanguages = scanned
        }
        return scanned
    }

    /// Invalidates cached state for `language` (call after installing or deleting a pack).
    public func invalidate(_ language: String) {
        let key = SlangTranslationAugmenter.canonicalLanguage(language)
        state.withLock { s in
            s.generation &+= 1
            s.missing.remove(key)
            s.readers.removeValue(forKey: key)
            s.order.removeAll { $0 == key }
            s.installedLanguages = nil
        }
    }

    /// Clears all cached `mmap`'d readers and negative-lookup entries.
    public func clearCache() {
        state.withLock { s in
            s.generation &+= 1
            s.readers.removeAll()
            s.missing.removeAll()
            s.order.removeAll()
            s.installedLanguages = nil
        }
    }
}
