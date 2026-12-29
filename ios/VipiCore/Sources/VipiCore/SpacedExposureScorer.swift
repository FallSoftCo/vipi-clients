import Foundation

/// Pure spaced-repetition scorer and familiarity graduation policy for Shallow mode.
/// Peaks at 1, 3, and 7 days after encounter and graduates training-wheel highlights
/// and automatic reading guides once encounters reach `familiarityThreshold` (5).
public enum SpacedExposureScorer: Sendable {
    public static let familiarityThreshold = 5
    public static let productionMasteryThreshold = 3
    public static let reviewIntervalsDays: [Double] = [1.0, 3.0, 7.0]
    private static let intervalSigmasDays: [Double] = [0.45, 0.65, 1.0]
    private static let intervalWeights: [Double] = [1.0, 0.95, 0.90]
    private static let secondsPerDay = 86_400.0

    public enum ProductionStage: String, Codable, Equatable, Sendable {
        case learningReceptive = "learning_receptive"
        case readyToProduce = "ready_to_produce"
        case practicingProduction = "practicing_production"
        case activeMastered = "active_mastered"
    }

    public struct EncounterRecord: Codable, Equatable, Sendable {
        public let language: String
        public let lemma: String
        public let sourceLanguage: String?
        public let sourceLemma: String?
        public let count: Int
        public let firstSeenAt: TimeInterval
        public let lastSeenAt: TimeInterval
        public let producedCount: Int
        public let lastProducedAt: TimeInterval?

        public init(
            language: String,
            lemma: String,
            sourceLanguage: String? = nil,
            sourceLemma: String? = nil,
            count: Int,
            firstSeenAt: TimeInterval,
            lastSeenAt: TimeInterval,
            producedCount: Int = 0,
            lastProducedAt: TimeInterval? = nil
        ) {
            self.language = language
            self.lemma = lemma
            self.sourceLanguage = sourceLanguage
            self.sourceLemma = sourceLemma
            self.count = count
            self.firstSeenAt = firstSeenAt
            self.lastSeenAt = lastSeenAt
            self.producedCount = max(0, producedCount)
            self.lastProducedAt = lastProducedAt
        }

        private enum CodingKeys: String, CodingKey {
            case language, lemma, sourceLanguage, sourceLemma, count, firstSeenAt, lastSeenAt
            case producedCount, lastProducedAt
        }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            self.language = try c.decode(String.self, forKey: .language)
            self.lemma = try c.decode(String.self, forKey: .lemma)
            self.sourceLanguage = try c.decodeIfPresent(String.self, forKey: .sourceLanguage)
            self.sourceLemma = try c.decodeIfPresent(String.self, forKey: .sourceLemma)
            self.count = try c.decode(Int.self, forKey: .count)
            self.firstSeenAt = try c.decode(TimeInterval.self, forKey: .firstSeenAt)
            self.lastSeenAt = try c.decode(TimeInterval.self, forKey: .lastSeenAt)
            self.producedCount = max(0, try c.decodeIfPresent(Int.self, forKey: .producedCount) ?? 0)
            self.lastProducedAt = try c.decodeIfPresent(TimeInterval.self, forKey: .lastProducedAt)
        }
    }

    public static func productionStage(
        receptiveCount: Int,
        producedCount: Int
    ) -> ProductionStage {
        if producedCount >= productionMasteryThreshold {
            return .activeMastered
        }
        if producedCount > 0 {
            return .practicingProduction
        }
        if isFamiliar(count: receptiveCount) {
            return .readyToProduce
        }
        return .learningReceptive
    }

    public static func needsProductionNudge(
        receptiveCount: Int,
        producedCount: Int
    ) -> Bool {
        productionStage(receptiveCount: receptiveCount, producedCount: producedCount)
            == .readyToProduce
    }

    public static func isFamiliar(count: Int) -> Bool {
        count >= familiarityThreshold
    }

    public static func shouldSoftenHighlight(count: Int) -> Bool {
        isFamiliar(count: count)
    }

    public static func shouldGraduateReading(count: Int) -> Bool {
        isFamiliar(count: count)
    }

    /// Deterministic spaced-repetition boost peaking at 1 day, 3 days, and 7 days post-encounter.
    public static func spacedBoost(daysSinceEncounter: Double) -> Double {
        guard daysSinceEncounter.isFinite, daysSinceEncounter >= 0 else { return 0 }
        var best = 0.0
        for index in reviewIntervalsDays.indices {
            let delta = (daysSinceEncounter - reviewIntervalsDays[index]) / intervalSigmasDays[index]
            let candidate = intervalWeights[index] * exp(-(delta * delta))
            if candidate > best {
                best = candidate
            }
        }
        // Small immediate-recency floor for same-day photo/chat encounters (< 12h)
        // so fresh Photo Vision words still outrank cold random words without eclipsing 1/3/7d peaks.
        if daysSinceEncounter < 0.5 {
            let immediate = 0.18 * (1.0 - daysSinceEncounter / 0.5)
            best = max(best, immediate)
        }
        return best
    }

    public static func spacedBoost(
        lastSeenAt: TimeInterval?,
        now: TimeInterval,
        count: Int = 1
    ) -> Double {
        guard let lastSeenAt, count > 0, now >= lastSeenAt else { return 0 }
        let days = (now - lastSeenAt) / secondsPerDay
        let base = spacedBoost(daysSinceEncounter: days)
        // Once a word has graduated past the familiarity threshold, gently attenuate its
        // selection boost so newer vocabulary gets turns too.
        return isFamiliar(count: count) ? base * 0.25 : base
    }

    /// Reorders an already deterministically rotated candidate list by descending spaced boost,
    /// preserving the caller's exact relative order on ties or zero boosts.
    public static func prioritizedIndices<Token>(
        for tokens: [Token],
        key: (Token) -> String,
        isPreferred: (Token) -> Bool,
        spacedBoosts: [String: Double]
    ) -> [Int] {
        guard !tokens.isEmpty else { return [] }
        if spacedBoosts.isEmpty {
            return Array(tokens.indices)
        }
        func orderedGroup(_ indices: [Int]) -> [Int] {
            indices.enumerated()
                .sorted { lhs, rhs in
                    let leftBoost = max(0, spacedBoosts[key(tokens[lhs.element])] ?? 0)
                    let rightBoost = max(0, spacedBoosts[key(tokens[rhs.element])] ?? 0)
                    if abs(leftBoost - rightBoost) > 1e-6 {
                        return leftBoost > rightBoost
                    }
                    return lhs.offset < rhs.offset
                }
                .map(\.element)
        }
        let preferred = tokens.indices.filter { isPreferred(tokens[$0]) }
        let nonPreferred = tokens.indices.filter { !isPreferred(tokens[$0]) }
        return orderedGroup(preferred) + orderedGroup(nonPreferred)
    }
}
