import Foundation

/// Pure value-masked Slot-Generalized Frame Induction (`<TIME_RANGE> bed`, reversed-role `until
/// <TIME> from <TIME> hush`, `<CONTACT> hush <DURATION>`), deterministic slot merging, regex
/// helpers, and pure `MeBotVaultState` transitions for `MeBotEngine`.
enum MeBotAdaptation: Sendable {
    static func tryInduceFrame(
        frames: inout [InducedFrame],
        maxFrames: Int,
        utterance: NormalizedUtterance,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Int64
    ) -> Bool {
        guard intent == .setRoutineWindow || intent == .muteContact else { return false }
        var pattern: [String] = []
        var roles: [FrameSlotRole] = []
        let folded = utterance.foldedText

        if intent == .setRoutineWindow,
            let groups = regexGroups(
                pattern: #"^until\s+\S+(?:\s*(?:am|pm))?\s+from\s+\S+(?:\s*(?:am|pm))?\s+(.+)$"#,
                in: folded
            )
        {
            let tail = groups[1].split(separator: " ").map(String.init)
            pattern = ["until", "<TIME>", "from", "<TIME>"] + tail
            roles = [.timeEnd, .timeStart]
        } else if intent == .setRoutineWindow,
            let groups = regexGroups(
                pattern: #"^(\d{1,2}(?::\d{2})?\s*(?:am|pm)?\s*(?:to|-)\s*\d{1,2}(?::\d{2})?\s*(?:am|pm)?)\s+(.+)$"#,
                in: folded
            )
        {
            let tail = groups[2].split(separator: " ").map(String.init)
            pattern = ["<TIME_RANGE>"] + tail
            roles = [.timeStart, .timeEnd]
        } else if intent == .muteContact, utterance.rawTokens.count == 3,
            regexGroups(pattern: #"^\d+[hm]$"#, in: utterance.rawTokens[2]) != nil
        {
            pattern = ["<CONTACT>", utterance.rawTokens[1], "<DURATION>"]
            roles = [.contact, .duration]
        }
        guard !pattern.isEmpty else { return false }
        frames.removeAll { $0.patternTokens == pattern }
        frames.append(
            InducedFrame(
                patternTokens: pattern,
                roles: roles,
                intent: intent,
                defaultWindowKind: slots.windowKind ?? .downtime,
                confirmCount: 2,
                lastUsedMs: nowMs
            )
        )
        while frames.count > maxFrames {
            if let minIdx = frames.indices.min(by: { frames[$0].lastUsedMs < frames[$1].lastUsedMs }) {
                frames.remove(at: minIdx)
            }
        }
        return true
    }

    static func matchInducedFrame(
        frames: [InducedFrame],
        utterance: NormalizedUtterance,
        contacts: [MeBotContact],
        entityAliases: [String: String]
    ) -> (MeBotIntent, MeBotSlots)? {
        let folded = utterance.foldedText
        for frame in frames {
            if frame.patternTokens.count >= 5,
                Array(frame.patternTokens.prefix(4)) == ["until", "<TIME>", "from", "<TIME>"]
            {
                let tail = frame.patternTokens.dropFirst(4).joined(separator: " ")
                if folded.hasPrefix("until ") && folded.hasSuffix(" \(tail)") {
                    let tr = MeBotClassifier.extractTimeRange(
                        folded: folded,
                        windowKind: frame.defaultWindowKind
                    )
                    if let s = tr.startMin, let e = tr.endMin {
                        return (
                            frame.intent,
                            MeBotSlots(
                                windowKind: frame.defaultWindowKind,
                                startMin: s,
                                endMin: e,
                                daysMask: RoutineWindowSpec.allDaysMask
                            )
                        )
                    }
                }
            } else if frame.patternTokens.first == "<TIME_RANGE>" {
                let tail = frame.patternTokens.dropFirst().joined(separator: " ")
                let suffix = " \(tail)"
                if folded.hasSuffix(suffix) {
                    let prefix = String(folded.dropLast(suffix.count))
                    let tr = MeBotClassifier.extractTimeRange(
                        folded: prefix,
                        windowKind: frame.defaultWindowKind
                    )
                    if let s = tr.startMin, let e = tr.endMin {
                        return (
                            frame.intent,
                            MeBotSlots(
                                windowKind: frame.defaultWindowKind,
                                startMin: s,
                                endMin: e,
                                daysMask: RoutineWindowSpec.allDaysMask
                            )
                        )
                    }
                }
            } else if frame.patternTokens.count == 3,
                frame.patternTokens[0] == "<CONTACT>",
                frame.patternTokens[2] == "<DURATION>",
                utterance.rawTokens.count == 3,
                utterance.rawTokens[1] == frame.patternTokens[1],
                regexGroups(pattern: #"^\d+[hm]$"#, in: utterance.rawTokens[2]) != nil
            {
                let slots = MeBotClassifier.extractSlots(
                    intent: frame.intent,
                    utterance: utterance,
                    contacts: contacts,
                    entityAliases: entityAliases
                )
                if slots.contactId != nil || !slots.ambiguousContactIds.isEmpty {
                    return (frame.intent, slots)
                }
            }
        }
        return nil
    }

    static func computeMutatedVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Int64
    ) -> MeBotVaultState {
        if let mutated = mutateRoutineAndAlertsVault(
            vault: vault,
            intent: intent,
            slots: slots,
            nowMs: nowMs
        ) {
            return mutated
        }
        return mutateProfileAndNotesVault(vault: vault, intent: intent, slots: slots)
    }

    private static func mutateRoutineAndAlertsVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots,
        nowMs: Int64
    ) -> MeBotVaultState? {
        var next = vault
        if intent == .setRoutineWindow {
            let kind = slots.windowKind ?? .downtime
            next.routineWindows[kind] = RoutineWindowSpec(
                kind: kind,
                startMin: slots.startMin ?? 1380,
                endMin: slots.endMin ?? 420,
                daysMask: slots.daysMask ?? RoutineWindowSpec.allDaysMask
            )
            return next
        }
        if intent == .pauseRoutine {
            let durMin = Int64(slots.durationMin ?? 480)
            next.routinePausedUntilMs = nowMs + durMin * 60_000
            return next
        }
        if intent == .setContactEtiquette {
            guard let cid = slots.contactId else { return vault }
            next.contactEtiquette[cid] = slots.etiquetteOverride ?? .vip
            return next
        }
        if intent == .toggleRoutineSharing {
            next.routineSharingEnabled = slots.enabled ?? !vault.routineSharingEnabled
            return next
        }
        if intent == .muteContact {
            return applyMuteContactVault(vault: vault, slots: slots, nowMs: nowMs)
        }
        if intent == .toggleMessagePreviews {
            next.messagePreviewsEnabled = slots.enabled ?? false
            return next
        }
        if intent == .manageCustomSound {
            next.customSoundMode = "default"
            return next
        }
        return nil
    }

    private static func applyMuteContactVault(
        vault: MeBotVaultState,
        slots: MeBotSlots,
        nowMs: Int64
    ) -> MeBotVaultState {
        guard let cid = slots.contactId else { return vault }
        var next = vault
        if slots.enabled == false {
            next.mutedContactsUntilMs.removeValue(forKey: cid)
        } else {
            let durMs = Int64(slots.durationMin ?? 120) * 60_000
            next.mutedContactsUntilMs[cid] = nowMs + durMs
        }
        return next
    }

    private static func mutateProfileAndNotesVault(
        vault: MeBotVaultState,
        intent: MeBotIntent,
        slots: MeBotSlots
    ) -> MeBotVaultState {
        var next = vault
        if intent == .switchPracticeLanguage {
            next.practiceLanguage = slots.languageCode ?? vault.practiceLanguage
            return next
        }
        if intent == .managePaymentHandle {
            guard let rail = slots.paymentRail, let handle = slots.paymentHandle else { return vault }
            next.paymentHandles[rail] = handle
            return next
        }
        if intent == .createChecklist {
            if !slots.checklistItems.isEmpty { next.checklists.append(slots.checklistItems) }
            return next
        }
        if intent == .setReminder {
            guard let text = slots.reminderText else { return vault }
            next.reminders.append(
                MeBotReminderEntry(text: text, bucket: slots.reminderWhenBucket ?? "tomorrow")
            )
            return next
        }
        return next
    }

    static func mergeSlots(base: MeBotSlots, patch: MeBotSlots) -> MeBotSlots {
        var out = base
        applyRoutineAndContactSlotPatch(to: &out, patch: patch)
        applyFeatureSlotPatch(to: &out, patch: patch)
        return out
    }

    private static func applyRoutineAndContactSlotPatch(to out: inout MeBotSlots, patch: MeBotSlots) {
        if let v = patch.windowKind { out.windowKind = v }
        if let v = patch.startMin { out.startMin = v }
        if let v = patch.endMin { out.endMin = v }
        if let v = patch.daysMask { out.daysMask = v }
        if let v = patch.durationMin { out.durationMin = v }
        if let v = patch.contactId {
            out.contactId = v
            out.ambiguousContactIds = []
        } else if !patch.ambiguousContactIds.isEmpty {
            out.ambiguousContactIds = patch.ambiguousContactIds
        }
        if patch.startMin != nil && patch.endMin != nil {
            out.ambiguousTimeOptions = []
        } else if !patch.ambiguousTimeOptions.isEmpty {
            out.ambiguousTimeOptions = patch.ambiguousTimeOptions
        }
        if let v = patch.etiquetteOverride { out.etiquetteOverride = v }
        if let v = patch.enabled { out.enabled = v }
    }

    private static func applyFeatureSlotPatch(to out: inout MeBotSlots, patch: MeBotSlots) {
        if let ps = patch.soundAction, ps != "overview" || out.soundAction == nil {
            out.soundAction = ps
        }
        if let v = patch.languageCode { out.languageCode = v }
        if let v = patch.lookupQuery { out.lookupQuery = v }
        if !patch.checklistItems.isEmpty { out.checklistItems = patch.checklistItems }
        if let v = patch.reminderText { out.reminderText = v }
        if let v = patch.reminderWhenBucket { out.reminderWhenBucket = v }
        if let v = patch.filterTag { out.filterTag = v }
        if let v = patch.filterFacet { out.filterFacet = v }
        if let v = patch.sandboxMode { out.sandboxMode = v }
        if let v = patch.paymentRail { out.paymentRail = v }
        if let v = patch.paymentHandle { out.paymentHandle = v }
    }

    static func regexGroups(
        pattern: String,
        in text: String,
        caseInsensitive: Bool = false
    ) -> [String]? {
        let opts: NSRegularExpression.Options = caseInsensitive ? [.caseInsensitive] : []
        guard let regex = try? NSRegularExpression(pattern: pattern, options: opts) else { return nil }
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        guard let match = regex.firstMatch(in: text, range: nsRange) else { return nil }
        var out: [String] = []
        for idx in 0..<match.numberOfRanges {
            let r = match.range(at: idx)
            if r.location != NSNotFound, let range = Range(r, in: text) {
                out.append(String(text[range]))
            } else {
                out.append("")
            }
        }
        return out
    }
}
