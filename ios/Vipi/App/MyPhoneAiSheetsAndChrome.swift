import SwiftUI
import VipiCore

/// Circular character portrait for `"My Phone"` rendering the bespoke iOS `snow_leopard`
/// companion via `MirrorAvatarCanvas` (matching friend avatars in the inbox and Horizon header).
struct MyPhoneAiAvatar: View {
    var size: CGFloat = 46
    var surface: MirrorRenderSurface = .chatList
    var activeClips: [MirrorActiveClipInstance] = MirrorVectorGraphics.defaultIdleClips

    var body: some View {
        MirrorAvatarCanvas(
            identity: MyPhoneAiPlatformCharacter.ios.toMirrorIdentityDescriptor(),
            surface: surface,
            activeClips: activeClips,
            monogramText: "MP"
        )
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .accessibilityHidden(true)
    }
}

/// Natural inbox row for the local on-device `"My Phone"` chat contact.
struct MyPhoneAiInboxRow: View {
    let store: MyPhoneAiStore
    let onOpen: () -> Void
    @Environment(\.dynamicTypeSize) private var textSize

    private var previewText: String {
        if let latest = store.latestMessage {
            if !latest.text.isEmpty { return latest.text }
            if let attachment = latest.attachment { return attachment.kind.previewLabel }
        }
        return store.availability.inboxSubtitle
    }

    var body: some View {
        Button(action: onOpen) {
            HStack(spacing: 14) {
                MyPhoneAiAvatar(size: 46, surface: .chatList)
                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(MyPhoneAiPromptPolicy.defaultDisplayName)
                            .font(.body.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                            .layoutPriority(1)
                        Spacer(minLength: 0)
                        if !textSize.isAccessibilitySize, let latest = store.latestMessage {
                            MyPhoneTimestamp(milliseconds: latest.timestampMs).fixedSize()
                        }
                    }
                    if textSize.isAccessibilitySize, let latest = store.latestMessage {
                        MyPhoneTimestamp(milliseconds: latest.timestampMs)
                    }
                    Text(previewText)
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(textSize.isAccessibilitySize ? 3 : 2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("inbox-my-phone-row")
        .accessibilityHint("Opens your private on-device chat.")
    }
}

private struct MyPhoneTimestamp: View {
    let milliseconds: Int64
    private var date: Date { Date(timeIntervalSince1970: Double(milliseconds) / 1_000) }
    private var dateText: String {
        if Calendar.current.isDateInToday(date) {
            return date.formatted(date: .omitted, time: .shortened)
        }
        return date.formatted(.dateTime.month(.abbreviated).day())
    }
    var body: some View {
        Text(dateText).font(.caption).foregroundStyle(VipiDesign.secondary).lineLimit(1)
    }
}

/// Trailing Horizon control cluster for `"My Phone"` (language badge, immersion toggle, menu).
struct MyPhoneAiHorizonTrailingControls: View {
    let effectiveTarget: String
    let immersionActive: Bool
    let localMode: ImmersionMode
    let canClear: Bool
    let onOpenLanguage: () -> Void
    let onToggleImmersion: () -> Void
    let onRequestClear: () -> Void

    var body: some View {
        Button(action: onOpenLanguage) {
            Text(effectiveTarget.prefix(2).uppercased())
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(VipiDesign.ink)
                .frame(width: 28, height: 32)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Practice language")
        .accessibilityIdentifier("my-phone-language-button")

        Button(action: onToggleImmersion) {
            Image(
                systemName: (immersionActive && localMode == .fullMessages)
                    ? "water.waves" : "circle.dotted"
            )
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(VipiDesign.ink)
            .frame(width: 28, height: 32)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(
            (immersionActive && localMode == .fullMessages) ? "Full messages" : "New words"
        )
        .accessibilityIdentifier("my-phone-immersion-mode")

        Menu {
            Button(action: onOpenLanguage) {
                Label("Language & immersion", systemImage: "globe")
            }
            Button(role: .destructive, action: onRequestClear) {
                Label("Clear chat", systemImage: "trash")
            }
            .disabled(!canClear)
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(VipiDesign.ink)
                .frame(width: 28, height: 32)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("More options")
        .accessibilityIdentifier("my-phone-more-button")
    }
}

/// Centered empty-state card matching `VipiEmptyTimelineCard`, anchored by the iOS `snow_leopard` companion.
struct MyPhoneAiEmptyState: View {
    var body: some View {
        VStack(spacing: 12) {
            MyPhoneAiAvatar(size: 64, surface: .horizon)
            Text("Chat privately on this phone")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
            Text("Messages stay right here and never leave your device.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            Text("Tap a message to hear it · Hold to reveal · Double-tap script · Pinch for grammar")
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(24)
        .frame(maxWidth: 340)
        .background(VipiDesign.canvas.opacity(0.92), in: RoundedRectangle(cornerRadius: 20))
        .overlay(
            RoundedRectangle(cornerRadius: 20)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("my-phone-empty-state")
    }
}

/// Compact pill banner surfaced below the Horizon when the local model needs setup.
struct MyPhoneAiAvailabilityBanner: View {
    let availability: MyPhoneAiAvailability
    let onCheckAgain: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Text(availability.setupMessage)
                .font(.footnote)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            if availability == .modelNotReady {
                Button("Check again", action: onCheckAgain)
                    .font(.footnote.weight(.semibold))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("my-phone-availability-banner")
    }
}

/// Compact pill banner surfacing non-fatal local inference notices below the Horizon.
struct MyPhoneAiStatusNoticeBanner: View {
    let notice: String
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Text(notice)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button("Dismiss", action: onDismiss)
                .font(.footnote.weight(.semibold))
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("my-phone-status-banner")
    }
}

/// Voice-download helper sheet shared by `"My Phone"` tap-to-hear speech playback.
struct MyPhoneAiVoiceHelpSheet: View {
    let speech: SpeechPlayback
    let targetLanguage: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Listen in your practice language").font(.title2).fontWeight(.semibold)
                    Text(
                        speech.error
                            ?? "Prepare the voice for the language you’re learning to listen offline."
                    )
                    Button("Retry voices") {
                        speech.retryVoices(
                            source: targetLanguage,
                            target: targetLanguage,
                            warmups: [targetLanguage: VipiLanguage.named(targetLanguage).localName]
                        )
                    }
                    .buttonStyle(.borderedProminent)
                    .foregroundStyle(VipiDesign.onHighlight)
                    .disabled(speech.state == .preparing)
                    if speech.state == .preparing { ProgressView("Preparing voices") }
                }
                .padding(24)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(VipiDesign.canvas)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Immersion mode and practice-language picker sheet for `"My Phone"`.
struct MyPhoneAiLanguageSheet: View {
    let knownLanguage: String
    let defaultTargetLanguage: String
    let overrideLanguage: String?
    @Binding var immersionEnabled: Bool
    @Binding var mode: ImmersionMode
    let onSelectOverride: (String?) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Immersion") {
                    Toggle("Immersion mode", isOn: $immersionEnabled)
                    if immersionEnabled {
                        Picker("Style", selection: $mode) {
                            Text("New words").tag(ImmersionMode.incremental)
                            Text("Full messages").tag(ImmersionMode.fullMessages)
                        }
                        .pickerStyle(.segmented)
                    }
                }
                Section("Practice language") {
                    Button {
                        onSelectOverride(nil)
                    } label: {
                        HStack {
                            Text("App default (\(VipiLanguage.named(defaultTargetLanguage).localizedName))")
                                .foregroundStyle(VipiDesign.ink)
                            Spacer()
                            if overrideLanguage == nil {
                                Image(systemName: "checkmark").foregroundStyle(VipiDesign.highlight)
                            }
                        }
                    }
                    ForEach(VipiLanguage.initial.filter { $0.id != knownLanguage }) { language in
                        Button {
                            onSelectOverride(language.id)
                        } label: {
                            HStack {
                                Text("\(language.localizedName) · \(language.localName)")
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer()
                                if overrideLanguage == language.id {
                                    Image(systemName: "checkmark").foregroundStyle(VipiDesign.highlight)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("My Phone language")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
