import AVFoundation
import SwiftUI
import UIKit
import VipiCore

/// Pure geometry, progress, and classification rules for WhatsApp-parity inline circular
/// Video Circle playback in both 1:1 and Group chat timelines.
enum VideoCirclePlaybackPolicy: Sendable {
    static let diameterPt: CGFloat = 212
    static let ringLineWidthPt: CGFloat = 3.5
    static let ringInsetPt: CGFloat = 3
    static let minimumProgressStep: Double = 0.001

    static func normalizedProgress(elapsedSeconds: Double, durationSeconds: Double) -> Double {
        guard elapsedSeconds.isFinite, durationSeconds.isFinite, durationSeconds > 0 else {
            return 0
        }
        return min(1.0, max(0.0, elapsedSeconds / durationSeconds))
    }

    static func formattedDuration(
        elapsedSeconds: Double?,
        totalSeconds: Double?,
        fallbackMillis: Int?,
        isPlaying: Bool
    ) -> String {
        let fallbackTotal = fallbackMillis.map { Double(max(0, $0)) / 1_000.0 } ?? 0
        let total = (totalSeconds.flatMap { $0.isFinite && $0 > 0 ? $0 : nil }) ?? fallbackTotal
        let displaySeconds: Double
        if isPlaying, let elapsedSeconds, elapsedSeconds.isFinite, elapsedSeconds >= 0 {
            displaySeconds = total > 0 ? min(elapsedSeconds, total) : elapsedSeconds
        } else {
            displaySeconds = max(0, total)
        }
        let whole = Int(displaySeconds.rounded(.down))
        let minutes = whole / 60
        let seconds = whole % 60
        return String(format: "%d:%02d", minutes, seconds)
    }

    static func isVideoCircleAttachment(_ manifest: AttachmentManifest, text: String) -> Bool {
        guard manifest.kind == .video else { return false }
        let lowerFile = manifest.filename.lowercased()
        if lowerFile.contains("video-circle") || lowerFile.contains("videocircle") {
            return true
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed == "Video circle" || trimmed == String(localized: "Video circle")
    }
}

private final class VideoCircleAudioToken: NSObject {}

/// Minimal `AVPlayerLayer` UIKit backing view with `.resizeAspectFill` so circular video bubbles
/// render crisp edge-to-edge without any rectangular `VideoPlayer` chrome or modal sheet.
final class VideoCircleAVPlayerLayerUIView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }

    var playerLayer: AVPlayerLayer? {
        layer as? AVPlayerLayer
    }
}

struct VideoCircleAVPlayerLayerView: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> VideoCircleAVPlayerLayerUIView {
        let view = VideoCircleAVPlayerLayerUIView()
        view.backgroundColor = .clear
        view.isUserInteractionEnabled = false
        view.playerLayer?.videoGravity = .resizeAspectFill
        view.playerLayer?.player = player
        return view
    }

    func updateUIView(_ uiView: VideoCircleAVPlayerLayerUIView, context: Context) {
        if uiView.playerLayer?.player !== player {
            uiView.playerLayer?.player = player
        }
        if uiView.playerLayer?.videoGravity != .resizeAspectFill {
            uiView.playerLayer?.videoGravity = .resizeAspectFill
        }
    }

    static func dismantleUIView(_ uiView: VideoCircleAVPlayerLayerUIView, coordinator: ()) {
        uiView.playerLayer?.player = nil
    }
}

/// Real inline circular Video Circle player (`~212pt` diameter, `.clipShape(Circle())`) with:
/// - Animated circular perimeter progress ring tracking real `AVPlayer` playback time,
/// - Clean center play glyph that fades out smoothly while playing,
/// - Subtle bottom-rim duration pill,
/// - Tap-to-play/pause with real audio directly inline in the timeline (zero `"Video"` modal sheet!).
struct InlineVideoCirclePlayer: View {
    let manifest: AttachmentManifest
    let available: Bool
    var loadThumbnail: (() async -> CGImage?)? = nil
    let loadMedia: @MainActor () async throws -> URL

    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var thumbnailImage: CGImage?
    @State private var player: AVPlayer?
    @State private var tempFileURL: URL?
    @State private var loading = false
    @State private var playing = false
    @State private var failed = false
    @State private var ownsSession = false
    @State private var durationSeconds = 0.0
    @State private var audioToken = VideoCircleAudioToken()
    @State private var loadTask: Task<Void, Never>?

    private var diameter: CGFloat { VideoCirclePlaybackPolicy.diameterPt }
    private var innerDiameter: CGFloat {
        max(120, diameter - (VideoCirclePlaybackPolicy.ringLineWidthPt + VideoCirclePlaybackPolicy.ringInsetPt) * 2)
    }

    var body: some View {
        Button(action: handleTap) {
            TimelineView(.animation(minimumInterval: playing ? 1.0 / 30.0 : 0.25, paused: !playing)) { _ in
                let elapsed = currentElapsedSeconds()
                let effectiveDuration =
                    durationSeconds > 0
                    ? durationSeconds
                    : Double(manifest.durationMillis ?? 0) / 1_000.0
                let progress = VideoCirclePlaybackPolicy.normalizedProgress(
                    elapsedSeconds: elapsed,
                    durationSeconds: effectiveDuration
                )
                let durationText = VideoCirclePlaybackPolicy.formattedDuration(
                    elapsedSeconds: playing ? elapsed : nil,
                    totalSeconds: effectiveDuration > 0 ? effectiveDuration : nil,
                    fallbackMillis: manifest.durationMillis,
                    isPlaying: playing
                )
                ZStack {
                    // Base circle & live video or static thumbnail.
                    ZStack {
                        RadialGradient(
                            colors: [
                                VipiDesign.outgoingBubble.opacity(0.92),
                                VipiDesign.spokenFill
                            ],
                            center: .center,
                            startRadius: 12,
                            endRadius: innerDiameter * 0.55
                        )
                        if let thumbnailImage {
                            Image(decorative: thumbnailImage, scale: 1.0)
                                .resizable()
                                .scaledToFill()
                        } else if player == nil {
                            Image(systemName: "video.fill")
                                .font(.system(size: 32, weight: .medium))
                                .foregroundStyle(VipiDesign.secondary.opacity(0.45))
                                .accessibilityHidden(true)
                        }
                        if let player {
                            VideoCircleAVPlayerLayerView(player: player)
                        }
                    }
                    .frame(width: innerDiameter, height: innerDiameter)
                    .clipShape(Circle())
                    .shadow(color: VipiDesign.ink.opacity(0.14), radius: 8, y: 3)

                    // Perimeter track & animated playback progress ring.
                    let ringDiameter = diameter - VideoCirclePlaybackPolicy.ringLineWidthPt
                    Circle()
                        .stroke(VipiDesign.outline.opacity(0.32), lineWidth: VideoCirclePlaybackPolicy.ringLineWidthPt)
                        .frame(width: ringDiameter, height: ringDiameter)

                    Circle()
                        .trim(from: 0, to: progress)
                        .stroke(
                            VipiDesign.highlight,
                            style: StrokeStyle(
                                lineWidth: VideoCirclePlaybackPolicy.ringLineWidthPt,
                                lineCap: .round
                            )
                        )
                        .rotationEffect(.degrees(-90))
                        .frame(width: ringDiameter, height: ringDiameter)

                    // Clean center play / retry / loading glyph fading out during active playback.
                    centerGlyph
                        .opacity(playing ? 0 : 1)
                        .animation(
                            reduceMotion ? nil : .easeOut(duration: 0.18),
                            value: playing
                        )

                    // Subtle duration pill near the bottom rim of the circle.
                    VStack {
                        Spacer()
                        Text(verbatim: durationText)
                            .font(.caption2.weight(.semibold).monospacedDigit())
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(.black.opacity(0.54), in: Capsule())
                            .padding(.bottom, 16)
                    }
                    .frame(width: innerDiameter, height: innerDiameter)
                }
                .frame(width: diameter, height: diameter)
                .contentShape(Circle())
            }
        }
        .buttonStyle(.plain)
        .disabled(!available)
        .accessibilityLabel(
            Text(
                playing
                    ? "Pause video message"
                    : (failed ? "Retry video message" : "Play video message")
            )
        )
        .accessibilityIdentifier("video-circle-inline-\(manifest.id)")
        .task(id: "\(manifest.id)-\(available)") {
            guard available, thumbnailImage == nil, let loadThumbnail else { return }
            if let loaded = await loadThumbnail(), !Task.isCancelled {
                thumbnailImage = loaded
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { note in
            guard let player, let item = note.object as? AVPlayerItem, item === player.currentItem else { return }
            player.seek(to: .zero)
            pause()
        }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemFailedToPlayToEndTime)) { note in
            guard let item = note.object as? AVPlayerItem, item === player?.currentItem else { return }
            pause()
            failed = true
        }
        .onChange(of: available) { _, allowed in
            if !allowed { teardownPlayer() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { pause() }
        }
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
            teardownPlayer()
        }
    }

    @ViewBuilder
    private var centerGlyph: some View {
        ZStack {
            Circle()
                .fill(.black.opacity(0.46))
                .frame(width: 52, height: 52)
            if loading {
                ProgressView()
                    .tint(.white)
            } else if failed {
                Image(systemName: "arrow.clockwise")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(.white)
            } else {
                Image(systemName: "play.fill")
                    .font(.system(size: 22, weight: .semibold))
                    .foregroundStyle(.white)
                    .offset(x: 2)
            }
        }
        .shadow(color: .black.opacity(0.22), radius: 6, y: 2)
    }

    private func currentElapsedSeconds() -> Double {
        guard let player else { return 0 }
        let raw = player.currentTime().seconds
        return raw.isFinite && raw >= 0 ? raw : 0
    }

    private func handleTap() {
        guard available, !loading else { return }
        if playing {
            pause()
            return
        }
        if let player {
            startPlayback(on: player)
            return
        }
        loadAndPlay()
    }

    private func loadAndPlay() {
        guard AudioSessionCoordinator.canStartNonCallAudio() else { return }
        failed = false
        loading = true
        VoiceAudioHandoff.claim(audioToken) {
            pause()
        }
        loadTask?.cancel()
        loadTask = Task { @MainActor in
            var openedURL: URL?
            do {
                let url = try await loadMedia()
                openedURL = url
                guard !Task.isCancelled, available, VoiceAudioHandoff.owns(audioToken) else {
                    try? FileManager.default.removeItem(at: url)
                    loading = false
                    return
                }
                let asset = AVURLAsset(url: url)
                let playable = try await asset.load(.isPlayable)
                guard playable else { throw MediaCryptography.Failure.invalidFile }
                let assetDuration = try await asset.load(.duration).seconds
                guard !Task.isCancelled, available, VoiceAudioHandoff.owns(audioToken) else {
                    try? FileManager.default.removeItem(at: url)
                    loading = false
                    return
                }
                let newPlayer = AVPlayer(playerItem: AVPlayerItem(asset: asset))
                tempFileURL = url
                durationSeconds = assetDuration.isFinite && assetDuration > 0 ? assetDuration : 0
                player = newPlayer
                loading = false
                startPlayback(on: newPlayer)
            } catch {
                if let openedURL, openedURL != tempFileURL {
                    try? FileManager.default.removeItem(at: openedURL)
                }
                if !Task.isCancelled {
                    loading = false
                    failed = true
                    releaseAudioOwnership()
                }
            }
        }
    }

    private func startPlayback(on targetPlayer: AVPlayer) {
        guard AudioSessionCoordinator.canStartNonCallAudio() else {
            pause()
            return
        }
        do {
            if !ownsSession {
                VoiceAudioHandoff.claim(audioToken) {
                    pause()
                }
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.playback, mode: .default)
                AudioSessionCoordinator.markNonCallAudioActivated()
                try session.setActive(true)
                ownsSession = true
            }
            let effectiveDuration = durationSeconds
            if effectiveDuration > 0, targetPlayer.currentTime().seconds >= effectiveDuration - 0.05 {
                targetPlayer.seek(to: .zero)
            }
            targetPlayer.play()
            playing = true
        } catch {
            failed = true
            pause()
        }
    }

    private func pause() {
        player?.pause()
        playing = false
        releaseAudioOwnership()
    }

    private func releaseAudioOwnership() {
        if ownsSession {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
            ownsSession = false
        }
        VoiceAudioHandoff.release(audioToken)
    }

    private func teardownPlayer() {
        loadTask?.cancel()
        loadTask = nil
        loading = false
        player?.pause()
        player?.replaceCurrentItem(with: nil)
        player = nil
        playing = false
        durationSeconds = 0
        releaseAudioOwnership()
        if let tempFileURL {
            try? FileManager.default.removeItem(at: tempFileURL)
            self.tempFileURL = nil
        }
    }
}
