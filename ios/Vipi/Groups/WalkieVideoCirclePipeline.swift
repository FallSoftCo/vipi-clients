import AVFoundation
import CoreMedia
import Foundation
import Observation
import os
import SwiftUI
import UIKit
import VipiCore

/// Lifecycle phase for Floor `0` `<= 15s` Video Circle capture and E2EE transmission.
enum WalkieVideoCirclePhase: String, Equatable, Sendable {
    case idle
    case preparing
    case recording
    case encrypting
    case sent
    case failed
}

/// Pure rules for Floor `0` instant Video Circle (`<= 15s`).
enum WalkieVideoCircleRules: Sendable {
    static let maxDurationSeconds: Double = 15.0
    static let minCommitDurationSeconds: Double = 0.5

    static func shouldCommit(durationSeconds: Double) -> Bool {
        durationSeconds.isFinite && durationSeconds >= minCommitDurationSeconds
    }

    static func cameraDeniedMessage() -> String {
        String(localized: "Allow camera access in Settings to take a photo or video.")
    }

    @MainActor static func errorMessage(_ error: Error) -> String {
        if let mediaFailure = error as? MediaCryptography.Failure {
            switch mediaFailure {
            case .tooLarge:
                return String(localized: "Files must be 32 MB or smaller.")
            case .invalidFile, .invalidManifest, .authentication:
                return String(localized: "Couldn’t prepare this attachment. Try again.")
            }
        }
        if let serviceFailure = error as? ServiceFailure, serviceFailure.code == "media_not_enabled" {
            return String(localized: "Attachments aren’t available for this chat right now.")
        }
        if error is CocoaError {
            return String(localized: "Couldn’t prepare this attachment. Try again.")
        }
        return ChatSession.explanation(error)
    }
}

/// Thread-safe `AVCaptureSession` + `AVCaptureMovieFileOutput` wrapper serialized on a dedicated
/// background queue so swipe gestures stay fluid and camera hardware releases immediately on stop.
private final class VideoCircleCaptureBox: NSObject, AVCaptureFileOutputRecordingDelegate, @unchecked Sendable {
    let captureSession = AVCaptureSession()
    let sessionQueue = DispatchQueue(
        label: "co.fallsoft.vipi.walkie.videocircle.pipeline",
        qos: .userInitiated
    )
    private let movieOutput = AVCaptureMovieFileOutput()
    private let lock = NSLock()
    private var activeURL: URL?
    private var ownsAudioSession = false
    private var audioSessionGeneration: UInt64?
    private var pendingFinishContinuation: CheckedContinuation<URL?, Never>?
    private var finishTimeoutTask: Task<Void, Never>?
    private var recordingGeneration: UUID?

    func markAudioSessionOwned(generation: UInt64) {
        lock.withLock {
            ownsAudioSession = true
            audioSessionGeneration = generation
        }
    }

    func startRecording(
        attempt: UUID,
        onStarted: @escaping @Sendable (Bool, URL?) -> Void
    ) {
        sessionQueue.async { [weak self] in
            guard let self else {
                onStarted(false, nil)
                return
            }
            self.teardownLockedSession(deleteFile: true)
            self.deactivateAudioIfOwned()

            guard let videoDevice = Self.selectCameraDevice(),
                let videoInput = try? AVCaptureDeviceInput(device: videoDevice)
            else {
                onStarted(false, nil)
                return
            }

            guard self.configureSession(videoDevice: videoDevice, videoInput: videoInput) else {
                onStarted(false, nil)
                return
            }

            if !self.captureSession.isRunning {
                self.captureSession.startRunning()
            }
            guard self.captureSession.isRunning else {
                self.teardownLockedSession(deleteFile: true)
                onStarted(false, nil)
                return
            }

            let outputURL: URL
            do {
                let staging = try AttachmentRepository.mediaStagingDirectory()
                outputURL = staging.appendingPathComponent(
                    "vipi-video-circle-\(UUID().uuidString.lowercased()).mp4",
                    isDirectory: false
                )
                try? FileManager.default.removeItem(at: outputURL)
            } catch {
                self.teardownLockedSession(deleteFile: true)
                onStarted(false, nil)
                return
            }

            self.lock.withLock {
                self.activeURL = outputURL
                self.recordingGeneration = attempt
            }
            self.movieOutput.startRecording(to: outputURL, recordingDelegate: self)
            onStarted(true, outputURL)
        }
    }

    private func configureSession(
        videoDevice: AVCaptureDevice,
        videoInput: AVCaptureDeviceInput
    ) -> Bool {
        captureSession.beginConfiguration()
        if captureSession.canSetSessionPreset(.vga640x480) {
            captureSession.sessionPreset = .vga640x480
        } else if captureSession.canSetSessionPreset(.medium) {
            captureSession.sessionPreset = .medium
        }
        for existing in captureSession.inputs {
            captureSession.removeInput(existing)
        }
        for existing in captureSession.outputs {
            captureSession.removeOutput(existing)
        }

        guard captureSession.canAddInput(videoInput) else {
            captureSession.commitConfiguration()
            return false
        }
        captureSession.addInput(videoInput)

        if AVCaptureDevice.authorizationStatus(for: .audio) == .authorized,
            let audioDevice = AVCaptureDevice.default(for: .audio),
            let audioInput = try? AVCaptureDeviceInput(device: audioDevice),
            captureSession.canAddInput(audioInput)
        {
            captureSession.addInput(audioInput)
        }

        movieOutput.maxRecordedDuration = CMTime(
            seconds: WalkieVideoCircleRules.maxDurationSeconds,
            preferredTimescale: 600
        )
        movieOutput.movieFragmentInterval = .invalid

        guard captureSession.canAddOutput(movieOutput) else {
            captureSession.commitConfiguration()
            return false
        }
        captureSession.addOutput(movieOutput)

        if let connection = movieOutput.connection(with: .video),
            videoDevice.position == .front,
            connection.isVideoMirroringSupported
        {
            connection.isVideoMirrored = true
        }
        captureSession.commitConfiguration()
        return true
    }

    func stopAndAwaitFile(expectedAttempt: UUID) async -> URL? {
        await withCheckedContinuation { continuation in
            sessionQueue.async { [weak self] in
                guard let self else {
                    continuation.resume(returning: nil)
                    return
                }
                let matchesAttempt = self.lock.withLock { self.recordingGeneration == expectedAttempt }
                guard matchesAttempt else {
                    continuation.resume(returning: nil)
                    return
                }
                if self.movieOutput.isRecording {
                    self.lock.withLock {
                        self.pendingFinishContinuation = continuation
                    }
                    self.finishTimeoutTask?.cancel()
                    self.finishTimeoutTask = Task { [weak self] in
                        try? await Task.sleep(for: .seconds(3))
                        guard !Task.isCancelled, let self else { return }
                        self.resolvePendingFinish(with: nil, deleteActiveFile: true)
                    }
                    self.movieOutput.stopRecording()
                } else {
                    let existing = self.lock.withLock { () -> URL? in
                        let url = self.activeURL
                        self.activeURL = nil
                        self.recordingGeneration = nil
                        return url
                    }
                    self.teardownLockedSession(deleteFile: false)
                    self.deactivateAudioIfOwned()
                    if let existing, FileManager.default.fileExists(atPath: existing.path) {
                        continuation.resume(returning: existing)
                    } else {
                        continuation.resume(returning: nil)
                    }
                }
            }
        }
    }

    func cancelAndTeardown() {
        resolvePendingFinish(with: nil, deleteActiveFile: true)
        sessionQueue.async { [weak self] in
            guard let self else { return }
            self.teardownLockedSession(deleteFile: true)
            self.deactivateAudioIfOwned()
        }
    }

    private static func selectCameraDevice() -> AVCaptureDevice? {
        AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front)
            ?? AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back)
    }

    private func teardownLockedSession(deleteFile: Bool) {
        if movieOutput.isRecording {
            movieOutput.stopRecording()
        }
        if captureSession.isRunning {
            captureSession.stopRunning()
        }
        if !captureSession.inputs.isEmpty || !captureSession.outputs.isEmpty {
            captureSession.beginConfiguration()
            for existing in captureSession.inputs {
                captureSession.removeInput(existing)
            }
            for existing in captureSession.outputs {
                captureSession.removeOutput(existing)
            }
            captureSession.commitConfiguration()
        }
        let stale = lock.withLock { () -> URL? in
            let url = activeURL
            activeURL = nil
            recordingGeneration = nil
            return url
        }
        if deleteFile, let stale {
            try? FileManager.default.removeItem(at: stale)
        }
    }

    private func deactivateAudioIfOwned() {
        let state = lock.withLock { () -> (owned: Bool, gen: UInt64?) in
            let result = (ownsAudioSession, audioSessionGeneration)
            ownsAudioSession = false
            audioSessionGeneration = nil
            return result
        }
        if state.owned {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread(
                expectedGeneration: state.gen
            )
        }
    }

    private func resolvePendingFinish(with url: URL?, deleteActiveFile: Bool) {
        finishTimeoutTask?.cancel()
        finishTimeoutTask = nil
        let (continuation, stale) = lock.withLock { () -> (CheckedContinuation<URL?, Never>?, URL?) in
            let cont = pendingFinishContinuation
            pendingFinishContinuation = nil
            let existing = activeURL
            if deleteActiveFile || url != nil {
                activeURL = nil
                recordingGeneration = nil
            }
            return (cont, existing)
        }
        if deleteActiveFile, let stale {
            try? FileManager.default.removeItem(at: stale)
        }
        continuation?.resume(returning: url)
    }

    func fileOutput(
        _ output: AVCaptureFileOutput,
        didFinishRecordingTo outputFileURL: URL,
        from connections: [AVCaptureConnection],
        error: (any Error)?
    ) {
        let fileExists = FileManager.default.fileExists(atPath: outputFileURL.path)
        let fileSize =
            (try? outputFileURL.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        // `AVErrorMaximumDurationReached` writes a valid finalized MP4 when capped at 15.0s.
        let reachedMaxDuration =
            (error as? AVError)?.code == .maximumDurationReached
            || ((error as NSError?)?.userInfo[AVErrorRecordingSuccessfullyFinishedKey] as? Bool == true)
        let usable = (error == nil || reachedMaxDuration) && fileExists && fileSize > 0
        if usable {
            try? FileManager.default.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                ofItemAtPath: outputFileURL.path
            )
            resolvePendingFinish(with: outputFileURL, deleteActiveFile: false)
        } else {
            try? FileManager.default.removeItem(at: outputFileURL)
            resolvePendingFinish(with: nil, deleteActiveFile: true)
        }
        sessionQueue.async { [weak self] in
            self?.teardownLockedSession(deleteFile: false)
            self?.deactivateAudioIfOwned()
        }
    }
}

/// Real end-to-end Floor `0` `<= 15s` Video Circle pipeline:
/// `AVCaptureSession` (front camera + optional mic) + `AVCaptureMovieFileOutput` ->
/// `AttachmentRepository.prepare(kind: .video)` (metadata strip + AES-256-GCM seal) ->
/// `chat.sendAttachments` (1:1 DM) OR `groups.send` (Group v2).
///
/// Always stops the camera immediately and deletes the temporary `.mp4` on cancel, commit, or backgrounding.
@MainActor
@Observable
final class WalkieVideoCirclePipeline {
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "WalkieVideoCircle")

    private(set) var phase: WalkieVideoCirclePhase = .idle
    private(set) var activeTarget: WalkieDispatchTarget?
    private(set) var activeThreadKey: String?
    private(set) var elapsedSeconds: Double = 0
    private(set) var lastError: String?
    private(set) var hasLivePreview = false

    private final class TaskBox: @unchecked Sendable {
        var beginTask: Task<Void, Never>?
        var timerTask: Task<Void, Never>?
        var commitTask: Task<Void, Never>?
        var statusResetTask: Task<Void, Never>?
        var resignObserver: NSObjectProtocol?

        func cancelAll() {
            beginTask?.cancel()
            beginTask = nil
            timerTask?.cancel()
            timerTask = nil
            commitTask?.cancel()
            commitTask = nil
            statusResetTask?.cancel()
            statusResetTask = nil
        }

        deinit {
            if let resignObserver {
                NotificationCenter.default.removeObserver(resignObserver)
            }
            cancelAll()
        }
    }

    @ObservationIgnored private let captureBox = VideoCircleCaptureBox()
    @ObservationIgnored private let tasks = TaskBox()
    @ObservationIgnored private var activeGeneration = UUID()
    private var beginTask: Task<Void, Never>? {
        get { tasks.beginTask }
        set { tasks.beginTask = newValue }
    }
    private var timerTask: Task<Void, Never>? {
        get { tasks.timerTask }
        set { tasks.timerTask = newValue }
    }
    private var commitTask: Task<Void, Never>? {
        get { tasks.commitTask }
        set { tasks.commitTask = newValue }
    }
    private var statusResetTask: Task<Void, Never>? {
        get { tasks.statusResetTask }
        set { tasks.statusResetTask = newValue }
    }
    @ObservationIgnored private var startedAtUptime: TimeInterval = 0

    var captureSession: AVCaptureSession { captureBox.captureSession }

    init() {
        tasks.resignObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.willResignActiveNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if self.phase == .preparing || self.phase == .recording {
                    self.cancel()
                }
            }
        }
    }

    deinit {
        tasks.cancelAll()
        captureBox.cancelAndTeardown()
    }

    func isActive(for threadKey: String) -> Bool {
        activeThreadKey == threadKey
            && (phase == .preparing || phase == .recording || phase == .encrypting)
    }

    func begin(target: WalkieDispatchTarget, threadKey: String) {
        statusResetTask?.cancel()
        commitTask?.cancel()
        beginTask?.cancel()
        timerTask?.cancel()
        captureBox.cancelAndTeardown()

        let attempt = UUID()
        activeGeneration = attempt
        activeTarget = target
        activeThreadKey = threadKey
        elapsedSeconds = 0
        lastError = nil
        hasLivePreview = false
        phase = .preparing

        beginTask = Task { @MainActor [weak self] in
            guard let self, self.activeGeneration == attempt else { return }
            let cameraAllowed = await Self.requestCameraAuthorization()
            guard self.activeGeneration == attempt else { return }
            guard cameraAllowed else {
                self.fail(WalkieVideoCircleRules.cameraDeniedMessage())
                return
            }

            if AVAudioApplication.shared.recordPermission == .undetermined {
                _ = await AVAudioApplication.requestRecordPermission()
                guard self.activeGeneration == attempt else { return }
            }
            self.activateVideoAudioSessionIfPermitted()
            self.startCapture(attempt: attempt)
        }
    }

    private static func requestCameraAuthorization() async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            return true
        case .notDetermined:
            return await AVCaptureDevice.requestAccess(for: .video)
        case .denied, .restricted:
            return false
        @unknown default:
            return false
        }
    }

    private func activateVideoAudioSessionIfPermitted() {
        guard AVAudioApplication.shared.recordPermission == .granted,
            AudioSessionCoordinator.canStartNonCallAudio()
        else { return }
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(
                .playAndRecord,
                mode: .videoRecording,
                options: [.defaultToSpeaker, .allowBluetoothHFP]
            )
            let gen = AudioSessionCoordinator.markNonCallAudioActivated()
            try session.setActive(true)
            captureBox.markAudioSessionOwned(generation: gen)
        } catch {
            Self.logger.warning(
                "Video circle audio session activation failed: \(error.localizedDescription, privacy: .public)"
            )
        }
    }

    private func startCapture(attempt: UUID) {
        captureBox.startRecording(attempt: attempt) { [weak self] started, _ in
            Task { @MainActor [weak self] in
                guard let self, self.activeGeneration == attempt else {
                    if started { self?.captureBox.cancelAndTeardown() }
                    return
                }
                guard started else {
                    self.fail(String(localized: "Couldn’t start camera recording."))
                    return
                }
                self.hasLivePreview = true
                self.startedAtUptime = ProcessInfo.processInfo.systemUptime
                self.phase = .recording
                self.startElapsedLoop(attempt: attempt)
            }
        }
    }

    func cancel() {
        activeGeneration = UUID()
        beginTask?.cancel()
        beginTask = nil
        timerTask?.cancel()
        timerTask = nil
        commitTask?.cancel()
        commitTask = nil
        captureBox.cancelAndTeardown()
        hasLivePreview = false
        activeTarget = nil
        activeThreadKey = nil
        elapsedSeconds = 0
        startedAtUptime = 0
        phase = .idle
    }

    func commitAndSend(
        chat: ChatSession?,
        groups: GroupsSession? = nil,
        fallbackTarget: WalkieDispatchTarget? = nil,
        onFinished: ((Bool) -> Void)? = nil
    ) {
        let resolvedTarget = activeTarget ?? fallbackTarget
        let attempt = activeGeneration
        timerTask?.cancel()
        timerTask = nil

        guard phase == .preparing || phase == .recording else {
            onFinished?(false)
            return
        }
        guard let target = resolvedTarget else {
            cancel()
            onFinished?(false)
            return
        }
        guard let chat, let account = chat.profile?.id else {
            fail(String(localized: "Sign in to send a video circle."))
            onFinished?(false)
            return
        }

        commitTask?.cancel()
        commitTask = Task { @MainActor [weak self] in
            guard let self else {
                onFinished?(false)
                return
            }
            let ok = await self.finalizeAndDispatch(
                attempt: attempt,
                target: target,
                account: account,
                chat: chat,
                groups: groups
            )
            onFinished?(ok)
        }
    }

    private func finalizeAndDispatch(
        attempt: UUID,
        target: WalkieDispatchTarget,
        account: UUID,
        chat: ChatSession,
        groups: GroupsSession?
    ) async -> Bool {
        guard activeGeneration == attempt else { return false }
        if phase == .preparing {
            await beginTask?.value
            guard activeGeneration == attempt, phase == .recording else { return false }
        }

        let finalizedURL = await captureBox.stopAndAwaitFile(expectedAttempt: attempt)
        hasLivePreview = false
        guard activeGeneration == attempt else {
            if let finalizedURL { try? FileManager.default.removeItem(at: finalizedURL) }
            return false
        }
        guard let videoURL = finalizedURL else {
            cancel()
            return false
        }
        defer { try? FileManager.default.removeItem(at: videoURL) }

        let durationSeconds =
            (try? await AVURLAsset(url: videoURL).load(.duration).seconds)
            ?? elapsedSeconds
        guard WalkieVideoCircleRules.shouldCommit(durationSeconds: durationSeconds) else {
            cancel()
            return false
        }

        phase = .encrypting
        do {
            let ok = try await prepareAndSendVideo(
                videoURL: videoURL,
                target: target,
                account: account,
                chat: chat,
                groups: groups,
                attempt: attempt
            )
            guard activeGeneration == attempt else { return ok }
            activeTarget = nil
            activeThreadKey = nil
            elapsedSeconds = 0
            if ok {
                phase = .sent
                VipiHaptics.selectionChanged()
                scheduleStatusReset()
            } else {
                fail(String(localized: "Couldn’t send video circle."))
            }
            return ok
        } catch {
            guard activeGeneration == attempt else { return false }
            fail(WalkieVideoCircleRules.errorMessage(error))
            return false
        }
    }

    private func prepareAndSendVideo(
        videoURL: URL,
        target: WalkieDispatchTarget,
        account: UUID,
        chat: ChatSession,
        groups: GroupsSession?,
        attempt: UUID
    ) async throws -> Bool {
        let repo = try AttachmentRepository(account: account)
        let manifest = try await repo.prepare(
            source: videoURL,
            kind: .video,
            displayFilename: "video-circle.mp4",
            declaredMime: "video/mp4"
        )
        guard activeGeneration == attempt else {
            repo.discardPrepared(manifest)
            return false
        }
        let caption = String(localized: "Video circle")
        switch target {
        case .direct(let peerID):
            guard chat.canOpenMediaPickerOffline(peerID) else {
                repo.discardPrepared(manifest)
                throw ServiceFailure(status: 0, code: "media_not_enabled")
            }
            _ = try chat.sendAttachments(caption, peer: peerID, attachments: [manifest])
            Task { await chat.synchronize() }
            return true
        case .group(let groupID):
            guard let resolvedGroups = groups ?? chat.groups,
                let snapshot = resolvedGroups.snapshot(groupID),
                snapshot.isV2,
                chat.canOpenGroupMedia(groupID: groupID)
            else {
                repo.discardPrepared(manifest)
                throw ServiceFailure(status: 0, code: "media_not_enabled")
            }
            return await resolvedGroups.send(snapshot, text: caption, attachments: [manifest])
        }
    }

    private func startElapsedLoop(attempt: UUID) {
        timerTask?.cancel()
        timerTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                guard let self, self.activeGeneration == attempt, self.phase == .recording else {
                    return
                }
                self.elapsedSeconds = min(
                    WalkieVideoCircleRules.maxDurationSeconds,
                    max(0, ProcessInfo.processInfo.systemUptime - self.startedAtUptime)
                )
                try? await Task.sleep(for: .milliseconds(50))
            }
        }
    }

    private func fail(_ message: String) {
        beginTask?.cancel()
        beginTask = nil
        timerTask?.cancel()
        timerTask = nil
        captureBox.cancelAndTeardown()
        hasLivePreview = false
        elapsedSeconds = 0
        startedAtUptime = 0
        activeTarget = nil
        activeThreadKey = nil
        lastError = message
        phase = .failed
        VipiHaptics.validationFailed()
        scheduleStatusReset()
    }

    private func scheduleStatusReset() {
        statusResetTask?.cancel()
        statusResetTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(2.4))
            guard !Task.isCancelled, let self else { return }
            if self.phase == .sent || self.phase == .failed {
                self.phase = .idle
                self.lastError = nil
            }
        }
    }
}

/// Live circular `AVCaptureVideoPreviewLayer` bound directly to `WalkieVideoCirclePipeline.captureSession`.
struct WalkieVideoCircleLivePreviewView: UIViewRepresentable {
    let pipeline: WalkieVideoCirclePipeline

    func makeUIView(context: Context) -> WalkieAVCapturePreviewUIView {
        let view = WalkieAVCapturePreviewUIView()
        view.backgroundColor = .clear
        view.previewLayer?.videoGravity = .resizeAspectFill
        view.previewLayer?.session = pipeline.captureSession
        return view
    }

    func updateUIView(_ uiView: WalkieAVCapturePreviewUIView, context: Context) {
        if uiView.previewLayer?.session !== pipeline.captureSession {
            uiView.previewLayer?.session = pipeline.captureSession
        }
    }

    static func dismantleUIView(_ uiView: WalkieAVCapturePreviewUIView, coordinator: ()) {
        uiView.previewLayer?.session = nil
    }
}
