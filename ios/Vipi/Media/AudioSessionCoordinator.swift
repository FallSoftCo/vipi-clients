import AVFoundation
import Foundation

/// Process-wide audio session arbitrator giving active WebRTC voice calls exclusive priority over
/// autoplay, TTS speech, voice-note playback, voice-note recording, and local video playback.
///
/// Guarantees:
/// - Entering a call immediately stops and suppresses all non-call audio producers.
/// - Non-call audio teardown NEVER calls `AVAudioSession.setActive(false)` while a call owns the session.
@MainActor enum AudioSessionCoordinator {
    private static weak var activeCallOwner: AnyObject?
    private static var callActiveFlag = false

    /// Thread-safe mirror checked by `deinit` / background cleanup helpers before deactivating `AVAudioSession`.
    nonisolated(unsafe) private static var nonisolatedCallActive = false
    nonisolated(unsafe) private static var nonisolatedOwnerID: ObjectIdentifier?
    nonisolated(unsafe) private static var nonisolatedNonCallGeneration: UInt64 = 0
    nonisolated private static let stateLock = NSLock()

    static var isCallActive: Bool {
        if callActiveFlag, activeCallOwner == nil {
            callActiveFlag = false
            setAtomicCallActive(false, ownerID: nil)
        }
        return callActiveFlag
    }

    nonisolated static var isCallActiveAtomic: Bool {
        stateLock.lock()
        defer { stateLock.unlock() }
        return nonisolatedCallActive
    }

    static func beginCall(owner: AnyObject) {
        activeCallOwner = owner
        callActiveFlag = true
        setAtomicCallActive(true, ownerID: ObjectIdentifier(owner))
        VoiceAudioHandoff.stopCurrent()
        SpeechPlayback.stopActiveSession()
    }

    static func endCall(owner: AnyObject) {
        guard activeCallOwner == nil || activeCallOwner === owner else { return }
        activeCallOwner = nil
        callActiveFlag = false
        setAtomicCallActive(false, ownerID: nil)
    }

    nonisolated static func releaseOwnerIfDeallocated(_ ownerID: ObjectIdentifier) {
        stateLock.lock()
        if nonisolatedOwnerID == ownerID {
            nonisolatedCallActive = false
            nonisolatedOwnerID = nil
        }
        stateLock.unlock()
    }

    static func canStartNonCallAudio() -> Bool {
        !isCallActive
    }

    nonisolated static var currentNonCallSessionGeneration: UInt64 {
        stateLock.lock()
        defer { stateLock.unlock() }
        return nonisolatedNonCallGeneration
    }

    /// Marks a new non-call recorder/player audio activation so delayed background deactivations
    /// queued from a previous instance cannot call `setActive(false)` on the newer session.
    @discardableResult
    static func markNonCallAudioActivated() -> UInt64 {
        stateLock.lock()
        nonisolatedNonCallGeneration &+= 1
        let generation = nonisolatedNonCallGeneration
        stateLock.unlock()
        return generation
    }

    #if DEBUG
    static var deactivateActionForTesting: (@MainActor () -> Void)?
    #endif

    static func deactivateNonCallAudioSessionIfSafe(expectedGeneration: UInt64? = nil) {
        guard !isCallActive else { return }
        if let expectedGeneration, expectedGeneration != currentNonCallSessionGeneration {
            return
        }
        #if DEBUG
        if let deactivateActionForTesting {
            deactivateActionForTesting()
            return
        }
        #endif
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    nonisolated static func deactivateNonCallAudioSessionIfSafeFromAnyThread(
        expectedGeneration: UInt64? = nil
    ) {
        stateLock.lock()
        let callActive = nonisolatedCallActive
        let currentGeneration = nonisolatedNonCallGeneration
        let capturedGeneration = expectedGeneration ?? currentGeneration
        stateLock.unlock()
        guard !callActive, capturedGeneration == currentGeneration else { return }
        Task { @MainActor in
            deactivateNonCallAudioSessionIfSafe(expectedGeneration: capturedGeneration)
        }
    }

    private static func setAtomicCallActive(_ active: Bool, ownerID: ObjectIdentifier?) {
        stateLock.lock()
        nonisolatedCallActive = active
        nonisolatedOwnerID = active ? ownerID : nil
        stateLock.unlock()
    }
}
