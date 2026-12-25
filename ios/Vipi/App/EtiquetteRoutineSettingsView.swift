import SwiftUI
import VipiCore

/// Unified on-device routine, privacy-rounded friend sharing, and opt-in 60-min UTC server quiet
/// window settings. All local schedules persist strictly in encrypted `MessageVault`.
struct EtiquetteRoutineSettingsView: View {
    let chat: ChatSession

    @State private var downtimeEnabled = true
    @State private var downtimeStartMin = 22 * 60
    @State private var downtimeEndMin = 7 * 60

    @State private var focusEnabled = false
    @State private var focusStartMin = 9 * 60
    @State private var focusEndMin = 12 * 60

    @State private var lunchEnabled = false
    @State private var lunchStartMin = 12 * 60 + 30
    @State private var lunchEndMin = 13 * 60 + 30

    @State private var afterWorkEnabled = false
    @State private var afterWorkStartMin = 18 * 60
    @State private var afterWorkEndMin = 19 * 60

    @State private var shareRoutineHint = true
    @State private var serverQuietWindowEnabled = false
    @State private var urgentKnockEnabled = false
    @State private var activeException: LocalRoutineException? = nil
    @State private var saveError = false
    @State private var serverSyncBusy = false
    @State private var isLoadingFromVault = false

    var body: some View {
        Form {
            quickPauseSection
            routineBlocksSection
            sharingAndPrivacySection
            serverQuietWindowSection
            urgentKnockSection

            if saveError {
                Section {
                    Text("Couldn’t save this change. Try again.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                }
            }
        }
        .navigationTitle("Etiquette & routine")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: loadFromVault)
    }

    private var quickPauseSection: some View {
        Section {
            if let exception = activeException, exception.expiresAtMs > chat.now {
                let endClock = EtiquetteTimeCopy.formattedTime(ms: exception.expiresAtMs)
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Routine paused")
                            .font(.body.weight(.medium))
                        Text("Resumes automatically at \(endClock)")
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer()
                    Button("Resume") {
                        activeException = nil
                        persistSchedule()
                    }
                    .accessibilityIdentifier("etiquette-resume-routine")
                }
            } else {
                Button {
                    let expiresAt = chat.now + 6 * 3_600_000
                    activeException = LocalRoutineException(
                        kind: .pauseRoutine, zone: .home, vibe: .around, expiresAtMs: expiresAt
                    )
                    persistSchedule()
                } label: {
                    Label("Pause routine tonight", systemImage: "moon.zzz")
                }
                .accessibilityIdentifier("etiquette-pause-tonight")
            }
        } footer: {
            Text("Temporarily lets incoming alerts ring right away without changing your weekly routine.")
        }
    }

    private var routineBlocksSection: some View {
        Section {
            blockEditorRow(
                title: String(localized: "Downtime"),
                subtitle: String(localized: "Holds alerts until morning"),
                enabled: $downtimeEnabled,
                startMin: $downtimeStartMin,
                endMin: $downtimeEndMin,
                identifier: "etiquette-block-downtime"
            )
            blockEditorRow(
                title: String(localized: "Focus"),
                subtitle: String(localized: "Holds alerts during weekday focus"),
                enabled: $focusEnabled,
                startMin: $focusStartMin,
                endMin: $focusEndMin,
                identifier: "etiquette-block-focus"
            )
            blockEditorRow(
                title: String(localized: "Lunch"),
                subtitle: String(localized: "Suggested open window for friends"),
                enabled: $lunchEnabled,
                startMin: $lunchStartMin,
                endMin: $lunchEndMin,
                identifier: "etiquette-block-lunch"
            )
            blockEditorRow(
                title: String(localized: "After work"),
                subtitle: String(localized: "Suggested open window for friends"),
                enabled: $afterWorkEnabled,
                startMin: $afterWorkStartMin,
                endMin: $afterWorkEndMin,
                identifier: "etiquette-block-after-work"
            )
        } header: {
            Text("Daily routine")
        } footer: {
            Text("Messages still arrive privately right away. Only notifications wait until your window opens.")
        }
    }

    private var sharingAndPrivacySection: some View {
        Section {
            Toggle("Share routine with trusted friends", isOn: $shareRoutineHint)
                .onChange(of: shareRoutineHint) { _, _ in persistSchedule() }
                .accessibilityIdentifier("etiquette-share-routine-toggle")
        } header: {
            Text("Friend hints")
        } footer: {
            Text(
                "Encrypted end-to-end. Trusted friends see only rounded 30-minute quiet windows with no custom labels so they know when to send quietly. Never shared with message requests, blocked contacts, or guests."
            )
        }
    }

    private var serverQuietWindowSection: some View {
        Section {
            Toggle("Hold server wake alerts during downtime", isOn: $serverQuietWindowEnabled)
                .disabled(serverSyncBusy)
                .onChange(of: serverQuietWindowEnabled) { _, _ in
                    persistSchedule(syncServer: true)
                }
                .accessibilityIdentifier("etiquette-server-quiet-toggle")
        } header: {
            Text("Server quiet window")
        } footer: {
            Text(
                "Optional and off by default. Shares only a 60-minute rounded UTC quiet window with Vipi’s servers so alerts stay quiet while Vipi is closed."
            )
        }
    }

    private var urgentKnockSection: some View {
        Section {
            Toggle("Allow urgent knocks from VIPs", isOn: $urgentKnockEnabled)
                .onChange(of: urgentKnockEnabled) { _, newValue in
                    guard !isLoadingFromVault else { return }
                    do {
                        try chat.setGlobalUrgentKnockEnabled(newValue)
                        saveError = false
                    } catch {
                        saveError = true
                    }
                }
                .accessibilityIdentifier("etiquette-urgent-knock-toggle")
        } footer: {
            Text("Off by default. Lets contacts you mark as VIP ring through quiet hours with a cooldown.")
        }
    }

    @ViewBuilder
    private func blockEditorRow(
        title: String,
        subtitle: String,
        enabled: Binding<Bool>,
        startMin: Binding<Int>,
        endMin: Binding<Int>,
        identifier: String
    ) -> some View {
        Toggle(isOn: enabled) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                Text(subtitle)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .onChange(of: enabled.wrappedValue) { _, _ in persistSchedule() }
        .accessibilityIdentifier(identifier)

        if enabled.wrappedValue {
            HStack {
                DatePicker(
                    "Starts",
                    selection: minuteBinding(startMin),
                    displayedComponents: .hourAndMinute
                )
                .labelsHidden()
                Text("to")
                    .foregroundStyle(VipiDesign.secondary)
                DatePicker(
                    "Ends",
                    selection: minuteBinding(endMin),
                    displayedComponents: .hourAndMinute
                )
                .labelsHidden()
                Spacer()
            }
            .onChange(of: startMin.wrappedValue) { _, _ in persistSchedule() }
            .onChange(of: endMin.wrappedValue) { _, _ in persistSchedule() }
        }
    }

    private func minuteBinding(_ minutes: Binding<Int>) -> Binding<Date> {
        Binding(
            get: {
                let cal = Calendar.current
                let h = max(0, min(23, minutes.wrappedValue / 60))
                let m = max(0, min(59, minutes.wrappedValue % 60))
                return cal.date(bySettingHour: h, minute: m, second: 0, of: Date()) ?? Date()
            },
            set: { date in
                let comps = Calendar.current.dateComponents([.hour, .minute], from: date)
                let next = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
                if next != minutes.wrappedValue {
                    minutes.wrappedValue = next
                }
            }
        )
    }

    private func loadFromVault() {
        isLoadingFromVault = true
        defer { isLoadingFromVault = false }
        let schedule = chat.localRoutineSchedule()
        shareRoutineHint = schedule.shareRoutineHint
        serverQuietWindowEnabled = schedule.serverQuietWindowEnabled
        activeException = schedule.exception
        urgentKnockEnabled = chat.isGlobalUrgentKnockEnabled()

        if let b = schedule.blocks.first(where: { $0.kind == .downtime }) {
            downtimeEnabled = true
            downtimeStartMin = b.startMin
            downtimeEndMin = b.endMin
        } else {
            downtimeEnabled = false
        }
        if let b = schedule.blocks.first(where: { $0.kind == .focus }) {
            focusEnabled = true
            focusStartMin = b.startMin
            focusEndMin = b.endMin
        } else {
            focusEnabled = false
        }
        if let b = schedule.blocks.first(where: { $0.kind == .lunch }) {
            lunchEnabled = true
            lunchStartMin = b.startMin
            lunchEndMin = b.endMin
        } else {
            lunchEnabled = false
        }
        if let b = schedule.blocks.first(where: { $0.kind == .afterWork }) {
            afterWorkEnabled = true
            afterWorkStartMin = b.startMin
            afterWorkEndMin = b.endMin
        } else {
            afterWorkEnabled = false
        }
    }

    private func buildSchedule() -> LocalRoutineSchedule {
        var blocks: [LocalRoutineBlock] = []
        if downtimeEnabled, downtimeStartMin != downtimeEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "downtime", kind: .downtime, zone: .sleeping, vibe: .quiet,
                    days: WeekdayMask.allDays, startMin: downtimeStartMin, endMin: downtimeEndMin
                )
            )
        }
        if focusEnabled, focusStartMin != focusEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "focus", kind: .focus, zone: .work, vibe: .focus,
                    days: WeekdayMask.weekdays, startMin: focusStartMin, endMin: focusEndMin
                )
            )
        }
        if lunchEnabled, lunchStartMin != lunchEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "lunch", kind: .lunch, zone: .cafe, vibe: .relaxed,
                    days: WeekdayMask.weekdays, startMin: lunchStartMin, endMin: lunchEndMin
                )
            )
        }
        if afterWorkEnabled, afterWorkStartMin != afterWorkEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "after_work", kind: .afterWork, zone: .home, vibe: .openDoor,
                    days: WeekdayMask.weekdays, startMin: afterWorkStartMin, endMin: afterWorkEndMin
                )
            )
        }
        return LocalRoutineSchedule(
            tz: TimeZone.current.identifier,
            blocks: blocks,
            shareRoutineHint: shareRoutineHint,
            serverQuietWindowEnabled: serverQuietWindowEnabled,
            exception: activeException
        )
    }

    private func persistSchedule(syncServer: Bool = false) {
        guard !isLoadingFromVault else { return }
        let schedule = buildSchedule()
        do {
            try chat.saveLocalRoutineSchedule(schedule, syncServer: false)
            saveError = false
        } catch {
            saveError = true
            return
        }
        if syncServer || schedule.serverQuietWindowEnabled {
            serverSyncBusy = true
            Task { @MainActor in
                defer { serverSyncBusy = false }
                do {
                    try await chat.syncServerQuietWindow(schedule: schedule)
                } catch {
                    saveError = true
                }
            }
        }
    }
}
