import SwiftUI
import VipiCore

extension FriendConversationView {
    private var hasActiveCallMeBanner: Bool {
        !blocked && !isMessageRequest
            && (activeCallMeSnapshot != nil || chat.voiceCalls?.missedCallFollowUpPeer == peer)
    }

    private var hasVisibleDecisionPin: Bool {
        directCollabContext != nil
            && activeDecisionsSnapshot.contains { !collab.dismissedDecisionIDs.contains($0.decisionID) }
    }

    @ViewBuilder private var compactTopStatusPill: some View {
        if hasTopStatusItems {
            HStack(spacing: 12) {
                if immersion.availability == .downloadable {
                    Button {
                        downloadCoordinator.request(
                            languages: [state.knownLanguage, languageSelection.target],
                            source: state.knownLanguage, target: languageSelection.target,
                            sampleTexts: messages.map(\.text))
                    } label: {
                        statusLabel("Translation downloads", symbol: "arrow.down.circle")
                    }
                    .disabled(downloadCoordinator.busy)
                    .accessibilityIdentifier("conversation-language-download")
                }
                if chat.changedIdentities.contains(peer) {
                    Button("Review changed keys", systemImage: "lock.trianglebadge.exclamationmark") {
                        showSecurityNumber = true
                    }
                    .accessibilityIdentifier("peer-identity-review")
                }
                if let notice = messageNotice {
                    Button {
                        showMessageStatus = true
                    } label: {
                        statusLabel("Message status", symbol: "exclamationmark.circle")
                    }.accessibilityHint(notice).accessibilityIdentifier("conversation-notice")
                }
                if speech.state != .unavailable, let notice = speech.error {
                    Button {
                        showVoiceHelp = true
                    } label: {
                        statusLabel("Audio", symbol: "speaker.badge.exclamationmark")
                    }.accessibilityHint(notice)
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
                if let toast = qolToast {
                    ConversationQoLToastBanner(
                        message: toast.message,
                        showOpenSettings: toast.showOpenSettings,
                        onDismiss: { qolToast = nil }
                    )
                    .vipiBannerTransition()
                } else {
                    compactTopStatusPill
                }
            } else {
                compactTopStatusPill
                LanguageSwitchDownloadHost(coordinator: downloadCoordinator)
                    .padding(.horizontal, 18)
                if let toast = qolToast {
                    ConversationQoLToastBanner(
                        message: toast.message,
                        showOpenSettings: toast.showOpenSettings,
                        onDismiss: { qolToast = nil }
                    )
                    .vipiBannerTransition()
                } else if decisionPinActive {
                    directDecisionPinStrip
                    if !isMessageRequest && !blocked {
                        ChatRevealCue(reading: state.chatReading, vault: chat.feedbackVault, composing: composing)
                    }
                } else {
                    if !isMessageRequest && !hasTopStatusItems {
                        ConversationNeuralVoiceBanner(target: languageSelection.target, speech: speech)
                            .padding(.horizontal, 18)
                    }
                    if !isMessageRequest && !blocked {
                        ChatRevealCue(reading: state.chatReading, vault: chat.feedbackVault, composing: composing)
                        ChatGesturesFloatingBanner(
                            reading: state.chatReading, composing: composing, dismissed: gesturesGuideDismissed,
                            onOpenGuide: { showGesturesGuide = true },
                            onDismiss: {
                                gesturesGuideDismissed = true
                                ChatGesturesGuideStore.dismiss(chat.feedbackVault)
                            })
                    }
                }
            }
        }
        .vipiBannerAnimation(isPresented: hasTopStatusItems, value: hasTopStatusItems)
        .frame(maxWidth: .infinity)
    }

    var hasTopStatusItems: Bool {
        immersion.availability == .downloadable || chat.changedIdentities.contains(peer) || messageNotice != nil
            || (speech.state != .unavailable && speech.error != nil)
    }

    var timeline: some View {
        let canBottomAnchorInitial = messages.count > 4
        let sizeAnchorOwnsResize = followingLatest && canAnchorBottomResize
        return ScrollView {
            LazyVStack(spacing: 10) {
                if isMessageRequest {
                    MessageRequestInfoBanner(
                        peer: peer, name: chat.name(peer), username: chat.contacts[peer]?.username,
                        sharedGroups: chat.sharedGroupTitles(peer))
                }
                if earlierAvailable {
                    Button("Earlier messages", action: earlier)
                        .font(.footnote)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(VipiDesign.canvas, in: Capsule())
                        .contentShape(Capsule())
                }
                if loaded && messages.isEmpty {
                    VStack(spacing: 12) {
                        Image(systemName: "lock.shield").font(.title2)
                            .accessibilityLabel("End-to-end encrypted")
                        Text("Just between you two").font(.headline)
                        Text("Say hello. Your messages are end-to-end encrypted.")
                            .font(.subheadline).multilineTextAlignment(.center)
                        Text(
                            "Tap a message to hear it · Hold to reveal · Double-tap script · Swipe to reply · Hold top corner to react"
                        )
                        .font(.caption).multilineTextAlignment(.center)
                    }.foregroundStyle(VipiDesign.secondary).padding(24).background(
                        VipiDesign.canvas, in: RoundedRectangle(cornerRadius: 20))
                }
                let dayStarts = TimelineDayGrouping.dividerIDs(for: messages, id: \.id, date: messageDate)
                let restingHintID = restingReactionCornerMessageID
                ForEach(messages) { item in
                    let reactionEntries = messageReactions(item)
                    let allowReaction = supportsReactions && ["accepted", "delivered", "read"].contains(item.state)
                    let isActionTarget = selectedActions == item.id && !isMessageRequest
                    VStack(spacing: 10) {
                        if let digest = unreadDigest, digest.firstUnreadMessageID == item.id {
                            UnreadDigestCard(
                                digest: digest,
                                onJump: { targetID, targetTs in
                                    jumpToMessage(id: targetID, timestampMs: targetTs, source: .digest)
                                },
                                onDismiss: {
                                    withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                                        unreadDigest = nil
                                    }
                                }
                            )
                        }
                        if dayStarts.contains(item.id) {
                            TimelineDayDivider(
                                date: messageDate(item), targetLanguage: languageSelection.target,
                                showingMeaning: state.chatReading.showingMeaning)
                        }
                        MessageBubbleRow(
                            outgoing: item.outgoing,
                            highlighted: highlightedMessage == item.id,
                            isActionTarget: isActionTarget,
                            isPressed: state.chatReading.pressedMessageID == item.id.uuidString,
                            isCornerArming: state.chatReading.cornerArmingMessageID == item.id,
                            showRestingCornerHint: item.id == restingHintID
                                && speech.transientModeMessageID != item.id.uuidString,
                            onBubbleFrame: { frame in
                                state.chatReading.setBubbleFrame(frame, for: item.id.uuidString)
                                if !isMessageRequest {
                                    state.chatReading.registerBubbleAction(
                                        .init(
                                            id: item.id, frame: frame, outgoing: item.outgoing,
                                            allowReaction: true
                                        ) { selectedActions = item.id })
                                }
                            },
                            topOuterBadge: reactionEntries.contains { $0.emoji != nil }
                                ? AnyView(
                                    AppliedReactionsBadge(
                                        targetID: item.id, account: chat.profile?.id ?? UUID(),
                                        entries: reactionEntries, allowReaction: !isMessageRequest && allowReaction,
                                        name: authorName,
                                        onOpenBar: { if !isMessageRequest { selectedActions = item.id } })) : nil,
                            pronunciationBadge: speech.transientModeMessageID == item.id.uuidString
                                ? speech.transientModeLabel : nil
                        ) {
                            BubbleFooterColumnLayout(outgoing: item.outgoing, spacing: 2) {
                                if let reply = item.features?.reply {
                                    replyDecoration(item, reply: reply)
                                        .layoutValue(key: BubbleStretchesWidthKey.self, value: true)
                                }
                                VStack(alignment: .leading, spacing: 6) {
                                    linkDecoration(item)
                                    ForEach(item.attachments.filter { $0.kind == .photo }, id: \.id) { photo in
                                        if isMessageRequest {
                                            MessageRequestMediaPlaceholder(kind: .photo, onAccept: acceptMessageRequest)
                                        } else {
                                            photoAttachmentButton(item: item, photo: photo)
                                        }
                                    }
                                    ForEach(
                                        item.attachments.filter {
                                            $0.kind == .voice || $0.kind == .video
                                                || (isMessageRequest && $0.kind == .file)
                                        }, id: \.id
                                    ) { attachment in
                                        if isMessageRequest {
                                            MessageRequestMediaPlaceholder(
                                                kind: attachment.kind, onAccept: acceptMessageRequest)
                                        } else {
                                            MediaPlaybackButton(
                                                manifest: attachment, available: chat.canViewPhoto(peer: peer),
                                                vault: chat.vault,
                                                autoAdvance: attachment.kind == .voice ? voiceAutoAdvance : nil,
                                                messageID: item.id,
                                                senderName: authorName(
                                                    item.outgoing ? (chat.profile?.id ?? peer) : peer),
                                                onVoiceFinished: attachment.kind == .voice
                                                    ? { rate in
                                                        handleVoiceNoteFinished(attachmentID: attachment.id, rate: rate)
                                                    }
                                                    : nil
                                            ) {
                                                speech.stop()
                                                return try await chat.openMedia(attachment, peer: peer)
                                            }
                                        }
                                    }
                                    let allowStructuredCards =
                                        !isMessageRequest && chat.isTrustedLive(peer) && !blocked
                                    let hasStructuredCard =
                                        allowStructuredCards
                                        && (item.paymentRequest != nil || item.collabObj != nil
                                            || (item.callMe != nil && item.callMe?.action == .request))
                                    if hasStructuredCard {
                                        directCollabAttachmentCards(item)
                                            .padding(.horizontal, 6).padding(.top, 6)
                                    } else if !item.hasVoiceOnlyPlaceholder {
                                        ConversationImmersionText(
                                            text: item.text, id: item.id.uuidString, immersion: immersion,
                                            speech: speech, paused: scrolling || (composing && !text.isEmpty),
                                            metadata: nil, onVoiceHelp: { showVoiceHelp = true },
                                            onTranslationSetup: { pair in
                                                downloadCoordinator.onCompleted = {
                                                    Task { await immersion.refreshAvailability() }
                                                }
                                                downloadCoordinator.request(pairs: [pair])
                                            },
                                            onReport: !item.outgoing && item.state != "imported"
                                                ? { reporting = HumanReportSelection(message: item) } : nil,
                                            playback: autoplay,
                                            accessibilityMessageContext: messageAccessibilityContext(item))
                                    }
                                }
                                Group {
                                    if isMessageRequest {
                                        rowMetadata(item)
                                    } else if item.hasVoiceOnlyPlaceholder {
                                        voiceNoteMetadata(item)
                                    } else {
                                        actionMetadata(item)
                                    }
                                }
                                .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                            }
                        }.modifier(
                            MessageSwipeActions(
                                outgoing: item.outgoing,
                                reply: { if !isMessageRequest { startReply(item) } },
                                actions: { if !isMessageRequest { selectedActions = item.id } })
                        )
                        .onChange(of: isMessageRequest) { _, request in
                            state.chatReading.setBubbleActionAllowed(item.id, allowed: !request)
                        }
                        .id(item.id)
                        .onGeometryChange(for: CGRect.self) {
                            $0.frame(in: .global)
                        } action: { frame in
                            messageFrames[item.id] = frame
                            reportVisibleMessages()
                            settleModeAnchor()
                            if item.id == messages.last?.id { settleMeasuredLatest() }
                        }
                        .onDisappear {
                            messageFrames.removeValue(forKey: item.id)
                            state.chatReading.removeBubbleAction(item.id)
                            state.chatReading.removeBubbleFrame(for: item.id.uuidString)
                            state.chatReading.removeQuoteFrame(for: item.id.uuidString)
                            overlayRegistry.items.removeValue(forKey: item.id)
                            reportVisibleMessages()
                        }
                        .qualificationRowGeometry(messageID: item.id, outgoing: item.outgoing)
                        .onGeometryChange(for: CGRect.self) { proxy in
                            proxy.frame(in: .named("conversation-timeline"))
                        } action: { frame in
                            if item.id == messages.first?.id { firstMessageFrame = frame }
                            if item.id == pageAnchorID { pageAnchorFrame = frame }
                            if item.id == textSizeAnchorID { textSizeAnchorFrame = frame }
                        }
                        directRowBottomAccessories(for: item)
                    }
                    .zIndex(isActionTarget ? 10 : 0)
                    .vipiMessageInsertionTransition(active: animateMessageInsertions, outgoing: item.outgoing)
                }
                let peerTypingVisible = chat.isPeerTyping(peer) && conversationActive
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
                isEnabled: followingLatest || pageRestore != nil || textSizeRestore != nil || quoteJump != nil
            ).padding(.top, 10).frame(maxWidth: VipiDesign.conversationWidth).frame(maxWidth: .infinity)
        }.contentMargins(.horizontal, 18, for: .scrollContent)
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
            .qualificationScrollGeometry(composing: composing)
            .scrollPosition($position)
            .defaultScrollAnchor(canBottomAnchorInitial ? .bottom : nil, for: .initialOffset)
            .defaultScrollAnchor(sizeAnchorOwnsResize ? .bottom : nil, for: .sizeChanges)
            .onScrollPhaseChange { _, phase in
                scrolling = phase.isScrolling
                userScrolling = phase == .interacting || phase == .decelerating
                // A lazy row may finish measuring during a programmatic
                // scroll. Its height change was intentionally not followed
                // while moving; settle that new bottom once motion ends.
                if phase == .idle, followingLatest, !copyOriginal.holdingLayout, textSizeRestore == nil,
                    abs(scrollOffset - measuredLatestScrollY) > 0.5
                {
                    viewportRestore?.cancel()
                    viewportRestore = Task { @MainActor in
                        do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                        guard followingLatest, !scrolling, !copyOriginal.holdingLayout else { return }
                        scrollToLatest("idle_after_lazy_layout")
                        viewportRestore = nil
                    }
                }
                if phase == .idle, !followingLatest, !copyOriginal.holdingLayout, pageRestore == nil,
                    textSizeRestore == nil, readingRestore == nil
                {
                    recordReadingAnchorsIfAvailable()
                }
                if phase == .tracking || phase == .interacting {
                    state.chatReading.setCornerArmingMessage(nil)
                    cancelPageRestoration()
                    viewportRestore?.cancel()
                    viewportRestore = nil
                    textSizeRestore?.cancel()
                    textSizeRestore = nil
                    textSizeAnchorID = nil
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
                LiveImmersionQualification.recordViewportChange(
                    offset: new.offset, visibleOffset: new.visibleOffset, height: new.height, content: new.content,
                    bottomInset: new.bottomInset, topInset: new.topInset, followingLatest: followingLatest,
                    scrolling: scrolling, userScrolling: userScrolling, composing: composing, draftEmpty: text.isEmpty)
                viewportHeight = new.height
                viewportContainerHeight = new.containerHeight
                viewportTopInset = new.topInset
                viewportBottomInset = new.bottomInset
                viewportLeadingInset = new.leadingInset
                scrollOffset = new.offset
                if userScrolling && abs(new.offset - old.offset) > 8, selectedActions != nil {
                    selectedActions = nil
                }
                latestScrollY = new.latestScrollY
                // Only a user's scroll changes reading intent. Lazy row
                // estimates can briefly look like the bottom during a
                // keyboard resize, even while reading much older messages.
                if userScrolling {
                    followingLatest = new.nearBottom
                    if followingLatest {
                        unseenIncoming.removeAll()
                        try? chat.markRead(peer)
                    }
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
                if !viewportResized && !contentResized && !followingLatest && !scrolling && !userScrolling
                    && pageRestore == nil && textSizeRestore == nil && readingRestore == nil && modeAnchor == nil
                {
                    recordReadingAnchorsIfAvailable()
                } else if !viewportResized && followingLatest {
                    readingStableAnchors = []
                }
                if !copyOriginal.holdingLayout && !followingLatest && !userScrolling
                    && pageRestore == nil && textSizeRestore == nil && modeAnchor == nil && viewportResized
                {
                    let anchors = !readingStableAnchors.isEmpty ? readingStableAnchors : visibleReadingAnchors()
                    if let primary = anchors.first(where: { anchored in
                        messages.contains { $0.id == anchored.message }
                    }) {
                        readingStableAnchors = anchors
                        readingRestore?.cancel()
                        readingRestore = Task { @MainActor in
                            await restoreReadingPosition(anchors: anchors, fallbackID: primary.message)
                        }
                    }
                }
                if !copyOriginal.holdingLayout && followingLatest && !scrolling && textSizeRestore == nil
                    && !sizeAnchorOwnsResize && (viewportResized || contentResized)
                {
                    let keepLazySettle = contentResized || viewportRestore != nil
                    viewportRestore?.cancel()
                    viewportRestore = Task { @MainActor in
                        if viewportResized {
                            await Task.yield()
                            guard !Task.isCancelled, followingLatest, !scrolling else { return }
                            scrollToLatest("viewport_resized")
                        }
                        if keepLazySettle {
                            do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                            guard followingLatest && !scrolling else { return }
                            scrollToLatest("layout_settled")
                        }
                        viewportRestore = nil
                    }
                }
            }
            .refreshable {
                await chat.synchronize()
                refresh()
            }
            .onChange(of: messages.last?.id) { oldID, _ in
                guard followingLatest else { return }
                if oldID != nil && animateMessageInsertions {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("newest_message")
                    }
                } else {
                    scrollToLatest("newest_message")
                }
            }
            .onChange(of: jumpRevision) { _, _ in
                withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                    scrollToLatest("send")
                }
            }
            .onChange(of: chat.isPeerTyping(peer) && conversationActive) { _, typing in
                if typing && followingLatest && !copyOriginal.holdingLayout {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("peer_typing")
                    }
                }
            }
            .onChange(of: composing) { _, focused in
                modeAnchorTask?.cancel()
                modeAnchorTask = nil
                modeAnchor = nil
                if !followingLatest && !scrolling && readingRestore == nil {
                    recordReadingAnchorsIfAvailable()
                }
                if focused && followingLatest && !copyOriginal.holdingLayout {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        scrollToLatest("composer_focus")
                    }
                }
            }
            .onChange(of: typeSize) { _, _ in
                // Font changes invalidate every lazy row's measured height.
                // Restore a semantic message anchor after the new layout,
                // rather than keeping an offset calculated with old fonts.
                let latest = followingLatest
                guard
                    let target = latest
                        ? messages.last?.id
                        : (readingStableAnchors.first?.message
                            ?? visibleReadingAnchors().first?.message
                            ?? messages.first { messageFrames[$0.id] != nil }?.id)
                else { return }
                cancelPageRestoration()
                viewportRestore?.cancel()
                viewportRestore = nil
                textSizeRestore?.cancel()
                textSizeAnchorID = target
                textSizeAnchorFrame = .zero
                textSizeRestore = Task { @MainActor in
                    do { try await Task.sleep(for: .milliseconds(80)) } catch { return }
                    guard !scrolling else {
                        textSizeRestore = nil
                        return
                    }
                    position.scrollTo(id: target, anchor: latest ? .bottom : .top)
                    // Realizing a large lazy row can replace another size
                    // estimate after the initial ID scroll. Settle only this
                    // explicit font change against its measured row; never
                    // turn ordinary content growth into automatic following.
                    var settled = 0
                    for _ in 0..<8 {
                        do { try await Task.sleep(for: .milliseconds(40)) } catch { return }
                        guard textSizeAnchorID == target, !userScrolling,
                            messages.contains(where: { $0.id == target })
                        else { return }
                        guard textSizeAnchorFrame.height > 0 else { continue }
                        let desired = latest ? viewportHeight - viewportBottomInset - 18 : 0
                        let actual = latest ? textSizeAnchorFrame.maxY : textSizeAnchorFrame.minY
                        let delta = actual - desired
                        LiveImmersionQualification.recordTextSizeAnchor(
                            messageID: target, latest: latest, actual: actual, desired: desired, delta: delta)
                        if abs(delta) > 0.5 {
                            settled = 0
                            scrollVertically(to: scrollOffset + delta)
                        } else {
                            settled += 1
                            if settled >= 2 { break }
                        }
                    }
                    textSizeAnchorID = nil
                    textSizeRestore = nil
                }
            }
    }

    func jumpToLatestFromOverlay() {
        cancelPageRestoration()
        jumpBack.dismiss()
        followingLatest = true
        unseenIncoming.removeAll()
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
            actionDraft.reply = actionTarget(item, account: account).quote
        }
        composing = true
    }
    func authorName(_ id: UUID) -> String { id == chat.profile?.id ? String(localized: "You") : chat.name(id) }
    @ViewBuilder func replyDecoration(_ item: ChatItem, reply: ChatFeatures.Reply) -> some View {
        let original = quotedOriginalsSnapshot[reply.message_id]
        let cached = original.flatMap { immersion.cachedTranslation($0.text, messageID: $0.id.uuidString) }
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
        guard let cached = immersion.cachedTranslation(item.text, messageID: item.id.uuidString) else {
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
    func messageReactions(_ item: ChatItem) -> [MessageReactions.Entry] {
        reactionsSnapshot[item.id] ?? []
    }
    @ViewBuilder func actionMetadata(_ item: ChatItem) -> some View {
        if let account = chat.profile?.id {
            let target = actionTarget(item, account: account)
            let entries = messageReactions(item)
            MessageActionFooter(
                target: target, account: account, entries: entries,
                allowReaction: supportsReactions && ["accepted", "delivered", "read"].contains(item.state),
                metadataLabel: messageAccessibilityContext(item), name: authorName,
                outgoing: item.outgoing, copyText: item.text,
                onReport: !item.outgoing && item.state != "imported"
                    ? { reporting = HumanReportSelection(message: item) } : nil,
                isSaved: savedMessageIDs.contains(item.id),
                onToggleSave: !isMessageRequest ? { toggleSaveMessage(item) } : nil,
                onRemind: !isMessageRequest ? { preset in scheduleMessageReminder(item, preset: preset) } : nil,
                onPinDecision: !isMessageRequest && !blocked && item.collabObj == nil
                    && !item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    ? { collab.beginPinDecision(from: item.text, messageID: item.id) } : nil,
                overlayRegistry: overlayRegistry,
                reply: { startReply(item) },
                react: { emoji in
                    _ = try await chat.sendReaction(peer: peer, target: item.id, author: target.sender, emoji: emoji)
                    await chat.synchronize()
                }, selected: $selectedActions
            ) { rowMetadata(item) }
        } else {
            rowMetadata(item)
        }
    }

    @ViewBuilder func photoAttachmentButton(item: ChatItem, photo: AttachmentManifest) -> some View {
        let senderLabel = item.outgoing ? String(localized: "You") : chat.name(peer)
        let photoTimestamp = messageDate(item)
        let photoCaption = item.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : item.text
        ImmersionPhotoButton(
            photo: photo,
            available: chat.canViewPhoto(peer: peer),
            senderName: senderLabel,
            timestamp: photoTimestamp,
            caption: photoCaption,
            vault: chat.vault,
            immersion: immersion,
            speech: speech,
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
                collab.receiptSplitSeed = receipt
                collab.showTabSplitSheet = true
            }
        ) {
            try await chat.viewPhoto(photo, peer: peer)
        }
    }
}
