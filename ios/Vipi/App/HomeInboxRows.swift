import SwiftUI
import VipiCore

private struct InboxTimestamp: View {
    let milliseconds: Int64
    let showsUnread: Bool
    var isMuted = false
    private var date: Date { Date(timeIntervalSince1970: Double(milliseconds) / 1000) }
    private var dateText: String {
        if Calendar.current.isDateInToday(date) { return date.formatted(date: .omitted, time: .shortened) }
        if let days = Calendar.current.dateComponents(
            [.day], from: Calendar.current.startOfDay(for: date), to: Calendar.current.startOfDay(for: Date())
        ).day, (1...6).contains(days) {
            return date.formatted(.dateTime.weekday(.abbreviated))
        }
        if Calendar.current.component(.year, from: date) != Calendar.current.component(.year, from: Date()) {
            return date.formatted(.dateTime.year().month(.abbreviated).day())
        }
        return date.formatted(.dateTime.month(.abbreviated).day())
    }
    var body: some View {
        Text(dateText).font(.caption)
            .foregroundStyle(showsUnread && !isMuted ? VipiDesign.highlight : VipiDesign.secondary)
            .lineLimit(1).accessibilityLabel(date.formatted(date: .complete, time: .shortened))
    }
}

private struct InboxStatusIcons: View {
    let isPinned: Bool
    let isMuted: Bool
    var isArchived = false

    var body: some View {
        if isPinned || isMuted || isArchived {
            HStack(spacing: 4) {
                if isArchived {
                    Image(systemName: "archivebox")
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                        .accessibilityLabel(Text("Archived"))
                }
                if isMuted {
                    Image(systemName: "bell.slash.fill")
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                        .accessibilityLabel(Text("Muted"))
                }
                if isPinned {
                    Image(systemName: "pin.fill")
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                        .accessibilityLabel(Text("Pinned"))
                }
            }
        }
    }
}

private struct InboxUnreadIndicator: View {
    let realUnread: Int
    let manualUnread: Bool
    let isMuted: Bool

    var body: some View {
        let badgeBackground = isMuted ? VipiPalette.color(.subdued) : VipiDesign.highlight
        let badgeForeground = isMuted ? VipiDesign.secondary : VipiDesign.onHighlight
        if realUnread > 0 {
            InboxUnreadBadge(
                count: realUnread,
                backgroundColor: badgeBackground,
                foregroundColor: badgeForeground,
                accessibilityLabelText: String(localized: "\(realUnread) unread messages")
            )
            .vipiBadgePopTransition()
        } else if manualUnread {
            Circle()
                .fill(isMuted ? VipiDesign.secondary.opacity(0.65) : VipiDesign.highlight)
                .frame(width: 11, height: 11)
                .frame(minWidth: 20, minHeight: 24)
                .accessibilityLabel(Text("Unread"))
                .vipiBadgePopTransition()
        }
    }
}

struct HomeGroupInboxRow: View {
    let group: GroupSnapshot
    let summary: GroupInboxSummary?
    let groups: GroupsSession
    var listPrefs = ChatListPrefs()
    @Environment(\.dynamicTypeSize) private var textSize
    private var unread: Int { summary?.unread ?? 0 }
    private var showsUnread: Bool {
        ChatListRules.showsUnread(realUnread: unread, manualUnread: listPrefs.manual_unread)
    }
    var body: some View {
        HStack(spacing: 14) {
            ContactAvatar(peer: group.id, name: group.title, size: 46, isGroup: true)
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(group.title).font(.body.weight(showsUnread ? .semibold : .medium))
                        .foregroundStyle(VipiDesign.ink).lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                        .layoutPriority(1)
                    ConversationStreakBadge(
                        vault: groups.store.vault, scope: .group, id: group.id, revision: groups.revision)
                    Spacer(minLength: 0)
                    InboxStatusIcons(
                        isPinned: listPrefs.isPinned, isMuted: listPrefs.muted, isArchived: listPrefs.archived)
                    if !textSize.isAccessibilitySize, let latest = summary?.latest {
                        InboxTimestamp(
                            milliseconds: latest.timestamp, showsUnread: showsUnread, isMuted: listPrefs.muted
                        )
                        .fixedSize()
                    }
                }
                if textSize.isAccessibilitySize, let latest = summary?.latest {
                    InboxTimestamp(
                        milliseconds: latest.timestamp, showsUnread: showsUnread, isMuted: listPrefs.muted)
                }
                HStack(alignment: .top, spacing: 6) {
                    Group {
                        if let line = summary?.latest?.line, !line.isEmpty {
                            Text(verbatim: line)
                        } else {
                            Text("\(group.effectiveMemberCount) people")
                        }
                    }
                    .font(.subheadline.weight(showsUnread ? .medium : .regular))
                    .foregroundStyle(showsUnread ? VipiDesign.ink : VipiDesign.secondary)
                    .lineLimit(textSize.isAccessibilitySize ? 3 : 2)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentTransition(.opacity)
                    .vipiAnimation(
                        VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: summary?.latest?.line
                    )
                    InboxUnreadIndicator(
                        realUnread: unread, manualUnread: listPrefs.manual_unread, isMuted: listPrefs.muted)
                }
                .vipiBadgePopAnimation(visible: showsUnread, value: showsUnread ? max(1, unread) : 0)
            }
        }.padding(.vertical, 14).contentShape(Rectangle()).accessibilityElement(children: .combine)
    }
}

/// Tiny subtle muted indicator shown beside peers who do not have a full account yet.
/// Uses zero pill background and never exposes clinical guest terminology to users.
struct NoAccountPeerIcon: View {
    var size: CGFloat = 12

    var body: some View {
        Image(systemName: "person.crop.circle.dashed")
            .font(.system(size: size, weight: .regular))
            .foregroundStyle(VipiDesign.secondary)
            .accessibilityLabel(Text("No account yet"))
            .accessibilityIdentifier("peer-no-account-icon")
    }
}

struct HomeConversationRow: View {
    var vault: MessageVault? = nil
    var revision = 0
    var jpeg: Data? = nil
    let name: String
    var thread: ChatThread
    var callMeRecord: CallMeActiveRecord? = nil
    var listPrefs = ChatListPrefs()
    var isNoAccountPeer = false
    let owner: ConversationImmersion?
    let expectedPair: TranslationPair
    @Environment(\.dynamicTypeSize) private var textSize
    private var showsUnread: Bool {
        ChatListRules.showsUnread(realUnread: thread.unread, manualUnread: listPrefs.manual_unread)
    }
    @ViewBuilder private var timestamp: some View {
        if let latest = thread.latest {
            InboxTimestamp(milliseconds: latest.createdAt, showsUnread: showsUnread, isMuted: listPrefs.muted)
        }
    }
    var body: some View {
        HStack(alignment: .center, spacing: 14) {
            ContactAvatar(peer: thread.peer, name: name, size: 46, jpeg: jpeg)
            VStack(alignment: .leading, spacing: 5) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    HStack(alignment: .center, spacing: 4) {
                        Text(name).font(.body.weight(showsUnread ? .semibold : .medium))
                            .foregroundStyle(VipiDesign.ink).lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                            .layoutPriority(1)
                        if isNoAccountPeer {
                            NoAccountPeerIcon()
                        }
                    }
                    ConversationStreakBadge(vault: vault, scope: .direct, id: thread.peer, revision: revision)
                    Spacer(minLength: 0)
                    InboxStatusIcons(
                        isPinned: listPrefs.isPinned, isMuted: listPrefs.muted, isArchived: listPrefs.archived)
                    if !textSize.isAccessibilitySize { timestamp.fixedSize(horizontal: true, vertical: false) }
                }
                if textSize.isAccessibilitySize { timestamp }
                CallMeInboxBadge(record: callMeRecord, peer: thread.peer)
                HStack(alignment: .top, spacing: 6) {
                    if let latest = thread.latest {
                        if latest.outgoing { MessageDeliveryMark(state: latest.state) }
                        HomeMessagePreview(
                            owner: owner, message: latest, expectedPair: expectedPair, unread: showsUnread
                        )
                        .frame(maxWidth: .infinity, alignment: .leading)
                    } else {
                        Text("Start a conversation").font(.subheadline).foregroundStyle(VipiDesign.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    InboxUnreadIndicator(
                        realUnread: thread.unread, manualUnread: listPrefs.manual_unread, isMuted: listPrefs.muted)
                }
                .vipiBadgePopAnimation(visible: showsUnread, value: showsUnread ? max(1, thread.unread) : 0)
            }
        }.padding(.vertical, 14).contentShape(Rectangle())
            .accessibilityElement(children: .combine)
    }
}

/// A list row displays the same account-owned completed message as its chat.
/// Scroll visibility, rather than non-lazy VStack appearance, owns resident pins.
struct HomeMessagePreview: View {
    let owner: ConversationImmersion?
    let message: ChatItem
    let expectedPair: TranslationPair
    var unread = false
    var body: some View {
        Group {
            if let callMe = message.callMe, callMe.action == .request {
                let label = "📞 " + String(localized: "Call me") + " · " + callMe.localizedWindowSummary
                Text(verbatim: callMe.topic.map { "\(label) — \($0)" } ?? label)
                    .contentTransition(.opacity)
            } else if let owner, owner.pair == expectedPair {
                let identity = owner.identity(messageID: message.id.uuidString, text: message.text)
                VisibleHomeMessagePreview(owner: owner, identity: identity).id(identity)
            } else {
                Text(message.text)
                    .contentTransition(.opacity)
            }
        }
        .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: owner?.pair == expectedPair)
        .lineLimit(2).font(.subheadline.weight(unread ? .medium : .regular))
        .foregroundStyle(unread ? VipiDesign.ink : VipiDesign.secondary)
        .accessibilityIdentifier("chat-preview-" + message.id.uuidString.lowercased())
    }
}

private struct VisibleHomeMessagePreview: View {
    let owner: ConversationImmersion
    let identity: ImmersionRequestIdentity
    @State private var visible = false
    @State private var pinned = false
    private var displayed: String {
        guard let value = owner.translation(for: identity) else { return identity.text }
        if let guide = owner.reading(for: value) { return guide }
        return value.readingState?.status == .notNeeded ? value.practiceText : identity.text
    }
    private func releasePin() {
        if pinned {
            owner.releaseVisible(identity)
            pinned = false
        }
    }
    var body: some View {
        Text(displayed)
            .contentTransition(.opacity)
            .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: displayed)
            .onScrollVisibilityChange(threshold: 0.01) { onScreen in
                visible = onScreen
                if onScreen, !pinned {
                    owner.retainVisible(identity)
                    pinned = true
                } else if !onScreen {
                    releasePin()
                }
            }
            .task(id: visible ? identity : nil) {
                guard visible else { return }
                _ = await owner.translatedMessage(for: identity)
            }
            .onDisappear {
                visible = false
                releasePin()
            }
    }
}

/// Lightweight borderless inbox row matching real conversation geometry (46pt circle icon,
/// clean title + crisp single-line subtitle, optional sibling dismiss `×`).
struct HomeInboxActionRow: View {
    let systemImage: String
    let title: String
    let subtitle: String
    var busy = false
    var errorMessage: String? = nil
    var noticeMessage: String? = nil
    let rowIdentifier: String
    var dismissIdentifier: String? = nil
    let action: () -> Void
    var onDismiss: (() -> Void)? = nil
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        HStack(alignment: .center, spacing: 4) {
            Button(action: action) {
                HStack(alignment: .center, spacing: 14) {
                    if !textSize.isAccessibilitySize {
                        Group {
                            if busy {
                                ProgressView().controlSize(.small).tint(VipiDesign.highlight)
                            } else {
                                Image(systemName: systemImage)
                                    .font(.system(size: 19, weight: .semibold))
                                    .foregroundStyle(VipiDesign.highlight)
                            }
                        }
                        .frame(width: 46, height: 46)
                        .background(VipiDesign.highlight.opacity(0.12), in: Circle())
                        .accessibilityHidden(true)
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: title)
                            .font(.body.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                        Text(verbatim: subtitle)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                        if let noticeMessage, !noticeMessage.isEmpty {
                            Text(verbatim: noticeMessage)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        if let errorMessage, !errorMessage.isEmpty {
                            Text(verbatim: errorMessage)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.destructiveText)
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("\(rowIdentifier)-error")
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.vertical, 14)
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle(scale: 0.99))
            .disabled(busy)
            .accessibilityIdentifier(rowIdentifier)

            if let onDismiss {
                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Dismiss"))
                .accessibilityIdentifier(dismissIdentifier ?? "\(rowIdentifier)-dismiss")
            }
        }
        .accessibilityElement(children: .contain)
    }
}

extension ChatSession {
    var groupComposeSession: GroupsSession? {
        guard ready, !needsReauthentication, !isGuestAccount else { return nil }
        return groups
    }
    var groupCandidates: [ChatProfile] {
        contacts.values.filter { !blockedPeers.contains($0.id) && !isMessageRequest($0.id) }
    }
}
