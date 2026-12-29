import AVFoundation
import SwiftUI
import VipiCore

extension GroupConversationView {
    @ViewBuilder var groupComposer: some View {
        let composerDisabled = Self.isComposerDisabled(isGroupUnbootstrapped: isGroupUnbootstrapped)
        let messageTooLong = ui.text.utf8.count > 32768
        let canMedia =
            !composerDisabled
            && group?.isV2 == true
            && chat.canOpenGroupMedia(groupID: groupID)
        let hasDraftText = !ui.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let showsSend = hasDraftText && !ui.voice.active && !ui.voice.reviewing
        let canSendNow = !composerDisabled && !ui.isSubmittingSend && hasDraftText && !messageTooLong
        let editableGroupDraft = Binding<String>(
            get: { ui.text },
            set: { value in
                guard value.utf8.count <= ConversationHistory.maximumDraftBytes else {
                    ui.rejectedDraftEdit = true
                    return
                }
                if value != ui.text {
                    ui.rejectedDraftEdit = false
                    ui.text = value
                }
            }
        )
        VStack(spacing: 9) {
            if let error = ui.error, !error.isEmpty {
                Text(error)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.destructiveText)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14)
            }
            VipiComposerLengthNotice(
                rejectedDraftEdit: ui.rejectedDraftEdit,
                messageTooLong: messageTooLong)
            VipiVoiceComposerHints(
                voice: ui.voice,
                cameraNotice: ui.cameraNotice,
                onStartHandsFree: {
                    ui.composing = false
                    ui.speech.stop()
                    ui.voice.begin(lock: true)
                })
            VipiConversationComposerDock(
                voiceActive: ui.voice.active,
                voice: ui.voice,
                text: editableGroupDraft,
                placeholder: state.immersionMode == .fullMessages
                    ? AmbientChromeLocale.composerPlaceholder(
                        for: languageSelection.target,
                        fallback: String(localized: "Message the group")
                    )
                    : String(localized: "Message the group"),
                focus: Bindable(ui).composing,
                maximumBytes: ConversationHistory.maximumDraftBytes,
                onRejected: { ui.rejectedDraftEdit = true },
                controller: ui.composerLens,
                immersion: ui.immersion,
                speech: ui.speech,
                speechScopeID: "group-\(groupID.uuidString.lowercased())",
                enabled: !composerDisabled,
                onStartVoiceTeleprompter: canMedia
                    ? {
                        guard ui.composerLens.pinCurrentPreviewForVoiceTeleprompter() != nil else { return }
                        ui.composing = false
                        ui.composerLens.pause()
                        ui.speech.stop()
                        ui.voice.begin(lock: true)
                    }
                    : nil,
                accessibilityIdentifier: "group-message-input",
                minimumHeight: 48,
                cornerRadius: 23
            ) {
                AttachmentComposeButton(
                    chat: chat,
                    peer: groupID,
                    groupTarget: AttachmentGroupTarget(
                        groupID: groupID,
                        canSend: {
                            !composerDisabled
                                && group?.isV2 == true
                                && chat.canOpenGroupMedia(groupID: groupID)
                        },
                        send: { caption, manifest, onEnqueued in
                            guard let targetGroup = groups.snapshot(groupID) else { return false }
                            return await groups.send(
                                targetGroup, text: caption, attachments: [manifest],
                                onEnqueued: { message in onEnqueued(message.renderID) }
                            )
                        }
                    ),
                    immersion: ui.immersion,
                    speech: ui.speech,
                    onOpen: {
                        ui.cameraNotice = nil
                        ui.composing = false
                        ui.composerLens.pause()
                        ui.speech.stop()
                    },
                    onCommitted: {
                        ui.cameraNotice = nil
                        ui.followingLatest = true
                        refreshGroupMessages()
                        offerGroupNotifications(trigger: .postSend)
                    },
                    onPlanTrip: {
                        ui.composing = false
                        ui.collab.showNewTripSheet = true
                    },
                    onSharedList: {
                        ui.composing = false
                        ui.collab.showNewChecklistSheet = true
                    },
                    onFindTime: {
                        ui.composing = false
                        ui.collab.showNewAvailabilitySheet = true
                    },
                    onSplitTab: {
                        ui.composing = false
                        ui.collab.showTabSplitSheet = true
                    },
                    onCameraDenied: { message, showSettings in
                        ui.cameraNotice = (message, showSettings)
                    }
                )
            } trailingAction: {
                ComposerTrailingAction(
                    showsSend: showsSend || (!canMedia && !ui.voice.active),
                    canSend: canSendNow,
                    voice: ui.voice,
                    micEnabled: canMedia,
                    prepareMic: {
                        ui.composing = false
                        ui.composerLens.pause()
                        ui.speech.stop()
                    },
                    onSend: { submitGroupSend() },
                    onSendQuietly: group?.isV2 == true
                        ? { submitGroupSend(etiquette: EtiquettePayload(mode: .silent)) } : nil,
                    onOpenEtiquetteSheet: group?.isV2 == true
                        ? {
                            ui.composing = false
                            ui.showEtiquetteSheet = true
                        } : nil,
                    quietArmed: ui.sendQuietlyArmed,
                    etiquetteSheetPresented: ui.showEtiquetteSheet
                )
                .sensoryFeedback(VipiHaptics.sendCommit, trigger: ui.sendFeedbackCount)
            }
        }
        .padding(.top, 9)
        .background(VipiDesign.canvas)
        .onAppear {
            ui.voice.bindGroup(
                chat,
                target: InlineVoiceComposer.GroupVoiceTarget(
                    groupID: groupID,
                    canSend: {
                        !Self.isComposerDisabled(isGroupUnbootstrapped: isGroupUnbootstrapped)
                            && group?.isV2 == true
                            && chat.canOpenGroupMedia(groupID: groupID)
                    },
                    send: { manifest in
                        guard let targetGroup = groups.snapshot(groupID) else { return false }
                        return await groups.send(
                            targetGroup,
                            text: String(localized: "Voice message"),
                            attachments: [manifest]
                        )
                    }
                )
            ) {
                if let snapshot = ui.composerLens.pinnedTeleprompter {
                    ui.immersion.recordProducedOutgoing(
                        text: snapshot.targetText,
                        provenanceID: "v:" + UUID().uuidString.lowercased()
                    )
                    ui.composerLens.didSend()
                    ui.text = ""
                }
                ui.followingLatest = true
                refreshGroupMessages()
                offerGroupNotifications(trigger: .postSend)
            }
        }
        .onChange(of: ui.voice.active) { wasActive, isActive in
            if wasActive && !isActive {
                ui.composerLens.dismissVoiceTeleprompter()
            }
        }
        .onChange(of: canMedia) { _, allowed in
            if !allowed { ui.voice.interruption() }
        }
        .onChange(of: ui.voice.recorder.phase) { _, _ in ui.voice.recorderChanged() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt)
                == AVAudioSession.InterruptionType.began.rawValue
            {
                ui.voice.interruption()
            }
        }
    }

    func submitGroupSend(etiquette: EtiquettePayload? = nil) {
        guard !ui.isSubmittingSend, let group else { return }
        ui.isSubmittingSend = true
        let draft = ui.text
        let debouncer = ensureDraftDebouncer()
        debouncer.cancelAndClear()
        let prepared = ui.composerLens.consumePreparedPreview(for: draft)
        let isSilent = etiquette?.mode == .silent
        Task { @MainActor in
            defer { ui.isSubmittingSend = false }
            if await groups.send(
                group, text: draft, features: ui.actionDraft.composed(draft),
                silent: isSilent, etiquette: etiquette,
                onEnqueued: { message in
                    if let prepared {
                        ui.immersion.seedOutgoingTranslation(prepared, messageID: message.renderID)
                    }
                }
            ) {
                ui.sendFeedbackCount += 1
                ui.composerLens.didSend()
                if ui.text == draft {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        ui.text = ""
                        ui.actionDraft.reset()
                    }
                    debouncer.persistCleared()
                }
                ui.followingLatest = true
                ui.unseenIncoming.removeAll()
                ui.jumpBack.dismiss()
                offerGroupNotifications(trigger: .postSend)
            } else if !draft.isEmpty && ui.text == draft {
                debouncer.schedule(draft)
            }
        }
    }
}
