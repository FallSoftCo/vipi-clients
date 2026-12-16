import SwiftUI
import VipiCore

/// Create or interactively update a live CRDT Shared Checklist or `"Who's bringing what?"` Claim List
/// (`kind = "checklist"`) backed offline-first by `VipiCollabStore`.
struct SharedChecklistSheet: View {
    let context: CollabConversationContext
    let checklistID: String?
    var onCreated: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss

    // Create-mode state
    @State private var claimable = false
    @State private var title = ""
    @State private var draftItems: [String] = []
    @State private var newItemText = ""
    @State private var busy = false
    @State private var pendingDeleteItem: ChecklistItem?

    private var liveObject: VipiCollabObject? {
        guard let checklistID else { return nil }
        return context.loadObject(checklistID)
    }

    private var model: ChecklistViewModel? {
        liveObject.flatMap(ChecklistCollabCodec.parseState(from:))
    }

    private var selfKey: String {
        context.accountID.uuidString.lowercased()
    }

    var body: some View {
        NavigationStack {
            Group {
                if checklistID != nil {
                    if let vm = model, let rawObj = liveObject {
                        liveDetailBody(vm: vm, rawObj: rawObj)
                    } else {
                        ContentUnavailableView(
                            "List unavailable",
                            systemImage: "checklist",
                            description: Text("This shared list couldn’t be loaded from encrypted storage.")
                        )
                    }
                } else {
                    createBody
                }
            }
            .navigationTitle(
                checklistID == nil
                    ? String(localized: "Shared list")
                    : (model?.title ?? String(localized: "Shared list"))
            )
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(checklistID == nil ? "Cancel" : "Done") { dismiss() }
                        .accessibilityIdentifier("checklist-sheet-close")
                }
                if checklistID == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Create") { createChecklist() }
                            .disabled(busy || !canCreate)
                            .accessibilityIdentifier("checklist-create-submit")
                    }
                }
            }
        }
        .presentationDetents([.large])
    }

    private var canCreate: Bool {
        let hasTitle = !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let hasItems =
            !draftItems.isEmpty || !newItemText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        return hasTitle || hasItems
    }

    private var createBody: some View {
        Form {
            Section("List type") {
                Picker("Mode", selection: $claimable) {
                    Text("Checklist").tag(false)
                    Text("Who’s bringing what?").tag(true)
                }
                .pickerStyle(.segmented)
                .accessibilityIdentifier("checklist-claimable-picker")

                TextField(
                    claimable
                        ? String(localized: "Title (e.g. Saturday picnic)")
                        : String(localized: "Title (e.g. Weekend packing)"),
                    text: $title
                )
                .accessibilityIdentifier("checklist-title-field")
            }

            Section("Items") {
                HStack(spacing: 8) {
                    TextField("Add an item…", text: $newItemText)
                        .submitLabel(.done)
                        .onSubmit { appendDraftItem() }
                        .accessibilityIdentifier("checklist-draft-item-field")
                    Button {
                        appendDraftItem()
                    } label: {
                        Image(systemName: "plus.circle.fill")
                            .font(.title3)
                            .foregroundStyle(VipiDesign.highlight)
                    }
                    .buttonStyle(.plain)
                    .disabled(newItemText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    .accessibilityLabel("Add item")
                }

                ForEach(Array(draftItems.enumerated()), id: \.offset) { index, text in
                    HStack {
                        Text(text)
                            .font(.subheadline)
                        Spacer()
                        Button {
                            draftItems.remove(at: index)
                        } label: {
                            Image(systemName: "minus.circle")
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Remove \(text)")
                    }
                }
            }

            Section {
                Label(
                    claimable
                        ? String(localized: "Everyone can tap “I’ll bring this” without overwriting each other.")
                        : String(localized: "Check off items together offline-first; changes merge automatically."),
                    systemImage: "lock.shield"
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
            }
        }
    }

    private func liveDetailBody(vm: ChecklistViewModel, rawObj: VipiCollabObject) -> some View {
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text(vm.claimable ? "Who’s bringing what?" : "Checklist")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                    Spacer()
                    Text(vm.progressSummary)
                        .font(.caption.weight(.semibold))
                        .monospacedDigit()
                        .foregroundStyle(VipiDesign.secondary)
                }
                ProgressView(value: vm.progressFraction)
                    .tint(VipiDesign.highlight)

                HStack(spacing: 8) {
                    TextField("Add an item…", text: $newItemText)
                        .textFieldStyle(.plain)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 40)
                        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                        )
                        .submitLabel(.done)
                        .onSubmit { addLiveItem(in: rawObj) }
                        .accessibilityIdentifier("checklist-live-add-field")

                    Button {
                        addLiveItem(in: rawObj)
                    } label: {
                        Image(systemName: "plus.circle.fill")
                            .font(.title2)
                            .foregroundStyle(VipiDesign.highlight)
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(newItemText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    .accessibilityLabel("Add item")
                    .accessibilityIdentifier("checklist-live-add-button")
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)

            Divider().overlay(VipiDesign.separator)

            ScrollView {
                LazyVStack(spacing: 8) {
                    if vm.items.isEmpty {
                        VStack(spacing: 8) {
                            Image(systemName: "checklist")
                                .font(.title2)
                                .foregroundStyle(VipiDesign.secondary)
                            Text("No items yet")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                            Text("Add the first item above.")
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .padding(.vertical, 44)
                        .frame(maxWidth: .infinity)
                    } else {
                        ForEach(vm.items) { item in
                            checklistRow(item: item, claimable: vm.claimable, rawObj: rawObj)
                        }
                    }
                }
                .padding(16)
            }
            .background(VipiDesign.canvas)
        }
        .background(VipiDesign.canvas)
        .alert(
            "Remove item?",
            isPresented: Binding(
                get: { pendingDeleteItem != nil },
                set: { if !$0 { pendingDeleteItem = nil } }
            ),
            presenting: pendingDeleteItem
        ) { item in
            Button("Remove", role: .destructive) {
                deleteItem(item: item, in: rawObj)
                pendingDeleteItem = nil
            }
            Button("Cancel", role: .cancel) { pendingDeleteItem = nil }
        } message: { item in
            Text("Remove “\(item.text)” from this shared list?")
        }
    }

    private func checklistRow(item: ChecklistItem, claimable: Bool, rawObj: VipiCollabObject) -> some View {
        let claimedByMe = item.isClaimed(by: selfKey)

        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 6) {
                Button {
                    toggleDone(item: item, in: rawObj)
                } label: {
                    Image(systemName: item.done ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(item.done ? VipiDesign.highlight : VipiDesign.secondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(item.done ? "Mark not done" : "Mark done")
                .accessibilityIdentifier("checklist-toggle-done-\(item.id)")

                Text(item.text)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(item.done ? VipiDesign.secondary : VipiDesign.ink)
                    .strikethrough(item.done, color: VipiDesign.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)

                Button {
                    pendingDeleteItem = item
                } label: {
                    Image(systemName: "trash")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Remove \(item.text)")
                .accessibilityIdentifier("checklist-delete-\(item.id)")
            }

            if claimable {
                HStack(spacing: 8) {
                    Button {
                        toggleClaim(item: item, currentlyClaimed: claimedByMe, in: rawObj)
                    } label: {
                        Label(
                            claimedByMe ? "You’re bringing" : "I’ll bring this",
                            systemImage: claimedByMe ? "hand.raised.fill" : "hand.raised"
                        )
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(claimedByMe ? VipiDesign.onHighlight : VipiDesign.ink)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(claimedByMe ? VipiDesign.accent : VipiDesign.subdued, in: Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityIdentifier("checklist-claim-\(item.id)")

                    if !item.claimedBy.isEmpty {
                        let names = item.claimedBy.map(context.actorName(_:)).joined(separator: ", ")
                        Text(names)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .padding(.leading, 40)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("checklist-row-\(item.id)")
    }

    private func appendDraftItem() {
        let trimmed = newItemText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        draftItems.append(trimmed)
        newItemText = ""
    }

    private func createChecklist() {
        guard !busy, canCreate else { return }
        busy = true
        var finalItems = draftItems
        let pending = newItemText.trimmingCharacters(in: .whitespacesAndNewlines)
        if !pending.isEmpty {
            finalItems.append(pending)
        }
        let newID = UUID()
        let payload = ChecklistCollabCodec.makeCreatePayload(
            checklistID: newID,
            title: title,
            claimable: claimable,
            items: finalItems,
            actorID: context.accountID,
            nowMs: context.nowMs
        )
        let fallback = ChecklistCollabCodec.fallbackCreateText(
            title: title,
            claimable: claimable,
            itemCount: finalItems.count
        )
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(text: fallback, payload: payload, silent: false)
            if ok {
                context.onToast(String(localized: "Shared list created"))
                onCreated?(newID.uuidString.lowercased())
                dismiss()
            }
        }
    }

    private func addLiveItem(in rawObj: VipiCollabObject) {
        let trimmed = newItemText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        newItemText = ""
        let patch = ChecklistCollabCodec.makeAddItemPatch(
            checklistID: rawObj.id,
            text: trimmed,
            existingItems: rawObj.items,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(text: "Added \(trimmed) to list", payload: patch, silent: true)
        }
    }

    private func toggleDone(item: ChecklistItem, in rawObj: VipiCollabObject) {
        guard let rawItem = rawObj.items[item.id] else { return }
        let patch = ChecklistCollabCodec.makeToggleDonePatch(
            checklistID: rawObj.id,
            itemID: item.id,
            existingItem: rawItem,
            done: !item.done,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(
                text: item.done ? "Unchecked \(item.text)" : "Checked off \(item.text)",
                payload: patch,
                silent: true
            )
        }
    }

    private func toggleClaim(item: ChecklistItem, currentlyClaimed: Bool, in rawObj: VipiCollabObject) {
        let patch = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: rawObj.id,
            itemID: item.id,
            claimed: !currentlyClaimed,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(
                text: currentlyClaimed ? "Unclaimed \(item.text)" : "Claimed \(item.text)",
                payload: patch,
                silent: true
            )
        }
    }

    private func deleteItem(item: ChecklistItem, in rawObj: VipiCollabObject) {
        guard let rawItem = rawObj.items[item.id] else { return }
        let patch = ChecklistCollabCodec.makeDeleteItemPatch(
            checklistID: rawObj.id,
            itemID: item.id,
            existingItem: rawItem,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(text: "Removed \(item.text) from list", payload: patch, silent: true)
        }
    }
}
