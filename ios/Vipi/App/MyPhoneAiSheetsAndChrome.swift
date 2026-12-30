import SwiftUI
import VipiCore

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
