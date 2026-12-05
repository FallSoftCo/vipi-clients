import SwiftUI

/// Existing group conversations and invitations when the authenticated relay supports them.
struct GroupsHomeView: View {
    let groups: GroupsSession
    let people: [ChatProfile]
    let chat: ChatSession
    let openCreatedGroup: (UUID) -> Void
    let reviewIdentity: (UUID) -> Void
    @State private var creating = false
    var body: some View {
        List {
            if let notice = groups.notice {
                Section {
                    Text(notice).font(.body)
                    Button("Try again") { Task { await groups.refresh() } }
                }
            }
            if !groups.invitations.isEmpty {
                Section("Invitations") {
                    ForEach(groups.invitations) { invitation in
                        VStack(alignment: .leading, spacing: 12) {
                            Text(invitation.title).font(.headline)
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
            }
            Section {
                if groups.busy && !groups.loaded { ProgressView("Loading groups") }
                if groups.groups.isEmpty && !groups.busy {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("No groups yet").font(.title2.bold())
                            .modifier(ScreenSpot(asset: "SpotNewGroup"))
                        Text(
                            "Create a group for up to 16 people, including you. Everyone keeps their own language practice settings."
                        ).font(.body)
                    }.padding(.vertical, 18)
                }
                ForEach(
                    groups.groups.sorted(by: { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
                    )
                ) { group in
                    NavigationLink {
                        GroupConversationView(
                            groups: groups, groupID: group.id, people: people, chat: chat,
                            reviewIdentity: reviewIdentity)
                    } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text(group.title).font(.headline)
                                ConversationStreakBadge(
                                    vault: groups.store.vault, scope: .group, id: group.id, revision: groups.revision)
                                Spacer()
                                if GroupsUpgrade.muteDeliveryQualified && groups.preferences(group.id).muted {
                                    Image(systemName: "bell.slash").accessibilityLabel("Muted")
                                }
                            }
                            HStack {
                                Text("\(group.members.count) people").font(.body)
                                if groups.unread(group.id) > 0 {
                                    Text("\(groups.unread(group.id)) unread").font(.body.bold()).foregroundStyle(
                                        VipiDesign.accent)
                                }
                            }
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
                                reviewIdentity: reviewIdentity)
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
        }.navigationTitle("Groups")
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
