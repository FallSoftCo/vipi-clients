import SwiftUI
import VipiCore

extension GroupMessage {
    var hasVoiceOnlyPlaceholder: Bool {
        ChatItem.isVoiceOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasPhotoOnlyPlaceholder: Bool {
        ChatItem.isPhotoOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasVideoOnlyPlaceholder: Bool {
        ChatItem.isVideoOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasFileOnlyPlaceholder: Bool {
        ChatItem.isFileOnlyPlaceholder(text: text, attachments: attachments)
    }
    var hasMediaOnlyPlaceholder: Bool {
        ChatItem.isMediaOnlyPlaceholder(text: text, attachments: attachments)
    }
}

extension GroupConversationView {
    func authorName(_ id: UUID) -> String {
        id == groups.account
            ? String(localized: "You")
            : (group?.members.first { $0.id == id }?.display_name ?? groups.savedSenderName(groupID, person: id)
                ?? String(localized: "Group member"))
    }

    func startReply(_ message: GroupMessage) {
        guard message.delivery != .withheld else { return }
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
            ui.actionDraft.reply = .quoting(id: message.id, sender: message.sender, text: message.text)
        }
        ui.composing = true
    }

    func actionMetadata(
        _ message: GroupMessage,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        let target = MessageActionTarget(
            id: message.id, sender: message.sender,
            quote: .quoting(id: message.id, sender: message.sender, text: message.text))
        let entries = messageReactions(message)
        let canReport =
            message.sender != groups.account && message.delivery == .received
            && !message.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let isSaved = ui.savedMessageIDs.contains(message.id)
        let outgoing = message.sender == groups.account
        let displayedTime = Date(timeIntervalSince1970: Double(message.createdAt) / 1000).formatted(
            date: .omitted, time: .shortened)
        let etiquetteNote: String? =
            outgoing
            ? EtiquetteTimeCopy.senderMicroLabel(etiquette: message.etiquette, silent: message.silent == true)
            : EtiquetteTimeCopy.receiverEarlyHeldLabel(
                etiquette: message.etiquette, heldUntilMs: message.heldUntilMs, nowMs: chat.now)
        let metaState: String = {
            switch message.delivery {
            case .queued, .sending: return "queued"
            case .accepted: return "accepted"
            case .failed: return "failed"
            case .expired: return "expired"
            case .membershipChanged, .identityChanged: return "failed"
            case .withheld: return "queued"
            case .received: return "delivered"
            }
        }()
        return MessageActionFooter(
            target: target, account: groups.account, entries: entries,
            allowReaction: groups.isActive(groupID) && [.accepted, .received].contains(message.delivery)
                && (group?.isV2 == true
                    || group?.members.filter({ $0.id != groups.account }).allSatisfy({ $0.chat_features_version == 1 })
                        == true),
            metadataLabel: status(message), name: authorName,
            outgoing: outgoing, copyText: message.text,
            onReport: canReport
                ? {
                    ui.reporting = HumanReportSelection(
                        peer: message.sender, peerName: sender(message), groupMessage: message)
                } : nil,
            isSaved: isSaved,
            onToggleSave: message.delivery != .withheld ? { toggleSaveGroupMessage(message) } : nil,
            onRemind: message.delivery != .withheld
                ? { preset in scheduleGroupReminder(message, preset: preset) } : nil,
            onPinDecision: isActiveMember && message.delivery != .withheld && message.collabObj == nil
                && !message.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? { ui.collab.beginPinDecision(from: message.text, messageID: message.id) } : nil,
            onGrammar: message.delivery != .withheld && resolvedGrammar != nil
                ? {
                    withVipiAnimation(
                        VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                    ) {
                        ui.overlayRegistry.inlineGrammarMessageID = message.id
                    }
                } : nil,
            overlayRegistry: ui.overlayRegistry,
            reply: { startReply(message) },
            react: { emoji in
                guard let group else { throw GroupsFailure.notMember }
                _ = try await groups.sendReaction(group, target: message, emoji: emoji)
            }, selected: Bindable(ui).selectedActions
        ) {
            VipiMessageMetadataRow(
                messageID: message.id,
                state: metaState,
                outgoing: outgoing,
                displayedTime: displayedTime,
                isSaved: isSaved,
                showMutedBell: outgoing && (message.silent == true || message.etiquette?.mode == .silent),
                etiquetteNote: etiquetteNote
            )
            .foregroundStyle(VipiDesign.messageSecondary(outgoing))
        }
    }

    private func quotedGroupExcerpt(original: GroupMessage?, reply: ChatFeatures.Reply) -> (String, String?) {
        let cached = original.flatMap { ui.immersion.cachedTranslation($0.text, messageID: $0.renderID) }
        guard let cached else { return (original?.text ?? reply.excerpt, nil) }
        if state.immersionMode == .fullMessages {
            return (cached.practiceReading ?? cached.practiceText, cached.inputLanguage)
        }
        if let words = cached.words, !words.isEmpty {
            let showReading = cached.readingState?.status == .available && cached.practiceReading != nil
            let rendered = showReading ? (cached.practiceReading ?? cached.practiceText) : cached.practiceText
            let isolated =
                ImmersionBidi.isolateInsertedRanges(
                    text: rendered,
                    highlights: WordReplacement.ranges(words, reading: showReading),
                    dominantLanguage: cached.inputLanguage,
                    practiceLanguage: cached.practiceLanguage
                ).text
            return (isolated, cached.inputLanguage)
        }
        let fallback =
            cached.practiceReading
            ?? cached.presentation.speech(source: state.knownLanguage, target: state.targetLanguage)
            .map(\.text).joined()
        return (fallback, cached.inputLanguage)
    }

    @ViewBuilder func replyDecoration(
        _ message: GroupMessage, reply: ChatFeatures.Reply, proxy: ScrollViewProxy
    ) -> some View {
        let original = messages.first {
            $0.id == reply.message_id && $0.sender == reply.sender_id && $0.delivery != .withheld
        }
        let (text, dominantLanguage) = quotedGroupExcerpt(original: original, reply: reply)
        let jump: (() -> Void)? = original.map { orig in
            {
                ui.jumpBack.recordJump(
                    from: currentGroupReadingAnchorID(),
                    to: orig.id,
                    wasFollowingLatest: ui.followingLatest,
                    source: .quotedReply
                )
                ui.followingLatest = false
                ui.highlightedMessage = orig.id
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    proxy.scrollTo(orig.id, anchor: .center)
                }
                Task {
                    try? await Task.sleep(for: .seconds(1))
                    if ui.highlightedMessage == orig.id { ui.highlightedMessage = nil }
                }
            }
        }
        BubbleQuotedReplyCard(
            author: authorName(reply.sender_id), excerpt: text, dominantLanguage: dominantLanguage
        )
        .contentShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            state.chatReading.setQuoteFrame($0, for: message.renderID, onTap: jump)
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(jump != nil ? .isButton : [])
        .accessibilityAction { jump?() }
        .padding(.horizontal, 6).padding(.top, 4)
    }

    @ViewBuilder func linkDecoration(_ message: GroupMessage) -> some View {
        let preview = message.features?.link_preview
        let activeTrip =
            (isActiveMember && message.delivery != .withheld && message.collabObj == nil)
            ? ui.groupActiveTripsSnapshot.first : nil
        let placeSuggestion: TripPlaceSuggestion? =
            activeTrip != nil
            ? TripPlaceSuggestion.detect(
                previewURL: preview?.url,
                previewTitle: preview?.title,
                messageText: message.text
            )
            : nil

        if preview != nil || placeSuggestion != nil {
            VStack(alignment: .leading, spacing: 6) {
                if let preview {
                    ImmersionLinkPreviewRow(
                        preview: preview, messageID: message.renderID, immersion: ui.immersion,
                        reading: state.chatReading
                    )
                }
                if let suggestion = placeSuggestion, let trip = activeTrip {
                    AddPlaceToTripPill(suggestion: suggestion, activeTripTitle: trip.title) {
                        ui.collab.openAddPlaceToTrip(suggestion)
                    }
                }
            }
            .padding(.horizontal, 6)
        }
    }

    func messageReactions(_ message: GroupMessage) -> [MessageReactions.Entry] {
        ui.groupReactionsSnapshot[message.id] ?? []
    }

    private func requestGroupTranslationPairs(_ pairs: [TranslationPair]) {
        ui.bindDownloadCompletion()
        ui.downloadCoordinator.request(pairs: pairs)
    }

    private func groupReactionOverlay(
        _ message: GroupMessage,
        outgoing: Bool,
        reactionEntries: [MessageReactions.Entry],
        allowReaction: Bool,
        showRestingCornerHint: Bool,
        isCornerArming: Bool,
        isActionTarget: Bool
    ) -> TopOuterReactionOverlay {
        let hasReactions = reactionEntries.contains(where: { $0.emoji != nil })
        let onTap: (() -> Void)? =
            (message.delivery != .withheld && allowReaction) ? { ui.selectedActions = message.id } : nil
        return TopOuterReactionOverlay(
            outgoing: outgoing,
            badge: hasReactions
                ? AnyView(
                    AppliedReactionsBadge(
                        targetID: message.id, account: groups.account,
                        entries: reactionEntries, allowReaction: allowReaction, name: authorName,
                        onOpenBar: { ui.selectedActions = message.id })) : nil,
            showRestingCornerHint: showRestingCornerHint && !isActionTarget,
            isCornerArming: isCornerArming && !isActionTarget,
            onTapReactionCorner: onTap,
            onReactionCueFrame: { frame in
                state.chatReading.setReactionCueFrame(frame, for: message.id)
            }
        )
    }

    private func groupGrammarZoomModifier(
        _ message: GroupMessage,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> GrammarPinchZoomModifier {
        let isInlineOpen = ui.overlayRegistry.inlineGrammarMessageID == message.id && resolvedGrammar != nil
        let isFullOpen = ui.overlayRegistry.grammarSheet?.id == message.id
        let zoomLevel: GrammarZoomLevel =
            isFullOpen ? .fullSheet : (isInlineOpen ? .inlineGloss : .resting)
        return GrammarPinchZoomModifier(
            level: zoomLevel,
            isAvailable: resolvedGrammar != nil,
            onExpandInline: {
                ui.overlayRegistry.inlineGrammarMessageID = message.id
                state.gestureCoach.markLearnedPinchForGrammar()
            },
            onExpandFull: {
                guard let resolved = resolvedGrammar else { return }
                ui.overlayRegistry.inlineGrammarMessageID = message.id
                state.gestureCoach.markLearnedPinchForGrammar()
                ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                    id: message.id,
                    text: resolved.text,
                    language: resolved.language.rawValue,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads
                )
            },
            onCollapseInline: {
                if ui.overlayRegistry.inlineGrammarMessageID == message.id {
                    ui.overlayRegistry.inlineGrammarMessageID = nil
                }
            },
            onCollapseFull: {
                if ui.overlayRegistry.grammarSheet?.id == message.id {
                    ui.overlayRegistry.grammarSheet = nil
                }
            }
        )
    }

    private func registerGroupBubbleFrame(
        _ frame: CGRect,
        message: GroupMessage,
        outgoing: Bool,
        allowReaction: Bool,
        hasRestingCue: Bool,
        hasReactions: Bool
    ) {
        state.chatReading.setBubbleFrame(frame, for: message.renderID)
        if message.delivery != .withheld {
            state.chatReading.registerBubbleAction(
                .init(
                    id: message.id,
                    frame: frame,
                    outgoing: outgoing,
                    allowReaction: allowReaction,
                    hasRestingCue: hasRestingCue,
                    hasAppliedReactions: hasReactions,
                    isVoiceNote: message.hasVoiceOnlyPlaceholder
                ) {
                    ui.selectedActions = message.id
                })
        } else {
            state.chatReading.removeBubbleAction(message.id)
        }
    }

    private func groupBubbleGutter(isInlineGrammarOpen: Bool) -> CGFloat {
        isInlineGrammarOpen ? 20 : 42
    }

    private func groupBubbleMaxWidth(isInlineGrammarOpen: Bool) -> CGFloat? {
        isInlineGrammarOpen ? .infinity : nil
    }

    func messageRow(
        _ message: GroupMessage,
        proxy: ScrollViewProxy,
        showRestingCornerHint: Bool = false,
        burst: GroupBurstFlags = .single
    ) -> some View {
        let outgoing = message.sender == groups.account
        let reactionEntries = messageReactions(message)
        let hasReactions = reactionEntries.contains(where: { $0.emoji != nil })
        let allowReaction =
            groups.isActive(groupID) && [.accepted, .received].contains(message.delivery)
            && (group?.isV2 == true
                || group?.members.filter({ $0.id != groups.account }).allSatisfy({ $0.chat_features_version == 1 })
                    == true)
        let isActionTarget = ui.selectedActions == message.id && message.delivery != .withheld
        let hasRestingCue = showRestingCornerHint && allowReaction && !isActionTarget && !hasReactions
        let isPressed = state.chatReading.pressedMessageID == message.renderID
        let isCornerArming =
            state.chatReading.cornerArmingMessageID == message.id && message.delivery != .withheld
        let canReport =
            !outgoing && message.delivery == .received
            && !message.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let groupGrammar =
            message.delivery != .withheld ? resolvedGroupGrammar(message) : nil
        let isInlineGrammarOpen =
            ui.overlayRegistry.inlineGrammarMessageID == message.id && groupGrammar != nil
        let gutter = groupBubbleGutter(isInlineGrammarOpen: isInlineGrammarOpen)
        let bubbleShape = VipiMessageBubbleShape(outgoing: outgoing)
        let bubbleContent = HStack(alignment: .center, spacing: 4) {
            if outgoing { Spacer(minLength: gutter) }
            if outgoing, let sideStatus = groupOutgoingSideStatus(message) {
                sideStatus
                    .padding(.top, (!outgoing && burst.showSenderName) ? 1 : 8)
            }
            Group {
                if message.delivery == .withheld {
                    VStack(alignment: .leading, spacing: 6) {
                        if message.withheldReason == "changed" {
                            Text(
                                "The people in this group changed before this message arrived. Ask \(sender(message)) to send it again."
                            ).font(.body).padding(.horizontal, 12).padding(.top, 10)
                            Button("Ask sender to resend") {
                                ui.text = "\(sender(message)), could you send your last message again?"
                                groups.saveDraft(groupID, ui.text)
                            }.padding(.horizontal, 12).padding(.bottom, 10)
                        } else {
                            Text(
                                "An admin needs to confirm who’s in this group before this message can open. It is saved securely on this device."
                            ).font(.body).padding(.horizontal, 12).padding(.top, 10)
                            Button("Review group approval") { ui.showInfo = true }
                                .padding(.horizontal, 12).padding(.bottom, 10)
                        }
                    }
                } else {
                    BubbleFooterColumnLayout(outgoing: outgoing, spacing: 2) {
                        if let reply = message.features?.reply {
                            replyDecoration(message, reply: reply, proxy: proxy)
                                .layoutValue(key: BubbleStretchesWidthKey.self, value: true)
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            linkDecoration(message)
                            messageBodyContent(
                                message, outgoing: outgoing, canReport: canReport, resolvedGrammar: groupGrammar)
                        }
                        .frame(
                            maxWidth: groupBubbleMaxWidth(isInlineGrammarOpen: isInlineGrammarOpen),
                            alignment: .leading
                        )
                        .layoutValue(key: BubbleStretchesWidthKey.self, value: isInlineGrammarOpen)
                        actionMetadata(message, resolvedGrammar: groupGrammar)
                            .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                    }
                }
            }
            .modifier(MessageBubbleSurface(outgoing: outgoing))
            .overlay {
                let highlighted = ui.highlightedMessage == message.id
                ZStack {
                    bubbleShape.fill(
                        VipiDesign.focus.opacity(
                            highlighted ? 0.12 : (isPressed ? (outgoing ? 0.08 : 0.06) : 0)
                        )
                    )
                    bubbleShape.strokeBorder(VipiDesign.focus.opacity(highlighted ? 0.42 : 0), lineWidth: 1.5)
                    ReactionCornerBubbleGlow(shape: bubbleShape, outgoing: outgoing, isArming: isCornerArming)
                }
                .allowsHitTesting(false)
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.25), value: highlighted)
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isPressed)
            }
            .onGeometryChange(for: CGRect.self) {
                $0.frame(in: .global)
            } action: { frame in
                registerGroupBubbleFrame(
                    frame,
                    message: message,
                    outgoing: outgoing,
                    allowReaction: allowReaction,
                    hasRestingCue: hasRestingCue,
                    hasReactions: hasReactions
                )
            }
            .modifier(
                groupReactionOverlay(
                    message,
                    outgoing: outgoing,
                    reactionEntries: reactionEntries,
                    allowReaction: allowReaction,
                    showRestingCornerHint: showRestingCornerHint,
                    isCornerArming: isCornerArming,
                    isActionTarget: isActionTarget
                )
            )
            .padding(.top, (!outgoing && burst.showSenderName) ? 1 : 8)
            .scaleEffect(
                reduceMotion ? 1.0 : (isActionTarget ? 1.02 : (isCornerArming ? 1.01 : (isPressed ? 0.985 : 1.0))),
                anchor: isCornerArming ? (outgoing ? .topLeading : .topTrailing) : .center
            )
            .shadow(
                color: isActionTarget
                    ? .black.opacity(0.24)
                    : (isCornerArming ? VipiDesign.highlight.opacity(0.14) : .clear),
                radius: isActionTarget ? 14 : (isCornerArming ? 6 : 0),
                y: isActionTarget ? 4 : (isCornerArming ? 2 : 0)
            )
            .animation(
                reduceMotion ? nil : (isActionTarget ? VipiMotion.snappy : VipiMotion.exitFast),
                value: isActionTarget
            )
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isPressed)
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isCornerArming)
            .modifier(
                MessageSwipeActions(
                    outgoing: outgoing,
                    reply: { startReply(message) },
                    actions: { if message.delivery != .withheld { ui.selectedActions = message.id } })
            )
            .onChange(
                of: ChatReadingState.BubbleActionState(
                    allowReaction: allowReaction,
                    hasRestingCue: hasRestingCue,
                    hasAppliedReactions: hasReactions
                )
            ) { _, actionState in
                state.chatReading.updateBubbleActionState(
                    message.id,
                    allowReaction: actionState.allowReaction,
                    hasRestingCue: actionState.hasRestingCue,
                    hasAppliedReactions: actionState.hasAppliedReactions
                )
            }
            .id(message.id)
            .onScrollVisibilityChange(threshold: 0.5) { visible in
                if visible { ui.visibleMessages.insert(message.id) } else { ui.visibleMessages.remove(message.id) }
                if visible && scenePhase == .active { groups.markRead(groupID, visible: [message.id]) }
            }
            .onDisappear {
                state.chatReading.removeBubbleAction(message.id)
                state.chatReading.removeReactionCueFrame(for: message.id)
                state.chatReading.removeBubbleFrame(for: message.renderID)
                state.chatReading.removeQuoteFrame(for: message.renderID)
                ui.overlayRegistry.items.removeValue(forKey: message.id)
            }
            if !outgoing { Spacer(minLength: gutter) }
        }
        .vipiAnimation(VipiMotion.smooth, reduced: VipiMotion.reducedFade, value: isInlineGrammarOpen)
        .contentShape(Rectangle())
        .modifier(groupGrammarZoomModifier(message, resolvedGrammar: groupGrammar))
        if outgoing {
            return AnyView(bubbleContent)
        } else {
            return AnyView(
                VipiGroupIncomingOuterFrame(
                    senderID: message.sender,
                    senderName: sender(message),
                    burst: burst
                ) {
                    bubbleContent
                }
            )
        }
    }

    private func groupOutgoingSideStatus(_ message: GroupMessage) -> AnyView? {
        guard message.sender == groups.account else { return nil }
        if [.queued, .failed].contains(message.delivery) {
            let isFailure = message.delivery == .failed
            return AnyView(
                QuietBubbleSideStatusButton(
                    tone: isFailure ? .failed : .queued,
                    accessibilityLabelText: isFailure
                        ? String(localized: "Couldn’t send to everyone. Tap to retry.")
                        : String(localized: "Waiting to send. Tap to retry."),
                    identifier: "group-retry-" + message.id.uuidString,
                    disabled: groups.busy
                ) {
                    Task { await groups.retry(message) }
                }
            )
        }
        if [.membershipChanged, .identityChanged].contains(message.delivery) {
            return AnyView(
                Menu {
                    Button("Copy to draft", systemImage: "doc.on.doc") {
                        ui.text = message.text
                        groups.saveDraft(groupID, ui.text)
                    }
                    Button("Review group info", systemImage: "person.3") {
                        ui.showInfo = true
                    }
                } label: {
                    Image(systemName: "exclamationmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(VipiDesign.destructiveText.opacity(0.92))
                        .frame(width: 30, height: 30)
                        .background(VipiDesign.destructiveText.opacity(0.12), in: Circle())
                        .overlay(
                            Circle().strokeBorder(VipiDesign.destructiveText.opacity(0.24), lineWidth: 0.75)
                        )
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel(String(localized: "Not sent. Review group or copy to draft."))
                .accessibilityIdentifier("group-review-" + message.id.uuidString)
            )
        }
        return nil
    }

    @ViewBuilder
    private func groupVoiceCaptionSection(
        _ message: GroupMessage,
        outgoing: Bool,
        canReport: Bool,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        let canOffer = groups.isActive(groupID) && message.delivery != .withheld
        if canOffer,
            let voiceAttachment = (message.attachments ?? []).first(where: { $0.kind == .voice })
        {
            if message.hasVoiceOnlyPlaceholder,
                ui.overlayRegistry.inlineGrammarMessageID == message.id,
                let resolved = resolvedGrammar
            {
                let gText = resolved.text
                let gLang = resolved.language.rawValue
                GrammarZoomInlineView(
                    text: gText,
                    language: gLang,
                    messageID: message.renderID,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads,
                    inBubble: true,
                    onExpandFull: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                                id: message.id,
                                text: gText,
                                language: gLang,
                                speech: ui.speech,
                                allowCellularDownloads: state.allowCellularDownloads
                            )
                        }
                    },
                    onCollapse: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.inlineGrammarMessageID = nil
                        }
                    }
                )
                .environment(\.vipiOutgoingMessage, outgoing)
                .padding(.horizontal, 6).padding(.top, 2)
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(
                            with: .scale(
                                scale: 0.96,
                                anchor: outgoing ? .bottomTrailing : .bottomLeading
                            )
                        )
                )
            } else {
                VoiceNoteTranscriptRow(
                    manifest: voiceAttachment,
                    outgoing: outgoing,
                    available: chat.canOpenGroupMedia(groupID: groupID),
                    isTrusted: canOffer,
                    captionsEnabled: state.voiceNoteCaptionsEnabled,
                    vault: groups.store.vault,
                    immersion: ui.immersion,
                    knownLanguage: state.knownLanguage,
                    targetLanguage: languageSelection.target,
                    speech: ui.speech,
                    paused: ui.scrolling || (ui.composing && !ui.text.isEmpty) || scenePhase != .active,
                    onVoiceHelp: { ui.voiceHelp = true },
                    onTranslationSetup: { pair in
                        requestGroupTranslationPairs([pair])
                    },
                    onReport: canReport
                        ? {
                            ui.reporting = HumanReportSelection(
                                peer: message.sender, peerName: sender(message), groupMessage: message)
                        } : nil,
                    playback: ui.autoplay,
                    accessibilityMessageContext: sender(message) + ". " + status(message),
                    onCaptionResolved: { text, _ in
                        if ui.voiceCaptionTexts[voiceAttachment.id] != text {
                            ui.voiceCaptionTexts[voiceAttachment.id] = text
                        }
                    }
                ) {
                    ui.speech.stop()
                    return try await chat.openGroupMedia(voiceAttachment, groupID: groupID)
                }
            }
        }
    }

    func resolvedGroupGrammar(_ message: GroupMessage) -> (text: String, language: GrammarLanguage)? {
        let sourceText: String
        let lookupID: String
        if message.hasVoiceOnlyPlaceholder {
            guard groups.isActive(groupID), message.delivery != .withheld,
                state.voiceNoteCaptionsEnabled,
                let voice = (message.attachments ?? []).first(where: { $0.kind == .voice })
            else { return nil }
            let caption =
                ui.voiceCaptionTexts[voice.id]
                ?? VoiceNoteTranscriptCore.sanitizeTranscriptPreview(voice.transcript_preview)
            guard let caption, !caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                return nil
            }
            sourceText = caption
            lookupID = "voice-\(voice.id)"
        } else if !message.hasMediaOnlyPlaceholder {
            sourceText = message.text
            lookupID = message.renderID
        } else {
            return nil
        }
        let cached = ui.immersion.cachedTranslation(sourceText, messageID: lookupID)
        return GrammarLanguageDetector.resolveTarget(
            rawText: sourceText,
            cachedPracticeText: cached?.practiceText,
            cachedPracticeLanguage: cached?.practiceLanguage,
            cachedInputLanguage: cached?.inputLanguage,
            targetLanguage: languageSelection.target,
            knownLanguage: state.knownLanguage
        )
    }

    @ViewBuilder
    private func groupAttachmentsSection(_ message: GroupMessage, outgoing: Bool) -> some View {
        let attachments = message.attachments ?? []
        let mediaAvailable = chat.canOpenGroupMedia(groupID: groupID)
        VipiMessageAttachmentsBody(
            attachments: attachments,
            messageID: message.id,
            text: message.text,
            hasPhotoOnlyPlaceholder: message.hasPhotoOnlyPlaceholder,
            outgoing: outgoing,
            available: mediaAvailable,
            isMessageRequest: false,
            senderName: sender(message),
            timestamp: Date(timeIntervalSince1970: Double(message.createdAt) / 1000),
            vault: groups.store.vault,
            immersion: ui.immersion,
            speech: ui.speech,
            knownLanguage: state.knownLanguage,
            targetLanguage: languageSelection.target,
            autoAdvance: ui.voiceAutoAdvance,
            onVoiceFinished: { attachmentID, rate in
                handleGroupVoiceNoteFinished(attachmentID: attachmentID, rate: rate)
            },
            onSplitReceipt: { receipt in
                ui.collab.receiptSplitSeed = receipt
                ui.collab.showTabSplitSheet = true
            },
            loadPhotoThumbnail: { photo in
                await chat.loadGroupPhotoThumbnail(photo, groupID: groupID)
            },
            loadVideoThumbnail: { video in
                await chat.loadGroupVideoThumbnail(video, groupID: groupID)
            },
            viewPhoto: { photo in
                try await chat.viewGroupPhoto(photo, groupID: groupID)
            },
            openMedia: { attachment in
                try await chat.openGroupMedia(attachment, groupID: groupID)
            }
        )
    }

    private func handleGroupVoiceNoteFinished(attachmentID: String, rate: Float) {
        let entries = messages.map { msg in
            VoiceTimelineEntry(
                messageID: msg.id,
                voiceAttachmentID: (msg.attachments ?? []).first(where: { $0.kind == .voice })?.id
            )
        }
        guard let next = VoicePlaybackResumeStore.nextConsecutiveVoiceNote(after: attachmentID, in: entries) else {
            return
        }
        ui.voiceAutoAdvance.requestPlay(attachmentID: next.attachmentID, rate: rate)
    }

    func evaluateGroupWalkieAutoplay(_ items: [GroupMessage]) {
        guard !items.isEmpty else { return }
        if !ui.walkieAutoplaySeeded {
            ui.walkieAutoplay.markAllPlayed(items.map(\.id))
            ui.walkieAutoplaySeeded = true
            return
        }
        let previouslySeen = ui.walkieAutoplay.snapshot()
        let freshItems = items.filter { !previouslySeen.contains($0.id) }
        guard !freshItems.isEmpty else { return }

        let isForeground = scenePhase == .active && ui.conversationActive
        let isCallActive = !AudioSessionCoordinator.canStartNonCallAudio()
        let isGroupMuted = groups.cachedPreferences(groupID).muted
        let gate = AloneTimeLocalStore.currentSanctuaryGate()
        let nowMs = chat.now

        var walkieToPlay: GroupMessage?
        for message in freshItems {
            let isSanctuaryBlocked = !gate.allowsIncomingRing(
                from: message.sender.uuidString.lowercased(),
                nowMs: nowMs
            )
            let isSilent = message.silent == true || message.etiquette?.mode == .silent
            let isHeld = message.heldUntilMs.map { $0 > nowMs } == true
            let eligible =
                !isGroupMuted && !isHeld && !ui.voice.active && message.delivery == .received
                && WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                    text: message.text,
                    attachments: message.attachments,
                    isOutgoing: message.sender == groups.account,
                    isForeground: isForeground,
                    isVoiceCallActive: isCallActive,
                    isSanctuaryBlocked: isSanctuaryBlocked,
                    isMessageRequest: false,
                    isBlocked: chat.blockedPeers.contains(message.sender),
                    isSilent: isSilent,
                    messageID: message.id,
                    playedIDs: ui.walkieAutoplay.snapshot()
                )
            ui.walkieAutoplay.markPlayed(message.id)
            if eligible {
                walkieToPlay = message
            }
        }

        guard let target = walkieToPlay,
            let voiceAttachment = (target.attachments ?? []).first(where: { $0.kind == .voice })
        else { return }
        let speaker = sender(target)
        ui.activeWalkieSpeakerName = speaker
        let attachmentID = voiceAttachment.id
        let vaultRef = groups.store.vault
        let durationHint = Double(voiceAttachment.durationMillis ?? 0) / 1_000.0
        let startEpoch = VoiceWaveformStore.currentPurgeEpoch
        let targetGroupID = groupID
        let uiRef = ui
        ui.voiceNotePlayback.startAutoPlay(
            attachmentID: attachmentID,
            messageID: target.id,
            senderName: speaker,
            durationHint: durationHint,
            initialPosition: 0,
            rate: 1.0,
            savePosition: { pos, total in
                VoicePlaybackResumeStore.save(
                    attachmentID: attachmentID, positionSeconds: pos, durationSeconds: total, vault: vaultRef)
            },
            clearPosition: {
                VoicePlaybackResumeStore.clear(attachmentID: attachmentID, vault: vaultRef)
            },
            onWaveform: { peaks in
                VoiceWaveformStore.save(
                    peaks, attachmentID: attachmentID, vault: vaultRef, expectedEpoch: startEpoch)
            },
            onFinished: { [weak uiRef] rate in
                if uiRef?.activeWalkieSpeakerName == speaker {
                    uiRef?.activeWalkieSpeakerName = nil
                }
                handleGroupVoiceNoteFinished(attachmentID: attachmentID, rate: rate)
            }
        ) {
            uiRef.speech.stop()
            return try await chat.openGroupMedia(voiceAttachment, groupID: targetGroupID)
        }
    }

    @ViewBuilder
    private func messageBodyContent(
        _ message: GroupMessage,
        outgoing: Bool,
        canReport: Bool,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        let hasAttachments = !(message.attachments ?? []).isEmpty
        if hasAttachments {
            groupAttachmentsSection(message, outgoing: outgoing)
        }
        if message.hasVoiceOnlyPlaceholder {
            groupVoiceCaptionSection(
                message, outgoing: outgoing, canReport: canReport, resolvedGrammar: resolvedGrammar)
        } else if message.collabObj != nil {
            groupVoiceCaptionSection(message, outgoing: outgoing, canReport: canReport, resolvedGrammar: nil)
            groupCollabAttachmentCard(message)
        } else if !message.hasMediaOnlyPlaceholder {
            groupVoiceCaptionSection(message, outgoing: outgoing, canReport: canReport, resolvedGrammar: nil)
            if ui.overlayRegistry.inlineGrammarMessageID == message.id,
                let resolved = resolvedGrammar
            {
                let gText = resolved.text
                let gLang = resolved.language.rawValue
                GrammarZoomInlineView(
                    text: gText,
                    language: gLang,
                    messageID: message.renderID,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads,
                    inBubble: true,
                    onExpandFull: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                                id: message.id,
                                text: gText,
                                language: gLang,
                                speech: ui.speech,
                                allowCellularDownloads: state.allowCellularDownloads
                            )
                        }
                    },
                    onCollapse: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.inlineGrammarMessageID = nil
                        }
                    }
                )
                .environment(\.vipiOutgoingMessage, outgoing)
                .padding(.horizontal, 6).padding(.top, 6)
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(
                            with: .scale(
                                scale: 0.96,
                                anchor: outgoing ? .bottomTrailing : .bottomLeading
                            )
                        )
                )
            } else {
                ConversationImmersionText(
                    text: message.text, id: message.renderID, immersion: ui.immersion,
                    speech: ui.speech,
                    paused: ui.scrolling || (ui.composing && !ui.text.isEmpty) || scenePhase != .active,
                    metadata: nil,
                    onVoiceHelp: { ui.voiceHelp = true },
                    onTranslationSetup: { pair in
                        requestGroupTranslationPairs([pair])
                    },
                    onReport: canReport
                        ? {
                            ui.reporting = HumanReportSelection(
                                peer: message.sender, peerName: sender(message), groupMessage: message)
                        } : nil,
                    playback: ui.autoplay,
                    accessibilityMessageContext: sender(message) + ". " + status(message)
                )
                .environment(\.vipiOutgoingMessage, outgoing)
                .transition(.opacity)
            }
        } else if !hasAttachments {
            HStack(spacing: 6) {
                Image(
                    systemName: message.hasVoiceOnlyPlaceholder
                        ? "waveform" : (message.hasVideoOnlyPlaceholder ? "video" : "photo"))
                Text(verbatim: message.text)
            }
            .font(.body)
            .foregroundStyle(VipiDesign.messageInk(outgoing))
            .padding(.horizontal, 12)
        }
    }

    func sender(_ message: GroupMessage) -> String {
        if message.sender == groups.account { return String(localized: "You") }
        return group?.members.first { $0.id == message.sender }?.display_name ?? people.first {
            $0.id == message.sender
        }?.display_name ?? groups.savedSenderName(groupID, person: message.sender)
            ?? String(localized: "Group member")
    }

    func status(_ message: GroupMessage) -> String {
        let base: String
        switch message.delivery {
        case .queued, .sending: base = String(localized: "Saved on this device · Waiting to send")
        case .accepted:
            base =
                group?.largeRoomBehavior.perMemberDeliveryReceiptsEnabled == false
                ? String(localized: "Sent")
                : String(localized: "Sent to the group")
        case .failed: base = String(localized: "Couldn’t send to everyone")
        case .expired: base = String(localized: "Not sent · Message expired")
        case .membershipChanged: base = String(localized: "Not sent · Group changed")
        case .identityChanged: base = String(localized: "Not sent · Encryption review needed")
        case .withheld: base = String(localized: "Held · Membership confirmation needed")
        case .received:
            base = Date(timeIntervalSince1970: Double(message.createdAt) / 1000).formatted(
                date: .omitted, time: .shortened)
        }
        let etiquetteNote: String? =
            message.sender == groups.account
            ? EtiquetteTimeCopy.senderMicroLabel(etiquette: message.etiquette, silent: message.silent == true)
            : EtiquetteTimeCopy.receiverEarlyHeldLabel(
                etiquette: message.etiquette, heldUntilMs: message.heldUntilMs, nowMs: chat.now)
        if let etiquetteNote {
            return "\(base) · \(etiquetteNote)"
        }
        return base
    }
}
