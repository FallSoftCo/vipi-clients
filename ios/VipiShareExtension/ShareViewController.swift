import Foundation
import Intents
import ObjectiveC
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import VipiCore

/// Ownership: Zero-vault-key Share Extension (`com.apple.share-services`).
/// Threading: Streams shared payloads strictly off `@MainActor` in 64 KiB chunks into
/// `group.co.fallsoft.vipi.share/inbox/<share-id>/` with pre-created `0o600` files so
/// 4K videos never blow Apple's ~120 MB extension Jetsam limit (`KB-IOS-I14.4`).
/// Security: Never holds Signal keys, `MessageVault`, or Keychain access groups.
@MainActor final class ShareViewController: UIViewController {
    private var hostingController: UIHostingController<ShareExtensionRootView>?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .clear
        let preselectedTargetID: String? = {
            guard let intent = extensionContext?.intent as? INSendMessageIntent else { return nil }
            let raw = intent.conversationIdentifier?.trimmingCharacters(in: .whitespacesAndNewlines)
            return (raw?.isEmpty == false) ? raw : nil
        }()
        let rootView = ShareExtensionRootView(
            preselectedTargetID: preselectedTargetID,
            itemsProvider: { [weak self] in
                guard let self else { return [] }
                return (self.extensionContext?.inputItems as? [NSExtensionItem]) ?? []
            },
            onCancel: { [weak self] in
                self?.extensionContext?.cancelRequest(
                    withError: NSError(domain: "co.fallsoft.vipi.share", code: NSUserCancelledError)
                )
            },
            onComplete: { [weak self] shareID, shouldOpenHost in
                guard let self else { return }
                guard shouldOpenHost,
                    let url = URL(string: "\(ShareTargetPolicy.shareURLScheme)://share/\(shareID)")
                else {
                    self.extensionContext?.completeRequest(returningItems: nil)
                    return
                }
                self.attemptOpenHostApp(url: url) { _ in
                    Task { @MainActor in
                        self.extensionContext?.completeRequest(returningItems: nil)
                    }
                }
            }
        )
        let host = UIHostingController(rootView: rootView)
        addChild(host)
        host.view.translatesAutoresizingMaskIntoConstraints = false
        host.view.backgroundColor = .clear
        view.addSubview(host.view)
        NSLayoutConstraint.activate([
            host.view.topAnchor.constraint(equalTo: view.topAnchor),
            host.view.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            host.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            host.view.trailingAnchor.constraint(equalTo: view.trailingAnchor)
        ])
        host.didMove(toParent: self)
        hostingController = host
    }

    private func attemptOpenHostApp(url: URL, completion: @escaping @Sendable (Bool) -> Void) {
        let selector = NSSelectorFromString("openURL:options:completionHandler:")
        var responder: UIResponder? = self
        while let current = responder {
            if current.responds(to: selector),
                let imp = class_getMethodImplementation(type(of: current), selector)
            {
                typealias OpenFunc =
                    @convention(c) (
                        AnyObject,
                        Selector,
                        NSURL,
                        NSDictionary,
                        @escaping @convention(block) (Bool) -> Void
                    ) -> Void
                let fn = unsafeBitCast(imp, to: OpenFunc.self)
                fn(current, selector, url as NSURL, [:]) { opened in
                    completion(opened)
                }
                return
            }
            responder = current.next
        }
        completion(false)
    }
}

private enum ShareExtensionStager {
    static let inboxDirName = "inbox"
    static let targetsFileName = "share-targets.json"

    static func containerURL() -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: ShareTargetPolicy.shareAppGroupID)
    }

    static func loadSnapshot() -> ShareTargetsSnapshot {
        guard let url = containerURL()?.appendingPathComponent(targetsFileName),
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

    static func sweepExpired(in container: URL, nowMs: Int64) {
        let fm = FileManager.default
        let inbox = container.appendingPathComponent(inboxDirName, isDirectory: true)
        guard let entries = try? fm.contentsOfDirectory(at: inbox, includingPropertiesForKeys: nil) else { return }
        for dir in entries {
            let manifestURL = dir.appendingPathComponent("manifest.json")
            guard let data = try? Data(contentsOf: manifestURL),
                let manifest = try? JSONDecoder().decode(StagedShareManifest.self, from: data)
            else {
                try? fm.removeItem(at: dir)
                continue
            }
            if ShareTargetCore.isStagedShareExpired(createdAtMs: manifest.createdAtMs, nowMs: nowMs) {
                try? fm.removeItem(at: dir)
            }
        }
    }

    static func copyFileChunked(from source: URL, to destination: URL, maxBytes: Int64) throws -> Int64 {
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
        defer {
            try? input.close()
            try? output.close()
        }
        var total: Int64 = 0
        while let chunk = try input.read(upToCount: ShareTargetPolicy.chunkBytes), !chunk.isEmpty {
            total += Int64(chunk.count)
            guard total <= maxBytes else {
                try? fm.removeItem(at: destination)
                throw CocoaError(.fileWriteOutOfSpace)
            }
            try output.write(contentsOf: chunk)
        }
        guard total > 0 else {
            try? fm.removeItem(at: destination)
            throw CocoaError(.fileReadCorruptFile)
        }
        try output.synchronize()
        return total
    }

    static func readHeaderBytes(from file: URL, maxBytes: Int = ShareTargetPolicy.maxMagicHeaderBytes) -> Data {
        guard let handle = try? FileHandle(forReadingFrom: file) else { return Data() }
        defer { try? handle.close() }
        return (try? handle.read(upToCount: maxBytes)) ?? Data()
    }

    static func persistManifest(_ manifest: StagedShareManifest, in shareDir: URL) throws {
        let data = try JSONEncoder().encode(manifest)
        let temp = shareDir.appendingPathComponent("manifest.json.tmp")
        let dest = shareDir.appendingPathComponent("manifest.json")
        let fm = FileManager.default
        guard fm.createFile(atPath: temp.path, contents: nil, attributes: [.posixPermissions: 0o600]) else {
            throw CocoaError(.fileWriteUnknown)
        }
        try data.write(to: temp, options: [])
        if fm.fileExists(atPath: dest.path) {
            _ = try fm.replaceItemAt(dest, withItemAt: temp)
        } else {
            try fm.moveItem(at: temp, to: dest)
        }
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

    static func loadFirstFileItem(
        provider: NSItemProvider,
        typeID: String,
        shareDir: URL,
        index: Int
    ) async -> StagedShareItem? {
        await withCheckedContinuation { continuation in
            provider.loadFileRepresentation(forTypeIdentifier: typeID) { tempURL, _ in
                guard let tempURL else {
                    continuation.resume(returning: nil)
                    return
                }
                let rawName = tempURL.lastPathComponent
                let sanitized = ShareTargetCore.sanitizeFilename(rawName)
                let relative = "item-\(index).bin"
                let destination = shareDir.appendingPathComponent(relative)
                guard
                    let size = try? copyFileChunked(
                        from: tempURL,
                        to: destination,
                        maxBytes: ShareTargetPolicy.maxFileBytes
                    )
                else {
                    continuation.resume(returning: nil)
                    return
                }
                let header = readHeaderBytes(from: destination)
                let declaredMime = UTType(typeID)?.preferredMIMEType
                let inspection = ShareTargetCore.inspectMagicBytes(
                    header: header,
                    declaredFilename: sanitized,
                    declaredMime: declaredMime
                )
                guard !inspection.rejected else {
                    try? FileManager.default.removeItem(at: destination)
                    continuation.resume(returning: nil)
                    return
                }
                let kind = payloadKind(filename: sanitized, mime: inspection.effectiveMime)
                let desc = ShareItemDescriptor(
                    kind: kind,
                    mimeType: inspection.effectiveMime,
                    filename: sanitized,
                    sizeBytes: size
                )
                continuation.resume(
                    returning: StagedShareItem(
                        relativePath: relative,
                        descriptor: desc,
                        spoofedExtension: inspection.spoofedExtension
                    )
                )
            }
        }
    }

    static func loadTextOrURL(provider: NSItemProvider) async -> StagedShareItem? {
        if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier) {
            let item = await withCheckedContinuation { (continuation: CheckedContinuation<URL?, Never>) in
                provider.loadItem(forTypeIdentifier: UTType.url.identifier, options: nil) { value, _ in
                    continuation.resume(returning: value as? URL)
                }
            }
            if let url = item {
                let raw = url.absoluteString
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
            let text = await withCheckedContinuation { (continuation: CheckedContinuation<String?, Never>) in
                provider.loadItem(forTypeIdentifier: UTType.plainText.identifier, options: nil) { value, _ in
                    continuation.resume(returning: value as? String)
                }
            }
            if let text, !text.isEmpty {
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
        }
        return nil
    }

    static func stage(
        items: [NSExtensionItem], preselectedTargetID: String? = nil
    ) async throws -> StagedShareManifest {
        guard let container = containerURL() else {
            throw CocoaError(.fileNoSuchFile)
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        sweepExpired(in: container, nowMs: nowMs)
        let shareID = UUID().uuidString.lowercased()
        let shareDir = container.appendingPathComponent(inboxDirName, isDirectory: true)
            .appendingPathComponent(shareID, isDirectory: true)
        try FileManager.default.createDirectory(
            at: shareDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )

        let allProviders = items.flatMap { $0.attachments ?? [] }
        let capped = Array(allProviders.prefix(ShareTargetPolicy.maxItems))
        let truncated = max(0, allProviders.count - capped.count)
        var staged: [StagedShareItem] = []

        for (index, provider) in capped.enumerated() {
            if let textItem = await loadTextOrURL(provider: provider) {
                staged.append(textItem)
                continue
            }
            guard let typeID = provider.registeredTypeIdentifiers.first else { continue }
            if let fileItem = await loadFirstFileItem(
                provider: provider,
                typeID: typeID,
                shareDir: shareDir,
                index: index
            ) {
                staged.append(fileItem)
            }
        }

        let manifest = StagedShareManifest(
            id: shareID,
            createdAtMs: nowMs,
            selectedTargetID: preselectedTargetID,
            items: staged,
            truncatedCount: truncated
        )
        try persistManifest(manifest, in: shareDir)
        return manifest
    }
}

private struct ShareExtensionRootView: View {
    let preselectedTargetID: String?
    let itemsProvider: @MainActor () -> [NSExtensionItem]
    let onCancel: @MainActor () -> Void
    let onComplete: @MainActor (String, Bool) -> Void

    @State private var snapshot = ShareExtensionStager.loadSnapshot()
    @State private var manifest: StagedShareManifest?
    @State private var failed = false
    @State private var queuedNotice = false
    @State private var etiquette: ShareEtiquetteMode = .sendNow

    private var resolvedPreselectedTargetID: String? {
        guard let raw = preselectedTargetID?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if raw.caseInsensitiveCompare("me") == .orderedSame { return "me" }
        return snapshot.targets.first(where: { $0.id.caseInsensitiveCompare(raw) == .orderedSame })?.id
    }

    private var routing: ShareRoutingResult {
        ShareTargetCore.routeShare(
            items: manifest?.items.map(\.descriptor) ?? [],
            isGuest: snapshot.isGuest,
            isSignedIn: snapshot.isSignedIn
        )
    }

    var body: some View {
        VStack {
            Spacer()
            VStack(alignment: .leading, spacing: 12) {
                headerRow
                contentSection
            }
            .padding(20)
            .background(Color(.systemBackground), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
        .task {
            let inputItems = itemsProvider()
            do {
                let staged = try await ShareExtensionStager.stage(
                    items: inputItems,
                    preselectedTargetID: resolvedPreselectedTargetID
                )
                manifest = staged
            } catch {
                failed = true
            }
        }
    }

    private var headerRow: some View {
        HStack {
            Text("Share to Vipi").font(.headline)
            Spacer()
            Button("Cancel", action: onCancel)
        }
    }

    @ViewBuilder private var contentSection: some View {
        if queuedNotice {
            Text("Queued — open Vipi to send encrypted")
                .font(.subheadline)
        } else if failed {
            Text("Couldn’t read the shared item. Try again.")
                .font(.subheadline)
        } else if manifest == nil {
            ProgressView("Preparing…")
        } else if routing.rejectedReason == "signed_out" {
            Text("Sign in to Vipi to share items.")
                .font(.subheadline)
        } else if routing.rejectedReason == "guest_media_not_allowed" {
            Text("Save your account to share files or media.")
                .font(.subheadline)
        } else if routing.rejectedReason == "file_too_large" {
            Text("Files must be 32 MB or smaller.")
                .font(.subheadline)
        } else if let current = manifest, !current.items.isEmpty {
            etiquettePicker
            targetButtons(for: current)
        } else {
            Text("This file type can’t be shared to Vipi.")
                .font(.subheadline)
        }
    }

    private var etiquettePicker: some View {
        Picker("Delivery", selection: $etiquette) {
            Text("Send now").tag(ShareEtiquetteMode.sendNow)
            Text("Quietly").tag(ShareEtiquetteMode.sendQuietly)
            Text("Next open").tag(ShareEtiquetteMode.nextOpenWindow)
        }
        .pickerStyle(.segmented)
    }

    private func targetButtons(for current: StagedShareManifest) -> some View {
        let me = ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true)
        let base = [me] + snapshot.targets.filter { !$0.isMe }
        let highlightedID = resolvedPreselectedTargetID
        let choices: [ShareTargetEntry]
        if let highlightedID, let idx = base.firstIndex(where: { $0.id == highlightedID }) {
            var reordered = base
            let selected = reordered.remove(at: idx)
            reordered.insert(selected, at: 0)
            choices = reordered
        } else {
            choices = base
        }
        return ScrollView {
            VStack(spacing: 8) {
                ForEach(choices) { target in
                    let isPreselected = target.id == highlightedID
                    Button {
                        dispatch(current, targetID: target.id)
                    } label: {
                        HStack {
                            Text(target.displayName)
                            if let handle = target.handle {
                                Text("@\(handle)")
                                    .font(.footnote)
                                    .opacity(0.8)
                            }
                            Spacer()
                            if isPreselected {
                                Image(systemName: "checkmark.circle.fill")
                                    .accessibilityLabel("Selected")
                            }
                        }
                        .padding(.vertical, 8)
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
        }
        .frame(maxHeight: 220)
    }

    private func dispatch(_ current: StagedShareManifest, targetID: String) {
        let updated = StagedShareManifest(
            id: current.id,
            createdAtMs: current.createdAtMs,
            selectedTargetID: targetID,
            etiquette: etiquette,
            destination: routing.primaryDestination,
            items: current.items,
            truncatedCount: current.truncatedCount
        )
        if let container = ShareExtensionStager.containerURL() {
            let shareDir = container.appendingPathComponent(ShareExtensionStager.inboxDirName, isDirectory: true)
                .appendingPathComponent(current.id, isDirectory: true)
            try? ShareExtensionStager.persistManifest(updated, in: shareDir)
        }
        queuedNotice = true
        onComplete(current.id, true)
    }
}
