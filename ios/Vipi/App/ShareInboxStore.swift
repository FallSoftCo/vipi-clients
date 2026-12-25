import Foundation
import VipiCore

/// Manages the dedicated zero-vault-key App Group (`group.co.fallsoft.vipi.share`) shared with
/// `VipiShareExtension`. Stores ONLY sanitized `share-targets.json` and transient `inbox/<id>/`
/// payloads — never message history, Signal keys, or SQLite vault files.
enum ShareInboxStore {
    private static let inboxDirName = "inbox"
    private static let targetsFileName = "share-targets.json"
    private static let shareIDPattern = "^[a-f0-9-]{36}$"

    static func defaultContainerURL() -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: ShareTargetPolicy.shareAppGroupID)
    }

    static func parseIncomingShareID(from url: URL) -> String? {
        guard url.scheme?.lowercased() == ShareTargetPolicy.shareURLScheme,
            url.host?.lowercased() == "share"
        else { return nil }
        let candidate = url.pathComponents.dropFirst().first?.lowercased() ?? ""
        return candidate.range(of: shareIDPattern, options: .regularExpression) != nil ? candidate : nil
    }

    static func exportTrustedTargets(
        _ targets: [ShareTargetEntry],
        isGuest: Bool,
        isSignedIn: Bool,
        containerURL: URL? = defaultContainerURL()
    ) throws {
        guard let container = containerURL else { return }
        let fm = FileManager.default
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let snapshot = ShareTargetsSnapshot(
            isSignedIn: isSignedIn,
            isGuest: isGuest,
            updatedAtMs: nowMs,
            targets: targets
        )
        let data = try JSONEncoder().encode(snapshot)
        let temp = container.appendingPathComponent(".\(targetsFileName).tmp")
        let dest = container.appendingPathComponent(targetsFileName)
        guard
            fm.createFile(
                atPath: temp.path,
                contents: nil,
                attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete]
            )
        else { return }
        try data.write(to: temp, options: [])
        if fm.fileExists(atPath: dest.path) {
            _ = try fm.replaceItemAt(dest, withItemAt: temp)
        } else {
            try fm.moveItem(at: temp, to: dest)
        }
    }

    static func loadTrustedTargets(containerURL: URL? = defaultContainerURL()) -> [ShareTargetEntry] {
        guard let url = containerURL?.appendingPathComponent(targetsFileName),
            let data = try? Data(contentsOf: url),
            let snapshot = try? JSONDecoder().decode(ShareTargetsSnapshot.self, from: data)
        else { return [] }
        return snapshot.targets
    }

    static func loadPendingShares(containerURL: URL? = defaultContainerURL()) -> [StagedShareManifest] {
        guard let container = containerURL else { return [] }
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        guard let dirs = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil) else { return [] }
        var results: [StagedShareManifest] = []
        for dir in dirs {
            let manifestURL = dir.appendingPathComponent("manifest.json")
            guard let data = try? Data(contentsOf: manifestURL),
                let manifest = try? JSONDecoder().decode(StagedShareManifest.self, from: data)
            else { continue }
            results.append(manifest)
        }
        return results.sorted { $0.createdAtMs < $1.createdAtMs }
    }

    static func loadShare(id: String, containerURL: URL? = defaultContainerURL()) -> StagedShareManifest? {
        guard id.range(of: shareIDPattern, options: .regularExpression) != nil,
            let container = containerURL
        else { return nil }
        let manifestURL = container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(id, isDirectory: true)
            .appendingPathComponent("manifest.json")
        guard let data = try? Data(contentsOf: manifestURL) else { return nil }
        return try? JSONDecoder().decode(StagedShareManifest.self, from: data)
    }

    static func deleteShare(id: String, containerURL: URL? = defaultContainerURL()) {
        guard id.range(of: shareIDPattern, options: .regularExpression) != nil,
            let container = containerURL
        else { return }
        let dir = container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(id, isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
    }

    @discardableResult
    static func sweepExpiredShares(
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        containerURL: URL? = defaultContainerURL()
    ) -> Int {
        guard let container = containerURL else { return 0 }
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        guard let dirs = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil) else { return 0 }
        var removed = 0
        for dir in dirs {
            let manifestURL = dir.appendingPathComponent("manifest.json")
            guard let data = try? Data(contentsOf: manifestURL),
                let manifest = try? JSONDecoder().decode(StagedShareManifest.self, from: data)
            else {
                try? fm.removeItem(at: dir)
                removed += 1
                continue
            }
            if ShareTargetCore.isStagedShareExpired(createdAtMs: manifest.createdAtMs, nowMs: nowMs) {
                try? fm.removeItem(at: dir)
                removed += 1
            }
        }
        return removed
    }

    static func wipeAll(containerURL: URL? = defaultContainerURL()) {
        guard let container = containerURL else { return }
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        let targets = container.appendingPathComponent(targetsFileName)
        if fm.fileExists(atPath: inbox.path) { try? fm.removeItem(at: inbox) }
        if fm.fileExists(atPath: targets.path) { try? fm.removeItem(at: targets) }
    }
}
