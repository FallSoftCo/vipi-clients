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

    static func stagedDirectoryURL(id: String, containerURL: URL? = defaultContainerURL()) -> URL? {
        guard id.range(of: shareIDPattern, options: .regularExpression) != nil,
            let container = containerURL
        else { return nil }
        return container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(id, isDirectory: true)
    }

    static func stagedFileURL(
        shareID: String,
        relativePath: String,
        containerURL: URL? = defaultContainerURL()
    ) -> URL? {
        guard let shareDir = stagedDirectoryURL(id: shareID, containerURL: containerURL) else { return nil }
        let clean = relativePath.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty,
            !clean.contains("/"),
            !clean.contains("\\"),
            !clean.contains(".."),
            clean != "."
        else { return nil }
        let resolved = shareDir.appendingPathComponent(clean, isDirectory: false).standardizedFileURL
        let basePath = shareDir.standardizedFileURL.path + "/"
        guard resolved.path.hasPrefix(basePath) else { return nil }
        return resolved
    }

    static func exportTrustedTargets(
        _ targets: [ShareTargetEntry],
        isGuest: Bool,
        isSignedIn: Bool,
        containerURL: URL? = defaultContainerURL()
    ) throws {
        guard let container = containerURL else { return }
        let fm = FileManager.default
        if !fm.fileExists(atPath: container.path) {
            try fm.createDirectory(
                at: container,
                withIntermediateDirectories: true,
                attributes: [.posixPermissions: 0o700]
            )
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let snapshot = ShareTargetsSnapshot(
            isSignedIn: isSignedIn,
            isGuest: isGuest,
            updatedAtMs: nowMs,
            targets: targets
        )
        let data = try JSONEncoder().encode(snapshot)
        let temp = container.appendingPathComponent(".\(targetsFileName).\(UUID().uuidString.lowercased()).tmp")
        let dest = container.appendingPathComponent(targetsFileName)
        guard
            fm.createFile(
                atPath: temp.path,
                contents: nil,
                attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete]
            )
        else {
            throw CocoaError(.fileWriteUnknown)
        }
        do {
            try data.write(to: temp, options: [])
            if fm.fileExists(atPath: dest.path) {
                _ = try fm.replaceItemAt(dest, withItemAt: temp)
            } else {
                try fm.moveItem(at: temp, to: dest)
            }
            try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: dest.path)
        } catch {
            try? fm.removeItem(at: temp)
            throw error
        }
    }

    static func loadSnapshot(containerURL: URL? = defaultContainerURL()) -> ShareTargetsSnapshot? {
        guard let url = containerURL?.appendingPathComponent(targetsFileName),
            let data = try? Data(contentsOf: url)
        else { return nil }
        return try? JSONDecoder().decode(ShareTargetsSnapshot.self, from: data)
    }

    static func loadTrustedTargets(containerURL: URL? = defaultContainerURL()) -> [ShareTargetEntry] {
        loadSnapshot(containerURL: containerURL)?.targets ?? []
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
        guard let dir = stagedDirectoryURL(id: id, containerURL: containerURL) else { return nil }
        let manifestURL = dir.appendingPathComponent("manifest.json")
        guard let data = try? Data(contentsOf: manifestURL) else { return nil }
        return try? JSONDecoder().decode(StagedShareManifest.self, from: data)
    }

    static func deleteShare(id: String, containerURL: URL? = defaultContainerURL()) {
        guard let dir = stagedDirectoryURL(id: id, containerURL: containerURL) else { return }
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

/// Exports strictly trusted friends (never pending message requests or blocked peers) and active
/// Groups v2 (plus `"Me"` pinned first) to `group.co.fallsoft.vipi.share/share-targets.json`
/// and donates `INSendMessageIntent` Direct Share contacts.
@MainActor enum ShareRosterExporter {
    private struct SyncSignature: Equatable {
        let isSignedIn: Bool
        let isGuest: Bool
        let targets: [ShareTargetEntry]
    }

    private static var lastSignature: SyncSignature?

    static func resetSyncCache() {
        lastSignature = nil
    }

    nonisolated static func buildTrustedTargets(
        accountID: UUID?,
        threads: [ChatThread],
        contacts: [UUID: ChatProfile],
        importedPeers: [UUID: HistoryBackupPeer],
        acceptedPeers: Set<UUID>,
        pendingRequestPeers: Set<UUID>,
        blockedPeers: Set<UUID>,
        groups: [GroupSnapshot],
        isGuestAccount: Bool,
        meDisplayName: String = String(localized: "Me")
    ) -> [ShareTargetEntry] {
        var result: [ShareTargetEntry] = [
            ShareTargetEntry(id: "me", displayName: meDisplayName, handle: nil, isGroup: false, isMe: true)
        ]
        guard let accountID else { return result }

        var seenIDs: Set<String> = ["me"]
        let partitioned = MessageRequests.partitionThreads(
            threads,
            blockedPeers: blockedPeers,
            acceptedPeers: acceptedPeers,
            pendingRequestPeers: pendingRequestPeers
        )
        let recentAccepted = partitioned.accepted.sorted {
            ($0.latest?.createdAt ?? 0) > ($1.latest?.createdAt ?? 0)
        }
        for thread in recentAccepted {
            let peer = thread.peer
            guard peer != accountID,
                !blockedPeers.contains(peer),
                !pendingRequestPeers.contains(peer)
            else { continue }
            let id = peer.uuidString.lowercased()
            guard seenIDs.insert(id).inserted else { continue }
            let contact = contacts[peer]
            let displayName =
                contact?.display_name
                ?? importedPeers[peer]?.displayName
                ?? String(localized: "New conversation")
            result.append(
                ShareTargetEntry(
                    id: id,
                    displayName: displayName,
                    handle: contact?.username,
                    isGroup: false,
                    isMe: false
                )
            )
        }

        let remainingAcceptedContacts = contacts.values
            .filter { person in
                person.id != accountID
                    && acceptedPeers.contains(person.id)
                    && !blockedPeers.contains(person.id)
                    && !pendingRequestPeers.contains(person.id)
                    && !seenIDs.contains(person.id.uuidString.lowercased())
            }
            .sorted { $0.display_name.localizedStandardCompare($1.display_name) == .orderedAscending }
        for person in remainingAcceptedContacts {
            let id = person.id.uuidString.lowercased()
            guard seenIDs.insert(id).inserted else { continue }
            result.append(
                ShareTargetEntry(
                    id: id,
                    displayName: person.display_name,
                    handle: person.username,
                    isGroup: false,
                    isMe: false
                )
            )
        }

        if !isGuestAccount {
            let activeGroups =
                groups
                .filter { $0.role(for: accountID) != nil }
                .sorted { $0.title.localizedStandardCompare($1.title) == .orderedAscending }
            for group in activeGroups {
                let id = group.id.uuidString.lowercased()
                guard seenIDs.insert(id).inserted else { continue }
                let title = group.title.trimmingCharacters(in: .whitespacesAndNewlines)
                result.append(
                    ShareTargetEntry(
                        id: id,
                        displayName: title.isEmpty ? String(localized: "Group") : title,
                        handle: nil,
                        isGroup: true,
                        isMe: false
                    )
                )
            }
        }

        return result
    }

    static func syncFromSession(
        chat: ChatSession?,
        groups: GroupsSession?,
        isAuthenticated: Bool,
        isGuest: Bool,
        containerURL: URL? = ShareInboxStore.defaultContainerURL(),
        donate: Bool = true
    ) {
        let effectiveSignedIn = isAuthenticated || isGuest
        guard effectiveSignedIn else {
            lastSignature = nil
            ShareInboxStore.wipeAll(containerURL: containerURL)
            if donate { ShareDirectDonations.deleteAllDonations() }
            return
        }
        let effectiveGuest = isGuest || chat?.isGuestAccount == true
        let targets: [ShareTargetEntry]
        if let chat, !chat.closed {
            targets = buildTrustedTargets(
                accountID: chat.profile?.id,
                threads: chat.threads,
                contacts: chat.contacts,
                importedPeers: chat.importedPeers,
                acceptedPeers: chat.acceptedPeers,
                pendingRequestPeers: chat.pendingRequestPeers,
                blockedPeers: chat.blockedPeers,
                groups: groups?.groups ?? [],
                isGuestAccount: effectiveGuest
            )
        } else {
            targets = [
                ShareTargetEntry(
                    id: "me", displayName: String(localized: "Me"), handle: nil, isGroup: false, isMe: true)
            ]
        }
        let signature = SyncSignature(isSignedIn: effectiveSignedIn, isGuest: effectiveGuest, targets: targets)
        guard signature != lastSignature else { return }
        do {
            try ShareInboxStore.exportTrustedTargets(
                targets,
                isGuest: effectiveGuest,
                isSignedIn: effectiveSignedIn,
                containerURL: containerURL
            )
            lastSignature = signature
            if donate {
                if isAuthenticated {
                    ShareDirectDonations.donateTrustedTargets(targets)
                } else {
                    ShareDirectDonations.deleteAllDonations()
                }
            }
        } catch {
            // Keep prior signature unset so the next roster tick retries export cleanly.
            lastSignature = nil
        }
    }
}
