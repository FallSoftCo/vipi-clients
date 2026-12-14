import XCTest
@testable import Vipi

@MainActor final class ImmersionTutorialCoreTests: XCTestCase {
    func testBundledExampleFollowsTheChosenLanguages() throws {
        XCTAssertTrue(LocalLanguageCatalog.codes.isSubset(of: Set(BundledImmersionExample.languages.keys)))
        for (code, entry) in BundledImmersionExample.languages {
            XCTAssertEqual(entry.text.components(separatedBy: entry.coffee).count, 2, code)
            XCTAssertEqual(entry.text.components(separatedBy: entry.tomorrow).count, 2, code)
        }
        let french = try XCTUnwrap(BundledImmersionExample.presentation(for: .init(source: "en", target: "fr")))
        XCTAssertEqual(french.original, "Coffee tomorrow?")
        XCTAssertEqual(french.translation, "Café demain ?")
        XCTAssertEqual(french.spans.map(\.original), ["Coffee"])
        XCTAssertEqual(french.spans.map(\.translated), ["Café"])

        let cognate = try XCTUnwrap(BundledImmersionExample.presentation(for: .init(source: "es", target: "fr")))
        XCTAssertEqual(cognate.spans.map(\.original), ["mañana"])
        XCTAssertEqual(cognate.spans.map(\.translated), ["demain"])
    }

    func testTutorialModeAndStepPersistWithoutChangingPendingInvitation() {
        let name = "tutorial-state-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defer { defaults.removePersistentDomain(forName: name) }
        let state = AppState(defaults: defaults)
        state.invitationUsername = "qa_friend"
        state.onboarding = .tutorial
        state.immersionMode = .fullMessages
        let reopened = AppState(defaults: defaults)
        XCTAssertEqual(reopened.onboarding, .tutorial)
        XCTAssertEqual(reopened.immersionMode, .fullMessages)
        XCTAssertEqual(reopened.invitationUsername, "qa_friend")
        XCTAssertFalse(reopened.isAuthenticated)
    }
}
