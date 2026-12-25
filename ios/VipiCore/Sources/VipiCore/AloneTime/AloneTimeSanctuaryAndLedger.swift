import Foundation

/// Thread metadata evaluated when folding non-urgent chats in Sanctuary Mode.
public struct SanctuaryChatCandidate: Equatable, Hashable, Sendable {
    public let threadId: String
    public let peerId: String?
    public let isMeThread: Bool
    public let hasUrgentBreakthrough: Bool

    public init(
        threadId: String,
        peerId: String? = nil,
        isMeThread: Bool = false,
        hasUrgentBreakthrough: Bool = false
    ) {
        self.threadId = threadId
        self.peerId = peerId
        self.isMeThread = isMeThread
        self.hasUrgentBreakthrough = hasUrgentBreakthrough
    }
}

/// Input bundle for computing Living Horizon Sanctuary Mode presentation and VipiTown presence.
public struct SanctuaryPresentationInput: Equatable, Hashable, Sendable {
    public let nowMs: Int64
    public let sessionState: AloneTimeSessionState
    public let schedule: LocalRoutineSchedule
    public let validatedVipPeerIds: [String]
    public let threads: [SanctuaryChatCandidate]
    public let shareAmbientStatus: Bool
    public let ambientPreset: AloneTimeAmbientPreset
    public let rounding: AloneTimeRoundingGranularity

    public init(
        nowMs: Int64,
        sessionState: AloneTimeSessionState,
        schedule: LocalRoutineSchedule,
        validatedVipPeerIds: [String],
        threads: [SanctuaryChatCandidate],
        shareAmbientStatus: Bool = true,
        ambientPreset: AloneTimeAmbientPreset = .quietlyAlone,
        rounding: AloneTimeRoundingGranularity = .thirtyMin
    ) {
        self.nowMs = nowMs
        self.sessionState = sessionState
        self.schedule = schedule
        self.validatedVipPeerIds = validatedVipPeerIds
        self.threads = threads
        self.shareAmbientStatus = shareAmbientStatus
        self.ambientPreset = ambientPreset
        self.rounding = rounding
    }
}

/// Resolved Sanctuary Mode UI flags and coarse privacy-rounded VipiTown status.
public struct SanctuaryPresentationState: Equatable, Hashable, Sendable {
    public let isSanctuaryActive: Bool
    public let useWarmDesaturatedPalette: Bool
    public let hideUnreadBadgeCounts: Bool
    public let foldNonUrgentChats: Bool
    public let visibleThreadIds: [String]
    public let foldedNonUrgentChatCount: Int
    public let vipiTownZone: VipiTownZone
    public let vipiTownVibe: VipiTownVibe
    public let emittedAmbientPreset: AloneTimeAmbientPreset
    public let aloneTimeUntilMs: Int64?

    public init(
        isSanctuaryActive: Bool,
        useWarmDesaturatedPalette: Bool,
        hideUnreadBadgeCounts: Bool,
        foldNonUrgentChats: Bool,
        visibleThreadIds: [String],
        foldedNonUrgentChatCount: Int,
        vipiTownZone: VipiTownZone,
        vipiTownVibe: VipiTownVibe,
        emittedAmbientPreset: AloneTimeAmbientPreset,
        aloneTimeUntilMs: Int64?
    ) {
        self.isSanctuaryActive = isSanctuaryActive
        self.useWarmDesaturatedPalette = useWarmDesaturatedPalette
        self.hideUnreadBadgeCounts = hideUnreadBadgeCounts
        self.foldNonUrgentChats = foldNonUrgentChats
        self.visibleThreadIds = visibleThreadIds
        self.foldedNonUrgentChatCount = foldedNonUrgentChatCount
        self.vipiTownZone = vipiTownZone
        self.vipiTownVibe = vipiTownVibe
        self.emittedAmbientPreset = emittedAmbientPreset
        self.aloneTimeUntilMs = aloneTimeUntilMs
    }
}

/// Pure projector for Sanctuary Mode UI presentation and coarse VipiTown `"alone_time_until"`.
public enum SanctuaryPresentationProjector: Sendable {
    public static func roundAloneTimeUntilMs(
        nowMs: Int64,
        rawEndsAtMs: Int64,
        granularity: AloneTimeRoundingGranularity
    ) -> Int64 {
        let quantum = granularity.quantumMs
        let halfUp = ((rawEndsAtMs + (quantum / 2)) / quantum) * quantum
        if halfUp <= nowMs {
            return ((nowMs / quantum) + 1) * quantum
        }
        return halfUp
    }

    public static func project(_ input: SanctuaryPresentationInput) -> SanctuaryPresentationState {
        let syncedSchedule = AloneTimeSessionEngine.projectOntoRoutineSchedule(
            schedule: input.schedule,
            state: input.sessionState,
            nowMs: input.nowMs
        )
        let routineEval = LocalRoutineEngine.evaluate(schedule: syncedSchedule, nowMs: input.nowMs)
        if !input.sessionState.phase.isSanctuaryActive {
            return SanctuaryPresentationState(
                isSanctuaryActive: false,
                useWarmDesaturatedPalette: false,
                hideUnreadBadgeCounts: false,
                foldNonUrgentChats: false,
                visibleThreadIds: input.threads.map(\.threadId),
                foldedNonUrgentChatCount: 0,
                vipiTownZone: routineEval.zone,
                vipiTownVibe: routineEval.vibe,
                emittedAmbientPreset: .none,
                aloneTimeUntilMs: nil
            )
        }
        let activeVips = Set(input.validatedVipPeerIds.prefix(AloneTimeConstants.maxVipPeers))
        let visibleIds = input.threads
            .filter { thread in
                if thread.isMeThread || thread.hasUrgentBreakthrough {
                    return true
                }
                if let peerId = thread.peerId, activeVips.contains(peerId) {
                    return true
                }
                return false
            }
            .map(\.threadId)
        let foldedCount = input.threads.count - visibleIds.count
        let sessionEnd = input.sessionState.sessionEndsAtMs
        let shouldEmitPresence =
            input.shareAmbientStatus
            && input.ambientPreset != .none
            && sessionEnd != nil
            && (sessionEnd ?? 0) > input.nowMs
        let rawHoldEnd: Int64?
        if let sEnd = sessionEnd, let rEnd = routineEval.holdEndsAtMs {
            rawHoldEnd = max(sEnd, rEnd)
        } else {
            rawHoldEnd = sessionEnd
        }
        let roundedUntil: Int64?
        if shouldEmitPresence, let targetEnd = rawHoldEnd {
            roundedUntil = roundAloneTimeUntilMs(
                nowMs: input.nowMs,
                rawEndsAtMs: targetEnd,
                granularity: input.rounding
            )
        } else {
            roundedUntil = nil
        }
        return SanctuaryPresentationState(
            isSanctuaryActive: true,
            useWarmDesaturatedPalette: true,
            hideUnreadBadgeCounts: true,
            foldNonUrgentChats: true,
            visibleThreadIds: visibleIds,
            foldedNonUrgentChatCount: foldedCount,
            vipiTownZone: routineEval.zone,
            vipiTownVibe: routineEval.vibe,
            emittedAmbientPreset: shouldEmitPresence ? input.ambientPreset : .none,
            aloneTimeUntilMs: roundedUntil
        )
    }
}

/// Events updating the local-only guilt-free `"Moments Kept"` reflection ledger.
public enum MomentsKeptEvent: Equatable, Hashable, Sendable {
    case sessionEnded(elapsedDurationMs: Int64, epochDay: Int)
    case shelfOffRampEnjoyed(kind: AloneTimeShelfKind, epochDay: Int)
    case unwindJournalSaved(epochDay: Int)
    case accountDeletedOrErased
}

/// Atomic local wipe specification executed on `AccountDeletion` or primary device sign-out.
public struct AloneTimeErasurePlan: Equatable, Hashable, Sendable {
    public let vaultKindsToWipe: Set<String>
    public let appGroupKeysToRemove: Set<String>
    public let stopOsDeviceActivityMonitors: Bool
    public let stopAndroidSpecialUseFgs: Bool
    public let clearManagedSettingsShields: Bool

    public init(
        vaultKindsToWipe: Set<String> = AloneTimeConstants.allLocalVaultKinds,
        appGroupKeysToRemove: Set<String> = AloneTimeConstants.appGroupSnapshotKeys,
        stopOsDeviceActivityMonitors: Bool = true,
        stopAndroidSpecialUseFgs: Bool = true,
        clearManagedSettingsShields: Bool = true
    ) {
        self.vaultKindsToWipe = vaultKindsToWipe
        self.appGroupKeysToRemove = appGroupKeysToRemove
        self.stopOsDeviceActivityMonitors = stopOsDeviceActivityMonitors
        self.stopAndroidSpecialUseFgs = stopAndroidSpecialUseFgs
        self.clearManagedSettingsShields = clearManagedSettingsShields
    }
}

/// Local-only non-punitive `"Moments Kept"` reflection ledger (zero streaks, zero telemetry).
public struct MomentsKeptLedger: Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let empty = MomentsKeptLedger()

    private static let allowedKeys: Set<String> = [
        "version",
        "quiet_windows_kept",
        "media_off_ramps_enjoyed",
        "offline_hobbies_enjoyed",
        "immersion_bites_enjoyed",
        "unwind_journal_notes_saved",
        "last_updated_epoch_day"
    ]

    public let version: Int
    public let quietWindowsKept: Int
    public let mediaOffRampsEnjoyed: Int
    public let offlineHobbiesEnjoyed: Int
    public let immersionBitesEnjoyed: Int
    public let unwindJournalNotesSaved: Int
    public let lastUpdatedEpochDay: Int?

    public init(
        version: Int = MomentsKeptLedger.currentVersion,
        quietWindowsKept: Int = 0,
        mediaOffRampsEnjoyed: Int = 0,
        offlineHobbiesEnjoyed: Int = 0,
        immersionBitesEnjoyed: Int = 0,
        unwindJournalNotesSaved: Int = 0,
        lastUpdatedEpochDay: Int? = nil
    ) {
        self.version = version
        self.quietWindowsKept = quietWindowsKept
        self.mediaOffRampsEnjoyed = mediaOffRampsEnjoyed
        self.offlineHobbiesEnjoyed = offlineHobbiesEnjoyed
        self.immersionBitesEnjoyed = immersionBitesEnjoyed
        self.unwindJournalNotesSaved = unwindJournalNotesSaved
        self.lastUpdatedEpochDay = lastUpdatedEpochDay
    }

    public func apply(_ event: MomentsKeptEvent) -> MomentsKeptLedger {
        switch event {
        case .sessionEnded(let elapsedDurationMs, let epochDay):
            guard elapsedDurationMs >= AloneTimeConstants.minMeaningfulMomentMs else {
                return self
            }
            return MomentsKeptLedger(
                version: version,
                quietWindowsKept: quietWindowsKept + 1,
                mediaOffRampsEnjoyed: mediaOffRampsEnjoyed,
                offlineHobbiesEnjoyed: offlineHobbiesEnjoyed,
                immersionBitesEnjoyed: immersionBitesEnjoyed,
                unwindJournalNotesSaved: unwindJournalNotesSaved,
                lastUpdatedEpochDay: nextEpochDay(epochDay)
            )
        case .shelfOffRampEnjoyed(let kind, let epochDay):
            return MomentsKeptLedger(
                version: version,
                quietWindowsKept: quietWindowsKept,
                mediaOffRampsEnjoyed: mediaOffRampsEnjoyed + (kind == .mediaQueue ? 1 : 0),
                offlineHobbiesEnjoyed: offlineHobbiesEnjoyed + (kind == .offlineHobby ? 1 : 0),
                immersionBitesEnjoyed: immersionBitesEnjoyed + (kind == .immersionBite ? 1 : 0),
                unwindJournalNotesSaved: unwindJournalNotesSaved,
                lastUpdatedEpochDay: nextEpochDay(epochDay)
            )
        case .unwindJournalSaved(let epochDay):
            return MomentsKeptLedger(
                version: version,
                quietWindowsKept: quietWindowsKept,
                mediaOffRampsEnjoyed: mediaOffRampsEnjoyed,
                offlineHobbiesEnjoyed: offlineHobbiesEnjoyed,
                immersionBitesEnjoyed: immersionBitesEnjoyed,
                unwindJournalNotesSaved: unwindJournalNotesSaved + 1,
                lastUpdatedEpochDay: nextEpochDay(epochDay)
            )
        case .accountDeletedOrErased:
            return Self.empty
        }
    }

    private func nextEpochDay(_ candidate: Int) -> Int {
        if let existing = lastUpdatedEpochDay {
            return max(existing, candidate)
        }
        return candidate
    }

    public var canonicalJSONString: String {
        CollabJsonValue.object([
            "version": .int(Int64(version)),
            "quiet_windows_kept": .int(Int64(quietWindowsKept)),
            "media_off_ramps_enjoyed": .int(Int64(mediaOffRampsEnjoyed)),
            "offline_hobbies_enjoyed": .int(Int64(offlineHobbiesEnjoyed)),
            "immersion_bites_enjoyed": .int(Int64(immersionBitesEnjoyed)),
            "unwind_journal_notes_saved": .int(Int64(unwindJournalNotesSaved)),
            "last_updated_epoch_day": lastUpdatedEpochDay.map { .int(Int64($0)) } ?? .null
        ]).canonicalJSONString
    }

    public static func buildErasurePlan() -> AloneTimeErasurePlan {
        AloneTimeErasurePlan()
    }

    /// Parses local ledger JSON, failing closed on any punitive streak or telemetry key.
    public static func parseLocalJson(_ json: String) -> MomentsKeptLedger? {
        guard let root = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(json.utf8)),
            let dict = root.objectValue,
            allowedKeys.isSuperset(of: dict.keys),
            let versionVal = dict["version"]?.intValue,
            Int(versionVal) == currentVersion,
            let quiet = dict["quiet_windows_kept"]?.intValue,
            let media = dict["media_off_ramps_enjoyed"]?.intValue,
            let hobbies = dict["offline_hobbies_enjoyed"]?.intValue,
            let immersion = dict["immersion_bites_enjoyed"]?.intValue,
            let unwind = dict["unwind_journal_notes_saved"]?.intValue,
            quiet >= 0,
            media >= 0,
            hobbies >= 0,
            immersion >= 0,
            unwind >= 0
        else {
            return nil
        }
        let lastDay: Int?
        if let rawDay = dict["last_updated_epoch_day"], rawDay != .null {
            guard let parsedDay = rawDay.intValue else { return nil }
            lastDay = Int(parsedDay)
        } else {
            lastDay = nil
        }
        return MomentsKeptLedger(
            version: Int(versionVal),
            quietWindowsKept: Int(quiet),
            mediaOffRampsEnjoyed: Int(media),
            offlineHobbiesEnjoyed: Int(hobbies),
            immersionBitesEnjoyed: Int(immersion),
            unwindJournalNotesSaved: Int(unwind),
            lastUpdatedEpochDay: lastDay
        )
    }
}
