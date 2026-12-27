import Foundation

/// Canonical constants, RTL locale normalizer, value models, accessibility custom action
/// descriptors, and ephemeral Horizon audio ripple emitter for Floor `0` Inline Leading-Swipe
/// Walkie PTT -> Video Circle (`<= 15s`) and In-Thread Rightward Flow (`Chat -> Plans & Play ->
/// Media, Radio & Capsules`).
public enum WalkieFlowPolicy: Sendable {
    public static let schemaVersion = 1

    public static let rtlLanguageCodes: Set<String> = ["ar", "he", "fa", "ur", "ug"]

    public static let touchSlopDp = 10
    public static let leadingEdgePopDp = 20
    public static let horizontalDominanceRatioBp = 14_000
    public static let bubbleHorizontalDominanceRatioBp = 18_000

    public static let walkieDetentDp = 48
    public static let walkieCancelHysteresisDp = 32
    public static let videoCircleDetentDp = 132
    public static let videoCircleCancelHysteresisDp = 88
    public static let expressMaxRubberbandDp = 180

    public static let callMeTrayWidthDp = 92
    public static let callMeRevealThresholdDp = 52
    public static let callMeWalkieDetentDp = 116
    public static let callMeWalkieCancelHysteresisDp = 88
    public static let callMeVideoCircleDetentDp = 184
    public static let callMeVideoCircleCancelHysteresisDp = 140
    public static let callMeExpressMaxRubberbandDp = 228

    public static let triageRevealThresholdDp = 64
    public static let triageTrayWidthDp = 148
    public static let triageGuestRevealThresholdDp = 34
    public static let triageGuestTrayWidthDp = 76
    public static let triageOvershootAllowanceDp = 20

    public static let walkieMinDurationMs: Int64 = 400
    public static let walkieMaxDurationMs: Int64 = 30_000
    public static let videoCircleMinDurationMs: Int64 = 1_000
    public static let videoCircleMaxDurationMs: Int64 = 15_000
    public static let videoCircleAspectRatio = "1:1"
    public static let videoCircleCropMask = "circle"
    public static let videoCircleFramePx = 360
    public static let maxCaptionChars = 280

    public static let horizonRippleMinTtlMs: Int64 = 1_000
    public static let horizonRippleMaxTtlMs: Int64 = 30_000

    public static let systemBackEdgeMaxFraction = 0.08
    public static let systemBackEdgeRtlMinFraction = 0.92
    public static let paneSwipeCommitDp = 72
    public static let paneFlingMinDragDp = 24
    public static let paneFlingVelocityDpPerSec = 550

    public static let bubbleReplyResistanceStartDp = 44
    public static let bubbleReplyResistancePercent = 35
    public static let bubbleReplyArmDp = 56
    public static let bubbleReplyDisarmDp = 52
    public static let bubbleReplyMaxDp = 76
    public static let bubblePaneEscapeCommitDp = 120

    public static let plusSheetRowCount = 3
    public static let plusSheetMaxTilesPerRow = 4
    public static let plusSheetMaxTotalTiles = 12
    public static let plusSheetMaxSparkleDots = 2

    public static let motionSpringMs = 280
    public static let motionReducedFadeMs = 120

    /// Canonical primary language code normalizer supporting legacy `iw` -> `he`.
    public static func canonicalLanguageCode(_ localeTag: String?) -> String {
        guard let raw = localeTag?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty
        else {
            return ""
        }
        let primary =
            raw
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
            .split(separator: "-", omittingEmptySubsequences: false)
            .first
            .map(String.init) ?? ""
        return primary == "iw" ? "he" : primary
    }

    /// Returns `true` for RTL script locales (`ar`, `he`, `fa`, `ur`, `ug`).
    public static func isRtlLocale(_ localeTag: String?) -> Bool {
        rtlLanguageCodes.contains(canonicalLanguageCode(localeTag))
    }

    /// Clamps Walkie-Talkie PTT duration strictly into `400..30_000` ms (`< 30s` iOS App Group).
    public static func clampWalkieDurationMs(_ rawDurationMs: Int64) -> Int64 {
        min(walkieMaxDurationMs, max(walkieMinDurationMs, rawDurationMs))
    }

    /// Clamps Instant Video Circle duration strictly into `1_000..15_000` ms (`<= 15s`).
    public static func clampVideoCircleDurationMs(_ rawDurationMs: Int64) -> Int64 {
        min(videoCircleMaxDurationMs, max(videoCircleMinDurationMs, rawDurationMs))
    }

    /// Collapses internal whitespace/newlines and bounds sender-attached captions cleanly.
    public static func sanitizeCaptionPreview(_ rawCaption: String?) -> String {
        guard let raw = rawCaption?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty
        else {
            return ""
        }
        let tokens = raw.components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }
        let collapsed = tokens.joined(separator: " ")
        if collapsed.count <= maxCaptionChars {
            return collapsed
        }
        return String(collapsed.prefix(maxCaptionChars))
    }
}

public enum ChatThreadKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case direct = "direct"
    case group = "group"
}

public enum SwipeDirectionLock: String, CaseIterable, Equatable, Hashable, Sendable {
    case unlocked = "unlocked"
    case express = "express"
    case triage = "triage"
    case verticalRejected = "vertical_rejected"
    case systemEdgeRejected = "system_edge_rejected"
}

public enum ExpressCaptureMode: String, CaseIterable, Equatable, Hashable, Sendable {
    case walkiePtt = "walkie_ptt"
    case videoCircle = "video_circle"

    public var maxDurationMs: Int64 {
        switch self {
        case .walkiePtt: return WalkieFlowPolicy.walkieMaxDurationMs
        case .videoCircle: return WalkieFlowPolicy.videoCircleMaxDurationMs
        }
    }

    public var minDurationMs: Int64 {
        switch self {
        case .walkiePtt: return WalkieFlowPolicy.walkieMinDurationMs
        case .videoCircle: return WalkieFlowPolicy.videoCircleMinDurationMs
        }
    }
}

public enum WalkieTransportRail: String, CaseIterable, Equatable, Hashable, Sendable {
    case voiceClipAppGroupMvp = "voice_clip_app_group_mvp"
    case ptChannelManager = "pt_channel_manager"
}

public enum TriageActionKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case pin = "pin"
    case unread = "unread"
    case mute = "mute"
    case archive = "archive"
}

public enum ChatRowSwipePhase: String, CaseIterable, Equatable, Hashable, Sendable {
    case idle = "idle"
    case callMePeek = "call_me_peek"
    case callMeArmed = "call_me_armed"
    case expressPeek = "express_peek"
    case expressWalkiePtt = "express_walkie_ptt"
    case expressVideoCircle = "express_video_circle"
    case expressCancelZone = "express_cancel_zone"
    case triagePeek = "triage_peek"
    case triageArmed = "triage_armed"
    case triageSettledOpen = "triage_settled_open"
    case rejectedUntrusted = "rejected_untrusted"
    case rejectedAxisOrEdge = "rejected_axis_or_edge"
}

/// Stable VoiceOver / TalkBack custom action descriptor for a Floor `0` Chat List row.
public struct ChatRowAccessibilityAction: Equatable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let category: String

    public init(id: String, label: String, category: String) {
        self.id = id
        self.label = label
        self.category = category
    }
}

/// Square `1:1` circular crop geometry locked for all `<= 15s` Instant Video Circles.
public struct VideoCircleCropSpec: Equatable, Hashable, Sendable {
    public let aspectRatio: String
    public let cropMask: String
    public let frameDimensionPx: Int

    public init(
        aspectRatio: String = WalkieFlowPolicy.videoCircleAspectRatio,
        cropMask: String = WalkieFlowPolicy.videoCircleCropMask,
        frameDimensionPx: Int = WalkieFlowPolicy.videoCircleFramePx
    ) {
        self.aspectRatio = aspectRatio
        self.cropMask = cropMask
        self.frameDimensionPx = frameDimensionPx
    }
}

/// Captions metadata attached to Walkie-Talkie PTT or Instant Video Circle captures.
public struct WalkieCaptionsMetadata: Equatable, Hashable, Sendable {
    public let enabled: Bool
    public let languageTag: String?
    public let transcriptPreview: String

    public init(enabled: Bool, languageTag: String?, transcriptPreview: String) {
        self.enabled = enabled
        self.languageTag = languageTag
        self.transcriptPreview = transcriptPreview
    }
}

/// Finalized Express capture payload strictly bound to a single validated recipient thread.
public struct CommittedExpressCapture: Equatable, Hashable, Sendable {
    public let captureId: String
    public let recipientThreadId: String
    public let threadKind: ChatThreadKind
    public let mode: ExpressCaptureMode
    public let durationMs: Int64
    public let maxAllowedDurationMs: Int64
    public let transportRail: WalkieTransportRail?
    public let appGroupSoundCompatible: Bool
    public let captions: WalkieCaptionsMetadata
    public let videoCropSpec: VideoCircleCropSpec?

    public init(
        captureId: String,
        recipientThreadId: String,
        threadKind: ChatThreadKind,
        mode: ExpressCaptureMode,
        durationMs: Int64,
        maxAllowedDurationMs: Int64,
        transportRail: WalkieTransportRail?,
        appGroupSoundCompatible: Bool,
        captions: WalkieCaptionsMetadata,
        videoCropSpec: VideoCircleCropSpec?
    ) {
        self.captureId = captureId
        self.recipientThreadId = recipientThreadId
        self.threadKind = threadKind
        self.mode = mode
        self.durationMs = durationMs
        self.maxAllowedDurationMs = maxAllowedDurationMs
        self.transportRail = transportRail
        self.appGroupSoundCompatible = appGroupSoundCompatible
        self.captions = captions
        self.videoCropSpec = videoCropSpec
    }
}

/// Ephemeral, non-persisted visual pulse descriptor emitted into Floor `+0.5 Horizon` while a peer
/// or local user is active in Walkie PTT or Video Circle. Zero transcript or audio content leaks.
public struct WalkieHorizonRipple: Equatable, Hashable, Sendable {
    public let peerId: String
    public let mode: ExpressCaptureMode
    public let startedAtMs: Int64
    public let expiresAtMs: Int64
    public let isPersisted: Bool
    public let leaksContentPreview: Bool

    public init(
        peerId: String,
        mode: ExpressCaptureMode,
        startedAtMs: Int64,
        expiresAtMs: Int64,
        isPersisted: Bool = false,
        leaksContentPreview: Bool = false
    ) {
        self.peerId = peerId
        self.mode = mode
        self.startedAtMs = startedAtMs
        self.expiresAtMs = expiresAtMs
        self.isPersisted = isPersisted
        self.leaksContentPreview = leaksContentPreview
    }

    public func isActiveAt(nowMs: Int64) -> Bool {
        nowMs >= startedAtMs && nowMs < expiresAtMs
    }
}

public enum WalkieHorizonRippleEmitter: Sendable {
    public static func emit(
        peerId: String,
        mode: ExpressCaptureMode,
        startedAtMs: Int64,
        requestedTtlMs: Int64? = nil
    ) -> WalkieHorizonRipple? {
        let cleanPeer = peerId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanPeer.isEmpty && startedAtMs >= 0 else { return nil }
        let rawTtl = requestedTtlMs ?? mode.maxDurationMs
        let clampedTtl = min(
            WalkieFlowPolicy.horizonRippleMaxTtlMs,
            max(WalkieFlowPolicy.horizonRippleMinTtlMs, rawTtl)
        )
        return WalkieHorizonRipple(
            peerId: cleanPeer,
            mode: mode,
            startedAtMs: startedAtMs,
            expiresAtMs: startedAtMs + clampedTtl,
            isPersisted: false,
            leaksContentPreview: false
        )
    }
}
