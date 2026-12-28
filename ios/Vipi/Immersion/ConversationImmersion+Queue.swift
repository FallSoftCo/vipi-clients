import Foundation
import VipiCore

extension ConversationImmersion {
    func warmStored(id: String, load: @escaping @MainActor () -> String?) {
        guard !closed, warmKnown.insert(id).inserted else { return }
        warmQueue.append(.init(id: id, load: load))
        guard !cacheWriter.isPausedOrBackgrounded else { return }
        startWarming()
    }
    func startWarming() {
        guard warmTask == nil, !warmQueue.isEmpty, !cacheWriter.shouldAbort else { return }
        let active = epoch
        let token = UUID()
        warmTaskToken = token
        warmTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer {
                if epoch == active, warmTaskToken == token {
                    warmTask = nil
                    warmTaskToken = nil
                }
            }
            while !Task.isCancelled, !closed, !cacheWriter.shouldAbort, epoch == active, !warmQueue.isEmpty {
                while !Task.isCancelled, !closed, !cacheWriter.shouldAbort, epoch == active,
                    inFlight.keys.contains(where: { visibleTranslations[$0] != nil })
                {
                    try? await Task.sleep(for: .milliseconds(45))
                }
                guard !Task.isCancelled, !closed, !cacheWriter.shouldAbort, epoch == active, !warmQueue.isEmpty else {
                    break
                }
                let next = warmQueue.removeFirst()
                if let text = next.load() {
                    _ = await translatedMessage(for: identity(messageID: next.id, text: text))
                    if Task.isCancelled || cacheWriter.shouldAbort {
                        if !closed && epoch == active && warmKnown.contains(next.id)
                            && !warmQueue.contains(where: { $0.id == next.id })
                        {
                            warmQueue.insert(next, at: 0)
                        }
                        break
                    }
                } else if cacheWriter.shouldAbort {
                    if !closed && epoch == active && warmKnown.contains(next.id)
                        && !warmQueue.contains(where: { $0.id == next.id })
                    {
                        warmQueue.insert(next, at: 0)
                    }
                    break
                }
                warmKnown.remove(next.id)
            }
        }
    }
    func prepareStoredMessage(id: String, text: String) async {
        guard !closed, !cacheWriter.shouldAbort else { return }
        _ = await translatedMessage(for: identity(messageID: id, text: text))
    }
    func enqueue(
        _ text: String, pair: TranslationPair, epoch active: UUID, timeout: Duration, priority: Bool = false,
        allowSlangAugmentation: Bool = true
    ) async throws -> String {
        let effectiveText: String
        if allowSlangAugmentation {
            let augmented = SlangTranslationAugmenter.augment(
                sourceLang: pair.source,
                targetLang: pair.target,
                text: text,
                packProvider: { SlangPackStore.shared.reader(for: $0) }
            )
            switch augmented {
            case .directBypass(let translated, _):
                try Task.checkCancellation()
                guard !closed, active == epoch, pair.valid else { throw ProviderError.preparation }
                return translated
            case .canonicalizedForNMT(let rewritten):
                effectiveText = rewritten
            case .passthrough:
                effectiveText = text
            }
        } else {
            effectiveText = text
        }
        if let nativeTranslation {
            try Task.checkCancellation()
            let value = try await nativeTranslation(effectiveText, pair)
            try Task.checkCancellation()
            return value
        }
        let maxAttempts = 3
        for attempt in 1...maxAttempts {
            do {
                return try await enqueueAttempt(
                    effectiveText, pair: pair, epoch: active, timeout: timeout, priority: priority || attempt > 1)
            } catch ProviderError.timedOut where attempt < maxAttempts {
                guard !Task.isCancelled, !closed, active == epoch else { throw CancellationError() }
                let delayMs = attempt == 1 ? 250 : 1000
                try await Task.sleep(for: .milliseconds(delayMs))
            }
        }
        throw ProviderError.timedOut
    }

    func enqueueAttempt(
        _ text: String, pair: TranslationPair, epoch active: UUID, timeout: Duration, priority: Bool
    ) async throws -> String {
        guard !closed, active == epoch, pair.valid, pending.count < 128 else { throw ProviderError.preparation }
        let id = UUID()
        return try await withTaskCancellationHandler {
            let translated: String? = await withCheckedContinuation { continuation in
                guard !Task.isCancelled, !closed, active == epoch else {
                    continuation.resume(returning: nil)
                    return
                }
                replies[id] = continuation
                requestTimeouts[id] = timeout
                let req = Request(id: id, text: text, pair: pair, epoch: active, priority: priority)
                if priority, let firstLow = pending.firstIndex(where: { !$0.priority }) {
                    pending.insert(req, at: firstLow)
                } else {
                    pending.append(req)
                }
                next()
            }
            let timedOut = timedOutRequests.remove(id) != nil
            let failure = providerFailures.removeValue(forKey: id)
            try Task.checkCancellation()
            if timedOut { throw ProviderError.timedOut }
            if let failure { throw failure }
            guard let translated else { throw ProviderError.unavailable }
            return translated
        } onCancel: {
            Task { @MainActor [weak self] in self?.cancel(id) }
        }
    }

    func activeRequest(for pair: TranslationPair) -> Request? {
        guard !closed, let active = request, active.pair == pair, active.epoch == epoch else { return nil }
        return active
    }
    /// Suspends cleanly until a request for `pair` becomes active, without tearing down the
    /// mounted translation session between rapid sequential same-pair probes (e.g. Gate 3).
    func waitForNextRequest(for pair: TranslationPair) async -> Request? {
        guard !closed, !Task.isCancelled else { return nil }
        if let active = activeRequest(for: pair) { return active }
        if let current = request, current.pair != pair { return nil }
        let waiterID = UUID()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                guard !closed, !Task.isCancelled else {
                    continuation.resume(returning: nil)
                    return
                }
                if let active = activeRequest(for: pair) {
                    continuation.resume(returning: active)
                    return
                }
                if let current = request, current.pair != pair {
                    continuation.resume(returning: nil)
                    return
                }
                requestWaiters[waiterID] = (pair: pair, continuation: continuation)
            }
        } onCancel: {
            Task { @MainActor [weak self] in
                self?.requestWaiters.removeValue(forKey: waiterID)?.continuation.resume(returning: nil)
            }
        }
    }
    func notifyRequestWaiters() {
        guard !requestWaiters.isEmpty else { return }
        guard !closed else {
            let all = Array(requestWaiters.values)
            requestWaiters.removeAll()
            for entry in all { entry.continuation.resume(returning: nil) }
            return
        }
        guard let active = request, active.epoch == epoch else { return }
        var delivered = false
        for waiterID in Array(requestWaiters.keys) {
            guard let entry = requestWaiters[waiterID] else { continue }
            if entry.pair == active.pair {
                if !delivered {
                    delivered = true
                    requestWaiters.removeValue(forKey: waiterID)
                    entry.continuation.resume(returning: active)
                }
            } else {
                requestWaiters.removeValue(forKey: waiterID)
                entry.continuation.resume(returning: nil)
            }
        }
    }
    func armDeadline(for active: Request) {
        guard !closed, request?.id == active.id, deadlines[active.id] == nil,
            isForegroundActive(),
            let timeout = requestTimeouts[active.id]
        else { return }
        deadlines[active.id] = Task { @MainActor [weak self] in
            do { try await Task.sleep(for: timeout) } catch { return }
            guard let self, !self.closed else { return }
            guard self.isForegroundActive() else {
                self.deadlines.removeValue(forKey: active.id)
                return
            }
            self.cancel(active.id, timedOut: true)
        }
    }
    func next() {
        guard request == nil, !pending.isEmpty else { return }
        let active = pending.removeFirst()
        request = active
        if activeSessionPair != active.pair {
            activeSessionPair = active.pair
        }
        armDeadline(for: active)
        notifyRequestWaiters()
    }
    func cancel(_ id: UUID, timedOut: Bool = false) {
        if timedOut { timedOutRequests.insert(id) }
        requestTimeouts.removeValue(forKey: id)
        deadlines.removeValue(forKey: id)?.cancel()
        replies.removeValue(forKey: id)?.resume(returning: nil)
        pending.removeAll { $0.id == id }
        if request?.id == id {
            request = nil
            next()
        }
    }
    func finish(_ active: Request, translation: String?, failure: ProviderError = .unavailable) async {
        guard !closed, active.epoch == epoch, active.id == request?.id else { return }
        requestTimeouts.removeValue(forKey: active.id)
        if translation == nil { providerFailures[active.id] = failure }
        deadlines.removeValue(forKey: active.id)?.cancel()
        replies.removeValue(forKey: active.id)?.resume(returning: translation)
        request = nil
        next()
    }
    func translateSwahili(_ active: Request) async {
        guard !closed, active.epoch == epoch, active.id == request?.id else { return }
        let key = active.pair.source + "-" + active.pair.target
        if swahili[key] == nil { swahili[key] = try? SwahiliTranslation(pair: active.pair) }
        guard let translator = swahili[key] else {
            await finish(active, translation: nil)
            return
        }
        await finish(active, translation: try? await translator.translate(active.text))
    }
    func invalidateOutstanding(switchingMode: Bool = false) {
        let outgoing = epoch
        warmTask?.cancel()
        warmTask = nil
        warmTaskToken = nil
        warmQueue.removeAll()
        warmKnown.removeAll()
        requestTimeouts.removeAll()
        for entry in inFlight.values { entry.1.cancel() }
        inFlight.removeAll()
        for task in deadlines.values { task.cancel() }
        deadlines.removeAll()
        for entry in readingTasks.values { entry.1.cancel() }
        readingTasks.removeAll()
        epoch = UUID()
        readings.removeAll()
        readingRevision += 1
        request = nil
        activeSessionPair = nil
        pending.removeAll()
        let waiters = Array(requestWaiters.values)
        requestWaiters.removeAll()
        for waiter in waiters { waiter.continuation.resume(returning: nil) }
        let outstanding = Array(replies.values)
        replies.removeAll()
        for reply in outstanding { reply.resume(returning: nil) }
        timedOutRequests.removeAll()
        providerFailures.removeAll()
        visibleTranslations.removeAll()
        missingPairs.removeAll()
        requiredPairs.removeAll()
        phases.removeAll()
        if switchingMode {
            // Both faces share the existing bounded LRU. Only finished values survive.
            // A fresh epoch still rejects every late provider callback and stale gesture.
            var order: [ImmersionRequestIdentity] = []
            var values: [ImmersionRequestIdentity: FullMessageTranslation] = [:]
            var costs: [ImmersionRequestIdentity: Int] = [:]
            for key in residentOrder {
                guard let value = translations[key], let cost = residentCosts[key] else { continue }
                let rebound = key.generation == outgoing ? key : withGeneration(key, epoch)
                order.append(rebound)
                values[rebound] = value
                costs[rebound] = cost
                phases[rebound] = .ready
            }
            residentOrder = order
            translations = values
            residentCosts = costs
            otherModeGeneration = outgoing
        } else {
            displayGeneration = UUID()
            otherModeGeneration = nil
            translations.removeAll()
            linkTitles.removeAll()
            residentOrder.removeAll()
            residentCosts.removeAll()
        }
    }
}
