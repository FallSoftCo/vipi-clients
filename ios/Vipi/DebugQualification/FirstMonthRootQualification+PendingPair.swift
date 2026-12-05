#if DEBUG
import Foundation
import VipiCore

extension FirstMonthRootQualification {
    var pendingPairEnabled: Bool {
        Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
            && ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa")
            && ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa")
            && ProcessInfo.processInfo.arguments.contains("-vipi-pending-pair-root-qa")
    }
    func bindPendingPair(autoplay: ChatAutoplay, speech: SpeechPlayback) {
        guard pendingPairEnabled else { return }
        pairPlayback = autoplay
        pairSpeech = speech
    }
    func pendingPairTranslation(_ text: String, pair: TranslationPair) async throws -> String {
        try Self.validate(ledger)
        let values: [String: [String: String]] = [
            "Hello! How are you?": ["zh": "你好！你好吗？", "ar": "مرحبًا! كيف حالك؟", "fr": "Bonjour ! Comment vas-tu ?"],
            Self.outgoing: [
                "zh": "明天下班后我们能一起喝咖啡吗？", "ar": "هل يمكننا شرب القهوة معًا بعد العمل غدًا؟",
                "fr": "Peut-on prendre un café ensemble après le travail demain ?"
            ],
            Self.firstReply: ["zh": "你的私人消息已送达。", "ar": "وصلت رسالتك الخاصة.", "fr": "Ton message privé est arrivé."]
        ]
        guard pair.source == "en", let output = values[text]?[pair.target] else {
            throw ServiceFailure(status: 0, code: "pending_pair_controlled_output_not_supplied")
        }
        let id = UUID()
        pairCalls.append(
            .init(id: id, source: pair.source, target: pair.target, textSHA256: Self.hash(Data(text.utf8))))
        ledger.controlledTranslations.append(Self.hash(Data(text.utf8)))
        try save()
        if pair.target == "zh", text != "Hello! How are you?" {
            guard !pendingPairReleased else {
                throw ServiceFailure(status: 0, code: "pending_pair_unexpected_old_retranslation")
            }
            // Deliberately non-cooperative SDK boundary: cancellation alone does
            // not release this continuation. The UI releases the real old result
            // only after selecting both new languages and returning to Friend.
            await withCheckedContinuation { pairGates[id] = $0 }
        }
        if let index = pairCalls.firstIndex(where: { $0.id == id }) { pairCalls[index].returned = true }
        return output
    }
    func releasePendingPair() {
        guard pendingPairEnabled, !pendingPairReleased else { return }
        capturePendingPairTasks()
        pendingPairReleased = true
        let held = Array(pairGates.values)
        pairGates.removeAll()
        for continuation in held { continuation.resume() }
        let retained = oldPairTasks, playbackTasks = oldPlaybackTasks
        Task { @MainActor [self] in
            // The exact Tasks captured before registry invalidation, not a new
            // request or a registry count, establish final cancellation/completion.
            for (identity, task) in retained.sorted(by: { $0.key.messageID < $1.key.messageID }) {
                let value = await task.value
                oldPairTaskResults.append([
                    "id": identity.messageID, "source": identity.source, "target": identity.target,
                    "generation": identity.generation.uuidString, "completed": true,
                    "cancelled": task.isCancelled, "has_value": value != nil
                ])
            }
            for (kind, task) in playbackTasks.sorted(by: { $0.key < $1.key }) {
                await task.value
                oldPlaybackTaskResults.append(["kind": kind, "completed": true, "cancelled": task.isCancelled])
            }
        }
    }
    func capturePendingPairTasks() {
        guard pendingPairEnabled, !pendingPairReleased, let owner = chats.last?.translationOwner,
            owner.pair == TranslationPair(source: "en", target: "zh"), !pairGates.isEmpty
        else { return }
        if oldPairOwner == nil {
            oldPairOwner = owner
            oldPairPlayback = pairPlayback
        }
        guard oldPairOwner === owner else { return }
        for (kind, task) in oldPairPlayback?.pendingPairQualificationTasks ?? [:] { oldPlaybackTasks[kind] = task }
        for (identity, task) in owner.pendingPairQualificationTasks
        where identity.text == Self.outgoing || identity.text == Self.firstReply {
            oldPairTasks[identity] = task
        }
    }
    func pendingPairProof(rows: [ChatItem], vault: MessageVault) throws -> [String: Any] {
        capturePendingPairTasks()
        let rowIDs = Set(rows.map { $0.id.uuidString.lowercased() })
        var envelopes: [String: String] = [:]
        for row in rows {
            let id = row.id.uuidString.lowercased(), namespace = row.outgoing ? "outgoing" : "incoming"
            guard let bytes = try vault.get(namespace, id) else { throw MessageJournal.Failure.missingMessage }
            let saved = try JSONDecoder().decode(StoredChat.self, from: bytes)
            guard saved.text.utf8.elementsEqual(row.text.utf8) else { throw MessageVault.Failure.incompatible }
            envelopes[id] = Self.hash(saved.envelope.fingerprint())
        }
        // This uniquely validated synthetic account has at most sixteen derivative rows.
        // pageIDs requires a nonempty key prefix; enumerate this owned fixture only.
        let keys = try vault.ids("full-message-translation")
        guard keys.count <= 16 else { throw MessageVault.Failure.incompatible }
        var cache: [[String: Any]] = []
        for key in keys {
            guard let bytes = try vault.get("full-message-translation", key),
                let saved = try JSONSerialization.jsonObject(with: bytes) as? [String: Any],
                let id = saved["messageID"] as? String,
                let source = saved["source"] as? String, let target = saved["target"] as? String,
                let value = saved["value"] as? [String: Any],
                let original = value["original"] as? String
            else { throw MessageVault.Failure.incompatible }
            guard rowIDs.contains(id.lowercased()) else { throw MessageVault.Failure.incompatible }
            cache.append([
                "id": id, "source": source, "target": target, "original_sha256": Self.hash(Data(original.utf8)),
                "practice_text": value["practiceText"] as? String ?? "",
                "practice_reading": value["practiceReading"] as? String ?? "",
                "reading_status": (value["readingState"] as? [String: Any])?["status"] as? String ?? ""
            ])
        }
        let current = chats.last?.translationOwner
        return [
            "controlled_provider": true, "gate_released": pendingPairReleased, "held_calls": pairGates.count,
            "calls": pairCalls.map {
                [
                    "id": $0.id.uuidString, "source": $0.source, "target": $0.target, "text_sha256": $0.textSHA256,
                    "returned": $0.returned
                ] as [String: Any]
            },
            "known": UserDefaults.standard.string(forKey: "knownLanguage") ?? "",
            "practice": UserDefaults.standard.string(forKey: "targetLanguage") ?? "",
            "current_owner_pair": ["source": current?.pair.source ?? "", "target": current?.pair.target ?? ""],
            "old_owner_closed": oldPairOwner?.pendingPairQualificationClosed ?? false,
            "retained_task_ids": oldPairTasks.keys.map(\.messageID).sorted(),
            "task_results": oldPairTaskResults,
            "retained_playback_kinds": oldPlaybackTasks.keys.sorted(), "playback_task_results": oldPlaybackTaskResults,
            "playback": pairPlayback?.pendingPairQualificationState ?? [:],
            "old_playback": oldPairPlayback?.pendingPairQualificationState ?? [:],
            "speech_state": pairSpeech.map { String(describing: $0.state) } ?? "unbound",
            "active_message": pairSpeech?.activeMessage ?? "", "envelope_fingerprints": envelopes, "cache": cache
        ]
    }
    static var copyRootEnabled: Bool {
        Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
            && ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa")
            && ProcessInfo.processInfo.arguments.contains("-vipi-copy-original-root-qa")
    }
    static let copyClipboardSentinel = "Vipi owned simulator Copy sentinel — no customer text"
    static let copyImported = "Imported original: cafe\u{301} 👩🏽‍💻\nSecond line."
    func seedCopyImported() throws {
        guard Self.copyRootEnabled, !ledger.acceptedIDs.isEmpty, ledger.device != nil else { return }
        let vault = try MessageVault(account: ledger.account)
        defer { try? vault.close() }
        let id = UUID(uuidString: "93632D92-287A-418F-91B5-8939D46B28F3")!
        try vault.transaction {
            if let existing = try vault.get("imported", id.uuidString.lowercased()) {
                let saved = try JSONDecoder().decode(HistoryBackupMessage.self, from: existing)
                guard saved.id == id, saved.peer == ledger.peer, !saved.outgoing, saved.text == Self.copyImported else {
                    throw CancellationError()
                }
            } else {
                let message = HistoryBackupMessage(
                    id: id, peer: ledger.peer, outgoing: false,
                    createdAt: Int64(Date().timeIntervalSince1970 * 1000) - 5_000, text: Self.copyImported)
                try vault.put("imported", id.uuidString.lowercased(), JSONEncoder().encode(message))
                try ConversationHistory.record(
                    vault, kind: "imported", id: id, peer: ledger.peer, createdAt: message.createdAt)
            }
        }
    }
}
#endif
