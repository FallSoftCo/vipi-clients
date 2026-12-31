import CoreGraphics
import Foundation
import ImageIO
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import VipiCore

/// Dynamic warm Vipi editorial palette for `VipiShareExtension` (Light, Dark, and High Contrast).
/// Eliminates generic system-blue UIKit chrome while maintaining WCAG AA (`>= 5.6:1`) contrast.
enum ShareExtensionPalette {
    static let canvasUI = dynamicColor(light: 0xFAF4EC, dark: 0x1F181D, highLight: 0xFAF4EC, highDark: 0x171115)
    static let surfaceUI = dynamicColor(light: 0xFFFDF9, dark: 0x2A2128, highLight: 0xFFFFFF, highDark: 0x2A2128)
    static let surfaceMutedUI = dynamicColor(
        light: 0xF1E7DB,
        dark: 0x362B34,
        highLight: 0xE8DBCC,
        highDark: 0x3F323C
    )
    static let accentUI = dynamicColor(light: 0x7B314E, dark: 0xD68CA5, highLight: 0x5B2038, highDark: 0xE5A3B8)
    static let onAccentUI = dynamicColor(light: 0xFFF9F2, dark: 0x24141B, highLight: 0xFFFFFF, highDark: 0x1B0D14)
    static let inkUI = dynamicColor(light: 0x2F1D2B, dark: 0xF8EFE7, highLight: 0x21111E, highDark: 0xFFF9F3)
    static let secondaryInkUI = dynamicColor(
        light: 0x6B5060,
        dark: 0xCBB8BE,
        highLight: 0x4B3242,
        highDark: 0xEBDDD8
    )
    static let separatorUI = dynamicColor(
        light: 0xE5D7C9,
        dark: 0x4A3B45,
        highLight: 0x9B817F,
        highDark: 0x8F7883
    )
    static let selectionWashUI = dynamicColor(
        light: 0xF5E5EC,
        dark: 0x3E2632,
        highLight: 0xEED7E1,
        highDark: 0x4B2E3C
    )
    static let destructiveUI = dynamicColor(
        light: 0x9E2638,
        dark: 0xFFB3A3,
        highLight: 0x781523,
        highDark: 0xFFD0C5
    )
    static let destructiveWashUI = dynamicColor(
        light: 0xF9E6E8,
        dark: 0x422429,
        highLight: 0xF4D5D9,
        highDark: 0x4E2B31
    )
    static let goldWashUI = dynamicColor(
        light: 0xF7E8BD,
        dark: 0x4E3E1F,
        highLight: 0xF2DB9B,
        highDark: 0x5B4823
    )
    static let goldInkUI = dynamicColor(
        light: 0x5A3A0A,
        dark: 0xFFE3A1,
        highLight: 0x3F2704,
        highDark: 0xFFEEBF
    )

    static let canvas = Color(uiColor: canvasUI)
    static let surface = Color(uiColor: surfaceUI)
    static let surfaceMuted = Color(uiColor: surfaceMutedUI)
    static let accent = Color(uiColor: accentUI)
    static let onAccent = Color(uiColor: onAccentUI)
    static let ink = Color(uiColor: inkUI)
    static let secondaryInk = Color(uiColor: secondaryInkUI)
    static let separator = Color(uiColor: separatorUI)
    static let selectionWash = Color(uiColor: selectionWashUI)
    static let destructive = Color(uiColor: destructiveUI)
    static let destructiveWash = Color(uiColor: destructiveWashUI)
    static let goldWash = Color(uiColor: goldWashUI)
    static let goldInk = Color(uiColor: goldInkUI)
    static let badgeInk = Color(red: 1.0, green: 0.984, blue: 0.961)

    static let monogramHexes: [UInt32] = [
        0x7B314E,  // deep plum
        0xA9472F,  // terracotta
        0x3D4C7A,  // warm indigo
        0x3A6450,  // sage
        0x8C5A1C,  // burnt ochre
        0x8E3D4B,  // clay rose
        0x335A6A,  // sea slate
        0x4E6235  // olive leaf
    ]

    static func paletteIndex(for seed: String) -> Int {
        var hash: UInt64 = 0xcbf2_9ce4_8422_2325
        for byte in seed.lowercased().utf8 {
            hash ^= UInt64(byte)
            hash &*= 0x0000_0100_0000_01b3
        }
        return Int(hash % UInt64(monogramHexes.count))
    }

    static func monogramHex(for seed: String, isMe: Bool) -> UInt32 {
        if isMe { return 0x7B314E }
        return monogramHexes[paletteIndex(for: seed)]
    }

    static func monogramColor(for seed: String, isMe: Bool) -> Color {
        color(fromHex: monogramHex(for: seed, isMe: isMe))
    }

    static func color(fromHex hex: UInt32) -> Color {
        Color(uiColor: uiColor(fromHex: hex))
    }

    static func uiColor(fromHex hex: UInt32) -> UIColor {
        UIColor(
            red: CGFloat((hex >> 16) & 0xFF) / 255.0,
            green: CGFloat((hex >> 8) & 0xFF) / 255.0,
            blue: CGFloat(hex & 0xFF) / 255.0,
            alpha: 1.0
        )
    }

    static func stripControlAndBidi(_ raw: String) -> String {
        let stripped = raw.unicodeScalars.filter { scalar in
            !CharacterSet.controlCharacters.contains(scalar)
                && scalar.value != 0x200E
                && scalar.value != 0x200F
                && !(0x202A...0x202E).contains(scalar.value)
                && !(0x2066...0x2069).contains(scalar.value)
        }
        return String(String.UnicodeScalarView(stripped))
    }

    static func initials(from displayName: String, isGroup: Bool = false, isMe: Bool = false) -> String {
        let clean = stripControlAndBidi(displayName)
        let trimmed = clean.trimmingCharacters(in: .whitespacesAndNewlines)
        if isMe && trimmed.caseInsensitiveCompare("me") == .orderedSame {
            return "Y"
        }
        let words = clean.split { ch in ch.isWhitespace || ch.isPunctuation || ch.isSymbol }
        let first = words.first.flatMap { $0.first.map(String.init) } ?? ""
        if words.count >= 2, let last = words.last?.first.map(String.init) {
            return (first + last).uppercased()
        }
        if !first.isEmpty { return first.uppercased() }
        if let char = trimmed.first { return String(char).uppercased() }
        if isGroup { return "G" }
        return isMe ? "Y" : "V"
    }

    private static func dynamicColor(
        light: UInt32,
        dark: UInt32,
        highLight: UInt32,
        highDark: UInt32
    ) -> UIColor {
        UIColor { traits in
            let isDark = traits.userInterfaceStyle == .dark
            let isHigh = traits.accessibilityContrast == .high
            let hex: UInt32
            if isHigh {
                hex = isDark ? highDark : highLight
            } else {
                hex = isDark ? dark : light
            }
            return uiColor(fromHex: hex)
        }
    }
}

/// Zero-trust App Group avatar thumbnail reader strictly scoped to `avatars/<id>.jpg`.
enum ShareExtensionAvatarLoader {
    private static let avatarsDirName = "avatars"
    private static let avatarFilePattern = "^(?:me|[a-f0-9-]{36})\\.jpg$"
    private static let maxThumbnailBytes = 12_288

    static func validatedAvatarURL(fileName: String, containerURL: URL?) -> URL? {
        let clean = fileName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard clean.range(of: avatarFilePattern, options: .regularExpression) != nil,
            let container = containerURL
        else { return nil }
        let dir = container.appendingPathComponent(avatarsDirName, isDirectory: true)
        let realDir = dir.resolvingSymlinksInPath().standardizedFileURL
        let realBase = realDir.path.hasSuffix("/") ? realDir.path : realDir.path + "/"
        let candidate = realDir.appendingPathComponent(clean, isDirectory: false)
        var st = stat()
        if lstat(candidate.path, &st) == 0 {
            guard (st.st_mode & S_IFMT) != S_IFLNK else { return nil }
            let realResolved = candidate.resolvingSymlinksInPath().standardizedFileURL
            guard realResolved.path.hasPrefix(realBase) else { return nil }
            return realResolved
        }
        guard candidate.path.hasPrefix(realBase) else { return nil }
        return candidate
    }

    nonisolated static func validatedMediaURL(relativePath: String, shareDirectoryURL: URL) -> URL? {
        let trimmed = relativePath.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            !trimmed.contains("\0"),
            !trimmed.hasPrefix("/"),
            !trimmed.contains("\\")
        else { return nil }
        let parts = trimmed.split(separator: "/", omittingEmptySubsequences: false)
        guard !parts.isEmpty,
            parts.allSatisfy({ !$0.isEmpty && $0 != "." && $0 != ".." })
        else { return nil }
        let realDir = shareDirectoryURL.resolvingSymlinksInPath().standardizedFileURL
        let realBase = realDir.path.hasSuffix("/") ? realDir.path : realDir.path + "/"
        var cursor = realDir
        var allExist = true
        for part in parts {
            cursor = cursor.appendingPathComponent(String(part), isDirectory: false)
            var st = stat()
            if lstat(cursor.path, &st) == 0 {
                guard (st.st_mode & S_IFMT) != S_IFLNK else { return nil }
            } else {
                allExist = false
            }
        }
        if allExist {
            let realResolved = cursor.resolvingSymlinksInPath().standardizedFileURL
            guard realResolved.path.hasPrefix(realBase) else { return nil }
            return realResolved
        }
        guard cursor.path.hasPrefix(realBase) else { return nil }
        return cursor
    }

    static func loadAvatarData(for target: ShareTargetEntry, containerURL: URL?) -> Data? {
        guard let fileName = target.avatarFileName,
            let url = validatedAvatarURL(fileName: fileName, containerURL: containerURL),
            let values = try? url.resourceValues(forKeys: [.isSymbolicLinkKey, .isRegularFileKey, .fileSizeKey]),
            values.isSymbolicLink != true,
            values.isRegularFile == true,
            let fileSize = values.fileSize,
            fileSize > 0,
            fileSize <= maxThumbnailBytes,
            let data = try? Data(contentsOf: url),
            data.count <= maxThumbnailBytes,
            isValidThumbnailImage(data)
        else { return nil }
        return data
    }

    static func isValidThumbnailImage(_ data: Data) -> Bool {
        guard !data.isEmpty, data.count <= maxThumbnailBytes,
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

    static func loadAvatars(
        for targets: [ShareTargetEntry],
        containerURL: URL?
    ) -> [String: Data] {
        var result: [String: Data] = [:]
        for target in targets {
            if let data = loadAvatarData(for: target, containerURL: containerURL) {
                result[target.id] = data
            }
        }
        return result
    }
}

/// Pure metadata formatting helpers for preview cards, route chips, and etiquette tabs.
enum ShareExtensionFormatters {
    static func formatBytes(_ bytes: Int64) -> String {
        guard bytes > 0 else { return "0 KB" }
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = bytes >= 1_048_576 ? [.useMB] : [.useKB, .useBytes]
        formatter.countStyle = .file
        formatter.includesUnit = true
        return formatter.string(fromByteCount: bytes)
    }

    static func formatDuration(ms: Int64) -> String {
        let totalSeconds = max(0, Int((Double(ms) / 1000.0).rounded()))
        let minutes = totalSeconds / 60
        let seconds = totalSeconds % 60
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func extractHost(from raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let components = URLComponents(string: trimmed),
            let host = components.host?.lowercased(),
            !host.isEmpty
        else { return "Link" }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }

    static func truncatedQuote(_ raw: String, maxCharacters: Int = 220) -> String {
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count > maxCharacters else { return clean }
        return String(clean.prefix(maxCharacters)).trimmingCharacters(in: .whitespacesAndNewlines) + "…"
    }

    static func fileExtensionLabel(filename: String, mimeType: String) -> String {
        let ext = (filename as NSString).pathExtension.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if ext == "VIPIHISTORY" { return "BACKUP" }
        if ext == "VIPIAVATARPACK" { return "AVATARS" }
        if !ext.isEmpty && ext.count <= 8 { return ext }
        if mimeType == "application/pdf" { return "PDF" }
        if mimeType == "application/zip" { return "ZIP" }
        return "FILE"
    }

    static func fileSymbol(filename: String, mimeType: String, kind: SharePayloadKind) -> String {
        let lower = filename.lowercased()
        if kind == .historyBackup || lower.hasSuffix(".vipihistory") { return "lock.doc.fill" }
        if kind == .avatarPack || lower.hasSuffix(".vipiavatarpack") { return "person.crop.rectangle.stack.fill" }
        if mimeType == "application/pdf" || lower.hasSuffix(".pdf") { return "doc.richtext.fill" }
        if lower.hasSuffix(".xlsx") || lower.hasSuffix(".csv") || lower.hasSuffix(".ods") {
            return "tablecells.fill"
        }
        if lower.hasSuffix(".pptx") || lower.hasSuffix(".key") || lower.hasSuffix(".odp") {
            return "rectangle.on.rectangle.angled"
        }
        if mimeType == "application/zip" || lower.hasSuffix(".zip") { return "archivebox.fill" }
        if lower.hasSuffix(".txt") || lower.hasSuffix(".md") || lower.hasSuffix(".docx") || lower.hasSuffix(".doc") {
            return "doc.text.fill"
        }
        return "doc.fill"
    }

    static func destinationTitle(_ destination: ShareRouteDestination) -> String {
        switch destination {
        case .immersionBrowser: String(localized: "Browser")
        case .translateGrammar: String(localized: "Translate")
        case .ocrPhoto: String(localized: "Read text")
        case .chatMedia: String(localized: "Send media")
        case .voiceMessage: String(localized: "Voice note")
        case .customSoundCandidate: String(localized: "Use sound")
        case .wayfind: String(localized: "Wayfind")
        case .encryptedFile: String(localized: "Encrypted file")
        case .importHistory: String(localized: "Import backup")
        case .importAvatarPack: String(localized: "Avatar pack")
        }
    }

    static func destinationSymbol(_ destination: ShareRouteDestination) -> String {
        switch destination {
        case .immersionBrowser: "safari.fill"
        case .translateGrammar: "text.book.closed.fill"
        case .ocrPhoto: "text.viewfinder"
        case .chatMedia: "photo.fill"
        case .voiceMessage: "waveform"
        case .customSoundCandidate: "bell.badge.fill"
        case .wayfind: "location.fill"
        case .encryptedFile: "lock.doc.fill"
        case .importHistory: "arrow.down.doc.fill"
        case .importAvatarPack: "person.crop.circle.badge.plus"
        }
    }

    static func normalizedTargetDisplayName(_ raw: String, isMe: Bool) -> String {
        let trimmed = ShareExtensionPalette.stripControlAndBidi(raw)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || (isMe && trimmed.caseInsensitiveCompare("me") == .orderedSame) {
            return String(localized: "You")
        }
        return trimmed
    }

    static func ctaLabel(destination: ShareRouteDestination?, target: ShareTargetEntry) -> String {
        let name = normalizedTargetDisplayName(target.displayName, isMe: target.isMe)
        switch destination {
        case .immersionBrowser: return String(localized: "Open in Vipi Browser")
        case .translateGrammar:
            return target.isMe
                ? String(localized: "Translate in Vipi")
                : String(localized: "Share to \(name)")
        case .ocrPhoto: return String(localized: "Read text in Vipi")
        case .customSoundCandidate: return String(localized: "Use as sound in Vipi")
        case .wayfind: return String(localized: "Open in Wayfind")
        case .importHistory: return String(localized: "Import backup")
        case .importAvatarPack: return String(localized: "Import avatar pack")
        case .chatMedia, .voiceMessage, .encryptedFile, .none:
            return String(localized: "Send to \(name)")
        }
    }

    static func ctaSymbol(destination: ShareRouteDestination?) -> String {
        switch destination {
        case .immersionBrowser: "safari.fill"
        case .translateGrammar: "text.book.closed.fill"
        case .ocrPhoto: "text.viewfinder"
        case .customSoundCandidate: "bell.badge.fill"
        case .wayfind: "location.fill"
        case .importHistory: "arrow.down.doc.fill"
        case .importAvatarPack: "person.crop.circle.badge.plus"
        case .chatMedia, .voiceMessage, .encryptedFile, .none: "paperplane.fill"
        }
    }

    static func etiquetteTitle(_ mode: ShareEtiquetteMode) -> String {
        switch mode {
        case .sendNow: String(localized: "Send now")
        case .sendQuietly: String(localized: "Quietly")
        case .nextOpenWindow: String(localized: "Next open")
        }
    }

    static func etiquetteSymbol(_ mode: ShareEtiquetteMode) -> String {
        switch mode {
        case .sendNow: "paperplane.fill"
        case .sendQuietly: "moon.fill"
        case .nextOpenWindow: "clock.fill"
        }
    }
}

/// Circular avatar for contacts, warm plum badge for `"You"`, and rounded-square group badge.
struct ShareExtensionAvatarView: View {
    let target: ShareTargetEntry
    let imageData: Data?
    var size: CGFloat = 42
    var isSelected: Bool = false

    private var uiImage: UIImage? {
        guard let imageData else { return nil }
        return UIImage(data: imageData)
    }

    private var baseColor: Color {
        ShareExtensionPalette.monogramColor(for: target.id, isMe: target.isMe)
    }

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            framedAvatar
            if target.isGroup {
                miniBadge(symbol: "person.2.fill", fill: ShareExtensionPalette.accent)
            } else if target.isMe {
                miniBadge(symbol: "bookmark.fill", fill: ShareExtensionPalette.accent)
            }
        }
        .accessibilityHidden(true)
    }

    private var borderColor: Color {
        isSelected ? ShareExtensionPalette.accent : Color.white.opacity(0.22)
    }

    private var borderWidth: CGFloat { isSelected ? 2 : 0.75 }

    @ViewBuilder private var framedAvatar: some View {
        if target.isGroup {
            let shape = RoundedRectangle(cornerRadius: size * 0.34, style: .continuous)
            avatarCore
                .frame(width: size, height: size)
                .clipShape(shape)
                .overlay(shape.strokeBorder(borderColor, lineWidth: borderWidth))
        } else {
            avatarCore
                .frame(width: size, height: size)
                .clipShape(Circle())
                .overlay(Circle().strokeBorder(borderColor, lineWidth: borderWidth))
        }
    }

    @ViewBuilder private var avatarCore: some View {
        if let uiImage {
            Image(uiImage: uiImage)
                .resizable()
                .scaledToFill()
        } else {
            ZStack {
                LinearGradient(
                    colors: [baseColor.opacity(0.86), baseColor],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                RadialGradient(
                    colors: [Color.white.opacity(0.22), Color.clear],
                    center: UnitPoint(x: 0.30, y: 0.25),
                    startRadius: 0,
                    endRadius: size * 0.72
                )
                let label = ShareExtensionPalette.initials(
                    from: target.displayName,
                    isGroup: target.isGroup,
                    isMe: target.isMe
                )
                Text(verbatim: label)
                    .font(.system(size: size * (label.count >= 2 ? 0.36 : 0.44), weight: .semibold, design: .rounded))
                    .foregroundStyle(ShareExtensionPalette.badgeInk)
                    .minimumScaleFactor(0.7)
            }
        }
    }

    private func miniBadge(symbol: String, fill: Color) -> some View {
        let badgeSize = max(16, size * 0.40)
        return Image(systemName: symbol)
            .font(.system(size: badgeSize * 0.54, weight: .bold))
            .foregroundStyle(ShareExtensionPalette.onAccent)
            .frame(width: badgeSize, height: badgeSize)
            .background(fill, in: Circle())
            .overlay(Circle().strokeBorder(ShareExtensionPalette.surface, lineWidth: 1.5))
            .offset(x: 2, y: 2)
    }
}
