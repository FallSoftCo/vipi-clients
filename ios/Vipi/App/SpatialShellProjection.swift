import Foundation
import SwiftUI
import VipiCore

/// Pure UI projection and local broadcast ingestion helpers for `SpatialShellRootView`.
@MainActor
enum SpatialShellProjection {
    static func buildHorizonUiState(
        coordinator: SpatialShellCoordinator,
        chat: ChatSession?,
        fullFillHeightPt: CGFloat = 540,
        compactedRiver: Bool = false,
        expandOverride: CGFloat? = nil
    ) -> LivingHorizonUiState {
        let nowDate = Date()
        let comps = Calendar.current.dateComponents([.hour, .minute, .weekday], from: nowDate)
        let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let isoDay = ((comps.weekday ?? 2) + 5) % 7 + 1
        let zones: [HorizonPresenceZone] = [.cafe, .park, .home, .study, .work]
        let peers: [HorizonPeerPresence] =
            (chat?.threads ?? [])
            .filter { thread in
                guard let chat else { return false }
                return !chat.blockedPeers.contains(thread.peer) && !chat.isMessageRequest(thread.peer)
            }
            .prefix(8)
            .enumerated()
            .map { idx, thread in
                HorizonPeerPresence(
                    peerId: thread.peer.uuidString.lowercased(),
                    displayName: chat?.name(thread.peer) ?? String(thread.peer.uuidString.prefix(6)),
                    zone: zones[idx % zones.count],
                    avatarSlot: idx
                )
            }
        let deck = coordinator.broadcastsStore.currentDeck()
        let bubbles = deck.horizonPreview.topSenderOrbs.enumerated().map { idx, orb in
            HorizonBroadcastBubbleItem(
                senderId: orb.senderId,
                senderName: orb.displayName,
                avatarSlot: idx % 4,
                isFresh: orb.hasUnseen
            )
        }
        var snippets: [String: String] = [:]
        for card in DailyRitualMomentPolicy.floor1BroadcastCards(from: deck) {
            if let sender = DailyRitualMomentPolicy.senderId(for: card),
                snippets[sender] == nil,
                let preview = DailyRitualMomentPolicy.previewSnippet(for: card)
            {
                snippets[sender] = preview
            }
        }
        let rhythm = coordinator.meStore.horizonRhythm
        let nowMs = Int64(nowDate.timeIntervalSince1970 * 1_000)
        let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)
        let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
            nowMs: nowMs,
            localZoneId: TimeZone.current.identifier
        )
        let selfRoutine = MeRoutinePlacementResolver.resolve(
            config: rhythm,
            dayOfWeekIso1To7: isoDay,
            localMinuteOfDay: minuteOfDay,
            nowMs: nowMs,
            activeOverride: coordinator.meStore.activeDailyOverride
        )
        let showSelfOnHorizon =
            !peers.isEmpty
            || coordinator.meStore.hasCompletedFirstRunWizard
            || rhythm.primaryPlaceId != nil
            || !rhythm.homeBuildingId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let selfIdentity: MirrorIdentityDescriptor? =
            showSelfOnHorizon
            ? (coordinator.mirrorVault.state.activeIdentity
                ?? coordinator.mirrorVault.loadOrDefaultIdentity())
            : nil
        return LivingHorizonUiState(
            expandFraction: expandOverride ?? coordinator.horizonExpandFraction,
            fullFillHeightPt: fullFillHeightPt,
            localMinuteOfDay: minuteOfDay,
            aloneTimeActive: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
            activeRitualWindow: ritualWindow.isActive,
            compactedRiver: compactedRiver,
            peers: peers,
            broadcastItems: bubbles,
            broadcastSnippetsBySender: snippets,
            parcelSession: coordinator.parcelSession,
            placeId: selfRoutine.neighborhoodId,
            selfActiveBuildingId: showSelfOnHorizon ? selfRoutine.buildingId : nil,
            selfMirrorIdentity: selfIdentity,
            panOffsetPt: coordinator.horizonPanOffsetPt,
            sessionSeed: daySeed
        )
    }

    static func buildHorizonActions(
        coordinator: SpatialShellCoordinator,
        chat: ChatSession?,
        reduceMotion: Bool,
        callbacks: SpatialShellHostCallbacks,
        onLampTapped: (() -> Void)? = nil
    ) -> LivingHorizonActions {
        LivingHorizonActions(
            onPeerOrbTapped: { rawPeer in
                if let uuid = resolvePeerUUID(rawPeer, chat: chat) {
                    coordinator.returnToChatsForNavigation()
                    callbacks.onOpenPeer(uuid)
                }
            },
            onBroadcastClusterTapped: {
                VipiHaptics.selectionChanged()
                _ = coordinator.openBroadcasts()
            },
            onBroadcastSenderTapped: { senderId in
                VipiHaptics.selectionChanged()
                _ = coordinator.openBroadcasts(focusedSenderId: senderId)
            },
            onWayfinderShimmerTapped: { coordinator.jumpToMe(sideRoom: .centerMe) },
            onToggleHorizonStage: {
                VipiHaptics.selectionChanged()
                if coordinator.currentFloor == .plus05Horizon {
                    coordinator.jumpToChats()
                } else {
                    coordinator.unfoldToHorizon()
                }
            },
            onLampTapped: onLampTapped,
            onPanOffsetChanged: { coordinator.updateHorizonPanOffset($0) },
            parcelActions: HorizonParcelActions(
                onUnwrap: { coordinator.unwrapParcel(reduceMotion: reduceMotion) },
                onSelectCard: { coordinator.selectParcelCard($0) },
                onTryCard: { coordinator.tryParcelCard($0) },
                onDismissPermanently: { coordinator.dismissParcelPermanently() },
                onCompletePermanently: { coordinator.completeParcelPermanently() },
                onAcknowledgeArchiveNote: { coordinator.acknowledgeParcelArchiveNote() }
            )
        )
    }

    static func resolvePeerUUID(_ rawPeer: String, chat: ChatSession?) -> UUID? {
        let trimmed = rawPeer.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "")
        if let direct = UUID(uuidString: trimmed) { return direct }
        return chat?.contacts.values.first { profile in
            profile.username.caseInsensitiveCompare(trimmed) == .orderedSame
                || profile.display_name.caseInsensitiveCompare(trimmed) == .orderedSame
        }?.id
    }

    static func buildTrustedContacts(chat: ChatSession?) -> [MeBotContact] {
        guard let chat else { return [] }
        return chat.acceptedPeers.compactMap { peerId in
            guard !chat.blockedPeers.contains(peerId), let profile = chat.contacts[peerId]
            else { return nil }
            let label = profile.display_name.isEmpty ? profile.username : profile.display_name
            return MeBotContact(
                id: peerId.uuidString.lowercased(),
                displayName: label,
                handle: profile.username,
                trusted: true
            )
        }
    }

    static func evaluateFloorZeroRitualMoment(
        coordinator: SpatialShellCoordinator,
        uiState: LivingHorizonUiState
    ) -> DailyRitualContextualMoment? {
        guard coordinator.authTier == .fullAccount,
            coordinator.horizonExpandFraction < 0.15,
            coordinator.inboxSearchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else { return nil }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        return DailyRitualMomentPolicy.evaluate(
            nowMs: nowMs,
            localZoneId: TimeZone.current.identifier,
            deck: coordinator.broadcastsStore.currentDeck(nowMs: nowMs),
            hasActiveTransitSignal: uiState.commuteDelayMinutes >= 6,
            aloneTimeActive: uiState.aloneTimeActive,
            riverScrollOffsetPt: coordinator.horizonSnapshot.riverScrollOffsetPt,
            dismissedMomentKeys: coordinator.dismissedRitualMomentKeys,
            completedMomentKeys: coordinator.completedRitualMomentKeys
        )
    }

    static func sendFloorZeroRitualMoment(
        _ moment: DailyRitualContextualMoment,
        coordinator: SpatialShellCoordinator,
        chat: ChatSession?
    ) {
        let store = coordinator.broadcastsStore
        let selfId = chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
        let selfName = chat?.profile?.display_name ?? store.selfDisplayName
        let content: BroadcastInnerContent =
            if let kind = moment.ritualKind {
                .greetingRitual(
                    GreetingRitualPayload(
                        ritualKind: kind,
                        sceneId: moment.sceneId,
                        inReplyToBroadcastId: moment.leadReplyToBroadcastId
                    )
                )
            } else {
                .statusNote(
                    StatusNotePayload(
                        text: moment.defaultStatusNote ?? "On my way",
                        moodEmoji: "🚶"
                    )
                )
            }
        Task { @MainActor in
            let published = await CircleBroadcastPublisher.publish(
                content: content, chat: chat, store: store, selfId: selfId, selfName: selfName)
            if published {
                coordinator.completeContextualRitualMoment(moment.momentKey)
            }
        }
    }

    static func ingestLocalBroadcast(
        store: BroadcastsLocalStore,
        selfId: String,
        selfName: String,
        content: BroadcastInnerContent
    ) {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let envelope = BroadcastInnerEnvelope(
            broadcastId: UUID().uuidString.lowercased(),
            sentAtMs: nowMs,
            expiresAtMs: nowMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: content
        )
        _ = store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfId,
                senderDisplayName: selfName,
                envelope: envelope,
                receivedAtMs: nowMs,
                isSeen: true
            ),
            nowMs: nowMs
        )
    }
}
