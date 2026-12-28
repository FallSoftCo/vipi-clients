import Foundation

/// Minimal recorded-audio handle passed from `Media.VoiceMessageRecorder` to `Broadcasts`
/// through `BroadcastVoiceRecorderBridge` without creating a `Broadcasts -> Media` DAG edge.
final class BroadcastRecordedVoiceClip {
    let url: URL
    private let discardHandler: () -> Void
    private var discarded = false

    init(url: URL, discardHandler: @escaping () -> Void) {
        self.url = url
        self.discardHandler = discardHandler
    }

    func discard() {
        guard !discarded else { return }
        discarded = true
        discardHandler()
    }
}

enum BroadcastVoiceCapturePhase: Sendable {
    case idle
    case asking
    case permissionReady
    case recording
    case review
    case denied
    case failed
}

@MainActor protocol BroadcastVoiceRecording: AnyObject {
    var phase: BroadcastVoiceCapturePhase { get }
    var currentTime: Double { get }
    var seconds: Double { get }
    var level: Double { get }
    var capturedWaveform: [Float] { get }
    func begin() async
    func stop()
    func take() -> BroadcastRecordedVoiceClip?
    func cancel()
}

/// Process-wide factory installed by `App` (`AudioBridgeBootstrap`) so `Broadcasts`
/// uses the real `VoiceMessageRecorder` without importing `Media` types directly.
enum BroadcastVoiceRecorderBridge {
    private static let lock = NSLock()
    nonisolated(unsafe) private static var factory: (@MainActor @Sendable () -> any BroadcastVoiceRecording)?

    static func install(_ factory: @escaping @MainActor @Sendable () -> any BroadcastVoiceRecording) {
        lock.lock()
        self.factory = factory
        lock.unlock()
    }

    @MainActor static func makeRecorder() -> any BroadcastVoiceRecording {
        lock.lock()
        let resolvedFactory = factory
        lock.unlock()
        return resolvedFactory?() ?? UnavailableBroadcastVoiceRecorder()
    }
}

@MainActor private final class UnavailableBroadcastVoiceRecorder: BroadcastVoiceRecording {
    var phase: BroadcastVoiceCapturePhase = .idle
    var currentTime: Double = 0
    var seconds: Double = 0
    var level: Double = 0
    var capturedWaveform: [Float] = []

    func begin() async { phase = .failed }
    func stop() {}
    func take() -> BroadcastRecordedVoiceClip? { nil }
    func cancel() { phase = .idle }
}
