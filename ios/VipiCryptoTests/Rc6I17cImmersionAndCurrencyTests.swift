import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class Rc6I17cImmersionAndCurrencyTests: XCTestCase {
    private struct UnusedTransport: ChatTransport {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?,
            query: [String: String], as type: T.Type
        ) async throws -> T {
            throw ServiceFailure(status: 0, code: "transport_not_used")
        }
    }

    private func makeChatFixture(
        defaultPair: TranslationPair = .init(source: "en", target: "es"),
        status: @escaping @MainActor (TranslationPair) async -> LocalLanguageAvailability
    ) async throws -> (chat: ChatSession, services: MessageTranslationServices, cleanup: () -> Void) {
        let account = UUID()
        let userID = "rc6i17c-" + UUID().uuidString
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17c-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        let profile = ChatProfile(id: account, username: "rc6i17c_qa", display_name: "RC6 I17c QA")
        let chat = ChatSession(qualificationAPI: UnusedTransport(), userID: userID, profile: profile, vault: vault)
        let services = MessageTranslationServices(status: status)
        await chat.configureTranslation(pair: defaultPair, mode: .fullMessages, services: services)
        let cleanup: () -> Void = {
            try? chat.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return (chat, services, cleanup)
    }

    private func waitUntil(
        timeout: Duration = .seconds(2),
        _ predicate: @MainActor () -> Bool
    ) async -> Bool {
        let deadline = ContinuousClock.now.advanced(by: timeout)
        while !predicate() && ContinuousClock.now < deadline {
            await Task.yield()
        }
        return predicate()
    }

    // MARK: - Bug #1a: URL masking around Apple / Bergamot translation

    func testURLOnlyInputsSkipTranslatorAndRemainVerbatim() async throws {
        var calls: [String] = []
        let inputs = [
            "https://example.com",
            "Https://example.com/path?a=1&b=2#top",
            "   https://example.com/one  \n  http://vipi.app/two  "
        ]
        for input in inputs {
            let output = try await BergamotTextGuard.translatePreservingLiterals(input) { segment in
                calls.append(segment)
                return "TRANSLATED"
            }
            XCTAssertEqual(output, input)
        }
        XCTAssertTrue(calls.isEmpty, "URL-only segments must never be passed to the translator; got \(calls)")
    }

    func testMixedTextAndURLMasksBeforeTranslatorAndRestoresOriginalURLs() async throws {
        let input = "Check https://example.com/docs and Https://vipi.app/help please (@friend_1)"
        var seen: [String] = []
        let output = try await BergamotTextGuard.translatePreservingLiterals(input) { segment in
            seen.append(segment)
            var translated = segment.replacingOccurrences(of: "Check", with: "Mira")
            translated = translated.replacingOccurrences(of: "VURL0V", with: "vurl 0 v")
            translated = translated.replacingOccurrences(of: "and", with: "y")
            return translated.replacingOccurrences(of: "please", with: "por favor")
        }
        XCTAssertEqual(seen.count, 1)
        let received = try XCTUnwrap(seen.first)
        XCTAssertFalse(received.localizedCaseInsensitiveContains("https://"))
        XCTAssertFalse(received.localizedCaseInsensitiveContains("example.com"))
        XCTAssertFalse(received.localizedCaseInsensitiveContains("vipi.app"))
        XCTAssertFalse(received.contains("@friend_1"))
        XCTAssertTrue(received.contains("VURL0V"))
        XCTAssertTrue(received.contains("VURL1V"))
        XCTAssertTrue(received.contains("VUSR0V"))
        XCTAssertEqual(output, "Mira https://example.com/docs y Https://vipi.app/help por favor (@friend_1)")
    }

    func testGarbledPlaceholderPreservesOriginalURLWithoutRawFallbackCall() async throws {
        let input = "Open https://example.com/secret?token=abc right now"
        for garbled in ["Abre ahora mismo", "Abre XGARBLED ahora mismo"] {
            var calls: [String] = []
            let output = try await BergamotTextGuard.translatePreservingLiterals(input) { segment in
                calls.append(segment)
                return garbled
            }
            XCTAssertEqual(calls.count, 1, "Must never fall back to translating raw unmasked text")
            XCTAssertFalse(calls[0].localizedCaseInsensitiveContains("example.com"))
            XCTAssertEqual(output, input)
            XCTAssertTrue(output.contains("https://example.com/secret?token=abc"))
            XCTAssertFalse(output.contains("VURL"))
            XCTAssertFalse(output.contains("XGARBLED"))
        }
    }

    func testMultiLineInputSkipsURLOnlyLineAndPreservesLayout() async throws {
        let input = "See below:\n\nhttps://example.com/page\nThanks!"
        var seen: [String] = []
        let output = try await BergamotTextGuard.translatePreservingLiterals(input) { segment in
            seen.append(segment)
            if segment == "See below:" { return "Mira abajo:" }
            if segment == "Thanks!" { return "¡Gracias!" }
            return "UNEXPECTED"
        }
        XCTAssertEqual(seen, ["See below:", "Thanks!"])
        XCTAssertEqual(output, "Mira abajo:\n\nhttps://example.com/page\n¡Gracias!")
    }

    // MARK: - Bug #2: Per-DM availability refresh without epoch churn + current-owner onCompleted

    func testPerDMNonGlobalPairsRefreshAvailabilityToDownloadableWithoutEpochChurn() async throws {
        for target in ["ar", "he", "ja"] {
            let expectedPair = TranslationPair(source: "en", target: target)
            var statusCounts: [TranslationPair: Int] = [:]
            let fixture = try await makeChatFixture { pair in
                statusCounts[pair, default: 0] += 1
                return pair == TranslationPair(source: "en", target: "es") ? .installed : .downloadable
            }
            defer { fixture.cleanup() }

            let peer = UUID()
            let ref = ConversationRef.direct(peer)
            fixture.chat.setConversationLanguage(ref, target: target)
            fixture.chat.activateConversation(ref)

            let owner = try XCTUnwrap(fixture.chat.translationFor(ref))
            await fixture.chat.translationOwnerTasks[expectedPair]?.value

            XCTAssertEqual(owner.pair, expectedPair)
            XCTAssertEqual(owner.availability, .downloadable)
            XCTAssertGreaterThanOrEqual(statusCounts[expectedPair] ?? 0, 1)

            let stableEpoch = owner.epoch
            await fixture.chat.configureTranslation(
                pair: .init(source: "en", target: "es"), mode: .fullMessages, services: fixture.services)
            XCTAssertEqual(owner.epoch, stableEpoch, "Re-configuring same pair/mode must not churn epoch for \(target)")
            XCTAssertEqual(owner.availability, .downloadable)

            let msgIdentity = owner.identity(messageID: "m-\(target)", text: "Hello")
            _ = await owner.translatedMessage(for: msgIdentity)
            XCTAssertEqual(owner.phase(for: msgIdentity), .needsDownload)
        }
    }

    func testImmediateConfigureAfterActivateDoesNotChurnEpochAndUpdatesAfterInstall() async throws {
        @MainActor final class FlagBox { var value = false }
        let arInstalled = FlagBox()
        let arPair = TranslationPair(source: "en", target: "ar")
        let fixture = try await makeChatFixture { pair in
            if pair == arPair { return arInstalled.value ? .installed : .downloadable }
            return .installed
        }
        defer { fixture.cleanup() }

        let peer = UUID()
        let ref = ConversationRef.direct(peer)
        fixture.chat.setConversationLanguage(ref, target: "ar")
        fixture.chat.activateConversation(ref)
        let pendingTask = fixture.chat.translationOwnerTasks[arPair]
        // Mirrors FriendConversationView's .task immediately awaiting configureTranslation right after activate.
        await fixture.chat.configureTranslation(
            pair: .init(source: "en", target: "es"), mode: .fullMessages, services: fixture.services)
        let owner = try XCTUnwrap(fixture.chat.translationFor(ref))
        let configuredEpoch = owner.epoch
        XCTAssertEqual(owner.pair, arPair)
        XCTAssertEqual(owner.availability, .downloadable)
        XCTAssertFalse(owner.cacheWriter.shouldAbort)
        XCTAssertNotNil(owner.cacheVault)

        await pendingTask?.value
        XCTAssertEqual(owner.epoch, configuredEpoch, "Cancelled owner task must not trigger a duplicate configure")

        arInstalled.value = true
        await fixture.chat.configureTranslation(
            pair: .init(source: "en", target: "es"), mode: .fullMessages, services: fixture.services)
        XCTAssertEqual(owner.epoch, configuredEpoch)
        XCTAssertEqual(owner.availability, .installed)
    }

    func testConfigureNonDefaultPairPreservesBackgroundPauseAbortGuard() async {
        let gate = VaultBackgroundGate()
        let owner = ConversationImmersion(modelStatus: { _ in .downloadable })
        defer { owner.close() }
        owner.attachBackgroundGate(gate)
        owner.pauseForBackground()
        await owner.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        XCTAssertTrue(owner.cacheWriter.shouldAbort, "Paused owner must stay aborted across pair configuration")
        owner.resumeForegroundTranslations()
        XCTAssertFalse(owner.cacheWriter.shouldAbort)
        gate.isInBackground = true
        await owner.configure(pair: .init(source: "en", target: "he"), mode: .fullMessages)
        XCTAssertTrue(owner.cacheWriter.shouldAbort, "Background gate must stay enforced across pair configuration")
    }

    func testDownloadCompletionRefreshesCurrentOwnerAfterSwaps() async throws {
        var oldCalls = 0
        let oldOwner = ConversationImmersion(modelStatus: { _ in
            oldCalls += 1
            return .installed
        })
        await oldOwner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { oldOwner.close() }

        var arCalls = 0
        var arInstalled = false
        let arOwner = ConversationImmersion(modelStatus: { _ in
            arCalls += 1
            return arInstalled ? .installed : .downloadable
        })
        await arOwner.configure(pair: .init(source: "en", target: "ar"), mode: .fullMessages)
        await arOwner.refreshAvailability()
        defer { arOwner.close() }
        XCTAssertEqual(arOwner.availability, .downloadable)

        var jaCalls = 0
        var jaInstalled = false
        let jaOwner = ConversationImmersion(modelStatus: { _ in
            jaCalls += 1
            return jaInstalled ? .installed : .downloadable
        })
        await jaOwner.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        await jaOwner.refreshAvailability()
        defer { jaOwner.close() }
        XCTAssertEqual(jaOwner.availability, .downloadable)

        let ui = FriendConversationUIState(immersion: oldOwner)
        ui.bindDownloadCompletion()

        ui.immersion = arOwner
        arInstalled = true
        let arCallsBefore = arCalls
        ui.downloadCoordinator.onCompleted?()
        let arRefreshed = await waitUntil { arOwner.availability == .installed }
        XCTAssertTrue(arRefreshed)
        XCTAssertEqual(oldCalls, 0, "Stale pre-swap owner must not be refreshed")
        XCTAssertGreaterThan(arCalls, arCallsBefore)

        ui.immersion = jaOwner
        jaInstalled = true
        let arCallsAfterArDone = arCalls
        let jaCallsBefore = jaCalls
        ui.downloadCoordinator.onCompleted?()
        let jaRefreshed = await waitUntil { jaOwner.availability == .installed }
        XCTAssertTrue(jaRefreshed)
        XCTAssertEqual(oldCalls, 0)
        XCTAssertEqual(arCalls, arCallsAfterArDone, "Previous swapped-out owner must not be refreshed")
        XCTAssertGreaterThan(jaCalls, jaCallsBefore)
    }

    // MARK: - Bug #6a: Tab Split currency labels and minor-exponent placeholders

    func testTabSplitCurrencyPickerLabelsNeverDoubleISOCodes() {
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "USD"), "$ USD")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "EUR"), "€ EUR")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "GBP"), "£ GBP")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "JPY"), "¥ JPY")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "CAD"), "CA$ CAD")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "KWD"), "KWD")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "CHF"), "CHF")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "SAR"), "SAR")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "BHD"), "BHD")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "OMR"), "OMR")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "ILS"), "ILS")
        XCTAssertEqual(TabSplitCurrency.pickerLabel(for: "vnd"), "VND")

        for code in TabSplitCurrency.supportedCurrencies {
            let label = TabSplitCurrency.pickerLabel(for: code)
            XCTAssertTrue(label.contains(code), "Expected \(code) in picker label \(label)")
            let parts = label.split(separator: " ")
            XCTAssertFalse(
                parts.count == 2 && parts[0].caseInsensitiveCompare(parts[1]) == .orderedSame,
                "Doubled currency label for \(code): \(label)"
            )
        }
    }

    func testTabSplitCurrencyAmountPlaceholdersMatchMinorExponents() {
        for code in ["JPY", "KRW", "VND", "CLP", "ISK", "jpy"] {
            XCTAssertEqual(TabSplitCurrency.amountPlaceholder(for: code), "0", code)
        }
        for code in ["BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND", "kwd"] {
            XCTAssertEqual(TabSplitCurrency.amountPlaceholder(for: code), "0.000", code)
        }
        for code in ["USD", "EUR", "GBP", "CHF", "SAR", "CAD", "AUD", "INR", "BRL", "ILS", "usd"] {
            XCTAssertEqual(TabSplitCurrency.amountPlaceholder(for: code), "0.00", code)
        }
    }

    // MARK: - Round 2 P1/P2: DraftLens shouldAbort, Group onCompleted swap, Notification Deep masking

    func testPersistShallowSeedOffMainAbortsWhenPausedOrBackgrounded() async throws {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("rc6i17c-draft-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let owner = ConversationImmersion(modelStatus: { _ in .installed })
        await owner.configure(pair: .init(source: "en", target: "ar"), mode: .incremental)
        owner.attachCache(vault)
        defer { owner.close() }

        let targetID = owner.identity(messageID: "draft-seed-msg", text: "Hello coffee")
        let translation = FullMessageTranslation(
            original: "Hello coffee", practiceText: "Hello قهوة", meaningText: "Hello coffee",
            inputLanguage: "en", practiceLanguage: "ar", meaningLanguage: "en",
            words: [.init(start: 6, length: 6, source: "coffee", target: "قهوة", reading: "qahwa")])
        let plan = ConversationImmersion.MessagePlan(
            originalSHA256: owner.originalHash(targetID), input: "en",
            spans: [.init(start: 6, length: 6, key: "coffee")])
        let seed = LiveComposerShallowSeed(
            inputLanguage: "en",
            spans: [.init(start: 6, length: 6, key: "coffee")],
            introduced: .init(source: "en", target: "ar", key: "coffee", translation: "قهوة", reading: "qahwa"))
        let preview = LiveComposerPreview(
            originalText: "Hello coffee", displayText: "Hello قهوة",
            spokenSpans: [.init(text: "قهوة", language: "ar")],
            spokenLanguage: "ar", pauseBetweenSpans: false, isReverseMeaningCheck: false,
            translation: translation, shallowSeed: seed,
            pair: .init(source: "en", target: "ar"), mode: .incremental)

        owner.cacheWriter.setPaused(true)
        owner.persistShallowSeedOffMain(
            prepared: preview, targetIdentity: targetID, plan: plan, shallowSeed: seed, vault: vault)
        await owner.flushPendingCacheWrites()

        let translationKey = owner.durableKey(targetID)
        let planStorageKey = owner.planKey(targetID)
        let wordKey = vault.opaqueID(
            scope: "introduced-word-v1", value: ["en", "ar", "coffee"].joined(separator: "\u{0}"))
        try vault.readTransaction {
            XCTAssertNil(try vault.get("full-message-translation", translationKey))
            XCTAssertNil(try vault.get("message-word-plan", planStorageKey))
            XCTAssertNil(try vault.get("introduced-word", wordKey))
        }
        XCTAssertNil(owner.translations[targetID])

        // Control: once resumed, the exact same call commits cleanly to SQLite.
        owner.cacheWriter.setPaused(false)
        owner.persistShallowSeedOffMain(
            prepared: preview, targetIdentity: targetID, plan: plan, shallowSeed: seed, vault: vault)
        await owner.flushPendingCacheWrites()
        try vault.readTransaction {
            XCTAssertNotNil(try vault.get("full-message-translation", translationKey))
            XCTAssertNotNil(try vault.get("message-word-plan", planStorageKey))
            XCTAssertNotNil(try vault.get("introduced-word", wordKey))
        }
    }

    func testGroupDownloadCompletionRefreshesCurrentOwnerAfterSwap() async throws {
        var oldCalls = 0
        let oldOwner = ConversationImmersion(modelStatus: { _ in
            oldCalls += 1
            return .installed
        })
        await oldOwner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { oldOwner.close() }

        var heCalls = 0
        var heInstalled = false
        let heOwner = ConversationImmersion(modelStatus: { _ in
            heCalls += 1
            return heInstalled ? .installed : .downloadable
        })
        await heOwner.configure(pair: .init(source: "en", target: "he"), mode: .fullMessages)
        await heOwner.refreshAvailability()
        defer { heOwner.close() }
        XCTAssertEqual(heOwner.availability, .downloadable)

        let ui = GroupConversationUIState(immersion: oldOwner)
        ui.bindDownloadCompletion()
        ui.immersion = heOwner
        heInstalled = true
        let callsBefore = heCalls
        ui.downloadCoordinator.onCompleted?()
        let refreshed = await waitUntil { heOwner.availability == .installed }
        XCTAssertTrue(refreshed)
        XCTAssertEqual(oldCalls, 0, "Stale pre-swap group owner must not be refreshed")
        XCTAssertGreaterThan(heCalls, callsBefore)
    }

    func testNotificationImmersionDeepModePreservesURLAndHandle() async throws {
        let input = "See Https://example.com/path with @friend_1"
        var seen: [String] = []
        let output = try await NotificationImmersion.translatePredictionText(input, full: true) { segment in
            seen.append(segment)
            let translated = segment.replacingOccurrences(of: "See", with: "Mira")
            return translated.replacingOccurrences(of: "with", with: "con")
        }
        XCTAssertEqual(seen.count, 1)
        XCTAssertFalse(seen[0].localizedCaseInsensitiveContains("example.com"))
        XCTAssertFalse(seen[0].contains("@friend_1"))
        XCTAssertEqual(output, "Mira Https://example.com/path con @friend_1")

        var garbledCalls = 0
        let preserved = try await NotificationImmersion.translatePredictionText(input, full: true) { _ in
            garbledCalls += 1
            return "Mira sin enlaces"
        }
        XCTAssertEqual(garbledCalls, 1)
        XCTAssertEqual(preserved, input)
    }
}
