import CoreGraphics
import Foundation
import ImageIO
import Intents
import UIKit
import UniformTypeIdentifiers
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class Step9ShareExtensionCraftTests: XCTestCase {
    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString.lowercased())", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func makeSyntheticJPEG(size: Int = 256, r: CGFloat = 0.72, g: CGFloat = 0.31, b: CGFloat = 0.22) throws
        -> Data
    {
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
        ctx.setFillColor(red: r, green: g, blue: b, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: size, height: size))
        let image = try XCTUnwrap(ctx.makeImage())
        let out = NSMutableData()
        let dest = try XCTUnwrap(CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.90] as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    private func makeMinimalPNG(size: Int = 64) throws -> Data {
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
        ctx.setFillColor(red: 0.48, green: 0.19, blue: 0.31, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: size, height: size))
        let image = try XCTUnwrap(ctx.makeImage())
        let out = NSMutableData()
        let dest = try XCTUnwrap(CGImageDestinationCreateWithData(out, UTType.png.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, image, nil)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    private func decodeRGBA(_ data: Data) throws -> (width: Int, height: Int, pixels: [UInt8]) {
        let source = try XCTUnwrap(CGImageSourceCreateWithData(data as CFData, nil))
        let cgImage = try XCTUnwrap(CGImageSourceCreateImageAtIndex(source, 0, nil))
        let width = cgImage.width
        let height = cgImage.height
        var pixels = [UInt8](repeating: 0, count: width * height * 4)
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let ctx = try XCTUnwrap(
            pixels.withUnsafeMutableBytes { buf in
                CGContext(
                    data: buf.baseAddress,
                    width: width,
                    height: height,
                    bitsPerComponent: 8,
                    bytesPerRow: width * 4,
                    space: colorSpace,
                    bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
                )
            }
        )
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))
        return (width, height, pixels)
    }

    private func pixel(
        in bitmap: (width: Int, height: Int, pixels: [UInt8]),
        x: Int,
        y: Int
    ) -> (r: Int, g: Int, b: Int, a: Int) {
        let offset = (y * bitmap.width + x) * 4
        return (
            r: Int(bitmap.pixels[offset]),
            g: Int(bitmap.pixels[offset + 1]),
            b: Int(bitmap.pixels[offset + 2]),
            a: Int(bitmap.pixels[offset + 3])
        )
    }

    private func relativeLuminance(_ color: UIColor) -> Double {
        var r: CGFloat = 0
        var g: CGFloat = 0
        var b: CGFloat = 0
        var a: CGFloat = 0
        XCTAssertTrue(color.getRed(&r, green: &g, blue: &b, alpha: &a))
        func linearize(_ c: CGFloat) -> Double {
            let d = Double(c)
            return d <= 0.04045 ? d / 12.92 : pow((d + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    private func contrastRatio(_ first: UIColor, _ second: UIColor) -> Double {
        let l1 = relativeLuminance(first)
        let l2 = relativeLuminance(second)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private func traitCollection(dark: Bool, highContrast: Bool = false) -> UITraitCollection {
        UITraitCollection { traits in
            traits.userInterfaceStyle = dark ? .dark : .light
            traits.accessibilityContrast = highContrast ? .high : .normal
        }
    }

    // MARK: - 1. INImage Direct Share Intent Attachment (Real Photo, Monogram, Group, Me)

    func testDirectShareIntentAttachesValidINImageForDMGroupAndMe() throws {
        let container = try makeTempDir("Step9ShareINImage")
        defer { try? FileManager.default.removeItem(at: container) }

        let aliceID = UUID().uuidString.lowercased()
        let bobID = UUID().uuidString.lowercased()
        let groupID = UUID().uuidString.lowercased()
        let photoJPEG = try makeSyntheticJPEG(size: 256, r: 0.85, g: 0.42, b: 0.20)

        let rawTargets = [
            ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true),
            ShareTargetEntry(id: aliceID, displayName: "Alice Rivera", handle: "alice", isGroup: false),
            ShareTargetEntry(id: bobID, displayName: "Bob Chen", handle: "bob", isGroup: false),
            ShareTargetEntry(id: groupID, displayName: "Kyoto Trip", handle: nil, isGroup: true)
        ]
        try ShareInboxStore.exportTrustedTargets(
            rawTargets,
            isGuest: false,
            isSignedIn: true,
            avatarThumbnails: [aliceID: photoJPEG],
            containerURL: container
        )

        let loaded = ShareInboxStore.loadTrustedTargets(containerURL: container)
        let alice = try XCTUnwrap(loaded.first { $0.id == aliceID })
        let bob = try XCTUnwrap(loaded.first { $0.id == bobID })
        let group = try XCTUnwrap(loaded.first { $0.id == groupID })
        let me = try XCTUnwrap(loaded.first { $0.isMe })

        // DM with real cached photo -> INImage carries real downscaled JPEG thumbnail.
        let aliceIntent = ShareDirectDonations.buildIntent(for: alice, containerURL: container)
        let aliceImageData = try XCTUnwrap(aliceIntent.recipients?.first?.image?.value(forKey: "imageData") as? Data)
        XCTAssertLessThanOrEqual(aliceImageData.count, NotificationCommunicationAvatar.maxThumbnailBytes)
        let aliceSrc = try XCTUnwrap(CGImageSourceCreateWithData(aliceImageData as CFData, nil))
        XCTAssertEqual(CGImageSourceGetType(aliceSrc) as String?, UTType.jpeg.identifier)

        // DM without photo -> circular 128px warm monogram PNG with transparent corner and warm opaque interior.
        let bobIntent = ShareDirectDonations.buildIntent(for: bob, containerURL: container)
        let bobImageData = try XCTUnwrap(bobIntent.recipients?.first?.image?.value(forKey: "imageData") as? Data)
        XCTAssertLessThanOrEqual(bobImageData.count, NotificationCommunicationAvatar.maxMonogramBytes)
        let bobBitmap = try decodeRGBA(bobImageData)
        XCTAssertEqual(bobBitmap.width, ShareDirectDonations.defaultBadgeSizePx)
        XCTAssertEqual(bobBitmap.height, ShareDirectDonations.defaultBadgeSizePx)
        XCTAssertEqual(pixel(in: bobBitmap, x: 0, y: 0).a, 0, "Circular badge corner must stay transparent")
        let bobSample = pixel(in: bobBitmap, x: bobBitmap.width / 2, y: 18)
        XCTAssertEqual(bobSample.a, 255)
        XCTAssertFalse(
            bobSample.b > bobSample.r + 80 && bobSample.b > bobSample.g + 40,
            "Badge must not use generic Apple system blue"
        )

        // Group v2 -> attaches INImage on both recipient and speakableGroupName, visually distinct from DM badge.
        let groupIntent = ShareDirectDonations.buildIntent(for: group, containerURL: container)
        XCTAssertEqual(groupIntent.speakableGroupName?.spokenPhrase, "Kyoto Trip")
        let groupRecipientImage = try XCTUnwrap(groupIntent.recipients?.first?.image)
        let groupParamImage = try XCTUnwrap(groupIntent.image(forParameterNamed: \.speakableGroupName))
        let groupData = try XCTUnwrap(groupParamImage.value(forKey: "imageData") as? Data)
        XCTAssertEqual(groupData, groupRecipientImage.value(forKey: "imageData") as? Data)
        let groupAsDM = ShareTargetEntry(id: groupID, displayName: "Kyoto Trip", handle: nil, isGroup: false)
        let groupAsDMData = try XCTUnwrap(ShareDirectDonations.renderFallbackBadgePNG(for: groupAsDM))
        let groupBitmap = try decodeRGBA(groupData)
        let dmBitmap = try decodeRGBA(groupAsDMData)
        XCTAssertEqual(groupBitmap.pixels.count, dmBitmap.pixels.count)
        let differingBytes = zip(groupBitmap.pixels, dmBitmap.pixels).filter { $0 != $1 }.count
        XCTAssertGreaterThan(differingBytes, 200, "Group badge must render distinct group ring and people emblem")

        // "Me" target -> signature warm Vipi plum badge (#7B314E family).
        let meIntent = ShareDirectDonations.buildIntent(for: me, containerURL: container)
        XCTAssertEqual(meIntent.conversationIdentifier, "me")
        let meData = try XCTUnwrap(meIntent.recipients?.first?.image?.value(forKey: "imageData") as? Data)
        let meBitmap = try decodeRGBA(meData)
        let meBg = pixel(in: meBitmap, x: meBitmap.width / 2, y: 20)
        XCTAssertGreaterThan(meBg.r, meBg.g, "Me badge should carry warm Vipi plum hue")
        XCTAssertGreaterThan(meBg.r, meBg.b, "Me badge should carry warm plum rather than cool blue")
    }

    // MARK: - 2. Corrupt Thumbnail Fallback, Determinism & Byte Bounds

    func testFallbackBadgeHandlesCorruptAvatarsAndDiverseNamesSafely() throws {
        let container = try makeTempDir("Step9ShareCorrupt")
        defer { try? FileManager.default.removeItem(at: container) }

        let badID = UUID().uuidString.lowercased()
        let avatarsDir = try XCTUnwrap(ShareInboxStore.avatarsDirectoryURL(containerURL: container))
        try FileManager.default.createDirectory(at: avatarsDir, withIntermediateDirectories: true)
        try Data("not-a-valid-image".utf8).write(to: avatarsDir.appendingPathComponent("\(badID).jpg"))

        let target = ShareTargetEntry(
            id: badID,
            displayName: "Sora Tanaka",
            handle: "sora",
            isGroup: false,
            avatarFileName: "\(badID).jpg"
        )
        let first = try XCTUnwrap(ShareDirectDonations.avatarImageData(for: target, containerURL: container))
        let second = try XCTUnwrap(ShareDirectDonations.renderFallbackBadgePNG(for: target))
        XCTAssertEqual(first, second, "Corrupt avatar cache must deterministically fall back to monogram PNG")
        XCTAssertLessThanOrEqual(first.count, NotificationCommunicationAvatar.maxMonogramBytes)

        let samples: [ShareTargetEntry] = [
            ShareTargetEntry(id: "seed-1", displayName: "   ", handle: nil, isGroup: false),
            ShareTargetEntry(id: "seed-2", displayName: "\u{202E}   \u{202C}", handle: nil, isGroup: true),
            ShareTargetEntry(id: "seed-3", displayName: "田中 そら", handle: nil, isGroup: false),
            ShareTargetEntry(id: "seed-4", displayName: "أميرة نصر", handle: nil, isGroup: false),
            ShareTargetEntry(id: "seed-5", displayName: "Tea Club", handle: nil, isGroup: true),
            ShareTargetEntry(id: "me", displayName: "", handle: nil, isGroup: false, isMe: true)
        ]
        for sample in samples {
            XCTAssertFalse(ShareDirectDonations.sanitizedDisplayName(for: sample).isEmpty)
            for size in [64, 96, 128] {
                let png = try XCTUnwrap(ShareDirectDonations.renderFallbackBadgePNG(for: sample, size: size))
                XCTAssertLessThanOrEqual(png.count, NotificationCommunicationAvatar.maxMonogramBytes)
                let src = try XCTUnwrap(CGImageSourceCreateWithData(png as CFData, nil))
                let props = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any])
                XCTAssertEqual(props[kCGImagePropertyPixelWidth] as? Int, size)
                XCTAssertEqual(props[kCGImagePropertyPixelHeight] as? Int, size)
            }
        }
    }

    // MARK: - 3. Warm Vipi Palette Light & Dark Contrast (WCAG AA)

    func testWarmVipiPaletteContrastAcrossLightDarkAndHighContrast() {
        for dark in [false, true] {
            for high in [false, true] {
                let traits = traitCollection(dark: dark, highContrast: high)
                let canvas = VipiPalette.uiColor(.canvas).resolvedColor(with: traits)
                let surface = VipiPalette.uiColor(.surface).resolvedColor(with: traits)
                let ink = VipiPalette.uiColor(.ink).resolvedColor(with: traits)
                let secondary = VipiPalette.uiColor(.secondary).resolvedColor(with: traits)
                let action = VipiPalette.uiColor(.action).resolvedColor(with: traits)
                let onAction = VipiPalette.uiColor(.onAction).resolvedColor(with: traits)
                let failed = VipiPalette.uiColor(.failed).resolvedColor(with: traits)

                let ctx = "dark=\(dark) high=\(high)"
                XCTAssertGreaterThanOrEqual(contrastRatio(canvas, ink), 4.5, ctx)
                XCTAssertGreaterThanOrEqual(contrastRatio(canvas, secondary), 4.5, ctx)
                XCTAssertGreaterThanOrEqual(contrastRatio(surface, ink), 4.5, ctx)
                XCTAssertGreaterThanOrEqual(contrastRatio(action, onAction), 4.5, ctx)
                XCTAssertGreaterThanOrEqual(contrastRatio(surface, failed), 4.5, ctx)

                var r: CGFloat = 0
                var g: CGFloat = 0
                var b: CGFloat = 0
                var a: CGFloat = 0
                XCTAssertTrue(canvas.getRed(&r, green: &g, blue: &b, alpha: &a))
                if dark {
                    XCTAssertGreaterThan(r, g, "Dark canvas should remain warm plum, not neutral gray")
                } else {
                    XCTAssertGreaterThan(r, b, "Light canvas should remain warm cream, not cold blue-white")
                }
            }
        }
    }

    // MARK: - 4. Real ShareExtensionStager Round-Trip for Preview Content Types

    func testShareExtensionStagerRoundTripCommitsMetadataAndCleansUncommitted() async throws {
        let container = try makeTempDir("Step9ShareStage")
        let sourceDir = try makeTempDir("Step9ShareSources")
        defer {
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: sourceDir)
        }

        let aliceID = UUID().uuidString.lowercased()
        let snapshot = ShareTargetsSnapshot(
            isSignedIn: true,
            isGuest: false,
            updatedAtMs: Int64(Date().timeIntervalSince1970 * 1_000),
            targets: [
                ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true),
                ShareTargetEntry(id: aliceID, displayName: "Alice", handle: "alice", isGroup: false)
            ]
        )

        // Real PNG photo staged via ShareExtensionStager
        let photoURL = sourceDir.appendingPathComponent("sunset.png")
        try makeMinimalPNG(size: 48).write(to: photoURL)
        let photoOutcome = try await ShareExtensionStager.stageLocalFileURL(
            photoURL,
            snapshot: snapshot,
            containerURL: container
        )
        guard case .staged(let photoManifest) = photoOutcome else {
            return XCTFail("Expected PNG photo to stage cleanly")
        }
        XCTAssertEqual(photoManifest.items.first?.descriptor.kind, .image)
        let committed = try ShareExtensionStager.commitShare(
            photoManifest,
            targetID: aliceID,
            etiquette: .sendQuietly,
            destination: .chatMedia,
            containerURL: container
        )
        XCTAssertEqual(committed.selectedTargetID, aliceID)
        XCTAssertEqual(committed.etiquette, .sendQuietly)
        XCTAssertEqual(committed.destination, .chatMedia)
        XCTAssertNotNil(ShareInboxStore.loadShare(id: committed.id, containerURL: container))

        // Delete staged share removes directory completely.
        ShareExtensionStager.deleteStagedShare(id: committed.id, containerURL: container)
        XCTAssertNil(ShareInboxStore.loadShare(id: committed.id, requireCommitted: false, containerURL: container))

        // Real PDF staged cleanly with .encryptedFile destination.
        let pdfURL = sourceDir.appendingPathComponent("itinerary.pdf")
        try Data("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".utf8).write(to: pdfURL)
        let pdfOutcome = try await ShareExtensionStager.stageLocalFileURL(
            pdfURL,
            snapshot: snapshot,
            containerURL: container
        )
        guard case .staged(let pdfManifest) = pdfOutcome else {
            return XCTFail("Expected PDF file to stage cleanly")
        }
        XCTAssertEqual(pdfManifest.items.first?.descriptor.kind, .file)
        XCTAssertEqual(pdfManifest.items.first?.descriptor.mimeType, "application/pdf")
        XCTAssertEqual(pdfManifest.destination, .encryptedFile)

        // Real HTTPS URL classifies as .url and routes to Browser / Translate.
        let urlProvider = NSItemProvider(object: URL(string: "https://example.org/notes")! as NSURL)
        let urlItem = NSExtensionItem()
        urlItem.attachments = [urlProvider]
        let urlOutcome = try await ShareExtensionStager.stage(
            items: [urlItem],
            snapshot: snapshot,
            preselectedTargetID: aliceID,
            containerURL: container
        )
        guard case .staged(let urlManifest) = urlOutcome else {
            return XCTFail("Expected HTTPS URL to stage cleanly")
        }
        XCTAssertEqual(urlManifest.items.first?.descriptor.kind, .url)
        // Uncommitted share must stay hidden from loadPendingShares / requireCommitted: true.
        XCTAssertNil(ShareInboxStore.loadShare(id: urlManifest.id, requireCommitted: true, containerURL: container))
        ShareExtensionStager.deleteStagedShare(id: urlManifest.id, containerURL: container)
    }

    // MARK: - 5. Prioritization, Ranking & Erasure Hygiene

    func testDirectSharePrioritizationAndDonationErasure() throws {
        let container = try makeTempDir("Step9ShareErase")
        defer { try? FileManager.default.removeItem(at: container) }

        let now = Date(timeIntervalSince1970: 1_760_000_000)
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        let peerID = UUID().uuidString.lowercased()
        var targets: [ShareTargetEntry] = []
        for idx in 0..<10 {
            targets.append(
                ShareTargetEntry(
                    id: idx == 0 ? peerID : UUID().uuidString.lowercased(),
                    displayName: "Friend \(idx)",
                    handle: "f\(idx)",
                    isGroup: idx % 2 == 1,
                    isMe: false,
                    lastActivityMs: nowMs - Int64((idx + 1) * 60_000)
                )
            )
        }
        targets.append(ShareTargetEntry(id: "me", displayName: "Me", handle: nil, isGroup: false, isMe: true))

        let prioritized = ShareDirectDonations.prioritizedTargets(targets)
        XCTAssertEqual(prioritized.count, ShareDirectDonations.maxDonatedTargets)
        XCTAssertTrue(prioritized[0].isMe)

        let intervals = ShareDirectDonations.rankedDateIntervals(for: prioritized, referenceNow: now)
        for idx in 1..<intervals.count {
            XCTAssertLessThan(intervals[idx].start, intervals[idx - 1].start)
        }

        XCTAssertEqual(
            ShareDirectDonations.staleTargetIDs(previous: ["me", "a", "b"], current: ["me", "b", "c"]),
            ["a"]
        )

        let photo = try makeSyntheticJPEG(size: 128)
        try ShareInboxStore.exportTrustedTargets(
            prioritized,
            isGuest: false,
            isSignedIn: true,
            avatarThumbnails: [peerID: photo],
            containerURL: container
        )
        let avatarsDir = try XCTUnwrap(ShareInboxStore.avatarsDirectoryURL(containerURL: container))
        XCTAssertTrue(FileManager.default.fileExists(atPath: avatarsDir.path))
        ShareDirectDonations.deleteAllDonations(containerURL: container)
        XCTAssertFalse(FileManager.default.fileExists(atPath: avatarsDir.path))
    }

    // MARK: - 6. Direct ShareExtensionPalette & ShareExtensionAvatarLoader Guards

    func testShareExtensionPaletteInitialsAndCtaUseActualDisplayName() {
        XCTAssertEqual(ShareExtensionPalette.initials(from: "Arjun Iyer", isMe: true), "AI")
        XCTAssertEqual(ShareExtensionPalette.initials(from: "Maya", isMe: true), "M")
        XCTAssertEqual(ShareExtensionPalette.initials(from: "   ", isMe: true), "Y")
        XCTAssertEqual(ShareExtensionPalette.initials(from: "\u{202E}  \u{202C}", isGroup: true), "G")
        XCTAssertEqual(ShareExtensionPalette.initials(from: "   ", isGroup: false), "V")

        let namedSelf = ShareTargetEntry(id: "me", displayName: "Arjun", handle: nil, isGroup: false, isMe: true)
        XCTAssertEqual(ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: namedSelf), "Send to Arjun")
        XCTAssertFalse(ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: namedSelf).contains("Me"))

        let blankSelf = ShareTargetEntry(id: "me", displayName: "   ", handle: nil, isGroup: false, isMe: true)
        XCTAssertEqual(ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: blankSelf), "Send to You")
    }

    func testShareExtensionNormalizesLegacyMeSnapshotToYou() {
        for legacyName in ["Me", "me", "  ME  ", "\u{202E}Me\u{202C}"] {
            let legacySelf = ShareTargetEntry(
                id: "me", displayName: legacyName, handle: nil, isGroup: false, isMe: true
            )
            XCTAssertEqual(
                ShareExtensionFormatters.normalizedTargetDisplayName(legacyName, isMe: true),
                "You",
                "Failed for \(legacyName)"
            )
            let cta = ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: legacySelf)
            XCTAssertEqual(cta, "Send to You", "Failed for \(legacyName)")
            XCTAssertFalse(cta.contains("Me"))
            XCTAssertEqual(
                ShareExtensionPalette.initials(from: legacyName, isMe: true),
                "Y",
                "Failed for \(legacyName)"
            )
        }
        // Legitimate non-self contacts must never be rewritten.
        let friend = ShareTargetEntry(
            id: UUID().uuidString, displayName: "Me Ling", handle: "meling", isGroup: false, isMe: false
        )
        XCTAssertEqual(ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: friend), "Send to Me Ling")
        XCTAssertEqual(ShareExtensionPalette.initials(from: friend.displayName, isMe: false), "ML")
        let exactFriend = ShareTargetEntry(
            id: UUID().uuidString, displayName: "Me", handle: "me_friend", isGroup: false, isMe: false
        )
        XCTAssertEqual(ShareExtensionFormatters.ctaLabel(destination: .chatMedia, target: exactFriend), "Send to Me")
        XCTAssertEqual(ShareExtensionPalette.initials(from: exactFriend.displayName, isMe: false), "M")
    }

    func testShareExtensionAvatarLoaderRejectsTraversalSymlinksAndOversizeFiles() throws {
        let container = try makeTempDir("Step9ShareExtAvatarGuards")
        let outside = try makeTempDir("Step9ShareExtOutside")
        defer {
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: outside)
        }

        let avatarsDir = container.appendingPathComponent("avatars", isDirectory: true)
        try FileManager.default.createDirectory(at: avatarsDir, withIntermediateDirectories: true)
        let validID = UUID().uuidString.lowercased()
        let smallJPEG = try makeSyntheticJPEG(size: 64)
        XCTAssertLessThanOrEqual(smallJPEG.count, 12_288)
        let validFile = avatarsDir.appendingPathComponent("\(validID).jpg")
        try smallJPEG.write(to: validFile)

        XCTAssertNotNil(ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "me.jpg", containerURL: container))
        XCTAssertNotNil(
            ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "\(validID).jpg", containerURL: container)
        )
        XCTAssertNil(ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "../secret.jpg", containerURL: container))
        XCTAssertNil(ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "sub/me.jpg", containerURL: container))
        XCTAssertNil(ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "sub\\me.jpg", containerURL: container))
        XCTAssertNil(ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "evil.png", containerURL: container))

        // Symlink inside avatars/ pointing outside must be rejected.
        let secretFile = outside.appendingPathComponent("secret.jpg")
        try smallJPEG.write(to: secretFile)
        let linkID = UUID().uuidString.lowercased()
        let symlinkURL = avatarsDir.appendingPathComponent("\(linkID).jpg")
        try FileManager.default.createSymbolicLink(at: symlinkURL, withDestinationURL: secretFile)
        XCTAssertNil(
            ShareExtensionAvatarLoader.validatedAvatarURL(fileName: "\(linkID).jpg", containerURL: container)
        )

        // Media relative-path validator rejects .., /, \, null bytes, and symlinks.
        let shareDir = container.appendingPathComponent("inbox/sample", isDirectory: true)
        let nestedDir = shareDir.appendingPathComponent("media", isDirectory: true)
        try FileManager.default.createDirectory(at: nestedDir, withIntermediateDirectories: true)
        let validMedia = nestedDir.appendingPathComponent("photo.jpg")
        try smallJPEG.write(to: validMedia)
        XCTAssertNotNil(
            ShareExtensionAvatarLoader.validatedMediaURL(relativePath: "media/photo.jpg", shareDirectoryURL: shareDir)
        )
        for bad in ["../secret.jpg", "/etc/passwd", "media\\photo.jpg", "media/../photo.jpg", "a\0b.jpg", ""] {
            XCTAssertNil(
                ShareExtensionAvatarLoader.validatedMediaURL(relativePath: bad, shareDirectoryURL: shareDir),
                "Expected rejection for path: \(bad)"
            )
        }
        let mediaSymlink = nestedDir.appendingPathComponent("link.jpg")
        try FileManager.default.createSymbolicLink(at: mediaSymlink, withDestinationURL: secretFile)
        XCTAssertNil(
            ShareExtensionAvatarLoader.validatedMediaURL(relativePath: "media/link.jpg", shareDirectoryURL: shareDir)
        )

        // Size & image-validity guards.
        let oversizedID = UUID().uuidString.lowercased()
        let oversizedURL = avatarsDir.appendingPathComponent("\(oversizedID).jpg")
        try Data(repeating: 0xFF, count: 12_289).write(to: oversizedURL)
        let oversizedTarget = ShareTargetEntry(
            id: oversizedID, displayName: "Big", handle: nil, isGroup: false, avatarFileName: "\(oversizedID).jpg"
        )
        XCTAssertNil(ShareExtensionAvatarLoader.loadAvatarData(for: oversizedTarget, containerURL: container))

        let validTarget = ShareTargetEntry(
            id: validID, displayName: "Ok", handle: nil, isGroup: false, avatarFileName: "\(validID).jpg"
        )
        XCTAssertEqual(ShareExtensionAvatarLoader.loadAvatarData(for: validTarget, containerURL: container), smallJPEG)
    }
}
