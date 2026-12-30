import Foundation
import SwiftUI
import VipiCore

/// Pure deterministic policy for the slim `88pt` Participant-Filtered Chat Horizon header,
/// active-call expansion (`136pt`), smooth pull-down expansion (`248pt`), soft message fade-out,
/// and peer quiet-hours horizon projection.
enum ParticipantChatHorizonPolicy {
    nonisolated static let restingHeaderHeightPt: CGFloat = 88
    nonisolated static let activeCallHeaderHeightPt: CGFloat = 136
    nonisolated static let maxExpandedHeaderHeightPt: CGFloat = 248
    nonisolated static let messageFadeOverlapPt: CGFloat = 22
    nonisolated static let messageFadeMaskHeightPt: CGFloat = 28
    nonisolated static let horizonBottomFeatherHeightPt: CGFloat = 14
    nonisolated static let fixedHeightPt: CGFloat = restingHeaderHeightPt
    nonisolated static let headerContentHeightPt: CGFloat = restingHeaderHeightPt
    nonisolated static let headerScrimHeightPt: CGFloat = 44
    nonisolated static let headerScrimTopAlpha: Double = 0.28
    nonisolated static let headerPillSurfaceAlpha: Double = 0.88
    nonisolated static let darkSkyLuminanceThreshold: Double = 0.45
    nonisolated static let alwaysRenderHeaderWhenEmpty: Bool = true

    /// Returns `true` when the sky behind the iOS status bar is dark enough (dawn, golden hour,
    /// twilight, or night) to require pure white status-bar text (`5:17 PM / 100%`).
    nonisolated static func prefersLightStatusBarText(zenithArgb: UInt32) -> Bool {
        func linearize(_ channel: UInt32) -> Double {
            let c = Double(channel & 0xFF) / 255.0
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        let r = linearize(zenithArgb >> 16)
        let g = linearize(zenithArgb >> 8)
        let b = linearize(zenithArgb)
        let luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return luminance < darkSkyLuminanceThreshold
    }

    nonisolated static func restingHeightPt(inCall: Bool) -> CGFloat {
        inCall ? activeCallHeaderHeightPt : restingHeaderHeightPt
    }

    nonisolated static func clampedExpandedHeight(
        base: CGFloat,
        dragDeltaY: CGFloat,
        inCall: Bool
    ) -> CGFloat {
        let floor = restingHeightPt(inCall: inCall)
        return min(maxExpandedHeaderHeightPt, max(floor, base + dragDeltaY))
    }

    nonisolated static func settledHeight(
        current: CGFloat,
        velocityY: CGFloat,
        inCall: Bool
    ) -> CGFloat {
        let floor = restingHeightPt(inCall: inCall)
        if velocityY > 260 { return maxExpandedHeaderHeightPt }
        if velocityY < -260 { return floor }
        let midpoint = (floor + maxExpandedHeaderHeightPt) * 0.5
        return current >= midpoint ? maxExpandedHeaderHeightPt : floor
    }

    /// Ensures floating header chrome taps NEVER leak through to open Participant Broadcasts.
    nonisolated static func shouldOpenBroadcastsFromTap(hitFloatingChrome: Bool) -> Bool {
        !hitFloatingChrome
    }

    /// Preserves an explicit view-reported top safe area (including `0` in landscape or sheets)
    /// and falls back to the active window inset only before the first SwiftUI geometry pass.
    nonisolated static func resolveTopSafeAreaInset(
        viewTopInset: CGFloat?,
        windowTopInset: CGFloat?
    ) -> CGFloat {
        if let viewTopInset, viewTopInset.isFinite, viewTopInset >= 0 {
            return viewTopInset
        }
        if let windowTopInset, windowTopInset.isFinite, windowTopInset >= 0 {
            return windowTopInset
        }
        return 0
    }

    /// Always renders the Horizon-as-Header even when a thread temporarily has 0 other peers.
    nonisolated static func shouldRenderHeader(participantCount: Int) -> Bool {
        alwaysRenderHeaderWhenEmpty || participantCount > 0
    }

    nonisolated private static let curatedWorldPlaces: [String] = [
        "us/nyc/brooklyn/williamsburg",
        "jp/kyoto/higashiyama/gion",
        "ch/bernese_oberland/lauterbrunnen",
        "ma/marrakech/medina/jemaa",
        "pt/lisbon/alfama",
        "us/nyc/manhattan/soho",
        "ca/montreal/mile_end",
        "mx/cdmx/roma_norte",
        "us/portland",
        "us/la/santa_monica",
        "us/miami/south_beach",
        "au/sydney/manly/beachfront"
    ]

    nonisolated static func placeForParticipant(
        userId: String,
        explicitPlaceId: String? = nil
    ) -> String {
        if let raw = explicitPlaceId?.trimmingCharacters(in: .whitespacesAndNewlines),
            !raw.isEmpty
        {
            return HorizonFlattenedWorldPainter.normalizePlaceId(raw)
        }
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-place:\(userId.lowercased())",
            seed: 0
        )
        let idx = Int(hash % UInt64(curatedWorldPlaces.count))
        return curatedWorldPlaces[idx]
    }

    nonisolated static func avatarSlotForParticipant(userId: String) -> Int {
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-slot:\(userId.lowercased())",
            seed: 0
        )
        return Int(hash % 12)
    }

    nonisolated static func zoneForParticipant(
        userId: String,
        localMinuteOfDay: Int
    ) -> HorizonPresenceZone {
        let normMin = ((localMinuteOfDay % 1_440) + 1_440) % 1_440
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-zone:\(userId.lowercased())",
            seed: 0
        )
        let variant = Int(hash % 3)
        if normMin < 360 || normMin >= 1_365 { return .sleeping }
        if normMin < 570 {
            switch variant {
            case 0: return .cafe
            case 1: return .home
            default: return .park
            }
        }
        if normMin < 1_050 {
            switch variant {
            case 0: return .work
            case 1: return .study
            default: return .cafe
            }
        }
        switch variant {
        case 0: return .cafe
        case 1: return .park
        default: return .home
        }
    }

    nonisolated static func filterDeckToParticipants(
        deck: BroadcastDeckResult,
        allowedParticipantIds: Set<String>,
        selfUserId: String
    ) -> BroadcastDeckResult {
        var allowedNorm = Set(
            allowedParticipantIds
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
                .filter { !$0.isEmpty }
        )
        allowedNorm.insert(selfUserId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())

        let scopedCards = deck.cards.filter { card in
            guard
                let sender = DailyRitualMomentPolicy.senderId(for: card, selfUserId: nil)?
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .lowercased()
            else { return false }
            return allowedNorm.contains(sender)
        }
        let scopedOrbs = deck.horizonPreview.topSenderOrbs.filter { orb in
            allowedNorm.contains(
                orb.senderId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            )
        }
        let preview = HorizonBroadcastPreview(
            count: scopedCards.count,
            rawItemCount: scopedCards.count,
            unseenCount: scopedOrbs.filter(\.hasUnseen).count,
            freshnessBand: deck.horizonPreview.freshnessBand,
            topSenderOrbs: scopedOrbs
        )
        return BroadcastDeckResult(
            activeRitualWindow: deck.activeRitualWindow,
            cards: scopedCards,
            horizonPreview: preview
        )
    }
}

/// Visual routine / quiet-hours cue projected directly onto the Chat Horizon header
/// instead of crowding the bottom composer toolbar.
struct HorizonPeerQuietCue: Equatable, Sendable {
    let isQuietHours: Bool
    let isDowntime: Bool
    let peerLocalMinuteOfDay: Int?
    let badgeText: String
    let accessibilityLabel: String
    let symbolName: String

    static func resolve(
        peerName: String,
        peerRoutineHint: PeerRoutineHint?,
        peerTimeZoneID: String?,
        trust: EtiquetteTrustContext,
        nowMs: Int64,
        senderTimeZoneID: String = TimeZone.current.identifier,
        localeIdentifier: String = Locale.current.identifier
    ) -> HorizonPeerQuietCue? {
        guard trust.canShareOrAcceptProfileHints else { return nil }
        let eval = EtiquetteSlotResolver.evaluateWhisperPill(
            nowMs: nowMs,
            senderTz: senderTimeZoneID,
            peerName: peerName,
            localeIdentifier: localeIdentifier,
            peerRoutineHint: peerRoutineHint,
            peerTimezoneId: peerTimeZoneID,
            trust: trust
        )
        guard eval.isVisible else { return nil }
        let effectiveTz = peerRoutineHint?.validated()?.tz ?? PeerTimezoneHint.normalizeTimezoneID(peerTimeZoneID)
        var peerMinute: Int?
        var peerClock: String?
        if let tzID = effectiveTz, let tz = TimeZone(identifier: tzID) {
            let parts = LocalRoutineEngine.localCivilDateAndClock(atMs: nowMs, timeZone: tz)
            peerMinute = parts.hour * 60 + parts.minute
            peerClock = String(format: "%02d:%02d", parts.hour, parts.minute)
        }
        let isDowntime = eval.reason == "peer_routine_downtime" || eval.reason == "peer_timezone_quiet_hours"
        let shortText: String
        if let peerClock {
            shortText =
                isDowntime
                ? String(localized: "\(peerClock) · Quiet")
                : String(localized: "\(peerClock) · Focus")
        } else {
            shortText = isDowntime ? String(localized: "Quiet hours") : String(localized: "Focus hours")
        }
        let a11y = eval.localizedClockLabel ?? shortText
        return HorizonPeerQuietCue(
            isQuietHours: true,
            isDowntime: isDowntime,
            peerLocalMinuteOfDay: peerMinute,
            badgeText: shortText,
            accessibilityLabel: a11y,
            symbolName: isDowntime ? "moon.zzz.fill" : "moon.stars.fill"
        )
    }
}

/// Vertical alpha feather applied to the chat timeline scroll container so messages
/// glide behind the lower `22pt` of the Horizon and fade smoothly over `28pt`.
struct HorizonMessageFadeMask: View {
    var featherHeight: CGFloat = ParticipantChatHorizonPolicy.messageFadeMaskHeightPt

    var body: some View {
        GeometryReader { proxy in
            let h = max(1, proxy.size.height)
            let stop = min(1, max(0.02, featherHeight / h))
            LinearGradient(
                stops: [
                    .init(color: .clear, location: 0.0),
                    .init(color: .black.opacity(0.42), location: stop * 0.45),
                    .init(color: .black, location: stop),
                    .init(color: .black, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
        }
    }
}

/// Subtle bottom edge alpha feather on the Horizon artwork itself so there is never a hard seam.
struct HorizonBottomFeatherMask: View {
    var featherHeight: CGFloat = ParticipantChatHorizonPolicy.horizonBottomFeatherHeightPt

    var body: some View {
        GeometryReader { proxy in
            let h = max(1, proxy.size.height)
            let start = max(0, 1 - min(0.5, featherHeight / h))
            LinearGradient(
                stops: [
                    .init(color: .black, location: 0.0),
                    .init(color: .black, location: start),
                    .init(color: .clear, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
        }
    }
}
