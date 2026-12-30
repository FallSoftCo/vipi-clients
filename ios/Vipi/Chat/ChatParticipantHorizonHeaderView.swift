import Foundation
import SwiftUI
import VipiCore

/// Shared floating frosted controls & Horizon resolver used by both 1:1 and Group Chat headers.
struct HorizonHeaderInputs {
    let selfUserId: String
    let selfDisplayName: String
    let selfPlaceId: String
    let selfActiveBuildingId: String?
    let selfMirrorIdentity: MirrorIdentityDescriptor?
    let participants: [ParticipantHorizonMember]
}

@MainActor
func resolveDirectHorizonInputs(
    chat: ChatSession,
    peer: UUID,
    isMessageRequest: Bool,
    blocked: Bool
) -> HorizonHeaderInputs {
    let meStore = MeSpaceStore.activeInstanceOrNull()
    let rhythm = meStore?.horizonRhythm ?? MeHorizonRhythmConfig()
    let nowDate = Date()
    let comps = Calendar.current.dateComponents([.hour, .minute, .weekday], from: nowDate)
    let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
    let isoDay = ((comps.weekday ?? 2) + 5) % 7 + 1
    let selfRoutine = MeRoutinePlacementResolver.resolve(
        config: rhythm,
        dayOfWeekIso1To7: isoDay,
        localMinuteOfDay: minuteOfDay,
        nowMs: Int64(nowDate.timeIntervalSince1970 * 1_000),
        activeOverride: meStore?.activeDailyOverride
    )
    let selfIdentity = MirrorLocalVault.shared.currentOrRandomIdentity()
    let selfId = chat.profile?.id.uuidString.lowercased() ?? "self"
    let rawSelfName = chat.profile?.display_name ?? ""
    let selfName = rawSelfName.isEmpty ? "You" : rawSelfName
    let participants: [ParticipantHorizonMember] =
        (isMessageRequest || blocked)
        ? []
        : [
            ParticipantHorizonMember(
                userId: peer.uuidString.lowercased(),
                displayName: chat.name(peer)
            )
        ]
    return HorizonHeaderInputs(
        selfUserId: selfId,
        selfDisplayName: selfName,
        selfPlaceId: selfRoutine.neighborhoodId,
        selfActiveBuildingId: selfRoutine.buildingId,
        selfMirrorIdentity: selfIdentity,
        participants: participants
    )
}

@MainActor
func resolveDirectPeerQuietCue(
    chat: ChatSession,
    peer: UUID,
    isMessageRequest: Bool,
    blocked: Bool,
    nowMs: Int64? = nil,
    localeIdentifier: String = Locale.current.identifier
) -> HorizonPeerQuietCue? {
    guard !isMessageRequest, !blocked else { return nil }
    let trust = chat.etiquetteTrustContext(direct: peer)
    guard trust.canShareOrAcceptProfileHints else { return nil }
    return HorizonPeerQuietCue.resolve(
        peerName: chat.name(peer),
        peerRoutineHint: chat.peerRoutineHint(direct: peer),
        peerTimeZoneID: chat.peerTimezoneHint(direct: peer)?.tz,
        trust: trust,
        nowMs: nowMs ?? chat.now,
        localeIdentifier: localeIdentifier
    )
}

/// Compact floating frosted language / immersion / autoplay controls inside the Horizon capsule.
struct HorizonCompactThreadControlsView: View {
    let mode: ImmersionMode
    let autoplay: Bool
    let toggleMode: () -> Void
    let toggleAutoplay: () -> Void
    let language: ConversationLanguageSelection
    var onDownloadRequested: ((String) -> Void)?

    @State private var choosingLanguage = false

    var body: some View {
        HStack(spacing: 0) {
            Button {
                choosingLanguage = true
            } label: {
                Text(language.target.prefix(2).uppercased())
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Practice language")
            .accessibilityIdentifier("conversation-language")

            Button(action: toggleMode) {
                Image(systemName: mode == .fullMessages ? "water.waves" : "circle.dotted")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .background {
                GeometryReader { proxy in
                    Color.clear.preference(
                        key: ImmersionToggleFramePreferenceKey.self,
                        value: proxy.frame(in: .global)
                    )
                }
            }
            .accessibilityLabel(mode == .fullMessages ? "Full messages" : "New words")
            .accessibilityIdentifier("conversation-immersion-mode")

            Button(action: toggleAutoplay) {
                Image(systemName: autoplay ? "speaker.wave.2.fill" : "speaker.slash")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(autoplay ? "Autoplay on" : "Autoplay off")
            .accessibilityIdentifier("conversation-autoplay")
        }
        .sheet(isPresented: $choosingLanguage) {
            NavigationStack {
                LanguageSelectionView(
                    title: "Practice language",
                    selection: Binding(
                        get: { language.target },
                        set: { selected in
                            language.select(selected)
                            onDownloadRequested?(selected)
                        }),
                    choices: VipiLanguage.initial, localName: true, practiceSource: language.source
                )
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { choosingLanguage = false }
                    }
                }
            }
        }
    }
}

/// Legacy wrapper kept for non-header call sites.
struct DirectParticipantHorizonHeaderView: View {
    let chat: ChatSession
    let peer: UUID
    let isMessageRequest: Bool
    let blocked: Bool

    var body: some View {
        if !isMessageRequest && !blocked {
            let inputs = resolveDirectHorizonInputs(
                chat: chat, peer: peer, isMessageRequest: isMessageRequest, blocked: blocked)
            ParticipantChatHorizonBannerView(
                selfUserId: inputs.selfUserId,
                selfDisplayName: inputs.selfDisplayName,
                selfPlaceId: inputs.selfPlaceId,
                selfActiveBuildingId: inputs.selfActiveBuildingId,
                selfMirrorIdentity: inputs.selfMirrorIdentity,
                participants: inputs.participants,
                onPublishBroadcast: { content, store in
                    await CircleBroadcastPublisher.publish(
                        content: content, chat: chat, store: store,
                        selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
                },
                onSyncBroadcasts: { store in
                    await CircleBroadcastPublisher.sync(chat: chat, store: store, force: true)
                },
                onDownloadVoiceCiphertext: {
                    CircleBroadcastPublisher.makeVoiceCiphertextDownloader(for: chat)
                },
                onPublishRealVoicePostcard: { sourceURL, durationMs, waveform, store in
                    await CircleBroadcastPublisher.publishVoicePostcardMedia(
                        sourceURL: sourceURL, durationMs: durationMs, waveform: waveform,
                        chat: chat, store: store, selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
                },
                onRoutePrivateDmReply: { peerId, stub, store in
                    CircleBroadcastPublisher.dispatchPrivateDmReply(
                        peerId: peerId, stub: stub, chat: chat, store: store)
                }
            )
        }
    }
}
