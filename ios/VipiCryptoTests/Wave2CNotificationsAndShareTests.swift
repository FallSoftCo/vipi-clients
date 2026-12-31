import CoreGraphics
import Foundation
import ImageIO
import Intents
import os
import UniformTypeIdentifiers
import UserNotifications
import VipiCore
import XCTest

@testable import Vipi

final class Wave2CNotificationsAndShareTests: XCTestCase {
    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func makeSyntheticPhotoJPEG(size: Int = 256) throws -> Data {
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let ctx = try XCTUnwrap(
            CGContext(
                data: nil,
                width: size,
                height: size,
                bitsPerComponent: 8,
                bytesPerRow: size * 4,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        )
        ctx.setFillColor(red: 0.72, green: 0.31, blue: 0.22, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: size, height: size))
        let image = try XCTUnwrap(ctx.makeImage())
        let out = NSMutableData()
        let dest = try XCTUnwrap(
            CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil)
        )
        CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.92] as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    // MARK: - 1. Monogram PNG Generation & Bounded Downscaling

    func testMonogramAvatarPNGIsValidWarmAndBounded() throws {
        let peerA = UUID().uuidString.lowercased()
        let png = try XCTUnwrap(
            NotificationCommunicationAvatar.monogramAvatarPNG(seed: peerA, displayName: "Amina Okoro")
        )
        XCTAssertGreaterThan(png.count, 0)
        XCTAssertLessThan(png.count, NotificationCommunicationAvatar.maxMonogramBytes)
        XCTAssertTrue(NotificationCommunicationAvatar.isValidThumbnailImage(png, maxBytes: 16_384))

        // Deterministic palette and initials extraction
        XCTAssertEqual(
            NotificationCommunicationAvatar.paletteIndex(for: peerA),
            NotificationCommunicationAvatar.paletteIndex(for: peerA.uppercased())
        )
        XCTAssertEqual(NotificationCommunicationAvatar.initials(from: "Amina Okoro"), "AO")
        XCTAssertEqual(NotificationCommunicationAvatar.initials(from: "Sofia"), "S")
        XCTAssertEqual(NotificationCommunicationAvatar.initials(from: "\u{202E}  \u{202C}"), "V")

        // Real 256×256 JPEG downscales cleanly to <= 96px and <= 12 KB
        let bigJPEG = try makeSyntheticPhotoJPEG(size: 256)
        let thumb = try XCTUnwrap(NotificationCommunicationAvatar.downscaledThumbnailJPEG(from: bigJPEG))
        XCTAssertGreaterThan(thumb.count, 0)
        XCTAssertLessThanOrEqual(thumb.count, NotificationCommunicationAvatar.maxThumbnailBytes)
        let src = try XCTUnwrap(CGImageSourceCreateWithData(thumb as CFData, nil))
        let props = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any])
        XCTAssertLessThanOrEqual(props[kCGImagePropertyPixelWidth] as? Int ?? 999, 96)
        XCTAssertLessThanOrEqual(props[kCGImagePropertyPixelHeight] as? Int ?? 999, 96)
    }

    // MARK: - 2. Privacy Gating for Communication Notification Intents

    func testCommunicationIntentRespectsPrivacyGatesAndSetsAvatar() async throws {
        let peerID = UUID().uuidString.lowercased()
        let groupID = UUID().uuidString.lowercased()

        // Message request / unknown sender -> strictly nil
        XCTAssertNil(
            NotificationCommunicationAvatar.buildCommunicationIntent(
                conversationID: peerID,
                isGroup: false,
                threadTitle: "Stranger",
                senderID: peerID,
                senderName: "Stranger",
                senderPhotoData: nil,
                isKnownSender: false,
                allowPreview: true
            )
        )

        // Hidden preview -> strictly nil even for known sender
        XCTAssertNil(
            NotificationCommunicationAvatar.buildCommunicationIntent(
                conversationID: peerID,
                isGroup: false,
                threadTitle: "Alice",
                senderID: peerID,
                senderName: "Alice",
                senderPhotoData: nil,
                isKnownSender: true,
                allowPreview: false
            )
        )
        XCTAssertTrue(NotificationCommunicationAvatar.isHiddenPreview(userInfo: ["hide_preview": true]))
        XCTAssertTrue(NotificationCommunicationAvatar.isHiddenPreview(userInfo: ["notification_content": "hidden"]))
        XCTAssertFalse(NotificationCommunicationAvatar.isHiddenPreview(userInfo: ["kind": "inbox_changed"]))

        // Known DM sender -> circular monogram avatar fallback attached
        let dmIntent = try XCTUnwrap(
            NotificationCommunicationAvatar.buildCommunicationIntent(
                conversationID: peerID,
                isGroup: false,
                threadTitle: "Alice Rivera",
                senderID: peerID,
                senderName: "Alice Rivera",
                senderPhotoData: nil,
                isKnownSender: true,
                allowPreview: true
            )
        )
        XCTAssertEqual(dmIntent.conversationIdentifier, peerID)
        XCTAssertEqual(dmIntent.serviceName, "Vipi")
        XCTAssertEqual(dmIntent.sender?.displayName, "Alice Rivera")
        XCTAssertNotNil(dmIntent.sender?.image)
        XCTAssertEqual(dmIntent.recipients?.count, 1)
        XCTAssertTrue(dmIntent.recipients?.first?.isMe == true)

        // Known Group v2 sender -> speakableGroupName + group image attached
        let groupIntent = try XCTUnwrap(
            NotificationCommunicationAvatar.buildCommunicationIntent(
                conversationID: groupID,
                isGroup: true,
                threadTitle: "Kyoto Trip",
                senderID: peerID,
                senderName: "Alice Rivera",
                senderPhotoData: nil,
                isKnownSender: true,
                allowPreview: true
            )
        )
        XCTAssertEqual(groupIntent.conversationIdentifier, groupID)
        XCTAssertEqual(groupIntent.speakableGroupName?.spokenPhrase, "Kyoto Trip")
        XCTAssertGreaterThanOrEqual(groupIntent.recipients?.count ?? 0, 2)
        XCTAssertEqual(Set(groupIntent.recipients?.compactMap(\.contactIdentifier) ?? []).count, 2)
        XCTAssertTrue(groupIntent.recipients?.contains(where: { $0.isMe }) == true)
        XCTAssertNotNil(groupIntent.image(forParameterNamed: \.speakableGroupName))

        // applyCommunicationIntent donates an .incoming interaction (bounded/fail-open) and falls back safely
        let baseContent = UNMutableNotificationContent()
        baseContent.title = "Alice Rivera"
        baseContent.body = "See you at 6!"
        let sawIncoming = OSAllocatedUnfairLock(initialState: false)
        let applied = await NotificationCommunicationAvatar.applyCommunicationIntent(
            to: baseContent,
            intent: dmIntent,
            donationTimeoutMilliseconds: 500
        ) { interaction, completion in
            let isIncoming = interaction.direction == .incoming
            sawIncoming.withLock { $0 = isIncoming }
            completion(nil)
        }
        XCTAssertTrue(sawIncoming.withLock { $0 })
        XCTAssertEqual(applied.title, "Alice Rivera")
        XCTAssertEqual(applied.body, "See you at 6!")

        // Hanging daemon donation never stalls beyond the timeout bound.
        let started = Date()
        await NotificationCommunicationAvatar.donateIncomingInteraction(
            dmIntent,
            timeoutMilliseconds: 80
        ) { _, _ in
            // Intentionally never invoke completion handler.
        }
        XCTAssertLessThan(Date().timeIntervalSince(started), 1.0)
    }

    // MARK: - 3. Backward-Compatible ShareTargetEntry Codable

    func testShareTargetEntryBackwardCompatibleCodable() throws {
        let legacyJSON = """
            {"id":"me","displayName":"Me","handle":null,"isGroup":false,"isMe":true}
            """
        let decoded = try JSONDecoder().decode(ShareTargetEntry.self, from: Data(legacyJSON.utf8))
        XCTAssertEqual(decoded.id, "me")
        XCTAssertEqual(decoded.lastActivityMs, 0)
        XCTAssertNil(decoded.avatarFileName)
    }

    // MARK: - 4. Recency Sorting (Contacts + Groups + "Me"), Real Avatar Cache, and Atomic Wipe

    func testRecencySortedContactsAndGroupsWithRealAvatarCacheAndAtomicWipe() throws {
        let container = try makeTempDir("VipiWave2CShare")
        defer { try? FileManager.default.removeItem(at: container) }

        let selfID = UUID()
        let peerOlder = UUID()
        let peerRecent = UUID()
        let groupNewest = UUID()
        let groupOlder = UUID()

        let meMember = GroupMember(
            user_id: selfID, display_name: "Me", username: "me", role: .owner, joined_epoch: 1,
            device_id: nil, chat_features_version: nil)
        let friendMember = GroupMember(
            user_id: peerRecent, display_name: "Alice", username: "alice", role: .member, joined_epoch: 1,
            device_id: nil, chat_features_version: nil)
        let newestGroup = GroupSnapshot(
            id: groupNewest, title: "Travel", epoch: 1, state: "active",
            members: [meMember, friendMember], invitations: [], protocol_version: 2)
        let olderGroup = GroupSnapshot(
            id: groupOlder, title: "Books", epoch: 1, state: "active",
            members: [meMember], invitations: [], protocol_version: 2)

        let contacts: [UUID: ChatProfile] = [
            peerOlder: ChatProfile(id: peerOlder, username: "bob", display_name: "Bob"),
            peerRecent: ChatProfile(id: peerRecent, username: "alice", display_name: "Alice")
        ]
        let threads: [ChatThread] = [
            ChatThread(
                peer: peerOlder,
                latest: ChatItem(
                    id: UUID(), peer: peerOlder, text: "older", createdAt: 1_000,
                    outgoing: false, state: "received", cursor: "1"),
                unread: 0
            ),
            ChatThread(
                peer: peerRecent,
                latest: ChatItem(
                    id: UUID(), peer: peerRecent, text: "recent", createdAt: 3_000,
                    outgoing: false, state: "received", cursor: "2"),
                unread: 1
            )
        ]

        let targets = ShareRosterExporter.buildTrustedTargets(
            accountID: selfID,
            threads: threads,
            contacts: contacts,
            importedPeers: [:],
            acceptedPeers: [peerOlder, peerRecent],
            pendingRequestPeers: [],
            blockedPeers: [],
            groups: [newestGroup, olderGroup],
            groupActivityMs: [groupNewest: 5_000, groupOlder: 2_000],
            isGuestAccount: false,
            meDisplayName: "Me"
        )

        XCTAssertEqual(
            targets.map(\.id),
            [
                "me",
                groupNewest.uuidString.lowercased(),
                peerRecent.uuidString.lowercased(),
                groupOlder.uuidString.lowercased(),
                peerOlder.uuidString.lowercased()
            ]
        )

        // Export with real thumbnail JPEG and verify path-traversal guards + 0o600 + backup exclusion
        let photoJPEG = try makeSyntheticPhotoJPEG(size: 192)
        try ShareInboxStore.exportTrustedTargets(
            targets,
            isGuest: false,
            isSignedIn: true,
            avatarThumbnails: [peerRecent.uuidString.lowercased(): photoJPEG],
            containerURL: container
        )

        XCTAssertNil(ShareInboxStore.avatarFileURL(fileName: "../evil.jpg", containerURL: container))
        XCTAssertNil(ShareInboxStore.avatarFileURL(fileName: "sub/me.jpg", containerURL: container))

        let reloaded = ShareInboxStore.loadTrustedTargets(containerURL: container)
        let aliceTarget = try XCTUnwrap(reloaded.first { $0.id == peerRecent.uuidString.lowercased() })
        let aliceFile = try XCTUnwrap(aliceTarget.avatarFileName)
        let aliceURL = try XCTUnwrap(ShareInboxStore.avatarFileURL(fileName: aliceFile, containerURL: container))
        let attrs = try FileManager.default.attributesOfItem(atPath: aliceURL.path)
        XCTAssertEqual((attrs[.posixPermissions] as? NSNumber)?.intValue, 0o600)
        let resourceValues = try aliceURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(resourceValues.isExcludedFromBackup, true)

        let aliceData = try XCTUnwrap(ShareInboxStore.loadAvatarData(for: aliceTarget, containerURL: container))
        XCTAssertLessThanOrEqual(aliceData.count, NotificationCommunicationAvatar.maxThumbnailBytes)

        // Direct Share intent uses real photo for Alice & monogram PNG fallback for group
        let aliceIntent = ShareDirectDonations.buildIntent(for: aliceTarget, containerURL: container)
        XCTAssertNotNil(aliceIntent.recipients?.first?.image)
        let groupTarget = try XCTUnwrap(reloaded.first { $0.id == groupNewest.uuidString.lowercased() })
        let groupIntent = ShareDirectDonations.buildIntent(for: groupTarget, containerURL: container)
        XCTAssertEqual(groupIntent.speakableGroupName?.spokenPhrase, "Travel")
        XCTAssertNotNil(groupIntent.image(forParameterNamed: \.speakableGroupName))
        XCTAssertNotNil(groupIntent.recipients?.first?.image)

        // Priority cap strictly limits to 8 targets with "Me" pinned first
        let extra = (0..<12).map { idx in
            ShareTargetEntry(
                id: UUID().uuidString.lowercased(),
                displayName: "Peer \(idx)",
                handle: "peer\(idx)",
                isGroup: idx % 3 == 0,
                isMe: false,
                lastActivityMs: Int64(idx * 100)
            )
        }
        let donated = ShareDirectDonations.prioritizedTargets(extra + [reloaded[0]])
        XCTAssertEqual(donated.count, 8)
        XCTAssertTrue(donated[0].isMe)
        XCTAssertEqual(donated[1].lastActivityMs, 1_100)

        // Atomic erasure wipe removes avatars/, share-targets.json, and inbox/
        ShareDirectDonations.deleteAllDonations(containerURL: container)
        XCTAssertFalse(FileManager.default.fileExists(atPath: aliceURL.path))
        ShareInboxStore.wipeAll(containerURL: container)
        XCTAssertNil(ShareInboxStore.loadSnapshot(containerURL: container))
    }

    func testShareDirectDonationsStaleTargetIDs() {
        let stale = ShareDirectDonations.staleTargetIDs(
            previous: ["me", "peer-a", "peer-b", "group-1"],
            current: ["me", "peer-b", "group-2"]
        )
        XCTAssertEqual(stale, ["group-1", "peer-a"])
        XCTAssertEqual(
            ShareDirectDonations.staleTargetIDs(previous: ["me", "peer-a"], current: ["me", "peer-a", "peer-b"]),
            []
        )
    }

    func testAvatarDownscalerRejectsDisallowedFormatsAndOversizedDimensions() throws {
        // GIF is not in the {jpeg, png, heic, heif, webp} allowlist.
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let ctx = try XCTUnwrap(
            CGContext(
                data: nil, width: 64, height: 64, bitsPerComponent: 8, bytesPerRow: 64 * 4,
                space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        )
        ctx.setFillColor(red: 0.2, green: 0.4, blue: 0.6, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: 64, height: 64))
        let img = try XCTUnwrap(ctx.makeImage())
        let gifOut = NSMutableData()
        let gifDest = try XCTUnwrap(CGImageDestinationCreateWithData(gifOut, UTType.gif.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(gifDest, img, nil)
        XCTAssertTrue(CGImageDestinationFinalize(gifDest))
        XCTAssertNil(NotificationCommunicationAvatar.downscaledThumbnailJPEG(from: gifOut as Data))

        // Oversized 4097x1 PNG exceeds maxInputDimension (4096).
        let tallCtx = try XCTUnwrap(
            CGContext(
                data: nil, width: 4_097, height: 1, bitsPerComponent: 8, bytesPerRow: 4_097 * 4,
                space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        )
        let tallImg = try XCTUnwrap(tallCtx.makeImage())
        let pngOut = NSMutableData()
        let pngDest = try XCTUnwrap(CGImageDestinationCreateWithData(pngOut, UTType.png.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(pngDest, tallImg, nil)
        XCTAssertTrue(CGImageDestinationFinalize(pngDest))
        XCTAssertNil(NotificationCommunicationAvatar.downscaledThumbnailJPEG(from: pngOut as Data))
    }

    func testShareAvatarSymlinkRejectionAndDonationRecencyOrdering() throws {
        let container = try makeTempDir("VipiSymlinkTest")
        let outside = try makeTempDir("VipiSymlinkOutside")
        defer {
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: outside)
        }
        let secretFile = outside.appendingPathComponent("secret.jpg")
        let validJPEG = try makeSyntheticPhotoJPEG(size: 64)
        try validJPEG.write(to: secretFile)

        let avatarsDir = try XCTUnwrap(ShareInboxStore.avatarsDirectoryURL(containerURL: container))
        try FileManager.default.createDirectory(at: avatarsDir, withIntermediateDirectories: true)
        let peerID = UUID().uuidString.lowercased()
        let symlinkURL = avatarsDir.appendingPathComponent("\(peerID).jpg")
        try FileManager.default.createSymbolicLink(at: symlinkURL, withDestinationURL: secretFile)

        XCTAssertNil(ShareInboxStore.avatarFileURL(fileName: "\(peerID).jpg", containerURL: container))
        let entry = ShareTargetEntry(
            id: peerID, displayName: "Eve", handle: "eve", isGroup: false, isMe: false,
            lastActivityMs: 1_000, avatarFileName: "\(peerID).jpg"
        )
        XCTAssertNil(ShareInboxStore.loadAvatarData(for: entry, containerURL: container))

        // Invalid non-image bytes placed directly in avatars/ must also be rejected.
        let badID = UUID().uuidString.lowercased()
        try Data("not-an-image".utf8).write(to: avatarsDir.appendingPathComponent("\(badID).jpg"))
        let badEntry = ShareTargetEntry(
            id: badID, displayName: "Bad", handle: "bad", isGroup: false, isMe: false,
            lastActivityMs: 1_000, avatarFileName: "\(badID).jpg"
        )
        XCTAssertNil(ShareInboxStore.loadAvatarData(for: badEntry, containerURL: container))

        // Verify rankedDateIntervals are strictly decreasing with "Me" pinned first.
        let now = Date(timeIntervalSince1970: 1_750_000_000)
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        let targets: [ShareTargetEntry] = [
            ShareTargetEntry(
                id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true, lastActivityMs: .max
            ),
            ShareTargetEntry(
                id: UUID().uuidString.lowercased(), displayName: "FutureSkew", handle: nil,
                isGroup: false, isMe: false, lastActivityMs: nowMs + 60_000
            ),
            ShareTargetEntry(
                id: UUID().uuidString.lowercased(), displayName: "Recent", handle: nil,
                isGroup: false, isMe: false, lastActivityMs: nowMs - 120_000
            ),
            ShareTargetEntry(
                id: UUID().uuidString.lowercased(), displayName: "ZeroA", handle: nil,
                isGroup: false, isMe: false, lastActivityMs: 0
            ),
            ShareTargetEntry(
                id: UUID().uuidString.lowercased(), displayName: "ZeroB", handle: nil,
                isGroup: false, isMe: false, lastActivityMs: 0
            )
        ]
        let intervals = ShareDirectDonations.rankedDateIntervals(for: targets, referenceNow: now)
        XCTAssertEqual(intervals.count, targets.count)
        XCTAssertEqual(intervals[0].start, now)
        for i in 1..<intervals.count {
            XCTAssertLessThan(intervals[i].start, intervals[i - 1].start, "Index \(i) must be strictly older")
        }
    }

    func testShareAvatarRejectsIntraDirectorySymlinkAndHandlesUncanonicalizedContainerURL() throws {
        // M-IOS-1: Intra-directory symlink (`peerID.jpg -> me.jpg`) stays inside `avatars/` even
        // after `resolvingSymlinksInPath()`, so ONLY `lstat` (`S_IFLNK`) / `isSymbolicLinkKey` kills it.
        let realContainer = try makeTempDir("VipiRealContainer")
        let linkParent = try makeTempDir("VipiLinkParent")
        defer {
            try? FileManager.default.removeItem(at: realContainer)
            try? FileManager.default.removeItem(at: linkParent)
        }

        let avatarsDir = try XCTUnwrap(ShareInboxStore.avatarsDirectoryURL(containerURL: realContainer))
        try FileManager.default.createDirectory(at: avatarsDir, withIntermediateDirectories: true)
        let validJPEG = try makeSyntheticPhotoJPEG(size: 64)
        let meFile = avatarsDir.appendingPathComponent("me.jpg")
        try validJPEG.write(to: meFile)

        let peerID = UUID().uuidString.lowercased()
        let intraLink = avatarsDir.appendingPathComponent("\(peerID).jpg")
        try FileManager.default.createSymbolicLink(at: intraLink, withDestinationURL: meFile)
        XCTAssertEqual(
            intraLink.resolvingSymlinksInPath().standardizedFileURL.deletingLastPathComponent().path,
            avatarsDir.resolvingSymlinksInPath().standardizedFileURL.path,
            "Test fixture must stay strictly inside avatars/ after symlink resolution"
        )
        XCTAssertNil(ShareInboxStore.avatarFileURL(fileName: "\(peerID).jpg", containerURL: realContainer))
        let symlinkEntry = ShareTargetEntry(
            id: peerID, displayName: "IntraLink", handle: "link", isGroup: false, isMe: false,
            lastActivityMs: 2_000, avatarFileName: "\(peerID).jpg"
        )
        XCTAssertNil(ShareInboxStore.loadAvatarData(for: symlinkEntry, containerURL: realContainer))

        // M-IOS-1b: Explicitly uncanonicalized symlinked container URL (simulating `/var/...` -> `/private/var/...`).
        let symlinkContainer = linkParent.appendingPathComponent("var-style-link", isDirectory: true)
        try FileManager.default.createSymbolicLink(at: symlinkContainer, withDestinationURL: realContainer)
        let aliceID = UUID().uuidString.lowercased()
        let stored = ShareInboxStore.storeAvatarThumbnails(
            [aliceID: validJPEG],
            pruneStale: false,
            containerURL: symlinkContainer
        )
        let storedFileName = try XCTUnwrap(stored[aliceID])
        let resolvedURL = try XCTUnwrap(
            ShareInboxStore.avatarFileURL(fileName: storedFileName, containerURL: symlinkContainer)
        )
        let canonicalRealDir = realContainer.resolvingSymlinksInPath().standardizedFileURL.path
        XCTAssertTrue(
            resolvedURL.path.hasPrefix(canonicalRealDir + "/"),
            "Resolved avatar URL must be canonicalized under the real container path"
        )
        let aliceEntry = ShareTargetEntry(
            id: aliceID, displayName: "Alice", handle: "alice", isGroup: false, isMe: false,
            lastActivityMs: 3_000, avatarFileName: storedFileName
        )
        XCTAssertNotNil(ShareInboxStore.loadAvatarData(for: aliceEntry, containerURL: symlinkContainer))
        // Intra-dir symlink must also remain rejected through the uncanonicalized symlinked container path.
        XCTAssertNil(ShareInboxStore.avatarFileURL(fileName: "\(peerID).jpg", containerURL: symlinkContainer))
        XCTAssertNil(ShareInboxStore.loadAvatarData(for: symlinkEntry, containerURL: symlinkContainer))
    }
}
