import AVFoundation
import SwiftUI
import VipiCore

/// Shared trailing-action + text-lens + inline-voice dock used identically by BOTH
/// 1:1 (`FriendConversationView`) and Group (`GroupConversationView`) conversations.
struct VipiConversationComposerDock<LeadingAttachments: View, TrailingAction: View>: View {
    let voiceActive: Bool
    let voice: InlineVoiceComposer
    @Binding var text: String
    let placeholder: String
    @Binding var focus: Bool
    let maximumBytes: Int
    let onRejected: () -> Void
    let controller: LiveComposerLensController
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let speechScopeID: String
    let enabled: Bool
    var onStartVoiceTeleprompter: (() -> Void)? = nil
    let accessibilityIdentifier: String
    var minimumHeight: CGFloat? = nil
    var cornerRadius: CGFloat? = nil
    @ViewBuilder var leadingAttachments: () -> LeadingAttachments
    @ViewBuilder var trailingAction: () -> TrailingAction

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(spacing: 8) {
            if voiceActive,
                let teleprompter = controller.pinnedTeleprompter,
                !teleprompter.isReverseMeaningCheck,
                LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                    lensVisible: true,
                    holdingVoiceCapture: voiceActive,
                    direction: .forwardToTarget
                )
            {
                VoiceTeleprompterBanner(
                    snapshot: teleprompter,
                    onDismiss: { controller.dismissVoiceTeleprompter() }
                )
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
            HStack(alignment: .bottom, spacing: 6) {
                if voiceActive {
                    InlineVoiceStatus(voice: voice)
                        .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.96)))
                } else {
                    leadingAttachments()
                    LiveComposerLensInput(
                        text: $text,
                        placeholder: placeholder,
                        focus: $focus,
                        maximumBytes: maximumBytes,
                        rejected: onRejected,
                        controller: controller,
                        immersion: immersion,
                        speech: speech,
                        speechScopeID: speechScopeID,
                        enabled: enabled,
                        onStartVoiceTeleprompter: onStartVoiceTeleprompter,
                        accessibilityIdentifier: accessibilityIdentifier,
                        minimumHeight: minimumHeight ?? 44,
                        cornerRadius: cornerRadius ?? 22
                    )
                }
                trailingAction()
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: voiceActive)
        .padding(.horizontal, 14)
        .padding(.bottom, 10)
    }
}

/// Shared centered lock-shield empty state card used by BOTH 1:1 and Group conversations.
struct VipiEmptyTimelineCard: View {
    let title: LocalizedStringKey
    let subtitle: LocalizedStringKey

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "lock.shield").font(.title2)
                .accessibilityLabel("End-to-end encrypted")
            Text(title).font(.headline)
            Text(subtitle)
                .font(.subheadline).multilineTextAlignment(.center)
            Text(
                "Tap a message to hear it · Hold to reveal · Double-tap script · Swipe to reply · Hold top corner to react"
            )
            .font(.caption).multilineTextAlignment(.center)
        }
        .foregroundStyle(VipiDesign.secondary)
        .padding(24)
        .background(VipiDesign.canvas, in: RoundedRectangle(cornerRadius: 20))
    }
}

/// Shared byte-limit warning row for composer drafts.
struct VipiComposerLengthNotice: View {
    let rejectedDraftEdit: Bool
    let messageTooLong: Bool

    var body: some View {
        if rejectedDraftEdit || messageTooLong {
            Text(
                LocalizedStringKey(
                    rejectedDraftEdit
                        ? "That text is too long. Your previous draft is still here."
                        : "This message is too long. Send a shorter message.")
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.destructiveText)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 14)
            .accessibilityIdentifier("message-length-notice")
        }
    }
}

/// Shared inline voice recording hands-free prompt and notice rows.
struct VipiVoiceComposerHints: View {
    let voice: InlineVoiceComposer
    let cameraNotice: (message: String, showSettings: Bool)?
    let onStartHandsFree: () -> Void

    private var recordingHint: some View {
        Group {
            Text("Hold to record. Release to send.").font(.footnote).foregroundStyle(VipiDesign.secondary)
            Button("Record hands-free", action: onStartHandsFree)
                .font(.footnote.weight(.semibold))
                .frame(minHeight: 44)
                .accessibilityIdentifier("voice-hands-free")
        }
    }

    var body: some View {
        Group {
            if voice.showHandsFree {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) { recordingHint }
                    VStack(alignment: .leading, spacing: 2) { recordingHint }
                }
                .padding(.horizontal, 14)
            }
            if let notice = voice.notice {
                HStack {
                    Text(notice)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if voice.denied {
                        Link("Open Settings", destination: URL(string: UIApplication.openSettingsURLString)!)
                    }
                }
                .padding(.horizontal, 14)
            }
            if let cameraNotice {
                HStack {
                    Text(cameraNotice.message)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if cameraNotice.showSettings {
                        Link("Open Settings", destination: URL(string: UIApplication.openSettingsURLString)!)
                            .font(.footnote.weight(.semibold))
                    }
                }
                .padding(.horizontal, 14)
                .accessibilityIdentifier("camera-permission-notice")
            }
        }
    }
}
