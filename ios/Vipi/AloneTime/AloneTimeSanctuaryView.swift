import SwiftUI
import VipiCore

/// Floor `-1` trailing step (`→` in LTR, `←` in RTL) **Alone Time** Sanctuary Mode view.
///
/// Tier 1 zero-permission restorative downtime guardian featuring duration presets (`25m`, `45m`,
/// `90m`, `Until morning`), `<= 2` VIP bypass shelf, calm 1-tap early exit with 30m anti-nag
/// cooldown, restorative off-ramps, and private non-punitive `Moments Kept` ledger.
struct AloneTimeSanctuaryView: View {
    let store: AloneTimeLocalStore
    var theme: MeSpaceAppTheme = .guavaCream
    var trustedContacts: [MeBotContact] = []
    var onBackToMe: @MainActor @Sendable () -> Void = {}
    var onForwardUnwindNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenShelfItem: @MainActor @Sendable (AloneTimeShelfItem) -> Void = { _ in }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var unwindDraft = ""
    @State private var breathExpanded = false

    private var colors: MeThemeResolvedColors {
        theme.resolveColors(sanctuaryDesaturated: true)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                topHeaderBar
                sessionHeroCard
                vipBreakthroughCard
                restorativeShelfCard
                momentsKeptCard
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(colors.canvas.ignoresSafeArea())
        .onAppear {
            if !reduceMotion {
                withAnimation(.easeInOut(duration: 5.0).repeatForever(autoreverses: true)) {
                    breathExpanded = true
                }
            }
        }
    }

    private var topHeaderBar: some View {
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                onBackToMe()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "arrow.backward")
                        .font(.subheadline.weight(.semibold))
                    Text("Back to Me")
                        .font(.subheadline.weight(.medium))
                }
                .foregroundStyle(colors.ink)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(colors.surface, in: RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(colors.separator, lineWidth: 1)
                )
            }
            .buttonStyle(VipiPressStyle())

            Spacer()

            HStack(spacing: 6) {
                Image(systemName: "moon.stars")
                    .foregroundStyle(colors.accentSwatch)
                Text("Alone Time")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(colors.ink)
            }
        }
    }

    private var sessionHeroCard: some View {
        let phase = store.sessionState.phase
        return VStack(alignment: .leading, spacing: 12) {
            Text(
                "Step off the scroll into quiet stillness. Non-urgent messages wait gently until you return."
            )
            .font(.subheadline)
            .foregroundStyle(colors.secondaryInk)

            if phase == .cooldown {
                Text(
                    String(
                        format: String(localized: "Gentle pause · auto-hold resumes in %1$lld min"),
                        Int64(store.remainingCooldownMinutes())
                    )
                )
                .font(.footnote.weight(.medium))
                .foregroundStyle(colors.ink)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 12))
            }

            if !phase.isSanctuaryActive {
                presetSelectorRow
                Button {
                    VipiHaptics.selectionChanged()
                    _ = store.startSession()
                } label: {
                    Text("Begin Alone Time")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(colors.onAction)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 48)
                        .background(colors.actionFill, in: RoundedRectangle(cornerRadius: 16))
                }
                .buttonStyle(VipiPressStyle())
            } else {
                activeSanctuarySection
            }
        }
        .padding(18)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: 22))
        .overlay(
            RoundedRectangle(cornerRadius: 22)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private var presetSelectorRow: some View {
        let layout =
            dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
            : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            ForEach(AloneTimeDurationPreset.allCases) { preset in
                let selected = store.selectedPreset == preset
                Button {
                    VipiHaptics.selectionChanged()
                    store.selectPreset(preset)
                } label: {
                    Text(verbatim: preset.localizedLabel)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(selected ? colors.onAction : colors.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(
                            selected ? colors.actionFill : colors.botCardFill,
                            in: RoundedRectangle(cornerRadius: 12)
                        )
                }
            }
        }
    }

    private var activeSanctuarySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Circle()
                    .fill(colors.horizonSky.sunOrb.opacity(0.35))
                    .frame(width: 36, height: 36)
                    .scaleEffect(!reduceMotion && breathExpanded ? 1.06 : 0.94)
                    .overlay {
                        Image(systemName: "leaf")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(colors.accentSwatch)
                    }

                VStack(alignment: .leading, spacing: 2) {
                    Text(
                        String(
                            format: String(localized: "Sanctuary active · %1$lld min remaining"),
                            Int64(store.remainingSessionMinutes())
                        )
                    )
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)

                    Text("Breathe in 4s · exhale gently 6s")
                        .font(.caption)
                        .foregroundStyle(colors.secondaryInk)
                }
            }

            if store.sessionState.phase == .reEntryReflection {
                TextField("Optional 10-second unwind note for Me…", text: $unwindDraft)
                    .foregroundStyle(colors.ink)
                    .padding(12)
                    .background(colors.canvas, in: RoundedRectangle(cornerRadius: 14))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .stroke(colors.separator, lineWidth: 1)
                    )

                Button {
                    VipiHaptics.selectionChanged()
                    store.completeReflectionAndSaveUnwindNote(
                        unwindDraft,
                        onForwardNoteToMe: onForwardUnwindNoteToMe
                    )
                    unwindDraft = ""
                } label: {
                    Text("Save & finish window")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.onAction)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 44)
                        .background(colors.actionFill, in: RoundedRectangle(cornerRadius: 14))
                }
            }

            let actionLayout =
                dynamicTypeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
                : AnyLayout(HStackLayout(spacing: 10))
            actionLayout {
                if store.sessionState.phase == .active {
                    Button {
                        VipiHaptics.selectionChanged()
                        _ = store.requestQuickCheckPass()
                    } label: {
                        Text("Quick check (5 min)")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(colors.ink)
                            .padding(.horizontal, 14)
                            .frame(minHeight: 44)
                            .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14)
                                    .stroke(colors.separator, lineWidth: 1)
                            )
                    }
                }

                Button {
                    VipiHaptics.selectionChanged()
                    _ = store.earlyExitOneTap()
                } label: {
                    Text("Leave Alone Time")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.accentSwatch)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(colors.surface, in: RoundedRectangle(cornerRadius: 14))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14)
                                .stroke(colors.accentSwatch, lineWidth: 1)
                        )
                }
                .accessibilityLabel(Text("Leave Alone Time"))
            }
        }
    }

    private var vipBreakthroughCard: some View {
        let eligiblePeers = trustedContacts.filter(\.trusted)
        return VStack(alignment: .leading, spacing: 8) {
            Text("VIP Breakthrough (up to 2)")
                .font(.headline.weight(.bold))
                .foregroundStyle(colors.ink)
            Text("Trusted friends selected here still ring right through during Alone Time.")
                .font(.footnote)
                .foregroundStyle(colors.secondaryInk)

            if !eligiblePeers.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(eligiblePeers, id: \.id) { contact in
                        let selected = store.vipPeerIds.contains(contact.id)
                        Button {
                            var desired = store.vipPeerIds
                            if selected {
                                desired.removeAll { $0 == contact.id }
                            } else {
                                desired.append(contact.id)
                            }
                            let candidates = desired.map { id in
                                AloneTimeVipCandidate(
                                    peerId: id,
                                    trust: EtiquetteTrustContext(isTrusted: true)
                                )
                            }
                            let result = store.configureVipPeers(candidates)
                            if result.rejected.isEmpty {
                                VipiHaptics.selectionChanged()
                            } else {
                                VipiHaptics.validationFailed()
                            }
                        } label: {
                            HStack {
                                Image(
                                    systemName: selected ? "checkmark.circle.fill" : "circle"
                                )
                                .foregroundStyle(
                                    selected ? colors.accentSwatch : colors.secondaryInk
                                )
                                Text(verbatim: contact.displayName)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(colors.ink)
                                Spacer()
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 12))
                        }
                    }
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay(
            RoundedRectangle(cornerRadius: 20)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private var restorativeShelfCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Restorative Off-Ramps")
                .font(.headline.weight(.bold))
                .foregroundStyle(colors.ink)

            ForEach(store.shelf.items, id: \.id) { item in
                Button {
                    VipiHaptics.selectionChanged()
                    store.recordShelfOffRampEnjoyed(item.kind)
                    onOpenShelfItem(item)
                } label: {
                    HStack {
                        Text(verbatim: shelfItemTitle(item.kind))
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(colors.ink)
                        Spacer()
                        Text(verbatim: "\(item.durationMinutes)m")
                            .font(.caption)
                            .foregroundStyle(colors.secondaryInk)
                    }
                    .padding(.horizontal, 14)
                    .frame(minHeight: 46)
                    .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
                }
                .buttonStyle(VipiPressStyle())
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay(
            RoundedRectangle(cornerRadius: 20)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private var momentsKeptCard: some View {
        let ledger = store.momentsLedger
        let totalOffRamps =
            ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
        return VStack(alignment: .leading, spacing: 8) {
            Text("Moments Kept")
                .font(.headline.weight(.bold))
                .foregroundStyle(colors.ink)

            VStack(alignment: .leading, spacing: 4) {
                Text(
                    String(
                        format: String(localized: "%1$lld quiet windows"),
                        Int64(ledger.quietWindowsKept)
                    )
                )
                Text(
                    String(
                        format: String(localized: "%1$lld off-ramps enjoyed"),
                        Int64(totalOffRamps)
                    )
                )
                Text(
                    String(
                        format: String(localized: "%1$lld unwind notes"),
                        Int64(ledger.unwindJournalNotesSaved)
                    )
                )
            }
            .font(.subheadline)
            .foregroundStyle(colors.secondaryInk)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 20))
        .overlay(
            RoundedRectangle(cornerRadius: 20)
                .stroke(colors.separator, lineWidth: 1)
        )
    }

    private func shelfItemTitle(_ kind: AloneTimeShelfKind) -> String {
        switch kind {
        case .mediaQueue:
            return String(localized: "Queued music & audio")
        case .offlineHobby:
            return String(localized: "Offline book, tea, or walk")
        case .immersionBite:
            return String(localized: "3-min calm language bite")
        }
    }
}
