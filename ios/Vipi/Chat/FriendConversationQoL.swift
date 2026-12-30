import SwiftUI
import VipiCore

struct QoLToastState: Equatable {
    let id = UUID()
    let message: String
    let showOpenSettings: Bool
}

/// Hosts 1:1 in-chat search, local reminder deep-link jumps, and saved-bookmark sync
/// while keeping `FriendConversationView.swift` modular and well under 700 LOC.
struct DirectQoLHostModifier: ViewModifier {
    let chat: ChatSession
    let peer: UUID
    let loaded: Bool
    let isTrusted: Bool
    @Binding var showSearch: Bool
    let residentTranslations: () -> [String: [String]]
    let onSelectSearchResult: (ConversationSearchResult) -> Void
    let onReminderJump: (UUID, Int64) -> Void
    let onRefreshSaved: () -> Void

    @State private var pendingSearchJump: ConversationSearchResult?

    func body(content: Content) -> some View {
        let notifications = PushNotifications.shared
        content
            .sheet(
                isPresented: $showSearch,
                onDismiss: {
                    if let target = pendingSearchJump {
                        pendingSearchJump = nil
                        onSelectSearchResult(target)
                    }
                }
            ) {
                if let vault = chat.vault, isTrusted {
                    ConversationSearchSheet(
                        title: String(localized: "Search chat"),
                        senderName: { result in
                            result.outgoing ? String(localized: "You") : chat.name(peer)
                        },
                        runSearch: { query in
                            await ConversationSearch.searchDirect(
                                query: query,
                                peer: peer,
                                vault: vault,
                                residentTranslations: residentTranslations()
                            )
                        },
                        onSelect: { result in
                            pendingSearchJump = result
                            showSearch = false
                        }
                    )
                }
            }
            .onAppear {
                onRefreshSaved()
                consumeReminderJumpIfNeeded()
            }
            .onChange(of: loaded) { _, isLoaded in
                if isLoaded { consumeReminderJumpIfNeeded() }
            }
            .onChange(of: notifications.pendingMessageJump?.token) { _, _ in
                consumeReminderJumpIfNeeded()
            }
            .onChange(of: chat.revision) { _, _ in
                onRefreshSaved()
            }
    }

    private func consumeReminderJumpIfNeeded() {
        guard loaded,
            let jump = PushNotifications.shared.consumePendingMessageJump(for: .direct(peer))
        else { return }
        onReminderJump(jump.messageID, jump.timestampMs)
    }
}

extension FriendConversationView {
    var peerTimeZoneIDForWhisper: String? {
        guard !blocked, !isMessageRequest else { return nil }
        return chat.peerTimezoneHint(direct: peer)?.tz
    }

    var etiquetteSendSheet: some View {
        EtiquetteSendSheet(
            isGroup: false,
            recipientName: chat.name(peer),
            peerRoutineHint: chat.peerRoutineHint(direct: peer),
            peerTimeZoneID: peerTimeZoneIDForWhisper,
            nowMs: chat.now
        ) { payload in
            send(silent: payload.mode == .silent, etiquette: payload)
        }
    }

    func currentReadingAnchorID() -> UUID? {
        if ui.followingLatest {
            return ui.messages.last?.id
        }
        return visibleReadingAnchors().first?.message
            ?? ui.messages.first { messageFrames[$0.id] != nil }?.id
            ?? ui.messages.last?.id
    }

    func clearJumpBackIfReached() {
        guard ui.jumpBack.isVisible else { return }
        let viewport = visibleTimeline
        let visibleIDs = Set(
            messageFrames.compactMap { id, frame in
                frame.height > 0 && frame.intersects(viewport) ? id : nil
            }
        )
        ui.jumpBack.clearIfReached(visibleMessageIDs: visibleIDs, nearBottom: ui.followingLatest)
    }

    func jumpToMessage(
        id: UUID,
        timestampMs: Int64?,
        source: JumpBackSource,
        recordAnchor: Bool = true
    ) {
        if recordAnchor {
            ui.jumpBack.recordJump(
                from: currentReadingAnchorID(),
                to: id,
                wasFollowingLatest: ui.followingLatest,
                source: source
            )
        }
        let targetCursor = timestampMs.map {
            peer.uuidString.lowercased() + "/" + String(format: "%019lld", max(0, $0)) + "/"
                + id.uuidString.lowercased()
        }
        ui.quoteJump?.cancel()
        ui.quoteJump = Task {
            var pages: [ChatItem] = []
            var head = ui.messages.map(\.cursor).min()
            var loadedPages = 0
            while !ui.messages.contains(where: { $0.id == id }), let cursor = head, loadedPages < 12 {
                if let targetCursor, !(targetCursor < cursor) { break }
                guard !Task.isCancelled else { return }
                guard let page = try? chat.messages(peer, before: cursor),
                    let oldestCursor = page.map(\.cursor).min(),
                    oldestCursor < cursor
                else { break }
                pages.append(contentsOf: page)
                loadedPages += 1
                if page.contains(where: { $0.id == id }) { break }
                head = oldestCursor
                await Task.yield()
            }
            guard !Task.isCancelled, ui.conversationActive else { return }
            if !pages.isEmpty {
                let visible = Set(ui.messages.map(\.id))
                ui.messages = (pages.filter { !visible.contains($0.id) } + ui.messages)
                    .sorted(by: ChatItem.isOrderedBefore)
            }
            guard ui.messages.contains(where: { $0.id == id }) else { return }
            ui.followingLatest = false
            ui.highlightedMessage = id
            do { try await Task.sleep(for: .milliseconds(35)) } catch { return }
            guard !Task.isCancelled else { return }
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                ui.scrollController.scrollTo(id: id, anchor: .center)
            }
            try? await Task.sleep(for: .milliseconds(1200))
            if !Task.isCancelled {
                ui.highlightedMessage = nil
                ui.quoteJump = nil
            }
        }
    }

    func jumpToQuote(_ original: ChatItem) {
        jumpToMessage(id: original.id, timestampMs: original.createdAt, source: .quotedReply, recordAnchor: true)
    }

    func returnFromJumpBack() {
        guard let anchor = ui.jumpBack.consume() else { return }
        if anchor.wasFollowingLatest {
            jumpToLatestFromOverlay()
            return
        }
        let existingTimestamp = ui.messages.first(where: { $0.id == anchor.returnMessageID })?.createdAt
        jumpToMessage(
            id: anchor.returnMessageID,
            timestampMs: existingTimestamp,
            source: anchor.source,
            recordAnchor: false
        )
    }

    func captureInitialUnreadDigestIfNeeded(initialUnreadCount: Int) {
        guard !isMessageRequest, !blocked,
            initialUnreadCount >= UnreadDigestBuilder.minimumUnreadThreshold,
            let account = chat.profile?.id
        else { return }

        // Ensure enough history is loaded to cover the unread slice (bounded to 400 messages).
        var working = ui.messages
        var head = working.map(\.cursor).min()
        var pagesFetched = 0
        while working.filter({ !$0.outgoing && $0.state != "imported" }).count < initialUnreadCount,
            let cursor = head,
            pagesFetched < 7
        {
            guard let page = try? chat.messages(peer, before: cursor),
                let oldestCursor = page.map(\.cursor).min(),
                oldestCursor < cursor
            else { break }
            let existing = Set(working.map(\.id))
            working = (page.filter { !existing.contains($0.id) } + working).sorted(by: ChatItem.isOrderedBefore)
            head = oldestCursor
            pagesFetched += 1
        }
        if working.count > ui.messages.count {
            ui.messages = working
        }

        let incoming = working.filter { !$0.outgoing && $0.state != "imported" }
        let unreadSlice = Array(incoming.suffix(initialUnreadCount))
        let projections = unreadSlice.map { item in
            UnreadDigestMessage(
                id: item.id,
                timestampMs: item.createdAt,
                text: item.text,
                isFromSelf: item.outgoing,
                replyToSenderIsSelf: item.features?.reply?.sender_id == account,
                linkPreviewURL: item.features?.link_preview?.url,
                linkPreviewTitle: item.features?.link_preview?.title,
                photoCount: item.attachments.filter { $0.kind == .photo }.count,
                voiceCount: item.attachments.filter { $0.kind == .voice }.count
            )
        }
        ui.unreadDigest = UnreadDigestBuilder.build(from: projections)
    }

    func reloadSavedMessages() {
        guard let vault = chat.vault, !isMessageRequest else {
            ui.savedMessageIDs = []
            return
        }
        ui.savedMessageIDs = SavedMessageStore.savedIDs(vault, ref: conversationRef)
    }

    func toggleSaveMessage(_ item: ChatItem) {
        guard let vault = chat.vault, !isMessageRequest else { return }
        let record = SavedMessageRecord(
            conversationKey: conversationRef.storageKey,
            messageID: item.id,
            messageTimestampMs: item.createdAt,
            savedAtMs: chat.now,
            outgoing: item.outgoing,
            senderID: item.outgoing ? chat.profile?.id : peer,
            excerpt: item.text,
            attachmentKind: item.attachments.first?.kind.rawValue
        )
        do {
            let saved = try SavedMessageStore.toggleSave(vault, record: record)
            reloadSavedMessages()
            showQoLToast(
                saved
                    ? String(localized: "Saved to Shared media & links")
                    : String(localized: "Removed from saved")
            )
        } catch {
            showQoLToast(String(localized: "Couldn’t update saved message."))
        }
    }

    func scheduleMessageReminder(_ item: ChatItem, preset: MessageReminderPreset) {
        guard let vault = chat.vault, !isMessageRequest else { return }
        Task { @MainActor in
            do {
                let outcome = try await MessageReminderScheduler.schedule(
                    vault: vault,
                    ref: conversationRef,
                    messageID: item.id,
                    messageTimestampMs: item.createdAt,
                    preset: preset
                )
                switch outcome {
                case .scheduled:
                    showQoLToast(String(localized: "Reminder set · \(preset.defaultTitle)"))
                case .permissionDenied:
                    showQoLToast(
                        String(localized: "Turn on notifications to receive message reminders."),
                        openSettings: true
                    )
                }
            } catch {
                showQoLToast(String(localized: "Couldn’t schedule reminder. Try again."))
            }
        }
    }

    func showQoLToast(_ message: String, openSettings: Bool = false) {
        ui.qolToastTask?.cancel()
        let next = QoLToastState(message: message, showOpenSettings: openSettings)
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            ui.qolToast = next
        }
        ui.qolToastTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(openSettings ? 5 : 3))
            guard !Task.isCancelled, ui.qolToast?.id == next.id else { return }
            withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                ui.qolToast = nil
            }
        }
    }

    func handleQuietHoursWhisperTap() {
        if canSend {
            send(silent: true)
        } else {
            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                ui.sendQuietlyArmed.toggle()
            }
        }
    }

    func handleVoiceNoteFinished(attachmentID: String, rate: Float) {
        let entries = ui.messages.map { item in
            VoiceTimelineEntry(
                messageID: item.id,
                voiceAttachmentID: item.attachments.first(where: { $0.kind == .voice })?.id
            )
        }
        guard let next = VoicePlaybackResumeStore.nextConsecutiveVoiceNote(after: attachmentID, in: entries) else {
            return
        }
        ui.voiceAutoAdvance.requestPlay(attachmentID: next.attachmentID, rate: rate)
        if messageFrames[next.messageID] == nil || !visibleTimeline.intersects(messageFrames[next.messageID] ?? .zero) {
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                ui.scrollController.scrollTo(id: next.messageID, anchor: .center)
            }
        }
    }

    func evaluateDirectWalkieAutoplay(_ items: [ChatItem], isLoaded: Bool) {
        guard isLoaded else { return }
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
        let isSanctuaryBlocked = !AloneTimeLocalStore.currentSanctuaryGate().allowsIncomingRing(
            from: peer.uuidString.lowercased(),
            nowMs: chat.now
        )
        let isMuted = chat.isDirectMuted(peer)

        var walkieToPlay: ChatItem?
        for item in freshItems {
            let isSilent = item.silent || item.etiquette?.mode == .silent
            let isHeld = item.heldUntilMs.map { $0 > chat.now } == true
            let eligible =
                !isMuted && !isHeld && !ui.voice.active && item.state != "imported"
                && WalkieAutoplayPolicy.shouldAutoplayIncomingWalkie(
                    text: item.text,
                    attachments: item.attachments,
                    isOutgoing: item.outgoing,
                    isForeground: isForeground,
                    isVoiceCallActive: isCallActive,
                    isSanctuaryBlocked: isSanctuaryBlocked,
                    isMessageRequest: isMessageRequest,
                    isBlocked: blocked,
                    isSilent: isSilent,
                    messageID: item.id,
                    playedIDs: ui.walkieAutoplay.snapshot()
                )
            ui.walkieAutoplay.markPlayed(item.id)
            if eligible {
                walkieToPlay = item
            }
        }

        guard let target = walkieToPlay,
            let voiceAttachment = target.attachments.first(where: { $0.kind == .voice })
        else { return }
        let attachmentID = voiceAttachment.id
        let vaultRef = chat.vault
        let durationHint = Double(voiceAttachment.durationMillis ?? 0) / 1_000.0
        let startEpoch = VoiceWaveformStore.currentPurgeEpoch
        let targetPeer = peer
        let senderLabel = authorName(targetPeer)
        ui.voiceNotePlayback.startAutoPlay(
            attachmentID: attachmentID,
            messageID: target.id,
            senderName: senderLabel,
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
            onFinished: { rate in
                handleVoiceNoteFinished(attachmentID: attachmentID, rate: rate)
            }
        ) {
            ui.speech.stop()
            return try await chat.openMedia(voiceAttachment, peer: targetPeer)
        }
    }

    func residentSearchTranslations() -> [String: [String]] {
        var map: [String: [String]] = [:]
        for (identity, value) in ui.immersion.translations {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        for (identity, value) in ui.immersion.linkTitles {
            map[identity.messageID.lowercased(), default: []] += [
                value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
            ]
        }
        return map
    }

    @ViewBuilder func directRowBottomAccessories(for item: ChatItem) -> some View {
        EmptyView()
    }

    func outgoingDeliveryRetrySideIndicator(for item: ChatItem) -> AnyView? {
        guard
            item.outgoing
                && (item.state == "failed" || item.state == "expired" || (item.state == "queued" && !chat.syncing))
                && !blocked && !chat.changedIdentities.contains(peer)
        else { return nil }
        let isFailure = item.state == "failed" || item.state == "expired"
        return AnyView(
            QuietBubbleSideStatusButton(
                tone: isFailure ? .failed : .queued,
                accessibilityLabelText: isFailure
                    ? String(localized: "Not sent. Tap to retry.")
                    : String(localized: "Waiting to send. Tap to retry."),
                identifier: "direct-retry-" + item.id.uuidString
            ) {
                Task {
                    await chat.retryOutgoingMessage(item, peer: peer)
                    refresh()
                }
            }
        )
    }

    func rowMetadata(_ item: ChatItem) -> some View {
        messageMetadata(item).font(.caption)
            .fixedSize(horizontal: false, vertical: true)
            .foregroundStyle(VipiDesign.messageSecondary(item.outgoing))
            .accessibilityElement(children: .contain)
            .accessibilityRespondsToUserInteraction(false)
            .accessibilityIdentifier("message-meta-" + item.id.uuidString)
    }

    @ViewBuilder func voiceNoteMetadata(
        _ item: ChatItem,
        resolvedGrammar: (text: String, language: GrammarLanguage)? = nil
    ) -> some View {
        if item.outgoing || item.state == "imported" {
            actionMetadata(item, resolvedGrammar: resolvedGrammar)
        } else {
            actionMetadata(item, resolvedGrammar: resolvedGrammar)
                .contextMenu {
                    Button("Report message", systemImage: "flag") { ui.reporting = HumanReportSelection(message: item) }
                }
                .accessibilityAction(named: "Report message") { ui.reporting = HumanReportSelection(message: item) }
        }
    }

    @ViewBuilder func messageMetadata(_ item: ChatItem) -> some View {
        let index = ui.messages.firstIndex { $0.id == item.id } ?? 0
        let previous = index > 0 ? messageDate(ui.messages[index - 1]) : nil
        let time = MessageTimelineMetadata.timeLabel(for: messageDate(item), previous: previous)
        let displayedTime = time ?? messageDate(item).formatted(date: .omitted, time: .shortened)
        let isSaved = ui.savedMessageIDs.contains(item.id)
        let showMutedBell = item.outgoing && (item.silent || item.etiquette?.mode == .silent)
        let etiquetteNote: String? =
            item.outgoing
            ? EtiquetteTimeCopy.senderMicroLabel(etiquette: item.etiquette, silent: item.silent)
            : EtiquetteTimeCopy.receiverEarlyHeldLabel(
                etiquette: item.etiquette, heldUntilMs: item.heldUntilMs, nowMs: chat.now)
        VipiMessageMetadataRow(
            messageID: item.id,
            state: item.state,
            outgoing: item.outgoing,
            displayedTime: displayedTime,
            isSaved: isSaved,
            showMutedBell: showMutedBell,
            etiquetteNote: etiquetteNote
        )
    }
}
