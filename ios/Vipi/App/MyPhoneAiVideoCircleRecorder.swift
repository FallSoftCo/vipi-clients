import AVFoundation
import SwiftUI
import UIKit

/// Real `AVCaptureSession` + `AVCaptureMovieFileOutput` recorder (`<= 15s`) for `"My Phone"`
/// video circles, isolated completely from network/Signal queues with immediate teardown.
private final class MyPhoneAiVideoCircleBox: NSObject, AVCaptureFileOutputRecordingDelegate, @unchecked Sendable {
    let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.myphone.videocircle", qos: .userInitiated)
    private let movieOutput = AVCaptureMovieFileOutput()
    private let lock = NSLock()
    private var activeURL: URL?
    private var completion: (@Sendable (URL?) -> Void)?
    private var ownsAudio = false
    private var audioGeneration: UInt64?

    func configureAndStart(onReady: @escaping @Sendable (Bool) -> Void) {
        queue.async { [weak self] in
            guard let self else {
                onReady(false)
                return
            }
            self.teardown(deleteFile: true)
            guard let camera = Self.selectCamera(),
                let input = try? AVCaptureDeviceInput(device: camera)
            else {
                onReady(false)
                return
            }
            self.session.beginConfiguration()
            if self.session.canSetSessionPreset(.vga640x480) {
                self.session.sessionPreset = .vga640x480
            } else if self.session.canSetSessionPreset(.medium) {
                self.session.sessionPreset = .medium
            }
            guard self.session.canAddInput(input) else {
                self.session.commitConfiguration()
                onReady(false)
                return
            }
            self.session.addInput(input)
            if AVCaptureDevice.authorizationStatus(for: .audio) == .authorized,
                let mic = AVCaptureDevice.default(for: .audio),
                let micInput = try? AVCaptureDeviceInput(device: mic),
                self.session.canAddInput(micInput)
            {
                self.session.addInput(micInput)
            }
            self.movieOutput.maxRecordedDuration = CMTime(seconds: 15, preferredTimescale: 600)
            self.movieOutput.movieFragmentInterval = .invalid
            guard self.session.canAddOutput(self.movieOutput) else {
                self.session.commitConfiguration()
                onReady(false)
                return
            }
            self.session.addOutput(self.movieOutput)
            if let connection = self.movieOutput.connection(with: .video),
                camera.position == .front,
                connection.isVideoMirroringSupported
            {
                connection.isVideoMirrored = true
            }
            self.session.commitConfiguration()
            self.session.startRunning()
            onReady(self.session.isRunning)
        }
    }

    func markAudioOwned(generation: UInt64) {
        lock.withLock {
            ownsAudio = true
            audioGeneration = generation
        }
    }

    func startRecording(onFinished: @escaping @Sendable (URL?) -> Void) {
        queue.async { [weak self] in
            guard let self, self.session.isRunning, !self.movieOutput.isRecording else {
                onFinished(nil)
                return
            }
            let url = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-myphone-circle-\(UUID().uuidString.lowercased()).mp4")
            try? FileManager.default.removeItem(at: url)
            self.lock.withLock {
                self.activeURL = url
                self.completion = onFinished
            }
            self.movieOutput.startRecording(to: url, recordingDelegate: self)
        }
    }

    func stopRecording() {
        queue.async { [weak self] in
            guard let self else { return }
            if self.movieOutput.isRecording {
                self.movieOutput.stopRecording()
            }
        }
    }

    func cancelAndTeardown() {
        let stale = lock.withLock { () -> (URL?, (@Sendable (URL?) -> Void)?) in
            let url = activeURL
            let cb = completion
            activeURL = nil
            completion = nil
            return (url, cb)
        }
        queue.async { [weak self] in
            self?.teardown(deleteFile: false)
            if let url = stale.0 { try? FileManager.default.removeItem(at: url) }
            stale.1?(nil)
        }
    }

    private func teardown(deleteFile: Bool) {
        if movieOutput.isRecording { movieOutput.stopRecording() }
        if session.isRunning { session.stopRunning() }
        if !session.inputs.isEmpty || !session.outputs.isEmpty {
            session.beginConfiguration()
            for item in session.inputs { session.removeInput(item) }
            for item in session.outputs { session.removeOutput(item) }
            session.commitConfiguration()
        }
        let stale = lock.withLock { () -> URL? in
            let url = activeURL
            activeURL = nil
            return url
        }
        if deleteFile, let stale { try? FileManager.default.removeItem(at: stale) }
        let audio = lock.withLock { () -> (Bool, UInt64?) in
            let info = (ownsAudio, audioGeneration)
            ownsAudio = false
            audioGeneration = nil
            return info
        }
        if audio.0 {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread(expectedGeneration: audio.1)
        }
    }

    private static func selectCamera() -> AVCaptureDevice? {
        AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front)
            ?? AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back)
    }

    func fileOutput(
        _ output: AVCaptureFileOutput,
        didFinishRecordingTo outputFileURL: URL,
        from connections: [AVCaptureConnection],
        error: (any Error)?
    ) {
        let reachedMax =
            (error as? AVError)?.code == .maximumDurationReached
            || ((error as NSError?)?.userInfo[AVErrorRecordingSuccessfullyFinishedKey] as? Bool == true)
        let size = (try? outputFileURL.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        let valid = (error == nil || reachedMax) && size > 0
        if valid {
            try? FileManager.default.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                ofItemAtPath: outputFileURL.path
            )
        } else {
            try? FileManager.default.removeItem(at: outputFileURL)
        }
        let cb = lock.withLock { () -> (@Sendable (URL?) -> Void)? in
            let handler = completion
            completion = nil
            activeURL = nil
            return handler
        }
        cb?(valid ? outputFileURL : nil)
    }
}

private struct MyPhoneAiCirclePreviewView: UIViewRepresentable {
    let session: AVCaptureSession

    func makeUIView(context: Context) -> WalkieAVCapturePreviewUIView {
        let view = WalkieAVCapturePreviewUIView()
        view.backgroundColor = .clear
        view.previewLayer?.videoGravity = .resizeAspectFill
        view.previewLayer?.session = session
        return view
    }

    func updateUIView(_ uiView: WalkieAVCapturePreviewUIView, context: Context) {
        if uiView.previewLayer?.session !== session {
            uiView.previewLayer?.session = session
        }
    }

    static func dismantleUIView(_ uiView: WalkieAVCapturePreviewUIView, coordinator: ()) {
        uiView.previewLayer?.session = nil
    }
}

/// Circular `<= 15s` camera sheet for recording offline `"My Phone"` video circles.
struct MyPhoneAiVideoCircleRecorderSheet: View {
    let onRecorded: (URL) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    @State private var box = MyPhoneAiVideoCircleBox()
    @State private var ready = false
    @State private var recording = false
    @State private var unavailableMessage: String?
    @State private var elapsedSeconds = 0.0
    @State private var timerTask: Task<Void, Never>?

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                Spacer(minLength: 8)
                ZStack {
                    Circle()
                        .fill(VipiDesign.spokenFill)
                        .frame(width: 224, height: 224)
                    if ready {
                        MyPhoneAiCirclePreviewView(session: box.session)
                            .frame(width: 212, height: 212)
                            .clipShape(Circle())
                    } else if let unavailableMessage {
                        VStack(spacing: 10) {
                            Image(systemName: "video.slash")
                                .font(.title2)
                                .foregroundStyle(VipiDesign.secondary)
                            Text(unavailableMessage)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.secondary)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 18)
                        }
                        .frame(width: 212, height: 212)
                    } else {
                        ProgressView()
                    }
                    Circle()
                        .trim(from: 0, to: min(1, elapsedSeconds / 15.0))
                        .stroke(
                            VipiDesign.highlight,
                            style: StrokeStyle(lineWidth: 4, lineCap: .round)
                        )
                        .rotationEffect(.degrees(-90))
                        .frame(width: 220, height: 220)
                }
                if recording {
                    Text(Duration.seconds(elapsedSeconds).formatted(.time(pattern: .minuteSecond)))
                        .font(.subheadline.weight(.semibold).monospacedDigit())
                        .foregroundStyle(VipiDesign.ink)
                }
                Button(action: toggleRecord) {
                    ZStack {
                        Circle()
                            .strokeBorder(VipiDesign.highlight, lineWidth: 3)
                            .frame(width: 68, height: 68)
                        RoundedRectangle(cornerRadius: recording ? 8 : 26, style: .continuous)
                            .fill(recording ? VipiDesign.destructive : VipiDesign.highlight)
                            .frame(width: recording ? 26 : 52, height: recording ? 26 : 52)
                    }
                }
                .disabled(!ready)
                .accessibilityLabel(recording ? "Stop and send video circle" : "Record video circle")
                .accessibilityIdentifier("my-phone-video-circle-record")
                Spacer(minLength: 16)
            }
            .padding()
            .background(VipiDesign.canvas)
            .navigationTitle("Video circle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        timerTask?.cancel()
                        box.cancelAndTeardown()
                        dismiss()
                    }
                }
            }
            .task { await prepareCamera() }
            .onChange(of: scenePhase) { _, phase in
                if phase != .active {
                    timerTask?.cancel()
                    box.cancelAndTeardown()
                    dismiss()
                }
            }
            .onDisappear {
                timerTask?.cancel()
                box.cancelAndTeardown()
            }
        }
    }

    private func prepareCamera() async {
        guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
            unavailableMessage = String(localized: "Camera isn't available on this device.")
            return
        }
        let status = AVCaptureDevice.authorizationStatus(for: .video)
        let allowed: Bool
        if status == .authorized {
            allowed = true
        } else if status == .notDetermined {
            allowed = await AVCaptureDevice.requestAccess(for: .video)
        } else {
            allowed = false
        }
        guard allowed else {
            unavailableMessage = String(localized: "Allow camera access in Settings to record a video circle.")
            return
        }
        if AVAudioApplication.shared.recordPermission == .undetermined {
            _ = await AVAudioApplication.requestRecordPermission()
        }
        if AVAudioApplication.shared.recordPermission == .granted,
            AudioSessionCoordinator.canStartNonCallAudio()
        {
            let session = AVAudioSession.sharedInstance()
            if (try? session.setCategory(
                .playAndRecord,
                mode: .videoRecording,
                options: [.defaultToSpeaker, .allowBluetoothHFP]
            )) != nil {
                let gen = AudioSessionCoordinator.markNonCallAudioActivated()
                if (try? session.setActive(true)) != nil {
                    box.markAudioOwned(generation: gen)
                }
            }
        }
        box.configureAndStart { started in
            Task { @MainActor in
                ready = started
                if !started {
                    unavailableMessage = String(localized: "Couldn't start the camera right now.")
                }
            }
        }
    }

    private func toggleRecord() {
        if recording {
            timerTask?.cancel()
            box.stopRecording()
            return
        }
        recording = true
        elapsedSeconds = 0
        let startedAt = ProcessInfo.processInfo.systemUptime
        timerTask = Task { @MainActor in
            while !Task.isCancelled && recording {
                elapsedSeconds = min(15, ProcessInfo.processInfo.systemUptime - startedAt)
                try? await Task.sleep(for: .milliseconds(50))
            }
        }
        box.startRecording { url in
            Task { @MainActor in
                timerTask?.cancel()
                recording = false
                if let url {
                    onRecorded(url)
                    dismiss()
                }
            }
        }
    }
}
