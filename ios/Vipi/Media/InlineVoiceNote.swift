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
    enum State { case idle, loading, playing, paused, finished, failed }
    static let speedOptions: [Float] = [1.0, 0.75, 1.5]
    @Published private(set) var state = State.idle
    @Published private(set) var duration = 0.0
    @Published private(set) var playbackRate: Float = 1.0
    private var savedPosition = 0.0
    private var player: AVAudioPlayer?
    private var file: URL?
    private var opening: Task<Void, Never>?
    private var ownsAudioSession = false
    nonisolated(unsafe) private var routeObserver: NSObjectProtocol?
    var onPositionSnapshot: ((Double, Double) -> Void)?
    var onFinishedSuccessfully: ((Float) -> Void)?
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
                let decoded = try AVAudioPlayer(contentsOf: url)
                guard decoded.duration.isFinite, decoded.duration > 0 else {
                    throw MediaCryptography.Failure.invalidFile
                }
                self.player = decoded
                decoded.delegate = self
                decoded.enableRate = true
                decoded.rate = self.playbackRate
                decoded.prepareToPlay()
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
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
            try session.setActive(true)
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
    var onFinished: ((Float) -> Void)? = nil
    let load: @MainActor () async throws -> URL
    @StateObject private var playback = VoiceNotePlayer()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var appeared = false

    private var isPlayingActive: Bool {
        playback.state == .playing && appeared && scenePhase == .active
    }

    private func time(_ seconds: Double) -> String {
        Duration.seconds(Int(max(0, seconds))).formatted(.time(pattern: .minuteSecond))
    }
    private var action: LocalizedStringKey {
        switch playback.state {
        case .failed: "Try again"
        case .playing: "Pause voice message"
        case .loading: "Opening attachment…"
        default: "Play voice message"
        }
    }
    var body: some View {
        let duration = playback.duration > 0 ? playback.duration : Double(manifest.durationMillis ?? 0) / 1000
        VStack(alignment: .leading, spacing: 4) {
            TimelineView(.animation(minimumInterval: reduceMotion ? 0.25 : 1.0 / 30.0, paused: !isPlayingActive)) { _ in
                let elapsed = min(max(0, playback.elapsed), duration)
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
            if playback.state == .failed { Text("Couldn’t play this attachment.").font(.footnote) }
        }
        // Include the inset in the width offered to the bubble. The track
        // and its final cap must stay clear of its curved trailing edge.
        .padding(.horizontal, 12)
        .padding(.top, 6)
        .frame(maxWidth: 225, alignment: .leading)
        .onAppear {
            appeared = true
            let attachmentID = manifest.id
            let vaultRef = vault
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
            if let resumed = VoicePlaybackResumeStore.load(attachmentID: attachmentID, vault: vaultRef) {
                let expected = Double(manifest.durationMillis ?? 0) / 1000
                playback.seedSavedPosition(resumed, duration: expected)
            }
            if available, scenePhase == .active, let rate = autoAdvance?.consumeIfMatching(attachmentID) {
                playback.startAutoPlay(rate: rate, load: load)
            }
        }
        .onChange(of: autoAdvance?.pendingAttachmentID) { _, next in
            guard next == manifest.id, appeared, available, scenePhase == .active,
                let rate = autoAdvance?.consumeIfMatching(manifest.id)
            else { return }
            playback.startAutoPlay(rate: rate, load: load)
        }
        .onChange(of: playback.state) { _, next in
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
        .onChange(of: available) { _, allowed in if !allowed { playback.clear(persistPosition: false) } }
        .onChange(of: scenePhase) { _, phase in if phase != .active { playback.yieldPlayback() } }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
                == AVAudioSession.InterruptionType.began.rawValue
            {
                playback.yieldPlayback()
            }
        }
        .onDisappear {
            appeared = false
            SwipeExclusionRegistry.shared.unregister(id: "voice-scrub-\(manifest.id)")
            VoiceNotePlaybackMonitor.shared.detach(attachmentID: manifest.id)
            playback.clear()
        }
    }
    private var playButton: some View {
        Button {
            playback.toggle(load: load)
        } label: {
            Group {
                if playback.state == .loading {
                    ProgressView()
                } else {
                    Image(
                        systemName: playback.state == .playing
                            ? "pause.fill" : playback.state == .failed ? "arrow.clockwise" : "play.fill")
                }
            }.frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text(action))
        .accessibilityIdentifier("voice-note-control-" + manifest.id)
        .disabled(!available || playback.state == .loading)
    }

    private func track(elapsed: Double, duration: Double) -> some View {
        let progress = duration > 0 ? min(max(elapsed / duration, 0), 1) : 0
        return GeometryReader { geo in
            let width = max(1, geo.size.width)
            let fillWidth = width * progress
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
                        .offset(x: min(max(0, fillWidth - 6), max(0, width - 12)))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .highPriorityGesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        guard available, duration > 0 else { return }
                        let fraction = min(max(value.location.x / width, 0), 1)
                        playback.seek(to: Double(fraction) * duration, duration: duration)
                    }
            )
        }
        .frame(minWidth: 0, maxWidth: .infinity, minHeight: 28, maxHeight: 28)
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { frame in
            SwipeExclusionRegistry.shared.register(id: "voice-scrub-\(manifest.id)", frame: frame)
        }
        .accessibilityHidden(true)
    }

    private func footerRow(elapsed: Double, duration: Double, compact: Bool) -> some View {
        Group {
            if playback.showsSpeedControl {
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
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: playback.showsSpeedControl)
    }

    private var speedButton: some View {
        let label = VoiceNotePlayer.speedLabel(for: playback.playbackRate)
        return Button {
            playback.cycleSpeed()
        } label: {
            Text(verbatim: label)
                .font(.caption2.weight(.semibold).monospacedDigit())
                .foregroundStyle(VipiDesign.ink)
                .contentTransition(.opacity)
                .padding(.horizontal, 7)
                .padding(.vertical, 3)
                .background(VipiDesign.subdued, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .frame(minWidth: 36, minHeight: 28)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: playback.playbackRate)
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
