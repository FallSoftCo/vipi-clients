import Foundation
import VipiCore

extension GroupsV2Coordinator {
    /// Serializes `GroupsV2CryptoWorker` work through `vaultWork` with atomic close and
    /// generation checks so `VaultWorkBox`'s single-owner invariant holds strictly.
    func runVaultWork<T: Sendable>(
        _ operation: @escaping @Sendable (GroupsV2CryptoWorker, @escaping @Sendable () -> Bool) throws -> T
    ) async throws -> T {
        guard !closed else { throw CancellationError() }
        let runner = vaultWork
        let generation = runner.currentGeneration
        let worker = self.worker
        let latch = closedState
        return try await runner.run(expectedGeneration: generation) {
            let isCurrent: @Sendable () -> Bool = {
                !runner.isClosed && runner.currentGeneration == generation && !latch.withLock { $0 }
            }
            guard isCurrent() else { throw CancellationError() }
            return try operation(worker, isCurrent)
        }
    }

    /// Runs `worker.receiveIncomingSKDMOutcome` and approved-membership check off `@MainActor`
    /// through the coordinator's serialized `VaultWorkRunner`, guarding against `close()`.
    @discardableResult
    func receiveIncomingSKDMAsync(_ item: GroupIncoming, group: GroupSnapshot?) async throws -> [GroupMessage] {
        guard !closed else { throw CancellationError() }
        let snapshot = clockSnapshot()
        let blocked = blockedPeersProvider()
        let membership = self.membership
        let result = try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            let outcome = try worker.receiveIncomingSKDMOutcome(
                item, group: group, blockedSnapshot: blocked,
                nowMs: snapshot.nowMs, certNowMs: snapshot.certNowMs)
            let isBootstrapped = (try? membership.current(item.group_id)) != nil
            return (outcome: outcome, isBootstrapped: isBootstrapped)
        }
        guard !closed else { throw CancellationError() }
        onBootstrapStateChanged?(item.group_id, !result.isBootstrapped)
        if result.isBootstrapped {
            applyBootstrappedSKDM(
                groupID: item.group_id, senderID: item.sender_id,
                clearThrottle: result.outcome.senderThrottleShouldClear)
        } else if result.outcome.bootstrapRejectedStale {
            resetBootstrapThrottle(groupID: item.group_id)
        }
        for msg in result.outcome.messages where !msg.isNonTimelineEvent {
            onCommitted(msg)
        }
        return result.outcome.messages
    }

    /// Replays quarantined broadcasts off `@MainActor` through the serialized `VaultWorkRunner`,
    /// guarding against `close()` before firing `onCommitted`.
    @discardableResult
    func replayQuarantinedAsync(group: GroupSnapshot, senderID: UUID? = nil) async throws -> [GroupMessage] {
        guard !closed else { throw CancellationError() }
        let blocked = blockedPeersProvider()
        let currentNow = nowMs
        let recovered = try await runVaultWork { worker, isCurrent in
            guard isCurrent() else { throw CancellationError() }
            return try worker.replayQuarantined(
                group: group, senderID: senderID, blockedSnapshot: blocked, nowMs: currentNow)
        }
        guard !closed else { throw CancellationError() }
        for msg in recovered where !msg.isNonTimelineEvent {
            onCommitted(msg)
        }
        return recovered
    }
}
