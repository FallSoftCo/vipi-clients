import CoreGraphics
import Foundation
import os
import VipiCore
import XCTest
@testable import Vipi

// MARK: - Controlled Transport & StoreKit 2 Harness

@MainActor
private final class QuotaControlledTransport: ChatTransport {
    struct RecordedRequest: Sendable {
        let method: String
        let path: String
        let body: Data?
    }

    private(set) var recordedRequests: [RecordedRequest] = []
    private var entitlementsHandler: (() throws -> Data)?
    private var applePurchaseHandler: ((Data?) throws -> Data)?

    func setEntitlementsResponse(_ jsonObject: [String: Any]) {
        let data = try! JSONSerialization.data(withJSONObject: jsonObject)
        entitlementsHandler = { data }
    }

    func setEntitlementsError(_ error: Error) {
        entitlementsHandler = { throw error }
    }

    func setApplePurchaseResponse(_ jsonObject: [String: Any]) {
        let data = try! JSONSerialization.data(withJSONObject: jsonObject)
        applePurchaseHandler = { _ in data }
    }

    func setApplePurchaseError(_ error: Error) {
        applePurchaseHandler = { _ in throw error }
    }

    func request<T: Decodable>(
        _ method: String,
        _ path: String,
        body: Data?,
        device: DeviceCredential?,
        query: [String: String],
        as type: T.Type
    ) async throws -> T {
        _ = device
        _ = query
        recordedRequests.append(RecordedRequest(method: method, path: path, body: body))
        let handlerData: Data
        if method == "GET" && path == "/v1/entitlements", let handler = entitlementsHandler {
            handlerData = try handler()
        } else if method == "POST" && path == "/v1/purchases/apple", let handler = applePurchaseHandler {
            handlerData = try handler(body)
        } else {
            throw ServiceFailure(status: 404, code: "unmocked_route")
        }
        return try JSONDecoder().decode(T.self, from: handlerData)
    }
}

private final class QuotaControlledStoreKitDriver: ImmersionStoreKitDriver, @unchecked Sendable {
    private let lock = OSAllocatedUnfairLock(initialState: State())

    private struct State {
        var product: StoreKitProductSnapshot? = StoreKitProductSnapshot(
            productId: ImmersionQuotaPolicy.annualProductId,
            displayName: "Vipi Unlimited Immersion",
            displayPrice: "$36.00",
            monthlyEquivalentDisplayPrice: "$3.00",
            hasFreeTrial: false,
            fetchedAtMs: 1_750_000_000_000
        )
        var purchaseOutcome: StoreKitPurchaseOutcome = .cancelled
        var currentEntitlements: [StoreKitVerifiedTransaction] = []
        var capturedAppAccountTokens: [UUID] = []
        var syncCallCount = 0
        var fetchCallCount = 0
        var finishedTransactionIds: [String] = []
        var updateHandler: (@Sendable (StoreKitVerifiedTransaction) async -> Void)?
    }

    var capturedAppAccountTokens: [UUID] { lock.withLock { $0.capturedAppAccountTokens } }
    var syncCallCount: Int { lock.withLock { $0.syncCallCount } }
    var fetchCallCount: Int { lock.withLock { $0.fetchCallCount } }
    var finishedTransactionIds: [String] { lock.withLock { $0.finishedTransactionIds } }

    func setProduct(_ product: StoreKitProductSnapshot?) {
        lock.withLock { $0.product = product }
    }

    func setPurchaseOutcome(_ outcome: StoreKitPurchaseOutcome) {
        lock.withLock { $0.purchaseOutcome = outcome }
    }

    func setCurrentEntitlements(_ list: [StoreKitVerifiedTransaction]) {
        lock.withLock { $0.currentEntitlements = list }
    }

    func recordFinish(_ txId: String) {
        lock.withLock { $0.finishedTransactionIds.append(txId) }
    }

    func makeTransaction(
        id: String,
        productId: String = ImmersionQuotaPolicy.annualProductId,
        jws: String = "header.payload.signature-jws-verified-token",
        appAccountToken: UUID?,
        expiresAtMs: Int64,
        revokedAtMs: Int64? = nil,
        signatureVerified: Bool = true
    ) -> StoreKitVerifiedTransaction {
        StoreKitVerifiedTransaction(
            transactionId: id,
            productId: productId,
            jwsRepresentation: jws,
            appAccountToken: appAccountToken,
            expiresAtMs: expiresAtMs,
            revokedAtMs: revokedAtMs,
            signatureVerified: signatureVerified,
            finishAction: { [weak self] in
                self?.recordFinish(id)
            }
        )
    }

    func emitTransactionUpdate(_ tx: StoreKitVerifiedTransaction) async {
        let handler = lock.withLock { $0.updateHandler }
        await handler?(tx)
    }

    func fetchAnnualProduct() async throws -> StoreKitProductSnapshot? {
        lock.withLock { state in
            state.fetchCallCount += 1
            return state.product
        }
    }

    func purchaseAnnual(appAccountToken: UUID) async throws -> StoreKitPurchaseOutcome {
        lock.withLock { state in
            state.capturedAppAccountTokens.append(appAccountToken)
            return state.purchaseOutcome
        }
    }

    func syncAppStore() async throws {
        lock.withLock { $0.syncCallCount += 1 }
    }

    func currentEntitlementTransactions() async -> [StoreKitVerifiedTransaction] {
        lock.withLock { $0.currentEntitlements }
    }

    func observeTransactionUpdates(
        _ handler: @escaping @Sendable (StoreKitVerifiedTransaction) async -> Void
    ) -> Task<Void, Never> {
        lock.withLock { $0.updateHandler = handler }
        return Task {
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(60))
            }
        }
    }
}

private final class MutableQuotaClock: @unchecked Sendable {
    private let lock: OSAllocatedUnfairLock<Int64>
    init(_ initialMs: Int64) { self.lock = OSAllocatedUnfairLock(initialState: initialMs) }
    var nowMs: Int64 {
        get { lock.withLock { $0 } }
        set { lock.withLock { $0 = newValue } }
    }
}

// MARK: - Real Hardware & Integration Tests

@MainActor
final class ImmersionQuotaHardwareTests: XCTestCase {
    private var tempDirs: [URL] = []
    private var createdAccountIDs: [UUID] = []

    override func tearDown() async throws {
        ImmersionQuotaCoordinator.wipeAllActiveForErasure(trigger: .signOut)
        for account in createdAccountIDs {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            KeychainStore.delete(account: "messages-initializing-" + account.uuidString.lowercased())
            KeychainStore.delete(account: "notification-store-location-" + account.uuidString.lowercased())
        }
        createdAccountIDs.removeAll()
        for dir in tempDirs {
            try? FileManager.default.removeItem(at: dir)
        }
        tempDirs.removeAll()
        try await super.tearDown()
    }

    private func makeVault(account: UUID = UUID()) throws -> MessageVault {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-quota-hw-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        tempDirs.append(dir)
        createdAccountIDs.append(account)
        return try MessageVault(account: account, directory: dir)
    }

    private func makeSolidCGImage(width: Int = 640, height: Int = 480) -> CGImage {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue
        let ctx = CGContext(
            data: nil,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: width * 4,
            space: colorSpace,
            bitmapInfo: bitmapInfo
        )!
        ctx.setFillColor(red: 0.95, green: 0.95, blue: 0.95, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
        return ctx.makeImage()!
    }

    private func waitUntil(
        timeoutMs: Int64 = 3_000,
        condition: @MainActor () -> Bool
    ) async -> Bool {
        let stepMs: Int64 = 15
        var elapsed: Int64 = 0
        while elapsed <= timeoutMs {
            if condition() { return true }
            try? await Task.sleep(for: .milliseconds(stepMs))
            elapsed += stepMs
        }
        return condition()
    }

    private func makeImmersion(
        vault: MessageVault,
        coordinator: ImmersionQuotaCoordinator,
        mode: ImmersionMode = .fullMessages,
        installedPairs: Set<TranslationPair> = [TranslationPair(source: "en", target: "es")],
        failNext: (@Sendable () -> Bool)? = nil
    ) async -> ConversationImmersion {
        let immersion = ConversationImmersion(
            modelStatus: { pair in
                installedPairs.contains(pair) ? .installed : .downloadable
            },
            identify: { text in
                text.lowercased().contains("hola") ? "es" : "en"
            },
            nativeTranslation: { text, pair in
                if failNext?() == true {
                    throw ConversationImmersion.ProviderError.unavailable
                }
                return "[\(pair.target)] \(text)"
            }
        )
        immersion.attachCache(vault)
        immersion.attachQuotaCoordinator(coordinator)
        await immersion.configure(pair: TranslationPair(source: "en", target: "es"), mode: mode)
        await immersion.refreshAvailability()
        return immersion
    }

    // MARK: 1. Rolling-24h Vault Persistence & Monotonic ServerClock Rollback Guard

    func testVaultPersistenceRoundTripAndMonotonicServerClockRollbackDefense() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_000_000_000
        let clock = MutableQuotaClock(baseMs)
        let transport = QuotaControlledTransport()
        let driver = QuotaControlledStoreKitDriver()
        let serverClock = ServerClock()

        let coordinator = ImmersionQuotaCoordinator(
            storeKit: driver,
            serverClock: serverClock,
            nowProvider: { clock.nowMs }
        )
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)

        // 40 messages at T0, 60 messages at T0 + 90 min (100/100 full)
        for idx in 0..<40 {
            let decision = coordinator.commitSuccessfulImmersion(
                event: .newChatMessageImmersion,
                itemId: "msg-early-\(idx)"
            )
            XCTAssertEqual(decision.chargedUnits, 1)
        }
        clock.nowMs = baseMs + 90 * 60 * 1_000
        for idx in 0..<60 {
            let decision = coordinator.commitSuccessfulImmersion(
                event: .newChatMessageImmersion,
                itemId: "msg-late-\(idx)"
            )
            XCTAssertEqual(decision.chargedUnits, 1)
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)

        // Re-hydrate from encrypted MessageVault into a fresh coordinator
        let serverTimeMs = baseMs + 2 * 3_600_000
        transport.setEntitlementsResponse([
            "base": ["active": true, "access_source": "free"],
            "server_now_ms": serverTimeMs,
            "app_account_token": account.uuidString.lowercased()
        ])
        await coordinator.refreshEntitlements()
        coordinator.closeSession()

        let reloaded = ImmersionQuotaCoordinator(
            storeKit: driver,
            serverClock: serverClock,
            nowProvider: { clock.nowMs }
        )
        reloaded.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)
        XCTAssertEqual(reloaded.normalizedUsedCount, 100)
        XCTAssertEqual(reloaded.ringState.lastObservedServerMs, serverTimeMs)

        // Roll device clock backward (-1h, -48h, and 1970): rollback guard must keep all 100 entries active
        for rolledBackMs: Int64 in [serverTimeMs - 3_600_000, serverTimeMs - 48 * 3_600_000, 0] {
            clock.nowMs = rolledBackMs
            XCTAssertTrue(reloaded.effectiveClock.rollbackClamped)
            XCTAssertEqual(reloaded.normalizedUsedCount, 100)
            let paused = reloaded.preCheckBeforeTranslation(
                event: .newChatMessageImmersion,
                itemId: "msg-rollback-101"
            )
            XCTAssertEqual(paused.outcome, .silentPause)
            XCTAssertTrue(paused.rollbackClamped)
        }

        // Smooth rolling 24h expiry: T0 + 23h 59m 59.999s still 100; exact T0 + 24h frees 40 oldest slots
        clock.nowMs = baseMs + ImmersionQuotaPolicy.rollingWindowMs - 1
        XCTAssertEqual(reloaded.normalizedUsedCount, 100)

        clock.nowMs = baseMs + ImmersionQuotaPolicy.rollingWindowMs
        XCTAssertEqual(reloaded.normalizedUsedCount, 60)

        clock.nowMs = baseMs + 90 * 60 * 1_000 + ImmersionQuotaPolicy.rollingWindowMs
        XCTAssertEqual(reloaded.normalizedUsedCount, 0)
        reloaded.closeSession()
        try vault.close()
    }

    // MARK: 2. .vipihistory Backup Exclusion & Zero Charge on Imported History

    func testHistoryBackupStrictlyExcludesAllQuotaAndTrendVaultKeysAndImportChargesZero() async throws {
        let account = UUID()
        let peer = UUID()
        let messageID = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_100_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()

        // Seed real chat history + contact + 85 quota entries + 14 trend aggregates in encrypted vault
        try vault.writeTransaction {
            let contact = ChatProfile(id: peer, username: "maya", display_name: "Maya")
            try vault.put("contact", peer.uuidString.lowercased(), JSONEncoder().encode(contact))
            let stored = StoredChat(
                envelope: ChatEnvelope(
                    id: messageID,
                    sender: peer,
                    recipient: account,
                    createdAt: baseMs,
                    type: 4,
                    ciphertext: Data()
                ),
                text: "Good morning from London",
                state: "delivered"
            )
            try vault.put("incoming", messageID.uuidString.lowercased(), JSONEncoder().encode(stored))
            try ConversationHistory.record(
                vault, kind: "incoming", id: messageID, peer: peer, createdAt: baseMs)
        }

        let coordinator = ImmersionQuotaCoordinator(
            storeKit: driver,
            nowProvider: { clock.nowMs }
        )
        coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
        for idx in 0..<85 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "q-\(idx)")
        }
        coordinator.replaceDailyAggregatesForTesting(
            (0..<14).map { offset in
                DailyImmersionAggregate(
                    dayIndex: (baseMs / ImmersionQuotaPolicy.rollingWindowMs) - Int64(offset),
                    immersedCount: 25,
                    audioTapCount: 4,
                    holdRevealCount: 2,
                    scriptOrDepthToggleCount: 2,
                    ocrOrBrowserCount: 1,
                    distinctSurfaceCount: 2
                )
            }
        )
        XCTAssertTrue(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: vault))

        // Verify exclusion helper matches every canonical local-only kind & key
        for kind in ImmersionQuotaPolicy.localOnlyVaultKinds {
            XCTAssertTrue(HistoryBackupStore.isExcludedLocalOnlyVaultRecord(kind: kind, key: "any-key"))
        }
        for key in ImmersionQuotaPolicy.localOnlyVaultKeys {
            XCTAssertTrue(HistoryBackupStore.isExcludedLocalOnlyVaultRecord(kind: "local", key: key))
            XCTAssertTrue(ImmersionQuotaVaultStore.isExcludedFromHistoryBackup(kind: "immersion-quota", key: key))
        }

        // Export real encrypted .vipihistory file
        let backupURL = tempDirs.last!.appendingPathComponent("phase0-export.vipihistory")
        let password = "correct-horse-battery-staple"
        try HistoryBackupStore.export(vault: vault, password: password, to: backupURL)

        var exportedMessages = 0
        let summary = try HistoryBackupCodec.inspect(url: backupURL, password: password, account: account) { record in
            if case .message(let msg) = record {
                exportedMessages += 1
                XCTAssertEqual(msg.id, messageID)
                XCTAssertFalse(msg.text.contains("immersion-quota"))
            }
        }
        XCTAssertEqual(exportedMessages, 1)
        XCTAssertEqual(summary.messages, 1)

        // Import into a clean second vault for the same account: zero quota/trend records appear
        let restoredDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-quota-restore-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: restoredDir, withIntermediateDirectories: true)
        tempDirs.append(restoredDir)
        let restoredVault = try MessageVault(account: account, directory: restoredDir)
        let merged = try HistoryBackupStore.merge(
            vault: restoredVault, staged: backupURL, password: password, verified: summary)
        XCTAssertEqual(merged.added, 1)
        XCTAssertFalse(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: restoredVault))

        // Translating the imported history message must charge 0 quota units
        let restoredCoord = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        restoredCoord.bind(vault: restoredVault, accountID: account, transport: nil, startStoreKit: false)
        let immersion = await makeImmersion(vault: restoredVault, coordinator: restoredCoord)
        let importedIdentity = immersion.identity(
            messageID: messageID.uuidString, text: "Good morning from London")
        let translated = await immersion.translatedMessage(for: importedIdentity)
        XCTAssertNotNil(translated)
        XCTAssertEqual(restoredCoord.normalizedUsedCount, 0)

        immersion.close()
        coordinator.closeSession()
        restoredCoord.closeSession()
        try vault.close()
        try restoredVault.close()
    }

    // MARK: 3. Atomic AccountDeletion / Sign-Out / Device Replacement Wipe

    func testAccountDeletionSignOutAndDeviceReplacementAtomicallyWipeAllQuotaState() async throws {
        let baseMs: Int64 = 1_760_200_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()

        for trigger in [QuotaErasureTrigger.accountDeletion, .signOut, .deviceReplacement] {
            let account = UUID()
            let vault = try makeVault(account: account)
            let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
            coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
            for idx in 0..<25 {
                _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "w-\(idx)")
            }
            _ = coordinator.respondToTrendPrompt(.notNow)
            XCTAssertTrue(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: vault))

            let wiped = coordinator.wipeForErasure(trigger: trigger, vault: vault)
            XCTAssertEqual(wiped.trigger, trigger)
            XCTAssertEqual(wiped.wipedVaultKeys, ImmersionQuotaPolicy.localOnlyVaultKeys.sorted())
            XCTAssertFalse(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: vault))
            XCTAssertEqual(coordinator.normalizedUsedCount, 0)
            XCTAssertTrue(coordinator.dailyAggregates.isEmpty)
            XCTAssertEqual(coordinator.trendBackoff, TrendBackoffState())
            XCTAssertEqual(coordinator.entitlementCache, EntitlementCacheRecord())

            let reloaded = ImmersionQuotaVaultStore.load(from: vault)
            XCTAssertTrue(reloaded.persistentState.ringState.entries.isEmpty)
            XCTAssertEqual(reloaded.entitlementCache.backendTier, .free)
            coordinator.closeSession()
            try vault.close()
        }

        // Verify AccountDeletion.eraseLocal also clears active in-memory coordinator cleanly
        let savedDefaultsKeys = [
            "onboardingStep", "knownLanguage", "targetLanguage", "immersionMode", "guestMode",
            "full-message-gestures-v1-seen", "voiceNoteCaptionsEnabled", "invitationUsername",
            "pendingNotificationPreviews", NativePronunciationStore.offlineOnlyDefaultsKey,
            AuthenticationManager.ephemeralNextSignInKey
        ]
        let savedDefaults: [(String, Any?)] = savedDefaultsKeys.map {
            ($0, UserDefaults.standard.object(forKey: $0))
        }
        let savedPendingLink = try? KeychainStore.read(account: "pending-identity-link")
        defer {
            if let savedPendingLink {
                try? KeychainStore.save(savedPendingLink, account: "pending-identity-link")
            }
            for (key, value) in savedDefaults {
                if let value {
                    UserDefaults.standard.set(value, forKey: key)
                } else {
                    UserDefaults.standard.removeObject(forKey: key)
                }
            }
        }
        // Verify real ChatSession sign-out wipe (wipeImmersionQuotaForSignOut -> close) clears BOTH vault & memory
        let signOutAccount = UUID()
        let signOutVault = try makeVault(account: signOutAccount)
        let signOutTransport = QuotaControlledTransport()
        let signOutCoord = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        signOutCoord.bind(
            vault: signOutVault,
            accountID: signOutAccount,
            transport: signOutTransport,
            startStoreKit: false
        )
        for idx in 0..<12 {
            _ = signOutCoord.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "so-\(idx)")
        }
        XCTAssertTrue(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: signOutVault))
        let signOutProfile = ChatProfile(id: signOutAccount, username: "maya_so", display_name: "Maya")
        let signOutSession = ChatSession(
            qualificationAPI: signOutTransport,
            userID: "user_signout_wipe_test",
            ready: true,
            profile: signOutProfile,
            vault: signOutVault
        )
        signOutSession.immersionQuota = signOutCoord
        signOutSession.wipeImmersionQuotaForSignOut()
        XCTAssertFalse(ImmersionQuotaVaultStore.hasAnyPersistedQuotaRecords(in: signOutVault))
        try signOutSession.close()
        XCTAssertEqual(signOutCoord.normalizedUsedCount, 0)
        XCTAssertTrue(signOutCoord.dailyAggregates.isEmpty)

        // Verify AccountDeletion.eraseLocal also clears coordinator cleanly even after closeChat()
        let activeAccount = UUID()
        let activeVault = try makeVault(account: activeAccount)
        let activeCoord = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        activeCoord.bind(vault: activeVault, accountID: activeAccount, transport: nil, startStoreKit: false)
        _ = activeCoord.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "active-before-delete")
        XCTAssertEqual(activeCoord.normalizedUsedCount, 1)
        activeCoord.closeSession()
        XCTAssertEqual(activeCoord.normalizedUsedCount, 0)
        try activeVault.close()

        let record = DeletionRecord(
            account: activeAccount,
            userID: "user_delete_test",
            secret: String(repeating: "a", count: 43),
            createdAt: Date(),
            phase: .requested
        )
        try await AccountDeletion.eraseLocal(record)
        XCTAssertEqual(activeCoord.normalizedUsedCount, 0)
        XCTAssertNil(ImmersionQuotaCoordinator.active)
    }

    // MARK: 4. Exact Counting Matrix, Zero Double-Counting & LiveComposerLens Exemption

    func testExactChatCountingMatrixZeroDoubleCountExemptionsAndLiveComposerLens() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_300_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let shouldFail = OSAllocatedUnfairLock(initialState: false)

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
        let immersion = await makeImmersion(
            vault: vault,
            coordinator: coordinator,
            mode: .fullMessages,
            failNext: { shouldFail.withLock { $0 } }
        )

        // 1:1 chat message (+1) + Groups v2 message (+1)
        let dmID = immersion.identity(messageID: "dm-1", text: "Hello friend")
        let groupID = immersion.identity(messageID: "group-42/msg-1", text: "See you tonight")
        let dmRes = await immersion.translatedMessage(for: dmID)
        let groupRes = await immersion.translatedMessage(for: groupID)
        XCTAssertNotNil(dmRes)
        XCTAssertNotNil(groupRes)
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)

        // Re-render of already-counted IDs -> 0 extra charge
        _ = await immersion.translatedMessage(for: dmID)
        _ = await immersion.translatedMessage(for: groupID)
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)

        // Already-in-target-language message -> 0 charge
        let targetID = immersion.identity(messageID: "dm-target", text: "Hola amigo")
        let targetRes = await immersion.translatedMessage(for: targetID)
        XCTAssertNotNil(targetRes)
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)

        // Translation failure -> 0 charge
        shouldFail.withLock { $0 = true }
        let failID = immersion.identity(messageID: "dm-fail", text: "This fails once")
        let failRes = await immersion.translatedMessage(for: failID)
        XCTAssertNil(failRes)
        XCTAssertEqual(immersion.phase(for: failID), .failed)
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)
        shouldFail.withLock { $0 = false }

        // LiveComposerLens read-only draft preview -> strictly exempt (0 charge)
        for idx in 0..<5 {
            let preview = await immersion.translateDraftReadOnly(
                "Draft text \(idx)", seedMessageID: "draft-seed-\(idx)")
            XCTAssertNotNil(preview)
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)

        // Exempt gestures & Grammar 0x->2x -> 0 quota charge, gesture depth recorded
        for exempt: ImmersionInteractionEvent in [
            .audioPlaybackTap, .pronunciationTap, .holdToRevealNative,
            .scriptRomanizationToggle, .grammarZoomExistingOrResting, .cannedMePromptOrReceipt
        ] {
            let dec = coordinator.recordExemptInteraction(exempt)
            XCTAssertEqual(dec.chargedUnits, 0)
            XCTAssertEqual(dec.outcome, .allowFreeExempt)
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)
        XCTAssertEqual(coordinator.dailyAggregates.last?.audioTapCount, 2)
        XCTAssertEqual(coordinator.dailyAggregates.last?.holdRevealCount, 1)
        XCTAssertEqual(coordinator.dailyAggregates.last?.scriptOrDepthToggleCount, 1)

        // Flush cache writes, advance 25h so dm-1 expires from ring, then toggle Deep -> Shallow on dm-1:
        // must remain 0 charge (existing message toggle exemption)!
        await immersion.flushPendingCacheWrites()
        clock.nowMs = baseMs + 25 * 3_600_000
        XCTAssertEqual(coordinator.normalizedUsedCount, 0)
        await immersion.configure(pair: TranslationPair(source: "en", target: "es"), mode: .incremental)
        await immersion.refreshAvailability()
        let dmShallowID = immersion.identity(messageID: "dm-1", text: "Hello friend")
        let dmShallowRes = await immersion.translatedMessage(for: dmShallowID)
        XCTAssertNotNil(dmShallowRes)
        XCTAssertEqual(coordinator.normalizedUsedCount, 0)

        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 5. Silent Hard Pause at 101+, Missing-Model Honesty & Reopened Slot Tap

    func testSilentHardPauseAt101HonestMissingModelVsPauseAndExplicitReopenedSlotTap() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_400_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
        await coordinator.prefetchAnnualProduct()

        // Fill exactly 100/100 (1 oldest at baseMs, 99 at baseMs + 1h)
        _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "seed-0")
        clock.nowMs = baseMs + 3_600_000
        for idx in 1..<100 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "seed-\(idx)")
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)
        XCTAssertFalse(ImmersionQuotaPolicy.showVisibleMeter)

        // Missing-model honesty at 100/100: undownloaded en->ja must report .needsDownload, NOT .quotaPaused
        let missingImmersion = await makeImmersion(
            vault: vault,
            coordinator: coordinator,
            installedPairs: [TranslationPair(source: "en", target: "es")]
        )
        await missingImmersion.configure(pair: TranslationPair(source: "en", target: "ja"), mode: .fullMessages)
        let missingID = missingImmersion.identity(messageID: "msg-101-ja", text: "Need Japanese pack")
        let missingRes = await missingImmersion.translatedMessage(for: missingID)
        XCTAssertNil(missingRes)
        XCTAssertEqual(missingImmersion.phase(for: missingID), .needsDownload)
        XCTAssertFalse(coordinator.checkoutPresented)
        missingImmersion.close()

        // Silent pause at 101+ on installed en->es pair: zero immediate popup, zero fake failure
        let immersion = await makeImmersion(vault: vault, coordinator: coordinator)
        let id101 = immersion.identity(messageID: "msg-101", text: "One hundred and one")
        let id102 = immersion.identity(messageID: "msg-102", text: "One hundred and two")
        let paused101 = await immersion.translatedMessage(for: id101)
        let paused102 = await immersion.translatedMessage(for: id102)
        XCTAssertNil(paused101)
        XCTAssertNil(paused102)
        XCTAssertEqual(immersion.phase(for: id101), .quotaPaused)
        XCTAssertEqual(immersion.phase(for: id102), .quotaPaused)
        XCTAssertFalse(coordinator.checkoutPresented)
        XCTAssertFalse(coordinator.showsSubtlePausedGlyph)

        // LiveComposerLens preview still works free at 100/100
        let lensAtCap = await immersion.translateDraftReadOnly("Still free while typing", seedMessageID: "lens-cap")
        XCTAssertNotNil(lensAtCap)

        // Explicit tap on paused bubble opens pre-fetched checkout (<30s contract valid)
        immersion.handleExplicitPausedTap(id101)
        XCTAssertTrue(coordinator.checkoutPresented)
        let validation = ImmersionQuotaCore.validateCheckoutSheet(coordinator.checkoutValidationCandidate())
        XCTAssertTrue(validation.valid, "Checkout validation failed: \(validation.rejectedReason ?? "")")

        // Dismiss with "Not now" -> suppresses repeat popups in this pause wave & enables subtle glyph
        coordinator.dismissCheckout()
        XCTAssertFalse(coordinator.checkoutPresented)
        XCTAssertTrue(coordinator.showsSubtlePausedGlyph)

        immersion.handleExplicitPausedTap(id102, bypassSuppression: false)
        XCTAssertFalse(coordinator.checkoutPresented)

        // Tapping subtle paused glyph (bypassSuppression: true) opens checkout on user demand
        immersion.handleExplicitPausedTap(id102, bypassSuppression: true)
        XCTAssertTrue(coordinator.checkoutPresented)
        coordinator.dismissCheckout()

        // Advance clock so seed-0 expires (used drops 100 -> 99): background render does NOT burn reopened slot
        clock.nowMs = baseMs + ImmersionQuotaPolicy.rollingWindowMs
        XCTAssertEqual(coordinator.normalizedUsedCount, 99)
        let reopenedBg102 = await immersion.translatedMessage(for: id102)
        XCTAssertNil(reopenedBg102)
        XCTAssertEqual(coordinator.normalizedUsedCount, 99)
        XCTAssertEqual(immersion.phase(for: id102), .quotaPaused)

        // Explicit user tap on msg-102 consumes reopened slot cleanly and immerses msg-102
        immersion.handleExplicitPausedTap(id102)
        let reopenedDone = await waitUntil { immersion.translation(for: id102) != nil }
        XCTAssertTrue(reopenedDone)
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)
        XCTAssertNotNil(immersion.translation(for: id102))

        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 6. Photo Vision OCR (1/photo, Pause & Unlock Drain)

    func testPhotoVisionOcrCountsOnePerPhotoPausesHonestlyAndDrainsOnUnlock() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_500_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let transport = QuotaControlledTransport()
        transport.setApplePurchaseResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 365 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs
        ])

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)
        let immersion = await makeImmersion(vault: vault, coordinator: coordinator)
        let speech = SpeechPlayback()
        let image = makeSolidCGImage()

        let makeSnap: @Sendable (String) -> PhotoTextOcrSnapshot = { _ in
            let blocks = (0..<3).map { idx in
                let quad = OcrQuad.fromAxisAligned(
                    x1: 100,
                    y1: Double(100 + idx * 120),
                    x2: 600,
                    y2: Double(170 + idx * 120)
                )
                return MergedOcrBlock(
                    id: "blk-\(idx)",
                    text: "Menu item \(idx)",
                    role: .content,
                    lineCount: 1,
                    confidence: 0.95,
                    quad: quad,
                    bounds: quad.axisAlignedBounds,
                    averageLineHeightNorm: 60
                )
            }
            return PhotoTextOcrSnapshot(
                lines: [],
                mergedBlocks: blocks,
                backgroundStatsByBlockID: [:],
                recognitionLanguages: ["en-US", "es-ES"]
            )
        }

        // Photo 1 with 3 OCR text blocks must charge exactly +1 (1/photo)
        let controller1 = PhotoTextOverlayController(
            attachmentID: "photo-menu-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { ["en-US", "es-ES"] },
            ocrRunner: { _, id, _, _ in makeSnap(id) }
        )
        controller1.activate(image: image, viewportImageHeightPx: 800)
        let photo1Done = await waitUntil { controller1.translatedCount == 3 && !controller1.isTranslating }
        XCTAssertTrue(photo1Done)
        XCTAssertEqual(controller1.translatedCount, 3)
        XCTAssertEqual(coordinator.normalizedUsedCount, 1)

        // Toggle reading / hold-to-reveal / re-open same photo charges 0 additional units
        controller1.setRevealingBlock("blk-0", active: true)
        controller1.toggleReading(for: "blk-0")
        controller1.deactivate()
        controller1.activate(image: image, viewportImageHeightPx: 800)
        XCTAssertEqual(coordinator.normalizedUsedCount, 1)
        controller1.teardown()

        // Fill remaining 99 slots -> 100/100
        for idx in 0..<99 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "fill-\(idx)")
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)

        // New photo on undownloaded offline pack at 100/100 shows honest missing-model copy, NOT quota pause
        let missingPhotoImmersion = await makeImmersion(
            vault: vault,
            coordinator: coordinator,
            installedPairs: [TranslationPair(source: "en", target: "es")]
        )
        let missingPhotoController = PhotoTextOverlayController(
            attachmentID: "photo-missing-pack",
            immersion: missingPhotoImmersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "ja",
            supportedVisionLanguagesProvider: { ["en-US", "ja-JP"] },
            ocrRunner: { _, id, _, _ in makeSnap(id) }
        )
        missingPhotoController.activate(image: image, viewportImageHeightPx: 800)
        let missingNoticeReady = await waitUntil {
            missingPhotoController.calmNotice != nil && !missingPhotoController.isTranslating
        }
        XCTAssertTrue(missingNoticeReady)
        XCTAssertFalse(missingPhotoController.isQuotaPaused)
        XCTAssertNotNil(missingPhotoController.calmNotice)
        XCTAssertFalse(coordinator.checkoutPresented)
        missingPhotoController.teardown()
        missingPhotoImmersion.close()

        // Dense menu photo (presentationMode == .sheet, 8 dense blocks) at 100/100 pauses cleanly,
        // does NOT set isSheetPresented (preventing UIKit dual-sheet collision), and opens checkout on .photoViewer
        let makeDenseSheetSnap: @Sendable (String) -> PhotoTextOcrSnapshot = { _ in
            let blocks = (0..<8).map { idx in
                let quad = OcrQuad.fromAxisAligned(
                    x1: 60,
                    y1: Double(40 + idx * 105),
                    x2: 920,
                    y2: Double(125 + idx * 105)
                )
                return MergedOcrBlock(
                    id: "dense-\(idx)",
                    text: "Menu description item number \(idx) with fresh seasonal ingredients",
                    role: .content,
                    lineCount: 2,
                    confidence: 0.96,
                    quad: quad,
                    bounds: quad.axisAlignedBounds,
                    averageLineHeightNorm: 42
                )
            }
            return PhotoTextOcrSnapshot(
                lines: [],
                mergedBlocks: blocks,
                backgroundStatsByBlockID: [:],
                recognitionLanguages: ["en-US", "es-ES"]
            )
        }
        let controller101 = PhotoTextOverlayController(
            attachmentID: "photo-menu-101",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { ["en-US", "es-ES"] },
            ocrRunner: { _, id, _, _ in makeDenseSheetSnap(id) }
        )
        controller101.activate(image: image, viewportImageHeightPx: 800)
        let paused101Ready = await waitUntil { controller101.isQuotaPaused }
        XCTAssertTrue(paused101Ready)
        XCTAssertTrue(controller101.isQuotaPaused)
        XCTAssertFalse(controller101.isSheetPresented, "Must not present translated-text sheet while quota-paused")
        XCTAssertEqual(controller101.translatedCount, 0)
        XCTAssertNil(controller101.calmNotice)
        XCTAssertTrue(coordinator.checkoutPresented)
        XCTAssertEqual(coordinator.checkoutHostTarget, .photoViewer)

        // Complete purchase -> unlocks & immediately translates the open paused photo
        let tx = driver.makeTransaction(
            id: "tx-photo-unlock",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        driver.setPurchaseOutcome(.verified(tx))
        let purchased = await coordinator.purchaseAnnual()
        XCTAssertTrue(purchased)
        let unlockedPhotoDone = await waitUntil {
            !controller101.isQuotaPaused && controller101.translatedCount == 8
        }
        XCTAssertTrue(unlockedPhotoDone)
        XCTAssertFalse(controller101.isQuotaPaused)
        XCTAssertEqual(controller101.translatedCount, 8)

        controller101.teardown()
        speech.close()
        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 7. Immersion Browser (1/page, Mode Dedupe & Unlock Drain)

    func testImmersionBrowserCountsOnePerPageDedupesModesAndDrainsOnUnlock() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_600_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let transport = QuotaControlledTransport()
        transport.setApplePurchaseResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 365 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs
        ])

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)
        let immersion = await makeImmersion(vault: vault, coordinator: coordinator)
        let speech = SpeechPlayback()

        let url1 = URL(string: "https://example.com/articles/coffee")!
        let browser = ImmersionBrowserModel(
            initialURL: url1,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental
        )

        // Two Shallow batches on same URL -> strictly +1 total (1/page)
        let seg1 = await browser.translateShallowBatch(segments: [
            BrowserSegment(id: "s1", text: "Fresh coffee every morning")
        ])
        let seg2 = await browser.translateShallowBatch(segments: [
            BrowserSegment(id: "s2", text: "Warm bread on the table")
        ])
        XCTAssertFalse(seg1.isEmpty)
        XCTAssertFalse(seg2.isEmpty)
        XCTAssertEqual(coordinator.normalizedUsedCount, 1)
        // Verify no plaintext URL is stored in ring buffer
        XCTAssertFalse(coordinator.ringState.entries.first?.itemId.contains("example.com") == true)
        XCTAssertTrue(coordinator.ringState.entries.first?.itemId.hasPrefix("browser:") == true)

        // Switching to Reader mode on the same page (even with #fragment) charges 0 extra
        browser.currentURL = URL(string: "https://example.com/articles/coffee#comments")!
        let article1 = BrowserReaderArticle(
            requestId: "req-1",
            title: "Morning Coffee",
            byline: "",
            siteName: "Example",
            url: url1.absoluteString,
            isReaderable: true,
            paragraphs: [BrowserReaderParagraph(id: "p1", kind: .paragraph, text: "Fresh coffee every morning.")]
        )
        browser.mode = .reader
        browser.readerArticle = article1
        browser.startReaderTranslation(for: article1)
        let reader1Done = await waitUntil { browser.readerParagraphTranslations["p1"] != nil }
        XCTAssertTrue(reader1Done)
        XCTAssertEqual(coordinator.normalizedUsedCount, 1)
        XCTAssertNotNil(browser.readerParagraphTranslations["p1"])

        // Fill remaining 99 slots -> 100/100
        for idx in 0..<99 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "b-fill-\(idx)")
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)

        // Missing offline pack in Immersion Browser at 100/100 sets modelNotReady honestly, NOT quota pause
        let missingBrowserImmersion = await makeImmersion(
            vault: vault,
            coordinator: coordinator,
            installedPairs: [TranslationPair(source: "en", target: "es")]
        )
        let missingBrowser = ImmersionBrowserModel(
            initialURL: URL(string: "https://example.com/ja-missing")!,
            immersion: missingBrowserImmersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "ja",
            initialMode: .incremental
        )
        _ = await missingBrowser.translateShallowBatch(segments: [
            BrowserSegment(id: "m1", text: "Missing Japanese pack")
        ])
        XCTAssertTrue(missingBrowser.modelNotReady)
        XCTAssertFalse(missingBrowser.isQuotaPaused)
        XCTAssertFalse(coordinator.checkoutPresented)
        missingBrowser.teardown()
        missingBrowserImmersion.close()

        // Navigating to a new page at 100/100 pauses cleanly and opens checkout on .browser host
        browser.handleNavigationStarted()
        browser.currentURL = URL(string: "https://example.com/articles/page-101")!
        let article101 = BrowserReaderArticle(
            requestId: "req-101",
            title: "Page One Hundred One",
            byline: "",
            siteName: "Example",
            url: "https://example.com/articles/page-101",
            isReaderable: true,
            paragraphs: [BrowserReaderParagraph(id: "p101", kind: .paragraph, text: "New article content here.")]
        )
        browser.mode = .reader
        browser.readerArticle = article101
        browser.startReaderTranslation(for: article101)
        let browserPausedReady = await waitUntil { browser.isQuotaPaused }
        XCTAssertTrue(browserPausedReady)
        XCTAssertTrue(browser.isQuotaPaused)
        XCTAssertNil(browser.readerParagraphTranslations["p101"])
        XCTAssertTrue(coordinator.checkoutPresented)
        XCTAssertEqual(coordinator.checkoutHostTarget, .browser)

        // Unlock -> immediately resumes Reader translation for page 101
        let tx = driver.makeTransaction(
            id: "tx-browser-unlock",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        driver.setPurchaseOutcome(.verified(tx))
        let purchased = await coordinator.purchaseAnnual()
        XCTAssertTrue(purchased)
        let reader101Done = await waitUntil { browser.readerParagraphTranslations["p101"] != nil }
        XCTAssertTrue(reader101Done)
        XCTAssertFalse(browser.isQuotaPaused)
        XCTAssertNotNil(browser.readerParagraphTranslations["p101"])

        browser.teardown()
        speech.close()
        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 8. StoreKit 2 Purchase, Instant Backlog Drain, Outage Grace & Finish Semantics

    func testStoreKit2PurchaseInstantUnlockBacklogDrainAndServerFinishSemantics() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_700_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let transport = QuotaControlledTransport()

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)
        let immersion = await makeImmersion(vault: vault, coordinator: coordinator)

        for idx in 0..<100 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "s-\(idx)")
        }

        let id101 = immersion.identity(messageID: "paused-101", text: "First paused")
        let id102 = immersion.identity(messageID: "paused-102", text: "Second paused")
        let id103 = immersion.identity(messageID: "paused-103", text: "Third paused")
        immersion.retainVisible(id101)
        immersion.retainVisible(id103)
        let p101 = await immersion.translatedMessage(for: id101)
        let p102 = await immersion.translatedMessage(for: id102)
        let p103 = await immersion.translatedMessage(for: id103)
        XCTAssertNil(p101)
        XCTAssertNil(p102)
        XCTAssertNil(p103)

        // Tap paused-103 -> becomes lastTappedPausedItemId
        immersion.handleExplicitPausedTap(id103)
        XCTAssertTrue(coordinator.checkoutPresented)

        // Fail-closed: unverified JWS must neither unlock nor finish
        driver.setPurchaseOutcome(.unverified(productId: ImmersionQuotaPolicy.annualProductId))
        let unverifiedOk = await coordinator.purchaseAnnual(visiblePausedItemIds: immersion.visiblePausedMessageIDs())
        XCTAssertFalse(unverifiedOk)
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertTrue(driver.finishedTransactionIds.isEmpty)

        // Fail-closed: wrong appAccountToken must neither unlock nor finish
        let wrongAccountTx = driver.makeTransaction(
            id: "tx-wrong-acct",
            appAccountToken: UUID(),
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        driver.setPurchaseOutcome(.verified(wrongAccountTx))
        let wrongAccountOk = await coordinator.purchaseAnnual(visiblePausedItemIds: immersion.visiblePausedMessageIDs())
        XCTAssertFalse(wrongAccountOk)
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertTrue(driver.finishedTransactionIds.isEmpty)

        // Fail-closed: unsupported consumable product must neither unlock nor finish
        let consumableTx = driver.makeTransaction(
            id: "tx-consumable",
            productId: "vipi.verified_human",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        driver.setPurchaseOutcome(.verified(consumableTx))
        let consumableOk = await coordinator.purchaseAnnual(visiblePausedItemIds: immersion.visiblePausedMessageIDs())
        XCTAssertFalse(consumableOk)
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertTrue(driver.finishedTransactionIds.isEmpty)

        // Transient backend 503 outage during verified StoreKit 2 purchase:
        // unlocks immediately via local verified JWS, drains paused-103 first, does NOT finish yet!
        transport.setApplePurchaseError(ServiceFailure(status: 503, code: "purchase_verification_unavailable"))
        let validTx = driver.makeTransaction(
            id: "tx-annual-1",
            jws: "signed.jws.annual.token.1",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        driver.setPurchaseOutcome(.verified(validTx))
        let unlockedOffline = await coordinator.purchaseAnnual(
            visiblePausedItemIds: immersion.visiblePausedMessageIDs()
        )
        XCTAssertTrue(unlockedOffline)
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.resolvedSource, "offline_signed_jws")
        XCTAssertEqual(driver.capturedAppAccountTokens.last, account)
        XCTAssertTrue(driver.finishedTransactionIds.isEmpty, "Must not finish before server sync confirms")
        XCTAssertEqual(coordinator.lastDrainedItemIds.first, "paused-103")
        XCTAssertTrue(coordinator.lastDrainedItemIds.contains("paused-101"))
        XCTAssertTrue(coordinator.lastDrainedItemIds.contains("paused-102"))

        // Verify all 3 paused messages immediately translated upon unlock
        let drainedAll = await waitUntil {
            immersion.translation(for: id103) != nil
                && immersion.translation(for: id101) != nil
                && immersion.translation(for: id102) != nil
        }
        XCTAssertTrue(drainedAll)
        XCTAssertNotNil(immersion.translation(for: id103))
        XCTAssertNotNil(immersion.translation(for: id101))
        XCTAssertNotNil(immersion.translation(for: id102))

        // Backend recovers -> refreshEntitlements retries pending JWS sync and NOW calls finish()
        transport.setEntitlementsResponse([
            "base": ["active": true, "access_source": "free"],
            "server_now_ms": baseMs + 60_000
        ])
        transport.setApplePurchaseResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 365 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs + 60_000
        ])
        await coordinator.refreshEntitlements()
        XCTAssertEqual(driver.finishedTransactionIds, ["tx-annual-1"])
        XCTAssertNil(coordinator.entitlementCache.pendingSyncJws)
        XCTAssertEqual(coordinator.entitlementResolution.resolvedSource, "backend_entitlement")

        // Verify POST /v1/purchases/apple body carried exact signed_transaction_info
        let appleReq = transport.recordedRequests.last { $0.path == "/v1/purchases/apple" }
        let jsonBody = try XCTUnwrap(
            appleReq?.body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
        )
        XCTAssertEqual(jsonBody["signed_transaction_info"] as? String, "signed.jws.annual.token.1")

        // Revocation isolation: revoked consumable SKU, wrong-account tx, or unverified tx must NOT revoke active annual sub
        let revokedConsumable = driver.makeTransaction(
            id: "tx-revoked-consumable",
            productId: "vipi.verified_human",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000,
            revokedAtMs: baseMs + 90_000
        )
        await coordinator.handleTransactionUpdate(revokedConsumable)
        XCTAssertTrue(
            coordinator.hasUnlimitedImmersion,
            "Refunded Verified Human consumable must not revoke annual immersion"
        )

        let revokedOtherAccount = driver.makeTransaction(
            id: "tx-revoked-other-acct",
            appAccountToken: UUID(),
            expiresAtMs: baseMs + 365 * 86_400_000,
            revokedAtMs: baseMs + 95_000
        )
        await coordinator.handleTransactionUpdate(revokedOtherAccount)
        XCTAssertTrue(
            coordinator.hasUnlimitedImmersion,
            "Another user's revoked transaction must not revoke active user"
        )

        let revokedUnverified = driver.makeTransaction(
            id: "tx-revoked-unverified",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000,
            revokedAtMs: baseMs + 96_000,
            signatureVerified: false
        )
        await coordinator.handleTransactionUpdate(revokedUnverified)
        XCTAssertTrue(coordinator.hasUnlimitedImmersion, "Unverified revoked payload must not revoke active user")

        // Refund/revocation of current user's verified annual SKU via Transaction.updates immediately revokes entitlement
        transport.setApplePurchaseResponse([
            "immersion_unlimited": ["active": false, "revoked": true, "access_source": "store"],
            "server_now_ms": baseMs + 120_000
        ])
        let revokedTx = driver.makeTransaction(
            id: "tx-annual-revoked",
            appAccountToken: account,
            expiresAtMs: baseMs + 365 * 86_400_000,
            revokedAtMs: baseMs + 110_000
        )
        await coordinator.handleTransactionUpdate(revokedTx)
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "entitlement_revoked")

        // Restore Purchases syncs App Store and unlocks cleanly
        let restoredTx = driver.makeTransaction(
            id: "tx-restored-2",
            appAccountToken: account,
            expiresAtMs: baseMs + 400 * 86_400_000
        )
        driver.setCurrentEntitlements([restoredTx])
        transport.setApplePurchaseResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 400 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs + 180_000
        ])
        let restored = await coordinator.restorePurchases()
        XCTAssertTrue(restored)
        XCTAssertEqual(driver.syncCallCount, 1)
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertTrue(driver.finishedTransactionIds.contains("tx-restored-2"))

        // Subsequent foreground refreshEntitlements for already-synced subscriber must NOT re-POST /v1/purchases/apple
        transport.setEntitlementsResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 400 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs + 240_000
        ])
        let applePostsBeforeForeground = transport.recordedRequests.filter { $0.path == "/v1/purchases/apple" }.count
        await coordinator.refreshEntitlements()
        let applePostsAfterForeground = transport.recordedRequests.filter { $0.path == "/v1/purchases/apple" }.count
        XCTAssertEqual(applePostsAfterForeground, applePostsBeforeForeground)

        // Isolated fail-closed check: server 409 purchase_account_mismatch rolls back local unlock, never finishes,
        // AND does NOT lock the user out of a subsequent legitimate purchase!
        let rejectAccount = UUID()
        let rejectVault = try makeVault(account: rejectAccount)
        let rejectDriver = QuotaControlledStoreKitDriver()
        let rejectTransport = QuotaControlledTransport()
        rejectTransport.setApplePurchaseError(ServiceFailure(status: 409, code: "purchase_account_mismatch"))
        let rejectCoordinator = ImmersionQuotaCoordinator(storeKit: rejectDriver, nowProvider: { clock.nowMs })
        rejectCoordinator.bind(
            vault: rejectVault, accountID: rejectAccount, transport: rejectTransport, startStoreKit: false
        )
        let mismatchServerTx = rejectDriver.makeTransaction(
            id: "tx-server-409",
            jws: "signed.jws.other.account",
            appAccountToken: rejectAccount,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        rejectDriver.setPurchaseOutcome(.verified(mismatchServerTx))
        let mismatchOk = await rejectCoordinator.purchaseAnnual()
        XCTAssertFalse(mismatchOk)
        XCTAssertFalse(rejectCoordinator.hasUnlimitedImmersion)
        XCTAssertNil(rejectCoordinator.entitlementCache.offlineSignedJws)
        XCTAssertTrue(rejectDriver.finishedTransactionIds.isEmpty)

        // Legitimate follow-up purchase with new transactionId succeeds cleanly, and 409 purchase_sync_conflict
        // caused by a concurrent Apple V2 webhook for THIS user reconciles via GET /v1/entitlements and finishes!
        rejectTransport.setApplePurchaseError(ServiceFailure(status: 409, code: "purchase_sync_conflict"))
        rejectTransport.setEntitlementsResponse([
            "immersion_unlimited": [
                "active": true,
                "expires_at_ms": baseMs + 365 * 86_400_000,
                "access_source": "store"
            ],
            "server_now_ms": baseMs + 300_000
        ])
        let legitFollowUpTx = rejectDriver.makeTransaction(
            id: "tx-legit-after-409",
            jws: "signed.jws.legit.followup",
            appAccountToken: rejectAccount,
            expiresAtMs: baseMs + 365 * 86_400_000
        )
        rejectDriver.setPurchaseOutcome(.verified(legitFollowUpTx))
        let legitFollowUpOk = await rejectCoordinator.purchaseAnnual()
        XCTAssertTrue(legitFollowUpOk)
        XCTAssertTrue(rejectCoordinator.hasUnlimitedImmersion)
        XCTAssertEqual(rejectDriver.finishedTransactionIds, ["tx-legit-after-409"])
        rejectCoordinator.closeSession()
        try rejectVault.close()

        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 9. 72h Outage Grace & Legacy base / bot_mini Preservation

    func testSeventyTwoHourOutageGraceAndLegacyBaseAndBotMiniPreservation() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_760_800_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let transport = QuotaControlledTransport()

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)

        // Ordinary free chat `base.access_source == "free"` and `cardless_trial` must NOT unlock unlimited immersion
        transport.setEntitlementsResponse([
            "base": ["active": true, "expires_at": NSNull(), "access_source": "free"],
            "bot_mini": ["active": false, "available": false, "access_source": ""],
            "app_account_token": "non_uuid_subject_tolerant_check",
            "purchases_ready": ["apple": false, "google": false],
            "immersion_purchases_ready": ["apple": true, "google": true],
            "server_now_ms": baseMs
        ])
        await coordinator.refreshEntitlements()
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "free_tier_100_per_24h")

        transport.setEntitlementsResponse([
            "base": ["active": true, "expires_at_ms": baseMs + 86_400_000, "access_source": "cardless_trial"],
            "server_now_ms": baseMs
        ])
        await coordinator.refreshEntitlements()
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)

        // Legacy paid `base` (`access_source == "store"`) preserves unlimited immersion even if immersion_unlimited row is expired
        let expiresMs = baseMs + 10 * 86_400_000
        transport.setEntitlementsResponse([
            "immersion_unlimited": [
                "active": false,
                "expires_at_ms": baseMs - 86_400_000,
                "access_source": "store"
            ],
            "base": ["active": true, "expires_at_ms": expiresMs, "access_source": "store"],
            "server_now_ms": baseMs
        ])
        await coordinator.refreshEntitlements()
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "active_entitlement_base")

        // Legacy paid `bot_mini` (`access_source == "store"`) preserves unlimited immersion
        transport.setEntitlementsResponse([
            "base": ["active": true, "access_source": "free"],
            "bot_mini": ["active": true, "expires_at_ms": expiresMs, "access_source": "store"],
            "server_now_ms": baseMs
        ])
        await coordinator.refreshEntitlements()
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "active_entitlement_bot_mini")

        // Simulate backend unreachable at expires + 36h and exact +72h -> outage_grace_72h holds
        transport.setEntitlementsError(URLError(.notConnectedToInternet))
        clock.nowMs = expiresMs + 36 * 3_600_000
        await coordinator.refreshEntitlements()
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "outage_grace_72h")

        clock.nowMs = expiresMs + ImmersionQuotaPolicy.outageGraceMs
        XCTAssertTrue(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "outage_grace_72h")

        // At expires + 72h + 1ms without unexpired JWS -> gracefully reverts to free 100/24h
        clock.nowMs = expiresMs + ImmersionQuotaPolicy.outageGraceMs + 1
        XCTAssertFalse(coordinator.hasUnlimitedImmersion)
        XCTAssertEqual(coordinator.entitlementResolution.reason, "outage_grace_expired")

        // Every core/social feature remains 100% free even when immersion is paused
        for feature in VipiFreeFeature.allCases {
            let access = ImmersionQuotaCore.evaluateFreeFeatureAccess(
                feature: feature, usedInWindow: 100, tier: .free)
            XCTAssertTrue(access.allowed)
            XCTAssertFalse(access.gatedByImmersionQuota)
            XCTAssertFalse(access.showVisibleMeter)
        }

        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 10. ImmersionTrendAdvisor Backoff & Calm Idle-Break Gating

    func testBehavioralTrendAdvisorCalmIdleBreakAndEscalatingBackoff() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_761_000_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()

        let coordinator = ImmersionQuotaCoordinator(
            storeKit: driver,
            nowProvider: { clock.nowMs },
            sessionId: "sess-1"
        )
        coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
        coordinator.seedAccountCreatedAtForTesting(baseMs - 14 * 86_400_000)

        let today = baseMs / ImmersionQuotaPolicy.rollingWindowMs
        let engagedAggs: [DailyImmersionAggregate] = (0..<14).map { offset in
            let isRecent = offset < 7
            return DailyImmersionAggregate(
                dayIndex: today - Int64(offset),
                immersedCount: isRecent ? 65 : 25,
                audioTapCount: isRecent ? 8 : 2,
                holdRevealCount: isRecent ? 4 : 1,
                scriptOrDepthToggleCount: isRecent ? 3 : 1,
                ocrOrBrowserCount: isRecent ? 2 : 0,
                distinctSurfaceCount: 3
            )
        }
        coordinator.replaceDailyAggregatesForTesting(engagedAggs)

        // Blocked mid-conversation, during downtime, onboarding, deletion, or recent error
        XCTAssertFalse(
            coordinator.evaluateCalmTrendPrompt(
                isCalmIdleBreak: true, isMidConversation: true, isDowntimeOrAloneTimeActive: false,
                isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
            ).shouldShowCalmPrompt
        )
        XCTAssertFalse(
            coordinator.evaluateCalmTrendPrompt(
                isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: true,
                isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
            ).shouldShowCalmPrompt
        )
        XCTAssertFalse(
            coordinator.evaluateCalmTrendPrompt(
                isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: false,
                isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: true
            ).shouldShowCalmPrompt
        )

        // Eligible at calm idle break (zero visible meter)
        let eligible = coordinator.evaluateCalmTrendPrompt(
            isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: false,
            isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
        )
        XCTAssertTrue(eligible.shouldShowCalmPrompt)
        XCTAssertFalse(eligible.showVisibleMeter)

        // Escalating backoff: 7d -> 21d -> 45d -> permanent silence
        let expectedBackoffs: [(TrendBackoffStage, Int64?)] = [
            (.cooldown7d, ImmersionQuotaPolicy.backoffCooldown1Ms),
            (.cooldown21d, ImmersionQuotaPolicy.backoffCooldown2Ms),
            (.cooldown45d, ImmersionQuotaPolicy.backoffCooldown3Ms),
            (.permanentSilence, nil)
        ]

        var currentCoord = coordinator
        for (idx, (stage, durationMs)) in expectedBackoffs.enumerated() {
            let resp = currentCoord.respondToTrendPrompt(.notNow)
            XCTAssertFalse(resp.opensPrefetchedCheckout)
            XCTAssertEqual(resp.updatedBackoff.stage, stage)
            currentCoord.closeSession()

            // Re-open in a new session to test exact cooldown boundary
            if let durationMs {
                clock.nowMs += durationMs - 1
                let beforeBoundary = ImmersionQuotaCoordinator(
                    storeKit: driver, nowProvider: { clock.nowMs }, sessionId: "sess-before-\(idx)")
                beforeBoundary.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
                XCTAssertFalse(
                    beforeBoundary.evaluateCalmTrendPrompt(
                        isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: false,
                        isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
                    ).shouldShowCalmPrompt
                )
                beforeBoundary.closeSession()

                clock.nowMs += 1
                let nextToday = clock.nowMs / ImmersionQuotaPolicy.rollingWindowMs
                let refreshedAggs = (0..<14).map { offset in
                    DailyImmersionAggregate(
                        dayIndex: nextToday - Int64(offset),
                        immersedCount: offset < 7 ? 70 : 25,
                        audioTapCount: 8,
                        holdRevealCount: 4,
                        scriptOrDepthToggleCount: 3,
                        ocrOrBrowserCount: 2,
                        distinctSurfaceCount: 3
                    )
                }
                let atBoundary = ImmersionQuotaCoordinator(
                    storeKit: driver, nowProvider: { clock.nowMs }, sessionId: "sess-at-\(idx)")
                atBoundary.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
                atBoundary.replaceDailyAggregatesForTesting(refreshedAggs)
                XCTAssertTrue(
                    atBoundary.evaluateCalmTrendPrompt(
                        isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: false,
                        isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
                    ).shouldShowCalmPrompt
                )
                currentCoord = atBoundary
            } else {
                clock.nowMs += 365 * 86_400_000
                let afterYear = ImmersionQuotaCoordinator(
                    storeKit: driver, nowProvider: { clock.nowMs }, sessionId: "sess-year")
                afterYear.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
                XCTAssertFalse(
                    afterYear.evaluateCalmTrendPrompt(
                        isCalmIdleBreak: true, isMidConversation: false, isDowntimeOrAloneTimeActive: false,
                        isOnboardingActive: false, isAccountDeletionInProgress: false, hasRecentErrorOrFailure: false
                    ).shouldShowCalmPrompt
                )
                afterYear.closeSession()
            }
        }
        try vault.close()
    }

    // MARK: 11. ChatSession.considerChatIntervention Trend Wiring & Downtime Gate

    func testChatSessionConsiderChatInterventionRespectsDowntimeAndTrendAdvisor() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs = ServerClock.wallNowMs()
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let transport = QuotaControlledTransport()

        let coordinator = ImmersionQuotaCoordinator(
            storeKit: driver,
            nowProvider: { clock.nowMs },
            sessionId: "sess-home-intervention"
        )
        coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)
        coordinator.seedAccountCreatedAtForTesting(baseMs - 14 * 86_400_000)

        let today = baseMs / ImmersionQuotaPolicy.rollingWindowMs
        let engaged = (0..<14).map { offset in
            DailyImmersionAggregate(
                dayIndex: today - Int64(offset),
                immersedCount: offset < 7 ? 70 : 25,
                audioTapCount: 8,
                holdRevealCount: 4,
                scriptOrDepthToggleCount: 3,
                ocrOrBrowserCount: 2,
                distinctSurfaceCount: 3
            )
        }
        coordinator.replaceDailyAggregatesForTesting(engaged)

        let profile = ChatProfile(id: account, username: "arjun", display_name: "Arjun")
        let session = ChatSession(
            qualificationAPI: transport,
            userID: "user_trend_test",
            ready: true,
            profile: profile,
            vault: vault
        )
        session.immersionQuota = coordinator

        // Active Alone Time / downtime schedule suppresses calm trend intervention
        let downtimeSchedule = LocalRoutineSchedule(
            tz: "UTC",
            blocks: [],
            shareRoutineHint: false,
            serverQuietWindowEnabled: false,
            exception: LocalRoutineException(
                kind: .aloneTime,
                zone: .home,
                vibe: .quiet,
                expiresAtMs: baseMs + 3_600_000
            )
        )
        try LocalRoutineStore.saveSchedule(in: vault, schedule: downtimeSchedule, now: baseMs)
        let duringDowntime = await session.considerChatIntervention { true }
        XCTAssertNil(duringDowntime)
        XCTAssertFalse(session.showingImmersionTrendCard)

        // Clear downtime -> calm idle break returns .immersionTrend and shows calm card
        let openSchedule = LocalRoutineSchedule(tz: "UTC", blocks: [], shareRoutineHint: false)
        try LocalRoutineStore.saveSchedule(in: vault, schedule: openSchedule, now: baseMs + 1_000)
        let atCalmBreak = await session.considerChatIntervention { true }
        XCTAssertEqual(atCalmBreak, .immersionTrend)
        XCTAssertTrue(session.showingImmersionTrendCard)
        XCTAssertEqual(session.immersionTrendActiveDays14d, 14)

        // Tapping "See unlimited" hides card and opens pre-fetched checkout
        session.respondToImmersionTrendPrompt(.seeUnlimited)
        XCTAssertFalse(session.showingImmersionTrendCard)
        XCTAssertTrue(coordinator.checkoutPresented)
        coordinator.dismissCheckout()

        // Tapping "Don't ask again" permanently silences
        session.respondToImmersionTrendPrompt(.dontAskAgain)
        XCTAssertTrue(coordinator.trendBackoff.permanentlySilenced)
        XCTAssertEqual(coordinator.trendBackoff.stage, .permanentSilence)

        try session.close()
    }

    // MARK: 12. Bundled Golden Vectors & Checkout Validation Contract

    func testBundledGoldenVectorsResourceLoadedAndCheckoutContractValid() async throws {
        let bundle = Bundle(for: Self.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "immersion-quota-vectors-v1", withExtension: "json"),
            "immersion-quota-vectors-v1.json must be registered in ios/project.yml VipiCryptoTests resources"
        )
        let data = try Data(contentsOf: url)
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        let total = try XCTUnwrap((root["total_vector_count"] as? NSNumber)?.intValue)
        XCTAssertGreaterThanOrEqual(total, 95)

        let constants = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(constants["annual_product_id"] as? String, ImmersionQuotaPolicy.annualProductId)
        XCTAssertEqual(constants["show_visible_meter"] as? Bool, false)
        XCTAssertEqual(constants["free_rolling_quota_limit"] as? Int, 100)

        // Execute bundled checkout_backup_and_erasure_cases directly on hardware bundle
        let hygieneCases = try XCTUnwrap(root["checkout_backup_and_erasure_cases"] as? [[String: Any]])
        XCTAssertFalse(hygieneCases.isEmpty)
        for item in hygieneCases where (item["op"] as? String) == "should_exclude_from_backup" {
            let kind = try XCTUnwrap(item["vault_kind"] as? String)
            let key = try XCTUnwrap(item["record_key"] as? String)
            let expected = try XCTUnwrap(item["expected_excluded"] as? Bool)
            XCTAssertEqual(HistoryBackupStore.isExcludedLocalOnlyVaultRecord(kind: kind, key: key), expected)
        }

        let driver = QuotaControlledStoreKitDriver()
        let coordinator = ImmersionQuotaCoordinator(storeKit: driver)
        await coordinator.prefetchAnnualProduct()
        let validation = ImmersionQuotaCore.validateCheckoutSheet(coordinator.checkoutValidationCandidate())
        XCTAssertTrue(validation.valid, "Checkout sheet contract failed: \(validation.rejectedReason ?? "")")
    }

    // MARK: 13. Parallel Translations Racing on Slot #100 & Failure Reservation Release

    func testParallelTranslationsRacingOnSlot100NeverExceedCapAndFailureReleasesReservation() async throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_761_200_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let shouldFailSlot100 = OSAllocatedUnfairLock(initialState: true)

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(vault: vault, accountID: account, transport: nil, startStoreKit: false)
        for idx in 0..<99 {
            _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "pre-\(idx)")
        }
        XCTAssertEqual(coordinator.normalizedUsedCount, 99)

        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, pair in
                try? await Task.sleep(for: .milliseconds(60))
                if shouldFailSlot100.withLock({ $0 }) {
                    throw ConversationImmersion.ProviderError.unavailable
                }
                return "[\(pair.target)] \(text)"
            }
        )
        immersion.attachCache(vault)
        immersion.attachQuotaCoordinator(coordinator)
        await immersion.configure(pair: TranslationPair(source: "en", target: "es"), mode: .fullMessages)
        await immersion.refreshAvailability()

        // First: failed translation on slot #100 must release its in-flight reservation back to 99/100
        let fail100 = immersion.identity(messageID: "slot-100-fail", text: "Fails on device")
        let fail100Result = await immersion.translatedMessage(for: fail100)
        XCTAssertNil(fail100Result)
        XCTAssertEqual(immersion.phase(for: fail100), .failed)
        XCTAssertEqual(coordinator.normalizedUsedCount, 99)

        // Second: launch 5 parallel Deep-mode translations simultaneously racing on slot #100
        shouldFailSlot100.withLock { $0 = false }
        let raceIdentities = (0..<5).map { idx in
            immersion.identity(messageID: "race-100-\(idx)", text: "Parallel message \(idx)")
        }
        let tasks = raceIdentities.map { id in
            Task { @MainActor in await immersion.translatedMessage(for: id) }
        }
        var results: [FullMessageTranslation?] = []
        for task in tasks {
            results.append(await task.value)
        }
        let succeededCount = results.compactMap { $0 }.count
        let pausedCount = raceIdentities.filter { immersion.phase(for: $0) == .quotaPaused }.count
        XCTAssertEqual(succeededCount, 1, "Strictly 1 of 5 parallel racers may claim slot #100")
        XCTAssertEqual(pausedCount, 4, "Remaining 4 parallel racers must enter silent .quotaPaused")
        XCTAssertEqual(coordinator.normalizedUsedCount, 100)

        immersion.close()
        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 14. Background 0xdead10cc Vault Abort Guard & Foreground Flush

    func testBackgroundVaultAbortGuardDefersPersistAndFlushesOnForegroundResume() throws {
        let account = UUID()
        let vault = try makeVault(account: account)
        let baseMs: Int64 = 1_761_300_000_000
        let clock = MutableQuotaClock(baseMs)
        let driver = QuotaControlledStoreKitDriver()
        let isBackgrounded = OSAllocatedUnfairLock(initialState: false)

        let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
        coordinator.bind(
            vault: vault,
            accountID: account,
            transport: nil,
            isGuest: true,
            shouldAbortVaultIO: { isBackgrounded.withLock { $0 } },
            startStoreKit: false
        )

        isBackgrounded.withLock { $0 = true }
        _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "bg-deferred-1")
        _ = coordinator.commitSuccessfulImmersion(event: .newChatMessageImmersion, itemId: "bg-deferred-2")
        XCTAssertEqual(coordinator.normalizedUsedCount, 2)
        XCTAssertTrue(
            ImmersionQuotaVaultStore.load(from: vault).persistentState.ringState.entries.isEmpty,
            "Must not hold SQLite write lock while backgrounded (0xdead10cc defense)"
        )

        isBackgrounded.withLock { $0 = false }
        coordinator.flushPendingVaultPersistIfNeeded()
        let loaded = ImmersionQuotaVaultStore.load(from: vault)
        XCTAssertEqual(loaded.persistentState.ringState.entries.map(\.itemId), ["bg-deferred-1", "bg-deferred-2"])

        coordinator.closeSession()
        try vault.close()
    }

    // MARK: 15. Phase 0 HTTP 403 / 410 / 422 Authoritative Rejection Parity

    func testBillingRejects403FullAccountAnd410PurchasesUnavailableWithoutOptimisticUnlock() async throws {
        for (status, code) in [
            (403, "full_account_required"),
            (403, "account_unavailable"),
            (410, "purchases_unavailable"),
            (410, "account_unavailable"),
            (400, "purchase_reference_corrupt"),
            (403, "entitlement_revoked"),
            (422, "validation_error")
        ] {
            XCTAssertTrue(
                VipiErrorCopy.isHardBillingPurchaseRejection(ServiceFailure(status: status, code: code)),
                "HTTP \(status) \(code) must be classified as authoritative hard rejection"
            )
        }
        // Unrecognized proxy/WAF 403 remains non-hard-rejected so paying users preserve offline grace.
        XCTAssertFalse(
            VipiErrorCopy.isHardBillingPurchaseRejection(ServiceFailure(status: 403, code: "edge_waf_temporary"))
        )

        let baseMs: Int64 = 1_761_400_000_000
        for (status, code) in [(403, "full_account_required"), (410, "purchases_unavailable")] {
            let account = UUID()
            let vault = try makeVault(account: account)
            let clock = MutableQuotaClock(baseMs)
            let driver = QuotaControlledStoreKitDriver()
            let transport = QuotaControlledTransport()
            let coordinator = ImmersionQuotaCoordinator(storeKit: driver, nowProvider: { clock.nowMs })
            coordinator.bind(vault: vault, accountID: account, transport: transport, startStoreKit: false)

            // 1. Fresh purchase POST /v1/purchases/apple returning 403/410 must NEVER hold optimistic local unlock
            transport.setApplePurchaseError(ServiceFailure(status: status, code: code))
            let tx = driver.makeTransaction(
                id: "tx-reject-\(status)-\(code)",
                jws: "signed.jws.reject.\(status)",
                appAccountToken: account,
                expiresAtMs: baseMs + 365 * 86_400_000
            )
            driver.setPurchaseOutcome(.verified(tx))
            let ok = await coordinator.purchaseAnnual()
            XCTAssertFalse(ok, "HTTP \(status) \(code) must reject purchaseAnnual()")
            XCTAssertFalse(
                coordinator.hasUnlimitedImmersion,
                "HTTP \(status) \(code) must never leave optimistic local unlock"
            )
            XCTAssertTrue(coordinator.entitlementCache.backendExplicitlyRevoked)
            XCTAssertNil(coordinator.entitlementCache.offlineSignedJws)

            // 2. Prior active cache must be revoked if GET /v1/entitlements returns authoritative 403/410
            transport.setEntitlementsResponse([
                "immersion_unlimited": [
                    "active": true,
                    "expires_at_ms": baseMs + 365 * 86_400_000,
                    "access_source": "store"
                ],
                "server_now_ms": baseMs
            ])
            await coordinator.refreshEntitlements()
            XCTAssertTrue(coordinator.hasUnlimitedImmersion)

            transport.setEntitlementsError(ServiceFailure(status: status, code: code))
            await coordinator.refreshEntitlements()
            XCTAssertFalse(
                coordinator.hasUnlimitedImmersion,
                "GET /v1/entitlements HTTP \(status) \(code) must revoke cached unlimited entitlement"
            )
            XCTAssertTrue(coordinator.entitlementCache.backendExplicitlyRevoked)

            coordinator.closeSession()
            try vault.close()
        }
    }
}
