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
    var collabContext: CollabConversationContext? = nil
    let languageBridgeBuilder: (@escaping () -> Void, String?) -> LanguageBridgeSheet
    let onJumpToMessage: (UUID, Int64) -> Void

    @State private var openDrawerAfterBridgeDismiss = false
    @State private var pendingJump: (id: UUID, timestampMs: Int64)?
    @State private var sharedMediaSummary: String?

    func body(content: Content) -> some View {
        content
            .task(
                id:
                    "\(peer.uuidString)|\(chat.revision)|\(isTrusted)|\(showLanguageBridge)|\(chat.closed)"
            ) {
                guard isTrusted, !chat.closed, let vault = chat.vault else {
                    sharedMediaSummary = nil
                    return
                }
                let counts = await ChatMediaDrawerStore.loadCountsAsync(
                    vault: vault, ref: .direct(peer), vaultWork: chat.vaultWork)
                guard !Task.isCancelled, !chat.closed else { return }
                sharedMediaSummary = DrawerCountsSummary.subtitle(for: counts, isGroup: false)
            }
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
                languageBridgeBuilder(
                    {
                        openDrawerAfterBridgeDismiss = true
                        showLanguageBridge = false
                    },
                    sharedMediaSummary
                )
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
                            collabContext: collabContext,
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
        !isMessageRequest && !blocked && !chat.changedIdentities.contains(peer) && chat.isTrustedLive(peer)
            && chat.vault != nil
    }

    var conversationOptions: some View {
        Menu {
            if canOpenMediaDrawer || chat.isGuestAccount {
                if !blocked {
                    if ui.headerViewport > 0 && ui.headerViewport < 360 {
                        Button("Voice call", systemImage: "phone.fill") {
                            if chat.isGuestAccount {
                                ui.openGuestClaimSheet()
                            } else {
                                startDirectVoiceCall()
                            }
                        }
                        .accessibilityIdentifier("conversation-voice-call-menu")
                    }
                    Button("Ask for a call back", systemImage: "phone.arrow.up.right") {
                        if chat.isGuestAccount {
                            ui.openGuestClaimSheet()
                        } else {
                            ui.collab.showCallMeSheet = true
                        }
                    }
                    .accessibilityIdentifier("conversation-call-me")
                }
                if canOpenMediaDrawer {
                    Button("Search in chat", systemImage: "magnifyingglass") {
                        ui.showSearch = true
                    }
                    .accessibilityIdentifier("conversation-search")
                    Button("Notification sound", systemImage: "waveform") {
                        ui.showCustomSoundSheet = true
                    }
                    .accessibilityIdentifier("conversation-custom-sound")
                }
                Button("Shared media & links", systemImage: "square.grid.2x2") {
                    if chat.isGuestAccount {
                        ui.openGuestClaimSheet()
                    } else {
                        ui.showMediaDrawer = true
                    }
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
                ui.viewportRestore?.cancel()
                ui.viewportRestore = nil
                ui.textSizeRestore?.cancel()
                ui.textSizeRestore = nil
                ui.copyOriginal.open(
                    CopyOriginalChoice.newestFirst(ui.messages, id: { $0.id.uuidString }, original: \.text),
                    autoplay: ui.autoplay, speech: ui.speech, reading: state.chatReading, fromMenu: true)
            }.disabled(ui.messages.isEmpty).accessibilityIdentifier("copy-original-picker")
            Button("Message gestures", systemImage: "hand.tap") { ui.showGesturesGuide = true }
                .accessibilityIdentifier("conversation-gestures-guide")
            Button("Verify encryption", systemImage: "lock.shield") { ui.showSecurityNumber = true }
            if ui.messages.contains(where: { !$0.outgoing && $0.state != "imported" }) {
                Button("Report a message", systemImage: "flag") { ui.choosingReport = true }
                    .accessibilityIdentifier("report-message-picker")
            }
            Button("Report person", systemImage: "flag") { ui.reporting = HumanReportSelection(message: nil) }
            Button(LocalizedStringKey(blocked ? "Unblock" : "Block"), role: blocked ? nil : .destructive) {
                if isMessageRequest {
                    ui.confirmBlockRequest = true
                } else {
                    ui.confirmBlock = true
                }
            }
            Button("Delete chat", systemImage: "trash", role: .destructive) {
                if isMessageRequest {
                    ui.confirmDeleteRequest = true
                } else {
                    ui.confirmDeleteChat = true
                }
            }
            .disabled(ui.messages.isEmpty && !chat.threads.contains(where: { $0.peer == peer }))
            .accessibilityIdentifier("conversation-delete-chat")
        } label: {
            if ui.blockBusy {
                ProgressView()
            } else {
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
                    .background { CopyOriginalMenuCapture(context: ui.copyOriginal) }
            }
        }.controlSize(.large).disabled(ui.blockBusy).accessibilityLabel("Conversation options").accessibilityIdentifier(
            "conversation-options")
    }

    func jumpToDrawerMessage(id: UUID, timestampMs: Int64) {
        jumpToMessage(id: id, timestampMs: timestampMs, source: .mediaDrawer, recordAnchor: true)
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
    var collabContext: CollabConversationContext? = nil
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
                canOpenAttachment: chat.canOpenGroupMedia(groupID: groupID),
                loadPhoto: { manifest in
                    try await chat.viewGroupPhoto(manifest, groupID: groupID)
                },
                openMedia: { manifest in
                    speech.stop()
                    return try await chat.openGroupMedia(manifest, groupID: groupID)
                },
                collabContext: collabContext,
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
        .task(id: "\(groupID.uuidString)-\(groups.revision)-\(groups.closed)") {
            guard !groups.closed else {
                counts = DrawerCategoryCounts()
                return
            }
            let loaded = await ChatMediaDrawerStore.loadCountsAsync(
                vault: groups.store.vault, ref: .group(groupID), vaultWork: groups.vaultWork)
            guard !Task.isCancelled, !groups.closed else { return }
            counts = loaded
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
