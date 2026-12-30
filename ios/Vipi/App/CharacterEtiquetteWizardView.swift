import SwiftUI
import VipiCore

/// Full-screen thumb-zone routine & quiet-hours wizard with large character-illustrated visuals.
struct CharacterEtiquetteWizardView: View {
    let chat: ChatSession
    var onFinished: (() -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var currentBeat: CharacterEtiquetteWizardPolicy.WizardBeat = .sunAndMoon
    @State private var draft = CharacterEtiquetteWizardPolicy.Draft()
    @State private var loaded = false
    @State private var saving = false
    @State private var saveError = false
    @State private var savedBanner = false
    @State private var knockPulse = 0
    @State private var initialServerQuietWindowEnabled = false

    var body: some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    stepIndicatorBar
                    storyStageCard
                    Spacer(minLength: 0)
                    quickPauseStrip
                    beatControls
                    if saveError {
                        Text("Couldn’t save your rhythm. Try again.")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(VipiDesign.destructiveText)
                            .padding(.horizontal, 4)
                    }
                    navigationFooter
                }
                .padding(.horizontal, 18)
                .padding(.top, 10)
                .padding(.bottom, 24)
                .frame(minHeight: proxy.size.height, alignment: .top)
            }
        }
        .background(VipiPalette.color(.canvas).ignoresSafeArea())
        .navigationTitle("Set your routine")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: loadInitialState)
    }

    private var stepIndicatorBar: some View {
        HStack(spacing: 8) {
            ForEach(CharacterEtiquetteWizardPolicy.WizardBeat.allCases) { beat in
                let isActive = beat == currentBeat
                let isDone = beat.rawValue < currentBeat.rawValue
                Button {
                    VipiHaptics.selectionChanged()
                    withAnimation(reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.84)) {
                        currentBeat = beat
                    }
                } label: {
                    VStack(spacing: 5) {
                        Capsule()
                            .fill(
                                isActive
                                    ? VipiPalette.color(.action)
                                    : (isDone
                                        ? VipiPalette.color(.action).opacity(0.45)
                                        : VipiPalette.color(.separator))
                            )
                            .frame(height: 5)
                        Text(verbatim: beat.shortLabel)
                            .font(.caption2.weight(isActive ? .bold : .medium))
                            .foregroundStyle(isActive ? VipiPalette.color(.ink) : VipiPalette.color(.secondary))
                    }
                    .frame(maxWidth: .infinity, minHeight: 36)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("etiquette-wizard-step-\(beat.rawValue)")
            }
        }
    }

    private var quickPauseStrip: some View {
        Group {
            if let exception = draft.activeException, exception.expiresAtMs > chat.now {
                let endClock = EtiquetteTimeCopy.formattedTime(ms: exception.expiresAtMs)
                HStack(spacing: 12) {
                    Image(systemName: "bell.and.waves.left.and.right.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Routine paused tonight")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.ink))
                        Text("Resumes automatically at \(endClock)")
                            .font(.caption)
                            .foregroundStyle(VipiPalette.color(.secondary))
                    }
                    Spacer()
                    Button("Resume") {
                        draft.activeException = nil
                        quickPersistException()
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VipiPalette.color(.action).opacity(0.12), in: Capsule())
                    .accessibilityIdentifier("etiquette-resume-routine")
                }
                .padding(14)
                .background(
                    VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 18, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(VipiPalette.color(.action).opacity(0.35), lineWidth: 1)
                )
            } else {
                Button {
                    let expiresAt = chat.now + 6 * 3_600_000
                    draft.activeException = LocalRoutineException(
                        kind: .pauseRoutine, zone: .home, vibe: .around, expiresAtMs: expiresAt
                    )
                    quickPersistException()
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "moon.zzz.fill")
                            .foregroundStyle(VipiPalette.color(.action))
                            .accessibilityHidden(true)
                        Text("Pause routine tonight")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiPalette.color(.ink))
                        Spacer()
                        Text("6h")
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.secondary))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(VipiPalette.color(.canvas), in: Capsule())
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 11)
                    .frame(minHeight: 44)
                    .background(
                        VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
                    )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("etiquette-pause-tonight")
            }
        }
    }

    private var storyStageCard: some View {
        let mood = CharacterEtiquetteWizardPolicy.skyMood(
            forWake: draft.wakeMinuteOfDay,
            sleep: draft.sleepStartMinute,
            beat: currentBeat
        )
        let selfIdentity = MirrorLocalVault.shared.currentOrRandomIdentity()
        return VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .topTrailing) {
                CharacterEtiquetteArtworkCanvas(
                    beat: currentBeat,
                    mood: mood,
                    wakeMinute: draft.wakeMinuteOfDay,
                    sleepMinute: draft.sleepStartMinute,
                    holdsEnabled: draft.shareRoutineHint || draft.serverQuietWindowEnabled,
                    urgentKnockEnabled: draft.urgentKnockEnabled,
                    gentleChimes: draft.gentleFriendChimes,
                    selfIdentity: selfIdentity,
                    darkMode: colorScheme == .dark,
                    knockPulse: knockPulse,
                    reduceMotion: reduceMotion
                )
                .frame(height: 256)
                .clipped()

                Text(
                    verbatim: CharacterEtiquetteWizardPolicy.quietDurationLabel(
                        sleepStart: draft.sleepStartMinute,
                        wake: draft.wakeMinuteOfDay
                    )
                )
                .font(.caption2.monospacedDigit().weight(.bold))
                .foregroundStyle(Color.white.opacity(0.96))
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Color.black.opacity(0.32), in: Capsule())
                .padding(12)
            }
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))

            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: currentBeat.title)
                    .font(.title3.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.ink))
                Text(verbatim: currentBeat.storySubtitle)
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(16)
        }
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
        )
    }

    @ViewBuilder
    private var beatControls: some View {
        switch currentBeat {
        case .sunAndMoon:
            sunAndMoonControls
        case .quietHolds:
            quietHoldsControls
        case .whoCanKnock:
            whoCanKnockControls
        case .horizonPreview:
            horizonPreviewControls
        }
    }

    private var sunAndMoonControls: some View {
        VStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Label("Morning Wake", systemImage: "sun.horizon.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    Spacer()
                    Text(verbatim: CharacterEtiquetteWizardPolicy.formatClock(draft.wakeMinuteOfDay))
                        .font(.subheadline.monospacedDigit().weight(.bold))
                        .foregroundStyle(Color.orange)
                }
                Slider(
                    value: Binding(
                        get: { Double(draft.wakeMinuteOfDay) },
                        set: {
                            draft.wakeMinuteOfDay = CharacterEtiquetteWizardPolicy.snappedHalfHour(
                                Int($0), range: CharacterEtiquetteWizardPolicy.wakeRange
                            )
                        }
                    ),
                    in: Double(
                        CharacterEtiquetteWizardPolicy.wakeRange.lowerBound)...Double(
                            CharacterEtiquetteWizardPolicy.wakeRange.upperBound
                        ),
                    step: 30
                )
                .tint(Color.orange)
                .accessibilityIdentifier("etiquette-wake-slider")

                Divider().overlay(VipiPalette.color(.separator))

                HStack {
                    Label("Night Sleep", systemImage: "moon.stars.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    Spacer()
                    Text(verbatim: CharacterEtiquetteWizardPolicy.formatClock(draft.sleepStartMinute))
                        .font(.subheadline.monospacedDigit().weight(.bold))
                        .foregroundStyle(Color.indigo)
                }
                Slider(
                    value: Binding(
                        get: { Double(draft.sleepStartMinute) },
                        set: {
                            draft.sleepStartMinute = CharacterEtiquetteWizardPolicy.snappedHalfHour(
                                Int($0), range: CharacterEtiquetteWizardPolicy.sleepRange
                            )
                        }
                    ),
                    in: Double(
                        CharacterEtiquetteWizardPolicy.sleepRange.lowerBound)...Double(
                            CharacterEtiquetteWizardPolicy.sleepRange.upperBound
                        ),
                    step: 30
                )
                .tint(Color.indigo)
                .accessibilityIdentifier("etiquette-sleep-slider")
            }
            .padding(16)
            .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
            )

            optionalDayWindowsCard
        }
    }

    private var optionalDayWindowsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Optional day windows")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            HStack(spacing: 8) {
                windowPill(
                    title: String(localized: "Focus"),
                    symbol: "eyeglasses",
                    isOn: $draft.focusEnabled,
                    identifier: "etiquette-block-focus"
                )
                windowPill(
                    title: String(localized: "Lunch"),
                    symbol: "fork.knife",
                    isOn: $draft.lunchEnabled,
                    identifier: "etiquette-block-lunch"
                )
                windowPill(
                    title: String(localized: "After work"),
                    symbol: "cup.and.saucer",
                    isOn: $draft.afterWorkEnabled,
                    identifier: "etiquette-block-after-work"
                )
            }
        }
        .padding(14)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
        )
    }

    private func windowPill(
        title: String,
        symbol: String,
        isOn: Binding<Bool>,
        identifier: String
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            isOn.wrappedValue.toggle()
        } label: {
            VStack(spacing: 4) {
                Image(systemName: symbol)
                    .font(.subheadline.weight(.semibold))
                Text(verbatim: title)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(isOn.wrappedValue ? VipiPalette.color(.onAction) : VipiPalette.color(.ink))
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(
                isOn.wrappedValue ? VipiPalette.color(.action) : VipiPalette.color(.canvas),
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(
                        isOn.wrappedValue ? Color.clear : VipiPalette.color(.separator), lineWidth: 1
                    )
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier(identifier)
    }

    private var quietHoldsControls: some View {
        VStack(spacing: 12) {
            storyToggleCard(
                symbol: "paperplane.circle.fill",
                title: String(localized: "Share gentle quiet hints"),
                detail: String(
                    localized:
                        "End-to-end encrypted. Trusted friends see only rounded 30-minute quiet windows — never custom labels or message requests."
                ),
                isOn: $draft.shareRoutineHint,
                identifier: "etiquette-share-routine-toggle"
            )
            storyToggleCard(
                symbol: "moon.circle.fill",
                title: String(localized: "Hold server wake alerts"),
                detail: String(
                    localized:
                        "Optional and off by default. Shares only a 60-minute rounded UTC quiet window so alerts rest quietly even when Vipi is closed."
                ),
                isOn: $draft.serverQuietWindowEnabled,
                identifier: "etiquette-server-quiet-toggle"
            )
        }
    }

    private var whoCanKnockControls: some View {
        VStack(spacing: 12) {
            storyToggleCard(
                symbol: "sun.max.fill",
                title: String(localized: "Slower weekends"),
                detail: String(
                    localized: "Keeps Focus, Lunch, and After-work blocks Monday–Friday so weekends feel unhurried."
                ),
                isOn: $draft.slowerWeekends,
                identifier: "etiquette-slower-weekends-toggle"
            )
            storyToggleCard(
                symbol: "waveform.path.ecg",
                title: String(localized: "Gentle friend chimes"),
                detail: String(
                    localized: "Softly levels close friends’ custom sounds so messages arrive warmly without startling."
                ),
                isOn: $draft.gentleFriendChimes,
                identifier: "etiquette-gentle-chimes-toggle"
            )
            storyToggleCard(
                symbol: "bell.badge.fill",
                title: String(localized: "Allow urgent knocks from VIPs"),
                detail: String(
                    localized:
                        "Off by default. Lets people you mark as VIP gently knock through quiet hours with a cooldown."
                ),
                isOn: $draft.urgentKnockEnabled,
                identifier: "etiquette-urgent-knock-toggle"
            )
            Button {
                VipiHaptics.reactionMenuOpen()
                withAnimation(reduceMotion ? nil : .spring(response: 0.35, dampingFraction: 0.65)) {
                    knockPulse += 1
                }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "hand.tap.fill")
                        .foregroundStyle(VipiPalette.color(.action))
                        .accessibilityHidden(true)
                    Text("Feel a gentle knock")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    Spacer()
                    Text("Preview")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                }
                .padding(.horizontal, 16)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(
                    VipiPalette.color(.action).opacity(0.10),
                    in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                )
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("etiquette-preview-knock")
        }
    }

    private var horizonPreviewControls: some View {
        VStack(spacing: 12) {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                summaryChip(
                    icon: "sun.horizon.fill",
                    tint: .orange,
                    title: String(localized: "Wake"),
                    value: CharacterEtiquetteWizardPolicy.formatClock(draft.wakeMinuteOfDay)
                )
                summaryChip(
                    icon: "moon.stars.fill",
                    tint: .indigo,
                    title: String(localized: "Sleep"),
                    value: CharacterEtiquetteWizardPolicy.formatClock(draft.sleepStartMinute)
                )
                summaryChip(
                    icon: "lock.shield.fill",
                    tint: VipiPalette.color(.action),
                    title: String(localized: "Quiet Hints"),
                    value: draft.shareRoutineHint
                        ? String(localized: "Shared (rounded)") : String(localized: "Private only")
                )
                summaryChip(
                    icon: "bell.badge.fill",
                    tint: VipiPalette.color(.action),
                    title: String(localized: "VIP Knocks"),
                    value: draft.urgentKnockEnabled ? String(localized: "Allowed") : String(localized: "Quiet")
                )
            }
            if savedBanner {
                HStack(spacing: 8) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(VipiPalette.color(.action))
                    Text("Saved to your routine and Horizon.")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(12)
                .background(
                    VipiPalette.color(.action).opacity(0.12),
                    in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                )
            }
        }
    }

    private func summaryChip(icon: String, tint: Color, title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: icon)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(tint)
                .accessibilityHidden(true)
            Text(verbatim: title)
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))
            Text(verbatim: value)
                .font(.subheadline.monospacedDigit().weight(.bold))
                .foregroundStyle(VipiPalette.color(.ink))
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
        )
    }

    private func storyToggleCard(
        symbol: String,
        title: String,
        detail: String,
        isOn: Binding<Bool>,
        identifier: String
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Toggle(isOn: isOn) {
                HStack(spacing: 10) {
                    Image(systemName: symbol)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(width: 24)
                        .accessibilityHidden(true)
                    Text(verbatim: title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                }
            }
            .tint(VipiPalette.color(.action))
            .sensoryFeedback(VipiHaptics.selection, trigger: isOn.wrappedValue)
            .accessibilityIdentifier(identifier)

            Text(verbatim: detail)
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))
                .fixedSize(horizontal: false, vertical: true)
                .padding(.leading, 34)
        }
        .padding(15)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(
                    isOn.wrappedValue
                        ? VipiPalette.color(.action).opacity(0.42)
                        : VipiPalette.color(.separator),
                    lineWidth: 1
                )
        )
    }

    private var navigationFooter: some View {
        HStack(spacing: 12) {
            if let prev = CharacterEtiquetteWizardPolicy.WizardBeat(rawValue: currentBeat.rawValue - 1) {
                Button {
                    VipiHaptics.selectionChanged()
                    withAnimation(reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.84)) {
                        currentBeat = prev
                    }
                } label: {
                    Text("Back")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .frame(minWidth: 88, minHeight: 50)
                        .background(
                            VipiPalette.color(.surface),
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
                        )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("etiquette-wizard-back")
            }

            if let next = CharacterEtiquetteWizardPolicy.WizardBeat(rawValue: currentBeat.rawValue + 1) {
                Button {
                    VipiHaptics.selectionChanged()
                    withAnimation(reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.84)) {
                        currentBeat = next
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text("Next")
                        Image(systemName: "arrow.right")
                            .font(.subheadline.weight(.semibold))
                            .flipsForRightToLeftLayoutDirection(true)
                    }
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.onAction))
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(
                        VipiPalette.color(.action),
                        in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                    )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("etiquette-wizard-next")
            } else {
                Button(action: saveMyRhythm) {
                    HStack(spacing: 8) {
                        if saving {
                            ProgressView().tint(VipiPalette.color(.onAction))
                        } else {
                            Image(systemName: "sparkles")
                                .font(.subheadline.weight(.semibold))
                        }
                        Text("Save My Rhythm")
                    }
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.onAction))
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(
                        VipiPalette.color(.action),
                        in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                    )
                }
                .disabled(saving)
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("etiquette-wizard-save")
            }
        }
    }

    private func loadInitialState() {
        guard !loaded else { return }
        loaded = true
        let schedule = chat.localRoutineSchedule()
        let rhythm = MeSpaceStore.activeInstanceOrNull()?.horizonRhythm ?? MeHorizonRhythmConfig()
        draft = CharacterEtiquetteWizardPolicy.makeDraft(
            schedule: schedule,
            rhythm: rhythm,
            urgentKnockEnabled: chat.isGlobalUrgentKnockEnabled()
        )
        initialServerQuietWindowEnabled = draft.serverQuietWindowEnabled
    }

    private func quickPersistException() {
        let schedule = CharacterEtiquetteWizardPolicy.buildSchedule(
            from: draft, timeZoneIdentifier: TimeZone.current.identifier
        )
        do {
            try chat.saveLocalRoutineSchedule(
                schedule,
                syncServer: schedule.serverQuietWindowEnabled || initialServerQuietWindowEnabled
            )
            initialServerQuietWindowEnabled = schedule.serverQuietWindowEnabled
            saveError = false
        } catch {
            saveError = true
        }
    }

    private func saveMyRhythm() {
        guard !saving else { return }
        saving = true
        defer { saving = false }
        let schedule = CharacterEtiquetteWizardPolicy.buildSchedule(
            from: draft, timeZoneIdentifier: TimeZone.current.identifier
        )
        do {
            try chat.saveLocalRoutineSchedule(
                schedule,
                syncServer: schedule.serverQuietWindowEnabled || initialServerQuietWindowEnabled
            )
            initialServerQuietWindowEnabled = schedule.serverQuietWindowEnabled
            try chat.setGlobalUrgentKnockEnabled(draft.urgentKnockEnabled)
            if let meStore = MeSpaceStore.activeInstanceOrNull() {
                let updatedRhythm = CharacterEtiquetteWizardPolicy.apply(
                    draft: draft, to: meStore.horizonRhythm
                )
                meStore.updateHorizonRhythm(updatedRhythm)
            }
            saveError = false
            savedBanner = true
            VipiHaptics.selectionChanged()
            if let onFinished {
                onFinished()
            } else {
                dismiss()
            }
        } catch {
            saveError = true
        }
    }
}
