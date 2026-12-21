import CoreGraphics
import CryptoKit
import Foundation

#if DEBUG
/// Deduplicates per-view paragraph geometry telemetry in DEBUG builds; zero-byte
/// empty struct in Release builds.
@MainActor struct QualificationGeometryTracker {
    private var lastKey = ""
    mutating func recordParagraphGeometry(rect: CGRect, text: String) {
        guard QualificationHooks.isFullMessageGeometryEnabled() else { return }
        let digest = SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
        let key = "\(rect)|" + digest
        guard key != lastKey else { return }
        lastKey = key
        QualificationHooks.onParagraphGeometry?(rect, digest)
    }
}

/// Ownership: Lower-layer telemetry hook table keeping Chat, Immersion, and Speech free of
/// direct dependencies on `DebugQualification`.
/// Threading: `@MainActor`-isolated; populated once during `QualificationLaunch.prepareBootstrap()`.
/// Security: Compiles to zero-cost inline no-ops in Release builds.
@MainActor enum QualificationHooks {
    static var fullMessageGeometryEnabled: (() -> Bool)?
    static var onParagraphGeometry: ((CGRect, String) -> Void)?
    static var onSpeech: ((String, [(text: String, language: String)]) -> Void)?
    static var onSpeechActiveWord: ((String, Int64, Int, Int) -> Void)?
    static var onSpeechFileScheduled: ((String, String, Int64, Double) -> Void)?
    static var onSpeechFilePlayedBack: ((String, String, Int64, Double, Int64, Bool) -> Void)?
    static var onNativeFace: ((Bool, Bool, String, String) -> Void)?
    static var onTimelineViewportAndRows: ((CGRect, [UUID: CGRect]) -> Void)?
    static var onVisibleGeometry: ((CGRect, Set<UUID>, Set<UUID>, Bool) -> Void)?
    static var onComposerGeometry: ((CGRect) -> Void)?
    static var onModeSwitch: ((String, Bool, Bool, Int, CGFloat, CGFloat) -> Void)?
    static var onLatestScrollCommand:
        ((String, CGFloat, CGFloat, CGFloat, CGFloat, CGFloat, CGFloat, CGFloat, Bool, Bool) -> Void)?
    static var onViewportChange:
        ((CGFloat, CGFloat, CGFloat, CGFloat, CGFloat, CGFloat, Bool, Bool, Bool, Bool, Bool) -> Void)?
    static var onTextSizeAnchor: ((UUID, Bool, CGFloat, CGFloat, CGFloat) -> Void)?

    static func isFullMessageGeometryEnabled() -> Bool {
        fullMessageGeometryEnabled?() ?? false
    }
    static func recordSpeech(_ message: String, spans: [(text: String, language: String)]) {
        onSpeech?(message, spans)
    }
    static func recordSpeechActiveWord(messageID: String, sampleTime: Int64, start: Int, length: Int) {
        onSpeechActiveWord?(messageID, sampleTime, start, length)
    }
    static func recordSpeechFileScheduled(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double
    ) {
        onSpeechFileScheduled?(messageID, fileName, frames, sampleRate)
    }
    static func recordSpeechFilePlayedBack(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double,
        sampleTime: Int64, engineRunning: Bool
    ) {
        onSpeechFilePlayedBack?(messageID, fileName, frames, sampleRate, sampleTime, engineRunning)
    }
    static func recordNativeFace(
        showingMeaning: Bool, showingNativeScript: Bool, original: String, displayed: String
    ) {
        onNativeFace?(showingMeaning, showingNativeScript, original, displayed)
    }
    static func recordTimelineViewportAndRows(viewport: CGRect, rows: [UUID: CGRect]) {
        onTimelineViewportAndRows?(viewport, rows)
    }
    static func recordVisibleGeometry(
        viewport: CGRect, incoming: Set<UUID>, outgoing: Set<UUID>, foreground: Bool
    ) {
        onVisibleGeometry?(viewport, incoming, outgoing, foreground)
    }
    static func recordComposerGeometry(_ frame: CGRect) {
        onComposerGeometry?(frame)
    }
    static func recordModeSwitch(
        next: String, followingLatest: Bool, composing: Bool, count: Int, offset: CGFloat, bottomInset: CGFloat
    ) {
        onModeSwitch?(next, followingLatest, composing, count, offset, bottomInset)
    }
    static func recordLatestScrollCommand(
        reason: String, target: CGFloat, topInset: CGFloat, fallback: CGFloat, leadingInset: CGFloat,
        offset: CGFloat, viewportHeight: CGFloat, bottomInset: CGFloat, followingLatest: Bool, scrolling: Bool
    ) {
        onLatestScrollCommand?(
            reason, target, topInset, fallback, leadingInset, offset, viewportHeight, bottomInset,
            followingLatest, scrolling)
    }
    static func recordViewportChange(
        offset: CGFloat, visibleOffset: CGFloat, height: CGFloat, content: CGFloat,
        bottomInset: CGFloat, topInset: CGFloat, followingLatest: Bool, scrolling: Bool,
        userScrolling: Bool, composing: Bool, draftEmpty: Bool
    ) {
        onViewportChange?(
            offset, visibleOffset, height, content, bottomInset, topInset,
            followingLatest, scrolling, userScrolling, composing, draftEmpty)
    }
    static func recordTextSizeAnchor(
        messageID: UUID, latest: Bool, actual: CGFloat, desired: CGFloat, delta: CGFloat
    ) {
        onTextSizeAnchor?(messageID, latest, actual, desired, delta)
    }
}
#else
@MainActor struct QualificationGeometryTracker {
    @inline(__always) mutating func recordParagraphGeometry(rect: CGRect, text: String) {}
}

@MainActor enum QualificationHooks {
    @inline(__always) static func isFullMessageGeometryEnabled() -> Bool { false }
    @inline(__always) static func recordSpeech(_ message: String, spans: [(text: String, language: String)]) {}
    @inline(__always) static func recordSpeechActiveWord(messageID: String, sampleTime: Int64, start: Int, length: Int)
    {}
    @inline(__always) static func recordSpeechFileScheduled(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double
    ) {}
    @inline(__always) static func recordSpeechFilePlayedBack(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double,
        sampleTime: Int64, engineRunning: Bool
    ) {}
    @inline(__always) static func recordNativeFace(
        showingMeaning: Bool, showingNativeScript: Bool, original: String, displayed: String
    ) {}
    @inline(__always) static func recordTimelineViewportAndRows(viewport: CGRect, rows: [UUID: CGRect]) {}
    @inline(__always) static func recordVisibleGeometry(
        viewport: CGRect, incoming: Set<UUID>, outgoing: Set<UUID>, foreground: Bool
    ) {}
    @inline(__always) static func recordComposerGeometry(_ frame: CGRect) {}
    @inline(__always) static func recordModeSwitch(
        next: String, followingLatest: Bool, composing: Bool, count: Int, offset: CGFloat, bottomInset: CGFloat
    ) {}
    @inline(__always) static func recordLatestScrollCommand(
        reason: String, target: CGFloat, topInset: CGFloat, fallback: CGFloat, leadingInset: CGFloat,
        offset: CGFloat, viewportHeight: CGFloat, bottomInset: CGFloat, followingLatest: Bool, scrolling: Bool
    ) {}
    @inline(__always) static func recordViewportChange(
        offset: CGFloat, visibleOffset: CGFloat, height: CGFloat, content: CGFloat,
        bottomInset: CGFloat, topInset: CGFloat, followingLatest: Bool, scrolling: Bool,
        userScrolling: Bool, composing: Bool, draftEmpty: Bool
    ) {}
    @inline(__always) static func recordTextSizeAnchor(
        messageID: UUID, latest: Bool, actual: CGFloat, desired: CGFloat, delta: CGFloat
    ) {}
}
#endif
