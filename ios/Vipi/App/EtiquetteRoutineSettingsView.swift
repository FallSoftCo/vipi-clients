import SwiftUI
import VipiCore

/// Entry point presenting the 4-beat Character-Illustrated Etiquette & Rhythm Story Wizard.
/// Persists strictly in encrypted `MessageVault` and syncs Sun/Moon rhythm to `MeSpaceStore`.
struct EtiquetteRoutineSettingsView: View {
    let chat: ChatSession

    var body: some View {
        CharacterEtiquetteWizardView(chat: chat)
    }
}

/// Pure state, sky-mood interpolation, and persistence mapping for the 4-beat
/// Character-Illustrated Etiquette & Rhythm Story Wizard.
enum CharacterEtiquetteWizardPolicy: Sendable {
    enum WizardBeat: Int, CaseIterable, Identifiable, Sendable {
        case sunAndMoon = 0
        case quietHolds = 1
        case whoCanKnock = 2
        case horizonPreview = 3

        var id: Int { rawValue }

        var shortLabel: String {
            switch self {
            case .sunAndMoon: return String(localized: "Rhythm")
            case .quietHolds: return String(localized: "Quiet")
            case .whoCanKnock: return String(localized: "Knocks")
            case .horizonPreview: return String(localized: "Preview")
            }
        }

        var title: String {
            switch self {
            case .sunAndMoon: return String(localized: "Your Sun & Moon Rhythm")
            case .quietHolds: return String(localized: "Gentle Quiet Holds")
            case .whoCanKnock: return String(localized: "Who Can Knock Gently")
            case .horizonPreview: return String(localized: "Your Living Horizon")
            }
        }

        var storySubtitle: String {
            switch self {
            case .sunAndMoon:
                return String(
                    localized:
                        "Set when your day wakes up under the golden Sun and winds down under the Moon lantern."
                )
            case .quietHolds:
                return String(
                    localized:
                        "Messages still arrive privately right away — quiet notifications wait like a glowing lantern outside your window until morning."
                )
            case .whoCanKnock:
                return String(
                    localized:
                        "Keep weekends unhurried, soften friend chimes, and decide whether trusted VIPs can knock through quiet hours."
                )
            case .horizonPreview:
                return String(
                    localized:
                        "Here is how your daily sky and quiet hours feel together. Save once and every Vipi surface stays in sync."
                )
            }
        }
    }

    struct Draft: Equatable, Sendable {
        var wakeMinuteOfDay: Int = 7 * 60
        var sleepStartMinute: Int = 22 * 60

        var focusEnabled: Bool = false
        var focusStartMin: Int = 9 * 60
        var focusEndMin: Int = 12 * 60

        var lunchEnabled: Bool = false
        var lunchStartMin: Int = 12 * 60 + 30
        var lunchEndMin: Int = 13 * 60 + 30

        var afterWorkEnabled: Bool = false
        var afterWorkStartMin: Int = 18 * 60
        var afterWorkEndMin: Int = 19 * 60

        var shareRoutineHint: Bool = true
        var serverQuietWindowEnabled: Bool = false
        var urgentKnockEnabled: Bool = false
        var slowerWeekends: Bool = true
        var gentleFriendChimes: Bool = true
        var activeException: LocalRoutineException? = nil
    }

    struct SkyMood: Equatable, Sendable {
        let topHex: UInt32
        let midHex: UInt32
        let horizonHex: UInt32
        let isNightDominant: Bool
    }

    static let wakeRange: ClosedRange<Int> = (4 * 60)...(11 * 60)
    static let sleepRange: ClosedRange<Int> = (19 * 60)...(23 * 60 + 30)

    static func clampedMinute(_ value: Int, range: ClosedRange<Int>) -> Int {
        min(max(value, range.lowerBound), range.upperBound)
    }

    static func clampedSleepMinute(_ value: Int) -> Int {
        let norm = normalizedMinute(value)
        if (0..<240).contains(norm) {
            return sleepRange.upperBound
        }
        return clampedMinute(norm, range: sleepRange)
    }

    static func snappedHalfHour(_ value: Int, range: ClosedRange<Int>) -> Int {
        let rounded = Int((Double(value) / 30.0).rounded()) * 30
        return clampedMinute(rounded, range: range)
    }

    static func normalizedMinute(_ minute: Int) -> Int {
        ((minute % 1_440) + 1_440) % 1_440
    }

    static func formatClock(_ minute: Int) -> String {
        let norm = normalizedMinute(minute)
        let hour = norm / 60
        let min = norm % 60
        return String(format: "%02d:%02d", hour, min)
    }

    static func quietDurationMinutes(sleepStart: Int, wake: Int) -> Int {
        let s = normalizedMinute(sleepStart)
        let w = normalizedMinute(wake)
        if s == w { return 0 }
        return s < w ? (w - s) : (1_440 - s + w)
    }

    static func quietDurationLabel(sleepStart: Int, wake: Int) -> String {
        let total = quietDurationMinutes(sleepStart: sleepStart, wake: wake)
        let hours = total / 60
        let mins = total % 60
        if mins == 0 {
            return String(format: String(localized: "%lldh quiet"), Int64(hours))
        }
        return String(format: String(localized: "%lldh %lldm quiet"), Int64(hours), Int64(mins))
    }

    static func makeDraft(
        schedule: LocalRoutineSchedule,
        rhythm: MeHorizonRhythmConfig,
        urgentKnockEnabled: Bool
    ) -> Draft {
        var draft = Draft(
            wakeMinuteOfDay: clampedMinute(rhythm.wakeMinuteOfDay, range: wakeRange),
            sleepStartMinute: clampedSleepMinute(rhythm.sleepStartMinute),
            shareRoutineHint: schedule.shareRoutineHint,
            serverQuietWindowEnabled: schedule.serverQuietWindowEnabled,
            urgentKnockEnabled: urgentKnockEnabled,
            slowerWeekends: rhythm.slowerWeekends,
            gentleFriendChimes: rhythm.gentleFriendChimes,
            activeException: schedule.exception
        )
        if let downtime = schedule.blocks.first(where: { $0.kind == .downtime }) {
            draft.sleepStartMinute = clampedSleepMinute(downtime.startMin)
            draft.wakeMinuteOfDay = clampedMinute(downtime.endMin, range: wakeRange)
        }
        if let focus = schedule.blocks.first(where: { $0.kind == .focus }) {
            draft.focusEnabled = true
            draft.focusStartMin = focus.startMin
            draft.focusEndMin = focus.endMin
        }
        if let lunch = schedule.blocks.first(where: { $0.kind == .lunch }) {
            draft.lunchEnabled = true
            draft.lunchStartMin = lunch.startMin
            draft.lunchEndMin = lunch.endMin
        }
        if let afterWork = schedule.blocks.first(where: { $0.kind == .afterWork }) {
            draft.afterWorkEnabled = true
            draft.afterWorkStartMin = afterWork.startMin
            draft.afterWorkEndMin = afterWork.endMin
        }
        return draft
    }

    static func buildSchedule(from draft: Draft, timeZoneIdentifier: String) -> LocalRoutineSchedule {
        let dayMask = draft.slowerWeekends ? WeekdayMask.weekdays : WeekdayMask.allDays
        var blocks: [LocalRoutineBlock] = []
        let wake = clampedMinute(draft.wakeMinuteOfDay, range: wakeRange)
        let sleep = clampedSleepMinute(draft.sleepStartMinute)
        if wake != sleep {
            blocks.append(
                LocalRoutineBlock(
                    id: "downtime",
                    kind: .downtime,
                    zone: .sleeping,
                    vibe: .quiet,
                    days: WeekdayMask.allDays,
                    startMin: sleep,
                    endMin: wake
                )
            )
        }
        if draft.focusEnabled, draft.focusStartMin != draft.focusEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "focus",
                    kind: .focus,
                    zone: .work,
                    vibe: .focus,
                    days: dayMask,
                    startMin: normalizedMinute(draft.focusStartMin),
                    endMin: normalizedMinute(draft.focusEndMin)
                )
            )
        }
        if draft.lunchEnabled, draft.lunchStartMin != draft.lunchEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "lunch",
                    kind: .lunch,
                    zone: .cafe,
                    vibe: .relaxed,
                    days: dayMask,
                    startMin: normalizedMinute(draft.lunchStartMin),
                    endMin: normalizedMinute(draft.lunchEndMin)
                )
            )
        }
        if draft.afterWorkEnabled, draft.afterWorkStartMin != draft.afterWorkEndMin {
            blocks.append(
                LocalRoutineBlock(
                    id: "after_work",
                    kind: .afterWork,
                    zone: .home,
                    vibe: .openDoor,
                    days: dayMask,
                    startMin: normalizedMinute(draft.afterWorkStartMin),
                    endMin: normalizedMinute(draft.afterWorkEndMin)
                )
            )
        }
        return LocalRoutineSchedule(
            tz: timeZoneIdentifier,
            blocks: blocks,
            shareRoutineHint: draft.shareRoutineHint,
            serverQuietWindowEnabled: draft.serverQuietWindowEnabled,
            exception: draft.activeException
        )
    }

    static func apply(draft: Draft, to base: MeHorizonRhythmConfig) -> MeHorizonRhythmConfig {
        var next = base
        next.wakeMinuteOfDay = clampedMinute(draft.wakeMinuteOfDay, range: wakeRange)
        next.sleepStartMinute = clampedSleepMinute(draft.sleepStartMinute)
        next.slowerWeekends = draft.slowerWeekends
        next.gentleFriendChimes = draft.gentleFriendChimes
        return next
    }

    static func skyMood(forWake wake: Int, sleep: Int, beat: WizardBeat) -> SkyMood {
        let earlyRiser = wake <= 6 * 60 + 30
        let lateNight = sleep >= 23 * 60
        switch beat {
        case .sunAndMoon:
            return SkyMood(
                topHex: earlyRiser ? 0x355078 : 0x5E7BA3,
                midHex: lateNight ? 0x8F6B88 : 0xC99583,
                horizonHex: earlyRiser ? 0xF5C79B : 0xF7D7B2,
                isNightDominant: false
            )
        case .quietHolds:
            return SkyMood(
                topHex: 0x1A2036,
                midHex: 0x2F3556,
                horizonHex: 0x5B4A62,
                isNightDominant: true
            )
        case .whoCanKnock:
            return SkyMood(
                topHex: 0x3D2D42,
                midHex: 0x7A4F5D,
                horizonHex: 0xE2A57E,
                isNightDominant: true
            )
        case .horizonPreview:
            return SkyMood(
                topHex: lateNight ? 0x2A3658 : 0x4E688F,
                midHex: 0xB8827B,
                horizonHex: 0xF5CAA0,
                isNightDominant: false
            )
        }
    }
}
