import SwiftUI
import AVFAudio
import Observation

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

/// Owns one decoded note and its temporary plaintext file only while that row is in use.
@MainActor final class VoiceNotePlayer: NSObject, ObservableObject, @preconcurrency AVAudioPlayerDelegate {
    private final class SendableAudioPlayer: @unchecked Sendable {
        let player: AVAudioPlayer
        init(_ player: AVAudioPlayer) { self.player = player }
    }
    enum State { case idle, loading, playing, paused, finished, failed }
    static let speedOptions: [Float] = [1.0, 0.75, 1.5]
    @Published private(set) var state = State.idle {
        didSet {
            if state != oldValue { onStateChanged?(state) }
        }
    }
    @Published private(set) var duration = 0.0
    @Published private(set) var playbackRate: Float = 1.0 {
        didSet {
            if abs(playbackRate - oldValue) >= 0.001 { onRateChanged?(playbackRate) }
        }
    }
    private var savedPosition = 0.0
    private var player: AVAudioPlayer?
    private var file: URL?
    private var opening: Task<Void, Never>?
    private var ownsAudioSession = false
    nonisolated(unsafe) private var routeObserver: NSObjectProtocol?
    var onPositionSnapshot: ((Double, Double) -> Void)?
    var onFinishedSuccessfully: ((Float) -> Void)?
    var onStateChanged: ((State) -> Void)?
    var onRateChanged: ((Float) -> Void)?
    var configureAudioSession: (() throws -> Void)?
    var elapsed: Double { player?.currentTime ?? savedPosition }
    var showsSpeedControl: Bool { state == .playing || state == .paused }

    override init() {
        super.init()
        routeObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] note in
            let reason = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            guard reason == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue else { return }
            Task { @MainActor [weak self] in
                self?.pause()
            }
        }
    }

    deinit {
        if let routeObserver {
            NotificationCenter.default.removeObserver(routeObserver)
        }
    }

    func seedSavedPosition(_ seconds: Double, duration expectedDuration: Double = 0) {
        guard state == .idle, seconds.isFinite, seconds > 0 else { return }
        if expectedDuration > 0, seconds >= expectedDuration - VoicePlaybackResumeStore.completionTailMarginSeconds {
            return
        }
        objectWillChange.send()
        savedPosition = seconds
    }

    func seek(to seconds: Double, duration expectedDuration: Double = 0) {
        let total = max(duration, expectedDuration)
        guard seconds.isFinite, total > 0 else { return }
        let clamped = min(max(0, seconds), total)
        objectWillChange.send()
        savedPosition = clamped
        if let player {
            player.currentTime = clamped
        }
        onPositionSnapshot?(clamped, total)
    }

    func startAutoPlay(rate: Float = 1.0, load: @escaping @MainActor () async throws -> URL) {
        guard state != .playing, state != .loading else { return }
        if Self.speedOptions.contains(where: { abs($0 - rate) < 0.01 }) {
            playbackRate = rate
        }
        toggle(load: load)
    }

    static func speedLabel(for rate: Float) -> String {
        if abs(rate - 0.75) < 0.01 { return "0.75×" }
        if abs(rate - 1.5) < 0.01 { return "1.5×" }
        return "1×"
    }

    func cycleSpeed() {
        let currentIndex = Self.speedOptions.firstIndex { abs($0 - playbackRate) < 0.01 } ?? 0
        let nextRate = Self.speedOptions[(currentIndex + 1) % Self.speedOptions.count]
        playbackRate = nextRate
        if let player {
            player.enableRate = true
            player.rate = nextRate
        }
    }

    func toggle(load: @escaping @MainActor () async throws -> URL) {
        if state == .playing {
            pause()
            return
        }
        guard state != .loading, AudioSessionCoordinator.canStartNonCallAudio() else { return }
        VoiceAudioHandoff.claim(self) { [weak self] in self?.yieldPlayback() }
        if state == .finished { savedPosition = 0 }
        if player != nil {
            start()
            return
        }
        state = .loading
        opening = Task { [weak self] in
            do {
                let url = try await load()
                guard let self, !Task.isCancelled, VoiceAudioHandoff.owns(self) else {
                    try? FileManager.default.removeItem(at: url)
                    return
                }
                self.file = url
                let desiredRate = self.playbackRate
                let prepared = try await Task.detached(priority: .userInitiated) { () -> SendableAudioPlayer in
                    try Task.checkCancellation()
                    let decoded = try AVAudioPlayer(contentsOf: url)
                    guard decoded.duration.isFinite, decoded.duration > 0 else {
                        throw MediaCryptography.Failure.invalidFile
                    }
                    decoded.enableRate = true
                    decoded.rate = desiredRate
                    decoded.prepareToPlay()
                    return SendableAudioPlayer(decoded)
                }.value
                guard !Task.isCancelled, VoiceAudioHandoff.owns(self), self.state == .loading, self.file == url else {
                    prepared.player.stop()
                    return
                }
                let decoded = prepared.player
                self.player = decoded
                decoded.delegate = self
                decoded.enableRate = true
                decoded.rate = self.playbackRate
                self.duration = decoded.duration
                decoded.currentTime = min(self.savedPosition, decoded.duration)
                self.start()
            } catch {
                guard let self, !Task.isCancelled else { return }
                self.fail()
            }
        }
    }
    private func start() {
        guard let player, AudioSessionCoordinator.canStartNonCallAudio() else { return }
        do {
            if let configureAudioSession {
                try configureAudioSession()
            } else {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
                AudioSessionCoordinator.markNonCallAudioActivated()
                try session.setActive(true)
            }
            ownsAudioSession = true
            player.enableRate = true
            player.rate = playbackRate
            guard player.play() else { throw MediaCryptography.Failure.invalidFile }
            state = .playing
        } catch { fail() }
    }
    private func releaseAudio() {
        if ownsAudioSession {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
            ownsAudioSession = false
        }
    }
    private func pause() {
        guard state == .playing else { return }
        player?.pause()
        savedPosition = elapsed
        state = .paused
        releaseAudio()
        if duration > 0 {
            onPositionSnapshot?(savedPosition, duration)
        }
    }
    private func releaseFile() {
        opening?.cancel()
        opening = nil
        player?.delegate = nil
        player?.stop()
        player = nil
        if let file {
            try? FileManager.default.removeItem(at: file)
            self.file = nil
        }
        releaseAudio()
        VoiceAudioHandoff.release(self)
    }
    func yieldPlayback() {
        if state == .playing { pause() }
        releaseFile()
        if state == .loading { state = .idle }
    }
    func clear(persistPosition: Bool = true) {
        if persistPosition, (state == .playing || state == .paused), duration > 0 {
            onPositionSnapshot?(elapsed, duration)
        }
        releaseFile()
        savedPosition = 0
        duration = 0
        playbackRate = 1.0
        state = .idle
    }
    private func fail() {
        releaseFile()
        state = .failed
    }
    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        guard player === self.player else { return }
        savedPosition = flag ? player.duration : player.currentTime
        let completedRate = playbackRate
        releaseFile()
        state = flag ? .finished : .failed
        if flag {
            onFinishedSuccessfully?(completedRate)
        }
    }
    func audioPlayerDecodeErrorDidOccur(_ player: AVAudioPlayer, error: Error?) {
        if player === self.player { fail() }
    }
}

struct InlineVoiceNote: View {
    let manifest: AttachmentManifest
    let available: Bool
    var vault: MessageVault? = nil
    var autoAdvance: VoiceNoteAutoAdvanceCoordinator? = nil
    var messageID: UUID? = nil
    var senderName: String? = nil
    var onFinished: ((Float) -> Void)? = nil
    let load: @MainActor () async throws -> URL
    @Environment(VoiceNotePlaybackController.self) private var conversationController: VoiceNotePlaybackController?
    @StateObject private var playback = VoiceNotePlayer()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var appeared = false
    @State private var resumedPosition = 0.0

    private var effectiveState: VoiceNotePlayer.State {
        if let controller = conversationController {
            return controller.state(for: manifest.id)
        }
        return playback.state
    }

    private var effectiveDuration: Double {
        let fallback = Double(manifest.durationMillis ?? 0) / 1000
        if let controller = conversationController {
            return controller.duration(for: manifest.id, fallback: fallback)
        }
        return playback.duration > 0 ? playback.duration : fallback
    }

    private var effectiveElapsed: Double {
        if let controller = conversationController {
            return controller.elapsed(for: manifest.id, fallback: resumedPosition)
        }
        return playback.elapsed
    }

    private var effectivePlaybackRate: Float {
        if let controller = conversationController, controller.activeAttachmentID == manifest.id {
            return controller.playbackRate
        }
        return playback.playbackRate
    }

    private var effectiveShowsSpeedControl: Bool {
        if let controller = conversationController {
            return controller.showsSpeedControl(for: manifest.id)
        }
        return playback.showsSpeedControl
    }

    private var isPlayingActive: Bool {
        effectiveState == .playing && appeared && scenePhase == .active
    }

    private func time(_ seconds: Double) -> String {
        Duration.seconds(Int(max(0, seconds))).formatted(.time(pattern: .minuteSecond))
    }
    private var action: LocalizedStringKey {
        switch effectiveState {
        case .failed: "Try again"
        case .playing: "Pause voice message"
        case .loading: "Opening attachment…"
        default: "Play voice message"
        }
    }
    var body: some View {
        let duration = effectiveDuration
        VStack(alignment: .leading, spacing: 4) {
            TimelineView(.animation(minimumInterval: reduceMotion ? 0.25 : 1.0 / 30.0, paused: !isPlayingActive)) { _ in
                let elapsed = min(max(0, effectiveElapsed), duration)
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        playButton
                        VStack(alignment: .leading, spacing: 5) {
                            track(elapsed: elapsed, duration: duration)
                            footerRow(elapsed: elapsed, duration: duration, compact: false)
                        }
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        playButton
                        track(elapsed: elapsed, duration: duration)
                        footerRow(elapsed: elapsed, duration: duration, compact: true)
                    }
                }
            }
            if effectiveState == .failed { Text("Couldn’t play this attachment.").font(.footnote) }
        }
        // Include the inset in the width offered to the bubble. The track
        // and its final cap must stay clear of its curved trailing edge.
        .padding(.horizontal, 12)
        .padding(.top, 6)
        .frame(maxWidth: 225, alignment: .leading)
        .onAppear { handleAppear() }
        .onChange(of: autoAdvance?.pendingAttachmentID) { _, next in
            guard next == manifest.id, appeared, available, scenePhase == .active,
                let rate = autoAdvance?.consumeIfMatching(manifest.id)
            else { return }
            triggerAutoPlay(rate: rate)
        }
        .onChange(of: playback.state) { _, next in
            guard conversationController == nil else { return }
            switch next {
            case .playing:
                VoiceNotePlaybackMonitor.shared.attach(
                    attachmentID: manifest.id,
                    isPlaying: true
                ) { [weak playback] in
                    playback?.elapsed ?? 0
                }
            case .paused:
                VoiceNotePlaybackMonitor.shared.attach(
                    attachmentID: manifest.id,
                    isPlaying: false
                ) { [weak playback] in
                    playback?.elapsed ?? 0
                }
            case .idle, .finished, .failed, .loading:
                VoiceNotePlaybackMonitor.shared.detach(attachmentID: manifest.id)
            }
        }
        .onChange(of: available) { _, allowed in
            if !allowed {
                if conversationController == nil { playback.clear(persistPosition: false) }
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active, conversationController == nil {
                playback.yieldPlayback()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if conversationController == nil,
                note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
                    == AVAudioSession.InterruptionType.began.rawValue
            {
                playback.yieldPlayback()
            }
        }
        .onDisappear {
            appeared = false
            SwipeExclusionRegistry.shared.unregister(id: "voice-scrub-\(manifest.id)")
            if let controller = conversationController {
                // Keep active playback alive across LazyVStack scroll recycling; mini-player takes over.
                controller.markHidden(manifest.id)
            } else {
                VoiceNotePlaybackMonitor.shared.detach(attachmentID: manifest.id)
                playback.clear()
            }
        }
    }

    private func handleAppear() {
        appeared = true
        let attachmentID = manifest.id
        let vaultRef = vault
        let expected = Double(manifest.durationMillis ?? 0) / 1000
        if let resumed = VoicePlaybackResumeStore.load(attachmentID: attachmentID, vault: vaultRef) {
            resumedPosition = resumed
            if conversationController == nil {
                playback.seedSavedPosition(resumed, duration: expected)
            }
        } else {
            resumedPosition = 0
        }
        if let controller = conversationController {
            controller.markVisible(attachmentID)
        } else {
            playback.onPositionSnapshot = { pos, total in
                VoicePlaybackResumeStore.save(
                    attachmentID: attachmentID,
                    positionSeconds: pos,
                    durationSeconds: total,
                    vault: vaultRef
                )
            }
            playback.onFinishedSuccessfully = { rate in
                VoicePlaybackResumeStore.clear(attachmentID: attachmentID, vault: vaultRef)
                onFinished?(rate)
            }
        }
        if available, scenePhase == .active, let rate = autoAdvance?.consumeIfMatching(attachmentID) {
            triggerAutoPlay(rate: rate)
        }
    }

    private func triggerToggle() {
        let attachmentID = manifest.id
        let vaultRef = vault
        let expected = Double(manifest.durationMillis ?? 0) / 1000
        if let controller = conversationController {
            controller.toggle(
                attachmentID: attachmentID,
                messageID: messageID,
                senderName: senderName,
                durationHint: expected,
                initialPosition: resumedPosition,
                savePosition: { pos, total in
                    VoicePlaybackResumeStore.save(
                        attachmentID: attachmentID, positionSeconds: pos, durationSeconds: total, vault: vaultRef)
                },
                clearPosition: {
                    VoicePlaybackResumeStore.clear(attachmentID: attachmentID, vault: vaultRef)
                },
                onFinished: onFinished,
                load: load
            )
        } else {
            playback.toggle(load: load)
        }
    }

    private func triggerAutoPlay(rate: Float) {
        let attachmentID = manifest.id
        let vaultRef = vault
        let expected = Double(manifest.durationMillis ?? 0) / 1000
        if let controller = conversationController {
            controller.startAutoPlay(
                attachmentID: attachmentID,
                messageID: messageID,
                senderName: senderName,
                durationHint: expected,
                initialPosition: resumedPosition,
                rate: rate,
                savePosition: { pos, total in
                    VoicePlaybackResumeStore.save(
                        attachmentID: attachmentID, positionSeconds: pos, durationSeconds: total, vault: vaultRef)
                },
                clearPosition: {
                    VoicePlaybackResumeStore.clear(attachmentID: attachmentID, vault: vaultRef)
                },
                onFinished: onFinished,
                load: load
            )
        } else {
            playback.startAutoPlay(rate: rate, load: load)
        }
    }

    private func triggerSeek(to seconds: Double, duration: Double) {
        let attachmentID = manifest.id
        let vaultRef = vault
        let clamped = min(max(0, seconds), duration)
        resumedPosition = clamped
        if let controller = conversationController {
            controller.seek(attachmentID: attachmentID, to: clamped, duration: duration) { pos, total in
                VoicePlaybackResumeStore.save(
                    attachmentID: attachmentID, positionSeconds: pos, durationSeconds: total, vault: vaultRef)
            }
        } else {
            playback.seek(to: clamped, duration: duration)
        }
    }

    private func triggerCycleSpeed() {
        if let controller = conversationController {
            controller.cycleSpeed()
        } else {
            playback.cycleSpeed()
        }
    }

    private var playButton: some View {
        Button {
            triggerToggle()
        } label: {
            Group {
                if effectiveState == .loading {
                    ProgressView()
                } else {
                    Image(
                        systemName: effectiveState == .playing
                            ? "pause.fill" : effectiveState == .failed ? "arrow.clockwise" : "play.fill")
                }
            }.frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text(action))
        .accessibilityIdentifier("voice-note-control-" + manifest.id)
        .disabled(!available || effectiveState == .loading)
    }

    static func scrubFraction(locationX: CGFloat, width: CGFloat, isRTL: Bool) -> Double {
        guard locationX.isFinite, width.isFinite else { return 0.0 }
        let safeWidth = max(1, width)
        let raw = Double(locationX / safeWidth)
        guard raw.isFinite else { return 0.0 }
        let directed = isRTL ? (1.0 - raw) : raw
        return min(max(directed, 0.0), 1.0)
    }

    static func thumbLeadingInset(progress: Double, width: CGFloat, thumbDiameter: CGFloat = 12) -> CGFloat {
        let safeWidth = max(1, width)
        let clamped = progress.isFinite ? min(max(progress, 0.0), 1.0) : 0.0
        let fillWidth = safeWidth * clamped
        return min(max(0, fillWidth - thumbDiameter / 2), max(0, safeWidth - thumbDiameter))
    }

    static func thumbCenterX(progress: Double, width: CGFloat, thumbDiameter: CGFloat = 12, isRTL: Bool) -> CGFloat {
        let safeWidth = max(1, width)
        let inset = thumbLeadingInset(progress: progress, width: safeWidth, thumbDiameter: thumbDiameter)
        let half = thumbDiameter / 2
        return isRTL ? (safeWidth - inset - half) : (inset + half)
    }

    private func track(elapsed: Double, duration: Double) -> some View {
        let progress = duration > 0 ? min(max(elapsed / duration, 0), 1) : 0
        let isRTL = layoutDirection == .rightToLeft
        return GeometryReader { geo in
            let width = max(1, geo.size.width)
            let fillWidth = width * progress
            let thumbLead = Self.thumbLeadingInset(progress: progress, width: width, thumbDiameter: 12)
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(VipiDesign.secondary.opacity(0.24))
                    .frame(height: 4)
                Capsule()
                    .fill(VipiDesign.highlight)
                    .frame(width: fillWidth, height: 4)
                if duration > 0 {
                    Circle()
                        .fill(VipiDesign.highlight)
                        .frame(width: 12, height: 12)
                        .padding(.leading, thumbLead)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .highPriorityGesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        guard available, duration > 0 else { return }
                        let fraction = Self.scrubFraction(locationX: value.location.x, width: width, isRTL: isRTL)
                        triggerSeek(to: fraction * duration, duration: duration)
                    }
            )
        }
        .frame(minWidth: 0, maxWidth: .infinity, minHeight: 28, maxHeight: 28)
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { frame in
            SwipeExclusionRegistry.shared.register(id: "voice-scrub-\(manifest.id)", frame: frame)
        }
        .accessibilityElement()
        .accessibilityLabel(Text("Voice message progress"))
        .accessibilityValue(Text("\(time(elapsed)) of \(time(duration))"))
        .accessibilityAdjustableAction { direction in
            guard available, duration > 0 else { return }
            let step = max(5.0, duration * 0.1)
            switch direction {
            case .increment:
                triggerSeek(to: min(duration, elapsed + step), duration: duration)
            case .decrement:
                triggerSeek(to: max(0, elapsed - step), duration: duration)
            @unknown default:
                break
            }
        }
    }

    private func footerRow(elapsed: Double, duration: Double, compact: Bool) -> some View {
        Group {
            if effectiveShowsSpeedControl {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 6) {
                        position(elapsed: elapsed, duration: duration)
                            .fixedSize(horizontal: !compact, vertical: true)
                        Spacer(minLength: 2)
                        speedButton
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        position(elapsed: elapsed, duration: duration)
                            .fixedSize(horizontal: false, vertical: true)
                        speedButton
                    }
                }
                .transition(reduceMotion ? .opacity : .scale(scale: 0.88).combined(with: .opacity))
            } else {
                position(elapsed: elapsed, duration: duration)
                    .fixedSize(horizontal: !compact, vertical: true)
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: effectiveShowsSpeedControl)
    }

    private var speedButton: some View {
        let label = VoiceNotePlayer.speedLabel(for: effectivePlaybackRate)
        return Button {
            triggerCycleSpeed()
        } label: {
            Text(verbatim: label)
                .font(.caption2.weight(.semibold).monospacedDigit())
                .foregroundStyle(VipiDesign.ink)
                .contentTransition(.opacity)
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(VipiDesign.subdued, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: effectivePlaybackRate)
        .accessibilityLabel(Text("Playback speed"))
        .accessibilityValue(Text(verbatim: label))
        .accessibilityIdentifier("voice-note-speed-" + manifest.id)
    }

    private func position(elapsed: Double, duration: Double) -> some View {
        Text(verbatim: time(elapsed) + " / " + time(duration))
            .font(.caption.monospacedDigit())
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier("voice-playback-position")
    }

}
