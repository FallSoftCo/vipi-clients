import SwiftUI
import AVKit

private final class LocalMediaAudioToken: NSObject {}

struct LocalMediaPlayer: View {
    let url: URL
    let video: Bool
    @State private var player: AVPlayer?
    @State private var playing = false
    @State private var ownsSession = false
    @State private var failed = false
    @State private var duration = 0.0
    @State private var waveformPeaks: [Float] = []
    @State private var audioToken = LocalMediaAudioToken()
    @Environment(\.scenePhase) private var scenePhase
    var body: some View {
        VStack(spacing: 14) {
            if let player {
                if video {
                    VideoPlayer(player: player).aspectRatio(16 / 9, contentMode: .fit)
                } else {
                    Button {
                        if playing {
                            pause()
                        } else {
                            do {
                                try activate()
                                if duration > 0, player.currentTime().seconds >= duration - 0.02 {
                                    player.seek(to: .zero)
                                }
                                player.play()
                                playing = true
                            } catch {
                                failed = true
                                pause()
                            }
                        }
                    } label: {
                        Label(
                            playing ? "Pause voice message" : "Play voice message",
                            systemImage: playing ? "pause.circle.fill" : "play.circle.fill")
                    }
                    if duration > 0 {
                        TimelineView(.animation(minimumInterval: playing ? 1.0 / 20.0 : 0.25, paused: !playing)) {
                            context in
                            let elapsed = player.currentTime().seconds
                            let position = elapsed.isFinite ? min(max(0, elapsed), duration) : 0
                            let progress = min(max(position / duration, 0), 1)
                            VStack(spacing: 8) {
                                VoiceWaveformBarsView(
                                    peaks: waveformPeaks.isEmpty
                                        ? VoiceWaveformExtractor.fallbackEnvelope(
                                            attachmentID: url.lastPathComponent,
                                            durationMillis: Int64(duration * 1000)
                                        )
                                        : waveformPeaks,
                                    progress: progress,
                                    isPlaying: playing,
                                    barCount: VoiceWaveformExtractor.defaultBarCount,
                                    animationPhase: context.date.timeIntervalSinceReferenceDate
                                )
                                .frame(maxWidth: 260, minHeight: 36, maxHeight: 36)
                                Text(
                                    verbatim:
                                        "\(Duration.seconds(position).formatted(.time(pattern: .minuteSecond))) / \(Duration.seconds(duration).formatted(.time(pattern: .minuteSecond)))"
                                )
                                .monospacedDigit().accessibilityIdentifier("voice-playback-position")
                            }
                        }
                    }
                }
            } else if !failed {
                ProgressView()
            }
            if failed { Text("Couldn’t play this attachment.") }
        }
        .task(id: url) {
            do {
                let asset = AVURLAsset(url: url)
                guard try await asset.load(.isPlayable) else { throw MediaCryptography.Failure.invalidFile }
                duration = try await asset.load(.duration).seconds
                try Task.checkCancellation()
                if video {
                    try activate()
                } else {
                    waveformPeaks = await VoiceWaveformExtractor.extractPeaksAsync(from: url) ?? []
                }
                player = AVPlayer(playerItem: AVPlayerItem(asset: asset))
            } catch { if !Task.isCancelled { failed = true } }
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { note in
            guard let player, let item = note.object as? AVPlayerItem, item === player.currentItem else { return }
            pause()
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemFailedToPlayToEndTime)) { note in
            if let item = note.object as? AVPlayerItem, item === player?.currentItem {
                pause()
                failed = true
            }
        }
        .onChange(of: scenePhase) { _, phase in if phase != .active { pause() } }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt)
                == AVAudioSession.InterruptionType.began.rawValue
            {
                pause()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)) { note in
            if (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt)
                == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue
            {
                pause()
            }
        }
        .onDisappear {
            pause()
            player = nil
        }
    }
    private func activate() throws {
        guard AudioSessionCoordinator.canStartNonCallAudio() else { throw CancellationError() }
        guard !ownsSession else { return }
        VoiceAudioHandoff.claim(audioToken) { [weak player] in
            player?.pause()
            playing = false
            ownsSession = false
        }
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .default)
        AudioSessionCoordinator.markNonCallAudioActivated()
        try session.setActive(true)
        ownsSession = true
    }
    private func pause() {
        player?.pause()
        playing = false
        if ownsSession {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
            ownsSession = false
        }
        VoiceAudioHandoff.release(audioToken)
    }
}
/// Inline 16:9 video clip player for standard landscape/non-circle videos with zero modal sheet.
struct InlineRegularVideoPlayer: View {
    let manifest: AttachmentManifest
    let available: Bool
    var loadThumbnail: (() async -> CGImage?)? = nil
    let loadMedia: @MainActor () async throws -> URL

    @State private var thumbnailImage: CGImage?
    @State private var tempURL: URL?
    @State private var loading = false
    @State private var failed = false
    @State private var loadTask: Task<Void, Never>?

    var body: some View {
        if let tempURL {
            LocalMediaPlayer(url: tempURL, video: true)
                .frame(maxWidth: 268)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .accessibilityIdentifier("video-inline-player-\(manifest.id)")
                .onDisappear {
                    try? FileManager.default.removeItem(at: tempURL)
                    self.tempURL = nil
                }
        } else {
            Button(action: loadClip) {
                ZStack {
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(VipiDesign.spokenFill)
                    if let thumbnailImage {
                        Image(decorative: thumbnailImage, scale: 1.0)
                            .resizable()
                            .scaledToFill()
                    }
                    ZStack {
                        Circle()
                            .fill(.black.opacity(0.48))
                            .frame(width: 48, height: 48)
                        if loading {
                            ProgressView().tint(.white)
                        } else if failed {
                            Image(systemName: "arrow.clockwise")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(.white)
                        } else {
                            Image(systemName: "play.fill")
                                .font(.system(size: 20, weight: .semibold))
                                .foregroundStyle(.white)
                                .offset(x: 2)
                        }
                    }
                }
                .aspectRatio(16 / 9, contentMode: .fit)
                .frame(maxWidth: 268)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(!available || loading)
            .accessibilityLabel(Text(failed ? "Retry video message" : "Play video message"))
            .accessibilityIdentifier("video-inline-clip-\(manifest.id)")
            .task(id: "\(manifest.id)-\(available)") {
                guard available, thumbnailImage == nil, let loadThumbnail else { return }
                if let loaded = await loadThumbnail(), !Task.isCancelled {
                    thumbnailImage = loaded
                }
            }
            .onDisappear {
                loadTask?.cancel()
                loadTask = nil
            }
        }
    }

    private func loadClip() {
        guard available, !loading else { return }
        failed = false
        loading = true
        loadTask?.cancel()
        loadTask = Task { @MainActor in
            do {
                let url = try await loadMedia()
                guard !Task.isCancelled, available else {
                    try? FileManager.default.removeItem(at: url)
                    loading = false
                    return
                }
                tempURL = url
                loading = false
            } catch {
                if !Task.isCancelled {
                    loading = false
                    failed = true
                }
            }
        }
    }
}

struct MediaPlaybackButton: View {
    let manifest: AttachmentManifest
    let available: Bool
    var messageText: String = ""
    var vault: MessageVault? = nil
    var autoAdvance: VoiceNoteAutoAdvanceCoordinator? = nil
    var messageID: UUID? = nil
    var senderName: String? = nil
    var onVoiceFinished: ((Float) -> Void)? = nil
    var loadVideoThumbnail: (() async -> CGImage?)? = nil
    let load: @MainActor () async throws -> URL

    static func shouldUseVideoCirclePlayer(manifest: AttachmentManifest, text: String) -> Bool {
        guard manifest.kind == .video else { return false }
        if VideoCirclePlaybackPolicy.isVideoCircleAttachment(manifest, text: text) {
            return true
        }
        if let w = manifest.width, let h = manifest.height, w > 0, h > 0, w == h {
            return true
        }
        return false
    }

    var body: some View {
        if manifest.kind == .voice {
            InlineVoiceNote(
                manifest: manifest,
                available: available,
                vault: vault,
                autoAdvance: autoAdvance,
                messageID: messageID,
                senderName: senderName,
                onFinished: onVoiceFinished,
                load: load
            )
        } else if Self.shouldUseVideoCirclePlayer(manifest: manifest, text: messageText) {
            InlineVideoCirclePlayer(
                manifest: manifest,
                available: available,
                loadThumbnail: loadVideoThumbnail,
                loadMedia: load
            )
        } else {
            InlineRegularVideoPlayer(
                manifest: manifest,
                available: available,
                loadThumbnail: loadVideoThumbnail,
                loadMedia: load
            )
        }
    }
}
