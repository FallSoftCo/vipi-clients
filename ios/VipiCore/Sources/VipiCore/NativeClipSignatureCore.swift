import Foundation

/// Pure cross-platform Wave 3 `voices.vipi.app` dialect-calibrated native-clip signature codec
/// and clean-room ONNX pronunciation pack lifecycle policy (`$0` marginal cost, zero NSE loading,
/// 60s idle session eviction, atomic erasure).
///
/// Mirrored 1:1 in Kotlin (`co.fallsoft.vipi.pronunciation.NativeClipSignatureCore`) and pinned
/// to canonical golden vectors in `qa/protocol/native-clip-signature-v1.json`.
public enum NativeClipSignatureCore: Sendable {
    public static let currentVersion = 1
    public static let maxSignatureBytes = 4096
    public static let maxPhones = 128
    public static let defaultIdleEvictionMs: Int64 = 60_000
    public static let defaultCalibrationTolerance = 2.2
    public static let consumesImmersionQuota = false

    public enum PhonationClass: String, Codable, Equatable, Sendable {
        case modal
        case creaky
        case breathy
    }

    public struct Signature: Codable, Equatable, Sendable {
        public let version: Int
        public let language: String
        public let dialect: String
        public let phraseKey: String
        public let ipaTokens: [String]
        public let phoneBaselineLogProbs: [Double]
        public let relativeDurationRatios: [Double]
        public let syllablePitchChao: [Double]
        public let phonationFlags: [PhonationClass]

        private enum CodingKeys: String, CodingKey {
            case version
            case language
            case dialect
            case phraseKey = "phrase_key"
            case ipaTokens = "ipa_tokens"
            case phoneBaselineLogProbs = "phone_baseline_log_probs"
            case relativeDurationRatios = "relative_duration_ratios"
            case syllablePitchChao = "syllable_pitch_chao"
            case phonationFlags = "phonation_flags"
        }

        public var hasCreakyPhonation: Bool { phonationFlags.contains(.creaky) }
        public var hasBreathyPhonation: Bool { phonationFlags.contains(.breathy) }

        public init?(
            version: Int = NativeClipSignatureCore.currentVersion,
            language: String,
            dialect: String,
            phraseKey: String,
            ipaTokens: [String],
            phoneBaselineLogProbs: [Double],
            relativeDurationRatios: [Double],
            syllablePitchChao: [Double],
            phonationFlags: [PhonationClass]
        ) {
            guard version == NativeClipSignatureCore.currentVersion else { return nil }
            guard let cleanLang = PeerLearningContext.normalizeLanguageCode(language),
                let cleanDialect = PeerLearningContext.normalizeLanguageCode(dialect)
            else { return nil }
            let cleanPhrase = phraseKey.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !cleanPhrase.isEmpty else { return nil }

            let count = ipaTokens.count
            guard (1...NativeClipSignatureCore.maxPhones).contains(count) else { return nil }
            guard ipaTokens.allSatisfy({ !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }) else {
                return nil
            }
            guard phoneBaselineLogProbs.count == count,
                relativeDurationRatios.count == count,
                phonationFlags.count == count
            else { return nil }
            guard phoneBaselineLogProbs.allSatisfy({ $0.isFinite && $0 <= 0.0 }) else { return nil }
            guard relativeDurationRatios.allSatisfy({ $0.isFinite && $0 > 0.0 && $0 <= 20.0 }) else {
                return nil
            }
            guard syllablePitchChao.allSatisfy({ $0.isFinite && $0 >= 0.5 && $0 <= 5.5 }) else {
                return nil
            }

            self.version = version
            self.language = cleanLang
            self.dialect = cleanDialect
            self.phraseKey = cleanPhrase
            self.ipaTokens = ipaTokens
            self.phoneBaselineLogProbs = phoneBaselineLogProbs
            self.relativeDurationRatios = relativeDurationRatios
            self.syllablePitchChao = syllablePitchChao
            self.phonationFlags = phonationFlags
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            let v = try c.decode(Int.self, forKey: .version)
            let lang = try c.decode(String.self, forKey: .language)
            let dialect = try c.decode(String.self, forKey: .dialect)
            let phrase = try c.decode(String.self, forKey: .phraseKey)
            let tokens = try c.decode([String].self, forKey: .ipaTokens)
            let baselines = try c.decode([Double].self, forKey: .phoneBaselineLogProbs)
            let ratios = try c.decode([Double].self, forKey: .relativeDurationRatios)
            let pitch = try c.decode([Double].self, forKey: .syllablePitchChao)
            let flags = try c.decode([PhonationClass].self, forKey: .phonationFlags)
            guard
                let valid = Signature(
                    version: v,
                    language: lang,
                    dialect: dialect,
                    phraseKey: phrase,
                    ipaTokens: tokens,
                    phoneBaselineLogProbs: baselines,
                    relativeDurationRatios: ratios,
                    syllablePitchChao: pitch,
                    phonationFlags: flags
                )
            else {
                throw DecodingError.dataCorrupted(
                    .init(codingPath: c.codingPath, debugDescription: "Invalid NativeClipSignature")
                )
            }
            self = valid
        }
    }

    public static func decodeValidated(jsonData: Data) -> Signature? {
        guard !jsonData.isEmpty, jsonData.count <= maxSignatureBytes else { return nil }
        return try? JSONDecoder().decode(Signature.self, from: jsonData)
    }

    /// Cross-speaker clip-calibrated margin: positive or zero means native-like within tolerance.
    public static func calibratedMargin(
        learnerLogProb: Double,
        nativeBaselineLogProb: Double,
        tolerance: Double = defaultCalibrationTolerance
    ) -> Double {
        (learnerLogProb - nativeBaselineLogProb) + tolerance
    }

    public static func passesCalibratedPhone(
        learnerLogProb: Double,
        nativeBaselineLogProb: Double,
        tolerance: Double = defaultCalibrationTolerance
    ) -> Bool {
        calibratedMargin(
            learnerLogProb: learnerLogProb,
            nativeBaselineLogProb: nativeBaselineLogProb,
            tolerance: tolerance
        ) >= 0.0
    }

    /// Strict lifecycle guard: never loads ONNX inside iOS NSE (`24 MB` limit) or unverified packs.
    public static func shouldAllowModelLoad(
        isNotificationServiceExtension: Bool,
        packInstalled: Bool,
        sha256Verified: Bool
    ) -> Bool {
        !isNotificationServiceExtension && packInstalled && sha256Verified
    }

    /// Idle session eviction guard (default 60s) to keep resident RAM low after practice closes.
    public static func shouldEvictIdleSession(
        lastUsedAtMs: Int64,
        nowMs: Int64,
        idleTimeoutMs: Int64 = defaultIdleEvictionMs
    ) -> Bool {
        guard nowMs >= lastUsedAtMs else { return false }
        return (nowMs - lastUsedAtMs) >= max(1, idleTimeoutMs)
    }
}
