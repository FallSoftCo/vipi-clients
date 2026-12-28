import Foundation

/// Installs narrow cross-layer audio and voice-recorder bridges at app launch so
/// `AloneTime` and `Broadcasts` reuse real `Media` implementations without creating
/// forbidden DAG back-edges to `Media`.
enum AudioBridgeBootstrap {
    static func installIfNeeded() {
        NonCallAudioSessionBridge.install(
            NonCallAudioSessionBridge.Hooks(
                canStartNonCallAudio: { AudioSessionCoordinator.canStartNonCallAudio() },
                markNonCallAudioActivated: { AudioSessionCoordinator.markNonCallAudioActivated() },
                deactivateIfSafe: { generation in
                    AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(expectedGeneration: generation)
                },
                deactivateFromAnyThread: { generation in
                    AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread(
                        expectedGeneration: generation)
                },
                stopActiveVoicePlayback: { VoiceAudioHandoff.stopCurrent() }
            )
        )
        BroadcastVoiceRecorderBridge.install {
            VoiceMessageRecorderBroadcastAdapter()
        }
    }
}

@MainActor private final class VoiceMessageRecorderBroadcastAdapter: BroadcastVoiceRecording {
    private let recorder = VoiceMessageRecorder()

    var phase: BroadcastVoiceCapturePhase {
        switch recorder.phase {
        case .idle: return .idle
        case .asking: return .asking
        case .permissionReady: return .permissionReady
        case .recording: return .recording
        case .review: return .review
        case .denied: return .denied
        case .failed: return .failed
        }
    }

    var currentTime: Double { recorder.currentTime }
    var seconds: Double { recorder.seconds }
    var level: Double { recorder.level }
    var capturedWaveform: [Float] { recorder.capturedWaveform }

    func begin() async {
        await recorder.begin()
    }

    func stop() {
        recorder.stop()
    }

    func take() -> BroadcastRecordedVoiceClip? {
        guard let media = recorder.take() else { return nil }
        return BroadcastRecordedVoiceClip(url: media.url, discardHandler: { media.discard() })
    }

    func cancel() {
        recorder.cancel()
    }
}
