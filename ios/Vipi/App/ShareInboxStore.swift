import Foundation
import VipiCore

/// Manages the dedicated zero-vault-key App Group (`group.co.fallsoft.vipi.share`) shared with
/// `VipiShareExtension` plus transient `Documents/Inbox/` cleanup for `CFBundleDocumentTypes`.
/// Stores ONLY sanitized `share-targets.json` and transient `inbox/<id>/` payloads — never
/// message history, Signal keys, or SQLite vault files.
enum ShareInboxStore {
    private static let inboxDirName = "inbox"
    private static let targetsFileName = "share-targets.json"
    private static let documentsInboxDirName = "Inbox"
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
                attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete]
            )
        }
        var mutableContainer = container
        var containerValues = URLResourceValues()
        containerValues.isExcludedFromBackup = true
        try? mutableContainer.setResourceValues(containerValues)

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
            try ShareExtensionStager.applyFileSecurity(dest, isDirectory: false)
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

    /// Loads strictly committed (`committed == true`), non-expired shares from `inbox/`.
    /// Uncommitted staging folders from cancelled or in-flight Share Extension sessions are ignored.
    static func loadPendingShares(
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        containerURL: URL? = defaultContainerURL()
    ) -> [StagedShareManifest] {
        guard let container = containerURL else { return [] }
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        guard let dirs = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil) else { return [] }
        var results: [StagedShareManifest] = []
        for dir in dirs {
            let manifestURL = dir.appendingPathComponent("manifest.json")
            guard let data = try? Data(contentsOf: manifestURL),
                let persisted = try? JSONDecoder().decode(PersistedStagedShareManifest.self, from: data),
                persisted.committed,
                !ShareTargetCore.isStagedShareExpired(createdAtMs: persisted.createdAtMs, nowMs: nowMs)
            else { continue }
            results.append(persisted.manifest)
        }
        return results.sorted { $0.createdAtMs < $1.createdAtMs }
    }

    /// Loads a single staged share by ID; returns `nil` when `requireCommitted` is `true` and the
    /// manifest has not been committed by a destination tap.
    static func loadShare(
        id: String,
        requireCommitted: Bool = true,
        containerURL: URL? = defaultContainerURL()
    ) -> StagedShareManifest? {
        guard let dir = stagedDirectoryURL(id: id, containerURL: containerURL) else { return nil }
        let manifestURL = dir.appendingPathComponent("manifest.json")
        guard let data = try? Data(contentsOf: manifestURL),
            let persisted = try? JSONDecoder().decode(PersistedStagedShareManifest.self, from: data)
        else { return nil }
        if requireCommitted && !persisted.committed {
            return nil
        }
        return persisted.manifest
    }

    static func deleteShare(id: String, containerURL: URL? = defaultContainerURL()) {
        guard let dir = stagedDirectoryURL(id: id, containerURL: containerURL) else { return }
        try? FileManager.default.removeItem(at: dir)
    }

    @discardableResult
    static func sweepExpiredShares(
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        uncommittedMaxAgeMs: Int64 = ShareExtensionStager.uncommittedOrphanMaxAgeMs,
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
                let persisted = try? JSONDecoder().decode(PersistedStagedShareManifest.self, from: data)
            else {
                try? fm.removeItem(at: dir)
                removed += 1
                continue
            }
            let expired = ShareTargetCore.isStagedShareExpired(createdAtMs: persisted.createdAtMs, nowMs: nowMs)
            let ageMs =
                nowMs >= persisted.createdAtMs
                ? (nowMs - persisted.createdAtMs)
                : (persisted.createdAtMs - nowMs)
            let orphanedUncommitted = !persisted.committed && ageMs >= uncommittedMaxAgeMs
            if expired || orphanedUncommitted {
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

    // MARK: - Documents/Inbox Cleanup ("Open in Vipi" CFBundleDocumentTypes)

    static func defaultDocumentsDirectory() -> URL? {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
    }

    static func isInsideDocumentsInbox(
        _ url: URL,
        documentsDirectory: URL? = defaultDocumentsDirectory()
    ) -> Bool {
        guard url.isFileURL else { return false }
        let resolved = url.resolvingSymlinksInPath().standardizedFileURL
        if let docs = documentsDirectory {
            let inboxPath =
                docs.appendingPathComponent(documentsInboxDirName, isDirectory: true)
                .resolvingSymlinksInPath().standardizedFileURL.path + "/"
            if resolved.path.hasPrefix(inboxPath) {
                return true
            }
        }
        let parent = resolved.deletingLastPathComponent()
        let grandParent = parent.deletingLastPathComponent()
        return parent.lastPathComponent == documentsInboxDirName && grandParent.lastPathComponent == "Documents"
    }

    @discardableResult
    static func sweepDocumentsInbox(documentsDirectory: URL? = defaultDocumentsDirectory()) -> Int {
        guard let docs = documentsDirectory else { return 0 }
        let fm = FileManager.default
        let inbox = docs.appendingPathComponent(documentsInboxDirName, isDirectory: true)
        guard fm.fileExists(atPath: inbox.path),
            let items = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil)
        else { return 0 }
        var removed = 0
        for item in items {
            if (try? fm.removeItem(at: item)) != nil {
                removed += 1
            }
        }
        try? fm.removeItem(at: inbox)
        return removed
    }
}

/// Exports strictly trusted friends (never pending message requests, blocked peers, or unreviewed
/// identity changes) and active Groups v2 (plus `"Me"` pinned first) to
/// `group.co.fallsoft.vipi.share/share-targets.json` and donates `INSendMessageIntent` contacts.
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
        changedIdentities: Set<UUID> = [],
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
                !pendingRequestPeers.contains(peer),
                !changedIdentities.contains(peer)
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
                    && !changedIdentities.contains(person.id)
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
                changedIdentities: chat.changedIdentities,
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
