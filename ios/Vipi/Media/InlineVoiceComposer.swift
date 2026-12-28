import AVFoundation
import SwiftUI
import VipiCore

@MainActor @Observable final class InlineVoiceComposer {
    private final class SendableAudioPlayer: @unchecked Sendable {
        let player: AVAudioPlayer
        init(_ player: AVAudioPlayer) { self.player = player }
    }
    enum Phase { case idle, starting, holding, locked, saving, preview, sending }
    private(set) var phase = Phase.idle
    private(set) var notice: String?
    private(set) var showHandsFree = false
    private(set) var denied = false
    private(set) var draft: AttachmentManifest?
    private(set) var playing = false
    private(set) var cancelProgress: Double = 0
    private(set) var lockProgress: Double = 0
    let recorder: any VoiceCapture
    private var capture: ChosenMedia?
    private var player: AVAudioPlayer?
    private(set) var playbackURL: URL?
    private var activation: Task<Void, Never>?
    private var playback: Task<Void, Never>?
    @ObservationIgnored private var playbackAttemptToken = UUID()
    private var wantsLock = false
    private var sendWhenReady = false
    private var sending: Task<Void, Never>?
    struct GroupVoiceTarget {
        let groupID: UUID
        let canSend: @MainActor () -> Bool
        let send: @MainActor (AttachmentManifest) async -> Bool
    }
    private weak var chat: ChatSession?
    private var peer: UUID?
    private var groupTarget: GroupVoiceTarget?
    private var onCommitted: (() -> Void)?
    private var foreground = true
    private var draftStorageKey: String? {
        if let groupTarget { return "group:\(groupTarget.groupID.uuidString.lowercased())" }
        return peer?.uuidString.lowercased()
    }
    private var mediaAvailable: Bool {
        if let groupTarget {
            return groupTarget.canSend()
        }
        guard let chat, let peer else { return false }
        return chat.canViewPhoto(peer: peer)
    }
    @ObservationIgnored nonisolated(unsafe) private var routeObserver: NSObjectProtocol?

    init(recorder: any VoiceCapture = VoiceMessageRecorder()) {
        self.recorder = recorder
        routeObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: AVAudioSession.sharedInstance(),
            queue: .main
        ) { [weak self] note in
            let reason = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
            guard reason == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue else { return }
            Task { @MainActor [weak self] in
                self?.stopPlayback()
            }
        }
    }

    deinit {
        if let routeObserver {
            NotificationCenter.default.removeObserver(routeObserver)
        }
    }

    var active: Bool { phase != .idle }
    var holding: Bool { phase == .holding }
    var isRecording: Bool { phase == .holding || phase == .locked }
    var reviewing: Bool { phase == .preview || phase == .sending }
    var locked: Bool { phase == .locked || (phase == .starting && wantsLock) }
    var duration: Double { draft?.durationMillis.map { Double($0) / 1000 } ?? recorder.currentTime }
    func bind(_ chat: ChatSession, peer: UUID, committed: @escaping () -> Void) {
        self.chat = chat
        self.peer = peer
        self.groupTarget = nil
        onCommitted = committed
        foreground = true
        if !active, let stored = try? chat.voiceDraft(peer: peer) {
            draft = stored
            phase = .preview
        }
    }
    func bindGroup(
        _ chat: ChatSession,
        target: GroupVoiceTarget,
        committed: @escaping () -> Void
    ) {
        self.chat = chat
        self.peer = nil
        self.groupTarget = target
        onCommitted = committed
        foreground = true
        if !active, let stored = try? chat.voiceDraft(storageKey: "group:\(target.groupID.uuidString.lowercased())") {
            draft = stored
            phase = .preview
        }
    }
    func begin(lock: Bool = false) {
        guard !active, AudioSessionCoordinator.canStartNonCallAudio(), mediaAvailable
        else { return }
        showHandsFree = false
        wantsLock = lock
        sendWhenReady = false
        cancelProgress = 0
        lockProgress = 0
        notice = nil
        denied = false
        phase = .starting
        activation = Task { @MainActor in
            do {
                if !lock { try await Task.sleep(for: .milliseconds(230)) }
                try Task.checkCancellation()
                guard self.phase == .starting else { return }
                await self.recorder.begin()
                try Task.checkCancellation()
                guard self.phase == .starting else { return }
                switch self.recorder.phase {
                case .recording:
                    VoiceAudioHandoff.claim(self) { [weak self] in self?.interruption() }
                    self.phase = self.wantsLock ? .locked : .holding
                    VipiHaptics.voiceRecordStart()
                case .permissionReady:
                    self.notice = String(localized: "Microphone ready. Tap or hold to record.")
                    self.phase = .idle
                case .denied:
                    self.denied = true
                    self.notice = String(localized: "Allow microphone access in Settings to record a voice message.")
                    self.phase = .idle
                default:
                    self.notice = String(localized: "Couldn’t record that message.")
                    self.phase = .idle
                }
            } catch {
                if !Task.isCancelled {
                    self.notice = String(localized: "Attachments aren’t available for this chat right now.")
                    self.phase = .idle
                }
            }
        }
    }
    func move(dx: CGFloat, dy: CGFloat) {
        guard (phase == .starting || phase == .holding), !wantsLock else { return }
        let step = VoiceDragCalibration.evaluate(logicalDx: Double(dx), dy: Double(dy))
        cancelProgress = step.cancelProgress
        lockProgress = step.lockProgress
        if step.shouldCancel {
            VipiHaptics.voiceDiscard()
            discard()
        } else if step.shouldLock {
            wantsLock = true
            cancelProgress = 0
            lockProgress = 1
            VipiHaptics.voiceLockSnap()
            if phase == .holding { phase = .locked }
        }
    }
    func release(held: TimeInterval) {
        guard !wantsLock else { return }
        cancelProgress = 0
        lockProgress = 0
        switch phase {
        case .starting:
            discard()
            showHandsFree = true
        case .holding:
            if held >= 0.35 && recorder.currentTime >= 0.25 {
                finish(send: true)
            } else {
                discard()
                showHandsFree = true
            }
        default: break
        }
    }
    func finish(send: Bool = false) {
        guard phase == .holding || phase == .locked else { return }
        cancelProgress = 0
        lockProgress = 0
        VoiceAudioHandoff.release(self)
        let shouldSend = send || sendWhenReady
        recorder.stop()
        if recorder.phase == .recording {
            // Waiting for off-@MainActor fallback duration check; `recorderChanged()` resumes.
            if !foreground {
                recorder.cancel()
                sendWhenReady = false
                phase = .idle
                return
            }
            sendWhenReady = shouldSend
            return
        }
        guard let audio = recorder.take() else {
            sendWhenReady = false
            notice = String(localized: "Couldn’t record that message.")
            phase = .idle
            return
        }
        capture = audio
        seal(send: shouldSend)
    }
    func recorderChanged() {
        if recorder.phase == .review && (phase == .holding || phase == .locked) {
            finish(send: sendWhenReady)
        } else if recorder.phase == .failed && (phase == .holding || phase == .locked) {
            cancelProgress = 0
            lockProgress = 0
            VoiceAudioHandoff.release(self)
            phase = .idle
            notice = String(localized: "Couldn’t record that message.")
        }
    }
    private func seal(send: Bool) {
        guard let chat, let storageKey = draftStorageKey, let account = chat.profile?.id, let audio = capture else {
            return
        }
        phase = .saving
        sendWhenReady = send
        Task { @MainActor in
            do {
                let measuredSeconds = recorder.currentTime
                var durationMs = Int64((max(0, measuredSeconds) * 1_000).rounded())
                if durationMs <= 0 {
                    let assetSeconds = (try? await AVURLAsset(url: audio.url).load(.duration).seconds) ?? 0
                    if assetSeconds.isFinite, assetSeconds > 0 {
                        durationMs = Int64((assetSeconds * 1_000).rounded())
                    }
                }
                let convRef: ConversationRef? = groupTarget.map { .group($0.groupID) } ?? peer.map { .direct($0) }
                let candidates = ShortVoiceTranscriptHelper.candidateLanguageCodes(
                    primary: chat.translationSource,
                    secondary: chat.targetLanguage(convRef)
                )
                let snippet = await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
                    audioURL: audio.url,
                    durationMs: durationMs,
                    candidateLanguageCodes: candidates
                )
                let repo = try AttachmentRepository(account: account)
                let media = try await repo.prepare(
                    source: audio.url,
                    kind: .voice,
                    transcriptPreview: snippet?.preview,
                    transcriptLang: snippet?.lang
                )
                do {
                    guard chat.profile?.id == account else { throw CancellationError() }
                    try chat.saveVoiceDraft(media, storageKey: storageKey)
                } catch {
                    repo.discardPrepared(media)
                    throw error
                }
                draft = media
                capture?.discard()
                capture = nil
                phase = .preview
                if sendWhenReady && foreground { submit() }
            } catch {
                if !foreground {
                    capture?.discard()
                    capture = nil
                    phase = .idle
                } else {
                    phase = .preview
                }
                sendWhenReady = false
                notice = String(localized: "Couldn’t prepare this attachment. Try again.")
            }
        }
    }
    func submit() {
        guard phase == .preview, let chat else { return }
        stopPlayback()
        notice = nil
        guard let draft else {
            if capture != nil { seal(send: true) }
            return
        }
        phase = .sending
        sending = Task { @MainActor [weak self] in
            defer { self?.sending = nil }
            do {
                if let target = self?.groupTarget {
                    guard self?.foreground == true, self?.phase == .sending else { throw CancellationError() }
                    guard target.canSend() else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                    let sent = await target.send(draft)
                    guard sent else { throw ServiceFailure(status: 0, code: "send_failed") }
                    try? chat.consumeGroupVoiceDraftRecordOnly(draft, groupID: target.groupID)
                } else if let peer = self?.peer {
                    let hasCached = await chat.hasCachedMediaCapabilityAsync(peer)
                    if !hasCached {
                        try await chat.confirmMediaCapability(peer)
                    }
                    try Task.checkCancellation()
                    guard let self, self.foreground, self.phase == .sending else { throw CancellationError() }
                    guard chat.canViewPhoto(peer: peer) else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                    try chat.sendVoiceDraft(draft, peer: peer)
                } else {
                    throw CancellationError()
                }
                guard let self else { return }
                self.draft = nil
                self.phase = .idle
                self.wantsLock = false
                self.sendWhenReady = false
                self.onCommitted?()
            } catch {
                guard let self, !Task.isCancelled else { return }
                self.phase = .preview
                self.sendWhenReady = false
                self.notice = String(localized: "Couldn’t send. Your recording is saved here.")
            }
        }
    }
    func cancelSend() {
        guard phase == .sending else { return }
        sending?.cancel()
        sending = nil
        phase = .preview
        sendWhenReady = false
    }
    func clearDeniedNoticeIfAuthorized(
        recordPermissionGranted: Bool = AVAudioApplication.shared.recordPermission == .granted
    ) {
        guard denied, recordPermissionGranted else { return }
        denied = false
        notice = nil
    }
    func discard() {
        guard phase != .saving, phase != .sending else { return }
        activation?.cancel()
        activation = nil
        cancelProgress = 0
        lockProgress = 0
        stopPlayback()
        recorder.cancel()
        if let draft, let chat, let storageKey = draftStorageKey {
            do { try chat.discardVoiceDraft(draft, storageKey: storageKey) } catch {
                notice = ChatSession.explanation(error)
                return
            }
        }
        capture?.discard()
        capture = nil
        draft = nil
        phase = .idle
        wantsLock = false
        showHandsFree = false
        sendWhenReady = false
        notice = nil
        denied = false
    }
    func interruption(leaving: Bool = false) {
        if leaving {
            foreground = false
            onCommitted = nil
        }
        cancelProgress = 0
        lockProgress = 0
        sendWhenReady = false
        stopPlayback()
        if phase == .holding || phase == .locked {
            finish()
        } else if phase == .starting {
            discard()
        } else if phase == .sending {
            sending?.cancel()
            sending = nil
            phase = .preview
        }
        if leaving, draft == nil, capture != nil, phase != .saving {
            capture?.discard()
            capture = nil
            phase = .idle
        }
    }
    func togglePlayback() {
        if playing || playback != nil {
            stopPlayback()
            return
        }
        guard phase == .preview, AudioSessionCoordinator.canStartNonCallAudio(), let chat,
            peer != nil || groupTarget != nil
        else { return }
        let attempt = UUID()
        playbackAttemptToken = attempt
        VoiceAudioHandoff.claim(self) { [weak self] in self?.stopPlayback() }
        playback = Task { @MainActor [weak self] in
            var ownedTempURL: URL?
            let cleanupAttemptFile: @MainActor () -> Void = { [weak self] in
                guard let tempURL = ownedTempURL else { return }
                ownedTempURL = nil
                try? FileManager.default.removeItem(at: tempURL)
                if let self, self.playbackURL == tempURL {
                    self.playbackURL = nil
                }
            }
            do {
                guard let self, self.playbackAttemptToken == attempt else { return }
                let url: URL
                if let capture = self.capture {
                    url = capture.url
                } else if let draft = self.draft {
                    let opened: URL
                    if let target = self.groupTarget {
                        opened = try await chat.openGroupMedia(draft, groupID: target.groupID)
                    } else if let peer = self.peer {
                        opened = try await chat.openMedia(draft, peer: peer)
                    } else {
                        return
                    }
                    ownedTempURL = opened
                    guard !Task.isCancelled, self.playbackAttemptToken == attempt, self.phase == .preview,
                        VoiceAudioHandoff.owns(self)
                    else {
                        cleanupAttemptFile()
                        return
                    }
                    self.playbackURL = opened
                    url = opened
                } else {
                    return
                }
                try Task.checkCancellation()
                let prepared = try await Task.detached(priority: .userInitiated) { () -> SendableAudioPlayer in
                    try Task.checkCancellation()
                    let audio = try AVAudioPlayer(contentsOf: url)
                    audio.prepareToPlay()
                    return SendableAudioPlayer(audio)
                }.value
                guard !Task.isCancelled, self.playbackAttemptToken == attempt, self.playback != nil,
                    self.phase == .preview, VoiceAudioHandoff.owns(self)
                else {
                    prepared.player.stop()
                    cleanupAttemptFile()
                    return
                }
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
                let audio = prepared.player
                self.player = audio
                AudioSessionCoordinator.markNonCallAudioActivated()
                try session.setActive(true)
                guard !Task.isCancelled, self.playbackAttemptToken == attempt, VoiceAudioHandoff.owns(self) else {
                    audio.stop()
                    cleanupAttemptFile()
                    return
                }
                guard audio.play() else { throw MediaCryptography.Failure.invalidFile }
                self.playing = true
                while audio.isPlaying { try await Task.sleep(for: .milliseconds(120)) }
                if self.playbackAttemptToken == attempt {
                    self.stopPlayback()
                }
            } catch {
                guard let self else {
                    if let tempURL = ownedTempURL { try? FileManager.default.removeItem(at: tempURL) }
                    return
                }
                if self.playbackAttemptToken == attempt && !Task.isCancelled {
                    self.stopPlayback()
                    self.notice = String(localized: "Couldn’t play this attachment.")
                } else {
                    cleanupAttemptFile()
                }
            }
        }
    }
    private func stopPlayback() {
        playbackAttemptToken = UUID()
        VoiceAudioHandoff.release(self)
        playback?.cancel()
        playback = nil
        if player != nil {
            player?.stop()
            player = nil
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
        }
        playing = false
        if let playbackURL {
            try? FileManager.default.removeItem(at: playbackURL)
            self.playbackURL = nil
        }
    }
}

/// Tracks the original finger in window coordinates while the editor is
/// replaced by recording controls. VoiceOver and Switch Control use activation.
private struct MicTouchSurface: UIViewRepresentable {
    var enabled: Bool
    var label: String
    var hint: String
    var began: () -> Void
    var moved: (CGFloat, CGFloat) -> Void
    var ended: (TimeInterval) -> Void
    var cancelled: () -> Void
    var activated: () -> Void
    func makeUIView(context: Context) -> Surface { Surface() }
    func updateUIView(_ view: Surface, context: Context) {
        view.owner = self
        view.isUserInteractionEnabled = enabled
        view.isAccessibilityElement = true
        view.accessibilityTraits = enabled ? .button : [.button, .notEnabled]
        view.accessibilityLabel = label
        view.accessibilityHint = hint
        view.accessibilityIdentifier = "voice-composer-action"
    }
    final class Surface: UIView {
        var owner: MicTouchSurface?
        private var origin: CGPoint?
        private var time: TimeInterval = 0
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard let touch = touches.first, origin == nil else { return }
            origin = touch.location(in: window)
            time = touch.timestamp
            owner?.began()
        }
        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard let touch = touches.first, let origin else { return }
            let p = touch.location(in: window)
            owner?.moved(p.x - origin.x, p.y - origin.y)
        }
        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard let touch = touches.first, origin != nil else { return }
            origin = nil
            owner?.ended(max(0, touch.timestamp - time))
        }
        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
            origin = nil
            owner?.cancelled()
        }
        override func accessibilityActivate() -> Bool {
            guard owner?.enabled == true else { return false }
            owner?.activated()
            return true
        }
    }
}
struct InlineMicButton: View {
    let voice: InlineVoiceComposer
    let enabled: Bool
    var showsVisual: Bool = true
    let prepare: () -> Void
    @Environment(\.layoutDirection) private var direction
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var press: Action?
    enum Action { case record, sendLocked, sendDraft }
    private var action: Action { voice.reviewing ? .sendDraft : voice.locked ? .sendLocked : .record }
    private var label: String {
        switch action {
        case .record: String(localized: "Record voice message")
        case .sendLocked, .sendDraft: String(localized: "Send voice message")
        }
    }
    private var visualHoldScale: CGFloat {
        (showsVisual && voice.holding && !reduceMotion) ? 1.32 : 1.0
    }
    var body: some View {
        ZStack {
            if showsVisual {
                VoiceRecordingHalo(active: voice.holding)
                Circle()
                    .fill(VipiDesign.highlight)
                    .frame(width: 46, height: 46)
                    .scaleEffect(visualHoldScale)
                Image(systemName: action == .record ? "mic.fill" : "arrow.up")
                    .font(.body.weight(.semibold))
                    .scaleEffect(visualHoldScale)
                    .accessibilityHidden(true)
            }
            MicTouchSurface(
                enabled: enabled && voice.phase != .sending && voice.phase != .saving, label: label,
                hint: action == .record ? String(localized: "Record hands-free") : "",
                began: {
                    press = action
                    if action == .record && !voice.active {
                        VipiHaptics.prepareVoiceRecordStart()
                        VipiHaptics.prepareVoiceLockSnap()
                        VipiHaptics.prepareVoiceDiscard()
                        prepare()
                        voice.begin()
                    }
                },
                moved: { dx, dy in
                    if press == .record { voice.move(dx: direction == .rightToLeft ? -dx : dx, dy: dy) }
                },
                ended: { held in
                    switch press {
                    case .record: voice.release(held: held)
                    case .sendLocked: voice.finish(send: true)
                    case .sendDraft: voice.submit()
                    case nil: break
                    }
                    press = nil
                },
                cancelled: {
                    press = nil
                    voice.interruption()
                },
                activated: {
                    switch action {
                    case .record:
                        VipiHaptics.prepareVoiceRecordStart()
                        prepare()
                        voice.begin(lock: true)
                    case .sendLocked: voice.finish(send: true)
                    case .sendDraft: voice.submit()
                    }
                })
        }
        .foregroundStyle(VipiDesign.onHighlight)
        .frame(width: 46, height: 46)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: voice.holding)
    }
}
struct InlineVoiceStatus: View {
    let voice: InlineVoiceComposer
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var direction
    @Environment(\.scenePhase) private var scenePhase
    @State private var appeared = false

    private var timerTicking: Bool {
        voice.isRecording && appeared && scenePhase == .active
    }

    private var elapsed: some View {
        HStack(spacing: 8) {
            VoiceLevelVisualizer(isRecording: voice.isRecording && !voice.reviewing) {
                voice.recorder.level
            }
            TimelineView(.animation(minimumInterval: 0.25, paused: !timerTicking)) { _ in
                let time = voice.reviewing ? voice.duration : voice.recorder.currentTime
                Text(Duration.seconds(time).formatted(.time(pattern: .minuteSecond)))
                    .font(.subheadline.monospacedDigit())
                    .accessibilityLabel("Recording duration")
                    .accessibilityValue(Duration.seconds(time).formatted())
                    .accessibilityIdentifier("voice-recording-elapsed")
            }
        }
    }
    var body: some View {
        HStack(spacing: 8) {
            if voice.locked || voice.reviewing {
                Button(role: voice.phase == .sending ? .cancel : .destructive) {
                    if voice.phase == .sending {
                        voice.cancelSend()
                    } else {
                        VipiHaptics.voiceDiscard()
                        voice.discard()
                    }
                } label: {
                    Image(systemName: voice.phase == .sending ? "xmark" : "trash")
                        .frame(minWidth: 44, minHeight: 44)
                }
                .accessibilityLabel(voice.phase == .sending ? "Cancel sending" : "Discard recording")
                .accessibilityIdentifier(voice.phase == .sending ? "voice-cancel-send" : "voice-discard")
                .transition(reduceMotion ? .opacity : .scale(scale: 0.9).combined(with: .opacity))
            }
            if voice.reviewing {
                Button {
                    voice.togglePlayback()
                } label: {
                    Image(systemName: voice.playing ? "pause.fill" : "play.fill").frame(minWidth: 44, minHeight: 44)
                }.accessibilityLabel(voice.playing ? "Pause voice message" : "Play voice message")
                    .accessibilityIdentifier("voice-draft-play")
            }
            if voice.phase == .starting || voice.phase == .saving || voice.phase == .sending {
                ProgressView().controlSize(.small)
            } else {
                elapsed
            }
            if voice.phase == .locked {
                Spacer(minLength: 0)
                Button {
                    voice.finish()
                } label: {
                    Image(systemName: "stop.fill")
                        .frame(minWidth: 44, minHeight: 44)
                        .background(VipiDesign.subdued, in: Circle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel("Stop and review")
                .accessibilityIdentifier("voice-stop-review")
                .transition(reduceMotion ? .opacity : .scale(scale: 0.9).combined(with: .opacity))
                Spacer(minLength: 0)
            }
            if voice.phase == .holding {
                let cancelShift: CGFloat =
                    reduceMotion
                    ? 0
                    : (direction == .rightToLeft ? 1 : -1) * CGFloat(voice.cancelProgress) * 32
                let cancelOpacity = max(0.18, 1.0 - voice.cancelProgress * 0.82)
                ViewThatFits(in: .horizontal) {
                    Label("Slide to cancel", systemImage: "arrow.backward").font(.caption)
                    Image(systemName: "arrow.backward")
                }
                .foregroundStyle(voice.cancelProgress > 0.55 ? VipiDesign.destructiveText : VipiDesign.secondary)
                .opacity(cancelOpacity)
                .offset(x: cancelShift)

                let lockLift: CGFloat = reduceMotion ? 0 : -CGFloat(voice.lockProgress) * 22
                let lockScale: CGFloat = reduceMotion ? 1.0 : 1.0 + CGFloat(voice.lockProgress) * 0.18
                HStack(spacing: 2) {
                    Image(systemName: "arrow.up")
                        .opacity(max(0.25, 1.0 - voice.lockProgress * 0.75))
                    Image(systemName: voice.lockProgress > 0.75 ? "lock.fill" : "lock")
                        .contentTransition(.symbolEffect(.replace))
                }
                .font(.caption.weight(voice.lockProgress > 0.5 ? .semibold : .regular))
                .foregroundStyle(voice.lockProgress > 0.55 ? VipiDesign.highlight : VipiDesign.secondary)
                .padding(.horizontal, voice.lockProgress > 0.1 ? 6 : 0)
                .padding(.vertical, voice.lockProgress > 0.1 ? 3 : 0)
                .background(
                    VipiDesign.surface.opacity(voice.lockProgress > 0.1 ? 0.92 : 0),
                    in: Capsule()
                )
                .scaleEffect(lockScale)
                .offset(y: lockLift)
                .accessibilityLabel("Slide up to lock")
            }
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity, alignment: .leading)
        .onAppear { appeared = true }
        .onDisappear { appeared = false }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: voice.locked)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: voice.reviewing)
    }
}
