import Foundation

/// Pure interactive drag-to-dismiss, scrim dimming, and gentle scale-down math
/// for the full-screen photo viewer, unified around the 110pt dismiss threshold.
public enum PhotoViewerDismissMath: Sendable {
    public static let dismissThreshold: Double = 110.0
    public static let predictedEndThreshold: Double = 260.0
    public static let minimumScrimOpacity: Double = 0.22
    public static let minimumScale: Double = 0.88

    public struct DragMetrics: Equatable, Sendable {
        public let progress: Double
        public let scrimOpacity: Double
        public let scale: Double
        public let pastDismissThreshold: Bool

        public init(
            progress: Double,
            scrimOpacity: Double,
            scale: Double,
            pastDismissThreshold: Bool
        ) {
            self.progress = progress
            self.scrimOpacity = scrimOpacity
            self.scale = scale
            self.pastDismissThreshold = pastDismissThreshold
        }
    }

    public static func dragMetrics(dragY: Double) -> DragMetrics {
        guard dragY.isFinite else {
            return DragMetrics(
                progress: 0,
                scrimOpacity: 1.0,
                scale: 1.0,
                pastDismissThreshold: false
            )
        }
        let distance = abs(dragY)
        let progress = min(1.0, max(0.0, distance / dismissThreshold))
        let scrimOpacity = 1.0 - (1.0 - minimumScrimOpacity) * progress
        let scale = 1.0 - (1.0 - minimumScale) * progress
        return DragMetrics(
            progress: progress,
            scrimOpacity: scrimOpacity,
            scale: scale,
            pastDismissThreshold: distance > dismissThreshold
        )
    }

    public static func shouldDismiss(translationY: Double, predictedEndY: Double) -> Bool {
        let validTranslation = translationY.isFinite ? abs(translationY) : 0
        let validPredicted = predictedEndY.isFinite ? abs(predictedEndY) : 0
        return validTranslation > dismissThreshold || validPredicted > predictedEndThreshold
    }
}

/// Pure slide-to-cancel and slide-up-to-lock drag progress math for inline voice recording.
public enum VoiceDragCalibration: Sendable {
    public static let cancelThreshold: Double = 66.0
    public static let lockThreshold: Double = 54.0

    public struct Step: Equatable, Sendable {
        public let cancelProgress: Double
        public let lockProgress: Double
        public let shouldCancel: Bool
        public let shouldLock: Bool

        public init(
            cancelProgress: Double,
            lockProgress: Double,
            shouldCancel: Bool,
            shouldLock: Bool
        ) {
            self.cancelProgress = cancelProgress
            self.lockProgress = lockProgress
            self.shouldCancel = shouldCancel
            self.shouldLock = shouldLock
        }
    }

    public static func evaluate(logicalDx: Double, dy: Double) -> Step {
        guard logicalDx.isFinite, dy.isFinite else {
            return Step(cancelProgress: 0, lockProgress: 0, shouldCancel: false, shouldLock: false)
        }
        let leftMagnitude = max(0.0, -logicalDx)
        let upMagnitude = max(0.0, -dy)
        if logicalDx < 0, leftMagnitude >= upMagnitude {
            let progress = min(1.0, leftMagnitude / cancelThreshold)
            return Step(
                cancelProgress: progress,
                lockProgress: 0,
                shouldCancel: leftMagnitude >= cancelThreshold,
                shouldLock: false
            )
        }
        if dy < 0 {
            let progress = min(1.0, upMagnitude / lockThreshold)
            return Step(
                cancelProgress: 0,
                lockProgress: progress,
                shouldCancel: false,
                shouldLock: upMagnitude >= lockThreshold
            )
        }
        return Step(cancelProgress: 0, lockProgress: 0, shouldCancel: false, shouldLock: false)
    }
}

/// Pure staggered entrance delay calculation for Photo Vision pin bloom.
public enum PhotoVisionPinStagger: Sendable {
    public static let perPinDelaySeconds: Double = 0.015
    public static let maxTotalStaggerSeconds: Double = 0.180

    public static func delaySeconds(forIndex index: Int, reduceMotion: Bool = false) -> Double {
        guard !reduceMotion, index > 0 else { return 0 }
        return min(maxTotalStaggerSeconds, Double(index) * perPinDelaySeconds)
    }

    public static func delayMilliseconds(forIndex index: Int, reduceMotion: Bool = false) -> Int {
        Int((delaySeconds(forIndex: index, reduceMotion: reduceMotion) * 1000.0).rounded())
    }
}
