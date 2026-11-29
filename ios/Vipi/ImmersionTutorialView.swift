import SwiftUI

/// The in-app guide uses the same offline example as the first-run tour.
struct ImmersionTutorialView: View {
    @Environment(AppState.self) private var state
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var mode: ImmersionMode = .incremental

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Text("Immersion").font(.largeTitle.bold())
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityIdentifier("tutorial-title")
                ImmersionModeChoices(mode: mode) { mode = $0 }
                Text(mode == .incremental ? "One new word at a time" : "The whole message")
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                BundledImmersionPreview(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage), mode: mode
                )
                .id(mode)
                .accessibilityIdentifier("tutorial-message")
                if dynamicTypeSize.isAccessibilitySize { finish }
            }
            .padding(26)
            .frame(maxWidth: 560)
            .frame(maxWidth: .infinity)
        }
        .background(VipiDesign.canvas)
        .safeAreaInset(edge: .bottom) {
            if !dynamicTypeSize.isAccessibilitySize {
                finish.padding(26).background(VipiDesign.canvas)
            }
        }
        .navigationBarTitleDisplayMode(.inline)
    }

    private var finish: some View {
        PrimaryButton(title: "Done") { dismiss() }.accessibilityIdentifier("tutorial-continue")
    }
}
