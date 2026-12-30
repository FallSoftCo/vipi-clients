import CoreGraphics
import CoreText
import Foundation
import ImageIO
import Intents
import os
import UniformTypeIdentifiers
import VipiCore

/// Donates recency-sorted `INSendMessageIntent` Direct Share suggestions with real downscaled
/// avatars (or crisp warm Vipi plum/terracotta badge PNG fallbacks) for trusted contacts,
/// active Groups v2, and "Me". Wiped atomically via `INInteraction.deleteAll` + App Group avatar
/// purge on sign-out and erasure.
enum ShareDirectDonations {
    static let maxDonatedTargets = 8
    static let defaultBadgeSizePx = 128
    private static let donatedIDsFileName = "donated-share-ids.json"
    private static let defaultContainerKey = "__default__"
    private static let serialQueue = DispatchQueue(
        label: "co.fallsoft.vipi.share-direct-donations", qos: .utility
    )
    private static let donationEpoch = OSAllocatedUnfairLock(initialState: UInt64(0))
    private static let inMemoryDonatedIDs = OSAllocatedUnfairLock(initialState: [String: Set<String>]())

    // Warm Vipi plum/terracotta/indigo/sage/ochre/clay-rose/sea-slate/olive badge palette (sRGB).
    private static let badgePalette: [(r: CGFloat, g: CGFloat, b: CGFloat)] = [
        (0.482, 0.192, 0.306),  // #7B314E deep plum
        (0.663, 0.278, 0.184),  // #A9472F terracotta
        (0.239, 0.298, 0.478),  // #3D4C7A warm indigo
        (0.227, 0.392, 0.314),  // #3A6450 sage
        (0.549, 0.353, 0.110),  // #8C5A1C burnt ochre
        (0.557, 0.239, 0.294),  // #8E3D4B clay rose
        (0.200, 0.353, 0.416),  // #335A6A sea slate
        (0.306, 0.384, 0.208)  // #4E6235 olive leaf
    ]

    static func staleTargetIDs(previous: Set<String>, current: Set<String>) -> [String] {
        previous.subtracting(current).sorted()
    }

    static func sanitizedDisplayName(for target: ShareTargetEntry) -> String {
        let trimmed = target.displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { return trimmed }
        if target.isMe { return String(localized: "You") }
        if target.isGroup { return String(localized: "Group") }
        return String(localized: "Vipi")
    }

    private static func containerKey(for containerURL: URL?) -> String {
        containerURL?.standardizedFileURL.path ?? defaultContainerKey
    }

    private static func donatedIDsFileURL(containerURL: URL?) -> URL? {
        containerURL?.appendingPathComponent(donatedIDsFileName, isDirectory: false)
    }

    private static func loadDonatedIDs(containerURL: URL?) -> Set<String> {
        let key = containerKey(for: containerURL)
        if let url = donatedIDsFileURL(containerURL: containerURL),
            let data = try? Data(contentsOf: url),
            let decoded = try? JSONDecoder().decode([String].self, from: data)
        {
            let loaded = Set(decoded)
            inMemoryDonatedIDs.withLock { $0[key] = loaded }
            return loaded
        }
        return inMemoryDonatedIDs.withLock { $0[key] ?? [] }
    }

    private static func saveDonatedIDs(_ ids: Set<String>, containerURL: URL?) {
        let key = containerKey(for: containerURL)
        inMemoryDonatedIDs.withLock {
            if ids.isEmpty {
                $0.removeValue(forKey: key)
            } else {
                $0[key] = ids
            }
        }
        guard let url = donatedIDsFileURL(containerURL: containerURL) else { return }
        if ids.isEmpty {
            try? FileManager.default.removeItem(at: url)
            return
        }
        if let data = try? JSONEncoder().encode(Array(ids).sorted()) {
            try? data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }

    static func prioritizedTargets(
        _ targets: [ShareTargetEntry],
        limit: Int = maxDonatedTargets
    ) -> [ShareTargetEntry] {
        targets
            .sorted { lhs, rhs in
                if lhs.isMe != rhs.isMe { return lhs.isMe }
                if lhs.lastActivityMs != rhs.lastActivityMs {
                    return lhs.lastActivityMs > rhs.lastActivityMs
                }
                let cmp = lhs.displayName.localizedStandardCompare(rhs.displayName)
                if cmp != .orderedSame { return cmp == .orderedAscending }
                return lhs.id < rhs.id
            }
            .prefix(max(0, limit))
            .map { $0 }
    }

    /// Resolves validated contact photo bytes from the App Group cache when available, otherwise
    /// renders a crisp warm Vipi plum/terracotta circular monogram/group badge PNG (`<= 16 KB`).
    static func avatarImageData(
        for target: ShareTargetEntry,
        containerURL: URL? = ShareInboxStore.defaultContainerURL()
    ) -> Data? {
        if let cached = ShareInboxStore.loadAvatarData(for: target, containerURL: containerURL) {
            if NotificationCommunicationAvatar.isValidThumbnailImage(cached) {
                return cached
            }
            if let downscaled = NotificationCommunicationAvatar.downscaledThumbnailJPEG(from: cached) {
                return downscaled
            }
        }
        return renderFallbackBadgePNG(for: target, size: defaultBadgeSizePx)
    }

    /// Renders a warm Vipi circular badge PNG tailored for `"Me"`, Groups v2, or 1:1 contacts.
    /// Zero UIKit dependency so it runs safely off `@MainActor` on the donation serial queue.
    static func renderFallbackBadgePNG(
        for target: ShareTargetEntry,
        size: Int = defaultBadgeSizePx
    ) -> Data? {
        let clamped = min(max(size, 48), 192)
        if let png = encodeBadgePNG(for: target, dimension: clamped),
            png.count <= NotificationCommunicationAvatar.maxMonogramBytes
        {
            return png
        }
        if clamped > 96,
            let smaller = encodeBadgePNG(for: target, dimension: 96),
            smaller.count <= NotificationCommunicationAvatar.maxMonogramBytes
        {
            return smaller
        }
        return NotificationCommunicationAvatar.monogramAvatarPNG(
            seed: target.id,
            displayName: sanitizedDisplayName(for: target),
            size: min(clamped, 96)
        )
    }

    static func buildIntent(
        for target: ShareTargetEntry,
        containerURL: URL? = ShareInboxStore.defaultContainerURL()
    ) -> INSendMessageIntent {
        let displayName = sanitizedDisplayName(for: target)
        let avatarData = avatarImageData(for: target, containerURL: containerURL)
        let image = avatarData.map { INImage(imageData: $0) }
        let person = INPerson(
            personHandle: INPersonHandle(value: target.handle ?? target.id, type: .unknown),
            nameComponents: nil,
            displayName: displayName,
            image: image,
            contactIdentifier: target.id,
            customIdentifier: target.id
        )
        let intent = INSendMessageIntent(
            recipients: [person],
            outgoingMessageType: .outgoingMessageText,
            content: nil,
            speakableGroupName: target.isGroup ? INSpeakableString(spokenPhrase: displayName) : nil,
            conversationIdentifier: target.id,
            serviceName: "Vipi",
            sender: nil,
            attachments: nil
        )
        if target.isGroup, let image {
            intent.setImage(image, forParameterNamed: \.speakableGroupName)
        }
        return intent
    }

    /// Computes strictly decreasing `DateInterval` stamps matching `prioritized` order so iOS
    /// ranks `"Me"` first, respects recency clamped below `"Me"`, and breaks zero-activity ties
    /// deterministically without inverting order.
    static func rankedDateIntervals(
        for prioritized: [ShareTargetEntry],
        referenceNow: Date = Date()
    ) -> [DateInterval] {
        var intervals: [DateInterval] = []
        intervals.reserveCapacity(prioritized.count)
        var previousStart: Date?
        for (index, target) in prioritized.enumerated() {
            let candidateStart: Date
            if target.isMe {
                candidateStart = referenceNow
            } else if target.lastActivityMs > 0 {
                let activityDate = Date(timeIntervalSince1970: Double(target.lastActivityMs) / 1_000.0)
                candidateStart = min(activityDate, referenceNow.addingTimeInterval(-1.0))
            } else {
                candidateStart = referenceNow.addingTimeInterval(-TimeInterval(index + 1))
            }
            let effectiveStart: Date
            if let prev = previousStart {
                effectiveStart = min(candidateStart, prev.addingTimeInterval(-1.0))
            } else {
                effectiveStart = candidateStart
            }
            previousStart = effectiveStart
            intervals.append(DateInterval(start: effectiveStart, duration: 0))
        }
        return intervals
    }

    static func donateTrustedTargets(
        _ targets: [ShareTargetEntry],
        containerURL: URL? = ShareInboxStore.defaultContainerURL(),
        referenceNow: Date = Date()
    ) {
        let prioritized = prioritizedTargets(targets)
        let intervals = rankedDateIntervals(for: prioritized, referenceNow: referenceNow)
        let pendingSpecs = Array(zip(prioritized, intervals))
        let currentIDs = Set(prioritized.map(\.id))
        let epoch = donationEpoch.withLock { value -> UInt64 in
            value &+= 1
            return value
        }
        serialQueue.async {
            guard donationEpoch.withLock({ $0 }) == epoch else { return }
            let previousIDs = loadDonatedIDs(containerURL: containerURL)
            let staleIDs = staleTargetIDs(previous: previousIDs, current: currentIDs)
            var deleteSucceeded = true
            if !staleIDs.isEmpty {
                let deleteDone = DispatchSemaphore(value: 0)
                let failedLock = OSAllocatedUnfairLock(initialState: false)
                INInteraction.delete(with: staleIDs) { error in
                    if error != nil { failedLock.withLock { $0 = true } }
                    deleteDone.signal()
                }
                let waitResult = deleteDone.wait(timeout: .now() + .seconds(5))
                deleteSucceeded = waitResult == .success && !failedLock.withLock { $0 }
            }
            guard donationEpoch.withLock({ $0 }) == epoch else { return }
            let persistedIDs = deleteSucceeded ? currentIDs : currentIDs.union(staleIDs)
            saveDonatedIDs(persistedIDs, containerURL: containerURL)
            for (target, interval) in pendingSpecs {
                guard donationEpoch.withLock({ $0 }) == epoch else { return }
                let intent = buildIntent(for: target, containerURL: containerURL)
                let interaction = INInteraction(intent: intent, response: nil)
                interaction.direction = .outgoing
                interaction.identifier = target.id
                interaction.groupIdentifier = target.id
                interaction.dateInterval = interval
                let donateDone = DispatchSemaphore(value: 0)
                interaction.donate { _ in donateDone.signal() }
                _ = donateDone.wait(timeout: .now() + .seconds(2))
            }
        }
    }

    static func deleteAllDonations(containerURL: URL? = ShareInboxStore.defaultContainerURL()) {
        donationEpoch.withLock { $0 &+= 1 }
        ShareInboxStore.wipeAvatars(containerURL: containerURL)
        saveDonatedIDs([], containerURL: containerURL)
        serialQueue.async {
            saveDonatedIDs([], containerURL: containerURL)
            let deleteDone = DispatchSemaphore(value: 0)
            INInteraction.deleteAll { _ in deleteDone.signal() }
            _ = deleteDone.wait(timeout: .now() + .seconds(5))
        }
    }

    private static func paletteColor(for target: ShareTargetEntry) -> (r: CGFloat, g: CGFloat, b: CGFloat) {
        if target.isMe { return badgePalette[0] }
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in target.id.lowercased().utf8 {
            hash ^= UInt64(byte)
            hash &*= 0x0000_0100_0000_01b3
        }
        return badgePalette[Int(hash % UInt64(badgePalette.count))]
    }

    private static func encodeBadgePNG(for target: ShareTargetEntry, dimension: Int) -> Data? {
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        guard
            let context = CGContext(
                data: nil,
                width: dimension,
                height: dimension,
                bitsPerComponent: 8,
                bytesPerRow: dimension * 4,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }
        let d = CGFloat(dimension)
        let bounds = CGRect(x: 0, y: 0, width: d, height: d)
        context.clear(bounds)
        let base = paletteColor(for: target)

        context.saveGState()
        context.addPath(CGPath(ellipseIn: bounds, transform: nil))
        context.clip()
        if let fill = CGColor(colorSpace: colorSpace, components: [base.r, base.g, base.b, 1.0]) {
            context.setFillColor(fill)
            context.fill(bounds)
        }
        drawWarmGlow(in: context, colorSpace: colorSpace, base: base, dimension: d)
        if target.isGroup || target.isMe {
            let ringInset = d * 0.085
            let ringRect = bounds.insetBy(dx: ringInset, dy: ringInset)
            let ringAlpha: CGFloat = target.isMe ? 0.55 : 0.36
            if let ring = CGColor(colorSpace: colorSpace, components: [1.0, 0.96, 0.91, ringAlpha]) {
                context.setStrokeColor(ring)
                context.setLineWidth(max(1.5, d * 0.025))
                context.strokeEllipse(in: ringRect)
            }
        }
        let label = NotificationCommunicationAvatar.initials(from: sanitizedDisplayName(for: target))
        let verticalOffset = target.isGroup ? d * 0.05 : 0
        drawCenteredLabel(
            label,
            in: context,
            colorSpace: colorSpace,
            dimension: d,
            yOffset: verticalOffset
        )
        if target.isGroup {
            drawGroupPip(in: context, colorSpace: colorSpace, dimension: d)
        }
        context.restoreGState()

        guard let cgImage = context.makeImage() else { return nil }
        let out = NSMutableData()
        guard
            let dest = CGImageDestinationCreateWithData(out, UTType.png.identifier as CFString, 1, nil)
        else { return nil }
        CGImageDestinationAddImage(dest, cgImage, nil)
        guard CGImageDestinationFinalize(dest) else { return nil }
        let png = out as Data
        return png.isEmpty ? nil : png
    }

    private static func drawWarmGlow(
        in context: CGContext,
        colorSpace: CGColorSpace,
        base: (r: CGFloat, g: CGFloat, b: CGFloat),
        dimension: CGFloat
    ) {
        // Layered warm editorial sheen compresses ~3x smaller in PNG than radial per-pixel gradients
        // so crisp 128×128 retina badges stay well under the 16 KB INImage budget.
        let topSheen = CGColor(
            colorSpace: colorSpace,
            components: [min(base.r + 0.16, 1.0), min(base.g + 0.12, 1.0), min(base.b + 0.11, 1.0), 0.34]
        )
        let innerGlow = CGColor(
            colorSpace: colorSpace,
            components: [1.0, 0.96, 0.93, 0.12]
        )
        let bottomTint = CGColor(
            colorSpace: colorSpace,
            components: [max(base.r - 0.12, 0.0), max(base.g - 0.10, 0.0), max(base.b - 0.08, 0.0), 0.24]
        )
        if let bottomTint {
            context.setFillColor(bottomTint)
            context.fillEllipse(
                in: CGRect(x: dimension * 0.12, y: -dimension * 0.56, width: dimension * 1.15, height: dimension * 0.95)
            )
        }
        if let topSheen {
            context.setFillColor(topSheen)
            context.fillEllipse(
                in: CGRect(x: -dimension * 0.14, y: dimension * 0.36, width: dimension * 1.02, height: dimension * 0.88)
            )
        }
        if let innerGlow {
            context.setFillColor(innerGlow)
            context.fillEllipse(
                in: CGRect(x: dimension * 0.06, y: dimension * 0.58, width: dimension * 0.62, height: dimension * 0.44)
            )
        }
    }

    private static func drawCenteredLabel(
        _ label: String,
        in context: CGContext,
        colorSpace: CGColorSpace,
        dimension: CGFloat,
        yOffset: CGFloat
    ) {
        let scale: CGFloat = label.count >= 2 ? 0.35 : 0.44
        let fontSize = dimension * scale
        let font =
            CTFontCreateUIFontForLanguage(.system, fontSize, nil)
            ?? CTFontCreateWithName("HelveticaNeue-Medium" as CFString, fontSize, nil)
        let color =
            CGColor(colorSpace: colorSpace, components: [1.0, 0.984, 0.961, 0.98])
            ?? CGColor(gray: 1.0, alpha: 0.98)
        let attrs: [NSAttributedString.Key: Any] = [
            NSAttributedString.Key(kCTFontAttributeName as String): font,
            NSAttributedString.Key(kCTForegroundColorAttributeName as String): color
        ]
        let line = CTLineCreateWithAttributedString(NSAttributedString(string: label, attributes: attrs))
        var ascent: CGFloat = 0
        var descent: CGFloat = 0
        var leading: CGFloat = 0
        let width = CGFloat(CTLineGetTypographicBounds(line, &ascent, &descent, &leading))
        context.textMatrix = .identity
        context.textPosition = CGPoint(
            x: (dimension - width) * 0.5,
            y: (dimension - (ascent + descent)) * 0.5 + descent + yOffset
        )
        CTLineDraw(line, context)
    }

    private static func drawGroupPip(
        in context: CGContext,
        colorSpace: CGColorSpace,
        dimension: CGFloat
    ) {
        guard let cream = CGColor(colorSpace: colorSpace, components: [1.0, 0.98, 0.95, 0.92]) else { return }
        context.setFillColor(cream)
        // Twin subtle people silhouette dots at the bottom center of the group badge.
        let leftX = dimension * 0.43
        let rightX = dimension * 0.57
        let headY = dimension * 0.24
        let headR = dimension * 0.042
        context.fillEllipse(in: CGRect(x: leftX - headR, y: headY - headR, width: headR * 2, height: headR * 2))
        context.fillEllipse(in: CGRect(x: rightX - headR, y: headY - headR, width: headR * 2, height: headR * 2))
        let shW = dimension * 0.13
        let shH = dimension * 0.065
        let shY = dimension * 0.13
        let leftSh = CGPath(
            roundedRect: CGRect(x: leftX - shW * 0.5, y: shY, width: shW, height: shH),
            cornerWidth: shH * 0.5, cornerHeight: shH * 0.5, transform: nil
        )
        let rightSh = CGPath(
            roundedRect: CGRect(x: rightX - shW * 0.5, y: shY, width: shW, height: shH),
            cornerWidth: shH * 0.5, cornerHeight: shH * 0.5, transform: nil
        )
        context.addPath(leftSh)
        context.addPath(rightSh)
        context.fillPath()
    }
}
