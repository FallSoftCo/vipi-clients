import SwiftUI

/// Existing group conversations and invitations when the authenticated relay supports them.
struct GroupsHomeView: View {
    let groups: GroupsSession
    let people: [ChatProfile]
    let chat: ChatSession
    let openCreatedGroup: (UUID) -> Void
    let reviewIdentity: (UUID) -> Void
    @State private var creating = false
    private var sortedGroups: [GroupSnapshot] {
        groups.groups.sorted(by: { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending })
    }
    var body: some View {
        List {
            if let notice = groups.notice {
                Section {
                    Text(notice).font(.body)
                    Button("Try again") { Task { await groups.refresh() } }
                }
                .vipiBannerTransition()
            }
            if !groups.invitations.isEmpty {
                let peopleByID = Dictionary(uniqueKeysWithValues: people.map { ($0.id, $0) })
                Section("Invitations") {
                    ForEach(groups.invitations) { invitation in
                        let inviter = HomeGroupInvitationsSection.inviterLabel(
                            for: peopleByID[invitation.invited_by])
                        VStack(alignment: .leading, spacing: 12) {
                            Text(invitation.title).font(.headline)
                            if let inviter {
                                Text(String(localized: "Invited by \(inviter)"))
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            Text(
                                "You’re invited to join. You’ll receive messages sent after you join; earlier messages stay private."
                            ).font(.body)
                            HStack {
                                Button("Join group") { Task { await groups.answer(invitation, accept: true) } }
                                    .buttonStyle(.borderedProminent)
                                Button("Decline") { Task { await groups.answer(invitation, accept: false) } }
                                    .buttonStyle(.bordered)
                            }.disabled(groups.busy)
                        }.padding(.vertical, 8)
                    }
                }
                .vipiBannerTransition()
            }
            Section {
                if groups.busy && !groups.loaded { ProgressView("Loading groups") }
                if groups.groups.isEmpty && !groups.busy {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("No groups yet").font(.title2.bold())
                            .modifier(ScreenSpot(asset: "SpotNewGroup"))
                        Text(
                            "Create a group for up to \(groups.defaultMaxMembers) people, including you. Everyone keeps their own language practice settings."
                        ).font(.body)
                    }.padding(.vertical, 18)
                }
                ForEach(sortedGroups) { group in
                    NavigationLink {
                        GroupConversationView(
                            groups: groups, groupID: group.id, people: people, chat: chat,
                            reviewIdentity: reviewIdentity
                        )
                        .id(group.id)
                    } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text(group.title).font(.headline)
                                ConversationStreakBadge(
                                    vault: groups.store.vault, scope: .group, id: group.id, revision: groups.revision)
                                Spacer()
                                if group.resolvedPushLevel == .muted || groups.preferences(group.id).muted {
                                    Image(systemName: "bell.slash").accessibilityLabel("Muted")
                                }
                            }
                            HStack {
                                Text("\(group.effectiveMemberCount) people").font(.body)
                                let unread = groups.unread(group.id)
                                if unread > 0 {
                                    InboxUnreadBadge(
                                        count: unread,
                                        accessibilityLabelText: String(localized: "\(unread) unread messages")
                                    )
                                    .vipiBadgePopTransition()
                                }
                            }
                            .vipiBadgePopAnimation(visible: groups.unread(group.id) > 0, value: groups.unread(group.id))
                        }.padding(.vertical, 6)
                    }
                }
            }
            if !groups.departedGroups.isEmpty {
                Section("Past groups") {
                    ForEach(groups.departedGroups) { group in
                        NavigationLink {
                            GroupConversationView(
                                groups: groups, groupID: group.id, people: people, chat: chat,
                                reviewIdentity: reviewIdentity
                            )
                            .id(group.id)
                        } label: {
                            VStack(alignment: .leading, spacing: 8) {
                                HStack {
                                    Text(group.title).font(.headline)
                                    ConversationStreakBadge(
                                        vault: groups.store.vault, scope: .group, id: group.id,
                                        revision: groups.revision)
                                }
                                Text("Left group · Messages saved here").font(.body)
                            }
                        }
                    }
                }
            }
        }
        .vipiInboxReorderAnimation(ids: sortedGroups.map(\.id))
        .vipiBannerAnimation(isPresented: groups.notice != nil, value: groups.notice)
        .navigationTitle("Groups")
        .toolbar {
            ToolbarItem(placement: .primaryAction) { Button("New group", systemImage: "plus") { creating = true } }
        }
        .refreshable { await groups.refresh() }.task { await groups.refresh() }
        .sheet(isPresented: $creating) {
            NavigationStack {
                GroupCreateView(groups: groups, drafts: groups.store, people: people, onCreated: openCreatedGroup)
            }
        }
    }
}
