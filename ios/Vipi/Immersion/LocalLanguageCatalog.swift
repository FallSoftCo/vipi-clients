import Foundation

extension LocalLanguageCatalog {
    @MainActor static func supportedPracticeTargets(source: String) async -> Set<String> {
        let voices = await LocalVoice.availableLanguageCodes()
        let candidates = additionalPractice.intersection(voices).subtracting([source])
        var supported: Set<String> = []
        for target in candidates {
            guard !Task.isCancelled else { return [] }
            let pair = TranslationPair(source: source, target: target)
            if SwahiliTranslation.supports(pair) {
                supported.insert(target)
            } else if await LocalTranslationCapability.resolve(pair).availability != .unsupported {
                supported.insert(target)
            }
        }
        return supported
    }
}
