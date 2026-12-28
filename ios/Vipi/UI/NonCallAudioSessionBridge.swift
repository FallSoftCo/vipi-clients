import Foundation

/// Thread-safe bridge letting lower-layer audio features (`AloneTime`, `Broadcasts`) coordinate
/// with `Media`'s `AudioSessionCoordinator` and `VoiceAudioHandoff` without creating forbidden
/// DAG back-edges to `Media`.
enum NonCallAudioSessionBridge {
    struct Hooks: Sendable {
        var canStartNonCallAudio: @MainActor @Sendable () -> Bool
        var markNonCallAudioActivated: @MainActor @Sendable () -> UInt64
        var deactivateIfSafe: @MainActor @Sendable (_ expectedGeneration: UInt64?) -> Void
        var deactivateFromAnyThread: @Sendable (_ expectedGeneration: UInt64?) -> Void
        var stopActiveVoicePlayback: @MainActor @Sendable () -> Void
    }

    private static let lock = NSLock()
    nonisolated(unsafe) private static var installedHooks: Hooks?

    static func install(_ hooks: Hooks) {
        lock.lock()
        installedHooks = hooks
        lock.unlock()
    }

    private static var currentHooks: Hooks? {
        lock.lock()
        defer { lock.unlock() }
        return installedHooks
    }

    @MainActor static func canStartNonCallAudio() -> Bool {
        currentHooks?.canStartNonCallAudio() ?? true
    }

    @MainActor @discardableResult static func markNonCallAudioActivated() -> UInt64 {
        currentHooks?.markNonCallAudioActivated() ?? 0
    }

    @MainActor static func deactivateIfSafe(expectedGeneration: UInt64? = nil) {
        currentHooks?.deactivateIfSafe(expectedGeneration)
    }

    nonisolated static func deactivateFromAnyThread(expectedGeneration: UInt64? = nil) {
        currentHooks?.deactivateFromAnyThread(expectedGeneration)
    }

    @MainActor static func stopActiveVoicePlayback() {
        currentHooks?.stopActiveVoicePlayback()
    }
}
