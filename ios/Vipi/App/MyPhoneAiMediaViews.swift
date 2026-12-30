import AVFoundation
import CryptoKit
import Observation
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import VipiCore

/// Wires Vipi's real existing offline CoreML object engine and Apple Speech transcriber into
/// `DefaultMyPhoneAiMediaAnalyzer` from the `App` layer (preserving `MeBot` DAG isolation).
enum MyPhoneAiAppAnalyzerFactory {
    static func make() -> DefaultMyPhoneAiMediaAnalyzer {
        let visionStore = PhotoVisionStore.shared
        let coreMLEngine = CoreMLPhotoVisionEngine(store: visionStore)
        let transcriber = AppleOfflineVoiceTranscriber(allowAuthorizationPrompt: true)
        return DefaultMyPhoneAiMediaAnalyzer(
            objectTagsExtractor: { image in
                guard visionStore.isCoreMLPackInstalled(),
                    let packs = visionStore.loadBundledWordPacks(),
                    let tags = try? coreMLEngine.detectAndTagObjects(in: image, packs: packs)
                else {
                    return []
                }
                return tags.prefix(6).map(\.label)
            },
            speechTranscriber: { url, durationMs, preferredLanguages in
                for raw in preferredLanguages {
                    let code = VoiceTranscriptCatalog.canonicalBaseCode(raw)
                    guard !code.isEmpty else { continue }
                    let cap = await transcriber.capability(for: code)
                    guard case .availableOffline(_, let localeID, _) = cap else { continue }
                    if let metadata = try? await transcriber.transcribeResolved(
                        audioURL: url,
                        languageCode: code,
                        localeIdentifier: localeID,
                        audioDurationMs: durationMs
                    ) {
                        return metadata.fullText
                    }
                }
                return nil
            },
            allowSpeechAuthorizationPrompt: true
        )
    }
}

/// Constructs validated synthetic `AttachmentManifest` metadata so `"My Phone"` directly reuses
/// Vipi's real `InlineVoiceNote`, `InlineVideoCirclePlayer`, and `InlineRegularVideoPlayer`.
enum MyPhoneAiManifestFactory {
    private static let placeholderSHA256 = String(repeating: "0", count: 64)
    private static let placeholderKey = Data(repeating: 0, count: 32)

    static func stableUUID(for id: String) -> UUID {
        if let parsed = UUID(uuidString: id) { return parsed }
        let digest = Array(SHA256.hash(data: Data(id.utf8)))
        return UUID(
            uuid: (
                digest[0], digest[1], digest[2], digest[3],
                digest[4], digest[5], digest[6], digest[7],
                digest[8], digest[9], digest[10], digest[11],
                digest[12], digest[13], digest[14], digest[15]
            )
        )
    }

    static func make(for attachment: MyPhoneAiAttachment, messageID: String) -> AttachmentManifest {
        let blobUUID = stableUUID(for: "\(messageID):\(attachment.relativePath)").uuidString.lowercased()
        let kind: AttachmentKind = attachment.kind == .voiceNote ? .voice : .video
        let filename: String
        switch attachment.kind {
        case .videoCircle:
            filename = "video-circle.mp4"
        case .photo, .voiceNote, .video:
            filename = attachment.relativePath
        }
        let part = MediaPart(
            blobID: blobUUID,
            role: "original",
            plaintextBytes: 1,
            ciphertextBytes: 29,
            ciphertextSHA256: placeholderSHA256
        )
        let millis = attachment.durationMs.map { Int(min(max(0, $0), Int64(Int.max))) }
        let preview = attachment.kind == .voiceNote ? attachment.extractedContext : nil
        return AttachmentManifest(
            version: 1,
            id: "myphone-\(messageID)",
            kind: kind,
            key: placeholderKey,
            original: part,
            thumbnail: nil,
            filename: filename,
            contentType: attachment.mimeType,
            width: nil,
            height: nil,
            durationMillis: millis,
            transcript_preview: preview,
            transcript_lang: nil
        )
    }
}

/// Transferable video wrapper copying picked `PhotosPicker` movies into a `0o600` temp file.
struct MyPhoneAiPickedVideo: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in
            SentTransferredFile(movie.url)
        } importing: { received in
            let ext = received.file.pathExtension.lowercased() == "mov" ? "mov" : "mp4"
            let dest = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-myphone-pick-\(UUID().uuidString.lowercased()).\(ext)")
            try? FileManager.default.removeItem(at: dest)
            try FileManager.default.copyItem(at: received.file, to: dest)
            try? FileManager.default.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                ofItemAtPath: dest.path
            )
            return Self(url: dest)
        }
    }
}

/// Local voice recorder controller reusing Vipi's real `VoiceMessageRecorder` (M4A/AAC).
@MainActor
@Observable
final class MyPhoneAiLocalVoiceController {
    let recorder = VoiceMessageRecorder()
    private(set) var active = false
    private(set) var starting = false
    private(set) var notice: String?

    var isRecording: Bool { recorder.phase == .recording }
    var elapsedSeconds: Double { recorder.currentTime }

    func start() async {
        guard !active, !starting else { return }
        starting = true
        notice = nil
        await recorder.begin()
        starting = false
        switch recorder.phase {
        case .recording:
            active = true
            VipiHaptics.voiceRecordStart()
        case .permissionReady:
            notice = String(localized: "Microphone ready. Tap again to record.")
        case .denied:
            notice = String(localized: "Allow microphone access in Settings to record a voice note.")
        case .failed:
            notice = String(localized: "Couldn't start recording on this phone.")
        case .idle, .asking, .review:
            break
        }
    }

    func finishAndSend(
        to store: MyPhoneAiStore,
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool
    ) async {
        guard active || recorder.phase == .recording || recorder.phase == .review else { return }
        let capturedSeconds = recorder.currentTime
        if recorder.phase == .recording {
            recorder.stop()
            for _ in 0..<15 where recorder.phase == .recording {
                try? await Task.sleep(for: .milliseconds(50))
            }
        }
        guard let media = recorder.take() else {
            let failedNotice = recorder.phase == .failed ? String(localized: "Recording was too short.") : nil
            cancel()
            notice = failedNotice
            return
        }
        active = false
        notice = nil
        let durationMs = Int64((max(capturedSeconds, recorder.seconds) * 1_000.0).rounded())
        let accepted = store.sendVoiceNoteMessage(
            audioURL: media.url,
            durationMs: durationMs > 0 ? durationMs : nil,
            knownLanguage: knownLanguage,
            defaultTargetLanguage: defaultTargetLanguage,
            immersionEnabled: immersionEnabled,
            deleteSourceOnFinish: true
        )
        if accepted {
            VipiHaptics.selectionChanged()
        } else {
            try? FileManager.default.removeItem(at: media.url)
        }
    }

    func cancel() {
        recorder.cancel()
        active = false
        starting = false
        notice = nil
    }

    func clearNotice() {
        notice = nil
    }
}

/// Leading composer menu providing `PhotosPicker`, camera capture, and instant video circle.
struct MyPhoneAiComposerAttachMenu: View {
    let enabled: Bool
    let onPickLibrary: () -> Void
    let onOpenCamera: () -> Void
    let onRecordVideoCircle: () -> Void

    var body: some View {
        Menu {
            Button("Choose photo or video", systemImage: "photo.on.rectangle", action: onPickLibrary)
                .accessibilityIdentifier("my-phone-attach-library")
            Button("Camera", systemImage: "camera", action: onOpenCamera)
                .accessibilityIdentifier("my-phone-attach-camera")
            Button("Video circle", systemImage: "circle.circle", action: onRecordVideoCircle)
                .accessibilityIdentifier("my-phone-attach-video-circle")
        } label: {
            Image(systemName: "camera")
                .font(.title2)
                .foregroundStyle(enabled ? VipiDesign.ink : VipiDesign.secondary.opacity(0.45))
                .frame(width: 44, height: 44)
        }
        .disabled(!enabled)
        .accessibilityLabel("Attach photo, video, or video circle")
        .accessibilityIdentifier("my-phone-attach-button")
    }
}

/// Live inline voice recording bar matching friend-chat composer styling.
struct MyPhoneAiVoiceStatusBar: View {
    let voice: MyPhoneAiLocalVoiceController
    let onCancel: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Button(role: .destructive, action: onCancel) {
                Image(systemName: "trash")
                    .font(.body.weight(.medium))
                    .foregroundStyle(VipiDesign.destructiveText)
                    .frame(width: 40, height: 40)
            }
            .accessibilityLabel("Cancel recording")
            .accessibilityIdentifier("my-phone-voice-cancel")
            VoiceLevelVisualizer(isRecording: voice.isRecording) {
                voice.recorder.level
            }
            TimelineView(.animation(minimumInterval: 0.25, paused: !voice.isRecording)) { _ in
                Text(Duration.seconds(voice.elapsedSeconds).formatted(.time(pattern: .minuteSecond)))
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(VipiDesign.ink)
            }
        }
        .padding(.horizontal, 10)
        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }
}

/// Trailing composer action cycling cleanly across Stop, Send, and Mic (with video circle shortcut).
struct MyPhoneAiComposerTrailingButton: View {
    let isGenerating: Bool
    let isRecordingVoice: Bool
    let showsSend: Bool
    let canSend: Bool
    let enabled: Bool
    let onStop: () -> Void
    let onSend: () -> Void
    let onStartVoice: () -> Void
    let onStopAndSendVoice: () -> Void
    let onRecordVideoCircle: () -> Void

    var body: some View {
        if isGenerating {
            Button(action: onStop) {
                circleLabel(systemName: "stop.fill", active: true)
            }
            .accessibilityLabel("Stop reply")
            .accessibilityIdentifier("my-phone-stop-button")
        } else if isRecordingVoice {
            Button(action: onStopAndSendVoice) {
                circleLabel(systemName: "arrow.up", active: true)
            }
            .accessibilityLabel("Send voice note")
            .accessibilityIdentifier("my-phone-voice-send")
        } else if showsSend {
            Button(action: onSend) {
                circleLabel(systemName: "arrow.up", active: canSend)
            }
            .disabled(!canSend)
            .accessibilityLabel("Send")
            .accessibilityIdentifier("my-phone-send-button")
        } else {
            Button(action: onStartVoice) {
                circleLabel(systemName: "mic.fill", active: enabled)
            }
            .disabled(!enabled)
            .contextMenu {
                Button("Record video circle", systemImage: "video.circle", action: onRecordVideoCircle)
            }
            .accessibilityLabel("Record voice note")
            .accessibilityHint("Tap to record a voice note. Open menu for a video circle.")
            .accessibilityIdentifier("my-phone-mic-button")
        }
    }

    private func circleLabel(systemName: String, active: Bool) -> some View {
        Image(systemName: systemName)
            .font(.body.weight(.semibold))
            .foregroundStyle(VipiDesign.onHighlight)
            .frame(width: 46, height: 46)
            .background(active ? VipiDesign.highlight : VipiDesign.secondary.opacity(0.32), in: Circle())
    }
}

/// Renders Photo, Voice Note (waveform + unified transcript), Video Circle (`212pt` circular inline),
/// and standard Video (`16:9` inline) inside `"My Phone"` using Vipi's real friend-chat media views.
struct MyPhoneAiMediaBubbleContent: View {
    let message: MyPhoneAiMessage
    let attachment: MyPhoneAiAttachment
    let store: MyPhoneAiStore
    let immersion: ConversationImmersion?
    let immersionActive: Bool
    let speech: SpeechPlayback
    let paused: Bool
    let onVoiceHelp: () -> Void
    let onTranslationSetup: (TranslationPair) -> Void

    private var manifest: AttachmentManifest {
        MyPhoneAiManifestFactory.make(for: attachment, messageID: message.id)
    }

    private var messageDate: Date {
        Date(timeIntervalSince1970: Double(message.timestampMs) / 1_000)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            switch attachment.kind {
            case .photo:
                ConversationPhotoButton(
                    available: true,
                    senderName: message.role == .user
                        ? String(localized: "You")
                        : MyPhoneAiPromptPolicy.defaultDisplayName,
                    timestamp: messageDate,
                    caption: message.text.isEmpty ? nil : message.text,
                    loadThumbnail: { try? await store.loadDecryptedPhoto(attachment: attachment, maxPixelSize: 640) },
                    load: { try await store.loadDecryptedPhoto(attachment: attachment, maxPixelSize: 1_920) }
                )
                .padding(.horizontal, 6)
                .padding(.top, 6)
                .accessibilityIdentifier("my-phone-photo-bubble-\(message.id)")
            case .voiceNote:
                InlineVoiceNote(manifest: manifest, available: true) {
                    speech.stop()
                    return try await store.writeDecryptedMediaToTempFile(attachment: attachment)
                }
                .accessibilityIdentifier("my-phone-voice-bubble-\(message.id)")
                if let transcript = attachment.extractedContext,
                    !transcript.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                {
                    bubbleText(transcript, idSuffix: "transcript")
                }
            case .videoCircle:
                InlineVideoCirclePlayer(
                    manifest: manifest,
                    available: true,
                    loadThumbnail: { await store.loadDecryptedVideoThumbnail(attachment: attachment) },
                    loadMedia: {
                        speech.stop()
                        return try await store.writeDecryptedMediaToTempFile(attachment: attachment)
                    }
                )
                .padding(8)
                .accessibilityIdentifier("my-phone-video-circle-bubble-\(message.id)")
            case .video:
                InlineRegularVideoPlayer(
                    manifest: manifest,
                    available: true,
                    loadThumbnail: { await store.loadDecryptedVideoThumbnail(attachment: attachment) },
                    loadMedia: {
                        speech.stop()
                        return try await store.writeDecryptedMediaToTempFile(attachment: attachment)
                    }
                )
                .padding(.horizontal, 8)
                .padding(.top, 8)
                .accessibilityIdentifier("my-phone-video-bubble-\(message.id)")
            }
            if !message.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                bubbleText(message.text, idSuffix: "caption")
            }
        }
    }

    @ViewBuilder
    private func bubbleText(_ content: String, idSuffix: String) -> some View {
        if immersionActive, let owner = immersion {
            ConversationImmersionText(
                text: content,
                id: "\(message.id)-\(idSuffix)",
                immersion: owner,
                speech: speech,
                paused: paused,
                metadata: nil,
                onVoiceHelp: onVoiceHelp,
                onTranslationSetup: onTranslationSetup,
                onReport: nil,
                playback: nil,
                accessibilityMessageContext: messageDate.formatted(date: .abbreviated, time: .shortened)
            )
        } else {
            Text(content)
                .font(.body)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.top, 4)
                .padding(.bottom, 2)
                .textSelection(.enabled)
        }
    }
}
