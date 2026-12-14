import SwiftUI
import VipiCore

/// Hosts the 1:1 `LanguageBridgeSheet` + `ChatMediaDrawerView` presentation lifecycle,
/// keeping `FriendConversationView.swift` modular and cleanly under the 700 LOC ceiling.
struct DirectMediaDrawerHostModifier: ViewModifier {
    let chat: ChatSession
    let peer: UUID
    let isTrusted: Bool
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let autoplay: ChatAutoplay
    let knownLanguage: String
    let targetLanguage: String
    let immersionMode: ImmersionMode
    @Binding var showLanguageBridge: Bool
    @Binding var showMediaDrawer: Bool
    let languageBridgeBuilder: (@escaping () -> Void) -> LanguageBridgeSheet
    let onJumpToMessage: (UUID, Int64) -> Void

    @State private var openDrawerAfterBridgeDismiss = false
    @State private var pendingJump: (id: UUID, timestampMs: Int64)?

    func body(content: Content) -> some View {
        content
            .sheet(
                isPresented: $showLanguageBridge,
                onDismiss: {
                    if openDrawerAfterBridgeDismiss {
                        openDrawerAfterBridgeDismiss = false
                        if isTrusted {
                            showMediaDrawer = true
                        }
                    }
                }
            ) {
                languageBridgeBuilder {
                    openDrawerAfterBridgeDismiss = true
                    showLanguageBridge = false
                }
            }
            .sheet(
                isPresented: $showMediaDrawer,
                onDismiss: {
                    if let target = pendingJump {
                        pendingJump = nil
                        onJumpToMessage(target.id, target.timestampMs)
                    }
                }
            ) {
                if let vault = chat.vault, isTrusted {
                    NavigationStack {
                        ChatMediaDrawerView(
                            vault: vault,
                            ref: .direct(peer),
                            isTrusted: isTrusted,
                            isGroup: false,
                            senderName: { entry in
                                entry.outgoing ? String(localized: "You") : chat.name(peer)
                            },
                            canOpenAttachment: chat.canViewPhoto(peer: peer),
                            loadPhoto: { manifest in
                                try await chat.viewPhoto(manifest, peer: peer)
                            },
                            openMedia: { manifest in
                                speech.stop()
                                return try await chat.openMedia(manifest, peer: peer)
                            },
                            onJumpToMessage: { messageID, timestampMs in
                                pendingJump = (messageID, timestampMs)
                                showMediaDrawer = false
                            },
                            showsCloseButton: true
                        )
                    }
                    .immersionBrowserHost(
                        immersion: immersion,
                        speech: speech,
                        autoplay: autoplay,
                        knownLanguage: knownLanguage,
                        targetLanguage: targetLanguage,
                        initialMode: immersionMode
                    )
                    .presentationDetents([.large])
                }
            }
            .onChange(of: isTrusted) { _, trusted in
                if !trusted {
                    showMediaDrawer = false
                    openDrawerAfterBridgeDismiss = false
                }
            }
    }
}

extension FriendConversationView {
    var canOpenMediaDrawer: Bool {
        !isMessageRequest && chat.isTrustedLive(peer) && chat.vault != nil
    }

    var directDrawerSummarySubtitle: String? {
        guard canOpenMediaDrawer, let vault = chat.vault else { return nil }
        let counts = (try? ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))) ?? DrawerCategoryCounts()
        return DrawerCountsSummary.subtitle(for: counts, isGroup: false)
    }

    var conversationOptions: some View {
        Menu {
            if canOpenMediaDrawer {
                Button("Shared media & links", systemImage: "square.grid.2x2") {
                    showMediaDrawer = true
                }
                .accessibilityIdentifier("conversation-media-drawer")
            }
            NavigationLink {
                LanguageDownloadView()
            } label: {
                Label("Languages", systemImage: "globe")
            }
            .accessibilityIdentifier("conversation-languages")
            Button("Copy original message", systemImage: "doc.on.doc") {
                // Firm stop even when autoplay is already OFF with manual work pending.
                cancelPageRestoration()
                viewportRestore?.cancel()
                viewportRestore = nil
                textSizeRestore?.cancel()
                textSizeRestore = nil
                copyOriginal.open(
                    messages.map { .init(id: $0.id.uuidString, original: $0.text) }, autoplay: autoplay, speech: speech,
                    reading: state.chatReading, fromMenu: true)
            }.disabled(messages.isEmpty).accessibilityIdentifier("copy-original-picker")
            Button("Message gestures", systemImage: "hand.tap") { showGesturesGuide = true }
                .accessibilityIdentifier("conversation-gestures-guide")
            Button("Verify encryption", systemImage: "lock.shield") { showSecurityNumber = true }
            if messages.contains(where: { !$0.outgoing && $0.state != "imported" }) {
                Button("Report a message", systemImage: "flag") { choosingReport = true }
                    .accessibilityIdentifier("report-message-picker")
            }
            Button("Report person", systemImage: "flag") { reporting = HumanReportSelection(message: nil) }
            Button(LocalizedStringKey(blocked ? "Unblock" : "Block"), role: blocked ? nil : .destructive) {
                if isMessageRequest {
                    confirmBlockRequest = true
                } else {
                    confirmBlock = true
                }
            }
            Button("Delete chat", systemImage: "trash", role: .destructive) {
                if isMessageRequest {
                    confirmDeleteRequest = true
                } else {
                    confirmDeleteChat = true
                }
            }
            .disabled(messages.isEmpty && !chat.threads.contains(where: { $0.peer == peer }))
            .accessibilityIdentifier("conversation-delete-chat")
        } label: {
            if blockBusy {
                ProgressView()
            } else {
                Image(systemName: "ellipsis").frame(width: 44, height: 44)
                    .background { CopyOriginalMenuCapture(context: copyOriginal) }
            }
        }.controlSize(.large).disabled(blockBusy).accessibilityLabel("Conversation options").accessibilityIdentifier(
            "conversation-options")
    }

    func jumpToDrawerMessage(id: UUID, timestampMs: Int64) {
        let targetCursor =
            peer.uuidString.lowercased() + "/" + String(format: "%019lld", max(0, timestampMs)) + "/"
            + id.uuidString.lowercased()
        quoteJump?.cancel()
        quoteJump = Task {
            var pages: [ChatItem] = []
            var head = messages.first?.cursor
            while !messages.contains(where: { $0.id == id }), let cursor = head, targetCursor < cursor {
                guard !Task.isCancelled else { return }
                guard let page = try? chat.messages(peer, before: cursor), let oldest = page.first,
                    oldest.cursor < cursor
                else { break }
                pages.append(contentsOf: page)
                if page.contains(where: { $0.id == id }) { break }
                head = oldest.cursor
                await Task.yield()
            }
            guard !Task.isCancelled, conversationActive else { return }
            if !pages.isEmpty {
                let visible = Set(messages.map(\.id))
                messages = (pages.filter { !visible.contains($0.id) } + messages).sorted { $0.cursor < $1.cursor }
            }
            guard messages.contains(where: { $0.id == id }) else { return }
            followingLatest = false
            highlightedMessage = id
            do { try await Task.sleep(for: .milliseconds(35)) } catch { return }
            guard !Task.isCancelled else { return }
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                position.scrollTo(id: id, anchor: .center)
            }
            try? await Task.sleep(for: .milliseconds(1200))
            if !Task.isCancelled {
                highlightedMessage = nil
                quoteJump = nil
            }
        }
    }
}

/// Calm clickable card at the top of `GroupInfoView` opening the group's Smart Media & Link Drawer.
struct GroupMediaDrawerSummaryLink: View {
    let groups: GroupsSession
    let groupID: UUID
    let chat: ChatSession
    let memberDisplayName: (UUID) -> String
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    let immersionMode: ImmersionMode
    let onJumpToMessage: (UUID) -> Void

    @State private var counts = DrawerCategoryCounts()

    var body: some View {
        NavigationLink {
            ChatMediaDrawerView(
                vault: groups.store.vault,
                ref: .group(groupID),
                isTrusted: true,
                isGroup: true,
                blockedSenders: chat.blockedPeers,
                senderName: { entry in
                    if entry.outgoing { return String(localized: "You") }
                    guard let senderID = entry.senderID else { return String(localized: "Group member") }
                    return memberDisplayName(senderID)
                },
                canOpenAttachment: false,
                onJumpToMessage: { messageID, _ in
                    onJumpToMessage(messageID)
                },
                showsCloseButton: false
            )
            .immersionBrowserHost(
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                initialMode: immersionMode
            )
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "square.grid.2x2")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 36, height: 36)
                    .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text("Shared links & media")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    Text(verbatim: DrawerCountsSummary.subtitle(for: counts, isGroup: true))
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, 4)
        }
        .accessibilityIdentifier("group-info-media-drawer")
        .task(id: "\(groupID.uuidString)-\(groups.revision)") {
            counts =
                (try? ChatMediaDrawerStore.loadCounts(groups.store.vault, ref: .group(groupID)))
                ?? DrawerCategoryCounts()
        }
    }
}

struct DrawerMediaPlayerSheet: View {
    let manifest: AttachmentManifest
    let isVideo: Bool
    let openMedia: () async throws -> URL

    @Environment(\.dismiss) private var dismiss
    @State private var fileURL: URL?
    @State private var failed = false
    @State private var attempt = 0

    var body: some View {
        NavigationStack {
            Group {
                if let fileURL {
                    LocalMediaPlayer(url: fileURL, video: isVideo)
                } else if failed {
                    VStack(spacing: 12) {
                        Text("Couldn’t open this attachment.")
                            .foregroundStyle(VipiDesign.secondary)
                        Button("Try again") { attempt += 1 }
                            .buttonStyle(.borderedProminent)
                    }
                } else {
                    ProgressView("Opening attachment…")
                }
            }
            .padding()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(VipiDesign.canvas)
            .navigationTitle(isVideo ? String(localized: "Video") : String(localized: "Voice note"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Close") { dismiss() }
                }
            }
            .task(id: attempt) {
                failed = false
                do {
                    let url = try await openMedia()
                    guard !Task.isCancelled else {
                        try? FileManager.default.removeItem(at: url)
                        return
                    }
                    fileURL = url
                } catch {
                    if !Task.isCancelled { failed = true }
                }
            }
            .onDisappear {
                if let fileURL { try? FileManager.default.removeItem(at: fileURL) }
                fileURL = nil
            }
        }
        .presentationDetents(isVideo ? [.large] : [.medium])
    }
}
