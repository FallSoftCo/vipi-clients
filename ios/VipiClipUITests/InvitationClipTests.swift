import XCTest

@MainActor final class InvitationClipTests: XCTestCase {
    func testSaveInvitationFromInvocation() throws {
        #if targetEnvironment(simulator)
        let app = XCUIApplication()
        let url = try XCTUnwrap(
            URL(string: "https://api.mambovipi.app/invite/join/" + String(repeating: "A", count: 43)))
        app.open(url)
        let save = app.buttons["Save invitation"]
        XCTAssertTrue(save.waitForExistence(timeout: 10))
        let preview = XCTAttachment(screenshot: app.screenshot())
        preview.name = "clip-save-invitation"
        preview.lifetime = .keepAlways
        add(preview)
        save.tap()
        XCTAssertTrue(app.staticTexts["Invitation saved"].waitForExistence(timeout: 10))
        let saved = XCTAttachment(screenshot: app.screenshot())
        saved.name = "clip-invitation-saved"
        saved.lifetime = .keepAlways
        add(saved)
        #else
        throw XCTSkip("Uses a dedicated simulator and a synthetic invitation.")
        #endif
    }
}
