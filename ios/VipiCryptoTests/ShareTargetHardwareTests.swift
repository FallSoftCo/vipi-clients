import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class ShareTargetHardwareTests: XCTestCase {
    func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    func stageManifest(
        in container: URL,
        manifest: StagedShareManifest,
        committed: Bool = true,
        files: [String: Data] = [:]
    ) throws -> URL {
        let fm = FileManager.default
        let shareDir = try XCTUnwrap(ShareInboxStore.stagedDirectoryURL(id: manifest.id, containerURL: container))
        try fm.createDirectory(
            at: shareDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700]
        )
        for (name, bytes) in files {
            let fileURL = shareDir.appendingPathComponent(name)
            XCTAssertTrue(fm.createFile(atPath: fileURL.path, contents: bytes, attributes: [.posixPermissions: 0o600]))
        }
        try ShareExtensionStager.persistManifest(manifest, committed: committed, in: shareDir)
        XCTAssertTrue(fm.fileExists(atPath: shareDir.appendingPathComponent("manifest.json").path))
        return shareDir
    }

    func writeJPEGWithExifGPS(to url: URL) throws {
        let pixels = Data(repeating: 140, count: 64 * 48 * 4)
        let provider = try XCTUnwrap(CGDataProvider(data: pixels as CFData))
        let image = try XCTUnwrap(
            CGImage(
                width: 64, height: 48, bitsPerComponent: 8, bitsPerPixel: 32,
                bytesPerRow: 64 * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
            )
        )
        let destination = try XCTUnwrap(
            CGImageDestinationCreateWithURL(url as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
        )
        let metadata: [CFString: Any] = [
            kCGImagePropertyGPSDictionary: [
                kCGImagePropertyGPSLatitude: 37.3349,
                kCGImagePropertyGPSLatitudeRef: "N",
                kCGImagePropertyGPSLongitude: 122.0090,
                kCGImagePropertyGPSLongitudeRef: "W"
            ] as [CFString: Any],
            kCGImagePropertyTIFFDictionary: [
                kCGImagePropertyTIFFMake: "Apple",
                kCGImagePropertyTIFFModel: "iPhone SE"
            ] as [CFString: Any]
        ]
        CGImageDestinationAddImage(destination, image, metadata as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        let verifySource = try XCTUnwrap(CGImageSourceCreateWithURL(url as CFURL, nil))
        let verifyProps = try XCTUnwrap(
            CGImageSourceCopyPropertiesAtIndex(verifySource, 0, nil) as? [CFString: Any]
        )
        XCTAssertNotNil(verifyProps[kCGImagePropertyGPSDictionary], "Test fixture must contain real GPS EXIF")
    }

    private func makeMinimalPNGData() throws -> Data {
        let pixels = Data(repeating: 200, count: 32 * 32 * 4)
        let provider = try XCTUnwrap(CGDataProvider(data: pixels as CFData))
        let image = try XCTUnwrap(
            CGImage(
                width: 32, height: 32, bitsPerComponent: 8, bitsPerPixel: 32,
                bytesPerRow: 32 * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
            )
        )
        let out = NSMutableData()
        let dest = try XCTUnwrap(CGImageDestinationCreateWithData(out, UTType.png.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, image, nil)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    // MARK: - 1. Real App Group ShareInboxStore Write / Read / 0o600 / Sweep / Wipe

    func testRealAppGroupInboxStoreWriteReadSweepWipeAndPermissions() throws {
        let appGroupURL = ShareInboxStore.defaultContainerURL()
        #if !targetEnvironment(simulator)
        XCTAssertNotNil(
            appGroupURL,
            "Physical iOS hardware must expose App Group container \(ShareTargetPolicy.shareAppGroupID)"
        )
        #endif
        let fallbackTemp = try makeTempDir("VipiShareGroupFallback")
        defer { try? FileManager.default.removeItem(at: fallbackTemp) }

        let container = appGroupURL ?? fallbackTemp
        let priorSnapshot = ShareInboxStore.loadSnapshot(containerURL: container)
        let freshID = UUID().uuidString.lowercased()
        let expiredID = UUID().uuidString.lowercased()
        defer {
            ShareInboxStore.deleteShare(id: freshID, containerURL: container)
            ShareInboxStore.deleteShare(id: expiredID, containerURL: container)
            if let priorSnapshot {
                try? ShareInboxStore.exportTrustedTargets(
                    priorSnapshot.targets,
                    isGuest: priorSnapshot.isGuest,
                    isSignedIn: priorSnapshot.isSignedIn,
                    containerURL: container
                )
            } else {
                ShareInboxStore.wipeAll(containerURL: container)
            }
        }

        let friendID = UUID().uuidString.lowercased()
        let exportedTargets = [
            ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true),
            ShareTargetEntry(id: friendID, displayName: "Alice", handle: "alice", isGroup: false, isMe: false)
        ]
        try ShareInboxStore.exportTrustedTargets(
            exportedTargets,
            isGuest: false,
            isSignedIn: true,
            containerURL: container
        )

        let targetsURL = container.appendingPathComponent("share-targets.json")
        let attrs = try FileManager.default.attributesOfItem(atPath: targetsURL.path)
        let perms = (attrs[.posixPermissions] as? NSNumber)?.intValue
        XCTAssertEqual(perms, 0o600, "share-targets.json must enforce 0o600 POSIX permissions")

        let loadedSnapshot = try XCTUnwrap(ShareInboxStore.loadSnapshot(containerURL: container))
        XCTAssertTrue(loadedSnapshot.isSignedIn)
        XCTAssertFalse(loadedSnapshot.isGuest)
        XCTAssertEqual(loadedSnapshot.targets, exportedTargets)
        XCTAssertEqual(ShareInboxStore.loadTrustedTargets(containerURL: container), exportedTargets)

        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let freshManifest = StagedShareManifest(
            id: freshID,
            createdAtMs: nowMs,
            selectedTargetID: friendID,
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .file, mimeType: "application/pdf", filename: "doc.pdf", sizeBytes: 8)
                )
            ]
        )
        let expiredManifest = StagedShareManifest(
            id: expiredID,
            createdAtMs: nowMs - ShareTargetPolicy.stagedShareTTLMillis - 60_000,
            selectedTargetID: nil,
            items: []
        )
        _ = try stageManifest(in: container, manifest: freshManifest, files: ["item-0.bin": Data("%PDF-1.7".utf8)])
        _ = try stageManifest(in: container, manifest: expiredManifest)

        XCTAssertEqual(ShareInboxStore.loadShare(id: freshID, containerURL: container)?.id, freshID)
        XCTAssertNotNil(
            ShareInboxStore.stagedFileURL(shareID: freshID, relativePath: "item-0.bin", containerURL: container))
        XCTAssertNil(
            ShareInboxStore.stagedFileURL(shareID: freshID, relativePath: "../evil.txt", containerURL: container))
        XCTAssertNil(
            ShareInboxStore.stagedFileURL(shareID: freshID, relativePath: "sub/item.bin", containerURL: container))

        let swept = ShareInboxStore.sweepExpiredShares(nowMs: nowMs, containerURL: container)
        XCTAssertGreaterThanOrEqual(swept, 1)
        XCTAssertNil(ShareInboxStore.loadShare(id: expiredID, containerURL: container))
        XCTAssertNotNil(ShareInboxStore.loadShare(id: freshID, containerURL: container))

        ShareInboxStore.deleteShare(id: freshID, containerURL: container)
        XCTAssertNil(ShareInboxStore.loadShare(id: freshID, containerURL: container))

        // Verify atomic wipeAll on isolated temp container without touching real user state outside defer
        let wipeContainer = try makeTempDir("VipiShareWipe")
        defer { try? FileManager.default.removeItem(at: wipeContainer) }
        try ShareInboxStore.exportTrustedTargets(
            exportedTargets, isGuest: false, isSignedIn: true, containerURL: wipeContainer)
        _ = try stageManifest(in: wipeContainer, manifest: freshManifest, files: ["item-0.bin": Data("%PDF-1.7".utf8)])
        ShareInboxStore.wipeAll(containerURL: wipeContainer)
        XCTAssertNil(ShareInboxStore.loadSnapshot(containerURL: wipeContainer))
        XCTAssertTrue(ShareInboxStore.loadPendingShares(containerURL: wipeContainer).isEmpty)
    }

    // MARK: - 2. Trusted Roster Exporter Filtering

    func testTrustedRosterExporterExcludesPendingAndBlockedAndPinsMeFirst() {
        let selfID = UUID()
        let trustedRecentID = UUID()
        let trustedOlderID = UUID()
        let acceptedContactOnlyID = UUID()
        let pendingPeerID = UUID()
        let blockedPeerID = UUID()
        let activeGroupID = UUID()
        let departedGroupID = UUID()

        let contacts: [UUID: ChatProfile] = [
            trustedRecentID: ChatProfile(id: trustedRecentID, username: "alice", display_name: "Alice"),
            trustedOlderID: ChatProfile(id: trustedOlderID, username: "bob", display_name: "Bob"),
            acceptedContactOnlyID: ChatProfile(id: acceptedContactOnlyID, username: "clara", display_name: "Clara"),
            pendingPeerID: ChatProfile(id: pendingPeerID, username: "stranger", display_name: "Stranger"),
            blockedPeerID: ChatProfile(id: blockedPeerID, username: "blocked", display_name: "Blocked")
        ]
        let threads: [ChatThread] = [
            ChatThread(
                peer: trustedOlderID,
                latest: ChatItem(
                    id: UUID(), peer: trustedOlderID, text: "older", createdAt: 1_000,
                    outgoing: true, state: "accepted", cursor: "1"),
                unread: 0
            ),
            ChatThread(
                peer: trustedRecentID,
                latest: ChatItem(
                    id: UUID(), peer: trustedRecentID, text: "newer", createdAt: 5_000,
                    outgoing: true, state: "accepted", cursor: "2"),
                unread: 0
            ),
            ChatThread(
                peer: pendingPeerID,
                latest: ChatItem(
                    id: UUID(), peer: pendingPeerID, text: "hi", createdAt: 9_000,
                    outgoing: false, state: "received", cursor: "3"),
                unread: 1
            ),
            ChatThread(
                peer: blockedPeerID,
                latest: ChatItem(
                    id: UUID(), peer: blockedPeerID, text: "spam", createdAt: 8_000,
                    outgoing: false, state: "received", cursor: "4"),
                unread: 1
            )
        ]

        let selfMember = GroupMember(
            user_id: selfID, display_name: "Me", username: "me", role: .member, joined_epoch: 1,
            device_id: nil, chat_features_version: nil)
        let otherMember = GroupMember(
            user_id: trustedRecentID, display_name: "Alice", username: "alice", role: .owner, joined_epoch: 1,
            device_id: nil, chat_features_version: nil)
        let activeGroup = GroupSnapshot(
            id: activeGroupID, title: "Study Club", epoch: 1, state: "active",
            members: [selfMember, otherMember], invitations: [], protocol_version: 2)
        let departedGroup = GroupSnapshot(
            id: departedGroupID, title: "Old Group", epoch: 2, state: "active",
            members: [otherMember], invitations: [], protocol_version: 2)

        let fullTargets = ShareRosterExporter.buildTrustedTargets(
            accountID: selfID,
            threads: threads,
            contacts: contacts,
            importedPeers: [:],
            acceptedPeers: [trustedRecentID, trustedOlderID, acceptedContactOnlyID],
            pendingRequestPeers: [pendingPeerID],
            blockedPeers: [blockedPeerID],
            groups: [activeGroup, departedGroup],
            isGuestAccount: false,
            meDisplayName: "Me"
        )

        XCTAssertEqual(fullTargets.first?.id, "me")
        XCTAssertEqual(fullTargets.first?.isMe, true)
        let ids = fullTargets.map(\.id)
        XCTAssertEqual(
            ids,
            [
                "me",
                trustedRecentID.uuidString.lowercased(),
                trustedOlderID.uuidString.lowercased(),
                acceptedContactOnlyID.uuidString.lowercased(),
                activeGroupID.uuidString.lowercased()
            ]
        )
        XCTAssertFalse(ids.contains(pendingPeerID.uuidString.lowercased()))
        XCTAssertFalse(ids.contains(blockedPeerID.uuidString.lowercased()))
        XCTAssertFalse(ids.contains(departedGroupID.uuidString.lowercased()))
        XCTAssertFalse(ids.contains(selfID.uuidString.lowercased()))

        let guestTargets = ShareRosterExporter.buildTrustedTargets(
            accountID: selfID,
            threads: threads,
            contacts: contacts,
            importedPeers: [:],
            acceptedPeers: [trustedRecentID],
            pendingRequestPeers: [pendingPeerID],
            blockedPeers: [blockedPeerID],
            groups: [activeGroup],
            isGuestAccount: true,
            meDisplayName: "Me"
        )
        XCTAssertEqual(guestTargets.first?.id, "me")
        XCTAssertFalse(guestTargets.contains(where: { $0.isGroup }))
    }

    // MARK: - 3. Real AttachmentRepository MediaKind.file + Real JPEG EXIF GPS Stripping

    func testAttachmentRepositoryGenericFileAndRealExifGpsStripping() async throws {
        let root = try makeTempDir("VipiShareAttach")
        defer { try? FileManager.default.removeItem(at: root) }
        let account = UUID()
        let repository = try AttachmentRepository(account: account, directory: root)

        // 3a. Real JPEG with GPS + TIFF camera metadata -> prepare(.photo) strips ALL GPS & TIFF metadata
        let gpsJPEG = root.appendingPathComponent("camera-gps.jpg")
        try writeJPEGWithExifGPS(to: gpsJPEG)
        let photoManifest = try await repository.prepare(source: gpsJPEG, kind: .photo)
        XCTAssertEqual(photoManifest.kind, .photo)
        let decryptedPhoto = root.appendingPathComponent("decrypted-stripped.jpg")
        _ = try await MediaCryptography.shared.open(
            source: repository.ciphertext(photoManifest.original),
            destination: decryptedPhoto,
            key: photoManifest.key,
            attachment: photoManifest.id,
            part: photoManifest.original
        )
        let strippedSource = try XCTUnwrap(CGImageSourceCreateWithURL(decryptedPhoto as CFURL, nil))
        let strippedProps = try XCTUnwrap(
            CGImageSourceCopyPropertiesAtIndex(strippedSource, 0, nil) as? [CFString: Any]
        )
        XCTAssertNil(strippedProps[kCGImagePropertyGPSDictionary], "Prepared photo MUST strip {GPS} dictionary")
        if let tiff = strippedProps[kCGImagePropertyTIFFDictionary] as? [CFString: Any] {
            XCTAssertNil(tiff[kCGImagePropertyTIFFMake], "Prepared photo MUST strip camera Make")
            XCTAssertNil(tiff[kCGImagePropertyTIFFModel], "Prepared photo MUST strip camera Model")
        }

        // 3b. Real PDF MediaKind.file staging + filename traversal sanitization + ciphertext roundtrip
        let pdfBytes = Data("%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".utf8)
        let pdfSource = root.appendingPathComponent("raw-input.bin")
        try pdfBytes.write(to: pdfSource)
        let fileManifest = try await repository.prepare(
            source: pdfSource,
            kind: .file,
            displayFilename: "../../Quarterly Report.pdf",
            declaredMime: "application/pdf"
        )
        XCTAssertEqual(fileManifest.kind, .file)
        XCTAssertEqual(fileManifest.filename, "Quarterly Report.pdf")
        XCTAssertEqual(fileManifest.contentType, "application/pdf")
        XCTAssertNil(fileManifest.thumbnail)
        let decryptedPDF = root.appendingPathComponent("decrypted.pdf")
        _ = try await MediaCryptography.shared.open(
            source: repository.ciphertext(fileManifest.original),
            destination: decryptedPDF,
            key: fileManifest.key,
            attachment: fileManifest.id,
            part: fileManifest.original
        )
        XCTAssertEqual(try Data(contentsOf: decryptedPDF), pdfBytes)

        // 3c. Executable magic bytes (PE/MZ) disguised as .pdf must be rejected
        let fakePDF = root.appendingPathComponent("malware.pdf")
        try Data([0x4D, 0x5A, 0x90, 0x00, 0x03, 0x00]).write(to: fakePDF)
        do {
            _ = try await repository.prepare(
                source: fakePDF,
                kind: .file,
                displayFilename: "invoice.pdf",
                declaredMime: "application/pdf"
            )
            XCTFail("Executable MZ header disguised as PDF must be rejected")
        } catch {
            XCTAssertEqual(error as? MediaCryptography.Failure, .invalidFile)
        }
    }

    // MARK: - 4. ShareHostCoordinator Live Routing Transitions & Atomic Cleanup

    func testShareHostCoordinatorRoutingAndAtomicCleanup() throws {
        let container = try makeTempDir("VipiShareCoord")
        defer { try? FileManager.default.removeItem(at: container) }
        let coordinator = ShareHostCoordinator(containerURLProvider: { container })
        let me = ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true)
        let peerUUID = UUID()
        let friend = ShareTargetEntry(
            id: peerUUID.uuidString.lowercased(), displayName: "Alice", handle: "alice", isGroup: false)
        let groupUUID = UUID()
        let group = ShareTargetEntry(
            id: groupUUID.uuidString.lowercased(), displayName: "Study Club", handle: nil, isGroup: true)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        // 4a. IMMERSION_BROWSER valid HTTPS -> activeBrowser -> cleaned up on dismiss
        let browserID = UUID().uuidString.lowercased()
        let browserManifest = StagedShareManifest(
            id: browserID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: nil,
                    descriptor: ShareItemDescriptor(
                        kind: .url, mimeType: "text/uri-list", filename: "link.url", sizeBytes: 40,
                        textOrURL: "https://en.wikipedia.org/wiki/Swift"))
            ]
        )
        let browserDir = try stageManifest(in: container, manifest: browserManifest)
        coordinator.execute(
            manifest: browserManifest, target: me, destination: .immersionBrowser, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.activeBrowser?.url.absoluteString, "https://en.wikipedia.org/wiki/Swift")
        XCTAssertTrue(FileManager.default.fileExists(atPath: browserDir.path))
        coordinator.dismissBrowser()
        XCTAssertNil(coordinator.activeBrowser)
        XCTAssertFalse(FileManager.default.fileExists(atPath: browserDir.path))

        // 4b. IMMERSION_BROWSER SSRF / localhost blocked & immediately cleaned up
        let ssrfID = UUID().uuidString.lowercased()
        let ssrfManifest = StagedShareManifest(
            id: ssrfID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: nil,
                    descriptor: ShareItemDescriptor(
                        kind: .url, mimeType: "text/uri-list", filename: "link.url", sizeBytes: 25,
                        textOrURL: "https://127.0.0.1/admin"))
            ]
        )
        let ssrfDir = try stageManifest(in: container, manifest: ssrfManifest)
        coordinator.execute(
            manifest: ssrfManifest, target: me, destination: .immersionBrowser, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertNil(coordinator.activeBrowser)
        XCTAssertNotNil(coordinator.activeNotice)
        XCTAssertFalse(FileManager.default.fileExists(atPath: ssrfDir.path))
        coordinator.activeNotice = nil

        // 4c. TRANSLATE_GRAMMAR -> activeTranslateGrammar -> cleaned up on dismiss
        let textID = UUID().uuidString.lowercased()
        let textManifest = StagedShareManifest(
            id: textID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: nil,
                    descriptor: ShareItemDescriptor(
                        kind: .text, mimeType: "text/plain", filename: "shared.txt", sizeBytes: 18,
                        textOrURL: "Buenos días, amigo"))
            ]
        )
        let textDir = try stageManifest(in: container, manifest: textManifest)
        coordinator.execute(
            manifest: textManifest, target: me, destination: .translateGrammar, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.activeTranslateGrammar?.text, "Buenos días, amigo")
        coordinator.dismissTranslateGrammar()
        XCTAssertNil(coordinator.activeTranslateGrammar)
        XCTAssertFalse(FileManager.default.fileExists(atPath: textDir.path))

        // 4d. OCR_PHOTO -> activeOcrPhoto pointing to real PNG -> cleaned up on dismiss
        let ocrID = UUID().uuidString.lowercased()
        let pngData = try makeMinimalPNGData()
        let ocrManifest = StagedShareManifest(
            id: ocrID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .image, mimeType: "image/png", filename: "sign.png", sizeBytes: Int64(pngData.count)))
            ]
        )
        let ocrDir = try stageManifest(in: container, manifest: ocrManifest, files: ["item-0.bin": pngData])
        coordinator.execute(
            manifest: ocrManifest, target: me, destination: .ocrPhoto, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.activeOcrPhoto?.filename, "sign.png")
        XCTAssertTrue(FileManager.default.fileExists(atPath: try XCTUnwrap(coordinator.activeOcrPhoto?.imageURL.path)))
        coordinator.dismissOcrPhoto()
        XCTAssertNil(coordinator.activeOcrPhoto)
        XCTAssertFalse(FileManager.default.fileExists(atPath: ocrDir.path))

        // 4e. IMPORT_HISTORY -> activeHistoryImport -> cleaned up on dismiss
        let histID = UUID().uuidString.lowercased()
        let histManifest = StagedShareManifest(
            id: histID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .historyBackup, mimeType: "application/x-vipi-history",
                        filename: "chat.vipihistory", sizeBytes: 16))
            ]
        )
        let histDir = try stageManifest(
            in: container, manifest: histManifest, files: ["item-0.bin": Data(repeating: 7, count: 16)])
        coordinator.execute(
            manifest: histManifest, target: me, destination: .importHistory, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.activeHistoryImport?.filename, "chat.vipihistory")
        let histPath = try XCTUnwrap(coordinator.activeHistoryImport?.fileURL.path)
        XCTAssertTrue(FileManager.default.fileExists(atPath: histPath))
        coordinator.dismissHistoryImport()
        XCTAssertNil(coordinator.activeHistoryImport)
        XCTAssertFalse(FileManager.default.fileExists(atPath: histDir.path))

        // 4f. ENCRYPTED_FILE to 1:1 friend with .sendQuietly + CHAT_MEDIA to group
        let fileID = UUID().uuidString.lowercased()
        let fileManifest = StagedShareManifest(
            id: fileID,
            createdAtMs: nowMs,
            selectedTargetID: friend.id,
            etiquette: .sendQuietly,
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .file, mimeType: "application/pdf", filename: "notes.pdf", sizeBytes: 10))
            ]
        )
        let fileDir = try stageManifest(
            in: container, manifest: fileManifest, files: ["item-0.bin": Data("%PDF-1.7\n".utf8)])
        coordinator.execute(
            manifest: fileManifest, target: friend, destination: .encryptedFile, etiquette: .sendQuietly,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.pendingConversationHandoff?.target, .friend(peerUUID))
        XCTAssertEqual(coordinator.pendingConversationHandoff?.etiquette, .sendQuietly)
        XCTAssertEqual(coordinator.pendingConversationHandoff?.destination, .encryptedFile)
        XCTAssertTrue(FileManager.default.fileExists(atPath: fileDir.path))
        coordinator.reset()
        XCTAssertNil(coordinator.pendingConversationHandoff)
        XCTAssertFalse(FileManager.default.fileExists(atPath: fileDir.path))

        let groupMediaID = UUID().uuidString.lowercased()
        let groupMediaManifest = StagedShareManifest(
            id: groupMediaID,
            createdAtMs: nowMs,
            selectedTargetID: group.id,
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .image, mimeType: "image/png", filename: "board.png", sizeBytes: Int64(pngData.count)))
            ]
        )
        let groupMediaDir = try stageManifest(
            in: container, manifest: groupMediaManifest, files: ["item-0.bin": pngData])
        coordinator.execute(
            manifest: groupMediaManifest, target: group, destination: .chatMedia, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        XCTAssertEqual(coordinator.pendingConversationHandoff?.target, .group(groupUUID))
        coordinator.reset()
        XCTAssertFalse(FileManager.default.fileExists(atPath: groupMediaDir.path))

        // 4g. "Me" Quick Capture -> promotes to OCR preserving staged file -> deletes on OCR dismiss
        let mePhotoID = UUID().uuidString.lowercased()
        let mePhotoManifest = StagedShareManifest(
            id: mePhotoID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .image, mimeType: "image/png", filename: "menu.png", sizeBytes: Int64(pngData.count)))
            ]
        )
        let mePhotoDir = try stageManifest(in: container, manifest: mePhotoManifest, files: ["item-0.bin": pngData])
        coordinator.execute(
            manifest: mePhotoManifest, target: me, destination: .chatMedia, etiquette: .sendNow,
            isSignedIn: true, isGuest: false)
        let meURL = try XCTUnwrap(coordinator.activeMeCapture?.resolvedFileURLs["item-0.bin"])
        coordinator.queueMePromotion(.ocr(shareID: mePhotoID, imageURL: meURL, filename: "menu.png"))
        coordinator.handleMeCaptureDismissed()
        XCTAssertNil(coordinator.activeMeCapture)
        XCTAssertEqual(coordinator.activeOcrPhoto?.shareID, mePhotoID)
        XCTAssertTrue(FileManager.default.fileExists(atPath: mePhotoDir.path))
        coordinator.dismissOcrPhoto()
        XCTAssertFalse(FileManager.default.fileExists(atPath: mePhotoDir.path))

        // 4h. WAYFIND + Guest media rejection
        let geoID = UUID().uuidString.lowercased()
        let geoManifest = StagedShareManifest(
            id: geoID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: nil,
                    descriptor: ShareItemDescriptor(
                        kind: .location, mimeType: "text/uri-list", filename: "link.url", sizeBytes: 20,
                        textOrURL: "geo:35.6762,139.6503"))
            ]
        )
        let geoDir = try stageManifest(in: container, manifest: geoManifest)
        coordinator.execute(
            manifest: geoManifest, target: me, destination: .wayfind, etiquette: .sendNow,
            isSignedIn: true, isGuest: true)
        if case .wayfind(let raw, let openableURL) = coordinator.activeSpecialTool?.kind {
            XCTAssertEqual(raw, "geo:35.6762,139.6503")
            XCTAssertEqual(openableURL?.absoluteString, "https://maps.apple.com/?ll=35.6762,139.6503")
        } else {
            XCTFail("Expected wayfind special tool route")
        }
        coordinator.dismissSpecialTool()
        XCTAssertFalse(FileManager.default.fileExists(atPath: geoDir.path))

        let guestFileID = UUID().uuidString.lowercased()
        let guestFileManifest = StagedShareManifest(
            id: guestFileID,
            createdAtMs: nowMs,
            selectedTargetID: "me",
            items: [
                StagedShareItem(
                    relativePath: "item-0.bin",
                    descriptor: ShareItemDescriptor(
                        kind: .file, mimeType: "application/pdf", filename: "secret.pdf", sizeBytes: 12))
            ]
        )
        let guestFileDir = try stageManifest(
            in: container, manifest: guestFileManifest, files: ["item-0.bin": Data("%PDF-1.7\n".utf8)])
        coordinator.execute(
            manifest: guestFileManifest, target: me, destination: .encryptedFile, etiquette: .sendNow,
            isSignedIn: true, isGuest: true)
        XCTAssertNil(coordinator.activeMeCapture)
        XCTAssertNotNil(coordinator.activeNotice)
        XCTAssertFalse(FileManager.default.fileExists(atPath: guestFileDir.path))
    }

    // MARK: - 5. Gate M6 400 KB PDF ShareHostCoordinator Preparation & Error Copy

    func testShareHostCoordinatorPrepares400KbPdfAndMapsAttachmentErrors() async throws {
        let container = try makeTempDir("VipiSharePdf400k")
        let repoDir = try makeTempDir("VipiSharePdfRepo")
        let account = UUID()
        defer {
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: repoDir)
            try? AttachmentRepository.eraseFiles(account: account)
        }
        let coordinator = ShareHostCoordinator(containerURLProvider: { container })
        let repository = try AttachmentRepository(account: account, directory: repoDir)

        var pdfBytes = Data("%PDF-1.7\n% Gate M6 real 400 KB PDF fixture\n".utf8)
        let targetBytes = 400 * 1024
        let trailer = Data("\n%%EOF\n".utf8)
        let paddingCount = targetBytes - pdfBytes.count - trailer.count
        pdfBytes.append(Data(repeating: 0x20, count: paddingCount))
        pdfBytes.append(trailer)
        XCTAssertEqual(pdfBytes.count, targetBytes)

        let shareID = UUID().uuidString.lowercased()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let item = StagedShareItem(
            relativePath: "item-0.bin",
            descriptor: ShareItemDescriptor(
                kind: .file,
                mimeType: "application/pdf",
                filename: "gate-m6-400kb.pdf",
                sizeBytes: Int64(pdfBytes.count)
            )
        )
        let manifest = StagedShareManifest(
            id: shareID,
            createdAtMs: nowMs,
            selectedTargetID: UUID().uuidString.lowercased(),
            etiquette: .sendNow,
            destination: .encryptedFile,
            items: [item]
        )
        _ = try stageManifest(in: container, manifest: manifest, files: ["item-0.bin": pdfBytes])

        let prepared = try await coordinator.prepareAttachments(
            items: [item],
            shareID: shareID,
            destination: .encryptedFile,
            repository: repository
        )
        XCTAssertEqual(prepared.count, 1)
        let attachment = try XCTUnwrap(prepared.first)
        try attachment.validate()
        XCTAssertEqual(attachment.kind, .file)
        XCTAssertEqual(attachment.filename, "gate-m6-400kb.pdf")
        XCTAssertEqual(attachment.contentType, "application/pdf")
        XCTAssertEqual(attachment.original.plaintextBytes, targetBytes)
        XCTAssertEqual(attachment.original.ciphertextBytes, targetBytes + 28)
        XCTAssertTrue(repository.hasLocalCiphertext(for: attachment))
        repository.discardPrepared(attachment)

        // Verify local attachment/media failures never surface the misleading offline copy.
        let offlineCopy = String(localized: "Can’t connect. Messages are saved here.")
        XCTAssertEqual(
            ShareHostCoordinator.attachmentFailureMessage(MediaCryptography.Failure.tooLarge),
            String(localized: "Files must be 32 MB or smaller.")
        )
        for localError: Error in [
            MediaCryptography.Failure.invalidFile,
            MediaCryptography.Failure.invalidManifest,
            MediaCryptography.Failure.authentication,
            CocoaError(.fileReadNoSuchFile)
        ] {
            let msg = ShareHostCoordinator.attachmentFailureMessage(localError)
            XCTAssertNotEqual(msg, offlineCopy)
            XCTAssertEqual(msg, String(localized: "Couldn’t prepare this attachment. Try again."))
        }
        let mediaNotEnabledMsg = ShareHostCoordinator.attachmentFailureMessage(
            ServiceFailure(status: 0, code: "media_not_enabled")
        )
        XCTAssertNotEqual(mediaNotEnabledMsg, offlineCopy)
        XCTAssertEqual(mediaNotEnabledMsg, String(localized: "Attachments aren’t available for this chat right now."))

        // Sanity-check Video Circle duration bounds & denied camera copy.
        XCTAssertFalse(WalkieVideoCircleRules.shouldCommit(durationSeconds: 0.0))
        XCTAssertFalse(WalkieVideoCircleRules.shouldCommit(durationSeconds: 0.4))
        XCTAssertFalse(WalkieVideoCircleRules.shouldCommit(durationSeconds: .nan))
        XCTAssertTrue(WalkieVideoCircleRules.shouldCommit(durationSeconds: 0.5))
        XCTAssertTrue(WalkieVideoCircleRules.shouldCommit(durationSeconds: 15.0))
        XCTAssertFalse(WalkieVideoCircleRules.cameraDeniedMessage().isEmpty)
    }
}
