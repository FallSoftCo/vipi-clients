import SwiftUI
import UIKit
import VipiCore

/// The speech requested by a gesture belongs to the text the reader touched.
struct DisplayedPracticeAudio {
    let face: ImmersionTextFace?
    let spans: [(text: String, language: String)]
    let incremental: Bool
    var wordID: Int? = nil
    var phraseWordIDs: Set<Int>? = nil
    var phraseSpokenText: String? = nil
}

/// Shared by visible and subsequently loaded rows, never by private message storage.
@MainActor @Observable final class ChatReadingState {
    #if DEBUG
    // Historical QA evidence only. Production coaching uses the account vault.
    private let defaults: UserDefaults
    private(set) var needsGestureHint: Bool
    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        needsGestureHint = !defaults.bool(forKey: "full-message-gestures-v1-seen")
    }
    private func learnedGesture() {
        if needsGestureHint {
            needsGestureHint = false
            defaults.set(true, forKey: "full-message-gestures-v1-seen")
        }
    }
    #else
    init(defaults: UserDefaults = .standard) {}
    private func learnedGesture() {}
    #endif
    var nativeScript = false
    var accessibleMeaning = false
    private(set) var holding = false
    private(set) var revealing = false
    private(set) var pressedMessageID: String?
    private(set) var cornerArmingMessageID: UUID?
    var showingMeaning: Bool { holding || accessibleMeaning }
    struct Row {
        let identity: ImmersionRequestIdentity
        var frame: CGRect
        let activate: (Bool) -> Bool
        var hasAlternateScript = false
        var onToggleLanguage: (() -> Void)? = nil
        var audio: DisplayedPracticeAudio? = nil
        var visibleTranslation = false
        var wordAtPoint: ((CGPoint) -> DisplayedPracticeAudio?)? = nil
        var activateWord: ((DisplayedPracticeAudio) -> Bool)? = nil
    }
    struct BubbleAction {
        let id: UUID
        var frame: CGRect
        var outgoing: Bool
        var allowReaction: Bool = true
        var hasRestingCue: Bool = false
        var hasAppliedReactions: Bool = false
        var isVoiceNote: Bool = false
        let trigger: () -> Void

        func reactionCornerRect(rtl: Bool) -> CGRect {
            let outerOnRight = rtl ? outgoing : !outgoing
            let playButtonOnOuterCorner = isVoiceNote && outgoing
            let insideWidth: CGFloat =
                playButtonOnOuterCorner
                ? 0
                : (isVoiceNote
                    ? min(frame.width * 0.22, 36)
                    : min(frame.width * 0.35, min(76, max(28, frame.width * 0.32))))
            // Extend outside the bubble ONLY when the resting 44pt chip is actually shown.
            let outsideReach: CGFloat = hasRestingCue ? 40 : 0
            let topSlop: CGFloat = hasRestingCue ? 12 : 0
            guard outsideReach > 0 || insideWidth > 0 else { return .null }
            let height: CGFloat =
                hasRestingCue
                ? max(48, min(frame.height * 0.42 + topSlop, 62))
                : min(frame.height * 0.42, 44)
            let minX = outerOnRight ? (frame.maxX - insideWidth) : (frame.minX - outsideReach)
            let maxX = outerOnRight ? (frame.maxX + outsideReach) : (frame.minX + insideWidth)
            return CGRect(x: minX, y: frame.minY - topSlop, width: maxX - minX, height: height)
        }

        func isInReactionCorner(_ point: CGPoint, rtl: Bool) -> Bool {
            let rect = reactionCornerRect(rtl: rtl)
            return !rect.isNull && !rect.isEmpty && rect.contains(point)
        }
    }
    @ObservationIgnored weak var revealVisit: RevealHintVisit?
    @ObservationIgnored var onTapToHearLearned: (() -> Void)?
    @ObservationIgnored var onForeignTap: (() -> Void)?
    @ObservationIgnored var onHoldToRevealStarted: (() -> Void)?
    @ObservationIgnored var onHoldToRevealEnded: (() -> Void)?
    private(set) var hasVisibleTranslation = false
    private(set) var hasAlternateScript = false
    @ObservationIgnored private var rows: [String: Row] = [:]
    private struct QuoteTarget {
        let frame: CGRect
        let onTap: (() -> Void)?
    }
    @ObservationIgnored private var bubbleFrames: [String: CGRect] = [:]
    @ObservationIgnored private var quoteFrames: [String: QuoteTarget] = [:]
    @ObservationIgnored private var bubbleActions: [UUID: BubbleAction] = [:]
    @ObservationIgnored private var reactionCueFrames: [UUID: CGRect] = [:]
    @ObservationIgnored private var overlayInteractiveFrames: [String: CGRect] = [:]
    @ObservationIgnored var onOverlayDismiss: (() -> Void)? = nil
    @ObservationIgnored private var lastOverlayDismissAt: TimeInterval = 0
    var isActionOverlayOpen: Bool { onOverlayDismiss != nil }
    @ObservationIgnored private var pendingPlayback: ImmersionRequestIdentity?
    @ObservationIgnored private var playbackOwner: UUID?
    @ObservationIgnored private var manualPlayback: ((ImmersionRequestIdentity, DisplayedPracticeAudio?) -> Void)?
    @ObservationIgnored private var hintFrames: [UUID: CGRect] = [:]
    func setHintFrame(_ frame: CGRect, owner: UUID) {
        if frame.isNull || frame.isEmpty { hintFrames.removeValue(forKey: owner) } else { hintFrames[owner] = frame }
    }
    func pointInHint(_ point: CGPoint) -> Bool { hintFrames.values.contains { $0.contains(point) } }
    func removeHintFrame(owner: UUID) { hintFrames.removeValue(forKey: owner) }
    struct BubbleActionState: Equatable {
        let allowReaction: Bool
        let hasRestingCue: Bool
        let hasAppliedReactions: Bool
    }
    func registerBubbleAction(_ action: BubbleAction) { bubbleActions[action.id] = action }
    func setBubbleActionAllowed(_ id: UUID, allowed: Bool) {
        bubbleActions[id]?.allowReaction = allowed
        if !allowed && cornerArmingMessageID == id {
            cornerArmingMessageID = nil
        }
    }
    func updateBubbleActionState(
        _ id: UUID,
        allowReaction: Bool,
        hasRestingCue: Bool,
        hasAppliedReactions: Bool
    ) {
        bubbleActions[id]?.allowReaction = allowReaction
        bubbleActions[id]?.hasRestingCue = hasRestingCue
        bubbleActions[id]?.hasAppliedReactions = hasAppliedReactions
        if (!allowReaction || hasAppliedReactions) && cornerArmingMessageID == id {
            cornerArmingMessageID = nil
        }
    }
    func removeBubbleAction(_ id: UUID) {
        bubbleActions.removeValue(forKey: id)
        reactionCueFrames.removeValue(forKey: id)
        if cornerArmingMessageID == id { cornerArmingMessageID = nil }
    }
    func setReactionCueFrame(_ frame: CGRect, for id: UUID) {
        if frame.isNull || frame.isEmpty {
            reactionCueFrames.removeValue(forKey: id)
        } else {
            reactionCueFrames[id] = frame
        }
    }
    func removeReactionCueFrame(for id: UUID) { reactionCueFrames.removeValue(forKey: id) }
    func pointInReactionCue(_ point: CGPoint) -> Bool {
        reactionCueFrames.values.contains { $0.contains(point) }
    }
    func bubbleActionFrame(for id: UUID) -> CGRect? { bubbleActions[id]?.frame }
    func bubbleAction(at point: CGPoint, rtl: Bool = false) -> BubbleAction? {
        if let containing = bubbleActions.values.filter({ $0.frame.contains(point) }).min(by: {
            $0.frame.width * $0.frame.height < $1.frame.width * $1.frame.height
        }) {
            return containing.isInReactionCorner(point, rtl: rtl) ? containing : nil
        }
        return bubbleActions.values.filter { $0.isInReactionCorner(point, rtl: rtl) }.min {
            $0.frame.width * $0.frame.height < $1.frame.width * $1.frame.height
        }
    }
    func cornerArmingCandidateID(at point: CGPoint, rtl: Bool = false) -> UUID? {
        guard !isActionOverlayOpen, !pointInHint(point),
            let action = bubbleAction(at: point, rtl: rtl),
            action.allowReaction,
            !action.hasAppliedReactions
        else { return nil }
        return action.id
    }
    func setCornerArmingMessage(_ id: UUID?) {
        if cornerArmingMessageID != id {
            cornerArmingMessageID = id
        }
    }
    func setBubbleFrame(_ frame: CGRect, for messageID: String) {
        if frame.isNull || frame.isEmpty {
            bubbleFrames.removeValue(forKey: messageID)
        } else {
            bubbleFrames[messageID] = frame
        }
    }
    func removeBubbleFrame(for messageID: String) { bubbleFrames.removeValue(forKey: messageID) }
    func setQuoteFrame(_ frame: CGRect, for messageID: String, onTap: (() -> Void)? = nil) {
        if frame.isNull || frame.isEmpty {
            quoteFrames.removeValue(forKey: messageID)
        } else {
            quoteFrames[messageID] = QuoteTarget(frame: frame, onTap: onTap)
        }
    }
    func removeQuoteFrame(for messageID: String) { quoteFrames.removeValue(forKey: messageID) }
    func setOverlayInteractiveFrame(_ key: String, frame: CGRect) {
        if frame.isNull || frame.isEmpty {
            overlayInteractiveFrames.removeValue(forKey: key)
        } else {
            overlayInteractiveFrames[key] = frame
        }
    }
    func clearOverlayInteractiveFrames() { overlayInteractiveFrames.removeAll() }
    func markOverlayDismissed() { lastOverlayDismissAt = ProcessInfo.processInfo.systemUptime }
    func pointInOverlayControls(_ point: CGPoint) -> Bool {
        overlayInteractiveFrames.values.contains { $0.contains(point) }
    }
    func bindPlayback(owner: UUID, play: @escaping (ImmersionRequestIdentity, DisplayedPracticeAudio?) -> Void) {
        playbackOwner = owner
        manualPlayback = play
        pendingPlayback = nil
    }
    func unbindPlayback(owner: UUID) {
        if playbackOwner == owner {
            playbackOwner = nil
            manualPlayback = nil
            pendingPlayback = nil
        }
    }
    func cancelPendingPlayback() { pendingPlayback = nil }
    func register(_ row: Row) {
        rows[row.identity.messageID] = row
        refreshScriptAvailability()
        if pendingPlayback == row.identity, row.activate(true) { pendingPlayback = nil }
    }
    func remove(_ identity: ImmersionRequestIdentity) {
        if rows[identity.messageID]?.identity == identity { rows.removeValue(forKey: identity.messageID) }
        refreshScriptAvailability()
        if pendingPlayback == identity { pendingPlayback = nil }
    }
    private func refreshScriptAvailability() {
        let translated = rows.values.contains { $0.visibleTranslation }
        if translated != hasVisibleTranslation { hasVisibleTranslation = translated }
        let available = rows.values.contains { $0.hasAlternateScript }
        if available != hasAlternateScript { hasAlternateScript = available }
    }
    func activate(
        _ identity: ImmersionRequestIdentity, start: Bool = false, audio requested: DisplayedPracticeAudio? = nil
    ) {
        learnedGesture()
        if !start {
            onTapToHearLearned?()
            onForeignTap?()
        }
        let row = rows[identity.messageID]
        if let requested, row?.identity != identity || row?.audio?.face != requested.face { return }
        if let manualPlayback {
            pendingPlayback = nil
            manualPlayback(identity, requested ?? (row?.identity == identity ? row?.audio : nil))
            return
        }
        guard let row = rows[identity.messageID], row.identity == identity else { return }
        if pendingPlayback == identity && !start {
            pendingPlayback = nil
            return
        }
        if row.activate(start) { pendingPlayback = nil } else { pendingPlayback = identity }
    }
    func activateWord(_ identity: ImmersionRequestIdentity, audio: DisplayedPracticeAudio, local: () -> Void) {
        guard let row = rows[identity.messageID], row.identity == identity, row.audio?.face == audio.face else {
            return
        }
        if manualPlayback != nil {
            activate(identity, audio: audio)
        } else {
            learnedGesture()
            onTapToHearLearned?()
            onForeignTap?()
            local()
        }
    }
    private func hitFrame(for row: Row) -> CGRect {
        bubbleFrames[row.identity.messageID] ?? row.frame
    }
    private func row(at point: CGPoint) -> Row? {
        rows.values.filter {
            hitFrame(for: $0).contains(point) && quoteFrames[$0.identity.messageID]?.frame.contains(point) != true
        }.min {
            let a = hitFrame(for: $0), b = hitFrame(for: $1)
            return a.width * a.height < b.width * b.height
        }
    }
    func setPressedMessage(_ messageID: String?) {
        if pressedMessageID != messageID {
            pressedMessageID = messageID
        }
    }
    func pressableMessageID(at point: CGPoint) -> String? {
        guard !isActionOverlayOpen, !pointInHint(point),
            !quoteFrames.values.contains(where: { $0.frame.contains(point) }),
            let target = row(at: point)
        else { return nil }
        return target.identity.messageID
    }
    func canRevealOnHold(at _: CGPoint) -> Bool {
        hasVisibleTranslation && !showingMeaning
    }
    func rowSupportsScriptSwitch(at point: CGPoint) -> Bool {
        guard !isActionOverlayOpen, !pointInHint(point) else { return false }
        guard let target = row(at: point) else { return hasAlternateScript }
        return target.hasAlternateScript || target.onToggleLanguage != nil || hasAlternateScript
    }
    func rowSupportsDoubleTap(at point: CGPoint) -> Bool {
        guard let target = row(at: point) else { return hasAlternateScript }
        return target.hasAlternateScript || target.onToggleLanguage != nil || hasAlternateScript
    }
    func doubleTap(at point: CGPoint) {
        guard let target = row(at: point) else {
            if hasAlternateScript { toggleScript() }
            return
        }
        if target.hasAlternateScript {
            toggleScript()
        } else if let toggle = target.onToggleLanguage {
            learnedGesture()
            toggle()
        } else if hasAlternateScript {
            toggleScript()
        }
    }
    func tap(at point: CGPoint) {
        if isActionOverlayOpen {
            if !pointInOverlayControls(point) { onOverlayDismiss?() }
            return
        }
        if ProcessInfo.processInfo.systemUptime - lastOverlayDismissAt < 0.6 { return }
        // A scrolled row may extend behind the first-chat hint. Only visible
        // message content should respond to a playback tap in that area.
        guard !pointInHint(point) else { return }
        if let quote = quoteFrames.values.first(where: { $0.frame.contains(point) }) {
            quote.onTap?()
            return
        }
        if let row = row(at: point) {
            if let wordAudio = row.wordAtPoint?(point) {
                activateWord(row.identity, audio: wordAudio) {
                    _ = row.activateWord?(wordAudio)
                }
            } else {
                activate(row.identity)
            }
        }
    }
    func hold(at point: CGPoint, forReactionMenu: Bool = false) {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        let shouldReveal = !forReactionMenu && hasVisibleTranslation && !showingMeaning
        if shouldReveal {
            revealVisit?.revealed(keepSpace: true)
            _ = ImmersionQuotaCoordinator.active?.recordExemptInteraction(.holdToRevealNative)
            revealing = true
            onHoldToRevealStarted?()
        }
        learnedGesture()
        pendingPlayback = nil
        holding = true
    }
    func releaseHold() {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        holding = false
        if revealing {
            revealing = false
            onHoldToRevealEnded?()
        }
        revealVisit?.released()
    }
    func cancelInteractions() {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        holding = false
        if revealing {
            revealing = false
            onHoldToRevealEnded?()
        }
        accessibleMeaning = false
        pendingPlayback = nil
    }
    func toggleScript() {
        learnedGesture()
        nativeScript.toggle()
        _ = ImmersionQuotaCoordinator.active?.recordExemptInteraction(.scriptRomanizationToggle)
    }
    func toggleMeaning() {
        if hasVisibleTranslation && !showingMeaning { revealVisit?.revealed(keepSpace: false) }
        learnedGesture()
        accessibleMeaning.toggle()
    }
    /// Assistive activation uses native actions, not the physical touch grammar.
    static func actionDescription(
        showingMeaning: Bool = false, nativeScript: Bool = false, hasAlternateScript: Bool = true,
        incremental: Bool = true
    ) -> String {
        var actions = [
            incremental ? String(localized: "Play practice words") : String(localized: "Play message"),
            showingMeaning
                ? (incremental ? String(localized: "Show practice words") : String(localized: "Show practice text"))
                : String(localized: "Show original message")
        ]
        if hasAlternateScript {
            actions.append(
                nativeScript ? String(localized: "Show transliteration") : String(localized: "Show native script"))
        }
        return actions.joined(separator: ". ")
    }
}
