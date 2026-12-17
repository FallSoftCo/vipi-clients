import SwiftUI
import VipiCore

/// Create or vote on a Timezone-Projected Availability / Date Finder (`kind = "availability"`).
/// Automatically projects every `start_ms` into the viewer's local timezone, highlights the live
/// best-slot winner, and supports 1-tap `Lock as Decision`.
struct AvailabilityFinderSheet: View {
    let context: CollabConversationContext
    let availabilityID: String?
    var onCreated: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss

    private struct DraftSlot: Identifiable {
        let id = UUID()
        var startDate: Date
        var includeEnd: Bool = false
        var endDate: Date
        var label: String
    }

    // Create-mode state
    @State private var title = ""
    @State private var note = ""
    @State private var draftSlots: [DraftSlot]
    @State private var busy = false

    init(
        context: CollabConversationContext,
        availabilityID: String?,
        onCreated: ((String) -> Void)? = nil
    ) {
        self.context = context
        self.availabilityID = availabilityID
        self.onCreated = onCreated

        let cal = Calendar.current
        let tomorrowEve =
            cal.date(
                bySettingHour: 19, minute: 0, second: 0, of: cal.date(byAdding: .day, value: 1, to: Date()) ?? Date())
            ?? Date().addingTimeInterval(86_400)
        let dayAfterEve = cal.date(byAdding: .day, value: 1, to: tomorrowEve) ?? tomorrowEve.addingTimeInterval(86_400)
        _draftSlots = State(
            initialValue: [
                DraftSlot(
                    startDate: tomorrowEve,
                    endDate: tomorrowEve.addingTimeInterval(5400),
                    label: ""
                ),
                DraftSlot(
                    startDate: dayAfterEve,
                    endDate: dayAfterEve.addingTimeInterval(5400),
                    label: ""
                )
            ])
    }

    private var liveObject: VipiCollabObject? {
        guard let availabilityID else { return nil }
        return context.loadObject(availabilityID)
    }

    private var model: AvailabilityViewModel? {
        liveObject.flatMap(AvailabilityCollabCodec.parseState(from:))
    }

    private var selfKey: String {
        context.accountID.uuidString.lowercased()
    }

    private var canCreate: Bool {
        !busy
            && draftSlots.count >= AvailabilityCollabCodec.minSlotsForComposer
            && draftSlots.count <= AvailabilityCollabCodec.maxSlotsForComposer
    }

    var body: some View {
        NavigationStack {
            Group {
                if availabilityID != nil {
                    if let vm = model, let rawObj = liveObject {
                        liveDetailBody(vm: vm, rawObj: rawObj)
                    } else {
                        ContentUnavailableView(
                            "Availability poll unavailable",
                            systemImage: "calendar.badge.clock",
                            description: Text("This time finder couldn’t be loaded from encrypted storage.")
                        )
                    }
                } else {
                    createBody
                }
            }
            .navigationTitle(
                availabilityID == nil
                    ? String(localized: "Find a time")
                    : (model?.title ?? String(localized: "Find a time"))
            )
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(availabilityID == nil ? "Cancel" : "Done") { dismiss() }
                        .accessibilityIdentifier("availability-sheet-close")
                }
                if availabilityID == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Share") { createAvailability() }
                            .disabled(!canCreate)
                            .accessibilityIdentifier("availability-create-submit")
                    }
                }
            }
        }
        .presentationDetents([.large])
    }

    private var createBody: some View {
        Form {
            Section("Event") {
                TextField("What are you planning? (e.g. Fri dinner)", text: $title)
                    .accessibilityIdentifier("availability-title-field")
                TextField("Note (optional)", text: $note)
                    .accessibilityIdentifier("availability-note-field")
            }

            Section {
                ForEach($draftSlots) { $slot in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            TextField("Label (e.g. Fri dinner)", text: $slot.label)
                                .font(.subheadline.weight(.medium))
                            if draftSlots.count > AvailabilityCollabCodec.minSlotsForComposer {
                                Button(role: .destructive) {
                                    draftSlots.removeAll { $0.id == slot.id }
                                } label: {
                                    Image(systemName: "minus.circle.fill")
                                        .foregroundStyle(VipiDesign.destructive)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Remove option")
                            }
                        }
                        DatePicker("Start", selection: $slot.startDate, displayedComponents: [.date, .hourAndMinute])
                            .font(.subheadline)
                            .onChange(of: slot.startDate) { _, newStart in
                                if slot.endDate <= newStart {
                                    slot.endDate = newStart.addingTimeInterval(3600)
                                }
                            }
                        Toggle("End time", isOn: $slot.includeEnd)
                            .font(.footnote)
                        if slot.includeEnd {
                            DatePicker(
                                "Ends",
                                selection: $slot.endDate,
                                in: slot.startDate.addingTimeInterval(900)...,
                                displayedComponents: [.hourAndMinute]
                            )
                            .font(.subheadline)
                        }
                    }
                    .padding(.vertical, 4)
                }

                if draftSlots.count < AvailabilityCollabCodec.maxSlotsForComposer {
                    Button {
                        let base = draftSlots.last?.startDate ?? Date()
                        let next =
                            Calendar.current.date(byAdding: .day, value: 1, to: base)
                            ?? base.addingTimeInterval(86_400)
                        draftSlots.append(
                            DraftSlot(startDate: next, endDate: next.addingTimeInterval(5400), label: "")
                        )
                    } label: {
                        Label("Add another time option", systemImage: "plus.circle")
                    }
                    .accessibilityIdentifier("availability-add-slot")
                }
            } header: {
                Text("Candidate times (\(draftSlots.count) of \(AvailabilityCollabCodec.maxSlotsForComposer))")
            } footer: {
                let tz = TimeZone.current.abbreviation() ?? TimeZone.current.identifier
                Text("Shown in your timezone (\(tz)). Everyone automatically sees times in their own local timezone.")
            }
        }
    }

    private func liveDetailBody(vm: AvailabilityViewModel, rawObj: VipiCollabObject) -> some View {
        let localZone = TimeZone.current
        let tzLabel = localZone.abbreviation() ?? localZone.identifier

        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    if let note = vm.note, !note.isEmpty {
                        Text(note)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.ink)
                    }
                    Label("Times shown in your local timezone (\(tzLabel))", systemImage: "globe")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .padding(.horizontal, 4)

                ForEach(vm.slots) { slot in
                    let isBest = vm.bestSlotID == slot.id
                    let isLocked = vm.lockedSlotID == slot.id
                    slotCard(
                        slot: slot,
                        vm: vm,
                        rawObj: rawObj,
                        isBest: isBest,
                        isLocked: isLocked,
                        timeZone: localZone
                    )
                }
            }
            .padding(16)
        }
        .background(VipiDesign.canvas)
    }

    private func slotCard(
        slot: AvailabilitySlot,
        vm: AvailabilityViewModel,
        rawObj: VipiCollabObject,
        isBest: Bool,
        isLocked: Bool,
        timeZone: TimeZone
    ) -> some View {
        let myRSVP = slot.rsvp(for: selfKey)
        let projected = AvailabilityTimeFormatter.projectedSlotText(
            startMs: slot.startMs,
            endMs: slot.endMs,
            timeZone: timeZone
        )
        let highlighted = isLocked || (vm.lockedSlotID == nil && isBest)

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    if !slot.label.isEmpty {
                        Text(slot.label)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                    }
                    Text(projected)
                        .font(slot.label.isEmpty ? .subheadline.weight(.semibold) : .footnote.weight(.medium))
                        .foregroundStyle(slot.label.isEmpty ? VipiDesign.ink : VipiDesign.secondary)
                }
                Spacer(minLength: 6)

                if isLocked {
                    Label("Locked", systemImage: "checkmark.seal.fill")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(VipiDesign.highlight, in: Capsule())
                        .accessibilityIdentifier("availability-locked-badge-\(slot.id)")
                } else if isBest {
                    Label("Best time", systemImage: "star.fill")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(VipiDesign.accent, in: Capsule())
                        .accessibilityIdentifier("availability-best-badge-\(slot.id)")
                }
            }

            HStack(spacing: 8) {
                ForEach(AvailabilityRSVP.allCases) { option in
                    let selected = myRSVP == option
                    let count = countFor(option, in: slot)
                    Button {
                        sendRSVP(
                            slot: slot,
                            rsvp: selected ? nil : option,
                            rawObj: rawObj
                        )
                    } label: {
                        HStack(spacing: 4) {
                            Text(option.localizedDisplayName)
                                .font(.caption.weight(.semibold))
                            if count > 0 {
                                Text("\(count)")
                                    .font(.caption2.weight(.bold))
                                    .monospacedDigit()
                            }
                        }
                        .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.ink)
                        .frame(maxWidth: .infinity, minHeight: 34)
                        .background(
                            selected ? rsvpTint(option) : VipiDesign.subdued,
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityIdentifier("availability-rsvp-\(slot.id)-\(option.rawValue)")
                }
            }

            if !slot.yesActors.isEmpty || !slot.maybeActors.isEmpty {
                let yesNames = slot.yesActors.map(context.actorName(_:))
                let maybeNames = slot.maybeActors.map(context.actorName(_:))
                VStack(alignment: .leading, spacing: 2) {
                    if !yesNames.isEmpty {
                        Text("Yes: \(yesNames.joined(separator: ", "))")
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    if !maybeNames.isEmpty {
                        Text("Maybe: \(maybeNames.joined(separator: ", "))")
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
            }

            if vm.lockedSlotID == nil {
                Button {
                    lockSlotAsDecision(slot: slot, vm: vm, rawObj: rawObj)
                } label: {
                    Label("Lock as Decision", systemImage: "checkmark.seal")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 34)
                }
                .buttonStyle(.borderedProminent)
                .tint(isBest ? VipiDesign.highlight : VipiDesign.accent)
                .foregroundStyle(VipiDesign.onHighlight)
                .disabled(busy)
                .accessibilityIdentifier("availability-lock-decision-\(slot.id)")
            }
        }
        .padding(12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(
                    highlighted ? VipiDesign.accent : VipiDesign.bubbleBorder, lineWidth: highlighted ? 1.5 : 0.75)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("availability-slot-\(slot.id)")
    }

    private func countFor(_ option: AvailabilityRSVP, in slot: AvailabilitySlot) -> Int {
        switch option {
        case .yes: return slot.yesCount
        case .maybe: return slot.maybeCount
        case .no: return slot.noCount
        }
    }

    private func rsvpTint(_ option: AvailabilityRSVP) -> Color {
        switch option {
        case .yes: return VipiDesign.highlight
        case .maybe: return VipiDesign.accent
        case .no: return VipiDesign.secondary
        }
    }

    private func createAvailability() {
        guard canCreate else { return }
        busy = true
        let newID = UUID()
        let slotInputs = draftSlots.map { draft in
            AvailabilitySlotInput(
                startMs: Int64(draft.startDate.timeIntervalSince1970 * 1000),
                endMs: draft.includeEnd ? Int64(draft.endDate.timeIntervalSince1970 * 1000) : nil,
                label: draft.label
            )
        }
        let payload = AvailabilityCollabCodec.makeCreatePayload(
            availabilityID: newID,
            title: title,
            note: note.isEmpty ? nil : note,
            slots: slotInputs,
            actorID: context.accountID,
            nowMs: context.nowMs
        )
        let fallback = AvailabilityCollabCodec.fallbackCreateText(title: title, slotCount: slotInputs.count)
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(text: fallback, payload: payload, silent: false)
            if ok {
                context.onToast(String(localized: "Time options shared"))
                onCreated?(newID.uuidString.lowercased())
                dismiss()
            }
        }
    }

    private func sendRSVP(slot: AvailabilitySlot, rsvp: AvailabilityRSVP?, rawObj: VipiCollabObject) {
        let patch = AvailabilityCollabCodec.makeRSVPPatch(
            availabilityID: rawObj.id,
            slotID: slot.id,
            rsvp: rsvp,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(
                text: rsvp.map { "Voted \($0.displayName)" } ?? "Cleared RSVP",
                payload: patch,
                silent: true
            )
        }
    }

    private func lockSlotAsDecision(slot: AvailabilitySlot, vm: AvailabilityViewModel, rawObj: VipiCollabObject) {
        guard !busy else { return }
        busy = true
        let nowMs = context.nowMs
        let lockPatch = AvailabilityCollabCodec.makeLockSlotPatch(
            availabilityID: rawObj.id,
            slotID: slot.id,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: nowMs
        )
        let decisionSummary: String = {
            if !slot.label.isEmpty && slot.label.lowercased() != vm.title.lowercased() {
                return "\(vm.title) · \(slot.label)"
            }
            return slot.label.isEmpty ? vm.title : slot.label
        }()
        let decisionPayload = DecisionCollabCodec.makeCreatePayload(
            title: vm.title,
            summary: decisionSummary,
            eventDateMs: slot.startMs,
            sourceMsgID: nil,
            actorID: context.accountID,
            nowMs: nowMs + 1
        )
        let decisionFallback = DecisionCollabCodec.fallbackCreateText(
            summary: decisionSummary,
            eventDateMs: slot.startMs
        )
        Task { @MainActor in
            defer { busy = false }
            let lockedOK = await context.sendCollab(
                text: "Locked time: \(decisionSummary)",
                payload: lockPatch,
                silent: true
            )
            guard lockedOK else { return }
            let decisionOK = await context.sendCollab(
                text: decisionFallback,
                payload: decisionPayload,
                silent: false
            )
            if decisionOK {
                context.onToast(String(localized: "Locked & pinned as decision"))
            }
        }
    }
}
