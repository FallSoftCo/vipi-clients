import AVFoundation
import XCTest
@testable import Vipi

@MainActor final class ImmersionTutorialCoreTests: XCTestCase {
    func testBundledExampleHasOneNewWordAndBothRecordedClips() throws {
        let sample = BundledImmersionExample.presentation
        XCTAssertEqual(sample.original, "I’ll wait by the window.")
        XCTAssertEqual(sample.translation, "Te espero junto a la ventana.")
        XCTAssertEqual(sample.spans.map(\.original), ["window"])
        XCTAssertEqual(sample.spans.map(\.translated), ["ventana"])
        for clip in ["immersion-window-word", "immersion-window-sentence"] {
            let url = try XCTUnwrap(Bundle.main.url(forResource: clip, withExtension: "mp3"))
            XCTAssertGreaterThan(try AVAudioPlayer(contentsOf: url).duration, 0)
        }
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
