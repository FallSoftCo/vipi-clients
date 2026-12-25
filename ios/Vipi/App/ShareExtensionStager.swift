import AVFoundation
import Foundation
import UniformTypeIdentifiers
import VipiCore

/// Codable persistence envelope for `group.co.fallsoft.vipi.share/inbox/<id>/manifest.json`.
/// Adds two-phase `committed` durability (`false` while staging inside `VipiShareExtension`,
/// flipped to `true` strictly when the user confirms a destination) without mutating
/// cross-platform `StagedShareManifest` in `VipiCore`.
struct PersistedStagedShareManifest: Codable, Equatable, Sendable, Identifiable {
    let id: String
    let createdAtMs: Int64
    let selectedTargetID: String?
    let etiquette: ShareEtiquetteMode
    let destination: ShareRouteDestination?
    let items: [StagedShareItem]
    let truncatedCount: Int
    let committed: Bool

    private enum CodingKeys: String, CodingKey {
        case id
        case createdAtMs
        case selectedTargetID
        case etiquette
        case destination
        case items
        case truncatedCount
        case committed
    }

    init(manifest: StagedShareManifest, committed: Bool) {
        self.id = manifest.id
        self.createdAtMs = manifest.createdAtMs
        self.selectedTargetID = manifest.selectedTargetID
        self.etiquette = manifest.etiquette
        self.destination = manifest.destination
        self.items = manifest.items
        self.truncatedCount = manifest.truncatedCount
        self.committed = committed
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        createdAtMs = try c.decode(Int64.self, forKey: .createdAtMs)
        selectedTargetID = try c.decodeIfPresent(String.self, forKey: .selectedTargetID)
        etiquette = try c.decodeIfPresent(ShareEtiquetteMode.self, forKey: .etiquette) ?? .sendNow
        destination = try c.decodeIfPresent(ShareRouteDestination.self, forKey: .destination)
        items = try c.decode([StagedShareItem].self, forKey: .items)
        truncatedCount = try c.decodeIfPresent(Int.self, forKey: .truncatedCount) ?? 0
        committed = try c.decodeIfPresent(Bool.self, forKey: .committed) ?? false
    }

    var manifest: StagedShareManifest {
        StagedShareManifest(
            id: id,
            createdAtMs: createdAtMs,
            selectedTargetID: selectedTargetID,
            etiquette: etiquette,
            destination: destination,
            items: items,
            truncatedCount: truncatedCount
        )
    }
}

enum ShareStagingOutcome: Equatable, Sendable {
    case staged(StagedShareManifest)
    case rejected(String)
}

/// Extension-safe chunked share stager shared between `VipiShareExtension` and `Vipi`.
/// Streams file payloads strictly off `@MainActor` in 64 KiB chunks (`<= 32 MiB`), enforces
/// `FileProtectionType.complete`, `0o600`/`0o700` POSIX modes, `isExcludedFromBackup = true`,
/// magic-byte inspection, signed-in/Guest pre-write gates, and bounded audio duration probing.
enum ShareExtensionStager {
    static let inboxDirName = "inbox"
    static let targetsFileName = "share-targets.json"
    static let maxInlineTextBytes = 64 * 1024
    static let uncommittedOrphanMaxAgeMs: Int64 = 60_000
    private static let audioDurationProbeTimeoutMs: UInt64 = 2_000

    private static let pureInlineTextTypeIDs: Set<String> = [
        UTType.plainText.identifier,
        UTType.utf8PlainText.identifier,
        UTType.utf16PlainText.identifier,
        UTType.utf16ExternalPlainText.identifier
    ]

    static func containerURL() -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: ShareTargetPolicy.shareAppGroupID)
    }

    static func loadSnapshot(containerURL: URL? = containerURL()) -> ShareTargetsSnapshot {
        guard let url = containerURL?.appendingPathComponent(targetsFileName),
            let data = try? Data(contentsOf: url),
            let snapshot = try? JSONDecoder().decode(ShareTargetsSnapshot.self, from: data)
        else {
            return ShareTargetsSnapshot(
                isSignedIn: false,
                isGuest: false,
                updatedAtMs: Int64(Date().timeIntervalSince1970 * 1000),
                targets: []
            )
        }
        return snapshot
    }

    static func applyFileSecurity(_ url: URL, isDirectory: Bool) throws {
        let perms = isDirectory ? 0o700 : 0o600
        try FileManager.default.setAttributes(
            [.posixPermissions: perms, .protectionKey: FileProtectionType.complete],
            ofItemAtPath: url.path
        )
        var mutable = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try mutable.setResourceValues(values)
    }

    static func sweepExpired(
        in container: URL,
        nowMs: Int64,
        uncommittedMaxAgeMs: Int64 = uncommittedOrphanMaxAgeMs
    ) {
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        guard let entries = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil) else { return }
        for dir in entries {
            let manifestURL = dir.appendingPathComponent("manifest.json")
            guard let data = try? Data(contentsOf: manifestURL),
                let persisted = try? JSONDecoder().decode(PersistedStagedShareManifest.self, from: data)
            else {
                try? fm.removeItem(at: dir)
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
            }
        }
    }

    static func deleteStagedShare(id: String, containerURL: URL? = containerURL()) {
        guard let container = containerURL,
            id.range(of: "^[a-f0-9-]{36}$", options: .regularExpression) != nil
        else { return }
        let shareDir = container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(id, isDirectory: true)
        if FileManager.default.fileExists(atPath: shareDir.path) {
            try? FileManager.default.removeItem(at: shareDir)
        }
    }

    static func copyFileChunked(
        from source: URL,
        to destination: URL,
        maxBytes: Int64,
        container: URL? = nil
    ) throws -> Int64 {
        guard source.isFileURL, !isProtectedInternalSandboxURL(source, container: container) else {
            throw CocoaError(.fileReadNoPermission)
        }
        let fm = FileManager.default
        guard
            fm.createFile(
                atPath: destination.path,
                contents: nil,
                attributes: [.posixPermissions: 0o600]
            )
        else {
            throw CocoaError(.fileWriteUnknown)
        }
        let input = try FileHandle(forReadingFrom: source)
        let output = try FileHandle(forWritingTo: destination)
        var copySucceeded = false
        defer {
            try? input.close()
            try? output.close()
            if copySucceeded {
                try? applyFileSecurity(destination, isDirectory: false)
            } else {
                try? fm.removeItem(at: destination)
            }
        }
        var total: Int64 = 0
        while let chunk = try input.read(upToCount: ShareTargetPolicy.chunkBytes), !chunk.isEmpty {
            total += Int64(chunk.count)
            guard total <= maxBytes else {
                throw CocoaError(.fileWriteOutOfSpace)
            }
            try output.write(contentsOf: chunk)
        }
        guard total > 0 else {
            throw CocoaError(.fileReadCorruptFile)
        }
        try output.synchronize()
        copySucceeded = true
        return total
    }

    static func readHeaderBytes(from file: URL, maxBytes: Int = ShareTargetPolicy.maxMagicHeaderBytes) -> Data {
        guard let handle = try? FileHandle(forReadingFrom: file) else { return Data() }
        defer { try? handle.close() }
        return (try? handle.read(upToCount: maxBytes)) ?? Data()
    }

    static func persistManifest(
        _ manifest: StagedShareManifest,
        committed: Bool,
        in shareDir: URL
    ) throws {
        let persisted = PersistedStagedShareManifest(manifest: manifest, committed: committed)
        let data = try JSONEncoder().encode(persisted)
        let temp = shareDir.appendingPathComponent("manifest.json.tmp")
        let dest = shareDir.appendingPathComponent("manifest.json")
        let fm = FileManager.default
        guard fm.createFile(atPath: temp.path, contents: nil, attributes: [.posixPermissions: 0o600]) else {
            throw CocoaError(.fileWriteUnknown)
        }
        do {
            try data.write(to: temp, options: [])
            if fm.fileExists(atPath: dest.path) {
                _ = try fm.replaceItemAt(dest, withItemAt: temp)
            } else {
                try fm.moveItem(at: temp, to: dest)
            }
            try applyFileSecurity(dest, isDirectory: false)
        } catch {
            try? fm.removeItem(at: temp)
            throw error
        }
    }

    static func commitShare(
        _ current: StagedShareManifest,
        targetID: String?,
        etiquette: ShareEtiquetteMode,
        destination: ShareRouteDestination?,
        containerURL: URL? = containerURL()
    ) throws -> StagedShareManifest {
        guard let container = containerURL else {
            throw CocoaError(.fileNoSuchFile)
        }
        let updated = StagedShareManifest(
            id: current.id,
            createdAtMs: current.createdAtMs,
            selectedTargetID: targetID,
            etiquette: etiquette,
            destination: destination,
            items: current.items,
            truncatedCount: current.truncatedCount
        )
        let shareDir = container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(current.id, isDirectory: true)
        try persistManifest(updated, committed: true, in: shareDir)
        try applyFileSecurity(shareDir, isDirectory: true)
        return updated
    }

    static func payloadKind(filename: String, mime: String) -> SharePayloadKind {
        let lower = filename.lowercased()
        if lower.hasSuffix(".vipihistory") { return .historyBackup }
        if lower.hasSuffix(".vipiavatarpack") { return .avatarPack }
        if mime.hasPrefix("image/") { return .image }
        if mime.hasPrefix("video/") { return .video }
        if mime.hasPrefix("audio/") { return .audio }
        return .file
    }

    /// Returns the preferred UTType identifier when `provider` represents a file rather than an
    /// inline text snippet or web `http/https` URL.
    static func preferredFileTypeIdentifier(for provider: NSItemProvider) -> String? {
        let registered = provider.registeredTypeIdentifiers
        if provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
            let specific = registered.first { id in
                id != UTType.fileURL.identifier && id != UTType.url.identifier
            }
            return specific ?? UTType.fileURL.identifier
        }
        if let openInPlace = provider.registeredTypeIdentifiers(fileOptions: .openInPlace).first {
            return openInPlace
        }
        for typeID in registered {
            if typeID == UTType.url.identifier { continue }
            if pureInlineTextTypeIDs.contains(typeID) { continue }
            if let ut = UTType(typeID), pureInlineTextTypeIDs.contains(ut.identifier) { continue }
            return typeID
        }
        if let suggested = provider.suggestedName?.trimmingCharacters(in: .whitespacesAndNewlines),
            !suggested.isEmpty,
            !provider.hasItemConformingToTypeIdentifier(UTType.url.identifier),
            let first = registered.first
        {
            return first
        }
        return nil
    }

    static func isFileBackedProvider(_ provider: NSItemProvider) -> Bool {
        preferredFileTypeIdentifier(for: provider) != nil
    }

    static func stage(
        items: [NSExtensionItem],
        snapshot: ShareTargetsSnapshot? = nil,
        preselectedTargetID: String? = nil,
        containerURL: URL? = containerURL()
    ) async throws -> ShareStagingOutcome {
        guard let container = containerURL else {
            throw CocoaError(.fileNoSuchFile)
        }
        let resolvedSnapshot = snapshot ?? loadSnapshot(containerURL: container)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        sweepExpired(in: container, nowMs: nowMs)

        guard resolvedSnapshot.isSignedIn else {
            return .rejected("signed_out")
        }
        let allProviders = items.flatMap { $0.attachments ?? [] }
        guard !allProviders.isEmpty else {
            return .rejected("empty")
        }
        let capped = Array(allProviders.prefix(ShareTargetPolicy.maxItems))
        let truncated = max(0, allProviders.count - capped.count)
        if resolvedSnapshot.isGuest && capped.contains(where: { isFileBackedProvider($0) }) {
            return .rejected("guest_media_not_allowed")
        }

        let inboxDir = container.appendingPathComponent(inboxDirName, isDirectory: true)
        try FileManager.default.createDirectory(
            at: inboxDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        try applyFileSecurity(inboxDir, isDirectory: true)

        let shareID = UUID().uuidString.lowercased()
        let shareDir = inboxDir.appendingPathComponent(shareID, isDirectory: true)
        try FileManager.default.createDirectory(
            at: shareDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        try applyFileSecurity(shareDir, isDirectory: true)

        var staged: [StagedShareItem] = []
        var sawOversize = false
        for (index, provider) in capped.enumerated() {
            let outcome = await stageProvider(
                provider: provider,
                index: index,
                shareDir: shareDir,
                container: container,
                isGuest: resolvedSnapshot.isGuest
            )
            switch outcome {
            case .item(let item):
                staged.append(item)
            case .rejected(let reason):
                try? FileManager.default.removeItem(at: shareDir)
                return .rejected(reason)
            case .oversize:
                sawOversize = true
            case .skipped:
                continue
            }
        }

        guard !staged.isEmpty else {
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected(sawOversize ? "file_too_large" : "unsupported")
        }
        let routing = ShareTargetCore.routeShare(
            items: staged.map(\.descriptor),
            isGuest: resolvedSnapshot.isGuest,
            isSignedIn: resolvedSnapshot.isSignedIn
        )
        if let reason = routing.rejectedReason {
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected(reason)
        }

        let manifest = StagedShareManifest(
            id: shareID,
            createdAtMs: nowMs,
            selectedTargetID: preselectedTargetID,
            items: staged,
            truncatedCount: truncated
        )
        try persistManifest(manifest, committed: false, in: shareDir)
        try applyFileSecurity(shareDir, isDirectory: true)
        return .staged(manifest)
    }

    /// Stages a local `file://` URL delivered to the host app via `CFBundleDocumentTypes`
    /// (`"Open in Vipi"`), persisting `committed: true` with `selectedTargetID: nil` so the host
    /// app presents `ShareDestinationSheet` once and cleans up rejected files immediately.
    static func stageLocalFileURL(
        _ fileURL: URL,
        snapshot: ShareTargetsSnapshot,
        containerURL: URL? = containerURL()
    ) async throws -> ShareStagingOutcome {
        guard let container = containerURL else {
            throw CocoaError(.fileNoSuchFile)
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        sweepExpired(in: container, nowMs: nowMs)
        guard snapshot.isSignedIn else { return .rejected("signed_out") }
        guard !snapshot.isGuest else { return .rejected("guest_media_not_allowed") }
        guard fileURL.isFileURL else { return .rejected("unsupported") }

        let scoped = fileURL.startAccessingSecurityScopedResource()
        defer { if scoped { fileURL.stopAccessingSecurityScopedResource() } }

        let inboxDir = container.appendingPathComponent(inboxDirName, isDirectory: true)
        try FileManager.default.createDirectory(
            at: inboxDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        try applyFileSecurity(inboxDir, isDirectory: true)

        let shareID = UUID().uuidString.lowercased()
        let shareDir = inboxDir.appendingPathComponent(shareID, isDirectory: true)
        try FileManager.default.createDirectory(
            at: shareDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        try applyFileSecurity(shareDir, isDirectory: true)

        let declaredMime = UTType(filenameExtension: fileURL.pathExtension)?.preferredMIMEType
        let copied = await Task.detached(priority: .userInitiated) {
            copyAndInspectFile(
                source: fileURL,
                preferredFilename: fileURL.lastPathComponent,
                declaredMime: declaredMime,
                shareDir: shareDir,
                index: 0,
                container: container
            )
        }.value
        let baseItem: StagedShareItem
        switch copied {
        case .item(let item):
            baseItem = item
        case .oversize:
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected("file_too_large")
        case .rejected(let reason):
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected(reason)
        case .skipped:
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected("unsupported")
        }

        let enriched = await enrichAudioDurationIfNeeded(item: baseItem, shareDir: shareDir)
        let routing = ShareTargetCore.routeShare(
            items: [enriched.descriptor],
            isGuest: snapshot.isGuest,
            isSignedIn: snapshot.isSignedIn
        )
        if let reason = routing.rejectedReason {
            try? FileManager.default.removeItem(at: shareDir)
            return .rejected(reason)
        }
        let manifest = StagedShareManifest(
            id: shareID,
            createdAtMs: nowMs,
            selectedTargetID: nil,
            destination: routing.primaryDestination,
            items: [enriched],
            truncatedCount: 0
        )
        try persistManifest(manifest, committed: true, in: shareDir)
        try applyFileSecurity(shareDir, isDirectory: true)
        return .staged(manifest)
    }

    // MARK: - Provider Loading & Audio Duration Probing

    private enum ProviderStageResult: Sendable {
        case item(StagedShareItem)
        case rejected(String)
        case oversize
        case skipped
    }

    private static func stageProvider(
        provider: NSItemProvider,
        index: Int,
        shareDir: URL,
        container: URL,
        isGuest: Bool
    ) async -> ProviderStageResult {
        if let fileTypeID = preferredFileTypeIdentifier(for: provider) {
            if isGuest { return .rejected("guest_media_not_allowed") }
            let loaded = await loadFileItem(
                provider: provider,
                typeID: fileTypeID,
                shareDir: shareDir,
                index: index,
                container: container
            )
            if case .item(let item) = loaded {
                return .item(await enrichAudioDurationIfNeeded(item: item, shareDir: shareDir))
            }
            return loaded
        }

        if let inlineItem = await loadTextOrURL(provider: provider) {
            return .item(inlineItem)
        }

        // Fallback: a file:// URL or oversized plain-text file registered under UTType.url / UTType.plainText.
        if isGuest { return .rejected("guest_media_not_allowed") }
        if let fallbackTypeID = provider.registeredTypeIdentifiers.first {
            let loaded = await loadFileItem(
                provider: provider,
                typeID: fallbackTypeID,
                shareDir: shareDir,
                index: index,
                container: container
            )
            if case .item(let item) = loaded {
                return .item(await enrichAudioDurationIfNeeded(item: item, shareDir: shareDir))
            }
            return loaded
        }
        return .skipped
    }

    static func loadTextOrURL(provider: NSItemProvider) async -> StagedShareItem? {
        if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier),
            !provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier)
        {
            let loadedURL = await loadURLItem(provider: provider, typeIdentifier: UTType.url.identifier)
            if let url = loadedURL {
                guard !url.isFileURL else { return nil }
                let raw = url.absoluteString
                guard raw.utf8.count <= maxInlineTextBytes else { return nil }
                let kind = ShareTargetCore.classifyTextOrURL(raw)
                return StagedShareItem(
                    relativePath: nil,
                    descriptor: ShareItemDescriptor(
                        kind: kind,
                        mimeType: "text/uri-list",
                        filename: "link.url",
                        sizeBytes: Int64(raw.utf8.count),
                        textOrURL: raw
                    )
                )
            }
        }
        if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
            guard let text = await loadBoundedPlainText(provider: provider), !text.isEmpty else {
                return nil
            }
            let header = Data(text.utf8.prefix(ShareTargetPolicy.maxMagicHeaderBytes))
            let inspection = ShareTargetCore.inspectMagicBytes(
                header: header,
                declaredFilename: "shared.txt",
                declaredMime: "text/plain"
            )
            guard !inspection.rejected else { return nil }
            let kind = ShareTargetCore.classifyTextOrURL(text)
            return StagedShareItem(
                relativePath: nil,
                descriptor: ShareItemDescriptor(
                    kind: kind,
                    mimeType: "text/plain",
                    filename: "shared.txt",
                    sizeBytes: Int64(text.utf8.count),
                    textOrURL: text
                )
            )
        }
        return nil
    }

    private static func loadURLItem(provider: NSItemProvider, typeIdentifier: String) async -> URL? {
        if provider.canLoadObject(ofClass: URL.self) {
            let loadedObjectURL = await withCheckedContinuation { (continuation: CheckedContinuation<URL?, Never>) in
                _ = provider.loadObject(ofClass: URL.self) { url, _ in
                    continuation.resume(returning: url)
                }
            }
            if let loadedObjectURL {
                return loadedObjectURL
            }
        }
        return await withCheckedContinuation { (continuation: CheckedContinuation<URL?, Never>) in
            provider.loadItem(forTypeIdentifier: typeIdentifier, options: nil) { value, _ in
                if let url = value as? URL {
                    continuation.resume(returning: url)
                } else if let data = value as? Data, data.count <= maxInlineTextBytes {
                    if let plist = try? PropertyListSerialization.propertyList(
                        from: data, options: [], format: nil
                    ) {
                        if let str = plist as? String, let url = URL(string: str) {
                            continuation.resume(returning: url)
                            return
                        }
                        if let arr = plist as? [Any],
                            let first = arr.first as? String,
                            let url = URL(string: first)
                        {
                            continuation.resume(returning: url)
                            return
                        }
                    }
                    if let str = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
                        let url = URL(string: str)
                    {
                        continuation.resume(returning: url)
                    } else {
                        continuation.resume(returning: nil)
                    }
                } else {
                    continuation.resume(returning: nil)
                }
            }
        }
    }

    /// Reads at most `maxInlineTextBytes + 1` bytes from disk when backed by a file representation
    /// so giant `.txt` providers never materialize multi-hundred-MB `String` buffers in extension RAM.
    private static func loadBoundedPlainText(provider: NSItemProvider) async -> String? {
        enum Probe: Sendable {
            case inline(String)
            case tooLargeOrFile
            case unavailable
        }
        let fileProbe = await withCheckedContinuation { (continuation: CheckedContinuation<Probe, Never>) in
            provider.loadFileRepresentation(forTypeIdentifier: UTType.plainText.identifier) { tempURL, _ in
                guard let tempURL else {
                    continuation.resume(returning: .unavailable)
                    return
                }
                guard let handle = try? FileHandle(forReadingFrom: tempURL) else {
                    continuation.resume(returning: .unavailable)
                    return
                }
                defer { try? handle.close() }
                let sample = (try? handle.read(upToCount: maxInlineTextBytes + 1)) ?? Data()
                if sample.count > maxInlineTextBytes {
                    continuation.resume(returning: .tooLargeOrFile)
                    return
                }
                if let text = String(data: sample, encoding: .utf8) {
                    continuation.resume(returning: .inline(text))
                } else {
                    continuation.resume(returning: .tooLargeOrFile)
                }
            }
        }
        switch fileProbe {
        case .inline(let text):
            return text
        case .tooLargeOrFile:
            return nil
        case .unavailable:
            return await withCheckedContinuation { (continuation: CheckedContinuation<String?, Never>) in
                provider.loadItem(forTypeIdentifier: UTType.plainText.identifier, options: nil) { value, _ in
                    if value is URL {
                        continuation.resume(returning: nil)
                        return
                    }
                    if let text = value as? String, text.utf8.count <= maxInlineTextBytes {
                        continuation.resume(returning: text)
                    } else if let data = value as? Data,
                        data.count <= maxInlineTextBytes,
                        let text = String(data: data, encoding: .utf8)
                    {
                        continuation.resume(returning: text)
                    } else {
                        continuation.resume(returning: nil)
                    }
                }
            }
        }
    }

    private static func loadFileItem(
        provider: NSItemProvider,
        typeID: String,
        shareDir: URL,
        index: Int,
        container: URL
    ) async -> ProviderStageResult {
        let suggestedName = provider.suggestedName
        // On iOS, `loadFileRepresentation(forTypeIdentifier: UTType.fileURL.identifier)` writes a
        // binary plist representing the URL itself rather than the target file's bytes. Always
        // resolve `public.file-url` / `public.url` via `loadItem` and stream from the target URL.
        if typeID != UTType.fileURL.identifier && typeID != UTType.url.identifier {
            let fileRepResult = await withCheckedContinuation {
                (continuation: CheckedContinuation<ProviderStageResult?, Never>) in
                provider.loadFileRepresentation(forTypeIdentifier: typeID) { tempURL, _ in
                    guard let tempURL else {
                        continuation.resume(returning: nil)
                        return
                    }
                    let preferredName = resolvePreferredFilename(
                        tempURL: tempURL,
                        suggestedName: suggestedName,
                        typeID: typeID
                    )
                    let declaredMime =
                        UTType(typeID)?.preferredMIMEType
                        ?? UTType(filenameExtension: tempURL.pathExtension)?.preferredMIMEType
                    let copied = copyAndInspectFile(
                        source: tempURL,
                        preferredFilename: preferredName,
                        declaredMime: declaredMime,
                        shareDir: shareDir,
                        index: index,
                        container: container
                    )
                    continuation.resume(returning: copied)
                }
            }
            if let fileRepResult {
                return fileRepResult
            }
        }

        // Resolve file:// URL directly via loadItem (e.g. UTType.fileURL / UTType.url).
        let urlCandidate = await loadURLItem(provider: provider, typeIdentifier: typeID)
        guard let fileURL = urlCandidate, fileURL.isFileURL else {
            return .skipped
        }
        let declaredMime = UTType(filenameExtension: fileURL.pathExtension)?.preferredMIMEType
        return await Task.detached(priority: .userInitiated) {
            let scoped = fileURL.startAccessingSecurityScopedResource()
            defer { if scoped { fileURL.stopAccessingSecurityScopedResource() } }
            return copyAndInspectFile(
                source: fileURL,
                preferredFilename: fileURL.lastPathComponent,
                declaredMime: declaredMime,
                shareDir: shareDir,
                index: index,
                container: container
            )
        }.value
    }

    private static func resolvePreferredFilename(
        tempURL: URL,
        suggestedName: String?,
        typeID: String
    ) -> String {
        let rawTemp = tempURL.lastPathComponent
        guard let suggested = suggestedName?.trimmingCharacters(in: .whitespacesAndNewlines),
            !suggested.isEmpty
        else {
            return rawTemp
        }
        if (suggested as NSString).pathExtension.isEmpty {
            let ext = tempURL.pathExtension
            if !ext.isEmpty {
                return "\(suggested).\(ext)"
            }
            if let utExt = UTType(typeID)?.preferredFilenameExtension, !utExt.isEmpty {
                return "\(suggested).\(utExt)"
            }
        }
        return suggested
    }

    private static func copyAndInspectFile(
        source: URL,
        preferredFilename: String,
        declaredMime: String?,
        shareDir: URL,
        index: Int,
        container: URL
    ) -> ProviderStageResult {
        let sanitized = ShareTargetCore.sanitizeFilename(preferredFilename)
        let relative = "item-\(index).bin"
        let destination = shareDir.appendingPathComponent(relative)
        let size: Int64
        do {
            size = try copyFileChunked(
                from: source,
                to: destination,
                maxBytes: ShareTargetPolicy.maxFileBytes,
                container: container
            )
        } catch let error as CocoaError where error.code == .fileWriteOutOfSpace {
            try? FileManager.default.removeItem(at: destination)
            return .oversize
        } catch {
            try? FileManager.default.removeItem(at: destination)
            return .skipped
        }
        let header = readHeaderBytes(from: destination)
        let inspection = ShareTargetCore.inspectMagicBytes(
            header: header,
            declaredFilename: sanitized,
            declaredMime: declaredMime
        )
        guard !inspection.rejected else {
            try? FileManager.default.removeItem(at: destination)
            return .skipped
        }
        let kind = payloadKind(filename: sanitized, mime: inspection.effectiveMime)
        let descriptor = ShareItemDescriptor(
            kind: kind,
            mimeType: inspection.effectiveMime,
            filename: sanitized,
            sizeBytes: size
        )
        return .item(
            StagedShareItem(
                relativePath: relative,
                descriptor: descriptor,
                spoofedExtension: inspection.spoofedExtension
            )
        )
    }

    private static func enrichAudioDurationIfNeeded(
        item: StagedShareItem,
        shareDir: URL
    ) async -> StagedShareItem {
        guard item.descriptor.kind == .audio,
            item.descriptor.durationMs == nil,
            let rel = item.relativePath
        else {
            return item
        }
        let fileURL = shareDir.appendingPathComponent(rel)
        guard let durationMs = await extractAudioDurationMs(url: fileURL, mimeType: item.descriptor.mimeType) else {
            return item
        }
        let updated = ShareItemDescriptor(
            kind: item.descriptor.kind,
            mimeType: item.descriptor.mimeType,
            filename: item.descriptor.filename,
            sizeBytes: item.descriptor.sizeBytes,
            durationMs: durationMs,
            textOrURL: item.descriptor.textOrURL
        )
        return StagedShareItem(
            relativePath: item.relativePath,
            descriptor: updated,
            spoofedExtension: item.spoofedExtension
        )
    }

    static func extractAudioDurationMs(url: URL, mimeType: String) async -> Int64? {
        if let probed = await probeAVAssetDurationMs(url: url, mimeType: mimeType) {
            return probed
        }
        if mimeType == "audio/wav" {
            return parseWavDurationMs(url: url)
        }
        if mimeType == "audio/ogg" {
            return parseOggOpusDurationMs(url: url)
        }
        return nil
    }

    private static func probeAVAssetDurationMs(url: URL, mimeType: String) async -> Int64? {
        let options: [String: Any] =
            mimeType.isEmpty ? [:] : [AVURLAssetOverrideMIMETypeKey: mimeType]
        let asset = AVURLAsset(url: url, options: options)
        let seconds: Double? = await withTaskGroup(of: Double?.self) { group in
            group.addTask {
                guard let cmDuration = try? await asset.load(.duration) else { return nil }
                let secs = CMTimeGetSeconds(cmDuration)
                return (secs.isFinite && secs > 0) ? secs : nil
            }
            group.addTask {
                try? await Task.sleep(for: .milliseconds(audioDurationProbeTimeoutMs))
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
        guard let seconds, seconds > 0 else { return nil }
        let ms = Int64((seconds * 1000.0).rounded())
        return ms >= 1 ? ms : nil
    }

    private static func parseWavDurationMs(url: URL) -> Int64? {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }
        guard let head = try? handle.read(upToCount: 4096), head.count >= 44 else { return nil }
        let bytes = Array(head)
        guard String(decoding: bytes[0..<4], as: UTF8.self) == "RIFF",
            String(decoding: bytes[8..<12], as: UTF8.self) == "WAVE"
        else { return nil }
        var offset = 12
        var byteRate: UInt32 = 0
        var dataSize: UInt32 = 0
        while offset + 8 <= bytes.count {
            let chunkID = String(decoding: bytes[offset..<(offset + 4)], as: UTF8.self)
            let chunkSize = readUInt32LE(bytes, offset + 4)
            let bodyStart = offset + 8
            if chunkID == "fmt ", bodyStart + 16 <= bytes.count {
                byteRate = readUInt32LE(bytes, bodyStart + 8)
            } else if chunkID == "data" {
                dataSize = chunkSize
                break
            }
            let padded = Int(chunkSize) + (Int(chunkSize) % 2)
            guard padded >= 0, bodyStart + padded > offset else { break }
            offset = bodyStart + padded
        }
        guard byteRate > 0, dataSize > 0 else { return nil }
        let ms = Int64((Double(dataSize) / Double(byteRate) * 1000.0).rounded())
        return ms >= 1 ? ms : nil
    }

    private static func parseOggOpusDurationMs(url: URL) -> Int64? {
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
            let fileSize = (attrs[.size] as? NSNumber)?.uint64Value,
            fileSize >= 27,
            let handle = try? FileHandle(forReadingFrom: url)
        else { return nil }
        defer { try? handle.close() }
        let tailWindow: UInt64 = min(fileSize, 16_384)
        try? handle.seek(toOffset: fileSize - tailWindow)
        guard let tailData = try? handle.readToEnd(), tailData.count >= 27 else { return nil }
        let bytes = Array(tailData)
        var idx = bytes.count - 27
        while idx >= 0 {
            if bytes[idx] == 0x4F,
                bytes[idx + 1] == 0x67,
                bytes[idx + 2] == 0x67,
                bytes[idx + 3] == 0x53,
                bytes[idx + 4] == 0x00
            {
                let granule = readInt64LE(bytes, idx + 6)
                if granule > 0 {
                    let ms = max(1, granule / 48)
                    return ms
                }
            }
            if idx == 0 { break }
            idx -= 1
        }
        return nil
    }

    private static func readUInt32LE(_ bytes: [UInt8], _ offset: Int) -> UInt32 {
        UInt32(bytes[offset])
            | (UInt32(bytes[offset + 1]) << 8)
            | (UInt32(bytes[offset + 2]) << 16)
            | (UInt32(bytes[offset + 3]) << 24)
    }

    private static func readInt64LE(_ bytes: [UInt8], _ offset: Int) -> Int64 {
        var raw: UInt64 = 0
        for shift in 0..<8 {
            raw |= UInt64(bytes[offset + shift]) << (UInt64(shift) * 8)
        }
        return Int64(bitPattern: raw)
    }

    private static func isProtectedInternalSandboxURL(_ url: URL, container: URL?) -> Bool {
        let resolved = url.resolvingSymlinksInPath().standardizedFileURL.path
        let appSupport = URL.applicationSupportDirectory.resolvingSymlinksInPath().standardizedFileURL.path
        let bundleRoot = Bundle.main.bundleURL.resolvingSymlinksInPath().standardizedFileURL.path
        if resolved == appSupport || resolved.hasPrefix(appSupport + "/") {
            return true
        }
        if resolved == bundleRoot || resolved.hasPrefix(bundleRoot + "/") {
            return true
        }
        if let container {
            let groupRoot = container.resolvingSymlinksInPath().standardizedFileURL.path
            if resolved == groupRoot || resolved.hasPrefix(groupRoot + "/") {
                return true
            }
        }
        if let notifGroup = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: "group.co.fallsoft.vipi.notification-access"
        ) {
            let notifRoot = notifGroup.resolvingSymlinksInPath().standardizedFileURL.path
            if resolved == notifRoot || resolved.hasPrefix(notifRoot + "/") {
                return true
            }
        }
        return false
    }
}
