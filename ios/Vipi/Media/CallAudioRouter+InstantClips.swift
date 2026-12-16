import AVFoundation
import Foundation
import VipiCore

extension CallAudioRouter {
    // MARK: - Instant Clips Compact Capture & 0.75× Learner Replay

    func startInstantClipRecording() async throws {
        cancelInstantClipRecording()
        stopInstantClipPlayback()
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard allowed else {
            throw ServiceFailure(status: 0, code: "microphone_permission_denied")
        }
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(
            .playAndRecord,
            mode: .voiceChat,
            options: [.allowBluetoothHFP]
        )
        try? session.setActive(true)

        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-clip-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatMPEG4AAC,
            AVSampleRateKey: 16_000,
            AVNumberOfChannelsKey: 1,
            AVEncoderBitRateKey: 16_000
        ]
        // Use `.completeUntilFirstUserAuthentication` (with immediate unlink in `defer`) so
        // auto-locking or proximity-locking during an Instant Clips call never triggers `EPERM`.
        FileManager.default.createFile(
            atPath: url.path,
            contents: nil,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )
        let recorder = try AVAudioRecorder(url: url, settings: settings)
        recorder.prepareToRecord()
        try? FileManager.default.setAttributes(
            [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
            ofItemAtPath: url.path
        )
        // 12 s at 16 kbps AAC stays reliably under `maxInstantClipBytes` (32_000 bytes).
        guard recorder.record(forDuration: 12.0) else {
            try? FileManager.default.removeItem(at: url)
            throw MediaCryptography.Failure.invalidFile
        }
        clipRecorder = recorder
        clipRecordingURL = url
        clipRecordingStartMs = Int64(Date().timeIntervalSince1970 * 1_000)
    }

    func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? {
        guard let recorder = clipRecorder, let url = clipRecordingURL else { return nil }
        let measuredSeconds = recorder.currentTime
        recorder.stop()
        clipRecorder = nil
        clipRecordingURL = nil
        defer { try? FileManager.default.removeItem(at: url) }

        let fallbackMs = max(0, Int(Int64(Date().timeIntervalSince1970 * 1_000) - clipRecordingStartMs))
        let durationMs = max(Int((measuredSeconds * 1_000.0).rounded()), fallbackMs)
        guard durationMs >= CallSignalPayload.minClipDurationMs,
            let data = try? Data(contentsOf: url),
            !data.isEmpty,
            data.count <= Self.maxInstantClipBytes
        else { return nil }
        return (data, min(durationMs, CallSignalPayload.maxClipDurationMs), "audio/mp4")
    }

    func cancelInstantClipRecording() {
        clipRecorder?.stop()
        clipRecorder = nil
        if let url = clipRecordingURL {
            try? FileManager.default.removeItem(at: url)
        }
        clipRecordingURL = nil
    }

    func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
        stopInstantClipPlayback()
        do {
            let player = try AVAudioPlayer(data: data)
            player.delegate = self
            player.enableRate = true
            player.rate = max(0.5, min(2.0, rate))
            player.prepareToPlay()
            clipPlayer = player
            onClipPlaybackFinished = onFinish
            if !player.play() {
                stopInstantClipPlayback()
                onFinish()
            }
        } catch {
            onFinish()
        }
    }

    func stopInstantClipPlayback() {
        clipPlayer?.delegate = nil
        clipPlayer?.stop()
        clipPlayer = nil
        onClipPlaybackFinished = nil
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        _ = flag
        Task { @MainActor [weak self] in
            guard let self else { return }
            let finish = self.onClipPlaybackFinished
            self.clipPlayer = nil
            self.onClipPlaybackFinished = nil
            finish?()
        }
    }
}
