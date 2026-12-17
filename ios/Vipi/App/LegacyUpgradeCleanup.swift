import Foundation
import os

/// Ownership: One-time idempotent startup & account-erasure sweeper for permanently
/// orphaned files and `UserDefaults` keys left behind by removed pre-v1.1.1 iOS
/// dependencies (Google ML Kit Translate/LanguageID and eSpeak NG).
/// Threading: Stateless `Sendable` helpers; `scheduleLaunchCleanup()` runs off the
/// main actor at `.utility` priority so cold launch never stalls unlinking 40+ MB.
/// Security: Refuses to traverse symbolic links and strictly scopes deletions to
/// exact removed-dependency prefixes, preserving all active user vaults, attachments,
/// preferences, Bergamot packs, neural voices, and pronunciation packs.
enum LegacyUpgradeCleanup {
    struct SweepResult: Equatable, Sendable {
        let removedDirectories: Int
        let removedDefaultsKeys: Int
    }

    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "LegacyUpgradeCleanup")

    private static let appSupportPrefixes = [
        "com.google.mlkit",
        "espeak-ng-",
        "vipi-speech-699e7969"
    ]

    private static let cachePrefixes = [
        "com.google.mlkit",
        "espeak-ng-",
        "vipi-speech-699e7969"
    ]

    private static let cacheExactNames: Set<String> = [
        "CCTClearcutLogger",
        "PHTPhenotype",
        "google-sdks-events"
    ]

    private static let legacyDefaultsPrefixes = [
        "com.google.firebase.ml.",
        "com.google.mlkit.",
        "com.google.GTMSessionFetcher."
    ]

    static func scheduleLaunchCleanup() {
        Task.detached(priority: .utility) {
            _ = sweepRemovedDependencies()
        }
    }

    @discardableResult
    static func sweepRemovedDependencies(
        applicationSupport: URL? = nil,
        caches: URL? = nil,
        defaults: UserDefaults = .standard
    ) -> SweepResult {
        let fm = FileManager.default
        let appSupportRoot =
            applicationSupport
            ?? fm.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
        let cachesRoot =
            caches
            ?? fm.urls(for: .cachesDirectory, in: .userDomainMask).first

        var removedDirs = 0
        if let appSupportRoot {
            removedDirs += sweepDirectory(appSupportRoot, fm: fm) { name in
                appSupportPrefixes.contains(where: { name.hasPrefix($0) })
            }
        }
        if let cachesRoot {
            removedDirs += sweepDirectory(cachesRoot, fm: fm) { name in
                cacheExactNames.contains(name) || cachePrefixes.contains(where: { name.hasPrefix($0) })
            }
        }

        var removedKeys = 0
        for key in defaults.dictionaryRepresentation().keys {
            if legacyDefaultsPrefixes.contains(where: { key.hasPrefix($0) }) {
                defaults.removeObject(forKey: key)
                removedKeys += 1
            }
        }
        return SweepResult(removedDirectories: removedDirs, removedDefaultsKeys: removedKeys)
    }

    private static func isRealDirectory(_ url: URL) -> Bool {
        guard url.isFileURL else { return false }
        guard
            let values = try? url.resourceValues(forKeys: [.isDirectoryKey, .isSymbolicLinkKey]),
            values.isDirectory == true,
            values.isSymbolicLink != true
        else { return false }
        let standardized = url.standardizedFileURL.pathComponents
        let resolved = url.standardizedFileURL.resolvingSymlinksInPath().pathComponents
        return standardized == resolved
    }

    private static func sweepDirectory(_ root: URL, fm: FileManager, matching: (String) -> Bool) -> Int {
        guard isRealDirectory(root) else { return 0 }
        guard
            let children = try? fm.contentsOfDirectory(
                at: root,
                includingPropertiesForKeys: [.isSymbolicLinkKey],
                options: []
            )
        else { return 0 }
        var removed = 0
        for child in children {
            let name = child.lastPathComponent
            guard matching(name) else { continue }
            let values = try? child.resourceValues(forKeys: [.isSymbolicLinkKey])
            if values?.isSymbolicLink == true { continue }
            do {
                try fm.removeItem(at: child)
                removed += 1
            } catch {
                let nsError = error as NSError
                logger.debug(
                    "Skipped legacy cleanup item (domain=\(nsError.domain, privacy: .public), code=\(nsError.code, privacy: .public))"
                )
            }
        }
        return removed
    }
}
