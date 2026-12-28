import Foundation

/// Canonical constants shared with Android `:core` via `qa/protocol/share-target-vectors-v1.json`.
public enum ShareTargetPolicy {
    public static let maxFileBytes: Int64 = 32 * 1024 * 1024
    public static let maxItems: Int = 10
    public static let maxCustomSoundDurationMs: Int64 = 5_000
    public static let stagedShareTTLMillis: Int64 = 24 * 60 * 60 * 1000
    public static let maxFilenameLength: Int = 120
    public static let maxMagicHeaderBytes: Int = 512
    public static let chunkBytes: Int = 64 * 1024
    public static let shareAppGroupID: String = "group.co.fallsoft.vipi.share"
    public static let shareURLScheme: String = "co.fallsoft.vipi"
}

public enum SharePayloadKind: String, Codable, Sendable, CaseIterable {
    case url
    case text
    case image
    case video
    case audio
    case location
    case file
    case historyBackup = "history_backup"
    case avatarPack = "avatar_pack"

    public var isGuestRestricted: Bool {
        switch self {
        case .image, .video, .audio, .file, .historyBackup, .avatarPack: true
        case .url, .text, .location: false
        }
    }
}

public enum ShareRouteDestination: String, Codable, Sendable, CaseIterable {
    case immersionBrowser = "immersion_browser"
    case translateGrammar = "translate_grammar"
    case ocrPhoto = "ocr_photo"
    case chatMedia = "chat_media"
    case voiceMessage = "voice_message"
    case customSoundCandidate = "custom_sound_candidate"
    case wayfind
    case encryptedFile = "encrypted_file"
    case importHistory = "import_history"
    case importAvatarPack = "import_avatar_pack"
}

public enum ShareEtiquetteMode: String, Codable, Sendable, CaseIterable {
    case sendNow = "send_now"
    case sendQuietly = "send_quietly"
    case nextOpenWindow = "next_open_window"
}

public struct MagicByteInspection: Equatable, Sendable {
    public let sniffedMime: String?
    public let effectiveMime: String
    public let spoofedExtension: Bool
    public let rejected: Bool
    public let isExecutableOrActiveScript: Bool

    public init(
        sniffedMime: String?,
        effectiveMime: String,
        spoofedExtension: Bool,
        rejected: Bool,
        isExecutableOrActiveScript: Bool
    ) {
        self.sniffedMime = sniffedMime
        self.effectiveMime = effectiveMime
        self.spoofedExtension = spoofedExtension
        self.rejected = rejected
        self.isExecutableOrActiveScript = isExecutableOrActiveScript
    }
}

public struct ShareItemDescriptor: Codable, Equatable, Sendable {
    public let kind: SharePayloadKind
    public let mimeType: String
    public let filename: String
    public let sizeBytes: Int64
    public let durationMs: Int64?
    public let textOrURL: String?

    public init(
        kind: SharePayloadKind,
        mimeType: String = "application/octet-stream",
        filename: String = "attachment.bin",
        sizeBytes: Int64 = 0,
        durationMs: Int64? = nil,
        textOrURL: String? = nil
    ) {
        self.kind = kind
        self.mimeType = mimeType
        self.filename = filename
        self.sizeBytes = sizeBytes
        self.durationMs = durationMs
        self.textOrURL = textOrURL
    }
}

public struct ShareRoutingResult: Equatable, Sendable {
    public let primaryDestination: ShareRouteDestination?
    public let availableDestinations: [ShareRouteDestination]
    public let acceptedItems: [ShareItemDescriptor]
    public let truncatedCount: Int
    public let rejectedReason: String?
    public let guestAllowed: Bool
}

/// Sanitized Direct Share target descriptor (trusted contacts & Groups v2 only; zero history or keys).
public struct ShareTargetEntry: Codable, Equatable, Sendable, Identifiable {
    public let id: String
    public let displayName: String
    public let handle: String?
    public let isGroup: Bool
    public let isMe: Bool
    public let lastActivityMs: Int64
    public let avatarFileName: String?

    private enum CodingKeys: String, CodingKey {
        case id, displayName, handle, isGroup, isMe, lastActivityMs, avatarFileName
    }

    public init(
        id: String,
        displayName: String,
        handle: String?,
        isGroup: Bool,
        isMe: Bool = false,
        lastActivityMs: Int64 = 0,
        avatarFileName: String? = nil
    ) {
        self.id = id
        self.displayName = displayName
        self.handle = handle
        self.isGroup = isGroup
        self.isMe = isMe
        self.lastActivityMs = lastActivityMs
        self.avatarFileName = avatarFileName
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.id = try c.decode(String.self, forKey: .id)
        self.displayName = try c.decode(String.self, forKey: .displayName)
        self.handle = try c.decodeIfPresent(String.self, forKey: .handle)
        self.isGroup = try c.decode(Bool.self, forKey: .isGroup)
        self.isMe = try c.decodeIfPresent(Bool.self, forKey: .isMe) ?? false
        self.lastActivityMs = try c.decodeIfPresent(Int64.self, forKey: .lastActivityMs) ?? 0
        self.avatarFileName = try c.decodeIfPresent(String.self, forKey: .avatarFileName)
    }
}

public struct ShareTargetsSnapshot: Codable, Equatable, Sendable {
    public let version: Int
    public let isSignedIn: Bool
    public let isGuest: Bool
    public let updatedAtMs: Int64
    public let targets: [ShareTargetEntry]

    public init(
        version: Int = 1,
        isSignedIn: Bool,
        isGuest: Bool,
        updatedAtMs: Int64,
        targets: [ShareTargetEntry]
    ) {
        self.version = version
        self.isSignedIn = isSignedIn
        self.isGuest = isGuest
        self.updatedAtMs = updatedAtMs
        self.targets = targets
    }
}

public struct StagedShareItem: Codable, Equatable, Sendable {
    public let relativePath: String?
    public let descriptor: ShareItemDescriptor
    public let spoofedExtension: Bool

    public init(relativePath: String?, descriptor: ShareItemDescriptor, spoofedExtension: Bool = false) {
        self.relativePath = relativePath
        self.descriptor = descriptor
        self.spoofedExtension = spoofedExtension
    }
}

public struct StagedShareManifest: Codable, Equatable, Sendable, Identifiable {
    public let id: String
    public let createdAtMs: Int64
    public let selectedTargetID: String?
    public let etiquette: ShareEtiquetteMode
    public let destination: ShareRouteDestination?
    public let items: [StagedShareItem]
    public let truncatedCount: Int

    public init(
        id: String,
        createdAtMs: Int64,
        selectedTargetID: String?,
        etiquette: ShareEtiquetteMode = .sendNow,
        destination: ShareRouteDestination? = nil,
        items: [StagedShareItem],
        truncatedCount: Int = 0
    ) {
        self.id = id
        self.createdAtMs = createdAtMs
        self.selectedTargetID = selectedTargetID
        self.etiquette = etiquette
        self.destination = destination
        self.items = items
        self.truncatedCount = truncatedCount
    }
}

/// Pure Swift 6 filename sanitization, magic-byte validation, and Smart Destination routing.
public enum ShareTargetCore {
    private static let windowsReservedNames: Set<String> = [
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    ]

    private static let executableExtensions: Set<String> = [
        "exe", "dll", "bat", "cmd", "com", "msi", "ps1", "sh", "bash", "zsh",
        "apk", "dex", "so", "dylib", "app", "dmg", "pkg", "deb", "rpm", "jar",
        "class", "js", "mjs", "cjs", "vbs", "wsf", "hta", "scr", "pif", "cpl", "lnk",
        "html", "htm", "xhtml", "shtml", "svg", "svgz", "mht", "mhtml"
    ]

    private static let extensionToMime: [String: String] = [
        "pdf": "application/pdf",
        "png": "image/png",
        "jpg": "image/jpeg",
        "jpeg": "image/jpeg",
        "webp": "image/webp",
        "gif": "image/gif",
        "heic": "image/heic",
        "heif": "image/heif",
        "avif": "image/avif",
        "mp4": "video/mp4",
        "m4v": "video/mp4",
        "mov": "video/quicktime",
        "3gp": "video/3gpp",
        "3g2": "video/3gpp2",
        "3ga": "audio/3gpp",
        "ogg": "audio/ogg",
        "opus": "audio/ogg",
        "m4a": "audio/mp4",
        "mp3": "audio/mpeg",
        "wav": "audio/wav",
        "zip": "application/zip",
        "txt": "text/plain",
        "md": "text/plain",
        "csv": "text/plain",
        "vipihistory": "application/x-vipi-history",
        "vipiavatarpack": "application/x-vipi-avatar-pack"
    ]

    private static let zipContainerExtensions: Set<String> = [
        "zip", "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "vipiavatarpack"
    ]

    private static let illegalFilenameScalars: Set<Unicode.Scalar> = [
        "<", ">", ":", "\"", "|", "?", "*", "/", "\\"
    ]

    public static func validateFileSize(_ sizeBytes: Int64) -> Bool {
        sizeBytes >= 1 && sizeBytes <= ShareTargetPolicy.maxFileBytes
    }

    public static func isStagedShareExpired(
        createdAtMs: Int64,
        nowMs: Int64,
        ttlMs: Int64 = ShareTargetPolicy.stagedShareTTLMillis
    ) -> Bool {
        guard ttlMs > 0, nowMs > createdAtMs else { return false }
        return (nowMs - createdAtMs) > ttlMs
    }

    public static func isExecutableExtension(_ filename: String) -> Bool {
        guard let ext = splitStemAndExtension(filename).ext?.lowercased() else { return false }
        return executableExtensions.contains(ext)
    }

    public static func sanitizeFilename(_ raw: String, fallback: String = "attachment.bin") -> String {
        let normalized = stripControlAndBidi(raw.replacingOccurrences(of: "\\", with: "/"))
        let segments = normalized.split(separator: "/").map {
            $0.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        guard let lastSegment = segments.last(where: { !$0.isEmpty && $0 != "." && $0 != ".." }) else {
            return fallback
        }
        let lower = lastSegment.lowercased()
        if lower == ".vipihistory" { return "backup.vipihistory" }
        if lower == ".vipiavatarpack" { return "pack.vipiavatarpack" }
        let replaced = String(
            lastSegment.unicodeScalars.map { illegalFilenameScalars.contains($0) ? "_" : Character($0) }
        )
        let trimSet = CharacterSet(charactersIn: ". ")
        let cleaned = replaced.trimmingCharacters(in: trimSet)
        guard !cleaned.isEmpty else { return fallback }
        let parts = splitStemAndExtension(cleaned)
        let stem = windowsReservedNames.contains(parts.stem.uppercased()) ? "_\(parts.stem)" : parts.stem
        let extSuffix = parts.ext.map { ".\($0)" } ?? ""
        let maxStem = max(1, ShareTargetPolicy.maxFilenameLength - extSuffix.count)
        let truncatedStem = String(stem.prefix(maxStem)).trimmingCharacters(in: trimSet)
        guard !truncatedStem.isEmpty else { return fallback }
        return "\(truncatedStem)\(extSuffix)"
    }

    public static func inspectMagicBytes(
        header: Data,
        declaredFilename: String,
        declaredMime: String? = nil
    ) -> MagicByteInspection {
        let bytes = Array(header)
        let ext = splitStemAndExtension(declaredFilename).ext?.lowercased()
        let sniffed = sniffContainerMime(bytes: bytes, ext: ext)
        let activeMarkup = sniffed == "text/html" || sniffed == "image/svg+xml"
        let executableMagic =
            sniffed == "application/x-dosexec"
            || sniffed == "application/x-elf"
            || sniffed == "application/x-mach-binary"
            || sniffed == "application/x-shellscript"
            || sniffed == "application/vnd.android.dex"
            || sniffed == "application/wasm"
        let isDangerous = executableMagic || activeMarkup || isExecutableExtension(declaredFilename)
        let expectedMime = ext.flatMap { extensionToMime[$0] }
        let isZipContainerMatch =
            sniffed == "application/zip" && ext.map { zipContainerExtensions.contains($0) } == true
        let isHeifContainerMatch =
            (sniffed == "image/heic" || sniffed == "image/heif")
            && (ext == "heic" || ext == "heif")
        let spoofed =
            expectedMime != nil
            && sniffed != nil
            && expectedMime != sniffed
            && !isZipContainerMatch
            && !isHeifContainerMatch
        let effective = resolveEffectiveMime(
            sniffed: sniffed,
            expectedMime: expectedMime,
            declaredMime: declaredMime,
            ext: ext,
            isDangerous: isDangerous
        )
        return MagicByteInspection(
            sniffedMime: sniffed,
            effectiveMime: effective,
            spoofedExtension: spoofed,
            rejected: isDangerous,
            isExecutableOrActiveScript: isDangerous
        )
    }

    private static func resolveEffectiveMime(
        sniffed: String?,
        expectedMime: String?,
        declaredMime: String?,
        ext: String?,
        isDangerous: Bool
    ) -> String {
        if isDangerous { return "application/octet-stream" }
        if sniffed == "application/zip", let ext, zipContainerExtensions.contains(ext), ext != "zip" {
            if ext == "vipiavatarpack" { return "application/x-vipi-avatar-pack" }
            if let declaredMime, !declaredMime.isEmpty { return declaredMime }
            return "application/zip"
        }
        return sniffed ?? expectedMime ?? "application/octet-stream"
    }

    public static func classifyTextOrURL(_ raw: String) -> SharePayloadKind {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return .text }
        guard !trimmed.unicodeScalars.contains(where: { CharacterSet.whitespacesAndNewlines.contains($0) }) else {
            return .text
        }
        if trimmed.lowercased().hasPrefix("geo:") {
            return isGeoCoordinateURI(trimmed) ? .location : .text
        }
        guard ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(trimmed),
            let components = URLComponents(string: trimmed),
            let host = components.host?.lowercased(), !host.isEmpty
        else { return .text }
        let path = components.path.lowercased()
        return isMapHostOrPath(host: host, path: path) ? .location : .url
    }

    public static func routeShare(
        items: [ShareItemDescriptor],
        isGuest: Bool,
        isSignedIn: Bool
    ) -> ShareRoutingResult {
        guard isSignedIn else {
            return ShareRoutingResult(
                primaryDestination: nil, availableDestinations: [], acceptedItems: [],
                truncatedCount: 0, rejectedReason: "signed_out", guestAllowed: false)
        }
        guard !items.isEmpty else {
            return ShareRoutingResult(
                primaryDestination: nil, availableDestinations: [], acceptedItems: [],
                truncatedCount: 0, rejectedReason: "empty", guestAllowed: true)
        }
        let accepted = Array(items.prefix(ShareTargetPolicy.maxItems))
        let truncated = max(0, items.count - accepted.count)
        if isGuest && accepted.contains(where: { $0.kind.isGuestRestricted }) {
            return ShareRoutingResult(
                primaryDestination: nil, availableDestinations: [], acceptedItems: [],
                truncatedCount: truncated, rejectedReason: "guest_media_not_allowed", guestAllowed: false)
        }
        if accepted.contains(where: { $0.kind.isGuestRestricted && !validateFileSize($0.sizeBytes) }) {
            return ShareRoutingResult(
                primaryDestination: nil, availableDestinations: [], acceptedItems: [],
                truncatedCount: truncated, rejectedReason: "file_too_large", guestAllowed: true)
        }
        let destinations = resolveDestinations(accepted)
        return ShareRoutingResult(
            primaryDestination: destinations.first,
            availableDestinations: destinations,
            acceptedItems: accepted,
            truncatedCount: truncated,
            rejectedReason: nil,
            guestAllowed: true
        )
    }

    private static func resolveDestinations(_ items: [ShareItemDescriptor]) -> [ShareRouteDestination] {
        let kinds = Set(items.map(\.kind))
        if kinds == [.historyBackup] && items.count == 1 { return [.importHistory] }
        if kinds == [.avatarPack] && items.count == 1 { return [.importAvatarPack] }
        if kinds == [.location] { return [.wayfind] }
        if kinds == [.url] && items.count == 1 { return [.immersionBrowser, .translateGrammar] }
        if kinds == [.text] { return [.translateGrammar] }
        if kinds == [.image] { return [.ocrPhoto, .chatMedia] }
        if kinds == [.audio] && items.count == 1 {
            if let dur = items[0].durationMs, dur >= 1 && dur <= ShareTargetPolicy.maxCustomSoundDurationMs {
                return [.customSoundCandidate, .voiceMessage]
            }
            return [.voiceMessage]
        }
        if kinds == [.audio] { return [.voiceMessage] }
        if kinds == [.video] { return [.chatMedia] }
        return [.encryptedFile]
    }

    private static func stripControlAndBidi(_ input: String) -> String {
        String(
            input.unicodeScalars.filter { scalar in
                let v = scalar.value
                let isControl = v <= 0x1F || (v >= 0x7F && v <= 0x9F)
                let isBidi =
                    v == 0x200E || v == 0x200F
                    || (v >= 0x202A && v <= 0x202E)
                    || (v >= 0x2066 && v <= 0x2069)
                    || v == 0xFEFF
                return !isControl && !isBidi
            }
        )
    }

    private static func splitStemAndExtension(_ name: String) -> (stem: String, ext: String?) {
        guard let dot = name.lastIndex(of: "."), dot > name.startIndex else { return (name, nil) }
        let afterDot = name.index(after: dot)
        guard afterDot < name.endIndex else { return (name, nil) }
        let ext = String(name[afterDot...])
        let valid =
            ext.count >= 1 && ext.count <= 16
            && ext.unicodeScalars.allSatisfy {
                let v = $0.value
                return (v >= 0x30 && v <= 0x39) || (v >= 0x41 && v <= 0x5A) || (v >= 0x61 && v <= 0x7A)
            }
        return valid ? (String(name[..<dot]), ext) : (name, nil)
    }

    private static func isGeoCoordinateURI(_ raw: String) -> Bool {
        let dropScheme = String(raw.dropFirst(4))
        let body = dropScheme.split(separator: "?", maxSplits: 1)[0].split(separator: ";", maxSplits: 1)[0]
        let parts = body.split(separator: ",")
        guard parts.count >= 2, let lat = Double(parts[0]), let lon = Double(parts[1]) else { return false }
        return lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180
    }

    private static let googleMapTLDs: Set<String> = [
        "com", "co.jp", "co.uk", "co.kr", "co.in", "com.au", "com.br", "com.mx",
        "com.tw", "com.hk", "com.sg", "ca", "de", "fr", "es", "it", "nl", "se",
        "ch", "at", "be", "pl", "pt", "ie"
    ]

    private static func isGoogleMapDomain(_ host: String, prefix: String) -> Bool {
        guard host.hasPrefix(prefix) else { return false }
        let tld = String(host.dropFirst(prefix.count))
        return googleMapTLDs.contains(tld)
    }

    private static func hasPathSegmentPrefix(_ path: String, _ segment: String) -> Bool {
        path == "/\(segment)" || path.hasPrefix("/\(segment)/")
    }

    private static func isMapHostOrPath(host: String, path: String) -> Bool {
        let cleanGoogleHost = host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
        return host == "maps.apple.com"
            || host == "maps.app.goo.gl"
            || isGoogleMapDomain(host, prefix: "maps.google.")
            || (isGoogleMapDomain(cleanGoogleHost, prefix: "google.") && hasPathSegmentPrefix(path, "maps"))
            || ((host == "goo.gl" || host == "www.goo.gl") && hasPathSegmentPrefix(path, "maps"))
            || host == "openstreetmap.org"
            || host == "www.openstreetmap.org"
            || host == "osm.org"
            || host == "www.osm.org"
            || ((host == "waze.com" || host == "www.waze.com" || host == "ul.waze.com")
                && hasPathSegmentPrefix(path, "ul"))
    }

    private static func sniffContainerMime(bytes: [UInt8], ext: String?) -> String? {
        guard !bytes.isEmpty else { return nil }
        if let active = sniffExecutableOrActive(bytes) { return active }
        if let media = sniffBinaryMedia(bytes) { return media }
        return ext == "vipihistory" ? "application/x-vipi-history" : nil
    }

    private static func sniffExecutableOrActive(_ bytes: [UInt8]) -> String? {
        if startsWith(bytes, [0x4D, 0x5A]) { return "application/x-dosexec" }
        if startsWith(bytes, [0x7F, 0x45, 0x4C, 0x46]) { return "application/x-elf" }
        if isMachO(bytes) { return "application/x-mach-binary" }
        if startsWith(bytes, [0x23, 0x21]) { return "application/x-shellscript" }
        if startsWith(bytes, [0x64, 0x65, 0x78, 0x0A]) { return "application/vnd.android.dex" }
        if startsWith(bytes, [0x00, 0x61, 0x73, 0x6D]) { return "application/wasm" }
        let window = Array(bytes.prefix(ShareTargetPolicy.maxMagicHeaderBytes))
        let ascii = stripLeadingBomAndComments(decodeMarkupWindow(window))
        if ascii.hasPrefix("<!doctype svg") || ascii.hasPrefix("<svg") {
            return "image/svg+xml"
        }
        if ascii.hasPrefix("<!doctype html")
            || ascii.hasPrefix("<html")
            || ascii.hasPrefix("<head")
            || ascii.hasPrefix("<body")
            || ascii.hasPrefix("<script")
            || ascii.hasPrefix("<iframe")
            || ascii.hasPrefix("<img")
        {
            return "text/html"
        }
        if ascii.hasPrefix("<?xml") && (ascii.contains("<svg") || ascii.contains("<!doctype svg")) {
            return "image/svg+xml"
        }
        if ascii.hasPrefix("<?xml")
            && (ascii.contains("<html")
                || ascii.contains("<!doctype html")
                || ascii.contains("<body")
                || ascii.contains("<script")
                || ascii.contains("<iframe"))
        {
            return "text/html"
        }
        return nil
    }

    private static func decodeMarkupWindow(_ window: [UInt8]) -> String {
        if startsWith(window, [0xEF, 0xBB, 0xBF]) {
            return String(decoding: window.dropFirst(3), as: UTF8.self)
        }
        if startsWith(window, [0xFF, 0xFE]) {
            let count = (window.count - 2) / 2
            guard count > 0 else { return "" }
            var units: [UInt16] = []
            units.reserveCapacity(count)
            for idx in 0..<count {
                let lo = UInt16(window[2 + idx * 2])
                let hi = UInt16(window[2 + idx * 2 + 1]) << 8
                units.append(lo | hi)
            }
            return String(decoding: units, as: UTF16.self)
        }
        if startsWith(window, [0xFE, 0xFF]) {
            let count = (window.count - 2) / 2
            guard count > 0 else { return "" }
            var units: [UInt16] = []
            units.reserveCapacity(count)
            for idx in 0..<count {
                let hi = UInt16(window[2 + idx * 2]) << 8
                let lo = UInt16(window[2 + idx * 2 + 1])
                units.append(hi | lo)
            }
            return String(decoding: units, as: UTF16.self)
        }
        return String(decoding: window, as: UTF8.self)
    }

    private static func stripLeadingBomAndComments(_ decoded: String) -> String {
        let bomAndWs = CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: "\u{FEFF}"))
        var rest = decoded.lowercased().trimmingCharacters(in: bomAndWs)
        while rest.hasPrefix("<!--") {
            let afterOpen = rest.index(rest.startIndex, offsetBy: 4)
            guard let endRange = rest.range(of: "-->", range: afterOpen..<rest.endIndex) else {
                break
            }
            rest = String(rest[endRange.upperBound...]).trimmingCharacters(in: bomAndWs)
        }
        return rest
    }

    private static func isMachO(_ bytes: [UInt8]) -> Bool {
        startsWith(bytes, [0xFE, 0xED, 0xFA, 0xCE])
            || startsWith(bytes, [0xFE, 0xED, 0xFA, 0xCF])
            || startsWith(bytes, [0xCE, 0xFA, 0xED, 0xFE])
            || startsWith(bytes, [0xCF, 0xFA, 0xED, 0xFE])
            || startsWith(bytes, [0xCA, 0xFE, 0xBA, 0xBE])
    }

    private static func sniffBinaryMedia(_ bytes: [UInt8]) -> String? {
        if startsWith(bytes, [0x25, 0x50, 0x44, 0x46, 0x2D]) { return "application/pdf" }
        if startsWith(bytes, [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) { return "image/png" }
        if startsWith(bytes, [0xFF, 0xD8, 0xFF]) { return "image/jpeg" }
        if matchesAt(bytes, 0, "RIFF") && matchesAt(bytes, 8, "WEBP") { return "image/webp" }
        if matchesAt(bytes, 0, "GIF87a") || matchesAt(bytes, 0, "GIF89a") { return "image/gif" }
        if matchesAt(bytes, 4, "ftyp") && bytes.count >= 12 { return sniffFtypBrand(bytes) }
        if matchesAt(bytes, 0, "OggS") { return "audio/ogg" }
        if matchesAt(bytes, 0, "ID3") || isMP3FrameSync(bytes) { return "audio/mpeg" }
        if matchesAt(bytes, 0, "RIFF") && matchesAt(bytes, 8, "WAVE") { return "audio/wav" }
        if startsWith(bytes, [0x50, 0x4B, 0x03, 0x04])
            || startsWith(bytes, [0x50, 0x4B, 0x05, 0x06])
            || startsWith(bytes, [0x50, 0x4B, 0x07, 0x08])
        {
            return "application/zip"
        }
        return nil
    }

    private static func sniffFtypBrand(_ bytes: [UInt8]) -> String {
        let brand = String(decoding: bytes[8..<12], as: UTF8.self)
        switch brand {
        case "heic", "heix", "hevc", "hevx": return "image/heic"
        case "mif1", "msf1": return "image/heif"
        case "avif", "avis": return "image/avif"
        case "qt  ": return "video/quicktime"
        case "M4A ", "M4B ", "M4P ", "mp4a": return "audio/mp4"
        case "3ga ": return "audio/3gpp"
        default:
            if brand.hasPrefix("3g2") { return "video/3gpp2" }
            if brand.hasPrefix("3g") { return "video/3gpp" }
            return "video/mp4"
        }
    }

    private static func isMP3FrameSync(_ bytes: [UInt8]) -> Bool {
        startsWith(bytes, [0xFF, 0xFB])
            || startsWith(bytes, [0xFF, 0xF3])
            || startsWith(bytes, [0xFF, 0xF2])
    }

    private static func startsWith(_ bytes: [UInt8], _ expected: [UInt8]) -> Bool {
        guard bytes.count >= expected.count else { return false }
        for index in expected.indices where bytes[index] != expected[index] { return false }
        return true
    }

    private static func matchesAt(_ bytes: [UInt8], _ offset: Int, _ ascii: String) -> Bool {
        let expected = Array(ascii.utf8)
        guard bytes.count >= offset + expected.count else { return false }
        for index in expected.indices where bytes[offset + index] != expected[index] { return false }
        return true
    }
}
