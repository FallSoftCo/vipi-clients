import CryptoKit
import Foundation
import SwiftUI
import VipiCore

extension ConversationImmersion {
    private var linkTitleCachePolicy: String {
        nativeTranslation == nil ? "link-title-1:n" : "link-title-1:c"
    }

    private func linkTitleDurableKey(_ identity: ImmersionRequestIdentity) -> String {
        MessageTranslationCache.key(
            policy: linkTitleCachePolicy,
            messageID: identity.messageID,
            source: identity.source,
            target: identity.target,
            inputLanguage: identity.inputLanguage,
            text: identity.text
        )
    }

    private nonisolated static func loadSavedLinkTitle(
        vault: MessageVault,
        policy: String,
        durableKey: String,
        identity: ImmersionRequestIdentity
    ) -> FullMessageTranslation? {
        guard
            let bytes = try? vault.readTransaction({
                try vault.get("full-message-translation", durableKey)
            }),
            let saved = try? JSONDecoder().decode(MessageTranslationCache.Record.self, from: bytes),
            saved.policy == policy,
            saved.messageID.utf8.elementsEqual(identity.messageID.utf8),
            saved.source == identity.source,
            saved.target == identity.target,
            saved.value.original.utf8.elementsEqual(identity.text.utf8),
            saved.value.practiceLanguage == identity.target,
            saved.value.meaningLanguage == identity.source,
            !saved.value.practiceText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            bytes.count <= FullMessageBudget.recordBytes
        else { return nil }
        return saved.value
    }

    private func savedLinkTitleOffMain(_ identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        guard let vault = cacheVault else { return nil }
        let policy = linkTitleCachePolicy
        let durableKey = linkTitleDurableKey(identity)
        return await Task.detached(priority: .userInitiated) {
            Self.loadSavedLinkTitle(vault: vault, policy: policy, durableKey: durableKey, identity: identity)
        }.value
    }

    private func saveLinkTitle(_ value: FullMessageTranslation, identity: ImmersionRequestIdentity) {
        guard let vault = cacheVault,
            let bytes = try? JSONEncoder().encode(
                MessageTranslationCache.Record(
                    policy: linkTitleCachePolicy,
                    messageID: identity.messageID,
                    source: identity.source,
                    target: identity.target,
                    value: value
                )
            ),
            bytes.count <= FullMessageBudget.recordBytes
        else { return }
        try? vault.transaction {
            try vault.put("full-message-translation", linkTitleDurableKey(identity), bytes)
        }
    }

    private func rememberLinkTitle(_ value: FullMessageTranslation, for identity: ImmersionRequestIdentity) {
        if linkTitles[identity] == nil, linkTitles.count >= memoryCacheLimit, let oldest = linkTitles.keys.first {
            linkTitles.removeValue(forKey: oldest)
        }
        linkTitles[identity] = value
    }

    /// Pure in-memory lookup safe to invoke during `View.body` evaluation.
    func cachedLinkTitle(messageID: String, title: String) -> FullMessageTranslation? {
        guard !closed else { return nil }
        return linkTitles[memoryIdentity(messageID: messageID, text: title)]
    }

    private func existingOrStoredLinkTitle(
        for key: ImmersionRequestIdentity, active: UUID
    ) async -> FullMessageTranslation? {
        if let resident = linkTitles[key] {
            return resident
        }
        guard let stored = await savedLinkTitleOffMain(key) else { return nil }
        guard !closed, active == epoch, !Task.isCancelled else { return nil }
        rememberLinkTitle(stored, for: key)
        return stored
    }

    private func isLinkTitleCurrent(_ active: UUID) -> Bool {
        !closed && active == epoch && !Task.isCancelled
    }

    private func finalizeLinkTitle(
        _ base: FullMessageTranslation,
        for key: ImmersionRequestIdentity,
        active: UUID
    ) async -> FullMessageTranslation? {
        let value = await refreshReading(base, for: key)
        guard isLinkTitleCurrent(active) else { return nil }
        saveLinkTitle(value, identity: key)
        rememberLinkTitle(value, for: key)
        return value
    }

    /// Lazily translates a link preview title strictly via offline local packs without queueing downloads.
    @discardableResult
    func prepareLinkTitle(messageID: String, title: String) async -> FullMessageTranslation? {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !closed, !trimmed.isEmpty, pair.valid, title.utf8.count <= FullMessageBudget.sourceBytes else {
            return nil
        }
        let active = epoch
        let key = identity(messageID: messageID, text: title)
        if let existing = await existingOrStoredLinkTitle(for: key, active: active) {
            guard isLinkTitleCurrent(active) else { return nil }
            if !hasCurrentReadingState(existing) {
                return await finalizeLinkTitle(existing, for: key, active: active)
            }
            return existing
        }

        let groups = await classifiedGroups(in: title, forcedInput: nil)
        guard isLinkTitleCurrent(active) else { return nil }
        let input: String = {
            if groups.count == 1, let single = groups.first {
                return LocalLanguageCatalog.codes.contains(single.language) ? single.language : pair.source
            }
            return pair.source
        }()

        if input == pair.target {
            let meaning = await resolveReverseMeaning(
                title, active: active, timeout: min(fullTranslationTimeout, .seconds(6)), priority: false
            ) { self.isLinkTitleCurrent(active) }
            guard isLinkTitleCurrent(active) else { return nil }
            let base = FullMessageTranslation(
                original: title,
                practiceText: title,
                meaningText: meaning,
                inputLanguage: input,
                practiceLanguage: pair.target,
                meaningLanguage: pair.source
            )
            return await finalizeLinkTitle(base, for: key, active: active)
        }

        let direction = TranslationPair(source: input, target: pair.target)
        guard direction.valid, await modelStatus(direction) == .installed else { return nil }
        guard isLinkTitleCurrent(active) else { return nil }
        do {
            let actual = try await enqueue(
                title,
                pair: direction,
                epoch: active,
                timeout: min(fullTranslationTimeout, .seconds(6)),
                priority: false
            ).trimmingCharacters(in: .whitespacesAndNewlines)
            guard isLinkTitleCurrent(active), !actual.isEmpty, actual.utf8.count <= FullMessageBudget.recordBytes
            else { return nil }
            let base = FullMessageTranslation(
                original: title,
                practiceText: actual,
                meaningText: title,
                inputLanguage: input,
                practiceLanguage: pair.target,
                meaningLanguage: pair.source
            )
            return await finalizeLinkTitle(base, for: key, active: active)
        } catch {
            return nil
        }
    }
}

/// Link preview card displaying the lazily immersed title at rest and revealing
/// the original title cleanly during hold-to-reveal (`showingMeaning == true`).
struct ImmersedLinkCard: View {
    let preview: ChatFeatures.Preview
    let messageID: String
    let immersion: ConversationImmersion
    let reading: ChatReadingState
    var showThumbnail = true
    @State private var translated: FullMessageTranslation?

    private var currentValue: FullMessageTranslation? {
        immersion.cachedLinkTitle(messageID: messageID, title: preview.title) ?? translated
    }

    private var displayedTitle: String {
        guard !preview.title.isEmpty else { return "" }
        guard let value = currentValue else { return preview.title }
        if reading.showingMeaning {
            return value.meaningText
        }
        let graduated = immersion.readingsGraduated(for: value)
        let useNative = graduated ? !reading.nativeScript : reading.nativeScript
        if useNative {
            return value.practiceText
        }
        return immersion.reading(for: value) ?? value.practiceText
    }

    private struct LinkTaskKey: Equatable {
        let messageID: String
        let title: String
        let pair: TranslationPair
        let epoch: UUID
        let availability: LocalLanguageAvailability
    }

    var body: some View {
        let renderedPreview = ChatFeatures.Preview(
            url: preview.url,
            title: displayedTitle,
            thumbnail_jpeg: preview.thumbnail_jpeg
        )
        EmbeddedLinkCard(preview: renderedPreview, showThumbnail: showThumbnail)
            .contentTransition(.opacity)
            .vipiAnimation(VipiMotion.inkCrossfade, reduced: VipiMotion.reducedFade, value: displayedTitle)
            .task(
                id: LinkTaskKey(
                    messageID: messageID,
                    title: preview.title,
                    pair: immersion.pair,
                    epoch: immersion.epoch,
                    availability: immersion.availability
                )
            ) {
                translated = await immersion.prepareLinkTitle(messageID: messageID, title: preview.title)
            }
    }
}

extension FriendConversationView {
    @ViewBuilder func linkDecoration(_ item: ChatItem) -> some View {
        let preview = item.features?.link_preview
        let peerTrustedAndActive =
            !isMessageRequest && !blocked && !chat.changedIdentities.contains(peer) && chat.isTrustedLive(peer)
        let candidateSuggestion: TripPlaceSuggestion? =
            (peerTrustedAndActive && item.collabObj == nil)
            ? TripPlaceSuggestion.detect(
                previewURL: preview?.url,
                previewTitle: preview?.title,
                messageText: item.text
            )
            : nil
        let activeTrip = candidateSuggestion != nil ? directCollabContext?.activeTrips().first : nil
        let placeSuggestion: TripPlaceSuggestion? = activeTrip != nil ? candidateSuggestion : nil

        if preview != nil || placeSuggestion != nil {
            VStack(alignment: .leading, spacing: 6) {
                if let preview {
                    ImmersionLinkPreviewRow(
                        preview: preview, messageID: item.id.uuidString, immersion: ui.immersion,
                        reading: state.chatReading, showThumbnail: peerTrustedAndActive
                    )
                }
                if let suggestion = placeSuggestion, let trip = activeTrip {
                    AddPlaceToTripPill(suggestion: suggestion, activeTripTitle: trip.title) {
                        ui.collab.openAddPlaceToTrip(suggestion)
                    }
                }
            }
            .padding(.horizontal, 6).padding(.top, 6)
        }
    }
}
