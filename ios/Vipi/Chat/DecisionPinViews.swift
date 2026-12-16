import SwiftUI
import VipiCore

/// Calm single-line dismissible upcoming Decision strip shown at the top of 1:1 and Group conversations
/// while at least one Decision is active/upcoming (`!archived && (event_date_ms == nil || event_date_ms + 6h >= now)`).
struct DecisionPinStrip: View {
    let decisions: [DecisionViewModel]
    let dismissedIDs: Set<String>
    let onOpen: (DecisionViewModel) -> Void
    let onDismiss: (String) -> Void

    private var visibleDecisions: [DecisionViewModel] {
        decisions.filter { !dismissedIDs.contains($0.decisionID.lowercased()) }
    }

    var body: some View {
        if let primary = visibleDecisions.first {
            HStack(spacing: 8) {
                Button {
                    onOpen(primary)
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "checkmark.seal.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .accessibilityHidden(true)

                        Text(primary.bannerText())
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                            .truncationMode(.tail)

                        if visibleDecisions.count > 1 {
                            Text("+\(visibleDecisions.count - 1)")
                                .font(.caption2.weight(.bold))
                                .monospacedDigit()
                                .foregroundStyle(VipiDesign.secondary)
                                .padding(.horizontal, 5)
                                .padding(.vertical, 1)
                                .background(VipiDesign.subdued, in: Capsule())
                        }

                        Spacer(minLength: 4)

                        Image(systemName: "chevron.forward")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .accessibilityHidden(true)
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("decision-pin-strip-open")

                Button {
                    onDismiss(primary.decisionID)
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Dismiss decision strip")
                .accessibilityIdentifier("decision-pin-strip-dismiss")
            }
            .padding(.leading, 12)
            .padding(.trailing, 6)
            .padding(.vertical, 3)
            .background(.regularMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            .padding(.horizontal, 18)
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("decision-pin-strip")
        }
    }
}

/// Composer sheet opened from `"Pin as Decision"` in the 1:1 & Group message overlay.
struct DecisionPinComposerSheet: View {
    let context: CollabConversationContext
    let prefillSummary: String
    let sourceMsgID: String?

    @Environment(\.dismiss) private var dismiss
    @State private var summary: String
    @State private var hasEventDate = false
    @State private var eventDate = Calendar.current.date(byAdding: .hour, value: 4, to: Date()) ?? Date()
    @State private var busy = false

    init(context: CollabConversationContext, prefillSummary: String, sourceMsgID: String?) {
        self.context = context
        self.prefillSummary = prefillSummary
        self.sourceMsgID = sourceMsgID
        _summary = State(initialValue: prefillSummary)
    }

    private var canPin: Bool {
        !busy && !summary.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Decision summary") {
                    TextField("e.g. Fri Dinner · Osteria @ 7:30 PM", text: $summary, axis: .vertical)
                        .lineLimit(1...3)
                        .accessibilityIdentifier("decision-summary-field")
                }

                Section {
                    Toggle("Add event date & time", isOn: $hasEventDate)
                        .accessibilityIdentifier("decision-date-toggle")
                    if hasEventDate {
                        DatePicker("When", selection: $eventDate, displayedComponents: [.date, .hourAndMinute])
                            .accessibilityIdentifier("decision-date-picker")
                    }
                } footer: {
                    Text(
                        hasEventDate
                            ? String(
                                localized:
                                    "Pins calmly at the top of this chat and automatically hides 6 hours after the event."
                            )
                            : String(localized: "Pins calmly at the top of this chat until someone archives it.")
                    )
                }
            }
            .navigationTitle("Pin as Decision")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Pin") { pinDecision() }
                        .disabled(!canPin)
                        .accessibilityIdentifier("decision-create-submit")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func pinDecision() {
        guard canPin else { return }
        busy = true
        let eventMs: Int64? = hasEventDate ? Int64(eventDate.timeIntervalSince1970 * 1000) : nil
        let payload = DecisionCollabCodec.makeCreatePayload(
            summary: summary,
            eventDateMs: eventMs,
            sourceMsgID: sourceMsgID,
            actorID: context.accountID,
            nowMs: context.nowMs
        )
        let fallback = DecisionCollabCodec.fallbackCreateText(summary: summary, eventDateMs: eventMs)
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(text: fallback, payload: payload, silent: false)
            if ok {
                context.onToast(String(localized: "Decision pinned"))
                dismiss()
            }
        }
    }
}

/// Detail & archive sheet for an existing `kind = "decision"` pin.
struct DecisionDetailSheet: View {
    let context: CollabConversationContext
    let decisionID: String

    @Environment(\.dismiss) private var dismiss
    @State private var busy = false

    private var liveObject: VipiCollabObject? {
        context.loadObject(decisionID)
    }

    private var model: DecisionViewModel? {
        liveObject.flatMap(DecisionCollabCodec.parseState(from:))
    }

    var body: some View {
        NavigationStack {
            Group {
                if let vm = model, let rawObj = liveObject {
                    Form {
                        Section("Pinned decision") {
                            HStack(alignment: .top, spacing: 10) {
                                Image(systemName: "checkmark.seal.fill")
                                    .font(.title3)
                                    .foregroundStyle(VipiDesign.highlight)
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(vm.summary)
                                        .font(.headline)
                                        .foregroundStyle(VipiDesign.ink)
                                    if let eventMs = vm.eventDateMs {
                                        Text(AvailabilityTimeFormatter.projectedSlotText(startMs: eventMs))
                                            .font(.subheadline)
                                            .foregroundStyle(VipiDesign.secondary)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }

                        if let sourceRaw = vm.sourceMsgID, let sourceUUID = UUID(uuidString: sourceRaw),
                            let onJump = context.onJumpToMessage
                        {
                            Section {
                                Button {
                                    dismiss()
                                    onJump(sourceUUID)
                                } label: {
                                    Label("Jump to original message", systemImage: "arrow.uturn.backward")
                                }
                                .accessibilityIdentifier("decision-jump-source")
                            }
                        }

                        if !vm.archived {
                            Section {
                                Button(role: .destructive) {
                                    archiveDecision(vm: vm, rawObj: rawObj)
                                } label: {
                                    Label("Archive decision", systemImage: "archivebox")
                                }
                                .disabled(busy)
                                .accessibilityIdentifier("decision-archive-button")
                            } footer: {
                                Text("Archiving removes this decision pin for everyone in this chat.")
                            }
                        } else {
                            Section {
                                Label("Archived", systemImage: "archivebox.fill")
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                        }
                    }
                } else {
                    ContentUnavailableView(
                        "Decision unavailable",
                        systemImage: "checkmark.seal",
                        description: Text("This decision couldn’t be loaded from encrypted storage.")
                    )
                }
            }
            .navigationTitle("Decision")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func archiveDecision(vm: DecisionViewModel, rawObj: VipiCollabObject) {
        guard !busy else { return }
        busy = true
        let patch = DecisionCollabCodec.makeArchivePatch(
            decisionID: rawObj.id,
            archived: true,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(
                text: "Archived decision: \(vm.summary)",
                payload: patch,
                silent: true
            )
            if ok {
                context.onToast(String(localized: "Decision archived"))
                dismiss()
            }
        }
    }
}
