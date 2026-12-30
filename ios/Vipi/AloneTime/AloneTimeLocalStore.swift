import Foundation
import Observation
import VipiCore

/// Tier 1 Alone Time duration presets (`25m`, `45m`, `90m`, `Until morning`).
enum AloneTimeDurationPreset: String, CaseIterable, Codable, Equatable, Identifiable, Sendable {
    case minutes25 = "25m"
    case minutes45 = "45m"
    case minutes90 = "90m"
    case untilMorning = "until_morning"

    var id: String { rawValue }

    var localizedLabel: String {
        switch self {
        case .minutes25:
            return String(localized: "25m")
        case .minutes45:
            return String(localized: "45m")
        case .minutes90:
            return String(localized: "90m")
        case .untilMorning:
            return String(localized: "Until morning")
        }
    }

    func resolveDurationMs(nowMs: Int64, timeZone: TimeZone = .current) -> Int64 {
        switch self {
        case .minutes25:
            return 25 * 60_000
        case .minutes45:
            return 45 * 60_000
        case .minutes90:
            return 90 * 60_000
        case .untilMorning:
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = timeZone
            let nowDate = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1_000.0)
            let todayMorning = calendar.date(
                bySettingHour: 7,
                minute: 0,
                second: 0,
                of: nowDate
            )
            let candidateMorning: Date
            if let todayMorning,
                Int64(todayMorning.timeIntervalSince1970 * 1_000)
                    > nowMs + AloneTimeConstants.minSessionDurationMs
            {
                candidateMorning = todayMorning
            } else {
                let tomorrow = calendar.date(byAdding: .day, value: 1, to: nowDate) ?? nowDate
                candidateMorning =
                    calendar.date(bySettingHour: 7, minute: 0, second: 0, of: tomorrow)
                    ?? nowDate.addingTimeInterval(8 * 3_600)
            }
            let rawDelta = Int64(candidateMorning.timeIntervalSince1970 * 1_000) - nowMs
            return min(
                max(rawDelta, AloneTimeConstants.minSessionDurationMs),
                AloneTimeConstants.maxSessionDurationMs
            )
        }
    }
}

/// Compact tactile Sanctuary timer pills (`5m` legacy override + calm `15m`, `30m`, `1h`, `2h` presets).
enum SanctuaryQuickDuration: String, CaseIterable, Identifiable, Sendable {
    case minutes5 = "5m"
    case minutes15 = "15m"
    case minutes30 = "30m"
    case hour1 = "1h"
    case hours2 = "2h"

    static let sanctuaryPresets: [SanctuaryQuickDuration] = [
        .minutes15, .minutes30, .hour1, .hours2
    ]

    var id: String { rawValue }

    var label: String {
        switch self {
        case .minutes5: return String(localized: "5m")
        case .minutes15: return String(localized: "15m")
        case .minutes30: return String(localized: "30m")
        case .hour1: return String(localized: "1h")
        case .hours2: return String(localized: "2h")
        }
    }

    var durationMs: Int64 {
        switch self {
        case .minutes5: return 5 * 60_000
        case .minutes15: return 15 * 60_000
        case .minutes30: return 30 * 60_000
        case .hour1: return 60 * 60_000
        case .hours2: return 120 * 60_000
        }
    }
}

/// Shared non-secret gating snapshot read by incoming call / ring handlers during Alone Time.
struct AloneTimeSanctuaryGate: Codable, Equatable, Sendable {
    let isActive: Bool
    let vipPeerIds: [String]
    let expiresAtMs: Int64?

    static let inactive = AloneTimeSanctuaryGate(isActive: false, vipPeerIds: [], expiresAtMs: nil)

    /// Returns `true` when an incoming ring from `peerId` is allowed to sound/break through.
    /// Non-VIP peers are silently held while Sanctuary is active and unexpired.
    func allowsIncomingRing(from peerId: String, nowMs: Int64) -> Bool {
        guard isActive else { return true }
        if let expiresAtMs, nowMs >= expiresAtMs { return true }
        let normalized = peerId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !normalized.isEmpty else { return false }
        return vipPeerIds.contains { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == normalized }
    }
}

private struct PersistedAloneTimeSessionRecord: Codable {
    let phase: String
    let source: String
    let preset: String
    let zone: String
    let vibe: String
    let sessionStartedAtMs: Int64?
    let sessionEndsAtMs: Int64?
    let shortOverrideEndsAtMs: Int64?
    let quickCheckEndsAtMs: Int64?
    let quickChecksUsedInWindow: Int
    let cooldownEndsAtMs: Int64?
    let dismissedRoutineHoldEndsAtMs: Int64?
    let driftCountInWindow: Int
    let pendingUnwindJournalOffer: Bool
}

private struct PersistedAloneTimeCooldownRecord: Codable {
    let cooldownEndsAtMs: Int64?
    let dismissedRoutineHoldEndsAtMs: Int64?
}

private struct PersistedAloneTimeVipRecord: Codable {
    let vipPeerIds: [String]
}

private struct PersistedAloneTimeShelfItemRecord: Codable {
    let id: String
    let kind: String
    let targetRef: String
    let durationMinutes: Int
}

private struct PersistedAloneTimeShelfRecord: Codable {
    let items: [PersistedAloneTimeShelfItemRecord]
}

@MainActor
private final class WeakAloneTimeStoreBox {
    weak var store: AloneTimeLocalStore?
    init(_ store: AloneTimeLocalStore) {
        self.store = store
    }
}

/// Local-only persistence and state coordinator for Floor `-1 →` **Alone Time** (Tier 1 zero-perm
/// restorative downtime guardian).
///
/// Backed directly by `VipiCore`'s `AloneTimeSessionEngine`, `AloneTimeVipPolicy`,
/// `AloneTimeShelfValidator`, `SanctuaryPresentationProjector`, `MomentsKeptLedger`, and
/// `AntiHabituationSelector`, with iCloud backup exclusion and atomic wipe on account deletion.
@MainActor
@Observable
final class AloneTimeLocalStore {
    static let directoryName = "AloneTime"
    private static let kindSession = "alone-time-session"
    private static let kindCooldown = "alone-time-cooldown"
    private static let kindShelf = "alone-time-shelf"
    private static let kindVipPeers = "alone-time-vip-peers"
    private static let kindLedger = "alone-time-moments-ledger"
    private static let kindSanctuaryGate = "alone-time-sanctuary-gate"
    static let sanctuaryGateFileName = "alone-time-sanctuary-gate.json"
    static let sanctuaryGateDefaultsKey = "vipi.alone_time.sanctuary_gate.v1"
    static let sharedAppGroupIdentifier = "group.co.fallsoft.vipi.notifications"
    static var defaultSharedGroupRoot: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: sharedAppGroupIdentifier)?
            .appendingPathComponent("Messages", isDirectory: true)
    }
    private static var liveStores: [WeakAloneTimeStoreBox] = []

    private let baseDirectory: URL
    private let sharedGroupRoot: URL?
    private let defaults: UserDefaults
    private let selfPeerId: String
    private let timeZoneProvider: () -> TimeZone
    private let clockMs: () -> Int64

    private var trackedPromptId: String?
    private var trackedInterruptKind: MicroInterruptKind?
    private var trackedShelfItemId: String?
    private var accountedSessionStartMs: Int64?
    private(set) var shortOverrideEndsAtMs: Int64?

    private(set) var selectedPreset: AloneTimeDurationPreset = .minutes45
    private(set) var sessionState = AloneTimeSessionState()
    private(set) var vipPeerIds: [String] = []
    private(set) var lastVipRejections: [AloneTimeVipRejection] = []
    private(set) var shelf: AloneTimeShelf = AloneTimeLocalStore.defaultRestorativeShelf()
    private(set) var momentsLedger: MomentsKeptLedger = .empty
    private(set) var activeMicroInterrupt: MicroInterruptDecision?
    private(set) var ambientPreset: AloneTimeAmbientPreset = .quietlyAlone
    private(set) var shareAmbientStatus = true

    var storeDirectoryURL: URL {
        baseDirectory.appendingPathComponent(Self.directoryName, isDirectory: true)
    }

    func fileURL(forVaultKind vaultKind: String) -> URL {
        storeDirectoryURL.appendingPathComponent("\(vaultKind).json", isDirectory: false)
    }

    init(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        selfPeerId: String = "self",
        sharedGroupRoot: URL? = AloneTimeLocalStore.defaultSharedGroupRoot,
        timeZoneProvider: @escaping () -> TimeZone = { .current },
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) }
    ) {
        self.baseDirectory = baseDirectory
        self.sharedGroupRoot = sharedGroupRoot
        self.defaults = defaults
        self.selfPeerId = selfPeerId
        self.timeZoneProvider = timeZoneProvider
        self.clockMs = clockMs
        Self.registerInstance(self)
        loadFromDisk()
    }

    func selectPreset(_ preset: AloneTimeDurationPreset) {
        selectedPreset = preset
    }

    @discardableResult
    func startSession(
        preset: AloneTimeDurationPreset? = nil,
        customDurationMs: Int64? = nil,
        nowMs: Int64? = nil
    ) -> AloneTimeSessionState {
        let chosen = preset ?? selectedPreset
        let timestamp = nowMs ?? clockMs()
        selectedPreset = chosen
        accountedSessionStartMs = nil
        activeMicroInterrupt = nil
        let rawDurationMs =
            customDurationMs ?? chosen.resolveDurationMs(nowMs: timestamp, timeZone: timeZoneProvider())
        let safeRequestedMs = min(
            max(rawDurationMs, 60_000),
            AloneTimeConstants.maxSessionDurationMs
        )
        shortOverrideEndsAtMs =
            safeRequestedMs < AloneTimeConstants.minSessionDurationMs
            ? (timestamp + safeRequestedMs)
            : nil
        let engineDurationMs = min(
            max(safeRequestedMs, AloneTimeConstants.minSessionDurationMs),
            AloneTimeConstants.maxSessionDurationMs
        )
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .manualStart(
                nowMs: timestamp,
                durationMs: engineDurationMs,
                zone: .home,
                vibe: .quiet
            )
        )
        persistSessionAndCooldown()
        return sessionState
    }

    var effectiveSessionEndsAtMs: Int64? {
        shortOverrideEndsAtMs ?? sessionState.sessionEndsAtMs
    }

    var sanctuaryGate: AloneTimeSanctuaryGate {
        let normalizedVip =
            vipPeerIds
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
            .filter { !$0.isEmpty }
        return AloneTimeSanctuaryGate(
            isActive: sessionState.phase.isSanctuaryActive,
            vipPeerIds: normalizedVip,
            expiresAtMs: effectiveSessionEndsAtMs
        )
    }

    static func currentSanctuaryGate(defaults: UserDefaults = .standard) -> AloneTimeSanctuaryGate {
        liveStores.removeAll { $0.store == nil }
        if let activeStore = liveStores.last?.store {
            return activeStore.sanctuaryGate
        }
        guard let data = defaults.data(forKey: sanctuaryGateDefaultsKey),
            let decoded = try? JSONDecoder().decode(AloneTimeSanctuaryGate.self, from: data)
        else {
            return .inactive
        }
        return decoded
    }

    @discardableResult
    func earlyExitOneTap(nowMs: Int64? = nil) -> AloneTimeSessionState {
        let timestamp = nowMs ?? clockMs()
        recordMeaningfulWindowIfEligible(endTimestampMs: timestamp)
        activeMicroInterrupt = nil
        shortOverrideEndsAtMs = nil
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .earlyExitOneTap(
                nowMs: timestamp,
                cooldownDurationMs: AloneTimeConstants.earlyExitAutoCooldownMs
            )
        )
        persistSessionAndCooldown()
        return sessionState
    }

    @discardableResult
    func requestQuickCheckPass(nowMs: Int64? = nil) -> AloneTimeSessionState {
        let timestamp = nowMs ?? clockMs()
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .requestQuickCheckPass(nowMs: timestamp)
        )
        if sessionState.phase == .reEntryReflection {
            _ = selectNextMicroInterrupt(nowMs: timestamp)
        }
        persistSessionAndCooldown()
        return sessionState
    }

    @discardableResult
    func recordDriftAndSelectInterrupt(
        nowMs: Int64? = nil,
        mirrorOptInEnabled: Bool = false,
        cameraPermissionGranted: Bool = false
    ) -> MicroInterruptDecision? {
        let timestamp = nowMs ?? clockMs()
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .recordDriftDetected(nowMs: timestamp)
        )
        guard sessionState.phase == .active else { return nil }
        persistSessionAndCooldown()
        return selectNextMicroInterrupt(
            nowMs: timestamp,
            mirrorOptInEnabled: mirrorOptInEnabled,
            cameraPermissionGranted: cameraPermissionGranted
        )
    }

    @discardableResult
    func advanceClock(
        nowMs: Int64? = nil,
        enableEndWindowReflection: Bool = true
    ) -> AloneTimeSessionState {
        let timestamp = nowMs ?? clockMs()
        let wasActive = sessionState.phase.isSanctuaryActive
        let shortEnd = shortOverrideEndsAtMs
        let endedTarget = shortEnd ?? sessionState.sessionEndsAtMs
        let shortExpired = wasActive && shortEnd != nil && timestamp >= shortEnd!
        if wasActive, let endedTarget, timestamp >= endedTarget {
            recordMeaningfulWindowIfEligible(endTimestampMs: endedTarget)
        }
        let engineNowMs: Int64
        if shortExpired {
            engineNowMs = sessionState.sessionEndsAtMs ?? timestamp
        } else {
            engineNowMs = timestamp
        }
        let nextState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .advanceClock(
                nowMs: engineNowMs,
                enableEndWindowReflection: enableEndWindowReflection
            )
        )
        let nextShortOverride = nextState.phase.isSanctuaryActive ? shortOverrideEndsAtMs : nil
        if nextState != sessionState || nextShortOverride != shortOverrideEndsAtMs {
            sessionState = nextState
            shortOverrideEndsAtMs = nextShortOverride
            persistSessionAndCooldown()
        }
        return sessionState
    }

    @discardableResult
    func syncWithRoutine(
        schedule: LocalRoutineSchedule,
        nowMs: Int64? = nil,
        autoActivateOnAlertHold: Bool = true
    ) -> AloneTimeSessionState {
        let timestamp = nowMs ?? clockMs()
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .syncWithLocalRoutine(
                nowMs: timestamp,
                schedule: schedule,
                autoActivateOnAlertHold: autoActivateOnAlertHold
            )
        )
        persistSessionAndCooldown()
        return sessionState
    }

    @discardableResult
    func configureVipPeers(
        _ candidates: [AloneTimeVipCandidate]
    ) -> AloneTimeVipValidationResult {
        let validated = AloneTimeVipPolicy.validateCandidates(
            selfPeerId: selfPeerId,
            candidates: candidates
        )
        vipPeerIds = validated.acceptedPeerIds
        lastVipRejections = validated.rejected
        persistCodable(
            PersistedAloneTimeVipRecord(vipPeerIds: vipPeerIds),
            forVaultKind: Self.kindVipPeers
        )
        persistSanctuaryGate()
        return validated
    }

    @discardableResult
    func configureShelf(
        _ candidates: [AloneTimeShelfItem]
    ) -> AloneTimeShelfValidationResult {
        let validated = AloneTimeShelfValidator.buildShelf(candidates: candidates)
        shelf = validated.shelf
        let record = PersistedAloneTimeShelfRecord(
            items: shelf.items.map {
                PersistedAloneTimeShelfItemRecord(
                    id: $0.id,
                    kind: $0.kind.rawValue,
                    targetRef: $0.targetRef,
                    durationMinutes: $0.durationMinutes
                )
            }
        )
        persistCodable(record, forVaultKind: Self.kindShelf)
        return validated
    }

    func recordShelfOffRampEnjoyed(_ kind: AloneTimeShelfKind, nowMs: Int64? = nil) {
        let timestamp = nowMs ?? clockMs()
        momentsLedger = momentsLedger.apply(
            .shelfOffRampEnjoyed(kind: kind, epochDay: epochDayAt(timestamp))
        )
        persistMomentsLedger()
    }

    func completeReflectionAndSaveUnwindNote(
        _ noteText: String,
        nowMs: Int64? = nil,
        onForwardNoteToMe: (String) -> Void = { _ in }
    ) {
        let timestamp = nowMs ?? clockMs()
        let cleaned = noteText.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleaned.isEmpty {
            momentsLedger = momentsLedger.apply(
                .unwindJournalSaved(epochDay: epochDayAt(timestamp))
            )
            persistMomentsLedger()
            onForwardNoteToMe(cleaned)
        }
        if sessionState.phase == .reEntryReflection {
            shortOverrideEndsAtMs = nil
            sessionState = AloneTimeSessionEngine.step(
                state: sessionState,
                event: .completeReflection(nowMs: timestamp)
            )
            persistSessionAndCooldown()
        }
        activeMicroInterrupt = nil
    }

    func projectSanctuary(
        schedule: LocalRoutineSchedule,
        threads: [SanctuaryChatCandidate] = [],
        nowMs: Int64? = nil
    ) -> SanctuaryPresentationState {
        let timestamp = nowMs ?? clockMs()
        return SanctuaryPresentationProjector.project(
            SanctuaryPresentationInput(
                nowMs: timestamp,
                sessionState: sessionState,
                schedule: schedule,
                validatedVipPeerIds: vipPeerIds,
                threads: threads,
                shareAmbientStatus: shareAmbientStatus,
                ambientPreset: ambientPreset,
                rounding: .thirtyMin
            )
        )
    }

    func remainingSessionMinutes(nowMs: Int64? = nil) -> Int {
        guard let endMs = effectiveSessionEndsAtMs else { return 0 }
        let timestamp = nowMs ?? clockMs()
        let remMs = max(0, endMs - timestamp)
        return Int((remMs + 59_999) / 60_000)
    }

    func remainingSessionSeconds(nowMs: Int64? = nil) -> Int {
        guard let endMs = effectiveSessionEndsAtMs else { return 0 }
        let timestamp = nowMs ?? clockMs()
        let remMs = max(0, endMs - timestamp)
        return Int((remMs + 999) / 1_000)
    }

    func remainingSessionFraction(nowMs: Int64? = nil) -> Double {
        guard sessionState.phase.isSanctuaryActive,
            let startMs = sessionState.sessionStartedAtMs,
            let endMs = effectiveSessionEndsAtMs
        else { return 1.0 }
        let timestamp = nowMs ?? clockMs()
        let totalMs = Double(max(1, endMs - startMs))
        return min(1.0, max(0.0, Double(endMs - timestamp) / totalMs))
    }

    func remainingCooldownMinutes(nowMs: Int64? = nil) -> Int {
        guard let endMs = sessionState.cooldownEndsAtMs else { return 0 }
        let timestamp = nowMs ?? clockMs()
        let remMs = max(0, endMs - timestamp)
        return Int((remMs + 59_999) / 60_000)
    }

    private func selectNextMicroInterrupt(
        nowMs: Int64,
        mirrorOptInEnabled: Bool = false,
        cameraPermissionGranted: Bool = false
    ) -> MicroInterruptDecision {
        let seed = "\(sessionState.sessionStartedAtMs ?? nowMs)"
        let decision = AntiHabituationSelector.select(
            MicroInterruptSelectionInput(
                sessionSeed: seed,
                driftIndexOneBased: max(1, sessionState.driftCountInWindow),
                mirrorOptInEnabled: mirrorOptInEnabled,
                cameraPermissionGranted: cameraPermissionGranted,
                previousKind: trackedInterruptKind,
                previousPromptId: trackedPromptId,
                previousShelfItemId: trackedShelfItemId,
                shelf: shelf
            )
        )
        trackedInterruptKind = decision.kind
        trackedPromptId = decision.nextTrackedPromptId
        trackedShelfItemId = decision.suggestedShelfItemId ?? trackedShelfItemId
        activeMicroInterrupt = decision
        return decision
    }

    private func recordMeaningfulWindowIfEligible(endTimestampMs: Int64) {
        guard let started = sessionState.sessionStartedAtMs,
            sessionState.phase.isSanctuaryActive,
            accountedSessionStartMs != started
        else {
            return
        }
        accountedSessionStartMs = started
        let elapsed = max(0, endTimestampMs - started)
        let updated = momentsLedger.apply(
            .sessionEnded(elapsedDurationMs: elapsed, epochDay: epochDayAt(endTimestampMs))
        )
        if updated != momentsLedger {
            momentsLedger = updated
            persistMomentsLedger()
        }
    }

    private func epochDayAt(_ timestampMs: Int64) -> Int {
        Int(timestampMs / 86_400_000)
    }

    fileprivate func resetInMemoryForErasure() {
        sessionState = AloneTimeSessionEngine.step(
            state: sessionState,
            event: .accountSignedOutOrErased
        )
        momentsLedger = momentsLedger.apply(.accountDeletedOrErased)
        vipPeerIds = []
        lastVipRejections = []
        shelf = Self.defaultRestorativeShelf()
        activeMicroInterrupt = nil
        selectedPreset = .minutes45
        trackedPromptId = nil
        trackedInterruptKind = nil
        trackedShelfItemId = nil
        accountedSessionStartMs = nil
        shortOverrideEndsAtMs = nil
    }

    private func persistSessionAndCooldown() {
        let sessionRecord = PersistedAloneTimeSessionRecord(
            phase: sessionState.phase.rawValue,
            source: sessionState.source.rawValue,
            preset: selectedPreset.rawValue,
            zone: sessionState.zone.rawValue,
            vibe: sessionState.vibe.rawValue,
            sessionStartedAtMs: sessionState.sessionStartedAtMs,
            sessionEndsAtMs: sessionState.sessionEndsAtMs,
            shortOverrideEndsAtMs: shortOverrideEndsAtMs,
            quickCheckEndsAtMs: sessionState.quickCheckEndsAtMs,
            quickChecksUsedInWindow: sessionState.quickChecksUsedInWindow,
            cooldownEndsAtMs: sessionState.cooldownEndsAtMs,
            dismissedRoutineHoldEndsAtMs: sessionState.dismissedRoutineHoldEndsAtMs,
            driftCountInWindow: sessionState.driftCountInWindow,
            pendingUnwindJournalOffer: sessionState.pendingUnwindJournalOffer
        )
        persistCodable(sessionRecord, forVaultKind: Self.kindSession)
        let cooldownRecord = PersistedAloneTimeCooldownRecord(
            cooldownEndsAtMs: sessionState.cooldownEndsAtMs,
            dismissedRoutineHoldEndsAtMs: sessionState.dismissedRoutineHoldEndsAtMs
        )
        persistCodable(cooldownRecord, forVaultKind: Self.kindCooldown)
        persistSanctuaryGate()
    }

    private func persistSanctuaryGate() {
        let gate = sanctuaryGate
        persistCodable(gate, forVaultKind: Self.kindSanctuaryGate)
        if let data = try? JSONEncoder().encode(gate) {
            defaults.set(data, forKey: Self.sanctuaryGateDefaultsKey)
        }
        guard let sharedGroupRoot else { return }
        var mirrorPayload: [String: Any] = [
            "isActive": gate.isActive,
            "vipPeerIds": gate.vipPeerIds
        ]
        if let expiresAtMs = gate.expiresAtMs {
            mirrorPayload["expiresAtMs"] = expiresAtMs
        }
        guard let mirrorData = try? JSONSerialization.data(withJSONObject: mirrorPayload, options: [.sortedKeys])
        else { return }
        let fm = FileManager.default
        var dirURL = sharedGroupRoot
        let fileURL = dirURL.appendingPathComponent(Self.sanctuaryGateFileName, isDirectory: false)
        do {
            if !fm.fileExists(atPath: dirURL.path) {
                try fm.createDirectory(
                    at: dirURL,
                    withIntermediateDirectories: true,
                    attributes: [.posixPermissions: 0o700]
                )
            }
            var dirValues = URLResourceValues()
            dirValues.isExcludedFromBackup = true
            try? dirURL.setResourceValues(dirValues)
            try mirrorData.write(
                to: fileURL,
                options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
            )
            var fileURLMut = fileURL
            var fileValues = URLResourceValues()
            fileValues.isExcludedFromBackup = true
            try? fileURLMut.setResourceValues(fileValues)
        } catch {
            return
        }
    }

    private func persistMomentsLedger() {
        writeProtectedData(
            Data(momentsLedger.canonicalJSONString.utf8),
            to: fileURL(forVaultKind: Self.kindLedger)
        )
    }

    private func persistCodable<T: Encodable>(_ value: T, forVaultKind vaultKind: String) {
        do {
            let data = try JSONEncoder().encode(value)
            writeProtectedData(data, to: fileURL(forVaultKind: vaultKind))
        } catch {
            return
        }
    }

    private func writeProtectedData(_ data: Data, to targetURL: URL) {
        let fm = FileManager.default
        var dirURL = storeDirectoryURL
        do {
            if !fm.fileExists(atPath: dirURL.path) {
                try fm.createDirectory(
                    at: dirURL,
                    withIntermediateDirectories: true,
                    attributes: [.posixPermissions: 0o700]
                )
            }
            var dirValues = URLResourceValues()
            dirValues.isExcludedFromBackup = true
            try dirURL.setResourceValues(dirValues)

            var mutableFileURL = targetURL
            try data.write(
                to: mutableFileURL,
                options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
            )
            var fileValues = URLResourceValues()
            fileValues.isExcludedFromBackup = true
            try mutableFileURL.setResourceValues(fileValues)
        } catch {
            return
        }
    }

    private func loadFromDisk() {
        let fm = FileManager.default
        let ledgerURL = fileURL(forVaultKind: Self.kindLedger)
        if fm.fileExists(atPath: ledgerURL.path),
            let text = try? String(contentsOf: ledgerURL, encoding: .utf8),
            let parsed = MomentsKeptLedger.parseLocalJson(text)
        {
            momentsLedger = parsed
        }

        let vipURL = fileURL(forVaultKind: Self.kindVipPeers)
        if fm.fileExists(atPath: vipURL.path),
            let data = try? Data(contentsOf: vipURL),
            let rec = try? JSONDecoder().decode(PersistedAloneTimeVipRecord.self, from: data)
        {
            var unique: [String] = []
            for rawId in rec.vipPeerIds {
                let clean = rawId.trimmingCharacters(in: .whitespacesAndNewlines)
                if !clean.isEmpty && clean != selfPeerId && !unique.contains(clean) {
                    unique.append(clean)
                    if unique.count == AloneTimeConstants.maxVipPeers { break }
                }
            }
            vipPeerIds = unique
        }

        let shelfURL = fileURL(forVaultKind: Self.kindShelf)
        if fm.fileExists(atPath: shelfURL.path),
            let data = try? Data(contentsOf: shelfURL),
            let rec = try? JSONDecoder().decode(PersistedAloneTimeShelfRecord.self, from: data)
        {
            let candidates: [AloneTimeShelfItem] = rec.items.compactMap { item in
                guard let kind = AloneTimeShelfKind(rawValue: item.kind) else { return nil }
                return AloneTimeShelfItem(
                    id: item.id,
                    kind: kind,
                    targetRef: item.targetRef,
                    durationMinutes: item.durationMinutes
                )
            }
            let validated = AloneTimeShelfValidator.buildShelf(candidates: candidates)
            if !validated.shelf.items.isEmpty {
                shelf = validated.shelf
            }
        }

        let sessionURL = fileURL(forVaultKind: Self.kindSession)
        var loadedSession = false
        if fm.fileExists(atPath: sessionURL.path),
            let data = try? Data(contentsOf: sessionURL),
            let rec = try? JSONDecoder().decode(PersistedAloneTimeSessionRecord.self, from: data),
            let phase = AloneTimePhase(rawValue: rec.phase)
        {
            selectedPreset = AloneTimeDurationPreset(rawValue: rec.preset) ?? .minutes45
            shortOverrideEndsAtMs = rec.shortOverrideEndsAtMs.flatMap { $0 > 0 ? $0 : nil }
            sessionState = AloneTimeSessionState(
                phase: phase,
                source: AloneTimeActivationSource(rawValue: rec.source) ?? .none,
                zone: VipiTownZone(rawValue: rec.zone) ?? .home,
                vibe: VipiTownVibe(rawValue: rec.vibe) ?? .quiet,
                sessionStartedAtMs: rec.sessionStartedAtMs,
                sessionEndsAtMs: rec.sessionEndsAtMs,
                quickCheckEndsAtMs: rec.quickCheckEndsAtMs,
                quickChecksUsedInWindow: rec.quickChecksUsedInWindow,
                cooldownEndsAtMs: rec.cooldownEndsAtMs,
                dismissedRoutineHoldEndsAtMs: rec.dismissedRoutineHoldEndsAtMs,
                driftCountInWindow: rec.driftCountInWindow,
                pendingUnwindJournalOffer: rec.pendingUnwindJournalOffer
            )
            loadedSession = true
        }
        if loadedSession {
            advanceClock(nowMs: clockMs())
        }
    }

    static func defaultRestorativeShelf() -> AloneTimeShelf {
        AloneTimeShelfValidator.buildShelf(candidates: [
            AloneTimeShelfItem(
                id: "queued_tracks",
                kind: .mediaQueue,
                targetRef: "saved_queue",
                durationMinutes: 20
            ),
            AloneTimeShelfItem(
                id: "read_offline",
                kind: .offlineHobby,
                targetRef: "read_book",
                durationMinutes: 25
            ),
            AloneTimeShelfItem(
                id: "calm_grammar_bite",
                kind: .immersionBite,
                targetRef: "es",
                durationMinutes: 3
            )
        ]).shelf
    }

    private static func registerInstance(_ store: AloneTimeLocalStore) {
        liveStores.removeAll { $0.store == nil }
        liveStores.append(WeakAloneTimeStoreBox(store))
    }

    static func wipeAllLocalData(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        sharedGroupRoot: URL? = AloneTimeLocalStore.defaultSharedGroupRoot
    ) {
        let plan = MomentsKeptLedger.buildErasurePlan()
        liveStores.removeAll { $0.store == nil }
        for box in liveStores where box.store?.baseDirectory == baseDirectory {
            box.store?.resetInMemoryForErasure()
        }
        for key in plan.appGroupKeysToRemove {
            defaults.removeObject(forKey: key)
        }
        for kind in plan.vaultKindsToWipe {
            defaults.removeObject(forKey: kind)
        }
        defaults.removeObject(forKey: sanctuaryGateDefaultsKey)
        if let sharedGroupRoot {
            let mirrorURL = sharedGroupRoot.appendingPathComponent(sanctuaryGateFileName, isDirectory: false)
            if FileManager.default.fileExists(atPath: mirrorURL.path) {
                try? FileManager.default.removeItem(at: mirrorURL)
            }
        }
        let dir = baseDirectory.appendingPathComponent(directoryName, isDirectory: true)
        if FileManager.default.fileExists(atPath: dir.path) {
            do {
                try FileManager.default.removeItem(at: dir)
            } catch {
                return
            }
        }
    }
}
