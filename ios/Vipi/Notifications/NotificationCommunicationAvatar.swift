import CoreGraphics
import CoreText
import Foundation
import ImageIO
import Intents
import os
import UniformTypeIdentifiers
import UserNotifications

/// Memory-safe (`< 24 MiB` NSE Jetsam budget) avatar thumbnailing, warm Vipi monogram PNG
/// generation, and privacy-gated `INSendMessageIntent` communication notification builder.
/// Shared cleanly between `Vipi` and `VipiNotificationService` with zero `UIKit` dependency.
enum NotificationCommunicationAvatar {
    static let defaultSizePx = 96
    static let maxThumbnailBytes = 12_288
    static let maxMonogramBytes = 16_384
    private static let maxInputDecodeBytes = 4 * 1024 * 1024
    private static let maxInputDimension = 4_096
    private static let maxInputPixels: Int64 = 16_777_216
    private static let allowedSourceTypes: Set<String> = [
        UTType.jpeg.identifier,
        UTType.png.identifier,
        UTType.heic.identifier,
        UTType.heif.identifier,
        UTType.webP.identifier
    ]

    // Warm Vipi terracotta / indigo / sage / ochre / plum / sea-slate palette (sRGB).
    private static let palette: [(r: CGFloat, g: CGFloat, b: CGFloat)] = [
        (0.76, 0.34, 0.24),  // terracotta
        (0.28, 0.36, 0.62),  // indigo
        (0.32, 0.52, 0.42),  // sage
        (0.72, 0.50, 0.20),  // warm ochre
        (0.50, 0.31, 0.52),  // dusty plum
        (0.27, 0.47, 0.55),  // sea slate
        (0.66, 0.33, 0.36),  // clay rose
        (0.39, 0.49, 0.31)  // olive leaf
    ]

    static func paletteIndex(for seed: String) -> Int {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in seed.lowercased().utf8 {
            hash ^= UInt64(byte)
            hash &*= 0x0000_0100_0000_01b3
        }
        return Int(hash % UInt64(palette.count))
    }

    static func initials(from displayName: String) -> String {
        let stripped = displayName.unicodeScalars.filter { scalar in
            !CharacterSet.controlCharacters.contains(scalar)
                && scalar.value != 0x200E
                && scalar.value != 0x200F
                && !(0x202A...0x202E).contains(scalar.value)
                && !(0x2066...0x2069).contains(scalar.value)
        }
        let clean = String(String.UnicodeScalarView(stripped))
        let words = clean.split { ch in
            ch.isWhitespace || ch.isPunctuation || ch.isSymbol
        }
        let first = words.first.flatMap { $0.first.map(String.init) } ?? ""
        if words.count >= 2, let last = words.last?.first.map(String.init) {
            return (first + last).uppercased()
        }
        if !first.isEmpty {
            return first.uppercased()
        }
        let fallback = clean.trimmingCharacters(in: .whitespacesAndNewlines)
        return fallback.first.map { String($0).uppercased() } ?? "V"
    }

    /// Generates a crisp circular warm monogram PNG (`<= 16 KB`, typically `2-5 KB`) in memory.
    static func monogramAvatarPNG(
        seed: String,
        displayName: String,
        size: Int = defaultSizePx
    ) -> Data? {
        let clamped = min(max(size, 32), 192)
        let colorSpace = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        guard
            let context = CGContext(
                data: nil,
                width: clamped,
                height: clamped,
                bitsPerComponent: 8,
                bytesPerRow: clamped * 4,
                space: colorSpace,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            )
        else { return nil }

        let dimension = CGFloat(clamped)
        let bounds = CGRect(x: 0, y: 0, width: dimension, height: dimension)
        context.clear(bounds)

        let base = palette[paletteIndex(for: seed)]
        let circlePath = CGPath(ellipseIn: bounds, transform: nil)
        context.addPath(circlePath)
        context.clip()

        let baseColor = CGColor(
            colorSpace: colorSpace, components: [base.r, base.g, base.b, 1.0])
        if let baseColor {
            context.setFillColor(baseColor)
            context.fill(bounds)
        }

        // Subtle warm top-left radial glow so generated avatars feel crafted rather than flat.
        let topR = min(base.r + 0.16, 1.0)
        let topG = min(base.g + 0.14, 1.0)
        let topB = min(base.b + 0.12, 1.0)
        let bottomR = max(base.r - 0.10, 0.0)
        let bottomG = max(base.g - 0.10, 0.0)
        let bottomB = max(base.b - 0.08, 0.0)
        let colors =
            [
                CGColor(colorSpace: colorSpace, components: [topR, topG, topB, 0.90]),
                CGColor(colorSpace: colorSpace, components: [bottomR, bottomG, bottomB, 0.35])
            ].compactMap { $0 } as CFArray
        var locations: [CGFloat] = [0.0, 1.0]
        if let gradient = CGGradient(colorsSpace: colorSpace, colors: colors, locations: &locations) {
            context.drawRadialGradient(
                gradient,
                startCenter: CGPoint(x: dimension * 0.32, y: dimension * 0.72),
                startRadius: 0,
                endCenter: CGPoint(x: dimension * 0.50, y: dimension * 0.50),
                endRadius: dimension * 0.72,
                options: [.drawsAfterEndLocation]
            )
        }

        let label = initials(from: displayName)
        let fontSize = dimension * (label.count >= 2 ? 0.38 : 0.46)
        let baseFont =
            CTFontCreateUIFontForLanguage(.system, fontSize, nil)
            ?? CTFontCreateWithName("HelveticaNeue-Medium" as CFString, fontSize, nil)
        let textColor =
            CGColor(colorSpace: colorSpace, components: [0.99, 0.98, 0.96, 0.96])
            ?? CGColor(gray: 1.0, alpha: 0.96)
        let attributes: [NSAttributedString.Key: Any] = [
            NSAttributedString.Key(kCTFontAttributeName as String): baseFont,
            NSAttributedString.Key(kCTForegroundColorAttributeName as String): textColor
        ]
        let attrString = NSAttributedString(string: label, attributes: attributes)
        let line = CTLineCreateWithAttributedString(attrString)
        var ascent: CGFloat = 0
        var descent: CGFloat = 0
        var leading: CGFloat = 0
        let lineWidth = CGFloat(CTLineGetTypographicBounds(line, &ascent, &descent, &leading))
        let drawX = (dimension - lineWidth) * 0.5
        let drawY = (dimension - (ascent + descent)) * 0.5 + descent
        context.textMatrix = .identity
        context.textPosition = CGPoint(x: drawX, y: drawY)
        CTLineDraw(line, context)

        guard let cgImage = context.makeImage() else { return nil }
        let mutableData = NSMutableData()
        guard
            let destination = CGImageDestinationCreateWithData(
                mutableData,
                UTType.png.identifier as CFString,
                1,
                nil
            )
        else { return nil }
        CGImageDestinationAddImage(destination, cgImage, nil)
        guard CGImageDestinationFinalize(destination) else { return nil }
        let png = mutableData as Data
        guard !png.isEmpty, png.count <= maxMonogramBytes else { return nil }
        return png
    }

    /// Downscales arbitrary image bytes via ImageIO thumbnailing (never decoding full-res bitmaps)
    /// into a bounded `96×96` JPEG strictly `<= maxBytes`.
    static func downscaledThumbnailJPEG(
        from rawData: Data,
        maxDimension: Int = defaultSizePx,
        maxBytes: Int = maxThumbnailBytes
    ) -> Data? {
        guard !rawData.isEmpty, rawData.count <= maxInputDecodeBytes else { return nil }
        guard let source = CGImageSourceCreateWithData(rawData as CFData, nil),
            let sourceType = CGImageSourceGetType(source) as String?,
            allowedSourceTypes.contains(sourceType),
            let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
            let width = props[kCGImagePropertyPixelWidth] as? Int,
            let height = props[kCGImagePropertyPixelHeight] as? Int,
            width > 0, height > 0,
            width <= maxInputDimension, height <= maxInputDimension,
            Int64(width) * Int64(height) <= maxInputPixels
        else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: min(max(maxDimension, 32), 192),
            kCGImageSourceShouldCacheImmediately: false
        ]
        guard let thumb = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        let qualities: [CGFloat] = [0.80, 0.62, 0.44]
        for quality in qualities {
            let mutableData = NSMutableData()
            guard
                let dest = CGImageDestinationCreateWithData(
                    mutableData,
                    UTType.jpeg.identifier as CFString,
                    1,
                    nil
                )
            else { return nil }
            let props: [CFString: Any] = [kCGImageDestinationLossyCompressionQuality: quality]
            CGImageDestinationAddImage(dest, thumb, props as CFDictionary)
            guard CGImageDestinationFinalize(dest) else { continue }
            let jpeg = mutableData as Data
            if !jpeg.isEmpty && jpeg.count <= maxBytes {
                return jpeg
            }
        }
        return nil
    }

    static func isValidThumbnailImage(_ data: Data, maxBytes: Int = maxThumbnailBytes) -> Bool {
        guard !data.isEmpty, data.count <= maxBytes,
            let source = CGImageSourceCreateWithData(data as CFData, nil),
            let type = CGImageSourceGetType(source) as String?,
            type == UTType.jpeg.identifier || type == UTType.png.identifier,
            let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
            let width = props[kCGImagePropertyPixelWidth] as? Int,
            let height = props[kCGImagePropertyPixelHeight] as? Int,
            (1...192).contains(width),
            (1...192).contains(height)
        else { return false }
        return true
    }

    /// Returns validated photo bytes when already tiny, downscaled JPEG otherwise, or a warm
    /// rendered monogram PNG fallback so known senders and Share targets always have an avatar.
    static func resolveAvatarData(
        seed: String,
        displayName: String,
        photoData: Data?
    ) -> Data? {
        if let photoData, !photoData.isEmpty {
            if isValidThumbnailImage(photoData) {
                return photoData
            }
            if let downscaled = downscaledThumbnailJPEG(from: photoData) {
                return downscaled
            }
        }
        return monogramAvatarPNG(seed: seed, displayName: displayName)
    }

    /// Reads an already-authenticated Signal-delivered peer thumbnail inside an active
    /// `MessageVault` transaction (zero extra vault opens, zero App Group entitlement widening).
    static func readVaultAvatarJPEG(vault: MessageVault, account: UUID) -> Data? {
        guard let data = try? vault.get("private-avatar", account.uuidString.lowercased()),
            let avatar = try? JSONDecoder().decode(PrivateProfileAvatar.self, from: data),
            let jpeg = avatar.jpeg,
            isValidThumbnailImage(jpeg)
        else { return nil }
        return jpeg
    }

    /// Detects explicit hidden-preview markers on notification payloads so Communication
    /// Notification avatars and sender names are never exposed when previews are suppressed.
    static func isHiddenPreview(userInfo: [AnyHashable: Any]) -> Bool {
        for key in ["hide_preview", "hidden_preview"] {
            if let flag = userInfo[key] as? Bool, flag { return true }
            if let num = userInfo[key] as? NSNumber, num.boolValue { return true }
        }
        for key in ["notification_content", "preview_mode"] {
            if let value = userInfo[key] as? String,
                value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == "hidden"
            {
                return true
            }
        }
        return false
    }

    /// Builds a privacy-gated `INSendMessageIntent` carrying sender circular avatar (and group
    /// avatar when `isGroup == true`). Returns `nil` for unknown senders, message requests, or
    /// hidden-preview notifications.
    static func buildCommunicationIntent(
        conversationID: String,
        isGroup: Bool,
        threadTitle: String,
        senderID: String,
        senderName: String,
        senderPhotoData: Data?,
        groupPhotoData: Data? = nil,
        isKnownSender: Bool,
        allowPreview: Bool
    ) -> INSendMessageIntent? {
        guard isKnownSender, allowPreview, !conversationID.isEmpty, !senderID.isEmpty else {
            return nil
        }
        let resolvedSenderName = senderName.trimmingCharacters(in: .whitespacesAndNewlines)
        let displayName = resolvedSenderName.isEmpty ? String(localized: "Vipi") : resolvedSenderName
        let senderAvatarData = resolveAvatarData(
            seed: senderID,
            displayName: displayName,
            photoData: senderPhotoData
        )
        let senderImage = senderAvatarData.map { INImage(imageData: $0) }
        let sender = INPerson(
            personHandle: INPersonHandle(value: senderID, type: .unknown),
            nameComponents: nil,
            displayName: displayName,
            image: senderImage,
            contactIdentifier: senderID,
            customIdentifier: senderID
        )
        let selfID = senderID.caseInsensitiveCompare("self") == .orderedSame ? "me" : "self"
        let selfRecipient = INPerson(
            personHandle: INPersonHandle(value: selfID, type: .unknown),
            nameComponents: nil,
            displayName: String(localized: "Me"),
            image: nil,
            contactIdentifier: selfID,
            customIdentifier: selfID,
            isMe: true
        )
        if isGroup {
            let cleanTitle = threadTitle.trimmingCharacters(in: .whitespacesAndNewlines)
            let groupTitle = cleanTitle.isEmpty ? String(localized: "Group") : cleanTitle
            let groupAvatarData = resolveAvatarData(
                seed: conversationID,
                displayName: groupTitle,
                photoData: groupPhotoData
            )
            let intent = INSendMessageIntent(
                recipients: [sender, selfRecipient],
                outgoingMessageType: .outgoingMessageText,
                content: nil,
                speakableGroupName: INSpeakableString(spokenPhrase: groupTitle),
                conversationIdentifier: conversationID,
                serviceName: "Vipi",
                sender: sender,
                attachments: nil
            )
            if let groupAvatarData {
                intent.setImage(INImage(imageData: groupAvatarData), forParameterNamed: \.speakableGroupName)
            }
            if let senderImage {
                intent.setImage(senderImage, forParameterNamed: \.sender)
            }
            return intent
        }
        let intent = INSendMessageIntent(
            recipients: [selfRecipient],
            outgoingMessageType: .outgoingMessageText,
            content: nil,
            speakableGroupName: nil,
            conversationIdentifier: conversationID,
            serviceName: "Vipi",
            sender: sender,
            attachments: nil
        )
        if let senderImage {
            intent.setImage(senderImage, forParameterNamed: \.sender)
        }
        return intent
    }

    private final class InteractionBox: @unchecked Sendable {
        let value: INInteraction
        init(_ value: INInteraction) { self.value = value }
    }

    private final class DonationGate: @unchecked Sendable {
        private let lock = NSLock()
        private var finished = false
        private var continuation: CheckedContinuation<Void, Never>?
        private var timeoutTask: Task<Void, Never>?

        func bind(continuation: CheckedContinuation<Void, Never>, timeoutTask: Task<Void, Never>) {
            let shouldResumeNow = lock.withLock { () -> Bool in
                if finished { return true }
                self.continuation = continuation
                self.timeoutTask = timeoutTask
                return false
            }
            if shouldResumeNow {
                timeoutTask.cancel()
                continuation.resume()
            }
        }

        func complete() {
            let pair: (CheckedContinuation<Void, Never>?, Task<Void, Never>?) = lock.withLock {
                guard !finished else { return (nil, nil) }
                finished = true
                let pending = continuation
                let timer = timeoutTask
                continuation = nil
                timeoutTask = nil
                return (pending, timer)
            }
            pair.1?.cancel()
            pair.0?.resume()
        }
    }

    /// Donates an incoming `INInteraction` with a hard wall-clock bound so a slow or unresponsive
    /// Intents daemon never stalls the Notification Service Extension.
    static func donateIncomingInteraction(
        _ intent: INSendMessageIntent,
        timeoutMilliseconds: Int64 = 1_500,
        performDonate: (@Sendable (INInteraction, @escaping @Sendable (Error?) -> Void) -> Void)? = nil
    ) async {
        let interaction = INInteraction(intent: intent, response: nil)
        interaction.direction = .incoming
        let box = InteractionBox(interaction)
        let gate = DonationGate()
        let clampedTimeoutMs = max(1, timeoutMilliseconds)
        await withTaskCancellationHandler {
            await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
                let timeoutTask = Task {
                    try? await Task.sleep(for: .milliseconds(clampedTimeoutMs))
                    gate.complete()
                }
                gate.bind(continuation: continuation, timeoutTask: timeoutTask)
                if let performDonate {
                    performDonate(box.value) { _ in
                        gate.complete()
                    }
                } else {
                    box.value.donate { _ in
                        gate.complete()
                    }
                }
            }
        } onCancel: {
            gate.complete()
        }
    }

    /// Safely donates the incoming interaction (bounded & fail-open) and applies
    /// `display.updating(from: intent)` so missing communication entitlements or simulator
    /// restrictions fall back cleanly without crashing or dropping content.
    static func applyCommunicationIntent(
        to content: UNMutableNotificationContent,
        intent: INSendMessageIntent,
        donationTimeoutMilliseconds: Int64 = 1_500,
        performDonate: (@Sendable (INInteraction, @escaping @Sendable (Error?) -> Void) -> Void)? = nil
    ) async -> UNMutableNotificationContent {
        await donateIncomingInteraction(
            intent,
            timeoutMilliseconds: donationTimeoutMilliseconds,
            performDonate: performDonate
        )
        if let updated = try? content.updating(from: intent) as? UNMutableNotificationContent {
            return updated
        }
        return content
    }
}
