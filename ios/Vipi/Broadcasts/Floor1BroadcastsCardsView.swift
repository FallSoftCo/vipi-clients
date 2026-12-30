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

private func formatRemainingExpiry(expiresAtMs: Int64, nowMs: Int64) -> String {
    let remainingMs = max(60_000, expiresAtMs - nowMs)
    let hours = remainingMs / 3_600_000
    if hours >= 1 {
        return String(format: String(localized: "%1$lldh left"), hours)
    }
    let minutes = max(1, remainingMs / 60_000)
    return String(format: String(localized: "%1$lldm left"), minutes)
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

/// Authentic sharp-cornered (`2pt` max) physical vintage postcard shell with airmail perimeter
/// stripes, organic tilt, cotton fibers, vertical center divider, scalloped stamp, and ink postmark.
private struct SkeuomorphicPostcardShellView<Content: View>: View {
    let seedKey: String
    var showCorrespondenceLines: Bool = true
    var showCenterDivider: Bool = true
    var stampAvatarSlot: Int? = nil
    var placeClockSubtitle: String = ""
    @ViewBuilder let content: () -> Content

    var body: some View {
        ZStack(alignment: .topTrailing) {
            VStack(alignment: .leading, spacing: 12) {
                content()
            }
            .padding(.horizontal, 22)
            .padding(.top, 20)
            .padding(.bottom, 18)
            .frame(maxWidth: .infinity, alignment: .leading)

            if let stampAvatarSlot {
                PostcardStampAndPostmarkView(
                    avatarSlot: stampAvatarSlot,
                    placeClockSubtitle: placeClockSubtitle,
                    seedKey: seedKey
                )
                .padding(.top, 18)
                .padding(.trailing, 18)
            }
        }
        .background(
            PostcardCottonPaperView(
                seedKey: seedKey,
                showCorrespondenceLines: showCorrespondenceLines,
                showAirmailBorder: true,
                showCenterDivider: showCenterDivider
            )
        )
        .rotationEffect(.degrees(PostcardGeometry.cardTiltDegrees(seedText: seedKey)))
    }
}

/// Vintage printed `"POST CARD"` small-caps serif header beside the right-hand stamp & postmark.
private struct BroadcastPostcardHeaderView: View {
    let record: DecryptedBroadcastRecord
    let nowMs: Int64
    let placeClockSubtitle: String
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        let expiry = formatRemainingExpiry(expiresAtMs: record.envelope.expiresAtMs, nowMs: nowMs)
        let city = PostcardGeometry.parseCityAndTime(from: placeClockSubtitle).city.capitalized

        VStack(alignment: .leading, spacing: 3) {
            Text(verbatim: "POST CARD")
                .font(.system(size: 10, weight: .bold, design: .serif))
                .tracking(2.4)
                .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
            Text(record.senderDisplayName)
                .font(.system(size: 19, weight: .semibold, design: .serif))
                .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
                .lineLimit(1)
            Text(verbatim: "\(city) · \(expiry)")
                .font(.system(size: 10.5, design: .monospaced))
                .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
                .lineLimit(1)
        }
        .padding(.trailing, 134)
        .padding(.bottom, 8)
    }
}

/// Strictly private 1-to-1 ink-stamped reaction marks (zero grey SaaS circles, zero public counts)
/// paired with a classic ruled stationery ink reply baseline (zero rounded pill textbox).
private struct BroadcastPrivateDmReplyLineView: View {
    let broadcastId: String
    let peerFirstName: String
    let isSelfCard: Bool
    let onSendPrivateReply: (String, String) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var draft: String = ""
    @State private var selectedByBroadcastId: [String: String] = [:]

    var body: some View {
        if !isSelfCard {
            let isDark = colorScheme == .dark
            let ink = PostcardStationeryPalette.ink(isDark: isDark)
            let secondary = PostcardStationeryPalette.secondaryInk(isDark: isDark)
            let accent = PostcardStationeryPalette.terracotta(isDark: isDark)
            let rule = PostcardStationeryPalette.borderRule(isDark: isDark)
            let activeReaction = selectedByBroadcastId[broadcastId]

            HStack(alignment: .bottom, spacing: 10) {
                HStack(spacing: 0) {
                    ForEach(PostcardPrivateReactionPolicy.glyphs, id: \.self) { glyph in
                        let selected = activeReaction == glyph
                        Button {
                            VipiHaptics.selectionChanged()
                            selectedByBroadcastId[broadcastId] = glyph
                            onSendPrivateReply(broadcastId, glyph)
                        } label: {
                            Text(verbatim: PostcardPrivateReactionPolicy.displayLabel(for: glyph))
                                .font(.system(size: 16))
                                .foregroundStyle(selected ? accent : ink.opacity(0.76))
                                .frame(width: 44, height: 44)
                                .background {
                                    if selected {
                                        Circle()
                                            .strokeBorder(accent.opacity(0.72), lineWidth: 1.2)
                                            .padding(6)
                                    }
                                }
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityLabel(
                            PostcardPrivateReactionPolicy.accessibilityDescription(
                                for: glyph,
                                peerFirstName: peerFirstName,
                                isSelected: selected
                            )
                        )
                        .accessibilityIdentifier("postcard-private-reaction-\(glyph)")
                    }
                }

                VStack(spacing: 2) {
                    HStack(spacing: 6) {
                        TextField(
                            "",
                            text: $draft,
                            prompt: Text(String(localized: "Reply privately…"))
                                .font(.system(size: 13.5, design: .serif).italic())
                                .foregroundStyle(secondary.opacity(0.85))
                        )
                        .font(.system(size: 14, design: .serif))
                        .foregroundStyle(ink)
                        .tint(accent)
                        .frame(minHeight: 34)

                        let clean = BroadcastGraphemes.sanitizeSingleLine(draft)
                        Button {
                            VipiHaptics.selectionChanged()
                            let textToSend = clean.isEmpty ? String(localized: "Thinking of you") : clean
                            onSendPrivateReply(broadcastId, textToSend)
                            draft = ""
                        } label: {
                            Image(systemName: "arrow.up.right")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(accent)
                                .frame(width: 44, height: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityLabel(Text(String(localized: "Reply 1:1")))
                    }
                    Rectangle()
                        .fill(rule.opacity(0.95))
                        .frame(height: 0.9)
                }
                .accessibilityIdentifier("postcard-ruled-reply-line")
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
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        SkeuomorphicPostcardShellView(
            seedKey: record.envelope.broadcastId,
            stampAvatarSlot: avatarSlot,
            placeClockSubtitle: placeClockSubtitle
        ) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, placeClockSubtitle: placeClockSubtitle
            )
            RoundedRectangle(cornerRadius: PostcardGeometry.cardCornerRadiusPt, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [
                            Color(red: 0.96, green: 0.82, blue: 0.72),
                            Color(red: 0.91, green: 0.65, blue: 0.57),
                            Color(red: 0.79, green: 0.49, blue: 0.43)
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .frame(height: 156)
                .overlay(
                    RoundedRectangle(cornerRadius: PostcardGeometry.cardCornerRadiusPt, style: .continuous)
                        .strokeBorder(PostcardStationeryPalette.borderRule(isDark: isDark), lineWidth: 0.9)
                )

            if let caption = moment.caption, !caption.isEmpty {
                Text(caption)
                    .font(.system(size: 18, design: .serif))
                    .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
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
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        let accent = PostcardStationeryPalette.terracotta(isDark: isDark)
        let durationSec = max(1, (postcard.durationMs + 500) / 1_000)

        SkeuomorphicPostcardShellView(
            seedKey: record.envelope.broadcastId,
            stampAvatarSlot: avatarSlot,
            placeClockSubtitle: placeClockSubtitle
        ) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, placeClockSubtitle: placeClockSubtitle
            )

            // Printed seamlessly onto the cotton stationery (zero nested white card box)
            HStack(spacing: 14) {
                Button {
                    onTogglePlayback(record.envelope.broadcastId)
                } label: {
                    Circle()
                        .fill(accent)
                        .frame(width: 44, height: 44)
                        .overlay(
                            Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(isDark ? Color(red: 0.16, green: 0.12, blue: 0.13) : Color.white)
                        )
                        .overlay(
                            Circle().strokeBorder(
                                PostcardStationeryPalette.borderRule(isDark: isDark), lineWidth: 1.0
                            )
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
                .frame(height: 36)

                Text(String(format: "0:%02lld", durationSec))
                    .font(.system(size: 12, weight: .semibold, design: .monospaced))
                    .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
            }
            .padding(.vertical, 6)

            if let transcript = postcard.transcriptHint, !transcript.isEmpty {
                Text("“\(transcript)”")
                    .font(.system(size: 17, design: .serif).italic())
                    .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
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
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        let activeColor = PostcardStationeryPalette.terracotta(isDark: isDark)
        let inactiveColor = PostcardStationeryPalette.waveformInactive(isDark: isDark)
        Canvas { context, size in
            guard !samples.isEmpty else { return }
            let count = min(samples.count, BroadcastsPolicy.maxVoiceWaveformSamples)
            let step = size.width / CGFloat(count)
            let barW = max(2.6, step * 0.56)
            for idx in 0..<count {
                let norm = CGFloat(min(max(samples[idx], 10), 100)) / 100.0
                let barH = max(5, size.height * norm)
                let filled = (Double(idx) / Double(count)) <= activeFraction
                let rect = CGRect(x: CGFloat(idx) * step, y: (size.height - barH) * 0.5, width: barW, height: barH)
                context.fill(
                    Path(roundedRect: rect, cornerRadius: barW * 0.5),
                    with: .color(filled ? activeColor : inactiveColor)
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
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        SkeuomorphicPostcardShellView(
            seedKey: record.envelope.broadcastId,
            stampAvatarSlot: avatarSlot,
            placeClockSubtitle: placeClockSubtitle
        ) {
            BroadcastPostcardHeaderView(
                record: record, nowMs: nowMs, placeClockSubtitle: placeClockSubtitle
            )

            HStack(alignment: .top, spacing: 10) {
                if let emoji = statusNote.moodEmoji, !emoji.isEmpty {
                    Text(emoji)
                        .font(.system(size: 20))
                        .padding(.top, 2)
                }
                Text(statusNote.text)
                    .font(.system(size: 21, design: .serif))
                    .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.vertical, 6)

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
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        SkeuomorphicPostcardShellView(
            seedKey: digest.weekStartIsoDate,
            showCorrespondenceLines: true
        ) {
            Text(String(format: String(localized: "Week of %1$@"), digest.weekStartIsoDate))
                .font(.system(size: 11.5, weight: .semibold, design: .monospaced))
                .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))

            Text(digest.summaryLine)
                .font(.system(size: 20, design: .serif))
                .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))

            if !digest.friendDisplayNames.isEmpty {
                Text(digest.friendDisplayNames.joined(separator: " · "))
                    .font(.system(size: 13, design: .serif))
                    .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
            }
        }
    }
}

struct BroadcastComposerCardView: View {
    let onPublishStatusNote: (String, String?) -> Void
    let onPublishVoicePostcard: (Int64, [Int]) -> Void
    var onPublishVoicePostcardMedia: ((URL, Int64, [Int]) -> Void)? = nil
    let onDismiss: () -> Void

    @Environment(\.colorScheme) private var colorScheme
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
        let isDark = colorScheme == .dark
        SkeuomorphicPostcardShellView(seedKey: "composer", showCorrespondenceLines: false, showCenterDivider: false) {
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
                        .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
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
        let isDark = colorScheme == .dark
        let active = selectedTab == tab
        let accent = PostcardStationeryPalette.terracotta(isDark: isDark)
        return Button {
            selectedTab = tab
        } label: {
            VStack(spacing: 4) {
                Text(label)
                    .font(.system(size: 12.5, weight: active ? .bold : .medium, design: .serif))
                    .foregroundStyle(
                        active
                            ? PostcardStationeryPalette.ink(isDark: isDark)
                            : PostcardStationeryPalette.secondaryInk(isDark: isDark)
                    )
                Rectangle()
                    .fill(active ? accent : Color.clear)
                    .frame(height: 1.4)
            }
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, 8)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
    }

    private var statusComposerBody: some View {
        let isDark = colorScheme == .dark
        let accent = PostcardStationeryPalette.terracotta(isDark: isDark)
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
                            .background {
                                if active {
                                    Circle().strokeBorder(accent.opacity(0.75), lineWidth: 1.2).padding(6)
                                }
                            }
                            .contentShape(Rectangle())
                    }
                }
            }

            TextField(
                "",
                text: $noteDraft,
                prompt: Text(String(localized: "Write a calm 24-hour note (up to 60 characters)…"))
                    .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark).opacity(0.8))
            )
            .onChange(of: noteDraft) { _, raw in
                let truncated = BroadcastsInnerCodec.truncateStatusNoteDraft(raw)
                if truncated != raw { noteDraft = truncated }
            }
            .font(.system(size: 18, design: .serif))
            .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
            .tint(accent)

            HStack {
                Text("\(count) / \(BroadcastsPolicy.maxStatusNoteGraphemes)")
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(PostcardStationeryPalette.secondaryInk(isDark: isDark))
                Spacer()
                Button {
                    let cleanNote = BroadcastsInnerCodec.truncateStatusNote(noteDraft)
                    onPublishStatusNote(cleanNote, selectedEmoji)
                    noteDraft = ""
                } label: {
                    Text(String(localized: "Share 24h Note"))
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .foregroundStyle(isDark ? Color(red: 0.16, green: 0.12, blue: 0.13) : Color.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .frame(minWidth: 44, minHeight: 44)
                        .background(
                            isValid ? accent : accent.opacity(0.36),
                            in: RoundedRectangle(cornerRadius: PostcardGeometry.cardCornerRadiusPt, style: .continuous)
                        )
                }
                .disabled(!isValid)
                .buttonStyle(VipiPressStyle())
            }
        }
    }

    private var voiceComposerBody: some View {
        let isDark = colorScheme == .dark
        let accent = PostcardStationeryPalette.terracotta(isDark: isDark)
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
                    .foregroundStyle(
                        isRecording ? accent : PostcardStationeryPalette.secondaryInk(isDark: isDark)
                    )
            }

            if let voiceError, !voiceError.isEmpty {
                Text(voiceError)
                    .font(.caption)
                    .foregroundStyle(accent)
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
                    .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(minWidth: 44, minHeight: 44)
                    .overlay(
                        RoundedRectangle(cornerRadius: PostcardGeometry.cardCornerRadiusPt, style: .continuous)
                            .strokeBorder(PostcardStationeryPalette.borderRule(isDark: isDark), lineWidth: 0.9)
                    )
                }

                Spacer()

                Button {
                    publishCapturedVoicePostcard()
                } label: {
                    Text(String(localized: "Share Voice Postcard"))
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .foregroundStyle(isDark ? Color(red: 0.16, green: 0.12, blue: 0.13) : Color.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .frame(minWidth: 44, minHeight: 44)
                        .background(
                            ready ? accent : accent.opacity(0.36),
                            in: RoundedRectangle(cornerRadius: PostcardGeometry.cardCornerRadiusPt, style: .continuous)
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
