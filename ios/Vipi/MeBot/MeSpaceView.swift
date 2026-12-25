import SwiftUI
import VipiCore

/// Navigation & host callbacks for Floor `-1` `"Me"`.
struct MeSpaceCallbacks: Sendable {
    var onStepLeadingMirror: @MainActor @Sendable () -> Void = {}
    var onStepTrailingAloneTime: @MainActor @Sendable () -> Void = {}
    var onOpenPeerChat: @MainActor @Sendable (String) -> Void = { _ in }
    var onSelectDirectoryDestination: @MainActor @Sendable (MeDirectoryDestination) -> Void = { _ in }
}

/// Floor `-1` `"Me"` endless-scroll personal chat, capture-first Journal & Braindump, 15-step Undo,
/// free App Themes picker synced with Horizon watercolor sky palettes, and `⋯` directory sheet.
struct MeSpaceView: View {
    let store: MeSpaceStore
    var sanctuaryActive = false
    var callbacks = MeSpaceCallbacks()

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var draftText = ""
    @FocusState private var composerFocused: Bool

    private var colors: MeThemeResolvedColors {
        store.activeTheme.resolveColors(sanctuaryDesaturated: sanctuaryActive)
    }

    var body: some View {
        VStack(spacing: 0) {
            headerSection
            if store.undoDepth > 0 {
                undoBannerSection
                    .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
            }
            timelineSection
            composerSection
        }
        .background(colors.canvas.ignoresSafeArea())
        .vipiAnimation(VipiMotion.snappy, reduced: VipiMotion.reducedFade, value: store.undoDepth)
        .sheet(
            isPresented: Binding(
                get: { store.isThemePickerOpen },
                set: { if !$0 { store.dismissThemePicker() } }
            )
        ) {
            MeSpaceThemePickerSheet(store: store, colors: colors)
                .presentationDetents([.medium, .large])
        }
        .sheet(
            isPresented: Binding(
                get: { store.isDirectoryOpen },
                set: { if !$0 { store.dismissDirectory() } }
            )
        ) {
            MeSpaceDirectorySheet(
                colors: colors,
                onSelect: { destination in
                    VipiHaptics.selectionChanged()
                    store.dismissDirectory()
                    switch destination {
                    case .appThemes:
                        store.openThemePicker()
                    case .mirror:
                        callbacks.onStepLeadingMirror()
                    case .aloneTime:
                        callbacks.onStepTrailingAloneTime()
                    default:
                        callbacks.onSelectDirectoryDestination(destination)
                    }
                }
            )
            .presentationDetents([.medium, .large])
        }
    }

    private var headerSection: some View {
        VStack(spacing: 8) {
            HStack(spacing: 10) {
                Button {
                    VipiHaptics.selectionChanged()
                    callbacks.onStepLeadingMirror()
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "arrow.backward")
                            .font(.subheadline.weight(.semibold))
                        Text("Mirror")
                            .font(.subheadline.weight(.medium))
                    }
                    .foregroundStyle(colors.ink)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(colors.surface, in: RoundedRectangle(cornerRadius: 13))
                    .overlay(
                        RoundedRectangle(cornerRadius: 13)
                            .stroke(colors.separator, lineWidth: 1)
                    )
                }
                .buttonStyle(VipiPressStyle())

                Spacer(minLength: 4)

                VStack(spacing: 2) {
                    Text("Me")
                        .font(.headline.weight(.bold))
                        .foregroundStyle(colors.ink)
                    Text(verbatim: store.activeTheme.localizedTitle)
                        .font(.caption)
                        .foregroundStyle(colors.secondaryInk)
                }

                Spacer(minLength: 4)

                HStack(spacing: 6) {
                    Button {
                        VipiHaptics.selectionChanged()
                        callbacks.onStepTrailingAloneTime()
                    } label: {
                        HStack(spacing: 5) {
                            Text("Alone Time")
                                .font(.subheadline.weight(.medium))
                            Image(systemName: "arrow.forward")
                                .font(.subheadline.weight(.semibold))
                        }
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(colors.surface, in: RoundedRectangle(cornerRadius: 13))
                        .overlay(
                            RoundedRectangle(cornerRadius: 13)
                                .stroke(colors.separator, lineWidth: 1)
                        )
                    }
                    .buttonStyle(VipiPressStyle())

                    Button {
                        VipiHaptics.selectionChanged()
                        store.openThemePicker()
                    } label: {
                        Image(systemName: "paintpalette")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(colors.accentSwatch)
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel(Text("App Themes"))

                    Button {
                        VipiHaptics.selectionChanged()
                        store.openDirectory()
                    } label: {
                        Image(systemName: "ellipsis.circle")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(colors.ink)
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityLabel(Text("More options"))
                }
            }

            HStack(spacing: 8) {
                Text("Private offline journal, rhythm & settings")
                    .font(.footnote)
                    .foregroundStyle(colors.secondaryInk)
                    .frame(maxWidth: .infinity, alignment: .leading)

                Text("Hold to reveal")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(store.isHoldingToReveal ? colors.onAction : colors.ink)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(
                        store.isHoldingToReveal ? colors.actionFill : colors.botCardFill,
                        in: RoundedRectangle(cornerRadius: 11)
                    )
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { _ in
                                if !store.isHoldingToReveal {
                                    VipiHaptics.immersionRevealHold()
                                    store.setHoldingToReveal(true)
                                }
                            }
                            .onEnded { _ in
                                store.setHoldingToReveal(false)
                            }
                    )
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(
            LinearGradient(
                colors: [
                    colors.horizonSky.skyTop.opacity(0.42),
                    colors.horizonSky.skyMid.opacity(0.22),
                    colors.canvas
                ],
                startPoint: .top,
                endPoint: .bottom
            )
        )
    }

    private var undoBannerSection: some View {
        HStack {
            Text(String(format: String(localized: "Undo (%1$lld)"), Int64(store.undoDepth)))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.ink)
            Spacer()
            Button {
                VipiHaptics.selectionChanged()
                _ = store.undoLast()
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.uturn.backward")
                    Text(String(format: String(localized: "Undo (%1$lld)"), Int64(store.undoDepth)))
                }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.accentSwatch)
                .frame(minHeight: 44)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 4)
        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(colors.separator, lineWidth: 1)
        )
        .padding(.horizontal, 14)
        .padding(.vertical, 4)
    }

    private var timelineSection: some View {
        ScrollView {
            LazyVStack(spacing: 10) {
                if store.timeline.isEmpty {
                    Text(
                        "Jot a private thought, make a checklist, or adjust quiet hours—100% offline on this device."
                    )
                    .font(.body)
                    .foregroundStyle(colors.secondaryInk)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 18))
                    .overlay(
                        RoundedRectangle(cornerRadius: 18)
                            .stroke(colors.separator, lineWidth: 1)
                    )
                }

                ForEach(store.timeline) { entry in
                    MeSpaceTimelineEntryView(
                        entry: entry,
                        store: store,
                        colors: colors,
                        isAccessibilitySize: dynamicTypeSize.isAccessibilitySize,
                        onOpenPeerChat: callbacks.onOpenPeerChat
                    )
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
        }
    }

    private var composerSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                modeChip(title: String(localized: "Note"), mode: .note)
                modeChip(title: String(localized: "Checklist"), mode: .checklist)
            }

            HStack(alignment: .bottom, spacing: 8) {
                let placeholder =
                    store.composerMode == .checklist
                    ? String(localized: "Add checklist item…")
                    : store.resolveChrome("composer")

                TextField(placeholder, text: $draftText, axis: .vertical)
                    .lineLimit(1...4)
                    .focused($composerFocused)
                    .foregroundStyle(colors.ink)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 10)
                    .background(colors.canvas, in: RoundedRectangle(cornerRadius: 14))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .stroke(colors.separator, lineWidth: 1)
                    )

                Button {
                    commitComposerDraft()
                } label: {
                    Text("Capture")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.onAction)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .background(colors.actionFill, in: RoundedRectangle(cornerRadius: 14))
                }
                .disabled(draftText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(colors.surface)
        .overlay(alignment: .top) {
            Rectangle().fill(colors.separator).frame(height: 1)
        }
    }

    private func modeChip(title: String, mode: MeComposerMode) -> some View {
        let selected = store.composerMode == mode
        return Button {
            VipiHaptics.selectionChanged()
            store.setComposerMode(mode)
        } label: {
            Text(verbatim: title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(selected ? colors.onAction : colors.ink)
                .padding(.horizontal, 12)
                .frame(minHeight: 36)
                .background(
                    selected ? colors.actionFill : colors.botCardFill,
                    in: Capsule()
                )
        }
    }

    private func commitComposerDraft() {
        let trimmed = draftText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        if store.composerMode == .checklist {
            let items =
                trimmed
                .components(separatedBy: CharacterSet(charactersIn: ",\n"))
                .map { raw -> String in
                    var line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                    if line.hasPrefix("-") {
                        line = String(line.dropFirst()).trimmingCharacters(in: .whitespaces)
                    }
                    if line.hasPrefix("[ ]") {
                        line = String(line.dropFirst(3)).trimmingCharacters(in: .whitespaces)
                    }
                    return line
                }
                .filter { !$0.isEmpty }
            _ = store.submitChecklist(items)
        } else {
            _ = store.processTurn(trimmed)
        }
        draftText = ""
    }
}

private struct MeSpaceTimelineEntryView: View {
    let entry: MeTimelineEntry
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    let isAccessibilitySize: Bool
    let onOpenPeerChat: @MainActor @Sendable (String) -> Void

    var body: some View {
        switch entry.kind {
        case .journalNote:
            journalBubble
        case .checklist:
            checklistCard
        case .promptCard:
            promptCard
        case .commandReceipt:
            receiptPill
        }
    }

    private var journalBubble: some View {
        VStack(alignment: .trailing, spacing: 6) {
            Text(verbatim: entry.text)
                .font(.body)
                .foregroundStyle(colors.ink)
                .padding(.horizontal, 14)
                .padding(.vertical, 11)
                .background(colors.noteBubbleFill, in: RoundedRectangle(cornerRadius: 18))
                .overlay(
                    RoundedRectangle(cornerRadius: 18)
                        .stroke(colors.separator, lineWidth: 1)
                )

            if !entry.cueChips.isEmpty {
                let layout =
                    isAccessibilitySize
                    ? AnyLayout(VStackLayout(alignment: .trailing, spacing: 6))
                    : AnyLayout(HStackLayout(spacing: 8))
                layout {
                    ForEach(Array(entry.cueChips.enumerated()), id: \.offset) { _, chip in
                        Button {
                            VipiHaptics.selectionChanged()
                            store.activateCueChip(
                                entry: entry,
                                chip: chip,
                                onOpenPeerChat: onOpenPeerChat
                            )
                        } label: {
                            Text(verbatim: chip.label)
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(colors.ink)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44)
                                .background(colors.surface, in: RoundedRectangle(cornerRadius: 12))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12)
                                        .stroke(colors.separator, lineWidth: 1)
                                )
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    private var checklistCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Checklist")
                .font(.caption.weight(.semibold))
                .foregroundStyle(colors.accentSwatch)

            ForEach(Array(entry.checklistItems.enumerated()), id: \.offset) { index, item in
                Button {
                    VipiHaptics.selectionChanged()
                    store.toggleChecklistItem(entryId: entry.id, itemIndex: index)
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                            .foregroundStyle(item.checked ? colors.accentSwatch : colors.secondaryInk)
                        Text(verbatim: item.text)
                            .font(.body)
                            .strikethrough(item.checked)
                            .foregroundStyle(item.checked ? colors.secondaryInk : colors.ink)
                        Spacer()
                    }
                    .frame(minHeight: 44)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: 18))
        .overlay(
            RoundedRectangle(cornerRadius: 18)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private var promptCard: some View {
        let options =
            entry.disambiguationOptions.isEmpty
            ? [entry.pendingConfirmIntent].compactMap { $0 }
            : entry.disambiguationOptions

        return VStack(alignment: .leading, spacing: 10) {
            Text(verbatim: entry.text)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.ink)

            VStack(alignment: .leading, spacing: 8) {
                ForEach(options, id: \.rawValue) { option in
                    Button {
                        VipiHaptics.selectionChanged()
                        _ = store.confirmStructuredIntent(
                            option,
                            slotPatch: entry.pendingConfirmSlots ?? MeBotSlots()
                        )
                    } label: {
                        Text(
                            verbatim: entry.disambiguationOptions.isEmpty
                                ? String(localized: "Confirm")
                                : option.rawValue.replacingOccurrences(of: "_", with: " ")
                        )
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.onAction)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(colors.actionFill, in: RoundedRectangle(cornerRadius: 12))
                    }
                }

                Button {
                    VipiHaptics.selectionChanged()
                    store.keepPromptAsJournalNote(promptEntryId: entry.id, originalText: entry.text)
                } label: {
                    Text("Keep as note")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(colors.surface, in: RoundedRectangle(cornerRadius: 12))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12)
                                .stroke(colors.separator, lineWidth: 1)
                        )
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 18))
        .overlay(
            RoundedRectangle(cornerRadius: 18)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private var receiptPill: some View {
        let label: String
        if entry.intentWire == "app_theme_switch" {
            let theme = MeSpaceAppTheme.fromWire(entry.text)
            label = String(format: String(localized: "✓ Theme set to %1$@"), theme.localizedTitle)
        } else if entry.intentWire == MeBotIntent.undoLast.rawValue {
            label = String(localized: "↩ Undid last change")
        } else {
            label = String(format: String(localized: "✓ Updated in Me · %1$@"), entry.text)
        }

        return Text(verbatim: label)
            .font(.footnote.weight(.medium))
            .foregroundStyle(colors.secondaryInk)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(colors.separator, lineWidth: 1)
            )
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct MeSpaceThemePickerSheet: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("App Themes")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                Text("Free for everyone · Paired with Horizon watercolor sky")
                    .font(.subheadline)
                    .foregroundStyle(colors.secondaryInk)

                ForEach(MeSpaceAppTheme.allCases) { theme in
                    let preview = theme.resolveColors(sanctuaryDesaturated: false)
                    let isSelected = theme == store.activeTheme
                    Button {
                        VipiHaptics.selectionChanged()
                        store.selectTheme(theme)
                        store.dismissThemePicker()
                    } label: {
                        HStack {
                            Text(verbatim: theme.localizedTitle)
                                .font(.body.weight(.semibold))
                                .foregroundStyle(preview.ink)
                            Spacer()
                            RoundedRectangle(cornerRadius: 10)
                                .fill(
                                    LinearGradient(
                                        colors: [
                                            preview.horizonSky.skyTop,
                                            preview.horizonSky.skyMid,
                                            preview.horizonSky.skyHorizon
                                        ],
                                        startPoint: .leading,
                                        endPoint: .trailing
                                    )
                                )
                                .frame(width: 64, height: 24)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10)
                                        .stroke(preview.separator, lineWidth: 1)
                                )
                            Circle()
                                .fill(preview.accentSwatch)
                                .frame(width: 20, height: 20)
                        }
                        .padding(14)
                        .frame(minHeight: 60)
                        .background(preview.canvas, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(
                                    isSelected ? preview.accentSwatch : preview.separator,
                                    lineWidth: isSelected ? 2 : 1
                                )
                        )
                    }
                    .buttonStyle(VipiPressStyle())
                }
            }
            .padding(18)
        }
        .background(colors.surface.ignoresSafeArea())
    }
}

private struct MeSpaceDirectorySheet: View {
    let colors: MeThemeResolvedColors
    let onSelect: (MeDirectoryDestination) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 8) {
                Text("Me Directory")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                    .padding(.bottom, 4)

                ForEach(MeDirectoryDestination.allCases) { item in
                    Button {
                        onSelect(item)
                    } label: {
                        HStack {
                            Text(verbatim: label(for: item))
                                .font(.body.weight(.medium))
                                .foregroundStyle(
                                    item == .deleteAccount ? colors.accentSwatch : colors.ink
                                )
                            Spacer()
                            Image(systemName: "arrow.forward")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(colors.secondaryInk)
                        }
                        .padding(.horizontal, 14)
                        .frame(minHeight: 48)
                        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(VipiPressStyle())
                }
            }
            .padding(18)
        }
        .background(colors.surface.ignoresSafeArea())
    }

    private func label(for destination: MeDirectoryDestination) -> String {
        switch destination {
        case .appThemes:
            return String(localized: "App Themes")
        case .mirror:
            return String(localized: "Mirror")
        case .aloneTime:
            return String(localized: "Alone Time")
        case .routineAndEtiquette:
            return String(localized: "Routine & Quiet Hours")
        case .customSounds:
            return String(localized: "Custom Sounds")
        case .learnedPhrases:
            return String(localized: "Learned Phrases")
        case .historyBackup:
            return String(localized: "Encrypted History Backup")
        case .deleteAccount:
            return String(localized: "Delete Account")
        }
    }
}
