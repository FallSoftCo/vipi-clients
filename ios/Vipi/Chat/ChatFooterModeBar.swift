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
            }
            .padding(.horizontal, 14)
            .padding(.top, 10)
            .padding(.bottom, 6)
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

// MARK: - 1:1 Direct Conversation Paging & Footer Integration

extension FriendConversationView {
    var showDirectFooterModeBar: Bool {
        canOpenMediaDrawer && !composing && !keyboardObserver.isVisible && !voice.active
    }

    var directPlansBadgeCount: Int {
        _ = chat.revision
        guard canOpenMediaDrawer, let vault = chat.vault else { return 0 }
        return VipiCollabStore.list(vault, ref: .direct(peer)).count
    }

    var directMediaBadgeCount: Int {
        _ = chat.revision
        guard canOpenMediaDrawer, let vault = chat.vault else { return 0 }
        let counts = (try? ChatMediaDrawerStore.loadCounts(vault, ref: .direct(peer))) ?? DrawerCategoryCounts()
        return counts.totalCount
    }

    @ViewBuilder var directFooterModeBar: some View {
        ChatFooterModeBar(
            mode: $footerMode,
            plansCount: directPlansBadgeCount,
            mediaCount: directMediaBadgeCount,
            isHidden: !showDirectFooterModeBar
        )
    }

    @ViewBuilder var directMainContent: some View {
        ConversationPagedModesContainer(
            mode: $footerMode,
            pagingEnabled: showDirectFooterModeBar,
            allowArtifactPages: canOpenMediaDrawer
        ) {
            ZStack(alignment: .top) {
                timeline
                floatingGestureBanner
            }
            .overlay {
                ConversationFloatingNavigationOverlay(
                    showJumpToLatest: !followingLatest && !messages.isEmpty,
                    unreadCount: unseenIncoming.count,
                    jumpBackAnchor: jumpBack.current,
                    onJumpToLatest: jumpToLatestFromOverlay,
                    onJumpBack: returnFromJumpBack,
                    onDismissJumpBack: { jumpBack.dismiss() }
                )
            }
        } plansPage: {
            if let vault = chat.vault {
                ConversationInlinePlansView(
                    vault: vault,
                    ref: .direct(peer),
                    revision: chat.revision,
                    collabContext: directCollabContext,
                    onPlanTrip: { collab.showNewTripSheet = true },
                    onSplitTab: {
                        collab.receiptSplitSeed = nil
                        collab.showTabSplitSheet = true
                    },
                    onSharedList: { collab.showNewChecklistSheet = true },
                    onFindTime: { collab.showNewAvailabilitySheet = true }
                )
            }
        } mediaPage: {
            if let vault = chat.vault {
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
                        speech.stop()
                        return try await chat.openMedia(manifest, peer: peer)
                    },
                    collabContext: directCollabContext,
                    onJumpToMessage: { messageID, timestampMs in
                        withVipiAnimation(
                            VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            footerMode = .chat
                        }
                        jumpToDrawerMessage(id: messageID, timestampMs: timestampMs)
                    },
                    showsCloseButton: false,
                    setsNavigationTitle: false
                )
            }
        }
    }

    @ViewBuilder var directBottomInset: some View {
        if footerMode == .chat || !canOpenMediaDrawer {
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
        isActiveMember && !composing && !keyboardObserver.isVisible
    }

    var groupPlansBadgeCount: Int {
        _ = groups.revision
        guard isActiveMember else { return 0 }
        return VipiCollabStore.list(groups.store.vault, ref: .group(groupID)).count
    }

    var groupMediaBadgeCount: Int {
        _ = groups.revision
        guard isActiveMember else { return 0 }
        let counts =
            (try? ChatMediaDrawerStore.loadCounts(groups.store.vault, ref: .group(groupID)))
            ?? DrawerCategoryCounts()
        return counts.totalCount
    }

    @ViewBuilder var groupFooterModeBar: some View {
        ChatFooterModeBar(
            mode: $footerMode,
            plansCount: groupPlansBadgeCount,
            mediaCount: groupMediaBadgeCount,
            isHidden: !showGroupFooterModeBar
        )
    }

    @ViewBuilder var groupMainContent: some View {
        ConversationPagedModesContainer(
            mode: $footerMode,
            pagingEnabled: showGroupFooterModeBar,
            allowArtifactPages: isActiveMember
        ) {
            ZStack(alignment: .top) {
                conversationScroll
                VStack(spacing: 6) {
                    if let toast = qolToast {
                        ConversationQoLToastBanner(
                            message: toast.message,
                            showOpenSettings: toast.showOpenSettings,
                            onDismiss: { qolToast = nil }
                        )
                        .vipiBannerTransition()
                    }
                    ChatRevealCue(reading: state.chatReading, vault: groups.store.vault, composing: composing)
                    ChatGesturesFloatingBanner(
                        reading: state.chatReading, composing: composing, dismissed: gesturesGuideDismissed,
                        onOpenGuide: { showGesturesGuide = true },
                        onDismiss: {
                            gesturesGuideDismissed = true
                            ChatGesturesGuideStore.dismiss(groups.store.vault)
                        })
                }
            }
            .overlay {
                ConversationFloatingNavigationOverlay(
                    showJumpToLatest: !followingLatest && !messages.isEmpty,
                    unreadCount: unseenIncoming.count,
                    jumpBackAnchor: jumpBack.current,
                    onJumpToLatest: {
                        jumpBack.dismiss()
                        followingLatest = true
                        unseenIncoming.removeAll()
                        groups.markRead(groupID, visible: visibleMessages.union(unseenIncoming))
                        scrollToLatestRevision += 1
                    },
                    onJumpBack: returnFromGroupJumpBack,
                    onDismissJumpBack: { jumpBack.dismiss() }
                )
            }
        } plansPage: {
            ConversationInlinePlansView(
                vault: groups.store.vault,
                ref: .group(groupID),
                revision: groups.revision,
                collabContext: groupCollabContext,
                onPlanTrip: {
                    composing = false
                    collab.showNewTripSheet = true
                },
                onSplitTab: {
                    composing = false
                    collab.showTabSplitSheet = true
                },
                onSharedList: {
                    composing = false
                    collab.showNewChecklistSheet = true
                },
                onFindTime: {
                    composing = false
                    collab.showNewAvailabilitySheet = true
                }
            )
        } mediaPage: {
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
                canOpenAttachment: false,
                collabContext: groupCollabContext,
                onJumpToMessage: { messageID, _ in
                    withVipiAnimation(
                        VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                    ) {
                        footerMode = .chat
                    }
                    jumpToGroupMessage(messageID, source: .mediaDrawer)
                },
                showsCloseButton: false,
                setsNavigationTitle: false
            )
        }
    }
}
