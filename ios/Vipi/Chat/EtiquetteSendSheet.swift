import SwiftUI
import VipiCore

/// Shared calm copy helpers for Etiquette delivery micro-status in 1:1 and Groups v2 timelines.
/// Security / Product Invariants:
/// - NEVER expose sender pull-forward controls after send.
/// - NEVER reveal receiver's local routine hold after a normal send.
enum EtiquetteTimeCopy {
    static func formattedTime(ms: Int64, timeZoneID: String? = nil) -> String {
        let date = Date(timeIntervalSince1970: TimeInterval(ms) / 1000.0)
        let formatter = DateFormatter()
        formatter.dateStyle = .none
        formatter.timeStyle = .short
        if let tzID = timeZoneID, let tz = TimeZone(identifier: tzID) {
            formatter.timeZone = tz
        }
        return formatter.string(from: date)
    }

    static func bucketTitle(_ bucket: EtiquetteBucket) -> String {
        switch bucket {
        case .nextOpen:
            return String(localized: "Next open window")
        case .midMorning:
            return String(localized: "Mid-morning")
        case .lunch:
            return String(localized: "Lunch")
        case .afterWork:
            return String(localized: "After work")
        case .evening:
            return String(localized: "Evening")
        case .tomorrowMorning:
            return String(localized: "Tomorrow morning")
        case .custom:
            return String(localized: "Pick a time")
        }
    }

    static func rowTitle(_ kind: EtiquetteSheetRowKind) -> String {
        switch kind {
        case .silentNow:
            return String(localized: "Send quietly")
        case .nextOpen:
            return String(localized: "Next open window")
        case .midMorning:
            return String(localized: "Mid-morning")
        case .lunch:
            return String(localized: "Lunch")
        case .afterWork:
            return String(localized: "After work")
        case .evening:
            return String(localized: "Evening")
        case .tomorrowMorning:
            return String(localized: "Tomorrow morning")
        case .pickATime:
            return String(localized: "Pick a time…")
        }
    }

    static func rowSymbol(_ kind: EtiquetteSheetRowKind) -> String {
        switch kind {
        case .silentNow:
            return "bell.slash"
        case .nextOpen:
            return "sun.horizon"
        case .midMorning:
            return "sunrise"
        case .lunch:
            return "fork.knife"
        case .afterWork:
            return "sunset"
        case .evening:
            return "moon.stars"
        case .tomorrowMorning:
            return "sun.max"
        case .pickATime:
            return "calendar.badge.clock"
        }
    }

    static func bucket(for kind: EtiquetteSheetRowKind) -> EtiquetteBucket? {
        switch kind {
        case .silentNow: return nil
        case .nextOpen: return .nextOpen
        case .midMorning: return .midMorning
        case .lunch: return .lunch
        case .afterWork: return .afterWork
        case .evening: return .evening
        case .tomorrowMorning: return .tomorrowMorning
        case .pickATime: return .custom
        }
    }

    /// Calm micro-label rendered on sender's own bubble (strictly zero pull-forward UI).
    static func senderMicroLabel(etiquette: EtiquettePayload?, silent: Bool) -> String? {
        if let etiquette {
            switch etiquette.mode {
            case .silent:
                return String(localized: "Quietly")
            case .defer:
                if let deliverAt = etiquette.deliverAlertAtMs {
                    let clock = formattedTime(ms: deliverAt, timeZoneID: etiquette.targetTz)
                    return String(localized: "Alert at \(clock)")
                }
                if let bucket = etiquette.bucket {
                    return bucketTitle(bucket)
                }
                return String(localized: "Held")
            case .holdBurst:
                let holdSec = HoldBurstCoalescer.clampHoldSeconds(etiquette.burstHoldSec)
                return String(localized: "Bundled (\(holdSec)s)")
            default:
                return silent ? String(localized: "Quietly") : nil
            }
        }
        return silent ? String(localized: "Quietly") : nil
    }

    /// Calm micro-label rendered on receiver's bubble ONLY when the sender explicitly deferred
    /// delivery and the receiver opened the thread early. NEVER reveals a receiver-side routine
    /// hold on a normal send.
    static func receiverEarlyHeldLabel(
        etiquette: EtiquettePayload?,
        heldUntilMs: Int64?,
        nowMs: Int64
    ) -> String? {
        guard etiquette?.mode == .defer, let heldUntilMs, heldUntilMs > nowMs else {
            return nil
        }
        let clock = formattedTime(ms: heldUntilMs)
        return String(localized: "Arrived silently · alert was held for \(clock)")
    }
}

/// 5-row long-press Send Etiquette sheet shared across 1:1 conversations and Groups v2.
struct EtiquetteSendSheet: View {
    let isGroup: Bool
    let recipientName: String
    let peerRoutineHint: PeerRoutineHint?
    let peerTimeZoneID: String?
    let nowMs: Int64
    let onSelect: (EtiquettePayload) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var showingCustomPicker = false
    @State private var customDate: Date
    @State private var customError: String?

    init(
        isGroup: Bool,
        recipientName: String,
        peerRoutineHint: PeerRoutineHint? = nil,
        peerTimeZoneID: String? = nil,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        onSelect: @escaping (EtiquettePayload) -> Void
    ) {
        self.isGroup = isGroup
        self.recipientName = recipientName
        self.peerRoutineHint = peerRoutineHint
        self.peerTimeZoneID = peerTimeZoneID
        self.nowMs = nowMs
        self.onSelect = onSelect
        let defaultMs = nowMs + 30 * 60 * 1000
        _customDate = State(initialValue: Date(timeIntervalSince1970: TimeInterval(defaultMs) / 1000.0))
    }

    private var rows: [EtiquetteSheetRow] {
        EtiquetteSlotResolver.buildComposerSheetRows(
            nowMs: nowMs,
            senderTz: TimeZone.current.identifier,
            peerRoutineHint: isGroup ? nil : peerRoutineHint,
            peerTimezoneId: isGroup ? nil : peerTimeZoneID
        )
    }

    private var minCustomDate: Date {
        Date(timeIntervalSince1970: TimeInterval(nowMs + EtiquettePayload.minCustomLeadMs) / 1000.0)
    }

    private var maxCustomDate: Date {
        Date(timeIntervalSince1970: TimeInterval(nowMs + EtiquettePayload.maxDeferHorizonMs) / 1000.0)
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(rows, id: \.kind) { row in
                        sheetRowButton(row)
                    }
                    if isGroup {
                        holdBurstRowButton
                    }
                } header: {
                    Text("Choose when to notify")
                } footer: {
                    if isGroup {
                        Text("Alerts around this time in each member’s local time.")
                            .accessibilityIdentifier("etiquette-sheet-group-caption")
                    } else {
                        Text("Your message delivers right away. Only the alert waits.")
                    }
                }

                if showingCustomPicker {
                    customTimeSection
                }
            }
            .navigationTitle("Delivery options")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .accessibilityIdentifier("etiquette-send-sheet")
    }

    private func sheetRowButton(_ row: EtiquetteSheetRow) -> some View {
        Button {
            handleRowTap(row)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: EtiquetteTimeCopy.rowSymbol(row.kind))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 28)
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(EtiquetteTimeCopy.rowTitle(row.kind))
                        .font(.body.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                    if let subtitle = rowSubtitle(row) {
                        Text(subtitle)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }

                Spacer(minLength: 8)

                if row.kind == .pickATime {
                    Image(systemName: showingCustomPicker ? "chevron.up" : "chevron.down")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                } else if let deliverAt = row.deliverAlertAtMs, !isGroup {
                    Text(EtiquetteTimeCopy.formattedTime(ms: deliverAt, timeZoneID: row.targetTz))
                        .font(.subheadline.monospacedDigit())
                        .foregroundStyle(VipiDesign.secondary)
                }
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("etiquette-row-\(row.kind.rawValue)")
    }

    private var holdBurstRowButton: some View {
        Button {
            VipiHaptics.selectionChanged()
            let payload = EtiquettePayload(
                mode: .holdBurst,
                burstGroupId: UUID().uuidString.lowercased(),
                burstHoldSec: EtiquettePayload.defaultBurstHoldSec
            )
            onSelect(payload)
            dismiss()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "clock.badge.checkmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 28)
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text("Bundle quick messages")
                        .font(.body.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                    Text("Waits 90 seconds and sends one calm alert")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                }

                Spacer(minLength: 8)
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("etiquette-row-hold_burst")
    }

    private func rowSubtitle(_ row: EtiquetteSheetRow) -> String? {
        switch row.kind {
        case .silentNow:
            return String(localized: "Delivers silently with no sound or banner")
        case .nextOpen:
            if isGroup {
                return String(localized: "When each member’s routine opens")
            }
            if let deliverAt = row.deliverAlertAtMs {
                let clock = EtiquetteTimeCopy.formattedTime(ms: deliverAt, timeZoneID: row.targetTz)
                return String(localized: "Holds alert until \(clock)")
            }
            return nil
        case .pickATime:
            return String(localized: "5 minutes to 48 hours from now")
        default:
            if isGroup {
                return String(localized: "In each member’s local time")
            }
            return nil
        }
    }

    private var customTimeSection: some View {
        Section {
            DatePicker(
                "Alert time",
                selection: $customDate,
                in: minCustomDate...maxCustomDate,
                displayedComponents: [.date, .hourAndMinute]
            )
            .datePickerStyle(.graphical)
            .onChange(of: customDate) { _, _ in
                customError = nil
            }
            .accessibilityIdentifier("etiquette-custom-date-picker")

            if let customError {
                Text(customError)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.destructiveText)
                    .accessibilityIdentifier("etiquette-custom-error")
            }

            Button {
                submitCustomTime()
            } label: {
                Text("Send with alert at selected time")
                    .font(.body.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.borderedProminent)
            .accessibilityIdentifier("etiquette-custom-confirm")
        }
    }

    private func handleRowTap(_ row: EtiquetteSheetRow) {
        switch row.kind {
        case .silentNow:
            VipiHaptics.selectionChanged()
            onSelect(EtiquettePayload(mode: .silent))
            dismiss()
        case .pickATime:
            withAnimation {
                showingCustomPicker.toggle()
            }
        default:
            guard let bucket = EtiquetteTimeCopy.bucket(for: row.kind) else { return }
            VipiHaptics.selectionChanged()
            let payload = EtiquettePayload(
                mode: .defer,
                bucket: bucket,
                deliverAlertAtMs: isGroup ? nil : row.deliverAlertAtMs,
                targetTz: isGroup ? nil : row.targetTz
            )
            onSelect(payload)
            dismiss()
        }
    }

    private func submitCustomTime() {
        let currentNowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let pickedMs = Int64((customDate.timeIntervalSince1970 * 1000).rounded())
        let validation = EtiquetteSlotResolver.validateCustomPickTime(nowMs: currentNowMs, pickedMs: pickedMs)
        guard validation.isValid, let clampedMs = validation.clampedMs else {
            VipiHaptics.validationFailed()
            if validation.errorCode == "too_soon" {
                customError = String(localized: "Choose a time at least 5 minutes from now.")
            } else {
                customError = String(localized: "Choose a time within the next 48 hours.")
            }
            return
        }
        VipiHaptics.selectionChanged()
        let payload = EtiquettePayload(
            mode: .defer,
            bucket: .custom,
            deliverAlertAtMs: clampedMs,
            targetTz: TimeZone.current.identifier
        )
        onSelect(payload)
        dismiss()
    }
}
