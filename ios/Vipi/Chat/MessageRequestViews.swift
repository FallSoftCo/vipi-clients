import SwiftUI
import VipiCore

struct MessageRequestsBanner: View {
    let chat: ChatSession
    let requests: [ChatThread]
    let action: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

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
                    .font(.headline)
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 46, height: 46)
                    .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 3) {
                    Text("Message requests")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(typeSize.isAccessibilitySize ? 2 : 1)
                    if !senderSummary.isEmpty {
                        Text(verbatim: senderSummary)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                HStack(spacing: 6) {
                    InboxUnreadBadge(count: requests.count, font: .caption.weight(.bold))
                        .accessibilityIdentifier("message-requests-count")
                    Image(systemName: "chevron.forward")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .accessibilityHidden(true)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle(scale: 0.98))
        .accessibilityIdentifier("message-requests-banner")
    }
}

/// Filter modes for the Message Requests triage sheet.
enum MessageRequestFilter: String, Equatable, Hashable, Sendable {
    case all
    case noAccount

    var id: String { rawValue }
}

/// Pure filtering helpers for `MessageRequestsSheet` (safe to unit-test without SwiftUI).
enum MessageRequestTriage {
    @MainActor
    static func hasNoAccountRequests(_ requests: [ChatThread], chat: ChatSession) -> Bool {
        requests.contains { chat.isGuestPeer($0.peer) }
    }

    @MainActor
    static func filter(
        requests: [ChatThread],
        query: String,
        mode: MessageRequestFilter,
        chat: ChatSession
    ) -> [ChatThread] {
        let base: [ChatThread]
        switch mode {
        case .all:
            base = requests
        case .noAccount:
            base = requests.filter { chat.isGuestPeer($0.peer) }
        }
        let tokens = BilingualSearchMatcher.tokens(in: query)
        guard !tokens.isEmpty else { return base }
        return base.filter { thread in
            let fields = [
                chat.name(thread.peer),
                chat.contacts[thread.peer]?.username ?? "",
                thread.latest?.text ?? ""
            ]
            return BilingualSearchMatcher.matchesAcrossFields(query: query, fields: fields)
        }
    }
}

struct MessageRequestsSheet: View {
    let chat: ChatSession
    let requests: [ChatThread]
    let onSelect: (UUID) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var searchQuery = ""
    @State private var filterMode: MessageRequestFilter = .all
    @State private var selectionMode = false
    @State private var selectedIDs: Set<UUID> = []
    @State private var bulkBusy = false
    @State private var bulkError: String?
    @State private var showDeleteConfirm = false
    @State private var showBlockDeleteConfirm = false

    private var hasNoAccount: Bool {
        MessageRequestTriage.hasNoAccountRequests(requests, chat: chat)
    }

    private var filteredRequests: [ChatThread] {
        MessageRequestTriage.filter(
            requests: requests,
            query: searchQuery,
            mode: hasNoAccount ? filterMode : .all,
            chat: chat
        )
    }

    private var visiblePeers: [UUID] { filteredRequests.map(\.peer) }
    private var allVisibleSelected: Bool {
        BulkSelectionHelper.allSelected(visible: visiblePeers, selected: selectedIDs)
    }
    private var selectedPeers: [UUID] {
        filteredRequests.map(\.peer).filter { selectedIDs.contains($0) }
    }

    var body: some View {
        let visible = filteredRequests
        let selectedCount = selectedPeers.count
        NavigationStack {
            List {
                if bulkBusy {
                    Section {
                        HStack(spacing: 10) {
                            ProgressView()
                            Text("Updating requests…")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityIdentifier("requests-bulk-progress")
                    }
                }
                if let bulkError {
                    Section {
                        HStack(alignment: .top, spacing: 10) {
                            Text(bulkError)
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.destructiveText)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 8)
                            Button("Dismiss") { self.bulkError = nil }
                                .font(.subheadline.weight(.semibold))
                                .frame(minHeight: 44)
                        }
                        .accessibilityIdentifier("requests-bulk-error")
                    }
                }
                if hasNoAccount || selectionMode {
                    Section {
                        HStack(spacing: 8) {
                            if hasNoAccount {
                                requestFilterChips
                            } else {
                                Spacer(minLength: 0)
                            }
                            if selectionMode {
                                Button(allVisibleSelected ? "Deselect all" : "Select all") {
                                    selectedIDs = BulkSelectionHelper.toggledSelection(
                                        visible: visiblePeers, selected: selectedIDs)
                                }
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.highlight)
                                .fixedSize(horizontal: true, vertical: false)
                                .frame(minHeight: 44)
                                .disabled(bulkBusy || visible.isEmpty)
                                .accessibilityIdentifier("requests-select-all-toggle")
                            }
                        }
                        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                        .listRowBackground(Color.clear)
                    }
                }
                Section {
                    if visible.isEmpty {
                        ContentUnavailableView {
                            Label("No matching requests", systemImage: "magnifyingglass")
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 24)
                        .accessibilityIdentifier("requests-search-empty")
                    } else {
                        ForEach(visible) { thread in
                            requestRowButton(thread)
                        }
                    }
                } header: {
                    Text(
                        "Open a request to see who’s messaging you. They won’t know you’ve seen it until you accept."
                    )
                    .font(.footnote)
                    .textCase(nil)
                    .multilineTextAlignment(.center)
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, 6)
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .searchable(
                text: $searchQuery,
                placement: .navigationBarDrawer(displayMode: .always),
                prompt: Text("Search requests")
            )
            .navigationTitle("Message requests")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if !selectionMode {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Done") { dismiss() }
                            .disabled(bulkBusy)
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(selectionMode ? "Done" : "Select") {
                        if selectionMode { selectedIDs.removeAll() }
                        selectionMode.toggle()
                    }
                    .disabled(bulkBusy || (requests.isEmpty && !selectionMode))
                    .accessibilityIdentifier("requests-select-toggle")
                }
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if selectionMode {
                    MessageRequestBulkActionBar(
                        selectedCount: selectedCount,
                        busy: bulkBusy,
                        largeType: typeSize >= .xxLarge,
                        onAccept: { runBulkAccept(selectedPeers) },
                        onDelete: { showDeleteConfirm = selectedCount > 0 },
                        onBlockDelete: { showBlockDeleteConfirm = selectedCount > 0 }
                    )
                }
            }
            .confirmationDialog(
                String(localized: "Delete \(selectedCount) requests?"),
                isPresented: $showDeleteConfirm,
                titleVisibility: .visible
            ) {
                Button(String(localized: "Delete (\(selectedCount))"), role: .destructive) {
                    runBulkDelete(selectedPeers)
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("This deletes selected message requests from this device.")
            }
            .confirmationDialog(
                String(localized: "Block & delete \(selectedCount) requests?"),
                isPresented: $showBlockDeleteConfirm,
                titleVisibility: .visible
            ) {
                Button(String(localized: "Block & Delete (\(selectedCount))"), role: .destructive) {
                    runBulkBlockDelete(selectedPeers)
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(
                    "Selected people won’t be able to message you again and their requests will be deleted. To report a specific message with evidence, open a request."
                )
            }
            .onChange(of: hasNoAccount) { _, available in
                if !available && filterMode == .noAccount {
                    filterMode = .all
                }
            }
            .onChange(of: visiblePeers) { _, ids in
                selectedIDs.formIntersection(Set(ids))
                if requests.isEmpty { selectionMode = false }
            }
            .interactiveDismissDisabled(bulkBusy)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private var requestFilterChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                requestChip(mode: .all, icon: nil, title: "All")
                requestChip(mode: .noAccount, icon: "person.crop.circle.dashed", title: "No account")
            }
            .padding(.vertical, 2)
        }
    }

    private func requestChip(
        mode: MessageRequestFilter,
        icon: String?,
        title: LocalizedStringKey
    ) -> some View {
        let selected = filterMode == mode
        return Button {
            filterMode = mode
        } label: {
            HStack(spacing: 5) {
                if let icon {
                    Image(systemName: icon)
                        .font(.caption.weight(.medium))
                        .accessibilityHidden(true)
                }
                Text(title)
                    .font(.subheadline.weight(selected ? .semibold : .medium))
            }
            .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.ink)
            .padding(.horizontal, 14)
            .padding(.vertical, 7)
            .frame(minHeight: 36)
            .background(selected ? VipiDesign.highlight : VipiDesign.surface, in: Capsule())
            .overlay {
                Capsule()
                    .strokeBorder(
                        selected ? Color.clear : VipiPalette.color(.outline).opacity(0.45),
                        lineWidth: 1
                    )
            }
            .fixedSize(horizontal: true, vertical: false)
            .frame(minHeight: 44)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
        .accessibilityIdentifier("requests-filter-\(mode.rawValue)")
    }

    private func requestRowButton(_ thread: ChatThread) -> some View {
        let isSelected = selectedIDs.contains(thread.peer)
        return Button {
            if selectionMode {
                if !selectedIDs.insert(thread.peer).inserted {
                    selectedIDs.remove(thread.peer)
                }
            } else {
                dismiss()
                onSelect(thread.peer)
            }
        } label: {
            HStack(spacing: 12) {
                if selectionMode {
                    Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(isSelected ? VipiDesign.highlight : VipiDesign.secondary)
                        .frame(width: 24, height: 44)
                        .accessibilityHidden(true)
                }
                MessageRequestSheetRow(chat: chat, thread: thread)
            }
        }
        .buttonStyle(.plain)
        .disabled(bulkBusy)
        .accessibilityAddTraits(selectionMode && isSelected ? [.isSelected] : [])
        .accessibilityIdentifier("message-request-row-" + thread.peer.uuidString.lowercased())
    }

    private func runBulkAccept(_ peers: [UUID]) {
        guard !bulkBusy, !peers.isEmpty else { return }
        bulkBusy = true
        bulkError = nil
        Task {
            defer { bulkBusy = false }
            do {
                try await chat.acceptMessageRequestsBatch(peers)
                selectedIDs.removeAll()
                selectionMode = false
            } catch is CancellationError {
                return
            } catch {
                bulkError = ChatSession.explanation(error)
            }
        }
    }

    private func runBulkDelete(_ peers: [UUID]) {
        guard !bulkBusy, !peers.isEmpty else { return }
        bulkBusy = true
        bulkError = nil
        Task {
            defer { bulkBusy = false }
            do {
                try await chat.deleteConversationsBatchAsync(peers)
                selectedIDs.removeAll()
                selectionMode = false
            } catch is CancellationError {
                return
            } catch {
                bulkError = ChatSession.explanation(error)
            }
        }
    }

    private func runBulkBlockDelete(_ peers: [UUID]) {
        guard !bulkBusy, !peers.isEmpty else { return }
        bulkBusy = true
        bulkError = nil
        Task {
            defer { bulkBusy = false }
            do {
                _ = try await chat.blockPeersBatch(peers, deleteLocalChats: true)
                selectedIDs.removeAll()
                selectionMode = false
            } catch is CancellationError {
                return
            } catch {
                bulkError = ChatSession.explanation(error)
            }
        }
    }
}

/// Legible enabled/disabled palette tokens for `MessageRequestBulkActionBar` (avoids container opacity dimming).
enum MessageRequestBulkActionStyle {
    static func acceptBackgroundUI(enabled: Bool) -> UIColor {
        VipiPalette.uiColor(enabled ? .action : .subdued)
    }
    static func acceptForegroundUI(enabled: Bool) -> UIColor {
        VipiPalette.uiColor(enabled ? .onAction : .secondary)
    }
    static func destructiveBackgroundUI() -> UIColor {
        VipiPalette.uiColor(.surface)
    }
    static func destructiveDisabledForegroundUI() -> UIColor {
        VipiPalette.uiColor(.secondary)
    }
    static func acceptBackground(enabled: Bool) -> Color {
        Color(uiColor: acceptBackgroundUI(enabled: enabled))
    }
    static func acceptForeground(enabled: Bool) -> Color {
        Color(uiColor: acceptForegroundUI(enabled: enabled))
    }
    static func destructiveForeground(enabled: Bool) -> Color {
        enabled ? VipiDesign.destructiveText : Color(uiColor: destructiveDisabledForegroundUI())
    }
}

private struct MessageRequestBulkActionBar: View {
    let selectedCount: Int
    let busy: Bool
    let largeType: Bool
    let onAccept: () -> Void
    let onDelete: () -> Void
    let onBlockDelete: () -> Void

    private var enabled: Bool { selectedCount > 0 && !busy }

    var body: some View {
        Group {
            if largeType {
                ScrollView(.horizontal, showsIndicators: false) {
                    buttonsRow(flexible: false)
                }
            } else {
                ViewThatFits(in: .horizontal) {
                    buttonsRow(flexible: true)
                    ScrollView(.horizontal, showsIndicators: false) {
                        buttonsRow(flexible: false)
                    }
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.regularMaterial)
        .overlay(alignment: .top) { Divider() }
        .disabled(!enabled)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("requests-bulk-action-bar")
    }

    private func buttonsRow(flexible: Bool) -> some View {
        HStack(spacing: 8) {
            actionButton(
                title: selectedCount > 0
                    ? String(localized: "Accept (\(selectedCount))")
                    : String(localized: "Accept"),
                background: MessageRequestBulkActionStyle.acceptBackground(enabled: enabled),
                foreground: MessageRequestBulkActionStyle.acceptForeground(enabled: enabled),
                flexible: flexible,
                action: onAccept
            )
            .accessibilityIdentifier("requests-bulk-accept")
            actionButton(
                title: selectedCount > 0
                    ? String(localized: "Delete (\(selectedCount))")
                    : String(localized: "Delete"),
                background: VipiDesign.surface,
                foreground: MessageRequestBulkActionStyle.destructiveForeground(enabled: enabled),
                flexible: flexible,
                action: onDelete
            )
            .accessibilityIdentifier("requests-bulk-delete")
            actionButton(
                title: selectedCount > 0
                    ? String(localized: "Block & Delete (\(selectedCount))")
                    : String(localized: "Block & Delete"),
                background: VipiDesign.surface,
                foreground: MessageRequestBulkActionStyle.destructiveForeground(enabled: enabled),
                flexible: flexible,
                action: onBlockDelete
            )
            .accessibilityIdentifier("requests-bulk-block-delete")
        }
    }

    private func actionButton(
        title: String,
        background: Color,
        foreground: Color,
        flexible: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(verbatim: title)
                .font(.subheadline.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .foregroundStyle(foreground)
                .padding(.horizontal, 12)
                .frame(maxWidth: flexible ? .infinity : nil, minHeight: 44)
                .background(background, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    if background == VipiDesign.surface {
                        RoundedRectangle(cornerRadius: 12)
                            .strokeBorder(
                                VipiPalette.color(.outline).opacity(enabled ? 0.45 : 0.30),
                                lineWidth: 1
                            )
                    }
                }
                .fixedSize(horizontal: !flexible, vertical: false)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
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
            ContactAvatar(peer: thread.peer, name: name, size: 46, jpeg: nil)
            VStack(alignment: .leading, spacing: 3) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    HStack(alignment: .center, spacing: 4) {
                        Text(verbatim: name)
                            .font(.body.weight(thread.unread > 0 ? .semibold : .medium))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(typeSize.isAccessibilitySize ? 2 : 1)
                            .layoutPriority(1)
                        if chat.isGuestPeer(thread.peer) {
                            NoAccountPeerIcon()
                        }
                    }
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
                        InboxUnreadBadge(
                            count: thread.unread,
                            font: .caption2.weight(.semibold),
                            horizontalPadding: 6,
                            minSize: 20,
                            accessibilityLabelText: String(localized: "\(thread.unread) unread messages")
                        )
                        .vipiBadgePopTransition()
                    }
                }
                .vipiBadgePopAnimation(visible: thread.unread > 0, value: thread.unread)
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
    }
}

struct MessageRequestInfoBanner: View {
    let peer: UUID
    let name: String
    let username: String?
    var sharedGroups: [String] = []

    private var trustContext: String {
        switch sharedGroups.count {
        case 0:
            return String(localized: "No groups in common · Review requests carefully.")
        case 1:
            return String(localized: "1 group in common · \(sharedGroups[0])")
        default:
            return String(localized: "\(sharedGroups.count) groups in common")
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            ContactAvatar(peer: peer, name: name, size: 76, jpeg: nil)
                .padding(.bottom, 14)
            Text(verbatim: name)
                .font(.title2.weight(.bold))
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
                .lineLimit(2)
            if let username, !username.isEmpty {
                Text(verbatim: "@" + username)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(.primary.opacity(0.06), in: Capsule())
                    .padding(.top, 6)
            }
            Text(trustContext)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: 320)
                .padding(.top, 10)
            Divider()
                .padding(.top, 18)
                .padding(.bottom, 10)
            Text("New messages")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .padding(.bottom, 4)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 12)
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
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Image(systemName: iconName)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(width: 36, height: 36)
                    .background(.primary.opacity(0.06), in: Circle())
                    .accessibilityHidden(true)
                Text(titleText)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(12)
            if let onAccept {
                Divider()
                Button(action: onAccept) {
                    Text("Accept to view")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .accessibilityIdentifier("message-request-media-hidden-" + kind.rawValue)
    }
}

struct MessageRequestDecisionBar: View {
    let name: String
    let busy: Bool
    let onAccept: () -> Void
    let onDelete: () -> Void
    let onBlock: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    private var styledPrompt: AttributedString {
        let raw = String(
            localized: "Let \(name) message you? They won’t know you’ve seen this until you accept.")
        var attributed = AttributedString(raw)
        if !name.isEmpty, let range = attributed.range(of: name) {
            attributed[range].font = .footnote.weight(.semibold)
            attributed[range].foregroundColor = VipiDesign.ink
        }
        return attributed
    }

    private var blockButton: some View {
        Button(role: .destructive, action: onBlock) {
            Text("Block")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.destructive)
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(.primary.opacity(0.07), in: RoundedRectangle(cornerRadius: 12))
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle(scale: 0.97))
        .disabled(busy)
        .opacity(busy ? 0.55 : 1)
        .accessibilityIdentifier("message-request-block")
    }

    private var deleteButton: some View {
        Button(action: onDelete) {
            Text("Delete")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.destructive)
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(.primary.opacity(0.07), in: RoundedRectangle(cornerRadius: 12))
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle(scale: 0.97))
        .disabled(busy)
        .opacity(busy ? 0.55 : 1)
        .accessibilityIdentifier("message-request-delete")
    }

    private var acceptButton: some View {
        Button(action: onAccept) {
            Text("Accept")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.onHighlight)
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 12))
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle(scale: 0.97))
        .disabled(busy)
        .opacity(busy ? 0.55 : 1)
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
        VStack(spacing: 0) {
            Divider()
            VStack(spacing: 12) {
                Text(styledPrompt)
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
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(VipiDesign.surface)
        .accessibilityElement(children: .contain)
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
                    VStack(alignment: .leading, spacing: 10) {
                        Text(
                            "They won’t be able to message you again, and this request will be deleted from your device."
                        )
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.ink)
                        Text("They won’t know you blocked or reported them.")
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    .padding(.vertical, 2)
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
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(10)
                                .background(.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 10))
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
                        HStack(spacing: 8) {
                            Spacer()
                            if busy {
                                ProgressView()
                            } else {
                                let reporting = alsoReport && reportableMessage != nil
                                Image(systemName: reporting ? "exclamationmark.triangle" : "nosign")
                                    .accessibilityHidden(true)
                                Text(LocalizedStringKey(reporting ? "Block & report" : "Block"))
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
