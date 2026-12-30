import Foundation
import VipiCore

extension BroadcastsLocalStore {
    static let diegeticRitualFileName = "diegetic-ritual.json"

    public func diegeticRitualFileURL() -> URL {
        storeDirectoryURL.appendingPathComponent(Self.diegeticRitualFileName, isDirectory: false)
    }

    public func isDiegeticRitualLit(windowKey: String) -> Bool {
        diegeticRitualState.isLit(windowKey: windowKey)
    }

    public func hasBroadcastedDiegeticRitual(windowKey: String) -> Bool {
        diegeticRitualState.hasBroadcasted(windowKey: windowKey)
    }

    /// Toggles the local lit state immediately and persists atomically under `storeDirectoryURL`
    /// (backup-excluded, wiped on `AccountDeletion`). Duplicate E2EE broadcasts are strictly gated
    /// per time window via `shouldBroadcastE2ee`.
    @discardableResult
    public func toggleDiegeticRitual(windowKey: String) -> (isNowLit: Bool, shouldBroadcastE2ee: Bool) {
        var next = diegeticRitualState
        let result = next.toggle(windowKey: windowKey)
        diegeticRitualState = next
        persistDiegeticRitualState(next)
        return result
    }

    /// Allows retrying a failed outbound E2EE ritual broadcast within the same time window.
    public func rollbackDiegeticRitualBroadcastGate(windowKey: String) {
        var next = diegeticRitualState
        next.unmarkBroadcasted(windowKey: windowKey)
        diegeticRitualState = next
        persistDiegeticRitualState(next)
    }

    func loadDiegeticRitualStateFromDisk() -> DiegeticRitualPersistedState {
        let url = diegeticRitualFileURL()
        guard FileManager.default.fileExists(atPath: url.path),
            let data = try? Data(contentsOf: url),
            let decoded = try? JSONDecoder().decode(DiegeticRitualPersistedState.self, from: data)
        else {
            return DiegeticRitualPersistedState()
        }
        return decoded
    }

    private func persistDiegeticRitualState(_ state: DiegeticRitualPersistedState) {
        var dir = storeDirectoryURL
        let fm = FileManager.default
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        try? dir.setResourceValues(dirValues)

        let targetURL = diegeticRitualFileURL()
        if let data = try? JSONEncoder().encode(state) {
            try? data.write(to: targetURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            var fileURL = targetURL
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? fileURL.setResourceValues(values)
        }
    }
}
