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
        let trigger: () -> Void

        func isInReactionCorner(_ point: CGPoint, rtl: Bool) -> Bool {
            guard frame.contains(point) else { return false }
            let cornerWidth = min(frame.width * 0.35, min(76, max(28, frame.width * 0.32)))
            let cornerHeight = min(frame.height * 0.42, min(56, max(28, frame.height * 0.38)))
            let outerOnRight = rtl ? outgoing : !outgoing
            let minX = outerOnRight ? (frame.maxX - cornerWidth) : frame.minX
            let maxX = outerOnRight ? frame.maxX : (frame.minX + cornerWidth)
            let corner = CGRect(
                x: minX,
                y: frame.minY,
                width: maxX - minX,
                height: min(frame.height, cornerHeight))
            return corner.contains(point)
        }
    }
    @ObservationIgnored weak var revealVisit: RevealHintVisit?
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
    func registerBubbleAction(_ action: BubbleAction) { bubbleActions[action.id] = action }
    func setBubbleActionAllowed(_ id: UUID, allowed: Bool) {
        bubbleActions[id]?.allowReaction = allowed
        if !allowed && cornerArmingMessageID == id {
            cornerArmingMessageID = nil
        }
    }
    func removeBubbleAction(_ id: UUID) {
        bubbleActions.removeValue(forKey: id)
        if cornerArmingMessageID == id { cornerArmingMessageID = nil }
    }
    func bubbleActionFrame(for id: UUID) -> CGRect? { bubbleActions[id]?.frame }
    func bubbleAction(at point: CGPoint, rtl: Bool = false) -> BubbleAction? {
        bubbleActions.values.filter { $0.isInReactionCorner(point, rtl: rtl) }.min {
            $0.frame.width * $0.frame.height < $1.frame.width * $1.frame.height
        }
    }
    func cornerArmingCandidateID(at point: CGPoint, rtl: Bool = false) -> UUID? {
        guard !isActionOverlayOpen, !pointInHint(point),
            let action = bubbleAction(at: point, rtl: rtl),
            action.allowReaction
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
    func canRevealOnHold(at point: CGPoint) -> Bool {
        hasVisibleTranslation && !showingMeaning && row(at: point) != nil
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
    func hold(at point: CGPoint) {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        if hasVisibleTranslation && !showingMeaning {
            revealVisit?.revealed(keepSpace: true)
            _ = ImmersionQuotaCoordinator.active?.recordExemptInteraction(.holdToRevealNative)
        }
        learnedGesture()
        pendingPlayback = nil
        holding = true
    }
    func releaseHold() {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        holding = false
        revealVisit?.released()
    }
    func cancelInteractions() {
        pressedMessageID = nil
        cornerArmingMessageID = nil
        holding = false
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
