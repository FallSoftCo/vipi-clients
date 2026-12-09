import SwiftUI

struct MessageRequestsBanner: View {
    let chat: ChatSession
    let requests: [ChatThread]
    let action: () -> Void

    private var senderSummary: String {
        let shown = requests.prefix(2).map { thread -> String in
            let name = chat.name(thread.peer)
            if let handle = chat.contacts[thread.peer]?.username, !handle.isEmpty {
                return "\(name) (@\(handle))"
            }
            return name
        }
        let extra = requests.count - shown.count
        let joined = shown.joined(separator: ", ")
        return extra > 0 ? "\(joined) +\(extra)" : joined
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: "tray.and.arrow.down.fill")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 42, height: 42)
                    .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 8) {
                        Text("Message requests")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        Text(requests.count.formatted())
                            .font(.caption.weight(.semibold))
                            .monospacedDigit()
                            .foregroundStyle(VipiDesign.onHighlight)
                            .padding(.horizontal, 7)
                            .frame(minWidth: 22, minHeight: 22)
                            .background(VipiDesign.highlight, in: Capsule())
                            .fixedSize()
                            .accessibilityIdentifier("message-requests-count")
                    }
                    if !senderSummary.isEmpty {
                        Text(verbatim: senderSummary)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                Image(systemName: "chevron.forward")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityHidden(true)
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("message-requests-banner")
    }
}

struct MessageRequestsSheet: View {
    let chat: ChatSession
    let requests: [ChatThread]
    let onSelect: (UUID) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(requests) { thread in
                        Button {
                            dismiss()
                            onSelect(thread.peer)
                        } label: {
                            MessageRequestSheetRow(chat: chat, thread: thread)
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("message-request-row-" + thread.peer.uuidString.lowercased())
                    }
                } header: {
                    Text(
                        "People who aren’t in your contacts. They won’t know you’ve seen their messages until you accept."
                    )
                    .font(.footnote)
                    .textCase(nil)
                    .foregroundStyle(VipiDesign.secondary)
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .navigationTitle("Message requests")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

private struct MessageRequestSheetRow: View {
    let chat: ChatSession
    let thread: ChatThread
    @Environment(\.dynamicTypeSize) private var typeSize

    private var previewText: String {
        guard let latest = thread.latest else { return String(localized: "New message request") }
        if let kind = latest.attachments.first?.kind {
            switch kind {
            case .photo: return String(localized: "Photo")
            case .video: return String(localized: "Video")
            case .voice: return String(localized: "Voice message")
            case .file: return String(localized: "Attachment")
            }
        }
        return latest.text
    }

    private var dateText: String? {
        guard let ms = thread.latest?.createdAt else { return nil }
        let date = Date(timeIntervalSince1970: Double(ms) / 1000)
        if Calendar.current.isDateInToday(date) {
            return date.formatted(date: .omitted, time: .shortened)
        }
        return date.formatted(.dateTime.month(.abbreviated).day())
    }

    var body: some View {
        let name = chat.name(thread.peer)
        let handle = chat.contacts[thread.peer]?.username
        HStack(spacing: 12) {
            ContactAvatar(peer: thread.peer, name: name, size: 44, jpeg: nil)
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(verbatim: name)
                        .font(.body.weight(thread.unread > 0 ? .semibold : .medium))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(typeSize.isAccessibilitySize ? 2 : 1)
                        .layoutPriority(1)
                    Spacer(minLength: 0)
                    if !typeSize.isAccessibilitySize, let dateText {
                        Text(dateText)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                            .fixedSize()
                    }
                }
                if typeSize.isAccessibilitySize, let dateText {
                    Text(dateText)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                }
                if let handle, !handle.isEmpty {
                    Text(verbatim: "@" + handle)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.highlight)
                        .lineLimit(1)
                }
                HStack(spacing: 8) {
                    Text(verbatim: previewText)
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(typeSize.isAccessibilitySize ? 2 : 1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if thread.unread > 0 {
                        Text(thread.unread.formatted())
                            .font(.caption2.weight(.semibold))
                            .monospacedDigit()
                            .foregroundStyle(VipiDesign.onHighlight)
                            .padding(.horizontal, 6)
                            .frame(minWidth: 20, minHeight: 20)
                            .background(VipiDesign.highlight, in: Capsule())
                            .fixedSize()
                            .accessibilityLabel(String(localized: "\(thread.unread) unread messages"))
                    }
                }
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
    }
}

struct MessageRequestInfoBanner: View {
    let name: String
    let username: String?

    private var bannerText: String {
        if let username, !username.isEmpty {
            return String(
                localized:
                    "\(name) (@\(username)) wants to message you. They won’t know you’ve seen this until you accept.")
        }
        return String(
            localized: "\(name) wants to message you. They won’t know you’ve seen this until you accept.")
    }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "hand.raised.fill")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.highlight)
                .padding(.top, 2)
                .accessibilityHidden(true)
            Text(bannerText)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .accessibilityIdentifier("message-request-info-banner")
    }
}

struct MessageRequestMediaPlaceholder: View {
    let kind: AttachmentKind
    var onAccept: (() -> Void)? = nil

    private var iconName: String {
        switch kind {
        case .photo: "eye.slash"
        case .video: "video.slash"
        case .voice: "waveform"
        case .file: "doc"
        }
    }

    private var titleText: LocalizedStringKey {
        switch kind {
        case .photo: "Photo hidden until you accept"
        case .video: "Video hidden until you accept"
        case .voice: "Voice message hidden until you accept"
        case .file: "Attachment hidden until you accept"
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Image(systemName: iconName)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityHidden(true)
                Text(titleText)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let onAccept {
                Button(action: onAccept) {
                    Text("Accept to view")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 12))
        .accessibilityIdentifier("message-request-media-hidden-" + kind.rawValue)
    }
}

struct MessageRequestDecisionBar: View {
    let busy: Bool
    let onAccept: () -> Void
    let onDelete: () -> Void
    let onBlock: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    private var blockButton: some View {
        Button(role: .destructive, action: onBlock) {
            Text("Block")
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(.bordered)
        .disabled(busy)
        .accessibilityIdentifier("message-request-block")
    }

    private var deleteButton: some View {
        Button(action: onDelete) {
            Text("Delete")
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(.bordered)
        .disabled(busy)
        .accessibilityIdentifier("message-request-delete")
    }

    private var acceptButton: some View {
        Button(action: onAccept) {
            Text("Accept")
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(.borderedProminent)
        .foregroundStyle(VipiDesign.onHighlight)
        .disabled(busy)
        .accessibilityIdentifier("message-request-accept")
    }

    private var stackedButtons: some View {
        VStack(spacing: 8) {
            acceptButton
            deleteButton
            blockButton
        }
    }

    var body: some View {
        VStack(spacing: 10) {
            Text("Accept to reply and reveal media. Deleting won’t notify them.")
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            if typeSize >= .xxLarge {
                stackedButtons
            } else {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        blockButton
                        deleteButton
                        acceptButton
                    }
                    stackedButtons
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .accessibilityIdentifier("message-request-decision-bar")
    }
}

struct BlockMessageRequestSheet: View {
    let chat: ChatSession
    let peer: UUID
    let reportableMessage: ChatItem?
    let onBlocked: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var alsoReport = false
    @State private var reason = HumanReportReason.spam
    @State private var busy = false
    @State private var notice: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(
                        "They won’t be able to message you again, and this request will be deleted from your device."
                    )
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                }
                if let reportableMessage {
                    Section {
                        Toggle("Also report this message", isOn: $alsoReport)
                            .disabled(busy)
                            .accessibilityIdentifier("message-request-block-report-toggle")
                        if alsoReport {
                            Picker("Reason", selection: $reason) {
                                ForEach(HumanReportReason.allCases) { item in
                                    Text(LocalizedStringKey(item.title)).tag(item)
                                }
                            }
                            .disabled(busy)
                            Text(
                                "Send only the selected message, the account identifiers and your reason to Fallible Software, Co. (FallSoft) for review."
                            )
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                            Text(verbatim: reportableMessage.text)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.ink)
                                .lineLimit(3)
                        }
                    }
                }
                if let notice {
                    Section {
                        Text(notice).foregroundStyle(VipiDesign.destructive)
                    }
                }
                Section {
                    Button(role: .destructive) {
                        submit()
                    } label: {
                        HStack {
                            Spacer()
                            if busy {
                                ProgressView()
                            } else {
                                Text(
                                    LocalizedStringKey(
                                        alsoReport && reportableMessage != nil ? "Block & report" : "Block")
                                )
                                .fontWeight(.semibold)
                            }
                            Spacer()
                        }
                        .frame(minHeight: 44)
                    }
                    .disabled(busy)
                    .accessibilityIdentifier("message-request-confirm-block")
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .navigationTitle("Block \(chat.name(peer))?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }.disabled(busy)
                }
            }
            .interactiveDismissDisabled(busy)
        }
    }

    private func submit() {
        guard !busy else { return }
        busy = true
        notice = nil
        Task {
            defer { busy = false }
            do {
                try await chat.blockAndDeleteMessageRequest(
                    peer,
                    reportMessage: alsoReport ? reportableMessage : nil,
                    reportReason: alsoReport ? reason : nil)
                onBlocked()
                dismiss()
            } catch is CancellationError {
                return
            } catch {
                notice = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
}
