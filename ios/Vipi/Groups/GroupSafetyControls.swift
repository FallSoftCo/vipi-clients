import SwiftUI

struct GroupMemberBlockTarget: Identifiable, Sendable {
    let id: UUID
    let name: String
}

struct GroupMessageOptionsMenu: View {
    let messageID: UUID
    let senderName: String
    let onReportMessage: () -> Void
    let onReportPerson: () -> Void
    let onBlock: () -> Void

    var body: some View {
        Menu {
            Button("Report message", systemImage: "flag", action: onReportMessage)
            Button("Report person", systemImage: "exclamationmark.bubble", action: onReportPerson)
            Button("Block \(senderName)", systemImage: "nosign", role: .destructive, action: onBlock)
        } label: {
            Image(systemName: "ellipsis")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Message options")
        .accessibilityIdentifier("group-message-options-" + messageID.uuidString.lowercased())
    }
}

struct GroupMemberBlockModifier: ViewModifier {
    let chat: ChatSession
    let groups: GroupsSession
    var isV2: Bool = false
    @Binding var target: GroupMemberBlockTarget?
    @Binding var busy: Bool
    let onBlocked: () -> Void
    @State private var blockError: String?

    func body(content: Content) -> some View {
        content
            .confirmationDialog(
                target.map { String(localized: "Block \($0.name)?") } ?? "",
                isPresented: Binding(get: { target != nil }, set: { if !$0 { target = nil } }),
                titleVisibility: .visible,
                presenting: target
            ) { person in
                Button("Block", role: .destructive) {
                    confirmBlock(person)
                }
                .disabled(busy)
                Button("Cancel", role: .cancel) { target = nil }
            } message: { _ in
                Text(
                    LocalizedStringKey(
                        isV2
                            ? "Their messages will be hidden in this group without forcing you to leave. You can manage blocked people in Settings."
                            : "Messages between you will stop and you will leave groups you share with them. You can manage blocked people in Settings."
                    )
                )
            }
            .alert(
                "Couldn’t block person",
                isPresented: Binding(get: { blockError != nil }, set: { if !$0 { blockError = nil } })
            ) {
                Button("OK", role: .cancel) { blockError = nil }
            } message: {
                Text(blockError ?? "")
            }
    }

    private func confirmBlock(_ person: GroupMemberBlockTarget) {
        guard !busy else { return }
        target = nil
        busy = true
        Task {
            defer { busy = false }
            do {
                try await chat.setBlocked(true, peer: person.id)
                await groups.refresh()
                if !isV2 {
                    onBlocked()
                }
            } catch is CancellationError {} catch {
                blockError = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
}
