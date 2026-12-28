import AudioToolbox
import AVFoundation
import Foundation
import Network
import UIKit
import VipiCore

/// Active audio output/input route surfaced in `CallScreenView` and fed into `CallHealthClassifier`.
enum CallAudioRoute: Equatable, Hashable, Sendable {
    case earpiece
    case speaker
    case bluetooth(name: String)
    case wiredHeadset(name: String)

    var isBluetooth: Bool {
        if case .bluetooth = self { return true }
        return false
    }

    var displayName: String {
        switch self {
        case .earpiece:
            return String(localized: "iPhone")
        case .speaker:
            return String(localized: "Speaker")
        case .bluetooth(let name):
            return name.isEmpty ? String(localized: "Bluetooth") : name
        case .wiredHeadset(let name):
            return name.isEmpty ? String(localized: "Headphones") : name
        }
    }

    var symbolName: String {
        switch self {
        case .earpiece: return "iphone"
        case .speaker: return "speaker.wave.3.fill"
        case .bluetooth: return "airpodspro"
        case .wiredHeadset: return "headphones"
        }
    }
}

/// Pure pre-encoder PCM analyzer driving local VAD and Bluetooth Zero-PCM fault detection.
struct CallPcmGuardState: Equatable, Sendable {
    /// Linear RMS threshold (~-42 dBFS) separating active speech from quiet room floor.
    static let vadRmsLinearThreshold: Double = 0.008

    private(set) var zeroStreakStartMs: Int64?
    private(set) var localVad = false
    private(set) var zeroPcmFault = false

    @discardableResult
    mutating func ingest(samples: [Int16], nowMs: Int64) -> (localVad: Bool, zeroPcmFault: Bool) {
        guard !samples.isEmpty else {
            return (localVad, zeroPcmFault)
        }
        var allZero = true
        var sumSquares = 0.0
        for sample in samples {
            if sample != 0 { allZero = false }
            let norm = Double(sample) / 32_767.0
            sumSquares += norm * norm
        }
        if allZero {
            if zeroStreakStartMs == nil { zeroStreakStartMs = nowMs }
            localVad = false
            zeroPcmFault = true
        } else {
            zeroStreakStartMs = nil
            zeroPcmFault = false
            let rms = sqrt(sumSquares / Double(samples.count))
            localVad = rms >= Self.vadRmsLinearThreshold
        }
        return (localVad, zeroPcmFault)
    }

    @discardableResult
    mutating func ingestMediaSourceStats(
        audioLevel: Double?,
        energyDelta: Double?,
        durationDelta: Double?,
        isMuted: Bool,
        nowMs: Int64
    ) -> (localVad: Bool, zeroPcmFault: Bool) {
        if isMuted {
            zeroStreakStartMs = nil
            zeroPcmFault = false
            localVad = false
            return (localVad, zeroPcmFault)
        }
        let level = max(0.0, audioLevel ?? 0.0)
        let energy = max(0.0, energyDelta ?? 0.0)
        let duration = max(0.0, durationDelta ?? 0.0)
        if duration > 0.05 && energy <= 0.0 && level <= 0.0 {
            if zeroStreakStartMs == nil { zeroStreakStartMs = nowMs }
            localVad = false
            zeroPcmFault = true
        } else if audioLevel != nil || duration > 0.001 {
            zeroStreakStartMs = nil
            zeroPcmFault = false
            let energyRms = duration > 0.001 ? sqrt(energy / duration) : 0.0
            localVad = max(level, energyRms) >= Self.vadRmsLinearThreshold
        }
        return (localVad, zeroPcmFault)
    }

    func zeroDurationMs(at nowMs: Int64) -> Int64 {
        guard let start = zeroStreakStartMs else { return 0 }
        return max(0, nowMs - start)
    }

    mutating func reset() {
        zeroStreakStartMs = nil
        localVad = false
        zeroPcmFault = false
    }
}

@MainActor protocol CallAudioRouting: AnyObject {
    var currentRoute: CallAudioRoute { get }
    var isSpeakerEnabled: Bool { get }
    var localVad: Bool { get }
    var zeroPcmFault: Bool { get }
    var isNetworkTransitioning: Bool { get }
    var onRouteChanged: ((CallAudioRoute) -> Void)? { get set }
    var onNetworkPathTransition: ((Bool, String) -> Void)? { get set }
    var onAudioInterruptionEnded: ((Bool) -> Void)? { get set }

    func requestRecordPermission() async -> Bool
    func prepareForCall()
    func audioSessionActivatedByCallKit(_ session: AVAudioSession)
    func audioSessionDeactivatedByCallKit(_ session: AVAudioSession)
    func activateSessionDirectlyForFallback()
    func setSpeakerEnabled(_ enabled: Bool)
    func switchToPhoneMic()
    func clearPreferredInput()
    func reconfigureForLiveCallAfterClips()
    var isAudioSessionActiveForHealth: Bool { get }
    func playEarcon(_ cue: CallHealthEarconCue)
    func playFallbackRingCue()
    func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64)
    func ingestMediaSourceTelemetry(
        audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
    )
    func startInstantClipRecording() async throws
    func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)?
    func cancelInstantClipRecording()
    func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void)
    func stopInstantClipPlayback()
    func teardown()
}

extension CallAudioRouting {
    func activateSessionDirectlyForFallback() { prepareForCall() }
    func clearPreferredInput() {}
    func reconfigureForLiveCallAfterClips() {}
    func playFallbackRingCue() {}
    var isAudioSessionActiveForHealth: Bool { true }
    var onAudioInterruptionEnded: ((Bool) -> Void)? {
        get { nil }
        set {}
    }
}

/// Thread-safe `NWPathMonitor` watcher firing proactive make-before-break handoff callbacks.
private final class CallNetworkPathWatcher: @unchecked Sendable {
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.call-network-path")
    private var monitor: NWPathMonitor?
    private var lastInterface: NWInterface.InterfaceType?
    private var lastStatus: NWPath.Status?
    private let onTransition: @Sendable (Bool, String) -> Void

    init(onTransition: @escaping @Sendable (Bool, String) -> Void) {
        self.onTransition = onTransition
    }

    func start() {
        queue.async { [weak self] in
            guard let self, self.monitor == nil else { return }
            let pathMonitor = NWPathMonitor()
            pathMonitor.pathUpdateHandler = { [weak self] path in
                self?.handle(path)
            }
            self.monitor = pathMonitor
            pathMonitor.start(queue: self.queue)
        }
    }

    func stop() {
        queue.async { [weak self] in
            guard let self else { return }
            self.monitor?.cancel()
            self.monitor = nil
            self.lastInterface = nil
            self.lastStatus = nil
        }
    }

    private func handle(_ path: NWPath) {
        let activeInterface = Self.primaryInterface(of: path)
        let summary = Self.describe(interface: activeInterface, status: path.status)
        defer {
            lastInterface = activeInterface
            lastStatus = path.status
        }
        guard let previousStatus = lastStatus else { return }
        if path.status != .satisfied {
            onTransition(true, summary)
        } else if previousStatus != .satisfied || (lastInterface != nil && lastInterface != activeInterface) {
            // Wi-Fi <-> cellular handoff or interface recovery: signal proactive ICE restart window.
            onTransition(true, summary)
            queue.asyncAfter(deadline: .now() + .milliseconds(450)) { [weak self] in
                guard let self, self.monitor != nil, self.lastStatus == .satisfied else { return }
                self.onTransition(false, summary)
            }
        }
    }

    private static func primaryInterface(of path: NWPath) -> NWInterface.InterfaceType? {
        if path.usesInterfaceType(.wifi) { return .wifi }
        if path.usesInterfaceType(.cellular) { return .cellular }
        if path.usesInterfaceType(.wiredEthernet) { return .wiredEthernet }
        return nil
    }

    private static func describe(interface: NWInterface.InterfaceType?, status: NWPath.Status) -> String {
        guard status == .satisfied else { return "offline" }
        switch interface {
        case .wifi: return "wifi"
        case .cellular: return "cellular"
        case .wiredEthernet: return "ethernet"
        default: return "network"
        }
    }
}

/// Manages `AVAudioSession` `.voiceChat` routing, Bluetooth HFP Zero-PCM recovery,
/// `AVAudioEngine` synthesized eyes-free earcons, `NWPathMonitor` proactive handoffs,
/// and Instant Clips compact capture + `0.75×` learner playback.
@MainActor final class CallAudioRouter: NSObject, CallAudioRouting, AVAudioPlayerDelegate {
    /// Strict byte cap for Instant Clips M4A recordings, staying below Android's 34_000-byte wire limit.
    static let maxInstantClipBytes = 32_000

    private(set) var currentRoute: CallAudioRoute = .earpiece
    private(set) var isSpeakerEnabled = false
    private(set) var isNetworkTransitioning = false
    private(set) var isCallKitAudioActive = false
    private(set) var isAudioInterrupted = false
    private var interruptionEndedWithoutResume = false
    private var isCallActive = false
    private var callKitManagedSession = false
    private var earconGeneration: UInt64 = 0
    private var pcmGuard = CallPcmGuardState()
    var localVad: Bool { pcmGuard.localVad }
    var zeroPcmFault: Bool { pcmGuard.zeroPcmFault }
    var isAudioSessionActiveForHealth: Bool { !isAudioInterrupted && (!callKitManagedSession || isCallKitAudioActive) }

    var onRouteChanged: ((CallAudioRoute) -> Void)?
    var onNetworkPathTransition: ((Bool, String) -> Void)?
    var onAudioInterruptionEnded: ((Bool) -> Void)?

    private final class ResourceBox: @unchecked Sendable {
        var routeObserver: NSObjectProtocol?
        var interruptionObserver: NSObjectProtocol?
        var mediaResetObserver: NSObjectProtocol?
        var networkWatcher: CallNetworkPathWatcher?
        var earconEngine: AVAudioEngine?
        var earconPlayer: AVAudioPlayerNode?
        var clipRecorder: AVAudioRecorder?
        var clipRecordingURL: URL?
        var clipPlayer: AVAudioPlayer?
        var coordinatorOwnerID: ObjectIdentifier?

        func teardown() {
            if let ownerID = coordinatorOwnerID {
                AudioSessionCoordinator.releaseOwnerIfDeallocated(ownerID)
                coordinatorOwnerID = nil
            }
            networkWatcher?.stop()
            networkWatcher = nil
            if let routeObserver {
                NotificationCenter.default.removeObserver(routeObserver)
                self.routeObserver = nil
            }
            if let interruptionObserver {
                NotificationCenter.default.removeObserver(interruptionObserver)
                self.interruptionObserver = nil
            }
            if let mediaResetObserver {
                NotificationCenter.default.removeObserver(mediaResetObserver)
                self.mediaResetObserver = nil
            }
            earconPlayer?.stop()
            earconEngine?.stop()
            earconPlayer = nil
            earconEngine = nil
            clipPlayer?.delegate = nil
            clipPlayer?.stop()
            clipPlayer = nil
            clipRecorder?.stop()
            clipRecorder = nil
            if let url = clipRecordingURL {
                try? FileManager.default.removeItem(at: url)
                clipRecordingURL = nil
            }
        }

        deinit { teardown() }
    }

    private let resources = ResourceBox()
    private var routeObserver: NSObjectProtocol? {
        get { resources.routeObserver }
        set { resources.routeObserver = newValue }
    }
    private var interruptionObserver: NSObjectProtocol? {
        get { resources.interruptionObserver }
        set { resources.interruptionObserver = newValue }
    }
    private var mediaResetObserver: NSObjectProtocol? {
        get { resources.mediaResetObserver }
        set { resources.mediaResetObserver = newValue }
    }
    private var networkWatcher: CallNetworkPathWatcher? {
        get { resources.networkWatcher }
        set { resources.networkWatcher = newValue }
    }
    private var earconEngine: AVAudioEngine? {
        get { resources.earconEngine }
        set { resources.earconEngine = newValue }
    }
    private var earconPlayer: AVAudioPlayerNode? {
        get { resources.earconPlayer }
        set { resources.earconPlayer = newValue }
    }
    var clipRecorder: AVAudioRecorder? {
        get { resources.clipRecorder }
        set { resources.clipRecorder = newValue }
    }
    var clipRecordingURL: URL? {
        get { resources.clipRecordingURL }
        set { resources.clipRecordingURL = newValue }
    }
    var clipRecordingStartMs: Int64 = 0
    var clipPlayer: AVAudioPlayer? {
        get { resources.clipPlayer }
        set { resources.clipPlayer = newValue }
    }
    var onClipPlaybackFinished: (@MainActor () -> Void)?

    /// Synchronous helper safe to call from CallKit's `provider(_:perform: CXStartCallAction/CXAnswerCallAction)`
    /// BEFORE `action.fulfill()` so iOS activates `.voiceChat` cleanly.
    nonisolated static func configureVoiceChatSessionSynchronously() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .voiceChat, options: [.allowBluetoothHFP])
        try? session.setPreferredSampleRate(Double(CallEarconSynthesizer.sampleRate))
        try? session.setPreferredIOBufferDuration(0.02)
    }

    deinit {
        resources.teardown()
    }

    func requestRecordPermission() async -> Bool {
        await AVAudioApplication.requestRecordPermission()
    }

    func prepareForCall() {
        isCallActive = true
        resources.coordinatorOwnerID = ObjectIdentifier(self)
        AudioSessionCoordinator.beginCall(owner: self)
        isAudioInterrupted = false
        interruptionEndedWithoutResume = false
        pcmGuard.reset()
        configureVoiceChatSession()
        refreshRoute()
        observeAudioSessionNotifications()
        startNetworkMonitoring()
    }

    func audioSessionActivatedByCallKit(_ session: AVAudioSession) {
        _ = session
        isCallActive = true
        callKitManagedSession = true
        isCallKitAudioActive = true
        isAudioInterrupted = false
        interruptionEndedWithoutResume = false
        resources.coordinatorOwnerID = ObjectIdentifier(self)
        AudioSessionCoordinator.beginCall(owner: self)
        configureVoiceChatSession()
        refreshRoute()
        observeAudioSessionNotifications()
        startNetworkMonitoring()
    }

    func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) {
        _ = session
        isCallKitAudioActive = false
        stopEarconEngine()
        stopInstantClipPlayback()
        cancelInstantClipRecording()
    }

    /// Direct `.voiceChat` activation fallback when CallKit rejects `CXAnswerCallAction`
    /// so answered calls never enter a silent connected state waiting for `didActivate`.
    func activateSessionDirectlyForFallback() {
        isCallActive = true
        callKitManagedSession = false
        isCallKitAudioActive = true
        isAudioInterrupted = false
        interruptionEndedWithoutResume = false
        pcmGuard.reset()
        resources.coordinatorOwnerID = ObjectIdentifier(self)
        AudioSessionCoordinator.beginCall(owner: self)
        let session = AVAudioSession.sharedInstance()
        try? session.setPreferredInput(nil)
        configureVoiceChatSession()
        try? session.setActive(true)
        refreshRoute()
        observeAudioSessionNotifications()
        startNetworkMonitoring()
    }

    func setSpeakerEnabled(_ enabled: Bool) {
        isSpeakerEnabled = enabled
        let session = AVAudioSession.sharedInstance()
        let preservedInput = session.preferredInput
        do {
            try session.overrideOutputAudioPort(enabled ? .speaker : .none)
        } catch {}
        if let preservedInput, session.preferredInput == nil,
            session.availableInputs?.contains(where: { $0.uid == preservedInput.uid }) == true
        {
            try? session.setPreferredInput(preservedInput)
        }
        refreshRoute()
    }

    /// 1-tap BT Zero-PCM route recovery: forces input to the iPhone built-in microphone
    /// and clears a stuck Bluetooth HFP SCO route without dropping the active WebRTC call.
    func switchToPhoneMic() {
        let session = AVAudioSession.sharedInstance()
        recoverFromEndedInterruptionIfOwned()
        try? session.overrideOutputAudioPort(isSpeakerEnabled ? .speaker : .none)
        if let builtInMic = session.availableInputs?.first(where: { $0.portType == .builtInMic }) {
            try? session.setPreferredInput(builtInMic)
        }
        pcmGuard.reset()
        refreshRoute()
    }

    func clearPreferredInput() {
        let session = AVAudioSession.sharedInstance()
        try? session.setPreferredInput(nil)
        refreshRoute()
    }

    func reconfigureForLiveCallAfterClips() {
        cancelInstantClipRecording()
        stopInstantClipPlayback()
        recoverFromEndedInterruptionIfOwned()
        configureVoiceChatSession()
        refreshRoute()
    }

    private func recoverFromEndedInterruptionIfOwned() {
        guard interruptionEndedWithoutResume, !callKitManagedSession || isCallKitAudioActive else { return }
        interruptionEndedWithoutResume = false
        isAudioInterrupted = false
        try? AVAudioSession.sharedInstance().setActive(true)
    }

    func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) {
        pcmGuard.ingest(samples: samples, nowMs: nowMs)
    }

    func ingestMediaSourceTelemetry(
        audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
    ) {
        pcmGuard.ingestMediaSourceStats(
            audioLevel: audioLevel,
            energyDelta: energyDelta,
            durationDelta: durationDelta,
            isMuted: isMuted,
            nowMs: nowMs
        )
    }

    func playFallbackRingCue() {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
    }

    func playEarcon(_ cue: CallHealthEarconCue) {
        let kind: CallEarconKind
        switch cue {
        case .none:
            return
        case .linkPaused:
            kind = .linkPaused
            UIImpactFeedbackGenerator(style: .soft).impactOccurred()
        case .backOnline:
            kind = .backOnline
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        case .micFault:
            kind = .micFault
            UIImpactFeedbackGenerator(style: .soft).impactOccurred()
        }

        // Only play earcons while the call audio session is active and uninterrupted;
        // start `earconEngine` on-demand and tear it down immediately when the buffer finishes.
        guard isAudioSessionActiveForHealth else { return }
        let samples = CallEarconSynthesizer.synthesizeFloat32(kind)
        guard !samples.isEmpty else { return }
        startEarconEngineIfPossible()
        guard let engine = earconEngine, let player = earconPlayer, engine.isRunning,
            let format = AVAudioFormat(
                commonFormat: .pcmFormatFloat32,
                sampleRate: Double(CallEarconSynthesizer.sampleRate),
                channels: 1,
                interleaved: false
            ),
            let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples.count)),
            let channel = buffer.floatChannelData?[0]
        else { return }

        buffer.frameLength = AVAudioFrameCount(samples.count)
        for index in samples.indices {
            channel[index] = samples[index]
        }
        earconGeneration &+= 1
        let generation = earconGeneration
        player.stop()
        player.scheduleBuffer(buffer, at: nil, options: .interrupts, completionCallbackType: .dataPlayedBack) {
            [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self, self.earconGeneration == generation else { return }
                self.stopEarconEngine()
            }
        }
        player.play()
    }

    func teardown() {
        isCallActive = false
        stopNetworkMonitoring()
        if let routeObserver {
            NotificationCenter.default.removeObserver(routeObserver)
            self.routeObserver = nil
        }
        if let interruptionObserver {
            NotificationCenter.default.removeObserver(interruptionObserver)
            self.interruptionObserver = nil
        }
        if let mediaResetObserver {
            NotificationCenter.default.removeObserver(mediaResetObserver)
            self.mediaResetObserver = nil
        }
        stopEarconEngine()
        stopInstantClipPlayback()
        cancelInstantClipRecording()
        pcmGuard.reset()
        isSpeakerEnabled = false
        isNetworkTransitioning = false
        isAudioInterrupted = false
        interruptionEndedWithoutResume = false
        let wasCallKitManaged = callKitManagedSession
        callKitManagedSession = false
        isCallKitAudioActive = false
        let session = AVAudioSession.sharedInstance()
        try? session.setPreferredInput(nil)
        try? session.overrideOutputAudioPort(.none)
        // Let CallKit deactivate the call's AVAudioSession when CallKit owns it; only deactivate
        // directly if CallKit never activated this session.
        if !wasCallKitManaged {
            try? session.setActive(false, options: .notifyOthersOnDeactivation)
            try? session.setCategory(.ambient, mode: .default)
        }
        AudioSessionCoordinator.endCall(owner: self)
        resources.coordinatorOwnerID = nil
    }

    // MARK: - Private Audio Session & Engine Setup

    func configureVoiceChatSession() {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(
                .playAndRecord,
                mode: .voiceChat,
                options: [.allowBluetoothHFP]
            )
            try session.setPreferredSampleRate(Double(CallEarconSynthesizer.sampleRate))
            try session.setPreferredIOBufferDuration(0.02)
            if isSpeakerEnabled {
                try session.overrideOutputAudioPort(.speaker)
            }
        } catch {}
    }

    static func shouldClearPreferredInput(
        preferredUID: String?, availableUIDs: Set<String>?, reason: AVAudioSession.RouteChangeReason
    ) -> Bool {
        guard reason == .oldDeviceUnavailable, let preferredUID else { return false }
        guard let availableUIDs else { return true }
        return !availableUIDs.contains(preferredUID)
    }

    private func observeAudioSessionNotifications() {
        let session = AVAudioSession.sharedInstance()
        if routeObserver == nil {
            routeObserver = NotificationCenter.default.addObserver(
                forName: AVAudioSession.routeChangeNotification,
                object: session,
                queue: .main
            ) { [weak self] note in
                let rawReason = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
                Task { @MainActor [weak self] in
                    guard let self, self.isCallActive else { return }
                    let currentSession = AVAudioSession.sharedInstance()
                    if let rawReason, let reason = AVAudioSession.RouteChangeReason(rawValue: rawReason) {
                        let availableUIDs = currentSession.availableInputs.map { Set($0.map(\.uid)) }
                        if Self.shouldClearPreferredInput(
                            preferredUID: currentSession.preferredInput?.uid,
                            availableUIDs: availableUIDs,
                            reason: reason
                        ) {
                            try? currentSession.setPreferredInput(nil)
                        }
                    }
                    self.refreshRoute()
                }
            }
        }
        if interruptionObserver == nil {
            interruptionObserver = NotificationCenter.default.addObserver(
                forName: AVAudioSession.interruptionNotification,
                object: session,
                queue: .main
            ) { [weak self] note in
                let rawType = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
                let rawOptions = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                Task { @MainActor [weak self] in
                    guard let self, self.isCallActive, let rawType,
                        let type = AVAudioSession.InterruptionType(rawValue: rawType)
                    else {
                        return
                    }
                    switch type {
                    case .began:
                        self.isAudioInterrupted = true
                        self.interruptionEndedWithoutResume = false
                        self.stopEarconEngine()
                        self.pcmGuard.reset()
                    case .ended:
                        let rawShouldResume = AVAudioSession.InterruptionOptions(rawValue: rawOptions)
                            .contains(.shouldResume)
                        let canResume = rawShouldResume && (!self.callKitManagedSession || self.isCallKitAudioActive)
                        if canResume {
                            self.isAudioInterrupted = false
                            self.interruptionEndedWithoutResume = false
                            self.configureVoiceChatSession()
                            try? AVAudioSession.sharedInstance().setActive(true)
                            self.refreshRoute()
                        } else if !rawShouldResume {
                            self.interruptionEndedWithoutResume = true
                        }
                        self.onAudioInterruptionEnded?(canResume)
                    @unknown default:
                        break
                    }
                }
            }
        }
        if mediaResetObserver == nil {
            mediaResetObserver = NotificationCenter.default.addObserver(
                forName: AVAudioSession.mediaServicesWereResetNotification,
                object: session,
                queue: .main
            ) { [weak self] _ in
                Task { @MainActor [weak self] in
                    guard let self, self.isCallActive else { return }
                    self.stopEarconEngine()
                    self.stopInstantClipPlayback()
                    self.cancelInstantClipRecording()
                    self.pcmGuard.reset()
                    self.configureVoiceChatSession()
                    self.refreshRoute()
                }
            }
        }
    }

    static func resolveRoute(outputs: [(portType: AVAudioSession.Port, portName: String)]) -> (
        route: CallAudioRoute, isSpeaker: Bool
    ) {
        if let bt = outputs.first(where: {
            $0.portType == .bluetoothHFP || $0.portType == .bluetoothA2DP || $0.portType == .bluetoothLE
        }) {
            return (.bluetooth(name: bt.portName), false)
        } else if let wired = outputs.first(where: {
            $0.portType == .headphones || $0.portType == .headsetMic || $0.portType == .usbAudio
                || $0.portType == .carAudio
        }) {
            return (.wiredHeadset(name: wired.portName), false)
        } else if outputs.contains(where: { $0.portType == .builtInSpeaker }) {
            return (.speaker, true)
        } else {
            return (.earpiece, false)
        }
    }

    private func refreshRoute() {
        let outputs = AVAudioSession.sharedInstance().currentRoute.outputs
        let (resolved, speaker) = Self.resolveRoute(outputs: outputs.map { ($0.portType, $0.portName) })
        isSpeakerEnabled = speaker
        if resolved != currentRoute {
            currentRoute = resolved
            onRouteChanged?(resolved)
        }
    }

    private func startEarconEngineIfPossible() {
        if let engine = earconEngine, engine.isRunning { return }
        let engine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        guard
            let format = AVAudioFormat(
                commonFormat: .pcmFormatFloat32,
                sampleRate: Double(CallEarconSynthesizer.sampleRate),
                channels: 1,
                interleaved: false
            )
        else { return }
        engine.attach(player)
        engine.connect(player, to: engine.mainMixerNode, format: format)
        engine.prepare()
        do {
            try engine.start()
            earconEngine = engine
            earconPlayer = player
        } catch {
            earconEngine = nil
            earconPlayer = nil
        }
    }

    private func stopEarconEngine() {
        earconPlayer?.stop()
        earconEngine?.stop()
        earconPlayer = nil
        earconEngine = nil
    }

    private func startNetworkMonitoring() {
        guard networkWatcher == nil else { return }
        let watcher = CallNetworkPathWatcher { [weak self] transitioning, summary in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.isNetworkTransitioning = transitioning
                self.onNetworkPathTransition?(transitioning, summary)
            }
        }
        networkWatcher = watcher
        watcher.start()
    }

    private func stopNetworkMonitoring() {
        networkWatcher?.stop()
        networkWatcher = nil
    }
}
