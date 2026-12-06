import Foundation
import VipiCore

/// Unified local offline Romanized (`-Latn`) normalizer for iOS combining:
/// - `IndicXlitNormalizer` (MIT AI4Bharat IndicXlit INT8 CoreML + frequency lexicon) for Tier 1 Indic
/// - `SlavicGreekNormalizer` (pure beam-WFST + MIT FrequencyWords lexicon) for Tier 1 Slavic/Greek
/// - Strict Pedagogical Abstention (`nil`) for Tier 2/3/4 veto-only languages and OOV utterances.
final class RomanizedNormalizer: @unchecked Sendable {
    static let shared = RomanizedNormalizer(bundle: .main)

    private let bundle: Bundle
    private let indic: IndicXlitNormalizer
    private let lock = NSLock()
    private var slavicGreek: SlavicGreekNormalizer?

    init(bundle: Bundle = .main) {
        self.bundle = bundle
        self.indic = IndicXlitNormalizer(bundle: bundle)
    }

    private func slavicGreekNormalizer() -> SlavicGreekNormalizer? {
        lock.lock()
        defer { lock.unlock() }
        if let existing = slavicGreek { return existing }
        guard let url = bundle.url(forResource: "slavic-greek-lexicon.tsv", withExtension: "gz"),
            let data = try? Data(contentsOf: url),
            let loaded = SlavicGreekNormalizer.load(gzipData: data, attestedLoanwords: indic.attestedLoanwords())
        else { return nil }
        slavicGreek = loaded
        return loaded
    }

    func normalize(_ text: String, assessment: RomanizedAssessment) -> NormalizationResult? {
        switch assessment.tier {
        case .vetoOnly:
            return nil
        case .tier1Indic:
            return indic.normalizeSentence(text, language: assessment.language)
        case .tier1Slavic, .tier1Greek:
            return slavicGreekNormalizer()?.normalizeSentence(text, language: assessment.language)
        }
    }

    func isPolysemous(language: String, nativeForm: String) -> Bool {
        indic.isPolysemous(language: language, nativeForm: nativeForm)
    }
}
