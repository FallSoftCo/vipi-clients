import StoreKit
import SwiftUI
import VipiCore

struct HomeView: View {
    var chat: ChatSession? = nil
    var reauthenticate: (() -> Void)? = nil
    var authenticationBusy = false
    var authenticationError: String? = nil
    var showsPausedBannerInRoot = false
    var pausedBanner: AnyView? = nil
    @Environment(AppState.self) private var state
    @Environment(\.requestReview) private var requestReview
    @State private var breakAfterConversation = UUID()
    @State private var returnedToChats = false
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(AuthenticationManager.self) private var authentication
    @State private var invitationAttempt = 0
    @State private var pendingGroupJoin: PendingGroupInviteJoin?
    @State private var joiningGroupByLink = false
    @State private var showingSettings = false
    @State private var showingInvite = false
    @State private var showingFriendInvite = false
    @State private var showingGroupCreate = false
    @State private var showingMessageRequests = false
    @State private var showingAccount = false
    @State private var developerLookupBusy = false
    @State private var developerLookupError: String?
    @State private var developerLookupTask: Task<Void, Never>?
    @State private var composeLabelWidth: CGFloat = 44
    @State private var path: [HomeDestination] = []
    @State private var searchQuery = ""
    @State private var searchState = HomeInboxSearchState()
    @State private var filter: HomeInboxFilter = .standard(.all)
    @State private var selectionMode = false
    @State private var selectedIDs: Set<HomeDestination> = []
    @State private var openSwipeID: HomeDestination?
    @State private var openWalkieRowID: String?
    @State private var walkieStore = HomeInboxWalkieControllerStore()
    @State private var callMeTarget: HomeCallMeTarget?
    @State private var showPinLimitNotice = false
    @State private var pendingDestructive: [InboxConversation] = []
    @State private var showDestructiveConfirm = false
    @State private var pendingBlockPeers: [UUID] = []
    @State private var showBlockConfirm = false
    @State private var bulkBusy = false
    @State private var bulkError: String?
    @State private var skippedOwnerNotice: String?
    @State private var inboxWidth: CGFloat = 0
    @State private var topSafeAreaInset: CGFloat? = HomeHorizonHeaderView.activeWindowTopSafeAreaInset()
    @State private var bannerBridge = ForegroundBannerBridge()
    @State private var inboxProjectionCache = HomeInboxProjectionCache()
    @Environment(\.colorSchemeContrast) private var contrast

    private var groupSession: GroupsSession? { chat?.groupComposeSession }
    private var canPromptForNotifications: Bool {
        guard let chat else { return false }
        return chat.ready && !chat.needsReauthentication && !state.guestMode && !chat.isGuestAccount
    }
    private func partitionedThreads() -> (accepted: [ChatThread], requests: [ChatThread], blocked: [ChatThread]) {
        guard let chat else { return ([], [], []) }
        return MessageRequests.partitionThreads(
            chat.threads, blockedPeers: chat.blockedPeers, acceptedPeers: chat.acceptedPeers,
            pendingRequestPeers: chat.pendingRequestPeers)
    }
    private func buildInbox(accepted: [ChatThread]) -> [InboxConversation] {
        let direct = accepted.map(InboxConversation.friend)
        guard let groups = groupSession else { return direct }
        let joined = groups.groups.filter { $0.role(for: groups.account) != nil }
        return (direct + joined.map { .group($0, groups.inboxSummaries[$0.id]) }).sorted(by: InboxConversation.order)
    }
    private func splitAndSortInbox(from all: [InboxConversation]) -> (main: [InboxConversation], archivedCount: Int) {
        InboxListLayout.splitAndSort(all: all, chat: chat)
    }
    private func filteredInbox(from main: [InboxConversation], searching: Bool) -> [InboxConversation] {
        guard let chat else { return main }
        if searching {
            let matches =
                searchState.matched
                ?? HomeInboxSearch.quickMatchingDestinations(
                    query: searchQuery, conversations: main, chat: chat, groups: groupSession)
            return main.filter { matches.contains($0.id) }
        }
        if chat.isGuestAccount || filter == .standard(.all) { return main }
        if filter == .noAccount {
            return main.filter { item in
                guard case .friend(let thread) = item else { return false }
                return chat.isGuestPeer(thread.peer)
            }
        }
        guard case .standard(let filterMode) = filter else { return main }
        return main.filter { item in
            let prefs = item.listPrefs(chat: chat)
            return ChatListRules.matchesFilter(
                filterMode,
                isGroup: item.isGroup,
                realUnread: item.realUnreadCount,
                manualUnread: prefs.manual_unread,
                archived: prefs.archived
            )
        }
    }
    private func hasNoAccountChats(in main: [InboxConversation]) -> Bool {
        guard let chat, !chat.isGuestAccount else { return false }
        return main.contains { item in
            guard case .friend(let thread) = item else { return false }
            return chat.isGuestPeer(thread.peer)
        }
    }
    private var inbox: [InboxConversation] { buildInbox(accepted: partitionedThreads().accepted) }
    private var isSearchingInbox: Bool { !BilingualSearchMatcher.tokens(in: searchQuery).isEmpty }
    private var narrowPadToolbar: Bool { VipiDesign.hasNarrowPadToolbar(inboxWidth) }
    private var toolbarWidth: CGFloat { max(0, inboxWidth - (narrowPadToolbar ? 88 : 32)) }
    private var usesFullBleedHorizonHeader: Bool {
        HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(
            spatialActive: chat != nil && state.spatialShell.authTier != .signedOut,
            searching: isSearchingInbox,
            selectionMode: selectionMode
        )
    }
    private var showsFundingBanner: Bool {
        ChatFeedback.surveyEnabled && chat?.showingFundingSurvey == true && chat?.feedbackVault != nil
    }
    @ViewBuilder private var guestOrPostClaimBanner: some View {
        if let chat, chat.isGuestAccount {
            GuestInboxBanner(
                outboundCount: chat.guestOutboundCount,
                outboundCap: chat.guestOutboundCap,
                onSaveAccount: { showingAccount = true }
            )
            .vipiBannerTransition()
        } else if authentication.postClaimPromptAddDeveloper,
            let chat, chat.ready, !chat.isGuestAccount,
            DeveloperContactPolicy.shouldShow(for: chat)
        {
            GuestPostClaimDeveloperCard(
                busy: developerLookupBusy,
                errorMessage: developerLookupError,
                onAdd: {
                    authentication.dismissPostClaimDeveloperPrompt()
                    startDeveloperChatLookup()
                },
                onSkip: { authentication.dismissPostClaimDeveloperPrompt() }
            )
            .vipiBannerTransition()
        } else if let chat, chat.showingImmersionTrendCard, !showsFundingBanner {
            ImmersionTrendPromptCard(
                activeDays14d: chat.immersionTrendActiveDays14d
            ) { response in
                chat.respondToImmersionTrendPrompt(response)
            }
            .vipiBannerTransition()
        }
    }

    private func openPendingGuestOrClaimedPeer() -> Bool {
        guard
            let targetPeer = authentication.consumePendingGuestOpenPeerID()
                ?? authentication.consumePostClaimOpenPeerID()
        else { return false }
        if path != [.friend(targetPeer)] { path = [.friend(targetPeer)] }
        return true
    }

    private func openComposeOrUpgrade() {
        if chat == nil || chat?.isGuestAccount == true { showingAccount = true } else { showingInvite = true }
    }

    private func openFriendInviteOrUpgrade() {
        if chat?.isGuestAccount == true { showingAccount = true } else { showingFriendInvite = true }
    }

    private func openGroupCreateOrUpgrade() {
        if chat?.isGuestAccount == true { showingAccount = true } else { showingGroupCreate = true }
    }

    private var guestPeerTaskKey: String {
        "\(chat?.ready == true)-\(authentication.pendingGuestOpenPeerID?.uuidString ?? "")-\(authentication.postClaimOpenPeerID?.uuidString ?? "")"
    }

    private var visibleChatNotice: String? {
        showsPausedBannerInRoot ? nil : chat?.notice
    }
    private func resolveInboxSnapshot() -> HomeInboxSnapshot {
        let groups = groupSession
        let contactStamps: [UUID: HomeInboxProjectionKey.ContactStamp] =
            chat?.contacts.mapValues {
                .init(displayName: $0.display_name, isGuestPeer: $0.isGuestPeer)
            } ?? [:]
        let groupSummaryStamps: [UUID: HomeInboxProjectionKey.GroupSummaryStamp] =
            groups?.inboxSummaries.mapValues {
                .init(
                    latestID: $0.latest?.id, latestTimestamp: $0.latest?.timestamp,
                    latestLine: $0.latest?.line, unread: $0.unread)
            } ?? [:]
        let key = HomeInboxProjectionKey(
            chatIdentity: chat.map(ObjectIdentifier.init),
            chatRevision: chat?.revision ?? -1,
            isGuestAccount: chat?.isGuestAccount == true,
            threadStamps: (chat?.threads ?? []).map {
                .init(
                    peer: $0.peer, latestID: $0.latest?.id, latestCreatedAt: $0.latest?.createdAt,
                    latestServerAcceptedAtMs: $0.latest?.serverAcceptedAtMs,
                    latestState: $0.latest?.state, unread: $0.unread)
            },
            blockedPeers: chat?.blockedPeers ?? [],
            acceptedPeers: chat?.acceptedPeers ?? [],
            pendingRequestPeers: chat?.pendingRequestPeers ?? [],
            directListPrefs: chat?.directListPrefs ?? [:],
            contactStamps: contactStamps,
            groupIdentity: groups.map(ObjectIdentifier.init),
            groupRevision: groups?.revision ?? -1,
            groupCount: groups?.groups.count ?? 0,
            groupSummaryStamps: groupSummaryStamps,
            filter: filter,
            searchQuery: searchQuery,
            searchMatched: searchState.matched
        )
        return inboxProjectionCache.resolve(key: key) {
            let partitioned = partitionedThreads()
            let allInbox = buildInbox(accepted: partitioned.accepted)
            let split = splitAndSortInbox(from: allInbox)
            let searching = isSearchingInbox
            let hasNoAccount = hasNoAccountChats(in: split.main)
            let conversations = filteredInbox(from: searching ? allInbox : split.main, searching: searching)
            return HomeInboxSnapshot(
                requests: partitioned.requests,
                allInbox: allInbox,
                baseInbox: split.main,
                archivedCount: split.archivedCount,
                searching: searching,
                hasNoAccount: hasNoAccount,
                conversations: conversations,
                visibleIDs: conversations.map(\.id)
            )
        }
    }

    var body: some View {
        let snapshot = resolveInboxSnapshot()
        let requests = snapshot.requests
        let allInbox = snapshot.allInbox
        let baseInbox = snapshot.baseInbox
        let archivedCount = snapshot.archivedCount
        let searching = snapshot.searching
        let hasNoAccount = snapshot.hasNoAccount
        let conversations = snapshot.conversations
        let visibleIDs = snapshot.visibleIDs
        let selectedRows = selectedIDs.isEmpty ? [] : conversations.filter { selectedIDs.contains($0.id) }
        NavigationStack(path: $path) {
            ZStack {
                ConversationWaterScene(
                    mode: state.immersionMode, motionEnabled: state.animateConversationBackground, listSurface: true
                )
                .ignoresSafeArea()
                VStack(spacing: 0) {
                    if usesFullBleedHorizonHeader {
                        spatialHorizonHeader
                    }
                    ScrollView {
                        let showsReauth = chat?.needsReauthentication == true && reauthenticate != nil
                        let showsInvitationNotice = state.invitations.notice != nil
                        let showsChatNotice = visibleChatNotice != nil
                        let showsFunding = showsFundingBanner
                        let showsRequests = chat != nil && !requests.isEmpty && !searching
                        let showsGroupInvitations = HomeGroupInvitationsVisibility.shouldShow(
                            invitationCount: groupSession?.invitations.count ?? 0,
                            hasGroupSession: groupSession != nil,
                            isSearching: searching,
                            isGuest: chat?.isGuestAccount == true
                        )
                        let showsPopulatedNotification =
                            chat != nil && !baseInbox.isEmpty && !searching && !showsFunding && requests.isEmpty
                            && NotificationPromptCoordinator.shared.shouldShowPopulatedInbox(
                                signedInReady: canPromptForNotifications, hasConversations: true,
                                notifications: PushNotifications.shared)
                        VStack(alignment: .leading, spacing: 24) {
                            if let pausedBanner {
                                pausedBanner
                                    .clipShape(RoundedRectangle(cornerRadius: 16))
                                    .vipiBannerTransition()
                            }
                            if showsReauth, let reauthenticate {
                                ReauthenticationNotice(
                                    busy: authenticationBusy || chat?.busy == true, error: authenticationError,
                                    signIn: reauthenticate
                                )
                                .vipiBannerTransition()
                            }
                            guestOrPostClaimBanner
                            if let notice = state.invitations.notice {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(notice)
                                    if state.invitations.pending != nil {
                                        Button("Try again") { invitationAttempt += 1 }
                                        Button("Dismiss invitation") { state.invitations.cancel() }
                                    } else {
                                        Button("Dismiss") { state.invitations.notice = nil }
                                    }
                                }
                                .vipiBannerTransition()
                            }
                            if let notice = visibleChatNotice {
                                Text(notice).font(.body).foregroundStyle(VipiDesign.secondary)
                                    .vipiBannerTransition()
                            }
                            if let walkieError = walkieStore.videoCirclePipeline.lastError
                                ?? walkieStore.audioPipeline.lastError,
                                !walkieError.isEmpty
                            {
                                Text(walkieError).font(.footnote.weight(.medium))
                                    .foregroundStyle(VipiDesign.destructiveText)
                                    .accessibilityIdentifier("home-walkie-error-banner")
                                    .vipiBannerTransition()
                            }
                            if showsFunding, let chat {
                                FundingSurveyCard(choose: chat.chooseFundingResponse)
                                    .vipiBannerTransition()
                            }
                            if showsRequests, let chat {
                                MessageRequestsBanner(chat: chat, requests: requests) {
                                    showingMessageRequests = true
                                }
                                .vipiBannerTransition()
                            }
                            if showsGroupInvitations, let groups = groupSession {
                                HomeGroupInvitationsSection(groups: groups, contacts: chat?.contacts ?? [:])
                                    .vipiBannerTransition()
                            }
                            inboxListHeader(
                                chat: chat, baseInbox: baseInbox, searching: searching,
                                hasNoAccountChats: hasNoAccount, visibleIDs: visibleIDs)
                            myPhoneAiInboxRowIfVisible(searching: searching)
                            if let chat, !conversations.isEmpty {
                                if showsPopulatedNotification {
                                    PopulatedInboxNotificationBanner(coordinator: NotificationPromptCoordinator.shared)
                                        .vipiBannerTransition()
                                }
                                LazyVStack(spacing: 0) {
                                    ForEach(conversations) { conversation in
                                        inboxSwipeRow(conversation, chat: chat)
                                    }
                                }
                                .vipiInboxReorderAnimation(ids: visibleIDs)
                                inboxArchivedRow(chat: chat, searching: searching, archivedCount: archivedCount)
                                if chat.ready, chat.profile != nil, !searching, !selectionMode, !chat.isGuestAccount {
                                    HomeInviteCard { showingFriendInvite = true }
                                }
                            } else if hasInboxEmptyFallback(
                                chat: chat, allInbox: allInbox, baseInbox: baseInbox, searching: searching,
                                archivedCount: archivedCount)
                            {
                                inboxEmptyFallback(
                                    chat: chat, allInbox: allInbox, baseInbox: baseInbox, searching: searching,
                                    archivedCount: archivedCount)
                                inboxArchivedRow(chat: chat, searching: searching, archivedCount: archivedCount)
                            } else if chat == nil && state.guestMode {
                                VStack(alignment: .center, spacing: 20) {
                                    Image(systemName: "lock.shield").font(.system(size: 40)).foregroundStyle(
                                        VipiDesign.highlight
                                    ).accessibilityHidden(true)
                                    VStack(alignment: .center, spacing: 10) {
                                        Group {
                                            if let username = state.invitationUsername {
                                                PendingFriendInvitation(username: username)
                                            } else if state.invitations.pending != nil {
                                                Text("Sign in to open your invitation.")
                                            } else {
                                                Text("Sign in to start chatting with friends.")
                                            }
                                        }.font(.title2.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                                        Text("Friend and group chats are end-to-end encrypted with Signal Protocol.")
                                            .font(
                                                .body
                                            ).foregroundStyle(VipiDesign.secondary).fixedSize(
                                                horizontal: false, vertical: true)
                                    }
                                    Button {
                                        showingAccount = true
                                    } label: {
                                        Text("Sign in").frame(minHeight: 44)
                                    }
                                    .buttonStyle(VipiProminentButtonStyle(cornerRadius: 12, verticalPadding: 2))
                                    .accessibilityIdentifier("guest-sign-in")
                                }.multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.vertical, 60)
                            } else if let chat, !requests.isEmpty {
                                if chat.ready, chat.profile != nil {
                                    HomeInviteCard { showingFriendInvite = true }
                                }
                            } else {
                                let showEmptyNotificationCard = NotificationPromptCoordinator.shared
                                    .shouldShowEmptyInbox(
                                        signedInReady: canPromptForNotifications, isEmpty: true,
                                        notifications: PushNotifications.shared)
                                EmptyInboxContentView(
                                    chat: chat,
                                    showNotificationCard: showEmptyNotificationCard,
                                    developerBusy: developerLookupBusy,
                                    developerError: developerLookupError,
                                    onStartDeveloperChat: startDeveloperChatLookup,
                                    onInviteFriend: openFriendInviteOrUpgrade,
                                    onFindUsername: openComposeOrUpgrade,
                                    onCreateGroup: openGroupCreateOrUpgrade
                                )
                            }

                        }.padding(.horizontal, 20).padding(.vertical, usesFullBleedHorizonHeader ? 12 : 20)
                            .frame(maxWidth: 680).frame(maxWidth: .infinity)
                            .vipiDynamicBannerGroup(
                                activeFlags: [
                                    showsReauth, showsInvitationNotice, showsChatNotice, showsFunding, showsRequests,
                                    showsGroupInvitations, showsPopulatedNotification
                                ],
                                extra:
                                    "\(state.invitations.notice ?? "")|\(visibleChatNotice ?? "")|\(requests.count)|\(groupSession?.invitations.count ?? 0)"
                            )
                    }.clipped()
                }
                .ignoresSafeArea(edges: usesFullBleedHorizonHeader ? .top : [])
            }
            .onGeometryChange(for: CGFloat.self) {
                $0.size.width
            } action: {
                inboxWidth = $0
            }
            .onGeometryChange(for: CGFloat.self) {
                $0.safeAreaInsets.top
            } action: { _ in
                topSafeAreaInset = HomeHorizonHeaderView.activeWindowTopSafeAreaInset()
            }
            .onGeometryChange(for: CGSize.self) {
                $0.size
            } action: { _ in
                topSafeAreaInset = HomeHorizonHeaderView.activeWindowTopSafeAreaInset()
            }
            .navigationTitle("Chats").navigationBarTitleDisplayMode(.inline)
            .contentMargins(.bottom, 16, for: .scrollContent)
            .safeAreaInset(edge: .bottom, spacing: 0) { spatialOmnibarInset }
            .modifier(spatialOverlayModifier)
            .task(id: searchTaskKey) {
                await runInboxSearchTask()
            }
            .task(id: callMeTaskKey) {
                await chat?.refreshActiveCallMePings()
            }
            .toolbar {
                if !usesFullBleedHorizonHeader {
                    ToolbarItem(placement: narrowPadToolbar ? .topBarTrailing : .principal) {
                        HStack(spacing: 0) {
                            VipiMark(size: 48, accessibleName: "Vipi")
                                .accessibilityValue(Text("Chats")).accessibilityAddTraits(.isHeader)
                                .accessibilityIdentifier("inbox-wordmark")
                            Spacer(minLength: 0)
                            Button(action: openComposeOrUpgrade) {
                                Text("New").font(.headline).dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                                    .fixedSize().padding(.horizontal, 5)
                                    .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                            }
                            .onGeometryChange(for: CGFloat.self) {
                                $0.size.width
                            } action: {
                                composeLabelWidth = $0
                            }
                            .accessibilityIdentifier("home-compose")
                            Button {
                                showingSettings = true
                            } label: {
                                Image(systemName: "person.crop.circle")
                                    .frame(minWidth: 44, minHeight: 44)
                                    .contentShape(Rectangle())
                            }.fixedSize().accessibilityLabel("Your profile and settings")
                                .accessibilityIdentifier("inbox-settings-button")
                        }
                        .font(.title3).foregroundStyle(VipiDesign.highlight)
                        .frame(width: toolbarWidth)
                        .frame(minHeight: 44)
                        .buttonStyle(.plain)
                    }
                }
            }
            .navigationDestination(isPresented: $showingSettings) {
                SettingsView(chat: chat)
            }
            .onScrollPhaseChange { _, phase in if phase.isScrolling { openWalkieRowID = nil } }
            .sheet(item: $callMeTarget) { HomeCallMeSheetHostView(chat: chat, peer: $0.id) { bulkError = $0 } }
            .sheet(
                isPresented: Binding(
                    get: { showingInvite },
                    set: { presented in
                        // Native Cancel or swipe dismisses this invitation. A session interruption leaves it pending.
                        if !presented, chat?.ready == true, chat?.needsReauthentication == false {
                            state.invitationUsername = nil
                        }
                        showingInvite = presented
                    })
            ) {
                NewChatView(chat: chat, invitationUsername: state.invitationUsername, groupCreated: openCreatedGroup) {
                    peer in
                    if let username = state.invitationUsername, chat?.contacts[peer]?.username == username {
                        state.invitationUsername = nil
                    }
                    showingInvite = false
                    path.append(.friend(peer))
                }
            }
            .sheet(isPresented: $showingFriendInvite) {
                if let chat, let profile = chat.profile {
                    FriendInviteView(chat: chat, username: profile.username).id(profile.id)
                }
            }
            .sheet(isPresented: $showingGroupCreate) {
                if let chat, let drafts = chat.groupDraftStore {
                    NavigationStack {
                        GroupCreateView(
                            groups: chat.groupComposeSession, drafts: drafts, people: chat.groupCandidates,
                            onCreated: { id in
                                showingGroupCreate = false
                                path.append(.group(id))
                            })
                    }
                }
            }
            .alert(
                developerLookupError ?? "",
                isPresented: nonEmptyDeveloperErrorPresented(
                    allInboxIsEmpty: allInbox.isEmpty, requestsIsEmpty: requests.isEmpty, searching: searching)
            ) {
                Button("OK", role: .cancel) { developerLookupError = nil }
            }
            .sheet(isPresented: $showingMessageRequests) {
                if let chat, !requests.isEmpty {
                    MessageRequestsSheet(chat: chat, requests: requests) { peer in
                        path.append(.friend(peer))
                    }
                }
            }
            .onChange(of: requests.isEmpty) { _, empty in
                if empty { showingMessageRequests = false }
            }
            .sheet(isPresented: $showingAccount) {
                OnboardingAccountSheet(claimingGuest: chat?.isGuestAccount == true || authentication.isGuest)
            }
            .alert(
                pendingGroupJoin?.preview.title ?? String(localized: "Join group"),
                isPresented: Binding(
                    get: { pendingGroupJoin != nil },
                    set: { if !$0 { pendingGroupJoin = nil } }),
                presenting: pendingGroupJoin
            ) { pending in
                if pending.preview.member_count < pending.preview.max_members {
                    Button("Join group") {
                        Task { await confirmGroupInviteJoin(pending) }
                    }
                }
                Button("Cancel", role: .cancel) {
                    try? state.invitations.discard(pending.invite)
                }
            } message: { pending in
                let preview = pending.preview
                let header = String(
                    localized:
                        "Invited by \(preview.inviter.display_name) (@\(preview.inviter.username)) · \(preview.member_count) of \(preview.max_members) people"
                )
                let detail =
                    preview.member_count >= preview.max_members
                    ? String(localized: "This group is full.")
                    : preview.instant_join == true
                        ? String(localized: "Messages are end-to-end encrypted. You’ll join right away.")
                        : String(
                            localized:
                                "Messages are end-to-end encrypted. A group admin will approve your request before you join."
                        )
                Text("\(header)\n\n\(detail)")
            }
            .onChange(of: groupSession?.account) { _, _ in
                if let index = path.firstIndex(where: { if case .group = $0 { true } else { false } }) {
                    path.removeSubrange(index...)
                }
            }
            .onChange(of: state.invitationUsername, initial: true) { _, _ in presentInvitationIfReady() }
            .onChange(of: chat?.ready == true && chat?.needsReauthentication == false) { _, ready in
                if ready {
                    if openPendingGuestOrClaimedPeer() { return }
                    if PushNotifications.shared.inboxPresentation != nil {
                        presentInboxIfReady()
                    } else {
                        presentInvitationIfReady()
                    }
                }
            }
            .onChange(of: PushNotifications.shared.inboxPresentation, initial: true) { _, _ in presentInboxIfReady() }
            .modifier(
                HomeChatListModifiers(
                    chat: chat, groupSession: groupSession, baseInboxIsEmpty: baseInbox.isEmpty,
                    hasNoAccountChats: hasNoAccount, visibleIDs: visibleIDs, selectedRows: selectedRows,
                    isArchivedContext: false, selectionMode: $selectionMode, selectedIDs: $selectedIDs,
                    filter: $filter, showPinLimitNotice: $showPinLimitNotice,
                    pendingDestructive: $pendingDestructive, showDestructiveConfirm: $showDestructiveConfirm,
                    pendingBlockPeers: $pendingBlockPeers, showBlockConfirm: $showBlockConfirm,
                    bulkBusy: $bulkBusy, bulkError: $bulkError, skippedOwnerNotice: $skippedOwnerNotice
                )
            )
            .navigationDestination(for: HomeDestination.self) { destination in
                homeDestinationView(destination)
            }
            .task(id: "\(groupSession?.account.uuidString ?? "")/\(groupSession?.revision ?? 0)") {
                await groupSession?.refreshInboxSummaries()
            }
            .task(id: groupSession?.account) {
                if let groups = groupSession { await groups.refreshIfStale() }
            }
        }
        .modifier(ShareHostHomeModifier(chat: chat, groupSession: groupSession, path: $path))
        .environment(bannerBridge)
        .overlay(alignment: .top) { foregroundBannerOverlay }
        .onChange(of: visibleForegroundPreview?.id, initial: true) { _, _ in syncBannerBridge() }
        .onChange(of: chat?.revision) { _, _ in syncBannerBridge() }
        .onChange(of: scenePhase) { _, phase in refreshMyPhoneIfActive(phase) }
        .onChange(of: path) { old, new in
            if !new.isEmpty { chat?.dismissFundingCard() }
            returnedToChats = !old.isEmpty && new.isEmpty
            if returnedToChats {
                presentInvitationIfReady()
                if let groups = groupSession {
                    Task { await groups.refreshIfStale() }
                }
            }
            breakAfterConversation = UUID()
        }
        .onChange(of: showingInvite || showingSettings || showingGroupCreate) { _, covering in
            if covering { chat?.dismissFundingCard() }
        }
        .task(id: developerChatTrigger) { consumePendingDeveloperChatIfReady() }
        .onDisappear { developerLookupTask?.cancel() }
        .task(id: breakAfterConversation) {
            guard returnedToChats, let chat else { return }
            try? await Task.sleep(for: .milliseconds(700))
            guard !Task.isCancelled, idleInChats else { return }
            await chat.reconcileFeedbackHistory()
            let intervention = await chat.considerChatIntervention { idleInChats }
            if intervention == .review { requestReview() }
            await chat.retryFundingResponse()
        }
        .task(id: guestPeerTaskKey) {
            if chat?.ready == true { _ = openPendingGuestOrClaimedPeer() }
        }
        .task(id: claimKey) { await openPendingInvitation() }
        .task(id: chat?.ready) {
            await PushNotifications.shared.refresh()
            await chat?.reconcileFeedbackHistory()
            await chat?.retryFundingResponse()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { chat?.clearPreview() }
            if phase == .background {
                returnedToChats = false
                breakAfterConversation = UUID()
                chat?.leftForeground()
            }
            if phase == .active {
                chat?.scheduleBadgeReconciliation(sceneActive: true)
                Task {
                    await PushNotifications.shared.refresh()
                    await chat?.retryFundingResponse()
                    await groupSession?.refreshIfStale()
                }
            }
        }
        .task(id: chat?.incomingPreview?.id) {
            guard let chat, let preview = chat.incomingPreview else { return }
            if isCurrentlyViewingDestination(preview.destination) {
                chat.clearPreview()
                return
            }
            try? await Task.sleep(for: .seconds(5))
            if !Task.isCancelled, chat.incomingPreview?.id == preview.id { chat.clearPreview() }
        }
    }
    @ViewBuilder private var foregroundBannerOverlay: some View {
        let preview = visibleForegroundPreview
        ZStack(alignment: .top) {
            if let chat, let preview {
                ForegroundMessageBanner(
                    title: chat.previewTitle(preview),
                    message: chat.previewText(preview)
                ) {
                    openPreviewDestination(preview, chat: chat)
                }
                .id(preview.id)
            }
        }
        .vipiBannerAnimation(isPresented: preview != nil, value: preview?.id)
    }
    private func isCurrentlyViewingDestination(_ destination: ChatSession.IncomingPreview.Destination) -> Bool {
        guard !showingSettings && !bannerBridge.isModalOverlayOpen else { return false }
        switch destination {
        case .direct(let peer): return path.last == .friend(peer)
        case .group(let groupID): return path.last == .group(groupID)
        }
    }
    private var isOnSecondaryScreen: Bool {
        !path.isEmpty || showingSettings || showingInvite || showingFriendInvite || showingGroupCreate
            || showingMessageRequests || bannerBridge.isModalOverlayOpen
    }
    private func openPreviewDestination(_ preview: ChatSession.IncomingPreview, chat: ChatSession) {
        chat.clearPreview()
        showingSettings = false
        showingInvite = false
        showingFriendInvite = false
        showingGroupCreate = false
        showingMessageRequests = false
        bannerBridge.activeBanner = nil
        bannerBridge.dismissOverlayRequestID = UUID()
        switch preview.destination {
        case .direct(let peer):
            path = [.friend(peer)]
        case .group(let groupID):
            path = [.group(groupID)]
        }
    }
    private func syncBannerBridge() {
        guard let chat, let preview = visibleForegroundPreview else {
            bannerBridge.activeBanner = nil
            bannerBridge.onTapBanner = nil
            return
        }
        bannerBridge.activeBanner = .init(
            id: preview.id, title: chat.previewTitle(preview), message: chat.previewText(preview))
        bannerBridge.onTapBanner = { [weak chat] in
            guard let chat else { return }
            openPreviewDestination(preview, chat: chat)
        }
    }
    private var visibleForegroundPreview: ChatSession.IncomingPreview? {
        guard scenePhase == .active, let chat, let preview = chat.incomingPreview,
            chat.ready, !chat.needsReauthentication, chat.voiceCalls?.activeCall == nil,
            !isCurrentlyViewingDestination(preview.destination),
            AloneTimeLocalStore.currentSanctuaryGate().allowsIncomingRing(
                from: preview.peer.uuidString.lowercased(), nowMs: chat.now
            )
        else { return nil }
        if preview.isRedacted && !chat.previewsWhileOpen && !isOnSecondaryScreen {
            return nil
        }
        switch preview.destination {
        case .direct(let peer):
            guard !chat.changedIdentities.contains(peer), !chat.blockedPeers.contains(peer) else { return nil }
        case .group(let groupID):
            guard groupSession?.isActive(groupID) == true, !chat.blockedPeers.contains(preview.peer) else { return nil }
        }
        return preview
    }

    private struct ClaimKey: Equatable {
        let invite: UUID?
        let account: String?
        let ready: Bool
        let hasGroups: Bool
        let attempt: Int
    }
    private var claimKey: ClaimKey {
        ClaimKey(
            invite: state.invitations.pending?.id, account: chat?.userID,
            ready: scenePhase == .active && chat?.ready == true && chat?.needsReauthentication == false,
            hasGroups: groupSession != nil,
            attempt: invitationAttempt)
    }
    private func openPendingInvitation() async {
        guard claimKey.ready, let chat,
            authentication.session?.userID == chat.userID
        else { return }
        do {
            try await state.invitations.activateDrafts(using: chat) {
                !Task.isCancelled && authentication.session?.userID == chat.userID
            }
        } catch {
            // A later foreground entry retries the saved activation.
        }
        guard let pending = state.invitations.pending, !Task.isCancelled else { return }
        do {
            guard let invite = try state.invitations.bind(to: chat.userID) else { return }
            let current = {
                !Task.isCancelled && state.invitations.pending == invite
                    && authentication.session?.userID == chat.userID
            }
            if invite.kind == .group {
                guard let groups = groupSession else { return }
                guard pendingGroupJoin?.invite.id != invite.id, !joiningGroupByLink else { return }
                let preview = try await groups.previewGroupInviteLink(linkToken: invite.token)
                guard current() else { return }
                if preview.already_member {
                    await groups.refresh()
                    guard current() else { return }
                    try state.invitations.discard(invite)
                    dismissOverlaysAndOpen(.group(preview.group_id))
                } else {
                    let hadActiveSheet =
                        showingInvite || showingFriendInvite
                        || showingMessageRequests || showingAccount
                    (showingSettings, showingInvite, showingFriendInvite) = (false, false, false)
                    (showingMessageRequests, showingAccount) = (false, false)
                    if hadActiveSheet { try? await Task.sleep(for: .milliseconds(350)) }
                    guard current() else { return }
                    pendingGroupJoin = PendingGroupInviteJoin(id: invite.id, invite: invite, preview: preview)
                }
                return
            }
            let peer = try await awaitInviter(invite, chat: chat, isCurrent: current)
            guard current() else { return }
            try state.invitations.discard(invite)
            dismissOverlaysAndOpen(.friend(peer))
        } catch is CancellationError {
            return
        } catch {
            guard !Task.isCancelled else { return }
            state.invitations.claimFailed(error, id: pending.id)
        }
    }
    private func confirmGroupInviteJoin(_ pending: PendingGroupInviteJoin) async {
        guard !joiningGroupByLink, let groups = groupSession else { return }
        joiningGroupByLink = true
        defer { joiningGroupByLink = false }
        do {
            let outcome = try await groups.joinGroupInviteLinkOutcome(
                linkToken: pending.invite.token, preview: pending.preview)
            try? state.invitations.discard(pending.invite)
            switch outcome {
            case .joined(let snapshot):
                dismissOverlaysAndOpen(.group(snapshot.id))
            case .pendingApproval:
                state.invitations.notice = String(
                    localized: "Join request sent. An admin will approve your request.")
            }
        } catch is CancellationError {
            return
        } catch {
            state.invitations.claimFailed(error, id: pending.invite.id)
        }
    }
    private func awaitInviter(
        _ invite: InvitationContinuation, chat: ChatSession, isCurrent: () -> Bool
    ) async throws -> UUID {
        // Stepped 30-minute foreground polling: 10s for 2m, 30s for 8m, 60s for 20m.
        // Returning to foreground also restarts claim checks across the 3-day draft window.
        for attempt in 0..<48 {
            do {
                return try await chat.claimInvitation(invite, isCurrent: isCurrent)
            } catch let failure as ServiceFailure where failure.code == "awaiting_inviter" {
                guard isCurrent() else { throw CancellationError() }
                state.invitations.claimFailed(failure, id: invite.id)
                let seconds = attempt < 12 ? 10 : (attempt < 28 ? 30 : 60)
                try await Task.sleep(for: .seconds(seconds))
            }
        }
        throw ServiceFailure(status: 202, code: "awaiting_inviter")
    }
    private var idleInChats: Bool {
        returnedToChats && path.isEmpty && scenePhase == .active && !showingSettings && !showingInvite
            && !showingGroupCreate && !showingMessageRequests
            && !authenticationBusy && chat?.busy == false && chat?.notice == nil
            && chat?.incomingPreview == nil
            && state.invitationUsername == nil && state.invitations.pending == nil
            && pendingGroupJoin == nil && !joiningGroupByLink
            && PushNotifications.shared.inboxPresentation == nil
    }
    private func dismissOverlaysAndOpen(_ destination: HomeDestination) {
        showingInvite = false
        showingGroupCreate = false
        showingSettings = false
        showingAccount = false
        path = [destination]
    }
    private func showsEmptyDeveloperCard(
        allInboxIsEmpty: Bool, requestsIsEmpty: Bool, searching: Bool
    ) -> Bool {
        guard chat?.ready == true, chat?.profile != nil, !searching,
            DeveloperContactPolicy.shouldShow(for: chat)
        else { return false }
        return allInboxIsEmpty && requestsIsEmpty
    }
    private func nonEmptyDeveloperErrorPresented(
        allInboxIsEmpty: Bool, requestsIsEmpty: Bool, searching: Bool
    ) -> Binding<Bool> {
        let isEmptyCard = showsEmptyDeveloperCard(
            allInboxIsEmpty: allInboxIsEmpty, requestsIsEmpty: requestsIsEmpty, searching: searching)
        return Binding(
            get: { developerLookupError != nil && !isEmptyCard },
            set: { if !$0 { developerLookupError = nil } }
        )
    }
    private var developerChatTrigger: String {
        "\(state.pendingDeveloperChat)|\(showingSettings)|\(chat?.ready == true)|\(chat?.needsReauthentication == false)|\(chat?.profile?.id.uuidString ?? "")"
    }
    private func consumePendingDeveloperChatIfReady() {
        guard state.pendingDeveloperChat, !showingSettings, let chat, chat.ready, !chat.needsReauthentication,
            chat.profile != nil
        else { return }
        state.pendingDeveloperChat = false
        guard DeveloperContactPolicy.shouldShow(for: chat) else { return }
        startDeveloperChatLookup()
    }
    private func startDeveloperChatLookup() {
        guard !developerLookupBusy, let chat, chat.ready, !chat.needsReauthentication,
            let account = chat.profile?.id
        else { return }
        developerLookupBusy = true
        developerLookupError = nil
        developerLookupTask?.cancel()
        developerLookupTask = Task { @MainActor in
            defer {
                developerLookupBusy = false
                developerLookupTask = nil
            }
            do {
                let person = try await chat.find(DeveloperContactPolicy.handle)
                guard !Task.isCancelled, chat.savedFriend(person.id, account: account) != nil else { return }
                path.append(.friend(person.id))
            } catch is CancellationError {
                return
            } catch {
                developerLookupError = DeveloperContactPolicy.errorMessage(for: error)
            }
        }
    }
    private func openCreatedGroup(_ id: UUID) {
        showingInvite = false
        path.append(.group(id))
    }
    private func presentInvitationIfReady() {
        guard state.invitationUsername != nil, chat?.ready == true, chat?.needsReauthentication == false else { return }
        showingSettings = false
        path.removeAll()
        showingInvite = true
    }
    private struct CallMeTaskKey: Equatable {
        let userID: String
        let revision: Int
        let closed: Bool
        let blockedPeers: Set<UUID>
        let changedIdentities: Set<UUID>
    }
    private var searchTaskKey: String {
        "\(searchQuery)|\(chat?.revision ?? 0)|\(groupSession?.revision ?? 0)|\(chat?.translationGeneration ?? 0)"
    }
    private var callMeTaskKey: CallMeTaskKey {
        CallMeTaskKey(
            userID: chat?.userID ?? "",
            revision: chat?.revision ?? 0,
            closed: chat?.closed ?? true,
            blockedPeers: chat?.blockedPeers ?? [],
            changedIdentities: chat?.changedIdentities ?? [])
    }
    private func runInboxSearchTask() async {
        let generation = searchState.nextGeneration()
        let requestedQuery = searchQuery
        guard isSearchingInbox, let chat else {
            searchState.clear(for: generation)
            return
        }
        do {
            try await Task.sleep(for: .milliseconds(200))
        } catch {
            return
        }
        guard !Task.isCancelled, searchState.isCurrent(generation), searchQuery == requestedQuery else { return }
        let matches = await HomeInboxSearch.matchingDestinationsAsync(
            query: requestedQuery, conversations: inbox, chat: chat, groups: groupSession)
        guard !Task.isCancelled, searchState.isCurrent(generation), searchQuery == requestedQuery else { return }
        searchState.apply(matches, for: generation)
    }
    @ViewBuilder private func inboxListHeader(
        chat: ChatSession?, baseInbox: [InboxConversation], searching: Bool,
        hasNoAccountChats: Bool, visibleIDs: [HomeDestination]
    ) -> some View {
        if let chat, !chat.isGuestAccount, !searching {
            if !baseInbox.isEmpty {
                HomeInboxFilterBar(
                    filter: $filter,
                    selectionMode: $selectionMode,
                    hasNoAccountChats: hasNoAccountChats,
                    allVisibleSelected: BulkSelectionHelper.allSelected(visible: visibleIDs, selected: selectedIDs),
                    hasVisibleRows: !visibleIDs.isEmpty,
                    onSelectAllToggle: {
                        selectedIDs = BulkSelectionHelper.toggledSelection(
                            visible: visibleIDs, selected: selectedIDs)
                    },
                    onClearSelection: { selectedIDs.removeAll() }
                )
            }
            if bulkBusy || bulkError != nil || skippedOwnerNotice != nil {
                BulkOperationBanner(
                    busy: bulkBusy,
                    errorMessage: bulkError,
                    skippedNotice: skippedOwnerNotice,
                    onDismissError: { bulkError = nil },
                    onDismissSkipped: { skippedOwnerNotice = nil }
                )
            }
            if showPinLimitNotice {
                PinLimitNoticeBanner { showPinLimitNotice = false }.vipiBannerTransition()
            }
        }
    }
    @ViewBuilder private func inboxArchivedRow(
        chat: ChatSession?, searching: Bool, archivedCount: Int
    ) -> some View {
        if let chat, !chat.isGuestAccount, !searching, !selectionMode, archivedCount > 0 {
            ArchivedChatsRow(count: archivedCount) {
                (selectionMode, selectedIDs) = (false, [])
                path.append(.archived)
            }
        }
    }
    private func hasInboxEmptyFallback(
        chat: ChatSession?, allInbox: [InboxConversation], baseInbox: [InboxConversation], searching: Bool,
        archivedCount: Int
    ) -> Bool {
        guard chat != nil else { return false }
        if !allInbox.isEmpty && searching { return true }
        if !baseInbox.isEmpty && !searching { return true }
        return archivedCount > 0 && !searching
    }
    @ViewBuilder private func inboxEmptyFallback(
        chat: ChatSession?, allInbox: [InboxConversation], baseInbox: [InboxConversation], searching: Bool,
        archivedCount: Int
    ) -> some View {
        if chat != nil, !allInbox.isEmpty, searching {
            ContentUnavailableView.search(text: searchQuery)
                .frame(maxWidth: .infinity).padding(.vertical, 32)
                .accessibilityIdentifier("inbox-search-empty")
        } else if chat != nil, !baseInbox.isEmpty, !searching {
            let emptyKey: LocalizedStringKey =
                switch filter {
                case .standard(.unread): "No unread chats"
                case .standard(.groups): "No group chats"
                case .noAccount: "No chats without an account"
                case .standard(.all): "No chats yet"
                }
            let emptyIcon: String =
                switch filter {
                case .standard(.unread): "tray"
                case .standard(.groups): "person.3"
                case .noAccount: "person.crop.circle.dashed"
                case .standard(.all): "bubble.left.and.bubble.right"
                }
            ContentUnavailableView {
                Label(emptyKey, systemImage: emptyIcon)
            }
            .frame(maxWidth: .infinity).padding(.vertical, 32)
            .accessibilityIdentifier("inbox-filter-empty")
        } else if chat != nil, archivedCount > 0, !searching {
            ContentUnavailableView {
                Label("All chats are archived", systemImage: "archivebox")
            }
            .frame(maxWidth: .infinity).padding(.vertical, 32)
        }
    }
    @ViewBuilder private func myPhoneAiInboxRowIfVisible(searching: Bool) -> some View {
        if state.myPhoneAi.availability.showsInInbox, !selectionMode,
            !searching
                || MyPhoneAiPromptPolicy.matchesSearchQuery(
                    query: searchQuery, messages: state.myPhoneAi.messages)
        {
            MyPhoneAiInboxRow(store: state.myPhoneAi) {
                path.append(.myPhone)
            }
        }
    }
    private func refreshMyPhoneIfActive(_ phase: ScenePhase) {
        if phase == .active {
            state.myPhoneAi.refreshAvailability()
        }
    }
    @ViewBuilder private func homeDestinationView(_ destination: HomeDestination) -> some View {
        switch destination {
        case .friend(let peer): if let chat { FriendConversationView(chat: chat, peer: peer).id(peer) }
        case .group(let id):
            if let chat, let groups = groupSession {
                GroupConversationView(groups: groups, groupID: id, people: chat.groupCandidates, chat: chat) { peer in
                    path.append(.friend(peer))
                }
                .id(id)
            }
        case .archived:
            if let chat {
                ArchivedChatsView(chat: chat) { dest in path.append(dest) }
            }
        case .myPhone:
            MyPhoneAiConversationView(store: state.myPhoneAi)
        }
    }
    private func inboxSwipeRow(_ conversation: InboxConversation, chat: ChatSession) -> some View {
        let prefs = conversation.listPrefs(chat: chat)
        return HomeInboxWalkieRowView(
            conversation: conversation,
            chat: chat,
            selectionMode: selectionMode,
            isSelected: selectedIDs.contains(conversation.id),
            walkieStore: walkieStore,
            openWalkieRowID: $openWalkieRowID,
            onToggleSelect: {
                if !selectedIDs.insert(conversation.id).inserted { selectedIDs.remove(conversation.id) }
            },
            onOpen: { path.append(conversation.id) },
            onCallMe: { callMeTarget = HomeCallMeTarget(id: $0) },
            onPinLimit: { showPinLimitNotice = true },
            onRequestDestructive: {
                pendingDestructive = [conversation]
                showDestructiveConfirm = true
            }
        ) {
            switch conversation {
            case .friend(let thread):
                let ref = ConversationRef.direct(thread.peer)
                HomeConversationRow(
                    vault: chat.feedbackVault, revision: chat.revision, jpeg: chat.cachedAvatar(thread.peer),
                    name: chat.name(thread.peer), thread: thread,
                    callMeRecord: chat.activeCallMeRecord(for: thread.peer), listPrefs: prefs,
                    isNoAccountPeer: chat.isGuestPeer(thread.peer),
                    owner: chat.translationFor(ref),
                    expectedPair: .init(source: state.knownLanguage, target: chat.targetLanguage(ref)))
            case .group(let group, let summary):
                if let groups = groupSession {
                    HomeGroupInboxRow(group: group, summary: summary, groups: groups, listPrefs: prefs)
                }
            }
        }
    }
    private func presentInboxIfReady() {
        guard chat?.ready == true, let request = PushNotifications.shared.inboxPresentation else { return }
        showingInvite = false
        showingSettings = false
        path = chat.flatMap { PushNotifications.shared.navigationDestination(for: $0) }.map { [$0] } ?? []
        PushNotifications.shared.consumeInboxPresentation(request)
    }

    private var spatialHorizonHeader: some View {
        SpatialFloorZeroHorizonHeaderView(
            coordinator: state.spatialShell,
            chat: chat,
            callbacks: spatialHostCallbacks,
            topSafeAreaInset: topSafeAreaInset,
            forcePauseAmbient: !path.isEmpty || state.spatialShell.currentFloor != .zeroChats
        )
    }

    private var spatialOmnibarInset: some View {
        SpatialFloorZeroOmnibarInsetView(
            coordinator: state.spatialShell, chat: chat, isRootPathEmpty: path.isEmpty,
            selectionMode: selectionMode, searchQuery: $searchQuery)
    }

    private var spatialOverlayModifier: SpatialShellRootOverlayModifier {
        SpatialShellRootOverlayModifier(
            coordinator: state.spatialShell, chat: chat, userId: authentication.session?.userID,
            isGuest: chat?.isGuestAccount == true || authentication.isGuest,
            isRootPathEmpty: path.isEmpty, usesFullBleedHorizonHeader: usesFullBleedHorizonHeader,
            targetLanguage: state.targetLanguage, knownLanguage: state.knownLanguage,
            allowCellularDownloads: state.allowCellularDownloads,
            searchQuery: $searchQuery, callbacks: spatialHostCallbacks)
    }

    private var spatialHostCallbacks: SpatialShellHostCallbacks {
        SpatialShellHostCallbacks(
            onOpenPeer: { peer in
                state.spatialShell.returnToChatsForNavigation()
                path = [.friend(peer)]
            },
            onOpenSettings: { showingSettings = true },
            onOpenCompose: { openComposeOrUpgrade() },
            onOpenGuestAccount: { showingAccount = true },
            onTriggerQuietSync: {
                Task {
                    await chat?.synchronize(forceGroupSync: true)
                    await groupSession?.refresh()
                }
            }
        )
    }
}
