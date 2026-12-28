import SwiftUI
import VipiCore

/// Navigation & host callbacks for Floor `-1` `"Me"`.
struct MeSpaceCallbacks: Sendable {
    var onStepLeadingMirror: @MainActor @Sendable () -> Void = {}
    var onStepTrailingAloneTime: @MainActor @Sendable () -> Void = {}
    var onOpenPeerChat: @MainActor @Sendable (String) -> Void = { _ in }
    var onSelectDirectoryDestination: @MainActor @Sendable (MeDirectoryDestination) -> Void = { _ in }
    var onReturnToChats: (@MainActor @Sendable () -> Void)?
    var onTopPullChanged: (@MainActor @Sendable (_ pullDownPt: Int, _ isAtTop: Bool) -> Void)?
    var onTopPullRelease:
        (@MainActor @Sendable (_ pullDownPt: Int, _ flingVelocityPtPerSec: Int, _ isAtTop: Bool) -> Bool)?
    var onTimelineAtTopChanged: (@MainActor @Sendable (_ isAtTop: Bool) -> Void)?
}

private struct MeScrollMetrics: Equatable {
    let topOverscrollPt: Int
    let isAtTop: Bool
}

/// Floor `-1` `"Me"` personal journal & braindump (modeled on Apple Journal & Insight Timer):
/// - Clean editorial serif `Me` header on left + 3 circular controls on right (`Your Look` live
///   Mirror portrait, `Alone Time` crescent moon, and `⋯` quiet sheet).
/// - Insight Timer left date-margin (`MMM` + day + vertical hairline) + open unboxed editorial prose
///   and inline checkboxes directly on warm paper.
/// - Single floating pill composer with inline checklist toggle (`☑`) and circular send button.
struct MeSpaceView: View {
    let store: MeSpaceStore
    var sanctuaryActive = false
    var callbacks = MeSpaceCallbacks()
    var wizardView: AnyView?
    var portraitBadge: AnyView?
    var profileHeader: AnyView? = nil
    var journalNoteContent: ((MeTimelineEntry, MeThemeResolvedColors) -> AnyView)? = nil
    var topPullFraction: CGFloat = 0
    var topScrollTolerancePt: Int = 4

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var draftText = ""
    @State private var activeTopOverscrollPt = 0
    @State private var timelineIsAtTop = true
    @FocusState private var composerFocused: Bool

    private var colors: MeThemeResolvedColors {
        store.activeTheme.resolvedForAppearance(
            darkMode: colorScheme == .dark,
            sanctuaryDesaturated: sanctuaryActive
        )
    }

    private var horizonChipText: String {
        if store.horizonRhythm.primaryPlaceId == nil && store.activeDailyOverride == nil {
            return String(localized: "Place your Horizon")
        }
        let placeName = store.effectiveHorizonPlaceDisplayName()
        let anchorLabel: String
        switch store.horizonRhythm.daytimeAnchor {
        case .workFromHome: anchorLabel = String(localized: "Work from Home")
        case .office: anchorLabel = String(localized: "Office")
        case .schoolCampus: anchorLabel = String(localized: "School / Campus")
        case .studioWorkshop: anchorLabel = String(localized: "Studio / Workshop")
        case .cafe: anchorLabel = String(localized: "Cafe")
        case .clinicShift: anchorLabel = String(localized: "Clinic / Shift")
        case .outdoors: anchorLabel = String(localized: "Outdoors")
        }
        return String(format: String(localized: "%1$@ · %2$@"), placeName, anchorLabel)
    }

    nonisolated static func shouldShowReturnToChatsPill(
        hasProfileHeader: Bool,
        hasReturnCallback: Bool,
        showingWizard: Bool
    ) -> Bool {
        hasProfileHeader && hasReturnCallback && !showingWizard
    }

    var body: some View {
        let showingWizard = store.shouldPresentSetupWizard && wizardView != nil
        ZStack(alignment: .topLeading) {
            if showingWizard, let wizardView {
                wizardView
            } else {
                VStack(spacing: 0) {
                    if let profileHeader {
                        profileHeader
                    } else {
                        editorialTopBar
                        horizonAnchorPill
                    }
                    timelineSection
                    floatingPillComposer
                }
                .offset(y: reduceMotion ? 0 : topPullFraction * 28)
            }
            if Self.shouldShowReturnToChatsPill(
                hasProfileHeader: profileHeader != nil,
                hasReturnCallback: callbacks.onReturnToChats != nil,
                showingWizard: showingWizard
            ), let onReturnToChats = callbacks.onReturnToChats {
                floatingReturnToChatsPill(action: onReturnToChats)
            }
        }
        .background(colors.canvas.ignoresSafeArea())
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
                undoDepth: store.undoDepth,
                onUndo: {
                    VipiHaptics.selectionChanged()
                    _ = store.undoLast()
                    store.dismissDirectory()
                },
                onReturnToChats: callbacks.onReturnToChats.map { jump in
                    {
                        VipiHaptics.selectionChanged()
                        store.dismissDirectory()
                        jump()
                    }
                },
                onSelect: { destination in
                    VipiHaptics.selectionChanged()
                    store.dismissDirectory()
                    switch destination {
                    case .setupWizard:
                        store.openSetupWizard()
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

    private func floatingReturnToChatsPill(
        action: @escaping @MainActor @Sendable () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            HStack(spacing: 4) {
                Image(systemName: "chevron.backward").font(.subheadline.weight(.semibold))
                Text("Chats").font(.subheadline.weight(.semibold))
            }
            .foregroundStyle(colorScheme == .dark ? Color.white : colors.ink)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(Capsule().fill(colors.canvas.opacity(colorScheme == .dark ? 0.56 : 0.78)))
            .overlay(Capsule().stroke(colors.separator.opacity(0.65), lineWidth: 0.75))
        }
        .buttonStyle(.plain)
        .padding(.top, 12)
        .padding(.leading, 16)
        .accessibilityIdentifier("floor-minus1-return-to-chats")
    }

    private var editorialTopBar: some View {
        HStack(spacing: 12) {
            Text("Me")
                .font(.system(size: 31, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Spacer()

            HStack(spacing: 10) {
                Button {
                    VipiHaptics.selectionChanged()
                    callbacks.onStepLeadingMirror()
                } label: {
                    Group {
                        if let portraitBadge {
                            portraitBadge
                                .frame(width: 40, height: 40)
                                .clipShape(Circle())
                        } else {
                            Image(systemName: "person.crop.circle")
                                .font(.system(size: 22, weight: .regular))
                                .foregroundStyle(colors.ink)
                        }
                    }
                    .frame(width: 44, height: 44)
                    .background(colors.surface, in: Circle())
                    .overlay(Circle().stroke(colors.accentSwatch.opacity(0.55), lineWidth: 1.5))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Edit your look"))

                topCircleButton(systemName: "moon", label: String(localized: "Alone Time")) {
                    VipiHaptics.selectionChanged()
                    callbacks.onStepTrailingAloneTime()
                }

                topCircleButton(systemName: "ellipsis", label: String(localized: "More options")) {
                    VipiHaptics.selectionChanged()
                    store.openDirectory()
                }
            }
        }
        .padding(.leading, 20)
        .padding(.trailing, 18)
        .padding(.top, 12)
        .padding(.bottom, 10)
    }

    private var horizonAnchorPill: some View {
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                let initial: MeWizardStep =
                    store.horizonRhythm.primaryPlaceId == nil ? .placeHorizon : .yourRhythm
                store.openSetupWizard(initialStep: initial)
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(colors.accentSwatch)
                    Text(verbatim: horizonChipText)
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(colors.secondaryInk)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .frame(minHeight: 36)
                .background(colors.surface.opacity(0.88), in: Capsule())
                .overlay(Capsule().stroke(colors.separator.opacity(0.8), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("me-horizon-anchor-chip")
            Spacer()
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 2)
    }

    private func topCircleButton(
        systemName: String,
        label: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(colors.ink)
                .frame(width: 44, height: 44)
                .background(colors.surface.opacity(0.86), in: Circle())
                .overlay(Circle().stroke(colors.separator.opacity(0.75), lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: label))
    }

    private var timelineSection: some View {
        ScrollView {
            LazyVStack(spacing: 20) {
                if store.timeline.isEmpty {
                    Text(
                        "Jot a private thought, make a checklist, or adjust quiet hours—100% offline on this device."
                    )
                    .font(.system(size: 17, design: .serif))
                    .lineSpacing(5)
                    .foregroundStyle(colors.secondaryInk)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 24)
                }

                ForEach(store.timeline) { entry in
                    MeSpaceEditorialEntryRow(
                        entry: entry,
                        store: store,
                        colors: colors,
                        journalNoteContent: journalNoteContent
                    )
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .scrollBounceBehavior(.always, axes: .vertical)
        .onScrollGeometryChange(for: MeScrollMetrics.self) { geo in
            let offset = geo.contentOffset.y + geo.contentInsets.top
            return MeScrollMetrics(
                topOverscrollPt: Int(max(0, -offset)),
                isAtTop: offset <= CGFloat(topScrollTolerancePt)
            )
        } action: { _, metrics in
            if timelineIsAtTop != metrics.isAtTop {
                timelineIsAtTop = metrics.isAtTop
                callbacks.onTimelineAtTopChanged?(metrics.isAtTop)
            }
            if metrics.topOverscrollPt > 0 {
                activeTopOverscrollPt = metrics.topOverscrollPt
                callbacks.onTopPullChanged?(metrics.topOverscrollPt, true)
            } else if activeTopOverscrollPt > 0 {
                activeTopOverscrollPt = 0
                callbacks.onTopPullChanged?(0, metrics.isAtTop)
            }
        }
        .onScrollPhaseChange { oldPhase, newPhase in
            guard oldPhase == .interacting, newPhase != .interacting, activeTopOverscrollPt > 0
            else { return }
            let pull = activeTopOverscrollPt
            activeTopOverscrollPt = 0
            if callbacks.onTopPullRelease?(pull, pull * 3, true) == true {
                VipiHaptics.selectionChanged()
            }
        }
    }

    private var floatingPillComposer: some View {
        let isChecklist = store.composerMode == .checklist
        let trimmed = draftText.trimmingCharacters(in: .whitespacesAndNewlines)
        let canSend = !trimmed.isEmpty
        let placeholder =
            isChecklist
            ? String(localized: "Add checklist item…")
            : String(localized: "Jot a note or adjust Vipi…")

        return HStack(alignment: .center, spacing: 6) {
            Button {
                VipiHaptics.selectionChanged()
                store.setComposerMode(isChecklist ? .note : .checklist)
            } label: {
                Image(systemName: "checklist")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(isChecklist ? colors.accentSwatch : colors.secondaryInk)
                    .frame(width: 44, height: 44)
                    .background(
                        isChecklist ? colors.accentSwatch.opacity(0.16) : .clear,
                        in: Circle()
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Checklist mode"))
            .accessibilityAddTraits(isChecklist ? .isSelected : [])

            TextField(
                placeholder,
                text: $draftText,
                prompt: Text(verbatim: placeholder).foregroundStyle(colors.secondaryInk),
                axis: .vertical
            )
            .lineLimit(1...4)
            .focused($composerFocused)
            .foregroundStyle(colors.ink)
            .padding(.vertical, 10)

            Button {
                commitComposerDraft()
            } label: {
                Image(systemName: "arrow.up")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(canSend ? colors.onAction : colors.secondaryInk)
                    .frame(width: 44, height: 44)
                    .background(
                        canSend ? colors.actionFill : colors.separator.opacity(0.45),
                        in: Circle()
                    )
            }
            .buttonStyle(.plain)
            .disabled(!canSend)
            .accessibilityLabel(Text("Capture"))
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 5)
        .background(colors.surface.opacity(0.97), in: RoundedRectangle(cornerRadius: 28))
        .overlay(
            RoundedRectangle(cornerRadius: 28)
                .stroke(colors.separator.opacity(0.70), lineWidth: 1)
        )
        .shadow(color: colors.ink.opacity(0.08), radius: 8, y: 2)
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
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

private struct MeSpaceEditorialEntryRow: View {
    let entry: MeTimelineEntry
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    let journalNoteContent: ((MeTimelineEntry, MeThemeResolvedColors) -> AnyView)?

    private var dateParts: (month: String, day: String, time: String) {
        let safeSec = TimeInterval(entry.timestampMs > 0 ? entry.timestampMs : 1_766_651_400_000) / 1_000.0
        let date = Date(timeIntervalSince1970: safeSec)
        let month = date.formatted(.dateTime.month(.abbreviated)).uppercased()
        let day = date.formatted(.dateTime.day(.twoDigits))
        let time = date.formatted(.dateTime.hour(.twoDigits(amPM: .omitted)).minute(.twoDigits))
        return (String(month.prefix(4)), day, time)
    }

    var body: some View {
        let parts = dateParts
        HStack(alignment: .top, spacing: 0) {
            VStack(alignment: .trailing, spacing: 2) {
                Text(verbatim: parts.month)
                    .font(.system(size: 10, weight: .semibold))
                    .tracking(0.8)
                    .foregroundStyle(colors.secondaryInk)
                Text(verbatim: parts.day)
                    .font(.system(size: 19, weight: .bold, design: .serif))
                    .foregroundStyle(colors.ink)
            }
            .frame(width: 42, alignment: .trailing)
            .padding(.trailing, 10)
            .padding(.top, 2)

            Rectangle()
                .fill(colors.separator.opacity(0.85))
                .frame(width: 1)

            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: parts.time)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(colors.secondaryInk.opacity(0.80))

                switch entry.kind {
                case .journalNote:
                    if let journalNoteContent {
                        journalNoteContent(entry, colors)
                    } else {
                        Text(verbatim: entry.text)
                            .font(.system(size: 17, design: .serif))
                            .lineSpacing(5)
                            .foregroundStyle(colors.ink)
                    }
                case .checklist:
                    checklistBody
                case .promptCard:
                    promptBody
                case .commandReceipt:
                    receiptBody
                }
            }
            .padding(.leading, 14)
            .padding(.bottom, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var checklistBody: some View {
        VStack(alignment: .leading, spacing: 2) {
            ForEach(Array(entry.checklistItems.enumerated()), id: \.offset) { index, item in
                Button {
                    VipiHaptics.selectionChanged()
                    store.toggleChecklistItem(entryId: entry.id, itemIndex: index)
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                            .font(.system(size: 18))
                            .foregroundStyle(item.checked ? colors.accentSwatch : colors.secondaryInk)
                        Text(verbatim: item.text)
                            .font(.system(size: 16.5, design: .serif))
                            .strikethrough(item.checked)
                            .foregroundStyle(item.checked ? colors.secondaryInk : colors.ink)
                        Spacer()
                    }
                    .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var promptBody: some View {
        let options =
            entry.disambiguationOptions.isEmpty
            ? [entry.pendingConfirmIntent].compactMap { $0 }
            : entry.disambiguationOptions

        return VStack(alignment: .leading, spacing: 10) {
            Text(verbatim: entry.text)
                .font(.system(size: 16, design: .serif))
                .foregroundStyle(colors.ink)

            HStack(spacing: 8) {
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
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .background(colors.actionFill, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }

                Button {
                    VipiHaptics.selectionChanged()
                    store.keepPromptAsJournalNote(promptEntryId: entry.id, originalText: entry.text)
                } label: {
                    Text("Keep as note")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .overlay(Capsule().stroke(colors.separator, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var receiptBody: some View {
        let label: String
        if entry.intentWire == "app_theme_switch" {
            let theme = MeSpaceAppTheme.fromWire(entry.text)
            label = String(format: String(localized: "✓ Theme set to %1$@"), theme.localizedTitle)
        } else if entry.intentWire == "horizon_rhythm_override" {
            label = String(format: String(localized: "✓ Horizon updated · %1$@"), entry.text)
        } else if entry.intentWire == MeBotIntent.undoLast.rawValue {
            label = String(localized: "↩ Undid last change")
        } else {
            label = String(format: String(localized: "✓ Updated in Me · %1$@"), entry.text)
        }

        return Text(verbatim: label)
            .font(.subheadline.weight(.medium))
            .foregroundStyle(colors.secondaryInk)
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
    let undoDepth: Int
    let onUndo: () -> Void
    let onReturnToChats: (() -> Void)?
    let onSelect: (MeDirectoryDestination) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 2) {
                Text("Me Directory")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                    .padding(.bottom, 8)

                if undoDepth > 0 {
                    Button(action: onUndo) {
                        HStack {
                            Text(String(format: String(localized: "Undo (%1$lld)"), Int64(undoDepth)))
                                .font(.body.weight(.semibold))
                                .foregroundStyle(colors.accentSwatch)
                            Spacer()
                            Image(systemName: "arrow.uturn.backward")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(colors.accentSwatch)
                        }
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)
                    Divider().background(colors.separator.opacity(0.55))
                }

                if let onReturnToChats {
                    Button(action: onReturnToChats) {
                        HStack {
                            Text("Return to Chats")
                                .font(.body.weight(.medium))
                                .foregroundStyle(colors.ink)
                            Spacer()
                            Image(systemName: "arrow.forward")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(colors.secondaryInk)
                        }
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)
                    Divider().background(colors.separator.opacity(0.55))
                }

                let allItems = Array(MeDirectoryDestination.allCases.enumerated())
                ForEach(allItems, id: \.element.id) { idx, item in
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
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)

                    if idx < allItems.count - 1 {
                        Divider().background(colors.separator.opacity(0.45))
                    }
                }
            }
            .padding(20)
        }
        .background(colors.surface.ignoresSafeArea())
    }

    private func label(for destination: MeDirectoryDestination) -> String {
        switch destination {
        case .setupWizard:
            return String(localized: "Setup & Horizon Rhythm")
        case .appThemes:
            return String(localized: "App Themes")
        case .mirror:
            return String(localized: "Your Look")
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
