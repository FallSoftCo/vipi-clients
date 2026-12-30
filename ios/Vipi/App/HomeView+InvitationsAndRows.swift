import SwiftUI
import VipiCore

/// Focused invitation-claim and inbox-list helper views keeping `HomeView.swift` concise.
struct HomeEmptyInboxFallbackView: View {
    let hasChat: Bool
    let hasAllInbox: Bool
    let hasBaseInbox: Bool
    let searching: Bool
    let archivedCount: Int
    let searchQuery: String
    let filter: HomeInboxFilter

    var body: some View {
        if hasChat, hasAllInbox, searching {
            ContentUnavailableView.search(text: searchQuery)
                .frame(maxWidth: .infinity).padding(.vertical, 32)
                .accessibilityIdentifier("inbox-search-empty")
        } else if hasChat, hasBaseInbox, !searching {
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
        } else if hasChat, archivedCount > 0, !searching {
            ContentUnavailableView {
                Label("All chats are archived", systemImage: "archivebox")
            }
            .frame(maxWidth: .infinity).padding(.vertical, 32)
        }
    }
}

struct HomeSignedOutGuestPromptView: View {
    let invitationUsername: String?
    let hasPendingInvitation: Bool
    let onSignIn: () -> Void

    var body: some View {
        VStack(alignment: .center, spacing: 20) {
            Image(systemName: "lock.shield").font(.system(size: 40)).foregroundStyle(
                VipiDesign.highlight
            ).accessibilityHidden(true)
            VStack(alignment: .center, spacing: 10) {
                Group {
                    if let username = invitationUsername {
                        Text(
                            "Your invitation from @\(username) is ready. Start chatting privately with end-to-end encryption."
                        )
                        .accessibilityIdentifier("pending-friend-invitation")
                    } else if hasPendingInvitation {
                        Text("Sign in to open your invitation.")
                    } else {
                        Text("Sign in to start chatting with friends.")
                    }
                }.font(.title2.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                Text("Friend and group chats are end-to-end encrypted with Signal Protocol.")
                    .font(.body)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Button(action: onSignIn) {
                Text("Sign in").frame(minHeight: 44)
            }
            .buttonStyle(VipiProminentButtonStyle(cornerRadius: 12, verticalPadding: 2))
            .accessibilityIdentifier("guest-sign-in")
        }.multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.vertical, 60)
    }
}

struct HomeGroupJoinMessageView: View {
    let pending: PendingGroupInviteJoin

    var body: some View {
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
}

struct HomeInboxListHeaderView: View {
    let chat: ChatSession?
    let baseInboxIsEmpty: Bool
    let searching: Bool
    @Binding var filter: HomeInboxFilter
    @Binding var selectionMode: Bool
    let hasNoAccountChats: Bool
    let visibleIDs: [HomeDestination]
    @Binding var selectedIDs: Set<HomeDestination>
    let bulkBusy: Bool
    @Binding var bulkError: String?
    @Binding var skippedOwnerNotice: String?
    @Binding var showPinLimitNotice: Bool

    var body: some View {
        if let chat, !chat.isGuestAccount, !searching {
            if !baseInboxIsEmpty {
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
}

struct HomeGuestOrPostClaimBannerView: View {
    let chat: ChatSession?
    let authentication: AuthenticationManager
    let showsFundingBanner: Bool
    let developerLookupBusy: Bool
    let developerLookupError: String?
    let onSaveAccount: () -> Void
    let onStartDeveloperLookup: () -> Void

    var body: some View {
        if authentication.postClaimPromptAddDeveloper,
            let chat, chat.ready, !chat.isGuestAccount,
            DeveloperContactPolicy.shouldShow(for: chat)
        {
            GuestPostClaimDeveloperCard(
                busy: developerLookupBusy,
                errorMessage: developerLookupError,
                onAdd: {
                    authentication.dismissPostClaimDeveloperPrompt()
                    onStartDeveloperLookup()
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
}

struct HomeInvitationNoticeBannerView: View {
    let notice: String
    let hasPending: Bool
    let onTryAgain: () -> Void
    let onCancelPending: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(notice)
            if hasPending {
                Button("Try again", action: onTryAgain)
                Button("Dismiss invitation", action: onCancelPending)
            } else {
                Button("Dismiss", action: onDismiss)
            }
        }
        .vipiBannerTransition()
    }
}

@MainActor
struct HomeInboxProjectionSupport {
    static func resolveKey(
        chat: ChatSession?,
        groups: GroupsSession?,
        filter: HomeInboxFilter,
        searchQuery: String,
        searchMatched: Set<HomeDestination>?
    ) -> HomeInboxProjectionKey {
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
        return HomeInboxProjectionKey(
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
            searchMatched: searchMatched
        )
    }
}
