import SwiftUI
import AVFoundation

@MainActor protocol VoiceCapture: AnyObject {
    var phase: VoiceMessageRecorder.Phase { get }
    var currentTime: Double { get }
    var level: Double { get }
    func begin() async
    func stop()
    func take() -> ChosenMedia?
    func cancel()
}

@MainActor @Observable final class VoiceMessageRecorder: NSObject, AVAudioRecorderDelegate, VoiceCapture {
    enum Phase { case idle, asking, permissionReady, recording, review, denied, failed }
    private final class ResourceBox: @unchecked Sendable {
        var recorder: AVAudioRecorder?
        var url: URL?
        var ownsSession = false
        var sessionGeneration: UInt64?

        func teardown() {
            recorder?.delegate = nil
            recorder?.stop()
            recorder = nil
            if let url {
                try? FileManager.default.removeItem(at: url)
                self.url = nil
            }
            if ownsSession {
                AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread(
                    expectedGeneration: sessionGeneration)
                ownsSession = false
                sessionGeneration = nil
            }
        }

        deinit { teardown() }
    }
    private(set) var phase = Phase.idle
    private(set) var seconds = 0.0
    private(set) var capturedWaveform: [Float] = []
    @ObservationIgnored private let resources = ResourceBox()
    @ObservationIgnored private let waveformSampler = LiveVoiceWaveformSampler()
    private var recorder: AVAudioRecorder? {
        get { resources.recorder }
        set { resources.recorder = newValue }
    }
    private var url: URL? {
        get { resources.url }
        set { resources.url = newValue }
    }
    private var ownsSession: Bool {
        get { resources.ownsSession }
        set { resources.ownsSession = newValue }
    }
    private var sessionGeneration: UInt64? {
        get { resources.sessionGeneration }
        set { resources.sessionGeneration = newValue }
    }
    private var generation = UUID()
    @ObservationIgnored private var stopFallbackTask: Task<Void, Never>?

    #if DEBUG
    func simulateOwnedSessionForTesting(generation: UInt64) {
        resources.sessionGeneration = generation
        resources.ownsSession = true
    }
    #endif

    deinit {
        stopFallbackTask?.cancel()
        resources.teardown()
    }
    func begin() async {
        cancel()
        let attempt = generation
        phase = .asking
        let firstPermissionPrompt = AVAudioApplication.shared.recordPermission == .undetermined
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard generation == attempt else { return }
        guard allowed else {
            phase = .denied
            return
        }
        // A permission dialog interrupts the original touch. A fresh user
        // gesture starts capture after the dialog goes away.
        if firstPermissionPrompt {
            phase = .permissionReady
            return
        }
        guard AudioSessionCoordinator.canStartNonCallAudio() else {
            phase = .failed
            return
        }
        VoiceAudioHandoff.stopCurrent()
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothHFP])
            sessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
            try session.setActive(true)
            ownsSession = true
            let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
                .appendingPathExtension("m4a")
            url = file
            FileManager.default.createFile(
                atPath: file.path, contents: nil, attributes: [.protectionKey: FileProtectionType.complete])
            let capture = try AVAudioRecorder(
                url: file,
                settings: [
                    AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 24_000, AVNumberOfChannelsKey: 1,
                    AVEncoderBitRateKey: 48_000
                ])
            capture.isMeteringEnabled = true
            recorder = capture
            capture.delegate = self
            capture.prepareToRecord()
            try FileManager.default.setAttributes(
                [.protectionKey: FileProtectionType.complete], ofItemAtPath: file.path)
            guard capture.record(forDuration: 175) else { throw MediaCryptography.Failure.invalidFile }
            phase = .recording
        } catch {
            cancel()
            phase = .failed
        }
    }
    var currentTime: Double { recorder?.currentTime ?? seconds }
    var level: Double {
        guard let recorder, recorder.isRecording else { return 0 }
        recorder.updateMeters()
        let normalized = max(0, min(1, (Double(recorder.averagePower(forChannel: 0)) + 55) / 55))
        waveformSampler.record(level: normalized)
        return normalized
    }
    func stop() {
        guard phase == .recording, let recorder else { return }
        seconds = recorder.currentTime
        let fileURL = recorder.url
        recorder.delegate = nil
        recorder.stop()
        // Interruption can reset the recorder clock before the delegate fires.
        // Read fallback file duration off `@MainActor` so UI stop never blocks on audio decode.
        if seconds <= 0.1 {
            let attempt = generation
            self.recorder = nil
            deactivate()
            stopFallbackTask?.cancel()
            stopFallbackTask = Task.detached(priority: .userInitiated) { [weak self] in
                guard !Task.isCancelled else { return }
                let fallbackDuration = (try? AVAudioPlayer(contentsOf: fileURL))?.duration ?? 0
                guard !Task.isCancelled else { return }
                await MainActor.run {
                    guard let self, self.generation == attempt, self.phase == .recording else { return }
                    self.stopFallbackTask = nil
                    self.seconds = min(175, max(self.seconds, fallbackDuration))
                    self.finish(success: self.seconds > 0.1)
                }
            }
            return
        }
        finish(success: seconds > 0.1)
    }
    nonisolated func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        let fileURL = recorder.url
        Task.detached(priority: .userInitiated) { [weak self] in
            let fallbackDuration = (try? AVAudioPlayer(contentsOf: fileURL))?.duration ?? 0
            await MainActor.run {
                guard let self, self.recorder === recorder, self.phase == .recording else { return }
                self.seconds = min(175, max(self.seconds, fallbackDuration))
                self.finish(success: flag && self.seconds > 0.1)
            }
        }
    }
    nonisolated func audioRecorderEncodeErrorDidOccur(_ recorder: AVAudioRecorder, error: Error?) {
        Task { @MainActor [weak self] in
            guard let self else { return }
            if self.recorder === recorder {
                self.cancel()
                self.phase = .failed
            }
        }
    }
    private func finish(success: Bool) {
        recorder = nil
        deactivate()
        if success {
            capturedWaveform = waveformSampler.finalize()
            phase = .review
        } else {
            cancel()
            phase = .failed
        }
    }
    private func deactivate() {
        if ownsSession {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(expectedGeneration: sessionGeneration)
            ownsSession = false
            sessionGeneration = nil
        }
    }
    func take() -> ChosenMedia? {
        guard phase == .review, let file = url else { return nil }
        url = nil
        return ChosenMedia(url: file, kind: .voice)
    }
    func cancel() {
        generation = UUID()
        stopFallbackTask?.cancel()
        stopFallbackTask = nil
        recorder?.delegate = nil
        recorder?.stop()
        recorder = nil
        if let url { try? FileManager.default.removeItem(at: url) }
        url = nil
        seconds = 0
        capturedWaveform = []
        waveformSampler.reset()
        phase = .idle
        deactivate()
        sessionGeneration = nil
    }
}
