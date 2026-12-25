import CryptoKit
import Foundation

/// Escalating soft waiting room (`3s -> 5s -> 8s` capped at `8s`, reset on cooldown/session end).
public enum EscalatingWaitingRoom: Sendable {
    public static func waitDurationSeconds(driftIndexOneBased: Int) -> Int {
        guard driftIndexOneBased > 0 else { return 0 }
        let idx = min(driftIndexOneBased - 1, AloneTimeConstants.escalatingWaitSeconds.count - 1)
        return AloneTimeConstants.escalatingWaitSeconds[idx]
    }
}

/// Variable anti-habituation micro-interrupt modalities.
public enum MicroInterruptKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case hapticBreath46 = "haptic_breath_4_6"
    case reflectionQuestion = "reflection_question"
    case frontCameraMirror = "front_camera_mirror"
}

/// Haptic breath pacing (`4s` inhale / `6s` exhale).
public struct HapticBreathCadence: Codable, Equatable, Hashable, Sendable {
    public let inhaleSec: Int
    public let exhaleSec: Int

    public init(
        inhaleSec: Int = AloneTimeConstants.hapticBreathInhaleSec,
        exhaleSec: Int = AloneTimeConstants.hapticBreathExhaleSec
    ) {
        self.inhaleSec = inhaleSec
        self.exhaleSec = exhaleSec
    }

    public var totalCycleSec: Int {
        inhaleSec + exhaleSec
    }
}

/// Input for deterministic anti-habituation micro-interrupt selection.
public struct MicroInterruptSelectionInput: Equatable, Hashable, Sendable {
    public let sessionSeed: String
    public let driftIndexOneBased: Int
    public let mirrorOptInEnabled: Bool
    public let cameraPermissionGranted: Bool
    public let previousKind: MicroInterruptKind?
    public let previousPromptId: String?
    public let previousShelfItemId: String?
    public let shelf: AloneTimeShelf

    public init(
        sessionSeed: String,
        driftIndexOneBased: Int,
        mirrorOptInEnabled: Bool = false,
        cameraPermissionGranted: Bool = false,
        previousKind: MicroInterruptKind? = nil,
        previousPromptId: String? = nil,
        previousShelfItemId: String? = nil,
        shelf: AloneTimeShelf = AloneTimeShelf()
    ) {
        self.sessionSeed = sessionSeed
        self.driftIndexOneBased = driftIndexOneBased
        self.mirrorOptInEnabled = mirrorOptInEnabled
        self.cameraPermissionGranted = cameraPermissionGranted
        self.previousKind = previousKind
        self.previousPromptId = previousPromptId
        self.previousShelfItemId = previousShelfItemId
        self.shelf = shelf
    }
}

/// Deterministic micro-interrupt choice guaranteeing zero back-to-back kind or prompt repeats.
public struct MicroInterruptDecision: Equatable, Hashable, Sendable {
    public let effectiveDriftIndex: Int
    public let waitingRoomSeconds: Int
    public let kind: MicroInterruptKind
    public let breathCadence: HapticBreathCadence?
    public let reflectionPromptId: String?
    public let nextTrackedPromptId: String?
    public let suggestedShelfItemId: String?

    public init(
        effectiveDriftIndex: Int,
        waitingRoomSeconds: Int,
        kind: MicroInterruptKind,
        breathCadence: HapticBreathCadence?,
        reflectionPromptId: String?,
        nextTrackedPromptId: String?,
        suggestedShelfItemId: String?
    ) {
        self.effectiveDriftIndex = effectiveDriftIndex
        self.waitingRoomSeconds = waitingRoomSeconds
        self.kind = kind
        self.breathCadence = breathCadence
        self.reflectionPromptId = reflectionPromptId
        self.nextTrackedPromptId = nextTrackedPromptId
        self.suggestedShelfItemId = suggestedShelfItemId
    }
}

/// Seeded SHA-256 anti-habituation micro-interrupt selector matching Kotlin byte-for-byte.
public enum AntiHabituationSelector: Sendable {
    public static let curatedReflectionPromptIds: [String] = [
        "prompt_connection_rest_or_habit",
        "prompt_body_check_shoulders",
        "prompt_shelf_off_ramp",
        "prompt_what_would_feel_restorative",
        "prompt_quick_check_intention",
        "prompt_stillness_permission"
    ]

    public static func select(_ input: MicroInterruptSelectionInput) -> MicroInterruptDecision {
        let effectiveDrift = max(1, input.driftIndexOneBased)
        let seedPayload = Data("vipi-alone-time-v1:\(input.sessionSeed):\(effectiveDrift)".utf8)
        let digest = Array(SHA256.hash(data: seedPayload))

        var baseKinds: [MicroInterruptKind] = [.hapticBreath46, .reflectionQuestion]
        if input.mirrorOptInEnabled && input.cameraPermissionGranted {
            baseKinds.append(.frontCameraMirror)
        }
        let eligibleKinds: [MicroInterruptKind]
        if let prevKind = input.previousKind, baseKinds.count > 1 {
            eligibleKinds = baseKinds.filter { $0 != prevKind }
        } else {
            eligibleKinds = baseKinds
        }
        let kindIdx = Int(readUInt32BE(digest, offset: 0) % UInt64(eligibleKinds.count))
        let chosenKind = eligibleKinds[kindIdx]

        let eligiblePrompts: [String]
        if let prevPrompt = input.previousPromptId {
            eligiblePrompts = curatedReflectionPromptIds.filter { $0 != prevPrompt }
        } else {
            eligiblePrompts = curatedReflectionPromptIds
        }
        let chosenPrompt: String?
        if chosenKind == .reflectionQuestion {
            let promptIdx = Int(readUInt32BE(digest, offset: 4) % UInt64(eligiblePrompts.count))
            chosenPrompt = eligiblePrompts[promptIdx]
        } else {
            chosenPrompt = nil
        }

        let shelfItems = input.shelf.items
        let eligibleShelf: [AloneTimeShelfItem]
        if let prevShelfId = input.previousShelfItemId, shelfItems.count > 1 {
            eligibleShelf = shelfItems.filter { $0.id != prevShelfId }
        } else {
            eligibleShelf = shelfItems
        }
        let chosenShelfId: String?
        if eligibleShelf.isEmpty {
            chosenShelfId = nil
        } else {
            let shelfIdx = Int(readUInt32BE(digest, offset: 8) % UInt64(eligibleShelf.count))
            chosenShelfId = eligibleShelf[shelfIdx].id
        }

        let breath: HapticBreathCadence? =
            chosenKind == .hapticBreath46 ? HapticBreathCadence() : nil
        return MicroInterruptDecision(
            effectiveDriftIndex: effectiveDrift,
            waitingRoomSeconds: EscalatingWaitingRoom.waitDurationSeconds(
                driftIndexOneBased: effectiveDrift
            ),
            kind: chosenKind,
            breathCadence: breath,
            reflectionPromptId: chosenPrompt,
            nextTrackedPromptId: chosenPrompt ?? input.previousPromptId,
            suggestedShelfItemId: chosenShelfId
        )
    }

    private static func readUInt32BE(_ bytes: [UInt8], offset: Int) -> UInt64 {
        (UInt64(bytes[offset]) << 24)
            | (UInt64(bytes[offset + 1]) << 16)
            | (UInt64(bytes[offset + 2]) << 8)
            | UInt64(bytes[offset + 3])
    }
}
