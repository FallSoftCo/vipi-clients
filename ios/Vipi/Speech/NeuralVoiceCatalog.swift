import Foundation

/// Top-level manifest schema shared with Android (`data/speech/neural-voices.json`).
struct NeuralVoiceManifest: Codable, Equatable, Sendable {
    let version: Int
    let defaultBaseUrl: String
    let voices: [NeuralVoiceSpec]
}

/// Verified, commercially permissible Piper VITS neural ONNX voice specification pinned by SHA-256.
struct NeuralVoiceSpec: Codable, Equatable, Identifiable, Sendable {
    static let defaultBaseURLString = "https://huggingface.co/rhasspy/piper-voices/resolve/main/"

    let language: String
    let id: String
    let phonemeType: String
    let sampleRate: Int
    let speakerId: Int?
    let baseUrl: String?
    let onnxPath: String
    let onnxBytes: Int64
    let onnxSha256: String
    let configPath: String
    let configBytes: Int64
    let configSha256: String
    let license: String
    private var manifestBaseUrl: String

    private enum CodingKeys: String, CodingKey {
        case language
        case id
        case phonemeType
        case sampleRate
        case speakerId
        case baseUrl
        case onnxPath
        case onnxBytes
        case onnxSha256
        case configPath
        case configBytes
        case configSha256
        case license
    }

    init(
        language: String,
        id: String,
        phonemeType: String = "rule_ipa",
        sampleRate: Int,
        speakerId: Int? = nil,
        baseUrl: String? = nil,
        onnxPath: String,
        onnxBytes: Int64,
        onnxSha256: String,
        configPath: String,
        configBytes: Int64,
        configSha256: String,
        license: String,
        manifestBaseUrl: String = NeuralVoiceSpec.defaultBaseURLString
    ) {
        self.language = language
        self.id = id
        self.phonemeType = phonemeType
        self.sampleRate = sampleRate
        self.speakerId = speakerId
        self.baseUrl = baseUrl
        self.onnxPath = onnxPath
        self.onnxBytes = onnxBytes
        self.onnxSha256 = onnxSha256
        self.configPath = configPath
        self.configBytes = configBytes
        self.configSha256 = configSha256
        self.license = license
        self.manifestBaseUrl = manifestBaseUrl
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        language = try container.decode(String.self, forKey: .language)
        id = try container.decode(String.self, forKey: .id)
        phonemeType = try container.decode(String.self, forKey: .phonemeType)
            .trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        sampleRate = try container.decode(Int.self, forKey: .sampleRate)
        speakerId = try container.decodeIfPresent(Int.self, forKey: .speakerId)
        baseUrl = try container.decodeIfPresent(String.self, forKey: .baseUrl)
        onnxPath = try container.decode(String.self, forKey: .onnxPath)
        onnxBytes = try container.decode(Int64.self, forKey: .onnxBytes)
        onnxSha256 = try container.decode(String.self, forKey: .onnxSha256)
        configPath = try container.decode(String.self, forKey: .configPath)
        configBytes = try container.decode(Int64.self, forKey: .configBytes)
        configSha256 = try container.decode(String.self, forKey: .configSha256)
        license = try container.decode(String.self, forKey: .license)
        manifestBaseUrl = Self.defaultBaseURLString
    }

    func withManifestBaseUrl(_ value: String) -> NeuralVoiceSpec {
        var copy = self
        copy.manifestBaseUrl = value
        return copy
    }

    var effectiveBaseUrl: String {
        let candidate = baseUrl?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return candidate.isEmpty ? manifestBaseUrl : candidate
    }

    var onnxURL: URL? {
        Self.resolveHTTPSURL(base: effectiveBaseUrl, path: onnxPath)
    }

    var configURL: URL? {
        Self.resolveHTTPSURL(base: effectiveBaseUrl, path: configPath)
    }

    var totalBytes: Int64 {
        onnxBytes + configBytes
    }

    var approximateMegabytes: Int {
        max(1, Int((totalBytes + 500_000) / 1_000_000))
    }

    var verificationMarker: String {
        "\(onnxSha256.lowercased()):\(configSha256.lowercased())"
    }

    static func resolveHTTPSURL(base: String, path: String) -> URL? {
        let trimmedPath = path.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedPath.isEmpty else { return nil }
        let candidate: URL?
        if trimmedPath.lowercased().hasPrefix("https://") {
            candidate = URL(string: trimmedPath)
        } else if trimmedPath.contains("://") {
            return nil
        } else {
            let trimmedBase = base.trimmingCharacters(in: .whitespacesAndNewlines)
            guard trimmedBase.lowercased().hasPrefix("https://") else { return nil }
            let normalizedBase = trimmedBase.hasSuffix("/") ? trimmedBase : trimmedBase + "/"
            let relativePath = trimmedPath.hasPrefix("/") ? String(trimmedPath.dropFirst()) : trimmedPath
            candidate = URL(string: normalizedBase + relativePath)
        }
        guard let url = candidate,
            url.scheme?.lowercased() == "https",
            let host = url.host, !host.isEmpty
        else {
            return nil
        }
        return url
    }
}

/// Curated catalog of offline Piper VITS neural voices loaded from bundled `neural-voices.json`.
struct NeuralVoiceCatalog: Sendable {
    enum LoadError: Error, Equatable, Sendable {
        case unsupportedVersion(Int)
        case invalidBaseURL(String)
        case invalidVoiceEntry(String)
    }

    static let shared: NeuralVoiceCatalog = .loadBundled()

    let version: Int
    let defaultBaseUrl: String
    let all: [NeuralVoiceSpec]
    private let byLanguage: [String: NeuralVoiceSpec]

    init(version: Int = 1, defaultBaseUrl: String = NeuralVoiceSpec.defaultBaseURLString, voices: [NeuralVoiceSpec]) {
        self.version = version
        self.defaultBaseUrl = defaultBaseUrl
        let resolved = voices.map { $0.withManifestBaseUrl(defaultBaseUrl) }
        self.all = resolved
        var indexed: [String: NeuralVoiceSpec] = [:]
        indexed.reserveCapacity(resolved.count)
        for spec in resolved {
            let code = LocalLanguageCatalog.canonicalCode(spec.language)
            if indexed[code] == nil {
                indexed[code] = spec
            }
        }
        self.byLanguage = indexed
    }

    init(from data: Data) throws {
        let manifest = try JSONDecoder().decode(NeuralVoiceManifest.self, from: data)
        guard manifest.version == 1 else {
            throw LoadError.unsupportedVersion(manifest.version)
        }
        let base = manifest.defaultBaseUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard base.lowercased().hasPrefix("https://"), URL(string: base)?.host?.isEmpty == false else {
            throw LoadError.invalidBaseURL(manifest.defaultBaseUrl)
        }
        var validated: [NeuralVoiceSpec] = []
        validated.reserveCapacity(manifest.voices.count)
        for rawSpec in manifest.voices {
            let spec = rawSpec.withManifestBaseUrl(base)
            guard Self.isValidVoice(spec) else {
                throw LoadError.invalidVoiceEntry(spec.id)
            }
            validated.append(spec)
        }
        self.init(version: manifest.version, defaultBaseUrl: base, voices: validated)
    }

    static func load(from data: Data) throws -> NeuralVoiceCatalog {
        try NeuralVoiceCatalog(from: data)
    }

    static func loadBundled(from bundle: Bundle = .main) -> NeuralVoiceCatalog {
        let url =
            bundle.url(forResource: "neural-voices", withExtension: "json")
            ?? bundle.url(forResource: "neural-voices", withExtension: "json", subdirectory: "speech")
        guard let url,
            let data = try? Data(contentsOf: url),
            let catalog = try? NeuralVoiceCatalog(from: data)
        else {
            return NeuralVoiceCatalog(voices: [])
        }
        return catalog
    }

    func voice(for language: String) -> NeuralVoiceSpec? {
        byLanguage[LocalLanguageCatalog.canonicalCode(language)]
    }

    var availableLanguages: Set<String> {
        Set(byLanguage.keys)
    }

    static var all: [NeuralVoiceSpec] { shared.all }
    static func forLanguage(_ language: String) -> NeuralVoiceSpec? { shared.voice(for: language) }
    static var availableLanguages: Set<String> { shared.availableLanguages }

    private static func isValidVoice(_ spec: NeuralVoiceSpec) -> Bool {
        guard !spec.id.isEmpty,
            !spec.id.contains("/"),
            !spec.id.contains("\\"),
            !spec.id.contains(".."),
            !spec.id.unicodeScalars.contains("\0"),
            spec.sampleRate > 0,
            spec.onnxBytes > 0,
            spec.configBytes > 0,
            isValidSHA256Hex(spec.onnxSha256),
            isValidSHA256Hex(spec.configSha256),
            spec.onnxURL != nil,
            spec.configURL != nil
        else {
            return false
        }
        return true
    }

    private static func isValidSHA256Hex(_ value: String) -> Bool {
        guard value.count == 64 else { return false }
        return value.unicodeScalars.allSatisfy { scalar in
            (scalar >= "0" && scalar <= "9")
                || (scalar >= "a" && scalar <= "f")
                || (scalar >= "A" && scalar <= "F")
        }
    }
}
