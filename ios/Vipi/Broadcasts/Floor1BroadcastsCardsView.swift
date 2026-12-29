import AVFoundation
import CryptoKit
import SwiftUI
import VipiCore

/// Real local `AVAudioPlayer`-backed player and encrypted-blob cache helper for Floor `+1`
/// voice postcards. Uses `NonCallAudioSessionBridge` so live WebRTC calls always take priority.
@MainActor
@Observable
final class BroadcastVoicePostcardPlayer: NSObject, AVAudioPlayerDelegate {
    private(set) var playingBroadcastId: String?
    private(set) var lastError: String?

    private final class PlayerBox: @unchecked Sendable {
        var player: AVAudioPlayer?
        var ownsSession = false
        var sessionGeneration: UInt64?

        func teardown() {
            player?.delegate = nil
            player?.stop()
            player = nil
            if ownsSession {
                NonCallAudioSessionBridge.deactivateFromAnyThread(
                    expectedGeneration: sessionGeneration
                )
                ownsSession = false
                sessionGeneration = nil
            }
        }

        deinit {
            teardown()
        }
    }

    @ObservationIgnored private let box = PlayerBox()
    @ObservationIgnored private var downloadTask: Task<Void, Never>?
    private(set) var downloadingBroadcastId: String?

    deinit {
        downloadTask?.cancel()
        box.teardown()
    }

    static func cacheDirectory(baseDirectory: URL = URL.applicationSupportDirectory) -> URL {
        baseDirectory
            .appendingPathComponent(BroadcastsLocalStore.directoryName, isDirectory: true)
            .appendingPathComponent("voice", isDirectory: true)
    }

    static func cachedAudioURL(
        forMediaBlobId blobId: String, baseDirectory: URL = URL.applicationSupportDirectory
    ) -> URL? {
        guard let canonical = BroadcastsPolicy.canonicalUuid(blobId) else { return nil }
        return cacheDirectory(baseDirectory: baseDirectory).appendingPathComponent("\(canonical).m4a")
    }

    static func persistPlayableCopy(
        from sourceURL: URL,
        mediaBlobId: String,
        baseDirectory: URL = URL.applicationSupportDirectory
    ) throws -> String {
        let data = try Data(contentsOf: sourceURL)
        guard !data.isEmpty else { throw MediaCryptography.Failure.invalidFile }
        let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        if let dest = cachedAudioURL(forMediaBlobId: mediaBlobId, baseDirectory: baseDirectory) {
            let dir = dest.deletingLastPathComponent()
            if !FileManager.default.fileExists(atPath: dir.path) {
                try FileManager.default.createDirectory(
                    at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700]
                )
            }
            var dirMut = dir
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? dirMut.setResourceValues(values)
            var fileMut = dest
            try data.write(to: dest, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            try? fileMut.setResourceValues(values)
        }
        return digest
    }

    static func downloadErrorMessage(for error: Error) -> String {
        if let apiError = error as? BroadcastsApiError, apiError.status == 404 {
            return String(localized: "This voice postcard is no longer available.")
        }
        return String(localized: "Couldn’t download this voice postcard right now.")
    }

    func toggle(broadcastId: String, mediaBlobId: String) {
        if playingBroadcastId == broadcastId {
            stop()
            return
        }
        stop()
        lastError = nil
        guard let url = Self.cachedAudioURL(forMediaBlobId: mediaBlobId),
            FileManager.default.fileExists(atPath: url.path)
        else {
            lastError = String(localized: "Voice postcard audio isn’t available on this device yet.")
            return
        }
        guard NonCallAudioSessionBridge.canStartNonCallAudio() else {
            lastError = String(localized: "Finish your active call to play voice postcards.")
            return
        }
        NonCallAudioSessionBridge.stopActiveVoicePlayback()
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default)
            box.sessionGeneration = NonCallAudioSessionBridge.markNonCallAudioActivated()
            try session.setActive(true)
            box.ownsSession = true
            let audioPlayer = try AVAudioPlayer(contentsOf: url)
            audioPlayer.delegate = self
            audioPlayer.prepareToPlay()
            guard audioPlayer.play() else {
                stop()
                lastError = String(localized: "Couldn’t play this voice postcard.")
                return
            }
            box.player = audioPlayer
            playingBroadcastId = broadcastId
        } catch {
            stop()
            lastError = String(localized: "Couldn’t play this voice postcard.")
        }
    }

    /// Shared voice postcard playback entrypoint: plays from local cache if available, or downloads
    /// ciphertext via `mediaTransport`, verifies SHA-256 + AES-GCM tag via `MediaCryptography.open`,
    /// writes the decrypted `.m4a` into `Broadcasts/voice/<blobId>.m4a`, and plays it.
    func toggleOrDownloadAndPlay(
        broadcastId: String,
        postcard: VoicePostcardPayload,
        downloadCiphertext: (@Sendable (MediaPart, URL) async throws -> Void)?
    ) {
        if playingBroadcastId == broadcastId || downloadingBroadcastId == broadcastId {
            stop()
            return
        }
        if let cached = Self.cachedAudioURL(forMediaBlobId: postcard.mediaBlobId),
            FileManager.default.fileExists(atPath: cached.path)
        {
            toggle(broadcastId: broadcastId, mediaBlobId: postcard.mediaBlobId)
            return
        }
        stop()
        lastError = nil
        guard let downloadCiphertext,
            let keyB64 = postcard.mediaKeyB64,
            let keyData = BroadcastsPolicy.decodeStrictBase64(keyB64),
            keyData.count == 32,
            let attachmentId = postcard.mediaAttachmentId.flatMap({ BroadcastsPolicy.canonicalUuid($0) }),
            let blobId = BroadcastsPolicy.canonicalUuid(postcard.mediaBlobId),
            let plaintextBytes64 = postcard.mediaPlaintextBytes,
            plaintextBytes64 >= 1,
            plaintextBytes64 <= Int64(MediaCryptography.maxBytes),
            let destURL = Self.cachedAudioURL(forMediaBlobId: blobId)
        else {
            lastError = String(localized: "Voice postcard audio isn’t available on this device yet.")
            return
        }
        let plaintextBytes = Int(plaintextBytes64)
        let part = MediaPart(
            blobID: blobId,
            role: "original",
            plaintextBytes: plaintextBytes,
            ciphertextBytes: plaintextBytes + 28,
            ciphertextSHA256: postcard.mediaSha256.lowercased()
        )
        downloadingBroadcastId = broadcastId
        downloadTask = Task { @MainActor [weak self] in
            let tempCipher = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-postcard-\(UUID().uuidString).ciphertext")
            defer { try? FileManager.default.removeItem(at: tempCipher) }
            do {
                try await downloadCiphertext(part, tempCipher)
                try Task.checkCancellation()
                let dir = destURL.deletingLastPathComponent()
                if !FileManager.default.fileExists(atPath: dir.path) {
                    try FileManager.default.createDirectory(
                        at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700]
                    )
                }
                _ = try await MediaCryptography.shared.open(
                    source: tempCipher,
                    destination: destURL,
                    key: keyData,
                    attachment: attachmentId,
                    part: part
                )
                try FileManager.default.setAttributes(
                    [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                    ofItemAtPath: destURL.path
                )
                var mutableDest = destURL
                var values = URLResourceValues()
                values.isExcludedFromBackup = true
                try? mutableDest.setResourceValues(values)
                var mutableDir = dir
                try? mutableDir.setResourceValues(values)
                try Task.checkCancellation()
                guard let self, self.downloadingBroadcastId == broadcastId else { return }
                self.downloadingBroadcastId = nil
                self.downloadTask = nil
                self.toggle(broadcastId: broadcastId, mediaBlobId: blobId)
            } catch is CancellationError {
                return
            } catch {
                guard let self, self.downloadingBroadcastId == broadcastId else { return }
                self.downloadingBroadcastId = nil
                self.downloadTask = nil
                self.lastError = Self.downloadErrorMessage(for: error)
            }
        }
    }

    func stop() {
        downloadTask?.cancel()
        downloadTask = nil
        downloadingBroadcastId = nil
        box.player?.delegate = nil
        box.player?.stop()
        box.player = nil
        playingBroadcastId = nil
        if box.ownsSession {
            NonCallAudioSessionBridge.deactivateIfSafe(expectedGeneration: box.sessionGeneration)
            box.ownsSession = false
            box.sessionGeneration = nil
        }
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        let finishedID = ObjectIdentifier(player)
        Task { @MainActor [weak self] in
            if let current = self?.box.player, ObjectIdentifier(current) == finishedID {
                self?.stop()
            }
        }
    }
}

/// Composer tab modes inside Floor `+1` Broadcasts (Daily Rituals live contextually on Floor `0`).
public enum BroadcastComposerTab: String, CaseIterable, Sendable {
    case statusNote
    case voicePostcard
}

private let alabasterCardColor = Color(red: 1.0, green: 0.988, blue: 0.973)
private let espressoInkColor = Color(red: 0.133, green: 0.082, blue: 0.118)
private let warmPlumSubColor = Color(red: 0.365, green: 0.275, blue: 0.322)
private let warmPlumPlaceholderColor = espressoInkColor.opacity(0.65)
private let terracottaActionColor = Color(red: 0.769, green: 0.333, blue: 0.247)

private func formatRemainingExpiry(expiresAtMs: Int64, nowMs: Int64) -> String {
    let remainingMs = max(60_000, expiresAtMs - nowMs)
    let hours = remainingMs / 3_600_000
    if hours >= 1 {
        return String(format: String(localized: "%1$lldh left"), hours)
    }
    let minutes = max(1, remainingMs / 60_000)
    return String(format: String(localized: "%1$lldm left"), minutes)
}

private func solarHeaderTint(minuteOfDay: Int) -> Color {
    let mod = ((minuteOfDay % 1440) + 1440) % 1440
    if (300..<660).contains(mod) { return Color(red: 0.988, green: 0.910, blue: 0.835) }
    if (990..<1185).contains(mod) { return Color(red: 0.980, green: 0.843, blue: 0.765) }
    if mod >= 1185 || mod < 300 { return Color(red: 0.961, green: 0.871, blue: 0.769) }
    return Color(red: 0.969, green: 0.937, blue: 0.886)
}

struct Floor1TetheredDeckCardView: View {
    let card: BroadcastDeckCard
    let state: Floor1BroadcastsUiState
    let actions: Floor1BroadcastsActions
    let avatarSlot: Int
    let placeClockSubtitle: String

    var body: some View {
        switch card {
        case .momentCard(let record, let moment):
            CircleMomentEditorialCardView(
                record: record,
                moment: moment,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                minuteOfDay: state.localMinuteOfDay,
                avatarSlot: avatarSlot,
                placeClockSubtitle: placeClockSubtitle,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .voicePostcardCard(let record, let postcard):
            VoicePostcardEditorialCardView(
                record: record,
                postcard: postcard,
                isPlaying: state.playingVoiceBroadcastId == record.envelope.broadcastId,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                minuteOfDay: state.localMinuteOfDay,
                avatarSlot: avatarSlot,
                placeClockSubtitle: placeClockSubtitle,
                onTogglePlayback: actions.onToggleVoicePlayback,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .statusNoteCard(let record, let note):
            StatusNoteEditorialCardView(
                record: record,
                statusNote: note,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                minuteOfDay: state.localMinuteOfDay,
                avatarSlot: avatarSlot,
                placeClockSubtitle: placeClockSubtitle,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .sundayDigestCard(_, let digest):
            SundayDigestEditorialCardView(digest: digest)
        case .ritualClusterCard:
            EmptyView()
        }
    }
}

private struct AtmosphericPostcardShellView<Content: View>: View {
    let minuteOfDay: Int
    @ViewBuilder let content: () -> Content

    var body: some View {
        let tint = solarHeaderTint(minuteOfDay: minuteOfDay)
        VStack(alignment: .leading, spacing: 14) {
            content()
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            LinearGradient(
                stops: [
                    .init(color: tint.opacity(0.75), location: 0.0),
                    .init(color: alabasterCardColor, location: 0.36),
                    .init(color: alabasterCardColor, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            ),
            in: RoundedRectangle(cornerRadius: 26, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 26, style: .continuous)
                .strokeBorder(terracottaActionColor.opacity(0.24), lineWidth: 1)
        )
    }
}

/// Contact-anchored header: 44pt live Mirror portrait + bold contact name + neighborhood & clock.
private struct BroadcastPostcardHeaderView: View {
    let record: DecryptedBroadcastRecord
    let nowMs: Int64
    let avatarSlot: Int
    let placeClockSubtitle: String

    var body: some View {
        let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: avatarSlot)
        let identity = MirrorIdentityDescriptor(
            revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts
        )
        let expiry = formatRemainingExpiry(expiresAtMs: record.envelope.expiresAtMs, nowMs: nowMs)

        HStack(spacing: 11) {
            MirrorAvatarCanvas(
                identity: identity,
                catalog: MirrorV3CatalogCodec.corePackV3,
                surface: .mirrorStudio,
                activeClips: [],
                explicitReduceMotion: true,
                showHybridCornerBadge: false,
                borderless: true,
                framing: .portrait
            )
            .frame(width: 44, height: 44)
            .clipShape(Circle())
            .overlay(Circle().strokeBorder(terracottaActionColor.opacity(0.72), lineWidth: 2))

            VStack(alignment: .leading, spacing: 2) {
                Text(record.senderDisplayName)
                    .font(.system(size: 16, weight: .bold, design: .rounded))
                    .foregroundStyle(espressoInkColor)
                    .lineLimit(1)
                Text(verbatim: "\(placeClockSubtitle) · \(expiry)")
                    .font(.system(size: 12))
                    .foregroundStyle(warmPlumSubColor)
                    .lineLimit(1)
            }
            Spacer(minLength: 0)
        }
    }
}

/// Playful 1-tap reaction pills + Locket-style private 1:1 DM reply capsule (`> 12:1` contrast).
private struct BroadcastPrivateDmReplyLineView: View {
    let broadcastId: String
    let peerFirstName: String
    let isSelfCard: Bool
    let onSendPrivateReply: (String, String) -> Void

    @State private var draft: String = ""
    @State private var activeReaction: String?

    var body: some View {
        if !isSelfCard {
            HStack(spacing: 8) {
                HStack(spacing: 4) {
                    ForEach(["♥", "☕", "🏮"], id: \.self) { glyph in
                        let selected = activeReaction == glyph
                        Button {
                            VipiHaptics.selectionChanged()
                            activeReaction = glyph
                            onSendPrivateReply(broadcastId, glyph)
                        } label: {
                            Text(verbatim: glyph)
                                .font(.system(size: 15))
                                .foregroundStyle(espressoInkColor)
                                .frame(width: 44, height: 44)
                                .background(
                                    selected
                                        ? Color(red: 0.980, green: 0.843, blue: 0.765)
                                        : Color(red: 0.957, green: 0.929, blue: 0.894),
                                    in: Circle()
                                )
                                .overlay(
                                    Circle().strokeBorder(
                                        selected ? terracottaActionColor : espressoInkColor.opacity(0.10),
                                        lineWidth: 1
                                    )
                                )
                        }
                        .buttonStyle(VipiPressStyle())
                    }
                }

                HStack(spacing: 8) {
                    TextField(
                        "",
                        text: $draft,
                        prompt: Text(
                            String(format: String(localized: "Reply privately to %1$@…"), peerFirstName)
                        )
                        .foregroundStyle(warmPlumPlaceholderColor)
                    )
                    .font(.system(size: 13))
                    .foregroundStyle(espressoInkColor)
                    .tint(terracottaActionColor)

                    let clean = BroadcastGraphemes.sanitizeSingleLine(draft)
                    Button {
                        VipiHaptics.selectionChanged()
                        let textToSend = clean.isEmpty ? String(localized: "Thinking of you") : clean
                        onSendPrivateReply(broadcastId, textToSend)
                        draft = ""
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(Color(red: 1.0, green: 0.988, blue: 0.969))
                            .frame(width: 36, height: 36)
                            .background(terracottaActionColor, in: Circle())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(Text(String(localized: "Reply 1:1")))
                }
                .padding(.leading, 14)
                .padding(.trailing, 4)
                .padding(.vertical, 4)
                .frame(minHeight: 44)
                .background(Color(red: 0.961, green: 0.933, blue: 0.898), in: Capsule())
                .overlay(Capsule().strokeBorder(espressoInkColor.opacity(0.12), lineWidth: 1))
            }
        }
    }
}

struct CircleMomentEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let moment: CircleMomentPayload
    let selfUserId: String
    let nowMs: Int64
    var minuteOfDay: Int = 1050
    var avatarSlot: Int = 0
    var placeClockSubtitle: String = "Williamsburg · 17:30"
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        AtmosphericPostcardShellView(minuteOfDay: minuteOfDay) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, avatarSlot: avatarSlot, placeClockSubtitle: placeClockSubtitle
            )
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [
                            Color(red: 0.980, green: 0.847, blue: 0.761),
                            Color(red: 0.937, green: 0.682, blue: 0.627),
                            Color(red: 0.851, green: 0.545, blue: 0.486)
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .frame(height: 164)

            if let caption = moment.caption, !caption.isEmpty {
                Text(caption)
                    .font(.system(size: 18, design: .serif))
                    .foregroundStyle(espressoInkColor)
            }

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                peerFirstName: String(
                    record.senderDisplayName.split(separator: " ").first ?? Substring(record.senderDisplayName)),
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
    }
}

struct VoicePostcardEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let postcard: VoicePostcardPayload
    let isPlaying: Bool
    let selfUserId: String
    let nowMs: Int64
    var minuteOfDay: Int = 1050
    var avatarSlot: Int = 1
    var placeClockSubtitle: String = "Kyoto · 22:15"
    let onTogglePlayback: (String) -> Void
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        let durationSec = max(1, (postcard.durationMs + 500) / 1_000)
        AtmosphericPostcardShellView(minuteOfDay: minuteOfDay) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, avatarSlot: avatarSlot, placeClockSubtitle: placeClockSubtitle
            )

            HStack(spacing: 14) {
                Button {
                    onTogglePlayback(record.envelope.broadcastId)
                } label: {
                    Circle()
                        .fill(terracottaActionColor)
                        .frame(width: 46, height: 46)
                        .overlay(
                            Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                                .foregroundStyle(Color(red: 1.0, green: 0.988, blue: 0.969))
                        )
                }
                .accessibilityLabel(
                    isPlaying ? String(localized: "Pause postcard") : String(localized: "Play postcard")
                )
                .buttonStyle(VipiPressStyle())

                VoiceWaveformCanvasView(
                    samples: postcard.waveformSamples,
                    activeFraction: isPlaying ? 0.58 : 0.35
                )
                .frame(height: 38)

                Text(String(format: "0:%02lld", durationSec))
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(warmPlumSubColor)
            }

            if let transcript = postcard.transcriptHint, !transcript.isEmpty {
                Text("“\(transcript)”")
                    .font(.system(size: 17, design: .serif).italic())
                    .foregroundStyle(espressoInkColor)
            }

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                peerFirstName: String(
                    record.senderDisplayName.split(separator: " ").first ?? Substring(record.senderDisplayName)),
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
    }
}

struct VoiceWaveformCanvasView: View {
    let samples: [Int]
    let activeFraction: Double

    var body: some View {
        Canvas { context, size in
            guard !samples.isEmpty else { return }
            let count = min(samples.count, BroadcastsPolicy.maxVoiceWaveformSamples)
            let step = size.width / CGFloat(count)
            let barW = max(3.0, step * 0.58)
            for idx in 0..<count {
                let norm = CGFloat(min(max(samples[idx], 10), 100)) / 100.0
                let barH = max(5, size.height * norm)
                let filled = (Double(idx) / Double(count)) <= activeFraction
                let rect = CGRect(x: CGFloat(idx) * step, y: (size.height - barH) * 0.5, width: barW, height: barH)
                context.fill(
                    Path(roundedRect: rect, cornerRadius: barW * 0.5),
                    with: .color(filled ? terracottaActionColor : Color(red: 0.847, green: 0.773, blue: 0.741))
                )
            }
        }
    }
}

struct StatusNoteEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let statusNote: StatusNotePayload
    let selfUserId: String
    let nowMs: Int64
    var minuteOfDay: Int = 1050
    var avatarSlot: Int = 2
    var placeClockSubtitle: String = "Park Slope · 18:10"
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        AtmosphericPostcardShellView(minuteOfDay: minuteOfDay) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, avatarSlot: avatarSlot, placeClockSubtitle: placeClockSubtitle
            )

            HStack(alignment: .top, spacing: 12) {
                if let emoji = statusNote.moodEmoji, !emoji.isEmpty {
                    Text(emoji)
                        .font(.system(size: 19))
                        .frame(width: 38, height: 38)
                        .background(Color(red: 0.980, green: 0.843, blue: 0.765).opacity(0.65), in: Circle())
                }
                Text(statusNote.text)
                    .font(.system(size: 22, design: .serif))
                    .foregroundStyle(espressoInkColor)
                    .fixedSize(horizontal: false, vertical: true)
            }

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                peerFirstName: String(
                    record.senderDisplayName.split(separator: " ").first ?? Substring(record.senderDisplayName)),
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
    }
}

struct SundayDigestEditorialCardView: View {
    let digest: SundayDigestPayload

    var body: some View {
        AtmosphericPostcardShellView(minuteOfDay: 540) {
            Text(String(format: String(localized: "Week of %1$@"), digest.weekStartIsoDate))
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(warmPlumSubColor)

            Text(digest.summaryLine)
                .font(.system(size: 20, design: .serif))
                .foregroundStyle(espressoInkColor)

            if !digest.friendDisplayNames.isEmpty {
                Text(digest.friendDisplayNames.joined(separator: " · "))
                    .font(.system(size: 13))
                    .foregroundStyle(warmPlumSubColor)
            }
        }
    }
}

struct BroadcastComposerCardView: View {
    let onPublishStatusNote: (String, String?) -> Void
    let onPublishVoicePostcard: (Int64, [Int]) -> Void
    var onPublishVoicePostcardMedia: ((URL, Int64, [Int]) -> Void)? = nil
    let onDismiss: () -> Void

    @State private var selectedTab: BroadcastComposerTab = .statusNote
    @State private var noteDraft: String = ""
    @State private var selectedEmoji: String? = "☕"
    @State private var recorder: any BroadcastVoiceRecording = BroadcastVoiceRecorderBridge.makeRecorder()
    @State private var liveElapsedMs: Int64 = 0
    @State private var liveWaveform: [Int] = []
    @State private var recordedMedia: BroadcastRecordedVoiceClip?
    @State private var recordedDurationMs: Int64 = 0
    @State private var voiceError: String?
    @State private var meterTask: Task<Void, Never>?

    var body: some View {
        AtmosphericPostcardShellView(minuteOfDay: 1050) {
            HStack(spacing: 8) {
                tabPill(.statusNote, label: String(localized: "Postcard Note"))
                tabPill(.voicePostcard, label: String(localized: "Voice Postcard"))
                Spacer()
                Button {
                    cleanupVoiceCapture()
                    onDismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(warmPlumSubColor)
                        .frame(width: 44, height: 44)
                        .contentShape(Circle())
                }
            }

            switch selectedTab {
            case .statusNote:
                statusComposerBody
            case .voicePostcard:
                voiceComposerBody
            }
        }
        .onDisappear {
            cleanupVoiceCapture()
        }
    }

    private func tabPill(_ tab: BroadcastComposerTab, label: String) -> some View {
        let active = selectedTab == tab
        return Button {
            selectedTab = tab
        } label: {
            Text(label)
                .font(.system(size: 13, weight: active ? .bold : .medium, design: .rounded))
                .foregroundStyle(active ? espressoInkColor : warmPlumSubColor)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .frame(minWidth: 44, minHeight: 44)
                .background(
                    active
                        ? Color(red: 0.984, green: 0.890, blue: 0.831)
                        : Color(red: 0.957, green: 0.925, blue: 0.886),
                    in: Capsule()
                )
                .overlay(
                    Capsule().strokeBorder(active ? terracottaActionColor.opacity(0.65) : Color.clear, lineWidth: 1)
                )
        }
        .buttonStyle(VipiPressStyle())
    }

    private var statusComposerBody: some View {
        let count = BroadcastGraphemes.count(noteDraft)
        let isValid: Bool = {
            if case .ok = BroadcastsInnerCodec.validateStatusNote(noteDraft, moodEmoji: selectedEmoji) {
                return true
            }
            return false
        }()

        return VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 8) {
                ForEach(["☕", "🌿", "🍜", "🌙", "📖"], id: \.self) { emoji in
                    let active = selectedEmoji == emoji
                    Button {
                        selectedEmoji = active ? nil : emoji
                    } label: {
                        Text(emoji)
                            .font(.system(size: 18))
                            .frame(width: 44, height: 44)
                            .background(
                                active
                                    ? Color(red: 0.980, green: 0.843, blue: 0.765)
                                    : Color(red: 0.957, green: 0.929, blue: 0.894),
                                in: Circle()
                            )
                            .overlay(
                                Circle().strokeBorder(
                                    active ? terracottaActionColor : espressoInkColor.opacity(0.10),
                                    lineWidth: 1
                                )
                            )
                    }
                }
            }

            TextField(
                "",
                text: $noteDraft,
                prompt: Text(String(localized: "Write a calm 24-hour note (up to 60 characters)…"))
                    .foregroundStyle(warmPlumPlaceholderColor)
            )
            .onChange(of: noteDraft) { _, raw in
                let truncated = BroadcastsInnerCodec.truncateStatusNoteDraft(raw)
                if truncated != raw { noteDraft = truncated }
            }
            .font(.system(size: 18, design: .serif))
            .foregroundStyle(espressoInkColor)
            .tint(terracottaActionColor)

            HStack {
                Text("\(count) / \(BroadcastsPolicy.maxStatusNoteGraphemes)")
                    .font(.caption)
                    .foregroundStyle(warmPlumSubColor)
                Spacer()
                Button {
                    let cleanNote = BroadcastsInnerCodec.truncateStatusNote(noteDraft)
                    onPublishStatusNote(cleanNote, selectedEmoji)
                    noteDraft = ""
                } label: {
                    Text(String(localized: "Share 24h Note"))
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .foregroundStyle(Color(red: 1.0, green: 0.988, blue: 0.969))
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .frame(minWidth: 44, minHeight: 44)
                        .background(
                            isValid ? terracottaActionColor : terracottaActionColor.opacity(0.36),
                            in: Capsule()
                        )
                }
                .disabled(!isValid)
                .buttonStyle(VipiPressStyle())
            }
        }
    }

    private var voiceComposerBody: some View {
        let isRecording = recorder.phase == .recording
        let ready = !isRecording && recordedMedia != nil && recordedDurationMs >= 400
        let displaySamples = liveWaveform.isEmpty ? Array(repeating: 14, count: 24) : liveWaveform
        let activeFraction = isRecording ? 1.0 : (ready ? 1.0 : 0.20)
        let activeMs = isRecording ? liveElapsedMs : recordedDurationMs
        let secondsLabel = String(format: "0:%02lld", min(60, max(0, activeMs / 1_000)))

        return VStack(spacing: 12) {
            HStack(spacing: 10) {
                VoiceWaveformCanvasView(
                    samples: displaySamples,
                    activeFraction: activeFraction
                )
                .frame(height: 40)

                Text(verbatim: secondsLabel)
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(isRecording ? terracottaActionColor : warmPlumSubColor)
            }

            if let voiceError, !voiceError.isEmpty {
                Text(voiceError)
                    .font(.caption)
                    .foregroundStyle(terracottaActionColor)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            HStack {
                Button {
                    if isRecording {
                        stopRealVoiceRecording()
                    } else {
                        startRealVoiceRecording()
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: isRecording ? "stop.fill" : "mic.fill")
                            .font(.system(size: 12, weight: .bold))
                        Text(
                            isRecording
                                ? String(localized: "Stop recording")
                                : (ready ? String(localized: "Re-record") : String(localized: "Record up to 60s"))
                        )
                    }
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .foregroundStyle(espressoInkColor)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(minWidth: 44, minHeight: 44)
                    .background(Color(red: 0.957, green: 0.929, blue: 0.894), in: Capsule())
                }

                Spacer()

                Button {
                    publishCapturedVoicePostcard()
                } label: {
                    Text(String(localized: "Share Voice Postcard"))
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .foregroundStyle(Color(red: 1.0, green: 0.988, blue: 0.969))
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .frame(minWidth: 44, minHeight: 44)
                        .background(
                            ready ? terracottaActionColor : terracottaActionColor.opacity(0.36),
                            in: Capsule()
                        )
                }
                .disabled(!ready)
            }
        }
    }

    private func startRealVoiceRecording() {
        cleanupVoiceCapture()
        voiceError = nil
        VipiHaptics.voiceRecordStart()
        Task { @MainActor in
            await recorder.begin()
            switch recorder.phase {
            case .recording:
                startVoiceMetering()
            case .denied:
                voiceError = String(localized: "Microphone access is required to record a Voice Postcard.")
                VipiHaptics.validationFailed()
            case .permissionReady:
                voiceError = String(localized: "Tap Record again to start recording.")
            case .failed:
                voiceError = String(localized: "Couldn’t start microphone recording.")
                VipiHaptics.validationFailed()
            default:
                break
            }
        }
    }

    private func startVoiceMetering() {
        meterTask?.cancel()
        meterTask = Task { @MainActor in
            while !Task.isCancelled && recorder.phase == .recording {
                let elapsedMs = Int64((max(0, recorder.currentTime) * 1_000).rounded())
                liveElapsedMs = min(BroadcastsPolicy.maxVoicePostcardDurationMs, elapsedMs)
                let amp = Int((min(1.0, max(0.0, recorder.level)) * 86.0 + 14.0).rounded())
                liveWaveform.append(amp)
                if liveWaveform.count > 48 {
                    liveWaveform.removeFirst(liveWaveform.count - 48)
                }
                if elapsedMs >= BroadcastsPolicy.maxVoicePostcardDurationMs {
                    stopRealVoiceRecording()
                    return
                }
                try? await Task.sleep(for: .milliseconds(80))
            }
        }
    }

    private func stopRealVoiceRecording() {
        meterTask?.cancel()
        meterTask = nil
        recorder.stop()
        Task { @MainActor in
            var tries = 0
            while recorder.phase == .recording && tries < 6 {
                try? await Task.sleep(for: .milliseconds(50))
                tries += 1
            }
            if let media = recorder.take() {
                recordedMedia = media
                let clamped = max(liveElapsedMs, Int64((recorder.seconds * 1_000).rounded()))
                recordedDurationMs = max(1_000, min(BroadcastsPolicy.maxVoicePostcardDurationMs, clamped))
                let realBins = recorder.capturedWaveform.map { Int((min(1.0, max(0.0, $0)) * 86.0 + 14.0).rounded()) }
                if !realBins.isEmpty {
                    liveWaveform = Array(realBins.prefix(BroadcastsPolicy.maxVoiceWaveformSamples))
                } else if liveWaveform.isEmpty {
                    liveWaveform = [22, 42, 34, 52, 28]
                }
                VipiHaptics.selectionChanged()
            } else {
                voiceError = String(localized: "Recording was too short. Try again.")
                VipiHaptics.validationFailed()
            }
        }
    }

    private func publishCapturedVoicePostcard() {
        guard let media = recordedMedia else { return }
        let fallbackSamples = liveWaveform.isEmpty ? [24, 48, 36] : liveWaveform
        let samples = Array(fallbackSamples.prefix(BroadcastsPolicy.maxVoiceWaveformSamples))
        let durMs = max(1_000, min(BroadcastsPolicy.maxVoicePostcardDurationMs, recordedDurationMs))
        if let onPublishVoicePostcardMedia {
            onPublishVoicePostcardMedia(media.url, durMs, samples)
            // Caller takes ownership of copying/uploading and cleaning up the URL.
            recordedMedia = nil
        } else {
            onPublishVoicePostcard(durMs, samples)
            media.discard()
            recordedMedia = nil
        }
        recordedDurationMs = 0
        liveElapsedMs = 0
        liveWaveform = []
    }

    private func cleanupVoiceCapture() {
        meterTask?.cancel()
        meterTask = nil
        recorder.cancel()
        recordedMedia?.discard()
        recordedMedia = nil
        recordedDurationMs = 0
        liveElapsedMs = 0
        liveWaveform = []
    }
}
