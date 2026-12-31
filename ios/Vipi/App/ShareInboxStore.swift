import Foundation
import os
import VipiCore

/// Manages the dedicated zero-vault-key App Group (`group.co.fallsoft.vipi.share`) shared with
/// `VipiShareExtension` plus transient `Documents/Inbox/` cleanup for `CFBundleDocumentTypes`.
/// Stores ONLY sanitized `share-targets.json` and transient `inbox/<id>/` payloads — never
/// message history, Signal keys, or SQLite vault files.
enum ShareInboxStore {
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "ShareInboxStore")
    private static let inboxDirName = "inbox"
    private static let avatarsDirName = "avatars"
    private static let targetsFileName = "share-targets.json"
    private static let documentsInboxDirName = "Inbox"
    private static let shareIDPattern = "^[a-f0-9-]{36}$"
    private static let avatarFilePattern = "^(?:me|[a-f0-9-]{36})\\.jpg$"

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
        let realDir = shareDir.resolvingSymlinksInPath().standardizedFileURL
        let basePath = realDir.path.hasSuffix("/") ? realDir.path : realDir.path + "/"
        let candidate = realDir.appendingPathComponent(clean, isDirectory: false)
        var st = stat()
        if lstat(candidate.path, &st) == 0 {
            guard (st.st_mode & S_IFMT) != S_IFLNK else { return nil }
            let resolved = candidate.resolvingSymlinksInPath().standardizedFileURL
            guard resolved.path.hasPrefix(basePath) else { return nil }
            return resolved
        }
        guard candidate.path.hasPrefix(basePath) else { return nil }
        return candidate
    }

    static func avatarsDirectoryURL(containerURL: URL? = defaultContainerURL()) -> URL? {
        containerURL?.appendingPathComponent(avatarsDirName, isDirectory: true)
    }

    static func avatarFileName(for targetID: String) -> String? {
        let lower = targetID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if lower == "me" { return "me.jpg" }
        guard lower.range(of: shareIDPattern, options: .regularExpression) != nil else { return nil }
        return "\(lower).jpg"
    }

    static func avatarFileURL(fileName: String, containerURL: URL? = defaultContainerURL()) -> URL? {
        let clean = fileName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard clean.range(of: avatarFilePattern, options: .regularExpression) != nil,
            let dir = avatarsDirectoryURL(containerURL: containerURL)
        else { return nil }
        let realDir = dir.resolvingSymlinksInPath().standardizedFileURL
        let realBasePath = realDir.path.hasSuffix("/") ? realDir.path : realDir.path + "/"
        let candidate = realDir.appendingPathComponent(clean, isDirectory: false)
        var st = stat()
        if lstat(candidate.path, &st) == 0 {
            guard (st.st_mode & S_IFMT) != S_IFLNK else { return nil }
            let realResolved = candidate.resolvingSymlinksInPath().standardizedFileURL
            guard realResolved.path.hasPrefix(realBasePath) else { return nil }
            return realResolved
        }
        guard candidate.path.hasPrefix(realBasePath) else { return nil }
        return candidate
    }

    /// Downscales & writes tiny (`96×96`, `<= 12 KB`, backup-excluded, `0o600`, complete protection)
    /// avatar thumbnails into `group.co.fallsoft.vipi.share/avatars/<id>.jpg`.
    @discardableResult
    static func storeAvatarThumbnails(
        _ rawAvatarsByTargetID: [String: Data],
        pruneStale: Bool = true,
        containerURL: URL? = defaultContainerURL()
    ) -> [String: String] {
        guard let dir = avatarsDirectoryURL(containerURL: containerURL) else { return [:] }
        let fm = FileManager.default
        if rawAvatarsByTargetID.isEmpty {
            if pruneStale, fm.fileExists(atPath: dir.path) {
                try? fm.removeItem(at: dir)
            }
            return [:]
        }
        if !fm.fileExists(atPath: dir.path) {
            do {
                try fm.createDirectory(
                    at: dir,
                    withIntermediateDirectories: true,
                    attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete]
                )
            } catch {
                let err = String(describing: error)
                logger.error("create_avatars_dir_failed error=\(err, privacy: .public)")
                return [:]
            }
        }
        var mutableDir = dir
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        try? mutableDir.setResourceValues(dirValues)

        let realDir = dir.resolvingSymlinksInPath().standardizedFileURL
        var stored: [String: String] = [:]
        var keptFiles: Set<String> = []
        for (rawID, rawData) in rawAvatarsByTargetID {
            let lowerID = rawID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard let fileName = avatarFileName(for: lowerID),
                let dest = avatarFileURL(fileName: fileName, containerURL: containerURL),
                let thumb = NotificationCommunicationAvatar.downscaledThumbnailJPEG(from: rawData)
            else { continue }
            let temp = realDir.appendingPathComponent(".\(fileName).\(UUID().uuidString.lowercased()).tmp")
            guard
                fm.createFile(
                    atPath: temp.path,
                    contents: nil,
                    attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete]
                )
            else {
                logger.error("create_avatar_temp_failed id=\(lowerID, privacy: .private)")
                continue
            }
            do {
                try thumb.write(to: temp, options: [])
                if fm.fileExists(atPath: dest.path) {
                    _ = try fm.replaceItemAt(dest, withItemAt: temp)
                } else {
                    try fm.moveItem(at: temp, to: dest)
                }
                try ShareExtensionStager.applyFileSecurity(dest, isDirectory: false)
                var mutableDest = dest
                var fileValues = URLResourceValues()
                fileValues.isExcludedFromBackup = true
                try? mutableDest.setResourceValues(fileValues)
                stored[lowerID] = fileName
                keptFiles.insert(fileName)
            } catch {
                let err = String(describing: error)
                logger.error(
                    "store_avatar_thumbnail_failed id=\(lowerID, privacy: .private) error=\(err, privacy: .public)"
                )
                try? fm.removeItem(at: temp)
            }
        }
        if pruneStale, let items = try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) {
            for item in items where !keptFiles.contains(item.lastPathComponent.lowercased()) {
                try? fm.removeItem(at: item)
            }
        }
        return stored
    }

    static func loadAvatarData(for target: ShareTargetEntry, containerURL: URL? = defaultContainerURL()) -> Data? {
        guard let fileName = target.avatarFileName,
            let dir = avatarsDirectoryURL(containerURL: containerURL),
            let url = avatarFileURL(fileName: fileName, containerURL: containerURL)
        else { return nil }
        guard let values = try? url.resourceValues(forKeys: [.isSymbolicLinkKey, .isRegularFileKey, .fileSizeKey]),
            values.isSymbolicLink != true,
            values.isRegularFile == true,
            let fileSize = values.fileSize,
            fileSize > 0,
            fileSize <= NotificationCommunicationAvatar.maxThumbnailBytes
        else { return nil }
        let realResolved = url.resolvingSymlinksInPath().standardizedFileURL
        let realBasePath = dir.resolvingSymlinksInPath().standardizedFileURL.path + "/"
        guard realResolved.path.hasPrefix(realBasePath),
            let data = try? Data(contentsOf: realResolved),
            data.count <= NotificationCommunicationAvatar.maxThumbnailBytes,
            NotificationCommunicationAvatar.isValidThumbnailImage(data)
        else { return nil }
        return data
    }

    static func wipeAvatars(containerURL: URL? = defaultContainerURL()) {
        guard let dir = avatarsDirectoryURL(containerURL: containerURL) else { return }
        let fm = FileManager.default
        if fm.fileExists(atPath: dir.path) {
            try? fm.removeItem(at: dir)
        }
    }

    static func exportTrustedTargets(
        _ targets: [ShareTargetEntry],
        isGuest: Bool,
        isSignedIn: Bool,
        avatarThumbnails: [String: Data]? = nil,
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

        let effectiveTargets: [ShareTargetEntry]
        if let avatarThumbnails {
            let storedNames = storeAvatarThumbnails(avatarThumbnails, pruneStale: true, containerURL: container)
            effectiveTargets = targets.map { entry in
                let resolvedFile =
                    storedNames[entry.id.lowercased()]
                    ?? entry.avatarFileName.flatMap { name in
                        avatarFileURL(fileName: name, containerURL: container).flatMap {
                            fm.fileExists(atPath: $0.path) ? name : nil
                        }
                    }
                guard resolvedFile != entry.avatarFileName else { return entry }
                return ShareTargetEntry(
                    id: entry.id,
                    displayName: entry.displayName,
                    handle: entry.handle,
                    isGroup: entry.isGroup,
                    isMe: entry.isMe,
                    lastActivityMs: entry.lastActivityMs,
                    avatarFileName: resolvedFile
                )
            }
        } else {
            effectiveTargets = targets
        }

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let snapshot = ShareTargetsSnapshot(
            isSignedIn: isSignedIn,
            isGuest: isGuest,
            updatedAtMs: nowMs,
            targets: effectiveTargets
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
        let avatars = container.appendingPathComponent(avatarsDirName, isDirectory: true)
        if fm.fileExists(atPath: inbox.path) { try? fm.removeItem(at: inbox) }
        if fm.fileExists(atPath: avatars.path) { try? fm.removeItem(at: avatars) }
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
        let avatarDigest: UInt64
    }

    private static var lastSignature: SyncSignature?

    static func resetSyncCache() {
        lastSignature = nil
    }

    private static func computeAvatarDigest(_ avatars: [String: Data]) -> UInt64 {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for key in avatars.keys.sorted() {
            for byte in key.utf8 {
                hash ^= UInt64(byte)
                hash &*= 0x0000_0100_0000_01b3
            }
            if let data = avatars[key] {
                hash ^= UInt64(data.count)
                hash &*= 0x0000_0100_0000_01b3
                for byte in data.prefix(64) {
                    hash ^= UInt64(byte)
                    hash &*= 0x0000_0100_0000_01b3
                }
            }
        }
        return hash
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
        groupActivityMs: [UUID: Int64] = [:],
        avatarFileNames: [String: String] = [:],
        isGuestAccount: Bool,
        meDisplayName: String = PersonalFloorLabel.resolve(displayName: nil)
    ) -> [ShareTargetEntry] {
        let meEntry = ShareTargetEntry(
            id: "me",
            displayName: meDisplayName,
            handle: nil,
            isGroup: false,
            isMe: true,
            lastActivityMs: Int64.max,
            avatarFileName: avatarFileNames["me"]
        )
        guard let accountID else { return [meEntry] }

        var seenIDs: Set<String> = ["me"]
        var entries: [ShareTargetEntry] = []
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
            entries.append(
                ShareTargetEntry(
                    id: id,
                    displayName: displayName,
                    handle: contact?.username,
                    isGroup: false,
                    isMe: false,
                    lastActivityMs: max(0, thread.latest?.createdAt ?? 0),
                    avatarFileName: avatarFileNames[id]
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
        for person in remainingAcceptedContacts {
            let id = person.id.uuidString.lowercased()
            guard seenIDs.insert(id).inserted else { continue }
            entries.append(
                ShareTargetEntry(
                    id: id,
                    displayName: person.display_name,
                    handle: person.username,
                    isGroup: false,
                    isMe: false,
                    lastActivityMs: 0,
                    avatarFileName: avatarFileNames[id]
                )
            )
        }

        if !isGuestAccount {
            let activeGroups = groups.filter { $0.role(for: accountID) != nil }
            for group in activeGroups {
                let id = group.id.uuidString.lowercased()
                guard seenIDs.insert(id).inserted else { continue }
                let title = group.title.trimmingCharacters(in: .whitespacesAndNewlines)
                entries.append(
                    ShareTargetEntry(
                        id: id,
                        displayName: title.isEmpty ? String(localized: "Group") : title,
                        handle: nil,
                        isGroup: true,
                        isMe: false,
                        lastActivityMs: max(0, groupActivityMs[group.id] ?? 0),
                        avatarFileName: avatarFileNames[id]
                    )
                )
            }
        }

        let sortedEntries = entries.sorted { lhs, rhs in
            if lhs.lastActivityMs != rhs.lastActivityMs {
                return lhs.lastActivityMs > rhs.lastActivityMs
            }
            let cmp = lhs.displayName.localizedStandardCompare(rhs.displayName)
            if cmp != .orderedSame { return cmp == .orderedAscending }
            return lhs.id < rhs.id
        }
        return [meEntry] + sortedEntries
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
            if donate { ShareDirectDonations.deleteAllDonations(containerURL: containerURL) }
            return
        }
        let effectiveGuest = isGuest || chat?.isGuestAccount == true
        let groupActivityMs: [UUID: Int64] =
            groups?.inboxSummaries.reduce(into: [:]) { acc, pair in
                if let ts = pair.value.latest?.timestamp, ts > 0 {
                    acc[pair.key] = ts
                }
            } ?? [:]
        let targets: [ShareTargetEntry]
        var avatarThumbnails: [String: Data] = [:]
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
                groupActivityMs: groupActivityMs,
                isGuestAccount: effectiveGuest,
                meDisplayName: PersonalFloorLabel.resolve(displayName: chat.profile?.display_name)
            )
            // Cache-only avatar reads on @MainActor (zero sync DB stalls) for top donated targets.
            if isAuthenticated && !effectiveGuest {
                for target in targets.prefix(12) {
                    if target.isMe, let ownID = chat.profile?.id, let jpeg = chat.cachedAvatar(ownID) {
                        avatarThumbnails["me"] = jpeg
                    } else if !target.isGroup, let peerID = UUID(uuidString: target.id),
                        let jpeg = chat.cachedAvatar(peerID)
                    {
                        avatarThumbnails[target.id] = jpeg
                    }
                }
            }
        } else {
            targets = [
                ShareTargetEntry(
                    id: "me",
                    displayName: PersonalFloorLabel.resolve(displayName: nil),
                    handle: nil,
                    isGroup: false,
                    isMe: true,
                    lastActivityMs: Int64.max
                )
            ]
        }
        let avatarDigest = computeAvatarDigest(avatarThumbnails)
        let signature = SyncSignature(
            isSignedIn: effectiveSignedIn,
            isGuest: effectiveGuest,
            targets: targets,
            avatarDigest: avatarDigest
        )
        guard signature != lastSignature else { return }
        do {
            try ShareInboxStore.exportTrustedTargets(
                targets,
                isGuest: effectiveGuest,
                isSignedIn: effectiveSignedIn,
                avatarThumbnails: avatarThumbnails,
                containerURL: containerURL
            )
            lastSignature = signature
            if donate {
                if isAuthenticated && !effectiveGuest {
                    let persistedTargets = ShareInboxStore.loadTrustedTargets(containerURL: containerURL)
                    ShareDirectDonations.donateTrustedTargets(
                        persistedTargets.isEmpty ? targets : persistedTargets,
                        containerURL: containerURL
                    )
                } else {
                    ShareDirectDonations.deleteAllDonations(containerURL: containerURL)
                }
            }
        } catch {
            // Keep prior signature unset so the next roster tick retries export cleanly.
            lastSignature = nil
        }
    }
}
