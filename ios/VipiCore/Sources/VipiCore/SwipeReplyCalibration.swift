import Foundation

/// Pure swipe-to-reply geometry and hysteresis calibration shared across chat views and unit tests.
public enum SwipeReplyCalibration: Sendable {
    public static let armThreshold: Double = 56
    public static let disarmThreshold: Double = 52
    public static let resistanceStart: Double = 44
    public static let resistanceFactor: Double = 0.35
    public static let maxTravel: Double = 76
    public static let horizontalDominanceRatio: Double = 1.8

    public struct Step: Equatable, Sendable {
        public let visualOffset: Double
        public let armed: Bool
        public let didArm: Bool
        public let progress: Double

        public init(visualOffset: Double, armed: Bool, didArm: Bool, progress: Double) {
            self.visualOffset = visualOffset
            self.armed = armed
            self.didArm = didArm
            self.progress = progress
        }
    }

    /// Unidirectional swipe-to-reply: both incoming and outgoing bubbles respond ONLY to
    /// leading-to-trailing drags (`logicalDx > 0`), freeing trailing-to-leading swipe-left
    /// cleanly for Chat <-> Plans <-> Media spatial paging.
    public static func validLogicalDrag(_ logicalDx: Double, outgoing: Bool) -> Double {
        _ = outgoing
        return max(0, logicalDx)
    }

    public static func dampedTranslation(_ rawLogicalDx: Double, outgoing: Bool) -> Double {
        let valid = validLogicalDrag(rawLogicalDx, outgoing: outgoing)
        let magnitude = abs(valid)
        guard magnitude > 0 else { return 0 }
        let damped =
            magnitude <= resistanceStart
            ? magnitude
            : resistanceStart + (magnitude - resistanceStart) * resistanceFactor
        return min(maxTravel, damped)
    }

    public static func nextArmedState(rawMagnitude: Double, currentlyArmed: Bool) -> Bool {
        if rawMagnitude >= armThreshold { return true }
        if currentlyArmed && rawMagnitude >= disarmThreshold { return true }
        return false
    }

    public static func evaluate(
        logicalDx: Double,
        logicalDy: Double = 0,
        outgoing: Bool,
        currentlyArmed: Bool
    ) -> Step {
        let validDx = validLogicalDrag(logicalDx, outgoing: outgoing)
        let rawMagnitude = abs(validDx)
        guard rawMagnitude > 0, abs(logicalDy) * horizontalDominanceRatio < rawMagnitude else {
            return Step(visualOffset: 0, armed: false, didArm: false, progress: 0)
        }
        let nextArmed = nextArmedState(rawMagnitude: rawMagnitude, currentlyArmed: currentlyArmed)
        let visual = dampedTranslation(validDx, outgoing: outgoing)
        let progress = min(1.0, rawMagnitude / armThreshold)
        return Step(
            visualOffset: visual,
            armed: nextArmed,
            didArm: nextArmed && !currentlyArmed,
            progress: progress
        )
    }

    public static func shouldTriggerOnEnd(
        logicalDx: Double,
        logicalDy: Double = 0,
        outgoing: Bool,
        currentlyArmed: Bool
    ) -> Bool {
        let validDx = validLogicalDrag(logicalDx, outgoing: outgoing)
        let rawMagnitude = abs(validDx)
        let horizontalDominant = abs(logicalDy) * horizontalDominanceRatio < rawMagnitude
        return (rawMagnitude >= armThreshold && horizontalDominant) || currentlyArmed
    }
}
