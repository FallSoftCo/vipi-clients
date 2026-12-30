import SwiftUI
import VipiCore

/// Calm, compact Guava & ink segmented mode strip (`Chat` | `Plans` | `Media`) synced to swipe paging.
struct ChatFooterModeBar: View {
    @Binding var mode: ConversationFooterMode
    let plansCount: Int
    let mediaCount: Int
    let isHidden: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if !isHidden {
            HStack(spacing: 3) {
                ForEach(ConversationFooterMode.allCases) { option in
                    let selected = mode == option
                    let count = badgeCount(for: option)
                    Button {
                        guard mode != option else { return }
                        withVipiAnimation(
                            VipiMotion.snappy,
                            reduceMotion: reduceMotion,
                            reduced: VipiMotion.reducedFade
                        ) {
                            mode = option
                        }
                    } label: {
                        tabLabel(option: option, selected: selected, count: count)
                            .foregroundStyle(selected ? VipiDesign.onHighlight : VipiDesign.secondary)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .padding(.horizontal, 6)
                            .background(
                                selected ? VipiDesign.highlight : Color.clear,
                                in: Capsule()
                            )
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(selected ? [.isSelected] : [])
                    .accessibilityLabel(count > 0 ? "\(option.title), \(count)" : option.title)
                    .accessibilityIdentifier("footer-mode-\(option.rawValue)")
                }
            }
            .padding(2)
            .background(VipiDesign.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline.opacity(0.8), lineWidth: 0.75))
            .padding(.horizontal, 14)
            .padding(.vertical, 2)
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("footer-mode-bar")
        }
    }

    @ViewBuilder
    private func tabLabel(option: ConversationFooterMode, selected: Bool, count: Int) -> some View {
        if typeSize.isAccessibilitySize {
            HStack(spacing: 4) {
                Image(systemName: option.symbolName)
                    .font(.callout.weight(.semibold))
                    .dynamicTypeSize(...DynamicTypeSize.xxLarge)
                if count > 0 {
                    badgePill(count: count, selected: selected)
                        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
                }
            }
        } else {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 5) {
                    Image(systemName: option.symbolName)
                        .font(.caption2.weight(.semibold))
                    Text(option.title)
                        .font(.caption.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                    if count > 0 {
                        badgePill(count: count, selected: selected)
                    }
                }
                HStack(spacing: 4) {
                    Text(option.title)
                        .font(.caption.weight(.semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                    if count > 0 {
                        badgePill(count: count, selected: selected)
                    }
                }
                HStack(spacing: 3) {
                    Image(systemName: option.symbolName)
                        .font(.caption.weight(.semibold))
                    if count > 0 {
                        badgePill(count: count, selected: selected)
                    }
                }
            }
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        }
    }

    private func badgePill(count: Int, selected: Bool) -> some View {
        Text(verbatim: "\(min(count, 99))")
            .font(.caption2.weight(.bold))
            .monospacedDigit()
            .padding(.horizontal, 5)
            .padding(.vertical, 1)
            .background(
                selected ? VipiDesign.onHighlight.opacity(0.22) : VipiDesign.subdued,
                in: Capsule()
            )
    }

    private func badgeCount(for option: ConversationFooterMode) -> Int {
        switch option {
        case .chat: return 0
        case .plans: return plansCount
        case .media: return mediaCount
        }
    }
}

/// Inline collaborative Plans page (`Trips`, `Splits`, `Checklists`, `Availability`, `Decisions`)
/// with compact quick-create actions and search.
struct ConversationInlinePlansView: View {
    let vault: MessageVault
    let ref: ConversationRef
    let revision: Int
    let collabContext: CollabConversationContext?
    let onPlanTrip: () -> Void
    let onSplitTab: () -> Void
    let onSharedList: () -> Void
    let onFindTime: () -> Void

    @State private var searchQuery = ""
    @State private var items: [CollabPlanDrawerItem] = []

    private var isSearching: Bool {
        !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var displayedItems: [CollabPlanDrawerItem] {
        isSearching ? CollabPlansDrawerProjector.filter(items, query: searchQuery) : items
    }

    var body: some View {
        VStack(spacing: 0) {
            quickCreateStrip
            searchField
            Divider().overlay(VipiDesign.separator)
            ScrollView {
                LazyVStack(spacing: 10) {
                    DrawerPlansSection(
                        items: displayedItems,
                        isSearching: isSearching,
                        searchQuery: searchQuery,
                        collabContext: collabContext,
                        onReload: reload
                    )
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 12)
                .frame(maxWidth: VipiDesign.conversationWidth)
                .frame(maxWidth: .infinity)
            }
        }
        .background(VipiDesign.canvas)
        .accessibilityIdentifier("conversation-inline-plans")
        .task(id: revision) {
            reload()
        }
    }

    private var quickCreateStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                quickActionPill(
                    title: String(localized: "Trip"), symbol: "map", id: "plans-quick-trip", action: onPlanTrip
                )
                quickActionPill(
                    title: String(localized: "Split"), symbol: "divide.circle", id: "plans-quick-split",
                    action: onSplitTab
                )
                quickActionPill(
                    title: String(localized: "List"), symbol: "checklist", id: "plans-quick-list",
                    action: onSharedList
                )
                quickActionPill(
                    title: String(localized: "Find time"), symbol: "calendar.badge.clock", id: "plans-quick-time",
                    action: onFindTime
                )
                quickActionPill(
                    title: String(localized: "Wayfind"), symbol: "location.north.line", id: "plans-quick-wayfind",
                    action: onPlanTrip
                )
                quickActionPill(
                    title: String(localized: "Party Games"), symbol: "dice", id: "plans-quick-party-play",
                    action: onFindTime
                )
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 2)
        }
    }

    private func quickActionPill(
        title: String, symbol: String, id: String, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                Image(systemName: symbol)
                    .font(.caption.weight(.semibold))
                Text(title)
                    .font(.caption.weight(.semibold))
            }
            .foregroundStyle(VipiDesign.highlight)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(VipiDesign.highlight.opacity(0.12), in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 0.75))
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(id)
    }

    private var searchField: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.footnote.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
            TextField("Search plans", text: $searchQuery)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.ink)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .accessibilityIdentifier("inline-plans-search")
            if !searchQuery.isEmpty {
                Button {
                    searchQuery = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .padding(.horizontal, 14)
        .padding(.bottom, 8)
    }

    private func reload() {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let objects = VipiCollabStore.list(vault, ref: ref)
        items = CollabPlansDrawerProjector.project(objects: objects, nowMs: nowMs)
    }
}

/// Loads Plans & Media badge counts off `@MainActor` via `.task(id:)` so `View.body` stays pure
/// (zero synchronous `MessageVault` reads inside computed view properties).
struct ConversationFooterModeBarHost: View {
    @Binding var mode: ConversationFooterMode
    let vault: MessageVault?
    let ref: ConversationRef
    let revision: Int
    let vaultWork: VaultWorkRunner
    let isHidden: Bool

    @State private var plansCount = 0
    @State private var mediaCount = 0
    @State private var loadedScope: ScopeKey?

    private struct ScopeKey: Equatable {
        let storageKey: String
        let vaultID: ObjectIdentifier?
    }

    private struct LoadKey: Equatable {
        let scope: ScopeKey
        let revision: Int
        let isHidden: Bool
    }

    var body: some View {
        let scope = ScopeKey(
            storageKey: ref.storageKey,
            vaultID: vault.map(ObjectIdentifier.init)
        )
        ChatFooterModeBar(
            mode: $mode,
            plansCount: loadedScope == scope ? plansCount : 0,
            mediaCount: loadedScope == scope ? mediaCount : 0,
            isHidden: isHidden
        )
        .task(id: LoadKey(scope: scope, revision: revision, isHidden: isHidden)) {
            if loadedScope != scope {
                plansCount = 0
                mediaCount = 0
                loadedScope = scope
            }
            guard !isHidden, let vault else {
                plansCount = 0
                mediaCount = 0
                return
            }
            let loaded = await Self.loadBadgeCountsAsync(vault: vault, ref: ref, vaultWork: vaultWork)
            guard !Task.isCancelled else { return }
            plansCount = loaded.plans
            mediaCount = loaded.media
        }
    }

    static func loadBadgeCountsAsync(
        vault: MessageVault?,
        ref: ConversationRef,
        vaultWork: VaultWorkRunner
    ) async -> (plans: Int, media: Int) {
        guard let vault else { return (plans: 0, media: 0) }
        let generation = vaultWork.currentGeneration
        let loaded = try? await vaultWork.run(expectedGeneration: generation) { () -> (plans: Int, media: Int) in
            guard !vaultWork.isClosed, vaultWork.currentGeneration == generation else {
                throw CancellationError()
            }
            let plans = VipiCollabStore.list(vault, ref: ref).count
            let media = (try? ChatMediaDrawerStore.loadCounts(vault, ref: ref))?.totalCount ?? 0
            return (plans: plans, media: media)
        }
        return loaded ?? (plans: 0, media: 0)
    }
}

// MARK: - 1:1 Direct Conversation Paging & Footer Integration

extension FriendConversationView {
    var showDirectFooterModeBar: Bool {
        canOpenMediaDrawer && !ui.composing && !ui.keyboardObserver.isVisible && !ui.voice.active
            && !InChatCallPolicy.isCallActiveInChat(controller: chat.voiceCalls, peer: peer)
    }

    @ViewBuilder var directFooterModeBar: some View {
        ConversationFooterModeBarHost(
            mode: Bindable(ui).footerMode,
            vault: chat.vault,
            ref: .direct(peer),
            revision: chat.revision,
            vaultWork: chat.vaultWork,
            isHidden: !showDirectFooterModeBar
        )
    }

    @ViewBuilder var directMainContent: some View {
        ConversationPagedModesContainer(
            mode: Bindable(ui).footerMode,
            pagingEnabled: showDirectFooterModeBar,
            allowArtifactPages: canOpenMediaDrawer
        ) {
            timeline
                .overlay(alignment: .bottomTrailing) {
                    directFloatingActionFABDock
                        .padding(.trailing, 14)
                        .padding(.bottom, 12)
                }
                .overlay(alignment: .bottom) {
                    LongPressDisambiguationTooltip(coach: state.gestureCoach, reading: state.chatReading)
                        .padding(.horizontal, 12)
                        .padding(.bottom, 12)
                        .frame(maxWidth: VipiDesign.conversationWidth)
                }
                .overlay {
                    ConversationFloatingNavigationOverlay(
                        showJumpToLatest: !ui.followingLatest && !ui.messages.isEmpty,
                        unreadCount: ui.unseenIncoming.count,
                        jumpBackAnchor: ui.jumpBack.current,
                        onJumpToLatest: jumpToLatestFromOverlay,
                        onJumpBack: returnFromJumpBack,
                        onDismissJumpBack: { ui.jumpBack.dismiss() }
                    )
                }
        } plansPage: {
            if let vault = chat.vault {
                ConversationInlinePlansView(
                    vault: vault,
                    ref: .direct(peer),
                    revision: chat.revision,
                    collabContext: directCollabContext,
                    onPlanTrip: { ui.collab.showNewTripSheet = true },
                    onSplitTab: {
                        ui.collab.receiptSplitSeed = nil
                        ui.collab.showTabSplitSheet = true
                    },
                    onSharedList: { ui.collab.showNewChecklistSheet = true },
                    onFindTime: { ui.collab.showNewAvailabilitySheet = true }
                )
            }
        } mediaPage: {
            if let vault = chat.vault {
                VStack(spacing: 0) {
                    ConversationMediaRadioCapsulesHeader()
                    ChatMediaDrawerView(
                        vault: vault,
                        ref: .direct(peer),
                        isTrusted: canOpenMediaDrawer,
                        isGroup: false,
                        senderName: { entry in
                            entry.outgoing ? String(localized: "You") : chat.name(peer)
                        },
                        canOpenAttachment: chat.canViewPhoto(peer: peer),
                        loadPhoto: { manifest in
                            try await chat.viewPhoto(manifest, peer: peer)
                        },
                        openMedia: { manifest in
                            ui.speech.stop()
                            return try await chat.openMedia(manifest, peer: peer)
                        },
                        collabContext: directCollabContext,
                        onJumpToMessage: { messageID, timestampMs in
                            withVipiAnimation(
                                VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                            ) {
                                ui.footerMode = .chat
                            }
                            jumpToDrawerMessage(id: messageID, timestampMs: timestampMs)
                        },
                        showsCloseButton: false,
                        setsNavigationTitle: false
                    )
                }
            }
        }
    }

    @ViewBuilder var directBottomInset: some View {
        if ui.footerMode == .chat || !canOpenMediaDrawer {
            composer
        } else if showDirectFooterModeBar {
            VStack(spacing: 0) {
                Divider().overlay(VipiDesign.separator)
                directFooterModeBar
                    .padding(.vertical, 4)
            }
            .frame(maxWidth: VipiDesign.conversationWidth)
            .frame(maxWidth: .infinity)
            .background(VipiDesign.canvas)
        }
    }
}

// MARK: - Group Conversation Paging & Footer Integration

extension GroupConversationView {
    var showGroupFooterModeBar: Bool {
        isActiveMember && !ui.composing && !ui.keyboardObserver.isVisible
    }

    @ViewBuilder var groupFooterModeBar: some View {
        ConversationFooterModeBarHost(
            mode: Bindable(ui).footerMode,
            vault: groups.store.vault,
            ref: .group(groupID),
            revision: groups.revision,
            vaultWork: groups.vaultWork,
            isHidden: !showGroupFooterModeBar
        )
    }

    @ViewBuilder var groupMainContent: some View {
        ConversationPagedModesContainer(
            mode: Bindable(ui).footerMode,
            pagingEnabled: showGroupFooterModeBar,
            allowArtifactPages: isActiveMember
        ) {
            conversationScroll
                .overlay(alignment: .bottomTrailing) {
                    groupFloatingActionFABDock
                        .padding(.trailing, 14)
                        .padding(.bottom, 12)
                }
                .overlay(alignment: .bottom) {
                    LongPressDisambiguationTooltip(coach: state.gestureCoach, reading: state.chatReading)
                        .padding(.horizontal, 12)
                        .padding(.bottom, 12)
                        .frame(maxWidth: VipiDesign.conversationWidth)
                }
                .overlay {
                    ConversationFloatingNavigationOverlay(
                        showJumpToLatest: !ui.followingLatest && !messages.isEmpty,
                        unreadCount: ui.unseenIncoming.count,
                        jumpBackAnchor: ui.jumpBack.current,
                        onJumpToLatest: {
                            ui.jumpBack.dismiss()
                            ui.followingLatest = true
                            ui.unseenIncoming.removeAll()
                            groups.markRead(groupID, visible: ui.visibleMessages.union(ui.unseenIncoming))
                            ui.scrollToLatestRevision += 1
                        },
                        onJumpBack: returnFromGroupJumpBack,
                        onDismissJumpBack: { ui.jumpBack.dismiss() }
                    )
                }
        } plansPage: {
            ConversationInlinePlansView(
                vault: groups.store.vault,
                ref: .group(groupID),
                revision: groups.revision,
                collabContext: groupCollabContext,
                onPlanTrip: {
                    ui.composing = false
                    ui.collab.showNewTripSheet = true
                },
                onSplitTab: {
                    ui.composing = false
                    ui.collab.showTabSplitSheet = true
                },
                onSharedList: {
                    ui.composing = false
                    ui.collab.showNewChecklistSheet = true
                },
                onFindTime: {
                    ui.composing = false
                    ui.collab.showNewAvailabilitySheet = true
                }
            )
        } mediaPage: {
            VStack(spacing: 0) {
                ConversationMediaRadioCapsulesHeader()
                ChatMediaDrawerView(
                    vault: groups.store.vault,
                    ref: .group(groupID),
                    isTrusted: true,
                    isGroup: true,
                    blockedSenders: chat.blockedPeers,
                    senderName: { entry in
                        if entry.outgoing { return String(localized: "You") }
                        guard let senderID = entry.senderID else { return String(localized: "Group member") }
                        return authorName(senderID)
                    },
                    canOpenAttachment: chat.canOpenGroupMedia(groupID: groupID),
                    loadPhoto: { manifest in
                        try await chat.viewGroupPhoto(manifest, groupID: groupID)
                    },
                    openMedia: { manifest in
                        ui.speech.stop()
                        return try await chat.openGroupMedia(manifest, groupID: groupID)
                    },
                    collabContext: groupCollabContext,
                    onJumpToMessage: { messageID, _ in
                        withVipiAnimation(
                            VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.footerMode = .chat
                        }
                        jumpToGroupMessage(messageID, source: .mediaDrawer)
                    },
                    showsCloseButton: false,
                    setsNavigationTitle: false
                )
            }
        }
    }
}

private struct ConversationMediaRadioCapsulesHeader: View {
    var body: some View {
        HStack(spacing: 10) {
            Text("Music Queue")
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
            Text("·")
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
            Text("Time Capsules")
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
            Spacer()
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 4)
    }
}

extension FriendConversationView {
    @ViewBuilder fileprivate var directFloatingActionFABDock: some View {
        let voiceCode = LocalLanguageCatalog.canonicalCode(languageSelection.target)
        let neuralState = NeuralVoiceStore.shared.state(for: languageSelection.target)
        let neuralFailed: Bool = {
            if case .failed = neuralState { return true }
            return false
        }()
        let neuralDownloading: Bool = {
            if case .downloading = neuralState { return true }
            return false
        }()
        let needsVoice =
            ConversationFooterAlertPolicy.shouldSurfaceManualVoiceAction(
                userRequestedVoiceAction: ui.userRequestedVoiceAction,
                speechUnavailableOrErrored: ui.speech.state == .unavailable || ui.speech.error != nil,
                neuralDownloadFailed: neuralFailed,
                neuralDownloading: neuralDownloading
            ) && !ui.dismissedNeuralVoiceLanguages.contains(voiceCode)
        let items = ConversationFooterAlertPolicy.directActions(
            changedIdentities: !blocked && chat.changedIdentities.contains(peer),
            sendError: !blocked ? ui.error : nil,
            needsRetryLoad: !ui.loaded,
            needsManualVoiceAction: needsVoice,
            showNotificationPrompt: shouldShowComposerNotificationPrompt,
            micPermissionDenied: ui.voice.denied,
            cameraPermissionDenied: ui.cameraNotice?.showSettings == true
        )
        ConversationFloatingActionFABDock(
            items: items,
            keyboardVisible: ui.keyboardObserver.isVisible,
            composerFocused: ui.composing,
            voiceRecorderActive: ui.voice.active,
            activeCallDockOpen: InChatCallPolicy.isCallActiveInChat(
                controller: chat.voiceCalls, peer: peer
            ),
            isSuppressedConversation: blocked || isMessageRequest,
            onAction: { kind in
                switch kind {
                case .changedKeys:
                    ui.showSecurityNumber = true
                case .sendError:
                    if !ui.loaded {
                        Task { await retryDirectRefreshAfterError() }
                    } else {
                        ui.showMessageStatus = true
                    }
                case .missingVoice:
                    ui.showVoiceHelp = true
                case .notifications:
                    enableReplyNotifications()
                case .micPermission, .cameraPermission:
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                case .groupKeys, .groupSync:
                    break
                }
            },
            onDismiss: { kind in
                if kind == .notifications {
                    dismissReplyNotifications()
                } else if kind == .missingVoice {
                    withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                        _ = ui.dismissedNeuralVoiceLanguages.insert(voiceCode)
                    }
                }
            }
        )
    }
}

extension GroupConversationView {
    @ViewBuilder fileprivate var groupFloatingActionFABDock: some View {
        let voiceCode = LocalLanguageCatalog.canonicalCode(languageSelection.target)
        let neuralState = NeuralVoiceStore.shared.state(for: languageSelection.target)
        let neuralFailed: Bool = {
            if case .failed = neuralState { return true }
            return false
        }()
        let neuralDownloading: Bool = {
            if case .downloading = neuralState { return true }
            return false
        }()
        let needsVoice =
            ConversationFooterAlertPolicy.shouldSurfaceManualVoiceAction(
                userRequestedVoiceAction: ui.userRequestedVoiceAction,
                speechUnavailableOrErrored: ui.speech.state == .unavailable || ui.speech.error != nil,
                neuralDownloadFailed: neuralFailed,
                neuralDownloading: neuralDownloading
            ) && !ui.dismissedNeuralVoiceLanguages.contains(voiceCode)
        let showNotif =
            ui.notificationPrompt != nil
            && !PushNotifications.shared.canShowAlerts
            && !ui.composing
            && !ui.keyboardObserver.isVisible
        let items = ConversationFooterAlertPolicy.groupActions(
            isUnbootstrapped: isGroupUnbootstrapped,
            isBootstrapPending: groups.v2.isBootstrapPending(groupID: groupID),
            hasGroupNotice: !(groups.notice ?? "").isEmpty,
            sendError: ui.error,
            needsManualVoiceAction: needsVoice,
            showNotificationPrompt: showNotif,
            micPermissionDenied: ui.voice.denied,
            cameraPermissionDenied: ui.cameraNotice?.showSettings == true
        )
        ConversationFloatingActionFABDock(
            items: items,
            keyboardVisible: ui.keyboardObserver.isVisible,
            composerFocused: ui.composing,
            voiceRecorderActive: ui.voice.active,
            activeCallDockOpen: false,
            isSuppressedConversation: !isActiveMember,
            onAction: { kind in
                switch kind {
                case .groupKeys:
                    ui.showInfo = true
                case .groupSync, .sendError:
                    ui.showGroupStatusSheet = true
                case .missingVoice:
                    ui.voiceHelp = true
                case .notifications:
                    enableGroupNotifications()
                case .micPermission, .cameraPermission:
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        openURL(url)
                    }
                case .changedKeys:
                    break
                }
            },
            onDismiss: { kind in
                if kind == .notifications {
                    dismissGroupNotifications()
                } else if kind == .missingVoice {
                    withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                        _ = ui.dismissedNeuralVoiceLanguages.insert(voiceCode)
                    }
                }
            }
        )
    }
}
