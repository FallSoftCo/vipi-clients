import SwiftUI
import VipiCore

struct ThreadFlowPlansAndPlayPane: View {
    let state: ThreadRightwardFlowUiState
    let onSelectAction: (ThreadPlanPlayActionKind) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Trip Planner & Wayfinder")
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    HStack(spacing: 16) {
                        ThreadFlatActionLink(title: "Wayfind") { onSelectAction(.wayfind) }
                        ThreadFlatActionLink(title: "Share ETA") { onSelectAction(.shareEta) }
                        ThreadFlatActionLink(title: "Arrival Check-In") {
                            onSelectAction(.arrivalCheckIn)
                        }
                    }
                }

                Divider()

                VStack(alignment: .leading, spacing: 10) {
                    Text("Shared Plans & Checklists")
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)

                    if state.planItems.isEmpty {
                        HStack(spacing: 16) {
                            ThreadFlatActionLink(title: "Checklist & Time") {
                                onSelectAction(.checklists)
                            }
                            ThreadFlatActionLink(title: "Tab Split") { onSelectAction(.tabSplit) }
                        }
                    } else {
                        ForEach(state.planItems) { card in
                            planRow(card)
                        }
                    }
                }

                Divider()

                VStack(alignment: .leading, spacing: 10) {
                    Text("Party Games & Surprises")
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)

                    HStack(spacing: 16) {
                        ThreadFlatActionLink(title: "Party Games") { onSelectAction(.partyGames) }
                        ThreadFlatActionLink(title: "Lucky Envelope") {
                            onSelectAction(.luckyEnvelope)
                        }
                        ThreadFlatActionLink(title: "Gift Avatar Pack") {
                            onSelectAction(.giftAvatarPack)
                        }
                    }
                }
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 16)
        }
        .accessibilityIdentifier("thread-pane-plans")
    }

    private func planRow(_ card: ThreadPlanCardItem) -> some View {
        Button {
            onSelectAction(card.kind)
        } label: {
            VStack(spacing: 0) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: card.title)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                        Text(verbatim: card.subtitle)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer()
                    if let meta = card.activeBadgeText {
                        Text(verbatim: meta)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
                .padding(.vertical, 10)
                Divider()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct ThreadFlowMediaRadioCapsulesPane: View {
    let state: ThreadRightwardFlowUiState
    let controller: ThreadRightwardFlowController
    let queues: ThreadMediaQueues
    let presence: LiveRadioPresenceState
    let actions: ThreadRightwardFlowActions

    var body: some View {
        let youtubePlan = YouTubeWatchVideosPlanner.planFromQueue(
            youtubeQueue: queues.youtubeQueue,
            cursorItemId: queues.youtubeCursor?.itemId
        )

        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if presence.activeCount > 0 {
                    ThreadAmbientLiveRadioBanner(presence: presence) {
                        if let target = controller.tuneInLiveRadio(
                            state,
                            queues: queues,
                            presence: presence
                        ) {
                            actions.onTuneInLiveRadio(target)
                        }
                    }
                    Divider()
                }

                if state.musicProvider == .spotify && state.spotifySessionState == .reconnectRequired {
                    ThreadFlatActionLink(title: "Reconnect Spotify") {
                        actions.onReconnectSpotify()
                    }
                }

                Text("Music Queue")
                    .font(.callout.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)

                if queues.musicQueue.isEmpty && queues.youtubeQueue.isEmpty {
                    Text("Shared songs and videos gather here")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                } else {
                    ForEach(queues.musicQueue, id: \.itemId) { item in
                        ThreadFlatMediaQueueRow(
                            item: item,
                            isActiveCursor: queues.musicCursor?.itemId == item.itemId,
                            listenerCount: presence.avatarsByItemId[item.itemId]?.count ?? 0
                        ) {
                            if let out = controller.playMusicFromHere(
                                state,
                                queues: queues,
                                targetItemId: item.itemId
                            ) {
                                actions.onPlayMusicFromHere(out)
                            }
                        }
                    }
                }

                if !queues.youtubeQueue.isEmpty {
                    youtubeSection(youtubePlan: youtubePlan)
                }

                if !state.capsulesAndFieldNotes.isEmpty {
                    Text("Time Capsules & Field Notes")
                        .font(.callout.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .padding(.top, 6)

                    ForEach(state.capsulesAndFieldNotes) { item in
                        capsuleRow(item)
                    }
                }

                if !state.keepsakesAndFiles.isEmpty {
                    keepsakesSection
                }
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 16)
        }
        .accessibilityIdentifier("thread-pane-media")
    }

    @ViewBuilder
    private func youtubeSection(youtubePlan: YouTubeWatchVideosPlan?) -> some View {
        HStack {
            Text("YouTube Queue")
                .font(.callout.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
            Spacer()
            if let youtubePlan {
                ThreadFlatActionLink(title: "Play queue in YouTube") {
                    actions.onSequenceYouTubeQueue(youtubePlan)
                }
            }
        }
        .padding(.top, 6)

        ForEach(queues.youtubeQueue, id: \.itemId) { item in
            ThreadFlatMediaQueueRow(
                item: item,
                isActiveCursor: queues.youtubeCursor?.itemId == item.itemId,
                listenerCount: 0
            ) {
                if let (res, plan) = controller.playYouTubeFromHere(
                    state,
                    queues: queues,
                    targetItemId: item.itemId
                ) {
                    actions.onPlayYouTubeFromHere(res, plan)
                }
            }
        }
    }

    private func capsuleRow(_ item: ThreadCapsuleOrFieldNoteItem) -> some View {
        Button {
            actions.onOpenCapsuleOrFieldNote(item)
        } label: {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Image(
                        systemName: item.isFieldNote
                            ? "location.circle" : (item.isUnlocked ? "lock.open" : "lock")
                    )
                    .foregroundStyle(VipiDesign.secondary)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: item.title)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                        Text(verbatim: item.subtitle)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer()
                    Text(capsuleBadgeKey(item))
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(
                            (item.isFieldNote || item.isUnlocked)
                                ? VipiDesign.highlight : VipiDesign.secondary
                        )
                }
                .padding(.vertical, 10)
                Divider()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func capsuleBadgeKey(_ item: ThreadCapsuleOrFieldNoteItem) -> LocalizedStringKey {
        if item.isFieldNote { return "Wayfind to Field Note" }
        return item.isUnlocked ? "Ready to open" : "Sealed until date"
    }

    private var keepsakesSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Keepsakes & Shared Files")
                .font(.callout.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .padding(.top, 6)
            ForEach(state.keepsakesAndFiles) { fileItem in
                Button {
                    actions.onOpenKeepsakeOrFile(fileItem)
                } label: {
                    VStack(spacing: 0) {
                        HStack {
                            Text(verbatim: fileItem.title)
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.ink)
                            Spacer()
                            Text(verbatim: fileItem.metaLabel)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .padding(.vertical, 10)
                        Divider()
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

private struct ThreadFlatMediaQueueRow: View {
    let item: MediaQueueItem
    let isActiveCursor: Bool
    let listenerCount: Int
    let onPlayFromHere: () -> Void

    private var providerDisplayName: String {
        switch item.link.provider {
        case .spotify: return "Spotify"
        case .appleMusic: return "Apple Music"
        case .youtube: return "YouTube"
        }
    }

    var body: some View {
        let title = item.e2eeMetadata?.title ?? item.link.providerTrackId
        let baseSubtitle = [item.e2eeMetadata?.artist, providerDisplayName]
            .compactMap { $0 }
            .joined(separator: " · ")
        let subtitle = listenerCount > 0 ? "\(baseSubtitle) · \(listenerCount)" : baseSubtitle

        Button(action: onPlayFromHere) {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    if isActiveCursor {
                        Circle()
                            .fill(VipiDesign.highlight)
                            .frame(width: 7, height: 7)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: title)
                            .font(.subheadline.weight(isActiveCursor ? .semibold : .regular))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                        Text(verbatim: subtitle)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                    Spacer()
                    Text("Play from here")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(VipiDesign.highlight)
                }
                .padding(.vertical, 10)
                Divider()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("media-queue-item-\(item.itemId)")
    }
}

private struct ThreadFlatActionLink: View {
    let title: LocalizedStringKey
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(VipiDesign.highlight)
                .lineLimit(1)
                .padding(.vertical, 4)
        }
        .buttonStyle(.plain)
    }
}
