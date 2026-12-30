import CoreGraphics
import Foundation
import VipiCore

/// Time-of-day diegetic game-world ritual objects living directly inside the Living Horizon sky.
public enum HorizonDiegeticObjectKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case morningKettle = "morning_kettle"
    case afternoonKite = "afternoon_kite"
    case eveningLantern = "evening_lantern"

    /// Maps local civil minute-of-day (`0..<1440`, wrapped safely) to its environmental object:
    /// - Dawn / Morning (`05:00..<11:30`, `300..<690`): Copper morning kettle & sunbeam medallion
    /// - Daytime / Afternoon (`11:30..<18:00`, `690..<1080`): Patchwork diamond kite
    /// - Evening / Night (`18:00..<05:00`, `>= 1080 || < 300`): Pleated *chochin* paper lantern
    public static func forMinuteOfDay(_ minuteOfDay: Int) -> HorizonDiegeticObjectKind {
        let mod = ((minuteOfDay % 1_440) + 1_440) % 1_440
        if (300..<690).contains(mod) {
            return .morningKettle
        }
        if (690..<1_080).contains(mod) {
            return .afternoonKite
        }
        return .eveningLantern
    }

    public var windowTag: String {
        switch self {
        case .morningKettle: return "morning"
        case .afternoonKite: return "afternoon"
        case .eveningLantern: return "evening"
        }
    }

    public var sceneId: String {
        switch self {
        case .morningKettle: return "steaming_matcha"
        case .afternoonKite: return "gentle_rain"
        case .eveningLantern: return "paper_lanterns"
        }
    }

    public var ritualKind: GreetingRitualKind? {
        switch self {
        case .morningKettle: return .morning
        case .afternoonKite: return nil
        case .eveningLantern: return .goodnight
        }
    }

    /// Validated E2EE broadcast payload emitted at most once per time window upon first lighting.
    public func makeBroadcastContent() -> BroadcastInnerContent {
        switch self {
        case .morningKettle:
            return .greetingRitual(
                GreetingRitualPayload(ritualKind: .morning, sceneId: "steaming_matcha", note: nil)
            )
        case .afternoonKite:
            return .statusNote(
                StatusNotePayload(text: "Flying a kite in the breeze", moodEmoji: "🪁")
            )
        case .eveningLantern:
            return .greetingRitual(
                GreetingRitualPayload(ritualKind: .goodnight, sceneId: "paper_lanterns", note: nil)
            )
        }
    }

    public func accessibilityName(isLit: Bool) -> String {
        switch self {
        case .morningKettle:
            return isLit
                ? String(localized: "Morning copper kettle, steaming")
                : String(localized: "Morning copper kettle, resting")
        case .afternoonKite:
            return isLit
                ? String(localized: "Patchwork kite, flying in the breeze")
                : String(localized: "Patchwork kite, waiting for breeze")
        case .eveningLantern:
            return isLit
                ? String(localized: "Paper lantern, lit")
                : String(localized: "Paper lantern, unlit")
        }
    }

    public func accessibilityHint(isLit: Bool) -> String {
        switch self {
        case .morningKettle:
            return isLit
                ? String(localized: "Double tap to rest the kettle")
                : String(localized: "Double tap to warm the kettle and share good morning")
        case .afternoonKite:
            return isLit
                ? String(localized: "Double tap to calm the kite")
                : String(localized: "Double tap to fly the kite in your circle's sky")
        case .eveningLantern:
            return isLit
                ? String(localized: "Double tap to dim the lantern")
                : String(localized: "Double tap to light the lantern and share goodnight")
        }
    }
}

/// Deterministic window-key builder ensuring overnight evenings (`00:00..<05:00`) stay grouped
/// with the preceding civil date's evening lantern window.
public enum DiegeticRitualTimeWindow: Sendable {
    public static func windowKey(
        nowMs: Int64,
        timeZone: TimeZone = .current,
        minuteOfDayOverride: Int? = nil
    ) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let date = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1_000.0)
        let comps = cal.dateComponents([.year, .month, .day, .hour, .minute], from: date)
        let rawMinute = minuteOfDayOverride ?? ((comps.hour ?? 9) * 60 + (comps.minute ?? 0))
        let mod = ((rawMinute % 1_440) + 1_440) % 1_440
        let kind = HorizonDiegeticObjectKind.forMinuteOfDay(mod)
        var anchorDate = date
        if kind == .eveningLantern && mod < 300,
            let previousDay = cal.date(byAdding: .day, value: -1, to: date)
        {
            anchorDate = previousDay
        }
        let anchor = cal.dateComponents([.year, .month, .day], from: anchorDate)
        let year = anchor.year ?? 2026
        let month = anchor.month ?? 1
        let day = anchor.day ?? 1
        return String(format: "%04d-%02d-%02d:%@", year, month, day, kind.windowTag)
    }

    public static func windowKey(for kind: GreetingRitualKind, nowMs: Int64, timeZone: TimeZone = .current) -> String {
        let minute = kind == .goodnight ? 21 * 60 : 8 * 60
        return windowKey(nowMs: nowMs, timeZone: timeZone, minuteOfDayOverride: minute)
    }
}

/// Persisted local state for diegetic horizon rituals (wiped atomically on `AccountDeletion`).
public struct DiegeticRitualPersistedState: Codable, Equatable, Sendable {
    public static let maxRetainedKeys = 21

    public var litWindowKeys: Set<String>
    public var broadcastedWindowKeys: Set<String>

    public init(litWindowKeys: Set<String> = [], broadcastedWindowKeys: Set<String> = []) {
        self.litWindowKeys = litWindowKeys
        self.broadcastedWindowKeys = broadcastedWindowKeys
    }

    public func isLit(windowKey: String) -> Bool {
        litWindowKeys.contains(windowKey)
    }

    public func hasBroadcasted(windowKey: String) -> Bool {
        broadcastedWindowKeys.contains(windowKey)
    }

    /// Toggles local lit state while gating duplicate E2EE broadcasts within the same time window.
    public mutating func toggle(windowKey: String) -> (isNowLit: Bool, shouldBroadcastE2ee: Bool) {
        let clean = windowKey.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return (false, false) }
        if litWindowKeys.contains(clean) {
            litWindowKeys.remove(clean)
            return (false, false)
        }
        litWindowKeys.insert(clean)
        pruneIfNeeded()
        if broadcastedWindowKeys.contains(clean) {
            return (true, false)
        }
        broadcastedWindowKeys.insert(clean)
        pruneIfNeeded()
        return (true, true)
    }

    /// Rolls back the duplicate-broadcast gate if an outbound E2EE publish fails transiently.
    public mutating func unmarkBroadcasted(windowKey: String) {
        broadcastedWindowKeys.remove(windowKey.trimmingCharacters(in: .whitespacesAndNewlines))
    }

    public var isEmpty: Bool {
        litWindowKeys.isEmpty && broadcastedWindowKeys.isEmpty
    }

    private mutating func pruneIfNeeded() {
        if litWindowKeys.count > Self.maxRetainedKeys {
            let sorted = litWindowKeys.sorted()
            litWindowKeys = Set(sorted.suffix(Self.maxRetainedKeys))
        }
        if broadcastedWindowKeys.count > Self.maxRetainedKeys {
            let sorted = broadcastedWindowKeys.sorted()
            broadcastedWindowKeys = Set(sorted.suffix(Self.maxRetainedKeys))
        }
    }
}

/// Geometry resolution for placing the diegetic game-world object inside `LivingHorizonCanvas`
/// with guaranteed `>= 44×44pt` hit target and clearance from the Sun/Moon lamp.
public struct HorizonDiegeticObjectPlacement: Equatable, Sendable {
    public let kind: HorizonDiegeticObjectKind
    public let centerXPt: CGFloat
    public let centerYPt: CGFloat
    public let visualWidthPt: CGFloat
    public let visualHeightPt: CGFloat
    public let hitSizePt: CGSize
    public let cordTopYPt: CGFloat

    public var hitRect: CGRect {
        CGRect(
            x: centerXPt - hitSizePt.width * 0.5,
            y: centerYPt - hitSizePt.height * 0.5,
            width: hitSizePt.width,
            height: hitSizePt.height
        )
    }
}

public enum HorizonDiegeticRitualPolicy: Sendable {
    public static let minimumHitTargetPt: CGFloat = 44
    public static let minimumLampClearancePt: CGFloat = 10
    public static let minimumCanvasHeightPt: CGFloat = 52

    public static func resolvePlacement(
        layout: HorizonSceneLayout,
        minuteOfDay: Int,
        topClearancePt: CGFloat = 0
    ) -> HorizonDiegeticObjectPlacement? {
        let width = layout.canvasWidthPt
        let height = layout.canvasHeightPt
        guard width >= 120, height >= minimumCanvasHeightPt else { return nil }

        let kind = HorizonDiegeticObjectKind.forMinuteOfDay(minuteOfDay)
        let compact = height < 190
        let visualW: CGFloat = compact ? 30 : 40
        let visualH: CGFloat = compact ? 34 : 46
        let hitW = max(minimumHitTargetPt, visualW + 14)
        let hitH = max(minimumHitTargetPt, visualH + 10)
        let safeTop = max(0, topClearancePt)
        let minCenterY = min(height - hitH * 0.5, max(hitH * 0.5, safeTop + hitH * 0.5 + 2))
        let maxCenterY = max(minCenterY, min(height - hitH * 0.5 - 4, layout.horizonRidgeYPt - hitH * 0.15))

        let targetY: CGFloat
        switch kind {
        case .eveningLantern:
            targetY = min(maxCenterY, max(minCenterY, safeTop + (height - safeTop) * (compact ? 0.42 : 0.25)))
        case .morningKettle:
            targetY = min(maxCenterY, max(minCenterY, safeTop + (height - safeTop) * (compact ? 0.48 : 0.34)))
        case .afternoonKite:
            targetY = min(maxCenterY, max(minCenterY, safeTop + (height - safeTop) * (compact ? 0.40 : 0.22)))
        }

        let sideMargin: CGFloat = hitW * 0.5 + 14
        let lampOnRight = layout.lamp.centerXPt > width * 0.5
        let preferredOnRight = layout.isRtl ? lampOnRight : !lampOnRight
        let rightCandidateX = max(sideMargin, width - hitW * 0.5 - (compact ? 28 : 42))
        let leftCandidateX = min(width - sideMargin, hitW * 0.5 + (compact ? 28 : 42))
        let oppositeCandidateX = preferredOnRight ? rightCandidateX : leftCandidateX
        let fallbackCandidateX = preferredOnRight ? leftCandidateX : rightCandidateX
        let centerCandidateX = width * 0.5

        let minDist = layout.lamp.haloRadiusPt + max(hitW, hitH) * 0.5 + minimumLampClearancePt
        func distanceToLamp(x: CGFloat, y: CGFloat) -> CGFloat {
            hypot(x - layout.lamp.centerXPt, y - layout.lamp.centerYPt)
        }

        let chosenX: CGFloat
        if distanceToLamp(x: oppositeCandidateX, y: targetY) >= minDist {
            chosenX = oppositeCandidateX
        } else if distanceToLamp(x: fallbackCandidateX, y: targetY) >= minDist {
            chosenX = fallbackCandidateX
        } else if distanceToLamp(x: centerCandidateX, y: targetY) >= minDist {
            chosenX = centerCandidateX
        } else {
            let pushSign: CGFloat = lampOnRight ? -1 : 1
            let pushed = layout.lamp.centerXPt + pushSign * (minDist + 4)
            chosenX = min(width - sideMargin, max(sideMargin, pushed))
        }

        let clampedX = min(max(chosenX, hitW * 0.5 + 4), max(hitW * 0.5 + 4, width - hitW * 0.5 - 4))
        let clampedY = min(max(targetY, hitH * 0.5), max(hitH * 0.5, height - hitH * 0.5))
        let cordTopY: CGFloat = compact ? max(0, safeTop - 4) : 0

        return HorizonDiegeticObjectPlacement(
            kind: kind,
            centerXPt: clampedX,
            centerYPt: clampedY,
            visualWidthPt: visualW,
            visualHeightPt: visualH,
            hitSizePt: CGSize(width: hitW, height: hitH),
            cordTopYPt: cordTopY
        )
    }

    public static func clearsLamp(placement: HorizonDiegeticObjectPlacement, lamp: HorizonLampLayout) -> Bool {
        let dist = hypot(placement.centerXPt - lamp.centerXPt, placement.centerYPt - lamp.centerYPt)
        let required = lamp.haloRadiusPt + max(placement.hitSizePt.width, placement.hitSizePt.height) * 0.5
        return dist >= required
    }
}

/// Pure cadence policy guaranteeing `0 FPS` idle settle after burst animation or Reduce Motion.
public enum HorizonDiegeticRitualAnimationPolicy: Sendable {
    public static let activationBurstSeconds: TimeInterval = 1.8

    public static func shouldAnimateTimeline(
        scenePhaseActive: Bool,
        reduceMotion: Bool,
        inBurstWindow: Bool
    ) -> Bool {
        scenePhaseActive && !reduceMotion && inBurstWindow
    }
}
