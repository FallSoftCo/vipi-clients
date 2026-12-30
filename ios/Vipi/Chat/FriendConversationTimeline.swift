import SwiftUI
import VipiCore

extension FriendConversationView {
    private var hasActiveCallMeBanner: Bool {
        !blocked && !isMessageRequest
            && (ui.activeCallMeSnapshot != nil || chat.voiceCalls?.missedCallFollowUpPeer == peer)
    }

    private var hasVisibleDecisionPin: Bool {
        directCollabContext != nil
            && ui.activeDecisionsSnapshot.contains { !ui.collab.dismissedDecisionIDs.contains($0.decisionID) }
    }

    @ViewBuilder private var compactTopStatusPill: some View {
        if hasTopStatusItems {
            HStack(spacing: 12) {
                if chat.changedIdentities.contains(peer) {
                    Button("Review changed keys", systemImage: "lock.trianglebadge.exclamationmark") {
                        ui.showSecurityNumber = true
                    }
                    .accessibilityIdentifier("peer-identity-review")
                }
                if let notice = messageNotice {
                    Button {
                        ui.showMessageStatus = true
                    } label: {
                        statusLabel("Message status", symbol: "exclamationmark.circle")
                    }.accessibilityHint(notice).accessibilityIdentifier("conversation-notice")
                }
            }
            .font(.subheadline)
            .padding(.horizontal, 12).padding(.vertical, 2)
            .background(VipiDesign.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            .padding(.horizontal, 18)
            .padding(.top, 4)
            .vipiBannerTransition()
        }
    }

    var topStatusBanner: some View {
        let callMeActive = hasActiveCallMeBanner
        let decisionPinActive = hasVisibleDecisionPin
        return VStack(spacing: 4) {
            if callMeActive {
                directCallMeStickyBanner
                if let toast = ui.qolToast {
                    ConversationQoLToastBanner(
                        message: toast.message,
                        showOpenSettings: toast.showOpenSettings,
                        onDismiss: { ui.qolToast = nil }
                    )
                    .vipiBannerTransition()
                } else {
                    compactTopStatusPill
                }
            } else {
                compactTopStatusPill
                LanguageSwitchDownloadHost(coordinator: ui.downloadCoordinator)
                    .padding(.horizontal, 18)
                if let toast = ui.qolToast {
                    ConversationQoLToastBanner(
                        message: toast.message,
                        showOpenSettings: toast.showOpenSettings,
                        onDismiss: { ui.qolToast = nil }
                    )
                    .vipiBannerTransition()
                } else if decisionPinActive {
                    directDecisionPinStrip
                }
            }
        }
        .vipiBannerAnimation(isPresented: hasTopStatusItems, value: hasTopStatusItems)
        .frame(maxWidth: .infinity)
        .fixedSize(horizontal: false, vertical: true)
        .layoutPriority(1)
    }

    var hasTopStatusItems: Bool {
        chat.changedIdentities.contains(peer) || messageNotice != nil
    }

    var hasInlineStripBelowHorizon: Bool {
        hasActiveCallMeBanner || hasTopStatusItems || hasVisibleDecisionPin
            || ui.qolToast != nil || ui.voiceNotePlayback.activeAttachmentID != nil
    }

    private func requestDirectTranslationPairs(_ pairs: [TranslationPair]) {
        ui.bindDownloadCompletion()
        ui.downloadCoordinator.request(pairs: pairs)
    }

    var coachTargetMessageID: UUID? {
        guard !isMessageRequest, !blocked else { return nil }
        let isCrossLanguage =
            SlangTranslationAugmenter.canonicalLanguage(state.knownLanguage)
            != SlangTranslationAugmenter.canonicalLanguage(languageSelection.target)
        guard isCrossLanguage else { return nil }
        return ui.messages.last(where: {
            !$0.outgoing && !$0.hasMediaOnlyPlaceholder
                && $0.callMe == nil && $0.paymentRequest == nil && $0.collabObj == nil
        })?.id
    }

    private func isDirectCoachSuppressed(hasVisibleForeignMessage: Bool) -> Bool {
        ui.deepStuckTracker.suppressesCoachTooltip(
            deepModeActive: state.immersionMode == .fullMessages,
            dismissed: state.gestureCoach.deepImmersionTooltipDismissed
                || DeepImmersionTooltipStore.isDismissed(),
            blocked: blocked,
            isMessageRequest: isMessageRequest,
            hasVisibleForeignMessage: hasVisibleForeignMessage
        )
    }

    private func grammarZoomLevel(for itemID: UUID, isInlineGrammarOpen: Bool) -> GrammarZoomLevel {
        if ui.overlayRegistry.grammarSheet?.id == itemID { return .fullSheet }
        return isInlineGrammarOpen ? .inlineGloss : .resting
    }

    private func directGrammarZoomModifier(
        _ item: ChatItem,
        resolvedGrammar: (text: String, language: GrammarLanguage)?,
        isInlineGrammarOpen: Bool
    ) -> GrammarPinchZoomModifier {
        GrammarPinchZoomModifier(
            level: grammarZoomLevel(for: item.id, isInlineGrammarOpen: isInlineGrammarOpen),
            isAvailable: resolvedGrammar != nil,
            onExpandInline: {
                ui.overlayRegistry.inlineGrammarMessageID = item.id
                state.gestureCoach.markLearnedPinchForGrammar()
            },
            onExpandFull: {
                guard let resolved = resolvedGrammar else { return }
                ui.overlayRegistry.inlineGrammarMessageID = item.id
                state.gestureCoach.markLearnedPinchForGrammar()
                ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                    id: item.id,
                    text: resolved.text,
                    language: resolved.language.rawValue,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads
                )
            },
            onCollapseInline: {
                if ui.overlayRegistry.inlineGrammarMessageID == item.id {
                    ui.overlayRegistry.inlineGrammarMessageID = nil
                }
            },
            onCollapseFull: {
                if ui.overlayRegistry.grammarSheet?.id == item.id {
                    ui.overlayRegistry.grammarSheet = nil
                }
            }
        )
    }

    var timeline: some View {
        let canBottomAnchorInitial = ui.messages.count > 4
        let sizeAnchorOwnsResize = ui.followingLatest && ui.canAnchorBottomResize
        return ScrollView {
            LazyVStack(spacing: 10) {
                if isMessageRequest {
                    MessageRequestInfoBanner(
                        peer: peer, name: chat.name(peer), username: chat.contacts[peer]?.username,
                        sharedGroups: chat.sharedGroupTitles(peer))
                }
                if ui.earlierAvailable {
                    Button("Earlier messages", action: earlier)
                        .font(.footnote)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(VipiDesign.canvas, in: Capsule())
                        .contentShape(Capsule())
                }
                if ui.loaded && ui.messages.isEmpty {
                    VipiEmptyTimelineCard(
                        title: "Just between you two",
                        subtitle: "Say hello. Your messages are end-to-end encrypted."
                    )
                    .padding(.top, 12)
                }
                let dayStarts = TimelineDayGrouping.dividerIDs(for: ui.messages, id: \.id, date: messageDate)
                let restingHintID = restingReactionCornerMessageID
                let activeCoachTargetID = coachTargetMessageID
                ForEach(ui.messages) { item in
                    let reactionEntries = messageReactions(item)
                    let hasReactions = reactionEntries.contains { $0.emoji != nil }
                    let allowReaction = ui.supportsReactions && ["accepted", "delivered", "read"].contains(item.state)
                    let canReact = !isMessageRequest && allowReaction
                    let showRestingCue = item.id == restingHintID && canReact && !hasReactions
                    let isActionTarget = ui.selectedActions == item.id && !isMessageRequest
                    VStack(spacing: 10) {
                        if let digest = ui.unreadDigest, digest.firstUnreadMessageID == item.id {
                            UnreadDigestCard(
                                digest: digest,
                                onJump: { targetID, targetTs in
                                    jumpToMessage(id: targetID, timestampMs: targetTs, source: .digest)
                                },
                                onDismiss: {
                                    withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                                        ui.unreadDigest = nil
                                    }
                                }
                            )
                        }
                        if dayStarts.contains(item.id) {
                            TimelineDayDivider(
                                date: messageDate(item), targetLanguage: languageSelection.target,
                                showingMeaning: state.chatReading.showingMeaning)
                        }
                        let directGrammar =
                            !isMessageRequest ? resolvedDirectGrammar(item) : nil
                        let isInlineGrammarOpen =
                            ui.overlayRegistry.inlineGrammarMessageID == item.id && directGrammar != nil
                        MessageBubbleRow(
                            outgoing: item.outgoing,
                            highlighted: ui.highlightedMessage == item.id,
                            isActionTarget: isActionTarget,
                            isPressed: state.chatReading.pressedMessageID == item.id.uuidString,
                            isCornerArming: state.chatReading.cornerArmingMessageID == item.id,
                            showRestingCornerHint: item.id == restingHintID,
                            onBubbleFrame: { frame in
                                state.chatReading.setBubbleFrame(frame, for: item.id.uuidString)
                                if !isMessageRequest {
                                    state.chatReading.registerBubbleAction(
                                        .init(
                                            id: item.id,
                                            frame: frame,
                                            outgoing: item.outgoing,
                                            allowReaction: allowReaction,
                                            hasRestingCue: showRestingCue && !isActionTarget,
                                            hasAppliedReactions: hasReactions,
                                            isVoiceNote: item.hasVoiceOnlyPlaceholder
                                        ) { ui.selectedActions = item.id })
                                }
                            },
                            onTapReactionCorner: canReact ? { ui.selectedActions = item.id } : nil,
                            onReactionCueFrame: { frame in
                                state.chatReading.setReactionCueFrame(frame, for: item.id)
                            },
                            topOuterBadge: hasReactions
                                ? AnyView(
                                    AppliedReactionsBadge(
                                        targetID: item.id, account: chat.profile?.id ?? UUID(),
                                        entries: reactionEntries, allowReaction: canReact,
                                        name: authorName,
                                        onOpenBar: { if !isMessageRequest { ui.selectedActions = item.id } })) : nil,
                            leadingSideAccessory: outgoingDeliveryRetrySideIndicator(for: item)
                        ) {
                            BubbleFooterColumnLayout(outgoing: item.outgoing, spacing: 2) {
                                if let reply = item.features?.reply {
                                    replyDecoration(item, reply: reply)
                                        .layoutValue(key: BubbleStretchesWidthKey.self, value: true)
                                }
                                VStack(alignment: .leading, spacing: 6) {
                                    linkDecoration(item)
                                    directAttachmentsSection(item)
                                    if item.hasVoiceOnlyPlaceholder {
                                        directVoiceCaptionSection(item, resolvedGrammar: directGrammar)
                                    } else {
                                        directVoiceCaptionSection(item, resolvedGrammar: nil)
                                        directMessageBodyContent(item, resolvedGrammar: directGrammar)
                                    }
                                }
                                .frame(maxWidth: isInlineGrammarOpen ? .infinity : nil, alignment: .leading)
                                .layoutValue(key: BubbleStretchesWidthKey.self, value: isInlineGrammarOpen)
                                Group {
                                    if isMessageRequest {
                                        rowMetadata(item)
                                    } else if item.hasVoiceOnlyPlaceholder {
                                        voiceNoteMetadata(item, resolvedGrammar: directGrammar)
                                    } else {
                                        actionMetadata(item, resolvedGrammar: directGrammar)
                                    }
                                }
                                .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                            }
                        }
                        .vipiAnimation(VipiMotion.smooth, reduced: VipiMotion.reducedFade, value: isInlineGrammarOpen)
                        .contentShape(Rectangle())
                        .modifier(
                            directGrammarZoomModifier(
                                item, resolvedGrammar: directGrammar, isInlineGrammarOpen: isInlineGrammarOpen)
                        )
                        .modifier(
                            MessageSwipeActions(
                                outgoing: item.outgoing,
                                reply: { if !isMessageRequest { startReply(item) } },
                                actions: { if !isMessageRequest { ui.selectedActions = item.id } })
                        )
                        .onChange(
                            of: ChatReadingState.BubbleActionState(
                                allowReaction: canReact,
                                hasRestingCue: showRestingCue && !isActionTarget,
                                hasAppliedReactions: hasReactions
                            )
                        ) { _, actionState in
                            state.chatReading.updateBubbleActionState(
                                item.id,
                                allowReaction: actionState.allowReaction,
                                hasRestingCue: actionState.hasRestingCue,
                                hasAppliedReactions: actionState.hasAppliedReactions
                            )
                        }
                        .id(item.id)
                        .onGeometryChange(for: CGRect.self) {
                            $0.frame(in: .global)
                        } action: { frame in
                            messageFrames[item.id] = frame
                            reportVisibleMessages()
                            settleModeAnchor()
                            if item.id == ui.messages.last?.id { settleMeasuredLatest() }
                        }
                        .onDisappear {
                            messageFrames.removeValue(forKey: item.id)
                            state.chatReading.removeBubbleAction(item.id)
                            state.chatReading.removeReactionCueFrame(for: item.id)
                            state.chatReading.removeBubbleFrame(for: item.id.uuidString)
                            state.chatReading.removeQuoteFrame(for: item.id.uuidString)
                            ui.overlayRegistry.items.removeValue(forKey: item.id)
                            reportVisibleMessages()
                        }
                        .qualificationRowGeometry(messageID: item.id, outgoing: item.outgoing)
                        .onGeometryChange(for: CGRect.self) { proxy in
                            proxy.frame(in: .named("conversation-timeline"))
                        } action: { frame in
                            if item.id == ui.messages.first?.id { firstMessageFrame = frame }
                            if item.id == ui.pageAnchorID { pageAnchorFrame = frame }
                            if item.id == ui.textSizeAnchorID { textSizeAnchorFrame = frame }
                        }
                        directRowBottomAccessories(for: item)
                        if item.id == activeCoachTargetID {
                            let suppressed = isDirectCoachSuppressed(hasVisibleForeignMessage: true)
                            AnchoredGestureTooltip(
                                coach: state.gestureCoach,
                                reading: state.chatReading,
                                mode: state.immersionMode,
                                nativeLanguageCode: state.knownLanguage,
                                composing: ui.composing,
                                voiceActive: ui.voice.active,
                                suppressedByHeaderTooltip: suppressed
                            )
                        }
                    }
                    .zIndex(isActionTarget ? 10 : 0)
                    .vipiMessageInsertionTransition(active: ui.animateMessageInsertions, outgoing: item.outgoing)
                }
                let peerTypingVisible = chat.isPeerTyping(peer) && ui.conversationActive
                Group {
                    if peerTypingVisible {
                        TypingIndicatorBubble()
                            .id("peer-typing")
                            .transition(
                                reduceMotion
                                    ? .opacity
                                    : .opacity
                                        .combined(with: .scale(scale: 0.92, anchor: .bottomLeading))
                                        .combined(with: .move(edge: .bottom))
                            )
                            .onGeometryChange(for: CGRect.self) {
                                $0.frame(in: .global)
                            } action: { frame in
                                peerTypingFrame = frame
                                settleMeasuredLatest()
                            }
                            .onDisappear {
                                peerTypingFrame = .zero
                                settleMeasuredLatest()
                            }
                    }
                }
                .animation(
                    reduceMotion
                        ? VipiMotion.reducedFade
                        : (peerTypingVisible ? VipiMotion.smooth : VipiMotion.exitFast),
                    value: peerTypingVisible
                )
                Color.clear.frame(height: 8).id(Self.bottomScrollID)
            }.scrollTargetLayout(
                isEnabled: ui.followingLatest || ui.pageRestore != nil || ui.textSizeRestore != nil
                    || ui.quoteJump != nil
            ).padding(.top, 10).frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
        }.contentMargins(.horizontal, 18, for: .scrollContent)
            .contentMargins(
                .top,
                hasInlineStripBelowHorizon ? 0 : ParticipantChatHorizonPolicy.messageFadeOverlapPt,
                for: .scrollContent
            )
            .padding(.top, hasInlineStripBelowHorizon ? 0 : -ParticipantChatHorizonPolicy.messageFadeOverlapPt)
            .mask(HorizonMessageFadeMask())
            .clipped()
            .scrollDismissesKeyboard(.interactively)
            .accessibilityIdentifier("conversation-timeline")
            .coordinateSpace(name: "conversation-timeline")
            .onGeometryChange(for: CGRect.self) {
                $0.frame(in: .global)
            } action: { frame in
                timelineFrame = frame
                reportVisibleMessages()
            }
            .qualificationScrollGeometry(composing: ui.composing)
            .modifier(DirectScrollPositionModifier(controller: ui.scrollController))
            .defaultScrollAnchor(canBottomAnchorInitial ? .bottom : nil, for: .initialOffset)
            .defaultScrollAnchor(sizeAnchorOwnsResize ? .bottom : nil, for: .sizeChanges)
            .onScrollPhaseChange { _, phase in
                applyScrollPhase(phase)
                // A lazy row may finish measuring during a programmatic
                // scroll. Its height change was intentionally not followed
                // while moving; settle that new bottom once motion ends.
                if phase == .idle, ui.followingLatest, !ui.copyOriginal.holdingLayout, ui.textSizeRestore == nil,
                    abs(scrollOffset - measuredLatestScrollY) > 0.5
                {
                    ui.viewportRestore?.cancel()
                    ui.viewportRestore = Task { @MainActor in
                        do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                        guard ui.followingLatest, !ui.scrolling, !ui.copyOriginal.holdingLayout else { return }
                        scrollToLatest("idle_after_lazy_layout")
                        ui.viewportRestore = nil
                    }
                }
                if phase == .idle, !ui.followingLatest, !ui.copyOriginal.holdingLayout, ui.pageRestore == nil,
                    ui.textSizeRestore == nil, ui.readingRestore == nil
                {
                    recordReadingAnchorsIfAvailable()
                }
                if phase == .tracking || phase == .interacting {
                    ui.horizonCollapseSignal &+= 1
                    state.chatReading.setCornerArmingMessage(nil)
                    cancelPageRestoration()
                    ui.viewportRestore?.cancel()
                    ui.viewportRestore = nil
                    ui.textSizeRestore?.cancel()
                    ui.textSizeRestore = nil
                    ui.textSizeAnchorID = nil
                }
            }
            .onScrollGeometryChange(for: ConversationViewport.self) { geometry in
                ConversationViewport(
                    offset: geometry.contentOffset.y, visibleOffset: geometry.visibleRect.minY,
                    height: geometry.visibleRect.height, containerHeight: geometry.containerSize.height,
                    content: geometry.contentSize.height,
                    bottomInset: geometry.contentInsets.bottom, topInset: geometry.contentInsets.top,
                    leadingInset: geometry.contentInsets.leading)
            } action: { old, new in
                QualificationHooks.recordViewportChange(
                    offset: new.offset, visibleOffset: new.visibleOffset, height: new.height, content: new.content,
                    bottomInset: new.bottomInset, topInset: new.topInset, followingLatest: ui.followingLatest,
                    scrolling: ui.scrolling, userScrolling: ui.userScrolling, composing: ui.composing,
                    draftEmpty: ui.text.isEmpty)
                viewportHeight = new.height
                viewportContainerHeight = new.containerHeight
                viewportTopInset = new.topInset
                viewportBottomInset = new.bottomInset
                viewportLeadingInset = new.leadingInset
                scrollOffset = new.offset
                if ui.userScrolling && abs(new.offset - old.offset) > 8, ui.selectedActions != nil {
                    ui.selectedActions = nil
                }
                latestScrollY = new.latestScrollY
                // Only a user's scroll changes reading intent. Lazy row
                // estimates can briefly look like the bottom during a
                // keyboard resize, even while reading much older messages.
                if ui.userScrolling {
                    updateFollowingLatestFromUserScroll(new.nearBottom)
                    clearJumpBackIfReached()
                }
                reportVisibleMessages()
                // Message changes arrive before lazy rows have their final
                // heights. Follow the current measured bottom after content
                // or viewport changes; offset-only changes never reschedule.
                let viewportResized =
                    abs(old.height - new.height) > 0.5 || abs(old.bottomInset - new.bottomInset) > 0.5
                    || abs(old.topInset - new.topInset) > 0.5 || abs(old.leadingInset - new.leadingInset) > 0.5
                let contentResized = abs(old.content - new.content) > 0.5
                if !viewportResized && !contentResized && !ui.followingLatest && !ui.scrolling && !ui.userScrolling
                    && ui.pageRestore == nil && ui.textSizeRestore == nil && ui.readingRestore == nil
                    && ui.modeAnchor == nil
                {
                    recordReadingAnchorsIfAvailable()
                } else if !viewportResized && ui.followingLatest {
                    readingStableAnchors = []
                }
                if !ui.copyOriginal.holdingLayout && !ui.followingLatest && !ui.userScrolling
                    && ui.pageRestore == nil && ui.textSizeRestore == nil && ui.modeAnchor == nil && viewportResized
                {
                    let anchors = !readingStableAnchors.isEmpty ? readingStableAnchors : visibleReadingAnchors()
                    if let primary = anchors.first(where: { anchored in
                        ui.messages.contains { $0.id == anchored.message }
                    }) {
                        readingStableAnchors = anchors
                        ui.readingRestore?.cancel()
                        ui.readingRestore = Task { @MainActor in
                            await restoreReadingPosition(anchors: anchors, fallbackID: primary.message)
                        }
                    }
                }
                if !ui.copyOriginal.holdingLayout && ui.followingLatest && !ui.scrolling && ui.textSizeRestore == nil
                    && !sizeAnchorOwnsResize && (viewportResized || contentResized)
                {
                    let keepLazySettle = contentResized || ui.viewportRestore != nil
                    ui.viewportRestore?.cancel()
                    ui.viewportRestore = Task { @MainActor in
                        if viewportResized {
                            await Task.yield()
                            guard !Task.isCancelled, ui.followingLatest, !ui.scrolling else { return }
                            scrollToLatest("viewport_resized")
                        }
                        if keepLazySettle {
                            do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                            guard ui.followingLatest && !ui.scrolling else { return }
                            scrollToLatest("layout_settled")
                        }
                        ui.viewportRestore = nil
                    }
                }
            }
            .refreshable {
                await chat.synchronize(forceGroupSync: true)
                refresh()
            }
            .onChange(of: ui.messages.last?.id) { oldID, _ in
                guard ui.followingLatest else { return }
                if oldID != nil && ui.animateMessageInsertions {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("newest_message")
                    }
                } else {
                    scrollToLatest("newest_message")
                }
            }
            .onChange(of: ui.jumpRevision) { _, _ in
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    scrollToLatest("send")
                }
            }
            .onChange(of: chat.isPeerTyping(peer) && ui.conversationActive) { _, typing in
                if typing && ui.followingLatest && !ui.copyOriginal.holdingLayout {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("peer_typing")
                    }
                }
            }
            .onChange(of: ui.composing) { _, focused in
                ui.modeAnchorTask?.cancel()
                ui.modeAnchorTask = nil
                ui.modeAnchor = nil
                if !ui.followingLatest && !ui.scrolling && ui.readingRestore == nil {
                    recordReadingAnchorsIfAvailable()
                }
                if focused && ui.followingLatest && !ui.copyOriginal.holdingLayout {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("composer_focus")
                    }
                }
            }
            .onChange(of: typeSize) { _, _ in
                // Font changes invalidate every lazy row's measured height.
                // Restore a semantic message anchor after the new layout,
                // rather than keeping an offset calculated with old fonts.
                let latest = ui.followingLatest
                guard
                    let target = latest
                        ? ui.messages.last?.id
                        : (readingStableAnchors.first?.message
                            ?? visibleReadingAnchors().first?.message
                            ?? ui.messages.first { messageFrames[$0.id] != nil }?.id)
                else { return }
                cancelPageRestoration()
                ui.viewportRestore?.cancel()
                ui.viewportRestore = nil
                ui.textSizeRestore?.cancel()
                ui.textSizeAnchorID = target
                textSizeAnchorFrame = .zero
                ui.textSizeRestore = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                    guard !ui.scrolling else {
                        ui.textSizeRestore = nil
                        return
                    }
                    ui.scrollController.scrollTo(id: target, anchor: latest ? .bottom : .top)
                    // Realizing a large lazy row can replace another size
                    // estimate after the initial ID scroll. Settle only this
                    // explicit font change against its measured row; never
                    // turn ordinary content growth into automatic following.
                    var settled = 0
                    for _ in 0..<8 {
                        do { try await Task.sleep(for: .milliseconds(40)) } catch { return }
                        guard ui.textSizeAnchorID == target, !ui.userScrolling,
                            ui.messages.contains(where: { $0.id == target })
                        else { return }
                        guard textSizeAnchorFrame.height > 0 else { continue }
                        let desired = latest ? viewportHeight - viewportBottomInset - 18 : 0
                        let actual = latest ? textSizeAnchorFrame.maxY : textSizeAnchorFrame.minY
                        let delta = actual - desired
                        QualificationHooks.recordTextSizeAnchor(
                            messageID: target, latest: latest, actual: actual, desired: desired, delta: delta)
                        if abs(delta) > 0.5 {
                            settled = 0
                            scrollVertically(to: scrollOffset + delta)
                        } else {
                            settled += 1
                            if settled >= 2 { break }
                        }
                    }
                    ui.textSizeAnchorID = nil
                    ui.textSizeRestore = nil
                }
            }
    }

    private func applyScrollPhase(_ phase: ScrollPhase) {
        let nextScrolling = phase.isScrolling
        if ui.scrolling != nextScrolling { ui.scrolling = nextScrolling }
        let nextUserScrolling = phase == .interacting || phase == .decelerating
        if ui.userScrolling != nextUserScrolling { ui.userScrolling = nextUserScrolling }
    }

    private func updateFollowingLatestFromUserScroll(_ nearBottom: Bool) {
        if ui.followingLatest != nearBottom { ui.followingLatest = nearBottom }
        if nearBottom {
            if !ui.unseenIncoming.isEmpty { ui.unseenIncoming.removeAll() }
            try? chat.markRead(peer)
        }
    }

    func jumpToLatestFromOverlay() {
        cancelPageRestoration()
        ui.jumpBack.dismiss()
        ui.followingLatest = true
        ui.unseenIncoming.removeAll()
        try? chat.markRead(peer)
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
            scrollToLatest("explicit_latest")
        }
    }

    func messageDate(_ item: ChatItem) -> Date { Date(timeIntervalSince1970: Double(item.createdAt) / 1000) }
    func messageAccessibilityContext(_ item: ChatItem) -> String {
        let time = messageDate(item).formatted(date: .abbreviated, time: .shortened)
        if item.state == "imported" { return time + " · " + String(localized: "Saved history") }
        let delivery = MessageDeliveryMark.localizedDescription(item.state)
        return item.outgoing && !delivery.isEmpty ? time + " · " + delivery : time
    }
    func actionTarget(_ item: ChatItem, account: UUID) -> MessageActionTarget {
        let author = item.outgoing ? account : peer
        return .init(
            id: item.id, sender: author,
            quote: .quoting(id: item.id, sender: author, text: item.text, media: item.attachments.first?.kind.rawValue))
    }
    func startReply(_ item: ChatItem) {
        guard let account = chat.profile?.id else { return }
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
            ui.actionDraft.reply = actionTarget(item, account: account).quote
        }
        ui.composing = true
    }
    func authorName(_ id: UUID) -> String { id == chat.profile?.id ? String(localized: "You") : chat.name(id) }
    @ViewBuilder func replyDecoration(_ item: ChatItem, reply: ChatFeatures.Reply) -> some View {
        let original = ui.quotedOriginalsSnapshot[reply.message_id]
        let cached = original.flatMap { ui.immersion.cachedTranslation($0.text, messageID: $0.id.uuidString) }
        let value = original.map { quotedText($0, reply: reply) } ?? reply.excerpt
        let jump: (() -> Void)? = original.map { orig in { jumpToQuote(orig) } }
        BubbleQuotedReplyCard(
            author: authorName(reply.sender_id), excerpt: value, dominantLanguage: cached?.inputLanguage
        )
        .contentShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            state.chatReading.setQuoteFrame($0, for: item.id.uuidString, onTap: jump)
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(jump != nil ? .isButton : [])
        .accessibilityAction { jump?() }
        .padding(.horizontal, 6).padding(.top, 8)
    }

    func quotedText(_ item: ChatItem, reply: ChatFeatures.Reply) -> String {
        if reply.kind != "text", let account = chat.profile?.id {
            return actionTarget(item, account: account).quote.excerpt
        }
        guard let cached = ui.immersion.cachedTranslation(item.text, messageID: item.id.uuidString) else {
            return item.text
        }
        if state.immersionMode == .fullMessages {
            return cached.practiceReading ?? cached.practiceText
        }
        let words = cached.words ?? []
        if !words.isEmpty {
            let showReading = cached.readingState?.status == .available && cached.practiceReading != nil
            let rendered = showReading ? (cached.practiceReading ?? cached.practiceText) : cached.practiceText
            let spans = WordReplacement.ranges(words, reading: showReading)
            return ImmersionBidi.isolateInsertedRanges(
                text: rendered, highlights: spans, dominantLanguage: cached.inputLanguage,
                practiceLanguage: cached.practiceLanguage
            ).text
        }
        return cached.practiceReading
            ?? cached.presentation.speech(source: state.knownLanguage, target: state.targetLanguage)
            .map(\.text).joined()
    }
    func resolvedDirectGrammar(_ item: ChatItem) -> (text: String, language: GrammarLanguage)? {
        let sourceText: String
        let lookupID: String
        if item.hasVoiceOnlyPlaceholder {
            guard !isMessageRequest, !blocked, !chat.changedIdentities.contains(peer),
                chat.isTrustedLive(peer), state.voiceNoteCaptionsEnabled,
                let voice = item.attachments.first(where: { $0.kind == .voice })
            else { return nil }
            let caption =
                ui.voiceCaptionTexts[voice.id]
                ?? VoiceNoteTranscriptCore.sanitizeTranscriptPreview(voice.transcript_preview)
            guard let caption, !caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                return nil
            }
            sourceText = caption
            lookupID = "voice-\(voice.id)"
        } else if !item.hasMediaOnlyPlaceholder {
            sourceText = item.text
            lookupID = item.id.uuidString
        } else {
            return nil
        }
        let cached = ui.immersion.cachedTranslation(sourceText, messageID: lookupID)
        return ui.directGrammarCache.resolve(
            messageID: item.id,
            rawText: sourceText,
            cachedPracticeText: cached?.practiceText,
            cachedPracticeLanguage: cached?.practiceLanguage,
            cachedInputLanguage: cached?.inputLanguage,
            targetLanguage: languageSelection.target,
            knownLanguage: state.knownLanguage
        ) {
            GrammarLanguageDetector.resolveTarget(
                rawText: sourceText,
                cachedPracticeText: cached?.practiceText,
                cachedPracticeLanguage: cached?.practiceLanguage,
                cachedInputLanguage: cached?.inputLanguage,
                targetLanguage: languageSelection.target,
                knownLanguage: state.knownLanguage
            )
        }
    }

    @ViewBuilder func directAttachmentsSection(_ item: ChatItem) -> some View {
        let senderLabel = authorName(item.outgoing ? (chat.profile?.id ?? peer) : peer)
        VipiMessageAttachmentsBody(
            attachments: item.attachments,
            messageID: item.id,
            text: item.text,
            hasPhotoOnlyPlaceholder: item.hasPhotoOnlyPlaceholder,
            outgoing: item.outgoing,
            available: chat.canViewPhoto(peer: peer),
            isMessageRequest: isMessageRequest,
            senderName: senderLabel,
            timestamp: messageDate(item),
            vault: chat.vault,
            immersion: ui.immersion,
            speech: ui.speech,
            knownLanguage: state.knownLanguage,
            targetLanguage: languageSelection.target,
            autoAdvance: ui.voiceAutoAdvance,
            zoomNamespace: photoZoomNamespace,
            onOpenPhotoViewer: { id, photo, name, ts, caption in
                openDirectPhoto(id: id, photo: photo, senderName: name, timestamp: ts, caption: caption)
            },
            onAcceptRequest: acceptMessageRequest,
            onVoiceFinished: { attachmentID, rate in
                handleVoiceNoteFinished(attachmentID: attachmentID, rate: rate)
            },
            onSplitReceipt: { receipt in
                ui.collab.receiptSplitSeed = receipt
                ui.collab.showTabSplitSheet = true
            },
            loadPhotoThumbnail: { photo in await chat.loadPhotoThumbnail(photo, peer: peer) },
            loadVideoThumbnail: { video in await chat.loadVideoThumbnail(video, peer: peer) },
            viewPhoto: { photo in try await chat.viewPhoto(photo, peer: peer) },
            openMedia: { attachment in try await chat.openMedia(attachment, peer: peer) }
        )
    }

    @ViewBuilder func directMessageBodyContent(
        _ item: ChatItem,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        let allowStructuredCards = !isMessageRequest && chat.isTrustedLive(peer) && !blocked
        let hasStructuredCard =
            allowStructuredCards
            && (item.paymentRequest != nil || item.collabObj != nil
                || (item.callMe != nil && item.callMe?.action == .request))
        if hasStructuredCard {
            directCollabAttachmentCards(item)
                .padding(.horizontal, 6).padding(.top, 6)
        } else if !item.hasMediaOnlyPlaceholder {
            if ui.overlayRegistry.inlineGrammarMessageID == item.id,
                let resolved = resolvedGrammar
            {
                let gText = resolved.text
                let gLang = resolved.language.rawValue
                GrammarZoomInlineView(
                    text: gText,
                    language: gLang,
                    messageID: item.id.uuidString,
                    speech: ui.speech,
                    allowCellularDownloads: state.allowCellularDownloads,
                    inBubble: true,
                    onExpandFull: {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.grammarSheet = GrammarSheetTarget(
                                id: item.id,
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
                .environment(\.vipiOutgoingMessage, item.outgoing)
                .padding(.horizontal, 6).padding(.top, 6)
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(
                            with: .scale(
                                scale: 0.96,
                                anchor: item.outgoing ? .bottomTrailing : .bottomLeading
                            )
                        )
                )
            } else {
                ConversationImmersionText(
                    text: item.text, id: item.id.uuidString, immersion: ui.immersion,
                    speech: ui.speech,
                    paused: ui.scrolling || (ui.composing && !ui.text.isEmpty),
                    metadata: nil,
                    onVoiceHelp: {
                        ui.userRequestedVoiceAction = true
                        ui.showVoiceHelp = true
                    },
                    onTranslationSetup: { pair in
                        requestDirectTranslationPairs([pair])
                    },
                    onReport: !item.outgoing && item.state != "imported"
                        ? { ui.reporting = HumanReportSelection(message: item) } : nil,
                    playback: ui.autoplay,
                    accessibilityMessageContext: messageAccessibilityContext(item)
                )
                .transition(.opacity)
            }
        }
    }

    func messageReactions(_ item: ChatItem) -> [MessageReactions.Entry] {
        ui.reactionsSnapshot[item.id] ?? []
    }
    @ViewBuilder func actionMetadata(
        _ item: ChatItem,
        resolvedGrammar: (text: String, language: GrammarLanguage)?
    ) -> some View {
        if let account = chat.profile?.id {
            let target = actionTarget(item, account: account)
            let entries = messageReactions(item)
            MessageActionFooter(
                target: target, account: account, entries: entries,
                allowReaction: ui.supportsReactions && ["accepted", "delivered", "read"].contains(item.state),
                metadataLabel: messageAccessibilityContext(item), name: authorName,
                outgoing: item.outgoing, copyText: item.text,
                onReport: !item.outgoing && item.state != "imported"
                    ? { ui.reporting = HumanReportSelection(message: item) } : nil,
                isSaved: ui.savedMessageIDs.contains(item.id),
                onToggleSave: !isMessageRequest ? { toggleSaveMessage(item) } : nil,
                onRemind: !isMessageRequest ? { preset in scheduleMessageReminder(item, preset: preset) } : nil,
                onPinDecision: !isMessageRequest && !blocked && item.collabObj == nil
                    && !item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    ? { ui.collab.beginPinDecision(from: item.text, messageID: item.id) } : nil,
                onGrammar: !isMessageRequest && resolvedGrammar != nil
                    ? {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            ui.overlayRegistry.inlineGrammarMessageID = item.id
                        }
                    } : nil,
                overlayRegistry: ui.overlayRegistry,
                reply: { startReply(item) },
                react: { emoji in
                    _ = try await chat.sendReaction(peer: peer, target: item.id, author: target.sender, emoji: emoji)
                    await chat.synchronize()
                }, selected: Bindable(ui).selectedActions
            ) { rowMetadata(item) }
        } else {
            rowMetadata(item)
        }
    }

    @ViewBuilder func photoAttachmentButton(item: ChatItem, photo: AttachmentManifest) -> some View {
        let senderLabel = item.outgoing ? String(localized: "You") : chat.name(peer)
        let photoTimestamp = messageDate(item)
        let photoCaption =
            (item.hasPhotoOnlyPlaceholder || item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            ? nil : item.text
        ImmersionPhotoButton(
            photo: photo,
            available: chat.canViewPhoto(peer: peer),
            senderName: senderLabel,
            timestamp: photoTimestamp,
            caption: photoCaption,
            vault: chat.vault,
            immersion: ui.immersion,
            speech: ui.speech,
            knownLanguage: state.knownLanguage,
            targetLanguage: languageSelection.target,
            zoomSourceID: "\(item.id.uuidString)-\(photo.id)",
            zoomNamespace: photoZoomNamespace,
            onOpen: {
                openDirectPhoto(
                    id: "\(item.id.uuidString)-\(photo.id)",
                    photo: photo,
                    senderName: senderLabel,
                    timestamp: photoTimestamp,
                    caption: photoCaption)
            },
            loadThumbnail: {
                await chat.loadPhotoThumbnail(photo, peer: peer)
            },
            onSplitReceipt: { receipt in
                ui.collab.receiptSplitSeed = receipt
                ui.collab.showTabSplitSheet = true
            }
        ) {
            try await chat.viewPhoto(photo, peer: peer)
        }
    }
}
