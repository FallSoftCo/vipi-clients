import Foundation

/// Pure repeat-tap speech cadence state machine.
/// Tapping the same message within `repeatWindowSeconds` toggles `1.0 -> 0.78 -> 1.0`;
/// tapping another message or letting the window expire resets cleanly to `1.0`.
public struct SpeechCadencePolicy: Sendable, Equatable {
    public static let normalRate: Double = 1.0
    public static let slowRate: Double = 0.78
    public static let repeatWindowSeconds: TimeInterval = 5.0

    public private(set) var lastMessageID: String?
    public private(set) var lastRate: Double = SpeechCadencePolicy.normalRate
    public private(set) var lastActivatedAt: TimeInterval?

    public init() {}

    public mutating func nextRate(for messageID: String, at timestamp: TimeInterval) -> Double {
        let rate: Double
        if lastMessageID == messageID,
            let previousTime = lastActivatedAt,
            timestamp >= previousTime,
            timestamp - previousTime <= Self.repeatWindowSeconds
        {
            rate = (lastRate == Self.slowRate) ? Self.normalRate : Self.slowRate
        } else {
            rate = Self.normalRate
        }
        lastMessageID = messageID
        lastRate = rate
        lastActivatedAt = timestamp
        return rate
    }

    /// Extends the repeat-tap window when playback completes without altering the current rate.
    public mutating func refreshWindow(for messageID: String, at timestamp: TimeInterval) {
        guard lastMessageID == messageID else { return }
        if let previousTime = lastActivatedAt, timestamp < previousTime { return }
        lastActivatedAt = timestamp
    }

    public mutating func reset() {
        lastMessageID = nil
        lastRate = Self.normalRate
        lastActivatedAt = nil
    }

    /// Scales a platform synthesizer default rate (such as `AVSpeechUtteranceDefaultSpeechRate`)
    /// cleanly within `[minRate, maxRate]`.
    public static func utteranceRate(
        for cadenceRate: Double,
        defaultRate: Float,
        minRate: Float,
        maxRate: Float
    ) -> Float {
        let lower = min(minRate, maxRate)
        let upper = max(minRate, maxRate)
        let scaled = defaultRate * Float(cadenceRate)
        return min(upper, max(lower, scaled))
    }
}
