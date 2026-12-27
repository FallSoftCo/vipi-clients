import SwiftUI
@preconcurrency import Translation

struct LanguageDownloadView: View {
    var requestedPair: TranslationPair? = nil
    @Environment(AppState.self) private var state
    @Environment(\.scenePhase) private var scenePhase
    @State private var preparation = LanguagePreparation()
    @State private var availableVoices: Set<String>?
    @State private var confirmRemoval = false
    @State private var selectedDownloadTarget: String?
    private var activeDownloadTarget: String {
        let candidate = selectedDownloadTarget ?? state.targetLanguage
        if candidate == state.knownLanguage {
            return state.knownLanguage == "es" ? "en" : "es"
        }
        return candidate
    }
    private var pair: TranslationPair {
        requestedPair ?? .init(source: state.knownLanguage, target: activeDownloadTarget)
    }
    private var downloadTargetBinding: Binding<String> {
        Binding(
            get: { activeDownloadTarget },
            set: { selectedDownloadTarget = $0 }
        )
    }

    var body: some View {
        Form {
            Section {
                if let requestedPair {
                    LabeledContent("Message language", value: VipiLanguage.named(requestedPair.source).localizedName)
                    LabeledContent(
                        "Conversation language",
                        value: VipiLanguage.named(requestedPair.target).localizedName
                    )
                } else {
                    languagePicker("I already speak", language: state.knownLanguage) {
                        LanguageSelectionView(
                            title: "I already speak",
                            selection: Binding(get: { state.knownLanguage }, set: { state.selectKnownLanguage($0) }),
                            choices: VipiLanguage.initial, localName: false)
                    }.accessibilityIdentifier("language-source-picker")
                    languagePicker("Offline pack language", language: activeDownloadTarget) {
                        LanguageSelectionView(
                            title: "Offline pack language",
                            selection: downloadTargetBinding,
                            choices: VipiLanguage.initial.filter { $0.id != state.knownLanguage },
                            localName: true, practiceSource: state.knownLanguage)
                    }.accessibilityIdentifier("language-download-target-picker")
                }
            }
            Section {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: preparation.availability == .installed ? "checkmark.circle" : "arrow.down.circle")
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    Text(preparation.statusText)
                        .font(.body).fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("language-download-status")
                    if preparation.busy || preparation.availability == .checking {
                        Spacer()
                        ProgressView().accessibilityLabel(preparation.statusText)
                    }
                }.padding(.vertical, 3)
                PracticeLanguageNotice(target: pair.target, availableVoices: availableVoices)
                if preparation.availability == .downloadable && !preparation.busy {
                    Button {
                        preparation.prepare()
                        _ = NativePronunciationStore.shared.startCorePackDownload(
                            for: pair.target, allowCellular: state.allowCellularDownloads)
                        if NeuralVoiceCatalog.forLanguage(pair.target) != nil {
                            _ = NeuralVoiceStore.shared.startDownload(
                                language: pair.target, allowCellular: state.allowCellularDownloads)
                        }
                    } label: {
                        Text("Download languages").foregroundStyle(VipiDesign.highlight)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }.accessibilityIdentifier("language-download-start")
                }
                if let message = preparation.message {
                    Text(message).font(.body).foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("language-download-message")
                }
                if !preparation.busy && preparation.availability != .checking {
                    Button {
                        Task { await preparation.refresh(pair) }
                    } label: {
                        Text(
                            LocalizedStringKey(
                                preparation.availability == .unsupported ? "Check again" : "Check downloads")
                        )
                        .foregroundStyle(VipiDesign.highlight)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .accessibilityIdentifier("language-download-check")
                }
            } header: {
                Text("On-device translation")
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Section {
                Toggle(
                    isOn: Binding(
                        get: { state.allowCellularDownloads },
                        set: { state.allowCellularDownloads = $0 })
                ) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Download over cellular data")
                            .foregroundStyle(VipiDesign.ink)
                        Text(
                            state.allowCellularDownloads
                                ? String(localized: "Language packs can also download over mobile data.")
                                : String(localized: "Uses Wi-Fi only so language packs don’t use mobile data.")
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .tint(VipiDesign.highlight)
                .accessibilityIdentifier("language-allow-cellular")
            }
            HumanPronunciationSettingsSection(target: pair.target)
            NeuralVoiceSettingsSection(target: pair.target)
            Section {
                if preparation.provider == .bergamot {
                    if preparation.availability == .installed {
                        Button(role: .destructive) {
                            confirmRemoval = true
                        } label: {
                            HStack(alignment: .firstTextBaseline, spacing: 12) {
                                Image(systemName: "trash").accessibilityHidden(true)
                                Text("Remove these translation downloads")
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .foregroundStyle(VipiDesign.destructiveText)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }.disabled(preparation.busy).accessibilityIdentifier("language-download-remove")
                    }
                    Text("Removing a language frees storage. You can download it again.")
                        .font(.callout).foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("language-removal-explanation")
                } else {
                    Text(
                        "To remove translation languages, open Settings → Apps → Translate → Downloaded Languages. The Translate app needs to be installed."
                    )
                    .font(.callout).foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("language-removal-explanation")
                }
            }
        }
        .background {
            if let request = preparation.request {
                LanguagePreparationTask(request: request, preparation: preparation).id(request.id)
            }
        }
        .scrollContentBackground(.hidden)
        .background(VipiDesign.canvas)
        .frame(maxWidth: 760).frame(maxWidth: .infinity).background(VipiDesign.canvas)
        .navigationTitle("Your languages").navigationBarTitleDisplayMode(.inline)
        .task(id: pair) { await preparation.refresh(pair) }
        .task(id: scenePhase) {
            guard scenePhase == .active else { return }
            let voices = await LocalVoice.availableLanguageCodes()
            guard !Task.isCancelled else { return }
            availableVoices = voices
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active && !preparation.busy { Task { await preparation.refresh(pair) } }
        }
        .onDisappear { preparation.invalidate() }
        .alert("Remove downloads?", isPresented: $confirmRemoval) {
            Button("Remove", role: .destructive) { Task { await preparation.removeDownloads() } }
            Button("Keep downloads", role: .cancel) {}
        } message: {
            Text(
                "You’ll need to download these languages again before translating offline. Your conversations stay on this device."
            )
        }
    }
    private func languagePicker(
        _ title: LocalizedStringKey, language: String,
        @ViewBuilder destination: () -> some View
    ) -> some View {
        NavigationLink(destination: destination) {
            VStack(alignment: .leading, spacing: 6) {
                Text(title).font(.callout).foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                Text(VipiLanguage.named(language).localizedName).font(.body).foregroundStyle(VipiDesign.highlight)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
        }.disabled(preparation.busy)
    }

}

/// Device inventory is read without loading a synthesizer, downloading a model,
/// or changing the person's selection. The tutorial exercises real synthesis.
struct PracticeLanguageNotice: View {
    let target: String
    let availableVoices: Set<String>?
    var pronunciationStore: NativePronunciationStore = .shared
    var body: some View {
        let _ = pronunciationStore.revision
        let hasHumanPack = pronunciationStore.isCorePackInstalled(for: target)
        Group {
            if let availableVoices, !availableVoices.contains(target), !hasHumanPack {
                if target == "sw" {
                    Text("The built-in voice is unavailable. You can keep reading or choose another practice language.")
                } else {
                    Text(
                        "Add the \(VipiLanguage.named(target).localizedName) voice in Settings → Accessibility → Spoken Content → Voices, then retry."
                    )
                }
            }
            if LocalLanguageCatalog.limitedReading.contains(target) {
                Text("Reading guides can vary by message.")
            }
        }
        .font(.subheadline).foregroundStyle(VipiDesign.secondary)
        .fixedSize(horizontal: false, vertical: true)
    }
}

struct PracticeLanguagePicker: View {
    @Environment(AppState.self) private var state
    var body: some View {
        @Bindable var state = state
        LanguageSelectionView(
            title: "I want to learn", selection: $state.targetLanguage,
            choices: VipiLanguage.initial.filter { $0.id != state.knownLanguage },
            localName: true, practiceSource: state.knownLanguage)
    }
}

struct LanguageSelectionView: View {
    let title: LocalizedStringKey
    @Binding var selection: String
    let choices: [VipiLanguage]
    let localName: Bool
    var practiceSource: String? = nil
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var deviceOptions: Set<String> = []
    @State private var checkedSource: String?
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    @State private var selectionTrigger = 0
    private var visibleChoices: [VipiLanguage] {
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        return choices.filter { language in
            if let practiceSource,
                !LocalLanguageCatalog.offersPractice(
                    language.id, source: practiceSource, saved: selection,
                    deviceOptions: checkedSource == practiceSource ? deviceOptions : [])
            {
                return false
            }
            return query.isEmpty
                || [language.localizedName, language.localName, language.name, language.id].contains {
                    $0.localizedStandardContains(query)
                }
        }.sorted {
            if practiceSource != nil {
                let firstCommon = LocalLanguageCatalog.commonPractice.contains($0.id)
                let secondCommon = LocalLanguageCatalog.commonPractice.contains($1.id)
                if firstCommon != secondCommon { return firstCommon }
            }
            return $0.localizedName.localizedStandardCompare($1.localizedName) == .orderedAscending
        }
    }
    private func choiceRow(_ language: VipiLanguage) -> some View {
        let isSelected = selection == language.id
        return Button {
            selection = language.id
            selectionTrigger += 1
            dismiss()
        } label: {
            HStack(spacing: 16) {
                Text(localName ? "\(language.localizedName) · \(language.localName)" : language.localizedName)
                    .font(.body).foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                if isSelected {
                    Image(systemName: "checkmark")
                        .foregroundStyle(VipiDesign.highlight)
                        .contentTransition(.symbolEffect(.replace))
                        .transition(reduceMotion ? .opacity : .scale(scale: 0.72).combined(with: .opacity))
                        .accessibilityHidden(true)
                }
            }
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: isSelected)
            .frame(minHeight: 44).padding(.horizontal, 18).padding(.vertical, 6)
            .contentShape(Rectangle()).accessibilityElement(children: .combine)
        }.buttonStyle(VipiPressStyle(scale: 0.98)).accessibilityAddTraits(isSelected ? .isSelected : [])
            .accessibilityIdentifier("language-choice-" + language.id)
    }

    private var additionalHeading: some View {
        Text("More languages on this device")
            .font(.subheadline.weight(.semibold)).foregroundStyle(VipiDesign.secondary)
            .frame(maxWidth: .infinity, alignment: .leading).padding(16)
            .accessibilityAddTraits(.isHeader)
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                let options = visibleChoices
                let firstAdditional = options.first { !LocalLanguageCatalog.commonPractice.contains($0.id) }
                ForEach(options) { language in
                    if practiceSource != nil && language.id == firstAdditional?.id {
                        additionalHeading
                    }
                    choiceRow(language)
                    if language.id != options.last?.id { Divider().padding(.leading, 18) }
                }
            }
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
            .padding(20).frame(maxWidth: 760).frame(maxWidth: .infinity)
        }
        .clipped()
        .background(VipiDesign.canvas)
        .sensoryFeedback(VipiHaptics.selection, trigger: selectionTrigger)
        .task(id: "\(practiceSource ?? ""):\(scenePhase == .active)") {
            checkedSource = nil
            guard let source = practiceSource, scenePhase == .active else { return }
            let available = await LocalLanguageCatalog.supportedPracticeTargets(source: source)
            guard !Task.isCancelled else { return }
            deviceOptions = available
            checkedSource = source
        }
        .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(VipiDesign.canvas, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always))
        .overlay { if visibleChoices.isEmpty { ContentUnavailableView.search(text: search) } }
    }
}

struct LanguagePreparationTask: View {
    let request: LanguagePreparation.Request
    let preparation: LanguagePreparation
    @State private var submitted = false
    var body: some View {
        if !preparation.usesNativePresenter {
            Color.clear.frame(height: 0).accessibilityHidden(true)
        } else if request.provider == .bergamot {
            Color.clear.frame(height: 0).accessibilityHidden(true).task {
                guard !submitted else { return }
                submitted = true
                do {
                    let translator = try SwahiliTranslation(pair: request.pair)
                    try await translator.prepare()
                    preparation.finish(request, availability: .installed, prepared: true)
                } catch {
                    let observed = await LanguagePreparation.nativeStatus(request.pair)
                    preparation.finish(
                        request, availability: observed,
                        message: String(localized: "The download isn’t ready. Check your connection, then try again."))
                }
            }
        } else if request.provider == .apple {
            Color.clear.frame(height: 0).accessibilityHidden(true)
                .translationTask(source: request.pair.appleSource, target: request.pair.appleTarget) { session in
                    guard !submitted else { return }
                    submitted = true
                    guard
                        (session.sourceLanguage?.languageCode?.identifier).map(LocalLanguageCatalog.canonicalCode)
                            == request.pair.source,
                        (session.targetLanguage?.languageCode?.identifier).map(LocalLanguageCatalog.canonicalCode)
                            == request.pair.target
                    else {
                        preparation.finish(
                            request, availability: .downloadable,
                            message: String(localized: "The language download couldn’t start. Please try again."))
                        return
                    }
                    do {
                        try await session.prepareTranslation()
                        let observed = await LanguagePreparation.nativeStatus(request.pair)
                        preparation.finish(
                            request, availability: observed,
                            message: observed == .downloadable
                                ? String(localized: "The download hasn’t finished yet. You can check again shortly.")
                                : nil, prepared: observed == .installed)
                    } catch is CancellationError {
                        preparation.finish(
                            request, availability: .downloadable,
                            message: String(
                                localized: "The download isn’t ready. Check downloads to see its current status."))
                    } catch {
                        let observed = await LanguagePreparation.nativeStatus(request.pair)
                        preparation.finish(
                            request, availability: observed,
                            message: String(
                                localized: "The download isn’t ready. Check your connection, then try again."))
                    }
                }
        } else {
            Color.clear.frame(height: 0).accessibilityHidden(true).task {
                guard !submitted else { return }
                submitted = true
                preparation.finish(request, availability: .unsupported)
            }
        }
    }
}
