import Foundation
import Observation
import VipiCore

/// Conversation-lifetime playback coordinator. Durable events supply future
/// messages in receive/send order; history snapshots are baseline only.
@MainActor @Observable final class ChatAutoplay {
    struct Message {
        let id: String
        let load: @MainActor () -> String?
        var eligible: Bool = true
        init(id: String, text: String, eligible: Bool = true) {
            self.id = id
            self.load = { text }
            self.eligible = eligible
        }
        init(id: String, load: @escaping @MainActor () -> String?, eligible: Bool = true) {
            self.id = id
            self.load = load
            self.eligible = eligible
        }
    }
    let ownerID = UUID()
    private(set) var enabled = false
    private(set) var voiceNotice: String?
    @ObservationIgnored var sceneActive = true
    private var messageFailures: [String: String] = [:]
    func failure(for messageID: String) -> String? { messageFailures[messageID] }
    func voicesReady() { voiceNotice = nil }
    private func inspectCompletion(_ id: String, serial: UInt64, speech: SpeechPlayback) {
        guard let completed = speech.lastCompletion, completed.serial == serial, completed.message == id else { return }
        if completed.succeeded {
            messageFailures.removeValue(forKey: id)
        } else {
            messageFailures[id] = speech.error ?? String(localized: "This message couldn’t play. Try again.")
        }
    }
    private func missingVoice(_ speech: SpeechPlayback) {
        voiceNotice = speech.error ?? String(localized: "Voices couldn’t get ready. Try again.")
        stop(speech: speech)
    }
    private func bind(_ speech: SpeechPlayback) {
        // Each open conversation owns one coordinator and one player. These
        // callbacks distinguish OS/voice failures from a normal message ending.
        speech.onUnavailable = { [weak self, weak speech] in
            guard let self, let speech else { return }
            self.missingVoice(speech)
        }
        speech.onInterruption = { [weak self, weak speech] in
            guard let self, let speech else { return }
            self.stop(speech: speech)
        }
    }
    private var seen = Set<String>()
    private var consumed = Set<String>()
    private var queue: [Message] = []
    private var runner: Task<Void, Never>?
    private var manualTask: Task<Void, Never>?
    private var epoch = UUID()
    private var manualEpoch = UUID()
    private var pendingManualID: String?
    private var currentAutomaticID: String?
    #if DEBUG
    var pendingPairQualificationTasks: [String: Task<Void, Never>] {
        ["automatic": runner, "manual": manualTask].compactMapValues { $0 }
    }
    var pendingPairQualificationState: [String: Any] {
        [
            "owner": ownerID.uuidString, "enabled": enabled,
            "pending_manual_id": pendingManualID ?? "", "automatic_id": currentAutomaticID ?? "",
            "manual_task_present": manualTask != nil, "automatic_task_present": runner != nil,
            "queue_ids": queue.map(\.id)
        ]
    }
    #endif
    func toggle(snapshot: [Message], immersion: ConversationImmersion, speech: SpeechPlayback) {
        bind(speech)
        if enabled {
            stop(speech: speech)
            return
        }
        guard speech.state != .unavailable else {
            missingVoice(speech)
            return
        }
        enabled = true
        seen.formUnion(snapshot.map(\.id))
    }
    func arrived(_ message: Message, immersion: ConversationImmersion, speech: SpeechPlayback, foreground: Bool) {
        bind(speech)
        guard seen.insert(message.id).inserted else { return }
        immersion.warmStored(id: message.id, load: message.load)
        guard enabled, foreground, message.eligible, AudioSessionCoordinator.canStartNonCallAudio() else { return }
        queue.append(message)
        resume(immersion: immersion, speech: speech, foreground: foreground)
    }
    private func resolvePendingManualPhase(
        _ identity: ImmersionRequestIdentity,
        immersion: ConversationImmersion,
        onModels: (TranslationPair) -> Void
    ) -> Bool {
        switch immersion.phase(for: identity) {
        case .failed, .timedOut:
            immersion.retry(identity)
            return true
        case .needsDownload, .unsupported:
            onModels(immersion.requiredPair(for: identity))
            return false
        case .quotaPaused:
            immersion.handleExplicitPausedTap(identity)
            return false
        default:
            return true
        }
    }

    func manual(
        _ identity: ImmersionRequestIdentity, displayed: DisplayedPracticeAudio? = nil,
        immersion: ConversationImmersion, speech: SpeechPlayback,
        onModels: @escaping (TranslationPair) -> Void, onVoiceHelp: @escaping () -> Void
    ) {
        bind(speech)
        guard identity == immersion.identity(messageID: identity.messageID, text: identity.text) else { return }
        let sameAutomatic =
            currentAutomaticID == identity.messageID && pendingManualID == nil
            && (speech.activeMessage == nil || speech.activeMessage == identity.messageID)
        let sameManualPendingTranslation =
            pendingManualID == identity.messageID && speech.activeMessage != identity.messageID
        if sameAutomatic || sameManualPendingTranslation {
            stop(speech: speech)
            return
        }
        if let currentAutomaticID {
            consumed.insert(currentAutomaticID)
            queue.removeAll { $0.id == currentAutomaticID }
            self.currentAutomaticID = nil
        }
        let cyclingSameMessage = speech.activeMessage == identity.messageID && !speech.autoplayOwned
        pendingManualID = identity.messageID
        consumed.insert(identity.messageID)
        queue.removeAll { $0.id == identity.messageID }
        manualEpoch = UUID()
        let selected = manualEpoch, active = epoch
        manualTask?.cancel()
        if !cyclingSameMessage {
            speech.stop(keepSessionActive: true)
        }
        manualTask = Task { @MainActor [weak self, weak immersion, weak speech] in
            guard let self, let immersion, let speech else { return }
            defer {
                if manualEpoch == selected {
                    manualTask = nil
                    pendingManualID = nil
                }
            }
            let audio: DisplayedPracticeAudio
            if let displayed {
                audio = displayed
            } else {
                guard self.resolvePendingManualPhase(identity, immersion: immersion, onModels: onModels) else {
                    return
                }
                guard let value = await immersion.translatedMessage(for: identity) else { return }
                let rawSpans = value.practiceSpeech.map { ($0.text, $0.language) }
                let spans: [(text: String, language: String)] =
                    rawSpans.isEmpty
                        && SpeechChunks.wordRanges(value.original, language: value.practiceLanguage).count == 1
                    ? [(value.practiceText, value.practiceLanguage)]
                    : rawSpans
                audio = .init(
                    face: .init(scope: immersion.displayGeneration, message: identity.messageID, mode: immersion.mode),
                    spans: spans, incremental: value.words != nil && !rawSpans.isEmpty)
            }
            guard !audio.spans.isEmpty else { return }
            while speech.state == .preparing {
                guard !Task.isCancelled, active == epoch, selected == manualEpoch else { return }
                do { try await Task.sleep(for: .milliseconds(30)) } catch { return }
            }
            guard speech.state != .unavailable else {
                onVoiceHelp()
                return
            }
            guard !Task.isCancelled, active == epoch, selected == manualEpoch,
                identity == immersion.identity(messageID: identity.messageID, text: identity.text)
            else { return }
            speech.cycleTap(
                message: identity.messageID, spans: audio.spans, pauseBetweenSpans: audio.incremental, face: audio.face,
                wordID: audio.wordID)
            let serial = speech.playbackSerial
            while speech.activeMessage == identity.messageID {
                guard !Task.isCancelled, active == epoch, selected == manualEpoch else { return }
                do { try await Task.sleep(for: .milliseconds(30)) } catch { return }
            }
            guard !Task.isCancelled, active == epoch, selected == manualEpoch else { return }
            inspectCompletion(identity.messageID, serial: serial, speech: speech)
        }
    }
    func resume(immersion: ConversationImmersion, speech: SpeechPlayback, foreground: Bool) {
        bind(speech)
        guard enabled, foreground, runner == nil, !queue.isEmpty, AudioSessionCoordinator.canStartNonCallAudio() else {
            return
        }
        let active = epoch
        runner = Task { @MainActor [weak self, weak immersion, weak speech] in
            guard let self, let immersion, let speech else { return }
            defer {
                if epoch == active {
                    runner = nil
                    currentAutomaticID = nil
                }
            }
            while enabled, epoch == active, !Task.isCancelled, AudioSessionCoordinator.canStartNonCallAudio(),
                let next = queue.first
            {
                currentAutomaticID = next.id
                guard let text = next.load() else {
                    queue.removeFirst()
                    continue
                }
                let identity = immersion.identity(messageID: next.id, text: text)
                let value = await immersion.translatedMessage(for: identity)
                guard !Task.isCancelled, epoch == active else { return }
                if consumed.contains(next.id) {
                    if queue.first?.id == next.id { queue.removeFirst() }
                    continue
                }
                guard let value else {
                    if queue.first?.id == next.id { queue.removeFirst() }
                    continue
                }
                let rawSpans = value.practiceSpeech.map { ($0.text, $0.language) }
                let spans: [(text: String, language: String)] =
                    rawSpans.isEmpty
                        && SpeechChunks.wordRanges(value.original, language: value.practiceLanguage).count == 1
                    ? [(value.practiceText, value.practiceLanguage)]
                    : rawSpans
                guard !spans.isEmpty else {
                    if queue.first?.id == next.id { queue.removeFirst() }
                    continue
                }
                while manualTask != nil || speech.state == .preparing || speech.activeMessage != nil {
                    guard !Task.isCancelled, epoch == active else { return }
                    do { try await Task.sleep(for: .milliseconds(30)) } catch { return }
                }
                guard !Task.isCancelled, epoch == active else { return }
                if consumed.contains(next.id) {
                    if queue.first?.id == next.id { queue.removeFirst() }
                    continue
                }
                if speech.state == .unavailable {
                    missingVoice(speech)
                    return
                }
                speech.start(
                    message: next.id, spans: spans, autoplay: true,
                    pauseBetweenSpans: value.words != nil && !rawSpans.isEmpty,
                    face: .init(scope: immersion.displayGeneration, message: next.id, mode: immersion.mode))
                let serial = speech.playbackSerial
                while speech.activeMessage == next.id {
                    guard !Task.isCancelled, epoch == active else { return }
                    do { try await Task.sleep(for: .milliseconds(30)) } catch { return }
                }
                inspectCompletion(next.id, serial: serial, speech: speech)
                if queue.first?.id == next.id { queue.removeFirst() }
            }
        }
    }
    func stop(speech: SpeechPlayback) {
        enabled = false
        epoch = UUID()
        manualEpoch = UUID()
        runner?.cancel()
        runner = nil
        manualTask?.cancel()
        manualTask = nil
        queue.removeAll()
        pendingManualID = nil
        currentAutomaticID = nil
        speech.stop()
    }
}
