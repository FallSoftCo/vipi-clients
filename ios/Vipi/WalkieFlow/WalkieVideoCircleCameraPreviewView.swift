import AVFoundation
import SwiftUI
import UIKit
import VipiCore

/// Thread-safe `AVCaptureSession` lifecycle controller for the Floor `0` `172pt` morphing Video
/// Circle viewfinder.
///
/// Runs all `AVCaptureSession` configuration and `startRunning()` / `stopRunning()` transitions on
/// a dedicated serial background queue so press-and-hold swipe gestures stay `60/120fps` fluid and
/// camera sessions tear down immediately on finger release, left-slide cancel, or app backgrounding.
public final class WalkieVideoCircleCameraSessionController: @unchecked Sendable {
    public struct HardwareProbe: Sendable, Equatable {
        public let hasFrontCamera: Bool
        public let hasBackCamera: Bool

        public init(hasFrontCamera: Bool, hasBackCamera: Bool) {
            self.hasFrontCamera = hasFrontCamera
            self.hasBackCamera = hasBackCamera
        }
    }

    let captureSession = AVCaptureSession()
    private let sessionQueue = DispatchQueue(
        label: "co.fallsoft.vipi.walkie.videocircle.camera",
        qos: .userInitiated
    )
    private let lock = NSLock()
    private let authorizationProvider: @Sendable () -> VideoCircleCameraPermissionState
    private let hardwareProbeProvider: @Sendable () -> HardwareProbe
    private let useSyntheticSessionDriver: Bool

    private var isRunningFlag = false
    private var activeLensState: VideoCircleCameraLens = .none
    private var startCountState = 0
    private var stopCountState = 0

    public init(
        authorizationProvider: @escaping @Sendable () -> VideoCircleCameraPermissionState =
            WalkieVideoCircleCameraSessionController.systemAuthorizationState,
        hardwareProbeProvider: @escaping @Sendable () -> HardwareProbe =
            WalkieVideoCircleCameraSessionController.probeSystemCameras,
        useSyntheticSessionDriver: Bool = false
    ) {
        self.authorizationProvider = authorizationProvider
        self.hardwareProbeProvider = hardwareProbeProvider
        self.useSyntheticSessionDriver = useSyntheticSessionDriver
    }

    deinit {
        stopImmediately()
    }

    public var isSessionRunning: Bool {
        lock.lock()
        defer { lock.unlock() }
        return isRunningFlag
    }

    public var activeLens: VideoCircleCameraLens {
        lock.lock()
        defer { lock.unlock() }
        return activeLensState
    }

    public var startTransitionCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return startCountState
    }

    public var stopTransitionCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return stopCountState
    }

    public static func systemAuthorizationState() -> VideoCircleCameraPermissionState {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: return .authorized
        case .notDetermined: return .notDetermined
        case .denied: return .denied
        case .restricted: return .restricted
        @unknown default: return .denied
        }
    }

    public static func probeSystemCameras() -> HardwareProbe {
        let front = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front) != nil
        let back = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back) != nil
        return HardwareProbe(hasFrontCamera: front, hasBackCamera: back)
    }

    @discardableResult
    public func updateLifecycle(
        swipePhase: ChatRowSwipePhase,
        isAppForeground: Bool,
        isVoiceCallActive: Bool = false,
        isInspectionOrHeadless: Bool = false,
        onStateChanged: (@Sendable (Bool) -> Void)? = nil
    ) -> VideoCircleCameraDecision {
        let permission = authorizationProvider()
        let probe = hardwareProbeProvider()
        let currentlyRunning = isSessionRunning
        let decision = VideoCircleCameraPolicy.evaluate(
            swipePhase: swipePhase,
            permission: permission,
            isAppForeground: isAppForeground,
            isVoiceCallActive: isVoiceCallActive,
            isInspectionOrHeadless: isInspectionOrHeadless,
            hasFrontCamera: probe.hasFrontCamera,
            hasBackCamera: probe.hasBackCamera,
            hasActiveSurfaceOrSession: currentlyRunning
        )

        if decision.shouldRunSession {
            startSessionIfNeeded(lens: decision.selectedLens, onStateChanged: onStateChanged)
        } else {
            stopSessionIfNeeded(onStateChanged: onStateChanged)
        }
        return decision
    }

    public func stopImmediately(onStateChanged: (@Sendable (Bool) -> Void)? = nil) {
        stopSessionIfNeeded(onStateChanged: onStateChanged)
    }

    private func startSessionIfNeeded(
        lens: VideoCircleCameraLens,
        onStateChanged: (@Sendable (Bool) -> Void)?
    ) {
        if useSyntheticSessionDriver {
            var changed = false
            lock.lock()
            if !isRunningFlag || activeLensState != lens {
                isRunningFlag = true
                activeLensState = lens
                startCountState += 1
                changed = true
            }
            lock.unlock()
            if changed { onStateChanged?(true) }
            return
        }

        sessionQueue.async { [weak self] in
            guard let self else { return }
            self.lock.lock()
            let alreadyRunning = self.isRunningFlag && self.activeLensState == lens
            self.lock.unlock()
            if alreadyRunning { return }

            let position: AVCaptureDevice.Position = (lens == .back) ? .back : .front
            guard
                let device = AVCaptureDevice.default(
                    .builtInWideAngleCamera,
                    for: .video,
                    position: position
                ),
                let input = try? AVCaptureDeviceInput(device: device)
            else {
                self.markRunningState(running: false, lens: .none, isStart: false)
                onStateChanged?(false)
                return
            }

            self.captureSession.beginConfiguration()
            if self.captureSession.canSetSessionPreset(.medium) {
                self.captureSession.sessionPreset = .medium
            }
            for existing in self.captureSession.inputs {
                self.captureSession.removeInput(existing)
            }
            let added = self.captureSession.canAddInput(input)
            if added {
                self.captureSession.addInput(input)
            }
            self.captureSession.commitConfiguration()

            guard added else {
                self.markRunningState(running: false, lens: .none, isStart: false)
                onStateChanged?(false)
                return
            }
            if !self.captureSession.isRunning {
                self.captureSession.startRunning()
            }
            self.markRunningState(running: self.captureSession.isRunning, lens: lens, isStart: true)
            onStateChanged?(self.isSessionRunning)
        }
    }

    private func stopSessionIfNeeded(onStateChanged: (@Sendable (Bool) -> Void)?) {
        if useSyntheticSessionDriver {
            var changed = false
            lock.lock()
            if isRunningFlag {
                isRunningFlag = false
                activeLensState = .none
                stopCountState += 1
                changed = true
            }
            lock.unlock()
            if changed { onStateChanged?(false) }
            return
        }

        sessionQueue.async { [weak self] in
            guard let self else { return }
            let wasRunning = self.captureSession.isRunning || self.isSessionRunning
            if self.captureSession.isRunning {
                self.captureSession.stopRunning()
            }
            if !self.captureSession.inputs.isEmpty {
                self.captureSession.beginConfiguration()
                for existing in self.captureSession.inputs {
                    self.captureSession.removeInput(existing)
                }
                self.captureSession.commitConfiguration()
            }
            if wasRunning {
                self.markRunningState(running: false, lens: .none, isStart: false)
                onStateChanged?(false)
            }
        }
    }

    private func markRunningState(running: Bool, lens: VideoCircleCameraLens, isStart: Bool) {
        lock.lock()
        if running && isStart {
            startCountState += 1
        } else if !running && isRunningFlag {
            stopCountState += 1
        }
        isRunningFlag = running
        activeLensState = running ? lens : .none
        lock.unlock()
    }
}

final class WalkieAVCapturePreviewUIView: UIView {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }

    var previewLayer: AVCaptureVideoPreviewLayer? {
        layer as? AVCaptureVideoPreviewLayer
    }
}

struct WalkieAVCapturePreviewLayerView: UIViewRepresentable {
    let controller: WalkieVideoCircleCameraSessionController

    func makeUIView(context: Context) -> WalkieAVCapturePreviewUIView {
        let view = WalkieAVCapturePreviewUIView()
        view.backgroundColor = .clear
        view.previewLayer?.videoGravity = .resizeAspectFill
        view.previewLayer?.session = controller.captureSession
        return view
    }

    func updateUIView(_ uiView: WalkieAVCapturePreviewUIView, context: Context) {
        if uiView.previewLayer?.session !== controller.captureSession {
            uiView.previewLayer?.session = controller.captureSession
        }
    }

    static func dismantleUIView(_ uiView: WalkieAVCapturePreviewUIView, coordinator: ()) {
        uiView.previewLayer?.session = nil
    }
}

/// Permission-aware live front-camera viewfinder for the `172pt` morphing Video Circle (`<= 15s`).
struct WalkieVideoCircleCameraPreviewView: View {
    let swipePhase: ChatRowSwipePhase
    let morphFraction: CGFloat

    @Environment(\.scenePhase) private var scenePhase
    @State private var sessionController = WalkieVideoCircleCameraSessionController()
    @State private var isSessionActive = false

    private var isForeground: Bool {
        scenePhase != .background && scenePhase != .inactive
    }

    var body: some View {
        let probe = WalkieVideoCircleCameraSessionController.probeSystemCameras()
        let decision = VideoCircleCameraPolicy.evaluate(
            swipePhase: swipePhase,
            permission: WalkieVideoCircleCameraSessionController.systemAuthorizationState(),
            isAppForeground: isForeground,
            hasFrontCamera: probe.hasFrontCamera,
            hasBackCamera: probe.hasBackCamera,
            hasActiveSurfaceOrSession: isSessionActive
        )

        ZStack {
            if decision.showLivePreviewLayer {
                WalkieAVCapturePreviewLayerView(controller: sessionController)
                    .clipShape(Circle())
                    .accessibilityIdentifier("video-circle-live-avcapture")
            } else {
                Image(systemName: "video")
                    .font(.system(size: max(18, 28 * morphFraction), weight: .medium))
                    .foregroundStyle(VipiDesign.spokenInk)
                    .accessibilityIdentifier("video-circle-camera-fallback")
            }
        }
        .onAppear { syncSession(foreground: isForeground) }
        .onChange(of: swipePhase) { _, _ in syncSession(foreground: isForeground) }
        .onChange(of: scenePhase) { _, next in
            syncSession(foreground: next != .background && next != .inactive)
        }
        .onReceive(
            NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)
        ) { _ in
            sessionController.stopImmediately { running in
                Task { @MainActor in isSessionActive = running }
            }
        }
        .onDisappear {
            sessionController.stopImmediately()
            isSessionActive = false
        }
    }

    private func syncSession(foreground: Bool) {
        _ = sessionController.updateLifecycle(
            swipePhase: swipePhase,
            isAppForeground: foreground
        ) { running in
            Task { @MainActor in isSessionActive = running }
        }
    }
}
