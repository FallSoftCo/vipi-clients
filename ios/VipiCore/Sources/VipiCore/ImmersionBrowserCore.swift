import Foundation

/// Live DOM immersion mode sent to `vipi-immersion-dom.js`.
/// By hybrid ship policy, live WKWebView DOMs never run Deep mode directly;
/// only `.off` and `.shallow` are representable on the live WebView bridge.
public enum BrowserDomMode: String, Sendable, Codable, Equatable {
    case off
    case shallow

    /// Coerces any wire mode string into a safe live DOM mode.
    /// Live pages never execute full-DOM `"deep"` mutations; `"deep"` clamps to `.shallow`.
    public static func coercedLiveMode(from raw: String?) -> BrowserDomMode {
        switch raw?.lowercased() {
        case "shallow", "deep":
            return .shallow
        default:
            return .off
        }
    }
}

/// User-facing 3-state Hybrid In-App Immersion Browser mode.
/// - `.off`: Original webpage in WKWebView.
/// - `.shallow`: Safe in-place Shallow word immersion in WKWebView (`skipButtons`, `skipNavChrome`).
/// - `.reader`: Extracted Native Reader View with progressive on-device Deep translation.
public enum BrowserImmersionMode: String, Sendable, Codable, CaseIterable, Equatable {
    case off
    case shallow
    case reader

    /// Live WKWebView DOM mode corresponding to this user mode.
    /// `.reader` renders natively above the WebView and keeps live DOM mutation `.off`.
    public var liveDomMode: BrowserDomMode {
        switch self {
        case .shallow: return .shallow
        case .off, .reader: return .off
        }
    }

    public func next() -> BrowserImmersionMode {
        switch self {
        case .off: return .shallow
        case .shallow: return .reader
        case .reader: return .off
        }
    }
}

public struct BrowserSegment: Sendable, Codable, Equatable {
    public let id: String
    public let text: String
    public let kind: String

    public init(id: String, text: String, kind: String = "textNode") {
        self.id = id
        self.text = text
        self.kind = kind
    }
}

public struct BrowserHighlightSpan: Sendable, Codable, Equatable {
    public let start: Int
    public let end: Int

    public init(start: Int, end: Int) {
        self.start = start
        self.end = end
    }
}

public struct BrowserTranslatedSegment: Sendable, Codable, Equatable {
    public let id: String
    public let originalText: String
    public let immersedText: String
    public let highlights: [BrowserHighlightSpan]

    public init(
        id: String,
        originalText: String,
        immersedText: String,
        highlights: [BrowserHighlightSpan] = []
    ) {
        self.id = id
        self.originalText = originalText
        self.immersedText = immersedText
        self.highlights = highlights
    }
}

public struct BrowserPaletteColors: Sendable, Codable, Equatable {
    public let practiceFill: String
    public let practiceInk: String
    public let highlightBorder: String

    public init(practiceFill: String, practiceInk: String, highlightBorder: String) {
        self.practiceFill = practiceFill
        self.practiceInk = practiceInk
        self.highlightBorder = highlightBorder
    }
}

public enum BrowserReaderBlockKind: String, Sendable, Codable, Equatable {
    case heading
    case paragraph
    case quote
    case listItem

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        let raw = (try? container.decode(String.self)) ?? "paragraph"
        self = BrowserReaderBlockKind(rawValue: raw) ?? .paragraph
    }
}

public struct BrowserReaderParagraph: Sendable, Codable, Equatable, Identifiable {
    public let id: String
    public let kind: BrowserReaderBlockKind
    public let text: String

    public init(id: String, kind: BrowserReaderBlockKind = .paragraph, text: String) {
        self.id = id
        self.kind = kind
        self.text = text
    }
}

public struct BrowserReaderArticle: Sendable, Equatable {
    public let requestId: String
    public let title: String
    public let byline: String
    public let siteName: String
    public let url: String
    public let isReaderable: Bool
    public let paragraphs: [BrowserReaderParagraph]

    public init(
        requestId: String,
        title: String,
        byline: String,
        siteName: String,
        url: String,
        isReaderable: Bool,
        paragraphs: [BrowserReaderParagraph]
    ) {
        self.requestId = requestId
        self.title = title
        self.byline = byline
        self.siteName = siteName
        self.url = url
        self.isReaderable = isReaderable
        self.paragraphs = paragraphs
    }

    public var canPresentReader: Bool {
        isReaderable && !paragraphs.isEmpty
    }
}

public enum BrowserReaderFallbackReason: Sendable, Equatable {
    case notReaderable
    case emptyContent
}

public enum BrowserReaderResolution: Sendable, Equatable {
    case showReader(BrowserReaderArticle)
    case fallbackToShallow(reason: BrowserReaderFallbackReason)
}

public enum ImmersionBrowserPolicy {
    public static let defaultSpeechMaxChars = 1500

    public static func liveWebViewMode(for mode: BrowserImmersionMode) -> BrowserDomMode {
        mode.liveDomMode
    }

    public static func resolveReaderArticle(_ article: BrowserReaderArticle) -> BrowserReaderResolution {
        guard article.isReaderable else {
            return .fallbackToShallow(reason: .notReaderable)
        }
        guard !article.paragraphs.isEmpty else {
            return .fallbackToShallow(reason: .emptyContent)
        }
        return .showReader(article)
    }

    /// Assembles bounded speech text for the Native Reader View starting from the first visible paragraph
    /// (or title + opening paragraphs when at the top of the article).
    public static func readerSpeechText(
        article: BrowserReaderArticle,
        translatedTitle: String?,
        translations: [String: String],
        visibleParagraphIDs: Set<String> = [],
        revealingOriginal: Bool = false,
        maxChars: Int = defaultSpeechMaxChars
    ) -> String {
        guard maxChars > 0 else { return "" }
        let startIndex: Int
        if !visibleParagraphIDs.isEmpty,
            let firstVisible = article.paragraphs.firstIndex(where: { visibleParagraphIDs.contains($0.id) })
        {
            startIndex = firstVisible
        } else {
            startIndex = 0
        }

        var pieces: [String] = []
        if startIndex == 0 {
            let rawTitle = revealingOriginal ? article.title : (translatedTitle ?? article.title)
            let trimmedTitle = rawTitle.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmedTitle.isEmpty {
                pieces.append(trimmedTitle)
            }
        }

        for paragraph in article.paragraphs[startIndex...] {
            let candidate = revealingOriginal ? paragraph.text : (translations[paragraph.id] ?? paragraph.text)
            let trimmed = candidate.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { continue }
            pieces.append(trimmed)
        }

        guard !pieces.isEmpty else { return "" }
        let joined = pieces.joined(separator: "\n\n")
        if joined.count <= maxChars {
            return joined
        }
        let clipped = String(joined.prefix(maxChars))
        if let lastSpace = clipped.lastIndex(where: { $0.isWhitespace }),
            clipped.distance(from: clipped.startIndex, to: lastSpace) > maxChars / 2
        {
            return String(clipped[..<lastSpace]).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return clipped.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

public enum ImmersionBrowserUrlPolicy {
    private static let blockedSuffixes = [
        ".localhost", ".local", ".localdomain", ".internal", ".corp", ".home", ".lan", ".test", ".onion", ".arpa"
    ]

    public static func isAllowedHttpsUrl(_ rawUrl: String) -> Bool {
        isAllowedUrl(rawUrl, allowHttp: false)
    }

    public static func isAllowedExternalWebUrl(_ rawUrl: String) -> Bool {
        isAllowedUrl(rawUrl, allowHttp: true)
    }

    private static func isAllowedUrl(_ rawUrl: String, allowHttp: Bool) -> Bool {
        guard !rawUrl.isEmpty, rawUrl.utf8.count <= 2048,
            let components = URLComponents(string: rawUrl),
            let scheme = components.scheme?.lowercased()
        else { return false }
        let allowedPort: Int
        if scheme == "https" {
            allowedPort = 443
        } else if allowHttp && scheme == "http" {
            allowedPort = 80
        } else {
            return false
        }
        guard components.percentEncodedUser == nil, components.percentEncodedPassword == nil,
            components.port == nil || components.port == allowedPort,
            let rawHost = components.percentEncodedHost?.lowercased(),
            !rawHost.isEmpty,
            rawHost.utf8.allSatisfy({ ($0 >= 48 && $0 <= 57) || ($0 >= 97 && $0 <= 122) || $0 == 45 || $0 == 46 }),
            rawHost.contains("."), !rawHost.hasPrefix("."), !rawHost.hasSuffix("."),
            rawHost != "localhost",
            !blockedSuffixes.contains(where: { rawHost.hasSuffix($0) })
        else { return false }

        let parts = rawHost.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.allSatisfy({ !$0.isEmpty && !$0.hasPrefix("-") && !$0.hasSuffix("-") }) else { return false }
        // Reject non-canonical numeric/octal/hex/short IPv4 host forms (e.g. 0177.0.0.1, 0x7f.0.0.1, 127.1).
        if (1...4).contains(parts.count), parts.allSatisfy({ isIPv4NumericLabel($0) }) {
            guard parts.count == 4,
                parts.allSatisfy({ label in
                    !label.isEmpty && label.allSatisfy(\.isASCII) && label.allSatisfy(\.isNumber)
                        && (label.count == 1 || !label.hasPrefix("0"))
                })
            else { return false }
            let octets = parts.compactMap { Int($0) }
            guard octets.count == 4, octets.allSatisfy({ (0...255).contains($0) }) else { return false }
            let a = octets[0]
            let b = octets[1]
            let c = octets[2]
            let blockedIp =
                a == 0 || a == 10 || a == 127 || a >= 224
                || (a == 100 && (64...127).contains(b))
                || (a == 169 && b == 254)
                || (a == 172 && (16...31).contains(b))
                || (a == 192 && (b == 0 || b == 168 || (b == 88 && c == 99)))
                || (a == 198 && ((18...19).contains(b) || (b == 51 && c == 100)))
                || (a == 203 && b == 0 && c == 113)
            if blockedIp { return false }
        }
        return true
    }

    private static func isIPv4NumericLabel(_ label: Substring) -> Bool {
        guard !label.isEmpty else { return false }
        if label.hasPrefix("0x") {
            let hex = label.dropFirst(2)
            return !hex.isEmpty && hex.allSatisfy(\.isHexDigit)
        }
        return label.allSatisfy { $0.isASCII && $0.isNumber }
    }

    public static func displayHost(_ rawUrl: String) -> String {
        guard let host = URL(string: rawUrl)?.host else { return "" }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }
}

public enum BrowserBridgeInbound: Sendable, Equatable {
    case ready(mode: BrowserDomMode, discoveredNodes: Int, cspStyleBlocked: Bool)
    case translateBatch(
        batchId: String,
        mode: BrowserDomMode,
        sourceLanguage: String,
        targetLanguage: String,
        segments: [BrowserSegment]
    )
    case speechText(requestId: String, text: String, segmentCount: Int)
    case revealChanged(revealed: Bool, source: String)
    case readerArticle(BrowserReaderArticle)
}

public enum ImmersionBrowserBridgeCodec {
    private struct Envelope: Decodable {
        let type: String
        let mode: String?
        let discoveredNodes: Int?
        let cspStyleBlocked: Bool?
        let batchId: String?
        let sourceLanguage: String?
        let targetLanguage: String?
        let segments: [BrowserSegment]?
        let requestId: String?
        let text: String?
        let segmentCount: Int?
        let revealed: Bool?
        let source: String?
        let title: String?
        let byline: String?
        let siteName: String?
        let url: String?
        let isReaderable: Bool?
        let paragraphs: [BrowserReaderParagraph]?
    }

    private struct ConfigPayload: Encodable {
        let mode: String
        let sourceLanguage: String
        let targetLanguage: String
        let mutationStrategy: String
        let skipButtons: Bool
        let skipNavChrome: Bool
        let palette: BrowserPaletteColors
    }

    private struct InitPayload: Encodable {
        let type: String
        let config: ConfigPayload
    }

    private struct SetModePayload: Encodable {
        let type: String
        let mode: String
        let config: ConfigPayload
    }

    private struct TranslationsPayload: Encodable {
        let type: String
        let batchId: String
        let mode: String
        let results: [BrowserTranslatedSegment]
    }

    private struct RequestIDPayload: Encodable {
        let type: String
        let requestId: String
    }

    private struct DestroyPayload: Encodable {
        let type: String
    }

    public static let maxInboundPayloadBytes = 256_000
    public static let maxBatchSegments = 64
    public static let maxSegmentCharacters = 4_000
    public static let maxReaderParagraphs = 150

    public static func decodeInbound(_ json: String) -> BrowserBridgeInbound? {
        guard json.utf8.count <= maxInboundPayloadBytes,
            let data = json.data(using: .utf8),
            let envelope = try? JSONDecoder().decode(Envelope.self, from: data)
        else { return nil }
        switch envelope.type {
        case "ready":
            return .ready(
                mode: BrowserDomMode.coercedLiveMode(from: envelope.mode),
                discoveredNodes: envelope.discoveredNodes ?? 0,
                cspStyleBlocked: envelope.cspStyleBlocked ?? false)
        case "translateBatch":
            guard let batchId = envelope.batchId, !batchId.isEmpty,
                let segments = envelope.segments,
                segments.count <= maxBatchSegments
            else { return nil }
            let nonBlank = segments.filter {
                !$0.id.isEmpty
                    && $0.text.count <= maxSegmentCharacters
                    && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            }
            return .translateBatch(
                batchId: batchId,
                mode: BrowserDomMode.coercedLiveMode(from: envelope.mode),
                sourceLanguage: envelope.sourceLanguage ?? "",
                targetLanguage: envelope.targetLanguage ?? "",
                segments: nonBlank)
        case "speechText":
            return .speechText(
                requestId: envelope.requestId ?? "",
                text: envelope.text ?? "",
                segmentCount: envelope.segmentCount ?? 0)
        case "revealChanged":
            return .revealChanged(revealed: envelope.revealed ?? false, source: envelope.source ?? "api")
        case "readerArticle":
            let rawParagraphs = envelope.paragraphs ?? []
            guard rawParagraphs.count <= maxReaderParagraphs else { return nil }
            let validParagraphs = rawParagraphs.filter {
                !$0.id.isEmpty && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            }
            return .readerArticle(
                BrowserReaderArticle(
                    requestId: envelope.requestId ?? "",
                    title: (envelope.title ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                    byline: (envelope.byline ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                    siteName: (envelope.siteName ?? "").trimmingCharacters(in: .whitespacesAndNewlines),
                    url: envelope.url ?? "",
                    isReaderable: envelope.isReaderable ?? false,
                    paragraphs: validParagraphs))
        default:
            return nil
        }
    }

    public static func encodeInit(
        mode: BrowserImmersionMode,
        sourceLanguage: String,
        targetLanguage: String,
        palette: BrowserPaletteColors
    ) -> String? {
        let liveMode = ImmersionBrowserPolicy.liveWebViewMode(for: mode)
        let payload = InitPayload(
            type: "init",
            config: ConfigPayload(
                mode: liveMode.rawValue,
                sourceLanguage: sourceLanguage,
                targetLanguage: targetLanguage,
                mutationStrategy: "inplace-text",
                skipButtons: true,
                skipNavChrome: true,
                palette: palette))
        return encodeJson(payload)
    }

    public static func encodeSetMode(
        mode: BrowserImmersionMode,
        sourceLanguage: String,
        targetLanguage: String,
        palette: BrowserPaletteColors
    ) -> String? {
        let liveMode = ImmersionBrowserPolicy.liveWebViewMode(for: mode)
        let payload = SetModePayload(
            type: "setMode",
            mode: liveMode.rawValue,
            config: ConfigPayload(
                mode: liveMode.rawValue,
                sourceLanguage: sourceLanguage,
                targetLanguage: targetLanguage,
                mutationStrategy: "inplace-text",
                skipButtons: true,
                skipNavChrome: true,
                palette: palette))
        return encodeJson(payload)
    }

    public static func encodeTranslations(
        batchId: String,
        mode: BrowserDomMode,
        results: [BrowserTranslatedSegment]
    ) -> String? {
        encodeJson(TranslationsPayload(type: "translations", batchId: batchId, mode: mode.rawValue, results: results))
    }

    public static func encodeSpeechRequest(requestId: String) -> String? {
        encodeJson(RequestIDPayload(type: "requestSpeechText", requestId: requestId))
    }

    public static func encodeExtractReader(requestId: String) -> String? {
        encodeJson(RequestIDPayload(type: "extractReader", requestId: requestId))
    }

    public static func encodeDestroy() -> String? {
        encodeJson(DestroyPayload(type: "destroy"))
    }

    private static func encodeJson<T: Encodable>(_ value: T) -> String? {
        guard let data = try? JSONEncoder().encode(value) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
