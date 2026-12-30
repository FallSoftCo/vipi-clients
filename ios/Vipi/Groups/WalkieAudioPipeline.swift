import AVFoundation
import Foundation
import Observation
import VipiCore

/// Target destination for a real encrypted Walkie-Talkie voice clip.
enum WalkieDispatchTarget: Equatable, Sendable {
    case direct(UUID)
    case group(UUID)
}

/// Lifecycle state of the shared real Walkie-Talkie audio pipeline.
enum WalkiePipelinePhase: String, Equatable, Sendable {
    case idle
    case recording
    case encrypting
    case sent
    case failed
}

/// Pure validation & metering math for Walkie-Talkie clips (reused by unit tests).
enum WalkieAudioRules: Sendable {
    static let minCommitDurationMs: Int64 = 350
    static let maxDurationMs: Int64 = 30_000
    static let maxLevelHistorySamples: Int = 96

    static func shouldCommit(durationMs: Int64) -> Bool {
        durationMs >= minCommitDurationMs
    }

    static func clampMeterLevel(_ raw: Double) -> Double {
        guard raw.isFinite else { return 0 }
        return min(1.0, max(0.0, raw))
    }

    static func resolveDisplayLabel(
        for target: WalkieDispatchTarget, peerName: String?, groupTitle: String?
    ) -> String {
        switch target {
        case .direct:
            let clean = (peerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return clean.isEmpty ? String(localized: "Friend") : clean
        case .group:
            let clean = (groupTitle ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return clean.isEmpty ? String(localized: "Group") : clean
        }
    }
}

/// Real end-to-end Walkie-Talkie pipeline:
/// `VoiceMessageRecorder` (real `.m4a` mic capture) -> `AttachmentRepository.prepare` (metadata strip +
/// AES-GCM seal) -> `chat.sendAttachments` (1:1 DM) OR `groups.send` (Group v2).
///
/// Reuses `VoiceMessageRecorder` untouched so all existing session & permission safety holds.
@MainActor
@Observable
final class WalkieAudioPipeline {
    private(set) var phase: WalkiePipelinePhase = .idle
    private(set) var activeTarget: WalkieDispatchTarget?
    private(set) var activeThreadKey: String?
    private(set) var liveLevel: Double = 0
    private(set) var levelHistory: [Double] = []
    private(set) var elapsedSeconds: Double = 0
    private(set) var lastError: String?

    private final class TaskBox: @unchecked Sendable {
        var meterTask: Task<Void, Never>?
        var recordTask: Task<Void, Never>?
        var commitTask: Task<Void, Never>?
        var statusResetTask: Task<Void, Never>?

        func cancelAll() {
            meterTask?.cancel()
            meterTask = nil
            recordTask?.cancel()
            recordTask = nil
            commitTask?.cancel()
            commitTask = nil
            statusResetTask?.cancel()
            statusResetTask = nil
        }

        deinit {
            cancelAll()
        }
    }

    @ObservationIgnored private let recorder = VoiceMessageRecorder()
    @ObservationIgnored private let tasks = TaskBox()
    private var meterTask: Task<Void, Never>? {
        get { tasks.meterTask }
        set { tasks.meterTask = newValue }
    }
    private var recordTask: Task<Void, Never>? {
        get { tasks.recordTask }
        set { tasks.recordTask = newValue }
    }
    private var commitTask: Task<Void, Never>? {
        get { tasks.commitTask }
        set { tasks.commitTask = newValue }
    }
    private var statusResetTask: Task<Void, Never>? {
        get { tasks.statusResetTask }
        set { tasks.statusResetTask = newValue }
    }
    @ObservationIgnored private var activeGeneration = UUID()

    deinit {
        tasks.cancelAll()
    }

    var isRecording: Bool { phase == .recording }

    func isActive(for threadKey: String) -> Bool {
        activeThreadKey == threadKey && (phase == .recording || phase == .encrypting)
    }

    func begin(target: WalkieDispatchTarget, threadKey: String? = nil) {
        statusResetTask?.cancel()
        commitTask?.cancel()
        recordTask?.cancel()
        meterTask?.cancel()
        recorder.cancel()

        let attempt = UUID()
        activeGeneration = attempt
        activeTarget = target
        activeThreadKey = threadKey
        lastError = nil
        liveLevel = 0
        levelHistory.removeAll(keepingCapacity: true)
        elapsedSeconds = 0
        phase = .recording

        recordTask = Task { @MainActor [weak self] in
            guard let self, self.activeGeneration == attempt else { return }
            await self.recorder.begin()
            guard self.activeGeneration == attempt else {
                self.recorder.cancel()
                return
            }
            switch self.recorder.phase {
            case .recording:
                self.startMeterLoop(attempt: attempt)
            case .denied:
                self.fail(String(localized: "Microphone access is needed for Walkie-Talkie."))
            case .permissionReady:
                self.fail(String(localized: "Microphone ready — hold again to talk."))
            case .failed:
                self.fail(String(localized: "Couldn’t start microphone recording."))
            default:
                break
            }
        }
    }

    func cancel() {
        activeGeneration = UUID()
        meterTask?.cancel()
        meterTask = nil
        recordTask?.cancel()
        recordTask = nil
        commitTask?.cancel()
        commitTask = nil
        recorder.cancel()
        activeTarget = nil
        activeThreadKey = nil
        liveLevel = 0
        levelHistory.removeAll(keepingCapacity: true)
        elapsedSeconds = 0
        phase = .idle
    }

    func commitAndSend(
        chat: ChatSession?,
        groups: GroupsSession? = nil,
        fallbackTarget: WalkieDispatchTarget? = nil,
        onFinished: ((Bool) -> Void)? = nil
    ) {
        let resolvedTarget = activeTarget ?? fallbackTarget
        let attempt = activeGeneration
        meterTask?.cancel()
        meterTask = nil
        liveLevel = 0
        levelHistory.removeAll(keepingCapacity: true)

        guard let target = resolvedTarget else {
            cancel()
            onFinished?(false)
            return
        }
        guard let chat, let account = chat.profile?.id else {
            fail(String(localized: "Sign in to send a voice walkie."))
            onFinished?(false)
            return
        }

        // Wait briefly if `recorder.begin()` is still starting up, then stop and seal.
        commitTask?.cancel()
        commitTask = Task { @MainActor [weak self] in
            guard let self, self.activeGeneration == attempt else { return }
            if self.recorder.phase == .asking {
                await self.recordTask?.value
            }
            guard self.activeGeneration == attempt else { return }

            let capturedDurationMs = Int64((max(self.elapsedSeconds, self.recorder.currentTime) * 1_000).rounded())
            if self.recorder.phase == .recording {
                self.recorder.stop()
            }
            // Wait up to 300ms for `AVAudioRecorder` fallback duration check if needed.
            var waited = 0
            while self.recorder.phase == .recording && waited < 6 {
                try? await Task.sleep(for: .milliseconds(50))
                waited += 1
            }
            guard self.activeGeneration == attempt else { return }

            guard let chosen = self.recorder.take() else {
                if !WalkieAudioRules.shouldCommit(durationMs: capturedDurationMs) {
                    self.cancel()
                    onFinished?(false)
                } else {
                    self.fail(String(localized: "Hold slightly longer to send a voice walkie."))
                    onFinished?(false)
                }
                return
            }
            defer { chosen.discard() }

            if !WalkieAudioRules.shouldCommit(durationMs: capturedDurationMs)
                && self.recorder.seconds < Double(WalkieAudioRules.minCommitDurationMs) / 1_000.0
            {
                self.cancel()
                onFinished?(false)
                return
            }

            self.phase = .encrypting
            do {
                guard
                    let ok = try await self.prepareAndDispatchWalkie(
                        audioURL: chosen.url,
                        capturedDurationMs: capturedDurationMs,
                        target: target,
                        account: account,
                        chat: chat,
                        groups: groups,
                        attempt: attempt
                    )
                else {
                    onFinished?(false)
                    return
                }

                guard self.activeGeneration == attempt else {
                    onFinished?(ok)
                    return
                }
                self.activeTarget = nil
                self.activeThreadKey = nil
                self.elapsedSeconds = 0
                if ok {
                    self.phase = .sent
                    VipiHaptics.selectionChanged()
                    self.scheduleStatusReset()
                } else {
                    self.fail(String(localized: "Couldn’t send voice walkie."))
                }
                onFinished?(ok)
            } catch {
                guard self.activeGeneration == attempt else {
                    onFinished?(false)
                    return
                }
                self.fail(ChatSession.explanation(error))
                onFinished?(false)
            }
        }
    }

    private func prepareAndDispatchWalkie(
        audioURL: URL,
        capturedDurationMs: Int64,
        target: WalkieDispatchTarget,
        account: UUID,
        chat: ChatSession,
        groups: GroupsSession?,
        attempt: UUID
    ) async throws -> Bool? {
        let snippet = await transcribeWalkieSnippet(
            url: audioURL,
            capturedDurationMs: capturedDurationMs,
            target: target,
            chat: chat
        )
        guard activeGeneration == attempt else { return nil }
        let repo = try AttachmentRepository(account: account)
        let manifest = try await repo.prepare(
            source: audioURL,
            kind: .voice,
            transcriptPreview: snippet?.preview,
            transcriptLang: snippet?.lang
        )
        let label = "Voice walkie"
        switch target {
        case .direct(let peerID):
            guard chat.canOpenMediaPickerOffline(peerID) else {
                repo.discardPrepared(manifest)
                throw ServiceFailure(status: 0, code: "media_not_enabled")
            }
            _ = try chat.sendAttachments(label, peer: peerID, attachments: [manifest])
            Task { await chat.synchronize() }
            return true
        case .group(let groupID):
            guard let resolvedGroups = groups ?? chat.groups,
                let snapshot = resolvedGroups.snapshot(groupID),
                snapshot.isV2,
                chat.canOpenGroupMedia(groupID: groupID)
            else {
                repo.discardPrepared(manifest)
                throw ServiceFailure(status: 0, code: "media_not_enabled")
            }
            return await resolvedGroups.send(snapshot, text: label, attachments: [manifest])
        }
    }

    private func transcribeWalkieSnippet(
        url: URL,
        capturedDurationMs: Int64,
        target: WalkieDispatchTarget,
        chat: ChatSession
    ) async -> (preview: String, lang: String)? {
        let effectiveDurationMs = max(
            capturedDurationMs,
            Int64((max(0, recorder.seconds) * 1_000).rounded())
        )
        let convRef: ConversationRef =
            switch target {
            case .direct(let peerID): .direct(peerID)
            case .group(let groupID): .group(groupID)
            }
        let candidates = ShortVoiceTranscriptHelper.candidateLanguageCodes(
            primary: chat.translationSource,
            secondary: chat.targetLanguage(convRef)
        )
        return await ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
            audioURL: url,
            durationMs: effectiveDurationMs,
            candidateLanguageCodes: candidates
        )
    }

    private func startMeterLoop(attempt: UUID) {
        meterTask?.cancel()
        meterTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                guard let self, self.activeGeneration == attempt, self.recorder.phase == .recording else {
                    return
                }
                let rawLevel = self.recorder.level
                let clamped = WalkieAudioRules.clampMeterLevel(rawLevel)
                self.liveLevel = clamped
                self.levelHistory.append(clamped)
                if self.levelHistory.count > WalkieAudioRules.maxLevelHistorySamples {
                    self.levelHistory.removeFirst(
                        self.levelHistory.count - WalkieAudioRules.maxLevelHistorySamples
                    )
                }
                self.elapsedSeconds = max(0, self.recorder.currentTime)
                try? await Task.sleep(for: .milliseconds(50))
            }
        }
    }

    private func fail(_ message: String) {
        meterTask?.cancel()
        meterTask = nil
        recordTask?.cancel()
        recordTask = nil
        recorder.cancel()
        liveLevel = 0
        levelHistory.removeAll(keepingCapacity: true)
        elapsedSeconds = 0
        activeTarget = nil
        activeThreadKey = nil
        lastError = message
        phase = .failed
        VipiHaptics.validationFailed()
        scheduleStatusReset()
    }

    private func scheduleStatusReset() {
        statusResetTask?.cancel()
        statusResetTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(1.8))
            guard !Task.isCancelled, let self else { return }
            if self.phase == .sent || self.phase == .failed {
                self.phase = .idle
                if self.phase == .idle {
                    self.lastError = nil
                }
            }
        }
    }
}
