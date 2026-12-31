import AVFAudio
import Observation
import SwiftUI
import UIKit

/// Lightweight playback progress bus so a collapsible caption card rendered below a compact
/// voice bubble can highlight the active spoken segment without expanding or altering the bubble.
@MainActor @Observable final class VoiceNotePlaybackMonitor {
    static let shared = VoiceNotePlaybackMonitor()
    private(set) var activeAttachmentID: String?
    private(set) var isPlaying = false
    @ObservationIgnored private var elapsedProvider: (@MainActor () -> Double)?

    func attach(attachmentID: String, isPlaying: Bool, elapsed: @escaping @MainActor () -> Double) {
        activeAttachmentID = attachmentID
        self.isPlaying = isPlaying
        elapsedProvider = elapsed
    }

    func detach(attachmentID: String) {
        guard activeAttachmentID == attachmentID else { return }
        activeAttachmentID = nil
        isPlaying = false
        elapsedProvider = nil
    }

    func elapsedSeconds(for attachmentID: String) -> Double? {
        guard activeAttachmentID == attachmentID, let elapsedProvider else { return nil }
        return elapsedProvider()
    }
}

/// Voice recording and draft previews can share the same in-process audio handoff.
@MainActor enum VoiceAudioHandoff {
    private static weak var owner: AnyObject?
    private static var yieldCurrent: (() -> Void)?

    static var hasActiveOwner: Bool { owner != nil }
    static func owns(_ candidate: AnyObject) -> Bool { owner === candidate }
    static func claim(_ candidate: AnyObject, onYield: @escaping () -> Void) {
        if !owns(candidate) { stopCurrent() }
        owner = candidate
        yieldCurrent = onYield
    }
    static func release(_ candidate: AnyObject) {
        guard owns(candidate) else { return }
        owner = nil
        yieldCurrent = nil
    }
    static func stopCurrent() {
        let previous = yieldCurrent
        owner = nil
        yieldCurrent = nil
        previous?()
    }
}

/// Hardware adapter for proximity-sensor earpiece routing during voice-note playback.
@MainActor protocol VoiceNoteProximityAdapting: AnyObject {
    var isProximityMonitoringEnabled: Bool { get set }
    var proximityState: Bool { get }
    var hasExternalAudioOutput: Bool { get }
    func applyAudioRoute(earpiece: Bool) throws
}

/// Production iOS adapter using `UIDevice` proximity monitoring and `AVAudioSession` routing.
@MainActor final class SystemVoiceNoteProximityAdapter: VoiceNoteProximityAdapting {
    var isProximityMonitoringEnabled: Bool {
        get { UIDevice.current.isProximityMonitoringEnabled }
        set { UIDevice.current.isProximityMonitoringEnabled = newValue }
    }

    var proximityState: Bool { UIDevice.current.proximityState }

    var hasExternalAudioOutput: Bool {
        let externalPorts: Set<AVAudioSession.Port> = [
            .bluetoothA2DP, .bluetoothHFP, .bluetoothLE, .headphones, .usbAudio, .carAudio, .airPlay, .HDMI
        ]
        return AVAudioSession.sharedInstance().currentRoute.outputs.contains { externalPorts.contains($0.portType) }
    }

    func applyAudioRoute(earpiece: Bool) throws {
        let session = AVAudioSession.sharedInstance()
        if earpiece {
            // `.playAndRecord` without `.defaultToSpeaker` routes directly to the iPhone earpiece.
            try session.setCategory(.playAndRecord, mode: .voiceChat, options: [])
            try? session.overrideOutputAudioPort(.none)
        } else {
            try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
        }
        AudioSessionCoordinator.markNonCallAudioActivated()
        try session.setActive(true)
    }
}

/// Conversation-scoped voice-note playback controller that survives `LazyVStack` row recycling,
/// drives the pinned mini-player bar when the playing bubble scrolls off-screen, and routes
/// active playback to the iPhone earpiece when held to the ear.
@MainActor @Observable final class VoiceNotePlaybackController {
    private final class WeakControllerBox {
        weak var value: VoiceNotePlaybackController?
        init(_ value: VoiceNotePlaybackController) { self.value = value }
    }
    private static var activeControllers: [ObjectIdentifier: WeakControllerBox] = [:]

    static func stopAll() {
        var live: [ObjectIdentifier: WeakControllerBox] = [:]
        for (id, box) in activeControllers {
            if let controller = box.value {
                controller.stop(persistPosition: false)
                live[id] = box
            }
        }
        activeControllers = live
        VoiceWaveformStore.clearMemoryCache()
    }

    let player: VoiceNotePlayer
    private(set) var activeAttachmentID: String?
    private(set) var activeMessageID: UUID?
    private(set) var activeSenderName: String?
    private(set) var activeDurationHint: Double = 0
    private(set) var activeWaveform: [Float]?
    private(set) var visibleAttachmentIDs = Set<String>()
    private(set) var state: VoiceNotePlayer.State = .idle
    private(set) var duration: Double = 0
    private(set) var playbackRate: Float = 1.0
    private(set) var isEarpieceRouted = false
    private(set) var isProximityMonitoringActive = false

    @ObservationIgnored private let proximityAdapter: any VoiceNoteProximityAdapting
    @ObservationIgnored private var activeLoad: (@MainActor () async throws -> URL)?
    @ObservationIgnored private var activeSavePosition: ((Double, Double) -> Void)?
    @ObservationIgnored private var activeClearPosition: (() -> Void)?
    @ObservationIgnored private var activeOnWaveform: (([Float]) -> Void)?
    @ObservationIgnored private var activeOnFinished: ((Float) -> Void)?

    private final class ObserverBox: @unchecked Sendable {
        var proximityObserver: NSObjectProtocol?
        var routeObserver: NSObjectProtocol?
        var interruptionObserver: NSObjectProtocol?
        var disableSystemProximityOnDeinit = false

        func teardown() {
            if let proximityObserver {
                NotificationCenter.default.removeObserver(proximityObserver)
                self.proximityObserver = nil
            }
            if let routeObserver {
                NotificationCenter.default.removeObserver(routeObserver)
                self.routeObserver = nil
            }
            if let interruptionObserver {
                NotificationCenter.default.removeObserver(interruptionObserver)
                self.interruptionObserver = nil
            }
            if disableSystemProximityOnDeinit {
                disableSystemProximityOnDeinit = false
                Task { @MainActor in
                    UIDevice.current.isProximityMonitoringEnabled = false
                }
            }
        }

        deinit { teardown() }
    }

    @ObservationIgnored private let observers = ObserverBox()

    init(
        player: VoiceNotePlayer? = nil,
        proximityAdapter: (any VoiceNoteProximityAdapting)? = nil
    ) {
        self.player = player ?? VoiceNotePlayer()
        self.proximityAdapter = proximityAdapter ?? SystemVoiceNoteProximityAdapter()
        wirePlayer()
        installObservers()
        Self.activeControllers = Self.activeControllers.filter { $0.value.value != nil }
        Self.activeControllers[ObjectIdentifier(self)] = WeakControllerBox(self)
    }

    deinit {
        observers.teardown()
    }

    var isActive: Bool {
        activeAttachmentID != nil && (state == .playing || state == .paused || state == .loading)
    }

    var shouldShowMiniPlayer: Bool {
        guard let activeAttachmentID, isActive else { return false }
        return !visibleAttachmentIDs.contains(activeAttachmentID)
    }

    var elapsed: Double { player.elapsed }

    var effectiveDuration: Double { duration > 0 ? duration : activeDurationHint }

    func state(for attachmentID: String) -> VoiceNotePlayer.State {
        activeAttachmentID == attachmentID ? state : .idle
    }

    func duration(for attachmentID: String, fallback: Double) -> Double {
        guard activeAttachmentID == attachmentID else { return fallback }
        return duration > 0 ? duration : fallback
    }

    func elapsed(for attachmentID: String, fallback: Double) -> Double {
        activeAttachmentID == attachmentID ? player.elapsed : fallback
    }

    func showsSpeedControl(for attachmentID: String) -> Bool {
        activeAttachmentID == attachmentID && (state == .playing || state == .paused)
    }

    func markVisible(_ attachmentID: String) {
        visibleAttachmentIDs.insert(attachmentID)
    }

    /// Removes the bubble from the visible set WITHOUT stopping playback so scrolling never kills audio.
    func markHidden(_ attachmentID: String) {
        visibleAttachmentIDs.remove(attachmentID)
    }

    func toggle(
        attachmentID: String,
        messageID: UUID?,
        senderName: String?,
        durationHint: Double,
        initialPosition: Double,
        savePosition: @escaping (Double, Double) -> Void,
        clearPosition: @escaping () -> Void,
        onWaveform: (([Float]) -> Void)? = nil,
        onFinished: ((Float) -> Void)?,
        load: @escaping @MainActor () async throws -> URL
    ) {
        if activeAttachmentID == attachmentID {
            activeLoad = load
            activeSavePosition = savePosition
            activeClearPosition = clearPosition
            activeOnWaveform = onWaveform
            activeOnFinished = onFinished
            if let senderName { activeSenderName = senderName }
            if let messageID { activeMessageID = messageID }
            if durationHint > 0 { activeDurationHint = durationHint }
            player.toggle(load: load)
            return
        }
        prepareForNewAttachment(
            attachmentID: attachmentID,
            messageID: messageID,
            senderName: senderName,
            durationHint: durationHint,
            initialPosition: initialPosition,
            savePosition: savePosition,
            clearPosition: clearPosition,
            onWaveform: onWaveform,
            onFinished: onFinished,
            load: load
        )
        player.toggle(load: load)
    }

    func startAutoPlay(
        attachmentID: String,
        messageID: UUID?,
        senderName: String?,
        durationHint: Double,
        initialPosition: Double,
        rate: Float,
        savePosition: @escaping (Double, Double) -> Void,
        clearPosition: @escaping () -> Void,
        onWaveform: (([Float]) -> Void)? = nil,
        onFinished: ((Float) -> Void)?,
        load: @escaping @MainActor () async throws -> URL
    ) {
        if activeAttachmentID != attachmentID {
            prepareForNewAttachment(
                attachmentID: attachmentID,
                messageID: messageID,
                senderName: senderName,
                durationHint: durationHint,
                initialPosition: initialPosition,
                savePosition: savePosition,
                clearPosition: clearPosition,
                onWaveform: onWaveform,
                onFinished: onFinished,
                load: load
            )
        }
        player.startAutoPlay(rate: rate, load: load)
    }

    func toggleActive() {
        guard let activeLoad else { return }
        player.toggle(load: activeLoad)
    }

    func seekActive(to seconds: Double) {
        guard activeAttachmentID != nil else { return }
        player.seek(to: seconds, duration: effectiveDuration)
    }

    func seek(
        attachmentID: String,
        to seconds: Double,
        duration expectedDuration: Double,
        savePosition: @escaping (Double, Double) -> Void
    ) {
        if activeAttachmentID == attachmentID {
            player.seek(to: seconds, duration: expectedDuration)
        } else if seconds.isFinite, expectedDuration > 0 {
            let clamped = min(max(0, seconds), expectedDuration)
            savePosition(clamped, expectedDuration)
        }
    }

    func cycleSpeed() {
        player.cycleSpeed()
        playbackRate = player.playbackRate
    }

    func stop(persistPosition: Bool = true) {
        let previousID = activeAttachmentID
        disableProximityMonitoring()
        player.clear(persistPosition: persistPosition)
        if let previousID {
            VoiceNotePlaybackMonitor.shared.detach(attachmentID: previousID)
        }
        activeAttachmentID = nil
        activeMessageID = nil
        activeSenderName = nil
        activeDurationHint = 0
        activeWaveform = nil
        activeLoad = nil
        activeSavePosition = nil
        activeClearPosition = nil
        activeOnWaveform = nil
        activeOnFinished = nil
        state = .idle
        duration = 0
        playbackRate = player.playbackRate
    }

    func handleAvailabilityChanged(_ allowed: Bool) {
        if !allowed {
            stop(persistPosition: false)
        }
    }

    func handleScenePhaseChanged(active: Bool) {
        if !active {
            disableProximityMonitoring()
            player.yieldPlayback()
        }
    }

    func handleProximityStateChanged() {
        updateProximityMonitoringAndRoute()
    }

    func handleAudioRouteChanged() {
        updateProximityMonitoringAndRoute()
    }

    private func prepareForNewAttachment(
        attachmentID: String,
        messageID: UUID?,
        senderName: String?,
        durationHint: Double,
        initialPosition: Double,
        savePosition: @escaping (Double, Double) -> Void,
        clearPosition: @escaping () -> Void,
        onWaveform: (([Float]) -> Void)? = nil,
        onFinished: ((Float) -> Void)?,
        load: @escaping @MainActor () async throws -> URL
    ) {
        if let previousID = activeAttachmentID {
            player.clear(persistPosition: true)
            VoiceNotePlaybackMonitor.shared.detach(attachmentID: previousID)
        }
        activeAttachmentID = attachmentID
        activeMessageID = messageID
        activeSenderName = senderName
        activeDurationHint = durationHint
        activeWaveform = VoiceWaveformStore.load(attachmentID: attachmentID)
        activeLoad = load
        activeSavePosition = savePosition
        activeClearPosition = clearPosition
        activeOnWaveform = onWaveform
        activeOnFinished = onFinished
        duration = 0
        if initialPosition > 0 {
            player.seedSavedPosition(initialPosition, duration: durationHint)
        }
    }

    private func wirePlayer() {
        player.configureAudioSession = { [weak self] in
            guard let self else { return }
            let useEarpiece = !self.proximityAdapter.hasExternalAudioOutput && self.proximityAdapter.proximityState
            try self.proximityAdapter.applyAudioRoute(earpiece: useEarpiece)
            self.isEarpieceRouted = useEarpiece
        }
        player.onWaveformExtracted = { [weak self] peaks in
            guard let self else { return }
            self.activeWaveform = peaks
            self.activeOnWaveform?(peaks)
        }
        player.onPositionSnapshot = { [weak self] pos, total in
            self?.activeSavePosition?(pos, total)
        }
        player.onFinishedSuccessfully = { [weak self] rate in
            guard let self else { return }
            let finishedCallback = self.activeOnFinished
            self.activeClearPosition?()
            self.disableProximityMonitoring()
            if let id = self.activeAttachmentID {
                VoiceNotePlaybackMonitor.shared.detach(attachmentID: id)
            }
            finishedCallback?(rate)
        }
        player.onRateChanged = { [weak self] rate in
            self?.playbackRate = rate
        }
        player.onStateChanged = { [weak self] nextState in
            guard let self else { return }
            self.state = nextState
            self.duration = self.player.duration
            self.playbackRate = self.player.playbackRate
            self.syncPlaybackMonitor(for: nextState)
            self.updateProximityMonitoringAndRoute()
        }
    }

    private func syncPlaybackMonitor(for nextState: VoiceNotePlayer.State) {
        guard let attachmentID = activeAttachmentID else { return }
        switch nextState {
        case .playing:
            VoiceNotePlaybackMonitor.shared.attach(attachmentID: attachmentID, isPlaying: true) { [weak player] in
                player?.elapsed ?? 0
            }
        case .paused:
            VoiceNotePlaybackMonitor.shared.attach(attachmentID: attachmentID, isPlaying: false) { [weak player] in
                player?.elapsed ?? 0
            }
        case .idle, .finished, .failed, .loading:
            VoiceNotePlaybackMonitor.shared.detach(attachmentID: attachmentID)
        }
    }

    private func updateProximityMonitoringAndRoute() {
        let shouldMonitor = state == .playing && !proximityAdapter.hasExternalAudioOutput
        if proximityAdapter.isProximityMonitoringEnabled != shouldMonitor {
            proximityAdapter.isProximityMonitoringEnabled = shouldMonitor
        }
        isProximityMonitoringActive = shouldMonitor
        observers.disableSystemProximityOnDeinit =
            shouldMonitor && (proximityAdapter is SystemVoiceNoteProximityAdapter)

        guard state == .playing else {
            isEarpieceRouted = false
            return
        }
        let wantsEarpiece = shouldMonitor && proximityAdapter.proximityState
        if wantsEarpiece != isEarpieceRouted {
            do {
                try proximityAdapter.applyAudioRoute(earpiece: wantsEarpiece)
                isEarpieceRouted = wantsEarpiece
            } catch {
                // Keep playback running on current route if audio session reconfiguration is rejected.
                _ = error
            }
        }
    }

    private func disableProximityMonitoring() {
        if proximityAdapter.isProximityMonitoringEnabled {
            proximityAdapter.isProximityMonitoringEnabled = false
        }
        isProximityMonitoringActive = false
        isEarpieceRouted = false
        observers.disableSystemProximityOnDeinit = false
    }

    private func installObservers() {
        observers.proximityObserver = NotificationCenter.default.addObserver(
            forName: UIDevice.proximityStateDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.handleProximityStateChanged()
            }
        }
        observers.routeObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.handleAudioRouteChanged()
            }
        }
        observers.interruptionObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] note in
            let type = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            guard type == AVAudioSession.InterruptionType.began.rawValue else { return }
            Task { @MainActor [weak self] in
                self?.disableProximityMonitoring()
                self?.player.yieldPlayback()
            }
        }
    }
}

/// Compact pinned bar shown at the top of a conversation when a playing voice note scrolls off-screen.
struct VoiceNoteMiniPlayerBar: View {
    let controller: VoiceNotePlaybackController
    var onJumpToMessage: ((UUID) -> Void)? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.vipiThemeId) private var themeId

    private func formatTime(_ seconds: Double) -> String {
        Duration.seconds(Int(max(0, seconds))).formatted(.time(pattern: .minuteSecond))
    }

    var body: some View {
        if controller.shouldShowMiniPlayer {
            HStack(spacing: 8) {
                Button {
                    controller.toggleActive()
                } label: {
                    Group {
                        if controller.state == .loading {
                            ProgressView()
                        } else {
                            Image(systemName: controller.state == .playing ? "pause.fill" : "play.fill")
                                .font(.body.weight(.semibold))
                        }
                    }
                    .foregroundStyle(VipiPalette.color(.action, theme: themeId))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(
                    Text(controller.state == .playing ? "Pause voice message" : "Play voice message")
                )
                .accessibilityIdentifier("voice-mini-player-toggle")

                TimelineView(
                    .animation(
                        minimumInterval: reduceMotion ? 0.25 : 1.0 / 15.0,
                        paused: controller.state != .playing)
                ) { context in
                    let total = max(0, controller.effectiveDuration)
                    let elapsed = min(max(0, controller.elapsed), total)
                    let progress = total > 0 ? min(max(elapsed / total, 0), 1) : 0
                    let miniPeaks =
                        controller.activeWaveform
                        ?? VoiceWaveformExtractor.fallbackEnvelope(
                            attachmentID: controller.activeAttachmentID ?? "mini",
                            durationMillis: total > 0 ? Int64(total * 1000) : nil
                        )
                    Button {
                        if let id = controller.activeMessageID {
                            onJumpToMessage?(id)
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 5) {
                                if controller.isEarpieceRouted {
                                    Image(systemName: "ear.and.waveform")
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(VipiPalette.color(.waveformPlayed, theme: themeId))
                                }
                                Text(controller.activeSenderName ?? String(localized: "Voice message"))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                    .lineLimit(1)
                                Spacer(minLength: 4)
                                Text(verbatim: "\(formatTime(elapsed)) / \(formatTime(total))")
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            VoiceWaveformBarsView(
                                peaks: miniPeaks,
                                progress: progress,
                                isPlaying: controller.state == .playing,
                                barCount: VoiceWaveformExtractor.miniBarCount,
                                playedColor: VipiDesign.waveformPlayed(false, theme: themeId),
                                unplayedColor: VipiDesign.waveformUnplayed(false, theme: themeId),
                                barWidth: 2.0,
                                animationPhase: context.date.timeIntervalSinceReferenceDate
                            )
                            .frame(height: 16)
                        }
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(onJumpToMessage == nil || controller.activeMessageID == nil)
                }

                let speedLabel = VoiceNotePlayer.speedLabel(for: controller.playbackRate)
                Button {
                    controller.cycleSpeed()
                } label: {
                    Text(verbatim: speedLabel)
                        .font(.caption2.weight(.semibold).monospacedDigit())
                        .foregroundStyle(VipiDesign.ink)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(VipiDesign.subdued, in: Capsule())
                        .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(Text("Playback speed"))
                .accessibilityValue(Text(verbatim: speedLabel))
                .accessibilityIdentifier("voice-mini-player-speed")

                Button {
                    controller.stop(persistPosition: true)
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(Text("Stop voice message"))
                .accessibilityIdentifier("voice-mini-player-close")
            }
            .padding(.horizontal, 8)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
            )
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .vipiBannerTransition()
            .accessibilityIdentifier("voice-note-mini-player")
        }
    }
}
